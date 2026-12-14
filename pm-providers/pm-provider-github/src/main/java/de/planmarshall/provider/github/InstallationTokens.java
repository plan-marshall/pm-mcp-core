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

import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

import de.planmarshall.provider.http.Endpoint;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Response;
import de.planmarshall.provider.http.Result;
import de.planmarshall.provider.http.TokenSource;

/**
 * Mints GitHub App installation tokens through {@code POST /app/installations/{id}/access_tokens},
 * narrowed to one repository and a permission set, or — for a granted read of an organisation — to the
 * installation's whole read-only visible set, and holds them in memory only.
 * <p>
 * A single-repository token carries {@code repositories: [{name}]}. An organisation token carries no
 * {@code repositories} member at all, so it covers every repository of that installation: the grant's target is the
 * organisation, and a token narrowed to one repository could not list the organisation's repositories (module ADR
 * {@code provider-ci/023}).
 * <p>
 * Each mint request is authenticated with a freshly signed {@link GitHubAppJwt}; the private key is
 * read per mint and never cached. A minted token is registered with the redaction registry and
 * reused, keyed by installation, repository and permission set, until the derived token reuse
 * margin ({@value #REUSE_MARGIN_SECONDS} s) before its {@code expires_at}.
 *
 * @since 0.1
 */
public final class InstallationTokens implements AutoCloseable {

    /** Seconds before {@code expires_at} from which a token is no longer used. */
    public static final long REUSE_MARGIN_SECONDS = 300;

    /** GitHub's REST headers. */
    static final Map<String, String> HEADERS = Map.of("Accept", "application/vnd.github+json",
            "X-GitHub-Api-Version", "2022-11-28");

    private final HttpClient http;
    private final Clock clock;
    private final Consumer<String> redaction;
    private final Map<Key, InstallationToken> cache = new ConcurrentHashMap<>();

    private record Key(long installationId, @Nullable String repository, SortedMap<String, String> permissions) {
    }

    /**
     * A minted installation token.
     *
     * @param token     the token
     * @param expiresAt its expiry
     */
    public record InstallationToken(String token, Instant expiresAt) {

        @Override
        public String toString() {
            return "InstallationToken[***, expiresAt=" + expiresAt + "]";
        }
    }

    /**
     * @param apiEndpoint   the API endpoint ({@code https://api.github.com} or the Enterprise API)
     * @param clientId      the App's client id
     * @param privateKeyPem reads the PEM private key (PKCS#8 or PKCS#1) per mint
     * @param redaction     the redaction registry receiving every minted token
     * @param clock         the clock
     */
    public InstallationTokens(Endpoint apiEndpoint, String clientId, Supplier<String> privateKeyPem,
            Consumer<String> redaction, Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.redaction = Objects.requireNonNull(redaction, "redaction");
        TokenSource jwt = () -> Optional.of(GitHubAppJwt.sign(clientId, privateKeyPem.get(), clock.instant()));
        this.http = new HttpClient(apiEndpoint, jwt, HEADERS);
    }

    /**
     * Returns a reusable token or mints a new one.
     *
     * @param installationId the installation
     * @param repository     the repository name the token is narrowed to
     * @param permissions    the permission set, e.g. {@code pull_requests -> write}
     * @return the token, or the outcome of the failed mint
     */
    public Result<InstallationToken> token(long installationId, String repository, Map<String, String> permissions) {
        return tokenOf(installationId, repository, permissions);
    }

    /**
     * Returns a reusable token or mints a new one, narrowed to the permission set of the operation class.
     *
     * @param installationId the installation
     * @param repository     the repository name the token is narrowed to
     * @param operation      the operation class
     * @return the token, or the outcome of the failed mint
     */
    public Result<InstallationToken> token(long installationId, String repository, GitHubOperation operation) {
        return token(installationId, repository, operation.permissions());
    }

    /**
     * @param installationId the installation
     * @param repository     the repository
     * @param permissions    the permission set
     * @return a token source for {@link HttpClient} that mints or reuses per request
     */
    public TokenSource tokenSource(long installationId, String repository, Map<String, String> permissions) {
        return () -> Optional.ofNullable(token(installationId, repository, permissions).value())
                .map(InstallationToken::token);
    }

    /**
     * Returns a reusable organisation token or mints a new one: the mint carries no {@code repositories} member, so the
     * token covers every repository of the installation, and the caller narrows it by the permission set alone.
     *
     * @param installationId the installation of the granted organisation
     * @param permissions    the permission set, e.g. {@code contents -> read}
     * @return the token, or the outcome of the failed mint
     */
    public Result<InstallationToken> organisationToken(long installationId, Map<String, String> permissions) {
        return tokenOf(installationId, null, permissions);
    }

    /**
     * Returns a reusable organisation token or mints a new one, narrowed to the permission set of the operation class.
     *
     * @param installationId the installation of the granted organisation
     * @param operation      the operation class
     * @return the token, or the outcome of the failed mint
     */
    public Result<InstallationToken> organisationToken(long installationId, GitHubOperation operation) {
        return organisationToken(installationId, operation.permissions());
    }

    /**
     * @param installationId the installation of the granted organisation
     * @param operation      the operation class
     * @return a token source for {@link HttpClient} that mints or reuses the organisation token per request
     */
    public TokenSource organisationTokenSource(long installationId, GitHubOperation operation) {
        return () -> Optional.ofNullable(organisationToken(installationId, operation).value())
                .map(InstallationToken::token);
    }

    private Result<InstallationToken> tokenOf(long installationId, @Nullable String repository,
            Map<String, String> permissions) {
        var key = new Key(installationId, repository, new TreeMap<>(permissions));
        InstallationToken cached = cache.get(key);
        if (cached != null && clock.instant().isBefore(cached.expiresAt().minusSeconds(REUSE_MARGIN_SECONDS))) {
            return Result.ok(cached);
        }
        Result<InstallationToken> minted = mint(key);
        Optional.ofNullable(minted.value()).ifPresent(t -> cache.put(key, t));
        return minted;
    }

    private Result<InstallationToken> mint(Key key) {
        var body = new LinkedHashMap<String, Object>();
        if (key.repository() != null) {
            body.put("repositories", List.of(key.repository()));
        }
        body.put("permissions", new LinkedHashMap<>(key.permissions()));
        Response response;
        try {
            response = http.send("POST", "app/installations/" + key.installationId() + "/access_tokens",
                    Json.write(body), null);
        } catch (GitHubAppJwt.JwtSigningException e) {
            return Result.of(Result.Outcome.AUTH_FAILED, e.getMessage());
        }
        if (!response.isOk()) {
            return Result.failed(response);
        }
        Object json = Json.parseOrNull(response.body()).orElse(null);
        Optional<String> token = Json.string(json, "token");
        Optional<String> expiresAt = Json.string(json, "expires_at");
        if (token.isEmpty() || expiresAt.isEmpty()) {
            return Result.of(Result.Outcome.FAILED, "mint response without token or expires_at");
        }
        try {
            var minted = new InstallationToken(token.get(), Instant.parse(expiresAt.get()));
            redaction.accept(minted.token());
            return Result.ok(minted);
        } catch (DateTimeParseException _) {
            return Result.of(Result.Outcome.FAILED, "unreadable expires_at");
        }
    }

    @Override
    public void close() {
        http.close();
    }
}
