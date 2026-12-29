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

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Supplier;

import de.planmarshall.core.service.NeedsOperatorSource;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.runtime.job.DiskSpace;
import de.planmarshall.runtime.job.DiskSpace.Measured;

/**
 * The step of the periodic sweep that reads the free space of the machine store's disk and of each enrolled project's
 * disk again and admits the jobs a short disk held (Runtime Lifecycle § Periodic Sweep, Disk use). It runs once per
 * pass for the whole machine, also for a project whose recovery has not finished, so that a held job needs neither a
 * client nor a freed slot to go on.
 * <p>
 * It is the source of the need {@code disk_short} as well: one item per short disk, which goes away with the first
 * reading that finds enough space.
 *
 * @since 0.1
 */
public final class ShortDiskStep implements SweepStep, NeedsOperatorSource {

    /** The resource that shows the free space, {@code runtime.disk.free}. */
    private static final String ADDRESS = "/api/v1/system/metrics";

    private static final CuiLogger LOGGER = new CuiLogger(ShortDiskStep.class);

    private final Path base;
    private final EnrolledProjects enrolled;
    private final DiskSpace diskSpace;
    private final Supplier<List<JobId>> admission;

    /**
     * @param base      the base directory of the runtime
     * @param enrolled  the enrolled projects
     * @param diskSpace the free space of the disks, the same object the job runner asks
     * @param admission admits the held jobs, {@code SubprocessJobRunner.admitHeld()}
     */
    public ShortDiskStep(Path base, EnrolledProjects enrolled, DiskSpace diskSpace, Supplier<List<JobId>> admission) {
        this.base = Objects.requireNonNull(base, "base");
        this.enrolled = Objects.requireNonNull(enrolled, "enrolled");
        this.diskSpace = Objects.requireNonNull(diskSpace, "diskSpace");
        this.admission = Objects.requireNonNull(admission, "admission");
    }

    @Override
    public Name name() {
        return Name.SHORT_DISK;
    }

    /** Reads every disk and admits what waited; the project named is of no account. */
    @Override
    public RecoveryStep.Outcome run(String projectId, Instant at) {
        var roots = new TreeMap<String, Path>();
        var unread = 0;
        var projects = enrolled.projectIds();
        for (var project : projects) {
            try {
                if (new ProjectStore(base, project).readIdentity() instanceof ProjectStore.Present(var identity)) {
                    roots.put(project, Path.of(identity.projectRoot()));
                }
            } catch (UncheckedIOException failure) {
                // one project must not keep the disks of the others from their reading, nor their jobs held
                LOGGER.debug(failure, "The disk of the project %s is not read", project);
                unread++;
            }
        }
        diskSpace.readAll(projects, roots);
        var admitted = admission.get().size();
        var disks = diskSpace.shortDisks().size();
        var report = disks + admitted + unread == 0 ? "short disks and admitted jobs: none"
                : "short disks: %s, admitted jobs: %s".formatted(disks, admitted);
        return new RecoveryStep.Outcome.Done(unread == 0 ? report : report + ", unread projects: " + unread);
    }

    @Override
    public List<Kind> ownedKinds() {
        return List.of(Kind.DISK_SHORT);
    }

    @Override
    public List<Entry> contributions() {
        var disks = diskSpace.shortDisks();
        return disks.isEmpty() ? List.of() : List.of(Entry.builder().kind(Kind.DISK_SHORT).count(disks.size())
                .address(ADDRESS)
                .since(NeedsOperatorSource.oldest(disks.stream().map(Measured::shortSince).toList()).orElse(null))
                .build());
    }
}
