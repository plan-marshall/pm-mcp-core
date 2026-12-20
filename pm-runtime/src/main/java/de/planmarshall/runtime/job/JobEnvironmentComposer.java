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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.ContainerEngine;
import de.planmarshall.core.store.ProjectEnrolment.HostTool;

/**
 * Builds every job environment from scratch (PM-SEC-5, PM-EXEC-1, PM-EXEC-5): nothing is inherited from the runtime's
 * own environment, each variable has exactly one provenance, and a variable not listed here is not passed.
 * <p>
 * {@code enrolment} values come from the project's {@code build_environment}, captured by the terminal client from the
 * operator's login environment; {@code runtime} values are computed at job start. No job receives
 * {@code DBUS_SESSION_BUS_ADDRESS} or {@code XDG_RUNTIME_DIR}, and no job receives a credential variable.
 * <p>
 * A {@code git} or {@code ci} job exists only for the CLI variant; a native-variant operation runs in process and has
 * no job environment. The credential variables of the CLI variant ({@code GH_ENTERPRISE_TOKEN},
 * {@code GITLAB_PRIVATE_TOKEN}, {@code GIT_ASKPASS}, {@code SSH_ASKPASS}, {@code GIT_CONFIG_PARAMETERS},
 * {@code GIT_CONFIG_COUNT}) are never passed either.
 * <p>
 * Specification: {@code doc/specification/job-runtime/02-confinement-and-environment.adoc} (Job Environment, Session
 * Bus, Container Engine, Build Daemons).
 *
 * @since 0.1
 */
