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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The refusal test of the work package {@code decision-log-renames}: the real reader {@link WorkflowStatusCodec} with
 * the typed {@code amendments} member reads a status document whose amendment {@code source} is each of {@code user},
 * {@code model} and {@code refutation} and refuses it naming the value; the matched positive control accepts each of
 * {@code operator}, {@code role}, {@code quorum} and {@code fact}; and the {@code amendments[].source} enum of
 * {@code status.schema.json} is pinned to the wire names of the amendment subset of {@link DeciderKind}, derived from
 * that type at run time.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the builder chains inside the assertions are the values under test
@DisplayName("Status amendment source")
class StatusAmendmentSourceTest {

    private static final String SCHEMA = "de/planmarshall/core/store/status.schema.json";

    private static String amendmentDocument(String source) {
        var text = Generators.letterStrings(5, 20).next();
        var at = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        return WorkflowStatusCodecTest.WORKSPACE.replace("\"commit_attempt_caps\":null,",
                "\"commit_attempt_caps\":null,\"amendments\":[{\"amendment_id\":\"A-1\",\"at\":\"" + at
                        + "\",\"phase\":\"phase-5-execute\",\"source\":\"" + source
                        + "\",\"question_id\":null,\"text\":\"" + text
                        + "\",\"supersedes\":null,\"changes\":null}],");
    }

    @ParameterizedTest
    @ValueSource(strings = {"user", "model", "refutation"})
    @DisplayName("an old stored amendment source is refused by the codec naming the value")
    void oldSourceIsRefusedNamingTheValue(String old) {
        var document = amendmentDocument(old);

        var refusal = assertThrows(StoreRefusal.class,
                () -> WorkflowStatusCodec.read(WorkflowStatusCodecTest.FILE, document.getBytes(UTF_8)),
                "the old amendment source should be refused");

        assertTrue(refusal.getMessage().contains(old),
                "the refusal should name the refused value: " + old);
    }

    @ParameterizedTest
    @MethodSource("intentSubsetWireNames")
    @DisplayName("each source of the amendment subset is accepted as the matched positive control")
    void amendmentSubsetIsAccepted(String source) {
        var document = amendmentDocument(source);

        var status = WorkflowStatusCodec.read(WorkflowStatusCodecTest.FILE, document.getBytes(UTF_8));
        var written = new String(WorkflowStatusCodec.write(status), UTF_8);

        assertAll(
                () -> assertEquals(1, status.amendments().size(), "the amendment should be read typed"),
                () -> assertEquals(source, status.amendments().getFirst().source().wireName(),
                        "the source should round-trip as its wire name"),
                () -> assertEquals(document, written,
                        "the status document should round-trip byte for byte"));
    }

    @Test
    @DisplayName("the schema's amendments[].source enum is the wire names of the amendment subset at run time")
    void schemaEnumPinsToAmendmentSubset() {
        var schema = SchemaParity.load(SCHEMA);
        var amendments = SchemaParity.object(SchemaParity.member(schema, "amendments"));
        var items = SchemaParity.object(amendments.get("items"));
        var properties = SchemaParity.object(items.get("properties"));
        var source = SchemaParity.object(properties.get("source"));
        var schemaEnum = SchemaParity.array(source.get("enum")).stream().filter(Objects::nonNull)
                .map(String::valueOf).collect(Collectors.toUnmodifiableSet());
        var derived = DeciderKind.INTENT_SUBSET.stream().map(DeciderKind::wireName)
                .collect(Collectors.toUnmodifiableSet());

        assertEquals(derived, schemaEnum, "the schema source enum should equal the amendment subset");
    }

    private static Stream<String> intentSubsetWireNames() {
        return DeciderKind.INTENT_SUBSET.stream().map(DeciderKind::wireName);
    }
}
