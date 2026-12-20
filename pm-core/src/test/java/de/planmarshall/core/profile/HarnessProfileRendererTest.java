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

import static de.planmarshall.core.profile.RendererTestSupport.GUARDED;
import static de.planmarshall.core.profile.RendererTestSupport.SKILL_URI;
import static de.planmarshall.core.profile.RendererTestSupport.TEMPLATE;
import static de.planmarshall.core.profile.RendererTestSupport.interleave;
import static de.planmarshall.core.profile.RendererTestSupport.loaded;
import static de.planmarshall.core.profile.RendererTestSupport.rendered;
import static de.planmarshall.core.profile.RendererTestSupport.resolvedValues;
import static de.planmarshall.core.profile.RendererTestSupport.sha256;
import static de.planmarshall.core.profile.RendererTestSupport.shipped;
import static de.planmarshall.core.profile.RendererTestSupport.strip;
import static de.planmarshall.core.profile.RendererTestSupport.text;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The renderer's resolution and measurement contract (Harness Profiles § Normative Placeholder Syntax, § Rendering
 * Invariants, § Calibration Decision): the whole placeholder table resolves from each shipped profile, two renders vary
 * only inside the resolved spans, the digest covers exactly the rendered bytes, and the technique precondition enters it.
 * The refusals are in {@link HarnessProfileRendererRefusalTest}.
 * <p>
 * The placeholder tokens, the four profile names, the technique markers and the shipped profile documents are the
 * contract the test reads: they are specification strings and the release's own documents, not generated data.
 */
