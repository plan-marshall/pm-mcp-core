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

/**
 * Axis B: the file-to-build classification of one build system (Domain Extensions § Sealed Java Interfaces for Axes A–D).
 * <p>
 * Axis B is owned by build-system extensions, never by a language or content domain: {@link #buildSystemId()} names the
 * build system (Maven, Gradle, npm, pyproject), {@link #servedDomainKey()} the domain key its routes are filed under in
 * the build map. The interface has one implementation, {@link DeclarativeBuildSystemAxisB}, which reads the routes, the
 * per-path class overrides and the argument templates a build-system descriptor declares.
 *
 * @since 0.1
 */
public sealed interface BuildRoutingAxis permits DeclarativeBuildSystemAxisB {

    /** @return the build system id */
    String buildSystemId();

    /** @return the domain key under which this build system's routes are filed in the build map */
    String servedDomainKey();

    /** @return the explicit {@code (glob, role)} routes, in declaration order */
    List<BuildMapRoute> classifyGlobs();

    /**
     * @param path the repository-relative path
     * @param role the role of the claiming route
     * @return the build class of the path, or the build system's override for that exact path
     */
    BuildClass classifyBuildClass(String path, BuildMapRole role);

    /**
     * @param changedPaths the repository-relative paths to classify
     * @return one route per path a route of this build system claims, in input order; a path no route claims is omitted
     */
    List<ClassifiedPathRoute> classifyPaths(List<String> changedPaths);

    /** @return the argument template per canonical verb the build system publishes */
    Map<CanonicalBuildVerb, ArgumentTemplate> canonicalCommandTemplates();

    /** @return the argument template per discovery operation the build system publishes */
    Map<String, ArgumentTemplate> discoveryCommandTemplates();
}
