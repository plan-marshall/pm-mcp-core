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

import lombok.experimental.UtilityClass;

/**
 * The paths of a plan's resources in the local API, as the open waits of a plan name them. The summary of what needs
 * the operator takes the paths of a plan and of a waiver request from here as well; the runtime writes the path of a
 * hold by itself, because it does not depend on this module.
 *
 * @since 0.1
 */
@UtilityClass
class PlanAddresses {

    /** What every path of the local API begins with. */
    static final String LOCAL_API = "/api/v1/";

    /**
     * @param planId the plan id
     * @return the path of the plan
     */
    static String plan(String planId) {
        return LOCAL_API + "plans/" + planId;
    }

    /**
     * @param planPath  the path of the plan
     * @param requestId the id of the waiver request
     * @return the path of the request
     */
    static String waiverRequest(String planPath, String requestId) {
        return planPath + "/waiver-requests/" + requestId;
    }

    /**
     * @param planPath the path of the plan
     * @param holdId   the id of the hold
     * @return the path of the hold
     */
    static String hold(String planPath, String holdId) {
        return planPath + "/holds/" + holdId;
    }

    /**
     * @param planPath    the path of the plan
     * @param queueTaskId the id of the queue task
     * @return the path of the task's activity, the one resource of a queue task
     */
    static String task(String planPath, String queueTaskId) {
        return planPath + "/tasks/" + queueTaskId + "/activity";
    }
}
