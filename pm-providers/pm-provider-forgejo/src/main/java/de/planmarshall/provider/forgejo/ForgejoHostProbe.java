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
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import de.planmarshall.provider.ci.ForgeUrl;
import de.planmarshall.provider.http.Endpoint;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Response;
import de.planmarshall.provider.http.ResponseWithHeaders;
import de.planmarshall.provider.http.TokenSource;
import org.jspecify.annotations.Nullable;

/**
 * The Forgejo half of the derivation of the derived fact {@code ci_provider}: decides from a git remote's URL whether
 * the host is a Forgejo or Gitea forge.
 * <p>
 * The host the {@link ForgeUrl#BUILT_IN_HOSTS built-in host table} names as {@code forgejo} is answered from the table
 * without a request. Every other host is asked for its version document, {@code GET https://<host>/api/v1/version},
 * <b>unauthenticated</b>: the probe resolves no credential and sends no {@code Authorization} header, because the
 * derivation must work before a credential for the host exists. The probe is HTTPS only (a host that answers only over
 * plain HTTP, or an {@code http} remote, is {@link HostProbeResult.Kind#UNDETERMINED}), and a redirect to another
 * origin is refused by the shared HTTP base and is {@code UNDETERMINED} too, never followed and never retried.
 * <p>
 * A {@code 200} whose body is a version document naming Forgejo or Gitea is {@code DETECTED}; a {@code 200} that is no
 * such document, a {@code 404}, and a {@code 4xx} the host answers with something else are
 * {@code NOT_THIS_PROVIDER}. A {@code 401} counts as {@code DETECTED} only when the answer carries a Forgejo or Gitea
 * signature (the {@code X-Forgejo-Version} or {@code X-Gitea-Version} header, or a body naming the forge's API, whose
 * {@code url} member ends in {@code /api/swagger} and whose message reads {@code token is required}); a bare
 * {@code 401} is {@code NOT_THIS_PROVIDER}. A transport failure, a rate limit and a server error are
 * {@code UNDETERMINED}: the host did not answer, or its answer cannot be decided.
 * <p>
 * The registration of the fact kind, the shared probe interface, the calls of the other two forges' probes and the
 * closed-list row for the probe's outbound call are PLAN-PV-08's; this class is the Forgejo probe it registers.
 *
 * @since 0.1
 */
public final class ForgejoHostProbe {

