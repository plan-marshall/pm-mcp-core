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
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.metrics.MachineStoreSize;

/**
 * The disk use of the machine store (Runtime Lifecycle § The Runtime's Metrics, Periodic Sweep): the size of
 * {@code <PM_MCP_BASE>/machine/} measured by the periodic pass ({@code PeriodicSweep}) and by the operator's
 * {@code sweep --apply} ({@code SweepRun}), and recorded with the instant it was measured at, for the metric
 * {@code runtime.disk.machine_store} through the port PLAN-CL-26 declares ({@link MachineStoreSize}).
 * <p>
 * A size that cannot be measured is {@code unavailable}, never {@code 0}: {@link #measure()} answers empty and the
 * last measurement, if there is one, stays what it was. The port's {@link #measure()} performs the measurement and
 * records it; {@link #last()} answers the last one that was measured, with its instant.
 *
 * @since 0.1
 */
public final class DiskUse implements MachineStoreSize {

    private final Path machineStore;
    private final Clock clock;
    private final AtomicReference<@Nullable Size> last = new AtomicReference<>();

    /**
     * @param base  the base directory of the runtime; the machine store is {@code machine/} below it
     * @param clock the clock of the measurement instant
     */
    public DiskUse(Path base, Clock clock) {
        this.machineStore = Objects.requireNonNull(base, "base").toAbsolutePath().normalize().resolve("machine");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Measures the size of the machine store and records it.
     *
     * @return the measurement; empty when the store cannot be read, and the last measurement then stays as it was
     */
    @Override
    public Optional<Size> measure() {
        var measuredAt = clock.instant();
        try {
            var bytes = size(machineStore);
            var size = new Size(bytes, measuredAt);
            last.set(size);
            return Optional.of(size);
        } catch (UncheckedIOException _) {
            return Optional.empty();
        }
    }

    /** @return the last measured size with the instant it was measured at; empty when nothing was measured yet */
    @Override
    public Optional<Size> last() {
        return Optional.ofNullable(last.get());
    }

    private static long size(Path root) {
        if (Files.notExists(root, LinkOption.NOFOLLOW_LINKS)) {
            return 0;
        }
        if (Files.isSymbolicLink(root) || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            throw new UncheckedIOException(new IOException("Machine store cannot be read: " + root));
        }
        var total = new long[1];
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    total[0] += attributes.size();
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException failure) {
                    throw new UncheckedIOException("Machine store cannot be read: " + file, failure);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Machine store cannot be read: " + root, e);
        }
        return total[0];
    }

    /**
     * @return the instant the store was last measured at; a value recorded for the runtime status
     */
    public Optional<Instant> measuredAt() {
        return last().map(Size::measuredAt);
    }
}
