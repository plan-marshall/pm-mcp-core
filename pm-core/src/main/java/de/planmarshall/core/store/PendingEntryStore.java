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
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.random.RandomGenerator;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockTransaction;

/**
 * The pending entries {@code pending/<entry_id>/} of a project's workspace scope (PM-CLIENT-1, PM-IMPL-7): one
 * directory per entry a client opens for a scope that does not exist yet, the state store of that entry's bootstrap.
 * <p>
 * The directory holds the record {@code entry.json} (its schema is {@code pending-entry.schema.json}), the source
 * directory {@code sources/} with its manifest {@code sources/sources.json}, the entry's question store
 * {@code questions.jsonl}, its decision store {@code decision-log.jsonl}, and the transcript {@code chat/} (Store
 * Schemas § Pending Entry). The directory, its record and its stores are created in one transaction of the workspace
 * scope when the entry is opened; every bootstrap transition replaces the record.
 * <p>
 * Every write is a target of the caller's {@link ScopeTransaction} of the workspace scope, which holds the workspace
 * lock: a store is created or replaced as a replace target and removed as a delete target, so it is journaled and the
 * digest sidecar of the workspace covers it. Allocating an id is a check-then-act on {@code pending/}: the id is drawn
 * at random and checked against the directories present and against the stores the same transaction already writes,
 * and the entry is created in that transaction under the same lock, so two concurrent entries never share a directory
 * (PM-WATCH-STORE-42). A read takes no lock; a caller that decides on what it read holds the workspace lock.
 * <p>
 * The listing of {@code pending/} names only the directories whose name parses as an entry id: anything else in the
 * directory is never an entry, and no sweep selects it. An entry never expires: nothing removes it by its age.
 * <p>
 * A digest mismatch of an entry's store pauses only that entry ({@link #verify}); the operator's {@code accept-edit} of
 * the store ({@link ScopeIntegrity#rebaseline}) re-baselines it, and the abandoning of the entry deletes its directory.
 * No other entry and no workspace workflow is affected.
 *
 * @since 0.1
 */
public final class PendingEntryStore {

    /** The directory of the pending entries below the path base of the workspace scope. */
    public static final String DIRECTORY = "pending";

    /** The record of an entry, inside the entry's directory. */
    public static final String RECORD = "entry.json";

    /** The source directory of an entry, inside the entry's directory. */
    public static final String SOURCES = "sources";

    /** The manifest of the source directory, relative to the entry's directory. */
    public static final String SOURCE_MANIFEST = SOURCES + "/sources.json";

    /** The question store of an entry, relative to the entry's directory. */
    public static final String QUESTIONS = "questions.jsonl";

    /** The decision store of an entry, relative to the entry's directory. */
    public static final String DECISION_LOG = "decision-log.jsonl";

    /**
     * The grant store of an entry, relative to the entry's directory: the grants given once, for this start. It is
     * written by the first grant ({@link GrantLog#ofEntry}) and not with the entry.
     */
    public static final String GRANTS = GrantLog.FILE_NAME;

    /** The transcript directory of an entry, relative to the entry's directory. */
    public static final String CHAT = "chat";

    /**
     * The record of the documents the start took by move, relative to the entry's directory. It is written by the first
     * move and not with the entry.
     */
    public static final String MOVED_DOCUMENTS = MovedDocuments.FILE_NAME;

    private static final byte[] EMPTY = new byte[0];

    /** The name of the entry argument, shared by the null checks. */
    private static final String ENTRY_ID_ARGUMENT = "entryId";
    private static final String TRANSACTION_ARGUMENT = "transaction";
    private static final String ENTRY_MISSING = "The pending entry %s does not exist";

    private final JournalScope scope;
    private final DirectoryForce force;

    /**
     * @param workspace the workspace scope of the project
     * @throws IllegalArgumentException if the scope is no workspace scope
     */
    public PendingEntryStore(JournalScope workspace) {
        this(workspace, SyncedFiles::forceDirectory);
    }

    /**
     * @param workspace the workspace scope of the project
     * @param force     forces a created directory; a test observes the forced directories here
     */
    PendingEntryStore(JournalScope workspace, DirectoryForce force) {
        this.force = Objects.requireNonNull(force, "force");
        this.scope = Objects.requireNonNull(workspace, "workspace");
        if (workspace.type() != JournalScopeType.WORKSPACE) {
            throw new IllegalArgumentException("Pending entries belong to the workspace scope, not to "
                    + workspace.type().wireName());
        }
    }

