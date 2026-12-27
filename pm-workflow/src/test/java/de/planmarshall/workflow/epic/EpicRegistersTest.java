/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.NeedsOperatorSource;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.OriginKind;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;
import de.planmarshall.core.store.EpicRegisterItemCodec;
import de.planmarshall.core.store.EpicRegisterStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link EpicRegisters} validates and applies the epic's register-item submits and the state moves over
 * {@link EpicRegisterStore}, turns a fired watch into a finding or closes it, answers the watch-firing check as a value
 * for {@code epic.next-work}, and offers the new open findings through {@link NeedsOperatorSource}.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic registers")
class EpicRegistersTest {

    // The fixture paths name files of a workspace view; the rule id is the specification's.
    private static final List<String> RULES = List.of("PM-WF-15");
    private static final String FILE_A = "pm-core/src/main/java/de/planmarshall/core/store/EpicSpec.java";
    private static final String FILE_B = "pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAct.java";

    @TempDir
    Path base;

    private String epicId;
    private String projectId;
    private Path ledgerDirectory;
    private LockKey epicLock;
    private LockManager locks;
    private EpicRegisterStore store;
    private EpicRegisters registers;
    private AuditSink auditSink;

    @BeforeEach
    void setUp() throws Exception {
        var suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
        ledgerDirectory = base.resolve("epics").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        epicLock = LockKey.epic(base, projectId, epicId);
        store = new EpicRegisterStore(ledgerDirectory, epicLock, locks);
        registers = new EpicRegisters(store, epicId, locks, epicLock);
    }

    private static String suffix() {
        return "%d".formatted(Generators.integers(1_000, 999_999).next());
    }

    private String planId() {
        return "plan-" + suffix();
    }

    private static String text(int minLength, int maxLength) {
        return Generators.letterStrings(minLength, maxLength).next();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    }

    private static Trigger landingTrigger(String planId) {
        return new Trigger(TriggerKind.LANDING, planId, List.of());
    }

    private static Trigger baseAdvancedTrigger(List<String> paths) {
        return new Trigger(TriggerKind.BASE_ADVANCED, null, paths);
    }

    private static EpicRegisterItem accepted(EpicRegisters.Result result) {
        return assertInstanceOf(EpicRegisters.Accepted.class, result, "the result is accepted").item();
    }

    private static EpicRegisters.Refused refused(EpicRegisters.Result result, String reason) {
        var refused = assertInstanceOf(EpicRegisters.Refused.class, result, "the result is refused");
        assertEquals(reason, refused.reason(), "the refusal names its reason");
        return refused;
    }

    private EpicRegisterItem submitFinding(Origin origin, Instant at) {
        return accepted(registers.submit(new EpicRegisters.Submit(Register.FINDINGS, text(10, 60), RULES, origin,
                null), at, auditSink));
    }

    private EpicRegisterItem submitWatch(Trigger trigger, Instant at) {
        return accepted(registers.submit(new EpicRegisters.Submit(Register.WATCHES, text(10, 60), RULES,
                new Origin(OriginKind.OBSERVATION, null), trigger), at, auditSink));
    }

    @Test
    @DisplayName("a landing and an inbox finding each add an item")
    void landingAndInboxFindingEachAddAnItem() {
        var landingRef = planId();
        var messageRef = "msg-" + suffix();
        var at = instant();

        var landing = submitFinding(new Origin(OriginKind.LANDING, landingRef), at);
        var message = submitFinding(new Origin(OriginKind.MESSAGE, messageRef), at);

        assertAll("the two opened items",
                () -> assertEquals(List.of(landing, message), store.current().items(),
                        "both items are current records in order"),
                () -> assertEquals(OriginKind.LANDING, landing.origin().kind(), "the landing origin is kept"),
                () -> assertEquals(landingRef, landing.origin().ref(), "the landing ref is the plan id"),
                () -> assertEquals(OriginKind.MESSAGE, message.origin().kind(), "the message origin is kept"),
                () -> assertEquals(messageRef, message.origin().ref(), "the message ref is the message id"),
                () -> assertTrue(store.current().items().stream().allMatch(
                                item -> item.register() == Register.FINDINGS && item.state() == State.OPEN),
                        "both items are open findings"));
    }

