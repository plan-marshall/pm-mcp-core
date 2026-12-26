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

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.RemovalRequest;

/**
 * Makes the document moves of a start final, once its plan or epic exists (State Catalogue § Documents as a Source).
 * It is the only deletion of the operator's files the runtime makes:
 * <ul>
 * <li>Nothing is deleted while the pending entry of the move exists, nor by a record edited outside a transaction.</li>
 * <li>An original git does not track is deleted only while it is a regular file with the recorded digest at its
 * recorded real path, so that no directory above it became a link, and the new scope holds its copy, whose directories
 * are forced to disk before the first deletion.</li>
 * <li>An original git tracked when it was stored is never deleted here. It stays in the record and is answered as the
 * request of the short landing {@code git.land-removal}, until {@link #removalEnded} takes it out.</li>
 * </ul>
 * Whether git tracks a file is what the intake recorded. An untracked original the operator committed while the start
 * was open is deleted like any other: its content is unchanged, so git and the new scope both hold it, and git shows the
 * deletion.
 * <p>
 * A stop before the record is written again leaves the originals, or some of them, and the record: the completion runs
 * again and finds the deleted ones gone. An original that must be kept at the first look leaves the record before the
 * first deletion, one found changed only when its own turn comes, or that cannot be deleted, with the last write. Each is
 * logged after it left, so that no later start deletes a file that was named as kept.
 *
 * @since 0.1
 */
public final class MovedDocumentsCompletion {

    private static final CuiLogger LOGGER = new CuiLogger(MovedDocumentsCompletion.class);

    private static final String CHANGED = "it is not the file that was stored any more";
    private static final String NO_COPY = "the new scope holds no copy of it";
    private static final String ELSEWHERE = "a directory above it became a link";

    private final PendingEntryStore entries;
    private final AuditSink auditSink;
    private final Clock clock;
    private final DirectoryForce force;

    /**
     * @param workspace the workspace scope of the project, which holds the pending entries
     * @param auditSink the sink of the transactions
     * @param clock     their clock
     * @throws IllegalArgumentException if the scope is no workspace scope
     */
    public MovedDocumentsCompletion(JournalScope workspace, AuditSink auditSink, Clock clock) {
        this(workspace, auditSink, clock, SyncedFiles::forceDirectory);
    }

    MovedDocumentsCompletion(JournalScope workspace, AuditSink auditSink, Clock clock, DirectoryForce force) {
        this.entries = new PendingEntryStore(workspace);
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.force = Objects.requireNonNull(force, "force");
    }

    /**
     * What a completion did.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits NothingMoved, Held, Completed {
    }

    /**
     * The start moved no document, or every move is complete.
     *
     * @since 0.1
     */
    public record NothingMoved() implements Outcome {
    }

    /**
     * Nothing is deleted now and the record stays: the next start of the runtime completes the move.
     *
     * @param cause why
     * @since 0.1
     */
    public record Held(Cause cause) implements Outcome {

        /** Why a move is not completed now. */
        public enum Cause {
            /** The pending entry of the move still exists; it is logged. */
            ENTRY_EXISTS,
            /** The record differs from the digest its transaction wrote; it is logged. */
            RECORD_EDITED,
            /** The copies could not be forced to disk; it is logged. */
            NOT_DURABLE,
            /**
             * A store could not be read or written, or an earlier write of the scope still waits for its audit record;
             * it is logged, and the new scope exists all the same.
             */
            FAILED
        }

        /** @throws NullPointerException if the cause is {@code null} */
        public Held {
            Objects.requireNonNull(cause, "cause");
        }
    }

