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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import lombok.Builder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.profile.EnrolledHarness;

/**
 * The validation table of {@code model-work/01-roles-and-configuration.adoc#role-validation}, row by row: every reason of
 * the table has a refusing fixture, and a valid artifact passes. The reason {@code session_first_not_permitted} is not
 * part of the table and is not reported.
 */
@EnableGeneratorController
@DisplayName("Validation against the client profile")
class RoleValidationTableTest {

    @BeforeEach
    void reseedFixtures() {
        RoleFixtures.reseed();
    }

    @Test
    @DisplayName("the valid artifact passes every row")
    void validArtifactPasses() {
        var skills = check(RoleFixtures.valid().artifact(), RoleFixtures.harness(), RoleFixtures.catalogue(),
                new EffortValue(null), RoleFixtures.environment(), false);

        assertEquals(List.of(new RoleSkill("skill://pm/role/implement/SKILL.md", RoleFixtures.SKILL_DIGEST)), skills,
                "the valid artifact resolves its skill");
    }

    @Test
    @DisplayName("a zero_tool role passes on a harness that runs zero_tool")
    void zeroToolRolePasses() {
        check(zeroTool(List.of()).artifact(), RoleFixtures.harness(), RoleFixtures.catalogue(), new EffortValue(null),
                RoleFixtures.environment(), false);
    }

    @Test
    @DisplayName("the steward passes although the catalogue does not allow its model")
    void stewardSkipsTheModelCatalogue() {
        check(RoleFixtures.valid().artifact(), RoleFixtures.harness(),
                RoleFixtures.catalogue(RoleFixtures.HARNESS, "n" + Generators.letterStrings(3, 12).next()),
                new EffortValue(null), RoleFixtures.environment(), true);
    }

    static Stream<Refusal> refusals() {
        return Stream.of(Refusal.values());
    }

    /** One row of the validation table: the provider yields it as a discriminator, the test builds the fixture. */
    private enum Refusal {

        HARNESS_UNKNOWN_PROFILE(RoleValidationReason.HARNESS_UNKNOWN, "no profile has the harness id"),
        HARNESS_NOT_ELIGIBLE(RoleValidationReason.HARNESS_NOT_ELIGIBLE, "the profile is not worker-eligible"),
        READ_ONLY_NOT_RUNNABLE(RoleValidationReason.HARNESS_CLASS_NOT_RUNNABLE,
                "the profile cannot run read_only"),
        ZERO_TOOL_NOT_RUNNABLE(RoleValidationReason.HARNESS_CLASS_NOT_RUNNABLE,
                "the profile cannot run zero_tool"),
        WRITER_NOT_RUNNABLE(RoleValidationReason.HARNESS_CLASS_NOT_RUNNABLE, "the profile cannot run writer"),
        HARNESS_NOT_ENROLLED(RoleValidationReason.HARNESS_UNKNOWN, "the harness is not enrolled"),
        MODEL_RESTRICTED_TOOL_SET(RoleValidationReason.MODEL_RESTRICTED,
                "the model refuses a restricted tool set"),
        EFFORT_BELOW_ACCEPTED(RoleValidationReason.EFFORT_UNSUPPORTED,
                "the effort is below every accepted value"),
        MODEL_TAKES_NO_EFFORT(RoleValidationReason.EFFORT_UNSUPPORTED, "the model takes no effort flag"),
        MODEL_NOT_IN_CATALOGUE(RoleValidationReason.MODEL_NOT_ALLOWED,
                "the effective catalogue does not allow the model"),
        TOOL_MISSING_PM_DO(RoleValidationReason.TOOL_NOT_PERMITTED,
                "a PM-MCP tool every role names is missing"),
        TOOL_AGENT(RoleValidationReason.TOOL_NOT_PERMITTED, "the harness tool that starts sub-agents"),
        TOOL_ASK_USER(RoleValidationReason.TOOL_NOT_PERMITTED, "the harness tool that asks the user"),
        TOOL_PM_BUILD(RoleValidationReason.TOOL_NOT_PERMITTED, "pm_build is outside the read_only tool set"),
        ZERO_TOOL_NAMES_A_TOOL(RoleValidationReason.TOOL_NOT_PERMITTED, "a zero_tool role names a tool"),
        WARM_ZERO_TOOL(RoleValidationReason.FORM_NOT_PERMITTED, "a zero_tool role is warm"),
        SKILL_NOT_IN_PROJECT(RoleValidationReason.SKILL_UNRESOLVED,
                "the skill does not resolve in the project"),
        SKILL_REFUSED_BY_PROJECT(RoleValidationReason.SKILL_UNRESOLVED,
                "the role skill is refused by the project");

