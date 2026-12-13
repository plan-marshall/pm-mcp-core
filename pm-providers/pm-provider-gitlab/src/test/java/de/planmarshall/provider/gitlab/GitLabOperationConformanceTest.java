/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.gitlab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;

/**
 * The GitHub adapter's half of the split conformance guard: every row of the guide's operation table that is classed
 * {@code built} has its method on {@link GitLabCiProvider} and a mapping test of its own in
 * {@link GitLabCiProviderTest}, and the adapter answers the closed {@code unsupported} value only for a row that says
 * so (PLAN-PV-04 deliverable 5).
 * <p>
 * The guide is read at {@code ../pm-provider-ci/doc/developer/provider-ci.adoc}, relative to this module (the working
 * directory of a surefire run). A mapping test's recognition rule is the guide's: a test method whose name or
 * {@code @DisplayName}, case-insensitively and with every non-alphanumeric character removed, contains one of the row's
 * Owner-cell method names in the same normalisation. The operations this adapter answers as unsupported are declared
 * below; the guide's Owner cell must say so, and the negative controls prove both directions.
 */
@DisplayName("The GitLabCiProvider conformance")
class GitLabOperationConformanceTest {

    /** The provider guide, relative to this module. */
    private static final Path GUIDE = Path.of("../pm-provider-ci/doc/developer/provider-ci.adoc");

    /** The adapter's name as the guide's {@code unsupported:} marker spells it. */
    private static final String ADAPTER = "gitlab";

    /** The operations this adapter answers as the closed {@code unsupported} value; none today. */
    private static final Set<String> UNSUPPORTED = Set.of();

    /** One operation row: its operation, its class and its Owner cell. */
    record Row(String operation, String javaClass, String owner) {
    }

    @Test
    @DisplayName("every built row has its method on the provider")
    void everyBuiltRowHasItsMethod() {
        var rows = rows(read(GUIDE));

        assertEquals(List.of(), missingOnProvider(rows, providerMethods()),
                "every built row's method exists on the provider");
    }

    @Test
    @DisplayName("every built row has a mapping test of its own")
    void everyBuiltRowHasAMappingTest() {
        var rows = rows(read(GUIDE));

        assertEquals(List.of(), missingMappingTests(rows, testTexts()), "every built row has a mapping test");
    }

    @Test
    @DisplayName("an unsupported answer is declared only for a row that says so")
    void unsupportedOnlyWhereTheTableSaysSo() {
        var rows = rows(read(GUIDE));

        assertEquals(List.of(), unexpectedUnsupported(rows, UNSUPPORTED, ADAPTER),
                "an unsupported answer needs the table's word");
    }

    /**
     * @param rows            the rows
     * @param providerMethods the provider class's method names
     * @return the built rows whose Owner-cell method the provider lacks
     */
    static List<String> missingOnProvider(List<Row> rows, Set<String> providerMethods) {
        var missing = new TreeSet<String>();
        for (Row row : built(rows)) {
            for (String method : methodsOf(row.owner())) {
                if (!providerMethods.contains(method)) {
                    missing.add(row.operation());
                }
            }
        }
        return List.copyOf(missing);
    }

    /**
     * @param rows      the rows
     * @param testTexts the normalised name and display name of every test method of the provider test class
     * @return the built rows whose Owner-cell methods have no mapping test
     */
    static List<String> missingMappingTests(List<Row> rows, List<String> testTexts) {
        var missing = new TreeSet<String>();
        for (Row row : built(rows)) {
            Set<String> methods = methodsOf(row.owner());
            if (methods.isEmpty()) {
                missing.add(row.operation());
                continue;
            }
            for (String method : methods) {
                String token = normalise(method);
                if (testTexts.stream().noneMatch(text -> text.contains(token))) {
                    missing.add(row.operation());
                }
            }
        }
        return List.copyOf(missing);
    }

