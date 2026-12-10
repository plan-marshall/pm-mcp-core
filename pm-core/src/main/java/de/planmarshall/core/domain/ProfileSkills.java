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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The {@code {defaults, optionals}} skill lists of one profile of a domain (Domain Extensions § Declarative Domain
 * Descriptor Schema).
 * <p>
 * The lists keep the descriptor's order, because {@link #merge(ProfileSkills, ProfileSkills)} removes duplicates and
 * keeps the first occurrence: the order decides which classpath {@code skill://} URI survives when a domain and its
 * {@code core} profile carry the same skill.
 *
 * @param defaults  the skills a profile loads without a question
 * @param optionals the skills a profile offers
 * @since 0.1
 */
public record ProfileSkills(List<String> defaults, List<String> optionals) {

    /**
     * @throws NullPointerException if a list or an element is {@code null}
     */
    public ProfileSkills {
        defaults = List.copyOf(Objects.requireNonNull(defaults, "defaults"));
        optionals = List.copyOf(Objects.requireNonNull(optionals, "optionals"));
    }

    /** @return the empty pair of lists */
    public static ProfileSkills empty() {
        return new ProfileSkills(List.of(), List.of());
    }

    /** @return whether both lists are empty */
    public boolean isEmpty() {
        return defaults.isEmpty() && optionals.isEmpty();
    }

    /**
     * Prepends {@code first} to {@code second}, for both lists, and removes duplicates keeping the first occurrence.
     * The one use is the {@code core} merge: the domain's {@code core} defaults precede every profile's defaults, and
     * its {@code core} optionals precede every profile's optionals.
     *
     * @param first  the list that precedes
     * @param second the list that follows
     * @return the merged pair
     */
    public static ProfileSkills merge(ProfileSkills first, ProfileSkills second) {
        return new ProfileSkills(merge(first.defaults, second.defaults), merge(first.optionals, second.optionals));
    }

    /**
     * Moves the named skills from {@link #optionals()} to the end of {@link #defaults()} (the descriptor's
     * {@code promote_optional_skills_to_default}). A name the pair does not carry as an optional is nothing to move and
     * stays absent, so a promotion of a skill of the parent domain moves the parent's optional once the pair is merged.
     *
     * @param skills the skill URIs to promote
     * @return the pair with the promoted skills in its defaults
     */
    public ProfileSkills promote(Set<String> skills) {
        if (skills.isEmpty()) {
            return this;
        }
        var promotedDefaults = new ArrayList<>(defaults);
        var remainingOptionals = new ArrayList<String>();
        for (var skill : optionals) {
            if (skills.contains(skill)) {
                if (!promotedDefaults.contains(skill)) {
                    promotedDefaults.add(skill);
                }
            } else {
                remainingOptionals.add(skill);
            }
        }
        return new ProfileSkills(promotedDefaults, remainingOptionals);
    }

    private static List<String> merge(List<String> first, List<String> second) {
        var merged = LinkedHashSet.<String>newLinkedHashSet(first.size() + second.size());
        merged.addAll(first);
        merged.addAll(second);
        return List.copyOf(merged);
    }
}
