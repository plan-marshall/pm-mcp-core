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

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.buildsystem.OtherPackageManager;
import de.planmarshall.core.buildsystem.OtherPackageManager.Inspection;
import de.planmarshall.core.spi.TreeRenewalPort.Span;
import de.planmarshall.core.spi.TreeStatusPort;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.store.ProjectEnrolment.WorkerKind;
import de.planmarshall.core.store.ProjectEnrolment.WrapperName;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.runtime.job.TreePreparation.Need;
import de.planmarshall.runtime.job.TreePreparation.Step;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * Reads what a working tree must hold before a job starts in it (PM-EXEC-4). It reads the enrolment, the files of the
 * tree, the job records and git, so it is asked outside every lock; which of the needs count is decided under the
 * admission lock, by {@link Needs#due(TreeSetup)}.
 *
 * @since 0.1
 */
final class TreeRequirements {

    private static final CuiLogger LOGGER = new CuiLogger(TreeRequirements.class);

    private final VerifyNotResolvePipeline pipeline;
    private final TreeSetup setup;
    private final @Nullable TreeStatusPort status;
    private final boolean renewable;
    private final TreePreparation preparation;

    /**
     * @param pipeline  knows the templates of the build systems
     * @param setup     the state of the trees
     * @param status    reads a tree from git; {@code null} where nothing does
     * @param renewable whether a tree can be created anew
     * @param preparation what is done in the trees at this moment
     */
    TreeRequirements(VerifyNotResolvePipeline pipeline, TreeSetup setup, @Nullable TreeStatusPort status,
            boolean renewable, TreePreparation preparation) {
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
        this.setup = Objects.requireNonNull(setup, "setup");
        this.status = status;
        this.renewable = renewable;
        this.preparation = Objects.requireNonNull(preparation, "preparation");
    }

    /**
     * What a job needs in a tree, by the state of the tree.
     *
     * @param own      what the job needs in a tree that is set up
     * @param first    everything a new tree needs, in the order it is done; empty where no script is due
     * @param renewal  that the tree is created anew; {@code null} for a tree this never happens to
     */
    record Needs(List<Need> own, List<Need> first, @Nullable Need renewal) {

        /** A job without a need. */
        static final Needs NONE = new Needs(List.of(), List.of(), null);

        /** @return what counts in the state the tree has now */
        List<Need> due(TreeSetup setup) {
            if (renewal == null) {
                return own;
            }
            return switch (setup.known(renewal.tree(), renewal.identity()).orElse(TreeSetup.State.SETTLED)) {
                case SETTLED -> own;
                case DUE -> first.isEmpty() ? own : first;
                case RENEW -> List.of(renewal);
            };
        }
    }

    /**
     * @param enrolment the verified enrolment of the project
     * @param root      the canonical root of its checkout
     * @param tree      the canonical root of the tree
     * @param own       the build system of a build; {@code null} for a worker
     * @param store     the job records of the project
     * @return the needs; empty when a script is enrolled and git cannot say whether it may run, so nothing may start
     */
    Optional<Needs> of(ProjectEnrolment enrolment, Path root, Path tree, @Nullable BuildSystem own,
            JobRecordStore store) {
        var ownNeeds = own == null ? List.<Need>of() : ownNeeds(enrolment, root, tree, own);
        if (!isCreatedByTheProduct(root, tree)) {
            return Optional.of(new Needs(ownNeeds, List.of(), null));
        }
        var script = script(enrolment);
        var born = TreePreparation.addedAt(tree);
        var identity = TreePreparation.identityOf(tree);
        if (born.isEmpty() || identity.isEmpty() || TreePreparation.isIncomplete(tree)) {
            return incomplete(tree, script.isPresent(), ownNeeds, store);
        }
        var renewal = new Need(tree, new Step.Renewal(), identity.get(), List.of());
        var state = read(tree, identity.get(), born.get(), store,
                script.map(setsUp -> setsUp.script().scriptPath()).orElse(null));
        if (state.isEmpty()) {
            return Optional.empty();
        }
        if (state.get() == TreeSetup.State.SETTLED) {
            return Optional.of(new Needs(ownNeeds, List.of(), renewal));
        }
        if (status == null || !renewable) {
            return Optional.empty();
        }
        var first = new ArrayList<Need>();
        script.ifPresent(setsUp -> {
            Arrays.stream(BuildSystem.values()).filter(system -> hasTool(enrolment, system))
                    .forEach(system -> first.addAll(install(enrolment, tree, system)));
            first.add(new Need(tree, setsUp, identity.get(), List.of()));
        });
        return Optional.of(new Needs(ownNeeds, first, renewal));
    }

    /**
     * What a job needs that neither builds nor is a worker, such as one of git: a complete tree. In a directory without
     * a link file git would go on to the checkout around it and work there.
     *
     * @param enrolment the verified enrolment of the project
     * @param root      the canonical root of its checkout
     * @param tree      the canonical root of the tree
     * @param store     the job records of the project
     * @return the needs; empty when nothing may start in the directory
     */
    Optional<Needs> ofOtherJob(ProjectEnrolment enrolment, Path root, Path tree, JobRecordStore store) {
        return isCreatedByTheProduct(root, tree) && TreePreparation.isIncomplete(tree)
                ? incomplete(tree, script(enrolment).isPresent(), List.of(), store) : Optional.of(Needs.NONE);
    }

    /**
     * The script and the renewal are for the worktrees the product creates, the plan worktree, the planning tree and the
     * baseline worktree. Every one of them lies directly below the directory of the worktrees; a name with an underscore
     * is shared, as the worktree of the epics. A worktree the operator added elsewhere is the operator's.
     *
     * @param root the canonical root of the checkout
     * @param tree the canonical root of a working tree
     * @return whether the product created the tree
     */
    static boolean isCreatedByTheProduct(Path root, Path tree) {
        return root.resolve(OccupiedTrees.WORKTREES).equals(tree.getParent())
                && !tree.getFileName().toString().startsWith("_");
    }

    /** @return whether the tree is the checkout or a worktree the operator added outside the directory of the worktrees */
    private static boolean isOperators(Path root, Path tree) {
        return !root.resolve(OccupiedTrees.WORKTREES).equals(tree.getParent());
    }

    /**
     * What a job needs in a directory that is no complete linked worktree. A renewal that was stopped, or that failed
     * halfway, leaves one; it is due again, and nothing runs in what is left.
     */
    private Optional<Needs> incomplete(Path tree, boolean hasScript, List<Need> ownNeeds, JobRecordStore store) {
        var history = history(store);
        var failed = TreeSetup.failedSetup(tree, history.jobs());
        if (failed.isPresent()) {
            if (history.hidesWorkSince(failed.get().createdAt())) {
                LOGGER.warn(WARN.TREE_NOT_READ, tree, "a job record written since its setup failed cannot be read");
                return Optional.empty();
            }
            return renewable ? Optional.of(new Needs(List.of(new Need(tree, new Step.Renewal(), "", List.of())),
                    List.of(), null)) : Optional.empty();
        }
        if (hasScript) {
            LOGGER.warn(WARN.TREE_NOT_READ, tree, "it is no complete working tree");
            return Optional.empty();
        }
        return Optional.of(new Needs(ownNeeds, List.of(), null));
    }

    /**
     * The trees whose git files say nothing at this moment, because the tree is being created anew or its renewal stopped
     * halfway. Nobody works there, and the renewal writes the same files again.
     *
     * @param root  the canonical root of the checkout
     * @param store the job records of the project
     * @return the canonical roots of the trees
     */
    Set<Path> unfinishedRenewals(Path root, JobRecordStore store) {
        var jobs = history(store).jobs();
        var renewing = preparation.renewing();
        return jobs.stream().map(JobRecord::tree).filter(Objects::nonNull).distinct().map(Path::of)
                .filter(tree -> isCreatedByTheProduct(root, tree) && TreeSetup.failedSetup(tree, jobs).isPresent())
                .filter(tree -> renewing.contains(tree) || TreePreparation.isIncomplete(tree))
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * @param tree  the canonical root of a tree
     * @param store the job records of the project
     * @return when the files were written that go with the tree when it is created anew; empty when the records do not
     *         say it
     */
    static List<Span> writtenIn(Path tree, JobRecordStore store) {
        return TreePreparation.addedAt(tree).map(born -> TreeSetup.writtenIn(tree, born, history(store).jobs()))
                .orElseGet(List::of);
    }

    /** @return the state of the tree; empty when it cannot be read */
    private Optional<TreeSetup.State> read(Path tree, String identity, Instant born, JobRecordStore store,
            @Nullable String scriptPath) {
        if (scriptPath != null && status == null) {
            LOGGER.warn(WARN.TREE_NOT_READ, tree, "no git is wired");
            return Optional.empty();
        }
        try {
            var known = setup.known(tree, identity);
            if (known.isEmpty() && scriptPath == null) {
                return Optional.of(setup.readWithoutScript(tree, identity, born, history(store)));
            }
            if (known.isEmpty()) {
                return Optional.of(setup.read(tree, identity, born, history(store), status, scriptPath));
            }
            if (scriptPath != null && known.get() == TreeSetup.State.DUE) {
                isStillDue(tree, identity, scriptPath, status, preparation::isActiveIn);
            }
            return setup.known(tree, identity);
        } catch (IOException e) {
            LOGGER.warn(e, WARN.TREE_NOT_READ, tree, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * @param need   the script that is about to start
     * @param script its enrolled path, relative to the root of the tree
     * @return whether its tree is as it was when it was found due; when the tree went to another commit meanwhile, its
     *         needs are asked for again first
     * @throws IOException if git cannot report the tree
     */
    boolean isStillDue(Need need, String script) throws IOException {
        return isStillDue(need.tree(), need.identity(), script, Objects.requireNonNull(status, "status"), _ -> false);
    }

    private boolean isStillDue(Path tree, String identity, String script, TreeStatusPort git, Predicate<Path> busy)
            throws IOException {
        var before = setup.left(tree, identity);
        // forgotten before the new state is known: no other start may find it with what was installed for the old commit
        return setup.isStillDue(tree, identity, script, git, busy, () -> preparation.forgetInstallations(tree))
                && before.equals(setup.left(tree, identity));
    }

    /** Remembers what an installation left in a tree in which the script is due. */
    void installed(Need need) {
        if (status == null || setup.left(need.tree(), need.identity()).isEmpty()) {
            return;
        }
        try {
            setup.installed(need.tree(), need.identity(), status.read(need.tree()));
        } catch (IOException e) {
            // the next start in the tree reads it again and is refused when git still cannot report it
            LOGGER.debug(e, "What was installed in %s cannot be read", need.tree());
        }
    }

    /** The records of the project; of one that cannot be read only its time is known, the recovery reports it. */
    private static TreeSetup.History history(JobRecordStore store) {
        var jobs = new ArrayList<JobRecord>();
        @Nullable Instant unread = null;
        for (var id : store.jobIds()) {
            if (!JobRecord.namesTree(id.kind())) {
                continue;
            }
            try {
                store.read(id).filter(job -> hasBegun(store, job)).ifPresent(jobs::add);
            } catch (StoreRefusal refusal) {
                LOGGER.debug(refusal, "The record of %s does not say in which tree it worked", id);
                var modified = store.recordPath(id).toFile().lastModified();
                // 0 says that the time cannot be read either
                var written = modified == 0 ? Instant.MAX : Instant.ofEpochMilli(modified);
                unread = unread == null || written.isAfter(unread) ? written : unread;
            }
        }
        return new TreeSetup.History(List.copyOf(jobs), unread);
    }

    /**
     * A start of the runtime ends a job that was held or queued with the same record as one whose launch it cut off. Of
     * these two the second has a log: it is created with the process, and a job that only waited gets one, a copy of the
     * log of the preparation that failed, after the record of its own end and never before.
     */
    private static boolean hasBegun(JobRecordStore store, JobRecord job) {
        return job.signal() == null || job.pid() != null || job.spawnedAt() != null
                || Files.exists(store.logPath(job.jobId()));
    }

    private static Optional<Step.Setup> script(ProjectEnrolment enrolment) {
        return enrolment.projectScripts().entrySet().stream()
                .filter(entry -> entry.getValue().binding().workerKind() == WorkerKind.TREE_SETUP).findFirst()
                .map(entry -> new Step.Setup(entry.getKey(), entry.getValue()));
    }

    private List<Need> install(ProjectEnrolment enrolment, Path tree, BuildSystem buildSystem) {
        if (!pipeline.prepares(enrolment, buildSystem)
                || buildSystem == BuildSystem.NPM && !(OtherPackageManager.inspect(tree) instanceof Inspection.Npm)) {
            return List.of();
        }
        return TreePreparation.needOf(tree, buildSystem).stream().toList();
    }

    private List<Need> ownNeeds(ProjectEnrolment enrolment, Path root, Path tree, BuildSystem buildSystem) {
        return isOperators(root, tree) ? lacking(enrolment, tree, buildSystem) : install(enrolment, tree, buildSystem);
    }

    /**
     * What a build needs in a tree of the operator. {@code npm ci} deletes {@code node_modules}, and with it what the
     * operator linked there by hand, so it runs only where the installation does not fit the lockfile.
     */
    private List<Need> lacking(ProjectEnrolment enrolment, Path tree, BuildSystem buildSystem) {
        var needs = install(enrolment, tree, buildSystem);
        if (buildSystem != BuildSystem.NPM || needs.isEmpty()) {
            return needs;
        }
        var differences = InstalledPackages.differences(tree);
        if (differences.isEmpty()) {
            return List.of();
        }
        LOGGER.debug("The installation in %s does not fit its lockfile: %s", tree, differences);
        return needs.stream().map(need -> need.toBuilder().lack(differences).build()).toList();
    }

    /** @return whether the project enrolled what runs the build system: a descriptor alone is no build of the project */
    private static boolean hasTool(ProjectEnrolment enrolment, BuildSystem buildSystem) {
        return wrapper(buildSystem)
                .map(name -> enrolment.wrappers().stream().anyMatch(wrapper -> wrapper.name() == name))
                .orElseGet(() -> enrolment.hostTools().stream().anyMatch(tool -> tool.name() == HostToolName.NPM));
    }

    private static Optional<WrapperName> wrapper(BuildSystem buildSystem) {
        return Arrays.stream(WrapperName.values()).filter(name -> ArgumentCheck.buildSystem(name) == buildSystem)
                .findFirst();
    }

    /** @return the build job that installs what a build system needs in a tree */
    static JobRequest.Target installation(BuildSystem buildSystem) {
        return wrapper(buildSystem)
                .<JobRequest.Target>map(name -> new JobRequest.WrapperBuild(name, TreePreparation.VERB, null))
                .orElseGet(() -> new JobRequest.HostToolBuild(TreePreparation.VERB, null));
    }
}
