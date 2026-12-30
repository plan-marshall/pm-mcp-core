/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.ConfinementOutcome.Reason;
import de.planmarshall.core.store.ProjectResolution.EnrolmentRefused;
import de.planmarshall.core.store.ProjectResolution.MainCheckout;
import de.planmarshall.core.store.ProjectResolution.NotEnrolled;
import de.planmarshall.core.store.ProjectResolution.PathRefused;
import de.planmarshall.core.store.ProjectResolution.RootConflict;
import de.planmarshall.core.store.ProjectResolution.Worktree;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The project resolution (PM-SEC-2, PM-ARCH-1): the main checkout of an enrolled project, its linked worktrees, the
 * paths outside any enrolment and the {@code .git} forms that are neither. The cases are grouped as {@link Nested}
 * classes of this one test class — the contract of the values, the enrolment files, a path in the main checkout, a
 * moved checkout, a nested checkout, a path outside an enrolled project, a {@code .git} that is unrecognised and a
 * linked worktree — as ADR 025 F5 and ADR 034 require; the fixture is the state of this class. No git process runs: the
 * fixture writes the plain pointer files git writes for a linked worktree.
 */
@EnableGeneratorController
@DisplayName("ProjectResolver")
class ProjectResolverTest {

    /** The id of the enrolled project, generated within the project-id grammar of an enrolment. */
    // static: every checkout path and the expected MainCheckout are built from this same id.
    static final String PROJECT = CoreGenerators.projectEnrolments().next().projectId();

    // Plan-id grammar: a compile-time constant, because the worktree tests name it in a @ValueSource table.
    static final String PLAN = "plan-14-stores";

    // Baseline worktree grammar: baseline-<plan id>-<12 lowercase hex digits>.
    static final String BASELINE = "baseline-" + PLAN + "-0123456789ab";

    @TempDir
    Path temp;

    /** The canonical directory that holds the runtime base and the checkouts. */
    Path home;

    /** The base directory of the runtime, whose {@code enrolments/} holds the enrolment files. */
    Path base;

    /** The canonical main checkout of the enrolled project. */
    Path main;

    /** The canonical directory of the worktrees of the project. */
    Path worktrees;

    ProjectResolver resolver;

    @BeforeEach
    void enrolledProject() throws IOException {
        home = temp.toRealPath();
        base = Files.createDirectories(home.resolve("runtime/" + EnrolmentStore.DIRECTORY_NAME)).getParent();
        main = repository("git/" + PROJECT);
        Files.createDirectories(main.resolve("src"));
        Files.writeString(main.resolve("src/Main.java"), Generators.letterStrings(1, 40).next());
        worktrees = Files.createDirectories(main.resolve(".marshall/local/worktrees"));
        enrol(PROJECT, main);
        resolver = new ProjectResolver(base);
    }

    Path repository(String belowHome) throws IOException {
        // Git layout: a repository is a directory with a .git directory that holds worktrees/.
        var repository = Files.createDirectories(home.resolve(belowHome).resolve(".git/worktrees")).getParent()
                .getParent();
        Files.writeString(repository.resolve("README.md"), Generators.letterStrings(1, 40).next());
        return repository;
    }

    /** Enrols the project of the id at the root: a generated enrolment that is no pilot, with that id and root. */
    void enrol(String projectId, Path projectRoot) throws IOException {
        var generated = CoreGenerators.projectEnrolments().next();
        var enrolment = new ProjectEnrolment(projectId, projectRoot.toString(), generated.enrolledAt(), false, null,
                null, generated.wrappers(), generated.hostTools(), generated.build(), generated.providers(),
                generated.projectScripts(), generated.languageServers(), generated.commandBudgets(),
                generated.writePaths(), List.of(), null, List.of(), generated.buildEnvironment(), null, null);
        Files.write(new EnrolmentStore(base).file(projectId), EnrolmentCodec.write(enrolment));
    }

