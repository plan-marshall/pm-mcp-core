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

import static de.planmarshall.workflow.finalize.SectionFixtures.HIDDEN;
import static de.planmarshall.workflow.finalize.SectionFixtures.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.spi.validation.SelfReviewSubmission;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.UnclaimedItem;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.UnclaimedKind;
import de.planmarshall.workflow.testing.generators.RepoPathGenerator;

/**
 * A behaviour nobody asked for that changes no data, no default and nothing existing callers observe is no finding
 * (PM-WF-29); the pull-request body is then the one place the operator reads it, so it must not disappear there. The
 * heading, the form of a line, the fact names and the refusal code are the format.
 */
@EnableGeneratorController
@DisplayName("Section of the behaviours nobody asked for")
class UnaskedChangesSectionTest {

    private static UnclaimedItem item(UnclaimedKind kind, String effect) {
        return new UnclaimedItem(new RepoPathGenerator().next(), effect, kind,
                Generators.enumValues(Severity.class).next());
    }

    private static SelfReviewSubmission submission(UnclaimedItem... items) {
        return new SelfReviewSubmission(List.of(), List.of(items), null);
    }

    @Test
    @DisplayName("lists each other effect with its file and severity, and no finding (format literals)")
    void listsEachOtherEffect() {
        var first = item(UnclaimedKind.OTHER, words());
        var finding = item(UnclaimedKind.CHANGES_DEFAULT, words());
        var second = item(UnclaimedKind.OTHER, "one\nline");
        var submission = submission(first, finding, second);

        var rendered = assertInstanceOf(BodySection.Rendered.class, UnaskedChangesSection.render(submission),
                "The listed behaviours make a section");

        assertAll("The section and its data",
                () -> assertEquals("## Unasked Changes", rendered.heading(), "The section carries its heading"),
                () -> assertEquals(String.join("\n", "## Unasked Changes", "",
                                "- `%s` (%s): %s".formatted(first.file(), first.severity().wireName(), first.effect()),
                                "- `%s` (%s): one line".formatted(second.file(), second.severity().wireName())),
                        rendered.text(), "Each other effect is one line of the section"),
                () -> assertEquals(List.of(
                                Map.of("file", first.file(), "effect", first.effect(), "severity",
                                        first.severity().wireName()),
                                Map.of("file", second.file(), "effect", "one\nline", "severity",
                                        second.severity().wireName())),
                        UnaskedChangesSection.asFacts(submission), "The facts carry the same behaviours"));
    }

    @Test
    @DisplayName("shows a path with a backtick as written, in a longer code span (format literals)")
    void showsAPathWithABacktick() {
        var path = "a" + words() + "`b.md";
        var item = new UnclaimedItem(path, words(), UnclaimedKind.OTHER, Severity.MINOR);

        var rendered = assertInstanceOf(BodySection.Rendered.class, UnaskedChangesSection.render(submission(item)),
                "The listed behaviour makes a section");

        assertTrue(rendered.text().contains("- ``" + path + "`` ("), "The path does not end its code span");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = UnclaimedKind.class, names = "OTHER", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("omits the section for a behaviour that is a finding")
    void omitsAFinding(UnclaimedKind kind) {
        var submission = submission(item(kind, words()));

        assertAll("A finding is triaged, not listed",
                () -> assertInstanceOf(BodySection.Omitted.class, UnaskedChangesSection.render(submission),
                        "A finding alone makes no section"),
                () -> assertEquals(List.of(), UnaskedChangesSection.asFacts(submission),
                        "A finding is not among the facts"));
    }

    @Test
    @DisplayName("refuses a hidden character in an effect as hidden_characters, naming the field (contract code)")
    void refusesAHiddenCharacter() {
        var submission = submission(item(UnclaimedKind.OTHER, words()), item(UnclaimedKind.OTHER, "abc" + HIDDEN));

        var refused = assertInstanceOf(BodySection.Refused.class, UnaskedChangesSection.render(submission),
                "A hidden character refuses the section");

        assertAll("The refusal names the value",
                () -> assertEquals("hidden_characters", refused.code(), "The refusal carries its code"),
                () -> assertEquals("unclaimed[1].effect", refused.field(), "The refusal names the field"),
                () -> assertEquals(3, refused.position(), "The refusal names the position"));
    }
}
