/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview.asciidoc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The attributes in the brackets in front of a block. A comma or an equals sign in a quoted value parts nothing.
 *
 * @param shorthands the first attribute of each line, as in {@code [.role#id%option]}; one behind a named attribute
 *                   counts for nothing
 * @param named      the values of the named attributes without their quotes
 * @since 0.1
 */
record BlockAttributes(List<String> shorthands, Map<String, String> named) {

    /** The attributes of a block without any. */
    static final BlockAttributes NONE = new BlockAttributes(List.of(), Map.of());

    private static final String OPTIONS = "options";
    private static final Pattern NAME = Pattern.compile("[\\w-]+");
    /** The styles of a text that is shown as written. */
    private static final Set<String> WHOLE_STYLES = Set.of("literal", "listing", "source");
    /** The styles of a text or an open block that states nothing. */
    private static final Set<String> VERBATIM_STYLES = Set.of("literal", "listing", "source", "pass", "comment");
    private static final Pattern STYLE = Pattern.compile("[^.#%]*");
    private static final Pattern SHORTHAND = Pattern.compile("([.#%])([^.#%]+)");

    /** @throws NullPointerException if a component or an element is {@code null} */
    BlockAttributes {
        shorthands = List.copyOf(shorthands);
        named = Map.copyOf(named);
    }

    /**
     * @param line a further line of attributes with its brackets
     * @return these attributes with those of the line; its options are added, its other named ones replace
     *         earlier ones
     */
    BlockAttributes and(String line) {
        var allShorthands = new ArrayList<>(shorthands);
        var allNamed = new HashMap<>(named);
        var parts = parts(line.substring(1, line.length() - 1));
        for (var position = 0; position < parts.size(); position++) {
            var part = parts.get(position);
            var equals = part.indexOf('=');
            if (equals > 0 && NAME.matcher(part.substring(0, equals).strip()).matches()) {
                var written = part.substring(0, equals).strip();
                var name = "opts".equals(written) ? OPTIONS : written;
                allNamed.merge(name, unquoted(part.substring(equals + 1).strip()),
                        (earlier, later) -> OPTIONS.equals(name) ? earlier + "," + later : later);
            } else if (position == 0 && !part.contains(" ")) {
                // with a blank it is a style of its own and no shorthand
                allShorthands.add(unquoted(part));
            }
        }
        return new BlockAttributes(allShorthands, allNamed);
    }

    /** @return the id, the short one first; empty without one */
    Optional<String> id() {
        return shorthand("#").stream().findFirst().or(() -> Optional.of(value("id"))).filter(id -> !id.isEmpty());
    }

    /** @return the style of the block, the last one named; empty without one */
    String style() {
        return shorthands.stream().map(part -> STYLE.matcher(part).results().findFirst().orElseThrow().group())
                .filter(style -> !style.isBlank()).reduce("", (earlier, later) -> later);
    }

    /** @return whether a text of the style goes on to the next blank line, whatever its lines look like */
    boolean isWhole() {
        return WHOLE_STYLES.contains(style());
    }

    /** @return whether the style keeps the text of the block out of the prose */
    boolean isVerbatim() {
        return VERBATIM_STYLES.contains(style());
    }

    /**
     * @param option an option
     * @return whether the block has it, in the shorthand or by name
     */
    boolean hasOption(String option) {
        return shorthand("%").contains(option)
                || Stream.of(value(OPTIONS).split(",")).anyMatch(each -> each.strip().equals(option));
    }

    /**
     * @param name the name of an attribute
     * @return its value; empty when the block does not name it
     */
    String value(String name) {
        return named.getOrDefault(name, "");
    }

    private List<String> shorthand(String sign) {
        return shorthands.stream().flatMap(part -> SHORTHAND.matcher(part).results())
                .filter(result -> sign.equals(result.group(1))).map(result -> result.group(2)).toList();
    }

    private static List<String> parts(String text) {
        var parts = new ArrayList<String>();
        var start = 0;
        var index = 0;
        while (index < text.length()) {
            if (text.charAt(index) == ',') {
                parts.add(text.substring(start, index).strip());
                start = index + 1;
            }
            index = opensValue(text, start, index) ? behindQuoted(text, index) : index + 1;
        }
        parts.add(text.substring(start).strip());
        return parts;
    }

    /** Whether a quote opens a value: one inside a plain value, as an apostrophe, is a character of it. */
    private static boolean opensValue(String text, int start, int index) {
        if (!isQuote(text.charAt(index))) {
            return false;
        }
        var before = text.substring(start, index).strip();
        return before.isEmpty() || before.endsWith("=");
    }

    /** The position behind a quoted value; behind the quote alone when nothing closes it. */
    private static int behindQuoted(String text, int open) {
        var close = text.indexOf(text.charAt(open), open + 1);
        while (close > 0 && text.charAt(close - 1) == '\\') {
            close = text.indexOf(text.charAt(open), close + 1);
        }
        return close < 0 ? open + 1 : close + 1;
    }

    private static String unquoted(String value) {
        var isQuoted = value.length() > 1 && isQuote(value.charAt(0))
                && value.charAt(value.length() - 1) == value.charAt(0);
        return isQuoted ? value.substring(1, value.length() - 1) : value;
    }

    private static boolean isQuote(char character) {
        return character == '"' || character == '\'';
    }
}
