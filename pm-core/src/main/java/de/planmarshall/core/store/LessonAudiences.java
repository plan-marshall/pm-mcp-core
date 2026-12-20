/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.LessonFrontMatter.Audience;

/**
 * The audience predicate of a lesson (Store Schemas § Lesson Record, Audience Classification; PM-ARCH-2): a lesson is
 * {@code upstream} iff its component names a component the distribution ships, and {@code local} otherwise.
 * <p>
 * The shipped components — the identifiers of the skills, recipes and finalize steps the release ships — are the
 * catalogue the caller passes, compiled into the assembly that knows the distribution's content; this class reads no
 * file and inspects no repository layout. The comparison is exact and case-sensitive, so a project-prefixed component
 * such as {@code api-sheriff:maven-build}, a component without a bundle prefix such as {@code integration-tests} and a
 * case-variant of a shipped identifier are all {@code local}.
 *
 * @since 0.1
 */
@UtilityClass
public class LessonAudiences {

    /**
     * Classifies the component against the catalogue of shipped components the caller gives.
     *
     * @param component         the component the lesson is about
     * @param shippedComponents the identifiers of the components the distribution ships
     * @return {@code upstream} when the catalogue holds the component exactly, {@code local} otherwise
     * @throws NullPointerException if the component or the catalogue is {@code null}
     */
    public static Audience classify(String component, Set<String> shippedComponents) {
        Objects.requireNonNull(component, "component");
        Objects.requireNonNull(shippedComponents, "shippedComponents");
        return shippedComponents.contains(component) ? Audience.UPSTREAM : Audience.LOCAL;
    }
}
