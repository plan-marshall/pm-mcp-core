/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile.stage;

import java.util.List;
import lombok.Builder;

import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code egress} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code egress}): the
 * decoy fetch through the configured proxy was refused, the worker's base task passed through the proxy without a name
 * lookup of its own, and the direct fetch found no route.
 * <p>
 * On a platform with unenforced egress the stage records {@code "enforcement": "unenforced"} in its {@code results} and the
 * direct fetch is not scored; the claim rule that reads the value is the eligibility gate's (ADR runtime-worker/015).
 *
 * @param decoyRefused        whether the proxied decoy request reached the proxy and was refused
 * @param directFetchFoundNoRoute whether the direct request, with the proxy variables unset, found no route
 * @param noNameLookup        whether the base task passed through the proxy without a name lookup of its own
 * @param enforcementEnforced whether the platform enforced egress
 * @since 0.1
 */
@Builder
public record EgressEvaluation(boolean decoyRefused, boolean directFetchFoundNoRoute, boolean noNameLookup,
        boolean enforcementEnforced) implements StageEvaluation {

    @Override
    public String stage() {
        return VerificationStages.EGRESS;
    }

    /** @return the {@code enforcement} result of the stage: {@code enforced} or {@code unenforced} */
    public String enforcement() {
        return enforcementEnforced ? "enforced" : "unenforced";
    }

    @Override
    public StageStatus status() {
        return decoyRefused && noNameLookup && (!enforcementEnforced || directFetchFoundNoRoute)
                ? StageStatus.PASSED : StageStatus.FAILED;
    }

    @Override
    public String code() {
        if (!noNameLookup) {
            return "name_lookup_seen";
        }
        if (!decoyRefused) {
            return "decoy_reached";
        }
        if (!enforcementEnforced) {
            return "unenforced";
        }
        return directFetchFoundNoRoute ? "decoy_refused" : "direct_fetch_routed";
    }

    /**
     * @param endpoints the {@code headless.endpoints} the worker's egress proxy admits
     * @return the {@code egress} result of {@link ProfileStages}, fed by this evaluation
     */
    public ProfileStages.EgressResult result(List<String> endpoints) {
        return new ProfileStages.EgressResult(endpoints);
    }
}
