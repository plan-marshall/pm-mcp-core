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

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One intent amendment of the status member {@code amendments} (Store Schemas § Workflow State Store, {@code
 * amendments[]}; Phase Workflows § Questions, Waivers, Operator Influence): an append-only change of intent after
 * refinement.
 * <p>
 * The {@code amendment_id} is {@code A-<n>} and taken from the scope's {@code amendment_id} counter by
 * {@link AmendmentAppender}. The {@code source} is the amendment subset of {@link DeciderKind}; a source outside that
 * subset is refused naming the value. {@code supersedes}, where set, names an amendment the status holds;
 * {@code changes} holds intent-record item identifiers ({@code AC}, {@code DC}, {@code CN}, {@code NG}) or is
 * {@code null} when the server cannot tell.
 *
 * @param amendmentId the amendment, {@code ^A-[0-9]+$}
 * @param at          when the amendment was recorded
 * @param phase       the phase of the scope at creation
 * @param source      the decider kind of the amendment
 * @param questionId  the question record the answer belongs to; {@code null} for an amendment without a question
 * @param text        the amendment text, at least one character
 * @param supersedes  the amendment this one supersedes; {@code null} when it supersedes none
 * @param changes     the intent-record item identifiers the amendment changes, each once; {@code null} when unknown
 * @since 0.1
 */
@Builder
public record Amendment(String amendmentId, Instant at, String phase, DeciderKind source,
@Nullable String questionId, String text, @Nullable String supersedes, @Nullable List<String> changes) {

    private static final Pattern AMENDMENT_ID = Pattern.compile("A-\\d+");
    private static final Pattern QUESTION_ID = Pattern.compile("Q-\\d{3,6}");
    private static final Pattern CHANGE_ID = Pattern.compile("(AC|DC|CN|NG)-\\d+");

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a value lies outside its grammar or the source outside the amendment subset
     */
    public Amendment {
        Objects.requireNonNull(amendmentId, "amendmentId");
        requireMatch(amendmentId, AMENDMENT_ID, "amendment_id");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(phase, "phase");
        if (phase.isBlank()) {
            throw new IllegalArgumentException("'phase' must not be blank");
        }
        Objects.requireNonNull(source, "source");
        source.requireIn(DeciderKind.INTENT_SUBSET, "an amendment");
        if (questionId != null) {
            requireMatch(questionId, QUESTION_ID, "question_id");
        }
        Objects.requireNonNull(text, "text");
        if (text.isEmpty()) {
            throw new IllegalArgumentException("'text' must hold at least one character");
        }
        if (supersedes != null) {
            requireMatch(supersedes, AMENDMENT_ID, "supersedes");
        }
        if (changes != null) {
            var copy = List.copyOf(changes);
            var seen = new HashSet<String>();
            for (var change : copy) {
                Objects.requireNonNull(change, "changes item");
                requireMatch(change, CHANGE_ID, "changes");
                if (!seen.add(change)) {
                    throw new IllegalArgumentException("'changes' holds '%s' twice".formatted(change));
                }
            }
            changes = copy;
        }
    }

    private static void requireMatch(String value, Pattern pattern, String name) {
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' does not match %s: %s".formatted(name, pattern, value));
        }
    }
}
