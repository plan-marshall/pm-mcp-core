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
 * assembly. An act calls it once for every accepted change with the whole old and new mark of the subject; the old mark
 * is {@code null} when the subject had none (at its onboarding identity or start, or for a record written before marks
 * existed). A refused pair announces nothing.
 * <p>
 * Every act calls it after the owning write of the mark returned, so a write that fails announces nothing and an
 * implementation has nothing to buffer. The epic settings act calls it while it still holds the epic lock: an
 * implementation must not throw and must not take a store lock.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface IdentityMarkAnnouncer {

    /**
     * @param event     the event to announce
     * @param subjectId the id of the project or the epic whose mark changed
     * @param previous  the mark before the change; {@code null} when the subject carried none
     * @param current   the mark after the change
     */
    void announce(IdentityMarkEvent event, String subjectId, @Nullable AnnouncedMark previous, AnnouncedMark current);
}
