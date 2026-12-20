/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import de.cuioss.http.client.handler.HttpHandler;
import de.cuioss.http.client.handler.RedirectNotAllowedException;
import de.cuioss.http.client.handler.RedirectPolicy;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import javax.net.ssl.SSLContext;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;

/**
 * The lookup of a newer release of an item's source on {@code kit check} (Kits § The Machine Registry, <em>Check</em>;
 * Credentials &amp; Enrolment § The Kit's Fetches): read-only, one request to the source's host with a same-origin
 * redirect followed at most once and no request to another host (a cross-origin redirect is refused), sending only the
 * request and writing nothing. It
 * serves the release of an archive or release-asset source only; the lookup of a commit of a git source is a bounded
 * operation of kind {@code git} and belongs to the providers epic.
 * <p>
 * A lookup that failed is {@link #UNREACHABLE} or {@link #MALFORMED_RESPONSE}, never "no newer release" (ADR-019). The
 * credential rule of the source's origin applies unchanged: the request carries the credential of the entry whose origin
 * is the source's host and no credential otherwise.
 *
 * @since 0.1
 */
public final class ReleaseLookup {

    /** The failure code of a source that could not be reached or refused the request. */
    public static final String UNREACHABLE = "unreachable";

    /** The failure code of an answer that is no usable release document. */
    public static final String MALFORMED_RESPONSE = "malformed_response";

    /** The compiled client name sent as {@code User-Agent}; it names no host fact. */
    public static final String USER_AGENT = ArchiveFetcher.USER_AGENT;

    /** The connect timeout of the lookup, in seconds. */
    static final int CONNECT_TIMEOUT_SECONDS = 10;

    /** The read timeout of the lookup, in seconds. */
    static final int READ_TIMEOUT_SECONDS = 30;

    private static final String AUTHORIZATION = "Authorization";
    private static final String USER_AGENT_HEADER = "User-Agent";

    private final SourceCredential credential;
    private final @Nullable SSLContext sslContext;
    private final Clock clock;

    /**
     * @param credential the credential entries of the source origins
     */
    public ReleaseLookup(SourceCredential credential) {
        this(credential, null, Clock.systemUTC());
    }

    /**
     * @param credential the credential entries of the source origins
     * @param sslContext the SSL context of the test fixture server; {@code null} for the secure default
     * @param clock      the clock the age of the recorded pin is measured against
     */
    ReleaseLookup(SourceCredential credential, @Nullable SSLContext sslContext, Clock clock) {
        this.credential = Objects.requireNonNull(credential, "credential");
        this.sslContext = sslContext;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * One release lookup: the source's release URL, the recorded pin and when the pin was recorded.
     *
     * @param releaseUrl       the HTTPS URL of the source's release document
     * @param recordedRelease  the recorded pin's release identifier
     * @param recordedAt       when the pin was recorded
     * @since 0.1
     */
    public record Request(URI releaseUrl, String recordedRelease, Instant recordedAt) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the release identifier is blank
         */
        public Request {
            Objects.requireNonNull(releaseUrl, "releaseUrl");
            Objects.requireNonNull(recordedRelease, "recordedRelease");
            Objects.requireNonNull(recordedAt, "recordedAt");
            if (recordedRelease.isBlank()) {
                throw new IllegalArgumentException("The recorded release is blank");
            }
        }
    }

    /**
     * What the lookup reports.
     *
     * @since 0.1
     */
    public sealed interface Result permits Result.Newer, Result.None, Result.Failed {

        /**
         * A newer release was found.
         *
         * @param release         the release the source names as latest
         * @param recordedPinAge  how old the recorded pin is
         * @since 0.1
         */
        record Newer(String release, Duration recordedPinAge) implements Result {

            /**
             * @throws NullPointerException if a component is {@code null}
             */
            public Newer {
                Objects.requireNonNull(release, "release");
                Objects.requireNonNull(recordedPinAge, "recordedPinAge");
            }
        }

        /**
         * No newer release was found.
         *
         * @param recordedPinAge how old the recorded pin is
         * @since 0.1
         */
        record None(Duration recordedPinAge) implements Result {

