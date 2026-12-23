/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.entry;

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.RemovalRequest;
import de.planmarshall.core.spi.TrackedPathPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.runtime.config.DocumentsMode;
import de.planmarshall.runtime.config.MachineConfigurationStore;
import de.planmarshall.runtime.entry.DocumentsCheck.Admitted;
import de.planmarshall.runtime.entry.DocumentsCheck.Refusal;
import de.planmarshall.runtime.entry.LoopbackOnly.Act;
import de.planmarshall.runtime.entry.LoopbackOnly.Origin;
import de.planmarshall.runtime.log.RuntimeLogMessages;

/**
 * The intake of documents as a source of a start (State Catalogue § Documents as a Source,
 * {@code source-documents.mode} and {@code source-documents.store}): the mode a pick is stored in, and the copy or
 * move of the checked documents into {@code sources/documents/<n>/} of the entry's source directory with their
 * manifest entry.
 * <p>
 * The store is one set of targets of the caller's workspace transaction: every document is read once, checked again
 * against the bound of the size, and staged with its size and SHA-256 in the manifest, so a refusal stages nothing. A
 * source the operator marked as written by others is recorded {@link Trust#THIRD_PARTY}, never screened; an unmarked
 * one {@link Trust#TRUSTED}. The origin of a stored document is the pick's root and its stored path, which is its
 * path below that root.
 * <p>
 * A move deletes nothing before the transaction committed: the deletion of the originals is an action after the
 * commit, so a stop before it leaves the documents stored and their originals in place, a copy. A file git does not
 * track is deleted where it was, and only while it still holds the content that was stored: a file that changed between
 * the read and the commit, or became a link, is kept and logged ({@code PM_RUNTIME-170}), because the entry holds the
 * earlier content and the newer one exists nowhere else. A file git tracks, as {@link TrackedPathPort} answers, is
 * never deleted here: it is
 * named in the {@link RemovalRequest} the outcome carries, with the digest of the content that was stored for it, which
 * the assembly hands to the short landing {@code git.land-removal}; that landing's prepare deletes it, under every
 * landing in force, only while the file still holds that content, and names a file it kept in its outcome.
 * <p>
 * The removal request is not persisted: it lives in the {@link Stored} outcome alone. A daemon that stops after the
 * commit and before the caller has handed the request to the landing leaves the tracked originals where they are, so
 * that move ends as a copy. The caller that takes the request from the outcome and starts the landing is owed to the
 * assembly.
 * <p>
 * The loopback-only acts are refused here as well as at the route ({@link LoopbackOnly}): a move and documents outside
 * the checkout are stored for the terminal client and the loopback listener alone.
 *
 * @since 0.1
 */
public final class DocumentsIntake {

    private static final CuiLogger LOGGER = new CuiLogger(DocumentsIntake.class);

    private static final String DIRECTORY = "documents/";
    private static final String CHANGED = "it changed after it was read, the entry holds the earlier content";
    private static final Pattern NUMBERED = Pattern.compile("documents/(\\d{1,9})/.*", Pattern.DOTALL);

    private final PendingEntryStore entries;
    private final TrackedPathPort tracked;

    /**
     * @param entries the pending entry store of the project's workspace
     * @param tracked the port that answers whether git tracks a file of the checkout
     */
    public DocumentsIntake(PendingEntryStore entries, TrackedPathPort tracked) {
        this.entries = Objects.requireNonNull(entries, "entries");
        this.tracked = Objects.requireNonNull(tracked, "tracked");
    }

    /**
     * What the stored machine value decides about the mode of a pick.
     *
     * @since 0.1
     */
    public sealed interface ModeDecision permits Decided, Ask {
    }

    /**
     * The machine's value is {@code copy} or {@code move}: the pick is stored in that mode and no wait is opened.
     *
     * @param mode the mode, {@code copy} or {@code move}
     * @since 0.1
     */
    public record Decided(DocumentsMode mode) implements ModeDecision {
    }

