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

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The protected paths of a project (PM-WF-11, PM-SEC-1, PM-SEC-5): the tracked paths whose change waits for the
 * operator's decision on its diff, as {@code phase-workflows/03-q-gate-and-execute.adoc} § Protected Paths states them.
 * <p>
 * The families are the hook definitions the specification names and every tracked file below the effective
 * {@code core.hooksPath} the caller hands in, {@code .marshall/**} except the server-written sanity team file the
 * caller admits by its path and content digest, the project configuration of every row of
 * {@link HarnessIntegrationTable} (both their protected paths and their project skill directories), the forge CI
 * files, and the editor and shell auto-run files.
 * <p>
 * A family is matched at the repository root, ignoring case and after Unicode NFC normalization on every platform, so
 * a decomposed name and a differently cased directory are the same protected path. A path is resolved lexically before
 * the match: an empty and a {@code .} segment are dropped and a {@code ..} segment removes the segment before it. A
 * backslash is read both ways, as a separator and as a character of a file name, and the path is protected when
 * either reading is: the matcher does not know which platform wrote the path. So {@code ./.github/workflows/ci.yml}
 * and {@code docs/../.github/workflows/x.yml} are the protected paths they name; a path that climbs above the repository root is reported as protected, because the
 * matcher cannot tell what it names. A protected directory protects its own path as well as every path below it. The
 * result always carries the path as it was given, which is the string an acceptance names. A declaration lifts no
 * protection:
 * the matcher takes no declared files, so a path the plan's {@code declared_files} names is protected all the same.
 * {@code CLAUDE.md} and {@code AGENTS.md} are not protected paths.
 * <p>
 * The class is pure: it decides over the values it is given and reads no file. The effective hooks directory enters as
 * a value and the admitted server-written file as its path and content digest, with the digest of the path's content
 * the caller observed.
 *
 * @since 0.1
 */
@UtilityClass
public final class ProtectedPaths {

    /** The hook directories of the specification; every path below one of them is protected. */
    private static final List<String> HOOK_DIRECTORIES = List.of(".husky", ".githooks");

    /** The hook definition files of the specification, matched at the repository root. */
    private static final List<String> HOOK_FILES = List.of("lefthook.yml", ".lefthook.yml", "lefthook-local.yml",
            ".pre-commit-config.yaml");

    private static final String MARSHALL = ".marshall";

    private static final String MARSHALL_SANITY = ".marshall/sanity/";

    private static final List<String> FORGE_DIRECTORIES = List.of(".github/workflows", ".github/actions",
            ".gitlab/ci");

    private static final List<String> FORGE_FILES = List.of(".gitlab-ci.yml");

    private static final List<String> EDITOR_DIRECTORIES = List.of(".devcontainer");

    private static final List<String> EDITOR_FILES = List.of(".vscode/tasks.json", ".vscode/settings.json", ".envrc");

    private static final String WORKSPACE_FILE_SUFFIX = ".code-workspace";

    private static final String SEPARATOR = "/";

    private static final String DIRECTORY_PATTERN_SUFFIX = "/**";

    private static final String PARAM_PATH = "repositoryRelativePath";

    /** The compiled harness table's protected project-configuration patterns, normalized once. */
    private static final List<String> HARNESS_PATTERNS = HarnessIntegrationTable.protectedProjectConfigurationPaths()
            .stream().map(ProtectedPaths::normalizeLower).toList();

    private static final List<String> HARNESS_DIRECTORIES = HARNESS_PATTERNS.stream()
            .filter(pattern -> pattern.endsWith(DIRECTORY_PATTERN_SUFFIX))
            .map(pattern -> pattern.substring(0, pattern.length() - DIRECTORY_PATTERN_SUFFIX.length())).toList();

    private static final Set<String> HARNESS_FILES = HARNESS_PATTERNS.stream()
            .filter(pattern -> !pattern.endsWith(DIRECTORY_PATTERN_SUFFIX))
            .collect(Collectors.toUnmodifiableSet());

    private static final List<String> PROTECTED_DIRECTORIES = Stream
            .of(HOOK_DIRECTORIES, FORGE_DIRECTORIES, EDITOR_DIRECTORIES, HARNESS_DIRECTORIES).flatMap(List::stream)
            .toList();

    private static final Set<String> PROTECTED_FILES = Stream
            .concat(Stream.of(HOOK_FILES, FORGE_FILES, EDITOR_FILES).flatMap(List::stream), HARNESS_FILES.stream())
            .collect(Collectors.toUnmodifiableSet());

    /**
     * The effective hooks directory and the server-written files admitted under {@code .marshall/**} for one decision.
     *
     * @param hooksDirectory      the effective {@code core.hooksPath} directory, repository-relative, or {@code null}
     *                            when none is set
     * @param admittedServerFiles the server-written files admitted under {@code .marshall/sanity/<check>.json}
     * @param pathContentDigests  the content digest of the changed path, by path; a path absent here has no admitted
     *                            content
     * @since 0.1
     */
    public record MatchInputs(@Nullable String hooksDirectory, List<AdmittedServerFile> admittedServerFiles,
    Map<String, String> pathContentDigests) {

        /**
         * @param hooksDirectory      the effective hooks directory, or {@code null}
         * @param admittedServerFiles the admitted files, copied
         * @param pathContentDigests  the content digests, copied
         * @throws NullPointerException if one of the collections is {@code null}
         */
        public MatchInputs {
            admittedServerFiles = List.copyOf(Objects.requireNonNull(admittedServerFiles, "admittedServerFiles"));
            pathContentDigests = Map.copyOf(Objects.requireNonNull(pathContentDigests, "pathContentDigests"));
        }

        /**
         * @return inputs with no hooks directory, no admitted file and no content digest
         */
        public static MatchInputs none() {
            return new MatchInputs(null, List.of(), Map.of());
        }
    }

    /**
     * One server-written file admitted under {@code .marshall/**}: its repository-relative path and the digest of the
     * content the server wrote.
     *
     * @param path          the repository-relative path
     * @param contentDigest the digest of the server-written content
     * @since 0.1
     */
    public record AdmittedServerFile(String path, String contentDigest) {

        /**
         * @param path          the path
         * @param contentDigest the content digest
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a component is blank
         */
        public AdmittedServerFile {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(contentDigest, "contentDigest");
            if (path.isBlank() || contentDigest.isBlank()) {
                throw new IllegalArgumentException("path and contentDigest must not be blank");
            }
        }
    }

    /**
     * Decides which of the given repository-relative paths are protected, with no effective hooks directory and no
     * admitted server-written file.
     *
     * @param repositoryRelativePaths the paths to decide over, relative to the repository root and separated by
     *                                {@code /}
     * @return the protected paths, in the order they were given
     */
    public static List<String> of(List<String> repositoryRelativePaths) {
        return of(repositoryRelativePaths, MatchInputs.none());
    }

    /**
     * Decides which of the given repository-relative paths are protected.
     *
     * @param repositoryRelativePaths the paths to decide over, relative to the repository root and separated by
     *                                {@code /}
     * @param inputs                  the effective hooks directory and the admitted server-written files
     * @return the protected paths, in the order they were given
     */
    public static List<String> of(List<String> repositoryRelativePaths, MatchInputs inputs) {
        Objects.requireNonNull(repositoryRelativePaths, "repositoryRelativePaths");
        Objects.requireNonNull(inputs, "inputs");
        var protectedPaths = new ArrayList<String>();
        for (var path : repositoryRelativePaths) {
            Objects.requireNonNull(path, "path");
            if (protectedInAReading(path, inputs)) {
                protectedPaths.add(path);
            }
        }
        return List.copyOf(protectedPaths);
    }

    /**
     * @param repositoryRelativePath a repository-relative path
     * @return whether the path is protected, with no effective hooks directory and no admitted server-written file
     */
    public static boolean isProtected(String repositoryRelativePath) {
        return isProtected(repositoryRelativePath, MatchInputs.none());
    }

    /**
     * @param repositoryRelativePath a repository-relative path
     * @param inputs                 the effective hooks directory and the admitted server-written files
     * @return whether the path is protected
     */
    public static boolean isProtected(String repositoryRelativePath, MatchInputs inputs) {
        Objects.requireNonNull(repositoryRelativePath, PARAM_PATH);
        return !of(List.of(repositoryRelativePath), inputs).isEmpty();
    }

    /**
     * Decides for one path whether git runs it as a hook of the project, whatever else protects it.
     *
     * @param repositoryRelativePath a repository-relative path
     * @param hooksDirectory         the effective hooks directory, repository-relative
     * @return whether the path is the hooks directory or lies below it; also {@code true} where the path or the
     *         directory leaves the repository root, because then nothing tells where git looks
     */
    public static boolean inHooksDirectory(String repositoryRelativePath, String hooksDirectory) {
        var lower = normalizeLower(Objects.requireNonNull(repositoryRelativePath, PARAM_PATH));
        Objects.requireNonNull(hooksDirectory, "hooksDirectory");
        if (hooksDirectory.isBlank()) {
            return false;
        }
        if (readings(hooksDirectory).anyMatch(reading -> resolveHooksDirectory(reading).isEmpty())) {
            return true;
        }
        return Stream.of(lower.replace('\\', '/'), lower).map(ProtectedPaths::lexicalPath)
                .anyMatch(path -> path.isEmpty() || underHooksDirectory(path.get(), hooksDirectory));
    }

    /**
     * Decides for one path whether a protected path or the hooks directory lies below it. Such a path is an ordinary
     * directory and no protected path, but a list of changed files names no directory: what a change puts there is a link
     * or a submodule, and the protected path is then read behind it.
     *
     * @param repositoryRelativePath a changed path, repository-relative
     * @param hooksDirectory         the effective hooks directory, repository-relative, or {@code null} when none is set
     * @return whether the path is a directory above a protected path; {@code false} for a protected path that has none
     *         below it
     */
    public static boolean isAboveProtected(String repositoryRelativePath, @Nullable String hooksDirectory) {
        var lower = normalizeLower(Objects.requireNonNull(repositoryRelativePath, PARAM_PATH));
        return Stream.of(lower.replace('\\', '/'), lower).map(ProtectedPaths::lexicalPath).flatMap(Optional::stream)
                .filter(path -> !path.isEmpty()).map(path -> path + SEPARATOR)
                .anyMatch(directory -> protectedPlaces(hooksDirectory).anyMatch(place -> place.startsWith(directory)));
    }

    private static Stream<String> protectedPlaces(@Nullable String hooksDirectory) {
        var hooks = hooksDirectory == null ? Stream.<String>empty()
                : readings(hooksDirectory).map(ProtectedPaths::resolveHooksDirectory).flatMap(Optional::stream);
        return Stream.of(PROTECTED_DIRECTORIES.stream(), PROTECTED_FILES.stream(), hooks).flatMap(places -> places);
    }

    private static boolean matches(String originalPath, String lowerPath, MatchInputs inputs) {
        if (underHooksDirectory(lowerPath, inputs.hooksDirectory())) {
            return true;
        }
        if (!matchesStatic(lowerPath)) {
            return false;
        }
        if (atOrUnder(lowerPath, MARSHALL)) {
            return !admittedSanityTeamFile(originalPath, lowerPath, inputs);
        }
        return true;
    }

    private static boolean matchesStatic(String lowerPath) {
        return atOrUnder(lowerPath, MARSHALL) || PROTECTED_FILES.contains(lowerPath)
                || isRootWorkspaceFile(lowerPath) || underAnyDirectory(lowerPath, PROTECTED_DIRECTORIES);
    }

    private static boolean underAnyDirectory(String lowerPath, List<String> directories) {
        for (var directory : directories) {
            if (atOrUnder(lowerPath, directory)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A protected directory protects its own path as well as every path below it: a file or a symbolic link that
     * takes the directory's name stands where the harness, the forge or git looks for the directory.
     */
    private static boolean atOrUnder(String lowerPath, String directory) {
        return lowerPath.equals(directory) || lowerPath.startsWith(directory + SEPARATOR);
    }

    /**
     * A backslash is a separator on one platform and a character of a file name on another, and the matcher does not
     * know which wrote the path: the path is protected when either reading of it is, and when either leaves the root.
     */
    private static boolean protectedInAReading(String path, MatchInputs inputs) {
        var lower = normalizeLower(path);
        var readings = lower.indexOf('\\') < 0 ? List.of(lower) : List.of(lower.replace('\\', '/'), lower);
        for (var reading : readings) {
            var lexical = lexicalPath(reading);
            if (lexical.isEmpty() || matches(path, lexical.get(), inputs)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves a path lexically: the slash separates, an empty and a {@code .} segment are dropped and
     * a {@code ..} segment removes the segment before it.
     *
     * @return the resolved path, the empty string for the repository root; empty when the path climbs above the root
     */
    private static Optional<String> lexicalPath(String lowerPath) {
        var segments = new ArrayList<String>();
        for (var segment : lowerPath.split(SEPARATOR, -1)) {
            if (!applyDirectorySegment(segments, segment)) {
                return Optional.empty();
            }
        }
        return Optional.of(String.join(SEPARATOR, segments));
    }

    private static boolean isRootWorkspaceFile(String lowerPath) {
        return lowerPath.endsWith(WORKSPACE_FILE_SUFFIX) && lowerPath.indexOf('/') < 0
                && lowerPath.length() > WORKSPACE_FILE_SUFFIX.length();
    }

    /** Whether a path lies in the hooks directory, in either reading of the setting. */
    private static boolean underHooksDirectory(String lowerPath, @Nullable String hooksDirectory) {
        return hooksDirectory != null && readings(hooksDirectory).map(ProtectedPaths::resolveHooksDirectory)
                .flatMap(Optional::stream).anyMatch(
                directory -> ".".equals(directory) || atOrUnder(lowerPath, directory));
    }

    /** The setting with a backslash as the separator it is on Windows, and as the plain character it is elsewhere. */
    private static Stream<String> readings(String hooksDirectory) {
        return Stream.of(hooksDirectory, hooksDirectory.replace('\\', '/')).distinct();
    }

    private static Optional<String> resolveHooksDirectory(@Nullable String hooksDirectory) {
        if (hooksDirectory == null || hooksDirectory.isBlank()) {
            return Optional.empty();
        }
        var normalized = normalizeLower(hooksDirectory);
        if (normalized.startsWith(SEPARATOR)) {
            return Optional.empty();
        }
        var segments = new ArrayList<String>();
        for (var segment : normalized.split(SEPARATOR, -1)) {
            if (!applyDirectorySegment(segments, segment)) {
                return Optional.empty();
            }
        }
        return Optional.of(segments.isEmpty() ? "." : String.join(SEPARATOR, segments));
    }

    private static boolean applyDirectorySegment(List<String> segments, String segment) {
        if (segment.isEmpty() || ".".equals(segment)) {
            return true;
        }
        if ("..".equals(segment)) {
            if (segments.isEmpty()) {
                return false;
            }
            segments.removeLast();
            return true;
        }
        segments.add(segment);
        return true;
    }

    private static boolean admittedSanityTeamFile(String originalPath, String lowerPath, MatchInputs inputs) {
        if (!lowerPath.startsWith(MARSHALL_SANITY) || !lowerPath.endsWith(".json")) {
            return false;
        }
        var checkName = lowerPath.substring(MARSHALL_SANITY.length(), lowerPath.length() - ".json".length());
        if (checkName.isEmpty() || checkName.indexOf('/') >= 0) {
            return false;
        }
        var contentDigest = inputs.pathContentDigests().get(originalPath);
        if (contentDigest == null) {
            return false;
        }
        return inputs.admittedServerFiles().stream()
                .anyMatch(file -> normalizeLower(file.path()).equals(lowerPath)
                        && file.contentDigest().equals(contentDigest));
    }

    /**
     * By way of the upper case, which unifies the letters that only a full case fold does, such as the long s; and lower
     * case before it, because the capital sharp s has no upper case of its own.
     */
    private static String normalizeLower(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC).toLowerCase(Locale.ROOT).toUpperCase(Locale.ROOT)
                .toLowerCase(Locale.ROOT);
    }
}
