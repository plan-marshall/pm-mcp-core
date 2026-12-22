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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.GitOutcome;
import de.cuioss.git.document.core.JGitRepositoryOperations;
import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.provider.git.GitOperations.FetchCommitInput;
import de.planmarshall.provider.git.GitOperations.ReadFileInput;
import de.planmarshall.provider.git.GitOperations.ReadTreeAtInput;
import de.planmarshall.provider.git.GitOperations.TreeEntry;
import de.planmarshall.provider.git.GitOperations.TreeEntryKind;

/**
 * The tree at a revision, read from the git objects: the listing at {@code HEAD} and at an older commit, a
 * segment-bounded prefix, a symbolic link and a submodule listed by their kind and never followed, the refusals of a
 * glob and an escaping path, an untouched worktree, and the descriptor blob read through {@code log} plus the existing
 * {@code readFile} on the repository's common directory.
 */
@EnableGeneratorController
@DisplayName("JGitOperations (native git variant): the tree at a revision")
class JGitOperationsTreeTest extends JGitOperationsFixtures {

    /** The content of the file at the older commit; the contract is that the worktree keeps the newer one. */
    private static final String OLD_CONTENT = "first";

    /** The content of the file at the current head. */
    private static final String NEW_CONTENT = "second";

    @Test
    @DisplayName("lists the tree at HEAD with every kind, a link and a submodule never followed")
    void listsAtHead() throws Exception {
        var state = treeFixture();

        var listing = git.readTreeAt(new ReadTreeAtInput(repo, HEAD, null));

        assertAll(listing.detail(),
                () -> assertEquals(GitOutcome.OK, listing.outcome(), "the tree at HEAD is listed"),
                () -> assertTrue(contains(listing.value(), "src/a.txt", TreeEntryKind.FILE),
                        "a regular file is listed as a file entry"),
                () -> assertTrue(contains(listing.value(), "src2/b.txt", TreeEntryKind.FILE), "a second file is a file"),
                () -> assertTrue(contains(listing.value(), state.link(), TreeEntryKind.SYMLINK),
                        "a symbolic link is a link"),
                () -> assertTrue(contains(listing.value(), state.submodule(), TreeEntryKind.SUBMODULE),
                        "a submodule is a submodule"),
                () -> assertEquals(state.submoduleCommit(), objectIdOf(listing.value(), state.submodule()),
                        "the submodule entry names its commit, never followed"),
                () -> assertTrue(contains(listing.value(), "old.txt", TreeEntryKind.FILE), "the older file is listed"));
    }

    @Test
    @DisplayName("lists an older commit's tree without touching the worktree")
    void listsAtOlderCommit() throws Exception {
        var state = treeFixture();
        var before = sha(repo);

        var listing = git.readTreeAt(new ReadTreeAtInput(repo, state.olderCommit(), null));
        var headListing = git.readTreeAt(new ReadTreeAtInput(repo, HEAD, null)).value();
        var after = sha(repo);

        assertAll(listing.detail(),
                () -> assertEquals(GitOutcome.OK, listing.outcome(), "the older tree is listed"),
                () -> assertTrue(contains(listing.value(), "old.txt", TreeEntryKind.FILE),
                        "the file at the older commit is listed"),
                () -> assertNotEquals(objectIdOf(headListing, "old.txt"), objectIdOf(listing.value(), "old.txt"),
                        "the older listing names the older blob"),
                () -> assertEquals(before, after, "the listing does not change the worktree digest"),
                () -> assertEquals(NEW_CONTENT, Files.readString(repo.resolve("old.txt"), StandardCharsets.UTF_8),
                        "the worktree keeps the newer content"));
    }

    @Test
    @DisplayName("a segment-bounded prefix lists src and never src2")
    void prefixIsSegmentBounded() throws Exception {
        treeFixture();

        var listing = git.readTreeAt(new ReadTreeAtInput(repo, HEAD, "src"));

        assertAll(listing.detail(),
                () -> assertEquals(GitOutcome.OK, listing.outcome(), "the prefixed listing is read"),
                () -> assertEquals(List.of("src/a.txt"), paths(listing.value()), "the prefix lists src only"));
    }

    @Test
    @DisplayName("a glob and an escaping path are refused")
    void refusedPaths() throws Exception {
        treeFixture();

        var glob = git.readTreeAt(new ReadTreeAtInput(repo, HEAD, "src/*"));
        var escaping = git.readTreeAt(new ReadTreeAtInput(repo, HEAD, "../outside"));
        var control = git.readTreeAt(new ReadTreeAtInput(repo, HEAD, "a\u0085b.txt"));

        assertAll(
                () -> assertEquals(GitOutcome.PATH_REFUSED, glob.outcome(), "a glob is no literal prefix"),
                () -> assertEquals(GitOutcome.PATH_REFUSED, escaping.outcome(), "an escaping path is refused"),
                () -> assertEquals(GitOutcome.PATH_REFUSED, control.outcome(),
                        "a C1 control character is refused"));
    }

