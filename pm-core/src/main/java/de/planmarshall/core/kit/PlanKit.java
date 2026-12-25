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

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * What the dry-run of a plan's tasks yields (PM-SKILL-6): the kit of each task, their union, which is the plan's kit, and
 * a finding for each kit above the task kit bound.
 *
 * @param tasks    the kit of each task, in the order of the tasks
 * @param items    the union of the kits, ordered as a kit is
 * @param findings the kits above the bound, in the order of the tasks
 * @since 0.1
 */
public record PlanKit(List<TaskKit> tasks, List<Item> items, List<KitFinding> findings) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public PlanKit {
        tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
        items = List.copyOf(Objects.requireNonNull(items, "items"));
        findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
    }

    /**
     * One item of the plan's kit.
     *
     * @param id     the item's id
     * @param digest the digest of the item's content in the bound set
     * @param tools  for a server the upstream names of the tools a task of the plan gets, sorted; empty for a skill
     * @since 0.1
     */
    public record Item(String id, String digest, Set<String> tools) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Item {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(digest, "digest");
            tools = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(tools, "tools")));
        }
    }
}
