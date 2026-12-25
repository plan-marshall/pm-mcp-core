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

/**
 * One item of the set a plan bound at its start (PM-SKILL-6), with what the selection and the bound need of its content.
 * The content is measured by the caller; nothing here reads a file.
 *
 * @since 0.1
 */
public sealed interface BoundItem permits BoundSkill, BoundServer {

    /** @return the item with its labels, its {@code provides} and its {@code refines} */
    KitItem item();

    /** @return the digest of the item's content, as the plan recorded it */
    String digest();
}
