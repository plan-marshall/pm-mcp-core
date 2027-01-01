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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.OriginKind;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;
import de.planmarshall.core.store.EpicRegisterItemCodec;
import de.planmarshall.core.store.EpicRegisterStore;
import de.planmarshall.core.store.EpicSpec;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ReviewDraft;
import de.planmarshall.core.store.ReviewDraft.Disposition;
import de.planmarshall.core.store.ReviewDraft.DraftedRow;
import de.planmarshall.core.store.ReviewDraft.Item;
import de.planmarshall.core.store.ReviewDraft.Proposal;
import de.planmarshall.core.store.ReviewDraftStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.epic.ReviewCommit.CommitCrash;
import de.planmarshall.workflow.epic.ReviewCommit.Step;
import de.planmarshall.workflow.task.PlanActRefusal;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link ReviewCommit} writes every disposition of a review draft to the ledger in one commit under the epic lock, in
 * a crash-resumable order: a promoted item's queue row and section before its register record, and the draft deleted
 * last; a promotion that fails the decomposition checks stays a disposition and {@code done} is not offered; the review
 * is refused on an ended epic through {@link EpicActGuard}; and a model proposal without a disposition writes nothing.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Review commit")
class ReviewCommitTest {

    // The fixture paths name files of the workspace view; the rule id is the specification's.
    private static final String FILE_A = "pm-core/src/main/java/de/planmarshall/core/store/ReviewDraft.java";
    private static final String FILE_B = "pm-workflow/src/main/java/de/planmarshall/workflow/epic/ReviewCommit.java";
    private static final List<String> RULES = List.of("PM-WF-15");
    // The Claim Labels heading and bullet syntax is contract data.
    private static final String PARSED = "### Claim Labels\n\n- OBSERVED: the item is stated";

    @TempDir
    Path base;

    private String suffix;
    private String projectId;
    private String epicId;
    private String workstreamTitle;
    private Instant at;
    private Clock clock;
    private Path ledgerDirectory;
    private JournalScope scope;
    private LockKey epicLock;
    private LockManager locks;
    private AuditSink auditSink;
    private EpicHeaderStore headers;
    private EpicQueueStore queue;
    private EpicRegisterStore registerStore;
    private EpicRegisters registers;
    private ReviewDraftStore drafts;
    private WorkspaceView view;

    @BeforeEach
    void setUp() throws Exception {
        suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        projectId = "project-" + suffix;
        epicId = "epic-" + suffix;
        at = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
        workstreamTitle = text(5, 30);
        clock = Clock.fixed(at, ZoneOffset.UTC);
        ledgerDirectory = base.resolve("ledger").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        epicLock = LockKey.epic(base, projectId, epicId);
        scope = JournalScope.epic(base, projectId, epicId);
        Files.createDirectories(scope.pathBase());
        locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        headers = new EpicHeaderStore(ledgerDirectory, epicLock, locks);
        queue = new EpicQueueStore(ledgerDirectory, epicLock, locks);
        registerStore = new EpicRegisterStore(ledgerDirectory, epicLock, locks);
        registers = new EpicRegisters(registerStore, epicId, locks, epicLock);
        drafts = new ReviewDraftStore(scope, locks, auditSink, clock);
        view = new WorkspaceView(Set.of(FILE_A, FILE_B), Map.of("pm-core", "pm-core", "pm-workflow", "pm-workflow"),
                Set.of(".marshall/local"));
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
                .workstreams(List.of(new Workstream("ws-one", workstreamTitle, 1)))
                .parallelizationScope(4)
                .autoStart(true)
                .overlapMaxFiles(0)
                .lifecycle(lifecycle)
                .terminalReason(lifecycle == Lifecycle.TERMINAL ? TerminalReason.COMPLETED : null)
                .archivedAt(null)
                .completionReview(null)
                .build();
    }

    private String planId(String marker) {
        return marker + "-" + suffix;
    }

    private EpicRegisterItem openFinding(String statement) {
        return accepted(registers.submit(new EpicRegisters.Submit(Register.FINDINGS, statement,
                RULES, new Origin(OriginKind.OBSERVATION, null), null), at, auditSink));
    }

    private EpicRegisterItem openWatch(String planId) {
        return accepted(registers.submit(new EpicRegisters.Submit(Register.WATCHES, text(10, 60),
                RULES, new Origin(OriginKind.LANDING, planId),
                new Trigger(TriggerKind.LANDING, planId, List.of())), at, auditSink));
    }

    private static EpicRegisterItem accepted(EpicRegisters.Result result) {
        return assertInstanceOf(EpicRegisters.Accepted.class, result,
                "the register result is accepted").item();
    }

    private DraftedRow draftedRow(String planId, String path) {
        return DraftedRow.builder()
                .planId(planId)
                .workstreamId("ws-one")
                .prerequisites(List.of())
                .declaredSurface(new DeclaredSurface(List.of(path), List.of()))
                .specSection(planId)
                .doneWhen(text(10, 60))
                .sectionText(PARSED)
                .build();
    }

    private ReviewDraft draft(Item... items) {
        return draft(Register.FINDINGS, items);
    }

    private ReviewDraft draft(Register register, Item... items) {
        return ReviewDraft.builder().formatVersion(ReviewDraft.FORMAT_VERSION).register(register)
                .items(List.of(items)).updatedAt(at).build();
    }

    private Item decided(String itemId, Disposition disposition) {
        var reviewed = registerStore.item(itemId).orElseGet(() -> CoreGenerators.epicRegisterItems().next());
        return decided(itemId, reviewed, disposition);
    }

    private Item decided(String itemId, EpicRegisterItem reviewed, Disposition disposition) {
        return new Item(itemId, new Proposal(ReviewDraft.Proposal.Kind.KEEP, text(5, 50)), disposition,
                EpicRegisterItemCodec.version(reviewed), null);
    }

    @Test
    @DisplayName("every disposition lands in one ledger commit")
    void everyDispositionLandsInOneLedgerCommit() {
        var keep = openFinding(text(10, 60));
        var drop = openFinding(text(10, 60));
        var edit = openFinding(text(10, 60));
        var promote = openFinding(text(10, 60));
        var move = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var reason = text(10, 60);
        var rewritten = text(10, 60);
        var rule = text(1, 100);
        var trigger = new Trigger(TriggerKind.LANDING, planId("plan-other"), List.of());
        var draft = draft(
                decided(keep.itemId(), Disposition.keep()),
                decided(drop.itemId(), Disposition.drop(reason)),
                decided(edit.itemId(), Disposition.edit(rewritten, List.of(rule))),
                decided(promote.itemId(), Disposition.promote(draftedRow(promotedPlan, FILE_A))),
                decided(move.itemId(), Disposition.moveToWatches(trigger)));
        var written = drafts.write(draft, 0L);

        new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view);

