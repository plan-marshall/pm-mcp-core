/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.BuildTimings.KeyTimings;
import de.planmarshall.core.store.BuildTimingsStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkerBudget;

/**
 * The budget of the job that prepares a working tree (PM-EXEC-4). The runner starts that job itself, so no caller
 * allocates its budget: it follows the allocation every budget key has, an escalation first, then the operator's budget,
 * then the learned one, and never below the floor of the build system.
 *
 * @since 0.1
 */
final class PreparationBudget {

    private static final CuiLogger LOGGER = new CuiLogger(PreparationBudget.class);

    private static final int FLOOR_SECONDS = 300;

    /** The wrapper sets up its environment on every call, so its floor is higher. */
    private static final int PYPROJECT_FLOOR_SECONDS = 330;

    private final Path base;
    private final LockManager lockManager;

    /**
     * @param base        the base directory of the runtime
     * @param lockManager the lock manager of the runtime
     */
    PreparationBudget(Path base, LockManager lockManager) {
        this.base = Objects.requireNonNull(base, "base");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
    }

    /**
     * @param enrolment the verified enrolment of the project
     * @param install   what is prepared
     * @return the budget of the job
     */
    JobBudget of(ProjectEnrolment enrolment, TreePreparation.Step.Install install) {
        var key = install.budgetKey();
        var floor = install.buildSystem() == BuildSystem.PYPROJECT ? PYPROJECT_FLOOR_SECONDS : FLOOR_SECONDS;
        var operator = enrolment.commandBudgets().get(key);
        var budget = timings(enrolment.projectId(), key)
                .map(known -> WorkerBudget.allocate(floor, known.escalationSeconds(), operator, known))
                .orElseGet(() -> WorkerBudget.allocate(floor, null, operator, null));
        return new JobBudget(key, budget.seconds(), budget.derivation());
    }

    /** What was learned of the key; a store that cannot be read leaves the operator's budget and the floor. */
    private Optional<KeyTimings> timings(String projectId, String key) {
        var file = LockKey.projectStore(base, projectId).resolve("build-timings.json");
        try {
            return new BuildTimingsStore(new AtomicStoreFile(file, LockKey.buildTimings(base, projectId)), lockManager)
                    .timings(key);
        } catch (StoreRefusal | UncheckedIOException failure) {
            LOGGER.debug(failure, "No learned budget for %s", key);
            return Optional.empty();
        }
    }
}
