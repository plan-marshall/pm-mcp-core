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
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.EpicLedgerResolverPort;

/**
 * The one resolver of the epic ledger resolution seam inside the shared epic worktree (Filesystem Layout § Shared
 * Epic Worktree, *Epic Ledger Resolution Seam*; Model Work § Epic Ledger). It maps the worktree root, an epic id and a
 * root kind to the active ledger directory {@code .marshall/epics/<epic_id>/} or the archived directory
 * {@code .marshall/archived-epics/<epic_id>-<YYYY-MM-DD>/}, and it answers the two roots that {@link EpicLinkage} and
 * {@link EpicEnumeration} read.
 * <p>
 * Every path is confined to the worktree root through {@link PathConfinement}: a relative name with a parent segment,
 * an absolute name and a symbolic link that leads out of the worktree are refused with an
 * {@link IllegalArgumentException}; the resolver never answers a path of the primary checkout. {@link #ledgerDirectory}
 * resolves the active ledger directory without touching the filesystem; {@link #ensureLedgerDirectory} creates it
 * inside the worktree when it does not exist, so the first header of a new epic lands there and never in the primary
 * checkout.
 * <p>
 * A git operation on the shared epic worktree runs under the project-wide epics-worktree lock taken after the epic
 * lock ({@link #acquireGitLocks}).
 *
 * @param worktreeRoot the root of the shared epic worktree
 * @since 0.1
 */
