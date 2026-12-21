/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.workflow.hypermedia.AnswerFact;
import de.planmarshall.workflow.hypermedia.Answers;
import de.planmarshall.workflow.question.QuestionBound;

/**
 * <em>None fits</em> and <em>later</em> (Model Work § The Decision Structure, <em>None fits</em>; State Catalogue §
 * {@code decision.answer}). <em>None fits</em> with a note is offered only where the decision names a role that can ask
 * anew or a quorum is declared that can vote again: it closes a worker's question with the answer {@code none_fits},
 * which the continuing task carries in {@code facts.answers} with its {@code ask} link offered again within the
 * question bound, and for a quorum's decision it prepares the new revision the quorum votes on. <em>Later</em> answers
 * nothing: the decision stays open and announced and its subject keeps waiting.
 *
 * @since 0.1
 */
@UtilityClass
public class NoneFitsAndLater {

    /** The state a <em>none fits</em> answer enters. */
    public static final String RECORD_STATE = "decision.record";

    /** The state a <em>later</em> answer returns to. */
    public static final String ANNOUNCE_STATE = "decision.announce";

    /** The answer of <em>none fits</em>. */
    public static final String NONE_FITS = "none_fits";

    private static final String STATE_ID = "stateId";

    /**
     * Whether <em>none fits</em> is offered.
     *
     * @param roleCanAskAnew   whether the decision names a role that asked and can ask anew
     * @param quorumDeclared   whether a quorum is declared for the decision
     * @param quorumVotedAgain whether the quorum already voted again on a new revision, at most once per decision
     * @return whether <em>none fits</em> is offered
     */
    public static boolean noneFitsOffered(boolean roleCanAskAnew, boolean quorumDeclared, boolean quorumVotedAgain) {
        return roleCanAskAnew || (quorumDeclared && !quorumVotedAgain);
    }

    /**
     * A worker's question closed with {@code none_fits}: the continuing task carries the answer in
     * {@code facts.answers}, and its {@code ask} link is offered again when the question bound leaves room.
     *
     * @param stateId         the state the answer enters
     * @param fact            the answer fact the continuing task carries
     * @param askOfferedAgain whether the {@code ask} link is offered again within the question bound
     * @since 0.1
     */
    public record WorkerContinues(String stateId, AnswerFact fact, boolean askOfferedAgain) {

        /**
         * @throws NullPointerException if the state id or the fact is {@code null}
         */
        public WorkerContinues {
            Objects.requireNonNull(stateId, STATE_ID);
            Objects.requireNonNull(fact, "fact");
        }

        /** @return the answers the continuing task carries in {@code facts.answers} */
        public Answers answers() {
            return Answers.empty().plus(fact);
        }
    }

    /**
     * What a whole-decision answer left to the logs: <em>later</em> leaves none, and a quorum's <em>none fits</em>
     * prepares the new revision's lines. The production path that consumes the result writes its lines to the question
     * log and leaves the decision log unchanged; <em>later</em> appends nothing to either.
     *
     * @since 0.1
     */
    public sealed interface RevisionOutcome permits Later, QuorumRevision {

        /** @return the state the answer enters */
        String stateId();

        /** @return the question-log lines the outcome writes; empty when it changes no record */
        List<QuestionRecord> lines();
    }

    /**
     * A quorum's decision answered <em>none fits</em>: the new revision the quorum votes on, as the lines the question
     * log appends.
     *
     * @param stateId  the state the answer enters
     * @param revision the new revision, the current revision plus one
     * @param lines    the revised lines of the open parts, the decision on the first part's line only
     * @since 0.1
     */
    public record QuorumRevision(String stateId, int revision, List<QuestionRecord> lines)
            implements RevisionOutcome {

        /**
         * @throws NullPointerException     if the state id or the lines are {@code null}
         * @throws IllegalArgumentException if the revision counts below 2 or the lines are empty
         */
        public QuorumRevision {
            Objects.requireNonNull(stateId, STATE_ID);
            lines = List.copyOf(lines);
            if (revision < 2) {
                throw new IllegalArgumentException("A new revision counts from 2: " + revision);
            }
            if (lines.isEmpty()) {
                throw new IllegalArgumentException("A quorum revision revises at least one open part");
            }
        }
    }

    /**
     * <em>Later</em> answers nothing: the decision stays open and announced, the client leaves it, and its subject
     * keeps waiting.
     *
     * @param stateId      the state the decision stays in
     * @param decisionOpen whether the decision stays open
     * @param lines        the lines written, empty because <em>later</em> changes no record
     * @since 0.1
     */
    public record Later(String stateId, boolean decisionOpen, List<QuestionRecord> lines)
            implements RevisionOutcome {

        /**
         * @throws NullPointerException if the state id or the lines are {@code null}
         */
        public Later {
            Objects.requireNonNull(stateId, STATE_ID);
            lines = List.copyOf(lines);
        }
    }

