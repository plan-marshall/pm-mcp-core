/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The file-to-build contract the project seeds into {@code .marshall/config/build-map.json}: a domain-keyed inventory of
 * {@code {glob, role, build_class}} routes (Domain Extensions § Build Map &amp; Deterministic {@code derive-verification}).
 * <p>
 * The map keeps the order of the document, but no reader of it may depend on that order: the route precedence of
 * {@link RoutePrecedence} compares the globs themselves across every domain, so two maps holding the same entries answer
 * the same whatever order they were written in. An empty map routes nothing to a build, which is a
 * measured answer of a seeded map; an absent or invalid file is {@link BuildMapRefusal}, never this empty map.
 *
 * @param routes the entries per build-map domain key, in the document's order; unmodifiable
 * @since 0.1
 */
public record BuildMap(Map<String, List<BuildMapEntry>> routes) {

    /**
     * @throws NullPointerException if the map, a domain key, a list or an entry is {@code null}
     * @throws IllegalArgumentException if a domain key is blank
     */
    public BuildMap {
        var confirmed = new LinkedHashMap<String, List<BuildMapEntry>>();
        Objects.requireNonNull(routes, "routes").forEach((domain, entries) -> {
            if (Objects.requireNonNull(domain, "domain").isBlank()) {
                throw new IllegalArgumentException("A build-map domain key is not blank");
            }
            confirmed.put(domain, List.copyOf(Objects.requireNonNull(entries, "entries of " + domain)));
        });
        routes = Collections.unmodifiableMap(confirmed);
    }

    /**
     * @return every entry of the map, domain by domain in the document's order
     */
    public List<BuildMapEntry> entries() {
        var all = new ArrayList<BuildMapEntry>();
        routes.values().forEach(all::addAll);
        return List.copyOf(all);
    }

    /**
     * @param domain the build-map domain key
     * @return the entries of that domain; empty when the map holds none
     */
    public List<BuildMapEntry> routesOf(String domain) {
        return routes.getOrDefault(Objects.requireNonNull(domain, "domain"), List.of());
    }

    /** @return the build-map domain keys, in the document's order */
    public Set<String> domains() {
        return Collections.unmodifiableSet(routes.keySet());
    }

    /** @return whether the map routes nothing to a build: no domain, or only domains without a route */
    public boolean isEmpty() {
        return routes.values().stream().allMatch(List::isEmpty);
    }
}
