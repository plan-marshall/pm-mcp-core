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

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterItemCodec;
import de.planmarshall.core.store.EpicRegisterStore;
import de.planmarshall.core.store.EpicSpec;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ReviewDraft;
import de.planmarshall.core.store.ReviewDraft.Disposition;
import de.planmarshall.core.store.ReviewDraft.DraftedRow;
import de.planmarshall.core.store.ReviewDraft.Item;
import de.planmarshall.core.store.ReviewDraftStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.text.LedgerTextCheck;
import de.planmarshall.workflow.task.PlanActRefusal;

/**
 * Commits a review draft to the epic's ledger in one write under the epic lock (Model Work § The Review; R14): every
 * disposition is applied through {@link EpicRegisters} to the register store; a promoted item stages its queue row
 * through {@link EpicQueueStore} and its section through {@link EpicSpec} under the same checks as a decomposition
 * ({@link DecompositionChecks}, which includes {@link EpicStagingCheck} and the section parse) before the item becomes
 * {@code promoted} with its row; and the draft is cleared last.
 * <p>
 * The row is written first and names the promotion that wrote it ({@code promoted_from}: the register item and the
 * draft's last write). A crash between the row and the register record is resumed by the commit itself: it recognises
 * its own row by that member and promotes the item. A row of the plan id another writer staged is a finding, so the
 * item is never left {@code promoted} without a row and never adopts foreign work (ADR workflow-epic).
 * <p>
 * Every decided item is compared with its own reviewed version ({@link Item#reviewedVersion()}), never with the draft's one
 * last write: a register item whose record changed since its disposition was taken refuses the commit, whatever
 * happened to the other items of the draft; an item that is already what its disposition asks for is written by no
 * commit and refuses none. A disposition the operator accepted in a chat carries the chat and the turn
 * to the register record ({@code disposition_origin}) and to a promoted row ({@code origin}; PM-WF-24).
 * <p>
 * A promotion whose row fails the checks stays a disposition the operator corrects: {@link #doneOffered} answers false
 * and the commit refuses before its first write. The review is refused on an ended epic through {@link EpicActGuard}
 * before a draft is opened ({@link #reviewRefusal}) or committed. The write order is idempotent, so a crash between
 * two writes resumes to the same ledger. Only dispositions are written; a model's proposal without its operator accept
 * stays in the draft and reaches no register record.
 *
 * @since 0.1
 */
public final class ReviewCommit {

    /** The refusal of a commit whose promotion fails a decomposition check. */
    public static final String NOT_READY = "review_not_ready";

    private static final String CHANGED_SINCE_REVIEWED =
            "The register item changed since its disposition was reviewed: ";
    private static final String DUPLICATE_PLAN_ID = "duplicate_plan_id";
    private static final String SPEC_SECTION_IN_USE = "spec_section_in_use";
    /** A change of the epic's rows while one of them cannot be read, so the checks would not see it. */
    public static final String UNREADABLE_QUEUE_ROW = "unreadable_queue_row";
    private static final String ORDINAL_PREFIX = "PLAN-";

    /** The writes of the commit, in their crash-resumable order. */
    public enum Step {
        /** A promoted row written through {@code EpicQueueStore}. */
        QUEUE_ROW,
        /** A promoted section written through {@code EpicSpec}. */
        SPEC_SECTION,
        /** A disposition's register record appended through {@code EpicRegisterStore}. */
        REGISTER_RECORD,
        /** The draft deletion last. */
        DRAFT_DELETE
    }

    /** A test hook called after each write, to inject a crash between two writes. */
    @FunctionalInterface
    public interface WriteHook {

        /**
         * @param step the step that just finished
         */
        void after(Step step);
    }

    /** The crash a {@link WriteHook} throws to stop the commit between two writes. */
    public static final class CommitCrash extends RuntimeException {

        private final Step step;

        /**
         * @param step the step after which the crash was injected
         */
        public CommitCrash(Step step) {
            super("crash after " + step);
            this.step = Objects.requireNonNull(step, "step");
        }

        /** @return the step after which the crash was injected */
        public Step step() {
            return step;
        }
    }

