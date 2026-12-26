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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.EpicLedgerResolverPort;
import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;

/**
 * The creation of a scope from a pending entry: the move of the entry's source directory, its transcript and its
 * decision store into the new scope, and the composition of the scope's {@code request.md}, in the transaction of the
 * new scope and the transaction of the workspace that delete the entry's stores; the entry's directory is deleted last
 * (Store Schemas § Pending Entry, Creation; Filesystem Layout § The Source Directory).
 * <p>
 * The move is the store-level part of {@code start.create-scope}: the unit calls {@link #move} between its own writes
 * of the new scope, commits the new scope's transaction first and the workspace's second, and then calls
 * {@link #finish}, which deletes the entry's directory. Two crash windows follow. A stop after the new scope's commit
 * and before the workspace's leaves the entry's record in place; the new scope already holds the stores, so a repeated
 * move is refused by their create targets and the operator ends the entry by abandoning it. A stop after both commits
 * and before {@link #finish} leaves the record gone and the directory behind, which the sweep removes by the evidence of
 * the entry's stores absent from the workspace's sidecar and from the filesystem; a second move then refuses as an entry
 * that does not exist. The directories of the new scope
 * ({@code sources/}, {@code chat/} and the parents of the stored files) are created before the stores are staged,
 * because a transaction writes stores and never directories.
 * <p>
 * The sources are copied, never moved file by file: every file is verified against the size and SHA-256 of the
 * manifest before it is written, a file that differs is refused, and the entry's directory goes whole in
 * {@link #finish}. The transcript is copied file by file, and a link or a special file in it refuses the move where the
 * sources refuse one; the question log is moved by {@link QuestionLog#moveEntryQuestions} and the grants given for the
 * start by {@link GrantLog#moveEntryGrants}, as the record of the start that grants the new scope nothing; the decision
 * store is copied
 * and deleted with the entry, and the facts snapshots its decisions reference are copied from the workspace's
 * {@code workspace/decision-facts/} into the plan's {@code decision-facts/}.
 * <p>
 * A special file the manifest names is refused rather than opened, because its open would block under the workspace
 * lock: the file is checked to be a regular file without following a link, and then opened without following one. The
 * two are not atomic, so a file replaced by a FIFO between the check and the open blocks the move all the same; plain
 * Java offers no open that does not wait for a FIFO's peer, and the check narrows the window without closing it. The
 * transcript is guarded the same way, file by file. The decision store is not: {@code copyDecision} checks only that
 * the file exists before it reads, so a FIFO there blocks under the lock as well.
 * <p>
 * The move targets a plan's scope or an epic's. A plan's scope takes the source directory as create targets of its
 * transaction. An epic's machine store keeps no source: its sources belong to its git-tracked ledger, so for an epic
 * target the source directory is copied, verified against the manifest, into {@code sources/} of the ledger directory
 * {@link EpicLedgerResolver} answers ({@link EpicSources}), before the epic's machine scope is written, and the epic's
 * machine scope takes the transcript, the question log and the decision store alone; no {@code request.md} is
 * composed, because the epic header lists the sources ({@link EpicSources#headerSources}). The ledger copy is no
 * target of a transaction: a stop after it and before the commit of the epic's scope leaves a ledger the repeated
 * creation completes, since a file that is there with the same content is kept. A creation built without a ledger
 * resolver refuses an epic target, because it has no directory to copy into. The caller holds the workspace lock
 * and verifies the entry under it ({@link PendingEntryStore#verify}) before the move, and the source directory is the
 * whole of what is carried: a file no manifest entry names refuses the move instead of being dropped.
 * <p>
 * The move and {@link PendingEntryStore#discard} resolve the entry's paths through {@link JournalScope#resolve}, which
 * follows a link in a parent directory, whereas {@link PendingEntryStore#verify} reaches every store through
 * {@link JournalScope#resolveWithoutLinks} and refuses a link below the path base. The verification under the caller's
 * lock is therefore the guard of every path this move and the discard use: the sweep verifies a candidate before it
 * removes or discards it, and a caller that skips the verification carries what the links point at. The same holds for
 * {@link PendingEntryStore#read} and {@link PendingEntryStore#readSources}, which read the record and the manifest
 * through the link (ADR core-store/084).
 *
 * @since 0.1
 */
