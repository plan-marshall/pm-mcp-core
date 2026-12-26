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

import java.time.Instant;
import java.util.List;


import lombok.experimental.UtilityClass;

import de.cuioss.test.generator.Generators;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.OwnCall;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.ReferencesRecord.Phase;
import de.planmarshall.core.store.ReferencesRecord.Provenance;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;
import de.planmarshall.core.testing.generators.OwnCallGenerator;

/** The records the tests of the server-owned sections and of the review facts share. */
@UtilityClass
class SectionFixtures {

    /** A zero-width space, a hidden character of the class {@code format}. */
    static final String HIDDEN = "\u200B";

    static String words() {
        return Generators.letterStrings(10, 30).next();
    }

    static PlanTaskRecord.PlanTaskRecordBuilder task(String taskId, String deliverableId, Status status) {
        return PlanTaskRecord.builder().taskId(taskId).deliverableId(deliverableId).title(words())
                .profile(Profile.IMPLEMENTATION).status(status).dependsOn(List.of())
                .derivationDependsOn(List.of()).skills(List.of()).targetFiles(List.of())
                .steps(List.of(Step.builder().stepNumber(1).description(words()).status(StepStatus.PENDING)
                        .build()));
    }

    /** A completed task that recorded the given own calls. */
    static PlanTaskRecord completed(String taskId, String deliverableId, OwnCall.Recorded... calls) {
        return task(taskId, deliverableId, Status.COMPLETED).ownCalls(List.of(calls)).build();
    }

    static OwnCall.Recorded design(String decisionId) {
        return new OwnCall.Recorded(decisionId, OwnCallGenerator.design().build());
    }

    static OwnCall.Recorded shortcut(String decisionId, String sitePath) {
        return new OwnCall.Recorded(decisionId, OwnCallGenerator.shortcut(sitePath).build());
    }

    static UnplannedChange byTask(String path, String taskId) {
        return UnplannedChange.builder().path(path).provenance(Provenance.TASK).taskId(taskId)
                .phase(Phase.PHASE_5_EXECUTE).recordedAt(at()).build();
    }

    static UnplannedChange byLoopBack(String path, int round) {
        return UnplannedChange.builder().path(path).provenance(Provenance.LOOP_BACK).loopBackIteration(round)
                .phase(Phase.PHASE_5_EXECUTE).recordedAt(at()).build();
    }

    static UnplannedChange byRemediation(String path, RemediationRound remediation) {
        return UnplannedChange.builder().path(path).provenance(Provenance.LOOP_BACK).remediation(remediation)
                .phase(Phase.PHASE_5_EXECUTE).recordedAt(at()).build();
    }

    static UnplannedChange byFinalize(String path) {
        return UnplannedChange.builder().path(path).provenance(Provenance.FINALIZE)
                .phase(Phase.PHASE_6_FINALIZE).recordedAt(at()).build();
    }

    private static Instant at() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }
}