@DisplayName("HarnessProfileRenderer")
class HarnessProfileRendererTest {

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
                    () -> assertEquals(expected, text(outcome),
                            "the tool placeholder resolves for " + placeholder.member())));
        }
        assertAll(checks);
    }

    @Test
    @DisplayName("the claude column resolves to the normative resolution table")
    void resolvesTheNormativeClaudeColumn() {
        // The measured claude column of Harness Profiles § Normative Placeholder Syntax, which the shipped document
        // matches; the antigravity and codex columns are provisional and drift in named cells, as does
        // opencode.ask_user (pinned by the resolvesTheNormative* tests); see the PR body.
        var table = Map.of(
                ToolPlaceholder.READ_FILE, "Read",
                ToolPlaceholder.WRITE_FILE, "Write",
                ToolPlaceholder.EDIT_FILE, "Edit",
                ToolPlaceholder.SEARCH_CODE, "Grep",
                ToolPlaceholder.FIND_FILES, "Glob",
                ToolPlaceholder.RUN_SHELL, "Bash",
                ToolPlaceholder.ASK_USER, "AskUserQuestion");
        assertColumnMatchesTable("claude", table, Map.of());
    }

    @Test
    @DisplayName("the opencode column matches the table but for the known ask_user drift")
    void resolvesTheNormativeOpencodeColumn() {
        // The measured opencode column of Harness Profiles § Normative Placeholder Syntax. The shipped pm-api profile
        // names `ask` for ask_user where the table (and the ask-user-withheld table) says `question`; that data cell is
        // owed to pm-mcp-clients/pm-api and is pinned here, so this test flips when the profile is corrected and this
        // repository then updates or removes the pin in the same pair.
        var table = Map.of(
                ToolPlaceholder.READ_FILE, "read",
                ToolPlaceholder.WRITE_FILE, "write",
                ToolPlaceholder.EDIT_FILE, "edit",
                ToolPlaceholder.SEARCH_CODE, "grep",
                ToolPlaceholder.FIND_FILES, "glob",
                ToolPlaceholder.RUN_SHELL, "bash");
        assertColumnMatchesTable("opencode", table, Map.of(ToolPlaceholder.ASK_USER, "ask"));
    }

    @Test
    @DisplayName("the antigravity column matches the provisional table but for the known pm-api drift")
    void resolvesTheNormativeAntigravityColumn() {
        // The provisional antigravity column of Harness Profiles § Normative Placeholder Syntax. The shipped pm-api
        // profile names `write_file` and `ask_user` where the table says `write_to_file` and `ask_question`; those
        // two cells are owed to pm-mcp-clients/pm-api and are pinned here. A corrected pm-api turns this pin red and
        // this repository then updates or removes the pin in the same pair.
        var table = Map.of(
                ToolPlaceholder.READ_FILE, "view_file",
                ToolPlaceholder.EDIT_FILE, "replace_file_content",
                ToolPlaceholder.SEARCH_CODE, "grep_search",
                ToolPlaceholder.FIND_FILES, "find_by_name",
                ToolPlaceholder.RUN_SHELL, "run_command");
        var drift = Map.of(ToolPlaceholder.WRITE_FILE, "write_file", ToolPlaceholder.ASK_USER, "ask_user");
        assertColumnMatchesTable("antigravity", table, drift);
    }

    @Test
    @DisplayName("the codex column matches the provisional table but for the known pm-api drift")
    void resolvesTheNormativeCodexColumn() {
        // The provisional codex column of Harness Profiles § Normative Placeholder Syntax. The shipped pm-api profile
        // drifts in five cells: write_file (table apply_patch for write_file), grep (table grep_files), list_files
        // (table list_dir), shell (table exec_command) and ask_user (table request_user_input); those cells are owed
        // to pm-mcp-clients/pm-api and are pinned here. A corrected pm-api turns this pin red and this repository then
        // updates or removes the pin in the same pair.
        var table = Map.of(
                ToolPlaceholder.READ_FILE, "read_file",
                ToolPlaceholder.EDIT_FILE, "apply_patch");
        var drift = Map.of(
                ToolPlaceholder.WRITE_FILE, "write_file",
                ToolPlaceholder.SEARCH_CODE, "grep",
                ToolPlaceholder.FIND_FILES, "list_files",
                ToolPlaceholder.RUN_SHELL, "shell",
                ToolPlaceholder.ASK_USER, "ask_user");
        assertColumnMatchesTable("codex", table, drift);
    }

    /**
     * Asserts one profile's column against the golden table values and its explicit drift entries; every
     * {@link ToolPlaceholder} member must be named by exactly one of the two maps.
     */
    private static void assertColumnMatchesTable(String harnessId, Map<ToolPlaceholder, String> table,
            Map<ToolPlaceholder, String> drift) {
        var profile = shipped(harnessId);
        var tools = profile.document().member("tools").orElseThrow();
        var checks = new ArrayList<Executable>();
        for (var placeholder : ToolPlaceholder.values()) {
            var tableValue = table.get(placeholder);
            var driftValue = drift.get(placeholder);
            var member = placeholder.member();
            checks.add(() -> assertNotEquals(tableValue == null, driftValue == null,
                    "the cell is named once: " + member));
            if (tableValue != null) {
                checks.add(() -> assertEquals(tableValue,
                        text(HarnessProfileRenderer.render(TEMPLATE, "{{tool:" + member + "}}", profile,
                                TechniqueStates.none())),
                        "the table column matches: " + member));
            } else if (driftValue != null) {
                checks.add(() -> assertEquals(driftValue,
                        tools.member(member).flatMap(JsonNode::text).orElseThrow(),
                        "the known drift holds (a corrected pm-api turns this pin red; this repository updates or "
                                + "removes the pin in the same pair): " + member));
            }
        }
        assertAll(checks);
    }

    @Test
    @DisplayName("a drift pin failure names the corrected pm-api and the re-pin or removal remedy")
    void driftPinFailureNamesTheRemedy() {
        var failure = assertThrows(AssertionError.class,
                () -> assertColumnMatchesTable("antigravity",
                        Map.of(ToolPlaceholder.READ_FILE, "view_file",
                                ToolPlaceholder.EDIT_FILE, "replace_file_content",
                                ToolPlaceholder.SEARCH_CODE, "grep_search",
                                ToolPlaceholder.FIND_FILES, "find_by_name",
                                ToolPlaceholder.RUN_SHELL, "run_command"),
                        Map.of(ToolPlaceholder.WRITE_FILE, "corrected-value",
                                ToolPlaceholder.ASK_USER, "ask_user")),
                "a changed cell fails the drift pin");

        assertTrue(failure.getMessage() != null && failure.getMessage().contains("corrected pm-api"),
                "the pin failure says a corrected pm-api turns the pin red");
        assertTrue(failure.getMessage().contains("updates or removes the pin"),
                "the pin failure names the re-pin or removal remedy");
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
    @DisplayName("a completed render carries no raw placeholder")
    void completedRenderCarriesNoRawToken() {
        var template = "{{tool:read_file}} and {{tool:write_file}} and {{skill_load:" + SKILL_URI + "}}";

        var rendered = text(HarnessProfileRenderer.render(TEMPLATE, template, shipped("claude"),
                TechniqueStates.none()));

        assertFalse(rendered.contains("{{"), "no raw placeholder reaches the output");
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

    static Stream<Arguments> dispositionVariants() {
        return Stream.of(
                Arguments.of("rewrite", rewriteIdiom("say hi to the user"), "before say hi to the user after"),
                Arguments.of("preserve", plainIdiom("preserve"), "before " + CANONICAL_IDIOM_TEXT + " after"),
                Arguments.of("omit", plainIdiom("omit"), "before  after"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("dispositionVariants")
    @DisplayName("each idiom disposition renders its variant between the same literals")
    void rendersEachIdiomDisposition(String disposition, Map<String, Object> idioms, String expected) {
        var profile = loaded(ProfileFixtures.valid().set("/tools/idioms", idioms));

        var rendered = text(HarnessProfileRenderer.render(TEMPLATE,
                "before " + idiomSpan(CANONICAL_IDIOM_TEXT) + " after", profile, TechniqueStates.none()));

        assertEquals(expected, rendered, "the idiom disposition renders its variant");
    }

    @Test
    @DisplayName("an idiom the profile does not declare renders its canonical text")
    void rendersTheCanonicalTextForAnUndeclaredIdiom() {
        var profile = loaded(ProfileFixtures.valid());

        var rendered = text(HarnessProfileRenderer.render(TEMPLATE, idiomSpan(CANONICAL_IDIOM_TEXT), profile,
                TechniqueStates.none()));

        assertEquals(CANONICAL_IDIOM_TEXT, rendered, "an undeclared idiom renders its canonical text");
    }

    @Test
    @DisplayName("a declared idiom name outside the lower-case grammar renders")
    void rendersAnIdiomNameOutsideTheOldGrammar() {
        var profile = loaded(ProfileFixtures.valid()
                .set("/tools/idioms", Map.of("Say_Hi", Map.of("disposition", "omit"))));

        var rendered = text(HarnessProfileRenderer.render(TEMPLATE,
                "{{#idiom:Say_Hi}}canonical{{/idiom}}", profile, TechniqueStates.none()));

        assertEquals("", rendered, "a declared mixed-case idiom name renders its disposition");
    }

    @Test
    @DisplayName("a template without an idiom span renders as it did")
    void leavesATemplateWithoutAnIdiomSpanUnchanged() {
        var template = "A {{tool:read_file}} B{{#technique:java-25}}C{{/technique}}D";

        var rendered = text(HarnessProfileRenderer.render(TEMPLATE, template, shipped("claude"),
                TechniqueStates.of(Map.of("java-25", true))));

        assertEquals("A Read BCD", rendered, "a template without an idiom span renders as it did");
    }

    @Test
    @DisplayName("the technique and idiom span forms still render as recognised tokens")
    void rendersRecognisedSpanForms() {
        var profile = loaded(ProfileFixtures.valid()
                .set("/tools/idioms", Map.of("greet", Map.of("disposition", "preserve"))));

        var rendered = text(HarnessProfileRenderer.render(TEMPLATE,
                "{{#technique:java-25}}T{{/technique}} {{#idiom:greet}}canonical{{/idiom}}", profile,
                TechniqueStates.of(Map.of("java-25", true))));

        assertEquals("T canonical", rendered, "both recognised span forms still render");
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

    // the idiom name and canonical text are fixture values of the notation under test
    private static final String IDIOM = "greet";
    private static final String CANONICAL_IDIOM_TEXT = "say hello to the user";

    private static Map<String, Object> rewriteIdiom(String replacement) {
        return Map.of(IDIOM, Map.of("disposition", "rewrite", "replacement", replacement));
    }

    private static Map<String, Object> plainIdiom(String disposition) {
        return Map.of(IDIOM, Map.of("disposition", disposition));
    }

    private static String idiomSpan(String canonical) {
        return "{{#idiom:" + IDIOM + "}}" + canonical + "{{/idiom}}";
    }
}
