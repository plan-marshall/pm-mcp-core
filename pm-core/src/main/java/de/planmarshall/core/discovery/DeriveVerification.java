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

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.architecture.PathAttributionMerge;
import de.planmarshall.core.domain.CanonicalBuildVerb;

/**
 * {@code derive-verification}: the canonical command set of a list of worktree paths (Domain Extensions § Canonical
 * Command Resolution Rules).
 * <p>
 * Each path is claimed by the build map's route precedence; the claiming entry's build class decides the command set: a
 * {@code compile} path resolves {@code compile} on the owning module, a {@code module-tests} path {@code test-compile} and
 * {@code module-tests}, a {@code verify} path {@code verify}, and a {@code none} path requires zero build jobs and routes
 * only to the validating verbs of its domain. A Maven Failsafe path routes to {@code verify} through its own entry's build
 * class, so neither this class nor Axis B holds a Failsafe rule. A path no route claims, and a {@code none} path whose
 * domain declares no validating verb, is returned unverified, never as passed.
 * <p>
 * A build system whose discovery job could not run widens its paths to the whole tree: the caller names it in {@code
 * widenedDomains} and every command of a route filed under that domain is scoped {@link
 * VerificationPlan.Scope#WHOLE_TREE}. A path with no owning module widens the same way, because a module-scoped command
 * without a module would run nowhere.
 * <p>
 * An absent or invalid build map refuses: the caller passes the reader's {@link BuildMapReader.Reading} and receives the
 * reader's own {@link BuildMapRefusal} rather than an empty verification set. The command list is over the union of the
 * paths (a path that occurs twice derives one command) and an empty list is no error. The {@code unverified} list holds
 * the normalized spelling of each path that derives no verification, so {@code ./x} and {@code x} yield one entry; a
 * path that leaves the repository (a {@code ..} segment or an absolute spelling) is returned there, never verified.
 *
 * @since 0.1
 */
@UtilityClass
public final class DeriveVerification {

    /**
     * The order of the derived commands: domain, scope (whole tree before module), module (nulls first), verb
     * (alphabetical: compile, module-tests, test-compile, verify), kind.
     */
    static final Comparator<VerificationPlan.Command> COMMAND_ORDER = Comparator
            .comparing(VerificationPlan.Command::domain)
            .thenComparingInt(command -> command.scope() == VerificationPlan.Scope.WHOLE_TREE ? 0 : 1)
            .thenComparing(VerificationPlan.Command::module, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(VerificationPlan.Command::verb)
            .thenComparing(VerificationPlan.Command::kind);

    /**
     * The outcome of a derivation: the plan, or the build-map refusal that stops it.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Outcome.Derived, Outcome.Refused {

        /**
         * The plan a well-formed build map derives.
         *
         * @param plan the plan
         * @since 0.1
         */
        record Derived(VerificationPlan plan) implements Outcome {

            /**
             * @throws NullPointerException if the plan is {@code null}
             */
            public Derived {
                Objects.requireNonNull(plan, "plan");
            }
        }

        /**
         * The refusal of a build map that is absent or breaks its schema.
         *
         * @param refusal the reader's refusal
         * @since 0.1
         */
        record Refused(BuildMapRefusal refusal) implements Outcome {

            /**
             * @throws NullPointerException if the refusal is {@code null}
             */
            public Refused {
                Objects.requireNonNull(refusal, "refusal");
            }
        }
    }

    /**
     * Derives the verification of a list of worktree paths.
     *
     * @param reading         the build-map read; a refusal is returned as the outcome's refusal
     * @param owningModule    the owning-module lookup
     * @param paths           the paths a task declares and its {@code target_files}, as one list
     * @param widenedDomains  the build-map domains whose discovery job could not run
     * @param validatingVerbs the validating verbs per build-map domain, empty for a domain without one
     * @return the plan, or the build-map refusal
     * @throws NullPointerException     if the reading, the owning module, the paths, the widened domains, the
     *                                  validating-verb map, a path element, a domain key or a verb is {@code null}
     * @throws IllegalArgumentException if a domain key of the validating-verb map or one of its verbs is blank
     */
    public static Outcome derive(BuildMapReader.Reading reading, OwningModule owningModule, List<String> paths,
            Set<String> widenedDomains, Map<String, List<String>> validatingVerbs) {
        Objects.requireNonNull(reading, "reading");
        Objects.requireNonNull(owningModule, "owningModule");
        Objects.requireNonNull(paths, "paths");
        Objects.requireNonNull(widenedDomains, "widenedDomains");
        Objects.requireNonNull(validatingVerbs, "validatingVerbs");
        validate(paths, validatingVerbs);
        return switch (reading) {
            case BuildMapReader.Reading.Read(var map) -> new Outcome.Derived(
                    planOf(map, owningModule, paths, widenedDomains, validatingVerbs));
            case BuildMapReader.Reading.Refused(var refusal) -> new Outcome.Refused(refusal);
        };
    }

