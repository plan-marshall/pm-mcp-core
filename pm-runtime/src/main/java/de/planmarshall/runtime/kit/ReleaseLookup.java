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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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
 * The address is the one the registry records for the item ({@link KitSource#releaseUrlValue()}): the operator stated it
 * when the item was added, and nothing derives it. The release document is a JSON object with the string members
 * {@code latest_release} and {@code published}, an ISO-8601 instant, both required, and the optional member {@code pin}
 * with {@code url} and {@code sha256}: a valid pin is an HTTPS address with the same origin (host and effective port)
 * as the item's recorded source and a SHA-256, and any other pin is {@code malformed_response}. A release is newer exactly when it was published after the
 * recorded pin was recorded; the names of two releases are never compared, so an older release, or the recorded one
 * under another name, is no newer release (PM-SKILL-6).
 * <p>
 * A lookup that failed is {@link #UNREACHABLE}, {@link #MALFORMED_RESPONSE} or {@link #TIME_BOUND_INVALID}, never "no
 * newer release" (ADR-019). A time bound above {@link ArchiveFetcher.Source.Limits#MAX_TIME_BOUND} is refused before
 * anything is sent, because its conversion would overflow instead of bounding the lookup. The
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

    /** The failure code of a time bound above the largest one a lookup accepts. */
    public static final String TIME_BOUND_INVALID = "time_bound_invalid";

    /** The compiled client name sent as {@code User-Agent}; it names no host fact. */
    public static final String USER_AGENT = ArchiveFetcher.USER_AGENT;

    /** The connect timeout of the lookup, in seconds. */
    static final int CONNECT_TIMEOUT_SECONDS = 10;

    /** The read timeout of the lookup, in seconds. */
    static final int READ_TIMEOUT_SECONDS = 30;

    private static final String AUTHORIZATION = "Authorization";
    private static final String USER_AGENT_HEADER = "User-Agent";
    private static final String LOOKUP_TIMED_OUT = "the lookup timed out";

    private final SourceCredential credential;
    private final @Nullable SSLContext sslContext;
    private final Clock clock;
    private final Duration readTimeout;

    /**
     * @param credential the credential entries of the source origins
     */
    public ReleaseLookup(SourceCredential credential) {
        this(credential, null, Clock.systemUTC(), Duration.ofSeconds(READ_TIMEOUT_SECONDS));
    }

    /**
     * @param credential the credential entries of the source origins
     * @param sslContext the SSL context of the test fixture server; {@code null} for the secure default
     * @param clock      the clock the age of the recorded pin is measured against
     */
    ReleaseLookup(SourceCredential credential, @Nullable SSLContext sslContext, Clock clock) {
        this(credential, sslContext, clock, Duration.ofSeconds(READ_TIMEOUT_SECONDS));
    }

    /**
     * @param credential  the credential entries of the source origins
     * @param sslContext  the SSL context of the test fixture server; {@code null} for the secure default
     * @param clock       the clock the age of the recorded pin is measured against
     * @param readTimeout the lookup's whole time bound
     */
    ReleaseLookup(SourceCredential credential, @Nullable SSLContext sslContext, Clock clock, Duration readTimeout) {
        this.credential = Objects.requireNonNull(credential, "credential");
        this.sslContext = sslContext;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.readTimeout = Objects.requireNonNull(readTimeout, "readTimeout");
        if (readTimeout.isZero() || readTimeout.isNegative()) {
            throw new IllegalArgumentException("The read timeout must be positive: " + readTimeout);
        }
    }

    /**
     * One release lookup: the release URL the operator stated when the item was added, when its pin was recorded and
     * the address of the recorded source, whose host a release pin must share.
     *
     * @param releaseUrl     the HTTPS URL of the source's release document, as the registry records it
     * @param recordedAt     when the pin was recorded
     * @param sourceLocation the address of the item's recorded source
     * @since 0.1
     */
    public record Request(URI releaseUrl, Instant recordedAt, URI sourceLocation) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Request {
            Objects.requireNonNull(releaseUrl, "releaseUrl");
            Objects.requireNonNull(recordedAt, "recordedAt");
            Objects.requireNonNull(sourceLocation, "sourceLocation");
        }
    }

    /**
     * The pin of a newer release: the release in the form of the item's source.
     *
     * @param url    the HTTPS address of the release on the host of the recorded source
     * @param sha256 the SHA-256 of the release
     * @since 0.1
     */
    public record Pin(URI url, String sha256) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Pin {
            Objects.requireNonNull(url, "url");
            Objects.requireNonNull(sha256, "sha256");
        }
    }

    /**
     * What the lookup reports.
     *
     * @since 0.1
     */
    public sealed interface Result permits Result.Newer, Result.None, Result.Failed {

        /**
         * A newer release was found: one published after the recorded pin.
         *
         * @param release         the release the source names as latest
         * @param recordedPinAge  how old the recorded pin is
         * @param pin             the pin the release names, or {@code null} where it names none
         * @since 0.1
         */
        record Newer(String release, Duration recordedPinAge, @Nullable Pin pin) implements Result {

            /**
             * @throws NullPointerException if a component that is never absent is {@code null}
             */
            public Newer {
                Objects.requireNonNull(release, "release");
                Objects.requireNonNull(recordedPinAge, "recordedPinAge");
            }

            /** @return the pin the release names; empty where it names none */
            public Optional<Pin> pinValue() {
                return Optional.ofNullable(pin);
            }
        }

        /**
         * No newer release was found: the latest one was published at or before the recorded pin.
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
         * @param reasonCode {@link #UNREACHABLE}, {@link #MALFORMED_RESPONSE} or {@link #TIME_BOUND_INVALID}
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
     * @param request the source's recorded release URL and when its pin was recorded
     * @return a newer release or none, with the age of the recorded pin, or the failure
     */
    public Result lookup(Request request) {
        Objects.requireNonNull(request, "request");
        var url = request.releaseUrl();
        if (readTimeout.compareTo(ArchiveFetcher.Source.Limits.MAX_TIME_BOUND) > 0) {
            return new Result.Failed(TIME_BOUND_INVALID,
                    "the time bound exceeds " + ArchiveFetcher.Source.Limits.MAX_TIME_BOUND);
        }
        if (!ArchiveFetcher.validatedHttps(url)) {
            return new Result.Failed(UNREACHABLE, "the source URL is not a valid HTTPS URL");
        }
        var started = System.nanoTime();
        var bound = remaining(readTimeout, started);
        if (bound.isEmpty()) {
            return new Result.Failed(UNREACHABLE, LOOKUP_TIMED_OUT);
        }
        try (var handler = handler(url, bound.get())) {
            var builder = handler.requestBuilder().uri(url)
                    .timeout(bound.get())
                    .header(USER_AGENT_HEADER, USER_AGENT);
            var credentialOfOrigin = credential.credentialFor(url);
            if (credentialOfOrigin instanceof SourceCredential.Lookup.StoreFailed(var reason)) {
                return new Result.Failed(UNREACHABLE, "the credential store failed: " + reason.code());
            }
            if (credentialOfOrigin instanceof SourceCredential.Lookup.Found(var secret)) {
                builder.header(AUTHORIZATION, "Bearer " + secret);
            }
            builder.GET();
            var answer = handler.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
            try (var body = answer.body()) {
                if (answer.statusCode() < 200 || answer.statusCode() >= 300) {
                    return new Result.Failed(UNREACHABLE, "the source answered HTTP " + answer.statusCode());
                }
                var bodyBound = remaining(readTimeout, started);
                if (bodyBound.isEmpty()) {
                    return new Result.Failed(UNREACHABLE, LOOKUP_TIMED_OUT);
                }
                var bytes = readBounded(body, JsonDocument.MAX_BYTES, bodyBound.get());
                if (bytes.isEmpty()) {
                    return new Result.Failed(MALFORMED_RESPONSE, "the answer exceeds the size bound");
                }
                return parse(new String(bytes.get(), StandardCharsets.UTF_8), request);
            }
        } catch (RedirectNotAllowedException refusal) {
            return new Result.Failed(UNREACHABLE, "redirect refused: " + refusal.getReason());
        } catch (HttpTimeoutException _) {
            return new Result.Failed(UNREACHABLE, LOOKUP_TIMED_OUT);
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

    private HttpHandler handler(URI uri, Duration bound) {
        var seconds = (int) Math.max(1, Math.ceil(bound.toMillis() / 1000.0));
        var builder = HttpHandler.builder()
                .uri(uri)
                .connectionTimeoutSeconds(Math.min(CONNECT_TIMEOUT_SECONDS, seconds))
                .readTimeoutSeconds(seconds)
                .redirectPolicy(RedirectPolicy.builder().maxHops(1).build());
        if (sslContext != null) {
            builder.sslContext(sslContext);
        }
        return builder.build();
    }

    private static Duration elapsed(long started) {
        return Duration.ofNanos(System.nanoTime() - started);
    }

    private static Optional<Duration> remaining(Duration budget, long started) {
        var left = budget.minus(elapsed(started));
        return left.isZero() || left.isNegative() ? Optional.empty() : Optional.of(left);
    }

    /**
     * Reads a response body up to {@code maxBytes}, actively closing the stream when the remaining time bound expires
     * so a stalled read cannot block beyond the lookup's bound.
     *
     * @param body      the response body stream
     * @param maxBytes  the largest body accepted
     * @param remaining the time left for the read
     * @return the body bytes, or empty when the body exceeded {@code maxBytes}
     * @throws IOException on a stream failure or timeout
     */
    private static Optional<byte[]> readBounded(InputStream body, int maxBytes, Duration remaining) throws IOException {
        if (remaining.isZero() || remaining.isNegative()) {
            throw new HttpTimeoutException(LOOKUP_TIMED_OUT);
        }
        var timedOut = new AtomicBoolean();
        var watchdog = Thread.ofVirtual().start(() -> {
            try {
                TimeUnit.NANOSECONDS.sleep(remaining.toNanos());
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                return;
            }
            timedOut.set(true);
            try {
                body.close();
            } catch (IOException _) {
                // The stream is already being abandoned after the timeout.
            }
        });
        try (var out = new ByteArrayOutputStream()) {
            var buffer = new byte[8192];
            int read;
            while ((read = body.read(buffer)) != -1) {
                if (timedOut.get()) {
                    throw new HttpTimeoutException(LOOKUP_TIMED_OUT);
                }
                out.write(buffer, 0, read);
                if (out.size() > maxBytes) {
                    return Optional.empty();
                }
            }
            if (timedOut.get()) {
                throw new HttpTimeoutException(LOOKUP_TIMED_OUT);
            }
            return Optional.of(out.toByteArray());
        } catch (IOException failure) {
            if (timedOut.get()) {
                throw new HttpTimeoutException(LOOKUP_TIMED_OUT);
            }
            throw failure;
        } finally {
            watchdog.interrupt();
        }
    }

    private Result parse(String body, Request request) {
        try {
            var root = JsonDocument.parse(body.getBytes(StandardCharsets.UTF_8), "release lookup response");
            var latest = root.member("latest_release").flatMap(JsonNode::text)
                    .map(String::trim).filter(text -> !text.isEmpty());
            if (latest.isEmpty()) {
                return new Result.Failed(MALFORMED_RESPONSE, "the answer names no latest release");
            }
            var published = root.member("published").flatMap(JsonNode::text).flatMap(ReleaseLookup::instant);
            if (published.isEmpty()) {
                return new Result.Failed(MALFORMED_RESPONSE, "the answer names no instant of publication");
            }
            var pinNode = root.member("pin");
            Optional<Pin> parsedPin = Optional.empty();
            if (pinNode.isPresent()) {
                if (pinNode.get().isNull()) {
                    return new Result.Failed(MALFORMED_RESPONSE, "the release's pin is not a valid pin");
                }
                parsedPin = pin(pinNode.get(), request.sourceLocation());
                if (parsedPin.isEmpty()) {
                    return new Result.Failed(MALFORMED_RESPONSE, "the release's pin is not a valid pin");
                }
            }
            var age = recordedPinAge(request.recordedAt());
            if (!published.get().isAfter(request.recordedAt())) {
                return new Result.None(age);
            }
            return new Result.Newer(latest.get(), age, parsedPin.orElse(null));
        } catch (ProfileRefusal _) {
            return new Result.Failed(MALFORMED_RESPONSE, "the answer is no JSON release document");
        }
    }

    /** Reads the optional pin: an HTTPS address on the recorded source's host and a SHA-256. */
    private static Optional<Pin> pin(JsonNode node, URI sourceLocation) {
        if (!node.isObject()) {
            return Optional.empty();
        }
        var url = node.member("url").flatMap(JsonNode::text);
        var sha256 = node.member("sha256").flatMap(JsonNode::text);
        if (url.isEmpty() || sha256.isEmpty()) {
            return Optional.empty();
        }
        var address = KitGrammar.httpsUrl(url.get());
        if (address.isEmpty() || !sameOrigin(address.get(), sourceLocation)
                || !KitGrammar.DIGEST.matcher(sha256.get()).matches()) {
            return Optional.empty();
        }
        return Optional.of(new Pin(address.get(), sha256.get()));
    }

    /** Whether two HTTPS addresses share host and effective port. */
    private static boolean sameOrigin(URI left, URI right) {
        var leftHost = left.getHost();
        var rightHost = right.getHost();
        return leftHost != null && rightHost != null && leftHost.equalsIgnoreCase(rightHost)
                && effectivePort(left) == effectivePort(right);
    }

    private static int effectivePort(URI address) {
        return address.getPort() == -1 ? 443 : address.getPort();
    }

    private static Optional<Instant> instant(String text) {
        try {
            return Optional.of(Instant.parse(text.trim()));
        } catch (DateTimeParseException _) {
            return Optional.empty();
        }
    }

    private Duration recordedPinAge(Instant recordedAt) {
        var age = Duration.between(recordedAt, clock.instant());
        return age.isNegative() ? Duration.ZERO : age;
    }
}
