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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pins the wire names of the two events of a changed identity mark. The literals are the contract: the event of the
 * row {@code project.identity} of {@code doc/specification/state-catalogue/15-project-onboarding.adoc} and the event of
 * the row {@code start-epic.ready} of {@code doc/specification/state-catalogue/09-bootstrap-and-lessons.adoc}.
 */
@DisplayName("Identity mark events")
class IdentityMarkEventTest {

    @Test
    @DisplayName("the events of a changed mark keep their wire names; the literals are the contract")
    void wireNames() {
        assertEquals("project.mark_changed", IdentityMarkEvent.PROJECT_MARK_CHANGED.wireName(),
                "The project event name is the contract");
        assertEquals("epic.mark_changed", IdentityMarkEvent.EPIC_MARK_CHANGED.wireName(),
                "The epic event name is the contract");
    }
}
