/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What one Axis-C resolver answers (Domain Extensions § Sealed Java Interfaces for Axes A–D; § Edge Derivation Merge,
 * rule 8).
 * <p>
 * The result is the resolver's own report, not a verdict: its {@link #status()} states whether it ran, its
 * {@link #nonRunReason()} why it did not, {@link #diagnosticMessage()} what it observed, {@link #edges()} the
 * candidates it derived and {@link #notes()} the claims it suppressed itself. The merge keeps those notes and appends
 * its own {@code merge: } notes, so a suppression of the resolver is always distinguishable from a drop of the merge.
 * <p>
 * A non-{@link ResolverStatus#RAN} result carries zero edges by contract; the merge enforces that reading rather than
 * this record, because a producer that fills both is reported and its edges are not merged.
 *
 * @param resolverId        the stable resolver id the result belongs to
 * @param status            the outcome of the invocation
 * @param nonRunReason      why the resolver did not run; {@link NonRunReason#NONE} when it ran
 * @param diagnosticMessage what the resolver observed; {@code null} where it states nothing
 * @param edges             the candidate edges the resolver derived
 * @param notes             the resolver's own suppression notes
 * @since 0.1
 */
@Builder
public record ResolverExecutionResult(String resolverId, ResolverStatus status, NonRunReason nonRunReason,
@Nullable String diagnosticMessage, List<RawEdge> edges, List<String> notes) {

    /**
     * @throws NullPointerException     if the resolver id, the status, the non-run reason, the edges or the notes are
     *                                  {@code null}
     * @throws IllegalArgumentException if the status and the non-run reason do not cohere: {@code RAN} and
     *                                  {@code ERROR} require {@code NONE}, {@code NOT_DISPATCHED} requires
     *                                  {@code DISABLED}, and {@code NOT_RUN} requires {@code ABSENT},
     *                                  {@code FAILED_TO_START}, {@code TIMEOUT} or {@code UNSUPPORTED}
     */
    public ResolverExecutionResult {
        Objects.requireNonNull(resolverId, "resolverId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(nonRunReason, "nonRunReason");
        if (!coherent(status, nonRunReason)) {
            throw new IllegalArgumentException("The resolver status " + status + " and the non-run reason "
                    + nonRunReason + " do not cohere");
        }
        edges = List.copyOf(Objects.requireNonNull(edges, "edges"));
        notes = List.copyOf(Objects.requireNonNull(notes, "notes"));
    }

    private static boolean coherent(ResolverStatus status, NonRunReason reason) {
        return switch (status) {
            case RAN, ERROR -> reason == NonRunReason.NONE;
            case NOT_DISPATCHED -> reason == NonRunReason.DISABLED;
            case NOT_RUN -> reason != NonRunReason.NONE && reason != NonRunReason.DISABLED;
        };
    }

    /**
     * @param resolverId the stable resolver id
     * @param edges      the candidate edges of a resolver that ran
     * @return the result of a resolver that ran, without a diagnostic or a note
     */
    public static ResolverExecutionResult ran(String resolverId, List<RawEdge> edges) {
        return new ResolverExecutionResult(resolverId, ResolverStatus.RAN, NonRunReason.NONE, null, edges, List.of());
    }

    /**
     * @param resolverId the stable resolver id
     * @param reason     why the resolver did not run
     * @param message    what the resolver observed instead; {@code null} where it states nothing
     * @return the explicit non-run report, which carries no edge
     */
    public static ResolverExecutionResult notRun(String resolverId, NonRunReason reason, @Nullable String message) {
        return new ResolverExecutionResult(resolverId, ResolverStatus.NOT_RUN, reason, message, List.of(), List.of());
    }
}
