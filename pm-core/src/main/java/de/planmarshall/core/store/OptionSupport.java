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

import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The support one option of a decision's part got from the adjudication's votes (Model Work Specification, The Decision
 * Structure and Ask or Quorum, Delivered with the Votes): how many votes chose it, from which roles and models, the band
 * of their confidences, and the dissent — each vote that chose otherwise with its rationale.
 * <p>
 * The support is derived by the runtime from the votes ({@link DecisionSupport}) and never supplied by a model. A
 * self-reported confidence stays a detail of each vote: {@link #lowestConfidence()} and {@link #highestConfidence()} are
 * the band of what the voters reported, never the probability that the option is right.
 *
 * @param branchKey         the option
 * @param votes             the number of votes that chose it
 * @param roles             the roles of those votes, each once, in the order they voted
 * @param models            the models of those votes, each once, in the order they voted; a vote without a model (the
 *                          asking role's) contributes none
 * @param lowestConfidence  the lowest confidence reported for it; {@code null} when no vote reported one
 * @param highestConfidence the highest confidence reported for it; {@code null} when no vote reported one
 * @param dissent           the votes that chose another option
 * @since 0.1
 */
@Builder
public record OptionSupport(String branchKey, int votes, List<String> roles, List<String> models,
@Nullable Integer lowestConfidence, @Nullable Integer highestConfidence, List<Dissent> dissent) {

    /**
     * @throws NullPointerException     if the option or a list is {@code null}
     * @throws IllegalArgumentException if the counts and the lists disagree
     */
    public OptionSupport {
        Objects.requireNonNull(branchKey, "branchKey");
        roles = List.copyOf(roles);
        models = List.copyOf(models);
        dissent = List.copyOf(dissent);
        if (votes < 0 || roles.size() != votes) {
            throw new IllegalArgumentException("The support of %s counts %d votes but names %d roles".formatted(
                    branchKey, votes, roles.size()));
        }
        if (lowestConfidence != null && highestConfidence != null && lowestConfidence > highestConfidence) {
            throw new IllegalArgumentException("The band of %s is inverted: %d to %d".formatted(branchKey,
                    lowestConfidence, highestConfidence));
        }
    }

    /**
     * One vote that chose another option than the option whose support carries it.
     *
     * @param role       the role that voted otherwise
     * @param branchKey  the option it chose; {@code null} when it left no valid answer
     * @param confidence its confidence; {@code null} when it reported none
     * @param rationale  its rationale; {@code null} when it gave none
     * @since 0.1
     */
    @Builder
    public record Dissent(String role, @Nullable String branchKey, @Nullable Integer confidence,
    @Nullable String rationale) {

        /** @throws NullPointerException if the role is {@code null} */
        public Dissent {
            Objects.requireNonNull(role, "role");
        }
    }
}
