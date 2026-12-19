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
import org.jspecify.annotations.Nullable;

/**
 * Commits a review draft to the epic's ledger in one write under the epic lock (Model Work § The Review; R14): every
 * disposition is applied through {@link EpicRegisters} to the register store; a promoted item stages its queue row
 * through {@link EpicQueueStore} and its section through {@link EpicSpec} under the same checks as a decomposition
 * ({@link DecompositionChecks}, which includes {@link EpicStagingCheck} and the section parse) before the item becomes
 * {@code promoted} with its row; and the draft is cleared last.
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

    private static final String DUPLICATE_PLAN_ID = "duplicate_plan_id";
    private static final String SPEC_SECTION_IN_USE = "spec_section_in_use";
    private static final String UNREADABLE_QUEUE_ROW = "unreadable_queue_row";
    private static final String HIDDEN_CHARACTERS = "hidden_characters";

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
        this(ledgerDirectory, epicScope, lockManager, auditSink, clock, null, null);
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
        this(ledgerDirectory, epicScope, lockManager, auditSink, clock, machineTerminalReason, null);
    }

    /**
     * @param ledgerDirectory       the epic's ledger directory
     * @param epicScope             the epic's machine scope
     * @param lockManager           the lock manager of the runtime
     * @param auditSink             where the audit records of the writes are handed over
     * @param clock                 the clock of the commit's instants
     * @param machineTerminalReason the machine store's terminal reason, or {@code null} while the epic lives
     * @param hook                  a hook called after each write, or {@code null}
     */
    public ReviewCommit(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager, AuditSink auditSink,
            Clock clock, @Nullable String machineTerminalReason, @Nullable WriteHook hook) {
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
     * @return {@code act_not_available} when the epic has ended, empty while the review is offered
     */
    public static Optional<String> reviewRefusal(EpicHeader header, @Nullable String machineTerminalReason) {
        Objects.requireNonNull(header, "header");
        return EpicActGuard.offers(header, machineTerminalReason, EpicAct.REVIEW) ? Optional.empty()
                : Optional.of(EpicActGuard.ACT_NOT_AVAILABLE);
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
            var currentItem = itemOf(registerItems, item.itemId());
            if (existingRow.isPresent() && !promotionOwnsRow(currentItem, existingRow.get(), row)) {
                findings.add(new DecompositionChecks.Finding(row.planId(), DUPLICATE_PLAN_ID,
                        "a queue row of the plan id exists"));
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
            if (!EpicActGuard.offers(header, machineTerminalReason, EpicAct.REVIEW)) {
                throw new IllegalStateException(EpicActGuard.ACT_NOT_AVAILABLE);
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
                    writePromotion(item, disposition, now, draft.register());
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
            throw staleOrWrongRegister(item.itemId(), current, draft);
        }
        var desired = desired(draft.register(), current, disposition, now);
        if (sameRecord(current, desired)) {
            return;
        }
        if (current.updatedAt().isAfter(draft.updatedAt())) {
            throw new IllegalStateException(
                    "The register item changed since the review draft was saved: " + item.itemId());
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

    private static IllegalStateException staleOrWrongRegister(String itemId, EpicRegisterItem current,
            ReviewDraft draft) {
        return current.updatedAt().isAfter(draft.updatedAt())
                ? new IllegalStateException("The register item changed since the review draft was saved: " + itemId)
                : new IllegalStateException("The item is no longer in the reviewed register: " + itemId);
    }

    private void writePromotion(Item item, Disposition disposition, Instant now, Register reviewedRegister) {
        var row = Objects.requireNonNull(disposition.row(), "row");
        var sections = EpicSpec.read(specFile);
        var existingText = sections.get(row.specSection());
        if (existingText == null) {
            EpicSpec.writeSection(specFile, row.specSection(), row.sectionText());
            after(Step.SPEC_SECTION);
        } else if (!existingText.equals(canonicalSection(row.sectionText()))) {
            throw new IllegalStateException("The section conflicts with the promotion: " + row.specSection());
        }
        writeRegister(item, disposition, now, reviewedRegister);
        var existing = queue.read(row.planId());
        if (existing.isEmpty()) {
            queue.create(position -> queueRow(row, now));
            after(Step.QUEUE_ROW);
        } else if (!promotionOwnsRow(registerStore.item(item.itemId()).orElse(null), existing.get(), row)) {
            throw new IllegalStateException("The queue row conflicts with the promotion: " + row.planId());
        }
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
            if (disposition != null && !dispositionApplied(draft.register(), item.itemId(), disposition, now)) {
                return false;
            }
        }
        return true;
    }

    private boolean dispositionApplied(Register reviewedRegister, String itemId, Disposition disposition,
            Instant now) {
        var current = registerStore.item(itemId);
        if (current.isEmpty() || !registerMatches(reviewedRegister, current.get(), disposition)) {
            return false;
        }
        if (!sameRecord(current.get(), desired(reviewedRegister, current.get(), disposition, now))) {
            return false;
        }
        return disposition.kind() != Disposition.Kind.PROMOTE
                || promotionApplied(current.get(), Objects.requireNonNull(disposition.row(), "row"));
    }

    private static boolean registerMatches(Register reviewedRegister, EpicRegisterItem current,
            Disposition disposition) {
        return current.register() == reviewedRegister
                || disposition.kind() == Disposition.Kind.MOVE_TO_WATCHES && current.register() == Register.WATCHES;
    }

    private boolean promotionApplied(EpicRegisterItem current, DraftedRow row) {
        var existingRow = queue.read(row.planId());
        if (existingRow.isEmpty() || !promotionOwnsRow(current, existingRow.get(), row)) {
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
        var desired = desired(reviewedRegister, current, disposition, now);
        if (sameRecord(current, desired)) {
            return;
        }
        if (disposition.kind() == Disposition.Kind.MOVE_TO_WATCHES
                && current.register() == Register.WATCHES) {
            throw new IllegalStateException("The item is already a watch: " + item.itemId());
        }
        var result = switch (disposition.kind()) {
            case KEEP -> registers.keep(item.itemId(), now, auditSink);
            case DROP -> registers.drop(item.itemId(), disposition.reason(), now, auditSink);
            case EDIT -> registers.edit(item.itemId(), disposition.statement(), disposition.rules(), now, auditSink);
            case MOVE_TO_WATCHES -> registers.moveToWatches(item.itemId(), disposition.trigger(), now, auditSink);
            case PROMOTE -> registers.promote(item.itemId(), desired.promotedTo(), now, auditSink);
        };
        if (result instanceof EpicRegisters.Refused(var code, var reason, var characterClass)) {
            throw new IllegalStateException("The disposition is refused: " + code + "/" + reason
                    + (characterClass == null ? "" : "/" + characterClass));
        }
        after(Step.REGISTER_RECORD);
    }

    private static EpicRegisterItem desired(Register reviewedRegister, EpicRegisterItem current,
            Disposition disposition, Instant now) {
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
                && current.openedAt().equals(desired.openedAt());
    }

    private static Optional<EpicQueueRow> rowOf(List<EpicQueueRow> rows, String planId) {
        return rows.stream().filter(row -> row.planId().equals(planId)).findFirst();
    }

    private static @Nullable EpicRegisterItem itemOf(List<EpicRegisterItem> items, String itemId) {
        return items.stream().filter(item -> item.itemId().equals(itemId)).findFirst().orElse(null);
    }

    private static boolean promotionOwnsRow(@Nullable EpicRegisterItem current, EpicQueueRow existing, DraftedRow row) {
        return current != null && current.state() == State.PROMOTED && row.planId().equals(current.promotedTo())
                && sameStagedFields(existing, row);
    }

    private static boolean sameStagedFields(EpicQueueRow existing, DraftedRow row) {
        return Objects.equals(existing.workstreamId(), row.workstreamId())
                && existing.prerequisites().equals(row.prerequisites())
                && existing.declaredSurface().equals(row.declaredSurface())
                && existing.specSection().equals(row.specSection())
                && existing.doneWhen().equals(row.doneWhen());
    }

    private static EpicQueueRow queueRow(DraftedRow row, Instant now) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(row.planId())
                .ordinal("PLAN-" + row.planId())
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