    /** @return the directory {@code pending/}, absolute and normalized */
    public Path directoryPath() {
        return scope.resolve(DIRECTORY);
    }

    /**
     * @param entryId an entry
     * @return the entry's directory, absolute and normalized
     */
    public Path entryDirectory(EntryId entryId) {
        return scope.resolve(directoryPath(entryId));
    }

    /**
     * @param entryId an entry
     * @return the directory of the entry, relative to the path base of the workspace
     */
    public static String directoryPath(EntryId entryId) {
        return DIRECTORY + "/" + Objects.requireNonNull(entryId, ENTRY_ID_ARGUMENT).directoryName();
    }

    /**
     * @param entryId an entry
     * @return the record of the entry, absolute and normalized
     */
    public Path store(EntryId entryId) {
        return scope.resolve(storePath(entryId));
    }

    /**
     * @param entryId an entry
     * @return the path of the record relative to the path base of the workspace, as its journal and sidecar name it
     */
    public static String storePath(EntryId entryId) {
        return directoryPath(entryId) + "/" + RECORD;
    }

    /**
     * @param entryId an entry
     * @param member  a member of the entry's directory, relative to it
     * @return the path of the member relative to the path base of the workspace
     */
    public static String entryPath(EntryId entryId, String member) {
        return directoryPath(entryId) + "/" + Objects.requireNonNull(member, "member");
    }

    /**
     * @param entryId an entry
     * @return the source directory of the entry, absolute and normalized
     */
    public Path sourcesDirectory(EntryId entryId) {
        return scope.resolve(directoryPath(entryId) + "/" + SOURCES);
    }

