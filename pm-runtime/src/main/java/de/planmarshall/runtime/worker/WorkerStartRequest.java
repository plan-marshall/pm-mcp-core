/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.queue.QueueTaskId;
import de.planmarshall.runtime.launch.ChatLaunch;
import de.planmarshall.runtime.launch.ContractEnvelope;
import de.planmarshall.runtime.launch.LaunchRequest;

/**
 * What one start needs beyond the supervisor's {@link SupervisorEnvironment} (PM-WORK-3, Worker Launch): the resolved
 * configuration of the role, the working directory the worker is fixed to, the contract envelope of a fresh worker's
 * one task, and the per-task prompt facts the caller derives from the task.
 *
 * @param role            the resolved effective role
 * @param workdirKind     the kind of the working directory fixed at the launch
 * @param planId          the plan of a plan-worktree launch; {@code null} otherwise
 * @param workdir         the working directory of a plan-worktree or project-checkout launch; {@code null} for the
 *                        private working directory of a {@code zero_tool} worker
 * @param envelope        the contract envelope of a fresh worker; {@code null} for a warm worker
 * @param writesFreeText  whether the task writes free text, derived from the link schemas
 * @param stateSkills     the skills of the task's state
 * @param domainSkills    the project's domain skills
 * @param zeroToolPrompt  the server-fixed prompt of a {@code zero_tool} role; {@code ""} for every other role
 * @param resumeSessionId the stored session a resumed generation continues; {@code null} for a new session
 * @param chat            the chat whose worker is started, with the core it is primed with; {@code null} for every
 *                        other worker. A chat's worker takes its form from the turn and not from its role: with
 *                        the envelope of its one turn it is fresh, without one it is the chat's warm generation
 * @param queueTaskId     the queue task the start is for, which a refused start of a {@code zero_tool} role ends
 *                        ({@link WorkerProtocol#closeRefused}); {@code null} for a start whose caller ends the
 *                        task itself or that is for no one task
 * @since 0.1
 */
@Builder
public record WorkerStartRequest(EffectiveRole role, LaunchRequest.WorkdirKind workdirKind, @Nullable String planId,
@Nullable Path workdir, @Nullable ContractEnvelope envelope, boolean writesFreeText, List<String> stateSkills,
List<String> domainSkills, String zeroToolPrompt, @Nullable String resumeSessionId, @Nullable ChatLaunch chat,
@Nullable String queueTaskId) {

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the working-directory pair is inconsistent, a fresh worker has no envelope, a
     *                                  fresh worker resumes a stored session, a warmed worker carries an envelope, or
     *                                  the queue task is named with what is no queue task id: the close of a refused
     *                                  start would fail on it, and with it the later starts of every role
     */
    public WorkerStartRequest {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(workdirKind, "workdirKind");
        Objects.requireNonNull(zeroToolPrompt, "zeroToolPrompt");
        stateSkills = List.copyOf(Objects.requireNonNull(stateSkills, "stateSkills"));
        domainSkills = List.copyOf(Objects.requireNonNull(domainSkills, "domainSkills"));
        if ((workdirKind == LaunchRequest.WorkdirKind.PLAN_WORKTREE) != (planId != null)) {
            throw new IllegalArgumentException("Only a plan-worktree start names its plan");
        }
        if ((workdirKind == LaunchRequest.WorkdirKind.JOB_PRIVATE) != (workdir == null)) {
            throw new IllegalArgumentException("A %s start %s a working directory".formatted(workdirKind.wireName(),
                    workdirKind == LaunchRequest.WorkdirKind.JOB_PRIVATE ? "carries no" : "names"));
        }
        var fresh = form(role, envelope, chat) == RoleForm.FRESH;
        if (fresh && !role.zeroTool() && envelope == null) {
            throw new IllegalArgumentException("A fresh worker carries the contract envelope of its one task");
        }
        if (!fresh && envelope != null) {
            throw new IllegalArgumentException("A warm worker receives its task's contract with the offer");
        }
        if (fresh && resumeSessionId != null) {
            throw new IllegalArgumentException("A resumed generation is a warm worker's");
        }
        if (queueTaskId != null && QueueTaskId.parse(queueTaskId).isEmpty()) {
            throw new IllegalArgumentException("'queueTaskId' is not a queue task id: " + queueTaskId);
        }
    }

    /**
     * @return the form the worker of this start runs in: the role's; for a chat's worker, fresh with the envelope of
     *         its one turn (a chat about ended work, or a routed role that qualifies in the fresh form alone) and
     *         warm without one, whatever the form of the role's artifact
     */
    public RoleForm form() {
        return form(role, envelope, chat);
    }

    private static RoleForm form(EffectiveRole role, @Nullable ContractEnvelope envelope, @Nullable ChatLaunch chat) {
        if (chat == null) {
            return role.form();
        }
        return envelope != null ? RoleForm.FRESH : RoleForm.WARM;
    }
}
