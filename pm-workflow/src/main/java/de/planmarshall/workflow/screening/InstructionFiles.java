/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Objects;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.HarnessIntegrationTable;

/**
 * Which paths of a repository a harness loads as the project's own instructions (Model Work § A Pull Request That
 * Changes an Instruction File). The names and patterns are the instruction-file column of
 * {@link HarnessIntegrationTable}, the union over every harness, because a worker may run on any of them; this class
 * holds no list of its own.
 * <p>
 * A path matches at any depth, ignoring case and after NFC normalisation, as a case-insensitive or normalising file
 * system would find the file. A path that is one of the directories a pattern names, such as {@code .claude} or
 * {@code .claude/rules}, matches too: a list of changed files names a file only, so what stands at that path is a link or
 * a submodule, and the harness finds behind it what it looks for. A link or a submodule of any other name does not match,
 * although an instruction file can lie behind it, and the files an instruction file imports are not resolved here.
 *
 * @since 0.1
 */
@UtilityClass
public class InstructionFiles {

    private static final String SEPARATOR = "/";
    private static final String ANY_DEPTH = "/**/*";

    private static final List<Pattern> PATTERNS = HarnessIntegrationTable.instructionFiles().stream()
            .map(InstructionFiles::pattern).toList();

    /**
     * One entry of the column: a file name, or a directory below which every file with the suffix counts.
     *
     * @param directory the directory between separators, or the empty string for a plain file name
     * @param ending    the end of the path, with its leading separator for a plain file name
     */
    private record Pattern(String directory, String ending) {

        boolean matches(String path) {
            return path.contains(directory) && path.endsWith(ending) || isDirectory(path);
        }

        /** Whether the path ends with the directory or with a leading part of it, such as {@code /.claude}. */
        private boolean isDirectory(String path) {
            for (var end = directory.indexOf('/', 1); end > 0; end = directory.indexOf('/', end + 1)) {
                if (path.endsWith(directory.substring(0, end))) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * @param paths repository-relative paths
     * @return the ones that name an instruction file of any harness, in the order given
     */
    public static List<String> among(List<String> paths) {
        return Objects.requireNonNull(paths, "paths").stream().filter(InstructionFiles::isInstructionFile).toList();
    }

    /**
     * @param path a repository-relative path; a backslash is read as a separator too, because the forge may name a
     *             file as another platform would write it
     * @return whether a harness loads the file as an instruction file, or looks for such files below the path
     */
    public static boolean isInstructionFile(String path) {
        var folded = SEPARATOR + fold(Objects.requireNonNull(path, "path")).replace('\\', '/');
        var trimmed = folded.endsWith(SEPARATOR) ? folded.substring(0, folded.length() - 1) : folded;
        return PATTERNS.stream().anyMatch(pattern -> pattern.matches(trimmed));
    }

    private static Pattern pattern(String entry) {
        var folded = SEPARATOR + fold(entry);
        var anyDepth = folded.indexOf(ANY_DEPTH);
        var pattern = anyDepth < 0 ? new Pattern("", folded)
                : new Pattern(folded.substring(0, anyDepth + 1), folded.substring(anyDepth + ANY_DEPTH.length()));
        if (pattern.directory().contains("*") || pattern.ending().contains("*")) {
            throw new IllegalStateException("An instruction-file pattern this rule cannot read: " + entry);
        }
        return pattern;
    }

    /** Upper case first: it unifies the letters that only a full case fold does, such as the long s. */
    private static String fold(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC).toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
    }
}