public final class JobEnvironmentComposer implements SubprocessJobRunner.Environment,
        SubprocessJobRunner.ProbeEnvironment {

    /** The variable naming the system temporary directory. */
    public static final String TMPDIR = "TMPDIR";

    private static final String ENV_PATH = "PATH";
    private static final String ENV_HOME = "HOME";
    private static final String ENV_USER = "USER";
    private static final String ENV_LOGNAME = "LOGNAME";

    /** The variable naming the job id and the worker's generation. */
    public static final String PM_MCP_JOB_ID = "PM_MCP_JOB_ID";

    /** The variable carrying the job token of a worker. */
    public static final String PM_MCP_JOB_TOKEN = "PM_MCP_JOB_TOKEN";

    /** The variable naming the worker's egress proxy. */
    public static final String HTTPS_PROXY = "HTTPS_PROXY";

    /** The variable naming the worker's egress proxy. */
    public static final String HTTP_PROXY = "HTTP_PROXY";

    /** The variable that must stay empty for a worker. */
    public static final String NO_PROXY = "NO_PROXY";

    /** The default of {@code LC_ALL} when the enrolment captured none. */
    public static final String DEFAULT_LC_ALL = "C.UTF-8";

    /** The variable of the locale override. */
    private static final String LC_ALL = "LC_ALL";

    /** The prefixes of enrolment variables a {@code ci} job receives. */
    private static final List<String> TESTCONTAINERS_PREFIX = List.of("TESTCONTAINERS_");

    private final Path base;
    private final Path systemTemp;
    private final Path deviceRoot;
    private final Path runtimeSocket;
    private final String userName;
    private final String userHome;

    /**
     * @param base       the runtime base directory {@code <PM_MCP_BASE>}
     * @param systemTemp the system temporary directory
     */
    public JobEnvironmentComposer(Path base, Path systemTemp) {
        this(base, systemTemp, Path.of("/dev"));
    }

    /**
     * @param base       the runtime base directory {@code <PM_MCP_BASE>}
     * @param systemTemp the system temporary directory
     * @param deviceRoot the device nodes directory
     */
    public JobEnvironmentComposer(Path base, Path systemTemp, Path deviceRoot) {
        this.base = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        this.systemTemp = Objects.requireNonNull(systemTemp, "systemTemp").toAbsolutePath().normalize();
        this.deviceRoot = Objects.requireNonNull(deviceRoot, "deviceRoot").toAbsolutePath().normalize();
        this.runtimeSocket = this.base.resolve(JobConfinementComposer.RUNTIME_SOCKET);
        this.userName = System.getProperty("user.name", "");
        this.userHome = System.getProperty("user.home", "");
    }

    /**
     * {@inheritDoc}
     *
     * <p>A worker's token, data home, egress proxy and harness switches are supplied by the caller that runs a worker;
     * this implementation of the seam passes none of them.
     */
    @Override
    public Map<String, String> of(VerifiedJob job, JobId jobId) {
        return forJob(job.enrolment(), jobId, Map.of(), null, null, null,
                null, null, null, false, null);
    }

    @Override
    public Map<String, String> of(VerifiedJob job, JobId jobId, boolean runRepositoryHooks) {
        return forJob(job.enrolment(), jobId, Map.of(), null, null, null,
                null, null, null, runRepositoryHooks, null);
    }

    @Override
    public Map<String, String> ofWorker(ProjectEnrolment enrolment, JobId jobId, Map<String, String> harnessSwitches,
            @Nullable String jobToken, @Nullable String workerDataVariable, @Nullable String egressProxy,
            @Nullable RoleClass roleClass) {
        return forJob(enrolment, jobId, harnessSwitches, jobToken, workerDataVariable, egressProxy, null,
                null, null, false, roleClass);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A probe's captured enrolment rows are empty when the caller supplies none.
     */
    @Override
    public Map<String, String> of(ProbeCandidate candidate, JobId jobId) {
        return of(candidate, jobId, new TreeMap<>());
    }

    /**
     * {@inheritDoc}
     *
     * <p>The captured rows are the enrolment rows of the login environment the terminal client sent: its locale, and
     * nothing else of a login environment, because the probe environment passes no credential and no session variable.
     */
    @Override
    public Map<String, String> of(ProbeCandidate candidate, JobId jobId, SortedMap<String, String> captured) {
        return forProbe(candidate.executable().path(),
                candidate.interpreter() == null ? null : candidate.interpreter().path(),
                candidate.kind() == ProbeCandidate.Kind.LOGIN, captured);
    }

    /**
     * The environment of a local upstream MCP server (Job Runtime § Local Upstream MCP Servers): built from scratch from
     * the rows of a job's base environment, the egress proxy rows when the record's proxy is started, and then filtered
     * to the record's {@code env} allowlist; a variable outside the allowlist is absent in the child. Nothing of the
     * runtime's own environment is inherited and no credential variable is ever passed.
     *
     * @param enrolment   the verified enrolment of the project
     * @param allowlist   the record's {@code env} allowlist of variable names
     * @param egressProxy the loopback URL of the instance's egress proxy; {@code null} when none
     * @return the complete environment
     */
    public Map<String, String> forUpstreamServer(ProjectEnrolment enrolment, List<String> allowlist,
            @Nullable String egressProxy) {
        Objects.requireNonNull(enrolment, "enrolment");
        Objects.requireNonNull(allowlist, "allowlist");
        var available = new TreeMap<String, String>();
        available.put(ENV_PATH, path(enrolment));
        available.put(ENV_HOME, userHome);
        available.put(ENV_USER, userName);
        available.put(ENV_LOGNAME, userName);
        locale(available, enrolment.buildEnvironment());
        available.put(TMPDIR, systemTemp.toString());
        if (egressProxy != null) {
            available.put(HTTPS_PROXY, egressProxy);
            available.put(HTTP_PROXY, egressProxy);
            available.put(NO_PROXY, "localhost,127.0.0.1");
        }
        var environment = new TreeMap<String, String>();
        for (var name : allowlist) {
            Objects.requireNonNull(name, "name");
            if (isCredential(name)) {
                throw new IllegalArgumentException("An upstream server environment never carries a credential: " + name);
            }
            var value = available.get(name);
            if (value != null) {
                environment.put(name, value);
            }
        }
        refuseCredential(environment);
        return Map.copyOf(environment);
    }

    /**
     * The environment of a process job.
     *
     * @param enrolment          the verified enrolment
     * @param jobId              the id of the job
     * @param harnessSwitches    the harness switches a worker's profile declares; ignored for other kinds
     * @param jobToken           the job token of a worker; {@code null} for other kinds
     * @param workerDataVariable the data-home variable of a worker's harness; {@code null} for other kinds
     * @param egressProxy        the loopback URL of a worker's egress proxy; {@code null} for other kinds
     * @param sshAuthSock        the SSH agent socket of a {@code git} job, when the effective remote needs it
     * @param committerName      the committer name of a commit-creating {@code git} job; {@code null} otherwise
     * @param committerEmail     the committer email of a commit-creating {@code git} job; {@code null} otherwise
     * @param runRepositoryHooks whether a {@code git} job runs repository hooks
     * @param roleClass          the role class of a worker, which decides its {@code TMPDIR} when the project root lies
     *                           under the system temporary directory; {@code null} for other kinds
     * @return the complete environment
     */
    // java:S107 does not apply: the method carries the rows of the job-environment table, one parameter per variable
    // group; grouping them into a holder would hide which row a caller sets and where its value comes from.
    @SuppressWarnings("java:S107")
    public Map<String, String> forJob(ProjectEnrolment enrolment, JobId jobId,
            Map<String, String> harnessSwitches, @Nullable String jobToken, @Nullable String workerDataVariable,
            @Nullable String egressProxy, @Nullable String sshAuthSock, @Nullable String committerName,
            @Nullable String committerEmail, boolean runRepositoryHooks, @Nullable RoleClass roleClass) {
        Objects.requireNonNull(enrolment, "enrolment");
        Objects.requireNonNull(jobId, "jobId");
        var environment = new TreeMap<String, String>();
        environment.put(ENV_PATH, path(enrolment));
        environment.put(ENV_HOME, userHome);
        environment.put(ENV_USER, userName);
        environment.put(ENV_LOGNAME, userName);
        locale(environment, enrolment.buildEnvironment());
        // a worker's TMPDIR follows its write set: the confinement composer decides both from one condition
        var temp = jobId.kind() == JobId.Kind.LLM
                ? JobConfinementComposer.workerTemp(Path.of(enrolment.projectRoot()), systemTemp, roleClass)
                : systemTemp;
        environment.put(TMPDIR, temp.toString());
        switch (jobId.kind()) {
            case BUILD, PROJECT_SCRIPT -> {
                buildToolchain(environment, enrolment,
                        jobId.kind() == JobId.Kind.BUILD && enrolment.containerEngine() == ContainerEngine.DOCKER);
                if (egressProxy != null) {
                    environment.put(HTTPS_PROXY, egressProxy);
                    environment.put(HTTP_PROXY, egressProxy);
                    environment.put(NO_PROXY, "localhost,127.0.0.1");
                }
            }
            case GIT -> {
                git(environment, sshAuthSock, committerName, committerEmail);
                if (runRepositoryHooks) {
                    buildToolchain(environment, enrolment, false);
                }
            }
            case CI -> ci(environment, enrolment);
            case LLM -> worker(environment, jobId, harnessSwitches, jobToken, workerDataVariable, egressProxy);
            case PROBE -> {
                // a probe never reaches this method; forProbe composes its environment
            }
            default -> {
                // the set is closed; no other kind has an environment here
            }
        }
        refuseCredential(environment);
        return Map.copyOf(environment);
    }

    /**
     * The probe environment.
     *
     * @param executable  the probed executable
     * @param interpreter its interpreter, for a script; {@code null} otherwise
     * @param loginProbe  whether the probe needs the harness's login environment
     * @param captured    the captured enrolment rows of the machine
     * @return the complete environment
     */
    public Map<String, String> forProbe(Path executable, @Nullable Path interpreter, boolean loginProbe,
            SortedMap<String, String> captured) {
        Objects.requireNonNull(executable, "executable");
        var environment = new TreeMap<String, String>();
        var directories = new ArrayList<String>();
        if (interpreter != null && interpreter.getParent() != null) {
            directories.add(interpreter.getParent().toString());
        }
        directories.add(executable.getParent().toString());
        environment.put(ENV_PATH, String.join(":", directories));
        environment.put(ENV_HOME, userHome);
        environment.put(ENV_USER, userName);
        environment.put(ENV_LOGNAME, userName);
        locale(environment, Objects.requireNonNull(captured, "captured"));
        environment.put(TMPDIR, systemTemp.toString());
        if (loginProbe) {
            environment.put("NO_COLOR", "1");
        }
        refuseCredential(environment);
        return Map.copyOf(environment);
    }

    /**
     * The environment of a speech job: the directory of its verified program on {@code PATH}, the locale default
     * and the home, user and login name rows. Nothing of the runtime's own environment and no socket variable is
     * passed.
     *
     * @param executable the verified program of the speech job
     * @param jobId      the id of the job; the specification lists no job id for a speech job
     * @return the complete environment
     */
    public Map<String, String> forSpeech(Path executable, JobId jobId) {
        Objects.requireNonNull(executable, "executable");
        Objects.requireNonNull(jobId, "jobId");
        var environment = new TreeMap<String, String>();
        var parent = executable.getParent();
        environment.put(ENV_PATH, parent == null ? "" : parent.toString());
        environment.put(ENV_HOME, userHome);
        environment.put(ENV_USER, userName);
        environment.put(ENV_LOGNAME, userName);
        locale(environment, new TreeMap<>());
        environment.put(TMPDIR, systemTemp.toString());
        refuseCredential(environment);
        return Map.copyOf(environment);
    }

    private void buildToolchain(Map<String, String> environment, ProjectEnrolment enrolment,
            boolean withContainerEngine) {
        copy(environment, enrolment.buildEnvironment(), List.of("JAVA_HOME", "GRADLE_USER_HOME"));
        environment.put("MVND_DAEMON_STORAGE", BuildDaemonStore.mvndDirectory(daemonStore(enrolment)).toString());
        if (withContainerEngine) {
            copy(environment, enrolment.buildEnvironment(), List.of("DOCKER_HOST", "DOCKER_CONFIG"));
            copyPrefixed(environment, enrolment.buildEnvironment(), TESTCONTAINERS_PREFIX);
        }
    }

    /**
     * The daemon store over the same write set the confinement composes, before the store itself is added, so the
     * environment and the write set name one directory.
     */
    private Path daemonStore(ProjectEnrolment enrolment) {
        return JobConfinementComposer.daemonStore(base, systemTemp, deviceRoot, enrolment);
    }

    private void git(Map<String, String> environment, @Nullable String sshAuthSock, @Nullable String committerName,
            @Nullable String committerEmail) {
        if (sshAuthSock != null) {
            environment.put("SSH_AUTH_SOCK", sshAuthSock);
        }
        environment.put("GIT_TERMINAL_PROMPT", "0");
        environment.put("GCM_INTERACTIVE", "never");
        environment.put("GIT_OPTIONAL_LOCKS", "0");
        if (committerName != null) {
            environment.put("GIT_COMMITTER_NAME", committerName);
        }
        if (committerEmail != null) {
            environment.put("GIT_COMMITTER_EMAIL", committerEmail);
        }
    }

    private void ci(Map<String, String> environment, ProjectEnrolment enrolment) {
        copy(environment, enrolment.buildEnvironment(), List.of("GH_CONFIG_DIR", "GLAB_CONFIG_DIR", "XDG_CONFIG_HOME"));
        environment.put("GH_PROMPT_DISABLED", "1");
        environment.put("GH_NO_UPDATE_NOTIFIER", "1");
        environment.put("NO_COLOR", "1");
    }

    private void worker(Map<String, String> environment, JobId jobId, Map<String, String> harnessSwitches,
            @Nullable String jobToken, @Nullable String workerDataVariable, @Nullable String egressProxy) {
        if (jobToken != null) {
            environment.put(PM_MCP_JOB_TOKEN, jobToken);
        }
        environment.put(PM_MCP_JOB_ID, jobId.value());
        harnessSwitches.forEach(environment::put);
        var data = base.resolve(JobConfinementComposer.RUN_JOBS).resolve(jobId.value())
                .resolve(JobConfinementComposer.DATA);
        if (workerDataVariable != null) {
            environment.put(workerDataVariable, data.toString());
        }
        if (egressProxy != null) {
            environment.put(HTTPS_PROXY, egressProxy);
            environment.put(HTTP_PROXY, egressProxy);
            environment.put(NO_PROXY, "");
        }
    }

    private static void locale(Map<String, String> environment, SortedMap<String, String> captured) {
        var lcAll = captured.get(LC_ALL);
        environment.put(LC_ALL, lcAll == null || lcAll.isEmpty() ? DEFAULT_LC_ALL : lcAll);
        var lang = captured.get("LANG");
        if (lang != null && !lang.isEmpty()) {
            environment.put("LANG", lang);
        }
        for (var entry : captured.entrySet()) {
            if (entry.getKey().startsWith("LC_") && !LC_ALL.equals(entry.getKey()) && !entry.getValue().isEmpty()) {
                environment.put(entry.getKey(), entry.getValue());
            }
        }
    }

    private static void copy(Map<String, String> environment, SortedMap<String, String> captured, List<String> names) {
        for (var name : names) {
            var value = captured.get(name);
            if (value != null && !value.isEmpty()) {
                environment.put(name, value);
            }
        }
    }

    private static void copyPrefixed(Map<String, String> environment, SortedMap<String, String> captured,
            List<String> prefixes) {
        for (var entry : captured.entrySet()) {
            if (prefixes.stream().anyMatch(entry.getKey()::startsWith) && !entry.getValue().isEmpty()) {
                environment.put(entry.getKey(), entry.getValue());
            }
        }
    }

    /**
     * @param name a variable name
     * @return whether the name names a credential the runtime never passes
     */
    public static boolean isCredential(String name) {
        if (PM_MCP_JOB_TOKEN.equals(name) || PM_MCP_JOB_ID.equals(name)) {
            return false;
        }
        return "GH_TOKEN".equals(name) || "GITHUB_TOKEN".equals(name) || "GITLAB_TOKEN".equals(name)
                || "GH_ENTERPRISE_TOKEN".equals(name) || "GITLAB_PRIVATE_TOKEN".equals(name)
                || "GIT_ASKPASS".equals(name) || "SSH_ASKPASS".equals(name)
                || "GIT_CONFIG_PARAMETERS".equals(name) || "GIT_CONFIG_COUNT".equals(name)
                || name.endsWith("_TOKEN") || name.endsWith("_PASSWORD") || name.endsWith("_SECRET")
                || name.endsWith("_KEY") || name.endsWith("_API_KEY");
    }

    private static void refuseCredential(Map<String, String> environment) {
        for (var name : environment.keySet()) {
            if (isCredential(name)) {
                throw new IllegalArgumentException("A job environment never carries a credential: " + name);
            }
        }
    }

    private String path(ProjectEnrolment enrolment) {
        var directories = new LinkedHashSet<String>();
        for (HostTool tool : enrolment.hostTools()) {
            directories.add(Path.of(tool.executablePath()).getParent().toString());
            if (tool.interpreter() != null) {
                var interpreter = tool.interpreter().wireName();
                enrolment.hostTools().stream().filter(candidate -> candidate.name().wireName().equals(interpreter))
                        .map(candidate -> Path.of(candidate.executablePath()).getParent().toString())
                        .forEach(directories::add);
            }
        }
        return String.join(":", directories);
    }

    /** @return the path of the runtime socket, on the socket list of every worker */
    public Path runtimeSocket() {
        return runtimeSocket;
    }

    /** @return the directory of the job-private directories */
    public Path jobPrivateDirectories() {
        return base.resolve(JobConfinementComposer.RUN_JOBS);
    }
}
