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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EpicArchiveLandingPort;
import de.planmarshall.core.spi.EpicLedgerResolverPort;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * {@code epic.archive-ledger} (Model Work § Epic Workflow; Filesystem Layout § Epic Archive): moves the epic's ledger
 * directory from the active to the archived directory the resolver port answers, and sets the header terminal with its
 * terminal reason and archive flag through {@link EpicHeader#terminated}.
 * <p>
 * The header write and the move are one resumable protocol: a crash between them leaves the terminal header in the
 * active ledger, which the next run moves; a crash after the move leaves the archived ledger, which the next run answers
 * as already archived without writing again. The dated suffix is never parsed for identity. The epic-scope machine
 * status turns terminal only when the archive landed ({@link #settleTerminal}), never on the move alone.
 *
 * @since 0.1
 */
public final class EpicArchiveLedger {

    /**
     * A step of the protocol that the tests stop at to inject a crash.
     *
     * @since 0.1
     */
    public enum Step {
        /** The header is terminal and the ledger still active. */
        AFTER_HEADER_WRITE,
        /** The ledger directory moved and the header travelled with it. */
        AFTER_MOVE
    }

    /**
     * Called after each protocol step. The tests stop a run there by throwing; production passes {@link #NONE}.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Hook {

        /** The hook that does nothing. */
        Hook NONE = step -> {
            // production: no boundary is observed
        };

        /**
         * @param step the step that just completed
         */
        void after(Step step);
    }

    /** The refusal when an archived ledger already exists at the target. */
    public static final String ARCHIVE_TARGET_EXISTS = "archive_target_exists";

    private static final String LEDGER_ABSENT = "ledger_absent";
    private static final String HEADER_ABSENT = "header_absent";
    private static final String ALREADY_TERMINAL = "already_terminal";
    private static final String HEADER_ARGUMENT = "header";
    private static final String TOMBSTONE = "deleted.json";

    private final Path base;
    private final String projectId;
    private final String epicId;
    private final LockManager locks;
    private final EpicLedgerResolverPort resolver;
    private final AuditSink audit;
    private final Clock clock;

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @param epicId    the epic whose ledger is archived
     * @param locks     the lock manager of the runtime
     * @param resolver  the resolver of the active and archived ledger directories
     * @param audit     the audit sink of the epic-scope status transaction
     * @param clock     the clock of the transaction ids
     */
    public EpicArchiveLedger(Path base, String projectId, String epicId, LockManager locks,
            EpicLedgerResolverPort resolver, AuditSink audit, Clock clock) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.epicId = Objects.requireNonNull(epicId, "epicId");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.resolver = Objects.requireNonNull(resolver, "resolver");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Whether the move an archive ends with has been made. An epic whose active ledger stands has not been moved, and
     * that is told without a look into the archive: the headers of the other archived epics are not read then, so a
     * damaged one of them does not fail the answer.
     *
     * @return whether the ledger of the epic stands in the archive and no longer in its active place
     * @throws IllegalStateException if the active ledger is gone and an archived header could not be read, so the
     *                               answer is indeterminate
     */
    public boolean isArchived() {
        return !Files.isDirectory(resolver.ledgerDirectory(epicId))
                && resolver.existingArchivedDirectory(epicId).filter(Files::isDirectory).isPresent();
    }

    /**
     * @return the active ledger's header, empty when it is absent
     */
    public Optional<EpicHeader> readHeader() {
        var active = resolver.ledgerDirectory(epicId);
        return headerStore(active).read();
    }

    /**
     * Runs the archive protocol with its terminal reason {@code completed} or {@code cancelled}.
     *
     * @param terminalReason the terminal reason written into the header
     * @param at             when the archive ran
     * @return the moved archive, the already archived directory, or the refusal
     */
    public Result archive(TerminalReason terminalReason, Instant at) {
        return archive(terminalReason, at, Hook.NONE);
    }

    /** The archive protocol with its crash-injection seam, which the crash tests stop at. */
    Result archive(TerminalReason terminalReason, Instant at, Hook hook) {
        Objects.requireNonNull(terminalReason, "terminalReason");
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(hook, "hook");
        var active = resolver.ledgerDirectory(epicId);
        if (!Files.exists(active)) {
            return resolver.existingArchivedDirectory(epicId).<Result>map(AlreadyArchived::new)
                    .orElseGet(() -> new Refused(LEDGER_ABSENT));
        }
        var store = headerStore(active);
        var existing = store.read().orElse(null);
        if (existing == null) {
            return new Refused(HEADER_ABSENT);
        }
        final Prepared prepared;
        try {
            prepared = prepare(store, existing, terminalReason, at);
            hook.after(Step.AFTER_HEADER_WRITE);
            moveUnderLock(active, prepared.archived());
        } catch (RefusalSignal refusal) {
            return new Refused(refusal.reason);
        }
        hook.after(Step.AFTER_MOVE);
        return new Archived(prepared.archived(), prepared.header());
    }

    private Prepared prepare(EpicHeaderStore store, EpicHeader existing, TerminalReason terminalReason, Instant at) {
        if (existing.lifecycle() == EpicHeader.Lifecycle.TERMINAL
                && existing.terminalReason() == terminalReason && existing.archivedAt() != null) {
            var archived = resolver.archivedDirectory(epicId, existing.archivedAt());
            if (Files.exists(archived)) {
                throw new RefusalSignal(ARCHIVE_TARGET_EXISTS);
            }
            return new Prepared(archived, existing);
        }
        final var archivedRef = new AtomicReference<Path>();
        var updated = store.update(current -> updateTerminal(current, terminalReason, at, archivedRef));
        return new Prepared(archivedRef.get(), updated);
    }

    private EpicHeader updateTerminal(EpicHeader current, TerminalReason terminalReason, Instant at,
            AtomicReference<Path> archivedRef) {
        var terminal = current.lifecycle() == EpicHeader.Lifecycle.TERMINAL;
        if (terminal && current.terminalReason() != terminalReason) {
            throw new RefusalSignal(ALREADY_TERMINAL);
        }
        var effectiveAt = current.archivedAt() != null ? current.archivedAt() : at;
        var target = resolver.archivedDirectory(epicId, effectiveAt);
        if (Files.exists(target)) {
            throw new RefusalSignal(ARCHIVE_TARGET_EXISTS);
        }
        archivedRef.set(target);
        return current.terminated(terminalReason, effectiveAt);
    }

    private void moveUnderLock(Path active, Path archived) {
        try (var lock = locks.openTransaction()) {
            lock.acquire(LockKey.epic(base, projectId, epicId));
            if (Files.exists(archived)) {
                throw new RefusalSignal(ARCHIVE_TARGET_EXISTS);
            }
            move(active, archived);
        }
    }

    private record Prepared(Path archived, EpicHeader header) {
    }

    /**
     * Checks under the epic lock whether the archive can run: the active ledger and header exist, no other terminal
     * reason is recorded, and the archived target is free.
     *
     * @param terminalReason the terminal reason the archive writes
     * @param at             when the archive runs
     * @return a refusal code, or empty when the archive may run
     */
    public Optional<String> precheck(TerminalReason terminalReason, Instant at) {
        Objects.requireNonNull(terminalReason, "terminalReason");
        Objects.requireNonNull(at, "at");
        var active = resolver.ledgerDirectory(epicId);
        if (!Files.exists(active)) {
            return Optional.of(resolver.existingArchivedDirectory(epicId).isPresent()
                    ? "already_ended" : LEDGER_ABSENT);
        }
        var store = headerStore(active);
        try (var lock = locks.openTransaction()) {
            lock.acquire(LockKey.epic(base, projectId, epicId));
            final EpicHeader current;
            try {
                current = store.read().orElse(null);
            } catch (StoreRefusal _) {
                return Optional.of(HEADER_ABSENT);
            }
            if (current == null) {
                return Optional.of(HEADER_ABSENT);
            }
            var terminal = current.lifecycle() == EpicHeader.Lifecycle.TERMINAL;
            if (terminal && current.terminalReason() != terminalReason) {
                return Optional.of(ALREADY_TERMINAL);
            }
            var effectiveAt = current.archivedAt() != null ? current.archivedAt() : at;
            var target = resolver.archivedDirectory(epicId, effectiveAt);
            if (Files.exists(target)) {
                return Optional.of(ARCHIVE_TARGET_EXISTS);
            }
            return Optional.empty();
        }
    }

    private void move(Path active, Path archived) {
        try {
            var parent = archived.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.move(active, archived);
        } catch (IOException e) {
            throw new UncheckedIOException("The epic ledger cannot be archived: " + active, e);
        }
    }

    /**
     * @return whether an archived ledger directory names the epic
     */
    public boolean archivedLedgerExists() {
        return resolver.existingArchivedDirectory(epicId).isPresent();
    }

    private EpicHeaderStore headerStore(Path ledgerDirectory) {
        return new EpicHeaderStore(ledgerDirectory, LockKey.epic(base, projectId, epicId), locks);
    }

    private static final class RefusalSignal extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final String reason;

        private RefusalSignal(String reason) {
            super(null, null, false, false);
            this.reason = reason;
        }
    }

    /**
     * Writes the epic-scope machine status terminal only for the landed archive outcome of its terminal reason, and
     * nothing for any other outcome. The report {@code epic.ended} follows the write once it committed: a settle that
     * fails reports nothing and leaves the epic non-terminal, so the next run of the epic settles it again.
     * <p>
     * An epic whose status is terminal already keeps it, whatever ended it: a repeated settle returns the status it
     * finds. Where the epic ended with the reason of the header and the journal has no report of it, because the sink
     * failed or the process stopped behind the commit, the repeated settle reports the end.
     * <p>
     * Behind the tombstone of the machine store ({@code epics/<epic_id>/deleted.json}) nothing is settled and nothing
     * reported, also where a status is left beside it: the epic ended, and the cleanup deletes its store. The tombstone
     * is no proof that the end was reported. A machine store without a status and without a tombstone is no ended epic,
     * and the settle fails.
     *
     * @param outcome the outcome next work selected
     * @param header  the archived epic's header
     * @param at      when the terminal transition happened
     * @param reports where {@code epic.ended} is handed over
     * @return the epic's terminal status, or empty when the outcome is no terminal transition or the tombstone of the
     *         epic's machine store stands
     * @throws IllegalStateException if the machine store holds neither a status nor a tombstone; nothing is written
     */
    public Optional<WorkflowStatus> settleTerminal(EpicNextWork.Outcome outcome, EpicHeader header, Instant at,
            ReportSink reports) {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(header, HEADER_ARGUMENT);
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(reports, "reports");
        var targetState = EpicNextWork.terminalState(header, outcome).orElse(null);
        var terminalReason = header.terminalReason();
        if (targetState == null || terminalReason == null) {
            return Optional.empty();
        }
        var scope = JournalScope.epic(base, projectId, epicId);
        var store = new WorkflowStatusStore(scope);
        final WorkflowStatus settled;
        final boolean repeated;
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            if (Files.exists(scope.pathBase().resolve(TOMBSTONE), LinkOption.NOFOLLOW_LINKS)) {
                return Optional.empty();
            }
            var current = store.read().orElseThrow(() -> new IllegalStateException(
                    "The epic %s has no status document".formatted(epicId)));
            repeated = current.terminalReason() != null;
            if (repeated) {
                settled = current;
            } else {
                var phase = "epic.archived".equals(targetState) ? "completed" : "aborted";
                settled = EpicTerminal.status(current, phase, targetState, terminalReason.wireName(), at);
                var transaction = ScopeTransaction.open(lock, scope, audit, clock);
                store.write(transaction, settled);
                new QuestionLog(scope).cancelOpen(transaction, at);
                transaction.commit();
            }
        }
        var owed = !repeated || terminalReason.wireName().equals(settled.terminalReason())
                && !EpicTerminal.reported(new ReportJournal(base, clock), locks, audit,
                ReportFrom.epic(projectId, epicId));
        if (owed) {
            EpicTerminal.report(reports, projectId, epicId, terminalReason.wireName());
        }
        return Optional.of(settled);
    }

    /**
     * @param header  the epic header with its archive flag set
     * @param landing the landing facts from {@link EpicArchiveLandingPort}
     * @return the archive-outcome predicates handed to {@link EpicNextWork}
     */
    public static Map<EpicNextWork.Outcome, BooleanSupplier> archivePredicates(EpicHeader header,
            EpicArchiveLandingPort.ArchiveLanding landing) {
        Objects.requireNonNull(header, HEADER_ARGUMENT);
        Objects.requireNonNull(landing, "landing");
        var predicates = new EnumMap<EpicNextWork.Outcome, BooleanSupplier>(EpicNextWork.Outcome.class);
        var reason = header.terminalReason();
        predicates.put(EpicNextWork.Outcome.ARCHIVE_UNCOMMITTED, landing::commitSteppedOut);
        predicates.put(EpicNextWork.Outcome.LEDGER_UNLANDED,
                () -> !landing.commitSteppedOut() && !landing.ledgerLanded());
        predicates.put(EpicNextWork.Outcome.ARCHIVE_LANDED,
                () -> !landing.commitSteppedOut() && landing.ledgerLanded()
                        && reason == EpicHeader.TerminalReason.COMPLETED);
        predicates.put(EpicNextWork.Outcome.CANCEL_LANDED,
                () -> !landing.commitSteppedOut() && landing.ledgerLanded()
                        && reason == EpicHeader.TerminalReason.CANCELLED);
        return Map.copyOf(predicates);
    }

    /** The archive protocol's answer. */
    public sealed interface Result permits Archived, AlreadyArchived, Refused {
    }

    /**
     * The ledger moved to the archived directory.
     *
     * @param archivedDirectory the directory the resolver answered
     * @param header            the terminal header now in the archived ledger
     */
    public record Archived(Path archivedDirectory, EpicHeader header) implements Result {

        /** @throws NullPointerException if a component is {@code null} */
        public Archived {
            Objects.requireNonNull(archivedDirectory, "archivedDirectory");
            Objects.requireNonNull(header, HEADER_ARGUMENT);
        }
    }

    /**
     * The ledger was already moved by an earlier run; nothing changed.
     *
     * @param archivedDirectory the directory the resolver answered
     */
    public record AlreadyArchived(Path archivedDirectory) implements Result {

        /** @throws NullPointerException if the directory is {@code null} */
        public AlreadyArchived {
            Objects.requireNonNull(archivedDirectory, "archivedDirectory");
        }
    }

    /**
     * The archive was refused.
     *
     * @param refusal why the protocol stopped
     */
    public record Refused(String refusal) implements Result {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
        }
    }
}