    @Test
    @DisplayName("a finding moves to the watches and back as a new record")
    void movesAFindingToTheWatchesAndBack() {
        var at = instant();
        var finding = submitFinding(new Origin(OriginKind.OBSERVATION, null), at);
        var trigger = landingTrigger(planId());

        var moved = accepted(registers.moveToWatches(finding.itemId(), trigger, at.plusSeconds(1), auditSink));
        var back = accepted(registers.moveToFindings(finding.itemId(), at.plusSeconds(2), auditSink));

        assertAll("the moves between the registers",
                () -> assertEquals(Register.WATCHES, moved.register(), "the moved item is a watch"),
                () -> assertEquals(State.KEPT, moved.state(), "a moved watch is kept"),
                () -> assertEquals(trigger, moved.trigger(), "the watch carries its trigger"),
                () -> assertEquals(finding.openedAt(), moved.openedAt(), "a move keeps the opening"),
                () -> assertEquals(Register.FINDINGS, back.register(), "the item moved back to findings"),
                () -> assertEquals(State.KEPT, back.state(), "the moved finding is kept"),
                () -> assertNull(back.trigger(), "a finding carries no trigger"),
                () -> assertEquals(finding.openedAt(), back.openedAt(), "the move back keeps the opening"));
    }

    @Test
    @DisplayName("an item takes each of the kept, dropped and promoted states")
    void appliesTheStates() {
        var at = instant();
        var keptFinding = submitFinding(new Origin(OriginKind.OBSERVATION, null), at);
        var keptWatch = submitWatch(baseAdvancedTrigger(List.of(FILE_A)), at);
        var dropped = submitFinding(new Origin(OriginKind.OBSERVATION, null), at);
        var promoted = submitFinding(new Origin(OriginKind.OBSERVATION, null), at);
        var promotedTo = planId();
        var reason = text(10, 60);

        var kept = accepted(registers.keep(keptFinding.itemId(), at.plusSeconds(1), auditSink));
        var watch = accepted(registers.keep(keptWatch.itemId(), at.plusSeconds(1), auditSink));
        var droppedItem = accepted(registers.drop(dropped.itemId(), reason, at.plusSeconds(1), auditSink));
        var promotedItem = accepted(registers.promote(promoted.itemId(), promotedTo, at.plusSeconds(1), auditSink));

        assertAll("the item states",
                () -> assertEquals(State.KEPT, kept.state(), "a kept finding keeps its register"),
                () -> assertNull(kept.trigger(), "a kept finding has no trigger"),
                () -> assertEquals(Register.WATCHES, watch.register(), "a kept watch stays a watch"),
                () -> assertEquals(keptWatch.trigger(), watch.trigger(), "a kept watch keeps its trigger"),
                () -> assertEquals(State.DROPPED, droppedItem.state(), "a dropped item is dropped"),
                () -> assertEquals(reason, droppedItem.dropReason(), "the drop carries the reason"),
                () -> assertNull(droppedItem.promotedTo(), "a dropped item promotes to nothing"),
                () -> assertEquals(State.PROMOTED, promotedItem.state(), "a promoted item is promoted"),
                () -> assertEquals(promotedTo, promotedItem.promotedTo(), "the promotion names its row"),
                () -> assertNull(promotedItem.dropReason(), "a promoted item carries no drop reason"));
    }

    @Test
    @DisplayName("a watch that fires becomes an open finding or closes with its rationale")
    void recheckTurnsAFiredWatchIntoAFindingOrClosesIt() {
        var at = instant();
        var fired = submitWatch(landingTrigger(planId()), at);
        var closed = submitWatch(baseAdvancedTrigger(List.of(FILE_A)), at);
        var rationale = text(10, 60);

        var finding = accepted(registers.recheckToFinding(fired.itemId(), at.plusSeconds(1), auditSink));
        var dropped = accepted(registers.recheckClose(closed.itemId(), rationale, at.plusSeconds(1), auditSink));

        assertAll("the watch re-check",
                () -> assertEquals(Register.FINDINGS, finding.register(), "the fired watch becomes a finding"),
                () -> assertEquals(State.OPEN, finding.state(), "the new finding is open"),
                () -> assertNull(finding.trigger(), "the finding carries no trigger"),
                () -> assertEquals(fired.openedAt(), finding.openedAt(), "the opening is kept on becoming a finding"),
                () -> assertEquals(at.plusSeconds(1), finding.updatedAt(), "the updating record is stamped"),
                () -> assertEquals(Register.WATCHES, dropped.register(), "the closed watch stays in the watches"),
                () -> assertEquals(State.DROPPED, dropped.state(), "the closed watch is dropped"),
                () -> assertEquals(rationale, dropped.dropReason(), "the closure carries its rationale"),
                () -> assertEquals(closed.trigger(), dropped.trigger(), "the closed watch keeps its trigger"));
    }

