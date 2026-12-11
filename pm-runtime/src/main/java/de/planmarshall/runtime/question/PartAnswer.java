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

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.QuestionRecord.AnswerKind;
import de.planmarshall.core.store.QuestionRecord.AnswerValue;
import de.planmarshall.core.store.QuestionRecord.Interpretation;

/**
 * The answer to one part of a decision, as a client sends it (Model Work Specification, Answers &amp; Amendments): the
 * chosen options or the value, the operator's own words, a note, and the confirmed interpretation of own words. The
 * runtime adds the channel and the chat the answer followed; a client never sends them.
 *
 * @param kind           how the part was answered
 * @param branchKeys     the options chosen; distinct
 * @param value          the value of a part whose answer type is a value; {@code null} otherwise
 * @param ownWords       the operator's own words, verbatim; {@code null} if none
 * @param note           the operator's note; {@code null} if none
 * @param interpretation the confirmed interpretation of an interpreted, own-option or delegated answer; {@code null} for
 *                       any other kind
 * @since 0.1
 */
@Builder
public record PartAnswer(AnswerKind kind, List<String> branchKeys, @Nullable AnswerValue value,
@Nullable String ownWords, @Nullable String note, @Nullable Interpretation interpretation) {

    private static final Pattern BRANCH_KEY = Pattern.compile("[a-z][a-z0-9_]{1,31}");
    private static final int MAX_OWN_WORDS = 4000;
    private static final int MAX_NOTE = 2000;

    /** The kinds that carry an interpretation. */
    private static final Set<AnswerKind> WITH_INTERPRETATION = EnumSet.of(AnswerKind.INTERPRETED,
            AnswerKind.OWN_OPTION, AnswerKind.DELEGATED);

    /** The kinds that name no option key: the own option, the delegation and none fits. */
    private static final Set<AnswerKind> WITHOUT_OPTIONS = EnumSet.of(AnswerKind.OWN_OPTION, AnswerKind.DELEGATED,
            AnswerKind.NONE_FITS);

    /**
     * @throws NullPointerException     if the kind or the branch keys are {@code null}
     * @throws IllegalArgumentException if a branch key breaks its form or occurs twice, a text breaks its length, or the
     *                                  interpretation is missing for its kinds or present for another
     */
    public PartAnswer {
        Objects.requireNonNull(kind, "kind");
        branchKeys = List.copyOf(branchKeys);
        if (new HashSet<>(branchKeys).size() != branchKeys.size()) {
            throw new IllegalArgumentException("The branch keys of an answer are distinct: " + branchKeys);
        }
        branchKeys.forEach(key -> {
            if (!BRANCH_KEY.matcher(key).matches()) {
                throw new IllegalArgumentException("Not a branch key: " + key);
            }
        });
        requireLength(ownWords, "ownWords", MAX_OWN_WORDS);
        requireLength(note, "note", MAX_NOTE);
        var interpreted = WITH_INTERPRETATION.contains(kind);
        if (interpreted != (interpretation != null)) {
            throw new IllegalArgumentException("An answer of the kind %s %s an interpretation".formatted(
                    kind.wireName(), interpreted ? "carries" : "carries no"));
        }
        if ((kind == AnswerKind.OWN_OPTION || kind == AnswerKind.INTERPRETED) && ownWords == null) {
            throw new IllegalArgumentException("An answer of the kind %s carries the operator's own words".formatted(
                    kind.wireName()));
        }
        if (WITHOUT_OPTIONS.contains(kind) && !branchKeys.isEmpty()) {
            throw new IllegalArgumentException("An answer of the kind %s names no option key".formatted(
                    kind.wireName()));
        }
        if (kind == AnswerKind.NONE_FITS && value != null) {
            throw new IllegalArgumentException("An answer of the kind none fits carries no value");
        }
        if (kind == AnswerKind.DELEGATED && value != null) {
            throw new IllegalArgumentException("A delegated answer takes the recommendation, not a value");
        }
    }

    private static void requireLength(@Nullable String value, String name, int max) {
        if (value != null && value.codePointCount(0, value.length()) > max) {
            throw new IllegalArgumentException("'%s' has at most %d characters".formatted(name, max));
        }
    }
}