        private final RoleValidationReason reason;
        private final String why;

        Refusal(RoleValidationReason reason, String why) {
            this.reason = reason;
            this.why = why;
        }

        @Override
        public String toString() {
            return reason + ": " + why;
        }

        /** @return the row's arguments, built inside the seed the test's {@code @BeforeEach} set */
        private Row arguments() {
            var environment = RoleFixtures.environment();
            var notAllowedModel = "n" + Generators.letterStrings(3, 12).next();
            var restrictedModel = "r" + Generators.letterStrings(3, 12).next();
            return switch (this) {
                case HARNESS_UNKNOWN_PROFILE -> row(RoleFixtures.valid().artifact(), Optional.empty(), environment);
                case HARNESS_NOT_ELIGIBLE -> row(RoleFixtures.valid().artifact(), Optional.of(ineligible()),
                        environment);
                case READ_ONLY_NOT_RUNNABLE -> row(RoleFixtures.valid().artifact(), Optional.of(withoutReadOnly()),
                        environment);
                case ZERO_TOOL_NOT_RUNNABLE -> row(zeroTool(List.of()).artifact(), Optional.of(withoutZeroTool()),
                        environment);
                case WRITER_NOT_RUNNABLE -> row(RoleFixtures.valid().set("/class", "writer").artifact(),
                        Optional.of(withoutClass(RoleClass.WRITER)), environment);
                case HARNESS_NOT_ENROLLED -> Row.builder().artifact(RoleFixtures.valid().artifact())
                        .profile(Optional.of(RoleFixtures.harness())).enrolled(Optional.empty())
                        .catalogue(Optional.of(RoleFixtures.catalogue())).environment(environment).steward(false)
                        .build();
                case MODEL_RESTRICTED_TOOL_SET -> row(RoleFixtures.valid().set("/class", "writer").artifact(),
                        Optional.of(restricted(restrictedModel)), environment);
                case EFFORT_BELOW_ACCEPTED -> row(RoleFixtures.valid().set("/effort", "low").artifact(),
                        Optional.of(RoleFixtures.harness()), environment);
                case MODEL_TAKES_NO_EFFORT -> row(RoleFixtures.valid().set("/effort", "medium").artifact(),
                        Optional.of(noEfforts()), environment);
                case MODEL_NOT_IN_CATALOGUE -> Row.builder().artifact(RoleFixtures.valid().artifact())
                        .profile(Optional.of(RoleFixtures.harness())).enrolled(Optional.of(RoleFixtures.enrolled()))
                        .catalogue(Optional.of(RoleFixtures.catalogue(RoleFixtures.HARNESS, notAllowedModel)))
                        .environment(environment).steward(false).build();
                case TOOL_MISSING_PM_DO -> row(tools(List.of("pm_state", "pm_do", "pm_skill", "pm_skill_file"))
                        .artifact(), Optional.of(RoleFixtures.harness()), environment);
                case TOOL_AGENT -> row(tools(List.of("pm_wait", "pm_state", "pm_do", "pm_skill", "pm_skill_file",
                        "Agent")).artifact(), Optional.of(RoleFixtures.harness()), environment);
                case TOOL_ASK_USER -> row(tools(List.of("pm_wait", "pm_state", "pm_do", "pm_skill", "pm_skill_file",
                        "ask_user")).artifact(), Optional.of(RoleFixtures.harness()), environment);
                case TOOL_PM_BUILD -> row(tools(List.of("pm_wait", "pm_state", "pm_do", "pm_skill", "pm_skill_file",
                        "pm_build")).artifact(), Optional.of(RoleFixtures.harness()), environment);
                case ZERO_TOOL_NAMES_A_TOOL -> row(zeroTool(List.of("pm_state")).artifact(),
                        Optional.of(RoleFixtures.harness()), environment);
                case WARM_ZERO_TOOL -> row(warmZeroTool(), Optional.of(RoleFixtures.harness()), environment);
                case SKILL_NOT_IN_PROJECT -> row(RoleFixtures.valid()
                                .set("/skills", List.of("skill://pm/compiled/x/SKILL.md")).artifact(),
                        Optional.of(RoleFixtures.harness()), environment);
                case SKILL_REFUSED_BY_PROJECT -> row(RoleFixtures.valid()
                                .set("/skills", List.of("skill://pm/role/missing/SKILL.md")).artifact(),
                        Optional.of(RoleFixtures.harness()),
                        environment.unresolvedSkill("skill://pm/role/missing/SKILL.md"));
            };
        }
    }

