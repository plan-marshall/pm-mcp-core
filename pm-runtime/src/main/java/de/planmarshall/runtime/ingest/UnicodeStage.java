/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.ingest;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;

import de.planmarshall.core.text.HiddenCharacters;

/**
 * Stage 1 (Unicode) of the level-1 ingestion validator (Job Runtime § Ingestion Validator): removes every hidden
 * character of the {@code HiddenCharacters} table, then normalises the text to NFC, and keeps an NFKC copy for
 * detection only (stage 4 reads it; it is never delivered). The stage refuses no text and is stable under a second
 * run, which changes nothing. Every removed character is reported by its kind, its code point and its position in
 * the original text; a source that held a hidden character is marked in the report and the verdict carries it.
 *
 * @since 0.1
 */
public final class UnicodeStage {

    private UnicodeStage() {
    }

    /**
     * One removed hidden character.
     *
     * @param position  its position in the original text, in code points counted from 0
     * @param codePoint its code point
     * @param kind      the kind of the {@code HiddenCharacters} table
     * @since 0.1
     */
    public record Removal(int position, int codePoint, String kind) {
    }

    /**
     * The result of stage 1.
     *
     * @param cleaned             the cleaned text, normalised to NFC
     * @param nfkcDetectionCopy   the NFKC copy of the cleaned text, for detection only and never delivered
     * @param removals            every removed hidden character in the order of the original text
     * @param removalsByKind      the count per kind of the table
     * @param hadHiddenCharacters whether the original text held a hidden character
     * @since 0.1
     */
    @Builder
    public record Result(String cleaned, String nfkcDetectionCopy, List<Removal> removals,
    Map<String, Integer> removalsByKind, boolean hadHiddenCharacters) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Result {
            Objects.requireNonNull(cleaned, "cleaned");
            Objects.requireNonNull(nfkcDetectionCopy, "nfkcDetectionCopy");
            removals = List.copyOf(Objects.requireNonNull(removals, "removals"));
            removalsByKind = Map.copyOf(Objects.requireNonNull(removalsByKind, "removalsByKind"));
        }

        /** @return whether the stage changed the text */
        public boolean changed() {
            return hadHiddenCharacters || !removals.isEmpty();
        }
    }

    /**
     * Runs stage 1 over a text.
     *
     * @param text the original text
     * @return the result
     * @throws NullPointerException if the text is {@code null}
     */
    public static Result process(String text) {
        Objects.requireNonNull(text, "text");
        var occurrences = HiddenCharacters.detect(text);
        var removals = occurrences.stream()
                .map(occurrence -> new Removal(occurrence.position(), occurrence.codePoint(),
                        occurrence.kind().wireName()))
                .toList();
        var counts = new LinkedHashMap<String, Integer>();
        for (var removal : removals) {
            counts.merge(removal.kind(), 1, Integer::sum);
        }
        var withoutHidden = HiddenCharacters.remove(text);
        var cleaned = Normalizer.normalize(withoutHidden, Normalizer.Form.NFC);
        var nfkc = Normalizer.normalize(cleaned, Normalizer.Form.NFKC);
        return new Result(cleaned, nfkc, removals, counts, !removals.isEmpty());
    }
}