    /**
     * The untracked originals are deleted.
     *
     * @param removal the originals git tracks, for the short landing {@code git.land-removal}; empty when there is none
     * @param gone    the untracked originals that are gone, deleted now or by someone else before
     * @param kept    the untracked originals that were kept, each logged
     * @since 0.1
     */
    public record Completed(RemovalRequest removal, List<String> gone, List<String> kept) implements Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Completed {
            Objects.requireNonNull(removal, "removal");
            gone = List.copyOf(Objects.requireNonNull(gone, "gone"));
            kept = List.copyOf(Objects.requireNonNull(kept, "kept"));
        }
    }

    /**
     * Completes the moves of one start. The caller holds the workspace lock, so that the entry cannot come back, and
     * the lock of the scope.
     * <p>
     * It is also how a caller finds the removal request again after a restart: the request of a {@link Completed} comes
     * from a verified record whose entry is gone, which {@link MovedDocuments#of} does not check.
     *
     * @param transaction the lock transaction
     * @param scope       the plan or the epic the start created
     * @param sources     the directory that holds the scope's sources: {@code sources/} of a plan, of an epic the one
     *                    of its ledger
     * @return what was done; a store that cannot be read or written holds the move and fails no caller, because the new
     *         scope is committed by then
     */
    public Outcome complete(LockTransaction transaction, JournalScope scope, Path sources) {
        return complete(transaction, scope, sources, null);
    }

    /**
     * Completes the moves of a start that a stop left open, as {@link #complete(LockTransaction, JournalScope, Path)}
     * does, for a {@link CrossScopeReconciler}: the transaction that takes the untracked originals out of the record owes
     * the record of the reconciliation, so the one is never on disk without the other.
     *
     * @param transaction    the lock transaction
     * @param scope          the plan or the epic the start created
     * @param sources        the directory that holds the scope's sources
     * @param reconciliation the reconciliation to record; {@code null} for the completion of the creation itself
     * @return what was done; nothing was recorded unless it is a {@link Completed} that names an untracked original
     */
    public Outcome complete(LockTransaction transaction, JournalScope scope, Path sources,
            CrossScopeReconciler.@Nullable Reconciliation reconciliation) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(sources, "sources");
        try {
            return completeRecorded(transaction, scope, sources, reconciliation);
        } catch (StoreRefusal | UncheckedIOException | JournalScope.SymbolicLinkRefusal e) {
            warnUnusable(scope, e);
            return new Held(Held.Cause.FAILED);
        }
    }

    private static void warnUnusable(JournalScope scope, RuntimeException failure) {
        LOGGER.warn(failure, CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD, scope.scopeId(),
                "a store could not be read or written");
    }

    private Outcome completeRecorded(LockTransaction transaction, JournalScope scope, Path sources,
            CrossScopeReconciler.@Nullable Reconciliation reconciliation) {
        if (!Files.exists(scope.resolve(MovedDocuments.FILE_NAME), LinkOption.NOFOLLOW_LINKS)) {
            return new NothingMoved();
        }
        var recorded = recorded(transaction, scope);
        if (recorded.isEmpty()) {
            return new Held(Held.Cause.RECORD_EDITED);
        }
        if (journalPending(scope)) {
            return new Held(Held.Cause.FAILED);
        }
        var moved = recorded.get();
        if (Files.exists(entries.store(moved.entryId()), LinkOption.NOFOLLOW_LINKS)) {
            LOGGER.warn(CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD, scope.scopeId(),
                    "the pending entry of their start still exists");
            return new Held(Held.Cause.ENTRY_EXISTS);
        }
        var untracked = moved.untracked();
        if (untracked.isEmpty()) {
            return new Completed(moved.removal(), List.of(), List.of());
        }
        try {
            forceDirectories(sources);
        } catch (IOException e) {
            LOGGER.warn(e, CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD, scope.scopeId(),
                    "their copies could not be forced to disk");
            return new Held(Held.Cause.NOT_DURABLE);
        }
        var manifest = manifest(sources);
        var kept = new ArrayList<Kept>();
        var deletable = new ArrayList<MovedDocuments.Document>();
        for (var document : untracked) {
            keeping(document, sources, manifest).ifPresentOrElse(kept::add, () -> deletable.add(document));
        }
        if (!kept.isEmpty() && !deletable.isEmpty()) {
            // The kept ones leave the record before the first deletion: a stop from here on brings none of them back
            var left = Stream.concat(moved.tracked().stream(), deletable.stream()).toList();
            rewrite(transaction, scope, new MovedDocuments(moved.entryId(), left), null);
            kept.forEach(Kept::log);
            if (journalPending(scope)) {
                return new Held(Held.Cause.FAILED);
            }
        }
        var gone = new ArrayList<String>();
        var keptNow = new ArrayList<Kept>();
        for (var document : deletable) {
            delete(document, sources, manifest).ifPresentOrElse(keptNow::add, () -> gone.add(document.original()));
        }
        rewrite(transaction, scope, new MovedDocuments(moved.entryId(), moved.tracked()), reconciliation);
        // Logged once its record says so; without a deletable one, no transaction before this one did
        (deletable.isEmpty() ? kept : keptNow).forEach(Kept::log);
        return new Completed(moved.removal(), gone,
                Stream.concat(kept.stream(), keptNow.stream()).map(Kept::original).toList());
    }

    /**
     * The record of a scope, from the bytes its digest was verified for; the digest first, because an edited record may
     * not even parse. Empty and logged if it was edited outside a transaction. It may be acted on only while no earlier
     * write of the scope waits for its audit record, because no further one is possible until the recovery closed it.
     */
    private Optional<MovedDocuments> recorded(LockTransaction transaction, JournalScope scope) {
        var content = ScopeIntegrity.verify(transaction, scope, MovedDocuments.FILE_NAME,
                auditSink) instanceof ScopeIntegrity.Verified verified ? verified.content(scope)
                : Optional.<byte[]>empty();
        if (content.isEmpty()) {
            LOGGER.warn(CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD, scope.scopeId(),
                    "their record was edited outside the runtime");
        }
        return content.map(document -> MovedDocuments.read(scope.resolve(MovedDocuments.FILE_NAME), document));
    }

    private static boolean journalPending(JournalScope scope) {
        if (!Files.exists(scope.journalFile(), LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        LOGGER.warn(CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD, scope.scopeId(),
                "an earlier write of the scope is not closed yet");
        return true;
    }

    /**
     * Takes the tracked originals out of the record, once the short landing that removes them ended, whatever it kept. A
     * record that was edited outside a transaction or cannot be read, or whose scope has a write to recover, stays as it
     * is and is logged: the next {@link #complete} answers for it.
     *
     * @param transaction the lock transaction, which holds the lock of the scope
     * @param scope       the plan or the epic
     */
    public void removalEnded(LockTransaction transaction, JournalScope scope) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(scope, "scope");
        try {
            if (!Files.exists(scope.resolve(MovedDocuments.FILE_NAME), LinkOption.NOFOLLOW_LINKS)) {
                return;
            }
            var moved = recorded(transaction, scope);
            if (moved.isPresent() && !moved.get().tracked().isEmpty() && !journalPending(scope)) {
                rewrite(transaction, scope, new MovedDocuments(moved.get().entryId(), moved.get().untracked()), null);
            }
        } catch (StoreRefusal | UncheckedIOException | JournalScope.SymbolicLinkRefusal e) {
            warnUnusable(scope, e);
        }
    }

    private void rewrite(LockTransaction transaction, JournalScope scope, MovedDocuments left,
            CrossScopeReconciler.@Nullable Reconciliation reconciliation) {
        var write = ScopeTransaction.open(transaction, scope, auditSink, clock);
        if (left.documents().isEmpty()) {
            write.delete(MovedDocuments.FILE_NAME);
        } else {
            write.replace(MovedDocuments.FILE_NAME, left.write());
        }
        if (reconciliation != null) {
            OrderedWrite.oweReconciled(write, reconciliation);
        }
        write.commit();
    }

    /**
     * Forces every directory of the copies and every directory above them: the commit of the new scope forced the
     * directories of its files alone, and a copy whose directory a stop of the host takes with it is none.
     */
    private void forceDirectories(Path sources) throws IOException {
        Files.walkFileTree(sources, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult postVisitDirectory(Path directory,
                    @Nullable IOException failure) throws IOException {
                if (failure != null) {
                    throw failure;
                }
                force.force(directory);
                return FileVisitResult.CONTINUE;
            }
        });
        // The directory of the scope holds the entry of sources/, and the one above it the entry of the scope: a failure
        // there is no directory of somebody else, so it holds the move
        var scopeDirectory = sources.toAbsolutePath().getParent();
        force.force(scopeDirectory);
        force.force(scopeDirectory.getParent());
        SyncedFiles.forceAbove(scopeDirectory.getParent(), force);
    }

    private static SourceManifest manifest(Path sources) {
        var file = sources.resolve(SourceManifestCodec.FILE_NAME);
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            return SourceManifestCodec.read(file, in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("The manifest of the sources cannot be read: " + file, e);
        }
    }

    /** An original that stays where it is, with the reason and the failure to log. */
    private record Kept(String original, String reason, @Nullable IOException failure) {

        void log() {
            if (failure == null) {
                LOGGER.warn(CoreLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED, original, reason);
            } else {
                LOGGER.warn(failure, CoreLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED, original, reason);
            }
        }
    }

    /** Why the original must be kept; empty for one that may be deleted and for one that is gone already. */
    private static Optional<Kept> keeping(MovedDocuments.Document document, Path sources, SourceManifest manifest) {
        var stored = MovedDocuments.storedFile(manifest, document);
        if (stored.isEmpty() || !holdsCopy(sources, stored.get())) {
            return Optional.of(new Kept(document.original(), NO_COPY, null));
        }
        try {
            var original = Path.of(document.original());
            if (!holds(original, stored.get())) {
                return Optional.of(new Kept(document.original(), CHANGED, null));
            }
            // The intake recorded the real path: a file that resolves elsewhere now is not the one the operator picked
            return original.toRealPath().equals(original) ? Optional.empty()
                    : Optional.of(new Kept(document.original(), ELSEWHERE, null));
        } catch (NoSuchFileException _) {
            // Gone already: nothing is left where it was
            return Optional.empty();
        } catch (IOException e) {
            return Optional.of(new Kept(document.original(), String.valueOf(e.getMessage()), e));
        }
    }

    /** Deletes the original after a last look at it; empty when it is gone, now or before, otherwise why it stays. */
    private static Optional<Kept> delete(MovedDocuments.Document document, Path sources, SourceManifest manifest) {
        var keeping = keeping(document, sources, manifest);
        if (keeping.isPresent()) {
            return keeping;
        }
        try {
            Files.deleteIfExists(Path.of(document.original()));
            return Optional.empty();
        } catch (IOException e) {
            return Optional.of(new Kept(document.original(), String.valueOf(e.getMessage()), e));
        }
    }

    private static boolean holdsCopy(Path sources, SourceManifest.SourceFile stored) {
        try {
            PendingEntryCreation.verified(sources, stored);
            return true;
        } catch (StoreRefusal _) {
            return false;
        }
    }

    /**
     * @return whether the file is a regular file with the stored content, read without following a link
     * @throws NoSuchFileException if the file is gone
     */
    private static boolean holds(Path file, SourceManifest.SourceFile stored) throws IOException {
        var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile() || attributes.size() != stored.size()) {
            return false;
        }
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            return stored.sha256().equals(StoreDigest.of(in.readAllBytes()).sha256());
        }
    }
}
