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

import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;


import lombok.Builder;

import de.planmarshall.core.role.RoleClass;

/**
 * One role a composed unit names, with the classes its use admits (PM-WORK-1, Composition Check).
 * <p>
 * A model state names a role for an entity kind; the kind decides the class the role's tasks require. The compiled table
 * of {@link #classesOf} names the shipped kinds: the screener's `screen` and the judge's grading kind `zero_tool` are
 * {@code zero_tool}; `envelope`, `remediation-fix`, `commit-fix`, `simplify-apply`, `conflict` and the pre-existing
 * `task` kind are {@code writer}; every other kind requires {@code read_only}, the class of the planning, review and
 * triage kinds and of the vote kind — `vote`, and the kind registry's `decision`. A consultation clause admits every class but {@code zero_tool}. A
 * unit that registers a writer kind of its own passes its class set to {@link #RoleUse} directly; the compiled table
 * covers the shipped kinds only.
 *
 * @param stateId         the state that names the role
 * @param role            the role name
 * @param acceptedClasses the classes the use admits
 * @param consultation    whether the use is a {@code consult role} clause
 * @param narrowsWriter   whether a {@code writer} role is narrowed to {@code read_only} for the use instead of
 *                        refused: the use of a chat's reply
 * @since 0.1
 */
@Builder
public record RoleUse(String stateId, String role, Set<RoleClass> acceptedClasses, boolean consultation,
boolean narrowsWriter) {

    /** Copies the set. */
    public RoleUse {
        Objects.requireNonNull(stateId, "stateId");
        Objects.requireNonNull(role, "role");
        acceptedClasses = Set.copyOf(acceptedClasses);
    }

    /**
     * @param stateId    the model state
     * @param entityKind the entity kind of the {@code job llm} clause
     * @param role       the role name
     * @return the use of a model state
     */
    public static RoleUse forModelJob(String stateId, String entityKind, String role) {
        return new RoleUse(stateId, role, classesOf(entityKind), false, CHAT_REPLY.equals(entityKind));
    }

    /**
     * @param stateId the state that consults
     * @param role    the consulted role
     * @return the use of a {@code consult role} clause
     */
    public static RoleUse forConsultation(String stateId, String role) {
        return new RoleUse(stateId, role, CONSULTATION_CLASSES, true, false);
    }

    /** The classes a {@code consult role} clause admits: every class but {@code zero_tool}. */
    public static final Set<RoleClass> CONSULTATION_CLASSES = Arrays.stream(RoleClass.values())
            .filter(roleClass -> roleClass != RoleClass.ZERO_TOOL)
            .collect(Collectors.toUnmodifiableSet());

    /** The chat reply kind, declared of class {@code read_only} by this module. */
    public static final String CHAT_REPLY = "chat-reply";

    /** The declared class sets of the shipped kinds; a kind outside the table requires {@code read_only}. */
    public static final Map<String, Set<RoleClass>> DECLARED_CLASSES = Map.ofEntries(
            Map.entry("screen", Set.of(RoleClass.ZERO_TOOL)),
            Map.entry("zero_tool", Set.of(RoleClass.ZERO_TOOL)),
            Map.entry("envelope", Set.of(RoleClass.WRITER)),
            Map.entry("task", Set.of(RoleClass.WRITER)),
            Map.entry("remediation-fix", Set.of(RoleClass.WRITER)),
            Map.entry("commit-fix", Set.of(RoleClass.WRITER)),
            Map.entry("simplify-apply", Set.of(RoleClass.WRITER)),
            Map.entry("conflict", Set.of(RoleClass.WRITER)),
            Map.entry(CHAT_REPLY, Set.of(RoleClass.READ_ONLY)),
            Map.entry("decision", Set.of(RoleClass.READ_ONLY)),
            Map.entry("triage", Set.of(RoleClass.READ_ONLY)),
            Map.entry("simplify", Set.of(RoleClass.READ_ONLY)),
            Map.entry("commit-message", Set.of(RoleClass.READ_ONLY)),
            Map.entry("lessons-review", Set.of(RoleClass.READ_ONLY)),
            Map.entry("vote", Set.of(RoleClass.READ_ONLY)));

    /**
     * @param entityKind a registered entity kind
     * @return the classes the kind's tasks require
     */
    /**
     * The class a role of the given class runs this use with (Model Work § Composition Check): its own class where the
     * use admits it, {@code read_only} for a {@code writer} role of a chat, which is narrowed instead of refused, and
     * none for every other mismatch.
     *
     * @param roleClass the class of the role's artifact
     * @return the class the use runs with; empty when the role does not fit the use
     */
    public Optional<RoleClass> classFor(RoleClass roleClass) {
        return classFor(acceptedClasses, narrowsWriter, roleClass);
    }

    static Optional<RoleClass> classFor(Set<RoleClass> accepted, boolean narrowsWriter, RoleClass roleClass) {
        if (accepted.contains(roleClass)) {
            return Optional.of(roleClass);
        }
        if (narrowsWriter && roleClass == RoleClass.WRITER && accepted.contains(RoleClass.READ_ONLY)) {
            return Optional.of(RoleClass.READ_ONLY);
        }
        return Optional.empty();
    }

    public static Set<RoleClass> classesOf(String entityKind) {
        return DECLARED_CLASSES.getOrDefault(entityKind, Set.of(RoleClass.READ_ONLY));
    }
}
