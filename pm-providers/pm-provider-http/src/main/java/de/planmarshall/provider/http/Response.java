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

import java.net.URI;
import java.time.Instant;
import java.util.Objects;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The result of one provider request.
 *
 * @param outcome the outcome
 * @param status  the HTTP status, {@code 0} when no response was received
 * @param body    the response body, empty when none
 * @param etag    the {@code ETag} of the response, for the next conditional request; {@code null} when none
 * @param next    the {@code rel="next"} target of the {@code Link} header; {@code null} when none
 * @param resetAt for {@link Outcome#RATE_LIMITED}: the instant from which the request may be re-issued,
 *                {@code null} when the answer names none that can be read; {@code null} otherwise
 * @param detail  the failure detail: the provider's own message where it gave one, otherwise the client's failing
 *                step; no token, credential or request body (a provider message is remote text, to be passed
 *                through the secret redactor where it is emitted; {@code PM-CRED-5})
 * @since 0.1
 */
@Builder
public record Response(Outcome outcome, int status, String body, @Nullable String etag, @Nullable URI next,
@Nullable Instant resetAt, String detail) {

    /** The closed outcome of a request. */
    public enum Outcome {
        /** A 2xx response. */
        OK,
        /** {@code 304 Not Modified} to a conditional request: the cached representation is current. */
        NOT_MODIFIED,
        /** The provider's rate limit applies, until {@code resetAt} where known. Neither a failure nor a timeout. */
        RATE_LIMITED,
        /** A 4xx or 5xx response other than a rate limit. */
        HTTP_ERROR,
        /** The request was refused before sending: target outside the origin, or a refused redirect hop. */
        REFUSED,
        /** No response: I/O failure, timeout or interruption. */
        TRANSPORT_FAILED
    }

    /**
     * @param outcome the outcome
     * @param status  the status
     * @param body    the body
     * @param etag    the etag
     * @param next    the next link
     * @param resetAt the reset instant
     * @param detail  the detail
     */
    public Response {
        Objects.requireNonNull(outcome, "outcome");
        body = body == null ? "" : body;
        detail = detail == null ? "" : detail;
    }

    static Response failure(Outcome outcome, String detail) {
        return new Response(outcome, 0, "", null, null, null, detail);
    }

    /**
     * @return whether the outcome is {@link Outcome#OK}
     */
    public boolean isOk() {
        return outcome == Outcome.OK;
    }
}
