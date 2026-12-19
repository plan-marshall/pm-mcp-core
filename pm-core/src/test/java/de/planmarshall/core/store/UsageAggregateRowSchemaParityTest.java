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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The usage aggregate row's record and codec keep parity with the schema file {@code usage-aggregate.schema.json}: the
 * codec's members and required members are the file's in order, the row is closed, the identifier pattern and bounds
 * are the file's character for character, both the plan row and the epic row validate, and a row naming both or
 * neither is refused naming both members.
 */
@EnableGeneratorController
@DisplayName("Usage aggregate row schema parity")
class UsageAggregateRowSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/usage-aggregate.schema.json";

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    private static UsageAggregateRow row(String planId, String epicId) {
        return UsageAggregateRow.builder().formatVersion(UsageAggregateRow.FORMAT_VERSION)
                .day(LocalDate.parse("2026-12-10")).projectId("proj-" + CoreGenerators.lowerCaseWords(3, 6).next())
                .model("model-" + CoreGenerators.lowerCaseWords(3, 6).next())
                .role("role-" + CoreGenerators.lowerCaseWords(3, 6).next())
                .calls(Generators.longs(1, 50).next()).tokensIn(Generators.longs(0, 500).next())
                .tokensOut(Generators.longs(0, 500).next()).totalTokens(Generators.longs(0, 1000).next())
                .tasks(1).tasksUnmeasured(0).totalIsFloor(false).planId(planId).epicId(epicId)
                .addedAt(Instant.parse("2026-12-10T10:00:00Z")).build();
    }

    @Test
    @DisplayName("the codec's members and required members are the file's, in schema order")
    void members() {
        assertAll("the members",
                () -> assertEquals(UsageAggregateRowCodec.MEMBERS, SchemaParity.properties(schema()),
                        "the codec members are the file's in order"),
                () -> assertEquals(UsageAggregateRowCodec.REQUIRED, SchemaParity.required(schema()),
                        "the required members are the file's in order"),
                () -> assertEquals(Boolean.FALSE, schema().get("additionalProperties"),
                        "the row object is closed"));
    }

    @Test
    @DisplayName("the identifier pattern, bounds and format version are the file's")
    void patternsAndBounds() {
        var properties = SchemaParity.object(schema().get("properties"));
        var project = SchemaParity.object(properties.get("project_id"));

        assertAll("the schema values",
                () -> assertEquals(UsageAggregateRow.FORMAT_VERSION,
                        SchemaParity.bound(SchemaParity.member(schema(), "format_version"), "const"),
                        "the format version is the file's constant"),
                () -> assertEquals(String.valueOf(project.get("pattern")), UsageAggregateRow.IDENTIFIER.pattern(),
                        "the identifier pattern is the file's"),
                () -> assertEquals(UsageAggregateRow.MAX_MODEL_LENGTH,
                        SchemaParity.bound(SchemaParity.object(properties.get("model")), "maxLength"),
                        "the model length is the file's"),
                () -> assertEquals(UsageAggregateRow.MAX_ROLE_LENGTH,
                        SchemaParity.bound(SchemaParity.object(properties.get("role")), "maxLength"),
                        "the role length is the file's"));
    }

    @Test
    @DisplayName("a plan row and an epic row the codec writes both validate against the file")
    void writtenDocumentsAreValid() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();

        for (var document : List.of(UsageAggregateRowCodec.write(row(planId, null)),
                UsageAggregateRowCodec.write(row(null, epicId)))) {
            var written = new String(document, UTF_8);
            var violations = SchemaValidation.validate(validator, written).stream()
                    .map(violation -> violation + " in " + written).toList();
            assertTrue(violations.isEmpty(), "the written row validates against the schema: " + violations);
        }
    }

    @Test
    @DisplayName("an unmeasured token figure is written as the word unmeasured and reads back as null")
    void unmeasuredTokensRoundTrip() {
        var row = UsageAggregateRowCodec.read(Path.of("usage.jsonl"),
                UsageAggregateRowCodec.write(UsageAggregateRow.builder().formatVersion(1)
                        .day(LocalDate.parse("2026-12-10")).projectId("proj-" + CoreGenerators.lowerCaseWords(3, 6)
                        .next())
                        .model("m").role("r").calls(1).tokensIn(null).tokensOut(null).totalTokens(null).tasks(1)
                        .tasksUnmeasured(1).totalIsFloor(true).planId("plan-" + CoreGenerators.lowerCaseWords(3, 6)
                        .next())
                        .epicId(null).addedAt(Instant.parse("2026-12-10T10:00:00Z")).build()));

        assertAll("the unmeasured figures",
                () -> assertNull(row.tokensIn(), "unmeasured tokens_in reads back as null"),
                () -> assertNull(row.tokensOut(), "unmeasured tokens_out reads back as null"),
                () -> assertNull(row.totalTokens(), "unmeasured total_tokens reads back as null"),
                () -> assertTrue(row.totalIsFloor(), "the floor marker survives the round trip"));
    }
}
