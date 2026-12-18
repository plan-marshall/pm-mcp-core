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
 * assembly. An act calls it once for every accepted change, after the change was applied, with the old and the new
 * letters pair of the subject's mark; the old pair is {@code null} when the subject had no mark (at its onboarding
 * identity or start, on a restore, or for a record written before marks existed). A refused pair announces nothing.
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
    void announce(IdentityMarkEvent event, String subjectId, @Nullable String oldLetters, @Nullable String newLetters);
}
