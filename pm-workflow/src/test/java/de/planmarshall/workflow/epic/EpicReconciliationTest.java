/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.isNull;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.EpicToldPort;
import de.planmarshall.core.store.EpicInbox;
import de.planmarshall.core.store.EpicLinkage;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LandingEnvelope;
import de.planmarshall.core.store.LandingEnvelopeCodec;
import de.planmarshall.core.store.LandingRecord;
import de.planmarshall.core.store.LandingStore;
import de.planmarshall.core.store.Lesson;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.LessonSubmission;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.epic.EpicReconciliation.HandedBack;
import de.planmarshall.workflow.epic.EpicReconciliation.LandingFacts;
import de.planmarshall.workflow.epic.EpicReconciliation.Pass;
import de.planmarshall.workflow.finalize.PullRequestObservation;
import de.planmarshall.workflow.task.TestLocks;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * {@link EpicReconciliation} settles every {@code handed_back} row from one observation of its pull request, gives
 * every shipped row its landing record and lets a row follow an ended plan through the one outcome table (Model Work
 * § Epic Workflow, <i>Next work</i>; § Server-Derived Landing Facts, <i>Shipped-Without-Landing Reconciliation</i>;
 * watch PM-WATCH-DISP-37, second half).
 * <p>
 * The row statuses, the lesson states and the retirement verdict are the contract of the stores; the ids and the
 * commits are generated.
 */
@EnableGeneratorController
@DisplayName("Epic reconciliation")
class EpicReconciliationTest {

