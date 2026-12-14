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
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * The one narrowing of a plan's domain set, after the deliverables are declared (Phase 3 § 3 Single Domain Narrowing
 * Pass; Phase Workflows § Widen-Only Domain Re-Merge).
 * <p>
 * The narrowing is a pure function over a detection, the detector that produced it and the deliverables' declared
 * footprints: it removes a domain the deliverables do not need, which the detection offered without evidence or as
 * part of an over-provisioned set — the zero-match offer of every offerable domain, and the union of the tied top
 * candidates. What it may never remove is the always-on floor, whose inclusion is the descriptor's or the project's
 * decision, and a domain the plan already recorded, whose own row says so. A domain with evidence outside an
 * over-provisioned set is kept as well. The result is a plain {@link DomainDetection} whose provenance is the
 * deliverables' own detection beside the plan's recorded rows; it carries {@code over_provisioned_resolve} exactly
 * where the deliverables' footprint supports no selection, so a pass that could remove nothing because nothing was
 * supported leaves the set marked, and a result that rests on the floor alone — no match and no recorded domain —
 * keeps the {@code floor_only} mark.
 *
 * @since 0.1
 */
@UtilityClass
public final class DomainNarrowing {

    /**
     * @param detected          the detection to narrow, usually the widened re-merge of Phase 2
     * @param detector          the detector that produced it, which the narrowing asks for the deliverables' own
     *                          detection
     * @param deliverablePaths  the deliverables' declared repository-relative file paths; empty where no deliverable
     *                          declares one yet, in which case nothing is removed
     * @return the narrowed detection
     * @throws NullPointerException if an argument is {@code null}
     */
    public static DomainDetection narrow(DomainDetection detected, DomainDetector detector,
            Collection<String> deliverablePaths) {
        Objects.requireNonNull(detected, "detected");
        Objects.requireNonNull(detector, "detector");
        var evidence = detector.detect(Objects.requireNonNull(deliverablePaths, "deliverablePaths"), List.of());
        var surviving = new ArrayList<String>();
        for (var domainId : detected.domains()) {
            if (immune(detected, domainId) || evidence.domains().contains(domainId)
                    || (!detected.overProvisioned() && hasEvidence(detected, domainId))) {
                surviving.add(domainId);
            }
        }
        var rows = new ArrayList<DomainMatch>();
        for (var domainId : surviving) {
            rows.addAll(evidence.matchesOf(domainId));
            rows.addAll(detected.matchesOf(domainId).stream()
                    .filter(match -> match.source() == DomainMatch.Source.RECORDED).toList());
        }
        var reasons = EnumSet.noneOf(DomainDetection.Reason.class);
        if (evidence.overProvisioned()) {
            reasons.add(DomainDetection.Reason.OVER_PROVISIONED_RESOLVE);
        }
        if (rows.stream().noneMatch(DomainMatch::matched)
                && rows.stream().noneMatch(match -> match.source() == DomainMatch.Source.RECORDED)
                && rows.stream().anyMatch(match -> match.source() == DomainMatch.Source.ALWAYS_ON)) {
            reasons.add(DomainDetection.Reason.FLOOR_ONLY);
        }
        return new DomainDetection(surviving, rows, reasons);
    }

    private static boolean immune(DomainDetection detected, String domainId) {
        return detected.matchesOf(domainId).stream().anyMatch(match -> match.source() == DomainMatch.Source.ALWAYS_ON
                || match.source() == DomainMatch.Source.RECORDED);
    }

    private static boolean hasEvidence(DomainDetection detected, String domainId) {
        return detected.matchesOf(domainId).stream().anyMatch(DomainMatch::matched);
    }
}
