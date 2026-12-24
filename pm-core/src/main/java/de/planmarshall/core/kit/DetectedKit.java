/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The detected kit facts of a project (PM-SKILL-6, Ecosystems First): the union of its modules' ecosystems and
 * technologies within the machine's ecosystems.
 * <p>
 * {@code general} is always present. An ecosystem of a module that the machine does not hold is not in the union, and
 * neither is a technology of such an ecosystem; the module is named in {@link #unlisted()} with that ecosystem, so that
 * the project's onboarding can offer the choice and nothing is decided silently. A technology the vocabulary no longer
 * holds has no ecosystem to be placed in and is left out.
 *
 * @param ecosystems   the ecosystems of the project within the machine's, {@code general} among them
 * @param technologies the technologies detected on the project's modules, of those ecosystems
 * @param unlisted     the modules of an ecosystem the machine does not hold, ordered by module id and ecosystem
 * @since 0.1
 */
public record DetectedKit(Set<String> ecosystems, Set<String> technologies, List<UnlistedModule> unlisted) {

    /**
     * A module of an ecosystem the machine does not hold.
     *
     * @param moduleId  the module id
     * @param ecosystem the ecosystem the machine lacks
     * @since 0.1
     */
    public record UnlistedModule(String moduleId, String ecosystem) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public UnlistedModule {
            Objects.requireNonNull(moduleId, "moduleId");
            Objects.requireNonNull(ecosystem, "ecosystem");
        }
    }

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public DetectedKit {
        ecosystems = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(ecosystems, "ecosystems")));
        technologies = Collections
                .unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(technologies, "technologies")));
        unlisted = List.copyOf(Objects.requireNonNull(unlisted, "unlisted"));
    }

    /** @return the value of a project without modules: {@code general} and nothing else */
    public static DetectedKit empty() {
        return new DetectedKit(Set.of(KitVocabulary.GENERAL), Set.of(), List.of());
    }

    /**
     * @param modules           the kit facts of the project's modules; a technology named by an alias is answered by its
     *                          label
     * @param machineEcosystems the ecosystems the operator chose for the machine; {@code general} is added
     * @param vocabulary        the vocabulary that places a technology in its ecosystem
     * @return the detected kit facts of the project
     */
    public static DetectedKit of(Collection<ModuleKit> modules, Set<String> machineEcosystems,
            KitVocabulary vocabulary) {
        Objects.requireNonNull(modules, "modules");
        Objects.requireNonNull(vocabulary, "vocabulary");
        var chosen = new LinkedHashSet<>(Objects.requireNonNull(machineEcosystems, "machineEcosystems"));
        chosen.add(KitVocabulary.GENERAL);
        var ecosystems = new LinkedHashSet<String>();
        ecosystems.add(KitVocabulary.GENERAL);
        var technologies = new LinkedHashSet<String>();
        var unlisted = new ArrayList<UnlistedModule>();
        for (var module : modules) {
            for (var ecosystem : module.ecosystems().stream().sorted().toList()) {
                if (chosen.contains(ecosystem)) {
                    ecosystems.add(ecosystem);
                } else {
                    unlisted.add(new UnlistedModule(module.moduleId(), ecosystem));
                }
            }
            module.technologies().keySet().stream().sorted()
                    .flatMap(name -> vocabulary.technology(name).stream())
                    .filter(technology -> chosen.contains(technology.ecosystem()))
                    .map(KitTechnology::name)
                    .forEach(technologies::add);
        }
        unlisted.sort(Comparator.comparing(UnlistedModule::moduleId).thenComparing(UnlistedModule::ecosystem));
        return new DetectedKit(ecosystems, technologies, unlisted);
    }
}
