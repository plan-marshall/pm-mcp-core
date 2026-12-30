/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JobId;

/**
 * The job-private directory {@code <PM_MCP_BASE>/run/jobs/<job_id>/} of a job
 * (doc/specification/filesystem-layout/02-machine-runtime.adoc, Job-Private Directories). The recovery of the job's
 * scope removes the directory of every job whose record has {@code status: ended}, whatever its fate, those settled
 * by the recovery included, so no login copy of a harness probe or a worker's data directory waits for the periodic
 * sweep.
 * <p>
 * A removal never follows a symbolic link below the base: a link on the path below the base keeps the directory
 * untouched for the operator, and a link inside the directory is unlinked without touching its target. The base path
 * itself is the operator's trusted root and may be a symbolic link, as {@link OnboardingEntries} follows it; only the
 * components below the base are checked for links. The directory of a value that is no job id is never selected.
 *
 * @since 0.1
 */
@UtilityClass
public class JobPrivateDirectories {

    /** The directory of the job-private directories below the base. */
    static final String RUN_JOBS = "run/jobs";

    /**
     * Removes the job-private directory of one ended job, or of a launch that never became a job, where it exists.
     *
     * @param base  the base directory of the runtime
     * @param jobId the job
     * @throws UncheckedIOException if the directory cannot be removed
     */
    public static void remove(Path base, JobId jobId) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(jobId, "jobId");
        var canonical = base.toAbsolutePath().normalize();
        var directory = canonical.resolve(RUN_JOBS).resolve(jobId.value());
        if (linkBelow(canonical, directory).isPresent()) {
            return;
        }
        try {
            Files.readAttributes(directory, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException _) {
            return;
        } catch (IOException e) {
            throw new UncheckedIOException("Job-private directory cannot be read: " + directory, e);
        }
        removeTree(directory);
    }

    /**
     * @param root   the trusted root of the removal; its own path is followed even when it is a symbolic link
     * @param target the entry to remove
     * @return the first component below the root on the path to the target that is a symbolic link; empty when every
     *         component below the root is a real directory or file
     */
    private static Optional<Path> linkBelow(Path root, Path target) {
        var current = root;
        for (var component : root.relativize(target)) {
            current = current.resolve(component);
            if (Files.isSymbolicLink(current)) {
                return Optional.of(current);
            }
        }
        return Optional.empty();
    }

    /**
     * Removes a directory tree without following a link: a link is deleted as the entry it is, and its target is
     * untouched.
     */
    private static void removeTree(Path root) {
        if (Files.isSymbolicLink(root) || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            removeFile(root);
            return;
        }
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path directory, @Nullable IOException failure)
                        throws IOException {
                    if (failure != null) {
                        throw failure;
                    }
                    Files.delete(directory);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Job-private directory cannot be removed: " + root, e);
        }
    }

    private static void removeFile(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Job-private directory cannot be removed: " + file, e);
        }
    }
}