public record EpicLedgerResolver(Path worktreeRoot) implements EpicLedgerResolverPort {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)
            .withZone(ZoneOffset.UTC);

    private static final String PARENT = "..";

    private static final String EPIC_ID = "epicId";

    /**
     * @throws NullPointerException     if the root is {@code null}
     * @throws IllegalArgumentException if the root is not a worktree below {@code .marshall/local/worktrees}, so a
     *                                  primary checkout can never be handed in
     */
    public EpicLedgerResolver {
        worktreeRoot = Objects.requireNonNull(worktreeRoot, "worktreeRoot").toAbsolutePath().normalize();
        var parent = worktreeRoot.getParent();
        if (parent == null || !"_epics".equals(worktreeRoot.getFileName().toString())
                || !parent.toString().replace('\\', '/').endsWith("/.marshall/local/worktrees")) {
            throw new IllegalArgumentException(
                    "EpicLedgerResolver takes the shared epic worktree, not the primary checkout: " + worktreeRoot);
        }
    }

    /**
     * The lookup answer of {@link #lookupArchivedDirectory(String)}: a found directory, an answered absence, or an
     * indeterminate read of an archived header.
     *
     * @since 0.1
     */
    public sealed interface ArchivedDirectory
            permits ArchivedDirectory.Found, ArchivedDirectory.Absent, ArchivedDirectory.Indeterminate {

        /**
         * @param directory the archived directory
         */
        record Found(Path directory) implements ArchivedDirectory {
        }

        /** No readable archived header names the epic. */
        record Absent() implements ArchivedDirectory {
        }

        /**
         * An archived header could not be read, so the read is indeterminate and never "no epic".
         *
         * @param directory the unreadable archived directory
         * @param reason    the failure's message
         */
        record Indeterminate(String directory, String reason) implements ArchivedDirectory {
        }
    }

    /** @return the active epic ledger root {@code .marshall/epics/} inside the worktree */
    public Path activeRoot() {
        return confine(LedgerPaths.ACTIVE_DIRECTORY);
    }

    /** @return the archived epic ledger root {@code .marshall/archived-epics/} inside the worktree */
    public Path archivedRoot() {
        return confine(LedgerPaths.ARCHIVED_DIRECTORY);
    }

    /**
     * Confines a repository-relative path to the shared epic worktree.
     *
     * @param relativePath the repository-relative path
     * @return the canonical path inside the worktree
     * @throws IllegalArgumentException if the path is absolute, holds a parent segment, cannot be parsed, or leaves
     *                                  the worktree (a symbolic link out among them)
     */
    public Path confine(String relativePath) {
        Objects.requireNonNull(relativePath, "relativePath");
        Path candidate;
        try {
            candidate = Path.of(relativePath);
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("The ledger path cannot be parsed: " + relativePath, e);
        }
        if (candidate.isAbsolute() || parentSegment(candidate)) {
            throw new IllegalArgumentException("The ledger path leaves the worktree: " + relativePath);
        }
        var outcome = PathConfinement.confine(new WorkspaceRoots(worktreeRoot, Set.of()), relativePath);
        return switch (outcome) {
            case ConfinementOutcome.Confined(Path confinedPath) -> confinedPath;
            case ConfinementOutcome.Rejected(var reason) -> throw new IllegalArgumentException(
                    "The ledger path leaves the worktree (" + reason + "): " + relativePath);
        };
    }

    private static boolean parentSegment(Path candidate) {
        for (var segment : candidate) {
            if (PARENT.equals(segment.toString())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves the active ledger directory of an epic inside the worktree without creating anything.
     *
     * @param epicId the epic
     * @return the confined ledger directory inside the worktree
     * @throws IllegalArgumentException if the epic id is not an identifier, or the directory leaves the worktree
     */
    @Override
    public Path ledgerDirectory(String epicId) {
        var id = LockKey.identifier(epicId, EPIC_ID);
        return confine(LedgerPaths.ACTIVE_DIRECTORY + "/" + id);
    }

    /**
     * Ensures the active ledger directory of an epic exists inside the worktree, creating it and its parents when
     * absent (the header store creates no parent).
     *
     * @param epicId the epic
     * @return the confined ledger directory inside the worktree
     * @throws IllegalArgumentException if the epic id is not an identifier, or the directory leaves the worktree
     * @throws UncheckedIOException     if the directory cannot be created
     */
    public Path ensureLedgerDirectory(String epicId) {
        var directory = ledgerDirectory(epicId);
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("The epic ledger directory cannot be created: " + directory, e);
        }
        return directory;
    }

    /**
     * Resolves the archived ledger directory of an epic for the instant of the archive. The UTC date of the instant
     * is the dated suffix; a suffix is never parsed for identity.
     *
     * @param epicId the epic
     * @param at     the instant of the archive
     * @return the canonical archived directory inside the worktree
     * @throws IllegalArgumentException if the epic id is not an identifier, or the directory leaves the worktree
     */
    @Override
    public Path archivedDirectory(String epicId, Instant at) {
        var id = LockKey.identifier(epicId, EPIC_ID);
        Objects.requireNonNull(at, "at");
        return confine(LedgerPaths.ARCHIVED_DIRECTORY + "/" + id + "-" + DATE.format(at));
    }

    /**
     * Finds the archived ledger directory that holds the epic's header, identified by the {@code epic_id} of
     * {@code epic.json} and never by the dated suffix of its directory name.
     *
     * @param epicId the epic
     * @return the archived directory, or empty when no readable archived header names the epic
     * @throws IllegalArgumentException if the epic id is not an identifier, or the archived root leaves the worktree
     * @throws IllegalStateException    if an archived header could not be read, so the lookup is indeterminate and
     *                                  never "no epic"
     */
    @Override
    public Optional<Path> existingArchivedDirectory(String epicId) {
        return switch (lookupArchivedDirectory(epicId)) {
            case ArchivedDirectory.Found(var directory) -> Optional.of(directory);
            case ArchivedDirectory.Absent _ -> Optional.empty();
            case ArchivedDirectory.Indeterminate(var directory, var reason) -> throw new IllegalStateException(
                    "An archived ledger header is unreadable (" + directory + "): " + reason);
        };
    }

    /**
     * Reads the archived ledger directory that holds the epic's header, as a value: an unreadable header is
     * indeterminate and never reads as an absent epic.
     *
     * @param epicId the epic
     * @return found, absent, or indeterminate naming the unreadable directory
     * @throws IllegalArgumentException if the epic id is not an identifier, or the archived root leaves the worktree
     */
    public ArchivedDirectory lookupArchivedDirectory(String epicId) {
        var id = LockKey.identifier(epicId, EPIC_ID);
        var archivedRootPath = archivedRoot();
        if (Files.notExists(archivedRootPath)) {
            return new ArchivedDirectory.Absent();
        }
        if (!Files.isDirectory(archivedRootPath)) {
            return new ArchivedDirectory.Indeterminate("", "the archived root is not a readable directory");
        }
        final List<Path> entries;
        try {
            entries = archivedEntries(archivedRootPath);
        } catch (UncheckedIOException e) {
            return new ArchivedDirectory.Indeterminate("", "the archived root cannot be listed: " + e.getMessage());
        }
        ArchivedDirectory.Indeterminate indeterminate = null;
        for (var entry : entries) {
            var answer = archivedEntry(entry, id);
            if (answer instanceof ArchivedDirectory.Found) {
                return answer;
            }
            if (indeterminate == null && answer instanceof ArchivedDirectory.Indeterminate bad) {
                indeterminate = bad;
            }
        }
        return indeterminate != null ? indeterminate : new ArchivedDirectory.Absent();
    }

    private List<Path> archivedEntries(Path root) {
        try (var entries = Files.list(root)) {
            return entries.sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The archived epic root cannot be listed: " + root, e);
        }
    }

    private ArchivedDirectory archivedEntry(Path entry, String id) {
        if (Files.isSymbolicLink(entry) || !Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
            return new ArchivedDirectory.Indeterminate(entry.getFileName().toString(),
                    "the archived entry is a symbolic link or not a plain directory");
        }
        return lookupArchivedDirectory(entry, id);
    }

    private ArchivedDirectory lookupArchivedDirectory(Path directory, String id) {
        var name = directory.getFileName().toString();
        try {
            var relative = LedgerPaths.ARCHIVED_DIRECTORY + "/" + name + "/" + EpicHeaderStore.FILE_NAME;
            var headerFile = confine(relative);
            var content = StoreSnapshot.read(headerFile).content();
            if (content.isEmpty()) {
                return new ArchivedDirectory.Indeterminate(name, "the archived directory holds no header");
            }
            return EpicHeaderCodec.read(headerFile, content.get()).epicId().equals(id)
                    ? new ArchivedDirectory.Found(directory) : new ArchivedDirectory.Absent();
        } catch (StoreRefusal | IllegalArgumentException | UncheckedIOException e) {
            return new ArchivedDirectory.Indeterminate(name, e.getMessage());
        }
    }

    /**
     * Acquires the epic lock and then the project-wide epics-worktree lock in one transaction, which is the order
     * every git operation on the shared epic worktree runs under.
     *
     * @param transaction the transaction
     * @param base        the base directory of the runtime
     * @param projectId   the project
     * @param epicId      the epic
     * @throws NullPointerException     if the transaction is {@code null}
     * @throws IllegalArgumentException if the project or epic id is not an identifier
     * @throws de.planmarshall.core.service.InternalFaultException if the lock manager refuses the acquisition, as it
     *                                                              refuses any out-of-order acquisition
     */
    public static void acquireGitLocks(LockTransaction transaction, Path base, String projectId, String epicId) {
        Objects.requireNonNull(transaction, "transaction");
        transaction.acquire(LockKey.epic(base, projectId, epicId));
        transaction.acquire(LockKey.epicsWorktree(base, projectId));
    }
}
