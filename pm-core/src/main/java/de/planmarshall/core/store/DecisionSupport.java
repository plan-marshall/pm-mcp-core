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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Derives the support per option of a decision's part from the votes of its adjudication (Model Work Specification, The
 * Decision Structure: "how many votes chose it, from which roles and models, the band of their confidences, and the
 * dissent, each vote that chose otherwise with its rationale").
 * <p>
 * The derivation is a read: nothing is stored, and a model never supplies a support. Every option key of the part gets
 * one {@link OptionSupport}, in the order the part lists its options, whether or not a vote chose it. A vote that left
 * no valid answer (its {@link DecisionVote#branchKey()} is {@code null}) counts for no option: a missing vote never
 * counts as agreement, and it is no dissent against an option it did not weigh.
 *
 * @since 0.1
 */
@UtilityClass
public class DecisionSupport {

    /**
     * @param votes      the votes of the adjudication, the asking role's recommendation among them
     * @param optionKeys the option keys of the part, in the order the part lists them
     * @return one support per option key, in that order
     * @throws NullPointerException if a component is {@code null}
     */
    public static List<OptionSupport> derive(List<DecisionVote> votes, List<String> optionKeys) {
        var allVotes = List.copyOf(votes);
        var options = List.copyOf(optionKeys);
        allVotes.forEach(vote -> Objects.requireNonNull(vote, "vote"));
        var support = new ArrayList<OptionSupport>(options.size());
        for (var option : options) {
            var choosing = allVotes.stream().filter(vote -> option.equals(vote.branchKey())).toList();
            var roles = distinct(choosing.stream().map(DecisionVote::role).toList());
            var models = distinct(choosing.stream().map(DecisionVote::model).toList());
            var dissent = allVotes.stream()
                    .filter(vote -> vote.chose() && !option.equals(vote.branchKey()))
                    .map(vote -> new OptionSupport.Dissent(vote.role(), vote.branchKey(), vote.confidence(),
                            vote.rationale()))
                    .toList();
            support.add(new OptionSupport(option, choosing.size(), roles, models, lowest(choosing),
                    highest(choosing), dissent));
        }
        return List.copyOf(support);
    }

    private static List<String> distinct(List<@Nullable String> values) {
        var distinct = new LinkedHashSet<String>();
        values.stream().filter(value -> value != null).forEach(distinct::add);
        return List.copyOf(distinct);
    }

    private static @Nullable Integer lowest(List<DecisionVote> votes) {
        OptionalInt lowest = votes.stream().map(DecisionVote::confidence).filter(Objects::nonNull)
                .mapToInt(Integer::intValue).min();
        return lowest.isPresent() ? lowest.getAsInt() : null;
    }

    private static @Nullable Integer highest(List<DecisionVote> votes) {
        OptionalInt highest = votes.stream().map(DecisionVote::confidence).filter(Objects::nonNull)
                .mapToInt(Integer::intValue).max();
        return highest.isPresent() ? highest.getAsInt() : null;
    }
}
