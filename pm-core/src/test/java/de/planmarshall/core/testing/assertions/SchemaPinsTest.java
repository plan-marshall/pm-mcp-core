/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.assertions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.assertions.SchemaPins.Pin;

/**
 * The controls of the schema pin check. The change under an unchanged version is the matched pair of every module's
 * {@code ConfigFileKindPinTest}; here are the versions, the reasons, the population and the table of kinds. The schema
 * texts and the findings are the contract.
 */
@DisplayName("Schema pins")
class SchemaPinsTest {

    private static final String NAME = "fixture.schema.json";
    private static final String VERSION_1 = "{\"format_version\":{\"type\":\"integer\",\"const\":1}}";
    private static final String VERSION_2 = "{\"format_version\":{\"type\":\"integer\",\"const\":2}}";
    private static final String UNVERSIONED = "{\"type\":\"object\"}";

    @TempDir
    Path repository;

    private Path resources;

    @BeforeEach
    void createResources() throws Exception {
        resources = Files.createDirectories(repository.resolve("resources"));
    }

    private static String digest(String schema) {
        return SchemaPins.digest(schema.getBytes(StandardCharsets.UTF_8));
    }

    private List<String> findings(String schema, Pin pin, String... first) throws Exception {
        Files.writeString(resources.resolve(NAME), schema);
        return SchemaPins.findings(resources, Map.of(NAME, pin), List.of(first), repository);
    }

    @Test
    @DisplayName("a new version passes with its own pin and first digest, and fails with those of the old one")
    void newVersion() throws Exception {
        var old = NAME + " 1 " + digest(VERSION_1);
        var bumped = new Pin(2, digest(VERSION_2), null, null);

        assertEquals(List.of(), findings(VERSION_2, bumped, old, NAME + " 2 " + digest(VERSION_2)),
                "a new version with its line should pass");
        assertEquals(List.of(NAME + ": version 2 has no first digest"), findings(VERSION_2, bumped, old),
                "a new version without its line should fail");
        assertEquals(List.of(NAME + ": the schema declares version 2, the pin 1"),
                findings(VERSION_2, Pin.of(digest(VERSION_2)), NAME + " 1 " + digest(VERSION_2)),
                "a pin of the old version should fail");
    }

    @Test
    @DisplayName("an ADR counts below the repository only, not beside it and not by an absolute path")
    void adrOfTheRepository() throws Exception {
        var inside = Files.createDirectories(repository.resolve("checkout"));
        var schemas = Files.createDirectories(inside.resolve("resources"));
        Files.writeString(schemas.resolve(NAME), VERSION_1);
        var first = List.of(NAME + " 1 " + digest(VERSION_2));
        var text = "The digest is " + digest(VERSION_1) + ".";
        var outside = Files.writeString(repository.resolve("001-decides.adoc"), text);
        Files.writeString(inside.resolve("001-decides.adoc"), text);
        var refused = NAME + ": the pin names an ADR that is no file of the repository: ";

        for (var adr : List.of("../001-decides.adoc", outside.toAbsolutePath().toString())) {
            assertEquals(List.of(refused + adr), SchemaPins.findings(schemas,
                            Map.of(NAME, Pin.changed(adr, digest(VERSION_1))), first, inside),
                    "an ADR outside the repository should fail");
        }
        assertEquals(List.of(), SchemaPins.findings(schemas,
                        Map.of(NAME, Pin.changed("001-decides.adoc", digest(VERSION_1))), first, inside),
                "an ADR of the repository should pass");
    }

    @Test
    @DisplayName("a schema without a version needs a reason, and no first digest")
    void unversionedSchema() throws Exception {
        assertEquals(List.of(), findings(UNVERSIONED, Pin.unversioned("a type plus codec", digest(UNVERSIONED))),
                "a stated reason should pass");
        assertEquals(List.of(NAME + ": a schema without format_version needs a stated reason"),
                findings(UNVERSIONED, Pin.unversioned(" ", digest(UNVERSIONED))), "a blank reason should fail");
        assertEquals(List.of(NAME + ": the schema declares no format_version, the pin version 1"),
                findings(UNVERSIONED, Pin.of(digest(UNVERSIONED)), NAME + " 1 " + digest(UNVERSIONED)),
                "a version the schema does not declare should fail");
    }

    @Test
    @DisplayName("a schema without a pin and a pin without a schema are both reported")
    void population() throws Exception {
        Files.writeString(resources.resolve(NAME), UNVERSIONED);

        assertEquals(List.of(NAME + ": missing from the pin", "ghost.schema.json: the pinned schema is missing"),
                SchemaPins.findings(resources, Map.of("ghost.schema.json", Pin.of(digest(VERSION_1))), List.of(),
                        repository), "both sides of the population are held");
    }

    @Test
    @DisplayName("an unreadable line and a second digest of one version are reported, a comment is not")
    void firstDigestLines() throws Exception {
        var line = NAME + " 1 " + digest(VERSION_1);

        assertEquals(List.of("no line of the first digests: " + NAME,
                        "a version has two first digests: " + NAME + " 1"),
                findings(VERSION_1, Pin.of(digest(VERSION_1)), "# a comment", "", line, NAME,
                        NAME + " 1 " + digest(VERSION_2)), "a broken list should not pass unseen");
    }

    @Test
    @DisplayName("the kinds are read from the table's section alone, and a missing section is refused")
    void kindsOfTheTable() throws Exception {
        var directory = Files.createDirectories(repository.resolve("doc/specification/domain-extensions"));
        var document = directory.resolve("06-configuration.adoc");
        Files.writeString(document, """
                `pm-core/src/main/resources/before.schema.json`

                [#config-file-kinds]
                `pm-core/src/main/resources/a/in.schema.json`, `other-pm-core/src/main/resources/b/no.schema.json`

                [#next]
                `pm-core/src/main/resources/after.schema.json`
                """);

        assertEquals(Set.of("a/in.schema.json"), SchemaPins.kindsOfTheTable("pm-core", repository),
                "only the section of the table should count");
        assertEquals(Set.of("a/in.schema.json", "after.schema.json", "before.schema.json"),
                SchemaPins.kindsOfTheSpecification("pm-core", repository), "the whole document should count here");
        Files.writeString(document, "no section");
        assertThrows(IllegalStateException.class, () -> SchemaPins.kindsOfTheTable("pm-core", repository),
                "a renamed section should not read as no kinds");
    }
}
