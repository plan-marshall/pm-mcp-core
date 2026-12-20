/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The SSH agent socket {@code ssh -G <host>} resolves for a remote's host (Credentials &amp; Enrolment § SSH signing):
 * the {@code IdentityAgent} socket where the operator's SSH configuration names one ({@code none}, the literal
 * {@code SSH_AUTH_SOCK}, an environment reference {@code $VAR} or {@code ${VAR}}, or a path with {@code ~} or {@code %}
 * tokens), and {@code SSH_AUTH_SOCK} otherwise. The enrolment records the socket and a CLI-variant {@code git} job
 * that signs with SSH puts it on its socket list. A socket missing at job start is not replaced, and a FIDO key
 * ({@code sk-*} key type) signs only through an agent the confinement reaches.
 *
 * @since 0.1
 */
@UtilityClass
public class SshAgentResolver {

    /** The keyword of the {@code ssh -G} line naming the agent socket. */
    public static final String IDENTITY_AGENT = "identityagent";

    /**
     * The socket resolved from the SSH configuration and the login environment.
     *
     * @param socket       the resolved socket path; {@code null} where no agent is configured ({@code IdentityAgent
     *                     none})
     * @param missingCause why the socket is not reachable, or {@code null} when it exists; names what was observed
     * @since 0.1
     */
    public record Resolution(@Nullable Path socket, @Nullable String missingCause) {

        /** @return whether an existing socket was resolved */
        public boolean reachable() {
            return socket != null && missingCause == null;
        }
    }

    /**
     * Reads the {@code IdentityAgent} value from the output of {@code ssh -G <host>} run as a job.
     *
     * @param sshGOutput the output of {@code ssh -G <host>}
     * @return the value, or {@code null} where the output names none
     */
    public static @Nullable String identityAgent(String sshGOutput) {
        Objects.requireNonNull(sshGOutput, "sshGOutput");
        String found = null;
        for (var line : sshGOutput.split("\\R")) {
            var trimmed = line.strip();
            if (trimmed.regionMatches(true, 0, IDENTITY_AGENT + " ", 0, IDENTITY_AGENT.length() + 1)) {
                found = unquote(trimmed.substring(IDENTITY_AGENT.length() + 1).strip());
            }
        }
        return found;
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    /**
     * Resolves the socket from the {@code ssh -G} output and the operator's login environment.
     *
     * @param sshGOutput   the output of {@code ssh -G <host>} run as a job
     * @param environment  the captured login environment
     * @param home         the operator's home directory
     * @param host         the remote's host the configuration was read for
     * @return the resolution
     */
    public static Resolution fromSshG(String sshGOutput, SortedMap<String, String> environment, Path home,
            String host) {
        return resolve(identityAgent(sshGOutput), environment, home, host);
    }

    /**
     * Resolves the socket from an {@code IdentityAgent} value.
     *
     * @param identityAgent the value the SSH configuration names; {@code null} when it names none
     * @param environment   the captured login environment
     * @param home          the operator's home directory
     * @param host          the remote's host the configuration was read for
     * @return the resolution
     */
    public static Resolution resolve(@Nullable String identityAgent, SortedMap<String, String> environment,
            Path home, String host) {
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(home, "home");
        Objects.requireNonNull(host, "host");
        if (identityAgent == null || identityAgent.isBlank() || "SSH_AUTH_SOCK".equals(identityAgent)) {
            return fromEnvironment("SSH_AUTH_SOCK", environment);
        }
        if ("none".equalsIgnoreCase(identityAgent)) {
            return new Resolution(null, null);
        }
        var value = identityAgent;
        if (value.startsWith("$")) {
            var name = value.startsWith("${") && value.endsWith("}") && value.length() > 3
                    ? value.substring(2, value.length() - 1)
                    : value.substring(1);
            if (name.isEmpty() || !isEnvironmentName(name)) {
                return new Resolution(null, "the IdentityAgent reference is no environment variable: " + value);
            }
            return fromEnvironment(name, environment);
        }
        var expanded = expand(value, environment, home, host);
        if (expanded == null) {
            return new Resolution(null, "the IdentityAgent path has an unsupported token: " + value);
        }
        var path = Path.of(expanded);
        if (!path.isAbsolute()) {
            return new Resolution(null, "the IdentityAgent path is not absolute: " + value);
        }
        return new Resolution(path.normalize(), missing(path));
    }

    private static boolean isEnvironmentName(String name) {
        var first = name.charAt(0);
        if (!(first == '_' || (first >= 'A' && first <= 'Z') || (first >= 'a' && first <= 'z'))) {
            return false;
        }
        for (var index = 1; index < name.length(); index++) {
            var character = name.charAt(index);
            if (!(character == '_' || (character >= 'A' && character <= 'Z')
                    || (character >= 'a' && character <= 'z') || (character >= '0' && character <= '9'))) {
                return false;
            }
        }
        return true;
    }

    private static Resolution fromEnvironment(String name, Map<String, String> environment) {
        var value = environment.get(name);
        if (value == null || value.isBlank()) {
            return new Resolution(null, "the agent socket variable " + name + " is not set");
        }
        var path = Path.of(value);
        if (!path.isAbsolute()) {
            return new Resolution(null, "the agent socket variable " + name + " is not absolute: " + value);
        }
        return new Resolution(path.normalize(), missing(path));
    }

    private static @Nullable String missing(Path path) {
        return Files.exists(path) ? null : "the agent socket is missing: " + path;
    }

    private static @Nullable String expand(String value, Map<String, String> environment, Path home, String host) {
        String expanded = value;
        if ("~".equals(expanded) || expanded.startsWith("~/")) {
            expanded = home.resolve(expanded.length() > 2 ? expanded.substring(2) : "").toString();
        } else if (expanded.startsWith("~")) {
            return null;
        }
        var matcher = Pattern.compile("%.").matcher(expanded);
        var result = new StringBuilder();
        var index = 0;
        while (matcher.find()) {
            result.append(expanded, index, matcher.start());
            switch (matcher.group()) {
                case "%%" -> result.append('%');
                case "%d" -> result.append(home);
                case "%u" -> result.append(environment.getOrDefault("USER", System.getProperty("user.name", "")));
                case "%h" -> result.append(host);
                default -> {
                    return null;
                }
            }
            index = matcher.end();
        }
        result.append(expanded, index, expanded.length());
        return result.toString();
    }

    /**
     * A FIDO key ({@code sk-*} key type) signs only through an SSH agent; without a reachable agent its verification
     * fails and the setup names the cause.
     *
     * @param keyType    the key type of the signing key; {@code null} when none is known
     * @param resolution the resolved agent socket
     * @return the cause when a FIDO key has no reachable agent; empty otherwise
     */
    public static Optional<String> fidoWithoutAgent(@Nullable String keyType, Resolution resolution) {
        Objects.requireNonNull(resolution, "resolution");
        if (keyType == null || !keyType.startsWith("sk-") || resolution.reachable()) {
            return Optional.empty();
        }
        var cause = resolution.missingCause() != null ? resolution.missingCause()
                : "the SSH configuration names no agent (IdentityAgent none)";
        return Optional.of("the FIDO key '%s' signs through an SSH agent: %s".formatted(keyType, cause));
    }
}
