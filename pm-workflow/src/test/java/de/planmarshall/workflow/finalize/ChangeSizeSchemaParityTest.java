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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.SchemaResource;
import org.jspecify.annotations.Nullable;

/**
 * The size the writer puts into {@code references.json} against the schema that holds it
 * ({@code de/planmarshall/core/store/references.schema.json}): the four members the writer replaces are the schema's
 * size members, in schema order; every one of them is nullable; the state the size is shown under is a value of the
 * schema's {@code state} enum; a measured size satisfies each member's declared type, minimum and pattern; and every
 * unmeasured state writes {@code null} to all four, which is the schema's "the head is null unless the state is
 * measured" rule.
 * <p>
 * There is no JSON-Schema engine on this module's class path, and by the operator's decision of 2026-11-08
 * ({@code runtime-schema-validation}) a stored record is not validated against its schema at run time: the schema files
 * serve the tests. This test therefore checks the writer against the schema's own declarations, member by member, with
 * a schema {@code pattern} applied as a {@code find}, the way a validator applies it. It says what it does not cover:
 * the full document — the required top-level members and the closed objects beside {@code realized_state} — is not run
 * through an engine here.
 */
@EnableGeneratorController
@DisplayName("ChangeSize and the references schema")
class ChangeSizeSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/references.schema.json";

    private static final String NULL = "null";

    private static final Map<?, ?> REALIZED_STATE = SchemaResource.object(
            SchemaResource.object(SchemaResource.load(SCHEMA).get("properties")).get("realized_state"));

    private static final Map<?, ?> PROPERTIES = SchemaResource.object(REALIZED_STATE.get("properties"));

    static List<String> unmeasuredStates() {
        return states().stream().filter(state -> !ChangeSize.MEASURED_STATE.equals(state)).toList();
    }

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
    @DisplayName("a measured size satisfies the declared type, minimum and pattern of each member")
    void aMeasuredSizeSatisfiesTheDeclarations() {
        var size = new ChangeSize(aCommit(), Generators.integers(0, 5_000).next(),
                Generators.integers(0, 50_000).next(), Generators.integers(0, 50_000).next());
        var pattern = Pattern.compile(String.valueOf(SchemaResource.object(PROPERTIES.get(ChangeSize.MEMBER_HEAD))
                .get("pattern")));

        var updated = size.applyTo(capturedState(ChangeSize.MEASURED_STATE));

        assertAll(
                () -> assertTrue(pattern.matcher(Objects.requireNonNull(size.head())).find(),
                        "the head matches the schema pattern"),
                () -> satisfied(ChangeSize.MEMBER_HEAD, updated.get(ChangeSize.MEMBER_HEAD)),
                () -> satisfied(ChangeSize.MEMBER_FILES_TOTAL, updated.get(ChangeSize.MEMBER_FILES_TOTAL)),
                () -> satisfied(ChangeSize.MEMBER_INSERTIONS_TOTAL, updated.get(ChangeSize.MEMBER_INSERTIONS_TOTAL)),
                () -> satisfied(ChangeSize.MEMBER_DELETIONS_TOTAL, updated.get(ChangeSize.MEMBER_DELETIONS_TOTAL)));
    }

    @Test
    @DisplayName("an unmeasured state writes null to every size member")
    void anUnmeasuredStateCarriesNoSize() {
        var states = unmeasuredStates();
        var carrying = new ArrayList<String>();
        var missing = new ArrayList<String>();
        for (var state : states) {
            var capture = capturedState(state);
            ChangeSize.SIZE_MEMBERS.forEach(capture::remove);
            var updated = ChangeSize.unmeasured().applyTo(capture);
            if (ChangeSize.SIZE_MEMBERS.stream().anyMatch(member -> updated.get(member) != null)) {
                carrying.add(state);
            }
            if (!updated.keySet().containsAll(ChangeSize.SIZE_MEMBERS)) {
                missing.add(state);
            }
        }

        assertAll(
                () -> assertFalse(states.isEmpty(), "the schema names an unmeasured state"),
                () -> assertEquals(List.of(), carrying, "no unmeasured state carries a size"),
                () -> assertEquals(List.of(), missing, "every unmeasured state writes the members"));
    }

    @Test
    @DisplayName("the schema forces the head to null unless the state is measured")
    void theSchemaForcesTheHeadNull() {
        var conditional = SchemaResource.object(SchemaResource.array(REALIZED_STATE.get("allOf")).getFirst());
        var otherwise = SchemaResource.object(SchemaResource.object(conditional.get("else")).get("properties"));
        var head = SchemaResource.object(otherwise.get(ChangeSize.MEMBER_HEAD));

        assertAll(
                () -> assertEquals(NULL, String.valueOf(head.get("type")), "the schema forces the head to null"),
                () -> assertNull(ChangeSize.unmeasured().applyTo(capturedState("not_captured"))
                        .get(ChangeSize.MEMBER_HEAD), "the writer writes the null the schema forces"));
    }

    @Test
    @DisplayName("the writer writes only members the schema declares")
    void theWriterWritesOnlyDeclaredMembers() {
        var declared = PROPERTIES.keySet();
        var capture = capturedState(ChangeSize.MEASURED_STATE);
        ChangeSize.SIZE_MEMBERS.forEach(capture::remove);

        var updated = new ChangeSize(aCommit(), 1, 2, 0).applyTo(capture);

        assertEquals(declared, updated.keySet(), "the written members are the declared ones");
    }

    private static void satisfied(String member, @Nullable Object value) {
        var declaration = SchemaResource.object(PROPERTIES.get(member));
        var actual = switch (value) {
            case null -> NULL;
            case Integer _ -> "integer";
            case String _ -> "string";
            default -> "other";
        };

        assertAll(
                () -> assertTrue(types(member).contains(actual), "the member carries a declared type"),
                () -> assertTrue(!(value instanceof Integer number)
                        || number >= minimum(declaration), "the member is at least the minimum"));
    }

    private static List<String> types(String member) {
        return SchemaResource.array(SchemaResource.object(PROPERTIES.get(member)).get("type")).stream()
                .map(String::valueOf).toList();
    }

    private static int minimum(Map<?, ?> declaration) {
        return ((Number) SchemaResource.object(declaration).get("minimum")).intValue();
    }

    private static List<String> states() {
        return SchemaResource.array(SchemaResource.object(PROPERTIES.get(ChangeSize.MEMBER_STATE)).get("enum")).stream()
                .map(String::valueOf).toList();
    }

    private static Map<String, @Nullable Object> capturedState(String state) {
        var captured = new LinkedHashMap<String, @Nullable Object>();
        captured.put(ChangeSize.MEMBER_STATE, state);
        captured.put("cause", null);
        captured.put("base_ref", aCommit());
        captured.put("base_commits_behind", Generators.integers(0, 40).next());
        captured.put("captured_at", Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()).toString());
        captured.put(ChangeSize.MEMBER_HEAD, null);
        captured.put(ChangeSize.MEMBER_FILES_TOTAL, null);
        captured.put(ChangeSize.MEMBER_INSERTIONS_TOTAL, null);
        captured.put(ChangeSize.MEMBER_DELETIONS_TOTAL, null);
        return captured;
    }

    /** @return a full commit name, the schema's forty lowercase hex digits */
    private static String aCommit() {
        var text = new StringBuilder(40);
        for (var index = 0; index < 40; index++) {
            text.append(Character.forDigit(Generators.integers(0, 15).next(), 16));
        }
        return text.toString();
    }
}
