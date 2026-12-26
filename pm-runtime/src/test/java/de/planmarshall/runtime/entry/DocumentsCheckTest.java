/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.entry;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.entry.DocumentsCheck.Admitted;
import de.planmarshall.runtime.entry.DocumentsCheck.Checked;
import de.planmarshall.runtime.entry.DocumentsCheck.Document;
import de.planmarshall.runtime.entry.DocumentsCheck.Pick;
import de.planmarshall.runtime.entry.DocumentsCheck.Refusal;
import de.planmarshall.runtime.entry.DocumentsCheck.Refused;
import de.planmarshall.runtime.entry.DocumentsCheck.Root;
import de.planmarshall.runtime.entry.DocumentsCheck.Roots;
import de.planmarshall.runtime.entry.LoopbackOnly.Origin;

/**
 * The check of the documents an operator picked as a source (State Catalogue § Documents as a Source,
 * {@code source-documents.check}): each refusal code for its fixture, and the admitted picks of the checkout and of
 * the home directory with their stored paths. The refusal codes and the wire names of the roots are the contract; the
 * names of files and directories carry a fixed first letter, which fixes their order, and a generated word; the
 * contents are generated.
 */
@EnableGeneratorController
@DisplayName("Documents check")
class DocumentsCheckTest {

    @TempDir
    Path temp;

    private Path checkout;
    private Path home;
    private Path elsewhere;
    private Roots roots;

    @BeforeEach
    void createRoots() throws IOException {
        checkout = Files.createDirectory(temp.resolve("checkout")).toRealPath();
        home = Files.createDirectory(temp.resolve("home")).toRealPath();
        elsewhere = Files.createDirectory(temp.resolve("elsewhere")).toRealPath();
        roots = new Roots(checkout, home);
    }

    /** @return a name that sorts by its fixture prefix and is otherwise generated */
    private static String name(String prefix) {
        return prefix + "-" + CoreGenerators.lowerCaseWords(4, 10).next();
    }

