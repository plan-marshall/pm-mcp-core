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

import java.nio.CharBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;

/**
 * Whether the command lines npm prints before it runs a script leave room for a command that never ran.
 * <p>
 * A script that chains commands ({@code eslint . && tsc --noEmit}) stops at the first one that fails, so a red of ESLint
 * says nothing about the type check behind it. npm prints the command line of a script below its banner. npm 8, 9, 10
 * and 11 print
 * <pre>
 * &gt; web@1.0.0 lint
 * &gt; eslint . &amp;&amp; tsc --noEmit
 * </pre>
 * and npm 12 prints
 * <pre>
 * npm notice run web@1.0.0 lint
 * npm notice run eslint . &amp;&amp; tsc --noEmit
 * </pre>
 * and a script that holds a line break goes on in a further line with the same start (recorded with npm 8.19.4, 9.9.4,
 * 10.2.0, 10.9.11, 11.21.3 and 12.2.3 on 2026-12-28).
 * <p>
 * Where a command line chains commands, the red of a tool is taken for the whole run only when the tool is the last link
 * of the one chain in the log and no other command names it. The last link has to run the tool, as {@code jest --ci},
 * {@code npx jest} or {@code cross-env CI=1 node node_modules/jest/bin/jest.js}; a link that only mentions it, or that
 * runs it in a form not known here, is no evidence. For every other command a mention is enough, because its red could
 * be the one in the log. The commands of a nested script ({@code npm run build && jest}) are read as well.
 * <p>
 * A chain with a further line beside it is no evidence. npm 12 prints no blank line between the scripts it nests, and
 * for a package without a name or a version the banner of every npm is the name of the script alone, so such a line can
 * be the banner of another script as well as the rest of the command. A chain is none either where any command line of
 * the log joins commands in another way ({@code ;}, {@code |}, {@code ||}, {@code &}): in front of the last {@code &&}
 * the chain can have stopped and the shell went on, and behind it a command nobody read can have failed. Such a word in
 * quotes counts as one of the shell: {@code sh -c "jest && tsc"} chains there, and the shells npm uses do not agree on
 * what a quote is. The same holds where any command but the last link writes into a file or a variable, because
 * the command lines of a script it runs are missing in the log then ({@code npm run unit > unit.log && jest}).
 * <p>
 * A log without a chain is not judged here. What npm does not print is not seen: a run with {@code npm --silent}, or of
 * npm 12 with a log level below {@code notice}, has no command line. Neither is a script that stops in another way
 * ({@code pretest}, {@code run-s}, {@code jest || exit 1; tsc}), nor an earlier link that runs the tool under another
 * name ({@code react-scripts test && jest -c e2e.js}) or through a runner that prints its command lines in another form
 * or not at all ({@code yarn}, {@code concurrently}, {@code node --run}).
 *
 * @since 0.1
 */
@UtilityClass
class NpmCommandChain {

    private static final String CHAIN = "&&";

    /**
     * A word that joins two commands and is no {@code &&}. The {@code &} of {@code 2>&1} joins none, the one of
     * {@code &>} does in a shell that does not know that form ({@code dash}).
     */
    private static final Pattern OTHER_JOIN = Pattern.compile("[;|]|(?<![&>])&(?!&)");

    /** What keeps output out of the log: a redirection, but not to another stream ({@code 2>&1}), or a substitution. */
    private static final Pattern HIDES_OUTPUT = Pattern.compile(">(?!&\\d)|\\$\\(|`");

    /**
     * A character that ends a line for {@link NpmScriptFailure#LINE_END} and none for npm, which prints it as a part of
     * the command. Where a line of npm starts behind it, it does end the line, as in the output of a progress bar.
     */
    private static final Pattern RARE_LINE_END = Pattern.compile("(?:\\r(?!\\n)|[\\u0085\\u2028\\u2029])(?!"
            + NpmScriptFailure.BANNER_STARTS.stream().map(Pattern::quote).collect(Collectors.joining("|")) + ")");

    /** The lines npm prints for a script whose command holds no line break. */
    private static final int BANNER_AND_COMMAND = 2;

    /** What stands for a rare line end within a command; it is no blank, so that no word ends there. */
    private static final String NO_LINE_END = "\uFFFD";

    private static final String CROSS_ENV = "cross-env";

    private static final String NODE = "node";

