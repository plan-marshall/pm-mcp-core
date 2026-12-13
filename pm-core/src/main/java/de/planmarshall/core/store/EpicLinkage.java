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
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.LockManager;

/**
 * The epic linkage of a plan and the enumeration of the epics over both roots (Store Schemas § Origin and Epic Linkage;
 * Filesystem Layout § Plan &amp; Epic Archives).
 * <p>
 * Epic membership has one carrier, {@code origin.epic_id}. The resolver derives the linkage from it and the two roots the
 * caller passes in — the active root {@code .marshall/epics/} and the archived root
 * {@code .marshall/archived-epics/} — and reads every header {@code epic.json} through {@link EpicHeaderStore}:
 * <ul>
 * <li>{@code not_orchestrated} iff {@code origin.epic_id} is null;</li>
 * <li>{@code detached} iff it names an epic whose header is readable in the archived root; an epic is identified only by
 * the {@code epic_id} in its header, never by the dated suffix of its directory;</li>
 * <li>{@code indeterminate} iff it is set and the header is readable in neither root, and for every unreadable header —
 * {@code indeterminate} is never read as {@code not_orchestrated};</li>
 * <li>{@code orchestrated} otherwise.</li>
 * </ul>
 * The enumeration lists the epics of both roots and reports per root {@code root}, {@code exists}, {@code listed},
 * {@code entries_scanned} and {@code unreadable}, so "zero epics" is distinguishable from "root not scanned"; its
 * sibling listing leaves out every archived snapshot whose {@code epic_id} equals the enumerating epic's own.
 * <p>
 * The caller resolves the two roots — the epic ledger resolution seam of the shared epic worktree — and passes the
 * directories in; this type never resolves them.
 *
 * @since 0.1
 */
public final class EpicLinkage {

    /** The name of an epic's header below its directory. */
    public static final String HEADER_FILE_NAME = EpicHeaderStore.FILE_NAME;

    private final LockManager lockManager;
    private final Path base;
    private final String projectId;

    /**
     * @param lockManager the lock manager of the runtime
     * @param base        the base directory of the runtime
     * @param projectId   the project
     */
    public EpicLinkage(LockManager lockManager, Path base, String projectId) {
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
    }

    /**
     * Derives the linkage of a plan's epic.
     *
     * @param epicId      the plan's {@code origin.epic_id}; {@code null} when it names no epic
     * @param activeRoot  the active epic root, {@code .marshall/epics/}
     * @param archivedRoot the archived epic root, {@code .marshall/archived-epics/}
     * @return the linkage, with the directory the readable header was found in
     */
    public Resolution resolve(@Nullable String epicId, Path activeRoot, Path archivedRoot) {
        Objects.requireNonNull(activeRoot, "activeRoot");
        Objects.requireNonNull(archivedRoot, "archivedRoot");
        if (epicId == null) {
            return new Resolution(State.NOT_ORCHESTRATED, null, null, null);
        }
        return fromActiveRoot(epicId, activeRoot).orElseGet(() -> fromArchivedRoot(epicId, archivedRoot));
    }

    /** Answers the active root's verdict; empty when the epic's header is readable in neither directory there. */
    private Optional<Resolution> fromActiveRoot(String epicId, Path activeRoot) {
        var directory = activeRoot.resolve(epicId);
        try {
            var header = header(directory);
            if (header.isEmpty()) {
                return Optional.empty();
            }
            if (header.get().epicId().equals(epicId)) {
                return Optional.of(new Resolution(State.ORCHESTRATED, epicId, directory, null));
            }
            return Optional.of(indeterminate(epicId, "the active directory holds another epic's header: " + directory));
        } catch (StoreRefusal | IllegalArgumentException | UncheckedIOException e) {
            return Optional.of(indeterminate(epicId, "the active header is unreadable: " + e.getMessage()));
        }
    }

    private Resolution fromArchivedRoot(String epicId, Path archivedRoot) {
        List<Path> candidates;
        try {
            candidates = directories(archivedRoot);
        } catch (UncheckedIOException e) {
            return indeterminate(epicId, "the archived root cannot be listed: " + e.getMessage());
        }
        String unreadable = null;
        for (var directory : candidates) {
            try {
                var header = header(directory);
                if (header.isPresent()) {
                    if (header.get().epicId().equals(epicId)) {
                        return new Resolution(State.DETACHED, epicId, directory, null);
                    }
                } else if (unreadable == null) {
                    unreadable = "a directory holds no header: " + directory;
                }
            } catch (StoreRefusal | IllegalArgumentException | UncheckedIOException e) {
                if (unreadable == null) {
                    unreadable = "a header is unreadable: " + e.getMessage();
                }
            }
        }
        return indeterminate(epicId, unreadable == null
                ? "no header names the epic in either root: " + epicId
                : unreadable + "; the epic is readable in neither root");
    }

