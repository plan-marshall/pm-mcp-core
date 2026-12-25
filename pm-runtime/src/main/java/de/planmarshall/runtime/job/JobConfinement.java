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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import lombok.Builder;

/**
 * The filesystem confinement a job is launched with (PM-SEC-5): the write set, the extra read paths, the read-only
 * paths and the paths excluded from the read set, as the {@code pm-exec} launcher takes them.
 * <p>
 * The launcher builds the read set as an enumeration of the filesystem at job start, less every {@code --deny-read}
 * path, and grants write access only to the {@code --write} paths. A worker's read set is not that enumeration but the
 * list this value names ({@link #LISTED_READ}): the launcher then builds no read rule on {@code /}, enumerates nothing
 * and grants exactly the {@code --read} paths, so a denied path is never part of it. Every {@code --read} path is
 * granted in addition to the enumerated read set; it is how the runtime names the job-private directory of a worker or a
 * probe and, in the listed mode, the whole read set of a worker, which lies outside the denied base directory. Every
 * {@code --read-only} path is made unwritable for
 * the job: on Linux a read-only mount in the job's own mount namespace, on macOS a sandbox deny of writes; it is how the
 * runtime hides the git metadata of a project from a worker. The composer names the git metadata under the project
 * root, so for a worker whose write set no longer holds the project root some of these paths lie outside the write set.
 * <p>
 * A pathname socket is reachable through {@link #SOCKET} alone, never because the read or the write set contains its
 * path: {@code pm-exec} grants a {@code connect(2)} to a listed socket only, and a directory entry grants the sockets
 * below it, which is how a job reaches the daemons of its project's store. The user's session bus socket is on no job's
 * list.
 * <p>
 * The launcher applies the sets on Linux with Landlock and, where the platform provides it, with its own sandbox
 * profile; on a platform without a ruleset it records {@code confinement: unavailable}. This type only composes the
 * argument vector and never claims the ruleset was applied.
 * <p>
 * Specification: {@code doc/specification/job-runtime/02-confinement-and-environment.adoc} (Linux Filesystem
 * Confinement, Read set, Git Metadata, Build Daemons, Container Engine, Session Bus, Probe Jobs).
 *
 * @param writePaths    the write set; absolute, normalized, sorted, without duplicates
 * @param readPaths     the paths granted read access; in the listed mode of a worker they are its whole read set, in
 *                      every other kind they are granted in addition to the enumerated read set
 * @param readOnlyPaths the paths the launcher makes unwritable for the job
 * @param deniedPaths   the paths excluded from the read set
 * @param listedReadSet whether the read set is the listed one of a worker rather than the enumeration of the filesystem;
 *                      the launcher then builds no rule on {@code /} and enumerates nothing
 * @param socketPaths   the pathname sockets the job may connect to; a pathname socket is reachable through this list
 *                      alone, never because the read or the write set contains its path
 * @param withheldPaths the ignored secret files of the project a worker may not open although its read set holds their
 *                      directories (Job Runtime Specification § Worker Read Set). Composed and logged, and not part of
 *                      {@link #launcherArguments()} until {@code pm-exec} parses {@link #WITHHOLD}: the launcher
 *                      refuses an option it does not know, so passing it earlier would fail every worker's start
 * @since 0.1
 */