    @Test
    @DisplayName("an empty path is refused with the fixed non-blank detail")
    void emptyPathIsRefused() throws Exception {
        treeFixture();

        var listing = git.readTreeAt(new ReadTreeAtInput(repo, HEAD, ""));
        // "empty path" is the contract: the fixed wording a blank path answers with

        assertAll(
                () -> assertEquals(GitOutcome.PATH_REFUSED, listing.outcome(), "the empty path is refused"),
                () -> assertEquals("empty path", listing.detail(), "the refusal names the empty path"));
    }

    @Test
    @DisplayName("a bracket in a path is a literal path, not a glob")
    void bracketIsLiteral() throws Exception {
        treeFixture();

        var listing = git.readTreeAt(new ReadTreeAtInput(repo, HEAD, "bracket]name.txt"));

        assertAll(listing.detail(),
                () -> assertEquals(GitOutcome.OK, listing.outcome(), "the bracket name is read"),
                () -> assertEquals(List.of("bracket]name.txt"), paths(listing.value()),
                        "the bracket name is a literal path"));
    }

    @Test
    @DisplayName("an unknown revision is refused")
    void unknownRevision() throws Exception {
        treeFixture();

        var listing = git.readTreeAt(new ReadTreeAtInput(repo, names.next(), null));

        assertEquals(GitOutcome.NOT_FOUND, listing.outcome(), "an unknown revision is unknown");
    }

