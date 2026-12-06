/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import org.jspecify.annotations.Nullable;

/**
 * One {@code inline_settings} key as the settings task measured it (PM-CLIENT-5, Harness Profiles § Profile
 * Verification, row {@code settings}; PM-WATCH-CLIENT-17): whether the key's effect was observed, whether the matched
 * control without the key showed the provider's default, and the timeout the run measured.
 *
 * @param effectObserved      whether the run observed the key's effect
 * @param controlShowsDefault whether the control run without the key showed the provider's default
 * @param timeoutMillis       the timeout the run measured in milliseconds, or {@code null} when the key bounds none
 * @since 0.1
 */
public record SettingsReading(boolean effectObserved, boolean controlShowsDefault,
@Nullable Long timeoutMillis) {
}
