/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecord.Reversibility;

/**
 * The hard-to-undo decisions of a plan, as the change map lists them (PM-WF-30): every decision of the plan that was
 * taken and whose reversibility is {@code costly} or {@code irreversible}, {@code irreversible} first, each with its
 * title, the option taken, who took it and its {@code pm://} URI.
 * <p>
 * The list is read from the two records that hold it, passed in as values: the question records of the plan carry the
 * decision with its title and reversibility on the first question of its set and the decision record each answered
 * part names; the decision-log records carry the option taken and the decider, a later correction replacing the
 * option. A decision no part of which is answered was not taken and is not listed. An answered part whose decision
 * record the log does not hold is still listed, with the option keys of its answer and no decider, so a hard-to-undo
 * decision is never dropped for a missing record. The list states what was decided and never that a change can be
 * undone: a {@code reversible} decision is not listed and nothing is said about it.
 *
 * @since 0.1
 */
@UtilityClass
public final class HardToUndo {

    /** The text of an option no record names. */
    public static final String OPTION_NOT_RECORDED = "not recorded";

    private static final Comparator<Entry> ORDER = Comparator
            .comparing((Entry entry) -> entry.reversibility() == Reversibility.IRREVERSIBLE ? 0 : 1)
            .thenComparing(Entry::uri);

    /**
     * One hard-to-undo decision.
     *
     * @param reversibility {@code costly} or {@code irreversible}
     * @param title         the title of the decision
     * @param optionTaken   the option taken, the options of several parts joined by {@code "; "}
     * @param decider       who took it; {@code null} when the decision log holds no record of it
     * @param uri           the {@code pm://} URI of the decision
     * @since 0.1
     */
    @Builder
    public record Entry(Reversibility reversibility, String title, String optionTaken,
    @Nullable DeciderKind decider, String uri) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the reversibility is {@code reversible}
         */
        public Entry {
            Objects.requireNonNull(reversibility, "reversibility");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(optionTaken, "optionTaken");
            Objects.requireNonNull(uri, "uri");
            if (reversibility == Reversibility.REVERSIBLE) {
                throw new IllegalArgumentException("A reversible decision is no hard-to-undo decision");
            }
        }
    }

    /**
     * @param planId      the plan
     * @param questions   the question records of the plan, in the order of the log
     * @param decisionLog the decision-log records of the plan, in the order of the log
     * @return the hard-to-undo decisions that were taken, {@code irreversible} first, then by their URI
     * @throws NullPointerException if an argument is {@code null}
     */
    public static List<Entry> of(String planId, List<QuestionRecord> questions, List<DecisionRecord> decisionLog) {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(questions, "questions");
        Objects.requireNonNull(decisionLog, "decisionLog");
        var decisions = new LinkedHashMap<String, QuestionRecord.Decision>();
        var setOfQuestion = new LinkedHashMap<String, String>();
        for (var line : questions) {
            if (line.event() == QuestionEvent.ASKED && line.questionSet() != null) {
                setOfQuestion.put(line.questionId(), line.questionSet());
            }
            if (line.decision() != null) {
                decisions.put(line.questionId(), line.decision());
            }
        }
        var entries = new ArrayList<Entry>();
        for (var decision : decisions.entrySet()) {
            var reversibility = decision.getValue().reversibility();
            if (reversibility == Reversibility.REVERSIBLE) {
                continue;
            }
            var taken = taken(decision.getKey(), setOfQuestion, questions, decisionLog);
            if (!taken.options().isEmpty()) {
                entries.add(new Entry(reversibility, decision.getValue().title(), String.join("; ", taken.options()),
                        taken.decider(), "pm://plan/%s/questions#%s".formatted(planId, decision.getKey())));
            }
        }
        entries.sort(ORDER);
        return List.copyOf(entries);
    }

    /** The options taken on the parts of one decision and the decider of its first answered part. */
    private record Taken(List<String> options, @Nullable DeciderKind decider) {
    }

    private static Taken taken(String firstQuestion, Map<String, String> setOfQuestion,
            List<QuestionRecord> questions, List<DecisionRecord> decisionLog) {
        var options = new ArrayList<String>();
        DeciderKind decider = null;
        var first = true;
        for (var line : questions) {
            var set = setOfQuestion.getOrDefault(line.questionId(), line.questionId());
            if (line.event() != QuestionEvent.ANSWERED || !firstQuestion.equals(set)) {
                continue;
            }
            var standing = standing(line.decisionId(), decisionLog);
            options.add(option(line, standing));
            if (first) {
                decider = standing.map(stands -> stands.decider().kind()).orElse(null);
                first = false;
            }
        }
        return new Taken(options, decider);
    }

    /**
     * The decision-log record whose choice stands for a decision id: the decided line, replaced by each later
     * corrected line that names a choice; empty when the log holds no decided line of that id.
     */
    private static Optional<DecisionRecord> standing(@Nullable String decisionId, List<DecisionRecord> decisionLog) {
        DecisionRecord standing = null;
        for (var line : decisionLog) {
            if (!line.decisionId().equals(decisionId)) {
                continue;
            }
            var decides = line.event() == DecisionRecord.Event.DECIDED && standing == null;
            var corrects = line.event() == DecisionRecord.Event.CORRECTED && standing != null
                    && line.choice() != null;
            if (decides || corrects) {
                standing = line;
            }
        }
        return Optional.ofNullable(standing);
    }

    /** The choice of the record that stands, else the option keys of the answer. */
    private static String option(QuestionRecord answered, Optional<DecisionRecord> standing) {
        var choice = standing.isPresent() ? standing.get().choice() : null;
        if (choice != null) {
            return choice;
        }
        var answer = answered.answer();
        if (answer == null || answer.branchKeys().isEmpty()) {
            return OPTION_NOT_RECORDED;
        }
        return String.join(", ", answer.branchKeys());
    }
}
