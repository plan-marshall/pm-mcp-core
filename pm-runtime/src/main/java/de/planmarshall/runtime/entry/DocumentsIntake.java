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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.TrackedPathPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.MovedDocuments;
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
 * A move deletes nothing here. The intake records each original in the entry ({@link MovedDocuments}): its path, the
 * digest of what was stored, and whether git tracks it, as {@link TrackedPathPort} answers. The move becomes final with
 * the creation of the plan or the epic, whose
 * {@link de.planmarshall.core.store.MovedDocumentsCompletion} deletes the untracked originals and answers the tracked
 * ones as the request of the short landing {@code git.land-removal}; a start that is abandoned leaves every original.
 * Git's own metadata is no document, a directory that holds it is not moved, and an original another repository holds is
 * stored and never deleted.
 * <p>
 * The loopback-only acts are refused here as well as at the route ({@link LoopbackOnly}): a move and documents outside
 * the checkout are stored for the terminal client and the loopback listener alone, and the mode of a request from a
 * device on the network is {@code copy}.
 *
 * @since 0.1
 */
public final class DocumentsIntake {

    private static final String DIRECTORY = "documents/";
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
     * @param origin where the request came from
     * @return the mode of the pick, or the wait that asks for it with {@code copy} preselected; always {@code copy} for
     *         a device on the network, which moves nothing
     */
    public static ModeDecision mode(DocumentsMode stored, Origin origin) {
        Objects.requireNonNull(stored, "stored");
        if (!LoopbackOnly.admits(Act.DOCUMENTS_MOVE, origin)) {
            return new Decided(DocumentsMode.COPY);
        }
        return stored == DocumentsMode.ASK ? new Ask(DocumentsMode.COPY) : new Decided(stored);
    }

    /**
     * What an answer of the wait decides.
     *
     * @since 0.1
     */
    public sealed interface Answer permits Answered, AnswerRefused {
    }

    /**
     * The pick is stored in this mode.
     *
     * @param mode the operator's answer, {@code copy} or {@code move}
     * @since 0.1
     */
    public record Answered(DocumentsMode mode) implements Answer {
    }

    /**
     * The answer is refused and nothing is stored, the machine's value neither.
     *
     * @param cause {@code loopback_only}
     * @since 0.1
     */
    public record AnswerRefused(String cause) implements Answer {
    }

    /**
     * Takes the operator's answer of the wait. With {@code always} the answer becomes the machine's value of
     * {@code sources.documents_mode}, written against the revision the machine's configuration has now, so a later
     * pick is {@link Decided} and skips the wait. A device on the network answers no {@code move}, for one pick or for
     * always.
     *
     * @param configuration the machine's configuration
     * @param choice        the operator's answer, {@code copy} or {@code move}
     * @param always        whether the answer is stored as the machine's value
     * @param origin        where the answer came from
     * @return the mode the pick is stored in, or the refusal of the answer
     * @throws IllegalArgumentException if the answer is {@code ask}, which is no answer
     */
    public static Answer answer(MachineConfigurationStore configuration, DocumentsMode choice, boolean always,
            Origin origin) {
        Objects.requireNonNull(configuration, "configuration");
        Objects.requireNonNull(choice, "choice");
        if (choice == DocumentsMode.ASK) {
            throw new IllegalArgumentException("The answer of the documents mode is copy or move");
        }
        if (choice == DocumentsMode.MOVE && !LoopbackOnly.admits(Act.DOCUMENTS_MOVE, origin)) {
            return new AnswerRefused(LoopbackOnly.REFUSAL);
        }
        if (always) {
            configuration.writeDocumentsMode(choice, configuration.read().revision());
        }
        return new Answered(choice);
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
     * @param kept     for a move, the originals that lie in a repository other than the checkout: they are stored as a
     *                 copy and never deleted, because nobody here knows whether that repository tracks them
     * @since 0.1
     */
    public record Stored(Source source, SourceManifest manifest, List<Path> kept) implements Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Stored {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(manifest, "manifest");
            kept = List.copyOf(Objects.requireNonNull(kept, "kept"));
        }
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
     * Stages the checked documents as one source of the entry, and for a move the record of their originals. Nothing is
     * deleted while the entry exists: the move becomes final with the creation
     * ({@link de.planmarshall.core.store.MovedDocumentsCompletion}), and an abandoned start leaves every original. The
     * later pick of a file decides: a copy takes an original out of the record that an earlier move entered.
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
        if (mode == DocumentsMode.MOVE && !admitted.gitMetadata().isEmpty()) {
            return new Failed(DocumentsCheck.OUTSIDE_ALLOWED, admitted.gitMetadata().stream()
                    .map(path -> new Refusal(path.toString(), DocumentsCheck.OUTSIDE_ALLOWED)).toList());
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
        var files = files(admitted, directory, read);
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
            originals = mode == DocumentsMode.MOVE ? originals(admitted, files) : new Originals(List.of(), List.of());
        } catch (IllegalArgumentException e) {
            // A tracked path the removal landing cannot name: refused before anything is staged
            return new Failed(DocumentsCheck.NOT_READABLE, List.of(new Refusal(e.getMessage(),
                    DocumentsCheck.NOT_READABLE)));
        }
        entries.replaceSources(transaction, entryId, updated);
        stage(transaction, entryId, files, read);
        if (mode == DocumentsMode.MOVE) {
            entries.recordMovedDocuments(transaction, entryId, originals.moved(), originals.kept());
        } else {
            // The later pick decides: an original taken by move before stays where it is, once it is picked by copy
            entries.recordMovedDocuments(transaction, entryId, List.of(),
                    admitted.documents().stream().map(DocumentsCheck.Document::file).toList());
        }
        return new Stored(source, updated, originals.kept());
    }

