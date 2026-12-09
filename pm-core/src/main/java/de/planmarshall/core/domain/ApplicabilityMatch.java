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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;

/**
 * The result of evaluating a domain's applicability rules against one module (Domain Extensions § Declarative Domain
 * Descriptor Schema, {@code activate_profiles} and {@code promote_optional_skills_to_default}).
 * <p>
 * A module matches the domain when at least one rule matches (OR across rules); {@link #activatedProfiles()} is the
 * union of the profiles the matching rules list and {@link #promotedSkills()} the union of the skills they promote. An
 * unmatched module carries {@link #applicable()} {@code false} and no profile and no promotion, so a caller can never
 * read an activation out of a module the domain does not apply to.
 *
 * @param applicable         whether at least one rule matched
 * @param activatedProfiles  the profiles the matching rules activate
 * @param promotedSkills     the optional skills the matching rules promote to the defaults
 * @param matchedRuleIds     the ids of the rules that matched, in descriptor order
 * @since 0.1
 */
@Builder
public record ApplicabilityMatch(boolean applicable, Set<ActivatableProfile> activatedProfiles,
        Set<String> promotedSkills, List<String> matchedRuleIds) {

    /**
     * @throws NullPointerException if a collection is {@code null}
     */
    public ApplicabilityMatch {
        activatedProfiles = Set.copyOf(Objects.requireNonNull(activatedProfiles, "activatedProfiles"));
        promotedSkills = Set.copyOf(Objects.requireNonNull(promotedSkills, "promotedSkills"));
        matchedRuleIds = List.copyOf(Objects.requireNonNull(matchedRuleIds, "matchedRuleIds"));
    }

    /** @return the match of a module the domain does not apply to */
    public static ApplicabilityMatch none() {
        return new ApplicabilityMatch(false, Set.of(), Set.of(), List.of());
    }

    /**
     * @param ruleIds the rules that matched
     * @param profiles the profiles those rules activate
     * @param promotions the skills those rules promote
     * @return the match of the union of the rules
     */
    public static ApplicabilityMatch of(List<String> ruleIds, Set<ActivatableProfile> profiles, Set<String> promotions) {
        return new ApplicabilityMatch(!ruleIds.isEmpty(), profiles, promotions, ruleIds);
    }

    /**
     * @param other the match of another link of an additive chain
     * @return the union of the two matches; applicable only when both are
     */
    public ApplicabilityMatch and(ApplicabilityMatch other) {
        var rules = new LinkedHashSet<>(matchedRuleIds);
        rules.addAll(other.matchedRuleIds);
        var profiles = new LinkedHashSet<>(activatedProfiles);
        profiles.addAll(other.activatedProfiles);
        var promotions = new LinkedHashSet<>(promotedSkills);
        promotions.addAll(other.promotedSkills);
        return new ApplicabilityMatch(applicable && other.applicable, profiles, promotions, List.copyOf(rules));
    }

    /**
     * @param profile the profile to test
     * @return whether the matching rules activate that profile
     */
    public boolean activates(ActivatableProfile profile) {
        return activatedProfiles.contains(profile);
    }
}
