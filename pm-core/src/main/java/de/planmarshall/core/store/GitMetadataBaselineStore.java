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
import java.io.InterruptedIOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The git-metadata baseline of a project below its machine store (PM-WATCH-JOB-48, ADR {@code runtime-job/026}):
 * {@code <PM_MCP_BASE>/projects/<project_id>/git-metadata/baseline.json}
 * ({@link ProjectStore.Directory#GIT_METADATA}), read and written by {@link GitMetadataBaselineCodec}.
 * <p>
 * The read is lock-free and tells an absent baseline (the project has none yet) from a refused one: a torn, truncated
 * or foreign document and one of another format version are the {@link StoreRefusal} of the reader, never an empty
 * baseline. The write replaces the file by one atomic rename and forces its directory, so a concurrent read sees the
 * content before or after a write and never a part of one; a write that cannot be made is an
 * {@link UncheckedIOException} — before the rename the file is unchanged, and after it the file holds the new content
 * and only its durability failed.
 * <p>
 * Each write takes a temporary file of its own, a name the store's legal entry namespace ({@value #FILE_NAME}) does
 * not contain. {@link #LOCK_FILE_NAME} beside it is the advisory lock of a read-modify-write ({@link #locked}); it
 * carries no content and is never removed.
 *
 * @since 0.1
 */
public final class GitMetadataBaselineStore {

    /** The name of the baseline below the project store's git-metadata directory. */
    public static final String FILE_NAME = "baseline.json";

    /** The name of the lock file a cross-process read-modify-write of the baseline holds. */
    public static final String LOCK_FILE_NAME = "baseline.lock";

    /** The prefix and suffix of the temporary file of a write; a name the one legal entry name never has. */
    private static final String TEMPORARY_PREFIX = "baseline-";
    private static final String TEMPORARY_SUFFIX = ".tmp";

    /** How long a read-modify-write waits for the advisory lock of another process before it fails. */
    private static final Duration DEFAULT_LOCK_WAIT = Duration.ofSeconds(10);

    /** How long one attempt of the bounded wait sleeps before it tries the lock again. */
    private static final long LOCK_POLL_MILLIS = 50;

    private static final FileAttribute<Set<PosixFilePermission>> OWNER_ONLY_DIRECTORY =
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));

    private static final FileAttribute<Set<PosixFilePermission>> OWNER_ONLY_FILE =
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"));

    private final Path directory;
    private final Duration lockWait;

    /**
     * @param directory the git-metadata directory of a project's store
     * @throws NullPointerException if the directory is {@code null}
     */
    public GitMetadataBaselineStore(Path directory) {
        this(directory, DEFAULT_LOCK_WAIT);
    }

    /**
     * @param directory the git-metadata directory of a project's store
     * @param lockWait  how long a read-modify-write waits for the advisory lock before it fails
     * @throws NullPointerException if a parameter is {@code null}
     */
    GitMetadataBaselineStore(Path directory, Duration lockWait) {
        this.directory = Objects.requireNonNull(directory, "directory").toAbsolutePath().normalize();
        this.lockWait = Objects.requireNonNull(lockWait, "lockWait");
    }

    /**
     * @param store a project store
     * @return the baseline store of its git-metadata directory
     */
    public static GitMetadataBaselineStore of(ProjectStore store) {
        return new GitMetadataBaselineStore(
                Objects.requireNonNull(store, "store").directory(ProjectStore.Directory.GIT_METADATA));
    }

    /** @return the baseline file, absolute and normalized */
    public Path file() {
        return directory.resolve(FILE_NAME);
    }

    /** @return the lock file a cross-process read-modify-write of the baseline holds, absolute and normalized */
    public Path lockFile() {
        return directory.resolve(LOCK_FILE_NAME);
    }

    /**
     * Runs the action while holding the store's advisory lock, so two runtimes on one project's store serialise their
     * read-modify-write. The lock is released when the action ends, by the runtime or by an exception. A lock another
     * process holds is waited for at most the wait this store was built with and then fails, so a stalled foreign holder
     * cannot block this runtime without bound.
     *
     * @param action the read-modify-write to run under the lock
     * @throws UncheckedIOException if the lock file cannot be opened, the lock is not taken inside the bound, or the
     *                              lock is already held by this runtime
     */
    public void locked(Runnable action) {
        Objects.requireNonNull(action, "action");
        try {
            Files.createDirectories(directory, OWNER_ONLY_DIRECTORY);
            try (var channel = FileChannel.open(lockFile(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                var lock = awaitLock(channel);
                if (lock.isEmpty()) {
                    throw new LockNotTakenException(
                            "Git-metadata baseline is locked by another process: " + lockFile(),
                            new IOException("the advisory lock was not taken within " + lockWait.toMillis() + "ms"));
                }
                var held = lock.get();
                try (held) {
                    action.run();
                }
            }
        } catch (InterruptedIOException e) {
            // an interrupted wait is a lock not taken, not a storage fault: the read-modify-write did not run, the store
            // is unchanged, and a later operation may take the lock, so the caller retries instead of holding the project
            throw new LockNotTakenException("Git-metadata baseline lock wait was interrupted: " + lockFile(), e);
        } catch (IOException e) {
            throw new UncheckedIOException("Git-metadata baseline cannot be locked: " + lockFile(), e);
        } catch (OverlappingFileLockException e) {
            throw new LockNotTakenException("Git-metadata baseline is locked in this runtime: " + lockFile(),
                    new IOException(e));
        }
    }

    /**
     * The store's advisory lock was not taken: another process held it for the whole bound, this runtime holds it
     * already, or the wait was interrupted. The read-modify-write did not run, so the store is unchanged and a later
     * operation may take the lock. A lock FILE that cannot be opened is a {@link UncheckedIOException} instead, because
     * no later attempt can open it.
     */
    public static final class LockNotTakenException extends UncheckedIOException {

        private static final long serialVersionUID = 1L;

        LockNotTakenException(String message, IOException cause) {
            super(message, cause);
        }
    }

    /**
     * @param channel the channel of the lock file
     * @return the lock; empty when another process held it for the whole bound
     * @throws InterruptedIOException when the wait was interrupted, so the caller reports a fault of its own rather
     *                                than reading the interruption as a foreign holder
     */
    private Optional<FileLock> awaitLock(FileChannel channel) throws IOException {
        var deadline = System.nanoTime() + lockWait.toNanos();
        while (true) {
            var lock = channel.tryLock();
            if (lock != null) {
                return Optional.of(lock);
            }
            if (System.nanoTime() >= deadline) {
                return Optional.empty();
            }
            try {
                Thread.sleep(LOCK_POLL_MILLIS);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("the wait for " + lockFile() + " was interrupted");
            }
        }
    }

    /**
     * Reads the baseline without a lock.
     *
     * @return the baseline; empty if the project holds none
     * @throws StoreRefusal         if the document is torn, foreign, of another format version, or unreadable
     * @throws UncheckedIOException if the file exists and cannot be read
     */
    public Optional<GitMetadataBaseline> read() {
        var file = file();
        return StoreSnapshot.read(file).content().map(document -> GitMetadataBaselineCodec.read(file, document));
    }

    /**
     * Replaces the baseline in one atomic rename and forces its directory. Each write uses a temporary file of its own,
     * so two writers never share one; a failure before the rename leaves the file as it was, and a failure of the
     * directory force after the rename is a durability failure whose content is already the new one.
     *
     * @param baseline the baseline to store
     * @throws UncheckedIOException if the directory or the file cannot be written
     */
    public void write(GitMetadataBaseline baseline) {
        Objects.requireNonNull(baseline, "baseline");
        var file = file();
        @Nullable Path temporary = null;
        try {
            Files.createDirectories(directory, OWNER_ONLY_DIRECTORY);
            temporary = Files.createTempFile(directory, TEMPORARY_PREFIX, TEMPORARY_SUFFIX, OWNER_ONLY_FILE);
            Files.delete(temporary);
            SyncedFiles.writeNew(temporary, GitMetadataBaselineCodec.write(baseline));
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            temporary = null;
            SyncedFiles.forceDirectory(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("Git-metadata baseline cannot be written: " + file, e);
        } finally {
            deleteQuietly(temporary);
        }
    }

    private static void deleteQuietly(@Nullable Path temporary) {
        if (temporary == null) {
            return;
        }
        try {
            Files.deleteIfExists(temporary);
        } catch (IOException _) {
            // the write failed already; a leftover temporary file is swept by the next write of its own name
        }
    }
}
