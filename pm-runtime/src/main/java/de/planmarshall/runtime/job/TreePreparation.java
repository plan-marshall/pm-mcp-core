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
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.BuildSystem;

/**
 * Which working trees have the dependencies their build system keeps inside them (PM-EXEC-4). A new worktree holds only
 * what git tracks, so npm finds no {@code node_modules} there: before the first build of such a build system in a tree,
 * and again once the descriptor or the lockfile changed, the runner runs the verb {@value #VERB} as a job of its own.
 * <p>
 * What a tree was prepared for is held in memory, so a start of the runtime prepares each tree once more. A tree that
 * was removed and created again at the same path is another tree.
 * <p>
 * The runner calls every method that decides or ends a run while it holds its admission lock, so a job is never queued
 * behind a run that has ended already. None of them reads a file; {@link #forgetGoneTrees()} does and is called without
 * that lock.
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

    private final Map<Package, Contents> prepared = new HashMap<>();
    private final Map<Package, Run> active = new HashMap<>();
    private final Map<JobId, Run> byJob = new HashMap<>();

    /** The package at the root of a tree. */
    private record Package(Path tree, BuildSystem buildSystem) {
    }

    /** What a preparation installed from: the tree itself and its descriptor and lockfiles. */
    private record Contents(String tree, List<FileDigest.Result> inputs) {
    }

    /**
     * What a build needs before it starts.
     *
     * @param tree        the canonical root of its working tree
     * @param buildSystem its build system
     * @param contents    the tree and its files as they are now
     */
    record Need(Path tree, BuildSystem buildSystem, Contents contents) {

        private Package key() {
            return new Package(tree, buildSystem);
        }

        /** @return the budget key of the job that prepares the tree */
        String budgetKey() {
            return buildSystem.wireName() + ":" + VERB;
        }
    }

    /** One run of the verb, which the jobs that need it wait for. */
    static final class Run {

        private final Need need;
        private final AtomicReference<@Nullable JobRecord> ended = new AtomicReference<>();
        private final AtomicReference<@Nullable String> refusal = new AtomicReference<>();

        private Run(Need need) {
            this.need = need;
        }

        Need need() {
            return need;
        }

        /** @return the settled record of a run that did not succeed */
        Optional<JobRecord> failure() {
            return Optional.ofNullable(ended.get()).filter(job -> job.fate() != Fate.SUCCEEDED);
        }

        /** @return whether the run succeeded in the tree the need names and for its build system */
        boolean prepared(Need asked) {
            return Optional.ofNullable(ended.get()).filter(job -> job.fate() == Fate.SUCCEEDED).isPresent()
                    && need.key().equals(asked.key()) && need.contents().tree().equals(asked.contents().tree());
        }

        /** @return why the run was refused before it had a process */
        Optional<String> refusal() {
            return Optional.ofNullable(refusal.get());
        }
    }

    /**
     * That a build waits.
     *
     * @param run   the run it waits for
     * @param due   whether the build needs that run itself; another build only stays out of its way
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
                : identityOf(tree).map(identity -> new Need(tree, buildSystem, new Contents(identity, inputs)));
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
        try {
            var attributes = Files.readAttributes(tree, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            var link = tree.resolve(GitMetadataPaths.GIT);
            var created = Files.isRegularFile(link, LinkOption.NOFOLLOW_LINKS)
                    ? Optional.of(createdAt(attributes.creationTime(),
                    Files.getLastModifiedTime(link, LinkOption.NOFOLLOW_LINKS)))
                    : recordedCreation(attributes.creationTime(), attributes.lastModifiedTime())
                    .or(() -> repositoryCreation(link));
            return Optional.of(attributes.fileKey() + "@" + created.map(Instant::toString).orElse("unknown"));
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
        try {
            return Optional.of(Files.getLastModifiedTime(repository.resolve("description"), LinkOption.NOFOLLOW_LINKS)
                    .toInstant());
        } catch (NoSuchFileException _) {
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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
     * Decides whether a build of a tree starts now.
     *
     * @param tree the canonical root of its working tree
     * @param need what the build needs; {@code null} for a build system without the verb
     * @return what it waits for; empty when it starts
     */
    synchronized Optional<Wait> before(Path tree, @Nullable Need need) {
        if (need != null) {
            var run = active.get(need.key());
            if (run != null) {
                return Optional.of(new Wait(run, true, false));
            }
            if (!need.contents().equals(prepared.get(need.key()))) {
                var fresh = new Run(need);
                active.put(need.key(), fresh);
                return Optional.of(new Wait(fresh, true, true));
            }
        }
        return active.values().stream().filter(run -> run.need().tree().equals(tree)).findFirst()
                .map(run -> new Wait(run, false, false));
    }

    /** Forgets the trees that are gone. It reads the disks, so it holds no lock while it does. */
    void forgetGoneTrees() {
        List<Package> known;
        synchronized (this) {
            known = List.copyOf(prepared.keySet());
        }
        var gone = known.stream().filter(entry -> !Files.isDirectory(entry.tree(), LinkOption.NOFOLLOW_LINKS)).toList();
        synchronized (this) {
            gone.forEach(prepared::remove);
        }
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
        if (run == null || !active.remove(run.need().key(), run)) {
            return;
        }
        if (job.fate() == Fate.SUCCEEDED) {
            prepared.put(run.need().key(), run.need().contents());
            run.ended.set(job);
        } else if (!abandoned && !(job.fate() == Fate.KILLED && job.spawnedAt() == null)) {
            run.ended.set(job);
        }
    }

    /** Ends a run whose job was refused. */
    synchronized void refused(Run run, String reason) {
        if (active.remove(run.need().key(), run)) {
            run.refusal.set(reason);
        }
    }

    /** Gives up the run of a job whose fate could not be recorded. */
    synchronized void abandon(JobId jobId) {
        var run = byJob.get(jobId);
        if (run != null) {
            abandon(run);
        }
    }

    /** Gives up a run that has no settled job; the jobs that wait for it get a new one. */
    synchronized void abandon(Run run) {
        byJob.values().remove(run);
        active.remove(run.need().key(), run);
    }
}