    private static Path write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.write(file, Generators.letterStrings(1, 200).next().getBytes(UTF_8));
    }

    private Checked check(Path... paths) {
        return DocumentsCheck.check(roots, new Pick(List.of(paths), false), Origin.TERMINAL_CLIENT);
    }

    private List<Refusal> refusals(Path... paths) {
        return assertInstanceOf(Refused.class, check(paths), "the pick should be refused as a whole").refusals();
    }

    private Admitted admitted(Path... paths) {
        return assertInstanceOf(Admitted.class, check(paths), "the pick should be admitted as a whole");
    }

    @Nested
    @DisplayName("refuses not_found")
    class NotFound {

        @Test
        @DisplayName("a path that does not exist")
        void missingPath() {
            var missing = checkout.resolve(name("m"));

            assertEquals(List.of(new Refusal(missing.toString(), "not_found")), refusals(missing),
                    "a missing path is refused not found");
        }

        @Test
        @DisplayName("a chosen directory that holds no file")
        void emptyDirectory() throws Exception {
            var directory = Files.createDirectory(checkout.resolve(name("d")));
            Files.createDirectory(directory.resolve(name("e")));

            assertEquals(List.of(new Refusal(directory.toString(), "not_found")), refusals(directory),
                    "a directory without a file is refused");
        }

        @Test
        @DisplayName("a missing path beside an existing one refuses the whole pick")
        void missingBesideExisting() throws Exception {
            var existing = write(checkout.resolve(name("a")));
            var missing = checkout.resolve(name("m"));

            assertEquals(List.of(new Refusal(missing.toString(), "not_found")), refusals(existing, missing),
                    "one missing path refuses the whole pick");
        }
    }

    @Nested
    @DisplayName("refuses not_readable")
    class NotReadable {

        @Test
        @DisplayName("a directory among several picked paths")
        void directoryAmongSeveral() throws Exception {
            var file = write(checkout.resolve(name("a")));
            var directory = Files.createDirectory(checkout.resolve(name("d")));
            write(directory.resolve(name("b")));

            assertEquals(List.of(new Refusal(directory.toString(), "not_readable")), refusals(file, directory),
                    "a directory beside a file is refused");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a file without any permission (POSIX: ---------)")
        void fileWithoutPermission() throws Exception {
            var file = write(checkout.resolve(name("a")));
            // Contract literal: the POSIX permission string of a file nobody may read
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("---------"));
            assumeFalse(Files.isReadable(file), "a superuser reads every file; the fixture needs an unreadable one");

            assertEquals(List.of(new Refusal(file.toString(), "not_readable")), refusals(file),
                    "an unreadable file is refused not readable");
        }
    }

    @Nested
    @DisplayName("refuses too_large")
    class TooLarge {

        @Test
        @DisplayName("a document one byte over the bound of the size")
        void oneByteOverTheBound() throws Exception {
            var file = checkout.resolve(name("a"));
            try (var sparse = new RandomAccessFile(file.toFile(), "rw")) {
                sparse.setLength(DocumentsCheck.MAX_DOCUMENT_BYTES + 1);
            }

            assertEquals(List.of(new Refusal(file.toString(), "too_large")), refusals(file),
                    "a document over the size bound is refused");
        }

        @Test
        @DisplayName("matched control: a document of exactly the bound of the size is admitted")
        void exactlyTheBound() throws Exception {
            var file = checkout.resolve(name("a"));
            try (var sparse = new RandomAccessFile(file.toFile(), "rw")) {
                sparse.setLength(DocumentsCheck.MAX_DOCUMENT_BYTES);
            }

            assertEquals(DocumentsCheck.MAX_DOCUMENT_BYTES, admitted(file).documents().getFirst().size(),
                    "a document of the size bound is admitted");
        }

        @Test
        @DisplayName("a directory of one document more than the bound of the count")
        void oneDocumentOverTheBound() throws Exception {
            var directory = Files.createDirectory(checkout.resolve(name("d")));
            for (var index = 0; index <= DocumentsCheck.MAX_DOCUMENTS; index++) {
                Files.write(directory.resolve("f%03d".formatted(index)), new byte[]{(byte) index});
            }

            assertEquals(List.of(new Refusal(directory.toString(), "too_large")), refusals(directory),
                    "a pick over the count bound is refused");
        }

        @Test
        @DisplayName("matched control: a directory of exactly the bound of the count is admitted")
        void exactlyTheBoundOfTheCount() throws Exception {
            var directory = Files.createDirectory(checkout.resolve(name("d")));
            for (var index = 0; index < DocumentsCheck.MAX_DOCUMENTS; index++) {
                Files.write(directory.resolve("f%03d".formatted(index)), new byte[]{(byte) index});
            }

            assertEquals(DocumentsCheck.MAX_DOCUMENTS, admitted(directory).documents().size(),
                    "a pick of the count bound is admitted");
        }

        @Test
        @DisplayName("a directory whose tree has one entry more than the bound of the visits, all empty directories")
        void oneEntryOverTheBoundOfTheVisits() throws Exception {
            var directory = Files.createDirectory(checkout.resolve(name("d")));
            // The chosen directory is the first entry of its tree, so as many below it are one over the bound
            for (var index = 0; index < DocumentsCheck.MAX_VISITED_ENTRIES; index++) {
                Files.createDirectory(directory.resolve("e%04d".formatted(index)));
            }

            assertEquals(List.of(new Refusal(directory.toString(), "too_large")), refusals(directory),
                    "a tree over the visit bound is refused");
        }

        @Test
        @DisplayName("matched control: a tree of exactly the bound of the visits, one file among them, is admitted")
        void exactlyTheBoundOfTheVisits() throws Exception {
            var directory = Files.createDirectory(checkout.resolve(name("d")));
            // The chosen directory and the one file are two of the entries
            for (var index = 0; index < DocumentsCheck.MAX_VISITED_ENTRIES - 2; index++) {
                Files.createDirectory(directory.resolve("e%04d".formatted(index)));
            }
            var file = write(directory.resolve(name("z")));

            assertEquals(List.of(file), admitted(directory).documents().stream().map(Document::file).toList(),
                    "a tree of the visit bound is admitted");
        }
    }

    @Nested
    @DisplayName("refuses outside_allowed")
    class OutsideAllowed {

        @Test
        @DisplayName("a path in neither root")
        void pathInNeitherRoot() throws Exception {
            var file = write(elsewhere.resolve(name("a")));

            assertEquals(List.of(new Refusal(file.toString(), "outside_allowed")), refusals(file),
                    "a path outside both roots is refused");
        }

        @Test
        @DisplayName("a link inside a chosen directory that points outside it")
        void linkLeavesTheChosenDirectory() throws Exception {
            var directory = Files.createDirectory(checkout.resolve(name("d")));
            write(directory.resolve(name("a")));
            var target = write(checkout.resolve(name("t")));
            var link = Files.createSymbolicLink(directory.resolve(name("l")), target);

            assertEquals(List.of(new Refusal(link.toString(), "outside_allowed")), refusals(directory),
                    "a link out of the chosen directory is refused");
        }

        @Test
        @DisplayName("a picked link whose target is outside both roots")
        void pickedLinkLeavesTheRoots() throws Exception {
            var target = write(elsewhere.resolve(name("t")));
            var link = Files.createSymbolicLink(checkout.resolve(name("l")), target);

            assertEquals(List.of(new Refusal(link.toString(), "outside_allowed")), refusals(link),
                    "a picked link out of the roots is refused");
        }

        @Test
        @DisplayName("a document of the checkout in a pick of the home directory, the checkout lying outside home")
        void pickOfBothRoots() throws Exception {
            var ofCheckout = write(checkout.resolve(name("a")));
            var ofHome = write(home.resolve(name("b")));

            assertEquals(List.of(new Refusal(ofCheckout.toString(), "outside_allowed")),
                    refusals(ofCheckout, ofHome), "one root holds the whole pick or none does");
        }
    }

    @Nested
    @DisplayName("admits")
    class Admits {

        @Test
        @DisplayName("files of the checkout: root checkout, stored by their path below it, in that order")
        void filesOfTheCheckout() throws Exception {
            var directory = name("d");
            var later = write(checkout.resolve(directory).resolve(name("b")));
            var earlier = write(checkout.resolve(directory).resolve(name("a")));
            var earlierPath = directory + "/" + earlier.getFileName();
            var laterPath = directory + "/" + later.getFileName();

            var admitted = admitted(later, earlier);

            assertAll(
                    () -> assertEquals(Root.CHECKOUT, admitted.root(), "the pick lies in the checkout"),
                    () -> assertEquals("checkout", admitted.root().wireName(),
                            "the wire name of the root is the contract"),
                    () -> assertEquals(List.of(
                                    new Document(earlier, earlierPath, Files.size(earlier), earlierPath),
                                    new Document(later, laterPath, Files.size(later), laterPath)), admitted.documents(),
                            "documents are stored by their checkout path"),
                    () -> assertFalse(admitted.byOthers(), "an unmarked pick is not by others"));
        }

        @Test
        @DisplayName("a path relative to the checkout is resolved against it")
        void relativePath() throws Exception {
            var file = write(checkout.resolve(name("a")));

            var admitted = admitted(Path.of(file.getFileName().toString()));

            assertEquals(List.of(file), admitted.documents().stream().map(Document::file).toList(),
                    "a relative pick is a file of the checkout");
        }

        @Test
        @DisplayName("a directory with its tree keeps the tree")
        void directoryKeepsItsTree() throws Exception {
            var directory = name("d");
            var nested = name("n");
            var top = write(checkout.resolve(directory).resolve(name("a")));
            var deep = write(checkout.resolve(directory).resolve(nested).resolve(name("b")));

            var admitted = admitted(checkout.resolve(directory));

            assertAll(
                    () -> assertEquals(List.of(directory + "/" + top.getFileName(),
                                    directory + "/" + nested + "/" + deep.getFileName()),
                            admitted.documents().stream().map(Document::storedPath).toList(),
                            "the tree of the directory is kept"),
                    () -> assertEquals(List.of(top, deep), admitted.documents().stream().map(Document::file).toList(),
                            "every file of the tree is a document"));
        }

        @Test
        @DisplayName("a file of the home directory: root home, stored below home, no checkout path")
        void fileOfHome() throws Exception {
            var directory = name("d");
            var file = write(home.resolve(directory).resolve(name("a")));

            var admitted = admitted(file);

            assertAll(
                    () -> assertEquals(Root.HOME, admitted.root(), "the pick lies in the home directory"),
                    () -> assertEquals("home", admitted.root().wireName(),
                            "the wire name of the root is the contract"),
                    () -> assertEquals(directory + "/" + file.getFileName(),
                            admitted.documents().getFirst().storedPath(), "the document is stored below home"),
                    () -> assertNull(admitted.documents().getFirst().checkoutPath(),
                            "a file outside the checkout has no checkout path"));
        }

        @Test
        @DisplayName("a link inside a chosen directory that stays inside it is a document of its target's real path,"
                + " stored under the link's own path")
        void linkInsideTheChosenDirectory() throws Exception {
            var directory = Files.createDirectory(checkout.resolve(name("d")));
            var target = write(directory.resolve(name("a")));
            var link = Files.createSymbolicLink(directory.resolve(name("l")), target);
            var below = directory.getFileName() + "/";

            var admitted = admitted(directory);

            assertAll(
                    () -> assertEquals(List.of(target.toRealPath(), target.toRealPath()),
                            admitted.documents().stream().map(Document::file).toList(),
                            "the link's document is read at its real target"),
                    () -> assertEquals(List.of(below + target.getFileName(), below + link.getFileName()),
                            admitted.documents().stream().map(Document::storedPath).toList(),
                            "the link is stored under its own path"),
                    () -> assertTrue(admitted.documents().getLast().storedPath()
                            .endsWith(link.getFileName().toString()), "the stored path ends with the link's name"),
                    () -> assertEquals(below + target.getFileName(), admitted.documents().getLast().checkoutPath(),
                            "the link's original is its target in the checkout"),
                    () -> assertEquals(Files.size(target), admitted.documents().getLast().size(),
                            "the link is checked where it leads"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("the home directory chosen, its files in the checkout below it and a link of home to one of them:"
                + " root home, the link stored under its own name, no stored path leaves the root")
        void homeChosenWithALinkIntoTheCheckout() throws Exception {
            var below = Files.createDirectory(home.resolve(name("p")));
            var nested = name("a");
            var file = write(below.resolve(nested).resolve(name("d")));
            var link = Files.createSymbolicLink(home.resolve(name("l")), file);
            var filePath = below.getFileName() + "/" + nested + "/" + file.getFileName();
            var linkName = link.getFileName().toString();

            var checked = DocumentsCheck.check(new Roots(below, home), new Pick(List.of(home), false),
                    Origin.TERMINAL_CLIENT);

            var admitted = assertInstanceOf(Admitted.class, checked, "the pick of home should be admitted");
            assertAll(
                    () -> assertEquals(Root.HOME, admitted.root(), "a link named outside the checkout is of home"),
                    () -> assertEquals(List.of(linkName, filePath),
                            admitted.documents().stream().map(Document::storedPath).toList(),
                            "both documents are stored below home"),
                    () -> assertFalse(admitted.documents().stream().anyMatch(
                                    document -> document.storedPath().contains("..")),
                            "no stored path leaves its root"),
                    () -> assertEquals(List.of(file, file), admitted.documents().stream().map(Document::file).toList(),
                            "the link is read at its target in the checkout"));
        }

        @Test
        @DisplayName("the operator's mark that the documents are written by others is carried")
        void byOthersIsCarried() throws Exception {
            var file = write(checkout.resolve(name("a")));

            var checked = DocumentsCheck.check(roots, new Pick(List.of(file), true), Origin.TERMINAL_CLIENT);

            assertTrue(assertInstanceOf(Admitted.class, checked, "the marked pick should be admitted").byOthers(),
                    "the mark of the pick is carried");
        }
    }

    @Nested
    @DisplayName("git's own metadata is no document")
    class GitsOwnMetadata {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {".git/config", "d/.git/config", "d/.git", ".GIT/config"})
        @DisplayName("a pick of it or inside it is refused outside_allowed")
        void pickedInside(String path) throws Exception {
            // A .git entry may be a file as well, as in a worktree and a submodule
            var file = write(checkout.resolve(path));

            assertEquals(List.of(new Refusal(file.toString(), "outside_allowed")), refusals(file),
                    "git's metadata is refused as a pick");
        }

        @Test
        @DisplayName("a chosen directory names it at any depth and leaves its files out")
        void directoryHoldsIt() throws Exception {
            var directory = checkout.resolve(name("d"));
            var file = write(directory.resolve(name("a")));
            var nested = write(directory.resolve("n/.git"));
            write(directory.resolve(".git/objects/x"));

            var admitted = admitted(directory);

            assertAll(
                    () -> assertEquals(List.of(file), admitted.documents().stream().map(Document::file).toList(),
                            "only the ordinary file is a document"),
                    () -> assertEquals(Set.of(directory.resolve(".git"), nested), Set.copyOf(admitted.gitMetadata()),
                            "both git entries are named"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a chosen directory is taken although its .git cannot be opened; another closed directory refuses it")
        void closedGitDirectory() throws Exception {
            var directory = checkout.resolve(name("d"));
            var file = write(directory.resolve(name("a")));
            var git = write(directory.resolve(".git/config")).getParent();
            var other = Files.createDirectory(checkout.resolve(name("o")));
            var closed = Files.createDirectory(other.resolve(name("c")));
            var open = Files.getPosixFilePermissions(git);
            Files.setPosixFilePermissions(git, Set.of());
            Files.setPosixFilePermissions(closed, Set.of());
            try {
                assumeFalse(Files.isReadable(git), "a superuser opens every directory");

                var admitted = admitted(directory);

                assertAll(
                        () -> assertEquals(List.of(file), admitted.documents().stream().map(Document::file).toList(),
                                "the ordinary file is a document"),
                        () -> assertEquals(List.of(git), admitted.gitMetadata(), "the closed git entry is named"),
                        () -> assertEquals(List.of(new Refusal(other.toString(), "not_readable")), refusals(other),
                                "a closed directory of the pick refuses it"));
            } finally {
                Files.setPosixFilePermissions(git, open);
                Files.setPosixFilePermissions(closed, open);
            }
        }

        @Test
        @DisplayName("matched control: names that only resemble it are documents, and none is named")
        void lookalikes() throws Exception {
            var directory = checkout.resolve(name("d"));
            write(directory.resolve(".gitignore"));
            write(directory.resolve("x.git/readme"));

            var admitted = admitted(directory);

            assertAll(
                    () -> assertEquals(2, admitted.documents().size(), "both files are documents"),
                    () -> assertEquals(List.of(), admitted.gitMetadata(), "no git metadata is named"));
        }

        @Test
        @DisplayName("the git directories a worktree's .git file names are refused wherever they lie")
        void directoryOfTheCheckout() throws Exception {
            var common = Files.createDirectory(home.resolve(name("c")));
            var own = Files.createDirectories(common.resolve("worktrees/w"));
            Files.writeString(checkout.resolve(".git"), "gitdir: " + own + "\n");
            Files.writeString(own.resolve("commondir"), "../..\n");
            var inOwn = write(own.resolve("HEAD"));
            var inCommon = write(common.resolve("config"));

            assertAll(
                    () -> assertEquals(List.of(new Refusal(inOwn.toString(), "outside_allowed")), refusals(inOwn),
                            "the worktree's git directory is refused"),
                    () -> assertEquals(List.of(new Refusal(inCommon.toString(), "outside_allowed")),
                            refusals(inCommon), "the shared git directory is refused"),
                    () -> assertEquals(List.of(common), chosenHome().gitMetadata(),
                            "home names the git directory it holds"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("the git directory a linked .git leads to is refused wherever it lies")
        void linkedDirectoryOfTheCheckout() throws Exception {
            var own = Files.createDirectory(home.resolve(name("g")));
            Files.createSymbolicLink(checkout.resolve(".git"), own);
            var inOwn = write(own.resolve("HEAD"));

            assertEquals(List.of(new Refusal(inOwn.toString(), "outside_allowed")), refusals(inOwn),
                    "the linked git directory is refused");
        }

        private Admitted chosenHome() throws IOException {
            write(home.resolve(name("a")));
            return admitted(home);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a link of the chosen directory into its .git is named and is no document")
        void linkIntoIt() throws Exception {
            var directory = checkout.resolve(name("d"));
            write(directory.resolve(name("a")));
            var link = Files.createSymbolicLink(directory.resolve(name("l")), write(directory.resolve(".git/config")));

            var admitted = admitted(directory);

            assertAll(
                    () -> assertEquals(1, admitted.documents().size(), "the link is no document"),
                    () -> assertTrue(admitted.gitMetadata().contains(link), "the link is named with the metadata"));
        }
    }

    @Nested
    @DisplayName("a device on the network learns nothing outside the checkout")
    class FromTheNetwork {

        private List<Refusal> refused(Path path) {
            return assertInstanceOf(Refused.class, DocumentsCheck.check(roots, new Pick(List.of(path), false),
                    Origin.NETWORK_DEVICE), "the pick from the network should be refused").refusals();
        }

        @ParameterizedTest(name = "the path exists: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("a path of home answers loopback_only whether it exists or not")
        void pathOfHome(boolean exists) throws Exception {
            var path = home.resolve(name("a"));
            if (exists) {
                write(path);
            }

            assertEquals(List.of(new Refusal(path.toString(), "loopback_only")), refused(path),
                    "the answer does not tell whether it exists");
        }

        @Test
        @DisplayName("a relative path out of the checkout is refused by the name the device gave")
        void relativePathOutOfTheCheckout() {
            var picked = Path.of("..", "..", name("a"));

            assertEquals(List.of(new Refusal(picked.toString(), "loopback_only")), refused(picked),
                    "the refusal does not tell where the checkout lies");
        }

        @ParameterizedTest(name = "the target exists: {0}")
        @ValueSource(booleans = {true, false})
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a path through a link of the checkout into home answers loopback_only either way")
        void throughALink(boolean exists) throws Exception {
            var directory = Files.createDirectory(home.resolve(name("d")));
            var link = Files.createSymbolicLink(checkout.resolve(name("l")), directory);
            var path = link.resolve(name("a"));
            if (exists) {
                write(directory.resolve(path.getFileName()));
            }

            assertEquals(List.of(new Refusal(path.toString(), "loopback_only")), refused(path),
                    "a link out of the checkout tells nothing");
        }

        @ParameterizedTest(name = "the target exists: {0}")
        @ValueSource(booleans = {true, false})
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a link out of a chosen directory answers outside_allowed either way")
        void linkOfADirectory(boolean exists) throws Exception {
            var directory = checkout.resolve(name("d"));
            write(directory.resolve(name("a")));
            var target = home.resolve(name("t"));
            if (exists) {
                write(target);
            }
            var link = Files.createSymbolicLink(directory.resolve(name("l")), target);

            assertEquals(List.of(new Refusal(link.toString(), "outside_allowed")), refused(directory),
                    "a dangling link answers like one that leads out");
        }

        @Test
        @DisplayName("matched control: files of the checkout are admitted, a missing one is not_found")
        void ofTheCheckout() throws Exception {
            var file = write(checkout.resolve(name("a")));
            var missing = checkout.resolve(name("m"));

            assertAll(
                    () -> assertInstanceOf(Admitted.class, DocumentsCheck.check(roots,
                                    new Pick(List.of(file), false), Origin.NETWORK_DEVICE),
                            "a file of the checkout is admitted"),
                    () -> assertEquals(List.of(new Refusal(missing.toString(), "not_found")), refused(missing),
                            "inside the checkout the cause is told"));
        }
    }

    @Test
    @DisplayName("a pick that names no path is no pick")
    void emptyPick() {
        List<Path> none = List.of();

        assertThrows(IllegalArgumentException.class, () -> new Pick(none, false),
                "a pick names at least one path");
    }
}
