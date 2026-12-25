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

/**
 * One selected skill or tool of a task's kit with its explanation (PM-SKILL-6), the data of
 * {@code kit explain --task}.
 *
 * @since 0.1
 */
public sealed interface KitSelection permits SelectedSkill, SelectedTool {

    /** @return the id of the skill's item, or the upstream name of the tool */
    String id();

    /** @return the bytes the selection counts against the task kit bound */
    long countedBytes();

    /** @return the labels that matched, by axis; empty on an axis the item names no label of */
    List<LabelMatch> matches();
}
