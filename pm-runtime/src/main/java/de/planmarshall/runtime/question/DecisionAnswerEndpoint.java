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

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.AmendmentAppender;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionPart.AnswerType;
import de.planmarshall.core.store.DecisionPart.ValueSchema;
import de.planmarshall.core.store.DecisionPartReader;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.Answer;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;
import de.planmarshall.core.store.QuestionRefusal;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.question.AnswerOutcome.Accepted;
import de.planmarshall.runtime.question.AnswerOutcome.Reason;

/**
 * The one scope-qualified answer endpoint of the local API (Model Work Specification, Answers &amp; Amendments; Store
 * Schemas Specification, Answers from the Terminal Client): both clients answer a decision through it, and its validation
 * and the recording of the answer are one transaction of the decision's scope.
 * <p>
 * The answer is checked against the decision's current revision and against the parts' envelopes: an answer to an older
 * revision is refused {@code conflict} with the current revision, a second answer or an answer to a closed decision
 * {@code already_answered}, a part the part does not allow (an unknown option, a value outside the part's value schema, an
 * answer against the part's answer type, own words, a note, a delegation or none-fits where the part does not allow them)
 * {@code invalid_answer}, and a part whose dependency is unanswered or answered with an option the dependency does not
 * name {@code dependency_unanswered}. A refusal adds nothing to the transaction, so the record does not change.
 * <p>
 * The endpoint writes into the caller's {@link ScopeTransaction}, which holds the lock of the scope: the read of the log
 * and the append of the answered lines happen under that lock, so the first valid answer of either channel wins, also when
 * two answers arrive at once. In the same append it closes every dependent part the answer did not take as
 * {@code withdrawn} with the reason {@code dependency_not_taken}, so no part stays open and unanswerable. The same
 * transaction appends the decision-log record of an operator's answer — one {@code decided} line of the decision point
 * {@code question.answer} with the identifier the scope's decision log allocates, a {@code corrected} line of cause
 * {@code answered_differently} when the decision revisits a standing decision and picks another option, and an
 * intent amendment of source {@code operator} where the answer changes the plan's intent — so the record of the
 * decision taken, the amendment and the answered lines are one write. The caller commits the transaction.
 *
 * @since 0.1
 */
public final class DecisionAnswerEndpoint {

    /** The reason a dependent part an answer did not take is closed with. */
    public static final String DEPENDENCY_NOT_TAKEN = "dependency_not_taken";

    /** The decision point of the decision-log record of an operator's answer. */
    public static final String DECISION_POINT = "question.answer";

    /** The state id the catalogue gives the state that records an answer. */
    public static final String DECISION_STATE = "decision.record";

    private static final int MAX_CHOICE = 64;
    private static final int MAX_RATIONALE = 2000;
    private static final CuiLogger LOGGER = new CuiLogger(DecisionAnswerEndpoint.class);
    private static final Set<String> INTENT_PHASES = Set.of("phase-3-outline", "phase-4-plan", "phase-5-execute",
            "phase-sanity-check", "phase-6-finalize");

    private final Path base;
    private final String projectId;
    private final Clock clock;
    private final @Nullable ReportSink reportSink;

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose decisions are answered
     * @param clock     the clock of the answered lines' time
     * @throws NullPointerException if a component is {@code null}
     */
    public DecisionAnswerEndpoint(Path base, String projectId, Clock clock) {
        this(base, projectId, clock, null);
    }

    /**
     * @param base       the base directory of the runtime
     * @param projectId  the project whose decisions are answered
     * @param clock      the clock of the answered lines' time
     * @param reportSink where the {@code decision.closed_elsewhere} report of a committed answer is handed over;
     *                   {@code null} where this endpoint writes none
     * @throws NullPointerException if a required component is {@code null}
     */
    public DecisionAnswerEndpoint(Path base, String projectId, Clock clock, @Nullable ReportSink reportSink) {
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.reportSink = reportSink;
    }

    /**
     * @param scopeId the scope the request names; {@code null} or empty for the workspace
     * @return the scope; empty when the id names no scope or names a plan and an epic
     */
    public Optional<QuestionScope> resolve(@Nullable String scopeId) {
        return QuestionScope.resolve(base, projectId, scopeId);
    }

