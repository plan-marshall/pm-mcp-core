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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.log.CoreLogMessages.ERROR;

/**
 * The renderer's contract (Harness Profiles § Normative Placeholder Syntax, § Rendering Invariants, § Calibration
 * Decision): the whole placeholder table resolves from each shipped profile, a token that does not resolve is a refusal
 * with the template defect logged, two renders of one template vary only inside the resolved spans, and the digest
 * covers exactly the rendered bytes and the technique precondition.
 * <p>
 * The placeholder tokens, the four profile names, the technique markers and the shipped profile documents are the
 * contract the test reads: they are specification strings and the release's own documents, not generated data.
 */
@EnableTestLogger
@DisplayName("HarnessProfileRenderer")
class HarnessProfileRendererTest {

    // the template name a refusal and the log line carry; a fixture value, not a harness
    private static final String TEMPLATE = "acme-skill";
    // a skill URI of the notation's contract, never resolved against a catalogue here
    private static final String SKILL_URI = "skill://pm/domain/java/testing";
    private static final String GUARDED = "Intro\n{{#technique:java-25}}\nUse Java 25.\n{{/technique}}\nOutro";

    static Stream<String> fourProfiles() {
        return Stream.of("claude", "opencode", "antigravity", "codex");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fourProfiles")
    @DisplayName("every tool placeholder resolves from the shipped profile document")
    void resolvesTheWholeToolTable(String harnessId) {
        var profile = shipped(harnessId);
        var tools = profile.document().member("tools").orElseThrow();
        var checks = new ArrayList<Executable>();
        for (var placeholder : ToolPlaceholder.values()) {
            var expected = tools.member(placeholder.member()).flatMap(JsonNode::text).orElseThrow();
            var outcome = HarnessProfileRenderer.render(TEMPLATE, "{{tool:" + placeholder.member() + "}}", profile,
                    TechniqueStates.none());
            checks.add(() -> assertAll(
                    () -> assertInstanceOf(RenderOutcome.Rendered.class, outcome,
                            "the tool placeholder resolves for " + placeholder.member()),
                    () -> assertEquals(expected, text(outcome), "the resolution is the profile's tool name")));
        }
        assertAll(checks);
    }

    @Test
    @DisplayName("the claude column resolves to the normative resolution table")
    void resolvesTheNormativeClaudeColumn() {
        // The measured claude column of Harness Profiles § Normative Placeholder Syntax, which the shipped document
        // matches; the antigravity and codex columns are provisional, and opencode.ask_user drifts (pinned by
        // resolvesTheNormativeOpencodeColumn); see the PR body.
        var normative = Map.of(
                ToolPlaceholder.READ_FILE, "Read",
                ToolPlaceholder.WRITE_FILE, "Write",
                ToolPlaceholder.EDIT_FILE, "Edit",
                ToolPlaceholder.SEARCH_CODE, "Grep",
                ToolPlaceholder.FIND_FILES, "Glob",
                ToolPlaceholder.RUN_SHELL, "Bash",
                ToolPlaceholder.ASK_USER, "AskUserQuestion");
        var profile = shipped("claude");
        var checks = new ArrayList<Executable>();
        normative.forEach((placeholder, expected) -> checks.add(() -> assertEquals(expected,
                text(HarnessProfileRenderer.render(TEMPLATE, "{{tool:" + placeholder.member() + "}}", profile,
                        TechniqueStates.none())),
                "the claude column resolves as the specification states")));
        assertAll(checks);
    }

    @Test
    @DisplayName("the opencode column matches the table but for the known ask_user drift")
    void resolvesTheNormativeOpencodeColumn() {
        // The measured opencode column of Harness Profiles § Normative Placeholder Syntax. The shipped pm-api profile
        // names `ask` for ask_user where the table (and the ask-user-withheld table) says `question`; that data cell is
        // owed to pm-mcp-clients/pm-api and is pinned here, so this test flips when the profile is corrected.
        var normative = Map.of(
                ToolPlaceholder.READ_FILE, "read",
                ToolPlaceholder.WRITE_FILE, "write",
                ToolPlaceholder.EDIT_FILE, "edit",
                ToolPlaceholder.SEARCH_CODE, "grep",
                ToolPlaceholder.FIND_FILES, "glob",
                ToolPlaceholder.RUN_SHELL, "bash");
        var profile = shipped("opencode");
        var checks = new ArrayList<Executable>();
        normative.forEach((placeholder, expected) -> checks.add(() -> assertEquals(expected,
                text(HarnessProfileRenderer.render(TEMPLATE, "{{tool:" + placeholder.member() + "}}", profile,
                        TechniqueStates.none())),
                "the opencode column resolves as the specification states")));
        var askUser = profile.document().member("tools").flatMap(node -> node.member("ask_user"))
                .flatMap(JsonNode::text).orElseThrow();
        checks.add(() -> assertEquals("ask", askUser, "the ask_user cell is the known pm-api drift"));
        assertAll(checks);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fourProfiles")
    @DisplayName("the skill-load directive names the skill it loads")
    void resolvesASkillLoadDirective(String harnessId) {
        var profile = shipped(harnessId);
        var directive = profile.document().member("skill_loading")
                .flatMap(node -> node.member("load_directive_template"))
                .flatMap(JsonNode::text).orElseThrow();

        var outcome = HarnessProfileRenderer.render(TEMPLATE, "{{skill_load:" + SKILL_URI + "}}", profile,
                TechniqueStates.none());

        assertEquals(directive.replace("{{uri}}", SKILL_URI), text(outcome),
                "the rendered directive names the skill URI");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fourProfiles")
    @DisplayName("the ask-user placeholder names the harness's own question tool")
    void resolvesTheAskUserTool(String harnessId) {
        var profile = shipped(harnessId);
        var expected = profile.document().member("tools").flatMap(node -> node.member("ask_user"))
                .flatMap(JsonNode::text).orElseThrow();

        var outcome = HarnessProfileRenderer.render(TEMPLATE, "{{tool:ask_user}}", profile, TechniqueStates.none());

        assertEquals(expected, text(outcome), "ask_user resolves to the harness's question tool");
    }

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
    @DisplayName("a completed render carries no raw placeholder")
    void completedRenderCarriesNoRawToken() {
        var template = "{{tool:read_file}} and {{tool:write_file}} and {{skill_load:" + SKILL_URI + "}}";

        var rendered = text(HarnessProfileRenderer.render(TEMPLATE, template, shipped("claude"),
                TechniqueStates.none()));

        assertFalse(rendered.contains("{{"), "no raw placeholder reaches the output");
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
    @DisplayName("two renders of one template differ only inside the resolved spans")
    void variesOnlyInsideTheResolvedSpans() {
        var claude = shipped("claude");
        var opencode = shipped("opencode");
        var literals = List.of("", " L1 ", "", " L2 ", " L3 ", " L4 ", " L5 ", " L6 ", " L7 ");
        var template = interleave(literals);
        var claudeValues = resolvedValues(claude);
        var opencodeValues = resolvedValues(opencode);

        var claudeText = text(HarnessProfileRenderer.render(TEMPLATE, template, claude, TechniqueStates.none()));
        var opencodeText = text(HarnessProfileRenderer.render(TEMPLATE, template, opencode, TechniqueStates.none()));
        var edgeLiterals = List.of("", "", "");
        var edgeTemplate = "{{tool:read_file}}{{tool:write_file}}";
        var edgeClaudeText = text(HarnessProfileRenderer.render(TEMPLATE, edgeTemplate, claude,
                TechniqueStates.none()));
        var edgeOpencodeText = text(HarnessProfileRenderer.render(TEMPLATE, edgeTemplate, opencode,
                TechniqueStates.none()));

        assertAll(
                () -> assertEquals(String.join("", literals), strip(claudeText, literals, claudeValues),
                        "the claude render varies only the resolved spans"),
                () -> assertEquals(String.join("", literals), strip(opencodeText, literals, opencodeValues),
                        "the opencode render varies only the resolved spans"),
                () -> assertEquals(strip(claudeText, literals, claudeValues),
                        strip(opencodeText, literals, opencodeValues), "both renders keep the identical literal text"),
                () -> assertEquals("", strip(edgeClaudeText, edgeLiterals, claudeValues.subList(0, 2)),
                        "a start-and-end placeholder keeps no literal text"),
                () -> assertEquals("", strip(edgeOpencodeText, edgeLiterals, opencodeValues.subList(0, 2)),
                        "a start-and-end placeholder keeps no literal text"));
    }

    @Test
    @DisplayName("the rendered bytes cannot be changed from outside")
    void renderedBytesAreDefensive() {
        var outcome = rendered(HarnessProfileRenderer.render(TEMPLATE, "{{tool:read_file}}", shipped("claude"),
                TechniqueStates.none()));
        var before = outcome.bytes()[0];
        var copy = outcome.bytes();
        copy[0] = (byte) (before + 1);

        assertEquals(before, outcome.bytes()[0], "the record keeps its own copy of the bytes");
    }

    @Test
    @DisplayName("a rendered value keeps a copy of the bytes it was built from")
    void renderedKeepsACopyOfTheConstructorBytes() {
        var source = "Read".getBytes(UTF_8);
        var outcome = new RenderOutcome.Rendered(source, "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        source[0] = 'X';

        assertEquals("Read", new String(outcome.bytes(), UTF_8), "the record copies the constructor bytes");
    }

    @Test
    @DisplayName("the digest is stable over two renders of unchanged bytes")
    void digestIsStable() {
        var first = rendered(HarnessProfileRenderer.render(TEMPLATE, "{{tool:read_file}}", shipped("claude"),
                TechniqueStates.none()));
        var second = rendered(HarnessProfileRenderer.render(TEMPLATE, "{{tool:read_file}}", shipped("claude"),
                TechniqueStates.none()));

        assertAll(
                () -> assertEquals(first.digest(), second.digest(), "two unchanged renders share a digest"),
                () -> assertArrayEquals(first.bytes(), second.bytes(), "two unchanged renders share their bytes"));
    }

    @Test
    @DisplayName("the digest changes when a resolved value changes")
    void digestChangesWithAResolvedValue() {
        var claude = rendered(HarnessProfileRenderer.render(TEMPLATE, "{{tool:read_file}}", shipped("claude"),
                TechniqueStates.none()));
        var opencode = rendered(HarnessProfileRenderer.render(TEMPLATE, "{{tool:read_file}}", shipped("opencode"),
                TechniqueStates.none()));

        assertAll(
                () -> assertFalse(Arrays.equals(claude.bytes(), opencode.bytes()), "the resolved spans differ"),
                () -> assertNotEquals(claude.digest(), opencode.digest(), "a changed value changes the digest"));
    }

    @Test
    @DisplayName("the digest covers only the rendered bytes")
    void digestCoversOnlyTheRenderedBytes() {
        var outcome = rendered(HarnessProfileRenderer.render(TEMPLATE, "{{tool:read_file}} plus text",
                shipped("claude"), TechniqueStates.none()));

        assertEquals(sha256(outcome.bytes()), outcome.digest(), "the digest is the SHA-256 of the bytes");
    }

    @Test
    @DisplayName("an input that the template does not render leaves the digest unchanged")
    void digestIgnoresUnrenderedInputs() {
        var document = shipped("claude").document();
        var bytes = shipped("claude").bytes();
        var same = LoadedProfile.builder().harnessId("claude").kind(ProfileSetKind.SHIPPED).document(document)
                .bytes(bytes).state(LoadedProfile.State.VERIFIED).build();
        var other = LoadedProfile.builder().harnessId("other").kind(ProfileSetKind.MACHINE).document(document)
                .bytes(bytes).state(LoadedProfile.State.VERIFIED_ON_OTHER_BUILD).build();

        assertEquals(rendered(HarnessProfileRenderer.render(TEMPLATE, "{{tool:read_file}}", same,
                        TechniqueStates.none())).digest(),
                rendered(HarnessProfileRenderer.render(TEMPLATE, "{{tool:read_file}}", other,
                        TechniqueStates.none())).digest(),
                "the digest covers the rendered bytes alone");
    }

    @Test
    @DisplayName("an unmet precondition renders the marker in place of the guarded span")
    void rendersTheMarkerForAnUnmetPrecondition() {
        var rendered = text(HarnessProfileRenderer.render(TEMPLATE, GUARDED, shipped("claude"),
                TechniqueStates.none()));

        assertEquals("Intro\n" + HarnessProfileRenderer.TECHNIQUE_NOT_ADOPTED_MARKER + "\nOutro", rendered,
                "the guarded span becomes the marker");
    }

    @Test
    @DisplayName("a met precondition renders the guarded span as it stands")
    void keepsTheBindingWordingForAMetPrecondition() {
        var states = TechniqueStates.of(Map.of("java-25", true));

        var rendered = text(HarnessProfileRenderer.render(TEMPLATE, GUARDED, shipped("claude"), states));

        assertEquals("Intro\n\nUse Java 25.\n\nOutro", rendered, "a met precondition keeps the wording");
    }

    @Test
    @DisplayName("the precondition result enters the digest")
    void preconditionEntersTheDigest() {
        var template = "A{{#technique:java-25}}B{{/technique}}C";
        var met = rendered(HarnessProfileRenderer.render(TEMPLATE, template, shipped("claude"),
                TechniqueStates.of(Map.of("java-25", true))));
        var unmet = rendered(HarnessProfileRenderer.render(TEMPLATE, template, shipped("claude"),
                TechniqueStates.none()));

        assertAll(
                () -> assertEquals("ABC", new String(met.bytes(), UTF_8), "a met precondition keeps the span"),
                () -> assertEquals("A" + HarnessProfileRenderer.TECHNIQUE_NOT_ADOPTED_MARKER + "C",
                        new String(unmet.bytes(), UTF_8), "an unmet precondition renders the marker"),
                () -> assertNotEquals(met.digest(), unmet.digest(), "the precondition enters the digest"));
    }

    @Test
    @DisplayName("an unclosed guarded section is a refusal")
    void refusesAnUnclosedGuardedSection() {
        var refusal = refusal(HarnessProfileRenderer.render(TEMPLATE, "{{#technique:java-25}} text",
                shipped("claude"), TechniqueStates.none()));

        assertEquals(RenderOutcome.RenderRefusal.Reason.MALFORMED_TECHNIQUE_SECTION, refusal.reason(),
                "an unclosed guarded section refuses the render");
    }

    /** @return the profile a shipped document validates to, bound as the release ships it */
    private static LoadedProfile shipped(String harnessId) {
        var document = Optional.ofNullable(ShippedProfiles.read().shipped().get(harnessId))
                .orElseThrow(() -> new IllegalStateException("the release ships " + harnessId));
        return LoadedProfile.builder().harnessId(harnessId).kind(ProfileSetKind.SHIPPED)
                .document(JsonDocument.parse(document.document(), "profiles/" + harnessId + ".json"))
                .bytes(document.document()).state(LoadedProfile.State.VERIFIED).build();
    }

    private static LoadedProfile loaded(ProfileFixtures.ProfileFixture fixture) {
        return LoadedProfile.builder().harnessId("acme-cli").kind(ProfileSetKind.SHIPPED).document(fixture.tree())
                .bytes(fixture.bytes()).state(LoadedProfile.State.VERIFIED).build();
    }

    private static RenderOutcome.Rendered rendered(RenderOutcome outcome) {
        return assertInstanceOf(RenderOutcome.Rendered.class, outcome, "the template renders to bytes");
    }

    private static RenderOutcome.RenderRefusal refusal(RenderOutcome outcome) {
        return assertInstanceOf(RenderOutcome.RenderRefusal.class, outcome, "the template does not render");
    }

    private static String text(RenderOutcome outcome) {
        return new String(rendered(outcome).bytes(), UTF_8);
    }

    /** @return the template with every tool placeholder and the skill-load placeholder, between the literals */
    private static String interleave(List<String> literals) {
        var template = new StringBuilder();
        var placeholders = placeholders();
        for (var index = 0; index < placeholders.size(); index++) {
            template.append(literals.get(index)).append(placeholders.get(index));
        }
        return template.append(literals.get(placeholders.size())).toString();
    }

    private static List<String> placeholders() {
        var placeholders = new ArrayList<String>();
        for (var placeholder : ToolPlaceholder.values()) {
            placeholders.add("{{tool:" + placeholder.member() + "}}");
        }
        placeholders.add("{{skill_load:" + SKILL_URI + "}}");
        return placeholders;
    }

    private static List<String> resolvedValues(LoadedProfile profile) {
        var tools = profile.document().member("tools").orElseThrow();
        var directive = profile.document().member("skill_loading")
                .flatMap(node -> node.member("load_directive_template"))
                .flatMap(JsonNode::text).orElseThrow();
        var values = new ArrayList<String>();
        for (var placeholder : ToolPlaceholder.values()) {
            values.add(tools.member(placeholder.member()).flatMap(JsonNode::text).orElseThrow());
        }
        values.add(directive.replace("{{uri}}", SKILL_URI));
        return values;
    }

    /** Removes every resolved span in place and returns the literals alone. */
    private static String strip(String rendered, List<String> literals, List<String> values) {
        var result = new StringBuilder();
        var index = 0;
        for (var position = 0; position < literals.size(); position++) {
            var literal = literals.get(position);
            assertTrue(rendered.startsWith(literal, index), "the literal sits where the template put it");
            result.append(literal);
            index += literal.length();
            if (position < values.size()) {
                assertTrue(rendered.startsWith(values.get(position), index), "the resolved span follows its literal");
                index += values.get(position).length();
            }
        }
        assertEquals(rendered.length(), index, "the render ends after the last literal");
        return result.toString();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JDK provides no SHA-256", e);
        }
    }
}
