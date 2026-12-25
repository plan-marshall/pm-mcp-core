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

import java.io.IOException;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.git.document.core.RepositoryOperations;
import de.cuioss.git.document.core.worktrees.JGitWorktreeOperations;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.GitOperations.StatusInput;
import de.planmarshall.provider.git.GitOperations.UnstageInput;
import de.planmarshall.provider.git.GitOperations.Worktree;
import de.planmarshall.provider.git.GitOperations.WorktreeAddInput;

/**
 * What {@link JGitOperations} offers for the state a stopped run leaves in a linked worktree: the reason of its lock,
 * the release of the lock an addition holds while it writes the worktree, and the index put back to {@code HEAD} at
 * named paths.
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): what a stopped run leaves in a linked worktree")
class JGitOperationsLeftoverTest extends JGitOperationsFixtures {

    // git's own layout: the lock file of a linked worktree's administration directory
    private static final String LOCK_FILE = "locked";

    // git's own layout: the lock file of the main worktree's index
    private static final String INDEX_LOCK = ".git/index.lock";

    private Worktree add(String name) {
        // fixture path: the worktree directory of the enrolled project
        var result = git.worktreeAdd(new WorktreeAddInput(repo, repo.resolve(".marshall/local/worktrees").resolve(name),
                null, false, HEAD));
        assertEquals(GitOutcome.OK, result.outcome(), "the linked worktree is added");
        return result.value();
    }

    private Path lock(String name) {
        return repo.resolve(".git/worktrees").resolve(name).resolve(LOCK_FILE);
    }

    private Worktree listed(Worktree worktree) {
        return git.worktreeList(repo).value().stream().filter(entry -> entry.path().equals(worktree.path()))
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("a lock names its reason: the word of an addition, a person's text, none, and null when unlocked")
    void namesTheLockReason() throws Exception {
        var initializingName = names.next();
        var personName = names.next();
        var emptyName = names.next();
        var initializing = add(initializingName);
        var person = add(personName);
        var empty = add(emptyName);
        var unlocked = add(names.next());
        var reason = text();
        Files.writeString(lock(initializingName), GitOperations.LOCK_INITIALIZING + "\n", StandardCharsets.UTF_8);
        Files.writeString(lock(personName), reason, StandardCharsets.UTF_8);
        Files.createFile(lock(emptyName));

        assertAll("the reason of each lock",
                () -> assertEquals(GitOperations.LOCK_INITIALIZING, listed(initializing).lockReason(),
                        "the addition's lock names its word, trimmed"),
                () -> assertTrue(listed(initializing).initializing(), "the addition's lock is told as such"),
                () -> assertEquals(reason, listed(person).lockReason(), "a person's lock names its text"),
                () -> assertFalse(listed(person).initializing(), "a person's lock is no addition's lock"),
                () -> assertEquals("", listed(empty).lockReason(), "a lock without a reason names none"),
                () -> assertFalse(listed(empty).initializing(), "a lock without a reason is not an addition's"),
                () -> assertNull(listed(unlocked).lockReason(), "an unlocked worktree has no reason"),
                () -> assertNull(git.worktreeList(repo).value().getFirst().lockReason(),
                        "the main worktree has no lock reason"));
    }

    @Test
    @DisplayName("a lock whose reason cannot be read as text is somebody's lock, and the listing still answers")
    void anUnreadableReasonIsSomebodysLock() throws Exception {
        var latinName = names.next();
        var directoryName = names.next();
        var latin = add(latinName);
        var directory = add(directoryName);
        // a reason in ISO-8859-1, which is no UTF-8: the byte of an e with an acute accent between two letters
        Files.write(lock(latinName), new byte[]{'r', (byte) 0xE9, 's'});
        Files.createDirectory(lock(directoryName));

        var listing = git.worktreeList(repo);

        assertAll("the listing beside an unreadable reason",
                () -> assertEquals(GitOutcome.OK, listing.outcome(), "the listing is not failed by a reason"),
                () -> assertFalse(listed(latin).initializing(), "a reason that is no UTF-8 is no addition's"),
                () -> assertEquals(GitOutcome.WORKTREE_LOCKED, git.releaseInitializingLock(repo, latin.path())
                        .outcome(), "such a lock is not released"),
                () -> assertEquals("", listed(directory).lockReason(), "a lock that is no file names no reason"));
    }

    @Test
    @DisplayName("the lock of an addition is released for a worktree named through a symbolic link")
    void releasesThroughALink() throws Exception {
        var name = names.next();
        var worktree = add(name);
        Files.writeString(lock(name), GitOperations.LOCK_INITIALIZING, StandardCharsets.UTF_8);
        var link = Files.createSymbolicLink(temp.resolve(names.next()), worktree.path());

        var released = git.releaseInitializingLock(repo, link);

        assertAll("the release through a link",
                () -> assertEquals(GitOutcome.OK, released.outcome(), "the linked path names the worktree"),
                () -> assertFalse(Files.exists(lock(name)), "the lock file of the worktree is gone"));
    }

    @Test
    @DisplayName("only the lock of an addition is released; another lock, no lock and no worktree are answered")
    void releasesTheInitializingLockOnly() throws Exception {
        var initializingName = names.next();
        var personName = names.next();
        var initializing = add(initializingName);
        var person = add(personName);
        var unlocked = add(names.next());
        Files.writeString(lock(initializingName), GitOperations.LOCK_INITIALIZING, StandardCharsets.UTF_8);
        Files.writeString(lock(personName), text(), StandardCharsets.UTF_8);
        Path plain = Files.createDirectories(temp.resolve(names.next()));

        var released = git.releaseInitializingLock(repo, initializing.path());

        assertAll("the release of a lock",
                () -> assertEquals(GitOutcome.OK, released.outcome(), "the addition's lock is released"),
                () -> assertEquals(initializing.path(), released.value(), "the answer names the worktree"),
                () -> assertFalse(Files.exists(lock(initializingName)), "the lock file is gone"),
                () -> assertEquals(GitOutcome.OK, git.worktreeRemove(repo, initializing.path()).outcome(),
                        "the released worktree is removed without force"),
                () -> assertEquals(GitOutcome.WORKTREE_LOCKED,
                        git.releaseInitializingLock(repo, person.path()).outcome(), "a person's lock is refused"),
                () -> assertTrue(Files.exists(lock(personName)), "a person's lock file stays"),
                () -> assertEquals(GitOutcome.NOT_FOUND, git.releaseInitializingLock(repo, unlocked.path()).outcome(),
                        "an unlocked worktree has no lock to release"),
                () -> assertEquals(GitOutcome.WORKTREE_NOT_FOUND,
                        git.releaseInitializingLock(repo, temp.resolve(names.next())).outcome(),
                        "an unknown worktree is not found"),
                () -> assertEquals(GitOutcome.WORKTREE_NOT_FOUND, git.releaseInitializingLock(repo, repo).outcome(),
                        "the main worktree is no linked worktree"),
                () -> assertEquals(GitOutcome.NOT_A_REPOSITORY,
                        git.releaseInitializingLock(plain, initializing.path()).outcome(),
                        "a root outside a repository is refused"));
    }

    @Test
    @DisplayName("unstage puts the index back to HEAD at the named paths only and writes no file")
    void unstagePutsTheIndexBack() throws Exception {
        var added = file();
        var other = file();
        var changed = text();
        var fresh = text();
        write("README.md", changed);
        write(added, fresh);
        write(other, text());
        try (var jgit = Git.open(repo.toFile())) {
            jgit.add().addFilepattern("README.md").addFilepattern(added).addFilepattern(other).call();
        }

        var unstaged = git.unstage(new UnstageInput(repo, List.of("README.md", added)));

        try (var jgit = Git.open(repo.toFile())) {
            var status = jgit.status().call();
            assertAll("the index after the unstage",
                    () -> assertEquals(GitOutcome.OK, unstaged.outcome(), "the unstage answers OK"),
                    () -> assertEquals(List.of("README.md", added), unstaged.value(), "the answer names the paths"),
                    () -> assertFalse(status.getChanged().contains("README.md"), "the changed file is unstaged"),
                    () -> assertTrue(status.getModified().contains("README.md"), "its change stays in the file"),
                    () -> assertTrue(status.getUntracked().contains(added), "the new file is untracked again"),
                    () -> assertTrue(status.getAdded().contains(other), "a path not named stays staged"),
                    () -> assertEquals(changed, Files.readString(repo.resolve("README.md"), StandardCharsets.UTF_8),
                            "the changed file keeps its bytes"),
                    () -> assertEquals(fresh, Files.readString(repo.resolve(added), StandardCharsets.UTF_8),
                            "the new file keeps its bytes"));
        }
    }

    @Test
    @DisplayName("staged content the index alone holds is not put back: WORKTREE_DIRTY names it, the index stays")
    void unstageKeepsWhatOnlyTheIndexHolds() throws Exception {
        var atHead = Files.readString(repo.resolve("README.md"), StandardCharsets.UTF_8);
        var added = file();
        write("README.md", text());
        write(added, text());
        try (var jgit = Git.open(repo.toFile())) {
            jgit.add().addFilepattern("README.md").addFilepattern(added).call();
        }
        write("README.md", atHead);

        var changed = git.unstage(new UnstageInput(repo, List.of(added, "README.md")));

        try (var jgit = Git.open(repo.toFile())) {
            var status = jgit.status().call();
            assertAll("the unstage beside content only the index holds",
                    () -> assertEquals(GitOutcome.WORKTREE_DIRTY, changed.outcome(), "the unstage is refused"),
                    () -> assertEquals("README.md", changed.detail(), "the answer names the staged path"),
                    () -> assertTrue(status.getChanged().contains("README.md"), "the staged content stays"),
                    () -> assertTrue(status.getAdded().contains(added), "no other path is put back either"));
        }
    }

    private ObjectId stagedId(String path) throws IOException {
        try (var jgit = Git.open(repo.toFile())) {
            return jgit.getRepository().readDirCache().getEntry(path).getObjectId();
        }
    }

    @Test
    @DisplayName("staged content behind an entry marked assume-unchanged is told from the file: the index stays")
    void unstageReadsTheFileOfAnAssumedEntry() throws Exception {
        var atHead = Files.readString(repo.resolve("README.md"), StandardCharsets.UTF_8);
        write("README.md", text());
        try (var jgit = Git.open(repo.toFile())) {
            jgit.add().addFilepattern("README.md").call();
            assumeUnchanged(jgit.getRepository(), "README.md");
        }
        write("README.md", atHead);
        var staged = stagedId("README.md");

        var refused = git.unstage(new UnstageInput(repo, List.of("README.md")));

        assertAll("the unstage beside an assumed entry",
                () -> assertEquals(GitOutcome.WORKTREE_DIRTY, refused.outcome(), "the unstage is refused"),
                () -> assertEquals(staged, stagedId("README.md"), "the staged content stays"));
    }

    @Test
    @DisplayName("a staged removal of a file the head and the worktree hold is not put back either")
    void unstageKeepsAStagedRemoval() throws Exception {
        try (var jgit = Git.open(repo.toFile())) {
            jgit.rm().setCached(true).addFilepattern("README.md").call();
        }

        var removal = git.unstage(new UnstageInput(repo, List.of("README.md")));

        try (var jgit = Git.open(repo.toFile())) {
            var status = jgit.status().call();
            assertAll("the unstage beside a staged removal",
                    () -> assertEquals(GitOutcome.WORKTREE_DIRTY, removal.outcome(), "the unstage is refused"),
                    () -> assertTrue(status.getRemoved().contains("README.md"), "the staged removal stays"));
        }
    }

    @Test
    @DisplayName("the listing tells a locked index of a linked worktree and of the main one")
    void listsALockedIndex() throws Exception {
        var lockedName = names.next();
        var locked = add(lockedName);
        var free = add(names.next());
        Files.createFile(repo.resolve(".git/worktrees").resolve(lockedName).resolve("index.lock"));
        var mainBefore = git.worktreeList(repo).value().getFirst();
        Files.createFile(repo.resolve(INDEX_LOCK));

        assertAll("the index lock of each worktree",
                () -> assertTrue(listed(locked).indexLocked(), "the locked index is told"),
                () -> assertFalse(listed(locked).locked(), "the worktree itself is not locked"),
                () -> assertFalse(listed(free).indexLocked(), "an index without the file is free"),
                () -> assertFalse(mainBefore.indexLocked(), "the main index is free before"),
                () -> assertTrue(git.worktreeList(repo).value().getFirst().indexLocked(),
                        "the locked index of the main worktree is told"));
    }

    @Test
    @DisplayName("a held index lock is answered like any refusal: WORKTREE_LOCKED, the lock and the index stay")
    void unstageBesideAHeldIndexLock() throws Exception {
        var added = file();
        write(added, text());
        try (var jgit = Git.open(repo.toFile())) {
            jgit.add().addFilepattern(added).call();
        }
        var lock = Files.createFile(repo.resolve(INDEX_LOCK));

        var locked = git.unstage(new UnstageInput(repo, List.of(added)));

        try (var jgit = Git.open(repo.toFile())) {
            var status = jgit.status().call();
            assertAll("the unstage beside a held lock",
                    () -> assertEquals(GitOutcome.WORKTREE_LOCKED, locked.outcome(), "the held lock is the answer"),
                    () -> assertTrue(Files.exists(lock), "the lock file is not deleted"),
                    () -> assertTrue(status.getAdded().contains(added), "the staged file stays staged"));
        }
    }

    @Test
    @DisplayName("a file whose line endings git converts is the staged content: under text=auto a CRLF file is unstaged")
    void unstageComparesWhatGitStores() throws Exception {
        // git's own attribute line: every text file is stored with LF
        write(".gitattributes", "* text=auto\n");
        write("README.md", "one\r\ntwo\r\n");
        commit(text());
        var added = file();
        write(added, "three\r\nfour\r\n");
        write("README.md", "five\r\nsix\r\n");
        try (var jgit = Git.open(repo.toFile())) {
            jgit.add().addFilepattern(added).addFilepattern("README.md").call();
        }

        var unstaged = git.unstage(new UnstageInput(repo, List.of(added, "README.md")));

        try (var jgit = Git.open(repo.toFile())) {
            var status = jgit.status().call();
            assertAll("the unstage of converted files",
                    () -> assertEquals(GitOutcome.OK, unstaged.outcome(), "the unstage answers OK"),
                    () -> assertTrue(status.getUntracked().contains(added), "the new file is untracked again"),
                    () -> assertTrue(status.getModified().contains("README.md"), "the change stays in the file"),
                    () -> assertTrue(status.getChanged().isEmpty(), "no change stays in the index"));
        }
    }

    @Test
    @DisplayName("a lock somebody wrote after the listing is not released: the lock is read again")
    void aLockReplacedBehindTheListingStays() throws Exception {
        var name = names.next();
        var worktree = add(name);
        Files.writeString(lock(name), GitOperations.LOCK_INITIALIZING, StandardCharsets.UTF_8);
        var reason = text();
        var real = new JGitRepositoryOperations(RemotePolicy.localOnly());
        RepositoryOperations repositories = createMock(RepositoryOperations.class);
        expect(repositories.open(repo)).andAnswer(() -> real.open(repo)).once().andAnswer(() -> {
            Files.writeString(lock(name), reason, StandardCharsets.UTF_8);
            return real.open(repo);
        }).once();
        replay(repositories);
        var replacedBehindTheListing = new JGitOperations(repositories, new JGitWorktreeOperations());

        var released = replacedBehindTheListing.releaseInitializingLock(repo, worktree.path());

        assertAll("the release beside a replaced lock",
                () -> assertEquals(GitOutcome.WORKTREE_LOCKED, released.outcome(), "the other lock is refused"),
                () -> assertEquals(reason, Files.readString(lock(name), StandardCharsets.UTF_8),
                        "the lock keeps its reason text"),
                () -> verify(repositories));
    }

    @Test
    @DisplayName("unstage of a staged deletion brings the entry back; no path is nothing; a bad one is refused")
    void unstageEdges() throws Exception {
        try (var jgit = Git.open(repo.toFile())) {
            jgit.rm().addFilepattern("README.md").call();
        }
        Path plain = Files.createDirectories(temp.resolve(names.next()));

        var unstaged = git.unstage(new UnstageInput(repo, List.of("README.md")));

        var status = git.status(new StatusInput(repo, false)).value();
        assertAll("the edges of the unstage",
                () -> assertEquals(GitOutcome.OK, unstaged.outcome(), "the staged deletion is unstaged"),
                () -> assertTrue(status.deleted().contains("README.md"), "the file is missing, its entry is back"),
                () -> assertEquals(List.of(), git.unstage(new UnstageInput(repo, List.of())).value(),
                        "an empty path list changes nothing"),
                () -> assertEquals(GitOutcome.PATH_REFUSED,
                        git.unstage(new UnstageInput(repo, List.of("../" + file()))).outcome(),
                        "a path outside the root is refused"),
                () -> assertEquals(GitOutcome.NOT_A_REPOSITORY,
                        git.unstage(new UnstageInput(plain, List.of(file()))).outcome(),
                        "a root outside a repository is refused"),
                () -> assertThrows(NullPointerException.class, () -> new UnstageInput(repo, null),
                        "the paths are required"),
                () -> assertThrows(NullPointerException.class, () -> new UnstageInput(null, List.of()),
                        "the root is required"));
    }
}
