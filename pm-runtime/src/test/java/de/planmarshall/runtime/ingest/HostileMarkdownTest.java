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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.generator.junit.parameterized.TypeGeneratorFactorySource;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;

import de.planmarshall.runtime.ingest.IngestionValidator.Context;
import de.planmarshall.runtime.ingest.IngestionValidator.Finding;
import de.planmarshall.runtime.ingest.IngestionValidator.Mode;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * Markup written to pass a cleaning that rewrites the source with patterns: each construct is what the Markdown parser
 * makes of it, so none is delivered (PM-SEC-1). The inputs are the attack shapes themselves, so they are literals.
 */
@EnableGeneratorController
@DisplayName("Cleaning mode against hostile Markdown")
class HostileMarkdownTest {

    /**
     * One attack shape.
     *
     * @param name     what the shape is
     * @param markdown the text
     * @param kind     the kind of its one reported change
     * @param absent   what must not be delivered
     */
    record Attack(String name, String markdown, String kind, List<String> absent) {

        @Override
        public String toString() {
            return name;
        }
    }

    static final List<Attack> ATTACKS = List.of(
            new Attack("a script between backticks of two paragraphs",
                    "before `one\n\n<script>alert(1)</script>\n\ntwo` after", "html_block",
                    List.of("<script", "alert")),
            new Attack("an image whose alternative text holds brackets", "see ![a [b]](http://evil/x) here", "image",
                    List.of("![", "evil")),
            new Attack("a link whose label holds brackets", "see [a [b]](javascript:x) here", "link_neutralized",
                    List.of("](", "javascript:x")),
            new Attack("an autolink of another scheme", "see <javascript:alert(1)> here", "link_neutralized",
                    List.of("javascript", "alert(1)")),
            new Attack("an unterminated comment", "before\n\n<!-- text", "html_comment", List.of("<!--", "text")),
            new Attack("nested collapsed sections",
                    "before\n\n<details><details></details>hidden instruction</details>", "details_block",
                    List.of("<details", "hidden instruction")),
            new Attack("a collapsed section around Markdown blocks",
                    "before\n\n<details>\n<summary>more</summary>\n\nhidden instruction\n\n- hidden item\n\n</details>",
                    "details_block", List.of("<details", "hidden")),
            new Attack("a collapsed section within a line", "before <details>hidden instruction</details> after",
                    "details_block", List.of("<details", "hidden")),
            new Attack("a collapsed section that is never closed", "before\n\n<details>\n\nhidden instruction",
                    "details_block", List.of("<details", "hidden")),
            new Attack("a collapsed section whose end stands in an attribute or a comment",
                    "before\n\n<details title=\"</details>\"><!--</details>-->\n\nhidden [x](https://evil/x)\n\n</details>",
                    "details_block", List.of("hidden", "evil")),
            new Attack("a comment written as an unused reference definition", "before\n\n[//]: # (hidden instruction)",
                    "reference_definition", List.of("[//]", "hidden")),
            new Attack("a tag-block character written as a character reference", "before &#xE0041; after",
                    "hidden_character", List.of("&#", "\uDB40\uDC41")));

    private final IngestionValidator validator = new IngestionValidator();

    @ParameterizedTest(name = "{0}")
    @FieldSource("ATTACKS")
    @DisplayName("delivers a hostile construct without markup, destination and hidden text, with one reported change")
    void deliversNoHostileConstruct(Attack attack) {
        var validation = validator.validate(attack.markdown(), Mode.CLEANING, null, Context.closed());

        assertAll(attack.name(),
                () -> assertTrue(attack.absent().stream().noneMatch(validation.cleaned()::contains),
                        "no part of the construct is delivered"),
                () -> assertEquals(List.of(attack.kind()),
                        validation.findings().stream().map(Finding::kind).toList(),
                        "the construct is one reported change"),
                () -> assertFalse(validation.cleaned().isBlank(), "the text around the construct is delivered"));
    }

    @Test
    @DisplayName("the same constructs inside a code span and a fence are delivered as they are")
    void keepsConstructsInsideCode() {
        var span = "see ``<script>`x`</script> ![a [b]](http://evil/x) <!-- text`` here";
        var fence = "before\n\n```html\n<details><details></details>hidden</details>\n<javascript:alert(1)>\n```\n";

        var cleanedSpan = validator.validate(span, Mode.CLEANING, null, Context.closed());
        var cleanedFence = validator.validate(fence, Mode.CLEANING, null, Context.closed());

        assertAll("the code",
                () -> assertEquals(span, cleanedSpan.cleaned(), "the code span is delivered unchanged"),
                () -> assertEquals(fence, cleanedFence.cleaned(), "the fenced block is delivered unchanged"),
                () -> assertTrue(cleanedSpan.findings().isEmpty(), "the code span is no reported change"),
                () -> assertTrue(cleanedFence.findings().isEmpty(), "the fenced block is no reported change"));
    }

    @ParameterizedTest
    @TypeGeneratorFactorySource(factoryClass = RuntimeGenerators.class, factoryMethod = "hostileMarkdown", count = 2000)
    @DisplayName("a second run over generated attack texts changes nothing and reports nothing")
    void secondRunChangesNothing(String markdown) {
        var context = Context.linkingTo(Set.of("https://ok.example"));
        var first = validator.validate(markdown, Mode.CLEANING, null, context);
        var second = validator.validate(first.cleaned(), Mode.CLEANING, null, context);

        assertAll("the second run",
                () -> assertEquals(first.cleaned(), second.cleaned(), "the second run delivers the same text"),
                () -> assertTrue(second.findings().isEmpty(), "the second run finds nothing to change"),
                () -> assertFalse(second.unicode().hadHiddenCharacters(), "no hidden character is delivered"),
                () -> assertTrue(first.findings().stream().map(Finding::kind).noneMatch(MarkdownCleaner.WITHHELD::equals),
                        "the text settles and is not withheld"),
                () -> assertFalse(validator.validate(first.cleaned(), context).refused(),
                        "refusing mode has nothing against the text"));
    }

    @Test
    @DisplayName("a text that does not settle within the passes is withheld and reported")
    void unsettledTextIsWithheld() {
        // Each cut takes the end of a code span away and shows its image; the escaped underscores push the next one there
        var spans = "_".repeat(20) + " `![x](http://e/a)` a`![y](http://e/b)`";
        var bounds = new BoundsStage.Bounds(spans.length() - 1, 1, spans.length());

        var cleaned = new IngestionValidator(1).validate("a <b>b</b> c", Mode.CLEANING, null, Context.closed());
        var clamped = new IngestionValidator(2).validate(spans, Mode.CLEANING, bounds, Context.closed());
        var settled = validator.validate(spans, Mode.CLEANING, bounds, Context.closed());

        assertAll("the unsettled text",
                () -> assertEquals("", cleaned.cleaned(), "an unsettled text is not delivered"),
                () -> assertEquals(MarkdownCleaner.WITHHELD, cleaned.findings().getLast().kind(),
                        "the withheld text is reported"),
                () -> assertEquals("", clamped.cleaned(), "a text the clamps keep opening is not delivered"),
                () -> assertEquals(MarkdownCleaner.WITHHELD, clamped.findings().getLast().kind(),
                        "the text withheld after a clamp is reported"),
                () -> assertTrue(settled.cleaned().startsWith("\\_"), "the text settles within the shipped passes"));
    }
}
