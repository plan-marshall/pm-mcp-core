/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.forgejo;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import de.planmarshall.provider.ci.ForgeUrl;
import de.planmarshall.provider.ci.HostProbe;
import de.planmarshall.provider.http.Endpoint;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Response;
import de.planmarshall.provider.http.ResponseWithHeaders;
import de.planmarshall.provider.http.TokenSource;

/**
 * The Forgejo half of the derivation of the derived fact {@code ci_provider}: decides from a host whether the host is a
 * Forgejo or Gitea forge.
 * <p>
 * The host the host table names as {@code forgejo} is answered from the table without a request. Every other host is
 * asked for its version document, {@code GET https://<host>/api/v1/version}, <b>unauthenticated</b>: the probe resolves
 * no credential and sends no {@code Authorization} header, because the derivation must work before a credential for the
 * host exists. The probe is HTTPS only, and a redirect to another origin is refused by the shared HTTP base: the
 * {@code UNDETERMINED} answer, never followed and never retried.
 * <p>
 * A {@code 200} whose body is a version document of the Gitea lineage is {@code DETECTED}: a JSON object whose
 * {@code version} member is a version string (a digit first, then version characters). The match is by shape alone —
 * the code checks no forge name in the document, so a bare {@code {"version": ...}} document, such as a marker-free
 * Gitea answers, is detected; a {@code 200} that is no such document, a {@code 404}, and a {@code 4xx} the host answers
 * with something else are {@code NOT_THIS_PROVIDER}.
 * A {@code 401} counts as {@code DETECTED} only when the answer carries a Forgejo or Gitea signature: the
 * {@code X-Forgejo-Version} or {@code X-Gitea-Version} header, or a body whose {@code url} member ends in
 * {@code /api/swagger}. The {@code token is required} message alone is not a signature (module ADR
 * {@code provider-forgejo/002}); a bare {@code 401} is {@code NOT_THIS_PROVIDER}. A transport failure, a rate limit and
 * a server error are {@code UNDETERMINED}: the host did not answer, or its answer cannot be decided.
 *
 * @since 0.1
 */
public final class ForgejoHostProbe implements HostProbe {

    /** The provider id the host table maps a Forgejo or Gitea host to. */
    private static final String FORGEJO = HostProbe.FORGEJO;
    /** The version resource of the Forgejo API, relative to the {@code /api/v1/} endpoint. */
    private static final String VERSION = "version";
    /** The status with which a private Forgejo instance refuses the unauthenticated version read. */
    private static final int UNAUTHORIZED = 401;
    /** The status of a host that answers no such resource. */
    private static final int NOT_FOUND = 404;
    /** The first status of the server-error range, whose answer says nothing about the forge. */
    private static final int SERVER_ERROR = 500;
    /** The shape of a version string: a digit first, then version characters only; linear, no nested quantifier. */
    private static final Pattern VERSION_SHAPE = Pattern.compile("\\d[0-9A-Za-z.+~_-]*");
    /** The longest version string the probe reads. */
    private static final int MAX_VERSION_LENGTH = 128;
    /** The {@code url} member of a refusal body, whose value ends in the forge's API documentation. */
    private static final String URL = "url";
    /** The suffix of the forge's API documentation the refusal's {@code url} member names. */
    private static final String SWAGGER_PATH = "/api/swagger";
    /** The headers a Forgejo or Gitea forge answers with, in lower case. */
    private static final List<String> VERSION_HEADERS = List.of("x-forgejo-version", "x-gitea-version");

    /**
     * A factory of the unauthenticated client of one host, so the probe's transport is replaceable in a test.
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
     * The probe of the shipped host table, over the shared HTTP base on the probed host's own origin and the
     * production unauthenticated factory.
     */
    public ForgejoHostProbe() {
        this(ForgeUrl.BUILT_IN_HOSTS, ForgejoHostProbe::unauthenticated);
    }

    /**
     * @param hostToForge the host-to-forge table, matched case-insensitively
     */
    public ForgejoHostProbe(Map<String, String> hostToForge) {
        this(hostToForge, ForgejoHostProbe::unauthenticated);
    }

    /**
     * @param clients the factory of the unauthenticated client of one host
     */
    ForgejoHostProbe(HostClients clients) {
        this(ForgeUrl.BUILT_IN_HOSTS, clients);
    }

