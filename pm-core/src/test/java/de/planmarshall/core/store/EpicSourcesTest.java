/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The sources of an epic in its ledger (Filesystem Layout § The Source Directory; Store Schemas § Epic Header): the
 * header's source list with its one digest rule, the reader that verifies every file against the manifest, and the
 * copy that writes the manifest last. The ids, the content and the instants are generated; the directory name
 * {@code sources}, the kind values and the line format of the digest are contracts.
 */
@EnableGeneratorController
@DisplayName("Epic sources")
class EpicSourcesTest {

    // Fixture paths: the stored files, given to the manifest against their path order
    private static final String FIRST_PATH = "documents/a-design.md";
    private static final String SECOND_PATH = "documents/b-notes.md";

    @TempDir
    Path temp;

    private Instant at;
    private String sourceId;
    private String reference;
    private byte[] first;
    private byte[] second;
    private Path entrySources;
    private Path ledgerDirectory;
    private EpicSources sources;

    @BeforeEach
    void createDirectories() throws IOException {
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        sourceId = "source_" + CoreGenerators.lowerCaseWords(3, 12).next();
        reference = CoreGenerators.lowerCaseWords(3, 12).next();
        first = ("a " + Generators.letterStrings(10, 40).next()).getBytes(UTF_8);
        second = ("b " + Generators.letterStrings(10, 40).next()).getBytes(UTF_8);
        entrySources = Files.createDirectories(temp.resolve("entry").resolve("sources").resolve("documents"))
                .getParent();
        Files.write(entrySources.resolve(FIRST_PATH), first);
        Files.write(entrySources.resolve(SECOND_PATH), second);
        ledgerDirectory = temp.resolve("ledger").resolve("epic-" + CoreGenerators.lowerCaseWords(3, 12).next());
        sources = new EpicSources(ledgerDirectory);
    }