            /** @throws NullPointerException if {@code recordedPinAge} is {@code null} */
            public None {
                Objects.requireNonNull(recordedPinAge, "recordedPinAge");
            }
        }

        /**
         * The lookup failed; it never means "no newer release".
         *
         * @param reasonCode {@link #UNREACHABLE} or {@link #MALFORMED_RESPONSE}
         * @param detail     what failed, never a credential
         * @since 0.1
         */
        record Failed(String reasonCode, String detail) implements Result {

            /**
             * @throws NullPointerException if a component is {@code null}
             */
            public Failed {
                Objects.requireNonNull(reasonCode, "reasonCode");
                Objects.requireNonNull(detail, "detail");
            }
        }
    }

    /**
     * Looks up a newer release of the item's source.
     *
     * @param request the source's release URL, its recorded pin and when the pin was recorded
     * @return a newer release or none, with the age of the recorded pin, or the failure
     */
    public Result lookup(Request request) {
        Objects.requireNonNull(request, "request");
        var url = request.releaseUrl();
        if (!ArchiveFetcher.validatedHttps(url)) {
            return new Result.Failed(UNREACHABLE, "the source URL is not a valid HTTPS URL");
        }
        try (var handler = handler(url)) {
            var builder = handler.requestBuilder().uri(url)
                    .timeout(Duration.ofSeconds(READ_TIMEOUT_SECONDS))
                    .header(USER_AGENT_HEADER, USER_AGENT);
            credential.credentialFor(url)
                    .ifPresent(secret -> builder.header(AUTHORIZATION, "Bearer " + secret));
            builder.GET();
            var answer = handler.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (answer.statusCode() < 200 || answer.statusCode() >= 300) {
                return new Result.Failed(UNREACHABLE, "the source answered HTTP " + answer.statusCode());
            }
            return parse(answer.body(), request);
        } catch (RedirectNotAllowedException refusal) {
            return new Result.Failed(UNREACHABLE, "redirect refused: " + refusal.getReason());
        } catch (HttpTimeoutException _) {
            return new Result.Failed(UNREACHABLE, "the lookup timed out");
        } catch (IOException failure) {
            return new Result.Failed(UNREACHABLE,
                    "the source could not be reached: " + failure.getClass().getSimpleName());
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return new Result.Failed(UNREACHABLE, "the lookup was interrupted");
        } catch (IllegalArgumentException | IllegalStateException failure) {
            return new Result.Failed(UNREACHABLE,
                    "the request could not be built: " + failure.getClass().getSimpleName());
        }
    }

    private HttpHandler handler(URI uri) {
        var builder = HttpHandler.builder()
                .uri(uri)
                .connectionTimeoutSeconds(CONNECT_TIMEOUT_SECONDS)
                .readTimeoutSeconds(READ_TIMEOUT_SECONDS)
                .redirectPolicy(RedirectPolicy.builder().maxHops(1).build());
        if (sslContext != null) {
            builder.sslContext(sslContext);
        }
        return builder.build();
    }

    private Result parse(String body, Request request) {
        try {
            var root = JsonDocument.parse(body.getBytes(StandardCharsets.UTF_8), "release lookup response");
            var latest = root.member("latest_release").flatMap(JsonNode::text)
                    .map(String::trim).filter(text -> !text.isEmpty());
            if (latest.isEmpty()) {
                return new Result.Failed(MALFORMED_RESPONSE, "the answer names no latest release");
            }
            var age = recordedPinAge(request.recordedAt());
            return latest.get().equals(request.recordedRelease())
                    ? new Result.None(age)
                    : new Result.Newer(latest.get(), age);
        } catch (ProfileRefusal _) {
            return new Result.Failed(MALFORMED_RESPONSE, "the answer is no JSON release document");
        }
    }

    private Duration recordedPinAge(Instant recordedAt) {
        var age = Duration.between(recordedAt, clock.instant());
        return age.isNegative() ? Duration.ZERO : age;
    }
}