    private static final Instant AT = Instant.parse("2026-12-24T09:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    /** The three observations that end a handed-back row abandoned. */
    enum Unmerged {
        MERGED_WITH_ANOTHER_HEAD, CLOSED, NO_PULL_REQUEST
    }

    @TempDir
    Path base;

    private String projectId;
    private String epicId;
    private String planId;
    private String pushedHead;
    private Path ledgerDirectory;
    private TestLocks locks;
    private AuditSink audit;
    private EpicQueueStore queue;
    private LandingStore landings;
    private EpicInbox inbox;
    private JournalScope lessonScope;
    private LessonStore lessons;
    private EpicReconciliation reconciliation;
    private List<String> derivedFor;

    @BeforeEach
    void setUp() throws IOException {
        var suffix = Generators.integers(1_000, 999_999).next();
        projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
        planId = "plan-" + suffix;
        pushedHead = WorkflowGenerators.commitShas().next();
        ledgerDirectory = base.resolve("ledger").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        locks = new TestLocks();
        audit = createNiceMock(AuditSink.class);
        replay(audit);
        var epicScope = JournalScope.epic(base, projectId, epicId);
        queue = new EpicQueueStore(ledgerDirectory, epicScope.lockKey(), locks);
        landings = new LandingStore(ledgerDirectory, epicScope.lockKey(), locks);
        inbox = new EpicInbox(ledgerDirectory, epicScope.lockKey(), locks);
        lessonScope = JournalScope.lessons(base, projectId);
        Files.createDirectories(lessonScope.pathBase());
        lessons = new LessonStore(lessonScope);
        reconciliation = new EpicReconciliation(ledgerDirectory, epicScope, lessonScope, locks, audit, CLOCK);
        derivedFor = new ArrayList<>();
    }

    private EpicQueueRow createRow(String rowPlanId, EpicQueueRow.Status status) {
        return queue.create(position -> EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION).planId(rowPlanId).ordinal("PLAN-" + rowPlanId)
                .position(position).status(status).prerequisites(List.of())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(rowPlanId + ".java"), List.of()))
                .specSection("surface-check").doneWhen("the row is reconciled with its plan")
                .stagedAt(AT.minusSeconds(60)).updatedAt(AT.minusSeconds(60)).build());
    }

    private EpicQueueRow.Status statusOf(String rowPlanId) {
        return queue.read(rowPlanId).orElseThrow().status();
    }

    private LandingFacts deriving() {
        return derivedPlanId -> {
            derivedFor.add(derivedPlanId);
            return Optional.of(new LandingRecord(LandingRecord.FORMAT_VERSION, derivedPlanId,
                    CoreGenerators.landingEnvelopes(derivedPlanId).next()));
        };
    }

    private Pass pass(Map<String, HandedBack> handedBack) {
        return pass(handedBack, deriving());
    }

    private static Pass pass(Map<String, HandedBack> handedBack, LandingFacts facts) {
        return pass(handedBack, Map.of(), Map.of(), facts);
    }

    private static Pass pass(Map<String, HandedBack> handedBack, Map<String, EpicReconciliation.EndedPlan> ends,
            Map<String, WorkflowStatus.Activity> activities, LandingFacts facts) {
        return Pass.builder().landingFacts(facts).handedBack(handedBack).endedPlans(ends).activities(activities)
                .at(AT).build();
    }

    /** A pass that observes the ends of plans and nothing else. */
    private static Pass endsPass(Map<String, EpicReconciliation.EndedPlan> ends, LandingFacts facts) {
        return pass(Map.of(), ends, Map.of(), facts);
    }

    private EpicQueueRow createFollowUp(EpicQueueRow.FollowUp.Kind kind, EpicQueueRow.Status status,
            List<String> prerequisites) {
        var followUpId = "follow-" + planId;
        return queue.create(position -> EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION).planId(followUpId).ordinal("PLAN-" + followUpId)
                .position(position).status(status).prerequisites(prerequisites)
                .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(followUpId + ".java"), List.of()))
                .specSection("surface-check").doneWhen("the follow-up landed")
                .followUp(new EpicQueueRow.FollowUp(planId, "FU-1", kind, null))
                .stagedAt(AT.minusSeconds(60)).updatedAt(AT.minusSeconds(60)).build());
    }

    private static PullRequestObservation observed(PullRequestObservation.State state, @Nullable String mergedHead) {
        return PullRequestObservation.builder().state(state).headSha(mergedHead).mergedHeadSha(mergedHead).build();
    }

    private HandedBack mergedAtLastPush(@Nullable LessonId lessonId) {
        return new HandedBack(observed(PullRequestObservation.State.MERGED, pushedHead), pushedHead, lessonId, null);
    }

    private HandedBack unmerged(Unmerged kind, LessonId lessonId) {
        return switch (kind) {
            case MERGED_WITH_ANOTHER_HEAD -> new HandedBack(observed(PullRequestObservation.State.MERGED,
                    WorkflowGenerators.commitShas().next()), pushedHead, lessonId, null);
            case CLOSED -> new HandedBack(observed(PullRequestObservation.State.CLOSED, null), pushedHead, lessonId, null);
            case NO_PULL_REQUEST -> HandedBack.withoutPullRequest();
        };
    }

    private LessonId createLesson() {
        var remedy = new LessonFrontMatter.Remedy(LessonFrontMatter.Remedy.Kind.CHECK,
                "add a deterministic check for the trap", null);
        var submitted = LessonSubmission.Submission.builder().title("A lesson").component("workflow")
                .category(LessonFrontMatter.Category.BUG).rule(null).remedy(remedy)
                .provenance(LessonFrontMatter.Provenance.OPERATOR_ACTION).body("the lesson body").build();
        var facts = LessonSubmission.CreatingTransition.builder().planId(planId)
                .references(List.of(new LessonFrontMatter.Source(LessonFrontMatter.Source.Kind.OPERATOR_ACTION,
                        "test", null)))
                .writingTaskGivenUntrustedText(false).planReadThirdPartyContent(false).build();
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessonScope.lockKey());
            var transaction = ScopeTransaction.open(lock, lessonScope, audit, CLOCK);
            var outcome = new LessonSubmission(lessons, Set.of(), "0.1").submit(transaction, submitted, facts, CLOCK);
            transaction.commit();
            return assertInstanceOf(LessonSubmission.Created.class, outcome, "The lesson is created").lessonId();
        }
    }

    private void claim(LessonId lessonId, String claimingPlan) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(lessonScope.lockKey());
            var transaction = ScopeTransaction.open(lock, lessonScope, audit, CLOCK);
            lessons.claim(transaction, lessonId, claimingPlan, AT.minusSeconds(30));
            transaction.commit();
        }
    }

    private Lesson lesson(LessonId lessonId) {
        return assertInstanceOf(LessonResolution.Found.class, lessons.get(lessonId),
                "the lesson resolves in the store").lesson();
    }

    private static EpicReconciliation.EndedPlan ended(PlanOutcome outcome) {
        return EpicReconciliation.EndedPlan.builder().outcome(outcome).reason("the operator ended it").channel("cli")
                .build();
    }

    private void landHandedBack(String landedPlan) {
        var members = new LinkedHashMap<>(CoreGenerators.landingEnvelopes(landedPlan).next().members());
        members.put(LandingEnvelopeCodec.FIELD_IDENTITY, """
                {"plan_id":"%s","outcome":"handed_back","landing":"full","plan_sources":["description"],\
                "recipe":null,"prs":[7],"merge_state":{"value":"open","provenance":"derived"},"owed":[]}"""
                .formatted(landedPlan));
        landings.append(audit, new LandingRecord(LandingRecord.FORMAT_VERSION, landedPlan,
                new LandingEnvelope(members)));
    }

    private String notifyLanding(String landedPlan) {
        return inbox.appendMessage(audit, AT.minusSeconds(20),
                new MessageEvent.Sender(MessageEvent.Scope.PLAN, landedPlan), MessageEvent.Kind.LANDING_NOTIFICATION,
                "the plan was handed back", "the landing", null).messageId();
    }

    private void process(String messageId) {
        for (var event : List.of(MessageEvent.Event.CLAIMED, MessageEvent.Event.PROCESSED)) {
            inbox.appendTransition(audit, MessageEvent.builder().formatVersion(MessageEvent.FORMAT_VERSION)
                    .event(event).messageId(messageId).at(AT.minusSeconds(10)).by(epicId)
                    .outcome(event == MessageEvent.Event.PROCESSED ? "analyzed" : null).build());
        }
    }

    private List<MessageEvent> eventsOf(MessageEvent.Event event) {
        return inbox.fold().messages().stream().flatMap(message -> message.events().stream())
                .filter(found -> found.event() == event).toList();
    }

    private HandedBack mergedWithFacts(String mergeCommit) {
        return new HandedBack(observed(PullRequestObservation.State.MERGED, pushedHead), pushedHead, null,
                new EpicReconciliation.MergeFacts(7, mergeCommit));
    }

    /** Changes the file of a lesson outside a transaction, so its digest no longer is the recorded one. */
    private void tamper(LessonId lessonId) throws IOException {
        Files.writeString(lessons.store(lessonId), "\nedited by hand\n", StandardCharsets.UTF_8,
                StandardOpenOption.APPEND);
    }

    private EpicQueueRow createDependant(String rowPlanId, List<String> prerequisites) {
        var row = createRow(rowPlanId, EpicQueueRow.Status.STAGED)
                .withStaging(prerequisites, new EpicQueueRow.DeclaredSurface(List.of(rowPlanId + ".java"), List.of()),
                        AT.minusSeconds(60))
                .withHeld(new EpicQueueRow.Held(EpicEndedPlanReaction.PREREQUISITE_ENDED, AT.minusSeconds(30)),
                        AT.minusSeconds(30));
        queue.replace(row);
        return row;
    }

    private EpicLaunchability.Verdict launchability(String rowPlanId, String landedPlan) {
        var rows = new LinkedHashMap<String, EpicQueueRow>();
        queue.list().rows().forEach(row -> rows.put(row.planId(), row));
        return EpicLaunchability.evaluate(rows.get(rowPlanId), rows, EpicLaunchability.Facts.builder()
                .landings(Map.of(landedPlan, new EpicLaunchability.LandingState(landings.contains(landedPlan), true,
                        true))).build());
    }

    @Nested
    @DisplayName("One fault")
    class OneFault {

        @Test
        @DisplayName("in a lesson file settles both merged rows, retires the sound lesson and changes no damaged one")
        void tamperedLessonDoesNotStopThePass() throws Exception {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var second = "second-" + planId;
            createRow(second, EpicQueueRow.Status.HANDED_BACK);
            var damaged = createLesson();
            var sound = createLesson();
            tamper(damaged);
            var before = Files.readString(lessons.store(damaged), StandardCharsets.UTF_8);

            var result = reconciliation.run(pass(Map.of(planId, mergedAtLastPush(damaged), second,
                    mergedAtLastPush(sound))));

            assertAll("a pass over a damaged and a sound lesson",
                    () -> assertEquals(EpicQueueRow.Status.MERGED, statusOf(planId),
                            "the row of the damaged lesson is merged"),
                    () -> assertEquals(EpicQueueRow.Status.MERGED, statusOf(second),
                            "the row of the sound lesson is merged"),
                    () -> assertEquals(LessonFrontMatter.Status.RETIRED, lesson(sound).frontMatter().status(),
                            "the sound lesson is retired"),
                    () -> assertEquals(before, Files.readString(lessons.store(damaged), StandardCharsets.UTF_8),
                            "the damaged lesson stays as it is"),
                    () -> assertEquals(2, result.landingsWritten().size(), "both landings are derived"),
                    () -> assertEquals(List.of(new EpicReconciliation.LessonLeft(planId,
                            new LessonResolution.Unavailable(damaged, LessonResolution.Refusal.STORE_TAMPERED,
                                    null))), result.lessonsLeft(), "the damaged lesson is named with its state"));
        }

        @Test
        @DisplayName("of a lesson file replaced by a link settles the row and names the lesson as unreadable")
        void linkedLessonDoesNotStopThePass() throws Exception {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var linked = createLesson();
            var moved = base.resolve("moved.md");
            Files.move(lessons.store(linked), moved);
            Files.createSymbolicLink(lessons.store(linked), moved);

            var result = reconciliation.run(pass(Map.of(planId, mergedAtLastPush(linked))));

            assertAll("a pass over a linked lesson",
                    () -> assertEquals(EpicQueueRow.Status.MERGED, statusOf(planId), "the row is settled as merged"),
                    () -> assertTrue(landings.contains(planId), "the landing facts are recorded"),
                    () -> assertEquals(List.of(new EpicReconciliation.LessonLeft(planId,
                                    new LessonResolution.Unavailable(linked,
                                            LessonResolution.Refusal.PRESENT_UNREADABLE, null))),
                            result.lessonsLeft(), "the linked lesson is named as unreadable"));
        }

        @Test
        @DisplayName("of an operator's reason above the bound of a message ends no pass and is told cut")
        void longReasonIsToldCut() {
            createRow(planId, EpicQueueRow.Status.RUNNING);
            var reason = "r".repeat(MessageEvent.BODY_MAX_LENGTH + 1);
            var pass = endsPass(Map.of(planId, EpicReconciliation.EndedPlan.builder()
                    .outcome(PlanOutcome.CANCELLED).reason(reason).channel("cli").build()), deriving());

            reconciliation.run(pass);

            assertAll("the end with a long reason",
                    () -> assertEquals(EpicQueueRow.Status.CANCELLED, statusOf(planId), "the row follows the end"),
                    () -> assertEquals(MessageEvent.BODY_MAX_LENGTH, eventsOf(MessageEvent.Event.MESSAGE).getFirst()
                            .body().length(), "the body is cut to its bound"));
        }

        @Test
        @DisplayName("in another line of the inbox reports no end that is told already")
        void toldEndBesideAnUnreadableLine() throws Exception {
            createRow(planId, EpicQueueRow.Status.RUNNING);
            var pass = endsPass(Map.of(planId, ended(PlanOutcome.CANCELLED)), deriving());
            reconciliation.run(pass);
            Files.writeString(inbox.store(), "{\"format_version\":1,\n", StandardCharsets.UTF_8,
                    StandardOpenOption.APPEND);

            var result = reconciliation.run(pass);

            assertEquals(List.of(), result.failures(), "the readable record is found");
        }

        @Test
        @DisplayName("in the derivation of one landing leaves that row unlanded and derives the others")
        void failingDerivationLeavesTheOthers() {
            createRow(planId, EpicQueueRow.Status.MERGED);
            var second = "z-" + planId;
            createRow(second, EpicQueueRow.Status.MERGED);
            var derive = deriving();
            var pass = pass(Map.of(), derivedPlanId -> {
                if (derivedPlanId.equals(planId)) {
                    throw new UncheckedIOException(new IOException("the archive cannot be read"));
                }
                return derive.derive(derivedPlanId);
            });

            var result = reconciliation.run(pass);

            assertAll("a pass whose first derivation fails",
                    () -> assertEquals(List.of(second), result.landingsWritten(), "the other row is derived"),
                    () -> assertEquals(List.of(planId), result.stillUnlanded(), "the failed row stays unlanded"),
                    () -> assertEquals(List.of(planId), result.failures().stream()
                            .map(EpicReconciliation.Failure::planId).toList(), "the failed row is named"));
        }

        @Test
        @DisplayName("in the inbox leaves the end untold and named, and the row follows all the same")
        void unreadableInboxLeavesTheEndUntold() throws Exception {
            createRow(planId, EpicQueueRow.Status.RUNNING);
            Files.writeString(inbox.store(), "{\"format_version\":1,\n", StandardCharsets.UTF_8);

            var result = reconciliation.run(endsPass(Map.of(planId, ended(PlanOutcome.CANCELLED)), deriving()));

            assertAll("the end beside an unreadable inbox line",
                    () -> assertEquals(EpicQueueRow.Status.CANCELLED, statusOf(planId), "the row follows the end"),
                    () -> assertEquals(List.of(), result.endsTold(), "no record is appended on a guess"),
                    () -> assertEquals(List.of(planId), result.failures().stream()
                            .map(EpicReconciliation.Failure::planId).toList(), "the untold end is named"));
        }

        @Test
        @DisplayName("of an inbox that cannot be read ends no pass: the other rows are settled and its work stays owed")
        void inboxThatCannotBeReadStopsNoOtherStep() throws Exception {
            createRow(planId, EpicQueueRow.Status.RUNNING);
            var landed = "landed-" + planId;
            createRow(landed, EpicQueueRow.Status.HANDED_BACK);
            landHandedBack(landed);
            var unlanded = "unlanded-" + planId;
            createRow(unlanded, EpicQueueRow.Status.HANDED_BACK);
            Files.createDirectories(inbox.store());

            var result = reconciliation.run(pass(
                    Map.of(landed, mergedWithFacts(WorkflowGenerators.commitShas().next()), unlanded,
                            mergedAtLastPush(null)),
                    Map.of(planId, ended(PlanOutcome.CANCELLED)), Map.of(), deriving()));

            assertAll("a pass beside an inbox that is a directory",
                    () -> assertEquals(EpicQueueRow.Status.CANCELLED, statusOf(planId), "the row follows the end"),
                    () -> assertEquals(EpicQueueRow.Status.MERGED, statusOf(unlanded), "the other row is settled"),
                    () -> assertEquals(List.of(unlanded), result.landingsWritten(), "its landing is derived"),
                    () -> assertEquals(List.of(), result.endsTold(), "no end is named as told"),
                    () -> assertEquals(List.of(landed), result.mergeFactsOwed(), "the merge facts stay owed"),
                    () -> assertEquals(List.of(planId, landed), result.failures().stream()
                            .map(EpicReconciliation.Failure::planId).toList(), "both failed steps are named"));
        }
    }

    @Nested
    @DisplayName("The edge to a prerequisite follow-up that an interrupted staging left out")
    class FollowUpEdge {

        @Test
        @DisplayName("is written by the pass onto the row of the started source, once")
        void isCompletedOnce() {
            createRow(planId, EpicQueueRow.Status.RUNNING);
            var followUp = createFollowUp(EpicQueueRow.FollowUp.Kind.PREREQUISITE, EpicQueueRow.Status.STAGED,
                    List.of());

            var first = reconciliation.run(pass(Map.of()));
            var second = reconciliation.run(pass(Map.of()));

            assertAll("the source that waits for its follow-up",
                    () -> assertEquals(List.of(followUp.planId()), queue.read(planId).orElseThrow().prerequisites(),
                            "the source's row names the follow-up"),
                    () -> assertEquals(EpicQueueRow.Status.RUNNING, statusOf(planId), "the source keeps running"),
                    () -> assertEquals(followUp, queue.read(followUp.planId()).orElseThrow(),
                            "the follow-up's row is unchanged"),
                    () -> assertEquals(List.of(planId), first.edgesCompleted(), "the pass names the source"),
                    () -> assertTrue(first.reconciled(), "the pass that wrote it is reconciled"),
                    () -> assertFalse(second.reconciled(), "the second pass writes nothing"));
        }

        @Test
        @DisplayName("is not written where it would close a cycle, and the pass names the follow-up")
        void closesNoCycle() {
            createRow(planId, EpicQueueRow.Status.RUNNING);
            var between = "between-" + planId;
            queue.replace(createRow(between, EpicQueueRow.Status.STAGED).withStaging(List.of(planId),
                    new EpicQueueRow.DeclaredSurface(List.of(between + ".java"), List.of()), AT.minusSeconds(60)));
            var followUp = createFollowUp(EpicQueueRow.FollowUp.Kind.PREREQUISITE, EpicQueueRow.Status.STAGED,
                    List.of(between));

            var result = reconciliation.run(pass(Map.of()));

            assertAll("a follow-up that relies on its source",
                    () -> assertEquals(List.of(), queue.read(planId).orElseThrow().prerequisites(),
                            "the source's row gains no edge"),
                    () -> assertEquals(List.of(followUp.planId()), result.failures().stream()
                            .map(EpicReconciliation.Failure::planId).toList(), "the follow-up is named"),
                    () -> assertFalse(result.reconciled(), "the pass wrote nothing"));
        }

        @ParameterizedTest
        @CsvSource({"STAGED,PREREQUISITE,STAGED", "HANDED_BACK,PREREQUISITE,STAGED", "RUNNING,DEFERRED,STAGED",
                "RUNNING,PREREQUISITE,CANCELLED", "RUNNING,PREREQUISITE,MERGED"})
        @DisplayName("is not made up for a source that does not run, another kind or a follow-up that is over")
        void isNotMadeUp(EpicQueueRow.Status sourceStatus, EpicQueueRow.FollowUp.Kind kind,
                EpicQueueRow.Status followUpStatus) {
            createRow(planId, sourceStatus);
            createFollowUp(kind, followUpStatus, List.of());

            reconciliation.run(pass(Map.of(), _ -> Optional.empty()));

            assertEquals(List.of(), queue.read(planId).orElseThrow().prerequisites(), "the source gains no edge");
        }
    }

    @Nested
    @DisplayName("The merge of a plan whose landing says handed_back")
    class MergedAfterHandBack {

        @Test
        @DisplayName("is annotated once over two passes, and the landing stays as it is")
        void annotatedOnce() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            landHandedBack(planId);
            var before = landings.list().records();
            var messageId = notifyLanding(planId);
            process(messageId);
            var mergeCommit = WorkflowGenerators.commitShas().next();
            var pass = pass(Map.of(planId, mergedWithFacts(mergeCommit)));

            var first = reconciliation.run(pass);
            var second = reconciliation.run(pass);

            var annotations = eventsOf(MessageEvent.Event.ANNOTATION);
            assertAll("the merge facts in the ledger",
                    () -> assertEquals(1, annotations.size(), "two passes write one annotation"),
                    () -> assertEquals(messageId, annotations.getFirst().messageId(),
                            "it annotates the plan's landing message"),
                    () -> assertEquals("%s pull_request=7 merge_commit=%s head=%s".formatted(
                            EpicReconciliation.MERGED_NOTE, mergeCommit, pushedHead),
                            annotations.getFirst().note(), "the note holds the three merge facts"),
                    () -> assertEquals(before, landings.list().records(), "the one landing is unchanged"),
                    () -> assertEquals(List.of(planId), first.mergesAnnotated(), "the first pass names it"),
                    () -> assertFalse(second.reconciled(), "the second pass writes nothing"));
        }

        @Test
        @DisplayName("stays owed while the inbox holds no landing message, and while the pushed head is not known")
        void owedWithoutMessageOrHead() {
            createRow(planId, EpicQueueRow.Status.MERGED);
            landHandedBack(planId);
            var merge = new EpicReconciliation.MergeFacts(7, WorkflowGenerators.commitShas().next());

            var withoutMessage = reconciliation.run(pass(Map.of(planId, mergedWithFacts(merge.mergeCommit()))));
            process(notifyLanding(planId));
            var withoutHead = reconciliation.run(pass(Map.of(planId, new HandedBack(null, null, null, merge))));

            assertAll("the merge no annotation can hold yet",
                    () -> assertEquals(List.of(planId), withoutMessage.mergeFactsOwed(), "no message leaves it owed"),
                    () -> assertEquals(List.of(planId), withoutHead.mergeFactsOwed(), "no head leaves it owed"),
                    () -> assertEquals(List.of(), eventsOf(MessageEvent.Event.ANNOTATION), "nothing is annotated"));
        }

        @Test
        @DisplayName("stays owed while the message is not processed, and a later pass annotates it")
        void owedUntilProcessed() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            landHandedBack(planId);
            var messageId = notifyLanding(planId);
            var pass = pass(Map.of(planId, mergedWithFacts(WorkflowGenerators.commitShas().next())));

            var pending = reconciliation.run(pass);
            process(messageId);
            var withoutFacts = reconciliation.run(pass(Map.of()));
            var later = reconciliation.run(pass);

            assertAll("the passes around the processing",
                    () -> assertEquals(EpicQueueRow.Status.MERGED, statusOf(planId), "the row is merged at once"),
                    () -> assertEquals(List.of(planId), pending.mergeFactsOwed(), "the pending message is owed"),
                    () -> assertEquals(List.of(planId), withoutFacts.mergeFactsOwed(), "missing facts stay owed"),
                    () -> assertEquals(List.of(planId), later.mergesAnnotated(), "the later pass annotates"),
                    () -> assertEquals(1, eventsOf(MessageEvent.Event.ANNOTATION).size(), "it is one annotation"));
        }
    }

    @Nested
    @DisplayName("What an act of the operator left untold")
    class UntoldActs {

        private EpicPlanFollow follow() {
            EpicToldPort port = createNiceMock(EpicToldPort.class);
            expect(port.linkage(planId)).andReturn(EpicLinkage.State.ORCHESTRATED).anyTimes();
            expect(port.appendMessage(anyObject(), anyObject(), anyObject(), anyString(), anyString(), isNull()))
                    .andAnswer(() -> inbox.appendMessage(audit, getCurrentArgument(0), getCurrentArgument(1),
                            getCurrentArgument(2), getCurrentArgument(3), getCurrentArgument(4), null)).anyTimes();
            replay(port);
            return new EpicPlanFollow(queue, port);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("is one record whether the pass or the follow comes first")
        void passAndFollowTellOnce(boolean passFirst) {
            createRow(planId, EpicQueueRow.Status.RUNNING);
            var pass = endsPass(Map.of(planId, ended(PlanOutcome.CANCELLED)), deriving());

            if (passFirst) {
                reconciliation.run(pass);
            }
            follow().onOutcome(planId, PlanOutcome.CANCELLED, "the operator ended it", "cli", null, AT);
            if (!passFirst) {
                reconciliation.run(pass);
            }

            assertAll("the end two writers tell",
                    () -> assertEquals(1, eventsOf(MessageEvent.Event.MESSAGE).size(), "the end is told once"),
                    () -> assertEquals(EpicQueueRow.Status.CANCELLED, statusOf(planId), "the row is cancelled"));
        }

        @Test
        @DisplayName("or told late: the follow of a merge ends the hold the hand-back caused")
        void followOfAMergeLiftsTheHold() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var dependant = "dependant-" + planId;
            createDependant(dependant, List.of(planId));

            follow().onOutcome(planId, PlanOutcome.MERGED, "merged", "cli", null, AT);

            assertNull(queue.read(dependant).orElseThrow().held(), "the hold ends with its reason");
        }

        @ParameterizedTest
        @EnumSource(value = PlanOutcome.class, names = {"CANCELLED", "ABANDONED", "ABORTED"})
        @DisplayName("is appended by one pass for an end, and by the next pass not again")
        void missingEndIsToldOnce(PlanOutcome outcome) {
            createRow(planId, EpicQueueRow.Status.RUNNING);
            var pass = endsPass(Map.of(planId, ended(outcome)), deriving());

            var first = reconciliation.run(pass);
            var second = reconciliation.run(pass);

            var told = eventsOf(MessageEvent.Event.MESSAGE);
            assertAll("the end the follow did not tell",
                    () -> assertEquals(1, told.size(), "two passes append one record"),
                    () -> assertEquals(EpicPlanFollow.inboxKindFor(outcome).orElseThrow(), told.getFirst().kind(),
                            "the record has the kind of the end"),
                    () -> assertEquals(planId, told.getFirst().sender().id(), "the sender is the plan"),
                    () -> assertEquals("channel=cli reason=the operator ended it", told.getFirst().body(),
                            "the body is the one of the follow"),
                    () -> assertEquals(List.of(planId), first.endsTold(), "the pass names the told end"),
                    () -> assertFalse(second.reconciled(), "the second pass writes nothing"));
        }

        @ParameterizedTest
        @EnumSource(WorkflowStatus.Activity.class)
        @DisplayName("is made good for the row of a live plan, which takes its activity, and no record is made up")
        void rowTakesTheActivity(WorkflowStatus.Activity activity) {
            createRow(planId, EpicQueueRow.Status.RUNNING);
            var staged = "staged-" + planId;
            createRow(staged, EpicQueueRow.Status.STAGED);
            var pass = pass(Map.of(), Map.of(), Map.of(planId, activity, staged, activity), deriving());

            reconciliation.run(pass);

            assertAll("the rows of two live plans",
                    () -> assertEquals(EpicPlanFollow.statusFor(activity), statusOf(planId),
                            "the started row takes the activity"),
                    () -> assertEquals(EpicQueueRow.Status.STAGED, statusOf(staged),
                            "a staged row is the start's to move"),
                    () -> assertEquals(List.of(), eventsOf(MessageEvent.Event.MESSAGE), "no record is made up"));
        }
    }

    @Nested
    @DisplayName("The hold prerequisite_ended")
    class PrerequisiteHold {

        @Test
        @DisplayName("is lifted with the merge of the handed-back plan, and stays for a row that relies on another end")
        void liftedWithItsReason() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var cancelled = "cancelled-" + planId;
            createRow(cancelled, EpicQueueRow.Status.CANCELLED);
            var dependant = "dependant-" + planId;
            createDependant(dependant, List.of(planId));
            var through = "through-" + planId;
            createDependant(through, List.of(dependant));
            var both = "both-" + planId;
            var stillHeld = createDependant(both, List.of(planId, cancelled));

            reconciliation.run(pass(Map.of(planId, mergedAtLastPush(null))));

            assertAll("the dependants of a merged and of a cancelled plan",
                    () -> assertNull(queue.read(dependant).orElseThrow().held(), "the hold ends with its reason"),
                    () -> assertInstanceOf(EpicLaunchability.Launchable.class, launchability(dependant, planId),
                            "the dependant is launchable after the landing"),
                    () -> assertNull(queue.read(through).orElseThrow().held(), "a transitive hold ends as well"),
                    () -> assertEquals(stillHeld, queue.read(both).orElseThrow(),
                            "a row that relies on a cancelled plan stays"));
        }

        @Test
        @DisplayName("is the only one that is lifted: an operator's hold stays")
        void operatorHoldStays() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var dependant = "dependant-" + planId;
            var operatorHold = new EpicQueueRow.Held("operator", AT.minusSeconds(30));
            queue.replace(createDependant(dependant, List.of(planId)).withHeld(operatorHold, AT.minusSeconds(30)));

            reconciliation.run(pass(Map.of(planId, mergedAtLastPush(null))));

            assertEquals(operatorHold, queue.read(dependant).orElseThrow().held(), "the operator's hold is kept");
        }

        @Test
        @DisplayName("stays while the row of a prerequisite is a path that cannot be read as a row")
        void staysBesideARowThatIsNoFile() throws Exception {
            var dependant = "dependant-" + planId;
            var held = createDependant(dependant, List.of(planId));
            Files.createDirectory(ledgerDirectory.resolve(EpicQueueStore.DIRECTORY_NAME)
                    .resolve(planId + EpicQueueStore.FILE_SUFFIX));

            var result = reconciliation.run(pass(Map.of()));

            assertAll("the hold beside an unreadable prerequisite",
                    () -> assertEquals(held, queue.read(dependant).orElseThrow(), "the dependant's row is unchanged"),
                    () -> assertEquals(List.of(), result.holdsLifted(), "no hold is named as lifted"));
        }
    }

    @Nested
    @DisplayName("A handed-back row")
    class HandedBackRows {

        @Test
        @DisplayName("merged at the last recorded push becomes merged with its landing and its lesson retired applied")
        void mergedAtTheLastPush() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var lessonId = createLesson();

            var result = reconciliation.run(pass(Map.of(planId, mergedAtLastPush(lessonId))));

            var retired = lesson(lessonId).frontMatter();
            assertAll("the merged handed-back row",
                    () -> assertEquals(EpicQueueRow.Status.MERGED, statusOf(planId), "the row becomes merged"),
                    () -> assertTrue(landings.contains(planId), "the landing facts are recorded"),
                    () -> assertEquals(LessonFrontMatter.Status.RETIRED, retired.status(),
                            "the lesson is retired in that step"),
                    () -> assertEquals(LessonFrontMatter.Retired.Verdict.APPLIED, retired.retired().verdict(),
                            "the retirement verdict is applied"),
                    () -> assertEquals(planId, retired.retired().by(), "the retirement names the plan"),
                    () -> assertEquals(List.of(planId), result.rowsWritten(), "the pass names the row it wrote"),
                    () -> assertEquals(List.of(planId), result.landingsWritten(),
                            "the pass names the landing it wrote"),
                    () -> assertTrue(result.reconciled(), "a pass that wrote ends reconciled"));
        }

        @Test
        @DisplayName("retires a lesson the plan still claims and leaves one another plan claimed since")
        void lessonClaims() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var ownClaim = createLesson();
            claim(ownClaim, planId);
            var otherPlan = "other-" + planId;
            var claimedSince = createLesson();
            claim(claimedSince, otherPlan);

            reconciliation.run(pass(Map.of(planId, mergedAtLastPush(claimedSince))));

            var own = lesson(ownClaim).frontMatter();
            var other = lesson(claimedSince).frontMatter();
            assertAll("the lessons of the merged plan",
                    () -> assertEquals(EpicQueueRow.Status.MERGED, statusOf(planId), "the row becomes merged"),
                    () -> assertEquals(LessonFrontMatter.Status.RETIRED, own.status(),
                            "the plan's own claim ends retired"),
                    () -> assertNull(own.claim(), "the retired lesson keeps no claim"),
                    () -> assertEquals(LessonFrontMatter.Status.ACTIVE, other.status(),
                            "the lesson another plan claimed stays active"),
                    () -> assertEquals(otherPlan, other.claim().planId(),
                            "the other plan keeps its claim"));
        }

        @Test
        @DisplayName("merged while another plan claimed its only lesson becomes merged and writes no lesson")
        void onlyLessonClaimedByAnotherPlan() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var claimedSince = createLesson();
            claim(claimedSince, "other-" + planId);
            var before = lesson(claimedSince);

            reconciliation.run(pass(Map.of(planId, mergedAtLastPush(claimedSince))));

            assertAll("the lesson another plan claimed",
                    () -> assertEquals(EpicQueueRow.Status.MERGED, statusOf(planId), "the row becomes merged"),
                    () -> assertEquals(before, lesson(claimedSince), "the lesson stays as it is"));
        }

        @ParameterizedTest
        @EnumSource(Unmerged.class)
        @DisplayName("merged with another head, closed, or without a pull request becomes abandoned, lesson active")
        void abandoned(Unmerged kind) {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var lessonId = createLesson();

            var result = reconciliation.run(pass(Map.of(planId, unmerged(kind, lessonId))));

            assertAll("the abandoned handed-back row",
                    () -> assertEquals(EpicQueueRow.Status.ABANDONED, statusOf(planId), "the row becomes abandoned"),
                    () -> assertEquals(LessonFrontMatter.Status.ACTIVE, lesson(lessonId).frontMatter().status(),
                            "the lesson stays active"),
                    () -> assertFalse(landings.contains(planId), "an abandoned row gets no landing record"),
                    () -> assertTrue(result.reconciled(), "a pass that wrote a row ends reconciled"));
        }

        @Test
        @DisplayName("stays handed_back while the pull request is open, and a merge on the next pass settles all")
        void openThenMerged() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var lessonId = createLesson();
            var open = new HandedBack(observed(PullRequestObservation.State.OPEN, pushedHead), pushedHead, lessonId, null);

            var whileOpen = reconciliation.run(pass(Map.of(planId, open)));
            var statusWhileOpen = statusOf(planId);
            var lessonWhileOpen = lesson(lessonId).frontMatter().status();
            var afterMerge = reconciliation.run(pass(Map.of(planId, mergedAtLastPush(lessonId))));

            assertAll("the open pull request and its later merge",
                    () -> assertEquals(EpicQueueRow.Status.HANDED_BACK, statusWhileOpen,
                            "the row stays handed_back while open"),
                    () -> assertEquals(LessonFrontMatter.Status.ACTIVE, lessonWhileOpen,
                            "the lesson stays active while open"),
                    () -> assertFalse(whileOpen.reconciled(), "a pass that wrote nothing is not reconciled"),
                    () -> assertEquals(EpicQueueRow.Status.MERGED, statusOf(planId),
                            "the next pass makes the row merged"),
                    () -> assertTrue(landings.contains(planId), "the next pass records the landing"),
                    () -> assertEquals(LessonFrontMatter.Status.RETIRED, lesson(lessonId).frontMatter().status(),
                            "the next pass retires the lesson"),
                    () -> assertTrue(afterMerge.reconciled(), "the settling pass ends reconciled"));
        }

        @Test
        @DisplayName("is left alone by an unavailable or missing observation; a merge without a recorded push abandons")
        void undecided() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var unobserved = "unobserved-" + planId;
            createRow(unobserved, EpicQueueRow.Status.HANDED_BACK);
            var unpushed = "unpushed-" + planId;
            createRow(unpushed, EpicQueueRow.Status.HANDED_BACK);
            var unavailable = new HandedBack(observed(PullRequestObservation.State.UNAVAILABLE, null), pushedHead,
                    null, null);
            var mergedWithoutPush = new HandedBack(observed(PullRequestObservation.State.MERGED, pushedHead), null,
                    null, null);

            var result = reconciliation.run(pass(Map.of(planId, unavailable, unpushed, mergedWithoutPush)));

            assertAll("the rows no observation decides",
                    () -> assertEquals(EpicQueueRow.Status.HANDED_BACK, statusOf(planId),
                            "an unavailable observation decides nothing"),
                    () -> assertEquals(EpicQueueRow.Status.HANDED_BACK, statusOf(unobserved),
                            "a row without an observation is left alone"),
                    () -> assertEquals(EpicQueueRow.Status.ABANDONED, statusOf(unpushed),
                            "a merge without a recorded push is another head"),
                    () -> assertEquals(List.of(unpushed), result.rowsWritten(), "only the decided row is written"));
        }

        @Test
        @DisplayName("resumes after a crash between the lesson's retirement and the row's write")
        void crashAfterTheRetirement() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var lessonId = createLesson();
            try (var lock = locks.openTransaction()) {
                lock.acquire(lessonScope.lockKey());
                var transaction = ScopeTransaction.open(lock, lessonScope, audit, CLOCK);
                lessons.endClaimApplied(transaction, lessonId, planId, AT.minusSeconds(10));
                transaction.commit();
            }
            var retiredBefore = lesson(lessonId);

            var result = reconciliation.run(pass(Map.of(planId, mergedAtLastPush(lessonId))));

            assertAll("the pass after the crash",
                    () -> assertEquals(EpicQueueRow.Status.MERGED, statusOf(planId), "the row is written merged"),
                    () -> assertEquals(retiredBefore, lesson(lessonId), "the retired lesson is left untouched"),
                    () -> assertTrue(result.reconciled(), "the resumed pass ends reconciled"));
        }
    }

    @Nested
    @DisplayName("A shipped row")
    class ShippedRows {

        @Test
        @DisplayName("without a landing record is listed, gets its derived landing and ends the pass reconciled")
        void unlandedShippedIsDerived() {
            createRow(planId, EpicQueueRow.Status.MERGED);
            var landed = "landed-" + planId;
            createRow(landed, EpicQueueRow.Status.COMPLETED);
            landings.append(audit, new LandingRecord(LandingRecord.FORMAT_VERSION, landed,
                    CoreGenerators.landingEnvelopes(landed).next()));

            var result = reconciliation.run(pass(Map.of()));

            assertAll("the shipped row without a landing",
                    () -> assertEquals(List.of(planId), result.unlandedShipped(),
                            "the row is listed unlanded_shipped"),
                    () -> assertEquals(List.of(planId), derivedFor, "only its landing facts are derived"),
                    () -> assertTrue(landings.contains(planId), "the derived landing is recorded"),
                    () -> assertTrue(result.stillUnlanded().isEmpty(), "no shipped row stays unlanded"),
                    () -> assertTrue(result.reconciled(), "a pass that wrote a landing fact ends reconciled"));
        }

        @Test
        @DisplayName("stays listed while its facts cannot be derived, and that pass is not reconciled")
        void underivedStaysUnlanded() {
            createRow(planId, EpicQueueRow.Status.MERGED);
            var pass = pass(Map.of(), _ -> Optional.empty());

            var result = reconciliation.run(pass);

            assertAll("the shipped row whose facts are not derivable",
                    () -> assertEquals(List.of(planId), result.stillUnlanded(), "the row stays unlanded_shipped"),
                    () -> assertFalse(landings.contains(planId), "no landing record is invented"),
                    () -> assertFalse(result.reconciled(), "a pass that wrote neither is not reconciled"));
        }

        @Test
        @DisplayName("states a count of zero when every shipped row has its landing record")
        void countOfZeroIsStated() {
            createRow(planId, EpicQueueRow.Status.RUNNING);

            var result = reconciliation.run(pass(Map.of()));

            assertAll("the pass with nothing to reconcile",
                    () -> assertEquals(List.of(), result.unlandedShipped(), "the count of zero is stated"),
                    () -> assertTrue(derivedFor.isEmpty(), "no landing facts are derived"),
                    () -> assertFalse(result.reconciled(), "a pass that wrote neither is not reconciled"));
        }

        @Test
        @DisplayName("is not given a landing record that names another plan, and stays unlanded")
        void landingOfAnotherPlanIsNotAppended() {
            createRow(planId, EpicQueueRow.Status.MERGED);
            var foreignPlan = "foreign-" + planId;
            var foreign = new LandingRecord(LandingRecord.FORMAT_VERSION, foreignPlan,
                    CoreGenerators.landingEnvelopes(foreignPlan).next());
            var pass = pass(Map.of(), _ -> Optional.of(foreign));

            var result = reconciliation.run(pass);

            assertAll("the row whose derivation names another plan",
                    () -> assertEquals(List.of(planId), result.stillUnlanded(), "the row stays unlanded_shipped"),
                    () -> assertFalse(landings.contains(planId), "nothing is recorded for the row"),
                    () -> assertFalse(landings.contains(foreignPlan), "the foreign record is not appended"));
        }

        @Test
        @DisplayName("merged is read from the merged head, and from the head where the observation names no merged one")
        void mergedHeadDecides() {
            createRow(planId, EpicQueueRow.Status.HANDED_BACK);
            var byHead = "head-" + planId;
            createRow(byHead, EpicQueueRow.Status.HANDED_BACK);
            var otherHead = WorkflowGenerators.commitShas().next();
            var mergedElsewhere = new HandedBack(PullRequestObservation.builder()
                            .state(PullRequestObservation.State.MERGED).headSha(pushedHead).mergedHeadSha(otherHead).build(),
                    pushedHead, null, null);
            var mergedByHead = new HandedBack(PullRequestObservation.builder()
                    .state(PullRequestObservation.State.MERGED).headSha(pushedHead).build(), pushedHead, null, null);

            reconciliation.run(pass(Map.of(planId, mergedElsewhere, byHead, mergedByHead)));

            assertAll("the head the settlement compares",
                    () -> assertEquals(EpicQueueRow.Status.ABANDONED, statusOf(planId),
                            "another merged head abandons the row"),
                    () -> assertEquals(EpicQueueRow.Status.MERGED, statusOf(byHead),
                            "without a merged head the head decides"));
        }

        @Test
        @DisplayName("is listed and not derived while the landing store holds an unreadable line")
        void unreadableStoreDerivesNothing() throws Exception {
            createRow(planId, EpicQueueRow.Status.MERGED);
            Files.writeString(landings.store(), "{\"format_version\":1,\"plan_id\":\n", StandardCharsets.UTF_8);

            var result = reconciliation.run(pass(Map.of()));

            assertAll("the shipped row beside an unreadable landing line",
                    () -> assertEquals(List.of(planId), result.unlandedShipped(), "the row is listed unlanded"),
                    () -> assertTrue(derivedFor.isEmpty(), "no landing is derived over an unreadable store"),
                    () -> assertFalse(result.reconciled(), "the pass wrote nothing"));
        }
    }

    @Nested
    @DisplayName("A row of any other ended outcome")
    class EndedOutcomes {

        @ParameterizedTest
        @EnumSource(PlanOutcome.class)
        @DisplayName("takes the status the outcome table of EpicPlanFollow gives")
        void followsTheOneTable(PlanOutcome outcome) {
            createRow(planId, EpicQueueRow.Status.RUNNING);
            var pass = endsPass(Map.of(planId, ended(outcome)), _ -> Optional.empty());

            var result = reconciliation.run(pass);

            var expected = EpicPlanFollow.statusFor(outcome);
            assertAll("the row of the ended plan",
                    () -> assertEquals(expected.orElse(EpicQueueRow.Status.RUNNING), statusOf(planId),
                            "the row takes the status of the table"),
                    () -> assertEquals(expected.isPresent(), result.rowsWritten().contains(planId),
                            "the pass names the row only when it wrote it"));
        }

        @Test
        @DisplayName("leaves a terminal row and a row already at its status unwritten")
        void writesOnlyAChange() {
            var merged = createRow(planId, EpicQueueRow.Status.MERGED);
            var handedBack = "handed-" + planId;
            var already = createRow(handedBack, EpicQueueRow.Status.HANDED_BACK);
            var pass = endsPass(Map.of(planId, ended(PlanOutcome.CANCELLED), handedBack,
                    ended(PlanOutcome.HANDED_BACK)), _ -> Optional.empty());

            var result = reconciliation.run(pass);

            assertAll("the rows the outcomes do not move",
                    () -> assertEquals(merged, queue.read(planId).orElseThrow(), "a terminal row is unchanged"),
                    () -> assertEquals(already, queue.read(handedBack).orElseThrow(),
                            "a row already at its status is unchanged"),
                    () -> assertTrue(result.rowsWritten().isEmpty(), "the pass wrote no row"));
        }
    }
}
