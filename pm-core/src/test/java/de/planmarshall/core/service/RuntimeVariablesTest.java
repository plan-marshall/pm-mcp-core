/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The rules over the names of environment variables. The names are the contract: Domain Extensions § Local MCP
 * Server Templates (The environment of the server) lists them, and a list of this test is written from there.
 */
@EnableGeneratorController
@DisplayName("The names of environment variables the runtime has rules for")
class RuntimeVariablesTest {

    /** @return a generated upper-case word */
    private static String word() {
        return Generators.letterStrings(4, 10).next().toUpperCase(Locale.ROOT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATH", "HOME", "USER", "LOGNAME", "LANG", "LC_ALL", "TMPDIR", "HTTPS_PROXY", "HTTP_PROXY",
            "NO_PROXY", "PM_MCP_JOB_ID", "PM_MCP_JOB_TOKEN"})
    @DisplayName("a name the runtime composes or sets is its own in any case")
    void composedNames(String name) {
        assertAll("The composed name",
                () -> assertTrue(RuntimeVariables.isComposed(name), "the name is the runtime's"),
                () -> assertTrue(RuntimeVariables.isComposed(name.toLowerCase(Locale.ROOT)),
                        "the lower-case name is the runtime's"));
    }

    @Test
    @DisplayName("every locale category is the runtime's, and a name that only contains a composed one is not")
    void localeCategoriesAndForeignNames() {
        var word = word();

        assertAll("The comparison of names",
                () -> assertTrue(RuntimeVariables.isComposed("LC_" + word), "a locale category is the runtime's"),
                () -> assertTrue(RuntimeVariables.isComposed("lc_" + word), "the case of the prefix is ignored"),
                () -> assertFalse(RuntimeVariables.isComposed(word + "_PATH"), "a longer name is not the runtime's"),
                () -> assertFalse(RuntimeVariables.isComposed("PATH" + word), "a name after PATH is not the runtime's"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GH_TOKEN", "GITHUB_TOKEN", "GITLAB_TOKEN", "GH_ENTERPRISE_TOKEN", "GITLAB_PRIVATE_TOKEN",
            "GIT_ASKPASS", "SSH_ASKPASS", "GIT_CONFIG_PARAMETERS", "GIT_CONFIG_COUNT"})
    @DisplayName("each named credential variable is a credential")
    void namedCredentials(String name) {
        assertTrue(RuntimeVariables.isCredential(name), "the variable is a credential");
    }

    @ParameterizedTest
    @ValueSource(strings = {"_TOKEN", "_PASSWORD", "_SECRET", "_KEY", "_API_KEY"})
    @DisplayName("a credential suffix makes any name a credential, compared exactly")
    void credentialSuffixes(String suffix) {
        var name = word() + suffix;

        assertAll("The suffix",
                () -> assertTrue(RuntimeVariables.isCredential(name), "the suffix names a credential"),
                () -> assertFalse(RuntimeVariables.isCredential(name.toLowerCase(Locale.ROOT)),
                        "the credential rule compares exactly"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PM_MCP_JOB_ID", "PM_MCP_JOB_TOKEN", "JAVA_HOME", "XDG_DATA_HOME"})
    @DisplayName("matched control: the variables of a job and a directory name no credential")
    void noCredentials(String name) {
        assertFalse(RuntimeVariables.isCredential(name), "the variable is no credential");
    }

    @ParameterizedTest
    @ValueSource(strings = {"LD_PRELOAD", "DYLD_INSERT_LIBRARIES", "PYTHONPATH", "NODE_OPTIONS", "NODE_PATH",
            "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH", "RUBYOPT", "RUBYLIB", "GEM_HOME",
            "GEM_PATH", "PERL5OPT", "PERL5LIB", "PERLLIB", "BASH_ENV", "ZDOTDIR"})
    @DisplayName("a variable that makes a program load code is on the list in any case")
    void codeLoadingNames(String name) {
        assertAll("The variable that loads code",
                () -> assertTrue(RuntimeVariables.loadsCode(name), "the variable loads code"),
                () -> assertTrue(RuntimeVariables.loadsCode(name.toLowerCase(Locale.ROOT)),
                        "the lower-case variable loads code"),
                () -> assertTrue(RuntimeVariables.fixedValueRefusal(name).isPresent(),
                        "a template may not fix the variable"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"NODE_ENV", "JAVA_HOME"})
    @DisplayName("matched control: a variable beside the list loads no code and a template may fix it")
    void noCodeLoadingNames(String name) {
        assertAll("The harmless variable",
                () -> assertFalse(RuntimeVariables.loadsCode(name), "the variable loads no code"),
                () -> assertTrue(RuntimeVariables.fixedValueRefusal(name).isEmpty(),
                        "a template may fix the variable"));
    }

    @Test
    @DisplayName("a template fixes no variable of the runtime and no credential, compared without regard to case")
    void fixedValueRefusals() {
        var credential = word() + "_token";

        assertAll("The refusal of a fixed value",
                () -> assertTrue(RuntimeVariables.fixedValueRefusal("PM_MCP_JOB_TOKEN").isPresent(),
                        "the job token is the runtime's"),
                () -> assertTrue(RuntimeVariables.fixedValueRefusal("https_proxy").isPresent(),
                        "the lower-case proxy variable is refused"),
                () -> assertFalse(RuntimeVariables.isCredential(credential), "the exact rule passes the name"),
                () -> assertTrue(RuntimeVariables.fixedValueRefusal(credential).isPresent(),
                        "a lower-case credential name is refused"));
    }
}
