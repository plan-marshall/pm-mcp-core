/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.verify.GoldenFindings;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * Pins every finding of the static verifier over the unit fixtures the loaders read (PM-IMPL-5): the default units
 * of {@code unit-fixtures/defaults/}, verified together as {@link DefaultUnitLoader} verifies them, and the units of
 * {@code unit-fixtures/product-registries/}, each verified alone against the registries of the product. A golden file
 * holds every violation and every advisory with its rule, its place and its message.
 */
// The golden files and the fixture paths are the contract of this test.
@DisplayName("Golden findings of the unit fixtures")
class UnitGoldenTest {

    private static final String DEFAULTS = "unit-fixtures/defaults";

    private static final String PRODUCT_REGISTRIES = "unit-fixtures/product-registries";

    private static List<String> list(String directory) {
        var url = Objects.requireNonNull(UnitGoldenTest.class.getClassLoader().getResource(directory), directory);
        try (var files = Files.list(Path.of(url.toURI()))) {
            return files.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(".pmwf")).sorted()
                    .map(name -> directory + "/" + name).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static WorkflowDefinition parse(String resource) {
        try (var in = UnitGoldenTest.class.getClassLoader().getResourceAsStream(resource)) {
            var source = new String(Objects.requireNonNull(in, resource).readAllBytes(), StandardCharsets.UTF_8);
            return assertInstanceOf(ParseResult.Parsed.class,
                    WorkflowParser.parse(resource, source, UnitOrigin.DEFAULT), "the unit fixture follows the grammar")
                    .definition();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // The counts are those of the fixture directories the golden files were recorded over.
    @Test
    @DisplayName("Should cover every unit fixture of the loaders")
    void shouldCoverEveryFixture() {
        assertEquals(List.of(18, 7), List.of(list(DEFAULTS).size(), list(PRODUCT_REGISTRIES).size()),
                "the fixture directories hold the recorded units");
    }

    @Test
    @DisplayName("Should report the recorded findings for the default units, verified together")
    void shouldKeepTheFindingsOfTheDefaultUnits() {
        Map<String, WorkflowDefinition> units = new LinkedHashMap<>();
        list(DEFAULTS).forEach(resource -> units.put(resource, parse(resource)));
        var validator = UnitFixtures.context().validator(units.values(), List.of());

        var findings = units.entrySet().stream()
                .map(unit -> GoldenFindings.section(unit.getKey(), validator.verify(unit.getValue())))
                .collect(Collectors.joining("\n"));

        GoldenFindings.assertGolden("defaults", findings);
    }

    @Test
    @DisplayName("Should report the recorded findings for the units of the product registries, each alone")
    void shouldKeepTheFindingsOfTheProductRegistryUnits() {
        var context = ProductRegistries.context(InvariantFixtures.registry(), List.of());

        var findings = list(PRODUCT_REGISTRIES).stream().map(resource -> {
            var unit = parse(resource);
            return GoldenFindings.section(resource, context.validator(List.of(unit), List.of()).verify(unit));
        }).collect(Collectors.joining("\n"));

        GoldenFindings.assertGolden("product-registries", findings);
    }
}
