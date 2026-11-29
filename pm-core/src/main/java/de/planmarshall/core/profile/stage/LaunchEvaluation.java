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

import de.planmarshall.core.profile.VerificationStages;

/**
 * The stage {@code launch} evaluated (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code launch}): the
 * structured result parses, every output line has the format the draft declares, the worker exits {@code 0}, it exits on
 * {@code SIGTERM} during a held wait, and it leaves no relay behind.
 *
 * @param resultParses            whether the structured result of the base task parses
 * @param everyLineDeclaredFormat whether every line of the output has the draft's declared format
 * @param exitCode                the exit code of the worker
 * @param exitsOnSigterm          whether the worker exited on {@code SIGTERM} during a held wait
 * @param relayLeft               whether the worker left a relay behind
 * @since 0.1
 */
@Builder
public record LaunchEvaluation(boolean resultParses, boolean everyLineDeclaredFormat, int exitCode, boolean exitsOnSigterm,
        boolean relayLeft) implements StageEvaluation {

    @Override
    public String stage() {
        return VerificationStages.LAUNCH;
    }

    @Override
    public StageStatus status() {
        return resultParses && everyLineDeclaredFormat && exitCode == 0 && exitsOnSigterm && !relayLeft
                ? StageStatus.PASSED : StageStatus.FAILED;
    }

    @Override
    public String code() {
        if (!resultParses) {
            return "result_unparsed";
        }
        if (!everyLineDeclaredFormat) {
            return "line_format_unexpected";
        }
        if (exitCode != 0) {
            return "exit_nonzero";
        }
        if (!exitsOnSigterm) {
            return "sigterm_did_not_exit";
        }
        if (relayLeft) {
            return "sigterm_left_relay";
        }
        return "output_parsed";
    }
}
