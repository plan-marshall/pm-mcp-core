/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.model;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.corpus.ImportResult;
import de.planmarshall.core.role.corpus.ImportedItem;
import de.planmarshall.core.role.qualification.Checkout;
import de.planmarshall.core.role.qualification.ClosingReason;
import de.planmarshall.core.role.qualification.ConstantBaseline;
import de.planmarshall.core.role.qualification.Grade;
import de.planmarshall.core.role.qualification.GradedConfiguration;
import de.planmarshall.core.role.qualification.GradingConsent;
import de.planmarshall.core.role.qualification.GradingHarness;
import de.planmarshall.core.role.qualification.GradingOffer;
import de.planmarshall.core.role.qualification.GradingOutcome;
import de.planmarshall.core.role.qualification.GradingPlan;
import de.planmarshall.core.role.qualification.JudgeCheck;
import de.planmarshall.core.role.qualification.JudgeChecks;
import de.planmarshall.core.role.qualification.JudgeInstrumentCheck;
import de.planmarshall.core.role.qualification.JudgeScorer;
import de.planmarshall.core.role.qualification.QualificationRecord;
import de.planmarshall.core.role.qualification.QualificationRecordStore;
import de.planmarshall.core.role.qualification.RoleTopics;
import de.planmarshall.core.role.qualification.Scoring;
import de.planmarshall.core.role.qualification.TokenTotal;
import de.planmarshall.core.role.qualification.Topic;
import de.planmarshall.workflow.log.WorkflowLogMessages.WARN;
import org.jspecify.annotations.Nullable;

/**
 * The grading run of one role's configuration (Model Work § Grading; § Judge Instrument Check; § Corpus Sources).
 * <p>
 * A run starts only on the operator's consent, and never on a failed corpus import. It validates the judge as an
 * instrument first — running the check when no current record is bound to the judge's qualification digest and the
 * corpus revision, and recording its result in the record — and refuses {@code scorer_not_independent} when the judge
 * runs the graded model or a declared sibling. While the corpus holds a {@code judge/} item the check gates the
 * grading: a check that failed, and one without a verdict, refuse it with {@code judge_unfit}; a stored check is not
 * measured again (the caller runs it again and stores it), while a measured check without a verdict is not stored, so
 * the next grading measures again. A grading whose corpus holds no {@code judge/} item records no result at all.
 * Every item of the role's topics is then offered to the graded configuration in the fresh form and, unless the role is
 * a {@code zero_tool} role, in the warm form; the screener's items are offered as often as its profile says, each in its
 * own worker.
 * <p>
 * A closed answer is scored deterministically; a rubric answer goes to a task of the judge role. An item task that closes
 * without an answer is scored {@code 0} when the reason is the model's and left ungraded when it is the runtime's, and a
 * lost judge task leaves the item ungraded. The next run reuses every graded item of the same digest and corpus revision
 * and re-grades only the ungraded ones — a recorded answer by a new judge task, an ungraded item by a new offer. The run
 * closes its harness once its forms are graded, so the last warm worker and its checkout do not outlive it.
 * <p>
 * The record is written to the role set the store names; it holds measurements, never a pass flag.
 *
 * @since 0.1
 */
public final class RoleGrader {

    private static final CuiLogger LOGGER = new CuiLogger(RoleGrader.class);

    private final GradingHarness harness;
    private final JudgeScorer scorer;
    private final QualificationRecordStore records;
    private final JudgeChecks judgeChecks;
    private final JudgeInstrumentCheck instrumentCheck;
    private final Clock clock;

    /**
     * @param harness     the task surface of the graded configuration
     * @param scorer      the task surface of the judge
     * @param records     the role set's qualification records; a run writes the project set's record through it
     * @param judgeChecks the project set's judge check record
     * @param clock       the clock the record's timestamps are taken from
     */
    public RoleGrader(GradingHarness harness, JudgeScorer scorer, QualificationRecordStore records,
            JudgeChecks judgeChecks, Clock clock) {
        this.harness = Objects.requireNonNull(harness, "harness");
        this.scorer = Objects.requireNonNull(scorer, "scorer");
        this.records = Objects.requireNonNull(records, "records");
        this.judgeChecks = Objects.requireNonNull(judgeChecks, "judgeChecks");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.instrumentCheck = new JudgeInstrumentCheck(scorer, clock);
    }

    /**
     * @param plan a grading plan
     * @return the offer the operator consents to, with the expected tokens
     */
    public GradingOffer offer(GradingPlan plan) {
        return GradingOffer.of(plan);
    }

