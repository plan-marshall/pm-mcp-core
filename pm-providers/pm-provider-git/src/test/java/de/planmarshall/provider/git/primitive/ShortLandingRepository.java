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

import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.domain.EmailGenerator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.MergeCommand;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.transport.RefSpec;

import de.planmarshall.provider.git.GitOperations.CommitInput;
import de.planmarshall.provider.git.GitOperations.Identity;
import de.planmarshall.provider.git.GitOperations.PushInput;
import de.planmarshall.provider.git.GitOperations.ReadFileInput;
import de.planmarshall.provider.git.JGitOperations;

/**
 * The real repository fixture of the short-landing tests: a bare origin, a primary checkout with one pushed base
 * commit, and a second clone that moves the remote without the primary checkout fetching.
 */
final class ShortLandingRepository {

    /** The remote of the fixture, the contract name the primitive pushes to. */
    static final String REMOTE_NAME = "origin";

    private static final String HEADS = "refs/heads/";

    final JGitOperations git = new JGitOperations(RemotePolicy.localOnly());
    final Path repo;
    final Path origin;
    final Path other;
    final Identity author;
    final Identity committer;
    final String defaultBranch;
    final String baseHead;

    ShortLandingRepository(Path temp) throws IOException {
        origin = temp.resolve("origin.git");
        assertTrue(git.initCache(origin).isOk(), "the origin repository is initialised");
        repo = temp.resolve("repo");
        other = temp.resolve("other");
        // the base branch name is free; a letter string keeps it a valid ref name
        defaultBranch = "base-" + Generators.letterStrings(4, 8).next();
        assertTrue(git.init(repo, defaultBranch).isOk(), "the working repository is initialised");
        try (var opened = Git.open(repo.toFile())) {
            var config = opened.getRepository().getConfig();
            config.setString("remote", REMOTE_NAME, "url", origin.toUri().toString());
            config.setString("remote", REMOTE_NAME, "fetch", "+refs/heads/*:refs/remotes/origin/*");
            config.save();
        }
        author = new Identity(Generators.letterStrings(3, 12).next(), new EmailGenerator().next());
        committer = new Identity(Generators.letterStrings(3, 12).next(), new EmailGenerator().next());
        baseHead = commitAndPush("README.md", Generators.letterStrings(4, 20).next() + "\n");
    }

    ShortLandingGitPrimitive primitive() {
        return new ShortLandingGitPrimitive(git, author, committer);
    }

    /** Writes a file in the primary checkout, commits it on the base branch and pushes it. */
    String commitAndPush(String path, String content) throws IOException {
        write(repo, path, content);
        return commitAndPush(path);
    }

    /** Puts a symbolic link into the primary checkout, commits it on the base branch and pushes it. */
    String commitAndPushLink(String link, String target) throws IOException {
        Files.createSymbolicLink(repo.resolve(link), Path.of(target));
        return commitAndPush(link);
    }

    private String commitAndPush(String path) {
        var committed = git.commit(CommitInput.builder().root(repo).message(message()).author(author)
                .committer(committer).paths(List.of(path)).build());
        assertTrue(committed.isOk(), "the fixture commit is recorded");
        assertTrue(git.push(PushInput.builder().root(repo).remote(REMOTE_NAME).localRef(HEADS + defaultBranch)
                .remoteRef(HEADS + defaultBranch).build()).isOk(), "the fixture commit is pushed");
        return committed.value().id();
    }

    /**
     * Moves a branch of the remote from a second clone, so the primary checkout's tracking ref stays where it was.
     *
     * @return the commit the remote branch points at afterwards
     */
    String remoteMoves(String branch, String path, String content) throws IOException, GitAPIException {
        if (!Files.exists(other)) {
            Git.cloneRepository().setURI(origin.toUri().toString()).setDirectory(other.toFile())
                    .setBranch(HEADS + defaultBranch).call().close();
        }
        try (var clone = Git.open(other.toFile())) {
            write(other, path, content);
            clone.add().addFilepattern(path).call();
            var commit = clone.commit().setMessage(message()).setSign(false)
                    .setAuthor(author.name(), author.email()).setCommitter(committer.name(), committer.email())
                    .call();
            clone.push().setRemote(REMOTE_NAME).setRefSpecs(new RefSpec(commit.name() + ":" + HEADS + branch)).call();
            return commit.name();
        }
    }

    /**
     * Merges the base branch into a branch of the remote from the second clone, as the "Update branch" of a provider
     * does it.
     *
     * @return the merge commit the remote branch points at afterwards
     */
    String remoteUpdatesBranch(String branch) throws IOException, GitAPIException {
        try (var clone = Git.open(other.toFile())) {
            clone.fetch().setRemote(REMOTE_NAME).call();
            clone.checkout().setName("refs/remotes/" + REMOTE_NAME + "/" + branch).call();
            var base = clone.getRepository().resolve("refs/remotes/" + REMOTE_NAME + "/" + defaultBranch);
            clone.merge().include(base).setCommit(false).setFastForward(MergeCommand.FastForwardMode.NO_FF).call();
            var merged = clone.commit().setMessage(message()).setSign(false)
                    .setAuthor(author.name(), author.email()).setCommitter(committer.name(), committer.email())
                    .call();
            clone.push().setRemote(REMOTE_NAME).setRefSpecs(new RefSpec(merged.name() + ":" + HEADS + branch)).call();
            return merged.name();
        }
    }

    /** Points the primary checkout's remote at a place that holds no repository. */
    void remoteUnreachable(Path nowhere) throws IOException {
        try (var opened = Git.open(repo.toFile())) {
            var config = opened.getRepository().getConfig();
            config.setString("remote", REMOTE_NAME, "url", nowhere.toUri().toString());
            config.save();
        }
    }

    Optional<String> originHead(String branch) {
        var log = git.log(origin, HEADS + branch, 1);
        return log.isOk() ? Optional.of(log.value().getFirst().id()) : Optional.empty();
    }

    Optional<String> originFile(String commit, String path) {
        var read = git.readFile(new ReadFileInput(origin, commit, path));
        return read.isOk() ? Optional.of(new String(read.value(), StandardCharsets.UTF_8)) : Optional.empty();
    }

    boolean onlyPrimaryWorktree() {
        var listed = git.worktreeList(repo);
        return listed.isOk() && listed.value().size() == 1;
    }

    static void write(Path root, String path, String content) throws IOException {
        var file = root.resolve(path);
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    static String message() {
        return "chore(fixture): " + Generators.letterStrings(4, 20).next();
    }
}
