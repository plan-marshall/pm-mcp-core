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

import java.util.List;
import java.util.Objects;

/**
 * A skill of a task's kit (PM-SKILL-6).
 *
 * @param skill   the skill; a reference is delivered as its section index only
 * @param matches the labels that matched
 * @since 0.1
 */
public record SelectedSkill(BoundSkill skill, List<LabelMatch> matches) implements KitSelection {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public SelectedSkill {
        Objects.requireNonNull(skill, "skill");
        matches = List.copyOf(Objects.requireNonNull(matches, "matches"));
    }

    @Override
    public String id() {
        return skill.item().id();
    }

    @Override
    public long countedBytes() {
        return skill.countedBytes();
    }
}