    /**
     * Creates the parent directories of one file of the entry's source directory, refusing a path that passes through
     * a symbolic link below the source directory. Every directory is created one component at a time without following
     * links, so an intermediate symbolic link cannot make the caller create a directory outside the workspace.
     * <p>
     * The whole chain, from the file's directory up to the path base of the workspace, is forced to disk before the
     * method answers, whichever of its directories were there: the commit forces only the directory of each store, and
     * an earlier start that was cut off may have left a directory that was never forced.
     *
     * @param entryId          the entry
     * @param relativeToSources the file's path relative to the source directory, normalized
     * @throws IllegalArgumentException if the path is not normalized, lies outside the source directory, or an
     *                                  existing component is a symbolic link or not a directory
     * @throws UncheckedIOException     if a directory cannot be created or forced to disk
     */
    public void createSourceParent(EntryId entryId, String relativeToSources) {
        Objects.requireNonNull(entryId, ENTRY_ID_ARGUMENT);
        Objects.requireNonNull(relativeToSources, "relativeToSources");
        if (!JournalScope.isStorePath(relativeToSources)) {
            throw new IllegalArgumentException("'relativeToSources' is not a normalized source path: "
                    + relativeToSources);
        }
        var base = scope.resolve(entryPath(entryId, SOURCES));
        var store = scope.resolveWithoutLinks(entryPath(entryId, SOURCES + "/" + relativeToSources));
        var target = Objects.requireNonNull(store.getParent(), "parent");
        if (!target.startsWith(base)) {
            throw new IllegalArgumentException(
                    "The source parent %s leaves the source directory %s".formatted(target, base));
        }
        try {
            var current = base;
            var baseReal = ensureSourceBase(base);
            for (var segment : base.relativize(target)) {
                current = ensureSourceSegment(current.resolve(segment), baseReal, relativeToSources);
            }
            for (var created = target; created != null && created.startsWith(scope.pathBase());
                 created = created.getParent()) {
                force.force(created);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The source directory cannot be created: " + target, e);
        }
    }

    private Path ensureSourceBase(Path base) throws IOException {
        var created = false;
        if (!Files.exists(base, LinkOption.NOFOLLOW_LINKS)) {
            created = createDirectory(base);
        } else if (Files.isSymbolicLink(base)) {
            throw new JournalScope.SymbolicLinkRefusal(
                    "The source base is a symbolic link: " + base);
        } else if (!Files.isDirectory(base, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("The source base %s is not a directory".formatted(base));
        }
        var baseReal = base.toRealPath();
        if (!baseReal.startsWith(scope.pathBase().toRealPath())) {
            if (created) {
                deleteCreatedDirectory(base);
            }
            throw new JournalScope.SymbolicLinkRefusal(
                    "The source base %s lies outside the workspace".formatted(base));
        }
        return baseReal;
    }

    private static Path ensureSourceSegment(Path current, Path baseReal, String relativeToSources) throws IOException {
        if (Files.isSymbolicLink(current)) {
            throw new JournalScope.SymbolicLinkRefusal(
                    "Source path '%s' passes through the symbolic link %s".formatted(relativeToSources, current));
        }
        var created = false;
        if (!Files.exists(current, LinkOption.NOFOLLOW_LINKS)) {
            created = createDirectory(current);
        } else if (!Files.isDirectory(current, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("The source parent %s is not a directory".formatted(current));
        }
        if (!current.toRealPath().startsWith(baseReal)) {
            if (created) {
                deleteCreatedDirectory(current);
            }
            throw new JournalScope.SymbolicLinkRefusal(
                    "The source parent %s lies outside the source base".formatted(current));
        }
        return current;
    }

    private static void deleteCreatedDirectory(Path directory) throws IOException {
        if (Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            Files.deleteIfExists(directory);
        }
    }

    private static boolean createDirectory(Path directory) throws IOException {
        try {
            Files.createDirectory(directory);
            return true;
        } catch (FileAlreadyExistsException _) {
            if (Files.isSymbolicLink(directory) || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                throw new JournalScope.SymbolicLinkRefusal(
                        "The source parent is not a directory or is a symbolic link: " + directory);
            }
            return false;
        }
    }

    /**
     * @param entryId an entry
     * @return the manifest of the entry's source directory, absolute and normalized
     */
    public Path sourcesStore(EntryId entryId) {
        return scope.resolve(directoryPath(entryId) + "/" + SOURCE_MANIFEST);
    }

    /**
     * @param entryId an entry
     * @return the transcript directory of the entry, absolute and normalized
     */
    public Path chatDirectory(EntryId entryId) {
        return scope.resolve(directoryPath(entryId) + "/" + CHAT);
    }

    /**
     * Draws a fresh entry id: one that names no entry present and no entry the transaction already writes. The draw is
     * repeated on a collision. The id is free for the transaction that creates its directory under the same lock.
     *
     * @param transaction an open transaction of the workspace scope, which holds the workspace lock
     * @return a free entry id
     * @throws IllegalArgumentException if the transaction belongs to another scope
     */
    public EntryId allocate(ScopeTransaction transaction) {
        return allocate(transaction, null);
    }

    /**
     * @param random the source of the drawn digits; {@code null} for the secure default
     * @see #allocate(ScopeTransaction)
     */
    EntryId allocate(ScopeTransaction transaction, @Nullable RandomGenerator random) {
        requireOwnScope(transaction);
        EntryId candidate;
        do {
            candidate = random == null ? EntryId.random() : EntryId.random(random);
        } while (occupied(candidate) || transaction.isTarget(store(candidate)));
        return candidate;
    }

    /**
     * Adds a new entry as replace targets of a transaction of the workspace: its record, an empty manifest, its empty
     * question and decision stores. All of them are written when the caller commits; the directories of the entry, its
     * source directory and its transcript exist before the commit, as the directory of every store does.
     *
     * @param transaction an open transaction of the workspace scope
     * @param entry       the new record
     * @throws IllegalArgumentException if the transaction belongs to another scope, an entry of the id exists already,
     *                                  or one of its stores is a target of the transaction already
     * @throws IllegalStateException    if the transaction was committed
     */
    public void create(ScopeTransaction transaction, PendingEntryRecord entry) {
        create(transaction, entry, SourceManifest.empty());
    }

    /**
     * Adds a new entry with its manifest as replace targets of a transaction of the workspace.
     *
     * @param transaction an open transaction of the workspace scope
     * @param entry       the new record
     * @param sources     the manifest of its source directory
     * @see #create(ScopeTransaction, PendingEntryRecord)
     */
    public void create(ScopeTransaction transaction, PendingEntryRecord entry, SourceManifest sources) {
        requireOwnScope(transaction);
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(sources, SOURCES);
        if (occupied(entry.entryId())) {
            throw new IllegalArgumentException("The pending entry %s exists already".formatted(entry.entryId()));
        }
        prepareDirectories(entry.entryId());
        var contents = List.of(PendingEntryCodec.write(entry), SourceManifestCodec.write(sources), EMPTY, EMPTY);
        var paths = storePaths(entry.entryId());
        // The grant store and the record of the moved documents are written by their first use and not with the entry
        for (var index = 0; index < contents.size(); index++) {
            transaction.create(paths.get(index), contents.get(index));
        }
    }

    /**
     * Adds the new content of an existing entry's record as a replace target to a transaction of the workspace.
     *
     * @param transaction an open transaction of the workspace scope
     * @param entry       the record as it is to be written
     * @throws IllegalArgumentException if the transaction belongs to another scope, no entry of the id exists, or the
     *                                  record is a target of the transaction already
     * @throws IllegalStateException    if the transaction was committed
     */
    public void replace(ScopeTransaction transaction, PendingEntryRecord entry) {
        requireOwnScope(transaction);
        Objects.requireNonNull(entry, "entry");
        if (!exists(entry.entryId())) {
            throw new IllegalArgumentException(ENTRY_MISSING.formatted(entry.entryId()));
        }
        transaction.replace(storePath(entry.entryId()), PendingEntryCodec.write(entry));
    }

    /**
     * Adds the new content of an existing entry's manifest as a replace target to a transaction of the workspace. A
     * caller composing more than one manifest mutation reads, stages and commits one transaction at a time: two
     * transactions staged from one manifest snapshot would each replace the whole file and the later commit would drop
     * the earlier entry.
     *
     * @param transaction an open transaction of the workspace scope
     * @param entryId     the entry
     * @param sources     the manifest as it is to be written
     * @throws IllegalArgumentException if the transaction belongs to another scope, no entry of the id exists, or the
     *                                  manifest is a target of the transaction already
     * @throws IllegalStateException    if the transaction was committed
     */
    public void replaceSources(ScopeTransaction transaction, EntryId entryId, SourceManifest sources) {
        requireOwnScope(transaction);
        Objects.requireNonNull(entryId, ENTRY_ID_ARGUMENT);
        Objects.requireNonNull(sources, SOURCES);
        if (!exists(entryId)) {
            throw new IllegalArgumentException(ENTRY_MISSING.formatted(entryId));
        }
        transaction.replace(directoryPath(entryId) + "/" + SOURCE_MANIFEST, SourceManifestCodec.write(sources));
        var moved = readMovedDocuments(entryId);
        if (moved.isPresent()) {
            var held = moved.get().heldBy(sources);
            if (!held.equals(moved.get())) {
                writeMovedDocuments(transaction, held);
            }
        }
    }

    /**
     * Records documents the start takes by move, in the transaction that stores their copies. Nothing is deleted here:
     * {@link MovedDocumentsCompletion} does, after the creation. The record is added to as it was committed, so it is
     * called once in a transaction, with every document of the source.
     * <p>
     * An original that was moved before and stays this time leaves the record: the later pick decides about it, a pick
     * by copy as well.
     *
     * @param transaction an open transaction of the workspace scope, which holds the workspace lock
     * @param entryId     the entry
     * @param documents   the moved documents
     * @param kept        the originals of the same source that stay where they are
     * @throws IllegalArgumentException if the transaction belongs to another scope or the entry does not exist
     */
    public void recordMovedDocuments(ScopeTransaction transaction, EntryId entryId,
            List<MovedDocuments.Document> documents, Collection<Path> kept) {
        requireOwnScope(transaction);
        Objects.requireNonNull(kept, "kept");
        Objects.requireNonNull(entryId, ENTRY_ID_ARGUMENT);
        if (!exists(entryId)) {
            throw new IllegalArgumentException(ENTRY_MISSING.formatted(entryId));
        }
        var recorded = readMovedDocuments(entryId).orElseGet(() -> new MovedDocuments(entryId, List.of()));
        var updated = recorded.without(kept).with(documents);
        if (!updated.equals(recorded)) {
            writeMovedDocuments(transaction, updated);
        }
    }

    private static void writeMovedDocuments(ScopeTransaction transaction, MovedDocuments moved) {
        var path = entryPath(moved.entryId(), MOVED_DOCUMENTS);
        if (moved.documents().isEmpty()) {
            transaction.delete(path);
        } else {
            transaction.replace(path, moved.write());
        }
    }

    /**
     * @param entryId an entry
     * @return the documents the start took by move; empty when it took none
     * @throws StoreRefusal         if the record is unreadable or names another entry
     * @throws UncheckedIOException if it cannot be read
     */
    public Optional<MovedDocuments> readMovedDocuments(EntryId entryId) {
        return MovedDocuments.ofEntry(scope.resolve(entryPath(entryId, MOVED_DOCUMENTS)), entryId);
    }

    /**
     * Adds the removal of an entry's stores as delete targets to a transaction of the workspace: its record, its
     * manifest, its question, its decision and its grant store. The transcript and the files of the source directory are not
     * stores of the manifest and go with the directory, which {@link #discard(EntryId)} removes last. Removing an
     * entry that does not exist is no error.
     *
     * @param transaction an open transaction of the workspace scope
     * @param entryId     the entry whose stores are removed
     * @return whether the entry existed when the target was added
     * @throws IllegalArgumentException if the transaction belongs to another scope, or a store is a target of the
     *                                  transaction already
     * @throws IllegalStateException    if the transaction was committed
     */
    public boolean remove(ScopeTransaction transaction, EntryId entryId) {
        requireOwnScope(transaction);
        var existed = exists(entryId);
        for (var path : storePaths(entryId)) {
            transaction.delete(path);
        }
        return existed;
    }

    /**
     * Deletes an entry's directory with everything in it, the last act of its end: the abandoning of the entry, the
     * completion of a creation, or the sweep of an entry whose removal a stop cut off. It takes no lock and is no
     * transaction target: it is called after the transaction that deleted the entry's stores, so the record is gone and
     * the workspace sidecar no longer covers them; a directory whose record still exists is refused, because deleting
     * it would leave the stores in the sidecar without their files. A symbolic link below the entry's directory is
     * removed as a link and never followed; a link that IS the entry directory is removed as a link too. A link in a
     * parent directory is followed by the path resolution, so the caller's {@link #verify} under the lock is the guard
     * of the path (ADR core-store/084).
     * <p>
     * A directory a concurrent sweep removed first is no error: the deletion began after that removal, so it reports
     * that the directory did not exist and leaves the sweep's work as it is.
     *
     * @param entryId the entry
     * @return whether the directory existed when the deletion began
     * @throws IllegalStateException if the entry's record still exists in the directory
     * @throws UncheckedIOException  if the directory or a file in it cannot be removed
     */
    public boolean discard(EntryId entryId) {
        var directory = entryDirectory(entryId);
        if (Files.isSymbolicLink(directory)) {
            try {
                Files.delete(directory);
                return true;
            } catch (NoSuchFileException _) {
                return false;
            } catch (IOException e) {
                throw new UncheckedIOException("The pending entry link cannot be removed: " + directory, e);
            }
        }
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        if (exists(entryId)) {
            throw new IllegalStateException("The pending entry %s still has its record; its stores are not deleted"
                    .formatted(entryId));
        }
        deleteRecursively(directory);
        return true;
    }

    /**
     * Reads a record without a lock. A record is readable only if the {@code entry_id} it states is the id its
     * directory carries: a record that states another id is refused as unreadable, so no caller judges or removes it
     * under an identity it does not state.
     * <p>
     * The read resolves the path through {@link JournalScope#resolve}, which follows a link in a parent directory; a
     * caller that acts on what it read verifies the entry under the workspace lock first ({@link #verify}), and the
     * verification refuses a store path that passes through a link below the path base (ADR core-store/084).
     *
     * @param entryId the entry
     * @return the record; empty if it does not exist
     * @throws StoreRefusal         if the record is in another format version, unreadable, or states another
     *                              {@code entry_id} than the one of its directory
     * @throws UncheckedIOException if the record exists and cannot be read
     */
    public Optional<PendingEntryRecord> read(EntryId entryId) {
        var file = store(entryId);
        return StoreSnapshot.read(file).content().map(document -> {
            var entry = PendingEntryCodec.read(file, document);
            if (!entry.entryId().equals(entryId)) {
                throw StoreRefusal.unreadable(file, PendingEntryRecord.FORMAT_VERSION,
                        "'entry_id' is '%s', not the '%s' of the directory".formatted(entry.entryId(), entryId),
                        null);
            }
            return entry;
        });
    }

    /**
     * Reads the manifest of an entry's source directory without a lock. The read follows a link as {@link #read} does,
     * and the same duty applies: a caller that acts on the manifest verifies the entry under the workspace lock first.
     *
     * @param entryId the entry
     * @return the manifest; empty if the entry or its manifest does not exist
     * @throws StoreRefusal         if the manifest is in another format version or unreadable
     * @throws UncheckedIOException if the manifest exists and cannot be read
     */
    public Optional<SourceManifest> readSources(EntryId entryId) {
        var file = sourcesStore(entryId);
        return StoreSnapshot.read(file).content().map(document -> SourceManifestCodec.read(file, document));
    }

    /**
     * Reads the manifest of an entry's source directory from the bytes its recorded digest was verified for, for a caller
     * that decides by it: an edit made outside the runtime after {@link #verify} is not read.
     *
     * @param transaction a transaction that holds the key of the workspace scope
     * @param entryId     the entry
     * @param auditSink   where the record of a roll-forward of the recovery is handed over
     * @return the manifest; empty if it does not exist or is not the one the last transaction wrote
     * @throws JournalScope.SymbolicLinkRefusal if its path passes through a symbolic link below the path base
     * @throws StoreRefusal                     if the manifest, the journal or the sidecar is unreadable or of another
     *                                          format version
     * @throws UncheckedIOException             if the manifest exists and cannot be read
     */
    public Optional<SourceManifest> verifiedSources(LockTransaction transaction, EntryId entryId, AuditSink auditSink) {
        Objects.requireNonNull(transaction, TRANSACTION_ARGUMENT);
        Objects.requireNonNull(auditSink, "auditSink");
        var file = sourcesStore(entryId);
        return ScopeIntegrity.verify(transaction, scope, entryPath(entryId, SOURCE_MANIFEST),
                auditSink) instanceof ScopeIntegrity.Verified verified
                ? verified.content(scope).map(document -> SourceManifestCodec.read(file, document))
                : Optional.empty();
    }

    /**
     * Lists the entries without a lock: every directory of {@code pending/} whose name parses as an entry id. Every
     * other name, a staged file of a transaction included, is not an entry.
     *
     * @return the entries, sorted; empty if the directory does not exist
     * @throws UncheckedIOException if the directory exists and cannot be listed
     */
    public SortedSet<EntryId> entryIds() {
        var ids = new TreeSet<EntryId>(Comparator.comparing(EntryId::value));
        try (var entries = Files.list(directoryPath())) {
            entries.filter(entry -> Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS))
                    .map(entry -> EntryId.ofDirectoryName(entry.getFileName().toString()))
                    .flatMap(Optional::stream).forEach(ids::add);
        } catch (NoSuchFileException _) {
            return Collections.emptySortedSet();
        } catch (IOException e) {
            throw new UncheckedIOException("Pending entries cannot be listed: " + directoryPath(), e);
        }
        return Collections.unmodifiableSortedSet(ids);
    }

    /**
     * Verifies the stores of one entry against the digest sidecar of the workspace, under the workspace lock, so that a
     * mismatch pauses only that entry: its record, its manifest, its question store and its decision store. A store
     * that was edited outside a transaction is named with its recorded and current digest — a store that exists
     * although no transaction wrote it is such an edit too, never verified.
     *
     * @param transaction a transaction that holds the key of the workspace scope
     * @param entryId     the entry
     * @param auditSink   where the record of a roll-forward of the recovery is handed over
     * @return whether the entry is verified, absent, or tampered
     * @throws IllegalArgumentException         if the transaction does not hold the key of the scope
     * @throws JournalScope.SymbolicLinkRefusal if a store path passes through a symbolic link below the path base
     * @throws StoreRefusal                     if the journal or the sidecar is unreadable or of another format version
     * @throws UncheckedIOException             if a file of the entry cannot be read
     */
    public Integrity verify(LockTransaction transaction, EntryId entryId, AuditSink auditSink) {
        Objects.requireNonNull(transaction, TRANSACTION_ARGUMENT);
        Objects.requireNonNull(entryId, ENTRY_ID_ARGUMENT);
        Objects.requireNonNull(auditSink, "auditSink");
        var recorded = ScopeIntegrity.verify(transaction, scope, storePath(entryId), auditSink);
        if (edited(recorded)) {
            return new Integrity.Tampered(entryId, recorded);
        }
        var absent = recorded instanceof ScopeIntegrity.Absent;
        var paths = storePaths(entryId);
        for (var path : paths.subList(1, paths.size())) {
            var verification = ScopeIntegrity.verify(transaction, scope, path, auditSink);
            if (edited(verification)) {
                return new Integrity.Tampered(entryId, verification);
            }
            absent &= verification instanceof ScopeIntegrity.Absent;
        }
        if (absent) {
            return new Integrity.Absent(entryId);
        }
        return new Integrity.Verified(entryId);
    }

    /** A store differs from its sidecar, or exists although no transaction wrote it, or the recovery broke. */
    private static boolean edited(ScopeIntegrity.Verification verification) {
        return verification instanceof ScopeIntegrity.Mismatch
                || verification instanceof ScopeIntegrity.Untracked
                || verification instanceof JournalRecovery.InvariantViolation;
    }

    private void prepareDirectories(EntryId entryId) {
        try {
            Files.createDirectories(sourcesDirectory(entryId));
            Files.createDirectories(chatDirectory(entryId));
        } catch (IOException e) {
            throw new UncheckedIOException("The pending entry %s cannot be created".formatted(entryId), e);
        }
    }

    /**
     * The six stores of an entry, in the order its removal deletes them: the record first; the grant store and the
     * record of the moved documents, which exist only once a grant was given and a document was moved for the start,
     * last. {@link #remove} deletes all six in one transaction the journal completes, whereas {@link PendingEntryCreation#move} deletes the record last,
     * where it is the durable evidence that the creation passed and must survive until the workspace commits.
     *
     * @param entryId the entry
     * @return the store paths relative to the path base of the workspace
     * @throws NullPointerException if the entry id is {@code null}
     */
    public static List<String> storePaths(EntryId entryId) {
        Objects.requireNonNull(entryId, ENTRY_ID_ARGUMENT);
        return List.of(storePath(entryId), entryPath(entryId, SOURCE_MANIFEST), entryPath(entryId, QUESTIONS),
                entryPath(entryId, DECISION_LOG), entryPath(entryId, GRANTS), entryPath(entryId, MOVED_DOCUMENTS));
    }

    /** @return whether the entry's directory exists, however its record fares */
    private boolean occupied(EntryId entryId) {
        return Files.exists(entryDirectory(entryId), LinkOption.NOFOLLOW_LINKS);
    }

    private boolean exists(EntryId entryId) {
        return Files.exists(store(entryId), LinkOption.NOFOLLOW_LINKS);
    }

    private static void deleteRecursively(Path directory) {
        try (var entries = Files.list(directory)) {
            for (var entry : entries.toList()) {
                if (Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
                    deleteRecursively(entry);
                } else {
                    Files.deleteIfExists(entry);
                }
            }
            Files.deleteIfExists(directory);
        } catch (NoSuchFileException _) {
            // A concurrent sweep removed the directory (or the one below it) first: the end is the same
        } catch (IOException e) {
            throw new UncheckedIOException("The pending entry directory cannot be removed: " + directory, e);
        }
    }

    private void requireOwnScope(ScopeTransaction transaction) {
        Objects.requireNonNull(transaction, TRANSACTION_ARGUMENT);
        if (!transaction.scope().equals(scope)) {
            throw new IllegalArgumentException("A transaction of %s does not write the pending entries of %s"
                    .formatted(transaction.scope().pathBase(), scope.pathBase()));
        }
    }

    /**
     * The answer of {@link #verify} for one entry: verified, absent, or tampered with the store that differs.
     *
     * @since 0.1
     */
    public sealed interface Integrity permits Integrity.Verified, Integrity.Absent, Integrity.Tampered {

        /** @return the entry the answer is about */
        EntryId entryId();

        /**
         * Every store of the entry has the digest the sidecar records.
         *
         * @param entryId the entry
         * @since 0.1
         */
        record Verified(EntryId entryId) implements Integrity {
        }

        /**
         * The entry does not exist.
         *
         * @param entryId the entry
         * @since 0.1
         */
        record Absent(EntryId entryId) implements Integrity {
        }

        /**
         * A store of the entry was edited outside a transaction; the entry alone is held.
         *
         * @param entryId the entry
         * @param cause   the store and its digests, from {@link ScopeIntegrity#verify}
         * @since 0.1
         */
        record Tampered(EntryId entryId, ScopeIntegrity.Verification cause) implements Integrity {

            /**
             * @throws NullPointerException if a component is {@code null}
             */
            public Tampered {
                Objects.requireNonNull(entryId, ENTRY_ID_ARGUMENT);
                Objects.requireNonNull(cause, "cause");
            }
        }
    }
}
