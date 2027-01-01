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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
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

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.DecompositionDraftStore;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeaderCodec;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRowCodec;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicSpec;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.workflow.task.PlanActRefusal;

/**
 * The agreement of a decomposition draft: writes the agreed intent and workstreams into the header in one
 * {@link EpicHeaderStore#update} write, then the new and amended rows through {@link EpicQueueStore}, the dropped
 * staged rows as retired, the staged sections into {@code spec.md}, and deletes the draft last (Model Work § The
 * Decomposition Is Reviewed; R14).
 * <p>
 * The order is crash-resumable: every step is idempotent, a row already equal to the draft's is read as written, and
 * the draft is the record deleted last, so a process stopped between two writes resumes the same commit to the same
 * ledger. A later run changes staged rows only: a row whose committed state is not {@code staged} is left untouched and
 * a draft that would change it is refused. The same intent and decomposition are written in the one header write; a run
 * with no intent keeps the committed intent, so a plan revision never changes it.
 * <p>
 * A draft row the operator accepted from a proposal of the epic's chat carries its {@code origin} to the committed
 * row (PM-WF-24): a new row is written with it, and an amended row takes it in place of the origin it had, because the
 * amendment is the change the chat led to; an amendment no chat led to keeps the row's origin.
 * <p>
 * A later run over an ended epic is refused by {@link EpicActGuard} before anything is drafted
 * ({@link #decomposeAgainRefusal}).
 *
 * @since 0.1
 */
public final class DecompositionCommit {

    private static final String DIFFERENT_ROW = "A different row exists for ";

    /** The writes of the commit, in their crash-resumable order. */
    public enum Step {
        /** The header document, with the intent, workstreams and lifecycle. */
        HEADER,
        /** The new and amended queue rows. */
        QUEUE_ROWS,
        /** The dropped staged rows retired. */
        DROPPED_ROWS,
        /** The staged sections into {@code spec.md}. */
        SECTIONS,
        /** The draft deletion last. */
        DRAFT_DELETE
    }

    /** A test hook called after each step, to inject a crash between two writes. */
    @FunctionalInterface
    public interface CrashHook {

        /**
         * @param step the step that just finished
         */
        void after(Step step);
    }

    /** The crash a {@link CrashHook} throws to stop the commit between two writes. */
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

    private final EpicHeaderStore headers;
    private final EpicQueueStore queue;
    private final DecompositionDraftStore drafts;
    private final Path specFile;
    private final LockManager lockManager;
    private final LockKey epicLock;
    private final Clock clock;
    private final @Nullable String machineTerminalReason;
    private final boolean projectReleased;
    private final @Nullable CrashHook hook;

    /**
     * @param ledgerDirectory       the epic's ledger directory, {@code epics/<epic_id>/} of the shared epic worktree
     * @param epicScope             the epic's machine scope, {@link JournalScope#epic}
     * @param lockManager           the lock manager of the runtime
     * @param auditSink             where the scope transaction hands its audit records
     * @param clock                 the clock of the commit's instants
     * @param machineTerminalReason the machine store's terminal reason, or {@code null} while the epic lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     */
    public DecompositionCommit(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager,
            AuditSink auditSink, Clock clock, @Nullable String machineTerminalReason, boolean projectReleased) {
        this(ledgerDirectory, epicScope, lockManager, auditSink, clock, machineTerminalReason, projectReleased, null);
    }

