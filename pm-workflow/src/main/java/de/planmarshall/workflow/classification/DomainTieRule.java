/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.classification;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import lombok.experimental.UtilityClass;

/**
 * The caller side of the domain tie rule in {@code init.classify} and of the single narrowing pass of Phase 3 (Phase
 * Workflows § Widen-Only Domain Re-Merge, Tie Rule; § Single Domain Narrowing Pass).
 * <p>
 * An ambiguous detection asks no question: {@link #classify} has no path that opens one, and takes the union of the
 * tied top candidates the {@link DomainDetectionPort} hands back as the plan's {@code metadata.domains}. The
 * over-provisioned set is narrowed exactly once: {@link #narrowOnce} calls the port's narrowing unless the plan's
 * {@value #NARROWING_DECISION_POINT} decision-log record exists, whose presence the caller hands in as a value, and
 * returns the content of that record for the caller to append.
 *
 * @since 0.1
 */
@UtilityClass
public class DomainTieRule {

    private static final String DOMAINS_ARGUMENT = "domains";

    /** The decision point of the record that marks the narrowing pass as done. */
    public static final String NARROWING_DECISION_POINT = "outline.domain-narrowing";

    /** The refusal reason of a second narrowing. */
    public static final String ALREADY_NARROWED = "already_narrowed";

    /**
     * The domains {@code init.classify} writes.
     *
     * @param domains the plan's {@code metadata.domains}: the detected set, on a tie the union of the tied candidates
     * @param tied    whether the detection was ambiguous
     * @since 0.1
     */
    public record Classification(List<String> domains, boolean tied) {

        /**
         * @throws NullPointerException if the list or a domain is {@code null}
         */
        public Classification {
            domains = List.copyOf(Objects.requireNonNull(domains, DOMAINS_ARGUMENT));
        }
    }

    /** The outcome of the narrowing pass. */
    public sealed interface Narrowing permits Narrowed, Refused {
    }

    /**
     * The narrowing pass ran: the narrowed set and the content of the {@value DomainTieRule#NARROWING_DECISION_POINT}
     * record.
     *
     * @param domains the narrowed {@code metadata.domains}
     * @param removed the domains the pass removed, the evidence of the decision-log record
     * @since 0.1
     */
    public record Narrowed(List<String> domains, List<String> removed) implements Narrowing {

        /**
         * @throws NullPointerException if a list or a domain is {@code null}
         */
        public Narrowed {
            domains = List.copyOf(Objects.requireNonNull(domains, DOMAINS_ARGUMENT));
            removed = List.copyOf(Objects.requireNonNull(removed, "removed"));
        }
    }

    /**
     * The narrowing pass was refused and the domain set stays as it is.
     *
     * @param reason  {@value DomainTieRule#ALREADY_NARROWED}
     * @param domains the unchanged {@code metadata.domains}
     * @since 0.1
     */
    public record Refused(String reason, List<String> domains) implements Narrowing {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Refused {
            Objects.requireNonNull(reason, "reason");
            domains = List.copyOf(Objects.requireNonNull(domains, DOMAINS_ARGUMENT));
        }
    }

    /**
     * Classifies the plan's domains through the port. A tie is resolved by the port's union and never by a question.
     *
     * @param port      the detection port
     * @param filePaths the file paths the classification reads
     * @return the domains to write as {@code metadata.domains}
     * @throws NullPointerException if an argument or the port's answer is {@code null}
     */
    public static Classification classify(DomainDetectionPort port, List<String> filePaths) {
        Objects.requireNonNull(port, "port");
        Objects.requireNonNull(filePaths, "filePaths");
        var detection = Objects.requireNonNull(port.detect(List.copyOf(filePaths)), "detection");
        return new Classification(detection.domains(), detection.tied());
    }

    /**
     * Runs the single narrowing pass unless the plan's {@value #NARROWING_DECISION_POINT} record exists.
     *
     * @param port             the detection port
     * @param domains          the plan's current {@code metadata.domains}
     * @param declaredFiles    the union of the deliverables' declared {@code Affected files}
     * @param narrowingRecorded whether the plan's decision log holds an {@value #NARROWING_DECISION_POINT} record
     * @return the narrowed set with the removed domains, or the refusal of a second narrowing, which calls no port
     * @throws NullPointerException  if an argument or the port's answer is {@code null}
     * @throws IllegalStateException if the port answers a domain the current set does not hold: a narrowing never
     *                               widens
     */
    public static Narrowing narrowOnce(DomainDetectionPort port, List<String> domains, List<String> declaredFiles,
            boolean narrowingRecorded) {
        Objects.requireNonNull(port, "port");
        Objects.requireNonNull(domains, DOMAINS_ARGUMENT);
        Objects.requireNonNull(declaredFiles, "declaredFiles");
        var current = List.copyOf(domains);
        if (narrowingRecorded) {
            return new Refused(ALREADY_NARROWED, current);
        }
        var narrowed = List.copyOf(Objects.requireNonNull(port.narrow(current, List.copyOf(declaredFiles)),
                "narrowed"));
        if (!current.containsAll(narrowed)) {
            throw new IllegalStateException("The narrowing pass answered a domain the plan does not hold");
        }
        var removed = new ArrayList<>(current);
        removed.removeAll(narrowed);
        return new Narrowed(narrowed, removed);
    }
}
