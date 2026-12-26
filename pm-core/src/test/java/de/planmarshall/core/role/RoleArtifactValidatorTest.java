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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.profile.JsonNode;

/**
 * The role artifact validator refuses every document that breaks the closed schema of
 * {@code model-work/01-roles-and-configuration.adoc#role-artifact} as a whole, with {@code schema_invalid}: an unknown
 * member, a missing member, {@code recycling} missing for {@code warm} or present for {@code fresh}, an {@code off_track}
 * threshold above the compiled one, {@code questions} or {@code off_track} on a {@code zero_tool} role, and a name that
 * is a reserved keyword of the workflow language.
 */
@EnableGeneratorController
@DisplayName("Role artifact validation")
class RoleArtifactValidatorTest {

    @BeforeEach
    void reseedFixtures() {
        RoleFixtures.reseed();
    }

    @Test
    @DisplayName("the valid fixture loads with its members")
    void validArtifactLoads() {
        var artifact = RoleFixtures.valid().artifact();

        assertAll(
                () -> assertEquals(1, artifact.formatVersion(), "fixture declares format version one"),
                () -> assertEquals(RoleFixtures.ROLE, artifact.name(), "artifact name is the fixture role"),
                () -> assertEquals(RoleClass.READ_ONLY, artifact.roleClass(), "fixture role is read_only"),
                () -> assertEquals(RoleForm.FRESH, artifact.form(), "fixture form is fresh"),
                () -> assertEquals(2, artifact.count(), "fixture count is two"),
                () -> assertEquals(List.of("pm_wait", "pm_state", "pm_do", "pm_skill", "pm_skill_file"),
                        artifact.tools(), "tool set is the documented five"),
                () -> assertEquals(List.of("skill://pm/role/implement/SKILL.md"), artifact.skills(),
                        "single skill URI is declared"),
                () -> assertEquals(300, artifact.budgetFloorSeconds(), "budget floor is five minutes"),
                () -> assertNull(artifact.contextBudgetTokens(), "no context budget is declared"),
                () -> assertNull(artifact.questions(), "no questions member is declared"),
                () -> assertTrue(artifact.offTrack().isEmpty(), "off_track map is empty"),
                () -> assertNull(artifact.recycling(), "fresh artifact has no recycling"));
    }

    @Test
    @DisplayName("a one-character harness id is refused by the registry's grammar")
    void oneCharacterHarnessRefused() {
        var fixture = RoleFixtures.valid().set("/harness", "a");

        var refusal = assertThrows(RoleRefusal.class, fixture::artifact,
                "a one-character harness id is refused");

        assertEquals("/harness", refusal.pointer(), "the refusal names the harness member");
    }

    @Test
    @DisplayName("a warm artifact declares its recycling")
    void warmRecyclingLoads() {
        var idleWakeups = Generators.integers(1, 100).next();
        var tokenBudget = Generators.integers(10_000, 100_000).next();
        var tasksPerGeneration = Generators.integers(1, 20).next();
        var artifact = RoleFixtures.valid()
                .set("/form", "warm")
                .set("/recycling", recycling(idleWakeups, tokenBudget, tasksPerGeneration))
                .artifact();

        assertAll(
                () -> assertEquals(RoleForm.WARM, artifact.form(), "warm form is projected"),
                () -> assertEquals(idleWakeups, artifact.recycling().idleWakeups(),
                        "recycling idle wakeups round-trip"),
                () -> assertEquals(tokenBudget, artifact.recycling().tokenBudget(),
                        "recycling token budget round-trips"),
                () -> assertEquals(tasksPerGeneration, artifact.recycling().tasksPerGeneration(),
                        "tasks per generation round-trips"));
    }

    @Test
    @DisplayName("questions, context budget and off_track load where the schema allows them")
    void optionalMembersLoad() {
        var contextBudget = Generators.integers(10_000, 500_000).next();
        var hold = Generators.integers(0, 3_600).next();
        var resume = Generators.integers(0, 604_800).next();
        var threshold = Generators.integers(1, 5).next();
        var artifact = RoleFixtures.valid()
                .set("/context_budget_tokens", contextBudget)
                .set("/questions", map("hold_seconds", hold, "resume_within_seconds", resume))
                .set("/off_track", map("repeating", map("threshold", threshold, "action", "nudge"),
                        "no_progress", map("action", "yield")))
                .artifact();

        assertAll(
                () -> assertEquals(contextBudget, artifact.contextBudgetTokens(), "artifact context budget is kept"),
                () -> assertEquals(hold, artifact.questions().holdSeconds(), "questions hold seconds round-trip"),
                () -> assertEquals(resume, artifact.questions().resumeWithinSeconds(), "resume bound round-trips"),
                () -> assertEquals((double) threshold,
                        artifact.offTrack().get(RoleArtifact.OffTrackSignal.REPEATING).threshold(),
                        "repeating threshold is read back"),
                () -> assertEquals(RoleArtifact.OffTrackAction.NUDGE,
                        artifact.offTrack().get(RoleArtifact.OffTrackSignal.REPEATING).action(),
                        "repeating action is nudge"),
                () -> assertNull(artifact.offTrack().get(RoleArtifact.OffTrackSignal.NO_PROGRESS).threshold(),
                        "no_progress has no threshold"),
                () -> assertEquals(RoleArtifact.OffTrackAction.YIELD,
                        artifact.offTrack().get(RoleArtifact.OffTrackSignal.NO_PROGRESS).action(),
                        "no_progress action is yield"));
    }

