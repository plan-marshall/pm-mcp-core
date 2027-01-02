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
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ConsentGate;
import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.JobStarter;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.spi.TreeRenewalPort;
import de.planmarshall.core.spi.TreeStatusPort;
import de.planmarshall.core.spi.WithheldFilesPort;
import de.planmarshall.core.store.EnrolmentStore;
import de.planmarshall.core.store.GitMetadataBaselineStore;
import de.planmarshall.core.store.IntegrityBreachRaise;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Egress;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.GitMetadata;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatus.Integrity;
import de.planmarshall.runtime.job.JobEvidence.Exited;
import de.planmarshall.runtime.job.JobEvidence.LogState;
import de.planmarshall.runtime.job.JobEvidence.ParseResult;
import de.planmarshall.runtime.job.JobEvidence.ProcessEnded;
import de.planmarshall.runtime.job.JobEvidence.RefusedBeforeSpawn;
import de.planmarshall.runtime.job.JobEvidence.Signalled;
import de.planmarshall.runtime.job.JobEvidence.Termination;
import de.planmarshall.runtime.job.JobEvidence.WaitStatus;
import de.planmarshall.runtime.job.PmExecLauncher.Launch;
import de.planmarshall.runtime.job.PmExecLauncher.Launched;
import de.planmarshall.runtime.job.SettlementStep.Outcome;
import de.planmarshall.runtime.job.SettlementStep.Settled;
import de.planmarshall.runtime.job.TerminationProtocol.Ending;
import de.planmarshall.runtime.launch.JobTokenStore;
import de.planmarshall.runtime.log.RuntimeLogMessages.ERROR;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.speech.SpeechLogs;

/**
 * The subprocess runner of the job runtime (PM-EXEC-4, PM-ARCH-7): it implements the service {@link JobRunner} and
 * the engine port {@link JobStarter}, and it runs every process job of a project from its verification to its
 * settlement.
 * <p>
 * A start runs in this order:
 * <ol>
 * <li>the job is verified by the {@link VerifyNotResolvePipeline} in a transaction of its own, which is closed before
 * anything is launched, so no caller holds the enrolment lock while the job is launched or awaited; a refusal settles
 * the job {@code refused} (outcome row 1) in one write and without a process, its {@code child_wall_ms} {@code null};
 * </li>
 * <li>the job id is allocated and the write-ahead record ({@code running}, {@code pid: null}) is written, in one
 * transaction under the lock of the scope that owns the job;</li>
 * <li>the job is launched through {@link PmExecLauncher}, and its budget starts at the spawn;</li>
 * <li>the launch report, the first line of the job log, is awaited for at most {@link #REPORT_WAIT} and never beyond
 * the budget, and the wait ends at once on a cancel; the post-spawn record with {@code pid},
 * {@code process_started_at}, {@code spawned_at}, {@code confinement} and {@code landlock_abi} replaces the
 * write-ahead record, and the start answers the job. A launcher that fails before {@code execve}, or that writes no
 * report within the wait, or whose job is cancelled during it, has no report to record; the start still answers the
 * job, which keeps the write-ahead record (without a PID) and is settled from the launcher's exit, the cancel or the
 * budget. A post-spawn record that cannot be written terminates the job's process group, and the job is settled from
 * its observed end before the failure is passed on.</li>
 * </ol>
 * <p>
 * A virtual thread per job then waits for the end of its process, for its budget or for a cancel, whichever comes
 * first. A cancel names its {@link JobRunner.CancelCause cause}; the cause, or the expiry of the budget, is the
 * termination the {@link TerminationProtocol} carries out against the job's process group, and it decides the fate by
 * the {@link OutcomeDerivation}: an engine cancel and a pause of the plan that holds now give {@code cancelled}, the
 * budget gives {@code timed_out}, the drain gives {@code killed}. When the runner observes the end of the process it
 * closes the cancel door of the job, one atomic point for every job: a cancel answered {@code true} before it is the
 * cause the settlement reads, also when the process had exited by itself in the meantime, and a cancel after it is
 * answered {@code false}. Once the process has ended, the fate is derived from the evidence the runner observed (its
 * wait status, the state of the job log, what the {@link OutputParser} found in it), unless that cause decides it, and
 * the job is settled by {@link JobSettlement} in the fixed write order. A status the job reports about itself is never
 * its outcome.
 * <p>
 * Two wall times are recorded at the settlement: the job's own from {@code spawned_at} to {@code ended_at}, and the
 * child's {@code child_wall_ms} from {@code process_started_at} to the exit the runner observed. The child's start is
 * reported by the launcher on the clock of the operating system and is coarser than the runner's clock; the child's
 * wall time is therefore bounded by the job's, and it is {@code null} for a job whose launcher reported no start.
 * <p>
 * While the runtime drains ({@link #stopAdmitting()}), no job is admitted: a job whose start is asked for then is
 * verified and recorded {@code queued}, never spawned, and settled {@code killed} without a signal at exit
 * ({@link #settleQueued()}). The admission decision and the stop of the admission are taken under one lock, so a job
 * admitted before the stop is among {@link #runningJobs()} when the drain waits for them.
 * <p>
 * A build, a project script and a new worktree are held while the {@link DiskSpace disk} of the project or of the machine
 * store is short: the job is recorded {@code queued}, keeps its request here and is admitted in its order by
 * {@link #admitHeld()}. A worker is refused {@value #DISK_SHORT} without a record instead, because its task stays queued.
 * What frees space or writes a store only is never held.
 * <p>
 * The engine port maps a {@link JobStarter.StartRequest} to a job through the caller's {@link PrimitiveJobs}; a
 * primitive with no job spec is refused {@value #PRIMITIVE_WITHOUT_JOB}. The id it answers keeps the port's grammar
 * {@code ^[bcgp]-[0-9a-f]{16}$}. This runner starts no worker, whose launch belongs to the supervisor.
 * <p>
 * A probe ({@link #startProbe}) runs only with the operator's consent of its kind; without it the start is refused
 * {@value #CONSENT_REQUIRED} and nothing is recorded. Its step 0 is the {@link ProbeVerification} against its
 * {@link ProbeCandidate candidate record} instead of an enrolment, run under the lock of its scope together with the
 * allocation of its {@code v-} job id and its first record. Its record and log lie in the store of its scope: the
 * machine scope's {@code machine/jobs/} or the onboarding entry's {@code onboardings/<entry_id>/jobs/}. A probe that
 * does not run in a checkout runs in the empty {@code cwd/} of its job-private directory
 * {@code <base>/run/jobs/<job_id>/}, below the real path of the base directory. Its budget is the fixed budget of its
 * kind ({@link ProbeBudget}); rows 1 to 4 of the outcome derivation and its success marker, an exit code the probe
 * declares, decide its fate, and otherwise its exit code and output are left to the step that asked for it, which the
 * runner's output parser does not read. The runner never starts a probe again.
 * <p>
 * A probe's or a worker's descendants that leave its process group are recorded while it runs and ended with it
 * ({@link ProcessTreeTracker}, termination step 3a). The runner wires the tracker for the kind {@code llm} as well,
 * because it starts every job it is given, a worker included; the supervisor never starts a process of its own.
 * <p>
 * A job leaves the running jobs only once its settlement has run, on every path the runner owns: an exception of the
 * {@link OutputParser}, of the derivation of the settled record or of the {@link TerminationProtocol}, also an
 * {@link Error} on the thread that waits for the job, is followed by a fallback settlement from what the runner observed
 * before the exception is passed on. A fallback that fails as well is followed by a last-resort attempt: the record the
 * fallback was about to write is written again, and a minimal ended record ({@code indeterminate}, row 5) is written
 * when the derivation itself failed, so the job does not stay {@code running}. What is guaranteed is that a settlement was
 * attempted: the job is settled, or its settlement stopped at a failed step ({@code PM_RUNTIME-207}), or a fault of the
 * lock manager inside the settlement itself was passed on; in the last two cases the record stays {@code running} and
 * the recovery of the next runtime start settles it. The failure is logged with {@code PM_RUNTIME-208}, which names the
 * failure and not a guarantee that the settlement ran.
 * <p>
 * Specification: {@code doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc} (Subprocess Lifecycle &
 * Process-Group Isolation; Process Termination & Cancellation Protocol; Outcome Derivation);
 * {@code doc/specification/store-schemas/10-job-and-lesson-records.adoc} (Job Record);
 * {@code doc/specification/timeouts/01-job-budgets-and-waits.adoc} (Job Budgets).
 *
 * @since 0.1
 */
// java:S6539 does not apply: the runner implements both ports of the job subsystem, JobRunner and JobStarter, by
// design (ADR runtime-job/004), and the dependencies Sonar counts are the pipeline it composes (lock manager, store,
// record, evidence and launch types). Splitting it would put one settlement state machine into two classes that share
// the running-job map and the admission lock.
@SuppressWarnings("java:S6539")
public final class SubprocessJobRunner implements JobRunner<JobRequest, ProbeCandidate>, JobStarter {

    private static final CuiLogger LOGGER = new CuiLogger(SubprocessJobRunner.class);

    /** The refusal of the engine port for a primitive that names no job. */
    public static final String PRIMITIVE_WITHOUT_JOB = "primitive_without_job";

    /** The refusal of a probe whose kind the operator did not consent to. */
    public static final String CONSENT_REQUIRED = "consent_required";

    /** The security audit record of a descendant that outlived the sweep of a job's process tree. */
    public static final String JOB_DESCENDANT_SURVIVED = "job_descendant_survived";

    /** The security audit record of a process group that outlived its {@code SIGKILL} and the kill settle bound. */
    public static final String PROCESS_SURVIVED = "process_survived";

    /** The detail of that record that names the start instant of the group's leader; left out when it is unknown. */
    public static final String DETAIL_PROCESS_STARTED_AT = "process_started_at";

    /** The refusal of a {@code git} job of a project whose git metadata differs from its baseline. */
    public static final String GIT_METADATA_CHANGED = "git_metadata_changed";

    /** The detail of that record that names the descendant's executable. */
    public static final String DETAIL_EXECUTABLE = "executable";

    /** The detail of that record that names the descendant's PID. */
    public static final String DETAIL_PID = "pid";

    /** The detail of that record that names the job. */
    public static final String DETAIL_JOB_ID = "job_id";

    /** The detail of the git metadata audit record that names the project. */
    public static final String DETAIL_PROJECT = "project";

    /** The detail of the git metadata audit record that names the point of the comparison. */
    public static final String DETAIL_POINT = "point";

    /** The detail of the git metadata audit record that names the parts that differ. */
    public static final String DETAIL_PARTS = "parts";

    /** The audit sink of a runner whose caller names none: the sweep still runs, its survivors are not recorded. */
    private static final AuditSink NO_AUDIT = _ -> {
    };

    /**
     * How long a start waits for the launch report of the launcher, from the spawn: the launcher writes it right
     * before {@code execve}, after {@code setpgid} and the confinement. The wait is bounded by this and by the job's
     * budget, whichever is shorter, and ends at once when the job is cancelled.
     */
    static final Duration REPORT_WAIT = Duration.ofSeconds(10);

    /** The name of the {@code request} parameter in a null check. */
    private static final String ARG_REQUEST = "request";

    /** The parameter name {@link #startSpeech(SpeechStart, ConsentGate.Decision)} reports for a missing decision. */
    private static final String ARG_CONSENT = "consent";

    /** The name of the {@code jobId} parameter in a null check. */
    private static final String ARG_JOB_ID = "jobId";

    /** The directory of the job-private directories below the base directory. */
    static final String JOB_PRIVATE_DIRECTORIES = "run/jobs";

    /** The working directory of a probe below its job-private directory. */
    static final String JOB_PRIVATE_CWD = "cwd";

    /** The git operation whose advance is the worktree parts, and the {@code git worktree} subcommand prefix. */
    private static final String WORKTREE = "worktree";

    /** The {@code git worktree} subcommands that remove a tree or write one. */
    private static final Set<String> TREE_CHANGING = Set.of("add", "move", "remove");

    /** The mode of a job-private directory, {@code 0700} like everything the runtime creates below its base. */
    private static final FileAttribute<Set<PosixFilePermission>> OWNER_ONLY_DIRECTORY =
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"));

    /** How often the job log is read for the launch report after the spawn. */
    static final Duration REPORT_POLL_INTERVAL = Duration.ofMillis(10);

    /**
     * The launcher's own exit for a failed {@code execve}; a launcher that cannot be started at all is settled by the
     * same exit, because the job had no process either way, unless a cancel was answered {@code true} before the
     * settlement closed the job's cancel door, whose cause then decides it.
     */
    static final int EXECVE_FAILED = 127;

    /** The exit value Java reports for a process ended by a signal is this base plus the signal number. */
    private static final int SIGNAL_EXIT_BASE = 128;

    /** The highest signal number of Linux, its real-time signals included; the numbers of macOS end at 31. */
    private static final int HIGHEST_SIGNAL = 64;

    /** The signal names of the operating system the runtime runs on. */
    private static final SignalTable SIGNALS = SignalTable.of(System.getProperty("os.name", ""));

    /**
     * The default number of settled records the runner keeps after it pruned their store:
     * {@link #recordOf(JobId)} answers a settled job of this window, and the durable record of an older one is read
     * from its store by the caller. The builder's {@code settledRecordsKept} overrides it.
     */
    static final int SETTLED_RECORD_CACHE = 1024;

    /**
     * The closed tables of the names of the signals 1 to 31 by their numbers. The two systems agree on 19 numbers, 1
     * to 6, 8, 9, 11, 13 to 15, 21, 22 and 24 to 28, and name the other 12 differently: 7, 10, 12, 16 to 20, 23 and
     * 29 to 31 (on macOS, for example, 7 is {@code SIGEMT}, 10 {@code SIGBUS}, 12 {@code SIGSYS}, and 30 and 31 are
     * {@code SIGUSR1} and {@code SIGUSR2}). A number above a table, such as a real-time signal of Linux, is named
     * {@code SIG<n>}.
     */
    enum SignalTable {

        /** The numbering of Linux (x86-64 and AArch64). */
        LINUX(List.of("SIGHUP", "SIGINT", "SIGQUIT", "SIGILL", "SIGTRAP", "SIGABRT", "SIGBUS", "SIGFPE", "SIGKILL",
            "SIGUSR1", "SIGSEGV", "SIGUSR2", "SIGPIPE", "SIGALRM", "SIGTERM", "SIGSTKFLT", "SIGCHLD", "SIGCONT",
            "SIGSTOP", "SIGTSTP", "SIGTTIN", "SIGTTOU", "SIGURG", "SIGXCPU", "SIGXFSZ", "SIGVTALRM", "SIGPROF",
            "SIGWINCH", "SIGIO", "SIGPWR", "SIGSYS")),

        /** The numbering of macOS. */
        MACOS(List.of("SIGHUP", "SIGINT", "SIGQUIT", "SIGILL", "SIGTRAP", "SIGABRT", "SIGEMT", "SIGFPE", "SIGKILL",
                "SIGBUS", "SIGSEGV", "SIGSYS", "SIGPIPE", "SIGALRM", "SIGTERM", "SIGURG", "SIGSTOP", "SIGTSTP",
                "SIGCONT", "SIGCHLD", "SIGTTIN", "SIGTTOU", "SIGIO", "SIGXCPU", "SIGXFSZ", "SIGVTALRM", "SIGPROF",
                "SIGWINCH", "SIGINFO", "SIGUSR1", "SIGUSR2"));

        private final List<String> names;

        SignalTable(List<String> names) {
            this.names = names;
        }

        /**
         * @param osName the name of the operating system, as the system property {@code os.name} gives it
         * @return the table of macOS for a name that starts with {@code Mac}, otherwise the table of Linux
         */
        static SignalTable of(String osName) {
            return osName.toLowerCase(Locale.ROOT).startsWith("mac") ? MACOS : LINUX;
        }

        /** @return the name of a signal number, {@code SIG<n>} for a number the table does not list */
        String name(int signal) {
            return signal >= 1 && signal <= names.size() ? names.get(signal - 1) : "SIG" + signal;
        }
    }

    private final Path base;
    private final LockManager lockManager;
    private final VerifyNotResolvePipeline pipeline;
    private final PmExecLauncher launcher;
    private final TerminationProtocol termination;
    private final OccupiedTrees occupiedTrees;
    private final JobConfinementComposer confinementComposer;
    private final Environment environment;
    private final ProbeEnvironment probeEnvironment;
    private final SpeechEnvironment speechEnvironment;
    private final OutputParser parser;
    private final PrimitiveJobs primitives;
    private final Map<SettlementStep.Name, SettlementStep> settlementSteps;
    private final InstantSource clock;
    private final Supervision supervision;
    private final AuditSink audit;
    private final @Nullable JobTokenStore jobTokens;
    private final GitMetadataGuard gitMetadataGuard;
    private final GitMetadataChangeSink gitMetadataSink;

    private final @Nullable WithheldFilesPort withheldFiles;

    /**
     * The store of every job this runner started and whose settlement has not recorded its fate yet. A job whose fate
     * is recorded leaves this map: its record is kept in {@link #settledRecords}, so the map does not grow with every
     * settled job.
     */
    private final Map<JobId, JobRecordStore> stores = new ConcurrentHashMap<>();

    /**
     * The most settled records of jobs whose store was pruned, newest last, read by {@link #recordOf(JobId)}. Bounded:
     * the durable record stays in the job's store, which a caller that needs an older one reads itself.
     */
    private final Map<JobId, JobRecord> settledRecords = Collections.synchronizedMap(new LinkedHashMap<>());
    private final int settledRecordsKept;
    private final Map<JobId, RunningJob> running = new ConcurrentHashMap<>();
    private final Map<JobId, QueuedJob> queued = new ConcurrentHashMap<>();
    private final AtomicLong queueOrder = new AtomicLong();
    private final @Nullable DiskSpace diskSpace;
    private final @Nullable TreeStatusPort treeStatus;
    private final @Nullable TreeRenewalPort treeRenewal;
    private final TreeSetup treeSetup = new TreeSetup();
    private final TreePreparation preparation = new TreePreparation(treeSetup);
    private final TreeRequirements requirements;
    private final PreparationBudget preparationBudget;

    /** The worktrees this process creates or removes at the moment, each with the parts it had before. */
    private final Map<Path, SortedSet<String>> changingWorktrees = new ConcurrentHashMap<>();

    /** How many of these changes have ended, so that a comparison sees whether one did while it read the files. */
    private final AtomicLong endedChanges = new AtomicLong();

    /**
     * How many passes over the held jobs were asked for and not made yet. One thread makes them, so the jobs are admitted
     * in their order, and nobody waits for it: a pass reads disks, and one that does not answer must stop no other start.
     */
    private final AtomicInteger admissionPasses = new AtomicInteger();

    /** Guards every admission decision against {@link #stopAdmitting()}. */
    private final ReentrantLock admission = new ReentrantLock();

    /** Whether the runtime drains; read and written under {@link #admission}. */
    private boolean draining;

    /** The outcome of a job still queued at drain: {@code killed}, row 4, nothing signalled. */
    private static final OutcomeDerivation.Outcome QUEUED_AT_DRAIN =
            OutcomeDerivation.derive(new JobEvidence.NeverStarted(JobEvidence.NeverStarted.Cause.QUEUED_AT_DRAIN));

    /** The refusal of a worker whose start a short disk holds; it is in no job record, because the worker gets none. */
    public static final String DISK_SHORT = "disk_short";

    /** What a job waits for whose tree is being prepared; a worker is refused with it, and in no job record. */
    public static final String TREE_PREPARING = "tree_preparing";

    /** The refusal of a job or a worker in a tree of which git cannot say whether its project script is due. */
    private static final String TREE_NOT_READ = "tree_not_read";

    /** Where below the base the trees go that may hold somebody's files, a directory for each project. */
    private static final String SET_ASIDE = "set-aside";

    /** The refusal of a job or a worker whose tree could not be created anew. */
    private static final String TREE_NOT_RENEWED = "tree_not_renewed";

    /** The refusals of a job whose tree a stopped renewal left without its files. */
    private static final Set<String> MISSING_IN_TREE = Stream.of(JobRefusal.Reason.PATH_TRAVERSAL_REJECTED,
            JobRefusal.Reason.EXECUTABLE_NOT_ENROLLED, JobRefusal.Reason.EXECUTABLE_DIGEST_MISMATCH,
            JobRefusal.Reason.BUILD_CONFIG_CHANGED).map(JobRefusal.Reason::code)
            .collect(Collectors.toUnmodifiableSet());

    /** How long a start waits for the end of a renewal of its tree, before anything is verified there. */
    private static final Duration RENEWAL_WAIT = Duration.ofMinutes(1);

    /** What the preparation of a tree waits for while another build runs in it. */
    private static final String TREE_BUILDING = "tree_building";

    /** The outcome of a job whose tree could not be prepared: {@code failed}, row 9, nothing started. */
    private static final OutcomeDerivation.Outcome UNPREPARED = new OutcomeDerivation.Outcome(Fate.FAILED, 9);

    /**
     * A job that is held at its start.
     *
     * @param jobId     the job
     * @param projectId its project
     * @param since     since when it waits
     * @since 0.1
     */
    public record HeldJob(JobId jobId, String projectId, Instant since) {

        /** @throws NullPointerException if a component is {@code null} */
        public HeldJob {
            Objects.requireNonNull(jobId, ARG_JOB_ID);
            Objects.requireNonNull(projectId, "projectId");
            Objects.requireNonNull(since, "since");
        }
    }

    /**
     * Where a job works.
     *
     * @param tree     the canonical root of its working tree; {@code null} outside every tree
     * @param needs    what it needs there
     * @param renewals how many trees had been created anew when the tree was read
     */
    private record Site(@Nullable Path tree, TreeRequirements.Needs needs, long renewals) {
    }

    /** For whom a tree is prepared: the job or the worker that waits, its project and its scope. */
    @Builder
    private record Asker(String waiting, JobRecord.Scope scope, JobRecordStore store, String projectId,
    ProjectEnrolment enrolment, Set<Path> worktrees, Set<String> modules) {
    }

    /** What the examination of a start found, at the start itself and again when a held job is admitted. */
    private sealed interface Examined {

        /** The job may run; the snapshot of the git configuration was taken before the check of the git metadata. */
        record Passed(VerifiedJob job, GitMetadataDigest.Configuration snapshot, Site site) implements Examined {
        }

        /** The job is refused; the root and the parts name a change of the git metadata that decided it. */
        @Builder
        record Declined(String reason, @Nullable Path projectRoot, @Nullable Set<String> parts,
        @Nullable ProjectEnrolment enrolment) implements Examined {
        }
    }

