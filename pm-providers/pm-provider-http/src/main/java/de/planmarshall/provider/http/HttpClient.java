/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.http;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


import de.cuioss.http.client.handler.HttpHandler;
import de.cuioss.http.client.handler.RedirectNotAllowedException;
import de.cuioss.http.client.handler.RedirectPolicy;
import de.planmarshall.provider.http.Response.Outcome;
import org.jspecify.annotations.Nullable;

/**
 * The shared HTTP base of the native provider clients, over {@code cui-http}'s {@link HttpHandler}.
 * <ul>
 *   <li><b>Origin-pinned authentication</b>: a request is sent only to the endpoint's origin and
 *       carries {@code Authorization: Bearer <token>}; a target outside the origin is refused before
 *       anything is sent. Redirects are followed by {@code cui-http}, same-origin or to an allowlisted
 *       redirect host, and {@code cui-http} strips {@code Authorization} on every cross-origin hop
 *       and refuses an {@code https} to {@code http} downgrade.</li>
 *   <li><b>Pagination</b>: {@link #getAll(String, int)} follows {@code Link: <…>; rel="next"} and
 *       reports whether the read is complete.</li>
 *   <li><b>Conditional requests</b>: an {@code ETag} is sent as {@code If-None-Match};
 *       {@code 304} is {@link Outcome#NOT_MODIFIED}.</li>
 *   <li><b>Rate limits</b>: {@code 429}, and {@code 403} with an exhausted
 *       {@code x-ratelimit-remaining} or a {@code Retry-After}, are {@link Outcome#RATE_LIMITED} with
 *       the reset instant from {@code Retry-After}, {@code x-ratelimit-reset} or
 *       {@code ratelimit-reset}. An answer that names none, or none that can be read, leaves the instant
 *       absent; no other one is assumed. A {@code 403} that no header tells as a limit is one too where its
 *       JSON {@code message} names the limit in words (GitHub's secondary limit); its reset is
 *       {@value #TEXT_LIMIT_WAIT_SECONDS} s after the answer, whatever a reset header says: that header
 *       then speaks of the primary limit, which still has requests left.</li>
 * </ul>
 * Every request carries the connect timeout ({@value #CONNECT_TIMEOUT_SECONDS} s) and the read timeout
 * ({@value #READ_TIMEOUT_SECONDS} s) of the outbound HTTPS calls.
 *
 * @since 0.1
 */
public final class HttpClient implements AutoCloseable {

    /** Connect timeout of every request, in seconds. */
    public static final int CONNECT_TIMEOUT_SECONDS = 10;
    /** Read timeout of every request, in seconds. */
    public static final int READ_TIMEOUT_SECONDS = 60;

    /** The characters of a forge's error message that are read for the name of a limit. */
    static final int ERROR_MESSAGE_LIMIT = 500;

    /** The wait after a limit that only the error message names (Timeouts &amp; Budgets, rate limit without a reset). */
    static final int TEXT_LIMIT_WAIT_SECONDS = 60;

    /** What GitHub's error message says at a secondary limit, in lower case. */
    private static final List<String> LIMIT_TEXTS = List.of("rate limit", "abuse detection mechanism");

    private static final Pattern LINK_NEXT = Pattern.compile("<([^>]+)>\\s*;[^,]*rel=\"?next\"?");
    private static final String AUTHORIZATION = "Authorization";

    private final Endpoint endpoint;
    private final TokenSource tokens;
    private final Map<String, String> defaultHeaders;
    private final Clock clock;
    private final HttpHandler handler;

    /**
     * @param endpoint       the provider endpoint
     * @param tokens         the token source, resolved per request
     * @param defaultHeaders headers sent with every request (e.g. {@code Accept})
     */
    public HttpClient(Endpoint endpoint, TokenSource tokens, Map<String, String> defaultHeaders) {
        this(endpoint, tokens, defaultHeaders, Clock.systemUTC());
    }

    HttpClient(Endpoint endpoint, TokenSource tokens, Map<String, String> defaultHeaders, Clock clock) {
        this.endpoint = Objects.requireNonNull(endpoint, "endpoint");
        this.tokens = Objects.requireNonNull(tokens, "tokens");
        this.defaultHeaders = Map.copyOf(defaultHeaders);
        this.clock = clock;
        this.handler = HttpHandler.builder()
                .uri(endpoint.baseUri())
                .connectionTimeoutSeconds(CONNECT_TIMEOUT_SECONDS)
                .readTimeoutSeconds(READ_TIMEOUT_SECONDS)
                .allowInsecureHttp(endpoint.cleartextLoopback())
                .redirectPolicy(RedirectPolicy.builder().allowedHosts(endpoint.redirectHosts()).build())
                .build();
    }

