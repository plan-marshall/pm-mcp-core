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
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.AuditCodec;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.runtime.job.BuildDaemonStore;

/**
 * The residue steps of the filesystem (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Periodic
 * Sweep; Store Schemas § Evidence-Based Removal Sweeps):
 * <ul>
 * <li>{@link SweepStep.Name#FILESYSTEM_RESIDUE} removes the daemon store directories of a write-set digest no longer
 * the project's ({@link BuildDaemonStore}), the job-private directories {@code run/jobs/<job_id>/} of ended jobs, and
 * the disposable temporary files and caches of the project, each under its own evidence: the digest measurement and
 * the absence of a recorded live daemon, the job record's settled fate, and the directory's disposable nature.</li>
 * <li>{@link SweepStep.Name#ROTATED_AUDIT_FILES} removes the rotated audit files {@code logs/audit-*.jsonl} older
 * than {@code audit_rotation.retain_days}, as whole files, one audit record each; {@code 0} keeps them, and the entries
 * of {@code audit-index.jsonl} are never removed. The age is the timestamp of the file's checkpoint record; a file
 * whose checkpoint cannot be read is kept and counted as {@code skipped_no_evidence}.</li>
 * </ul>
 * No removal follows a symbolic link out of the directory it removes: a link inside a removed directory is unlinked
 * and its target is untouched. A removal never selects from a name that fails to parse: a daemon directory whose name
 * is not a write-set digest, and a job directory whose name is not a job id, are never selected.
 *
 * @since 0.1
 */
public final class FilesystemResidueSweep implements SweepStep, ResidueLister {

    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{" + BuildDaemonStore.DIGEST_LENGTH + "}");
    private static final String DAEMONS = "daemons";
    private static final String RUN_JOBS = "run/jobs";
    private static final String LOGS = "logs";
    private static final String AUDIT_PREFIX = "audit-";
    private static final String AUDIT_SUFFIX = ".jsonl";
    private static final String TEMP = ".marshall/local/temp";

    private static final String DAEMON_STORE = "filesystem_residue.daemon_store";
    private static final String JOB_DIRECTORY = "filesystem_residue.job_directory";
    private static final String TEMPORARY = "filesystem_residue.temporary";
    private static final String ROTATED_AUDIT = "rotated_audit_file";

    private final Name name;
    private final Path base;
    private final AuditSink auditSink;
    private final Clock clock;
    private final int auditRetainDays;
    private final Supplier<Set<String>> currentDaemonDigests;
    private final DaemonProcesses daemonProcesses;

    /**
     * A port telling whether a recorded daemon process lives in a daemon store directory: a positive answer keeps the
     * directory. No daemon process registry exists in this runtime yet, so the caller wires the default, which answers
     * that no daemon is recorded and names that in the removal's evidence.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface DaemonProcesses {

        /** The port of a runtime without a daemon process registry: no daemon process is recorded. */
        DaemonProcesses NONE = store -> false;

