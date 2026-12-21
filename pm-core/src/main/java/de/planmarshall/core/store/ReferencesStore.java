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
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The reader and writer of a plan's {@code references.json} ({@link ReferencesRecord}, {@link ReferencesCodec}) as a
 * target of the plan's {@link ScopeTransaction}.
 * <p>
 * {@code declared_files} is immutable once {@code outline.gate} passed: {@link #write} refuses a record that changes
 * it after the gate, and the one sanctioned entry {@link #rederiveDeclaredFiles} replaces it for the two callers
 * {@code replan.apply} and the re-gate after a loop-back. The realized capture is persisted apart through
 * {@link #persistCapture}, which leaves the declared, derived and unplanned members unchanged.
 *
 * @since 0.1
 */
public final class ReferencesStore {

    /** The store path below the plan's path base. */
    public static final String STORE_PATH = "references.json";

    /** Whether the outline gate has passed for the write. */
    public enum GateState {
        /** The write precedes the outline gate. */
        BEFORE_OUTLINE_GATE,
        /** The write follows the passed outline gate. */
        AFTER_OUTLINE_GATE
    }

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

    private final JournalScope scope;

    /**
     * @param scope the plan scope whose references this store holds
     * @throws IllegalArgumentException if the scope is not a plan scope
     */
    public ReferencesStore(JournalScope scope) {
        this.scope = Objects.requireNonNull(scope, "scope");
        if (scope.type() != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("The references store lives in a plan scope: " + scope.type());
        }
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
     * Writes the record, refusing a change of {@code declared_files} after the outline gate passed.
     *
     * @param transaction the open transaction of the plan scope
     * @param next        the record to write
     * @param gate        whether the outline gate has passed
     * @return the written record or the refusal; a refusal stages nothing
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the transaction belongs to another scope
     */
    public WriteResult write(ScopeTransaction transaction, ReferencesRecord next, GateState gate) {
        requireOwnScope(transaction);
        Objects.requireNonNull(next, "next");
        Objects.requireNonNull(gate, "gate");
        var current = snapshot();
        if (current.isPresent() && gate == GateState.AFTER_OUTLINE_GATE
                && !current.get().declaredFiles().equals(next.declaredFiles())) {
            return new Refused("declared_files_immutable",
                    "declared_files is immutable once outline.gate passed; only the re-derive entry may change it");
        }
        if (current.isEmpty()) {
            transaction.create(STORE_PATH, ReferencesCodec.write(next));
        } else {
            transaction.replace(STORE_PATH, ReferencesCodec.write(next));
        }
        return new Written(next);
    }

    /**
     * The one sanctioned re-derivation of {@code declared_files} after the outline gate passed, called by
     * {@code replan.apply} and by the re-gate after a loop-back to the outline.
     *
     * @param transaction the open transaction of the plan scope
     * @param next        the record carrying the re-derived declared files
     * @param origin      the sanctioned caller
     * @return the written record or the refusal
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the transaction belongs to another scope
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
        transaction.replace(STORE_PATH, ReferencesCodec.write(next));
        return new Written(next);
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
