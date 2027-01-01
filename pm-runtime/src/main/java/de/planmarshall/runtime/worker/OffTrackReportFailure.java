/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

/**
 * An off-track report that threw while the recorder delivered it to {@link WorkerProtocol#offTrack}. The recorder keeps
 * the signal pending, and the end paths tell this failure from a log or journal fault so a failing report never keeps
 * an attempt's end out of the journal.
 *
 * @since 0.1
 */
final class OffTrackReportFailure extends IllegalStateException {

    /**
     * @param message the failure's message
     * @param cause   the protocol's failure
     */
    OffTrackReportFailure(String message, RuntimeException cause) {
        super(message, cause);
    }
}
