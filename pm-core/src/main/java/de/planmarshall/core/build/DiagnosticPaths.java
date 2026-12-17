/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.nio.file.Path;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The pure helper that relativises a diagnostic's path and message to the worktree root before it is fingerprinted (Job
 * Runtime § Gate Honesty Verification, item 4, Baseline Verdict).
 * <p>
 * A failure on the base is fingerprinted in the baseline worktree, whose absolute root differs from the plan worktree's;
 * the Maven and Gradle parsers print a diagnostic's absolute file path in both {@code file} and its message. This
 * helper rewrites an absolute file path that lies under the worktree root to its root-relative form in both places, so
 * one failure read in two worktrees gives one {@link FailureFingerprint}. A path outside the root (including one that
 * merely contains the root as a substring) is kept absolute and the result's {@code pathOutsideRoot} says so; a
 * diagnostic without a file is returned unchanged. The helper takes values alone and touches no file system.
 *
 * @since 0.1
 */
@UtilityClass
public class DiagnosticPaths {

    /**
     * The result of relativising one diagnostic.
     *
     * @param diagnostic     the diagnostic with its path and message relative to the root when the path lay under it,
     *                       otherwise the input unchanged
     * @param pathOutsideRoot whether the diagnostic named a file outside the worktree root (kept absolute)
     * @since 0.1
     */
    public record Relativized(Diagnostic diagnostic, boolean pathOutsideRoot) {

        /** @throws NullPointerException if the diagnostic is {@code null} */
        public Relativized {
            Objects.requireNonNull(diagnostic, "diagnostic");
        }
    }

    /**
     * Relativises a diagnostic against the worktree root.
     *
     * @param diagnostic   the diagnostic to relativise
     * @param worktreeRoot the root of the worktree the diagnostic was read in
     * @return the relativised diagnostic and whether a named path lay outside the root
     */
    public static Relativized relativize(Diagnostic diagnostic, Path worktreeRoot) {
        Objects.requireNonNull(diagnostic, "diagnostic");
        Objects.requireNonNull(worktreeRoot, "worktreeRoot");
        @Nullable String file = diagnostic.file();
        if (file == null) {
            return new Relativized(diagnostic, false);
        }
        String root = slashes(worktreeRoot.toAbsolutePath().normalize().toString());
        while (root.length() > 1 && root.endsWith("/")) {
            root = root.substring(0, root.length() - 1);
        }
        String rawFile = slashes(file);
        boolean absolute = rawFile.startsWith("/") || rawFile.matches("^[A-Za-z]:/.*");
        if (!absolute) {
            return new Relativized(diagnostic, false);
        }
        String normalizedFile = Path.of(rawFile).normalize().toString().replace('\\', '/');
        String prefix = "/".equals(root) ? "/" : root + "/";
        if (!normalizedFile.startsWith(prefix) || normalizedFile.length() == prefix.length()) {
            return new Relativized(diagnostic, true);
        }
        String relative = normalizedFile.substring(prefix.length());
        if (relative.isEmpty()) {
            return new Relativized(diagnostic, true);
        }
        var rewritten = new Diagnostic(relative, diagnostic.line(), diagnostic.column(),
                replacePath(diagnostic.message(), file, normalizedFile, relative), diagnostic.category(),
                diagnostic.severity(), diagnostic.stackTrace());
        return new Relativized(rewritten, false);
    }

    private static String replacePath(String message, String originalFile, String normalizedFile, String relative) {
        if (message.contains(originalFile)) {
            return message.replace(originalFile, relative);
        }
        if (message.contains(normalizedFile)) {
            return message.replace(normalizedFile, relative);
        }
        return message;
    }

    private static String slashes(String path) {
        return path.replace('\\', '/');
    }
}