    /**
     * Creates a directory with a file and writes the three pointer files that make it a linked worktree of the
     * repository: the {@code .git} file, and in its git directory {@code .git/worktrees/<name>} the {@code commondir}
     * file and the {@code gitdir} record that names the worktree back.
     */
    static Path linkedWorktree(Path directory, Path repository, String name) throws IOException {
        Files.createDirectories(directory.resolve("src"));
        Files.writeString(directory.resolve("src/Main.java"), Generators.letterStrings(1, 40).next());
        // Git wire tokens: the commondir, gitdir and .git pointer files git writes for a linked worktree.
        var gitDirectory = Files.createDirectories(repository.resolve(".git/worktrees").resolve(name));
        Files.writeString(gitDirectory.resolve("commondir"), "../..\n");
        Files.writeString(gitDirectory.resolve("gitdir"), directory.resolve(".git") + "\n");
        Files.writeString(directory.resolve(".git"), "gitdir: " + gitDirectory + "\n");
        return directory;
    }

    Path worktreeOfMain(String name) throws IOException {
        return linkedWorktree(worktrees.resolve(name), main, name);
    }

    static NotEnrolled assertNotEnrolled(NotEnrolled.Reason reason, ProjectResolution resolution) {
        var notEnrolled = assertInstanceOf(NotEnrolled.class, resolution, "The path should resolve to no project");
        assertAll("not enrolled",
                () -> assertEquals(ProjectResolution.PROJECT_NOT_ENROLLED, notEnrolled.code(),
                        "Every reason should carry the one outcome code"),
                () -> assertEquals(reason, notEnrolled.reason(), "The diagnostic should name the cause"));
        return notEnrolled;
    }

    static void assertMainCheckout(ProjectResolution resolution) {
        assertEquals(new MainCheckout(PROJECT), resolution, "The path should lie in the main checkout");
    }

    static boolean insideWorkTree(Path directory) {
        for (var candidate = directory; candidate != null; candidate = candidate.getParent()) {
            if (Files.exists(candidate.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
                return true;
            }
        }
        return false;
    }

    /** The assumption of the tests that need a path outside any work tree. */
    static void requireOutsideWorkTree(Path directory) {
        assumeFalse(insideWorkTree(directory), "The temporary directory lies inside a git work tree");
    }

    @Nested
    @DisplayName("as a contract")
    class Contract {

        private static String projectId() {
            return "project-" + CoreGenerators.lowerCaseWords(3, 12).next();
        }

        @Test
        @DisplayName("rejects a relative path and a missing argument as a programming error")
        void invalidArguments() {
            var relative = Path.of(Generators.letterStrings(1, 12).next(), Generators.letterStrings(1, 12).next());

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> resolver.resolve(relative),
                            "A relative path should be a programming error"),
                    () -> assertThrows(NullPointerException.class, () -> resolver.resolve(null),
                            "A missing path should be a programming error"),
                    () -> assertThrows(NullPointerException.class, () -> new ProjectResolver(null),
                            "A missing base should be a programming error"));
        }

