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

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * The workflow state store {@code mcp/status.json} of one plan, epic, workspace or machine scope (PM-ARCH-6: the
 * persisted state machine position; PM-ARCH-4: every run state lives in the store, so a killed run resumes where it
 * stopped).
 * <p>
 * A read takes no lock: it reads the store as it is at that moment ({@link StoreSnapshot}), which is the content
 * before or after a write and never a part of one. A store that does not exist is reported as absent, never as an
 * empty status. A write never commits on its own: it adds the whole document as one replace target to the
 * {@link ScopeTransaction} of the caller, which holds the lock of the scope, so a state change and the writes of the
 * other stores of the same scope are one journaled transaction.
 * <p>
 * The store lies in the scope metadata directory: {@code mcp/status.json} of a plan, {@code status.json} of an epic
 * (whose metadata directory is the epic directory itself), {@code workspace/mcp/status.json} of the workspace.
 *
 * @since 0.1
 */
public final class WorkflowStatusStore {

    private final JournalScope scope;
    private final String storePath;

    /**
     * @param scope the plan, epic, workspace or machine scope whose status this store holds
     * @throws IllegalArgumentException if the scope is the lesson store, which has no status
     */
    public WorkflowStatusStore(JournalScope scope) {
        this.scope = Objects.requireNonNull(scope, "scope");
        this.storePath = switch (scope.type()) {
            case PLAN -> "mcp/status.json";
            case EPIC -> "status.json";
            case WORKSPACE -> "workspace/mcp/status.json";
            case MACHINE -> "mcp/status.json";
            case LESSONS -> throw new IllegalArgumentException("The lesson store has no status document");
        };
    }

    /** @return the store file, absolute and normalized */
    public Path store() {
        return scope.resolve(storePath);
    }

    /**
     * Reads the status as the digest sidecar of the scope verifies it, without a lock, for a decision that may only
     * rest on a status a transaction wrote: the grant of an access reads the creation instant and the phase here.
     *
     * @return the verified status; empty if the store does not exist and the sidecar records none
     * @throws IllegalStateException if the status cannot be decided on: it differs from its sidecar entry, the sidecar
     *                               has no entry for it, or a journal of the scope is open
     * @throws StoreRefusal          if the status or the sidecar is unreadable or of another format version
     * @throws UncheckedIOException  if the status or the sidecar exists and cannot be read
     */
    public Optional<WorkflowStatus> readVerified() {
        var snapshot = ScopeIntegrity.snapshot(scope, storePath);
        var content = snapshot.content().orElse(null);
        if (content == null && snapshot.integrity() == StoreIntegrity.UNCHECKED) {
            return Optional.empty();
        }
        if (content == null || snapshot.integrity() != StoreIntegrity.VERIFIED) {
            throw new IllegalStateException(
                    "The status %s cannot be decided on: it does not match the digest sidecar of its scope"
                            .formatted(storePath));
        }
        return Optional.of(WorkflowStatusCodec.read(store(), content));
    }

    /**
     * Reads the status without a lock.
     *
     * @return the status of the scope; empty if the store does not exist
     * @throws StoreRefusal         if the store is in another format version or unreadable
     * @throws UncheckedIOException if the store exists and cannot be read
     */
    public Optional<WorkflowStatus> read() {
        var file = store();
        return StoreSnapshot.read(file).content().map(document -> WorkflowStatusCodec.read(file, document));
    }

