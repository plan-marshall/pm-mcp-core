/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionBlocks;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.DecisionVote;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.Decision;
import de.planmarshall.core.store.QuestionRecord.Origin;
import de.planmarshall.core.store.QuestionRecord.QuestionClass;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The decision fixture of the answer endpoint and open-decision tests: the parts' envelopes, the asked and delivered
 * lines, and the append through the store. The envelopes are the contract of the {@code question-envelope-v1} schema and
 * the ids the contract of the question and decision ids.
 */
@UtilityClass
final class DecisionStore {

    static final String PROJECT = "project-a";
    static final Instant AT = Instant.parse("2026-10-19T09:00:00Z");
    static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    static final String LANE_PART = "{\"part_key\":\"lane\",\"question_text\":\"Which planning lane does this "
            + "work take?\",\"decision_kind\":\"approach\",\"answer_type\":\"one\",\"options\":[{\"branch_key\":"
            + "\"light\",\"label\":\"Light\",\"description\":\"The light lane\",\"consequences\":\"A short outline\"},"
            + "{\"branch_key\":\"deep\",\"label\":\"Deep\",\"description\":\"The deep lane\",\"consequences\":\"A "
            + "narrowed domain set\"}],\"recommendation\":{\"branch_key\":\"light\",\"confidence\":80,\"rationale\":"
            + "\"few files are touched\"},\"own_words\":false,\"note\":false,\"delegation\":false}";

    static final String DEPTH_PART = "{\"part_key\":\"depth\",\"question_text\":\"How deep does the plan narrow "
            + "its domains?\",\"decision_kind\":\"scope\",\"answer_type\":\"one\",\"options\":[{\"branch_key\":"
            + "\"wide\",\"label\":\"Wide\",\"description\":\"The wide set\",\"consequences\":\"Every domain\"},"
            + "{\"branch_key\":\"narrow\",\"label\":\"Narrow\",\"description\":\"The narrow set\",\"consequences\":"
            + "\"The touched domains\"}],\"recommendation\":{\"branch_key\":\"narrow\",\"confidence\":60,"
            + "\"rationale\":\"only two domains are touched\"},\"own_words\":false,\"note\":false,\"delegation\":"
            + "false}";

    static final String DEPENDENT_PART = "{\"part_key\":\"depth\",\"question_text\":\"How deep does the plan "
            + "narrow its domains?\",\"decision_kind\":\"scope\",\"answer_type\":\"one\",\"options\":[{\"branch_key\":"
            + "\"wide\",\"label\":\"Wide\",\"description\":\"The wide set\",\"consequences\":\"Every domain\"},"
            + "{\"branch_key\":\"narrow\",\"label\":\"Narrow\",\"description\":\"The narrow set\",\"consequences\":"
            + "\"The touched domains\"}],\"depends_on\":{\"part_key\":\"lane\",\"options\":[\"deep\"]},"
            + "\"recommendation\":{\"branch_key\":\"narrow\",\"confidence\":60,\"rationale\":\"only two domains are "
            + "touched\"},\"own_words\":false,\"note\":false,\"delegation\":false}";

    static final String SEVERAL_PART = "{\"part_key\":\"areas\",\"question_text\":\"Which areas does this "
            + "change touch?\",\"decision_kind\":\"scope\",\"answer_type\":\"several\",\"options\":[{\"branch_key\":"
            + "\"core\",\"label\":\"Core\",\"description\":\"The engine\",\"consequences\":\"Rebuild the "
            + "engine\"},{\"branch_key\":\"runtime\",\"label\":\"Runtime\",\"description\":\"The daemon\","
            + "\"consequences\":\"Restart the daemon\"}],\"recommendation\":{\"branch_key\":\"core\","
            + "\"confidence\":70,\"rationale\":\"the engine changes\"},\"own_words\":false,"
            + "\"note\":false,\"delegation\":false}";

    static final String CAP_PART = "{\"part_key\":\"cap\",\"question_text\":\"Which retry cap does the plan "
            + "carry?\",\"decision_kind\":\"assurance\",\"answer_type\":\"value\",\"value_schema\":{\"type\":"
            + "\"integer\",\"minimum\":1,\"maximum\":5},\"options\":[],\"recommendation\":null,\"own_words\":false,"
            + "\"note\":true,\"delegation\":false}";

