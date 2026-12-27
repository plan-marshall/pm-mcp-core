/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.assertions.SchemaPins;
import de.planmarshall.core.testing.assertions.SchemaPins.Pin;

/**
 * Pins every schema of {@code pm-workflow} as a per-kind table of path, format version and SHA-256 (PM-WATCH-STORE-65),
 * checked by {@link SchemaPins}: an edit under an unchanged version fails, also when its new digest is pasted over the
 * pin, because the first digest of every version is kept in {@code schema-first-digests.txt}; it passes only with the
 * ADR that decided it, a file that names the new digest. A schema without a {@code format_version} is listed with its
 * stated reason or fails, and a schema file missing from the pin fails.
 */
@DisplayName("pm-workflow configuration file kind pin")
class ConfigFileKindPinTest {

    private static final String MODULE = "pm-workflow";
    /** The schema the matched pair copies and changes. */
    private static final String FIXTURE = "de/planmarshall/workflow/plan/composition-record.schema.json";
    private static final Map<String, Pin> PINS = pins();

    private static Map<String, Pin> pins() {
        var pins = new LinkedHashMap<String, Pin>();
        pins.put("de/planmarshall/workflow/model/job-result-v1.schema.json",
                Pin.unversioned("a job result is a type plus codec, not a versioned file kind",
                        "644ab67e35583b7c8889b89ed204933d601b8fad3fe131791c4c479d920f9501"));
        pins.put("de/planmarshall/workflow/plan/composition-record.schema.json",
                Pin.of("c988248eb381dcd72a55c82a31e90f2b25c25056f5cb6407468c9e674513b22d"));
        pins.put("de/planmarshall/workflow/plan/plan-instance-header.schema.json",
                Pin.of("56cfc253136c9393612601e0521737e21ca6f5870806e83f993df97b5edd69a7"));
        pins.put("de/planmarshall/workflow/question/decision-envelope-v1.schema.json",
                Pin.unversioned("a decision envelope is a type plus codec, not a versioned file kind",
                        "5e24f953ff8359039bfd388d6f833508653c6ed50ebc70cbd21e0834aa0e3e15"));
        pins.put("de/planmarshall/workflow/question/question-envelope-v1.schema.json",
                Pin.unversioned("a question envelope is a type plus codec, not a versioned file kind",
                        "12cc451adb7b457324af0b0c14e978ec7f2d6677b9fd623c9c1de76bb0bffdc7"));
        pins.put("de/planmarshall/workflow/screening/batch-v1.schema.json",
                new Pin(null, "ea66a6a70d7e97c8f084d954b149b303ee95b5645550b1955266463498177ed0",
                        "a screening batch is a type plus codec, not a versioned file kind",
                        "pm-workflow/doc/adr/workflow-screening/003-a-stored-source-is-screened-from-its-files-and-a-failure-is-no-verdict.adoc"));
        pins.put("de/planmarshall/workflow/screening/screen-verdict-v1.schema.json",
                Pin.unversioned("a screen verdict is a type plus codec, not a versioned file kind",
                        "37a00ae8f8026d46245778784fe24912a8203b23b1845a38a0b5a8200d90c8a7"));
        return Map.copyOf(pins);
    }

    @Test
    @DisplayName("Should pin every schema of the module with its version and digest")
    void shouldPinEverySchemaKind() throws Exception {
        assertEquals(List.of(), SchemaPins.findings(Path.of("src/main/resources"), PINS, firstDigests(),
                SchemaPins.REPOSITORY), "Every schema of the module should match its pin");
    }

    @Test
    @DisplayName("Should pin every kind the specification names")
    void shouldPinTheKindsOfTheSpecification() {
        var specified = SchemaPins.kindsOfTheSpecification(MODULE, SchemaPins.REPOSITORY);
        var table = SchemaPins.kindsOfTheTable(MODULE, SchemaPins.REPOSITORY);
        var otherModule = SchemaPins.kindsOfTheTable("pm-core", SchemaPins.REPOSITORY);

        assertFalse(otherModule.isEmpty(), "Control: the table should name schema files");
        assertEquals(Set.of(), without(table), "Every kind of the table should be pinned");
        assertFalse(specified.isEmpty(), "The specification should name schemas");
        assertEquals(Set.of(), without(specified), "Every specified schema should be pinned");
    }

    @Test
    @DisplayName("Should refuse a digest pasted over the pin of an unchanged version until an ADR names it")
    void shouldRefuseAPastedDigest(@TempDir Path temp) throws Exception {
        var resources = Files.createDirectories(temp.resolve("resources"));
        var schema = resources.resolve(FIXTURE.substring(FIXTURE.lastIndexOf('/') + 1));
        var name = schema.getFileName().toString();
        var content = Files.readString(Path.of("src/main/resources", FIXTURE), StandardCharsets.UTF_8);
        var first = List.of(name + " 1 " + SchemaPins.digest(content.getBytes(StandardCharsets.UTF_8)));
        Files.writeString(schema, content + "\n", StandardCharsets.UTF_8);
        var changed = SchemaPins.digest(Files.readAllBytes(schema));
        Files.writeString(temp.resolve("001-decides.adoc"), "The digest is " + changed + ".");
        Files.writeString(temp.resolve("002-other.adoc"), "Another decision.");
        var old = Pin.of(SchemaPins.digest(content.getBytes(StandardCharsets.UTF_8)));

        assertFalse(findings(resources, name, old, first, temp).isEmpty(), "An edited schema should fail its pin");
        assertEquals(List.of(name + ": changed under version 1 and the pin names no ADR"),
                findings(resources, name, Pin.of(changed), first, temp), "A pasted digest should fail without an ADR");
        assertEquals(1, findings(resources, name, Pin.changed("003-missing.adoc", changed), first, temp).size(),
                "An ADR that is no file should fail");
        assertEquals(1, findings(resources, name, Pin.changed("002-other.adoc", changed), first, temp).size(),
                "An ADR that does not name the digest should fail");
        assertEquals(List.of(), findings(resources, name, Pin.changed("001-decides.adoc", changed), first, temp),
                "The ADR that names the digest should pass");
    }

    private static List<String> findings(Path resources, String name, Pin pin, List<String> first, Path repository) {
        return SchemaPins.findings(resources, Map.of(name, pin), first, repository);
    }

    private static List<String> firstDigests() throws IOException {
        return Files.readAllLines(Path.of("src/test/resources/schema-first-digests.txt"), StandardCharsets.UTF_8);
    }

    private static Set<String> without(Set<String> kinds) {
        var missing = new TreeSet<>(kinds);
        missing.removeAll(PINS.keySet());
        return missing;
    }
}
