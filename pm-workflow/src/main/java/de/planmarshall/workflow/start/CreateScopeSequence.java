/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.start;

import java.io.IOException;
import java.io.Serial;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.CaptureRefPort;
import de.planmarshall.core.spi.EntryChatEndPort;
import de.planmarshall.core.spi.EpicLedgerResolverPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MovedDocumentsCompletion;
import de.planmarshall.core.store.OrderedWrite;
import de.planmarshall.core.store.OrderedWrite.WriteStep;
import de.planmarshall.core.store.PendingEntryCreation;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.PlanOverridesStore;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.primitive.StartGate;
import de.planmarshall.workflow.primitive.StartSources;

/**
 * The write order of {@code start.create-scope} for a plan (Store Schemas § Writes Outside the Scope; State Catalogue
 * § Starting from the Clients), run as one {@link OrderedWrite}: the new scope first, the authoritative write, then
 * each later write as a transaction of its own store under that store's lock.
 * <ol>
 * <li>The re-checks of the start ({@link StartGate#recheck}) run before any write; a refusal writes nothing and
 * reports nothing. They carry the lifecycle admission, so the sequence calls no gate of its own. The rule over the
 * sources ({@link StartGate#sourceRefusal}) runs once more in the write of the new scope, over the manifest that is
 * read under the workspace lock, before the first file of the plan: a source stored since the re-checks is refused as
 * they refuse it.</li>
 * <li>The end of a chat about the entry that is still open, through {@link EntryChatEndPort} with the event
 * {@code CREATION}, before the entry's state is read and before any write: a running turn's task is withdrawn, an
 * unaccepted proposal dropped and the transcript written complete, so the transcript that moves is whole and the last
 * step finds the entry as the first step read it. A chat that cannot be ended stops the creation before its first
 * write.</li>
 * <li>The new scope: the caller's own stores of the plan, the entry's source directory, transcript, question log and
 * decision store moved in by {@link PendingEntryCreation#move} as it is, the base branch of a start from a pull
 * request in {@code overrides.json}, and the initial {@code references.json} through {@link ReferencesStore}, with the
 * captured changes of a start from local changes. They are the targets of one transaction of the plan scope: there is
 * no step and no crash window between them.</li>
 * <li>For a plan from local changes, the capture ref at the recorded {@code captured_changes.snapshot_sha}, which
 * the sequence takes as a value; the snapshot commit is not made here.</li>
 * <li>For a plan of an epic, the epic queue row set {@code running} with {@code started_at}, under the plan lock and
 * the epic lock, and only while the plan still runs.</li>
 * <li>For a plan from a lesson, the lesson claim through {@link LessonStore#claim} with its refusals as they are: a
 * refusal is recorded in the outcome and the log, never overridden.</li>
 * <li>The deletion of the entry: its stores in a transaction of the workspace, then its directory.</li>
 * <li>The end of the document moves ({@link MovedDocumentsCompletion}): only now is an original deleted, and the ones
 * git tracks become the removal request of the outcome ({@link Created#documents()}).</li>
 * </ol>
 * After the order ended, outside every transaction, the operator report {@code plan.started} is written once.
 * <p>
 * The entry is deleted last, so the workspace's deletions {@link PendingEntryCreation#move} stages are not committed
 * with the new scope: the move's workspace transaction is opened for it and left uncommitted, and the last step but
 * one stages
 * the same deletions again ({@link PendingEntryStore#remove}) and commits them. A stop after the new scope therefore
 * leaves the entry whole. The workspace lock is not held between the two steps: that step deletes the entry only
 * while its stores and its transcript are the ones the first step read, and keeps an entry that was written in
 * between, whole and logged ({@code PM_WORKFLOW-106}; {@link Created#entryKept()}). The four reconcilers of this
 * package complete the capture ref, the epic row, the lesson claim and the document moves from the live plan; the
 * entry's deletion has no reconciler here, a repeated creation of it is refused by the create targets of the new scope,
 * and its recovery is owed to the assembly (ADR core-store/086). While the entry exists no original of a moved document
 * is deleted, by this sequence or by the reconciler.
 * <p>
 * The epic row and the lesson claim are written with the plan's creation instant, the instant the reconcilers read
 * from the plan's record, so a run a crash cut and its recovery end in the state of an uninterrupted run.
 *
 * @since 0.1
 */
public final class CreateScopeSequence {

    private static final CuiLogger LOGGER = new CuiLogger(CreateScopeSequence.class);

