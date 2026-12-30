/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static de.planmarshall.workflow.plan.PlanFixtures.COMPOSED_AT;
import static de.planmarshall.workflow.plan.PlanFixtures.composer;
import static de.planmarshall.workflow.plan.PlanFixtures.facts;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.DigestSidecar;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;
import de.planmarshall.workflow.verify.DeclarationBounds;
import de.planmarshall.workflow.verify.InvariantFixtures;

/**
 * The store of the plan instance (PM-IMPL-5, PM-WF-1): in a temporary machine store, every version file is written
 * once and never rewritten, every composition attempt appends exactly one line to the composition log, a refused
 * composition writes only its line, and the text of each bound sub-unit is written once per digest as
 * {@code mcp/units/<digest>.pmwf}, in the transaction of the first version naming it, covered by the digest sidecar.
 */
@EnableTestLogger
@EnableGeneratorController
@DisplayName("PlanInstanceStore")
class PlanInstanceStoreTest {

    /** The fixture project of the temporary store. */
    private static final String PROJECT = "pm-mcp-core";

    @TempDir
    Path base;

    private JournalScope scope;

    private PlanInstanceStore store;

    /** A lock transaction that holds every key: the test is the only writer of its scope. */
    private static final class HoldingEverything implements LockTransaction {

        @Override
        public void acquire(LockKey key) {
            // every key is held already
        }

        @Override
        public boolean holds(LockKey key) {
            return true;
        }

        @Override
        public void close() {
            // nothing to release
        }
    }

    @BeforeEach
    void createScope() throws IOException {
        scope = JournalScope.plan(base, PROJECT, PlanFixtures.PLAN_ID);
        Files.createDirectories(scope.journalFile().getParent());
        store = new PlanInstanceStore(scope);
    }

    /** Records in one transaction of the plan and commits it, as one locked call of the runtime does. */
    private void committed(Consumer<ScopeTransaction> recording) {
        try (var lock = new HoldingEverything()) {
            var transaction = ScopeTransaction.open(lock, scope, event -> {
                // no audit record is owed by an instance write
            }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
            recording.accept(transaction);
            transaction.commit();
        }
    }

    private static List<SubUnitText> texts() {
        return PlanFixtures.subUnits().stream().map(subUnit -> new SubUnitText(subUnit.reference(),
                PlanFixtures.subUnitText(Objects.requireNonNull(subUnit.reference().file(), "file")))).toList();
    }

    private static PlanInstance version1() {
        var result = composer().compose(PlanFixtures.start(facts().build()));
        return assertInstanceOf(CompositionResult.Composed.class, result, "the composition yields an instance")
                .instance();
    }

    private static PlanInstance nextVersion(PlanInstance previous, List<CompositionRequest.SubUnit> subUnits) {
        var template = PlanFixtures.request(CompositionEvent.WAIVER, facts().build(), previous, List.of(),
                InstancePosition.at("finalize.push-barrier"));
        var request = new CompositionRequest(template.planId(), template.event(), template.template(),
                template.templates(), subUnits, template.facts(), template.configHash(), template.providersDigest(),
                template.waivers(), template.position(), template.previous(), template.verificationSteps(),
                template.finalizeSteps());
        var result = composer().compose(request);
        return assertInstanceOf(CompositionResult.Composed.class, result, "the composition yields an instance")
                .instance();
    }

    /** Composes the waiver version after the previous one, under the waivers in force. */
    private static PlanInstance waiverVersion(PlanInstance previous, List<Waiver> waivers) {
        var result = composer().compose(PlanFixtures.request(CompositionEvent.WAIVER, facts().build(),
                previous, waivers, InstancePosition.at("finalize.push-barrier")));
        return assertInstanceOf(CompositionResult.Composed.class, result, "the composition yields an instance")
                .instance();
    }

    /** Records version 1. */
    private void recordComposed(PlanInstance instance, List<SubUnitText> texts) {
        committed(transaction -> store.recordComposed(transaction, instance, texts,
                CompositionRecord.composed(instance, null, COMPOSED_AT)));
    }

    /** Records the version after the previous one. */
    private void recordComposed(PlanInstance previous, PlanInstance instance, List<SubUnitText> texts) {
        committed(transaction -> store.recordComposed(transaction, instance, texts,
                CompositionRecord.composed(instance, previous, COMPOSED_AT)));
    }

    private static CompositionRecord attempt(CompositionRecord.Result result, @Nullable CompositionCause cause) {
        return new CompositionRecord(CompositionEvent.CONFIG_ADOPTED, result, null,
                CompositionEvent.Trigger.OPERATOR, cause, new TreeMap<>(), null, COMPOSED_AT);
    }

    private List<String> logLines() throws IOException {
        return Files.readAllLines(scope.resolve(PlanInstanceStore.COMPOSITION_LOG), StandardCharsets.UTF_8);
    }

    private Path subUnitFile(String digest) {
        return scope.resolve(PlanInstanceStore.subUnitPath(digest));
    }

    @Nested
    @DisplayName("Versions")
    class Versions {

        @Test
        @DisplayName("a composed version is written with its text and logged")
        void written() {
            var instance = version1();

            recordComposed(instance, texts());

            assertAll(
                    () -> assertEquals(Optional.of(instance.text()), store.readVersion(1),
                            "the composed version is read back as text"),
                    () -> assertEquals(Optional.empty(), store.readVersion(2),
                            "no second version is written"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                            WorkflowLogMessages.INFO.PLAN_INSTANCE_VERSION_RECORDED.resolveIdentifierString()),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                            "Plan instance version 1 of plan 'plan-fixture' recorded for the event 'start'"));
        }

        @Test
        @DisplayName("a version the composer did not return is refused before any write")
        void unverifiedVersionRefused() {
            var composed = version1();
            var unmarked = PlanInstance.builder()
                    .version(composed.version())
                    .header(composed.header())
                    .unit(composed.unit())
                    .text(composed.text())
                    .units(composed.units())
                    .build();
            var foreignMark = PlanInstance.builder()
                    .version(composed.version())
                    .header(composed.header())
                    .unit(composed.unit())
                    .text(composed.text())
                    .units(composed.units())
                    .verified(Verified.of(composed.version() + 1, PlanFacts.sha256(composed.text())))
                    .build();
            var changedText = PlanInstance.builder()
                    .version(composed.version())
                    .header(composed.header())
                    .unit(composed.unit())
                    .text(composed.text() + "\n# a line the composer did not print\n")
                    .units(composed.units())
                    .verified(composed.verified())
                    .build();

            assertEquals(Optional.empty(), Optional.ofNullable(unmarked.verified()),
                    "the value carries no composer mark");
            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                var texts = texts();
                var unmarkedRecord = CompositionRecord.composed(unmarked, null, COMPOSED_AT);
                var foreignRecord = CompositionRecord.composed(foreignMark, null, COMPOSED_AT);
                assertThrows(IllegalArgumentException.class,
                        () -> store.recordComposed(transaction, unmarked, texts, unmarkedRecord),
                        "a version the composer did not return is refused");
                assertThrows(IllegalArgumentException.class,
                        () -> store.recordComposed(transaction, foreignMark, texts, foreignRecord),
                        "the mark of another version is refused");
                var changedRecord = CompositionRecord.composed(changedText, null, COMPOSED_AT);
                assertThrows(IllegalArgumentException.class,
                        () -> store.recordComposed(transaction, changedText, texts, changedRecord),
                        "a text the composer did not print is refused");
                store.recordAttempt(transaction, attempt(CompositionRecord.Result.REFUSED, null));
                transaction.commit();
                assertAll(
                        () -> assertEquals(Optional.empty(), store.readVersion(1),
                                "nothing was written for a version without its mark"),
                        () -> assertEquals(1, logLines().size(),
                                "the committed transaction wrote only its log line"));
            }
        }