    static final String OWN_WORDS_PART = "{\"part_key\":\"words\",\"question_text\":\"Why is this the right "
            + "lane?\",\"decision_kind\":\"interpretation\",\"answer_type\":\"one\",\"options\":[{\"branch_key\":"
            + "\"light\",\"label\":\"Light\",\"description\":\"The light lane\",\"consequences\":\"A short outline\"},"
            + "{\"branch_key\":\"deep\",\"label\":\"Deep\",\"description\":\"The deep lane\",\"consequences\":\"A "
            + "narrowed domain set\"}],"
            + "\"recommendation\":{\"branch_key\":\"light\",\"confidence\":70,\"rationale\":\"the work is bounded\"},"
            + "\"own_words\":true,\"note\":false,\"delegation\":false}";

    static final String DELEGATE_PART = "{\"part_key\":\"lane\",\"question_text\":\"Which planning lane does this "
            + "work take?\",\"decision_kind\":\"approach\",\"answer_type\":\"one\",\"options\":[{\"branch_key\":"
            + "\"light\",\"label\":\"Light\",\"description\":\"The light lane\",\"consequences\":\"A short outline\"},"
            + "{\"branch_key\":\"deep\",\"label\":\"Deep\",\"description\":\"The deep lane\",\"consequences\":\"A "
            + "narrowed domain set\"}],\"recommendation\":{\"branch_key\":\"light\",\"confidence\":80,\"rationale\":"
            + "\"few files are touched\"},\"own_words\":true,\"note\":true,\"delegation\":true}";

