/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.launch;

import java.nio.file.Path;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.EffectiveRole;

/**
 * What the composer needs to compose one worker launch. Everything in it is server-owned: the effective configuration
 * of the role, the harness's profile facts and verified enrolment, the job-private directory, the prompt's skills, and
 * the contract envelope of a fresh worker's one task.
 *
 * @param role                the effective configuration of the role
 * @param block               the launch contract of the harness's profile
 * @param profileSource       the catalogue level the effective profile came from: {@code release}, {@code machine} or
 *                            {@code project}
 * @param enrolment           the verified enrolment of the harness build
 * @param generationId        the worker's generation, equal to its job id
 * @param runtimeHome         the runtime's installation home, which holds the {@code pm-mcp} binary
 * @param jobPrivateDirectory the job-private directory {@code <base>/run/jobs/<job_id>/}
 * @param workdirKind         the kind of the working directory
 * @param planId              the plan of a plan-worktree launch; {@code null} otherwise
 * @param workdir             the working directory of a plan-worktree or project-checkout launch;
 *                            {@code null} for a job-private launch
 * @param relaySocket         the daemon's socket the relay connects to
 * @param shimParagraph       the paragraph of the shim skill of the client bundle
 * @param skills              where the prompt's skills are read
 * @param fresh               whether the worker is fresh
 * @param writesFreeText      whether the task writes free text, derived from the link schemas
 * @param stateSkills         the skills of the task's state
 * @param domainSkills        the project's domain skills
 * @param envelope            the contract envelope of a fresh worker; {@code null} for a warm worker
 * @param inBandBoundChars    the in-band bound; {@code 0} for no bound
 * @param zeroToolPrompt      the server-fixed prompt of a {@code zero_tool} role
 * @param resumeSessionId     the stored session a resumed generation continues; {@code null} for a new session
 * @param clock               the clock of the spawn instants
 * @param chat                the chat whose worker is launched, which runs {@code read_only} and is primed with its
 *                            subject's core; {@code null} for every other launch
 * @param hostTools           the enrolled machine host tools' absolute paths by name; empty when none is enrolled
 * @since 0.1
 */
@Builder(toBuilder = true)
public record LaunchRequest(EffectiveRole role, HeadlessBlock block, String profileSource, HarnessEnrolment enrolment,
String generationId, Path runtimeHome, Path jobPrivateDirectory, WorkdirKind workdirKind, @Nullable String planId,
@Nullable Path workdir, Path relaySocket, String shimParagraph, SkillSource skills, boolean fresh,
boolean writesFreeText, List<String> stateSkills, List<String> domainSkills, @Nullable ContractEnvelope envelope,
int inBandBoundChars, String zeroToolPrompt, @Nullable String resumeSessionId, InstantSource clock,
@Nullable ChatLaunch chat, Map<String, Path> hostTools) {

    /**
     * A request whose launch sets no helper variable, with no enrolled machine host tools.
     *
     * @param role              the effective configuration of the role
     * @param block             the launch contract of the harness's profile
     * @param profileSource     the catalogue level the effective profile came from
     * @param enrolment         the verified enrolment of the harness build
     * @param generationId      the worker's generation
     * @param runtimeHome       the runtime's installation home
     * @param jobPrivateDirectory the job-private directory
     * @param workdirKind       the kind of the working directory
     * @param planId            the plan of a plan-worktree launch; {@code null} otherwise
     * @param workdir           the working directory; {@code null} for a job-private launch
     * @param relaySocket       the daemon's socket
     * @param shimParagraph     the paragraph of the shim skill
     * @param skills            where the prompt's skills are read
     * @param fresh             whether the worker is fresh
     * @param writesFreeText    whether the task writes free text
     * @param stateSkills       the skills of the task's state
     * @param domainSkills      the project's domain skills
     * @param envelope          the contract envelope of a fresh worker; {@code null} for a warm worker
     * @param inBandBoundChars  the in-band bound
     * @param zeroToolPrompt    the server-fixed prompt of a {@code zero_tool} role
     * @param resumeSessionId   the stored session a resumed generation continues; {@code null} for a new session
     * @param clock             the clock of the spawn instants
     * @param chat              the chat whose worker is launched; {@code null} for every other launch
     */
    public LaunchRequest(EffectiveRole role, HeadlessBlock block, String profileSource, HarnessEnrolment enrolment,
            String generationId, Path runtimeHome, Path jobPrivateDirectory, WorkdirKind workdirKind,
            @Nullable String planId, @Nullable Path workdir, Path relaySocket, String shimParagraph, SkillSource skills,
            boolean fresh, boolean writesFreeText, List<String> stateSkills, List<String> domainSkills,
            @Nullable ContractEnvelope envelope, int inBandBoundChars, String zeroToolPrompt,
            @Nullable String resumeSessionId, InstantSource clock, @Nullable ChatLaunch chat) {
        this(role, block, profileSource, enrolment, generationId, runtimeHome, jobPrivateDirectory, workdirKind, planId,
                workdir, relaySocket, shimParagraph, skills, fresh, writesFreeText, stateSkills, domainSkills, envelope,
                inBandBoundChars, zeroToolPrompt, resumeSessionId, clock, chat, Map.of());
    }

    /** Copies the lists and validates the working-directory pair. */
    public LaunchRequest {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(block, "block");
        profileSource = profileSource == null || profileSource.isBlank() ? "release" : profileSource;
        if (!Set.of("release", "machine", "project").contains(profileSource)) {
            throw new IllegalArgumentException("profileSource is release, machine or project: " + profileSource);
        }
        Objects.requireNonNull(enrolment, "enrolment");
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(runtimeHome, "runtimeHome");
        Objects.requireNonNull(jobPrivateDirectory, "jobPrivateDirectory");
        Objects.requireNonNull(workdirKind, "workdirKind");
        Objects.requireNonNull(relaySocket, "relaySocket");
        Objects.requireNonNull(shimParagraph, "shimParagraph");
        Objects.requireNonNull(skills, "skills");
        stateSkills = List.copyOf(Objects.requireNonNull(stateSkills, "stateSkills"));
        domainSkills = List.copyOf(Objects.requireNonNull(domainSkills, "domainSkills"));
        Objects.requireNonNull(zeroToolPrompt, "zeroToolPrompt");
        Objects.requireNonNull(clock, "clock");
        if (workdirKind == WorkdirKind.JOB_PRIVATE ? workdir != null : workdir == null) {
            throw new IllegalArgumentException("A %s launch %s a working directory".formatted(workdirKind
                    .wireName(), workdirKind == WorkdirKind.JOB_PRIVATE ? "carries no" : "names"));
        }
        if ((workdirKind == WorkdirKind.PLAN_WORKTREE) != (planId != null)) {
            throw new IllegalArgumentException("Only a plan-worktree launch names its plan");
        }
        hostTools = hostTools == null ? Map.of() : Map.copyOf(hostTools);
    }

    /** The kind of the working directory fixed at the launch. */
    public enum WorkdirKind {
        /** A plan worktree. */
        PLAN_WORKTREE("plan_worktree"),
        /** The enrolled project checkout. */
        PROJECT_CHECKOUT("project_checkout"),
        /** The empty {@code cwd/} of the job-private directory. */
        JOB_PRIVATE("job_private");

        private final String wireName;

        WorkdirKind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the kind in the worker block */
        public String wireName() {
            return wireName;
        }
    }
}
