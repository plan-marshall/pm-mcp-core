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

import java.util.Objects;
import lombok.Builder;

/**
 * One section-level precondition of a prescriptive technique of a domain's vocabulary skill (Domain Extensions § Core
 * Architectural Invariants, Technique Preconditions; {@code technique_preconditions}).
 * <p>
 * The predicate grammar is the Axis-A {@code when} object, which is why {@link #when()} is a {@link WhenPredicate}. The
 * precondition is evaluated by the renderer of a later plan; this package carries and validates it. Two sections that
 * prescribe the same {@code technique} declare the same precondition, and the descriptor validator refuses a
 * descriptor in which they diverge.
 *
 * @param skill     the {@code skill://} URI of the vocabulary skill
 * @param section   the section anchor of the skill's section index
 * @param technique the technique identifier shared by every section that prescribes it
 * @param when      the predicates that decide the technique's binding status
 * @since 0.1
 */
@Builder
public record TechniquePrecondition(String skill, String section, String technique, WhenPredicate when) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public TechniquePrecondition {
        Objects.requireNonNull(skill, "skill");
        Objects.requireNonNull(section, "section");
        Objects.requireNonNull(technique, "technique");
        Objects.requireNonNull(when, "when");
    }
}
