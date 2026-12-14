/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.EffortValue;
import de.planmarshall.core.role.HarnessProfile;
import de.planmarshall.core.role.RoleArtifactValidator;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.role.RoleSkill;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.model.QualificationLookup;

/**
 * The subject-to-role table of the chat (state-catalogue.adoc § Chatting with the Planning Role, Routing) and the
 * disabled forms: an unqualified role and an undefined role are disabled with their reason, and the qualified role for
 * the same subject is the matched control.
 */
@EnableGeneratorController
@DisplayName("Chat routing")
class ChatRoutingTest {

    // The routing contract: role names and disabled reason wire names are specification vocabulary.
    private static final String REPLAN = "replan";
    private static final String DECOMPOSE = "decompose";
    private static final String REFINE = "refine";
    private static final String ASKING = "implement";
    private static final String HARNESS = "acme-cli";
    private static final String MODEL = "acme-standard";
    private static final String DIGEST = "a".repeat(64);
    private static final String PROFILE_DIGEST = "sha256:" + "b".repeat(64);

    @Test
    @DisplayName("each closed chat subject routes to its planning role")
    void eachSubjectRoutesToItsPlanningRole() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        var plan = new ChatSubject.Plan(planId);
        var epic = new ChatSubject.Epic(epicId);
        var decision = new ChatSubject.Decision(decisionId(), plan, ChatSubject.Raiser.SERVER_RULE, null);
        var epicDecision = new ChatSubject.Decision(decisionId(), epic, ChatSubject.Raiser.QUORUM, null);
        var workerDecision = new ChatSubject.Decision(decisionId(), epic, ChatSubject.Raiser.TASK, ASKING);
        var workspaceWorkerDecision = new ChatSubject.Decision(decisionId(), null, ChatSubject.Raiser.TASK, ASKING);
        var rows = List.of(
                Map.entry((ChatSubject) plan, REPLAN),
                Map.entry((ChatSubject) epic, DECOMPOSE),
                Map.entry((ChatSubject) new ChatSubject.DecompositionDraft(epicId), DECOMPOSE),
                Map.entry((ChatSubject) new ChatSubject.Register(epicId), DECOMPOSE),
                Map.entry((ChatSubject) new ChatSubject.RegisterItem(epicId, "EI-1"), DECOMPOSE),
                Map.entry((ChatSubject) new ChatSubject.StartPlan(entryId), REFINE),
                Map.entry((ChatSubject) new ChatSubject.StartEpic(entryId), DECOMPOSE),
                Map.entry((ChatSubject) new ChatSubject.EndedPlan(planId), REPLAN),
                Map.entry((ChatSubject) new ChatSubject.EndedEpic(epicId), DECOMPOSE),
                Map.entry((ChatSubject) decision, REPLAN),
                Map.entry((ChatSubject) epicDecision, DECOMPOSE),
                Map.entry((ChatSubject) workerDecision, ASKING),
                Map.entry((ChatSubject) workspaceWorkerDecision, ASKING));
        var routing = routing(Set.of(REPLAN, DECOMPOSE, REFINE, ASKING));

