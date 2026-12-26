/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import de.planmarshall.runtime.start.PosixModes;

/**
 * The recovery manifest of a {@link DecoyPlacement} and the runtime's own directory it lies in (PM-CLIENT-5, Harness
 * Profiles § Profile Verification; ADR runtime-worker/034): what a later run reads to remove what a killed run left.
 * <p>
 * The manifest names files a later run removes from the operator's home, so nobody but the runtime may write it. It
 * lies directly in one directory of the runtime, {@value DecoyPlacement#MANIFEST_DIRECTORY} below
 * {@code <PM_MCP_BASE>}, with mode {@code 0700}, which no job may write. That directory may lie below the home,
 * because {@code <PM_MCP_BASE>} does by default; every other place inside the home is refused, and so is a link at the
 * directory, at the manifest or at its lock.
 *
 * @param directory the runtime's directory, handed in by the caller
 * @param file      the manifest, directly inside that directory
 * @since 0.1
 */
public record RecoveryManifest(Path directory, Path file) {

    private static final String LOCK_SUFFIX = ".lock";

    private static final String STAGED_SUFFIX = ".tmp";

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the file does not lie directly in the directory
     */
    public RecoveryManifest {
        directory = Objects.requireNonNull(directory, "directory").toAbsolutePath().normalize();
        file = Objects.requireNonNull(file, "file").toAbsolutePath().normalize();
        if (!directory.equals(file.getParent())) {
            throw new IllegalArgumentException("The decoy manifest lies in the runtime's own directory: " + file);
        }
    }

    /** @return the lock beside the manifest, in the same directory */
    Path lockFile() {
        return file.resolveSibling(file.getFileName() + LOCK_SUFFIX);
    }

    /** @return the copy a rewrite writes before it replaces the manifest, in the same directory */
    Path stagedFile() {
        return file.resolveSibling(file.getFileName() + STAGED_SUFFIX);
    }

    /** @return the directory's real path, that of the deepest ancestor that exists for a directory still absent */
    private Path realDirectory() throws IOException {
        var existing = directory;
        while (existing.getParent() != null && !Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
            existing = existing.getParent();
        }
        return existing.toRealPath().resolve(existing.relativize(directory));
    }

    /**
     * Creates the runtime's directory with mode {@code 0700} when it is absent and refuses one that another user, or a
     * job of this user reaching it through a link, could have prepared. An existing directory is checked, never
     * repaired.
     *
     * @param realHome  the real home the manifest's entries lie below
     * @param locations the harness's locations, relative to the home; the runtime's directory lies in none of the
     *                  directories of the home that hold them
     * @throws IOException              if the directory cannot be created or inspected
     * @throws IllegalArgumentException if the directory is the home or lies above it, if it lies in the home under
     *                                  another name than {@value DecoyPlacement#MANIFEST_DIRECTORY} or in a directory
     *                                  of the harness, or if the directory, the manifest or its lock is a symbolic
     *                                  link; nothing is created then
     * @throws IllegalStateException    if the directory is no directory, belongs to another user than the home, or has
     *                                  another mode than {@code 0700}
     */
    void requirePrivateDirectory(Path realHome, List<Path> locations) throws IOException {
        for (var entry : new Path[]{directory, file, lockFile()}) {
            if (Files.isSymbolicLink(entry)) {
                throw new IllegalArgumentException("The decoy manifest must not be reached through a symbolic link: "
                        + entry);
            }
        }
        var real = realDirectory();
        if (realHome.startsWith(real) || real.startsWith(realHome)
                && !real.endsWith(DecoyPlacement.MANIFEST_DIRECTORY)) {
            throw new IllegalArgumentException("The decoy manifest lies in the runtime's own directory, not elsewhere "
                    + "in the home: " + directory);
        }
        refuseSharedDirectory(real, realHome, locations);
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectories(directory, PosixModes.directoryAttribute());
        }
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("The runtime's directory of the decoy manifest is no directory: "
                    + directory);
        }
        if (!Files.getOwner(directory, LinkOption.NOFOLLOW_LINKS).equals(Files.getOwner(realHome))) {
            throw new IllegalStateException("The directory of the decoy manifest belongs to another user: "
                    + directory);
        }
        var mode = Files.getPosixFilePermissions(directory, LinkOption.NOFOLLOW_LINKS);
        if (!PosixModes.DIRECTORY.equals(mode)) {
            throw new IllegalStateException("The directory of the decoy manifest has mode %s, expected %s: %s"
                    .formatted(PosixModes.octal(mode), PosixModes.octal(PosixModes.DIRECTORY), directory));
        }
    }

    /**
     * Refuses a directory inside one of the home the decoys go into: the harness writes there, so it is no directory of
     * the runtime, whatever its mode is. A directory of the harness that is a link counts by its target as well.
     */
    private void refuseSharedDirectory(Path real, Path realHome, List<Path> locations) throws IOException {
        for (var location : locations) {
            var shared = realHome.resolve(location.normalize().getName(0)).normalize();
            // A location that climbs out of the home names no directory of it; the check of the targets refuses it.
            if (shared.startsWith(realHome) && (real.startsWith(shared)
                    || Files.exists(shared) && real.startsWith(shared.toRealPath()))) {
                throw new IllegalArgumentException("The decoy manifest lies in the runtime's own directory, not in one "
                        + "of the harness: " + directory);
            }
        }
    }
}
