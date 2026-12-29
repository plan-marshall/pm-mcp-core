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
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockTransaction;

/**
 * A store file and its integrity sidecar, replaced as one staged pair under the lock that guards both (PM-IMPL-7).
 * <p>
 * A write stages the new file as {@code <file>.tmp.<transaction id>} and then its <em>companion</em> as
 * {@code <sidecar>.tmp.<transaction id>}, both synced and complete before the first rename. The companion is the new
 * sidecar, or a marker where the new state has no sidecar. Then the file is renamed into place, and the companion
 * is renamed over the sidecar, or, where it is the marker, the sidecar and the companion are deleted.
 * <p>
 * The companion is staged last, so a staged pair with its companion is complete, and {@link #settle} rolls it forward
 * at whatever point the write stopped; a staged file without its companion never replaced anything and is discarded.
 * A target that holds something other than a regular file (a directory, a symbolic link) is never replaced: a write to
 * it is refused before anything is staged, and a complete pair that meets it stays staged until the path is free.
 * A reader that settles under the lock before it reads therefore finds the state before the write or the state after
 * it, and never the file of one beside the sidecar of the other.
 * <p>
 * This type holds no key and signs nothing. It compares a staged sidecar with its file by the size and SHA-256 the
 * sidecar records; whether the HMAC verifies is the reader's check. A planted staging can therefore put a pair in
 * place that the reader then refuses, which is what it could do to the files directly.
 *
 * @since 0.1
 */
public final class StagedPair {

    private static final CuiLogger LOGGER = new CuiLogger(StagedPair.class);

    /** The points of a write after which a test may stop it as a killed process would. */
    public enum Step {

        /** The file and its companion are staged completely and the directory is forced. */
        STAGED,

        /** The staged file was renamed over the file. */
        FILE_REPLACED,

        /** The sidecar was replaced or removed and the write is complete. */
        SIDECAR_SETTLED
    }

    /**
     * Observes the steps of a write. A hook that throws stops the write exactly there and leaves what a killed process
     * leaves.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface StepHook {

        /** A hook that observes nothing. */
        StepHook NONE = _ -> {
        };

