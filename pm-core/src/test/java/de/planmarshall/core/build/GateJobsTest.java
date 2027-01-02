/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.build.GateJobs.Job;
import de.planmarshall.core.build.GateJobs.RequiredModule;

/**
 * The pure function that names the jobs of a gate: one per build system, a whole tree for every build system the
 * caller names when no module is required.
 */
@DisplayName("Gate jobs")
class GateJobsTest {

    @Test
    @DisplayName("a footprint with a Maven and an npm module names two jobs, one per build system")
    void twoBuildSystemsNameTwoJobs() {
        var jobs = GateJobs.jobs(List.of(new RequiredModule("pm-core", "maven"),
                new RequiredModule("web", "npm")), Set.of("maven", "npm"));

        assertAll("the jobs of the two build systems",
                () -> assertEquals(List.of(new Job("maven", Set.of("pm-core")), new Job("npm", Set.of("web"))), jobs,
                        "one job per build system with its own modules"));
    }

    @Test
    @DisplayName("a footprint of one build system names one job with all its modules")
    void oneBuildSystemNamesOneJob() {
        var jobs = GateJobs.jobs(List.of(new RequiredModule("pm-core", "maven"),
                new RequiredModule("pm-runtime", "maven")), Set.of("maven", "npm"));

        assertEquals(List.of(new Job("maven", Set.of("pm-core", "pm-runtime"))), jobs,
                "only the maven job is required");
    }

    @Test
    @DisplayName("a whole-tree requirement names one whole-tree job of every build system the caller names")
    void wholeTreeNamesEveryBuildSystem() {
        var jobs = GateJobs.jobs(List.of(), Set.of("npm", "maven"));

        assertEquals(List.of(new Job("maven", Set.of()), new Job("npm", Set.of())), jobs,
                "one whole-tree job per named build system");
    }

    @Test
    @DisplayName("a whole-tree requirement that names no build system names no job")
    void wholeTreeWithoutBuildSystemsNamesNoJob() {
        assertEquals(List.of(), GateJobs.jobs(List.of(), Set.of()),
                "no named build system leaves no job");
    }
}