        /**
         * @param store the daemon store directory of one write-set digest
         * @return whether a recorded daemon process lives in it
         */
        boolean lives(Path store);
    }

    /**
     * @param name                  the step this instance is: {@link Name#FILESYSTEM_RESIDUE} or
     *                              {@link Name#ROTATED_AUDIT_FILES}
     * @param base                  the base directory of the runtime
     * @param auditSink             where the removal records are handed over
     * @param clock                 the clock of the record ids
     * @param auditRetainDays       the days a rotated audit file is kept, {@code 0} keeping them
     * @param currentDaemonDigests  the write-set digests that are the project's current ones
     * @param daemonProcesses       the port telling whether a recorded daemon process lives in a store
     * @throws IllegalArgumentException if the name is neither of the two filesystem steps, or a period is negative
     */
    public FilesystemResidueSweep(Name name, Path base, AuditSink auditSink, Clock clock, int auditRetainDays,
            Supplier<Set<String>> currentDaemonDigests, DaemonProcesses daemonProcesses) {
        if (name != Name.FILESYSTEM_RESIDUE && name != Name.ROTATED_AUDIT_FILES) {
            throw new IllegalArgumentException("The filesystem residue sweep is one of the two filesystem steps, not "
                    + name);
        }
        if (auditRetainDays < 0) {
            throw new IllegalArgumentException("The audit retention is 0 days or more: " + auditRetainDays);
        }
        this.name = name;
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.auditRetainDays = auditRetainDays;
        this.currentDaemonDigests = Objects.requireNonNull(currentDaemonDigests, "currentDaemonDigests");
        this.daemonProcesses = Objects.requireNonNull(daemonProcesses, "daemonProcesses");
    }

    @Override
    public Name name() {
        return name;
    }

    @Override
    public Selection selection() {
        return name == Name.ROTATED_AUDIT_FILES ? Selection.RETENTION : Selection.END_EVIDENCE;
    }

    @Override
    public RecoveryStep.Outcome run(String projectId, Instant at) {
        Objects.requireNonNull(at, "at");
        var swept = new ArrayList<String>();
        var skipped = new ArrayList<String>();
        try {
            if (name == Name.ROTATED_AUDIT_FILES) {
                rotatedAuditFiles(at, swept, skipped);
            } else {
                daemonStores(projectId, swept, skipped);
                jobDirectories(projectId, swept, skipped);
                temporaryFiles(projectId, swept, skipped);
            }
        } catch (UncheckedIOException | IllegalArgumentException | IllegalStateException e) {
            return new RecoveryStep.Outcome.Failed(
                    "filesystem residue not swept: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return new RecoveryStep.Outcome.Done(report(swept, skipped));
    }

    /**
     * Lists what the next pass would remove, without removing anything. The selection is the removal's own, so what
     * the list names is what the pass removes while the evidence stays as it was read.
     */
    @Override
    public List<Candidate> list(String projectId, Instant at) {
        Objects.requireNonNull(at, "at");
        var candidates = new ArrayList<Candidate>();
        if (name == Name.ROTATED_AUDIT_FILES) {
            rotatedAuditCandidates(at, candidates);
        } else {
            daemonCandidates(projectId, candidates);
            jobCandidates(projectId, candidates);
            temporaryCandidates(projectId, candidates);
        }
        return candidates;
    }

    private void daemonCandidates(String projectId, List<Candidate> candidates) {
        var directory = base.resolve("projects").resolve(projectId).resolve(DAEMONS);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        var current = currentDaemonDigests.get();
        for (var store : entries(directory)) {
            var digest = store.getFileName().toString();
            if (DIGEST.matcher(digest).matches() && !current.contains(digest) && !daemonProcesses.lives(store)) {
                candidates.add(new Candidate(DAEMON_STORE, digest, "write-set digest no longer the project's"));
            }
        }
    }

    private void jobCandidates(String projectId, List<Candidate> candidates) {
        addJobCandidates(JobRecordStore.ofProject(base, projectId), candidates);
        addJobCandidates(JobRecordStore.ofMachine(base), candidates);
    }

    private void addJobCandidates(JobRecordStore store, List<Candidate> candidates) {
        for (var record : store.records()) {
            if (record.status().isSettled() && record.endedAt() != null
                    && (record.scope().type() == JobRecord.Scope.Type.WORKSPACE
                    || record.scope().type() == JobRecord.Scope.Type.MACHINE)
                    && Files.isDirectory(base.resolve(RUN_JOBS).resolve(record.jobId().value()),
                    LinkOption.NOFOLLOW_LINKS)) {
                candidates.add(new Candidate(JOB_DIRECTORY, record.jobId().value(),
                        "job settled, ended at " + record.endedAt()));
            }
        }
    }

    private void temporaryCandidates(String projectId, List<Candidate> candidates) {
        var identity = new ProjectStore(base, projectId).readIdentity();
        if (!(identity instanceof ProjectStore.Present present)) {
            return;
        }
        var temp = Path.of(present.identity().projectRoot()).resolve(TEMP);
        if (!Files.isDirectory(temp, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        for (var entry : entries(temp)) {
            candidates.add(new Candidate(TEMPORARY, entry.getFileName().toString(),
                    "disposable temporary file of the project"));
        }
    }

    private void rotatedAuditCandidates(Instant at, List<Candidate> candidates) {
        if (auditRetainDays == 0) {
            return;
        }
        var logs = base.resolve(LOGS);
        if (!Files.isDirectory(logs, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        var cutoff = at.minus(auditRetainDays, ChronoUnit.DAYS);
        for (var file : entries(logs)) {
            var name = file.getFileName().toString();
            if (name.startsWith(AUDIT_PREFIX) && name.endsWith(AUDIT_SUFFIX)) {
                var checkpoint = checkpoint(file);
                if (checkpoint != null && checkpoint.timestamp().isBefore(cutoff)) {
                    candidates.add(new Candidate(ROTATED_AUDIT, name,
                            "checkpoint at " + checkpoint.timestamp()));
                }
            }
        }
    }

    private void daemonStores(String projectId, List<String> swept, List<String> skipped) {
        var directory = base.resolve("projects").resolve(projectId).resolve(DAEMONS);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        var current = currentDaemonDigests.get();
        for (var store : entries(directory)) {
            var digest = store.getFileName().toString();
            if (!DIGEST.matcher(digest).matches()) {
                skipped.add(store.getFileName() + " (not a write-set digest)");
            } else if (current.contains(digest)) {
                continue;
            } else if (daemonProcesses.lives(store)) {
                skipped.add(store.getFileName() + " (a daemon process is recorded)");
            } else {
                removeTree(store);
                sweep(DAEMON_STORE, digest, "write-set digest no longer the project's", swept);
            }
        }
    }

    private void jobDirectories(String projectId, List<String> swept, List<String> skipped) {
        sweepJobDirectories(JobRecordStore.ofProject(base, projectId), swept, skipped);
        sweepJobDirectories(JobRecordStore.ofMachine(base), swept, skipped);
    }

    private void sweepJobDirectories(JobRecordStore store, List<String> swept, List<String> skipped) {
        for (var record : store.records()) {
            if (!record.status().isSettled()
                    || record.scope().type() != JobRecord.Scope.Type.WORKSPACE
                    && record.scope().type() != JobRecord.Scope.Type.MACHINE) {
                continue;
            }
            var directory = base.resolve(RUN_JOBS).resolve(record.jobId().value());
            if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            if (record.endedAt() == null) {
                skipped.add(record.jobId().value() + " (no recorded instant)");
                continue;
            }
            removeTree(directory);
            sweep(JOB_DIRECTORY, record.jobId().value(), "job settled, ended at " + record.endedAt(), swept);
        }
    }

    private void temporaryFiles(String projectId, List<String> swept, List<String> skipped) {
        var identity = new ProjectStore(base, projectId).readIdentity();
        if (!(identity instanceof ProjectStore.Present present)) {
            if (identity instanceof ProjectStore.Unreadable unreadable) {
                skipped.add("project store (" + unreadable.refusal().getMessage() + ")");
            }
            return;
        }
        var temp = Path.of(present.identity().projectRoot()).resolve(TEMP);
        if (!Files.isDirectory(temp, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        for (var entry : entries(temp)) {
            removeTree(entry);
            sweep(TEMPORARY, entry.getFileName().toString(), "disposable temporary file of the project", swept);
        }
    }

    private void rotatedAuditFiles(Instant at, List<String> swept, List<String> skipped) {
        if (auditRetainDays == 0) {
            return;
        }
        var logs = base.resolve(LOGS);
        if (!Files.isDirectory(logs, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        var cutoff = at.minus(auditRetainDays, ChronoUnit.DAYS);
        for (var file : entries(logs)) {
            var name = file.getFileName().toString();
            if (!name.startsWith(AUDIT_PREFIX) || !name.endsWith(AUDIT_SUFFIX)) {
                continue;
            }
            var checkpoint = checkpoint(file);
            if (checkpoint == null) {
                skipped.add(name + " (checkpoint unreadable)");
            } else if (checkpoint.timestamp().isBefore(cutoff)) {
                removeFile(file);
                sweep(ROTATED_AUDIT, name, "checkpoint at " + checkpoint.timestamp(), swept);
            }
        }
    }

    /**
     * Reads the checkpoint record of a rotated file: the last complete line, which the rotation ends the file with. A
     * file without a complete line, or whose last line is no readable checkpoint, answers none.
     */
    private static @Nullable AuditRecord checkpoint(Path file) {
        var content = StoreSnapshot.read(file).content();
        if (content.isEmpty()) {
            return null;
        }
        var lines = completeLines(content.get());
        if (lines.isEmpty()) {
            return null;
        }
        try {
            var record = AuditCodec.readRecord(file, lines.getLast());
            return record.isCheckpoint() ? record : null;
        } catch (StoreRefusal unreadable) {
            return null;
        }
    }

    private static List<byte[]> completeLines(byte[] content) {
        var lines = new ArrayList<byte[]>();
        var start = 0;
        for (var index = 0; index < content.length; index++) {
            if (content[index] == '\n') {
                lines.add(Arrays.copyOfRange(content, start, index));
                start = index + 1;
            }
        }
        return lines;
    }

    private void sweep(String kind, String id, String evidence, List<String> swept) {
        auditSink.append(AuditEvent.technicalResidueRemoved(kind, id, evidence, clock.instant(),
                clock.instant().toString()));
        swept.add(id);
    }

    private static List<Path> entries(Path directory) {
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Directory cannot be listed: " + directory, e);
        }
    }

    private static void removeFile(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Residue file cannot be removed: " + file, e);
        }
    }

    /**
     * Removes a directory tree without following a link: a link is deleted as the entry it is, and its target is
     * untouched.
     */
    private static void removeTree(Path root) {
        if (Files.isSymbolicLink(root) || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            removeFile(root);
            return;
        }
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path directory, @Nullable IOException failure)
                        throws IOException {
                    if (failure != null) {
                        throw failure;
                    }
                    Files.delete(directory);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Residue directory cannot be removed: " + root, e);
        }
    }

    private static String report(List<String> swept, List<String> skipped) {
        if (swept.isEmpty() && skipped.isEmpty()) {
            return "none";
        }
        if (swept.isEmpty()) {
            return "all kept, skipped no evidence: " + String.join(", ", skipped);
        }
        var report = new StringBuilder("removed ").append(swept.size()).append(" (")
                .append(String.join(", ", swept)).append(')');
        if (!skipped.isEmpty()) {
            report.append("; skipped no evidence: ").append(String.join(", ", skipped));
        }
        return report.toString();
    }
}
