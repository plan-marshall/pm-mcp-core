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

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.role.corpus.ImportedItem;
import de.planmarshall.core.role.qualification.CalibrationCorpus;
import de.planmarshall.core.role.qualification.CalibrationHarness;
import de.planmarshall.core.role.qualification.ConstantBaseline;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.RoleConfig;
import de.planmarshall.core.role.qualification.DecisionCalibrationStore;
import de.planmarshall.core.role.qualification.DeclarationDigest;
import de.planmarshall.core.role.qualification.Scoring;
import de.planmarshall.core.role.qualification.TokenTotal;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.DecisionVote;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * The calibration run of a quorum declaration (Model Work § Quorum Calibration; Store Schemas § Decision Calibration
 * Record; ADR {@code workflow-decision/009}): the corpus items tagged {@code decision-kind:<kind>} with a counted
 * review status and a closed answer are offered to every listed role as one vote task in the role's form, through the
 * {@link CalibrationHarness} port (ADR {@code core-role/004}, {@code core-role/013}), and the decision rule of
 * {@link QuorumRule} applies with the declared score.
 * <p>
 * A run measures the graded items, the automatic share, the false automatic share (of the automatically decided items,
 * those whose agreed option is neither the target answer nor one of its accepted alternatives), the constant baseline
 * and, per item, its votes, its token split and its time, never a pass flag, and writes the record through
 * {@link DecisionCalibrationStore}. An unknown kind, an empty corpus and the kind {@code external_fact}, which is never
 * exported and never calibrated, are refused with their reason.
 *
 * @since 0.1
 */
@UtilityClass
public class QuorumCalibrationRun {

    /** The refusal of a declaration whose decision kind is not one of the closed set. */
    public static final String UNKNOWN_KIND = "unknown_kind";

    /** The refusal of a declaration whose kind has no counted closed item in the corpus. */
    public static final String EMPTY_CORPUS = "empty_corpus";

    /** The refusal of the kind {@code external_fact}, which is never exported and never calibrated. */
    public static final String EXTERNAL_FACT_NOT_CALIBRATED = "external_fact_not_calibrated";

    /** The tag prefix that classifies a corpus item by its decision kind. */
    public static final String DECISION_KIND_TAG = "decision-kind:";

    private static final String DECISION_KIND = "decisionKind";

    /**
     * One quorum declaration to calibrate: its decision kind, its listed role configurations in declared order and its
     * score.
     *
     * @param decisionKind the decision kind's wire name
     * @param roles        the listed roles in declared order, with their forms, qualification digests and effective
     *                     harness and model
     * @param score        the declared quorum score
     * @since 0.1
     */
    @Builder
    public record Declaration(String decisionKind, List<RoleConfig> roles, int score) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the decision kind is blank, the roles are not one to three distinct
         *                                  named roles, or the score lies outside its compiled bounds
         */
        public Declaration {
            Objects.requireNonNull(decisionKind, DECISION_KIND);
            if (decisionKind.isBlank()) {
                throw new IllegalArgumentException("'decisionKind' must not be blank");
            }
            roles = List.copyOf(Objects.requireNonNull(roles, "roles"));
            if (roles.isEmpty() || roles.size() > DeclarationBounds.MAX_QUORUM_ROLES) {
                throw new IllegalArgumentException("A declaration lists one to %d roles: %d"
                        .formatted(DeclarationBounds.MAX_QUORUM_ROLES, roles.size()));
            }
            var names = new HashSet<String>();
            for (var role : roles) {
                Objects.requireNonNull(role, "role");
                if (!names.add(role.role())) {
                    throw new IllegalArgumentException("The declaration lists the role twice: " + role.role());
                }
            }
            if (score < DeclarationBounds.MIN_QUORUM_SCORE || score > DeclarationBounds.MAX_QUORUM_SCORE) {
                throw new IllegalArgumentException("The score lies between %d and %d: %d".formatted(
                        DeclarationBounds.MIN_QUORUM_SCORE, DeclarationBounds.MAX_QUORUM_SCORE, score));
            }
        }

