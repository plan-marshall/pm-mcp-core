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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.model.QualificationLookup;
import org.jspecify.annotations.Nullable;

/**
 * The subject-to-role table of the chat (state-catalogue.adoc § Chatting with the Planning Role, Routing) and the
 * disabled forms: an unqualified role and an undefined role are disabled with their reason, and the qualified role for
 * the same subject is the matched control.
 */
@EnableGeneratorController
@DisplayName("Chat routing")
class ChatRoutingTest {

    // The routing contract: role names and disabled reason wire names are specification vocabulary.
    private static final String REPLAN = ChatFixtures.REPLAN;
    private static final String DECOMPOSE = "decompose";
    private static final String REFINE = "refine";
    private static final String ASKING = "implement";

    @ParameterizedTest(name = "{0}")
    @MethodSource("routingRows")
    @DisplayName("each closed chat subject routes to its planning role")
    void eachSubjectRoutesToItsPlanningRole(String description, ChatSubject subject, String expectedRole) {
        var routing = routing(Set.of(REPLAN, DECOMPOSE, REFINE, ASKING));

        var route = assertInstanceOf(ChatRouting.Route.Enabled.class, routing.route(subject),
                "the subject should route to a role");

        assertEquals(expectedRole, route.role(), "the routed role should match the table");
    }

    @Test
    @DisplayName("an unqualified role is disabled and the qualified role of the same subject is the matched control")
    void unqualifiedRoleAndQualifiedControl() {
        var subject = new ChatSubject.Plan("plan-" + CoreGenerators.lowerCaseWords(2, 8).next());

        var unqualified = route(subject, Set.of(REPLAN), null);
        var qualified = route(subject, Set.of(REPLAN), RoleForm.FRESH);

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

    static Stream<Arguments> routingRows() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        var itemId = CoreGenerators.epicRegisterItems().next().itemId();
        var plan = new ChatSubject.Plan(planId);
        var epic = new ChatSubject.Epic(epicId);
        var decision = new ChatSubject.Decision(decisionId(), plan, ChatSubject.Raiser.SERVER_RULE, null);
        var epicDecision = new ChatSubject.Decision(decisionId(), epic, ChatSubject.Raiser.QUORUM, null);
        var workerDecision = new ChatSubject.Decision(decisionId(), epic, ChatSubject.Raiser.TASK, ASKING);
        var workspaceWorkerDecision = new ChatSubject.Decision(decisionId(), null, ChatSubject.Raiser.TASK, ASKING);
        return Stream.of(
                Arguments.of("plan", plan, REPLAN),
                Arguments.of("epic", epic, DECOMPOSE),
                Arguments.of("decomposition draft", new ChatSubject.DecompositionDraft(epicId), DECOMPOSE),
                Arguments.of("register", new ChatSubject.Register(epicId), DECOMPOSE),
                Arguments.of("register item", new ChatSubject.RegisterItem(epicId, itemId), DECOMPOSE),
                Arguments.of("plan entry", new ChatSubject.StartPlan(entryId), REFINE),
                Arguments.of("epic entry", new ChatSubject.StartEpic(entryId), DECOMPOSE),
                Arguments.of("ended plan", new ChatSubject.EndedPlan(planId), REPLAN),
                Arguments.of("ended epic", new ChatSubject.EndedEpic(epicId), DECOMPOSE),
                Arguments.of("server-rule decision", decision, REPLAN),
                Arguments.of("quorum decision", epicDecision, DECOMPOSE),
                Arguments.of("task decision", workerDecision, ASKING),
                Arguments.of("workspace task decision", workspaceWorkerDecision, ASKING));
    }

    private static String decisionId() {
        return "D-%04d".formatted(Generators.integers(1, 9999).next());
    }

    private static ChatRouting.Route route(ChatSubject subject, Set<String> definedRoles,
            @Nullable RoleForm qualification) {
        return new ChatRouting(resolver(definedRoles), qualification(qualification)).route(subject);
    }

    private static ChatRouting routing(Set<String> definedRoles) {
        return new ChatRouting(resolver(definedRoles), qualification(RoleForm.FRESH));
    }

    private static QualificationLookup qualification(@Nullable RoleForm qualified) {
        QualificationLookup lookup = createMock(QualificationLookup.class);
        expect(lookup.qualifiedForm(anyObject(String.class), anyObject(String.class), anyObject(RoleForm.class)))
                .andReturn(Optional.ofNullable(qualified)).anyTimes();
        replay(lookup);
        return lookup;
    }

    private static RoleResolver resolver(Set<String> definedRoles) {
        RoleResolver resolver = createMock(RoleResolver.class);
        for (var name : List.of(REPLAN, DECOMPOSE, REFINE, ASKING)) {
            var resolution = definedRoles.contains(name)
                    ? new RoleResolution.Defined(ChatFixtures.effectiveRole(name))
                    : new RoleResolution.Undefined(name, null, CoreGenerators.lowerCaseWords(2, 8).next());
            expect(resolver.resolve(name)).andReturn(resolution).anyTimes();
        }
        replay(resolver);
        return resolver;
    }
}
