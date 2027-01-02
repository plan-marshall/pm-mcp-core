/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

/**
 * Why the supervisor declined a start itself (PM-WORK-3, Supervision &amp; Recycling). The set is closed, and it is
 * disjoint from the launch's own refusals ({@link de.planmarshall.runtime.launch.LaunchRefusal}), which the runtime
 * records on the refused job. A declined start leaves the queued task where it is, with three exceptions: the task of
 * {@link #TASK_CLOSING} is being ended, the supervisor itself closes the task a {@code zero_tool} start with
 * {@link #LAUNCH_REFUSED} names, and the start-failure guard closes every queued task of a role it holds, once a hold.
 *
 * @since 0.1
 */
public enum WorkerStartRefusal {

    /** The start-failure guard of the role on the harness holds. */
    ROLE_GUARD_HELD("role_guard_held", "the start-failure guard of the role on the harness holds"),

    /**
     * The harness's account is at its usage limit ({@link UsageLimitHold}). The task stays queued, and the start-failure
     * guard counts nothing.
     */
    USAGE_LIMIT_HELD("usage_limit_held", "the account of the harness is at its usage limit"),

    /** The verification-record gate of the harness does not admit workers of the role. */
    HARNESS_INELIGIBLE("harness_ineligible", "the verification record of the harness does not admit the role"),

    /** The supervisor stopped admitting starts, as the drain requires, before the prepared worker could start. */
    STOPPED_ADMITTING("stopped_admitting", "the supervisor stopped admitting starts before the worker started"),

    /** No model slot is free for the worker, or its plan's writer worker holds the slot. */
    NO_MODEL_SLOT("no_model_slot", "no model slot is free for the worker"),

    /**
     * The task the worker was to be started for is being ended at this moment, after an earlier start for it was
     * refused ({@link WorkerProtocol#closeRefused}).
     */
    TASK_CLOSING("task_closing", "the task of the worker is being ended after a refused start"),

    /**
     * A process group that outlived its {@code SIGKILL} still lives in the worker's working tree. The task stays queued
     * and the start-failure guard does not count it.
     */
    TREE_OCCUPIED("tree_occupied", "a process that could not be ended still lives in the worker's working tree"),

    /**
     * The disk of the project or of the machine store is short of space. The task stays queued, the next pass asks
     * again, and the start-failure guard does not count it.
     */
    DISK_SHORT("disk_short", "the disk of the project or of the machine store is short of space"),

    /**
     * The worker's new working tree is being prepared, set up by the project's script or created anew. The task stays
     * queued, the next pass asks again, and the start-failure guard does not count it.
     */
    TREE_PREPARING("tree_preparing", "the worker's new working tree is being prepared"),

    /** The runtime refused the launch before its spawn. */
    LAUNCH_REFUSED("launch_refused", "the runtime refused the launch before its spawn");

    private final String code;
    private final String reason;

    WorkerStartRefusal(String code, String reason) {
        this.code = code;
        this.reason = reason;
    }

    /** @return the reason code, as a report carries it */
    public String code() {
        return code;
    }

    /** @return the reason text a report shows */
    public String reason() {
        return reason;
    }
}
