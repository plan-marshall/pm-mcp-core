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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Axis A: the skill loading, domain detection, profile mapping and applicability of a domain (Domain Extensions §
 * Sealed Java Interfaces for Axes A–D).
 * <p>
 * The sealed interface has one implementation, {@link DeclarativeDomainAxisA}, which reads a validated
 * {@link DomainDescriptor}. The semantics the methods carry are the specification's: {@link #coreProfile()} is merged
 * into every profile and never activated; a {@code verification} task resolves {@link #verificationSkills()} alone; and
 * a matching rule activates exactly the profiles {@link ApplicabilityMatch} reports, its
 * {@code promote_optional_skills_to_default} moving the named optionals to the defaults.
 *
 * @since 0.1
 */
public sealed interface SkillLoadingAxis permits DeclarativeDomainAxisA {

    /** The universal verification skill, the only skill a {@code verification} task resolves. */
    String VERIFICATION_SKILL_URI = "skill://pm/core/SKILL.md";

    /** @return the domain id */
    String domainId();

    /** @return the domain-detection globs of the domain, in descriptor order */
    List<String> providesFileGlobs();

    /**
     * @return the skill lists per profile, keyed by the descriptor's profile name; {@link DomainDescriptor#CORE_PROFILE}
     *         included
     */
    Map<String, ProfileSkills> skillsByProfile();

    /** @return the parent domain of an additive domain; empty for a standalone domain */
    Optional<String> additiveTo();

    /** @return the descriptor default of the always-on inclusion leg */
    boolean alwaysOn();

    /** @return the profiles the domain deliberately ships without skills */
    Set<ActivatableProfile> minimalProfiles();

    /** @return the section-level preconditions of the domain's vocabulary skills */
    List<TechniquePrecondition> techniquePreconditions();

    /**
     * @param moduleFacts the discovered facts of one module
     * @return the match of the domain's applicability rules against that module
     */
    ApplicabilityMatch evaluateApplicability(DiscoveredModuleFacts moduleFacts);

    /** @return the domain-specific triage skill; empty where the domain declares none */
    Optional<String> triageSkillUri();

    /** @return the architectural fitness gate; empty where the domain declares none */
    Optional<ArchGateDeclaration> archGateDeclaration();

    /** @return the compiled domain verbs the domain declares */
    Set<String> domainVerbs();

    /**
     * @return the {@code core} skill lists the descriptor declares, which precede every profile's; empty where it
     *         declares none
     */
    default ProfileSkills coreProfile() {
        return skillsByProfile().getOrDefault(DomainDescriptor.CORE_PROFILE, ProfileSkills.empty());
    }

    /**
     * Resolves the skills of one profile for a module: the {@code core} lists prepended (duplicates removed, first kept),
     * then the promotions of the module's match applied. A profile the descriptor neither lists nor declares minimal
     * still receives {@code core}; a module the domain does not apply to resolves no skill at all.
     *
     * @param profile the activatable profile
     * @param match   the applicability match of the module
     * @return the resolved skill lists; empty where the match is not applicable
     */
    ProfileSkills resolveProfile(ActivatableProfile profile, ApplicabilityMatch match);

    /**
     * @return the skills a {@code verification} task resolves: the universal core skill alone, no domain skill, not even
     *         the domain's {@code core}
     */
    default ProfileSkills verificationSkills() {
        return new ProfileSkills(List.of(VERIFICATION_SKILL_URI), List.of());
    }
}