        var items = new LinkedHashMap<String, EpicRegisterItem>();
        registerStore.current().items().forEach(item -> items.put(item.itemId(), item));
        var promotedRow = queue.read(promotedPlan).orElseThrow();
        var section = EpicSpec.read(ledgerDirectory.resolve("spec.md")).get(promotedPlan);
        assertAll("the committed dispositions",
                () -> assertEquals(State.KEPT, items.get(keep.itemId()).state(), "the kept item is kept"),
                () -> assertEquals(State.DROPPED, items.get(drop.itemId()).state(), "the dropped item is dropped"),
                () -> assertEquals(reason, items.get(drop.itemId()).dropReason(), "the drop carries the reason"),
                () -> assertEquals(State.KEPT, items.get(edit.itemId()).state(), "the edited item is kept"),
                () -> assertEquals(rewritten, items.get(edit.itemId()).statement(), "the statement is rewritten"),
                () -> assertEquals(List.of(rule), items.get(edit.itemId()).rules(), "the rules are rewritten"),
                () -> assertEquals(State.PROMOTED, items.get(promote.itemId()).state(), "the promoted item is promoted"),
                () -> assertEquals(promotedPlan, items.get(promote.itemId()).promotedTo(),
                        "the promoted item names its row"),
                () -> assertEquals(Register.WATCHES, items.get(move.itemId()).register(), "the moved item is a watch"),
                () -> assertEquals(State.KEPT, items.get(move.itemId()).state(), "the moved watch is kept"),
                () -> assertEquals(trigger, items.get(move.itemId()).trigger(), "the watch carries its trigger"),
                () -> assertNotNull(promotedRow, "the promoted row is staged"),
                () -> assertEquals(Status.STAGED, promotedRow.status(), "the promoted row is staged"),
                () -> assertEquals(draftedRow(promotedPlan, FILE_A).declaredSurface(), promotedRow.declaredSurface(),
                        "the promoted row carries the drafted surface"),
                () -> assertEquals(PARSED, section, "the promoted section is written"),
                () -> assertTrue(drafts.read().isEmpty(), "the draft is deleted last"));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    @DisplayName("a crash between the writes resumes to the same ledger")
    void crashBetweenWritesResumesToSameLedger(int crashAt) throws Exception {
        var keepText = text(10, 60);
        var promoteText = text(10, 60);
        var promotedPlan = planId("plan-promote");
        var caseBase = base.resolve("case-" + crashAt);
        var cleanLedger = caseBase.resolve("clean-ledger");
        var crashLedger = caseBase.resolve("crash-ledger");
        var cleanScope = JournalScope.epic(caseBase.resolve("clean-store"), projectId, epicId);
        var crashScope = JournalScope.epic(caseBase.resolve("crash-store"), projectId, epicId);
        for (var directory : List.of(cleanLedger, crashLedger, cleanScope.pathBase(), crashScope.pathBase())) {
            Files.createDirectories(directory);
        }
        var clean = stores(cleanLedger, cleanScope);
        var crashed = stores(crashLedger, crashScope);
        clean.headers().create(header(Lifecycle.ACTIVE));
        crashed.headers().create(header(Lifecycle.ACTIVE));
        var cleanKeep = clean.openFinding(keepText);
        var cleanPromote = clean.openFinding(promoteText);
        var crashKeep = crashed.openFinding(keepText);
        var crashPromote = crashed.openFinding(promoteText);
        var draft = draft(
                decided(cleanKeep.itemId(), cleanKeep, Disposition.keep()),
                decided(cleanPromote.itemId(), cleanPromote,
                        Disposition.promote(draftedRow(promotedPlan, FILE_A))));
        var cleanWritten = clean.drafts().write(draft, 0L);
        var crashWritten = crashed.drafts().write(draft, 0L);
        new ReviewCommit(cleanLedger, cleanScope, clean.locks(), clean.audit(), clock, null, false)
                .commit(cleanWritten, view);
        var writes = new int[]{0};
        var crashing = new ReviewCommit(crashLedger, crashScope, crashed.locks(), crashed.audit(), clock, null,
                false, step -> {
                    writes[0]++;
                    if (writes[0] == crashAt) {
                        throw new CommitCrash(step);
                    }
                });
        assertThrows(CommitCrash.class, () -> crashing.commit(crashWritten, view), "the crash stops the commit");
        new ReviewCommit(crashLedger, crashScope, crashed.locks(), crashed.audit(), clock, null, false)
                .commit(crashWritten, view);

        assertAll("the resumed ledger at write " + crashAt,
                () -> assertSameLedger(cleanLedger, crashLedger),
                () -> assertTrue(new ReviewDraftStore(crashScope, crashed.locks(), crashed.audit(), clock).read()
                        .isEmpty(), "the draft is gone after the resume"),
                () -> assertEquals(crashKeep.itemId(), cleanKeep.itemId(), "the crash ledger has the same ids"),
                () -> assertEquals(crashPromote.itemId(), cleanPromote.itemId(), "the crash ledger has the same ids"));
    }

    private Stores stores(Path ledger, JournalScope targetScope) {
        LockManager storeLocks = createMock(LockManager.class);
        expect(storeLocks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(storeLocks);
        AuditSink sink = createNiceMock(AuditSink.class);
        replay(sink);
        var headerStore = new EpicHeaderStore(ledger, targetScope.lockKey(), storeLocks);
        var queueStore = new EpicQueueStore(ledger, targetScope.lockKey(), storeLocks);
        var registersStore = new EpicRegisterStore(ledger, targetScope.lockKey(), storeLocks);
        var epicRegisters = new EpicRegisters(registersStore, epicId, storeLocks, targetScope.lockKey());
        var draftStore = new ReviewDraftStore(targetScope, storeLocks, sink, clock);
        return Stores.builder().at(at).locks(storeLocks).audit(sink).headers(headerStore).queue(queueStore)
                .registers(registersStore).epicRegisters(epicRegisters).drafts(draftStore).build();
    }

    @Builder
    private record Stores(Instant at, LockManager locks, AuditSink audit, EpicHeaderStore headers,
    EpicQueueStore queue, EpicRegisterStore registers, EpicRegisters epicRegisters, ReviewDraftStore drafts) {

        EpicRegisterItem openFinding(String statement) {
            return accepted(epicRegisters.submit(new EpicRegisters.Submit(Register.FINDINGS, statement,
                    RULES, new Origin(OriginKind.OBSERVATION, null), null), at(), audit()));
        }
    }

    private void assertSameLedger(Path clean, Path crashed) throws Exception {
        var cleanFiles = ledgerFiles(clean);
        var crashedFiles = ledgerFiles(crashed);
        assertEquals(cleanFiles, crashedFiles, "the same ledger files exist");
        for (var relative : cleanFiles) {
            assertArrayEquals(Files.readAllBytes(clean.resolve(relative)),
                    Files.readAllBytes(crashed.resolve(relative)), "the ledgers hold the same bytes");
        }
    }

    private static List<String> ledgerFiles(Path ledger) throws Exception {
        var files = new ArrayList<String>();
        try (var stream = Files.walk(ledger)) {
            stream.filter(Files::isRegularFile).map(path -> ledger.relativize(path).toString())
                    .filter(name -> !name.startsWith("spec.md.")).sorted().forEach(files::add);
        }
        return files;
    }

    @Test
    @DisplayName("a promotion whose row fails stays a disposition and done is not offered")
    void failedPromotionStaysADispositionAndDoneIsNotOffered() throws Exception {
        var existingSpec = "plan-existing-" + suffix;
        queue.create(position -> row(existingSpec, FILE_A));
        var promote = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var draft = draft(decided(promote.itemId(),
                Disposition.promote(draftedRow(promotedPlan, FILE_A))));
        var written = drafts.write(draft, 0L);
        var before = Files.exists(registerStore.store()) ? Files.readAllBytes(registerStore.store()) : null;

        var findings = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false)
                .promotionFindings(written, view);
        var doneOffered = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).doneOffered(written, view);