    @Test
    @DisplayName("the watch trigger check answers for fired and unfired triggers")
    void watchTriggerCheckAnswersForFiredAndUnfiredTriggers() {
        var at = instant();
        var planA = planId();
        var planB = planId();
        var named = submitWatch(landingTrigger(planA), at);
        var epic = submitWatch(new Trigger(TriggerKind.LANDING, null, List.of()), at);
        var pathWatch = submitWatch(baseAdvancedTrigger(List.of(FILE_A)), at);
        var anyBase = submitWatch(baseAdvancedTrigger(List.of()), at);

        assertAll("the named landing trigger",
                () -> assertTrue(EpicRegisters.anyWatchTriggerFired(List.of(named),
                        new EpicRegisters.Landing(planA)), "the named plan landing fires the watch"),
                () -> assertFalse(EpicRegisters.anyWatchTriggerFired(List.of(named),
                        new EpicRegisters.Landing(planB)), "another plan landing does not fire it"));
        assertAll("the epic landing trigger",
                () -> assertTrue(EpicRegisters.anyWatchTriggerFired(List.of(epic),
                        new EpicRegisters.Landing(planB)), "any landing fires the epic-wide watch"),
                () -> assertFalse(EpicRegisters.anyWatchTriggerFired(List.of(epic),
                        new EpicRegisters.BaseAdvanced(Set.of(FILE_A))), "a base advance does not fire it"));
        assertAll("the base advance path trigger",
                () -> assertTrue(EpicRegisters.anyWatchTriggerFired(List.of(pathWatch),
                        new EpicRegisters.BaseAdvanced(Set.of(FILE_A))), "the named path advance fires it"),
                () -> assertFalse(EpicRegisters.anyWatchTriggerFired(List.of(pathWatch),
                        new EpicRegisters.BaseAdvanced(Set.of(FILE_B))), "another path advance does not fire it"),
                () -> assertFalse(EpicRegisters.anyWatchTriggerFired(List.of(pathWatch),
                        new EpicRegisters.Landing(null)), "a landing does not fire a base advance watch"));
        assertAll("the any base advance trigger",
                () -> assertTrue(EpicRegisters.anyWatchTriggerFired(List.of(anyBase),
                        new EpicRegisters.BaseAdvanced(Set.of(FILE_B))), "any advance fires the pathless watch"));
    }

    @Test
    @DisplayName("the watch trigger check is a predicate value for epic.next-work")
    void watchTriggerCheckIsAPredicateValueForNextWork() {
        var at = instant();
        var watch = submitWatch(baseAdvancedTrigger(List.of(FILE_A)), at);
        var predicates = Map.of(EpicNextWork.Outcome.WATCH_FIRED,
                registers.watchFired(new EpicRegisters.BaseAdvanced(Set.of(FILE_A))));

        assertTrue(predicates.get(EpicNextWork.Outcome.WATCH_FIRED).getAsBoolean(),
                "the fired watch answers watch_fired");
        accepted(registers.recheckClose(watch.itemId(), text(10, 60), at.plusSeconds(1), auditSink));
        assertFalse(predicates.get(EpicNextWork.Outcome.WATCH_FIRED).getAsBoolean(),
                "the closed watch no longer answers watch_fired");
    }

