/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.knowledge.AdrFiles.NotRead;
import de.planmarshall.workflow.knowledge.AdrFiles.Reason;

/**
 * The reader of a project's ADR files (PM-TOOL-3): the identifier that tells the same number of two directories
 * apart, the one status form that names a replacing ADR, and the files that are reported instead of read.
 */
@EnableGeneratorController
@DisplayName("ADR files")
class AdrFilesTest {

    @TempDir
    Path root;

    private KnowledgeFixture fixture;
    private String number;

    @BeforeEach
    void setUp() {
        fixture = new KnowledgeFixture(root);
        number = "%03d".formatted(Generators.integers(1, 900).next());
    }

    private AdrFiles.Reading read() {
        return AdrFiles.read(fixture.checkout(), fixture.tracked());
    }

    private AdrRecord only(String path) {
        return read().records().stream().filter(adr -> adr.path().equals(path)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("the same number directly below doc/adr and below a package directory gives two identifiers")
    void sameNumberOfTwoDirectoriesDiffers() {
        var packageName = fixture.word();
        var rootPath = fixture.adr("doc/adr/%s-%s.adoc".formatted(number, fixture.word()), fixture.words(3),
                "Accepted", fixture.words(5));
        var packagePath = fixture.adr("%s/doc/adr/%s/%s-%s.adoc".formatted(fixture.word(), packageName, number,
                fixture.word()), fixture.words(3), "Accepted", fixture.words(5));

        var reading = read();

        assertAll("two ADRs of one number",
                () -> assertEquals(List.of(), reading.notRead(), "both files are read without a report"),
                () -> assertEquals(number, only(rootPath).identifier(), "the root ADR is named by its number"),
                () -> assertEquals(packageName + "/" + number, only(packagePath).identifier(),
                        "the package ADR is named by directory and number"),
                () -> assertEquals(Integer.parseInt(number), only(packagePath).number(),
                        "the record holds the number of its file"));
    }

    @Test
    @DisplayName("the record holds title, status, date, path and text of the file")
    void recordHoldsTheMembersOfTheFile() {
        var title = fixture.words(4);
        var body = fixture.words(6);
        var path = fixture.adr("doc/adr/%s-%s.adoc".formatted(number, fixture.word()), title, "Accepted.", body);

        var adr = only(path);

        assertAll("the members of an ADR",
                () -> assertEquals(title, adr.title(), "the title stands without its numbering"),
                () -> assertEquals("Accepted.", adr.status(), "the status is carried as it stands"),
                () -> assertEquals(LocalDate.of(2026, 12, 1), adr.date(), "the date of the fixture is read"),
                () -> assertEquals(path, adr.path(), "the path is the tracked path"),
                () -> assertTrue(adr.text().contains(body), "the text holds the body of the file"),
                () -> assertTrue(adr.replacedBy().isEmpty(), "an accepted ADR was not replaced"));
    }

    @ParameterizedTest
    @DisplayName("every title form of this repository gives the title behind the numbering")
    // The title lines are the forms the ADRs of this repository use: literals as the contract.
    @ValueSource(strings = {"= ADR 007: %s", "= ADR core-store 007: %s", "= ADR core-store/007: %s", "= 007: %s",
            "= 007 \u2014 %s"})
    void titleFormsAreRead(String form) {
        var title = fixture.words(3);
        var path = fixture.file("doc/adr/007-%s.adoc".formatted(fixture.word()),
                form.formatted(title) + "\n\nStatus:: Accepted\nDate:: 2026-12-14\n\n== Context\n\n" + fixture.words(4));

        var adr = only(path);

        assertAll("a title form",
                () -> assertEquals(title, adr.title(), "the title stands without its numbering"),
                () -> assertEquals("Accepted", adr.status(), "the status line is read as the status"),
                () -> assertEquals(LocalDate.of(2026, 12, 14), adr.date(), "the date line is read as the date"));
    }

    @Test
    @DisplayName("'Superseded by' with a link and with a number names the replacing ADR")
    void supersededByNamesTheSuccessor() {
        var successor = fixture.adr("doc/adr/901-%s.adoc".formatted(fixture.word()), fixture.words(3), "Accepted",
                fixture.words(4));
        var successorFile = successor.substring(successor.lastIndexOf('/') + 1);
        // The status texts are the forms of doc/adr/template.adoc and of this repository's ADRs.
        var byLink = fixture.adr("doc/adr/902-%s.adoc".formatted(fixture.word()), fixture.words(3),
                "Superseded by link:%s[ADR 901]".formatted(successorFile), fixture.words(4));
        var byAdrLink = fixture.adr("doc/adr/903-%s.adoc".formatted(fixture.word()), fixture.words(3),
                "Superseded by ADR link:%s[901]; the rest stands".formatted(successorFile), fixture.words(4));
        var byNumber = fixture.adr("doc/adr/904-%s.adoc".formatted(fixture.word()), fixture.words(3),
                "Superseded by ADR 901.", fixture.words(4));
        var byQualifiedNumber = fixture.adr("doc/adr/905-%s.adoc".formatted(fixture.word()), fixture.words(3),
                "Superseded by ADR `adr/901` (2026-12-20)", fixture.words(4));

        assertAll("the replacing ADR",
                () -> assertEquals(successor, only(byLink).supersededBy(), "a link names the successor"),
                () -> assertEquals(successor, only(byAdrLink).supersededBy(), "a link behind 'ADR' names it"),
                () -> assertEquals(successor, only(byNumber).supersededBy(), "a number names it in its directory"),
                () -> assertEquals(successor, only(byQualifiedNumber).supersededBy(),
                        "a number qualified by its own directory names it"),
                () -> assertEquals("Superseded by ADR 901.", only(byNumber).status(),
                        "the status text stays as it stands"));
    }

    @ParameterizedTest
    @DisplayName("a status that replaces nothing, or names no ADR of the project, names no successor")
    // The status texts are forms this repository's ADRs use: literals as the contract.
    @ValueSource(strings = {"Superseded in part by link:%s[ADR 901]", "Accepted, Amended by link:%s[ADR 901]",
            "Accepted. Superseded by ADR 901 in the part that names the store",
            "Superseded by the work package `removed-concepts` (2026-10-20)",
            "Superseded by https://example.org/doc/adr/%s[ADR 901 of another repository]",
            "Superseded by ADR 777", "Superseded by ADR `other-package/901`", "Superseded by link:../%s[ADR 901]",
            "Superseded bypass of ADR 901"})
    void otherStatusNamesNoSuccessor(String form) {
        var successor = fixture.adr("doc/adr/901-%s.adoc".formatted(fixture.word()), fixture.words(3), "Accepted",
                fixture.words(4));
        var status = form.formatted(successor.substring(successor.lastIndexOf('/') + 1));
        var path = fixture.adr("doc/adr/902-%s.adoc".formatted(fixture.word()), fixture.words(3), status,
                fixture.words(4));

        var adr = only(path);

        // Only a status that begins with these two words replaces the record; whom it names is not known here.
        assertEquals(form.startsWith("Superseded by "), adr.successorUnknown(),
                "only a replaced record has an unknown successor");
        assertAll("a status without a successor",
                () -> assertTrue(adr.replacedBy().isEmpty(), "the status names no successor"),
                () -> assertEquals(status, adr.status(), "the status is carried as it stands"));
    }

    @Test
    @DisplayName("a number two files of the directory share names no successor")
    void ambiguousNumberNamesNoSuccessor() {
        fixture.adr("doc/adr/901-%s.adoc".formatted(fixture.word()), fixture.words(3), "Accepted", fixture.words(4));
        fixture.adr("doc/adr/901-%s.adoc".formatted(fixture.word()), fixture.words(3), "Accepted", fixture.words(4));
        var path = fixture.adr("doc/adr/902-%s.adoc".formatted(fixture.word()), fixture.words(3),
                "Superseded by ADR 901", fixture.words(4));

        assertTrue(only(path).replacedBy().isEmpty(), "an ambiguous number names no successor");
    }

    @ParameterizedTest
    @DisplayName("a title line that holds a numbering and no title text is no title")
    // The lines are the forms of a title the reader knows, each without the text behind its numbering.
    @ValueSource(strings = {"= ADR 906: ", "= 906: ", "= ADR core-store/906: ", "= 906 \u2014", "= ADR 906:"})
    void numberingWithoutTextIsNoTitle(String titleLine) {
        var path = fixture.file("doc/adr/906-%s.adoc".formatted(fixture.word()), titleLine + "\n");

        assertEquals(List.of(new NotRead(path, Reason.NO_TITLE)), read().notRead(),
                "a numbering alone is reported as no title");
    }

    @Test
    @DisplayName("a leading byte order mark is no part of the title line")
    void byteOrderMarkIsSkipped() {
        var title = fixture.words(3);
        // U+FEFF ahead of the first line is the byte order mark some editors write.
        fixture.file("doc/adr/906-%s.adoc".formatted(fixture.word()), "\uFEFF= ADR 906: " + title + "\n");

        assertEquals(List.of(title), read().records().stream().map(AdrRecord::title).toList(),
                "the title is read behind the mark");
    }

    @Test
    @DisplayName("against an incomplete listing a successor is named by a link and not by a number alone")
    void incompleteListingResolvesNoNumber() {
        var successor = fixture.adr("doc/adr/904-%s.adoc".formatted(fixture.word()), fixture.words(3), "Accepted",
                fixture.words(3));
        var byNumber = fixture.adr("doc/adr/901-%s.adoc".formatted(fixture.word()), fixture.words(3),
                "Superseded by ADR 904", fixture.words(3));
        var byLink = fixture.adr("doc/adr/902-%s.adoc".formatted(fixture.word()), fixture.words(3),
                "Superseded by link:%s[ADR 904]".formatted(successor.substring(successor.lastIndexOf('/') + 1)),
                fixture.words(3));
        var checkout = fixture.checkout();
        var known = Set.copyOf(fixture.tracked());

        assertAll("a listing that may miss a second file of the number",
                () -> assertTrue(AdrFiles.readOne(checkout, byNumber, known, false).records().getFirst()
                        .replacedBy().isEmpty(), "a number alone names no successor"),
                () -> assertEquals(successor, AdrFiles.readOne(checkout, byNumber, known, true).records().getFirst()
                        .replacedBy().orElseThrow(), "a complete listing resolves the number"),
                () -> assertEquals(successor, AdrFiles.readOne(checkout, byLink, known, false).records().getFirst()
                        .replacedBy().orElseThrow(), "a link names its successor either way"));
    }

    @Test
    @DisplayName("a file without a title, too large, not UTF-8, missing or a link out of the checkout is reported")
    void unreadableFilesAreReportedAndTheOthersRead() throws Exception {
        var good = fixture.adr("doc/adr/%s-%s.adoc".formatted(number, fixture.word()), fixture.words(3), "Accepted",
                fixture.words(4));
        var untitled = fixture.file("doc/adr/901-%s.adoc".formatted(fixture.word()), "== Status\n\nAccepted\n");
        var blankTitle = fixture.file("doc/adr/906-%s.adoc".formatted(fixture.word()), "= ADR 906: \n");
        var tooLarge = fixture.file("doc/adr/902-%s.adoc".formatted(fixture.word()),
                "= ADR 902: " + fixture.word() + "\n" + "x".repeat(AdrFiles.MAX_BYTES));
        var notUtf8 = "doc/adr/903-%s.adoc".formatted(fixture.word());
        Files.write(fixture.checkout().resolve(notUtf8), new byte[]{'=', ' ', (byte) 0xC3, (byte) 0x28});
        fixture.track(notUtf8);
        var outside = Files.writeString(root.resolve("outside.adoc"), "= ADR 904: " + fixture.word() + "\n", UTF_8);
        var link = "doc/adr/904-%s.adoc".formatted(fixture.word());
        Files.createSymbolicLink(fixture.checkout().resolve(link), outside);
        fixture.track(link);
        var missing = "doc/adr/905-%s.adoc".formatted(fixture.word());
        fixture.track(missing);

        var reading = read();

        assertAll("files that are not read",
                () -> assertEquals(List.of(good), reading.records().stream().map(AdrRecord::path).toList(),
                        "the readable ADR is read beside the others"),
                () -> assertEquals(Set.of(new NotRead(untitled, Reason.NO_TITLE),
                                new NotRead(blankTitle, Reason.NO_TITLE), new NotRead(tooLarge, Reason.TOO_LARGE),
                                new NotRead(notUtf8, Reason.NOT_UTF8),
                                new NotRead(link, Reason.NOT_A_REGULAR_FILE),
                                new NotRead(missing, Reason.UNREADABLE)),
                        Set.copyOf(reading.notRead()), "every other file is reported with its reason"),
                () -> assertEquals("not_a_regular_file", Reason.NOT_A_REGULAR_FILE.wireName(),
                        "the reason has its name in an answer"));
    }

    @Test
    @DisplayName("a file below a linked directory that leaves the checkout is reported")
    void linkedDirectoryOutOfTheCheckoutIsReported() throws Exception {
        var outside = Files.createDirectories(root.resolve("elsewhere"));
        var name = "%s-%s.adoc".formatted(number, fixture.word());
        Files.writeString(outside.resolve(name), "= ADR " + number + ": " + fixture.word() + "\n", UTF_8);
        Files.createDirectories(fixture.checkout().resolve("doc"));
        Files.createSymbolicLink(fixture.checkout().resolve("doc/adr"), outside);
        fixture.track("doc/adr/" + name);

        assertEquals(List.of(new NotRead("doc/adr/" + name, Reason.NOT_A_REGULAR_FILE)), read().notRead(),
                "the file outside the checkout is not read");
    }

    @ParameterizedTest
    @DisplayName("a path that is no ADR file is not listed")
    // The paths are shapes of the rule "NNN-<slug>.adoc below a directory named adr": literals as the contract.
    @ValueSource(strings = {"doc/adr/README.adoc", "doc/adr/template.adoc", "doc/007-not-below-adr.adoc",
            "007-top-level.adoc", "doc/adr/../007-escapes.adoc", "doc/adr//007-empty-segment.adoc",
            "doc/adr/07-two-digits.adoc", "doc/adr/007-Upper.adoc", "doc/adr/007-slug.md", "adr"})
    void otherPathsAreNoAdr(String path) {
        var checkout = fixture.checkout();
        Set<String> known = Set.of();

        assertAll("no ADR path",
                () -> assertFalse(AdrFiles.isAdrPath(path), "the path names no ADR file"),
                () -> assertEquals(List.of(), AdrFiles.adrPaths(List.of(path)), "the path is not listed"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> AdrFiles.readOne(checkout, path, known), "reading it is refused"));
    }

    @Test
    @DisplayName("the index entry of facts.adr_index holds identifier, title, status and the modules the text names")
    void indexEntryNamesTheModules() {
        var named = fixture.word();
        var pathModule = fixture.word();
        var unnamed = fixture.word();
        var title = fixture.words(3);
        var path = fixture.adr("doc/adr/%s-%s.adoc".formatted(number, fixture.word()), title, "Accepted",
                "The store of `%s` and %s/src/main change; %s-extra and x%s do not.".formatted(named, pathModule,
                        unnamed, unnamed));

        var entry = only(path).indexEntry(List.of(named, pathModule, unnamed, ""));

        assertAll("an entry of facts.adr_index",
                () -> assertEquals(number, entry.identifier(), "the entry holds the identifier"),
                () -> assertEquals(title, entry.title(), "the entry holds the title"),
                () -> assertEquals("Accepted", entry.status(), "the entry holds the status"),
                () -> assertEquals(new TreeSet<>(List.of(named, pathModule)), new TreeSet<>(entry.modules()),
                        "a whole word and a path segment name a module"));
    }

    @Test
    @DisplayName("the ADRs of this repository are read without a report")
    void repositoryAdrsAreReadWithoutReport() throws Exception {
        // The module's working directory is pm-workflow; the repository is its parent: a fixture path.
        var repository = Path.of("").toAbsolutePath().getParent();
        var tracked = new TreeSet<String>();
        Files.walkFileTree(repository, new SimpleFileVisitor<>() {

            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                var name = directory.getFileName().toString();
                return "target".equals(name) || name.startsWith(".") ? FileVisitResult.SKIP_SUBTREE
                        : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                tracked.add(repository.relativize(file).toString().replace('\\', '/'));
                return FileVisitResult.CONTINUE;
            }
        });

        var reading = AdrFiles.read(repository, tracked);

        assertAll("the ADRs of this repository",
                () -> assertEquals(List.of(), reading.notRead(), "no ADR of the repository is reported"),
                () -> assertEquals(AdrFiles.adrPaths(tracked).size(), reading.records().size(),
                        "every listed ADR file is read"),
                () -> assertTrue(reading.records().stream().anyMatch(adr -> adr.path().startsWith("doc/adr/")),
                        "the repository ADRs are among them"),
                () -> assertTrue(reading.records().stream().anyMatch(adr -> adr.replacedBy().isPresent()),
                        "a superseded ADR names its successor"),
                () -> assertTrue(reading.records().stream().noneMatch(adr -> adr.title().isBlank()),
                        "every ADR has a title"));
    }
}