        assertAll("the failed promotion",
                () -> assertFalse(doneOffered, "done is not offered while the row fails"),
                () -> assertTrue(findings.stream().anyMatch(finding ->
                                EpicStagingCheck.SURFACE_OVERLAP.equals(finding.cause())),
                        "the finding names the surface overlap"));
        var refusal = assertThrows(IllegalStateException.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view),
                "the commit is refused while the promotion fails");
        assertAll("the refused commit",
                () -> assertTrue(refusal.getMessage().contains(EpicStagingCheck.SURFACE_OVERLAP),
                        "the refusal names the failing check"),
                () -> assertEquals(State.OPEN, registerStore.item(promote.itemId()).orElseThrow().state(),
                        "the item stays open in the register"),
                () -> assertTrue(queue.read(promotedPlan).isEmpty(), "no promoted row is staged"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the disposition stays in the draft"),
                () -> assertArrayEquals(before,
                        Files.exists(registerStore.store()) ? Files.readAllBytes(registerStore.store()) : null,
                        "the register is unchanged"));
    }

    @Test
    @DisplayName("a promotion with an unparsable section fails the section parse")
    void promotionWithUnparsableSectionFailsTheSectionParse() {
        var promote = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var row = DraftedRow.builder().planId(promotedPlan).workstreamId("ws-one").prerequisites(List.of())
                .declaredSurface(new DeclaredSurface(List.of(FILE_B), List.of())).specSection(promotedPlan)
                .doneWhen(text(10, 60)).sectionText(text(20, 60)).build();
        var draft = draft(decided(promote.itemId(), Disposition.promote(row)));
        var written = drafts.write(draft, 0L);

        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        assertAll("the section parse",
                () -> assertFalse(commit.doneOffered(written, view), "done is not offered for an absent claim section"),
                () -> assertTrue(commit.promotionFindings(written, view).stream().anyMatch(finding ->
                                DecompositionChecks.SECTION_ABSENT.equals(finding.cause())),
                        "the finding names the absent claim section"),
                () -> assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                        "the commit is refused for the section"),
                () -> assertEquals(State.OPEN, registerStore.item(promote.itemId()).orElseThrow().state(),
                        "the item stays open after the refusal"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the disposition stays in the draft"));
    }

    @Test
    @DisplayName("a terminal or released epic refuses the review with epic_ended and an active one offers it")
    void reviewGuardAnswersOverAnEndedEpic() {
        var active = header(Lifecycle.ACTIVE);
        var terminal = active.terminated(TerminalReason.COMPLETED, at);

        assertAll("the review guard",
                () -> assertEquals(Optional.of(PlanActRefusal.EPIC_ENDED.wireName()),
                        ReviewCommit.reviewRefusal(terminal, null, false),
                        "a terminal epic refuses the review with epic_ended"),
                () -> assertEquals(Optional.of(PlanActRefusal.EPIC_ENDED.wireName()),
                        ReviewCommit.reviewRefusal(active, "released", false),
                        "a released epic refuses the review with epic_ended"),
                () -> assertEquals(Optional.of(PlanActRefusal.PROJECT_RELEASED.wireName()),
                        ReviewCommit.reviewRefusal(terminal, null, true),
                        "a released project refuses the review with project_released"),
                () -> assertTrue(ReviewCommit.reviewRefusal(active, null, false).isEmpty(),
                        "an active epic offers the review"));
    }

    @Test
    @DisplayName("a proposal without a disposition writes no register record")
    void proposalWithoutDispositionWritesNoRegisterRecord() throws Exception {
        var finding = openFinding(text(10, 60));
        var before = Files.readAllBytes(registerStore.store());
        var draft = draft(Item.undecided(finding.itemId(), new Proposal(ReviewDraft.Proposal.Kind.KEEP,
                text(5, 50))));
        var written = drafts.write(draft, 0L);

        new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view);

        assertAll("the proposal without a disposition",
                () -> assertArrayEquals(before, Files.readAllBytes(registerStore.store()),
                        "the register holds no new record"),
                () -> assertEquals(State.OPEN, registerStore.item(finding.itemId()).orElseThrow().state(),
                        "the item stays open in the register"),
                () -> assertTrue(drafts.read().isEmpty(), "the draft is cleared after the commit"));
    }

    @Test
    @DisplayName("a watch kept in the review stays a watch")
    void keepsAWatchThroughTheCommit() {
        var watch = openWatch(planId("plan-landing"));
        var draft = draft(Register.WATCHES, decided(watch.itemId(), Disposition.keep()));
        var written = drafts.write(draft, 0L);

        new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view);

        var kept = registerStore.item(watch.itemId()).orElseThrow();
        assertAll("the kept watch",
                () -> assertEquals(Register.WATCHES, kept.register(), "the kept watch stays a watch"),
                () -> assertEquals(State.KEPT, kept.state(), "the kept watch is kept"),
                () -> assertEquals(watch.trigger(), kept.trigger(), "the kept watch keeps its trigger"),
                () -> assertTrue(drafts.read().isEmpty(), "the draft is cleared after the commit"));
    }

    @Test
    @DisplayName("an unknown item refuses the commit before any write, promotions included")
    void unknownItemRefusesBeforeAnyWrite() throws Exception {
        var valid = openFinding(text(10, 60));
        var unknownId = "EI-" + Generators.integers(100_000, 999_999).next();
        var promotedPlan = planId("plan-promote");
        var draft = draft(decided(valid.itemId(), Disposition.keep()),
                decided(unknownId, Disposition.promote(draftedRow(promotedPlan, FILE_A))));
        var written = drafts.write(draft, 0L);
        var before = Files.readAllBytes(registerStore.store());

        var refusal = assertThrows(IllegalStateException.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view),
                "the unknown item refuses the commit");

        assertAll("the pre-validation",
                () -> assertTrue(refusal.getMessage().contains("unknown"), "the refusal names the unknown item"),
                () -> assertArrayEquals(before, Files.readAllBytes(registerStore.store()),
                        "the register is unchanged"),
                () -> assertTrue(queue.read(promotedPlan).isEmpty(), "no promoted row was staged"),
                () -> assertFalse(Files.exists(ledgerDirectory.resolve("spec.md")), "no section was written"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the draft stays after the refusal"));
    }

    @Test
    @DisplayName("a terminal epic refuses the commit")
    void terminalEpicRefusesTheCommit() {
        var finding = openFinding(text(10, 60));
        headers.update(current -> current.terminated(TerminalReason.COMPLETED, at));
        var draft = draft(decided(finding.itemId(), Disposition.keep()));
        var written = drafts.write(draft, 0L);

        var refusal = assertThrows(IllegalStateException.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view),
                "a terminal epic refuses the commit");

        assertAll("the terminal refusal",
                () -> assertTrue(refusal.getMessage().contains(PlanActRefusal.EPIC_ENDED.wireName()),
                        "the refusal is epic_ended"),
                () -> assertEquals(State.OPEN, registerStore.item(finding.itemId()).orElseThrow().state(),
                        "the item stays open in the register"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the draft stays after the refusal"));
    }

    @Test
    @DisplayName("a released epic refuses the commit")
    void releasedEpicRefusesTheCommit() {
        var finding = openFinding(text(10, 60));
        var draft = draft(decided(finding.itemId(), Disposition.keep()));
        var written = drafts.write(draft, 0L);
        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, "released", false);

        var refusal = assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                "a released epic refuses the commit");

        assertAll("the released refusal",
                () -> assertTrue(refusal.getMessage().contains(PlanActRefusal.EPIC_ENDED.wireName()),
                        "the refusal is epic_ended"),
                () -> assertEquals(State.OPEN, registerStore.item(finding.itemId()).orElseThrow().state(),
                        "the item stays open in the register"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the draft stays after the refusal"));
    }

    @Test
    @DisplayName("with the released project handed in the commit is refused project_released first")
    void releasedProjectRefusesTheCommit() {
        var finding = openFinding(text(10, 60));
        headers.update(current -> current.terminated(TerminalReason.COMPLETED, at));
        var draft = draft(decided(finding.itemId(), Disposition.keep()));
        var written = drafts.write(draft, 0L);
        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, true);

        var refusal = assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                "a released project refuses the commit");

        assertAll("the released project refusal",
                () -> assertTrue(refusal.getMessage().contains(PlanActRefusal.PROJECT_RELEASED.wireName()),
                        "the refusal is project_released"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the draft stays after the refusal"));
    }

    @Test
    @DisplayName("an existing conflicting queue row fails the promotion")
    void existingQueueRowConflictFailsPromotion() {
        var promotedPlan = planId("plan-promote");
        queue.create(position -> row(promotedPlan, FILE_B));
        var promote = openFinding(text(10, 60));
        var draft = draft(decided(promote.itemId(),
                Disposition.promote(draftedRow(promotedPlan, FILE_A))));
        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        // The refusal reason codes are contract data.
        assertAll("the queue row conflict",
                () -> assertFalse(commit.doneOffered(draft, view), "done is not offered on a row conflict"),
                () -> assertTrue(commit.promotionFindings(draft, view).stream()
                                .anyMatch(finding -> "duplicate_plan_id".equals(finding.cause())),
                        "the finding names the duplicate plan id"));
    }

    @Test
    @DisplayName("an existing conflicting section fails the promotion")
    void existingSectionConflictFailsPromotion() {
        var promotedPlan = planId("plan-promote");
        // The Claim Labels heading and bullet syntax is contract data.
        EpicSpec.write(ledgerDirectory.resolve("spec.md"), Map.of(promotedPlan,
                "### Claim Labels\n\n- OBSERVED: another text"));
        var promote = openFinding(text(10, 60));
        var draft = draft(decided(promote.itemId(),
                Disposition.promote(draftedRow(promotedPlan, FILE_A))));
        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        // The refusal reason codes are contract data.
        assertAll("the section conflict",
                () -> assertFalse(commit.doneOffered(draft, view), "done is not offered on a section conflict"),
                () -> assertTrue(commit.promotionFindings(draft, view).stream()
                                .anyMatch(finding -> "spec_section_in_use".equals(finding.cause())),
                        "the finding names the section in use"));
    }

    @Test
    @DisplayName("a hidden character in a disposition refuses the commit before any write")
    void hiddenCharacterInDispositionRefusesBeforeAnyWrite() throws Exception {
        var valid = openFinding(text(10, 60));
        var draft = draft(decided(valid.itemId(), Disposition.drop(text(5, 20) + "\u200B")));
        var before = Files.readAllBytes(registerStore.store());

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(draft, view),
                "the hidden character refuses the commit");

        assertAll("the hidden-character refusal",
                () -> assertTrue(refusal.getMessage().contains("hidden"), "the refusal names hidden characters"),
                () -> assertArrayEquals(before, Files.readAllBytes(registerStore.store()),
                        "the register is unchanged"),
                () -> assertEquals(State.OPEN, registerStore.item(valid.itemId()).orElseThrow().state(),
                        "the item stays open in the register"));
    }

    @Test
    @DisplayName("a promotion with a trailing newline resumes after the section write")
    void promotionWithTrailingNewlineResumesAfterCrash() {
        var promote = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var row = DraftedRow.builder().planId(promotedPlan).workstreamId("ws-one").prerequisites(List.of())
                .declaredSurface(new DeclaredSurface(List.of(FILE_A), List.of())).specSection(promotedPlan)
                .doneWhen(text(10, 60)).sectionText(PARSED + "\n").build();
        var draft = draft(decided(promote.itemId(), Disposition.promote(row)));
        var written = drafts.write(draft, 0L);
        var crashing = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false, step -> {
            throw new CommitCrash(step);
        });

        var refusal = assertThrows(CommitCrash.class, () -> crashing.commit(written, view),
                "the first write crashes");
        new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view);

        assertAll("the trailing newline resume",
                () -> assertEquals(Step.SPEC_SECTION, refusal.step(), "the crash follows the section write"),
                () -> assertTrue(queue.read(promotedPlan).isPresent(), "the promoted row is staged"),
                () -> assertEquals(PARSED, EpicSpec.read(ledgerDirectory.resolve("spec.md")).get(promotedPlan),
                        "the canonical section is stored"),
                () -> assertEquals(State.PROMOTED, registerStore.item(promote.itemId()).orElseThrow().state(),
                        "the item is promoted after the resume"),
                () -> assertTrue(drafts.read().isEmpty(), "the draft is cleared after the resume"));
    }

    @Test
    @DisplayName("a commit refuses a draft that differs from the saved draft")
    void commitRefusesADifferentSavedDraft() throws Exception {
        var finding = openFinding(text(10, 60));
        var first = draft(decided(finding.itemId(), Disposition.keep()));
        var second = draft(decided(finding.itemId(), Disposition.drop(text(10, 60))));
        var written = drafts.write(second, 0L);
        var before = Files.readAllBytes(registerStore.store());

        var refusal = assertThrows(SettingsConflict.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(first, view),
                "a draft of another revision refuses the commit");

        assertAll("the stale draft refusal",
                () -> assertEquals(first.revision(), refusal.expectedRevision(),
                        "the refusal names the committed revision"),
                () -> assertEquals(written.revision(), refusal.currentRevision(),
                        "the refusal names the stored revision"),
                () -> assertEquals(written, refusal.currentValue().orElseThrow(), "the refusal carries the stored draft"),
                () -> assertArrayEquals(before, Files.readAllBytes(registerStore.store()),
                        "the register is unchanged"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the saved draft stays available"));
    }

    @Test
    @DisplayName("a review draft of the same revision and another content is refused as conflict")
    void sameRevisionAnotherContentIsRefusedAsConflict() {
        var finding = openFinding(text(10, 60));
        var stored = drafts.write(draft(decided(finding.itemId(), Disposition.keep())), 0L);
        var otherContent = stored.toBuilder().items(List.of(decided(finding.itemId(),
                Disposition.drop(text(10, 60))))).build();

        var refusal = assertThrows(SettingsConflict.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false)
                        .commit(otherContent, view),
                "another content at the same revision is refused conflict");

        assertAll("the same-revision conflict",
                () -> assertEquals(otherContent.revision(), refusal.expectedRevision(),
                        "the conflict names the draft's revision"),
                () -> assertEquals(stored.revision(), refusal.currentRevision(),
                        "the conflict names the stored revision"),
                () -> assertEquals(stored, refusal.currentValue().orElseThrow(),
                        "the conflict carries the stored draft"));
    }

    @Test
    @DisplayName("a never-saved revision-zero draft is refused as conflict")
    void unsavedRevisionZeroDraftIsRefused() {
        var finding = openFinding(text(10, 60));
        var draft = draft(Item.undecided(finding.itemId(), new Proposal(ReviewDraft.Proposal.Kind.KEEP,
                text(5, 50))));

        var refusal = assertThrows(SettingsConflict.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(draft, view),
                "a never-saved revision-zero draft is refused conflict");

        assertAll("the unsaved draft conflict",
                () -> assertEquals(0L, refusal.expectedRevision(), "the conflict names the unsaved revision"),
                () -> assertEquals(drafts.lastIssuedRevision(), refusal.currentRevision(),
                        "the conflict names the last revision"),
                () -> assertTrue(refusal.currentValue().isEmpty(), "the conflict carries no draft"));
    }

    @Test
    @DisplayName("a stale draft whose saved draft was deleted is refused as conflict")
    void staleDraftAfterSavedDeletionIsRefusedAsConflict() {
        var finding = openFinding(text(10, 60));
        var first = draft(decided(finding.itemId(), Disposition.keep()));
        var written = drafts.write(first, 0L);
        var later = drafts.write(draft(decided(finding.itemId(), Disposition.keep())), written.revision());
        assertTrue(drafts.delete(), "the later draft is deleted");

        var refusal = assertThrows(SettingsConflict.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view),
                "a stale deleted-draft commit is refused conflict");

        assertAll("the stale deleted draft refusal",
                () -> assertEquals(written.revision(), refusal.expectedRevision(),
                        "the refusal names the stale revision"),
                () -> assertEquals(later.revision(), refusal.currentRevision(),
                        "the refusal names the durable revision"),
                () -> assertTrue(refusal.currentValue().isEmpty(), "the conflict carries no current draft"),
                () -> assertTrue(drafts.read().isEmpty(), "no review draft is stored"));
    }

    @Test
    @DisplayName("a stale all-undecided draft whose saved draft was deleted is refused as conflict")
    void staleUndecidedDraftAfterSavedDeletionIsRefusedAsConflict() {
        var finding = openFinding(text(10, 60));
        var undecided = draft(Item.undecided(finding.itemId(), null));
        var written = drafts.write(undecided, 0L);
        var later = drafts.write(draft(Item.undecided(finding.itemId(), null)), written.revision());
        assertTrue(drafts.delete(), "the later all-undecided draft is deleted");

        var refusal = assertThrows(SettingsConflict.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false)
                        .commit(written, view),
                "a stale all-undecided deleted-draft commit is refused conflict");

        assertAll("the stale all-undecided deleted draft refusal",
                () -> assertEquals(written.revision(), refusal.expectedRevision(),
                        "the refusal names the stale revision"),
                () -> assertEquals(later.revision(), refusal.currentRevision(),
                        "the refusal names the durable revision"),
                () -> assertTrue(refusal.currentValue().isEmpty(), "the conflict carries no current draft"),
                () -> assertTrue(drafts.read().isEmpty(), "no review draft is stored"));
    }

    @Test
    @DisplayName("a move_to_watches of an item already in the watches is refused")
    void movingAnItemAlreadyInWatchesIsRefused() {
        var watch = openWatch(planId("plan-landing"));
        var draft = draft(decided(watch.itemId(), Disposition.moveToWatches(
                new Trigger(TriggerKind.LANDING, null, List.of()))));
        var written = drafts.write(draft, 0L);

        var refusal = assertThrows(IllegalStateException.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view),
                "a move of an item already a watch is refused");

        assertAll("the watches move refusal",
                () -> assertTrue(refusal.getMessage().contains("already a watch"),
                        "the refusal names the existing watch"),
                () -> assertEquals(watch, registerStore.item(watch.itemId()).orElseThrow(),
                        "the watch is unchanged"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the draft stays after the refusal"));
    }

    @Test
    @DisplayName("a register change after the draft is saved refuses the stale draft")
    void staleRegisterChangeAfterDraftIsRefused() {
        var watch = openWatch(planId("plan-landing"));
        var draft = draft(Register.WATCHES, decided(watch.itemId(), Disposition.drop(text(5, 50))));
        var written = drafts.write(draft, 0L);
        registers.recheckToFinding(watch.itemId(), at.plusSeconds(1), auditSink);

        var refusal = assertThrows(IllegalStateException.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view),
                "a register change after the draft is refused");

        var current = registerStore.item(watch.itemId()).orElseThrow();
        assertAll("the stale draft refusal",
                () -> assertTrue(refusal.getMessage().contains("changed since"),
                        "the refusal names the changed register item"),
                () -> assertEquals(State.OPEN, current.state(), "the rechecked finding stays open"),
                () -> assertEquals(Register.FINDINGS, current.register(), "the item stays a finding"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the draft stays after the refusal"));
    }

    @Test
    @DisplayName("a finding kept in the draft is refused after it moved to watches")
    void keptFindingMovedToWatchesAfterDraftIsRefused() {
        var finding = openFinding(text(10, 60));
        var draft = draft(decided(finding.itemId(), Disposition.keep()));
        var written = drafts.write(draft, 0L);
        registers.moveToWatches(finding.itemId(),
                new Trigger(TriggerKind.LANDING, planId("plan-other"), List.of()), at, auditSink);

        var refusal = assertThrows(IllegalStateException.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view),
                "a finding moved to watches after the draft is refused");

        assertAll("the moved finding refusal",
                () -> assertTrue(refusal.getMessage().contains("changed since"),
                        "the refusal names the changed register item"),
                () -> assertEquals(Register.WATCHES, registerStore.item(finding.itemId()).orElseThrow().register(),
                        "the item stays a watch"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the draft stays after the refusal"));
    }

    @Test
    @DisplayName("an item reviewed in another register than the draft's is refused")
    void itemOfAnotherRegisterIsRefused() {
        var watch = openWatch(planId("plan-watched"));
        var draft = draft(decided(watch.itemId(), Disposition.keep()));
        var written = drafts.write(draft, 0L);
        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        var refusal = assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                "an item of another register is refused");

        assertTrue(refusal.getMessage().contains("reviewed register"), "the refusal names the reviewed register");
    }

    @Test
    @DisplayName("the batch preflight validates every disposition before any write")
    void batchPreflightLeavesEarlierItemsUnchanged() {
        var first = openWatch(planId("plan-one"));
        var second = openWatch(planId("plan-two"));
        var draft = draft(Register.WATCHES, decided(first.itemId(), Disposition.keep()),
                decided(second.itemId(), Disposition.drop(text(5, 50))));
        var written = drafts.write(draft, 0L);
        registers.recheckToFinding(second.itemId(), at.plusSeconds(1), auditSink);

        var refusal = assertThrows(IllegalStateException.class,
                () -> new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view),
                "the stale second item refuses the whole batch");

        assertAll("the batch preflight",
                () -> assertTrue(refusal.getMessage().contains("changed since"),
                        "the refusal names the stale register item"),
                () -> assertEquals(State.OPEN, registerStore.item(first.itemId()).orElseThrow().state(),
                        "the earlier disposition is not written before refusal"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the draft stays after the refusal"));
    }

    @Test
    @DisplayName("a queue row staged before the draft is not adopted as the promotion")
    void queueRowStagedBeforeTheDraftIsNotAdopted() {
        var finding = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var drafted = draftedRow(promotedPlan, FILE_A);
        var earlier = EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(promotedPlan)
                .ordinal("PLAN-" + promotedPlan)
                .position(0)
                .workstreamId(drafted.workstreamId())
                .status(Status.STAGED)
                .prerequisites(drafted.prerequisites())
                .declaredSurface(drafted.declaredSurface())
                .specSection(drafted.specSection())
                .doneWhen(drafted.doneWhen())
                .stagedAt(at.minusSeconds(60))
                .updatedAt(at.minusSeconds(60))
                .build();
        queue.create(position -> earlier);
        var draft = draft(decided(finding.itemId(), Disposition.promote(drafted)));
        var written = drafts.write(draft, 0L);
        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        var findings = commit.promotionFindings(written, view);
        var refusal = assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                "an earlier staging of the plan id refuses the promotion");

        assertAll("the earlier queue row refusal",
                () -> assertTrue(findings.stream().anyMatch(findingItem ->
                                "duplicate_plan_id".equals(findingItem.cause())),
                        "the finding names the duplicate plan id"),
                () -> assertTrue(refusal.getMessage().contains("duplicate_plan_id"),
                        "the refusal names the duplicate plan id"),
                () -> assertEquals(State.OPEN, registerStore.item(finding.itemId()).orElseThrow().state(),
                        "the item stays open after the refusal"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the draft stays after the refusal"));
    }

    @Test
    @DisplayName("an unreadable queue row refuses the promotion and names the file")
    void unreadableQueueRowRefusesThePromotion() throws Exception {
        var finding = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var draft = draft(decided(finding.itemId(), Disposition.promote(draftedRow(promotedPlan, FILE_A))));
        var written = drafts.write(draft, 0L);
        var queueDirectory = ledgerDirectory.resolve(EpicQueueStore.DIRECTORY_NAME);
        Files.createDirectories(queueDirectory);
        Files.writeString(queueDirectory.resolve("plan-broken.json"), "{}", StandardCharsets.UTF_8);
        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        var findings = commit.promotionFindings(written, view);
        var refusal = assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                "an unreadable queue row refuses the promotion");

        assertAll("the unreadable queue row refusal",
                () -> assertTrue(findings.stream().anyMatch(findingItem ->
                                "unreadable_queue_row".equals(findingItem.cause())
                                        && findingItem.detail().contains("plan-broken.json")),
                        "the finding names the unreadable queue file"),
                () -> assertTrue(refusal.getMessage().contains("plan-broken.json"),
                        "the refusal names the unreadable queue file"),
                () -> assertEquals(State.OPEN, registerStore.item(finding.itemId()).orElseThrow().state(),
                        "the item stays open after the refusal"),
                () -> assertTrue(queue.read(promotedPlan).isEmpty(), "no promotion row is staged"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the draft stays after the refusal"));
    }

    @Test
    @DisplayName("a promotion with a leading newline resumes after a crash")
    void promotionWithLeadingNewlineResumesAfterCrash() {
        var promote = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var row = DraftedRow.builder().planId(promotedPlan).workstreamId("ws-one").prerequisites(List.of())
                .declaredSurface(new DeclaredSurface(List.of(FILE_A), List.of())).specSection(promotedPlan)
                .doneWhen(text(10, 60)).sectionText("\n" + PARSED).build();
        var draft = draft(decided(promote.itemId(), Disposition.promote(row)));
        var written = drafts.write(draft, 0L);
        var crashing = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false, step -> {
            throw new CommitCrash(step);
        });

        var refusal = assertThrows(CommitCrash.class, () -> crashing.commit(written, view),
                "the first write crashes");
        new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view);

        assertAll("the leading newline resume",
                () -> assertEquals(Step.SPEC_SECTION, refusal.step(),
                        "the crash follows the section write"),
                () -> assertTrue(queue.read(promotedPlan).isPresent(), "the promoted row is staged"),
                () -> assertEquals("\n" + PARSED, EpicSpec.read(ledgerDirectory.resolve("spec.md")).get(promotedPlan),
                        "the section keeps its leading blank line"),
                () -> assertEquals(State.PROMOTED, registerStore.item(promote.itemId()).orElseThrow().state(),
                        "the item is promoted after the resume"),
                () -> assertTrue(drafts.read().isEmpty(), "the draft is cleared after the resume"));
    }

    @Test
    @DisplayName("an edit of one item is refused although another item's disposition was saved later")
    void laterDispositionOfAnotherItemNeverRefreshesAnItem() {
        var edited = openFinding(text(10, 60));
        var other = openFinding(text(10, 60));
        var first = draft(decided(edited.itemId(), Disposition.edit(text(10, 60), RULES)),
                Item.undecided(other.itemId(), null));
        var newer = text(10, 60);
        registers.edit(edited.itemId(), newer, RULES, at.plusSeconds(1), auditSink);
        var draft = first.withDisposition(other.itemId(), Disposition.keep(),
                EpicRegisterItemCodec.version(other), null,
                at.plusSeconds(2));
        var written = drafts.write(draft, 0L);

        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        var refusal = assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                "the item edited after its review is refused");

        assertAll("the per-item stale guard",
                () -> assertTrue(refusal.getMessage().contains("changed since"),
                        "the refusal names the changed register item"),
                () -> assertEquals(newer, registerStore.item(edited.itemId()).orElseThrow().statement(),
                        "the newer edit is not overwritten"),
                () -> assertEquals(State.OPEN, registerStore.item(other.itemId()).orElseThrow().state(),
                        "the other item is not written before refusal"),
                () -> assertEquals(written, drafts.read().orElseThrow(), "the draft stays after the refusal"));
    }

    @Test
    @DisplayName("an edit in the very instant of the reviewed record is refused")
    void sameInstantEditIsRefused() {
        var edited = openFinding(text(10, 60));
        var draft = draft(decided(edited.itemId(), Disposition.edit(text(10, 60), RULES)));
        var newer = text(10, 60);
        registers.edit(edited.itemId(), newer, RULES, at, auditSink);
        var written = drafts.write(draft, 0L);
        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        var refusal = assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                "the same-instant edit is refused");

        assertAll("the same-instant edit",
                () -> assertTrue(refusal.getMessage().contains("changed since"),
                        "the refusal names the changed register item"),
                () -> assertEquals(newer, registerStore.item(edited.itemId()).orElseThrow().statement(),
                        "the same-instant edit is not overwritten"));
    }

    @Test
    @DisplayName("a crash after the queue row leaves the item unpromoted and the commit resumes it")
    void crashAfterTheQueueRowResumesThePromotion() {
        var promote = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var draft = draft(decided(promote.itemId(), Disposition.promote(draftedRow(promotedPlan, FILE_A))));
        var written = drafts.write(draft, 0L);
        var crashing = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false, step -> {
            if (step == Step.QUEUE_ROW) {
                throw new CommitCrash(step);
            }
        });

        assertThrows(CommitCrash.class, () -> crashing.commit(written, view), "the commit crashes after the row");
        var rowAfterCrash = queue.read(promotedPlan);
        var stateAfterCrash = registerStore.item(promote.itemId()).orElseThrow().state();
        var resumed = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);
        var findings = resumed.promotionFindings(written, view);
        resumed.commit(written, view);

        assertAll("the row-first crash window",
                () -> assertTrue(rowAfterCrash.isPresent(), "the row is written before the crash"),
                () -> assertEquals(State.OPEN, stateAfterCrash, "the register is not promoted before the row"),
                () -> assertEquals(List.of(), findings, "the commit's own row is no finding on the resume"),
                () -> assertEquals(State.PROMOTED, registerStore.item(promote.itemId()).orElseThrow().state(),
                        "the resume promotes the register item"),
                () -> assertEquals(promotedPlan, registerStore.item(promote.itemId()).orElseThrow().promotedTo(),
                        "the promoted item names its row"),
                () -> assertTrue(drafts.read().isEmpty(), "the draft is cleared after the resume"));
    }

    private ReviewCommit crashingAfterTheRow() {
        return new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false, step -> {
            if (step == Step.QUEUE_ROW) {
                throw new CommitCrash(step);
            }
        });
    }

    @Test
    @DisplayName("a disposition of another item after the crash leaves the promotion its own row")
    void unrelatedDraftEditKeepsThePromotionsRow() {
        var promote = openFinding(text(10, 60));
        var other = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var draft = draft(decided(promote.itemId(), Disposition.promote(draftedRow(promotedPlan, FILE_A))),
                Item.undecided(other.itemId(), null));
        var written = drafts.write(draft, 0L);
        var crashing = crashingAfterTheRow();
        assertThrows(CommitCrash.class, () -> crashing.commit(written, view), "the commit crashes after the row");
        var later = draft.withDisposition(other.itemId(), Disposition.drop(text(5, 50)),
                EpicRegisterItemCodec.version(other), null, at.plusSeconds(1));
        var laterWritten = drafts.write(later, written.revision());
        var resumed = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        var findings = resumed.promotionFindings(laterWritten, view);
        resumed.commit(laterWritten, view);

        assertAll("the resume after an unrelated draft write",
                () -> assertEquals(List.of(), findings, "the promotion's own row is no finding"),
                () -> assertEquals(State.PROMOTED, registerStore.item(promote.itemId()).orElseThrow().state(),
                        "the resume promotes the register item"),
                () -> assertEquals(State.DROPPED, registerStore.item(other.itemId()).orElseThrow().state(),
                        "the later disposition is applied"),
                () -> assertTrue(drafts.read().isEmpty(), "the draft is cleared after the resume"));
    }

    @Test
    @DisplayName("a row retired after the crash is not the promotion's any more")
    void retiredRowIsNotResumed() {
        var promote = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var draft = draft(decided(promote.itemId(), Disposition.promote(draftedRow(promotedPlan, FILE_A))));
        var written = drafts.write(draft, 0L);
        var crashing = crashingAfterTheRow();
        assertThrows(CommitCrash.class, () -> crashing.commit(written, view), "the commit crashes after the row");
        queue.replace(queue.read(promotedPlan).orElseThrow().withStatus(EpicQueueRow.Status.RETIRED, at));
        var resumed = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        var refusal = assertThrows(IllegalStateException.class, () -> resumed.commit(written, view),
                "a retired row is not promoted to");

        assertAll("the retired row",
                () -> assertTrue(refusal.getMessage().contains(ReviewCommit.NOT_READY),
                        "the commit answers the not-ready refusal"),
                () -> assertEquals(State.OPEN, registerStore.item(promote.itemId()).orElseThrow().state(),
                        "the register item is not promoted"));
    }

    @Test
    @DisplayName("a promotion taken again with another chat origin never adopts the earlier row")
    void promotionWithAnotherOriginNeverAdoptsTheRow() {
        var promote = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var drafted = Disposition.promote(draftedRow(promotedPlan, FILE_A));
        var version = EpicRegisterItemCodec.version(promote);
        var draft = draft(new Item(promote.itemId(), null, drafted, version, CoreGenerators.chatOrigins().next()));
        var written = drafts.write(draft, 0L);
        var crashing = crashingAfterTheRow();
        assertThrows(CommitCrash.class, () -> crashing.commit(written, view), "the commit crashes after the row");
        var again = draft(new Item(promote.itemId(), null, drafted, version, CoreGenerators.chatOrigins().next()));
        var againWritten = drafts.write(again, written.revision());
        var resumed = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        var refusal = assertThrows(IllegalStateException.class, () -> resumed.commit(againWritten, view),
                "a row of another origin is not adopted");

        assertAll("the row of another chat origin",
                () -> assertTrue(refusal.getMessage().contains(ReviewCommit.NOT_READY),
                        "the commit answers the not-ready refusal"),
                () -> assertEquals(State.OPEN, registerStore.item(promote.itemId()).orElseThrow().state(),
                        "the register item is not promoted"));
    }

    @Test
    @DisplayName("a plan id of the longest valid length, 64 characters, is promoted to a row with its ordinal")
    void longestValidPlanIdIsPromoted() {
        var finding = openFinding(text(10, 60));
        // 64 characters: the longest plan id. Its ordinal PLAN-<id> holds 69, the bound of the queue row schema.
        var longPlan = "p" + Generators.letterStrings(62, 62).next().toLowerCase(Locale.ROOT) + "z";
        var draft = draft(decided(finding.itemId(), Disposition.promote(draftedRow(longPlan, FILE_A))));
        var written = drafts.write(draft, 0L);
        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        var findings = commit.promotionFindings(written, view);
        var offered = commit.doneOffered(written, view);
        commit.commit(written, view);

        var row = queue.list().rows().stream().filter(staged -> longPlan.equals(staged.planId())).findFirst()
                .orElseThrow();
        assertAll("the longest plan id",
                () -> assertEquals(List.of(), findings, "the longest plan id should be no finding"),
                () -> assertTrue(offered, "done should be offered for the longest plan id"),
                () -> assertEquals("PLAN-" + longPlan, row.ordinal(), "the row should carry the full ordinal"),
                () -> assertEquals(EpicQueueRow.ORDINAL_MAX_LENGTH, row.ordinal().length(),
                        "the ordinal should sit at the row's bound"),
                () -> assertEquals(State.PROMOTED, registerStore.item(finding.itemId()).orElseThrow().state(),
                        "the item should be promoted to the row"));
    }

    @Test
    @DisplayName("a row of the plan id another writer staged is a finding, even with the drafted members")
    void anotherWritersRowIsNeverAdopted() {
        var promote = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var drafted = draftedRow(promotedPlan, FILE_A);
        queue.create(position -> EpicQueueRow.builder().formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(promotedPlan).ordinal("PLAN-" + promotedPlan).position(position)
                .workstreamId(drafted.workstreamId()).status(Status.STAGED).prerequisites(drafted.prerequisites())
                .declaredSurface(drafted.declaredSurface()).specSection(drafted.specSection())
                .doneWhen(drafted.doneWhen()).stagedAt(at).updatedAt(at).build());
        var draft = draft(decided(promote.itemId(), Disposition.promote(drafted)));
        var written = drafts.write(draft, 0L);
        var commit = new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false);

        var findings = commit.promotionFindings(written, view);
        var refusal = assertThrows(IllegalStateException.class, () -> commit.commit(written, view),
                "the commit refuses the foreign row");

        // The refusal reason codes are contract data.
        assertAll("the foreign row",
                () -> assertTrue(findings.stream().anyMatch(item -> "duplicate_plan_id".equals(item.cause())),
                        "the finding names the duplicate plan id"),
                () -> assertTrue(refusal.getMessage().startsWith(ReviewCommit.NOT_READY),
                        "the refusal is the documented not-ready one"),
                () -> assertEquals(State.OPEN, registerStore.item(promote.itemId()).orElseThrow().state(),
                        "the item is not promoted onto foreign work"));
    }

    @Test
    @DisplayName("a disposition accepted in a chat carries the chat and turn to the register and the row")
    void chatOriginIsCarriedToTheRegisterAndTheRow() {
        var kept = openFinding(text(10, 60));
        var promoted = openFinding(text(10, 60));
        var plain = openFinding(text(10, 60));
        var promotedPlan = planId("plan-promote");
        var keptOrigin = CoreGenerators.chatOrigins().next();
        var promotedOrigin = CoreGenerators.chatOrigins().next();
        var draft = draft(
                new Item(kept.itemId(), null, Disposition.keep(), EpicRegisterItemCodec.version(kept), keptOrigin),
                new Item(promoted.itemId(), null, Disposition.promote(draftedRow(promotedPlan, FILE_A)),
                        EpicRegisterItemCodec.version(promoted), promotedOrigin),
                decided(plain.itemId(), Disposition.drop(text(5, 50))));
        var written = drafts.write(draft, 0L);

        new ReviewCommit(ledgerDirectory, scope, locks, auditSink, clock, null, false).commit(written, view);

        assertAll("the origin of each written record",
                () -> assertEquals(keptOrigin, registerStore.item(kept.itemId()).orElseThrow().dispositionOrigin(),
                        "the kept item names its chat and turn"),
                () -> assertEquals(promotedOrigin,
                        registerStore.item(promoted.itemId()).orElseThrow().dispositionOrigin(),
                        "the promoted item names its chat and turn"),
                () -> assertEquals(promotedOrigin, queue.read(promotedPlan).orElseThrow().origin(),
                        "the staged row names the chat and turn"),
                () -> assertEquals(kept.origin(), registerStore.item(kept.itemId()).orElseThrow().origin(),
                        "what opened the item is not replaced"),
                () -> assertNull(registerStore.item(plain.itemId()).orElseThrow().dispositionOrigin(),
                        "a disposition without a chat carries none"));
    }

    private EpicQueueRow row(String planId, String path) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal("PLAN-" + planId)
                .position(0)
                .workstreamId("ws-one")
                .status(Status.STAGED)
                .prerequisites(List.of())
                .declaredSurface(new DeclaredSurface(List.of(path), List.of()))
                .specSection(planId)
                .doneWhen(text(10, 60))
                .stagedAt(at)
                .updatedAt(at)
                .build();
    }
}
