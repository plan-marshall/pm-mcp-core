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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The reader and writer of a plan's {@code references.json} ({@link ReferencesRecord}, {@link ReferencesCodec}) as a
 * target of the plan's {@link ScopeTransaction}.
 * <p>
 * {@code declared_files} is immutable once {@code outline.gate} passed: {@link #write} refuses a record that changes
 * it after the gate, which it reads from the plan's status in the caller's transaction and never takes from the
 * caller, and the one sanctioned entry {@link #rederiveDeclaredFiles} replaces {@code declared_files} and
 * {@code derived_files}, and no other member, for the two callers {@code replan.apply} and the re-gate after a
 * loop-back. The realized capture is persisted apart through {@link #persistCapture}, which leaves the declared,
 * derived and unplanned members unchanged.
 *
 * @since 0.1
 */
public final class ReferencesStore {

    /** The store path below the plan's path base. */
    public static final String STORE_PATH = "references.json";

    /** The sanctioned caller of a {@code declared_files} re-derivation after the gate. */
    public enum RederiveOrigin {
        /** {@code replan.apply} inside its apply transaction. */
        REPLAN_APPLY("replan.apply"),
        /** The re-gate after a loop-back to the outline. */
        REGATE_AFTER_LOOP_BACK("re-gate after a loop-back");

        private final String name;

        RederiveOrigin(String name) {
            this.name = name;
        }

        /** @return the caller's name in the record of the re-derivation */
        public String callerName() {
            return name;
        }
    }

    /** The result of a write: the written record or a refusal. */
    public sealed interface WriteResult permits Written, Refused {
    }

    /**
     * The accepted write.
     *
     * @param references the record as written
     * @since 0.1
     */
    public record Written(ReferencesRecord references) implements WriteResult {

        /**
         * @throws NullPointerException if the record is {@code null}
         */
        public Written {
            Objects.requireNonNull(references, "references");
        }
    }

    /**
     * A refused write; nothing is staged.
     *
     * @param detail  the refusal detail
     * @param message the refusal sentence
     * @since 0.1
     */
    public record Refused(String detail, String message) implements WriteResult {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Refused {
            Objects.requireNonNull(detail, "detail");
            Objects.requireNonNull(message, "message");
        }
    }

    /** The phases of a plan whose outline gate has not passed yet, unless the status says otherwise. */
    private static final Set<String> PHASES_UP_TO_THE_GATE = Set.of("phase-1-init", "phase-2-refine",
            "phase-3-outline");

    /** The states of the outline phase that only a passed outline gate reaches: its review and the review's router. */
    private static final Set<String> STATES_BEHIND_THE_GATE = Set.of("outline.review", "outline.route-review");

    private final JournalScope scope;
    private final WorkflowStatusStore statusStore;

    /**
     * @param scope the plan scope whose references this store holds
     * @throws IllegalArgumentException if the scope is not a plan scope
     */
    public ReferencesStore(JournalScope scope) {
        this.scope = Objects.requireNonNull(scope, "scope");
        if (scope.type() != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("The references store lives in a plan scope: " + scope.type());
        }
        this.statusStore = new WorkflowStatusStore(scope);
    }

    /**
     * Reads the store without a lock.
     *
     * @return the record; empty when the plan holds none yet
     * @throws StoreRefusal if the store is in another format version or unreadable
     */
    public Optional<ReferencesRecord> snapshot() {
        var file = store();
        return StoreSnapshot.read(file).content().map(document -> ReferencesCodec.read(file, document));
    }

    /**
     * Writes the record, refusing a change of {@code declared_files} once the outline gate has passed.
     * <p>
     * Whether the gate has passed is read from the plan's status ({@code mcp/status.json}) as the caller's transaction
     * would write it, under the lock the transaction holds; no caller states it. The gate has passed when the plan is
     * in a phase after {@code phase-3-outline} (only the gate, or the approval of its review, leads into Phase 4), when
     * the plan has taken a {@code loop_back_outline} ({@code outline_loop_backs} above 0: it left Phase 4, which it
     * entered through the gate), or when its current state or a calling state of its call stack is the outline review
     * or the review's router, which only a passed gate reaches. A changed {@code declared_files} of a plan without a
     * status document is refused as well: nothing durable then says the gate is still ahead.
     *
     * @param transaction the open transaction of the plan scope
     * @param next        the record to write
     * @return the written record or the refusal; a refusal stages nothing
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the transaction belongs to another scope
     * @throws StoreRefusal             if the references record or the plan's status is unreadable
     */
    public WriteResult write(ScopeTransaction transaction, ReferencesRecord next) {
        requireOwnScope(transaction);
        Objects.requireNonNull(next, "next");
        var current = snapshot();
        if (current.isEmpty()) {
            transaction.create(STORE_PATH, ReferencesCodec.write(next));
            return new Written(next);
        }
        if (!current.get().declaredFiles().equals(next.declaredFiles())) {
            var status = statusStore.read(transaction);
            if (status.isEmpty()) {
                return new Refused("plan_status_absent",
                        "declared_files is not changed for a plan without a status: nothing records that "
                                + "outline.gate is still ahead");
            }
            if (outlineGatePassed(status.get())) {
                return new Refused("declared_files_immutable",
                        "declared_files is immutable once outline.gate passed; only the re-derive entry may change it");
            }
        }
        transaction.replace(STORE_PATH, ReferencesCodec.write(next));
        return new Written(next);
    }

    private static boolean outlineGatePassed(WorkflowStatus status) {
        return !PHASES_UP_TO_THE_GATE.contains(status.phase())
                || status.outlineLoopBacks() > 0
                || status.outlineReviewRevisions() > 0
                || STATES_BEHIND_THE_GATE.contains(status.state())
                || status.callStack().stream()
                .anyMatch(frame -> STATES_BEHIND_THE_GATE.contains(frame.callerStateId()));
    }

    /**
     * The one sanctioned re-derivation of {@code declared_files} after the outline gate passed, called by
     * {@code replan.apply} and by the re-gate after a loop-back to the outline. It changes {@code declared_files} and
     * {@code derived_files} only: the record written is the stored one with these two members of {@code next}, and a
     * {@code next} that differs from the stored record in {@code captured_changes}, {@code unplanned_changes},
     * {@code realized_files}, {@code realized_renames} or {@code realized_state} is refused, naming the members.
     *
     * @param transaction the open transaction of the plan scope
     * @param next        the stored record with the re-derived declared and derived files
     * @param origin      the sanctioned caller, named in the refusal
     * @return the written record or the refusal; a refusal stages nothing
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the transaction belongs to another scope
     * @throws StoreRefusal             if the references record is unreadable
     */
    public WriteResult rederiveDeclaredFiles(ScopeTransaction transaction, ReferencesRecord next,
            RederiveOrigin origin) {
        requireOwnScope(transaction);
        Objects.requireNonNull(next, "next");
        Objects.requireNonNull(origin, "origin");
        var current = snapshot();
        if (current.isEmpty()) {
            return new Refused("references_absent",
                    "no references record exists for the re-derive of the caller " + origin.callerName());
        }
        var stored = current.get();
        var changed = membersOutsideTheFootprint(stored, next);
        if (!changed.isEmpty()) {
            return new Refused("rederive_changes_other_members",
                    ("the re-derive of the caller %s changes declared_files and derived_files only; "
                            + "the record differs in %s").formatted(origin.callerName(), String.join(", ", changed)));
        }
        var updated = stored.withFootprint(next.declaredFiles(), next.derivedFiles());
        transaction.replace(STORE_PATH, ReferencesCodec.write(updated));
        return new Written(updated);
    }

    private static List<String> membersOutsideTheFootprint(ReferencesRecord stored, ReferencesRecord next) {
        var changed = new ArrayList<String>();
        if (!Objects.equals(stored.capturedChanges(), next.capturedChanges())) {
            changed.add("captured_changes");
        }
        if (!stored.unplannedChanges().equals(next.unplannedChanges())) {
            changed.add("unplanned_changes");
        }
        if (!stored.realizedFiles().equals(next.realizedFiles())) {
            changed.add("realized_files");
        }
        if (!stored.realizedRenames().equals(next.realizedRenames())) {
            changed.add("realized_renames");
        }
        if (!stored.realizedState().equals(next.realizedState())) {
            changed.add("realized_state");
        }
        return changed;
    }

    /**
     * Persists the realized capture, keeping the declared, derived and unplanned members of the current record.
     *
     * @param transaction    the open transaction of the plan scope
     * @param realizedFiles  the realized files
     * @param realizedRenames the realized rename pairs
     * @param realizedState  the realized state
     * @return the written record or the refusal
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the transaction belongs to another scope
     */
    public WriteResult persistCapture(ScopeTransaction transaction, List<String> realizedFiles,
            List<ReferencesRecord.RealizedRename> realizedRenames,
            ReferencesRecord.RealizedState realizedState) {
        requireOwnScope(transaction);
        Objects.requireNonNull(realizedFiles, "realizedFiles");
        Objects.requireNonNull(realizedRenames, "realizedRenames");
        Objects.requireNonNull(realizedState, "realizedState");
        var current = snapshot();
        if (current.isEmpty()) {
            return new Refused("references_absent", "no references record exists to persist the capture into");
        }
        var updated = current.get().withRealized(realizedFiles, realizedRenames, realizedState);
        transaction.replace(STORE_PATH, ReferencesCodec.write(updated));
        return new Written(updated);
    }

    /** @return the store file, absolute and normalized */
    public Path store() {
        return scope.resolve(STORE_PATH);
    }

    private void requireOwnScope(ScopeTransaction transaction) {
        Objects.requireNonNull(transaction, "transaction");
        if (!transaction.scope().equals(scope)) {
            throw new IllegalArgumentException("The references store is written by the plan's own transaction: "
                    + scope.scopeId());
        }
    }
}