    @Test
    @DisplayName("only open findings after the last committed disposition are new")
    void countsOnlyOpenFindingsOpenedAfterTheLastCommittedDisposition() {
        var t0 = instant();
        var t1 = t0.plusSeconds(60);
        var t2 = t0.plusSeconds(120);
        var earlier = submitFinding(new Origin(OriginKind.OBSERVATION, null), t0);
        var decided = submitFinding(new Origin(OriginKind.OBSERVATION, null), t0);
        accepted(registers.drop(decided.itemId(), text(10, 60), t1, auditSink));
        var later = submitFinding(new Origin(OriginKind.OBSERVATION, null), t2);
        var watch = submitWatch(baseAdvancedTrigger(List.of(FILE_A)), t0);
        var turned = accepted(registers.recheckToFinding(watch.itemId(), t2, auditSink));
        var openWatch = submitWatch(baseAdvancedTrigger(List.of(FILE_B)), t2);
        var kept = submitFinding(new Origin(OriginKind.OBSERVATION, null), t0);
        accepted(registers.keep(kept.itemId(), t1, auditSink));

        var newFindings = registers.newFindings();

        assertAll("the new findings count",
                () -> assertEquals(Set.of(later.itemId(), turned.itemId()),
                        Set.copyOf(newFindings.stream().map(EpicRegisterItem::itemId).toList()),
                        "only the open findings after the disposition count"),
                () -> assertFalse(newFindings.stream().anyMatch(item -> item.itemId().equals(earlier.itemId())),
                        "the finding opened before the disposition is not new"),
                () -> assertFalse(newFindings.stream().anyMatch(item -> item.itemId().equals(openWatch.itemId())),
                        "an open watch is not a finding"),
                () -> assertEquals(2, registers.newFindingsCount(), "the new findings count is two"),
                () -> assertEquals(t2, registers.contributions().getFirst().since(),
                        "the entry waits since the oldest new finding"),
                () -> assertEquals(t0, turned.openedAt(), "the turned watch keeps its original opening"));
    }

    @Test
    @DisplayName("a historical disposition still dates an older open finding")
    void historicalDispositionStillDatesAnOlderOpenFinding() {
        var t0 = instant();
        var t2 = t0.plusSeconds(60);
        var t3 = t0.plusSeconds(120);
        var earlier = submitFinding(new Origin(OriginKind.OBSERVATION, null), t0);
        var watch = submitWatch(baseAdvancedTrigger(List.of(FILE_A)), t0);
        accepted(registers.keep(watch.itemId(), t2, auditSink));
        var turned = accepted(registers.recheckToFinding(watch.itemId(), t3, auditSink));

        var newFindings = registers.newFindings();

        assertAll("the historical disposition",
                () -> assertEquals(List.of(turned.itemId()),
                        newFindings.stream().map(EpicRegisterItem::itemId).toList(),
                        "only the finding after the historical disposition is new"),
                () -> assertFalse(newFindings.stream().anyMatch(item -> item.itemId().equals(earlier.itemId())),
                        "the older open finding is not new after the move"),
                () -> assertEquals(1, registers.newFindingsCount(), "the count ignores the older finding"),
                () -> assertEquals(t3, registers.contributions().getFirst().since(),
                        "a turned watch waits since it became a finding"));
    }

    @Test
    @DisplayName("a torn tail without its newline is not a committed disposition")
    void tornTailDispositionIsNotCommitted() {
        var t0 = instant();
        var t1 = t0.plusSeconds(60);
        var open = submitFinding(new Origin(OriginKind.OBSERVATION, null), t0);
        var torn = EpicRegisterItem.builder().formatVersion(EpicRegisterItem.FORMAT_VERSION)
                .itemId("EI-2").register(Register.FINDINGS).statement(text(10, 60)).rules(RULES)
                .origin(new Origin(OriginKind.OBSERVATION, null)).state(State.KEPT)
                .openedAt(t0).updatedAt(t1).build();
        appendWithoutNewline(EpicRegisterItemCodec.write(torn));

        var newFindings = registers.newFindings();

        assertEquals(List.of(open.itemId()), newFindings.stream().map(EpicRegisterItem::itemId).toList(),
                "the torn tail record is ignored as a disposition");
    }

