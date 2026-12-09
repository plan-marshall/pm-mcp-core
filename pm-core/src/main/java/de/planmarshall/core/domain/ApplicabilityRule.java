/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.Objects;
import java.util.Set;
import lombok.Builder;

/**
 * One Axis-A applicability rule (Domain Extensions § Declarative Domain Descriptor Schema, {@code applicability_rules}):
 * the rule's identity, its {@code when} predicates, the profiles a match activates and the optional skills a match
 * promotes to the defaults.
 *
 * @param ruleId                          the rule's identity, unique within the descriptor; the validator refuses a duplicate
 * @param when                            the predicates, all of which must hold
 * @param activateProfiles                the profiles a match activates
 * @param promoteOptionalSkillsToDefault  the optional skills a match moves to the defaults
 * @since 0.1
 */
@Builder
public record ApplicabilityRule(String ruleId, WhenPredicate when, Set<ActivatableProfile> activateProfiles,
Set<String> promoteOptionalSkillsToDefault) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the rule id is blank or no profile is activated
     */
    public ApplicabilityRule {
        Objects.requireNonNull(ruleId, "ruleId");
        if (ruleId.isBlank()) {
            throw new IllegalArgumentException("A rule has an id");
        }
        Objects.requireNonNull(when, "when");
        activateProfiles = Set.copyOf(Objects.requireNonNull(activateProfiles, "activateProfiles"));
        if (activateProfiles.isEmpty()) {
            throw new IllegalArgumentException("A rule activates at least one profile: " + ruleId);
        }
        promoteOptionalSkillsToDefault = Set
                .copyOf(Objects.requireNonNull(promoteOptionalSkillsToDefault, "promoteOptionalSkillsToDefault"));
    }
}
