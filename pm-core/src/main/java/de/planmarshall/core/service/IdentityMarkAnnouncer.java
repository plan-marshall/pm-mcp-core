/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

import org.jspecify.annotations.Nullable;

/**
 * The port that announces a changed identity mark to the open event streams of the subject, implemented by the
 * assembly. An act calls it once for every accepted change with the old and the new letters pair of the subject's
 * mark; the old pair is {@code null} when the subject had no mark (at its onboarding identity or start, on a restore,
 * or for a record written before marks existed). A refused pair announces nothing.
 * <p>
 * For the project mark acts and the epic start the call reports the accepted decision before the caller writes the
 * record; the assembly's implementation must buffer it and deliver it to the streams only after the owning write
 * succeeds and must not throw, so an unapplied change is never announced. The epic settings act has already written
 * its machine-side record under the lock when it calls the port.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface IdentityMarkAnnouncer {

    /**
     * @param event     the event to announce
     * @param subjectId the id of the project or the epic whose mark changed
     * @param oldLetters the letters pair before the change; {@code null} when the subject carried no mark
     * @param newLetters the letters pair after the change
     */
    void announce(IdentityMarkEvent event, String subjectId, @Nullable String oldLetters, String newLetters);
}
