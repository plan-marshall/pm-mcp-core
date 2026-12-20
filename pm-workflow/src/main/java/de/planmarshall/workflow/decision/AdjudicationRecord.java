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

import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import de.planmarshall.core.role.qualification.DecisionCalibrationRecord;
import de.planmarshall.core.role.qualification.DeclarationDigest;
import de.planmarshall.core.store.Amendment;
import de.planmarshall.core.store.AmendmentAppender;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Measurement;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.Answer;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.decision.AdjudicationUnit.AppliedDeclaration;
import de.planmarshall.workflow.decision.AdjudicationUnit.DeclarationSource;
import de.planmarshall.workflow.decision.QuorumRule.Ballot;
import de.planmarshall.workflow.decision.QuorumRule.Choice;
import de.planmarshall.workflow.decision.QuorumRule.QuestionResult;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The record, delivery and audit of a question set's adjudication (Model Work § Record, Delivery &amp; Audit; §
 * Question Decisions &amp; Quorum): one decision-log record per question of the set and one {@code adjudicated} line on
 * each question record, written in one transaction through {@code PLAN-CL-32}'s log and question log, and the line a
 * decided set closes with.
 * <p>
 * Every decision-log record carries the outcome ({@code decided}: the agreed option as {@code choice} and the reason
 * {@code agreement}; {@code escalated}: {@code choice: null} and the reason), the declaration applied with its source
 * (the unit and its digest, or {@code compiled}), the declaration digest of {@code PLAN-CL-36} for a quorum
 * declaration, the declared score and the agreeing votes against the listed roles as measurements, and every vote
 * (role with harness and model, the chosen branch key, the confidence, the rationale and, for a vote task, its queue
 * task id and outcome). Every question of a set carries the set's outcome and reason; its votes are its own.
 * <p>
 * A decided question is closed {@code answered} with {@code channel: quorum}; where it changes the plan's intent, an
 * amendment of source {@code quorum} is appended in the same transaction through {@link AmendmentAppender}. In the
 * same transaction a quorum-decided question whose decision `revisits` a decision-log record and whose agreed option
 * differs from the revisited {@code choice} gets a {@code corrected} line of cause {@code answered_differently}, and a
 * later {@code question.adjudicate} on the same question that takes another choice than the earlier one gets a
 * {@code corrected} line of cause {@code reverted} naming the earlier decision.
 *
 * @since 0.1
 */
@UtilityClass
public class AdjudicationRecord {

    /** The decision point of every decision record of an adjudication. */
    public static final String DECISION_POINT = "question.adjudicate";

    /** The decider rule of a check that escalates without a vote. */
    public static final String CHECK_RULE = AdjudicationUnit.CHECK_STATE;

    private static final int MAX_CHOICE = 64;
    private static final Pattern DECISION_ID = Pattern.compile("D-\\d{4,7}");

