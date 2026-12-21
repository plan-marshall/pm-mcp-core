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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.store.ReferencesCodec;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.Cause;
import de.planmarshall.core.store.ReferencesRecord.Derived;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;

/**
 * The typed {@code realized_state} update of {@code ChangeSize} against the references schema: the four size members
 * are the schema's last four realized_state members in schema order, the measured state is a schema enum value, a
 * measured size fills the typed state with matching types, and every unmeasured state writes null to all four.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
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
    @DisplayName("a measured size satisfies the schema declarations of every member")
    void aMeasuredSizeSatisfiesTheDeclarations() {
        var size = new ChangeSize(aCommit(), Generators.integers(0, 5_000).next(),
                Generators.integers(0, 50_000).next(), Generators.integers(0, 50_000).next());
        var state = RealizedState.builder()
                .state(State.MEASURED)
                .baseRef(aCommit())
                .baseCommitsBehind(Generators.integers(0, 40).next())
                .capturedAt(Instant.parse("2026-12-21T10:15:30Z"))
                .build();

        var updated = size.applyTo(state);

        for (var member : ChangeSize.SIZE_MEMBERS) {
            var declaration = SchemaResource.object(PROPERTIES.get(member));
            var value = valueOf(updated, member).orElse(null);
            var actual = value == null ? NULL : value instanceof Integer ? "integer" : "string";
            var declaredTypes = types(member);
            assertAll("The schema declaration of " + member,
                    () -> assertTrue(declaredTypes.contains(actual), "the member carries a declared type"),
                    () -> assertTrue(!(value instanceof Integer number) || declaration.get("minimum") == null
                            || number >= minimum(declaration), "the member is at least the minimum"));
            if (declaration.get("pattern") != null) {
                assertTrue(Pattern.compile(String.valueOf(declaration.get("pattern")))
                        .matcher(String.valueOf(value)).find(), "the member matches the schema pattern");
            }
        }
        assertAll("The typed update",
                () -> assertEquals(state.baseRef(), updated.baseRef(), "the base reference survives"),
                () -> assertEquals(state.baseCommitsBehind(), updated.baseCommitsBehind(),
                        "the commits behind survive"),
                () -> assertEquals(state.capturedAt(), updated.capturedAt(), "the capture instant survives"));
    }

    @Test
    @DisplayName("the schema forces the head to null unless the state is measured")
    void theSchemaForcesTheHeadNull() {
        var conditional = SchemaResource.object(SchemaResource.array(REALIZED_STATE.get("allOf")).getFirst());
        var otherwise = SchemaResource.object(SchemaResource.object(conditional.get("else")).get("properties"));
        var head = SchemaResource.object(otherwise.get(ChangeSize.MEMBER_HEAD));

        assertAll("The schema head rule",
                () -> assertEquals(NULL, String.valueOf(head.get("type")), "the schema forces the head to null"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> RealizedState.builder().state(State.UNRESOLVED).cause(Cause.PENDING).head(aCommit())
                                .build(), "the typed unmeasured state refuses a non-null head"),
                () -> assertNull(ChangeSize.unmeasured().applyTo(ReferencesRecord.RealizedState.notCaptured())
                        .head(), "the writer writes the null the schema forces"));
    }

    @Test
    @DisplayName("the writer writes only members the schema declares and keeps the rest")
    void theWriterWritesOnlyDeclaredMembers() {
        var declared = Set.copyOf(PROPERTIES.keySet().stream().map(String::valueOf).toList());
        var state = RealizedState.builder().state(State.UNRESOLVED).cause(Cause.PENDING).baseRef(aCommit())
                .baseCommitsBehind(2).capturedAt(Instant.parse("2026-12-21T10:15:30Z")).build();

        var updated = ChangeSize.unmeasured().applyTo(state);
        var references = ReferencesRecord.builder()
                .declaredFiles(List.of()).derivedFiles(Derived.empty()).unplannedChanges(List.of())
                .realizedFiles(List.of()).realizedRenames(List.of()).realizedState(updated)
                .capturedChanges(null).build();
        var document = SchemaResource.object(
                SchemaResource.parse(new String(ReferencesCodec.write(references), UTF_8)));
        var encoded = SchemaResource.object(document.get("realized_state"));
        var emitted = Set.copyOf(encoded.keySet().stream().map(String::valueOf).toList());

        assertAll("The declared members",
                () -> assertEquals(declared, emitted, "The encoded members match the schema"),
                () -> assertEquals(state.state(), updated.state(), "the realized state survives"),
                () -> assertEquals(state.cause(), updated.cause(), "the realized cause survives"),
                () -> assertEquals(state.baseRef(), updated.baseRef(), "the base reference survives"),
                () -> assertEquals(state.baseCommitsBehind(), updated.baseCommitsBehind(),
                        "the commits behind survive"),
                () -> assertEquals(state.capturedAt(), updated.capturedAt(), "the capture instant survives"),
                () -> assertNull(updated.head(), "the head stays null in the typed state"),
                () -> assertNull(updated.filesTotal(), "the file count stays null"));
    }

    @Test
    @DisplayName("every unmeasured state in the schema enum writes null to all four size members")
    void anUnmeasuredStateCarriesNoSize() {
        var unmeasured = states().stream().filter(state -> !ChangeSize.MEASURED_STATE.equals(state)).toList();

        assertFalse(unmeasured.isEmpty(), "the schema names an unmeasured state");
        for (var stateName : unmeasured) {
            var state = State.fromWireName(stateName).orElseThrow();
            var realized = RealizedState.builder()
                    .state(state)
                    .cause(state == State.UNRESOLVED ? Cause.PENDING : null)
                    .baseRef(aCommit())
                    .baseCommitsBehind(0)
                    .capturedAt(Instant.parse("2026-12-21T10:15:30Z"))
                    .build();
            var updated = ChangeSize.unmeasured().applyTo(realized);

            assertAll("The unmeasured state " + stateName,
                    () -> assertNull(updated.head(), "the head is null while unmeasured"),
                    () -> assertNull(updated.filesTotal(), "the file count is null"),
                    () -> assertNull(updated.insertionsTotal(), "the insertions are null"),
                    () -> assertNull(updated.deletionsTotal(), "the deletions are null"));
        }
    }

    private static Optional<Object> valueOf(RealizedState state, String member) {
        return Optional.ofNullable(switch (member) {
            case ChangeSize.MEMBER_HEAD -> state.head();
            case ChangeSize.MEMBER_FILES_TOTAL -> state.filesTotal();
            case ChangeSize.MEMBER_INSERTIONS_TOTAL -> state.insertionsTotal();
            case ChangeSize.MEMBER_DELETIONS_TOTAL -> state.deletionsTotal();
            default -> throw new IllegalArgumentException("Not a size member: " + member);
        });
    }

    private static List<String> types(String member) {
        return SchemaResource.array(SchemaResource.object(PROPERTIES.get(member)).get("type")).stream()
                .map(String::valueOf).toList();
    }

    private static int minimum(Map<?, ?> declaration) {
        return ((Number) SchemaResource.object(declaration).get("minimum")).intValue();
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