    /**
     * @return the endpoint
     */
    public Endpoint endpoint() {
        return endpoint;
    }

    /**
     * @param pathOrUri a path relative to the base, or an absolute URI on the origin
     * @return the response
     */
    public Response get(String pathOrUri) {
        return send("GET", pathOrUri, null, null);
    }

    /**
     * Conditional GET.
     *
     * @param pathOrUri a path relative to the base, or an absolute URI on the origin
     * @param etag      the {@code ETag} of the cached representation, never {@code null}; a request without a cached
     *                  representation is the unconditional {@link #get(String)}
     * @return the response; {@link Outcome#NOT_MODIFIED} when the representation is unchanged
     * @throws NullPointerException when {@code etag} is {@code null}
     */
    public Response get(String pathOrUri, String etag) {
        return send("GET", pathOrUri, null, Objects.requireNonNull(etag, "etag"));
    }

    /**
     * Sends a request with an optional JSON body.
     *
     * @param method    the HTTP method
     * @param pathOrUri a path relative to the base, or an absolute URI on the origin
     * @param jsonBody  the JSON body (in memory, never a file)
     * @param etag      the {@code ETag} for {@code If-None-Match}
     * @return the response
     */
    public Response send(String method, String pathOrUri, @Nullable String jsonBody, @Nullable String etag) {
        return exchange(method, pathOrUri, jsonBody, etag).response();
    }

    /**
     * A GET that carries request headers beside the client's defaults, for a representation the forge returns only in
     * a media type of its own (GitHub's search answers its {@code text_matches} segments only for
     * {@code application/vnd.github.text-match+json}).
     *
     * @param pathOrUri      a path relative to the base, or an absolute URI on the origin
     * @param requestHeaders headers sent with this request only, beside the client's defaults
     * @return the response and the headers it carried
     */
    public ResponseWithHeaders getWithHeaders(String pathOrUri, Map<String, String> requestHeaders) {
        return exchange("GET", pathOrUri, null, null, requestHeaders);
    }

    /**
     * A GET whose headers are kept, for an answer that states a fact outside its body (for example the scopes and
     * the expiry of a GitHub personal access token).
     *
     * @param pathOrUri a path relative to the base, or an absolute URI on the origin
     * @return the response and the headers it carried
     */
    public ResponseWithHeaders getWithHeaders(String pathOrUri) {
        return exchange("GET", pathOrUri, null, null);
    }

    private ResponseWithHeaders exchange(String method, String pathOrUri, @Nullable String jsonBody,
            @Nullable String etag) {
        return exchange(method, pathOrUri, jsonBody, etag, Map.of());
    }

    private ResponseWithHeaders exchange(String method, String pathOrUri, @Nullable String jsonBody,
            @Nullable String etag, Map<String, String> requestHeaders) {
        URI uri = endpoint.resolve(pathOrUri);
        if (!endpoint.sameOrigin(uri)) {
            return new ResponseWithHeaders(Response.failure(Outcome.REFUSED,
                    "outside the origin of " + endpoint.baseUri()), Map.of());
        }
        HttpRequest.Builder builder = handler.requestBuilder().uri(uri)
                .method(method, jsonBody == null ? BodyPublishers.noBody() : BodyPublishers.ofString(jsonBody));
        defaultHeaders.forEach(builder::header);
        // a request's own headers replace the client's default of the same name (the search's media type)
        requestHeaders.forEach(builder::setHeader);
        if (jsonBody != null) {
            builder.header("Content-Type", "application/json");
        }
        if (etag != null) {
            builder.header("If-None-Match", etag);
        }
        tokens.token().ifPresent(t -> builder.header(AUTHORIZATION, "Bearer " + t));
        try {
            HttpResponse<String> answer = handler.send(builder.build(), BodyHandlers.ofString());
            return new ResponseWithHeaders(toResponse(answer), headersOf(answer.headers()));
        } catch (RedirectNotAllowedException e) {
            return new ResponseWithHeaders(Response.failure(Outcome.REFUSED, "redirect refused: " + e.getReason()),
                    Map.of());
        } catch (IOException e) {
            return new ResponseWithHeaders(Response.failure(Outcome.TRANSPORT_FAILED, e.getClass().getSimpleName()),
                    Map.of());
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return new ResponseWithHeaders(Response.failure(Outcome.TRANSPORT_FAILED, "interrupted"), Map.of());
        }
    }

    private static Map<String, String> headersOf(HttpHeaders headers) {
        var observed = new LinkedHashMap<String, String>();
        headers.map().forEach((name, values) -> observed.put(name, String.join(", ", values)));
        return observed;
    }

