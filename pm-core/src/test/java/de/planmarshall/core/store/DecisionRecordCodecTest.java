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
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.core.store.DecisionRecord.Channel;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Event;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Measurement;
import de.planmarshall.core.store.DecisionRecord.Measurement.Comparator;
import de.planmarshall.core.store.DecisionRecord.Measurement.Source;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.DecisionVote.Outcome;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The decision record and its codec (Store Schemas § Decision Log): the two forms {@code decided} and {@code
 * corrected}, every decider kind of the decision-log subset, and the strict refusals of an unknown member, a member of
 * the other form and a missing required member.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the builder chains inside the assertions are the values under test
@DisplayName("Decision record codec")
class DecisionRecordCodecTest {

    private static final Path FILE = Path.of("decision-log.jsonl");
    private static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final String DIGEST = "a".repeat(64);
    private static final String HEAD = "0123456789abcdef0123456789abcdef01234567";

    static DecisionRecord decided(DeciderKind kind) {
        var decider = switch (kind) {
            case SERVER_RULE -> Decider.builder().kind(kind).rule("measure.overlap").build();
            case ROLE -> Decider.builder().kind(kind).role("review").harness("opencode").model("model-x")
                    .effort("high").queueTaskId("qt-0123456789abcdef").build();
            case QUORUM -> Decider.builder().kind(kind).votes(List.of(
                    new DecisionVote("review", false, "opencode", "model-x", "qt-0123456789abcdef",
                            Outcome.SUBMITTED, "keep", 80, "the simpler option"),
                    new DecisionVote("implement", true, null, null, null, null, "keep", 70, "bounded"))).build();
            case OPERATOR -> Decider.builder().kind(kind).channel(Channel.WEB).deviceId("dev-0123456789ab")
                    .answer(DecisionRecord.AnswerKind.CHOSEN)
                    // The ids are the wire format of the schema file.
                    .afterChat(new QuestionRecord.ChatReference("chat-0123456789abcdef", "t-0001")).build();
            case FACT -> throw new IllegalArgumentException("fact is not a decision-log kind");
        };
        return DecisionRecord.builder()
                .event(Event.DECIDED)
                .decisionId("D-0001")
                .declarationDigest(DIGEST)
                .decisionPoint("outline.change-type")
                .stateId("phase-3-outline")
                .subject(new Subject(SubjectKind.QUESTION, "Q-001"))
                .decisionKind(DecisionKind.APPROACH)
                .decider(decider)
                .evidence(new Evidence(DIGEST, List.of("pm://plan/p/question/Q-001")))
                .options(List.of("keep", "drop"))
                .confidence(75)
                .measurements(List.of(Measurement.builder().name("overlap_paths").value(BigDecimal.valueOf(2))
                        .comparator(Comparator.GE).threshold(BigDecimal.valueOf(2)).source(Source.UNIT)
                        .key("core.change-type").unitDigest(DIGEST).build()))
                .choice("keep")
                .reason("below_threshold")
                .rationale("the measured overlap stays below the threshold")
                .headSha(HEAD)
                .follows("D-0003")
                .cause(null)
                .ref(null)
                .at(AT)
                .build();
    }

    static DecisionRecord corrected() {
        return DecisionRecord.builder()
                .event(Event.CORRECTED)
                .decisionId("D-0001")
                .declarationDigest(null)
                .decisionPoint(null)
                .stateId(null)
                .subject(null)
                .decisionKind(null)
                .decider(Decider.builder().kind(DeciderKind.OPERATOR).waiverId("W-1").build())
                .evidence(null)
                .options(null)
                .confidence(null)
                .measurements(null)
                .choice("drop")
                .reason(null)
                .rationale("the operator corrected the choice")
                .headSha(null)
                .follows(null)
                .cause(Cause.OVERRIDDEN)
                .ref("W-1")
                .at(AT)
                .build();
    }

    private static DecisionRecord read(byte[] document) {
        return DecisionRecordCodec.read(FILE, document);
    }

    @Test
    @DisplayName("a decided record round-trips for every decider kind of the decision-log subset")
    void decidedRoundTripsPerKind() {
        for (var kind : DeciderKind.DECISION_LOG_SUBSET) {
            var decisionRecord = decided(kind);
            var written = DecisionRecordCodec.write(decisionRecord);
            var readBack = read(written);

            assertAll("the decided record of kind " + kind.wireName(),
                    () -> assertEquals(decisionRecord, readBack,
                            "the decided record should round-trip for " + kind.wireName()),
                    () -> assertTrue(new String(written, UTF_8).startsWith("{\"format_version\":1,\"event\":\"decided\""),
                            "the decided record should open with format_version and event"));
        }
    }

