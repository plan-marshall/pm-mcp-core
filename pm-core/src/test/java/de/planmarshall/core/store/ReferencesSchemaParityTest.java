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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ReferencesRecord.CapturedChanges;
import de.planmarshall.core.store.ReferencesRecord.CapturedPath;
import de.planmarshall.core.store.ReferencesRecord.Derived;
import de.planmarshall.core.store.ReferencesRecord.Phase;
import de.planmarshall.core.store.ReferencesRecord.Provenance;
import de.planmarshall.core.store.ReferencesRecord.RealizedRename;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;

/**
 * The parity of {@link ReferencesCodec} and {@link ReferencesRecord} with the {@code references.schema.json} file:
 * the top-level members in schema order, the required members the codec enforces, the enums' wire names, and the
 * nested objects' member orders.
 */
@EnableGeneratorController
@DisplayName("References schema parity")
class ReferencesSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/references.schema.json";

    private static String sha() {
        var text = new StringBuilder(40);
        for (var index = 0; index < 40; index++) {
            text.append(Character.forDigit(Generators.integers(0, 15).next(), 16));
        }
        return text.toString();
    }

    private static String path() {
        return "pm-core/src/main/java/" + Generators.letterStrings(4, 10).next() + ".java";
    }

    private static ReferencesRecord fullRecord() {
        var expected = path();
        var conditional = path();
        var readOnly = path();
        var at = Instant.parse("2026-12-21T10:15:30Z");
        return ReferencesRecord.builder()
                .declaredFiles(List.of(expected, conditional))
                .derivedFiles(new Derived(List.of(expected), List.of(conditional), List.of(readOnly)))
                .unplannedChanges(List.of(UnplannedChange.builder().path(path()).provenance(Provenance.LOOP_BACK)
                        .taskId("TASK-002").loopBackIteration(1).phase(Phase.PHASE_SANITY_CHECK).recordedAt(at)
                        .build()))
                .realizedFiles(List.of(path()))
                .realizedRenames(List.of(new RealizedRename("a.txt", "b.txt")))
                .realizedState(RealizedState.builder().state(State.MEASURED).baseRef(sha()).baseCommitsBehind(1)
                        .capturedAt(at).head(sha()).filesTotal(1).insertionsTotal(2).deletionsTotal(3).build())
                .capturedChanges(CapturedChanges.builder().capturedAt(at).snapshotSha(sha()).baseRef(sha())
                        .paths(List.of(new CapturedPath(path(), " M", "deleted"))).commitsAhead(List.of(sha()))
                        .build())
                .build();
    }

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    private static List<String> enumStrings(Object declaration, String field) {
        return SchemaParity.array(SchemaParity.object(declaration).get(field)).stream().map(String::valueOf).toList();
    }

    @Test
    @DisplayName("the written members follow the schema's order")
    void writtenMembersFollowSchemaOrder() {
        var document = SchemaParity.document(ReferencesCodec.write(fullRecord()));

        assertEquals(SchemaParity.properties(schema()), SchemaParity.members(document),
                "The full record writes the schema's members in order");
    }

    @Test
    @DisplayName("the codec requires exactly the schema's required members")
    void codecRequiresTheSchemaRequiredMembers() {
        var required = SchemaParity.requiredByCodec(ReferencesCodec.write(fullRecord()), ReferencesCodec::read);

        assertEquals(Set.copyOf(SchemaParity.required(schema())), required,
                "The codec refuses the absence of the schema's required members");
    }

    @Test
    @DisplayName("the enums carry the schema's wire values")
    void enumsMatchSchema() {
        var document = SchemaParity.document(ReferencesCodec.write(fullRecord()));
        var realized = SchemaParity.object(document.get("realized_state"));
        var unplanned = SchemaParity.object(SchemaParity.array(document.get("unplanned_changes")).getFirst());
        var realizedProperties = SchemaParity.object(
                SchemaParity.member(schema(), "realized_state").get("properties"));
        var unplannedProperties = SchemaParity.object(
                SchemaParity.member(schema(), "unplanned_changes").get("items")).get("properties");

        assertAll("The schema parity",
                () -> assertEquals(Set.copyOf(enumStrings(realizedProperties.get("state"), "enum")),
                        SchemaParity.wireNames(State.values(), State::wireName),
                        "The realized states are the schema's enum"),
                () -> assertEquals(Set.copyOf(enumStrings(
                                SchemaParity.object(unplannedProperties).get("provenance"), "enum")),
                        SchemaParity.wireNames(Provenance.values(), Provenance::wireName),
                        "The provenances are the schema's enum"),
                () -> assertEquals(Set.copyOf(enumStrings(
                                SchemaParity.object(unplannedProperties).get("phase"), "enum")),
                        SchemaParity.wireNames(Phase.values(), Phase::wireName),
                        "The phases are the schema's enum"),
                () -> assertTrue(realized.containsKey("state"), "The realized state writes its state"));
    }

    @Test
    @DisplayName("the nested members follow the schema's nested order")
    void nestedMembersFollowSchemaOrder() {
        var document = SchemaParity.document(ReferencesCodec.write(fullRecord()));
        var realized = SchemaParity.object(document.get("realized_state"));
        var derived = SchemaParity.object(document.get("derived_files"));
        var unplanned = SchemaParity.object(SchemaParity.array(document.get("unplanned_changes")).getFirst());
        var captured = SchemaParity.object(document.get("captured_changes"));
        var capturedPath = SchemaParity.object(SchemaParity.array(captured.get("paths")).getFirst());

        var schema = schema();
        var unplannedItem = SchemaParity.object(SchemaParity.member(schema, "unplanned_changes").get("items"));
        var capturedSchema = SchemaParity.member(schema, "captured_changes");
        var capturedPathsSchema = SchemaParity.object(
                SchemaParity.object(capturedSchema.get("properties")).get("paths"));
        var capturedPathItem = SchemaParity.object(capturedPathsSchema.get("items"));

        assertAll("The nested order",
                () -> assertEquals(SchemaParity.properties(SchemaParity.member(schema, "realized_state")),
                        SchemaParity.members(realized),
                        "The realized_state writes its members in schema order"),
                () -> assertEquals(SchemaParity.properties(SchemaParity.member(schema, "derived_files")),
                        SchemaParity.members(derived),
                        "The derived_files write its keys in schema order"),
                () -> assertEquals(SchemaParity.properties(unplannedItem), SchemaParity.members(unplanned),
                        "An unplanned change writes its members in schema order"),
                () -> assertEquals(SchemaParity.properties(capturedSchema), SchemaParity.members(captured),
                        "The captured_changes write its members in schema order"),
                () -> assertEquals(SchemaParity.properties(capturedPathItem), SchemaParity.members(capturedPath),
                        "A captured path writes its members in schema order"));
    }
}
