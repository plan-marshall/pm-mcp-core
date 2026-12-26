/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.kit.KitChange;
import de.planmarshall.core.kit.KitLevel;
import de.planmarshall.core.kit.KitLevelOperations;
import de.planmarshall.core.kit.KitOffer;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.runtime.start.PosixModes;

/**
 * An epic's selection of the kit, {@code epics/<epic_id>/kit.json} of the project's machine store under the epic's lock
 * (PM-SKILL-6; Kits § The Levels, Epic), written by a transaction of the epic's scope, whose digest sidecar covers it. It is the operator's choice for one machine and never part of the epic's
 * git-tracked ledger. Only the operator's act writes it, and a write names the {@code revision} the operator saw.
 * <p>
 * An epic without the file works with the project's whitelist. A recorded selection is narrowed again at every reading,
 * so an item the project denied afterwards is not in the epic either.
 *
 * @since 0.1
 */
public final class EpicSelectionStore {

    /** The name of the file in the epic's directory. */
    public static final String FILE_NAME = "kit.json";

    private final JournalScope scope;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;

    /**
     * What a read or a write found.
     *
     * @param kit      the recorded selection, or {@code null} where the epic made no choice
     * @param revision the document's revision; {@code 0} without a document
     * @since 0.1
     */
    public record Selection(@Nullable ProjectKit kit, long revision) {

        /** @return the recorded selection; empty where the epic works with the project's whitelist */
        public Optional<ProjectKit> kitValue() {
            return Optional.ofNullable(kit);
        }

        /**
         * @param project what the epic's project has in effect
         * @param offer   what the machine offers the project
         * @return what the epic has in effect
         */
        public KitLevel level(KitLevel project, KitOffer offer) {
            return KitLevel.ofEpic(kit, project, offer);
        }
    }

    /**
     * What a write did.
     *
     * @since 0.1
     */
    public sealed interface Outcome {

        /**
         * The selection was written.
         *
         * @param selection the selection as it was written
         * @since 0.1
         */
        record Written(Selection selection) implements Outcome {

            /** @throws NullPointerException if the selection is {@code null} */
            public Written {
                Objects.requireNonNull(selection, "selection");
            }
        }

        /**
         * The selection picks what the project does not offer, or breaks a rule of a level; nothing was written.
         *
         * @param refusal the refusal
         * @since 0.1
         */
        record Refused(KitChange.Refused refusal) implements Outcome {

            /** @throws NullPointerException if the refusal is {@code null} */
            public Refused {
                Objects.requireNonNull(refusal, "refusal");
            }
        }
    }

    /**
     * @param epicScope   the epic's machine scope, {@link JournalScope#epic}
     * @param lockManager the lock manager of the runtime
     * @param auditSink   where the audit records of the scope transaction are handed over
     * @param clock       the clock of the scope transaction
     * @throws IllegalArgumentException if the scope is not an epic scope
     */
    public EpicSelectionStore(JournalScope epicScope, LockManager lockManager, AuditSink auditSink, Clock clock) {
        this.scope = Objects.requireNonNull(epicScope, "epicScope");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (epicScope.type() != JournalScopeType.EPIC) {
            throw new IllegalArgumentException("An epic's selection lies in an epic scope: " + epicScope.pathBase());
        }
    }

    /**
     * Reads the selection without a lock.
     *
     * @return the selection
     * @throws StoreRefusal         if the document is unreadable, of another format version or breaks a rule of the value
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public Selection read() {
        return StoreSnapshot.read(store()).content().map(this::parse).orElseGet(() -> new Selection(null, 0L));
    }

    /**
     * Writes a selection that adds nothing the project does not offer. What the recorded selection names already stays
     * allowed in the document, also where the project denied it since: it is out of effect, and stops no other change.
     *
     * @param selection the selection
     * @param project   what the epic's project has in effect
     * @param offer     what the machine offers the project
     * @param revision  the revision the operator saw
     * @return the written selection, or why it was refused
     * @throws SettingsConflict     if the document holds another revision, with the current {@link Selection}
     * @throws StoreRefusal         if the selection breaks a rule of the value; nothing is written
     * @throws IllegalStateException if the epic's scope has a journal its recovery has not closed; nothing is written
     * @throws UncheckedIOException if the document cannot be read or written
     */
    public Outcome write(ProjectKit selection, KitLevel project, KitOffer offer, long revision) {
        Objects.requireNonNull(selection, "selection");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var current = read();
            if (current.revision() != revision) {
                throw new SettingsConflict(store(), revision, current.revision(), current);
            }
            var refusal = KitLevelOperations.check(current.kitValue().orElseGet(() -> ProjectKit.ofItems(List.of())),
                    selection, offer.forEpic(project));
            if (refusal.isPresent()) {
                return new Outcome.Refused(refusal.get());
            }
            var written = EpicSelectionCodec.write(new EpicSelectionCodec.Document(selection, revision + 1));
            // Read back first, so that the store never holds what it would refuse to read.
            var next = parse(written);
            createDirectories();
            var scopeTransaction = ScopeTransaction.open(transaction, scope, auditSink, clock);
            scopeTransaction.replace(FILE_NAME, written);
            scopeTransaction.commit();
            return new Outcome.Written(next);
        }
    }

    private Path store() {
        return scope.pathBase().resolve(FILE_NAME);
    }

    private Selection parse(byte[] content) {
        var document = EpicSelectionCodec.read(store(), content);
        return new Selection(document.kit(), document.revision());
    }

    private void createDirectories() {
        try {
            Files.createDirectories(scope.journalFile().getParent(), PosixModes.directoryAttribute());
        } catch (IOException e) {
            throw new UncheckedIOException("The epic's directory cannot be created: " + scope.pathBase(), e);
        }
    }
}
