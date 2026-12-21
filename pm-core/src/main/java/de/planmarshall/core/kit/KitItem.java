/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One kit item as the selection engine reads it: its plain-name id, its labels, the job it provides and the
 * {@code provides} of the layer above it refines. Items without {@code provides} and a {@code refines} never enter a
 * {@code provides} conflict.
 *
 * @param id       the item id
 * @param labels   the item's labels
 * @param provides the job the item provides, or {@code null} where it names none
 * @param refines  the {@code provides} of the item it refines, or {@code null} where it refines none
 * @since 0.1
 */
@Builder
public record KitItem(String id, ItemLabels labels, @Nullable String provides, @Nullable String refines) {

    /**
     * @throws NullPointerException     if the id or labels are {@code null}
     * @throws IllegalArgumentException if the id is blank
     */
    public KitItem {
        if (Objects.requireNonNull(id, "id").isBlank()) {
            throw new IllegalArgumentException("A kit item names its id");
        }
        Objects.requireNonNull(labels, "labels");
    }

    /** @return the item's layer */
    public KitLayer layer() {
        return labels.layer();
    }

    /** @return the job the item provides; empty where it names none */
    public java.util.Optional<String> providesValue() {
        return java.util.Optional.ofNullable(provides);
    }

    /** @return the {@code provides} the item refines; empty where it refines none */
    public java.util.Optional<String> refinesValue() {
        return java.util.Optional.ofNullable(refines);
    }
}
