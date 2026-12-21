/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

import java.util.Objects;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One item a sanity-check step found: the step's report to the one question of the run (Phase Workflows § Sanity
 * Check, Steps).
 * <p>
 * The key is stable across commits: it is the step id and the item's identity in the step ({@code <step>:<identity>}),
 * never a line number a later commit shifts. An item that a decision already covers (an {@code accept} or an
 * {@code accept_kind} decision of the plan, or a decision-log record at the decision point {@code sanity.item}) is
 * filtered out of the run; an item answered {@code fix} that the run still finds stays in the result. The evidence
 * names the file and line, the commit or the coordinate, and never carries a credential's value. A transitive
 * dependency item carries in {@code group} the direct dependency it is grouped under, so the operator reads one entry
 * per direct dependency with its transitive items below it.
 *
 * @param step       the id of the step that found the item
 * @param key        the stable key, {@code <step>:<identity>}
 * @param kind       the closed item kind: {@code marker}, {@code hidden_characters}, {@code model_instruction},
 *                   {@code credential_shaped}, {@code dependency_added}, {@code dependency_removed} or
 *                   {@code fix_red_missing}
 * @param evidence   the evidence naming where the item was found, never a secret's value
 * @param acceptKind whether the step supports accepting the whole kind ({@code accept_kind})
 * @param group      the direct dependency group this item belongs under, or {@code null} when it is no grouped item
 * @since 0.1
 */
@Builder
public record SanityItem(String step, String key, String kind, String evidence, boolean acceptKind,
@Nullable String group) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public SanityItem {
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(evidence, "evidence");
    }

    /**
     * Builds the item of a step identity: the key is the step id followed by the identity.
     *
     * @param step       the step id
     * @param identity   the identity in the step, never a line number
     * @param kind       the closed item kind
     * @param evidence   the evidence, never a secret's value
     * @param acceptKind whether the step supports accepting the whole kind
     * @return the item
     */
    public static SanityItem of(String step, String identity, String kind, String evidence, boolean acceptKind) {
        return of(step, identity, kind, evidence, acceptKind, null);
    }

    /**
     * Builds a grouped item: the key is the step id followed by the identity and the item names its group.
     *
     * @param step       the step id
     * @param identity   the identity in the step, never a line number
     * @param kind       the closed item kind
     * @param evidence   the evidence, never a secret's value
     * @param acceptKind whether the step supports accepting the whole kind
     * @param group      the group the item belongs under, such as the direct dependency of a transitive coordinate
     * @return the item
     */
    public static SanityItem of(String step, String identity, String kind, String evidence, boolean acceptKind,
            @Nullable String group) {
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(identity, "identity");
        return new SanityItem(step, step + ":" + identity, kind, evidence, acceptKind, group);
    }
}
