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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.spi.ChatCorePort;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.job.JobConfinementComposer;
import de.planmarshall.runtime.job.WorkerReadSet;
import de.planmarshall.runtime.job.WorkerStart;
import de.planmarshall.runtime.launch.ChatLaunch;
import de.planmarshall.runtime.launch.HarnessVerifier;
import de.planmarshall.runtime.launch.HeadlessBlock;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.launch.PromptComposer;
import de.planmarshall.runtime.launch.SkillSource;
import de.planmarshall.runtime.start.JobPrivateDirectories;
import de.planmarshall.runtime.worker.WorkerSupervisor.StartOutcome;

/**
 * The composed launch of one start (PM-WORK-3, Worker Launch): the landed {@link
 * de.planmarshall.runtime.launch.LaunchComposer} composes it from the role and the profile's block, the refusal path
 * records a failed composition, and the {@link WorkerStart} carries the project, the role's floor budget, the
 * harness's writable paths, the launch's role class and, for a plan-worktree start, the plan worktree.
 * <p>
 * The contract data of this test are: the fixture profile's harness id, executable, model and role name, the
 * composed prompt's heading, the refusal reason code and the role's floor budget. The project, plan, sha and
 * generation ids are the fixture's draws, not contracts.
 */
@EnableGeneratorController
@DisplayName("Worker supervisor launch")
class WorkerSupervisorLaunchTest {

    private static final SupervisorEnvironment.StartGuard OPEN_GUARD = SupervisorEnvironment.StartGuard.open();

    private static final SupervisorEnvironment.EligibilityGate OPEN_GATE =
            SupervisorEnvironment.EligibilityGate.open();

    @TempDir
    Path base;

