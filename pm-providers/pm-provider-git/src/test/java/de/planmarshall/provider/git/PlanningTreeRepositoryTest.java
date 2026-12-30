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

import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ResetCommand;
import de.cuioss.git.document.core.RefusingFS;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.build.PlanningWorktreePlan.Need;
import de.planmarshall.core.build.PlanningWorktrees;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.spi.PlanWorktrees.DetachedWorktree;
import de.planmarshall.core.spi.PlanWorktrees.Outcome;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.provider.git.GitOperations.RemoteInput;
import de.planmarshall.provider.git.GitOperations.Worktree;
import de.planmarshall.provider.git.GitOperations.WorktreeAddInput;

/**
 * The planning tree of a plan (Filesystem Layout § Planning Tree) over a real repository: whatever the checkout of the
 * operator holds, the plan reads one tree at its {@code main_sha}, and the checkout stays as it was to the byte. The
 * worktree port is a mock that answers through the git operations; its adapter belongs to the assembly.
 */
@EnableGeneratorController
@DisplayName("The planning tree over a real repository")
class PlanningTreeRepositoryTest extends JGitOperationsFixtures {

    private Path checkout;
    private Path trees;
    private String planId;
    private String mainSha;
    private PlanWorktrees worktrees;

    /** The checkouts of the operator the plan must not depend on. */
    enum Checkout {
        BEHIND, OTHER_BRANCH, EDITED, CLEAN_AT_THE_BASE
    }

    @BeforeEach
    void cloneProject() throws Exception {
        checkout = temp.toRealPath().resolve("checkout");
        Git.cloneRepository().setURI(repo.toUri().toString()).setDirectory(checkout.toFile()).setFs(new RefusingFS())
                .call().close();
        Files.writeString(Files.createDirectories(checkout.resolve(".git/info")).resolve("exclude"), "/.marshall/\n");
        trees = Files.createDirectories(checkout.resolve(".marshall/local/worktrees"));
        planId = "plan-" + names.next();
        // the remote moves on, and the fetch of the base stamp reads its new commit
        write("README.md", readme + " moved on");
        mainSha = commit(text()).id();
        assertTrue(git.fetch(new RemoteInput(checkout, ORIGIN, List.of(), null)).isOk(), "the base of the plan is fetched");
        worktrees = port();
    }

    private PlanWorktrees port() {
        PlanWorktrees port = createMock(PlanWorktrees.class);
        expect(port.detached(anyString())).andAnswer(() -> {
            var found = listed(getCurrentArgument(0));
            if (found.isEmpty()) {
                return new Outcome.Done<>(Optional.empty());
            }
            var tree = found.get();
            return new Outcome.Done<>(Optional.of(
                    new DetachedWorktree(tree.path().toString(), tree.head(), clean(tree.path()))));
        }).anyTimes();
        expect(port.detachedAt(anyString(), anyString())).andAnswer(() -> {
            Path path = trees.resolve(getCurrentArgument(0).toString());
            var added = git.worktreeAdd(WorktreeAddInput.builder().root(checkout).path(path)
                    .startPoint(getCurrentArgument(1)).build());
            return added.isOk() ? new Outcome.Done<>(added.value().path().toString())
                    : new Outcome.Failed<>(String.valueOf(added.detail()));
        }).anyTimes();
        expect(port.discardDetached(anyString())).andAnswer(() -> {
            var tree = listed(getCurrentArgument(0)).orElseThrow().path();
            try (var files = Files.walk(tree)) {
                for (var file : files.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(file);
                }
            }
            return new Outcome.Done<>(git.worktreeRemove(checkout, tree).isOk());
        }).anyTimes();
        replay(port);
        return port;
    }

    private Optional<Worktree> listed(String name) {
        return git.worktreeList(checkout).value().stream()
                .filter(tree -> !tree.main() && tree.path().getFileName().toString().equals(name)).findFirst();
    }

    private boolean clean(Path tree) throws IOException {
        return new GitTreeStatus(git).read(tree).atCommit();
    }

    private void put(Checkout state) throws Exception {
        try (var jgit = Git.open(checkout.toFile())) {
            switch (state) {
                case BEHIND -> assertNotEquals(mainSha, git.open(checkout).value().head(), "the checkout is behind");
                case OTHER_BRANCH -> jgit.checkout().setCreateBranch(true).setName(names.next() + "-other").call();
                case EDITED -> Files.writeString(checkout.resolve("README.md"), "edited " + text());
                case CLEAN_AT_THE_BASE -> jgit.reset().setMode(ResetCommand.ResetType.HARD).setRef(mainSha).call();
            }
        }
    }

    /** @return the head, the index and every file of the checkout, by path */
    private Map<String, String> bytes() throws IOException {
        var content = new TreeMap<String, String>();
        try (var files = Files.walk(checkout)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                var path = checkout.relativize(file).toString();
                if (!path.startsWith(".git/") && !path.startsWith(".marshall/")
                        || List.of(".git/HEAD", ".git/index").contains(path)) {
                    content.put(path, HexFormat.of().formatHex(Files.readAllBytes(file)));
                }
            }
        }
        return content;
    }

    private String ready(Need need) {
        var plan = JournalScope.plan(temp.resolve("base"), planId, planId);
        return PlanningWorktrees.ready(plan, mainSha, need, worktrees).done().orElseThrow().orElse("");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Checkout.class)
    @DisplayName("the plan reads its planning tree at main_sha, and the checkout is unchanged to the byte")
    void whateverTheCheckoutHolds(Checkout state) throws Exception {
        put(state);
        var head = git.open(checkout).value().head();
        var before = bytes();

        var tree = ready(Need.PLANNING);

        var after = bytes();
        assertAll(
                () -> assertEquals(trees.resolve("planning-" + planId).toString(), tree, "the plan reads its own tree"),
                () -> assertEquals(mainSha, git.open(Path.of(tree)).value().head(), "the tree stands at main_sha"),
                () -> assertEquals(readme + " moved on", Files.readString(Path.of(tree).resolve("README.md")),
                        "the tree holds the files of the base"),
                () -> assertTrue(before.containsKey(".git/index"), "the comparison covers the index"),
                () -> assertEquals(head, git.open(checkout).value().head(), "the branch of the checkout stands still"),
                () -> assertEquals(before, after, "the checkout is as it was to the byte"));
    }

    @Test
    @DisplayName("the tree is read again while clean, created anew once dirty, and gone when the plan has a worktree")
    void lifecycle() throws IOException {
        var tree = Path.of(ready(Need.PLANNING));
        var marker = tree.resolve(".git");
        var first = Files.getLastModifiedTime(marker);
        ready(Need.PLANNING);
        var again = Files.getLastModifiedTime(marker);
        Files.writeString(tree.resolve("README.md"), "changed by a worker");
        Files.writeString(tree.resolve(file()), text());

        ready(Need.PLANNING);
        var renewed = clean(tree);
        var none = ready(Need.HAS_WORKTREE);

        assertAll(
                () -> assertEquals(first, again, "a clean tree is read as it is"),
                () -> assertTrue(renewed, "nothing of the dirty tree is left"),
                () -> assertEquals("", none, "a plan with a worktree reads no planning tree"),
                () -> assertFalse(Files.exists(tree), "the planning tree is gone"),
                () -> assertTrue(listed(tree.getFileName().toString()).isEmpty(), "git lists it no longer"));
    }
}
