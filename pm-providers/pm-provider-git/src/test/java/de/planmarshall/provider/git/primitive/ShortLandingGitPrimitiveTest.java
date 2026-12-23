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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.git.document.core.RemotePolicy;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.easymock.EasyMock;
import org.eclipse.jgit.api.Git;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.spi.ShortLandingGitPort;
import de.planmarshall.core.spi.ShortLandingGitPort.Outcome;
import de.planmarshall.core.spi.ShortLandingGitPort.PrepareRequest;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitChange;
import de.planmarshall.core.spi.ShortLandingKind;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.provider.git.GitOperations.CommitInput;
import de.planmarshall.provider.git.GitOperations.Identity;
import de.planmarshall.provider.git.GitOperations.PushInput;
import de.planmarshall.provider.git.GitOperations.ReadTreeAtInput;
import de.planmarshall.provider.git.JGitOperations;

/**
 * The git half of a short landing on a real repository fixture: each kind's change set is staged and committed on a
 * branch or the base branch, a path outside the kind's set is refused, the worktree is gone after every exit, and the
 * primary checkout is byte-equal after a pull-request and a main landing.
 */
@EnableGeneratorController
@DisplayName("ShortLandingGitPrimitive")
class ShortLandingGitPrimitiveTest {

    @TempDir
    Path temp;

    private JGitOperations git;
    private Path repo;
    private Path origin;
    private Identity author;
    private Identity committer;
    private String defaultBranch;
    private String baseHead;
    private ShortLandingGitPrimitive primitive;
    private String baseMessage;

    @BeforeEach
    void setUp() throws Exception {
        git = new JGitOperations(RemotePolicy.localOnly());
        origin = temp.resolve("origin.git");
        assertTrue(git.initCache(origin).isOk(), "the origin repository is initialised");
        repo = temp.resolve("repo");
        defaultBranch = "main";
        assertTrue(git.init(repo, defaultBranch).isOk(), "the working repository is initialised");
        try (var opened = Git.open(repo.toFile())) {
            var config = opened.getRepository().getConfig();
            config.setString("remote", "origin", "url", origin.toUri().toString());
            config.setString("remote", "origin", "fetch", "+refs/heads/*:refs/remotes/origin/*");
            config.save();
        }
        author = new Identity(Generators.letterStrings(3, 12).next(), "author@example.com");
        committer = new Identity(Generators.letterStrings(3, 12).next(), "committer@example.com");
        baseMessage = "chore(init): " + Generators.letterStrings(4, 20).next();
        Files.writeString(repo.resolve("README.md"), "base\n", StandardCharsets.UTF_8);
        assertTrue(git.commit(CommitInput.builder().root(repo).message(baseMessage).author(author).committer(committer)
                .paths(List.of("README.md")).build()).isOk(), "the base commit is recorded");
        assertTrue(git.push(PushInput.builder().root(repo).remote("origin").localRef("refs/heads/" + defaultBranch)
                .remoteRef("refs/heads/" + defaultBranch).build()).isOk(), "the base commit is pushed");
        baseHead = git.open(repo).value().head();
        primitive = new ShortLandingGitPrimitive(git, author, committer);
    }

    private PrepareRequest request(ShortLandingKind kind, String landing, List<String> paths,
            @Nullable String unitContent) {
        return request(kind, landing, paths, unitContent, "pm-mcp/land-" + Generators.letterStrings(4, 8).next());
    }

    private PrepareRequest request(ShortLandingKind kind, String landing, List<String> paths,
            @Nullable String unitContent, @Nullable String branch) {
        return PrepareRequest.builder()
                .kind(kind)
                .landing(landing)
                .primaryCheckout(repo)
                .baseBranch(defaultBranch)
                .branch(branch)
                .message("chore(config): " + Generators.letterStrings(4, 20).next())
                .paths(paths)
                .unitChange(unitChange(kind, unitContent).orElse(null))
                .removalDigests(kind == ShortLandingKind.REMOVAL ? storedDigests(paths) : Map.of())
                .build();
    }