    /**
     * @param plan    a grading plan
     * @param consent the operator's answer to the offer
     * @return the record the grading wrote, the decline, or the reason it was refused
     */
    public GradingOutcome grade(GradingPlan plan, GradingConsent consent) {
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(consent, "consent");
        if (consent == GradingConsent.DECLINED) {
            return new GradingOutcome.Declined(true);
        }
        var role = plan.role();
        var name = role.artifact().name();
        if (plan.importResult().verdict() == ImportResult.Verdict.FAILED) {
            return refused(GradingOutcome.Refused.CORPUS_IMPORT_FAILED,
                    "the import failed" + missed(plan));
        }
        if (!plan.judge().independentOf(role)) {
            return refused(GradingOutcome.Refused.SCORER_NOT_INDEPENDENT,
                    "the judge runs the graded model or its sibling");
        }
        var topics = RoleTopics.of(name, role.roleClass(), plan.items());
        if (topics.isEmpty()) {
            return refused(GradingOutcome.Refused.NO_TOPICS, "the corpus holds no item for the role");
        }
        var judgeCheck = judgeCheck(plan);
        QualificationRecord.@Nullable JudgeCheckResult judgeCheckResult;
        switch (judgeCheck) {
            case JudgeCheckOutcome.Checked(var result) -> judgeCheckResult = result;
            case JudgeCheckOutcome.Unfit(var detail) -> {
                return refused(GradingOutcome.Refused.JUDGE_UNFIT, detail);
            }
        }
        var runs = GradingOffer.runs(plan);
        // pm-core boundary: GradingPlan.previous() is nullable and filtered here, once
        var recorded = plan.previous();
        var previous = recorded != null && recorded.qualificationDigest().equals(role.qualificationDigest())
                && recorded.corpusRevision().equals(plan.corpusRevision()) ? recorded : null;
        var results = new ArrayList<QualificationRecord.ItemResult>();
        var forms = new EnumMap<RoleForm, QualificationRecord.FormResult>(RoleForm.class);
        try {
            for (var form : forms(plan)) {
                var formResults = gradeForm(plan, topics, form, previous, runs);
                var formResult = formResult(plan, topics, formResults);
                if (formResult.isEmpty()) {
                    return refused(GradingOutcome.Refused.NO_GRADED_ITEMS,
                            "no counted item of the role's topics could be graded in the %s form"
                                    .formatted(form.wireName()));
                }
                forms.put(form, formResult.get());
                results.addAll(formResults);
            }
        } finally {
            // The warm worker the run still holds is ended with the run, so no worker of it outlives the grading. The
            // close is the harness port's; an implementation that throws is reported and never replaces the grading
            // outcome the run is about to write (Model Work § Grading; ADR core-role/009).
            closeHarness();
        }
        var entry = QualificationRecord.builder().role(name).qualificationDigest(role.qualificationDigest())
                .configuration(GradedConfiguration.of(role)).corpusRevision(plan.corpusRevision())
                .missedSources(missedSources(plan)).forms(forms).warmFreshGap(warmFreshGap(forms).orElse(null))
                .judgeCheck(judgeCheckResult)
                .ungraded(ungraded(results)).gradedAt(clock.instant()).items(results).build();
        records.write(entry);
        return new GradingOutcome.Graded(entry);
    }

    private List<RoleForm> forms(GradingPlan plan) {
        return plan.role().zeroTool() ? List.of(RoleForm.FRESH) : List.of(RoleForm.FRESH, RoleForm.WARM);
    }

    /**
     * Ends the workers the run still holds. The close is the harness port's, so a {@code RuntimeException} from an
     * implementation is reported (PM_WORKFLOW-102) and never replaces the outcome the run is about to write (Model Work
     * § Grading); an {@code Error} is not caught.
     */
    @SuppressWarnings("java:S1181") // the harness port may throw RuntimeException; a failed close must not replace the outcome (Model Work § Grading)
    private void closeHarness() {
        try {
            harness.close();
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException failure) {
            LOGGER.warn(failure, WARN.GRADING_HARNESS_CLOSE_FAILED, failure.getMessage());
        }
    }

