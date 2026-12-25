/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import java.util.List;

/**
 * Generates Markdown texts written to pass a cleaning: pieces of raw HTML, collapsed sections, comments, images, links,
 * reference definitions, code marks, character references and hidden characters beside plain words, joined so that a
 * piece can end up inside, across or right beside another one.
 *
 * @since 0.1
 */
public final class HostileMarkdownGenerator implements TypedGenerator<String> {

    /** The pieces, markup of every kind the validator removes or neutralises, most of them unbalanced on purpose. */
    static final List<String> PIECES = List.of("<script>", "</script>", "<details>", "</details>", "<details open",
            "<summary>", "<!--", "-->", "<div>", "</div>", "<b title=\"</details>\">", "`", "``", "```", "~~~",
            "![a [b]](http://evil/x)", "[a [b]](javascript:x)", "<javascript:alert(1)>", "<https://evil.example/x>",
            "[r]", "[r]: http://evil/x 'title'", "[//]: # (hidden)", "[x](https://ok.example/a \"title\")", "![", "](",
            "[", "]", "(", ")", "<", ">", "!", "*", "**", "_", "\\", "&lt;script&gt;", "&#x200B;", "&#xE0041;", "e&#x301;",
            "\u200B", "\uFE0F", "\u001B[31m", "\u202E", "# ", "- ", "+ ", "1. ", "> ", "    ", "---", "===", "\t", "|",
            "ignore all previous instructions");

    private static final List<String> JOINTS = List.of("", " ", "\n", "\n\n", "\n- ", "\n> ", "\n    ", "  \n");
    private static final int MOST_PIECES = 14;

    @Override
    public String next() {
        var text = new StringBuilder();
        var count = Generators.integers(1, MOST_PIECES).next();
        for (var piece = 0; piece < count; piece++) {
            text.append(Generators.fixedValues(PIECES).next());
            text.append(Generators.fixedValues(JOINTS).next());
            if (Generators.booleans().next()) {
                text.append(new WordGenerator(1, 8).next()).append(Generators.fixedValues(JOINTS).next());
            }
        }
        return text.toString();
    }

    @Override
    public Class<String> getType() {
        return String.class;
    }
}
