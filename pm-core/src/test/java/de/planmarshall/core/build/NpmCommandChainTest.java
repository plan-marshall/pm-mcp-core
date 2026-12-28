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
            '\n> web@1.0.0 test\n> tsc   &&\n>  jest\n\n', true
            '\n> web@1.0.0 test\n> jest\n>   && tsc\n\n', false
            '\r\n> web@1.0.0 test\r\n> jest && tsc\r\n\r\n', false
            'A line that is no command: jest && tsc\n', true
            '', true
            """)
    @DisplayName("reads the command line in each form npm prints it in")
    void everyFormOfTheCommandLineIsRead(String log, boolean expected) {
        assertTrue(expected == NpmCommandChain.leavesNothingOut(log.translateEscapes(), "jest"),
                "the chain is read in the printed form");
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