    private final Path ledgerDirectory;
    private final LockKey epicLock;
    private final String epicId;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;
    private final @Nullable String machineTerminalReason;
    private final boolean projectReleased;
    private final @Nullable WriteHook hook;
    private final EpicHeaderStore headers;
    private final EpicQueueStore queue;
    private final EpicRegisterStore registerStore;
    private final EpicRegisters registers;
    private final ReviewDraftStore drafts;
    private final Path specFile;

    /**
     * @param ledgerDirectory the epic's ledger directory, {@code epics/<epic_id>/} of the shared epic worktree
     * @param epicScope       the epic's machine scope, {@link JournalScope#epic}
     * @param lockManager     the lock manager of the runtime
     * @param auditSink       where the audit records of the writes are handed over
     * @param clock           the clock of the commit's instants
     */
    public ReviewCommit(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager, AuditSink auditSink,
            Clock clock) {
        this(ledgerDirectory, epicScope, lockManager, auditSink, clock, null, false, null);
    }

    /**
     * @param ledgerDirectory       the epic's ledger directory
     * @param epicScope             the epic's machine scope
     * @param lockManager           the lock manager of the runtime
     * @param auditSink             where the audit records of the writes are handed over
     * @param clock                 the clock of the commit's instants
     * @param machineTerminalReason the machine store's terminal reason, or {@code null} while the epic lives
     */
    public ReviewCommit(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager, AuditSink auditSink,
            Clock clock, @Nullable String machineTerminalReason) {
        this(ledgerDirectory, epicScope, lockManager, auditSink, clock, machineTerminalReason, false, null);
    }

    /**
     * @param ledgerDirectory       the epic's ledger directory
     * @param epicScope             the epic's machine scope
     * @param lockManager           the lock manager of the runtime
     * @param auditSink             where the audit records of the writes are handed over
     * @param clock                 the clock of the commit's instants
     * @param machineTerminalReason the machine store's terminal reason, or {@code null} while the epic lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     */
    public ReviewCommit(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager, AuditSink auditSink,
            Clock clock, @Nullable String machineTerminalReason, boolean projectReleased) {
        this(ledgerDirectory, epicScope, lockManager, auditSink, clock, machineTerminalReason, projectReleased, null);
    }

    /**
     * @param ledgerDirectory       the epic's ledger directory
     * @param epicScope             the epic's machine scope
     * @param lockManager           the lock manager of the runtime
     * @param auditSink             where the audit records of the writes are handed over
     * @param clock                 the clock of the commit's instants
     * @param machineTerminalReason the machine store's terminal reason, or {@code null} while the epic lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     * @param hook                  a hook called after each write, or {@code null}
     */
    @SuppressWarnings("java:S107") // the commit's runtime seams, the end facts and the optional hook stay explicit
    public ReviewCommit(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager, AuditSink auditSink,
            Clock clock, @Nullable String machineTerminalReason, boolean projectReleased, @Nullable WriteHook hook) {
        this.ledgerDirectory = Objects.requireNonNull(ledgerDirectory, "ledgerDirectory").toAbsolutePath().normalize();
        Objects.requireNonNull(epicScope, "epicScope");
        if (epicScope.type() != JournalScopeType.EPIC) {
            throw new IllegalArgumentException(
                    "The review commit is guarded by an epic scope: " + epicScope.pathBase());
        }
        this.epicId = Objects.requireNonNull(epicScope.scopeId(), "epicScope.scopeId");
        this.epicLock = epicScope.lockKey();
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.machineTerminalReason = machineTerminalReason;
        this.projectReleased = projectReleased;
        this.hook = hook;
        this.headers = new EpicHeaderStore(this.ledgerDirectory, epicLock, lockManager);
        this.queue = new EpicQueueStore(this.ledgerDirectory, epicLock, lockManager);
        this.registerStore = new EpicRegisterStore(this.ledgerDirectory, epicLock, lockManager);
        this.registers = new EpicRegisters(registerStore, epicId, lockManager, epicLock);
        this.drafts = new ReviewDraftStore(epicScope, lockManager, auditSink, clock);
        this.specFile = this.ledgerDirectory.resolve("spec.md");
    }

