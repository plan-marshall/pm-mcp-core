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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;
import de.planmarshall.core.store.ProjectEnrolment.ProjectScript;

/**
 * What is done in a working tree before a job starts there (PM-EXEC-4). A new worktree holds only what git tracks, so
 * npm finds no {@code node_modules} there: before the first build of such a build system in a tree, and again once the
 * descriptor or the lockfile changed, the runner runs the verb {@value #VERB} as a job of its own. The project script
 * that sets a new tree up follows, and a tree it failed in is created anew ({@link Step}). In a tree of the operator the
 * verb runs only for an installation that does not fit ({@link InstalledPackages}).
 * <p>
 * What a tree was prepared for is held in memory, so a start of the runtime prepares each worktree of the product once
 * more. A tree that was removed and created again at the same path is another tree.
 * <p>
 * The runner calls every method that decides or ends a run while it holds its admission lock, so a job is never queued
 * behind a run that has ended already. None of them reads a file; {@link #forgetGoneTrees()} and {@link #compare(JobId)}
 * do and are called without that lock.
 *
 * @since 0.1
 */
final class TreePreparation {

    /** The verb that installs the dependencies of a tree. The runtime alone runs it. */
    static final String VERB = "prepare";

    /** The files a lockfile install of npm reads its versions from. */
    private static final List<String> NPM_LOCKFILES = List.of("package-lock.json", "npm-shrinkwrap.json");

    private static final Argv NPM_LOCKED = Argv.of("ci");
    private static final Argv NPM_UNLOCKED = Argv.of("install", "--no-package-lock");

    /** What the link file of a linked worktree begins with. */
    private static final String GITDIR = "gitdir:";

    private final TreeSetup setup;
    private final Map<Place, Need> prepared = new HashMap<>();
    private final Map<Place, Run> active = new HashMap<>();
    private final Map<JobId, Run> byJob = new HashMap<>();
    private final Map<Path, Run> failedForWorker = new HashMap<>();
    private long renewals;

    /** One thing that is done in a tree. */
    sealed interface Step {

        /** The dependencies of a build system are installed; the job has the verb {@value TreePreparation#VERB}. */
        record Install(BuildSystem buildSystem) implements Step {

            /** @return the budget key of the job */
            String budgetKey() {
                return buildSystem.wireName() + ":" + VERB;
            }
        }

        /** The project script that sets a new tree up runs. */
        record Setup(String scriptId, ProjectScript script) implements Step {

            /** @return the budget key of the job */
            String budgetKey() {
                return "project_script:" + scriptId;
            }
        }

        /** The tree is removed and created again; no job does it. */
        record Renewal() implements Step {
        }
    }

    /** A step in a tree. */
    private record Place(Path tree, Step step) {
    }

    /**
     * What a job needs before it starts.
     *
     * @param tree     the canonical root of its working tree
     * @param step     what is done there
     * @param identity the tree as it is now
     * @param inputs   the files by which the step is due again
     * @param lack     everything by which an installation in a tree of the operator does not fit, by which it is due
     *                 again as well; {@code null} for every other need
     */
    @Builder(toBuilder = true)
    record Need(Path tree, Step step, String identity, List<FileDigest.Result> inputs, @Nullable Set<String> lack) {

        Need(Path tree, Step step, String identity, List<FileDigest.Result> inputs) {
            this(tree, step, identity, inputs, null);
        }

        private Place place() {
            return new Place(tree, step);
        }

        /**
         * @param done a need that was met before
         * @return whether nothing is to be done for this one: it is the same, and what it lacks was lacking after that as
         *         well
         */
        private boolean isMetBy(Need done) {
            var left = done.lack();
            return toBuilder().lack(left).build().equals(done)
                    && (lack == null || left != null && left.containsAll(lack));
        }
    }

    /** @param setup the state of the trees a project script sets up */
    TreePreparation(TreeSetup setup) {
        this.setup = Objects.requireNonNull(setup, "setup");
    }

    /** One run of a step, which the jobs that need it wait for. */
    static final class Run {

        private final Need need;
        private final CompletableFuture<Boolean> over = new CompletableFuture<>();
        private final AtomicReference<@Nullable JobRecord> ended = new AtomicReference<>();
        private final AtomicReference<@Nullable String> refusal = new AtomicReference<>();
        private final AtomicBoolean forWorker = new AtomicBoolean();
        private final AtomicReference<Set<String>> left = new AtomicReference<>(Set.of());

