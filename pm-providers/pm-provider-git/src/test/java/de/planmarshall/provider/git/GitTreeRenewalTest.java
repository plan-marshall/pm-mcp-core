/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.spi.TreeRenewalPort.Span;
import de.planmarshall.provider.git.GitOperations.Worktree;

/**
 * A working tree that is created anew after its setup failed (Job Runtime Specification § What else a new tree needs),
 * over a real repository.
 */
@EnableGeneratorController
@DisplayName("A working tree created anew")
class GitTreeRenewalTest extends JGitOperationsFixtures {

    private Path tree;
    private Instant began;
    private String planned;
    private GitTreeRenewal renewal;
    private final List<Path> aside = new ArrayList<>();

    @BeforeEach
    void setUp() throws IOException {
        write(".gitignore", "/generated/\n/.marshall/local/\n");
        commit(text());
        tree = repo.resolve(".marshall/local/worktrees").resolve(names.next());
        Files.createDirectories(tree.getParent());
        planned = names.next();
        renewal = new GitTreeRenewal(git);
        began = start();
    }

    private Worktree add(@Nullable String branchName) {
        var added = git.worktreeAdd(GitOperations.WorktreeAddInput.builder().root(repo).path(tree).branch(branchName)
                .createBranch(branchName != null).startPoint(HEAD).build());
        assertTrue(added.isOk(), "the linked worktree is added");
        began = start();
        return listed();
    }

    private List<Span> writtenUntil(Instant ended) {
        return List.of(new Span(began, ended));
    }

    private Worktree listed() {
        return git.worktreeList(repo).value().stream()
                .filter(worktree -> worktree.path().getFileName().equals(tree.getFileName())).findFirst().orElseThrow();
    }

    @ParameterizedTest(name = "detached: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("everything the failed setup left is gone, and the tree has its branch and commit again")
    void createdAnew(boolean detached) throws Exception {
        var before = add(detached ? null : planned);
        // a commit of the plan, so that the branch is not where the checkout is
        Files.writeString(tree.resolve("planned.txt"), text());
        var commit = commitIn(tree, text()).id();
        var outside = temp.resolve("outside.txt");
        Files.writeString(outside, readme);
        Files.writeString(tree.resolve("README.md"), "changed " + text());
        Files.writeString(tree.resolve("new.txt"), text());
        Files.createDirectories(tree.resolve("generated/deep"));
        Files.createSymbolicLink(tree.resolve("generated/deep/link"), outside);
        assertTrue(tree.resolve("generated/deep").toFile().setWritable(false), "the directory is write-protected");

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        var after = listed();
        assertAll(
                () -> assertEquals(before.branch(), after.branch(), "the tree is on its branch again"),
                () -> assertEquals(commit, git.open(tree).value().head(), "the tree is at its commit again"),
                () -> assertTrue(new GitTreeStatus(git).read(tree).atCommit(), "nothing of the failed run is left"),
                () -> assertFalse(Files.exists(tree.resolve("generated")), "an ignored directory is gone too"),
                () -> assertEquals(readme, Files.readString(outside), "a link was removed and not followed"),
                () -> assertEquals(List.of(), aside, "what the script left was not kept"));
    }

    @Test
    @DisplayName("a tree whose directory is gone is added again")
    void directoryGone() throws Exception {
        add(planned);
        var commit = git.open(tree).value().head();
        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);
        Files.move(tree, temp.resolve("moved"));

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertEquals(commit, git.open(tree).value().head(), "the tree is at its commit again");
    }

