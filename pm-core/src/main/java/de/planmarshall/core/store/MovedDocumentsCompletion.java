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

import org.jspecify.annotations.Nullable;

import de.cuioss.tools.logging.CuiLogger;

import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.RemovalRequest;

/**
 * Makes the document moves of a start final, once its plan or epic exists (State Catalogue § Documents as a Source).
 * It is the only deletion of the operator's files the runtime makes:
 * <ul>
 * <li>Nothing is deleted while the pending entry of the move exists, nor by a record edited outside a transaction.</li>
 * <li>An original git does not track is deleted only while it is a regular file with the recorded digest and the new
 * scope holds its copy, whose directories are forced to disk before the first deletion.</li>
 * <li>An original git tracked when it was stored is never deleted here. It stays in the record and is answered as the
 * request of the short landing {@code git.land-removal}, until {@link #removalEnded} takes it out.</li>
 * </ul>
 * Whether git tracks a file is what the intake recorded. An untracked original the operator committed while the start
 * was open is deleted like any other: its content is unchanged, so git and the new scope both hold it, and git shows the
 * deletion.
 * <p>
 * A stop before the record is written again leaves the originals, or some of them, and the record: the completion runs
 * again and finds the deleted ones gone. An original that is kept is logged and leaves the record as well, so that a
 * later start never deletes a file the operator went on working with.
 *
 * @since 0.1
 */
public final class MovedDocumentsCompletion {

    private static final CuiLogger LOGGER = new CuiLogger(MovedDocumentsCompletion.class);

    private static final String CHANGED = "it is not the file that was stored any more";
    private static final String NO_COPY = "the new scope holds no copy of it";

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
            /** The pending entry of the move still exists. */
            ENTRY_EXISTS,
            /** The record differs from the digest its transaction wrote; it is logged. */
            RECORD_EDITED,
            /** The copies could not be forced to disk; it is logged. */
            NOT_DURABLE,
            /** A store could not be read or written; it is logged, and the new scope exists all the same. */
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
     *
     * @param transaction the lock transaction
     * @param scope       the plan or the epic the start created
     * @param sources     the directory that holds the scope's sources: {@code sources/} of a plan, of an epic the one
     *                    of its ledger
     * @return what was done; a store that cannot be read or written holds the move and fails no caller, because the new
     *         scope is committed by then
     */
    public Outcome complete(LockTransaction transaction, JournalScope scope, Path sources) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(sources, "sources");
        try {
            return completeRecorded(transaction, scope, sources);
        } catch (StoreRefusal | UncheckedIOException e) {
            LOGGER.warn(e, CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD, scope.scopeId(),
                    "a store could not be read or written");
            return new Held(Held.Cause.FAILED);
        }
    }

    private Outcome completeRecorded(LockTransaction transaction, JournalScope scope, Path sources) {
        if (!Files.exists(scope.resolve(MovedDocuments.FILE_NAME), LinkOption.NOFOLLOW_LINKS)) {
            return new NothingMoved();
        }
        if (!(ScopeIntegrity.verify(transaction, scope, MovedDocuments.FILE_NAME,
                auditSink) instanceof ScopeIntegrity.Verified)) {
            LOGGER.warn(CoreLogMessages.WARN.MOVED_DOCUMENTS_HELD, scope.scopeId(),
                    "their record was edited outside the runtime");
            return new Held(Held.Cause.RECORD_EDITED);
        }
        var moved = MovedDocuments.of(scope).orElseThrow();
        if (Files.exists(entries.store(moved.entryId()), LinkOption.NOFOLLOW_LINKS)) {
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
        var gone = new ArrayList<String>();
        var kept = new ArrayList<String>();
        for (var document : untracked) {
            (delete(document, sources, manifest) ? gone : kept).add(document.original());
        }
        rewrite(transaction, scope, new MovedDocuments(moved.entryId(), moved.tracked()));
        return new Completed(moved.removal(), gone, kept);
    }

    /**
     * Takes the tracked originals out of the record, once the short landing that removes them ended, whatever it kept.
     *
     * @param transaction the lock transaction, which holds the lock of the scope
     * @param scope       the plan or the epic
     */
    public void removalEnded(LockTransaction transaction, JournalScope scope) {
        Objects.requireNonNull(transaction, "transaction");
        var moved = MovedDocuments.of(scope);
        if (moved.isPresent() && !moved.get().tracked().isEmpty()) {
            rewrite(transaction, scope, new MovedDocuments(moved.get().entryId(), moved.get().untracked()));
        }
    }

    private void rewrite(LockTransaction transaction, JournalScope scope, MovedDocuments left) {
        var write = ScopeTransaction.open(transaction, scope, auditSink, clock);
        if (left.documents().isEmpty()) {
            write.delete(MovedDocuments.FILE_NAME);
        } else {
            write.replace(MovedDocuments.FILE_NAME, left.write());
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

    /** @return whether the original is gone: deleted now, or by someone else before; a kept one is logged */
    private static boolean delete(MovedDocuments.Document document, Path sources, SourceManifest manifest) {
        var stored = MovedDocuments.storedFile(manifest, document);
        if (stored.isEmpty() || !holdsCopy(sources, stored.get())) {
            LOGGER.warn(CoreLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED, document.original(), NO_COPY);
            return false;
        }
        var original = Path.of(document.original());
        try {
            if (!holds(original, stored.get())) {
                LOGGER.warn(CoreLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED, original, CHANGED);
                return false;
            }
            Files.deleteIfExists(original);
            return true;
        } catch (NoSuchFileException _) {
            // Gone already: nothing is left where it was. An original that cannot be reached is logged below
            return true;
        } catch (IOException e) {
            LOGGER.warn(e, CoreLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED, original, e.getMessage());
            return false;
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
