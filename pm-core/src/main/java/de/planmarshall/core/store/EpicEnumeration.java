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

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.LockManager;

/**
 * The enumeration of the epics over both roots (Filesystem Layout § Plan &amp; Epic Archives, Enumeration).
 * <p>
 * Every enumeration covers the active root {@code .marshall/epics/} and the archived root
 * {@code .marshall/archived-epics/}, and reports per root {@code root}, {@code exists}, {@code listed},
 * {@code entries_scanned} and {@code unreadable}, so "zero epics" is distinguishable from "root not scanned". A
 * directory whose header is absent, unreadable or another epic's is named as unreadable and does not enter the listing;
 * the other epics stay readable.
 * <p>
 * The sibling listing leaves out every archived snapshot whose {@code epic_id} equals the enumerating epic's own, so an
 * epic never lists itself among its siblings however often it was archived. Headers are read through
 * {@link EpicLinkage#header}, which reads them through {@link EpicHeaderStore}.
 *
 * @since 0.1
 */
public final class EpicEnumeration {

    private final EpicLinkage headers;

    /**
     * @param lockManager the lock manager of the runtime
     * @param base        the base directory of the runtime
     * @param projectId   the project
     */
    public EpicEnumeration(LockManager lockManager, Path base, String projectId) {
        this.headers = new EpicLinkage(lockManager, base, projectId);
    }

    /**
     * Lists the epics of both roots.
     *
     * @param activeRoot   the active epic root, {@code .marshall/epics/}
     * @param archivedRoot the archived epic root, {@code .marshall/archived-epics/}
     * @return the report per root
     */
    public Report list(Path activeRoot, Path archivedRoot) {
        return new Report(scan(activeRoot, true), scan(archivedRoot, false));
    }

    /**
     * @param root   the root to scan
     * @param active whether the root is the active one, where a directory is the epic its name states: another epic's
     *               header there is a fault, not an epic of the root
     */
    private RootReport scan(Path root, boolean active) {
        Objects.requireNonNull(root, "root");
        var listed = new ArrayList<EpicSummary>();
        var unreadable = new ArrayList<Path>();
        var scanned = 0L;
        List<Path> directories;
        try {
            directories = EpicLinkage.directories(root);
        } catch (UncheckedIOException e) {
            return new RootReport(root, Files.isDirectory(root), List.of(), 0, List.of(),
                    "the root cannot be listed: " + e.getMessage());
        }
        for (var directory : directories) {
            scanned++;
            try {
                Optional<EpicHeader> header = headers.header(directory);
                var name = directory.getFileName() == null ? "" : directory.getFileName().toString();
                if (header.isEmpty() || active && !header.get().epicId().equals(name)) {
                    unreadable.add(directory);
                } else {
                    listed.add(new EpicSummary(header.get().epicId(), directory, header.get().lifecycle()));
                }
            } catch (StoreRefusal | IllegalArgumentException | UncheckedIOException _) {
                unreadable.add(directory);
            }
        }
        return new RootReport(root, Files.isDirectory(root), listed, scanned, unreadable, null);
    }

    /**
     * One epic of a root.
     *
     * @param epicId    the {@code epic_id} of its header
     * @param directory its ledger directory
     * @param lifecycle its coarse lifecycle
     * @since 0.1
     */
    public record EpicSummary(String epicId, Path directory, EpicHeader.Lifecycle lifecycle) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public EpicSummary {
            Objects.requireNonNull(epicId, "epicId");
            Objects.requireNonNull(directory, "directory");
            Objects.requireNonNull(lifecycle, "lifecycle");
        }
    }

    /**
     * What a scan of one root found.
     *
     * @param root           the root
     * @param exists         whether the root is a directory
     * @param listed         the readable epics, sorted by directory name
     * @param entriesScanned the directory entries the scan looked at
     * @param unreadable     the directories that are not a readable epic
     * @param reason         why the root could not be listed; {@code null} when it was
     * @since 0.1
     */
    @Builder
    public record RootReport(Path root, boolean exists, List<EpicSummary> listed, long entriesScanned,
    List<Path> unreadable, @Nullable String reason) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public RootReport {
            Objects.requireNonNull(root, "root");
            listed = List.copyOf(Objects.requireNonNull(listed, "listed"));
            unreadable = List.copyOf(Objects.requireNonNull(unreadable, "unreadable"));
        }
    }

    /**
     * The enumeration over both roots.
     *
     * @param active   the report of the active root
     * @param archived the report of the archived root
     * @since 0.1
     */
    public record Report(RootReport active, RootReport archived) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Report {
            Objects.requireNonNull(active, "active");
            Objects.requireNonNull(archived, "archived");
        }

        /** @return every readable epic of both roots, the active ones first */
        public List<EpicSummary> all() {
            var all = new ArrayList<>(active.listed());
            all.addAll(archived.listed());
            return List.copyOf(all);
        }

        /**
         * The sibling listing of one epic: every readable epic of both roots, without an archived snapshot whose
         * {@code epic_id} is the enumerating epic's own.
         *
         * @param epicId the enumerating epic
         * @return the siblings
         */
        public List<EpicSummary> siblings(String epicId) {
            Objects.requireNonNull(epicId, "epicId");
            var siblings = new ArrayList<>(active.listed());
            archived.listed().stream().filter(epic -> !epic.epicId().equals(epicId)).forEach(siblings::add);
            return List.copyOf(siblings);
        }
    }
}