    @Test
    @DisplayName("a cache path that is no git directory below a working tree is not the enclosing repository")
    void cachePathBelowAWorkingTreeIsNoRepository() throws Exception {
        treeFixture();
        var head = git.open(repo).value().head();
        var absent = repo.resolve("cache").resolve(names.next());
        var empty = Files.createDirectories(repo.resolve("empty-cache"));

        var absentRead = git.readFile(new ReadFileInput(absent, head, "old.txt"));
        var emptyRead = git.readFile(new ReadFileInput(empty, head, "old.txt"));

        assertAll("a cache path below a working tree",
                () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, absentRead.outcome(),
                        "an absent cache path is no repository"),
                () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, emptyRead.outcome(),
                        "an empty directory is no repository either"));
    }

    @Test
    @DisplayName("a blank cache path is no repository and names the empty path")
    void blankCachePathIsNamed() throws Exception {
        treeFixture();
        var head = git.open(repo).value().head();

        var read = git.readFile(new ReadFileInput(Path.of(""), head, "old.txt"));
        // "empty path" is the contract: the fixed wording a blank path answers with

        assertAll(
                () -> assertEquals(GitOutcome.NOT_A_REPOSITORY, read.outcome(), "a blank cache is no repository"),
                () -> assertEquals("empty path", read.detail(), "the refusal names the empty path"));
    }

    @Test
    @DisplayName("the library's own read limit on a bare cache carries no mapping prefix")
    void libraryLimitCarriesNoMappingPrefix() throws Exception {
        Path source = temp.resolve("source");
        git.init(source, branch);
        Files.write(source.resolve("big.bin"),
                new byte[(int) JGitRepositoryOperations.READ_FILE_LIMIT_BYTES + 1]);
        var committed = commitIn(source, text());
        try (Git jgit = Git.open(source.toFile())) {
            var config = jgit.getRepository().getConfig();
            // the configuration key by which a remote serves any commit by its id
            config.setBoolean("uploadpack", null, "allowAnySHA1InWant", true);
            config.save();
        }
        // generated bare repository directory name with standard .git suffix
        Path cache = temp.resolve(names.next() + ".git");
        assertTrue(git.initCache(cache).isOk(), "the bare cache is initialised");
        assertTrue(git.fetchCommit(new FetchCommitInput(cache, source.toUri().toString(), committed.id(),
                RemotePolicy.localOnly())).isOk(), "the oversized commit is fetched into the bare cache");

        var blob = git.readFile(new ReadFileInput(cache, committed.id(), "big.bin"));

        assertAll(
                () -> assertEquals(GitOutcome.REFUSED_BY_POLICY, blob.outcome(), "the limit is a policy refusal"),
                () -> assertEquals("path: larger than the limit of 16 MiB", blob.detail(),
                        "the library limit passes through without a mapping prefix"));
    }

    @Test
    @DisplayName("a descriptor blob at an older commit is read through log and readFile on the common directory")
    void readableBlobThroughLogAndReadFile() throws Exception {
        var state = treeFixture();
        var info = git.open(repo).value();
        var older = git.log(repo, state.olderCommit(), 1).value().getFirst();

        var blob = git.readFile(new ReadFileInput(info.commonDir(), older.id(), "old.txt"));

        assertAll(blob.detail(),
                () -> assertTrue(blob.isOk(), "the common directory serves the blob at the commit"),
                () -> assertArrayEquals(OLD_CONTENT.getBytes(StandardCharsets.UTF_8), blob.value(),
                        "the older content is read from the objects"),
                () -> assertEquals(NEW_CONTENT, Files.readString(repo.resolve("old.txt"), StandardCharsets.UTF_8),
                        "the worktree is not checked out"));
    }

    @Test
    @DisplayName("a blob larger than the library's limit is refused on the common directory too")
    void largeBlobOnTheCommonDirectoryIsRefused() throws Exception {
        // the limit is the library's; one byte more must be refused before the content is read
        var big = Files.write(repo.resolve("big.bin"),
                new byte[(int) JGitRepositoryOperations.READ_FILE_LIMIT_BYTES + 1]);
        commit(text());
        var info = git.open(repo).value();

        var blob = git.readFile(new ReadFileInput(info.commonDir(), info.head(), "big.bin"));

        assertAll(() -> assertEquals(GitOutcome.REFUSED_BY_POLICY, blob.outcome(),
                        "a blob above the limit is refused"),
                // the library serves a working repository's git directory itself; its detail is the contract
                () -> assertEquals("path: larger than the limit of 16 MiB", blob.detail(),
                        "the library limit passes through without a mapping prefix"),
                () -> assertTrue(Files.exists(big), "the worktree is untouched"));
    }

    @Test
    @DisplayName("a blob id is no commit for the common directory's readFile")
    void blobIdIsNoCommit() throws Exception {
        var state = treeFixture();
        var info = git.open(repo).value();
        var entry = git.readTreeAt(new ReadTreeAtInput(repo, state.olderCommit(), null)).value().stream()
                .filter(candidate -> "old.txt".equals(candidate.path())).findFirst().orElseThrow();

        var result = git.readFile(new ReadFileInput(info.commonDir(), entry.objectId(), "old.txt"));

        assertEquals(GitOutcome.NOT_FOUND, result.outcome(), "a blob id is not a commit");
    }

    private static boolean contains(List<TreeEntry> entries, String path, TreeEntryKind kind) {
        return entries.stream().anyMatch(entry -> entry.path().equals(path) && entry.kind() == kind);
    }

    private static String objectIdOf(List<TreeEntry> entries, String path) {
        return entries.stream().filter(entry -> entry.path().equals(path)).findFirst()
                .orElseThrow(() -> new AssertionError("no entry named " + path)).objectId();
    }

    private static List<String> paths(List<TreeEntry> entries) {
        return entries.stream().map(TreeEntry::path).sorted().toList();
    }

    /** The facts the tree fixture records, so a test can name the older commit and the special entries. */
    private record TreeState(String olderCommit, String link, String submodule, String submoduleCommit) {
    }

    /**
     * Builds the tree fixture: a commit ({@code olderCommit}) with two files under a common and a longer directory, a
     * symbolic link, a submodule gitlink, and a file whose content a later commit changes; the fixture's head carries
     * the newer content.
     */
    private TreeState treeFixture() throws Exception {
        var link = names.next();
        var submodule = names.next();
        Path nested = repo.resolve(submodule);
        String nestedHead;
        try (var inner = Git.init().setDirectory(nested.toFile()).call()) {
            Files.writeString(nested.resolve(file()), text(), StandardCharsets.UTF_8);
            inner.add().addFilepattern(".").call();
            commitThroughGit(inner);
            nestedHead = Objects.requireNonNull(inner.getRepository().resolve(HEAD), "the nested head").name();
        }
        write("src/a.txt", text());
        write("src2/b.txt", text());
        write("old.txt", OLD_CONTENT);
        write("bracket]name.txt", text());
        Files.createSymbolicLink(repo.resolve(link), Path.of("src/a.txt"));
        try (var outer = Git.open(repo.toFile()); var inner = Git.open(nested.toFile())) {
            outer.add().addFilepattern("src/a.txt").call();
            outer.add().addFilepattern("src2/b.txt").call();
            outer.add().addFilepattern("old.txt").call();
            outer.add().addFilepattern("bracket]name.txt").call();
            outer.add().addFilepattern(link).call();
            recordGitlink(outer.getRepository(), inner.getRepository(), submodule);
            commitThroughGit(outer);
        }
        var older = git.open(repo).value().head();
        write("old.txt", NEW_CONTENT);
        git.commit(new GitOperations.CommitInput(repo, text(), author, agent, List.of("old.txt")));
        return new TreeState(older, link, submodule, nestedHead);
    }
}
