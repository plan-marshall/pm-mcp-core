/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/**
 * One provider's probe of a host for the derived fact {@code ci_provider}: a host in and one of three closed answers
 * out.
 * <p>
 * The probe answers {@link Answer.Detected} only when the host carries the provider's signature (never a bare
 * {@code 200}), {@link Answer.NotThisProvider} when the host answered as something else and
 * {@link Answer.Undetermined} when the host did not answer or its answer cannot be decided. The shared derivation asks
 * every probe for a host its table does not name and fails closed on a conflict.
 *
 * @since 0.1
 */
public interface HostProbe {

    /** The provider id of GitHub. */
    String GITHUB = "github";
    /** The provider id of GitLab. */
    String GITLAB = "gitlab";
    /** The provider id of Forgejo. */
    String FORGEJO = "forgejo";

    /** The host name shape of a probed host: DNS labels, without a scheme, path or user information. */
    Pattern HOST_SHAPE = Pattern.compile("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"
            + "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*");
    /** The longest host name accepted. */
    int MAX_HOST_LENGTH = 253;
    /** The highest port number accepted. */
    int MAX_PORT = 65535;

    /**
     * Probes one host for the provider's signature.
     *
     * @param host the host, optionally with its port ({@code example.com} or {@code example.com:8443})
     * @return the closed answer
     */
    Answer probe(String host);

    /** The closed answer of one host probe. */
    sealed interface Answer {

        /**
         * The host answered with the provider's signature.
         *
         * @param provider the provider id the probe detected
         */
        record Detected(String provider) implements Answer {
        }

        /** The host answered as another provider. */
        record NotThisProvider() implements Answer {
        }

        /**
         * The host did not answer or its answer cannot be decided.
         *
         * @param reason the probe's reason, never a remote body
         */
        record Undetermined(String reason) implements Answer {
        }
    }

    /**
     * A parsed host, with its optional port.
     *
     * @param name the lower-cased host name
     * @param port the port, or {@code null} when the host carries none
     */
    record HostAddress(String name, @Nullable Integer port) {

        /**
         * @return the https origin of the host, the default port dropped
         */
        public String origin() {
            return port == null || port == 443 ? "https://" + name : "https://" + name + ":" + port;
        }
    }

    /**
     * @param provider the provider id
     * @return the detected answer
     */
    static Answer detected(String provider) {
        return new Answer.Detected(provider);
    }

    /**
     * @return the answer of a host that is another provider
     */
    static Answer notThisProvider() {
        return new Answer.NotThisProvider();
    }

    /**
     * @param reason the reason the answer cannot be decided
     * @return the undetermined answer
     */
    static Answer undetermined(String reason) {
        return new Answer.Undetermined(reason);
    }

    /**
     * Parses a probed host into its name and optional port.
     *
     * @param host the host, optionally with its port
     * @return the parsed host, empty when the value is not a plain host or its port is outside the valid range
     */
    static Optional<HostAddress> parseHost(@Nullable String host) {
        if (host == null || host.isBlank() || host.length() > MAX_HOST_LENGTH + 6) {
            return Optional.empty();
        }
        String trimmed = host.strip();
        if (!trimmed.equals(host) || trimmed.indexOf('/') >= 0 || trimmed.indexOf('@') >= 0) {
            return Optional.empty();
        }
        int colon = trimmed.indexOf(':');
        String name = colon < 0 ? trimmed : trimmed.substring(0, colon);
        Integer port = null;
        if (colon >= 0) {
            String digits = trimmed.substring(colon + 1);
            if (digits.isEmpty() || digits.length() > 5 || !digits.chars().allMatch(Character::isDigit)) {
                return Optional.empty();
            }
            int parsed = Integer.parseInt(digits);
            if (parsed <= 0 || parsed > MAX_PORT) {
                return Optional.empty();
            }
            port = parsed;
        }
        if (name.length() > MAX_HOST_LENGTH || !HOST_SHAPE.matcher(name).matches()) {
            return Optional.empty();
        }
        return Optional.of(new HostAddress(name.toLowerCase(Locale.ROOT), port));
    }
}
