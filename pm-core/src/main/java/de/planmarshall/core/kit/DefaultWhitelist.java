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
import java.util.Set;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ProjectKit;

/**
 * The whitelist of a project that records no {@code kit} (PM-SKILL-6; Kits § The Levels, Project): the shipped items
 * whose labels match the ecosystems and technologies the project detects. An item from outside the release is never in
 * it, because the operator has not chosen it.
 * <p>
 * An item is held against two axes only. Its concerns and activities say for which task it is, not for which project.
 *
 * @since 0.1
 */
@UtilityClass
public class DefaultWhitelist {

    /**
     * @param recorded          the project's recorded {@code kit}, or {@code null} where it records none
     * @param detected          what the project detects, from the facts of a current crawl
     * @param shipped           the items of the release that are not switched off or replaced on the machine
     * @param machineEcosystems the machine's ecosystems; {@code general} counts as one of them, named or not
     * @param vocabulary        the vocabulary that gives the technologies their parents
     * @return the operator's choice where there is one, and the default otherwise
     */
    public static ProjectWhitelist of(@Nullable ProjectKit recorded, DetectedKit detected, Collection<KitItem> shipped,
            Set<String> machineEcosystems, KitVocabulary vocabulary) {
        if (recorded != null) {
            return recorded.items().isEmpty() ? new ProjectWhitelist.NoneChosen(recorded)
                    : new ProjectWhitelist.Chosen(recorded);
        }
        var labels = labels(detected, machineEcosystems, vocabulary);
        var kit = ProjectKit.ofItems(shipped.stream().filter(item -> matches(labels, item.labels())).map(KitItem::id)
                .toList());
        return DetectedKit.empty().equals(detected) ? new ProjectWhitelist.UndetectedDefault(kit)
                : new ProjectWhitelist.DetectedDefault(kit);
    }

    /** What the project detects, within the machine as it is now: the machine may have changed since the crawl. */
    private static TaskLabels labels(DetectedKit detected, Set<String> machineEcosystems, KitVocabulary vocabulary) {
        var ecosystems = detected.ecosystems().stream()
                .filter(ecosystem -> machineEcosystems.contains(ecosystem) && vocabulary.ecosystems().contains(ecosystem))
                .collect(Collectors.toSet());
        var technologies = detected.technologies().stream()
                .filter(technology -> vocabulary.canonical(technology).isPresent()).collect(Collectors.toSet());
        return TaskLabels.close(vocabulary, ecosystems, technologies, Set.of(), Set.of());
    }

    private static boolean matches(TaskLabels labels, ItemLabels item) {
        return !item.unlabelled() && labels.matchesOn(KitAxis.ECOSYSTEM, item)
                && labels.matchesOn(KitAxis.TECHNOLOGY, item);
    }
}
