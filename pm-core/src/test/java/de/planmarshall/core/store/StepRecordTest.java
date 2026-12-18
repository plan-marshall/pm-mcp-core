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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The typed step records and firings of the workflow state store (Phase Workflows § Step Records, Re-Fire &amp;
 * Loop-Back Rules): the schema rules of the types and their round trip through the status codec.
 */
@EnableGeneratorController
@DisplayName("Step record and firing")
class StepRecordTest {

    private static final String HEAD = Generators.strings("0123456789abcdef", 40, 40).next();
    private static final String PREVIOUS_HEAD = Generators.strings("0123456789abcdef", 40, 40).next();
    private static final String JOB = "b-" + Generators.strings("0123456789abcdef", 16, 16).next();
    private static final String TASK = "qt-" + Generators.strings("0123456789abcdef", 16, 16).next();

    private static String hex(int length) {
        return Generators.strings("0123456789abcdef", length, length).next();
    }

    private static Firing firing() {
        return Firing.builder().firedAt(Instant.parse("2026-10-12T09:00:00Z"))
                .cause(Firing.Cause.FIRST).loopBackIteration(0).jobId(JOB).queueTaskIds(List.of(TASK))
                .outcome(Firing.Outcome.RUNNING).headAtCompletion(HEAD).productive(true)
                .refused("reason").proposals(List.of(new Firing.Proposal("SP-1", "a.java", "change", "why",
                Firing.Proposal.Disposition.OPEN)))
                .build();
    }

    private static StepRecord record() {
        return StepRecord.builder().outcome(StepRecord.Outcome.RUNNING).headAtCompletion(HEAD)
                .workPerformed(true).landingDelivery("verified").skipReason("reason")
                .skipBasis(new StepRecord.SkipBasis("CURRENT_SAME_HEAD", PREVIOUS_HEAD, HEAD, 2,
                        List.of("a.java")))
                .assuranceVerdict("checked").firings(List.of(firing())).build();
    }

    @Nested
    @DisplayName("the codec round trip")
    class Codec {

        @Test
        @DisplayName("a generated step record round-trips through the status document")
        void generatedRecordRoundTrips() {
            for (var index = 0; index < 5; index++) {
                var generated = CoreGenerators.stepRecords().next();
                var status = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.DOCUMENT)
                        .withSteps(Map.of("default:verify", generated));

                var bytes = WorkflowStatusCodec.write(status);
                var read = WorkflowStatusCodec.read(WorkflowStatusCodecTest.FILE, bytes);

                assertEquals(generated, read.steps().get("default:verify"),
                        "the typed step record round-trips through the codec");
            }
        }

        @Test
        @DisplayName("the typed steps are written in schema order and are no retained member")
        void typedStepsRoundTripCanonically() {
            var status = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.DOCUMENT)
                    .withSteps(Map.of("default:verify", record()));

            var written = new String(WorkflowStatusCodec.write(status), UTF_8);
            var read = WorkflowStatusCodec.read(WorkflowStatusCodecTest.FILE, written.getBytes(UTF_8));

