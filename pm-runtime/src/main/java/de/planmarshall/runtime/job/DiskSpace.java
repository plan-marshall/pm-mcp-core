/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.metrics.FreeDiskSpaceSink;

/**
 * The free space of the disks the runtime writes to (PM-EXEC-4): the disk of the machine store and the disk of each
 * project. A disk is short below the smaller of 5 GiB and 5 % of its size, and stays short until the smaller of 8 GiB
 * and 8 % is free, so a disk at the bound does not switch back and forth.
 * <p>
 * The state belongs to the disk, not to who asks: two projects on one disk are short together. A space that cannot be
 * read is not short, because nothing is held on a guess. Each reading is passed to the {@link FreeDiskSpaceSink}.
 *
 * @since 0.1
 */
public final class DiskSpace {

    /** A disk with less than this free, or less than 5 % of its size, is short. */
    static final long SHORT_BELOW_BYTES = 5L << 30;

    /** A short disk with this much free, or 8 % of its size, is no longer short. */
    static final long ENOUGH_FROM_BYTES = 8L << 30;

    private static final int PERCENT = 100;
    private static final int SHORT_BELOW_PERCENT = 5;
    private static final int ENOUGH_FROM_PERCENT = 8;

    /** The key of the machine store among the readings; no project id is empty. */
    private static final String MACHINE_STORE = "";

    private final Path base;
    private final InstantSource clock;
    private final Reader reader;
    private final FreeDiskSpaceSink sink;

    /** Since when each short disk is short, by the identity of the disk. */
    private final Map<String, Instant> shortSince = new HashMap<>();

    /** The last reading per project, the machine store's first. */
    private final Map<String, Measured> last = new TreeMap<>();

    /**
     * Reads the disk a directory lies on.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Reader {

        /** Asks the file system; the space counted as free is what this process may use. */
        Reader SYSTEM = directory -> {
            var store = Files.getFileStore(directory);
            return new Reading(String.valueOf(Files.getAttribute(directory, "unix:dev")), store.getUsableSpace(),
                    store.getTotalSpace());
        };

