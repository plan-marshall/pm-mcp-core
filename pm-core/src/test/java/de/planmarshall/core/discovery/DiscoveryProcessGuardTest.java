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

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The in-process discovery crawl issues no child process of its own (Domain Extensions § In-Process Crawl vs. Lazy
 * Discovery Jobs; PM-WATCH-EXT-6). The two git facts the crawl needs, the repository's common directory and the
 * git-ignored untracked paths, are the caller's seams. The rule fails when a class of
 * {@code de.planmarshall.core.discovery} depends on {@link ProcessBuilder}, {@link Process} or {@link ProcessHandle}.
 */
@DisplayName("Discovery crawl process guard")
class DiscoveryProcessGuardTest {

    private static final Set<String> PROCESS_TYPES = Set.of(ProcessBuilder.class.getName(), Process.class.getName(),
            ProcessHandle.class.getName());

    private static final ArchCondition<JavaClass> NO_CHILD_PROCESS =
            new ArchCondition<>("spawn no child process") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    javaClass.getDirectDependenciesFromSelf().stream()
                            .filter(dependency -> PROCESS_TYPES.contains(
                                    dependency.getTargetClass().getBaseComponentType().getName()))
                            .forEach(dependency -> events.add(
                                    SimpleConditionEvent.violated(dependency, dependency.getDescription())));
                }
            };

    @Test
    @DisplayName("no discovery class depends on a process type")
    void noProcessType() {
        var imported = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("de.planmarshall.core.discovery");

        assertTrue(imported.contain(ModuleDiscovery.class), "The import contains the crawl class");
        classes().that().resideInAPackage("de.planmarshall.core.discovery..")
                .should(NO_CHILD_PROCESS)
                .check(imported);
    }
}