    /**
     * The commands that run what is named behind them, each with those of its options that do not change this. Another
     * option can keep the tool from running ({@code node --version jest}).
     */
    private static final Map<String, Set<String>> WRAPPERS = Map.of(
            CROSS_ENV, Set.of(),
            "npx", Set.of("--yes", "-y", "--no", "--no-install"),
            NODE, Set.of("--experimental-vm-modules", "--expose-gc", "--max-old-space-size=N",
                    "--max_old_space_size=N", "--no-warnings", "--no-deprecation", "--trace-warnings",
                    "--trace-deprecation"));

    /** The first word of a command with the blanks behind it. */
    private static final Pattern WORD = Pattern.compile("^(\\S++)\\s*+");

    /** A variable that is set in front of a command, {@code CI=1}. */
    private static final Pattern ASSIGNMENT =
            Pattern.compile("^\\w++=(?:\"[^\"]*+\"|'[^']*+'|[^\\s\"']*+)\\s++");

    /** The number an option takes, which the list of the options writes as {@code N}. */
    private static final Pattern NUMBER = Pattern.compile("=\\d++$");

    /**
     * @param log  the log text without ANSI escape sequences
     * @param tool the command by which a script runs the tool whose red the log holds
     * @return whether no command line of the log chains commands, or the tool is the last link of the only chain, no
     *         other command names it, and nothing in or beside the chain leaves open what ran
     */
    static boolean leavesNothingOut(String log, String tool) {
        var blocks = printedBlocks(log);
        var chained = blocks.stream().filter(block -> block.stream().anyMatch(line -> line.contains(CHAIN))).toList();
        if (chained.isEmpty()) {
            return true;
        }
        var chain = chained.getFirst();
        int last = chain.getLast().lastIndexOf(CHAIN);
        if (chained.size() > 1 || chain.size() > BANNER_AND_COMMAND || last < 0) {
            return false;
        }
        var others = new ArrayList<>(chain.subList(0, chain.size() - 1));
        others.add(chain.getLast().substring(0, last));
        blocks.stream().filter(block -> !block.equals(chain)).forEach(others::addAll);
        var mention = Pattern.compile("\\b" + Pattern.quote(tool) + "\\b", Pattern.CASE_INSENSITIVE);
        var link = chain.getLast().substring(last + CHAIN.length());
        return others.stream().noneMatch(line -> OTHER_JOIN.matcher(line).find() || HIDES_OUTPUT.matcher(line).find()
                || mention.matcher(line).find()) && !OTHER_JOIN.matcher(link).find() && runs(link, tool);
    }

    /**
     * The lines npm printed for its scripts without their start, each block with the lines that follow one another. The
     * banner that names a package with its version starts a block and is left empty in it, because it is no command.
     */
    private static List<List<String>> printedBlocks(String log) {
        var blocks = new ArrayList<List<String>>();
        List<String> open = new ArrayList<>();
        for (var line : NpmScriptFailure.LINE_END.split(RARE_LINE_END.matcher(log).replaceAll(NO_LINE_END), -1)) {
            var printed = NpmScriptFailure.BANNER_STARTS.stream().filter(line::startsWith).findFirst()
                    .map(start -> line.substring(start.length()));
            boolean banner = NpmScriptFailure.isScriptBanner(line);
            if (printed.isEmpty() || banner) {
                blocks.add(open);
                open = new ArrayList<>();
            }
            if (printed.isPresent()) {
                open.add(banner ? "" : printed.get());
            }
        }
        blocks.add(open);
        return blocks;
    }

    /** Whether the first command of a link is the tool, behind variables and wrappers with their own options. */
    private static boolean runs(String link, String tool) {
        var executable = Pattern.compile("^(?:.*[/\\\\])?" + Pattern.quote(tool) + "(?:\\.(?:js|cmd))?(?:@.+)?$");
        // A view, so that a long line of wrappers is not copied for each of them.
        CharSequence rest = CharBuffer.wrap(link.strip());
        // The start of a command takes what cross-env takes: variables and another wrapper.
        var wrapper = CROSS_ENV;
        for (var word = WORD.matcher(rest); word.find(); word = WORD.matcher(rest)) {
            var name = word.group(1);
            int end = word.end();
            var assignment = ASSIGNMENT.matcher(rest);
            if (WRAPPERS.containsKey(name) && !NODE.equals(wrapper)) {
                wrapper = name;
            } else if (CROSS_ENV.equals(wrapper) && assignment.find()) {
                end = assignment.end();
            } else if (!WRAPPERS.get(wrapper).contains(NUMBER.matcher(name).replaceFirst("=N"))) {
                return executable.matcher(name).matches();
            }
            rest = rest.subSequence(end, rest.length());
        }
        return false;
    }
}
