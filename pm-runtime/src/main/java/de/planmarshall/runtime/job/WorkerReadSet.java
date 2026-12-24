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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.CredentialLocations;

/**
 * The listed read set of a worker (PM-SEC-5): the grants the runtime composes at every worker start instead of the
 * enumerated read set of the other job kinds.
 * <p>
 * A worker (kind {@code llm}) reads only what it works on and what its harness needs to run. The list is composed from
 * the compiled system locations of the platform, the installation of the harness executable, the files the client's
 * bundle manifest manages for the harness, the profile's {@code headless.readable_paths} and a read-only cross-project
 * grant. A system location that does not exist is left out; an enrolled executable is granted with the installation
 * prefix above its directory, unless that prefix is the home, contains the home or contains a credential location, in
 * which case only the executable's directory is granted. Symbolic links are resolved before that reduction and before
 * the credential comparison, so a prefix that is a link into a credential location cannot escape the rule.
 * <p>
 * No grant may be the home itself or equal, contain or lie inside a credential location ({@link CredentialLocations}).
 * Such an entry is left out and returned as a refused path, and the composer logs every refused path by name with the
 * job ({@code PM_RUNTIME-158}); the worker's activity entry for it is owed with the activity journal's producer, which
 * this package does not hold.
 * <p>
 * Specification: {@code doc/specification/job-runtime/02-confinement-and-environment.adoc} (Worker Read Set).
 *
 * @param home               the user home the {@code ~}-relative profile paths and the credential locations stand for
 * @param executables        the enrolled absolute paths of the harness executable and of the host tools and interpreters
 * @param bundleManagedFiles the files and directories the client's bundle manifest manages for the harness
 * @param profileReadablePaths the absolute paths of the profile's {@code headless.readable_paths}
 * @param crossProjectGrants the roots of other enrolled projects the worker's plan holds a grant for, read only
 * @param withheldFiles      the ignored secret files of the project and of the granted projects, which the worker may
 *                           not open although a grant holds their directories; no part of {@link #compose()}
 * @param operatingSystem    the operating system whose compiled locations are used; {@code null} for the running one
 * @since 0.1
 */
@Builder
public record WorkerReadSet(Path home, List<Path> executables, List<Path> bundleManagedFiles,
List<Path> profileReadablePaths, List<Path> crossProjectGrants, List<Path> withheldFiles,
@Nullable String operatingSystem) {

    /** The compiled read locations of Linux, in the order the specification names them. */
    public static final List<String> LINUX_SYSTEM_LOCATIONS = List.of(
            "/usr", "/bin", "/sbin", "/lib", "/lib32", "/lib64", "/etc", "/opt", "/proc", "/sys");

    /** The compiled read locations of macOS, in the order the specification names them. */
    public static final List<String> MACOS_SYSTEM_LOCATIONS = List.of(
            "/System", "/usr", "/bin", "/sbin", "/Library", "/private/etc", "/opt");

    /**
     * Copies the lists; a builder that sets none of them composes from the home and the platform alone.
     *
     * @throws NullPointerException if the home is {@code null}
     */
    public WorkerReadSet {
        Objects.requireNonNull(home, "home");
        executables = copy(executables);
        bundleManagedFiles = copy(bundleManagedFiles);
        profileReadablePaths = copy(profileReadablePaths);
        crossProjectGrants = copy(crossProjectGrants);
        withheldFiles = copy(withheldFiles);
    }

    /** @return the immutable copy of a list; the empty list for a builder that set none */
    private static List<Path> copy(@Nullable List<Path> paths) {
        return paths == null ? List.of() : List.copyOf(paths);
    }

    /**
     * @param home the user home
     * @return a read set of the system locations of the running platform alone
     */
    public static WorkerReadSet of(Path home) {
        return builder().home(home).build();
    }

    /**
     * The composition of the listed read set.
     *
     * @param readPaths the paths the worker may read, absolute, normalized, sorted and without duplicates
     * @param refused   the paths the credential-location rule left out, logged by the composer for the job
     * @since 0.1
     */
    public record Composition(List<Path> readPaths, List<Path> refused) {
    }

    /**
     * @return the read set and the paths its credential rule refused
     */
    public Composition compose() {
        var homePath = home.toAbsolutePath().normalize();
        var realHome = realOrSelf(homePath);
        var granted = new LinkedHashSet<Path>();
        for (var location : systemLocations()) {
            var path = Path.of(location).toAbsolutePath().normalize();
            if (Files.exists(path)) {
                granted.add(path);
            }
        }
        for (var executable : executables) {
            installGrants(executable, realHome, granted);
        }
        addAll(granted, bundleManagedFiles);
        addAll(granted, profileReadablePaths);
        addAll(granted, crossProjectGrants);
        var read = new ArrayList<Path>();
        var refused = new ArrayList<Path>();
        for (var path : granted) {
            if (CredentialLocations.refuses(path, realHome)) {
                refused.add(path);
            } else {
                read.add(path);
            }
        }
        read.sort(WorkerReadSet::compare);
        refused.sort(WorkerReadSet::compare);
        return new Composition(List.copyOf(read), List.copyOf(refused));
    }

    /** @return the compiled system locations of the platform the read set runs on */
    public List<String> systemLocations() {
        var name = operatingSystem != null ? operatingSystem : System.getProperty("os.name", "");
        return name.toLowerCase(Locale.ROOT).startsWith("mac") ? MACOS_SYSTEM_LOCATIONS : LINUX_SYSTEM_LOCATIONS;
    }

    /**
     * Grants an enrolled executable: the executable itself and the installation prefix above its directory, which is
     * reduced to the executable's directory when the prefix is the home, contains the home or contains a credential
     * location.
     */
    private static void installGrants(Path executable, Path realHome, LinkedHashSet<Path> granted) {
        var resolved = realOrSelf(executable.toAbsolutePath().normalize());
        granted.add(resolved);
        var directory = resolved.getParent();
        if (directory == null) {
            return;
        }
        var prefix = directory.getParent();
        if (prefix == null) {
            return;
        }
        granted.add(reducesToDirectory(prefix, realHome) ? directory : prefix);
    }

    /**
     * @param prefix the installation prefix of an executable
     * @param realHome the home the profile's {@code ~} stands for, with its links resolved
     * @return whether only the executable's directory may be granted, not the prefix
     */
    private static boolean reducesToDirectory(Path prefix, Path realHome) {
        return prefix.equals(realHome) || realHome.startsWith(prefix) || CredentialLocations.refuses(prefix, realHome);
    }

    private static void addAll(LinkedHashSet<Path> granted, List<Path> paths) {
        for (var path : paths) {
            granted.add(path.toAbsolutePath().normalize());
        }
    }

    private static int compare(Path left, Path right) {
        return left.toString().compareTo(right.toString());
    }

    /** @return the path with its links resolved, or its normalized form when it does not exist */
    private static Path realOrSelf(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException _) {
            return path.toAbsolutePath().normalize();
        }
    }
}