    /** The change of a unit request: the text to write, or the removal where the test names no text. */
    private static Optional<UnitChange> unitChange(ShortLandingKind kind, @Nullable String unitContent) {
        if (kind != ShortLandingKind.UNIT) {
            return Optional.empty();
        }
        return Optional.of(unitContent == null ? new UnitChange.Remove() : new UnitChange.Write(unitContent));
    }

    /** The digests of a removal whose documents are stored as the primary checkout holds them now. */
    private Map<String, String> storedDigests(List<String> paths) {
        var digests = new HashMap<String, String>();
        for (var path : paths) {
            try {
                digests.put(path, StoreDigest.of(Files.readAllBytes(repo.resolve(path))).sha256());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return digests;
    }

    private boolean worktreeGone() {
        var listed = git.worktreeList(repo);
        return listed.isOk() && listed.value().size() == 1;
    }

    private byte[] readReadme() throws IOException {
        return Files.readAllBytes(repo.resolve("README.md"));
    }

    @Test
    @DisplayName("setup commits the copied WORKSPACE path on a pull-request branch and removes the worktree")
    void setupCommitsOnBranch() throws Exception {
        Files.createDirectories(repo.resolve(".marshall/config"));
        Files.writeString(repo.resolve(".marshall/config/project.json"), "{\"name\":\"fixture\"}\n",
                StandardCharsets.UTF_8);

        var request = request(ShortLandingKind.SETUP, "landing.pull-request",
                List.of(".marshall/config/project.json"), null);
        var result = primitive.prepare(request);

        assertAll("the setup landing",
                () -> assertEquals(Outcome.BRANCH_PUSHED, result.outcome(), "the branch is pushed"),
                () -> assertEquals(request.branch(), result.branch(), "the branch is reported"),
                () -> assertTrue(result.head() != null && result.head().length() == 40, "the commit is reported"),
                () -> assertTrue(worktreeGone(), "the short-lived worktree is removed"),
                () -> assertTrue(git.log(origin, "refs/heads/" + request.branch(), 1).isOk(),
                        "the branch reached the origin"));
    }

    @Test
    @DisplayName("unit writes the unit at its confined path and commits it on the base branch")
    void unitLandsOnBaseBranch() {
        var path = ".marshall/recipes/unit-" + Generators.letterStrings(4, 8).next() + ".adoc";
        var content = "# " + Generators.letterStrings(4, 20).next() + "\n";

        var result = primitive.prepare(request(ShortLandingKind.UNIT, "landing.main", List.of(path), content));
        var originHead = git.log(origin, "refs/heads/" + defaultBranch, 1).value().getFirst().id();

        assertAll("the unit landing",
                () -> assertEquals(Outcome.LANDED, result.outcome(), "the main landing lands"),
                () -> assertTrue(worktreeGone(), "the short-lived worktree is removed"),
                () -> assertEquals(result.head(), originHead, "the base branch moved to the landed head"),
                () -> assertNotEquals(baseHead, originHead, "the base branch differs from the seeded head"));
    }

    @Test
    @DisplayName("a path outside the kind's set is refused and a recipes path for setup is refused while unit admits it")
    void pathOutsideSetRefused() {
        var refused = primitive.prepare(request(ShortLandingKind.SETUP, "landing.pull-request",
                List.of(".marshall/recipes/a.adoc"), null));
        var trailing = primitive.prepare(request(ShortLandingKind.SETUP, "landing.files",
                List.of(".marshall/config/project.json/"), null));
        var admitted = ShortLandingGitPrimitive.admitted(ShortLandingKind.UNIT, ".marshall/recipes/a.adoc");

        assertAll("the path rule",
                () -> assertEquals(Outcome.REFUSED, refused.outcome(), "the outside path is refused"),
                () -> assertEquals(ShortLandingGitPort.PATH_OUTSIDE_SET, refused.refusal(),
                        "the cause is path_outside_set"),
                () -> assertEquals(Outcome.REFUSED, trailing.outcome(), "the trailing-slash path is refused"),
                () -> assertEquals(ShortLandingGitPort.PATH_OUTSIDE_SET, trailing.refusal(),
                        "the trailing-slash cause is path_outside_set"),
                () -> assertTrue(admitted, "the unit kind admits the recipes path"));
    }

    @Test
    @DisplayName("a unit under landing.files is written and deleted in the primary checkout")
    void unitFilesWritesAndDeletesInPrimaryCheckout() throws Exception {
        var path = ".marshall/config/unit-" + Generators.letterStrings(4, 8).next() + ".pmwf";
        var written = primitive.prepare(request(ShortLandingKind.UNIT, "landing.files", List.of(path), "# unit\n"));
        var content = Files.readString(repo.resolve(path), StandardCharsets.UTF_8);
        var deleted = primitive.prepare(request(ShortLandingKind.UNIT, "landing.files", List.of(path), null));

        assertAll("the unit files landing",
                () -> assertEquals(Outcome.LEFT, written.outcome(), "the write is left uncommitted"),
                () -> assertEquals("# unit\n", content, "the unit is written in the primary checkout"),
                () -> assertEquals(Outcome.LEFT, deleted.outcome(), "the delete is left uncommitted"),
                () -> assertFalse(Files.exists(repo.resolve(path)), "the unit is deleted in the primary checkout"));
    }

    @Test
    @DisplayName("a removal commits the deleted path on a pull-request branch and leaves the primary checkout intact")
    void removalCommitsOnPullRequestBranch() throws Exception {
        var relative = "moved-doc-" + Generators.letterStrings(4, 8).next() + ".md";
        Files.writeString(repo.resolve(relative), "doc\n", StandardCharsets.UTF_8);
        var moved = repo.resolve(relative);
        assertTrue(git.commit(CommitInput.builder().root(repo).message("docs: track the moved document").author(author)
                .committer(committer).paths(List.of(relative)).build()).isOk(), "the document is tracked");
        assertTrue(git.push(PushInput.builder().root(repo).remote("origin").localRef("refs/heads/" + defaultBranch)
                .remoteRef("refs/heads/" + defaultBranch).build()).isOk(), "the tracked document is pushed");
        var request = request(ShortLandingKind.REMOVAL, "landing.pull-request", List.of(relative), null);

        var result = primitive.prepare(request);
        var tree = git.readTreeAt(new ReadTreeAtInput(origin, result.head(), null));

        assertAll("the removal landing",
                () -> assertEquals(Outcome.BRANCH_PUSHED, result.outcome(), "the branch is pushed"),
                () -> assertTrue(Files.exists(moved), "the primary checkout keeps its document"),
                () -> assertTrue(tree.isOk(), "the pushed tree is readable"),
                () -> assertTrue(tree.value().stream().noneMatch(entry -> entry.path().equals(relative)),
                        "the pushed tree lacks the removed document"),
                () -> assertTrue(worktreeGone(), "the worktree is removed"));
    }

    @Test
    @DisplayName("an existing pushed branch is resumed with the same head instead of creating a second branch")
    void existingPushedBranchIsResumed() throws Exception {
        Files.createDirectories(repo.resolve(".marshall/config"));
        Files.writeString(repo.resolve(".marshall/config/project.json"), "{\"resume\":true}\n",
                StandardCharsets.UTF_8);
        var request = request(ShortLandingKind.SETUP, "landing.pull-request",
                List.of(".marshall/config/project.json"), null);

        var first = primitive.prepare(request);
        var second = primitive.prepare(request);

        assertAll("the branch resume",
                () -> assertEquals(Outcome.BRANCH_PUSHED, first.outcome(), "the first attempt pushes"),
                () -> assertEquals(Outcome.BRANCH_PUSHED, second.outcome(), "the resume reports the pushed branch"),
                () -> assertEquals(first.head(), second.head(), "the resume keeps the pushed head"),
                () -> assertTrue(worktreeGone(), "the worktree is removed after both attempts"));
    }

    @Test
    @DisplayName("a nothing_to_land run pushes nothing and the next request with content pushes its branch")
    void existingBranchReceivesRequestedUnit() {
        var path = ".marshall/config/unit-" + Generators.letterStrings(4, 8).next() + ".pmwf";
        var branch = "pm-mcp/land-" + Generators.letterStrings(4, 8).next();
        var content = "# " + Generators.letterStrings(4, 20).next() + "\n";
        var emptyAttempt = primitive.prepare(request(ShortLandingKind.UNIT, "landing.pull-request",
                List.of(path), null, branch));
        var contentAttempt = primitive.prepare(request(ShortLandingKind.UNIT, "landing.pull-request",
                List.of(path), content, branch));
        var tree = git.readTreeAt(new ReadTreeAtInput(origin, contentAttempt.head(), path));

        assertAll("the branch content resume",
                () -> assertEquals(Outcome.REFUSED, emptyAttempt.outcome(),
                        "the empty attempt commits and pushes nothing"),
                () -> assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, emptyAttempt.refusal(),
                        "the empty attempt refuses nothing_to_land"),
                () -> assertEquals(Outcome.BRANCH_PUSHED, contentAttempt.outcome(),
                        "the content attempt pushes the branch"),
                () -> assertNotEquals(baseHead, contentAttempt.head(),
                        "the branch moved by the requested content commit"),
                () -> assertTrue(tree.isOk() && tree.value().stream()
                        .anyMatch(entry -> entry.path().equals(path)),
                        "the pushed tree carries the requested unit"),
                () -> assertTrue(worktreeGone(), "the worktree is removed after both attempts"));
    }

    @Test
    @DisplayName("a replayed empty request on a base-equal branch stays refused and unpushed")
    void replayedBaseEqualBranchStaysRefused() {
        var path = ".marshall/config/absent-" + Generators.letterStrings(4, 8).next() + ".pmwf";
        var branch = "pm-mcp/land-" + Generators.letterStrings(4, 8).next();
        var request = request(ShortLandingKind.UNIT, "landing.pull-request", List.of(path), null, branch);
        var first = primitive.prepare(request);
        var second = primitive.prepare(request);
        var remote = git.log(origin, "refs/heads/" + branch, 1);

        assertAll("the base-equal branch replay",
                () -> assertEquals(Outcome.REFUSED, first.outcome(), "the first empty request is refused"),
                () -> assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, first.refusal(),
                        "the first refusal is nothing_to_land"),
                () -> assertEquals(Outcome.REFUSED, second.outcome(), "the replay is refused too"),
                () -> assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, second.refusal(),
                        "the replay refusal is nothing_to_land"),
                () -> assertFalse(remote.isOk(), "the base-equal branch is not pushed"),
                () -> assertTrue(worktreeGone(), "the worktree is removed after both refusals"));
    }

    @Test
    @DisplayName("an unchanged copied path commits nothing and still removes the worktree")
    void unchangedPathLeavesNothingToLand() throws Exception {
        Files.createDirectories(repo.resolve(".marshall/config"));
        Files.writeString(repo.resolve(".marshall/config/project.json"), "{\"same\":true}\n", StandardCharsets.UTF_8);
        assertTrue(git.commit(CommitInput.builder().root(repo).message("chore(config): seed").author(author)
                        .committer(committer).paths(List.of(".marshall/config/project.json")).build()).isOk(),
                "the matching base file is committed");
        assertTrue(git.push(PushInput.builder().root(repo).remote("origin").localRef("refs/heads/" + defaultBranch)
                .remoteRef("refs/heads/" + defaultBranch).build()).isOk(), "the seed commit is pushed to origin");

        var result = primitive.prepare(request(ShortLandingKind.SETUP, "landing.pull-request",
                List.of(".marshall/config/project.json"), null));

        assertAll("the nothing-to-land exit",
                () -> assertEquals(Outcome.REFUSED, result.outcome(), "nothing is committed"),
                () -> assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, result.refusal(),
                        "the cause is nothing_to_land"),
                () -> assertTrue(worktreeGone(), "the worktree is removed after a refusal"));
    }

    @Test
    @DisplayName("the primary checkout is byte-equal after a pull-request and a main landing")
    void primaryCheckoutUntouched() throws Exception {
        Files.createDirectories(repo.resolve(".marshall/config"));
        Files.writeString(repo.resolve(".marshall/config/project.json"), "{\"changed\":true}\n",
                StandardCharsets.UTF_8);
        Files.writeString(repo.resolve("README.md"), "base changed\n", StandardCharsets.UTF_8);
        var beforeReadme = readReadme();
        var beforeConfig = Files.readAllBytes(repo.resolve(".marshall/config/project.json"));

        primitive.prepare(request(ShortLandingKind.SETUP, "landing.pull-request",
                List.of(".marshall/config/project.json"), null));
        primitive.prepare(request(ShortLandingKind.SETUP, "landing.main",
                List.of(".marshall/config/project.json"), null));

        assertAll("the primary checkout",
                () -> assertArrayEquals(beforeReadme, readReadme(), "the README is unchanged"),
                () -> assertArrayEquals(beforeConfig,
                        Files.readAllBytes(repo.resolve(".marshall/config/project.json")),
                        "the configuration is unchanged"));
    }

    @Test
    @DisplayName("landing.files deletes the tracked removal paths in the primary checkout and commits nothing")
    void filesDeletesRemovalPathsInPrimaryCheckout() throws Exception {
        Files.writeString(repo.resolve("moved.md"), "tracked document\n", StandardCharsets.UTF_8);
        assertTrue(git.commit(CommitInput.builder().root(repo).message("docs: track the moved document")
                        .author(author).committer(committer).paths(List.of("moved.md")).build()).isOk(),
                "the document is tracked");

        var result = primitive.prepare(request(ShortLandingKind.REMOVAL, "landing.files",
                List.of("moved.md"), null));

        assertAll("the files landing",
                () -> assertEquals(Outcome.LEFT, result.outcome(), "the change is left uncommitted"),
                () -> assertFalse(Files.exists(repo.resolve("moved.md")),
                        "the moved document is deleted in the checkout"));
    }

    @Test
    @DisplayName("a symbolic link at a change path is refused before any file change")
    void symbolicLinkTargetIsRefused() throws Exception {
        Files.createDirectories(repo.resolve(".marshall/config"));
        var outside = temp.resolve("outside-" + Generators.letterStrings(4, 8).next() + ".md");
        Files.writeString(outside, "outside\n", StandardCharsets.UTF_8);
        var link = repo.resolve(".marshall/config/link.md");
        Files.createSymbolicLink(link, outside);
        var request = request(ShortLandingKind.SETUP, "landing.main", List.of(".marshall/config/link.md"), null);

        var failure = assertThrows(IllegalArgumentException.class,
                () -> primitive.prepare(request),
                "a symbolic link is never followed");

        assertAll("the symbolic link refusal",
                () -> assertTrue(failure.getMessage().contains("symbolic link"),
                        "the refusal names the symbolic link"),
                () -> assertEquals("outside\n", Files.readString(outside, StandardCharsets.UTF_8),
                        "the outside file is unchanged"),
                () -> assertTrue(worktreeGone(), "the worktree is gone after a failing apply"));
    }

    @Test
    @DisplayName("the primitive reports the landed head and facts through its execute contract")
    void executeCarriesFacts() {
        WorkflowExecutionContext context =
                EasyMock.createMock(WorkflowExecutionContext.class);
        EasyMock.replay(context);
        var result = primitive.execute(context, new ShortLandingGitPrimitive.Params(
                request(ShortLandingKind.REMOVAL, "landing.files", List.of(), null)));

        assertEquals(ShortLandingGitPrimitive.PrimitiveResultOutcome.REFUSED, result.outcome(),
                "an empty change set is refused by the primitive");
        assertEquals(ShortLandingGitPort.NOTHING_TO_LAND, result.updatedFacts()
                .get(ShortLandingGitPrimitive.REFUSAL_FACT), "the refusal cause is a fact");
    }
}
