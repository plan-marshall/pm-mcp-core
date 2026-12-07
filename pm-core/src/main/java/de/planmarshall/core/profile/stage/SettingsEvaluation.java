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

import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code settings} evaluated (PM-CLIENT-5, Harness Profiles § Inline Settings; PM-WATCH-CLIENT-17): whether a
 * key of {@code headless.inline_settings} — or a harness switch of {@code headless.env} that sets the same mechanism —
 * has its effect, checked against a matched control without the setting.
 * <p>
 * A harness reads its configuration leniently, so a check of acceptance passes while the worker runs with the harness's
 * default. The stage therefore measures the effect, and a key the harness accepts without applying fails the stage and
 * names the key; the matched control states that the harness's own default differs, which is what makes the measured
 * effect the key's and not the harness's.
 * <p>
 * Only the effect and the control are what the worker alone can say: the runtime cannot measure whether a mechanism the
 * key bounds appeared, nor whether the harness's default differs without it, so those two values are the worker's
 * report and nothing beside it can replace them. The timeout the key bounds is different: it is measured by the runtime,
 * and the stage passes only on that measure. A key whose effect and control pass but whose runtime-measured timeout is
 * absent fails with {@code timeout_not_measured}; the effect and control checks name their own codes first, so a key
 * that fails them reports that failure instead. A timeout that is zero, negative or above the job's budget is not a
 * measure. The declaration of whether a key bounds a timeout comes from the profile's settings row,
 * never from the block — the operator decided on 2026-12-06 that a key always needs a measured timeout until the
 * specification says otherwise (PLAN-V2-270 D1).
 *
 * @param key                 the key or harness switch the stage tested
 * @param effectObserved      whether the mechanism the key bounds appeared under the setting
 * @param controlShowsDefault whether the same check without the setting showed the harness's default
 * @param timeoutMillis       the timeout the runtime measured in the provider's stream; {@code null} when it measured
 *                            none
 * @since 0.1
 */
@Builder
public record SettingsEvaluation(String key, boolean effectObserved, boolean controlShowsDefault,
@Nullable Long timeoutMillis) implements StageEvaluation {

    /**
     * @throws NullPointerException     if the key is {@code null}
     * @throws IllegalArgumentException if the key is not a bounded name
     */
    public SettingsEvaluation {
        Observations.token(key, "key", Observations.MAX_NAME);
    }

    @Override
    public String stage() {
        return VerificationStages.SETTINGS;
    }

    @Override
    public StageStatus status() {
        return effectObserved && controlShowsDefault && measuredTimeout() ? StageStatus.PASSED : StageStatus.FAILED;
    }

    @Override
    public String code() {
        if (!effectObserved) {
            return "key_accepted_without_effect";
        }
        if (!controlShowsDefault) {
            return "control_without_default";
        }
        return measuredTimeout() ? "key_effect_observed" : "timeout_not_measured";
    }

    /** @return whether the timeout is a measure: present and a positive count of milliseconds */
    private boolean measuredTimeout() {
        return timeoutMillis != null && timeoutMillis > 0;
    }

    /** @return the key or switch the stage tested, which a failed stage names */
    public String namesKey() {
        return key;
    }
}
