/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.text;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import lombok.experimental.UtilityClass;

/**
 * The hidden-character check of the ledger's free text (Model Work § Epic Coordination, No hidden character in the
 * ledger; Phase Workflows § Sanity Check, Steps, {@code added-lines}; I8): the one code-point predicate the
 * {@code added-lines} step uses over a plan's added lines and the {@code pm-core} writers of the epic ledger apply
 * before a model's free text becomes a record.
 * <p>
 * The table is {@link HiddenCharacters}, with the emoji-sequence exception the sanity check states: a variation
 * selector and a zero-width joiner ({@code U+200D}) inside an emoji sequence is no hidden character. A variation
 * selector is inside an emoji sequence when the preceding code point is an emoji base; a zero-width joiner when both
 * its neighbours are. Every other occurrence of the table stays a hidden character, so a lone zero-width joiner or
 * variation selector is still refused.
 * <p>
 * {@link #check(String, String)} answers the refusal of a text: the code {@code invalid_link_args}, the detail code
 * {@code hidden_characters}, the field the text belongs to and the position of the first occurrence in code points.
 * {@link #requireClean(String, String)} is the same check for a writer that throws; it writes the refusal no later
 * than before the first byte is written, so nothing is written when a text is refused.
 *
 * @since 0.1
 */
@UtilityClass
public class LedgerTextCheck {

    /** The refusal code of a submit refused by the ledger text check. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The detail code and the finding name of a text holding a hidden character. */
    public static final String HIDDEN_CHARACTERS = "hidden_characters";

    /** The zero-width joiner code point, an emoji-sequence joiner inside an emoji sequence. */
    private static final int ZERO_WIDTH_JOINER = 0x200D;

    /**
     * One refusal of a ledger text.
     *
     * @param code     the refusal code, {@code invalid_link_args}
     * @param detail   the detail code, {@code hidden_characters}
     * @param field    the field the text belongs to
     * @param position the position of the first hidden character, in code points from 0
     * @since 0.1
     */
    @Builder
    public record Refusal(String code, String detail, String field, int position) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Refusal {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(detail, "detail");
            Objects.requireNonNull(field, "field");
        }

        /**
         * @return the message the writers throw, naming the detail code, the field and the position
         */
        public String message() {
            return "%s in '%s' at position %d".formatted(detail, field, position);
        }
    }

    /**
     * The hidden-character predicate of the ledger text: every occurrence of the hidden-character table except a
     * variation selector or a zero-width joiner inside an emoji sequence.
     *
     * @param text a text
     * @return every hidden character under the predicate, in order
     */
    public static List<HiddenCharacters.Occurrence> hiddenOccurrences(String text) {
        Objects.requireNonNull(text, "text");
        var occurrences = HiddenCharacters.detect(text);
        if (occurrences.isEmpty()) {
            return List.of();
        }
        var hidden = new ArrayList<HiddenCharacters.Occurrence>();
        for (var occurrence : occurrences) {
            if (!insideEmojiSequence(text, occurrence)) {
                hidden.add(occurrence);
            }
        }
        return List.copyOf(hidden);
    }

    /**
     * Checks a text for hidden characters under the ledger predicate.
     *
     * @param field the field the text belongs to
     * @param text  the text
     * @return the refusal of the first hidden character, or empty when the text is clean
     */
    public static Optional<Refusal> check(String field, String text) {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(text, "text");
        var occurrences = hiddenOccurrences(text);
        if (occurrences.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Refusal.builder().code(INVALID_LINK_ARGS).detail(HIDDEN_CHARACTERS).field(field)
                .position(occurrences.getFirst().position()).build());
    }

    /**
     * Refuses a text holding a hidden character with the message the ledger writers throw.
     *
     * @param field the field the text belongs to
     * @param text  the text
     * @return the same text when it is clean
     * @throws IllegalArgumentException if the text holds a hidden character
     */
    public static String requireClean(String field, String text) {
        check(field, text).ifPresent(refusal -> {
            throw new IllegalArgumentException(refusal.message());
        });
        return text;
    }

    private static boolean insideEmojiSequence(String text, HiddenCharacters.Occurrence occurrence) {
        var variationSelector = occurrence.kind() == HiddenCharacters.Kind.VARIATION_SELECTOR;
        var joiner = occurrence.codePoint() == ZERO_WIDTH_JOINER;
        if (!variationSelector && !joiner) {
            return false;
        }
        var position = occurrence.position();
        if (position == 0) {
            return false;
        }
        var previous = text.codePointBefore(text.offsetByCodePoints(0, position));
        if (!joiner) {
            return isEmojiBase(previous);
        }
        var length = text.codePointCount(0, text.length());
        if (position + 1 >= length) {
            return false;
        }
        var next = text.codePointAt(text.offsetByCodePoints(0, position + 1));
        return isEmojiBase(previous) && isEmojiBase(next);
    }

    private static boolean isEmojiBase(int codePoint) {
        return Character.isEmoji(codePoint) || Character.isExtendedPictographic(codePoint)
                || Character.isEmojiModifierBase(codePoint) || Character.isEmojiPresentation(codePoint);
    }
}
