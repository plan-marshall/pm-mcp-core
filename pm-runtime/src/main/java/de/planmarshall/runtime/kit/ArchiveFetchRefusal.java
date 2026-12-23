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

import java.util.Objects;

/**
 * The typed refusals of the kit's archive download (Credentials &amp; Enrolment § The Kit's Fetches; Kits § Intake):
 * a digest that differs, a body larger than the size bound, a transfer beyond the time bound, a redirect to a non-HTTPS
 * URL, a failed connection or failed response, and a time bound that bounds nothing.
 *
 * @since 0.1
 */
public enum ArchiveFetchRefusal {

    /** The downloaded bytes' SHA-256 differs from the expected one. */
    DIGEST_MISMATCH("digest_mismatch"),

    /** The body is larger than the size bound. */
    TOO_LARGE("too_large"),

    /** The transfer did not finish inside the time bound. */
    TIMED_OUT("timed_out"),

    /** A redirect pointed to a non-HTTPS URL or exceeded the hop bound. */
    REDIRECT_REFUSED("redirect_refused"),

    /**
     * The source could not be reached or answered with an unsuccessful status, the credential store failed for the
     * source's origin, or the archive's name in the destination directory is taken.
     */
    UNREACHABLE("unreachable"),

    /** The time bound is larger than the largest one a download accepts, so it bounds nothing. */
    TIME_BOUND_INVALID("time_bound_invalid");

    private final String code;

    ArchiveFetchRefusal(String code) {
        this.code = Objects.requireNonNull(code, "code");
    }

    /**
     * @return the refusal code the intake reports
     */
    public String code() {
        return code;
    }
}
