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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * The domain set a detection offers, with the provenance of every leg the detection evaluated (Phase Workflows §
 * Widen-Only Domain Re-Merge).
 * <p>
 * The record answers three questions at once, and keeps them apart: {@link #domains()} is the offered set in domain-id
 * order; {@link #matches()} is one {@link DomainMatch} per leg the detection evaluated, ordered by domain id and leg, so
 * an offered domain's {@code glob} row carries the {@code 0} of a leg that matched nothing rather than disappearing; and
 * {@link #reasons()} names why the set is the one it is. A set that the footprint does not support carries
 * {@link Reason#OVER_PROVISIONED_RESOLVE} — every offerable domain for a zero-match footprint, and the tied top
 * candidates for an ambiguous one — so a caller never reads it as a selection. A set that rests on the floor alone
 * carries {@link Reason#FLOOR_ONLY}, so a zero-match result is never rendered as a confident single-domain answer.
 */
public record DomainDetection(List<String> domains, List<DomainMatch> matches, Set<DomainDetection.Reason> reasons) {

    /** Why a detection offers the set it offers. The set is closed. */
    public enum Reason {

        /** The set is a temporary over-provisioning that the one narrowing after the deliverables resolves. */
        OVER_PROVISIONED_RESOLVE("over_provisioned_resolve"),
        /** The set rests on the always-on floor alone and no leg matched. */
        FLOOR_ONLY("floor_only");

        private final String wire;

        Reason(String wire) {
            this.wire = wire;
        }

        /** @return the reason as the specification and a representation spell it */
        public String wire() {
            return wire;
        }
    }

    private static final Comparator<DomainMatch> ROWS = Comparator.comparing(DomainMatch::domainId)
            .thenComparing(match -> match.source().ordinal());

    /**
     * @throws NullPointerException     if a member is {@code null}
     * @throws IllegalArgumentException if a domain id is blank or occurs twice, or a match names a domain the detection
     *                                  does not offer
     */
    public DomainDetection {
        var declaredDomains = List.copyOf(Objects.requireNonNull(domains, "domains"));
        var offered = new HashSet<String>();
        for (var domainId : declaredDomains) {
            if (Objects.requireNonNull(domainId, "domainId").isBlank()) {
                throw new IllegalArgumentException("A detection names its domains");
            }
            if (!offered.add(domainId)) {
                throw new IllegalArgumentException("The domain occurs twice in the detection: " + domainId);
            }
        }
        domains = List.copyOf(new TreeSet<>(declaredDomains));
        matches = List.copyOf(Objects.requireNonNull(matches, "matches")).stream().sorted(ROWS).toList();
        for (var match : matches) {
            if (!offered.contains(match.domainId())) {
                throw new IllegalArgumentException("The match names a domain the detection does not offer: "
                        + match.domainId());
            }
        }
        var declared = Objects.requireNonNull(reasons, "reasons");
        reasons = declared.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(declared));
    }

    /** @return whether the set is a temporary over-provisioning */
    public boolean overProvisioned() {
        return reasons.contains(Reason.OVER_PROVISIONED_RESOLVE);
    }

    /** @return whether the set rests on the always-on floor alone */
    public boolean floorOnly() {
        return reasons.contains(Reason.FLOOR_ONLY);
    }

    /**
     * @param domainId the domain id
     * @return the legs the domain contributed, ordered by leg; empty where the domain is offered with no leg
     */
    public List<DomainMatch> matchesOf(String domainId) {
        return matches.stream().filter(match -> match.domainId().equals(domainId)).toList();
    }

    /**
     * Unions the detection with the domains the plan already recorded, which the phase may widen but never narrow (the
     * monotonic widening invariant of Phase Workflows § Widen-Only Domain Re-Merge). A recorded domain carries a
     * {@link DomainMatch.Source#RECORDED} row beside the legs it contributed, and a single one where no leg produced it,
     * so a later narrowing always knows that the plan, and not a footprint, holds the domain.
     *
     * @param recordedDomains the domains the plan has recorded
     * @return the widened detection; {@link Reason#OVER_PROVISIONED_RESOLVE} is kept, because a union makes no set less
     *         over-provisioned, while {@link Reason#FLOOR_ONLY} is dropped where a recorded domain joins, because the set
     *         no longer rests on the floor alone
     * @throws NullPointerException     if the collection or a domain id is {@code null}
     * @throws IllegalArgumentException if a recorded domain id is blank
     */
    public DomainDetection widenedWith(Collection<String> recordedDomains) {
        var union = new TreeSet<>(domains);
        var rows = new ArrayList<>(matches);
        for (var domainId : new TreeSet<>(Objects.requireNonNull(recordedDomains, "recordedDomains"))) {
            if (Objects.requireNonNull(domainId, "domainId").isBlank()) {
                throw new IllegalArgumentException("A recorded domain names its id");
            }
            union.add(domainId);
            if (matchesOf(domainId).stream().noneMatch(match -> match.source() == DomainMatch.Source.RECORDED)) {
                rows.add(new DomainMatch(domainId, DomainMatch.Source.RECORDED, 0));
            }
        }
        var widenedReasons = EnumSet.noneOf(Reason.class);
        widenedReasons.addAll(reasons);
        if (rows.stream().anyMatch(match -> match.source() == DomainMatch.Source.RECORDED)) {
            widenedReasons.remove(Reason.FLOOR_ONLY);
        }
        return new DomainDetection(List.copyOf(union), rows, widenedReasons);
    }
}
