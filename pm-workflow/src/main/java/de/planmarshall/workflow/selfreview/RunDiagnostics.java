/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.build.Diagnostic;
import de.planmarshall.workflow.finalize.LineRange;

/**
 * The diagnostics of the plan's own runs that are about its footprint: by the file they point into, or by a path their
 * message names.
 *
 * @since 0.1
 */
@UtilityClass
class RunDiagnostics {

    /** The name of the candidates. */
    static final String DETECTOR = "run_diagnostic";

    /**
     * @param diagnostics the diagnostics of the plan's runs
     * @param worktree    the absolute path of the worktree
     * @param footprint   the files of the footprint
     * @return one candidate per different diagnostic about a file of the footprint
     */
    static List<SurfaceCandidate> of(List<Diagnostic> diagnostics, String worktree, List<ChangedContent> footprint) {
        var candidates = new LinkedHashSet<SurfaceCandidate>();
        for (var diagnostic : diagnostics) {
            for (var file : footprint) {
                about(diagnostic, worktree, file).ifPresent(lines -> candidates.add(SurfaceCandidate.atHead(DETECTOR,
                        file.path(), lines, diagnostic.message(),
                        "a run of the plan reported %s of the category %s".formatted(
                                diagnostic.severity().name().toLowerCase(Locale.ROOT),
                                diagnostic.category().name().toLowerCase(Locale.ROOT)))));
            }
        }
        return new ArrayList<>(candidates);
    }

    /** The lines the diagnostic is about; the first line where it names the file and no line. */
    private static Optional<LineRange> about(Diagnostic diagnostic, String worktree, ChangedContent file) {
        var path = diagnostic.file();
        if (path != null && relative(path, worktree).equals(file.path())) {
            var line = diagnostic.line();
            var number = line == null || line < 1 ? 1 : line;
            return Optional.of(new LineRange(number, number));
        }
        var named = Pattern.compile("(?<![\\w./-])(?:\\./)?" + Pattern.quote(file.path()) + "(?![\\w/-]|\\.\\w)");
        return named.matcher(diagnostic.message().replace(root(worktree), "")).find()
                ? Optional.of(new LineRange(1, 1)) : Optional.empty();
    }

    private static String root(String worktree) {
        return worktree.endsWith("/") ? worktree : worktree + "/";
    }

    private static String relative(String path, String worktree) {
        var root = root(worktree);
        var inside = path.startsWith(root) ? path.substring(root.length()) : path;
        return inside.startsWith("./") ? inside.substring(2) : inside;
    }
}