    @Test
    @DisplayName("a tree whose branch has no commit is not deleted")
    void branchWithoutCommit() throws Exception {
        add(planned);
        Files.delete(repo.resolve(".git/refs/heads").resolve(planned));

        assertAll(
                () -> assertThrows(IOException.class, () -> renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add), "there is nothing to create"),
                () -> assertTrue(Files.exists(tree.resolve("README.md")), "the tree keeps its files"));
    }

    @Test
    @DisplayName("the checkout, a foreign directory and a locked tree are left as they are")
    void refused() throws Exception {
        add(planned);
        var foreign = Files.createDirectories(repo.resolve(".marshall/local/worktrees").resolve(names.next()));
        var lock = repo.resolve(".git/worktrees").resolve(tree.getFileName()).resolve("locked");
        Files.writeString(lock, text());

        assertAll(
                () -> assertThrows(IOException.class, () -> renewal.renew(repo, repo, writtenUntil(Instant.now()), aside::add), "the checkout is never removed"),
                () -> assertThrows(IOException.class, () -> renewal.renew(repo, foreign, writtenUntil(Instant.now()), aside::add), "no worktree of the project"),
                () -> assertThrows(IOException.class, () -> renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add), "the tree somebody locked stays"),
                () -> assertTrue(Files.exists(repo.resolve("README.md")), "the checkout has its files"),
                () -> assertTrue(Files.isDirectory(foreign), "the foreign directory is there"),
                () -> assertTrue(Files.exists(tree.resolve("README.md")), "the locked tree has its files"));
    }

    /** The operations of the repository, of which one kind fails the first time. */
    private GitOperations failingOnce(boolean addition) {
        GitOperations failing = createMock(GitOperations.class);
        expect(failing.worktreeList(repo)).andDelegateTo(git).anyTimes();
        if (!addition) {
            expect(failing.log(eq(repo), anyString(), eq(1))).andReturn(GitResult.of(GitOutcome.FAILED, text()));
        }
        expect(failing.log(eq(repo), anyString(), eq(1))).andDelegateTo(git).anyTimes();
        expect(failing.status(anyObject())).andDelegateTo(git).anyTimes();
        expect(failing.releaseInitializingLock(eq(repo), anyObject())).andDelegateTo(git).anyTimes();
        expect(failing.worktreeRemove(eq(repo), anyObject())).andDelegateTo(git).anyTimes();
        expect(failing.releaseBranchReservation(repo, planned)).andDelegateTo(git).anyTimes();
        if (addition) {
            expect(failing.worktreeAdd(anyObject())).andReturn(GitResult.of(GitOutcome.FAILED, text()));
        }
        expect(failing.worktreeAdd(anyObject())).andDelegateTo(git).anyTimes();
        replay(failing);
        return failing;
    }

    @ParameterizedTest(name = "with an empty link file: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("a renewal that stopped when git had forgotten the tree is finished after a start of the runtime")
    void finishedLater(boolean linked) throws Exception {
        add(planned);
        Files.writeString(tree.resolve("planned.txt"), text());
        var commit = commitIn(tree, text()).id();
        var interrupted = new GitTreeRenewal(failingOnce(true));
        assertThrows(IOException.class, () -> interrupted.renew(repo, tree, writtenUntil(Instant.now()), aside::add), "the tree cannot be added");
        var left = tree.toFile().list();
        if (linked) {
            Files.createFile(tree.resolve(".git"));
        }

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertAll(
                () -> assertArrayEquals(new String[0], left, "an empty directory stays at the path"),
                () -> assertEquals(planned, listed().branch(), "the tree is on its branch again"),
                () -> assertEquals(commit, git.open(tree).value().head(), "the tree is at its commit again"),
                () -> assertArrayEquals(new String[0], repo.resolve(".marshall/local/renewals").toFile().list(),
                        "nothing is kept of a finished renewal"));
    }

    /** The start of a job: its first file is later by the clock of the files, since a process is launched in between. */
    private static Instant start() {
        var start = Instant.now();
        pass(start);
        return start;
    }

    /** Waits until the clock of the file system is past an instant. */
    private static void pass(Instant instant) {
        while (System.currentTimeMillis() < instant.toEpochMilli() + 50) {
            Thread.onSpinWait();
        }
    }

    private void assertNewTree() {
        assertAll(
                () -> assertEquals(planned, listed().branch(), "the tree is on its branch again"),
                () -> assertTrue(new GitTreeStatus(git).read(tree).atCommit(), "the tree is at its commit again"),
                () -> assertEquals(1, aside.size(), "one tree was moved aside"),
                () -> assertFalse(Files.exists(aside.getFirst().resolve(".git")), "git does not know the copy"));
    }

    @Test
    @DisplayName("a file somebody put where the tree was is moved aside")
    void fileInEmptyDirectory() throws Exception {
        add(planned);
        var interrupted = new GitTreeRenewal(failingOnce(true));
        assertThrows(IOException.class, () -> interrupted.renew(repo, tree, writtenUntil(Instant.now()), aside::add),
                "the tree cannot be added");
        var ended = Instant.now();
        pass(ended);
        var file = Files.writeString(tree.resolve(names.next()), text());

        renewal.renew(repo, tree, writtenUntil(ended), aside::add);

        assertNewTree();
        assertTrue(Files.exists(aside.getFirst().resolve(file.getFileName())), "the file is in the copy");
    }

    @ParameterizedTest(name = "with its old time: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("a tree in which a file was written after the setup had ended is moved aside")
    void editedSince(boolean copied) throws Exception {
        add(planned);
        var ended = Instant.now();
        pass(ended);
        var file = Files.writeString(tree.resolve("README.md"), "edited " + text());
        if (copied) {
            Files.setLastModifiedTime(file, FileTime.from(ended.minusSeconds(60)));
        }
        var content = Files.readString(file);

        renewal.renew(repo, tree, writtenUntil(ended), aside::add);

        assertNewTree();
        assertEquals(content, Files.readString(aside.getFirst().resolve("README.md")), "the edit is in the copy");
    }

    @Test
    @DisplayName("a tree into which a directory was moved after the setup had ended is moved aside")
    void directoryMovedIn() throws Exception {
        add(planned);
        var notes = Files.createDirectories(temp.resolve("notes"));
        Files.writeString(notes.resolve("note.txt"), text());
        Files.createDirectories(tree.resolve("generated"));
        var ended = Instant.now();
        pass(ended);
        Files.move(notes, tree.resolve("generated/notes"));

        renewal.renew(repo, tree, writtenUntil(ended), aside::add);

        assertNewTree();
        assertTrue(Files.exists(aside.getFirst().resolve("generated/notes/note.txt")), "the note is in the copy");
    }

    @Test
    @DisplayName("a tree with an ignored file somebody put there before the setup began is moved aside")
    void ignoredFileFromBefore() throws Exception {
        add(planned);
        var content = text();
        Files.writeString(Files.createDirectories(tree.resolve("generated")).resolve("local.properties"), content);
        pass(Instant.now());
        began = start();
        Files.writeString(tree.resolve("generated/output.txt"), text());

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertNewTree();
        assertEquals(content, Files.readString(aside.getFirst().resolve("generated/local.properties")),
                "the file of before is in the copy");
    }

    @Test
    @DisplayName("a tree with an ignored file from a few milliseconds before the setup began is moved aside")
    void ignoredFileFromRightBefore() throws Exception {
        add(planned);
        var content = text();
        var file = Files.createDirectories(tree.resolve("generated")).resolve("local.properties");
        Files.writeString(file, content);
        began = ((FileTime) Files.getAttribute(file, "unix:ctime")).toInstant().plusMillis(5);
        pass(began);
        Files.writeString(tree.resolve("generated/output.txt"), text());

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertNewTree();
        assertEquals(content, Files.readString(aside.getFirst().resolve("generated/local.properties")),
                "the file from right before is in the copy");
    }

    @Test
    @DisplayName("a tree with an ignored file somebody put there between two jobs of the setup is moved aside")
    void ignoredFileInBetween() throws Exception {
        add(planned);
        var generated = Files.createDirectories(tree.resolve("generated"));
        Files.writeString(generated.resolve("installed.txt"), text());
        var installed = Instant.now();
        pass(installed);
        var content = text();
        Files.writeString(generated.resolve("local.properties"), content);
        pass(Instant.now());
        var started = start();
        Files.writeString(generated.resolve("output.txt"), text());

        renewal.renew(repo, tree, List.of(new Span(began, installed), new Span(started, Instant.now())), aside::add);

        assertNewTree();
        assertEquals(content, Files.readString(aside.getFirst().resolve("generated/local.properties")),
                "the file in between is in the copy");
    }

    @Test
    @DisplayName("what two jobs of the setup wrote is deleted with the tree")
    void writtenByTwoJobs() throws Exception {
        add(planned);
        var generated = Files.createDirectories(tree.resolve("generated"));
        Files.writeString(generated.resolve("installed.txt"), text());
        var installed = Instant.now();
        pass(installed);
        var started = start();
        Files.writeString(generated.resolve("output.txt"), text());

        renewal.renew(repo, tree, List.of(new Span(began, installed), new Span(started, Instant.now())), aside::add);

        assertAll(
                () -> assertFalse(Files.exists(generated), "the tree was created anew"),
                () -> assertEquals(List.of(), aside, "what the two jobs left was not kept"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"skip-worktree", "assume-unchanged"})
    @DisplayName("a tree with an edited file git was told not to look at is moved aside")
    void hiddenFromGit(String flag) throws Exception {
        add(planned);
        var file = Files.writeString(tree.resolve("README.md"), "edited " + text());
        // the library reads one of the two flags and sets none of them for good
        var gitCli = Path.of("/usr/bin/git");
        assumeTrue(Files.isExecutable(gitCli), "the git command line is installed");
        var process = new ProcessBuilder(gitCli.toString(), "update-index", "--" + flag, "README.md")
                .directory(tree.toFile()).inheritIO().start();
        assertEquals(0, process.waitFor(), "git keeps the flag in its index");
        pass(Instant.now());
        began = start();
        var content = Files.readString(file);

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertNewTree();
        assertEquals(content, Files.readString(aside.getFirst().resolve("README.md")), "the edit is in the copy");
    }

    @Test
    @DisplayName("a tree with a file in a submodule, whose files git does not name, is moved aside")
    void fileInSubmodule() throws Exception {
        add(planned);
        var commit = git.open(tree).value().head();
        var content = text();
        var module = Files.createDirectories(tree.resolve("module"));
        try (var nested = Git.init().setDirectory(module.toFile()).call()) {
            Files.writeString(Files.createDirectories(module.resolve(".git/info")).resolve("exclude"), "local.properties\n");
            nested.commit().setMessage(text()).setAuthor(names.next(), names.next()).setSign(false).call();
        }
        Files.writeString(module.resolve("local.properties"), content);
        try (var repository = CommitPathRefusals.open(tree)) {
            var index = repository.lockDirCache();
            var builder = index.builder();
            builder.keep(0, index.getEntryCount());
            var link = new DirCacheEntry("module");
            link.setFileMode(FileMode.GITLINK);
            link.setObjectId(ObjectId.fromString(commit));
            builder.add(link);
            assertTrue(builder.commit(), "the index names the submodule");
        }
        pass(Instant.now());
        began = start();

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertNewTree();
        assertEquals(content, Files.readString(aside.getFirst().resolve("module/local.properties")),
                "the file of the submodule is in the copy");
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("a tree with a file whose name cannot be read is moved aside")
    void undecodableName() throws Exception {
        add(planned);
        // a name in Latin-1, which no path of this runtime spells
        var process = new ProcessBuilder("/bin/sh", "-c", "echo kept > \"$(printf 'a\\374b')\"")
                .directory(tree.toFile()).inheritIO().start();
        assertEquals(0, process.waitFor(), "the shell wrote the file");
        pass(Instant.now());
        began = start();

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertNewTree();
        try (var files = Files.list(aside.getFirst())) {
            assertEquals(1, files.filter(file -> file.getFileName().toString().startsWith("a")).count(),
                    "the file is in the copy");
        }
    }

    @Test
    @DisplayName("a tree with a file whose name is no path of this machine is moved aside")
    void nameThatIsNoPath() throws Exception {
        add(planned);
        GitOperations foreign = createMock(GitOperations.class);
        expect(foreign.worktreeList(repo)).andDelegateTo(git).anyTimes();
        expect(foreign.log(eq(repo), anyString(), eq(1))).andDelegateTo(git).anyTimes();
        expect(foreign.status(anyObject())).andReturn(GitResult.ok(new GitOperations.WorktreeStatus(new TreeSet<>(),
                new TreeSet<>(), new TreeSet<>(), new TreeSet<>(), new TreeSet<>(Set.of("a\0b"))))).anyTimes();
        expect(foreign.worktreeRemove(eq(repo), anyObject())).andDelegateTo(git).anyTimes();
        expect(foreign.releaseBranchReservation(repo, planned)).andDelegateTo(git).anyTimes();
        expect(foreign.worktreeAdd(anyObject())).andDelegateTo(git).anyTimes();
        replay(foreign);

        new GitTreeRenewal(foreign).renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertNewTree();
    }

    @ParameterizedTest(name = "the directory is there: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("a tree that holds the repository of a submodule stays as it is, because git would not let it go")
    void submoduleRepository(boolean there) throws Exception {
        var added = add(planned);
        var library = Files.createDirectories(repo.resolve(".git/worktrees").resolve(added.name())
                .resolve("modules/library"));
        if (!there) {
            Files.move(tree, temp.resolve("moved"));
        }

        assertAll(
                () -> assertThrows(IOException.class, () -> renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add),
                        "the renewal is refused"),
                () -> assertEquals(there, Files.exists(tree.resolve("README.md")), "the tree keeps its files"),
                () -> assertTrue(Files.exists(library), "the repository of the submodule stays"),
                () -> assertEquals(List.of(), aside, "nothing was moved aside"));
    }

    @Test
    @DisplayName("a tree whose index git is writing, or left locked, stays as it is, and the refusal names the lock")
    void lockedIndex() throws Exception {
        var added = add(planned);
        Files.createFile(repo.resolve(".git/worktrees").resolve(added.name()).resolve("index.lock"));

        var refusal = assertThrows(IOException.class,
                () -> renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add), "the renewal is refused");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("index.lock"), "the refusal names the lock"),
                () -> assertTrue(Files.exists(tree.resolve("README.md")), "the tree keeps its files"),
                () -> assertEquals(List.of(), aside, "nothing was moved aside"));
    }

    @Test
    @DisplayName("a tree is moved aside when the clock stands before the end of its setup")
    void clockSetBack() throws Exception {
        add(planned);
        Files.writeString(tree.resolve("README.md"), "edited " + text());

        renewal.renew(repo, tree, writtenUntil(Instant.now().plusSeconds(60)), aside::add);

        assertNewTree();
    }

    @Test
    @DisplayName("a repository somebody created where the tree was is moved aside")
    void repositoryInEmptyDirectory() throws Exception {
        add(planned);
        var interrupted = new GitTreeRenewal(failingOnce(true));
        assertThrows(IOException.class, () -> interrupted.renew(repo, tree, writtenUntil(Instant.now()), aside::add),
                "the tree cannot be added");
        var ended = Instant.now();
        pass(ended);
        Files.writeString(Files.createDirectory(tree.resolve(".git")).resolve("kept"), text());

        renewal.renew(repo, tree, writtenUntil(ended), aside::add);

        assertAll(
                () -> assertTrue(new GitTreeStatus(git).read(tree).atCommit(), "the tree is at its commit again"),
                () -> assertEquals(1, aside.size(), "what was at the path was moved aside"),
                () -> assertTrue(Files.exists(aside.getFirst().resolve(".git/kept")), "the repository is in the copy"));
    }

    @Test
    @DisplayName("a tree with a directory nobody may read is moved aside, and the next attempt has a new one")
    void unreadableDirectory() throws Exception {
        add(planned);
        var closed = Files.createDirectories(tree.resolve("generated/closed"));
        Files.setPosixFilePermissions(closed, Set.of());
        assumeFalse(Files.isReadable(closed), "the user of the test is bound by permissions");

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertNewTree();
        assertTrue(Files.exists(aside.getFirst().resolve("generated/closed")), "the directory is in the copy");
        Files.setPosixFilePermissions(aside.getFirst().resolve("generated/closed"), PosixFilePermissions.fromString("rwx------"));
    }

    @Test
    @DisplayName("a tree whose link file was replaced by a directory is moved aside")
    void directoryForLink() throws Exception {
        add(planned);
        Files.delete(tree.resolve(".git"));
        Files.writeString(Files.createDirectory(tree.resolve(".git")).resolve("kept"), text());

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertAll(
                () -> assertTrue(new GitTreeStatus(git).read(tree).atCommit(), "the tree is at its commit again"),
                () -> assertTrue(Files.exists(aside.getFirst().resolve(".git/kept")), "the directory is in the copy"));
    }

    @Test
    @DisplayName("a file written while the tree is looked at is moved aside with it")
    void writtenMeanwhile() throws Exception {
        add(planned);
        var ended = Instant.now();
        pass(ended);
        GitOperations watched = createMock(GitOperations.class);
        expect(watched.worktreeList(repo)).andDelegateTo(git).anyTimes();
        expect(watched.log(eq(repo), anyString(), eq(1))).andDelegateTo(git).anyTimes();
        expect(watched.status(anyObject())).andAnswer(() -> {
            var status = git.status((GitOperations.StatusInput) getCurrentArguments()[0]);
            Files.writeString(tree.resolve("README.md"), planned);
            return status;
        }).anyTimes();
        expect(watched.worktreeRemove(eq(repo), anyObject())).andDelegateTo(git).anyTimes();
        expect(watched.releaseBranchReservation(repo, planned)).andDelegateTo(git).anyTimes();
        expect(watched.worktreeAdd(anyObject())).andDelegateTo(git).anyTimes();
        replay(watched);

        new GitTreeRenewal(watched).renew(repo, tree, writtenUntil(ended), aside::add);

        assertNewTree();
        assertEquals(planned, Files.readString(aside.getFirst().resolve("README.md")), "the edit is in the copy");
    }

    @Test
    @DisplayName("a tree is moved aside when nobody knows when its setup ended")
    void unknownEnd() throws Exception {
        add(planned);

        renewal.renew(repo, tree, List.of(), aside::add);

        assertNewTree();
    }

    @Test
    @DisplayName("a file the script gave a time in the future is the script's")
    void futureTime() throws Exception {
        add(planned);
        var file = Files.writeString(tree.resolve("fixture.txt"), text());
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().plusSeconds(10_000)));

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertAll(
                () -> assertFalse(Files.exists(file), "the tree was created anew"),
                () -> assertEquals(List.of(), aside, "what the script left was not kept"));
    }

    @ParameterizedTest(name = "naming its tree: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("an entry a stopped addition left half written is removed, so the tree keeps its name in git")
    void halfWrittenEntry(boolean named) throws Exception {
        var before = add(planned);
        var interrupted = new GitTreeRenewal(failingOnce(true));
        assertThrows(IOException.class, () -> interrupted.renew(repo, tree, writtenUntil(Instant.now()), aside::add),
                "the tree cannot be added");
        var entry = Files.createDirectories(repo.resolve(".git/worktrees").resolve(before.name()));
        Files.writeString(entry.resolve("locked"), "initializing\n");
        if (named) {
            Files.writeString(entry.resolve("gitdir"), tree.resolve(".git") + "\n");
        }

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertEquals(before.name(), listed().name(), "git calls the tree as before");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"rebase-merge", "rebase-apply", "MERGE_HEAD", "CHERRY_PICK_HEAD", "REVERT_HEAD", "BISECT_LOG",
            "sequencer"})
    @DisplayName("a tree in the middle of an operation of git stays as it is")
    void operationUnderWay(String operation) throws Exception {
        var added = add(planned);
        Files.createFile(repo.resolve(".git/worktrees").resolve(added.name()).resolve(operation));

        assertAll(
                () -> assertThrows(IOException.class, () -> renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add),
                        "the renewal is refused"),
                () -> assertTrue(Files.exists(tree.resolve("README.md")), "the tree keeps its files"));
    }

    @Test
    @DisplayName("a renewal that fails before its deletion leaves the lock of a stopped addition")
    void lockStays() throws Exception {
        var added = add(planned);
        var lock = repo.resolve(".git/worktrees").resolve(added.name()).resolve("locked");
        Files.writeString(lock, "initializing");
        var failing = new GitTreeRenewal(failingOnce(false));

        assertAll(
                () -> assertThrows(IOException.class, () -> failing.renew(repo, tree, writtenUntil(Instant.now()), aside::add),
                        "its commit cannot be read"),
                () -> assertTrue(Files.exists(lock), "the tree still counts as incomplete"));
    }

    @Test
    @DisplayName("a tree whose addition was stopped is created anew, and its lock is released")
    void stoppedAddition() throws Exception {
        var added = add(planned);
        Files.writeString(repo.resolve(".git/worktrees").resolve(added.name()).resolve("locked"), "initializing");
        Files.delete(tree.resolve("README.md"));

        renewal.renew(repo, tree, writtenUntil(Instant.now()), aside::add);

        assertAll(
                () -> assertFalse(listed().locked(), "the lock of the addition is gone"),
                () -> assertTrue(new GitTreeStatus(git).read(tree).atCommit(), "the tree is complete"));
    }

    @Test
    @DisplayName("a worktree the product did not create for a plan is never deleted")
    void foreignTrees() {
        for (var foreign : List.of(repo.resolve(names.next()), repo.resolve(".marshall/local/worktrees/_epics"))) {
            tree = foreign;
            add(null);

            assertThrows(IOException.class, () -> renewal.renew(repo, foreign, writtenUntil(Instant.now()), aside::add), "the renewal is refused");
            assertTrue(Files.exists(foreign.resolve("README.md")), "the worktree keeps its files");
        }
    }
}