        /** @return the listed role names in declared order */
        public List<String> roleNames() {
            return roles.stream().map(RoleConfig::role).toList();
        }
    }

    /**
     * The result of calibrating one declaration.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Calibrated, Refused {

        /** @return the declaration's decision kind */
        String decisionKind();
    }

    /**
     * The declaration was calibrated and its record written through the store.
     *
     * @param calibration the written record
     * @since 0.1
     */
    public record Calibrated(DecisionCalibrationRecord calibration) implements Outcome {

        /** @throws NullPointerException if the record is {@code null} */
        public Calibrated {
            Objects.requireNonNull(calibration, "record");
        }

        @Override
        public String decisionKind() {
            return calibration.decisionKind().wireName();
        }
    }

    /**
     * The declaration was refused before a record was written.
     *
     * @param decisionKind the declaration's decision kind
     * @param reason       one of {@link #UNKNOWN_KIND}, {@link #EMPTY_CORPUS} or
     *                     {@link #EXTERNAL_FACT_NOT_CALIBRATED}
     * @param detail       what was found
     * @since 0.1
     */
    public record Refused(String decisionKind, String reason, String detail) implements Outcome {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Refused {
            Objects.requireNonNull(decisionKind, DECISION_KIND);
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * Builds a calibration declaration from a quorum declaration of the adjudication unit and its resolved listed
     * roles, reading every role's form, qualification digest and effective harness and model at the call.
     *
     * @param decisionKind the declaration's decision kind
     * @param quorum       the quorum declaration
     * @param listedRoles  the resolved listed roles, in declared order
     * @return the declaration; empty when a listed role is not resolved
     */
    public static Optional<Declaration> declaration(String decisionKind, DecisionDeclaration.Quorum quorum,
            List<QuorumAvailability.ListedRole> listedRoles) {
        Objects.requireNonNull(decisionKind, DECISION_KIND);
        Objects.requireNonNull(quorum, "quorum");
        Objects.requireNonNull(listedRoles, "listedRoles");
        var byName = new LinkedHashMap<String, RoleConfig>();
        for (var listed : listedRoles) {
            Objects.requireNonNull(listed, "listed role");
            var role = listed.role();
            byName.put(listed.name(), RoleConfig.builder().role(listed.name()).form(role.form())
                    .qualificationDigest(role.qualificationDigest()).harness(role.harness()).model(role.model())
                    .build());
        }
        var configs = new ArrayList<RoleConfig>(quorum.roles().size());
        for (var name : quorum.roles()) {
            var config = byName.get(name);
            if (config == null) {
                return Optional.empty();
            }
            configs.add(config);
        }
        return Optional.of(new Declaration(decisionKind, configs, quorum.score()));
    }

    /**
     * Calibrates one declaration and writes its record.
     *
     * @param declaration the declaration to calibrate
     * @param corpus      the corpus port
     * @param harness     the vote-task port
     * @param store       the project set's calibration store
     * @param clock       the clock the record's graded instant is taken from
     * @return the written record or the refusal
     */
    public static Outcome calibrate(Declaration declaration, CalibrationCorpus corpus, CalibrationHarness harness,
            DecisionCalibrationStore store, Clock clock) {
        Objects.requireNonNull(declaration, "declaration");
        Objects.requireNonNull(corpus, "corpus");
        Objects.requireNonNull(harness, "harness");
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(clock, "clock");
        try {
            var refusal = beforeCorpus(declaration);
            if (refusal.isPresent()) {
                return refusal.get();
            }
            var snapshot = Objects.requireNonNull(corpus.read(), "corpus snapshot");
            var items = countedItems(snapshot.items(), declaration.decisionKind());
            if (items.isEmpty()) {
                return emptyCorpus(declaration.decisionKind());
            }
            return calibrated(declaration, snapshot, items, harness, store, clock);
        } finally {
            harness.close();
        }
    }

    /**
     * Calibrates several declarations, one outcome each in the order given, writing one record per calibrated
     * declaration.
     *
     * @param declarations the declarations
     * @param corpus       the corpus port
     * @param harness      the vote-task port
     * @param store        the project set's calibration store
     * @param clock        the clock the records' graded instants are taken from
     * @return one outcome per declaration
     */
    public static List<Outcome> calibrate(List<Declaration> declarations, CalibrationCorpus corpus,
            CalibrationHarness harness, DecisionCalibrationStore store, Clock clock) {
        Objects.requireNonNull(declarations, "declarations");
        Objects.requireNonNull(corpus, "corpus");
        Objects.requireNonNull(harness, "harness");
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(clock, "clock");
        var outcomes = new ArrayList<Outcome>(declarations.size());
        CalibrationCorpus.Corpus snapshot = null;
        try {
            for (var declaration : declarations) {
                Objects.requireNonNull(declaration, "declaration");
                var refusal = beforeCorpus(declaration);
                if (refusal.isPresent()) {
                    outcomes.add(refusal.get());
                } else {
                    if (snapshot == null) {
                        snapshot = Objects.requireNonNull(corpus.read(), "corpus snapshot");
                    }
                    var items = countedItems(snapshot.items(), declaration.decisionKind());
                    if (items.isEmpty()) {
                        outcomes.add(emptyCorpus(declaration.decisionKind()));
                    } else {
                        outcomes.add(calibrated(declaration, snapshot, items, harness, store, clock));
                    }
                }
            }
        } finally {
            harness.close();
        }
        return List.copyOf(outcomes);
    }

    private static Optional<Refused> beforeCorpus(Declaration declaration) {
        var kindName = declaration.decisionKind();
        var kind = DecisionKind.fromWireName(kindName);
        if (kind.isEmpty()) {
            return Optional.of(new Refused(kindName, UNKNOWN_KIND, "not a decision kind: " + kindName));
        }
        if (kind.get() == DecisionKind.EXTERNAL_FACT) {
            return Optional.of(new Refused(kindName, EXTERNAL_FACT_NOT_CALIBRATED,
                    "external_fact is never exported and never calibrated"));
        }
        return Optional.empty();
    }

    private static Calibrated calibrated(Declaration declaration, CalibrationCorpus.Corpus snapshot,
            List<ImportedItem> items, CalibrationHarness harness, DecisionCalibrationStore store, Clock clock) {
        var kind = DecisionKind.fromWireName(declaration.decisionKind())
                .orElseThrow(() -> new IllegalArgumentException("not a decision kind: " + declaration.decisionKind()));
        var calibrationRecord = measure(declaration, kind, snapshot.revision(), items, harness, clock);
        store.write(calibrationRecord);
        return new Calibrated(calibrationRecord);
    }

    private static Refused emptyCorpus(String kindName) {
        return new Refused(kindName, EMPTY_CORPUS,
                "the corpus holds no counted closed item tagged " + DECISION_KIND_TAG + kindName);
    }

    private static List<ImportedItem> countedItems(List<ImportedItem> all, String kind) {
        var tag = DECISION_KIND_TAG + kind;
        var selected = new ArrayList<ImportedItem>();
        var seen = new HashSet<String>();
        for (var item : all) {
            Objects.requireNonNull(item, "item");
            if (isCounted(item, tag, seen)) {
                selected.add(item);
            }
        }
        return List.copyOf(selected);
    }

    private static boolean isCounted(ImportedItem item, String tag, HashSet<String> seen) {
        if (!seen.add(item.id())) {
            return false;
        }
        var status = item.review().status();
        if (status != ImportedItem.ReviewStatus.DRAFT && status != ImportedItem.ReviewStatus.CONFIRMED) {
            return false;
        }
        return item.tags().contains(tag) && item.grading().method().isClosed() && item.input().choices() != null;
    }

    private static DecisionCalibrationRecord measure(Declaration declaration, DecisionKind kind, String revision,
            List<ImportedItem> items, CalibrationHarness harness, Clock clock) {
        var answers = collectAnswers(declaration, items, harness);
        var records = measureItems(declaration, kind, items, answers);
        var decidedCount = (int) records.stream().filter(DecisionCalibrationRecord.Item::decided).count();
        var falseCount = (int) records.stream().filter(DecisionCalibrationRecord.Item::falseAuto).count();
        var autoShare = ConstantBaseline.percent(decidedCount, items.size());
        var falseAutoShare = decidedCount == 0 ? BigDecimal.ZERO
                : ConstantBaseline.percent(falseCount, decidedCount);
        return DecisionCalibrationRecord.builder().decisionKind(kind)
                .declarationDigest(DeclarationDigest.of(kind, declaration.roles(), declaration.score()))
                .declaration(new DecisionCalibrationRecord.Declaration(declaration.roleNames(), declaration.score()))
                .roles(declaration.roles()).corpusRevision(revision).itemsGraded(items.size()).autoShare(autoShare)
                .falseAutoShare(falseAutoShare).constantBaseline(constantBaseline(items))
                .gradedAt(clock.instant()).items(records).build();
    }

    private static Map<String, List<SubmittedVote>> collectAnswers(Declaration declaration, List<ImportedItem> items,
            CalibrationHarness harness) {
        var answers = new LinkedHashMap<String, List<SubmittedVote>>();
        for (var role : declaration.roles()) {
            var perRole = new ArrayList<SubmittedVote>(items.size());
            for (var item : items) {
                var offered = new CalibrationHarness.Offered(role.role(), item, role.form());
                perRole.add(submitted(harness.answer(offered), item));
            }
            answers.put(role.role(), List.copyOf(perRole));
        }
        return answers;
    }

    private static List<DecisionCalibrationRecord.Item> measureItems(Declaration declaration, DecisionKind kind,
            List<ImportedItem> items, Map<String, List<SubmittedVote>> answers) {
        var records = new ArrayList<DecisionCalibrationRecord.Item>(items.size());
        for (var index = 0; index < items.size(); index++) {
            records.add(measureItem(declaration, kind, items.get(index), index, answers));
        }
        return records;
    }

    private static DecisionCalibrationRecord.Item measureItem(Declaration declaration, DecisionKind kind,
            ImportedItem item, int index, Map<String, List<SubmittedVote>> answers) {
        var choices = corpusChoices(item);
        var itemAnswers = declaration.roles().stream().map(role -> answers.get(role.role()).get(index)).toList();
        var total = itemAnswers.stream().flatMap(answer -> answer.totalTokens().stream())
                .reduce(TokenTotal::plus).orElse(null);
        var duration = itemAnswers.stream().flatMap(answer -> answer.durationMs().stream())
                .reduce(Long::sum).orElse(null);
        var votes = new ArrayList<DecisionCalibrationRecord.Vote>(declaration.roles().size());
        var ballots = new ArrayList<QuorumRule.Ballot>(declaration.roles().size());
        for (var roleIndex = 0; roleIndex < declaration.roles().size(); roleIndex++) {
            var role = declaration.roles().get(roleIndex);
            var answer = itemAnswers.get(roleIndex).submitted();
            if (answer.isEmpty()) {
                votes.add(new DecisionCalibrationRecord.Vote(role.role(), null, null));
            } else {
                var vote = answer.get();
                votes.add(new DecisionCalibrationRecord.Vote(role.role(), vote.choice(), vote.confidence()));
                ballots.add(ballot(role, vote, branchKey(choices, vote.choice())));
            }
        }
        var outcome = QuorumRule.decide(List.of(questionVote(declaration, kind, item, ballots, choices)), null);
        var decided = outcome instanceof QuorumRule.Decided;
        String agreedOption = null;
        if (decided) {
            var result = ((QuorumRule.Decided) outcome).questions().getFirst();
            agreedOption = choiceText(choices,
                    Objects.requireNonNull(result.agreedChoice(), "agreed choice").text());
        }
        var falseAuto = decided && !right(item, agreedOption);
        return DecisionCalibrationRecord.Item.builder().itemId(item.id()).votes(votes).decided(decided)
                .agreedOption(agreedOption).falseAuto(falseAuto)
                .totalTokens(total == null ? TokenTotal.unmeasured() : total).durationMs(duration).build();
    }

    private static List<CorpusChoice> corpusChoices(ImportedItem item) {
        var choices = Objects.requireNonNull(item.input().choices(), "choices");
        var mapped = new ArrayList<CorpusChoice>(choices.size());
        for (var index = 0; index < choices.size(); index++) {
            mapped.add(new CorpusChoice("o" + index, choices.get(index)));
        }
        return List.copyOf(mapped);
    }

    private static String branchKey(List<CorpusChoice> choices, String choice) {
        return choices.stream().filter(entry -> entry.choice().equals(choice)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("The item does not offer " + choice)).key();
    }

    private static String choiceText(List<CorpusChoice> choices, String key) {
        return choices.stream().filter(entry -> entry.key().equals(key)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown option key " + key)).choice();
    }

    private static SubmittedVote submitted(Optional<CalibrationHarness.Result> result, ImportedItem item) {
        if (result.isEmpty() || !(result.get() instanceof CalibrationHarness.Submitted submitted)) {
            return new SubmittedVote(Optional.empty(), Optional.empty(), Optional.empty());
        }
        var totalTokens = Optional.of(submitted.totalTokens());
        var durationMs = Optional.of(submitted.durationMs());
        var choices = item.input().choices();
        if (choices == null || !choices.contains(submitted.choice())) {
            return new SubmittedVote(Optional.empty(), totalTokens, durationMs);
        }
        return new SubmittedVote(Optional.of(submitted), totalTokens, durationMs);
    }

    private static QuorumRule.Ballot ballot(RoleConfig role, CalibrationHarness.Submitted vote, String optionKey) {
        return QuorumRule.Ballot.builder().role(role.role()).asker(false).harness(role.harness()).model(role.model())
                .queueTaskId("qt-0000000000000000").taskOutcome(DecisionVote.Outcome.SUBMITTED).revision(1)
                .choice(new QuorumRule.Option(optionKey)).confidence(vote.confidence()).rationale(null).build();
    }

    private static QuorumRule.QuestionVote questionVote(Declaration declaration, DecisionKind kind, ImportedItem item,
            List<QuorumRule.Ballot> ballots, List<CorpusChoice> choices) {
        var options = new ArrayList<DecisionPart.PartOption>();
        for (var index = 0; index < choices.size(); index++) {
            var entry = choices.get(index);
            options.add(new DecisionPart.PartOption(entry.key(), "Option " + (index + 1),
                    "The trade-off of a calibration option",
                    "What follows from choosing this calibration option"));
        }
        var part = DecisionPart.builder().questionId(item.id()).questionText(questionText(item))
                .decisionKind(kind).answerType(DecisionPart.AnswerType.ONE).options(options).recommendation(null)
                .ownWords(false).note(false).delegation(false).build();
        return QuorumRule.QuestionVote.builder().questionId(item.id()).part(part).score(declaration.score())
                .revision(1).listedRoles(declaration.roleNames()).ballots(ballots).build();
    }

    private static String questionText(ImportedItem item) {
        var question = Objects.requireNonNull(item.input().question(), "question");
        var length = question.codePointCount(0, question.length());
        if (length >= 10 && length <= 500) {
            return question;
        }
        return "Which option fits this calibration item?";
    }

    private static boolean right(ImportedItem item, String agreedOption) {
        return Scoring.closed(item, agreedOption).judgedRight();
    }

    private static BigDecimal constantBaseline(List<ImportedItem> items) {
        var references = new HashMap<String, Integer>();
        for (var item : items) {
            if (item.grading().method() == ImportedItem.GradingMethod.EXACT_CHOICE
                    && item.target().answer() != null) {
                references.merge(item.target().answer(), 1, Integer::sum);
            }
        }
        if (references.isEmpty()) {
            return BigDecimal.ZERO;
        }
        var largest = references.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        return ConstantBaseline.percent(largest, items.size());
    }

    private record SubmittedVote(Optional<CalibrationHarness.Submitted> submitted, Optional<TokenTotal> totalTokens,
            Optional<Long> durationMs) {
    }

    private record CorpusChoice(String key, String choice) {
    }
}
