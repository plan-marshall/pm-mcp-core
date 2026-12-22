/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.Arrays;
import java.util.Optional;

/**
 * The twelve wire names of the closed refusal class of a merge action (Phase Workflows § Merge Path item 6; State
 * Catalogue § {@code finalize.merge-refused}; Provider CI § The Closed Refusal Class).
 * <p>
 * This is the {@code pm-workflow} value type: the assembly maps the CI provider's own refusal value onto it. The class
 * is closed; an unrecognised provider text maps to {@link #UNKNOWN}.
 *
 * @since 0.1
 */
public enum MergeRefusalClass {

    /** The base branch conflicts with the plan branch. */
    CONFLICT("conflict"),
    /** The base branch holds commits the plan branch lacks. */
    BEHIND("behind"),
    /** The base branch requires the merge queue. */
    QUEUE_REQUIRED("queue_required"),
    /** Checks of the head have not finished. */
    CHECKS_PENDING("checks_pending"),
    /** A required check of the head failed. */
    CHECKS_FAILED("checks_failed"),
    /** A required review is missing. */
    REVIEW_REQUIRED("review_required"),
    /** A protection rule blocks the merge. */
    BLOCKED("blocked"),
    /** The pull request is a draft. */
    DRAFT("draft"),
    /** The merge method is not allowed. */
    METHOD_NOT_ALLOWED("method_not_allowed"),
    /** The pull request is closed. */
    CLOSED("closed"),
    /** The pull request is already merged. */
    MERGED("merged"),
    /** A refusal the provider text does not classify. */
    UNKNOWN("unknown");

    private final String wireName;

    MergeRefusalClass(String wireName) {
        this.wireName = wireName;
    }

    /** @return the wire name of the class */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName a wire name
     * @return the class of that name; empty if none has it
     */
    public static Optional<MergeRefusalClass> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }
}