    @Nested
    @DisplayName("refuses as a whole")
    class Refusals {

        /** One base document of a refusal case. */
        enum Base {
            VALID, ZERO_TOOL
        }

        /** One change of the base document: a pointer set to a value, or a pointer removed. */
        record Step(String pointer, Object value, boolean remove) {

            static Step set(String pointer, Object value) {
                return new Step(pointer, value, false);
            }

            static Step remove(String pointer) {
                return new Step(pointer, null, true);
            }
        }

        /** One refusal case: the display name, the base document and the changes that break the schema. */
        record Case(String why, Base base, Step... steps) {
        }

        static Stream<Case> refusals() {
            return Stream.concat(Stream.of(
                            new Case("an undeclared member", Base.VALID, Step.set("/bogus", 1)),
                            new Case("a missing member", Base.VALID, Step.remove("/model")),
                            new Case("another format version", Base.VALID, Step.set("/format_version", 2)),
                            new Case("a name outside the grammar", Base.VALID, Step.set("/name", "Implement")),
                            new Case("an empty description", Base.VALID, Step.set("/description", "")),
                            new Case("an over-long description", Base.VALID,
                                    Step.set("/description", "x".repeat(241))),
                            new Case("an undeclared class", Base.VALID, Step.set("/class", "worker")),
                            new Case("a tool name outside the grammar", Base.VALID, Step.set("/tools/0", "pm state")),
                            new Case("a tool named twice", Base.VALID,
                                    Step.set("/tools", List.of("pm_state", "pm_state"))),
                            new Case("a harness outside the grammar", Base.VALID, Step.set("/harness", "Acme-CLI")),
                            new Case("an empty model", Base.VALID, Step.set("/model", "")),
                            new Case("an effort that is neither string nor null", Base.VALID, Step.set("/effort", 3)),
                            new Case("an undeclared form", Base.VALID, Step.set("/form", "cold")),
                            new Case("a count below one", Base.VALID, Step.set("/count", 0)),
                            new Case("a count above sixteen", Base.VALID, Step.set("/count", 17)),
                            new Case("no skills", Base.VALID, Step.set("/skills", new ArrayList<>())),
                            new Case("a skill URI outside the grammar", Base.VALID, Step.set("/skills/0", "role/implement")),
                            new Case("a skill named twice", Base.VALID, Step.set("/skills",
                                    List.of("skill://pm/role/implement/SKILL.md", "skill://pm/role/implement/SKILL.md"))),
                            new Case("a budget floor below a minute", Base.VALID, Step.set("/budget_floor_seconds", 59)),
                            new Case("a budget floor above a day", Base.VALID, Step.set("/budget_floor_seconds", 86_401)),
                            new Case("a context budget below the minimum", Base.VALID,
                                    Step.set("/context_budget_tokens", 9_999)),
                            new Case("recycling on a fresh artifact", Base.VALID,
                                    Step.set("/recycling", recycling(null, 10_000, null))),
                            new Case("a warm artifact without recycling", Base.VALID, Step.set("/form", "warm")),
                            new Case("an idle wakeup count below one", Base.VALID, Step.set("/form", "warm"),
                                    Step.set("/recycling", recycling(0, 10_000, null))),
                            new Case("a token budget below the minimum", Base.VALID, Step.set("/form", "warm"),
                                    Step.set("/recycling", recycling(1, 9_999, null))),
                            new Case("a hold above an hour", Base.VALID,
                                    Step.set("/questions", map("hold_seconds", 3_601, "resume_within_seconds", 0))),
                            new Case("a resume above a week", Base.VALID,
                                    Step.set("/questions", map("hold_seconds", 0, "resume_within_seconds", 604_801))),
                            new Case("questions without a resume bound", Base.VALID,
                                    Step.set("/questions", map("hold_seconds", 0))),
                            new Case("an undeclared off-track action", Base.VALID,
                                    Step.set("/off_track", map("repeating", map("action", "ignore")))),
                            new Case("an undeclared off-track signal", Base.VALID,
                                    Step.set("/off_track", map("bogus", map("action", "show")))),
                            new Case("questions on a zero_tool role", Base.ZERO_TOOL,
                                    Step.set("/questions", map("hold_seconds", 0, "resume_within_seconds", 0))),
                            new Case("off_track on a zero_tool role", Base.ZERO_TOOL,
                                    Step.set("/off_track", map("repeating", map("action", "show"))))),
                    offTrackThresholds());
        }

