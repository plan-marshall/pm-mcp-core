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

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.JobId;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The removal of the job-private directories of ended jobs (doc/specification/filesystem-layout/02-machine-runtime.adoc,
 * Job-Private Directories): the directory is removed, a link below the base keeps the directory and its target untouched,
 * and a symbolic-link base is the operator's trusted root and is followed like {@link OnboardingEntries} finds the
 * onboardings below it.
 */
@EnableGeneratorController
@DisplayName("Job-private directories")
class JobPrivateDirectoriesTest {

    @TempDir
    Path temp;

    private static JobId jobId() {
        return new JobId(RuntimeGenerators.jobIds(JobId.Kind.PROBE).next());
    }

    @Test
    @DisplayName("the directory of an ended job is removed")
    void removesTheEndedJobsDirectory() throws Exception {
        var base = temp.resolve("base");
        var jobId = jobId();
        var directory = base.resolve(JobPrivateDirectories.RUN_JOBS).resolve(jobId.value());
        Files.createDirectories(directory);
        Files.writeString(directory.resolve(words().next()), words().next());

        JobPrivateDirectories.remove(base, jobId);

        assertFalse(Files.exists(directory), "the ended job's directory is removed");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a link below the base keeps the directory and its target untouched")
    void keepsTheDirectoryBelowASymbolicLink() throws Exception {
        var base = temp.resolve("base");
        var target = temp.resolve("target");
        var jobId = jobId();
        var directory = target.resolve(jobId.value());
        Files.createDirectories(directory);
        var marker = directory.resolve(words().next());
        Files.writeString(marker, words().next());
        Files.createDirectories(base.resolve("run"));
        Files.createSymbolicLink(base.resolve(JobPrivateDirectories.RUN_JOBS), target);

        JobPrivateDirectories.remove(base, jobId);

        assertAll("a link below the base is not followed",
                () -> assertTrue(Files.isSymbolicLink(base.resolve(JobPrivateDirectories.RUN_JOBS)),
                        "the link below the base is kept"),
                () -> assertTrue(Files.exists(marker), "the link's target is untouched"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a symbolic-link base is followed and the directory is removed")
    void removesThroughASymbolicLinkBase() throws Exception {
        var real = temp.resolve("real-base");
        var linked = temp.resolve("linked-base");
        var jobId = jobId();
        var directory = real.resolve(JobPrivateDirectories.RUN_JOBS).resolve(jobId.value());
        Files.createDirectories(directory);
        Files.writeString(directory.resolve(words().next()), words().next());
        var keep = real.resolve(words().next());
        Files.writeString(keep, words().next());
        Files.createSymbolicLink(linked, real);

        JobPrivateDirectories.remove(linked, jobId);

        assertAll("a symbolic-link base is followed",
                () -> assertFalse(Files.exists(directory), "the ended job's directory is removed"),
                () -> assertTrue(Files.exists(keep), "the rest of the base is untouched"));
    }
}