    private void appendWithoutNewline(byte[] encoded) {
        try {
            Files.write(store.store(), encoded, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("the findings item is offered only while the new count is above zero")
    void offersTheFindingsItemOnlyWhileNewFindingsWait() {
        var t0 = instant();
        var t1 = t0.plusSeconds(60);
        var open = submitFinding(new Origin(OriginKind.OBSERVATION, null), t0);
        var decided = submitFinding(new Origin(OriginKind.OBSERVATION, null), t0);
        accepted(registers.drop(decided.itemId(), text(10, 60), t1, auditSink));
        NeedsOperatorSource source = registers;

        assertTrue(source.contributions().isEmpty(), "no item is offered at a zero count");
        assertEquals(0, registers.newFindingsCount(), "an older open finding is not new");

        var fresh = submitFinding(new Origin(OriginKind.OBSERVATION, null), t1.plusSeconds(60));
        var offered = source.contributions();

        assertEquals(1, offered.size(), "one kind is offered while findings wait");
        assertAll("the findings entry",
                () -> assertEquals(NeedsOperatorSource.Kind.FINDINGS, offered.getFirst().kind(),
                        "the offered kind is findings"),
                () -> assertEquals(1, offered.getFirst().count(), "the entry counts the new finding"),
                () -> assertEquals("/api/v1/epics/" + epicId + "/registers/findings/items/" + fresh.itemId(),
                        offered.getFirst().address(), "the entry addresses the first new finding"),
                () -> assertEquals(t1.plusSeconds(60), offered.getFirst().since(),
                        "the entry waits since the finding was opened"),
                () -> assertFalse(offered.getFirst().address().contains(open.itemId()),
                        "the older open finding is not the first new one"));
    }

    @Test
    @DisplayName("a watch without a trigger and a finding with one are refused")
    void refusesTriggerMismatch() {
        var at = instant();
        var withoutTrigger = registers.submit(new EpicRegisters.Submit(Register.WATCHES, text(10, 60), RULES,
                new Origin(OriginKind.OBSERVATION, null), null), at, auditSink);
        var withTrigger = registers.submit(new EpicRegisters.Submit(Register.FINDINGS, text(10, 60), RULES,
                new Origin(OriginKind.OBSERVATION, null), landingTrigger(planId())), at, auditSink);

        assertAll("the trigger refusals",
                () -> refused(withoutTrigger, EpicRegisters.TRIGGER_REQUIRED),
                () -> refused(withTrigger, EpicRegisters.TRIGGER_FORBIDDEN),
                () -> assertTrue(store.current().items().isEmpty(), "no item was written on refusal"));
    }

    @Test
    @DisplayName("the submit statement and rule bounds are refused outside them")
    void refusesStatementAndRuleBounds() {
        var at = instant();
        var origin = new Origin(OriginKind.OBSERVATION, null);

        assertAll("the submit bounds",
                () -> refused(registers.submit(new EpicRegisters.Submit(Register.FINDINGS,
                                "x".repeat(EpicRegisters.STATEMENT_MIN_LENGTH - 1), RULES, origin, null), at,
                        auditSink), EpicRegisters.STATEMENT_BOUND),
                () -> accepted(registers.submit(new EpicRegisters.Submit(Register.FINDINGS,
                        "x".repeat(EpicRegisters.STATEMENT_MIN_LENGTH), RULES, origin, null), at, auditSink)),
                () -> refused(registers.submit(new EpicRegisters.Submit(Register.FINDINGS,
                                "x".repeat(EpicRegisters.STATEMENT_MAX_LENGTH + 1), RULES, origin, null), at,
                        auditSink), EpicRegisters.STATEMENT_BOUND),
                () -> refused(registers.submit(new EpicRegisters.Submit(Register.FINDINGS, text(10, 60),
                                List.of("x".repeat(EpicRegisters.RULE_MAX_LENGTH + 1)), origin, null), at, auditSink),
                        EpicRegisters.RULE_BOUND));
    }

    @Test
    @DisplayName("a register write under a plan lock is refused")
    void refusesARegisterWriteUnderAPlanLock() {
        var planLock = LockKey.plan(base, projectId, planId());

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> new EpicRegisterStore(ledgerDirectory, planLock, createMock(LockManager.class)),
                "the register store refuses a plan lock");

        assertTrue(refusal.getMessage().contains("epic lock"),
                "the refusal names the epic lock it requires");
    }

    @Test
    @DisplayName("a transition of an unknown item is refused")
    void refusesATransitionOfAnUnknownItem() {
        var at = instant();
        var unknown = "EI-" + Generators.integers(1, 999).next();

        assertAll("the unknown item refusals",
                () -> refused(registers.keep(unknown, at, auditSink), EpicRegisters.UNKNOWN_ITEM),
                () -> refused(registers.drop(unknown, text(10, 60), at, auditSink), EpicRegisters.UNKNOWN_ITEM),
                () -> refused(registers.promote(unknown, planId(), at, auditSink), EpicRegisters.UNKNOWN_ITEM),
                () -> refused(registers.recheckToFinding(unknown, at, auditSink), EpicRegisters.UNKNOWN_ITEM));
    }
}
