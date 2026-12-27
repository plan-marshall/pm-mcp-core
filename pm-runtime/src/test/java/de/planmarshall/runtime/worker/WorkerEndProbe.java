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

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.runtime.worker.WorkerSupervisor.StartOutcome;

/**
 * Drives the real end path of worker generations for a test of another package: it starts generations through the
 * supervisor of the worker fixture and ends them through one {@link WorkerEnding} that carries the test's end listener,
 * so a test of the upstream pool sees its registry told by the path the assembly wires.
 */
public final class WorkerEndProbe {

    private final SupervisorTestFixture fixture;
    private final SupervisorEnvironment environment;
    private final WorkerEnding ending;
    private final Map<String, WorkerGeneration> generations = new HashMap<>();

    /**
     * @param base     the runtime base of the worker fixture
     * @param listener the end listener the end path tells
     * @throws IOException if the fixture cannot be laid out
     */
    public WorkerEndProbe(Path base, WorkerEndListener listener) throws IOException {
        fixture = new SupervisorTestFixture(base);
        environment = fixture.environment(SupervisorEnvironment.StartGuard.open(),
                SupervisorEnvironment.EligibilityGate.open());
        ending = new WorkerEnding(environment, () -> false, () -> {
        }, listener);
    }

    /** @return the generation id of a newly started worker generation */
    public String start() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var generation = assertInstanceOf(StartOutcome.Started.class,
                new WorkerSupervisor(environment).start(List.of(fixture.freshRequest(role))).getFirst(),
                "the probe starts a fresh worker generation").generation();
        generations.put(generation.generationId(), generation);
        return generation.generationId();
    }

    /**
     * Ends a generation as a closed task does and completes the end as its exit does.
     *
     * @param generationId a generation this probe started
     */
    public void exit(String generationId) {
        var generation = Objects.requireNonNull(generations.get(generationId), "generation");
        ending.end(generation, EndCause.TASK_DONE);
        ending.exited(generation);
    }
}
