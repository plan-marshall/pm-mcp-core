/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.corpus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.role.corpus.CorpusValidator;

/**
 * The corpus this module ships is valid (PM-WORK-6, PM-TEST-6): {@link CorpusValidator} accepts every item, a broken
 * item is refused, and the artifact holds no source manifest, overlay, attribution or other file of a public set.
 */
// This class carries no datum of its own: the corpus it validates is the only input, and the broken item is cut from it.
@DisplayName("Model verification corpus")
class CorpusValidationTest {

    private static final String ROOT_PROPERTY = "pm.corpus.root";

    private static Path corpusRoot() {
        return Path.of(System.getProperty(ROOT_PROPERTY));
    }

    private static List<Path> items(Path root) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile)
                    .filter(file -> file.getFileName().toString().endsWith(".json"))
                    .sorted()
                    .toList();
        }
    }

    @Test
    @DisplayName("every item of the corpus is valid")
    void everyItemIsValid() throws Exception {
        assertFalse(items(corpusRoot()).isEmpty(), "the corpus holds items, so the validation is not vacuous");

        var violations = new CorpusValidator(corpusRoot()).validate();

        assertEquals(List.of(), violations, "the corpus reports no violation");
    }

    @Test
    @DisplayName("a broken item fails the validation")
    void brokenItemFails(@TempDir Path temp) throws Exception {
        var copy = temp.resolve("corpus");
        copyTree(corpusRoot(), copy);
        var victim = items(copy).stream().filter(file -> !copy.relativize(file).startsWith("context")).findFirst()
                .orElseThrow();
        var text = Files.readString(victim, StandardCharsets.UTF_8);
        var broken = text.replaceFirst("\"id\"\\s*:\\s*\"[^\"]*\"", "\"id\": \"not-the-path\"");
        assertNotEquals(text, broken, "the control changed the item, so it tests something");
        Files.writeString(victim, broken, StandardCharsets.UTF_8);

        var violations = new CorpusValidator(copy).validate();

        assertFalse(violations.isEmpty(), "an item whose id differs from its path is a violation");
    }

    @Test
    @DisplayName("the corpus holds no copy of the item schema, which pm-core carries once")
    void noSchemaCopy() throws Exception {
        try (Stream<Path> files = Files.walk(corpusRoot())) {
            var found = files.filter(file -> file.getFileName().toString().endsWith(".schema.json")
                    || "schema".equals(file.getFileName().toString())).toList();

            assertTrue(found.isEmpty(), "the corpus holds items and context only");
        }
    }

    @Test
    @DisplayName("every item names the item schema by its id")
    void everyItemNamesTheSchemaId() throws Exception {
        var named = 0;
        for (var item : items(corpusRoot())) {
            if (!corpusRoot().relativize(item).startsWith("context")) {
                var text = Files.readString(item, StandardCharsets.UTF_8);
                assertTrue(text.contains("\"$schema\": \"" + CorpusValidator.ITEM_SCHEMA_ID + "\""),
                        "the item " + item + " names the item schema by its id");
                named++;
            }
        }
        assertTrue(named > 0, "the check saw items");
    }

    @Test
    @DisplayName("no file of a public set is shipped")
    void noPublicSetIsShipped() throws Exception {
        try (Stream<Path> files = Files.walk(corpusRoot())) {
            var found = files.filter(file -> {
                var name = file.getFileName().toString();
                return "manifest.json".equals(name) || "overlay.json".equals(name) || "ATTRIBUTION.md".equals(name)
                        || "sources".equals(name);
            }).toList();

            assertTrue(found.isEmpty(), "the corpus holds no manifest, overlay or attribution of a public set");
        }
    }

    private static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            files.forEach(source -> {
                try {
                    var target = to.resolve(from.relativize(source).toString());
                    if (Files.isDirectory(source)) {
                        Files.createDirectories(target);
                    } else {
                        Files.copy(source, target);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
    }
}
