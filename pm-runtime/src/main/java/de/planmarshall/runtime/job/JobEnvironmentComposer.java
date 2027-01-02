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

import de.planmarshall.core.catalogue.ServerTemplate;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.service.RuntimeVariables;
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

    /** The default of {@code LC_ALL} when the enrolment captured none. */
    public static final String DEFAULT_LC_ALL = "C.UTF-8";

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
     * to the record's {@code env} allowlist; a variable outside the allowlist is absent in the child. The values the
     * record fixes come beside them. Nothing of the runtime's own environment is inherited and no credential variable is
     * ever passed. The validator of the catalogue refuses a fixed value with a name of the runtime, a credential or a
     * variable that loads code; a record that reached this method unchecked is refused here once more.
     *
     * @param enrolment   the verified enrolment of the project
     * @param allowlist   the record's {@code env} allowlist of variable names
     * @param fixedValues the record's {@code env_values}
     * @param egressProxy the loopback URL of the instance's egress proxy; {@code null} when none
     * @return the complete environment
     * @throws IllegalArgumentException if the allowlist names a credential, or a fixed value has a name the runtime
     *                                  composes, one of a credential, one that loads code or one that stands twice; the
     *                                  message names the variable and never its value
     */
    public Map<String, String> forUpstreamServer(ProjectEnrolment enrolment, List<String> allowlist,
            List<ServerTemplate.EnvValue> fixedValues, @Nullable String egressProxy) {
        Objects.requireNonNull(enrolment, "enrolment");
        Objects.requireNonNull(allowlist, "allowlist");
        Objects.requireNonNull(fixedValues, "fixedValues");
        var available = composedForUpstreamServer(enrolment, egressProxy);
        var environment = new TreeMap<String, String>();
        for (var name : allowlist) {
            Objects.requireNonNull(name, "name");
            if (RuntimeVariables.isCredential(name)) {
                throw new IllegalArgumentException("An upstream server environment never carries a credential: " + name);
            }
            var value = available.get(name);
            if (value != null) {
                environment.put(name, value);
            }
        }
        for (var fixed : fixedValues) {
            var refusal = RuntimeVariables.fixedValueRefusal(fixed.name());
            if (refusal.isPresent()) {
                throw new IllegalArgumentException("A server template may not fix the variable " + fixed.name() + ": "
                        + refusal.get());
            }
            if (allowlist.contains(fixed.name()) || environment.putIfAbsent(fixed.name(), fixed.value()) != null) {
                throw new IllegalArgumentException("A server template names the variable twice: " + fixed.name());
            }
        }
        refuseCredential(environment);
        return Map.copyOf(environment);
    }

    /**
     * Every variable an upstream server can be given before its allowlist is applied; each of its names is one of
     * {@link RuntimeVariables#isComposed(String)}.
     *
     * @param enrolment   the verified enrolment of the project
     * @param egressProxy the loopback URL of the instance's egress proxy; {@code null} when none
     * @return the variables by name
     */
    SortedMap<String, String> composedForUpstreamServer(ProjectEnrolment enrolment, @Nullable String egressProxy) {
        var composed = new TreeMap<String, String>();
        composed.put(RuntimeVariables.PATH, path(enrolment));
        composed.put(RuntimeVariables.HOME, userHome);
        composed.put(RuntimeVariables.USER, userName);
        composed.put(RuntimeVariables.LOGNAME, userName);
        locale(composed, enrolment.buildEnvironment());
        composed.put(RuntimeVariables.TMPDIR, systemTemp.toString());
        if (egressProxy != null) {
            composed.put(RuntimeVariables.HTTPS_PROXY, egressProxy);
            composed.put(RuntimeVariables.HTTP_PROXY, egressProxy);
            composed.put(RuntimeVariables.NO_PROXY, "localhost,127.0.0.1");
        }
        return composed;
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
        environment.put(RuntimeVariables.PATH, path(enrolment));
        environment.put(RuntimeVariables.HOME, userHome);
        environment.put(RuntimeVariables.USER, userName);
        environment.put(RuntimeVariables.LOGNAME, userName);
        locale(environment, enrolment.buildEnvironment());
        // a worker's TMPDIR follows its write set: the confinement composer decides both from one condition
        var temp = jobId.kind() == JobId.Kind.LLM
                ? JobConfinementComposer.workerTemp(Path.of(enrolment.projectRoot()), systemTemp, roleClass)
                : systemTemp;
        environment.put(RuntimeVariables.TMPDIR, temp.toString());
        switch (jobId.kind()) {
            case BUILD, PROJECT_SCRIPT -> {
                buildToolchain(environment, enrolment,
                        jobId.kind() == JobId.Kind.BUILD && enrolment.containerEngine() == ContainerEngine.DOCKER);
                if (egressProxy != null) {
                    environment.put(RuntimeVariables.HTTPS_PROXY, egressProxy);
                    environment.put(RuntimeVariables.HTTP_PROXY, egressProxy);
                    environment.put(RuntimeVariables.NO_PROXY, "localhost,127.0.0.1");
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
        environment.put(RuntimeVariables.PATH, String.join(":", directories));
        environment.put(RuntimeVariables.HOME, userHome);
        environment.put(RuntimeVariables.USER, userName);
        environment.put(RuntimeVariables.LOGNAME, userName);
        locale(environment, Objects.requireNonNull(captured, "captured"));
        environment.put(RuntimeVariables.TMPDIR, systemTemp.toString());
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
        environment.put(RuntimeVariables.PATH, parent == null ? "" : parent.toString());
        environment.put(RuntimeVariables.HOME, userHome);
        environment.put(RuntimeVariables.USER, userName);
        environment.put(RuntimeVariables.LOGNAME, userName);
        locale(environment, new TreeMap<>());
        environment.put(RuntimeVariables.TMPDIR, systemTemp.toString());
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
            environment.put(RuntimeVariables.PM_MCP_JOB_TOKEN, jobToken);
        }
        environment.put(RuntimeVariables.PM_MCP_JOB_ID, jobId.value());
        harnessSwitches.forEach(environment::put);
        var data = base.resolve(JobConfinementComposer.RUN_JOBS).resolve(jobId.value())
                .resolve(JobConfinementComposer.DATA);
        if (workerDataVariable != null) {
            environment.put(workerDataVariable, data.toString());
        }
        if (egressProxy != null) {
            environment.put(RuntimeVariables.HTTPS_PROXY, egressProxy);
            environment.put(RuntimeVariables.HTTP_PROXY, egressProxy);
            environment.put(RuntimeVariables.NO_PROXY, "");
        }
    }

    private static void locale(Map<String, String> environment, SortedMap<String, String> captured) {
        var lcAll = captured.get(RuntimeVariables.LC_ALL);
        environment.put(RuntimeVariables.LC_ALL, lcAll == null || lcAll.isEmpty() ? DEFAULT_LC_ALL : lcAll);
        var lang = captured.get(RuntimeVariables.LANG);
        if (lang != null && !lang.isEmpty()) {
            environment.put(RuntimeVariables.LANG, lang);
        }
        for (var entry : captured.entrySet()) {
            if (entry.getKey().startsWith(RuntimeVariables.LOCALE_PREFIX)
                    && !RuntimeVariables.LC_ALL.equals(entry.getKey()) && !entry.getValue().isEmpty()) {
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

    private static void refuseCredential(Map<String, String> environment) {
        for (var name : environment.keySet()) {
            if (RuntimeVariables.isCredential(name)) {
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