    /** The provider id the host table maps a Forgejo or Gitea host to. */
    private static final String FORGEJO = "forgejo";
    /** The version resource of the Forgejo API, relative to the {@code /api/v1/} endpoint. */
    private static final String VERSION = "version";
    /** The status with which a private Forgejo instance refuses the unauthenticated version read. */
    private static final int UNAUTHORIZED = 401;
    /** The status of a host that answers no such resource. */
    private static final int NOT_FOUND = 404;
    /** The first status of the server-error range, whose answer says nothing about the forge. */
    private static final int SERVER_ERROR = 500;
    /** The highest port number a URL may name. */
    private static final int MAX_PORT = 65535;
    /** The shape of a version string: a digit first, then version characters only; linear, no nested quantifier. */
    private static final Pattern VERSION_SHAPE = Pattern.compile("[0-9][0-9A-Za-z.+~_-]*");
    /** The longest version string the probe reads. */
    private static final int MAX_VERSION_LENGTH = 128;
    /** The `url` member of a refusal body, whose value ends in the forge's API documentation. */
    private static final String URL = "url";
    /** The `message` member of a refusal body. */
    private static final String MESSAGE = "message";
    /** The suffix of the forge's API documentation the refusal's `url` member names. */
    private static final String SWAGGER_PATH = "/api/swagger";
    /** The refusal message of the Gitea lineage for an unauthenticated version read. */
    private static final String TOKEN_REQUIRED = "token is required";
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
     * The probe of the shipped host table, over the shared HTTP base on the probed host's own origin.
     */
    public ForgejoHostProbe() {
        this(ForgeUrl.BUILT_IN_HOSTS, ForgejoHostProbe::unauthenticated);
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
     * Decides whether the host of a remote URL is a Forgejo or Gitea forge.
     *
     * @param remoteUrl the git remote's URL
     * @return the closed answer; never {@code null}
     */
    public HostProbeResult probe(String remoteUrl) {
        Optional<URI> parsed = httpsUrl(remoteUrl);
        if (parsed.isEmpty()) {
            return HostProbeResult.undetermined("the remote is not an https URL");
        }
        URI uri = parsed.get();
        String host = Objects.requireNonNull(uri.getHost()).toLowerCase(Locale.ROOT);
        Optional<String> tableForge = forgeOf(host);
        if (tableForge.isPresent()) {
            return FORGEJO.equals(tableForge.get())
                    ? HostProbeResult.detected("the host table names " + host + " as " + FORGEJO)
                    : HostProbeResult.notThisProvider("the host table names " + host + " as " + tableForge.get());
        }
        String origin = uri.getPort() == -1 || uri.getPort() == 443
                ? "https://" + host : "https://" + host + ":" + uri.getPort();
        HttpClient client = clients.clientOf(origin);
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
    private static HostProbeResult readVersion(HttpClient client) {
        ResponseWithHeaders answer = client.getWithHeaders(VERSION);
        Response response = answer.response();
        if (response.isOk()) {
            return versionDocument(response.body())
                    ? HostProbeResult.detected("the host answers a Forgejo or Gitea version document")
                    : HostProbeResult.notThisProvider("the host answers no Forgejo or Gitea version document");
        }
        if (response.outcome() == Response.Outcome.HTTP_ERROR) {
            if (response.status() == UNAUTHORIZED) {
                return refusalSignature(answer)
                        ? HostProbeResult.detected("the host refuses the version read with a Forgejo signature")
                        : HostProbeResult.notThisProvider("the host refuses the version read without a signature");
            }
            if (response.status() == NOT_FOUND || response.status() < SERVER_ERROR) {
                return HostProbeResult.notThisProvider("the host answers no Forgejo version resource");
            }
        }
        return HostProbeResult.undetermined("the host's version read answered " + response.outcome());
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
     * @param answer the answer of the unauthenticated version read
     * @return whether the answer carries a Forgejo or Gitea signature
     */
    private static boolean refusalSignature(ResponseWithHeaders answer) {
        if (VERSION_HEADERS.stream().anyMatch(name -> answer.header(name).filter(v -> !v.isBlank()).isPresent())) {
            return true;
        }
        Object json = Json.parseOrNull(answer.response().body()).orElse(null);
        boolean swaggerUrl = Json.at(json, URL).filter(String.class::isInstance).map(String.class::cast)
                .map(value -> value.toLowerCase(Locale.ROOT)).filter(value -> value.endsWith(SWAGGER_PATH)).isPresent();
        boolean tokenRequired = Json.at(json, MESSAGE).filter(String.class::isInstance).map(String.class::cast)
                .map(value -> value.toLowerCase(Locale.ROOT)).filter(value -> value.contains(TOKEN_REQUIRED))
                .isPresent();
        return swaggerUrl || tokenRequired;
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
     * @param remoteUrl the git remote's URL
     * @return the parsed URL; empty when it is not an https URL with a host, without user information and with a port
     *         in the valid range
     */
    private static Optional<URI> httpsUrl(@Nullable String remoteUrl) {
        if (remoteUrl == null || remoteUrl.isBlank()) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(remoteUrl.strip());
            int port = uri.getPort();
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getUserInfo() == null && (port == -1 || port > 0 && port <= MAX_PORT)
                    ? Optional.of(uri) : Optional.empty();
        } catch (URISyntaxException _) {
            return Optional.empty();
        }
    }

    /**
     * @param origin the host's web origin
     * @return the unauthenticated client of the host's {@code /api/v1/} endpoint
     */
    private static HttpClient unauthenticated(String origin) {
        return new HttpClient(Endpoint.of(URI.create(origin + "/api/v1")), TokenSource.NONE, Map.of());
    }
}