    private static final String REPORT_PLAN = "plan_id";
    private static final String REPORT_EPIC = "epic_id";
    private static final String PLAN_ADDRESS = "/api/v1/plans/";

    private final Stores stores;
    private final OrderedWrite.StepHook hook;

    /**
     * The stores and ports of one project the sequence writes.
     *
     * @param base        the base directory of the runtime
     * @param projectId   the project
     * @param lockManager the lock manager
     * @param auditSink   the audit sink
     * @param clock       the clock of the transactions
     * @param ledgers     the resolver of the epic ledger directories
     * @param captureRefs the capture-ref git port
     * @param reports     the sink of the operator reports
     * @param chatEnd     the port that ends a chat about the entry before the entry moves
     * @since 0.1
     */
    @Builder
    public record Stores(Path base, String projectId, LockManager lockManager, AuditSink auditSink, Clock clock,
    EpicLedgerResolverPort ledgers, CaptureRefPort captureRefs, ReportSink reports, EntryChatEndPort chatEnd) {

        /** @throws NullPointerException if a component is {@code null} */
        public Stores {
            Objects.requireNonNull(base, "base");
            Objects.requireNonNull(projectId, "projectId");
            Objects.requireNonNull(lockManager, "lockManager");
            Objects.requireNonNull(auditSink, "auditSink");
            Objects.requireNonNull(clock, "clock");
            Objects.requireNonNull(ledgers, "ledgers");
            Objects.requireNonNull(captureRefs, "captureRefs");
            Objects.requireNonNull(reports, "reports");
            Objects.requireNonNull(chatEnd, "chatEnd");
        }
    }