        @Test
        @DisplayName("validates the values of a resolution")
        void resolutionValues() {
            var oneProject = new TreeSet<>(List.of(PROJECT));
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new MainCheckout("Not An Id"),
                            "A project id outside the grammar should be refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Worktree(PROJECT, "_other"),
                            "A worktree neither plan id nor _epics should fail"),
                    () -> assertThrows(NullPointerException.class, () -> new Worktree(PROJECT, null),
                            "A missing worktree should be refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new RootConflict(oneProject),
                            "A conflict of one project should be refused"),
                    () -> assertThrows(NullPointerException.class, () -> new NotEnrolled(null),
                            "A missing reason should be refused"),
                    () -> assertThrows(NullPointerException.class, () -> new PathRefused(null),
                            "A missing refusal should be refused"),
                    () -> assertThrows(NullPointerException.class, () -> new EnrolmentRefused(null),
                            "A missing refusal should be refused"));
        }

        @Test
        @DisplayName("keeps the projects of a conflict sorted and unmodifiable")
        void conflictCopiesItsProjects() {
            var projects = new TreeSet<>(List.of("zeta-project", "alpha-project"));
            var conflict = new RootConflict(projects);

            projects.add(projectId());
            var projectIds = conflict.projectIds();
            var added = projectId();

            assertAll(
                    () -> assertEquals(List.of("alpha-project", "zeta-project"), List.copyOf(projectIds),
                            "The conflict should hold its own sorted copy"),
                    () -> assertThrows(UnsupportedOperationException.class,
                            () -> projectIds.add(added),
                            "The projects of a conflict should not be modifiable"));
        }

        @Test
        @DisplayName("tells a plan worktree from the shared epic worktree")
        void epicsWorktree() {
            assertAll(
                    () -> assertTrue(new Worktree(PROJECT, ProjectResolution.EPICS_WORKTREE).isEpicsWorktree(),
                            "The _epics worktree should be the epic worktree"),
                    () -> assertFalse(new Worktree(PROJECT, PLAN).isEpicsWorktree(),
                            "A plan worktree should not be the epic worktree"));
        }
    }

    @Nested
    @DisplayName("the enrolment files")
    class Enrolment {

        // Torn wire document: an enrolment file that does not parse.
        private static final String TORN = "{not json";

        /** @return a project id of the enrolment grammar that differs from the enrolled project */
        private static String otherProject() {
            String id;
            do {
                id = CoreGenerators.projectEnrolments().next().projectId();
            } while (PROJECT.equals(id));
            return id;
        }

        /** @return a lowercase name for an enrolment file that names no enrolled project */
        private static String fileName() {
            return "file-" + CoreGenerators.lowerCaseWords(3, 12).next();
        }

        @Test
        @DisplayName("refuses a main checkout that two enrolments name as their project root")
        void rootConflict() throws Exception {
            var copy = otherProject();
            enrol(copy, main);

            var conflict = assertInstanceOf(RootConflict.class, resolver.resolve(main.resolve("README.md")),
                    "Two enrolments of one root should be a conflict");

            assertAll(
                    () -> assertEquals(ProjectResolution.ENROLMENT_ROOT_CONFLICT, conflict.code(),
                            "The conflict should carry its outcome code"),
                    () -> assertEquals(new TreeSet<>(List.of(PROJECT, copy)), conflict.projectIds(),
                            "The conflict should name both projects"));
        }

        @Test
        @DisplayName("refuses a worktree of a main checkout that two enrolments name")
        void rootConflictOfWorktree() throws Exception {
            enrol(otherProject(), main);
            var worktree = worktreeOfMain(PLAN);

            assertInstanceOf(RootConflict.class, resolver.resolve(worktree.resolve("src/Main.java")),
                    "The worktree should share the root conflict");
        }

        @Test
        @DisplayName("keeps the root conflict of two readable enrolments, beside a refused file")
        void rootConflictBesideRefusedFile() throws Exception {
            var copy = otherProject();
            enrol(copy, main);
            Files.writeString(new EnrolmentStore(base).file(fileName()), TORN);

            var conflict = assertInstanceOf(RootConflict.class, resolver.resolve(main.resolve("README.md")),
                    "Two readable matches should decide the conflict");

            assertEquals(new TreeSet<>(List.of(PROJECT, copy)), conflict.projectIds(),
                    "The conflict should name both projects");
        }

        @Test
        @DisplayName("refuses with the reason of an unreadable enrolment file when no readable one names the root")
        void unreadableEnrolmentWithoutMatch() throws Exception {
            var store = new EnrolmentStore(base);
            var broken = fileName();
            Files.delete(store.file(PROJECT));
            Files.writeString(store.file(broken), TORN);

            var refused = assertInstanceOf(EnrolmentRefused.class, resolver.resolve(main.resolve("README.md")),
                    "An unreadable enrolment should not count as no enrolment");

            assertAll(
                    () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, refused.refusal().outcome(),
                            "The refusal should be that of the file"),
                    () -> assertEquals(store.file(broken), refused.refusal().file(),
                            "The refusal should name the file"));
        }

        @Test
        @DisplayName("refuses an enrolment file whose project id is not the name of its file")
        void enrolmentOfAnotherName() throws Exception {
            var store = new EnrolmentStore(base);
            var renamed = fileName();
            Files.move(store.file(PROJECT), store.file(renamed));

            var refused = assertInstanceOf(EnrolmentRefused.class, resolver.resolve(main.resolve("README.md")),
                    "A renamed enrolment file should be refused");

            assertEquals(store.file(renamed), refused.refusal().file(), "The refusal should name the renamed file");
        }

        @Test
        @DisplayName("refuses the main checkout beside an unreadable enrolment file of another project, which may name"
                + " the same root")
        void unreadableEnrolmentBesideMatch() throws Exception {
            var store = new EnrolmentStore(base);
            var broken = fileName();
            Files.writeString(store.file(broken), TORN);

            var refused = assertInstanceOf(EnrolmentRefused.class, resolver.resolve(main.resolve("README.md")),
                    "An unreadable enrolment may enrol the same root");

            assertEquals(store.file(broken), refused.refusal().file(), "The refusal should name the file");
        }

        @Test
        @DisabledOnOs(OS.WINDOWS)
        @DisplayName("refuses the main checkout beside a file that exists and cannot be read (POSIX modes are contract)")
        void unreadableFileBesideMatch() throws Exception {
            var store = new EnrolmentStore(base);
            var broken = store.file(fileName());
            Files.writeString(broken, TORN);
            Files.setPosixFilePermissions(broken, PosixFilePermissions.fromString("---------"));
            try {
                assumeFalse(Files.isReadable(broken), "the test runs with a privilege that reads the file anyway");

                var refused = assertInstanceOf(EnrolmentRefused.class, resolver.resolve(main.resolve("README.md")),
                        "An unreadable file may enrol the same root");

                assertAll(
                        () -> assertEquals(broken, refused.refusal().file(), "The refusal should name the file"),
                        () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, refused.refusal().outcome(),
                                "A read failure should be refused as unreadable"));
            } finally {
                Files.setPosixFilePermissions(broken, PosixFilePermissions.fromString("rw-------"));
            }
        }

        @Test
        @DisplayName("refuses the main checkout beside an empty enrolment file, and a sidecar without its file is no"
                + " enrolment")
        void emptyEnrolmentAndSidecar() throws Exception {
            var store = new EnrolmentStore(base);
            var empty = fileName();
            var other = fileName();
            Files.write(store.file(empty), new byte[0]);
            Files.writeString(store.sidecar(other), Generators.letterStrings(1, 40).next());

            var refused = assertInstanceOf(EnrolmentRefused.class, resolver.resolve(main.resolve("README.md")),
                    "An empty enrolment file should refuse the match");
            Files.delete(store.file(empty));

            assertAll(
                    () -> assertEquals(store.file(empty), refused.refusal().file(),
                            "The refusal should name the empty file"),
                    () -> assertMainCheckout(resolver.resolve(main.resolve("README.md"))),
                    () -> assertFalse(Files.exists(store.file(other)),
                            "A sidecar without its file is no enrolment"));
        }

        @Test
        @DisplayName("resolves to no project when the enrolment of the project was removed")
        void removedEnrolment() throws Exception {
            Files.delete(new EnrolmentStore(base).file(PROJECT));

            assertNotEnrolled(NotEnrolled.Reason.NO_ENROLMENT, resolver.resolve(main.resolve("README.md")));
        }
    }

    @Nested
    @DisplayName("a path in the main checkout")
    class MainCheckoutPaths {

        @ParameterizedTest(name = "resolves <main>/{0}")
        @ValueSource(strings = {"", "README.md", "src", "src/Main.java", ".git", ".marshall/local/worktrees"})
        @DisplayName("resolves to the main checkout of the project, the checkout root and its .git included")
        void resolvesInside(String belowMain) {
            assertMainCheckout(resolver.resolve(main.resolve(belowMain)));
        }

        @Test
        @DisplayName("resolves a generated directory and file of the checkout to the main checkout")
        void resolvesGeneratedFile() throws Exception {
            var directory = Files.createDirectories(main.resolve(name()));
            var file = Files.writeString(directory.resolve(name() + ".txt"), Generators.letterStrings(1, 40).next());

            assertMainCheckout(resolver.resolve(file));
        }

        private static String name() {
            return "dir-" + CoreGenerators.lowerCaseWords(3, 12).next();
        }

        @Test
        @DisplayName("resolves a path named through a symbolic link of the platform by its canonical form")
        void resolvesThroughPlatformLink() {
            assertMainCheckout(resolver.resolve(temp.resolve("git/" + PROJECT + "/src/Main.java")));
        }

        @Test
        @DisplayName("refuses a path that does not exist, which cannot be canonicalised")
        void refusesMissingPath() {
            var resolution = resolver.resolve(main.resolve("src").resolve(name() + ".java"));

            var refused = assertInstanceOf(PathRefused.class, resolution, "The path should be refused");
            assertAll(
                    () -> assertEquals(Reason.CANONICALIZATION_FAILED, refused.rejected().reason(),
                            "The refusal should name the failed canonicalisation"),
                    () -> assertEquals(ConfinementOutcome.PATH_TRAVERSAL_REJECTED, refused.rejected().code(),
                            "The refusal should carry the outcome code of the confinement"));
        }
    }

    @Nested
    @DisplayName("a moved checkout")
    class MovedCheckout {

        private static String name(String prefix) {
            return prefix + CoreGenerators.lowerCaseWords(3, 12).next();
        }

        @Test
        @DisplayName("refuses a worktree moved by hand, whose gitdir record is stale, until it is repaired")
        void worktreeMovedByHand() throws Exception {
            var worktree = worktreeOfMain(PLAN);
            var newName = name("plan-");
            var moved = Files.move(worktree, worktrees.resolve(newName));
            var stale = resolver.resolve(moved.resolve("src/Main.java"));
            Files.writeString(main.resolve(".git/worktrees/" + PLAN + "/gitdir"), moved.resolve(".git") + "\n");

            var repaired = resolver.resolve(moved.resolve("src/Main.java"));

            assertAll(
                    () -> assertNotEnrolled(NotEnrolled.Reason.UNRECOGNISED_GIT, stale),
                    () -> assertEquals(new Worktree(PROJECT, newName), repaired,
                            "The repaired worktree should resolve by its new name"));
        }

        @Test
        @DisplayName("refuses a main checkout whose path differs from the project root of its enrolment")
        void mainCheckoutMoved() throws Exception {
            var moved = Files.move(main, home.resolve("git").resolve(name("moved-")));

            var resolution = resolver.resolve(moved.resolve("README.md"));

            assertAll(
                    () -> assertNotEnrolled(NotEnrolled.Reason.NO_ENROLMENT, resolution),
                    () -> assertFalse(Files.exists(main), "The enrolled project root should no longer exist"));
        }

        @Test
        @DisplayName("refuses a worktree of a main checkout that was moved, whose pointers name the old place")
        void worktreeOfMovedMainCheckout() throws Exception {
            worktreeOfMain(PLAN);
            var moved = Files.move(main, home.resolve("git").resolve(name("moved-")));

            var resolution = resolver.resolve(moved.resolve(".marshall/local/worktrees/" + PLAN + "/src/Main.java"));

            assertNotEnrolled(NotEnrolled.Reason.UNRECOGNISED_GIT, resolution);
        }
    }

    @Nested
    @DisplayName("a nested checkout")
    class NestedCheckout {

        @Test
        @DisplayName("resolves a repository inside the enrolled root to no project, while the root still resolves")
        void nestedRepository() throws Exception {
            var vendor = main.resolve(CoreGenerators.lowerCaseWords(3, 12).next());
            var nested = Files.createDirectories(
                    vendor.resolve(CoreGenerators.lowerCaseWords(3, 12).next()).resolve(".git")).getParent();
            var nestedFile = Files.writeString(nested.resolve(CoreGenerators.lowerCaseWords(3, 12).next() + ".c"),
                    Generators.letterStrings(1, 40).next());
            var mainFile = Files.writeString(vendor.resolve(CoreGenerators.lowerCaseWords(3, 12).next() + ".txt"),
                    Generators.letterStrings(1, 40).next());

            assertAll(
                    () -> assertNotEnrolled(NotEnrolled.Reason.NO_ENROLMENT, resolver.resolve(nestedFile)),
                    () -> assertMainCheckout(resolver.resolve(mainFile)));
        }

        @Test
        @DisplayName("resolves a repository inside a worktree of the project to no project")
        void nestedRepositoryInWorktree() throws Exception {
            var worktree = worktreeOfMain(PLAN);
            var vendor = worktree.resolve(CoreGenerators.lowerCaseWords(3, 12).next());
            var nested = Files.createDirectories(
                    vendor.resolve(CoreGenerators.lowerCaseWords(3, 12).next()).resolve(".git")).getParent();

            assertAll(
                    () -> assertNotEnrolled(NotEnrolled.Reason.NO_ENROLMENT, resolver.resolve(nested)),
                    () -> assertEquals(new Worktree(PROJECT, PLAN), resolver.resolve(vendor),
                            "The directory around it should be in the worktree"));
        }
    }

    @Nested
    @DisplayName("a path outside an enrolled project")
    class Unenrolled {

        private static String name(String prefix) {
            return prefix + CoreGenerators.lowerCaseWords(3, 12).next();
        }

        @Test
        @DisplayName("resolves a repository that no enrolment names to no project")
        void unenrolledRepository() throws Exception {
            var other = repository("git/" + name("other-"));

            assertNotEnrolled(NotEnrolled.Reason.NO_ENROLMENT, resolver.resolve(other.resolve("README.md")));
        }

        @Test
        @DisplayName("resolves a directory outside any work tree to no project")
        void outsideAnyWorkTree() throws Exception {
            requireOutsideWorkTree(home);
            var plain = Files.createDirectories(home.resolve(name("plain-")));
            var file = Files.writeString(plain.resolve(name("file-") + ".txt"), Generators.letterStrings(1, 40).next());

            assertNotEnrolled(NotEnrolled.Reason.NO_WORK_TREE, resolver.resolve(file));
        }

        @Test
        @DisplayName("resolves every path to no project when the enrolment directory does not exist")
        void withoutEnrolmentDirectory() {
            var empty = new ProjectResolver(home.resolve(name("no-runtime-")));

            assertNotEnrolled(NotEnrolled.Reason.NO_ENROLMENT, empty.resolve(main.resolve("README.md")));
        }
    }

    @Nested
    @DisplayName("a .git that is no main checkout and no linked worktree")
    class UnrecognisedGit {

        // Malformed git pointer contents, the contract of an unrecognised .git file.
        @ParameterizedTest(name = "pointer {index}")
        @ValueSource(strings = {"", "gitdir:", "worktree: %s", "gitdir: %s/absent", "gitdir: bad\0path"})
        @DisplayName("resolves a .git file that is no pointer to a git directory to no project")
        void refusesPointerFileWithoutTarget(String content) throws Exception {
            var worktree = worktreeOfMain(PLAN);
            Files.writeString(worktree.resolve(".git"), content.formatted(main.resolve(".git/worktrees/" + PLAN)),
                    StandardCharsets.UTF_8);

            assertNotEnrolled(NotEnrolled.Reason.UNRECOGNISED_GIT, resolver.resolve(worktree.resolve("src/Main.java")));
        }

        @Test
        @DisplayName("resolves a worktree whose commondir file names no .git directory to no project")
        void refusesCommonDirectoryElsewhere() throws Exception {
            var worktree = worktreeOfMain(PLAN);
            Files.writeString(main.resolve(".git/worktrees/" + PLAN + "/commondir"), main + "\n");

            assertNotEnrolled(NotEnrolled.Reason.UNRECOGNISED_GIT, resolver.resolve(worktree.resolve("src/Main.java")));
        }

        @Test
        @DisabledOnOs(value = OS.WINDOWS, disabledReason = "creating a symbolic link needs a privilege there")
        @DisplayName("resolves a toplevel whose .git is a symbolic link to no project")
        void refusesLinkedGit() throws Exception {
            var linked = Files.createDirectories(home.resolve("git")
                    .resolve("linked-" + CoreGenerators.lowerCaseWords(3, 12).next()));
            Files.createSymbolicLink(linked.resolve(".git"), main.resolve(".git"));

            assertNotEnrolled(NotEnrolled.Reason.UNRECOGNISED_GIT, resolver.resolve(linked));
        }
    }

    @Nested
    @DisplayName("a path in a linked worktree")
    class LinkedWorktree {

        private static String name(String prefix) {
            return prefix + CoreGenerators.lowerCaseWords(3, 12).next();
        }

        @Test
        @DisplayName("resolves a worktree of a plan to the project and the plan")
        void resolvesPlanWorktree() throws Exception {
            var plan = name("plan-");
            var worktree = worktreeOfMain(plan);

            assertAll(
                    () -> assertEquals(new Worktree(PROJECT, plan), resolver.resolve(worktree.resolve("src/Main.java")),
                            "A file of the worktree should resolve to it"),
                    () -> assertEquals(new Worktree(PROJECT, plan), resolver.resolve(worktree),
                            "The worktree root should resolve to it"));
        }

        @Test
        @DisplayName("resolves the shared epic worktree to the project")
        void resolvesEpicsWorktree() throws Exception {
            var worktree = worktreeOfMain(ProjectResolution.EPICS_WORKTREE);

            var resolved = assertInstanceOf(Worktree.class, resolver.resolve(worktree.resolve("src/Main.java")),
                    "The epic worktree should resolve to a worktree");

            assertAll(
                    () -> assertEquals(PROJECT, resolved.projectId(), "The worktree should belong to the project"),
                    () -> assertTrue(resolved.isEpicsWorktree(), "The worktree should be the shared epic worktree"));
        }

        @Test
        @DisplayName("resolves a worktree whose common directory is named by an absolute path")
        void resolvesAbsoluteCommonDirectory() throws Exception {
            var worktree = worktreeOfMain(PLAN);
            Files.writeString(main.resolve(".git/worktrees/" + PLAN + "/commondir"), main.resolve(".git") + "\n");

            assertEquals(new Worktree(PROJECT, PLAN), resolver.resolve(worktree.resolve("src/Main.java")),
                    "An absolute common directory should resolve");
        }

        @Test
        @DisplayName("resolves a baseline scratch worktree to no project, beside a plan worktree that resolves")
        void baselineWorktreeHasNoProject() throws Exception {
            var baseline = worktreeOfMain(BASELINE);
            var plan = worktreeOfMain(PLAN);

            assertAll(
                    () -> assertNotEnrolled(NotEnrolled.Reason.BASELINE_WORKTREE,
                            resolver.resolve(baseline.resolve("src/Main.java"))),
                    () -> assertEquals(new Worktree(PROJECT, PLAN), resolver.resolve(plan.resolve("src/Main.java")),
                            "The plan worktree beside it should resolve"));
        }

        @ParameterizedTest(name = "baseline directory {0}")
        @ValueSource(strings = {"baseline-" + PLAN, "baseline-" + PLAN + "-0123", "baseline-ab-0123456789ab",
                "baseline-" + PLAN + "-0123456789AB", "baseline-Plan-Upper-0123456789ab", "baseline-"})
        @DisplayName("refuses every name with the prefix baseline- as a baseline worktree, beside a plan worktree that"
                + " resolves")
        void baselinePrefixHasNoProject(String name) throws Exception {
            var baseline = worktreeOfMain(name);
            var plan = worktreeOfMain(PLAN);

            assertAll(
                    () -> assertNotEnrolled(NotEnrolled.Reason.BASELINE_WORKTREE,
                            resolver.resolve(baseline.resolve("src/Main.java"))),
                    () -> assertEquals(new Worktree(PROJECT, PLAN), resolver.resolve(plan.resolve("src/Main.java")),
                            "The plan worktree beside it should resolve"));
        }

        /** Records a worktree path for a plan of the project. */
        private void recordWorktree(String plan, String path) throws IOException {
            var scope = JournalScope.plan(base, PROJECT, plan);
            var at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
            Files.createDirectories(new WorkflowStatusStore(scope).store().getParent());
            Files.write(new WorkflowStatusStore(scope).store(), WorkflowStatusCodec.write(WorkflowStatus.builder()
                    .scopeType(JournalScopeType.PLAN).scopeId(plan).phase("phase-5-execute").state("execute.dispatch")
                    .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                    .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of()).createdAt(at)
                    .phaseEnteredAt(at).updatedAt(at).retained(Map.of()).worktreePath(path).build()));
        }

        @Test
        @DisplayName("resolves a planning tree to no project, also when a plan of that name works elsewhere")
        void planningTreeHasNoProject() throws Exception {
            // Directory layout: planning-<plan id> is the planning tree of the plan
            var tree = worktreeOfMain("planning-" + PLAN);
            var before = resolver.resolve(tree.resolve("src/Main.java"));
            recordWorktree("planning-" + PLAN, worktrees.resolve(PLAN).toString());

            assertAll(
                    () -> assertNotEnrolled(NotEnrolled.Reason.PLANNING_WORKTREE, before),
                    () -> assertNotEnrolled(NotEnrolled.Reason.PLANNING_WORKTREE, resolver.resolve(tree)));
        }

        @Test
        @DisplayName("resolves the worktree a plan whose id begins with planning- recorded to that plan")
        void planNamedLikeAPlanningTree() throws Exception {
            var plan = "planning-" + PLAN;
            var worktree = worktreeOfMain(plan);
            recordWorktree(plan, worktree.toString());

            assertEquals(new Worktree(PROJECT, plan), resolver.resolve(worktree.resolve("src/Main.java")),
                    "The record of the plan should decide");
        }

        @Test
        @DisplayName("a plan record that cannot be read makes no plan worktree of a planning tree")
        void unreadableRecord() throws Exception {
            var plan = "planning-" + PLAN;
            var worktree = worktreeOfMain(plan);
            recordWorktree(plan, worktree.toString());
            Files.writeString(new WorkflowStatusStore(JournalScope.plan(base, PROJECT, plan)).store(), "{");

            assertNotEnrolled(NotEnrolled.Reason.PLANNING_WORKTREE, resolver.resolve(worktree));
        }

        @Test
        @DisplayName("resolves a plan worktree whose name only begins like the baseline prefix to its plan")
        void nameWithoutBaselinePrefix() throws Exception {
            // Grammar boundary: the prefix baselines- is no baseline- prefix.
            var plan = name("baselines-");
            var worktree = worktreeOfMain(plan);

            assertEquals(new Worktree(PROJECT, plan), resolver.resolve(worktree.resolve("src/Main.java")),
                    "A baselines- name should resolve to its plan");
        }

        @ParameterizedTest(name = "worktree directory {0}")
        @ValueSource(strings = {"Plan-Upper", "x", "_shared", "plan-"})
        @DisplayName("resolves a worktree below .marshall/local/worktrees whose name is no plan id to no project")
        void worktreeNamedOtherwise(String name) throws Exception {
            var worktree = worktreeOfMain(name);

            assertNotEnrolled(NotEnrolled.Reason.FOREIGN_TOPLEVEL, resolver.resolve(worktree.resolve("src/Main.java")));
        }

        @Test
        @DisplayName("resolves a worktree of the project that lies elsewhere to no project")
        void worktreeElsewhere() throws Exception {
            var besideName = name("beside-");
            var belowName = name("below-");
            var beside = linkedWorktree(home.resolve("git").resolve(besideName), main, besideName);
            var below = linkedWorktree(main.resolve(".marshall/" + PLAN), main, belowName);

            assertAll(
                    () -> assertNotEnrolled(NotEnrolled.Reason.FOREIGN_TOPLEVEL,
                            resolver.resolve(beside.resolve("src/Main.java"))),
                    () -> assertNotEnrolled(NotEnrolled.Reason.FOREIGN_TOPLEVEL,
                            resolver.resolve(below.resolve("src/Main.java"))));
        }

        @Test
        @DisplayName("resolves a worktree of a repository that is not enrolled to no project")
        void worktreeOfUnenrolledRepository() throws Exception {
            var other = repository("git/" + name("other-"));
            var worktree = linkedWorktree(other.resolve(".marshall/local/worktrees/" + PLAN), other, PLAN);

            assertNotEnrolled(NotEnrolled.Reason.NO_ENROLMENT, resolver.resolve(worktree.resolve("src/Main.java")));
        }
    }
}