public final class PendingEntryCreation {

    private static final String SOURCE_DIRECTORY = PendingEntryStore.SOURCES;
    private static final String CHAT_DIRECTORY = PendingEntryStore.CHAT;
    private static final String REQUEST = "request.md";

    private final JournalScope workspace;
    private final PendingEntryStore entries;
    @Nullable
    private final EpicLedgerResolverPort ledgers;

    /**
     * A creation of plans alone: it knows no epic ledger, so an epic target is refused.
     *
     * @param workspace the workspace scope of the project
     * @throws IllegalArgumentException if the scope is no workspace scope
     */
    public PendingEntryCreation(JournalScope workspace) {
        this.workspace = Objects.requireNonNull(workspace, "workspace");
        this.entries = new PendingEntryStore(workspace);
        this.ledgers = null;
    }

    /**
     * A creation of plans and epics.
     *
     * @param workspace the workspace scope of the project
     * @param ledgers   the resolver of the epic ledger directories inside the shared epic worktree; the copy of an
     *                  epic's sources goes into the directory it answers and nowhere else
     * @throws IllegalArgumentException if the scope is no workspace scope
     */
    public PendingEntryCreation(JournalScope workspace, EpicLedgerResolverPort ledgers) {
        this.workspace = Objects.requireNonNull(workspace, "workspace");
        this.entries = new PendingEntryStore(workspace);
        this.ledgers = Objects.requireNonNull(ledgers, "ledgers");
    }

    /**
     * Moves an entry into the plan it creates, as {@link #move(ScopeTransaction, ScopeTransaction, EntryId)} does, and
     * refuses the move when a grant of the start is not older than the plan. A plan is granted by the lines of its
     * store given after its creation ({@link GrantLog.Lines#grantedSince(Instant)}), so a line of the start that is
     * not older than the creation instant would grant the plan; nothing is staged for such an entry, and the creation
     * is repeated with a later instant.
     *
     * @param workspaceTransaction an open transaction of the workspace scope
     * @param target               an open transaction of the plan scope the entry creates
     * @param entryId              the pending entry
     * @param createdAt            the creation instant the plan's status carries
     * @return what the move carried
     * @throws IllegalStateException if a grant of the start was given at or after {@code createdAt}; otherwise as
     *                               the move without an instant
     */
    public Moved move(ScopeTransaction workspaceTransaction, ScopeTransaction target, EntryId entryId,
            Instant createdAt) {
        return move(workspaceTransaction, target, entryId, createdAt, null);
    }

    /**
     * Moves an entry into the plan it creates, as {@link #move(ScopeTransaction, ScopeTransaction, EntryId, Instant)}
     * does, with the manifest the caller judged: it is not read again, so the plan holds the sources the judgement was
     * about, whatever became of the file since.
     *
     * @param workspaceTransaction an open transaction of the workspace scope
     * @param target               an open transaction of the plan scope the entry creates
     * @param entryId              the pending entry
     * @param createdAt            the creation instant the plan's status carries
     * @param judged               the manifest of the entry ({@link PendingEntryStore#verifiedSources}); {@code null} to
     *                             read it here
     * @return what the move carried
     * @throws IllegalStateException as the move without a manifest
     */
    public Moved move(ScopeTransaction workspaceTransaction, ScopeTransaction target, EntryId entryId,
            Instant createdAt, @Nullable SourceManifest judged) {
        Objects.requireNonNull(workspaceTransaction, "workspaceTransaction");
        Objects.requireNonNull(createdAt, "createdAt");
        requireOwnWorkspace(workspaceTransaction);
        var latest = GrantLog.latestOfEntry(workspace, entryId).orElse(null);
        if (latest != null && !latest.isBefore(createdAt)) {
            throw new IllegalStateException(
                    "A grant of the start %s is not older than the creation of its plan".formatted(entryId));
        }
        return moveInto(workspaceTransaction, target, entryId, judged);
    }

