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
import java.util.stream.Collectors;

/**
 * The declarative Axis A of one domain: a validated {@link DomainDescriptor} read through the {@link SkillLoadingAxis}
 * contract.
 * <p>
 * {@link #evaluateApplicability(DiscoveredModuleFacts)} is the {@code when} evaluation the specification states: all
 * predicates of one rule must hold, a module matches the domain when any rule matches, and an empty {@code when}
 * matches every module. The activated profiles and the promoted skills are the union of the matching rules'. A rule on
 * a file is answered from the facts handed over, which the stored module record fills only with the paths the crawl
 * keeps; {@link #askedFiles()} names what the evaluating caller looks up in the working tree beforehand.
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
     * @return the module-relative names the {@code file_exists} predicates of this descriptor's own rules ask for,
     *         without those of an additive parent ({@link DomainCatalog#askedFiles()} names them all); empty where no
     *         rule asks for a file
     */
    public Set<String> askedFiles() {
        return descriptor.applicabilityRules().stream().map(rule -> rule.when().fileExists())
                .filter(Objects::nonNull).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Evaluates the rules against the facts as they are given. A {@code file_exists} predicate holds for a path the
     * facts carry and reads no working tree: the caller that evaluates the rules of a deployment looks up
     * {@link #askedFiles()} in the module's directory first and hands over the facts with what it found
     * ({@link DiscoveredModuleFacts#withFiles(Set)}).
     *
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
     * Resolves the skills of one profile for a module: the {@code core} lists prepended (duplicates removed, first kept),
     * then the promotions of the module's match applied. A profile the descriptor neither lists nor declares minimal
     * still receives {@code core}; a module the domain does not apply to resolves nothing at all.
     *
     * @param profile the activatable profile
     * @param match   the applicability match of the module
     * @return the resolved skill lists; empty where the match is not applicable
     */
    public ProfileSkills resolveProfile(ActivatableProfile profile, ApplicabilityMatch match) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(match, "match");
        if (!match.applicable()) {
            return ProfileSkills.empty();
        }
        var declared = descriptor.profileSkills(profile).orElse(ProfileSkills.empty());
        return ProfileSkills.merge(descriptor.coreSkills().orElse(ProfileSkills.empty()), declared)
                .promote(match.promotedSkills());
    }

    /** @return the universal core skill a verification task resolves */
    @Override
    public ProfileSkills verificationSkills() {
        return new ProfileSkills(List.of(VERIFICATION_SKILL_URI), List.of());
    }
}