@Builder
public record JobConfinement(List<Path> writePaths, List<Path> readPaths, List<Path> readOnlyPaths,
List<Path> deniedPaths, boolean listedReadSet, List<Path> socketPaths, List<Path> withheldPaths) {

    /** The option adding a path to the write set, as {@code pm-exec} parses it. */
    public static final String WRITE = "--write";

    /** The option adding a path to the read set, as {@code pm-exec} parses it. */
    public static final String READ = "--read";

    /** The option making a path unwritable for the job, as {@code pm-exec} parses it. */
    public static final String READ_ONLY = "--read-only";

    /** The option excluding a path from the read set, as {@code pm-exec} parses it. */
    public static final String DENY_READ = "--deny-read";

    /** The option that makes the read set the listed one of a worker, as {@code pm-exec} parses it. */
    public static final String LISTED_READ = "--listed-read";

    /** The option adding a pathname socket, or a directory of sockets, to the job's socket list. */
    public static final String SOCKET = "--socket";

    /** The option withholding a file from the read set; proposed to {@code pm-exec}, which does not parse it yet. */
    public static final String WITHHOLD = "--withhold";

    /** The end of the options of {@code pm-exec}. */
    public static final String END_OF_OPTIONS = "--";

    /**
     * @throws NullPointerException if a list or an element is {@code null}
     */
    public JobConfinement {
        writePaths = sorted(writePaths, "writePaths");
        readPaths = sorted(readPaths, "readPaths");
        readOnlyPaths = sorted(readOnlyPaths, "readOnlyPaths");
        deniedPaths = sorted(deniedPaths, "deniedPaths");
        socketPaths = sorted(socketPaths, "socketPaths");
        withheldPaths = sorted(withheldPaths, "withheldPaths");
        if (listedReadSet && !deniedPaths.isEmpty()) {
            throw new IllegalArgumentException(
                    "A listed read set is never combined with " + DENY_READ + ": " + deniedPaths);
        }
    }

    /**
     * A confinement with the enumerated read set of the other job kinds and no socket.
     *
     * @param writePaths    the write set
     * @param readPaths     the extra read paths
     * @param readOnlyPaths the paths made unwritable for the job
     * @param deniedPaths   the paths excluded from the enumerated read set
     */
    public JobConfinement(List<Path> writePaths, List<Path> readPaths, List<Path> readOnlyPaths,
            List<Path> deniedPaths) {
        this(writePaths, readPaths, readOnlyPaths, deniedPaths, false, List.of(), List.of());
    }

    /**
     * A confinement with the enumerated read set of the other job kinds and no socket.
     *
     * @param writePaths    the write set
     * @param readPaths     the extra read paths
     * @param readOnlyPaths the paths made unwritable for the job
     * @param deniedPaths   the paths excluded from the enumerated read set
     * @param listedReadSet whether the read set is the listed one of a worker
     */
    public JobConfinement(List<Path> writePaths, List<Path> readPaths, List<Path> readOnlyPaths,
            List<Path> deniedPaths, boolean listedReadSet) {
        this(writePaths, readPaths, readOnlyPaths, deniedPaths, listedReadSet, List.of(), List.of());
    }

    /** @return a confinement that grants nothing, makes nothing read-only and denies nothing */
    public static JobConfinement none() {
        return new JobConfinement(List.of(), List.of(), List.of(), List.of());
    }

    /**
     * The argument vector the launcher takes before its {@code --} separator: every option followed by its path. The
     * order is stable so a launch is reproducible. {@link #withheldPaths()} is left out until the launcher parses it.
     *
     * @return the options and their paths
     */
    public List<String> launcherArguments() {
        var arguments = new ArrayList<String>(
                (writePaths.size() + readPaths.size() + readOnlyPaths.size() + deniedPaths.size()
                        + socketPaths.size()) * 2 + 1);
        if (listedReadSet) {
            arguments.add(LISTED_READ);
        }
        append(arguments, WRITE, writePaths);
        append(arguments, READ, readPaths);
        append(arguments, READ_ONLY, readOnlyPaths);
        append(arguments, DENY_READ, deniedPaths);
        append(arguments, SOCKET, socketPaths);
        return List.copyOf(arguments);
    }

    private static void append(List<String> arguments, String option, List<Path> paths) {
        for (var path : paths) {
            arguments.add(option);
            arguments.add(path.toString());
        }
    }

    private static List<Path> sorted(List<Path> paths, String name) {
        Objects.requireNonNull(paths, name);
        var unique = new LinkedHashSet<Path>();
        for (var path : paths) {
            unique.add(Objects.requireNonNull(path, name).toAbsolutePath().normalize());
        }
        var sorted = new ArrayList<>(unique);
        sorted.sort(Comparator.comparing(Path::toString));
        return List.copyOf(sorted);
    }
}
