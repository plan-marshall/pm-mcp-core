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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The git-metadata baseline of a project below its machine store (PM-WATCH-JOB-48, ADR {@code runtime-job/026}):
 * {@code <PM_MCP_BASE>/projects/<project_id>/git-metadata/baseline.json}
 * ({@link ProjectStore.Directory#GIT_METADATA}), read and written by {@link GitMetadataBaselineCodec}.
 * <p>
 * The read is lock-free and tells an absent baseline (the project has none yet) from a refused one: a torn, truncated
 * or foreign document and one of another format version are the {@link StoreRefusal} of the reader, never an empty
 * baseline. The write replaces the file by one atomic rename and forces its directory, so a concurrent read sees the
 * content before or after a write and never a part of one; a write that cannot be made is an
 * {@link UncheckedIOException} and leaves the file as it was.
 * <p>
 * The temporary file of the write is {@value #TEMPORARY_FILE}, a name the store's legal entry namespace
 * ({@value #FILE_NAME}) does not contain.
 *
 * @since 0.1
 */
public final class GitMetadataBaselineStore {

    /** The name of the baseline below the project store's git-metadata directory. */
    public static final String FILE_NAME = "baseline.json";

    /** The name of the temporary file of a write; disjoint from the one legal entry name. */
    private static final String TEMPORARY_FILE = "baseline.json.tmp";

    private static final FileAttribute<Set<PosixFilePermission>> OWNER_ONLY_DIRECTORY =
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));

    private final Path directory;

    /**
     * @param directory the git-metadata directory of a project's store
     * @throws NullPointerException if the directory is {@code null}
     */
    public GitMetadataBaselineStore(Path directory) {
        this.directory = Objects.requireNonNull(directory, "directory").toAbsolutePath().normalize();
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
     * Replaces the baseline in one atomic rename and forces its directory.
     *
     * @param baseline the baseline to store
     * @throws UncheckedIOException if the directory or the file cannot be written; the file is left as it was
     */
    public void write(GitMetadataBaseline baseline) {
        Objects.requireNonNull(baseline, "baseline");
        var file = file();
        var temporary = directory.resolve(TEMPORARY_FILE);
        try {
            Files.createDirectories(directory, OWNER_ONLY_DIRECTORY);
            Files.deleteIfExists(temporary);
            SyncedFiles.writeNew(temporary, GitMetadataBaselineCodec.write(baseline));
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
            SyncedFiles.forceDirectory(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("Git-metadata baseline cannot be written: " + file, e);
        }
    }
}
