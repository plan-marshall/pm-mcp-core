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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;
import de.planmarshall.core.store.SelfReviewRoundRecord.Outcome;
import de.planmarshall.core.store.SelfReviewRoundRecord.Scope;
import de.planmarshall.core.store.SelfReviewRoundRecord.Site;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The line of a self-review round (PM-WF-29, PM-IMPL-2): the record, the codec and
 * {@code self-review-round.schema.json} agree, a round that was not reviewed never reads as clean, and only a full
 * round without a blocking finding closes the step. The member names and the enumeration values are the wire contract.
 */
@EnableGeneratorController
@DisplayName("The line of a self-review round")
class SelfReviewRoundCodecTest {

    private static final String SCHEMA = "de/planmarshall/core/store/self-review-round.schema.json";
    private static final Path FILE = Path.of(SelfReviewRoundLog.FILE_NAME);

    private SelfReviewRoundRecord round;

    @BeforeEach
    void createRound() {
        round = CoreGenerators.selfReviewRounds().next();
    }

    private static String written(SelfReviewRoundRecord round) {
        return new String(SelfReviewRoundCodec.write(round), UTF_8);
    }

    private static void assertRoundTrip(SelfReviewRoundRecord round) {
        var violations = SchemaValidation.validate(SchemaValidation.compile(SchemaResource.text(SCHEMA)),
                written(round));
        assertAll(
                () -> assertEquals(List.of(), violations, "the written line fits the schema"),
                () -> assertEquals(round, SelfReviewRoundCodec.read(FILE, SelfReviewRoundCodec.write(round)),
                        "the line reads back as it was written"));
    }

    @Test
    @DisplayName("the members of the codec are those of the schema, in its order, and every one is required")
    void parity() {
        var schema = SchemaParity.load(SCHEMA);
        var site = SchemaParity.object(SchemaParity.member(schema, "findings").get("items"));

        assertAll(
                () -> assertEquals(SelfReviewRoundCodec.MEMBERS, SchemaParity.properties(schema),
                        "the members in the order of the schema"),
                () -> assertEquals(SchemaParity.properties(schema), SchemaParity.required(schema),
                        "the schema requires every member"),
                () -> assertEquals(SelfReviewRoundCodec.MEMBERS,
                        SchemaParity.members(SelfReviewRoundCodec.write(round)), "the codec writes every member"),
                () -> assertEquals(new TreeSet<>(SelfReviewRoundCodec.MEMBERS),
                        SchemaParity.requiredByCodec(SelfReviewRoundCodec.write(round), SelfReviewRoundCodec::read),
                        "the codec refuses a line without a member"),
                () -> assertEquals(SelfReviewRoundCodec.SITE_MEMBERS, SchemaParity.properties(site),
                        "the members of a finding in order"),
                () -> assertEquals(SchemaParity.properties(site), SchemaParity.required(site),
                        "the schema requires every finding member"));
    }

    @Test
    @DisplayName("the enumerations of the record are those of the schema")
    void enumerations() {
        var schema = SchemaParity.load(SCHEMA);

        assertAll(
                () -> assertEquals(SchemaParity.enumOf(schema, "scope"),
                        SchemaParity.wireNames(Scope.values(), Scope::wireName), "the scopes of the schema"),
                () -> assertEquals(SchemaParity.enumOf(schema, "outcome"),
                        SchemaParity.wireNames(Outcome.values(), Outcome::wireName), "the outcomes of the schema"),
                () -> assertEquals(SchemaParity.enumOf(schema, "verdict"),
                        SchemaParity.wireNames(RoundOutcome.values(), RoundOutcome::wireName),
                        "the verdicts of the schema"));
    }

    @Test
    @DisplayName("a delta round with findings, a clean full round and one that did not run are written and read")
    void roundTrips() {
        assertRoundTrip(round);
        assertRoundTrip(clean());
        assertRoundTrip(clean().toBuilder().verdict(RoundOutcome.CLEAN_UNVERIFIED).build());
        assertRoundTrip(notReviewed(Outcome.NOT_RUN));
        assertRoundTrip(notReviewed(Outcome.NOT_COVERED));
        assertRoundTrip(round.toBuilder().findings(List.of(new Site("f-1", null, null, false, 0))).build());
    }

    private SelfReviewRoundRecord clean() {
        return round.toBuilder().scope(Scope.FULL).anchor(null).verdict(RoundOutcome.CLEAN).findings(List.of())
                .mayClose(true).unknownTargetClass(null).build();
    }

    private SelfReviewRoundRecord notReviewed(Outcome outcome) {
        return round.toBuilder().outcome(outcome).reason("zero_detectors").verdict(null).findings(List.of()).build();
    }

