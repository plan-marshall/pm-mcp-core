/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;
import de.planmarshall.core.store.ReviewDraft.DraftedRow;
import de.planmarshall.core.store.ReviewDraft.Item;
import de.planmarshall.core.store.ReviewDraft.Proposal;
import de.planmarshall.core.store.ReviewDraft.Proposal.Kind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The review draft store holds {@code epics/<epic_id>/review.json} of the machine store through the epic scope
 * transaction and its digest sidecar: a round trip and resume after a simulated restart, an unreadable file refused, a
 * hidden character refused, the deletion, and the read-back guard in which a model's proposal becomes a disposition
 * only through the operator's accept.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Review draft store")
class ReviewDraftStoreTest {

    private static final Instant BASE_TIME = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    private static final Clock CLOCK = Clock.fixed(BASE_TIME, ZoneOffset.UTC);

    @TempDir
    Path base;

    private String project;
    private String epicId;
    private JournalScope scope;
    private RecordingLockManager locks;
    private AuditSink auditSink;
    private ReviewDraftStore store;

    @BeforeEach
    void createStore() throws IOException {
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        scope = JournalScope.epic(base, project, epicId);
        Files.createDirectories(scope.pathBase());
        locks = new RecordingLockManager();
        auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        store = new ReviewDraftStore(scope, locks, auditSink, CLOCK);
    }

    private static String text(int minLength, int maxLength) {
        return Generators.letterStrings(minLength, maxLength).next();
    }

    private static String version() {
        return EpicRegisterItemCodec.version(CoreGenerators.epicRegisterItems().next());
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    }