    /**
     * @param base        the base directory of the runtime, below which the job records of a project lie
     * @param lockManager the lock manager of the runtime
     * @param pipeline    the verify-not-resolve pipeline
     * @param launcher    the launcher {@code pm-exec}
     * @param termination the termination protocol
     * @param confinementComposer the composer of the confinement of a job; {@code null} for the standard composer
     * @param environment      the environment of a verified job
     * @param probeEnvironment the environment of a verified probe
     * @param speechEnvironment the environment of a verified speech job
     * @param parser           the parser of the job log of an ended job that is no probe
     * @param primitives       the jobs of the primitives the engine port starts
     * @param clock            the clock of the records and the budgets; {@code null} for the system clock
     * @param supervision      how the thread that waits for a job is started; {@code null} for a virtual thread per job
     * @param audit            where a surviving descendant of a probe is written; {@code null} for no audit record
     * @param settledRecordsKept how many settled records the runner keeps after it pruned their store; {@code null} for
     *                         {@value #SETTLED_RECORD_CACHE}
     * @param settlementSteps  the steps that replace the named seams of {@link JobSettlement}; empty or {@code null}
     *                         for the settlement of this runtime as it is
     * @param gitMetadataGuard the baseline of the git metadata of a project; {@code null} for a guard of this runner
     * @param gitMetadataSink  where a difference of the git metadata is reported; {@code null} for no report
     * @param withheldFiles    lists the ignored secret files a worker may not open; {@code null} for none, which every
     *                         worker start reports
     * @param diskSpace        the free space of the disks, which holds what writes; {@code null} holds nothing
     * @param treeStatus       reads a new tree from git; {@code null} where nothing does: no job and no worker then
     *                         starts in a linked worktree of a project with a script of the kind {@code tree_setup}
     * @param treeRenewal      creates a tree anew in which that script failed; {@code null} has the same effect
     * @throws NullPointerException if an argument other than the clock, the supervision, the audit sink, the job-token
     *                              store, the settled-record window, the settlement steps, the listing of the
     *                              withheld files, the disk space and the two ports of a new tree is {@code null}
     */
    @Builder
    // java:S5443 does not apply: /tmp is the system temporary directory the specification puts in the write set of
    // every job but a worker of a project that lies under it; it is passed to the launcher as a write path, not used to
    // create a file the runtime trusts.
    @SuppressWarnings("java:S5443")
    private SubprocessJobRunner(Path base, LockManager lockManager, VerifyNotResolvePipeline pipeline,
            PmExecLauncher launcher, TerminationProtocol termination, @Nullable JobConfinementComposer confinementComposer,
            @Nullable Environment environment, @Nullable ProbeEnvironment probeEnvironment,
            @Nullable SpeechEnvironment speechEnvironment, OutputParser parser,
            PrimitiveJobs primitives, @Nullable InstantSource clock, @Nullable Supervision supervision,
            @Nullable AuditSink audit, @Nullable JobTokenStore jobTokens, @Nullable Integer settledRecordsKept,
            @Nullable Map<SettlementStep.Name, SettlementStep> settlementSteps,
            @Nullable GitMetadataGuard gitMetadataGuard, @Nullable GitMetadataChangeSink gitMetadataSink,
            @Nullable WithheldFilesPort withheldFiles, @Nullable DiskSpace diskSpace,
            @Nullable TreeStatusPort treeStatus, @Nullable TreeRenewalPort treeRenewal) {
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
        this.launcher = Objects.requireNonNull(launcher, "launcher");
        this.termination = Objects.requireNonNull(termination, "termination");
        this.occupiedTrees = new OccupiedTrees(termination::groupAlive,
                pid -> ProcessHandle.of(pid).flatMap(handle -> handle.info().startInstant()), preparation::renewing);
        this.confinementComposer = confinementComposer != null ? confinementComposer
                : JobConfinementComposer.standard(this.base);
        var defaultEnvironment = new JobEnvironmentComposer(this.confinementComposer.base(),
                this.confinementComposer.systemTemp(), this.confinementComposer.deviceRoot());
        this.environment = environment != null ? environment : defaultEnvironment;
        this.probeEnvironment = probeEnvironment != null ? probeEnvironment : defaultEnvironment;
        this.speechEnvironment = speechEnvironment != null ? speechEnvironment : defaultEnvironment::forSpeech;
        this.parser = Objects.requireNonNull(parser, "parser");
        this.primitives = Objects.requireNonNull(primitives, "primitives");
        this.settlementSteps = settlementSteps == null ? Map.of() : JobSettlement.replacements(settlementSteps);
        this.clock = clock == null ? InstantSource.system() : clock;
        this.supervision = supervision == null ? Supervision.VIRTUAL_THREADS : supervision;
        this.audit = audit == null ? NO_AUDIT : audit;
        this.jobTokens = jobTokens;
        this.gitMetadataGuard = gitMetadataGuard == null ? new GitMetadataGuard() : gitMetadataGuard;
        this.gitMetadataSink = gitMetadataSink == null ? GitMetadataChangeSink.NONE : gitMetadataSink;
        this.withheldFiles = withheldFiles;
        this.diskSpace = diskSpace;
        this.treeStatus = treeStatus;
        this.treeRenewal = treeRenewal;
        this.requirements = new TreeRequirements(this.pipeline, treeSetup, treeStatus, treeRenewal != null,
                preparation);
        this.preparationBudget = new PreparationBudget(this.base, this.lockManager);
        this.settledRecordsKept = settledRecordsKept == null ? SETTLED_RECORD_CACHE : settledRecordsKept;
        if (this.settledRecordsKept < 1) {
            throw new IllegalArgumentException("The settled-record cache keeps at least one record: "
                    + this.settledRecordsKept);
        }
    }

    /**
     * The environment a verified job runs with: exactly the allowlist of its confinement, nothing of the runtime's own
     * environment.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Environment {

        /**
         * @param job   the verified job
         * @param jobId the id of the job
         * @return the complete environment of the job
         */
        Map<String, String> of(VerifiedJob job, JobId jobId);

        /**
         * The environment of a job whose request has a hook flag.
         *
         * @param job                the verified job
         * @param jobId              the id of the job
         * @param runRepositoryHooks whether the job runs the repository's hooks
         * @return the complete environment of the job
         */
        default Map<String, String> of(VerifiedJob job, JobId jobId, boolean runRepositoryHooks) {
            return of(job, jobId);
        }

