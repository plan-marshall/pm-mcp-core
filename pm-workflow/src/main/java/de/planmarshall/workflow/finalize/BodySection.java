/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.text.HiddenCharacters;

/**
 * The outcome of rendering one server-owned section of an outbound text (PM-WF-30): the pull-request body, and the
 * same content for the landing record and the completion report.
 * <p>
 * A section is rendered from the plan's records without a model. It is {@link Rendered} with its heading and text,
 * {@link Omitted} when the records hold nothing to list, so a body never carries an empty section, or
 * {@link Refused} when a value it would render holds a hidden character. The renderers apply this one check to the
 * values they render and no other: the Markdown stage and the credential check of an outbound text run where the
 * text is sent.
 *
 * @since 0.1
 */
public sealed interface BodySection permits BodySection.Rendered, BodySection.Omitted, BodySection.Refused {

    /** The code of a section refused for a hidden character. */
    String HIDDEN_CHARACTERS = "hidden_characters";

    /**
     * The section with its text.
     *
     * @param heading the heading line of the section, for example {@code ## Own Calls}
     * @param text    the whole section, starting with the heading line, without a trailing line feed
     * @since 0.1
     */
    record Rendered(String heading, String text) implements BodySection {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the text does not start with the heading
         */
        public Rendered {
            Objects.requireNonNull(heading, "heading");
            Objects.requireNonNull(text, "text");
            if (!text.startsWith(heading)) {
                throw new IllegalArgumentException("A section starts with its heading: " + heading);
            }
        }
    }

    /**
     * The records hold nothing to list: the section is left out of the text.
     *
     * @since 0.1
     */
    record Omitted() implements BodySection {
    }

    /**
     * A value of the section holds a hidden character, so nothing is rendered.
     *
     * @param field    the field whose value holds the character, for example {@code own_calls[D-0003].limit}
     * @param position the position of the first hidden character in that value, in code points from 0
     * @param kind     the class of the character
     * @since 0.1
     */
    record Refused(String field, int position, HiddenCharacters.Kind kind) implements BodySection {

        /**
         * @throws NullPointerException if the field or the kind is {@code null}
         */
        public Refused {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(kind, "kind");
        }

        /** @return the code of the refusal, always {@value BodySection#HIDDEN_CHARACTERS} */
        public String code() {
            return HIDDEN_CHARACTERS;
        }
    }

    /**
     * Applies the hidden-character check to one value a section renders.
     *
     * @param field the name of the field, as a refusal names it
     * @param value the value; {@code null} for a value the record does not hold
     * @return the refusal naming the field and the position of the first hidden character; empty for a value without
     *         one
     * @throws NullPointerException if the field is {@code null}
     */
    static Optional<Refused> check(String field, @Nullable String value) {
        Objects.requireNonNull(field, "field");
        if (value == null) {
            return Optional.empty();
        }
        return HiddenCharacters.first(value)
                .map(occurrence -> new Refused(field, occurrence.position(), occurrence.kind()));
    }

    /**
     * @param value a value a section renders
     * @return the value on one line: every run of line breaks and tabs (the Unicode line and paragraph separators
     *         included) becomes one space, so a value never starts a line of its own in the section; its spaces
     *         are kept as they are
     */
    static String oneLine(String value) {
        return value.replaceAll("[\\t\\n\\u000B\\f\\r\\u2028\\u2029]+", " ").strip();
    }

    /**
     * @param path a path a section renders
     * @return the path on one line in a code span, so it is shown as written ({@code pkg/__init__.py}): the span's
     *         delimiter is one backtick longer than every run of backticks in the path
     */
    static String code(String path) {
        var line = oneLine(path);
        var delimiter = "`".repeat(longestBacktickRun(line) + 1);
        var padding = line.startsWith("`") || line.endsWith("`") ? " " : "";
        return delimiter + padding + line + padding + delimiter;
    }

    /**
     * @param text a text
     * @return the length of the longest run of backticks in it
     */
    static int longestBacktickRun(String text) {
        var longest = 0;
        var run = 0;
        for (var index = 0; index < text.length(); index++) {
            run = text.charAt(index) == '`' ? run + 1 : 0;
            longest = Math.max(longest, run);
        }
        return longest;
    }
}
