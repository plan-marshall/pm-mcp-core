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

import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicMark;
import de.planmarshall.core.store.IdentityGlyph;
import de.planmarshall.core.store.ProjectMark;

/**
 * An identity mark as the event of its change carries it: the whole mark in its wire names, so that a
 * change of the colour or of the glyph alone is an event too. What of it a client receives is the wire's own rule.
 *
 * @param letters the letters pair
 * @param colour  the wire name of the colour, for an epic a tone or a hue name
 * @param glyph   the wire name of the glyph; {@code null} where the mark has none, always for an epic
 * @since 0.1
 */
public record AnnouncedMark(String letters, String colour, @Nullable String glyph) {

    /** @throws NullPointerException if the letters or the colour are {@code null} */
    public AnnouncedMark {
        Objects.requireNonNull(letters, "letters");
        Objects.requireNonNull(colour, "colour");
    }

    /**
     * @param mark the mark of a project
     * @return the mark as its event carries it
     */
    public static AnnouncedMark of(ProjectMark mark) {
        return new AnnouncedMark(mark.letters(), mark.colour().wireName(), glyph(mark.glyph()));
    }

    /**
     * @param mark the mark of an epic
     * @return the mark as its event carries it
     */
    public static AnnouncedMark of(EpicMark mark) {
        return new AnnouncedMark(mark.letters(), mark.colour().wireName(), null);
    }

    private static @Nullable String glyph(@Nullable IdentityGlyph glyph) {
        return glyph == null ? null : glyph.wireName();
    }
}
