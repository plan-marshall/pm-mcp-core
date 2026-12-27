/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.enrolment;

import de.cuioss.tools.logging.CuiLogger;
import java.io.Serial;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import javax.crypto.SecretKey;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ActiveIdentity;
import de.planmarshall.core.config.IdentityMarkRules;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LiveWork;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.store.EnrolmentCodec;
import de.planmarshall.core.store.EnrolmentStore;
import de.planmarshall.core.store.IdentityMarkRefusal;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PairRecovery;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ReleaseRecord;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.TransactionId;
import de.planmarshall.runtime.credentials.SecretStoreException;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The operator writes of the enrolment store (PM-EXEC-2, PM-MIG-1, PM-IMPL-7): {@code enrol}, {@code unenrol} and the
 * re-baseline of {@code accept-edit enrolment}, which the runtime executes on an operator verb only.
 * <p>
 * Each write runs in one transaction that holds the project's enrolment lock, so two writes of one project never
 * interleave the file and its sidecar, and every write leaves the file and a sidecar record over its exact bytes
 * (size, SHA-256 and HMAC under the integrity key), or neither. {@code unenrol} asks for the project's live work while
 * it holds that lock, so the answer and the removal belong to one transaction; a future scope-creation path must close
 * the remaining window by reading the enrolment under the same lock. Every write is logged after its transaction.
 * <p>
 * Every write owes its audit record (PM-IMPL-7) and runs in the order owe, mutate, confirm, hand over, all four in the
 * transaction that holds the project's lock: the record, carrying the transaction id of the write, is written durably
 * to the project's intent file ({@link EnrolmentStore#oweAudit}) before the mutation, and handed over to the audit sink
 * after it ({@link EnrolmentStore#deliverOwedAudit}). What is owed before the mutation is the unconfirmed form of the
 * record ({@link AuditEvent#notConfirmed()}, outcome {@code failed}, reason {@code not_confirmed}); the mutation of an
 * operator write is not redone by a recovery, so the record claims the success, outcome {@code succeeded}, only once
 * the mutation completed, when {@link EnrolmentStore#confirmAudit} replaces the unconfirmed record by it. A sink that
 * refuses the record does not fail the write: the substrate logs {@code PM_CORE-100} and the record stays owed. A
 * mutation that fails, or a stop before the confirmation, keeps the unconfirmed record owed
 * ({@code PM_RUNTIME-119} when it is handed over), so an attempted operator write is audited as what is known of it,
 * never as a success that did not happen. The next write of the project and the recovery hand an owed record over: the project's recovery calls
 * {@link #replayOwedAudit(String)} as step {@code OWED_ENROLMENT_AUDIT} ({@code OwedEnrolmentAuditStep}), and its
 * background pass calls {@link #replayOwedAuditOfUnenrolledProjects()} for the projects no longer enrolled: a project
 * without its enrolment file, with or without the orphan sidecar of an interrupted {@code unenrol}, whose sidecar it
 * removes; {@link #replayOwedAudit()} sweeps every project. Delivery is at least once, and a record handed over again after a
 * stop between the append and the removal of the intent carries the same transaction id, by which the audit store
 * drops the duplicate. A refusal ({@code enrolment_tampered}, {@code enrolment_insecure}, {@code enrolment_invalid},
 * {@code unenrol_refused}) changed nothing and recurs with the next attempt; it is appended directly and not owed, and
 * a sink that fails does not lift it: the failure is added to the refusal as a suppressed exception.
 * <p>
 * {@code enrol} and the re-baseline check the enrolment against the enrolment policy ({@link EnrolmentPolicy}) before
 * they sign it, and refuse a violation as {@code enrolment_invalid} before the key is resolved or anything is owed.
 * {@code enrol} stages the file and its sidecar completely before the first rename ({@link EnrolmentStore#write}); a
 * stopped write is settled by the project's recovery or the next write of the project, and the check refuses a
 * mismatched pair. The store removal of {@code unenrol} also drops the staged leftovers of a stopped write, and
 * {@code unenrol} removes, and owes its record for, a stopped write that left only staged files
 * ({@link EnrolmentStore#hasStagedWrite}), so a cancelled first enrolment cannot be rolled forward later.
 * <p>
 * The re-baseline first settles a stopped write of the pair ({@link EnrolmentStore#recoverPair}) under both locks, so
 * a staged pair can never replace the re-baselined pair later; it then reads, checks and signs one no-follow snapshot
 * of the settled file ({@code EnrolmentFileCheck.snapshot}), so the per-use checks, the strict read and the new sidecar
 * record cover the same bytes; its {@code enrolment_insecure} refusal is logged and audited like the refusal of the
 * enrolment check. Its outcome reports the stopped writes it settled first ({@link Rebaseline#settled()}), so the
 * operator is told when the signed file is a recovered write rather than the file they reviewed.
 * <p>
 * The integrity key is created by the first write that needs it and never replaced, under the credentials lock
 * ({@link EnrolmentKey#creationLock}), which {@code enrol} and the re-baseline acquire before the project's lock, so two
 * runtime instances never create two keys. {@code enrol} creates it only
 * while no enrolment file exists; when the key is absent from the active key source although enrolment files exist,
 * {@code enrol} refuses as {@code enrolment_tampered} rather than strand them under a new key. The re-baseline is the
 * one write that creates the key over existing enrolments, because it is the operator's explicit act.
 *
 * @since 0.1
 */
public final class Enrolments {

    private static final CuiLogger LOGGER = new CuiLogger(Enrolments.class);

    private final EnrolmentStore store;
    private final EnrolmentKey key;
    private final EnrolmentFileCheck fileCheck;
    private final LockManager lockManager;
    private final LiveWork liveWork;
    private final AuditSink auditSink;
    private final Clock clock;

    /**
     * @param store       the enrolment store
     * @param key         the enrolment integrity key
     * @param fileCheck   the per-use checks of the file a re-baseline reads
     * @param lockManager the lock manager of the runtime
     * @param liveWork    the live work of the projects, which refuses an {@code unenrol}
     * @param auditSink   where every write and refusal is recorded
     */
    public Enrolments(EnrolmentStore store, EnrolmentKey key, EnrolmentFileCheck fileCheck, LockManager lockManager,
            LiveWork liveWork, AuditSink auditSink) {
        this(store, key, fileCheck, lockManager, liveWork, auditSink, Clock.systemUTC());
    }

    /**
     * @param store       the enrolment store
     * @param key         the enrolment integrity key
     * @param fileCheck   the per-use checks of the file a re-baseline reads
     * @param lockManager the lock manager of the runtime
     * @param liveWork    the live work of the projects, which refuses an {@code unenrol}
     * @param auditSink   where every write and refusal is recorded
     * @param clock       the clock of the store's unenrolment instant and of the transaction ids
     */
    public Enrolments(EnrolmentStore store, EnrolmentKey key, EnrolmentFileCheck fileCheck, LockManager lockManager,
            LiveWork liveWork, AuditSink auditSink, Clock clock) {
        this.store = Objects.requireNonNull(store, "store");
        this.key = Objects.requireNonNull(key, "key");
        this.fileCheck = Objects.requireNonNull(fileCheck, "fileCheck");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.liveWork = Objects.requireNonNull(liveWork, "liveWork");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Writes the project's enrolment file and its sidecar record. The written enrolment is a pilot exactly if
     * {@code pilot} is set, and is not released: enrolling a released project again clears its release.
     * <p>
     * An enrolment with an identity mark is refused while another active project of the machine holds its letters pair
     * ({@link IdentityMarkRules}); the pair of a released project is free. The credentials lock, which every write that
     * makes a project active holds, and the enrolment locks of the enrolled projects, taken in the total lock order,
     * keep two projects from being enrolled with one pair at the same time. A stopped write of another project is
     * settled before its mark is read, and one that cannot be settled holds the pair on disk and the staged one; a
     * project whose enrolment cannot be read is not active and holds no pair.
     * <p>
     * The write creates the integrity key only if the key does not exist and no enrolment file exists. A key that is
     * absent from the active key source while enrolment files exist (typically after the key source was switched
     * between the keyring and the key file) is not replaced by a new one; the write is refused. A sidecar without any
     * enrolment file strands nothing and does not count.
     * <p>
     * The enrolment is checked against the enrolment policy first ({@link EnrolmentPolicy}), before the key is
     * resolved, a record is owed or anything is written. The project's workspace lock is acquired first, then the
     * credentials lock ({@link EnrolmentKey#creationLock}) and the project's enrolment lock, in the total lock order, so
     * two runtime instances never create two keys. The store's identity record is cleared of its unenrolment instant
     * under the workspace lock after the audit record is owed and before the enrolment is written (Timeouts &amp;
     * Budgets § One Cleanup, Unenrolment): a
     * store known to the cleanup as an unenrolled project's is an enrolled project's again from this act on, and a
     * refused audit preparation leaves the instant as it was. The same write ends the grants given for the project
     * under an earlier enrolment ({@link ProjectStore#startEnrolment}): when no readable enrolment is on disk, when
     * the one on disk is released, and when the store records an unenrolment or no instant of its enrolment. An
     * enrolment written again without having ended goes on and keeps them. An open journal of the workspace is rolled
     * forward first, so a grant that is journaled and not yet applied ends too; one that cannot be rolled forward is
     * logged and left in place, and an enrolment that begins beside it records no instant, so no grant of the project
     * counts until it is enrolled again. The file
     * and its sidecar are
     * staged completely before the first rename; a stopped write is settled by the project's recovery
     * ({@code EnrolmentIntegrityStep}) or by the next write of the project, and the check refuses a mismatched pair.
     *
     * @param enrolment the enrolment the operator confirmed
     * @param pilot     whether the project is enrolled as a pilot of the lifecycle gate ({@code --pilot})
     * @return the enrolment as written
     * @throws StoreRefusal         as {@code enrolment_invalid} if the enrolment violates the enrolment policy, logged
     *                              ({@code PM_RUNTIME-120}) and audited, no key created; as
     *                              {@code enrolment_tampered} if the integrity key is absent while enrolment files exist, naming the first enrolled
     *                              project and its {@code accept-edit} command; nothing was written then; as
     *                              {@code unreadable} if the store's identity record exists but cannot be read
     * @throws IdentityMarkInUseException if another active project holds the letters pair of the enrolment's mark,
     *                              logged ({@code PM_RUNTIME-181}); nothing of this enrolment was written then
     * @throws SecretStoreException if the integrity key cannot be read or created; nothing was written then
     * @throws UncheckedIOException if a file or the intent file cannot be written or the enrolment directory cannot be
     *                              listed; a file that cannot be written leaves the {@code enrolment_written} record
     *                              owed unconfirmed. A refused audit append is not one of them: the record then stays
     *                              owed and is handed over later
     */
    public ProjectEnrolment enrol(ProjectEnrolment enrolment, boolean pilot) {
        Objects.requireNonNull(enrolment, "enrolment");
        var written = asEnrolled(enrolment, pilot);
        var projectId = written.projectId();
        requireCompliant(written);
        var projectStore = new ProjectStore(store.base(), projectId);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(projectStore.lockKey());
            transaction.acquire(EnrolmentKey.creationLock(store.base()));
            requireFreeMark(transaction, written, lockEveryEnrolment(transaction, projectId));
            var stored = storedEnrolment(transaction, projectId);
            var wasOpen = stored.filter(earlier -> earlier.buildNetwork() == ProjectEnrolment.BuildNetwork.OPEN)
                    .isPresent();
            var goesOn = stored.filter(earlier -> earlier.releasedAt() == null).isPresent();
            var isOpen = written.buildNetwork() == ProjectEnrolment.BuildNetwork.OPEN;
            var sidecar = EnrolmentHmac.sidecar(enrolmentKey(), EnrolmentCodec.write(written));
            var event = AuditEvent.enrolmentWritten(projectId, newTransactionId());
            AuditEvent networkEvent = null;
            if (isOpen != wasOpen) {
                networkEvent = isOpen ? AuditEvent.buildNetworkOpened(projectId, newTransactionId())
                        : AuditEvent.buildNetworkClosed(projectId, newTransactionId());
            }
            store.oweAudit(transaction, projectId, event.notConfirmed());
            if (networkEvent != null) {
                store.oweAudit(transaction, projectId, networkEvent.notConfirmed());
            }
            var begins = recoverWorkspace(transaction, projectId) ? clock.instant() : null;
            if (goesOn) {
                projectStore.continueEnrolment(transaction, begins);
            } else {
                projectStore.startEnrolment(transaction, begins);
            }
            store.write(transaction, written, sidecar);
            store.confirmAudit(transaction, projectId, event);
            if (networkEvent != null) {
                store.confirmAudit(transaction, projectId, networkEvent);
            }
            var current = networkEvent == null
                    ? Set.of((String) event.details().get(AuditEvent.DETAIL_TRANSACTION_ID))
                    : Set.of((String) event.details().get(AuditEvent.DETAIL_TRANSACTION_ID),
                    (String) networkEvent.details().get(AuditEvent.DETAIL_TRANSACTION_ID));
            handOverOwedSet(transaction, projectId, current);
        }
        LOGGER.info(INFO.ENROLMENT_WRITTEN, projectId, pilot);
        return written;
    }

    /**
     * Rolls an open journal of the project's workspace forward, so the enrolment that begins ends every grant an
     * earlier one gave: a grant journaled and not yet applied would else appear behind the enrolment, with an instant
     * after it where the clock was set back. A journal that cannot be rolled forward is logged and does not refuse the
     * enrolment, because the start recovers enrolled projects only.
     *
     * @return whether every grant given so far is in the store; {@code false} when the journal may still bring one
     */
    private boolean recoverWorkspace(LockTransaction transaction, String projectId) {
        try {
            var recovered = JournalRecovery.recover(transaction, JournalScope.workspace(store.base(), projectId),
                    auditSink);
            if (recovered instanceof JournalRecovery.InvariantViolation violation) {
                LOGGER.warn(WARN.ENROL_JOURNAL_NOT_RECOVERED, projectId, violation.stores());
                return false;
            }
            return true;
        } catch (StoreRefusal | UncheckedIOException notRecovered) {
            LOGGER.warn(notRecovered, WARN.ENROL_JOURNAL_NOT_RECOVERED, projectId, notRecovered.getMessage());
            return false;
        }
    }

    /**
     * Records the release of a project (PM-MIG-5): writes {@code released_at} into the enrolment file and appends the
     * {@code operator} audit record with the operator's reason. A project that is released already is left as it is.
     * <p>
     * The enrolment is verified first and in the same transaction, so a release never signs a file that was edited
     * outside the runtime: such a project is refused as at every other use, and is released after the operator accepted
     * or repaired the file. The locks are those of {@link #enrol}, in the same order. The record of the open release
     * ({@link ProjectStore#openRelease(LockTransaction, ReleaseRecord)}) is written before the enrolment, so a stop
     * between the two leaves a record no enrolment names, which is discarded, and never a released project without the
     * reason of its ends.
     * <p>
     * The grants given for the project end with the release and before it is written
     * ({@link ProjectStore#startEnrolment}), as they do at a new enrolment: an open journal of the workspace is rolled
     * forward first, and one that cannot be leaves the store without an instant, so no grant of the project counts.
     *
     * @param check     the check of the enrolment the release reads
     * @param projectId the project
     * @param act       the operator's reason and channel
     * @return the release: the instant in the enrolment and whether this call recorded it
     * @throws StoreRefusal         as {@link EnrolmentCheck#verify}, or as {@code unreadable} if the store's identity
     *                              record exists but cannot be read; the project is not released then
     * @throws SecretStoreException if the integrity key cannot be read; nothing was written then
     * @throws UncheckedIOException if a file cannot be written; an enrolment that cannot be written leaves the
     *                              {@code project_released} record owed unconfirmed
     */
    public Release release(EnrolmentCheck check, String projectId, ReleaseAct act) {
        return release(check, projectId, act, List.of());
    }

    /**
     * Records the release as {@link #release(EnrolmentCheck, String, ReleaseAct)}, and with it what an earlier release
     * that a new enrolment ended still owes, so that no stop loses it when this record replaces that one.
     *
     * @param check     the check of the enrolment the release reads
     * @param projectId the project
     * @param act       the operator's reason and channel
     * @param owed      the ended plans and epics the earlier release has not finished
     * @return the release: the instant in the enrolment and whether this call recorded it
     */
    public Release release(EnrolmentCheck check, String projectId, ReleaseAct act, List<ReleaseRecord.Ending> owed) {
        Objects.requireNonNull(check, "check");
        Objects.requireNonNull(act, "act");
        var ending = List.copyOf(owed);
        var projectStore = new ProjectStore(store.base(), projectId);
        final Instant releasedAt;
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(projectStore.lockKey());
            transaction.acquire(EnrolmentKey.creationLock(store.base()));
            transaction.acquire(store.lockKey(projectId));
            var enrolment = settled(transaction, check, projectId);
            if (enrolment.releasedAt() != null) {
                return new Release(enrolment.releasedAt(), false);
            }
            releasedAt = clock.instant();
            var released = enrolment.toBuilder().releasedAt(releasedAt).build();
            var sidecar = EnrolmentHmac.sidecar(enrolmentKey(), EnrolmentCodec.write(released));
            var event = AuditEvent.projectReleased(projectId, act.reason(), act.channel().wireName(), act.deviceId(),
                    newTransactionId());
            writeOwing(transaction, projectId, event, () -> {
                projectStore.openRelease(transaction, act.at(releasedAt).toBuilder().ending(ending).build());
                projectStore.startEnrolment(transaction,
                        recoverWorkspace(transaction, projectId) ? releasedAt : null);
                store.write(transaction, released, sidecar);
            });
        }
        LOGGER.info(INFO.PROJECT_RELEASED, projectId, releasedAt);
        return new Release(releasedAt, true);
    }

    /**
     * Reads whether a project is released, under its enrolment lock and after the check of the enrolment.
     *
     * @param check     the check of the enrolment
     * @param projectId the project
     * @return the release instant; empty while the project is not released
     * @throws StoreRefusal as {@link EnrolmentCheck#verify}
     */
    public Optional<Instant> releasedAt(EnrolmentCheck check, String projectId) {
        Objects.requireNonNull(check, "check");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(store.lockKey(projectId));
            return Optional.ofNullable(settled(transaction, check, projectId).releasedAt());
        }
    }

    /**
     * Acquires the enrolment locks of the project and of every other enrolled project. A project whose first write
     * stopped has no enrolment file yet and is found by its staged file or by the audit record it owes. The staged
     * files are listed first: a recovery that moves one into place meanwhile leaves a name the later listing holds.
     *
     * @return the other projects
     */
    private Set<String> lockEveryEnrolment(LockTransaction transaction, String projectId) {
        var enrolled = new TreeSet<>(store.stagedProjectIds());
        enrolled.addAll(store.auditOwingProjectIds());
        enrolled.addAll(store.projectIds());
        enrolled.add(projectId);
        enrolled.stream().map(store::lockKey).sorted().forEach(transaction::acquire);
        enrolled.remove(projectId);
        return enrolled;
    }

    /** Refuses the mark of an enrolment that is to be signed while another active project holds its pair. */
    private void requireFreeMark(LockTransaction transaction, ProjectEnrolment signed, Set<String> others) {
        var mark = signed.mark();
        if (mark == null || signed.isReleased()) {
            return;
        }
        var projectId = signed.projectId();
        var active = others.stream().flatMap(other -> settledEnrolments(transaction, other).stream())
                .filter(other -> !other.isReleased()).map(Enrolments::identity).toList();
        var refusal = IdentityMarkRules.pairInUse(projectId, mark.letters(), active);
        if (refusal.isPresent()) {
            LOGGER.warn(WARN.ENROLMENT_MARK_IN_USE, projectId, refusal.get().message());
            throw new IdentityMarkInUseException(projectId, refusal.get());
        }
    }

    private static ActiveIdentity identity(ProjectEnrolment enrolment) {
        var mark = enrolment.mark();
        return new ActiveIdentity(enrolment.projectId(), mark == null ? null : mark.letters());
    }

    /**
     * The enrolment on disk once a stopped write of its pair is settled. A write that cannot be settled now is
     * completed by a later recovery, which checks no other project: the enrolment it staged counts beside the one on
     * disk.
     */
    private List<ProjectEnrolment> settledEnrolments(LockTransaction transaction, String projectId) {
        var enrolments = new ArrayList<ProjectEnrolment>();
        try {
            store.recoverPair(transaction, projectId);
        } catch (StoreRefusal | UncheckedIOException e) {
            LOGGER.debug(e, "The stopped write of '%s' cannot be settled; its enrolment is read as it is", projectId);
            enrolments.addAll(store.stagedEnrolments(transaction, projectId));
        }
        storedEnrolment(transaction, projectId).ifPresent(enrolments::add);
        return enrolments;
    }

    /**
     * The verified enrolment, once a write that was stopped behind its staging is completed: a release stopped there
     * has recorded its reason already, and the enrolment on disk would still tell that the project is not released.
     */
    private ProjectEnrolment settled(LockTransaction transaction, EnrolmentCheck check, String projectId) {
        store.recoverPair(transaction, projectId);
        return check.verify(transaction, projectId);
    }

    /** @return the enrolment on disk; empty where there is none or it cannot be read */
    private Optional<ProjectEnrolment> storedEnrolment(LockTransaction transaction, String projectId) {
        if (!Files.isRegularFile(store.file(projectId), LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        try {
            return store.readFile(transaction, projectId).map(bytes -> store.decode(projectId, bytes));
        } catch (StoreRefusal | UncheckedIOException _) {
            return Optional.empty();
        }
    }

    /**
     * The key of an enrolment write: the existing key, or a new one only if no enrolment file exists. A key that is
     * absent while enrolment files exist was lost or lives in the other key source, and creating a new one would
     * strand every existing enrolment; the write is refused instead, naming the first enrolled project.
     */
    private SecretKey enrolmentKey() {
        var existing = key.read();
        if (existing.isPresent()) {
            return existing.get();
        }
        var enrolled = store.projectIds();
        if (!enrolled.isEmpty()) {
            var first = enrolled.first();
            throw EnrolmentCheck.tampered(auditSink, store.file(first), first, EnrolmentCheck.KEY_ABSENT);
        }
        return key.readOrCreate();
    }

    /**
     * Removes the project's enrolment file and its sidecar, and the staged files of a stopped write of the pair, so it
     * is never rolled forward later; the project's store below {@code projects/<project_id>/} stays as it is. A first
     * enrolment that was staged and stopped, with neither a file nor a sidecar in place, is cancelled and audited the
     * same way. The store removes the file before the sidecar: a stop between the two leaves an orphan sidecar and the
     * owed {@code enrolment_removed} record, which the background pass of the recovery settles
     * ({@link #replayOwedAuditOfUnenrolledProjects()}); running {@code unenrol} again also settles it.
     * <p>
     * The act records the store's unenrolment instant before it removes the enrolment (Timeouts &amp; Budgets § One
     * Cleanup, Unenrolment): the store is a cleanup item from then on and never residue. A further unenrolment keeps
     * the first instant. The store's identity record is written under the project's workspace lock, which the act
     * acquires first, in the total lock order; a project whose store was never created has nothing to mark and the act
     * still removes its enrolment.
     *
     * @param projectId the project
     * @return whether the enrolment file, its sidecar or the staged files of a stopped write existed; {@code false}
     *         only when nothing of the enrolment existed, and then no record is written
     * @throws ScopeActiveException if the project has live work, naming it; nothing was removed then. An audit sink
     *                              that fails to record the refusal does not replace it: its failure is a suppressed
     *                              exception of the refusal
     * @throws UncheckedIOException if the unenrolment instant cannot be written into the readable identity record of
     *                              the store, and then nothing was removed; or if a file cannot be removed or
     *                              the intent file cannot be written; a file that cannot
     *                              be removed leaves the {@code enrolment_removed} record owed unconfirmed. A refused
     *                              audit append is not one of them: the record then stays owed and is handed over
     *                              later
     */
    public boolean unenrol(String projectId) {
        boolean removed;
        var projectStore = new ProjectStore(store.base(), projectId);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(projectStore.lockKey());
            transaction.acquire(store.lockKey(projectId));
            var items = List.copyOf(liveWork.of(projectId));
            if (!items.isEmpty()) {
                var refusal = new ScopeActiveException(projectId, items);
                LOGGER.warn(WARN.UNENROL_REFUSED, projectId, refusal.namedItems());
                throw EnrolmentCheck.recorded(auditSink, refusal, AuditEvent.unenrolRefused(projectId));
            }
            markUnenrolled(projectStore, transaction);
            removed = removeOwingAudit(transaction, projectId);
        }
        return logRemoval(removed, projectId);
    }

    /**
     * Records the store's unenrolment instant under the workspace lock the caller holds: the first instant a store
     * records stays, so a repeated unenrolment does not move the cleanup window. A store whose identity record does
     * not exist has nothing to mark. An unreadable identity record is left as it is and does not block the removal of
     * the enrolment: the store's identity is no part of the enrolment, a broken one is the operator's to repair, and no
     * grant of the project counts under it. A readable record that cannot be written ends the act before anything is
     * removed, because its grants would go on counting for a project that is no longer enrolled.
     */
    private void markUnenrolled(ProjectStore projectStore, LockTransaction transaction) {
        if (isToBeMarked(projectStore)) {
            projectStore.writeUnenrolledAt(transaction, clock.instant());
        }
    }

    /** Whether the store has an identity record to mark that is not marked yet; one that cannot be read is logged. */
    private static boolean isToBeMarked(ProjectStore projectStore) {
        try {
            return switch (projectStore.readIdentity()) {
                case ProjectStore.Present(var identity) -> identity.unenrolledAt() == null;
                case ProjectStore.Absent _ -> false;
                case ProjectStore.Unreadable(var refusal) -> {
                    LOGGER.warn(WARN.UNENROL_STORE_NOT_MARKED, refusal.getMessage());
                    yield false;
                }
            };
        } catch (UncheckedIOException unreadableIdentity) {
            LOGGER.warn(WARN.UNENROL_STORE_NOT_MARKED, unreadableIdentity.getMessage());
            return false;
        }
    }

    private static boolean logRemoval(boolean removed, String projectId) {
        if (removed) {
            LOGGER.info(INFO.ENROLMENT_REMOVED, projectId);
        }
        return removed;
    }

    /**
     * Removes the project's enrolment, if anything of it exists (the file, the sidecar or a staged name of a stopped
     * write), after owing its record; in every case hands over
     * what the project owes, so a record an earlier write still owes is flushed.
     */
    private boolean removeOwingAudit(LockTransaction transaction, String projectId) {
        var present = store.exists(transaction, projectId) || store.hasStagedWrite(transaction, projectId);
        if (present) {
            var event = AuditEvent.enrolmentRemoved(projectId, newTransactionId());
            writeOwing(transaction, projectId, event, () -> store.remove(transaction, projectId));
        } else {
            handOverOwed(transaction, projectId, null);
        }
        return present;
    }

    /**
     * Re-baselines the project's enrolment file the operator reviewed ({@code accept-edit enrolment}): rewrites its
     * sidecar record over the current bytes of the file. A stopped write of the pair is settled first, under both
     * locks ({@link EnrolmentStore#recoverPair}: a completely staged pair is rolled forward, an incomplete one
     * discarded), so the file it signs is the settled one and the values it reports describe it. The file must pass
     * the per-use checks and read strictly as
     * an enrolment of the project; nothing else of it is changed. The checks, the strict read and the signature cover
     * one no-follow snapshot of the file; a file that fails a check is refused, logged ({@code PM_RUNTIME-117}) and
     * audited ({@code enrolment_insecure}) without owing or writing anything. The decoded enrolment is checked against
     * the enrolment policy before the key is read, so a re-baseline never signs a file that violates it. The
     * credentials lock is acquired before the project's lock, as in {@link #enrol(ProjectEnrolment, boolean)}.
     * <p>
     * The re-baseline is the operator's explicit, named act, and the one write that creates the integrity key although
     * enrolment files exist: it is the way out of the refusal of {@link #enrol(ProjectEnrolment, boolean)} after a
     * switch of the key source. The other enrolments written under the old key then fail their own check with an HMAC
     * mismatch naming the {@code accept-edit} command of their project, and are re-baselined one by one.
     *
     * @param projectId the project
     * @return the recorded and the current size and SHA-256 of the file, for the operator's display, and the stopped
     *         writes of the pair the re-baseline settled first, before it signed
     * @throws StoreRefusal         as {@code absent} if the file does not exist, as {@code enrolment_insecure} if it
     *                              fails a per-use check (a symbolic link is refused, never followed) or changed
     *                              while it was read, as {@code unreadable}, {@code format_outdated} or
     *                              {@code format_newer} if it does not read strictly, as {@code enrolment_invalid} if
     *                              it violates the enrolment policy (logged {@code PM_RUNTIME-120} and audited, before
     *                              the key is read or anything is owed); nothing was written then
     * @throws IdentityMarkInUseException if another active project holds the letters pair of the enrolment's mark,
     *                              logged ({@code PM_RUNTIME-181}); nothing was signed then
     * @throws SecretStoreException if the integrity key cannot be read or created; nothing was written then
     * @throws UncheckedIOException if a staged file of a stopped write cannot be listed, read, moved or deleted
     *                              (nothing is signed then), if a file cannot be read or written or the intent file
     *                              cannot be written; a sidecar that cannot be written leaves the
     *                              {@code enrolment_rebaselined} record owed unconfirmed. A refused audit append is
     *                              not one of them: the record then stays owed and is handed over later
     */
    public Rebaseline rebaseline(String projectId) {
        var file = store.file(projectId);
        Optional<StoreDigest> recorded;
        StoreDigest current;
        List<PairRecovery> settled;
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(EnrolmentKey.creationLock(store.base()));
            var others = lockEveryEnrolment(transaction, projectId);
            settled = store.recoverPair(transaction, projectId);
            var snapshot = fileCheck.snapshot(file);
            var violation = snapshot.violation();
            if (violation.isPresent()) {
                throw EnrolmentCheck.insecure(auditSink, file, projectId, violation.get());
            }
            var content = snapshot.content()
                    .orElseThrow(() -> StoreRefusal.absent(file, ProjectEnrolment.FORMAT_VERSION));
            var reviewed = store.decode(projectId, content);
            requireCompliant(reviewed);
            requireFreeMark(transaction, reviewed, others);
            recorded = store.readSidecar(transaction, projectId).flatMap(bytes -> recordedDigest(projectId, bytes));
            var sidecar = EnrolmentHmac.sidecar(key.readOrCreate(), content);
            var event = AuditEvent.enrolmentRebaselined(projectId, newTransactionId());
            writeOwing(transaction, projectId, event, () -> store.writeSidecar(transaction, projectId, sidecar));
            current = sidecar.digest();
        }
        LOGGER.info(INFO.ENROLMENT_REBASELINED, projectId);
        return Rebaseline.builder()
                .file(file)
                .recorded(recorded.orElse(null))
                .current(current)
                .settled(settled)
                .build();
    }

    /**
     * Hands over the audit records an earlier operator write of the project still owes, in one transaction that holds
     * the project's enrolment lock: step {@code OWED_ENROLMENT_AUDIT} of the project's recovery
     * ({@code OwedEnrolmentAuditStep}) calls it. It reads no enrolment and creates no key.
     *
     * @param projectId the project
     * @return the number of records handed over; a record the sink refuses again stays owed and is not counted
     * @throws StoreRefusal         if the project's intent file is unreadable or of another format version; it is
     *                              kept
     * @throws UncheckedIOException if the intent file cannot be read, rewritten or removed; it is kept
     */
    public int replayOwedAudit(String projectId) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(store.lockKey(projectId));
            return handOverOwed(transaction, projectId, null);
        }
    }

    /**
     * Hands over the audit records that projects no longer enrolled still owe, as {@link #replayOwedAudit()} does,
     * skipping a project whose enrolment file exists ({@link EnrolmentStore#hasEnrolmentFile}): the recovery of an
     * enrolled project hands its own records over. For every other project it hands the owed records over and, once
     * the hand-over returned without an exception, removes the sidecar an interrupted {@code unenrol} left without its
     * file ({@link EnrolmentStore#removeOrphanSidecar}); the sidecar is kept for the next pass only when the hand-over
     * throws. A record the sink refuses stays owed in the project's intent file either way, so no record is lost: the
     * project ends with no file, no sidecar and no intent only when the sink accepted every record, and otherwise
     * keeps its intent for a later pass. The background pass of the recovery calls it
     * ({@code OwedEnrolmentAuditStep.unenrolledPass()}).
     *
     * @return the number of records handed over; a record the sink refuses again stays owed and is not counted
     * @throws UncheckedIOException as {@link #replayOwedAudit()}
     * @throws StoreRefusal         as {@link #replayOwedAudit()}
     */
    public int replayOwedAuditOfUnenrolledProjects() {
        return replay(true);
    }

    /**
     * Hands over the audit records an earlier operator write still owes, project by project in the order of their
     * ids, each in its own transaction that holds the project's enrolment lock: the recovery of the owed enrolment
     * records of every project. It reads no enrolment, creates no key and removes nothing. The recovery of a project
     * calls
     * {@link #replayOwedAudit(String)} for the project and {@link #replayOwedAuditOfUnenrolledProjects()} in its
     * background pass; the operator verbs, which would call this sweep, have no caller yet.
     * <p>
     * One project's bad intent file does not stop the replay for the projects after it, whether it is refused
     * ({@link StoreRefusal}: unreadable, another format version) or fails on I/O ({@link UncheckedIOException}: it
     * cannot be read, rewritten or removed): the file is kept, the replay goes on, and after the last project the first
     * failure in the order of the project ids is thrown as its own type, with every later failure of either type added
     * to it as a suppressed exception. The records of the other projects are handed over by then; the count of a
     * replay that threw is not returned, the handed-over records are logged ({@code PM_RUNTIME-22}). Any other failure,
     * such as a stop, ends the replay at once.
     *
     * @return the number of records handed over; a record the sink refuses again stays owed and is not counted
     * @throws UncheckedIOException if the enrolment directory cannot be listed, or the first intent file that cannot be
     *                              read, rewritten or removed precedes every refused one; every such file is kept
     * @throws StoreRefusal         if the intent file of a project is unreadable or of another format version and
     *                              precedes every intent file that fails on I/O, naming the first such file in the
     *                              order of the project ids; every such file is kept
     */
    public int replayOwedAudit() {
        return replay(false);
    }

    /**
     * The sweep of the owed records: the projects in the order of their ids, each in its own transaction; a failing
     * project does not stop the sweep, the first failure is thrown at the end with the later ones suppressed.
     */
    private int replay(boolean unenrolledOnly) {
        var handedOver = 0;
        @Nullable RuntimeException firstFailure = null;
        for (var projectId : store.auditOwingProjectIds()) {
            try (var transaction = lockManager.openTransaction()) {
                transaction.acquire(store.lockKey(projectId));
                handedOver += replayProject(transaction, projectId, unenrolledOnly);
            } catch (StoreRefusal | UncheckedIOException failure) {
                firstFailure = withLater(firstFailure, failure);
            }
        }
        if (firstFailure != null) {
            throw firstFailure;
        }
        return handedOver;
    }

    /**
     * The replay of one project: the sweep of every project hands over what it owes and removes nothing; the sweep of
     * the unenrolled projects leaves a project whose enrolment file exists to its own recovery, and otherwise hands
     * over what the project owes and, once the hand-over returned without an exception, removes the orphan sidecar of
     * an interrupted {@code unenrol}, also when the sink refused records, which stay owed in the intent file. A
     * hand-over that throws keeps the sidecar for the next pass.
     */
    @SuppressWarnings("java:S3516") // the returns are not one value: two answer the hand-over count, one answers
    // zero for a project whose enrolment file exists
    private int replayProject(LockTransaction transaction, String projectId, boolean unenrolledOnly) {
        if (!unenrolledOnly) {
            return handOverOwed(transaction, projectId, null);
        }
        if (store.hasEnrolmentFile(transaction, projectId)) {
            return 0;
        }
        var handedOver = handOverOwed(transaction, projectId, null);
        store.removeOrphanSidecar(transaction, projectId);
        return handedOver;
    }

    /**
     * Refuses an enrolment that violates the enrolment policy, before anything is signed, owed or written and before
     * the key is resolved: logged ({@code PM_RUNTIME-120}) and audited as {@code enrolment_invalid}.
     */
    private void requireCompliant(ProjectEnrolment enrolment) {
        var violations = EnrolmentPolicy.violations(enrolment, store.base());
        if (!violations.isEmpty()) {
            var projectId = enrolment.projectId();
            throw EnrolmentCheck.invalid(auditSink, store.file(projectId), projectId, String.join("; ", violations));
        }
    }

    /**
     * Remembers the first failure of a replay; a later one is added to it as a suppressed exception.
     */
    private static RuntimeException withLater(@Nullable RuntimeException first, RuntimeException failure) {
        if (first == null) {
            return failure;
        }
        first.addSuppressed(failure);
        return first;
    }

    /**
     * Runs a mutation that owes its audit record, in the order owe, mutate, confirm, hand over, all in the
     * transaction that holds the project's lock. What is owed before the mutation is the unconfirmed form of the
     * record; the succeeded record replaces it only after the mutation completed. A mutation that fails therefore
     * keeps the unconfirmed record owed, and the failure propagates.
     */
    private void writeOwing(LockTransaction transaction, String projectId, AuditEvent succeeded, Runnable mutation) {
        store.oweAudit(transaction, projectId, succeeded.notConfirmed());
        mutation.run();
        store.confirmAudit(transaction, projectId, succeeded);
        handOverOwed(transaction, projectId, (String) succeeded.details().get(AuditEvent.DETAIL_TRANSACTION_ID));
    }

    /**
     * Hands over what the project owes and answers how many records were handed over. A refusing sink fails nothing:
     * the substrate logs it and the records stay owed. Any other failure of the sink, such as a stop, propagates and
     * leaves the intent in place. Every record handed over whose transaction is not the current write's (the current
     * id is {@code null} for the recovery) is logged as replayed.
     */
    private int handOverOwed(LockTransaction transaction, String projectId, @Nullable String currentId) {
        return handOverOwedSet(transaction, projectId, currentId == null ? Set.of() : Set.of(currentId));
    }

    private int handOverOwedSet(LockTransaction transaction, String projectId, Set<String> currentIds) {
        var handedOver = store.deliverOwedAudit(transaction, projectId, auditSink);
        for (var event : handedOver) {
            var transactionId = event.details().get(AuditEvent.DETAIL_TRANSACTION_ID);
            if (transactionId == null || !currentIds.contains(transactionId)) {
                LOGGER.info(INFO.ENROLMENT_AUDIT_REPLAYED, event.event(), transactionId, projectId);
            }
            if (AuditEvent.OUTCOME_FAILED.equals(event.outcome())) {
                LOGGER.warn(WARN.ENROLMENT_WRITE_NOT_CONFIRMED, event.event(), transactionId, projectId);
            }
        }
        return handedOver.size();
    }

    private String newTransactionId() {
        return TransactionId.generate(clock).value();
    }

    private Optional<StoreDigest> recordedDigest(String projectId, byte[] sidecar) {
        try {
            return Optional.of(store.decodeSidecar(projectId, sidecar).digest());
        } catch (StoreRefusal _) {
            return Optional.empty();
        }
    }

    private static ProjectEnrolment asEnrolled(ProjectEnrolment enrolment, boolean pilot) {
        return enrolment.toBuilder().pilot(pilot).releasedAt(null).build();
    }

    /**
     * What the operator gives the release of a project.
     *
     * @param reason   why the project is released; required, never blank
     * @param channel  the client of the act
     * @param deviceId the paired device of a {@code web} act; {@code null} where there is none
     * @since 0.1
     */
    public record ReleaseAct(String reason, ScopeEnd.Channel channel, @Nullable String deviceId) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the reason is blank, or the device id does not fit the channel
         */
        public ReleaseAct {
            // The rule of the record the act is kept in: what it refuses must not be found after the wait
            Objects.requireNonNull(new ReleaseRecord(Instant.EPOCH, reason, channel, deviceId, List.of()));
        }

        /**
         * @param releasedAt the release instant
         * @return the act as the record of the open release keeps it
         */
        public ReleaseRecord at(Instant releasedAt) {
            return new ReleaseRecord(releasedAt, reason, channel, deviceId, List.of());
        }
    }

    /**
     * The release of a project as its enrolment states it.
     *
     * @param releasedAt the instant in the enrolment file
     * @param recorded   whether this call recorded it; {@code false} for a project that was released already
     * @since 0.1
     */
    public record Release(Instant releasedAt, boolean recorded) {

        /** @throws NullPointerException if the instant is {@code null} */
        public Release {
            Objects.requireNonNull(releasedAt, "releasedAt");
        }
    }

    /**
     * The outcome of a re-baseline: what the operator reviewed against what was recorded.
     *
     * @param file     the re-baselined enrolment file
     * @param recorded the size and SHA-256 the old sidecar recorded; {@code null} if there was no readable sidecar
     * @param current  the size and SHA-256 of the file, as the new sidecar records them
     * @param settled  the stopped writes of the pair the re-baseline settled before it signed, in the order of their
     *                 transaction ids ({@link EnrolmentStore#recoverPair}); empty when nothing was staged, the normal
     *                 case. A {@link PairRecovery.Completed} entry means the signed file is the recovered write, whose
     *                 bytes may differ from the bytes the operator reviewed
     * @since 0.1
     */
    @Builder
    public record Rebaseline(Path file, @Nullable StoreDigest recorded, StoreDigest current,
    List<PairRecovery> settled) {

        /**
         * @throws NullPointerException if a component other than the recorded digest or an element of {@code settled}
         *                              is {@code null}
         */
        public Rebaseline {
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(current, "current");
            settled = List.copyOf(Objects.requireNonNull(settled, "settled"));
        }
    }

    /**
     * An enrolment refused with {@code identity_mark_in_use}, by {@code enrol} or {@code rebaseline}, because another
     * active project of the machine holds the letters pair of its mark; it names the holder and the free pairs.
     *
     * @since 0.1
     */
    public static final class IdentityMarkInUseException extends RuntimeException {

        /** The outcome code of the refusal. */
        public static final String CODE = IdentityMarkRefusal.REASON;

        @Serial
        private static final long serialVersionUID = 1L;

        /** The project whose enrolment was refused. */
        private final String projectId;

        /** The refusal; its record is not serializable, so it is not kept across serialization. */
        private final transient @Nullable IdentityMarkRefusal refusal;

        /**
         * @param projectId the project whose enrolment was refused
         * @param refusal   the refusal naming the holder and the free pairs
         */
        IdentityMarkInUseException(String projectId, IdentityMarkRefusal refusal) {
            super("The enrolment of '%s' is refused with %s: %s".formatted(projectId, CODE, refusal.message()));
            this.projectId = projectId;
            this.refusal = refusal;
        }

        /** @return the project whose enrolment was refused */
        public String projectId() {
            return projectId;
        }

        /** @return the refusal naming the holder and the free pairs; empty only after it was deserialized */
        public Optional<IdentityMarkRefusal> refusal() {
            return Optional.ofNullable(refusal);
        }
    }

    /**
     * An {@code unenrol} refused with {@code scope_active} because the project has live work; it names every item.
     *
     * @since 0.1
     */
    public static final class ScopeActiveException extends RuntimeException {

        /** The outcome code of the refusal. */
        public static final String CODE = "scope_active";

        @Serial
        private static final long serialVersionUID = 1L;

        /** The project whose {@code unenrol} was refused. */
        private final String projectId;

        /** The live work; a live work item is not serializable, so it is not kept across serialization. */
        private final transient @Nullable List<LiveWork.Item> items;

        /**
         * @param projectId the project whose {@code unenrol} was refused
         * @param items     the live work of the project, not empty
         */
        ScopeActiveException(String projectId, List<LiveWork.Item> items) {
            super("unenrol of '%s' refused with %s, live work: %s".formatted(projectId, CODE, names(items)));
            this.projectId = projectId;
            this.items = List.copyOf(items);
        }

        /** @return the project whose {@code unenrol} was refused */
        public String projectId() {
            return projectId;
        }

        /** @return the live work of the project; empty only after the refusal was deserialized */
        public List<LiveWork.Item> items() {
            return items == null ? List.of() : items;
        }

        String namedItems() {
            return names(items());
        }

        private static String names(List<LiveWork.Item> items) {
            return items.stream().map(LiveWork.Item::toString).collect(Collectors.joining(", "));
        }
    }
}