    /**
     * @param ledgerDirectory       the epic's ledger directory
     * @param epicScope             the epic's machine scope
     * @param lockManager           the lock manager of the runtime
     * @param auditSink             where the scope transaction hands its audit records
     * @param clock                 the clock of the commit's instants
     * @param machineTerminalReason the machine store's terminal reason, or {@code null} while the epic lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     * @param hook                  a hook called after each step, or {@code null}
     */
    @SuppressWarnings("java:S107") // the commit's runtime seams, the end facts and the optional hook stay explicit
    public DecompositionCommit(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager,
            AuditSink auditSink, Clock clock, @Nullable String machineTerminalReason, boolean projectReleased,
            @Nullable CrashHook hook) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        Objects.requireNonNull(epicScope, "epicScope");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.epicLock = epicScope.lockKey();
        this.headers = new EpicHeaderStore(ledgerDirectory, epicLock, lockManager);
        this.queue = new EpicQueueStore(ledgerDirectory, epicLock, lockManager);
        this.drafts = new DecompositionDraftStore(epicScope, lockManager, auditSink, clock);
        this.specFile = ledgerDirectory.resolve("spec.md");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.machineTerminalReason = machineTerminalReason;
        this.projectReleased = projectReleased;
        this.hook = hook;
    }

    /**
     * @param header the epic's header
     * @return whether the first decomposition is committed: the epic is past {@code decomposing} and carries an intent
     */
    public static boolean firstDecompositionCommitted(EpicHeader header) {
        Objects.requireNonNull(header, "header");
        return header.lifecycle() != EpicHeader.Lifecycle.DECOMPOSING && header.intent() != null;
    }

    /**
     * @param header                the epic's header
     * @param machineTerminalReason the machine store's terminal reason, or {@code null} while the epic lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     * @return the refusal code when the epic is ended or the project released, empty while it offers decompose again
     */
    public static Optional<String> decomposeAgainRefusal(EpicHeader header, @Nullable String machineTerminalReason,
            boolean projectReleased) {
        Objects.requireNonNull(header, "header");
        return EpicActGuard.refusal(header, machineTerminalReason, projectReleased, EpicAct.DECOMPOSE_AGAIN)
                .map(PlanActRefusal::wireName);
    }

    /**
     * Commits the agreed draft to the ledger and deletes the draft last. The whole commit runs under one epic lock
     * transaction. The revision the operator agreed to is {@code draft.revision()}; the draft is read from the store
     * itself, and a stored draft of another revision is refused {@link SettingsConflict} with nothing written and the
     * draft left as it is. A repeated commit whose draft is already deleted and whose ledger holds the agreed draft is
     * read as done.
     *
     * @param draft the agreed decomposition draft, naming the revision the operator agreed to
     * @param view  the workspace the declared surfaces resolve against
     * @return the header as written
     * @throws SettingsConflict     if the stored draft holds another revision than the agreed one
     * @throws IllegalStateException if a check fails, the draft is not ready, the epic is ended, a row is not staged or
     *                               no stored draft exists and the ledger does not hold the agreed draft
     * @throws StoreRefusal          if the header or a row is absent or unreadable
     */
    public EpicHeader commit(DecompositionDraft draft, WorkspaceView view) {
        Objects.requireNonNull(draft, "draft");
        Objects.requireNonNull(view, "view");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            drafts.recover(transaction);
            var stored = drafts.read();
            if (stored.isPresent() && stored.get().revision() != draft.revision()) {
                throw new SettingsConflict(drafts.store(), draft.revision(), stored.get().revision(), stored.get());
            }
            var current = headers.read().orElseThrow(() -> StoreRefusal.absent(headers.store(),
                    EpicHeader.FORMAT_VERSION));
            if (stored.isEmpty()) {
                if (!drafts.committedMatches(draft, ledgerWitness(current, draft)) || !allApplied(draft, current)) {
                    throw new IllegalStateException("No saved decomposition draft exists for the commit");
                }
                return current;
            }
            var agreed = stored.get();
            var checks = DecompositionChecks.check(agreed,
                    new DecompositionChecks.Context(epicLock.id(), current, queue.list().rows(), view));
            if (!checks.agreeOffered()) {
                throw new IllegalStateException(DecompositionSubmits.DECOMPOSITION_NOT_READY + ": "
                        + checks.findings());
            }
            validateRows(agreed);
            validateSections(agreed);
            var now = clock.instant();
            var written = writeHeader(agreed);
            after(Step.HEADER);
            writeRows(agreed, now);
            after(Step.QUEUE_ROWS);
            dropRows(agreed, now);
            PrerequisiteHolds.lift(queue, now);
            after(Step.DROPPED_ROWS);
            writeSections(agreed);
            after(Step.SECTIONS);
            drafts.delete(ledgerWitness(written, agreed));
            after(Step.DRAFT_DELETE);
            return written;
        }
    }

    private String ledgerWitness(EpicHeader header, DecompositionDraft draft) {
        var bytes = new ByteArrayOutputStream();
        bytes.writeBytes(EpicHeaderCodec.write(header));
        for (var planId : witnessPlanIds(draft)) {
            var row = queue.read(planId);
            if (row.isPresent()) {
                bytes.writeBytes(EpicQueueRowCodec.write(row.get()));
            } else {
                bytes.write(0);
            }
        }
        try {
            if (Files.exists(specFile)) {
                bytes.writeBytes(Files.readAllBytes(specFile));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The epic specification cannot be read for the commit witness: " + specFile, e);
        }
        return StoreDigest.of(bytes.toByteArray()).sha256();
    }

    private static List<String> witnessPlanIds(DecompositionDraft draft) {
        var planIds = new ArrayList<String>();
        for (var row : draft.rows()) {
            planIds.add(row.planId());
        }
        planIds.addAll(draft.dropped());
        return planIds;
    }

    private boolean allApplied(DecompositionDraft draft, EpicHeader current) {
        if (draft.rows().isEmpty() || !headerApplied(draft, current)) {
            return false;
        }
        for (var row : draft.rows()) {
            if (!rowApplied(row)) {
                return false;
            }
        }
        for (var planId : draft.dropped()) {
            if (!droppedApplied(planId)) {
                return false;
            }
        }
        return sectionsApplied(draft);
    }

    private static boolean headerApplied(DecompositionDraft draft, EpicHeader current) {
        var intent = draft.intent() != null ? draft.intent() : current.intent();
        if (intent == null || !intent.equals(current.intent())) {
            return false;
        }
        if (!mergedWorkstreams(current.workstreams(), draft.workstreams()).equals(current.workstreams())) {
            return false;
        }
        return current.lifecycle() == EpicHeader.Lifecycle.ACTIVE;
    }

    private boolean rowApplied(Row row) {
        var existing = queue.read(row.planId());
        if (existing.isEmpty()) {
            return false;
        }
        var committed = existing.get();
        if (committed.status() != EpicQueueRow.Status.STAGED || !sameFields(committed, row)) {
            return false;
        }
        return originApplied(row, committed);
    }

    private static boolean originApplied(Row row, EpicQueueRow committed) {
        if (row.replaces() == null) {
            return Objects.equals(committed.origin(), row.origin());
        }
        return row.origin() == null || Objects.equals(committed.origin(), row.origin());
    }

    private boolean droppedApplied(String planId) {
        var existing = queue.read(planId);
        return existing.isPresent() && existing.get().status() == EpicQueueRow.Status.RETIRED;
    }

    private boolean sectionsApplied(DecompositionDraft draft) {
        var sections = EpicSpec.read(specFile);
        for (var entry : draft.sections().entrySet()) {
            if (!canonicalSection(entry.getValue()).equals(sections.get(entry.getKey()))) {
                return false;
            }
        }
        return true;
    }

    private static String canonicalSection(String sectionText) {
        var lines = sectionText.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        var to = lines.length;
        while (to > 0 && lines[to - 1].isBlank()) {
            to--;
        }
        return String.join("\n", Arrays.copyOfRange(lines, 0, to));
    }

    private void validateRows(DecompositionDraft draft) {
        for (var row : draft.rows()) {
            validateRow(row);
        }
        for (var planId : draft.dropped()) {
            var existing = queue.read(planId);
            if (existing.isEmpty() || existing.get().status() != EpicQueueRow.Status.STAGED
                    && existing.get().status() != EpicQueueRow.Status.RETIRED) {
                throw new IllegalStateException("Only a staged row can be dropped: " + planId);
            }
        }
    }

    private void validateRow(Row row) {
        if (row.replaces() != null && !row.replaces().equals(row.planId())) {
            throw new IllegalArgumentException("A row may amend only its own plan id: " + row.planId());
        }
        var existing = queue.read(row.planId());
        if (existing.isPresent() && existing.get().status() != EpicQueueRow.Status.STAGED) {
            throw new IllegalStateException("Only a staged row can be changed: " + row.planId());
        }
        if (row.replaces() != null && existing.isEmpty()) {
            throw new IllegalStateException("A replaced row does not exist: " + row.planId());
        }
        if (row.replaces() == null && existing.isPresent() && differs(existing.get(), row)) {
            throw new IllegalStateException(DIFFERENT_ROW + row.planId());
        }
    }

    private EpicHeader writeHeader(DecompositionDraft draft) {
        return headers.update(current -> {
            var refusal = EpicActGuard.refusal(current, machineTerminalReason, projectReleased,
                    EpicAct.DECOMPOSE_AGAIN);
            if (refusal.isPresent()) {
                throw new IllegalStateException(refusal.get().wireName());
            }
            var intent = draft.intent() != null ? draft.intent() : current.intent();
            var workstreams = mergedWorkstreams(current.workstreams(), draft.workstreams());
            var lifecycle = current.lifecycle() == EpicHeader.Lifecycle.DECOMPOSING && !draft.rows().isEmpty()
                    ? EpicHeader.Lifecycle.ACTIVE : current.lifecycle();
            return current.withDecomposition(intent, workstreams, lifecycle);
        });
    }

    private static List<EpicHeader.Workstream> mergedWorkstreams(List<EpicHeader.Workstream> committed,
            List<EpicHeader.Workstream> proposed) {
        var merged = new LinkedHashMap<String, EpicHeader.Workstream>();
        for (var workstream : committed) {
            merged.put(workstream.workstreamId(), workstream);
        }
        for (var workstream : proposed) {
            merged.put(workstream.workstreamId(), workstream);
        }
        return List.copyOf(merged.values());
    }

    private void validateSections(DecompositionDraft draft) {
        var currentSections = EpicSpec.read(specFile);
        var draftAnchors = new HashSet<String>();
        for (var row : draft.rows()) {
            draftAnchors.add(row.specSection());
        }
        for (var section : draft.sections().entrySet()) {
            if (Objects.equals(section.getValue(), currentSections.get(section.getKey()))) {
                continue;
            }
            if (!draftAnchors.contains(section.getKey())) {
                throw new IllegalStateException("A changed section belongs to no staged row: " + section.getKey());
            }
            for (var row : queue.list().rows()) {
                if (row.specSection().equals(section.getKey())
                        && row.status() != EpicQueueRow.Status.STAGED) {
                    throw new IllegalStateException(
                            "A section of a non-staged row cannot change: " + section.getKey());
                }
            }
        }
    }

    private void writeRows(DecompositionDraft draft, Instant now) {
        for (var row : draft.rows()) {
            if (row.replaces() != null) {
                amend(row, now);
            } else {
                create(row, now);
            }
        }
    }

    private void create(Row row, Instant now) {
        var existing = queue.read(row.planId());
        if (existing.isPresent()) {
            if (existing.get().status() != EpicQueueRow.Status.STAGED) {
                throw new IllegalStateException("A non-staged row exists: " + row.planId());
            }
            if (differs(existing.get(), row)) {
                throw new IllegalStateException(DIFFERENT_ROW + row.planId());
            }
            return;
        }
        queue.create(position -> desiredNew(row, position, now));
    }

    private void amend(Row row, Instant now) {
        var existing = queue.read(row.planId()).orElseThrow(() -> StoreRefusal.absent(
                queueFile(row.planId()), EpicQueueRow.FORMAT_VERSION));
        if (existing.status() != EpicQueueRow.Status.STAGED) {
            throw new IllegalStateException("Only a staged row can be amended: " + row.planId());
        }
        var origin = row.origin() != null ? row.origin() : existing.origin();
        if (sameFields(existing, row) && Objects.equals(existing.origin(), origin)) {
            return;
        }
        var updated = new EpicQueueRow(existing.formatVersion(), existing.planId(), existing.ordinal(),
                existing.position(), row.workstreamId(), existing.status(), existing.held(), row.prerequisites(),
                row.declaredSurface(), row.specSection(), row.doneWhen(), existing.intake(), existing.followUp(),
                existing.disposition(), origin,
                existing.promotedFrom(), existing.stagedAt(), existing.startedAt(), now);
        queue.replace(updated);
    }

    private void dropRows(DecompositionDraft draft, Instant now) {
        for (var planId : draft.dropped()) {
            var existing = queue.read(planId).orElseThrow(() -> StoreRefusal.absent(
                    queueFile(planId), EpicQueueRow.FORMAT_VERSION));
            if (existing.status() == EpicQueueRow.Status.RETIRED) {
                continue;
            }
            if (existing.status() != EpicQueueRow.Status.STAGED) {
                throw new IllegalStateException("Only a staged row can be dropped: " + planId);
            }
            queue.replace(existing.withStatus(EpicQueueRow.Status.RETIRED, now));
        }
    }

    private void writeSections(DecompositionDraft draft) {
        var sections = new LinkedHashMap<>(EpicSpec.read(specFile));
        sections.putAll(draft.sections());
        EpicSpec.write(specFile, sections);
    }

    private EpicQueueRow desiredNew(Row row, int position, Instant now) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(row.planId())
                .ordinal("PLAN-" + row.planId())
                .position(position)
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
                .origin(row.origin())
                .stagedAt(now)
                .startedAt(null)
                .updatedAt(now)
                .build();
    }

    /** @return whether a staged row is another one than the draft's new row: its fields or its chat origin differ */
    private static boolean differs(EpicQueueRow existing, Row row) {
        return !sameFields(existing, row) || !Objects.equals(existing.origin(), row.origin());
    }

    private static boolean sameFields(EpicQueueRow existing, Row row) {
        return existing.planId().equals(row.planId())
                && Objects.equals(existing.workstreamId(), row.workstreamId())
                && existing.prerequisites().equals(row.prerequisites())
                && existing.declaredSurface().equals(row.declaredSurface())
                && existing.specSection().equals(row.specSection())
                && existing.doneWhen().equals(row.doneWhen());
    }

    private static Path queueFile(String planId) {
        return Path.of(planId + EpicQueueStore.FILE_SUFFIX);
    }

    private void after(Step step) {
        if (hook != null) {
            hook.after(step);
        }
    }
}
