/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.ChatCorePort;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionVote;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterItemCodec;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ReviewDraft;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.ChatContextSummary.Knows;

/**
 * The readers of the pushed core, one group per subject kind (State Catalogue, the table of the pushed core): what
 * each renders from the states of its stores the general test of the core does not write, and how the core keeps its
 * budgets when a subject holds more than fits.
 * <p>
 * The lines the tests name are the wording of the core, which is the contract of these readers; the ids are ones in
 * the grammar of their schemas.
 */
@EnableGeneratorController
@DisplayName("Chat core of the subjects")
class ChatCoreSubjectsTest {

    private static final String FIRST_QUESTION = "Q-001";
    private static final String SECOND_QUESTION = "Q-002";
    private static final String THIRD_QUESTION = "Q-003";
    private static final String DECISION_ID = "D-0001";
    private static final String OTHER_DECISION_ID = "D-0002";
    private static final String ASKING_ROLE = "implementer";
    private static final String KEEP = "keep";
    private static final String REVIEW_PROPOSES = "Review proposes: ";

    @TempDir
    Path base;

    private Instant at;
    private ChatCoreFixtures fixtures;
    private ChatCore core;

    @BeforeEach
    void setUp() {
        at = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
        fixtures = new ChatCoreFixtures(base, at);
        core = fixtures.core(Clock.fixed(at, ZoneOffset.UTC));
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "PLAN, ent-0123456789abcdef, PLAN, ent-0123456789abcdef, has no status in the store",
            "EPIC, ent-0123456789abcdef, EPIC, ent-0123456789abcdef, has no header in its ledger",
            "REGISTER_ITEM, EI-1, EPIC, ent-0123456789abcdef, has no header in its ledger",
            "DECISION, Q-001, PLAN, ent-0123456789abcdef, is in no question log or decision log",
            "ENDED_PLAN, Ended.Plan, WORKSPACE, , has no status in the store",
            "ENDED_EPIC, Ended.Epic, WORKSPACE, , has no header in its ledger"})
    @DisplayName("an id that can name no plan and no epic renders the one line of a missing store")
    void idThatNamesNoScopeRendersOneLine(ChatRecord.SubjectKind kind, String id, ChatRecord.ScopeType scopeType,
            String scopeId, String line) {
        var chat = new ChatCorePort.Chat(CoreGenerators.chatIds().next(), new ChatRecord.Subject(kind, id),
                new ChatRecord.Scope(scopeType, scopeId));

        var primed = core.prime(chat);

        assertAll(
                () -> assertTrue(primed.core().text().contains(line), "the line should say what is missing"),
                () -> assertTrue(primed.core().text().contains(id), "the line should name the subject's id"),
                () -> assertEquals(List.of(), primed.context().knows(), "an id of no scope yields no known entry"));
    }

    @Test
    @DisplayName("a register item whose chat names no epic is known by nothing")
    void registerItemWithoutEpicKnowsNothing() {
        var item = CoreGenerators.epicRegisterItems().next();

        var summary = core.summary(new ChatRecord.Subject(ChatRecord.SubjectKind.REGISTER_ITEM, item.itemId()),
                new ChatRecord.Scope(ChatRecord.ScopeType.WORKSPACE, null));

        assertAll(
                () -> assertEquals(List.of(), summary.knows(), "an item of no epic yields no known entry"),
                () -> assertEquals(at, summary.asOf(), "the summary should carry the clock's instant"));
    }

    @Nested
    @DisplayName("a decision")
    class Decisions {

        @Test
        @DisplayName("named by one of its questions it gives every part, who raised it and the answers")
        void decisionOfSeveralPartsGivesEveryPart() {
            var planId = fixtures.plan(null, 1);
            var reference = letters(20);
            var label = letters(10);
            var decision = QuestionRecord.Decision.builder().title(letters(30)).header(letters(60))
                    .description(letters(200)).evidence(List.of(
                    new QuestionRecord.Evidence(QuestionRecord.EvidenceKind.LINK, reference, label)))
                    .reversibility(QuestionRecord.Reversibility.COSTLY).revisits(OTHER_DECISION_ID).build();
            // The envelope is a JSON object of the question schema; its members are no subject of the core.
            var options = "{\"options\":[\"keep\",\"drop\"]}";
            var first = fixtures.asked(FIRST_QUESTION, FIRST_QUESTION).questionClass(QuestionRecord.QuestionClass.TASK)
                    .origin(QuestionRecord.Origin.MODEL).askingRole(ASKING_ROLE).planTaskId("TASK-001")
                    .decision(decision).build();
            var words = letters(40);
            fixtures.questions(new QuestionLog(fixtures.planScope(planId)), List.of(first,
                    fixtures.asked(SECOND_QUESTION, FIRST_QUESTION).envelope(options).build(),
                    fixtures.asked(THIRD_QUESTION, FIRST_QUESTION).build(),
                    answered(SECOND_QUESTION, QuestionRecord.Answer.builder().kind(QuestionRecord.AnswerKind.CHOSEN)
                            .branchKeys(List.of(KEEP)).ownWords(words).build()),
                    answered(THIRD_QUESTION, QuestionRecord.Answer.builder()
                            .kind(QuestionRecord.AnswerKind.NONE_FITS).branchKeys(List.of()).build())));

            var text = text(decisionOf(SECOND_QUESTION, new ChatSubject.Plan(planId)));

            assertAll(
                    () -> assertTrue(text.contains("Raised by: model, %s, role %s, task TASK-001".formatted(
                            first.sourceEntity(), ASKING_ROLE)), "the raiser should be given with role and task"),
                    () -> assertTrue(text.contains("- link %s (%s)".formatted(reference, label)),
                            "the evidence should carry its label"),
                    () -> assertTrue(text.contains("Revisits: " + OTHER_DECISION_ID),
                            "the revisited decision should be named"),
                    () -> assertTrue(text.contains("Part %s [task, asked]: {}".formatted(FIRST_QUESTION)),
                            "the first part should be given as asked"),
                    () -> assertTrue(text.contains("Part %s [clarification, answered]: %s".formatted(SECOND_QUESTION,
                                    options) + "\n" + "Answer: chosen [keep] — %s".formatted(words)),
                            "the answer should carry its own words"),
                    () -> assertTrue(text.contains("Part %s [clarification, answered]: {}".formatted(THIRD_QUESTION)
                            + "\nAnswer: none_fits []\n"), "an answer without words should end its line"));
        }

        @Test
        @DisplayName("named by its decision record it gives the revised envelope and that record alone")
        void decisionNamedByItsRecordGivesThatRecord() {
            var planId = fixtures.plan(null, 1);
            // The envelope is a JSON object of the question schema; its members are no subject of the core.
            var revised = "{\"revised\":true}";
            fixtures.questions(new QuestionLog(fixtures.planScope(planId)), List.of(
                    fixtures.asked(FIRST_QUESTION, FIRST_QUESTION).decision(decision()).build(),
                    QuestionRecord.builder().event(QuestionEvent.REVISED).questionId(FIRST_QUESTION).revision(2)
                            .envelope(revised).at(at).build(),
                    QuestionRecord.builder().event(QuestionEvent.ADJUDICATED).questionId(FIRST_QUESTION).revision(2)
                            .decisionId(DECISION_ID).at(at).build()));
            var taken = CoreGenerators.decisionRecords().next().toBuilder().decisionId(DECISION_ID).build();
            fixtures.decisions(new DecisionLog(fixtures.planScope(planId)), List.of(taken,
                    taken.toBuilder().decisionId(OTHER_DECISION_ID).build()));

            var primed = core.prime(ChatCoreFixtures.chat(decisionOf(DECISION_ID, new ChatSubject.Plan(planId))));
            var text = primed.core().text();

            assertAll(
                    () -> assertTrue(text.contains("Part %s [clarification, adjudicated]: %s".formatted(FIRST_QUESTION,
                            revised)), "the part should carry its newest envelope"),
                    () -> assertTrue(text.contains(("Decision record %s [decided] by role, role %s, choice %s, "
                                    + "confidence %d, reason %s").formatted(DECISION_ID, taken.decider().role(),
                                    taken.choice(), taken.confidence(), taken.reason())
                                    + "\n" + "Rationale: %s".formatted(taken.rationale())),
                            "the decision record should be given in full"),
                    () -> assertFalse(text.contains("Decision record " + OTHER_DECISION_ID),
                            "another decision's record is left out"),
                    () -> assertEquals(Knows.decision(DECISION_ID), primed.context().knows().getFirst(),
                            "the summary should name the decision"));
        }

        @Test
        @DisplayName("a record of a quorum without a question gives each vote on its line")
        void quorumRecordGivesItsVotes() {
            var planId = fixtures.plan(null, 1);
            var rationale = letters(30);
            var confidence = Generators.integers(0, 100).next();
            var asker = DecisionVote.builder().role(ASKING_ROLE).asker(true).branchKey(KEEP).confidence(confidence)
                    .rationale(rationale).build();
            // The queue task id is one in the grammar of the decision schema.
            var silent = DecisionVote.builder().role("review").asker(false).queueTaskId("qt-0123456789abcdef").build();
            fixtures.decision(planId, CoreGenerators.decisionRecords().next().toBuilder().decisionId(DECISION_ID)
                    .decider(DecisionRecord.Decider.builder().kind(DeciderKind.QUORUM).votes(List.of(asker, silent))
                            .build()).build());

            var text = text(decisionOf(DECISION_ID, new ChatSubject.Plan(planId)));

            assertAll(
                    () -> assertTrue(text.contains("Decision record %s [decided] by quorum, choice".formatted(
                            DECISION_ID)), "a quorum names no rule and no role"),
                    () -> assertTrue(text.contains("\n" + "- vote of %s (asker): %s, confidence %d, %s".formatted(
                            ASKING_ROLE, KEEP, confidence, rationale)), "the asker's vote should be given in full"),
                    () -> assertTrue(text.contains("\n- vote of review\n"), "a vote without a choice is its role"),
                    () -> assertFalse(text.contains("Raised by"), "a record without a question names no raiser"));
        }

        @Test
        @DisplayName("a record of a server rule names the rule and leaves out what the record does not hold")
        void serverRuleRecordNamesItsRule() {
            var planId = fixtures.plan(null, 1);
            // The rule is a name in the form of a decision point's rule.
            var rule = "measure.overlap";
            fixtures.decision(planId, CoreGenerators.decisionRecords().next().toBuilder().decisionId(DECISION_ID)
                    .decider(DecisionRecord.Decider.builder().kind(DeciderKind.SERVER_RULE).rule(rule).build())
                    .choice(null).confidence(null).reason(null).rationale(null).build());

            var text = text(decisionOf(DECISION_ID, new ChatSubject.Plan(planId)));

            assertTrue(text.contains("Decision record %s [decided] by server_rule, rule %s".formatted(DECISION_ID,
                    rule) + "\n"), "the record should end after its rule");
        }

        @Test
        @DisplayName("of an epic it names the epic as its subject, with the epic's title and URI")
        void decisionOfAnEpicNamesTheEpic() {
            var header = CoreGenerators.epicHeaders().next();
            var epicId = fixtures.epic(header);
            var decision = decision();
            fixtures.questions(new QuestionLog(fixtures.epicScope(epicId)),
                    List.of(fixtures.asked(FIRST_QUESTION, FIRST_QUESTION).decision(decision).build(),
                            fixtures.asked(SECOND_QUESTION, FIRST_QUESTION).build()));

            var text = text(decisionOf(FIRST_QUESTION, new ChatSubject.Epic(epicId)));

            assertAll(
                    () -> assertTrue(text.contains(decision.title()), "the decision should be given"),
                    () -> assertTrue(text.contains("Part %s [clarification, asked]: {}".formatted(SECOND_QUESTION)),
                            "a further part of the set should be given"),
                    () -> assertTrue(text.contains("Subject: epic %s".formatted(epicId) + "\n"
                            + "Subject title: %s".formatted(header.title())), "the epic should be the subject"),
                    () -> assertTrue(text.contains("pm://epic/%s/state".formatted(epicId)),
                            "the epic's core should be named by URI"));
        }

        @ParameterizedTest(name = "in the log of a pending entry: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("of a setup it is read from the workspace's log, then from the logs of the pending entries")
        void setupDecisionIsReadFromTheWorkspace(boolean ofEntry) {
            var entryId = fixtures.entry(letters(40), SourceManifest.Trust.TRUSTED, 0);
            var decision = decision();
            var log = ofEntry ? QuestionLog.ofEntry(fixtures.workspaceScope(), entryId)
                    : new QuestionLog(fixtures.workspaceScope());
            fixtures.questions(log, List.of(fixtures.asked(FIRST_QUESTION, FIRST_QUESTION).decision(decision).build()));

            var text = text(ChatSubject.Decision.builder().decisionId(FIRST_QUESTION)
                    .raiser(ChatSubject.Raiser.SETUP_WORKFLOW).build());

            assertAll(
                    () -> assertTrue(text.contains("Title: " + decision.title()), "the decision should be found"),
                    () -> assertTrue(text.contains("Subject: the project's workspace"),
                            "the workspace should be the subject"));
        }

        @Test
        @DisplayName("of a start it is read from the log of its pending entry, for a plan's and an epic's start")
        void decisionOfAStartIsReadFromItsEntry() {
            var entryId = fixtures.entry(letters(40), SourceManifest.Trust.TRUSTED, 0);
            var decision = decision();
            fixtures.questions(QuestionLog.ofEntry(fixtures.workspaceScope(), entryId),
                    List.of(fixtures.asked(FIRST_QUESTION, FIRST_QUESTION).decision(decision).build()));

            var ofPlan = text(new ChatSubject.Decision(FIRST_QUESTION, new ChatSubject.StartPlan(entryId.value()),
                    ChatSubject.Raiser.SERVER_RULE, null));
            var ofEpic = text(new ChatSubject.Decision(FIRST_QUESTION, new ChatSubject.StartEpic(entryId.value()),
                    ChatSubject.Raiser.SERVER_RULE, null));

            assertAll(
                    () -> assertTrue(ofPlan.contains("Title: " + decision.title()), "the plan start's is found"),
                    () -> assertTrue(ofEpic.contains("Title: " + decision.title()), "the epic start's is found"),
                    () -> assertTrue(ofPlan.contains("pending entry " + entryId.value()),
                            "the entry should be the subject"));
        }
    }

    @Nested
    @DisplayName("a plan")
    class Plans {

        @Test
        @DisplayName("gives its deliverables with their state and counts its footprint")
        void planGivesDeliverablesAndFootprint() {
            var planId = fixtures.plan(letters(40), 1);
            var titles = List.of(letters(30), letters(30));
            fixtures.outline(planId, titles);
            fixtures.references(planId, 3);

            var text = text(new ChatSubject.Plan(planId));

            assertAll(
                    () -> assertTrue(text.contains(String.join("\n", "Deliverables (2):",
                            "- D1 [active] %s".formatted(titles.getFirst()),
                            "- D2 [active] %s".formatted(titles.getLast()))), "every deliverable should have its line"),
                    () -> assertTrue(text.contains("Footprint: 3 declared files, 0 realized files"),
                            "the footprint should be counted"));
        }

        @Test
        @DisplayName("gives its open decisions: a closed question is left out, a further part is named by its class")
        void planGivesItsOpenDecisions() {
            var planId = fixtures.plan(null, 1);
            var open = decision();
            fixtures.questions(new QuestionLog(fixtures.planScope(planId)), List.of(
                    fixtures.asked(FIRST_QUESTION, FIRST_QUESTION).decision(open).build(),
                    fixtures.asked(SECOND_QUESTION, SECOND_QUESTION).decision(decision()).build(),
                    fixtures.asked(THIRD_QUESTION, FIRST_QUESTION).build(),
                    QuestionRecord.builder().event(QuestionEvent.DELIVERED).questionId(FIRST_QUESTION).revision(1)
                            .at(at).build(),
                    QuestionRecord.builder().event(QuestionEvent.WITHDRAWN).questionId(SECOND_QUESTION).at(at)
                            .build()));

            var text = text(new ChatSubject.Plan(planId));

            assertEquals(String.join("\n", "Open decisions (2):", "- %s %s".formatted(FIRST_QUESTION, open.title()),
                            "- %s [clarification]".formatted(THIRD_QUESTION)), listing(text, "Open decisions"),
                    "only the open questions should be listed");
        }

        @Test
        @DisplayName("without a tasks directory has no task")
        void planWithoutTasksHasNone() {
            var planId = fixtures.plan(null, 0);

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.Plan(planId)));

            assertAll(
                    () -> assertTrue(primed.core().text().contains("Tasks: none"), "the task list should be empty"),
                    () -> assertTrue(primed.context().knows().contains(Knows.tasks(0)),
                            "the summary should count no task"));
        }

        @Test
        @DisplayName("whose tasks directory is a file is not rendered: the store is there and cannot be listed")
        void tasksThatCannotBeListedAreRefused() throws Exception {
            var planId = fixtures.plan(null, 0);
            var tasks = fixtures.planScope(planId).resolve(PlanTaskWriter.TASKS_DIRECTORY);
            Files.writeString(tasks, letters(10));
            var chat = ChatCoreFixtures.chat(new ChatSubject.Plan(planId));

            var refused = assertThrows(UncheckedIOException.class, () -> core.render(chat),
                    "a tasks path that is a file is refused");

            assertTrue(refused.getMessage().contains(tasks.toString()), "the refusal should name the directory");
        }

        @Test
        @DisplayName("that ended and still lies in its live directory gives its outcome")
        void endedPlanInItsLiveDirectoryGivesItsOutcome() {
            var outcome = Generators.enumValues(PlanOutcome.class).next();
            var planId = fixtures.endedLivePlan(outcome);

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.EndedPlan(planId)));

            assertAll(
                    () -> assertTrue(primed.core().text().contains("Ended plan %s".formatted(planId)),
                            "the live record should be read as ended"),
                    () -> assertEquals(List.of(Knows.archived(outcome.wireName())), primed.context().knows(),
                            "the summary should name the outcome"));
        }

        @Test
        @DisplayName("that ended gives its re-planning records by id")
        void endedPlanGivesItsReplanningRecords() {
            var replan = CoreGenerators.replanRecords().next();
            var planId = fixtures.endedPlan(PlanOutcome.MERGED, List.of(replan));

            var text = text(new ChatSubject.EndedPlan(planId));

            assertEquals("Re-planning records (1):\n- " + replan.replanId(), listing(text, "Re-planning records"),
                    "the re-planning record should be listed");
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({
                "DELETED, was deleted: its record is gone",
                "WITHOUT_RECORD, cannot be read from the store",
                "LIVE_AND_ARCHIVED, cannot be read from the store",
                "RUNNING, has not ended: it has no outcome in the store"})
        @DisplayName("whose ended record is not there renders the one line that says why")
        void endedPlanWithoutItsRecordRendersOneLine(Gone gone, String line) {
            var planId = gone(gone);

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.EndedPlan(planId)));

            assertAll(
                    () -> assertTrue(primed.core().text().contains(line), "the line should say why it is missing"),
                    () -> assertEquals(List.of(), primed.context().knows(), "a missing record yields no entry"));
        }

        private String gone(Gone gone) {
            return switch (gone) {
                case DELETED -> fixtures.deletedPlan(PlanOutcome.MERGED);
                case WITHOUT_RECORD -> fixtures.archiveEntryWithoutRecord();
                case LIVE_AND_ARCHIVED -> {
                    var planId = fixtures.endedPlan(PlanOutcome.MERGED);
                    fixtures.task(planId, 1);
                    yield planId;
                }
                case RUNNING -> fixtures.plan(null, 1);
            };
        }
    }

    /** Why the record of an ended plan is not there. */
    enum Gone {
        DELETED, WITHOUT_RECORD, LIVE_AND_ARCHIVED, RUNNING
    }

    @Nested
    @DisplayName("an epic")
    class Epics {

        @Test
        @DisplayName("a register's lines carry what the review proposed or decided, and a long statement is cut")
        void registerLinesCarryTheReview() {
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next());
            var decided = finding(1, EpicRegisterItem.State.OPEN).build();
            var proposed = finding(2, EpicRegisterItem.State.OPEN).build();
            var listed = finding(3, EpicRegisterItem.State.OPEN).build();
            var longStatement = letters(ChatCoreReading.LINE_CHARS + 100);
            var unreviewed = finding(4, EpicRegisterItem.State.OPEN).statement(longStatement).build();
            fixtures.register(epicId, List.of(decided, proposed, listed, unreviewed));
            fixtures.reviewDraft(epicId, review(List.of(
                    new ReviewDraft.Item(decided.itemId(), proposal(ReviewDraft.Proposal.Kind.KEEP),
                            ReviewDraft.Disposition.keep(), EpicRegisterItemCodec.version(decided), null),
                    new ReviewDraft.Item(proposed.itemId(), proposal(ReviewDraft.Proposal.Kind.DROP), null, null, null),
                    new ReviewDraft.Item(listed.itemId(), null, null, null, null))));

            var text = text(new ChatSubject.Register(epicId, EpicRegisterItem.Register.FINDINGS));

            assertAll(
                    () -> assertTrue(text.contains(decided.statement() + " (review: decided keep)"),
                            "a decided item should name its disposition"),
                    () -> assertTrue(text.contains(proposed.statement() + " (review: proposed drop)"),
                            "a proposed item should name its proposal"),
                    () -> assertTrue(text.contains(listed.statement() + "\n"),
                            "an item without a proposal carries no mark"),
                    () -> assertTrue(text.contains(
                                    longStatement.substring(0, ChatCoreReading.LINE_CHARS - 3) + "...\n"),
                            "a long statement should be cut to its line"));
        }

        @Test
        @DisplayName("a register's chat lists and counts the items of the register it names, never the other's")
        void registerListsItsOwnItems() {
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next());
            var trigger = new EpicRegisterItem.Trigger(EpicRegisterItem.TriggerKind.BASE_ADVANCED, null, List.of());
            var finding = finding(1, EpicRegisterItem.State.OPEN).build();
            var watch = item(2, EpicRegisterItem.Register.WATCHES, EpicRegisterItem.State.OPEN).trigger(trigger)
                    .build();
            fixtures.register(epicId, List.of(finding, watch));

            var findings = core.prime(ChatCoreFixtures.chat(
                    new ChatSubject.Register(epicId, EpicRegisterItem.Register.FINDINGS)));
            var watches = core.prime(ChatCoreFixtures.chat(
                    new ChatSubject.Register(epicId, EpicRegisterItem.Register.WATCHES)));

            assertAll(
                    () -> assertTrue(findings.core().text().contains(finding.statement()), "the finding should be listed"),
                    () -> assertFalse(findings.core().text().contains(watch.statement()),
                            "a watch is no item of the findings"),
                    () -> assertTrue(findings.context().knows().contains(Knows.items(1)), "one finding is counted"),
                    () -> assertTrue(watches.core().text().contains(watch.statement()), "the watch should be listed"),
                    () -> assertFalse(watches.core().text().contains(finding.statement()),
                            "a finding is no item of the watches"));
        }

        @Test
        @DisplayName("a kept watch is given in full: its origin, its landing trigger and the review of it")
        void keptWatchIsGivenInFull() {
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next());
            var reference = letters(12);
            var watched = ChatCoreFixtures.planId();
            var item = item(5, EpicRegisterItem.Register.WATCHES, EpicRegisterItem.State.KEPT)
                    .origin(new EpicRegisterItem.Origin(EpicRegisterItem.OriginKind.LANDING, reference))
                    .trigger(new EpicRegisterItem.Trigger(EpicRegisterItem.TriggerKind.LANDING, watched, List.of()))
                    .build();
            fixtures.register(epicId, List.of(item));
            var proposal = proposal(ReviewDraft.Proposal.Kind.KEEP);
            fixtures.reviewDraft(epicId, review(List.of(new ReviewDraft.Item(item.itemId(), proposal,
                    ReviewDraft.Disposition.keep(), EpicRegisterItemCodec.version(item), null))));

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.RegisterItem(epicId, item.itemId())));
            var text = primed.core().text();

            assertAll(
                    () -> assertTrue(text.contains("Register item %s [watches, kept]".formatted(item.itemId()) + "\n"
                                    + "Statement: %s".formatted(item.statement())),
                            "the item should be given with its statement"),
                    () -> assertTrue(text.contains(String.join("\n", "Origin: landing %s".formatted(reference),
                                    "Trigger: landing of plan %s".formatted(watched), "Opened: ")),
                            "the origin and the trigger should be given"),
                    () -> assertTrue(text.contains("%skeep — %s".formatted(REVIEW_PROPOSES, proposal.rationale())
                            + "\nReview decided: keep"), "the review of the item should be given"),
                    () -> assertTrue(primed.context().knows().contains(Knows.items(1)),
                            "the summary should count the item"));
        }

        @Test
        @DisplayName("a dropped watch gives its drop reason, its trigger's paths and an undecided proposal")
        void droppedWatchGivesItsReasonAndPaths() {
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next());
            var reason = letters(30);
            var paths = List.of(letters(8), letters(8));
            var item = item(6, EpicRegisterItem.Register.WATCHES, EpicRegisterItem.State.DROPPED).dropReason(reason)
                    .trigger(new EpicRegisterItem.Trigger(EpicRegisterItem.TriggerKind.BASE_ADVANCED, null, paths))
                    .build();
            fixtures.register(epicId, List.of(item));
            var proposal = proposal(ReviewDraft.Proposal.Kind.DROP);
            fixtures.reviewDraft(epicId,
                    review(List.of(new ReviewDraft.Item(item.itemId(), proposal, null, null, null))));

            var text = text(new ChatSubject.RegisterItem(epicId, item.itemId()));

            assertAll(
                    () -> assertTrue(text.contains("Drop reason: %s".formatted(reason) + "\n"
                                    + "Trigger: base_advanced on %s".formatted(paths) + "\n"),
                            "the reason and the paths should be given"),
                    () -> assertTrue(text.contains("%sdrop — %s".formatted(REVIEW_PROPOSES, proposal.rationale())),
                            "the proposal should be given"),
                    () -> assertFalse(text.contains("Review decided"), "an undecided item names no disposition"));
        }

        @Test
        @DisplayName("a promoted finding names its plan, and a review that proposed nothing adds nothing")
        void promotedFindingNamesItsPlan() {
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next());
            var promotedTo = ChatCoreFixtures.planId();
            var item = finding(7, EpicRegisterItem.State.PROMOTED).promotedTo(promotedTo).build();
            fixtures.register(epicId, List.of(item));
            fixtures.reviewDraft(epicId,
                    review(List.of(new ReviewDraft.Item(item.itemId(), null, null, null, null))));

            var text = text(new ChatSubject.RegisterItem(epicId, item.itemId()));

            assertAll(
                    () -> assertTrue(text.contains(String.join("\n", "Origin: observation",
                                    "Promoted to: %s".formatted(promotedTo), "Opened: ")),
                            "the plan the item went to should be named"),
                    () -> assertFalse(text.contains(REVIEW_PROPOSES), "a review without a proposal adds no line"));
        }

        @Test
        @DisplayName("an item the register does not hold is said to be missing, beside the epic")
        void itemOutsideTheRegisterIsMissing() {
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next());
            var held = finding(8, EpicRegisterItem.State.OPEN).build();
            fixtures.register(epicId, List.of(held));
            var missing = finding(9, EpicRegisterItem.State.OPEN).build().itemId();

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.RegisterItem(epicId, missing)));

            assertAll(
                    () -> assertTrue(primed.core().text().contains("The register item %s is not in the register."
                            .formatted(missing)), "the missing item should be said"),
                    () -> assertTrue(primed.core().text().contains("Epic " + epicId),
                            "the epic should still be rendered"),
                    () -> assertFalse(primed.context().knows().contains(Knows.items(1)),
                            "a missing item is not counted as known"));
        }

        @Test
        @DisplayName("counts its open findings and the watches that are open or kept")
        void epicCountsOpenFindingsAndWatches() {
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next());
            var trigger = new EpicRegisterItem.Trigger(EpicRegisterItem.TriggerKind.BASE_ADVANCED, null, List.of());
            fixtures.register(epicId, List.of(finding(1, EpicRegisterItem.State.OPEN).build(),
                    finding(2, EpicRegisterItem.State.KEPT).build(),
                    item(3, EpicRegisterItem.Register.WATCHES, EpicRegisterItem.State.OPEN).trigger(trigger).build(),
                    item(4, EpicRegisterItem.Register.WATCHES, EpicRegisterItem.State.KEPT).trigger(trigger).build(),
                    item(5, EpicRegisterItem.Register.WATCHES, EpicRegisterItem.State.DROPPED).trigger(trigger)
                            .dropReason(letters(20)).build()));

            var text = text(new ChatSubject.Epic(epicId));

            assertTrue(text.contains("Open findings: 1; watches: 2"), "only open and kept items should count");
        }

        @Test
        @DisplayName("without an intent gives none, and a row that is not held names no hold")
        void epicWithoutIntentAndWithAFreeRow() {
            var generated = CoreGenerators.epicHeaders().next();
            var epicId = fixtures.epic(generated.withDecomposition(null, generated.workstreams(),
                    generated.lifecycle()));
            EpicQueueRow row = CoreGenerators.epicQueueRows().next().withHeld(null, at);
            fixtures.row(epicId, row);

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.Epic(epicId)));

            assertAll(
                    () -> assertTrue(primed.core().text().contains("- %s [%s, %s] %s — %s".formatted(row.planId(),
                            row.status().partition().wireName(), row.status().wireName(), row.ordinal(),
                            row.doneWhen())), "a free row should name no hold"),
                    () -> assertFalse(primed.core().text().contains("Intent"), "no intent should be rendered"),
                    () -> assertEquals(List.of(Knows.rows(1)), primed.context().knows(),
                            "the summary should hold the rows alone"));
        }

        @Test
        @DisplayName("without a decomposition draft says so and counts no draft row")
        void decompositionWithoutADraftSaysSo() {
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next());

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.DecompositionDraft(epicId)));

            assertAll(
                    () -> assertTrue(primed.core().text().contains("The decomposition draft: none in the store."),
                            "the missing draft should be said"),
                    () -> assertTrue(primed.context().knows().contains(Knows.rows(0)),
                            "the summary should count no draft row"));
        }

        @Test
        @DisplayName("a draft row that replaces a plan names the plan it replaces")
        void draftRowNamesThePlanItReplaces() {
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next());
            EpicQueueRow row = CoreGenerators.epicQueueRows().next();
            var replaced = ChatCoreFixtures.planId();
            fixtures.decompositionDraft(epicId, DecompositionDraft.builder()
                    .formatVersion(DecompositionDraft.FORMAT_VERSION).run(DecompositionDraft.Run.FIRST)
                    .rows(List.of(DecompositionDraft.Row.builder().planId(row.planId()).replaces(replaced)
                            .prerequisites(List.of()).declaredSurface(row.declaredSurface())
                            .specSection(row.specSection()).doneWhen(row.doneWhen()).editedByOperator(false).build()))
                    .sections(Map.of()).workstreams(List.of()).dropped(List.of()).operatorDropped(List.of())
                    .updatedAt(at).build());

            var text = text(new ChatSubject.DecompositionDraft(epicId));

            assertEquals("Draft rows (1):\n" + "- %s (replaces %s) — %s".formatted(row.planId(), replaced,
                    row.doneWhen()), listing(text, "Draft rows"), "the row should name the plan it replaces");
        }

        @Test
        @DisplayName("that ended gives its completion review and the decisions of its log")
        void endedEpicGivesItsCompletionReview() {
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next()
                    .withCompletionReview(new EpicHeader.CompletionReview(at, EpicHeader.Verdict.COMPLETE))
                    .terminated(EpicHeader.TerminalReason.CANCELLED, at));
            fixtures.decisions(new DecisionLog(fixtures.epicScope(epicId)),
                    List.of(CoreGenerators.decisionRecords().next().toBuilder().decisionId(DECISION_ID).build()));

            var text = text(new ChatSubject.EndedEpic(epicId));

            assertAll(
                    () -> assertTrue(text.contains("Outcome: cancelled"), "the terminal reason is the outcome"),
                    () -> assertTrue(text.contains("Completion review: complete at " + at),
                            "the completion review should be given"),
                    () -> assertEquals("Decisions (1):\n- " + DECISION_ID, listing(text, "Decisions"),
                            "the decisions of the epic should be listed"));
        }

        @ParameterizedTest(name = "the terminal reason {0}")
        @ValueSource(strings = {"released", "cancelled"})
        @DisplayName("that a release or an integrity abort ended gives the outcome and instant of its machine status")
        void epicEndedWithoutAnArchiveGivesItsOutcome(String terminalReason) throws Exception {
            // the header stays active and has no archived_at: neither end touches the ledger
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next());
            var store = new WorkflowStatusStore(fixtures.epicScope(epicId));
            Files.createDirectories(store.store().getParent());
            Files.write(store.store(), WorkflowStatusCodec.write(WorkflowStatus.builder()
                    .scopeType(JournalScopeType.EPIC).scopeId(epicId).phase("aborted").state("epic.aborted")
                    .terminalReason(terminalReason).callStack(List.of()).policyCounters(Map.of())
                    .waiverRequests(List.of()).retryCounters(RetryCounters.empty()).activeJobs(Map.of())
                    .activeTasks(Map.of()).createdAt(at).phaseEnteredAt(at).updatedAt(at).retained(Map.of())
                    .build()));

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.EndedEpic(epicId)));

            assertAll(
                    () -> assertTrue(primed.core().text().contains("Outcome: " + terminalReason),
                            "the machine status gives the outcome"),
                    () -> assertTrue(primed.core().text().contains("Ended: " + at),
                            "the machine status gives the end instant"),
                    () -> assertEquals(List.of(Knows.archived(terminalReason)), primed.context().knows(),
                            "the summary should name the outcome"));
        }

        @Test
        @DisplayName("that did not end is given with its lifecycle as the outcome")
        void activeEpicReadAsEndedGivesItsLifecycle() {
            var epicId = fixtures.epic(CoreGenerators.epicHeaders().next());

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.EndedEpic(epicId)));

            assertAll(
                    () -> assertTrue(primed.core().text().contains("Outcome: active"),
                            "the lifecycle should stand for the outcome"),
                    () -> assertFalse(primed.core().text().contains("Completion review"),
                            "an epic without a review gives none"),
                    () -> assertEquals(List.of(Knows.archived("active")), primed.context().knows(),
                            "the summary should name the lifecycle"));
        }

        private EpicRegisterItem.EpicRegisterItemBuilder finding(int number, EpicRegisterItem.State state) {
            return item(number, EpicRegisterItem.Register.FINDINGS, state);
        }

        private EpicRegisterItem.EpicRegisterItemBuilder item(int number, EpicRegisterItem.Register register,
                EpicRegisterItem.State state) {
            return EpicRegisterItem.builder().formatVersion(EpicRegisterItem.FORMAT_VERSION).itemId("EI-" + number)
                    .register(register).statement(letters(40)).rules(List.of(letters(8)))
                    .origin(new EpicRegisterItem.Origin(EpicRegisterItem.OriginKind.OBSERVATION, null)).state(state)
                    .openedAt(at).updatedAt(at);
        }

        private ReviewDraft review(List<ReviewDraft.Item> items) {
            return ReviewDraft.builder().formatVersion(ReviewDraft.FORMAT_VERSION)
                    .register(EpicRegisterItem.Register.FINDINGS).items(items).updatedAt(at).build();
        }

        private static ReviewDraft.Proposal proposal(ReviewDraft.Proposal.Kind kind) {
            return new ReviewDraft.Proposal(kind, letters(30));
        }
    }

    @Nested
    @DisplayName("an entry")
    class Entries {

        @Test
        @DisplayName("named by an id that is no entry id renders the one line of a missing entry")
        void idThatIsNoEntryIdIsMissing() {
            var id = ChatCoreFixtures.planId();

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.StartPlan(id)));

            assertAll(
                    () -> assertTrue(primed.core().text().contains("The entry %s is no pending entry of the store."
                            .formatted(id)), "the line should name the id"),
                    () -> assertEquals(List.of(), primed.context().knows(), "no entry yields no known entry"));
        }

        @Test
        @DisplayName("with two descriptions gives both, a paragraph apart, in the manifest's order")
        void twoDescriptionsAreGivenAParagraphApart() {
            var first = letters(60);
            var second = letters(60);
            var entryId = fixtures.entry(List.of(first, second));

            var text = text(new ChatSubject.StartPlan(entryId.value()));

            assertTrue(text.contains(String.join("\n", "Description:", first, "", second, "")),
                    "both descriptions should be given in order");
        }

        @Test
        @DisplayName("whose first description is over-long is read no further: the second is left out")
        void descriptionAfterAnOverLongOneIsNotRead() {
            var first = letters(ChatCore.TEXT_START_CHARS + 1);
            var second = letters(60);
            var entryId = fixtures.entry(List.of(first, second));

            var text = text(new ChatSubject.StartPlan(entryId.value()));

            assertAll(
                    () -> assertTrue(text.contains(first.substring(0, ChatCore.TEXT_START_CHARS)),
                            "the start of the first should be given"),
                    () -> assertFalse(text.contains(second), "the second description should not be read"));
        }

        @Test
        @DisplayName("whose manifest names a description no file holds gives no description, and its source")
        void descriptionWithoutItsFileIsLeftOut() {
            var entryId = fixtures.entryWithoutDescriptionFile();

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.StartEpic(entryId.value())));

            assertAll(
                    () -> assertFalse(primed.core().text().contains("Description"), "no description is rendered"),
                    () -> assertEquals(List.of(Knows.sources(1)), primed.context().knows(),
                            "the summary should count the source alone"));
        }

        @Test
        @DisplayName("without a manifest and a sources directory has no source and no description")
        void entryWithoutSourcesHasNone() {
            var entryId = fixtures.entryWithoutSources();

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.StartPlan(entryId.value())));

            assertAll(
                    () -> assertTrue(primed.core().text().contains("Sources: none"), "the source list is empty"),
                    () -> assertEquals(List.of(Knows.sources(0)), primed.context().knows(),
                            "the summary should count no source"));
        }
    }

    @Nested
    @DisplayName("the budgets")
    class Budgets {

        @Test
        @DisplayName("two lists that are each over the core budget are both their count and their URI")
        void twoListsOverTheBudgetAreBothCollapsed() {
            var planId = fixtures.plan(null, 450);
            var questions = 250;
            fixtures.questions(new QuestionLog(fixtures.planScope(planId)), IntStream.rangeClosed(1, questions)
                    .mapToObj("Q-%03d"::formatted)
                    .map(id -> fixtures.asked(id, id).decision(decision(letters(110))).build()).toList());

            var primed = core.prime(ChatCoreFixtures.chat(new ChatSubject.Plan(planId)));
            var text = primed.core().text();

            assertAll(
                    () -> assertTrue(text.contains("Tasks: 450, read at pm://plan/%s/state".formatted(planId)),
                            "the larger list should be collapsed"),
                    () -> assertTrue(text.contains("Open decisions: %d, read at pm://plan/%s/state".formatted(questions,
                            planId)), "the smaller list should be collapsed too"),
                    () -> assertTrue(primed.core().tokens() <= ChatCore.CORE_BUDGET_TOKENS,
                            "the collapsed core should fit the budget"));
        }

        @Test
        @DisplayName("a core whose lines alone are over the budget is given as it is: no line is ever cut")
        void linesOverTheBudgetAreKept() {
            var planId = fixtures.plan(null, 1);
            // The envelope is a JSON object of the question schema, here longer than the whole core budget.
            var envelope = "{\"note\":\"%s\"}".formatted(letters(ChatCore.CORE_BUDGET_TOKENS * 5));
            fixtures.questions(new QuestionLog(fixtures.planScope(planId)), List.of(
                    fixtures.asked(FIRST_QUESTION, FIRST_QUESTION).decision(decision()).envelope(envelope).build()));

            var rendered = core.render(ChatCoreFixtures.chat(decisionOf(FIRST_QUESTION, new ChatSubject.Plan(planId))));

            assertAll(
                    () -> assertTrue(rendered.text().contains(envelope), "the long line should be given whole"),
                    () -> assertTrue(rendered.tokens() > ChatCore.CORE_BUDGET_TOKENS,
                            "a core of lines alone may pass its budget"));
        }

        @Test
        @DisplayName("a long text is never cut between the halves of a surrogate pair")
        void longTextKeepsSurrogatePairsWhole() {
            // U+1F600 sits where the cut of 1500 characters falls: its high half would be the last kept character
            var start = letters(ChatCore.TEXT_START_CHARS - 1);
            var planId = fixtures.plan(start + "\uD83D\uDE00" + letters(100), 1);

            var text = text(new ChatSubject.Plan(planId));

            assertAll(
                    () -> assertTrue(text.contains(start + "\n" + "(the whole text is read at pm://plan/%s/request)"
                            .formatted(planId)), "the cut should fall before the surrogate pair"),
                    () -> assertFalse(text.contains("\uD83D"), "no half of the pair should be rendered"));
        }

        @Test
        @DisplayName("a task title over the line length is cut to it")
        void longTaskTitleIsCutToItsLine() {
            var planId = fixtures.plan(null, 0);
            var title = letters(ChatCoreReading.LINE_CHARS + 50);
            fixtures.task(planId, 1, title);

            var text = text(new ChatSubject.Plan(planId));

            assertEquals("Tasks (1):\n" + "- TASK-001 [pending] %s...".formatted(
                    title.substring(0, ChatCoreReading.LINE_CHARS - 3)), listing(text, "Tasks"),
                    "the title should be cut to its line");
        }
    }

    @Nested
    @DisplayName("the transcript window")
    class TranscriptWindow {

        @Test
        @DisplayName("a reply is the role's turn, marked untrusted when it is, and a streaming reply is left out")
        void replyIsTheRolesTurn() {
            var chat = ChatCoreFixtures.chat(new ChatSubject.Plan(fixtures.plan(null, 1)));
            var message = fixtures.messages(chat, List.of(letters(30))).getFirst();
            var reply = fixtures.reply(chat, letters(30), true);
            var streaming = fixtures.streamingReply(chat);

            var text = core.render(chat).text();

            assertAll(
                    () -> assertTrue(text.contains("[%s] operator (recorded): %s".formatted(message.turnId().value(),
                            message.text())), "the message should be the operator's turn"),
                    () -> assertTrue(text.endsWith("[%s] role (answered, untrusted): %s".formatted(
                            reply.turnId().value(), reply.text())), "the reply should end the window"),
                    () -> assertFalse(text.contains("[%s]".formatted(streaming.turnId().value())),
                            "a streaming reply should be left out"));
        }

        @Test
        @DisplayName("a newest turn that alone is over the window is left out, and the turns' URI names no turn")
        void turnOverTheWindowIsLeftOut() {
            var chat = ChatCoreFixtures.chat(new ChatSubject.Plan(fixtures.plan(null, 1)));
            var reply = fixtures.reply(chat, letters(ChatCore.TRANSCRIPT_WINDOW_TOKENS * 4 + 4), false);

            var text = core.render(chat).text();

            assertAll(
                    () -> assertTrue(text.endsWith("read them at pm://chat/%s/turns.".formatted(chat.chatId().value())),
                            "the window should name the turns' URI"),
                    () -> assertFalse(text.contains(reply.text()), "the over-long turn should be left out"));
        }
    }

    private String text(ChatSubject subject) {
        return core.render(ChatCoreFixtures.chat(subject)).text();
    }

    /** The lines of one list of the core: from its label to the next part, which starts with a capital letter. */
    private static String listing(String text, String label) {
        var start = text.indexOf("\n" + label) + 1;
        var end = start;
        do {
            end = text.indexOf('\n', end + 1);
        } while (end >= 0 && end + 1 < text.length() && text.charAt(end + 1) == '-');
        return end < 0 ? text.substring(start) : text.substring(start, end);
    }

    private QuestionRecord answered(String questionId, QuestionRecord.Answer answer) {
        return QuestionRecord.builder().event(QuestionEvent.ANSWERED).questionId(questionId).revision(1)
                .decisionId(DECISION_ID).answer(answer).channel(QuestionChannel.CLI).at(at).build();
    }

    private static ChatSubject decisionOf(String id, ChatSubject subject) {
        return ChatSubject.Decision.builder().decisionId(id).subject(subject).raiser(ChatSubject.Raiser.SERVER_RULE)
                .build();
    }

    private static QuestionRecord.Decision decision() {
        return decision(letters(30));
    }

    private static QuestionRecord.Decision decision(String title) {
        return QuestionRecord.Decision.builder().title(title).header(letters(60)).description(letters(200))
                .evidence(List.of(new QuestionRecord.Evidence(QuestionRecord.EvidenceKind.FILE, letters(20), null)))
                .reversibility(Generators.enumValues(QuestionRecord.Reversibility.class).next()).build();
    }

    private static String letters(int length) {
        return Generators.letterStrings(length, length).next();
    }
}
