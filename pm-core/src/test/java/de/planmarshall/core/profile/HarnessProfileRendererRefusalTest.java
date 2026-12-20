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
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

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

    static Stream<Arguments> literalOpeningBraces() {
        return Stream.of(
                Arguments.of("unclosed", "literal {{ is reserved", "{{ is reserved",
                        RenderOutcome.RenderRefusal.Reason.UNCLOSED_TOKEN),
                Arguments.of("closed unknown", "literal {{not_a_token}} is reserved", "{{not_a_token}}",
                        RenderOutcome.RenderRefusal.Reason.UNKNOWN_PLACEHOLDER));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("literalOpeningBraces")
    @DisplayName("a literal {{ has no escape and refuses the render")
    void refusesALiteralOpeningBraces(String label, String template, String token,
            RenderOutcome.RenderRefusal.Reason reason) {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, template,
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(reason, refusal.reason(), "the literal opening braces are refused"),
                () -> assertEquals(token, refusal.token(), "the refusal names the literal token"));
    }

    @Test
    @DisplayName("an unclosed placeholder near the start of a large template keeps a bounded token")
    void boundsTheTokenOfAnUnclosedPlaceholder() {
        // the bound the refusal carries is the contract: 256 characters, never the whole remainder
        var tokenBound = 256;
        var template = "{{" + "x".repeat(4_096) + " tail";
        var boundedToken = template.substring(0, tokenBound);

        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, template,
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.UNCLOSED_TOKEN, refusal.reason(),
                        "the large template is refused as an unclosed token"),
                () -> assertEquals(boundedToken, refusal.token(), "the refusal keeps the bounded token"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.ERROR,
                ERROR.TEMPLATE_DEFECT.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.ERROR,
                "Template '" + TEMPLATE + "' refused at '" + boundedToken + "': unclosed_token");
    }

    @Test
    @DisplayName("a large closed token keeps a bounded token in the refusal and the log")
    void boundsTheTokenOfALargeClosedToken() {
        var tokenBound = 256;
        var template = "{{" + "x".repeat(4_096) + "}}";
        var boundedToken = template.substring(0, tokenBound);

        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, template,
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.UNKNOWN_PLACEHOLDER, refusal.reason(),
                        "the large closed token is refused as unknown"),
                () -> assertEquals(boundedToken, refusal.token(), "the refusal keeps the bounded closed token"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.ERROR,
                ERROR.TEMPLATE_DEFECT.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.ERROR,
                "Template '" + TEMPLATE + "' refused at '" + boundedToken + "': unknown_placeholder");
    }

    @Test
    @DisplayName("the refusal token bound does not split a supplementary character at index 255")
    void boundDoesNotSplitASupplementaryCharacter() {
        var template = "{{" + "x".repeat(253) + "\uD83D\uDE00" + "y".repeat(100) + "}}";

        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, template,
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(RenderOutcome.RenderRefusal.Reason.UNKNOWN_PLACEHOLDER, refusal.reason(),
                        "the large closed token is refused as unknown"),
                () -> assertEquals(template.substring(0, 255), refusal.token(),
                        "the bound stops before the supplementary pair, never splitting it"));
    }

    @Test
    @DisplayName("a BMP character at index 255 is kept whole as the control of the surrogate bound")
    void boundKeepsABmpControlCharacter() {
        var template = "{{" + "x".repeat(253) + "\u00E9" + "y".repeat(100) + "}}";

        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, template,
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertEquals(template.substring(0, 256), refusal.token(),
                "a BMP character at index 255 is kept whole in the 256-unit bound");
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

    static Stream<Arguments> malformedIdiomMarkers() {
        return Stream.of(
                Arguments.of("stray close", "x{{/idiom}}", "{{/idiom}}",
                        RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION),
                Arguments.of("blank name", "{{#idiom:}}x{{/idiom}}", "{{#idiom:}}",
                        RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION),
                Arguments.of("marker without colon", "{{#idiom}}x{{/idiom}}", "{{#idiom}}",
                        RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION),
                Arguments.of("unclosed opening marker", "before {{#idiom:greet", "{{#idiom:greet",
                        RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION),
                Arguments.of("incomplete opening marker", "before {{#idiom", "{{#idiom",
                        RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION),
                Arguments.of("incomplete closing marker", "before {{/idiom", "{{/idiom",
                        RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION),
                Arguments.of("unclosed span", "{{#idiom:greet}} text", "{{#idiom:greet}}",
                        RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION),
                Arguments.of("nested span", "{{#idiom:a}}x{{#idiom:b}}y{{/idiom}}z{{/idiom}}", "{{#idiom:b}}",
                        RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION),
                Arguments.of("idiom inside technique",
                        "{{#technique:java-25}}x{{#idiom:greet}}y{{/idiom}}{{/technique}}", "{{#idiom:greet}}",
                        RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION),
                Arguments.of("technique inside idiom",
                        "{{#idiom:greet}}x{{#technique:java-25}}y{{/technique}}{{/idiom}}",
                        "{{#technique:java-25}}",
                        RenderOutcome.RenderRefusal.Reason.MALFORMED_TECHNIQUE_SECTION));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedIdiomMarkers")
    @DisplayName("a malformed or nested marker is refused naming template, token and reason")
    void refusesAMalformedIdiomMarker(String label, String template, String token,
            RenderOutcome.RenderRefusal.Reason reason) {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, template,
                loaded(ProfileFixtures.valid()), TechniqueStates.none()));

        assertAll(
                () -> assertEquals(TEMPLATE, refusal.template(), "the refusal names the template"),
                () -> assertEquals(token, refusal.token(), "the refusal names the token"),
                () -> assertEquals(reason, refusal.reason(), "the refusal carries the closed reason"));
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