    private static DraftedRow row(int suffix) {
        return DraftedRow.builder()
                .planId("plan-" + suffix)
                .workstreamId("ws-" + suffix)
                .prerequisites(List.of())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(
                        List.of("pm-core/src/main/java/de/planmarshall/core/store/"
                                + CoreGenerators.lowerCaseWords(3, 12).next() + ".java"), List.of()))
                .specSection("plan-" + suffix)
                .doneWhen(text(10, 60))
                // The Claim Labels heading and bullet syntax is contract data.
                .sectionText("### Claim Labels\n\n- OBSERVED: " + CoreGenerators.lowerCaseWords(3, 12).next())
                .build();
    }

    private static ReviewDraft draft() {
        var suffix = Generators.integers(1_000, 999_000).next();
        var rationale = text(5, 50);
        var items = List.of(
                new Item("EI-" + suffix, new Proposal(Kind.KEEP, rationale), ReviewDraft.Disposition.keep(),
                        version(), CoreGenerators.chatOrigins().next()),
                new Item("EI-" + (suffix + 1), new Proposal(Kind.DROP, rationale),
                        ReviewDraft.Disposition.drop(text(5, 50)), version(), null),
                new Item("EI-" + (suffix + 2), new Proposal(Kind.PROMOTE, rationale),
                        ReviewDraft.Disposition.promote(row(suffix)), version(), null),
                new Item("EI-" + (suffix + 3), new Proposal(Kind.MOVE_TO_WATCHES, rationale),
                        ReviewDraft.Disposition.edit(text(10, 60), List.of(text(1, 100))), version(), null),
                new Item("EI-" + (suffix + 4), new Proposal(Kind.MOVE_TO_WATCHES, rationale),
                        ReviewDraft.Disposition.moveToWatches(
                                new Trigger(TriggerKind.LANDING, "plan-" + (suffix + 1), List.of())), version(), null),
                Item.undecided("EI-" + (suffix + 5), new Proposal(Kind.KEEP, rationale)));
        return ReviewDraft.builder()
                .formatVersion(ReviewDraft.FORMAT_VERSION)
                .register(Register.FINDINGS)
                .items(items)
                .updatedAt(instant())
                .build();
    }

    private static ReviewDraft undecidedDraft() {
        var suffix = Generators.integers(1_000, 999_000).next();
        var rationale = text(5, 50);
        return ReviewDraft.builder()
                .formatVersion(ReviewDraft.FORMAT_VERSION)
                .register(Register.FINDINGS)
                .items(List.of(Item.undecided("EI-" + suffix, new Proposal(Kind.KEEP, rationale)),
                        Item.undecided("EI-" + (suffix + 1), new Proposal(Kind.DROP, rationale))))
                .updatedAt(instant())
                .build();
    }

    private static ReviewDraft atRevision(ReviewDraft draft, long revision) {
        return draft.toBuilder().revision(revision).build();
    }

    /** The file derived from the machine store layout of the specification, never from the store under test. */
    private Path file() {
        return scope.pathBase().resolve("review.json");
    }

    @Test
    @DisplayName("a draft round-trips and resumes after a simulated restart")
    void roundTripsAndResumesAfterASimulatedRestart() {
        var draft = draft();
        assertEquals(Optional.empty(), store.read(), "an absent draft reads as empty");
        assertEquals(file().toAbsolutePath().normalize(), store.store(), "the store names the review file");

        var written = store.write(draft, 0L);

        var restarted = new ReviewDraftStore(scope, locks, auditSink, CLOCK);
        assertAll("the restart",
                () -> assertEquals(1L, written.revision(), "the first write takes revision one"),
                () -> assertEquals(Optional.of(written), restarted.read(), "the restarted store reads the draft back"),
                () -> assertNotNull(restarted.read().orElseThrow().item(draft.items().getFirst().itemId())
                        .orElseThrow().disposition(), "a decided item keeps its disposition"),
                () -> assertNull(restarted.read().orElseThrow().item(draft.items().getLast().itemId())
                        .orElseThrow().disposition(), "an undecided item resumes undecided"),
                () -> assertTrue(Files.exists(file()), "the review file exists after the write"),
                () -> assertTrue(DigestSidecar.load(scope.sidecarFile()).stores().containsKey("review.json"),
                        "the epic scope digest sidecar covers the review draft"));
    }

    @Test
    @DisplayName("the current revision is the stored one, or zero with the last issued revision after deletion")
    void currentRevisionTracksTheStoredAndDurableRevision() {
        assertEquals(0L, store.currentRevision(), "an absent draft has revision zero");
        var written = store.write(draft(), 0L);
        var whileStored = store.currentRevision();
        assertTrue(store.delete(), "the draft is deleted after the commit");
        var afterDelete = store.currentRevision();
        var lastIssued = store.lastIssuedRevision();

        assertAll("the current revision",
                () -> assertEquals(written.revision(), whileStored, "a stored draft reports its own revision"),
                () -> assertEquals(0L, afterDelete, "an absent draft names revision zero for a write"),
                () -> assertEquals(written.revision(), lastIssued, "the last issued revision survives the deletion"));
    }

    @Test
    @DisplayName("the revision counter refuses negative, malformed, unreadable and overflowing values")
    void revisionCounterRefusesInvalidValues() throws Exception {
        var counter = scope.pathBase().resolve("review-revision");
        Files.writeString(counter, "-1");
        var negative = assertThrows(StoreRefusal.class, store::lastIssuedRevision, "a negative counter is refused");
        Files.writeString(counter, "not-a-number");
        var malformed = assertThrows(StoreRefusal.class, store::lastIssuedRevision, "a malformed counter is refused");
        Files.writeString(counter, Long.toString(Long.MAX_VALUE));
        var overflow = assertThrows(IllegalArgumentException.class, () -> store.write(draft(), 0L),
                "a revision beyond the maximum is refused");
        var staleAtMax = assertThrows(SettingsConflict.class, () -> store.write(draft(), 1L),
                "a stale write is refused conflict at the revision bound");
        Files.delete(counter);
        Files.createDirectories(counter);
        var unreadable = assertThrows(UncheckedIOException.class, store::lastIssuedRevision,
                "a directory counter is refused as unreadable");

        assertAll("invalid revision counters",
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, negative.outcome(),
                        "the negative counter is unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, malformed.outcome(),
                        "the malformed counter is unreadable"),
                () -> assertTrue(overflow.getMessage().contains("cannot advance"),
                        "the overflow refusal names the revision bound"),
                () -> assertEquals(1L, staleAtMax.expectedRevision(),
                        "the stale conflict names the named revision"),
                () -> assertEquals(Long.MAX_VALUE, staleAtMax.currentRevision(),
                        "the stale conflict names the last revision"),
                () -> assertTrue(staleAtMax.currentValue().isEmpty(),
                        "the stale conflict carries no current draft"),
                () -> assertTrue(unreadable.getMessage().contains("revision counter"),
                        "the unreadable counter is named"));
    }

    @Test
    @DisplayName("a negative revision and an overflowing act are refused")
    void illegalRevisionsAreRefused() {
        var draft = draft();
        var negative = assertThrows(IllegalArgumentException.class, () -> atRevision(draft, -1L),
                "a negative revision is refused");
        var atMax = atRevision(draft, Long.MAX_VALUE);
        var itemId = draft.items().getFirst().itemId();
        var overflow = assertThrows(IllegalArgumentException.class,
                () -> atMax.withProposal(itemId, new Proposal(Kind.KEEP, text(5, 50)), BASE_TIME),
                "an act beyond the maximum revision is refused");

        assertAll("illegal revisions",
                () -> assertTrue(negative.getMessage().contains("negative"),
                        "the refusal names the negative revision"),
                () -> assertTrue(overflow.getMessage().contains("cannot advance"),
                        "the act refusal names the revision bound"));
    }

    @Test
    @DisplayName("a rewrite replaces the previous draft")
    void rewriteReplaces() {
        var draft = draft();
        var written = store.write(draft, 0L);
        var itemId = written.items().getLast().itemId();
        var again = written.withDisposition(itemId, ReviewDraft.Disposition.keep(), version(), null,
                written.updatedAt().plusSeconds(Generators.longs(1, 1_000).next()));

        var rewritten = store.write(again, written.revision());

        assertAll("the rewrite",
                () -> assertEquals(2L, rewritten.revision(), "a disposition raises the revision"),
                () -> assertEquals(Optional.of(rewritten), store.read(), "the rewritten draft is the one read"));
    }

    @Test
    @DisplayName("a stale write is refused as conflict with the current revision and draft")
    void staleWriteIsRefusedAsConflict() {
        var first = draft();
        var written = store.write(first, 0L);
        var stale = draft();

        var conflict = assertThrows(SettingsConflict.class, () -> store.write(stale, 0L),
                "the stale write is refused conflict");

        assertAll("the conflict",
                () -> assertEquals(SettingsConflict.ERROR_CODE, conflict.code(), "the refusal code is conflict"),
                () -> assertEquals(0L, conflict.expectedRevision(), "the conflict names the stale revision"),
                () -> assertEquals(1L, conflict.currentRevision(), "the conflict names the current revision"),
                () -> assertEquals(written, conflict.currentValue().orElseThrow(), "the conflict carries the current draft"),
                () -> assertEquals(Optional.of(written), store.read(), "the first draft stays unchanged"));
    }

    @Test
    @DisplayName("a write while no draft exists names zero, and a stale act is refused as a conflict")
    void aNewDraftAfterACommitNeverReusesARevision() {
        var old = store.write(draft(), 0L);
        assertTrue(store.delete(), "the first draft is deleted");
        var stale = assertThrows(SettingsConflict.class, () -> store.write(draft(), old.revision()),
                "an act of a client open over the deleted draft is refused");
        var fresh = store.write(draft(), 0L);
        var staleAfter = assertThrows(SettingsConflict.class, () -> store.write(draft(), old.revision()),
                "a stale act of the old draft is refused");

        assertAll("the fresh draft",
                () -> assertEquals(1L, stale.expectedRevision(), "the stale act names the deleted revision"),
                () -> assertEquals(1L, stale.currentRevision(), "the conflict names the last revision"),
                () -> assertTrue(stale.currentValue().isEmpty(), "the conflict carries no draft"),
                () -> assertEquals(2L, fresh.revision(), "the new draft continues after the old revision"),
                () -> assertEquals(1L, staleAfter.expectedRevision(), "the stale act names the old revision"),
                () -> assertEquals(2L, staleAfter.currentRevision(), "the conflict names the new revision"));
    }

    @Test
    @DisplayName("an unreadable draft is refused, never read as empty")
    void unreadableDraftIsRefused() throws Exception {
        Files.writeString(file(), "{}", StandardCharsets.UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> store.read(), "an unreadable draft is refused");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(), "the refusal names unreadable content");
    }

    @Test
    @DisplayName("a hidden character in the draft is refused and nothing is written")
    void hiddenCharacterIsRefused() {
        var draft = draft();
        var itemId = draft.items().getLast().itemId();
        var withHidden = draft.withProposal(itemId, new Proposal(Kind.KEEP, "bad \u200B text"), BASE_TIME);

        var refusal = assertThrows(IllegalArgumentException.class, () -> store.write(withHidden, 0L),
                "a hidden character is refused");

        assertAll("the hidden-character refusal",
                () -> assertTrue(refusal.getMessage().contains("hidden"), "the refusal names the hidden character"),
                () -> assertFalse(Files.exists(file()), "nothing is written to the review file"));
    }

    @Test
    @DisplayName("the draft is gone after the delete")
    void deleteRemovesTheDraft() {
        store.write(draft(), 0L);

        var existed = store.delete();

        assertAll("the deletion",
                () -> assertTrue(existed, "the deletion reports the draft existed"),
                () -> assertEquals(Optional.empty(), store.read(), "the draft reads absent after deletion"),
                () -> assertFalse(Files.exists(file()), "the review file is gone"),
                () -> assertFalse(store.delete(), "a second deletion finds nothing"));
    }

    @Test
    @DisplayName("delete recovers a pending journal before reporting absent")
    void deleteRecoversAPendingJournal() throws Exception {
        store.write(draft(), 0L);
        writePendingDeleteJournal();

        var existed = store.delete();

        assertAll("the recovered delete",
                () -> assertFalse(existed, "the recovered delete reports no remaining draft"),
                () -> assertFalse(Files.exists(scope.journalFile()), "the pending journal is recovered"),
                () -> assertFalse(Files.exists(file()), "the review draft stays deleted"),
                () -> assertFalse(DigestSidecar.load(scope.sidecarFile()).stores().containsKey("review.json"),
                        "the sidecar drops the deleted draft digest"));
    }

    @Test
    @DisplayName("delete refuses while the journal remains open after an audit refusal")
    void deleteRefusesWhileTheJournalRemainsOpenAfterAuditRefusal() throws Exception {
        store.write(draft(), 0L);
        writePendingDeleteJournal();
        var refusing = new ReviewDraftStore(scope, locks, AuditSinkDoubles.refusing(), CLOCK);

        var refusal = assertThrows(StoreRefusal.class, refusing::delete,
                "an open journal after recovery is refused");

        assertAll("the refused delete",
                () -> assertTrue(refusal.getMessage().contains("journal"),
                        "the refusal names the open journal"),
                () -> assertFalse(Files.exists(file()), "the applied draft deletion stays applied"),
                () -> assertTrue(Files.exists(scope.journalFile()), "the journal stays open after refusal"),
                () -> assertFalse(store.delete(), "the retry closes the journal and is absent"),
                () -> assertFalse(Files.exists(scope.journalFile()), "the journal closes on retry"));
    }

    private void writePendingDeleteJournal() throws IOException {
        var journal = TransactionJournal.builder()
                .transactionId(TransactionId.generate(CLOCK))
                .scopeType(scope.type())
                .scopeId(epicId)
                .createdAt(BASE_TIME)
                .targets(List.of(TransactionJournal.Target.delete("review.json")))
                .owedEvents(List.of())
                .build();
        Files.write(scope.journalFile(), journal.write());
    }

    @Test
    @DisplayName("a watches draft cannot hold a move_to_watches disposition")
    void watchesDraftRefusesMoveToWatches() {
        var trigger = new Trigger(TriggerKind.LANDING,
                "plan-" + Generators.integers(1_000, 999_999).next(), List.of());
        var itemId = "EI-" + Generators.integers(1_000, 999_999).next();

        var refusal = assertThrows(IllegalArgumentException.class, () -> ReviewDraft.builder()
                .formatVersion(ReviewDraft.FORMAT_VERSION).register(Register.WATCHES)
                .items(List.of(new Item(itemId, null, ReviewDraft.Disposition.moveToWatches(trigger), version(), null)))
                .updatedAt(BASE_TIME).build(), "a watches draft refuses move_to_watches");

        assertTrue(refusal.getMessage().contains("cannot move an item to the watches"),
                "the refusal names the watches move");
    }

    @Test
    @DisplayName("a symbolic link draft is refused on delete instead of absent")
    @EnabledOnOs(OS.LINUX)
    void deleteRefusesADanglingLink() throws Exception {
        Files.createSymbolicLink(file(), scope.pathBase().resolve("missing-target.json"));

        assertThrows(JournalScope.SymbolicLinkRefusal.class, () -> store.delete(),
                "a dangling link is refused on delete");
    }

    @Test
    @DisplayName("an item carries a reviewed version exactly while decided, and an origin only then")
    void itemTiesTheReviewedVersionToItsDisposition() {
        var itemId = "EI-" + Generators.integers(1_000, 999_999).next();
        var reviewedVersion = version();
        var origin = CoreGenerators.chatOrigins().next();
        var keep = ReviewDraft.Disposition.keep();

        var unversioned = assertThrows(IllegalArgumentException.class,
                () -> new Item(itemId, null, keep, null, null), "a decided item needs its reviewed version");
        var versioned = assertThrows(IllegalArgumentException.class,
                () -> new Item(itemId, null, null, reviewedVersion, null), "an undecided item has no reviewed version");
        var originated = assertThrows(IllegalArgumentException.class,
                () -> new Item(itemId, null, null, null, origin), "an undecided item has no origin");
        var built = Item.builder().itemId(itemId).disposition(keep).reviewedVersion(reviewedVersion).origin(origin).build();

        assertAll("the item's invariants",
                () -> assertTrue(unversioned.getMessage().contains("reviewed_version"),
                        "the refusal names the reviewed version"),
                () -> assertTrue(versioned.getMessage().contains("reviewed_version"),
                        "the refusal names the stray version"),
                () -> assertTrue(originated.getMessage().contains("origin"), "the refusal names the origin"),
                () -> assertEquals(new Item(itemId, null, keep, reviewedVersion, origin), built,
                        "the builder builds the constructor's value"),
                () -> assertNull(Item.undecided(itemId, null).reviewedVersion(),
                        "an undecided item has no reviewed version"));
    }

    @Test
    @DisplayName("a proposed change is stored, survives a restart, and each of the three answers removes it")
    void proposedChangeIsStoredAndRemovedByEachAnswer() {
        var stored = store.write(undecidedDraft(), 0L);
        var itemId = stored.items().getFirst().itemId();
        var proposed = ReviewDraft.Disposition.drop(text(5, 50));
        var at = instant();
        var withChange = stored.propose(itemId, proposed, at);
        var written = store.write(withChange, stored.revision());
        var restarted = new ReviewDraftStore(scope, locks, auditSink, CLOCK);
        var read = restarted.read().orElseThrow();
        var change = read.proposedChange();

        assertAll("the stored proposed change",
                () -> assertEquals(stored.revision() + 1, withChange.revision(),
                        "propose raises the revision"),
                () -> assertEquals(new ReviewDraft.ProposedChange(itemId, null, proposed), change,
                        "the stored proposal carries its item and dispositions"),
                () -> assertEquals(written.revision(), read.revision(), "the stored proposal keeps its revision"),
                () -> assertEquals(at, read.updatedAt(), "the proposal stamps the draft"));

        var reviewedVersion = version();
        var origin = CoreGenerators.chatOrigins().next();
        var accepted = read.accept(change, reviewedVersion, origin, at.plusSeconds(1));
        store.write(accepted, read.revision());
        var acceptedRead = restarted.read().orElseThrow();
        assertAll("the accept",
                () -> assertNull(acceptedRead.proposedChange(), "accept removes the proposed change"),
                () -> assertEquals(proposed, acceptedRead.item(itemId).orElseThrow().disposition(),
                        "accept writes the proposed disposition"),
                () -> assertEquals(reviewedVersion, acceptedRead.item(itemId).orElseThrow().reviewedVersion(),
                        "accept records the reviewed version"),
                () -> assertEquals(origin, acceptedRead.item(itemId).orElseThrow().origin(),
                        "accept records the chat origin"),
                () -> assertEquals(read.revision() + 1, acceptedRead.revision(), "accept raises the revision"),
                () -> assertEquals(at.plusSeconds(1), acceptedRead.updatedAt(), "accept stamps the draft"));

        var withSecondChange = acceptedRead.propose(itemId, ReviewDraft.Disposition.keep(),
                at.plusSeconds(2));
        store.write(withSecondChange, acceptedRead.revision());
        var secondRead = restarted.read().orElseThrow();
        var secondChange = secondRead.proposedChange();
        var discarded = secondRead.discard(secondChange, at.plusSeconds(3));
        store.write(discarded, secondRead.revision());
        var discardedRead = restarted.read().orElseThrow();

        var withThirdChange = discardedRead.propose(itemId, ReviewDraft.Disposition.keep(),
                at.plusSeconds(4));
        store.write(withThirdChange, discardedRead.revision());
        var thirdRead = restarted.read().orElseThrow();
        var thirdChange = thirdRead.proposedChange();
        var again = thirdRead.instructAgain(thirdChange, at.plusSeconds(5));
        store.write(again, thirdRead.revision());
        var againRead = restarted.read().orElseThrow();

        assertAll("the discard and instruct-again",
                () -> assertNotNull(secondChange, "the second proposal waits in the draft"),
                () -> assertNull(discardedRead.proposedChange(), "discard removes the proposed change"),
                () -> assertEquals(acceptedRead.item(itemId).orElseThrow(),
                        discardedRead.item(itemId).orElseThrow(), "discard leaves the item unchanged"),
                () -> assertEquals(secondRead.revision() + 1, discardedRead.revision(),
                        "discard raises the revision"),
                () -> assertNotNull(thirdChange, "the third proposal waits in the draft"),
                () -> assertNull(againRead.proposedChange(), "instruct-again removes the proposed change"),
                () -> assertEquals(discardedRead.item(itemId).orElseThrow(),
                        againRead.item(itemId).orElseThrow(), "instruct-again leaves the item unchanged"),
                () -> assertEquals(thirdRead.revision() + 1, againRead.revision(),
                        "instruct-again raises the revision"),
                () -> assertEquals(at.plusSeconds(5), againRead.updatedAt(),
                        "instruct-again stamps the draft"));
    }

    @Test
    @DisplayName("a waiting proposed change survives a change of another item and clears with its own item")
    void pendingProposedChangeSurvivesUnrelatedChanges() {
        var stored = store.write(undecidedDraft(), 0L);
        var first = stored.items().get(0);
        var second = stored.items().get(1);
        var proposed = ReviewDraft.Disposition.keep();
        var at = instant();
        var pending = stored.propose(first.itemId(), proposed, at);
        var kept = pending.proposedChange();

        var afterProposal = pending.withProposal(second.itemId(), new Proposal(Kind.DROP, text(5, 50)), at);
        var afterOtherDisposition = afterProposal.withDisposition(second.itemId(),
                ReviewDraft.Disposition.drop(text(5, 50)), version(), null, at);
        var afterOwnDisposition = afterOtherDisposition.withDisposition(first.itemId(), proposed,
                version(), null, at);

        var four = fourKindsDraft();
        var promote = four.items().get(1);
        var withPending = four.propose(promote.itemId(), proposed, at);
        var reviewed = Map.of(four.items().get(0).itemId(), version(), four.items().get(2).itemId(), version());
        var remaining = withPending.acceptRemaining(withPending.items(), reviewed, at);

        assertAll("the waiting change",
                () -> assertEquals(kept, afterProposal.proposedChange(),
                        "the change waits after another item's proposal"),
                () -> assertEquals(kept, afterOtherDisposition.proposedChange(),
                        "the change waits after another item's disposition"),
                () -> assertNull(afterOwnDisposition.proposedChange(),
                        "the change is cleared by its own item's disposition"),
                () -> assertEquals(withPending.proposedChange(), remaining.draft().proposedChange(),
                        "the change waits for an item left open by accept_remaining"),
                () -> assertTrue(remaining.leftOpen().contains(promote.itemId()),
                        "the item of the waiting change stays open"));
    }

    @Test
    @DisplayName("an answer without the stored proposed change is refused and changes nothing")
    void answersWithoutTheStoredChangeAreRefused() {
        var stored = store.write(undecidedDraft(), 0L);
        var itemId = stored.items().getFirst().itemId();
        var change = new ReviewDraft.ProposedChange(itemId, null, ReviewDraft.Disposition.keep());
        var at = instant();

        assertAll("the refusals",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> stored.accept(change, version(), null, at),
                        "accept without a stored proposal is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> stored.discard(change, at),
                        "discard without a stored proposal is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> stored.instructAgain(change, at),
                        "instruct-again without a stored proposal is refused"));
    }

    @Test
    @DisplayName("the remaining proposals are accepted at once only as a listed act")
    void remainingProposalsAreAcceptedAtOnceOnlyAsAListedAct() {
        var draft = undecidedDraft();
        var first = draft.items().get(0);
        var second = draft.items().get(1);
        var at = instant();
        var changed = draft.withProposal(first.itemId(), new Proposal(Kind.DROP, text(5, 50)), at);
        var firstReviewed = version();
        var reviewed = Map.of(first.itemId(), firstReviewed, second.itemId(), version());

        var missingRefusal = assertThrows(IllegalArgumentException.class,
                () -> draft.acceptRemaining(List.of(first), reviewed, at),
                "an incomplete list is refused");
        var changedRefusal = assertThrows(IllegalArgumentException.class,
                () -> changed.acceptRemaining(List.of(first, second), reviewed, at),
                "a changed proposal since shown is refused");
        var answer = draft.acceptRemaining(List.of(second, first), reviewed, at);
        var accepted = answer.draft();
        var unreviewedRefusal = assertThrows(IllegalArgumentException.class,
                () -> draft.acceptRemaining(List.of(second, first), Map.of(first.itemId(), firstReviewed), at),
                "a confirmed item without a version is refused");

        assertAll("the accept-remaining act",
                () -> assertEquals(List.of(), answer.leftOpen(), "keep and drop proposals leave no item open"),
                () -> assertTrue(missingRefusal.getMessage().contains("remaining"),
                        "the refusal names the remaining proposals"),
                () -> assertTrue(changedRefusal.getMessage().contains("changed"),
                        "the refusal names the changed proposal"),
                () -> assertTrue(unreviewedRefusal.getMessage().contains("reviewed version"),
                        "the refusal names the missing version"),
                () -> assertEquals(firstReviewed, accepted.item(first.itemId()).orElseThrow().reviewedVersion(),
                        "each item keeps its own reviewed version"),
                () -> assertEquals(ReviewDraft.Disposition.keep(),
                        accepted.item(first.itemId()).orElseThrow().disposition(),
                        "the kept proposal becomes a keep disposition"),
                () -> assertEquals(ReviewDraft.Disposition.drop(second.proposal().rationale()),
                        accepted.item(second.itemId()).orElseThrow().disposition(),
                        "the dropped proposal carries its rationale as reason"),
                () -> assertEquals(at, accepted.updatedAt(), "the act stamps the draft's update"),
                () -> assertEquals(draft.revision() + 1, accepted.revision(), "the act raises the revision"),
                () -> assertEquals(first.proposal(), accepted.item(first.itemId()).orElseThrow().proposal(),
                        "the proposals remain on the items"));
    }

    private static ReviewDraft fourKindsDraft() {
        var suffix = Generators.integers(1_000, 999_000).next();
        return ReviewDraft.builder()
                .formatVersion(ReviewDraft.FORMAT_VERSION)
                .register(Register.FINDINGS)
                .items(List.of(Item.undecided("EI-" + suffix, new Proposal(Kind.KEEP, text(5, 50))),
                        Item.undecided("EI-" + (suffix + 1), new Proposal(Kind.PROMOTE, text(5, 50))),
                        Item.undecided("EI-" + (suffix + 2), new Proposal(Kind.DROP, text(5, 50))),
                        Item.undecided("EI-" + (suffix + 3), new Proposal(Kind.MOVE_TO_WATCHES, text(5, 50)))))
                .updatedAt(instant())
                .build();
    }

    @Test
    @DisplayName("accept_remaining decides keep and drop and names promote and move_to_watches as left open")
    void acceptRemainingLeavesPromoteAndMoveToWatchesOpen() {
        var draft = fourKindsDraft();
        var keep = draft.items().get(0);
        var promote = draft.items().get(1);
        var drop = draft.items().get(2);
        var move = draft.items().get(3);
        var at = draft.updatedAt().plusSeconds(Generators.integers(1, 1_000).next());
        var reviewed = Map.of(keep.itemId(), version(), drop.itemId(), version());

        var answer = draft.acceptRemaining(draft.items(), reviewed, at);

        assertAll("the four proposal kinds",
                () -> assertEquals(Set.of(Kind.values()),
                        Set.copyOf(draft.items().stream().map(item -> item.proposal().kind()).toList()),
                        "the draft holds every proposal kind"),
                () -> assertEquals(List.of(promote.itemId(), move.itemId()), answer.leftOpen(),
                        "promote and move_to_watches are named as open"),
                () -> assertEquals(ReviewDraft.Disposition.keep(),
                        answer.draft().item(keep.itemId()).orElseThrow().disposition(),
                        "the keep proposal is decided as keep"),
                () -> assertEquals(ReviewDraft.Disposition.drop(drop.proposal().rationale()),
                        answer.draft().item(drop.itemId()).orElseThrow().disposition(),
                        "the drop proposal is decided as drop"),
                () -> assertEquals(promote, answer.draft().item(promote.itemId()).orElseThrow(),
                        "the promote item stays as it was"),
                () -> assertEquals(move, answer.draft().item(move.itemId()).orElseThrow(),
                        "the move_to_watches item stays as it was"),
                () -> assertEquals(at, answer.draft().updatedAt(), "the act stamps the draft's update"));
    }

    @Test
    @DisplayName("accept_remaining refuses a list that leaves one of the four out, and a changed proposal")
    void acceptRemainingStillBindsToTheWholeShownList() {
        var draft = fourKindsDraft();
        var promote = draft.items().get(1);
        var at = instant();
        var reviewed = Map.of(draft.items().get(0).itemId(), version(), draft.items().get(2).itemId(), version());
        var withoutPromote = draft.items().stream().filter(item -> !item.equals(promote)).toList();
        var changed = draft.withProposal(promote.itemId(), new Proposal(Kind.PROMOTE, text(51, 60)), at);
        var every = draft.items();

        var missing = assertThrows(IllegalArgumentException.class,
                () -> draft.acceptRemaining(withoutPromote, reviewed, at),
                "a list without the promote item is refused");
        var stale = assertThrows(IllegalArgumentException.class,
                () -> changed.acceptRemaining(every, reviewed, at),
                "a changed promote proposal refuses the act");

        assertAll("the refusals",
                () -> assertTrue(missing.getMessage().contains(promote.itemId()),
                        "the refusal names the item left out"),
                () -> assertTrue(stale.getMessage().contains(promote.itemId()),
                        "the refusal names the changed proposal's item"));
    }

    @Test
    @DisplayName("accept_remaining writes nothing where every item stays open, and names them all")
    void acceptRemainingWritesNothingWhereEveryItemStaysOpen() {
        var suffix = Generators.integers(1_000, 999_000).next();
        var draft = ReviewDraft.builder()
                .formatVersion(ReviewDraft.FORMAT_VERSION)
                .register(Register.FINDINGS)
                .items(List.of(Item.undecided("EI-" + suffix, new Proposal(Kind.PROMOTE, text(5, 50))),
                        Item.undecided("EI-" + (suffix + 1), new Proposal(Kind.MOVE_TO_WATCHES, text(5, 50)))))
                .updatedAt(instant())
                .build();
        var at = draft.updatedAt().plusSeconds(Generators.integers(1, 1_000).next());

        var answer = draft.acceptRemaining(draft.items(), Map.of(), at);

        assertAll("nothing is decided",
                () -> assertEquals(draft, answer.draft(), "the draft is the one before the act"),
                () -> assertEquals(draft.items().stream().map(Item::itemId).toList(), answer.leftOpen(),
                        "every item is named as left open"));
    }
}