    @Test
    @DisplayName("the counts are those of the findings")
    void counts() {
        assertAll(
                () -> assertEquals(2, round.findingsTotal(), "the round has two findings"),
                () -> assertEquals(1, round.findingsSelfSeeded(), "one finding is self-seeded"),
                () -> assertEquals(1, round.repeatSites(), "one finding is a repeat site"),
                () -> assertFalse(round.findings().getLast().repeatSite(), "the other site is a new one"));
    }

    static Stream<Arguments> contradictions() {
        return Stream.<Arguments>of(
                refused("a delta round that closes", each -> each.toBuilder().verdict(RoundOutcome.CLEAN)
                        .findings(List.of()).mayClose(true).build()),
                refused("a round with findings that closes", each -> each.toBuilder().scope(Scope.FULL)
                        .anchor(null).mayClose(true).build()),
                refused("a clean full round that stays open", each -> each.toBuilder().scope(Scope.FULL)
                        .anchor(null).verdict(RoundOutcome.CLEAN).findings(List.of()).build()),
                refused("a round not run with a verdict", each -> each.toBuilder().outcome(Outcome.NOT_RUN)
                        .reason("not_submitted").build()),
                refused("a round not covered without a reason", each -> each.toBuilder()
                        .outcome(Outcome.NOT_COVERED).verdict(null).build()),
                refused("a reviewed round without a verdict", each -> each.toBuilder().verdict(null).build()),
                refused("a delta round without an anchor", each -> each.toBuilder().anchor(null).build()),
                refused("a full round with an anchor", each -> each.toBuilder().scope(Scope.FULL).build()),
                refused("findings that are not named", each -> each.toBuilder().findings(List.of()).build()),
                refused("a total below the round", each -> each.toBuilder().cohortSizeTotal(0).build()),
                refused("a short commit id", each -> each.toBuilder().base("abc123").build()),
                refused("a round before the first", each -> each.toBuilder().round(0).build()),
                refused("an empty name", each -> each.toBuilder().domains(List.of("")).build()),
                refused("a negative count", each -> each.toBuilder().consumersNotDerived(-1).build()),
                refused("a note that is too long", each -> each.toBuilder()
                        .observedOutOfSurface(List.of("x".repeat(SelfReviewRoundRecord.MAX_NOTE + 1))).build()));
    }

    private static Arguments refused(String name, UnaryOperator<SelfReviewRoundRecord> change) {
        return Arguments.of(name, change);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("contradictions")
    @DisplayName("a round whose parts contradict each other is refused")
    void contradiction(String name, UnaryOperator<SelfReviewRoundRecord> change) {
        assertThrows(IllegalArgumentException.class, () -> change.apply(round), "%s is refused".formatted(name));
    }

    @ParameterizedTest(name = "{1}")
    @CsvSource(delimiter = '|', textBlock = """
            "findings_total":2      | "findings_total":1
            "findings_self_seeded":1 | "findings_self_seeded":0
            "scope":"delta"         | "scope":"partial"
            "outcome":"reviewed"    | "outcome":"clean"
            "verdict":"findings"    | "verdict":"fine"
            "may_close":false       | "may_close":true
            "repeat_count":1        | "repeat_count":-1
            "repeat_count":1        | "repeat_count":1,"note":"x"
            "format_version":1      | "format_version":2
            """, quoteCharacter = '\'')
    @DisplayName("a line that does not have the one shape of a round is refused")
    void refusedLine(String from, String to) {
        var line = written(round);
        var changed = line.replace(from, to).getBytes(UTF_8);

        assertTrue(line.contains(from), "the line holds what is changed");
        assertThrows(StoreRefusal.class, () -> SelfReviewRoundCodec.read(FILE, changed),
                "the changed line is refused");
    }

    @Test
    @DisplayName("a site names a file and a line that exists")
    void site() {
        assertThrows(IllegalArgumentException.class, () -> new Site("f-1", "", 1, false, 0),
                "a site without a path is refused");
        assertThrows(IllegalArgumentException.class, () -> new Site("f-1", "A.java", 0, false, 0),
                "a line below one is refused");
        assertThrows(IllegalArgumentException.class, () -> new Site("f-1", null, 1, false, 0),
                "a line without a file is refused");
    }

    @ParameterizedTest
    @EnumSource(Outcome.class)
    @DisplayName("every outcome is found by its name, and another name is none")
    void wireNames(Outcome outcome) {
        assertEquals(outcome, Outcome.fromWireName(outcome.wireName()).orElseThrow(), "the outcome by its name");
        assertTrue(Outcome.fromWireName("clean").isEmpty(), "clean is no outcome of a round");
    }

    @ParameterizedTest
    @EnumSource(Scope.class)
    @DisplayName("every scope is found by its name, and another name is none")
    void scopeNames(Scope scope) {
        assertEquals(scope, Scope.fromWireName(scope.wireName()).orElseThrow(), "the scope by its name");
        assertTrue(Scope.fromWireName("partial").isEmpty(), "a round has no other scope");
    }
}
