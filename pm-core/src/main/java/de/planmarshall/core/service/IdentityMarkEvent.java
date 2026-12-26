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

/**
 * The closed set of the event names a changed identity mark announces (Provenance item 7; deliverable 3(c)): the
 * project's stream carries {@code project.mark_changed} and the epic's {@code epic.mark_changed}, with the subject id
 * and the whole old and new mark ({@link AnnouncedMark}). The event names follow the catalogue's dot-separated naming
 * and are stated in the specification.
 *
 * @since 0.1
 */
public enum IdentityMarkEvent {

    /** A project's mark was set or changed in the onboarding or in the project's settings. */
    PROJECT_MARK_CHANGED("project.mark_changed"),
    /** An epic's mark was set at its start or changed in the epic's settings. */
    EPIC_MARK_CHANGED("epic.mark_changed");

    private final String wireName;

    IdentityMarkEvent(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the event in the event catalogue and in the wire format */
    public String wireName() {
        return wireName;
    }
}
