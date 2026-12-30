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
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The guard of the closed list of the contract's operations, the table of the developer guide: every row is one of
 * the three classes, every row names its place in the specification, and the four granted reads are rows of the
 * {@code built} class.
 * <p>
 * The guide is read at {@code doc/developer/provider-ci.adoc} relative to the module, the working directory of a
 * surefire run. A row names its place by a link to a section of the specification; a row the specification names only
 * in prose carries that act as a file-and-line citation. A row with neither is reported.
 */
@DisplayName("The closed list of the CI operations")
class CiOperationListTest {

    /** The developer guide whose table is the permanent home of the closed list. */
    private static final Path GUIDE = Path.of("doc/developer/provider-ci.adoc");

    /** One row's operation cell: the line of a table row that names an operation. */
    private static final Pattern ROW = Pattern.compile("\\|`ci\\.([a-z][a-z0-9-]*)`");

    /** The link of a row to the section of the specification that names its operation: a file, an anchor, a text. */
    private static final Pattern SECTION_LINK =
            Pattern.compile("link:\\{spec\\}/[^\\[\\s#]+\\.adoc#[^\\[\\s]+\\[[^\\]]+\\]");

    /** The citation of a list-only name: a specification file with the line of the prose act. */
    private static final Pattern CITATION = Pattern.compile("\\.adoc:\\d+");

    /** The three classes of the list. */
    private static final Set<String> CLASSES = Set.of("shipped", "built", "excluded");

    /**
     * The four granted reads beyond the project. Each name is the contract: the list of
     * {@code doc/specification/credentials-and-enrolment/01-provider-credentials.adoc}, Cross-Repository Reads and
     * Issues.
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
     * @param specification the row's specification cell: a section link, a file-and-line citation or both
     */
    record ListedOperation(String operation, String javaClass, String specification) {
    }

    @Test
    @DisplayName("the table holds rows, each of one of the three classes and with its specification place")
    void everyRowIsClassedAndCited() {
        var listed = listedOperations(read(GUIDE));

        assertFalse(listed.isEmpty(), "the guide's table holds rows to read");
        assertEquals(List.of(), foreignClassesOf(listed), "every row names one of three classes");
        assertEquals(List.of(), withoutSpecificationPlace(listed), "a row is linked or cited");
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
     * @param listed the rows of the list
     * @return the rows whose specification cell holds neither a section link nor a file-and-line citation
     */
    static List<String> withoutSpecificationPlace(List<ListedOperation> listed) {
        return listed.stream()
                .filter(row -> !SECTION_LINK.matcher(row.specification()).find())
                .filter(row -> !CITATION.matcher(row.specification()).find())
                .map(ListedOperation::operation)
                .sorted()
                .toList();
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
        @DisplayName("a row with neither a section link nor a citation is reported")
        void rowWithoutSpecificationPlaceFails() {
            var listed = listedOperations(row("unplaced", "built", "the prose act, no line"));

            assertEquals(List.of("unplaced"), withoutSpecificationPlace(listed),
                    "a row without its place is reported");
        }

        @Test
        @DisplayName("a link without an anchor or without its text names no section and is reported")
        void linkThatNamesNoSectionFails() {
            var listed = listedOperations(
                    row("anchorless", "built", "link:{spec}/state-catalogue/04-terminal.adoc[Whole file]")
                            + row("incomplete", "built", "link:{spec}/state-catalogue/04-terminal.adoc#state-known"));

            assertEquals(List.of("anchorless", "incomplete"), withoutSpecificationPlace(listed),
                    "a link that names no section is reported");
        }

        @Test
        @DisplayName("a list-only name with a citation is accepted")
        void listOnlyNameWithCitationIsAccepted() {
            var listed = listedOperations(row("list-only", "built", "the prose act at `04-terminal.adoc:339`"));

            assertEquals(List.of(), withoutSpecificationPlace(listed), "a cited list-only name is accepted");
        }

        @Test
        @DisplayName("a row with a section link is accepted")
        void rowWithSectionLinkIsAccepted() {
            var listed = listedOperations(row("known", "shipped",
                    "link:{spec}/state-catalogue/04-terminal.adoc#state-known[State Catalogue § `known`]"));

            assertEquals(List.of(), withoutSpecificationPlace(listed), "a linked row is accepted as placed");
        }

        @Test
        @DisplayName("a class outside the three is reported")
        void foreignClassIsReported() {
            var listed = listedOperations(row("known", "remaining", "state-catalogue/04.adoc:1"));

            assertEquals(List.of("known"), foreignClassesOf(listed),
                    "a class outside the three is reported by name");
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