    static void create(JournalScope scope) {
        try {
            Files.createDirectories(scope.pathBase());
            Files.createDirectories(scope.journalFile().getParent());
            if (scope.type() != JournalScopeType.LESSONS && scope.type() != JournalScopeType.MACHINE) {
                writeStatus(scope);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void writeStatus(JournalScope scope) throws IOException {
        var status = WorkflowStatus.builder().scopeType(scope.type()).scopeId(scope.scopeId())
                .phase(switch (scope.type()) {
                    case PLAN -> "phase-5-execute";
                    case EPIC -> "epic";
                    case WORKSPACE -> "workspace";
                    default -> "machine";
                })
                .state(switch (scope.type()) {
                    case PLAN -> "execute.run";
                    case EPIC -> "epic.next-work";
                    case WORKSPACE -> "workspace.resting";
                    default -> "machine.run";
                })
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of())
                .createdAt(AT).phaseEnteredAt(AT).updatedAt(AT).retained(Map.of()).build();
        var store = new WorkflowStatusStore(scope);
        Files.createDirectories(store.store().getParent());
        Files.write(store.store(), WorkflowStatusCodec.write(status));
    }

    static void createEntry(Path base, String entryId) {
        try {
            var workspace = JournalScope.workspace(base, PROJECT);
            Files.createDirectories(workspace.pathBase());
            Files.createDirectories(workspace.journalFile().getParent());
            Files.createDirectories(workspace.pathBase().resolve("pending").resolve(entryId));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static QuestionRecord asked(String questionId, String questionSet, String envelope) {
        return asked(questionId, questionSet, envelope, true);
    }

    /**
     * @param serverRaised whether a server primitive raised the question (no asking role) rather than a task
     */
    static QuestionRecord asked(String questionId, String questionSet, String envelope, boolean serverRaised) {
        return asked(questionId, questionSet, envelope, QuestionClass.CLARIFICATION, null, null, serverRaised);
    }

    static QuestionRecord asked(String questionId, String questionSet, String envelope, QuestionClass questionClass,
            @Nullable String phase, @Nullable String revisits, boolean serverRaised) {
        var builder = QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(questionClass).origin(serverRaised ? Origin.SERVER : Origin.MODEL)
                .sourceEntity("decision-store-test")
                .askingRole(serverRaised ? null : "implement").phase(phase)
                .questionSet(questionSet).revision(1).envelope(envelope)
                .at(AT);
        if (questionId.equals(questionSet)) {
            builder.decision(new Decision("Which lane", "The lane of the plan", "The work is bounded", List.of(),
                    Reversibility.COSTLY, revisits));
        }
        return builder.build();
    }

    static QuestionRecord revised(String questionId, int revision, String envelope) {
        return QuestionRecord.builder().event(QuestionEvent.REVISED).questionId(questionId).revision(revision)
                .envelope(envelope).at(AT).build();
    }

    static QuestionRecord adjudicated(String questionId, int revision, String decisionId) {
        return QuestionRecord.builder().event(QuestionEvent.ADJUDICATED).questionId(questionId).revision(revision)
                .decisionId(decisionId).at(AT).build();
    }

    static QuestionRecord delivered(String questionId, int revision) {
        return delivered(questionId, revision, AT);
    }

    static QuestionRecord delivered(String questionId, int revision, Instant at) {
        return QuestionRecord.builder().event(QuestionEvent.DELIVERED).questionId(questionId).revision(revision)
                .at(at).build();
    }

    static void append(FileLockManager locks, JournalScope scope, QuestionRecord... records) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, event -> {
                // these fixtures record nothing
            }, CLOCK);
            var refusal = new QuestionLog(scope).append(write, List.of(records));
            if (refusal.isPresent()) {
                throw new IllegalStateException("the fixture append should be accepted: " + refusal.get());
            }
            write.commit();
        }
    }

    /**
     * Appends one {@code question.adjudicate} decision-log record of a question, allocating its identifier in the
     * transaction.
     *
     * @param locks      the lock manager of the test
     * @param scope      the scope whose decision log is appended
     * @param questionId the question the record subject names
     * @param votes      the votes of the quorum decision
     * @param reason     the reason of the record
     * @return the record appended
     */
    static DecisionRecord appendAdjudication(FileLockManager locks, JournalScope scope, String questionId,
            List<DecisionVote> votes, String reason) {
        return appendAdjudicationWith(locks, scope, questionId,
                Decider.builder().kind(DeciderKind.QUORUM).votes(votes).build(), reason);
    }

    /**
     * Appends one check-escalation {@code question.adjudicate} decision-log record without votes.
     *
     * @param locks      the lock manager of the test
     * @param scope      the scope whose decision log is appended
     * @param questionId the question the record subject names
     * @param reason     the check's escalation reason
     * @return the record appended
     */
    static DecisionRecord appendCheckAdjudication(FileLockManager locks, JournalScope scope, String questionId,
            String reason) {
        return appendAdjudicationWith(locks, scope, questionId,
                Decider.builder().kind(DeciderKind.SERVER_RULE).rule("adjudicate.check").build(), reason);
    }

    private static DecisionRecord appendAdjudicationWith(FileLockManager locks, JournalScope scope,
            String questionId, Decider decider, String reason) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, event -> {
            }, CLOCK);
            var log = new DecisionLog(scope);
            var decisionId = log.allocateDecisionId(write);
            var decisionRecord = DecisionRecord.builder().event(DecisionRecord.Event.DECIDED).decisionId(decisionId)
                    .decisionPoint("question.adjudicate").stateId("adjudicate.escalated")
                    .subject(new Subject(SubjectKind.QUESTION, questionId))
                    .decisionKind(DecisionRecord.DecisionKind.APPROACH)
                    .decider(decider)
                    .evidence(new Evidence(null, List.of())).options(null).confidence(null)
                    .measurements(List.of()).choice(null).reason(reason).rationale(null).headSha(null).follows(null)
                    .at(AT).build();
            var refusal = log.append(write, decisionRecord);
            if (refusal.isPresent()) {
                throw new IllegalStateException("the adjudication fixture should be accepted: " + refusal.get());
            }
            write.commit();
            return decisionRecord;
        }
    }

    static void appendToEntry(FileLockManager locks, JournalScope workspace, String entryId, QuestionRecord... records) {
        var log = QuestionLog.ofEntry(workspace, EntryId.parse(entryId).orElseThrow());
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(lock, workspace, event -> {
                // these fixtures record nothing
            }, CLOCK);
            var refusal = log.append(write, List.of(records));
            if (refusal.isPresent()) {
                throw new IllegalStateException("the fixture append should be accepted: " + refusal.get());
            }
            write.commit();
        }
    }

    static long size(QuestionLog log) {
        try {
            return Files.exists(log.store()) ? Files.size(log.store()) : 0L;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * An activity of a quiet project: no scope has other runnable work, no asking task waits, and no class declares what
     * it blocks.
     *
     * @return the mock activity
     */
    static ScopeActivity quiet() {
        return activity(false, false, null);
    }

    /**
     * @param otherRunnableWork whether the scope has runnable work beside the decision
     * @param askingTaskWaits   whether the asking task waits for the answer
     * @param declared          the value a server-raised class declares; {@code null} for a worker's question
     * @return a mock activity that answers those facts for every decision
     */
    static ScopeActivity activity(boolean otherRunnableWork, boolean askingTaskWaits,
            @Nullable DecisionBlocks declared) {
        ScopeActivity activity = createMock(ScopeActivity.class);
        expect(activity.of(anyObject(JournalScopeType.class), anyObject(), anyObject(QuestionRecord.class)))
                .andReturn(new ScopeActivity.ScopeWork(otherRunnableWork, askingTaskWaits, declared)).anyTimes();
        replay(activity);
        return activity;
    }
}