    @Test
    @DisplayName("a corrected record round-trips")
    void correctedRoundTrips() {
        var decisionRecord = corrected();

        var readBack = read(DecisionRecordCodec.write(decisionRecord));

        assertAll(
                () -> assertEquals(decisionRecord, readBack, "the corrected record should round-trip"),
                () -> assertTrue(new String(DecisionRecordCodec.write(decisionRecord), UTF_8)
                        .contains("\"cause\":\"overridden\",\"ref\":\"W-1\""),
                        "the correction should write its cause and ref"));
    }

    @Test
    @DisplayName("a generated decision record round-trips through the codec")
    void generatedRecordRoundTrips() {
        var decisionRecord = CoreGenerators.decisionRecords().next();

        var readBack = read(DecisionRecordCodec.write(decisionRecord));

        assertEquals(decisionRecord, readBack, "the generated decision record should round-trip");
    }

    @Test
    @DisplayName("a corrected record refuses head_sha on construction and when read")
    void correctedRefusesHeadSha() {
        var written = new String(DecisionRecordCodec.write(corrected()), UTF_8);
        var withHead = written.replace("\"at\":", "\"head_sha\":null,\"at\":");

        var readRefusal = assertThrows(StoreRefusal.class, () -> read(withHead.getBytes(UTF_8)),
                "head_sha on a corrected record should be refused");
        var buildRefusal = assertThrows(IllegalArgumentException.class,
                () -> corrected().toBuilder().headSha(HEAD).build(),
                "head_sha on a constructed corrected record should be refused");

        assertAll(
                () -> assertTrue(readRefusal.getMessage().contains("head_sha"),
                        "the read refusal should name head_sha"),
                () -> assertTrue(buildRefusal.getMessage().contains("head_sha"),
                        "the constructor refusal should name head_sha"));
    }

    @Test
    @DisplayName("absent votes are omitted and explicit null votes are refused")
    void votesAbsentOmittedAndNullRefused() {
        var written = new String(DecisionRecordCodec.write(decided(DeciderKind.ROLE)), UTF_8);
        var withNull = written.replace("\"kind\":\"role\",", "\"kind\":\"role\",\"votes\":null,");

        var refusal = assertThrows(StoreRefusal.class, () -> read(withNull.getBytes(UTF_8)),
                "explicit null votes should be refused");

        assertAll(
                () -> assertFalse(written.contains("\"votes\""), "absent votes should be omitted"),
                () -> assertTrue(refusal.getMessage().contains("votes"), "the refusal should name votes"));
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("an unknown member is refused naming it")
        void unknownMemberIsRefused() {
            var written = new String(DecisionRecordCodec.write(decided(DeciderKind.ROLE)), UTF_8);
            var document = written.replace("}", ",\"surprise\":1}");
            var refusal = assertThrows(StoreRefusal.class, () -> read(document.getBytes(UTF_8)),
                    "an unknown member should be refused");

            assertTrue(refusal.getMessage().contains("surprise"), "the refusal should name the unknown member");
        }

        @Test
        @DisplayName("a member of the other form is refused naming it")
        void memberOfTheOtherFormIsRefused() {
            var decidedDocument = new String(DecisionRecordCodec.write(decided(DeciderKind.ROLE)), UTF_8)
                    .replace("\"at\":", "\"cause\":\"reverted\",\"at\":");
            var correctedDocument = new String(DecisionRecordCodec.write(corrected()), UTF_8)
                    .replace("\"at\":", "\"decision_point\":\"outline.change-type\",\"at\":");

            assertAll(
                    () -> assertTrue(assertThrows(StoreRefusal.class,
                                    () -> read(decidedDocument.getBytes(UTF_8)),
                                    "cause on a decided record should be refused").getMessage().contains("cause"),
                            "the refusal should name cause"),
                    () -> assertTrue(assertThrows(StoreRefusal.class,
                                    () -> read(correctedDocument.getBytes(UTF_8)),
                                    "decision_point on a corrected record should be refused").getMessage()
                                    .contains("decision_point"),
                            "the refusal should name decision_point"));
        }

        @Test
        @DisplayName("a missing required member is refused naming it")
        void missingRequiredMemberIsRefused() {
            var decidedDocument = new String(DecisionRecordCodec.write(decided(DeciderKind.ROLE)), UTF_8);
            var withoutPoint = decidedDocument.replace("\"decision_point\":\"outline.change-type\",", "");
            var correctedDocument = new String(DecisionRecordCodec.write(corrected()), UTF_8);
            var withoutCause = correctedDocument.replace("\"cause\":\"overridden\",", "");

            assertAll(
                    () -> assertTrue(assertThrows(StoreRefusal.class,
                                    () -> read(withoutPoint.getBytes(UTF_8)),
                                    "a decided record without decision_point should be refused").getMessage()
                                    .contains("decision_point"),
                            "the refusal should name decision_point"),
                    () -> assertTrue(assertThrows(StoreRefusal.class,
                                    () -> read(withoutCause.getBytes(UTF_8)),
                                    "a corrected record without cause should be refused").getMessage().contains("cause"),
                            "the refusal should name cause"));
        }

        @Test
        @DisplayName("fact is refused as a decider kind of the log naming it")
        void factIsRefusedByTheLogSubset() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> Decider.builder().kind(DeciderKind.FACT).build(),
                    "fact should be refused as a decision-log decider");

