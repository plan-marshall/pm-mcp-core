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
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The conformance guard of the contract: every method of {@link CiProvider} has a row of the guide's operation table,
 * and every row classed {@code shipped} or {@code built} names a method that exists. The table is the permanent home of
 * the closed list, so the interface and the table cannot fall apart (PLAN-PV-04 deliverable 5).
 * <p>
 * The guide is read at {@code doc/developer/provider-ci.adoc}, relative to the module (the working directory of a
 * surefire run). The negative controls run the same helpers over synthetic rows, so the guard is proven to fail on the
 * two directions it reports.
 */
@DisplayName("The CiProvider conformance")
class CiOperationConformanceTest {

    /** The developer guide whose table is the permanent home of the closed list. */
    private static final Path GUIDE = Path.of("doc/developer/provider-ci.adoc");

    /** One operation row's operation line. */
    private static final Pattern ROW = Pattern.compile("\\|`ci\\.([a-z][a-z0-9-]*)`");

    /** A method of {@code CiProvider} named by a row's Owner cell. */
    private static final Pattern METHOD = Pattern.compile("CiProvider#([A-Za-z][A-Za-z0-9]*)\\s*\\(");

    /** The classes whose rows must name an existing method. */
    private static final Set<String> METHOD_ROWS = Set.of("shipped", "built");

    /**
     * The four granted reads of the cross-repository section, moved from {@code excluded} to {@code built} by
     * PLAN-PV-07 (contract: the operation names of the specification).
     */
    private static final List<String> GRANTED_READS = List.of("org-repos", "code-search", "repo-file", "labels");

    /** One row of the table: its operation, its class and its Owner cell. */
    record Row(String operation, String javaClass, String owner) {
    }

    @Test
    @DisplayName("every method of CiProvider is named by a row")
    void everyMethodIsNamed() {
        var rows = rows(read(GUIDE));

        assertEquals(List.of(), unnamedMethods(rows, declaredMethods()), "every method is named by a row");
    }

    @Test
    @DisplayName("every shipped or built row names a method that exists")
    void everyRowNamesAnExistingMethod() {
        var rows = rows(read(GUIDE));

        assertEquals(List.of(), missingMethods(rows, declaredMethods()), "every row names an existing method");
    }

    /**
     * @param rows     the rows of the table
     * @param declared the method names of {@link CiProvider}
     * @return the methods no row names, sorted
     */
    static List<String> unnamedMethods(List<Row> rows, Set<String> declared) {
        Set<String> named = new TreeSet<>();
        rows.forEach(row -> named.addAll(methodsOf(row.owner())));
        return declared.stream().filter(method -> !named.contains(method)).sorted().toList();
    }

    @Test
    @DisplayName("the four granted reads are built rows naming their methods")
    void grantedReadsAreBuiltAndNamed() {
        var rows = rows(read(GUIDE));

        assertEquals(List.of(), notBuiltOrUnnamed(rows, GRANTED_READS, declaredMethods()),
                "the four granted reads name their methods");
    }

    /**
     * @param rows       the rows of the table
     * @param operations the operation names a test requires to be built and named
     * @param declared   the method names of {@link CiProvider}
     * @return the operations with no built row, or whose built row names no existing method
     */
    static List<String> notBuiltOrUnnamed(List<Row> rows, List<String> operations, Set<String> declared) {
        return operations.stream()
                .filter(operation -> rows.stream()
                        .filter(row -> row.operation().equals(operation) && METHOD_ROWS.contains(row.javaClass()))
                        .noneMatch(row -> !methodsOf(row.owner()).isEmpty()
                                && methodsOf(row.owner()).stream().allMatch(declared::contains)))
                .toList();
    }

    /**
     * @param rows     the rows of the table
     * @param declared the method names of {@link CiProvider}
     * @return the rows whose class demands a method and whose Owner cell names none that exists, sorted
     */
    static List<String> missingMethods(List<Row> rows, Set<String> declared) {
        var missing = new TreeSet<String>();
        for (Row row : rows) {
            if (!METHOD_ROWS.contains(row.javaClass())) {
                continue;
            }
            Set<String> named = methodsOf(row.owner());
            if (named.isEmpty()) {
                missing.add(row.operation());
                continue;
            }
            named.stream().filter(method -> !declared.contains(method)).forEach(_ -> missing.add(row.operation()));
        }
        return List.copyOf(missing);
    }

    /**
     * @param owner a row's Owner cell
     * @return the method names it names as {@code CiProvider#method(...)}
     */
    static Set<String> methodsOf(String owner) {
        var methods = new LinkedHashSet<String>();
        Matcher matcher = METHOD.matcher(owner);
        while (matcher.find()) {
            methods.add(matcher.group(1));
        }
        return methods;
    }

    /**
     * @param guide the guide's text
     * @return one row per operation line of its table
     */
    static List<Row> rows(String guide) {
        var lines = guide.lines().toList();
        var rows = new ArrayList<Row>();
        for (var index = 0; index < lines.size(); index++) {
            var matcher = ROW.matcher(lines.get(index).strip());
            if (!matcher.matches()) {
                continue;
            }
            rows.add(new Row(matcher.group(1), cell(lines, index + 1), cell(lines, index + 2)));
        }
        return List.copyOf(rows);
    }

    private static String cell(List<String> lines, int index) {
        if (index >= lines.size()) {
            return fail("a listed operation carries its class and owner");
        }
        var line = lines.get(index).strip();
        return line.startsWith("|") ? line.substring(1).strip() : fail("a listed operation's row has its cells");
    }

    private static Set<String> declaredMethods() {
        Set<String> names = new TreeSet<>();
        Arrays.stream(CiProvider.class.getDeclaredMethods())
                .filter(method -> !method.isSynthetic())
                .map(java.lang.reflect.Method::getName)
                .filter(name -> !"id".equals(name))
                .forEach(names::add);
        return names;
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException("the guarded file cannot be read: " + path, e);
        }
    }

    /** The negative controls of the guard, over rows the test writes itself. */
    @Nested
    @DisplayName("negative controls")
    class NegativeControls {

        private String row(String operation, String javaClass, String owner) {
            return "|`ci.%s`%n|%s%n|%s%n|a specification%n".formatted(operation, javaClass, owner);
        }

        @Test
        @DisplayName("a row naming a method the contract lacks is reported")
        void rowNamingMissingMethodIsReported() {
            var rows = rows(row("ghost-op", "built", "`CiProvider#ghostOperation()`"));

            assertFalse(missingMethods(rows, Set.of("checks")).isEmpty(), "a missing method is reported");
        }

        @Test
        @DisplayName("a method no row names is reported")
        void unnamedMethodIsReported() {
            var rows = rows(row("known", "shipped", "`CiProvider#known()`"));

            assertEquals(List.of("orphan"), unnamedMethods(rows, Set.of("known", "orphan")),
                    "an unnamed method is reported");
        }

        @Test
        @DisplayName("a row without a method is reported")
        void rowWithoutMethodIsReported() {
            var rows = rows(row("ghost-op", "built", "PLAN-PV-99, this package"));

            assertEquals(List.of("ghost-op"), missingMethods(rows, Set.of("checks")),
                    "a built row names a method");
        }

        @Test
        @DisplayName("a granted read classed excluded is reported")
        void excludedGrantedReadIsReported() {
            var rows = rows(row("org-repos", "excluded", "`CiProvider#orgRepos(GrantedTarget)`"));

            assertEquals(List.of("org-repos"), notBuiltOrUnnamed(rows, List.of("org-repos"), Set.of("orgRepos")),
                    "a granted read out of the built class is reported");
        }
    }
}