    /**
     * Validates one answer and adds its answered lines, and the withdrawn lines of the dependent parts it did not take,
     * to the transaction of the decision's scope.
     *
     * @param scope       the scope or entry the decision belongs to
     * @param transaction an open transaction of that scope, opened by the caller's lock transaction
     * @param request     the answer
     * @return the accepted lines, or the refusal of the answer
     * @throws NullPointerException if a component is {@code null}
     */
    public AnswerOutcome answer(QuestionScope scope, ScopeTransaction transaction, AnswerRequest request) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(request, "request");
        var log = scope.log();
        QuestionLog.Lines lines;
        try {
            lines = log.read();
        } catch (UncheckedIOException _) {
            return AnswerOutcome.refused(Reason.UNREADABLE, "the question log cannot be read");
        }
        var refusal = refusalOf(lines, request);
        if (refusal.isPresent()) {
            return refusal.get();
        }
        var records = lines.records();
        var ids = questionsOf(records, request.questionId());
        var partsRead = partsOf(records, ids);
        if (partsRead instanceof PartsRead.PartsUnreadable(var reason)) {
            return AnswerOutcome.refused(Reason.UNREADABLE, reason);
        }
        var parts = ((PartsRead.PartsOk) partsRead).parts();
        var wholeNoneFits = wholeNoneFitsRefusal(request);
        if (wholeNoneFits.isPresent()) {
            return wholeNoneFits.get();
        }
        if (isWholeNoneFits(request)) {
            var noneFitsAllowed = request.noneFitsOffered() || asksWithARole(records, request.questionId());
            if (!noneFitsAllowed) {
                return AnswerOutcome.refused(Reason.INVALID_ANSWER, "the decision offers no none fits");
            }
            if (!request.parts().keySet().equals(parts.keySet())) {
                return AnswerOutcome.refused(Reason.INVALID_ANSWER,
                        "none fits answers every part of the decision, not a subset of them");
            }
            var noneFitsAnswers = noneFitsAnswers(parts, request);
            if (noneFitsAnswers instanceof PartsAnswered.Unanswered(var refusal2)) {
                return refusal2;
            }
            return recordAccepted(scope, transaction, log, records, parts, request,
                    ((PartsAnswered.Answered) noneFitsAnswers).answers(), List.of());
        }
        var offered = offer(parts, request);
        if (offered instanceof OfferRead.NotOffered(var reason, var detail)) {
            return AnswerOutcome.refused(reason, detail);
        }
        var keys = ((OfferRead.Offered) offered).keys();
        var noneFits = request.noneFitsOffered() || asksWithARole(records, request.questionId());
        var answered = answerOfferedParts(parts, keys, request, noneFits);
        if (answered instanceof PartsAnswered.Unanswered(var refusal2)) {
            return refusal2;
        }
        return recordAccepted(scope, transaction, log, records, parts, request,
                ((PartsAnswered.Answered) answered).answers(),
                withdrawnNotTaken(parts, keys, lines, clock.instant()));
    }

    /**
     * Records the accepted answer in the caller's transaction: the decision-log line (and correction) of an operator's
     * answer, the intent amendment of an operator's answer that changes the plan's intent, and the answered lines and
     * the withdrawn dependent parts. A quorum's answer names each part's own adjudication record and writes no
     * {@code question.answer} line and no amendment. Every refusal is decided before anything is staged in the
     * transaction.
     */
    // java:S3776 does not apply: the method is one sequential validation-then-write flow of the answer transaction;
    // splitting it would hide the order in which each refusal is decided before staging.
    @SuppressWarnings({"java:S3776", "java:S107"}) // the eight values are the answer transaction's inputs, not collaborators
    private AnswerOutcome recordAccepted(QuestionScope scope, ScopeTransaction transaction, QuestionLog log,
            List<QuestionRecord> records, Map<String, DecisionPart> parts, AnswerRequest request,
            Map<String, PartAnswer> answers, List<QuestionRecord> trailingLines) {
        var decisionLog = decisionLog(scope);
        if (request.channel() == QuestionChannel.QUORUM) {
            var decisionIds = new LinkedHashMap<String, String>();
            for (var questionId : answers.keySet()) {
                var adjudicated = adjudicatedDecisionId(records, questionId, request.revision());
                if (adjudicated.isEmpty()) {
                    return AnswerOutcome.refused(Reason.INVALID_ANSWER,
                            "the part %s holds no adjudication record for its quorum answer".formatted(questionId));
                }
                decisionIds.put(questionId, adjudicated.get());
            }
            return reportClosed(scope, transaction,
                    appendAccepted(transaction, log, request, answers, trailingLines, decisionIds, null));
        }
        String decisionId;
        String amendmentId = null;
        try {
            var first = firstAsked(records, request.questionId());
            var firstAnswer = firstAnswer(parts, answers);
            var part = parts.get(firstAnswer.getKey());
            var decisionKind = decisionKind(part);
            var choice = choice(firstAnswer.getValue(), part);
            var rationale = rationale(firstAnswer.getValue()).orElse(null);
            var follows = adjudicatedDecisionId(records, request.questionId(), request.revision()).orElse(null);
            var lines = decisionLog.read();
            if (!lines.refused().isEmpty()) {
                return AnswerOutcome.refused(Reason.UNREADABLE, "the decision log holds a refused line");
            }
            var existing = lines.records();
            if (follows != null && !holdsDecision(existing, follows)) {
                return AnswerOutcome.refused(Reason.UNREADABLE,
                        "the followed decision '%s' is not held by the decision log".formatted(follows));
            }
            var currentDecision = currentDecision(records, request.questionId()).orElse(null);
            var revisitedId = currentDecision == null ? null : currentDecision.revisits();
            var needsCorrection = false;
            if (revisitedId != null) {
                var revisited = existing.stream()
                        .filter(line -> line.event() == DecisionRecord.Event.DECIDED
                                && line.decisionId().equals(revisitedId))
                        .findFirst();
                if (revisited.isEmpty()) {
                    return AnswerOutcome.refused(Reason.INVALID_ANSWER,
                            "the revisited decision '%s' is not held by the decision log".formatted(revisitedId));
                }
                needsCorrection = !Objects.equals(choice, revisited.get().choice());
            }
            var changesIntent = changesPlanIntent(scope, first);
            var phase = changesIntent ? amendmentPhase(scope, transaction, first) : null;
            decisionId = decisionLog.allocateDecisionId(transaction);
            if (changesIntent) {
                var amendment = AmendmentAppender.append(transaction, AmendmentAppender.Draft.builder()
                        .at(clock.instant()).phase(Objects.requireNonNull(phase, "phase")).source(DeciderKind.OPERATOR)
                        .questionId(request.questionId()).text(amendmentText(request, answers)).supersedes(null)
                        .changes(null).build());
                amendmentId = amendment.amendmentId();
            }
            var decisions = new ArrayList<DecisionRecord>();
            decisions.add(decidedLine(request, decisionKind, firstAnswer.getValue(), choice, rationale,
                    follows, decisionId));
            if (needsCorrection) {
                decisions.add(DecisionRecord.builder().event(DecisionRecord.Event.CORRECTED)
                        .decisionId(revisitedId)
                        .decider(Decider.builder().kind(DeciderKind.OPERATOR).build())
                        .choice(choice).ref(decisionId).rationale(rationale)
                        .cause(Cause.ANSWERED_DIFFERENTLY).at(clock.instant()).build());
            }
            var decisionRefusal = decisionLog.append(transaction, decisions);
            if (decisionRefusal.isPresent()) {
                return AnswerOutcome.refused(Reason.UNREADABLE, decisionRefusal.get().detail());
            }
        } catch (UncheckedIOException | StoreRefusal e) {
            return AnswerOutcome.refused(Reason.UNREADABLE,
                    e.getMessage() == null ? "the decision log cannot be read or written" : e.getMessage());
        } catch (IllegalStateException | IllegalArgumentException e) {
            return AnswerOutcome.refused(Reason.UNREADABLE,
                    e.getMessage() == null ? "the decision log cannot be written" : e.getMessage());
        }
        var decisionIds = new LinkedHashMap<String, String>();
        answers.keySet().forEach(questionId -> decisionIds.put(questionId, decisionId));
        return reportClosed(scope, transaction,
                appendAccepted(transaction, log, request, answers, trailingLines, decisionIds, amendmentId));
    }

    /**
     * Registers the {@code decision.closed_elsewhere} reports of an accepted answer on the caller's transaction: they
     * run after the closing transaction committed, one per answered question with the channel that closed it. A
     * refused answer registers nothing. The report's texts are rendered by the catalogues of the assembly from the
     * subject and body arguments {@code question_id}, {@code scope_id}, {@code scope_type} and {@code channel}.
     */
    private AnswerOutcome reportClosed(QuestionScope scope, ScopeTransaction transaction, AnswerOutcome outcome) {
        var sink = reportSink;
        if (sink == null || !(outcome instanceof AnswerOutcome.Accepted(var lines))) {
            return outcome;
        }
        var closing = lines.stream().filter(line -> line.event() == QuestionEvent.ANSWERED).toList();
        if (closing.isEmpty()) {
            return outcome;
        }
        var from = reportFrom(scope);
        var scopeId = scope.scopeId();
        var scopeType = scope.scope().type().wireName();
        transaction.afterCommit(() -> {
            for (var line : closing) {
                var channel = Objects.requireNonNull(line.channel(), "channel").wireName();
                try {
                    sink.report(ReportKind.DECISION_CLOSED_ELSEWHERE, from,
                            Map.of("question_id", line.questionId(), "scope_id", scopeId),
                            Map.of("question_id", line.questionId(), "channel", channel, "scope_type", scopeType),
                            null);
                } catch (UncheckedIOException e) {
                    LOGGER.warn(e, WARN.DECISION_CLOSING_REPORT_FAILED, line.questionId(), e.getMessage());
                }
            }
        });
        return outcome;
    }

    private ReportFrom reportFrom(QuestionScope scope) {
        return switch (scope.scope().type()) {
            case PLAN -> ReportFrom.plan(projectId, Objects.requireNonNull(scope.scopeId(), "scopeId"));
            case EPIC -> ReportFrom.epic(projectId, Objects.requireNonNull(scope.scopeId(), "scopeId"));
            case WORKSPACE, MACHINE, LESSONS -> ReportFrom.project(projectId);
        };
    }

    private AnswerOutcome appendAccepted(ScopeTransaction transaction, QuestionLog log, AnswerRequest request,
            Map<String, PartAnswer> answers, List<QuestionRecord> trailingLines, Map<String, String> decisionIds,
            @Nullable String amendmentId) {
        var accepted = new ArrayList<QuestionRecord>(answers.size() + trailingLines.size());
        for (var entry : answers.entrySet()) {
            accepted.add(answeredLine(request, entry.getKey(), entry.getValue(), decisionIds.get(entry.getKey()),
                    amendmentId));
        }
        accepted.addAll(trailingLines);
        return append(transaction, log, accepted);
    }

    /** The phase of the intent amendment: the asking phase, or the plan status's phase when the line carries none. */
    private static String amendmentPhase(QuestionScope scope, ScopeTransaction transaction, QuestionRecord first) {
        var status = new WorkflowStatusStore(scope.scope()).read(transaction)
                .orElseThrow(() -> new IllegalStateException(
                        "the scope has no status document for the intent amendment"));
        var phase = first.phase();
        return phase != null ? phase : status.phase();
    }

    private static boolean holdsDecision(List<DecisionRecord> records, String decisionId) {
        return records.stream().anyMatch(line -> line.event() == DecisionRecord.Event.DECIDED
                && line.decisionId().equals(decisionId));
    }

    private static DecisionLog decisionLog(QuestionScope scope) {
        return scope.entryId() == null ? new DecisionLog(scope.scope())
                : DecisionLog.ofEntry(scope.scope(), scope.entryId());
    }

    private static QuestionRecord firstAsked(List<QuestionRecord> records, String questionId) {
        return records.stream().filter(line -> line.event() == QuestionEvent.ASKED
                && questionId.equals(line.questionId())).findFirst().orElseThrow();
    }

    private static Optional<String> adjudicatedDecisionId(List<QuestionRecord> records, String questionId,
            int revision) {
        return records.stream().filter(line -> line.event() == QuestionEvent.ADJUDICATED
                && questionId.equals(line.questionId()) && line.decisionId() != null
                && line.revision() != null && line.revision() == revision)
                .map(QuestionRecord::decisionId).reduce((first, second) -> second);
    }

    /** The decision carried by the latest asked or revised line of the decision's first question. */
    private static Optional<QuestionRecord.Decision> currentDecision(List<QuestionRecord> records, String questionId) {
        return records.stream().filter(line -> questionId.equals(line.questionId())
                && (line.event() == QuestionEvent.ASKED || line.event() == QuestionEvent.REVISED)
                && line.decision() != null).map(QuestionRecord::decision).reduce((first, second) -> second);
    }

    /** The first answered part in the decision's order of parts. */
    private static Map.Entry<String, PartAnswer> firstAnswer(Map<String, DecisionPart> parts,
            Map<String, PartAnswer> answers) {
        return parts.keySet().stream().filter(answers::containsKey).findFirst()
                .map(id -> Map.entry(id, answers.get(id))).orElseThrow();
    }

    private static DecisionKind decisionKind(DecisionPart part) {
        return DecisionKind.fromWireName(part.decisionKind().wireName())
                .orElseThrow(() -> new IllegalArgumentException(
                        "not a decision kind: " + part.decisionKind().wireName()));
    }

    private static boolean changesPlanIntent(QuestionScope scope, QuestionRecord first) {
        if (scope.entryId() != null || scope.scope().type() != JournalScopeType.PLAN) {
            return false;
        }
        // mirrors DecisionScopes.INTENT_PHASES; pm-runtime cannot depend on pm-workflow
        return first.questionClass() == QuestionRecord.QuestionClass.TASK
                || (first.phase() != null && INTENT_PHASES.contains(first.phase()));
    }

    private static String amendmentText(AnswerRequest request, Map<String, PartAnswer> answers) {
        var summary = answers.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + choice(entry.getValue(), null)).toList();
        return "operator answer to " + request.questionId() + ": " + String.join(", ", summary);
    }

    private DecisionRecord decidedLine(AnswerRequest request, DecisionKind kind, PartAnswer answer, String choice,
            @Nullable String rationale, @Nullable String follows, String decisionId) {
        var decider = Decider.builder().kind(DeciderKind.OPERATOR)
                .channel(request.channel() == QuestionChannel.WEB ? DecisionRecord.Channel.WEB
                        : DecisionRecord.Channel.CLI)
                .answer(DecisionRecord.AnswerKind.fromWireName(answer.kind().wireName())
                        .orElseThrow(() -> new IllegalArgumentException(
                                "not an answer kind: " + answer.kind().wireName())))
                .afterChat(request.afterChat());
        if (request.channel() == QuestionChannel.WEB) {
            decider.deviceId(request.deviceId());
        }
        return DecisionRecord.builder().event(DecisionRecord.Event.DECIDED).decisionId(decisionId)
                .decisionPoint(DECISION_POINT).stateId(DECISION_STATE)
                .subject(new Subject(SubjectKind.QUESTION, request.questionId()))
                .decisionKind(kind).decider(decider.build())
                .evidence(new Evidence(null, List.of())).options(null).confidence(null)
                .measurements(List.of())
                .choice(choice)
                .reason(null).rationale(rationale)
                .headSha(null).follows(follows)
                .at(clock.instant()).build();
    }

    private static String choice(PartAnswer answer, @Nullable DecisionPart part) {
        var value = switch (answer.kind()) {
            case CHOSEN -> answer.value() != null ? valueText(answer.value())
                    : String.join(",", answer.branchKeys());
            case INTERPRETED -> answer.branchKeys().getFirst();
            case OWN_OPTION -> Objects.requireNonNull(answer.ownWords(), "ownWords");
            case DELEGATED -> part != null && part.recommendation() != null
                    ? part.recommendation().branchKey() : "delegated";
            case NONE_FITS -> "none_fits";
        };
        // the decision-log schema bounds choice to 64 code points; the question record owns the full answer
        return truncate(value, MAX_CHOICE);
    }

    private static String valueText(AnswerValue value) {
        return switch (value) {
            case AnswerValue.Text(var text) -> text;
            case AnswerValue.Numeric(var number) -> number.toString();
        };
    }

    private static Optional<String> rationale(PartAnswer answer) {
        var text = answer.ownWords() != null ? answer.ownWords() : answer.note();
        return Optional.ofNullable(text).map(value -> truncate(value, MAX_RATIONALE));
    }

    private static String truncate(String value, int maxCodePoints) {
        if (value.codePointCount(0, value.length()) <= maxCodePoints) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, maxCodePoints));
    }

    /**
     * Closes the open dependent parts an answer did not take, so no part stays open and unanswerable. A part already
     * closed, for example by an earlier withdrawal, is left alone: appending a second closing line would make the
     * whole answer fail the store's one-closing-line invariant.
     */
    private static List<QuestionRecord> withdrawnNotTaken(Map<String, DecisionPart> parts, Set<String> offeredKeys,
            QuestionLog.Lines lines, Instant at) {
        var withdrawn = new ArrayList<QuestionRecord>();
        for (var entry : parts.entrySet()) {
            if (!offeredKeys.contains(entry.getKey()) && entry.getValue().dependsOn() != null
                    && !lines.isClosed(entry.getKey())) {
                withdrawn.add(QuestionRecord.builder().event(QuestionEvent.WITHDRAWN).questionId(entry.getKey())
                        .reason(DEPENDENCY_NOT_TAKEN).at(at).build());
            }
        }
        return withdrawn;
    }

    /** Adds the accepted lines to the caller's transaction, or refuses when the store cannot write them. */
    private static AnswerOutcome append(ScopeTransaction transaction, QuestionLog log,
            List<QuestionRecord> accepted) {
        try {
            var storeRefusal = log.append(transaction, accepted);
            if (storeRefusal.isPresent()) {
                return fromStore(storeRefusal.get());
            }
        } catch (UncheckedIOException _) {
            return AnswerOutcome.refused(Reason.UNREADABLE, "the question log cannot be written");
        }
        return new Accepted(accepted);
    }

    /** The refusals the answer meets before its parts are checked: the log, the decision, closure and the revision. */
    private static Optional<AnswerOutcome> refusalOf(QuestionLog.Lines lines, AnswerRequest request) {
        var refusedLine = lines.refused().stream().findFirst();
        if (refusedLine.isPresent()) {
            return Optional.of(AnswerOutcome.refused(Reason.UNREADABLE,
                    "the question log holds a refused line " + refusedLine.get().line()));
        }
        var records = lines.records();
        var ids = questionsOf(records, request.questionId());
        if (ids.isEmpty()) {
            return Optional.of(AnswerOutcome.refused(Reason.INVALID_ANSWER,
                    "the decision %s is not in the log".formatted(request.questionId())));
        }
        var first = records.stream().filter(line -> line.event() == QuestionEvent.ASKED
                && request.questionId().equals(line.questionId())).findFirst();
        if (first.isEmpty() || first.get().decision() == null) {
            return Optional.of(AnswerOutcome.refused(Reason.INVALID_ANSWER,
                    "the question %s is no first question of a decision".formatted(request.questionId())));
        }
        var closed = request.parts().keySet().stream()
                .filter(key -> ids.contains(key) && lines.isClosed(key)).findFirst();
        if (closed.isPresent()) {
            return Optional.of(AnswerOutcome.refused(Reason.ALREADY_ANSWERED,
                    "the part %s is closed".formatted(closed.get())));
        }
        return revisionRefusal(lines, request, ids);
    }

    private static Optional<AnswerOutcome> revisionRefusal(QuestionLog.Lines lines, AnswerRequest request,
            List<String> ids) {
        for (var key : request.parts().keySet()) {
            if (ids.contains(key)) {
                var current = lines.currentRevision(key);
                if (current.isPresent() && current.getAsInt() != request.revision()) {
                    return Optional.of(AnswerOutcome.conflict(current.getAsInt(),
                            "the part %s is at revision %d, not %d".formatted(key, current.getAsInt(),
                                    request.revision())));
                }
            }
        }
        return Optional.empty();
    }

    /** The validated answers of the offered parts, or the refusal of the first part that does not fit. */
    private PartsAnswered answerOfferedParts(Map<String, DecisionPart> parts, Set<String> keys,
            AnswerRequest request, boolean noneFitsOffered) {
        var answered = new LinkedHashMap<String, PartAnswer>();
        for (var entry : parts.entrySet()) {
            if (keys.contains(entry.getKey())) {
                var partAnswer = request.parts().get(entry.getKey());
                var violation = validate(entry.getValue(), partAnswer, noneFitsOffered);
                if (violation.isPresent()) {
                    return new PartsAnswered.Unanswered(
                            AnswerOutcome.refused(Reason.INVALID_ANSWER, violation.get()));
                }
                answered.put(entry.getKey(), partAnswer);
            }
        }
        return new PartsAnswered.Answered(answered);
    }

    /** Whether the decision's first question was asked by a task of a role, which offers _none fits_. */
    private static boolean asksWithARole(List<QuestionRecord> records, String questionId) {
        return records.stream().filter(line -> line.event() == QuestionEvent.ASKED
                && questionId.equals(line.questionId())).findFirst()
                .map(line -> line.askingRole() != null).orElse(false);
    }

    /** _None fits_ answers the whole decision: a request that mixes it with an ordinary answer is refused. */
    private static Optional<AnswerOutcome> wholeNoneFitsRefusal(AnswerRequest request) {
        if (noneFitsCount(request) == 0 || isWholeNoneFits(request)) {
            return Optional.empty();
        }
        return Optional.of(AnswerOutcome.refused(Reason.INVALID_ANSWER,
                "none fits answers the whole decision, not one part of it"));
    }

    private static boolean isWholeNoneFits(AnswerRequest request) {
        return noneFitsCount(request) == request.parts().size();
    }

    private static long noneFitsCount(AnswerRequest request) {
        return request.parts().values().stream()
                .filter(answer -> answer.kind() == AnswerKind.NONE_FITS).count();
    }

    /**
     * A decision answered none fits as a whole needs no dependency and no offered part: every part of it is answered
     * with the one action.
     */
    private static PartsAnswered noneFitsAnswers(Map<String, DecisionPart> parts, AnswerRequest request) {
        var answered = new LinkedHashMap<String, PartAnswer>();
        for (var entry : parts.entrySet()) {
            var partAnswer = request.parts().get(entry.getKey());
            var violation = validate(entry.getValue(), partAnswer, true);
            if (violation.isPresent()) {
                return new PartsAnswered.Unanswered(AnswerOutcome.refused(Reason.INVALID_ANSWER, violation.get()));
            }
            answered.put(entry.getKey(), partAnswer);
        }
        return new PartsAnswered.Answered(answered);
    }

    private static List<String> questionsOf(List<QuestionRecord> records, String questionSet) {
        var ids = new LinkedHashSet<String>();
        for (var line : records) {
            if (line.event() == QuestionEvent.ASKED && questionSet.equals(line.questionSet())) {
                ids.add(line.questionId());
            }
        }
        return List.copyOf(ids);
    }

    /** The parts of the decision with the current envelope of every question. */
    private static PartsRead partsOf(List<QuestionRecord> records, List<String> ids) {
        var envelopes = new LinkedHashMap<String, String>();
        for (var line : records) {
            if (ids.contains(line.questionId()) && line.envelope() != null) {
                envelopes.put(line.questionId(), line.envelope());
            }
        }
        var parts = new LinkedHashMap<String, DecisionPart>();
        for (var id : ids) {
            var envelope = envelopes.get(id);
            if (envelope == null) {
                return new PartsRead.PartsUnreadable("the part %s has no envelope".formatted(id));
            }
            var read = DecisionPartReader.read(id, envelope);
            if (read.part().isEmpty()) {
                return new PartsRead.PartsUnreadable("the envelope of %s is no part: %s".formatted(id,
                        read.reason().orElse("unreadable")));
            }
            parts.put(id, read.part().orElseThrow());
        }
        return new PartsRead.PartsOk(parts);
    }

    /**
     * The parts the answer must answer: every part whose dependency is satisfied by the answer itself (a part without a
     * dependency is always offered), and the refusal of an answer that answers a part it does not offer.
     */
    private static OfferRead offer(Map<String, DecisionPart> parts, AnswerRequest request) {
        var offered = offeredByDependency(parts, request);
        if (offered instanceof OfferRead.NotOffered refused) {
            return refused;
        }
        var keys = ((OfferRead.Offered) offered).keys();
        return suppliedNotOffered(parts, keys, request.parts())
                .<OfferRead>map(refusal -> refusal)
                .orElseGet(() -> new OfferRead.Offered(keys));
    }

    /** The parts the dependencies of the answer open; a part of an unsatisfied dependency is not offered. */
    private static OfferRead offeredByDependency(Map<String, DecisionPart> parts, AnswerRequest request) {
        var offered = new LinkedHashSet<String>();
        for (var entry : parts.entrySet()) {
            var part = entry.getValue();
            if (part.dependsOn() == null) {
                offered.add(entry.getKey());
            } else if (dependencyPart(parts, part.dependsOn().part()).isEmpty()) {
                return new OfferRead.NotOffered(Reason.DEPENDENCY_UNANSWERED,
                        "the dependency %s of %s is no part of the decision".formatted(part.dependsOn().part(),
                                entry.getKey()));
            } else if (dependencySatisfied(parts, request, part)) {
                offered.add(entry.getKey());
            } else if (request.parts().containsKey(entry.getKey())) {
                return new OfferRead.NotOffered(Reason.DEPENDENCY_UNANSWERED,
                        "the part %s waits on a part the answer leaves unsatisfied".formatted(entry.getKey()));
            }
        }
        return new OfferRead.Offered(offered);
    }

    private static boolean dependencySatisfied(Map<String, DecisionPart> parts, AnswerRequest request,
            DecisionPart part) {
        var dependency = dependencyPart(parts, part.dependsOn().part()).orElseThrow();
        var answer = request.parts().get(dependency);
        if (answer == null) {
            return false;
        }
        var chosen = answer.kind() == AnswerKind.DELEGATED ? delegatedChoice(parts.get(dependency)) : answer.branchKeys();
        return chosen.stream().anyMatch(part.dependsOn().options()::contains);
    }

    /** A delegation takes the part's recommendation as the answer (Model Work Specification, Own Words). */
    private static List<String> delegatedChoice(DecisionPart dependency) {
        return dependency.recommendation() == null ? List.of()
                : List.of(dependency.recommendation().branchKey());
    }

    /** The refusal of a supplied part the decision does not have or does not offer, or of an offered part left unanswered. */
    private static Optional<OfferRead.NotOffered> suppliedNotOffered(Map<String, DecisionPart> parts, Set<String> keys,
            Map<String, PartAnswer> supplied) {
        var unknown = supplied.keySet().stream().filter(key -> !parts.containsKey(key)).findFirst();
        if (unknown.isPresent()) {
            return Optional.of(new OfferRead.NotOffered(Reason.INVALID_ANSWER,
                    "the decision has no part %s".formatted(unknown.get())));
        }
        var notOffered = supplied.keySet().stream().filter(key -> !keys.contains(key)).findFirst();
        if (notOffered.isPresent()) {
            return Optional.of(new OfferRead.NotOffered(Reason.DEPENDENCY_UNANSWERED,
                    "the part %s is not offered by this answer".formatted(notOffered.get())));
        }
        return keys.stream().filter(key -> !supplied.containsKey(key)).findFirst()
                .map(key -> new OfferRead.NotOffered(Reason.INVALID_ANSWER,
                        "the answer leaves the offered part %s unanswered".formatted(key)));
    }

    private static Optional<String> dependencyPart(Map<String, DecisionPart> parts, String key) {
        return parts.keySet().stream()
                .filter(candidate -> candidate.equals(key) || key.equals(parts.get(candidate).partKey()))
                .findFirst();
    }

    /** @return why the answer does not fit the part; empty when it does */
    private static Optional<String> validate(DecisionPart part, PartAnswer answer, boolean noneFitsOffered) {
        if (answer.note() != null && !part.note()) {
            return violation(part, "the part allows no note");
        }
        if (answer.ownWords() != null && !part.ownWords()) {
            return violation(part, "the part allows no own words");
        }
        if (part.answerType() == AnswerType.VALUE && !answer.branchKeys().isEmpty()) {
            return violation(part, "a part of the answer type value takes a value and no option");
        }
        if (part.answerType() != AnswerType.VALUE && answer.value() != null) {
            return violation(part, "options rather than a value");
        }
        if (answer.value() != null) {
            var valueViolation = value(part, answer.value());
            if (valueViolation.isPresent()) {
                return valueViolation;
            }
        }
        return switch (answer.kind()) {
            case CHOSEN -> chosen(part, answer);
            case OWN_OPTION, DELEGATED, INTERPRETED -> interpreted(part, answer);
            case NONE_FITS -> noneFitsOffered ? Optional.empty() : violation(part, "the decision offers no none fits");
        };
    }

    private static Optional<String> ownOption(DecisionPart part) {
        if (!part.ownWords()) {
            return violation(part, "the part allows no own option");
        }
        return part.answerType() == AnswerType.VALUE
                ? violation(part, "a part of the answer type value takes no own option")
                : Optional.empty();
    }

    /** The confirmed interpretation is checked like the answer: its option exists, its own option is allowed. */
    private static Optional<String> interpreted(DecisionPart part, PartAnswer answer) {
        var interpretation = answer.interpretation();
        if (interpretation == null) {
            return violation(part, "an interpreted answer carries its interpretation");
        }
        var kind = switch (interpretation.result()) {
            case OPTION, OPTION_WITH_CONDITION -> AnswerKind.INTERPRETED;
            case OWN_OPTION -> AnswerKind.OWN_OPTION;
            case DELEGATION -> AnswerKind.DELEGATED;
        };
        if (kind != answer.kind()) {
            return violation(part, "an interpretation whose result matches the answer kind " + kind.wireName());
        }
        return switch (interpretation.result()) {
            case OPTION, OPTION_WITH_CONDITION -> {
                if (part.answerType() != AnswerType.ONE && part.answerType() != AnswerType.SEVERAL) {
                    yield violation(part, "an option part for an interpreted option");
                }
                if (answer.branchKeys().size() != 1) {
                    yield violation(part, "one interpreted option");
                }
                var key = answer.branchKeys().getFirst();
                yield part.offers(key) ? Optional.empty() : violation(part, "an offered option, not " + key);
            }
            case OWN_OPTION -> ownOption(part);
            case DELEGATION -> part.delegation() ? Optional.empty()
                    : violation(part, "the part allows no delegation");
        };
    }

    private static Optional<String> chosen(DecisionPart part, PartAnswer answer) {
        if (part.answerType() == AnswerType.VALUE) {
            if (answer.value() == null) {
                return violation(part, "a value");
            }
            return value(part, answer.value());
        }
        if (answer.value() != null) {
            return violation(part, "options rather than a value");
        }
        if (part.answerType() == AnswerType.ONE && answer.branchKeys().size() != 1) {
            return violation(part, "exactly one option");
        }
        if (answer.branchKeys().isEmpty() || answer.branchKeys().size() > part.options().size()) {
            return violation(part, "one or more offered options");
        }
        var unknown = answer.branchKeys().stream().filter(key -> !part.offers(key)).findFirst();
        if (unknown.isPresent()) {
            return violation(part, "an offered option, not " + unknown.get());
        }
        return Optional.empty();
    }

    private static Optional<String> value(DecisionPart part, AnswerValue value) {
        var schema = part.valueSchema();
        if (schema == null) {
            return violation(part, "a value of the part's schema");
        }
        return switch (schema) {
            case ValueSchema.Text(int maxLength) -> value instanceof AnswerValue.Text(var words)
                    && words.codePointCount(0, words.length()) <= maxLength ? Optional.empty()
                    : violation(part, "a text of at most %d characters".formatted(maxLength));
            case ValueSchema.IntegerRange(int minimum, int maximum) -> integer(value, minimum, maximum)
                    ? Optional.empty()
                    : violation(part, "an integer between %d and %d".formatted(minimum, maximum));
            case ValueSchema.ClosedKeys(var keys) -> value instanceof AnswerValue.Text(var words)
                    && keys.contains(words) ? Optional.empty() : violation(part, "a key of the closed list");
        };
    }

    private static boolean integer(AnswerValue value, int minimum, int maximum) {
        if (!(value instanceof AnswerValue.Numeric(BigDecimal number))) {
            return false;
        }
        try {
            var exact = number.intValueExact();
            return exact >= minimum && exact <= maximum;
        } catch (ArithmeticException _) {
            return false;
        }
    }

    private static Optional<String> violation(DecisionPart part, String expected) {
        var name = part.questionId() == null ? part.partKey() : part.questionId();
        return Optional.of("the answer of %s breaks the part: %s".formatted(name, expected));
    }

    private QuestionRecord answeredLine(AnswerRequest request, String questionId, PartAnswer partAnswer,
            String decisionId, @Nullable String amendmentId) {
        var answer = new Answer(partAnswer.kind(), partAnswer.branchKeys(), partAnswer.value(), partAnswer.ownWords(),
                partAnswer.note(), partAnswer.interpretation(), request.afterChat(), request.chat());
        var builder = QuestionRecord.builder()
                .event(QuestionEvent.ANSWERED)
                .questionId(questionId)
                .revision(request.revision())
                .decisionId(decisionId)
                .answer(answer)
                .channel(request.channel())
                .at(clock.instant());
        if (amendmentId != null) {
            builder.amendmentId(amendmentId);
        }
        if (request.channel() == QuestionChannel.WEB) {
            builder.deviceId(request.deviceId());
        }
        return builder.build();
    }

    private static AnswerOutcome fromStore(QuestionRefusal refusal) {
        if (refusal instanceof QuestionRefusal.Conflict(_, int currentRevision)) {
            return AnswerOutcome.conflict(currentRevision, refusal.code());
        }
        var reason = refusal instanceof QuestionRefusal.AlreadyAnswered(_) ? Reason.ALREADY_ANSWERED
                : Reason.UNREADABLE;
        return AnswerOutcome.refused(reason, refusal.code());
    }

    /** The parts of a decision, or why one of its envelopes is no part. */
    private sealed interface PartsRead {

        record PartsOk(Map<String, DecisionPart> parts) implements PartsRead {

            public PartsOk {
                parts = Collections.unmodifiableMap(new LinkedHashMap<>(parts));
            }
        }

        record PartsUnreadable(String reason) implements PartsRead {

            public PartsUnreadable {
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    /** The parts an answer offers, or the refusal of a part it does not offer. */
    private sealed interface OfferRead {

        record Offered(Set<String> keys) implements OfferRead {

            public Offered {
                keys = Set.copyOf(keys);
            }
        }

        record NotOffered(Reason reason, String detail) implements OfferRead {

            public NotOffered {
                Objects.requireNonNull(reason, "reason");
                Objects.requireNonNull(detail, "detail");
            }
        }
    }

    /** The validated answers of the offered parts, or the refusal of the first part that does not fit. */
    private sealed interface PartsAnswered {

        record Answered(Map<String, PartAnswer> answers) implements PartsAnswered {

            public Answered {
                answers = Collections.unmodifiableMap(new LinkedHashMap<>(answers));
            }
        }

        record Unanswered(AnswerOutcome refusal) implements PartsAnswered {

            public Unanswered {
                Objects.requireNonNull(refusal, "refusal");
            }
        }
    }
}
