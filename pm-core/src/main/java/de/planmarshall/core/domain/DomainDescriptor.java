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

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One validated domain descriptor of {@code classpath:/domains/<domain_id>.json} (Domain Extensions § Declarative Domain
 * Descriptor Schema).
 * <p>
 * The record is the closed schema as values: every declared member has its component, and a member the schema does not
 * declare has nowhere to go, which is why the validator refuses it before this type is built. An absent optional
 * member is {@code null} on its component and an {@link Optional} through the accessor that reads it, never a
 * synthetic default: a domain without {@code additive_to} is standalone, a domain without {@code arch_gate} declares
 * no fitness gate, and a domain without {@code triage_skill} falls back to the generic triage vocabulary.
 * <p>
 * {@link #skillsByProfile()} is keyed by the profile as the descriptor spells it, {@link #CORE_PROFILE} included; the
 * activatable entries are the {@link ActivatableProfile} values. {@link #edgeResolvers()} is the declared Axis-C resolver
 * inventory, which the resolvers of a later plan read; {@link #claimPaths()} is read by {@link DeclarativeDomainAxisD}
 * and merged by the path attribution merge of {@code core.architecture}; {@link #domainVerbs()} is carried for the verb
 * plans. The closed schema validates all three here.
 *
 * @param formatVersion          the descriptor format version, {@code 1}
 * @param domainId               the domain id, which is the descriptor file's name
 * @param displayName            the name a representation shows
 * @param additiveTo             the domain id of the parent domain; {@code null} for a standalone domain
 * @param alwaysOn               the descriptor default of the always-on inclusion leg
 * @param providesFileGlobs      the domain-detection globs of the domain
 * @param skillsByProfile        the skill lists per profile, keyed by the descriptor's profile name
 * @param minimalProfiles        the profiles the domain deliberately ships without skills
 * @param triageSkill            the domain-specific triage skill; {@code null} where the domain declares none
 * @param archGate               the architectural fitness gate; {@code null} where the domain declares none
 * @param applicabilityRules     the Axis-A rules
 * @param techniquePreconditions the section-level preconditions of the domain's vocabulary skills
 * @param edgeResolvers          the Axis-C resolver ids the domain declares
 * @param claimPaths             the Axis-D path claims the domain declares
 * @param domainVerbs            the compiled domain verbs the domain declares
 * @param enabled                the reserved catalogue switch; {@code false} reports the descriptor as switched off
 * @param languageServers        the language-server ids the domain names
 * @param kit                    the kit labels the descriptor declares; {@code null} where it declares none
 * @since 0.1
 */
@Builder
public record DomainDescriptor(int formatVersion, String domainId, String displayName, @Nullable String additiveTo,
boolean alwaysOn, List<String> providesFileGlobs, Map<String, ProfileSkills> skillsByProfile,
Set<ActivatableProfile> minimalProfiles, @Nullable String triageSkill, @Nullable ArchGateDeclaration archGate,
List<ApplicabilityRule> applicabilityRules, List<TechniquePrecondition> techniquePreconditions,
Set<String> edgeResolvers, List<PathClaim> claimPaths, Set<String> domainVerbs, boolean enabled,
Set<String> languageServers, @Nullable KitDeclaration kit) {

    /** The profile key of the {@code core} profile, which is merged into every activatable profile. */
    public static final String CORE_PROFILE = "core";

    /** The builder with the validator's default of {@code enabled}: a builder user gets an enabled descriptor. */
    public static final class DomainDescriptorBuilder {
        @SuppressWarnings({"java:S1068", "java:S9438"}) // Lombok's generated builder reads and sets the default
        private boolean enabled = true;
    }

    /**
     * @throws NullPointerException     if a collection is {@code null}
     * @throws IllegalArgumentException if the format version or an identity member is not set
     */
    public DomainDescriptor {
        if (formatVersion < 1) {
            throw new IllegalArgumentException("A descriptor format version is at least 1: " + formatVersion);
        }
        if (Objects.requireNonNull(domainId, "domainId").isBlank()) {
            throw new IllegalArgumentException("A descriptor names its domain id");
        }
        if (Objects.requireNonNull(displayName, "displayName").isBlank()) {
            throw new IllegalArgumentException("A descriptor names its display name: " + domainId);
        }
        providesFileGlobs = List.copyOf(Objects.requireNonNull(providesFileGlobs, "providesFileGlobs"));
        skillsByProfile = Collections
                .unmodifiableMap(new TreeMap<>(Objects.requireNonNull(skillsByProfile, "skillsByProfile")));
        minimalProfiles = Set.copyOf(Objects.requireNonNull(minimalProfiles, "minimalProfiles"));
        applicabilityRules = List.copyOf(Objects.requireNonNull(applicabilityRules, "applicabilityRules"));
        techniquePreconditions = List.copyOf(Objects.requireNonNull(techniquePreconditions, "techniquePreconditions"));
        edgeResolvers = Set.copyOf(Objects.requireNonNull(edgeResolvers, "edgeResolvers"));
        claimPaths = List.copyOf(Objects.requireNonNull(claimPaths, "claimPaths"));
        domainVerbs = Set.copyOf(Objects.requireNonNull(domainVerbs, "domainVerbs"));
        languageServers = languageServers == null ? Set.of() : Set.copyOf(languageServers);
    }

    /** @return whether the reserved catalogue switch is on; a descriptor with {@code false} is reported as switched off */
    public boolean active() {
        return enabled;
    }

    /** @return the parent domain of an additive domain; empty for a standalone domain */
    public Optional<String> parentDomain() {
        return Optional.ofNullable(additiveTo);
    }

    /** @return the {@code core} skill lists the descriptor declares; empty where it declares none */
    public Optional<ProfileSkills> coreSkills() {
        return Optional.ofNullable(skillsByProfile.get(CORE_PROFILE));
    }

    /**
     * @param profile the activatable profile
     * @return the skill lists the descriptor declares for it; empty where it declares none
     */
    public Optional<ProfileSkills> profileSkills(ActivatableProfile profile) {
        return Optional.ofNullable(skillsByProfile.get(profile.wire()));
    }

    /**
     * @param profile the activatable profile
     * @return whether the descriptor deliberately ships it without skills
     */
    public boolean declaresMinimal(ActivatableProfile profile) {
        return minimalProfiles.contains(profile);
    }

    /** @return the triage skill; empty where the domain declares none */
    public Optional<String> triageSkillUri() {
        return Optional.ofNullable(triageSkill);
    }

    /** @return the architectural fitness gate; empty where the domain declares none */
    public Optional<ArchGateDeclaration> archGateDeclaration() {
        return Optional.ofNullable(archGate);
    }
}