    /**
     * @param rows     the rows
     * @param declared the operations this adapter answers as unsupported
     * @param adapter  the adapter's guide name
     * @return the declared operations no row marks unsupported for this adapter
     */
    static List<String> unexpectedUnsupported(List<Row> rows, Set<String> declared, String adapter) {
        var unexpected = new TreeSet<String>();
        for (String operation : declared) {
            boolean marked = rows.stream()
                    .filter(row -> row.operation().equals(operation))
                    .anyMatch(row -> unsupportedAdapters(row.owner()).contains(adapter));
            if (!marked) {
                unexpected.add(operation);
            }
        }
        return List.copyOf(unexpected);
    }

    private static List<Row> built(List<Row> rows) {
        return rows.stream().filter(row -> "built".equals(row.javaClass())).toList();
    }

    private static Set<String> methodsOf(String owner) {
        var methods = new LinkedHashSet<String>();
        Matcher matcher = Pattern.compile("CiProvider#([A-Za-z][A-Za-z0-9]*)\\s*\\(").matcher(owner);
        while (matcher.find()) {
            methods.add(matcher.group(1));
        }
        return methods;
    }

    private static Set<String> unsupportedAdapters(String owner) {
        Matcher matcher = Pattern.compile("unsupported:([a-z0-9, ]+)", Pattern.CASE_INSENSITIVE).matcher(owner);
        if (!matcher.find()) {
            return Set.of();
        }
        var adapters = new TreeSet<String>();
        Arrays.stream(matcher.group(1).split(",")).map(String::strip).map(value -> value.toLowerCase(Locale.ROOT))
                .filter(value -> !value.isEmpty()).forEach(adapters::add);
        return adapters;
    }

    private static String normalise(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static Set<String> providerMethods() {
        Set<String> names = new TreeSet<>();
        Arrays.stream(GitLabCiProvider.class.getDeclaredMethods()).filter(method -> !method.isSynthetic())
                .map(Method::getName).forEach(names::add);
        return names;
    }

    private static List<String> testTexts() {
        var texts = new ArrayList<String>();
        for (Class<?> testClass : List.of(GitLabCiProviderTest.class, GitLabCiOperationsTest.class)) {
            for (Method method : testClass.getDeclaredMethods()) {
                if (method.getAnnotation(Test.class) == null
                        && method.getAnnotation(ParameterizedTest.class) == null) {
                    continue;
                }
                DisplayName displayName = method.getAnnotation(DisplayName.class);
                texts.add(normalise(method.getName() + " " + (displayName == null ? "" : displayName.value())));
            }
        }
        return List.copyOf(texts);
    }

    private static List<Row> rows(String guide) {
        var lines = guide.lines().toList();
        var rows = new ArrayList<Row>();
        for (var index = 0; index < lines.size(); index++) {
            var matcher = Pattern.compile("\\|`ci\\.([a-z][a-z0-9-]*)`").matcher(lines.get(index).strip());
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
        @DisplayName("a built row the provider cannot answer is reported")
        void builtRowWithoutMethodIsReported() {
            var rows = rows(row("ghost-op", "built", "`CiProvider#ghostOperation()`"));

            assertEquals(List.of("ghost-op"), missingOnProvider(rows, Set.of("checks")),
                    "a missing provider method is reported");
        }

        @Test
        @DisplayName("a built row without a mapping test is reported")
        void builtRowWithoutMappingTestIsReported() {
            var rows = rows(row("ghost-op", "built", "`CiProvider#checks()`"));

            assertEquals(List.of("ghost-op"), missingMappingTests(rows, List.of("readssomethingelse")),
                    "a missing mapping test is reported");
        }

        @Test
        @DisplayName("an unsupported answer for a row that does not say so is reported")
        void unsupportedWithoutTableWordIsReported() {
            var rows = rows(row("ghost-op", "built", "`CiProvider#checks()`"));

            assertFalse(unexpectedUnsupported(rows, Set.of("ghost-op"), ADAPTER).isEmpty(),
                    "an undeclared unsupported answer is reported");
        }
    }
}
