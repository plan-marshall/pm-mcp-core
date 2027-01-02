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

import java.nio.file.Path;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongFunction;
import java.util.function.LongPredicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * The working trees in which a process group outlived its {@code SIGKILL} (PM-EXEC-4, termination step 3b). Such a tree
 * stays occupied until a probe of the whole group, never of its leader alone, finds no member left: what the surviving
 * process still writes must not meet another job, nor the removal of its tree.
 * <p>
 * The trees are held in memory. A restart of the runtime forgets them (ADR {@code runtime-job/042}).
 * <p>
 * The id of a group is not given to another process while the group has a member. An id whose leader started at another
 * instant than the recorded one therefore belongs to another group, and the recorded one is gone.
 *
 * @since 0.1
 */
final class OccupiedTrees {

    /** Where the worktrees of the product lie below the checkout. */
    static final Path WORKTREES = Path.of(".marshall", "local", "worktrees");

    private final LongPredicate groupAlive;
    private final LongFunction<Optional<Instant>> leaderStart;
    private final Supplier<Set<Path>> renewing;
    private final Map<Path, List<Group>> groups = new ConcurrentHashMap<>();
    private long occupations;

    /** A surviving process group: its id, and the start instant of its leader where it was read. */
    private record Group(long id, @Nullable Instant leaderStartedAt) {
    }

    /**
     * @param groupAlive  whether a member of a process group still exists
     * @param leaderStart the start instant of the process that has an id now; empty when none has it or it is unreadable
     * @param renewing    the trees that are being created anew at this moment, which occupies them as well
     */
    OccupiedTrees(LongPredicate groupAlive, LongFunction<Optional<Instant>> leaderStart,
            Supplier<Set<Path>> renewing) {
        this.groupAlive = Objects.requireNonNull(groupAlive, "groupAlive");
        this.leaderStart = Objects.requireNonNull(leaderStart, "leaderStart");
        this.renewing = Objects.requireNonNull(renewing, "renewing");
    }

    /**
     * Notes that a process group outlived its termination in a tree.
     *
     * @param tree            the root of the working tree
     * @param group           the process-group id
     * @param leaderStartedAt the start instant of the group's leader; {@code null} when it could not be read
     */
    void occupy(Path tree, long group, @Nullable Instant leaderStartedAt) {
        var survivor = new Group(group, leaderStartedAt);
        // read before the monitor: a file system that does not answer must not stop the starts that ask for the count
        var occupied = canonical(tree);
        synchronized (this) {
            groups.merge(occupied, List.of(survivor),
                    (known, added) -> Stream.concat(known.stream(), added.stream()).toList());
            occupations++;
        }
    }

    /**
     * @return how often a tree was occupied so far; a caller that finds the number it read before its check knows that
     *         the answer still holds, without a look at a file; the note of a tree and its count are one step
     */
    synchronized long occupations() {
        return occupations;
    }

    /**
     * @param tree the root of a working tree
     * @return whether it must be left alone: a surviving process group lives in it, or it is being created anew
     */
    boolean occupied(Path tree) {
        return renewing.get().contains(canonical(tree)) || hasSurvivor(tree);
    }

    /**
     * Probes the groups of a tree and forgets those that are gone.
     *
     * @param tree the root of a working tree
     * @return whether a process group that outlived its termination still lives in it
     */
    boolean hasSurvivor(Path tree) {
        return hasSurvivorIn(canonical(tree));
    }

    /**
     * As {@link #hasSurvivor(Path)} for a tree whose real path is known. No file system is asked, so it may be called
     * under a lock.
     *
     * @param canonical the canonical root of a working tree
     * @return whether a process group that outlived its termination still lives in it
     */
    boolean hasSurvivorIn(Path canonical) {
        return groups.computeIfPresent(canonical, (_, known) -> {
            var living = known.stream().filter(this::lives).toList();
            return living.isEmpty() ? null : living;
        }) != null;
    }

    /**
     * Whether a name given to {@code git worktree} names an occupied tree: its path, or the last components of it, which
     * git takes for the worktree as well. The trees of another project are never meant.
     *
     * @param root      the project root
     * @param worktrees the live worktrees of the project
     * @param directory the directory a relative path starts at
     * @param name      the name as it was given
     * @return whether the named tree is occupied
     */
    boolean occupiedByName(Path root, Collection<Path> worktrees, Path directory, Path name) {
        return occupied(directory.resolve(name)) || !name.isAbsolute()
                && ofProject(root, worktrees).filter(tree -> tree.endsWith(name.normalize())).anyMatch(this::occupied);
    }

    /**
     * @param root      the project root
     * @param worktrees the live worktrees of the project
     * @return whether any tree of the project is occupied
     */
    boolean anyOccupied(Path root, Collection<Path> worktrees) {
        return ofProject(root, worktrees).anyMatch(this::occupied);
    }

    /** @return the noted trees that belong to a project, those whose groups are gone by now included */
    private Stream<Path> ofProject(Path root, Collection<Path> worktrees) {
        var checkout = canonical(root);
        var live = worktrees.stream().map(OccupiedTrees::canonical).toList();
        return known().filter(tree -> tree.startsWith(checkout) || live.contains(tree));
    }

    private Stream<Path> known() {
        return Stream.concat(groups.keySet().stream(), renewing.get().stream());
    }

    private boolean lives(Group group) {
        if (!groupAlive.test(group.id())) {
            return false;
        }
        return group.leaderStartedAt() == null
                || leaderStart.apply(group.id()).filter(start -> !start.equals(group.leaderStartedAt())).isEmpty();
    }

    /**
     * The working tree a directory lies in: the live worktree around it, the directory of a worktree below the project
     * root, or the checkout itself. A worktree inside the checkout is a tree of its own.
     *
     * @param root      the project root
     * @param worktrees the roots of the live worktrees
     * @param location  a directory
     * @return the canonical root of the tree; empty for a directory outside the project
     */
    static Optional<Path> treeOf(Path root, Collection<Path> worktrees, Path location) {
        var directory = canonical(location);
        var checkout = canonical(root);
        var live = worktrees.stream().map(OccupiedTrees::canonical).filter(directory::startsWith)
                .max(Comparator.comparingInt(Path::getNameCount));
        if (live.isPresent()) {
            return live;
        }
        var home = checkout.resolve(WORKTREES);
        if (directory.startsWith(home) && directory.getNameCount() > home.getNameCount()) {
            return Optional.of(home.resolve(directory.getName(home.getNameCount())));
        }
        return directory.startsWith(checkout) ? Optional.of(checkout) : Optional.empty();
    }

    /** @return the real path; of a path that does not exist the real path of what exists, with the rest behind it */
    static Path canonical(Path path) {
        return JobConfinementComposer.resolvedThroughExistingAncestor(path.toAbsolutePath().normalize());
    }
}