    private SupervisorTestFixture fixture;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new SupervisorTestFixture(base);
    }

    @Test
    @DisplayName("the landed composer composes the launch from the role and the harness block")
    void composesThroughTheLandedComposer() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var outcome = start(role).getFirst();
        var generation = assertInstanceOf(StartOutcome.Started.class, outcome,
                "the launch starts a fresh worker").generation();
        var launch = fixture.starts.getFirst().launch();

        assertAll(
                () -> assertEquals(generation.generationId(), launch.generationId(),
                        "the launch carries the generation id"),
                () -> assertEquals(base.resolve("bin").resolve("claude").toString(), launch.argv().getFirst(),
                        "the enrolled executable starts the vector"),
                () -> assertEquals(fixture.workdir, launch.workingDirectory(),
                        "the launch runs in the fixture workdir"),
                () -> assertEquals("claude-sonnet-4", launch.model(), "the launch names the profile's model"),
                () -> assertEquals("implementer", launch.role(), "the launch names the role"),
                () -> assertTrue(launch.prompt().text().contains("## Contract envelope"),
                        "a fresh worker's prompt carries its one task's envelope"),
                () -> assertTrue(launch.deliveredSkills().stream()
                                .anyMatch(skill -> SupervisorTestFixture.ROLE_SKILL.equals(skill.uri())),
                        "the role skill is delivered in-band"));
    }

    @Test
    @DisplayName("a failed composition is recorded as prompt_composition_failed through the refusal path")
    void compositionFailureIsRecorded() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        var brokenSkills = (SkillSource) uri -> Optional.empty();
        var supervisor = new WorkerSupervisor(fixture.environment(OPEN_GUARD, OPEN_GATE, brokenSkills));

        var outcomes = supervisor.start(List.of(fixture.freshRequest(role)));

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        assertInstanceOf(StartOutcome.Declined.class, outcomes.getFirst(),
                                "a broken skill source refuses the launch").reason(),
                        "the refusal names the launch refusal"),
                () -> assertEquals(1, fixture.refusals.size(), "the failed launch is refused once"),
                () -> assertEquals("prompt_composition_failed", fixture.refusals.getFirst().reason().code(),
                        "the refusal names the prompt composition"),
                () -> assertTrue(fixture.starts.isEmpty(), "no worker is started for a refused launch"),
                () -> assertEquals(1, fixture.released.size(), "the refused launch returns its slot"));
    }

    @Test
    @DisplayName("the worker start carries the project, the role floor budget and the writable paths")
    void workerStartCarriesTheContracts() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        start(role);
        var start = fixture.starts.getFirst();
        var block = HeadlessBlock.of(fixture.profile);

        assertAll(
                () -> assertEquals(fixture.project, start.enrolment().projectId(),
                        "the start carries the fixture project"),
                () -> assertEquals(JobRecord.Scope.Type.PROJECT, start.scope().type(),
                        "the start scopes to the project"),
                () -> assertEquals("worker:implementer", start.budgetKey(), "the start keys its budget by worker role"),
                () -> assertEquals(60, start.budgetSeconds(), "the role's floor gives sixty seconds"),
                () -> assertEquals(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT,
                        start.budgetDerivation().kind(), "the budget derivation is the role floor"),
                () -> assertEquals(block.writablePaths(base.resolve("home")), start.writablePaths(),
                        "the start carries the block's writable paths"),
                () -> assertNull(start.egressProxy(), "a fresh start opens no egress proxy"));
    }

    @Test
    @DisplayName("a plan-worktree start carries the launch's role class and its working directory as plan worktree")
    void planWorktreeStartCarriesRoleClassAndWorktree() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        start(role);
        var start = fixture.starts.getFirst();

        assertAll(
                () -> assertEquals(RoleClass.WRITER, start.roleClass(), "the start carries the writer class"),
                () -> assertEquals(start.launch().workingDirectory(), start.planWorktree(),
                        "the plan worktree is the launch's workdir"));
    }

    @Test
    @DisplayName("a project-checkout start carries no plan worktree")
    void projectCheckoutStartCarriesNoWorktree() {
        var role = fixture.role(RoleClass.READ_ONLY, RoleForm.FRESH, 1);
        var request = new WorkerStartRequest(role, LaunchRequest.WorkdirKind.PROJECT_CHECKOUT, null,
                fixture.workdir, fixture.envelope(), false, List.of(), List.of(), "", null, null, null);

        new WorkerSupervisor(fixture.environment(OPEN_GUARD, OPEN_GATE)).start(List.of(request));
        var start = fixture.starts.getFirst();

        assertAll(
                () -> assertEquals(RoleClass.READ_ONLY, start.roleClass(),
                        "the start carries the read-only class"),
                () -> assertNull(start.planWorktree(), "a project-checkout start has no plan worktree"));
    }

    @Test
    @DisplayName("the generation id is the job id")
    void generationIdIsTheJobId() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var generation = assertInstanceOf(StartOutcome.Started.class, start(role).getFirst(),
                "the generation test starts a fresh worker").generation();

        assertAll(
                () -> assertEquals(generation.jobId().value(), generation.generationId(),
                        "the generation id is the job id"),
                () -> assertEquals(generation.generationId(),
                        fixture.starts.getFirst().launch().generationId(),
                        "the launch carries the same generation id"),
                () -> assertEquals(WorkerLifecycle.STARTING, generation.lifecycle(),
                        "a started generation begins starting"));
    }

    @Test
    @DisplayName("a batch of a chat's request between two others starts what is admitted in the order of the batch")
    void mixedBatchKeepsTheOrderOfTheBatch() throws Exception {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var chat = planChat();
        ChatCorePort port = createMock(ChatCorePort.class);
        replay(port);
        var otherWorktree = Files.createDirectories(base.resolve("other-worktree"));

        var outcomes = new WorkerSupervisor(fixture.environment(OPEN_GUARD, OPEN_GATE)).start(List.of(
                fixture.warmRequest(role, fixture.workdir), chatRequest(role, chat, port),
                fixture.warmRequest(role, otherWorktree)));

        assertEquals(2, outcomes.size(), "the role's count of one admits one other request");
        var first = assertInstanceOf(StartOutcome.Started.class, outcomes.getFirst(),
                "the first request of the batch is started").generation();
        var second = assertInstanceOf(StartOutcome.Started.class, outcomes.getLast(),
                "the chat's request is started beside it").generation();
        assertAll(
                () -> assertNull(first.chat(), "the first outcome is the role's own worker"),
                () -> assertEquals(fixture.workdir, first.workdir(), "the first other request is the admitted one"),
                () -> assertEquals(chat.chatId(), second.chat(), "the second outcome is the chat's worker"),
                () -> assertEquals(2, fixture.starts.size(), "the request over the count starts no worker"));
        verify(port);
    }

    @Test
    @DisplayName("a request the batch holds twice beside a chat's is started once where one is admitted")
    void repeatedRequestIsStartedOncePerAdmission() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        ChatCorePort port = createMock(ChatCorePort.class);
        replay(port);
        var repeated = fixture.warmRequest(role, fixture.workdir);

        var outcomes = new WorkerSupervisor(fixture.environment(OPEN_GUARD, OPEN_GATE))
                .start(List.of(repeated, repeated, chatRequest(role, planChat(), port)));

        assertAll(
                () -> assertEquals(2, outcomes.size(), "one of the repeated request and the chat's start"),
                () -> assertEquals(2, fixture.starts.size(), "the second place of the request starts no worker"));
        verify(port);
    }

    @Test
    @DisplayName("a chat's worker holds no place of the role's count: the role's own worker starts after it")
    void chatWorkerHoldsNoPlaceOfTheCount() {
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
        var chat = planChat();
        ChatCorePort port = createMock(ChatCorePort.class);
        replay(port);
        var supervisor = new WorkerSupervisor(fixture.environment(OPEN_GUARD, OPEN_GATE));
        var ofTheChat = supervisor.start(List.of(chatRequest(role, chat, port)));

        var ofTheRole = supervisor.start(List.of(fixture.warmRequest(role, fixture.workdir)));

        assertEquals(1, ofTheRole.size(), "the role's count of one still has its place");
        var chatWorker = assertInstanceOf(StartOutcome.Started.class, ofTheChat.getFirst(),
                "the chat's request is started").generation();
        var roleWorker = assertInstanceOf(StartOutcome.Started.class, ofTheRole.getFirst(),
                "the role's own request is started after it").generation();
        assertAll(
                () -> assertEquals(chat.chatId(), chatWorker.chat(), "the first worker is the chat's"),
                () -> assertNull(roleWorker.chat(), "the second worker is the role's own"),
                () -> assertEquals(2, supervisor.generations().size(), "both generations are registered"));
        verify(port);
    }

    @Test
    @DisplayName("a worker whose composed write set holds the harness executable is refused helper_writable")
    void executableInWriteSetIsRefusedHelperWritable() {
        fixture.profileDocument(fixture.baseDocument().replace(
                "\"writable_paths\": [\"~/.claude.json\", \"~/.claude/sessions\"]",
                "\"writable_paths\": [\"~/../bin\"]"));
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var outcomes = start(role);

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        assertInstanceOf(StartOutcome.Declined.class, outcomes.getFirst(),
                                "the start is declined").reason(), "the refusal is a launch refusal"),
                () -> assertEquals("helper_writable", fixture.refusals.getFirst().reason().code(),
                        "the refusal names helper_writable"),
                () -> assertTrue(fixture.refusals.getFirst().detail().contains(
                                fixture.base.resolve("bin").resolve("claude").toString()),
                        "the refusal names the executable path"),
                () -> assertTrue(fixture.starts.isEmpty(), "the launcher was not called"));
    }

    @Test
    @DisplayName("an executable whose link resolves into the write set is refused helper_writable")
    void linkedExecutableInWriteSetIsRefused() throws Exception {
        var real = Files.createDirectories(fixture.base.resolve("real"));
        Files.writeString(real.resolve("claude"), "#!/bin/sh\n");
        Files.createDirectories(fixture.base.resolve("bin"));
        Files.createSymbolicLink(fixture.base.resolve("bin").resolve("claude"), real.resolve("claude"));
        fixture.profileDocument(fixture.baseDocument().replace(
                "\"writable_paths\": [\"~/.claude.json\", \"~/.claude/sessions\"]",
                "\"writable_paths\": [\"~/../real\"]"));
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var outcomes = start(role);

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        assertInstanceOf(StartOutcome.Declined.class, outcomes.getFirst(),
                                "the start is declined").reason(), "the refusal is a launch refusal"),
                () -> assertEquals("helper_writable", fixture.refusals.getFirst().reason().code(),
                        "the refusal names helper_writable"),
                () -> assertTrue(fixture.starts.isEmpty(), "the launcher was not called"));
    }

    @Test
    @DisplayName("a write set holding the parent directory of a helper is refused helper_writable")
    void helperInWriteSetIsRefused() {
        fixture.profileDocument(fixture.baseDocument().replace(
                "\"writable_paths\": [\"~/.claude.json\", \"~/.claude/sessions\"]",
                "\"writable_paths\": [\"~/.cache/claude\"], \"helpers\": [{\"name\": \"rg\", "
                        + "\"paths\": [\"~/.cache/claude/bin/rg\"], \"variable\": null, \"host_tool\": null}]"));
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var outcomes = start(role);

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        assertInstanceOf(StartOutcome.Declined.class, outcomes.getFirst(),
                                "the start is declined").reason(), "the refusal is a launch refusal"),
                () -> assertEquals("helper_writable", fixture.refusals.getFirst().reason().code(),
                        "the refusal names helper_writable"),
                () -> assertTrue(fixture.refusals.getFirst().detail().contains("bin/rg"),
                        "the refusal names the helper path"),
                () -> assertTrue(fixture.starts.isEmpty(), "the launcher was not called"));
    }

    @Test
    @DisplayName("an enrolled host tool inside the composed write set is refused helper_writable")
    void hostToolInWriteSetIsRefused() throws Exception {
        var tools = Files.createDirectories(fixture.base.resolve("tools"));
        var tool = tools.resolve("rg");
        Files.writeString(tool, "#!/bin/sh\n");
        var digest = HarnessVerifier.digestExecutable(tool).orElseThrow();
        Files.writeString(fixture.base.resolve("host-tools.json"),
                "{\"format_version\":1,\"revision\":1,\"tools\":{\"rg\":{\"executable_path\":\""
                        + tool.toAbsolutePath() + "\",\"sha256\":\"" + digest
                        + "\",\"version\":\"1.0.0\",\"enrolled_at\":\"2026-12-30T00:00:00Z\"}}}");
        fixture.profileDocument(fixture.baseDocument()
                .replace("\"writable_paths\": [\"~/.claude.json\", \"~/.claude/sessions\"]",
                        "\"writable_paths\": [\"~/../tools\"]")
                .replace("\"data_home\": null,",
                        "\"data_home\": null, \"helpers\": [{\"name\": \"rg\", \"paths\": [\"~/.cache/claude/bin\"], "
                                + "\"variable\": \"CLAUDE_RIPGREP_PATH\", \"host_tool\": \"rg\"}],"));
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var outcomes = start(role);

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        assertInstanceOf(StartOutcome.Declined.class, outcomes.getFirst(),
                                "the start is declined").reason(), "the refusal is a launch refusal"),
                () -> assertEquals("helper_writable", fixture.refusals.getFirst().reason().code(),
                        "the refusal names helper_writable"),
                () -> assertTrue(fixture.refusals.getFirst().detail().contains(tool.toAbsolutePath().toString()),
                        "the refusal names the enrolled host tool path"),
                () -> assertTrue(fixture.starts.isEmpty(), "the launcher was not called"));
    }

    @Test
    @DisplayName("an absent helper whose parent link leads into the write set is refused helper_writable")
    void absentHelperThroughLinkIntoWriteSetIsRefused() throws Exception {
        Files.createDirectories(fixture.base.resolve("real"));
        var cache = Files.createDirectories(fixture.base.resolve("home/.cache"));
        Files.createSymbolicLink(cache.resolve("claude"), fixture.base.resolve("real"));
        fixture.profileDocument(fixture.baseDocument()
                .replace("\"writable_paths\": [\"~/.claude.json\", \"~/.claude/sessions\"]",
                        "\"writable_paths\": [\"~/../real\"]")
                .replace("\"data_home\": null,",
                        "\"data_home\": null, \"helpers\": [{\"name\": \"rg\", "
                                + "\"paths\": [\"~/.cache/claude/bin/rg\"], \"variable\": null, \"host_tool\": null}],"));
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var outcomes = start(role);

        assertAll(
                () -> assertEquals(WorkerStartRefusal.LAUNCH_REFUSED,
                        assertInstanceOf(StartOutcome.Declined.class, outcomes.getFirst(),
                                "the start is declined").reason(), "the refusal is a launch refusal"),
                () -> assertEquals("helper_writable", fixture.refusals.getFirst().reason().code(),
                        "the refusal names helper_writable"),
                () -> assertTrue(fixture.refusals.getFirst().detail().contains("bin/rg"),
                        "the refusal names the absent helper path"),
                () -> assertTrue(fixture.starts.isEmpty(), "the launcher was not called"));
    }

    @Test
    @DisplayName("a declared cache home is a directory of this worker alone, removed with its job directory")
    void cacheHomeIsPerWorkerAndRemovedWithTheJob() {
        fixture.profileDocument(fixture.baseDocument().replace("\"data_home\": null,",
                "\"data_home\": null, \"cache_home\": {\"variable\": \"XDG_CACHE_HOME\"},"));
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var outcome = start(role).getFirst();
        var launch = fixture.starts.getFirst().launch();
        var cache = launch.jobPrivateDirectory().resolve("cache");
        var before = Files.isDirectory(cache);

        JobPrivateDirectories.remove(fixture.base,
                JobId.parse(launch.generationId()).orElseThrow());

        assertAll(
                () -> assertInstanceOf(StartOutcome.Started.class, outcome, "the worker starts with its cache home"),
                () -> assertEquals(cache.toString(), launch.env().get("XDG_CACHE_HOME"),
                        "the variable names the worker's own cache directory"),
                () -> assertTrue(before, "the cache directory exists at the start"),
                () -> assertTrue(Files.notExists(cache), "the cache directory is gone after the job"));
    }

    @Test
    @DisplayName("a helper variable gets the enrolled host tool path and the path joins the read set")
    void helperVariableGetsEnrolledHostToolPathAndReadsIt(@TempDir Path toolDirectory) throws Exception {
        var tool = toolDirectory.resolve("rg");
        Files.writeString(tool, "#!/bin/sh\n");
        var digest = HarnessVerifier.digestExecutable(tool).orElseThrow();
        Files.writeString(fixture.base.resolve("host-tools.json"),
                "{\"format_version\":1,\"revision\":1,\"tools\":{\"rg\":{\"executable_path\":\""
                        + tool.toAbsolutePath() + "\",\"sha256\":\"" + digest
                        + "\",\"version\":\"1.0.0\",\"enrolled_at\":\"2026-12-30T00:00:00Z\"}}}");
        fixture.profileDocument(fixture.baseDocument().replace("\"data_home\": null,",
                "\"data_home\": null, \"helpers\": [{\"name\": \"rg\", \"paths\": [\"~/.cache/claude/bin\"], "
                        + "\"variable\": \"CLAUDE_RIPGREP_PATH\", \"host_tool\": \"rg\"}],"));
        var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);

        var outcome = start(role).getFirst();
        var start = fixture.starts.getFirst();
        var launch = start.launch();
        var projectRoot = Files.createDirectories(toolDirectory.resolve("project"));
        var enrolment = fixture.enrolment.toBuilder().projectRoot(projectRoot.toString()).build();
        var confinement = JobConfinementComposer.standard(fixture.base).forJob(enrolment,
                JobId.parse(launch.generationId()).orElseThrow(),
                WorkerReadSet.builder().home(fixture.base.resolve("home"))
                        .profileReadablePaths(start.readablePaths()).build(),
                start.writablePaths(), start.roleClass(), null, false);

        assertAll(
                () -> assertInstanceOf(StartOutcome.Started.class, outcome, "the worker starts with its helper"),
                () -> assertEquals(tool.toAbsolutePath().toString(), launch.env().get("CLAUDE_RIPGREP_PATH"),
                        "the variable names the enrolled host tool path"),
                () -> assertTrue(start.readablePaths().contains(tool.toAbsolutePath()),
                        "the host tool path joins the read set"),
                () -> assertTrue(confinement.readPaths().contains(tool.toAbsolutePath()),
                        "the composed read set retains the host tool path"));
    }

    private ChatCorePort.Chat planChat() {
        return new ChatCorePort.Chat(CoreGenerators.chatIds().next(),
                new ChatRecord.Subject(ChatRecord.SubjectKind.PLAN, fixture.plan),
                new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, fixture.plan));
    }

    /** A chat's start request as the binding builds it, primed with a core, so the port is never asked. */
    private WorkerStartRequest chatRequest(EffectiveRole role, ChatCorePort.Chat chat, ChatCorePort port) {
        var primed = new ChatCorePort.Core(Generators.letterStrings(20, 60).next(), 12, SupervisorTestFixture.NOW);
        return WorkerStartRequest.builder().role(role)
                .workdirKind(LaunchRequest.WorkdirKind.PLAN_WORKTREE).planId(fixture.plan).workdir(fixture.workdir)
                .writesFreeText(true).stateSkills(List.of(PromptComposer.CHAT)).domainSkills(List.of())
                .zeroToolPrompt("").chat(new ChatLaunch(chat, port, primed)).build();
    }

    private List<StartOutcome> start(EffectiveRole role) {
        return new WorkerSupervisor(fixture.environment(OPEN_GUARD, OPEN_GATE))
                .start(List.of(fixture.freshRequest(role)));
    }
}
