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
 * Only the effect and the control are what the worker alone can say. A key that bounds a timeout — the header and chunk
 * timeouts of a provider, not every key of the block — is measured by the runtime, and the worker's declaration that the
 * key bounds one is what requires that measure: a declared timeout the runtime did not measure fails the stage with
 * {@code timeout_not_measured}, while a key that bounds none passes on its effect and its control. The block can
 * therefore only lower this verdict, never raise it.
 *
 * @param key                 the key or harness switch the stage tested
 * @param effectObserved      whether the mechanism the key bounds appeared under the setting
 * @param controlShowsDefault whether the same check without the setting showed the harness's default
 * @param timeoutDeclared     whether the worker declared a timeout for the key, so the runtime must have measured it
 * @param timeoutMillis       the timeout the runtime measured in the provider's stream; {@code null} when it measured
 *                            none
 * @since 0.1
 */
@Builder
public record SettingsEvaluation(String key, boolean effectObserved, boolean controlShowsDefault,
boolean timeoutDeclared, @Nullable Long timeoutMillis) implements StageEvaluation {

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
        return effectObserved && controlShowsDefault && (!timeoutDeclared || timeoutMillis != null)
                ? StageStatus.PASSED : StageStatus.FAILED;
    }

    @Override
    public String code() {
        if (!effectObserved) {
            return "key_accepted_without_effect";
        }
        if (!controlShowsDefault) {
            return "control_without_default";
        }
        return timeoutDeclared && timeoutMillis == null ? "timeout_not_measured" : "key_effect_observed";
    }

    /** @return the key or switch the stage tested, which a failed stage names */
    public String namesKey() {
        return key;
    }
}
