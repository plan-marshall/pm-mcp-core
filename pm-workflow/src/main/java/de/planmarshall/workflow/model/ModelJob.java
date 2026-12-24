/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.model;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;

/**
 * The task a {@code job llm} state creates (PM-WF-5, PM-WORK-1): the state, the entity it works on, the role name, and the
 * classes its use admits.
 * <p>
 * The accepted classes travel with the job, set by its factory from the entity kind's table ({@link RoleUse#classesOf}) or,
 * for a kind a unit registers with a class set of its own, passed by the caller. Composition and task creation therefore
 * apply one set, never two rules.
 *
 * @param scope           the task's own scope; a plan or epic scope carries its id, the workspace scope carries none, and
 *                        the machine scope is the one that has no project
 * @param stateId         the state the task is created for
 * @param entityKey       the entity the task works on, the key of the task in {@code active_tasks}
 * @param role            the role the state names
 * @param consultation    whether the task serves a {@code consult role} clause
 * @param acceptedClasses the classes the use admits
 * @param chatForm        the form a chat's reply is asked in, whatever the form of the role's artifact: {@code warm}
 *                        for an open chat, {@code fresh} for a chat about ended work; {@code null} for every other
 *                        task. A task with it narrows a {@code writer} role to {@code read_only}
 * @since 0.1
 */
@Builder
public record ModelJob(QueueTaskRecord.Scope scope, String stateId, String entityKey, String role, boolean consultation,
Set<RoleClass> acceptedClasses, @Nullable RoleForm chatForm) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a name is blank
     */
    public ModelJob {
        Objects.requireNonNull(scope, "scope");
        requireNonBlank(stateId, "stateId");
        requireNonBlank(entityKey, "entityKey");
        requireNonBlank(role, "role");
        acceptedClasses = Set.copyOf(Objects.requireNonNull(acceptedClasses, "acceptedClasses"));
    }

    /**
     * @param scope      the task's scope
     * @param stateId    the model state
     * @param entityKey  the entity the task works on
     * @param entityKind the entity kind of the {@code job llm} clause
     * @param role       the role the state names
     * @return the job of a model state
     */
    public static ModelJob forModelJob(QueueTaskRecord.Scope scope, String stateId, String entityKey, String entityKind,
            String role) {
        return new ModelJob(scope, stateId, entityKey, role, false, RoleUse.classesOf(entityKind),
                RoleUse.CHAT_REPLY.equals(entityKind) ? RoleForm.WARM : null);
    }

    /**
     * @param scope     the task's scope
     * @param stateId   the state that consults
     * @param entityKey the entity the task works on
     * @param role      the consulted role
     * @return the job of a consultation
     */
    public static ModelJob consultation(QueueTaskRecord.Scope scope, String stateId, String entityKey, String role) {
        return new ModelJob(scope, stateId, entityKey, role, true, RoleUse.CONSULTATION_CLASSES, null);
    }

    /**
     * @param roleClass the class of the role the state names
     * @return whether the use admits the class
     */
    public boolean accepts(RoleClass roleClass) {
        return classFor(roleClass).isPresent();
    }

    /**
     * @param roleClass the class of the role's artifact
     * @return the class the task runs with: the role's own where the use admits it, {@code read_only} for a
     *         {@code writer} role of a chat's reply, which is narrowed instead of refused; empty for a mismatch
     */
    public Optional<RoleClass> classFor(RoleClass roleClass) {
        return RoleUse.classFor(acceptedClasses, chatForm != null, roleClass);
    }

    /**
     * The reply of a chat about ended work, which a fresh worker serves per turn and which holds no slot between turns
     * (Model Work § The Chat Worker).
     *
     * @param scope     the task's own scope
     * @param stateId   the state the task is created for
     * @param entityKey the entity the task works on
     * @param role      the routed role
     * @return the model job of the reply, asked in the fresh form
     */
    public static ModelJob forEndedChat(QueueTaskRecord.Scope scope, String stateId, String entityKey, String role) {
        return new ModelJob(scope, stateId, entityKey, role, false, RoleUse.classesOf(RoleUse.CHAT_REPLY),
                RoleForm.FRESH);
    }

    /**
     * @param roleClass the class of the role the state names
     * @return what the use requires, for a refusal
     */
    public String requirement(RoleClass roleClass) {
        var required = acceptedClasses.stream().map(RoleClass::wireName).sorted().toList();
        return "the role is %s, the use requires %s".formatted(roleClass.wireName(), required);
    }

    private static void requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
