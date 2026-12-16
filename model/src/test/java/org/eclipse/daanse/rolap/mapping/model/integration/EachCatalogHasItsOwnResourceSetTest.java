/*
* Copyright (c) 2026 Contributors to the Eclipse Foundation.
*
* This program and the accompanying materials are made
* available under the terms of the Eclipse Public License 2.0
* which is available at https://www.eclipse.org/legal/epl-2.0/
*
* SPDX-License-Identifier: EPL-2.0
*/
package org.eclipse.daanse.rolap.mapping.model.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.daanse.rolap.mapping.model.RolapMappingPackage;
import org.eclipse.daanse.rolap.mapping.model.catalog.Catalog;
import org.eclipse.daanse.rolap.mapping.model.catalog.CatalogFactory;
import org.eclipse.daanse.rolap.mapping.model.olap.dimension.DimensionFactory;
import org.eclipse.daanse.rolap.mapping.model.olap.dimension.TimeDimension;
import org.eclipse.daanse.rolap.mapping.model.provider.CatalogMappingSupplier;
import org.eclipse.daanse.rolap.mapping.model.provider.Constants;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.fennec.emf.osgi.annotation.require.RequireEMF;
import org.eclipse.fennec.emf.osgi.constants.EMFNamespaces;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.test.common.annotation.InjectService;
import org.osgi.test.common.service.ServiceAware;
import org.osgi.test.junit5.service.ServiceExtension;

/**
 * Two catalog files, North and South, each served by a provider of its own, as a server serves a folder of catalogs.
 * Each provider reads its file into a resource set of its own: removing North leaves South loaded, and lookups over
 * the inverse references of North, which sweep North's resource set, run undisturbed while South loads.
 */
@ExtendWith(ServiceExtension.class)
@RequireEMF
class EachCatalogHasItsOwnResourceSetTest {

    private static final String CATALOG = "test.catalog";

    private static final long TIMEOUT = 10_000;

    @TempDir
    Path dir;

    @InjectService(timeout = TIMEOUT)
    ConfigurationAdmin configurationAdmin;

    @InjectService(filter = "(" + EMFNamespaces.EMF_MODEL_NSURI + "=" + RolapMappingPackage.eNS_URI + ")",
            timeout = TIMEOUT)
    ResourceSet writer;

    @Test
    void removingNorthKeepsSouthLoaded(
            @InjectService(filter = "(" + CATALOG + "=North)", cardinality = 0) ServiceAware<CatalogMappingSupplier> north,
            @InjectService(filter = "(" + CATALOG + "=South)", cardinality = 0) ServiceAware<CatalogMappingSupplier> south)
            throws Exception {
        Configuration northConfiguration = provide("North");
        Configuration southConfiguration = provide("South");
        try {
            Catalog northCatalog = north.waitForService(TIMEOUT).get();
            Catalog southCatalog = south.waitForService(TIMEOUT).get();
            assertThat(northCatalog.eResource().getResourceSet()).as("the resource set of North")
                    .isNotSameAs(southCatalog.eResource().getResourceSet());

            northConfiguration.delete();
            northConfiguration = null;
            awaitGone(north);

            assertThat(southCatalog.eResource().isLoaded()).as("South's resource after North is removed").isTrue();
            assertThat(southCatalog.eIsProxy()).as("South a proxy after North is removed").isFalse();
            assertThat(south.getService().get().getName()).isEqualTo("South");
        } finally {
            delete(northConfiguration);
            delete(southConfiguration);
        }
    }

    @Test
    void loadingSouthDoesNotDisturbALookupOverNorth(
            @InjectService(filter = "(" + CATALOG + "=North)", cardinality = 0) ServiceAware<CatalogMappingSupplier> north,
            @InjectService(filter = "(" + CATALOG + "=South)", cardinality = 0) ServiceAware<CatalogMappingSupplier> south)
            throws Exception {
        Configuration northConfiguration = provide("North", 0);
        Configuration southConfiguration = null;
        AtomicBoolean loading = new AtomicBoolean(true);
        AtomicReference<RuntimeException> disturbed = new AtomicReference<>();
        Thread lookups = null;
        try {
            Catalog northCatalog = north.waitForService(TIMEOUT).get();
            ResourceSet northSet = northCatalog.eResource().getResourceSet();
            // what a lookup over the inverse references of North does where no adapter indexes them
            lookups = new Thread(() -> {
                while (loading.get() && disturbed.get() == null) {
                    try {
                        EcoreUtil.UsageCrossReferencer.find(northCatalog, northSet);
                    } catch (RuntimeException e) {
                        disturbed.set(e);
                    }
                }
            }, "lookups over North");
            lookups.start();

            southConfiguration = provide("South", 50_000);
            south.waitForService(TIMEOUT).get();
        } finally {
            loading.set(false);
            if (lookups != null) {
                lookups.join(TIMEOUT);
            }
            delete(northConfiguration);
            delete(southConfiguration);
        }
        assertThat(disturbed.get()).as("a lookup over North while South loads").isNull();
    }

    private Configuration provide(String name) throws IOException {
        return provide(name, 0);
    }

    /**
     * Writes a catalog file named after the catalog, with as many time dimensions beside it as asked for, and
     * configures a provider for it.
     */
    private Configuration provide(String name, int dimensions) throws IOException {
        Path file = dir.resolve(name + ".xmi");
        Resource resource = writer.createResource(URI.createFileURI(file.toString()));
        Catalog catalog = CatalogFactory.eINSTANCE.createCatalog();
        catalog.setName(name);
        resource.getContents().add(catalog);
        for (int i = 0; i < dimensions; i++) {
            TimeDimension dimension = DimensionFactory.eINSTANCE.createTimeDimension();
            dimension.setName(name + " " + i);
            resource.getContents().add(dimension);
        }
        resource.save(Map.of());
        writer.getResources().remove(resource);

        Configuration configuration = configurationAdmin
                .createFactoryConfiguration(Constants.PID_EMF_MAPPING_PROVIDER, "?");
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("resource.url", file.toString());
        properties.put(CATALOG, name);
        configuration.update(properties);
        return configuration;
    }

    private static void awaitGone(ServiceAware<CatalogMappingSupplier> provider) throws InterruptedException {
        long end = System.currentTimeMillis() + TIMEOUT;
        while (!provider.isEmpty() && System.currentTimeMillis() < end) {
            Thread.sleep(20);
        }
        assertThat(provider.isEmpty()).as("the provider is gone").isTrue();
    }

    private static void delete(Configuration configuration) throws IOException {
        if (configuration != null) {
            configuration.delete();
        }
    }
}