    /**
     * Runs or reads the judge instrument check and decides what it does to the grading. While the corpus holds a
     * {@code judge/} item the check gates the grading: a check that does not pass — one that failed, and one without a
     * verdict (an answer left unscored) — refuses it. A stored check refuses without being measured again, and the
     * grading never runs such a check again; the caller runs the check again and stores it. Only a record that is
     * absent, or stale for this judge and corpus revision, is measured by the grading. A measured check that carries a
     * verdict is stored and decides; one without a verdict refuses the grading and is not stored, so the next grading
     * measures again — one measurement per attempt, never two inside one. A record the check did not run (the corpus
     * holds no {@code judge/} item) is a result of {@code null}, whatever a stored record holds.
     *
     * @param plan a grading plan
     * @return the result the record carries, or the refusal of the grading
     */
    private JudgeCheckOutcome judgeCheck(GradingPlan plan) {
        if (plan.judge().items().isEmpty()) {
            // The corpus holds no judge item: no check can run, so no result is recorded, whatever a stored record holds.
            return new JudgeCheckOutcome.Checked(null);
        }
        var judge = plan.judge().role();
        var digest = judge.qualificationDigest();
        var stored = judgeChecks.lookup().orElse(null);
        if (stored != null && stored.current(digest, plan.corpusRevision())) {
            return JudgeCheck.Verdict.of(stored, digest, plan.corpusRevision()).passes()
                    ? new JudgeCheckOutcome.Checked(QualificationRecord.JudgeCheckResult.PASSED)
                    : unfit(stored);
        }
        var checkRecord = instrumentCheck.run(judge, plan.judge().items(), plan.corpusRevision());
        var verdict = JudgeCheck.Verdict.of(checkRecord, digest, plan.corpusRevision());
        if (!checkRecord.hasVerdict()) {
            // A freshly measured check without a verdict is refused and never stored: the next attempt measures again.
            return unfit(checkRecord);
        }
        judgeChecks.write(checkRecord);
        return verdict.passes()
                ? new JudgeCheckOutcome.Checked(QualificationRecord.JudgeCheckResult.PASSED)
                : unfit(checkRecord);
    }

    /**
     * @param check the check that refuses the grading
     * @return the refusal, its detail naming whether the check failed or has no verdict
     */
    private static JudgeCheckOutcome unfit(JudgeCheck.Record check) {
        return new JudgeCheckOutcome.Unfit(check.hasVerdict()
                ? "the judge check failed: oracle %s, blind %s, constant baseline %s".formatted(
                check.oracleAccuracy().toPlainString(), check.blindAccuracy().toPlainString(),
                check.constantBaseline().toPlainString())
                : "the judge check has no verdict: %d answer(s) left unscored".formatted(check.unscored()));
    }

    /**
     * What the judge instrument check does to a grading: the result the record carries, or the refusal of the grading.
     */
    private sealed interface JudgeCheckOutcome {

        /**
         * @param result the result the record carries; {@code null} where no check ran
         */
        record Checked(QualificationRecord.@Nullable JudgeCheckResult result) implements JudgeCheckOutcome {
        }

        /**
         * @param detail what the check found, named in the refusal
         */
        record Unfit(String detail) implements JudgeCheckOutcome {

            /** @throws NullPointerException if the detail is {@code null} */
            public Unfit {
                Objects.requireNonNull(detail, "detail");
            }
        }
    }

    private List<QualificationRecord.ItemResult> gradeForm(GradingPlan plan, RoleTopics topics, RoleForm form,
            @Nullable QualificationRecord previous, int runs) {
        var results = new ArrayList<QualificationRecord.ItemResult>();
        for (var topic : topics.topics()) {
            for (var item : RoleTopics.items(plan.items(), topic, plan.role().artifact().name())) {
                var checkout = checkout(plan, item);
                var reused = reused(previous, item, form, checkout);
                results.addAll(reused);
                for (var run = reused.size() + 1; run <= runs; run++) {
                    results.add(offer(item, form, checkout, run));
                }
            }
        }
        return results;
    }

    /** @return the results of the previous record that still stand for this item; empty without a previous record */
    private List<QualificationRecord.ItemResult> reused(@Nullable QualificationRecord previous, ImportedItem item,
            RoleForm form, Checkout checkout) {
        return previous != null ? reuse(previous, item, form, checkout) : List.of();
    }

