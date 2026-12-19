/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.EvaluationResult;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.discovery.ArchitectureQueries;

/**
 * Guards that {@link EnrichmentFile} is the one reader of the architecture enrichment file (Domain Extensions §
 * Configuration File Kinds, Architecture enrichment; ADR core-architecture/007): no other class of {@code pm-core}
 * accesses the enrichment directory or schema constants, calls {@code relativePath}, or reads an enrichment except the
 * {@code ArchitectureQueries} that surfaces the typed refusal. The class-level rule replaces the source-text scan; the
 * fixture control proves it fails on a second reader and the main-class control proves it is silent on the sanctioned
 * reader and its one caller.
 */
@DisplayName("The enrichment file has one reader")
class EnrichmentFileReaderArchTest {

    private static final String ROOT_PACKAGE = "de.planmarshall.core";

    private static final String ENRICHMENT_FILE = EnrichmentFile.class.getName();

    private static final String QUERIES = ArchitectureQueries.class.getName();

    private static final ArchCondition<JavaClass> READS_ENRICHMENT_THROUGH_THE_READER =
            new ArchCondition<>("read the enrichment file only through EnrichmentFile") {
                @Override
                public void check(JavaClass javaClass, ConditionEvents events) {
                    if (ENRICHMENT_FILE.equals(javaClass.getName())
                            || javaClass.getName().startsWith(ENRICHMENT_FILE + "$")) {
                        return;
                    }
                    javaClass.getFieldAccessesFromSelf().stream()
                            .filter(access -> ENRICHMENT_FILE.equals(access.getTarget().getOwner().getName()))
                            .filter(access -> "RELATIVE_DIRECTORY".equals(access.getTarget().getName())
                                    || "SCHEMA".equals(access.getTarget().getName()))
                            .forEach(access -> events.add(SimpleConditionEvent.violated(access,
                                    access.getDescription())));
                    javaClass.getMethodCallsFromSelf().stream()
                            .filter(call -> ENRICHMENT_FILE.equals(call.getTarget().getOwner().getName()))
                            .filter(call -> "relativePath".equals(call.getTarget().getName())
                                    || "read".equals(call.getTarget().getName()) && !QUERIES.equals(javaClass.getName()))
                            .forEach(call -> events.add(SimpleConditionEvent.violated(call, call.getDescription())));
                }
            };

    private static JavaClasses mainClasses;

    @BeforeAll
    static void importMainClasses() {
        mainClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(ROOT_PACKAGE);
    }

    private static ArchRule rule() {
        return classes().that().resideInAPackage(ROOT_PACKAGE + "..")
                .should(READS_ENRICHMENT_THROUGH_THE_READER)
                .allowEmptyShould(true);
    }

    private static EvaluationResult evaluate(Class<?>... types) {
        return rule().evaluate(new ClassFileImporter().importClasses(types));
    }

    @Test
    @DisplayName("holds on the main classes of pm-core")
    void holdsOnMainClasses() {
        assertAll("The guard covers the main classes",
                () -> assertTrue(mainClasses.contain(EnrichmentFile.class),
                        "The import contains EnrichmentFile"),
                () -> assertTrue(mainClasses.contain(ArchitectureQueries.class),
                        "The import contains the query that surfaces the refusal"),
                () -> assertFalse(rule().evaluate(mainClasses).hasViolation(),
                        "No other main class reads the enrichment file: "
                                + rule().evaluate(mainClasses).getFailureReport().getDetails()));
    }

    @Test
    @DisplayName("fails on a second class that reads the enrichment file")
    void failsOnASecondReader() {
        var result = evaluate(EnrichmentSecondReaderFixture.class);

        assertAll("The negative control fails the guard",
                () -> assertTrue(result.hasViolation(), "The guard fails on a second reader"),
                () -> assertTrue(result.getFailureReport().getDetails().stream()
                                .anyMatch(detail -> detail.contains("EnrichmentFile")),
                        "The failure report names the reader it reached"));
    }

    @Test
    @DisplayName("is silent on the sanctioned reader and its one query caller")
    void silentOnTheReaderAndQuery() {
        var result = evaluate(EnrichmentFile.class, ArchitectureQueries.class);

        assertFalse(result.hasViolation(), "The reader and its query caller pass the guard");
    }
}
