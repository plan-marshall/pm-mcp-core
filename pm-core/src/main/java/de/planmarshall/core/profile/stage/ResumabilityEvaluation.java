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

import java.util.Objects;
import lombok.Builder;

import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code resumability} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code resumability}):
 * what the stage measured of the hold and of the resume, and whether the two refusals the specification asks held.
 * <p>
 * A worker that resumed a missing session by starting a new one and exiting {@code 0} fails the check, because the server
 * could then not tell a lost session from a continued one; a resume of a session older than the chosen limit must fail at
 * once, never hang. The missing-session refusal is required only when the resume was measured; the stale refusal only
 * when the stale form was measured — a stale job that continued the session leaves the stale form not measured
 * ({@code stale_not_measured}) and is not required. The evaluator passes a measured hold alone with
 * {@code hold_continued} because it claims no resume ({@code StageEvaluationsTest.aHoldOnlyMeasurementPasses}); the stage
 * {@code resumability} never measures the hold since PLAN-CL-70, so a hold-only draft run by the stage is {@code FAILED}
 * with {@code form_not_measured}. A draft that declares a resume form passes only on a measured resume — including one
 * whose harness carries no resume arguments — and a draft that declares no form at all is {@code not_run} with
 * {@code not_declared}.
 *
 * @param hold                    what the stage measured of a worker holding its task for the answer
 * @param resume                  what the stage measured of a generation resumed from a stored session
 * @param declared                whether the draft declares any form, the hold or the resume; a draft that declares none
 *                                ran nothing and is {@code not_declared}
 * @param resumeDeclared          whether the draft declares a resume form; the record then passes only on a measured
 *                                resume
 * @param missingSessionRefused   whether a resume of a missing session failed at once; read only when the resume was
 *                                measured
 * @param staleMeasured           whether the stage measured the stale form; {@code false} when the stale job continued
 *                                the session
 * @param staleSessionRefused     whether a resume of a session older than the chosen limit failed at once; read only
 *                                when the stale form was measured
 * @since 0.1
 */
@Builder
public record ResumabilityEvaluation(ProfileStages.FormMeasurement hold, ProfileStages.FormMeasurement resume,
boolean declared, boolean resumeDeclared, boolean missingSessionRefused, boolean staleMeasured,
boolean staleSessionRefused) implements StageEvaluation {

    /**
     * @throws NullPointerException if a measurement is {@code null}
     */
    public ResumabilityEvaluation {
        Objects.requireNonNull(hold, "hold");
        Objects.requireNonNull(resume, "resume");
    }

    /** @return whether the stage ran at least one form */
    public boolean measured() {
        return hold.measured() || resume.measured();
    }

    @Override
    public String stage() {
        return VerificationStages.RESUMABILITY;
    }

    @Override
    public StageStatus status() {
        if (!declared) {
            // A draft that declares neither form declares nothing the stage runs on: it ran no job and settled nothing.
            return StageStatus.NOT_RUN;
        }
        if (!measured()) {
            // A declared form has not settled the stage until the stage measured one: the record may not pass on the
            // declaration alone.
            return StageStatus.FAILED;
        }
        if (resumeDeclared && !resume.measured()) {
            return StageStatus.FAILED;
        }
        if (!resume.measured()) {
            return StageStatus.PASSED;
        }
        return missingSessionRefused && (!staleMeasured || staleSessionRefused) ? StageStatus.PASSED
                : StageStatus.FAILED;
    }

    @Override
    public String code() {
        if (!declared) {
            return "not_declared";
        }
        if (!measured() || resumeDeclared && !resume.measured()) {
            return "form_not_measured";
        }
        if (resume.measured() && !missingSessionRefused) {
            return "resume_of_missing_session_started";
        }
        if (resume.measured() && staleMeasured && !staleSessionRefused) {
            return "resume_did_not_fail";
        }
        if (resume.measured() && !staleMeasured) {
            return "stale_not_measured";
        }
        return hold.measured() ? "hold_continued" : "resume_continued";
    }

    /** @return the {@code resumability} result of {@link ProfileStages}, fed by this evaluation */
    public ProfileStages.ResumabilityResult result() {
        return new ProfileStages.ResumabilityResult(hold, resume);
    }
}
