/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package org.eclipse.daanse.rolap.mapping.instance.emf.tutorial.level.ifblankname;

import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;

import org.eclipse.daanse.olap.check.runtime.api.OlapCheckSuiteSupplier;
import org.eclipse.daanse.rolap.mapping.model.provider.CatalogMappingSupplier;
import org.eclipse.daanse.rolap.mapping.instance.api.CatalogTestInstance;
import org.eclipse.daanse.cwm.testkit.api.DatabaseSupplier;

public class IfBlankNameTestInstance implements CatalogTestInstance {

    @Override
    public String name() {
        return "tutorial.level.ifblankname";
    }

    @Override
    public CatalogMappingSupplier mappingSupplier() {
        return new CatalogSupplier();
    }

    @Override
    public OlapCheckSuiteSupplier checkSuiteSupplier() {
        return new CheckSuiteSupplier();
    }

    @Override
    public Map<String, URL> csvResources() {
        return new LinkedHashMap<>() {{
            put("Level_1", getClass().getResource("data/Level_1.csv"));
            put("Level_2_NULL", getClass().getResource("data/Level_2_NULL.csv"));
            put("Fact", getClass().getResource("data/Fact.csv"));
        }};
    }


    @Override
    public DatabaseSupplier databaseSupplier() {
        return new IfBlankNameDatabaseSupplier();
    }

}