        /**
         * @param step the step the write just completed
         */
        void reached(Step step);
    }

    /**
     * What {@link #settle} did with one stopped write.
     *
     * @param transactionId the stopped write
     * @param completed     whether it was rolled forward; otherwise its staging was discarded
     * @since 0.1
     */
    public record Settled(TransactionId transactionId, boolean completed) {

        /** @throws NullPointerException if the transaction id is {@code null} */
        public Settled {
            Objects.requireNonNull(transactionId, "transactionId");
        }
    }

    /**
     * The staged sidecar of a write that has replaced the file already.
     *
     * @param path      the staged file
     * @param noSidecar whether it says that the new state has no sidecar
     * @since 0.1
     */
    public record Companion(Path path, boolean noSidecar) {

        /** @throws NullPointerException if the path is {@code null} */
        public Companion {
            Objects.requireNonNull(path, "path");
        }
    }

    /** What the settling of one stopped write came to. */
    private enum Outcome {
        COMPLETED,
        DISCARDED,

        /** The write is complete, but a target holds something other than a regular file; its staging is kept. */
        BLOCKED
    }

    /**
     * The content of a companion that says "the new state has no sidecar". It is not empty, because an empty companion
     * is what a write leaves that stopped between creating the companion and writing it.
     */
    private static final byte[] NO_SIDECAR = "no-sidecar\n".getBytes(StandardCharsets.US_ASCII);

    private final Path file;
    private final Path sidecar;
    private final LockKey lockKey;
    private final long maxBytes;

    /**
     * @param file     the store file
     * @param sidecar  its sidecar, a sibling of the file
     * @param lockKey  the key of the lock that guards both
     * @param maxBytes the bound of the file's reader. A write refuses content above it, and a settle reads no file
     *                 above it: a staged file, a companion or a file in place of that size is no part of a write of
     *                 this pair, and its staging is discarded unread
     * @throws IllegalArgumentException if the sidecar is no sibling of the file or is the file, or if the bound is
     *                                  not positive
     */
    public StagedPair(Path file, Path sidecar, LockKey lockKey, long maxBytes) {
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("The bound of a staged pair is positive: " + maxBytes);
        }
        this.maxBytes = maxBytes;
        this.file = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        this.sidecar = Objects.requireNonNull(sidecar, "sidecar").toAbsolutePath().normalize();
        this.lockKey = Objects.requireNonNull(lockKey, "lockKey");
        if (this.file.equals(this.sidecar) || !Objects.equals(this.file.getParent(), this.sidecar.getParent())) {
            throw new IllegalArgumentException("A sidecar is a sibling of its file: " + sidecar);
        }
    }

    /**
     * Replaces the file and its sidecar as one pair. A write stopped earlier is settled first.
     *
     * @param transaction    a transaction that holds the lock of the pair
     * @param content        the new content of the file
     * @param sidecarContent the new sidecar, or {@code null} where the new state has none and a sidecar in place is
     *                       removed
     * @param transactionId  the id that names the staged files
     * @param hook           observes the steps
     * @throws InternalFaultException   if the transaction does not hold the lock; nothing was touched then
     * @throws IllegalArgumentException if the sidecar content is empty or is the marker of "no sidecar", or if the
     *                                  content or the sidecar is above the bound of the pair
     * @throws UncheckedIOException     if the path of the file or of the sidecar is {@linkplain #occupied() occupied},
     *                                  and nothing is staged then; or if a file cannot be written, moved or deleted,
     *                                  and what was staged is left for {@link #settle}
     */
    public void write(LockTransaction transaction, byte[] content, byte @Nullable [] sidecarContent,
            TransactionId transactionId, StepHook hook) {
        StoreLockGuard.requireHeld(transaction, file, lockKey);
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(hook, "hook");
        if (sidecarContent != null && (sidecarContent.length == 0 || noSidecar(sidecarContent))) {
            throw new IllegalArgumentException("A sidecar is neither empty nor the marker of no sidecar");
        }
        if (content.length > maxBytes || sidecarContent != null && sidecarContent.length > maxBytes) {
            throw new IllegalArgumentException("A staged pair holds at most %d bytes a file".formatted(maxBytes));
        }
        // one look at the paths decides both: a stopped write is left staged only when this write is refused as well
        var occupied = occupied();
        settle(occupied.isPresent());
        if (occupied.isPresent()) {
            throw new UncheckedIOException("Staged pair is not written: " + file, new FileSystemException(
                    occupied.get().toString(), null, "the path holds something other than a regular file"));
        }
        var stagedFile = staged(file, transactionId);
        var companion = staged(sidecar, transactionId);
        try {
            SyncedFiles.writeNew(stagedFile, content);
            SyncedFiles.writeNew(companion, sidecarContent == null ? NO_SIDECAR : sidecarContent);
            SyncedFiles.forceDirectory(directory());
            hook.reached(Step.STAGED);
            Files.move(stagedFile, file, StandardCopyOption.ATOMIC_MOVE);
            SyncedFiles.forceDirectory(directory());
            hook.reached(Step.FILE_REPLACED);
            applyCompanion(companion, sidecarContent == null);
            hook.reached(Step.SIDECAR_SETTLED);
        } catch (IOException e) {
            throw new UncheckedIOException("Staged pair cannot be written: " + file, e);
        }
    }

    /**
     * The first path of the pair, the file before the sidecar, that holds something other than a regular file. No write
     * and no settling replaces what lies there.
     *
     * @return the occupied path; empty where each of the two holds a regular file or nothing
     */
    public Optional<Path> occupied() {
        return Stream.of(file, sidecar).filter(path -> Files.exists(path, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)).findFirst();
    }

    /**
     * The sidecar of a write that has replaced the file and waits for an {@linkplain #occupied() occupied} path. Until
     * it is applied, the file in place belongs to it and not to what the sidecar's path holds. A reader that has
     * settled the pair verifies the file with this one.
     *
     * @return the waiting companion, or empty where no path is occupied or no write waits behind the replaced file
     * @throws UncheckedIOException if the directory cannot be listed or a staged file cannot be read
     */
    public Optional<Companion> waitingCompanion() {
        if (occupied().isEmpty()) {
            return Optional.empty();
        }
        try {
            Optional<Companion> waiting = Optional.empty();
            for (var transactionId : stagedTransactions()) {
                var companion = staged(sidecar, transactionId);
                var content = bounded(companion);
                var inPlace = Files.exists(staged(file, transactionId), LinkOption.NOFOLLOW_LINKS)
                        ? Optional.<byte[]>empty() : bounded(file);
                if (content.isPresent() && inPlace.isPresent()
                        && fits(companion, content.get(), inPlace.get())) {
                    waiting = Optional.of(new Companion(companion, noSidecar(content.get())));
                }
            }
            return waiting;
        } catch (IOException e) {
            throw new UncheckedIOException("Stopped write cannot be read: " + file, e);
        }
    }

    /**
     * Settles the stopped writes of the pair, in the ascending order of their transaction ids: a staged file with its
     * companion is rolled forward when the companion is the marker of "no sidecar" or records the size and SHA-256 of
     * the staged file, and is discarded otherwise; a staged file without a companion is discarded; a companion whose
     * file was already replaced is applied when it is the marker or matches the file in place, and is discarded
     * otherwise. An empty companion is a torn one: the write stopped before its content was there. No file above the
     * bound of the pair is read: its staging is discarded as it is, and a staged file is read only when its companion
     * is there.
     * <p>
     * A write that would be completed while a path of the pair is {@linkplain #occupied() occupied} is left staged and
     * is no entry of the answer: the settling goes on, so no read fails for it, and the first one after the path is
     * free completes the write.
     *
     * @param transaction a transaction that holds the lock of the pair
     * @return what was done, one entry per stopped write that was completed or discarded; empty if nothing was staged
     *         or the directory does not exist or is none
     * @throws InternalFaultException if the transaction does not hold the lock; nothing was touched then
     * @throws UncheckedIOException   if the directory cannot be listed or a staged file cannot be read, moved or
     *                                deleted
     */
    public List<Settled> settle(LockTransaction transaction) {
        StoreLockGuard.requireHeld(transaction, file, lockKey);
        return settle(occupied().isPresent());
    }

    private List<Settled> settle(boolean blocked) {
        var settled = new ArrayList<Settled>();
        try {
            for (var transactionId : stagedTransactions()) {
                var outcome = settle(transactionId, blocked);
                LOGGER.debug("Stopped write '%s' of '%s': %s", transactionId, file, outcome);
                if (outcome != Outcome.BLOCKED) {
                    settled.add(new Settled(transactionId, outcome == Outcome.COMPLETED));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Stopped write cannot be settled: " + file, e);
        }
        return List.copyOf(settled);
    }

    private Outcome settle(TransactionId transactionId, boolean blocked) throws IOException {
        var stagedFile = staged(file, transactionId);
        var companion = staged(sidecar, transactionId);
        // the companion first: a staged file without one is discarded unread, whatever its size
        var companionContent = bounded(companion);
        var fileStaged = Files.isRegularFile(stagedFile, LinkOption.NOFOLLOW_LINKS);
        // the file the companion belongs to: the staged one, or the one in place that was replaced already
        var described = fileStaged ? stagedFile : file;
        var content = companionContent.isPresent() ? bounded(described) : Optional.<byte[]>empty();
        if (content.isEmpty() || !fits(companion, companionContent.get(), content.get())) {
            discard(companion);
            discard(stagedFile);
            SyncedFiles.forceDirectory(directory());
            return Outcome.DISCARDED;
        }
        if (blocked) {
            return Outcome.BLOCKED;
        }
        if (fileStaged) {
            Files.move(stagedFile, file, StandardCopyOption.ATOMIC_MOVE);
            SyncedFiles.forceDirectory(directory());
        }
        applyCompanion(companion, noSidecar(companionContent.get()));
        return Outcome.COMPLETED;
    }

    /** Deletes a staged name. A directory of that name is no part of a write and is left with what it holds. */
    private static void discard(Path staged) throws IOException {
        if (!Files.isDirectory(staged, LinkOption.NOFOLLOW_LINKS)) {
            Files.deleteIfExists(staged);
        }
    }

    /** The content of a regular file within the bound; empty for a file that is absent, no regular file or larger. */
    private Optional<byte[]> bounded(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > maxBytes) {
            return Optional.empty();
        }
        return Optional.of(Files.readAllBytes(path));
    }

    private static boolean noSidecar(byte[] companionContent) {
        return Arrays.equals(NO_SIDECAR, companionContent);
    }

    /** The marker of "no sidecar" fits every file; a sidecar fits the file whose size and SHA-256 it records. */
    private static boolean fits(Path companion, byte[] companionContent, byte[] content) {
        if (noSidecar(companionContent)) {
            return true;
        }
        if (companionContent.length == 0) {
            return false;
        }
        try {
            return EnrolmentSidecar.read(companion, companionContent).matches(content);
        } catch (StoreRefusal e) {
            LOGGER.debug(e, "The staged sidecar '%s' cannot be read", companion);
            return false;
        }
    }

    private void applyCompanion(Path companion, boolean noSidecar) throws IOException {
        if (noSidecar) {
            Files.deleteIfExists(sidecar);
            Files.deleteIfExists(companion);
        } else {
            Files.move(companion, sidecar, StandardCopyOption.ATOMIC_MOVE);
        }
        SyncedFiles.forceDirectory(directory());
    }

    private List<TransactionId> stagedTransactions() throws IOException {
        var ids = new TreeSet<String>();
        var filePrefix = file.getFileName() + TransactionId.STAGED_TMP;
        var sidecarPrefix = sidecar.getFileName() + TransactionId.STAGED_TMP;
        try (var entries = Files.newDirectoryStream(directory())) {
            for (var entry : entries) {
                var name = entry.getFileName().toString();
                // a write stages regular files alone, so nothing else is a stopped write
                if ((name.startsWith(filePrefix) || name.startsWith(sidecarPrefix))
                        && Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) {
                    idOf(name, name.startsWith(filePrefix) ? filePrefix : sidecarPrefix).ifPresent(ids::add);
                }
            }
        } catch (NoSuchFileException | NotDirectoryException e) {
            LOGGER.debug(e, "The directory of '%s' does not exist or is none, nothing is staged", file);
            return List.of();
        }
        return ids.stream().map(TransactionId::new).toList();
    }

    private static Optional<String> idOf(String name, String prefix) {
        return TransactionId.ofSuffix(name).map(TransactionId::value)
                .filter(id -> name.length() == prefix.length() + id.length());
    }

    private Path directory() {
        return Objects.requireNonNull(file.getParent(), "directory");
    }

    private static Path staged(Path target, TransactionId transactionId) {
        return target.resolveSibling(target.getFileName() + TransactionId.STAGED_TMP + transactionId.value());
    }
}
