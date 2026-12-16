/*
* Copyright (c) 2026 Contributors to the Eclipse Foundation.
*
* This program and the accompanying materials are made
* available under the terms of the Eclipse Public License 2.0
* which is available at https://www.eclipse.org/legal/epl-2.0/
*
* SPDX-License-Identifier: EPL-2.0
*/
package org.eclipse.daanse.rolap.mapping.model.provider.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.eclipse.daanse.rolap.mapping.model.catalog.Catalog;
import org.eclipse.daanse.rolap.mapping.model.catalog.CatalogFactory;
import org.eclipse.daanse.rolap.mapping.model.olap.cube.CubeFactory;
import org.eclipse.daanse.rolap.mapping.model.olap.cube.PhysicalCube;
import org.eclipse.daanse.rolap.mapping.model.olap.dimension.DimensionConnector;
import org.eclipse.daanse.rolap.mapping.model.olap.dimension.DimensionFactory;
import org.eclipse.daanse.rolap.mapping.model.olap.dimension.TimeDimension;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.junit.jupiter.api.Test;

/**
 * A catalog file of a shared catalog holds the catalog that imports and, beside it, the catalog it imports from: Sales
 * imports the time dimension Time that Master Data owns. The file stands for Sales; Master Data is only there to be
 * referenced. The importing catalog is served wherever it stands among the roots; a file whose catalogs do not import
 * each other names no catalog and is refused.
 */
class AFileWithSeveralCatalogsServesTheImportingOneTest {

    private static Catalog catalog(String name) {
        Catalog catalog = CatalogFactory.eINSTANCE.createCatalog();
        catalog.setName(name);
        return catalog;
    }

    /** Master Data owns Time; Sales imports Time and wires it to its cube Revenue. */
    private static Catalog[] salesImportingMasterData() {
        Catalog masterData = catalog("Master Data");
        TimeDimension time = DimensionFactory.eINSTANCE.createTimeDimension();
        time.setName("Time");
        masterData.getOwnedElement().add(time);

        Catalog sales = catalog("Sales");
        sales.getImportedElement().add(time);
        PhysicalCube revenue = CubeFactory.eINSTANCE.createPhysicalCube();
        revenue.setName("Revenue");
        DimensionConnector connector = DimensionFactory.eINSTANCE.createDimensionConnector();
        connector.setDimension(time);
        revenue.getDimensionConnectors().add(connector);
        sales.getOwnedElement().add(revenue);
        return new Catalog[] { sales, masterData };
    }

    private static Resource resource(Catalog... roots) {
        Resource resource = new XMIResourceImpl(URI.createURI("memory:/catalog.xmi"));
        for (Catalog root : roots) {
            resource.getContents().add(root);
        }
        return resource;
    }

    @Test
    void theImportingCatalogIsServedWhenItStandsFirst() {
        Catalog[] catalogs = salesImportingMasterData();
        assertThat(EmfMappingProvider.servedCatalog(resource(catalogs[0], catalogs[1]))).isSameAs(catalogs[0]);
    }

    @Test
    void theImportingCatalogIsServedWhenItStandsLast() {
        Catalog[] catalogs = salesImportingMasterData();
        assertThat(EmfMappingProvider.servedCatalog(resource(catalogs[1], catalogs[0]))).isSameAs(catalogs[0]);
    }

    @Test
    void theOnlyCatalogIsServed() {
        Catalog sales = catalog("Sales");
        assertThat(EmfMappingProvider.servedCatalog(resource(sales))).isSameAs(sales);
    }

    @Test
    void twoCatalogsThatDoNotImportEachOtherAreRefused() {
        assertThatThrownBy(() -> EmfMappingProvider.servedCatalog(resource(catalog("North"), catalog("South"))))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("memory:/catalog.xmi")
                .hasMessageContaining("North").hasMessageContaining("South");
    }

    @Test
    void aFileWithoutCatalogIsRefused() {
        assertThatThrownBy(() -> EmfMappingProvider.servedCatalog(resource()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("memory:/catalog.xmi");
    }
}