            assertTrue(refusal.getMessage().contains("fact"), "the refusal should name fact");
        }

        @Test
        @DisplayName("an old decider name is refused naming the value")
        void oldDeciderNameIsRefused() {
            var document = new String(DecisionRecordCodec.write(decided(DeciderKind.ROLE)), UTF_8)
                    .replace("\"kind\":\"role\"", "\"kind\":\"model\"");
            var refusal = assertThrows(StoreRefusal.class, () -> read(document.getBytes(UTF_8)),
                    "an old decider name should be refused");

            assertTrue(refusal.getMessage().contains("model"), "the refusal should name the refused value");
        }

        @Test
        @DisplayName("the decider admits only the members of its kind")
        void deciderAdmitsOnlyItsKindMembers() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> Decider.builder().kind(DeciderKind.ROLE).channel(Channel.CLI).build(),
                    "a role decider should refuse the operator's channel");

            assertTrue(refusal.getMessage().contains("channel") || refusal.getMessage().contains("role"),
                    "the refusal should name the foreign member or kind");
        }
    }

    @Test
    @DisplayName("the declared schema enums are the closed values of the record")
    void schemaEnumsAreTheClosedValues() {
        var schema = SchemaParity.load("de/planmarshall/core/store/decision-record.schema.json");
        var decider = SchemaParity.object(SchemaParity.object(schema.get("$defs")).get("decider"));
        var deciderProps = SchemaParity.object(decider.get("properties"));
        var subject = SchemaParity.object(SchemaParity.member(schema, "subject"));
        var measurements = SchemaParity.object(SchemaParity.member(schema, "measurements"));
        var measurementProps = SchemaParity.object(SchemaParity.object(measurements.get("items")).get("properties"));

        assertAll(
                () -> assertEquals(SchemaParity.values(SchemaParity.member(schema, "event")),
                        SchemaParity.wireNames(Event.values(), Event::wireName),
                        "the event values should equal the schema enum"),
                () -> assertEquals(SchemaParity.values(
                                SchemaParity.object(subject.get("properties")).get("kind")),
                        SchemaParity.wireNames(SubjectKind.values(), SubjectKind::wireName),
                        "the subject kinds should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "decision_kind"),
                        SchemaParity.wireNames(DecisionKind.values(), DecisionKind::wireName),
                        "the decision kinds should equal the schema enum"),
                () -> assertEquals(SchemaParity.values(deciderProps.get("kind")),
                        DeciderKind.DECISION_LOG_SUBSET.stream().map(DeciderKind::wireName)
                                .collect(Collectors.toUnmodifiableSet()),
                        "the decider kinds should equal the decision-log subset"),
                () -> assertEquals(SchemaParity.enumOf(schema, "cause"),
                        SchemaParity.wireNames(Cause.values(), Cause::wireName),
                        "the causes should equal the schema enum"),
                () -> assertEquals(SchemaParity.values(deciderProps.get("channel")),
                        SchemaParity.wireNames(Channel.values(), Channel::wireName),
                        "the channels should equal the schema enum"),
                () -> assertEquals(SchemaParity.values(measurementProps.get("comparator")),
                        SchemaParity.wireNames(Comparator.values(), Comparator::wireName),
                        "the comparators should equal the schema enum"),
                () -> assertEquals(SchemaParity.values(measurementProps.get("source")),
                        SchemaParity.wireNames(Source.values(), Source::wireName),
                        "the measurement sources should equal the schema enum"));
    }
}
