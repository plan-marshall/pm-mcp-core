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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

// Contract: every command here is a command line of a script as npm prints it below the banner of the script.
@DisplayName("The commands a chain of an npm script left out")
class NpmCommandChainTest {

    private static final String BANNER = "\n> web@1.0.0 test\n";

    private static boolean leavesNothingOut(String command) {
        return NpmCommandChain.leavesNothingOut(BANNER + "> " + command + "\n\n", "jest");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "jest",
            "jest ; tsc --noEmit",
            "tsc --noEmit && jest",
            "tsc --noEmit&&jest --ci",
            "tsc -b && eslint . && jest --coverage",
            "tsc -b && npx jest",
            "tsc -b && npx --no-install jest@30",
            "tsc -b && CI=1 jest",
            "tsc -b && cross-env NODE_OPTIONS=\"--trace-warnings --no-deprecation\" jest",
            "tsc -b && node --experimental-vm-modules node_modules/jest/bin/jest.js",
            "tsc -b && node --max-old-space-size=4096 --no-warnings node_modules/jest/bin/jest.js",
            "tsc -b && npx --yes cross-env CI=1 TZ='Europe/Berlin' jest",
            "tsc -b && jest --ci 2>&1",
            "tsc -b 2>&1 && jest > jest.log",
            "tsc -b && node --max_old_space_size=8192 --expose-gc node_modules/.bin/jest",
            "tsc -b && npx --no jest",
            "tsc -b && node_modules/.bin/jest",
            "tsc -b && node_modules\\.bin\\jest.cmd --ci"})
    @DisplayName("leaves nothing out where the tool is alone or runs last")
    void toolAloneOrLastLeavesNothingOut(String command) {
        assertTrue(leavesNothingOut(command), "every command before the tool ended well");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "jest && tsc --noEmit",
            "jest&&tsc --noEmit",
            "tsc -b && jest && prettier --check .",
            "jest unit && jest e2e",
            "npm run test:jest && jest",
            "npm run lint && npm run format:check",
            "tsc -b && npm run test:jest",
            "npm run unit && rm -rf coverage/jest",
            "npm run unit && node scripts/report.js jest",
            "tsc -b && jest-report",
            "npm run unit && echo jest",
            "tsc -b &&",
            "npm run gen && tsc --noEmit; npm run build && jest",
            "npm run gen || tsc --noEmit && jest",
            "tsc -b && jest || node scripts/check.js",
            "tsc -b && jest ; node scripts/check.js",
            "tsc -b && jest | node scripts/report.js",
            "tsc -b && jest & node scripts/check.js",
            "eslint . &> eslint.log && jest",
            "npm run unit > unit.log && jest -c e2e.config.js",
            "RESULT=$(npm run unit) && jest -c e2e.config.js",
            "RESULT=`npm run unit` && jest -c e2e.config.js",
            "tsc -b && node --version jest",
            "tsc -b && node --check node_modules/jest/bin/jest.js",
            "tsc -b && npx --help jest",
            "tsc -b && npx -p jest echo",
            "tsc -b && npx -- --yes jest",
            "tsc -b && node --yes jest",
            "tsc -b && node --max-old-space-size jest",
            "tsc -b && npx --no_install jest",
            "tsc -b && npx --no-warnings jest",
            "tsc -b && node npx jest",
            "tsc -b && npx CI=1 jest",
            "jest --testNamePattern='a && b'",
            "sh -c \"jest && tsc --noEmit\"",
            "MAIL=dev@example.org jest && tsc --noEmit"})
    @DisplayName("can leave a command out where the tool is not the one that runs last")
    void toolBeforeAnotherCommandLeavesItOut(String command) {
        assertFalse(leavesNothingOut(command), "a command behind the red never ran");
    }

    // Contract: the banner of npm 8 to 11 without a package name, the one of npm 12, and a script with a line break.
    @ParameterizedTest(name = "[{index}] {1}")
    @CsvSource(textBlock = """
            '\n> test\n> jest && tsc\n\n', false
            '\n> test\n> tsc && jest\n\n', true
            'npm notice run web@1.0.0 test\nnpm notice run jest && tsc\n', false
            'npm notice run web@1.0.0 test\nnpm notice run tsc && jest\n', true
            '\n> web@1.0.0 test\n> jest   &&\n>  tsc\n\n', false
            '\n> web@1.0.0 test\n> jest\n>   && tsc\n\n', false
            '\r\n> web@1.0.0 test\r\n> jest && tsc\r\n\r\n', false
            'npm notice run web@v1.0.0 test\nnpm notice run npm run gen && jest\nnpm notice run web@v1.0.0 gen\nnpm notice run tsc\n', true
            'A line that is no command: jest && tsc\n', true
            '', true
            """)
    @DisplayName("reads the command line in each form npm prints it in")
    void everyFormOfTheCommandLineIsRead(String log, boolean expected) {
        assertEquals(expected, NpmCommandChain.leavesNothingOut(log, "jest"),
                "the chain is read in the printed form");
    }

    // Contract: npm 12 prints no blank line between the scripts it nests, and no version for a package that has none, so
    // the lines of two scripts and those of one script with a line break look alike (recorded with 12.2.3 on 2026-12-28).
    @ParameterizedTest(name = "[{index}]")
    @ValueSource(strings = {
            """
                    npm notice run check
                    npm notice run npm run test && npm run lint
                    npm notice run test
                    npm notice run npm run build && jest
                    npm notice run build
                    npm notice run tsc
                    """,
            """
                    npm notice run test
                    npm notice run npm run unit && jest -c e2e.config.js
                    npm notice run unit
                    npm notice run jest
                    """,
            """
                    npm notice run web@1.0.0 test
                    npm notice run npm run unit -w api && jest
                    npm notice run unit
                    npm notice run jest
                    """,
            "\n> web@1.0.0 test\n> tsc   &&\n>  jest\n\n",
            "\n> web@1.0.0 test\n> MAIL=dev@example.org jest\n>   && jest -c e2e.config.js\n\n",
            "> tsc && jest\n> \n"})
    @DisplayName("gives no evidence where the lines of a chain cannot be told from those of another script")
    void chainAmongFurtherLinesIsNoEvidence(String log) {
        assertFalse(NpmCommandChain.leavesNothingOut(log, "jest"), "a further line can be another script");
    }

    // Contract: the shell of the outer script goes on behind the nested one, whose own chain ended as it should.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"npm run unit ; node check.js", "npm run unit || node check.js", "npm run unit > unit.log"})
    @DisplayName("gives no evidence where the script around the chain goes on or hides what it printed")
    void scriptAroundTheChainLeavesItOpen(String outer) {
        var log = BANNER + "> " + outer + "\n\n\n> web@1.0.0 unit\n> tsc && jest\n\n";

        assertFalse(NpmCommandChain.leavesNothingOut(log, "jest"), "a command of the outer script ran unread");
    }

    // Contract: npm prints these characters of a command as they are, and other readers of the log end a line at them.
    @ParameterizedTest(name = "U+{0}")
    @ValueSource(strings = {"000D", "0085", "2028", "2029"})
    @DisplayName("reads a command on behind a character that ends a line elsewhere")
    void commandGoesOnBehindARareLineEnd(String codePoint) {
        var rare = Character.toString(Integer.parseInt(codePoint, 16));
        var pattern = "jest --testNamePattern=a" + rare + "b";

        assertAll("a command that holds the character",
                () -> assertFalse(NpmCommandChain.leavesNothingOut(BANNER + "> tsc -b && " + pattern + " && tsc\n\n",
                        "jest"), "the last link behind the character is read"),
                () -> assertFalse(NpmCommandChain.leavesNothingOut(BANNER + "> " + pattern + " && tsc\n\n", "jest"),
                        "the only chain behind the character is read"),
                () -> assertFalse(NpmCommandChain.leavesNothingOut(BANNER + "> tsc -b && jest -t 'a" + rare
                        + BANNER.strip() + "' && tsc\n\n", "jest"), "a banner within the command hides no link"),
                () -> assertTrue(NpmCommandChain.leavesNothingOut(BANNER + "> tsc -b && " + pattern + "\n\n", "jest"),
                        "the character itself leaves nothing out"),
                () -> assertFalse(NpmCommandChain.leavesNothingOut("50 %" + rare + "> jest && tsc\n\n", "jest"),
                        "a command line behind the character is seen"));
    }

    // Contract: the first word of a command can hold an @ as the banner of a package does, in an address or in a path.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "DATABASE_URL=postgres://test:***@localhost:5432/test jest",
            "MAIL=dev@1.example.org jest",
            "node_modules/@jest/cli/bin/jest.js --ci"})
    @DisplayName("takes a command whose first word holds an @ for no banner")
    void commandWithAnAtSignIsNoBanner(String nested) {
        var log = BANNER + "> npm run unit && jest -c e2e.config.js\n\n\n> web@1.0.0 unit\n> " + nested + "\n\n";

        assertFalse(NpmCommandChain.leavesNothingOut(log, "jest"), "the red can be the one of the nested script");
    }

    @Test
    @DisplayName("reads the commands of a nested script and of a second workspace")
    void everyCommandOfTheLogIsRead() {
        var build = "> npm run build && jest\n\n\n> web@1.0.0 build\n";

        assertTrue(NpmCommandChain.leavesNothingOut(BANNER + build + "> tsc -b\n\n", "jest"),
                "a build of one command leaves nothing out");
        assertFalse(NpmCommandChain.leavesNothingOut(BANNER + build + "> jest --config build\n\n", "jest"),
                "the red can be the one of the nested script");
        assertFalse(NpmCommandChain.leavesNothingOut(BANNER + "> tsc && jest\n" + BANNER + "> tsc && jest\n", "jest"),
                "the red can be the one of either workspace");
    }
}
