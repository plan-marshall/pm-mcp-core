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
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The validated domains of one deployment, with the additive-chain resolution of Axis A (Domain Extensions §
 * Declarative Domain Descriptor Schema, {@code additive_to}).
 * <p>
 * An additive domain applies to a module only where its parent domain applies, and its resolved skills follow the
 * parent's for the same profile. This catalog holds the chain rules in one place: {@link #applies(String,
 * DiscoveredModuleFacts)} is the conjunction of every link's own applicability, and {@link #resolveProfile(String,
 * ActivatableProfile, DiscoveredModuleFacts)} merges the links root first, applies each link's promotions to the pair
 * accumulated so far, and returns nothing at all for a domain that does not apply.
 * <p>
 * The catalog is built from descriptors the validator already accepted: a duplicate domain id, an {@code additive_to}
 * that names no held domain and a cycle are refused as an {@link IllegalArgumentException}, never resolved by
 * dropping a link.
 *
 * @since 0.1
 */
public final class DomainCatalog {

    private final Map<String, DeclarativeDomainAxisA> domains;

    private DomainCatalog(Map<String, DeclarativeDomainAxisA> domains) {
        this.domains = Collections.unmodifiableMap(domains);
    }

    /**
     * @param descriptors the validated descriptors
     * @return the catalog of their axes
     * @throws NullPointerException     if the collection or a descriptor is {@code null}
     * @throws IllegalArgumentException if two descriptors share an id, a parent is not held, or the parents cycle
     */
    public static DomainCatalog of(Iterable<DomainDescriptor> descriptors) {
        var omitted = new LinkedHashSet<String>();
        var active = new ArrayList<DomainDescriptor>();
        var seen = new HashSet<String>();
        for (var descriptor : descriptors) {
            var checked = Objects.requireNonNull(descriptor, "descriptor");
            if (checked.active()) {
                if (!seen.add(checked.domainId())) {
                    throw new IllegalArgumentException("The domain id occurs twice: " + checked.domainId());
                }
                active.add(checked);
            } else {
                omitted.add(checked.domainId());
            }
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (var iterator = active.iterator(); iterator.hasNext(); ) {
                var descriptor = iterator.next();
                var parent = descriptor.parentDomain().orElse(null);
                if (parent != null && omitted.contains(parent)) {
                    omitted.add(descriptor.domainId());
                    iterator.remove();
                    changed = true;
                }
            }
        }
        var byId = new TreeMap<String, DeclarativeDomainAxisA>();
        for (var descriptor : active) {
            var axis = new DeclarativeDomainAxisA(descriptor);
            byId.put(axis.domainId(), axis);
        }
        var catalog = new DomainCatalog(new LinkedHashMap<>(byId));
        catalog.chainOfAParent(byId.values());
        return catalog;
    }

    /** @return the axes, sorted by domain id */
    public List<DeclarativeDomainAxisA> domains() {
        return List.copyOf(domains.values());
    }

    /**
     * @param domainId the domain id
     * @return the axis of that domain; empty where the catalog holds none
     */
    public Optional<DeclarativeDomainAxisA> domain(String domainId) {
        return Optional.ofNullable(domains.get(domainId));
    }

    /**
     * The module-relative names the {@code file_exists} predicates of the held domains ask for, the parents of an
     * additive domain included, because every parent of a held domain is held. The stored module record does not name
     * such a file, so the caller that evaluates the rules looks these names up in the module's directory and hands the
     * facts over with what it found ({@link DiscoveredModuleFacts#withFiles(java.util.Set)}).
     *
     * @return the asked names, sorted; empty where no rule of a held domain asks for a file
     */
    public SortedSet<String> askedFiles() {
        var asked = new TreeSet<String>();
        domains.values().forEach(axis -> asked.addAll(axis.askedFiles()));
        return Collections.unmodifiableSortedSet(asked);
    }

    /**
     * @param domainId the domain id; the id must be held
     * @param facts    the discovered facts of one module
     * @return the match of the domain and of every link of its additive chain, applicable only when all match; the
     *         activated profiles, the promoted skills and the matched rule ids are the union of the chain's links
     * @throws IllegalArgumentException if the domain is not held
     */
    public ApplicabilityMatch applies(String domainId, DiscoveredModuleFacts facts) {
        ApplicabilityMatch result = null;
        for (var axis : chain(domainId)) {
            var match = axis.evaluateApplicability(facts);
            result = result == null ? match : result.and(match);
        }
        if (result == null || !result.applicable()) {
            return ApplicabilityMatch.none();
        }
        return result;
    }

    /**
     * @param domainId the domain id; the id must be held
     * @param profile  the activatable profile
     * @param facts    the discovered facts of one module
     * @return the resolved skills of the whole additive chain, root first, with every link's promotions applied; empty
     *         where the domain does not apply to the module
     * @throws IllegalArgumentException if the domain is not held
     */
    public ProfileSkills resolveProfile(String domainId, ActivatableProfile profile, DiscoveredModuleFacts facts) {
        if (!applies(domainId, facts).applicable()) {
            return ProfileSkills.empty();
        }
        var resolved = ProfileSkills.empty();
        for (var axis : chain(domainId)) {
            var declared = axis.skillsByProfile().getOrDefault(profile.wire(), ProfileSkills.empty());
            resolved = ProfileSkills.merge(resolved, ProfileSkills.merge(axis.coreProfile(), declared));
            resolved = resolved.promote(axis.evaluateApplicability(facts).promotedSkills());
        }
        return resolved;
    }

    private List<DeclarativeDomainAxisA> chain(String domainId) {
        var links = new ArrayList<DeclarativeDomainAxisA>();
        var current = domains.get(domainId);
        if (current == null) {
            throw new IllegalArgumentException("The catalog holds no domain: " + domainId);
        }
        while (current != null) {
            links.add(current);
            var parent = current.additiveTo();
            current = parent.map(domains::get).orElse(null);
        }
        Collections.reverse(links);
        return links;
    }

    private void chainOfAParent(Iterable<DeclarativeDomainAxisA> axes) {
        for (var axis : axes) {
            var parent = axis.additiveTo().orElse(null);
            if (parent == null) {
                continue;
            }
            if (!domains.containsKey(parent)) {
                throw new IllegalArgumentException("The domain '%s' names no held parent: %s"
                        .formatted(axis.domainId(), parent));
            }
            var visited = new LinkedHashSet<String>();
            visited.add(axis.domainId());
            var cursor = parent;
            while (cursor != null) {
                var link = domains.get(cursor);
                if (link == null) {
                    throw new IllegalArgumentException("The additive chain reaches no held domain: " + cursor);
                }
                if (!visited.add(cursor)) {
                    throw new IllegalArgumentException("The additive chain cycles at '%s'".formatted(cursor));
                }
                cursor = link.additiveTo().orElse(null);
            }
        }
    }
}
