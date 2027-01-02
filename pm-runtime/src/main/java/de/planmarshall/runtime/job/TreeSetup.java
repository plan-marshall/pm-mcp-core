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
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.TreeRenewalPort.Span;
import de.planmarshall.core.spi.TreeStatusPort;
import de.planmarshall.core.spi.TreeStatusPort.TreeStatus;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * Whether the project script that sets a new tree up is due in a tree (PM-EXEC-4). It runs in a tree nobody has worked
 * in: once a build or a worker had a process there, the script is never due, because after a failure the tree is removed
 * and created again.
 * <p>
 * The job records say what happened in a tree, so a start of the runtime repeats nothing. What was read or has happened
 * since is held in memory by the path and the identity of the tree; a tree created anew at the same path is another one.
 * The runner changes the state while it holds its admission lock.
 *
 * @since 0.1
 */
final class TreeSetup {

    private static final CuiLogger LOGGER = new CuiLogger(TreeSetup.class);

    /** The commit of the tree is from before the script, so there is none to run. */
    private static final String NO_SCRIPT = "its commit has no file at the enrolled path '%s', so it is used as it is";

    private static final String DIFFERS = "the tree already differs from its commit";

    /** Where the setup of a tree stands. */
    enum State {
        /** It is set up, or somebody worked in it: the script does not run there. */
        SETTLED,
        /** Nobody worked in it and no script ran there. */
        DUE,
        /** The script failed or was interrupted there: the tree is created anew before the next attempt. */
        RENEW
    }

    /**
     * What is known of a tree.
     *
     * @param identity which tree it is
     * @param state    where its setup stands
     * @param left     what git reported of it when nothing or the last installation had run there; {@code null} unless
     *                 the script is due
     */
    private record Known(String identity, State state, @Nullable TreeStatus left) {
    }

    /**
     * What the job records say of the past.
     *
     * @param jobs   the records that can be read
     * @param unread when the last record was written that cannot be read; {@code null} when every one can
     */
    record History(List<JobRecord> jobs, @Nullable Instant unread) {

        /** @return whether a record that cannot be read was written since; it may be of somebody's work */
        boolean hidesWorkSince(Instant instant) {
            return unread != null && !unread.isBefore(instant.truncatedTo(ChronoUnit.MILLIS));
        }
    }

    private final Map<Path, Known> trees = new HashMap<>();

    /** @return the state of the tree as far as it is known */
    synchronized Optional<State> known(Path tree, String identity) {
        return entry(tree, identity).map(Known::state);
    }

    /**
     * Reads the state of a tree from the job records of its project and, where the script is due, from git: a tree that
     * is not at its commit is somebody's work. So is one that is older than a record nobody can read, because that
     * record may be of a build or a worker there. A tree whose commit does not have the script has none to run and is used
     * as it is; one with another version of it is due, and the run is refused by the digest.
     *
     * @param tree     the root of a linked working tree
     * @param identity its identity
     * @param born     when it was created
     * @param history  the job records of the project
     * @param status   reads the tree
     * @param script   the enrolled path of the script, relative to the root of the tree
     * @return the state, which is known from now on
     * @throws IOException if git cannot report the tree, or if the script failed there and a record that cannot be read
     *                     may be of somebody's work after it
     */
    State read(Path tree, String identity, Instant born, History history, TreeStatusPort status, String script)
            throws IOException {
        var hidden = history.hidesWorkSince(born);
        var found = decide(tree, born, history);
        if (found != State.DUE) {
            return learn(tree, new Known(identity, found, null));
        }
        var left = status.read(tree);
        if (!hidden && left.atCommit() && hasScript(tree, script)) {
            return learn(tree, new Known(identity, State.DUE, left));
        }
        LOGGER.warn(WARN.TREE_NOT_SET_UP, tree, whyNot(hidden, left, script));
        return learn(tree, new Known(identity, State.SETTLED, null));
    }

    /** Asked of a tree at its commit: git reports every tracked file as unchanged, so a missing one is not in the commit. */
    private static boolean hasScript(Path tree, String script) {
        return Files.exists(tree.resolve(script), LinkOption.NOFOLLOW_LINKS);
    }

    private static String whyNot(boolean hidden, TreeStatus left, String script) {
        if (hidden) {
            return "a job record written since it was created cannot be read";
        }
        return left.atCommit() ? NO_SCRIPT.formatted(script) : DIFFERS;
    }