        /**
         * @param directory a directory on the disk
         * @return the disk with its free space
         * @throws IOException if the space cannot be read
         */
        Reading read(Path directory) throws IOException;
    }

    /**
     * What a file system answers.
     *
     * @param disk       the identity of the disk, the same for every directory on it
     * @param freeBytes  the free space
     * @param totalBytes the size of the disk; a size of zero or less is no reading
     * @since 0.1
     */
    public record Reading(String disk, long freeBytes, long totalBytes) {

        /** @throws NullPointerException if the identity is {@code null} */
        public Reading {
            Objects.requireNonNull(disk, "disk");
        }
    }

    /**
     * The last reading of one disk, as the runtime shows it.
     *
     * @param projectId  the project whose disk it is; {@code null} for the machine store
     * @param disk       the identity of the disk
     * @param freeBytes  the free space
     * @param totalBytes the size of the disk
     * @param readAt     the instant of the reading
     * @param shortSince since when the disk is short; {@code null} for a disk with enough space
     * @since 0.1
     */
    @Builder
    public record Measured(@Nullable String projectId, String disk, long freeBytes, long totalBytes, Instant readAt,
    @Nullable Instant shortSince) {

        /** @throws NullPointerException if a component that is not nullable is {@code null} */
        public Measured {
            Objects.requireNonNull(disk, "disk");
            Objects.requireNonNull(readAt, "readAt");
        }

        private Measured since(@Nullable Instant since) {
            return new Measured(projectId, disk, freeBytes, totalBytes, readAt, since);
        }

        /** @return whether the disk is short of space */
        public boolean isShort() {
            return shortSince != null;
        }
    }

    /**
     * @param base   the base directory of the runtime, on the disk of the machine store
     * @param clock  the clock of the readings
     * @param reader reads a disk, {@link Reader#SYSTEM} in the running product
     * @param sink   where each reading is recorded
     */
    public DiskSpace(Path base, InstantSource clock, Reader reader, FreeDiskSpaceSink sink) {
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.clock = Objects.requireNonNull(clock, "clock");
        this.reader = Objects.requireNonNull(reader, "reader");
        this.sink = Objects.requireNonNull(sink, "sink");
    }

    /**
     * Reads both disks a job of a project writes to. A creation of a working tree that runs in this process, not as a
     * job, asks here before it starts.
     *
     * @param projectId the project
     * @param root      its canonical root
     * @return whether the disk of the project or of the machine store is short
     */
    public boolean isShort(String projectId, Path root) {
        var project = read(Objects.requireNonNull(projectId, "projectId"), Objects.requireNonNull(root, "root"));
        return readMachineStore() || project;
    }

    /**
     * Reads every disk again and forgets the projects that are gone, for the periodic sweep.
     *
     * @param enrolled the ids of the enrolled projects; the last reading of one without a root is kept, and
     *                 with it a short disk, until the root is known
     * @param roots    the canonical root of each project whose root is known, by its id
     */
    public void readAll(Collection<String> enrolled, Map<String, Path> roots) {
        forgetAllBut(enrolled);
        roots.forEach(this::read);
        readMachineStore();
    }

    /** @return the last readings that succeeded, the machine store's first and then by project id */
    public synchronized List<Measured> last() {
        return List.copyOf(last.values());
    }

    /** @return one reading per short disk, the machine store's where a project lies on the same disk */
    public List<Measured> shortDisks() {
        var disks = new ArrayList<String>();
        return last().stream().filter(Measured::isShort).filter(measured -> {
            var first = !disks.contains(measured.disk());
            disks.add(measured.disk());
            return first;
        }).toList();
    }

    private boolean readMachineStore() {
        return read(MACHINE_STORE, base);
    }

    /** Reads outside the monitor: a network file system that does not answer must not stop the reading of another. */
    private boolean read(String key, Path directory) {
        var reading = reading(directory);
        var readAt = clock.instant();
        var projectId = MACHINE_STORE.equals(key) ? null : key;
        sink.read(projectId, reading.map(Reading::freeBytes).orElse(null), readAt);
        return note(key, projectId, reading.orElse(null), readAt);
    }

    private Optional<Reading> reading(Path directory) {
        try {
            return Optional.of(reader.read(directory)).filter(reading -> reading.totalBytes() > 0);
        } catch (IOException _) {
            return Optional.empty();
        }
    }

    private synchronized boolean note(String key, @Nullable String projectId, @Nullable Reading reading, Instant readAt) {
        if (reading == null) {
            last.remove(key);
            return false;
        }
        var disk = reading.disk();
        if (reading.freeBytes() >= bound(reading, ENOUGH_FROM_BYTES, ENOUGH_FROM_PERCENT)) {
            shortSince.remove(disk);
        } else if (reading.freeBytes() < bound(reading, SHORT_BELOW_BYTES, SHORT_BELOW_PERCENT)) {
            shortSince.putIfAbsent(disk, readAt);
        }
        var since = shortSince.get(disk);
        // the state is the disk's: another project's last reading of it does not keep the old one
        last.replaceAll((_, other) -> other.disk().equals(disk) ? other.since(since) : other);
        last.put(key, Measured.builder().projectId(projectId).disk(disk).freeBytes(reading.freeBytes())
                .totalBytes(reading.totalBytes()).readAt(readAt).shortSince(since).build());
        return since != null;
    }

    private static long bound(Reading reading, long bytes, int percent) {
        return Math.min(bytes, reading.totalBytes() / PERCENT * percent);
    }

    private synchronized void forgetAllBut(Collection<String> projectIds) {
        last.keySet().removeIf(key -> !MACHINE_STORE.equals(key) && !projectIds.contains(key));
    }
}
