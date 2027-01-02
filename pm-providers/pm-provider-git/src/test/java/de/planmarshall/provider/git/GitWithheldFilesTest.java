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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.dircache.DirCacheEditor;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.treewalk.WorkingTreeIterator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.spi.WithheldFilesPort;

/**
 * The ignored secret files of a real repository (Job Runtime Specification § Worker Read Set, _Ignored secret files are
 * withheld_): listed in the main checkout, in every linked worktree below it and in every further root; never a tracked
 * file, never the content of a directory ignored as a whole; a link with the untracked file it names; a repository
 * within a checkout by its own rules; and a listing that cannot be read is a failure, while a root without git and a
 * directory that is gone have none. The file names are the contract: the compiled list.
 */
@EnableGeneratorController
@DisplayName("Withheld files of a git project")
class GitWithheldFilesTest extends JGitOperationsFixtures {

    private GitWithheldFiles withheld;

    @BeforeEach
    void ignoreSecrets() throws IOException {
        withheld = new GitWithheldFiles(git);
        write(".gitignore", ".env*\n*.key\n*.pem\n/target/\n/worktrees/\nplain.txt\nlinked*\n");
        commit(text());
        repo = repo.toRealPath();
    }

    private List<String> listed(Path... roots) throws IOException {
        var base = temp.toRealPath();
        return withheld.withheldFiles(List.of(roots)).stream().map(file -> base.relativize(file).toString()).toList();
    }

    @ParameterizedTest
    @CsvSource({".env,true", ".env.local,true", ".envrc,true", "server.pem,true", "server.key,true", "env,false",
            "my.env,false", "server.pem.txt,false", "keys,false", ".gitignore,false"})
    @DisplayName("the compiled list is .env*, *.pem and *.key")
    void compiledNames(String name, boolean secret) {
        assertEquals(secret, WithheldFilesPort.isSecretName(name), "the name is matched against the list");
    }

    @Test
    @DisplayName("an ignored secret file is listed at any depth, in the main checkout and in a linked worktree")
    void listsMainCheckoutAndWorktrees() throws Exception {
        write(".env", text());
        write("app/.env.local", text());
        write("untracked/deep/server.key", text());
        write("plain.txt", text());
        var worktree = repo.resolve("worktrees").resolve(names.next());
        Files.createDirectories(worktree.getParent());
        assertTrue(git.worktreeAdd(GitOperations.WorktreeAddInput.builder().root(repo).path(worktree)
                .branch(names.next()).createBranch(true).startPoint(HEAD).build()).isOk(), "the linked worktree is added");
        Files.writeString(worktree.resolve(".env"), text());

        assertEquals(List.of("repo/.env", "repo/app/.env.local", "repo/untracked/deep/server.key",
                        "repo/worktrees/" + worktree.getFileName() + "/.env"), listed(repo),
                "each ignored secret file of each checkout is listed");
    }

    @Test
    @DisplayName("a tree that waits in renewals/ has lost its entry of git: each file with the name of a secret is listed")
    void listsATreeOnItsWayAside() throws Exception {
        write(".gitignore", "/.marshall/local/\n");
        write("deploy.key", text());
        commit(text());
        var tree = repo.resolve(".marshall/local/worktrees").resolve(names.next());
        Files.createDirectories(tree.getParent());
        assertTrue(git.worktreeAdd(GitOperations.WorktreeAddInput.builder().root(repo).path(tree)
                .branch(names.next()).createBranch(true).startPoint(HEAD).build()).isOk(), "the linked worktree is added");
        Files.writeString(Files.createDirectories(tree.resolve("generated/deep")).resolve("server.key"), text());
        Files.writeString(tree.resolve(".env"), text());
        Files.writeString(tree.resolve("note.txt"), text());
        // what GitTreeRenewal does when the place for the tree is on another file system
        var staged = repo.resolve(".marshall/local/renewals").resolve(tree.getFileName() + "-1798884000000");
        Files.createDirectories(staged.getParent());
        Files.move(tree, staged);

        var place = "repo/.marshall/local/renewals/" + staged.getFileName();
        assertEquals(List.of(place + "/.env", place + "/deploy.key", place + "/generated/deep/server.key"), listed(repo),
                "each secret on its way is listed, a tracked one too");
    }

    @Test
    @DisplayName("a link in the place of renewals/ leads the listing nowhere outside the checkout")
    void linkInThePlaceOfWaitingTrees() throws Exception {
        write(".gitignore", "/.marshall/local/\n");
        Files.writeString(Files.createDirectories(temp.resolve("outside")).resolve("server.key"), text());
        Files.createDirectories(repo.resolve(".marshall/local"));
        Files.createSymbolicLink(repo.resolve(".marshall/local/renewals"), temp.resolve("outside").toRealPath());

        assertEquals(List.of(), listed(repo), "nothing outside the checkout is searched");
    }

    @Test
    @DisplayName("a file in the place of the directories of the product fails no listing")
    void fileInThePlaceOfTheDirectory() throws Exception {
        write(".marshall", text());
        write(".env", text());

        assertEquals(List.of("repo/.env"), listed(repo), "there is no tree on its way");
    }

