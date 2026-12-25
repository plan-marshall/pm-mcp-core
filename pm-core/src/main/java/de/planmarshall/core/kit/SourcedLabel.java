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

/**
 * One label with one place it comes from (PM-SKILL-6). A label with two sources is two values.
 *
 * @param axis   the axis of the label
 * @param label  the label
 * @param source where it comes from
 * @since 0.1
 */
public record SourcedLabel(KitAxis axis, String label, LabelSource source) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public SourcedLabel {
        Objects.requireNonNull(axis, "axis");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(source, "source");
    }
}
