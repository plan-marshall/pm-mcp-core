/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The {@code when} predicates of one Axis-A rule (Domain Extensions § Declarative Domain Descriptor Schema,
 * {@code when}).
 * <p>
 * All predicates that are present must hold (AND within one rule); a disjunction is expressed by a second rule, never
 * by a list value. An empty predicate object matches every module. The semantics are the specification's:
 * {@code packaging_equals} and {@code packaging_not_equals} compare the discovered packaging exactly, and a module
 * without a packaging fact satisfies only the negative form; {@code dependency_contains} is a substring test over the
 * declared dependency coordinates; {@code file_exists} tests a module-relative path; {@code path_matches} matches the
 * module path in the domain-detection glob dialect; and {@code build_system} holds when its value is a member of the
 * module's build systems, the value {@code none} holding for a module with none.
 * <p>
 * {@code file_exists} is answered from the facts handed over and reads no working tree. The stored module record names
 * only the paths the crawl keeps, so the two places that evaluate rules look the asked file up in the module's
 * directory when they evaluate and hand over the facts with what they found: the crawl for the detection rules of the
 * kit, and the architecture queries for the applicability rules of the domains.
 *
 * @param buildSystem          the build-system fact; {@code null} where the rule names none
 * @param packagingEquals      the packaging a module must have; {@code null} where the rule does not ask
 * @param packagingNotEquals   the packaging a module must not have; {@code null} where the rule does not ask
 * @param dependencyContains   a substring of a declared dependency coordinate; {@code null} where the rule does not ask
 * @param pathMatches          the domain-detection glob the module path must match; {@code null} where the rule does not
 *                             ask
 * @param fileExists           the module-relative path that must exist; {@code null} where the rule does not ask
 * @since 0.1
 */
@Builder
public record WhenPredicate(@Nullable String buildSystem, @Nullable String packagingEquals,
@Nullable String packagingNotEquals, @Nullable String dependencyContains, @Nullable String pathMatches,
@Nullable String fileExists) {

    /**
     * @param facts the discovered facts of one module
     * @return whether every present predicate holds, so an empty predicate matches every module
     */
    public boolean matches(DiscoveredModuleFacts facts) {
        return buildSystemHolds(facts)
                && packagingEqualsHolds(facts)
                && packagingNotEqualsHolds(facts)
                && dependencyHolds(facts)
                && pathHolds(facts)
                && fileHolds(facts);
    }

    /** @return whether no predicate is present, so the rule matches every module */
    public boolean isEmpty() {
        return buildSystem == null && packagingEquals == null && packagingNotEquals == null
                && dependencyContains == null && pathMatches == null && fileExists == null;
    }

    /**
     * The evidence of a rule that holds for a module (PM-SKILL-6): the first predicate that is present, in the order of
     * the components, and what it matched. A rule without a predicate gives no evidence, because nothing of the module
     * was matched.
     *
     * @param facts the discovered facts of one module
     * @return the first present predicate and its match; empty where the rule does not hold or names no predicate
     */
    public Optional<TechnologyEvidence> evidence(DiscoveredModuleFacts facts) {
        if (isEmpty() || !matches(facts)) {
            return Optional.empty();
        }
        return Optional.of(firstPresent(facts));
    }

    private TechnologyEvidence firstPresent(DiscoveredModuleFacts facts) {
        if (buildSystem != null) {
            return new TechnologyEvidence(TechnologyEvidence.Kind.BUILD_SYSTEM, buildSystem);
        }
        if (packagingEquals != null) {
            return new TechnologyEvidence(TechnologyEvidence.Kind.PACKAGING, packagingEquals);
        }
        if (packagingNotEquals != null) {
            return new TechnologyEvidence(TechnologyEvidence.Kind.PACKAGING, facts.packagingFact().orElse("none"));
        }
        if (dependencyContains != null) {
            var fragment = dependencyContains;
            return new TechnologyEvidence(TechnologyEvidence.Kind.DEPENDENCY_COORDINATE,
                    facts.declaredDependencies().stream().filter(coordinate -> coordinate.contains(fragment))
                            .findFirst().orElse(fragment));
        }
        if (pathMatches != null) {
            return new TechnologyEvidence(TechnologyEvidence.Kind.MODULE_PATH_GLOB, facts.path());
        }
        return new TechnologyEvidence(TechnologyEvidence.Kind.FILE_EXISTENCE,
                facts.repositoryPath(Objects.requireNonNull(fileExists, "fileExists")));
    }

    private boolean buildSystemHolds(DiscoveredModuleFacts facts) {
        return buildSystem == null || facts.hasBuildSystem(buildSystem);
    }

    private boolean packagingEqualsHolds(DiscoveredModuleFacts facts) {
        return packagingEquals == null || facts.packagingFact().filter(packagingEquals::equals).isPresent();
    }

    private boolean packagingNotEqualsHolds(DiscoveredModuleFacts facts) {
        return packagingNotEquals == null
                || facts.packagingFact().map(packaging -> !packagingNotEquals.equals(packaging)).orElse(true);
    }

    private boolean dependencyHolds(DiscoveredModuleFacts facts) {
        return dependencyContains == null || facts.declaresDependencyContaining(dependencyContains);
    }

    private boolean pathHolds(DiscoveredModuleFacts facts) {
        return pathMatches == null || GlobPattern.detection(pathMatches, facts.path());
    }

    private boolean fileHolds(DiscoveredModuleFacts facts) {
        return fileExists == null || facts.fileExists(fileExists);
    }
}
