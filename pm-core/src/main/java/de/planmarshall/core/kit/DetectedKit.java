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
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import lombok.Builder;

/**
 * The detected kit facts of a project (PM-SKILL-6, Ecosystems First): what its modules' build systems and its files
 * show, within the machine's ecosystems.
 * <p>
 * {@code general} is always present. An ecosystem of a module that the machine does not hold is not in the union, and
 * neither is a technology of such an ecosystem; the module is named in {@link #unlisted()} with that ecosystem, so that
 * the project's onboarding can offer the choice and nothing is decided silently. {@code docs} is the exception: the
 * machine's onboarding proposes it, so an onboarded machine without it is one whose operator switched it off, and a
 * documentation module is not named. The value cannot tell that machine from one that never recorded its ecosystems; a
 * caller asks for the kit of a project on an onboarded machine. A technology the vocabulary no longer holds has no
 * ecosystem to be placed in and is left out.
 * <p>
 * A file brings the technology it is attributed to and that technology's ecosystem, so a project with a build
 * descriptor and a {@code README.md} is of {@code docs} as well, although no module of it is. The module record is not
 * changed by a file: it keeps the ecosystems of its build systems. A file of an ecosystem the machine does not hold
 * brings nothing and is not named, because {@link #unlisted()} names modules.
 *
 * @param ecosystems   the ecosystems of the project within the machine's, {@code general} among them
 * @param technologies the technologies detected on the project's modules and shown by its files, of those ecosystems
 * @param unlisted     the modules of an ecosystem the machine does not hold, ordered by module id and ecosystem
 * @param fileEvidence per technology a file shows, the first such file in the order the files were given
 * @since 0.1
 */
@Builder
public record DetectedKit(Set<String> ecosystems, Set<String> technologies, List<UnlistedModule> unlisted,
Map<String, String> fileEvidence) {

    /** The ecosystem the machine's onboarding proposes, so that an onboarded machine without it has switched it off. */
    private static final String DOCS = "docs";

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
        fileEvidence = Collections.unmodifiableMap(
                new TreeMap<>(Objects.requireNonNull(fileEvidence, "fileEvidence")));
    }

    /** @return the value of a project without modules and files: {@code general} and nothing else */
    public static DetectedKit empty() {
        return new DetectedKit(Set.of(KitVocabulary.GENERAL), Set.of(), List.of(), Map.of());
    }

    /**
     * @param modules           the kit facts of the project's modules; a technology named by an alias is answered by its
     *                          label
     * @param files             the paths of the project's files relative to the project root, those of the crawl's
     *                          answer ({@link de.planmarshall.core.discovery.DiscoveryOutcome.Discovered#files()})
     * @param machineEcosystems the ecosystems the operator chose for the machine; {@code general} is added
     * @param attributor        the attribution of a file to its technology, with the vocabulary that places a
     *                          technology in its ecosystem; its path claims are relative to the project root as well
     * @return the detected kit facts of the project
     */
    public static DetectedKit of(Collection<ModuleKit> modules, Collection<String> files,
            Set<String> machineEcosystems, FileAttributor attributor) {
        Objects.requireNonNull(modules, "modules");
        Objects.requireNonNull(files, "files");
        var vocabulary = Objects.requireNonNull(attributor, "attributor").vocabulary();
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
                } else if (!DOCS.equals(ecosystem)) {
                    unlisted.add(new UnlistedModule(module.moduleId(), ecosystem));
                }
            }
            module.technologies().keySet().stream().sorted()
                    .flatMap(name -> vocabulary.technology(name).stream())
                    .filter(technology -> chosen.contains(technology.ecosystem()))
                    .map(KitTechnology::name)
                    .forEach(technologies::add);
        }
        var fileEvidence = new TreeMap<String, String>();
        for (var file : files) {
            var attribution = attributor.attribute(file);
            attribution.ecosystemValue().filter(chosen::contains).ifPresent(ecosystem -> {
                var technology = attribution.technologyValue().orElseThrow();
                ecosystems.add(ecosystem);
                technologies.add(technology);
                fileEvidence.putIfAbsent(technology, file);
            });
        }
        unlisted.sort(Comparator.comparing(UnlistedModule::moduleId).thenComparing(UnlistedModule::ecosystem));
        return new DetectedKit(ecosystems, technologies, unlisted, fileEvidence);
    }
}