    /**
     * Reads every page of a paginated collection.
     *
     * @param path     the first page
     * @param maxPages the page cap
     * @return the pages and whether the read is complete
     */
    public PagedResult getAll(String path, int maxPages) {
        var pages = new ArrayList<String>();
        Response response = get(path);
        while (response.isOk()) {
            pages.add(response.body());
            Optional<URI> next = Optional.ofNullable(response.next());
            if (next.isEmpty()) {
                return new PagedResult(pages, true, response);
            }
            if (pages.size() >= maxPages || !endpoint.sameOrigin(next.get())) {
                return new PagedResult(pages, false, response);
            }
            response = get(next.get().toString());
        }
        return new PagedResult(pages, false, response);
    }

    private Response toResponse(HttpResponse<String> response) {
        int status = response.statusCode();
        HttpHeaders headers = response.headers();
        Optional<String> etag = headers.firstValue("ETag");
        Optional<URI> next = headers.allValues("Link").stream().map(HttpClient::nextLink).flatMap(Optional::stream)
                .findFirst();
        if (status == 304) {
            return Response.builder()
                    .outcome(Outcome.NOT_MODIFIED)
                    .status(status)
                    .body("")
                    .etag(etag.orElse(null))
                    .next(null)
                    .resetAt(null)
                    .detail("")
                    .build();
        }
        if (status >= 200 && status < 300) {
            return Response.builder()
                    .outcome(Outcome.OK)
                    .status(status)
                    .body(response.body())
                    .etag(etag.orElse(null))
                    .next(next.orElse(null))
                    .resetAt(null)
                    .detail("")
                    .build();
        }
        if (isRateLimited(status, headers)) {
            return rateLimited(response, resetAt(headers).orElse(null));
        }
        if (status == 403 && namesLimit(response.body())) {
            return rateLimited(response, clock.instant().plusSeconds(TEXT_LIMIT_WAIT_SECONDS));
        }
        return Response.builder()
                .outcome(Outcome.HTTP_ERROR)
                .status(status)
                .body(response.body())
                .etag(etag.orElse(null))
                .next(null)
                .resetAt(null)
                .detail("HTTP " + status)
                .build();
    }

    private static Response rateLimited(HttpResponse<String> response, @Nullable Instant resetAt) {
        return Response.builder()
                .outcome(Outcome.RATE_LIMITED)
                .status(response.statusCode())
                .body(response.body())
                .etag(response.headers().firstValue("ETag").orElse(null))
                .next(null)
                .resetAt(resetAt)
                .detail("rate limited")
                .build();
    }

    /**
     * @param body the body of a 403
     * @return whether the beginning of its {@code message} names a limit; a body that is no JSON object, or one without
     *         a text there, names none
     */
    private static boolean namesLimit(String body) {
        return Json.parseOrNull(body).flatMap(root -> Json.at(root, "message"))
                .filter(String.class::isInstance).map(String.class::cast)
                .map(message -> message.substring(0, Math.min(message.length(), ERROR_MESSAGE_LIMIT))
                        .toLowerCase(Locale.ROOT))
                .filter(message -> LIMIT_TEXTS.stream().anyMatch(message::contains))
                .isPresent();
    }

    private static boolean isRateLimited(int status, HttpHeaders headers) {
        if (status == 429) {
            return true;
        }
        return status == 403 && (headers.firstValue("x-ratelimit-remaining").filter("0"::equals).isPresent()
                || headers.firstValue("Retry-After").isPresent());
    }

    private Optional<Instant> resetAt(HttpHeaders headers) {
        return headers.firstValue("Retry-After").flatMap(value -> secondsAfter(clock.instant(), value))
                .or(() -> headers.firstValue("x-ratelimit-reset").or(() -> headers.firstValue("ratelimit-reset"))
                        .flatMap(value -> secondsAfter(Instant.EPOCH, value)));
    }

    /**
     * @param start the instant the seconds count from
     * @param value the header's value
     * @return the instant that many seconds later; empty for a value that is no count of seconds or that no instant
     *         can hold
     */
    private static Optional<Instant> secondsAfter(Instant start, String value) {
        try {
            long seconds = Long.parseLong(value.trim());
            return seconds < 0 ? Optional.empty() : Optional.of(start.plusSeconds(seconds));
        } catch (NumberFormatException | DateTimeException | ArithmeticException _) {
            return Optional.empty();
        }
    }

    static Optional<URI> nextLink(String header) {
        Matcher matcher = LINK_NEXT.matcher(header);
        return matcher.find() ? Optional.of(URI.create(matcher.group(1))) : Optional.empty();
    }

    @Override
    public void close() {
        handler.close();
    }
}
