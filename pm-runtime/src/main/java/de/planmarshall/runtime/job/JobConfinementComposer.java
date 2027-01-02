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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.CredentialLocations;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.runtime.log.RuntimeLogMessages;

/**
 * Composes the filesystem confinement of a job from the project's enrolment at job start (PM-SEC-5).
 * <p>
 * The write set of every kind but a worker and a probe is the project root, the enrolment's {@code write_paths}, the
 * system temporary directory and the device nodes; a {@code build} or {@code project_script} job and a {@code git} job
 * that runs repository hooks add the project's daemon store; a {@code ci} job adds the configuration directory of its
 * CLI; a probe composes its own set ({@link #forProbe}): the system temporary directory, the device nodes, the checkout
 * root of a script with its caches and, for a harness probe, its data directory and the profile's writable paths. A worker's write set follows its role class: a {@code writer} writes its plan worktree
 * and the project's {@value #PROJECT_TEMP} (only the latter without a plan worktree) and every {@code write_paths}
 * entry that does not contain the project root — an entry inside the project root only where it lies inside that
 * worktree or {@value #PROJECT_TEMP}, so an entry elsewhere in the checkout never widens a writer —, a {@code read_only}, chat or {@code zero_tool} worker writes no path of the project and keeps only the
 * {@code write_paths} entries that lie outside the project root and do not contain it (both directions by the
 * normalized and the real paths, so a link cannot smuggle the root in); every worker adds the system
 * temporary directory unless it equals or contains the project root (a project below {@code /tmp}, for example), the
 * device nodes, the sub-paths its harness profile declares writable and its own data directory. The write set never
 * contains the runtime base directory, apart from the project's daemon store, a worker's own data directory and a
 * probe's data directory, and never {@code ~/.plan-marshall/}.
 * <p>
 * The read set is the filesystem enumerated at job start, less the runtime base directory, the session bus socket and,
 * without the
 * container-engine opt-in, the container engine's sockets. A local upstream MCP server reads a listed set too
 * ({@link #forUpstreamServer}). A worker's read set is not that enumeration but the listed one
 * ({@link WorkerReadSet}): the launcher builds no rule on {@code /} and denies nothing, and the job-private directory of
 * the worker is the one read path that lies inside the base directory. The job-private directory of a probe is named the
 * same way, because it lies inside the denied base directory.
 * <p>
 * A socket is reachable through the job's socket list alone, never because the read or the write set holds its path
 * ({@link JobConfinement#SOCKET}); the user's session bus socket is on no list.
 * <p>
 * A worker's confinement names the project's git directory and the {@code .git} link file of every linked worktree that
 * lies inside the project root as read-only paths ({@link GitMetadataPaths}), so a launcher that can apply the set
 * leaves the git metadata unwritable for the worker; every other kind keeps the set empty, because a {@code git} job and
 * a build wrapper write the git directory legitimately. A {@code writer} or {@code read_only} worker's write set no
 * longer holds the project root, so some of these read-only paths lie outside it: they name what stays unwritable even
 * where a {@code write_paths} entry or the plan worktree would otherwise reach it. A linked worktree outside the project
 * root needs no read-only entry; the digest covers it.
 * <p>
 * The composer builds the values; the launcher {@code pm-exec} applies them. A platform without a ruleset records
 * {@code confinement: unavailable}, which this type neither claims nor suppresses.
 * <p>
 * Specification: {@code doc/specification/job-runtime/02-confinement-and-environment.adoc} (Linux Filesystem
 * Confinement, Build Daemons, Container Engine, Session Bus, Probe Jobs, Worker Egress Proxy).
 *
 * @param base             the runtime base directory {@code <PM_MCP_BASE>}
 * @param systemTemp       the system temporary directory; every kind but a worker of a project that equals or lies
 *                         under it writes it
 * @param deviceRoot       the device nodes directory
 * @param sessionBusSocket the user's session bus socket; {@code null} when the platform has none
 * @since 0.1
 */
@Builder
public record JobConfinementComposer(Path base, Path systemTemp, Path deviceRoot, @Nullable Path sessionBusSocket) {

    private static final CuiLogger LOGGER = new CuiLogger(JobConfinementComposer.class);

    /** The directory of the job-private directories below the base. */
    public static final String RUN_JOBS = "run/jobs";

    /** The system property naming the user's home directory. */
    private static final String PLAN_MARSHALL = ".plan-marshall";
    private static final String USER_HOME = "user.home";

    /** The subdirectory of a job-private directory a harness may write. */
    public static final String DATA = "data";

    /** The subdirectory of a job-private directory a harness takes as its cache home. */
    public static final String CACHE = "cache";

    /** The name of the job parameter in a null check. */
    private static final String ARG_JOB_ID = "jobId";

    private static final String ARG_ENROLMENT = "enrolment";

    /** The enrolment key of a write path. */
    private static final String WRITE_PATHS = "write_paths";

    /** The runtime socket, on the socket list of every worker and of no other job. */
    public static final String RUNTIME_SOCKET = "run/runtime.sock";

    /** The sub-path of the project root a {@code writer} worker writes beside its plan worktree. */
    public static final String PROJECT_TEMP = ".marshall/local/temp";

    /** How many links the resolution of a path that does not exist follows, as many as Linux follows. */
    private static final int MAX_LINKS = 40;

    /** The per-user runtime directory. */
    private static final String RUN_USER = "/run/user";

    /** The container engine's socket paths that stay out of the read set without the opt-in. */
    static final List<String> CONTAINER_SOCKETS =
            List.of("/var/run/docker.sock", "/run/docker.sock", "/run/docker/docker.sock");

    /** The socket file name below a session-bus directory. */
    private static final String DOCKER_SOCKET = "docker.sock";

    /**
     * @throws NullPointerException     if a component other than the session bus socket is {@code null}
     * @throws IllegalArgumentException if a path is not absolute
     */
    public JobConfinementComposer {
        absolute(base, "base");
        absolute(systemTemp, "systemTemp");
        absolute(deviceRoot, "deviceRoot");
        if (sessionBusSocket != null) {
            absolute(sessionBusSocket, "sessionBusSocket");
        }
    }

    /**
     * The composer of a Linux or macOS runtime: {@code /tmp}, {@code /dev} and the caller's session bus socket.
     *
     * @param base             the runtime base directory
     * @param sessionBusSocket the session bus socket, {@code /run/user/<uid>/bus} on Linux; {@code null} when the
     *                         platform has none
     * @return the composer
     */
    // java:S5443 does not apply: /tmp is the system temporary directory the specification puts in the write set of
    // every job but a worker of a project that lies under it; the paths are passed to the launcher as the write set,
    // not used as a place to create trusted files.
    @SuppressWarnings("java:S5443")
    public static JobConfinementComposer standard(Path base, @Nullable Path sessionBusSocket) {
        return new JobConfinementComposer(base, Path.of("/tmp"), Path.of("/dev"), sessionBusSocket);
    }

