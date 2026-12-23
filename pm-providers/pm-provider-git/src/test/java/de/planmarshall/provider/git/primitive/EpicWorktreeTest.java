/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.primitive;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.domain.EmailGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.RefUpdate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.spi.EpicWorktreeUncommittedPort;
import de.planmarshall.core.spi.EpicWorktreeUnpushedPort;
import de.planmarshall.provider.git.GitOperations.CommitInput;
import de.planmarshall.provider.git.GitOperations.Identity;
import de.planmarshall.provider.git.JGitOperations;
import de.planmarshall.provider.git.primitive.EpicWorktree.EnsureState;
import de.planmarshall.provider.git.primitive.EpicWorktree.GuardVerdict;
import de.planmarshall.provider.git.testing.generators.GitGenerators;

/**
 * The shared epic worktree and the stranded-change guard: creation off {@code origin/<default branch>}, idempotent
 * reuse, recreation from the branch after {@code .marshall/local/} was deleted, the guard over the two EasyMock read
 * ports, and the adapters of the git contract.
 */
@EnableGeneratorController
@DisplayName("EpicWorktree")
class EpicWorktreeTest {

    /** The fixed epic branch of the shared worktree. */
    private static final String EPIC_BRANCH = "pm-mcp/epics";

    /** The contract prefix of the epic ledger paths. */
    private static final String EPICS = ".marshall/epics/";

    @TempDir
    Path temp;

    private TypedGenerator<String> names;
    private JGitOperations git;
    private Path repo;
    private String defaultBranch;
    private String originHead;
    private Identity author;
    private Identity committer;

    @BeforeEach
    void createRepository() throws Exception {
        names = GitGenerators.repositoryNames();
        git = new JGitOperations(RemotePolicy.localOnly());
        repo = temp.resolve("repo");
        defaultBranch = names.next();
        author = new Identity(Generators.letterStrings(3, 12).next(), new EmailGenerator().next());
        committer = new Identity(Generators.letterStrings(3, 12).next(), new EmailGenerator().next());
        assertTrue(git.init(repo, defaultBranch).isOk(), "the fixture repository is initialised");
        write(repo, "README.md", Generators.letterStrings(1, 40).next());
        commit(repo, List.of());
        originHead = git.open(repo).value().head();
        assertTrue(markOrigin(defaultBranch, originHead), "the origin tracking ref is recorded");
    }

    private boolean markOrigin(String defaultBranch, String commit) throws IOException {
        try (var jgit = Git.open(repo.toFile())) {
            var repository = jgit.getRepository();
            var update = repository.updateRef("refs/remotes/origin/" + defaultBranch);
            update.setNewObjectId(repository.resolve(commit));
            update.setForceUpdate(true);
            var result = update.update();
            return result == RefUpdate.Result.NEW || result == RefUpdate.Result.FORCED;
        }
    }