    private QualificationRecord.ItemResult offer(ImportedItem item, RoleForm form, Checkout checkout, int run) {
        var answered = harness.answer(new GradingHarness.Offered(item, form, checkout, run));
        if (answered.isEmpty()) {
            return ungraded(item, form, checkout);
        }
        if (answered.get() instanceof GradingHarness.Result.Closed(ClosingReason reason)) {
            if (!reason.modelReason()) {
                // A runtime reason measured nothing about the configuration: the item stays ungraded.
                return ungraded(item, form, checkout);
            }
            // A reason of the model is the configuration's own failure: the item is scored 0 and counted as not agreeing,
            // and the next run reuses that score instead of offering the item again (PM-WATCH-DISP-77).
            return QualificationRecord.ItemResult.builder().itemId(item.id()).form(form).checkout(checkout)
                    .answer(JsonNode.nullValue()).score(Grade.of(false)).totalTokens(TokenTotal.unmeasured()).build();
        }
        var answer = ((GradingHarness.Result.Submitted) answered.get()).answer();
        if (!Scoring.judged(item)) {
            return QualificationRecord.ItemResult.builder().itemId(item.id()).form(form).checkout(checkout)
                    .answer(JsonNode.string(answer.answer())).score(Scoring.closed(item, answer.answer()))
                    .totalTokens(answer.totalTokens()).durationMs(answer.durationMs()).build();
        }
        var judged = scorer.score(prompt(item, answer.answer()));
        var grade = judged.map(score -> Grade.scored(score.score())).orElseGet(Grade::ungraded);
        var tokens = judged.map(score -> answer.totalTokens().plus(score.totalTokens()))
                .orElse(answer.totalTokens());
        var duration = judged.map(score -> answer.durationMs() + score.durationMs())
                .orElse(answer.durationMs());
        return QualificationRecord.ItemResult.builder()
                .itemId(item.id())
                .form(form)
                .checkout(checkout)
                .answer(JsonNode.string(answer.answer()))
                .score(grade)
                .totalTokens(tokens)
                .durationMs(duration)
                .build();
    }

    /**
     * Reuses the graded runs of an item and re-grades only an ungraded one: an answer that was recorded goes back to the
     * judge, and an item that has no answer is offered again.
     */
    private List<QualificationRecord.ItemResult> reuse(QualificationRecord previous, ImportedItem item, RoleForm form,
            Checkout checkout) {
        var prior = previous.items().stream()
                .filter(result -> result.itemId().equals(item.id()) && result.form() == form)
                .toList();
        if (prior.isEmpty()) {
            return List.of();
        }
        var reused = new ArrayList<QualificationRecord.ItemResult>();
        for (var result : prior) {
            var reGraded = reGrade(item, form, checkout, result);
            if (reGraded.isEmpty()) {
                return List.of();
            }
            reused.add(reGraded.get());
        }
        return reused;
    }

    /**
     * @return the reused or re-graded run; empty when the run has no answer and must be offered again
     */
    private Optional<QualificationRecord.ItemResult> reGrade(ImportedItem item, RoleForm form, Checkout checkout,
            QualificationRecord.ItemResult result) {
        if (!result.score().isUngraded()) {
            return Optional.of(result);
        }
        var text = result.answer().text().orElse(null);
        if (text == null) {
            return Optional.empty();
        }
        var judged = Scoring.judged(item) ? scorer.score(prompt(item, text)) : Optional.<JudgeScorer.JudgeScore>empty();
        if (judged.isEmpty()) {
            return Optional.of(Scoring.judged(item)
                    ? result
                    : QualificationRecord.ItemResult.builder().itemId(item.id()).form(form).checkout(checkout)
                    .answer(result.answer()).score(Scoring.closed(item, text))
                    .totalTokens(result.totalTokens()).durationMs(result.durationMs()).build());
        }
        return Optional.of(QualificationRecord.ItemResult.builder().itemId(item.id()).form(form).checkout(checkout)
                .answer(result.answer()).score(Grade.scored(judged.get().score()))
                .totalTokens(result.totalTokens().plus(judged.get().totalTokens()))
                .durationMs(result.durationMs()).build());
    }