    /**
     * The request to record one adjudication of a question set.
     *
     * @param questionSet  the first question of the set
     * @param revision     the revision the set was adjudicated at, from 1
     * @param declarations the questions of the set with their applied declarations, in the order of the set
     * @param outcome      the outcome of the decision rule or the check's escalation
     * @param factsDigest  the SHA-256 of the facts snapshot, 64 hex digits; {@code null} when none was taken
     * @param evidenceUris the evidence URIs of the decision, each starting with {@code pm://}
     * @since 0.1
     */
    @Builder
    public record Request(String questionSet, int revision, List<AppliedDeclaration> declarations,
    QuorumRule.Outcome outcome, @Nullable String factsDigest, List<String> evidenceUris) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the question set, revision or declarations are malformed
         */
        public Request {
            Objects.requireNonNull(questionSet, "questionSet");
            if (!Pattern.matches("Q-\\d{3,6}", questionSet)) {
                throw new IllegalArgumentException("Not a question set: " + questionSet);
            }
            if (revision < 1) {
                throw new IllegalArgumentException("A revision counts from 1: " + revision);
            }
            declarations = List.copyOf(Objects.requireNonNull(declarations, "declarations"));
            if (declarations.isEmpty()) {
                throw new IllegalArgumentException("An adjudication records at least one question");
            }
            Objects.requireNonNull(outcome, "outcome");
            evidenceUris = List.copyOf(Objects.requireNonNull(evidenceUris, "evidenceUris"));
        }
    }

    /**
     * The result of recording an adjudication.
     *
     * @since 0.1
     */
    public sealed interface Result permits Recorded, Refused {

        /** @return whether the record was staged in the transaction */
        boolean recorded();
    }

    /**
     * The record was staged in the caller's transaction; the caller commits.
     *
     * @param decisionRecords the decision-log records staged, in their order
     * @param questionLines   the question-log lines staged: the adjudicated lines and, for a decided set, the answered
     *                        lines
     * @since 0.1
     */
    public record Recorded(List<DecisionRecord> decisionRecords, List<QuestionRecord> questionLines)
            implements Result {

        /** @throws NullPointerException if a list is {@code null} */
        public Recorded {
            decisionRecords = List.copyOf(Objects.requireNonNull(decisionRecords, "decisionRecords"));
            questionLines = List.copyOf(Objects.requireNonNull(questionLines, "questionLines"));
        }

        @Override
        public boolean recorded() {
            return true;
        }
    }

    /**
     * The record was refused before any line was staged.
     *
     * @param detail what was wrong
     * @since 0.1
     */
    public record Refused(String detail) implements Result {

        /** @throws NullPointerException if the detail is {@code null} */
        public Refused {
            Objects.requireNonNull(detail, "detail");
        }

        @Override
        public boolean recorded() {
            return false;
        }
    }

    /**
     * Writes the adjudication of a question set in the caller's transaction: the decision-log records, the corrected
     * lines, the intent amendments of source {@code quorum} and the adjudicated and answered question lines.
     *
     * @param transaction the transaction of the decision's scope, opened under the scope lock
     * @param scope       the decision's scope
     * @param request     what to record
     * @param clock       the clock of the records' time
     * @return the staged lines, or the refusal
     * @throws NullPointerException if a component is {@code null}
     */
    public static Result record(ScopeTransaction transaction, DecisionScopes.Scope scope, Request request,
            Clock clock) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(clock, "clock");
        var questionLog = scope.questionLog();
        var decisionLog = scope.decisionLog();
        QuestionLog.Lines questionLines;
        DecisionLog.Lines decisionLines;
        try {
            questionLines = questionLog.read();
            if (!questionLines.refused().isEmpty()) {
                return new Refused("the question log holds a refused line %d"
                        .formatted(questionLines.refused().getFirst().line()));
            }
            decisionLines = decisionLog.read();
            if (!decisionLines.refused().isEmpty()) {
                return new Refused("the decision log holds a refused line %d"
                        .formatted(decisionLines.refused().getFirst().line()));
            }
        } catch (UncheckedIOException e) {
            return new Refused(e.getMessage() == null ? "the scope's log cannot be read" : e.getMessage());
        }
        var asked = new LinkedHashMap<String, QuestionRecord>();
        for (var declaration : request.declarations()) {
            var id = declaration.questionId();
            var askedLine = questionLines.of(id).stream().filter(line -> line.event() == QuestionEvent.ASKED)
                    .findFirst();
            if (askedLine.isEmpty()) {
                return new Refused("the question %s is not asked in the question log".formatted(id));
            }
            if (!request.questionSet().equals(askedLine.get().questionSet())) {
                return new Refused("the question %s is not part of the set %s".formatted(id,
                        request.questionSet()));
            }
            var current = questionLines.currentRevision(id);
            if (current.isEmpty() || current.getAsInt() != request.revision()) {
                return new Refused("the question %s is not at revision %d".formatted(id, request.revision()));
            }
            if (questionLines.isClosed(id)) {
                return new Refused("the question %s is closed".formatted(id));
            }
            asked.put(id, askedLine.get());
        }
        var firstAsked = asked.get(request.declarations().getFirst().questionId());
        var outcomeQuestions = new LinkedHashMap<String, QuestionResult>();
        for (var result : request.outcome().questions()) {
            outcomeQuestions.put(result.questionId(), result);
        }
        for (var declaration : request.declarations()) {
            if (!outcomeQuestions.containsKey(declaration.questionId())) {
                return new Refused("the outcome has no result for %s".formatted(declaration.questionId()));
            }
        }
        var decided = request.outcome() instanceof QuorumRule.Decided;
        var reason = decided ? QuorumRule.AGREEMENT : ((QuorumRule.Escalated) request.outcome()).reason();
        var existing = decisionLines.records();
        var plans = new ArrayList<QuestionPlan>(request.declarations().size());
        for (var declaration : request.declarations()) {
            var id = declaration.questionId();
            var result = outcomeQuestions.get(id);
            var choice = decided ? Objects.requireNonNull(result.agreedChoice(), "agreedChoice") : null;
            var choiceText = choice == null ? null : truncate(choice.text(), MAX_CHOICE);
            Optional<String> revisitedCorrection = Optional.empty();
            Optional<String> revertedCorrection = Optional.empty();
            if (decided) {
                var revisits = firstAsked.decision() == null ? null : firstAsked.decision().revisits();
                if (revisits != null) {
                    var revisited = existing.stream()
                            .filter(line -> line.event() == DecisionRecord.Event.DECIDED
                                    && line.decisionId().equals(revisits))
                            .findFirst();
                    if (revisited.isEmpty()) {
                        return new Refused("the revisited decision '%s' is not held by the decision log"
                                .formatted(revisits));
                    }
                    if (!Objects.equals(choiceText, revisited.get().choice())) {
                        revisitedCorrection = Optional.of(revisits);
                    }
                }
                var previous = existing.stream()
                        .filter(line -> line.event() == DecisionRecord.Event.DECIDED
                                && DECISION_POINT.equals(line.decisionPoint())
                                && line.subject() != null
                                && line.subject().kind() == SubjectKind.QUESTION
                                && id.equals(line.subject().ref())
                                && line.choice() != null)
                        .reduce((first, second) -> second);
                if (previous.isPresent() && !Objects.equals(choiceText, previous.get().choice())) {
                    revertedCorrection = Optional.of(previous.get().decisionId());
                }
            }
            plans.add(new QuestionPlan(declaration, result, choice, choiceText, revisitedCorrection,
                    revertedCorrection));
        }
        var now = clock.instant();
        String phase = null;
        if (decided && scope.changesPlanIntent(firstAsked)) {
            try {
                var status = new WorkflowStatusStore(scope.scope()).read(transaction)
                        .orElseThrow(() -> new IllegalStateException("no status document"));
                phase = firstAsked.phase() != null ? firstAsked.phase() : status.phase();
            } catch (StoreRefusal | IllegalStateException e) {
                return new Refused(e.getMessage() == null ? "the status document cannot be read" : e.getMessage());
            }
        }
        var decisionRecords = new ArrayList<DecisionRecord>();
        var corrections = new ArrayList<DecisionRecord>();
        var adjudicatedLines = new ArrayList<QuestionRecord>();
        var answeredLines = new ArrayList<QuestionRecord>();
        var amendments = new ArrayList<Amendment>();
        var decisionIds = new LinkedHashMap<String, String>();
        try {
            for (var plan : plans) {
                var decisionId = decisionLog.allocateDecisionId(transaction);
                decisionIds.put(plan.declaration().questionId(), decisionId);
            }
            for (var plan : plans) {
                var declaration = plan.declaration();
                var id = declaration.questionId();
                var decisionId = decisionIds.get(id);
                var quorum = declaration.quorum().orElse(null);
                var ballots = plan.result().ballots();
                var votes = ballots.stream().map(Ballot::toDecisionVote).toList();
                var quorumDecider = !ballots.isEmpty();
                var decider = quorumDecider
                        ? Decider.builder().kind(DeciderKind.QUORUM).votes(votes).build()
                        : Decider.builder().kind(DeciderKind.SERVER_RULE).rule(CHECK_RULE).build();
                String declarationDigest = quorum == null ? null : digest(declaration, quorum).orElse(null);
                var measurements = measurements(declaration, quorum, ballots, plan.choice(), declaredSource(declaration));
                var decisionKind = DecisionKind.fromWireName(declaration.part().decisionKind().wireName())
                        .orElseThrow(() -> new IllegalArgumentException(
                                "not a decision kind: " + declaration.part().decisionKind().wireName()));
                var record = DecisionRecord.builder()
                        .event(DecisionRecord.Event.DECIDED)
                        .decisionId(decisionId)
                        .declarationDigest(declarationDigest)
                        .decisionPoint(DECISION_POINT)
                        .stateId(decided ? AdjudicationUnit.DECIDED_STATE : AdjudicationUnit.ESCALATED_STATE)
                        .subject(new Subject(SubjectKind.QUESTION, id))
                        .decisionKind(decisionKind)
                        .decider(decider)
                        .evidence(new Evidence(request.factsDigest(), request.evidenceUris()))
                        .options(null)
                        .confidence(null)
                        .measurements(measurements)
                        .choice(plan.choiceText())
                        .reason(reason)
                        .rationale(null)
                        .headSha(null)
                        .follows(null)
                        .at(now)
                        .build();
                decisionRecords.add(record);
                var correctionDecider = quorumDecider
                        ? Decider.builder().kind(DeciderKind.QUORUM).votes(votes).build()
                        : Decider.builder().kind(DeciderKind.SERVER_RULE).rule(CHECK_RULE).build();
                if (plan.revisitedCorrection().isPresent()) {
                    corrections.add(DecisionRecord.builder().event(DecisionRecord.Event.CORRECTED)
                            .decisionId(plan.revisitedCorrection().get())
                            .decider(correctionDecider)
                            .choice(plan.choiceText())
                            .ref(decisionId)
                            .rationale(null)
                            .cause(Cause.ANSWERED_DIFFERENTLY)
                            .at(now).build());
                }
                if (plan.revertedCorrection().isPresent()) {
                    corrections.add(DecisionRecord.builder().event(DecisionRecord.Event.CORRECTED)
                            .decisionId(plan.revertedCorrection().get())
                            .decider(correctionDecider)
                            .choice(plan.choiceText())
                            .ref(decisionId)
                            .rationale(null)
                            .cause(Cause.REVERTED)
                            .at(now).build());
                }
                adjudicatedLines.add(QuestionRecord.builder().event(QuestionEvent.ADJUDICATED).questionId(id)
                        .revision(request.revision()).decisionId(decisionId).at(now).build());
                if (decided) {
                    String amendmentId = null;
                    if (phase != null && scope.changesPlanIntent(firstAsked)) {
                        var amendment = AmendmentAppender.append(transaction, AmendmentAppender.Draft.builder()
                                .at(now).phase(phase).source(DeciderKind.QUORUM).questionId(id)
                                .text(amendmentText(id, plan.choice())).supersedes(null).changes(null).build());
                        amendmentId = amendment.amendmentId();
                        amendments.add(amendment);
                    }
                    var answer = answer(plan.choice());
                    var answered = QuestionRecord.builder().event(QuestionEvent.ANSWERED).questionId(id)
                            .revision(request.revision()).decisionId(decisionId).answer(answer)
                            .channel(QuestionChannel.QUORUM).at(now);
                    if (amendmentId != null) {
                        answered.amendmentId(amendmentId);
                    }
                    answeredLines.add(answered.build());
                }
            }
            var allDecisions = new ArrayList<DecisionRecord>(decisionRecords.size() + corrections.size());
            allDecisions.addAll(decisionRecords);
            allDecisions.addAll(corrections);
            var decisionRefusal = decisionLog.append(transaction, allDecisions);
            if (decisionRefusal.isPresent()) {
                return new Refused(decisionRefusal.get().detail());
            }
            var allQuestionLines = new ArrayList<QuestionRecord>(
                    adjudicatedLines.size() + answeredLines.size());
            allQuestionLines.addAll(adjudicatedLines);
            allQuestionLines.addAll(answeredLines);
            var questionRefusal = questionLog.append(transaction, allQuestionLines);
            if (questionRefusal.isPresent()) {
                return new Refused(questionRefusal.get().code());
            }
        } catch (StoreRefusal | IllegalStateException | IllegalArgumentException e) {
            return new Refused(e.getMessage() == null ? "the adjudication cannot be recorded" : e.getMessage());
        }
        var allRecords = new ArrayList<DecisionRecord>(decisionRecords.size() + corrections.size());
        allRecords.addAll(decisionRecords);
        allRecords.addAll(corrections);
        return new Recorded(List.copyOf(allRecords), concat(adjudicatedLines, answeredLines));
    }

    private static List<QuestionRecord> concat(List<QuestionRecord> first, List<QuestionRecord> second) {
        var all = new ArrayList<QuestionRecord>(first.size() + second.size());
        all.addAll(first);
        all.addAll(second);
        return List.copyOf(all);
    }

    @Builder
    private record QuestionPlan(AppliedDeclaration declaration, QuestionResult result, @Nullable Choice choice,
    @Nullable String choiceText, Optional<String> revisitedCorrection, Optional<String> revertedCorrection) {

        public QuestionPlan {
            Objects.requireNonNull(declaration, "declaration");
            Objects.requireNonNull(result, "result");
            Objects.requireNonNull(revisitedCorrection, "revisitedCorrection");
            Objects.requireNonNull(revertedCorrection, "revertedCorrection");
        }
    }

    private static DeclarationSource declaredSource(AppliedDeclaration declaration) {
        return declaration.source();
    }

    private static Optional<String> digest(AppliedDeclaration declaration, DecisionDeclaration.Quorum quorum) {
        if (declaration.listedRoles().size() != quorum.roles().size()) {
            return Optional.empty();
        }
        var configs = new ArrayList<DecisionCalibrationRecord.RoleConfig>(quorum.roles().size());
        for (var listed : declaration.listedRoles()) {
            var role = listed.role();
            configs.add(DecisionCalibrationRecord.RoleConfig.builder().role(listed.name()).form(role.form())
                    .qualificationDigest(role.qualificationDigest()).harness(role.harness()).model(role.model())
                    .build());
        }
        return Optional.of(DeclarationDigest.of(declaration.part().decisionKind(), configs, quorum.score()));
    }

    private static List<Measurement> measurements(AppliedDeclaration declaration,
            DecisionDeclaration.@Nullable Quorum quorum, List<Ballot> ballots, @Nullable Choice agreed,
            DeclarationSource source) {
        var measurements = new ArrayList<Measurement>();
        var measurementSource = source.compiled() ? Measurement.Source.COMPILED : Measurement.Source.UNIT;
        var key = source.unitId();
        if (quorum != null) {
            measurements.add(Measurement.builder().name("declared_score")
                    .value(BigDecimal.valueOf(quorum.score())).comparator(Measurement.Comparator.GE)
                    .threshold(BigDecimal.valueOf(quorum.score())).source(measurementSource).key(key)
                    .unitDigest(source.unitDigest()).build());
            for (var ballot : ballots) {
                if (ballot.confidence() != null) {
                    measurements.add(Measurement.builder().name("vote_confidence")
                            .value(BigDecimal.valueOf(ballot.confidence()))
                            .comparator(Measurement.Comparator.GE)
                            .threshold(BigDecimal.valueOf(quorum.score())).source(measurementSource).key(key)
                            .unitDigest(source.unitDigest()).build());
                }
            }
            var agreeing = 0;
            if (!ballots.isEmpty()) {
                var first = ballots.getFirst().choice();
                agreeing = (int) ballots.stream()
                        .filter(ballot -> QuorumRule.same(first, ballot.choice())).count();
            }
            measurements.add(Measurement.builder().name("agreeing_votes").value(BigDecimal.valueOf(agreeing))
                    .comparator(Measurement.Comparator.GE)
                    .threshold(BigDecimal.valueOf(declaration.listedRoles().size()))
                    .source(measurementSource).key(key).unitDigest(source.unitDigest()).build());
        } else {
            measurements.add(Measurement.builder().name("declared_score").value(BigDecimal.ZERO)
                    .source(measurementSource).key(key).unitDigest(source.unitDigest()).build());
        }
        return List.copyOf(measurements);
    }

    private static Answer answer(Choice choice) {
        return switch (choice) {
            case QuorumRule.Option(var key) -> new Answer(AnswerKind.CHOSEN, List.of(key), null, null, null, null,
                    false, null);
            case QuorumRule.Options(var keys) -> new Answer(AnswerKind.CHOSEN, keys, null, null, null, null, false,
                    null);
            case QuorumRule.Value(var value) -> new Answer(AnswerKind.CHOSEN, List.of(), value, null, null, null,
                    false, null);
        };
    }

    private static String amendmentText(String questionId, Choice choice) {
        return "quorum answer to %s: %s".formatted(questionId, choice.text());
    }

    private static String truncate(String value, int maxCodePoints) {
        if (value.codePointCount(0, value.length()) <= maxCodePoints) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, maxCodePoints));
    }
}