    /**
     * @param hostToForge the host-to-forge table, matched case-insensitively
     * @param clients     the factory of the unauthenticated client of one host
     */
    ForgejoHostProbe(Map<String, String> hostToForge, HostClients clients) {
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

    /**
     * Decides whether the host is a Forgejo or Gitea forge.
     *
     * @param host the host, optionally with its port
     * @return the closed answer; never {@code null}
     */
    @Override
    public Answer probe(String host) {
        Optional<HostAddress> parsed = HostProbe.parseHost(host);
        if (parsed.isEmpty()) {
            return HostProbe.undetermined("the host is not a plain host name");
        }
        HostAddress address = parsed.get();
        Optional<String> tableForge = forgeOf(address.name());
        if (tableForge.isPresent()) {
            return FORGEJO.equals(tableForge.get())
                    ? HostProbe.detected(FORGEJO)
                    : HostProbe.notThisProvider();
        }
        HttpClient client = clients.clientOf(address.origin());
        try {
            return readVersion(client);
        } finally {
            client.close();
        }
    }

    /**
     * @param client the unauthenticated client of the probed host
     * @return the answer the version read gives
     */
    private static Answer readVersion(HttpClient client) {
        ResponseWithHeaders answer = client.getWithHeaders(VERSION);
        Response response = answer.response();
        if (response.isOk()) {
            return versionDocument(response.body())
                    ? HostProbe.detected(FORGEJO)
                    : HostProbe.notThisProvider();
        }
        if (response.outcome() == Response.Outcome.HTTP_ERROR) {
            if (response.status() == UNAUTHORIZED) {
                return refusalSignature(answer)
                        ? HostProbe.detected(FORGEJO)
                        : HostProbe.notThisProvider();
            }
            if (response.status() == NOT_FOUND || response.status() < SERVER_ERROR) {
                return HostProbe.notThisProvider();
            }
        }
        return HostProbe.undetermined("the host's version read answered " + response.outcome());
    }

    /**
     * @param body the answer's body
     * @return whether the body is a version document of the Gitea lineage: a JSON object whose {@code version} is a
     *         version string. The probe asked the lineage's own {@code /api/v1/version} route, so a version document
     *         served there is the forge's; a version member that is no string, or no version shape, is not
     */
    private static boolean versionDocument(String body) {
        Object json = Json.parseOrNull(body).orElse(null);
        return Json.at(json, VERSION).filter(String.class::isInstance).map(String.class::cast)
                .filter(value -> value.length() <= MAX_VERSION_LENGTH && VERSION_SHAPE.matcher(value).matches())
                .isPresent();
    }

    /**
     * The one 401 signature rule: a version header or the swagger {@code url} is a signature; the {@code token is
     * required} message alone is not, because it is weak evidence on any host (module ADR {@code provider-forgejo/002}).
     *
     * @param answer the answer of the unauthenticated version read
     * @return whether the answer carries a Forgejo or Gitea signature
     */
    private static boolean refusalSignature(ResponseWithHeaders answer) {
        if (VERSION_HEADERS.stream().anyMatch(name -> answer.header(name).filter(v -> !v.isBlank()).isPresent())) {
            return true;
        }
        Object json = Json.parseOrNull(answer.response().body()).orElse(null);
        return Json.at(json, URL).filter(String.class::isInstance).map(String.class::cast)
                .map(value -> value.toLowerCase(Locale.ROOT)).filter(value -> value.endsWith(SWAGGER_PATH)).isPresent();
    }

    /**
     * @param host the host of the remote
     * @return the forge the host table names for it; empty for a host the table does not name
     */
    private Optional<String> forgeOf(String host) {
        return hostToForge.entrySet().stream()
                .filter(entry -> entry.getKey().toLowerCase(Locale.ROOT).equals(host))
                .map(Map.Entry::getValue).findFirst();
    }

    /**
     * @param origin the host's web origin
     * @return the unauthenticated client of the host's {@code /api/v1/} endpoint
     */
    static HttpClient unauthenticated(String origin) {
        return new HttpClient(Endpoint.of(URI.create(origin + "/api/v1")), TokenSource.NONE, Map.of());
    }
}
