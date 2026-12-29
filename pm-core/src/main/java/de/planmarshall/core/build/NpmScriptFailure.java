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

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * Whether the error lines npm prints in a Jest log say only that the test script failed.
 * <p>
 * npm ends the failed script of a workspace ({@code npm test --workspace <name>}) with a block of its own lines, which
 * holds no finding: the failure is the one Jest printed above it. npm 10.9, 11 and 12 print
 * <pre>
 * npm error Lifecycle script `test` failed with error:
 * npm error code 1
 * npm error path /work/packages/web
 * npm error workspace web@1.0.0
 * npm error location /work/packages/web
 * npm error command failed
 * npm error command sh -c jest
 * </pre>
 * and npm 8, 9 and 10.2 print, each line with a blank at its end,
 * <pre>
 * npm ERR! Lifecycle script `test` failed with error:
 * npm ERR! Error: command failed
 * npm ERR!   in workspace: web@1.0.0
 * npm ERR!   at location: /work/packages/web
 * </pre>
 * Such lines are no finding of a second tool where each error line of npm belongs to such a block and a failing Jest run
 * stands before each block, after the block before it. A block starts with its first line and holds each further line at
 * most once, with no other line between them. Any other error line of npm ({@code npm error code ERESOLVE}), a block no
 * failing run stands for (a script that failed before Jest started, or a second script of another tool) and the summary
 * of an install are findings Jest's parser does not read.
 * <p>
 * A failing run stands for the block that follows it, not for a later one: the suites line of a run without a failed
 * suite ends what an earlier run stated, and so does the banner with which npm starts the next script, so a block
 * behind a passing run, or behind another script that printed no summary of Jest, has no failing run of its own.
 * <p>
 * One limit is accepted: the block names the script and not the tool. A second tool chained behind Jest with
 * {@code &&} takes the evidence away ({@link NpmCommandChain}). Where one script of a workspace runs Jest and then,
 * whatever Jest answered ({@code jest ; <tool>}), a second tool whose failure has no form the parsers know,
 * one block follows one failing Jest run and the log keeps its evidence, as it would if npm printed nothing.
 *
 * @since 0.1
 */
@UtilityClass
class NpmScriptFailure {

    private static final Pattern NPM_LINE = Pattern.compile("^(?:npm ERR!|npm error) (.*)$");

    /**
     * Every line end the marker of npm knows ({@link NpmTool#NPM} reads the log in multi-line mode), so no error line
     * of npm stands behind a carriage return or a Unicode line end where this class does not see it.
     */
    private static final Pattern LINE_END = Pattern.compile("\\r\\n|[\\n\\r\\u0085\\u2028\\u2029]");

    private static final Pattern FIRST_LINE = Pattern.compile("^Lifecycle script `[^`]++` failed with error:$");

    /** The further lines of a block, in the forms of both generations of npm; a block holds each at most once. */
    private static final List<Pattern> FURTHER_LINES = List.of(
            Pattern.compile("^code \\d++$"),
            Pattern.compile("^path \\S.*$"),
            Pattern.compile("^workspace \\S.*$"),
            Pattern.compile("^location \\S.*$"),
            Pattern.compile("^command failed$"),
            Pattern.compile("^command (?!failed$)\\S.*$"),
            Pattern.compile("^Error: command failed$"),
            Pattern.compile("^ {2}in workspace: \\S.*$"),
            Pattern.compile("^ {2}at location: \\S.*$"));

    /** The start of the line with which Jest sums up the suites of one run. */
    private static final String SUITES_LINE = "Test Suites:";

    /**
     * How each line of the banner starts that npm prints before it runs a script, the line that names the script and
     * the one with its command: {@code > <package>@<version> <script>}, and
     * {@code npm notice run <package>@<version> <script>}, as a run of npm 12.2.3 printed it (recorded 2026-12-27).
     */
    static final List<String> BANNER_STARTS = List.of("> ", "npm notice run ");

    /**
     * A package with its version in front of a script. A name holds no {@code =} and, but for its scope, no slash, so
     * neither an address nor a path in the first word of a command is a package. The version is taken as it stands,
     * because npm prints what the package states ({@code v1.0.0}, {@code next}; recorded 2026-12-29).
     */
    private static final Pattern PACKAGE_AND_SCRIPT = Pattern.compile(
            "^(?:@[^\\s/\\\\@=]++/)?[^\\s/\\\\@=]++@\\S*+ .*$");

    /** A summary line of Jest that states at least one failed test or suite. */
    private static final Pattern FAILING_RUN =
            Pattern.compile("^\\s*+(?:Tests|Test Suites):.*\\b0*+[1-9]\\d*+ failed\\b");

    /**
     * @param log the log text without ANSI escape sequences
     * @return whether the log holds no summary of an install and every error line of npm belongs to the block of a
     *         failed script that a failing Jest run stands for; also {@code true} for a log without such a line
     */
    static boolean explainsEveryNpmLine(String log) {
        if (NpmErrorParser.INSTALL_SUMMARY.matcher(log).find()) {
            return false;
        }
        boolean failingRun = false;
        Set<Pattern> seen = null;
        for (var raw : LINE_END.split(log, -1)) {
            var line = raw.stripTrailing();
            var npm = NPM_LINE.matcher(line);
            if (!npm.matches()) {
                seen = null;
                failingRun = FAILING_RUN.matcher(line).find() || failingRun && !endsARun(line);
            } else if (FIRST_LINE.matcher(npm.group(1)).matches()) {
                if (!failingRun) {
                    return false;
                }
                failingRun = false;
                seen = new HashSet<>();
            } else if (seen == null || !isNewLineOfTheBlock(npm.group(1), seen)) {
                return false;
            }
        }
        return true;
    }

    /** Whether a line ends what an earlier run stated: the suites line of the next run, or the banner of a script. */
    private static boolean endsARun(String line) {
        return line.stripLeading().startsWith(SUITES_LINE) || isScriptBanner(line);
    }

    /**
     * Whether a line is the banner of a script: it starts as a banner does and names a package with its version,
     * {@code web@1.0.0} or {@code @scope/web@1.0.0}, before the script. The line with the command of the script,
     * {@code > jest --coverage}, starts the same way and is none, also where its first word holds an {@code @}
     * ({@code > MAIL=dev@example.org jest}).
     */
    static boolean isScriptBanner(String line) {
        return BANNER_STARTS.stream().anyMatch(start -> namesAPackageBehind(start, line));
    }

    private static boolean namesAPackageBehind(String start, String line) {
        return line.startsWith(start) && PACKAGE_AND_SCRIPT.matcher(line.substring(start.length())).matches();
    }

    private static boolean isNewLineOfTheBlock(String content, Set<Pattern> seen) {
        return FURTHER_LINES.stream().filter(form -> form.matcher(content).matches()).findFirst()
                .filter(seen::add).isPresent();
    }
}