    /**
     * Reads the state of a tree of a project that enrolled no script. It had one when a run of it failed there: what
     * that run left is no tree to work in. In every other tree the job that asks begins its work.
     *
     * @param tree     the root of a linked working tree
     * @param identity its identity
     * @param born     when it was created
     * @param history  the job records of the project
     * @return {@link State#RENEW} or {@link State#SETTLED}, which is known from now on
     * @throws IOException as {@link #read}
     */
    State readWithoutScript(Path tree, String identity, Instant born, History history) throws IOException {
        var found = decide(tree, born, history);
        return learn(tree, new Known(identity, found == State.RENEW ? State.RENEW : State.SETTLED, null));
    }

    private static State decide(Path tree, Instant born, History history) throws IOException {
        var found = decide(history.jobs().stream().filter(job -> tree.toString().equals(job.tree())
                && !beganAt(job).isBefore(born.truncatedTo(ChronoUnit.MILLIS))).toList());
        if (found == State.RENEW && history.hidesWorkSince(born)) {
            throw new IOException("its setup failed, and a job record written since cannot be read");
        }
        return found;
    }

    /** A held job may have been asked for long before its process was started. */
    private static Instant beganAt(JobRecord job) {
        var spawnedAt = job.spawnedAt();
        return spawnedAt == null ? job.createdAt() : spawnedAt;
    }

    /**
     * Reads a tree again in which the script is due: a job before it may have waited or failed, and somebody may have
     * begun to work there in the meantime. Such a tree is left alone from now on. One that is at another commit and holds
     * nothing else took the present base, or was switched: it is as new as before, so the script stays due there when
     * that commit has it.
     *
     * @param tree     the root of a linked working tree
     * @param identity its identity
     * @param script   the enrolled path of the script, relative to the root of the tree
     * @param status   reads the tree
     * @param busy     whether an installation changes the tree at this moment, so that a difference says nothing
     * @param moved    told that the tree is at another commit before anybody can read that from here
     * @return whether the script is still due
     * @throws IOException if git cannot report the tree
     */
    boolean isStillDue(Path tree, String identity, String script, TreeStatusPort status, Predicate<Path> busy,
            Runnable moved) throws IOException {
        var before = entry(tree, identity).filter(entry -> entry.state() == State.DUE);
        if (before.isEmpty()) {
            return false;
        }
        if (busy.test(tree)) {
            return true;
        }
        var left = status.read(tree);
        if (left.equals(before.get().left()) || busy.test(tree)) {
            return true;
        }
        var atAnotherCommit = left.atCommit() && hasScript(tree, script);
        if (atAnotherCommit) {
            // not under the lock, which others take while they hold their own
            moved.run();
        }
        synchronized (this) {
            if (trees.get(tree) == before.get()) {
                if (atAnotherCommit) {
                    trees.put(tree, new Known(identity, State.DUE, left));
                } else {
                    leaveAlone(tree, identity, whyNot(false, left, script));
                }
            }
            return isDue(tree, identity);
        }
    }

    /** Somebody works in a tree in which the script is due: it does not run there any more. */
    synchronized void leaveAlone(Path tree, String identity) {
        leaveAlone(tree, identity, DIFFERS);
    }

    private synchronized void leaveAlone(Path tree, String identity, String why) {
        if (isDue(tree, identity)) {
            LOGGER.warn(WARN.TREE_NOT_SET_UP, tree, why);
            worked(tree);
        }
    }

    /** @return whether the script is due in the tree, as far as is known */
    synchronized boolean isDue(Path tree, String identity) {
        return known(tree, identity).filter(State.DUE::equals).isPresent();
    }

    /** @return whether the script is due in the tree that was last read at the path */
    synchronized boolean isDue(Path tree) {
        var entry = trees.get(tree);
        return entry != null && entry.state() == State.DUE;
    }

    /** An installation ended in a tree in which the script is due: what it left there is nobody's work. */
    synchronized void installed(Path tree, String identity, TreeStatus left) {
        if (isDue(tree, identity)) {
            trees.put(tree, new Known(identity, State.DUE, left));
        }
    }

    /** @return what git has to report of the tree when the script starts; empty when it is not due there */
    synchronized Optional<TreeStatus> left(Path tree, String identity) {
        return entry(tree, identity).map(Known::left);
    }

