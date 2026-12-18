/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.github;

import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.provider.ci.ForgeUrl;
import de.planmarshall.provider.ci.HostProbe;
import de.planmarshall.provider.http.Endpoint;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Response;
import de.planmarshall.provider.http.ResponseWithHeaders;
import de.planmarshall.provider.http.TokenSource;

/**
 * The GitHub Enterprise half of the derivation of the derived fact {@code ci_provider}: decides from a host whether
 * the host is a GitHub Enterprise server.
 * <p>
 * The host the host table names as {@code github} is answered from the table without a request. Every other host is
 * asked for its meta document, {@code GET https://<host>/api/v3/meta}, unauthenticated: the probe resolves no
 * credential and sends no {@code Authorization} header. The probe is HTTPS only and never follows a cross-origin
 * redirect.
 * <p>
 * A {@code 200} whose body is the GitHub Enterprise meta document (a JSON object whose {@code installed_version} is a
 * non-blank string) or whose answer carries the {@code X-GitHub-Enterprise-Version} header is {@code DETECTED}; a
 * bare {@code 200} is {@code NOT_THIS_PROVIDER}. A {@code 401} counts only on the same provider signature, otherwise
 * it is {@code NOT_THIS_PROVIDER}; other {@code 4xx} answers and {@code 404} are {@code NOT_THIS_PROVIDER}, and a
 * transport failure, a rate limit, a server error or a refused redirect is {@code UNDETERMINED}.
 *
 * @since 0.1
 */
public final class GitHubHostProbe implements HostProbe {

    private static final String GITHUB = HostProbe.GITHUB;
    /** The meta resource of the GitHub Enterprise API, relative to the {@code /api/v3/} endpoint. */
    private static final String META = "meta";
    private static final int UNAUTHORIZED = 401;
    private static final int NOT_FOUND = 404;
    private static final int SERVER_ERROR = 500;
    private static final String VERSION_HEADER = "x-github-enterprise-version";
    private static final String INSTALLED_VERSION = "installed_version";

    /**
     * A factory of the unauthenticated client of one host.
     */
    @FunctionalInterface
    interface HostClients {
        /**
         * @param origin the host's web origin, without a path
         * @return a client that may send the probe's request; the probe closes it
         */
        HttpClient clientOf(String origin);
    }

    private final Map<String, String> hostToForge;
    private final HostClients clients;

    /**
     * The probe of the shipped host table over the production unauthenticated factory.
     */
    public GitHubHostProbe() {
        this(ForgeUrl.BUILT_IN_HOSTS, GitHubHostProbe::unauthenticated);
    }

    /**
     * @param hostToForge the host-to-forge table, matched case-insensitively
     */
    public GitHubHostProbe(Map<String, String> hostToForge) {
        this(hostToForge, GitHubHostProbe::unauthenticated);
    }

    /**
     * @param clients the factory of the unauthenticated client of one host
     */
    GitHubHostProbe(HostClients clients) {
        this(ForgeUrl.BUILT_IN_HOSTS, clients);
    }

    /**
     * @param hostToForge the host-to-forge table, matched case-insensitively
     * @param clients     the factory of the unauthenticated client of one host
     */
    GitHubHostProbe(Map<String, String> hostToForge, HostClients clients) {
        this.hostToForge = Map.copyOf(Objects.requireNonNull(hostToForge, "hostToForge"));
        this.clients = Objects.requireNonNull(clients, "clients");
    }

    /**
     * Exposes the client built by the probe's own factory for the production-wiring test.
     *
     * @param origin the host's web origin
     * @return the unauthorised client this probe's factory builds for the origin
     */
    HttpClient clientOfOrigin(String origin) {
        return clients.clientOf(origin);
    }

    @Override
    public Answer probe(String host) {
        Optional<HostAddress> parsed = HostProbe.parseHost(host);
        if (parsed.isEmpty()) {
            return HostProbe.undetermined("the host is not a plain host name");
        }
        HostAddress address = parsed.get();
        Optional<String> tableForge = forgeOf(address.name());
        if (tableForge.isPresent()) {
            return GITHUB.equals(tableForge.get()) ? HostProbe.detected(GITHUB) : HostProbe.notThisProvider();
        }
        HttpClient client = clients.clientOf(address.origin());
        try {
            return readMeta(client);
        } finally {
            client.close();
        }
    }

    private static Answer readMeta(HttpClient client) {
        ResponseWithHeaders answer = client.getWithHeaders(META);
        Response response = answer.response();
        if (response.isOk()) {
            return metaSignature(answer) ? HostProbe.detected(GITHUB) : HostProbe.notThisProvider();
        }
        if (response.outcome() == Response.Outcome.HTTP_ERROR) {
            if (response.status() == UNAUTHORIZED) {
                return metaSignature(answer) ? HostProbe.detected(GITHUB) : HostProbe.notThisProvider();
            }
            if (response.status() == NOT_FOUND || response.status() < SERVER_ERROR) {
                return HostProbe.notThisProvider();
            }
        }
        return HostProbe.undetermined("the host's meta read answered " + response.outcome());
    }

    private static boolean metaSignature(ResponseWithHeaders answer) {
        if (answer.header(VERSION_HEADER).filter(value -> !value.isBlank()).isPresent()) {
            return true;
        }
        Object json = Json.parseOrNull(answer.response().body()).orElse(null);
        return Json.at(json, INSTALLED_VERSION).filter(String.class::isInstance).map(String.class::cast)
                .filter(value -> !value.isBlank()).isPresent();
    }

    private Optional<String> forgeOf(String host) {
        return hostToForge.entrySet().stream()
                .filter(entry -> entry.getKey().toLowerCase(Locale.ROOT).equals(host))
                .map(Map.Entry::getValue).findFirst();
    }

    static HttpClient unauthenticated(String origin) {
        return new HttpClient(Endpoint.of(URI.create(origin + "/api/v3")), TokenSource.NONE, Map.of());
    }
}
