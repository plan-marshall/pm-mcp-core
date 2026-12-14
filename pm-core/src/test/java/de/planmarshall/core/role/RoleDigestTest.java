/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.LoadedProfile;
import de.planmarshall.core.profile.ProfileSetKind;

/**
 * The two digests of a role follow the graded members only (PM-WORK-1; the hazard is that a record bound to too many or too
 * few members either falls to the conservative fallback for an edit the grading never measured, or stays valid after the
 * model or a skill changed). The table below edits one member of the artifact: a change of {@code count},
 * {@code recycling}, {@code budget_floor_seconds}, {@code context_budget_tokens}, {@code questions}, {@code off_track} or
 * {@code form} changes the configuration digest and keeps the qualification digest; a change of {@code description}
 * changes neither; a change of {@code harness}, {@code model}, {@code effort}, {@code tools}, {@code class}, a skill
 * digest or the harness major.minor changes both; the weights identity changes only the qualification digest.
 */
@EnableGeneratorController
@DisplayName("Role digests")
class RoleDigestTest {

    @BeforeEach
    void reseedFixtures() {
        RoleFixtures.reseed();
    }

    @Test
    @DisplayName("the valid role has two hex digests")
    void digestsAreHex() {
        RoleFixtures.reseed();
        var role = base();

        assertEquals(64, role.configurationDigest().length(), "configuration digest is 64 hex chars");
        assertEquals(64, role.qualificationDigest().length(), "qualification digest is 64 hex chars");
    }