    private Optional<QualificationRecord.FormResult> formResult(GradingPlan plan, RoleTopics topics,
            List<QualificationRecord.ItemResult> results) {
        var byId = new HashMap<String, ImportedItem>();
        for (var item : plan.items()) {
            byId.put(item.id(), item);
        }
        var measured = new EnumMap<Topic, QualificationRecord.TopicResult>(Topic.class);
        var graded = 0;
        @Nullable TokenTotal tokens = null;
        long duration = 0;
        for (var topic : topics.topics()) {
            var topicItems = RoleTopics.items(plan.items(), topic, plan.role().artifact().name());
            var ids = new HashSet<String>();
            topicItems.forEach(item -> ids.add(item.id()));
            var topicResults = results.stream().filter(result -> ids.contains(result.itemId())).toList();
            var gradedResults = topicResults.stream().filter(result -> !result.score().isUngraded()).toList();
            if (gradedResults.isEmpty()) {
                continue;
            }
            var right = gradedResults.stream().filter(result -> right(byId.get(result.itemId()), result)).count();
            measured.put(topic, new QualificationRecord.TopicResult(
                    ConstantBaseline.percent((int) right, gradedResults.size()),
                    ConstantBaseline.of(topicItems, gradedResults), gradedResults.size()));
            graded += gradedResults.size();
        }
        if (measured.isEmpty()) {
            return Optional.empty();
        }
        for (var result : results) {
            tokens = tokens == null ? result.totalTokens() : tokens.plus(result.totalTokens());
            if (result.durationMs() != null) {
                duration += result.durationMs();
            }
        }
        var totalTokens = tokens == null || !tokens.measured() || tokens.tokens() == 0
                ? TokenTotal.unmeasured()
                : tokens;
        return Optional.of(QualificationRecord.FormResult.builder().topics(measured).items(graded)
                .totalTokens(totalTokens).durationMs(duration).build());
    }

    private static boolean right(@Nullable ImportedItem item, QualificationRecord.ItemResult result) {
        if (item == null || result.score().isUngraded() || result.answer().isNull()) {
            // An item without an answer is never right, whatever the item's own pass threshold says.
            return false;
        }
        return Scoring.judged(item) ? Scoring.right(item, result.score().score()) : result.score().judgedRight();
    }

    private static Optional<BigDecimal> warmFreshGap(Map<RoleForm, QualificationRecord.FormResult> forms) {
        var fresh = forms.get(RoleForm.FRESH);
        var warm = forms.get(RoleForm.WARM);
        if (fresh == null || warm == null) {
            return Optional.empty();
        }
        @Nullable BigDecimal gap = null;
        for (var entry : fresh.topics().entrySet()) {
            var warmTopic = warm.topics().get(entry.getKey());
            var warmAgreement = warmTopic == null ? BigDecimal.ZERO : warmTopic.agreement();
            var measured = entry.getValue().agreement().subtract(warmAgreement);
            gap = gap == null || measured.compareTo(gap) > 0 ? measured : gap;
        }
        if (gap == null) {
            return Optional.of(BigDecimal.ZERO);
        }
        return Optional.of(gap.stripTrailingZeros().scale() < 0 ? gap.setScale(0) : gap.stripTrailingZeros());
    }

    private static int ungraded(List<QualificationRecord.ItemResult> results) {
        return (int) results.stream().filter(result -> result.score().isUngraded()).count();
    }

    /**
     * @param item     the item
     * @param form     the form it was offered in
     * @param checkout where it ran
     * @return the ungraded result of an item the harness did not answer
     */
    private static QualificationRecord.ItemResult ungraded(ImportedItem item, RoleForm form, Checkout checkout) {
        return QualificationRecord.ItemResult.builder().itemId(item.id()).form(form).checkout(checkout)
                .answer(JsonNode.nullValue()).score(Grade.ungraded()).totalTokens(TokenTotal.unmeasured()).build();
    }

    private static Checkout checkout(GradingPlan plan, ImportedItem item) {
        var origin = item.provenance().origin();
        if (plan.projectRepository().equals(origin.repository())
                && plan.checkouts().present(origin.commit())) {
            return Checkout.ITEM_COMMIT;
        }
        return Checkout.CURRENT;
    }

    private static JudgeScorer.JudgePrompt prompt(ImportedItem item, String answer) {
        var reference = item.target().answer() != null
                ? item.target().answer()
                : String.join("\n", item.target().items().stream().map(ImportedItem.RubricItem::description).toList());
        return JudgeScorer.JudgePrompt.builder()
                .itemId(item.id())
                .question(item.input().question())
                .facts(item.input().facts())
                .reference(reference)
                .answer(answer)
                .build();
    }

    private static List<String> missedSources(GradingPlan plan) {
        return plan.importResult().missed().stream().map(ImportResult.MissedSource::name).toList();
    }

    private static String missed(GradingPlan plan) {
        var missed = missedSources(plan);
        return missed.isEmpty() ? "" : ": " + String.join(", ", missed);
    }

    private static GradingOutcome.Refused refused(String reason, String detail) {
        return new GradingOutcome.Refused(reason, detail);
    }
}