    /**
     * The caller's own writes of the new scope, staged in its transaction before the entry moves in: the plan's
     * record {@code mcp/status.json}, which makes the plan live, is the assembly's.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface ScopeWrites {

        /** @param target the open transaction of the new plan scope */
        void stage(ScopeTransaction target);
    }

    /**
     * One creation.
     *
     * @param entryId               the entry the plan is created from
     * @param planId                the new plan
     * @param createdAt             the plan's creation instant, the one its record carries
     * @param recheck               the input of the re-checks
     * @param scopeWrites           the caller's own writes of the new scope
     * @param pullRequestBaseBranch the base branch of a start from a pull request; {@code null} otherwise
     * @param capturedChanges       the captured changes of a start from local changes, as {@code references.json}
     *                              records them; {@code null} otherwise
     * @param commitsAheadPaths     the paths the commits ahead of the base changed, which the captured changes name
     *                              only by commit; empty where there are none
     * @param epicId                the epic of an entry that came from an epic row; {@code null} otherwise
     * @param lessonId              the lesson of a lesson-sourced start; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Request(EntryId entryId, String planId, Instant createdAt, StartGate.RecheckInput recheck,
    ScopeWrites scopeWrites, @Nullable String pullRequestBaseBranch,
    ReferencesRecord.@Nullable CapturedChanges capturedChanges, List<String> commitsAheadPaths,
    @Nullable String epicId, @Nullable LessonId lessonId) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Request {
            Objects.requireNonNull(entryId, "entryId");
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(createdAt, "createdAt");
            Objects.requireNonNull(recheck, "recheck");
            Objects.requireNonNull(scopeWrites, "scopeWrites");
            commitsAheadPaths = List.copyOf(Objects.requireNonNull(commitsAheadPaths, "commitsAheadPaths"));
        }
    }

    /**
     * The outcome of a creation.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Created, Refused {
    }

    /**
     * The plan is created, every write of the order is made and {@code plan.started} is reported.
     *
     * @param moved         what the entry's move carried into the new scope
     * @param lessonRefusal the refusal of the lesson claim, recorded and not overridden; {@code null} when the lesson
     *                      was claimed or the start names no lesson
     * @param entryKept     whether the entry was written again after its stores moved into the plan and is therefore
     *                      kept and not deleted; the plan holds the entry as it was moved
     * @param documents     what became of the originals of moved documents; the originals git tracks are in its
     *                      removal request, which the caller hands to the short landing {@code git.land-removal}
     * @since 0.1
     */
    @Builder
    public record Created(PendingEntryCreation.Moved moved, LessonResolution.@Nullable Unavailable lessonRefusal,
    boolean entryKept, MovedDocumentsCompletion.Outcome documents) implements Outcome {

        /** @throws NullPointerException if the move or the outcome of the documents is {@code null} */
        public Created {
            Objects.requireNonNull(moved, "moved");
            Objects.requireNonNull(documents, "documents");
        }
    }

    /**
     * A re-check refused the creation; nothing was written and nothing is reported. Where the sources that were read
     * under the lock refused it, an open chat about the entry has ended by then; the entry stays.
     *
     * @param refusal the refusal of the re-check
     * @since 0.1
     */
    public record Refused(StartGate.Refused refusal) implements Outcome {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    /** Ends the order before its first write: the sources read under the lock do not pass the rule of the gate. */
    private static final class SourcesRefused extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        private final transient StartGate.Refused refusal;

        SourcesRefused(StartGate.Refused refusal) {
            super(refusal.reason());
            this.refusal = refusal;
        }
    }

    /**
     * @param stores the stores and ports of the project
     */
    public CreateScopeSequence(Stores stores) {
        this(stores, OrderedWrite.StepHook.NONE);
    }

    /**
     * @param stores the stores and ports of the project
     * @param hook   called after each write of the order; the crash tests stop there
     */
    public CreateScopeSequence(Stores stores, OrderedWrite.StepHook hook) {
        this.stores = Objects.requireNonNull(stores, "stores");
        this.hook = Objects.requireNonNull(hook, "hook");
    }

    /**
     * Runs the creation.
     *
     * @param request the creation
     * @return the created plan, or the refusal of a re-check
     * @throws IllegalArgumentException if the entry does not exist
     * @throws IllegalStateException    if the epic holds no row of the plan, which is found before the first write;
     *                                  if a chat about the entry is open and cannot be ended, likewise;
     *                                  if the entry does not verify; or if a store the new scope creates exists
     *                                  already, as it does for a repeated creation: the commit of the new scope
     *                                  refuses it and nothing is written
     * @throws UncheckedIOException     if a store cannot be read or written
     */
    public Outcome run(Request request) {
        Objects.requireNonNull(request, "request");
        if (StartGate.recheck(request.recheck()) instanceof StartGate.Refused refusal) {
            return new Refused(refusal);
        }
        requireQueueRow(request);
        endChat(request.entryId());
        var moved = new AtomicReference<PendingEntryCreation.Moved>();
        var lessonRefusal = new AtomicReference<LessonResolution.Unavailable>();
        var taken = new AtomicReference<List<String>>();
        var entryKept = new AtomicBoolean();
        var documents = new AtomicReference<MovedDocumentsCompletion.Outcome>();
        var workspace = JournalScope.workspace(stores.base(), stores.projectId());
        var plan = JournalScope.plan(stores.base(), stores.projectId(), request.planId());
        var steps = new ArrayList<WriteStep>();
        steps.add(new WriteStep(workspace.lockKey(),
                transaction -> moved.set(createScope(transaction, workspace, plan, request, taken))));
        steps.addAll(stepsOfRunningPlan(request, plan, lessonRefusal));
        steps.add(new WriteStep(workspace.lockKey(),
                transaction -> entryKept.set(!deleteEntry(transaction, workspace, request, taken.get()))));
        // The very last: a move of documents becomes final only once the plan holds them and the entry is gone
        steps.add(new WriteStep(workspace.lockKey(), transaction -> {
            transaction.acquire(plan.lockKey());
            documents.set(new MovedDocumentsCompletion(workspace, stores.auditSink(), stores.clock())
                    .complete(transaction, plan, plan.resolve(PendingEntryStore.SOURCES)));
        }));
        try {
            new OrderedWrite(steps, hook).run(stores.lockManager());
        } catch (SourcesRefused refused) {
            return new Refused(refused.refusal);
        }
        if (!entryKept.get()) {
            new PendingEntryCreation(workspace).finish(request.entryId());
        }
        report(request);
        return new Created(Objects.requireNonNull(moved.get(), "moved"), lessonRefusal.get(), entryKept.get(),
                Objects.requireNonNull(documents.get(), "documents"));
    }

    /** Before the first write: a plan of an epic without its row would be live and never recovered. */
    private void requireQueueRow(Request request) {
        var epicId = request.epicId();
        if (epicId != null && queue(epicId).read(request.planId()).isEmpty()) {
            throw new IllegalStateException("The epic '%s' holds no queue row of plan '%s'".formatted(epicId,
                    request.planId()));
        }
    }

    /**
     * The ref, the row and the claim are written under the plan lock, taken before the lock of their store (the order
     * of the lock levels), and only while the plan still runs: a plan that ended since its scope was committed keeps
     * them as its end left them, as the reconcilers leave them.
     */
    private List<WriteStep> stepsOfRunningPlan(Request request, JournalScope plan,
            AtomicReference<LessonResolution.Unavailable> lessonRefusal) {
        var steps = new ArrayList<WriteStep>();
        var captured = request.capturedChanges();
        if (captured != null) {
            steps.add(new WriteStep(plan.lockKey(), _ -> {
                if (CreateScopeFacts.running(plan)) {
                    writeCaptureRef(request.planId(), captured.snapshotSha());
                }
            }));
        }
        var epicId = request.epicId();
        if (epicId != null) {
            steps.add(new WriteStep(plan.lockKey(), transaction -> {
                transaction.acquire(LockKey.epic(stores.base(), stores.projectId(), epicId));
                if (CreateScopeFacts.running(plan)) {
                    startRow(epicId, request);
                }
            }));
        }
        var lessonId = request.lessonId();
        if (lessonId != null) {
            var lessons = JournalScope.lessons(stores.base(), stores.projectId());
            steps.add(new WriteStep(plan.lockKey(), transaction -> {
                transaction.acquire(lessons.lockKey());
                if (CreateScopeFacts.running(plan)) {
                    lessonRefusal.set(claim(transaction, lessons, lessonId, request).orElse(null));
                }
            }));
        }
        return steps;
    }

    /** Ends a chat about the entry that is still open, before the entry's state is read and before any write. */
    private void endChat(EntryId entryId) {
        var ended = stores.chatEnd().end(new EntryChatEndPort.EndRequest(entryId, EntryChatEndPort.Event.CREATION));
        if (ended instanceof EntryChatEndPort.EndResult.Refused(String reason)) {
            throw new IllegalStateException("The chat about the pending entry %s is still open: %s".formatted(entryId,
                    reason));
        }
    }

    /**
     * The authoritative write. The step holds the workspace lock, under which the entry is verified and read, and
     * acquires the plan lock after it, the order of the lock levels. The sources that enter the plan are the ones read
     * here, so they are judged here, before the plan's directory exists. The entry is verified once more when all of it
     * was taken: an edit made outside the runtime in between that still stands then ends the creation. The workspace
     * transaction the move stages its deletions in is not committed, because the entry is deleted last.
     */
    private PendingEntryCreation.Moved createScope(LockTransaction transaction, JournalScope workspace,
            JournalScope plan, Request request, AtomicReference<List<String>> taken) {
        transaction.acquire(plan.lockKey());
        var entries = new PendingEntryStore(workspace);
        requireVerified(entries, transaction, request.entryId());
        var judged = entries.readSources(request.entryId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "The pending entry %s has no source manifest".formatted(request.entryId())));
        StartGate.sourceRefusal(judged, Set.of()).ifPresent(refusal -> {
            throw new SourcesRefused(refusal);
        });
        taken.set(entryState(workspace, request.entryId()));
        try {
            Files.createDirectories(plan.journalFile().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("The directory of plan '%s' cannot be created".formatted(request.planId()),
                    e);
        }
        var target = ScopeTransaction.open(transaction, plan, stores.auditSink(), stores.clock());
        var staged = ScopeTransaction.open(transaction, workspace, stores.auditSink(), stores.clock());
        request.scopeWrites().stage(target);
        var moved = new PendingEntryCreation(workspace).move(staged, target, request.entryId(),
                request.createdAt());
        var baseBranch = request.pullRequestBaseBranch();
        if (baseBranch != null) {
            StartSources.writePullRequestBaseBranch(new PlanOverridesStore(plan), target, baseBranch,
                    request.createdAt());
        }
        new ReferencesStore(plan).create(target,
                ReferencesRecord.initial(request.capturedChanges(), request.commitsAheadPaths()));
        requireVerified(entries, transaction, request.entryId());
        target.commit();
        return moved;
    }

    private void requireVerified(PendingEntryStore entries, LockTransaction transaction, EntryId entryId) {
        var integrity = entries.verify(transaction, entryId, stores.auditSink());
        if (integrity instanceof PendingEntryStore.Integrity.Absent) {
            throw new IllegalArgumentException("The pending entry %s does not exist".formatted(entryId));
        }
        if (!(integrity instanceof PendingEntryStore.Integrity.Verified)) {
            throw new IllegalStateException("The pending entry %s does not verify".formatted(entryId));
        }
    }

    private void writeCaptureRef(String planId, String snapshotSha) {
        if (!stores.captureRefs().exists(planId)) {
            stores.captureRefs().write(planId, snapshotSha);
        }
    }

    private void startRow(String epicId, Request request) {
        CreateScopeFacts.startRow(queue(epicId), request.planId(), request.createdAt(), () -> {
            // the sequence owes no reconciliation record: this is the write itself
        });
    }

    private EpicQueueStore queue(String epicId) {
        return new EpicQueueStore(stores.ledgers().ledgerDirectory(epicId),
                LockKey.epic(stores.base(), stores.projectId(), epicId), stores.lockManager());
    }

    private Optional<LessonResolution.Unavailable> claim(LockTransaction transaction, JournalScope lessons, LessonId lessonId,
            Request request) {
        var write = ScopeTransaction.open(transaction, lessons, stores.auditSink(), stores.clock());
        var outcome = new LessonStore(lessons).claim(write, lessonId, request.planId(), request.createdAt());
        if (outcome instanceof LessonResolution.Unavailable unavailable) {
            if (request.planId().equals(unavailable.claimingPlan())) {
                return Optional.empty();
            }
            LOGGER.warn(WorkflowLogMessages.WARN.LESSON_CLAIM_REFUSED, request.planId(), lessonId.value(),
                    describe(unavailable));
            return Optional.of(unavailable);
        }
        write.commit();
        return Optional.empty();
    }

    /**
     * The last write. The workspace lock was released after the new scope, so a writer of the entry may have come in
     * between: the entry is deleted only while its stores and its transcript are the ones the plan took. A
     * changed entry is kept
     * whole and logged, never deleted with what it gained.
     *
     * @return whether the entry is deleted, or was gone already
     */
    private boolean deleteEntry(LockTransaction transaction, JournalScope workspace, Request request,
            List<String> taken) {
        if (!taken.equals(entryState(workspace, request.entryId()))) {
            LOGGER.warn(WorkflowLogMessages.WARN.ENTRY_CHANGED_KEPT, request.entryId(), request.planId());
            return false;
        }
        var write = ScopeTransaction.open(transaction, workspace, stores.auditSink(), stores.clock());
        if (new PendingEntryStore(workspace).remove(write, request.entryId())) {
            write.commit();
        }
        return true;
    }

    /**
     * The state of an entry, read under the workspace lock: the SHA-256 of each of its stores, an empty text for
     * a store that does not exist, then the path and the SHA-256 of each transcript file at any depth below
     * {@code chat/}, the files the move carries. The
     * manifest is one of the stores and names every source file with its digest, so a source added to the entry
     * changes the state, and so does a turn appended to its transcript.
     */
    private static List<String> entryState(JournalScope workspace, EntryId entryId) {
        var state = new ArrayList<String>();
        for (var path : PendingEntryStore.storePaths(entryId)) {
            var file = workspace.resolve(path);
            try {
                state.add(Files.exists(file, LinkOption.NOFOLLOW_LINKS)
                        ? StoreDigest.of(Files.readAllBytes(file)).sha256()
                        : "");
            } catch (IOException e) {
                throw new UncheckedIOException("The store '%s' of the pending entry %s cannot be read".formatted(path,
                        entryId), e);
            }
        }
        var chat = new PendingEntryStore(workspace).chatDirectory(entryId);
        if (Files.isDirectory(chat, LinkOption.NOFOLLOW_LINKS)) {
            try (var files = Files.walk(chat)) {
                for (var file : files.sorted().toList()) {
                    state.add(chat.relativize(file) + "=" + (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                            ? StoreDigest.of(Files.readAllBytes(file)).sha256()
                            : ""));
                }
            } catch (UncheckedIOException e) {
                throw new UncheckedIOException("The transcript of the pending entry %s cannot be read".formatted(
                        entryId), e.getCause());
            } catch (IOException e) {
                throw new UncheckedIOException("The transcript of the pending entry %s cannot be read".formatted(
                        entryId), e);
            }
        }
        return List.copyOf(state);
    }

    private void report(Request request) {
        var epicId = request.epicId();
        stores.reports().report(ReportKind.PLAN_STARTED, ReportFrom.plan(stores.projectId(), request.planId()),
                Map.of(REPORT_PLAN, request.planId()), epicId == null ? Map.of() : Map.of(REPORT_EPIC, epicId),
                ReportKind.PLAN_STARTED.detailPath(PLAN_ADDRESS + request.planId()));
    }

    /**
     * @param unavailable a refusal of the lesson store
     * @return the refusal as the log names it: its wire name, and the claiming plan of a claimed lesson
     */
    static String describe(LessonResolution.Unavailable unavailable) {
        var plan = unavailable.claimingPlan();
        return plan == null ? unavailable.refusal().wireName()
                : unavailable.refusal().wireName() + " by " + plan;
    }
}