        assertAll("Each subject yields its routed role", rows.stream().map(row -> () -> {
            var route = assertInstanceOf(ChatRouting.Route.Enabled.class, routing.route(row.getKey()),
                    "the subject should route to a role");
            assertEquals(row.getValue(), route.role(), "the routed role should match the table");
        }));
    }

    @Test
    @DisplayName("an unqualified role is disabled and the qualified role of the same subject is the matched control")
    void unqualifiedRoleAndQualifiedControl() {
        var subject = new ChatSubject.Plan("plan-" + CoreGenerators.lowerCaseWords(2, 8).next());

        var unqualified = route(subject, Set.of(REPLAN), Optional.empty());
        var qualified = route(subject, Set.of(REPLAN), Optional.of(RoleForm.FRESH));

        assertAll(
                () -> assertInstanceOf(ChatRouting.Route.Disabled.class, unqualified,
                        "an unqualified role should disable the chat"),
                () -> assertEquals(ChatRouting.DisabledReason.ROLE_UNQUALIFIED,
                        ((ChatRouting.Route.Disabled) unqualified).reason(),
                        "the disabled reason should be role_unqualified"),
                () -> assertEquals("role_unqualified",
                        ((ChatRouting.Route.Disabled) unqualified).reason().wireName(),
                        "the disabled reason should keep its wire name"),
                () -> assertInstanceOf(ChatRouting.Route.Enabled.class, qualified,
                        "the qualified control should enable the chat"),
                () -> assertEquals(REPLAN, ((ChatRouting.Route.Enabled) qualified).role(),
                        "the qualified control should name the routed role"),
                () -> assertEquals(RoleForm.FRESH, ((ChatRouting.Route.Enabled) qualified).qualifiedForm(),
                        "the qualified control should keep the qualified form"));
    }

    @Test
    @DisplayName("an undefined role is disabled naming role_undefined, and a setup workspace decision has no role")
    void undefinedRoleAndWorkspaceDecision() {
        var plan = new ChatSubject.Plan("plan-" + CoreGenerators.lowerCaseWords(2, 8).next());
        var undefined = routing(Set.of()).route(plan);
        var setupDecision = new ChatSubject.Decision(decisionId(), null, ChatSubject.Raiser.SETUP_WORKFLOW, null);
        var noRole = routing(Set.of(REPLAN)).route(setupDecision);

        assertAll(
                () -> assertEquals(ChatRouting.DisabledReason.ROLE_UNDEFINED,
                        assertInstanceOf(ChatRouting.Route.Disabled.class, undefined,
                                "an absent role should disable the chat").reason(),
                        "an absent role should be role_undefined"),
                () -> assertEquals(ChatRouting.DisabledReason.NO_PLANNING_ROLE,
                        assertInstanceOf(ChatRouting.Route.Disabled.class, noRole,
                                "a setup workflow decision has no planning role").reason(),
                        "a setup decision should be disabled with no_planning_role"));
    }

    private static String decisionId() {
        return "D-%04d".formatted(Generators.integers(1, 9999).next());
    }

    private static ChatRouting.Route route(ChatSubject subject, Set<String> definedRoles,
            Optional<RoleForm> qualification) {
        return new ChatRouting(roles(definedRoles), qualification(qualification)).route(subject);
    }

    private static QualificationLookup qualification(Optional<RoleForm> qualified) {
        return (role, digest, form) -> qualified;
    }

    private static ChatRouting routing(Set<String> definedRoles) {
        return new ChatRouting(roles(definedRoles),
                (role, digest, form) -> Optional.of(RoleForm.FRESH));
    }

    private static RoleResolver roles(Set<String> names) {
        var roles = new LinkedHashMap<String, EffectiveRole>();
        for (var name : names) {
            roles.put(name, effectiveRole(name));
        }
        return name -> roles.containsKey(name)
                ? new RoleResolution.Defined(roles.get(name))
                : new RoleResolution.Undefined(name, null, "the role is absent from the fixture set");
    }

    private static EffectiveRole effectiveRole(String name) {
        var artifact = RoleArtifactValidator.validate("""
                {"format_version":1,"name":"%s","description":"A role.","class":"read_only",
                 "tools":["pm_wait","pm_state","pm_do","pm_skill","pm_skill_file"],
                 "harness":"%s","model":"%s","effort":null,"form":"fresh","count":2,
                 "skills":["skill://pm/role/%s/SKILL.md"],"budget_floor_seconds":300}
                """.formatted(name, HARNESS, MODEL, name).getBytes(StandardCharsets.UTF_8), name);
        var classes = new LinkedHashMap<RoleClass, HarnessProfile.ToolSet>();
        classes.put(RoleClass.WRITER, HarnessProfile.ToolSet.ENFORCED);
        classes.put(RoleClass.READ_ONLY, HarnessProfile.ToolSet.ADVISORY);
        classes.put(RoleClass.ZERO_TOOL, HarnessProfile.ToolSet.ENFORCED);
        var profile = new HarnessProfile(HARNESS, true, true, Set.of("*"), classes,
                Map.of(MODEL, List.of("medium", "high")),
                Map.of("frontier", "acme-frontier", "standard", MODEL, "fast", "acme-fast"),
                400_000, 3, new HarnessProfile.Resumability(true, 600, true, 604_800), "ask_user",
                PROFILE_DIGEST);
        return EffectiveRole.of(artifact, HARNESS, MODEL, new EffortValue(null),
                List.of(new RoleSkill("skill://pm/role/" + name + "/SKILL.md", DIGEST)), "1.42", null, profile);
    }
}
