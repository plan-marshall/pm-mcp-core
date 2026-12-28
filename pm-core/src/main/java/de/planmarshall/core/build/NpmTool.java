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

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The tools of the npm family and the marker each of them leaves in a log, in the order a log is dispatched by.
 * <p>
 * A log is handed to one parser, the one of the first tool whose marker it carries ({@link #of(String)}). The findings of
 * a second tool are then not read, so a parser says that it filed every failure
 * ({@link ParsedBuild#everyFailureFiled()}) only of a log that carries no marker of another tool
 * and whose command lines leave no command out ({@link #readsTheWholeRun(String)}). The dispatch and that question read
 * the same patterns, so they cannot disagree. That question also knows Prettier, which has no parser here; any other tool
 * without a parser is seen only where a chain of commands names it ({@link NpmCommandChain}).
 * <p>
 * One marker is no finding of a second tool: the lines npm prints after the failed script of a workspace, in a log of
 * Jest. They say only that the script failed, which the failing run above them already states, so they do not mark the
 * log for Jest where {@link NpmScriptFailure} finds a failing run for each such block and no other error line of npm.
 * The dispatch does not change by that, and the parsers of TypeScript and ESLint keep the strict rule.
 *
 * @since 0.1
 */
public enum NpmTool {

    /** The TypeScript compiler, by an {@code error TSnnnn}. */
    TYPESCRIPT("tsc", Pattern.compile("\\berror TS\\d+\\b")),

    /** ESLint, by a row of its stylish formatter or by its problem summary. */
    ESLINT("eslint", Pattern.compile("(?m)^[ \\t]*\\d+:\\d+[ \\t]+(?:error|warning)\\b"),
            Pattern.compile("[✖✗][ \\t]*\\d+[ \\t]+problems?")),

    /** Jest, by a suite header or its test summary. */
    JEST("jest", Pattern.compile("(?m)^[ \\t]*(?:PASS|FAIL)[ \\t]+\\S+|^[ \\t]*Tests:[ \\t]+")),

    /** A TAP producer, by the version line, a plan or a test line. */
    TAP("tap", Pattern.compile("(?m)^(?:TAP version \\d+|1\\.\\.\\d+|(?:not )?ok \\d+)")),

    /** npm itself, by an error line or the summary of an install. */
    NPM("npm", Pattern.compile("(?m)^(?:npm ERR!|npm error) "), NpmErrorParser.INSTALL_SUMMARY);

    /** The lines of a Prettier check that found a file to change or could not read one. */
    private static final Pattern PRETTIER = Pattern.compile("(?m)^\\[(?:warn|error)\\] ");

    /** The command by which a script runs the tool. */
    private final String command;

    private final List<Pattern> markers;

    NpmTool(String command, Pattern... markers) {
        this.command = command;
        this.markers = List.of(markers);
    }

    /**
     * @param log the log text
     * @return the tool whose parser reads the log, the first one whose marker it carries; empty when it carries none
     */
    public static Optional<NpmTool> of(String log) {
        Objects.requireNonNull(log, "log");
        return Arrays.stream(values()).filter(tool -> tool.marks(log)).findFirst();
    }

    /**
     * Whether a red of this tool is all the run has to say: no other tool left a marker, and no command the script
     * chained behind this one was left out.
     *
     * @param log the log text without ANSI escape sequences
     * @return {@code false} where the log carries the marker of another tool of the family or of Prettier, or a chain of
     *         commands this tool is not the last link of
     */
    boolean readsTheWholeRun(String log) {
        return !isMarkedByAnother(log) && NpmCommandChain.leavesNothingOut(log, command);
    }

    private boolean isMarkedByAnother(String log) {
        return Arrays.stream(values()).anyMatch(tool -> tool != this && tool.marks(log) && !isExplainedFor(tool, log))
                || PRETTIER.matcher(log).find();
    }

    /** Whether the marker of {@code other} in the log is no finding this tool's parser leaves unread. */
    private boolean isExplainedFor(NpmTool other, String log) {
        return this == JEST && other == NPM && NpmScriptFailure.explainsEveryNpmLine(log);
    }

    private boolean marks(String log) {
        return markers.stream().anyMatch(marker -> marker.matcher(log).find());
    }
}
