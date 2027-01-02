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

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * The rules over the names of environment variables that more than one module applies (PM-SEC-5, PM-SVC-3): which names
 * the runtime composes itself or sets for a launch, which name a credential, and which make a program load code. The
 * environment of a job is composed from these names, and the record of a server template is checked against them, so
 * that a fixed value never replaces a variable of the runtime.
 *
 * @since 0.1
 */
@UtilityClass
public class RuntimeVariables {

    /** The directories of the enrolled programs. */
    public static final String PATH = "PATH";

    /** The home directory of the user. */
    public static final String HOME = "HOME";

    /** The name of the user. */
    public static final String USER = "USER";

    /** The login name of the user. */
    public static final String LOGNAME = "LOGNAME";

    /** The locale of the login environment. */
    public static final String LANG = "LANG";

    /** What every variable of a locale category starts with. */
    public static final String LOCALE_PREFIX = "LC_";

    /** The variable of the locale override. */
    public static final String LC_ALL = LOCALE_PREFIX + "ALL";

    /** The variable naming the temporary directory. */
    public static final String TMPDIR = "TMPDIR";

    /** The variable naming the egress proxy for {@code CONNECT}. */
    public static final String HTTPS_PROXY = "HTTPS_PROXY";

    /** The variable naming the egress proxy for plain HTTP. */
    public static final String HTTP_PROXY = "HTTP_PROXY";

    /** The variable naming the hosts that are reached without the egress proxy; empty for a worker. */
    public static final String NO_PROXY = "NO_PROXY";

    /** The variable naming the job id and the worker's generation. */
    public static final String PM_MCP_JOB_ID = "PM_MCP_JOB_ID";

    /** The variable carrying the job token of a worker. */
    public static final String PM_MCP_JOB_TOKEN = "PM_MCP_JOB_TOKEN";

    /** The composed names; every further name that starts with {@link #LOCALE_PREFIX} is one as well. */
    private static final Set<String> COMPOSED = Set.of(PATH, HOME, USER, LOGNAME, LANG, TMPDIR, HTTPS_PROXY, HTTP_PROXY,
            NO_PROXY, PM_MCP_JOB_ID, PM_MCP_JOB_TOKEN);

    private static final Set<String> CREDENTIALS = Set.of("GIT_ASKPASS", "SSH_ASKPASS", "GIT_CONFIG_PARAMETERS",
            "GIT_CONFIG_COUNT");

    /** The prefixes of the variables of the dynamic loader and of Python. */
    private static final List<String> CODE_LOADING_PREFIXES = List.of("LD_", "DYLD_", "PYTHON");

    private static final Set<String> CODE_LOADING = Set.of("NODE_OPTIONS", "NODE_PATH", "JAVA_TOOL_OPTIONS",
            "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "CLASSPATH", "RUBYOPT", "RUBYLIB", "GEM_HOME", "GEM_PATH", "PERL5OPT",
            "PERL5LIB", "PERLLIB", "BASH_ENV", "ZDOTDIR");

    /**
     * Whether the runtime composes a variable of this name itself or sets it for a launch. The comparison is without
     * regard to case, because many programs read {@code https_proxy} as they read {@code HTTPS_PROXY}.
     *
     * @param name a variable name
     * @return whether the name is the runtime's
     */
    public static boolean isComposed(String name) {
        var upper = Objects.requireNonNull(name, "name").toUpperCase(Locale.ROOT);
        return COMPOSED.contains(upper) || upper.startsWith(LOCALE_PREFIX);
    }

    /**
     * Whether a name names a credential the runtime never passes. The comparison is exact; the two variables of a job
     * the runtime sets itself are none.
     *
     * @param name a variable name
     * @return whether the name names a credential
     */
    public static boolean isCredential(String name) {
        Objects.requireNonNull(name, "name");
        if (PM_MCP_JOB_TOKEN.equals(name) || PM_MCP_JOB_ID.equals(name)) {
            return false;
        }
        return CREDENTIALS.contains(name) || name.endsWith("_TOKEN") || name.endsWith("_PASSWORD")
                || name.endsWith("_SECRET") || name.endsWith("_KEY");
    }

    /**
     * Whether a variable of this name makes a program load code from a place its value names. The list is closed and
     * compared without regard to case; a variable missing from it passes.
     *
     * @param name a variable name
     * @return whether the name is on the list of variables that load code
     */
    public static boolean loadsCode(String name) {
        var upper = Objects.requireNonNull(name, "name").toUpperCase(Locale.ROOT);
        return CODE_LOADING.contains(upper) || CODE_LOADING_PREFIXES.stream().anyMatch(upper::startsWith);
    }

    /**
     * Why a server template may not fix a value for a variable of this name: the runtime composes or sets it, it names a
     * credential, or it loads code from outside the template's pin. Every comparison is without regard to case, that of
     * the credential rule as well, which {@link #isCredential(String)} itself makes exactly.
     *
     * @param name a variable name
     * @return the reason, which repeats nothing of the name, or empty for a variable a template may fix
     */
    public static Optional<String> fixedValueRefusal(String name) {
        if (isComposed(name)) {
            return Optional.of("the runtime composes this variable itself");
        }
        if (isCredential(name.toUpperCase(Locale.ROOT))) {
            return Optional.of("the variable names a credential");
        }
        if (loadsCode(name)) {
            return Optional.of("the variable makes a program load code from outside the pin");
        }
        return Optional.empty();
    }
}
