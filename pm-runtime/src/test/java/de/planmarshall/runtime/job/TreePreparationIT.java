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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import de.planmarshall.core.build.NpmErrorParser;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.Build;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;
import de.planmarshall.core.store.ProjectEnrolment.HostTool;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;

/**
 * An npm project with one dependency, built by the npm and the git of this machine in a worktree the runner created
 * (PM-EXEC-4). The dependency is a directory of the project, so nothing is loaded from a registry; the home directory
 * and the cache of npm lie in the fixture.
 * <p>
 * Contract literals that stay: the descriptor and the lockfile of npm, the TAP output of the tests, the arguments of git
 * and the budget keys.
 */
@EnabledOnOs(OS.LINUX)
@EnableGeneratorController
@DisplayName("The preparation of a new worktree with the npm of this machine")
class TreePreparationIT {

    private static final Duration SETTLE_TIMEOUT = Duration.ofMinutes(2);
    private static final Scope WORKSPACE = new Scope(Scope.Type.WORKSPACE, null);

    private JobEnrolmentFixture fixture;
    private Map<String, String> environment;
    private SubprocessJobRunner runner;
    private Path tree;

    @BeforeEach
    void setUp() throws IOException, InterruptedException {
        var git = onPath("git");
        var npm = onPath("npm");
        assumeTrue(git.isPresent() && npm.isPresent() && onPath("node").isPresent(), "git, npm and node are installed");
        fixture = new JobEnrolmentFixture();
        var home = Files.createDirectories(fixture.beside.resolve("home"));
        environment = Map.of("PATH", System.getenv("PATH"), "HOME", home.toString(), "GIT_CONFIG_NOSYSTEM", "1",
                "npm_config_cache", home.resolve("cache").toString(), "npm_config_offline", "true",
                "npm_config_update_notifier", "false");
        project();
        var tools = Map.of(HostToolName.GIT, git.get(), HostToolName.NPM, npm.get());
        var npmTemplates = new TreeMap<String, Argv>();
        npmTemplates.put("module-tests", Argv.of("run", "test"));
        var build = new Build(Map.of(BuildSystem.NPM, npmTemplates), Map.of());
        var enrolment = JobEnrolmentFixture.withBuild(fixture.enrolment(), build);
        fixture.enrol(enrolment.toBuilder().hostTools(enrolment.hostTools().stream()
                .map(tool -> tools.containsKey(tool.name()) ? new HostTool(tool.name(), tools.get(tool.name()).toString(),
                        JobEnrolmentFixture.sha256(tools.get(tool.name())), null, null) : tool).toList()).build());
        runner = startedRunner();
        tree = fixture.root.resolve(".marshall/local/worktrees/plan");
        settled(JobId.Kind.GIT, "git:worktree-add", fixture.root, new JobRequest.HostToolCall(HostToolName.GIT,
                List.of("worktree", "add", "-b", "plan", tree.toString())));
    }

    private SubprocessJobRunner startedRunner() throws IOException {
        var home = fixture.beside.resolve("home");
        return SubprocessJobRunner.builder().base(fixture.base).lockManager(fixture.locks)
                .pipeline(fixture.pipeline(new RecordDefaultTemplates()))
                .launcher(new PmExecLauncher(FakePmExec.install(home, FakePmExec.Mode.REPORT)))
                .termination(new TerminationProtocol(ProcessGroupSignals.system()))
                .environment((job, jobId) -> environment).probeEnvironment((candidate, jobId) -> environment)
                .parser(new BuildOutputParser()).primitives(request -> Optional.empty()).build();
    }

    @AfterEach
    void tearDown() {
        if (fixture != null) {
            fixture.close();
        }
    }

    private static Optional<Path> onPath(String name) throws IOException {
        for (var directory : System.getenv("PATH").split(":")) {
            var file = Path.of(directory, name);
            if (Files.isExecutable(file)) {
                return Optional.of(file.toRealPath());
            }
        }
        return Optional.empty();
    }

    /** Commits the project; the fixture's own {@code .git} is no repository git can read. */
    private void project() throws IOException, InterruptedException {
        try (var files = Files.walk(fixture.root.resolve(".git"))) {
            for (var file : files.sorted((first, second) -> second.compareTo(first)).toList()) {
                Files.delete(file);
            }
        }
        write("package.json", """
                {"name":"app","version":"1.0.0","dependencies":{"dep":"file:dep"},"scripts":{"test":"node test.js"}}
                """);
        write("package-lock.json", """
                {"name":"app","version":"1.0.0","lockfileVersion":3,"requires":true,"packages":{
                  "":{"name":"app","version":"1.0.0","dependencies":{"dep":"file:dep"}},
                  "dep":{"version":"1.0.0"},"node_modules/dep":{"resolved":"dep","link":true}}}
                """);
        write("dep/package.json", "{\"name\":\"dep\",\"version\":\"1.0.0\",\"main\":\"index.js\"}");
        write("dep/index.js", "module.exports = 'it works';");
        write("test.js", """
                console.log('TAP version 13');
                console.log('ok 1 - ' + require('dep'));
                console.log('1..1\\n# tests 1\\n# pass 1\\n# fail 0');
                """);
        write(".gitignore", "node_modules/\n.marshall/\n");
        git("init", "--quiet", "--initial-branch=main");
        git("add", "--all");
        git("-c", "user.name=test", "-c", "user.email=test@example.invalid", "commit", "--quiet", "-m", "base");
    }