    /**
     * Answers a worker's question <em>none fits</em>, offered only where the decision names a role that can ask anew.
     *
     * @param questionId      the question id of the part
     * @param planTaskId      the plan task of a question of class {@code task}; {@code null} otherwise
     * @param questionText    the question asked
     * @param note            the operator's note; {@code null} where none was given
     * @param roleCanAskAnew  whether the decision names a role that can ask anew
     * @param askOfferedAgain whether the question bound offers the {@code ask} link again
     * @return the answer result
     * @throws IllegalArgumentException if no role can ask anew
     */
    public static WorkerContinues workerContinues(String questionId, @Nullable String planTaskId, String questionText,
            @Nullable String note, boolean roleCanAskAnew, boolean askOfferedAgain) {
        if (!roleCanAskAnew) {
            throw new IllegalArgumentException("none fits is not offered where no role can ask anew");
        }
        var fact = AnswerFact.builder()
                .questionId(questionId)
                .planTaskId(planTaskId)
                .questionText(questionText)
                .branchKey(NONE_FITS)
                .label("None fits")
                .text(note)
                .kind(AnswerFact.Kind.NONE_FITS)
                .build();
        return new WorkerContinues(RECORD_STATE, fact, askOfferedAgain);
    }

    /**
     * Whether the question bound offers the {@code ask} link again on both axes of an answer.
     *
     * @param bound      the question bound of the scope
     * @param stateEntry the state entry the task works under
     * @param planTask   the plan task it serves; {@code null} for a task outside an envelope
     * @return whether the {@code ask} link is still offered
     */
    public static boolean askOfferedAgain(QuestionBound bound, QuestionBound.Key stateEntry,
            QuestionBound.@Nullable Key planTask) {
        Objects.requireNonNull(bound, "bound");
        Objects.requireNonNull(stateEntry, "stateEntry");
        return planTask == null ? bound.mayOffer(stateEntry) : bound.mayOffer(stateEntry, planTask);
    }

    /**
     * Answers a quorum's decision <em>none fits</em>: prepares the new revision the quorum votes on from the open parts
     * of the current revision.
     *
     * @param openParts        the current lines of the decision's open parts, the first question first, each carrying
     *                         its envelope
     * @param currentRevision  the revision in force
     * @param decision         the decision the first part's line carries
     * @param quorumDeclared   whether a quorum is declared for the decision
     * @param quorumVotedAgain whether the quorum already voted again on a new revision
     * @param at               when the revision is written
     * @return the new revision with its lines
     * @throws IllegalArgumentException if there is no part, a part carries no envelope, the revision counts below 1,
     *                                  or none fits is not offered to the decision because no quorum is declared or it
     *                                  already voted again
     */
    public static QuorumRevision quorumRevision(List<QuestionRecord> openParts, int currentRevision,
            QuestionRecord.Decision decision, boolean quorumDeclared, boolean quorumVotedAgain, Instant at) {
        Objects.requireNonNull(openParts, "openParts");
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(at, "at");
        if (!quorumDeclared) {
            throw new IllegalArgumentException("none fits is not offered without a declared quorum");
        }
        if (quorumVotedAgain) {
            throw new IllegalArgumentException("a quorum votes again at most once per decision");
        }
        if (openParts.isEmpty()) {
            throw new IllegalArgumentException("A quorum revision revises at least one open part");
        }
        if (currentRevision < 1) {
            throw new IllegalArgumentException("A revision counts from 1: " + currentRevision);
        }
        var next = currentRevision + 1;
        var lines = new ArrayList<QuestionRecord>(openParts.size());
        for (var index = 0; index < openParts.size(); index++) {
            var part = openParts.get(index);
            if (part.envelope() == null) {
                throw new IllegalArgumentException("The part %s carries no envelope to revise".formatted(
                        part.questionId()));
            }
            var builder = QuestionRecord.builder().event(QuestionEvent.REVISED)
                    .questionId(part.questionId()).revision(next).envelope(part.envelope()).at(at);
            if (index == 0) {
                builder.decision(decision);
            }
            lines.add(builder.build());
        }
        return new QuorumRevision(RECORD_STATE, next, lines);
    }

    /**
     * @return the <em>later</em> result: the decision stays open and announced, and no record changes
     */
    public static Later later() {
        return new Later(ANNOUNCE_STATE, true, List.of());
    }

    /**
     * The production path that consumes a whole-decision outcome against the scope's logs: a quorum's <em>none
     * fits</em> appends its revised lines to the question log, and <em>later</em>, which carries no line, appends
     * nothing to either the question log or the decision log. The caller's transaction is committed by the caller.
     *
     * @param transaction the open transaction of the scope
     * @param questionLog the question log of the scope
     * @param decisionLog the decision log of the scope, left unchanged by both outcomes
     * @param outcome     the outcome to consume
     * @param at          when the outcome is consumed
     * @return the number of question-log lines appended; 0 for <em>later</em>
     * @throws NullPointerException  if a component is {@code null}
     * @throws IllegalStateException if the question log refuses the lines
     */
    public static int recordOutcome(ScopeTransaction transaction, QuestionLog questionLog, DecisionLog decisionLog,
            RevisionOutcome outcome, Instant at) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(questionLog, "questionLog");
        Objects.requireNonNull(decisionLog, "decisionLog");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(at, "at");
        var lines = outcome.lines();
        if (lines.isEmpty()) {
            return 0;
        }
        var refusal = questionLog.revise(transaction, lines);
        if (refusal.isPresent()) {
            throw new IllegalStateException("The question log refuses the revision: " + refusal.get().code());
        }
        return lines.size();
    }
}
