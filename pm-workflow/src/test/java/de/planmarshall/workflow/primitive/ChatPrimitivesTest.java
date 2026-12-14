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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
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
    Path root;

    private String planId;
    private ChatRecordStore store;
    private ChatSubject subject;

    @BeforeEach
    void setUp() {
        planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        store = new ChatRecordStore(root);
        subject = new ChatSubject.Plan(planId);
    }

    @Test
    @DisplayName("all chat primitives are registered with their closed outcomes")
    void allPrimitivesAreRegistered() {
        var registry = new PrimitiveRegistry(List.of(
                new ChatOpenPrimitive(routing(Optional.of(RoleForm.FRESH)), store),
                new ChatRoutePrimitive(),
                new ChatApplyPrimitive((subject, proposalId, change) -> ChatApplyPrimitive.ApplyResult.applied()),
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
        var qualified = new ChatOpenPrimitive(routing(Optional.of(RoleForm.FRESH)), store);
        var opened = qualified.execute(null, new ChatOpenPrimitive.Params(subject));
        var refused = new ChatOpenPrimitive(routing(Optional.empty()), store)
                .execute(null, new ChatOpenPrimitive.Params(subject));
        var stored = store.current(subject.recordSubject(), subject.recordScope());

        assertAll(
                () -> assertEquals(ChatOpenPrimitive.Outcome.OPENED, opened.outcome(),
                        "a qualified route should open the chat"),
                () -> assertTrue(stored.isPresent(), "the opened chat should have a record"),
                () -> assertEquals(stored.orElseThrow().chatId().value(), opened.updatedFacts().get("chat_id"),
                        "the opened result should carry the chat id"),
                () -> assertEquals("replan", opened.updatedFacts().get("role"),
                        "the opened result should carry the routed role"),
                () -> assertEquals(ChatOpenPrimitive.Outcome.REFUSED, refused.outcome(),
                        "an unqualified route should refuse the chat"),
                () -> assertEquals("role_unqualified", refused.updatedFacts().get("reason"),
                        "the refusal should carry the disabled reason code"));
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

    @Test
    @DisplayName("chat.apply produces queued, applied and refused with the finding")
    void applyProducesAllOutcomes() {
        ChatApplyPrimitive.ApplyPort queuedPort = createMock(ChatApplyPrimitive.ApplyPort.class);
        expect(queuedPort.apply(subject, "P-1", "change-1"))
                .andReturn(ChatApplyPrimitive.ApplyResult.queued());
        replay(queuedPort);
        ChatApplyPrimitive.ApplyPort appliedPort = createMock(ChatApplyPrimitive.ApplyPort.class);
        expect(appliedPort.apply(subject, "P-2", "change-2"))
                .andReturn(ChatApplyPrimitive.ApplyResult.applied());
        replay(appliedPort);
        ChatApplyPrimitive.ApplyPort refusedPort = createMock(ChatApplyPrimitive.ApplyPort.class);
        expect(refusedPort.apply(subject, "P-3", "change-3"))
                .andReturn(ChatApplyPrimitive.ApplyResult.refused("the check failed"));
        replay(refusedPort);

        var queued = new ChatApplyPrimitive(queuedPort)
                .execute(null, new ChatApplyPrimitive.Params(subject, "P-1", "change-1"));
        var applied = new ChatApplyPrimitive(appliedPort)
                .execute(null, new ChatApplyPrimitive.Params(subject, "P-2", "change-2"));
        var refused = new ChatApplyPrimitive(refusedPort)
                .execute(null, new ChatApplyPrimitive.Params(subject, "P-3", "change-3"));

        assertAll(
                () -> assertEquals(ChatApplyPrimitive.Outcome.QUEUED, queued.outcome(),
                        "the port should answer queued"),
                () -> assertEquals(ChatApplyPrimitive.Outcome.APPLIED, applied.outcome(),
                        "the port should answer applied"),
                () -> assertEquals(ChatApplyPrimitive.Outcome.REFUSED, refused.outcome(),
                        "the port should answer refused"),
                () -> assertEquals("the check failed", refused.updatedFacts().get("finding"),
                        "the refusal should carry the finding"));
        verify(queuedPort, appliedPort, refusedPort);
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

    private static Set<String> wireNames(PrimitiveRegistry registry, String id) {
        var primitive = registry.find(id).orElseThrow();
        return Arrays.stream(primitive.outcomeType().getEnumConstants())
                .map(outcome -> ((PrimitiveOutcome) outcome).wireName())
                .collect(Collectors.toUnmodifiableSet());
    }

    private static ChatRouting routing(Optional<RoleForm> qualification) {
        var role = ChatFixtures.effectiveRole(REPLAN);
        RoleResolver resolver = createMock(RoleResolver.class);
        expect(resolver.resolve(REPLAN)).andReturn(new RoleResolution.Defined(role));
        QualificationLookup lookup = createMock(QualificationLookup.class);
        expect(lookup.qualifiedForm(REPLAN, role.qualificationDigest(), role.form())).andReturn(qualification);
        replay(resolver, lookup);
        return new ChatRouting(resolver, lookup);
    }
}