            assertAll("Typed steps codec",
                    () -> assertTrue(written.contains("\"steps\":{\"default:verify\":{\"outcome\":\"running\""),
                            "the steps object is written as a typed member"),
                    () -> assertFalse(read.retained().containsKey("steps"),
                            "the steps member is typed, not retained"),
                    () -> assertEquals(record(), read.steps().get("default:verify"),
                            "the full record round-trips unchanged"));
        }

        @Test
        @DisplayName("an absent waiver reference and optional members are omitted and read back")
        void absentOptionalsAreOmitted() {
            var minimal = StepRecord.builder().outcome(StepRecord.Outcome.DONE)
                    .firings(List.of(Firing.builder().firedAt(Instant.parse("2026-10-12T09:00:00Z"))
                            .cause(Firing.Cause.FIRST).loopBackIteration(0).queueTaskIds(List.of())
                            .outcome(Firing.Outcome.DONE).proposals(List.of()).build()))
                    .build();
            var status = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.DOCUMENT)
                    .withSteps(Map.of("default:verify", minimal));

            var bytes = WorkflowStatusCodec.write(status);
            var read = WorkflowStatusCodec.read(WorkflowStatusCodecTest.FILE, bytes);

            assertAll("Minimal step record",
                    () -> assertEquals(minimal, read.steps().get("default:verify"),
                            "the minimal record round-trips"),
                    () -> assertFalse(new String(bytes, UTF_8).contains("queue_task_ids"),
                            "an empty queue task list is omitted"));
        }
    }

    @Nested
    @DisplayName("the schema rules")
    class Rules {

        @Test
        @DisplayName("a waived step requires its waiver id and another outcome refuses one")
        void waiverRules() {
            var waiver = StepRecord.builder().outcome(StepRecord.Outcome.WAIVED).waiverRef("W-1")
                    .firings(List.of(firing())).build();
            assertAll("Waiver rules",
                    () -> assertEquals("W-1", waiver.waiverRef(), "a waived step keeps its waiver id"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StepRecord.builder().outcome(StepRecord.Outcome.WAIVED)
                                    .firings(List.of(firing())).build(),
                            "a waived step without its waiver id is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StepRecord.builder().outcome(StepRecord.Outcome.DONE).waiverRef("W-1")
                                    .firings(List.of(firing())).build(),
                            "a non-waived step with a waiver id is refused"));
        }

        @Test
        @DisplayName("the step record refuses empty firings and malformed closed values")
        void stepRecordRefusals() {
            assertAll("Step record refusals",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StepRecord.builder().outcome(StepRecord.Outcome.DONE)
                                    .firings(List.of()).build(),
                            "empty firings are refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StepRecord.builder().outcome(StepRecord.Outcome.DONE).headAtCompletion("short")
                                    .firings(List.of(firing())).build(),
                            "a short head is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StepRecord.builder().outcome(StepRecord.Outcome.DONE).landingDelivery("nope")
                                    .firings(List.of(firing())).build(),
                            "an unknown landing delivery is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StepRecord.builder().outcome(StepRecord.Outcome.DONE).assuranceVerdict("nope")
                                    .firings(List.of(firing())).build(),
                            "an unknown assurance verdict is refused"));
        }

        @Test
        @DisplayName("the skip basis refuses an unknown verdict, a bad head and a negative count")
        void skipBasisRefusals() {
            var current = hex(40);
            assertAll("Skip basis refusals",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new StepRecord.SkipBasis("NOPE", null, current, 0, List.of()),
                            "an unknown verdict is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new StepRecord.SkipBasis("CURRENT_SAME_HEAD", "short", current, 0, List.of()),
                            "a short recorded head is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new StepRecord.SkipBasis("CURRENT_SAME_HEAD", null, current, -1, List.of()),
                            "a negative changed path count is refused"));
        }

        @Test
        @DisplayName("the firing refuses a negative iteration and malformed job, task, head and proposal")
        void firingRefusals() {
            var at = Instant.parse("2026-10-12T09:00:00Z");
            assertAll("Firing refusals",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> Firing.builder().firedAt(at).cause(Firing.Cause.FIRST).loopBackIteration(-1)
                                    .queueTaskIds(List.of()).outcome(Firing.Outcome.RUNNING).proposals(List.of())
                                    .build(), "a negative iteration is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> Firing.builder().firedAt(at).cause(Firing.Cause.FIRST).loopBackIteration(0)
                                    .jobId("bad").queueTaskIds(List.of()).outcome(Firing.Outcome.RUNNING)
                                    .proposals(List.of()).build(), "a malformed job id is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> Firing.builder().firedAt(at).cause(Firing.Cause.FIRST).loopBackIteration(0)
                                    .queueTaskIds(List.of("bad")).outcome(Firing.Outcome.RUNNING).proposals(List.of())
                                    .build(), "a malformed queue task id is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> Firing.builder().firedAt(at).cause(Firing.Cause.FIRST).loopBackIteration(0)
                                    .headAtCompletion("bad").queueTaskIds(List.of()).outcome(Firing.Outcome.RUNNING)
                                    .proposals(List.of()).build(), "a malformed head is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Firing.Proposal("XP-1", "a.java", "change", "why",
                                    Firing.Proposal.Disposition.OPEN), "a malformed proposal id is refused"));
        }

        @Test
        @DisplayName("proposal bounds count code points and heads accept forty or sixty-four digits")
        void proposalBoundsAndHeadForm() {
            // Contract: one supplementary code point counts as one Unicode code point.
            var atChangeBound = "😀".repeat(4000);
            var tooLongChange = atChangeBound + "😀";
            var longHead = hex(64);
            var wrongLengthHead = hex(41);
            var nonHexHead = Generators.strings("ghijklmnopqrstuv", 40, 40).next();
            var at = Instant.parse("2026-10-12T09:00:00Z");

            assertAll("Proposal bounds and head form",
                    () -> assertDoesNotThrow(
                            () -> new Firing.Proposal("SP-1", "a.java", atChangeBound, "why",
                                    Firing.Proposal.Disposition.OPEN),
                            "4000 code points fit the proposal bound"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Firing.Proposal("SP-1", "a.java", tooLongChange, "why",
                                    Firing.Proposal.Disposition.OPEN),
                            "4001 code points exceed the proposal bound"),
                    () -> assertDoesNotThrow(
                            () -> StepRecord.builder().outcome(StepRecord.Outcome.DONE).headAtCompletion(longHead)
                                    .firings(List.of(firing())).build(),
                            "a 64-digit step head is accepted by the schema"),
                    () -> assertDoesNotThrow(
                            () -> Firing.builder().firedAt(at).cause(Firing.Cause.FIRST).loopBackIteration(0)
                                    .queueTaskIds(List.of()).outcome(Firing.Outcome.RUNNING).headAtCompletion(longHead)
                                    .proposals(List.of()).build(),
                            "a 64-digit firing head is accepted by the schema"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StepRecord.builder().outcome(StepRecord.Outcome.DONE)
                                    .headAtCompletion(wrongLengthHead).firings(List.of(firing())).build(),
                            "a 41-digit step head is refused by the schema"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> Firing.builder().firedAt(at).cause(Firing.Cause.FIRST).loopBackIteration(0)
                                    .queueTaskIds(List.of()).outcome(Firing.Outcome.RUNNING)
                                    .headAtCompletion(wrongLengthHead).proposals(List.of()).build(),
                            "a 41-digit firing head is refused by the schema"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StepRecord.builder().outcome(StepRecord.Outcome.DONE).headAtCompletion(nonHexHead)
                                    .firings(List.of(firing())).build(),
                            "a non-hex step head is refused by the schema"));
        }

        @Test
        @DisplayName("the firing's current accessor answers the last firing and openness")
        void currentFiringAccessors() {
            var running = firing();
            var completed = firing().withOutcome(Firing.Outcome.DONE);
            var record = StepRecord.builder().outcome(StepRecord.Outcome.RUNNING).firings(List.of(completed, running))
                    .build();
            var done = record.withOutcome(StepRecord.Outcome.DONE)
                    .withFirings(List.of(completed));

            assertAll("Current firing",
                    () -> assertEquals(running, record.currentFiring().orElseThrow(),
                            "the accessor answers the last firing"),
                    () -> assertTrue(record.openFiring(), "a running last firing is open"),
                    () -> assertFalse(done.openFiring(), "a done last firing is closed"));
        }
    }
}
