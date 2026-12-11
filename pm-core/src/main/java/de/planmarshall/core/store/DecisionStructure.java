/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecisionPart.Recommendation;

/**
 * The decision as the operator meets it (Model Work Specification, The Decision Structure): its address, its revision,
 * the title, header, description, evidence and reversibility of the decision, what it blocks as it was derived for this
 * read, and per part the option keys with the support they got from the quorum's votes.
 * <p>
 * The type is a read model: nothing of it is stored. The revision is the current one of the log, what the decision
 * blocks is derived by the caller from the scope's runnable work ({@link DecisionBlocks#derive}), and the support is
 * derived here from the votes of the adjudication's decision-log record ({@link DecisionSupport}). The decision itself
 * (title and the rest) is the first question's, which is the only line that carries it.
 *
 * @param address  the decision's address, {@code <scope_id>/<question_id>}
 * @param revision the current revision of the decision, from 1
 * @param decision the title, header, description, evidence and reversibility of the decision
 * @param blocks   what the decision blocks, as derived for this read
 * @param parts    the parts of the decision, in the order of the log
 * @since 0.1
 */
@Builder
public record DecisionStructure(DecisionAddress address, int revision, QuestionRecord.Decision decision,
DecisionBlocks blocks, List<PartStructure> parts) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the revision is less than 1
     */
    public DecisionStructure {
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(blocks, "blocks");
        parts = List.copyOf(parts);
        if (revision < 1) {
            throw new IllegalArgumentException("A revision counts from 1: " + revision);
        }
    }

    /**
     * One part of the decision with the support its options got.
     *
     * @param questionId     the part's question id
     * @param optionKeys     the option keys of the part, in the order it offers them
     * @param support        the support per option, in the order of the option keys
     * @param recommendation the part's recommendation; {@code null} if it carries none
     * @since 0.1
     */
    @Builder
    public record PartStructure(String questionId, List<String> optionKeys, List<OptionSupport> support,
    @Nullable Recommendation recommendation) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public PartStructure {
            Objects.requireNonNull(questionId, "questionId");
            optionKeys = List.copyOf(optionKeys);
            support = List.copyOf(support);
        }
    }

    /**
     * Reads the decision a set of question-log lines holds.
     *
     * @param address the decision's address
     * @param lines   the lines of the decision's log
     * @param blocks  what the decision blocks, derived by the caller
     * @param votes   the votes per question id, from the adjudication's decision-log record; a question absent from it
     *                has no votes
     * @return the structure; empty when the log does not hold the asked line of the decision's first question
     */
    public static Optional<DecisionStructure> read(DecisionAddress address, List<QuestionRecord> lines,
            DecisionBlocks blocks, Map<String, List<DecisionVote>> votes) {
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(votes, "votes");
        var questions = questionsOf(lines, address);
        var decision = decisionOf(lines, address);
        if (decision == null) {
            return Optional.empty();
        }
        return Optional.of(new DecisionStructure(address, revisionOf(lines, questions), decision, blocks,
                partsOf(lines, questions, votes)));
    }

    /** The questions of the decision's set, in the order of the log. */
    private static LinkedHashSet<String> questionsOf(List<QuestionRecord> lines, DecisionAddress address) {
        var questions = new LinkedHashSet<String>();
        lines.stream().filter(line -> line.event() == QuestionEvent.ASKED
                && address.questionId().equals(line.questionSet())).forEach(line -> questions.add(line.questionId()));
        return questions;
    }

    /** The decision carried by the first question's latest asked or revised line that carries one. */
    private static QuestionRecord.@Nullable Decision decisionOf(List<QuestionRecord> lines, DecisionAddress address) {
        return lines.stream()
                .filter(line -> address.questionId().equals(line.questionId())
                        && (line.event() == QuestionEvent.ASKED || line.event() == QuestionEvent.REVISED))
                .map(QuestionRecord::decision).filter(Objects::nonNull).reduce((first, second) -> second)
                .orElse(null);
    }

    /** The current revision of the decision, from 1. */
    private static int revisionOf(List<QuestionRecord> lines, Set<String> questions) {
        return Math.max(1, lines.stream().filter(line -> questions.contains(line.questionId()))
                .map(QuestionRecord::revision).filter(Objects::nonNull).mapToInt(Integer::intValue).max().orElse(0));
    }

    /** The parts of the decision with their option keys, recommendation and support. */
    private static List<PartStructure> partsOf(List<QuestionRecord> lines, Set<String> questions,
            Map<String, List<DecisionVote>> votes) {
        var envelopes = new HashMap<String, String>();
        lines.stream().filter(line -> questions.contains(line.questionId()) && line.envelope() != null)
                .forEach(line -> envelopes.put(line.questionId(), line.envelope()));
        var parts = new ArrayList<PartStructure>(questions.size());
        for (var questionId : questions) {
            var envelope = envelopes.get(questionId);
            var part = envelope == null ? Optional.<DecisionPart>empty()
                    : DecisionPartReader.read(questionId, envelope).part();
            var optionKeys = part.map(DecisionPart::optionKeys).orElse(List.of());
            var partVotes = votes.getOrDefault(questionId, List.of());
            parts.add(new PartStructure(questionId, optionKeys, DecisionSupport.derive(partVotes, optionKeys),
                    part.map(DecisionPart::recommendation).orElse(null)));
        }
        return List.copyOf(parts);
    }
}
