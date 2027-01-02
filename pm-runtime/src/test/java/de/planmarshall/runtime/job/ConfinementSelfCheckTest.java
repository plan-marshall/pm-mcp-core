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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Egress;
import de.planmarshall.core.store.JobRecord.Seccomp;

/**
 * The confinement self-check runner (PM-SEC-5, Job Runtime § Confinement Self-Check): it starts the launcher's
 * {@code --self-check} mode under its fixture sets, reads its one result line and removes the self-check directory
 * again.
 * <p>
 * Contract literals that stay: the launcher's self-check mode, the environment of the check and the fixture paths.
 */
@EnabledOnOs(OS.LINUX)
@DisplayName("Confinement self-check runner")
class ConfinementSelfCheckTest {

    private static final Map<String, String> ENVIRONMENT = Map.of("PATH", "/usr/bin:/bin");

    @Test
    @DisplayName("the runner reads every check the fixture launcher establishes")
    void readsEveryCheck(@TempDir Path temp) throws Exception {
        var home = FakePmExec.installSelfCheck(temp.resolve("home"));
        var runner = new ConfinementSelfCheck(new PmExecLauncher(home));
        var run = temp.resolve("run");

        var result = runner.run(run, JobConfinement.none(), ENVIRONMENT);

        assertAll("the fixture launcher's checks are read",
                () -> assertTrue(result.filesystemEnforced(), "the filesystem check holds"),
                () -> assertTrue(result.egressEnforced(), "the egress and resolver checks hold"),
                () -> assertTrue(result.seccompEnforced(), "the seccomp check holds"),
                () -> assertTrue(result.gitMetadataEnforced(), "the git and withheld checks hold"),
                () -> assertTrue(result.positiveControlsHeld(), "every positive control held"),
                () -> assertEquals(Confinement.CONFINED, result.confinement(Confinement.CONFINED),
                        "the applied confinement stands"),
                () -> assertEquals(Egress.ENFORCED, result.egress(Egress.ENFORCED),
                        "the egress enforcement stands"),
                () -> assertEquals(Seccomp.ENFORCED, result.seccomp(Seccomp.ENFORCED),
                        "the seccomp enforcement stands"));
    }

    @Test
    @DisplayName("the check directory holds the fixture tree the two further pairs need")
    void theFixtureTreeIsWritten(@TempDir Path temp) throws Exception {
        var home = FakePmExec.installSelfCheckWithFixtures(temp.resolve("home"));
        var runner = new ConfinementSelfCheck(new PmExecLauncher(home));

        var result = runner.run(temp.resolve("run"), JobConfinement.none(), ENVIRONMENT);

        assertTrue(result.gitMetadataEnforced(), "the fixture launcher found its tree and passed");
    }

    @Test
    @DisplayName("the runner removes its self-check directory after the run")
    void removesTheDirectory(@TempDir Path temp) throws Exception {
        var home = FakePmExec.installSelfCheck(temp.resolve("home"));
        var runner = new ConfinementSelfCheck(new PmExecLauncher(home));
        var run = temp.resolve("run");

        runner.run(run, JobConfinement.none(), ENVIRONMENT);

        assertFalse(Files.exists(run.resolve("self-check")), "the self-check directory is removed again");
    }

    @Test
    @DisplayName("the self-check is killed when it outlives the configured budget")
    void budgetIsEnforced(@TempDir Path temp) throws Exception {
        var home = FakePmExec.installSelfCheck(temp.resolve("home"));
        var launcherPath = new PmExecLauncher(home).launcher();
        Files.writeString(launcherPath, "#!/bin/sh\nsleep 10\n");
        Files.setPosixFilePermissions(launcherPath, PosixFilePermissions.fromString("rwx------"));
        var runner = new ConfinementSelfCheck(new PmExecLauncher(home), Duration.ofMillis(150));
        var run = temp.resolve("run");
        var started = System.nanoTime();

        var refused = assertThrows(IOException.class, () -> runner.run(run, JobConfinement.none(), ENVIRONMENT),
                "a self-check over its budget fails the run");

        assertAll("the self-check budget is enforced",
                () -> assertTrue(refused.getMessage().contains("budget"), "the refusal names the budget"),
                () -> assertTrue(Duration.ofNanos(System.nanoTime() - started).toMillis() < 5_000,
                        "the run ends within the configured budget"));
    }

    @Test
    @DisplayName("a launcher that writes a second result line fails the run")
    void refusesASecondResultLine(@TempDir Path temp) throws Exception {
        var home = FakePmExec.installSelfCheckTwice(temp.resolve("home"));
        var runner = new ConfinementSelfCheck(new PmExecLauncher(home));
        var run = temp.resolve("run");

        assertThrows(IOException.class, () -> runner.run(run, JobConfinement.none(), ENVIRONMENT),
                "two result lines violate the one-line contract");
    }

    @Test
    @DisplayName("a launcher that refuses the self-check fails the run")
    void refusesAFailedLauncher(@TempDir Path temp) throws Exception {
        var home = FakePmExec.install(temp.resolve("home"), FakePmExec.Mode.EXIT_64);
        var runner = new ConfinementSelfCheck(new PmExecLauncher(home));
        var run = temp.resolve("run");

        assertThrows(IOException.class, () -> runner.run(run, JobConfinement.none(), ENVIRONMENT),
                "a launcher that exits 64 fails the self-check");
    }
}