        private Run(Need need) {
            this.need = need;
        }

        Need need() {
            return need;
        }

        /** @return the need that counts as met now: what the installation could not change is not asked for again */
        private Need met() {
            return need.lack() == null ? need : need.toBuilder().lack(left.get()).build();
        }

        /** @return the settled record of a run that did not succeed */
        Optional<JobRecord> failure() {
            return Optional.ofNullable(ended.get()).filter(job -> job.fate() != Fate.SUCCEEDED);
        }

        /** @return whether the run succeeded with the step the need names, in the same tree */
        boolean prepared(Need asked) {
            return Optional.ofNullable(ended.get()).filter(job -> job.fate() == Fate.SUCCEEDED).isPresent()
                    && need.place().equals(asked.place()) && need.identity().equals(asked.identity());
        }

        /** @return completes when the run has ended, however it did */
        CompletableFuture<Boolean> over() {
            return over;
        }

        /** @return why the run was refused before it had a process */
        Optional<String> refusal() {
            return Optional.ofNullable(refusal.get());
        }
    }

    /**
     * That a job waits.
     *
     * @param run   the run it waits for
     * @param due   whether the job needs that run itself; another one only stays out of its way
     * @param fresh whether the run is new and the caller starts it
     */
    record Wait(Run run, boolean due, boolean fresh) {
    }

    /**
     * @param tree        the canonical root of a working tree
     * @param buildSystem the build system of a job in it
     * @return what the job needs; empty for a tree without a descriptor of the build system at its root
     * @throws UncheckedIOException if the tree or one of the files cannot be read
     */
    static Optional<Need> needOf(Path tree, BuildSystem buildSystem) {
        var inputs = inputsOf(buildSystem).stream()
                .map(name -> FileDigest.of(tree, name)).toList();
        return inputs.stream().allMatch(FileDigest.Absent.class::isInstance) ? Optional.empty()
                : identityOf(tree).map(identity -> new Need(tree, new Step.Install(buildSystem), identity, inputs));
    }

    /** @return the descriptors and lockfiles at the root of a tree by which a preparation is due again */
    private static List<String> inputsOf(BuildSystem buildSystem) {
        return switch (buildSystem) {
            case MAVEN -> List.of("pom.xml");
            case GRADLE -> List.of("settings.gradle", "settings.gradle.kts", "build.gradle", "build.gradle.kts",
                    "gradle.lockfile");
            case NPM -> Stream.concat(Stream.of("package.json"), NPM_LOCKFILES.stream()).toList();
            case PYPROJECT -> List.of("pyproject.toml", "pw.lock");
        };
    }

    /**
     * @param tree the root of a working tree
     * @return what tells the tree from another one that had or will have the same path; empty when there is none
     * @throws UncheckedIOException if the tree cannot be read
     */
    static Optional<String> identityOf(Path tree) {
        return attributesOf(tree).map(attributes -> attributes.fileKey() + "@" + addedAt(tree)
                .or(() -> recordedCreation(attributes.creationTime(), attributes.lastModifiedTime()))
                .or(() -> repositoryCreation(tree.resolve(GitMetadataPaths.GIT)))
                .map(Instant::toString).orElse("unknown"));
    }

    /**
     * @param tree the root of a working tree
     * @return when git added the linked worktree; empty for a directory that is none
     * @throws UncheckedIOException if the tree cannot be read
     */
    static Optional<Instant> addedAt(Path tree) {
        var link = attributesOf(tree.resolve(GitMetadataPaths.GIT)).filter(BasicFileAttributes::isRegularFile);
        return attributesOf(tree).flatMap(directory -> link.map(file ->
                createdAt(directory.creationTime(), file.lastModifiedTime())));
    }

    /**
     * @param tree the directory of a linked working tree
     * @return whether it is no complete one: it has no link file, or an empty one, or git has not finished adding it and
     *         holds it locked with the reason {@code initializing} until its files are there
     */
    static boolean isIncomplete(Path tree) {
        var link = content(tree.resolve(GitMetadataPaths.GIT)).filter(text -> text.startsWith(GITDIR));
        return link.isEmpty() || content(tree.resolve(link.get().substring(GITDIR.length()).strip()).resolve("locked"))
                .filter("initializing"::equals).isPresent();
    }

