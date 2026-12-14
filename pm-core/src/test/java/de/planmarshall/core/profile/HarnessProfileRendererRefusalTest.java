/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static de.planmarshall.core.profile.RendererTestSupport.SKILL_URI;
import static de.planmarshall.core.profile.RendererTestSupport.TEMPLATE;
import static de.planmarshall.core.profile.RendererTestSupport.loaded;
import static de.planmarshall.core.profile.RendererTestSupport.refusal;
import static de.planmarshall.core.profile.RendererTestSupport.shipped;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.log.CoreLogMessages.ERROR;

/**
 * The renderer's zero-unresolved-placeholders contract (Harness Profiles § Rendering Invariant 1): every template defect
 * is a refusal naming the template and the token, the template defect is logged, and no raw token reaches the output.
 * <p>
 * The placeholder tokens and the technique markers are the notation's contract; the profile fixture is the test's own.
 */
@EnableTestLogger
@DisplayName("HarnessProfileRenderer refusals")
class HarnessProfileRendererRefusalTest {

    @Test
    @DisplayName("a token outside the table is a refusal naming the template and the token")
    void refusesAnUnknownToken() {
        var outcome = HarnessProfileRenderer.render(TEMPLATE, "{{tool:teleport}}", loaded(ProfileFixtures.valid()),
                TechniqueStates.none());

        var refusal = refusal(outcome);
        assertAll(
                () -> assertEquals(TEMPLATE, refusal.template(), "the refusal names the template"),
                () -> assertEquals("{{tool:teleport}}", refusal.token(), "the refusal names the token"),
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.UNKNOWN_PLACEHOLDER, refusal.reason(),
                        "the reason is an unknown placeholder"));
    }

    @Test
    @DisplayName("a profile without tools.read_file refuses the tool placeholder")
    void refusesAnAbsentToolMember() {
        var profile = loaded(ProfileFixtures.valid().remove("/tools/read_file"));

        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{tool:read_file}}", profile,
                TechniqueStates.none()));

        assertEquals(RenderOutcome.RenderRefusal.Reason.MEMBER_ABSENT, refusal.reason(),
                "an absent profile member is a member-absent refusal");
    }

    @Test
    @DisplayName("a profile without the load directive refuses the skill-load placeholder")
    void refusesAnAbsentDirective() {
        var profile = loaded(ProfileFixtures.valid().remove("/skill_loading/load_directive_template"));

        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{skill_load:" + SKILL_URI + "}}", profile,
                TechniqueStates.none()));

        assertEquals(RenderOutcome.RenderRefusal.Reason.MEMBER_ABSENT, refusal.reason(),
                "the absent directive is a member-absent refusal");
    }

    @Test
    @DisplayName("an unclosed opening pair is a refusal naming the remainder")
    void refusesAnUnclosedToken() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "before {{tool:read_file",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals("{{tool:read_file", refusal.token(), "the refusal names the remainder"),
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.UNCLOSED_TOKEN, refusal.reason(),
                        "the reason is an unclosed token"));
    }

    @Test
    @DisplayName("a token that carries another token is a nested-token refusal")
    void refusesANestedToken() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{tool:{{tool:read_file}}}}",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertEquals(RenderOutcome.RenderRefusal.Reason.NESTED_TOKEN, refusal.reason(),
                "the reason is a nested token");
    }

    @Test
    @DisplayName("an empty skill URI is a malformed skill-load refusal")
    void refusesAnEmptySkillUri() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{skill_load:}}",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_SKILL_LOAD, refusal.reason(),
                "an empty skill URI refuses the render");
    }

    @Test
    @DisplayName("a directive that keeps another placeholder is a refusal")
    void refusesADirectiveThatKeepsAPlaceholder() {
        var profile = loaded(ProfileFixtures.valid()
                .set("/skill_loading/load_directive_template", "pm_skill(uri=\"{{uri}}\", m=\"{{model}}\")"));

        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{skill_load:" + SKILL_URI + "}}", profile,
                TechniqueStates.none()));

        assertEquals(RenderOutcome.RenderRefusal.Reason.UNRESOLVED_DIRECTIVE, refusal.reason(),
                "a residual directive placeholder is a refusal");
    }

    @Test
    @DisplayName("a technique id outside the grammar is a refusal")
    void refusesAnInvalidTechniqueId() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{#technique:Bad}}x{{/technique}}",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_TECHNIQUE_SECTION, refusal.reason(),
                "an invalid technique id refuses the render");
    }

    @Test
    @DisplayName("a stray guarded-section close is a refusal")
    void refusesAStrayGuardedSectionClose() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "x{{/technique}}",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_TECHNIQUE_SECTION, refusal.reason(),
                "a stray close refuses the render");
    }

    @Test
    @DisplayName("a nested guarded section is a refusal")
    void refusesANestedGuardedSection() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE,
                "{{#technique:a}}x{{#technique:b}}y{{/technique}}z{{/technique}}",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_TECHNIQUE_SECTION, refusal.reason(),
                "a nested guarded section refuses the render");
    }

    @Test
    @DisplayName("an unclosed guarded section is a refusal")
    void refusesAnUnclosedGuardedSection() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{#technique:java-25}} text",
                shipped("claude"), TechniqueStates.none()));

        assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_TECHNIQUE_SECTION, refusal.reason(),
                "an unclosed guarded section refuses the render");
    }

    @Test
    @DisplayName("a profile value that carries a raw token is a refusal")
    void refusesAResidualRawToken() {
        var profile = loaded(ProfileFixtures.valid().set("/tools/read_file", "{{model}} tail"));

        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{tool:read_file}}", profile,
                TechniqueStates.none()));

        assertAll(
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.RESIDUAL_PLACEHOLDER, refusal.reason(),
                        "a raw token in a profile value is a refusal"),
                () -> assertEquals("{{model}}", refusal.token(), "the residual token stops at its closing braces"));
    }

    @Test
    @DisplayName("a template defect is logged as PM_CORE-201 naming the template")
    void logsTheTemplateDefect() {
        HarnessProfileRenderer.render(TEMPLATE, "{{tool:teleport}}", loaded(ProfileFixtures.valid()),
                TechniqueStates.none());

        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.ERROR,
                ERROR.TEMPLATE_DEFECT.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.ERROR, TEMPLATE);
    }

    @Test
    @DisplayName("a stray idiom close is a malformed idiom section naming template and token")
    void refusesAStrayIdiomClose() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "x{{/idiom}}",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(TEMPLATE, refusal.template(), "the refusal names the template"),
                () -> assertEquals("{{/idiom}}", refusal.token(), "the refusal names the token"),
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION, refusal.reason(),
                        "the reason is a malformed idiom section"));
    }

    @Test
    @DisplayName("a blank idiom name is a malformed idiom section")
    void refusesABlankIdiomName() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{#idiom:}}x{{/idiom}}",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(TEMPLATE, refusal.template(), "the refusal names the template"),
                () -> assertEquals("{{#idiom:}}", refusal.token(), "the refusal names the empty token"),
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION, refusal.reason(),
                        "a blank idiom name refuses the render"));
    }

    @Test
    @DisplayName("an idiom marker without its colon is a malformed idiom section")
    void refusesAnIdiomMarkerWithoutColon() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{#idiom}}x{{/idiom}}",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(TEMPLATE, refusal.template(), "the refusal names the template"),
                () -> assertEquals("{{#idiom}}", refusal.token(), "the refusal names the marker token"),
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION, refusal.reason(),
                        "an idiom marker without a colon is malformed"));
    }

    @Test
    @DisplayName("an unclosed idiom marker is a malformed idiom section")
    void refusesAnUnclosedIdiomMarker() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "before {{#idiom:greet",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(TEMPLATE, refusal.template(), "the refusal names the template"),
                () -> assertEquals("{{#idiom:greet", refusal.token(), "the refusal names the remainder"),
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION, refusal.reason(),
                        "an unclosed idiom marker is malformed"));
    }

    @Test
    @DisplayName("an unclosed idiom span is a malformed idiom section")
    void refusesAnUnclosedIdiomSpan() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{#idiom:greet}} text",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(TEMPLATE, refusal.template(), "the refusal names the template"),
                () -> assertEquals("{{#idiom:greet}}", refusal.token(), "the refusal names the open token"),
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION, refusal.reason(),
                        "an unclosed idiom span refuses the render"));
    }

    @Test
    @DisplayName("a nested idiom span is a malformed idiom section")
    void refusesANestedIdiomSpan() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE,
                "{{#idiom:a}}x{{#idiom:b}}y{{/idiom}}z{{/idiom}}",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(TEMPLATE, refusal.template(), "the refusal names the template"),
                () -> assertEquals("{{#idiom:b}}", refusal.token(), "the refusal names the nested token"),
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION, refusal.reason(),
                        "a nested idiom span refuses the render"));
    }

    @Test
    @DisplayName("an idiom inside a technique span is a malformed idiom section")
    void refusesAnIdiomInsideATechniqueSpan() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE,
                "{{#technique:java-25}}x{{#idiom:greet}}y{{/idiom}}{{/technique}}",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(TEMPLATE, refusal.template(), "the refusal names the template"),
                () -> assertEquals("{{#idiom:greet}}", refusal.token(), "the refusal names the idiom token"),
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION, refusal.reason(),
                        "an idiom inside a technique span is refused"));
    }

    @Test
    @DisplayName("a technique inside an idiom span is a malformed technique section")
    void refusesATechniqueInsideAnIdiomSpan() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE,
                "{{#idiom:greet}}x{{#technique:java-25}}y{{/technique}}{{/idiom}}",
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(TEMPLATE, refusal.template(), "the refusal names the template"),
                () -> assertEquals("{{#technique:java-25}}", refusal.token(),
                        "the refusal names the technique token"),
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_TECHNIQUE_SECTION, refusal.reason(),
                        "a technique inside an idiom span is refused"));
    }

    @Test
    @DisplayName("a rewrite idiom without a replacement is a member-absent refusal")
    void refusesARewriteWithoutAReplacement() {
        var profile = loaded(ProfileFixtures.valid()
                .set("/tools/idioms", Map.of("greet", Map.of("disposition", "rewrite"))));

        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE,
                "{{#idiom:greet}}canonical{{/idiom}}", profile, TechniqueStates.none()));

        assertAll(
                () -> assertEquals(TEMPLATE, refusal.template(), "the refusal names the template"),
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.MEMBER_ABSENT, refusal.reason(),
                        "a rewrite without a replacement is member-absent"),
                () -> assertEquals("{{#idiom:greet}}", refusal.token(), "the refusal names the idiom token"));
    }
}
