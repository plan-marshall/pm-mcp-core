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

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.GitResult;
import de.cuioss.git.document.core.RemotePolicy;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.domain.EmailGenerator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.dircache.DirCacheEditor;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.provider.git.GitOperations.CommitInfo;
import de.planmarshall.provider.git.GitOperations.CommitInput;
import de.planmarshall.provider.git.GitOperations.Identity;
import de.planmarshall.provider.git.GitOperations.WorktreeSha;
import de.planmarshall.provider.git.testing.generators.GitGenerators;

/**
 * The fixture the {@link JGitOperations} test classes share: one initialised repository with its README commit, the
 * generated names and identities, and the file helpers.
 */
abstract class JGitOperationsFixtures {

    /** The revision git resolves to the checked-out commit: part of git's revision grammar. */
    static final String HEAD = "HEAD";

    /** The remote name git gives the source of a clone: git's own default. */
    static final String ORIGIN = "origin";

    @TempDir
    Path temp;

    JGitOperations git;

    Path repo;

    Identity author;

    Identity agent;

    String branch;

    String readme;

    TypedGenerator<String> names;

    @BeforeEach
    void initRepository() throws IOException {
        // names from lower-case letters outside the hex digits: valid ref and path names, never a commit id, ordered
        // as the administration directories are
        names = GitGenerators.repositoryNames();
        author = new Identity(Generators.letterStrings(3, 12).next(), new EmailGenerator().next());
        agent = new Identity(Generators.letterStrings(3, 12).next(), new EmailGenerator().next());
        branch = names.next();
        readme = text();
        git = new JGitOperations(RemotePolicy.localOnly());
        // fixture path of the test repository
        repo = temp.resolve("repo");
        assertTrue(git.init(repo, branch).isOk(), "the test repository is initialised");
        write("README.md", readme);
        commit(text());
    }

    static String text() {
        return Generators.letterStrings(1, 40).next();
    }

    /** The fixture path of the plain file of a source repository. */
    static final String CSV_PATH = "data/test.csv";

    /** The fixture path of the LFS pointer of a source repository. */
    static final String POINTER_PATH = "data/big.jsonl";

    /** @return a generated full commit id: 40 lower-case hex digits */
    static String commitId() {
        return GitGenerators.commitIds().next();
    }

    /** @return generated text of one line, ended by a line feed */
    static String line() {
        return Generators.letterStrings(1, 40).next() + "\n";
    }

    /**
     * @return a generated LFS pointer; its three keys and their order are the wire format of the Git LFS
     *         specification, the object id and size are generated
     */
    static String lfsPointer() {
        return "version https://git-lfs.github.com/spec/v1\noid sha256:"
                + Generators.strings("0123456789abcdef", 64, 64).next() + "\nsize "
                + Generators.integers(1, 100_000).next() + "\n";
    }

    /**
     * Creates a source repository with a plain file and an LFS pointer, configured to serve any commit by its id.
     *
     * @param git     the operations creating it
     * @param root    the working tree of the source repository
     * @param csv     the content of the plain file {@value #CSV_PATH}
     * @param pointer the content of the LFS pointer {@value #POINTER_PATH}
     * @return the id of its one commit
     */
    static String sourceRepository(JGitOperations git, Path root, String csv, String pointer) throws IOException {
        var author = new Identity(Generators.letterStrings(3, 12).next(), new EmailGenerator().next());
        assertTrue(git.init(root, Generators.strings("ghijklmnopqrstuvwxyz", 4, 12).next()).isOk(),
                "the source repository is initialised");
        Files.createDirectories(root.resolve("data"));
        Files.writeString(root.resolve(CSV_PATH), csv, StandardCharsets.UTF_8);
        Files.writeString(root.resolve(POINTER_PATH), pointer, StandardCharsets.UTF_8);
        var committed = git.commit(
                new CommitInput(root, Generators.letterStrings(3, 30).next(), author, author, List.of()));
        assertAll(committed.detail(),
                () -> assertEquals(GitOutcome.OK, committed.outcome(), "the source repository's commit is made"));
        try (Git jgit = Git.open(root.toFile())) {
            var config = jgit.getRepository().getConfig();
            // the configuration key by which a remote serves any commit by its id
            config.setBoolean("uploadpack", null, "allowAnySHA1InWant", true);
            config.save();
        }
        return committed.value().id();
    }

    String file() {
        return names.next() + ".txt";
    }

    void write(String path, String content) throws IOException {
        Path file = repo.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    CommitInfo commit(String message) {
        return commitIn(repo, message);
    }

    /**
     * Commits every change with {@code who} as both author and committer, for a fixture that needs two authors.
     */
    CommitInfo commitAs(Identity who, String message) {
        GitResult<CommitInfo> result = git.commit(new CommitInput(repo, message, who, who, List.of()));
        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the fixture commit is recorded"));
        return result.value();
    }

    CommitInfo commitIn(Path root, String message) {
        GitResult<CommitInfo> result = git.commit(new CommitInput(root, message, author, agent, List.of()));
        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the fixture commit is recorded"));
        return result.value();
    }

    /**
     * Commits the index of an opened repository through raw JGit, for a fixture that has to build a state the contract
     * refuses (a gitlink, a conflict, a branch of its own); the author and committer are the fixture's.
     */
    void commitThroughGit(Git jgit) throws Exception {
        jgit.commit().setMessage(text())
                .setAuthor(new PersonIdent(author.name(), author.email()))
                .setCommitter(new PersonIdent(agent.name(), agent.email()))
                .setSign(Boolean.FALSE)
                .call();
    }

    /**
     * Records {@code path} as a gitlink of {@code repository}'s index, the entry git writes for a submodule, pointing at
     * {@code nestedRepository}'s current commit.
     */
    static void recordGitlink(Repository repository, Repository nestedRepository, String path) throws IOException {
        var head = Objects.requireNonNull(nestedRepository.resolve(Constants.HEAD), "the nested repository's head");
        var editor = repository.lockDirCache().editor();
        editor.add(new DirCacheEditor.PathEdit(path) {

            @Override
            public void apply(DirCacheEntry entry) {
                entry.setFileMode(FileMode.GITLINK);
                entry.setObjectId(head);
            }
        });
        assertTrue(editor.commit(), "the gitlink is recorded in the index");
    }

    String sha(Path root) {
        GitResult<WorktreeSha> result = git.worktreeSha(root);
        assertAll(result.detail(),
                () -> assertEquals(GitOutcome.OK, result.outcome(), "the working-tree digest is computed"));
        // contract literal: the worktree-sha hash version pinned by the specification is 1
        assertEquals(1, result.value().version(),
                "the digest carries hash version 1");
        return result.value().digest();
    }
}
