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
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The declarative Axis B of one build system: the routes, the per-path class overrides and the argument templates a
 * build-system descriptor declares (Domain Extensions § Sealed Java Interfaces for Axes A–D, {@code classify_globs},
 * {@code classify_build_class}, {@code classifyPaths} and the canonical and discovery templates).
 * <p>
 * The classification defaults are the specification's: a production path is {@link BuildClass#COMPILE}, a test path
 * {@link BuildClass#MODULE_TESTS}, a configuration path {@link BuildClass#VERIFY}; a role the build map does not know
 * yields {@link BuildClass#NONE}; and a declared override for the exact path wins over the default. The longest matching
 * glob of this build system claims a path, its length being the route's specificity; the precedence across build
 * systems and domains is the build map's, not this class's.
 *
 * @param buildSystemId            the build system id, for example {@code maven}
 * @param servedDomainKey          the domain key the routes are filed under in the build map
 * @param classifyGlobs            the {@code (glob, role)} routes, in declaration order
 * @param buildClassOverrides      the build class of an exact path, where the build system overrides the role's default
 * @param canonicalCommandTemplates the argument template per canonical verb
 * @param discoveryCommandTemplates the argument template per discovery operation
 * @since 0.1
 */
@Builder
public record DeclarativeBuildSystemAxisB(String buildSystemId, String servedDomainKey,
List<BuildMapRoute> classifyGlobs, Map<String, BuildClass> buildClassOverrides,
Map<CanonicalBuildVerb, ArgumentTemplate> canonicalCommandTemplates,
Map<String, ArgumentTemplate> discoveryCommandTemplates) implements BuildRoutingAxis {

    /**
     * @throws NullPointerException     if a component or an entry is {@code null}
     * @throws IllegalArgumentException if the build system id or the served domain key is blank, a glob occurs twice,
     *                                  or a template or override value is {@code null}
     */
    public DeclarativeBuildSystemAxisB {
        if (Objects.requireNonNull(buildSystemId, "buildSystemId").isBlank()) {
            throw new IllegalArgumentException("A build system names its id");
        }
        if (Objects.requireNonNull(servedDomainKey, "servedDomainKey").isBlank()) {
            throw new IllegalArgumentException("A build system names its served domain key: " + buildSystemId);
        }
        classifyGlobs = List.copyOf(Objects.requireNonNull(classifyGlobs, "classifyGlobs"));
        var globs = new LinkedHashSet<String>();
        for (var route : classifyGlobs) {
            if (!globs.add(route.glob())) {
                throw new IllegalArgumentException("A route glob occurs twice: " + route.glob());
            }
        }
        buildClassOverrides = Collections
                .unmodifiableMap(new TreeMap<>(nonNullEntries(buildClassOverrides, "buildClassOverrides")));
        var templates = new EnumMap<CanonicalBuildVerb, ArgumentTemplate>(CanonicalBuildVerb.class);
        templates.putAll(nonNullEntries(canonicalCommandTemplates, "canonicalCommandTemplates"));
        canonicalCommandTemplates = Collections.unmodifiableMap(templates);
        discoveryCommandTemplates = Collections
                .unmodifiableMap(new TreeMap<>(nonNullEntries(discoveryCommandTemplates, "discoveryCommandTemplates")));
    }

    private static <K, V> Map<K, V> nonNullEntries(Map<K, V> entries, String name) {
        var copy = new LinkedHashMap<K, V>();
        for (var entry : Objects.requireNonNull(entries, name).entrySet()) {
            copy.put(Objects.requireNonNull(entry.getKey(), name + " key"),
                    Objects.requireNonNull(entry.getValue(), name + " value"));
        }
        return copy;
    }

    @Override
    public BuildClass classifyBuildClass(String path, BuildMapRole role) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(role, "role");
        var override = buildClassOverrides.get(path);
        if (override != null) {
            return override;
        }
        return switch (role) {
            case PRODUCTION -> BuildClass.COMPILE;
            case TEST -> BuildClass.MODULE_TESTS;
            case CONFIG -> BuildClass.VERIFY;
        };
    }

    /**
     * @param path     the repository-relative path
     * @param roleName the role as a representation spells it
     * @return the build class of the role, the build system's override for that exact path, or
     *         {@link BuildClass#NONE} for a role the build map does not know
     */
    public BuildClass classifyBuildClass(String path, String roleName) {
        var override = buildClassOverrides.get(path);
        if (override != null) {
            return override;
        }
        return BuildMapRole.fromWire(roleName)
                .map(role -> classifyBuildClass(path, role))
                .orElse(BuildClass.NONE);
    }

    @Override
    public List<ClassifiedPathRoute> classifyPaths(List<String> changedPaths) {
        Objects.requireNonNull(changedPaths, "changedPaths");
        var classified = new ArrayList<ClassifiedPathRoute>();
        for (var path : changedPaths) {
            var claimed = claimingRoute(path);
            if (claimed != null) {
                classified.add(new ClassifiedPathRoute(path, claimed.role(),
                        classifyBuildClass(path, claimed.role()), claimed.glob(), claimed.glob().length()));
            }
        }
        return List.copyOf(classified);
    }

    /**
     * @param path the repository-relative path
     * @return the route with the longest glob that claims the path, the alphabetically first of equal lengths; {@code
     *         null} where no route claims it
     */
    private @Nullable BuildMapRoute claimingRoute(String path) {
        BuildMapRoute claimed = null;
        for (var route : classifyGlobs) {
            if (!route.claims(path)) {
                continue;
            }
            if (claimed == null || route.glob().length() > claimed.glob().length()
                    || route.glob().length() == claimed.glob().length()
                    && route.glob().compareTo(claimed.glob()) < 0) {
                claimed = route;
            }
        }
        return claimed;
    }
}
