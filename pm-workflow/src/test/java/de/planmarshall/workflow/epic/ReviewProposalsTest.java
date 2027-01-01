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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.OriginKind;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;
import de.planmarshall.core.store.EpicRegisterItemCodec;
import de.planmarshall.core.store.EpicRegisterStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ReviewDraft;
import de.planmarshall.core.store.ReviewDraft.Disposition;
import de.planmarshall.core.store.ReviewDraft.Item;
import de.planmarshall.core.store.ReviewDraft.Proposal;
import de.planmarshall.core.store.ReviewDraftStore;
import de.planmarshall.workflow.epic.ReviewProposals.Accepted;
import de.planmarshall.workflow.epic.ReviewProposals.Refused;
import de.planmarshall.workflow.epic.ReviewProposals.Submitted;
import de.planmarshall.workflow.task.PlanActRefusal;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link ReviewProposals} opens the review of a register with the planning role's proposals (PM-WF-15): the guard of
 * {@code review.open} finds an open item without a proposal, the submit of the role writes proposals into the draft
 * and never a disposition, and each refusal names its item and writes nothing. A review without any proposal is still
 * finished by the operator.
 */
@EnableGeneratorController
@DisplayName("Review proposals")
class ReviewProposalsTest {

    // The rule id is the specification's; the proposal kinds and the refusal codes are the contract's wire names.
    private static final List<String> RULES = List.of("PM-WF-15");
    private static final String KEEP = "keep";
    private static final String DROP = "drop";
    private static final String PROMOTE = "promote";
    private static final String MOVE_TO_WATCHES = "move_to_watches";

    @TempDir
    Path base;

    private String suffix;
    private String epicId;
    private Instant at;
    private Clock clock;
    private Path ledgerDirectory;
    private JournalScope scope;
    private LockManager locks;
    private AuditSink auditSink;
    private EpicHeaderStore headers;
    private EpicRegisterStore registerStore;
    private EpicRegisters registers;
    private ReviewDraftStore drafts;

    @BeforeEach
    void setUp() throws Exception {
        suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        var projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
        at = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
        clock = Clock.fixed(at, ZoneOffset.UTC);
        ledgerDirectory = base.resolve("ledger").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        LockKey epicLock = LockKey.epic(base, projectId, epicId);
        scope = JournalScope.epic(base, projectId, epicId);
        Files.createDirectories(scope.pathBase());
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        headers = new EpicHeaderStore(ledgerDirectory, epicLock, locks);
        registerStore = new EpicRegisterStore(ledgerDirectory, epicLock, locks);
        registers = new EpicRegisters(registerStore, epicId, locks, epicLock);
        drafts = new ReviewDraftStore(scope, locks, auditSink, clock);
        headers.create(header(Lifecycle.ACTIVE));
    }

    private static String text(int min, int max) {
        return Generators.letterStrings(min, max).next();
    }