        /**
         * The environment of a worker, whose rows the launch composes rather than a verified job.
         *
         * @param enrolment          the verified enrolment of the project
         * @param jobId              the id of the worker
         * @param harnessSwitches    the switches of the harness's profile
         * @param jobToken           the minted job token; {@code null} when none
         * @param workerDataVariable the data-home variable of the harness; {@code null} when it shares one store
         * @param egressProxy        the loopback URL of the worker's egress proxy; {@code null} when none
         * @param roleClass          the role class of the worker, which its {@code TMPDIR} follows together with its
         *                           write set; {@code null} when none is known
         * @return the complete environment of the worker
         */
        default Map<String, String> ofWorker(ProjectEnrolment enrolment, JobId jobId,
                Map<String, String> harnessSwitches, @Nullable String jobToken, @Nullable String workerDataVariable,
                @Nullable String egressProxy, @Nullable RoleClass roleClass) {
            throw new UnsupportedOperationException("This environment composes no worker launch");
        }
    }

    /**
     * The environment a verified probe runs with: the rows of the job environment for every job type, and a
     * {@code PATH} of only the directories of the probed executable and its interpreter.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface ProbeEnvironment {

        /**
         * @param candidate the candidate record of the verified probe
         * @param jobId     the id of the probe job
         * @return the complete environment of the probe
         */
        Map<String, String> of(ProbeCandidate candidate, JobId jobId);

        /**
         * The environment of a probe whose start carried the captured login environment of the machine.
         *
         * @param candidate the candidate record of the verified probe
         * @param jobId     the id of the probe job
         * @param captured  the enrolment rows the terminal client captured and sent
         * @return the complete environment of the probe
         */
        default Map<String, String> of(ProbeCandidate candidate, JobId jobId, SortedMap<String, String> captured) {
            return of(candidate, jobId);
        }
    }

    /**
     * The environment a verified speech job runs with: the directory of its program on {@code PATH}, the locale
     * default and the job id; nothing of the runtime's own environment.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface SpeechEnvironment {

        /**
         * @param executable the verified program of the speech job
         * @param jobId      the id of the speech job
         * @return the complete environment
         */
        Map<String, String> of(Path executable, JobId jobId);
    }

    /**
     * The parser of a job's log: what it finds in the output of an ended job, the launch report stripped. It receives
     * the job record, because the build tool that wrote a log is known from its budget key, not from the log alone, and
     * whether the read cut the log, because a figure the lost middle can falsify is no measurement of the run.
     * <p>
     * An implementation may fail with any runtime exception or error; the runner settles the job from the same
     * observation without the parser's finding, logs the fault and passes it on.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface OutputParser {

        /**
         * @param job       the record of the ended job, whose kind and budget key select the parser
         * @param output    the job's output, the job log after its launch report
         * @param outputCut whether the log was longer than {@code JobLog.MAX_BYTES}, so the output is its tail and, when
         *                  its first line ends inside the head, that line too
         * @return what the parser found
         */
        ParseResult parse(JobRecord job, String output, boolean outputCut);
    }

    /**
     * How the thread that waits for a job is started. It is a seam for the failure of the start itself, whose path
     * terminates the started process and settles the job before the failure is passed on to the caller.
     * <p>
     * An implementation starts the task asynchronously and returns once it runs. It must not run the task on the
     * caller's thread and must not start it and then throw: the runner settles the job when {@link #start} throws, so
     * a task that already runs would be settled twice.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Supervision {

        /** Starts one virtual thread per job; the only implementation the runtime uses. */
        Supervision VIRTUAL_THREADS = (name, onFailure, task) -> Thread.ofVirtual().name(name)
                .uncaughtExceptionHandler((thread, failure) -> onFailure.accept(failure)).start(task);

        /**
         * @param name       the name of the thread
         * @param onFailure  what the thread's uncaught-exception handler runs, with the failure
         * @param task       what the thread runs
         */
        void start(String name, Consumer<Throwable> onFailure, Runnable task);
    }

    /**
     * The job of a primitive the engine port starts.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface PrimitiveJobs {

        /**
         * @param request the state and primitive the engine starts a job for
         * @return the job of the primitive; empty for a primitive that has no job spec
         */
        Optional<JobRunner.StartRequest<JobRequest>> resolve(JobStarter.StartRequest request);
    }

    /**
     * Starts a job of a project, waiting for its launch report for at most {@link #REPORT_WAIT}: the post-spawn record
     * is written when the report arrives in time, otherwise the job keeps its write-ahead record (without a PID).
     *
     * @param request what to start
     * @return the id of the started job, also of one whose launcher failed and which is settled already; or the
     *         refusal of its verification, recorded as the job's fate {@code refused}
     * @throws IllegalArgumentException if the kind is a worker, or the scope does not belong to a project; also, after
     *                                  the job is settled as its launcher's exit {@value #EXECVE_FAILED} (or by the
     *                                  cause of a cancel that decided its end first), if its launch cannot be
     *                                  composed, for example for an environment variable the operating system refuses
     * @throws NullPointerException     after the job is settled as its launcher's exit {@value #EXECVE_FAILED} (or by
     *                                  the cause of a cancel that decided its end first), if the environment of its
     *                                  launch names a {@code null}
     * @throws UncheckedIOException     if a record cannot be written; a job whose post-spawn record is not written is
     *                                  terminated and settled first
     * @throws StoreRefusal             if a record of the job's store cannot be read; a job whose post-spawn record
     *                                  is refused so is terminated and settled first
     */
    @Override
    public JobRunner.StartResult start(JobRunner.StartRequest<JobRequest> request) {
        Objects.requireNonNull(request, ARG_REQUEST);
        if (request.kind() == JobId.Kind.LLM) {
            throw new IllegalArgumentException("A worker is launched by the supervisor with its worker block");
        }
        var budget = JobBudget.of(request);
        var store = request.scope().type() == JobRecord.Scope.Type.ENTRY
                ? JobRecordStore.ofEntry(base, Objects.requireNonNull(request.scope().id(), "scope.id"))
                : JobRecordStore.ofProject(base, request.request().projectId());
        // refuses a scope outside the project before anything is verified or written
        store.lockKey(request.scope());
        if (needsSpace(request)) {
            // the jobs held before may start now too; they are looked at on another thread, so none delays this start
            admitHeldApart();
        }
        var start = new QueuedJob.Start(request, budget, store, null);
        if (!renewalOver(request.request())) {
            return settleRefused(start, new Examined.Declined(JobRefusal.Reason.TREE_OCCUPIED.code(), null, null, null),
                    null);
        }
        var attempt = attemptInWholeTree(start);
        return attempt.examined() instanceof Examined.Passed passed ? launch(start, passed, attempt.recorded())
                : settleRefused(start, (Examined.Declined) attempt.examined(), null);
    }

    /**
     * Examines a start and records it, once more after the renewal of a tree that was left half empty. A run of others in
     * that tree is only waited for; its end says nothing about this start, which then begins the renewal itself.
     */
    private Attempt attemptInWholeTree(QueuedJob.Start start) {
        var attempt = attempt(start, null);
        var awaited = renewalFor(start, attempt.examined());
        while (awaited.isPresent()) {
            var wait = awaited.get();
            var refusal = isOver(wait.run()) ? wait.run().refusal().filter(_ -> wait.due())
                    : Optional.of(JobRefusal.Reason.TREE_OCCUPIED.code());
            if (refusal.isPresent()) {
                return new Attempt(new Examined.Declined(refusal.get(), null, null, null), null);
            }
            attempt = attempt(start, null);
            awaited = wait.due() ? Optional.empty() : renewalFor(start, attempt.examined());
        }
        return attempt;
    }

    /**
     * Examines a start and records it. A process group can outlive its {@code SIGKILL} between the two; the start is
     * then examined once more, so that it never runs beside a group that was noted before it was recorded.
     */
    private Attempt attempt(QueuedJob.Start start, @Nullable QueuedJob waiting) {
        while (true) {
            var occupations = occupiedTrees.occupations();
            var examined = examine(start);
            if (!(examined instanceof Examined.Passed passed)) {
                return new Attempt(examined, null);
            }
            var entered = enter(start, passed, waiting, occupations);
            if (entered.isPresent()) {
                return new Attempt(examined, entered.get());
            }
        }
    }

    /**
     * Begins to create the tree of a job anew that was refused because a renewal had left it half empty: there is no
     * wrapper and perhaps no directory to verify in it, so no later examination would find that the renewal is due. A
     * preparation begins none: it is what the tree waits for, and would wait for its own end.
     *
     * @return the renewal after which the job is examined again, or the run of others it waits for before; empty when the
     *         tree is not what the job lacks
     */
    private Optional<TreePreparation.Wait> renewalFor(QueuedJob.Start start, Examined examined) {
        var asked = start.request();
        if (treeRenewal == null || start.preparation() != null
                || !(examined instanceof Examined.Declined declined) || !MISSING_IN_TREE.contains(declined.reason())
                || asked.scope().type() == JobRecord.Scope.Type.ENTRY) {
            return Optional.empty();
        }
        ProjectEnrolment enrolment;
        try (var transaction = lockManager.openTransaction()) {
            enrolment = pipeline.enrolmentOf(transaction, asked.request().projectId()).orElse(null);
        }
        if (enrolment == null) {
            return Optional.empty();
        }
        var root = OccupiedTrees.canonical(projectRoot(enrolment));
        var tree = OccupiedTrees.treeOf(root, asked.request().liveWorktrees(),
                root.resolve(asked.request().workingDirectory())).orElse(root);
        var renewal = requirements.of(enrolment, root, tree, null, start.store()).stream()
                .flatMap(needs -> needs.due(treeSetup).stream())
                .filter(need -> need.step() instanceof TreePreparation.Step.Renewal).toList();
        if (renewal.isEmpty()) {
            return Optional.empty();
        }
        AtomicReference<TreePreparation.@Nullable Wait> wait = new AtomicReference<>();
        underAdmission(() -> {
            if (!draining) {
                preparation.before(tree, renewal).ifPresent(awaited -> {
                    wait.set(awaited);
                    if (awaited.fresh()) {
                        startPreparation(Asker.builder().waiting(asked.budgetKey()).scope(asked.scope())
                                .store(start.store()).projectId(enrolment.projectId()).enrolment(enrolment)
                                .worktrees(asked.request().liveWorktrees()).modules(Set.of()).build(), awaited.run());
                    }
                });
            }
        });
        return Optional.ofNullable(wait.get());
    }

    /** @return the renewal of the tree the job would work in, while which there may be no directory to verify */
    private Optional<TreePreparation.Run> renewalOf(JobRequest request) {
        if (preparation.renewing().isEmpty()) {
            return Optional.empty();
        }
        var directory = Path.of(request.workingDirectory());
        // the root a relative directory starts at is known after the verification, so it waits for every renewal
        return preparation.renewalAround(directory.isAbsolute() ? OccupiedTrees.canonical(directory) : directory);
    }

    /**
     * Waits until the tree of a job is there again.
     *
     * @return whether it is within {@link #RENEWAL_WAIT}
     */
    private boolean renewalOver(JobRequest request) {
        return renewalOf(request).map(SubprocessJobRunner::isOver).orElse(true);
    }

    /** @return whether the run ends within {@link #RENEWAL_WAIT} */
    private static boolean isOver(TreePreparation.Run run) {
        try {
            return run.over().get(RENEWAL_WAIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException | ExecutionException _) {
            return false;
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Verifies a start and checks its working tree and the git metadata. It writes nothing. A held job is examined
     * again when it is admitted, because its enrolment, its program and its tree may have changed while it waited.
     */
    private Examined examine(QueuedJob.Start start) {
        var request = start.request();
        JobVerification verification;
        try (var transaction = lockManager.openTransaction()) {
            verification = start.preparation() == null ? pipeline.verify(transaction, request.request())
                    : pipeline.verifyPreparation(transaction, request.request());
        }
        return switch (verification) {
            case JobVerification.Refused(var refusal) ->
                new Examined.Declined(refusal.reason().code(), null, null, null);
            case JobVerification.Verified(var job) -> {
                var projectRoot = projectRoot(job.enrolment());
                // the snapshot is taken before the pre-check, so a write between the two is a difference either way:
                // before it, the pre-check refuses the job; after it, the entry is not advanceable
                var snapshot = advanceOf(request) == GitMetadataGuard.Advance.BRANCH_CONFIG
                        ? GitMetadataDigest.configuration(projectRoot)
                        : GitMetadataDigest.Configuration.NONE;
                if (isGitTarget(request) && metadataOf(projectRoot, baselineStore(job.enrolment()),
                        job.enrolment().projectId())
                        instanceof GitMetadataGuard.Changed(var parts)) {
                    yield new Examined.Declined(GIT_METADATA_CHANGED, projectRoot, parts, job.enrolment());
                }
                if (meetsOccupiedTree(request, job)) {
                    yield new Examined.Declined(JobRefusal.Reason.TREE_OCCUPIED.code(), null, null, job.enrolment());
                }
                yield siteOf(start, job).<Examined>map(site -> new Examined.Passed(job, snapshot, site))
                        .orElseGet(() -> new Examined.Declined(TREE_NOT_READ, null, null, job.enrolment()));
            }
        };
    }

    /** @return where the job works and what it needs there; empty when a needed tree cannot be read from git */
    private Optional<Site> siteOf(QueuedJob.Start start, VerifiedJob job) {
        var renewals = preparation.renewals();
        var request = start.request();
        var root = projectRoot(job.enrolment());
        var worktrees = request.request().liveWorktrees();
        // git moves into the directory its arguments name; one that names its tree otherwise counts where it starts
        var tree = gitArguments(request).flatMap(argv -> gitDirectory(job.workingDirectory(), argv))
                .flatMap(directory -> OccupiedTrees.treeOf(root, worktrees, directory))
                .or(() -> OccupiedTrees.treeOf(root, worktrees, job.workingDirectory())).orElse(null);
        if (tree == null || start.preparation() != null) {
            return Optional.of(new Site(tree, TreeRequirements.Needs.NONE, renewals));
        }
        var checkout = OccupiedTrees.canonical(root);
        var needed = request.kind() == JobId.Kind.BUILD
                ? requirements.of(job.enrolment(), checkout, tree,
                ArgumentCheck.buildSystem(request.request().target()).orElse(null), start.store())
                : requirements.ofOtherJob(job.enrolment(), checkout, tree, start.store());
        return needed.map(needs -> new Site(tree, needs, renewals));
    }

    /** @return whether the job writes enough that a short disk holds it: a build, a script or a new worktree */
    private static boolean needsSpace(JobRunner.StartRequest<JobRequest> request) {
        return request.kind() == JobId.Kind.BUILD || request.kind() == JobId.Kind.PROJECT_SCRIPT
                || worktreeSubcommand(request).filter("add"::equals).isPresent();
    }

    /** @return whether a short disk holds the job now */
    private boolean heldBySpace(JobRunner.StartRequest<JobRequest> request, Path projectRoot) {
        return diskSpace != null && needsSpace(request)
                && diskSpace.isShort(request.request().projectId(), projectRoot);
    }

    /**
     * Starts a worker whose launch the supervisor composed (PM-WORK-3, Job Record). The generation id of the launch is
     * the job id; the record carries the {@code worker} block, the argument vector is digested like every job's, and the
     * job token is registered with its digest and revoked once the settlement has recorded the job's fate.
     * <p>
     * The worker runs under a role-scoped confinement: its write set follows the request's role class and plan worktree
     * ({@link JobConfinementComposer#forJob}), so a {@code writer} writes its plan worktree and the project's
     * {@value JobConfinementComposer#PROJECT_TEMP} and a {@code read_only}, chat or {@code zero_tool} worker writes no
     * path of the project.
     * <p>
     * A worker whose id is already taken, or is no worker id, is refused before anything is written. So is one that
     * would work in an occupied tree: it is refused {@code tree_occupied} without a record, because its task stays
     * queued and the supervisor asks again. A short disk refuses it {@value #DISK_SHORT} and a tree that is being
     * prepared {@value #TREE_PREPARING} in the same way. The first worker of a new tree is the one that has the project
     * script of the kind {@code tree_setup} run there; when it fails, the next start is refused with its failure.
     *
     * @param request the composed launch and its budget
     * @return the started job, the queued id while the runtime drains, or the refusal {@code tree_occupied},
     *         {@value #DISK_SHORT} or {@value #TREE_PREPARING}
     * @throws TreeNotSetUpException    if the preparation of the tree failed that the previous start asked for
     * @throws IllegalArgumentException if the generation id is not a free worker id, or, when the confinement is
     *                                  composed after admission, a writer's plan worktree is the project root or lies
     *                                  outside it
     * @throws WithheldFilesUnlistedException if the ignored secret files of the worker's projects cannot be listed; the
     *                                  job is settled and nothing was spawned
     * @throws UncheckedIOException     if a record or the job-private directory cannot be written
     * @throws StoreRefusal             if a record of the job's store cannot be read
     */
    public JobRunner.StartResult startWorker(WorkerStart request) {
        Objects.requireNonNull(request, ARG_REQUEST);
        var launch = request.launch();
        var budget = new JobBudget(request.budgetKey(), request.budgetSeconds(), request.budgetDerivation());
        var store = workerStore(request.scope(), request.enrolment());
        store.lockKey(request.scope());
        var jobId = workerId(launch.generationId());
        var tree = workingTree(request);
        if (tree.filter(occupiedTrees::hasSurvivor).isPresent()) {
            return new JobRunner.StartResult.Refused(JobRefusal.Reason.TREE_OCCUPIED.code());
        }
        if (diskSpace != null
                && diskSpace.isShort(request.enrolment().projectId(), projectRoot(request.enrolment()))) {
            return new JobRunner.StartResult.Refused(DISK_SHORT);
        }
        var site = new Site(null, TreeRequirements.Needs.NONE, preparation.renewals());
        if (tree.isPresent()) {
            var failed = preparation.failureForWorker(tree.get());
            if (failed.isPresent()) {
                return refusedByTree(store, failed.get());
            }
            var renewals = preparation.renewals();
            var needs = requirements.of(request.enrolment(),
                    OccupiedTrees.canonical(projectRoot(request.enrolment())), tree.get(), null, store);
            if (needs.isEmpty()) {
                return new JobRunner.StartResult.Refused(TREE_NOT_READ);
            }
            site = new Site(tree.get(), needs.get(), renewals);
        }
        var place = site;
        // the inner answer is empty for a worker that waits for its tree
        var entered = recordedUnlessOccupied(tree.orElse(null), () -> workerWaits(request, place, jobId, store)
                ? Optional.<Entered>empty() : Optional.of(enterWorker(request, budget, store, tree.orElse(null))));
        if (entered.isEmpty()) {
            return new JobRunner.StartResult.Refused(JobRefusal.Reason.TREE_OCCUPIED.code());
        }
        var worker = entered.get();
        if (worker.isEmpty()) {
            return new JobRunner.StartResult.Refused(TREE_PREPARING);
        }
        var job = worker.get().job();
        if (job == null) {
            return new JobRunner.StartResult.Started(worker.get().first().jobId());
        }
        tree.ifPresent(treeSetup::worked);
        return launchWorker(request, job);
    }

    /** Launches a worker whose first record is written. */
    private JobRunner.StartResult launchWorker(WorkerStart request, RunningJob job) {
        var launch = request.launch();
        var jobId = workerId(launch.generationId());
        if (jobTokens != null && !launch.jobTokenSha256().isEmpty()) {
            jobTokens.register(jobId.value(), launch.jobTokenSha256());
        }
        @Nullable String token = launch.jobToken().isEmpty() ? null : launch.jobToken();
        return run(job, log -> Launch.builder()
                .workingDirectory(launch.workingDirectory())
                .argv(launch.argv())
                .environment(environment.ofWorker(request.enrolment(), jobId, launch.env(), token,
                        null, request.egressProxy(), request.roleClass()))
                .stdin(null)
                .log(log)
                .confinement(confinementComposer.forJob(request.enrolment(), jobId,
                        WorkerReadSet.builder()
                                .home(Path.of(System.getProperty("user.home")))
                                .executables(workerExecutables(request))
                                .bundleManagedFiles(request.bundleManagedFiles())
                                .profileReadablePaths(request.readablePaths())
                                .crossProjectGrants(request.crossProjectGrants())
                                .withheldFiles(withheldFiles(request, jobId))
                                .build(),
                        request.writablePaths(), request.roleClass(), request.planWorktree(), false))
                .build());
    }

    /** The program of the worker, and the enrolled host tools with their interpreters: what its read set names. */
    private static List<Path> workerExecutables(WorkerStart request) {
        var tools = request.enrolment().hostTools();
        var executables = new ArrayList<Path>();
        addAbsolute(executables, request.launch().argv().getFirst());
        for (var tool : tools) {
            addAbsolute(executables, tool.executablePath());
            if (tool.interpreter() != null) {
                tools.stream().filter(candidate -> candidate.name().wireName().equals(tool.interpreter().wireName()))
                        .forEach(interpreter -> addAbsolute(executables, interpreter.executablePath()));
            }
        }
        return executables;
    }

    /**
     * Whether a worker waits because its tree is not ready; the run it is the first to need is started. It is decided
     * under the admission lock, and the run is started on a thread of its own.
     */
    private boolean workerWaits(WorkerStart request, Site site, JobId jobId, JobRecordStore store) {
        var tree = site.tree();
        if (tree == null || draining) {
            return false;
        }
        if (site.renewals() != preparation.renewals()) {
            return true;
        }
        var wait = preparation.beforeWorker(tree, site.needs().due(treeSetup));
        wait.filter(TreePreparation.Wait::fresh).ifPresent(fresh -> startPreparation(Asker.builder().waiting(jobId.value())
                .scope(request.scope()).store(store).projectId(request.enrolment().projectId())
                .enrolment(request.enrolment()).worktrees(Set.of(tree)).modules(Set.of()).build(), fresh.run()));
        return wait.isPresent();
    }

    /** The refusal of a worker whose tree could not be prepared: its reason, or the failed job with its output. */
    private static JobRunner.StartResult refusedByTree(JobRecordStore store, TreePreparation.Run failed) {
        var refusal = failed.refusal();
        if (refusal.isPresent()) {
            return new JobRunner.StartResult.Refused(refusal.get());
        }
        var job = failed.failure().orElseThrow();
        var output = new JobLog(store.logPath(job.jobId())).readWhole(0) instanceof JobLog.Complete complete
                ? complete.reading().jobOutput() : "";
        throw new TreeNotSetUpException(failed.need().tree(), job.jobId(), job.fate(), output);
    }

    /** Writes the first record of a worker under the admission lock and registers the worker. */
    private Entered enterWorker(WorkerStart request, JobBudget budget, JobRecordStore store, @Nullable Path tree) {
        var launch = request.launch();
        JobRecord first;
        try (var transaction = lockManager.openTransaction()) {
            first = admit(transaction, store, newRecord(workerId(launch.generationId()), request.scope(), budget,
                    argvDigest(launch.argv()), clock.instant()).worker(CanonicalJson.write(launch.workerBlock()))
                    .tree(tree == null ? null : tree.toString()));
        }
        var job = register(first, store, budget, Set.of(), projectRoot(request.enrolment()),
                new GitBaseline(baselineStore(request.enrolment()), GitMetadataGuard.Advance.NONE,
                        new TreeSet<>(), GitMetadataDigest.Configuration.NONE, null,
                        request.enrolment().projectId()));
        job.ifPresent(worker -> worker.workIn(tree));
        return new Entered(first, job.orElse(null), null);
    }

    /**
     * Lists the ignored secret files of the worker's project and of every project granted to it. The listing is read
     * at each start and kept nowhere, because a file written since the last worker is as secret as an older one.
     *
     * @throws WithheldFilesUnlistedException if they cannot be listed; the worker is then not started, because it would
     *                                        read files nobody named
     */
    private List<Path> withheldFiles(WorkerStart request, JobId jobId) {
        if (withheldFiles == null) {
            LOGGER.warn(WARN.WITHHELD_FILES_NOT_LISTED, jobId);
            return List.of();
        }
        var roots = new ArrayList<Path>();
        roots.add(projectRoot(request.enrolment()));
        roots.addAll(request.crossProjectGrants());
        try {
            return withheldFiles.withheldFiles(roots);
        } catch (IOException e) {
            throw new WithheldFilesUnlistedException(jobId, e);
        }
    }

    /**
     * Records a worker launch the runtime refused before its spawn: the fate {@code refused}, the refusal reason and the
     * {@code worker} block, in the one write of the record. Nothing is spawned and no token is minted.
     *
     * @param refusal what the refused launch would have been and why it was refused
     * @return the id of the refused job
     * @throws IllegalArgumentException if the generation id is no worker id
     * @throws UncheckedIOException     if the record cannot be written
     */
    public JobId refuseWorker(WorkerStart.Refusal refusal) {
        Objects.requireNonNull(refusal, "refusal");
        var budget = new JobBudget(refusal.budgetKey(), refusal.budgetSeconds(), refusal.budgetDerivation());
        var store = workerStore(refusal.scope(), refusal.enrolment());
        store.lockKey(refusal.scope());
        var jobId = workerId(refusal.generationId());
        var outcome = OutcomeDerivation.derive(new RefusedBeforeSpawn(refusal.reason().code()));
        var now = clock.instant();
        JobRecord settled;
        try (var transaction = lockManager.openTransaction()) {
            settled = newRecord(jobId, refusal.scope(), budget, null, now).status(Status.REFUSED)
                    .fate(outcome.fate()).outcomeRow(outcome.row()).refusalReason(refusal.reason().code())
                    .endedAt(now).worker(refusal.workerBlock()).build();
            store.writeFate(transaction, settled);
        }
        remember(settled);
        LOGGER.info(INFO.JOB_SETTLED, settled.jobId(), settled.fate().wireName(), settled.outcomeRow());
        return jobId;
    }

    /** @return the working tree a worker works in; empty for one that works in its private directory */
    private static Optional<Path> workingTree(WorkerStart request) {
        var planWorktree = request.planWorktree();
        return OccupiedTrees.treeOf(projectRoot(request.enrolment()),
                planWorktree == null ? Set.of() : Set.of(planWorktree), request.launch().workingDirectory());
    }

    /**
     * Whether the job would work in an occupied tree, or its {@code git worktree} operation removes, moves or creates
     * one. A removal the parser cannot place counts as one of an occupied tree while the project has any.
     */
    private boolean meetsOccupiedTree(JobRunner.StartRequest<JobRequest> request, VerifiedJob job) {
        var root = projectRoot(job.enrolment());
        var worktrees = request.request().liveWorktrees();
        if (worksInOccupiedTree(root, worktrees, job.workingDirectory())) {
            return true;
        }
        var argv = gitArguments(request).orElse(List.of());
        var directory = gitDirectory(job.workingDirectory(), argv);
        if (directory.isEmpty()) {
            return occupiedTrees.anyOccupied(root, worktrees);
        }
        if (worksInOccupiedTree(root, worktrees, directory.get())) {
            return true;
        }
        var subcommand = worktreeSubcommand(request).filter(TREE_CHANGING::contains);
        if (subcommand.isEmpty()) {
            return false;
        }
        return worktreeTargets(subcommand.get(), argv)
                .map(targets -> targets.stream().anyMatch(target -> occupiedTrees
                        .occupiedByName(root, worktrees, directory.get(), target)))
                .orElseGet(() -> occupiedTrees.anyOccupied(root, worktrees));
    }

    /**
     * Records a start under the admission lock when no process group occupies its tree. The tree is looked at before the
     * lock, because a file system that does not answer must not stop every admission; when a tree was occupied in the
     * meantime, it is looked at again.
     *
     * @param tree  the working tree; {@code null} for a job that works in none
     * @param enter writes the first record
     * @return what was recorded; empty for an occupied tree
     */
    private <T> Optional<T> recordedUnlessOccupied(@Nullable Path tree, Supplier<T> enter) {
        while (true) {
            var occupations = occupiedTrees.occupations();
            if (tree != null && occupiedTrees.hasSurvivor(tree)) {
                return Optional.empty();
            }
            admission.lock();
            try {
                if (tree == null || occupiedTrees.occupations() == occupations) {
                    return Optional.of(enter.get());
                }
            } finally {
                admission.unlock();
            }
        }
    }

    private boolean worksInOccupiedTree(Path root, Set<Path> worktrees, Path directory) {
        // a job in a tree that is being created anew waits for it, so only a surviving group refuses it
        return OccupiedTrees.treeOf(root, worktrees, directory).filter(occupiedTrees::hasSurvivor).isPresent();
    }

    /**
     * @param directory the working directory of a git job
     * @param argv      its argument vector
     * @return the directory git works in, moved by every {@code -C} in turn; empty for one that is no path, and for a
     *         vector that names the working tree or the repository by an option of its own
     */
    private static Optional<Path> gitDirectory(Path directory, List<String> argv) {
        var effective = directory;
        var operation = operationIndex(argv);
        var global = operation < 0 ? argv : argv.subList(0, operation + 1);
        if (global.stream().anyMatch(argument -> argument.startsWith("--work-tree") || argument.startsWith("--git-dir"))) {
            return Optional.empty();
        }
        try {
            for (var index = 1; index < operation; index++) {
                if ("-C".equals(argv.get(index - 1))) {
                    effective = effective.resolve(argv.get(index));
                }
            }
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
        return Optional.of(effective);
    }

    /** Adds the path when it is absolute; a path that is not is left out rather than resolved against the CWD. */
    private static void addAbsolute(List<Path> paths, String value) {
        var path = Path.of(value);
        if (path.isAbsolute()) {
            paths.add(path);
        }
    }

    private static JobId workerId(String generationId) {
        return JobId.parse(generationId).filter(id -> id.kind() == JobId.Kind.LLM)
                .orElseThrow(() -> new IllegalArgumentException("Not a worker generation id: " + generationId));
    }

    /** @return the store of a worker: the machine's for a machine-scoped worker, its project's otherwise */
    private JobRecordStore workerStore(JobRecord.Scope scope, ProjectEnrolment enrolment) {
        return scope.type() == JobRecord.Scope.Type.MACHINE ? JobRecordStore.ofMachine(base)
                : JobRecordStore.ofProject(base, enrolment.projectId());
    }

    /** @return the canonical project root of an enrolment */
    private static Path projectRoot(ProjectEnrolment enrolment) {
        return Path.of(enrolment.projectRoot()).toAbsolutePath().normalize();
    }

    /** @return the baseline store of the project's git metadata below its machine store */
    private GitMetadataBaselineStore baselineStore(ProjectEnrolment enrolment) {
        return GitMetadataBaselineStore.of(new ProjectStore(base, enrolment.projectId()));
    }

    /**
     * @param request a start request
     * @return the parts the job's own operation may change in the git metadata, so that a legitimate server
     *         {@code git} job advances the baseline and nothing else does; {@link GitMetadataGuard.Advance#NONE} for a
     *         job of another kind, and for a git job whose target is a script or names no known operation
     */
    static GitMetadataGuard.Advance advanceOf(JobRunner.StartRequest<JobRequest> request) {
        if (request.kind() != JobId.Kind.GIT) {
            return GitMetadataGuard.Advance.NONE;
        }
        var argv = gitArguments(request);
        if (argv.isEmpty()) {
            return GitMetadataGuard.Advance.NONE;
        }
        var operation = operation(argv.get());
        return switch (operation) {
            case WORKTREE -> GitMetadataGuard.Advance.WORKTREE;
            case "push" -> GitMetadataGuard.Advance.BRANCH_CONFIG;
            default -> GitMetadataGuard.Advance.NONE;
        };
    }

    /**
     * @param root    the canonical project root
     * @param request a start request
     * @return the part names of the worktrees a {@code git worktree} operation names: the link file of each target and
     *         the administration files the pre-check sees; every record's parts for {@code prune}, whose target set is
     *         the records it removes; empty for another operation or a form this parser cannot place
     */
    static SortedSet<String> worktreeParts(Path root, JobRunner.StartRequest<JobRequest> request) {
        var names = new TreeSet<String>();
        var argv = gitArguments(request).orElse(List.of());
        if (!WORKTREE.equals(operation(argv))) {
            return names;
        }
        var normalized = root.toAbsolutePath().normalize();
        var subcommand = subcommand(argv);
        if (subcommand.isEmpty()) {
            return names;
        }
        if ("prune".equals(subcommand.get())) {
            names.addAll(GitMetadataDigest.worktreePartNames(normalized));
            return names;
        }
        var targets = worktreeTargets(subcommand.get(), argv);
        if (targets.isEmpty()) {
            return names;
        }
        names.addAll(worktreeParts(normalized, targets.get()));
        return names;
    }

    /** @return the part names of the worktrees at these paths */
    private static SortedSet<String> worktreeParts(Path root, List<Path> targets) {
        var names = new TreeSet<String>();
        var normalized = root.toAbsolutePath().normalize();
        for (var target : targets) {
            var absolute = target.isAbsolute() ? target : normalized.resolve(target);
            var link = absolute.normalize().resolve(GitMetadataPaths.GIT);
            var name = partName(normalized, link);
            names.add(name);
            names.addAll(GitMetadataDigest.worktreePartNames(normalized, name));
        }
        return names;
    }

    /** @return the git {@code worktree} subcommand; empty when the vector names none */
    private static Optional<String> subcommand(List<String> argv) {
        var index = operationIndex(argv);
        return index < 0 || index + 1 >= argv.size() ? Optional.empty() : Optional.of(argv.get(index + 1));
    }

    /** @return the {@code git worktree} subcommand of the job; empty when it is no worktree operation */
    static Optional<String> worktreeSubcommand(JobRunner.StartRequest<JobRequest> request) {
        var argv = gitArguments(request).orElse(List.of());
        if (!WORKTREE.equals(operation(argv))) {
            return Optional.empty();
        }
        return subcommand(argv);
    }

    /**
     * @param subcommand the {@code git worktree} subcommand
     * @param argv       a git argument vector
     * @return the worktree paths the subcommand names, after its options; empty for a form that names no path, and
     *         {@link Optional#empty()} for a form this parser cannot place, which advances nothing
     */
    private static Optional<List<Path>> worktreeTargets(String subcommand, List<String> argv) {
        var index = operationIndex(argv);
        if (index < 0) {
            return Optional.of(List.of());
        }
        var positionals = positionals(argv.subList(index + 2, argv.size()));
        if (positionals.isEmpty()) {
            return Optional.empty();
        }
        var values = positionals.get();
        var targets = new ArrayList<Path>();
        try {
            switch (subcommand) {
                case "add", "remove", "lock", "unlock" -> {
                    if (values.isEmpty()) {
                        return Optional.of(List.of());
                    }
                    targets.add(Path.of(values.getFirst()));
                }
                case "move" -> {
                    if (values.size() < 2) {
                        return Optional.of(List.of());
                    }
                    targets.add(Path.of(values.get(0)));
                    targets.add(Path.of(values.get(1)));
                }
                case "repair" -> {
                    for (var positional : values) {
                        targets.add(Path.of(positional));
                    }
                }
                default -> {
                    return Optional.of(List.of());
                }
            }
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
        return Optional.of(targets);
    }

    /**
     * @return the positional arguments after a subcommand's options; empty when an option that takes a value has none
     */
    private static Optional<List<String>> positionals(List<String> arguments) {
        var positionals = new ArrayList<String>();
        var index = 0;
        while (index < arguments.size()) {
            var argument = arguments.get(index);
            if ("--".equals(argument)) {
                positionals.addAll(arguments.subList(index + 1, arguments.size()));
                return Optional.of(positionals);
            }
            if (!argument.startsWith("-")) {
                positionals.add(argument);
                index++;
                continue;
            }
            if (takesValue(argument)) {
                if (index + 1 >= arguments.size()) {
                    return Optional.empty();
                }
                index += 2;
            } else if (knownFlag(argument)) {
                index++;
            } else {
                // an option this parser does not know may take a value, which would shift the positionals
                return Optional.empty();
            }
        }
        return Optional.of(positionals);
    }

    /** @return whether the option consumes the next argument as its value */
    private static boolean takesValue(String option) {
        return "-b".equals(option) || "-B".equals(option) || "--reason".equals(option) || "--expire".equals(option);
    }

    /** @return whether the option is a known flag of a {@code git worktree} subcommand */
    private static boolean knownFlag(String option) {
        if (option.startsWith("--expire=")) {
            // the equals form carries its value in the same argument, so it shifts no positional
            return true;
        }
        return switch (option) {
            case "-f", "--force", "--detach", "--checkout", "--no-checkout", "--guess-remote", "--no-guess-remote",
                "--track", "--no-track", "--lock", "--orphan", "-q", "--quiet", "-n", "--dry-run", "--porcelain",
                "--relative-paths", "--no-relative-paths", "-v", "--verbose" -> true;
            default -> false;
        };
    }

    /** @return the part name of a path, relative to the project root when it lies inside it */
    private static String partName(Path root, Path path) {
        var absolute = path.toAbsolutePath().normalize();
        return absolute.startsWith(root) ? root.relativize(absolute).toString() : absolute.toString();
    }

    /** @return the arguments of a git host-tool call, or empty for another target */
    private static Optional<List<String>> gitArguments(JobRunner.StartRequest<JobRequest> request) {
        if (!(request.request().target() instanceof JobRequest.HostToolCall(var tool, var arguments))
                || tool != HostToolName.GIT) {
            return Optional.empty();
        }
        return Optional.of(arguments);
    }

    /**
     * @param argv a git argument vector
     * @return the git operation, after the leading global options ({@code -C <dir>}, {@code -c <name=value>} and the
     *         flag options); empty when the vector names none
     */
    static String operation(List<String> argv) {
        var index = operationIndex(argv);
        return index < 0 ? "" : argv.get(index);
    }

    /** @return the index of the git operation in the vector, or -1 when it names none */
    private static int operationIndex(List<String> argv) {
        var index = 0;
        while (index < argv.size() && argv.get(index).startsWith("-")) {
            index += switch (argv.get(index)) {
                case "-C", "-c", "--git-dir", "--work-tree", "--namespace", "--config-env", "--attr-source" -> 2;
                default -> 1;
            };
        }
        return index < argv.size() ? index : -1;
    }

    /**
     * @param request a start request
     * @return whether the request runs git, by its kind or by a host-tool target, so a kind and a target that disagree
     *         cannot skip the metadata check
     */
    private static boolean isGitTarget(JobRunner.StartRequest<JobRequest> request) {
        return request.kind() == JobId.Kind.GIT
                || request.request().target() instanceof JobRequest.HostToolCall(var tool, _)
                && tool == HostToolName.GIT;
    }

    /**
     * Starts a probe of a program that is not enrolled yet, waiting for its launch report for at most
     * {@link #REPORT_WAIT} like {@link #start(JobRunner.StartRequest)}. Its allocation, its verification against its
     * candidate record and its first record are one transaction under the lock of its scope.
     *
     * @param request the candidate and whether the operator consented to its kind
     * @return the id of the started probe job, also of one whose launcher failed and which is settled already; the
     *         refusal {@value #CONSENT_REQUIRED} without a record for a probe without consent, or
     *         {@code tree_occupied} without one for a probe of an occupied checkout; or the refusal of its
     *         verification, recorded as the probe's fate {@code refused}
     * @throws UncheckedIOException     if a record or the job-private directory cannot be written, or the base
     *                                  directory cannot be resolved to its real path; a probe whose post-spawn record
     *                                  is not written is terminated and settled first
     * @throws StoreRefusal             if a record of the probe's store cannot be read; a probe whose post-spawn
     *                                  record is refused so is terminated and settled first
     * @throws IllegalArgumentException after the probe is settled as its launcher's exit {@value #EXECVE_FAILED} (or by
     *                                  the cause of a cancel that decided its end first), if its launch cannot be
     *                                  composed, for example for an environment variable the operating system refuses
     * @throws NullPointerException     after the probe is settled as its launcher's exit {@value #EXECVE_FAILED} (or by
     *                                  the cause of a cancel that decided its end first), if the environment of its
     *                                  launch names a {@code null}
     */
    @Override
    public JobRunner.StartResult startProbe(ProbeRequest<ProbeCandidate> request) {
        Objects.requireNonNull(request, ARG_REQUEST);
        if (!request.consented()) {
            return new JobRunner.StartResult.Refused(CONSENT_REQUIRED);
        }
        var candidate = request.candidate();
        var checkoutRoot = candidate.workingDirectory() instanceof ProbeCandidate.CheckoutRoot(Path root) ? root : null;
        var budget = ProbeBudget.of(candidate.kind());
        var scope = candidate.scope();
        var store = scope.type() == JobRecord.Scope.Type.MACHINE ? JobRecordStore.ofMachine(base)
                : JobRecordStore.ofEntry(base, scope.id());
        if (checkoutRoot != null && occupiedTrees.occupied(checkoutRoot)) {
            return new JobRunner.StartResult.Refused(JobRefusal.Reason.TREE_OCCUPIED.code());
        }
        var tree = checkoutRoot == null ? null : OccupiedTrees.canonical(checkoutRoot);
        var entered = recordedUnlessOccupied(checkoutRoot, () -> enterProbe(candidate, budget, store, tree));
        if (entered.isEmpty()) {
            return new JobRunner.StartResult.Refused(JobRefusal.Reason.TREE_OCCUPIED.code());
        }
        var first = entered.get().first();
        var verification = entered.get().verification();
        if (verification instanceof ProbeVerification.Refused(var refusal)) {
            LOGGER.info(INFO.JOB_SETTLED, first.jobId(), first.fate().wireName(), first.outcomeRow());
            return new JobRunner.StartResult.Refused(refusal.reason().code());
        }
        var job = entered.get().job();
        if (job == null) {
            return new JobRunner.StartResult.Started(first.jobId());
        }
        var verified = (ProbeVerification.Verified) verification;
        return run(job, log -> Launch.builder()
                .workingDirectory(verified.workingDirectory())
                .argv(verified.argv())
                .environment(request.capturedEnvironment().isEmpty()
                        ? probeEnvironment.of(candidate, first.jobId())
                        : probeEnvironment.of(candidate, first.jobId(), request.capturedEnvironment()))
                .stdin(null)
                .log(log)
                .confinement(confinementComposer.forProbe(first.jobId(), checkoutRoot,
                        candidate.kind() == ProbeCandidate.Kind.SCRIPT ? request.toolchainCaches() : List.of(),
                        candidate.kind() != ProbeCandidate.Kind.SCRIPT,
                        candidate.kind() == ProbeCandidate.Kind.SCRIPT ? List.of() : request.harnessWritablePaths()))
                .build());
    }

    /**
     * A probe whose first record is written.
     *
     * @param first        the record, {@code running}, {@code queued} or {@code refused}
     * @param verification what the verification answered
     * @param job          the running job; {@code null} for a queued or a refused one
     */
    private record EnteredProbe(JobRecord first, ProbeVerification.Result verification, @Nullable RunningJob job) {
    }

    /** Verifies a probe, writes its first record under the admission lock and registers it. */
    private EnteredProbe enterProbe(ProbeCandidate candidate, JobBudget budget, JobRecordStore store,
            @Nullable Path tree) {
        var scope = candidate.scope();
        JobRecord first;
        ProbeVerification.Result verification;
        try (var transaction = lockManager.openTransaction()) {
            var jobId = store.allocate(transaction, JobId.Kind.PROBE, scope);
            var jobPrivate = jobPrivateCwd(jobId);
            var workingDirectory = switch (candidate.workingDirectory()) {
                case ProbeCandidate.CheckoutRoot(var root) -> root;
                case ProbeCandidate.JobPrivate _ -> createDirectories(jobPrivate);
            };
            // The requested arguments are the candidate's own: the runner launches the declared vector by
            // construction, so argument_rejected cannot fire here; it is a property of verify for other callers.
            verification = ProbeVerification.verify(candidate, candidate.arguments(), workingDirectory, jobPrivate);
            var now = clock.instant();
            var draft = newRecord(jobId, scope, budget, null, now);
            if (verification instanceof ProbeVerification.Refused(var refusal)) {
                var outcome = OutcomeDerivation.derive(new RefusedBeforeSpawn(refusal.reason().code()));
                first = draft.status(Status.REFUSED).fate(outcome.fate()).outcomeRow(outcome.row())
                        .refusalReason(refusal.reason().code()).endedAt(now).build();
                store.writeFate(transaction, first);
                remember(first);
            } else {
                draft.argvDigest(argvDigest(((ProbeVerification.Verified) verification).argv()));
                first = admit(transaction, store, draft);
            }
        }
        var job = register(first, store, budget, candidate.successExitCodes(), null, null);
        job.ifPresent(probe -> probe.workIn(tree));
        return new EnteredProbe(first, verification, job.orElse(null));
    }

    /**
     * Starts a speech job of the machine scope (Job Runtime Specification § Speech Jobs): the verified local program
     * runs as a process under the fixed budget {@link SpeechBudget#KEY} with the confinement of
     * {@link JobConfinementComposer#forSpeech}, the recording in a private file and its text on its standard output. A
     * program or a model file whose digest does not match the recorded one is refused
     * {@code executable_digest_mismatch} and recorded {@code refused}; nothing is launched. Both are digested before
     * the admission lock is taken, because a model file of gigabytes would hold every other start.
     *
     * @param request the program, its model file, the language and the recording
     * @param consent the decision read from the consent gate for the speech start
     * @return the started job, or the refusal of the verification
     * @throws UncheckedIOException if a record or the job-private directory cannot be written
     * @throws StoreRefusal         if a record of the machine store cannot be read
     */
    @SuppressWarnings("java:S1181") // A failed speech start removes its staged files before any failure is rethrown.
    public JobRunner.StartResult startSpeech(SpeechStart request, ConsentGate.Decision consent) {
        Objects.requireNonNull(request, ARG_REQUEST);
        Objects.requireNonNull(consent, ARG_CONSENT);
        if (!consent.runs()) {
            return new JobRunner.StartResult.Refused(CONSENT_REQUIRED);
        }
        var budget = SpeechBudget.of();
        var scope = new JobRecord.Scope(JobRecord.Scope.Type.MACHINE, null);
        var store = JobRecordStore.ofMachine(base);
        var executable = request.executable();
        var refusal = Stream.of(executable, request.model())
                .allMatch(file -> FileDigest.of(file.path()).matches(file.sha256())) ? null
                : "executable_digest_mismatch";
        JobRecord first;
        Optional<RunningJob> job;
        admission.lock();
        try {
            try (var transaction = lockManager.openTransaction()) {
                var jobId = store.allocate(transaction, JobId.Kind.SPEECH, scope);
                var now = clock.instant();
                var draft = newRecord(jobId, scope, budget, argvDigest(speechArgv(request, jobId)), now);
                if (refusal != null) {
                    var outcome = OutcomeDerivation.derive(new RefusedBeforeSpawn(refusal));
                    first = draft.status(Status.REFUSED).fate(outcome.fate()).outcomeRow(outcome.row())
                            .refusalReason(refusal).endedAt(now).build();
                    store.writeFate(transaction, first);
                    remember(first);
                } else {
                    first = admit(transaction, store, draft);
                }
            }
            job = register(first, store, budget, Set.of(), null, null);
        } finally {
            admission.unlock();
        }
        if (first.status() == Status.REFUSED) {
            LOGGER.info(INFO.JOB_SETTLED, first.jobId(), first.fate().wireName(), first.outcomeRow());
            return new JobRunner.StartResult.Refused(Objects.requireNonNull(first.refusalReason()));
        }
        if (job.isEmpty()) {
            return new JobRunner.StartResult.Started(first.jobId());
        }
        try {
            return run(job.get(), log -> {
                var jobPrivate = createDirectories(jobPrivateCwd(first.jobId()));
                var wrapper = speechWrapper(jobPrivate);
                writeRecording(speechRecording(first.jobId()), request.recording());
                var wrapperArgs = new ArrayList<String>();
                wrapperArgs.add(wrapper.toString());
                wrapperArgs.add(speechStderrFile(first.jobId()).toString());
                wrapperArgs.addAll(speechArgv(request, first.jobId()));
                return Launch.builder()
                        .workingDirectory(jobPrivate)
                        .argv(wrapperArgs)
                        .environment(speechEnvironment.of(executable.path(), first.jobId()))
                        .stdin(null)
                        .log(log)
                        .confinement(confinementComposer.forSpeech(first.jobId(), request.model().path()))
                        .build();
            });
        }
        // cui-rewrite:disable InvalidExceptionUsageRecipe
        catch (RuntimeException | Error failure) {
            // the caller never received the job id on a failed start, so the staged recording and log are removed here
            SpeechLogs.scrub(base, store, first.jobId(), confinementComposer.systemTemp());
            throw failure;
        }
    }

    /** The program of a speech job with its arguments. */
    private List<String> speechArgv(SpeechStart request, JobId jobId) {
        var argv = new ArrayList<String>();
        argv.add(request.executable().path().toString());
        argv.addAll(request.arguments(speechRecording(jobId)));
        return argv;
    }

    /** The private file of a speech job that holds its recording. */
    private Path speechRecording(JobId jobId) {
        return jobPrivateCwd(jobId).resolve(SpeechLogs.RECORDING);
    }

    /** Writes the small wrapper of a speech job: it runs its arguments, stdout is the text, stderr goes to a file. */
    private static Path speechWrapper(Path jobPrivate) {
        var wrapper = jobPrivate.resolve(SpeechLogs.WRAPPER);
        var script = """
                #!/bin/sh
                stderrFile="$1"
                shift
                exec "$@" 2>"$stderrFile"
                """;
        try {
            Files.writeString(wrapper, script);
            Files.setPosixFilePermissions(wrapper, PosixFilePermissions.fromString("rwx------"));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write the speech wrapper " + wrapper, e);
        }
        return wrapper;
    }

    /** Writes the recording byte for byte to a private file of the speech job. */
    private static void writeRecording(Path file, byte[] recording) {
        try {
            Files.write(file, recording, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write the recording of the speech job " + file, e);
        }
    }

    /**
     * The admission of a verified job, under the admission lock and in the transaction that allocated its id: the
     * write-ahead record while the runner admits, otherwise the queued record of a job created during the drain, which
     * is never spawned and settled {@code killed} at exit.
     *
     * @return the record written, {@code running} or {@code queued}
     */
    private JobRecord admit(LockTransaction transaction, JobRecordStore store, JobRecord.JobRecordBuilder draft) {
        JobRecord first;
        if (draining) {
            first = draft.status(Status.QUEUED).build();
            store.writeQueued(transaction, first);
            queued.put(first.jobId(), QueuedJob.ofDrain(queueOrder.incrementAndGet(), first, store));
        } else {
            first = draft.status(Status.RUNNING).build();
            store.writeAhead(transaction, first);
        }
        stores.put(first.jobId(), store);
        return first;
    }

    /**
     * The git-metadata state of a job: the project's store, the advance its operation allows, the worktree's parts, the
     * configuration entries as they were before the job started, and the {@code git worktree} subcommand that ran (a
     * {@code move} or a {@code repair} is the only one that derives a rewritten record {@code gitdir}).
     */
    @Builder
    record GitBaseline(@Nullable GitMetadataBaselineStore store, GitMetadataGuard.Advance advance,
    SortedSet<String> worktreeParts, GitMetadataDigest.Configuration configurationSnapshot,
    @Nullable String worktreeSubcommand, String projectId) {
    }

    /**
     * Registers an admitted job among the running jobs, under the admission lock and only once the transaction of its
     * write-ahead record is closed, so a failure of that transaction leaves no job running that nothing launches,
     * waits for or settles.
     *
     * @return the running job; empty for a job that was refused or recorded {@code queued}
     */
    private Optional<RunningJob> register(JobRecord first, JobRecordStore store, JobBudget budget,
            Set<Integer> successExitCodes, @Nullable Path projectRoot, @Nullable GitBaseline gitBaseline) {
        if (first.status() != Status.RUNNING) {
            return Optional.empty();
        }
        var job = new RunningJob(first, store, budget, successExitCodes, projectRoot, gitBaseline);
        running.put(first.jobId(), job);
        return Optional.of(job);
    }

    /**
     * Cancels a job. A running job's termination is carried out by the virtual thread that waits for it, and the cause
     * decides the fate; a queued job is settled at once without a signal, by its cause, and as {@code killed} for the
     * drain. For every running job one atomic point, its cancel door, decides which cancel is answered {@code true}: the
     * runner closes the door when it has observed the end of the job's process (or, for a job whose launch failed and
     * which has no process, as the first thing its settlement does) and reads the cause then. A cancel answered
     * {@code true} before the door closes is the cause the settlement reads, and it decides the fate by the outcome
     * derivation whatever the exit status (cancelled, row 2; timed out, row 3; killed, row 4), also when the process
     * exited by itself in the meantime; a cancel that arrives after the door closed is answered {@code false} and
     * cannot change the fate.
     *
     * @param jobId the job
     * @param cause why the job is cancelled
     * @return whether the job was running or queued and this call decided its end, so that the fate follows the cause;
     *         {@code false} for a job that has ended, is cancelled already or is unknown, and for a job
     *         whose cancel door is closed; a queued job whose end could not be recorded is asked for again, and the
     *         same cause is then answered {@code true} once more
     */
    @Override
    public boolean cancel(JobId jobId, CancelCause cause) {
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        Objects.requireNonNull(cause, "cause");
        // a job that is being admitted is in both maps, and its cancel is kept with the queued one until it has left
        var waiting = queued.get(jobId);
        if (waiting != null) {
            if (cancelQueued(waiting, cause)) {
                return true;
            }
            if (!waiting.hasLeft()) {
                return false;
            }
        }
        var job = running.get(jobId);
        return job != null && job.cancel(termination(cause));
    }

    /** Settles a queued job by its cause, or leaves the cancel to the admission that is under way. */
    private boolean cancelQueued(QueuedJob waiting, CancelCause cause) {
        var decisive = waiting.claimSettlement(cause);
        if (decisive.isEmpty()) {
            return waiting.defer(cause);
        }
        return settleClaimed(waiting, outcomeOf(decisive.get())) && decisive.get() == cause;
    }

    private static OutcomeDerivation.Outcome outcomeOf(CancelCause cause) {
        return cause == CancelCause.DRAIN ? QUEUED_AT_DRAIN
                : new OutcomeDerivation.Outcome(cause.fate(), cause.outcomeRow());
    }

    /** Settles a queued job the caller has claimed; one whose fate cannot be recorded waits on. */
    private boolean settleClaimed(QueuedJob waiting, OutcomeDerivation.Outcome outcome) {
        var prepares = preparation.prepares(waiting.job().jobId());
        var recorded = false;
        try {
            recorded = settleQueued(waiting, outcome);
        } finally {
            if (recorded) {
                queued.remove(waiting.job().jobId(), waiting);
                waiting.leave();
            } else {
                waiting.giveBack();
            }
        }
        if (recorded && prepares) {
            // the jobs that wait for it learn that it ended
            admitHeldApart();
        }
        return recorded;
    }

    /** Asks for a pass over the held jobs on a thread of its own, so that no disk it reads stops the caller. */
    private void admitHeldApart() {
        if (!jobsToExamine().isEmpty()) {
            supervision.start("admit-held", failure -> LOGGER.warn(failure, WARN.HELD_JOB_NOT_ADMITTED, "of the pass",
                    failure.getMessage()), this::admitHeld);
        }
    }

    /**
     * Admits the held jobs that need not wait any longer, in the order they were held. Each is examined again and is
     * refused when it would be refused as a new start. The records are written here; each process is started on a thread
     * of its own, so a slow launch delays no other. The periodic sweep calls this after it read the disks; a start that
     * needs space, the end of a build and a withdrawn drain ask for it on another thread. While one thread makes such a
     * pass, a further call only asks it for one more.
     *
     * @return the jobs this call admitted
     */
    public List<JobId> admitHeld() {
        if (admissionPasses.getAndIncrement() > 0) {
            return List.of();
        }
        var admitted = new ArrayList<JobId>();
        var asked = 1;
        while (asked > 0) {
            jobsToExamine().stream().filter(this::admittedInPass).map(waiting -> waiting.job().jobId())
                    .forEach(admitted::add);
            asked = admissionPasses.addAndGet(-asked);
        }
        return List.copyOf(admitted);
    }

    /**
     * The held jobs in their order. A job is held and queued under the admission lock, so a pass finds every job that was
     * held for what has changed since: without the lock it would miss one that is being recorded at this moment.
     */
    private List<QueuedJob> jobsToExamine() {
        admission.lock();
        try {
            return queued.values().stream().filter(waiting -> waiting.start().isPresent())
                    .sorted(Comparator.comparingLong(QueuedJob::order)).toList();
        } finally {
            admission.unlock();
        }
    }

    /** One held job that cannot be examined or recorded is logged and waits on; the jobs behind it are admitted. */
    private boolean admittedInPass(QueuedJob waiting) {
        if (isDraining()) {
            // it waits for the withdrawal or the end of the drain, whatever an examination would find now
            return false;
        }
        return CompletableFuture.supplyAsync(() -> admit(waiting), Runnable::run).exceptionally(failure -> {
            LOGGER.warn(failure, WARN.HELD_JOB_NOT_ADMITTED, waiting.job().jobId(), failure.getMessage());
            return false;
        }).join();
    }

    private boolean isDraining() {
        admission.lock();
        try {
            return draining;
        } finally {
            admission.unlock();
        }
    }

    private boolean admit(QueuedJob waiting) {
        var start = waiting.start().orElseThrow();
        var cancelled = waiting.keptCancel();
        if (cancelled.isPresent()) {
            // its end could not be recorded when it was accepted
            cancelQueued(waiting, cancelled.get());
            return false;
        }
        if (waiting.needed().stream().anyMatch(run -> !run.over().isDone())
                || renewalOf(start.request().request()).isPresent()) {
            return false;
        }
        var unprepared = waiting.needed().stream()
                .filter(run -> run.failure().isPresent() || run.refusal().isPresent()).findFirst();
        if (unprepared.isEmpty() && heldBySpace(start.request(), waiting.projectRoot()) || !waiting.claimAdmission()) {
            return false;
        }
        var left = false;
        try {
            if (unprepared.isPresent()) {
                left = settleUnprepared(start, unprepared.get(), waiting);
                return false;
            }
            var attempt = attempt(start, waiting);
            if (attempt.examined() instanceof Examined.Declined declined) {
                var renewal = renewalFor(start, declined);
                renewal.filter(TreePreparation.Wait::due).map(TreePreparation.Wait::run).ifPresent(waiting::needs);
                left = renewal.isEmpty() && settleDeclined(start, declined, waiting);
                return false;
            }
            var passed = (Examined.Passed) attempt.examined();
            var entered = attempt.recorded();
            startPreparation(start, passed, entered);
            var admitted = entered.job();
            if (admitted == null) {
                return false;
            }
            left = true;
            return launchUnlessCancelled(start, passed, admitted, waiting);
        } finally {
            if (left) {
                waiting.leave();
            } else {
                waiting.endAdmission().ifPresent(cause -> settleClaimed(waiting, outcomeOf(cause)));
            }
        }
    }

    /**
     * Starts the process of a job that was just admitted. A cancel that was answered {@code true} in the meantime ends
     * the job without one, as it ends every job that has not left the queue.
     */
    private boolean launchUnlessCancelled(QueuedJob.Start start, Examined.Passed passed, RunningJob admitted,
            QueuedJob waiting) {
        var jobId = waiting.job().jobId();
        var cancelled = waiting.handOver(termination(admitted));
        queued.remove(jobId, waiting);
        if (cancelled) {
            settleUnlaunched(admitted, new JobLog(admitted.store.logPath(jobId)));
        } else {
            launchAdmitted(start, passed, admitted);
        }
        return !cancelled;
    }

    private static Consumer<CancelCause> termination(RunningJob job) {
        return cause -> job.cancel(termination(cause));
    }

    /** A cancel that was answered {@code true} before the refusal is recorded decides the fate. */
    private boolean settleDeclined(QueuedJob.Start start, Examined.Declined declined, QueuedJob waiting) {
        var prepares = start.preparation() != null;
        var cancelled = waiting.closeAdmission();
        if (cancelled.isPresent()) {
            if (!settleQueued(waiting, outcomeOf(cancelled.get()))) {
                return false;
            }
        } else {
            settleRefused(start, declined, waiting.job());
        }
        queued.remove(waiting.job().jobId(), waiting);
        if (prepares) {
            // the pass has passed the jobs that were held before it and wait for it
            admitHeldApart();
        }
        return true;
    }

    /**
     * Ends a job whose tree could not be prepared. It was never started, so a missing dependency is never read as an
     * error of its own; its log is the one of the preparation, from which its failure is read. A cancel that was
     * answered {@code true} before decides the fate.
     * <p>
     * The record is written before the log. A job without a record of its end and with a log is one whose process a stop
     * of the runtime cut off ({@link TreeRequirements}), and a tree in which such a job ran is used as it is.
     */
    private boolean settleUnprepared(QueuedJob.Start start, TreePreparation.Run run, QueuedJob waiting) {
        var refusal = run.refusal();
        if (refusal.isPresent()) {
            return settleDeclined(start, new Examined.Declined(refusal.get(), null, null, null), waiting);
        }
        var cancelled = waiting.closeAdmission();
        if (cancelled.isPresent()) {
            if (!settleQueued(waiting, outcomeOf(cancelled.get()))) {
                return false;
            }
        } else {
            var jobId = waiting.job().jobId();
            var failure = run.failure().orElseThrow();
            LOGGER.warn(WARN.TREE_NOT_PREPARED, jobId, failure.jobId(), failure.fate().wireName());
            if (!settleQueued(waiting, UNPREPARED, () -> copyLog(start.store(), failure.jobId(), jobId))) {
                return false;
            }
        }
        queued.remove(waiting.job().jobId(), waiting);
        return true;
    }

    /** Gives a job the log of another one; without it the fate of the job stands and its failure has no diagnostics. */
    private static void copyLog(JobRecordStore store, JobId from, JobId to) {
        try {
            Files.copy(store.logPath(from), store.logPath(to), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.COPY_ATTRIBUTES);
        } catch (IOException e) {
            LOGGER.debug(e, "The log of %s could not be given to %s", from, to);
        }
    }

    /**
     * Starts the job that prepares a tree, on a thread of its own, when the job that was just held is the first to need
     * it. When it cannot be started the run is given up, and the next pass over the held jobs begins a new one.
     */
    private void startPreparation(QueuedJob.Start start, Examined.Passed passed, Entered entered) {
        var run = entered.preparation();
        if (run != null) {
            var asked = start.request();
            startPreparation(Asker.builder().waiting(entered.first().jobId().value()).scope(asked.scope()).store(start.store())
                    .projectId(asked.request().projectId()).enrolment(passed.job().enrolment())
                    .worktrees(asked.request().liveWorktrees()).modules(asked.request().modules()).build(), run);
        }
    }

    private void startPreparation(Asker asked, TreePreparation.Run run) {
        var waiting = asked.waiting();
        var handedOn = false;
        try {
            supervision.start("prepare-" + waiting, failure -> {
                underAdmission(() -> preparation.abandon(run));
                LOGGER.warn(failure, WARN.HELD_JOB_NOT_ADMITTED, waiting, failure.getMessage());
            }, () -> prepare(asked, run));
            handedOn = true;
        } finally {
            if (!handedOn) {
                underAdmission(() -> preparation.abandon(run));
            }
        }
    }

    private void prepare(Asker asked, TreePreparation.Run run) {
        switch (run.need().step()) {
            case TreePreparation.Step.Renewal _ -> renew(asked, run);
            case TreePreparation.Step.Install install -> launchPreparation(asked, run, JobId.Kind.BUILD,
                    preparationBudget.of(asked.enrolment(), install),
                    TreeRequirements.installation(install.buildSystem()));
            case TreePreparation.Step.Setup setsUp -> setUp(asked, run, setsUp);
        }
        preparation.forgetGoneTrees();
    }

    /** Runs the script in a tree nobody has worked in since it was found due; else what waits is examined again. */
    private void setUp(Asker asked, TreePreparation.Run run, TreePreparation.Step.Setup setsUp) {
        try {
            if (requirements.isStillDue(run.need(), setsUp.script().scriptPath())) {
                launchPreparation(asked, run, JobId.Kind.PROJECT_SCRIPT,
                        new JobBudget(setsUp.budgetKey(), setsUp.script().maxTimeoutSeconds(),
                                new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.OPERATOR, null)),
                        new JobRequest.ProjectScriptCall(setsUp.scriptId(), setsUp.script().binding(),
                                new JobRequest.Fields(new TreeMap<>())));
                return;
            }
            underAdmission(() -> preparation.abandon(run));
        } catch (IOException e) {
            LOGGER.warn(e, WARN.TREE_NOT_READ, run.need().tree(), e.getMessage());
            underAdmission(() -> preparation.refused(run, TREE_NOT_READ));
        }
        admitHeld();
    }

    private void launchPreparation(Asker asked, TreePreparation.Run run, JobId.Kind kind, JobBudget budget,
            JobRequest.Target target) {
        var request = new JobRunner.StartRequest<>(kind, asked.scope(), budget.key(), budget.seconds(),
                budget.derivation(), new JobRequest(asked.projectId(), run.need().tree().toString(),
                        asked.worktrees(), asked.modules(), target), null);
        var own = new QueuedJob.Start(request, budget, asked.store(), run);
        var attempt = attempt(own, null);
        if (attempt.examined() instanceof Examined.Passed passed) {
            launch(own, passed, attempt.recorded());
        } else if (attempt.examined() instanceof Examined.Declined declined) {
            settleRefused(own, declined, null);
            underAdmission(() -> preparation.refused(run, declined.reason()));
            admitHeld();
        }
    }

    /**
     * Creates a tree anew in which the project script failed, and moves the baseline of the git metadata over the parts
     * of that worktree. While a job runs in the tree or a process group survives there, the run is given up, and the next
     * pass over the held jobs or the next start of the worker asks again.
     */
    private void renew(Asker asked, TreePreparation.Run run) {
        var tree = run.need().tree();
        if (!isLeft(run)) {
            return;
        }
        var refusal = renewed(asked, tree);
        underAdmission(() -> refusal.ifPresentOrElse(reason -> preparation.refused(run, reason),
                () -> preparation.abandon(run)));
        admitHeld();
    }

    /**
     * Gives a renewal up while a job runs in its tree or a process group survives there. Both are one step, so the job
     * that ends afterwards finds what waited for the renewal ready to ask for it again.
     *
     * @return whether nothing runs in the tree; no job starts there while it is renewed
     */
    private boolean isLeft(TreePreparation.Run run) {
        var tree = run.need().tree();
        admission.lock();
        try {
            var left = running.values().stream().noneMatch(job -> job.worksIn(tree)) && !occupiedTrees.hasSurvivorIn(tree);
            if (!left) {
                preparation.abandon(run);
            }
            return left;
        } finally {
            admission.unlock();
        }
    }

    /** @return why the tree could not be created anew; empty when it was */
    private Optional<String> renewed(Asker asked, Path tree) {
        var root = projectRoot(asked.enrolment());
        var store = baselineStore(asked.enrolment());
        if (metadataOf(root, store, asked.projectId()) instanceof GitMetadataGuard.Changed) {
            LOGGER.warn(WARN.TREE_NOT_RENEWED, tree, GIT_METADATA_CHANGED);
            return Optional.of(GIT_METADATA_CHANGED);
        }
        var parts = worktreeParts(root, List.of(tree));
        try {
            Objects.requireNonNull(treeRenewal, "treeRenewal").renew(root, tree,
                    base.resolve(SET_ASIDE).resolve(asked.projectId()), TreeRequirements.writtenIn(tree, asked.store()),
                    aside -> LOGGER.warn(WARN.TREE_SET_ASIDE, tree, aside));
        } catch (IOException e) {
            LOGGER.warn(e, WARN.TREE_NOT_RENEWED, tree, e.getMessage());
            return Optional.of(TREE_NOT_RENEWED);
        }
        gitMetadataGuard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, refreshedWorktreeParts(root, parts),
                GitMetadataDigest.Configuration.NONE);
        LOGGER.info(INFO.TREE_RENEWED, tree);
        return Optional.empty();
    }

    /**
     * Compares the git metadata of a project with its baseline. The files of a worktree that is being created anew, or
     * whose renewal stopped halfway, do not count: they are gone for a while, nobody works in that tree, and the renewal
     * writes the same files again. Nor do those of a worktree this process creates or removes at the moment
     * ({@link #changingWorktree}).
     */
    private GitMetadataGuard.Verdict metadataOf(Path projectRoot, GitMetadataBaselineStore baseline,
            String projectId) {
        while (true) {
            var renewals = preparation.renewals();
            var ended = endedChanges.get();
            if (!(gitMetadataGuard.verify(projectRoot, baseline) instanceof GitMetadataGuard.Changed(var parts))) {
                return new GitMetadataGuard.Unchanged();
            }
            var root = OccupiedTrees.canonical(projectRoot);
            var unfinished = requirements.unfinishedRenewals(root, JobRecordStore.ofProject(base, projectId));
            var changing = Map.copyOf(changingWorktrees);
            var changed = parts.stream().filter(part -> unfinished.stream().noneMatch(tree -> isPartOf(root, tree, part)))
                    .filter(part -> changing.entrySet().stream().noneMatch(change -> isPartOfChange(root, change, part)))
                    .collect(Collectors.toCollection(TreeSet::new));
            if (changed.isEmpty()) {
                return new GitMetadataGuard.Unchanged();
            }
            if (renewals == preparation.renewals() && ended == endedChanges.get()) {
                return new GitMetadataGuard.Changed(changed);
            }
            // a renewal or a change ended after the files had been read, so they are read again
        }
    }

    /** @return whether the part belongs to the changed worktree, as it is now or as it was before the change */
    private static boolean isPartOfChange(Path root, Map.Entry<Path, SortedSet<String>> change, String part) {
        var tree = change.getKey();
        return tree.startsWith(root) && change.getValue().contains(part) || isPartOf(root, tree, part);
    }

    /** @return whether the part is the link file of a worktree or one of its administration files */
    private static boolean isPartOf(Path root, Path tree, String part) {
        if (part.equals(partName(root, tree.resolve(GitMetadataPaths.GIT)))) {
            return true;
        }
        var entries = root.resolve(GitMetadataPaths.GIT).resolve("worktrees");
        var path = root.resolve(part);
        return !path.equals(entries) && path.startsWith(entries)
                && TreePreparation.isEntryOf(entries.resolve(entries.relativize(path).getName(0)), tree);
    }

    /** Changes what an admission decides by under its lock, so no job is queued for what has just ended. */
    private void underAdmission(Runnable change) {
        admission.lock();
        try {
            change.run();
        } finally {
            admission.unlock();
        }
    }

    /** Starts the process of an admitted job on a thread of its own; one that cannot be started settles the job. */
    private void launchAdmitted(QueuedJob.Start start, Examined.Passed passed, RunningJob job) {
        var jobId = job.latest.jobId();
        var handedOn = false;
        try {
            supervision.start("admit-" + jobId,
                    failure -> LOGGER.warn(failure, WARN.HELD_JOB_NOT_ADMITTED, jobId, failure.getMessage()),
                    () -> run(job, launchOf(start, passed, job)));
            handedOn = true;
        } finally {
            if (!handedOn) {
                settleUnlaunched(job, new JobLog(job.store.logPath(jobId)));
            }
        }
    }

    /** @return the jobs held at their start, in the order they will be admitted */
    public List<HeldJob> heldJobs() {
        return queued.values().stream().filter(waiting -> waiting.start().isPresent())
                .sorted(Comparator.comparingLong(QueuedJob::order))
                .map(waiting -> new HeldJob(waiting.job().jobId(),
                        waiting.start().orElseThrow().request().request().projectId(), waiting.job().createdAt()))
                .toList();
    }

    /**
     * Excludes a running job's budget from this instant until {@link #resumeBudget(JobId)}: the hold time of a
     * continuing worker does not count toward the worker budget (Model Work § Continuing after a Question, Budget).
     *
     * @param jobId the running job
     */
    public void pauseBudget(JobId jobId) {
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        var job = running.get(jobId);
        if (job != null) {
            job.pauseBudget(clock.instant());
        }
    }

    /**
     * Resumes the budget of a running job paused by {@link #pauseBudget(JobId)}, with the remaining budget as it stood
     * when the hold began.
     *
     * @param jobId the running job
     */
    public void resumeBudget(JobId jobId) {
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        var job = running.get(jobId);
        if (job != null) {
            job.resumeBudget(clock.instant());
        }
    }

    /**
     * Stops the admission of jobs for the drain: from now on a job whose start is asked for is verified and recorded
     * {@code queued}, and never spawned. The decision is taken under the admission lock, so no start admitted before
     * this call is missing from {@link #runningJobs()} after it.
     */
    public void stopAdmitting() {
        admission.lock();
        try {
            draining = true;
        } finally {
            admission.unlock();
        }
    }

    /**
     * Readmits jobs after a withdrawn drain: the runner admits new jobs again, and the jobs recorded {@code queued}
     * during the drain are settled {@code killed} without a signal, so none stays queued without a drain to close it.
     * A job that was held at its start waits on and is admitted like before the drain.
     * The decision is taken under the admission lock, so a start admitted after this call is never queued.
     */
    public void readmit() {
        admission.lock();
        try {
            draining = false;
        } finally {
            admission.unlock();
        }
        settleQueued(waiting -> waiting.start().isEmpty());
        // on another thread, so that a disk that does not answer keeps no drain from its withdrawal
        admitHeldApart();
    }

    /** @return the jobs recorded {@code queued} and not settled yet */
    public Set<JobId> queuedJobs() {
        return Set.copyOf(queued.keySet());
    }

    /**
     * Settles every job still {@code queued} as {@code killed} without a signal (outcome row 4), as the drain does at
     * exit.
     *
     * @return the jobs settled by this call
     */
    public List<JobId> settleQueued() {
        return settleQueued(_ -> true);
    }

    private List<JobId> settleQueued(Predicate<QueuedJob> which) {
        return queued.values().stream().filter(which).filter(waiting -> cancelQueued(waiting, CancelCause.DRAIN))
                .map(waiting -> waiting.job().jobId()).toList();
    }

    private boolean settleQueued(QueuedJob waiting, OutcomeDerivation.Outcome outcome) {
        return settleQueued(waiting, outcome, () -> {
        });
    }

    /** As {@link #settleQueued(QueuedJob, OutcomeDerivation.Outcome)}, with a step between the record and its announcement. */
    private boolean settleQueued(QueuedJob waiting, OutcomeDerivation.Outcome outcome, Runnable recorded) {
        var settled = waiting.job().toBuilder().status(Status.ENDED).fate(outcome.fate())
                .outcomeRow(outcome.row()).endedAt(clock.instant()).build();
        if (settleRecord(waiting.store(), settled)) {
            recorded.run();
            remember(settled);
            stores.remove(settled.jobId());
            return true;
        }
        return false;
    }

    /**
     * Reads the record of a job this runner started: a settled record from the runner's bounded window of them, a job
     * whose fate is not recorded yet from its store.
     *
     * @param jobId the job
     * @return the record; empty for a job this runner did not start, or for a settled one outside the window
     * @throws StoreRefusal         if the record is unreadable
     * @throws UncheckedIOException if the record cannot be read
     */
    @Override
    public Optional<JobRecord> recordOf(JobId jobId) {
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        var settled = settledRecords.get(jobId);
        if (settled != null) {
            return Optional.of(settled);
        }
        return Optional.ofNullable(stores.get(jobId)).flatMap(store -> store.read(jobId));
    }

    /** @return the stores the runner holds for jobs whose settlement has not recorded their fate yet */
    int storesHeld() {
        return stores.size();
    }

    /** Keeps a settled record for {@link #recordOf(JobId)}, evicting the oldest beyond the configured bound. */
    private void remember(JobRecord settled) {
        synchronized (settledRecords) {
            settledRecords.put(settled.jobId(), settled);
            while (settledRecords.size() > settledRecordsKept) {
                var eldest = settledRecords.keySet().iterator().next();
                settledRecords.remove(eldest);
            }
        }
        if (preparation.prepares(settled.jobId())) {
            try {
                preparation.installedBy(settled.jobId()).ifPresent(requirements::installed);
                preparation.compare(settled.jobId());
            } finally {
                // whatever git cannot say of the tree, the jobs that wait for the run learn its end
                underAdmission(() -> preparation.settled(settled, draining));
            }
        }
    }

    /**
     * Starts the job of a job state through the engine port.
     *
     * @param request the state the job is started for
     * @return the started job, or the refusal: {@value #PRIMITIVE_WITHOUT_JOB} for a primitive without a job spec,
     *         otherwise the refusal of the job's verification
     */
    @Override
    public JobStarter.StartResult start(JobStarter.StartRequest request) {
        Objects.requireNonNull(request, ARG_REQUEST);
        var job = primitives.resolve(request).filter(resolved -> resolved.kind() != JobId.Kind.LLM);
        if (job.isEmpty()) {
            return new JobStarter.StartResult.Refused(PRIMITIVE_WITHOUT_JOB);
        }
        return switch (start(job.get())) {
            case JobRunner.StartResult.Started(var jobId) -> new JobStarter.StartResult.Started(jobId.value());
            case JobRunner.StartResult.Refused(var reason) -> new JobStarter.StartResult.Refused(reason);
        };
    }

    /** @return the jobs whose process has not been settled yet */
    public Set<JobId> runningJobs() {
        return Set.copyOf(running.keySet());
    }

    /**
     * Waits until a job is settled, a job held at its start included.
     *
     * @param jobId   the job
     * @param timeout how long to wait at most
     * @return the settled record; empty if the job did not settle within the timeout, the waiting thread was
     *         interrupted, or the runner does not know the job
     */
    public Optional<JobRecord> awaitSettled(JobId jobId, Duration timeout) {
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        Objects.requireNonNull(timeout, "timeout");
        var deadline = System.nanoTime() + timeout.toNanos();
        try {
            var waiting = queued.get(jobId);
            if (waiting != null && waiting.start().isPresent()) {
                waiting.left().get(Math.max(0, timeout.toMillis()), TimeUnit.MILLISECONDS);
            }
        } catch (TimeoutException | ExecutionException _) {
            return Optional.empty();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
        var job = running.get(jobId);
        if (job == null) {
            return recordOf(jobId).filter(found -> found.status().isSettled());
        }
        try {
            return Optional.of(job.settled.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS))
                    .filter(found -> found.status().isSettled());
        } catch (TimeoutException | ExecutionException _) {
            return Optional.empty();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /**
     * Answers a removal of a working tree that runs in this process, not as a job. The tree must be left alone while a
     * job of this runner works in it, while a process group that outlived its termination still lives there, and while
     * the tree is being created anew. A job that is queued or held has not begun and occupies nothing.
     *
     * @param tree the root of a working tree, by any path that names it
     * @return whether the tree must not be removed now
     */
    public boolean occupied(Path tree) {
        var root = OccupiedTrees.canonical(Objects.requireNonNull(tree, "tree"));
        // the jobs first: a survivor is noted before its job leaves them, so a job that ends in between is not missed
        return isWorkedIn(root) || occupiedTrees.occupied(root);
    }

    private boolean isWorkedIn(Path tree) {
        admission.lock();
        try {
            return running.values().stream().anyMatch(job -> job.worksIn(tree));
        } finally {
            admission.unlock();
        }
    }

    /**
     * Carries out a change of a linked worktree that runs in this process and not as a job of this runner: the creation
     * of a tree or its removal by an adapter of {@link PlanWorktrees}. The git metadata of the project is compared
     * before the change, and after a change that answers {@code Done} its baseline is moved over the parts of this one
     * worktree, as after a {@code git worktree} job. Without that the next comparison takes the link file and the
     * administration files of the tree for tampering and stops the project. A job that starts or ends beside the change
     * does not count those files.
     * <p>
     * A failed change moves nothing: what it left behind is a difference. The caller asks {@link #occupied(Path)} before a
     * removal and makes one change of a tree at a time; this method does neither.
     *
     * @param enrolment the verified enrolment of the project
     * @param tree      the root of the worktree
     * @param change    creates or removes it
     * @param <T>       what the change answers
     * @return the answer of the change; {@code git_metadata_changed} without carrying it out when the git metadata of
     *         the project differ from their baseline already
     */
    public <T> PlanWorktrees.Outcome<T> changingWorktree(ProjectEnrolment enrolment, Path tree,
            Supplier<PlanWorktrees.Outcome<T>> change) {
        Objects.requireNonNull(change, "change");
        var root = projectRoot(enrolment);
        var store = baselineStore(enrolment);
        var worktree = OccupiedTrees.canonical(tree);
        if (metadataOf(root, store, enrolment.projectId()) instanceof GitMetadataGuard.Changed) {
            return new PlanWorktrees.Outcome.Failed<>(GIT_METADATA_CHANGED);
        }
        var parts = worktreeParts(root, List.of(worktree));
        changingWorktrees.put(worktree, parts);
        try {
            var outcome = change.get();
            if (outcome instanceof PlanWorktrees.Outcome.Done) {
                gitMetadataGuard.advance(root, store, GitMetadataGuard.Advance.WORKTREE,
                        refreshedWorktreeParts(root, parts), GitMetadataDigest.Configuration.NONE);
            }
            return outcome;
        } finally {
            // counted first: a comparison that no longer finds the change reads the files again
            endedChanges.incrementAndGet();
            changingWorktrees.remove(worktree);
        }
    }

    /**
     * Settles a refused job in the one write of its record and, when a git metadata change decided the refusal, reports
     * it after the record is durable: the security audit record, the WARN and the sink.
     *
     * @param queuedRecord the record of a job that was held before it was refused; {@code null} for a new job
     */
    private JobRunner.StartResult settleRefused(QueuedJob.Start start, Examined.Declined declined,
            @Nullable JobRecord queuedRecord) {
        var request = start.request();
        var reason = declined.reason();
        var enrolment = declined.enrolment();
        var outcome = OutcomeDerivation.derive(new RefusedBeforeSpawn(reason));
        var now = clock.instant();
        JobRecord settled;
        try (var transaction = lockManager.openTransaction()) {
            var draft = queuedRecord != null ? queuedRecord.toBuilder().argvDigest(null)
                    : newRecord(start.store().allocate(transaction, request.kind(), request.scope()), request.scope(),
                    start.budget(), null, now);
            if (enrolment != null) {
                withBuildEgress(draft, request.kind(), enrolment);
            }
            settled = draft.status(Status.REFUSED)
                    .fate(outcome.fate()).outcomeRow(outcome.row()).refusalReason(reason).endedAt(now).build();
            start.store().writeFate(transaction, settled);
        }
        stores.remove(settled.jobId());
        remember(settled);
        LOGGER.info(INFO.JOB_SETTLED, settled.jobId(), settled.fate().wireName(), settled.outcomeRow());
        if (declined.projectRoot() != null && declined.parts() != null) {
            reportChange(request.request().projectId(), declined.projectRoot(), GitMetadataChangeSink.Point.GIT_JOB,
                    settled.jobId(), declined.parts());
        }
        return new JobRunner.StartResult.Refused(reason);
    }

    /**
     * Launches a job whose first record is written and, when its launch report arrives in time, writes its post-spawn
     * record. For a held one it starts the preparation the job waits for, when the job is the first to need it.
     */
    private JobRunner.StartResult launch(QueuedJob.Start start, Examined.Passed passed, Entered entered) {
        startPreparation(start, passed, entered);
        var job = entered.job();
        if (job != null) {
            return run(job, launchOf(start, passed, job));
        }
        if (passed.site().renewals() != preparation.renewals()) {
            // its tree was created anew while it was examined, and the pass that followed did not see it yet
            admitHeld();
        }
        return new JobRunner.StartResult.Started(entered.first().jobId());
    }

    private Function<Path, Launch> launchOf(QueuedJob.Start start, Examined.Passed passed, RunningJob job) {
        var hooks = start.request().request().runRepositoryHooks();
        return log -> launchWithEgress(passed.job(), start.request(), job, log, hooks, start.budget());
    }

    /**
     * A job whose first record is written.
     *
     * @param first       the record, {@code running} or {@code queued}
     * @param job         the running job; {@code null} for a queued one
     * @param preparation the new run the job waits for and the caller starts; {@code null} for none
     */
    private record Entered(JobRecord first, @Nullable RunningJob job, TreePreparation.@Nullable Run preparation) {
    }

    /**
     * What became of a start.
     *
     * @param examined whether the job may run
     * @param entered  its record; {@code null} for a job that was refused
     */
    private record Attempt(Examined examined, @Nullable Entered entered) {

        /** @return the record of a job that may run */
        private Entered recorded() {
            return Objects.requireNonNull(entered, "entered");
        }
    }

    /**
     * What decides whether a job is recorded as running or held. Everything that reads a file is read before the
     * admission lock is taken.
     *
     * @param waiting    the held job to admit; {@code null} for a new one
     * @param root       the canonical root of the project
     * @param parts      the parts of the git metadata the job may change
     * @param spaceShort whether a short disk holds the job
     */
    @Builder
    private record Entry(@Nullable QueuedJob waiting, Path root, SortedSet<String> parts, boolean spaceShort) {
    }

    /**
     * Why a job waits at its start.
     *
     * @param cause   what it waits for
     * @param awaited the preparation it waits for; {@code null} for another cause
     */
    private record Hold(String cause, TreePreparation.@Nullable Wait awaited) {
    }

    /**
     * Writes the first record of a job, or replaces the queued record of a held one, and registers a running job.
     *
     * @param waiting     the held job to admit, which stays as it is when it must wait on; {@code null} for a new one,
     *                    which is recorded {@code queued} when it must wait
     * @param occupations the number of occupied trees before the job was examined
     * @return empty when a tree was occupied since then, so that the job has to be examined again; nothing is written
     */
    private Optional<Entered> enter(QueuedJob.Start start, Examined.Passed passed, @Nullable QueuedJob waiting,
            long occupations) {
        var request = start.request();
        var verified = passed.job();
        var root = projectRoot(verified.enrolment());
        // the parts are read before the admission lock: a worker's link file is untrusted input, and one that never
        // answers must not stall the admission of every job of the runtime; the same holds for a disk
        var parts = worktreeParts(root, request);
        var spaceShort = waiting == null && heldBySpace(request, root);
        var entry = Entry.builder().waiting(waiting).root(root).parts(parts).spaceShort(spaceShort).build();
        admission.lock();
        try {
            return occupiedTrees.occupations() == occupations ? Optional.of(enter(start, passed, entry))
                    : Optional.empty();
        } finally {
            admission.unlock();
        }
    }

    /** Decides under the admission lock whether the job runs or waits. */
    private Entered enter(QueuedJob.Start start, Examined.Passed passed, Entry entry) {
        var waiting = entry.waiting();
        if (waiting != null && draining) {
            return new Entered(waiting.job(), null, null);
        }
        var hold = draining ? Optional.<Hold>empty() : holdOf(start, passed, entry);
        if (waiting != null && hold.isPresent()) {
            return waitOn(waiting, hold.get());
        }
        var recorded = false;
        try {
            var entered = enterRecord(start, passed, entry, hold.orElse(null));
            recorded = true;
            return entered;
        } finally {
            if (!recorded) {
                hold.ifPresent(this::giveUp);
            }
        }
    }

    private Optional<Hold> holdOf(QueuedJob.Start start, Examined.Passed passed, Entry entry) {
        return entry.spaceShort() ? Optional.of(new Hold(DISK_SHORT, null))
                : holdInTree(start, passed.site(), entry.waiting());
    }

    /** Writes the record of a job under the admission lock and registers it, as a running job or as a held one. */
    private Entered enterRecord(QueuedJob.Start start, Examined.Passed passed, Entry entry, @Nullable Hold hold) {
        var request = start.request();
        var verified = passed.job();
        var waiting = entry.waiting();
        var tree = passed.site().tree();
        JobRecord first;
        try (var transaction = lockManager.openTransaction()) {
            var jobId = waiting != null ? waiting.job().jobId()
                    : start.store().allocate(transaction, request.kind(), request.scope());
            if (start.preparation() != null) {
                // before the job can be found and cancelled: its end is the end of the run
                preparation.bind(start.preparation(), jobId);
            }
            var draft = waiting != null ? waiting.job().toBuilder()
                    : newRecord(jobId, request.scope(), start.budget(), null, clock.instant());
            draft.argvDigest(argvDigest(verified.argv())).templateSource(verified.templateSource())
                    .tree(isRecordedIn(start) && tree != null ? tree.toString() : null);
            withBuildEgress(draft, request.kind(), verified.enrolment());
            first = hold == null ? admit(transaction, start.store(), draft)
                    : hold(transaction, start, draft.status(Status.QUEUED).build());
        }
        if (hold != null) {
            return waitOn(enqueue(start, first, entry.root(), hold.cause()), hold);
        }
        var job = register(first, start.store(), start.budget(), Set.of(), entry.root(),
                new GitBaseline(baselineStore(verified.enrolment()), advanceOf(request), entry.parts(),
                        passed.snapshot(), worktreeSubcommand(request).orElse(null),
                        verified.enrolment().projectId()));
        job.ifPresent(admitted -> workIn(admitted, start, entry.root(), tree));
        return new Entered(first, job.orElse(null), null);
    }

    /** Gives up the run a job was the first to need when the job itself could not be recorded: nobody starts it. */
    private void giveUp(Hold hold) {
        if (hold.awaited() != null && hold.awaited().fresh()) {
            preparation.abandon(hold.awaited().run());
        }
    }

    /** @return whether the record of the job names its tree: that of a build, and that of the script that sets it up */
    private static boolean isRecordedIn(QueuedJob.Start start) {
        return start.request().kind() == JobId.Kind.BUILD || start.preparation() != null;
    }

    private void workIn(RunningJob job, QueuedJob.Start start, Path root, @Nullable Path tree) {
        job.workIn(tree);
        if (tree == null) {
            return;
        }
        if (start.preparation() == null) {
            if (start.request().kind() == JobId.Kind.BUILD) {
                treeSetup.worked(tree);
            }
        } else if (start.preparation().need().step() instanceof TreePreparation.Step.Setup) {
            var identity = start.preparation().need().identity();
            job.setUp(new TreeSetupCheck(Objects.requireNonNull(treeStatus, "treeStatus"), root, tree,
                    treeSetup.left(tree, identity).orElse(null), () -> treeSetup.leaveAlone(tree, identity)));
        }
    }

    /**
     * Whether a job waits because its tree is being prepared or created anew, or a preparation because another build runs
     * in the tree: they never run beside each other. It is decided under the admission lock.
     */
    private Optional<Hold> holdInTree(QueuedJob.Start start, Site site, @Nullable QueuedJob waiting) {
        var tree = site.tree();
        if (tree == null) {
            return Optional.empty();
        }
        var run = start.preparation();
        if (run != null) {
            return isTreeFreeFor(run, tree) ? Optional.empty() : Optional.of(new Hold(TREE_BUILDING, null));
        }
        if (site.renewals() != preparation.renewals()) {
            // what was read of the tree belongs to the one before
            return Optional.of(new Hold(TREE_PREPARING, null));
        }
        if (start.request().kind() != JobId.Kind.BUILD && site.needs().own().isEmpty()) {
            return preparation.isTaken(tree) || treeSetup.isDue(tree) && preparation.isActiveIn(tree)
                    ? Optional.of(new Hold(TREE_PREPARING, null)) : Optional.empty();
        }
        var due = site.needs().due(treeSetup).stream()
                .filter(need -> waiting == null || !waiting.isPreparedFor(need) || preparation.isForgotten(need)).toList();
        return preparation.before(tree, due).map(awaited -> new Hold(TREE_PREPARING, awaited));
    }

    /** Whether no job runs in a tree that a preparation cannot run beside. */
    private boolean isTreeFreeFor(TreePreparation.Run run, Path tree) {
        // what a git job changes beside the script, or beside an installation before it, would be taken for theirs;
        // a worker builds in its own tree
        if (run.need().step() instanceof TreePreparation.Step.Setup || treeSetup.isDue(tree)) {
            return running.values().stream().noneMatch(job -> job.worksIn(tree));
        }
        return running.values().stream().noneMatch(job -> job.buildsIn(tree));
    }

    /** @return the held job, with the run the caller starts when the job is the first to need it */
    private static Entered waitOn(QueuedJob waiting, Hold hold) {
        var awaited = hold.awaited();
        if (awaited == null) {
            return new Entered(waiting.job(), null, null);
        }
        if (awaited.due()) {
            waiting.needs(awaited.run());
        }
        return new Entered(waiting.job(), null, awaited.fresh() ? awaited.run() : null);
    }

    private static JobRecord hold(LockTransaction transaction, QueuedJob.Start start, JobRecord first) {
        start.store().writeQueued(transaction, first);
        return first;
    }

    /** Lets a recorded job wait. Its transaction has ended, so no job waits whose start answered with a fault. */
    private QueuedJob enqueue(QueuedJob.Start start, JobRecord first, Path root, String cause) {
        var held = QueuedJob.held(queueOrder.incrementAndGet(), first, start, root);
        stores.put(first.jobId(), start.store());
        queued.put(first.jobId(), held);
        LOGGER.info(INFO.JOB_HELD, first.jobId(), cause);
        return held;
    }

    private static void withBuildEgress(JobRecord.JobRecordBuilder builder, JobId.Kind kind,
            ProjectEnrolment enrolment) {
        if (kind == JobId.Kind.BUILD || kind == JobId.Kind.PROJECT_SCRIPT) {
            var open = enrolment.buildNetwork() == ProjectEnrolment.BuildNetwork.OPEN;
            builder.egress(open ? Egress.OPEN : Egress.UNENFORCED)
                    .egressHosts(open ? List.of() : enrolment.egressHosts());
        }
    }

    private PmExecLauncher.Launch launchWithEgress(VerifiedJob verified, JobRunner.StartRequest<JobRequest> request,
            RunningJob runningJob, Path log, boolean hooks, JobBudget budget) {
        var jobId = runningJob.latest.jobId();
        Map<String, String> env = hooks ? environment.of(verified, jobId, true)
                : environment.of(verified, jobId);
        var argv = verified.argv();
        if (jobId.kind() == JobId.Kind.BUILD || jobId.kind() == JobId.Kind.PROJECT_SCRIPT) {
            BuildEgress egress;
            var recordMode = jobId.kind() == JobId.Kind.BUILD
                    && request.scope().type() == JobRecord.Scope.Type.ENTRY
                    && !Files.exists(new EnrolmentStore(base)
                    .file(verified.enrolment().projectId()));
            try {
                egress = BuildEgress.start(jobId.value(), verified.enrolment(), audit, recordMode, _ -> {
                });
            } catch (IOException failure) {
                throw new UncheckedIOException("The build egress proxy cannot be started", failure);
            }
            runningJob.egress(egress);
            argv = egress.toolArguments(verified.argv(), budget.key());
            var proxyUrl = egress.proxyUrl();
            if (proxyUrl.isPresent()) {
                var copy = new TreeMap<>(env);
                copy.put(JobEnvironmentComposer.HTTPS_PROXY, proxyUrl.get());
                copy.put(JobEnvironmentComposer.HTTP_PROXY, proxyUrl.get());
                copy.put(JobEnvironmentComposer.NO_PROXY, "localhost,127.0.0.1");
                env = copy;
            }
        }
        var setsUp = runningJob.setup;
        var stdin = request.stdin() == null ? null : request.stdin().getBytes(StandardCharsets.UTF_8);
        return PmExecLauncher.Launch.builder().workingDirectory(verified.workingDirectory()).argv(argv)
                .environment(env).stdin(setsUp == null ? stdin : setsUp.input(runningJob.latest)).log(log)
                .confinement(setsUp == null
                        ? confinementComposer.forJob(verified.enrolment(), jobId, List.of(), null, null, hooks)
                        : confinementComposer.forTreeSetup(verified.enrolment(), jobId, setsUp.tree()))
                .build();
    }

    /**
     * Launches a job whose write-ahead record is written, waits for its launch report for at most
     * {@link #REPORT_WAIT}, writes the post-spawn record when the report arrived and hands the job to the virtual
     * thread that waits for its end.
     * <p>
     * A job whose launch cannot be composed or whose launcher cannot be started had no process: it is settled as the
     * launcher's exit {@value #EXECVE_FAILED}, unless a cancel was answered {@code true} before its settlement closed
     * the cancel door, which settles it by the cause of that cancel as on every other path
     * ({@code settleUnlaunched}); a cancel after the door closed is answered {@code false}. It leaves the running jobs
     * before this method returns or throws. A launcher that cannot be started answers the started job; an
     * exception of the composition of the launch (the caller's environment, the {@link Launch} it is checked by, the
     * process builder) is passed on to the caller of the start once the job is settled.
     * <p>
     * A job whose process was started leaves the running jobs only settled as well: when its post-spawn record cannot
     * be written, or the thread that waits for it cannot be started, its process group is terminated and the job is
     * settled from its observed end ({@code settleUnsupervised}) before the failure is passed on to the caller. A
     * failure of the thread that waits for the job ({@code supervise}) is logged with {@code PM_RUNTIME-208} after that
     * thread's fallback settlement has been attempted.
     */
    private JobRunner.StartResult run(RunningJob job, Function<Path, Launch> launchOf) {
        var jobId = job.latest.jobId();
        var log = new JobLog(job.store.logPath(jobId));
        var spawnedAt = clock.instant();
        if (job.latest.kind() == JobId.Kind.LLM && job.projectRoot != null && job.gitBaseline != null
                && job.gitBaseline.store() != null) {
            gitMetadataGuard.record(job.projectRoot, job.gitBaseline.store());
        }
        Launched launched;
        @Nullable Launch launch = null;
        var started = false;
        var explained = false;
        try {
            launch = launchOf.apply(log.path());
            launched = launcher.launch(launch);
            started = true;
        } catch (IOException e) {
            explained = true;
            LOGGER.warn(e, WARN.JOB_LAUNCHER_NOT_STARTED, jobId, e.getMessage());
            return new JobRunner.StartResult.Started(jobId);
        } finally {
            if (!started) {
                if (!explained) {
                    LOGGER.warn(WARN.JOB_LAUNCHER_NOT_STARTED, jobId,
                            "the launch could not be composed, the failure is passed on to the caller");
                }
                settleUnlaunched(job, log);
            }
        }
        var supervised = false;
        var observedLength = 0L;
        @Nullable JobRecord reported = null;
        try {
            job.launched(launched.process());
            if (tracksDescendants(job.latest.kind()) || job.setup != null) {
                // step 3a: the descendants a probe, a worker or the script that sets a tree up may leave the group with,
                // recorded while it runs.
                // A worker is wired here rather than by the supervisor because this runner starts every job it is
                // given, a worker included (ADR runtime-job/013, decision of PLAN-29).
                job.tracks(new ProcessTreeTracker(launched.pid()));
                job.refreshTree();
            }
            var awaited = awaitReport(job, launched.process(), log, spawnedAt.plus(reportWait(job.budget)));
            observedLength = awaited.observedLength();
            if (awaited.report() != null) {
                reported = postSpawnRecord(job.latest, awaited.report(), spawnedAt,
                        launch != null && !launch.confinement().readOnlyPaths().isEmpty());
                writePostSpawn(job, reported);
            }
            var length = observedLength;
            supervision.start("job-" + jobId,
                    failure -> LOGGER.error(failure, ERROR.JOB_SUPERVISION_FAILED, jobId, failure),
                    () -> supervise(job, launched, spawnedAt, length));
            supervised = true;
        } finally {
            if (!supervised) {
                settleUnsupervised(job, launched, reported, spawnedAt, observedLength);
            }
        }
        return new JobRunner.StartResult.Started(jobId);
    }

    /**
     * @param kind the kind of a job the runner starts
     * @return whether termination step 3a records its descendants: a probe and a worker, whose children may leave the
     *         process group the launcher created
     */
    static boolean tracksDescendants(JobId.Kind kind) {
        return kind == JobId.Kind.PROBE || kind == JobId.Kind.LLM;
    }

    /** The record that replaces the write-ahead record once the launch report is read. */
    private static JobRecord postSpawnRecord(JobRecord writeAhead, LaunchReport report, Instant spawnedAt,
            boolean readOnlySent) {
        var builder = writeAhead.toBuilder().pid(report.pid()).processStartedAt(report.processStartedAt())
                .spawnedAt(spawnedAt).confinement(report.confinement()).landlockAbi(report.landlockAbi());
        if (report.seccomp() != null) {
            builder.seccomp(report.seccomp());
        }
        if (writeAhead.kind() == JobId.Kind.LLM) {
            builder.gitMetadata(gitMetadataFor(report.gitMetadata(), readOnlySent));
        }
        return builder.build();
    }

    /**
     * @param reported     the launcher's git-metadata value; {@code null} when the report names none
     * @param readOnlySent whether the composition sent at least one read-only git-metadata path
     * @return the value the worker's record carries: a launcher cannot have enforced git metadata when the composition
     *         sent no read-only path for it, so the record then states {@code unenforced} whatever the report says
     */
    static GitMetadata gitMetadataFor(@Nullable GitMetadata reported, boolean readOnlySent) {
        return reported != null && readOnlySent ? reported : GitMetadata.UNENFORCED;
    }

    /**
     * The post-spawn replace: from it on the job counts as running.
     *
     * @throws UncheckedIOException if the record cannot be written
     * @throws StoreRefusal         if the record of the job is unreadable
     */
    private void writePostSpawn(RunningJob job, JobRecord postSpawn) {
        try (var transaction = lockManager.openTransaction()) {
            job.store.writePostSpawn(transaction, postSpawn);
        }
        job.latest = postSpawn;
        LOGGER.info(INFO.JOB_STARTED, postSpawn.jobId(), postSpawn.kind().wireName(), postSpawn.pid(),
                job.budget.seconds());
    }

    /**
     * Settles a job whose process was started and that was never handed to the virtual thread that waits for it,
     * because its post-spawn record could not be written or the thread could not be started. Its process group is
     * terminated, its end is awaited, and it is settled from what the runner observed, as an ended job is, before the
     * failure is passed on to the caller of the start.
     * <p>
     * No termination of the outcome derivation names this end, so none is recorded and the evidence decides: a group
     * that the runner's signal ended is {@code killed} by row 4, a process ended by any other signal, the closest row
     * the specification names; a process that had exited before the signal is decided by its exit like every ended
     * job. A cancel that was answered {@code true} before the cancel door closed, which {@link #terminateAndSettle} does
     * when it has observed the end of the process, decides it by its cause, as it would have on the waiting thread; a
     * cancel after the door closed is answered {@code false}. The settled record carries the PID and the process start
     * of the launch report, also when its post-spawn record was not written, because the process ran.
     *
     * @param reported the post-spawn record of the launch report; {@code null} for a launcher that wrote no report
     */
    private void settleUnsupervised(RunningJob job, Launched launched, @Nullable JobRecord reported,
            Instant spawnedAt, long observedLength) {
        var interrupted = false;
        try {
            if (reported != null && !job.latest.isSpawnRecorded()) {
                job.latest = reported;
            }
            interrupted = terminateAndSettle(job, launched, spawnedAt, observedLength);
        } finally {
            leave(job, interrupted);
        }
    }

    /**
     * Ends the process of a job whose end the runner has not observed, waits for it for at most the kill settle bound
     * and settles the job from what it observed then. No termination is recorded except the cause the cancel door of the job returns when it is closed
     * after the end of the process was observed, that of a cancel answered {@code true} before it closed or of the
     * budget, which decides the fate as it would have on the waiting thread; otherwise the evidence decides.
     *
     * @return whether the wait for the process was interrupted
     */
    boolean terminateAndSettle(RunningJob job, Launched launched, Instant spawnedAt, long observedLength) {
        var terminated = terminateByHandle(job.latest.jobId(), launched);
        var exit = waitFor(launched.process(), termination.killSettle());
        var endedAt = clock.instant();
        // the end of the process is observed: the cancel door closes here and the cause it returns is the one read;
        // the settlement runs in close(), so an error of the audit stays primary and a settlement fault is suppressed
        try (var _ = (CloseAction) () -> settleEnded(job, Ended.builder()
                     .spawnedAt(spawnedAt)
                     .endedAt(endedAt)
                     .exitValue(exit.value())
                     .termination(job.closeCancelDoor().orElse(null))
                     .cancelBeforeGroup(terminated.cancelBeforeGroup())
                     .build(), observedLength)) {
            noteSurvivingGroup(job, launched, terminated, exit);
            auditSurvivors(job, job.sweepTree());
        }
        return exit.interrupted();
    }

    /**
     * Terminates the process group of a job by the PID of its process handle, never by the one its log reports: this
     * path must end the process the runner started, and a report that differs would leave it running. A PID whose live process started elsewhere was reused and is not signalled; a group
     * that outlived its leader is still the job's and is terminated with steps 1 to 3, and step 4 (the bare PID) is
     * skipped because the leader has ended. When the termination protocol does not reach the job (its signal is
     * refused, or it fails with an exception or an error), the process is destroyed through its handle, so it is never
     * left running; the failure of the protocol is logged with {@code PM_RUNTIME-132} and not passed on, so it does not
     * replace a failure this path follows.
     *
     * @return how the termination went; no ending when no signal was sent or the protocol failed
     */
    // java:S1181 does not apply: an Error of the signalling primitive is caught only so the process is destroyed
    // through its handle and the job can still be settled, not to swallow it; the failure is logged.
    @SuppressWarnings("java:S1181") // last-resort handler recorded in ADR 035 class (c); Job Runtime § Process Termination & Cancellation Protocol is context only
    Terminated terminateByHandle(JobId jobId, Launched launched) {
        var reached = false;
        var terminated = Terminated.NOT_SIGNALLED;
        try {
            // A PID reused by another process is not signalled; a group that outlived its leader is still the job's.
            if (!pidReused(launched)) {
                terminated = terminate(launched);
                reached = terminated.ending() != Ending.SIGNAL_REFUSED;
            }
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException | Error e) {
            // The failure can be a PID the protocol refuses, a failed signal call (ProcessGroupSignals), or an error of
            // the primitive; this last-resort catch is recorded in ADR 035 class (c). The descendant audit's catch is
            // its own site in ADR 035 class (c), NECESSARY by contract text (LockManager.openTransaction).
            LOGGER.warn(e, WARN.JOB_TERMINATION_FAILED, jobId, e.getMessage());
        } finally {
            if (!reached) {
                launched.process().destroyForcibly();
            }
        }
        return terminated;
    }

    /**
     * How the termination of a job went.
     *
     * @param ending            how the group ended; {@code null} when no signal was sent or the protocol failed
     * @param cancelBeforeGroup whether the termination reached the job before its group existed
     * @param leaderStartedAt   the start instant of the leader, read before the first signal; {@code null} when it had
     *                          ended by then or the platform reports none
     */
    record Terminated(@Nullable Ending ending, boolean cancelBeforeGroup, @Nullable Instant leaderStartedAt) {

        private static final Terminated NOT_SIGNALLED = new Terminated(null, false, null);
    }

    private Terminated terminate(Launched launched) {
        var leaderStartedAt = ProcessHandle.of(launched.pid()).flatMap(handle -> handle.info().startInstant())
                .orElse(null);
        var report = termination.terminate(launched.pid(), launched.process().isAlive());
        return new Terminated(report.ending(), report.cancelBeforeGroup(), leaderStartedAt);
    }

    /**
     * Terminates a job for a cancel or its budget. A PID reused by another process is not signalled; a group that
     * outlived its leader is still the job's. Where the signals do not reach the process, it is destroyed through its
     * handle.
     */
    private Terminated terminateFor(Termination cause, JobId jobId, Launched launched) {
        if (pidReused(launched)) {
            launched.process().destroyForcibly();
            return Terminated.NOT_SIGNALLED;
        }
        var terminated = terminate(launched);
        if (terminated.ending() == Ending.GROUP_KILLED) {
            LOGGER.warn(WARN.JOB_TERMINATION_ESCALATED, jobId, launched.pid(), cause.name());
        } else if (terminated.ending() == Ending.SIGNAL_REFUSED) {
            launched.process().destroyForcibly();
        }
        return terminated;
    }

    /**
     * Notes a process group that outlived the termination of its job: a leader without an exit, or a member the group
     * still has after its {@code SIGKILL} or after a signal the kernel refused. The job's tree is occupied from here
     * on, before the settlement that follows frees its slot, and the group is audited as {@value #PROCESS_SURVIVED}.
     */
    private void noteSurvivingGroup(RunningJob job, Launched launched, Terminated terminated, Exit exit) {
        var group = launched.pid();
        var survived = exit.value() == null || switch (terminated.ending()) {
            case GROUP_KILLED -> !termination.awaitGroupGone(group, exit.left());
            case SIGNAL_REFUSED -> termination.groupAlive(group);
            case null, default -> false;
        };
        if (!survived) {
            return;
        }
        var current = job.latest;
        if (job.workingTree != null) {
            occupiedTrees.occupy(job.workingTree, group, terminated.leaderStartedAt());
        }
        LOGGER.warn(WARN.JOB_PROCESS_SURVIVED, current.jobId(), group,
                job.workingTree == null ? "none" : job.workingTree);
        var details = new HashMap<String, Object>();
        details.put(DETAIL_JOB_ID, current.jobId().value());
        details.put(DETAIL_PID, group);
        var startedAt = terminated.leaderStartedAt() != null ? terminated.leaderStartedAt()
                : current.processStartedAt();
        if (startedAt != null) {
            details.put(DETAIL_PROCESS_STARTED_AT, startedAt.toString());
        }
        auditSurvivor(current.jobId(), PROCESS_SURVIVED, details);
    }

    /**
     * Whether the PID of a started process now names another process, so that neither its group nor the PID itself may
     * be signalled. A PID that no process owns any more was not reused: a process group still living under that id is
     * the job's surviving group, and a group that is gone answers {@code ESRCH}. A live process of that PID that
     * started at another instant is a reused PID. A caller that must end the job anyway destroys the started process
     * through its handle, never by its PID.
     */
    static boolean pidReused(Launched launched) {
        return pidReused(launched, ProcessHandle::of);
    }

    /**
     * The same decision over the seam a test replaces: where the handle of the PID is read. No single platform produces
     * the four answers with real handles deterministically. On Linux and macOS an empty own instant is the normal
     * signature of a reuse: the JDK answers the info of a handle with an empty instant whenever the handle's own start
     * time differs from the one the PID now carries, so the stale handle of the started process reads no instant once
     * its PID names another process. Two readable instants that differ arise on the own side only through a read race,
     * which makes that row the rarer one; a platform that reports no start instant yields the unreadable state on both
     * sides. The decision is therefore taken over the lookup, and the table of its four answers is exercised through
     * this overload.
     *
     * @param launched the started process, with the PID the caller recorded
     * @param handles  where the handle of a PID is read; {@link ProcessHandle#of(long)} in production
     * @return whether the recorded PID names another process than the one the runner started
     */
    static boolean pidReused(Launched launched, LongFunction<Optional<ProcessHandle>> handles) {
        var handle = handles.apply(launched.pid());
        if (handle.isEmpty()) {
            return false;
        }
        var current = handle.flatMap(found -> found.info().startInstant());
        var own = launched.process().toHandle().info().startInstant();
        return current.isEmpty() || own.isEmpty() || !own.get().equals(current.get());
    }

    /**
     * Writes the security audit record {@value #JOB_DESCENDANT_SURVIVED} of every descendant that outlived the sweep of
     * a job's process tree, with its PID and executable.
     */
    void auditSurvivors(RunningJob job, List<ProcessTreeTracker.Survivor> survivors) {
        for (var survivor : survivors) {
            var details = new HashMap<String, Object>();
            details.put(DETAIL_JOB_ID, job.latest.jobId().value());
            details.put(DETAIL_PID, survivor.pid());
            if (survivor.command() != null) {
                details.put(DETAIL_EXECUTABLE, survivor.command());
            }
            auditSurvivor(job.latest.jobId(), JOB_DESCENDANT_SURVIVED, details);
        }
    }

    /**
     * Writes the security audit record of one surviving process. A runtime fault of the sink is logged with {@code
     * PM_RUNTIME-137} and does not stop the settlement or the survivors after it; the error of a sink is not contained
     * and propagates to the settlement that follows (ADR 035 class (c), NECESSARY by contract text: the production
     * {@link de.planmarshall.core.store.AuditLogSink} opens a {@link LockManager} transaction whose contract allows any
     * runtime exception).
     */
    // java:S112 does not apply: the audit sink is the caller's and a runtime fault of it must not stop the survivors or
    // the settlement (ADR 035 class (c)); LockManager.openTransaction states "any runtime exception".
    @SuppressWarnings("java:S112") // last-resort handler recorded in ADR 035 class (c); Job Runtime § Process Termination & Cancellation Protocol is context only
    private void auditSurvivor(JobId jobId, String event, Map<String, Object> details) {
        try {
            audit.append(AuditEvent.builder().event(event).category(AuditEvent.CATEGORY_SECURITY)
                    .outcome(AuditEvent.OUTCOME_FAILED).details(details).build());
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException e) {
            LOGGER.warn(e, WARN.JOB_DESCENDANT_AUDIT_FAILED, jobId, e.getMessage());
        }
    }

    /** Takes a job out of the running jobs and completes the wait for its settlement with its record. */
    private void leave(RunningJob job, boolean interrupted) {
        job.closeEgress();
        var jobId = job.latest.jobId();
        // under the admission lock, so a preparation that is being held for this job is queued before the pass below
        underAdmission(() -> running.remove(jobId));
        try {
            if (job.latest.status().isSettled()) {
                remember(job.latest);
            } else {
                underAdmission(() -> preparation.abandon(jobId));
            }
        } finally {
            if (job.latest.status().isSettled()) {
                stores.remove(jobId);
            }
            job.settled.complete(job.latest);
            if (job.workingTree != null || jobId.kind() != JobId.Kind.LLM && jobId.kind() != JobId.Kind.PROBE
                    && jobId.kind() != JobId.Kind.CI) {
                // a job may wait for the end of this one: for its result, for its tree, or for a tree nobody works in
                admitHeldApart();
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * An action that runs at the end of a try-with-resources block and declares no checked exception. A failure of the
     * body stays the primary one and a failure of the close is attached to it as suppressed.
     */
    @FunctionalInterface
    private interface CloseAction extends AutoCloseable {

        @Override
        void close();
    }

    /** The launch report and how much of the log was read for it. */
    record AwaitedReport(@Nullable LaunchReport report, long observedLength) {
    }

    /**
     * How long the start waits for the launch report: {@link #REPORT_WAIT}, and never longer than the job's budget.
     */
    private static Duration reportWait(JobBudget budget) {
        return REPORT_WAIT.compareTo(budget.duration()) < 0 ? REPORT_WAIT : budget.duration();
    }

    /**
     * Reads the job log until its first line is complete, the process has ended, the job is cancelled or the deadline
     * has passed. The deadline is that of the report wait, not the budget of the job: a launcher that hangs before it
     * writes its report must not hold the start for the whole budget, and a cancel ends the wait at once.
     */
    AwaitedReport awaitReport(RunningJob job, Process process, JobLog log, Instant deadline) {
        var interrupted = false;
        var nextRefresh = clock.instant().plus(ProcessTreeTracker.REFRESH_INTERVAL);
        try {
            while (true) {
                var alive = process.isAlive();
                // a descendant may detach during the report wait: refresh at least once per second, as the sweep expects
                if (alive && !clock.instant().isBefore(nextRefresh)) {
                    job.refreshTree();
                    nextRefresh = clock.instant().plus(ProcessTreeTracker.REFRESH_INTERVAL);
                }
                if (log.readLines(0) instanceof JobLog.Lines(var lines, var nextOffset, var report)
                        && (report != null || !lines.isEmpty())) {
                    return new AwaitedReport(report, nextOffset);
                }
                if (!alive || interrupted || job.cause.isDone() || !clock.instant().isBefore(deadline)) {
                    return new AwaitedReport(null, 0);
                }
                try {
                    Thread.sleep(REPORT_POLL_INTERVAL);
                } catch (InterruptedException _) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Waits for the end of the job, terminates it for a cancel or its budget, and settles it; runs on the virtual
     * thread of the job.
     * <p>
     * The job leaves the running jobs only once its settlement has run, also when this thread fails. A failure after
     * the end of the process was observed (the {@link OutputParser}, the settled record) is followed by the settlement
     * without the parser's finding ({@code settleEnded}); a failure before it (the wait, the termination protocol) by
     * the termination of the process through its handle, the bounded wait for its end and the settlement from what was
     * observed then ({@code terminateAndSettle}). An {@link Error}, such as a {@link StackOverflowError} of a regular
     * expression in the parser, takes the same path, because only {@code finally} blocks carry it. The failure is
     * passed on to the thread's handler, which logs it with {@code PM_RUNTIME-208}; a failure of the fallback
     * settlement itself is followed by a last-resort ended record, so the job is not left {@code running}. A fate that
     * cannot be written stops the settlement at its failed step ({@code PM_RUNTIME-207}), and a fault of the lock
     * manager inside the settlement is passed on: in both cases the record stays {@code running} and the recovery of
     * the next runtime start settles it.
     */
    private void supervise(RunningJob job, Launched launched, Instant spawnedAt, long observedLength) {
        var interrupted = false;
        var ended = false;
        try {
            var process = launched.process();
            var awaited = awaitEndOrCause(job, process, spawnedAt.plus(job.budget.duration()), spawnedAt);
            interrupted = awaited.interrupted();
            @Nullable Termination cause = awaited.cause();
            Terminated terminated;
            Exit exit;
            if (cause == null) {
                var end = waitFor(process);
                interrupted |= end.interrupted();
                terminated = endWhatIsLeft(job, launched);
                // the process has ended; what is left of its group gets the bound to end in
                exit = terminated.ending() == null ? end : waitFor(process, termination.killSettle());
            } else {
                terminated = terminateFor(cause, job.latest.jobId(), launched);
                job.sweepTree();
                exit = waitFor(process, termination.killSettle());
            }
            interrupted |= exit.interrupted();
            var endedAt = clock.instant();
            ended = true;
            // the settlement runs in close(), so an error of the audit stays primary and a settlement fault is suppressed
            try (var _ = (CloseAction) () -> settleEnded(job, Ended.builder()
                         .spawnedAt(spawnedAt)
                         .endedAt(endedAt)
                         .exitValue(exit.value())
                         .termination(cause)
                         .cancelBeforeGroup(terminated.cancelBeforeGroup())
                         .build(), observedLength)) {
                noteSurvivingGroup(job, launched, terminated, exit);
                auditSurvivors(job, job.sweepTree());
            }
        } finally {
            try {
                if (!ended) {
                    interrupted |= terminateAndSettle(job, launched, spawnedAt, observedLength);
                }
            } finally {
                leave(job, interrupted);
            }
        }
    }

    /**
     * Ends what the script that sets a tree up left running when it ended, a process that left its group included. It
     * would go on writing while git reports the tree, and in the tree that is created in its place.
     */
    private Terminated endWhatIsLeft(RunningJob job, Launched launched) {
        if (job.setup == null) {
            return Terminated.NOT_SIGNALLED;
        }
        var ended = pidReused(launched) ? Terminated.NOT_SIGNALLED : terminate(launched);
        job.sweepTree();
        return ended;
    }

    /**
     * What ended the wait for a job: its exit, or the cause of its termination.
     *
     * @param cause       the termination that decides the fate: the cause of a cancel that was answered {@code true},
     *                    or of the budget that expired; {@code null} for a job nothing decided, which is settled by its
     *                    exit
     * @param interrupted whether the waiting thread was interrupted meanwhile
     */
    record Awaited(@Nullable Termination cause, boolean interrupted) {
    }

    /**
     * Waits for the end of the process or for a cause that terminates it. A process whose end is observed closes the
     * cancel door of the job ({@code RunningJob.closeCancelDoor}) and returns the cause that door read, so a cancel
     * answered {@code true} before the door closed is never dropped because the exit was seen first, and one that
     * arrives after is answered {@code false}.
     */
    // java:S2142 does not apply: the interrupt is deferred, not swallowed. Re-interrupting inside the loop would make the
    // next wait throw at once; the flag travels in Awaited.interrupted() to leave(), which restores it once the job is
    // settled.
    @SuppressWarnings("java:S2142")
    Awaited awaitEndOrCause(RunningJob job, Process process, Instant deadline) {
        return awaitEndOrCause(job, process, deadline, null);
    }

    // java:S2142 does not apply: the interrupt is deferred, not swallowed — see the four-argument overload above.
    private Awaited awaitEndOrCause(RunningJob job, Process process, Instant fallbackDeadline,
            @Nullable Instant spawnedAt) {
        var exit = process.onExit();
        var interrupted = false;
        while (true) {
            if (process.isAlive()) {
                // only while the job's own process lives: a reused root PID would enrol the strangers below it
                job.refreshTree();
            }
            if (exit.isDone()) {
                return new Awaited(job.closeCancelDoor().orElse(null), interrupted);
            }
            if (job.cause.isDone()) {
                return new Awaited(job.cause.join(), interrupted);
            }
            var now = clock.instant();
            var deadline = spawnedAt == null ? fallbackDeadline : job.budgetDeadline(spawnedAt, now);
            var remaining = Duration.between(now, deadline);
            if (!remaining.isPositive()) {
                job.cause.complete(Termination.BUDGET_EXPIRED);
                continue;
            }
            interrupted |= awaitBound(exit, job.cause, remaining);
        }
    }

    /**
     * Waits one bound of the refresh interval for the exit or the cause.
     *
     * @return whether the wait was interrupted
     */
    // java:S2142 does not apply: the interrupt is deferred, not swallowed — it is reported in the return value and
    // restored by leave() once the job is settled, so the wait can finish instead of throwing at once.
    @SuppressWarnings("java:S2142")
    private static boolean awaitBound(CompletableFuture<Process> exit, CompletableFuture<Termination> cause,
            Duration remaining) {
        var bound = remaining.compareTo(ProcessTreeTracker.REFRESH_INTERVAL) < 0 ? remaining
                : ProcessTreeTracker.REFRESH_INTERVAL;
        try {
            CompletableFuture.anyOf(exit, cause).get(Math.max(1, bound.toMillis()), TimeUnit.MILLISECONDS);
            return false;
        } catch (TimeoutException _) {
            // the budget is checked at the top of the loop
            return false;
        } catch (InterruptedException _) {
            return true;
        } catch (ExecutionException e) {
            throw new IllegalStateException("Neither the exit nor the cause of a job completes exceptionally", e);
        }
    }

    /**
     * What a wait for a process observed.
     *
     * @param value       the exit value; {@code null} when the process did not end within the bound
     * @param interrupted whether the wait was interrupted
     * @param left        what is left of the bound; zero for a wait without one
     */
    record Exit(@Nullable Integer value, boolean interrupted, Duration left) {
    }

    // java:S2142 does not apply: the interrupt is deferred, not swallowed. Re-interrupting inside the loop would make the
    // next waitFor throw at once, so the wait for the process end would never complete; the flag is returned in
    // Exit.interrupted() and every caller passes it to leave(), which restores it once the job is settled.
    @SuppressWarnings("java:S2142")
    static Exit waitFor(Process process) {
        var interrupted = false;
        while (true) {
            try {
                return new Exit(process.waitFor(), interrupted, Duration.ZERO);
            } catch (InterruptedException _) {
                interrupted = true;
            }
        }
    }

    /**
     * Waits for the end of a terminated process, at most for the bound: a process in an uninterruptible system call
     * does not end by {@code SIGKILL}.
     */
    // java:S2142 does not apply: the interrupt is deferred as in the wait above.
    @SuppressWarnings("java:S2142")
    static Exit waitFor(Process process, Duration bound) {
        var interrupted = false;
        var deadline = System.nanoTime() + bound.toNanos();
        while (true) {
            try {
                var ended = process.waitFor(Duration.ofNanos(deadline - System.nanoTime()));
                var left = Duration.ofNanos(Math.max(0, deadline - System.nanoTime()));
                return new Exit(ended ? process.exitValue() : null, interrupted, left);
            } catch (InterruptedException _) {
                interrupted = true;
            }
        }
    }

    /**
     * What the runner observed of an ended process.
     *
     * @param spawnedAt         the instant the job was spawned
     * @param endedAt           the instant the runner observed the exit or gave up waiting for it
     * @param exitValue         the exit value of the process as Java reports it; {@code null} when none was observed
     * @param termination       why the runner terminated the job; {@code null} when it did not
     * @param cancelBeforeGroup whether the termination reached the job before its group existed
     */
    @Builder
    private record Ended(Instant spawnedAt, Instant endedAt, @Nullable Integer exitValue, @Nullable Termination termination,
    boolean cancelBeforeGroup) {
    }

    /**
     * Derives the fate of an ended process job and settles it. When the derivation fails before the settlement started
     * (the {@link OutputParser}, which this runner does not own, or the settled record), the job is settled from the
     * same observation without the parser's finding, so the parser is never called again, and the failure is passed on.
     * A failure of that fallback is followed by a last-resort ended record.
     */
    // java:S1181 does not apply: an Error is caught only to settle the job from what was observed before it is passed
    // on, as the class contract requires; it is rethrown.
    @SuppressWarnings("java:S1181") // last-resort handler recorded in ADR 035 class (c); Job Runtime § Outcome Derivation is context only
    private void settleEnded(RunningJob job, Ended ended, long observedLength) {
        try {
            settle(job, ended, observedLength, true);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException | Error failure) {
            if (job.settling) {
                // the primary settlement reached its record write and failed there (PM_RUNTIME-207); a fate replaces
                // only a record that is not settled yet, so a second attempt would not help
                throw failure;
            }
            try {
                settle(job, ended, observedLength, false);
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (RuntimeException | Error fallbackFailure) {
                failure.addSuppressed(fallbackFailure);
                lastResort(job, failure);
            }
            throw failure;
        }
    }

    /**
     * Settles a job whose fallback settlement failed as well: the record the fallback was about to write is written
     * again, so a fault of the write is retried once; when the derivation itself failed, a minimal ended record with the
     * table's outcome for evidence the runner could not read ({@code indeterminate}, row 5) is written instead, so the
     * job is not left {@code running} until the next runtime start. A write that fails here too is logged and left to
     * the recovery.
     */
    // java:S1181 does not apply: the last-resort write recorded in ADR 035 class (c) is the final attempt to settle the
    // job; an Error is logged and the record stays running for the recovery instead of aborting the settlement path.
    @SuppressWarnings("java:S1181") // last-resort handler recorded in ADR 035 class (c); Job Runtime § Outcome Derivation, Write order at job end is context only
    private void lastResort(RunningJob job, Throwable failure) {
        var current = job.latest;
        var settled = job.pendingSettled != null ? job.pendingSettled
                : current.toBuilder().status(Status.ENDED).fate(Fate.INDETERMINATE).outcomeRow(5)
                .endedAt(clock.instant()).build();
        try {
            settle(job, settled);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException | Error writeFailure) {
            failure.addSuppressed(writeFailure);
            LOGGER.error(writeFailure, ERROR.JOB_LAST_RESORT_FAILED, current.jobId(), writeFailure.getMessage());
        }
    }

    /**
     * Derives the fate of an ended process job and settles it.
     *
     * @param withParser whether the output parser reads the job's output; without it, and for a job whose process still
     *                   lives, nothing is found in it
     */
    private void settle(RunningJob job, Ended ended, long observedLength, boolean withParser) {
        var current = job.latest;
        var exitValue = ended.exitValue();
        var waitStatus = exitValue == null ? new JobEvidence.NotObserved() : waitStatus(exitValue, SIGNALS);
        LogState logState;
        ParseResult parse;
        var launcherFailure = false;
        switch (new JobLog(job.store.logPath(current.jobId())).readWhole(observedLength)) {
            case JobLog.Complete complete -> {
                logState = LogState.READABLE;
                launcherFailure = exitValue != null
                        && LaunchReport.isLauncherFailure(complete.reading(), exitValue);
                parse = withParser && !launcherFailure ? parse(job, complete, exitValue) : ParseResult.NOTHING;
            }
            case JobLog.Unavailable unavailable -> {
                logState = unavailable.state();
                parse = ParseResult.NOTHING;
            }
        }
        // A launcher that failed before it started the command has no exit of its own: the exit codes the probe
        // declares are codes of a probe that ran, so they do not apply to a launcher failure (127 included).
        var declaredExitCodes = launcherFailure ? Set.<Integer>of() : job.successExitCodes;
        var outcome = OutcomeDerivation.derive(ProcessEnded.builder()
                .kind(current.kind())
                .termination(ended.termination())
                .waitStatus(waitStatus)
                .log(logState)
                .parse(parse)
                .declaredExitCodes(declaredExitCodes)
                .exitReliable(true)
                .build());
        if (withParser && ended.termination() == null) {
            outcome = judged(job, outcome, waitStatus);
        }
        var settled = current.toBuilder().status(Status.ENDED).fate(outcome.fate()).outcomeRow(outcome.row())
                .spawnedAt(ended.spawnedAt()).endedAt(ended.endedAt())
                .exitCode(waitStatus instanceof Exited(var code) ? Long.valueOf(code) : null)
                .signal(waitStatus instanceof Signalled(var signal) ? signal : null)
                .childWallMs(exitValue == null ? null
                        : childWallMs(current.processStartedAt(), ended.spawnedAt(), ended.endedAt()).orElse(null))
                .cancelBeforeGroup(ended.cancelBeforeGroup())
                .selfReportContradiction(outcome.row() == 6 ? parse.selfReportContradiction() : null)
                .build();
        settle(job, settled);
    }

    /** The script that sets a tree up is judged by what git reports of the tree, every other job by the table alone. */
    private static OutcomeDerivation.Outcome judged(RunningJob job, OutcomeDerivation.Outcome derived,
            JobEvidence.WaitStatus ended) {
        var setup = job.setup;
        return setup == null ? derived : setup.judge(derived, ended, job.store.logPath(job.latest.jobId()));
    }

    private ParseResult parse(RunningJob job, JobLog.Complete complete, @Nullable Integer exitValue) {
        var current = job.latest;
        if (exitValue == null || current.kind() == JobId.Kind.PROBE) {
            return ParseResult.NOTHING;
        }
        var output = complete.reading().jobOutput();
        return job.setup == null ? parser.parse(current, output, complete.cut())
                : TreeSetupCheck.parse(output, exitValue);
    }

    /**
     * Settles a job whose launcher could not be started: it had no process, and the launcher's exit
     * {@value #EXECVE_FAILED} decides its fate, unless a cancel decided the end of the job first. The first act is to
     * close the cancel door of the job ({@code RunningJob.closeCancelDoor}), one atomic point that decides which cancel
     * was answered {@code true} and which cause is read here: a cancel answered {@code true} before the door closed
     * (while the launch was composed or started) has decided the end, and its cause decides the fate as on every other
     * path of the runner ({@code cancelled}, outcome row 2; {@code timed_out}, row 3, for the budget; {@code killed},
     * row 4, for the drain); a cancel that arrives after the door closed is answered
     * {@code false}, because the fate is no longer open to it. The answer {@code true} and the fate by the cause are
     * therefore the same fact. A missing job log is what a launch that was never started leaves and counts as an empty
     * one; a log that exists and cannot be read still decides row 5.
     */
    private void settleUnlaunched(RunningJob job, JobLog log) {
        try {
            var cause = job.closeCancelDoor().orElse(null);
            var current = job.latest;
            var logState = log.readWhole(0) instanceof JobLog.Unavailable unavailable
                    && unavailable.state() != LogState.MISSING ? unavailable.state() : LogState.READABLE;
            var outcome = OutcomeDerivation.derive(ProcessEnded.builder()
                    .kind(current.kind())
                    .termination(cause)
                    .waitStatus(new Exited(EXECVE_FAILED))
                    .log(logState)
                    .parse(ParseResult.NOTHING)
                    .declaredExitCodes(Set.of())
                    .exitReliable(true)
                    .build());
            settle(job, current.toBuilder().status(Status.ENDED).fate(outcome.fate()).outcomeRow(outcome.row())
                    .endedAt(clock.instant()).build());
        } finally {
            leave(job, false);
        }
    }

    /** Runs the settlement of a running job's settled record; from here on no fallback settles the job again. */
    private void settle(RunningJob job, JobRecord settled) {
        var egressHosts = job.closeEgressAndHosts();
        if (egressHosts != null) {
            settled = settled.withEgressHosts(egressHosts);
        }
        job.settling = true;
        job.pendingSettled = settled;
        if (settleRecord(job.store, settled)) {
            job.latest = settled;
            if (jobTokens != null && settled.kind() == JobId.Kind.LLM) {
                jobTokens.revoke(settled.jobId().value());
            }
            verifyWorkerEnd(job, settled);
            advanceGitMetadata(job, settled);
        }
    }

    /**
     * Compares the git metadata of the worker's project with the baseline its spawn recorded, after the worker's fate
     * is recorded, so the fate is never held back by the comparison.
     */
    private void verifyWorkerEnd(RunningJob job, JobRecord settled) {
        if (settled.kind() != JobId.Kind.LLM) {
            return;
        }
        var root = job.projectRoot;
        if (root == null || job.gitBaseline == null || job.gitBaseline.store() == null) {
            return;
        }
        if (metadataOf(root, job.gitBaseline.store(), job.gitBaseline.projectId()) instanceof GitMetadataGuard.Changed(var parts)) {
            reportChange(job.gitBaseline.projectId(), root, GitMetadataChangeSink.Point.WORKER_END,
                    settled.jobId(), parts);
        }
    }

    /**
     * Advances the git-metadata baseline over the parts a legitimate server {@code git} job changed, after the fate is
     * recorded: only a job whose pre-check read {@code Unchanged} carries an operation, and only one that ended
     * {@code succeeded} advances (ADR {@code runtime-job/026}).
     */
    private void advanceGitMetadata(RunningJob job, JobRecord settled) {
        var baseline = job.gitBaseline;
        if (baseline == null || baseline.advance() == GitMetadataGuard.Advance.NONE || job.projectRoot == null
                || baseline.store() == null || settled.fate() != Fate.SUCCEEDED) {
            return;
        }
        // a worktree the job created has its link file only now; a removed one keeps the parts the pre-check found
        var parts = baseline.advance() == GitMetadataGuard.Advance.WORKTREE
                ? refreshedWorktreeParts(job.projectRoot, baseline.worktreeParts())
                : baseline.worktreeParts();
        gitMetadataGuard.advance(job.projectRoot, baseline.store(), baseline.advance(), parts,
                baseline.configurationSnapshot(), baseline.worktreeSubcommand());
    }

    /** @return the target worktree's parts as they are now, or the pre-check's names when the worktree is gone */
    private static SortedSet<String> refreshedWorktreeParts(Path projectRoot, SortedSet<String> worktreeParts) {
        var current = new TreeSet<String>();
        for (var candidate : worktreeParts) {
            var refreshed = GitMetadataDigest.worktreePartNames(projectRoot, candidate);
            if (refreshed.isEmpty()) {
                current.add(candidate);
            } else {
                current.addAll(refreshed);
            }
        }
        return current;
    }

    /**
     * Reports a difference of a project's git metadata: the security audit record, the WARN, the sink and the
     * {@code git_metadata_changed} breach on every plan of the project. A runtime fault of any part — the audit
     * record, the sink or the raise — is logged and never stops the settlement or the refusal; a runtime fault or
     * error of the change sink or the raise is logged, while an {@link Error} of the audit append propagates (ADR 035
     * class (c); the audit catch is NECESSARY by contract text: the production
     * {@link de.planmarshall.core.store.AuditLogSink} opens a {@link LockManager} transaction whose
     * contract allows any runtime exception).
     *
     * @param projectRoot the project whose metadata differed
     * @param point       where the comparison found it
     * @param jobId       the job that ended, or the {@code git} job that was refused
     * @param parts       the names of the parts that differ, never their contents
     */
    // java:S1181 does not apply: the change sink is the assembly's and may fail any runtime way; its fault must not
    // abort the settlement or the refusal that reported the change, and the failure is logged.
    @SuppressWarnings("java:S1181") // last-resort handler recorded in ADR 035 class (c); Job Runtime § Outcome Derivation is context only
    void reportChange(String projectId, Path projectRoot, GitMetadataChangeSink.Point point, JobId jobId,
            Set<String> parts) {
        var details = new HashMap<String, Object>();
        details.put(DETAIL_PROJECT, projectRoot.toString());
        details.put(DETAIL_POINT, point.wireName());
        details.put(DETAIL_JOB_ID, jobId.value());
        details.put(DETAIL_PARTS, List.copyOf(parts));
        try {
            audit.append(AuditEvent.builder().event(GIT_METADATA_CHANGED).category(AuditEvent.CATEGORY_SECURITY)
                    .outcome(AuditEvent.OUTCOME_FAILED).details(details).build());
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException e) {
            LOGGER.warn(e, WARN.GIT_METADATA_CHANGE_NOT_REPORTED, projectRoot, e.getMessage());
        }
        LOGGER.warn(WARN.GIT_METADATA_CHANGED, projectRoot, point.wireName(), parts.size());
        try {
            gitMetadataSink.changed(GitMetadataChangeSink.Change.builder().projectRoot(projectRoot).point(point)
                    .jobId(jobId).parts(parts).build());
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException | Error e) {
            LOGGER.warn(e, WARN.GIT_METADATA_CHANGE_NOT_REPORTED, projectRoot, e.getMessage());
        }
        raiseGitMetadataChanged(projectId, projectRoot, parts);
    }

    /**
     * Raises the {@code git_metadata_changed} cause on every plan of the project (PLAN-CL-17 D5): each plan's status
     * takes the cause in its own transaction under its lock, with the recorded digest of the baseline and the
     * current digest of every changed part. A failure to raise on one plan is logged and never aborts the
     * settlement or the refusal that reported the change; the next detection raises again.
     *
     * @param projectId   the project whose plans are held
     * @param projectRoot the project root the metadata was compared at
     * @param parts       the names of the parts that differ
     */
    // java:S1181 does not apply: the raise writes the caller's stores after the settlement is durable, and a fault
    // of one plan's store must not abort the settlement or the refusal; the failure is logged.
    @SuppressWarnings("java:S1181") // last-resort handler recorded in ADR 035 class (c); the raise is owed again at the next detection
    void raiseGitMetadataChanged(String projectId, Path projectRoot, Set<String> parts) {
        if (parts.isEmpty()) {
            return;
        }
        var baselineStore = GitMetadataBaselineStore.of(new ProjectStore(base, projectId));
        List<String> planIds;
        try {
            var plans = new ProjectStore(base, projectId).directory(ProjectStore.Directory.PLANS);
            try (var entries = Files.list(plans)) {
                planIds = entries.filter(Files::isDirectory).map(entry -> entry.getFileName().toString()).sorted()
                        .toList();
            }
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException | RuntimeException e) {
            LOGGER.warn(e, WARN.GIT_METADATA_CHANGE_NOT_REPORTED, projectRoot, e.getMessage());
            return;
        }
        for (var planId : planIds) {
            try (var transaction = lockManager.openTransaction()) {
                var scope = JournalScope.plan(base, projectId, planId);
                transaction.acquire(scope.lockKey());
                // Re-read the baseline and the metadata under the plan lock: a completed rebaseline that moved the
                // baseline makes the old detection stale, and a current mismatch is bound to the baseline it was
                // compared against before the hold is written.
                var cause = currentGitCause(projectRoot, baselineStore);
                if (cause != null) {
                    IntegrityBreachRaise.raise(transaction, scope, audit,
                            Clock.fixed(clock.instant(), ZoneOffset.UTC), cause, clock.instant());
                }
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (RuntimeException | Error e) {
                LOGGER.warn(e, WARN.GIT_METADATA_CHANGE_NOT_REPORTED, projectRoot, e.getMessage());
            }
        }
    }

    /**
     * Re-reads the persisted baseline and the live metadata and answers the cause for the mismatch that is current
     * now, or {@code null} when the baseline moved or the metadata matches it. An unreadable baseline is kept as the
     * fail-closed {@code unreadable} part so the plans stay held until the operator's confirmed rebaseline replaces
     * it; it is never treated as a clean comparison.
     */
    private @Nullable Integrity currentGitCause(Path projectRoot, GitMetadataBaselineStore baselineStore) {
        var current = gitMetadataGuard.currentDigests(projectRoot);
        try {
            var baseline = baselineStore.read();
            if (baseline.isEmpty()) {
                return null;
            }
            var held = baseline.get();
            if (held.withheld()) {
                return unreadableGitCause(current);
            }
            var changed = GitMetadataDigest.differences(held.parts(), current);
            if (changed.isEmpty()) {
                return null;
            }
            return gitMetadataCause(projectRoot, changed, held.parts(), current);
        } catch (StoreRefusal | UncheckedIOException e) {
            LOGGER.warn(e, WARN.GIT_METADATA_CHANGE_NOT_REPORTED, projectRoot, e.getMessage());
            return unreadableGitCause(current);
        }
    }

    /** @return the fail-closed cause of an unreadable or withheld baseline, carrying the unreadable part */
    private static WorkflowStatus.Integrity unreadableGitCause(SortedMap<String, String> current) {
        var part = new WorkflowStatus.Integrity.GitPart(GitMetadataDigest.UNREADABLE, null,
                current.get(GitMetadataDigest.UNREADABLE), null);
        return WorkflowStatus.Integrity.builder()
                .kind(GIT_METADATA_CHANGED)
                .parts(List.of(part))
                .build();
    }

    /** @return the {@code git_metadata_changed} cause of the changed parts, with recorded and current digests */
    private static WorkflowStatus.Integrity gitMetadataCause(Path projectRoot, Set<String> parts,
            SortedMap<String, String> recorded, SortedMap<String, String> current) {
        var gitParts = new TreeSet<>(parts).stream()
                .map(part -> new WorkflowStatus.Integrity.GitPart(part, recorded.get(part), current.get(part),
                        hookMode(projectRoot, part)))
                .toList();
        return WorkflowStatus.Integrity.builder()
                .kind(GIT_METADATA_CHANGED)
                .parts(gitParts)
                .build();
    }

    /**
     * @return the mode of a hook part as it stands; {@code null} for every other part and where it cannot be read.
     *         A part is named relative to the project root (or absolute for an external common directory), so it is
     *         resolved against the root, never against the git directory.
     */
    private static @Nullable String hookMode(Path projectRoot, String part) {
        if (!part.contains("hooks/")) {
            return null;
        }
        var file = Path.of(part).isAbsolute() ? Path.of(part) : projectRoot.resolve(part);
        try {
            return PosixFilePermissions.toString(Files.getPosixFilePermissions(file));
        } catch (IOException | UnsupportedOperationException _) {
            return null;
        }
    }

    /**
     * Runs the settlement of a settled record and logs its result.
     *
     * @return whether the fate was recorded
     */
    private boolean settleRecord(JobRecordStore store, JobRecord settled) {
        var report = JobSettlement.of(store, lockManager, settlementSteps).settle(new Settled(settled,
                null));
        var steps = report.steps();
        var recorded = !steps.isEmpty() && steps.getFirst().outcome() instanceof Outcome.Done;
        if (recorded) {
            LOGGER.info(INFO.JOB_SETTLED, settled.jobId(), settled.fate().wireName(), settled.outcomeRow());
        }
        for (var step : steps) {
            if (step.outcome() instanceof Outcome.Failed failed) {
                logFailedStep(settled, step.name(), failed);
            }
        }
        report.skippedSteps().forEach(name -> LOGGER.warn(WARN.JOB_SETTLEMENT_STEP_SKIPPED, settled.jobId(), name));
        return recorded;
    }

    /**
     * Logs one failed settlement step. A failure that carries the runtime fault it came from is logged with that
     * fault as the exception, so its stack trace and its suppressed faults reach the log; a failure reported as a
     * value has none and is logged with its reason alone.
     */
    private static void logFailedStep(JobRecord settled, SettlementStep.Name step, Outcome.Failed failed) {
        var cause = failed.cause();
        if (cause == null) {
            LOGGER.error(ERROR.JOB_SETTLEMENT_STEP_FAILED, settled.jobId(), step, failed.reason());
        } else {
            LOGGER.error(cause, ERROR.JOB_SETTLEMENT_STEP_FAILED, settled.jobId(), step, failed.reason());
        }
    }

    /**
     * The wall time of the child from its reported start to the exit the runner observed, bounded by the job's wall
     * time; empty without a reported start.
     */
    static Optional<Long> childWallMs(@Nullable Instant processStartedAt, Instant spawnedAt, Instant endedAt) {
        if (processStartedAt == null) {
            return Optional.empty();
        }
        var jobWall = Math.max(0, Duration.between(spawnedAt, endedAt).toMillis());
        var childWall = Duration.between(processStartedAt, endedAt).toMillis();
        return Optional.of(Math.clamp(childWall, 0, jobWall));
    }

    /**
     * The wait status of an exit value as Java reports it: a signal ended the process for {@code 128 + n}.
     *
     * @param exitValue the exit value
     * @param signals   the signal names of the operating system the process ran on
     * @return the exit code, or the signal by its name
     */
    static WaitStatus waitStatus(int exitValue, SignalTable signals) {
        var signal = exitValue - SIGNAL_EXIT_BASE;
        if (signal < 1 || signal > HIGHEST_SIGNAL) {
            return new Exited(exitValue);
        }
        return new Signalled(signals.name(signal));
    }

    /**
     * The SHA-256 of a verified argument vector: every element as UTF-8, each followed by a {@code NUL} byte, so no
     * two vectors share their digest by splitting an element differently.
     *
     * @param argv the verified argument vector
     * @return the digest, lower-case hexadecimal
     */
    static String argvDigest(List<String> argv) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is available on every Java platform", e);
        }
        for (var element : argv) {
            digest.update(element.getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /** @return the termination of a cancel cause */
    static Termination termination(CancelCause cause) {
        return switch (cause) {
            case ENGINE_CANCEL -> Termination.ENGINE_CANCEL;
            case PLAN_PAUSED_NOW -> Termination.PAUSE_NOW;
            case SUPERVISOR_END -> Termination.SUPERVISOR_END;
            case BUDGET_EXPIRED -> Termination.BUDGET_EXPIRED;
            case DRAIN -> Termination.DRAIN;
        };
    }

    /**
     * The {@code cwd/} of the job-private directory {@code <base>/run/jobs/<job_id>/} of a job, below the real path of
     * the base directory. A symbolic link on the way to the base is the operator's and is resolved here, so the
     * {@link ProbeVerification} finds the directory canonical; a link below the base, from {@code run/} on, is not
     * resolved and still refuses the probe.
     *
     * @param jobId the job
     * @return the job-private {@code cwd/} of the job
     * @throws UncheckedIOException if the base directory cannot be resolved to its real path
     */
    Path jobPrivateCwd(JobId jobId) {
        Path realBase;
        try {
            realBase = base.toRealPath();
        } catch (IOException e) {
            throw new UncheckedIOException("The base directory cannot be resolved: " + base, e);
        }
        return realBase.resolve(JOB_PRIVATE_DIRECTORIES).resolve(jobId.value()).resolve(JOB_PRIVATE_CWD);
    }

    private static Path createDirectories(Path directory) {
        try {
            return Files.createDirectories(directory, OWNER_ONLY_DIRECTORY);
        } catch (IOException e) {
            throw new UncheckedIOException("The job-private directory cannot be created: " + directory, e);
        }
    }

    private static JobRecord.JobRecordBuilder newRecord(JobId jobId, JobRecord.Scope scope, JobBudget budget,
            String argvDigest, Instant createdAt) {
        var worker = jobId.kind() == JobId.Kind.LLM;
        var build = jobId.kind() == JobId.Kind.BUILD || jobId.kind() == JobId.Kind.PROJECT_SCRIPT;
        return JobRecord.builder().jobId(jobId).execution(Execution.PROCESS).scope(scope)
                .budgetKey(budget.key()).budgetSeconds(budget.seconds()).budgetDerivation(budget.derivation())
                .argvDigest(argvDigest).confinement(Confinement.UNAVAILABLE)
                .egress(worker || build ? Egress.UNENFORCED : null)
                .gitMetadata(worker ? GitMetadata.UNENFORCED : null).createdAt(createdAt)
                .clampedValues(List.of());
    }

    /**
     * A job between its write-ahead record and its settlement. It is package-private for the test of the cancel door,
     * whose window is a few instructions wide and has no other deterministic seam.
     */
    static final class RunningJob {

        private final JobRecordStore store;
        private final JobBudget budget;
        private final Set<Integer> successExitCodes;

        /** The project whose git metadata this job may change; {@code null} for a probe. */
        private final @Nullable Path projectRoot;

        /** The project's baseline store and the advance this job allows; {@code null} for a job that records none. */
        private final @Nullable GitBaseline gitBaseline;

        /** The working tree the job works in; {@code null} for a job outside every tree. */
        private @Nullable Path workingTree;

        /** Judges the job when it sets a new tree up; {@code null} for every other job. */
        private @Nullable TreeSetupCheck setup;

        /** The egress proxy of a build or project script job, closed when the job leaves the runner. */
        private @Nullable BuildEgress buildEgress;
        private final CompletableFuture<Termination> cause = new CompletableFuture<>();
        private final CompletableFuture<JobRecord> settled = new CompletableFuture<>();
        // java:S3077 does not apply to either volatile field: each is a reference that is replaced as a whole and never
        // mutated in place. JobRecord is an immutable record (every change builds a new one), so volatile publishes it
        // safely between the starting thread and the virtual thread that settles the job; Process is a thread-safe
        // handle that only launched() assigns, once.
        @SuppressWarnings("java:S3077")
        private volatile JobRecord latest;
        @SuppressWarnings("java:S3077")
        private volatile @Nullable Process process;

        /** The process tree of a probe, refreshed while it runs so its descendants are ended with it; null otherwise. */
        // java:S3077 does not apply: the reference is replaced as a whole and never mutated in place (ProcessTreeTracker
        // is used through its own thread-safe state), so volatile publishes it safely.
        @SuppressWarnings("java:S3077")
        private volatile @Nullable ProcessTreeTracker tree;

        /** The record a settlement attempt was about to write, for the last-resort retry of a failed write; null before. */
        // java:S3077 does not apply: JobRecord is immutable and the reference is replaced as a whole, never mutated.
        @SuppressWarnings("java:S3077")
        private volatile @Nullable JobRecord pendingSettled;

        /**
         * Whether the settlement of the job has started; a fallback settlement runs only before it, because a fate
         * replaces only a record that is not settled yet. Read and written by the one thread that settles the job.
         */
        private boolean settling;

        /** When the current hold began excluding the budget, or {@code null} while the budget runs. */
        private @Nullable Instant budgetPausedAt;

        /** The budget time excluded by holds that already ended. */
        private long budgetPausedMillis;

        /** @return whether the job is a build in this working tree; read under the admission lock */
        boolean buildsIn(Path tree) {
            return latest.kind() == JobId.Kind.BUILD && tree.equals(workingTree);
        }

        /** @return whether the job works in this tree; read under the admission lock */
        boolean worksIn(Path tree) {
            return tree.equals(workingTree);
        }

        /** Names what judges a job that sets a new tree up, before its process is started. */
        void setUp(TreeSetupCheck check) {
            setup = check;
        }

        /** Names the working tree of the job, before its process is started. */
        void workIn(@Nullable Path tree) {
            workingTree = tree;
        }

        /**
         * Excludes the budget from this instant until {@link #resumeBudget(Instant)}; a repeated call keeps the first
         * instant, so overlapping notifications never double-count.
         */
        synchronized void pauseBudget(Instant at) {
            if (budgetPausedAt == null) {
                budgetPausedAt = at;
            }
        }

        /** Resumes the budget and adds the paused interval to the excluded time. */
        synchronized void resumeBudget(Instant at) {
            if (budgetPausedAt != null) {
                budgetPausedMillis += Math.max(0, Duration.between(budgetPausedAt, at).toMillis());
                budgetPausedAt = null;
            }
        }

        /** @return the budget's deadline with every hold interval added to the spawned instant */
        synchronized Instant budgetDeadline(Instant spawnedAt, Instant now) {
            var paused = budgetPausedMillis;
            if (budgetPausedAt != null) {
                paused += Math.max(0, Duration.between(budgetPausedAt, now).toMillis());
            }
            return spawnedAt.plus(budget.duration()).plusMillis(paused);
        }

        /**
         * Whether the runner observed the end of the job (or found that its launch failed) and
         * {@link #closeCancelDoor()} read its cause; guarded by the monitor of this job, like the completion of
         * {@link #cause} by {@link #cancel(Termination)}.
         */
        private boolean cancelDoorClosed;

        /**
         * @param successExitCodes the exit codes a probe declares as its success; empty for every other job
         */
        @SuppressWarnings("java:S2637") // sonar's symbolic execution misreads the volatile field's assignment here
        RunningJob(JobRecord latest, JobRecordStore store, JobBudget budget,
                Set<Integer> successExitCodes, @Nullable Path projectRoot, @Nullable GitBaseline gitBaseline) {
            this.latest = Objects.requireNonNull(latest, "latest");
            this.store = store;
            this.budget = budget;
            this.successExitCodes = successExitCodes;
            this.projectRoot = projectRoot;
            this.gitBaseline = gitBaseline;
        }

        void launched(Process launched) {
            this.process = launched;
        }

        void egress(BuildEgress egress) {
            this.buildEgress = egress;
        }

        /**
         * Closes the egress proxy and returns the admitted hosts after every in-flight handler has finished, so the
         * settlement snapshots no destination late; {@code null} for a job without a proxy.
         */
        @Nullable
        List<String> closeEgressAndHosts() {
            var current = buildEgress;
            if (current == null) {
                return null;
            }
            buildEgress = null;
            current.close();
            return current.admittedHosts();
        }

        void closeEgress() {
            var current = buildEgress;
            buildEgress = null;
            if (current != null) {
                current.close();
            }
        }

        /** Records the tree of the job; {@code null} for a job whose descendants are not tracked. */
        void tracks(ProcessTreeTracker tracker) {
            this.tree = tracker;
        }

        /** Remembers the descendants the job has now; nothing for a job without a tree. */
        void refreshTree() {
            var current = tree;
            if (current != null) {
                current.refresh();
            }
        }

        /** Ends the remembered descendants still alive; nothing for a job without a tree. */
        // java:S1181 does not apply: a sweep that fails must not prevent the settlement; the failure is logged.
        @SuppressWarnings("java:S1181") // last-resort handler recorded in ADR 035 class (c); Job Runtime § Process Termination & Cancellation Protocol is context only
        List<ProcessTreeTracker.Survivor> sweepTree() {
            var current = tree;
            if (current == null) {
                return List.of();
            }
            try {
                return current.sweep();
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (RuntimeException | Error e) {
                LOGGER.warn(e, WARN.JOB_DESCENDANT_SWEEP_FAILED, latest.jobId(), e.getMessage());
                return List.of();
            }
        }

        /**
         * The check that the process lives and the completion of the cause are one step under the monitor of this job,
         * so {@link #closeCancelDoor()} either waits for a cancel in flight and then reads its cause, or closes the door
         * before it, and the cancel is answered {@code false}.
         *
         * @return whether this call decided the termination of the job; {@code false} once the cancel door is closed,
         *         because the cause of a job is read once, when the runner observed its end, and no later cancel can
         *         be applied; also {@code false} for a process that has ended or a job a cause decided already
         */
        synchronized boolean cancel(Termination termination) {
            if (cancelDoorClosed) {
                return false;
            }
            var current = process;
            return (current == null || current.isAlive()) && cause.complete(termination);
        }

        /**
         * Closes the door of a job whose end the runner observed, or whose launch failed: from this call on
         * {@link #cancel(Termination)} answers {@code false}, and the cause this call returns is the last one a cancel
         * can have decided. The one atomic point, for every job, that settles both which cancel was answered
         * {@code true} and which cause the settlement applies; the monitor is held for the flag and the read of the
         * future only, never across I/O or a wait for the process.
         *
         * @return the cause of the cancel that was answered {@code true} before the door closed, or of the budget that
         *         expired; empty if none was
         */
        synchronized Optional<Termination> closeCancelDoor() {
            cancelDoorClosed = true;
            return cause.isDone() ? Optional.of(cause.join()) : Optional.empty();
        }
    }

    /**
     * @return the system temporary directory the speech wrapper writes its stderr file to
     */
    public Path systemTemp() {
        return confinementComposer.systemTemp();
    }

    /**
     * @param jobId a speech job
     * @return the file in the system temporary directory that receives the speech program's stderr
     */
    public Path speechStderrFile(JobId jobId) {
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        return SpeechLogs.stderrFile(confinementComposer.systemTemp(), jobId);
    }
}