    /**
     * Adds the entry's source directory, transcript, decision store, question log, grant store and composed request
     * document to the new scope's transaction, and the deletions of the entry's question, decision and grant stores to
     * the workspace's
     * transaction. For an epic target the source directory goes into the epic's ledger instead ({@link EpicSources}),
     * written at once and before the epic's scope commits, and no request document is composed.
     * <p>
     * The caller holds the workspace lock and has verified the entry under it ({@link PendingEntryStore#verify})
     * before the move: the move itself reads the record, the manifest and the stores without a verification, so a
     * digest mismatch the caller did not verify would be carried as it is. It is called between the caller's own writes
     * of the new scope, in the same lock session, so an entry verified there cannot change under the move.
     *
     * @param workspaceTransaction an open transaction of the workspace scope, whose lock the caller holds
     * @param target               an open transaction of the plan or epic scope the entry creates; for an epic the
     *                             caller holds the epic lock with it, under which the ledger copy is written
     * @param entryId              the entry
     * @return what the move carried; for an epic {@code sourceFiles} counts the files of the ledger copy
     * @throws IllegalArgumentException if a transaction belongs to another scope, the target is neither a plan nor
     *                                  an epic, the target is an epic and this creation knows no ledger resolver or a
     *                                  source is an epic's queue row, the entry does not exist, or a store is a target
     *                                  of its transaction already
     * @throws IllegalStateException    if a transaction was committed, a facts snapshot referenced by the entry's
     *                                  decision log is absent, or the target is a plan and the entry holds grants:
     *                                  their move takes the creation instant of the plan
     *                                  ({@link #move(ScopeTransaction, ScopeTransaction, EntryId, Instant)})
     * @throws StoreRefusal             if the manifest is unreadable, a stored file differs from its manifest entry, a
     *                                  stored file the manifest names is a symbolic link, leaves the source directory,
     *                                  or is no regular file (a FIFO or another special file is refused instead of
     *                                  being opened), the source directory holds a file no manifest entry names or a
     *                                  link, the transcript is a link, holds one, or holds a file that is no regular
     *                                  file, or the epic's ledger holds a source file of another content, one the
     *                                  manifest does not name, or a link
     * @throws UncheckedIOException     if the entry's files cannot be read or the ledger cannot be written
     */
    public Moved move(ScopeTransaction workspaceTransaction, ScopeTransaction target, EntryId entryId) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(entryId, "entryId");
        if (target.scope().type() == JournalScopeType.PLAN
                && GrantLog.latestOfEntry(workspace, entryId).isPresent()) {
            throw new IllegalStateException(
                    "The start %s holds grants: its move into a plan takes the plan's creation instant"
                            .formatted(entryId));
        }
        return moveInto(workspaceTransaction, target, entryId, null);
    }

    private Moved moveInto(ScopeTransaction workspaceTransaction, ScopeTransaction target, EntryId entryId,
            @Nullable SourceManifest judged) {
        Objects.requireNonNull(workspaceTransaction, "workspaceTransaction");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(entryId, "entryId");
        requireOwnWorkspace(workspaceTransaction);
        var type = target.scope().type();
        if (type != JournalScopeType.PLAN && type != JournalScopeType.EPIC) {
            throw new IllegalArgumentException("An entry creates a plan or an epic, not a " + type.wireName());
        }
        var resolver = ledgers;
        if (type == JournalScopeType.EPIC && resolver == null) {
            throw new IllegalArgumentException(("The pending entry %s creates no epic here: an epic's sources belong to "
                    + "its git-tracked ledger, and this creation was built without the resolver of the ledger "
                    + "directory").formatted(entryId));
        }
        if (entries.read(entryId).isEmpty()) {
            throw new IllegalArgumentException("The pending entry %s does not exist".formatted(entryId));
        }
        var manifest = Optional.ofNullable(judged).or(() -> entries.readSources(entryId))
                .orElseThrow(() -> new IllegalArgumentException(
                        "The pending entry %s has no source manifest".formatted(entryId)));
        var sourceDirectory = entries.sourcesDirectory(entryId);
        requireOnlyManifestFiles(sourceDirectory, manifest);
        var files = 0;
        var toLedger = resolver != null && type == JournalScopeType.EPIC;
        List<EpicHeader.Source> headerSources = List.of();
        if (toLedger) {
            // The header's list is derived first: a source no epic starts from refuses before anything is staged
            headerSources = EpicSources.headerSources(manifest);
            // And the ledger is asked before a store of the machine scope is staged: a ledger that refuses leaves
            // that scope untouched
            new EpicSources(Objects.requireNonNull(resolver, "resolver").ledgerDirectory(target.scope().scopeId()))
                    .check(sourceDirectory, manifest);
        } else {
            for (var source : manifest.sources()) {
                for (var stored : source.files()) {
                    put(target, SOURCE_DIRECTORY + "/" + stored.path(), verified(sourceDirectory, stored));
                    files++;
                }
            }
            put(target, SOURCE_DIRECTORY + "/" + SourceManifestCodec.FILE_NAME, SourceManifestCodec.write(manifest));
        }
        workspaceTransaction.delete(PendingEntryStore.directoryPath(entryId) + "/"
                + PendingEntryStore.SOURCE_MANIFEST);
        var chat = copyChat(target, entryId);
        var decisions = copyDecision(workspaceTransaction, target, entryId);
        var questions = QuestionLog.moveEntryQuestions(workspaceTransaction, entryId, target);
        var grants = GrantLog.moveEntryGrants(workspaceTransaction, entryId, target);
        moveMovedDocuments(workspaceTransaction, entryId, manifest, target);
        if (type == JournalScopeType.PLAN) {
            put(target, REQUEST, composeRequest(sourceDirectory, manifest).getBytes(StandardCharsets.UTF_8));
        }
        // The record is the last store the workspace transaction deletes: it drives the recovery of the removal
        workspaceTransaction.delete(PendingEntryStore.storePath(entryId));
        if (toLedger) {
            // The ledger is written once every store of the entry was read and staged, so a refused transcript or
            // decision store leaves no file in it, and before the caller commits the machine scope: a stop after it
            // leaves a ledger the repeated creation completes
            files = new EpicSources(Objects.requireNonNull(resolver, "resolver")
                    .ledgerDirectory(target.scope().scopeId())).copy(sourceDirectory, manifest);
        }
        return new Moved(manifest.sources().size(), files, chat, questions, decisions, grants, headerSources);
    }

    /** The record of the moved documents goes with the sources; {@link MovedDocumentsCompletion} acts on it there. */
    private void moveMovedDocuments(ScopeTransaction workspaceTransaction, EntryId entryId, SourceManifest manifest,
            ScopeTransaction target) {
        entries.readMovedDocuments(entryId).ifPresent(moved -> {
            workspaceTransaction.delete(PendingEntryStore.entryPath(entryId, PendingEntryStore.MOVED_DOCUMENTS));
            var held = moved.heldBy(manifest);
            if (!held.documents().isEmpty()) {
                put(target, MovedDocuments.FILE_NAME, held.write());
            }
        });
    }

    /**
     * Deletes the entry's directory with what the move left in it, the last act of the creation. It is called after
     * both transactions committed, so a stop before it leaves only the residue the sweep removes. A sweep that removed
     * the directory first is no error: the end is the same, and the answer reports that nothing was there to remove.
     *
     * @param entryId the entry
     * @return whether the directory existed when the deletion began
     * @throws IllegalStateException if the entry's record still exists; its stores must be deleted first
     * @throws UncheckedIOException  if the directory or a file in it cannot be removed
     */
    public boolean finish(EntryId entryId) {
        return entries.discard(entryId);
    }

    /**
     * The document {@code request.md} of the new scope, composed from the sources: the text of each description, as
     * written, and a reference to each other source, in the order of the manifest (Filesystem Layout § The Source
     * Directory).
     *
     * @param sourceDirectory the entry's source directory
     * @param manifest        its manifest
     * @return the document, ending with a newline
     * @throws StoreRefusal         if a description's file differs from its manifest entry
     * @throws UncheckedIOException if a description's file cannot be read
     */
    public static String composeRequest(Path sourceDirectory, SourceManifest manifest) {
        Objects.requireNonNull(sourceDirectory, "sourceDirectory");
        Objects.requireNonNull(manifest, "manifest");
        var out = new StringBuilder("# Request\n\n");
        for (var source : manifest.sources()) {
            if (source.kind() != Kind.DESCRIPTION) {
                continue;
            }
            for (var stored : source.files()) {
                out.append(new String(verified(sourceDirectory, stored), StandardCharsets.UTF_8)).append("\n\n");
            }
        }
        out.append("## Sources\n\n");
        for (var source : manifest.sources()) {
            out.append(reference(source)).append('\n');
        }
        return out.toString();
    }

    private static String reference(Source source) {
        return "- `%s` (%s) — %s, from %s".formatted(source.sourceId(), source.kind().wireName(),
                source.reference(), origin(source));
    }

    private static String origin(Source source) {
        var chat = source.chatOrigin();
        return chat == null ? source.origin()
                : "%s %s, turn %s".formatted(source.origin(), chat.chatId().value(), chat.turnId().value());
    }

    /**
     * Reads one stored file and refuses it when its size or digest differs from its manifest entry.
     * <p>
     * The file is read through {@link LinkOption#NOFOLLOW_LINKS} and only after its canonical path was checked to lie
     * in the source directory: a link is refused, and so is a path whose canonical form leaves the directory through
     * one, so a stored source cannot redirect the read out of the entry. Only a regular file is read: a FIFO or another
     * special file the manifest names is refused instead of being opened, because its open would block under the
     * workspace lock. The check and the open are two calls, so a file replaced by a FIFO between them is opened; the
     * window is narrowed to that order alone, because plain Java has no open that waits for no peer (ADR core-store/084).
     */
    static byte[] verified(Path sourceDirectory, SourceFile stored) {
        var directory = sourceDirectory.normalize();
        var file = directory.resolve(stored.path()).normalize();
        if (!file.startsWith(directory)) {
            throw StoreRefusal.unreadable(directory.resolve(stored.path()), SourceManifest.FORMAT_VERSION,
                    "the source path '%s' leaves the source directory".formatted(stored.path()), null);
        }
        byte[] content;
        try {
            if (Files.isSymbolicLink(file) || !file.toRealPath().startsWith(directory.toRealPath())) {
                throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                        "the source file '%s' is or passes through a symbolic link".formatted(stored.path()), null);
            }
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                        "the source file '%s' is no regular file".formatted(stored.path()), null);
            }
            try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                content = in.readAllBytes();
            }
        } catch (IOException e) {
            throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                    "the source file cannot be read: " + e.getMessage(), e);
        }
        var digest = sha256(content);
        if (content.length != stored.size() || !digest.equals(stored.sha256())) {
            throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                    "the source file differs from its manifest entry", null);
        }
        return content;
    }

    /**
     * Refuses the move when the source directory holds a file no manifest entry names, so a file of the entry is never
     * dropped silently: what the sources are is the manifest (Filesystem Layout § The Source Directory), and the
     * directory itself is deleted with the entry after the move. A symbolic link below the directory is refused as the
     * link it is, whether or not the manifest names it, because the walk never follows it and the directory is deleted
     * whole.
     *
     * @throws StoreRefusal         if a file of the directory has no manifest entry, or an entry of it is a link
     * @throws UncheckedIOException if the directory cannot be listed
     */
    static void requireOnlyManifestFiles(Path sourceDirectory, SourceManifest manifest) {
        if (!Files.exists(sourceDirectory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isDirectory(sourceDirectory, LinkOption.NOFOLLOW_LINKS)) {
            throw StoreRefusal.unreadable(sourceDirectory, SourceManifest.FORMAT_VERSION,
                    "the source directory is no directory", null);
        }
        var stored = manifest.sources().stream()
                .flatMap(source -> source.files().stream())
                .map(SourceFile::path)
                .collect(Collectors.toSet());
        try (var walk = Files.walk(sourceDirectory)) {
            for (var file : walk.toList()) {
                var relative = slashPath(sourceDirectory, file);
                if (relative.isEmpty()) {
                    continue;
                }
                if (Files.isSymbolicLink(file)) {
                    throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                            "the source directory entry '%s' is a symbolic link".formatted(relative), null);
                }
                var named = SourceManifestCodec.FILE_NAME.equals(relative) || stored.contains(relative);
                if (!Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS) && !named) {
                    throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                            "the source file '%s' has no manifest entry".formatted(relative), null);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The source directory of the entry cannot be listed", e);
        }
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every JVM provides SHA-256", e);
        }
    }

    /**
     * Copies the regular files of the entry's transcript into the target's {@code chat/}, in name order. The transcript
     * is refused as a whole, as a source directory's files are: a transcript that is a symbolic link or no directory,
     * and a link or a special file inside it, refuse the move instead of being dropped while {@link #finish} deletes
     * the directory with it.
     *
     * @throws StoreRefusal         if the transcript is a symbolic link or no directory, or holds one or a file that is
     *                              no regular file
     * @throws UncheckedIOException if the transcript cannot be read
     */
    private int copyChat(ScopeTransaction target, EntryId entryId) {
        var directory = entries.chatDirectory(entryId);
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return 0;
        }
        if (Files.isSymbolicLink(directory)) {
            throw StoreRefusal.unreadable(directory, SourceManifest.FORMAT_VERSION,
                    "the transcript is a symbolic link", null);
        }
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw StoreRefusal.unreadable(directory, SourceManifest.FORMAT_VERSION,
                    "the transcript is no directory", null);
        }
        var files = new ArrayList<Path>();
        try (var walk = Files.walk(directory)) {
            for (var file : walk.toList()) {
                if (file.equals(directory) || Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                if (Files.isSymbolicLink(file) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                            "the transcript file '%s' is a symbolic link or no regular file"
                                    .formatted(slashPath(directory, file)), null);
                }
                files.add(file);
            }
            files.sort(Comparator.comparing(file -> directory.relativize(file).toString()));
        } catch (IOException e) {
            throw new UncheckedIOException("The transcript of %s cannot be read".formatted(entryId), e);
        }
        for (var file : files) {
            put(target, CHAT_DIRECTORY + "/" + slashPath(directory, file), read(file));
        }
        return files.size();
    }

    /** @return the path of a file relative to a base directory, its names joined with {@code /}; empty for the base */
    private static String slashPath(Path base, Path file) {
        return StreamSupport.stream(base.relativize(file).spliterator(), false)
                .map(Path::toString)
                .collect(Collectors.joining("/"));
    }

    /**
     * Copies the entry's decision store into the target's, and deletes the entry's in the workspace transaction. The
     * copied identifiers are kept, the new plan scope's {@code decision_id} counter is set to the highest copied
     * identifier, and every referenced facts snapshot is copied from the workspace's {@code decision-facts/} into the
     * plan's, so the next append continues after the copied log and the plan holds its evidence (Store Schemas § Decision
     * Log).
     */
    private int copyDecision(ScopeTransaction workspaceTransaction, ScopeTransaction target, EntryId entryId) {
        var path = PendingEntryStore.entryPath(entryId, PendingEntryStore.DECISION_LOG);
        var file = workspace.resolve(path);
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return 0;
        }
        var lines = DecisionLog.ofEntry(workspace, entryId).read();
        target.create(PendingEntryStore.DECISION_LOG, read(file));
        workspaceTransaction.delete(path);
        setDecisionCounter(target, lines.highestDecisionNumber());
        copyDecisionFacts(target, lines.records());
        return 1;
    }

    /**
     * Copies the facts snapshots referenced by the entry's decisions from the workspace's
     * {@code workspace/decision-facts/} into the target scope's {@code decision-facts/}. A snapshot already present on
     * disk or staged in the target transaction is kept as it is.
     *
     * @throws IllegalStateException if a referenced snapshot is absent from the workspace
     */
    private void copyDecisionFacts(ScopeTransaction target, List<DecisionRecord> records) {
        var digests = new LinkedHashSet<String>();
        for (var decision : records) {
            if (decision.evidence() != null && decision.evidence().factsDigest() != null) {
                digests.add(decision.evidence().factsDigest());
            }
        }
        for (var digest : digests) {
            var sourcePath = "workspace/" + DecisionFacts.DIRECTORY + '/' + digest + DecisionFacts.SUFFIX;
            var source = workspace.resolve(sourcePath);
            if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalStateException(
                        "The decision facts snapshot '%s' referenced by the entry is absent".formatted(digest));
            }
            var relativePath = DecisionFacts.DIRECTORY + '/' + digest + DecisionFacts.SUFFIX;
            var destination = target.scope().resolve(relativePath);
            if (!target.isTarget(destination) && !Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
                put(target, relativePath, read(source));
            }
        }
    }

    /**
     * Sets the new plan scope's {@code decision_id} counter to the highest copied identifier. The plan status is read
     * from the target transaction when the caller composed it there already, or from the store otherwise; a scope
     * without a status document yet keeps no counter.
     */
    private static void setDecisionCounter(ScopeTransaction target, long highest) {
        if (highest <= 0) {
            return;
        }
        var store = new WorkflowStatusStore(target.scope());
        // Layout contract: the status document of the scope, mcp/status.json of a plan and status.json of an epic.
        var statusPath = slashPath(target.scope().pathBase(), store.store());
        WorkflowStatus status;
        if (target.isTarget(store.store())) {
            var content = target.targetContent(statusPath).orElseThrow(() -> new IllegalStateException(
                    "The target transaction carries no content for '%s'".formatted(statusPath)));
            status = WorkflowStatusCodec.read(store.store(), content);
        } else {
            status = store.read().orElse(null);
        }
        if (status == null) {
            return;
        }
        var counter = status.counters().counter(IdentifierCounters.Kind.DECISION_ID);
        if (highest <= counter) {
            return;
        }
        var updated = status.withCounters(status.counters().with(IdentifierCounters.Kind.DECISION_ID, highest));
        if (target.isTarget(store.store())) {
            target.replaceTargetContent(statusPath, WorkflowStatusCodec.write(updated));
        } else {
            store.write(target, updated);
        }
    }

    private static byte[] read(Path file) {
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("The file cannot be read: " + file, e);
        }
    }

    /**
     * Adds one store of the new scope as a create target, after creating its directory: a transaction writes stores,
     * never directories, and the target scope's {@code sources/} and {@code chat/} exist only once the caller or this
     * method creates them.
     */
    private static void put(ScopeTransaction target, String relativePath, byte[] content) {
        var store = target.scope().resolveWithoutLinks(relativePath);
        try {
            Files.createDirectories(store.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("The directory of '%s' cannot be created".formatted(relativePath), e);
        }
        target.create(relativePath, content);
    }

    private void requireOwnWorkspace(ScopeTransaction transaction) {
        if (!transaction.scope().equals(workspace)) {
            throw new IllegalArgumentException("A transaction of %s does not write the pending entries of %s"
                    .formatted(transaction.scope().pathBase(), workspace.pathBase()));
        }
    }

    /**
     * What a move carried into the new scope.
     *
     * @param sources         the sources of the manifest
     * @param sourceFiles     the files written below {@code sources/}
     * @param chatFiles       the transcript files written below {@code chat/}
     * @param questionLines   the question records moved into the scope's question store
     * @param decisionStores  the decision stores written into the scope, 0 or 1
     * @param grantLines      the grant records of the start moved into the scope's grant store, which grant the scope
     *                        nothing
     * @param headerSources   for an epic, the source list of its header ({@code EpicHeader.sources}), one entry per
     *                        source of the ledger copy in the order of the manifest, which the caller writes into
     *                        {@code epic.json}; empty for a plan, whose sources its own scope lists
     * @since 0.1
     */
    @Builder
    public record Moved(int sources, int sourceFiles, int chatFiles, int questionLines, int decisionStores,
    int grantLines, List<EpicHeader.Source> headerSources) {

        /** @throws NullPointerException if the header's sources are {@code null} */
        public Moved {
            headerSources = List.copyOf(Objects.requireNonNull(headerSources, "headerSources"));
        }
    }
}