    private static void validate(List<String> paths, Map<String, List<String>> validatingVerbs) {
        for (var path : paths) {
            Objects.requireNonNull(path, "path");
        }
        for (var entry : validatingVerbs.entrySet()) {
            var domain = Objects.requireNonNull(entry.getKey(), "domain");
            if (domain.isBlank()) {
                throw new IllegalArgumentException("A validating-verb domain key is blank");
            }
            var verbs = Objects.requireNonNull(entry.getValue(), "validating verbs of " + domain);
            for (var verb : verbs) {
                if (Objects.requireNonNull(verb, "verb of " + domain).isBlank()) {
                    throw new IllegalArgumentException("A validating verb of '" + domain + "' is blank");
                }
            }
        }
    }

    private static VerificationPlan planOf(BuildMap map, OwningModule owningModule, List<String> paths,
            Set<String> widenedDomains, Map<String, List<String>> validatingVerbs) {
        var precedence = new RoutePrecedence(map);
        var commands = new HashSet<VerificationPlan.Command>();
        var unverified = new TreeSet<String>();
        for (var path : paths) {
            derivePath(path, precedence, owningModule, widenedDomains, validatingVerbs, commands, unverified);
        }
        return new VerificationPlan(ordered(commands), List.copyOf(unverified));
    }

    /**
     * Orders the derived commands by {@link #COMMAND_ORDER}; package-private so a test can hand it a list whose
     * iteration order is fixed by construction and prove the sort does not rely on a hash set's order.
     *
     * @param commands the derived commands in any iteration order
     * @return the commands in the documented order
     */
    static List<VerificationPlan.Command> ordered(Collection<VerificationPlan.Command> commands) {
        Objects.requireNonNull(commands, "commands");
        return commands.stream().sorted(COMMAND_ORDER).toList();
    }

    private static void derivePath(String path, RoutePrecedence precedence, OwningModule owningModule,
            Set<String> widenedDomains, Map<String, List<String>> validatingVerbs,
            Set<VerificationPlan.Command> commands, Set<String> unverified) {
        // The claim and the owner are looked up in the one spelling the library normalizes, so ./x and x derive alike.
        var normalized = PathAttributionMerge.normalizeSpelling(Objects.requireNonNull(path, "path"));
        if (!PathAttributionMerge.isRepositoryRelative(normalized)) {
            unverified.add(normalized);
            return;
        }
        var claim = precedence.classify(normalized);
        if (claim.isEmpty()) {
            unverified.add(normalized);
            return;
        }
        var domain = claim.get().domain();
        var entry = claim.get().entry();
        var scopeOfClaim = scopeOf(domain, widenedDomains);
        @Nullable String module = scopeOfClaim == VerificationPlan.Scope.MODULE
                ? owningModule.owner(normalized).orElse(null) : null;
        var scope = scopeOfClaim;
        if (scope == VerificationPlan.Scope.MODULE && module == null) {
            scope = VerificationPlan.Scope.WHOLE_TREE;
        }
        switch (entry.buildClass()) {
            case COMPILE -> commands.add(buildCommand(domain, scope, module, CanonicalBuildVerb.COMPILE));
            case MODULE_TESTS -> {
                commands.add(buildCommand(domain, scope, module, CanonicalBuildVerb.TEST_COMPILE));
                commands.add(buildCommand(domain, scope, module, CanonicalBuildVerb.MODULE_TESTS));
            }
            case VERIFY -> commands.add(buildCommand(domain, scope, module, CanonicalBuildVerb.VERIFY));
            case NONE -> routeToDomainVerbs(normalized, domain, validatingVerbs, commands, unverified);
        }
    }

    private static VerificationPlan.Scope scopeOf(String domain, Set<String> widenedDomains) {
        return widenedDomains.contains(domain) ? VerificationPlan.Scope.WHOLE_TREE : VerificationPlan.Scope.MODULE;
    }

    private static VerificationPlan.Command buildCommand(String domain, VerificationPlan.Scope scope,
            @Nullable String module, CanonicalBuildVerb verb) {
        return new VerificationPlan.Command(domain, scope, module, verb.wire(), VerificationPlan.Kind.BUILD);
    }

    private static void routeToDomainVerbs(String path, String domain,
            Map<String, List<String>> validatingVerbs, Set<VerificationPlan.Command> commands,
            Set<String> unverified) {
        var verbs = validatingVerbs.getOrDefault(domain, List.of());
        if (verbs.isEmpty()) {
            unverified.add(path);
            return;
        }
        // A domain verb validates the repository rather than a module, so it is always a whole-tree command.
        verbs.forEach(verb -> commands.add(new VerificationPlan.Command(domain,
                VerificationPlan.Scope.WHOLE_TREE, null, verb, VerificationPlan.Kind.DOMAIN)));
    }
}