    private void write(String name, String content) throws IOException {
        var file = fixture.root.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private void git(String... arguments) throws IOException, InterruptedException {
        var command = new ProcessBuilder(Stream.concat(Stream.of("git"), Stream.of(arguments)).toList())
                .directory(fixture.root.toFile()).inheritIO();
        command.environment().keySet().removeIf(name -> name.startsWith("GIT_"));
        command.environment().putAll(environment);
        var process = command.start();
        assertTrue(process.waitFor(Duration.ofSeconds(30)), "git ends within its time");
        assertEquals(0, process.exitValue(), "git accepts the fixture's command");
    }

    private JobRecord settled(JobId.Kind kind, String budgetKey, Path directory, JobRequest.Target target) {
        var started = assertInstanceOf(JobRunner.StartResult.Started.class,
                runner.start(new JobRunner.StartRequest<>(kind, WORKSPACE, budgetKey, 60,
                        new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null),
                        new JobRequest(fixture.project, directory.toString(), Set.of(), Set.of(), target), null)),
                "the start answers a job");
        return runner.awaitSettled(started.jobId(), SETTLE_TIMEOUT).orElseThrow();
    }

    private JobRecord build() {
        return buildIn(tree);
    }

    private JobRecord buildIn(Path directory) {
        return settled(JobId.Kind.BUILD, "npm:module-tests", directory, new JobRequest.HostToolBuild("module-tests", null));
    }

    private JobRecordStore store() {
        return JobRecordStore.ofProject(fixture.base, fixture.project);
    }

    private List<Fate> preparations() {
        return store().records().stream().filter(job -> "npm:prepare".equals(job.budgetKey())).map(JobRecord::fate)
                .toList();
    }

    @Test
    @DisplayName("the build finds its dependency; a changed lockfile prepares once more, an unchanged one does not")
    void buildsInNewWorktree() throws Exception {
        var before = Files.exists(tree.resolve("node_modules"));
        var first = build();
        var second = build();
        var afterUnchanged = preparations();
        Files.writeString(tree.resolve("package-lock.json"), Files.readString(tree.resolve("package-lock.json")) + "\n");

        var third = build();

        assertAll(
                () -> assertFalse(before, "the new worktree has no dependencies"),
                () -> assertEquals(List.of(Fate.SUCCEEDED, Fate.SUCCEEDED, Fate.SUCCEEDED),
                        List.of(first.fate(), second.fate(), third.fate()), "every build found its dependency"),
                () -> assertEquals(List.of(Fate.SUCCEEDED), afterUnchanged, "one preparation served two builds"),
                () -> assertEquals(2, preparations().size(), "the changed lockfile prepared the tree once more"));
    }

    @Test
    @DisplayName("the checkout is prepared when it has no installation, and what npm installed fits after a start")
    void buildsInTheCheckout() throws Exception {
        var first = buildIn(fixture.root);
        var afterFirst = preparations();
        var mark = Files.writeString(fixture.root.resolve("node_modules/.kept"), "");
        runner = startedRunner();

        var second = buildIn(fixture.root);

        assertAll(
                () -> assertEquals(List.of(Fate.SUCCEEDED, Fate.SUCCEEDED), List.of(first.fate(), second.fate()),
                        "both builds found their dependency"),
                () -> assertEquals(List.of(Fate.SUCCEEDED), afterFirst, "the missing installation was made"),
                () -> assertEquals(1, preparations().size(), "the new runtime installs nothing"),
                () -> assertTrue(Files.exists(mark), "the directory is the one of before"));
    }

    @Test
    @DisplayName("a lockfile that does not fit its descriptor ends the build failed with what npm said")
    void failedPreparation() throws Exception {
        var descriptor = tree.resolve("package.json");
        Files.writeString(descriptor, Files.readString(descriptor).replace("\"dep\":\"file:dep\"",
                "\"dep\":\"file:dep\",\"extra\":\"file:extra\""));
        Files.createDirectory(tree.resolve("extra"));
        Files.writeString(tree.resolve("extra/package.json"), "{\"name\":\"extra\",\"version\":\"1.0.0\"}");

        var build = build();

        var log = assertInstanceOf(JobLog.Complete.class, new JobLog(store().logPath(build.jobId())).readWhole(0),
                "the log of the build can be read");
        var diagnostics = NpmErrorParser.parse(log.reading().jobOutput()).diagnostics();
        assertAll(
                () -> assertEquals(Fate.FAILED, build.fate(), "the build ended as failed"),
                () -> assertNull(build.spawnedAt(), "the build was never started"),
                () -> assertEquals(List.of(Fate.FAILED), preparations(), "its preparation failed"),
                () -> assertTrue(diagnostics.toString().contains("EUSAGE"), "its failure is the one of npm"));
    }
}
