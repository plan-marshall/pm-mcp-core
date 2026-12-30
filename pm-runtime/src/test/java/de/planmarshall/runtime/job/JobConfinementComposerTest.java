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

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.jobIds;
import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.shortWords;
import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.ContainerEngine;
import de.planmarshall.runtime.log.RuntimeLogMessages;

/**
 * The composition of a job's confinement (PM-SEC-5): the write set of every kind but a worker and a probe holds the
 * project root, the enrolled caches, the temporary directory and the device nodes; a worker's project writes follow its
 * role class (a writer's plan worktree and {@code .marshall/local/temp/}, nothing of the project for a read-only or
 * zero-tool worker), and a worker leaves out a system temporary directory that equals or contains the project root; the
 * runtime base directory is never writable, never a worker's read path apart from its job-private directory, and
 * appears in the write set only as the project's daemon store or a worker's or a probe's data directory; a worker's
 * read set is the listed one, whose socket list carries its runtime socket; the session bus and, without the opt-in, the
 * container engine's sockets are denied for the enumerated kinds and on no job's socket list.
 * <p>
 * Contract literals that stay: the host directories {@code /tmp} and {@code /dev}, the well-known Docker sockets, the
 * layout of the runtime base ({@code projects}, {@code daemons}, {@code run/jobs}, {@code data},
 * {@code run/runtime.sock}), the protected tree {@code ~/.plan-marshall}, the variable names {@code GH_CONFIG_DIR} and
 * {@code DOCKER_HOST} with the {@code unix://} scheme. The user id of the session paths, the caches, the CLI and
 * harness directories, the job ids and the cache names below the base are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Job confinement composer")
class JobConfinementComposerTest {

    private static final Path TMP = Path.of("/tmp");
    private static final Path DEV = Path.of("/dev");

    @TempDir
    Path base;

    @TempDir
    Path project;

    @TempDir
    Path systemTemp;

    private int uid;
    private Path bus;
    private Path cache;
    private Path workerTemp;

    @BeforeEach
    void drawHost() {
        uid = Generators.integers(1000, 60000).next();
        bus = Path.of("/run/user/" + uid + "/bus");
        cache = absolute();
        workerTemp = absolute();
    }

    /**
     * The root is one no machine has: the composer looks its paths up, and macOS hands a lookup below {@code /home} to
     * its automounter.
     *
     * @return a generated absolute path outside the runtime base and the project
     */
    private static Path absolute() {
        return Path.of("/pm-absent", words().next(), "." + words().next(), words().next());
    }

    /** @return a generated plan worktree inside the project root */
    private Path planWorktree() {
        return project.resolve(words().next());
    }

    private JobConfinementComposer composer() {
        return new JobConfinementComposer(base, TMP, DEV, bus);
    }

    /**
     * @return a composer whose system temporary directory does not contain the project root, which a {@link TempDir}
     *         below {@code /tmp} would otherwise lie in
     */
    private JobConfinementComposer workerComposer() {
        return new JobConfinementComposer(base, workerTemp, DEV, bus);
    }

    private ProjectEnrolment enrolment(ContainerEngine engine, Map<String, String> variables) {
        return ConfinementFixture.enrolment(project, engine, List.of(cache.toString()), variables, List.of());
    }

    private static boolean under(Path root, Path path) {
        return path.toAbsolutePath().normalize().startsWith(root.toAbsolutePath().normalize());
    }

    /** @return the path with its symbolic links resolved, or its normalized form when it does not exist */
    private static Path realOrSelf(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException _) {
            return path.toAbsolutePath().normalize();
        }
    }

    @Nested
    @DisplayName("a build job")
    class Build {

        @Test
        @DisplayName("writes its project root, its caches, /tmp, /dev and its daemon store, and lists its read set")
        void writeSet() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());

            var enrolment = enrolment(null, Map.of());
            var confinement = composer().forJob(enrolment, job, List.of(), null, null, false);

            var daemonStore = BuildDaemonStore.path(base, enrolment.projectId(), List.of(project, cache, TMP, DEV));
            assertAll(
                    () -> assertTrue(confinement.writePaths().contains(project), "the project root is writable"),
                    () -> assertTrue(confinement.writePaths().contains(cache), "the enrolled cache is writable"),
                    () -> assertTrue(confinement.writePaths().contains(TMP), "the temporary directory is writable"),
                    () -> assertTrue(confinement.writePaths().contains(DEV), "the device nodes are writable"),
                    () -> assertTrue(confinement.writePaths().contains(daemonStore),
                            "the project's daemon store is writable"),
                    () -> assertTrue(confinement.listedReadSet(), "a build job uses a listed read set"),
                    () -> assertTrue(confinement.deniedPaths().isEmpty(), "a listed set needs no denied paths"),
                    () -> assertTrue(confinement.readPaths().contains(project), "the project root is readable"),
                    () -> assertTrue(confinement.readPaths().contains(daemonStore),
                            "the project's daemon store is readable"));
        }

        @Test
        @DisplayName("the base directory appears only as the daemon store, never as the root or a cache")
        void baseNeverWritable() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());

            var enrolment = enrolment(null, Map.of());
            var confinement = composer().forJob(enrolment, job, List.of(), null, null, false);

            assertAll(
                    () -> assertTrue(confinement.writePaths().stream()
                            .filter(path -> under(base, path))
                            .allMatch(path -> path.startsWith(base.resolve("projects").resolve(enrolment.projectId())
                                    .resolve("daemons"))), "below the base only the daemon store is writable"),
                    () -> assertFalse(confinement.writePaths().stream()
                            .anyMatch(path -> path.equals(Path.of(System.getProperty("user.home"),
                                    ".plan-marshall"))), "the ~/.plan-marshall tree is never writable"),
                    () -> assertFalse(confinement.writePaths().contains(base), "the base itself is never writable"));
        }

        @Test
        @DisplayName("a probe of a checkout's script writes its checkout and reads its job-private directory")
        void probeOfScript() {
            var job = new JobId(jobIds(JobId.Kind.PROBE).next());

            var confinement = composer().forProbe(job, project, List.of(cache), false, List.of());

            assertAll(
                    () -> assertTrue(confinement.writePaths().contains(project), "the probed checkout is writable"),
                    () -> assertTrue(confinement.writePaths().contains(cache), "the probe's cache is writable"),
                    () -> assertEquals(List.of(base.resolve("run/jobs").resolve(job.value())),
                            confinement.readPaths(), "the probe reads its job-private directory"));
        }

        @Test
        @DisplayName("a harness probe gets a data directory that exists and is writable")
        void harnessProbeData() {
            var job = new JobId(jobIds(JobId.Kind.PROBE).next());

            var confinement = composer().forProbe(job, null, List.of(), true, List.of());

            var data = base.resolve("run/jobs").resolve(job.value()).resolve("data");
            assertAll(
                    () -> assertTrue(Files.isDirectory(data), "the data directory of the probe exists"),
                    () -> assertTrue(confinement.writePaths().contains(data), "the data directory is writable"));
        }

        @Test
        @DisplayName("a probe's toolchain cache at or under the base is refused")
        void probeCacheUnderBaseRefused() {
            var job = new JobId(jobIds(JobId.Kind.PROBE).next());
            var probeCache = base.resolve(words().next());

            var confinement = composer().forProbe(job, project, List.of(probeCache), false, List.of());

            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(probeCache),
                            "the cache under the base is not writable"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("a probe job is refused by forJob, naming forProbe")
        void probeRefusedByForJob() {
            var job = new JobId(jobIds(JobId.Kind.PROBE).next());
            var confinementComposer = composer();
            var enrolment = enrolment(null, Map.of());

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> confinementComposer.forJob(enrolment, job, List.of(), null, null, false),
                    "a probe job must be refused by forJob");

            assertTrue(refusal.getMessage().contains("forProbe"), "the refusal names forProbe");
        }
    }

    @Nested
    @DisplayName("the script that sets a new tree up")
    class TreeSetupScript {

        private final Path tree = Path.of("/pm-absent/project/.marshall/local/worktrees/plan");
        private final Path root = Path.of("/pm-absent/project");

        private JobConfinement confinement(List<String> writePaths, Path temp) {
            var enrolment = ConfinementFixture.enrolment(root, null, writePaths, Map.of(), List.of());
            return new JobConfinementComposer(base, temp, DEV, bus).forTreeSetup(enrolment,
                    new JobId(jobIds(JobId.Kind.PROJECT_SCRIPT).next()), tree);
        }

        @Test
        @DisplayName("writes its tree, the temporary directory, the devices and the enrolled paths, never the checkout")
        void writeSet() {
            var inTree = tree.resolve(words().next());
            var inCheckout = root.resolve(words().next());

            var confinement = confinement(List.of(cache.toString(), inTree.toString(), inCheckout.toString(),
                    root.toString(), root.getParent().toString()), TMP);

            assertAll(
                    () -> assertEquals(Set.of(tree, cache, inTree, TMP, DEV), Set.copyOf(confinement.writePaths()),
                            "the checkout and what holds it are left out"),
                    () -> assertTrue(confinement.listedReadSet(), "the script uses a listed read set"),
                    () -> assertTrue(confinement.readPaths().contains(root), "the checkout stays readable"),
                    () -> assertEquals(List.of(), confinement.socketPaths(), "the script reaches no socket"));
        }

        @Test
        @DisplayName("does not write an enrolled path in its tree that a link leads into the checkout")
        void linkIntoCheckout(@TempDir Path directory) throws Exception {
            var checkout = Files.createDirectory(directory.toRealPath().resolve("checkout"));
            var worktree = Files.createDirectories(checkout.resolve(".marshall/local/worktrees/plan"));
            var source = Files.createDirectory(checkout.resolve("src"));
            var link = Files.createSymbolicLink(worktree.resolve("cache"), source);
            var enrolment = ConfinementFixture.enrolment(checkout, null, List.of(link.toString()), Map.of(), List.of());

            var confinement = composer().forTreeSetup(enrolment,
                    new JobId(jobIds(JobId.Kind.PROJECT_SCRIPT).next()), worktree);

            assertFalse(confinement.writePaths().contains(link), "the link into the checkout is left out");
        }

        @Test
        @DisplayName("cannot write the link file of its tree, which lies among what it writes")
        void gitMetadata(@TempDir Path directory) throws Exception {
            var checkout = Files.createDirectory(directory.toRealPath().resolve("checkout"));
            var worktree = Files.createDirectories(checkout.resolve(".marshall/local/worktrees/plan"));
            var entry = Files.createDirectories(checkout.resolve(".git/worktrees/plan"));
            Files.writeString(entry.resolve("commondir"), "../..\n");
            Files.writeString(entry.resolve("gitdir"), worktree.resolve(".git") + "\n");
            Files.writeString(worktree.resolve(".git"), "gitdir: " + entry + "\n");
            var enrolment = ConfinementFixture.enrolment(checkout, null, List.of(), Map.of(), List.of());

            var confinement = composer().forTreeSetup(enrolment,
                    new JobId(jobIds(JobId.Kind.PROJECT_SCRIPT).next()), worktree);

            assertAll(
                    () -> assertTrue(confinement.writePaths().contains(worktree), "the script writes its tree"),
                    () -> assertTrue(confinement.readOnlyPaths().contains(worktree.resolve(".git")),
                            "the link file of the tree is read-only"));
        }

        @Test
        @DisplayName("does not write a temporary directory that holds the project")
        void projectBelowTemp() {
            var confinement = confinement(List.of(), root.getParent());

            assertEquals(Set.of(tree, DEV), Set.copyOf(confinement.writePaths()), "the temporary directory is left out");
        }

        @Test
        @DisplayName("is refused an enrolled path that overlaps the store of the runtime")
        void overlapsStore() {
            var paths = List.of(base.toString());

            assertThrows(IllegalArgumentException.class, () -> confinement(paths, TMP),
                    "a write path of the store is refused");
        }

        @Test
        @DisplayName("is refused a checkout that holds the store of the runtime or lies in a protected tree")
        void checkoutOverlapsStore() {
            var home = Path.of(System.getProperty("user.home"));
            for (var checkout : List.of(base.getParent(), base, base.resolve("checkout"),
                    home.resolve(".plan-marshall/checkout"))) {
                var enrolment = ConfinementFixture.enrolment(checkout, null, List.of(), Map.of(), List.of());
                var job = new JobId(jobIds(JobId.Kind.PROJECT_SCRIPT).next());
                var composer = composer();
                var worktree = checkout.resolve(".marshall/local/worktrees/plan");

                var refusal = assertThrows(IllegalArgumentException.class,
                        () -> composer.forTreeSetup(enrolment, job, worktree), "the checkout is refused");

                assertTrue(refusal.getMessage().contains("project_root"), "the refusal names the checkout");
            }
        }
    }

    @Nested
    @DisplayName("the job kinds differ")
    class Kinds {

        @Test
        @DisplayName("a ci job writes its CLI configuration directory and no daemon store")
        void ciJob() {
            var job = new JobId(jobIds(JobId.Kind.CI).next());
            var configDirectory = absolute();

            var confinement = composer().forJob(
                    enrolment(null, Map.of("GH_CONFIG_DIR", configDirectory.toString())), job, List.of(), null, null, false);

            assertAll(
                    () -> assertTrue(confinement.writePaths().contains(configDirectory),
                            "the CLI configuration directory is writable"),
                    () -> assertTrue(confinement.writePaths().stream()
                                    .noneMatch(path -> path.startsWith(base.resolve("projects"))),
                            "a ci job writes no daemon store"));
        }

        @Test
        @DisplayName("a git job writes the daemon store only when it runs repository hooks")
        void gitJob() {
            var job = new JobId(jobIds(JobId.Kind.GIT).next());
            var enrolment = enrolment(null, Map.of());

            var withoutHooks = composer().forJob(enrolment, job, List.of(), null, null, false);
            var withHooks = composer().forJob(enrolment, job, List.of(), null, null, true);

            assertAll(
                    () -> assertFalse(withoutHooks.writePaths().stream()
                                    .anyMatch(path -> path.startsWith(base.resolve("projects"))),
                            "without hooks no daemon store is writable"),
                    () -> assertTrue(withHooks.writePaths().stream()
                                    .anyMatch(path -> path.startsWith(base.resolve("projects"))),
                            "with hooks the daemon store is writable"));
        }

    }

    @Nested
    @DisplayName("the write set of a worker follows its role class")
    class WorkerWriteSet {

        /** The sub-path of the project a writer writes, the specification's contract literal. */
        private static final String PROJECT_TEMP = ".marshall/local/temp";

        private List<Path> projectWrites(JobConfinement confinement) {
            return confinement.writePaths().stream().filter(path -> under(project, path)).toList();
        }

        private ProjectEnrolment enrolmentWith(Path insideRoot) {
            return ConfinementFixture.enrolment(project, null, List.of(cache.toString(), insideRoot.toString()),
                    Map.of(), List.of());
        }

        @Test
        @DisplayName("a worker reads its job-private directory and the runtime socket and writes its data directory")
        void readsJobPrivateAndWritesData() {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var harnessPath = absolute();

            var confinement = workerComposer().forJob(enrolment(null, Map.of()), job, List.of(harnessPath),
                    RoleClass.WRITER, planWorktree(), false);

            var jobPrivate = base.resolve("run/jobs").resolve(job.value());
            assertAll(
                    () -> assertTrue(confinement.writePaths().contains(jobPrivate.resolve("data")),
                            "the worker's data directory is writable"),
                    () -> assertTrue(confinement.writePaths().contains(harnessPath),
                            "the harness path is writable"),
                    () -> assertTrue(confinement.writePaths().contains(workerTemp),
                            "the temporary directory is writable"),
                    () -> assertTrue(confinement.writePaths().contains(DEV), "the device nodes are writable"),
                    () -> assertTrue(confinement.readPaths().contains(jobPrivate),
                            "the job-private directory is readable"),
                    () -> assertTrue(confinement.socketPaths().contains(base.resolve("run/runtime.sock")),
                            "the runtime socket is on the socket list"),
                    () -> assertFalse(confinement.readPaths().contains(base.resolve("run/runtime.sock")),
                            "the runtime socket is no read path"));
        }

        @Test
        @DisplayName("a writer writes its plan worktree and .marshall/local/temp/, not the root or a sibling worktree")
        void writerWritesItsWorktree() {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var worktree = planWorktree();
            var sibling = project.resolve(worktree.getFileName() + "-sibling");

            var confinement = composer().forJob(enrolment(null, Map.of()), job, List.of(), RoleClass.WRITER,
                    worktree, false);

            assertAll(
                    () -> assertTrue(confinement.writePaths().contains(worktree), "the plan worktree is writable"),
                    () -> assertTrue(confinement.writePaths().contains(project.resolve(PROJECT_TEMP)),
                            "the project's temp directory is writable"),
                    () -> assertFalse(confinement.writePaths().contains(project),
                            "the project root is not writable"),
                    () -> assertTrue(confinement.writePaths().stream().noneMatch(path -> under(sibling, path)),
                            "a sibling plan worktree is not writable"),
                    () -> assertEquals(Set.of(worktree, project.resolve(PROJECT_TEMP)),
                            Set.copyOf(projectWrites(confinement)), "worktree and temp are the only project writes"));
        }

        @Test
        @DisplayName("a writer without a plan worktree writes only .marshall/local/temp/ of the project")
        void writerWithoutWorktree() {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());

            var confinement = composer().forJob(enrolment(null, Map.of()), job, List.of(), RoleClass.WRITER, null,
                    false);

            assertEquals(List.of(project.resolve(PROJECT_TEMP)), projectWrites(confinement),
                    "temp is the only project write without a worktree");
        }

        /** Composes a writer's set with one further {@code write_paths} entry beside the cache. */
        private JobConfinement writerWith(Path entry, Path worktree) {
            var enrolment = ConfinementFixture.enrolment(project, null, List.of(cache.toString(), entry.toString()),
                    Map.of(), List.of());
            return composer().forJob(enrolment, new JobId(jobIds(JobId.Kind.LLM).next()), List.of(),
                    RoleClass.WRITER, worktree, false);
        }

        private static void assertRefusalNames(Path entry) {
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED.resolveIdentifierString());
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, entry.toString());
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a writer's entry inside the worktree that is a link into the checkout is left out and named")
        void writerDropsALinkIntoTheCheckout() throws Exception {
            var worktree = Files.createDirectories(planWorktree());
            var target = Files.createDirectories(project.resolve("target-" + words().next()));
            var link = Files.createSymbolicLink(worktree.resolve("link-" + words().next()), target);

            var confinement = writerWith(link, worktree);

            assertAll("the link opens no way into the checkout",
                    () -> assertFalse(confinement.writePaths().contains(link), "the link entry is left out"),
                    () -> assertTrue(confinement.writePaths().contains(worktree), "the worktree stays writable"),
                    () -> assertTrue(Files.isSymbolicLink(link), "the operator's link entry is untouched"));
            assertRefusalNames(link);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a writer's entry inside the worktree that is a link to the project root is left out and named")
        void writerDropsALinkToTheProjectRoot() throws Exception {
            var worktree = Files.createDirectories(planWorktree());
            var link = Files.createSymbolicLink(worktree.resolve("link-" + words().next()), project);

            var confinement = writerWith(link, worktree);

            assertFalse(confinement.writePaths().contains(link), "the link to the root is left out");
            assertRefusalNames(link);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a writer's entry of the checkout that is a link into the worktree is left out and named")
        void writerDropsALinkOfTheCheckoutIntoTheWorktree() throws Exception {
            var worktree = Files.createDirectories(planWorktree());
            var target = Files.createDirectories(worktree.resolve("target-" + words().next()));
            var link = Files.createSymbolicLink(project.resolve("link-" + words().next()), target);

            var confinement = writerWith(link, worktree);

            assertFalse(confinement.writePaths().contains(link), "the entry outside the worktree is left out");
            assertRefusalNames(link);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a link that names itself many times over does not hold up the start of a worker")
        void aCyclicLinkEndsTheResolution() throws Exception {
            var worktree = Files.createDirectories(planWorktree());
            // a short word: macOS refuses a link target of more than 1,024 characters
            var name = "loop-" + shortWords().next();
            var link = Files.createSymbolicLink(worktree.resolve(name),
                    Path.of(String.join("/", Collections.nCopies(60, name))));

            var confinement = assertTimeoutPreemptively(Duration.ofSeconds(20), () -> writerWith(link, worktree),
                    "the resolution ends with its link budget");

            assertTrue(confinement.writePaths().contains(worktree), "the worktree stays writable");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a writer's entry below a link of the worktree is judged by its longest existing ancestor")
        void writerDropsAMissingPathBelowALink() throws Exception {
            var worktree = Files.createDirectories(planWorktree());
            var target = Files.createDirectories(project.resolve("target-" + words().next()));
            var link = Files.createSymbolicLink(worktree.resolve("link-" + words().next()), target);
            var missing = link.resolve(words().next());

            var confinement = writerWith(missing, worktree);

            assertFalse(confinement.writePaths().contains(missing), "the path below the link is left out");
            assertRefusalNames(missing);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a writer's link of the worktree to a checkout directory that does not exist yet is left out")
        void writerDropsALinkWithoutATarget() throws Exception {
            var worktree = Files.createDirectories(planWorktree());
            var second = Files.createSymbolicLink(worktree.resolve("second-" + words().next()),
                    project.resolve("target-" + words().next()));
            var first = Files.createSymbolicLink(worktree.resolve("first-" + words().next()), second.getFileName());

            var confinement = writerWith(first, worktree);

            assertFalse(confinement.writePaths().contains(first), "the link without a target is left out");
            assertRefusalNames(first);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a writer's link that climbs out of a linked directory is judged where the kernel ends up")
        void writerDropsALinkThatClimbsOutOfALinkedDirectory() throws Exception {
            var worktree = Files.createDirectories(planWorktree());
            var target = Files.createDirectories(project.resolve("target-" + words().next()));
            var step = Files.createSymbolicLink(worktree.resolve("step-" + words().next()), target);
            var link = Files.createSymbolicLink(worktree.resolve("link-" + words().next()),
                    step.getFileName().resolve("..").resolve("absent-" + words().next()));

            var confinement = writerWith(link, worktree);

            assertFalse(confinement.writePaths().contains(link), "the climbing link is left out");
            assertRefusalNames(link);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a writer's link of the worktree that leads out of the project is left out")
        void writerDropsALinkOutOfTheProject(@TempDir Path elsewhere) throws Exception {
            var worktree = Files.createDirectories(planWorktree());
            var link = Files.createSymbolicLink(worktree.resolve("link-" + words().next()), elsewhere);

            var confinement = writerWith(link, worktree);

            assertFalse(confinement.writePaths().contains(link), "the link out of the project is left out");
            assertRefusalNames(link);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a writer keeps a link to a directory of the same worktree and a plain directory of it")
        void writerKeepsALinkInsideTheWorktree() throws Exception {
            var worktree = Files.createDirectories(planWorktree());
            var plain = Files.createDirectories(worktree.resolve("plain-" + words().next()));
            var link = Files.createSymbolicLink(worktree.resolve("link-" + words().next()), plain);
            var enrolment = ConfinementFixture.enrolment(project, null,
                    List.of(cache.toString(), plain.toString(), link.toString()), Map.of(), List.of());

            var confinement = composer().forJob(enrolment, new JobId(jobIds(JobId.Kind.LLM).next()), List.of(),
                    RoleClass.WRITER, worktree, false);

            assertAll("both stay inside the worktree",
                    () -> assertTrue(confinement.writePaths().contains(link), "the link inside the worktree is kept"),
                    () -> assertTrue(confinement.writePaths().contains(plain), "the plain directory is kept"));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED.resolveIdentifierString());
        }

        @Test
        @DisplayName("a writer drops a write_paths entry inside the project root outside its worktree and temp")
        void writerDropsInsideRootEntry() {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var inside = project.resolve("outside-" + words().next());

            var confinement = composer().forJob(enrolmentWith(inside), job, List.of(), RoleClass.WRITER,
                    planWorktree(), false);

            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(inside),
                            "an inside-root entry outside the worktree is dropped"),
                    () -> assertTrue(confinement.writePaths().contains(cache),
                            "the outside-root write path is writable"));
            assertRefusalNames(inside);
        }

        @Test
        @DisplayName("a writer keeps a write_paths entry inside its plan worktree or the project temp")
        void writerKeepsInsideRootEntryUnderWorktreeOrTemp() {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var worktree = planWorktree();
            var inWorktree = worktree.resolve(words().next());
            var inTemp = project.resolve(PROJECT_TEMP).resolve(words().next());
            var enrolment = ConfinementFixture.enrolment(project, null,
                    List.of(cache.toString(), inWorktree.toString(), inTemp.toString()), Map.of(), List.of());

            var confinement = composer().forJob(enrolment, job, List.of(), RoleClass.WRITER, worktree, false);

            assertAll(
                    () -> assertTrue(confinement.writePaths().contains(inWorktree),
                            "an entry inside the worktree is kept"),
                    () -> assertTrue(confinement.writePaths().contains(inTemp),
                            "an entry inside the project temp is kept"));
        }

        @Test
        @DisplayName("a writer drops a write_paths entry that contains the project root and the one inside it")
        void writerDropsEntryContainingRoot() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var nestedRoot = Files.createDirectories(project.resolve(words().next()));
            var inside = nestedRoot.resolve("outside-" + words().next());
            var enrolment = ConfinementFixture.enrolment(nestedRoot, null,
                    List.of(cache.toString(), project.toString(), inside.toString()), Map.of(), List.of());

            var confinement = composer().forJob(enrolment, job, List.of(), RoleClass.WRITER,
                    nestedRoot.resolve(words().next()), false);

            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(project),
                            "the entry containing the root is dropped"),
                    () -> assertFalse(confinement.writePaths().contains(inside),
                            "the inside-root entry outside the worktree is dropped"),
                    () -> assertTrue(confinement.writePaths().contains(cache),
                            "the outside-root entry is kept"));
        }

        @ParameterizedTest(name = "a {0} worker")
        @EnumSource(value = RoleClass.class, names = {"READ_ONLY", "ZERO_TOOL"})
        @DisplayName("a non-writer holds no project path and keeps only the write_paths outside the root")
        void nonWriterWritesNoProjectPath(RoleClass roleClass) {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var inside = project.resolve(words().next());

            var confinement = workerComposer().forJob(enrolmentWith(inside), job, List.of(), roleClass, null, false);

            assertAll(
                    () -> assertEquals(List.of(), projectWrites(confinement),
                            "no write-set entry lies inside the project"),
                    () -> assertFalse(confinement.writePaths().contains(inside),
                            "the inside-root write path is dropped"),
                    () -> assertTrue(confinement.writePaths().contains(cache),
                            "the outside-root write path is kept"),
                    () -> assertTrue(confinement.writePaths().contains(workerTemp),
                            "the temporary directory stays writable"));
        }

        @ParameterizedTest(name = "a {0} worker")
        @EnumSource(RoleClass.class)
        @DisplayName("a worker leaves out a system temporary directory that contains the project root")
        void workerOmitsTempContainingRoot(RoleClass roleClass) {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var containing = project.getParent();
            var confinementComposer = new JobConfinementComposer(base, containing, DEV, bus);

            var confinement = confinementComposer.forJob(enrolment(null, Map.of()), job, List.of(), roleClass, null,
                    false);

            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(containing),
                            "the temp directory holding the root is left out"),
                    () -> assertTrue(confinement.writePaths().stream().noneMatch(project::startsWith),
                            "no write-set entry contains the project root"),
                    () -> assertTrue(confinement.writePaths().contains(DEV), "the device nodes stay writable"));
        }

        @ParameterizedTest(name = "a {0} worker")
        @EnumSource(RoleClass.class)
        @DisplayName("a worker leaves out a system temporary directory that is the project root")
        void workerOmitsTempEqualToRoot(RoleClass roleClass) {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var confinementComposer = new JobConfinementComposer(base, project, DEV, bus);

            var confinement = confinementComposer.forJob(enrolment(null, Map.of()), job, List.of(), roleClass, null,
                    false);

            assertFalse(confinement.writePaths().contains(project),
                    "a temp directory equal to the root is left out");
        }

        @Test
        @DisplayName("a build job keeps a system temporary directory that contains the project root")
        void buildJobKeepsTempContainingRoot() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var containing = project.getParent();
            var confinementComposer = new JobConfinementComposer(base, containing, DEV, bus);

            var confinement = confinementComposer.forJob(enrolment(null, Map.of()), job, List.of(), null, null,
                    false);

            assertTrue(confinement.writePaths().contains(containing),
                    "a build job keeps the temp directory holding the root");
        }

        @ParameterizedTest(name = "a {0} worker")
        @EnumSource(value = RoleClass.class, names = {"READ_ONLY", "ZERO_TOOL"})
        @DisplayName("a non-writer drops a write_paths entry that contains the project root")
        void nonWriterDropsEntryContainingRoot(RoleClass roleClass) throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var nestedRoot = Files.createDirectories(project.resolve(words().next()));
            var enrolment = ConfinementFixture.enrolment(nestedRoot, null,
                    List.of(cache.toString(), project.toString()), Map.of(), List.of());

            var confinement = composer().forJob(enrolment, job, List.of(), roleClass, null, false);

            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(project),
                            "the entry containing the root is dropped"),
                    () -> assertTrue(confinement.writePaths().stream().noneMatch(path -> under(nestedRoot, path)),
                            "no write-set entry lies inside the root"),
                    () -> assertTrue(confinement.writePaths().contains(cache),
                            "the unrelated outside-root entry is kept"));
        }

        @ParameterizedTest(name = "a {0} worker")
        @EnumSource(RoleClass.class)
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a project root reached through a symlink into the system temp grants no entry containing it")
        void workerOmitsTempWhenRootIsReachedThroughASymlink(RoleClass roleClass) throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var realProject = Files.createDirectories(systemTemp.resolve(words().next()));
            var projectLink = Files.createSymbolicLink(project.resolve(words().next()), realProject);
            var enrolment = ConfinementFixture.enrolment(projectLink, null, List.of(), Map.of(), List.of());
            var confinementComposer = new JobConfinementComposer(base, systemTemp, DEV, bus);

            var confinement = confinementComposer.forJob(enrolment, job, List.of(), roleClass, null, false);

            var realRoot = realOrSelf(projectLink);
            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(systemTemp),
                            "the temp directory holding the real root is left out"),
                    () -> assertTrue(confinement.writePaths().stream()
                                    .noneMatch(path -> realRoot.startsWith(realOrSelf(path))),
                            "no write entry contains the project root"));
        }

        @ParameterizedTest(name = "a {0} worker")
        @EnumSource(RoleClass.class)
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a system temp directory linked to the project's holder grants no entry containing it")
        void workerOmitsTempWhenSystemTempIsASymlink(RoleClass roleClass) throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var realProject = Files.createDirectories(systemTemp.resolve(words().next()));
            var linkedTemp = Files.createSymbolicLink(project.resolve(words().next()), systemTemp);
            var enrolment = ConfinementFixture.enrolment(realProject, null, List.of(), Map.of(), List.of());
            var confinementComposer = new JobConfinementComposer(base, linkedTemp, DEV, bus);

            var confinement = confinementComposer.forJob(enrolment, job, List.of(), roleClass, null, false);

            var realRoot = realOrSelf(realProject);
            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(linkedTemp),
                            "the linked temp directory is left out of the write set"),
                    () -> assertTrue(confinement.writePaths().stream()
                                    .noneMatch(path -> realRoot.startsWith(realOrSelf(path))),
                            "no write entry contains the project root"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a build job keeps the system temporary directory in both symlinked layouts")
        void buildJobKeepsSystemTempInSymlinkedLayouts() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var reachedThroughALink = Files.createDirectories(systemTemp.resolve(words().next()));
            var link = words().next();
            var linkedRoot = Files.createSymbolicLink(project.resolve("root-" + link), reachedThroughALink);
            var linkedTemp = Files.createSymbolicLink(project.resolve("temp-" + link), systemTemp);

            var underLinkedRoot = new JobConfinementComposer(base, systemTemp, DEV, bus)
                    .forJob(ConfinementFixture.enrolment(linkedRoot, null, List.of(), Map.of(), List.of()), job,
                            List.of(), null, null, false);
            var underLinkedTemp = new JobConfinementComposer(base, linkedTemp, DEV, bus)
                    .forJob(ConfinementFixture.enrolment(reachedThroughALink, null, List.of(), Map.of(), List.of()),
                            job, List.of(), null, null, false);

            assertAll(
                    () -> assertTrue(underLinkedRoot.writePaths().contains(systemTemp),
                            "a build job keeps the temp directory of a linked root"),
                    () -> assertTrue(underLinkedTemp.writePaths().contains(linkedTemp),
                            "a build job keeps a linked temp directory"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a writer drops a write_paths entry that reaches the linked root through its target")
        void writerDropsEntryReachingTheLinkedRoot() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var realProject = Files.createDirectories(systemTemp.resolve(words().next()));
            var projectLink = Files.createSymbolicLink(project.resolve(words().next()), realProject);
            var enrolment = ConfinementFixture.enrolment(projectLink, null,
                    List.of(cache.toString(), realProject.toString()), Map.of(), List.of());

            var confinement = new JobConfinementComposer(base, workerTemp, DEV, bus)
                    .forJob(enrolment, job, List.of(), RoleClass.WRITER, null, false);

            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(realProject),
                            "the entry containing the real root is dropped"),
                    () -> assertTrue(confinement.writePaths().contains(cache),
                            "the unrelated outside-root entry is kept"));
        }

        @ParameterizedTest(name = "a {0} worker")
        @EnumSource(value = RoleClass.class, names = {"READ_ONLY", "ZERO_TOOL"})
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a non-writer drops a write_paths entry inside the linked root and one containing it")
        void nonWriterDropsEntriesReachingTheLinkedRoot(RoleClass roleClass) throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var realProject = Files.createDirectories(systemTemp.resolve(words().next()));
            var projectLink = Files.createSymbolicLink(project.resolve(words().next()), realProject);
            var insideRealRoot = Files.createDirectories(realProject.resolve(words().next()));
            var enrolment = ConfinementFixture.enrolment(projectLink, null,
                    List.of(cache.toString(), insideRealRoot.toString(), realProject.toString()), Map.of(), List.of());

            var confinement = new JobConfinementComposer(base, workerTemp, DEV, bus)
                    .forJob(enrolment, job, List.of(), roleClass, null, false);

            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(insideRealRoot),
                            "the entry inside the real root is dropped"),
                    () -> assertFalse(confinement.writePaths().contains(realProject),
                            "the entry containing the real root is dropped"),
                    () -> assertTrue(confinement.writePaths().contains(cache),
                            "the unrelated outside-root entry is kept"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a project root that does not exist below a link into the temp keeps the temp out")
        void absentRootBelowALinkIsUnderTheSystemTemp() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var realTemp = Files.createDirectories(systemTemp.resolve(words().next()));
            var tempLink = Files.createSymbolicLink(project.resolve(words().next()), realTemp);
            var absentRoot = tempLink.resolve(words().next());
            var enrolment = ConfinementFixture.enrolment(absentRoot, null, List.of(), Map.of(), List.of());
            var confinementComposer = new JobConfinementComposer(base, realTemp, DEV, bus);

            var confinement = confinementComposer.forJob(enrolment, job, List.of(), RoleClass.WRITER, null, false);

            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(realTemp),
                            "the temp directory is left out for the absent root"),
                    () -> assertEquals(absentRoot.resolve(JobConfinementComposer.PROJECT_TEMP),
                            JobConfinementComposer.workerTemp(absentRoot, realTemp, RoleClass.WRITER),
                            "the worker temp follows the absent root"));
        }

        @ParameterizedTest(name = "a {0} worker")
        @EnumSource(value = RoleClass.class, names = {"READ_ONLY", "ZERO_TOOL"})
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a non-writer drops a not-yet-created write_paths entry below a link into the root")
        void nonWriterDropsMissingEntryBelowALink(RoleClass roleClass) throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var realProject = Files.createDirectories(systemTemp.resolve(words().next()));
            var projectLink = Files.createSymbolicLink(project.resolve(words().next()), realProject);
            var notYetCreated = projectLink.resolve(words().next());
            var enrolment = ConfinementFixture.enrolment(realProject, null,
                    List.of(cache.toString(), notYetCreated.toString()), Map.of(), List.of());

            var confinement = new JobConfinementComposer(base, workerTemp, DEV, bus)
                    .forJob(enrolment, job, List.of(), roleClass, null, false);

            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(notYetCreated),
                            "the missing entry below the link is dropped"),
                    () -> assertTrue(confinement.writePaths().contains(cache),
                            "the unrelated outside-root entry is kept"));
        }

        @Test
        @DisplayName("a worker job without a role class is refused")
        void withoutRoleClassRefused() {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var enrolment = enrolment(null, Map.of());
            var confinementComposer = composer();

            assertThrows(IllegalArgumentException.class,
                    () -> confinementComposer.forJob(enrolment, job, List.of(), null, null, false),
                    "a worker job without a role class is refused");
        }

        @Test
        @DisplayName("a plan worktree equal to or outside the project root is refused")
        void worktreeAtOrOutsideRootRefused() {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var enrolment = enrolment(null, Map.of());
            var confinementComposer = composer();
            var outside = absolute();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> confinementComposer.forJob(enrolment, job, List.of(), RoleClass.WRITER, project,
                                    false),
                            "a plan worktree equal to the root is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> confinementComposer.forJob(enrolment, job, List.of(), RoleClass.WRITER, outside,
                                    false),
                            "a plan worktree outside the root is refused"));
        }

        @Test
        @DisplayName("a build job keeps the project root and an inside-root write_paths entry")
        void buildJobKeepsProjectRoot() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var inside = project.resolve(words().next());

            var confinement = composer().forJob(enrolmentWith(inside), job, List.of(), null, null, false);

            assertAll(
                    () -> assertTrue(confinement.writePaths().contains(project), "the project root is writable"),
                    () -> assertTrue(confinement.writePaths().contains(inside),
                            "the inside-root write path is writable"),
                    () -> assertTrue(confinement.writePaths().contains(cache),
                            "the outside-root write path is writable"));
        }
    }

    @Nested
    @DisplayName("the read-only set of a worker")
    class ReadOnly {

        @Test
        @DisplayName("a worker names the git directory and every link file as read-only")
        void workerNamesGitMetadata() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var linkFile = gitProject();

            var confinement = composer().forJob(enrolment(null, Map.of()), job, List.of(), RoleClass.WRITER,
                    planWorktree(), false);

            assertAll(
                    () -> assertTrue(confinement.readOnlyPaths().contains(project.resolve(".git")),
                            "the git directory is read-only"),
                    () -> assertTrue(confinement.readOnlyPaths().contains(linkFile),
                            "the worktree's link file is read-only"));
        }

        @Test
        @DisplayName("the other four kinds name no read-only path")
        void otherKindsNameNone() throws Exception {
            gitProject();
            var enrolment = enrolment(null, Map.of());

            assertAll(Stream.of(JobId.Kind.values())
                    .filter(kind -> kind != JobId.Kind.LLM && kind != JobId.Kind.PROBE
                            && kind != JobId.Kind.SPEECH)
                    .map(kind -> () -> assertTrue(composer()
                                    .forJob(enrolment, new JobId(jobIds(kind).next()), List.of(), null, null, false)
                                    .readOnlyPaths().isEmpty(),
                            "a non-worker kind names no read-only path")));
        }

        @Test
        @DisplayName("a project without git names no read-only path")
        void projectWithoutGitNamesNone() {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());

            var confinement = composer().forJob(enrolment(null, Map.of()), job, List.of(), RoleClass.WRITER,
                    planWorktree(), false);

            assertTrue(confinement.readOnlyPaths().isEmpty(), "a project without git names no path");
        }

        @Test
        @DisplayName("a symlinked .git yields no read-only path and is reported")
        void symlinkedGitIsReported() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var real = Files.createDirectories(project.resolve("git-administration"));
            Files.createSymbolicLink(project.resolve(".git"), real);

            var confinement = composer().forJob(enrolment(null, Map.of()), job, List.of(), RoleClass.WRITER,
                    planWorktree(), false);

            assertAll("A symlinked .git is refused and reported",
                    () -> assertTrue(confinement.readOnlyPaths().isEmpty(),
                            "a symlinked .git names no read-only path"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            RuntimeLogMessages.WARN.GIT_METADATA_PATHS_INCOMPLETE.resolveIdentifierString()));
        }

        @Test
        @DisplayName("a link file under a non-normalized write-set entry is read-only")
        void outsideWorktreeInsideANonNormalizedEntryIsReadOnly() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var admin = Files.createDirectories(project.resolve(".git/worktrees/outside"));
            Files.writeString(admin.resolve("commondir"), "../..\n");
            var outside = Files.createDirectories(base.resolve("outside-worktree"));
            var outsideLink = outside.resolve(".git");
            Files.writeString(outsideLink, "gitdir: " + admin + "\n");
            Files.writeString(admin.resolve("gitdir"), outsideLink + "\n");
            var localComposer = new JobConfinementComposer(base, base.resolve("tmp"), base.resolve("dev"), bus);
            var unnormalizedHarnessPath = base.resolve("unused").resolve("..");

            var confinement = localComposer.forJob(enrolment(null, Map.of()), job,
                    List.of(unnormalizedHarnessPath), RoleClass.WRITER, planWorktree(), false);

            assertAll("Only the metadata inside the write set is read-only",
                    () -> assertTrue(confinement.readOnlyPaths().contains(project.resolve(".git")),
                            "the git directory of the root is read-only"),
                    () -> assertTrue(confinement.readOnlyPaths().contains(outsideLink),
                            "a link file under a non-normalized entry is read-only"));
        }

        @Test
        @DisplayName("a linked worktree outside every write-set entry is not read-only")
        void outsideWorktreeOutsideEveryWriteSetEntryIsNotReadOnly() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var admin = Files.createDirectories(project.resolve(".git/worktrees/far"));
            Files.writeString(admin.resolve("commondir"), "../..\n");
            var outside = Files.createDirectories(base.resolve("far-worktree"));
            var outsideLink = outside.resolve(".git");
            Files.writeString(outsideLink, "gitdir: " + admin + "\n");
            Files.writeString(admin.resolve("gitdir"), outsideLink + "\n");
            var localComposer = new JobConfinementComposer(base, base.resolve("tmp"), base.resolve("dev"), bus);

            var confinement = localComposer.forJob(enrolment(null, Map.of()), job, List.of(), RoleClass.WRITER,
                    planWorktree(), false);

            assertAll("A worktree outside the write set needs no read-only entry",
                    () -> assertTrue(confinement.readOnlyPaths().contains(project.resolve(".git")),
                            "the git directory of the root is read-only"),
                    () -> assertFalse(confinement.readOnlyPaths().contains(outsideLink),
                            "the far worktree's link file is not read-only"));
        }

        /** @return the {@code .git} link file of a linked worktree of the project */
        private Path gitProject() throws IOException {
            var admin = Files.createDirectories(project.resolve(".git/worktrees/linked"));
            Files.writeString(admin.resolve("commondir"), "../..\n");
            var worktree = Files.createDirectories(project.resolve("linked"));
            var linkFile = worktree.resolve(".git");
            Files.writeString(linkFile, "gitdir: " + admin + "\n");
            Files.writeString(admin.resolve("gitdir"), linkFile + "\n");
            return linkFile;
        }
    }

    @Nested
    @DisplayName("the listed read set of a worker")
    class ListedReadSet {

        @Test
        @DisplayName("a worker is listed: it has no denied path and names its read paths")
        void workerIsListed() {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var home = absolute();

            var confinement = composer().forJob(enrolment(null, Map.of()), job,
                    WorkerReadSet.builder().home(home).build(), List.of(), RoleClass.WRITER, planWorktree(), false);

            var jobPrivate = base.resolve("run/jobs").resolve(job.value());
            assertAll(
                    () -> assertTrue(confinement.listedReadSet(), "the worker's read set is the listed one"),
                    () -> assertEquals(List.of(), confinement.deniedPaths(), "a listed read set denies nothing"),
                    () -> assertTrue(confinement.launcherArguments().contains("--listed-read"),
                            "the launcher argument names the listed mode"),
                    () -> assertTrue(confinement.readPaths().contains(jobPrivate),
                            "the job-private directory is a read path"),
                    () -> assertTrue(confinement.readPaths().contains(project),
                            "the project root is the worker's to read"),
                    () -> assertTrue(confinement.socketPaths().contains(base.resolve("run/runtime.sock")),
                            "the runtime socket is on the socket list"));
        }

        @Test
        @DisplayName("a harness writable path that links into a credential location is refused")
        @EnabledOnOs({OS.LINUX, OS.MAC})
        void writablePathLinkedIntoCredentialLocationRefused() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var ssh = Files.createDirectories(project.resolve(".ssh"));
            var link = Files.createSymbolicLink(project.resolve("cache-" + words().next()), ssh);

            var confinement = composer().forJob(enrolment(null, Map.of()), job,
                    WorkerReadSet.builder().home(project).build(), List.of(link), RoleClass.WRITER,
                    planWorktree(), false);

            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(link),
                            "the linked writable path is not in the write set"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("a worker never reads the home, a build job still writes the toolchain cache")
        void gradleCacheIsAWorkerNoReadAndABuildWrite() {
            var worker = new JobId(jobIds(JobId.Kind.LLM).next());
            var build = new JobId(jobIds(JobId.Kind.BUILD).next());
            var home = absolute();
            var gradle = home.resolve(".gradle");
            var enrolment = ConfinementFixture.enrolment(project, null, List.of(gradle.toString()), Map.of(),
                    List.of());

            var workerConfinement = workerComposer().forJob(enrolment, worker,
                    WorkerReadSet.builder().home(home).profileReadablePaths(List.of(gradle)).build(), List.of(),
                    RoleClass.WRITER, planWorktree(), false);
            var buildConfinement = composer().forJob(enrolment, build, List.of(), null, null, false);

            assertAll(
                    () -> assertFalse(workerConfinement.readPaths().contains(gradle),
                            "the gradle cache is no read path of a worker"),
                    () -> assertFalse(workerConfinement.readPaths().contains(home),
                            "the home is no read path of a worker"),
                    () -> assertFalse(workerConfinement.writePaths().contains(gradle),
                            "the gradle cache is no write path of a worker"),
                    () -> assertTrue(buildConfinement.writePaths().contains(gradle),
                            "a build job writes the enrolled toolchain cache"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("a worker's write set leaves out a directory that contains a credential file")
        void workerWriteSetRefusesAContainingDirectory() {
            var home = absolute();
            var containing = home.resolve(".gradle");
            var ordinary = absolute();

            assertAll("a containing directory is refused and the controls stay",
                    () -> assertFalse(workerWriteSet(home, containing).writePaths().contains(containing),
                            "a directory that contains a credential file is refused"),
                    () -> assertTrue(workerWriteSet(home, ordinary).writePaths().contains(ordinary),
                            "an ordinary cache stays writable"),
                    () -> assertTrue(buildWriteSet(containing).writePaths().contains(containing),
                            "a build job keeps the toolchain cache"));
        }

        @Test
        @DisplayName("a worker's write set leaves out a credential file itself")
        void workerWriteSetRefusesTheCredentialFile() {
            var home = absolute();
            var itself = home.resolve(".m2/settings.xml");
            var ordinary = absolute();

            assertAll("a credential file itself is refused",
                    () -> assertFalse(workerWriteSet(home, itself).writePaths().contains(itself),
                            "a credential file itself is refused"),
                    () -> assertTrue(workerWriteSet(home, ordinary).writePaths().contains(ordinary),
                            "an ordinary cache stays writable"));
        }

        @Test
        @DisplayName("a worker's write set leaves out a path inside a credential directory")
        void workerWriteSetRefusesAPathInsideACredentialDirectory() {
            var home = absolute();
            var inside = home.resolve(".aws/config");
            var ordinary = absolute();

            assertAll("a path inside a credential directory is refused",
                    () -> assertFalse(workerWriteSet(home, inside).writePaths().contains(inside),
                            "a path inside a credential directory is refused"),
                    () -> assertTrue(workerWriteSet(home, ordinary).writePaths().contains(ordinary),
                            "an ordinary cache stays writable"));
        }

        private JobConfinement workerWriteSet(Path home, Path entry) {
            var worker = new JobId(jobIds(JobId.Kind.LLM).next());
            var enrolment = ConfinementFixture.enrolment(project, null, List.of(entry.toString()), Map.of(),
                    List.of());
            return workerComposer().forJob(enrolment, worker, WorkerReadSet.builder().home(home).build(), List.of(),
                    RoleClass.WRITER, planWorktree(), false);
        }

        private JobConfinement buildWriteSet(Path entry) {
            var build = new JobId(jobIds(JobId.Kind.BUILD).next());
            var enrolment = ConfinementFixture.enrolment(project, null, List.of(entry.toString()), Map.of(),
                    List.of());
            return composer().forJob(enrolment, build, List.of(), null, null, false);
        }

        @Test
        @DisplayName("a project root that is the home is no read grant of a worker")
        void projectRootThatIsHomeIsNoReadGrant() {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var home = absolute();
            var enrolment = ConfinementFixture.enrolment(home, null, List.of(), Map.of(), List.of());

            var confinement = workerComposer().forJob(enrolment, job, WorkerReadSet.builder().home(home).build(),
                    List.of(), RoleClass.WRITER, null, false);

            assertAll("the home is no read grant of a worker",
                    () -> assertFalse(confinement.readPaths().contains(home),
                            "a project root that is the home is refused"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("a grant that equals, contains or lies inside the base is never a read path")
        void baseIsNeverGranted() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var home = absolute();
            var insideBase = Files.createDirectories(base.resolve(words().next()));
            var executable = Files.createFile(insideBase.resolve(words().next()));

            var confinement = workerComposer().forJob(enrolment(null, Map.of()), job,
                    WorkerReadSet.builder().home(home).executables(List.of(executable))
                            .crossProjectGrants(List.of(base, base.getParent())).build(), List.of(),
                    RoleClass.WRITER, planWorktree(), false);

            var jobPrivate = base.resolve("run/jobs").resolve(job.value());
            assertAll(
                    () -> assertTrue(confinement.readPaths().stream()
                                    .filter(path -> under(base, path) || under(path, base))
                                    .allMatch(jobPrivate::equals),
                            "only the job-private directory lies inside the base"),
                    () -> assertFalse(confinement.readPaths().contains(base),
                            "a grant equal to the base is dropped"),
                    () -> assertFalse(confinement.readPaths().contains(base.getParent()),
                            "a grant that contains the base is dropped"),
                    () -> LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                            RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("a worker's confinement holds the withheld files and logs them, a build job's holds none")
        void withheldFilesAreAWorkersAlone() {
            var worker = new JobId(jobIds(JobId.Kind.LLM).next());
            var build = new JobId(jobIds(JobId.Kind.BUILD).next());
            var script = new JobId(jobIds(JobId.Kind.PROJECT_SCRIPT).next());
            var secret = project.resolve(".env");
            var readSet = WorkerReadSet.builder().home(absolute()).withheldFiles(List.of(secret)).build();

            var confined = workerComposer().forJob(enrolment(null, Map.of()), worker, readSet, List.of(),
                    RoleClass.WRITER, planWorktree(), false);
            var built = composer().forJob(enrolment(null, Map.of()), build, readSet, List.of(), null, null, false);
            var scripted = composer().forJob(enrolment(null, Map.of()), script, readSet, List.of(), null, null, false);

            assertAll(
                    () -> assertEquals(List.of(secret), confined.withheldPaths(), "the worker's list holds the file"),
                    () -> assertEquals(List.of(), built.withheldPaths(), "a build job withholds no path"),
                    () -> assertEquals(List.of(), scripted.withheldPaths(), "a project script withholds no path"),
                    () -> LogAsserts.assertSingleLogMessagePresent(TestLogLevel.INFO,
                            RuntimeLogMessages.INFO.WORKER_FILES_WITHHELD.format(worker, List.of(secret))));
        }

        @Test
        @DisplayName("a build job uses the listed read set and passes the listed mode")
        void buildJobUsesListedReadSet() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());

            var confinement = composer().forJob(enrolment(null, Map.of()), job, List.of(), null, null, false);

            assertAll(
                    () -> assertTrue(confinement.listedReadSet(), "a build job's read set is listed"),
                    () -> assertTrue(confinement.deniedPaths().isEmpty(), "a listed set carries no denied path"),
                    () -> assertTrue(confinement.launcherArguments().contains("--listed-read"),
                            "a build job passes the listed mode"),
                    () -> assertTrue(confinement.readPaths().contains(project), "the project root is readable"));
        }
    }

    @Nested
    @DisplayName("the socket list")
    class SocketList {

        @Test
        @DisplayName("a worker lists its runtime socket and never the session bus")
        void workerListsRuntimeSocket() {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());

            var confinement = composer().forJob(enrolment(null, Map.of()), job, List.of(), RoleClass.WRITER,
                    planWorktree(), false);

            assertAll(
                    () -> assertTrue(confinement.socketPaths().contains(base.resolve("run/runtime.sock")),
                            "the runtime socket is on the worker's list"),
                    () -> assertFalse(confinement.socketPaths().contains(bus),
                            "the session bus is on no worker's list"));
        }

        @Test
        @DisplayName("a git job lists its SSH agent socket only where the job receives it")
        void gitListsSshAgentWhereItReceivesIt() {
            var job = new JobId(jobIds(JobId.Kind.GIT).next());
            var ssh = absolute();

            var without = composer().forJob(enrolment(null, Map.of()), job, List.of(), null, null, false);
            var with = composer().forJob(
                    enrolment(null, Map.of("SSH_AUTH_SOCK", ssh.toString())), job, List.of(), null, null, false);

            assertAll(
                    () -> assertFalse(without.socketPaths().contains(ssh),
                            "without the variable the socket is not listed"),
                    () -> assertTrue(without.socketPaths().isEmpty(),
                            "a git job without an agent has no socket entry"),
                    () -> assertTrue(with.socketPaths().contains(ssh), "the received SSH agent socket is listed"));
        }

        @Test
        @DisplayName("a captured SSH_AUTH_SOCK that names the session bus is on no socket list")
        void sshSocketAtTheBusIsNotListed() {
            var job = new JobId(jobIds(JobId.Kind.GIT).next());

            var confinement = composer().forJob(
                    enrolment(null, Map.of("SSH_AUTH_SOCK", bus.toString())), job, List.of(), null, null, false);

            assertFalse(confinement.socketPaths().contains(bus), "the session bus is never on a socket list");
        }

        @Test
        @DisplayName("a captured SSH_AUTH_SOCK that is a directory is on no socket list")
        void sshSocketDirectoryIsNotListed() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.GIT).next());
            var directory = Files.createDirectories(project.resolve(words().next()));

            var confinement = composer().forJob(
                    enrolment(null, Map.of("SSH_AUTH_SOCK", directory.toString())), job, List.of(), null, null,
                    false);

            assertFalse(confinement.socketPaths().contains(directory),
                    "a directory grants every socket below it and is refused");
        }

        @Test
        @DisplayName("a captured SSH_AUTH_SOCK that names the engine socket is on no socket list")
        void sshSocketAtTheEngineIsNotListed() {
            var job = new JobId(jobIds(JobId.Kind.GIT).next());
            var engine = Path.of("/var/run/docker.sock");

            var confinement = composer().forJob(
                    enrolment(null, Map.of("SSH_AUTH_SOCK", engine.toString())), job, List.of(), null, null, false);

            assertFalse(confinement.socketPaths().contains(engine),
                    "the container engine socket is no agent socket");
        }

        @Test
        @DisplayName("a captured SSH_AUTH_SOCK that is a socket file is listed")
        void sshSocketFileIsListed() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.GIT).next());
            var agent = Files.createFile(project.resolve(words().next() + ".sock"));

            var confinement = composer().forJob(
                    enrolment(null, Map.of("SSH_AUTH_SOCK", agent.toString())), job, List.of(), null, null, false);

            assertTrue(confinement.socketPaths().contains(agent), "the received SSH agent socket is listed");
        }

        @Test
        @DisplayName("a DOCKER_HOST that is a directory or names the session bus is on no socket list")
        void dockerHostDirectoryOrBusIsNotListed() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var directory = Files.createDirectories(project.resolve(words().next()));
            var busDirectory = bus.getParent();

            var directoryHost = composer().forJob(enrolment(ContainerEngine.DOCKER,
                    Map.of("DOCKER_HOST", "unix://" + directory)), job, List.of(), null, null, false);
            var busHost = composer().forJob(enrolment(ContainerEngine.DOCKER,
                    Map.of("DOCKER_HOST", "unix://" + busDirectory)), job, List.of(), null, null, false);

            assertAll("a captured DOCKER_HOST is no socket of the job",
                    () -> assertFalse(directoryHost.socketPaths().contains(directory),
                            "a DOCKER_HOST that is a directory is refused"),
                    () -> assertFalse(busHost.socketPaths().contains(busDirectory),
                            "a DOCKER_HOST naming the session bus is refused"));
        }

        @Test
        @DisplayName("a git job lists the GPG agent socket of the default home where the login names an agent")
        void gitListsDefaultGpgAgentSockets() {
            var job = new JobId(jobIds(JobId.Kind.GIT).next());

            var confinement = composer().forJob(enrolment(null, Map.of("GPG_TTY", "/dev/pts/0")), job, List.of(),
                    null, null, false);

            var gnupg = Path.of(System.getProperty("user.home"), ".gnupg");
            assertAll(
                    () -> assertTrue(confinement.socketPaths().contains(gnupg.resolve("S.gpg-agent")),
                            "the default GPG agent socket is listed"),
                    () -> assertTrue(confinement.socketPaths().contains(gnupg.resolve("S.gpg-agent.extra")),
                            "the default GPG extra agent socket is listed"));
        }

        @Test
        @DisplayName("a git job lists no session bus and the GPG agent below a captured GNUPGHOME")
        void gitListsGpgAgentOfTheCapture() {
            var job = new JobId(jobIds(JobId.Kind.GIT).next());
            var gnupg = absolute();

            var confinement = composer().forJob(
                    enrolment(null, Map.of("GNUPGHOME", gnupg.toString())), job, List.of(), null, null, false);

            assertAll(
                    () -> assertTrue(confinement.socketPaths().contains(gnupg.resolve("S.gpg-agent")),
                            "the GPG agent socket is listed"),
                    () -> assertFalse(confinement.socketPaths().contains(bus), "the session bus is not listed"));
        }

        @Test
        @DisplayName("a build job lists the engine sockets only with the opt-in")
        void buildListsEngineSocketsOnlyWithTheOptIn() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());

            var without = composer().forJob(enrolment(null, Map.of()), job, List.of(), null, null, false);
            var with = composer().forJob(enrolment(ContainerEngine.DOCKER, Map.of()), job, List.of(), null, null,
                    false);

            assertAll(
                    () -> assertFalse(without.socketPaths().contains(Path.of("/var/run/docker.sock")),
                            "without the opt-in no engine socket is listed"),
                    () -> assertTrue(with.socketPaths().contains(Path.of("/var/run/docker.sock")),
                            "with the opt-in the engine socket is listed"));
        }

        @Test
        @DisplayName("a project_script job lists no engine socket, even with the opt-in")
        void projectScriptListsNoEngineSocket() {
            var job = new JobId(jobIds(JobId.Kind.PROJECT_SCRIPT).next());

            var confinement = composer().forJob(enrolment(ContainerEngine.DOCKER, Map.of()), job, List.of(), null,
                    null, false);

            assertFalse(confinement.socketPaths().contains(Path.of("/var/run/docker.sock")),
                    "the engine socket is a build job's alone");
        }

        @Test
        @DisplayName("a daemon-store job lists the sockets below its store")
        void daemonStoreSocketsListed() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var enrolment = enrolment(null, Map.of());
            var store = BuildDaemonStore.path(base, enrolment.projectId(), List.of(project, cache, TMP, DEV));

            var confinement = composer().forJob(enrolment, job, List.of(), null, null, false);

            assertTrue(confinement.socketPaths().contains(store), "the daemon store is on the socket list");
        }

        @ParameterizedTest(name = "a {0} job lists no session bus")
        @EnumSource(value = JobId.Kind.class, names = {"BUILD", "PROJECT_SCRIPT", "GIT", "CI", "LLM"})
        @DisplayName("the session bus is on no job's socket list")
        void busNeverListed(JobId.Kind kind) {
            var job = new JobId(jobIds(kind).next());

            var confinement = composer().forJob(enrolment(null, Map.of("SSH_AUTH_SOCK", absolute().toString())), job,
                    List.of(), kind == JobId.Kind.LLM ? RoleClass.WRITER : null, null, false);

            assertFalse(confinement.socketPaths().contains(bus), "the session bus is on no job's socket list");
        }
    }

    @Nested
    @DisplayName("the container engine")
    class Container {

        @Test
        @DisplayName("without the opt-in its sockets are denied, the captured unix DOCKER_HOST included")
        void withoutOptIn() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var rootless = Path.of("/run/user/" + uid + "/docker.sock");

            var confinement = composer().forJob(
                    enrolment(null, Map.of("DOCKER_HOST", "unix://" + rootless)), job, List.of(), null, null, false);

            assertAll(
                    () -> assertFalse(confinement.readPaths().contains(Path.of("/var/run/docker.sock")),
                            "the /var/run socket is not in the listed read set"),
                    () -> assertFalse(confinement.readPaths().contains(Path.of("/run/docker.sock")),
                            "the /run socket is not in the listed read set"),
                    () -> assertFalse(confinement.readPaths().contains(rootless),
                            "the captured DOCKER_HOST socket is not listed"));
        }

        @Test
        @DisplayName("with the opt-in its sockets stay in the read set")
        void withOptIn() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());

            var confinement = composer().forJob(enrolment(ContainerEngine.DOCKER, Map.of()), job, List.of(), null, null, false);

            assertAll(
                    () -> assertTrue(confinement.readPaths().contains(Path.of("/var/run/docker.sock")),
                            "the /var/run socket stays readable"),
                    () -> assertTrue(confinement.readPaths().contains(Path.of("/run/docker.sock")),
                            "the /run socket stays readable"),
                    () -> assertFalse(confinement.deniedPaths().contains(Path.of("/run/user/" + uid + "/docker.sock")),
                            "the rootless socket stays in the read set under the opt-in"));
        }
    }

    @Nested
    @DisplayName("the protected runtime trees")
    class ProtectedRoots {

        @Test
        @DisplayName("a write path under the runtime base is refused")
        void writePathUnderBase() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var enrolment = ConfinementFixture.enrolment(project, null,
                    List.of(base.resolve(words().next()).toString()), Map.of(), List.of());
            var confinementComposer = composer();

            assertThrows(IllegalArgumentException.class,
                    () -> confinementComposer.forJob(enrolment, job, List.of(), null, null, false),
                    "a write path under the base is refused");
        }

        @Test
        @DisplayName("a write path under ~/.plan-marshall is refused")
        void writePathUnderPlanMarshall() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var protectedPath = Path.of(System.getProperty("user.home"), ".plan-marshall", words().next()).toString();
            var enrolment = ConfinementFixture.enrolment(project, null, List.of(protectedPath), Map.of(), List.of());
            var confinementComposer = composer();

            assertThrows(IllegalArgumentException.class,
                    () -> confinementComposer.forJob(enrolment, job, List.of(), null, null, false),
                    "a write path under ~/.plan-marshall is refused");
        }

        @Test
        @DisplayName("a base reached through a parent segment does not hide the protected tree")
        void traversedBase() {
            var traversed = base.resolve("..").resolve(base.getFileName());
            var confinementComposer = new JobConfinementComposer(traversed, TMP, DEV, null);
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var enrolment = ConfinementFixture.enrolment(project, null,
                    List.of(base.resolve(words().next()).toString()), Map.of(), List.of());

            assertThrows(IllegalArgumentException.class,
                    () -> confinementComposer.forJob(enrolment, job, List.of(), null, null, false),
                    "a traversed base still protects its tree");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a write path that is a link to the runtime base is refused")
        void writePathLinkedToBase() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var link = Files.createSymbolicLink(project.resolve(words().next()), base);
            var enrolment = ConfinementFixture.enrolment(project, null, List.of(link.toString()), Map.of(),
                    List.of());
            var confinementComposer = composer();

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> confinementComposer.forJob(enrolment, job, List.of(), null, null, false),
                    "a write path linked to the base is refused");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains(link.toString()),
                            "the refusal names the entry"),
                    () -> assertTrue(refusal.getMessage().contains(base.toString()),
                            "the refusal names the protected tree"),
                    () -> assertTrue(refusal.getMessage().contains("protected runtime tree"),
                            "the refusal names the kind of the tree"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a write path that is a dangling link into the base is refused")
        void danglingLinkIntoBaseRefused() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var dangling = Files.createSymbolicLink(project.resolve(words().next()),
                    base.resolve(words().next()));
            var enrolment = ConfinementFixture.enrolment(project, null, List.of(dangling.toString()), Map.of(),
                    List.of());
            var confinementComposer = composer();

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> confinementComposer.forJob(enrolment, job, List.of(), null, null, false),
                    "a dangling link into the base is refused");

            assertTrue(refusal.getMessage().contains(dangling.toString()),
                    "the refusal names the dangling entry");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a project root that is a link to the base, into it or to its ancestor is refused")
        void linkedProjectRootRefused() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var inside = Files.createDirectories(base.resolve(words().next()));
            var toBase = Files.createSymbolicLink(project.resolve("to-base-" + words().next()), base);
            var intoBase = Files.createSymbolicLink(project.resolve("into-base-" + words().next()), inside);
            var toAncestor = Files.createSymbolicLink(project.resolve("ancestor-" + words().next()), base.getParent());
            var confinementComposer = composer();

            for (var link : List.of(toBase, intoBase, toAncestor)) {
                var enrolment = ConfinementFixture.enrolment(link, null, List.of(), Map.of(), List.of());
                assertThrows(IllegalArgumentException.class,
                        () -> confinementComposer.forJob(enrolment, job, List.of(), null, null, false),
                        "a linked project root is refused");
            }
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a write path through an absent container keeps its missing names in order")
        void absentContainerKeepsTheMissingNameOrder() throws Exception {
            var job = new JobId(jobIds(JobId.Kind.LLM).next());
            var real = Files.createDirectories(systemTemp.resolve(words().next()));
            var absent = words().next();
            var container = real.resolve(absent);
            var link = Files.createSymbolicLink(project.resolve("link-" + words().next()), real);
            var contained = link.resolve(absent).resolve(words().next());
            var enrolment = ConfinementFixture.enrolment(container, null,
                    List.of(cache.toString(), contained.toString()), Map.of(), List.of());

            var confinement = new JobConfinementComposer(base, workerTemp, DEV, bus)
                    .forJob(enrolment, job, List.of(), RoleClass.READ_ONLY, null, false);

            assertAll(
                    () -> assertFalse(confinement.writePaths().contains(contained),
                            "the entry below the absent container is dropped"),
                    () -> assertTrue(confinement.writePaths().contains(cache),
                            "the unrelated outside-root entry is kept"));
        }

        @Test
        @DisplayName("a project_root that contains the runtime base is refused")
        void projectRootContainingBase() {
            var job = new JobId(jobIds(JobId.Kind.BUILD).next());
            var containingRoot = base.getParent();
            var enrolment = ConfinementFixture.enrolment(containingRoot, null, List.of(), Map.of(), List.of());
            var confinementComposer = composer();

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> confinementComposer.forJob(enrolment, job, List.of(), null, null, false),
                    "a root containing the base is refused");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains(base.toString()),
                            "the refusal names the base"),
                    () -> assertTrue(refusal.getMessage().contains(containingRoot.toString()),
                            "the refusal names the root"));
        }
    }
}