    private synchronized Optional<Known> entry(Path tree, String identity) {
        return Optional.ofNullable(trees.get(tree)).filter(entry -> entry.identity().equals(identity));
    }

    /** Somebody changed the state while it was read: what happened wins over what was read. */
    private synchronized State learn(Path tree, Known read) {
        return known(tree, read.identity()).orElseGet(() -> {
            trees.put(tree, read);
            return read.state();
        });
    }

    /**
     * The run of the script after which a tree has to be created anew: the last thing that ran at the path, when it did
     * not succeed. It answers for a tree that cannot be told by its identity, because its renewal stopped halfway.
     *
     * @param tree the path of a linked working tree
     * @param jobs the job records of the project
     * @return the record of the run; empty when the tree awaits no renewal
     */
    static Optional<JobRecord> failedSetup(Path tree, List<JobRecord> jobs) {
        return jobs.stream().filter(job -> tree.toString().equals(job.tree()))
                .filter(job -> worked(job) || setsUp(job) && hadProcess(job))
                .max(Comparator.comparing(TreeSetup::beganAt))
                .filter(last -> setsUp(last) && last.fate() != Fate.SUCCEEDED);
    }

    /**
     * When the installations and the script ran whose files go with a tree that is created anew.
     *
     * @param tree the path of a linked working tree
     * @param born when it was created
     * @param jobs the job records of the project
     * @return the span of each of them in the order they ran, the script last; empty when the tree awaits no renewal or a
     *         record does not have its times, as that of a launch a stop of the runtime cut off
     */
    static List<Span> writtenIn(Path tree, Instant born, List<JobRecord> jobs) {
        if (failedSetup(tree, jobs).isEmpty()) {
            return List.of();
        }
        var ran = jobs.stream().filter(job -> tree.toString().equals(job.tree()) && hadProcess(job)
                && !beganAt(job).isBefore(born.truncatedTo(ChronoUnit.MILLIS))).toList();
        var spans = ran.stream().flatMap(job -> spanOf(job).stream()).sorted(Comparator.comparing(Span::until)).toList();
        return spans.size() == ran.size() ? spans : List.of();
    }

    private static Optional<Span> spanOf(JobRecord job) {
        var from = job.spawnedAt();
        var until = job.endedAt();
        return from == null || until == null ? Optional.empty() : Optional.of(new Span(from, until));
    }

    private static State decide(List<JobRecord> jobs) {
        if (jobs.stream().anyMatch(job -> worked(job) || setsUp(job) && job.fate() == Fate.SUCCEEDED)) {
            return State.SETTLED;
        }
        return jobs.stream().anyMatch(job -> setsUp(job) && hadProcess(job)) ? State.RENEW : State.DUE;
    }

    private static boolean setsUp(JobRecord job) {
        return job.kind() == JobId.Kind.PROJECT_SCRIPT;
    }

    private static boolean worked(JobRecord job) {
        return hadProcess(job) && (job.kind() == JobId.Kind.LLM || job.kind() == JobId.Kind.BUILD
                && !job.budgetKey().endsWith(":" + TreePreparation.VERB));
    }

    /**
     * @param job a job record
     * @return whether the job had a process, or may have had one: a job that a stop of the runtime cut off before the
     *         launch report was read has a signal and no process id
     */
    static boolean hadProcess(JobRecord job) {
        return job.status() == Status.RUNNING || job.spawnedAt() != null || job.pid() != null || job.signal() != null;
    }

    /** The script succeeded in the tree. */
    synchronized void succeeded(Path tree, String identity) {
        trees.put(tree, new Known(identity, State.SETTLED, null));
    }

    /** The script ran in the tree and did not succeed. */
    synchronized void failed(Path tree, String identity) {
        trees.put(tree, new Known(identity, State.RENEW, null));
    }

    /** A build or a worker was admitted in the tree; a tree nothing is known of is read from the records later. */
    synchronized void worked(Path tree) {
        trees.computeIfPresent(tree, (_, entry) -> new Known(entry.identity(), State.SETTLED, null));
    }

    /** @return the trees of which something is known, with their identities */
    synchronized Map<Path, String> trees() {
        return trees.entrySet().stream()
                .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> entry.getValue().identity()));
    }

    /** Forgets a tree that is gone; another one that was created at its path in the meantime stays known. */
    synchronized void forget(Path tree, String identity) {
        entry(tree, identity).ifPresent(_ -> trees.remove(tree));
    }
}
