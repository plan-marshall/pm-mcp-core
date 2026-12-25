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
 * A label the role {@code outline} adds to a deliverable (PM-SKILL-6): a concern, or a technology the deliverable
 * introduces. The model never sets an ecosystem or an activity, so no value of those axes exists.
 *
 * @param axis   {@link KitAxis#CONCERN} or {@link KitAxis#TECHNOLOGY}
 * @param label  the label, one of the {@link LabelChoices} of the deliverable's module
 * @param reason the short reason the role gives
 * @since 0.1
 */
public record AddedLabel(KitAxis axis, String label, String reason) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the axis is not open to the role or the reason is blank
     */
    public AddedLabel {
        Objects.requireNonNull(axis, "axis");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(reason, "reason");
        if (axis != KitAxis.CONCERN && axis != KitAxis.TECHNOLOGY) {
            throw new IllegalArgumentException(
                    "The role 'outline' adds no label of the axis '%s'".formatted(axis.wire()));
        }
        if (reason.isBlank()) {
            throw new IllegalArgumentException("The added label '%s' carries no reason".formatted(label));
        }
    }
}
