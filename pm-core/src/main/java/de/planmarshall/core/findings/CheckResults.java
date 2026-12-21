/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The neutral value of CI check results a CI evidence gathering job hands into the workflow engine (Workflow DSL
 * Specification § Remediation Policy Units; Operator decision H1 of 2026-12-11): the job of the assembly fills it from
 * the provider read, so {@code pm-workflow} names no provider type.
 *
 * @param headSha the head commit the checks ran on
 * @param source  the provider or surface the checks were read from, for example a CI provider name
 * @param checks  the check runs of the head, in provider order
 * @since 0.1
 */
@Builder
public record CheckResults(String headSha, String source, List<CheckResult> checks) {

    /**
     * @throws NullPointerException     if a component or a check is {@code null}
     * @throws IllegalArgumentException if the head or source is blank
     */
    public CheckResults {
        Objects.requireNonNull(headSha, "headSha");
        Objects.requireNonNull(source, "source");
        checks = List.copyOf(Objects.requireNonNull(checks, "checks"));
        if (headSha.isBlank()) {
            throw new IllegalArgumentException("headSha must not be blank");
        }
        if (source.isBlank()) {
            throw new IllegalArgumentException("source must not be blank");
        }
    }

    /**
     * One check run of the head.
     *
     * @param name       the check name
     * @param status     the closed status of the check
     * @param kind       the failure kind when the check failed ({@code compile}, {@code test}, {@code lint},
     *                   {@code policy} or {@code unknown}); {@code null} when the check passed or was not parsed
     * @param message    the failure message, one bounded line; {@code null} when the check carries none
     * @param excerptUri the URI of a bounded log excerpt, or {@code null}
     * @since 0.1
     */
    @Builder
    public record CheckResult(String name, Status status, @Nullable String kind, @Nullable String message,
    @Nullable String excerptUri) {

        /** The closed failure kinds of a CI check. */
        private static final Set<String> KINDS = Set.of("compile", "test", "lint", "policy", "unknown");

        /**
         * @throws NullPointerException     if the name or status is {@code null}
         * @throws IllegalArgumentException if the name is blank, a present kind lies outside the closed CI failure kinds
         *                                  ({@code compile}, {@code test}, {@code lint}, {@code policy}, {@code unknown})
         *                                  or a present message or excerpt URI is blank
         */
        public CheckResult {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(status, "status");
            if (name.isBlank()) {
                throw new IllegalArgumentException("name must not be blank");
            }
            if (kind != null && !KINDS.contains(kind)) {
                throw new IllegalArgumentException("kind must be one of " + KINDS + ": " + kind);
            }
            if (message != null && message.isBlank()) {
                throw new IllegalArgumentException("message must not be blank when present");
            }
            if (excerptUri != null && excerptUri.isBlank()) {
                throw new IllegalArgumentException("excerptUri must not be blank when present");
            }
        }
    }

    /**
     * The closed check status the provider read is mapped to.
     *
     * @since 0.1
     */
    public enum Status {
        /** The check passed. */
        SUCCESS("success"),
        /** The check failed. */
        FAILURE("failure"),
        /** The check exceeded its time budget; a no-verdict fate. */
        TIMED_OUT("timed_out"),
        /** The check was cancelled. */
        CANCELLED("cancelled"),
        /** The check has not settled. */
        PENDING("pending"),
        /** The check was skipped. */
        SKIPPED("skipped");

        private final String wireName;

        Status(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the status */
        public String wireName() {
            return wireName;
        }
    }
}