    /**
     * Whether a directory below {@code .git/worktrees/} is the one of a tree that is not complete. Git names it like the
     * tree and appends a number when that name is taken. An entry that is gone, or that does not say yet whose it is,
     * counts by its name; every other one by the link file it names.
     *
     * @param entry the directory, which need not exist
     * @param tree  the root of the tree
     * @return whether it belongs to the tree
     */
    static boolean isEntryOf(Path entry, Path tree) {
        var number = entry.getFileName().toString();
        var name = tree.getFileName().toString();
        if (!number.startsWith(name) || !number.substring(name.length()).chars().allMatch(Character::isDigit)) {
            return false;
        }
        return content(entry.resolve("gitdir")).filter(link -> !link.isEmpty())
                .map(link -> entry.resolve(link).normalize().equals(tree.resolve(GitMetadataPaths.GIT))).orElse(true);
    }

    private static Optional<String> content(Path file) {
        return attributesOf(file).filter(BasicFileAttributes::isRegularFile)
                .flatMap(_ -> GitMetadataDigest.openNoFollow(file, GitMetadataDigest.MAX_INPUT_BYTES))
                .map(bytes -> new String(bytes, StandardCharsets.UTF_8).strip());
    }

    private static Optional<BasicFileAttributes> attributesOf(Path path) {
        try {
            return Optional.of(Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS));
        } catch (NoSuchFileException _) {
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * When a linked worktree was created. A file system that records no creation time reports the last change of the
     * directory in its place, which moves with every file added at its root; git writes the link file once, when it adds
     * the worktree. The earlier of the two therefore never moves.
     *
     * @param directory the creation time of the directory as the file system reports it
     * @param link      the last change of the {@code .git} file
     * @return the instant the worktree was created
     */
    static Instant createdAt(FileTime directory, FileTime link) {
        return directory.compareTo(link) < 0 ? directory.toInstant() : link.toInstant();
    }

    /**
     * When the repository of a checkout was created, for a file system that records no creation time of the directory.
     * Git writes the file {@code description} once, when it creates the repository, and never again.
     *
     * @param repository the {@code .git} directory
     * @return the last change of that file; empty for a repository without one
     */
    private static Optional<Instant> repositoryCreation(Path repository) {
        return attributesOf(repository.resolve("description")).map(file -> file.lastModifiedTime().toInstant());
    }

    /**
     * When a checkout was created. It has no link file, so a file system that reports the last change in the place of
     * the creation tells nothing.
     *
     * @param created the creation time of the directory as the file system reports it
     * @param changed the last change of the directory
     * @return the instant the directory was created; empty when the file system records none
     */
    static Optional<Instant> recordedCreation(FileTime created, FileTime changed) {
        return created.equals(changed) ? Optional.empty() : Optional.of(created.toInstant());
    }

    /**
     * The default templates of a preparation in a tree. A lockfile install of npm refuses a package without a lockfile;
     * such a package is installed from its descriptor, and no lockfile is written. A template the operator set for the
     * machine stays as it is.
     *
     * @param defaults the default templates of the pipeline
     * @param tree     the root of the tree
     * @return the default templates of a job that prepares the tree
     */
    static DefaultTemplates templates(DefaultTemplates defaults, Path tree) {
        return (buildSystem, verb) -> defaults.template(buildSystem, verb)
                .map(found -> buildSystem == BuildSystem.NPM && found.source() == JobRecord.TemplateSource.RELEASE
                        && NPM_LOCKED.equals(found.template()) && !hasLockfile(tree)
                        ? new DefaultTemplates.DefaultTemplate(NPM_UNLOCKED, found.source()) : found);
    }

    private static boolean hasLockfile(Path tree) {
        return NPM_LOCKFILES.stream().anyMatch(name -> FileDigest.of(tree, name) instanceof FileDigest.Regular);
    }

    /**
     * Decides whether a job of a tree starts now. The steps are done one after another, in the order of the needs.
     *
     * @param tree  the canonical root of its working tree
     * @param needs what the job needs, in the order it is done
     * @return what it waits for; empty when it starts
     */
    synchronized Optional<Wait> before(Path tree, List<Need> needs) {
        var next = needs.stream().filter(need -> !isDone(need, needs)).findFirst();
        var due = next.map(need -> active.get(need.place()));
        if (due.isPresent()) {
            return due.map(run -> new Wait(run, true, false));
        }
        // one step at a time: another one that runs in the tree is waited for first
        var other = active.values().stream().filter(run -> run.need().tree().equals(tree)).findFirst();
        if (other.isPresent() || next.isEmpty()) {
            return other.map(run -> new Wait(run, false, false));
        }
        var fresh = new Run(next.get());
        active.put(next.get().place(), fresh);
        return Optional.of(new Wait(fresh, true, true));
    }

    /**
     * While a new tree is set up, an installation is done once: one that rewrites its own descriptor or lockfile would
     * otherwise be due again before the script, without end.
     */
    private boolean isDone(Need need, List<Need> needs) {
        var done = prepared.get(need.place());
        return done != null && (need.isMetBy(done) || done.identity().equals(need.identity())
                && needs.getLast().step() instanceof Step.Setup);
    }

    /**
     * Decides whether a worker starts now. No record of the worker waits for a run, so the run keeps in mind that a worker
     * needs it: when it fails, the next start of a worker in the tree learns it ({@link #failureForWorker(Path)}).
     */
    synchronized Optional<Wait> beforeWorker(Path tree, List<Need> needs) {
        var wait = before(tree, needs);
        wait.filter(Wait::due).ifPresent(due -> due.run().forWorker.set(true));
        return wait;
    }

    /**
     * @return the run that failed since a worker asked for it; it is answered once, so the start after it tries again.
     *         A failure in a tree that was created anew since says nothing about the one that is there now.
     */
    Optional<Run> failureForWorker(Path tree) {
        Optional<Run> failed;
        synchronized (this) {
            failed = Optional.ofNullable(failedForWorker.remove(tree));
        }
        return failed.filter(run -> run.need().step() instanceof Step.Renewal
                || identityOf(tree).filter(run.need().identity()::equals).isPresent());
    }

    /** @return whether a step is done in the tree at this moment, or waits for its turn there */
    synchronized boolean isActiveIn(Path tree) {
        return active.keySet().stream().anyMatch(place -> place.tree().equals(tree));
    }

    /** @return the tree a job installs dependencies in */
    synchronized Optional<Need> installedBy(JobId jobId) {
        return Optional.ofNullable(byJob.get(jobId)).map(Run::need).filter(need -> need.step() instanceof Step.Install);
    }

    /**
     * Notes what an installation in a tree of the operator did not change. It reads the tree, so it is asked before the
     * end of the run is noted under the admission lock.
     *
     * @param jobId the job that installed
     */
    void compare(JobId jobId) {
        Optional<Run> ended;
        synchronized (this) {
            ended = Optional.ofNullable(byJob.get(jobId)).filter(run -> run.need().lack() != null);
        }
        ended.ifPresent(run -> run.left.set(InstalledPackages.differences(run.need().tree())));
    }

    /** @return whether nobody else may work in the tree: it is created anew, or its script runs there */
    synchronized boolean isTaken(Path tree) {
        return active.keySet().stream().anyMatch(place -> place.tree().equals(tree)
                && !(place.step() instanceof Step.Install));
    }

    /** @return the trees that are being created anew */
    synchronized Set<Path> renewing() {
        return active.keySet().stream().filter(place -> place.step() instanceof Step.Renewal).map(Place::tree)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** @return the renewal of the tree around a directory; for a relative one, which may lie in any tree, any renewal */
    synchronized Optional<Run> renewalAround(Path directory) {
        return active.values().stream().filter(run -> run.need().step() instanceof Step.Renewal
                && (!directory.isAbsolute() || directory.startsWith(run.need().tree()))).findFirst();
    }

    /** @return how many renewals have ended, so that a caller sees whether one did in the meantime */
    synchronized long renewals() {
        return renewals;
    }

    /**
     * @return whether an installation that was made in the tree does not count any more ({@link #forgetInstallations}),
     *         for a job that waited for it either
     */
    synchronized boolean isForgotten(Need need) {
        return need.step() instanceof Step.Install && !prepared.containsKey(need.place());
    }

    /** The tree is at another commit, so what was installed there says nothing about its lockfile any more. */
    synchronized void forgetInstallations(Path tree) {
        prepared.keySet().removeIf(place -> place.tree().equals(tree) && place.step() instanceof Step.Install);
    }

    /** Forgets the trees that are gone. It reads the disks, so it holds no lock while it does. */
    void forgetGoneTrees() {
        List<Place> known;
        synchronized (this) {
            known = List.copyOf(prepared.keySet());
        }
        var places = known.stream().filter(place -> isGone(place.tree())).toList();
        synchronized (this) {
            places.forEach(prepared::remove);
            places.stream().map(Place::tree).forEach(failedForWorker::remove);
        }
        setup.trees().forEach((tree, identity) -> {
            if (isGone(tree)) {
                setup.forget(tree, identity);
            }
        });
    }

    private static boolean isGone(Path tree) {
        return !Files.isDirectory(tree, LinkOption.NOFOLLOW_LINKS);
    }

    /** Names the job that carries out a run. */
    synchronized void bind(Run run, JobId jobId) {
        byJob.put(jobId, run);
    }

    /** @return whether the job prepares a tree and has not ended */
    synchronized boolean prepares(JobId jobId) {
        return byJob.containsKey(jobId);
    }

    /**
     * Ends the run of a settled job.
     *
     * @param job       the settled record
     * @param abandoned whether the run ended for a reason that says nothing about the tree, as a drain does; the jobs
     *                  that wait for it then get a new run, and so they do when the drain ended it before it had a process
     */
    synchronized void settled(JobRecord job, boolean abandoned) {
        var run = byJob.remove(job.jobId());
        if (run == null || !active.remove(run.need().place(), run)) {
            return;
        }
        var succeeded = job.fate() == Fate.SUCCEEDED;
        if (succeeded) {
            prepared.put(run.need().place(), run.met());
            failedForWorker.remove(run.need().tree());
        }
        if (run.need().step() instanceof Step.Setup) {
            if (succeeded) {
                setup.succeeded(run.need().tree(), run.need().identity());
            } else if (TreeSetup.hadProcess(job)) {
                setup.failed(run.need().tree(), run.need().identity());
            }
        }
        if (succeeded || !abandoned && !(job.fate() == Fate.KILLED && job.spawnedAt() == null)
                && !isLeftAlone(run.need(), job)) {
            if (job.fate() == Fate.REFUSED) {
                run.refusal.set(job.refusalReason());
            } else {
                run.ended.set(job);
            }
        }
        over(run);
    }

    /** Whether a script was not started because somebody has begun to work in the tree: that is no failure of it. */
    private boolean isLeftAlone(Need need, JobRecord job) {
        return need.step() instanceof Step.Setup && !TreeSetup.hadProcess(job)
                && !setup.isDue(need.tree(), need.identity());
    }

    /** Ends a run that was refused: its job, or the renewal of the tree. */
    synchronized void refused(Run run, String reason) {
        if (active.remove(run.need().place(), run)) {
            run.refusal.set(reason);
            finished(run);
        }
    }

    /** Gives up the run of a job whose fate could not be recorded; a script may have run in its tree. */
    synchronized void abandon(JobId jobId) {
        var run = byJob.get(jobId);
        if (run != null) {
            if (run.need().step() instanceof Step.Setup) {
                setup.failed(run.need().tree(), run.need().identity());
            }
            abandon(run);
        }
    }

    /**
     * Gives up a run that has no settled job; the jobs that wait for it get a new one. A renewal ends so as well, because
     * the tree is another one afterwards and the jobs are examined again.
     */
    synchronized void abandon(Run run) {
        byJob.values().remove(run);
        if (active.remove(run.need().place(), run)) {
            finished(run);
        }
    }

    private void finished(Run run) {
        if (run.need().step() instanceof Step.Renewal) {
            renewals++;
        }
        over(run);
    }

    private void over(Run run) {
        if (run.forWorker.get() && (run.failure().isPresent() || run.refusal().isPresent())) {
            failedForWorker.put(run.need().tree(), run);
        }
        run.over.complete(true);
    }
}
