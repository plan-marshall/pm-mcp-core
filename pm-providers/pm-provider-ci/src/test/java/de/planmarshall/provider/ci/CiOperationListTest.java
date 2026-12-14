/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The guard of the closed list of the contract's operations: the table of the developer guide and the {@code ci.}
 * operation names of the specification are read against each other, so the list cannot fall behind the specification
 * and the specification cannot gain an operation that is in none of the three classes.
 * <p>
 * The specification is read at {@code ../../doc/specification} relative to the module, the working directory of a
 * surefire run (settled at the grilling of 2026-12-11; the placement is {@code pm-provider-ci}'s, never
 * {@code pm-core}'s). The operation grammar carries a negative lookbehind for a word character and a hyphen before
 * {@code ci.}, so the suffix of a state name such as {@code remediation-ci.rerun} is no operation.
 * <p>
 * A row whose operation the specification spells as {@code ci.<name>} needs no further evidence. A row the
 * specification names only in prose carries that act as a file-and-line citation instead ({@code ci.pr-close} and
 * {@code ci.cancel-run} at the head of this plan, {@code ci.pr-view} before it); such a list-only name is accepted
 * exactly when its citation is present.
 */
@DisplayName("The closed list of the CI operations")
class CiOperationListTest {

    /** The specification of the engine, relative to the module (the working directory of a surefire run). */
    private static final Path SPECIFICATION = Path.of("../../doc/specification");

    /** The developer guide whose table is the permanent home of the closed list. */
    private static final Path GUIDE = Path.of("doc/developer/provider-ci.adoc");

    /** The specification parts of deliverable 1(a): every one names an operation at the act or cites one in prose. */
    private static final List<String> SPECIFICATION_FILES = List.of(
            "state-catalogue/04-plan-finalize-terminal.adoc",
            "state-catalogue/05-git-commit-and-push.adoc",
            "state-catalogue/07-plan-finalize-merge-post-run.adoc",
            "state-catalogue/08-remediation-units.adoc",
            "workflow-dsl/06-reusable-sub-workflows.adoc",
            "workflow-dsl/08-remediation-units.adoc",
            "phase-workflows/06-finalize-re-entry-and-merge.adoc",
            "credentials-and-enrolment/01-provider-credentials.adoc");

    /**
     * The operation grammar: {@code ci.} not preceded by a word character or a hyphen, so the suffix of a state name
     * is no operation.
     */
    private static final Pattern OPERATION = Pattern.compile("(?<![-\\w])ci\\.([a-z][a-z0-9-]*)");

    /** One row's operation cell: the line of a table row that names an operation. */
    private static final Pattern ROW = Pattern.compile("\\|`ci\\.([a-z][a-z0-9-]*)`");

    /** The citation of a list-only name: a specification file with the line of the prose act. */
    private static final Pattern CITATION = Pattern.compile("\\.adoc:\\d+");

    /** The three classes of the list. */
    private static final Set<String> CLASSES = Set.of("shipped", "built", "excluded");

    /**
     * The four granted reads of the cross-repository section, moved from {@code excluded} to {@code built} by
     * PLAN-PV-07 (contract: the operation names of the specification).
     */
    private static final List<String> GRANTED_READS = List.of("org-repos", "code-search", "repo-file", "labels");

    /** The operation row of the table is four cells, one per line; the class follows the operation. */
    private static final int CLASS_OFFSET = 1;

    /** The specification citation is the row's fourth cell. */
    private static final int CITATION_OFFSET = 3;

    /**
     * One row of the closed list.
     *
     * @param operation     the operation name without its {@code ci.} prefix, as the row spells it
     * @param javaClass     the row's class: {@code shipped}, {@code built} or {@code excluded}
     * @param specification the row's specification cell, which a list-only name cites
     */
    record ListedOperation(String operation, String javaClass, String specification) {
    }

    @Test
    @DisplayName("every ci. operation the specification names is a row of the list")
    void everySpecificationOperationIsListed() {
        var operations = operationsOf(specification());
        var listed = listedOperations(read(GUIDE));

        assertFalse(operations.isEmpty(), "the specification names operations to read");
        assertEquals(List.of(), missingFromList(operations, listed), "every named operation is a listed row");
    }

    @Test
    @DisplayName("every row is one of the three classes and names a spelling or a citation")
    void everyRowIsClassedAndCited() {
        var operations = operationsOf(specification());
        var listed = listedOperations(read(GUIDE));

        assertEquals(List.of(), foreignClassesOf(listed), "every row names one of three classes");
        assertEquals(List.of(), notInSpecification(listed, operations), "a row is spelled or cited");
    }

    /**
     * @param listed the rows of the list
     * @return the operation names of the rows whose class is none of the three
     */
    static List<String> foreignClassesOf(List<ListedOperation> listed) {
        return listed.stream()
                .filter(row -> !CLASSES.contains(row.javaClass()))
                .map(ListedOperation::operation)
                .sorted()
                .toList();
    }

    /**
     * @param specificationOperations the operations the specification spells
     * @param listed                   the rows of the list
     * @return the names the specification spells that no row carries
     */
    static List<String> missingFromList(Set<String> specificationOperations, List<ListedOperation> listed) {
        return specificationOperations.stream()
                .filter(operation -> listed.stream().noneMatch(row -> row.operation().equals(operation)))
                .sorted()
                .toList();
    }

    /**
     * @param listed                   the rows of the list
     * @param specificationOperations the operations the specification spells
     * @return the rows whose name the specification does not spell and whose citation is absent
     */
    static List<String> notInSpecification(List<ListedOperation> listed, Set<String> specificationOperations) {
        return listed.stream()
                .filter(row -> !specificationOperations.contains(row.operation()))
                .filter(row -> !CITATION.matcher(row.specification()).find())
                .map(ListedOperation::operation)
                .sorted()
                .toList();
    }

    /**
     * @param text a text that may name operations
     * @return the operation names it spells, without the {@code ci.} prefix; the suffix of a state name is no match
     */
    static Set<String> operationsOf(String text) {
        var operations = new TreeSet<String>();
        var matcher = OPERATION.matcher(text);
        while (matcher.find()) {
            operations.add(matcher.group(1));
        }
        return operations;
    }

    /**
     * @param guide the developer guide
     * @return one entry per operation row of its table, in the table's order
     */
    static List<ListedOperation> listedOperations(String guide) {
        var lines = guide.lines().toList();
        var listed = new ArrayList<ListedOperation>();
        for (var index = 0; index < lines.size(); index++) {
            var matcher = ROW.matcher(lines.get(index).strip());
            if (!matcher.matches()) {
                continue;
            }
            listed.add(new ListedOperation(matcher.group(1), cell(lines, index + CLASS_OFFSET),
                    cell(lines, index + CITATION_OFFSET)));
        }
        return List.copyOf(listed);
    }

    private static String cell(List<String> lines, int index) {
        if (index >= lines.size()) {
            return fail("a listed operation carries its class and citation");
        }
        var line = lines.get(index).strip();
        return line.startsWith("|") ? line.substring(1).strip()
                : fail("a listed operation's row has four cells, one per line");
    }

    private static String specification() {
        var text = new StringBuilder();
        SPECIFICATION_FILES.forEach(file -> text.append(read(SPECIFICATION.resolve(file))).append('\n'));
        return text.toString();
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException("the guarded file cannot be read: " + path, e);
        }
    }

    @Test
    @DisplayName("the four granted reads are rows of the built class")
    void grantedReadsAreBuilt() {
        var listed = listedOperations(read(GUIDE));

        assertEquals(List.of(), notBuilt(listed, GRANTED_READS), "the four granted reads are built rows");
    }

    /**
     * @param listed     the rows of the list
     * @param operations the operation names a test requires to be built
     * @return the names no built row carries
     */
    static List<String> notBuilt(List<ListedOperation> listed, List<String> operations) {
        return operations.stream()
                .filter(operation -> listed.stream().noneMatch(row -> row.operation().equals(operation)
                        && "built".equals(row.javaClass())))
                .toList();
    }

    /** The negative controls of the guard, over texts the test writes itself. */
    @Nested
    @DisplayName("negative controls")
    class NegativeControls {

        /** One listed row, in the layout the guide's table uses (one cell per line). */
        private String row(String operation, String javaClass, String specification) {
            return "|`ci.%s`%n|%s%n|an owner%n|%s%n".formatted(operation, javaClass, specification);
        }

        @Test
        @DisplayName("a specification name in no class is reported")
        void specificationNameInNoClassFails() {
            var listed = listedOperations(row("known", "shipped", "state-catalogue/04.adoc:1"));

            assertEquals(List.of("ghost-op"), missingFromList(Set.of("known", "ghost-op"), listed),
                    "a name in no class is reported missing");
        }

        @Test
        @DisplayName("a list-only name without a citation is reported")
        void listOnlyNameWithoutCitationFails() {
            var listed = listedOperations(row("list-only", "built", "the prose act, no line"));

            assertEquals(List.of("list-only"), notInSpecification(listed, Set.of()),
                    "an uncited list-only name is reported");
        }

        @Test
        @DisplayName("a list-only name with a citation is accepted")
        void listOnlyNameWithCitationIsAccepted() {
            var listed = listedOperations(row("list-only", "built", "state-catalogue/04.adoc:339"));

            assertEquals(List.of(), notInSpecification(listed, Set.of()), "a cited list-only name is accepted");
        }

        @Test
        @DisplayName("a class outside the three is reported")
        void foreignClassIsReported() {
            var listed = listedOperations(row("known", "remaining", "state-catalogue/04.adoc:1"));

            assertEquals(List.of("known"), foreignClassesOf(listed),
                    "a class outside the three is reported by name");
        }

        @Test
        @DisplayName("the suffix of a state name is no operation")
        void stateNameSuffixIsNoOperation() {
            assertEquals(Set.of("pr-observe"),
                    operationsOf("remediation-ci.rerun -> remediation-ci.decide, then `ci.pr-observe`"),
                    "only a standalone operation name is read");
        }

        @Test
        @DisplayName("a granted read classed excluded is reported")
        void excludedGrantedReadIsReported() {
            var listed = listedOperations(row("org-repos", "excluded", "state-catalogue/04.adoc:1"));

            assertEquals(List.of("org-repos", "code-search", "repo-file", "labels"),
                    notBuilt(listed, GRANTED_READS), "a granted read out of the built class is reported");
        }
    }
}
