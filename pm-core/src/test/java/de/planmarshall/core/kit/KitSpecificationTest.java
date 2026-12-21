/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;

/**
 * The plain-name id correction of the specification (PLAN-KIT-06 deliverable 1): the kit item id row, the levels and
 * project-kit wording, the package index row and the unchanged id grammar and schema patterns. The literals below are
 * the contract strings of the specification.
 */
@DisplayName("Kit plain-name specification correction")
class KitSpecificationTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of("../doc", path), StandardCharsets.UTF_8);
    }

    private static String between(String text, String start, String end) {
        var begin = text.indexOf(start);
        assertTrue(begin >= 0, "The specification carries the start marker");
        var finish = text.indexOf(end, begin + start.length());
        return finish < 0 ? text.substring(begin) : text.substring(begin, finish);
    }

    @Test
    @DisplayName("the id-kit-item row gives the plain name as id and the display form")
    void idKitItemRowGivesThePlainName() throws Exception {
        var identifiers = read("specification/identifiers/02-registry-stores-to-web.adoc");
        var row = between(identifiers, "|[[id-kit-item]]", "\n\n");
        var extension = between(identifiers, "|[[id-extension-skill-name]]", "\n\n");

        assertAll("the id-kit-item correction",
                () -> assertTrue(row.contains("^[a-z][a-z0-9-]{1,47}$"),
                        "The kit item id grammar is unchanged"),
                () -> assertTrue(row.contains("plain name"),
                        "The row names the shipped skill's plain name as its id"),
                () -> assertTrue(row.contains("display form"),
                        "The row makes the shipped form a display form only"),
                () -> assertTrue(row.contains("name_taken"),
                        "The row states the extension skill refusal for a shipped name"),
                () -> assertTrue(extension.contains("name_taken"),
                        "The extension skill name row still states name_taken"));
    }

    @Test
    @DisplayName("the levels and project-kit wording name the three plain-name members")
    void levelsAndProjectKitNameThePlainNameMembers() throws Exception {
        var levels = read("specification/kits/04-levels-and-selection.adoc");
        var local = read("specification/store-schemas/08-project-configuration-local.adoc");

        assertAll("the plain-name members wording",
                () -> assertTrue(levels.contains("`items`, `switched_off` and `replacements`"),
                        "The levels specification names the three members"),
                () -> assertTrue(levels.contains("plain-name"),
                        "The levels specification states they hold plain-name ids"),
                () -> assertTrue(local.contains("[[project-kit]]"),
                        "The local configuration names the project-kit anchor"),
                () -> assertTrue(local.contains("plain-name"),
                        "The local configuration states plain-name ids"));
    }

    @Test
    @DisplayName("the package index row names PLAN-KIT-12 and is no longer wholly done")
    void packageIndexRowNamesPlanKit12() throws Exception {
        var index = read("plans/README.adoc");
        var row = between(index, "|`kit-selection-data`", "\n\n");

        assertAll("the package index row",
                () -> assertFalse(row.contains("`done`"),
                        "The kit-selection-data row no longer reads as done"),
                () -> assertTrue(row.contains("PLAN-KIT-12"),
                        "The row names PLAN-KIT-12 as the owner of deliverable 3"),
                () -> assertTrue(row.contains("kit-levels-engine"),
                        "The row names the kit-levels-engine row"),
                () -> assertTrue(index.contains("|`kit-levels-engine`"),
                        "The index carries the kit-levels-engine row"));
    }

    @Test
    @DisplayName("the id grammar and the kit schema patterns are not widened")
    void grammarAndSchemaPatternsAreNotWidened() {
        var schema = SchemaResource.text("de/planmarshall/core/config/local-config.schema.json");

        assertAll("the unchanged patterns",
                () -> assertTrue(schema.contains("\"pattern\": \"^[a-z][a-z0-9-]{1,47}$\""),
                        "The kit schema keeps the kit item id pattern"),
                () -> assertFalse(schema.contains("a-z0-9-]{1,63}"),
                        "The kit schema does not widen the item id pattern"));
    }
}
