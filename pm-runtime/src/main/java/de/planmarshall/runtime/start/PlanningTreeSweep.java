/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

import de.planmarshall.core.build.BaselineWorktreePlan;
import de.planmarshall.core.build.PlanningWorktreePlan;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.TransactionId;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.runtime.lock.StaleLeaseSweep.EmptyPopulation;
import de.planmarshall.runtime.workspace.WorktreeRemovals;

/**
 * The step {@link SweepStep.Name#PLANNING_TREES} of the periodic sweep: the planning tree
 * {@code .marshall/local/worktrees/planning-<plan_id>} of a plan that no longer reads it is removed (PM-ARCH-5;
 * Filesystem Layout § Worktree Lifecycle, Planning Tree).
 * <p>
 * The evidence is the record of the plan: its outcome, its own {@code worktree_path}, or that no directory of the plan
 * is left below {@code plans/}. The tree of a live plan without a worktree is kept however old it is, and so is one
 * whose plan cannot be read. A directory that a plan of that whole name recorded as its worktree is no planning tree.
 * <p>
 * The removal goes through {@link PlanWorktrees#discardDetached}, which refuses a tree that has a branch, is locked or
 * still holds a process; the tree is then named in the failure of the step and met again by the next pass. Its audit
 * record is written after the removal, because a refused one would otherwise be recorded as done at every pass. Each
 * removed tree is then reported to the {@link WorktreeRemovals}, and a tree that was kept is not.
 *
 * @since 0.1
 */
public final class PlanningTreeSweep implements SweepStep, ResidueLister {

    /** The kind the listing and the removal record of a planning tree carry. */
    public static final String PLANNING_TREE = "planning_tree";

    private final Path base;
    private final Function<String, PlanWorktrees> worktrees;
    private final WorktreeRemovals removals;
    private final AuditSink auditSink;
    private final Clock clock;

    /**
     * @param base      the base directory of the runtime
     * @param worktrees the git worktrees of a project, by its id
     * @param removals  where each removed tree is reported, so that what serves it ends with it
     * @param auditSink where the removal records are handed over
     * @param clock     the clock of the record ids
     */
    public PlanningTreeSweep(Path base, Function<String, PlanWorktrees> worktrees, WorktreeRemovals removals,
            AuditSink auditSink, Clock clock) {
        this.base = Objects.requireNonNull(base, "base");
        this.worktrees = Objects.requireNonNull(worktrees, "worktrees");
        this.removals = Objects.requireNonNull(removals, "removals");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Name name() {
        return Name.PLANNING_TREES;
    }

    /** @throws UncheckedIOException if the directory of the worktrees cannot be listed */
    @Override
    public List<Candidate> list(String projectId, Instant at) {
        return worktreeRoot(projectId).map(root -> candidates(projectId, planningTrees(root))).orElseGet(List::of);
    }

    @Override
    public RecoveryStep.Outcome run(String projectId, Instant at) {
        var root = worktreeRoot(projectId);
        if (root.isEmpty()) {
            return new RecoveryStep.Outcome.Done(EmptyPopulation.ROOT_ABSENT.code());
        }
        var trees = planningTrees(root.get());
        var removed = new ArrayList<String>();
        var refused = new ArrayList<String>();
        for (var candidate : candidates(projectId, trees)) {
            switch (worktrees.apply(projectId).discardDetached(candidate.id())) {
                case PlanWorktrees.Outcome.Done<Boolean>(var done) when done -> {
                    // first, because the tree is gone whether or not its record can be written
                    removals.removed(root.get().resolve(candidate.id()));
                    auditSink.append(AuditEvent.technicalResidueRemoved(PLANNING_TREE, candidate.id(),
                            candidate.evidence(), at, TransactionId.generate(clock).value()));
                    removed.add(candidate.id());
                }
                case PlanWorktrees.Outcome.Done<Boolean> _ -> refused.add(candidate.id() + " (no worktree of git)");
                case PlanWorktrees.Outcome.Failed<Boolean>(var reason) ->
                    refused.add("%s (%s)".formatted(candidate.id(), reason));
            }
        }
        if (!refused.isEmpty()) {
            return new RecoveryStep.Outcome.Failed("removed %s planning trees; not removed: %s"
                    .formatted(removed.size(), String.join(", ", refused)));
        }
        if (!removed.isEmpty()) {
            return new RecoveryStep.Outcome.Done("removed %s planning trees: %s"
                    .formatted(removed.size(), String.join(", ", removed)));
        }
        return new RecoveryStep.Outcome.Done((trees.isEmpty() ? EmptyPopulation.NOTHING_LISTED
                : EmptyPopulation.ALL_KEPT).code());
    }

    private List<Candidate> candidates(String projectId, List<Path> trees) {
        var candidates = new ArrayList<Candidate>();
        for (var tree : trees) {
            var name = tree.getFileName().toString();
            evidence(projectId, tree, name)
                    .ifPresent(evidence -> candidates.add(new Candidate(PLANNING_TREE, name, evidence)));
        }
        return candidates;
    }

    /** @return why the plan of the tree no longer reads it; empty for a live plan that does, and in doubt */
    private Optional<String> evidence(String projectId, Path tree, String name) {
        var planId = PlanningWorktreePlan.planOf(name);
        if (planId.isEmpty()) {
            return Optional.empty();
        }
        try {
            if (PlanningWorktreePlan.isPlanId(name)) {
                var namesake = status(projectId, name);
                if (namesake.isPresent() && tree.toString().equals(namesake.get().worktreePath())) {
                    return Optional.empty();
                }
            }
            var status = status(projectId, planId.get());
            if (status.isEmpty()) {
                return Files.exists(JournalScope.plan(base, projectId, planId.get()).pathBase(),
                        LinkOption.NOFOLLOW_LINKS) ? Optional.empty() : Optional.of("the plan is no longer live");
            }
            if (status.get().outcome() != null) {
                return Optional.of("the plan has ended");
            }
            return status.get().worktreePath() == null ? Optional.empty()
                    : Optional.of("the plan has its own worktree");
        } catch (StoreRefusal | UncheckedIOException _) {
            // a plan that cannot be read is no evidence of its end
            return Optional.empty();
        }
    }

    private Optional<WorkflowStatus> status(String projectId, String planId) {
        return new WorkflowStatusStore(JournalScope.plan(base, projectId, planId)).read();
    }

    /** @return the canonical directory of the project's worktrees; empty when there is none, and for a link */
    private Optional<Path> worktreeRoot(String projectId) {
        if (!(new ProjectStore(base, projectId).readIdentity() instanceof ProjectStore.Present(var identity))) {
            return Optional.empty();
        }
        var projectRoot = Path.of(identity.projectRoot());
        var root = projectRoot.resolve(BaselineWorktreePlan.ROOT);
        try {
            return Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)
                    && root.toRealPath().equals(projectRoot.toRealPath().resolve(BaselineWorktreePlan.ROOT))
                    ? Optional.of(root.toRealPath()) : Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException("The worktrees of the project %s cannot be read".formatted(projectId), e);
        }
    }

    private static List<Path> planningTrees(Path root) {
        try (var entries = Files.list(root)) {
            return entries.filter(entry -> entry.getFileName().toString().startsWith(PlanningWorktreePlan.PREFIX))
                    .filter(entry -> Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The worktrees below %s cannot be listed".formatted(root), e);
        }
    }
}