    private EpicHeader header(Lifecycle lifecycle) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title("Epic " + epicId)
                .createdAt(at)
                .sources(List.of())
                .workstreams(List.of(new Workstream("ws-one", text(5, 30), 1)))
                .parallelizationScope(4)
                .autoStart(true)
                .overlapMaxFiles(0)
                .lifecycle(lifecycle)
                .terminalReason(lifecycle == Lifecycle.TERMINAL ? TerminalReason.COMPLETED : null)
                .archivedAt(null)
                .completionReview(null)
                .build();
    }

    private EpicRegisterItem openFinding() {
        return accepted(registers.submit(new EpicRegisters.Submit(Register.FINDINGS, text(10, 60), RULES,
                new Origin(OriginKind.OBSERVATION, null), null), at, auditSink));
    }

    private EpicRegisterItem openWatch() {
        var planId = "plan-" + suffix;
        return accepted(registers.submit(new EpicRegisters.Submit(Register.WATCHES, text(10, 60), RULES,
                        new Origin(OriginKind.LANDING, planId), new Trigger(TriggerKind.LANDING, planId, List.of())), at,
                auditSink));
    }

    private static EpicRegisterItem accepted(EpicRegisters.Result result) {
        return assertInstanceOf(EpicRegisters.Accepted.class, result, "the register result is accepted").item();
    }

    private EpicRegisterItem withState(EpicRegisterItem item, State state, @Nullable String dropReason) {
        return EpicRegisterItem.builder()
                .formatVersion(item.formatVersion())
                .itemId(item.itemId())
                .register(item.register())
                .statement(item.statement())
                .rules(item.rules())
                .origin(item.origin())
                .state(state)
                .dropReason(dropReason)
                .trigger(item.trigger())
                .promotedTo(item.promotedTo())
                .dispositionOrigin(item.dispositionOrigin())
                .openedAt(item.openedAt())
                .updatedAt(at.plusSeconds(1))
                .build();
    }

    private ReviewProposals proposals() {
        return proposals(false);
    }

    private ReviewProposals proposals(boolean projectReleased) {
        return new ReviewProposals(ledgerDirectory, scope, locks, auditSink, clock, null, projectReleased);
    }

    private static Submitted proposal(EpicRegisterItem item, String kind) {
        return new Submitted(item.itemId(), kind, text(5, 50));
    }

    private List<EpicRegisterItem> items() {
        return registerStore.current().items();
    }

    @Test
    @DisplayName("an open item without a proposal is found, and none once every open item has one")
    void openItemWithoutProposalIsFoundUntilEveryOpenItemHasOne() {
        var first = openFinding();
        var second = openFinding();
        var watch = openWatch();
        var beforeAnyDraft = ReviewProposals.withoutProposal(items(), Register.FINDINGS, null);

        var one = assertInstanceOf(Accepted.class,
                proposals().submit(Register.FINDINGS, List.of(proposal(first, KEEP))),
                "the first proposal is accepted").draft();
        var afterOne = ReviewProposals.withoutProposal(items(), Register.FINDINGS, one);
        var missingAfterOne = ReviewProposals.proposalMissing(items(), Register.FINDINGS, one);
        var both = assertInstanceOf(Accepted.class,
                proposals().submit(Register.FINDINGS, List.of(proposal(second, DROP))),
                "the second proposal is accepted").draft();

        assertAll("the guard of review.open",
                () -> assertEquals(List.of(first.itemId(), second.itemId()), beforeAnyDraft,
                        "without a draft every open finding lacks one"),
                () -> assertTrue(ReviewProposals.proposalMissing(items(), Register.FINDINGS, null),
                        "without a draft a proposal is missing"),
                () -> assertEquals(List.of(second.itemId()), afterOne, "the item without a proposal is named"),
                () -> assertTrue(missingAfterOne, "one open item still lacks a proposal"),
                () -> assertFalse(ReviewProposals.proposalMissing(items(), Register.FINDINGS, both),
                        "no proposal is missing once each has one"),
                () -> assertEquals(List.of(watch.itemId()),
                        ReviewProposals.withoutProposal(items(), Register.WATCHES, null),
                        "the other register is judged by its own items"));
    }

    @Test
    @DisplayName("an item that is not open needs no proposal")
    void itemThatIsNotOpenNeedsNoProposal() {
        var kept = openFinding();
        registerStore.change(withState(kept, State.KEPT, null), auditSink);

        assertFalse(ReviewProposals.proposalMissing(items(), Register.FINDINGS, null),
                "a kept item asks for no proposal");
    }

    @Test
    @DisplayName("a submit writes the proposals of all four kinds and no disposition")
    void submitWritesTheProposalsAndNoDisposition() {
        var keep = openFinding();
        var drop = openFinding();
        var promote = openFinding();
        var move = openFinding();
        var untouched = openFinding();
        var submitted = List.of(proposal(keep, KEEP), proposal(drop, DROP), proposal(promote, PROMOTE),
                proposal(move, MOVE_TO_WATCHES));

        var result = proposals().submit(Register.FINDINGS, submitted);

        var draft = assertInstanceOf(Accepted.class, result, "the submit is accepted").draft();
        var stored = drafts.read().orElseThrow();
        assertAll("the written draft",
                () -> assertEquals(draft, stored, "the answer is the stored draft"),
                () -> assertEquals(Register.FINDINGS, stored.register(), "the draft reviews the findings"),
                () -> assertEquals(at, stored.updatedAt(), "the write is stamped by the clock"),
                () -> assertEquals(new Proposal(Proposal.Kind.KEEP, submitted.get(0).rationale()),
                        stored.item(keep.itemId()).orElseThrow().proposal(), "the keep proposal is written"),
                () -> assertEquals(new Proposal(Proposal.Kind.DROP, submitted.get(1).rationale()),
                        stored.item(drop.itemId()).orElseThrow().proposal(), "the drop proposal is written"),
                () -> assertEquals(new Proposal(Proposal.Kind.PROMOTE, submitted.get(2).rationale()),
                        stored.item(promote.itemId()).orElseThrow().proposal(), "the promote proposal is written"),
                () -> assertEquals(new Proposal(Proposal.Kind.MOVE_TO_WATCHES, submitted.get(3).rationale()),
                        stored.item(move.itemId()).orElseThrow().proposal(),
                        "the move_to_watches proposal is written"),
                () -> assertEquals(Set.of(Proposal.Kind.values()),
                        Set.copyOf(stored.items().stream().filter(item -> item.proposal() != null)
                                .map(item -> item.proposal().kind()).toList()),
                        "every proposal kind is written"),
                () -> assertNull(stored.item(untouched.itemId()).orElseThrow().proposal(),
                        "an item without a proposal stays without"),
                () -> assertTrue(stored.items().stream().allMatch(item -> item.disposition() == null),
                        "no disposition is written by a submit"),
                () -> assertTrue(items().stream().allMatch(item -> item.state() == State.OPEN),
                        "the register is not changed by a submit"));
    }

    @Test
    @DisplayName("a submit keeps the operator's disposition of another item and adds a new open item")
    void submitKeepsDispositionsAndAddsNewOpenItems() {
        var decided = openFinding();
        var reviewed = EpicRegisterItemCodec.version(decided);
        var before = new ReviewDraft(ReviewDraft.FORMAT_VERSION, 0L, Register.FINDINGS,
                List.of(new Item(decided.itemId(), null, Disposition.keep(), reviewed, null)), at.minusSeconds(1));
        drafts.write(before, 0L);
        var later = openFinding();

        var result = proposals().submit(Register.FINDINGS, List.of(proposal(later, PROMOTE)));

        var draft = assertInstanceOf(Accepted.class, result, "the submit is accepted").draft();
        assertAll("the extended draft",
                () -> assertEquals(before.items().getFirst(), draft.item(decided.itemId()).orElseThrow(),
                        "the decided item is unchanged"),
                () -> assertEquals(Proposal.Kind.PROMOTE,
                        draft.item(later.itemId()).orElseThrow().proposal().kind(),
                        "the new open item carries its proposal"),
                () -> assertNull(draft.item(later.itemId()).orElseThrow().disposition(),
                        "the new open item is undecided"));
    }

    @Test
    @DisplayName("an unknown item refuses the submit by name and writes nothing")
    void unknownItemRefusesTheSubmit() {
        var known = openFinding();
        var unknown = "EI-" + Generators.integers(100_000, 999_999).next();

        var result = proposals().submit(Register.FINDINGS,
                List.of(proposal(known, KEEP), new Submitted(unknown, KEEP, text(5, 50))));

        assertRefused(result, ReviewProposals.UNKNOWN_ITEM, unknown);
    }

    @Test
    @DisplayName("an item that is not open refuses the submit by name and writes nothing")
    void itemThatIsNotOpenRefusesTheSubmit() {
        var open = openFinding();
        var dropped = openFinding();
        registerStore.change(withState(dropped, State.DROPPED, text(10, 40)), auditSink);

        var result = proposals().submit(Register.FINDINGS, List.of(proposal(open, KEEP), proposal(dropped, KEEP)));

        assertRefused(result, ReviewProposals.ITEM_NOT_OPEN, dropped.itemId());
    }

    @Test
    @DisplayName("a second proposal for one item in the submit refuses it by name and writes nothing")
    void secondProposalInTheSubmitRefusesIt() {
        var item = openFinding();

        var result = proposals().submit(Register.FINDINGS, List.of(proposal(item, KEEP), proposal(item, DROP)));

        assertRefused(result, ReviewProposals.DUPLICATE_PROPOSAL, item.itemId());
    }

    @Test
    @DisplayName("a second proposal for an item the draft has one for is refused and keeps the first")
    void secondProposalBesideTheDraftsIsRefused() {
        var item = openFinding();
        var first = assertInstanceOf(Accepted.class,
                proposals().submit(Register.FINDINGS, List.of(proposal(item, KEEP))),
                "the first proposal is accepted").draft();

        var result = proposals().submit(Register.FINDINGS, List.of(proposal(item, DROP)));

        var refused = assertInstanceOf(Refused.class, result, "the second proposal is refused");
        assertAll("the kept first proposal",
                () -> assertEquals(ReviewProposals.DUPLICATE_PROPOSAL, refused.code(), "the code names the cause"),
                () -> assertEquals(item.itemId(), refused.itemId(), "the refusal names its item"),
                () -> assertEquals(Optional.of(first), drafts.read(), "the draft keeps the first proposal"));
    }

    @Test
    @DisplayName("move_to_watches is a disposition the watches register does not allow")
    void moveToWatchesIsRefusedInAWatchesReview() {
        var watch = openWatch();

        var result = proposals().submit(Register.WATCHES, List.of(proposal(watch, MOVE_TO_WATCHES)));

        assertRefused(result, ReviewProposals.DISPOSITION_NOT_ALLOWED, watch.itemId());
    }

    @Test
    @DisplayName("an item of the other register refuses the submit by name")
    void itemOfTheOtherRegisterRefusesTheSubmit() {
        var watch = openWatch();

        var result = proposals().submit(Register.FINDINGS, List.of(proposal(watch, KEEP)));

        assertRefused(result, ReviewProposals.ITEM_NOT_IN_REGISTER, watch.itemId());
    }

    @ParameterizedTest
    // "edit" is a disposition kind and no proposal kind; the others are no kind at all
    @ValueSource(strings = {"edit", "KEEP", "", "move-to-watches"})
    @DisplayName("a kind that is no proposal kind refuses the submit by name")
    void kindThatIsNoProposalKindRefusesTheSubmit(String kind) {
        var item = openFinding();

        var result = proposals().submit(Register.FINDINGS, List.of(proposal(item, kind)));

        assertRefused(result, ReviewProposals.INVALID_KIND, item.itemId());
    }

    @ParameterizedTest
    // the bounds of a rationale are the schema's: 1 to 2000 characters
    @ValueSource(ints = {0, 2001})
    @DisplayName("a rationale outside its bound refuses the submit by name")
    void rationaleOutsideItsBoundRefusesTheSubmit(int length) {
        var item = openFinding();

        var result = proposals().submit(Register.FINDINGS,
                List.of(new Submitted(item.itemId(), KEEP, "r".repeat(length))));

        assertRefused(result, ReviewProposals.INVALID_RATIONALE, item.itemId());
    }

    @Test
    @DisplayName("a rationale with a hidden character refuses the submit by name")
    void rationaleWithAHiddenCharacterRefusesTheSubmit() {
        var item = openFinding();
        // U+200B, a zero-width space of the hidden-character table
        var rationale = text(5, 20) + "\u200B" + text(5, 20);

        var result = proposals().submit(Register.FINDINGS, List.of(new Submitted(item.itemId(), DROP, rationale)));

        var refused = assertInstanceOf(Refused.class, result, "the hidden character is refused");
        assertAll("the hidden-character refusal",
                // the code and the detail code of the ledger text check are the contract the role reads
                () -> assertEquals("invalid_link_args", refused.code(), "the refusal has the code of the check"),
                () -> assertEquals("hidden_characters", refused.reason(), "the refusal names the hidden character"),
                () -> assertEquals(item.itemId(), refused.itemId(), "the refusal names its item"),
                () -> assertEquals(Optional.empty(), drafts.read(), "a refused submit writes no draft"));
    }

    @Test
    @DisplayName("a submit against a draft of the other register is refused and leaves that draft")
    void submitAgainstADraftOfTheOtherRegisterIsRefused() {
        var watch = openWatch();
        var finding = openFinding();
        var watches = assertInstanceOf(Accepted.class,
                proposals().submit(Register.WATCHES, List.of(proposal(watch, KEEP))),
                "the watches proposal is accepted").draft();

        var result = proposals().submit(Register.FINDINGS, List.of(proposal(finding, KEEP)));

        var refused = assertInstanceOf(Refused.class, result, "the other register's submit is refused");
        assertAll("the kept draft",
                () -> assertEquals(ReviewProposals.OTHER_REGISTER_UNDER_REVIEW, refused.code(),
                        "the code names the other review"),
                () -> assertEquals(Optional.of(watches), drafts.read(), "the watches draft is unchanged"));
    }

    @Test
    @DisplayName("a submit on an ended epic is refused epic_ended")
    void submitOnAnEndedEpicIsRefused() throws Exception {
        var item = openFinding();
        Files.delete(headers.store());
        headers.create(header(Lifecycle.TERMINAL));

        var result = proposals().submit(Register.FINDINGS, List.of(proposal(item, KEEP)));

        var refused = assertInstanceOf(Refused.class, result, "the ended epic refuses the submit");
        assertAll("the ended epic",
                () -> assertEquals(PlanActRefusal.EPIC_ENDED.wireName(), refused.code(),
                        "the refusal is epic_ended"),
                () -> assertEquals(Optional.empty(), drafts.read(), "a refused submit writes no draft"));
    }

    @Test
    @DisplayName("a submit in a released project is refused project_released")
    void submitInAReleasedProjectIsRefused() {
        var item = openFinding();

        var result = proposals(true).submit(Register.FINDINGS, List.of(proposal(item, KEEP)));

        var refused = assertInstanceOf(Refused.class, result, "the released project refuses the submit");
        assertAll("the released project",
                () -> assertEquals(PlanActRefusal.PROJECT_RELEASED.wireName(), refused.code(),
                        "the refusal is project_released"),
                () -> assertEquals("the project is released", refused.reason(),
                        "the detail names the released project"),
                () -> assertEquals(Optional.empty(), drafts.read(), "a refused submit writes no draft"));
    }

    @Test
    @DisplayName("an empty submit, as after infeasible or lost, leaves every item without a proposal")
    void emptySubmitLeavesEveryItemWithoutAProposal() {
        var item = openFinding();

        var result = proposals().submit(Register.FINDINGS, List.of());

        var accepted = assertInstanceOf(Accepted.class, result, "an empty submit is accepted");
        assertAll("nothing proposed",
                () -> assertNull(accepted.draft(), "no draft is created for nothing"),
                () -> assertEquals(Optional.empty(), drafts.read(), "no draft is written to the store"),
                () -> assertEquals(List.of(item.itemId()),
                        ReviewProposals.withoutProposal(items(), Register.FINDINGS, null),
                        "the item is still named as without one"));
    }

    @Test
    @DisplayName("control: a review without proposals can still be finished by the operator")
    void reviewWithoutProposalsCanStillBeFinishedByTheOperator() {
        var keep = openFinding();
        var drop = openFinding();
        var reason = text(10, 60);
        var draft = new ReviewDraft(ReviewDraft.FORMAT_VERSION, 0L, Register.FINDINGS, List.of(
                        new Item(keep.itemId(), null, Disposition.keep(), EpicRegisterItemCodec.version(keep), null),
                        new Item(drop.itemId(), null, Disposition.drop(reason), EpicRegisterItemCodec.version(drop), null)),
                at);
        var written = drafts.write(draft, 0L);
        var view = new WorkspaceView(Set.of(), Map.of(), Set.of());

        new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view);

        assertAll("the finished review",
                () -> assertEquals(State.KEPT, registerStore.item(keep.itemId()).orElseThrow().state(),
                        "the kept item is kept without a proposal"),
                () -> assertEquals(reason, registerStore.item(drop.itemId()).orElseThrow().dropReason(),
                        "the dropped item carries the operator's reason"),
                () -> assertEquals(Optional.empty(), drafts.read(), "the draft is cleared by the commit"));
    }

    private void assertRefused(ReviewProposals.Result result, String code, String itemId) {
        var refused = assertInstanceOf(Refused.class, result, "the submit is refused");
        assertAll("the refusal",
                () -> assertEquals(code, refused.code(), "the code names the cause"),
                () -> assertEquals(itemId, refused.itemId(), "the refusal names its item"),
                () -> assertEquals(Optional.empty(), drafts.read(), "a refused submit writes no draft"));
    }
}
