/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The working trees a surviving process group occupies (PM-EXEC-4): a tree is occupied until a probe of the whole group
 * finds no member, and a group id that another process leads by now is no member of the old group.
 * <p>
 * Contract literals that stay: the directory {@code .marshall/local/worktrees} the worktrees of a project lie in. The
 * names, the group ids and the start instants are generated.
 */
@EnableGeneratorController
@DisplayName("Occupied trees")
class OccupiedTreesTest {

    private static final String WORKTREES = ".marshall/local/worktrees";

    private final Set<Long> living = ConcurrentHashMap.newKeySet();
    private Path root;
    private Path worktree;
    private long group;
    private Instant leaderStartedAt;
    private Optional<Instant> currentLeader;
    private OccupiedTrees trees;

    @BeforeEach
    void setUp() {
        root = Path.of("/" + Generators.letterStrings(4, 12).next());
        worktree = root.resolve(WORKTREES).resolve(Generators.letterStrings(4, 12).next());
        group = Generators.integers(2, 4_000_000).next();
        leaderStartedAt = Instant.ofEpochSecond(Generators.integers(1, 1_000_000_000).next());
        currentLeader = Optional.empty();
        living.add(group);
        trees = new OccupiedTrees(living::contains, _ -> currentLeader, Set::of);
    }

    @Test
    @DisplayName("a tree is occupied until its group is gone, and no other tree with it")
    void occupiedUntilTheGroupIsGone() {
        trees.occupy(worktree, group, leaderStartedAt);

        var whileAlive = trees.occupied(worktree);
        var checkout = trees.occupied(root);
        living.clear();

        assertAll(
                () -> assertTrue(whileAlive, "the living group occupies its tree"),
                () -> assertFalse(checkout, "the checkout around the tree stays free"),
                () -> assertFalse(trees.occupied(worktree), "the tree is free once the group is gone"));
    }

    @Test
    @DisplayName("a tree whose real path is known is asked for without a look at a file system")
    void knownByItsRealPath() {
        trees.occupy(worktree, group, leaderStartedAt);
        // a file system that does not answer: every question to the path is a failure
        Path silent = createMock(Path.class);
        replay(silent);

        var whileAlive = trees.hasSurvivorIn(worktree);
        var other = trees.hasSurvivorIn(silent);
        living.clear();

        assertAll(
                () -> assertTrue(whileAlive, "the living group is found in its tree"),
                () -> assertFalse(other, "another tree is free, and its path was not asked"),
                () -> assertFalse(trees.hasSurvivorIn(worktree), "the tree is free once the group is gone"));
    }

    @Test
    @DisplayName("two groups of one tree occupy it until the last one is gone")
    void twoGroupsOfOneTree() {
        var other = group + 1;
        living.add(other);
        trees.occupy(worktree, group, leaderStartedAt);
        trees.occupy(worktree, other, leaderStartedAt);

        living.remove(group);
        var afterTheFirst = trees.occupied(worktree);
        living.remove(other);

        assertAll(
                () -> assertTrue(afterTheFirst, "the second group still occupies the tree"),
                () -> assertFalse(trees.occupied(worktree), "no group is left in the tree"));
    }

    @Test
    @DisplayName("a group id led by a process of another start instant is another group, the same instant is not")
    void reusedGroupId() {
        trees.occupy(worktree, group, leaderStartedAt);
        currentLeader = Optional.of(leaderStartedAt);
        var sameLeader = trees.occupied(worktree);
        currentLeader = Optional.of(leaderStartedAt.plusSeconds(1));

        assertAll(
                () -> assertTrue(sameLeader, "the leader itself still occupies the tree"),
                () -> assertFalse(trees.occupied(worktree), "a reused id does not occupy the tree"));
    }

    @Test
    @DisplayName("a group whose leader's start is unknown occupies its tree while the id answers")
    void unknownLeader() {
        trees.occupy(worktree, group, null);
        currentLeader = Optional.of(leaderStartedAt);

        assertTrue(trees.occupied(worktree), "an unknown start instant frees nothing");
    }

    @Test
    @DisplayName("a relative name of a worktree names the occupied tree it is the end of")
    void namedByItsLastComponents() {
        trees.occupy(worktree, group, leaderStartedAt);
        var name = worktree.getFileName();

        assertAll(
                () -> assertTrue(trees.occupiedByName(root, Set.of(), root, worktree), "the absolute path names the tree"),
                () -> assertTrue(trees.occupiedByName(root, Set.of(), root, root.relativize(worktree)),
                        "the path from the checkout names the tree"),
                () -> assertTrue(trees.occupiedByName(root, Set.of(), root, name), "git takes the last component as the name"),
                () -> assertFalse(trees.occupiedByName(root, Set.of(), root, Path.of(name + "-other")),
                        "another name names another tree"));
    }

    @Test
    @DisplayName("a relative name means a tree of the own project, also one beside the checkout, never another's")
    void namedInTheOwnProject() {
        trees.occupy(worktree, group, leaderStartedAt);
        var name = worktree.getFileName();
        var other = root.resolveSibling(root.getFileName() + "-other");

        assertAll(
                () -> assertFalse(trees.occupiedByName(other, Set.of(), other, name),
                        "the tree of another project is not meant"),
                () -> assertTrue(trees.occupiedByName(other, Set.of(worktree), other, name),
                        "a live worktree of the project is meant"));
    }

    @Test
    @DisplayName("the number of occupations tells whether a tree was occupied since it was read")
    void countsOccupations() {
        var before = trees.occupations();
        trees.occupied(worktree);
        var afterALook = trees.occupations();
        trees.occupy(worktree, group, leaderStartedAt);

        assertAll(
                () -> assertEquals(before, afterALook, "a look changes nothing in the number"),
                () -> assertEquals(before + 1, trees.occupations(), "an occupation is counted once"));
    }

    @Test
    @DisplayName("a directory belongs to its live worktree, to a worktree of the project's directory, or to the checkout")
    void treeOfADirectory() {
        var beside = Path.of("/" + Generators.letterStrings(13, 20).next());
        var module = Generators.letterStrings(4, 12).next();

        assertAll(
                () -> assertEquals(Optional.of(root), OccupiedTrees.treeOf(root, Set.of(), root.resolve(module)),
                        "a module of the checkout lies in the checkout"),
                () -> assertEquals(Optional.of(worktree),
                        OccupiedTrees.treeOf(root, Set.of(), worktree.resolve(module)),
                        "a module of a worktree lies in the worktree"),
                () -> assertEquals(Optional.of(beside),
                        OccupiedTrees.treeOf(root, Set.of(beside), beside.resolve(module)),
                        "a live worktree beside the checkout is a tree"),
                () -> assertEquals(Optional.of(root), OccupiedTrees.treeOf(root, Set.of(), root.resolve(WORKTREES)),
                        "the directory of the worktrees is no worktree"),
                () -> assertEquals(Optional.empty(), OccupiedTrees.treeOf(root, Set.of(), beside),
                        "a directory outside the project has no tree"));
    }
}