    private static Resolution indeterminate(String epicId, String reason) {
        return new Resolution(State.INDETERMINATE, epicId, null, reason);
    }

    /**
     * Reads the header of one epic directory through {@link EpicHeaderStore}. The lock key of the read is built from
     * the directory's name, which only names the lock file: an epic's identity is the {@code epic_id} in its header.
     *
     * @param directory an epic's ledger directory
     * @return the header; empty when the directory holds none
     * @throws StoreRefusal             if the document exists but does not have the one shape of an epic header
     * @throws IllegalArgumentException if the directory's name is no lock identifier
     * @throws UncheckedIOException     if the document exists and cannot be read
     */
    Optional<EpicHeader> header(Path directory) {
        var name = directory.getFileName() == null ? "" : directory.getFileName().toString();
        var file = directory.resolve(EpicHeaderStore.FILE_NAME);
        try {
            var store = new EpicHeaderStore(directory, LockKey.epic(base, projectId, name), lockManager);
            return store.read();
        } catch (IllegalArgumentException _) {
            // An archived basename longer than a lock identifier: the document is read through the header's codec,
            // because no lock key can name the directory. The identity stays the header's.
            return StoreSnapshot.read(file).content().map(document -> EpicHeaderCodec.read(file, document));
        }
    }

    /**
     * Lists the epic directories of a root, sorted by name; an absent root lists none.
     *
     * @param root a root
     * @return the directories below the root
     * @throws UncheckedIOException if the root exists and cannot be listed
     */
    static List<Path> directories(Path root) {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        var directories = new ArrayList<Path>();
        try (Stream<Path> entries = Files.list(root)) {
            entries.filter(entry -> Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)).forEach(directories::add);
        } catch (NoSuchFileException _) {
            return List.of();
        } catch (IOException e) {
            throw new UncheckedIOException("The epic root cannot be listed: " + root, e);
        }
        directories.sort(Comparator.comparing(path -> path.getFileName().toString()));
        return List.copyOf(directories);
    }

    /**
     * The linkage states the resolver derives (Store Schemas § Origin and Epic Linkage).
     *
     * @since 0.1
     */
    public enum State {
        /** The plan names no epic. */
        NOT_ORCHESTRATED(LandingDelivery.Linkage.NOT_ORCHESTRATED),
        /** The plan names an epic whose header is readable in the archived root. */
        DETACHED(LandingDelivery.Linkage.DETACHED),
        /** The plan names an epic whose header is readable in neither root, or an unreadable header. */
        INDETERMINATE(LandingDelivery.Linkage.INDETERMINATE),
        /** The plan names an epic whose header is readable in the active root. */
        ORCHESTRATED(LandingDelivery.Linkage.ORCHESTRATED);

        private final LandingDelivery.Linkage landingLinkage;

        State(LandingDelivery.Linkage landingLinkage) {
            this.landingLinkage = landingLinkage;
        }

        /** @return the name of the value in the specification and the documents */
        public String wireName() {
            return landingLinkage.wireName();
        }

        /** @return the same linkage as the landing stores read it */
        public LandingDelivery.Linkage landingLinkage() {
            return landingLinkage;
        }
    }

    /**
     * The linkage the resolver derived.
     *
     * @param state     the linkage state
     * @param epicId    the plan's {@code origin.epic_id}; {@code null} only for {@code not_orchestrated}
     * @param directory the directory the readable header was found in; {@code null} unless orchestrated or detached
     * @param reason    why the state is {@code indeterminate}; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Resolution(State state, @Nullable String epicId, @Nullable Path directory,
    @Nullable String reason) {

        /** @throws NullPointerException if the state is {@code null} */
        public Resolution {
            Objects.requireNonNull(state, "state");
        }

        /** @return whether the plan emits a landing to an inbox */
        public boolean reachesAnInbox() {
            return state.landingLinkage().keepsEnvelope();
        }

        /** @return the same linkage as the landing stores read it */
        public LandingDelivery.Linkage landingLinkage() {
            return state.landingLinkage();
        }
    }
}