    /**
     * The guard before a review draft is opened or committed (Model Work § An Epic's Actions; B-1).
     *
     * @param header                the epic's header
     * @param machineTerminalReason the machine store's terminal reason, or {@code null} while the epic lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     * @return {@code epic_ended} or {@code project_released} when the act is refused, empty while the review is offered
     */
    public static Optional<String> reviewRefusal(EpicHeader header, @Nullable String machineTerminalReason,
            boolean projectReleased) {
        Objects.requireNonNull(header, "header");
        return EpicActGuard.refusal(header, machineTerminalReason, projectReleased, EpicAct.REVIEW)
                .map(PlanActRefusal::wireName);
    }

    /**
     * Runs the decomposition checks over the draft's promotions: the surface staging check against the epic's rows and
     * the section parse, with the duplicate plan id and section anchor collisions guarded.
     *
     * @param draft the review draft
     * @param view  the workspace the declared surfaces resolve against
     * @return the findings, empty when every promotion passes
     */
    @SuppressWarnings("java:S3776") // the promotion checks run in one pass over the promoted items, by design
    public List<DecompositionChecks.Finding> promotionFindings(ReviewDraft draft, WorkspaceView view) {
        Objects.requireNonNull(draft, "draft");
        Objects.requireNonNull(view, "view");
        var promoted = new ArrayList<Item>();
        for (var item : draft.items()) {
            if (item.disposition() != null && item.disposition().kind() == Disposition.Kind.PROMOTE) {
                promoted.add(item);
            }
        }
        if (promoted.isEmpty()) {
            return List.of();
        }
        var header = headers.read().orElse(null);
        var listing = queue.list();
        var committed = listing.rows();
        var existingSections = EpicSpec.read(specFile);
        var registerItems = registerStore.current().items();
        var findings = new ArrayList<DecompositionChecks.Finding>();
        var seenPlans = new HashSet<String>();
        var seenAnchors = new HashSet<String>();
        var repeatedPlan = false;
        for (var item : promoted) {
            var row = item.disposition().row();
            if (!seenPlans.add(row.planId())) {
                findings.add(new DecompositionChecks.Finding(row.planId(), DUPLICATE_PLAN_ID,
                        "the promotion repeats the plan id"));
                repeatedPlan = true;
            }
            var existingRow = rowOf(committed, row.planId());
            if (existingRow.isPresent() && !promotionOwnsRow(existingRow.get(), row, item)) {
                findings.add(new DecompositionChecks.Finding(row.planId(), DUPLICATE_PLAN_ID,
                        "a queue row of the plan id was staged by another writer"));
            } else if (existingRow.isPresent() && !resumable(existingRow.get(), registerItems.stream()
                    .filter(other -> other.itemId().equals(item.itemId())).findFirst().orElse(null))) {
                findings.add(new DecompositionChecks.Finding(row.planId(), DUPLICATE_PLAN_ID,
                        "the promotion's queue row was closed before the item was promoted"));
            }
            if (registerItems.stream().anyMatch(other -> !other.itemId().equals(item.itemId())
                    && row.planId().equals(other.promotedTo()))) {
                findings.add(new DecompositionChecks.Finding(row.planId(), DUPLICATE_PLAN_ID,
                        "another item is promoted to the plan id"));
            }
            if (!seenAnchors.add(row.specSection())) {
                findings.add(new DecompositionChecks.Finding(row.planId(), SPEC_SECTION_IN_USE,
                        row.specSection()));
            }
            var existingText = existingSections.get(row.specSection());
            if (existingText != null && !existingText.equals(canonicalSection(row.sectionText()))) {
                findings.add(new DecompositionChecks.Finding(row.planId(), SPEC_SECTION_IN_USE,
                        row.specSection()));
            }
            for (var other : committed) {
                if (!other.planId().equals(row.planId()) && other.specSection().equals(row.specSection())) {
                    findings.add(new DecompositionChecks.Finding(row.planId(), SPEC_SECTION_IN_USE,
                            row.specSection()));
                    break;
                }
            }
            for (var unreadable : listing.unreadable()) {
                findings.add(new DecompositionChecks.Finding(row.planId(), UNREADABLE_QUEUE_ROW,
                        unreadable.toString()));
            }
        }
        if (repeatedPlan) {
            return List.copyOf(findings);
        }
        var rows = new ArrayList<DecompositionDraft.Row>();
        var sections = new LinkedHashMap<String, String>();
        for (var item : promoted) {
            var row = item.disposition().row();
            rows.add(DecompositionDraft.Row.builder()
                    .planId(row.planId())
                    .workstreamId(row.workstreamId())
                    .prerequisites(row.prerequisites())
                    .declaredSurface(row.declaredSurface())
                    .specSection(row.specSection())
                    .doneWhen(row.doneWhen())
                    .editedByOperator(false)
                    .build());
            sections.putIfAbsent(row.specSection(), row.sectionText());
        }
        var synthetic = DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION)
                .run(DecompositionDraft.Run.FIRST)
                .instruction(null)
                .intent(null)
                .rows(rows)
                .sections(sections)
                .workstreams(List.of())
                .dropped(List.of())
                .operatorDropped(List.of())
                .updatedAt(draft.updatedAt())
                .build();
        var context = DecompositionChecks.Context.builder()
                .epicId(epicId)
                .header(header)
                .committedRows(committed)
                .view(view)
                .build();
        findings.addAll(DecompositionChecks.check(synthetic, context).findings());
        return List.copyOf(findings);
    }

    /**
     * @param draft the review draft
     * @param view  the workspace the declared surfaces resolve against
     * @return whether {@code done} is offered: every promotion passes the checks
     */
    public boolean doneOffered(ReviewDraft draft, WorkspaceView view) {
        return promotionFindings(draft, view).isEmpty();
    }

    /**
     * Commits the draft's dispositions to the ledger in one transaction under the epic lock, clearing the draft last.
     * Refuses an ended epic, a draft whose promotion fails the decomposition checks, and an unknown item before the
     * first write.
     *
     * @param draft the review draft
     * @param view  the workspace the declared surfaces resolve against
     * @throws IllegalArgumentException if a disposition's free text carries a hidden character
     * @throws IllegalStateException    if the epic has ended, a promotion fails, an item is unknown, or a disposition
     *                                  is refused
     * @throws StoreRefusal             if the epic header cannot be read
     */
    public void commit(ReviewDraft draft, WorkspaceView view) {
        Objects.requireNonNull(draft, "draft");
        Objects.requireNonNull(view, "view");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            drafts.recover(transaction);
            var header = headers.read().orElseThrow(() -> StoreRefusal.absent(headers.store(),
                    EpicHeader.FORMAT_VERSION));
            var refusal = EpicActGuard.refusal(header, machineTerminalReason, projectReleased, EpicAct.REVIEW);
            if (refusal.isPresent()) {
                throw new IllegalStateException(refusal.get().wireName());
            }
            var findings = promotionFindings(draft, view);
            if (!findings.isEmpty()) {
                throw new IllegalStateException(NOT_READY + ": " + findings);
            }
            requireNoHiddenCharacters(draft);
            var now = clock.instant();
            requireStoredDraftMatches(draft, now);
            validateDispositions(draft, now);
            for (var item : draft.items()) {
                var disposition = item.disposition();
                if (disposition == null) {
                    continue;
                }
                if (disposition.kind() == Disposition.Kind.PROMOTE) {
                    writePromotion(item, disposition, now, draft);
                } else {
                    writeRegister(item, disposition, now, draft.register());
                }
            }
            drafts.delete();
            after(Step.DRAFT_DELETE);
        }
    }

    private void validateDispositions(ReviewDraft draft, Instant now) {
        for (var item : draft.items()) {
            var disposition = item.disposition();
            if (disposition != null) {
                validateDisposition(draft, item, disposition, now);
            }
        }
    }

    private void validateDisposition(ReviewDraft draft, Item item, Disposition disposition, Instant now) {
        var current = registerStore.item(item.itemId()).orElseThrow(() ->
                new IllegalStateException("The review names an unknown register item: " + item.itemId()));
        if (disposition.kind() != Disposition.Kind.MOVE_TO_WATCHES
                && current.register() != draft.register()) {
            throw staleOrWrongRegister(item, current);
        }
        var desired = desired(draft.register(), current, item, now);
        if (sameRecord(current, desired)) {
            return;
        }
        if (changedSinceReviewed(current, item)) {
            throw new IllegalStateException(CHANGED_SINCE_REVIEWED + item.itemId());
        }
        if (disposition.kind() == Disposition.Kind.MOVE_TO_WATCHES
                && current.register() == Register.WATCHES) {
            throw new IllegalStateException("The item is already a watch: " + item.itemId());
        }
        if (current.register() != draft.register()) {
            throw new IllegalStateException(
                    "The item is no longer in the reviewed register: " + item.itemId());
        }
    }

    private static IllegalStateException staleOrWrongRegister(Item item, EpicRegisterItem current) {
        return changedSinceReviewed(current, item)
                ? new IllegalStateException(CHANGED_SINCE_REVIEWED + item.itemId())
                : new IllegalStateException("The item is no longer in the reviewed register: " + item.itemId());
    }

    /**
     * @return whether the register record is another one than the disposition was taken against: its version is not
     *         the item's own reviewed version, whatever the draft's last write is and also for an edit in the instant
     *         of the reviewed record's write
     */
    private static boolean changedSinceReviewed(EpicRegisterItem current, Item item) {
        return !EpicRegisterItemCodec.version(current).equals(item.reviewedVersion());
    }

    private void writePromotion(Item item, Disposition disposition, Instant now, ReviewDraft draft) {
        var row = Objects.requireNonNull(disposition.row(), "row");
        var sections = EpicSpec.read(specFile);
        var existingText = sections.get(row.specSection());
        if (existingText == null) {
            EpicSpec.writeSection(specFile, row.specSection(), row.sectionText());
            after(Step.SPEC_SECTION);
        } else if (!existingText.equals(canonicalSection(row.sectionText()))) {
            throw new IllegalStateException("The section conflicts with the promotion: " + row.specSection());
        }
        var existing = queue.read(row.planId());
        if (existing.isEmpty()) {
            queue.create(position -> queueRow(row, now, item, draft));
            after(Step.QUEUE_ROW);
        } else if (!promotionOwnsRow(existing.get(), row, item)
                || !resumable(existing.get(), registerStore.item(item.itemId()).orElse(null))) {
            throw new IllegalStateException("The queue row conflicts with the promotion: " + row.planId());
        }
        writeRegister(item, disposition, now, draft.register());
    }

    private void requireStoredDraftMatches(ReviewDraft draft, Instant now) {
        var stored = drafts.read();
        if (stored.isPresent()) {
            if (!stored.get().equals(draft)) {
                throw new IllegalStateException("The saved review draft differs from the committed draft");
            }
            return;
        }
        if (!allDispositionsApplied(draft, now)) {
            throw new IllegalStateException("No saved review draft exists for the commit");
        }
    }

    private boolean allDispositionsApplied(ReviewDraft draft, Instant now) {
        for (var item : draft.items()) {
            var disposition = item.disposition();
            if (disposition != null && !dispositionApplied(draft, item, disposition, now)) {
                return false;
            }
        }
        return true;
    }

    private boolean dispositionApplied(ReviewDraft draft, Item item, Disposition disposition, Instant now) {
        var current = registerStore.item(item.itemId());
        if (current.isEmpty() || !registerMatches(draft.register(), current.get(), disposition)) {
            return false;
        }
        if (!sameRecord(current.get(), desired(draft.register(), current.get(), item, now))) {
            return false;
        }
        return disposition.kind() != Disposition.Kind.PROMOTE
                || promotionApplied(Objects.requireNonNull(disposition.row(), "row"), item);
    }

    private static boolean registerMatches(Register reviewedRegister, EpicRegisterItem current,
            Disposition disposition) {
        return current.register() == reviewedRegister
                || disposition.kind() == Disposition.Kind.MOVE_TO_WATCHES && current.register() == Register.WATCHES;
    }

    private boolean promotionApplied(DraftedRow row, Item item) {
        var existingRow = queue.read(row.planId());
        if (existingRow.isEmpty() || !promotionOwnsRow(existingRow.get(), row, item)) {
            return false;
        }
        var section = EpicSpec.read(specFile).get(row.specSection());
        return section != null && section.equals(canonicalSection(row.sectionText()));
    }

    private static String canonicalSection(String sectionText) {
        var lines = sectionText.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        var to = lines.length;
        while (to > 0 && lines[to - 1].isBlank()) {
            to--;
        }
        return String.join("\n", Arrays.copyOfRange(lines, 0, to));
    }

    private void writeRegister(Item item, Disposition disposition, Instant now, Register reviewedRegister) {
        var current = registerStore.item(item.itemId()).orElseThrow(() ->
                new IllegalStateException("The review names an unknown register item: " + item.itemId()));
        var desired = desired(reviewedRegister, current, item, now);
        if (sameRecord(current, desired)) {
            return;
        }
        if (disposition.kind() == Disposition.Kind.MOVE_TO_WATCHES
                && current.register() == Register.WATCHES) {
            throw new IllegalStateException("The item is already a watch: " + item.itemId());
        }
        var disposed = registers.dispositionsFrom(item.origin());
        var result = switch (disposition.kind()) {
            case KEEP -> disposed.keep(item.itemId(), now, auditSink);
            case DROP -> disposed.drop(item.itemId(), disposition.reason(), now, auditSink);
            case EDIT -> disposed.edit(item.itemId(), disposition.statement(), disposition.rules(), now, auditSink);
            case MOVE_TO_WATCHES -> disposed.moveToWatches(item.itemId(), disposition.trigger(), now, auditSink);
            case PROMOTE -> disposed.promote(item.itemId(), desired.promotedTo(), now, auditSink);
        };
        if (result instanceof EpicRegisters.Refused(var code, var reason, var characterClass)) {
            throw new IllegalStateException("The disposition is refused: " + code + "/" + reason
                    + (characterClass == null ? "" : "/" + characterClass));
        }
        after(Step.REGISTER_RECORD);
    }

    private static EpicRegisterItem desired(Register reviewedRegister, EpicRegisterItem current, Item item,
            Instant now) {
        var disposition = Objects.requireNonNull(item.disposition(), "disposition");
        var targetRegister = disposition.kind() == Disposition.Kind.MOVE_TO_WATCHES ? Register.WATCHES
                : reviewedRegister;
        var builder = EpicRegisterItem.builder()
                .formatVersion(current.formatVersion())
                .itemId(current.itemId())
                .register(targetRegister)
                .statement(current.statement())
                .rules(current.rules())
                .origin(current.origin())
                .state(current.state())
                .dropReason(current.dropReason())
                .trigger(current.trigger())
                .promotedTo(current.promotedTo())
                .dispositionOrigin(item.origin())
                .openedAt(current.openedAt())
                .updatedAt(now);
        return switch (disposition.kind()) {
            case KEEP -> builder.state(State.KEPT).dropReason(null).promotedTo(null).build();
            case DROP -> builder.state(State.DROPPED).dropReason(disposition.reason()).promotedTo(null).build();
            case EDIT -> builder.state(State.KEPT).dropReason(null).promotedTo(null)
                    .statement(disposition.statement()).rules(disposition.rules()).build();
            case MOVE_TO_WATCHES -> builder.trigger(disposition.trigger())
                    .state(State.KEPT).dropReason(null).promotedTo(null).build();
            case PROMOTE -> builder.state(State.PROMOTED).promotedTo(disposition.row().planId())
                    .dropReason(null).build();
        };
    }

    private static boolean sameRecord(EpicRegisterItem current, EpicRegisterItem desired) {
        return current.register() == desired.register()
                && current.statement().equals(desired.statement())
                && current.rules().equals(desired.rules())
                && current.origin().equals(desired.origin())
                && current.state() == desired.state()
                && Objects.equals(current.dropReason(), desired.dropReason())
                && Objects.equals(current.trigger(), desired.trigger())
                && Objects.equals(current.promotedTo(), desired.promotedTo())
                && Objects.equals(current.dispositionOrigin(), desired.dispositionOrigin())
                && current.openedAt().equals(desired.openedAt());
    }

    private static Optional<EpicQueueRow> rowOf(List<EpicQueueRow> rows, String planId) {
        return rows.stream().filter(row -> row.planId().equals(planId)).findFirst();
    }

    /**
     * @return whether a promotion of this item wrote the row as this commit would write it: the row names the item,
     *         and its staged members and its chat origin are the drafted ones. A later write of the draft for another
     *         item changes none of them, so the resume keeps its row; a row another writer staged for the plan id
     *         names no item, and one this item's promotion wrote with other content or another origin is not the
     *         row this draft asks for.
     */
    private static boolean promotionOwnsRow(EpicQueueRow existing, DraftedRow row, Item item) {
        var promotedFrom = existing.promotedFrom();
        return promotedFrom != null && promotedFrom.itemId().equals(item.itemId())
                && sameStagedFields(existing, row) && Objects.equals(existing.origin(), item.origin());
    }

    /**
     * @return whether the promotion may still be finished on its row: the register item is promoted to it already,
     *         or the row was not closed unshipped in between. A row retired or cancelled while its register item
     *         was still unpromoted stopped the promotion; the resume does not promote to a plan that will not run.
     */
    private static boolean resumable(EpicQueueRow existing, @Nullable EpicRegisterItem current) {
        var promoted = current != null && current.state() == State.PROMOTED
                && existing.planId().equals(current.promotedTo());
        return promoted || existing.status().partition() != EpicQueueRow.Partition.TERMINAL_CLOSED_UNSHIPPED;
    }

    private static boolean sameStagedFields(EpicQueueRow existing, DraftedRow row) {
        return Objects.equals(existing.workstreamId(), row.workstreamId())
                && existing.prerequisites().equals(row.prerequisites())
                && existing.declaredSurface().equals(row.declaredSurface())
                && existing.specSection().equals(row.specSection())
                && existing.doneWhen().equals(row.doneWhen());
    }

    private static EpicQueueRow queueRow(DraftedRow row, Instant now, Item item, ReviewDraft draft) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(row.planId())
                .ordinal(ORDINAL_PREFIX + row.planId())
                .position(0)
                .workstreamId(row.workstreamId())
                .status(EpicQueueRow.Status.STAGED)
                .held(null)
                .prerequisites(row.prerequisites())
                .declaredSurface(row.declaredSurface())
                .specSection(row.specSection())
                .doneWhen(row.doneWhen())
                .intake(null)
                .followUp(null)
                .disposition(null)
                .origin(item.origin())
                .promotedFrom(new EpicQueueRow.PromotedFrom(item.itemId(), draft.updatedAt()))
                .stagedAt(now)
                .startedAt(null)
                .updatedAt(now)
                .build();
    }

    @SuppressWarnings("java:S3776") // one hidden-character check per free text of the disposition, by design
    private static void requireNoHiddenCharacters(ReviewDraft draft) {
        for (var item : draft.items()) {
            var disposition = item.disposition();
            if (disposition == null) {
                continue;
            }
            checkHidden("reason", disposition.reason());
            checkHidden("statement", disposition.statement());
            if (disposition.rules() != null) {
                for (var rule : disposition.rules()) {
                    checkHidden("rules", rule);
                }
            }
            if (disposition.row() != null) {
                var row = disposition.row();
                checkHidden("done_when", row.doneWhen());
                checkHidden("section_text", row.sectionText());
                for (var path : row.declaredSurface().paths()) {
                    checkHidden("declared_surface.paths", path);
                }
                for (var module : row.declaredSurface().modules()) {
                    checkHidden("declared_surface.modules", module);
                }
            }
            if (disposition.trigger() != null) {
                for (var path : disposition.trigger().paths()) {
                    checkHidden("trigger.paths", path);
                }
            }
        }
    }

    private static void checkHidden(String field, @Nullable String value) {
        if (value != null) {
            LedgerTextCheck.requireClean(field, value);
        }
    }

    private void after(Step step) {
        if (hook != null) {
            hook.after(step);
        }
    }

    /**
     * @return the ledger directory of the commit
     */
    public Path ledgerDirectory() {
        return ledgerDirectory;
    }
}