    /**
     * The composer of a runtime that derives the session bus socket from the current user: {@code /run/user/<uid>/bus}
     * on Linux, the whole {@code /run/user} when the uid cannot be read, and none on macOS.
     *
     * @param base the runtime base directory
     * @return the composer
     */
    public static JobConfinementComposer standard(Path base) {
        return standard(base, currentBusSocket().orElse(null));
    }

    /**
     * The session bus socket of the current user: {@code /run/user/<uid>/bus} on Linux, the whole {@code /run/user}
     * when the uid cannot be read, and none on macOS.
     */
    // java:S5443 does not apply: /run/user is denied, never written; the path locates a socket outside the read set.
    @SuppressWarnings("java:S5443")
    private static Optional<Path> currentBusSocket() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("linux")) {
            return Optional.empty();
        }
        try (var lines = Files.lines(Path.of("/proc/self/status"))) {
            var uid = lines.filter(line -> line.startsWith("Uid:")).findFirst()
                    .map(line -> line.split("\\s+")[1]).orElse(null);
            return Optional.of(uid == null ? Path.of(RUN_USER) : Path.of(RUN_USER, uid, "bus"));
        } catch (IOException _) {
            return Optional.of(Path.of(RUN_USER));
        }
    }

    /**
     * Composes the confinement of a job.
     * <p>
     * The {@code project_root} and every {@code write_paths} entry are validated against the runtime base directory and
     * {@code ~/.plan-marshall/} for every kind. A job of every kind but a worker writes the project root and every
     * {@code write_paths} entry; a probe composes its own set ({@link #forProbe}) and is refused here. A worker's project writes follow its role class: a {@code writer} writes its plan worktree and
     * {@code <root>/}{@value #PROJECT_TEMP}, or only the latter without a plan worktree, and every
     * {@code write_paths} entry that does not contain the project root — an entry inside the project root only where
     * it lies inside that worktree or {@value #PROJECT_TEMP}, so an entry elsewhere in the checkout never widens a
     * writer —; a {@code read_only} or {@code zero_tool} worker
     * writes no path of the project and keeps only the {@code write_paths} entries outside the project root. Every kind
     * writes the system temporary directory, except a worker when that directory equals or contains the project root.
     *
     * @param enrolment           the verified enrolment of the job's project
     * @param jobId               the id of the job
     * @param harnessWritablePaths the sub-paths a worker's harness profile declares writable; empty for other kinds
     * @param roleClass           the role class of a worker; {@code null} for every other kind
     * @param planWorktree        the plan worktree a worker runs in; {@code null} for a worker that runs elsewhere and
     *                            for every other kind
     * @param runRepositoryHooks  whether a {@code git} job runs repository hooks
     * @return the confinement
     * @throws IllegalArgumentException if an entry overlaps a protected runtime tree, a worker job has no role class, a
     *                                  writer's plan worktree is the project root or lies outside it, or a probe job
     *                                  reaches this method, which names {@code forProbe}
     */
    // java:S6916 does not apply: the switch is a statement switch over the enum JobId.Kind, where a `when` guard on a
    // constant label is not expressible; the branch condition is the caller's hook flag.
    @SuppressWarnings("java:S6916")
    public JobConfinement forJob(ProjectEnrolment enrolment, JobId jobId, List<Path> harnessWritablePaths,
            @Nullable RoleClass roleClass, @Nullable Path planWorktree, boolean runRepositoryHooks) {
        return forJob(enrolment, jobId, WorkerReadSet.of(Path.of(System.getProperty(USER_HOME))),
                harnessWritablePaths, roleClass, planWorktree, runRepositoryHooks);
    }

    /**
     * Composes the confinement of a local upstream MCP server of the project (Job Runtime § Local Upstream MCP
     * Servers), with the home of the running user.
     *
     * @param enrolment     the verified enrolment of the project
     * @param scope         the instance, its program and its owner's worktree
     * @param withheldFiles the ignored secret files of the project, which the server may not open
     * @return the confinement
     * @throws IllegalArgumentException if the project root or a write path overlaps a protected runtime tree, or the
     *                                  project root is the home or holds a credential location
     */
    public JobConfinement forUpstreamServer(ProjectEnrolment enrolment, UpstreamServerScope scope,
            List<Path> withheldFiles) {
        return forUpstreamServer(enrolment, scope, withheldFiles, Path.of(System.getProperty(USER_HOME)));
    }

    /**
     * Composes the confinement of a local upstream MCP server of the project (Job Runtime § Local Upstream MCP
     * Servers). The server runs a third party's program with a route to its {@code egress_hosts}, so it reads a listed
     * set like a worker and never the enumerated filesystem:
     * <ul>
     *   <li>the write set is the project root, the {@code write_paths} entries that hold no credential location, the
     *       system temporary directory unless it holds the home or a credential location, and the device nodes;</li>
     *   <li>the read set is the system locations of the platform, the program of the template with its installation
     *       prefix, the project root and the worktree the instance serves;</li>
     *   <li>the enrolment's {@code build_credential_files} are never part of it, and neither is a home credential
     *       location: an entry that is the home or equals, contains or lies inside one is left out of both sets and
     *       named in the refusal record (PM_RUNTIME-158), under the instance id, and so is a grant that overlaps the
     *       runtime base or {@code .plan-marshall} of the home;</li>
     *   <li>the ignored secret files of the project are its withheld list, composed and logged as a worker's.</li>
     * </ul>
     * The {@code --deny-read} list is empty, because nothing is enumerated that a denial could subtract; there is no
     * read-only path and no socket. The process is no job, so no job-private directory is created or granted.
     *
     * @param enrolment     the verified enrolment of the project
     * @param scope         the instance, its program and its owner's worktree
     * @param withheldFiles the ignored secret files of the project, which the server may not open
     * @param home          the home the credential locations are resolved against
     * @return the confinement
     * @throws IllegalArgumentException if the project root or a write path overlaps a protected runtime tree, or the
     *                                  project root is the home or holds a credential location
     */
    public JobConfinement forUpstreamServer(ProjectEnrolment enrolment, UpstreamServerScope scope,
            List<Path> withheldFiles, Path home) {
        Objects.requireNonNull(enrolment, ARG_ENROLMENT);
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(withheldFiles, "withheldFiles");
        Objects.requireNonNull(home, "home");
        var planMarshall = Path.of(System.getProperty(USER_HOME), PLAN_MARSHALL).toAbsolutePath().normalize();
        var projectRoot = upstreamProjectRoot(enrolment, planMarshall, home);
        var refused = new ArrayList<Path>();
        var write = upstreamWrites(enrolment, projectRoot, planMarshall, home, refused);
        // the tree is protected below the home the credential locations are resolved against as well
        var protectedTrees = List.of(base, planMarshall, home.resolve(PLAN_MARSHALL).toAbsolutePath().normalize());
        var read = upstreamReads(scope, projectRoot, protectedTrees, home, refused);
        if (!refused.isEmpty()) {
            LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, scope.instanceId(), refused);
        }
        var withheld = List.copyOf(withheldFiles);
        if (!withheld.isEmpty()) {
            LOGGER.info(RuntimeLogMessages.INFO.UPSTREAM_FILES_WITHHELD, scope.instanceId(), withheld);
        }
        return new JobConfinement(write, read, List.of(), List.of(), true, List.of(), withheld);
    }

    /** @return the project root of an upstream server, refused when no server can be confined to it */
    private Path upstreamProjectRoot(ProjectEnrolment enrolment, Path planMarshall, Path home) {
        var projectRoot = Path.of(enrolment.projectRoot()).toAbsolutePath().normalize();
        requireRootOutside(projectRoot, planMarshall);
        if (CredentialLocations.refuses(projectRoot, home)) {
            // the root is the server's working set: without it there is nothing to confine the server to, and with it
            // the write set would reach a credential location
            throw new IllegalArgumentException(
                    "A project_root that is the home or holds a credential location confines no upstream server: "
                            + projectRoot);
        }
        return projectRoot;
    }

    /**
     * @return the write set of an upstream server; a {@code write_paths} entry and a system temporary directory that
     *         are the home, reach a credential location or hold the runtime base or {@code ~/.plan-marshall} are
     *         added to {@code refused} instead
     */
    private List<Path> upstreamWrites(ProjectEnrolment enrolment, Path projectRoot, Path planMarshall, Path home,
            List<Path> refused) {
        var write = new ArrayList<Path>();
        write.add(projectRoot);
        var candidates = new ArrayList<Path>();
        for (var path : enrolment.writePaths()) {
            var candidate = Path.of(path).toAbsolutePath().normalize();
            requireOutside(candidate, base, WRITE_PATHS);
            requireOutside(candidate, planMarshall, WRITE_PATHS);
            candidates.add(candidate);
        }
        // a temporary directory that holds the home, as in a container whose home lies below /tmp, would grant it,
        // and one that holds the runtime base would grant the runtime's own state
        candidates.add(systemTemp);
        for (var candidate : candidates) {
            if (CredentialLocations.refuses(candidate, home) || contains(candidate, base)
                    || contains(candidate, planMarshall)) {
                refused.add(candidate);
            } else {
                write.add(candidate);
            }
        }
        write.add(deviceRoot);
        return write;
    }

    /**
     * @return the listed read set of an upstream server; a grant that reaches a credential location or a protected
     *         tree is added to {@code refused} instead
     */
    private static List<Path> upstreamReads(UpstreamServerScope scope, Path projectRoot, List<Path> protectedTrees,
            Path home, List<Path> refused) {
        var composition = WorkerReadSet.builder().home(home).executables(upstreamProgram(scope)).build().compose();
        refused.addAll(composition.refused());
        var granted = new ArrayList<Path>(composition.readPaths());
        var served = scope.worktree();
        if (served != null) {
            var worktree = served.toAbsolutePath().normalize();
            if (CredentialLocations.refuses(worktree, home)) {
                refused.add(worktree);
            } else {
                granted.add(worktree);
            }
        }
        var read = new ArrayList<Path>();
        read.add(projectRoot);
        for (var path : granted) {
            if (protectedTrees.stream().anyMatch(tree -> contains(path, tree) || contains(tree, path))) {
                refused.add(path);
            } else {
                read.add(path);
            }
        }
        return read;
    }

    /** @return the program of the template as a granted executable, when it is an absolute path */
    private static List<Path> upstreamProgram(UpstreamServerScope scope) {
        var program = scope.program();
        if (program == null) {
            return List.of();
        }
        return optionalAbsolute(program).map(List::of).orElseGet(List::of);
    }

    /**
     * The write set the launcher receives for a worker start under the standard composer, computed by the same steps
     * as {@link #forJob(ProjectEnrolment, JobId, WorkerReadSet, List, RoleClass, Path, boolean)}: the role-scoped
     * project writes, the system temporary directory unless the project lies under it, the device nodes, the harness's
     * writable sub-paths, and the worker's own data and cache directories. The helper-write check of the supervisor
     * judges this set, never the profile's list alone.
     *
     * @param enrolment           the verified enrolment of the project
     * @param jobId               the worker's job id
     * @param harnessWritablePaths the sub-paths the harness profile declares writable
     * @param roleClass           the role class of the worker
     * @param planWorktree        the plan worktree the worker runs in; {@code null} otherwise
     * @param home                the user home the profile's {@code ~} stands for
     * @return the composed write set
     */
    public List<Path> workerWriteSet(ProjectEnrolment enrolment, JobId jobId, List<Path> harnessWritablePaths,
            @Nullable RoleClass roleClass, @Nullable Path planWorktree, Path home) {
        Objects.requireNonNull(enrolment, ARG_ENROLMENT);
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        Objects.requireNonNull(harnessWritablePaths, "harnessWritablePaths");
        Objects.requireNonNull(home, "home");
        var writePaths = new ArrayList<Path>();
        for (var path : enrolment.writePaths()) {
            writePaths.add(Path.of(path).toAbsolutePath().normalize());
        }
        return List.copyOf(workerWrite(enrolment, jobId, writePaths, harnessWritablePaths, roleClass, planWorktree,
                home));
    }

    /**
     * The composed write set of a worker, shared by {@link #workerWriteSet} and the worker branch of
     * {@link #forJob(ProjectEnrolment, JobId, WorkerReadSet, List, RoleClass, Path, boolean)} so both see one set.
     */
    private List<Path> workerWrite(ProjectEnrolment enrolment, JobId jobId, List<Path> writePaths,
            List<Path> harnessWritablePaths, @Nullable RoleClass roleClass, @Nullable Path planWorktree, Path home) {
        var projectRoot = Path.of(enrolment.projectRoot()).toAbsolutePath().normalize();
        var write = new ArrayList<Path>();
        write.addAll(workerProjectWrites(projectRoot, writePaths, roleClass, planWorktree, home, jobId));
        if (!projectUnderSystemTemp(projectRoot, systemTemp)) {
            write.add(systemTemp);
        }
        write.add(deviceRoot);
        addHarnessWritablePaths(write, jobId, harnessWritablePaths, home);
        var jobPrivate = jobPrivate(jobId);
        write.add(jobPrivate.resolve(DATA));
        write.add(jobPrivate.resolve(CACHE));
        return write;
    }

    /**
     * Composes the confinement of a job, with the listed read set a worker is granted.
     * <p>
     * The worker's read set is the composition of {@code workerReadSet} plus its job-private directory and the runtime
     * socket ({@link WorkerReadSet}); its {@code --deny-read} list is empty, because nothing is enumerated that a denial
     * could subtract, and the launcher refuses that combination. The ignored secret files the read set names are the
     * worker's withheld list and are logged with the job by their paths; no other kind has one. A {@code build} or {@code project_script} job also
     * composes a listed read set; every other kind keeps the enumerated read set.
     *
     * @param enrolment           the verified enrolment of the job's project
     * @param jobId               the id of the job
     * @param workerReadSet       the inputs the listed read set of a worker is composed from
     * @param harnessWritablePaths the sub-paths a worker's harness profile declares writable; empty for other kinds
     * @param roleClass           the role class of a worker; {@code null} for every other kind
     * @param planWorktree        the plan worktree a worker runs in; {@code null} for a worker that runs elsewhere and
     *                            for every other kind
     * @param runRepositoryHooks  whether a {@code git} job runs repository hooks
     * @return the confinement
     */
    public JobConfinement forJob(ProjectEnrolment enrolment, JobId jobId, WorkerReadSet workerReadSet,
            List<Path> harnessWritablePaths, @Nullable RoleClass roleClass, @Nullable Path planWorktree,
            boolean runRepositoryHooks) {
        Objects.requireNonNull(enrolment, ARG_ENROLMENT);
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        Objects.requireNonNull(workerReadSet, "workerReadSet");
        var planMarshall = Path.of(System.getProperty(USER_HOME), PLAN_MARSHALL).toAbsolutePath().normalize();
        var projectRoot = Path.of(enrolment.projectRoot()).toAbsolutePath().normalize();
        requireRootOutside(projectRoot, planMarshall);
        var writePaths = new ArrayList<Path>();
        for (var path : enrolment.writePaths()) {
            var candidate = Path.of(path).toAbsolutePath().normalize();
            requireOutside(candidate, base, WRITE_PATHS);
            requireOutside(candidate, planMarshall, WRITE_PATHS);
            writePaths.add(candidate);
        }
        var worker = jobId.kind() == JobId.Kind.LLM;
        var write = new ArrayList<Path>();
        if (worker) {
            write.addAll(workerWrite(enrolment, jobId, writePaths, harnessWritablePaths, roleClass, planWorktree,
                    workerReadSet.home()));
        } else {
            write.add(projectRoot);
            write.addAll(writePaths);
            write.add(systemTemp);
            write.add(deviceRoot);
        }
        var read = new ArrayList<Path>();
        var readOnly = new ArrayList<Path>();
        var sockets = new ArrayList<Path>();
        var withheld = List.<Path>of();
        var listed = false;
        var jobPrivate = jobPrivate(jobId);
        switch (jobId.kind()) {
            case BUILD, PROJECT_SCRIPT -> {
                addDaemonStore(write, enrolment);
                addDaemonSockets(sockets, enrolment);
                if (jobId.kind() == JobId.Kind.BUILD) {
                    addEngineSockets(sockets, enrolment);
                }
                read.add(jobPrivate);
                read.addAll(buildReadPaths(enrolment, jobId, projectRoot, writePaths, workerReadSet.home()));
                listed = true;
            }
            case GIT -> {
                if (runRepositoryHooks) {
                    addDaemonStore(write, enrolment);
                    addDaemonSockets(sockets, enrolment);
                }
                addAgentSockets(sockets, enrolment);
            }
            case CI -> write.addAll(cliConfigDirectories(enrolment.buildEnvironment()));
            case PROBE -> throw new IllegalArgumentException(
                    "A probe composes its own confinement through forProbe");
            case SPEECH -> throw new IllegalArgumentException(
                    "A speech job composes its own confinement through forSpeech");
            case LLM -> {
                read.add(jobPrivate);
                // the project root with its worktrees is what the worker works on, readable for every role class
                // while the write set stays role-scoped; a root that is the home or contains a credential location is
                // no grant of a worker's read set (enrolment does not refuse it, so the grant is guarded here)
                addProjectRootRead(read, projectRoot, workerReadSet.home(), jobId);
                sockets.add(base.resolve(RUNTIME_SOCKET));
                read.addAll(workerReadPaths(jobId, workerReadSet));
                readOnly.addAll(gitMetadataInside(projectRoot, write));
                withheld = workerReadSet.withheldFiles();
                if (!withheld.isEmpty()) {
                    LOGGER.info(RuntimeLogMessages.INFO.WORKER_FILES_WITHHELD, jobId, withheld);
                }
                listed = true;
            }
        }
        var denied = listed ? List.<Path>of() : denied(enrolment);
        return new JobConfinement(write, read, readOnly, denied, listed, sockets, withheld);
    }

    /**
     * Composes the confinement of the project script that sets a new tree up. It writes the tree, the system temporary
     * directory and the enrolled {@code write_paths}, never the project root: a {@code write_paths} entry that holds
     * the root, or lies in it outside the tree, also by a link, is left out, and so is a temporary directory that holds
     * the root. The git metadata is read-only as for a worker, and no build daemon is reachable, because one runs
     * outside this set.
     *
     * @param enrolment the verified enrolment of the project
     * @param jobId     the id of the job
     * @param tree      the canonical root of the tree
     * @return the confinement
     * @throws IllegalArgumentException if the project root or a write path overlaps a protected runtime tree
     */
    JobConfinement forTreeSetup(ProjectEnrolment enrolment, JobId jobId, Path tree) {
        var home = Path.of(System.getProperty(USER_HOME));
        var planMarshall = home.resolve(PLAN_MARSHALL).toAbsolutePath().normalize();
        var projectRoot = Path.of(enrolment.projectRoot()).toAbsolutePath().normalize();
        requireRootOutside(projectRoot, planMarshall);
        var write = new ArrayList<Path>();
        write.add(tree);
        for (var path : enrolment.writePaths()) {
            var candidate = Path.of(path).toAbsolutePath().normalize();
            requireOutside(candidate, base, WRITE_PATHS);
            requireOutside(candidate, planMarshall, WRITE_PATHS);
            // a link in the tree can lead into the checkout, so the place it leads to counts
            var inTree = resolvedThroughExistingAncestor(candidate).startsWith(resolvedThroughExistingAncestor(tree));
            if (!contains(candidate, projectRoot) && (!contains(projectRoot, candidate) || inTree)) {
                write.add(candidate);
            }
        }
        var writePaths = List.copyOf(write);
        if (!projectUnderSystemTemp(projectRoot, systemTemp)) {
            write.add(systemTemp);
        }
        write.add(deviceRoot);
        var read = new ArrayList<Path>();
        read.add(jobPrivate(jobId));
        read.addAll(buildReadPaths(enrolment, jobId, projectRoot, writePaths, home));
        return JobConfinement.builder().writePaths(write).readPaths(read)
                .readOnlyPaths(gitMetadataInside(projectRoot, write)).deniedPaths(List.of()).listedReadSet(true)
                .socketPaths(List.of()).withheldPaths(List.of()).build();
    }

    /**
     * Adds the project root to a worker's read set unless it is the home or equals, contains or lies inside a
     * credential location; a refused root is named in the refusal record.
     */
    private void addProjectRootRead(List<Path> read, Path projectRoot, Path home, JobId jobId) {
        if (CredentialLocations.refuses(projectRoot, home)) {
            LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, jobId, List.of(projectRoot));
        } else {
            read.add(projectRoot);
        }
    }

    /**
     * The listed read set of a {@code build} or {@code project_script} job (Job Runtime § Build Egress &amp; Build Read
     * Set): the system locations, the installations of the enrolled host tools and interpreters, the project root, the
     * toolchain caches of {@code write_paths}, the project's daemon store, the compiled credential files the enrolment
     * names, and the container engine's sockets under the opt-in. It is never granted to a worker.
     */
    private List<Path> buildReadPaths(ProjectEnrolment enrolment, JobId jobId, Path projectRoot, List<Path> writePaths,
            Path home) {
        var executables = new ArrayList<Path>();
        for (var tool : enrolment.hostTools()) {
            executables.add(Path.of(tool.executablePath()));
            if (tool.interpreter() != null) {
                var interpreter = tool.interpreter().wireName();
                enrolment.hostTools().stream()
                        .filter(candidate -> candidate.name().wireName().equals(interpreter))
                        .map(candidate -> Path.of(candidate.executablePath()))
                        .forEach(executables::add);
            }
        }
        var composition = WorkerReadSet.builder().home(home).executables(executables).build().compose();
        var baseRead = new ArrayList<Path>();
        var refused = new ArrayList<Path>(composition.refused());
        for (var path : composition.readPaths()) {
            if (contains(path, base) || contains(base, path)) {
                refused.add(path);
            } else {
                baseRead.add(path);
            }
        }
        if (!refused.isEmpty()) {
            LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, jobId, refused);
        }
        var paths = new LinkedHashSet<Path>(baseRead);
        paths.addAll(readPathsFor(jobId, projectRoot, writePaths, daemonStore(base, systemTemp, deviceRoot, enrolment),
                home, enrolment));
        var read = new ArrayList<>(paths);
        read.sort((left, right) -> left.toString().compareTo(right.toString()));
        return List.copyOf(read);
    }

    private List<Path> readPathsFor(JobId jobId, Path projectRoot, List<Path> writePaths, Path daemonStore, Path home,
            ProjectEnrolment enrolment) {
        var read = new ArrayList<Path>();
        addProjectRootRead(read, projectRoot, home, jobId);
        for (var path : writePaths) {
            if (CredentialLocations.refuses(path, home)) {
                LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, jobId, List.of(path));
            } else {
                read.add(path);
            }
        }
        read.add(daemonStore);
        addCredentialReads(read, enrolment, home, jobId);
        addJavaHome(read, enrolment, home, jobId);
        addContainerReadPaths(read, enrolment);
        return read;
    }

    private void addCredentialReads(List<Path> read, ProjectEnrolment enrolment, Path home, JobId jobId) {
        for (var file : enrolment.buildCredentialFiles()) {
            var path = file.startsWith("~/") ? home.resolve(file.substring(2)) : Path.of(file);
            var normalized = (path.isAbsolute() ? path : home.resolve(path)).toAbsolutePath().normalize();
            if (isGrantableCredentialFile(normalized, home)) {
                read.add(normalized);
            } else {
                LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, jobId, List.of(normalized));
            }
        }
    }

    private static boolean isGrantableCredentialFile(Path normalized, Path home) {
        if (!Files.exists(normalized)) {
            return true;
        }
        try {
            var real = normalized.toRealPath();
            var absoluteHome = home.toAbsolutePath().normalize();
            if (!normalized.startsWith(absoluteHome)) {
                return false;
            }
            var relative = absoluteHome.relativize(normalized);
            var realHome = Files.exists(absoluteHome) ? absoluteHome.toRealPath() : absoluteHome;
            var expected = realHome.resolve(relative).normalize();
            return real.equals(expected) && Files.isRegularFile(real);
        } catch (IOException _) {
            return false;
        }
    }

    private void addJavaHome(List<Path> read, ProjectEnrolment enrolment, Path home, JobId jobId) {
        var javaHome = enrolment.buildEnvironment().get("JAVA_HOME");
        if (javaHome == null) {
            return;
        }
        var path = optionalAbsolute(javaHome);
        if (path.isEmpty() || CredentialLocations.refuses(path.get(), home) || contains(path.get(), base)
                || contains(base, path.get())) {
            LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, jobId,
                    List.of(javaHome));
            return;
        }
        read.add(path.get());
    }

    private void addContainerReadPaths(List<Path> read, ProjectEnrolment enrolment) {
        if (enrolment.containerEngine() == null) {
            return;
        }
        for (var socket : CONTAINER_SOCKETS) {
            read.add(Path.of(socket));
        }
        if (sessionBusSocket != null && sessionBusSocket.getParent() != null) {
            read.add(sessionBusSocket.getParent().resolve(DOCKER_SOCKET));
        }
        unixDockerHost(enrolment.buildEnvironment()).ifPresent(read::add);
    }

    /**
     * Adds a worker's harness writable paths to its write set, less every path that resolves into a credential location:
     * profile validation is lexical, and the runtime resolves the links of the absolute paths it composes.
     */
    private static void addHarnessWritablePaths(List<Path> write, JobId jobId, List<Path> harnessWritablePaths,
            Path home) {
        for (var path : harnessWritablePaths) {
            if (CredentialLocations.refuses(path, home)) {
                LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, jobId, List.of(path));
            } else {
                write.add(path);
            }
        }
    }

    /**
     * The listed read paths of a worker: the composition's grants, less every grant that equals, contains or lies inside
     * the base, which is logged with the credential refusals.
     */
    private List<Path> workerReadPaths(JobId jobId, WorkerReadSet workerReadSet) {
        var composition = workerReadSet.compose();
        var read = new ArrayList<Path>();
        var refused = new ArrayList<Path>(composition.refused());
        for (var path : composition.readPaths()) {
            // the base directory is never granted, whatever an installation prefix or a bundle path names: a grant that
            // equals, contains or lies inside it would expose the token, the stores and other jobs' records
            if (contains(path, base) || contains(base, path)) {
                refused.add(path);
            } else {
                read.add(path);
            }
        }
        if (!refused.isEmpty()) {
            LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, jobId, refused);
        }
        return List.copyOf(read);
    }

    /**
     * Adds the project's daemon store to the socket list: a directory entry grants the sockets the daemons of the store
     * create, which a warm daemon may create after the job started.
     */
    private void addDaemonSockets(List<Path> sockets, ProjectEnrolment enrolment) {
        sockets.add(daemonStore(base, systemTemp, deviceRoot, enrolment));
    }

    /**
     * Adds the container engine's sockets of a {@code build} job of a project with the opt-in; without it they are on no
     * job's socket list.
     */
    private void addEngineSockets(List<Path> sockets, ProjectEnrolment enrolment) {
        if (enrolment.containerEngine() == null) {
            return;
        }
        for (var socket : CONTAINER_SOCKETS) {
            sockets.add(Path.of(socket));
        }
        if (sessionBusSocket != null && sessionBusSocket.getParent() != null) {
            sockets.add(sessionBusSocket.getParent().resolve(DOCKER_SOCKET));
        }
        unixDockerHost(enrolment.buildEnvironment()).ifPresent(sockets::add);
    }

    /**
     * Adds the agent sockets of a {@code git} job: the SSH agent socket the enrolment recorded from {@code ssh -G}
     * (the {@code IdentityAgent} socket where the operator's SSH configuration names one, {@code SSH_AUTH_SOCK}
     * otherwise), and the GPG agent's sockets where the captured login environment names a GPG agent
     * ({@code GNUPGHOME}, {@code GPG_AGENT_INFO} or {@code GPG_TTY}), below the captured {@code GNUPGHOME} or the
     * default {@code ~/.gnupg}.
     */
    private void addAgentSockets(List<Path> sockets, ProjectEnrolment enrolment) {
        var environment = enrolment.buildEnvironment();
        var recorded = optionalAbsolute(enrolment.sshAgentSocket());
        var sshAuthSock = recorded.isPresent() ? recorded : optionalAbsolute(environment.get("SSH_AUTH_SOCK"));
        if (sshAuthSock.isPresent() && !refusesSocket(sshAuthSock.get())) {
            sockets.add(sshAuthSock.get());
        }
        if (namesGpgAgent(environment)) {
            var defaultHome = Path.of(System.getProperty(USER_HOME), ".gnupg");
            var named = environment.get("GNUPGHOME");
            var gnupgHome = named == null ? defaultHome
                    : optionalAbsolute(named).orElse(defaultHome);
            sockets.add(gnupgHome.resolve("S.gpg-agent"));
            sockets.add(gnupgHome.resolve("S.gpg-agent.extra"));
        }
    }

    private static boolean namesGpgAgent(SortedMap<String, String> environment) {
        return Stream.of("GNUPGHOME", "GPG_AGENT_INFO", "GPG_TTY")
                .anyMatch(name -> environment.get(name) != null && !environment.get(name).isEmpty());
    }

    /**
     * The project paths a worker writes, which follow its role class: a {@code writer} writes its plan worktree and the
     * project's {@value #PROJECT_TEMP}, or only the latter without a plan worktree, and every {@code write_paths} entry
     * that does not contain the project root — an entry inside the project root only where it lies, also after its
     * links are followed, inside that worktree or {@value #PROJECT_TEMP}, so neither an entry elsewhere in the checkout nor a link
     * inside the worktree that leads out of it widens a writer; the sandbox opens a write path following its links. An
     * entry left out for that reason is named in the refusal record (PM_RUNTIME-158). A {@code read_only} or
     * {@code zero_tool} worker writes no path of the project and keeps only the
     * {@code write_paths} entries that neither lie inside the project root nor contain it: an entry that contains the
     * root would make the whole project writable. Both directions are decided by the normalized paths and by the real
     * paths, so an entry that reaches the root through a symbolic link is dropped as well.
     *
     * @param projectRoot  the normalized project root
     * @param writePaths   the validated, normalized {@code write_paths} entries
     * @param roleClass    the role class of the worker
     * @param planWorktree the plan worktree the worker runs in; {@code null} when it runs elsewhere. A writer's plan
     *                     worktree below the project root is taken as given: the composer cannot tell it from another
     *                     directory of the checkout, so the start is trusted for the path
     * @param home         the home directory the credential locations are relative to
     * @param jobId        the id of the job, named by the refusal record
     * @throws IllegalArgumentException if the role class is absent, or a writer's plan worktree is the project root or
     *                                  lies outside it
     */
    private static List<Path> workerProjectWrites(Path projectRoot, List<Path> writePaths,
            @Nullable RoleClass roleClass, @Nullable Path planWorktree, Path home, JobId jobId) {
        if (roleClass == null) {
            throw new IllegalArgumentException("A worker job needs the role class of its worker");
        }
        var write = new ArrayList<Path>();
        if (roleClass == RoleClass.WRITER) {
            var allowedInside = new ArrayList<Path>();
            var temp = projectRoot.resolve(PROJECT_TEMP);
            if (planWorktree != null) {
                var worktree = planWorktree.toAbsolutePath().normalize();
                if (worktree.equals(projectRoot) || !worktree.startsWith(projectRoot)) {
                    throw new IllegalArgumentException(
                            "A plan worktree must lie inside the project root and not be the root itself: "
                                    + planWorktree);
                }
                write.add(worktree);
                allowedInside.add(worktree);
            }
            write.add(temp);
            allowedInside.add(temp);
            writePaths.stream()
                    .filter(path -> keepBesideRoot(path, projectRoot, jobId))
                    .filter(path -> !contains(projectRoot, path) || keepInsideWrite(path, allowedInside, jobId))
                    .forEach(write::add);
        } else {
            writePaths.stream()
                    .filter(path -> !contains(projectRoot, path) && !contains(path, projectRoot))
                    .forEach(write::add);
        }
        return write.stream().filter(path -> keepWorkerWrite(path, home, jobId)).toList();
    }

    /**
     * Whether a writer keeps an entry as far as the project root goes: not when it equals or contains the root, also
     * through a link, because the whole project would be writable. An entry left out is named in the refusal record
     * (PM_RUNTIME-158).
     */
    private static boolean keepBesideRoot(Path path, Path projectRoot, JobId jobId) {
        if (!contains(path, projectRoot)) {
            return true;
        }
        LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, jobId, List.of(path));
        return false;
    }

    /**
     * Whether a writer keeps an entry inside the project root: only when it lies inside one of the directories the writer
     * writes both by its own path and by the place its links resolve to, because a link inside the worktree is opened
     * at its target. An entry left out is named in the refusal record (PM_RUNTIME-158).
     */
    private static boolean keepInsideWrite(Path path, List<Path> allowedInside, JobId jobId) {
        var place = resolvedThroughExistingAncestor(path);
        if (allowedInside.stream().anyMatch(root -> path.toAbsolutePath().normalize().startsWith(root)
                && place.startsWith(resolvedThroughExistingAncestor(root)))) {
            return true;
        }
        LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, jobId, List.of(path));
        return false;
    }

    /**
     * A worker's write set leaves out every entry that equals, contains or lies inside a credential location, after
     * the link resolution, and names it in the refusal record (PM_RUNTIME-158).
     */
    private static boolean keepWorkerWrite(Path path, Path home, JobId jobId) {
        if (CredentialLocations.refuses(path, home)) {
            LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, jobId, List.of(path));
            return false;
        }
        return true;
    }

    /**
     * Whether {@code container} equals or contains {@code contained}, by the normalized paths and by the paths their
     * longest existing ancestors resolve to: an entry that reaches the project root through a symbolic link counts as
     * containing it, and a directory an enrolment declares before it exists is compared by the place it will occupy.
     *
     * @param container the path that may contain the other
     * @param contained the path that may lie inside
     * @return whether {@code container} equals or contains {@code contained}
     */
    private static boolean contains(Path container, Path contained) {
        var normalizedContainer = container.toAbsolutePath().normalize();
        var normalizedContained = contained.toAbsolutePath().normalize();
        return normalizedContained.startsWith(normalizedContainer)
                || resolvedThroughExistingAncestor(normalizedContained)
                .startsWith(resolvedThroughExistingAncestor(normalizedContainer));
    }

    /**
     * The path with the links of its longest existing ancestor resolved and the names below it appended, so a directory
     * that does not exist yet is compared by the place it will occupy. A link whose target does not exist yet is
     * followed by its own text, because the link leads there as soon as the target is made.
     *
     * @param path a normalized absolute path
     * @return the resolved path
     */
    public static Path resolvedThroughExistingAncestor(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException _) {
            return followed(path, path, new LinkBudget());
        }
    }

    /** How many links the resolution of a path that does not exist still follows, over all branches of it. */
    private static final class LinkBudget {

        private int left = MAX_LINKS;

        /** @return whether one more link is followed; a link beyond them counts as a plain name */
        private boolean take() {
            left--;
            return left >= 0;
        }
    }

    /**
     * Applies a path or the text of a link name by name, as the kernel does: a {@code ..} leaves the directory the names
     * before it lead to, not the link they are spelled through. Every name is resolved once, against a place that is
     * resolved already, so the work is bounded by the links followed and the names of their texts.
     *
     * @param place the resolved directory a relative text starts from
     * @param text  the path, or the text of a link
     * @param links the links that are still followed
     */
    private static Path followed(Path place, Path text, LinkBudget links) {
        var current = text.isAbsolute() ? text.getRoot() : place;
        for (var name : text) {
            if ("..".equals(name.toString())) {
                current = Objects.requireNonNullElse(current.getParent(), current);
            } else if (!".".equals(name.toString())) {
                var next = current.resolve(name);
                current = Files.isSymbolicLink(next) && links.take() ? followed(current, linkText(next), links) : next;
            }
        }
        return current;
    }

    /** @return the target text of the link, or its own name when the text cannot be read */
    private static Path linkText(Path link) {
        try {
            return Files.readSymbolicLink(link);
        } catch (IOException _) {
            return link.getFileName();
        }
    }

    /**
     * Whether the project root equals or lies below the system temporary directory (a project below {@code /tmp}, for
     * example). This is the one decision the composer and the runner's default environment composer read: the
     * confinement then leaves the system temporary directory out of a worker's write set, and the environment points a
     * {@code writer}'s {@code TMPDIR} at its project temp directory instead ({@link #workerTemp}). An {@code Environment}
     * a caller supplies composes its own {@code TMPDIR} and is not bound by it. The containment is decided by the
     * normalized paths and by the paths their longest existing ancestors resolve to, so a project root or a system
     * temporary directory reached through a symbolic link is caught by the path it resolves to, and a path that does not
     * exist yet is compared by the place it will occupy.
     *
     * @param projectRoot the project root
     * @param systemTemp  the system temporary directory
     * @return whether the system temporary directory equals or contains the project root
     */
    static boolean projectUnderSystemTemp(Path projectRoot, Path systemTemp) {
        var normalizedRoot = projectRoot.toAbsolutePath().normalize();
        var normalizedTemp = systemTemp.toAbsolutePath().normalize();
        return normalizedRoot.startsWith(normalizedTemp)
                || resolvedThroughExistingAncestor(normalizedRoot).startsWith(
                resolvedThroughExistingAncestor(normalizedTemp));
    }

    /**
     * The temporary directory a worker's {@code TMPDIR} names, in agreement with its write set: a {@code writer} whose
     * project root lies under the system temporary directory gets {@code <root>/}{@value #PROJECT_TEMP}, which its write
     * set grants; every other worker, and every worker of a project outside the system temporary directory, keeps the
     * system temporary directory. A {@code read_only}, chat or {@code zero_tool} worker of a project under the system
     * temporary directory therefore has no writable temporary directory.
     *
     * @param projectRoot the project root
     * @param systemTemp  the system temporary directory
     * @param roleClass   the role class of the worker; {@code null} when none is known
     * @return the directory {@code TMPDIR} names
     */
    static Path workerTemp(Path projectRoot, Path systemTemp, @Nullable RoleClass roleClass) {
        if (roleClass == RoleClass.WRITER && projectUnderSystemTemp(projectRoot, systemTemp)) {
            return projectRoot.toAbsolutePath().normalize().resolve(PROJECT_TEMP);
        }
        return systemTemp;
    }

    /**
     * Adds the project's daemon store to the write set and creates it. The digest is taken over the write set before
     * the store is added, so the path is not self-referential.
     */
    private void addDaemonStore(List<Path> write, ProjectEnrolment enrolment) {
        var store = daemonStore(base, systemTemp, deviceRoot, enrolment);
        BuildDaemonStore.ensure(store);
        write.add(store);
    }

    /**
     * The project's daemon store over the write set the confinement composes, before the store itself is added. The
     * environment and the write set name one directory through this one computation.
     *
     * @param base       the runtime base directory
     * @param systemTemp the system temporary directory
     * @param deviceRoot the device nodes directory
     * @param enrolment  the verified enrolment
     * @return the daemon store of the project and write set
     */
    public static Path daemonStore(Path base, Path systemTemp, Path deviceRoot, ProjectEnrolment enrolment) {
        var write = new ArrayList<Path>();
        write.add(Path.of(enrolment.projectRoot()));
        for (var path : enrolment.writePaths()) {
            write.add(Path.of(path));
        }
        write.add(systemTemp);
        write.add(deviceRoot);
        return BuildDaemonStore.path(base, enrolment.projectId(), write);
    }

    /**
     * Refuses a project root that overlaps the base by its normalized paths or by the paths their links resolve to, in
     * either direction: a root that is a link to the base, into it or to one of its ancestors is refused.
     *
     * @param projectRoot  the project root
     * @param planMarshall the directory of the product in the home
     * @throws IllegalArgumentException if the project root overlaps a protected runtime tree
     */
    private void requireRootOutside(Path projectRoot, Path planMarshall) {
        requireOutside(projectRoot, planMarshall, "project_root");
        if (contains(projectRoot, base) || contains(base, projectRoot)) {
            throw new IllegalArgumentException(
                    "A project_root entry overlaps the protected runtime base directory '" + base + "': " + projectRoot);
        }
    }

    /**
     * @param path  a write path
     * @param root  a protected runtime tree
     * @param name  the name of the entry in the message
     * @throws IllegalArgumentException if the path and the tree contain one another
     */
    private static void requireOutside(Path path, Path root, String name) {
        var normalizedPath = path.toAbsolutePath().normalize();
        var normalizedRoot = root.toAbsolutePath().normalize();
        if (contains(normalizedRoot, normalizedPath) || contains(normalizedPath, normalizedRoot)) {
            throw new IllegalArgumentException(
                    "A " + name + " entry overlaps the protected runtime tree '" + root + "': " + path);
        }
    }

    /**
     * Composes the confinement of a probe, which is verified against a candidate record and not against an enrolment.
     *
     * @param jobId                the id of the probe job
     * @param checkoutRoot         the checkout root of a checkout's script; {@code null} for a probe of the machine
     * @param toolchainCaches      the build write set of a checkout's script; empty otherwise
     * @param harnessProbe         whether the probe is a harness probe
     * @param harnessWritablePaths the sub-paths the harness profile declares writable
     * @return the confinement
     */
    public JobConfinement forProbe(JobId jobId, @Nullable Path checkoutRoot, List<Path> toolchainCaches,
            boolean harnessProbe, List<Path> harnessWritablePaths) {
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        var write = new ArrayList<Path>();
        var refused = new ArrayList<Path>();
        write.add(systemTemp);
        write.add(deviceRoot);
        var jobPrivate = jobPrivate(jobId);
        if (checkoutRoot != null) {
            addProbeWrite(write, refused, checkoutRoot);
            for (var cache : toolchainCaches) {
                addProbeWrite(write, refused, cache);
            }
        }
        if (harnessProbe) {
            for (var path : harnessWritablePaths) {
                addProbeWrite(write, refused, path);
            }
            // the probe's own data directory is the one place below the base it may write
            var data = jobPrivate.resolve(DATA);
            ensureOwnerDirectory(data);
            write.add(data);
        }
        if (!refused.isEmpty()) {
            LOGGER.warn(RuntimeLogMessages.WARN.WORKER_READ_SET_ENTRY_REFUSED, jobId, refused);
        }
        return new JobConfinement(write, List.of(jobPrivate), List.of(), denied(null));
    }

    /**
     * Composes the confinement of a speech job, which is verified against the path and digest of its local model's
     * check: it writes only the system temporary directory and the device nodes, reads its job-private directory and
     * its model file, wherever the operator keeps it, and has no socket on its list (no network).
     *
     * @param jobId     the id of the speech job
     * @param modelFile the absolute path of the verified model file
     * @return the confinement
     */
    public JobConfinement forSpeech(JobId jobId, Path modelFile) {
        Objects.requireNonNull(jobId, ARG_JOB_ID);
        absolute(modelFile, "modelFile");
        var jobPrivate = jobPrivate(jobId);
        return new JobConfinement(List.of(systemTemp, deviceRoot), List.of(jobPrivate, modelFile), List.of(),
                denied(null), false, List.of(), List.of());
    }

    /** Adds a probe's write path unless it equals, contains or lies inside the runtime base directory. */
    private void addProbeWrite(List<Path> write, List<Path> refused, Path path) {
        if (contains(path, base) || contains(base, path)) {
            refused.add(path);
        } else {
            write.add(path);
        }
    }

    /** Creates a directory only its owner may enter, as the job-private directories are created. */
    private static void ensureOwnerDirectory(Path directory) {
        try {
            Files.createDirectories(directory);
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create the job-private directory " + directory, e);
        }
    }

    /** @return the job-private directory of a job */
    public Path jobPrivate(JobId jobId) {
        return base.resolve(RUN_JOBS).resolve(jobId.value());
    }

    /**
     * The git metadata paths of a project that lie inside the project root, which is the part the launcher must make
     * read-only. The root is not necessarily in the write set: a {@code writer} or {@code read_only} worker's write set
     * no longer holds it, so these paths can lie outside the write set. A linked worktree outside the root is read-only
     * too when one of the write-set entries contains it (the system temporary directory, for example); the rest is
     * covered by the digest.
     */
    private static List<Path> gitMetadataInside(Path projectRoot, List<Path> writeSet) {
        var root = projectRoot.toAbsolutePath().normalize();
        var normalizedWriteSet = writeSet.stream().map(path -> path.toAbsolutePath().normalize()).toList();
        var metadata = GitMetadataPaths.of(root);
        var inside = metadata.paths().stream()
                .filter(path -> path.startsWith(root)
                        || normalizedWriteSet.stream().anyMatch(path::startsWith)).toList();
        // a refused or skipped path is not in the set the worker receives: the launch goes on, and the record makes
        // the smaller read-only set visible instead of leaving it silent (a symlinked .git yields no path at all)
        if (!metadata.refused().isEmpty() || !metadata.skipped().isEmpty()) {
            LOGGER.warn(RuntimeLogMessages.WARN.GIT_METADATA_PATHS_INCOMPLETE, root, metadata.refused().size(),
                    metadata.skipped().size(), inside.size());
        }
        return inside;
    }

    /**
     * The paths excluded from the read set: the base directory, the session bus socket and, without the opt-in, the
     * container engine's sockets.
     */
    private List<Path> denied(@Nullable ProjectEnrolment enrolment) {
        var denied = new ArrayList<Path>();
        denied.add(base);
        if (sessionBusSocket != null) {
            denied.add(sessionBusSocket);
        }
        if (enrolment == null) {
            denyContainerSockets(denied);
        } else if (enrolment.containerEngine() == null) {
            denyContainerSockets(denied);
            unixDockerHost(enrolment.buildEnvironment()).ifPresent(denied::add);
        }
        return denied;
    }

    private void denyContainerSockets(List<Path> denied) {
        for (var socket : CONTAINER_SOCKETS) {
            denied.add(Path.of(socket));
        }
        if (sessionBusSocket != null && sessionBusSocket.getParent() != null) {
            denied.add(sessionBusSocket.getParent().resolve(DOCKER_SOCKET));
        }
    }

    private Optional<Path> unixDockerHost(SortedMap<String, String> environment) {
        var value = environment.get("DOCKER_HOST");
        if (value == null || !value.startsWith("unix:")) {
            return Optional.empty();
        }
        var path = value.substring("unix:".length());
        if (path.startsWith("//")) {
            path = path.substring(2);
        }
        return path.isEmpty() ? Optional.empty()
                : JobConfinementComposer.optionalAbsolute(path).filter(candidate -> !refusesSocket(candidate));
    }

    /**
     * @param socket a captured socket value
     * @return whether the value is no socket of the agent the login names: a directory (which grants every socket
     *         below it), the session bus, or the container engine's socket
     */
    private boolean refusesSocket(Path socket) {
        return Files.isDirectory(socket) || touchesSessionBus(socket) || isEngineSocket(socket);
    }

    private static boolean isEngineSocket(Path socket) {
        var normalized = socket.toAbsolutePath().normalize();
        var resolved = resolvedThroughExistingAncestor(normalized);
        return CONTAINER_SOCKETS.stream().map(candidate -> Path.of(candidate).toAbsolutePath().normalize())
                .anyMatch(engine -> normalized.startsWith(engine) || resolved.startsWith(engine));
    }

    private List<Path> cliConfigDirectories(SortedMap<String, String> environment) {
        var directories = new ArrayList<Path>();
        addIfAbsolute(directories, environment.get("GH_CONFIG_DIR"));
        addIfAbsolute(directories, environment.get("GLAB_CONFIG_DIR"));
        var xdg = environment.get("XDG_CONFIG_HOME");
        if (xdg != null && !xdg.isEmpty()) {
            directories.add(Path.of(xdg, "gh"));
            directories.add(Path.of(xdg, "glab"));
        }
        return directories;
    }

    private static void addIfAbsolute(List<Path> directories, @Nullable String value) {
        if (value != null && !value.isEmpty()) {
            var path = Path.of(value);
            if (path.isAbsolute()) {
                directories.add(path);
            }
        }
    }

    private static Optional<Path> optionalAbsolute(@Nullable String value) {
        if (value == null || value.isEmpty()) {
            return Optional.empty();
        }
        var path = Path.of(value);
        return path.isAbsolute() ? Optional.of(path) : Optional.empty();
    }

    /** @return whether a socket list entry is, contains or lies inside the user's session bus socket */
    private boolean touchesSessionBus(Path socket) {
        return sessionBusSocket != null
                && (contains(socket, sessionBusSocket) || contains(sessionBusSocket, socket));
    }

    private static Path absolute(Path path, String name) {
        Objects.requireNonNull(path, name);
        if (!path.isAbsolute()) {
            throw new IllegalArgumentException(name + " must be absolute: " + path);
        }
        return path;
    }
}