    /**
     * @param artifact the artifact of the row
     * @param profile  the harness profile the row passes
     * @param environment the environment the row reads
     * @return the row with the base enrolment and catalogue and no steward flag
     */
    private static Row row(RoleArtifact artifact, Optional<HarnessProfile> profile, RoleEnvironment environment) {
        return Row.builder().artifact(artifact).profile(profile).enrolled(Optional.of(RoleFixtures.enrolled()))
                .catalogue(Optional.of(RoleFixtures.catalogue())).environment(environment).steward(false).build();
    }

    @Builder
    private record Row(RoleArtifact artifact, Optional<HarnessProfile> profile, Optional<EnrolledHarness> enrolled,
    Optional<ModelCatalogue> catalogue, RoleEnvironment environment, boolean steward) {
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    @DisplayName("the reason of the row is reported")
    void refuses(Refusal row) {
        var checked = row.arguments();
        var artifact = checked.artifact();
        var values = new RoleValidation.Values(RoleFixtures.HARNESS, RoleFixtures.MODEL, artifact.effort());
        var profile = checked.profile().orElse(null);
        var enrolment = checked.enrolled().orElse(null);
        var catalogue = checked.catalogue().orElse(null);
        var environment = checked.environment();
        var steward = checked.steward();
        var refusal = assertThrows(RoleRefusal.class,
                () -> RoleValidation.check(artifact, values, profile, enrolment, catalogue, environment, steward),
                "the row's combination is refused");

        assertEquals(row.reason, refusal.reason(), "the refusal reports the reason of the row");
    }

    @Test
    @DisplayName("the provider draws nothing, so the seeded statics survive it")
    void providersDrawNothing() {
        var harness = RoleFixtures.HARNESS;
        var model = RoleFixtures.MODEL;

        var rows = RoleValidationTableTest.refusals().toList();

        assertAll(
                () -> assertNotNull(harness, "the premise holds: the seed set the harness"),
                () -> assertEquals(harness, RoleFixtures.HARNESS, "the provider leaves the harness as the seed drew it"),
                () -> assertEquals(model, RoleFixtures.MODEL, "the provider leaves the model as the seed drew it"),
                () -> assertEquals(18, rows.size(), "the provider yields the eighteen rows of the table"));
    }

    @Test
    @DisplayName("refuses to read the hub before its reseed")
    void unseededHubRefused() {
        RoleFixtures.clearFixtures();

        var refusal = assertThrows(IllegalStateException.class, RoleFixtures::valid,
                "an unseeded hub refuses a fixture");

        assertTrue(refusal.getMessage().contains("call RoleFixtures.reseed()"),
                "the refusal names the missing reseed");
    }

    @Test
    @DisplayName("the table has exactly its ten reasons and no session_first_not_permitted")
    void reasonSetIsClosed() {
        var names = Stream.of(RoleValidationReason.values()).map(RoleValidationReason::wireName).toList();

        assertAll(
                () -> assertTrue(names.containsAll(List.of("schema_invalid", "harness_unknown",
                        "harness_not_eligible", "harness_class_not_runnable", "model_restricted",
                        "effort_unsupported", "model_not_allowed", "tool_not_permitted", "form_not_permitted",
                        "skill_unresolved")), "every reason of the table is present"),
                () -> assertEquals(10, names.size(), "the table has ten wire names"),
                () -> assertTrue(names.stream().noneMatch("session_first_not_permitted"::equals),
                        "session_first_not_permitted is absent"));
    }

    private static List<RoleSkill> check(RoleArtifact artifact, HarnessProfile profile, ModelCatalogue catalogue,
            EffortValue effort, RoleEnvironment environment, boolean steward) {
        return RoleValidation.check(artifact, new RoleValidation.Values(RoleFixtures.HARNESS, RoleFixtures.MODEL, effort),
                profile, RoleFixtures.enrolled(), catalogue, environment, steward);
    }

    private static HarnessProfile ineligible() {
        return profile(false, RoleFixtures.harness().classes(), Set.of("*"), RoleFixtures.harness().modelEfforts());
    }

    private static HarnessProfile withoutReadOnly() {
        return withoutClass(RoleClass.READ_ONLY);
    }

    private static HarnessProfile withoutZeroTool() {
        return withoutClass(RoleClass.ZERO_TOOL);
    }

    private static HarnessProfile withoutClass(RoleClass roleClass) {
        var classes = new LinkedHashMap<>(RoleFixtures.harness().classes());
        classes.remove(roleClass);
        return profile(true, classes, Set.of("*"), RoleFixtures.harness().modelEfforts());
    }

    private static HarnessProfile restricted(String... models) {
        return profile(true, RoleFixtures.harness().classes(), Set.of(models),
                RoleFixtures.harness().modelEfforts());
    }

    private static HarnessProfile noEfforts() {
        return profile(true, RoleFixtures.harness().classes(), Set.of("*"), Map.of(RoleFixtures.MODEL, List.of()));
    }

    private static HarnessProfile profile(boolean eligible, Map<RoleClass, HarnessProfile.ToolSet> classes,
            Set<String> restricted, Map<String, List<String>> efforts) {
        return new HarnessProfile(RoleFixtures.HARNESS, eligible, true, restricted, classes, efforts,
                RoleFixtures.harness().modelTiers(), 400_000, 3, RoleFixtures.harness().resumability(), "ask_user",
                RoleFixtures.PROFILE_DIGEST);
    }

    private static RoleFixtures.RoleFixture tools(List<String> tools) {
        return RoleFixtures.valid().set("/tools", new ArrayList<>(tools));
    }

    private static RoleFixtures.RoleFixture zeroTool(List<String> tools) {
        return RoleFixtures.valid()
                .set("/class", "zero_tool")
                .set("/tools", new ArrayList<>(tools))
                .set("/skills", List.of("skill://pm/role/judge/SKILL.md"));
    }

    private static RoleArtifact warmZeroTool() {
        return zeroTool(List.of())
                .set("/form", "warm")
                .set("/recycling", map("idle_wakeups", null, "token_budget", 10_000, "tasks_per_generation", null))
                .artifact();
    }

    private static Map<String, Object> map(Object... entries) {
        var map = new LinkedHashMap<String, Object>();
        for (var index = 0; index < entries.length; index += 2) {
            map.put((String) entries[index], entries[index + 1]);
        }
        return map;
    }
}
