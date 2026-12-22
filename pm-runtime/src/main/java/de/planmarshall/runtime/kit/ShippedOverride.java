/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ProjectKit;

/**
 * The operator's decision about one item of the release, the only thing the registry's file records of it
 * (PM-SKILL-6): the item is switched off, or replaced by a registered one.
 *
 * @param id          the shipped item's id
 * @param replacement the id of the registered item that takes its place, or {@code null} where it is switched off
 * @since 0.1
 */
public record ShippedOverride(String id, @Nullable String replacement) {

    private static final Pattern ITEM_ID = Pattern.compile(ProjectKit.ITEM_ID_PATTERN);

    /**
     * @throws NullPointerException if the id is {@code null}
     * @throws KitRefusal           if an id is outside its grammar or the item replaces itself
     */
    public ShippedOverride {
        if (!ITEM_ID.matcher(Objects.requireNonNull(id, "id")).matches()
                || replacement != null && !ITEM_ID.matcher(replacement).matches()) {
            throw KitRefusal.item("an id of the shipped entry is outside its grammar");
        }
        if (id.equals(replacement)) {
            throw KitRefusal.item("a shipped item cannot replace itself");
        }
    }

    /**
     * @param id the shipped item's id
     * @return the decision to switch the item off
     */
    public static ShippedOverride switchedOff(String id) {
        return new ShippedOverride(id, null);
    }

    /**
     * @param id          the shipped item's id
     * @param replacement the id of the registered item that takes its place
     * @return the decision to replace the item
     */
    public static ShippedOverride replacedBy(String id, String replacement) {
        return new ShippedOverride(id, Objects.requireNonNull(replacement, "replacement"));
    }

    /** @return the id of the item that takes its place; empty where the item is switched off */
    public Optional<String> replacementValue() {
        return Optional.ofNullable(replacement);
    }
}
