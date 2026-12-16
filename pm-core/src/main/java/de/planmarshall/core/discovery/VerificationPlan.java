/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.CanonicalBuildVerb;

/**
 * The verification a task's changed paths derive (Domain Extensions § Canonical Command Resolution Rules).
 * <p>
 * The plan is a returned value, never a stored record: the planning phases stamp its canonical commands into a task's
 * {@code verification.commands} and the execute phase runs them. Its {@link Command commands} are the canonical build
 * verbs of the build map and the validating verbs of a {@code none} path's domain; its {@code unverified} paths are the
 * ones that derive no command at all — a path no route claims, or a {@code none} path whose domain declares no validating
 * verb — and are reported as unverified, never as passed.
 *
 * @param commands   the derived commands, ordered by domain, scope (whole tree before module), module (nulls first),
 *                   verb and kind; unmodifiable
 * @param unverified the paths that derive no verification, in sorted path order; unmodifiable
 * @since 0.1
 */
public record VerificationPlan(List<Command> commands, List<String> unverified) {

    /**
     * The scope of one derived command: the owning module, or the whole tree for a build system whose discovery job could
     * not run and for a domain verb, which validates the repository rather than a module.
     *
     * @since 0.1
     */
    public enum Scope {

        /** The command runs on the owning module. */
        MODULE,

        /** The command runs over the whole tree. */
        WHOLE_TREE
    }

    /**
     * The kind of one derived command: a canonical build verb of the build map, or a validating verb of a domain.
     *
     * @since 0.1
     */
    public enum Kind {

        /** A canonical build verb of the build map. */
        BUILD,

        /** A validating verb of a domain, which a {@code none} path routes to. */
        DOMAIN
    }

    /**
     * One derived command: a canonical build verb of the build map or a validating verb of a domain.
     *
     * @param domain the build-map domain key whose route claimed the path
     * @param scope  whether the command runs on the owning module or over the whole tree
     * @param module the owning module; {@code null} for a whole-tree command
     * @param verb   the canonical build verb's wire name, or a domain verb id
     * @param kind   whether the verb is a build verb or a domain verb
     * @since 0.1
     */
    @Builder
    public record Command(String domain, Scope scope, @Nullable String module, String verb, Kind kind) {

        /**
         * @throws NullPointerException     if the domain, the scope, the verb or the kind is {@code null}
         * @throws IllegalArgumentException if the domain or the verb is blank, or a module-scoped command names no module
         */
        public Command {
            if (Objects.requireNonNull(domain, "domain").isBlank()) {
                throw new IllegalArgumentException("A derived command names its build-map domain");
            }
            Objects.requireNonNull(scope, "scope");
            if (Objects.requireNonNull(verb, "verb").isBlank()) {
                throw new IllegalArgumentException("A derived command names its verb");
            }
            Objects.requireNonNull(kind, "kind");
            if (scope == Scope.MODULE && module == null) {
                throw new IllegalArgumentException("A module-scoped command names its module");
            }
        }
    }

    /**
     * @throws NullPointerException if a member or a command is {@code null}
     */
    public VerificationPlan {
        commands = List.copyOf(Objects.requireNonNull(commands, "commands"));
        unverified = List.copyOf(Objects.requireNonNull(unverified, "unverified"));
    }

    /**
     * @return the canonical build verbs the plan derives; a domain verb is never counted, even when its id coincides with
     *         a canonical verb's name
     */
    public Set<CanonicalBuildVerb> buildCommands() {
        var verbs = EnumSet.noneOf(CanonicalBuildVerb.class);
        for (var command : commands) {
            if (command.kind() == Kind.BUILD) {
                CanonicalBuildVerb.fromWire(command.verb()).ifPresent(verbs::add);
            }
        }
        return Collections.unmodifiableSet(verbs);
    }
}