    static Stream<Arguments> edits() {
        return Stream.of(
                Arguments.of("count", (UnaryOperator<RoleFixtures.RoleFixture>) fixture ->
                        fixture.set("/count", Generators.integers(3, 16).next()), true, false),
                Arguments.of("budget_floor_seconds", (UnaryOperator<RoleFixtures.RoleFixture>) fixture ->
                        fixture.set("/budget_floor_seconds", Generators.integers(301, 86_400).next()), true, false),
                Arguments.of("context_budget_tokens", (UnaryOperator<RoleFixtures.RoleFixture>) fixture ->
                                fixture.set("/context_budget_tokens", Generators.integers(10_000, 500_000).next()),
                        true, false),
                Arguments.of("recycling and form", (UnaryOperator<RoleFixtures.RoleFixture>) fixture ->
                        fixture.set("/form", "warm").set("/recycling", map(
                                "idle_wakeups", Generators.integers(1, 100).next(),
                                "token_budget", Generators.integers(10_000, 100_000).next(),
                                "tasks_per_generation", Generators.integers(1, 20).next())), true, false),
                Arguments.of("questions", (UnaryOperator<RoleFixtures.RoleFixture>) fixture ->
                        fixture.set("/questions", map(
                                "hold_seconds", Generators.integers(0, 3_600).next(),
                                "resume_within_seconds", Generators.integers(0, 604_800).next())), true, false),
                Arguments.of("off_track", (UnaryOperator<RoleFixtures.RoleFixture>) fixture ->
                        fixture.set("/off_track", map("repeating", map(
                                "threshold", Generators.integers(1, 5).next(), "action", "nudge"))), true, false),
                Arguments.of("description", (UnaryOperator<RoleFixtures.RoleFixture>) fixture ->
                        fixture.set("/description", Generators.letterStrings(10, 60).next()), false, false),
                Arguments.of("tools", (UnaryOperator<RoleFixtures.RoleFixture>) fixture ->
                        fixture.set("/tools", List.of("pm_wait", "pm_state", "pm_do", "pm_skill", "pm_skill_file",
                                "pm_lsp")), true, true),
                Arguments.of("class", (UnaryOperator<RoleFixtures.RoleFixture>) fixture ->
                        fixture.set("/class", "writer"), true, true));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("edits")
    @DisplayName("an edit changes exactly the digests of its members")
    void editChanges(String member, UnaryOperator<RoleFixtures.RoleFixture> edit, boolean configuration,
            boolean qualification) {
        var fixture = edit.apply(RoleFixtures.valid());
        var base = base();
        var edited = role(fixture.artifact(), RoleFixtures.HARNESS, RoleFixtures.MODEL, new EffortValue(null),
                skills(), "1.4", Optional.empty());

        assertAll(
                () -> assertConfigurationDigest(base.configurationDigest(), edited.configurationDigest(),
                        configuration),
                () -> assertQualificationDigest(base.qualificationDigest(), edited.qualificationDigest(),
                        qualification));
    }

    private record EffectiveEdit(String harness, String model, EffortValue effort, String version,
    Optional<String> weights, boolean configuration, boolean qualification) {
    }

    static Stream<Arguments> effectiveEdits() {
        return Stream.of(
                Arguments.of("harness", (Supplier<EffectiveEdit>) () -> new EffectiveEdit(
                        "h" + Generators.letterStrings(3, 12).next(), RoleFixtures.MODEL, new EffortValue(null),
                        "1.4", Optional.empty(), true, true)),
                Arguments.of("model", (Supplier<EffectiveEdit>) () -> new EffectiveEdit(
                        RoleFixtures.HARNESS, "n" + Generators.letterStrings(3, 12).next(), new EffortValue(null),
                        "1.4", Optional.empty(), true, true)),
                Arguments.of("effort", (Supplier<EffectiveEdit>) () -> new EffectiveEdit(
                        RoleFixtures.HARNESS, RoleFixtures.MODEL, new EffortValue("medium"), "1.4",
                        Optional.empty(), true, true)),
                Arguments.of("harness major.minor", (Supplier<EffectiveEdit>) () -> new EffectiveEdit(
                        RoleFixtures.HARNESS, RoleFixtures.MODEL, new EffortValue(null), "2.0",
                        Optional.empty(), true, true)),
                Arguments.of("weights identity", (Supplier<EffectiveEdit>) () -> new EffectiveEdit(
                        RoleFixtures.HARNESS, RoleFixtures.MODEL, new EffortValue(null), "1.4",
                        Optional.of(Generators.letterStrings(5, 20).next()), false, true)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("effectiveEdits")
    @DisplayName("an edit of the effective values or the weights identity changes its digests")
    void effectiveEditChanges(String member, Supplier<EffectiveEdit> supplier) {
        var values = supplier.get();
        var base = base();
        var edited = role(RoleFixtures.valid().artifact(), values.harness, values.model, values.effort, skills(),
                values.version, values.weights);

        assertAll(
                () -> assertConfigurationDigest(base.configurationDigest(), edited.configurationDigest(),
                        values.configuration),
                () -> assertQualificationDigest(base.qualificationDigest(), edited.qualificationDigest(),
                        values.qualification));
    }

    @Test
    @DisplayName("the providers draw nothing, so the seeded statics survive them")
    void providersDrawNothing() {
        var harness = RoleFixtures.HARNESS;
        var model = RoleFixtures.MODEL;
        var digest = RoleFixtures.SKILL_DIGEST;

        var edits = RoleDigestTest.edits().toList();
        var effective = RoleDigestTest.effectiveEdits().toList();

        assertAll(
                () -> assertNotNull(harness, "the premise holds: the seed set the harness"),
                () -> assertEquals(harness, RoleFixtures.HARNESS, "the providers leave the harness as the seed drew it"),
                () -> assertEquals(model, RoleFixtures.MODEL, "the providers leave the model as the seed drew it"),
                () -> assertEquals(digest, RoleFixtures.SKILL_DIGEST,
                        "the providers leave the skill digest as the seed drew it"),
                () -> assertEquals(9, edits.size(), "the edits provider yields its nine rows"),
                () -> assertEquals(5, effective.size(), "the effective edits provider yields its five rows"),
                () -> assertTrue(edits.stream().allMatch(row -> row.get()[1] instanceof UnaryOperator),
                        "every edit stays the operator the test applies"),
                () -> assertTrue(effective.stream().allMatch(row -> row.get()[1] instanceof Supplier),
                        "every effective edit stays the supplier the test resolves"));
    }

    @Test
    @DisplayName("a changed skill digest changes both digests")
    void skillDigestChangesBoth() {
        RoleFixtures.reseed();
        var base = base();
        var edited = role(RoleFixtures.valid().artifact(), RoleFixtures.HARNESS, RoleFixtures.MODEL,
                new EffortValue(null), List.of(new RoleSkill("skill://pm/role/implement/SKILL.md",
                        otherDigest(RoleFixtures.SKILL_DIGEST))),
                "1.4", Optional.empty());

        assertAll(
                () -> assertNotEquals(base.configurationDigest(), edited.configurationDigest(),
                        "skill digest edit changes configuration digest"),
                () -> assertNotEquals(base.qualificationDigest(), edited.qualificationDigest(),
                        "skill digest edit changes qualification digest"));
    }

    @Test
    @DisplayName("a changed profile document changes only the qualification digest")
    void profileChangesQualificationOnly() {
        RoleFixtures.reseed();
        var base = role(RoleFixtures.valid().artifact(), RoleFixtures.HARNESS, RoleFixtures.MODEL,
                new EffortValue(null), skills(), "1.4", Optional.empty(), profile("compiled-launch"));
        var edited = role(RoleFixtures.valid().artifact(), RoleFixtures.HARNESS, RoleFixtures.MODEL,
                new EffortValue(null), skills(), "1.4", Optional.empty(), profile("project-launch"));

        assertAll(
                () -> assertEquals(base.configurationDigest(), edited.configurationDigest(),
                        "the profile digest keeps the configuration digest"),
                () -> assertNotEquals(base.qualificationDigest(), edited.qualificationDigest(),
                        "the profile digest changes the qualification digest"));
    }

    /**
     * @param launch the launch argv of the profile document, the one member the two documents of the test differ in
     * @return the harness profile the projection reads from that document
     */
    private static HarnessProfile profile(String launch) {
        var document = """
                {"harness_id":"%s","launch":{"argv":["%s"]},
                 "tools":{"ask_user":"ask_user"},
                 "worker":{"eligible":true,"restricted_models":null,"idle_wakeups":null},
                 "headless":null}
                """.formatted(RoleFixtures.HARNESS, launch);
        var bytes = document.getBytes(StandardCharsets.UTF_8);
        return HarnessProfile.of(new LoadedProfile(RoleFixtures.HARNESS, ProfileSetKind.SHIPPED,
                JsonDocument.parse(bytes, RoleFixtures.HARNESS + ".json"), bytes, LoadedProfile.State.VERIFIED,
                null));
    }

    @Test
    @DisplayName("a recycling edit alone changes only the configuration digest")
    void recyclingChangesConfigurationOnly() {
        RoleFixtures.reseed();
        var idleWakeups = Generators.integers(1, 99).next();
        var tokenBudget = Generators.integers(10_000, 50_000).next();
        var tasksPerGeneration = Generators.integers(1, 20).next();
        var before = role(RoleFixtures.valid().set("/form", "warm").set("/recycling",
                        map("idle_wakeups", idleWakeups, "token_budget", tokenBudget,
                                "tasks_per_generation", tasksPerGeneration)).artifact(),
                RoleFixtures.HARNESS, RoleFixtures.MODEL, new EffortValue(null), skills(), "1.4", Optional.empty());
        var after = role(RoleFixtures.valid().set("/form", "warm").set("/recycling",
                        map("idle_wakeups", idleWakeups + 1, "token_budget", tokenBudget + 1_000,
                                "tasks_per_generation", tasksPerGeneration + 1)).artifact(),
                RoleFixtures.HARNESS, RoleFixtures.MODEL, new EffortValue(null), skills(), "1.4", Optional.empty());

        assertAll(
                () -> assertNotEquals(before.configurationDigest(), after.configurationDigest(),
                        "recycling edit changes the configuration digest"),
                () -> assertEquals(before.qualificationDigest(), after.qualificationDigest(),
                        "recycling edit keeps the qualification digest"));
    }

    private static void assertConfigurationDigest(String before, String after, boolean changed) {
        if (changed) {
            assertNotEquals(before, after, "the edit changes the configuration digest");
        } else {
            assertEquals(before, after, "the edit keeps the configuration digest");
        }
    }

    private static void assertQualificationDigest(String before, String after, boolean changed) {
        if (changed) {
            assertNotEquals(before, after, "the edit changes the qualification digest");
        } else {
            assertEquals(before, after, "the edit keeps the qualification digest");
        }
    }

    private static EffectiveRole base() {
        return role(RoleFixtures.valid().artifact(), RoleFixtures.HARNESS, RoleFixtures.MODEL, new EffortValue(null),
                skills(), "1.4", Optional.empty());
    }

    private static EffectiveRole role(RoleArtifact artifact, String harness, String model, EffortValue effort,
            List<RoleSkill> skills, String version, Optional<String> weights) {
        return role(artifact, harness, model, effort, skills, version, weights, RoleFixtures.harness());
    }

    private static EffectiveRole role(RoleArtifact artifact, String harness, String model, EffortValue effort,
            List<RoleSkill> skills, String version, Optional<String> weights, HarnessProfile profile) {
        return EffectiveRole.of(artifact, harness, model, effort, skills, version, weights.orElse(null), profile);
    }

    private static List<RoleSkill> skills() {
        return List.of(new RoleSkill("skill://pm/role/implement/SKILL.md", RoleFixtures.SKILL_DIGEST));
    }

    /** @return a 64-hex digest that differs from the given one in its last character */
    private static String otherDigest(String digest) {
        return digest.substring(0, digest.length() - 1) + (digest.charAt(digest.length() - 1) == '0' ? '1' : '0');
    }

    private static Map<String, Object> map(Object... entries) {
        var map = new LinkedHashMap<String, Object>();
        for (var index = 0; index < entries.length; index += 2) {
            map.put((String) entries[index], entries[index + 1]);
        }
        return map;
    }
}
