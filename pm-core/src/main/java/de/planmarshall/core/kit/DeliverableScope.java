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

import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;

import de.planmarshall.core.architecture.PathAttributionMerge;

/**
 * What the labels of one deliverable are derived from (PM-SKILL-6). The paths are repository-relative; they are held in
 * the spelling of {@link PathAttributionMerge#normalizeSpelling(String)} and sorted, so the order the outline lists them
 * in changes nothing.
 *
 * @param deliverable  the deliverable's id
 * @param module       the kit facts of the deliverable's module record
 * @param buildFiles   the build files of the module, such as its {@code pom.xml}
 * @param changedFiles the affected files the deliverable changes; a file it only reads is none of them
 * @since 0.1
 */
@Builder
public record DeliverableScope(String deliverable, ModuleKit module, Set<String> buildFiles,
Set<String> changedFiles) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public DeliverableScope {
        Objects.requireNonNull(deliverable, "deliverable");
        Objects.requireNonNull(module, "module");
        buildFiles = normalized(Objects.requireNonNull(buildFiles, "buildFiles"));
        changedFiles = normalized(Objects.requireNonNull(changedFiles, "changedFiles"));
    }

    private static Set<String> normalized(Collection<String> paths) {
        var normalized = new TreeSet<String>();
        paths.forEach(path -> normalized.add(PathAttributionMerge.normalizeSpelling(path)));
        return Collections.unmodifiableSet(normalized);
    }
}
