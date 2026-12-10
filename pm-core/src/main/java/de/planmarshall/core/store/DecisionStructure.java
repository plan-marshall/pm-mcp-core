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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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
        var questions = new java.util.LinkedHashSet<String>();
        QuestionRecord.Decision decision = null;
        for (var line : lines) {
            if (line.event() == QuestionEvent.ASKED && address.questionId().equals(line.questionSet())) {
                questions.add(line.questionId());
                if (address.questionId().equals(line.questionId())) {
                    decision = line.decision();
                }
            }
        }
        if (decision == null) {
            return Optional.empty();
        }
        var revision = 0;
        var parts = new ArrayList<PartStructure>();
        var envelopes = new java.util.HashMap<String, String>();
        for (var line : lines) {
            if (!questions.contains(line.questionId())) {
                continue;
            }
            if (line.revision() != null) {
                revision = Math.max(revision, line.revision());
            }
            if (line.envelope() != null) {
                envelopes.put(line.questionId(), line.envelope());
            }
        }
        for (var questionId : questions) {
            var envelope = envelopes.get(questionId);
            var part = envelope == null ? Optional.<DecisionPart>empty()
                    : DecisionPartReader.read(questionId, envelope).part();
            var optionKeys = part.map(DecisionPart::optionKeys).orElse(List.of());
            var partVotes = votes.getOrDefault(questionId, List.of());
            parts.add(new PartStructure(questionId, optionKeys, DecisionSupport.derive(partVotes, optionKeys),
                    part.map(DecisionPart::recommendation).orElse(null)));
        }
        return Optional.of(new DecisionStructure(address, Math.max(1, revision), decision, blocks, parts));
    }
}