    @Test
    @DisplayName("a place of the waiting trees that cannot be looked at fails the listing")
    void closedPlaceOfWaitingTrees() throws Exception {
        write(".gitignore", "/.marshall/local/\n");
        var local = Files.createDirectories(repo.resolve(".marshall/local/renewals/plan-1798884000000")).getParent()
                .getParent();
        Files.setPosixFilePermissions(local, Set.of());
        assumeFalse(Files.isReadable(local), "the user of the test is bound by permissions");
        try {
            var roots = List.of(repo);

            assertThrows(IOException.class, () -> withheld.withheldFiles(roots),
                    "nobody knows whether a secret waits there");
        } finally {
            Files.setPosixFilePermissions(local, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @DisplayName("a directory of a waiting tree that cannot be read fails the listing, and the failure says where")
    void unreadableOnItsWayAside() throws Exception {
        write(".gitignore", "/.marshall/local/\n");
        var closed = Files.createDirectories(repo.resolve(".marshall/local/renewals/plan-1798884000000/closed"));
        Files.setPosixFilePermissions(closed, Set.of());
        assumeFalse(Files.isReadable(closed), "the user of the test is bound by permissions");
        try {
            var roots = List.of(repo);

            var failure = assertThrows(IOException.class, () -> withheld.withheldFiles(roots),
                    "an incomplete list starts no worker");

            assertTrue(failure.getMessage().startsWith("The files of '%s' cannot be listed".formatted(closed)),
                    "the failure names the directory it is about");
        } finally {
            Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("rwx------"));
        }
    }

    private Path nested(String name) throws IOException {
        var nested = repo.resolve(name);
        assertTrue(git.init(nested, branch).isOk(), "the nested repository is initialised");
        Files.writeString(nested.resolve(".gitignore"), ".env\n/own/\n");
        Files.writeString(nested.resolve("README.md"), text());
        commitIn(nested, text());
        Files.writeString(nested.resolve(".env"), text());
        return nested;
    }

    @Test
    @DisplayName("an ignored secret in an untracked clone below the root is listed, by the clone's own rules")
    void listsAnUntrackedClone() throws Exception {
        var clone = nested("clone");
        Files.writeString(clone.resolve("server.pem"), text());
        Files.createDirectories(clone.resolve("own"));
        Files.writeString(clone.resolve("own/.env"), text());
        var inner = nested("clone/deep/inner");

        assertAll(
                () -> assertEquals(List.of("repo/clone/.env", "repo/clone/deep/inner/.env"), listed(repo),
                        "a clone and one within it are searched, each by its rules"),
                () -> assertTrue(Files.exists(inner.resolve(".git")), "the inner clone is a repository"));
    }

    @Test
    @DisplayName("an ignored secret in a submodule is listed, also where the outer rules would ignore the submodule")
    void listsASubmodule() throws Exception {
        write(".gitignore", ".env*\n/ignored-sub/\n");
        for (var name : List.of("ignored-sub", "sub")) {
            var submodule = nested(name);
            // git keeps the administration of a submodule in the outer repository and leaves a pointer to it
            var administration = repo.resolve(".git/modules").resolve(name);
            Files.createDirectories(administration.getParent());
            Files.move(submodule.resolve(".git"), administration);
            Files.writeString(submodule.resolve(".git"), "gitdir: ../.git/modules/" + name + "\n");
        }
        var commit = commitId();
        try (var opened = Git.open(repo.toFile())) {
            var index = opened.getRepository().lockDirCache();
            var editor = index.editor();
            for (var name : List.of("ignored-sub", "sub")) {
                editor.add(new DirCacheEditor.PathEdit(name) {

                    @Override
                    public void apply(DirCacheEntry entry) {
                        entry.setFileMode(FileMode.GITLINK);
                        entry.setObjectId(ObjectId.fromString(commit));
                    }
                });
            }
            assertTrue(editor.commit(), "the submodules are in the index");
        }

        assertEquals(List.of("repo/ignored-sub/.env", "repo/sub/.env"), listed(repo),
                "a tracked submodule is searched whatever the outer rules say");
    }

    @Test
    @DisplayName("a clone in a directory the outer repository ignores as a whole is not searched")
    void leavesAnIgnoredClone() throws Exception {
        nested("target/clone");
        write(".gitignore", ".env*\n/target/\n/clone/\n");
        nested("clone");

        assertEquals(List.of(), listed(repo), "an ignored directory stays one entry");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"gitdir: ../nowhere", "no pointer", "gitdir: \u0000", "directory",
            "HEAD alone"})
    @DisplayName("a directory whose .git is no repository is searched by the outer rules, as git does")
    void searchesADirectoryWithoutARepository(String content) throws Exception {
        write("fixture/.env", text());
        var dotGit = repo.resolve("fixture/.git");
        if ("directory".equals(content)) {
            Files.createDirectories(dotGit);
        } else if ("HEAD alone".equals(content)) {
            Files.createDirectories(dotGit);
            Files.writeString(dotGit.resolve("HEAD"), "ref: refs/heads/main\n");
        } else {
            Files.writeString(dotGit, content);
        }

        assertEquals(List.of("repo/fixture/.env"), listed(repo), "the secret beside it is not missed");
    }

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"objects,a file", "refs,a file", "HEAD,no reference", "HEAD,a directory", "HEAD,a foreign reference"})
    @DisplayName("a .git whose parts are of the wrong kind is no repository, as for git 2.53.0")
    void searchesADirectoryWithADamagedRepository(String part, String damage) throws Exception {
        var damaged = nested("fixture").resolve(".git").resolve(part);
        delete(damaged);
        switch (damage) {
            case "a directory" -> Files.createDirectories(damaged);
            case "a foreign reference" -> Files.writeString(damaged, "ref: elsewhere/main\n");
            default -> Files.writeString(damaged, "none\n");
        }
        Files.writeString(repo.resolve("fixture/.env.outer"), text());

        assertEquals(List.of("repo/fixture/.env", "repo/fixture/.env.outer"), listed(repo),
                "the outer rules decide on every file");
    }

    @ParameterizedTest(name = "HEAD leads to {0}, a repository: {1}")
    @CsvSource({"refs/heads/unborn,true", "elsewhere,false"})
    @DisplayName("a HEAD that is a link names a reference by its target, as for git 2.53.0")
    void readsAHeadThatIsALink(String target, boolean repository) throws Exception {
        var fixture = nested("fixture");
        var head = fixture.resolve(".git/HEAD");
        Files.delete(head);
        Files.createSymbolicLink(head, Path.of(target));

        assertEquals(repository, WorktreeStatusReader.isRepository(fixture), "the target decides, there or not");
    }

    @Test
    @DisplayName("a nested repository whose HEAD names a commit is searched by its own rules")
    void searchesADetachedRepository() throws Exception {
        var clone = nested("clone");
        Files.writeString(clone.resolve(".git/HEAD"), commitId() + "\n");
        Files.writeString(clone.resolve(".env.outer"), text());

        assertEquals(List.of("repo/clone/.env"), listed(repo), "the clone does not ignore the other file");
    }

    @Test
    @DisplayName("a nested repository that cannot be read is a failure and never a shorter listing")
    void failsOnUnreadableNestedRepository() throws Exception {
        var clone = nested("clone");
        Files.write(clone.resolve(".git/index"), new byte[]{1, 2, 3});

        var failure = assertThrows(IOException.class, () -> listed(repo), "a damaged nested index fails the listing");

        assertTrue(failure.getMessage().contains(clone.toString()), "the failure names the damaged repository");
    }

    @ParameterizedTest(name = "the listing of its worktrees answers {0}")
    @EnumSource(value = GitOutcome.class, names = {"OK", "FAILED"})
    @DisplayName("a nested repository that is gone when the listing reaches it holds no file and fails nothing")
    void leavesAVanishedRepository(GitOutcome outcome) throws Exception {
        write(".env", text());
        var first = nested("first");
        var second = nested("second");
        // a repository with linked worktrees is asked for them, which is when a build deletes both
        Files.createDirectories(first.resolve(".git/worktrees"));
        GitOperations vanishing = createMock(GitOperations.class);
        expect(vanishing.worktreeList(repo)).andReturn(GitResult.ok(List.of()));
        expect(vanishing.worktreeList(first)).andAnswer(() -> {
            delete(first);
            delete(second);
            return outcome == GitOutcome.OK ? GitResult.ok(List.of()) : GitResult.of(outcome, text());
        });
        replay(vanishing);

        var files = new GitWithheldFiles(vanishing).withheldFiles(List.of(repo));

        assertEquals(List.of(repo.resolve(".env")), files, "the files that are there are listed");
        verify(vanishing);
    }

    @Test
    @DisplayName("a linked worktree beside its nested repository is listed, one outside the project root is not")
    void listsAWorktreeBesideItsNestedRepository() throws Exception {
        var clone = nested("clone");
        // the outer repository ignores /worktrees/, so only the clone names the checkout in it
        var inside = repo.resolve("worktrees").resolve(names.next());
        var outside = repo.resolveSibling("outside").resolve(names.next());
        for (var worktree : List.of(inside, outside)) {
            var name = worktree.getParent().getFileName().toString();
            var added = clone.resolve("own").resolve(name);
            Files.createDirectories(added.getParent());
            assertTrue(git.worktreeAdd(GitOperations.WorktreeAddInput.builder().root(clone).path(added)
                    .branch(name).createBranch(true).startPoint(HEAD).build()).isOk(), "the linked worktree is added");
            // the operation adds below the clone only; git moves a worktree by its directory and the registered path
            Files.createDirectories(worktree.getParent());
            Files.move(added, worktree);
            Files.writeString(clone.resolve(".git/worktrees").resolve(name).resolve("gitdir"),
                    worktree.resolve(".git") + "\n");
            Files.writeString(worktree.resolve(".env"), text());
        }

        assertEquals(List.of("repo/clone/.env", "repo/worktrees/" + inside.getFileName() + "/.env"), listed(repo),
                "the project root bounds the listing, not the clone");
    }

    @Test
    @DisplayName("a repository whose administration has a name that ends with a space is one of its own")
    void followsAPointerThatEndsWithASpace() throws Exception {
        var clone = nested("clone");
        Files.writeString(clone.resolve(".env.tracked"), text());
        Files.move(clone.resolve(".git"), repo.resolve(".git/administration "));
        // git ends the pointer with a line end and takes everything before it as the path
        Files.writeString(clone.resolve(".git"), "gitdir: ../.git/administration \n");

        assertEquals(List.of("repo/clone/.env"), listed(repo), "the rules of the clone apply, not the outer ones");
    }

    @Test
    @DisplayName("a linked worktree of a nested repository is listed like one of the root")
    void listsTheWorktreesOfANestedRepository() throws Exception {
        var clone = nested("clone");
        var worktree = clone.resolve("own").resolve(names.next());
        Files.createDirectories(worktree.getParent());
        assertTrue(git.worktreeAdd(GitOperations.WorktreeAddInput.builder().root(clone).path(worktree)
                .branch(names.next()).createBranch(true).startPoint(HEAD).build()).isOk(), "the linked worktree is added");
        Files.writeString(worktree.resolve(".env"), text());

        assertEquals(List.of("repo/clone/.env", "repo/clone/own/" + worktree.getFileName() + "/.env"), listed(repo),
                "a worktree below an ignored directory of the clone is listed");
    }

    /**
     * A bare repository with linked worktrees at the given places, each with an ignored secret file: what
     * {@code git clone --bare} and {@code git worktree add} leave. It has no main worktree.
     */
    private List<Path> bareWith(Path store, Path... worktrees) throws Exception {
        var seed = nested("seed");
        var entries = new ArrayList<Path>();
        for (var worktree : worktrees) {
            var name = names.next();
            var added = seed.resolve("own").resolve(name);
            Files.createDirectories(added.getParent());
            assertTrue(git.worktreeAdd(GitOperations.WorktreeAddInput.builder().root(seed).path(added)
                    .branch(name).createBranch(true).startPoint(HEAD).build()).isOk(), "the linked worktree is added");
            // git moves a worktree by its directory and the two paths that name each other
            Files.createDirectories(worktree.getParent());
            Files.move(added, worktree);
            Files.writeString(seed.resolve(".git/worktrees").resolve(name).resolve("gitdir"),
                    worktree.resolve(".git") + "\n");
            Files.writeString(worktree.resolve(".git"), "gitdir: " + store.resolve("worktrees").resolve(name) + "\n");
            Files.writeString(worktree.resolve(".env"), text());
            entries.add(store.resolve("worktrees").resolve(name));
        }
        markBare(seed);
        Files.createDirectories(store.getParent());
        Files.move(seed.resolve(".git"), store);
        delete(seed);
        return entries;
    }

    /** Sets git's own mark of a repository without a main worktree. */
    private static void markBare(Path checkout) throws Exception {
        try (var opened = Git.open(checkout.toFile())) {
            var config = opened.getRepository().getConfig();
            config.setBoolean("core", null, "bare", true);
            config.save();
        }
    }

    /**
     * Moves the mark to where {@code git sparse-checkout set} in a linked worktree puts it, seen with git 2.53.0 on
     * 2026-12-28: out of {@code config} into {@code config.worktree} of the common directory, which
     * {@code extensions.worktreeConfig} switches on. The format version stays 0.
     */
    private static void moveMark(Path common) throws IOException {
        var config = common.resolve("config");
        var lines = Files.readString(config).lines().filter(line -> !line.strip().startsWith("bare")).toList();
        Files.writeString(config, String.join("\n", lines) + "\n[extensions]\n\tworktreeConfig = true\n");
        Files.writeString(common.resolve("config.worktree"), "[core]\n\tbare = true\n");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"store.git", "box/.git"})
    @DisplayName("a bare repository whose mark a sparse checkout moved to config.worktree is listed as before")
    void listsABareRepositoryAfterASparseCheckout(String store) throws Exception {
        var walked = repo.resolve("trees").resolve(names.next());
        var hidden = repo.resolve("worktrees").resolve(names.next());
        bareWith(repo.resolve(store), walked, hidden);
        var before = listed(repo);
        moveMark(repo.resolve(store));

        assertAll(
                () -> assertEquals(List.of("repo/trees/" + walked.getFileName() + "/.env",
                        "repo/worktrees/" + hidden.getFileName() + "/.env"), before, "both worktrees are listed before"),
                () -> assertEquals(before, listed(repo), "the moved mark takes no worktree away"));
    }

    @ParameterizedTest(name = "{0}")
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @ValueSource(strings = {"directory", "malformed", "denied"})
    @DisplayName("control: a config.worktree that cannot be read is a failure that names it, never an empty list")
    void failsOnAnUnreadableWorktreeConfiguration(String state) throws Exception {
        var store = repo.resolve("store.git");
        bareWith(store, repo.resolve("trees").resolve(names.next()));
        moveMark(store);
        var file = store.resolve("config.worktree");
        switch (state) {
            case "directory" -> {
                Files.delete(file);
                Files.createDirectory(file);
            }
            case "malformed" -> Files.writeString(file, "[core\n");
            default -> Files.setPosixFilePermissions(file, Set.of());
        }

        var thrown = assertThrows(IOException.class, () -> listed(repo), "an unreadable mark fails the listing");

        assertTrue(thrown.getMessage().contains("config.worktree"), "the failure names the file it could not read");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"without-extension", "overridden"})
    @DisplayName("control: config.worktree counts as git counts it, with the extension alone and over config")
    void readsTheMarkAsGitDoes(String state) throws Exception {
        var store = repo.resolve("store.git");
        bareWith(store, repo.resolve("trees").resolve(names.next()));
        if ("overridden".equals(state)) {
            Files.writeString(store.resolve("config"), Files.readString(store.resolve("config"))
                    + "[extensions]\n\tworktreeConfig = true\n");
            Files.writeString(store.resolve("config.worktree"), "[core]\n\tbare = false\n");
        } else {
            moveMark(store);
            Files.writeString(store.resolve("config"),
                    Files.readString(store.resolve("config")).replace("worktreeConfig = true", "worktreeConfig = false"));
        }

        assertThrows(IOException.class, () -> listed(repo), "a repository git calls not bare fails as before");
    }

    @Test
    @DisplayName("the linked worktrees of a bare repository below the root are listed, each by its own rules")
    void listsTheWorktreesOfABareRepository() throws Exception {
        var walked = repo.resolve("trees").resolve(names.next());
        // the outer repository ignores /worktrees/, so only the bare repository names the checkout in it
        var hidden = repo.resolve("worktrees").resolve(names.next());
        var outside = repo.resolveSibling("outside").resolve(names.next());
        bareWith(repo.resolve("store.git"), walked, hidden, outside);

        assertEquals(List.of("repo/trees/" + walked.getFileName() + "/.env",
                        "repo/worktrees/" + hidden.getFileName() + "/.env"), listed(repo),
                "a bare repository has no main worktree and fails no listing");
    }

    @Test
    @DisplayName("a project root that is a linked worktree of a bare repository is listed, with its sibling root")
    void listsARootOfABareRepository() throws Exception {
        var base = temp.toRealPath();
        var root = base.resolve("bare-roots").resolve(names.next());
        var sibling = base.resolve("bare-siblings").resolve(names.next());
        bareWith(base.resolve("stores").resolve("store.git"), root, sibling);
        var rootSecret = base.relativize(root.resolve(".env")).toString();
        var siblingSecret = base.relativize(sibling.resolve(".env")).toString();

        assertAll(
                () -> assertEquals(List.of(rootSecret), listed(root), "the root alone bounds the listing"),
                () -> assertEquals(List.of(rootSecret, siblingSecret), listed(root, sibling),
                        "two roots of one bare repository are both listed"));
    }

    @Test
    @DisplayName("a bare repository named .git in a directory of its own is listed, the directory holds no checkout")
    void listsTheWorktreesOfABareRepositoryNamedGit() throws Exception {
        var walked = repo.resolve("trees").resolve(names.next());
        bareWith(repo.resolve("box").resolve(".git"), walked);

        assertEquals(List.of("repo/trees/" + walked.getFileName() + "/.env"), listed(repo),
                "the directory around the bare repository fails nothing");
    }

    @Test
    @DisplayName("a repository marked bare keeps the checkout around it in the listing")
    void keepsTheCheckoutOfARepositoryMarkedBare() throws Exception {
        Files.createDirectories(repo.resolve("target"));
        // the outer repository ignores /target/, so only the worktree in a walked place leads to the clone
        var clone = nested("target/clone");
        var name = names.next();
        var added = clone.resolve("own").resolve(name);
        Files.createDirectories(added.getParent());
        assertTrue(git.worktreeAdd(GitOperations.WorktreeAddInput.builder().root(clone).path(added)
                .branch(name).createBranch(true).startPoint(HEAD).build()).isOk(), "the linked worktree is added");
        // the operation adds below the clone only; git moves a worktree by its directory and the registered path
        var worktree = repo.resolve("trees").resolve(name);
        Files.createDirectories(worktree.getParent());
        Files.move(added, worktree);
        Files.writeString(clone.resolve(".git/worktrees").resolve(name).resolve("gitdir"), worktree.resolve(".git") + "\n");
        Files.writeString(worktree.resolve(".env"), text());
        var before = listed(repo);
        markBare(clone);

        assertAll(
                () -> assertEquals(List.of("repo/target/clone/.env", "repo/trees/" + worktree.getFileName() + "/.env"),
                        before, "both checkouts are listed before the mark"),
                () -> assertEquals(before, listed(repo), "the mark takes no checkout out of the listing"));
    }

    @Test
    @DisplayName("a main checkout marked bare is listed as before the mark, with its linked worktree")
    void keepsAMainCheckoutMarkedBare() throws Exception {
        write(".env", text());
        var worktree = repo.resolve("worktrees").resolve(names.next());
        Files.createDirectories(worktree.getParent());
        assertTrue(git.worktreeAdd(GitOperations.WorktreeAddInput.builder().root(repo).path(worktree)
                .branch(names.next()).createBranch(true).startPoint(HEAD).build()).isOk(), "the linked worktree is added");
        Files.writeString(worktree.resolve(".env"), text());
        var before = listed(repo);
        markBare(repo);

        assertAll(
                () -> assertEquals(List.of("repo/.env", "repo/worktrees/" + worktree.getFileName() + "/.env"), before,
                        "both checkouts are listed before the mark"),
                () -> assertEquals(before, listed(repo), "the mark takes no checkout out of the listing"));
    }

    @Test
    @DisplayName("a main checkout marked bare that never had a linked worktree is listed as before the mark")
    void keepsAMainCheckoutMarkedBareWithoutWorktrees() throws Exception {
        write(".env", text());
        markBare(repo);

        assertEquals(List.of("repo/.env"), listed(repo), "a missing administration names no worktree");
    }

    @ParameterizedTest(name = "{0}")
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @ValueSource(strings = {"entry-unreadable", "administration-unsearchable"})
    @DisplayName("control: an administration of a repository marked bare that cannot be entered is a failure")
    void failsOnAnAdministrationThatCannotBeEntered(String state) throws Exception {
        // the outer rules ignore /worktrees/, so only the registration leads to this checkout
        var worktree = repo.resolve("worktrees").resolve(names.next());
        Files.createDirectories(worktree.getParent());
        assertTrue(git.worktreeAdd(GitOperations.WorktreeAddInput.builder().root(repo).path(worktree)
                .branch(names.next()).createBranch(true).startPoint(HEAD).build()).isOk(), "the linked worktree is added");
        Files.writeString(worktree.resolve(".env"), text());
        markBare(repo);
        Path entry;
        try (var entries = Files.list(repo.resolve(".git/worktrees"))) {
            entry = entries.findFirst().orElseThrow();
        }
        damage(state, entry, worktree);
        try {
            assertThrows(IOException.class, () -> listed(repo), "an unreachable registration fails the listing");
        } finally {
            Files.setPosixFilePermissions(entry.getParent(), PosixFilePermissions.fromString("rwx------"));
            Files.setPosixFilePermissions(entry, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @DisplayName("a pointer through a linked directory names the checkout the file system names, not the shortened path")
    void followsAPointerThroughALinkedDirectory() throws Exception {
        var walked = repo.resolve("trees").resolve(names.next());
        // the outer repository ignores /worktrees/, so only the registration leads to this checkout
        var hidden = repo.resolve("worktrees").resolve("sub").resolve(names.next());
        var entries = bareWith(repo.resolve("store.git"), walked, hidden);
        Files.createDirectories(hidden.resolveSibling("deep"));
        var alias = repo.resolve("worktrees").resolve("alias");
        Files.createSymbolicLink(alias, hidden.resolveSibling("deep"));
        // alias/.. is the directory "sub" for the file system and "worktrees" for a path that is shortened first
        Files.writeString(entries.get(1).resolve("gitdir"), alias + "/../" + hidden.getFileName() + "/.git\n");

        assertEquals(List.of("repo/trees/" + walked.getFileName() + "/.env",
                        "repo/worktrees/sub/" + hidden.getFileName() + "/.env"), listed(repo),
                "the checkout behind the link is listed");
    }

    /** Puts the registration of a worktree into a state git or a worker can leave it in. */
    private static void damage(String state, Path entry, Path worktree) throws IOException {
        var pointer = entry.resolve("gitdir");
        switch (state) {
            case "blank" -> Files.writeString(pointer, "\n");
            case "gone" -> Files.delete(pointer);
            case "stray-file" -> Files.writeString(entry.resolveSibling("stray"), "x");
            case "crlf" -> Files.writeString(pointer, worktree.resolve(".git") + "\r\n");
            case "relative" -> Files.writeString(pointer, entry.relativize(worktree.resolve(".git")) + "\n");
            case "worktree-deleted" -> delete(worktree);
            case "git-file-gone" -> Files.delete(worktree.resolve(".git"));
            case "trailing-space" -> Files.writeString(pointer, worktree.resolve(".git") + " \t\n");
            case "symlink" -> {
                var target = entry.resolve("pointer-" + pointer.getFileName());
                Files.move(pointer, target);
                Files.createSymbolicLink(pointer, target);
            }
            case "entry-unreadable" -> Files.setPosixFilePermissions(entry, PosixFilePermissions.fromString("---------"));
            case "administration-unsearchable" -> Files.setPosixFilePermissions(entry.getParent(),
                    PosixFilePermissions.fromString("r--------"));
            case "nul" -> Files.writeString(pointer, worktree + "\u0000/.git\n");
            case "oversize" -> Files.writeString(pointer, "a".repeat(9000));
            case "not-utf8" -> Files.write(pointer, new byte[]{(byte) 0xC3, (byte) 0x28});
            case "directory" -> {
                Files.delete(pointer);
                Files.createDirectory(pointer);
            }
            case "unreadable" -> Files.setPosixFilePermissions(pointer, PosixFilePermissions.fromString("---------"));
            default -> throw new IllegalArgumentException(state);
        }
    }

    @ParameterizedTest(name = "{0}: listed {1}")
    @CsvSource({"blank,false", "gone,false", "worktree-deleted,false", "git-file-gone,false", "stray-file,true",
            "crlf,true", "relative,true", "trailing-space,true"})
    @DisplayName("a registration of a bare repository that names no checkout is passed over and fails no listing")
    void passesOverARegistrationWithoutACheckout(String state, boolean listed) throws Exception {
        var walked = repo.resolve("trees").resolve(names.next());
        // the outer repository ignores /worktrees/, so only the registration leads to this checkout
        var hidden = repo.resolve("worktrees").resolve(names.next());
        var entries = bareWith(repo.resolve("store.git"), walked, hidden);
        damage(state, entries.get(1), hidden);
        var expected = new ArrayList<>(List.of("repo/trees/" + walked.getFileName() + "/.env"));
        if (listed) {
            expected.add("repo/worktrees/" + hidden.getFileName() + "/.env");
        }

        assertEquals(expected, listed(repo), "the other checkout is listed all the same");
    }

    @ParameterizedTest(name = "{0}")
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @ValueSource(strings = {"nul", "oversize", "not-utf8", "directory", "unreadable", "symlink"})
    @DisplayName("control: a registration of a bare repository that cannot be read is a failure, never a shorter listing")
    void failsOnAnUnreadableRegistration(String state) throws Exception {
        var walked = repo.resolve("trees").resolve(names.next());
        var hidden = repo.resolve("worktrees").resolve(names.next());
        var entries = bareWith(repo.resolve("store.git"), walked, hidden);
        damage(state, entries.get(1), hidden);
        try {
            assertThrows(IOException.class, () -> listed(repo), "an unreadable registration fails the listing");
        } finally {
            if ("unreadable".equals(state)) {
                Files.setPosixFilePermissions(entries.get(1).resolve("gitdir"),
                        PosixFilePermissions.fromString("rw-------"));
            }
        }
    }

    private static void delete(Path directory) throws IOException {
        try (var paths = Files.walk(directory)) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    @ParameterizedTest(name = "a file is in its place: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("a directory that is deleted during the walk holds no file and fails nothing")
    void leavesAVanishedDirectory(boolean replaced) throws Exception {
        write("a/.env", text());
        write("b/.env", text());
        write("c/.env", text());
        var gone = repo.resolve("b");
        try (var repository = CommitPathRefusals.open(repo)) {
            var entries = WorktreeStatusReader.ignoredEntries(repository, repository.readDirCache(), directory -> {
                if (directory.equals(gone)) {
                    delete(gone);
                    if (replaced) {
                        Files.writeString(gone, text());
                    }
                }
                Files.newDirectoryStream(directory).close();
            });

            assertEquals(Set.of("a/.env", "c/.env"), entries.entries(), "the walk goes on behind the gap");
        }
    }

    @ParameterizedTest(name = "the directory is {0}")
    @ValueSource(strings = {"gone", "a file", "there"})
    @DisplayName("ignore rules that cannot be read fail the listing unless their directory is gone")
    void rulesOfAVanishedDirectory(String state) throws Exception {
        var gone = !"there".equals(state);
        var directory = gone ? repo.resolve("replaced") : repo;
        if ("a file".equals(state)) {
            Files.writeString(directory, text());
        }
        // the system names a path below a file "not a directory", which has no exception type of its own
        var failure = "a file".equals(state) ? new FileSystemException(text()) : new FileNotFoundException(text());
        WorkingTreeIterator entry = createMock(WorkingTreeIterator.class);
        expect(entry.isEntryIgnored()).andThrow(failure);
        replay(entry);
        var path = directory.resolve(".env");

        if (gone) {
            assertFalse(WorktreeStatusReader.isIgnored(entry, path), "a file that is gone is not ignored");
        } else {
            assertEquals(failure, assertThrows(IOException.class,
                    () -> WorktreeStatusReader.isIgnored(entry, path), "unreadable rules are a failure"),
                    "the failure is passed on as it is");
        }
        verify(entry);
    }

    @Test
    @DisplayName("a tracked file, a file git does not ignore and a file in a wholly ignored directory are not listed")
    void leavesProjectFiles() throws Exception {
        write(".gitignore", "/target/\n");
        write("sample/.env", text());
        commit(text());
        write(".gitignore", ".env*\n/target/\n");
        write("server.pem", text());
        write("target/test.pem", text());

        assertEquals(List.of(), listed(repo), "the project's own files stay readable");
    }

    @ParameterizedTest(name = "the directory''s mode is {0}")
    @ValueSource(strings = {"---------", "r--------"})
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a directory that cannot be read is a failure and never a shorter listing")
    void failsOnUnreadableDirectory(String mode) throws Exception {
        write("app/.env.local", text());
        var app = repo.resolve("app");
        Files.setPosixFilePermissions(app, PosixFilePermissions.fromString(mode));
        try {
            assertThrows(IOException.class, () -> listed(repo), "the listing of an unreadable directory fails");
        } finally {
            Files.setPosixFilePermissions(app, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a project root that cannot be entered is a failure and never one without git")
    void failsOnUnreadableRoot() throws Exception {
        var root = Files.createDirectories(temp.resolve("closed"));
        Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("---------"));
        try {
            assertThrows(IOException.class, () -> listed(root), "the listing of an unreadable root fails");
        } finally {
            Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a backslash in a file's name is no directory separator")
    void backslashIsPartOfAName() throws Exception {
        write("config/secret.txt", text());
        commit(text());
        write("config\\secret.txt", text());
        Files.createSymbolicLink(repo.resolve(".env"), Path.of("config\\secret.txt"));

        assertEquals(List.of("repo/.env", "repo/config\\secret.txt"), listed(repo),
                "the untracked target is listed beside its link");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a link whose target cannot be reached is a failure and never a link to nothing")
    void failsOnUnreachableTarget() throws Exception {
        write("target/secret.txt", text());
        Files.createSymbolicLink(repo.resolve(".env"), Path.of("target/secret.txt"));
        var target = repo.resolve("target");
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("---------"));
        try {
            assertThrows(IOException.class, () -> listed(repo), "the listing of an unreachable target fails");
        } finally {
            Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a directory ignored as a whole is not read")
    void ignoredDirectoryIsNotRead() throws Exception {
        write("target/test.pem", text());
        write(".env", text());
        var target = repo.resolve("target");
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("---------"));
        try {
            assertEquals(List.of("repo/.env"), listed(repo), "an unreadable ignored directory costs nothing");
        } finally {
            Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a link is listed with the untracked file it names and never with a tracked or a foreign one")
    void linksAreFollowed() throws Exception {
        write("config/linked-secret.txt", text());
        write("config/tracked.txt", text());
        commit(text());
        var foreign = Files.writeString(temp.resolve("foreign.txt"), text());
        Files.createSymbolicLink(repo.resolve(".env"), Path.of("config/linked-secret.txt"));
        Files.createSymbolicLink(repo.resolve(".env.tracked"), Path.of("config/tracked.txt"));
        Files.createSymbolicLink(repo.resolve("foreign.pem"), foreign);
        Files.createSymbolicLink(repo.resolve("nothing.pem"), Path.of("absent"));
        Files.createSymbolicLink(repo.resolve("directory.key"), Path.of("config"));

        assertEquals(List.of("repo/.env", "repo/.env.tracked", "repo/config/linked-secret.txt", "repo/foreign.pem"),
                listed(repo), "a link to a file is listed, its target when untracked");
    }

    @Test
    @DisplayName("every further project root is listed, one below a repository's root for its own files alone")
    void listsFurtherRoots() throws Exception {
        write(".env", text());
        write("module/.env", text());
        var other = temp.resolve("other");
        assertTrue(git.init(other, branch).isOk(), "the second repository is initialised");
        Files.writeString(other.resolve(".gitignore"), "*.key\n");
        Files.writeString(other.resolve("server.key"), text());
        var plain = Files.createDirectories(temp.resolve("plain"));
        Files.writeString(plain.resolve(".env"), text());

        assertAll(
                () -> assertEquals(List.of("other/server.key", "repo/.env", "repo/module/.env"),
                        listed(repo, other, repo), "the files of both projects are listed once"),
                () -> assertEquals(List.of("repo/module/.env"), listed(repo.resolve("module")),
                        "a root inside a repository has its own files"),
                () -> assertEquals(List.of(), listed(plain, temp.resolve("absent")),
                        "a root without git has no ignored file"));
    }

    @Test
    @DisplayName("a repository that cannot be read is a failure and never an empty listing")
    void failsOnUnreadableRepository() throws Exception {
        var damaged = Files.createDirectories(temp.resolve("damaged"));
        Files.writeString(damaged.resolve(".git"), "gitdir: " + temp.resolve("absent"));
        Files.write(repo.resolve(".git/index"), new byte[]{1, 2, 3});
        GitOperations refusing = createStrictMock(GitOperations.class);
        expect(refusing.worktreeList(repo)).andReturn(GitResult.of(GitOutcome.FAILED, "refused"));
        replay(refusing);
        var unlisted = new GitWithheldFiles(refusing);
        var damagedRoot = List.of(damaged);
        var repoRoot = List.of(repo);

        assertAll(
                () -> assertThrows(IOException.class, () -> withheld.withheldFiles(damagedRoot),
                        "a pointer to nothing is no project without git"),
                () -> assertThrows(IOException.class, () -> withheld.withheldFiles(repoRoot),
                        "a damaged index fails the listing"),
                () -> assertThrows(IOException.class, () -> unlisted.withheldFiles(repoRoot),
                        "worktrees that cannot be listed fail it"));
    }
}
