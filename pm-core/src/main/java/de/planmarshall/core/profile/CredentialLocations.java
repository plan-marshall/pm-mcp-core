/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * The credential locations of the platform, as the Job Runtime Specification names them.
 * <p>
 * The list is the closed one of {@code doc/specification/job-runtime/02-confinement-and-environment.adoc} (Worker Read
 * Set, <em>Credential locations are never granted</em>): the ssh, gpg, cloud and package-manager credential files and
 * directories, and the macOS keychain directory. A readable or a writable entry of a harness profile, and every grant of
 * a worker's read or write set, may be the home directory itself or equal to, contain or lie inside one of them; such an
 * entry is refused rather than reduced.
 * <p>
 * The comparison works on the paths as they are and on the paths their symbolic links resolve to, so a link that names a
 * credential location is caught like the location itself. A path whose links cannot be read is compared by its normalized
 * form.
 *
 * @since 0.1
 */
@UtilityClass
public class CredentialLocations {

    /**
     * The credential locations below the user's home, home-relative and without the {@code ~/} prefix, in the order the
     * specification names them. {@code Library/Keychains} is listed on every platform: it exists only on macOS, and a
     * refusal of a path below it harms no other platform.
     */
    public static final List<String> HOME_RELATIVE = List.of(
            ".ssh", ".gnupg", ".aws", ".azure", ".config/gcloud", ".kube", ".docker", ".netrc",
            ".git-credentials", ".npmrc", ".pypirc", ".config/pip/pip.conf", ".pip/pip.conf", ".m2/settings.xml",
            ".m2/settings-security.xml", ".gradle/gradle.properties", ".config/gh", ".config/glab-cli",
            "Library/Keychains", "Library/Application Support/pip/pip.conf");

    /** The compiled locations that name directories, which a file-only build credential grant refuses. */
    private static final Set<String> DIRECTORY_LOCATIONS = Set.of(
            ".ssh", ".gnupg", ".aws", ".azure", ".config/gcloud", ".kube", ".docker", ".config/gh",
            ".config/glab-cli", "Library/Keychains");

    /** The prefix every home-relative profile entry carries. */
    private static final String HOME_PREFIX = "~/";

    /**
     * @param home the user's home directory
     * @return the absolute credential locations of that home
     * @throws NullPointerException if the home is {@code null}
     */
    public static List<Path> under(Path home) {
        Objects.requireNonNull(home, "home");
        var absoluteHome = home.toAbsolutePath().normalize();
        var locations = new ArrayList<Path>(HOME_RELATIVE.size());
        for (var location : HOME_RELATIVE) {
            locations.add(absoluteHome.resolve(location));
        }
        return List.copyOf(locations);
    }

    /**
     * @param candidate an absolute path
     * @param home      the user's home directory
     * @return whether the path is the home itself or equals, contains or lies inside a credential location
     * @throws NullPointerException if an argument is {@code null}
     */
    public static boolean refuses(Path candidate, Path home) {
        Objects.requireNonNull(candidate, "candidate");
        var absoluteCandidate = candidate.toAbsolutePath().normalize();
        if (absoluteCandidate.equals(home.toAbsolutePath().normalize())) {
            return true;
        }
        for (var location : under(home)) {
            if (overlaps(absoluteCandidate, location)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether an entry names one of the compiled credential locations exactly, as an absolute path or a
     * {@code ~}-relative one. An entry below a compiled location, or any other path, is not a compiled credential file.
     *
     * @param entry the path to check
     * @param home  the user's home directory
     * @return whether the entry is one of the compiled credential locations of that home
     * @throws NullPointerException if an argument is {@code null}
     */
    public static boolean isCompiledFile(String entry, Path home) {
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(home, "home");
        if ("~".equals(entry)) {
            return false;
        }
        Path candidate;
        try {
            if (entry.startsWith(HOME_PREFIX)) {
                candidate = home.resolve(entry.substring(HOME_PREFIX.length()));
            } else {
                var path = Path.of(entry);
                if (!path.isAbsolute()) {
                    return false;
                }
                candidate = path;
            }
        } catch (InvalidPathException _) {
            return false;
        }
        var normalized = candidate.toAbsolutePath().normalize();
        var absoluteHome = home.toAbsolutePath().normalize();
        for (var location : HOME_RELATIVE) {
            if (!DIRECTORY_LOCATIONS.contains(location)
                    && absoluteHome.resolve(location).normalize().equals(normalized)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The profile form of the same rule: a {@code ~}-relative entry, which is the only form a profile declares.
     *
     * @param entry a home-relative profile entry, for example {@code ~/.ssh/id_ed25519}; {@code ~} and {@code ~/} name
     *              the home itself
     * @return whether the entry is the home itself or equals, contains or lies inside a credential location
     * @throws NullPointerException if the entry is {@code null}
     */
    public static boolean refusesHomeRelative(String entry) {
        Objects.requireNonNull(entry, "entry");
        var segments = segments(entry);
        if (segments.isEmpty()) {
            return true;
        }
        for (var location : HOME_RELATIVE) {
            var locationSegments = segments(HOME_PREFIX + location);
            if (startsWithEither(segments, locationSegments)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param entry a home-relative profile entry
     * @return its path segments below the home
     */
    private static List<String> segments(String entry) {
        String withoutHome;
        if ("~".equals(entry)) {
            withoutHome = "";
        } else if (entry.startsWith(HOME_PREFIX)) {
            withoutHome = entry.substring(HOME_PREFIX.length());
        } else {
            withoutHome = entry;
        }
        var segments = new ArrayList<String>();
        for (var segment : withoutHome.split("/", -1)) {
            if (!segment.isEmpty() && !".".equals(segment)) {
                segments.add(segment);
            }
        }
        return segments;
    }

    /** @return whether one segment list equals or contains the other from their first segment */
    private static boolean startsWithEither(List<String> left, List<String> right) {
        return left.size() >= right.size() ? left.subList(0, right.size()).equals(right)
                : right.subList(0, left.size()).equals(left);
    }

    /**
     * Whether one path equals or contains the other, by the normalized paths and by the paths their longest existing
     * ancestors resolve to, so a link is followed to the place it names.
     */
    private static boolean overlaps(Path first, Path second) {
        var normalizedFirst = first.toAbsolutePath().normalize();
        var normalizedSecond = second.toAbsolutePath().normalize();
        return normalizedFirst.startsWith(normalizedSecond) || normalizedSecond.startsWith(normalizedFirst)
                || resolvedThroughExistingAncestor(normalizedFirst)
                .startsWith(resolvedThroughExistingAncestor(normalizedSecond))
                || resolvedThroughExistingAncestor(normalizedSecond)
                .startsWith(resolvedThroughExistingAncestor(normalizedFirst));
    }

    /** @return the path with the link of its longest existing ancestor resolved, or its normalized form */
    private static Path resolvedThroughExistingAncestor(Path path) {
        var missing = new ArrayDeque<Path>();
        for (var candidate = path; candidate != null; candidate = candidate.getParent()) {
            try {
                var resolved = candidate.toRealPath();
                for (var name : missing) {
                    resolved = resolved.resolve(name);
                }
                return resolved;
            } catch (IOException _) {
                var name = candidate.getFileName();
                if (name != null) {
                    missing.addFirst(name);
                }
            }
        }
        return path;
    }
}
