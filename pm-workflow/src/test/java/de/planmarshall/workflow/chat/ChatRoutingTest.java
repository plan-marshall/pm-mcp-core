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
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.HarnessProfile.ToolSet;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.decision.DecisionScopes;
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

    @Test
    @DisplayName("without confinement an advisory read_only tool set disables the chat tool_set_advisory")
    void advisoryToolSetWithoutConfinementIsRefused() {
        var subject = new ChatSubject.Plan("plan-" + CoreGenerators.lowerCaseWords(2, 8).next());
        var roles = Set.of(REPLAN);

        var advisory = new ChatRouting(resolver(roles), qualification(RoleForm.WARM),
                contract(false, ToolSet.ADVISORY)).route(subject);
        var noClass = new ChatRouting(resolver(roles), qualification(RoleForm.WARM), contract(false, null))
                .route(subject);
        var enforced = new ChatRouting(resolver(roles), qualification(RoleForm.WARM),
                contract(false, ToolSet.ENFORCED)).route(subject);
        var confined = new ChatRouting(resolver(roles), qualification(RoleForm.WARM),
                contract(true, ToolSet.ADVISORY)).route(subject);

        var disabled = assertInstanceOf(ChatRouting.Route.Disabled.class, advisory,
                "an advisory set without confinement disables");
        assertAll("the read-only contract",
                () -> assertEquals(ChatRouting.DisabledReason.TOOL_SET_ADVISORY, disabled.reason(),
                        "the reason names the advisory tool set"),
                () -> assertEquals("tool_set_advisory", disabled.reason().wireName(),
                        "the reason keeps its wire name"),
                () -> assertInstanceOf(ChatRouting.Route.Disabled.class, noClass,
                        "a harness without a read_only class disables"),
                () -> assertEquals(ChatRouting.DisabledReason.ROLE_UNQUALIFIED,
                        assertInstanceOf(ChatRouting.Route.Disabled.class, new ChatRouting(resolver(roles),
                                qualification(RoleForm.WARM), contract(true, null)).route(subject),
                                "no read_only class disables under confinement").reason(),
                        "a harness without the class does not qualify"),
                () -> assertInstanceOf(ChatRouting.Route.Enabled.class, enforced,
                        "an enforced set qualifies without confinement"),
                () -> assertInstanceOf(ChatRouting.Route.Enabled.class, confined,
                        "an advisory set qualifies under confinement"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("subjectsOfEveryKind")
    @DisplayName("a harness that declares no resource tools is offered no chat: role_unqualified naming the harness")
    void harnessWithoutResourceToolsIsOfferedNoChat(String description, ChatSubject subject, String role) {
        var effective = ChatFixtures.effectiveRole(role);
        RoleResolver resolver = createMock(RoleResolver.class);
        expect(resolver.resolve(role)).andReturn(new RoleResolution.Defined(effective)).anyTimes();
        replay(resolver);

        var without = new ChatRouting(resolver, qualification(RoleForm.FRESH),
                contract(true, ToolSet.ENFORCED, false)).route(subject);
        var with = new ChatRouting(resolver, qualification(RoleForm.FRESH),
                contract(true, ToolSet.ENFORCED, true)).route(subject);

        var disabled = assertInstanceOf(ChatRouting.Route.Disabled.class, without,
                "no resource tools should disable the chat");
        assertAll("the worker cannot read what it is given by URI",
                // The literal is the State Catalogue's closed value.
                () -> assertEquals("role_unqualified", disabled.reason().wireName(),
                        "the reason should be role_unqualified"),
                () -> assertTrue(disabled.detail().contains("'" + effective.harness() + "'"),
                        "the detail should name the harness"),
                () -> assertTrue(disabled.detail().contains("resource tools"),
                        "the detail should name the resource tools"),
                () -> assertEquals(new DecisionScopes.RoutedRole(DecisionScopes.RoleState.UNQUALIFIED,
                                disabled.detail()), DecisionScopes.RoutedRole.of(without),
                        "a decision's chat should name the harness too"),
                () -> assertInstanceOf(ChatRouting.Route.Enabled.class, with,
                        "a harness with resource tools is offered"));
    }

    @Test
    @DisplayName("the resource tools are asked last: an earlier reason keeps its own reason and detail")
    void resourceToolsAreCheckedLast() {
        var subject = new ChatSubject.Plan("plan-" + CoreGenerators.lowerCaseWords(2, 8).next());
        var roles = Set.of(REPLAN);

        var noClass = new ChatRouting(resolver(roles), qualification(RoleForm.WARM), contract(true, null, false))
                .route(subject);
        var advisory = new ChatRouting(resolver(roles), qualification(RoleForm.WARM),
                contract(false, ToolSet.ADVISORY, false)).route(subject);
        var unqualified = new ChatRouting(resolver(roles), qualification(null),
                contract(true, ToolSet.ENFORCED, false)).route(subject);

        var withoutClass = assertInstanceOf(ChatRouting.Route.Disabled.class, noClass,
                "no read_only class should disable the chat");
        assertAll("an earlier reason is not hidden",
                () -> assertEquals(ChatRouting.DisabledReason.ROLE_UNQUALIFIED, withoutClass.reason(),
                        "no read_only class keeps role_unqualified"),
                () -> assertTrue(withoutClass.detail().contains("read_only class"),
                        "the detail should name the missing class"),
                () -> assertEquals(ChatRouting.DisabledReason.TOOL_SET_ADVISORY,
                        assertInstanceOf(ChatRouting.Route.Disabled.class, advisory,
                                "an advisory set should disable the chat").reason(),
                        "the advisory tool set keeps its own reason"),
                () -> assertTrue(assertInstanceOf(ChatRouting.Route.Disabled.class, unqualified,
                                "no record should disable the chat").detail().contains("qualification record"),
                        "the missing record keeps its own detail"));
    }

    static Stream<Arguments> subjectsOfEveryKind() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var entryId = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());
        var plan = new ChatSubject.Plan(planId);
        return Stream.of(
                Arguments.of("plan", plan, REPLAN),
                Arguments.of("epic", new ChatSubject.Epic(epicId), DECOMPOSE),
                Arguments.of("decomposition draft", new ChatSubject.DecompositionDraft(epicId), DECOMPOSE),
                Arguments.of("register", new ChatSubject.Register(epicId, EpicRegisterItem.Register.FINDINGS),
                        DECOMPOSE),
                Arguments.of("register item", new ChatSubject.RegisterItem(epicId,
                        CoreGenerators.epicRegisterItems().next().itemId()), DECOMPOSE),
                Arguments.of("plan start", new ChatSubject.StartPlan(entryId), REFINE),
                Arguments.of("epic start", new ChatSubject.StartEpic(entryId), DECOMPOSE),
                Arguments.of("ended plan", new ChatSubject.EndedPlan(planId), REPLAN),
                Arguments.of("ended epic", new ChatSubject.EndedEpic(epicId), DECOMPOSE),
                Arguments.of("server-raised decision",
                        new ChatSubject.Decision(decisionId(), plan, ChatSubject.Raiser.SERVER_RULE, null), REPLAN),
                Arguments.of("worker-asked decision",
                        new ChatSubject.Decision(decisionId(), plan, ChatSubject.Raiser.TASK, ASKING), ASKING));
    }

    @Test
    @DisplayName("the subjects of the resource-tools rule are every kind the chat knows")
    void subjectsOfEveryKindNameEveryPermittedSubject() {
        var covered = subjectsOfEveryKind().map(arguments -> arguments.get()[1].getClass())
                .collect(Collectors.toSet());

        assertEquals(Set.of(ChatSubject.class.getPermittedSubclasses()), covered,
                "every permitted subject should have a case");
    }

    @Test
    @DisplayName("an open chat is asked in the warm form and a chat about ended work in the fresh form")
    void chatFormAskedOfTheQualification() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var role = ChatFixtures.effectiveRole(REPLAN);
        QualificationLookup lookup = createMock(QualificationLookup.class);
        expect(lookup.qualifiedForm(REPLAN, role.qualificationDigest(), RoleForm.WARM))
                .andReturn(Optional.of(RoleForm.FRESH));
        expect(lookup.qualifiedForm(REPLAN, role.qualificationDigest(), RoleForm.FRESH))
                .andReturn(Optional.of(RoleForm.FRESH));
        RoleResolver resolver = createMock(RoleResolver.class);
        expect(resolver.resolve(REPLAN)).andReturn(new RoleResolution.Defined(role)).times(2);
        replay(lookup, resolver);
        var routing = new ChatRouting(resolver, lookup, contract(true, ToolSet.ENFORCED));

        var open = routing.route(new ChatSubject.Plan(planId));
        var ended = routing.route(new ChatSubject.EndedPlan(planId));

        verify(lookup);
        assertAll("the asked form",
                () -> assertEquals(RoleForm.FRESH, ((ChatRouting.Route.Enabled) open).qualifiedForm(),
                        "a fresh-only record serves the chat fresh"),
                () -> assertInstanceOf(ChatRouting.Route.Enabled.class, ended, "the ended plan's chat is offered"));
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
                Arguments.of("register", new ChatSubject.Register(epicId, EpicRegisterItem.Register.WATCHES),
                        DECOMPOSE),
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
        return new ChatRouting(resolver(definedRoles), qualification(qualification), contract(true, ToolSet.ADVISORY))
                .route(subject);
    }

    private static ChatRouting routing(Set<String> definedRoles) {
        return new ChatRouting(resolver(definedRoles), qualification(RoleForm.FRESH),
                contract(true, ToolSet.ADVISORY));
    }

    private static ChatRouting.ReadOnlyContract contract(boolean confines, @Nullable ToolSet readOnly) {
        return contract(confines, readOnly, true);
    }

    private static ChatRouting.ReadOnlyContract contract(boolean confines, @Nullable ToolSet readOnly,
            boolean resourceTools) {
        ChatRouting.ReadOnlyContract contract = createMock(ChatRouting.ReadOnlyContract.class);
        expect(contract.confines()).andReturn(confines).anyTimes();
        expect(contract.readOnlyToolSet(anyObject(String.class))).andReturn(Optional.ofNullable(readOnly)).anyTimes();
        expect(contract.declaresResourceTools(anyObject(String.class))).andReturn(resourceTools).anyTimes();
        replay(contract);
        return contract;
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

    @Test
    @DisplayName("the disabled reasons are the closed values of chat_disabled_reason in the State Catalogue")
    void disabledReasonsAreTheCataloguesClosedValues() throws Exception {
        // The sentence is the State Catalogue's list of the closed values, read from the specification itself.
        var catalogue = Files.readString(Path.of("../doc/specification/state-catalogue.adoc"));
        var marker = "the field `chat_disabled_reason`: ";
        var start = catalogue.indexOf(marker);
        var sentence = catalogue.substring(start + marker.length(), catalogue.indexOf("; a state", start));
        var named = new TreeSet<String>();
        var code = Pattern.compile("`([a-z_]+)` \\(").matcher(sentence);
        while (code.find()) {
            named.add(code.group(1));
        }
        var declared = Arrays.stream(ChatRouting.DisabledReason.values()).map(ChatRouting.DisabledReason::wireName)
                .collect(Collectors.toCollection(TreeSet::new));

        assertAll(
                () -> assertTrue(catalogue.contains("one of four closed reasons, " + marker),
                        "the catalogue should count four closed reasons"),
                () -> assertEquals(named, declared, "the routing's reasons should be the catalogue's"),
                () -> assertTrue(declared.contains("tool_set_advisory"),
                        "the advisory tool set should be a closed reason"));
    }
}
