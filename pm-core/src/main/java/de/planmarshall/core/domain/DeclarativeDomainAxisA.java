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

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The declarative Axis A of one domain: a validated {@link DomainDescriptor} read through the {@link SkillLoadingAxis}
 * contract.
 * <p>
 * {@link #evaluateApplicability(DiscoveredModuleFacts)} is the {@code when} evaluation the specification states: all
 * predicates of one rule must hold, a module matches the domain when any rule matches, and an empty {@code when}
 * matches every module. The activated profiles and the promoted skills are the union of the matching rules'.
 * {@link #resolveProfile(ActivatableProfile, ApplicabilityMatch)} is the {@code core} merge and the promotion, and
 * {@link #verificationSkills()} is the one universal skill a verification task resolves.
 *
 * @param descriptor the validated descriptor
 * @since 0.1
 */
public record DeclarativeDomainAxisA(DomainDescriptor descriptor) implements SkillLoadingAxis {

    /**
     * @throws NullPointerException if the descriptor is {@code null}
     */
    public DeclarativeDomainAxisA {
        Objects.requireNonNull(descriptor, "descriptor");
    }

    /** @return the domain id of the descriptor */
    public String domainId() {
        return descriptor.domainId();
    }

    /** @return the domain-detection globs of the descriptor */
    public List<String> providesFileGlobs() {
        return descriptor.providesFileGlobs();
    }

    /** @return the skill lists per profile of the descriptor */
    public Map<String, ProfileSkills> skillsByProfile() {
        return descriptor.skillsByProfile();
    }

    /** @return the parent domain of an additive domain; empty for a standalone domain */
    public Optional<String> additiveTo() {
        return descriptor.parentDomain();
    }

    /** @return the descriptor default of the always-on inclusion leg */
    public boolean alwaysOn() {
        return descriptor.alwaysOn();
    }

    /** @return the profiles the descriptor deliberately ships without skills */
    public Set<ActivatableProfile> minimalProfiles() {
        return descriptor.minimalProfiles();
    }

    /** @return the section-level preconditions of the descriptor's vocabulary skills */
    public List<TechniquePrecondition> techniquePreconditions() {
        return descriptor.techniquePreconditions();
    }

    /** @return the domain-specific triage skill; empty where the descriptor declares none */
    public Optional<String> triageSkillUri() {
        return descriptor.triageSkillUri();
    }

    /** @return the architectural fitness gate; empty where the descriptor declares none */
    public Optional<ArchGateDeclaration> archGateDeclaration() {
        return descriptor.archGateDeclaration();
    }

    /** @return the compiled domain verbs the descriptor declares */
    public Set<String> domainVerbs() {
        return descriptor.domainVerbs();
    }

    /**
     * @param moduleFacts the discovered facts of one module
     * @return the match of the descriptor's rules against that module
     */
    public ApplicabilityMatch evaluateApplicability(DiscoveredModuleFacts moduleFacts) {
        Objects.requireNonNull(moduleFacts, "moduleFacts");
        var profiles = EnumSet.noneOf(ActivatableProfile.class);
        var promotions = new LinkedHashSet<String>();
        var rules = new ArrayList<String>();
        for (var rule : descriptor.applicabilityRules()) {
            if (rule.when().matches(moduleFacts)) {
                profiles.addAll(rule.activateProfiles());
                promotions.addAll(rule.promoteOptionalSkillsToDefault());
                rules.add(rule.ruleId());
            }
        }
        return ApplicabilityMatch.of(List.copyOf(rules), profiles, promotions);
    }

    /**
     * @param profile the activatable profile
     * @param match   the applicability match of the module
     * @return the {@code core} lists prepended to the profile's, with the match's promotions applied
     */
    public ProfileSkills resolveProfile(ActivatableProfile profile, ApplicabilityMatch match) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(match, "match");
        var declared = descriptor.profileSkills(profile).orElse(ProfileSkills.empty());
        return ProfileSkills.merge(descriptor.coreSkills().orElse(ProfileSkills.empty()), declared)
                .promote(match.promotedSkills());
    }

    /** @return the universal core skill a verification task resolves */
    public ProfileSkills verificationSkills() {
        return new ProfileSkills(List.of(VERIFICATION_SKILL_URI), List.of());
    }
}