    private void write(Path root, String path, String content) throws IOException {
        var file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private void commit(Path root, List<String> paths) {
        var result = git.commit(CommitInput.builder()
                .root(root)
                .message(Generators.letterStrings(4, 30).next())
                .author(author)
                .committer(committer)
                .paths(paths)
                .build());
        assertTrue(result.isOk(), "the fixture commit is recorded");
    }

    private EpicWorktree worktree(EpicWorktreeUncommittedPort uncommitted, EpicWorktreeUnpushedPort unpushed) {
        return new EpicWorktree(repo, defaultBranch, git, uncommitted, unpushed);
    }

    private EpicWorktreeUncommittedPort untouchedUncommitted() {
        EpicWorktreeUncommittedPort port = createMock(EpicWorktreeUncommittedPort.class);
        expect(port.uncommittedPaths(repo)).andReturn(new TreeSet<>()).anyTimes();
        replay(port);
        return port;
    }

    private EpicWorktreeUnpushedPort untouchedUnpushed() {
        EpicWorktreeUnpushedPort port = createMock(EpicWorktreeUnpushedPort.class);
        expect(port.unpushedPaths(repo)).andReturn(new TreeSet<>()).anyTimes();
        replay(port);
        return port;
    }

    private static SortedSet<String> paths(String... values) {
        return new TreeSet<>(List.of(values));
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (var paths = Files.walk(root)) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    @Nested
    @DisplayName("ensure")
    class Ensure {

        @Test
        @DisplayName("creates the worktree once on the fixed branch off origin/<default branch>")
        void firstCreation() {
            var worktree = worktree(untouchedUncommitted(), untouchedUnpushed());

            var first = worktree.ensure();

            var info = git.open(first.path()).value();
            assertAll("the first creation",
                    () -> assertEquals(EnsureState.CREATED, first.state(), "the first ensure reports created"),
                    () -> assertTrue(Files.isDirectory(first.path()), "the first ensure creates the worktree"),
                    () -> assertEquals(EPIC_BRANCH, info.branch(), "the worktree is on the epic branch"),
                    () -> assertEquals(originHead, info.head(), "the epic branch starts at the origin head"));
        }

        @Test
        @DisplayName("a second call reuses the worktree and changes nothing")
        void idempotentReuse() {
            var worktree = worktree(untouchedUncommitted(), untouchedUnpushed());

            var first = worktree.ensure();
            var second = worktree.ensure();

            assertAll("the idempotent reuse",
                    () -> assertEquals(EnsureState.CREATED, first.state(), "the first ensure reports created"),
                    () -> assertEquals(EnsureState.REUSED, second.state(), "the second ensure reports reused"),
                    () -> assertEquals(first.path(), second.path(), "the second ensure answers the same tree"),
                    () -> assertFalse(git.worktreeList(repo).value().isEmpty(), "the worktree list is readable"),
                    () -> assertEquals(2, git.worktreeList(repo).value().size(),
                            "the repository holds the main and one linked tree"));
        }

        @Test
        @DisplayName("a live worktree on another branch is refused without changing it")
        void wrongBranchRefused() throws Exception {
            var worktree = worktree(untouchedUncommitted(), untouchedUnpushed());
            var created = worktree.ensure();
            try (var jgit = Git.open(created.path().toFile())) {
                jgit.checkout().setName("other-branch").setCreateBranch(true).call();
            }

            var refusal = assertThrows(IllegalStateException.class, worktree::ensure,
                    "an existing worktree on another branch is refused");

            assertAll("the branch refusal",
                    () -> assertTrue(refusal.getMessage().contains(EPIC_BRANCH),
                            "the refusal names the fixed epic branch"),
                    () -> assertTrue(Files.isDirectory(created.path()), "the live worktree stays in place"),
                    () -> assertEquals("other-branch", git.open(created.path()).value().branch(),
                            "the worktree branch is not changed"));
        }

        @Test
        @DisplayName("recreates the worktree from its branch when .marshall/local/ was deleted")
        void deletedWorktreeRecreated() throws Exception {
            var worktree = worktree(untouchedUncommitted(), untouchedUnpushed());
            var created = worktree.ensure();
            var ledgerPath = EPICS + names.next() + "/epic.json";
            write(created.path(), ledgerPath, Generators.letterStrings(1, 40).next());
            commit(created.path(), List.of(ledgerPath));
            var branchHead = git.open(created.path()).value().head();
            deleteRecursively(repo.resolve(".marshall/local"));

            var again = worktree.ensure();

            var info = git.open(again.path()).value();
            assertAll("the recreated worktree",
                    () -> assertEquals(EnsureState.CREATED, again.state(), "the recreation reports created"),
                    () -> assertTrue(Files.exists(again.path().resolve(ledgerPath)),
                            "the recreated worktree holds the ledger file"),
                    () -> assertEquals(EPIC_BRANCH, info.branch(), "the recreated tree is on the epic branch"),
                    () -> assertEquals(branchHead, info.head(), "the recreated branch keeps its commit"));
        }
    }

    @Nested
    @DisplayName("ensure behind its guards")
    class EnsureGuards {

        @Test
        @DisplayName("ensure with a stranded change throws the refusal and creates no worktree")
        void strandedChangeCreatesNoWorktree() {
            var stranded = EPICS + names.next() + "/epic.json";
            EpicWorktreeUncommittedPort uncommitted = createMock(EpicWorktreeUncommittedPort.class);
            expect(uncommitted.uncommittedPaths(repo)).andReturn(paths(stranded));
            replay(uncommitted);
            var epic = worktree(uncommitted, untouchedUnpushed());

            var refusal = assertThrows(IllegalStateException.class, epic::ensure,
                    "the stranded change blocks the worktree");

            assertAll("the refused ensure",
                    () -> assertEquals(EpicWorktree.STRANDED_REFUSAL + ": " + paths(stranded), refusal.getMessage(),
                            "the refusal names the code and the path"),
                    () -> assertFalse(Files.exists(epic.worktreePath()), "no worktree directory is created"),
                    () -> assertEquals(1, git.worktreeList(repo).value().size(), "git lists the primary alone"),
                    () -> assertFalse(git.log(repo, "refs/heads/" + EPIC_BRANCH, 1).isOk(),
                            "the epic branch is not created"));
        }

        @Test
        @DisplayName("a symbolic link at .marshall/local is refused and nothing is written through it")
        void symbolicLinkOnTheWayIsRefused(@TempDir Path elsewhere) throws Exception {
            Files.createDirectories(repo.resolve(".marshall"));
            Files.createSymbolicLink(repo.resolve(".marshall/local"), elsewhere);
            var epic = worktree(untouchedUncommitted(), untouchedUnpushed());

            assertThrows(IllegalStateException.class, epic::ensure, "a symbolic link is never followed");

            try (var entries = Files.list(elsewhere)) {
                assertEquals(0L, entries.count(), "nothing is written outside the project");
            }
        }

        @Test
        @DisplayName("a symbolic link at the worktree's own name is refused as well")
        void symbolicLinkAtTheWorktreeIsRefused(@TempDir Path elsewhere) throws Exception {
            var worktrees = Files.createDirectories(repo.resolve(WorktreeRoots.WORKTREES));
            var key = names.next();
            Files.createSymbolicLink(worktrees.resolve(key), elsewhere);

            assertThrows(IllegalStateException.class, () -> WorktreeRoots.below(repo, key),
                    "a link at the worktree is refused");
        }

        @Test
        @DisplayName("a key that leaves the worktree directory is refused, and a plain one resolves below it")
        void keyStaysBelowTheWorktreeDirectory() {
            var key = names.next();

            assertAll("the worktree key",
                    () -> assertThrows(IllegalStateException.class, () -> WorktreeRoots.below(repo, "../" + key),
                            "a parent segment leaves the directory"),
                    () -> assertThrows(IllegalStateException.class, () -> WorktreeRoots.below(repo, "."),
                            "the directory itself is no worktree"),
                    () -> assertEquals(repo.toAbsolutePath().normalize().resolve(WorktreeRoots.WORKTREES)
                            .resolve(key), WorktreeRoots.below(repo, key), "a plain key resolves below it"));
        }
    }

    @Nested
    @DisplayName("stranded-change guard")
    class StrandedChangeGuard {

        @Test
        @DisplayName("an uncommitted stranded change is refused with its paths")
        void uncommittedRefused() {
            var stranded = EPICS + names.next() + "/epic.json";
            EpicWorktreeUncommittedPort uncommitted = createMock(EpicWorktreeUncommittedPort.class);
            EpicWorktreeUnpushedPort unpushed = createMock(EpicWorktreeUnpushedPort.class);
            expect(uncommitted.uncommittedPaths(repo)).andReturn(paths(stranded));
            expect(unpushed.unpushedPaths(repo)).andReturn(paths());

            replay(uncommitted, unpushed);
            var verdict = worktree(uncommitted, unpushed).guardStrandedChanges();
            verify(uncommitted, unpushed);

            var refusal = assertInstanceOf(GuardVerdict.Stranded.class, verdict, "the guard refuses the change");
            assertAll("the uncommitted refusal",
                    () -> assertEquals(paths(stranded), refusal.paths(), "the refusal names the path"),
                    () -> assertEquals(EpicWorktree.STRANDED_REFUSAL, refusal.refusal(),
                            "the refusal names the policy code"),
                    () -> assertFalse(refusal.permitsWrite(), "the stranded change blocks the write"));
        }

        @Test
        @DisplayName("an unpushed stranded change is refused with its paths")
        void unpushedRefused() {
            var stranded = EPICS + names.next() + "/epic.json";
            EpicWorktreeUncommittedPort uncommitted = createMock(EpicWorktreeUncommittedPort.class);
            EpicWorktreeUnpushedPort unpushed = createMock(EpicWorktreeUnpushedPort.class);
            expect(uncommitted.uncommittedPaths(repo)).andReturn(paths());
            expect(unpushed.unpushedPaths(repo)).andReturn(paths(stranded));

            replay(uncommitted, unpushed);
            var verdict = worktree(uncommitted, unpushed).guardStrandedChanges();
            verify(uncommitted, unpushed);

            var refusal = assertInstanceOf(GuardVerdict.Stranded.class, verdict, "the guard refuses the change");
            assertAll("the unpushed refusal",
                    () -> assertEquals(paths(stranded), refusal.paths(), "the refusal names the path"),
                    () -> assertEquals("ledger_changes_stranded", refusal.refusal(),
                            "the refusal code is the contract form"),
                    () -> assertFalse(refusal.permitsWrite(), "the stranded change blocks the write"));
        }

        @Test
        @DisplayName("a clean primary checkout is permitted")
        void cleanControl() {
            EpicWorktreeUncommittedPort uncommitted = createMock(EpicWorktreeUncommittedPort.class);
            EpicWorktreeUnpushedPort unpushed = createMock(EpicWorktreeUnpushedPort.class);
            expect(uncommitted.uncommittedPaths(repo)).andReturn(paths());
            expect(unpushed.unpushedPaths(repo)).andReturn(paths());

            replay(uncommitted, unpushed);
            var verdict = worktree(uncommitted, unpushed).guardStrandedChanges();
            verify(uncommitted, unpushed);

            assertInstanceOf(GuardVerdict.Clear.class, verdict, "the clean checkout is permitted");
            assertTrue(verdict.permitsWrite(), "the clean verdict permits the write");
        }

        @Test
        @DisplayName("the same change is refused before the operator adopts it and allowed once after adoption")
        void adoptedChange() throws Exception {
            var stranded = EPICS + names.next() + "/epic.json";
            EpicWorktreeUncommittedPort uncommitted = createMock(EpicWorktreeUncommittedPort.class);
            EpicWorktreeUnpushedPort unpushed = createMock(EpicWorktreeUnpushedPort.class);
            expect(uncommitted.uncommittedPaths(repo)).andReturn(paths(stranded)).andReturn(paths()).anyTimes();
            expect(unpushed.unpushedPaths(repo)).andReturn(paths()).anyTimes();

            replay(uncommitted, unpushed);
            var worktree = worktree(uncommitted, unpushed);
            var before = worktree.guardStrandedChanges();
            var after = worktree.guardStrandedChanges();
            verify(uncommitted, unpushed);

            // The operator's adopt verb is owed outside (plan-marshall-mcp); the fixture models its effect on the
            // primary checkout and the ledger write that follows in the worktree.
            var created = worktree.ensure();
            var written = created.path().resolve(stranded);
            Files.createDirectories(written.getParent());
            Files.writeString(written, Generators.letterStrings(1, 40).next(), StandardCharsets.UTF_8);
            commit(created.path(), List.of(stranded));

            assertAll("the adopted change",
                    () -> assertInstanceOf(GuardVerdict.Stranded.class, before, "the guard refuses before adoption"),
                    () -> assertInstanceOf(GuardVerdict.Clear.class, after, "the guard allows after adoption"),
                    () -> assertTrue(Files.exists(written), "the adopted change is written in the tree"),
                    () -> assertEquals(EPIC_BRANCH, git.open(created.path()).value().branch(),
                            "the written change is on the epic branch"));
        }

        @Test
        @DisplayName("a read that fails is never a clean verdict")
        void failedReadIsNoCleanVerdict() {
            EpicWorktreeUncommittedPort uncommitted = createMock(EpicWorktreeUncommittedPort.class);
            EpicWorktreeUnpushedPort unpushed = createMock(EpicWorktreeUnpushedPort.class);
            expect(uncommitted.uncommittedPaths(repo)).andThrow(new IllegalStateException("status unreadable"));

            replay(uncommitted, unpushed);
            var worktree = worktree(uncommitted, unpushed);
            var failure = assertThrows(IllegalStateException.class, worktree::guardStrandedChanges,
                    "the failed read is not a clean verdict");
            verify(uncommitted);

            assertTrue(failure.getMessage().contains("status unreadable"), "the failure names the failed read");
        }
    }

    @Nested
    @DisplayName("git adapters")
    class Adapters {

        @Test
        @DisplayName("the uncommitted adapter reads the changed epic paths of the primary checkout")
        void uncommittedAdapter() throws Exception {
            var ledger = EPICS + names.next() + "/epic.json";
            write(repo, ledger, Generators.letterStrings(1, 40).next());
            write(repo, "outside-" + names.next() + ".txt", Generators.letterStrings(1, 40).next());

            var found = EpicWorktree.uncommittedPort(git).uncommittedPaths(repo);

            assertAll("the uncommitted adapter",
                    () -> assertEquals(paths(ledger), found, "the adapter reports the uncommitted path"),
                    () -> assertFalse(found.contains("README.md"), "the adapter ignores other paths"));
        }

        @Test
        @DisplayName("the unpushed adapter reads the epic paths of commits not pushed")
        void unpushedAdapter() throws Exception {
            var ledger = EPICS + names.next() + "/epic.json";
            write(repo, ledger, Generators.letterStrings(1, 40).next());
            commit(repo, List.of(ledger));

            var found = EpicWorktree.unpushedPort(git, defaultBranch).unpushedPaths(repo);

            assertEquals(paths(ledger), found, "the adapter reports the unpushed path");
        }

        @Test
        @DisplayName("the unpushed adapter finds ledger divergence retained by a merge whose path log is empty")
        void unpushedAdapterFindsMergeDivergence() throws Exception {
            var ledger = EPICS + names.next() + "/epic.json";
            write(repo, ledger, Generators.letterStrings(1, 40).next());
            commit(repo, List.of(ledger));
            var headA = git.open(repo).value().head();
            try (var jgit = Git.open(repo.toFile())) {
                jgit.checkout().setName("upstream-base").setCreateBranch(true).setStartPoint(headA).call();
            }
            write(repo, ledger, Generators.letterStrings(1, 40).next());
            commit(repo, List.of(ledger));
            var headB = git.open(repo).value().head();
            assertTrue(markOrigin(defaultBranch, headB), "the origin base moves to the child commit");
            try (var jgit = Git.open(repo.toFile())) {
                jgit.checkout().setName(defaultBranch).call();
                var repository = jgit.getRepository();
                var a = repository.parseCommit(ObjectId.fromString(headA));
                var inserter = repository.newObjectInserter();
                var merge = new CommitBuilder();
                merge.setTreeId(a.getTree().getId());
                merge.setParentIds(a.getId(), ObjectId.fromString(headB));
                var ident = new PersonIdent(Generators.letterStrings(3, 12).next(),
                        new EmailGenerator().next());
                merge.setAuthor(ident);
                merge.setCommitter(ident);
                merge.setMessage("merge -s ours");
                var mergeId = inserter.insert(merge);
                inserter.flush();
                var update = repository.updateRef("refs/heads/" + defaultBranch);
                update.setNewObjectId(mergeId);
                update.setForceUpdate(true);
                assertSame(RefUpdate.Result.FORCED, update.update(), "the local branch points at the merge");
            }

            var found = EpicWorktree.unpushedPort(git, defaultBranch).unpushedPaths(repo);

            assertTrue(found.contains(ledger), "the merge divergence names the ledger path");
        }

        @Test
        @DisplayName("the unpushed adapter reports nothing for a clean checkout only behind the remote default")
        void unpushedAdapterCleanBehindRemote() throws Exception {
            var ledger = EPICS + names.next() + "/epic.json";
            var headA = git.open(repo).value().head();
            try (var jgit = Git.open(repo.toFile())) {
                jgit.checkout().setName("remote-advance").setCreateBranch(true).setStartPoint(headA).call();
            }
            write(repo, ledger, Generators.letterStrings(1, 40).next());
            commit(repo, List.of(ledger));
            var headB = git.open(repo).value().head();
            assertTrue(markOrigin(defaultBranch, headB), "the origin base advances to the child commit");
            try (var jgit = Git.open(repo.toFile())) {
                jgit.checkout().setName(defaultBranch).call();
            }

            var found = EpicWorktree.unpushedPort(git, defaultBranch).unpushedPaths(repo);

            assertTrue(found.isEmpty(), "a remote-only ledger advance is not stranded");
        }
    }
}