    private static String sha256(byte[] content) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }

    private static SourceFile stored(String path, byte[] content) throws NoSuchAlgorithmException {
        return new SourceFile(path, content.length, sha256(content));
    }

    private Source source(Kind kind, List<SourceFile> files) {
        return new Source(sourceId, kind, reference, "operator", Trust.TRUSTED, files, at, null, null, null);
    }

    /** One documents source of the two files, the second path first. */
    private SourceManifest manifest() throws NoSuchAlgorithmException {
        return new SourceManifest(1, List.of(source(Kind.DOCUMENTS,
                List.of(stored(SECOND_PATH, second), stored(FIRST_PATH, first)))));
    }

    @Nested
    @DisplayName("the header's source list")
    class HeaderSources {

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = Kind.class, mode = EnumSource.Mode.EXCLUDE, names = "EPIC_ROW")
        @DisplayName("gives a source its id, kind and digest, and its reference unless the schema says null")
        void listsASource(Kind kind) throws Exception {
            // Contract: the header's schema gives a description and the local changes no reference
            var referenced = kind != Kind.DESCRIPTION && kind != Kind.LOCAL_CHANGES;
            var manifest = new SourceManifest(1, List.of(source(kind, List.of(stored(FIRST_PATH, first)))));

            var listed = EpicSources.headerSources(manifest);

            assertAll(
                    () -> assertEquals(1, listed.size(), "the list should hold the one source"),
                    () -> assertEquals(sourceId, listed.getFirst().sourceId(), "the source should keep its id"),
                    () -> assertEquals(EpicHeader.SourceKind.valueOf(kind.name()), listed.getFirst().kind(),
                            "the source should keep its kind"),
                    () -> assertEquals(referenced ? reference : null, listed.getFirst().reference(),
                            "the reference should follow the header's schema"),
                    () -> assertTrue(listed.getFirst().digest().matches("[0-9a-f]{64}"),
                            "the digest should be 64 hexadecimal digits"));
        }

        @Test
        @DisplayName("every source kind of the header is the kind of some source of a manifest")
        void producesEveryHeaderKind() throws Exception {
            var produced = EnumSet.noneOf(EpicHeader.SourceKind.class);
            for (var kind : EnumSet.complementOf(EnumSet.of(Kind.EPIC_ROW))) {
                var manifest = new SourceManifest(1, List.of(source(kind, List.of(stored(FIRST_PATH, first)))));
                produced.add(EpicSources.headerSources(manifest).getFirst().kind());
            }

            assertEquals(EnumSet.allOf(EpicHeader.SourceKind.class), produced,
                    "every header kind should come from a manifest kind");
        }

        @Test
        @DisplayName("lists the sources in the order of the manifest, a description without a reference")
        void keepsTheOrderOfTheManifest() throws Exception {
            var description = new Source(sourceId + "_d", Kind.DESCRIPTION, "the operator", "operator",
                    Trust.TRUSTED, List.of(stored("description-1.md", first)), at, null, null, null);
            var issue = new Source(sourceId + "_i", Kind.ISSUE, reference, "forge", Trust.UNTRUSTED,
                    List.of(stored("issue.md", second)), at, Verdict.CLEAN, null, null);

            var listed = EpicSources.headerSources(new SourceManifest(2, List.of(issue, description)));

            assertAll(
                    () -> assertEquals(List.of(sourceId + "_i", sourceId + "_d"),
                            listed.stream().map(EpicHeader.Source::sourceId).toList(),
                            "the list should keep the manifest's order"),
                    () -> assertEquals(reference, listed.get(0).reference(),
                            "an issue should keep its reference"),
                    () -> assertNull(listed.get(1).reference(), "a description should carry no reference"));
        }

        @Test
        @DisplayName("the digest is the SHA-256 over the lines '<sha256>  <path>\\n' in the order of the paths")
        void digestRule() throws Exception {
            var expected = sha256((sha256(first) + "  " + FIRST_PATH + "\n" + sha256(second) + "  " + SECOND_PATH
                    + "\n").getBytes(UTF_8));

            var listed = EpicSources.headerSources(manifest());

            assertEquals(expected, listed.getFirst().digest(), "the digest should follow the documented rule");
        }

        @Test
        @DisplayName("the digest of a source of one file is the same rule, not the file's own digest")
        void digestOfOneFile() throws Exception {
            var expected = sha256((sha256(first) + "  " + FIRST_PATH + "\n").getBytes(UTF_8));

            var listed = EpicSources.headerSources(
                    new SourceManifest(1, List.of(source(Kind.DOCUMENTS, List.of(stored(FIRST_PATH, first))))));

            assertEquals(expected, listed.getFirst().digest(), "one file should follow the same line rule");
        }

        @Test
        @DisplayName("the digest changes with a file's content, with its name and with its presence")
        void digestChanges() throws Exception {
            var digest = EpicSources.headerSources(manifest()).getFirst().digest();
            var changed = (new String(second, UTF_8) + "!").getBytes(UTF_8);

            var otherContent = EpicSources.headerSources(new SourceManifest(1, List.of(source(Kind.DOCUMENTS,
                    List.of(stored(SECOND_PATH, changed), stored(FIRST_PATH, first)))))).getFirst().digest();
            var otherName = EpicSources.headerSources(new SourceManifest(1, List.of(source(Kind.DOCUMENTS,
                    List.of(stored(SECOND_PATH + "x", second), stored(FIRST_PATH, first)))))).getFirst().digest();
            var oneFile = EpicSources.headerSources(new SourceManifest(1, List.of(source(Kind.DOCUMENTS,
                    List.of(stored(FIRST_PATH, first)))))).getFirst().digest();

            assertAll(
                    () -> assertNotEquals(digest, otherContent, "another content should change the digest"),
                    () -> assertNotEquals(digest, otherName, "another file name should change the digest"),
                    () -> assertNotEquals(digest, oneFile, "a missing file should change the digest"));
        }

        @Test
        @DisplayName("an epic's queue row is refused: it starts a plan and never an epic")
        void refusesAnEpicRow() throws Exception {
            var manifest = new SourceManifest(1, List.of(source(Kind.EPIC_ROW, List.of(stored(FIRST_PATH, first)))));

            var refusal = assertThrows(IllegalArgumentException.class, () -> EpicSources.headerSources(manifest),
                    "a queue row should be no source of an epic");

            assertTrue(refusal.getMessage().contains(sourceId), "the refusal should name the source");
        }
    }

    @Nested
    @DisplayName("the reader")
    class Reader {

        @Test
        @DisplayName("the source directory is 'sources' below the ledger directory")
        void directory() {
            assertEquals(ledgerDirectory.resolve("sources"), sources.directory(),
                    "the directory should be sources/ of the ledger");
        }

        @Test
        @DisplayName("a ledger without sources reads as empty, whether or not its directory exists")
        void readsNoSources() throws Exception {
            var absent = sources.read();
            Files.createDirectories(ledgerDirectory.resolve("sources"));

            var emptyDirectory = sources.read();

            assertAll(
                    () -> assertEquals(Optional.empty(), absent, "an absent ledger should read as no sources"),
                    () -> assertEquals(Optional.empty(), emptyDirectory,
                            "an empty source directory should read as none"));
        }

        @Test
        @DisplayName("a 'sources' that is a regular file refuses the read: it is no directory")
        void refusesARegularFileAsTheDirectory() throws Exception {
            Files.createDirectories(ledgerDirectory);
            Files.writeString(ledgerDirectory.resolve("sources"), Generators.letterStrings(10, 40).next(), UTF_8);

            var refusal = assertThrows(StoreRefusal.class, sources::read,
                    "a file as the source directory should refuse");

            assertTrue(refusal.getMessage().contains("is no directory"),
                    "the refusal should say it is no directory");
        }

        @Test
        @DisplayName("a copied ledger reads as the manifest, and a new reader returns the bytes of every file")
        void readsTheCopy() throws Exception {
            var manifest = manifest();

            var copied = sources.copy(entrySources, manifest);

            var restarted = new EpicSources(ledgerDirectory);
            assertAll(
                    () -> assertEquals(2, copied, "the copy should count the manifest's files"),
                    () -> assertEquals(Optional.of(manifest), restarted.read(),
                            "the ledger should read as the manifest"),
                    () -> assertArrayEquals(first, restarted.content(stored(FIRST_PATH, first)),
                            "the reader should return the first file's bytes"),
                    () -> assertArrayEquals(second, restarted.content(stored(SECOND_PATH, second)),
                            "the reader should return the second file's bytes"),
                    () -> assertArrayEquals(SourceManifestCodec.write(manifest),
                            Files.readAllBytes(ledgerDirectory.resolve("sources/sources.json")),
                            "the manifest should be written into the ledger"));
        }

        @Test
        @DisplayName("a file changed after the copy refuses the read and the file's content")
        void refusesATamperedFile() throws Exception {
            var manifest = manifest();
            sources.copy(entrySources, manifest);
            Files.writeString(ledgerDirectory.resolve("sources").resolve(FIRST_PATH),
                    Generators.letterStrings(50, 60).next(), UTF_8);
            var tampered = stored(FIRST_PATH, first);

            var refusal = assertThrows(StoreRefusal.class, sources::read, "a tampered file should refuse the read");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains("differs from its manifest entry"),
                            "the refusal should name the difference"),
                    () -> assertThrows(StoreRefusal.class, () -> sources.content(tampered),
                            "the tampered file's content should be refused"),
                    () -> assertArrayEquals(second, sources.content(stored(SECOND_PATH, second)),
                            "an untouched file should still be returned"));
        }

        @Test
        @DisplayName("a file of the same size and another content refuses the read by its digest")
        void refusesASameSizeChange() throws Exception {
            sources.copy(entrySources, manifest());
            var flipped = first.clone();
            flipped[0] = (byte) (flipped[0] == 'z' ? 'y' : 'z');
            Files.write(ledgerDirectory.resolve("sources").resolve(FIRST_PATH), flipped);

            assertThrows(StoreRefusal.class, sources::read, "a changed digest should refuse the read");
        }

        @Test
        @DisplayName("a file the manifest names that is gone from the ledger refuses the read")
        void refusesAMissingFile() throws Exception {
            sources.copy(entrySources, manifest());
            Files.delete(ledgerDirectory.resolve("sources").resolve(SECOND_PATH));

            assertThrows(StoreRefusal.class, sources::read, "a missing file should refuse the read");
        }

        @Test
        @DisplayName("a file of the ledger the manifest does not name refuses the read, naming it")
        void refusesAnUnnamedFile() throws Exception {
            sources.copy(entrySources, manifest());
            var unnamed = CoreGenerators.lowerCaseWords(3, 12).next() + ".md";
            Files.writeString(ledgerDirectory.resolve("sources").resolve(unnamed),
                    Generators.letterStrings(10, 40).next(), UTF_8);

            var refusal = assertThrows(StoreRefusal.class, sources::read, "an unnamed file should refuse the read");

            assertTrue(refusal.getMessage().contains(unnamed), "the refusal should name the unnamed file");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a link in the ledger's sources refuses the read, although its target has the manifest's content")
        void refusesALink() throws Exception {
            sources.copy(entrySources, manifest());
            var copied = ledgerDirectory.resolve("sources").resolve(FIRST_PATH);
            Files.delete(copied);
            Files.createSymbolicLink(copied, entrySources.resolve(FIRST_PATH));

            var refusal = assertThrows(StoreRefusal.class, sources::read, "a linked file should refuse the read");

            assertTrue(refusal.getMessage().contains("symbolic link"), "the refusal should name the link");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a source directory that is a link refuses the read")
        void refusesALinkedDirectory() throws Exception {
            var elsewhere = new EpicSources(temp.resolve("elsewhere"));
            elsewhere.copy(entrySources, manifest());
            Files.createDirectories(ledgerDirectory);
            Files.createSymbolicLink(ledgerDirectory.resolve("sources"), elsewhere.directory());

            var refusal = assertThrows(StoreRefusal.class, sources::read, "a linked directory should refuse");

            assertTrue(refusal.getMessage().contains("symbolic link"), "the refusal should name the link");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a source directory that is a link to an empty directory refuses the read, with no manifest there")
        void refusesALinkToAnEmptyDirectory() throws Exception {
            var empty = Files.createDirectory(temp.resolve("empty-" + CoreGenerators.lowerCaseWords(3, 12).next()));
            Files.createDirectories(ledgerDirectory);
            Files.createSymbolicLink(ledgerDirectory.resolve("sources"), empty);

            var refusal = assertThrows(StoreRefusal.class, sources::read,
                    "a link to an empty directory should refuse");

            assertTrue(refusal.getMessage().contains("symbolic link"), "the refusal should name the link");
        }
    }

    @Nested
    @DisplayName("the copy")
    class Copy {

        @Test
        @DisplayName("a file of the entry that differs from its manifest entry refuses, and no manifest is written")
        void refusesADifferingEntryFile() throws Exception {
            var manifest = manifest();
            Files.writeString(entrySources.resolve(FIRST_PATH), Generators.letterStrings(50, 60).next(), UTF_8);

            assertThrows(StoreRefusal.class, () -> sources.copy(entrySources, manifest),
                    "a differing entry file should refuse the copy");

            assertAll(
                    () -> assertFalse(Files.exists(ledgerDirectory.resolve("sources/sources.json")),
                            "the manifest is written last, so it is absent"),
                    () -> assertEquals(Optional.empty(), sources.read(),
                            "a ledger without a manifest reads as no sources"));
        }

        @Test
        @DisplayName("a differing file that is the second of the manifest refuses before the first is placed")
        void refusesBeforeTheFirstFileIsPlaced() throws Exception {
            var manifest = manifest();
            // FIRST_PATH is the second file in the order of the manifest, SECOND_PATH the first and unchanged
            Files.writeString(entrySources.resolve(FIRST_PATH), Generators.letterStrings(50, 60).next(), UTF_8);

            assertThrows(StoreRefusal.class, () -> sources.copy(entrySources, manifest),
                    "a differing second file should refuse the copy");

            List<Path> placed;
            try (var walk = Files.walk(ledgerDirectory)) {
                placed = walk.filter(file -> !Files.isDirectory(file)).toList();
            }
            assertEquals(List.of(), placed, "no file is placed before every file verified");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a link named as the staging file '.sources-staged.tmp' is never written through and is removed")
        void neverStagesThroughALink() throws Exception {
            var manifest = manifest();
            var outsideContent = Generators.letterStrings(10, 40).next().getBytes(UTF_8);
            var outside = Files.write(temp.resolve(CoreGenerators.lowerCaseWords(3, 12).next()), outsideContent);
            Files.createDirectories(ledgerDirectory);
            // Contract literal: the name the copy stages every file under, in the ledger directory
            var staged = Files.createSymbolicLink(ledgerDirectory.resolve(".sources-staged.tmp"), outside);

            var copied = sources.copy(entrySources, manifest);

            assertAll(
                    () -> assertEquals(2, copied, "the copy should count the manifest's files"),
                    () -> assertArrayEquals(outsideContent, Files.readAllBytes(outside),
                            "the file outside the ledger is unchanged"),
                    () -> assertFalse(Files.exists(staged, LinkOption.NOFOLLOW_LINKS),
                            "no link of the staging name remains"),
                    () -> assertFalse(Files.isSymbolicLink(ledgerDirectory.resolve("sources").resolve(SECOND_PATH)),
                            "the first placed file is no link"),
                    () -> assertEquals(Optional.of(manifest), sources.read(),
                            "the ledger should read as the manifest"));
        }

        @Test
        @DisplayName("a second copy over the same ledger keeps it and reads as the manifest")
        void isRepeatable() throws Exception {
            var manifest = manifest();
            sources.copy(entrySources, manifest);

            var repeated = new EpicSources(ledgerDirectory).copy(entrySources, manifest);

            assertAll(
                    () -> assertEquals(2, repeated, "the repetition should count the manifest's files"),
                    () -> assertEquals(Optional.of(manifest), sources.read(),
                            "the repeated ledger should read as the manifest"));
        }

        @Test
        @DisplayName("files in nested directories (documents/1/a/b.txt) are copied, and a repeated copy keeps them")
        void copiesNestedDirectoriesRepeatably() throws Exception {
            // Fixture paths: two files at different depths below documents/1, beside the two of the fixture
            var deep = "documents/1/a/b.txt";
            var shallow = "documents/1/c.txt";
            Files.createDirectories(entrySources.resolve(deep).getParent());
            Files.write(entrySources.resolve(deep), first);
            Files.write(entrySources.resolve(shallow), second);
            var manifest = new SourceManifest(1, List.of(source(Kind.DOCUMENTS, List.of(stored(deep, first),
                    stored(shallow, second), stored(SECOND_PATH, second), stored(FIRST_PATH, first)))));

            var copied = sources.copy(entrySources, manifest);
            var repeated = new EpicSources(ledgerDirectory).copy(entrySources, manifest);

            assertAll(
                    () -> assertEquals(4, copied, "the copy should count the manifest's files"),
                    () -> assertEquals(4, repeated, "the repetition should count the same files"),
                    () -> assertArrayEquals(first, Files.readAllBytes(ledgerDirectory.resolve("sources")
                            .resolve(deep)), "the deepest file should be in the ledger"),
                    () -> assertArrayEquals(second, sources.content(stored(shallow, second)),
                            "the file above it should be in the ledger"),
                    () -> assertEquals(Optional.of(manifest), sources.read(),
                            "the nested ledger should read as the manifest"));
        }
    }
}
