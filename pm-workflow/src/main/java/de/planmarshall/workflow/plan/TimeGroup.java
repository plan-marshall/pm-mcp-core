/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.util.Arrays;
import java.util.Objects;
import java.util.Set;

import de.planmarshall.core.store.WaitReason;

/**
 * The groups a plan's time is split into, each with the wait reasons it holds (Store Schemas § Where the Time Went).
 * This is the one table of them: a wait reason belongs to exactly one group.
 * <p>
 * The declaration order is the order of precedence. Where several waits cover one instant, the instant counts in the
 * first of these groups: the machine slept before anything else could happen, and the operator comes next, because
 * theirs is the time they can shorten.
 *
 * @since 0.1
 */
public enum TimeGroup {

    /** The machine slept. */
    ASLEEP("asleep", WaitReason.ASLEEP),

    /** The plan waited for the operator. */
    OPERATOR("operator", WaitReason.OPERATOR_WAIT, WaitReason.INTEGRITY_HOLD,
            WaitReason.CONDITION_HOLD, WaitReason.STALLED),

    /** The operator held the plan. */
    PAUSED("paused", WaitReason.PAUSED),

    /** The plan waited for a system outside the machine. */
    EXTERNAL("external", WaitReason.CI, WaitReason.MERGE_QUEUE, WaitReason.REVIEW_BOT_WINDOW,
            WaitReason.PROVIDER_RATE_LIMIT),

    /** The plan waited for a build of its own. */
    BUILD("build", WaitReason.BUILD),

    /** The plan waited for another plan. */
    OTHER_WORK("other_work", WaitReason.MERGE_MUTEX, WaitReason.PREREQUISITE),

    /** The plan waited for its model tasks. */
    MODELS("models", WaitReason.MODEL_JOB),

    /** The runtime worked: its own git work, the pause before one of its retries, and all time no wait covers. */
    RUNTIME("runtime", WaitReason.GIT, WaitReason.SERVER_RETRY);

    private final String wireName;
    private final Set<WaitReason> reasons;

    TimeGroup(String wireName, WaitReason... reasons) {
        this.wireName = wireName;
        this.reasons = Set.of(reasons);
    }

    /** @return the name of the group on the wire */
    public String wireName() {
        return wireName;
    }

    /** @return the wait reasons the group holds */
    public Set<WaitReason> reasons() {
        return reasons;
    }

    /**
     * @param reason a wait reason
     * @return the group the reason belongs to
     * @throws IllegalStateException if no group names the reason, which is a reason added without its group
     */
    public static TimeGroup of(WaitReason reason) {
        Objects.requireNonNull(reason, "reason");
        return Arrays.stream(values())
                .filter(group -> group.reasons.contains(reason))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "the wait reason '%s' belongs to no group".formatted(reason.wireName())));
    }
}
