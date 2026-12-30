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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.Build;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;
import de.planmarshall.runtime.job.JobRefusal.Reason;
import de.planmarshall.runtime.job.JobRequest.HostToolBuild;

/**
 * Another package manager refuses every npm verb before anything starts (Domain Extensions § Commands a Project Names
 * Itself, the other-package-managers bullet). The literal verbs are the canonical build verb set contract and the
 * literal lockfiles and manager names are the specification's.
 */
@DisplayName("Other package manager job refusal")
class PackageManagerRefusalTest {

    // Contract: the canonical build verb set, prepare included.
    private static final List<String> VERBS = List.of("prepare", "clean", "compile", "test-compile", "module-tests",
            "integration-tests", "e2e", "coverage", "mutation", "benchmark", "quality-gate", "arch-gate", "verify",
            "install", "clean-install", "package");

    private JobEnrolmentFixture fixture;
    private ProjectEnrolment enrolment;

    @BeforeEach
    void enrol() throws IOException {
        fixture = new JobEnrolmentFixture();
        var templates = new TreeMap<String, Argv>();
        for (var verb : VERBS) {
            templates.put(verb, Argv.of("enrolled-command"));
        }
        var build = new Build(Map.of(BuildSystem.NPM, templates), Map.of());
        enrolment = fixture.enrol(JobEnrolmentFixture.withBuild(fixture.enrolment(), build));
    }

    @AfterEach
    void delete() {
        fixture.close();
    }

    private void writePackageJson(String json) throws IOException {
        Files.writeString(fixture.root.resolve("package.json"), json);
    }

    private void assertPipelineRefused(String manager, JobVerification outcome) {
        var refusal = assertInstanceOf(JobVerification.Refused.class, outcome,
                "The npm job is refused before launch").refusal();
        assertAll(
                () -> assertEquals(Reason.VERB_NOT_SUPPORTED, refusal.reason(), "The refusal is verb_not_supported"),
                () -> assertTrue(refusal.detail().contains(manager), "The refusal names the package manager"));
    }

    private void assertServerPrepareRefused(String manager) {
        var request = fixture.request(fixture.root.toString(), new HostToolBuild("prepare", null));
        var stage = ArgumentCheck.checkOwn(enrolment, JobEnrolmentFixture.NO_DEFAULTS, request, fixture.root);
        var refusal = assertInstanceOf(VerifyNotResolvePipeline.Stage.Failed.class, stage,
                "The server prepare is refused").refusal();
        assertAll(
                () -> assertEquals(Reason.VERB_NOT_SUPPORTED, refusal.reason(), "The refusal is verb_not_supported"),
                () -> assertTrue(refusal.detail().contains(manager), "The refusal names the package manager"));
    }

    private void assertEveryVerbRefused(String manager) {
        for (var verb : VERBS) {
            var request = fixture.request(fixture.root.toString(), new HostToolBuild(verb, null));
            assertPipelineRefused(manager, fixture.verify(fixture.pipeline(), request));
        }
        assertServerPrepareRefused(manager);
        assertFalse(Files.exists(fixture.root.resolve("package-lock.json")), "No package-lock file appears");
    }

    // Contract: the four lockfiles and their manager names of the specification.
    @ParameterizedTest(name = "{0} refuses as {1}")
    @CsvSource({"pnpm-lock.yaml,pnpm", "yarn.lock,yarn", "bun.lock,bun", "bun.lockb,bun"})
    @DisplayName("each lockfile refuses every verb with its manager's name")
    void lockfileRefusesEveryVerb(String lockfile, String manager) throws IOException {
        writePackageJson("{\"scripts\":{\"test\":\"jest\"}}");
        Files.writeString(fixture.root.resolve(lockfile), "");

        assertEveryVerbRefused(manager);
    }

    @Test
    @DisplayName("a packageManager field of pnpm refuses every verb with its name")
    void packageManagerFieldRefusesEveryVerb() throws IOException {
        writePackageJson("{\"scripts\":{\"test\":\"jest\"},\"packageManager\":\"pnpm@9.0.0\"}");

        assertEveryVerbRefused("pnpm");
    }

    @Test
    @DisplayName("the same package without a lockfile or field runs")
    void npmPackageWithoutIndicatorsRuns() throws IOException {
        writePackageJson("{\"scripts\":{\"test\":\"jest\"}}");
        var request = fixture.request(fixture.root.toString(), new HostToolBuild("verify", null));

        var outcome = fixture.verify(fixture.pipeline(), request);

        assertInstanceOf(JobVerification.Verified.class, outcome, "The npm package without indicators verifies");
    }

    // Contract: Corepack writes packageManager as npm@version for npm.
    @Test
    @DisplayName("a packageManager field naming npm changes nothing")
    void packageManagerNpmChangesNothing() throws IOException {
        writePackageJson("{\"packageManager\":\"npm@11.0.0\",\"scripts\":{\"test\":\"jest\"}}");
        var request = fixture.request(fixture.root.toString(), new HostToolBuild("verify", null));

        var outcome = fixture.verify(fixture.pipeline(), request);

        assertInstanceOf(JobVerification.Verified.class, outcome, "A packageManager naming npm still verifies");
    }
}
