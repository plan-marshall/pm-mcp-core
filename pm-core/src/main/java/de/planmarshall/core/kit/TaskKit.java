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
import java.util.stream.Stream;
import lombok.Builder;

/**
 * The kit of one task (PM-SKILL-6): what the server selected for it from the plan's bound set, and why. The
 * worker-protocol skills every task requires are no items and not named here.
 *
 * @param deliverable the id of the task's deliverable
 * @param taskId      the task's id
 * @param labels      the closed labels the items were matched against; none for a verification
 * @param skills      the skills, general first and specific last, a refining one after the one it refines
 * @param tools       the tools, in the order of their servers and by upstream name
 * @since 0.1
 */
@Builder
public record TaskKit(String deliverable, String taskId, TaskLabels labels, List<SelectedSkill> skills,
List<SelectedTool> tools) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public TaskKit {
        Objects.requireNonNull(deliverable, "deliverable");
        Objects.requireNonNull(taskId, "taskId");
        Objects.requireNonNull(labels, "labels");
        skills = List.copyOf(Objects.requireNonNull(skills, "skills"));
        tools = List.copyOf(Objects.requireNonNull(tools, "tools"));
    }

    /** @return the {@code skills[]} of the task record: the URIs of the skills in order, references among them */
    public List<String> skillUris() {
        return skills.stream().map(selected -> selected.skill().uri()).toList();
    }

    /** @return the URIs of the skills of which the task gets the section index only */
    public List<String> referenceUris() {
        return skills.stream().map(SelectedSkill::skill).filter(BoundSkill::reference).map(BoundSkill::uri).toList();
    }

    /** @return the {@code tools[]} of the task record: the upstream names of the tools */
    public List<String> toolNames() {
        return tools.stream().map(SelectedTool::id).toList();
    }

    /** @return every skill and tool with its explanation, the skills first */
    public List<KitSelection> selections() {
        return Stream.<KitSelection>concat(skills.stream(), tools.stream()).toList();
    }

    /** @return the bytes the kit counts against the task kit bound */
    public long countedBytes() {
        return selections().stream().mapToLong(KitSelection::countedBytes).sum();
    }
}
