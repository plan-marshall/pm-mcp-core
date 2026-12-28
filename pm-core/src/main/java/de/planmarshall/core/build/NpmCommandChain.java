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

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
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
 * Where a command line chains commands, the red of a tool is the whole run only when the tool is the last link of the
 * one chain in the log and no other command names it: then every link before it ended well and none was left out. The
 * last link has to run the tool, as {@code jest --ci}, {@code npx jest} or
 * {@code cross-env CI=1 node node_modules/jest/bin/jest.js}; a link that only mentions it, or that runs it in a form not
 * known here, is no evidence. For every other command a mention is enough, because its red could be the one in the log.
 * The commands of a nested script ({@code npm run build && jest}) are read as well.
 * <p>
 * A log without a chain is not judged here. Neither is what npm does not print: a run with {@code npm --silent} has no
 * command line, and a script that stops without a chain ({@code pretest}, {@code run-s}) shows none.
 *
 * @since 0.1
 */
@UtilityClass
class NpmCommandChain {

    private static final String CHAIN = "&&";

    private static final Pattern BLANKS = Pattern.compile("\\s++");

    /** The commands that run the tool named behind them and nothing else. */
    private static final Set<String> WRAPPERS = Set.of("npx", "node", "cross-env");

    /** An assignment of a variable in front of a command, {@code CI=1}. */
    private static final Pattern ASSIGNMENT = Pattern.compile("^\\w++=.*$");

    /**
     * @param log  the log text without ANSI escape sequences
     * @param tool the command by which a script runs the tool whose red the log holds
     * @return whether no command line of the log chains commands, or the tool is the last link of the only chain and no
     *         other command names it
     */
    static boolean leavesNothingOut(String log, String tool) {
        var commands = commandLines(log);
        var chains = commands.stream().filter(command -> command.contains(CHAIN)).toList();
        if (chains.isEmpty()) {
            return true;
        }
        var chain = chains.getFirst();
        var lastLink = chain.substring(chain.lastIndexOf(CHAIN) + CHAIN.length());
        var mention = Pattern.compile("\\b" + Pattern.quote(tool) + "\\b", Pattern.CASE_INSENSITIVE);
        long mentions = commands.stream().flatMap(command -> List.of(command.split(CHAIN, -1)).stream())
                .filter(link -> mention.matcher(link).find()).count();
        return chains.size() == 1 && mentions == 1 && runs(lastLink, tool);
    }

    /** The command lines of the log, each with the lines a line break of its script put it on. */
    private static List<String> commandLines(String log) {
        var commands = new ArrayList<String>();
        var open = new StringBuilder();
        for (var line : NpmScriptFailure.LINE_END.split(log, -1)) {
            var printed = NpmScriptFailure.BANNER_STARTS.stream().filter(line::startsWith).findFirst()
                    .map(start -> line.substring(start.length()));
            // A command may start as a banner does (MAIL=a@b.c jest && tsc), but no banner chains.
            boolean banner = NpmScriptFailure.isScriptBanner(line) && !line.contains(CHAIN);
            if (printed.isEmpty() || banner) {
                commands.add(open.toString());
                open.setLength(0);
            } else {
                open.append(printed.get()).append(' ');
            }
        }
        commands.add(open.toString());
        return commands.stream().filter(command -> !command.isBlank()).toList();
    }

    /** Whether the first command of a link, behind assignments, wrappers and options, is the tool. */
    private static boolean runs(String link, String tool) {
        var executable = Pattern.compile("^(?:.*[/\\\\])?" + Pattern.quote(tool) + "(?:\\.(?:js|cmd))?(?:@.+)?$");
        return BLANKS.splitAsStream(link.strip())
                .filter(word -> !WRAPPERS.contains(word) && !word.startsWith("-")
                        && !ASSIGNMENT.matcher(word).matches())
                .findFirst().filter(word -> executable.matcher(word).matches()).isPresent();
    }
}