    /** The originals of a move: those the creation completes, and those another repository holds. */
    private record Originals(List<MovedDocuments.Document> moved, List<Path> kept) {
    }

    private static List<SourceFile> files(Admitted admitted, String directory, List<byte @Nullable []> read) {
        var files = new ArrayList<SourceFile>();
        for (var index = 0; index < read.size(); index++) {
            var digest = StoreDigest.of(Objects.requireNonNull(read.get(index), "content"));
            files.add(new SourceFile(directory + admitted.documents().get(index).storedPath(), digest.size(),
                    digest.sha256()));
        }
        return files;
    }

    private void stage(ScopeTransaction transaction, EntryId entryId, List<SourceFile> files,
            List<byte @Nullable []> read) {
        var parents = new HashSet<Path>();
        for (var index = 0; index < read.size(); index++) {
            var path = files.get(index).path();
            if (parents.add(Path.of(path).getParent())) {
                entries.createSourceParent(entryId, path);
            }
            transaction.create(PendingEntryStore.entryPath(entryId, PendingEntryStore.SOURCES + "/" + path),
                    Objects.requireNonNull(read.get(index), "content"));
        }
    }

    /**
     * Sorts the originals of a move, each once: a link inside a chosen directory and its target are two documents of
     * one original. Nothing is staged here, so a tracked path the removal refuses fails the store with nothing written.
     *
     * @param admitted the admitted documents
     * @param files    the stored files, in the order of the documents
     */
    private Originals originals(Admitted admitted, List<SourceFile> files) {
        var moved = new LinkedHashMap<Path, MovedDocuments.Document>();
        var kept = new LinkedHashSet<Path>();
        for (var index = 0; index < admitted.documents().size(); index++) {
            var document = admitted.documents().get(index);
            var original = document.file();
            if (moved.containsKey(original) || kept.contains(original)) {
                continue;
            }
            var checkoutPath = document.checkoutPath();
            if (GitMetadata.inOtherRepository(original, checkoutPath == null ? null
                    : checkoutOf(original, checkoutPath))) {
                kept.add(original);
            } else {
                moved.put(original, MovedDocuments.Document.builder().original(original.toString())
                        .storedPath(files.get(index).path()).sha256(files.get(index).sha256())
                        .trackedPath(checkoutPath != null && tracked.isTracked(checkoutPath) ? checkoutPath : null)
                        .build());
            }
        }
        return new Originals(List.copyOf(moved.values()), List.copyOf(kept));
    }

    /** @return the checkout a file lies in, from the file and its path below it */
    private static @Nullable Path checkoutOf(Path file, String checkoutPath) {
        var checkout = file;
        for (var names = Path.of(checkoutPath).getNameCount(); names > 0 && checkout != null; names--) {
            checkout = checkout.getParent();
        }
        return checkout;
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
