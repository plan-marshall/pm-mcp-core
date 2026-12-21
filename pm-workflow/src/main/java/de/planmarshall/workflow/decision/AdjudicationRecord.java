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
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.qualification.DecisionCalibrationRecord;
import de.planmarshall.core.role.qualification.DeclarationDigest;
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
 * <p>
 * A set adjudicated again on a revision above 1, after the operator answered <em>none fits</em>, is advisory: the
 * recording path keeps its votes and the rule's outcome in the decision log for the operator's support display, while
 * no answered line, intent amendment or correction is staged, so the question stays open for the operator.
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
         * @throws IllegalArgumentException if the question set, revision or declarations are malformed, or a question
         *                                  occurs twice in the declarations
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
            var seen = new LinkedHashSet<String>();
            for (var declaration : declarations) {
                Objects.requireNonNull(declaration, "declaration");
                var questionId = Objects.requireNonNull(declaration.questionId(), "questionId");
                if (!seen.add(questionId)) {
                    throw new IllegalArgumentException(
                            "The question %s occurs twice in the adjudication request".formatted(questionId));
                }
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
     * lines, the intent amendments of source {@code quorum} and the adjudicated and answered question lines. A set at a
     * revision above 1 is advisory and stages no answered line, amendment or correction.
     *
     * @param transaction the transaction of the decision's scope, opened under the scope lock
     * @param scope       the decision's scope
     * @param request     what to record
     * @param clock       the clock of the records' time
     * @return the staged lines, or the refusal
     * @throws NullPointerException if a component is {@code null}
     */
    public static Result write(ScopeTransaction transaction, DecisionScopes.Scope scope, Request request,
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
        var declarations = readDeclarations(questionLines, request);
        if (declarations.refusal() != null) {
            return new Refused(declarations.refusal());
        }
        var decidedOutcome = request.outcome() instanceof QuorumRule.Decided;
        var decided = decidedOutcome && request.revision() == 1;
        var plans = planQuestions(request, declarations.asked(), questionLines, decisionLines, decided);
        if (plans.refusal() != null) {
            return new Refused(plans.refusal());
        }
        var firstAsked = declarations.asked().get(request.declarations().getFirst().questionId());
        var phase = phaseFor(transaction, scope, firstAsked, decided);
        if (phase instanceof PhaseRefusal(var detail)) {
            return new Refused(detail);
        }
        return stage(transaction, scope, request, plans.plans(),
                phase instanceof PhaseValue(var value) ? value : null, clock.instant());
    }

    private static DeclarationRead readDeclarations(QuestionLog.Lines questionLines, Request request) {
        var asked = new LinkedHashMap<String, QuestionRecord>();
        for (var declaration : request.declarations()) {
            var id = declaration.questionId();
            var askedLine = questionLines.of(id).stream().filter(line -> line.event() == QuestionEvent.ASKED)
                    .findFirst();
            if (askedLine.isEmpty()) {
                return new DeclarationRead(Map.of(),
                        "the question %s is not asked in the question log".formatted(id));
            }
            if (!request.questionSet().equals(askedLine.get().questionSet())) {
                return new DeclarationRead(Map.of(),
                        "the question %s is not part of the set %s".formatted(id, request.questionSet()));
            }
            var current = questionLines.currentRevision(id);
            if (current.isEmpty() || current.getAsInt() != request.revision()) {
                return new DeclarationRead(Map.of(),
                        "the question %s is not at revision %d".formatted(id, request.revision()));
            }
            if (questionLines.isClosed(id)) {
                return new DeclarationRead(Map.of(), "the question %s is closed".formatted(id));
            }
            asked.put(id, askedLine.get());
        }
        return new DeclarationRead(Map.copyOf(asked), null);
    }

    private static Plans planQuestions(Request request, Map<String, QuestionRecord> asked,
            QuestionLog.Lines questionLines, DecisionLog.Lines decisionLines, boolean decided) {
        var outcomeQuestions = outcomeQuestions(request);
        for (var declaration : request.declarations()) {
            if (!outcomeQuestions.containsKey(declaration.questionId())) {
                return new Plans(List.of(),
                        "the outcome has no result for %s".formatted(declaration.questionId()));
            }
        }
        var firstAsked = asked.get(request.declarations().getFirst().questionId());
        var existing = decisionLines.records();
        var questionRecords = questionLines.records();
        var revisits = decided && firstAsked.decision() != null ? firstAsked.decision().revisits() : null;
        if (revisits != null && findDecision(existing, revisits).isEmpty()) {
            return new Plans(List.of(),
                    "the revisited decision '%s' is not held by the decision log".formatted(revisits));
        }
        var plans = new ArrayList<QuestionPlan>(request.declarations().size());
        for (var index = 0; index < request.declarations().size(); index++) {
            var declaration = request.declarations().get(index);
            // The revisited decision answered the first part: the revisit is compared once per set, for that part.
            plans.add(planQuestion(declaration, outcomeQuestions.get(declaration.questionId()), decided, existing,
                    questionRecords, index == 0 ? revisits : null));
        }
        return new Plans(List.copyOf(plans), null);
    }

    private static Map<String, QuestionResult> outcomeQuestions(Request request) {
        var results = new LinkedHashMap<String, QuestionResult>();
        for (var result : request.outcome().questions()) {
            results.put(result.questionId(), result);
        }
        return results;
    }

    private static QuestionPlan planQuestion(AppliedDeclaration declaration, QuestionResult result, boolean decided,
            List<DecisionRecord> existing, List<QuestionRecord> questionRecords, @Nullable String revisits) {
        var id = declaration.questionId();
        var choice = decided ? Objects.requireNonNull(result.agreedChoice(), "agreedChoice") : null;
        var choiceText = choice == null ? null : truncate(choice.text(), MAX_CHOICE);
        String revisitedCorrection = null;
        String revertedCorrection = null;
        if (decided) {
            if (revisits != null && choiceDiffers(choice, findDecision(existing, revisits).orElseThrow().choice(),
                    questionRecords, revisits)) {
                revisitedCorrection = revisits;
            }
            var previous = previousAdjudication(existing, id);
            if (previous.isPresent() && choiceDiffers(choice, previous.get().choice(), questionRecords,
                    previous.get().decisionId())) {
                revertedCorrection = previous.get().decisionId();
            }
        }
        return new QuestionPlan(declaration, result, choice, choiceText, revisitedCorrection, revertedCorrection);
    }

    private static boolean choiceDiffers(Choice choice, String recordedChoice, List<QuestionRecord> questionLines,
            String decisionId) {
        var answered = questionLines.stream()
                .filter(line -> line.event() == QuestionEvent.ANSWERED && decisionId.equals(line.decisionId()))
                .findFirst();
        if (answered.isPresent() && answered.get().answer() != null) {
            return !sameAnswer(choice, answered.get().answer());
        }
        return !Objects.equals(truncate(choice.text(), MAX_CHOICE), recordedChoice);
    }

    private static boolean sameAnswer(Choice choice, Answer answer) {
        if (answer.kind() != AnswerKind.CHOSEN && answer.kind() != AnswerKind.INTERPRETED) {
            return false;
        }
        return switch (choice) {
            case QuorumRule.Option(var key) -> answer.branchKeys().size() == 1
                    && key.equals(answer.branchKeys().getFirst());
            case QuorumRule.Options(var keys) -> answer.branchKeys().size() == keys.size()
                    && new LinkedHashSet<>(answer.branchKeys()).equals(new LinkedHashSet<>(keys));
            case QuorumRule.Value(_) -> answer.value() != null
                    && QuorumRule.same(choice, new QuorumRule.Value(answer.value()));
        };
    }

    private static Optional<DecisionRecord> findDecision(List<DecisionRecord> existing, String decisionId) {
        return existing.stream().filter(line -> line.event() == DecisionRecord.Event.DECIDED
                && line.decisionId().equals(decisionId)).findFirst();
    }

    private static Optional<DecisionRecord> previousAdjudication(List<DecisionRecord> existing, String questionId) {
        return existing.stream()
                .filter(line -> line.event() == DecisionRecord.Event.DECIDED
                        && DECISION_POINT.equals(line.decisionPoint())
                        && line.subject() != null
                        && line.subject().kind() == SubjectKind.QUESTION
                        && questionId.equals(line.subject().ref())
                        && line.choice() != null)
                .reduce((first, second) -> second);
    }

    private static Phase phaseFor(ScopeTransaction transaction, DecisionScopes.Scope scope,
            QuestionRecord firstAsked, boolean decided) {
        if (!decided || !scope.changesPlanIntent(firstAsked)) {
            return new PhaseValue(null);
        }
        try {
            var status = new WorkflowStatusStore(scope.scope()).read(transaction)
                    .orElseThrow(() -> new IllegalStateException("no status document"));
            return new PhaseValue(firstAsked.phase() != null ? firstAsked.phase() : status.phase());
        } catch (StoreRefusal | IllegalStateException e) {
            return new PhaseRefusal(e.getMessage() == null ? "the status document cannot be read" : e.getMessage());
        }
    }

    private static Result stage(ScopeTransaction transaction, DecisionScopes.Scope scope, Request request,
            List<QuestionPlan> plans, @Nullable String phase, Instant now) {
        var decisionLog = scope.decisionLog();
        var questionLog = scope.questionLog();
        var decidedOutcome = request.outcome() instanceof QuorumRule.Decided;
        var decided = decidedOutcome && request.revision() == 1;
        var reason = decidedOutcome ? QuorumRule.AGREEMENT : ((QuorumRule.Escalated) request.outcome()).reason();
        var decisionRecords = new ArrayList<DecisionRecord>(plans.size());
        var corrections = new ArrayList<DecisionRecord>();
        var seenCorrections = new HashSet<String>();
        var adjudicatedLines = new ArrayList<QuestionRecord>(plans.size());
        var answeredLines = new ArrayList<QuestionRecord>(plans.size());
        var allDecisions = new ArrayList<DecisionRecord>();
        var allQuestionLines = new ArrayList<QuestionRecord>();
        try {
            var decisionIds = new LinkedHashMap<String, String>();
            for (var plan : plans) {
                decisionIds.put(plan.declaration().questionId(), decisionLog.allocateDecisionId(transaction));
            }
            for (var plan : plans) {
                var id = plan.declaration().questionId();
                var decisionId = decisionIds.get(id);
                var decider = decider(plan.result().ballots());
                decisionRecords.add(decisionRecord(request, plan, decisionId, decider, reason, decided, now));
                for (var correction : corrections(plan, decisionId, decider, now)) {
                    // At most one correction per corrected decision and cause in one adjudication.
                    addCorrection(corrections, seenCorrections, correction);
                }
                adjudicatedLines.add(QuestionRecord.builder().event(QuestionEvent.ADJUDICATED).questionId(id)
                        .revision(request.revision()).decisionId(decisionId).at(now).build());
                if (decided) {
                    answeredLines.add(answeredLine(transaction, request, plan, phase, decisionId, now));
                }
            }
            allDecisions = new ArrayList<DecisionRecord>(decisionRecords.size() + corrections.size());
            allDecisions.addAll(decisionRecords);
            allDecisions.addAll(corrections);
            var decisionRefusal = decisionLog.append(transaction, allDecisions);
            if (decisionRefusal.isPresent()) {
                return new Refused(decisionRefusal.get().detail());
            }
            allQuestionLines = new ArrayList<QuestionRecord>(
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
        return new Recorded(List.copyOf(allDecisions), List.copyOf(allQuestionLines));
    }

    private static void addCorrection(List<DecisionRecord> corrections, HashSet<String> seenCorrections,
            DecisionRecord correction) {
        if (seenCorrections.add(correction.decisionId() + "|" + correction.cause().wireName())) {
            corrections.add(correction);
        }
    }

    private static QuestionRecord answeredLine(ScopeTransaction transaction, Request request, QuestionPlan plan,
            @Nullable String phase, String decisionId, Instant now) {
        var id = plan.declaration().questionId();
        String amendmentId = null;
        if (phase != null) {
            var amendment = AmendmentAppender.append(transaction, AmendmentAppender.Draft.builder()
                    .at(now).phase(phase).source(DeciderKind.QUORUM).questionId(id)
                    .text(amendmentText(id, Objects.requireNonNull(plan.choice(), "choice")))
                    .supersedes(null).changes(null).build());
            amendmentId = amendment.amendmentId();
        }
        var answered = QuestionRecord.builder().event(QuestionEvent.ANSWERED).questionId(id)
                .revision(request.revision()).decisionId(decisionId)
                .answer(answer(Objects.requireNonNull(plan.choice(), "choice")))
                .channel(QuestionChannel.QUORUM).at(now);
        if (amendmentId != null) {
            answered.amendmentId(amendmentId);
        }
        return answered.build();
    }

    private static Decider decider(List<Ballot> ballots) {
        if (ballots.isEmpty()) {
            return Decider.builder().kind(DeciderKind.SERVER_RULE).rule(CHECK_RULE).build();
        }
        return Decider.builder().kind(DeciderKind.QUORUM)
                .votes(ballots.stream().map(Ballot::toDecisionVote).toList()).build();
    }

    private static DecisionRecord decisionRecord(Request request, QuestionPlan plan, String decisionId,
            Decider decider, String reason, boolean decided, Instant now) {
        var declaration = plan.declaration();
        var quorum = declaration.quorum().orElse(null);
        var decisionKind = DecisionKind.fromWireName(declaration.part().decisionKind().wireName())
                .orElseThrow(() -> new IllegalArgumentException(
                        "not a decision kind: " + declaration.part().decisionKind().wireName()));
        var declarationDigest = quorum == null ? null : digest(declaration, quorum).orElse(null);
        var measurements = measurements(declaration, quorum, plan.result().ballots(),
                declaredSource(declaration));
        return DecisionRecord.builder()
                .event(DecisionRecord.Event.DECIDED)
                .decisionId(decisionId)
                .declarationDigest(declarationDigest)
                .decisionPoint(DECISION_POINT)
                .stateId(decided ? AdjudicationUnit.DECIDED_STATE : AdjudicationUnit.ESCALATED_STATE)
                .subject(new Subject(SubjectKind.QUESTION, declaration.questionId()))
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
    }

    private static List<DecisionRecord> corrections(QuestionPlan plan, String decisionId, Decider decider,
            Instant now) {
        var corrections = new ArrayList<DecisionRecord>(2);
        if (plan.revisitedCorrection() != null) {
            corrections.add(DecisionRecord.builder().event(DecisionRecord.Event.CORRECTED)
                    .decisionId(plan.revisitedCorrection())
                    .decider(decider)
                    .choice(plan.choiceText())
                    .ref(decisionId)
                    .rationale(null)
                    .cause(Cause.ANSWERED_DIFFERENTLY)
                    .at(now).build());
        }
        if (plan.revertedCorrection() != null) {
            corrections.add(DecisionRecord.builder().event(DecisionRecord.Event.CORRECTED)
                    .decisionId(plan.revertedCorrection())
                    .decider(decider)
                    .choice(plan.choiceText())
                    .ref(decisionId)
                    .rationale(null)
                    .cause(Cause.REVERTED)
                    .at(now).build());
        }
        return corrections;
    }

    @Builder
    private record QuestionPlan(AppliedDeclaration declaration, QuestionResult result,
    @Nullable Choice choice, @Nullable String choiceText, @Nullable String revisitedCorrection,
    @Nullable String revertedCorrection) {

        public QuestionPlan {
            Objects.requireNonNull(declaration, "declaration");
            Objects.requireNonNull(result, "result");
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
            DecisionDeclaration.@Nullable Quorum quorum, List<Ballot> ballots, DeclarationSource source) {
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

    private record DeclarationRead(Map<String, QuestionRecord> asked, @Nullable String refusal) {
    }

    private record Plans(List<QuestionPlan> plans, @Nullable String refusal) {
    }

    private sealed interface Phase permits PhaseValue, PhaseRefusal {
    }

    private record PhaseValue(@Nullable String value) implements Phase {
    }

    private record PhaseRefusal(String detail) implements Phase {
    }
}
