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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.discovery.ArchitectureQueries;
import de.planmarshall.core.discovery.ImpactClosure;

/**
 * Guards that {@link EnrichmentFile} is the one reader of the architecture enrichment file (Domain Extensions §
 * Configuration File Kinds, Architecture enrichment; ADR core-architecture/007): no other main class of {@code pm-core}
 * accesses the enrichment directory or schema constants, calls {@code relativePath}, or calls or method-references
 * {@code read} or {@code repositoryWideTestModuleOverride} outside the closed caller lists ({@code ArchitectureQueries}
 * for {@code read}, {@code ImpactClosure} for the override). The class-level rule replaces the source-text scan; the
 * fixture controls prove it fails on a second reader and on a direct call or method reference to the override outside
 * the closed list, the staleness check verifies every listed allowed caller still calls its operation (with a negative
 * control), and the main-class control proves it is silent on the sanctioned reader and its two callers. A class that
 * builds the enrichment path from its own literal string is not seen by the guard (the guide states the limit).
 */
@DisplayName("The enrichment file has one reader")
class EnrichmentFileReaderArchTest {

    private static final String ROOT_PACKAGE = "de.planmarshall.core";

    private static final String ENRICHMENT_FILE = EnrichmentFile.class.getName();

    private static final String QUERIES = ArchitectureQueries.class.getName();

    private static final String IMPACT_CLOSURE = ImpactClosure.class.getName();

    /** The closed allowed callers per {@link EnrichmentFile} operation; no caller means only the reader itself. */
    private static final Map<String, Set<String>> ALLOWED_CALLERS = Map.of(
            "read", Set.of(QUERIES),
            "relativePath", Set.of(),
            "repositoryWideTestModuleOverride", Set.of(IMPACT_CLOSURE));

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
                            .filter(call -> ALLOWED_CALLERS.containsKey(call.getTarget().getName()))
                            .filter(call -> !ALLOWED_CALLERS.get(call.getTarget().getName())
                                    .contains(javaClass.getName()))
                            .forEach(call -> events.add(SimpleConditionEvent.violated(call, call.getDescription())));
                    javaClass.getMethodReferencesFromSelf().stream()
                            .filter(reference -> ENRICHMENT_FILE.equals(reference.getTarget().getOwner().getName()))
                            .filter(reference -> ALLOWED_CALLERS.containsKey(reference.getTarget().getName()))
                            .filter(reference -> !ALLOWED_CALLERS.get(reference.getTarget().getName())
                                    .contains(javaClass.getName()))
                            .forEach(reference -> events.add(SimpleConditionEvent.violated(reference,
                                    reference.toString())));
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
        var details = result.getFailureReport().getDetails();

        assertAll("The negative control fails the guard",
                () -> assertTrue(result.hasViolation(), "The guard fails on a second reader"),
                () -> assertTrue(details.stream().anyMatch(detail -> detail.contains("EnrichmentFile.relativePath")),
                        "The failure report names the relativePath call"),
                () -> assertTrue(details.stream().anyMatch(detail -> detail.contains("EnrichmentFile.read")),
                        "The failure report names the read call"),
                () -> assertTrue(details.stream().anyMatch(detail ->
                                detail.contains("EnrichmentFile.RELATIVE_DIRECTORY")),
                        "The failure report names the constants access"));
    }

    @Test
    @DisplayName("fails on a caller of the override outside the closed caller list")
    void failsOnAnOverrideCallerOutsideTheClosedList() {
        var result = evaluate(EnrichmentOverrideCallerFixture.class);

        assertAll("The override caller negative control fails the guard",
                () -> assertTrue(result.hasViolation(), "The override caller is refused"),
                () -> assertTrue(result.getFailureReport().getDetails().stream()
                                .anyMatch(detail -> detail.contains("repositoryWideTestModuleOverride")),
                        "The failure report names the override call"));
    }

    @Test
    @DisplayName("fails on a method reference to the override outside the closed caller list")
    void failsOnAnOverrideMethodReferenceOutsideTheClosedList() {
        var result = evaluate(EnrichmentOverrideReferenceFixture.class);

        assertAll("The override method-reference negative control fails the guard",
                () -> assertTrue(result.hasViolation(), "The override method reference is refused"),
                () -> assertTrue(result.getFailureReport().getDetails().stream()
                                .anyMatch(detail -> detail.contains("repositoryWideTestModuleOverride")),
                        "The failure report names the override reference"));
    }

    @Test
    @DisplayName("is silent on the sanctioned reader and its two callers")
    void silentOnTheReaderAndItsCallers() {
        var result = evaluate(EnrichmentFile.class, ArchitectureQueries.class, ImpactClosure.class);

        assertFalse(result.hasViolation(), "The reader and its two callers pass the guard");
    }

    private static List<String> staleAllowedCallers(Map<String, Set<String>> allowed, JavaClasses classes) {
        var stale = new ArrayList<String>();
        allowed.forEach((operation, callers) -> callers.forEach(callerName -> {
            if (!classes.contain(callerName)) {
                stale.add(callerName + " is absent for " + operation);
                return;
            }
            var caller = classes.get(callerName);
            var called = caller.getMethodCallsFromSelf().stream()
                    .anyMatch(call -> ENRICHMENT_FILE.equals(call.getTarget().getOwner().getName())
                            && operation.equals(call.getTarget().getName()));
            var referenced = caller.getMethodReferencesFromSelf().stream()
                    .anyMatch(reference -> ENRICHMENT_FILE.equals(reference.getTarget().getOwner().getName())
                            && operation.equals(reference.getTarget().getName()));
            if (!called && !referenced) {
                stale.add(callerName + " no longer calls " + operation);
            }
        }));
        return stale;
    }

    @Test
    @DisplayName("every entry in the closed allowed-caller lists still calls its operation")
    void allowedCallerListsCarryNoStaleEntry() {
        var stale = staleAllowedCallers(ALLOWED_CALLERS, mainClasses);

        assertTrue(stale.isEmpty(), "No allowed-caller list entry is stale: " + stale);
    }

    @Test
    @DisplayName("reports a stale allowed-caller entry when a class does not call the operation")
    void detectsAStaleAllowedCallerEntry() {
        var fixtureClasses = new ClassFileImporter().importClasses(EnrichmentFileReaderArchTest.class);
        var staleList = Map.of("read", Set.of(EnrichmentFileReaderArchTest.class.getName()));

        var stale = staleAllowedCallers(staleList, fixtureClasses);

        assertAll("The staleness check catches an unused entry",
                () -> assertFalse(stale.isEmpty(), "The unused allowed-caller entry is reported"),
                () -> assertTrue(stale.getFirst().contains("no longer calls read"),
                        "The report names the unused caller and operation"));
    }
}
