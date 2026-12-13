/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.PlanArchiveRecovery;
import de.planmarshall.core.store.ProjectStore;

/**
 * The plan archive of the per-project recovery ({@link RecoveryStep.Name#PLAN_ARCHIVE}): it archives every ended plan
 * still under {@code plans/} and reports a plan present under both {@code plans/} and {@code archive/}, and an ended
 * plan whose transaction journal is still open, as a fault naming its id (PM-WF-13; R14). It runs after every step that
 * reads a plan where it lies — the journal roll-forward, the cross-scope reconciliation and the worktree-presence
 * reconciliation — so the ended status and the writes a plan-end transaction owed are settled before the directory
 * moves.
 * <p>
 * The step is the thin runtime end of {@link PlanArchiveRecovery}: it builds the project store of the recovered project
 * and reports the pass's outcome as the step's report, a fault as {@link Outcome.Failed} with every fault named.
 *
 * @since 0.1
 */
public final class PlanArchiveRecoveryStep implements RecoveryStep {

    private final Path base;
    private final LockManager lockManager;

    /**
     * @param base        the base directory of the runtime
     * @param lockManager the lock manager the per-plan transactions are opened on
     */
    public PlanArchiveRecoveryStep(Path base, LockManager lockManager) {
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
    }

    @Override
    public Name name() {
        return Name.PLAN_ARCHIVE;
    }

    /**
     * @param projectId the id of the enrolled project
     * @return the archived plans as its report; a failure naming every fault, and the archived plans, if there is one
     */
    @Override
    public Outcome run(String projectId) {
        var outcome = PlanArchiveRecovery.recover(lockManager, new ProjectStore(base, projectId));
        return switch (outcome) {
            case PlanArchiveRecovery.Done(var archived) -> new Outcome.Done(archived.isEmpty()
                    ? "no ended plan under plans/" : "archived " + archived);
            case PlanArchiveRecovery.Faulted(var archived, var faults) -> new Outcome.Failed(describe(faults,
                    archived));
        };
    }

    private static String describe(List<String> faults, List<String> archived) {
        var reason = String.join("; ", faults);
        return archived.isEmpty() ? reason : reason + "; archived " + archived;
    }
}
