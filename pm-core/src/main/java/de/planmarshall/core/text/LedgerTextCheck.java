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

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import lombok.experimental.UtilityClass;

/**
 * The hidden-character check of the ledger's free text (Model Work § Epic Coordination, No hidden character in the
 * ledger; Phase Workflows § Sanity Check, Steps, {@code added-lines}; I8): the {@code pm-core} writers of the epic
 * ledger apply it before a model's free text becomes a record.
 * <p>
 * The table is {@link HiddenCharacters} with no exception: the ledger reaches the default branch through the epic
 * landing and every later decomposition reads it as part of the trusted checkout, so every code point of the table is
 * refused — including U+200D and the variation selectors (the operator's decision of 2026-12-14, proposal A, recorded in
 * {@code PM-WATCH-DISP-73}: an emoji sequence joined by U+200D is refused with {@code hidden_characters}; the ASCII
 * {@code U+200D} escape is accepted because it is not the code point). The {@code added-lines} sanity step keeps the
 * emoji-sequence and byte-order-mark exceptions the sanity check states; those apply to a plan's added lines, never to
 * the ledger's free text.
 * <p>
 * {@link #check(String, String)} answers the refusal of a text: the code {@code invalid_link_args}, the detail code
 * {@code hidden_characters}, the field the text belongs to and the position of the first occurrence in code points.
 * {@link #requireClean(String, String)} is the same check for a writer that throws; it runs no later than before the
 * first byte is written, so nothing is written when a text is refused.
 *
 * @since 0.1
 */
@UtilityClass
public class LedgerTextCheck {

    /** The refusal code of a submit refused by the ledger text check. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The detail code and the finding name of a text holding a hidden character. */
    public static final String HIDDEN_CHARACTERS = "hidden_characters";

    /**
     * One refusal of a ledger text.
     *
     * @param code           the refusal code, {@code invalid_link_args}
     * @param detail         the detail code, {@code hidden_characters}
     * @param characterClass the hidden-character class of the first occurrence
     * @param field          the field the text belongs to
     * @param position       the position of the first hidden character, in code points from 0
     * @since 0.1
     */
    @Builder
    public record Refusal(String code, String detail, String characterClass, String field, int position) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Refusal {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(detail, "detail");
            Objects.requireNonNull(characterClass, "characterClass");
            Objects.requireNonNull(field, "field");
        }

        /**
         * @return the message the writers throw, naming the code, the detail code, the character class, the field and
         *         the position
         */
        public String message() {
            return "%s: %s (%s) in '%s' at position %d".formatted(code, detail, characterClass, field, position);
        }
    }

    /**
     * The hidden characters of the table, every class with no exception.
     *
     * @param text a text
     * @return every hidden character, in order
     */
    public static List<HiddenCharacters.Occurrence> hiddenOccurrences(String text) {
        Objects.requireNonNull(text, "text");
        return HiddenCharacters.detect(text);
    }

    /**
     * Checks a text for hidden characters of the table.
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
        var occurrence = occurrences.getFirst();
        return Optional.of(Refusal.builder().code(INVALID_LINK_ARGS).detail(HIDDEN_CHARACTERS)
                .characterClass(occurrence.kind().wireName()).field(field)
                .position(occurrence.position()).build());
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
}
