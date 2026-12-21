/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.store.ReferencesRecord;

/**
 * The typed {@code realized_state} update of {@code ChangeSize} against the references schema: the four size members
 * are the schema's last four realized_state members in schema order, the measured state is a schema enum value, a
 * measured size fills the typed state with matching types, and every unmeasured state writes null to all four.
 */
@EnableGeneratorController
@DisplayName("ChangeSize and the references schema")
class ChangeSizeSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/references.schema.json";
    private static final String NULL = "null";

    private static final Map<?, ?> REALIZED_STATE = SchemaResource.object(
            SchemaResource.object(SchemaResource.load(SCHEMA).get("properties")).get("realized_state"));
    private static final Map<?, ?> PROPERTIES = SchemaResource.object(REALIZED_STATE.get("properties"));

    @Test
    @DisplayName("the writer replaces the schema's last four realized_state members, in order")
    void replacesTheSchemaSizeMembers() {
        var declared = PROPERTIES.keySet().stream().map(String::valueOf).toList();
        var tail = declared.subList(declared.size() - ChangeSize.SIZE_MEMBERS.size(), declared.size());

        assertEquals(ChangeSize.SIZE_MEMBERS, tail, "the size members are the schema's last four");
    }

    @Test
    @DisplayName("every size member may be null in the schema")
    void everySizeMemberIsNullable() {
        var required = ChangeSize.SIZE_MEMBERS.stream().filter(member -> !types(member).contains(NULL)).toList();

        assertEquals(List.of(), required, "every size member admits null");
    }

    @Test
    @DisplayName("the state the size is shown under is a value of the schema enum")
    void theMeasuredStateIsASchemaValue() {
        assertTrue(states().contains(ChangeSize.MEASURED_STATE), "the measured state is the schema's value");
    }

    @Test
    @DisplayName("a measured size fills the typed measured state")
    void aMeasuredSizeFillsTheTypedState() {
        var size = new ChangeSize(aCommit(), Generators.integers(0, 5_000).next(),
                Generators.integers(0, 50_000).next(), Generators.integers(0, 50_000).next());
        var pattern = Pattern.compile(String.valueOf(
                SchemaResource.object(PROPERTIES.get(ChangeSize.MEMBER_HEAD)).get("pattern")));
        var state = ReferencesRecord.RealizedState.builder()
                .state(ReferencesRecord.State.MEASURED)
                .baseRef(aCommit())
                .baseCommitsBehind(Generators.integers(0, 40).next())
                .capturedAt(Instant.now())
                .build();

        var updated = size.applyTo(state);

        assertAll("The typed update",
                () -> assertTrue(pattern.matcher(Objects.requireNonNull(updated.head())).matches(),
                        "the head matches the schema pattern"),
                () -> assertEquals(size.filesTotal(), updated.filesTotal(), "the file count is written"),
                () -> assertEquals(size.insertionsTotal(), updated.insertionsTotal(), "the insertions are written"),
                () -> assertEquals(size.deletionsTotal(), updated.deletionsTotal(), "the deletions are written"),
                () -> assertEquals(state.baseRef(), updated.baseRef(), "the base reference survives"));
    }

    @Test
    @DisplayName("every unmeasured state writes null to all four size members")
    void anUnmeasuredStateCarriesNoSize() {
        for (var state : List.of(ReferencesRecord.RealizedState.unresolvedPending(),
                ReferencesRecord.RealizedState.notCaptured())) {
            var updated = ChangeSize.unmeasured().applyTo(state);

            assertAll("The unmeasured state",
                    () -> assertNull(updated.head(), "the head is null while unmeasured"),
                    () -> assertNull(updated.filesTotal(), "the file count is null"),
                    () -> assertNull(updated.insertionsTotal(), "the insertions are null"),
                    () -> assertNull(updated.deletionsTotal(), "the deletions are null"));
        }
    }

    private static List<String> types(String member) {
        return SchemaResource.array(SchemaResource.object(PROPERTIES.get(member)).get("type")).stream()
                .map(String::valueOf).toList();
    }

    private static List<String> states() {
        return SchemaResource.array(SchemaResource.object(PROPERTIES.get(ChangeSize.MEMBER_STATE)).get("enum"))
                .stream().map(String::valueOf).toList();
    }

    private static String aCommit() {
        var text = new StringBuilder(40);
        for (var index = 0; index < 40; index++) {
            text.append(Character.forDigit(Generators.integers(0, 15).next(), 16));
        }
        return text.toString();
    }
}