    /**
     * The machine's value is {@code ask}: the choice is an operator wait.
     *
     * @param preselected the preselected answer, {@code copy}
     * @since 0.1
     */
    public record Ask(DocumentsMode preselected) implements ModeDecision {
    }

    /**
     * @param stored the machine's value of {@code sources.documents_mode}
     * @return the mode of the pick, or the wait that asks for it with {@code copy} preselected
     */
    public static ModeDecision mode(DocumentsMode stored) {
        Objects.requireNonNull(stored, "stored");
        return stored == DocumentsMode.ASK ? new Ask(DocumentsMode.COPY) : new Decided(stored);
    }

    /**
     * Takes the operator's answer of the wait. With {@code always} the answer becomes the machine's value of
     * {@code sources.documents_mode}, written against the revision the machine's configuration has now, so a later
     * pick is {@link Decided} and skips the wait.
     *
     * @param configuration the machine's configuration
     * @param choice        the operator's answer, {@code copy} or {@code move}
     * @param always        whether the answer is stored as the machine's value
     * @return the mode the pick is stored in, the answer
     * @throws IllegalArgumentException if the answer is {@code ask}, which is no answer
     */
    public static DocumentsMode answer(MachineConfigurationStore configuration, DocumentsMode choice, boolean always) {
        Objects.requireNonNull(configuration, "configuration");
        Objects.requireNonNull(choice, "choice");
        if (choice == DocumentsMode.ASK) {
            throw new IllegalArgumentException("The answer of the documents mode is copy or move");
        }
        if (always) {
            configuration.writeDocumentsMode(choice, configuration.read().revision());
        }
        return choice;
    }

    /**
     * The outcome of a store.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Stored, Failed {
    }

    /**
     * The documents are staged in the transaction as one source.
     *
     * @param source   the manifest entry of the source
     * @param manifest the manifest after the store
     * @param removal  for a move, the documents git tracks with the digest of their stored content, which the short
     *                 landing {@code git.land-removal} removes; empty for a copy and for a move of documents git
     *                 tracks none of. It is not persisted: a stop before the caller starts the landing leaves a copy
     * @since 0.1
     */
    public record Stored(Source source, SourceManifest manifest, RemovalRequest removal) implements Outcome {
    }

