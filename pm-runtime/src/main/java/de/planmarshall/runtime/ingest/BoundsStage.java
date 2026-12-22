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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import lombok.Builder;

/**
 * Stage 3 (Bounds) of the level-1 ingestion validator (Job Runtime § Ingestion Validator): the per-field length, line
 * and item bounds of the record's closed schema. An over-long value is clamped to its bound and the clamp is reported
 * with the field, the bound and the original length; it is never truncated silently and never refused.
 * <p>
 * The bounds are passed in from the record's schema as values; this stage guesses none. A value already within its
 * bounds is returned unchanged and reports no clamp.
 *
 * @since 0.1
 */
public final class BoundsStage {

    private BoundsStage() {
    }

    /**
     * The bounds of one field.
     *
     * @param maxLength      the greatest number of code points of the value, at least 1
     * @param maxLines       the greatest number of lines, at least 1
     * @param maxLineLength  the greatest number of code points of one line, at least 1
     * @param maxItems       the greatest number of items, at least 1
     * @since 0.1
     */
    @Builder
    public record Bounds(int maxLength, int maxLines, int maxLineLength, int maxItems) {

        /**
         * @throws IllegalArgumentException if a bound is below 1
         */
        public Bounds {
            if (maxLength < 1 || maxLines < 1 || maxLineLength < 1 || maxItems < 1) {
                throw new IllegalArgumentException(
                        "Every bound is at least 1: %d/%d/%d/%d".formatted(maxLength, maxLines, maxLineLength,
                                maxItems));
            }
        }
    }

    /**
     * One clamp applied to a value.
     *
     * @param field          the field whose value was clamped
     * @param bound          which bound clamped it ({@code max_length}, {@code max_lines}, {@code max_line_length}
     *                       or {@code max_items})
     * @param boundValue     the bound's value
     * @param originalLength the original length: code points for a text bound, item count for {@code max_items}
     * @param clampedLength  the clamped length: code points for a text bound, item count for {@code max_items}
     * @since 0.1
     */
    @Builder
    public record Clamp(String field, String bound, int boundValue, int originalLength, int clampedLength) {
    }

    /**
     * The result of clamping one value.
     *
     * @param text   the clamped text
     * @param clamps the clamps applied, empty when the value was within its bounds
     * @since 0.1
     */
    public record TextResult(String text, List<Clamp> clamps) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public TextResult {
            Objects.requireNonNull(text, "text");
            clamps = List.copyOf(Objects.requireNonNull(clamps, "clamps"));
        }
    }

    /**
     * The result of clamping the items of a field.
     *
     * @param items  the clamped items
     * @param clamps the clamps applied, empty when the items were within their bounds
     * @since 0.1
     */
    public record ItemsResult(List<String> items, List<Clamp> clamps) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public ItemsResult {
            items = List.copyOf(Objects.requireNonNull(items, "items"));
            clamps = List.copyOf(Objects.requireNonNull(clamps, "clamps"));
        }
    }

    /**
     * Clamps one text field to its length, line and line-length bounds.
     *
     * @param field  the field
     * @param value  the value
     * @param bounds the field's bounds
     * @return the clamped text and the clamps applied
     */
    public static TextResult clampText(String field, String value, Bounds bounds) {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(bounds, "bounds");
        var clamps = new ArrayList<Clamp>();
        var bounded = clampLength(field, value, bounds.maxLength(), clamps);
        var maxLines = clampLines(field, bounded, bounds.maxLines(), clamps);
        var lineBounded = clampLineLengths(field, maxLines, bounds.maxLineLength(), clamps);
        return new TextResult(lineBounded, clamps);
    }

    /**
     * Clamps the number of items of a list field.
     *
     * @param field  the field
     * @param items  the items
     * @param bounds the field's bounds
     * @return the clamped items and the clamps applied
     */
    public static ItemsResult clampItems(String field, List<String> items, Bounds bounds) {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(items, "items");
        Objects.requireNonNull(bounds, "bounds");
        var clamps = new ArrayList<Clamp>();
        var bounded = items;
        if (items.size() > bounds.maxItems()) {
            bounded = List.copyOf(items.subList(0, bounds.maxItems()));
            clamps.add(new Clamp(field, "max_items", bounds.maxItems(), items.size(), bounded.size()));
        }
        var clampedItems = new ArrayList<String>();
        for (var item : bounded) {
            var itemResult = clampText(field, item, bounds);
            clampedItems.add(itemResult.text());
            clamps.addAll(itemResult.clamps());
        }
        return new ItemsResult(clampedItems, clamps);
    }

    private static String clampLines(String field, String value, int maxLines, List<Clamp> clamps) {
        var lines = value.split("\n", -1);
        if (lines.length <= maxLines) {
            return value;
        }
        var kept = String.join("\n", Arrays.copyOf(lines, maxLines));
        clamps.add(new Clamp(field, "max_lines", maxLines, value.codePointCount(0, value.length()),
                kept.codePointCount(0, kept.length())));
        return kept;
    }

    private static String clampLineLengths(String field, String value, int maxLineLength, List<Clamp> clamps) {
        var lines = value.split("\n", -1);
        var out = new StringBuilder();
        var changed = false;
        for (var index = 0; index < lines.length; index++) {
            var line = lines[index];
            var codePoints = line.codePointCount(0, line.length());
            if (codePoints > maxLineLength) {
                changed = true;
                var cut = line.offsetByCodePoints(0, maxLineLength);
                clamps.add(new Clamp(field, "max_line_length", maxLineLength, codePoints, maxLineLength));
                line = line.substring(0, cut);
            }
            if (index > 0) {
                out.append('\n');
            }
            out.append(line);
        }
        return changed ? out.toString() : value;
    }

    private static String clampLength(String field, String value, int maxLength, List<Clamp> clamps) {
        var length = value.codePointCount(0, value.length());
        if (length <= maxLength) {
            return value;
        }
        var clamped = value.substring(0, value.offsetByCodePoints(0, maxLength));
        clamps.add(new Clamp(field, "max_length", maxLength, length, maxLength));
        return clamped;
    }
}
