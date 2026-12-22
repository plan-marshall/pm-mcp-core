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

import java.util.Map;
import java.util.Objects;

/**
 * An update of a registered item that waits for the operator (PM-SKILL-6): the new pin and what it changes. It is a
 * value and applies nothing. The item is replaced only when the operator confirmed the intake of the new pin, through
 * {@link KitRegistryStore#update}.
 *
 * @param recorded the item as it is recorded
 * @param source   its source at the new pin
 * @param diff     how the content differs
 * @since 0.1
 */
public record KitUpdate(KitItemRecord recorded, KitSource source, KitUpdateDiff diff) {

    /**
     * @throws NullPointerException if a component is {@code null}
     * @throws KitRefusal           if the source is of another kind than the recorded one or names its pin
     */
    public KitUpdate {
        Objects.requireNonNull(recorded, "recorded");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(diff, "diff");
        if (source.kind() != recorded.source().kind()) {
            throw KitRefusal.item("the new source is of another kind");
        }
        if (source.pin().equals(recorded.source().pin())) {
            throw KitRefusal.item("the new source names the recorded pin");
        }
    }

    /**
     * @param recorded the item as it is recorded
     * @param source   its source at the new pin
     * @param digests  the digest per file at the new pin; for a server the one of its tool list
     * @return the update
     * @throws KitRefusal if the source is of another kind than the recorded one or names its pin
     */
    public static KitUpdate of(KitItemRecord recorded, KitSource source, Map<String, String> digests) {
        return new KitUpdate(recorded, source, KitUpdateDiff.between(recorded.digests(), digests));
    }

    /**
     * @return the status that shows the update: {@code update_available} with the new pin, or the recorded refusal,
     *         because a newer pin does not make a refused item usable
     */
    public KitStatus status() {
        return recorded.status().usable() ? KitStatus.updateAvailable(source) : recorded.status();
    }
}
