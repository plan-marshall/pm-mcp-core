/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The archive tombstone's record and codec keep parity with {@code archive-tombstone.schema.json}: the members and
 * required lists are the file's in order, both the plan and the epic tombstone validate, a tombstone naming both or
 * neither of {@code plan_id} and {@code epic_id} is refused naming both members, and the records round-trip.
 */
@EnableGeneratorController
@DisplayName("Archive tombstone schema parity")
class ArchiveTombstoneSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/archive-tombstone.schema.json";
    private static final Path FILE = Path.of("archive/plan/deleted.json");

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    @Test
    @DisplayName("the codec's members and required members are the file's, in schema order")
    void members() {
        assertAll("the members",
                () -> assertEquals(ArchiveTombstone.MEMBERS, SchemaParity.properties(schema()),
                        "the members are the file's in order"),
                () -> assertEquals(ArchiveTombstone.REQUIRED, SchemaParity.required(schema()),
                        "the required members are the file's in order"),
                () -> assertEquals(Boolean.FALSE, schema().get("additionalProperties"),
                        "the tombstone object is closed"));
    }

    @Test
    @DisplayName("plan and epic tombstones the codec writes validate and round-trip")
    void writtenTombstonesValidate() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var endedAt = Instant.parse("2026-12-10T10:00:00Z");
        var deletedAt = Instant.parse("2026-12-19T11:00:00Z");
        var plan = ArchiveTombstone.plan(planId, "Plan", "merged", endedAt, deletedAt, "cln-0001");
        var epic = ArchiveTombstone.epic(epicId, "Epic", "completed", endedAt, deletedAt, "cln-0001");

        assertAll("the two tombstones",
                () -> assertValid(validator, plan),
                () -> assertValid(validator, epic),
                () -> assertEquals(plan, ArchiveTombstone.read(FILE, ArchiveTombstone.write(plan)),
                        "the plan tombstone round-trips"),
                () -> assertEquals(epic, ArchiveTombstone.read(FILE, ArchiveTombstone.write(epic)),
                        "the epic tombstone round-trips"));
    }

    private static void assertValid(Schema validator, ArchiveTombstone tombstone) {
        var written = new String(ArchiveTombstone.write(tombstone), UTF_8);
        var violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();
        assertEquals(List.of(), violations, "the written tombstone has no schema violation");
    }

    @Test
    @DisplayName("a tombstone naming both or neither id is refused naming both members")
    void bothOrNeitherIsRefused() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var at = Instant.parse("2026-12-10T10:00:00Z");
        var both = assertThrows(IllegalArgumentException.class,
                () -> new ArchiveTombstone(ArchiveTombstone.FORMAT_VERSION, planId, epicId, "t", "merged", null, at, at,
                        "cln-0001"), "both ids are refused");
        var neither = assertThrows(IllegalArgumentException.class,
                () -> new ArchiveTombstone(ArchiveTombstone.FORMAT_VERSION, null, null, "t", null, null, at, at,
                        "cln-0001"), "neither id is refused");
        assertAll("the refusal",
                () -> assertTrue(both.getMessage().contains("plan_id") && both.getMessage().contains("epic_id"),
                        "both members are named"),
                () -> assertTrue(neither.getMessage().contains("plan_id") && neither.getMessage().contains("epic_id"),
                        "both members are named"));
    }
}
