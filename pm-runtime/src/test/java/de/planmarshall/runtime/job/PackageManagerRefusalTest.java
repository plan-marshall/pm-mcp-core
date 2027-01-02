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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.core.config.EffectiveConfigKeys;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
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

    private static final Set<String> VERBS = EffectiveConfigKeys.buildVerbs();

    private JobEnrolmentFixture fixture;
    private ProjectEnrolment enrolment;

    @BeforeEach
    void enrol() throws IOException {
        fixture = new JobEnrolmentFixture();
        var templates = new TreeMap<String, Argv>();
        for (var verb : VERBS) {
            templates.put(verb, "mutation".equals(verb)
                    ? new Argv(List.of(new Argv.Literal("enrolled-command"),
                    new Argv.ChangeGroup(List.of("-Dtarget={changed_classes}"))))
                    : Argv.of("enrolled-command"));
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
    void lockfileRefusesEveryVerb(String lockfile, String manager) throws Exception {
        writePackageJson("{\"scripts\":{\"test\":\"jest\"}}");
        Files.writeString(fixture.root.resolve(lockfile), "");

        assertEveryVerbRefused(manager);
    }

    @Test
    @DisplayName("a packageManager field of pnpm refuses every verb with its name")
    void packageManagerFieldRefusesEveryVerb() throws Exception {
        writePackageJson("{\"scripts\":{\"test\":\"jest\"},\"packageManager\":\"pnpm@9.0.0\"}");

        assertEveryVerbRefused("pnpm");
    }

    @Test
    @DisplayName("the same package without a lockfile or field runs")
    void npmPackageWithoutIndicatorsRuns() throws Exception {
        writePackageJson("{\"scripts\":{\"test\":\"jest\"}}");
        var request = fixture.request(fixture.root.toString(), new HostToolBuild("verify", null));

        var outcome = fixture.verify(fixture.pipeline(), request);

        assertInstanceOf(JobVerification.Verified.class, outcome, "The npm package without indicators verifies");
    }

    // Contract: Corepack writes packageManager as npm@version for npm.
    @Test
    @DisplayName("a packageManager field naming npm changes nothing")
    void packageManagerNpmChangesNothing() throws Exception {
        writePackageJson("{\"packageManager\":\"npm@11.0.0\",\"scripts\":{\"test\":\"jest\"}}");
        var request = fixture.request(fixture.root.toString(), new HostToolBuild("verify", null));

        var outcome = fixture.verify(fixture.pipeline(), request);

        assertInstanceOf(JobVerification.Verified.class, outcome, "A packageManager naming npm still verifies");
    }

    @Test
    @DisplayName("a subfolder of a pnpm project is refused with pnpm's name")
    void subfolderOfPnpmProjectRefused() throws Exception {
        writePackageJson("{\"scripts\":{\"test\":\"jest\"}}");
        Files.writeString(fixture.root.resolve("pnpm-lock.yaml"), "");
        var subfolder = Files.createDirectories(fixture.root.resolve("packages/child"));
        var request = fixture.request(subfolder.toString(), new HostToolBuild("verify", null));

        assertPipelineRefused("pnpm", fixture.verify(fixture.pipeline(), request));
        assertFalse(Files.exists(fixture.root.resolve("package-lock.json")), "No package-lock file appears");
    }

    @Test
    @DisplayName("a declared workspace member of a pnpm workspace is refused")
    void workspaceMemberOfPnpmWorkspaceRefused() throws Exception {
        writePackageJson("{\"workspaces\":[\"packages/*\"]}");
        Files.writeString(fixture.root.resolve("pnpm-lock.yaml"), "");
        var subfolder = Files.createDirectories(fixture.root.resolve("packages/child"));
        Files.writeString(subfolder.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");
        var request = fixture.request(subfolder.toString(), new HostToolBuild("verify", null));

        assertPipelineRefused("pnpm", fixture.verify(fixture.pipeline(), request));
        assertFalse(Files.exists(fixture.root.resolve("package-lock.json")), "No package-lock file appears");
    }

    @Test
    @DisplayName("an independent npm subpackage still runs beside a pnpm root")
    void independentNpmSubpackageRuns() throws Exception {
        writePackageJson("{\"scripts\":{\"test\":\"jest\"}}");
        Files.writeString(fixture.root.resolve("pnpm-lock.yaml"), "");
        var subfolder = Files.createDirectories(fixture.root.resolve("packages/child"));
        Files.writeString(subfolder.resolve("package.json"), "{\"scripts\":{\"test\":\"jest\"}}");
        var request = fixture.request(subfolder.toString(), new HostToolBuild("verify", null));

        var outcome = fixture.verify(fixture.pipeline(), request);

        assertInstanceOf(JobVerification.Verified.class, outcome, "The independent npm subpackage verifies");
    }

    @Test
    @DisplayName("a symlinked yarn descriptor refuses every npm verb")
    void symlinkedYarnDescriptorRefused() throws Exception {
        Files.writeString(fixture.root.resolve("descriptor.base.json"), "{\"packageManager\":\"yarn@4.1.0\"}");
        Files.createSymbolicLink(fixture.root.resolve("package.json"), fixture.root.resolve("descriptor.base.json"));
        var request = fixture.request(fixture.root.toString(), new HostToolBuild("verify", null));

        assertPipelineRefused("yarn", fixture.verify(fixture.pipeline(), request));
    }

    @Test
    @DisplayName("an oversized descriptor refuses the npm job as unchecked")
    void oversizedDescriptorRefused() throws Exception {
        writePackageJson("{\"packageManager\":\"yarn@4.1.0\",\"padding\":\""
                + "a".repeat(1024 * 1024) + "\"}");
        var request = fixture.request(fixture.root.toString(), new HostToolBuild("verify", null));

        var outcome = fixture.verify(fixture.pipeline(), request);

        var refusal = assertInstanceOf(JobVerification.Refused.class, outcome,
                "The oversized descriptor refuses the npm job").refusal();
        assertAll(
                () -> assertEquals(Reason.VERB_NOT_SUPPORTED, refusal.reason(),
                        "The unchecked package manager is verb_not_supported"),
                () -> assertTrue(refusal.detail().contains("could not be checked"),
                        "The refusal says the package manager was unchecked"));
    }

    @Test
    @DisplayName("a scoped packageManager field with a version refuses the npm job")
    void scopedManagerFieldRefuses() throws Exception {
        writePackageJson("{\"packageManager\":\"@pnpm/exe@9\"}");
        var request = fixture.request(fixture.root.toString(), new HostToolBuild("verify", null));

        assertPipelineRefused("@pnpm/exe", fixture.verify(fixture.pipeline(), request));
    }

    @Test
    @DisplayName("arbitrary manager text leaves no line break and no repeated text in the refusal detail")
    void arbitraryManagerTextIsNotInDetail() throws Exception {
        writePackageJson("{\"packageManager\":\"x\\nWARN forged@1\"}");
        var request = fixture.request(fixture.root.toString(), new HostToolBuild("verify", null));

        var outcome = fixture.verify(fixture.pipeline(), request);

        var refusal = assertInstanceOf(JobVerification.Refused.class, outcome,
                "the arbitrary manager text refuses the npm job").refusal();
        assertAll(
                () -> assertEquals(Reason.VERB_NOT_SUPPORTED, refusal.reason(),
                        "arbitrary manager text is verb_not_supported"),
                () -> assertFalse(refusal.detail().contains("\n"), "the refusal detail has no line break"),
                () -> assertFalse(refusal.detail().contains("forged"),
                        "the refusal detail does not repeat the text"));
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("a refused npm job through the runner starts no process and records the code alone")
    void refusedJobThroughRunnerStartsNothing() throws Exception {
        writePackageJson("{\"packageManager\":\"pnpm@9.0.0\"}");
        var home = FakePmExec.install(fixture.base.resolve("home"), FakePmExec.Mode.REPORT);
        var runner = SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline()).launcher(new PmExecLauncher(home))
                .termination(new TerminationProtocol(ProcessGroupSignals.system()))
                .environment((job, jobId) -> Map.of("PATH", "/usr/bin:/bin"))
                .probeEnvironment((candidate, jobId) -> Map.of("PATH", "/usr/bin:/bin"))
                .parser(new BuildOutputParser()).primitives(request -> Optional.empty()).build();
        var scope = new JobRecord.Scope(JobRecord.Scope.Type.WORKSPACE, null);
        var request = fixture.request(fixture.root.toString(), new HostToolBuild("verify", null));

        var result = runner.start(new JobRunner.StartRequest<>(JobId.Kind.BUILD, scope, "npm:verify", 60,
                new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT, null), request, null));
        var store = JobRecordStore.ofProject(fixture.base, fixture.project);
        var jobRecord = store.records().getFirst();

        assertAll(
                () -> assertEquals(new JobRunner.StartResult.Refused("verb_not_supported"), result,
                        "the runner refuses the npm job"),
                () -> assertEquals(JobRecord.Fate.REFUSED, jobRecord.fate(),
                        "the job record records the refusal"),
                () -> assertNull(jobRecord.spawnedAt(), "nothing was started for the npm job"),
                () -> assertEquals("verb_not_supported", jobRecord.refusalReason(),
                        "the record carries the code alone"),
                () -> assertFalse(Files.exists(store.logPath(jobRecord.jobId())), "no job log was created"));
    }
}
