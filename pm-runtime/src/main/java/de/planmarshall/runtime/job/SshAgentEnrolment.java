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
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.ProjectEnrolment;

/**
 * The producer seam of the enrolment's {@code ssh_agent_socket} (Credentials &amp; Enrolment § SSH signing): an
 * {@code ssh -G <host>} job runs at the enrolment of a project and its output is resolved through
 * {@link SshAgentResolver}, which records the {@code IdentityAgent} socket in the enrolment. The onboarding wiring
 * that starts the {@code ssh -G} job and calls this seam is the assembly's and is stated as owed outside.
 *
 * @since 0.1
 */
@UtilityClass
public class SshAgentEnrolment {

    /** Starts the {@code ssh -G <host>} job as the enrolment's verification command would and answers its output. */
    @FunctionalInterface
    public interface SshGJob {

        /**
         * @param host the remote's host
         * @return the output of {@code ssh -G <host>}, or empty when the job was refused or failed
         */
        Optional<String> output(String host);
    }

    /**
     * Resolves the agent socket for the host and records it in the enrolment.
     *
     * @param enrolment the enrolment being built
     * @param host      the remote's host
     * @param job       the {@code ssh -G} job seam
     * @param home      the operator's home directory
     * @return the enrolment with its {@code ssh_agent_socket}; unchanged when the job produced no output, and with its
     *         captured {@code SSH_AUTH_SOCK} removed when an explicit selection is unreachable or {@code none}
     */
    public static ProjectEnrolment recordSocket(ProjectEnrolment enrolment, String host, SshGJob job, Path home) {
        Objects.requireNonNull(enrolment, "enrolment");
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(job, "job");
        Objects.requireNonNull(home, "home");
        var output = job.output(host);
        if (output.isEmpty()) {
            return enrolment;
        }
        var resolution = SshAgentResolver.fromSshG(output.get(), enrolment.buildEnvironment(), home, host);
        if (!resolution.reachable()) {
            return withoutAmbientAgentFallback(enrolment);
        }
        return enrolment.toBuilder().sshAgentSocket(resolution.socket().toString()).build();
    }

    private static ProjectEnrolment withoutAmbientAgentFallback(ProjectEnrolment enrolment) {
        var environment = enrolment.buildEnvironment();
        if (enrolment.sshAgentSocket() == null && !environment.containsKey("SSH_AUTH_SOCK")) {
            return enrolment;
        }
        var withoutAmbient = new TreeMap<>(environment);
        withoutAmbient.remove("SSH_AUTH_SOCK");
        return enrolment.toBuilder().sshAgentSocket(null).buildEnvironment(withoutAmbient).build();
    }

    /**
     * The FIDO guard at enrolment: a FIDO key whose agent socket is not reachable fails the verification with the
     * cause the setup names.
     *
     * @param host    the remote's host
     * @param keyType the key type of the signing key
     * @param job     the {@code ssh -G} job seam
     * @param environment the captured login environment
     * @param home    the operator's home directory
     * @return the cause when a FIDO key has no reachable agent; empty otherwise
     */
    public static Optional<String> fidoFailure(String host, String keyType, SshGJob job,
            SortedMap<String, String> environment, Path home) {
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(keyType, "keyType");
        Objects.requireNonNull(job, "job");
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(home, "home");
        var output = job.output(host).orElse("");
        var resolution = output.isEmpty() ? new SshAgentResolver.Resolution(null, "the ssh -G job produced no output")
                : SshAgentResolver.fromSshG(output, environment, home, host);
        return SshAgentResolver.fidoWithoutAgent(keyType, resolution);
    }
}