        @Test
        @DisplayName("a second write of the same version is refused and the file stays as it was")
        void writtenOnce() {
            var instance = version1();
            recordComposed(instance, texts());

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                var compositionRecord = CompositionRecord.composed(instance, null, COMPOSED_AT);
                var texts = texts();
                assertThrows(IllegalStateException.class, () -> store.recordComposed(transaction, instance, texts,
                        compositionRecord), "a second write of the same version is refused");
            }
            assertEquals(Optional.of(instance.text()), store.readVersion(1),
                    "the recorded version keeps its text");
        }

        /**
         * The interleaved case: two transactions of one lock transaction both pass the early check of the same
         * version, because neither has committed when the other records; the commit of the second is refused.
         */
        @Test
        @DisplayName("two transactions of one lock that record the same version: the second commit is refused")
        void interleavedTransactions() {
            var first = version1();
            var otherFacts = facts().configuration("derived.push_remote",
                    "remote-" + WorkflowGenerators.identifiers(1, 8).next()).build();
            var otherResult = composer().compose(PlanFixtures.start(otherFacts));
            var second = assertInstanceOf(CompositionResult.Composed.class, otherResult,
                    "the other composition yields an instance").instance();
            assertAll("the two compositions are version 1 with different texts",
                    () -> assertEquals(1, second.version(), "both compositions are version 1"),
                    () -> assertNotEquals(first.text(), second.text(),
                            "the two compositions have different texts"));
            var texts = texts();

            try (var lock = new HoldingEverything()) {
                var firstTransaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                var secondTransaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                store.recordComposed(firstTransaction, first, texts, CompositionRecord.composed(first, null,
                        COMPOSED_AT));
                store.recordComposed(secondTransaction, second, texts, CompositionRecord.composed(second, null,
                        COMPOSED_AT));

                firstTransaction.commit();

                assertThrows(IllegalStateException.class, secondTransaction::commit,
                        "the commit of the second transaction is refused");
            }
            assertAll(
                    () -> assertEquals(Optional.of(first.text()), store.readVersion(1),
                            "the text of the first transaction is still the version"),
                    () -> assertEquals(1, logLines().size(), "the refused commit wrote no log line"));
        }

        @Test
        @DisplayName("a record that does not record the version, or a composed attempt without its text, is refused")
        void mismatchedRecord() {
            var instance = version1();
            var refusedRecord = attempt(CompositionRecord.Result.REFUSED, null);
            var composedRecord = CompositionRecord.composed(instance, null, COMPOSED_AT);
            var texts = texts();

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                assertAll(
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> store.recordComposed(transaction, instance, texts, refusedRecord),
                                "a refused record cannot record a version"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> store.recordAttempt(transaction, composedRecord),
                                "a composed attempt cannot go without its text"));
            }
        }
    }

    @Nested
    @DisplayName("Records of another version")
    class ForeignRecords {

        private CompositionRecord composedWith(CompositionEvent event, CompositionEvent.Trigger trigger,
                SortedMap<String, String> digests) {
            return new CompositionRecord(event, CompositionRecord.Result.COMPOSED, 1, trigger, null, digests, null,
                    COMPOSED_AT);
        }

        private void assertRefused(CompositionRecord compositionRecord) {
            var instance = version1();
            var texts = texts();

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                assertAll(
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> store.recordComposed(transaction, instance, texts, compositionRecord),
                                "a record of another version is refused"),
                        () -> assertFalse(Files.exists(scope.resolve("instance")),
                                "the refused record writes no instance file"));
            }
        }

        @Test
        @DisplayName("a composed record of another event is refused")
        void otherEvent() {
            var instance = version1();

            assertRefused(composedWith(CompositionEvent.OUTLINE, instance.header().event().trigger(),
                    CompositionRecord.inputDigests(instance.header().inputs())));
        }

        @Test
        @DisplayName("a composed record of another trigger is refused")
        void otherTrigger() {
            var instance = version1();

            assertRefused(composedWith(instance.header().event(), CompositionEvent.Trigger.OPERATOR,
                    CompositionRecord.inputDigests(instance.header().inputs())));
        }

        @Test
        @DisplayName("a composed record of other input digests is refused")
        void otherDigests() {
            var instance = version1();
            var digests = new TreeMap<>(CompositionRecord.inputDigests(instance.header().inputs()));
            digests.put("config_hash", "0".repeat(64));

            assertRefused(composedWith(instance.header().event(), instance.header().event().trigger(), digests));
        }
    }

    @Nested
    @DisplayName("Composition log")
    class CompositionLog {

        @Test
        @DisplayName("every attempt appends one line, a refused one with a null version and its refusal")
        void lineperAttempt() throws Exception {
            recordComposed(version1(), texts());
            committed(transaction -> store.recordAttempt(transaction, attempt(CompositionRecord.Result.REFUSED,
                    CompositionCause.refused(CompositionResult.Refusal.POSITION_NOT_CONTAINED))));
            committed(transaction -> store.recordAttempt(transaction, attempt(CompositionRecord.Result.KEPT,
                    null)));

            var lines = logLines();
            assertAll(
                    () -> assertEquals(3, lines.size(), "every attempt appends exactly one log line"),
                    () -> assertTrue(lines.get(0).contains("\"result\":\"composed\",\"trigger\":\"server\","
                            + "\"version\":1"), "the first line logs the composed version 1"),
                    () -> assertTrue(lines.get(1).contains("\"refusal\":\"position_not_contained\""),
                            "the second line logs the refusal"),
                    () -> assertTrue(lines.get(1).contains("\"version\":null"),
                            "the refused line carries no version"),
                    () -> assertTrue(lines.get(2).contains("\"result\":\"kept\""), "the third line logs kept"),
                    () -> assertFalse(lines.get(2).contains("\"cause\""), "the kept line carries no cause"));
        }

        @Test
        @DisplayName("a refused composition writes its line and no version or sub-unit file, and is logged")
        void refusedWritesOnlyItsLine() {
            committed(transaction -> store.recordAttempt(transaction, attempt(CompositionRecord.Result.REFUSED,
                    CompositionCause.refused(CompositionResult.Refusal.INVARIANT_FAILED))));

            assertAll(
                    () -> assertEquals(1, logLines().size(),
                            "a refused composition appends exactly one line"),
                    () -> assertEquals(Optional.empty(), store.readVersion(1),
                            "a refused composition writes no version"),
                    () -> assertFalse(Files.exists(scope.resolve("mcp/units")),
                            "no sub-unit file is written either"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WorkflowLogMessages.WARN.PLAN_INSTANCE_COMPOSITION_REFUSED.resolveIdentifierString()),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            "Composition 'config_adopted' of plan 'plan-fixture' refused with 'invariant_failed'"));
        }

        @Test
        @DisplayName("the digests of a composed version name every input of its header")
        void inputDigests() {
            var instance = version1();
            var inputs = instance.header().inputs();

            var digests = CompositionRecord.composed(instance, null, COMPOSED_AT).inputDigests();

            assertAll(
                    () -> assertEquals(inputs.configHash(), digests.get("config_hash"),
                            "the config hash is named as an input"),
                    () -> assertEquals(inputs.compositionRulesDigest(), digests.get("composition_rules"),
                            "the composition rules digest is named"),
                    () -> assertEquals(inputs.planFactsDigest(), digests.get("plan_facts"),
                            "the plan facts digest is named as an input"),
                    () -> assertEquals(inputs.templates().getFirst().digest(), digests.get("template:plan"),
                            "the digest of the plan template is named"),
                    () -> assertTrue(digests.containsKey("sub_unit:git.commit_and_push"),
                            "a bound sub-unit digest is named as an input"),
                    () -> assertFalse(digests.containsKey("providers"),
                            "an absent provider digest is not named"));
        }

        @Test
        @DisplayName("a composed attempt needs its version and no other attempt has one")
        @SuppressWarnings("java:S5778") // each lambda is one constructor call; its arguments are the case table
        void versionFitsResult() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new CompositionRecord(
                                    CompositionEvent.PLAN, CompositionRecord.Result.COMPOSED, null,
                                    CompositionEvent.Trigger.SERVER, null, new TreeMap<>(), null, COMPOSED_AT),
                            "a composed attempt needs its version"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new CompositionRecord(
                                    CompositionEvent.PLAN, CompositionRecord.Result.KEPT, 2,
                                    CompositionEvent.Trigger.SERVER, null, new TreeMap<>(), null, COMPOSED_AT),
                            "an attempt that is not composed has no version"));
        }

        @Test
        @DisplayName("an attempt with every optional member absent is one line with a null version and no cause")
        void absentMembersLine() {
            var line = attempt(CompositionRecord.Result.KEPT, null).toJson();

            // the expected text is the wire format of the composition log
            assertEquals("{\"event\":\"config_adopted\",\"format_version\":1,\"input_digests\":{},"
                    + "\"recorded_at\":\"2026-10-14T08:00:00Z\",\"result\":\"kept\",\"trigger\":\"operator\","
                    + "\"version\":null}", line, "absent members are null or left out");
        }

        @Test
        @DisplayName("a refused attempt writes its cause with every absent member as null")
        void absentCauseMembersLine() {
            var line = attempt(CompositionRecord.Result.REFUSED,
                    CompositionCause.refused(CompositionResult.Refusal.INVARIANT_FAILED)).toJson();

            // the expected text is the wire format of the composition log
            assertEquals("{\"cause\":{\"deliverable_id\":null,\"fallback_cause\":null,\"from_config_hash\":null,"
                    + "\"gate\":null,\"refusal\":\"invariant_failed\",\"replan_id\":null,\"to_config_hash\":null,"
                    + "\"waiver_id\":null},\"event\":\"config_adopted\",\"format_version\":1,\"input_digests\":{},"
                    + "\"recorded_at\":\"2026-10-14T08:00:00Z\",\"result\":\"refused\",\"trigger\":\"operator\","
                    + "\"version\":null}", line, "absent cause members are written as null");
        }

        @Test
        @DisplayName("a cause with every member present writes each member as its value")
        void presentCauseMembersLine() {
            var cause = new CompositionCause("ci_check:build", CompositionCause.FallbackCause.EXHAUSTED, "W-3",
                    "D-1", "R-1", "a".repeat(64), "b".repeat(64), CompositionResult.Refusal.INVARIANT_FAILED);

            var json = HeaderJson.canonical(cause.toNode());

            // the expected text is the wire format of the composition log
            assertEquals("{\"deliverable_id\":\"D-1\",\"fallback_cause\":\"exhausted\",\"from_config_hash\":\""
                    + "a".repeat(64) + "\",\"gate\":\"ci_check:build\",\"refusal\":\"invariant_failed\","
                    + "\"replan_id\":\"R-1\",\"to_config_hash\":\"" + "b".repeat(64) + "\",\"waiver_id\":\"W-3\"}",
                    json, "present cause members are written as values");
        }

        @Test
        @DisplayName("a diff summary belongs to a composed version after the first, and to nothing else")
        @SuppressWarnings("java:S5778") // each lambda is one constructor call; its arguments are the case table
        void diffSummaryFitsVersion() {
            var summary = new DiffSummary(List.of(), List.of(), List.of(), List.of(), List.of());

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new CompositionRecord(
                                    CompositionEvent.PLAN, CompositionRecord.Result.COMPOSED, 2,
                                    CompositionEvent.Trigger.SERVER, null, new TreeMap<>(), null, COMPOSED_AT),
                            "a composed version after the first needs a summary"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new CompositionRecord(
                                    CompositionEvent.START, CompositionRecord.Result.COMPOSED, 1,
                                    CompositionEvent.Trigger.SERVER, null, new TreeMap<>(), summary, COMPOSED_AT),
                            "version 1 carries no diff summary"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new CompositionRecord(
                                    CompositionEvent.PLAN, CompositionRecord.Result.REFUSED, null,
                                    CompositionEvent.Trigger.SERVER, null, new TreeMap<>(), summary, COMPOSED_AT),
                            "a refused attempt carries no diff summary"));
        }

        @Test
        @DisplayName("the line of version 1 carries diff_summary null, that of version 2 the summary against "
                + "version 1, and an attempt without a version none")
        void diffSummaryLines() throws Exception {
            var first = version1();
            var second = waiverVersion(first, List.of(Waiver.raise("W-1", "fix_budget:ci-failure", 4)));
            recordComposed(first, texts());
            recordComposed(first, second, texts());
            committed(transaction -> store.recordAttempt(transaction, attempt(CompositionRecord.Result.KEPT,
                    null)));

            var lines = logLines();
            assertAll(
                    () -> assertEquals(3, lines.size(), "the log has one line per recorded attempt"),
                    () -> assertTrue(lines.get(0).contains("\"diff_summary\":null"),
                            "version 1's line has a null diff_summary"),
                    () -> assertTrue(lines.get(1).contains("\"diff_summary\":{\"ceilings_changed\":[{\"argument\":"
                                    + "\"fix_budget\",\"call_site\":\"finalize.remediate\",\"previous\":3,\"value\":4}],"
                                    + "\"gates_unwaived\":[],\"gates_waived\":[],\"pruned_added\":[],\"pruned_removed\":[]}"),
                            "version 2's line carries the ceiling change"),
                    () -> assertFalse(lines.get(2).contains("diff_summary"), "the kept line has no diff_summary"));
        }

        @Test
        @DisplayName("a version 2 whose summary is not the one against the recorded version 1 is refused")
        void diffSummaryAgainstRecordedVersion() {
            var first = version1();
            recordComposed(first, texts());
            var raised = waiverVersion(first, List.of(Waiver.raise("W-1", "fix_budget:ci-failure", 4)));
            var plain = waiverVersion(first, List.of());
            var foreign = CompositionRecord.composed(raised, first, COMPOSED_AT);
            var mismatched = new CompositionRecord(plain.header().event(), CompositionRecord.Result.COMPOSED,
                    2, plain.header().event().trigger(), null,
                    CompositionRecord.inputDigests(plain.header().inputs()), foreign.diffSummary(), COMPOSED_AT);
            var texts = texts();

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                assertAll(
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> store.recordComposed(transaction, plain, texts, mismatched),
                                "a summary against another version is refused"),
                        () -> assertEquals(Optional.empty(), store.readVersion(2),
                                "the refused version 2 is not readable"));
            }
        }

        @Test
        @DisplayName("a version 2 is refused while version 1 is not recorded, and a record is refused whose previous "
                + "version is not the one before")
        void previousVersionRequired() {
            var first = version1();
            var second = waiverVersion(first, List.of());
            var previous = first;
            var compositionRecord = CompositionRecord.composed(second, previous, COMPOSED_AT);
            var texts = texts();
            @Nullable PlanInstance noPrevious = null;

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                var refused = assertThrows(IllegalArgumentException.class,
                        () -> store.recordComposed(transaction, second, texts, compositionRecord),
                        "version 2 is refused while version 1 is unrecorded");
                assertAll(
                        () -> assertTrue(refused.getMessage().contains("version 1"),
                                "the refusal names the missing version 1"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> CompositionRecord.composed(second, noPrevious, COMPOSED_AT),
                                "a second version without a previous is refused"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> CompositionRecord.composed(first, previous, COMPOSED_AT),
                                "a record whose previous is not before it is refused"));
            }
        }

        @Test
        @DisplayName("a version 2 is refused with the cause attached when the recorded version 1 carries a header "
                + "that fails the schema, and nothing is recorded")
        void unreadablePreviousHeader() throws Exception {
            var first = version1();
            recordComposed(first, texts());
            var second = waiverVersion(first, List.of());
            var compositionRecord = CompositionRecord.composed(second, first, COMPOSED_AT);
            var texts = texts();
            var corrupted = first.text().replace("\"format_version\":1,", "\"format_version\":2,");
            Files.writeString(scope.resolve(PlanInstanceStore.versionPath(1)), corrupted, StandardCharsets.UTF_8);

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                var refused = assertThrows(IllegalStateException.class,
                        () -> store.recordComposed(transaction, second, texts, compositionRecord),
                        "an unreadable version 1 header refuses version 2");
                assertAll(
                        () -> assertEquals(Optional.of(corrupted), store.readVersion(1),
                                "the refused record left the recorded text as it was"),
                        () -> assertTrue(refused.getMessage().contains("version 1"),
                                "the refusal names the unreadable version 1"),
                        () -> assertInstanceOf(IllegalArgumentException.class, refused.getCause(),
                                "the refusal carries a schema cause"),
                        () -> assertEquals(Optional.empty(), store.readVersion(2),
                                "the refused version 2 is not recorded"),
                        () -> assertEquals(1, logLines().size(), "no log line was written"));
            }
        }

        @Test
        @DisplayName("a version 2 is refused with the parser diagnostic when the recorded version 1 is refused by the "
                + "parser, and nothing is recorded")
        void parserRefusedPreviousHeader() throws Exception {
            var first = version1();
            recordComposed(first, texts());
            var second = waiverVersion(first, List.of());
            var compositionRecord = CompositionRecord.composed(second, first, COMPOSED_AT);
            var texts = texts();
            var corrupted = first.text().replace("\nscope plan\n", "\nscope team\n");
            Files.writeString(scope.resolve(PlanInstanceStore.versionPath(1)), corrupted, StandardCharsets.UTF_8);

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                var refused = assertThrows(IllegalStateException.class,
                        () -> store.recordComposed(transaction, second, texts, compositionRecord),
                        "a version 1 the parser refuses blocks version 2");
                assertAll(
                        () -> assertEquals(Optional.of(corrupted), store.readVersion(1),
                                "the refused record left the recorded text as it was"),
                        () -> assertTrue(refused.getMessage().contains("refused by the parser"),
                                "the refusal says the parser refused it"),
                        () -> assertTrue(refused.getMessage().contains("expected a scope"),
                                "the refusal carries the parser diagnostic"),
                        () -> assertNull(refused.getCause(), "a parser refusal carries no cause"),
                        () -> assertEquals(Optional.empty(), store.readVersion(2),
                                "the parser-refused write records no version 2"),
                        () -> assertEquals(1, logLines().size(), "no log line was written"));
            }
        }

        @Test
        @DisplayName("a version 2 is refused when the recorded version 1 carries no instance header, and nothing "
                + "is recorded")
        void headerlessPreviousVersion() throws Exception {
            var first = version1();
            recordComposed(first, texts());
            var second = waiverVersion(first, List.of());
            var compositionRecord = CompositionRecord.composed(second, first, COMPOSED_AT);
            var texts = texts();
            var headerless = first.text().lines()
                    .filter(line -> !line.startsWith("instance "))
                    .collect(Collectors.joining("\n", "", "\n"));
            Files.writeString(scope.resolve(PlanInstanceStore.versionPath(1)), headerless, StandardCharsets.UTF_8);

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                var refused = assertThrows(IllegalStateException.class,
                        () -> store.recordComposed(transaction, second, texts, compositionRecord),
                        "a version 1 without a header refuses version 2");
                assertAll(
                        () -> assertEquals(Optional.of(headerless), store.readVersion(1),
                                "the refused record left the recorded text as it was"),
                        () -> assertTrue(refused.getMessage().contains("no readable header"),
                                "the refusal says there is no readable header"),
                        () -> assertNull(refused.getCause(), "a headerless version carries no cause"),
                        () -> assertEquals(Optional.empty(), store.readVersion(2),
                                "no version 2 is recorded after the refusal"),
                        () -> assertEquals(1, logLines().size(), "no log line was written"));
            }
        }
    }

    @Nested
    @DisplayName("Sub-units")
    class SubUnits {

        @Test
        @DisplayName("the first version writes the text of every bound sub-unit, covered by the digest sidecar, and "
                + "none of an asking variant it does not bind")
        void firstWrite() throws Exception {
            var instance = version1();
            var named = instance.header().inputs().subUnits();
            recordComposed(instance, texts());

            var sidecar = Files.readString(scope.sidecarFile(), StandardCharsets.UTF_8);
            for (var text : texts()) {
                var digest = text.reference().digest();
                if (named.contains(text.reference())) {
                    assertAll(
                            () -> assertEquals(Optional.of(text.text()), store.readSubUnit(digest),
                                    "a bound sub-unit text is read back by digest"),
                            () -> assertTrue(sidecar.contains(PlanInstanceStore.subUnitPath(digest)),
                                    "the sidecar covers the bound sub-unit"));
                } else {
                    assertEquals(Optional.empty(), store.readSubUnit(digest),
                            "an unbound variant's text is not written");
                }
            }
        }

        @Test
        @DisplayName("a version that names the adjudication unit stores its verified text content-addressed like "
                + "every bound sub-unit")
        void adjudicationUnitStored() throws Exception {
            var instance = withAdjudication();
            var adjudication = instance.header().inputs().subUnits().getLast();

            recordComposed(instance, textsWithAdjudication());

            var sidecar = Files.readString(scope.sidecarFile(), StandardCharsets.UTF_8);
            assertAll(
                    () -> assertEquals(DeclarationBounds.ADJUDICATION_UNIT, adjudication.unit(),
                            "the last sub-unit is the adjudication unit"),
                    () -> assertEquals(Optional.of(InvariantFixtures.read(InvariantFixtures.ADJUDICATION_FILE)),
                            store.readSubUnit(adjudication.digest()),
                            "the adjudication text is stored by its digest"),
                    () -> assertTrue(Files.isRegularFile(subUnitFile(adjudication.digest())),
                            "the adjudication unit has its own file"),
                    () -> assertTrue(sidecar.contains(PlanInstanceStore.subUnitPath(adjudication.digest())),
                            "the sidecar covers the adjudication unit"));
        }

        @Test
        @DisplayName("a version that names the adjudication unit is refused when its texts lack it, before any "
                + "write")
        void adjudicationUnitTextMissing() {
            var instance = withAdjudication();
            var compositionRecord = CompositionRecord.composed(instance, null, COMPOSED_AT);
            var texts = texts();

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                var refused = assertThrows(IllegalArgumentException.class,
                        () -> store.recordComposed(transaction, instance, texts, compositionRecord),
                        "a version naming a unit without text is refused");
                assertAll(
                        () -> assertTrue(refused.getMessage().contains(DeclarationBounds.ADJUDICATION_UNIT),
                                "the refusal names the adjudication unit"),
                        () -> assertFalse(Files.exists(scope.resolve("instance")),
                                "nothing is written before the refusal"));
            }
        }

        private static PlanInstance withAdjudication() {
            var result = composer().compose(PlanFixtures.withAdjudication(PlanFixtures.start(facts().build())));
            return assertInstanceOf(CompositionResult.Composed.class, result, "the composition yields an instance")
                    .instance();
        }

        private static List<SubUnitText> textsWithAdjudication() {
            var request = PlanFixtures.withAdjudication(PlanFixtures.start(facts().build()));
            return request.subUnits().stream().map(subUnit -> new SubUnitText(subUnit.reference(),
                    PlanFixtures.subUnitText(Objects.requireNonNull(subUnit.reference().file(), "file")))).toList();
        }

        @Test
        @DisplayName("a later version naming the same digest leaves its file untouched")
        void writtenOncePerDigest() throws Exception {
            var first = version1();
            recordComposed(first, texts());
            var digest = texts().getFirst().reference().digest();
            var untouched = FileTime.fromMillis(0);
            Files.setLastModifiedTime(subUnitFile(digest), untouched);

            recordComposed(first, nextVersion(first, PlanFixtures.subUnits()), texts());

            assertAll(
                    () -> assertEquals(untouched, Files.getLastModifiedTime(subUnitFile(digest)),
                            "a known digest leaves its file untouched"),
                    () -> assertTrue(store.readVersion(2).isPresent(),
                            "the later version is still written"));
        }

        @Test
        @DisplayName("a new digest adds its own file beside the old one")
        void newDigest() {
            var first = version1();
            recordComposed(first, texts());
            var changedText = InvariantFixtures.read(InvariantFixtures.GIT_FILE) + "# "
                    + WorkflowGenerators.identifiers(1, 12).next() + "\n";
            var git = PlanFixtures.subUnits().getFirst();
            var changedReference = new UnitReference(git.reference().unit(), git.reference().file(),
                    PlanFacts.sha256(changedText), UnitOrigin.DEFAULT);
            var subUnits = Stream.concat(Stream.of(new CompositionRequest.SubUnit(changedReference,
                    git.definition())), PlanFixtures.subUnits().stream().skip(1)).toList();
            var texts = Stream.concat(Stream.of(new SubUnitText(changedReference, changedText)),
                    texts().stream().skip(1)).toList();

            recordComposed(first, nextVersion(first, subUnits), texts);

            assertAll(
                    () -> assertEquals(Optional.of(changedText), store.readSubUnit(changedReference.digest()),
                            "a new digest adds its own sub-unit file"),
                    () -> assertTrue(store.readSubUnit(git.reference().digest()).isPresent(),
                            "the old sub-unit file stays in place"));
        }

        @Test
        @DisplayName("a text that does not match its digest, or a missing text, is refused before any write")
        void refusedBeforeWrite() {
            var instance = version1();
            var compositionRecord = CompositionRecord.composed(instance, null, COMPOSED_AT);
            var reference = texts().getFirst().reference();
            var otherText = InvariantFixtures.read(InvariantFixtures.GIT_FILE)
                    .replace("workflow git.commit_and_push version", "workflow other version");
            var wrong = List.of(new SubUnitText(reference, otherText), texts().get(1));
            var missing = List.of(texts().get(1));

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                assertAll(
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> store.recordComposed(transaction, instance, wrong, compositionRecord),
                                "a text that does not match its digest is refused"),
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> store.recordComposed(transaction, instance, missing, compositionRecord),
                                "a version missing one of its texts is refused"),
                        () -> assertFalse(Files.exists(scope.resolve("instance")),
                                "nothing is written for a refused text"),
                        () -> assertThrows(IllegalStateException.class, transaction::commit,
                                "the commit of a refused transaction fails"));
            }
        }
    }

    /**
     * The version as one set of files: the plan unit's file and one file per composed unit, all written in the
     * transaction that composes the version, and the set refused when it disagrees with its header.
     */
    @Nested
    @DisplayName("Composed set")
    class ComposedSet {

        private static final InstancePosition AT_INIT = InstancePosition.of("phase-1-init", "init.ready");

        private static PlanInstance merged() {
            var result = PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(CompositionEvent.START,
                    facts().build(), null, AT_INIT, List.of()));
            return assertInstanceOf(CompositionResult.Composed.class, result, "the composition yields an instance")
                    .instance();
        }

        private Path instanceFile(ComposedUnit unit) {
            return scope.resolve(unit.file());
        }

        @Test
        @DisplayName("a composed version writes the plan file and one file per composed unit in the one transaction, "
                + "covered by the digest sidecar")
        void writtenAsOneSet() {
            var instance = merged();
            var texts = textsOf(instance);

            recordComposed(instance, texts);

            assertAll(
                    () -> assertTrue(instance.units().size() > 2, "the version composes more than two units"),
                    () -> instance.units().forEach(unit -> assertEquals(Optional.of(unit.text()),
                            store.readUnit(instance.version(), unit.unit()),
                            "every composed unit is read back as text")),
                    () -> instance.units().forEach(unit -> assertEquals(Optional.of(unit.text()),
                            read(instanceFile(unit)), "every composed unit has its own file")),
                    () -> assertEquals(Optional.of(instance.text()), store.readVersion(instance.version()),
                            "the version text is read back as written"),
                    () -> assertTrue(instance.units().stream().allMatch(unit -> Files.exists(
                            instanceFile(unit))), "every composed unit file is on disk"));
            var sidecar = DigestSidecar.load(scope.sidecarFile());
            assertAll(
                    () -> assertTrue(sidecar.digest(PlanInstanceStore.versionPath(instance.version())).isPresent(),
                            "the version is covered by the digest sidecar"),
                    () -> instance.units().forEach(unit -> assertTrue(sidecar.digest(unit.file()).isPresent(),
                            "the sidecar covers every composed unit file")));
        }

        /** @return the text of every sub-unit the version binds by digest, as the request composed it */
        private static List<SubUnitText> textsOf(PlanInstance instance) {
            var units = InvariantFixtures.passingUnits(UnitOrigin.PROJECT);
            return instance.header().inputs().subUnits().stream().map(reference -> new SubUnitText(reference,
                    WorkflowPrinter.print(units.get(reference.unit())))).toList();
        }

        @Test
        @DisplayName("a header that names a composed file the version does not write is refused before any write")
        void headerNamesNoFile() {
            var instance = merged();
            var withoutUnits = new PlanInstance(instance.version(), instance.header(), instance.unit(),
                    instance.text(), List.of(), Verified.of(instance.version(), PlanFacts.sha256(instance.text())));
            var texts = textsOf(withoutUnits);
            var compositionRecord = CompositionRecord.composed(withoutUnits, null, COMPOSED_AT);

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                assertAll(
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> store.recordComposed(transaction, withoutUnits, texts, compositionRecord),
                                "a header naming an unwritten file is refused"),
                        () -> assertFalse(Files.exists(scope.resolve("instance")),
                                "no instance file is written before the refusal"),
                        () -> assertThrows(IllegalStateException.class, transaction::commit,
                                "the commit after the refusal fails"));
            }
        }

        @Test
        @DisplayName("a composed file the header does not name is refused before any write")
        void fileNotNamed() {
            var instance = merged();
            var extra = ComposedUnit.of("replan",
                    InvariantFixtures.passingUnits(UnitOrigin.PROJECT).get("replan"));
            var mixed = new PlanInstance(instance.version(), instance.header(), instance.unit(), instance.text(),
                    Stream.concat(instance.units().stream(), Stream.of(extra)).toList(),
                    Verified.of(instance.version(), PlanFacts.sha256(instance.text())));
            var texts = textsOf(mixed);
            var compositionRecord = CompositionRecord.composed(mixed, null, COMPOSED_AT);

            try (var lock = new HoldingEverything()) {
                var transaction = ScopeTransaction.open(lock, scope, event -> {
                    // no audit record is owed
                }, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC));
                assertAll(
                        () -> assertThrows(IllegalArgumentException.class,
                                () -> store.recordComposed(transaction, mixed, texts, compositionRecord),
                                "a file the header does not name is refused"),
                        () -> assertFalse(Files.exists(scope.resolve("instance")),
                                "no instance file is written before the refusal"),
                        () -> assertThrows(IllegalStateException.class, transaction::commit,
                                "the commit after the refusal fails"));
            }
        }

        private static Optional<String> read(Path file) {
            try {
                return Optional.of(Files.readString(file, StandardCharsets.UTF_8));
            } catch (IOException _) {
                return Optional.empty();
            }
        }
    }

    @Test
    @DisplayName("lives only in a plan scope")
    void planScopeOnly() {
        var epic = JournalScope.epic(base, PROJECT, "epic-fixture");

        assertThrows(IllegalArgumentException.class, () -> new PlanInstanceStore(epic),
                "the store lives only in a plan scope");
    }
}
