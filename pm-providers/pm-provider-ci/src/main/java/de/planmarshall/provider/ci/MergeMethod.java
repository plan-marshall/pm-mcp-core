/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import java.util.Arrays;
import java.util.Optional;

/**
 * The merge method a {@code ci.merge} asks for: the value domain of the project key {@code merge_method}
 * ({@code squash}, {@code merge}, {@code rebase}).
 * <p>
 * The method is a closed type of the contract, never a free-form string. A forge whose call carries no method — GitLab
 * decides the merge method by the project's own setting — refuses a method its derived fact
 * {@code merge_methods_allowed} does not name before anything is sent (see {@link MergeRefusal#METHOD_NOT_ALLOWED}).
 *
 * @since 0.1
 */
public enum MergeMethod {

    /** Squash the head's commits into one commit on the base. */
    SQUASH("squash"),
    /** Merge the head's commits with a merge commit. */
    MERGE("merge"),
    /** Rebase the head's commits onto the base. */
    REBASE("rebase");

    private final String wireName;

    MergeMethod(String wireName) {
        this.wireName = wireName;
    }

    /**
     * @return the name of the method in the project configuration and in GitHub's merge call
     */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name of a method
     * @return the method of that name; empty if no method has it
     */
    public static Optional<MergeMethod> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(method -> method.wireName.equals(wireName)).findFirst();
    }
}
