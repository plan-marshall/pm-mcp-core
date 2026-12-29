/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.HarnessProfile.ToolSet;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.ChatCore;
import de.planmarshall.workflow.chat.ChatCoreFixtures;
import de.planmarshall.workflow.chat.ChatFixtures;
import de.planmarshall.workflow.chat.ChatRouting;
import de.planmarshall.workflow.chat.ChatSubject;
import de.planmarshall.workflow.model.QualificationLookup;

/**
 * The chat primitives {@code chat.open}, {@code chat.route}, {@code chat.apply}, {@code chat.end} and
 * {@code chat.carried}: each is registered, declares its closed outcomes and produces every outcome from a fixture.
 */
@EnableGeneratorController
@DisplayName("Chat primitives")
class ChatPrimitivesTest {

    private static final String REPLAN = ChatFixtures.REPLAN;

    @TempDir
    Path base;

    private Path root;
    private String planId;
    private ChatRecordStore store;
    private ChatSubject subject;
    private ChatCoreFixtures fixtures;
    private Instant at;
    private ChatCore core;

    @BeforeEach
    void setUp() throws Exception {
        at = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
        fixtures = new ChatCoreFixtures(base, at);
        root = fixtures.project().root();
        planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        Files.createDirectories(root.resolve("plans").resolve(planId));
        store = new ChatRecordStore(root);
        subject = new ChatSubject.Plan(planId);
        core = fixtures.core(Clock.fixed(at, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("all chat primitives are registered with their closed outcomes")
    void allPrimitivesAreRegistered() {
        ChatApplyPrimitive.ApplyPort port = createMock(ChatApplyPrimitive.ApplyPort.class);
        replay(port);
        var registry = new PrimitiveRegistry(List.of(
                new ChatOpenPrimitive(routing(RoleForm.FRESH), store, core),
                new ChatRoutePrimitive(),
                new ChatApplyPrimitive(port),
                new ChatEndPrimitive(store),
                new ChatEndPrimitive.Carried(store)));

        assertAll(
                () -> assertEquals(Set.of("chat.open", "chat.route", "chat.apply", "chat.end", "chat.carried"),
                        registry.ids(), "the registry should hold all five chat primitives"),
                () -> assertEquals(Set.of("opened", "refused"), wireNames(registry, "chat.open"),
                        "chat.open should declare opened and refused"),
                () -> assertEquals(Set.of("proposal_open", "no_proposal"), wireNames(registry, "chat.route"),
                        "chat.route should declare its two outcomes"),
                () -> assertEquals(Set.of("queued", "applied", "refused"), wireNames(registry, "chat.apply"),
                        "chat.apply should declare its three outcomes"),
                () -> assertEquals(Set.of("ended"), wireNames(registry, "chat.end"),
                        "chat.end should declare ended"),
                () -> assertEquals(Set.of("proposed"), wireNames(registry, "chat.carried"),
                        "chat.carried should declare proposed"));
    }

    @Test
    @DisplayName("chat.open produces opened with a minted chat and refused with its reason")
    void openProducesBothOutcomes() {
        var qualified = new ChatOpenPrimitive(routing(RoleForm.FRESH), store, core);
        var opened = qualified.execute(null, new ChatOpenPrimitive.Params(subject));
        var refused = new ChatOpenPrimitive(routing(null), store, core)
                .execute(null, new ChatOpenPrimitive.Params(subject));
        var stored = store.current(subject.recordSubject(), subject.recordScope());

        assertAll(
                () -> assertEquals(ChatOpenPrimitive.Outcome.OPENED, opened.outcome(),
                        "a qualified route should open the chat"),
                () -> assertTrue(stored.isPresent(), "the opened chat should have a record"),
                () -> assertEquals(stored.orElseThrow().chatId().value(), opened.updatedFacts().get("chat_id"),
                        "the opened result should carry the chat id"),
                () -> assertEquals(REPLAN, opened.updatedFacts().get("role"),
                        "the opened result should carry the routed role"),
                () -> assertEquals(ChatOpenPrimitive.Outcome.REFUSED, refused.outcome(),
                        "an unqualified route should refuse the chat"),
                () -> assertEquals("role_unqualified", refused.updatedFacts().get("reason"),
                        "the refusal should carry the disabled reason code"),
                // The literal is the name of the fact, and the detail is the one the routing states.
                () -> assertEquals(assertInstanceOf(ChatRouting.Route.Disabled.class, routing(null).route(subject),
                                "an unqualified role should route disabled").detail(), refused.updatedFacts().get("detail"),
                        "the refusal should carry the routing's detail"));
    }

    @Test
    @DisplayName("chat.open returns the context fact from the store and writes the chat record alone")
    void openReturnsTheContextAndWritesTheRecordAlone() throws Exception {
        var tasks = Generators.integers(1, 5).next();
        var stored = new ChatSubject.Plan(fixtures.plan(Generators.letterStrings(20, 40).next(), tasks));
        var before = files();

        var opened = new ChatOpenPrimitive(routing(RoleForm.FRESH), store, core)
                .execute(null, new ChatOpenPrimitive.Params(stored));

        var written = files();
        written.removeAll(before);
        var chatDirectory = store.chatDirectory(stored.recordSubject(), stored.recordScope());
        var context = assertInstanceOf(Map.class, opened.updatedFacts().get(ChatOpenPrimitive.CONTEXT_FACT),
                "the opened result should carry the context");
        var knows = assertInstanceOf(List.class, context.get("knows"), "the context should list what is known");
        assertAll(
                () -> assertEquals("context", ChatOpenPrimitive.CONTEXT_FACT,
                        "the fact name is the specification's"),
                () -> assertEquals(Set.of("knows", "as_of"), context.keySet(),
                        "the context should hold knows and as_of"),
                () -> assertEquals(at.toString(), context.get("as_of"), "as_of should be the clock's instant"),
                () -> assertTrue(knows.contains(Map.of("key", "chat.knows.tasks", "args",
                        Map.of("count", Integer.toString(tasks)))), "the context should count the tasks"),
                () -> assertTrue(written.contains(store.recordPath(stored.recordSubject(), stored.recordScope())),
                        "the chat record should be written"),
                () -> assertTrue(written.stream().allMatch(file -> file.startsWith(chatDirectory)),
                        "nothing outside the chat directory is written"));
    }

    @Test
    @DisplayName("chat.open refused carries no context")
    void refusedOpenCarriesNoContext() {
        var refused = new ChatOpenPrimitive(routing(null), store, core)
                .execute(null, new ChatOpenPrimitive.Params(subject));

        assertFalse(refused.updatedFacts().containsKey(ChatOpenPrimitive.CONTEXT_FACT),
                "a refused chat should carry no context");
    }

    @Test
    @DisplayName("chat.route produces proposal_open and no_proposal from its fixture")
    void routeProducesBothOutcomes() {
        var primitive = new ChatRoutePrimitive();

        var open = primitive.execute(null, new ChatRoutePrimitive.Params(true));
        var none = primitive.execute(null, new ChatRoutePrimitive.Params(false));

        assertAll(
                () -> assertEquals(ChatRoutePrimitive.Outcome.PROPOSAL_OPEN, open.outcome(),
                        "an open proposal should answer proposal_open"),
                () -> assertEquals(ChatRoutePrimitive.Outcome.NO_PROPOSAL, none.outcome(),
                        "no open proposal should answer no_proposal"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("applyCases")
    @DisplayName("chat.apply produces queued, applied and refused with the finding")
    void applyProducesAllOutcomes(String description, ChatApplyPrimitive.ApplyResult result,
            ChatApplyPrimitive.Outcome expected) {
        var proposalId = CoreGenerators.lowerCaseWords(2, 8).next();
        var change = CoreGenerators.lowerCaseWords(2, 8).next();
        ChatApplyPrimitive.ApplyPort port = createMock(ChatApplyPrimitive.ApplyPort.class);
        var origin = CoreGenerators.chatOrigins().next();
        expect(port.apply(subject, proposalId, change, origin)).andReturn(result);
        replay(port);

        var executed = new ChatApplyPrimitive(port)
                .execute(null, new ChatApplyPrimitive.Params(subject, proposalId, change, origin));

        assertAll(
                () -> assertEquals(expected, executed.outcome(),
                        "the port result should map to its primitive outcome"),
                () -> assertEquals(result.finding(), executed.updatedFacts().get(ChatApplyPrimitive.FINDING_FACT),
                        "the refusal should carry the finding of the result"),
                () -> assertEquals(result.entryId(), executed.updatedFacts().get(ChatApplyPrimitive.ENTRY_ID_FACT),
                        "an applied follow-up should name its entry"));
        verify(port);
    }

    @Test
    @DisplayName("chat.end closes the chat ended and chat.carried closes it proposed")
    void endAndCarriedCloseTheChat() {
        var ended = store.open(subject.recordSubject(), subject.recordScope(), REPLAN);
        var end = new ChatEndPrimitive(store).execute(null, new ChatEndPrimitive.Params(subject));
        var endedRecord = store.current(subject.recordSubject(), subject.recordScope());
        var open = store.open(subject.recordSubject(), subject.recordScope(), REPLAN);
        var carried = new ChatEndPrimitive.Carried(store)
                .execute(null, new ChatEndPrimitive.Carried.Params(subject));
        var carriedRecord = store.current(subject.recordSubject(), subject.recordScope());

        assertAll(
                () -> assertEquals(ChatEndPrimitive.Outcome.ENDED, end.outcome(),
                        "chat.end should answer ended"),
                () -> assertEquals(ChatRecord.State.ENDED, endedRecord.orElseThrow().state(),
                        "the stored record should be ended"),
                () -> assertEquals(ended.chatId(), endedRecord.orElseThrow().chatId(),
                        "the ended chat should keep its id"),
                () -> assertEquals(ChatEndPrimitive.Carried.Outcome.PROPOSED, carried.outcome(),
                        "chat.carried should answer proposed"),
                () -> assertEquals(ChatRecord.State.PROPOSED, carriedRecord.orElseThrow().state(),
                        "the stored record should be proposed"),
                () -> assertEquals(open.chatId(), carriedRecord.orElseThrow().chatId(),
                        "the carried chat should keep its own id"));
    }

    static Stream<Arguments> carriedSubjects() {
        var epicId = CoreGenerators.epicHeaders().next().epicId();
        return Stream.of(
                Arguments.of("the decomposition's draft", new ChatSubject.DecompositionDraft(epicId)),
                Arguments.of("a register item", new ChatSubject.RegisterItem(epicId,
                        CoreGenerators.epicRegisterItems().next().itemId())));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("carriedSubjects")
    @DisplayName("a called chat's proposal exits proposed through chat.carried to its caller, whose path applies it")
    void proposalIsCarriedToTheCaller(String description, ChatSubject called) throws Exception {
        Files.createDirectories(root.resolve("epics").resolve(called.recordScope().id()));
        var open = store.open(called.recordSubject(), called.recordScope(), REPLAN);
        var proposalId = CoreGenerators.lowerCaseWords(2, 8).next();
        var change = CoreGenerators.lowerCaseWords(2, 8).next();
        var origin = CoreGenerators.chatOrigins().next();
        ChatApplyPrimitive.ApplyPort callerPath = createMock(ChatApplyPrimitive.ApplyPort.class);
        expect(callerPath.apply(called, proposalId, change, origin))
                .andReturn(ChatApplyPrimitive.ApplyResult.applied()).once();
        replay(callerPath);

        var carried = new ChatEndPrimitive.Carried(store)
                .execute(null, new ChatEndPrimitive.Carried.Params(called));
        var byTheCaller = carried.outcome() == ChatEndPrimitive.Carried.Outcome.PROPOSED
                ? callerPath.apply(called, proposalId, change, origin)
                : ChatApplyPrimitive.ApplyResult.refused(ChatApplyPaths.NO_APPLY_PATH);
        var byChatApply = new ChatApplyPaths(Map.of()).apply(called, proposalId, change, origin);

        verify(callerPath);
        var closed = store.current(called.recordSubject(), called.recordScope()).orElseThrow();
        assertAll(
                () -> assertEquals(ChatEndPrimitive.Carried.Outcome.PROPOSED, carried.outcome(),
                        "the called chat should exit proposed"),
                () -> assertEquals(ChatRecord.State.PROPOSED, closed.state(), "the chat should close proposed"),
                () -> assertEquals(open.chatId().value(), carried.updatedFacts().get(ChatEndPrimitive.CHAT_ID_FACT),
                        "the exit should name the chat it closed"),
                () -> assertEquals(ChatApplyPrimitive.ApplyResult.applied(), byTheCaller,
                        "the caller's own path should apply it"),
                () -> assertEquals(ChatApplyPrimitive.ApplyResult.refused(ChatApplyPaths.NO_APPLY_PATH), byChatApply,
                        "chat.apply should hold no path for it"));
    }

    static Stream<Arguments> applyCases() {
        var finding = Generators.nonBlankStrings().next();
        return Stream.of(
                Arguments.of("queued", ChatApplyPrimitive.ApplyResult.queued(), ChatApplyPrimitive.Outcome.QUEUED),
                Arguments.of("applied", ChatApplyPrimitive.ApplyResult.applied(), ChatApplyPrimitive.Outcome.APPLIED),
                Arguments.of("applied with the entry a follow-up opened",
                        ChatApplyPrimitive.ApplyResult.applied("ent-%016x".formatted(Generators.longs(0,
                                Long.MAX_VALUE).next())), ChatApplyPrimitive.Outcome.APPLIED),
                Arguments.of("refused", ChatApplyPrimitive.ApplyResult.refused(finding),
                        ChatApplyPrimitive.Outcome.REFUSED));
    }

    private Set<Path> files() throws IOException {
        try (var paths = Files.walk(base)) {
            return paths.filter(Files::isRegularFile).collect(Collectors.toCollection(HashSet::new));
        }
    }

    private static Set<String> wireNames(PrimitiveRegistry registry, String id) {
        var primitive = registry.find(id).orElseThrow();
        return Arrays.stream(primitive.outcomeType().getEnumConstants())
                .map(outcome -> ((PrimitiveOutcome) outcome).wireName())
                .collect(Collectors.toUnmodifiableSet());
    }

    private static ChatRouting routing(@Nullable RoleForm qualification) {
        var role = ChatFixtures.effectiveRole(REPLAN);
        RoleResolver resolver = createMock(RoleResolver.class);
        expect(resolver.resolve(REPLAN)).andReturn(new RoleResolution.Defined(role));
        QualificationLookup lookup = createMock(QualificationLookup.class);
        expect(lookup.qualifiedForm(REPLAN, role.qualificationDigest(), RoleForm.WARM))
                .andReturn(Optional.ofNullable(qualification));
        ChatRouting.ReadOnlyContract contract = createMock(ChatRouting.ReadOnlyContract.class);
        expect(contract.confines()).andReturn(true).anyTimes();
        expect(contract.readOnlyToolSet(role.harness())).andReturn(Optional.of(ToolSet.ENFORCED)).anyTimes();
        expect(contract.declaresResourceTools(role.harness())).andReturn(true).anyTimes();
        replay(resolver, lookup, contract);
        return new ChatRouting(resolver, lookup, contract);
    }
}