    /**
     * Adds the status as the new content of the store to a transaction of the scope; it is written when the caller
     * commits the transaction.
     *
     * @param transaction an open transaction of this store's scope, opened by the caller's lock transaction
     * @param status      the new status
     * @throws IllegalArgumentException if the transaction or the status belongs to another scope, the store is a
     *                                  target of the transaction already, or an identifier counter of the status lies
     *                                  below the one the readable stored document holds (PM-WF-19)
     * @throws IllegalStateException    if the transaction was committed
     */
    public void write(ScopeTransaction transaction, WorkflowStatus status) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(status, "status");
        requireOwnScope(transaction);
        requireOwnScope(status);
        storedCounters().ifPresent(status.counters()::requireNotBelow);
        transaction.replace(storePath, WorkflowStatusCodec.write(status));
    }

    /**
     * Reads the status the transaction would write: its staged content when the status is a replace target of the
     * transaction already, else the store as it is on disk. A caller that composes several changes of one status in one
     * transaction reads through this method and writes through {@link #update(ScopeTransaction, UnaryOperator)}.
     *
     * @param transaction an open transaction of this scope
     * @return the status the transaction would write; empty if the status is absent
     * @throws IllegalArgumentException if the transaction belongs to another scope
     * @throws StoreRefusal         if the staged or stored document is unreadable
     */
    public Optional<WorkflowStatus> read(ScopeTransaction transaction) {
        Objects.requireNonNull(transaction, "transaction");
        requireOwnScope(transaction);
        if (transaction.isTarget(store())) {
            return transaction.targetContent(storePath)
                    .map(document -> WorkflowStatusCodec.read(store(), document));
        }
        return read();
    }

    /**
     * Applies one change to the status of the scope in the caller's transaction, reading the status the transaction
     * would write (its staged content when the status is a target already, else the store) and replacing it as the
     * transaction's target. Several changes of one status in one transaction compose through this method.
     *
     * @param transaction an open transaction of this scope
     * @param change      the change to apply to the current status
     * @return the status as written
     * @throws IllegalArgumentException if the transaction belongs to another scope, the updated status is of another
     *                                  scope, or one of its identifier counters lies below the one of the status the
     *                                  change was applied to (PM-WF-19)
     * @throws IllegalStateException    if the scope has no status document or the transaction was committed
     */
    public WorkflowStatus update(ScopeTransaction transaction, UnaryOperator<WorkflowStatus> change) {
        Objects.requireNonNull(change, "change");
        var current = read(transaction).orElseThrow(() -> new IllegalStateException(
                "The scope %s has no status document to update".formatted(scope.pathBase())));
        var updated = Objects.requireNonNull(change.apply(current), "updated status");
        requireOwnScope(updated);
        updated.counters().requireNotBelow(current.counters());
        var document = WorkflowStatusCodec.write(updated);
        if (transaction.isTarget(store())) {
            transaction.replaceTargetContent(storePath, document);
        } else {
            transaction.replace(storePath, document);
        }
        return updated;
    }

    /**
     * Adds the status a transition reached, computed from the status the caller read before it. A change another part
     * of the same transaction staged in the meantime is kept when it concerns a member no transition moves: the
     * identifier counters, the amendments, the policy counters and the loop-back counts, the waiver requests, the
     * pending trigger, the re-planning, follow-up and gap records, the queued revision, the worktree path and the
     * remediation cause. A gap and the transition it explains therefore commit together, and neither write replaces the
     * other. A transition that left the status as it was writes nothing.
     *
     * @param transaction an open transaction of this store's scope
     * @param before      the status the transition was computed from
     * @param status      the status the transition reached; {@code before} itself when it moved nothing
     * @return the status the transaction writes, the kept members included; the next transition is computed from it
     * @throws IllegalArgumentException as {@link #write(ScopeTransaction, WorkflowStatus)}; also if the transaction
     *                                  holds a change of another member already, or both sides changed one member
     * @throws IllegalStateException    if the transaction was committed
     */
    public WorkflowStatus writeTransition(ScopeTransaction transaction, WorkflowStatus before, WorkflowStatus status) {
        Objects.requireNonNull(before, "before");
        Objects.requireNonNull(status, "status");
        if (!transaction.isTarget(store())) {
            if (status != before) {
                write(transaction, status);
            }
            return status;
        }
        var staged = read(transaction).filter(current -> withRecordsOf(current, before).equals(before))
                .orElseThrow(() -> new IllegalArgumentException(
                        "The transaction holds a change of the status the transition was not computed from"));
        if (status == before) {
            return staged;
        }
        return update(transaction, _ -> status.toBuilder()
                .counters(kept(before, staged, status, WorkflowStatus::counters))
                .amendments(kept(before, staged, status, WorkflowStatus::amendments))
                .policyCounters(kept(before, staged, status, WorkflowStatus::policyCounters))
                .loopBackIteration(kept(before, staged, status, WorkflowStatus::loopBackIteration))
                .outlineLoopBacks(kept(before, staged, status, WorkflowStatus::outlineLoopBacks))
                .outlineReviewRevisions(kept(before, staged, status, WorkflowStatus::outlineReviewRevisions))
                .waiverRequests(kept(before, staged, status, WorkflowStatus::waiverRequests))
                .replanPending(kept(before, staged, status, WorkflowStatus::pendingReplan).orElse(null))
                .replans(kept(before, staged, status, WorkflowStatus::replans))
                .followUps(kept(before, staged, status, WorkflowStatus::followUps))
                .gaps(kept(before, staged, status, WorkflowStatus::gaps))
                .queuedRevision(kept(before, staged, status, current -> Optional.ofNullable(current.queuedRevision()))
                        .orElse(null))
                .worktreePath(kept(before, staged, status, current -> Optional.ofNullable(current.worktreePath()))
                        .orElse(null))
                .remediationCause(kept(before, staged, status,
                        current -> Optional.ofNullable(current.remediationCause())).orElse(null))
                .build());
    }

    /** The status with the members {@link #writeTransition} keeps taken from another one. */
    private static WorkflowStatus withRecordsOf(WorkflowStatus status, WorkflowStatus other) {
        return status.toBuilder().counters(other.counters()).amendments(other.amendments())
                .policyCounters(other.policyCounters()).loopBackIteration(other.loopBackIteration())
                .outlineLoopBacks(other.outlineLoopBacks()).outlineReviewRevisions(other.outlineReviewRevisions())
                .waiverRequests(other.waiverRequests()).replanPending(other.replanPending()).replans(other.replans())
                .followUps(other.followUps()).gaps(other.gaps()).queuedRevision(other.queuedRevision())
                .worktreePath(other.worktreePath()).remediationCause(other.remediationCause()).build();
    }

    private static <T> T kept(WorkflowStatus before, WorkflowStatus staged, WorkflowStatus status,
            Function<WorkflowStatus, T> member) {
        var original = member.apply(before);
        var reached = member.apply(status);
        var other = member.apply(staged);
        if (other.equals(original) || other.equals(reached)) {
            return reached;
        }
        if (!reached.equals(original)) {
            throw new IllegalArgumentException(
                    "The transaction and the transition both changed one member of the status: %s and %s"
                            .formatted(other, reached));
        }
        return other;
    }

    /**
     * The counters of the stored document, the previous value a whole-document write is held against. A document that
     * cannot be read holds no counter to compare with, so a write that replaces it is not held against it.
     */
    private Optional<IdentifierCounters> storedCounters() {
        try {
            return read().map(WorkflowStatus::counters);
        } catch (StoreRefusal | UncheckedIOException _) {
            return Optional.empty();
        }
    }

    private void requireOwnScope(ScopeTransaction transaction) {
        if (!transaction.scope().equals(scope)) {
            throw new IllegalArgumentException("A transaction of %s does not write the status of %s"
                    .formatted(transaction.scope().pathBase(), scope.pathBase()));
        }
    }

    private void requireOwnScope(WorkflowStatus status) {
        if (status.scopeType() != scope.type() || !Objects.equals(status.scopeId(), scope.scopeId())) {
            throw new IllegalArgumentException("The status of the %s scope %s is not the status of the %s scope %s"
                    .formatted(status.scopeType().wireName(), status.scopeId(), scope.type().wireName(),
                            scope.scopeId()));
        }
    }
}