    /**
     * Nothing is staged.
     *
     * @param cause    the cause: {@code loopback_only} for an act of this machine alone, otherwise the cause of the
     *                 first refused document
     * @param refusals the refused documents with their causes; empty for {@code loopback_only}
     * @since 0.1
     */
    public record Failed(String cause, List<Refusal> refusals) implements Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Failed {
            Objects.requireNonNull(cause, "cause");
            refusals = List.copyOf(Objects.requireNonNull(refusals, "refusals"));
        }
    }

    /**
     * Stages the checked documents as one source of the entry, and for a move the deletion of their originals after
     * the commit.
     *
     * @param transaction the workspace transaction, whose lock the caller holds
     * @param entryId     the entry
     * @param admitted    the checked pick
     * @param mode        the mode, {@code copy} or {@code move}
     * @param origin      where the request came from
     * @param now         the instant the source is added
     * @return the stored source, or the failure with nothing staged
     * @throws IllegalArgumentException if the mode is {@code ask}, or the entry does not exist
     */
    public Outcome store(ScopeTransaction transaction, EntryId entryId, Admitted admitted, DocumentsMode mode,
            Origin origin, Instant now) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(entryId, "entryId");
        Objects.requireNonNull(admitted, "admitted");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(now, "now");
        if (mode == DocumentsMode.ASK) {
            throw new IllegalArgumentException("Documents are stored by copy or by move, the mode is decided first");
        }
        if (LoopbackOnly.refused(acts(admitted, mode), origin).isPresent()) {
            return new Failed(LoopbackOnly.REFUSAL, List.of());
        }
        var manifest = entries.readSources(entryId).orElseThrow(
                () -> new IllegalArgumentException("The pending entry %s does not exist".formatted(entryId)));
        // The content of each document as it was read, in the order of the documents
        var read = new ArrayList<byte @Nullable []>();
        var refusals = new ArrayList<Refusal>();
        for (var document : admitted.documents()) {
            read.add(read(document, refusals));
        }
        if (!refusals.isEmpty()) {
            return new Failed(refusals.getFirst().cause(), refusals);
        }
        var directory = DIRECTORY + nextIndex(manifest) + "/";
        var files = new ArrayList<SourceFile>();
        for (var index = 0; index < read.size(); index++) {
            var digest = StoreDigest.of(Objects.requireNonNull(read.get(index), "content"));
            files.add(new SourceFile(directory + admitted.documents().get(index).storedPath(), digest.size(),
                    digest.sha256()));
        }
        SourceManifest updated;
        Source source;
        try {
            source = Source.builder().sourceId(sourceId(manifest, directory)).kind(Kind.DOCUMENTS)
                    .reference(directory.substring(0, directory.length() - 1))
                    .origin(admitted.root().wireName())
                    .trust(admitted.byOthers() ? Trust.THIRD_PARTY : Trust.TRUSTED)
                    .files(files).addedAt(now).build();
            updated = manifest.withSource(source);
        } catch (IllegalArgumentException e) {
            // Two names one filesystem addresses as one file, or a name that is no stored path
            return new Failed(DocumentsCheck.NOT_READABLE, List.of(new Refusal(e.getMessage(),
                    DocumentsCheck.NOT_READABLE)));
        }
        Originals originals;
        try {
            originals = mode == DocumentsMode.MOVE ? originals(admitted, files)
                    : new Originals(RemovalRequest.none(), List.of());
        } catch (IllegalArgumentException e) {
            // A tracked path the removal landing cannot name: refused before anything is staged
            return new Failed(DocumentsCheck.NOT_READABLE, List.of(new Refusal(e.getMessage(),
                    DocumentsCheck.NOT_READABLE)));
        }
        entries.replaceSources(transaction, entryId, updated);
        for (var index = 0; index < read.size(); index++) {
            var path = files.get(index).path();
            entries.createSourceParent(entryId, path);
            transaction.create(PendingEntryStore.entryPath(entryId, PendingEntryStore.SOURCES + "/" + path),
                    Objects.requireNonNull(read.get(index), "content"));
        }
        if (!originals.untracked().isEmpty()) {
            var stored = new LinkedHashMap<Path, String>();
            for (var index = 0; index < read.size(); index++) {
                stored.putIfAbsent(admitted.documents().get(index).file(), files.get(index).sha256());
            }
            var untracked = originals.untracked();
            transaction.afterCommit(() -> untracked.forEach(
                    file -> deleteOriginal(file, Objects.requireNonNull(stored.get(file), "sha256"))));
        }
        return new Stored(source, updated, originals.removal());
    }

    /** The originals of a move: the tracked ones as the removal request, the others to delete after the commit. */
    private record Originals(RemovalRequest removal, List<Path> untracked) {
    }

    /**
     * Sorts the originals of a move: a file git tracks into the removal request, with the digest of the content that
     * was stored for it, and every other into the deletion after the commit. Nothing is staged here, so a path the
     * request refuses fails the store with nothing written.
     *
     * @param admitted the admitted documents
     * @param files    the stored files, in the order of the documents
     */
    private Originals originals(Admitted admitted, List<SourceFile> files) {
        // One entry each: a link inside a chosen directory and its target are two documents of one original
        var removal = new LinkedHashMap<String, RemovalRequest.Document>();
        var untracked = new LinkedHashSet<Path>();
        for (var index = 0; index < admitted.documents().size(); index++) {
            var document = admitted.documents().get(index);
            var checkoutPath = document.checkoutPath();
            if (checkoutPath != null && tracked.isTracked(checkoutPath)) {
                removal.putIfAbsent(checkoutPath,
                        new RemovalRequest.Document(checkoutPath, files.get(index).sha256()));
            } else {
                untracked.add(document.file());
            }
        }
        return new Originals(new RemovalRequest(List.copyOf(removal.values())), List.copyOf(untracked));
    }

    /**
     * Deletes the original of a moved document, where it still is the file that was stored: a file that changed after
     * it was read, became a link or cannot be read is kept, because the entry holds another content than it.
     */
    private static void deleteOriginal(Path file, String sha256) {
        try {
            if (holds(file, sha256)) {
                Files.deleteIfExists(file);
            } else {
                LOGGER.warn(RuntimeLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED, file, CHANGED);
            }
        } catch (NoSuchFileException _) {
            // Gone already: nothing is left where it was. An original that cannot be reached is logged below
        } catch (IOException e) {
            LOGGER.warn(e, RuntimeLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED, file, e.getMessage());
        }
    }

    /**
     * @return whether the file is a regular file with the stored content, read without following a link
     * @throws NoSuchFileException if the file is gone
     */
    private static boolean holds(Path file, String sha256) throws IOException {
        if (!Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
            return false;
        }
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            return sha256.equals(
                    StoreDigest.of(in.readNBytes((int) DocumentsCheck.MAX_DOCUMENT_BYTES + 1)).sha256());
        }
    }

    private static EnumSet<Act> acts(Admitted admitted, DocumentsMode mode) {
        var acts = EnumSet.of(mode == DocumentsMode.MOVE ? Act.DOCUMENTS_MOVE : Act.DOCUMENTS_COPY);
        acts.add(admitted.root() == DocumentsCheck.Root.HOME ? Act.DOCUMENTS_OUTSIDE_CHECKOUT
                : Act.DOCUMENTS_IN_CHECKOUT);
        return acts;
    }

    /**
     * Reads one document, refusing one that is gone, unreadable or over the bound of the size by now. The check
     * answered the real path of every document, so a path that is a link now, or that resolves elsewhere now, was
     * exchanged after the check and is refused: the store never reads through a link.
     */
    private static byte @Nullable [] read(DocumentsCheck.Document document, List<Refusal> refusals) {
        var file = document.file();
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            // Gone, or replaced by a link or a directory since the check: the checked file is not there
            refusals.add(new Refusal(file.toString(), DocumentsCheck.NOT_FOUND));
            return null;
        }
        try {
            if (!file.toRealPath().equals(file)) {
                // A directory above it became a link since the check: what is there now was never checked
                refusals.add(new Refusal(file.toString(), DocumentsCheck.OUTSIDE_ALLOWED));
                return null;
            }
        } catch (IOException _) {
            refusals.add(new Refusal(file.toString(), DocumentsCheck.NOT_READABLE));
            return null;
        }
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            var content = in.readNBytes((int) DocumentsCheck.MAX_DOCUMENT_BYTES + 1);
            if (content.length > DocumentsCheck.MAX_DOCUMENT_BYTES) {
                refusals.add(new Refusal(file.toString(), DocumentsCheck.TOO_LARGE));
                return null;
            }
            return content;
        } catch (IOException _) {
            refusals.add(new Refusal(file.toString(), DocumentsCheck.NOT_READABLE));
            return null;
        }
    }

    /** @return the next free number of {@code documents/<n>/} in the manifest, starting at 1 */
    private static int nextIndex(SourceManifest manifest) {
        var highest = 0;
        for (var source : manifest.sources()) {
            for (var file : source.files()) {
                var matcher = NUMBERED.matcher(file.path());
                if (matcher.matches()) {
                    highest = Math.max(highest, Integer.parseInt(matcher.group(1)));
                }
            }
        }
        return highest + 1;
    }

    private static String sourceId(SourceManifest manifest, String directory) {
        var base = "documents_" + directory.substring(DIRECTORY.length(), directory.length() - 1);
        var candidate = base;
        for (var suffix = 2; manifest.source(candidate).isPresent(); suffix++) {
            candidate = base + "_" + suffix;
        }
        return candidate;
    }
}