        /** One above-compiled and one below-floor threshold per signal, derived from the signal's own bounds. */
        private static Stream<Case> offTrackThresholds() {
            return Stream.of(RoleArtifact.OffTrackSignal.values()).flatMap(signal -> Stream.of(
                    new Case("a threshold above the compiled " + signal.wireName() + " threshold", Base.VALID,
                            Step.set("/off_track", map(signal.wireName(),
                                    map("threshold", signal.compiledThreshold() + 1.0, "action", "show")))),
                    new Case("a threshold below the " + signal.wireName() + " floor", Base.VALID,
                            Step.set("/off_track", map(signal.wireName(),
                                    map("threshold", signal.floor() - 0.5, "action", "show"))))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusals")
        @DisplayName("a document that breaks the schema is schema_invalid")
        void refuses(Case refusal) {
            var fixture = refusal.base() == Base.ZERO_TOOL ? zeroTool() : RoleFixtures.valid();
            for (var step : refusal.steps()) {
                if (step.remove()) {
                    fixture.remove(step.pointer());
                } else {
                    fixture.set(step.pointer(), step.value());
                }
            }

            var thrown = assertThrows(RoleRefusal.class, fixture::artifact,
                    "the schema-breaking document is refused");

            assertEquals(RoleValidationReason.SCHEMA_INVALID, thrown.reason(), "the refusal's reason is schema_invalid");
        }
    }

    @ParameterizedTest(name = "the removed signal ''{0}''")
    @ValueSource(strings = {"over_size", "outside_footprint"})
    @DisplayName("a removed off-track signal is refused as unknown, naming it")
    void removedSignalIsUnknown(String signal) {
        var document = RoleFixtures.valid().set("/off_track", map(signal, map("action", "show"))).bytes();

        var refusal = assertThrows(RoleRefusal.class, () -> RoleArtifactValidator.validate(document, "implement"),
                "the removed off-track signal is refused");

        assertAll(
                () -> assertEquals(RoleValidationReason.SCHEMA_INVALID, refusal.reason(),
                        "the removed signal refuses as schema_invalid"),
                () -> assertTrue(refusal.detail().contains(signal), "the refusal names the removed signal"));
    }

    @Test
    @DisplayName("the name must equal the file name")
    void nameMustEqualFileName() {
        var document = RoleFixtures.validBytes();
        var refusal = assertThrows(RoleRefusal.class, () -> RoleArtifactValidator.validate(document, "review-code"),
                "a name mismatch is refused");

        assertAll(
                () -> assertEquals(RoleValidationReason.SCHEMA_INVALID, refusal.reason(),
                        "name mismatch refuses as schema_invalid"),
                () -> assertEquals("review-code", refusal.role(), "refusal names the file's role"),
                () -> assertTrue(refusal.detail().contains("implement"), "the detail names the document's own name"));
    }

    // the keywords are the contract: reserved words of the workflow language that match the role-name grammar
    @ParameterizedTest(name = "the reserved keyword ''{0}''")
    @ValueSource(strings = {"role", "state", "consult", "workflow", "from"})
    @DisplayName("a name that is a reserved keyword of the workflow language is schema_invalid")
    void refusesAReservedKeyword(String keyword) {
        var document = RoleFixtures.valid().set("/name", keyword).bytes();

        var refusal = assertThrows(RoleRefusal.class, () -> RoleArtifactValidator.validate(document, keyword),
                "an artifact named by a keyword is refused");

        assertAll(
                () -> assertEquals(RoleValidationReason.SCHEMA_INVALID, refusal.reason(),
                        "a keyword name refuses as schema_invalid"),
                () -> assertEquals(keyword, refusal.role(), "the refusal names the keyword role"),
                () -> assertTrue(refusal.detail().contains("reserved keyword"),
                        "the detail says the name is a keyword"));
    }

    private static RoleFixtures.RoleFixture zeroTool() {
        return RoleFixtures.valid()
                .set("/class", "zero_tool")
                .set("/tools", new ArrayList<>())
                .set("/skills", List.of("skill://pm/role/judge/SKILL.md"));
    }

    private static Map<String, Object> recycling(Integer idleWakeups, int tokenBudget, Integer tasksPerGeneration) {
        var recycling = new LinkedHashMap<String, Object>();
        recycling.put("idle_wakeups", idleWakeups);
        recycling.put("token_budget", tokenBudget);
        recycling.put("tasks_per_generation", tasksPerGeneration);
        return recycling;
    }

    private static Map<String, Object> map(Object... entries) {
        var map = new LinkedHashMap<String, Object>();
        for (var index = 0; index < entries.length; index += 2) {
            map.put((String) entries[index], entries[index + 1]);
        }
        return map;
    }

    @Test
    @DisplayName("an empty document is refused at the same member on every run")
    void firstAbsentRequiredMemberIsTheSameOnEveryRun() {
        var document = JsonNode.object(Map.of());

        var refusal = assertThrows(RoleRefusal.class, () -> RoleArtifactValidator.validate(document, "empty"),
                "an empty role artifact is refused");

        assertEquals("/budget_floor_seconds", refusal.pointer(), "the first absent member in order is named");
    }
}
