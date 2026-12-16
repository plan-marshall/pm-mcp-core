/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.corpus.sources;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.corpus.sources.log.CorpusSourcesLogMessages;
import de.planmarshall.corpus.sources.log.CorpusSourcesLogMessages.ERROR;
import de.planmarshall.corpus.sources.log.CorpusSourcesLogMessages.WARN;
import de.planmarshall.corpus.sources.ImportResult.CoveredSource;
import de.planmarshall.corpus.sources.ImportResult.MissedSource;
import de.planmarshall.corpus.sources.ImportResult.Reason;
import de.planmarshall.corpus.sources.ImportResult.Verdict;
import de.planmarshall.core.role.corpus.ImportedItem.Grading;
import de.planmarshall.core.role.corpus.ImportedItem.GradingMethod;
import de.planmarshall.core.role.corpus.ImportedItem.Origin;
import de.planmarshall.core.role.corpus.ImportedItem.Review;
import de.planmarshall.core.role.corpus.ImportedItem.ReviewStatus;
import de.planmarshall.core.role.corpus.ImportedItem.RubricItem;
import de.planmarshall.core.role.corpus.ImportedItem.Target;
import de.planmarshall.corpus.sources.SourceManifest.FetchKind;
import de.planmarshall.corpus.sources.SourceManifest.SourceFile;
import de.planmarshall.corpus.sources.SourceOverlay.Row;
import de.planmarshall.core.role.corpus.ImportedItem;
import de.planmarshall.core.role.corpus.ImportedItemCodec;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.CorpusValidator;
import de.planmarshall.core.role.corpus.CorpusViolation;

/**
 * The import of the corpus sources (PM-WORK-6, PM-TEST-6), over a temporary corpus root and cache root with in-test
 * fakes of {@link SourceRepository} and {@link LfsObjectSource}: two sources, {@code alpha} with a plain CSV file and
 * {@code beta} with a JSON Lines file stored in Git LFS.
 * <p>
 * A complete run yields valid items and {@link Verdict#COMPLETE}; a file or object that fails its hash makes the
 * import {@link Verdict#FAILED} while the other source's items are still generated; an unreachable source or a missing
 * pin makes it {@link Verdict#PARTIAL} and names the missed source. Nothing is ever written below the corpus root.
 */
// The contract of this class is the CSV and JSON Lines documents under test, their ids and the refusal texts, and the
// manifests' repository, commit and licence values.
@EnableTestLogger
@DisplayName("Corpus import")
class CorpusImportTest {

    private static final LocalDate CREATED = LocalDate.of(2026, 10, 14);
    private static final URI ALPHA_REPOSITORY = URI.create("https://github.com/example/alpha");
    private static final URI BETA_REPOSITORY = URI.create("https://github.com/example/beta");
    private static final String ALPHA_COMMIT = "1".repeat(40);
    private static final String BETA_COMMIT = "2".repeat(40);
    private static final String ALPHA_FILE = "data/test.csv";
    private static final String BETA_FILE = "data/rows.jsonl";
    private static final byte[] CSV = """
            question_id,question,subject,option_a,option_b
            q-1,Is the sky blue?,weather,yes,no
            q-2,Is water dry?,physics,no,yes
            """.getBytes(UTF_8);
    private static final byte[] JSONL = """
            {"diff":"rename the field"}
            {"diff":"drop the null check"}
            """.getBytes(UTF_8);
    private static final String ALPHA_Q1 = "screening/alpha/q-1.json";
    private static final String ALPHA_Q2 = "screening/alpha/q-2.json";
    private static final String BETA_D2 = "review/beta/d-2.json";
    private static final JsonValue ANSWER_SCHEMA = JsonValue.parse("{\"type\": \"object\"}".getBytes(UTF_8));

    @TempDir
    Path base;

    private Path corpusRoot;
    private Path cacheRoot;
    private FakeRepository repository;
    private FakeLfs lfs;

    @BeforeEach
    void corpus() throws IOException {
        corpusRoot = base.resolve("corpus");
        cacheRoot = base.resolve("cache");
        repository = new FakeRepository();
        lfs = new FakeLfs();
        writeSource(new SourceManifest("alpha", ALPHA_REPOSITORY, ALPHA_COMMIT, "CC-BY-4.0", FetchKind.GIT,
                        List.of(new SourceFile(ALPHA_FILE, Sha256.hex(CSV), false))),
                new SourceOverlay("alpha", ALPHA_FILE, "question_id", CREATED,
                        List.of(closedRow("q-1", "{question}"), closedRow("q-2", "{question}"))));
        writeSource(new SourceManifest("beta", BETA_REPOSITORY, BETA_COMMIT, "MIT", FetchKind.GIT,
                        List.of(new SourceFile(BETA_FILE, Sha256.hex(JSONL), true))),
                new SourceOverlay("beta", BETA_FILE, null, CREATED, List.of(openRow("2", "review/beta", "d-2"))));
        repository.files.put("alpha:" + ALPHA_FILE, CSV);
        repository.files.put("beta:" + BETA_FILE, new LfsPointer(Sha256.hex(JSONL), JSONL.length).toBytes());
        lfs.objects.put(Sha256.hex(JSONL), JSONL);
    }

    private static Row closedRow(String key, String question) {
        return closedRow(key, question, "screening/alpha", key);
    }

    private static Row closedRow(String key, String question, String topic) {
        return closedRow(key, question, topic, key);
    }

    private static Row closedRow(String key, String question, String topic, String slug) {
        return closedRow(key, question, topic, slug, null, null);
    }

    private static Row closedRow(String key, String question, String topic, String slug, String group,
            String contamination) {
        return new Row(key, slug, topic, "screening", "closed question " + key, List.of("imported"), group,
                question, "Subject: {subject}", List.of("{option_a}", "{option_b}"), ANSWER_SCHEMA,
                new Target("{option_a}", "the first option holds", List.of(), List.of(), false),
                new Grading(GradingMethod.EXACT_CHOICE, null, null), new Review(ReviewStatus.DRAFT, null, null, null),
                contamination);
    }

    private static Row openRow(String key, String topic, String slug) {
        return new Row(key, slug, topic, "review", "open question " + key, List.of(), null, "Review: {diff}", "",
                null, ANSWER_SCHEMA,
                new Target(null, "one defect", List.of(), List.of(new RubricItem("d1", "the null check")), false),
                new Grading(GradingMethod.RUBRIC_ITEMS, null, null), new Review(ReviewStatus.DRAFT, null, null, null),
                null);
    }

    private void writeSource(SourceManifest manifest, SourceOverlay overlay) throws IOException {
        writeSource(manifest.name(), SourceManifestCodec.write(manifest), SourceOverlayCodec.write(overlay));
    }

    /** Writes the documents of a source as given; a {@code null} document is left out. */
    private void writeSource(String directoryName, byte[] manifest, byte[] overlay) throws IOException {
        var directory = corpusRoot.resolve(CorpusImport.SOURCES).resolve(directoryName);
        Files.createDirectories(directory);
        Files.deleteIfExists(directory.resolve(CorpusImport.MANIFEST));
        Files.deleteIfExists(directory.resolve(CorpusImport.OVERLAY));
        if (manifest != null) {
            Files.write(directory.resolve(CorpusImport.MANIFEST), manifest);
        }
        if (overlay != null) {
            Files.write(directory.resolve(CorpusImport.OVERLAY), overlay);
        }
    }

    private static SourceManifest alphaManifest(String file, byte[] content) {
        return new SourceManifest("alpha", ALPHA_REPOSITORY, ALPHA_COMMIT, "CC-BY-4.0", FetchKind.GIT,
                List.of(new SourceFile(file, Sha256.hex(content), false)));
    }

    /**
     * @param repository the repository of a source
     * @return the fetch kind of the source: a Hugging Face dataset is fetched over HTTPS, any other over git
     */
    private static FetchKind fetchKind(URI repository) {
        return "huggingface.co".equals(repository.getHost()) ? FetchKind.HUGGINGFACE : FetchKind.GIT;
    }

    private ImportResult run() {
        return new CorpusImport(repository, lfs).run(corpusRoot, cacheRoot);
    }

    private Path items() {
        return cacheRoot.resolve(CorpusImport.ITEMS);
    }

    /** @return the item files below the cache root, relative to its items directory */
    private Set<String> itemFiles() throws IOException {
        if (!Files.isDirectory(items())) {
            return Set.of();
        }
        try (Stream<Path> files = Files.walk(items())) {
            return files.filter(Files::isRegularFile).map(file -> items().relativize(file).toString())
                    .collect(Collectors.toCollection(TreeSet::new));
        }
    }

    private ImportedItem item(String relative) throws IOException {
        var file = items().resolve(relative);
        var document = Files.readAllBytes(file);
        var text = new String(document, UTF_8);
        var violations = ItemGeneratorTest.violations(document).stream()
                .map(violation -> violation + " in " + text).toList();
        assertEquals(List.of(), violations, "the imported item has no schema violation");
        return ImportedItemCodec.read(file, document);
    }

    /** @return every entry below the root with the SHA-256 of a file, so a write below it changes the snapshot */
    private static Map<String, String> snapshot(Path root) throws IOException {
        var entries = new TreeMap<String, String>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (var entry : walk.toList()) {
                entries.put(root.relativize(entry).toString(),
                        Files.isRegularFile(entry) ? Sha256.hex(Files.readAllBytes(entry)) : "directory");
            }
        }
        return entries;
    }

    @Nested
    @DisplayName("a complete run")
    class Complete {

        @Test
        @DisplayName("covers both sources, writes their items and is COMPLETE")
        void complete() {
            var result = run();

            assertAll(
                    () -> assertEquals(Verdict.COMPLETE, result.verdict(), "the run verdict is COMPLETE"),
                    () -> assertEquals(List.of(new CoveredSource("alpha", 2), new CoveredSource("beta", 1)),
                            result.covered(), "both sources are covered with their counts"),
                    () -> assertEquals(List.of(), result.missed(), "no source row is missed"),
                    () -> assertEquals(3, result.items(), "three items are generated"),
                    () -> assertEquals(Set.of(ALPHA_Q1, ALPHA_Q2, BETA_D2), itemFiles(),
                            "the three item files are written"));
            LogAsserts.assertLogMessagePresent(TestLogLevel.INFO,
                    CorpusSourcesLogMessages.INFO.CORPUS_SOURCE_IMPORTED.format("alpha", 2));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, CorpusImport.class);
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.ERROR, CorpusImport.class);
        }

        @Test
        @DisplayName("writes the item of a slug at its bound of 250 as a file name of 255 bytes")
        void slugAtItsBound() throws Exception {
            var slug = "b".repeat(250);
            writeSource(alphaManifest(ALPHA_FILE, CSV), new SourceOverlay("alpha", ALPHA_FILE, "question_id",
                    CREATED, List.of(closedRow("q-1", "{question}", "aaaaa", slug))));

            var result = run();

            var written = "aaaaa/" + slug + ".json";
            assertAll(
                    () -> assertEquals(Verdict.COMPLETE, result.verdict(), "the slug at its bound imports"),
                    () -> assertEquals(Set.of(written, BETA_D2), itemFiles(), "the item of the slug is written"),
                    () -> assertEquals(255, Path.of(written).getFileName().toString().length(),
                            "the file name has 255 characters"),
                    () -> assertEquals("aaaaa/" + slug, item(written).id(), "the item keeps the composed id"));
        }

        @Test
        @DisplayName("generates a valid item from the plain file, naming its row")
        void plainFileItem() throws Exception {
            run();

            var item = item(ALPHA_Q2);

            assertAll(
                    () -> assertEquals("screening/alpha/q-2", item.id(), "the item id is screening/alpha/q-2"),
                    () -> assertEquals("Is water dry?", item.input().question(),
                            "the question is read from the plain row"),
                    () -> assertEquals("Subject: physics", item.input().facts(), "the facts hold Subject: physics"),
                    () -> assertEquals(List.of("no", "yes"), item.input().choices(), "the choices are no and yes"),
                    () -> assertEquals("no", item.target().answer(), "the target answer is no"),
                    () -> assertEquals(new Origin(ALPHA_REPOSITORY, ALPHA_COMMIT, ALPHA_FILE, 3),
                            item.provenance().origin(), "the origin names the plain CSV file"),
                    () -> assertEquals(ItemGenerator.CANARY, item.canary(), "the item carries the generator canary"));
        }

        @Test
        @DisplayName("generates a valid item from the LFS object, not from its pointer")
        void lfsObjectItem() throws Exception {
            run();

            var item = item(BETA_D2);

            assertAll(
                    () -> assertEquals("review/beta/d-2", item.id(), "the LFS item id is review/beta/d-2"),
                    () -> assertEquals("Review: drop the null check", item.input().question(),
                            "the question comes from the LFS object"),
                    () -> assertEquals(new Origin(BETA_REPOSITORY, BETA_COMMIT, BETA_FILE, 2),
                            item.provenance().origin(), "the origin names the LFS object"),
                    () -> assertEquals(List.of(BETA_REPOSITORY), lfs.asked,
                            "the LFS object is fetched, not its pointer"));
        }

        @Test
        @DisplayName("one source row selected by three overlay rows with distinct ids generates three items on it")
        void repeatedRowSelection() throws Exception {
            writeSource(alphaManifest(ALPHA_FILE, CSV), new SourceOverlay("alpha", ALPHA_FILE, "question_id", CREATED,
                    List.of(closedRow("q-1", "{question}", "screening/alpha", "q-a"),
                            closedRow("q-1", "{question}", "screening/alpha", "q-b"),
                            closedRow("q-1", "{question}", "screening/alpha", "q-c"))));

            var result = run();

            assertAll(
                    () -> assertEquals(Verdict.COMPLETE, result.verdict(), "one row selected three times is COMPLETE"),
                    () -> assertEquals(Set.of("screening/alpha/q-a.json", "screening/alpha/q-b.json",
                                    "screening/alpha/q-c.json", BETA_D2), itemFiles(),
                            "the three overlay ids give three items"),
                    () -> assertEquals(new Origin(ALPHA_REPOSITORY, ALPHA_COMMIT, ALPHA_FILE, 2),
                            item("screening/alpha/q-a.json").provenance().origin(),
                            "the first item names the row at line 2"),
                    () -> assertEquals(new Origin(ALPHA_REPOSITORY, ALPHA_COMMIT, ALPHA_FILE, 2),
                            item("screening/alpha/q-b.json").provenance().origin(),
                            "the second item names the row at line 2"),
                    () -> assertEquals(new Origin(ALPHA_REPOSITORY, ALPHA_COMMIT, ALPHA_FILE, 2),
                            item("screening/alpha/q-c.json").provenance().origin(),
                            "the third item names the row at line 2"));
        }

        @Test
        @DisplayName("items of one source row share a group and name each other in their contamination notes")
        void groupAndContamination() throws Exception {
            var group = "alpha/q-1";
            writeSource(alphaManifest(ALPHA_FILE, CSV), new SourceOverlay("alpha", ALPHA_FILE, "question_id", CREATED,
                    List.of(closedRow("q-1", "{question}", "screening/alpha", "q-a", group,
                            "shares its question with screening/alpha/q-b"),
                            closedRow("q-1", "{question}", "screening/alpha", "q-b", group,
                                    "shares its question with screening/alpha/q-a"),
                            closedRow("q-2", "{question}", "screening/alpha", "q-2"))));

            var result = run();

            var first = item("screening/alpha/q-a.json");
            var second = item("screening/alpha/q-b.json");
            var alone = item(ALPHA_Q2);
            assertAll(
                    () -> assertEquals(Verdict.COMPLETE, result.verdict(), "the import of a grouped row is COMPLETE"),
                    () -> assertEquals(group, first.group(), "the first item carries the group"),
                    () -> assertEquals(group, second.group(), "the second item carries the group"),
                    () -> assertEquals("shares its question with " + second.id(), first.contamination(),
                            "the first note names the second item"),
                    () -> assertEquals("shares its question with " + first.id(), second.contamination(),
                            "the second note names the first item"),
                    () -> assertEquals(first.provenance().origin(), second.provenance().origin(),
                            "both items share one origin"),
                    () -> assertNull(alone.group(), "an item outside the group has none"),
                    () -> assertNull(alone.contamination(), "an item outside the group has no note"),
                    () -> assertFalse(Files.readString(items().resolve(ALPHA_Q2)).contains("\"group\""),
                            "an item without the members does not write them"));
        }

        @Test
        @DisplayName("an overlay row's answer schema reaches the written item's input")
        void answerSchemaReachesTheItem() throws Exception {
            run();

            assertEquals(ANSWER_SCHEMA, item(ALPHA_Q1).input().answerSchema(),
                    "the overlay answer schema reaches the item");
        }

        @Test
        @DisplayName("writes nothing below the corpus root, and hands the repository only the cache root")
        void corpusRootUntouched() throws Exception {
            var before = snapshot(corpusRoot);

            run();

            assertAll(
                    () -> assertEquals(before, snapshot(corpusRoot), "the corpus root is unchanged"),
                    () -> assertEquals(Set.of(cacheRoot.toAbsolutePath().normalize()), repository.cacheRoots,
                            "the repository gets only the cache root"));
        }

        @Test
        @DisplayName("replaces the items of an earlier import")
        void replacesEarlierItems() throws Exception {
            var stale = items().resolve("old/topic/gone.json");
            Files.createDirectories(stale.getParent());
            Files.writeString(stale, "{}");

            run();

            assertAll(
                    () -> assertFalse(Files.exists(stale), "the item of the earlier import is gone"),
                    () -> assertEquals(Set.of(ALPHA_Q1, ALPHA_Q2, BETA_D2), itemFiles(),
                            "only the new item files remain"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"without sources directory", "with an empty sources directory"})
        @DisplayName("an existing corpus root without sources imports nothing and is COMPLETE")
        void noSources(String variant) throws Exception {
            var empty = Files.createDirectories(base.resolve("empty"));
            if (variant.startsWith("with")) {
                Files.createDirectories(empty.resolve(CorpusImport.SOURCES));
            }

            var result = new CorpusImport(repository, lfs).run(empty, cacheRoot);

            assertAll(
                    () -> assertEquals(Verdict.COMPLETE, result.verdict(), "the empty corpus is COMPLETE"),
                    () -> assertEquals(List.of(), result.covered(), "no source is covered"),
                    () -> assertEquals(List.of(), result.missed(), "no source row is missed"),
                    () -> assertEquals(0, result.items(), "no item file is written"));
        }
    }

    /**
     * A corpus that cannot be read is refused as a whole and is never imported as one without sources: a
     * {@link Verdict#COMPLETE} result for a corpus nothing was read from would qualify a role on nothing.
     */
    @Nested
    @DisplayName("a corpus that cannot be read")
    class Unreadable {

        private Path stale;

        @BeforeEach
        void earlierImport() throws IOException {
            stale = items().resolve("old/topic/kept.json");
            Files.createDirectories(stale.getParent());
            Files.writeString(stale, "{}");
        }

        @Test
        @DisplayName("a corpus root that does not exist is refused, and the earlier items stay")
        void missingRoot() {
            var missing = base.resolve("missing");
            var corpusImport = new CorpusImport(repository, lfs);

            var refusal = assertThrows(UncheckedIOException.class,
                    () -> corpusImport.run(missing, cacheRoot), "a corpus root that does not exist is refused");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains("does not exist"),
                            "the refusal says the corpus root does not exist"),
                    () -> assertInstanceOf(NoSuchFileException.class, refusal.getCause(),
                            "the refusal is caused by the missing root"),
                    () -> assertTrue(Files.exists(stale), "the items of the earlier import stay"),
                    () -> assertEquals(Set.of(), repository.cacheRoots, "no source is fetched"));
        }

        @Test
        @DisplayName("a corpus root that is a file is refused")
        void rootIsFile() throws Exception {
            var file = Files.writeString(base.resolve("corpus.txt"), "no corpus");
            var corpusImport = new CorpusImport(repository, lfs);

            var refusal = assertThrows(UncheckedIOException.class,
                    () -> corpusImport.run(file, cacheRoot), "a corpus root that is a file is refused");

            assertAll(
                    () -> assertInstanceOf(NotDirectoryException.class, refusal.getCause(),
                            "the refusal is caused by the root being a file"),
                    () -> assertTrue(Files.exists(stale), "the items of the earlier import stay"));
        }

        @Test
        @DisplayName("a sources entry that is a file is refused")
        void sourcesIsFile() throws Exception {
            var root = Files.createDirectories(base.resolve("flat"));
            Files.writeString(root.resolve(CorpusImport.SOURCES), "no directory");
            var corpusImport = new CorpusImport(repository, lfs);

            var refusal = assertThrows(UncheckedIOException.class,
                    () -> corpusImport.run(root, cacheRoot), "a sources entry that is a file is refused");

            assertAll(
                    () -> assertInstanceOf(NotDirectoryException.class, refusal.getCause(),
                            "the refusal is caused by sources being a file"),
                    () -> assertTrue(Files.exists(stale), "the items of the earlier import stay"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a sources directory that cannot be listed is refused, and the earlier items stay")
        void unlistableSources() throws Exception {
            var sources = corpusRoot.resolve(CorpusImport.SOURCES);
            var permissions = Files.getPosixFilePermissions(sources);
            Files.setPosixFilePermissions(sources, PosixFilePermissions.fromString("-wx------"));
            try {
                var corpusImport = new CorpusImport(repository, lfs);

                var refusal = assertThrows(UncheckedIOException.class,
                        () -> corpusImport.run(corpusRoot, cacheRoot),
                        "a sources directory that cannot be listed is refused");

                assertAll(
                        () -> assertTrue(refusal.getMessage().contains("cannot be listed"),
                                "the refusal says the sources cannot be listed"),
                        () -> assertTrue(Files.exists(stale), "the items of the earlier import stay"),
                        () -> assertEquals(Set.of(), repository.cacheRoots, "no source is fetched"));
            } finally {
                Files.setPosixFilePermissions(sources, permissions);
            }
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a corpus root whose entries cannot be looked up is refused")
        void unsearchableRoot() throws Exception {
            var permissions = Files.getPosixFilePermissions(corpusRoot);
            Files.setPosixFilePermissions(corpusRoot, PosixFilePermissions.fromString("r--------"));
            try {
                var corpusImport = new CorpusImport(repository, lfs);

                assertThrows(UncheckedIOException.class, () -> corpusImport.run(corpusRoot, cacheRoot),
                        "a corpus root that cannot be searched is refused");

                assertTrue(Files.exists(stale), "the items of the earlier import stay");
            } finally {
                Files.setPosixFilePermissions(corpusRoot, permissions);
            }
        }
    }

    static Stream<Arguments> hashMismatches() {
        return Stream.of(
                Arguments.of("a changed plain file", "alpha", ALPHA_FILE, "beta",
                        (BiConsumer<FakeRepository, FakeLfs>) (repository, lfs) -> repository.files
                                .put("alpha:" + ALPHA_FILE, (new String(CSV, UTF_8) + "q-3,a,b,c,d\n")
                                        .getBytes(UTF_8))),
                Arguments.of("a changed LFS object", "beta", BETA_FILE, "alpha",
                        (BiConsumer<FakeRepository, FakeLfs>) (repository, lfs) -> lfs.objects
                                .put(Sha256.hex(JSONL), "{\"diff\":\"changed\"}\n".getBytes(UTF_8))),
                Arguments.of("an LFS pointer naming another object", "beta", BETA_FILE, "alpha",
                        (BiConsumer<FakeRepository, FakeLfs>) (repository, lfs) -> repository.files
                                .put("beta:" + BETA_FILE, new LfsPointer("c".repeat(64), 1).toBytes())),
                Arguments.of("a plain file where the manifest expects an LFS pointer", "beta", BETA_FILE, "alpha",
                        (BiConsumer<FakeRepository, FakeLfs>) (repository, lfs) -> repository.files
                                .put("beta:" + BETA_FILE, JSONL)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("hashMismatches")
    @DisplayName("a file that fails its hash fails the import, the other source's items are still generated")
    void hashMismatch(String name, String source, String file, String other,
            BiConsumer<FakeRepository, FakeLfs> change) throws Exception {
        change.accept(repository, lfs);
        var before = snapshot(corpusRoot);

        var result = run();

        var missed = result.missed();
        assertAll(
                () -> assertEquals(Verdict.FAILED, result.verdict(), "a hash mismatch fails the import"),
                () -> assertEquals(1, missed.size(), "exactly the one changed source is missed"),
                () -> assertEquals(source, missed.getFirst().name(), "the missed source is named"),
                () -> assertEquals(Reason.HASH_MISMATCH, missed.getFirst().reason(),
                        "the missed reason is the hash mismatch"),
                () -> assertEquals(file, missed.getFirst().file(), "the file the hash covers is named"),
                () -> assertEquals(List.of(other), result.covered().stream().map(CoveredSource::name).toList(),
                        "the other source is still covered"),
                () -> assertTrue(itemFiles().stream().noneMatch(item -> item.contains("/" + source + "/")),
                        "no item of the failed source is written"),
                () -> assertTrue(itemFiles().stream().anyMatch(item -> item.contains("/" + other + "/")),
                        "the items of the other source are written"),
                () -> assertEquals(before, snapshot(corpusRoot), "the corpus root is unchanged"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.ERROR,
                ERROR.CORPUS_SOURCE_HASH_MISMATCH.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.ERROR,
                "Corpus source '%s' fails its hash: file '%s'".formatted(source, file));
    }

    static Stream<Arguments> missedSources() {
        return Stream.of(
                Arguments.of("alpha's repository does not answer", "alpha", Reason.UNREACHABLE, null, "beta",
                        (BiConsumer<FakeRepository, FakeLfs>) (repository, lfs) -> repository.failures.put(
                                "alpha:fetch",
                                SourceFetch.unreachable("https://secret@github.com/example/alpha did not answer"))),
                Arguments.of("alpha's pinned commit is absent", "alpha", Reason.PIN_MISSING, null, "beta",
                        (BiConsumer<FakeRepository, FakeLfs>) (repository, lfs) -> repository.failures.put(
                                "alpha:fetch",
                                SourceFetch.pinMissing("https://secret@github.com/example/alpha has no commit"))),
                Arguments.of("beta's file is absent at the pin", "beta", Reason.PIN_MISSING, BETA_FILE, "alpha",
                        (BiConsumer<FakeRepository, FakeLfs>) (repository, lfs) -> repository.failures.put(
                                "beta:read:" + BETA_FILE,
                                SourceFetch.pinMissing("https://secret@github.com/example/beta has no file"))),
                Arguments.of("beta's LFS endpoint does not answer", "beta", Reason.UNREACHABLE, BETA_FILE, "alpha",
                        (BiConsumer<FakeRepository, FakeLfs>) (repository, lfs) -> lfs.failures.put(BETA_REPOSITORY,
                                SourceFetch.unreachable("https://secret@github.com/example/beta did not answer"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("missedSources")
    @DisplayName("a source that cannot be fetched is missed, the import is PARTIAL and keeps the other items")
    void missedSource(String name, String source, Reason reason, String file, String other,
            BiConsumer<FakeRepository, FakeLfs> failure) throws Exception {
        failure.accept(repository, lfs);
        var before = snapshot(corpusRoot);

        var result = run();

        var missed = result.missed();
        assertAll(
                () -> assertEquals(Verdict.PARTIAL, result.verdict(), "the import is PARTIAL"),
                () -> assertEquals(1, missed.size(), "exactly the one unfetched source is missed"),
                () -> assertEquals(source, missed.getFirst().name(), "the missed source keeps its name"),
                () -> assertEquals(reason, missed.getFirst().reason(), "the missed reason is the expected one"),
                () -> assertEquals(file, missed.getFirst().file(), "the missed file is the expected one"),
                () -> assertTrue(missed.getFirst().detail().startsWith("https://github.com/example/" + source),
                        "the detail starts with the source repository"),
                () -> assertFalse(missed.getFirst().detail().contains("secret"), "the detail carries no credential"),
                () -> assertEquals(List.of(other), result.covered().stream().map(CoveredSource::name).toList(),
                        "the other source's items are kept"),
                () -> assertTrue(itemFiles().stream().noneMatch(item -> item.contains("/" + source + "/")),
                        "no item of the missed source is written"),
                () -> assertTrue(itemFiles().stream().anyMatch(item -> item.contains("/" + other + "/")),
                        "the items of the other source are written"),
                () -> assertEquals(before, snapshot(corpusRoot), "the corpus root stayed untouched"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.CORPUS_SOURCE_MISSED.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                "Corpus source '%s' missed, its items are left out: %s".formatted(source, reason.wireName()));
        LogAsserts.assertNoLogMessagePresent(TestLogLevel.ERROR, CorpusImport.class);
    }

    static Stream<Arguments> unreadableDocuments() {
        var manifest = SourceManifestCodec.write(alphaManifest(ALPHA_FILE, CSV));
        var overlay = SourceOverlayCodec.write(new SourceOverlay("alpha", ALPHA_FILE, "question_id", CREATED,
                List.of(closedRow("q-1", "{question}"))));
        var refused = "{}".getBytes(UTF_8);
        return Stream.of(
                Arguments.of("an absent manifest", null, overlay, "manifest.json cannot be read"),
                Arguments.of("an absent overlay", manifest, null, "overlay.json cannot be read"),
                Arguments.of("a manifest its codec refuses", refused, overlay, "manifest.json"),
                Arguments.of("an overlay its codec refuses", manifest, refused, "overlay.json"));
    }

    static Stream<Arguments> refusedOrigins() {
        return Stream.of(
                Arguments.of("http", "http://example.org/o/r"),
                Arguments.of("user information", "https://user@example.org/o/r"),
                Arguments.of("a query", "https://example.org/o/r?x=1"),
                Arguments.of("a fragment", "https://example.org/o/r#x"),
                Arguments.of("no host", "https:/o/r"),
                Arguments.of("no scheme", "example.org/o/r"));
    }

    /** Runs under a default locale with non-Latin digits, so every number a detail names must be ASCII digits. */
    @Nested
    @ExtendWith(NonLatinDigits.class)
    @DisplayName("a source that does not yield its items")
    class Malformed {

        @Test
        @DisplayName("a template naming a field the row lacks misses the source and fails the import")
        void unknownTemplateField() throws Exception {
            writeSource(new SourceManifest("alpha", ALPHA_REPOSITORY, ALPHA_COMMIT, "CC-BY-4.0", FetchKind.GIT,
                            List.of(new SourceFile(ALPHA_FILE, Sha256.hex(CSV), false))),
                    new SourceOverlay("alpha", ALPHA_FILE, "question_id", CREATED,
                            List.of(closedRow("q-1", "{nothing}"))));

            var result = run();

            assertAll(
                    () -> assertEquals(Verdict.FAILED, result.verdict(), "the import fails as FAILED"),
                    () -> assertEquals(Reason.MALFORMED, result.missed().getFirst().reason(),
                            "the source is missed as MALFORMED"),
                    () -> assertEquals("alpha", result.missed().getFirst().name(), "the missed source is alpha"),
                    () -> assertTrue(result.missed().getFirst().detail().contains("'nothing'"),
                            "the detail names the field the row lacks"),
                    () -> assertEquals(Set.of(BETA_D2), itemFiles(), "only the beta item is written"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    WARN.CORPUS_SOURCE_MISSED.resolveIdentifierString());
        }

        @Test
        @DisplayName("an item id another source generates too misses the later source and fails the import")
        void duplicateItemId() throws Exception {
            writeSource(new SourceManifest("beta", BETA_REPOSITORY, BETA_COMMIT, "MIT", FetchKind.GIT,
                            List.of(new SourceFile(BETA_FILE, Sha256.hex(JSONL), true))),
                    new SourceOverlay("beta", BETA_FILE, null, CREATED,
                            List.of(openRow("2", "screening/alpha", "q-1"))));

            var result = run();

            assertAll(
                    () -> assertEquals(Verdict.FAILED, result.verdict(), "the duplicate item id fails the import"),
                    () -> assertEquals(List.of(new MissedSource("beta", Reason.MALFORMED, null,
                                    "the item 'screening/alpha/q-1' is generated by another source too")), result.missed(),
                            "the item id is claimed by two sources"),
                    () -> assertEquals(Set.of(ALPHA_Q1, ALPHA_Q2), itemFiles(),
                            "the other source's items stay written"));
        }

        @Test
        @DisplayName("an overlay that generates one item id twice still misses the source")
        void repeatedItemId() throws Exception {
            var overlay = new String(SourceOverlayCodec.write(new SourceOverlay("alpha", ALPHA_FILE, "question_id",
                    CREATED, List.of(closedRow("q-1", "{question}"), closedRow("q-2", "{question}")))), UTF_8)
                    .replace("\"id\" : \"q-2\"", "\"id\" : \"q-1\"");
            writeSource("alpha", SourceManifestCodec.write(alphaManifest(ALPHA_FILE, CSV)), overlay.getBytes(UTF_8));

            var result = run();

            assertAll(
                    () -> assertEquals(Verdict.FAILED, result.verdict(), "one item id twice fails the source"),
                    () -> assertEquals("alpha", result.missed().getFirst().name(), "the source alpha is missed"),
                    () -> assertEquals(Reason.MALFORMED, result.missed().getFirst().reason(),
                            "the malformed source is reported"),
                    () -> assertTrue(result.missed().getFirst().detail().contains("generates the item"),
                            "the detail names the item generated twice"),
                    () -> assertEquals(Set.of(BETA_D2), itemFiles(), "only the beta item remains written"));
        }

        @Test
        @DisplayName("a row whose topic and slug compose an id over 256 misses its source only")
        void overLongComposedId() throws Exception {
            var overlay = new String(SourceOverlayCodec.write(new SourceOverlay("alpha", ALPHA_FILE, "question_id",
                    CREATED, List.of(closedRow("q-1", "{question}", "aaaaa", "b".repeat(250))))), UTF_8)
                    .replace("\"topic\" : \"aaaaa\"", "\"topic\" : \"aaaaaa\"");
            writeSource("alpha", SourceManifestCodec.write(alphaManifest(ALPHA_FILE, CSV)), overlay.getBytes(UTF_8));

            var result = run();

            assertAll(
                    () -> assertMalformed(result, "alpha", null,
                            "'topic' and 'id' compose an item id of 257 characters, longer than 256"),
                    () -> assertEquals(List.of("beta"), result.covered().stream().map(CoveredSource::name).toList(),
                            "the other source is still covered"),
                    () -> assertEquals(Set.of(BETA_D2), itemFiles(), "only the beta item is written"));
        }

        @Test
        @DisplayName("a key matching no row is echoed cut to its first 256 characters")
        void echoedKeyIsCut() throws Exception {
            var key = "k".repeat(300);
            var row = new Row(key, "q-1", "screening/alpha", "screening", "closed question", List.of("imported"),
                    null, "{question}", "Subject: {subject}", List.of("{option_a}", "{option_b}"), ANSWER_SCHEMA,
                    new Target("{option_a}", "the first option holds", List.of(), List.of(), false),
                    new Grading(GradingMethod.EXACT_CHOICE, null, null),
                    new Review(ReviewStatus.DRAFT, null, null, null), null);
            writeSource(alphaManifest(ALPHA_FILE, CSV),
                    new SourceOverlay("alpha", ALPHA_FILE, "question_id", CREATED, List.of(row)));

            var result = run();

            var detail = result.missed().getFirst().detail();
            assertAll(
                    () -> assertMalformed(result, "alpha", ALPHA_FILE, "the file has 0 rows whose field 'question_id'"),
                    () -> assertTrue(detail.contains("k".repeat(256)), "the echo keeps the first 256 characters"),
                    () -> assertFalse(detail.contains("k".repeat(257)), "the echo holds no more than 256 characters"));
        }

        @Test
        @DisplayName("a manifest that names another source than its directory misses the source")
        void manifestNamesAnotherSource() throws Exception {
            var gamma = new SourceManifest("gamma", ALPHA_REPOSITORY, ALPHA_COMMIT, "CC-BY-4.0", FetchKind.GIT,
                    List.of(new SourceFile(ALPHA_FILE, Sha256.hex(CSV), false)));
            var overlay = new SourceOverlay("alpha", ALPHA_FILE, "question_id", CREATED,
                    List.of(closedRow("q-1", "{question}")));
            writeSource("alpha", SourceManifestCodec.write(gamma), SourceOverlayCodec.write(overlay));

            var result = run();

            assertMalformed(result, "alpha", null, "the manifest names the source 'gamma' in the directory 'alpha'");
        }

        @Test
        @DisplayName("an overlay that names another source misses the source")
        void overlayNamesAnotherSource() throws Exception {
            writeSource(alphaManifest(ALPHA_FILE, CSV), new SourceOverlay("beta", ALPHA_FILE, "question_id", CREATED,
                    List.of(closedRow("q-1", "{question}"))));

            var result = run();

            assertMalformed(result, "alpha", ALPHA_FILE, "the overlay does not name a file of the source's manifest");
        }

        @Test
        @DisplayName("an overlay that names a file outside the manifest misses the source")
        void overlayNamesAnotherFile() throws Exception {
            writeSource(alphaManifest(ALPHA_FILE, CSV), new SourceOverlay("alpha", "data/other.csv", "question_id",
                    CREATED, List.of(closedRow("q-1", "{question}"))));

            var result = run();

            assertMalformed(result, "alpha", "data/other.csv",
                    "the overlay does not name a file of the source's manifest");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.role.corpus.CorpusImportTest#unreadableDocuments")
        @DisplayName("a manifest or overlay that cannot be read misses the source")
        void unreadableDocument(String name, byte[] manifest, byte[] overlay, String detail) throws Exception {
            writeSource("alpha", manifest, overlay);

            var result = run();

            assertMalformed(result, "alpha", null, detail);
        }

        @Test
        @DisplayName("a source file that is neither JSON Lines nor CSV misses the source")
        void unknownFileKind() throws Exception {
            var file = "data/test.txt";
            writeSource(alphaManifest(file, CSV), new SourceOverlay("alpha", file, "question_id", CREATED,
                    List.of(closedRow("q-1", "{question}"))));
            repository.files.put("alpha:" + file, CSV);

            var result = run();

            assertMalformed(result, "alpha", file, "the file is neither JSON Lines (.jsonl) nor CSV (.csv)");
        }

        @Test
        @DisplayName("a source file its reader refuses misses the source, naming the line")
        void readerRefusal() throws Exception {
            var broken = "question_id,question\n\"q-1,unterminated\n".getBytes(UTF_8);
            writeSource(alphaManifest(ALPHA_FILE, broken), new SourceOverlay("alpha", ALPHA_FILE, "question_id",
                    CREATED, List.of(closedRow("q-1", "{question}"))));
            repository.files.put("alpha:" + ALPHA_FILE, broken);

            var result = run();

            assertMalformed(result, "alpha", ALPHA_FILE, "line 2");
        }

        @ParameterizedTest(name = "position {0}")
        @ValueSource(strings = {"3", "10", "99999999999"})
        @DisplayName("a position beyond the rows of the file misses the source")
        void positionBeyondRows(String position) throws Exception {
            writeSource(new SourceManifest("beta", BETA_REPOSITORY, BETA_COMMIT, "MIT", FetchKind.GIT,
                            List.of(new SourceFile(BETA_FILE, Sha256.hex(JSONL), true))),
                    new SourceOverlay("beta", BETA_FILE, null, CREATED,
                            List.of(openRow(position, "review/beta", "d-x"))));

            var result = run();

            assertMalformed(result, "beta", BETA_FILE, "the file has no row at position " + position);
        }

        @Test
        @DisplayName("the last position of the file still selects its row")
        void lastPosition() {
            var result = run();

            assertAll(
                    () -> assertEquals(Verdict.COMPLETE, result.verdict(), "the last position still selects the row"),
                    () -> assertEquals("Review: drop the null check", item(BETA_D2).input().question(),
                            "the row's question reaches the item"));
        }

        @Test
        @DisplayName("a key no row of the file has misses the source")
        void keyMatchesNoRow() throws Exception {
            writeSource(alphaManifest(ALPHA_FILE, CSV), new SourceOverlay("alpha", ALPHA_FILE, "question_id",
                    CREATED, List.of(closedRow("q-9", "{question}"))));

            var result = run();

            assertMalformed(result, "alpha", ALPHA_FILE, "the file has 0 rows whose field 'question_id' is 'q-9'");
        }

        @Test
        @DisplayName("a key several rows of the file have misses the source")
        void keyMatchesSeveralRows() throws Exception {
            var twice = (new String(CSV, UTF_8) + "q-1,Again?,weather,yes,no\n").getBytes(UTF_8);
            writeSource(alphaManifest(ALPHA_FILE, twice), new SourceOverlay("alpha", ALPHA_FILE, "question_id",
                    CREATED, List.of(closedRow("q-1", "{question}"))));
            repository.files.put("alpha:" + ALPHA_FILE, twice);

            var result = run();

            assertMalformed(result, "alpha", ALPHA_FILE, "the file has 2 rows whose field 'question_id' is 'q-1'");
        }

        /**
         * Python's {@code .}, which the schema's path pattern is written for, crosses every character but {@code \n};
         * a {@code ..} segment behind {@code \r}, U+0085, U+2028 or U+2029 is found, so the manifest is malformed and
         * the import FAILED, never a missing pin and PARTIAL.
         */
        @ParameterizedTest(name = "a path with {0} before a .. segment")
        @ValueSource(strings = {"\\r", "\\u0085", "\\u2028", "\\u2029"})
        @DisplayName("a manifest path hiding a .. segment behind a line separator fails the import as malformed")
        void pathWithLineSeparator(String escape) throws Exception {
            var manifest = new String(SourceManifestCodec.write(alphaManifest(ALPHA_FILE, CSV)), UTF_8)
                    .replace("\"" + ALPHA_FILE + "\"", "\"data" + escape + "/../test.csv\"");
            var overlay = SourceOverlayCodec.write(new SourceOverlay("alpha", ALPHA_FILE, "question_id", CREATED,
                    List.of(closedRow("q-1", "{question}"))));
            writeSource("alpha", manifest.getBytes(UTF_8), overlay);

            var result = run();

            assertMalformed(result, "alpha", null, "'path'");
            assertTrue(new SourceValidator(corpusRoot).validate().stream().anyMatch(violation ->
                            violation.rule() == CorpusViolation.Rule.MANIFEST
                                    && "sources/alpha/manifest.json".equals(violation.subject())),
                    "the validator reports the same manifest");
        }

        private void assertMalformed(ImportResult result, String source, String file, String detail) {
            var missed = result.missed();
            assertAll(
                    () -> assertEquals(Verdict.FAILED, result.verdict(), "a malformed source fails the import"),
                    () -> assertEquals(1, missed.size(), "exactly the one malformed source is missed"),
                    () -> assertEquals(source, missed.getFirst().name(), "the missed source is the one expected"),
                    () -> assertEquals(Reason.MALFORMED, missed.getFirst().reason(),
                            "the source is missed as malformed"),
                    () -> assertEquals(file, missed.getFirst().file(), "the missed file is the one expected"),
                    () -> assertTrue(missed.getFirst().detail().contains(detail),
                            "the detail says why the source is malformed"),
                    () -> assertTrue(itemFiles().stream().noneMatch(item -> item.contains("/" + source + "/")),
                            "no item of the malformed source is written"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    WARN.CORPUS_SOURCE_MISSED.resolveIdentifierString());
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                    "Corpus source '%s' missed, its items are left out: malformed".formatted(source));
        }
    }

    @Nested
    @DisplayName("a source outside GitHub")
    class OtherRepository {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"https://huggingface.co/datasets/example/gamma",
                "https://git.example.org:8443/group/sub/gamma.git", "https://github.com/example/gamma/"})
        @DisplayName("any https repository the manifest accepts imports COMPLETE, its items naming it")
        void importsComplete(String uri) throws Exception {
            var gamma = URI.create(uri);
            writeSource(new SourceManifest("gamma", gamma, ALPHA_COMMIT, "CC-BY-4.0", fetchKind(gamma),
                            List.of(new SourceFile(ALPHA_FILE, Sha256.hex(CSV), false))),
                    new SourceOverlay("gamma", ALPHA_FILE, "question_id", CREATED,
                            List.of(closedRow("q-1", "{question}", "screening/gamma"))));
            repository.files.put("gamma:" + ALPHA_FILE, CSV);

            var result = run();

            assertAll(
                    () -> assertEquals(Verdict.COMPLETE, result.verdict(), "the import of the other host is COMPLETE"),
                    () -> assertTrue(result.covered().contains(new CoveredSource("gamma", 1)),
                            "the source of the other host is covered"),
                    () -> assertEquals(new Origin(gamma, ALPHA_COMMIT, ALPHA_FILE, 2),
                            item("screening/gamma/q-1.json").provenance().origin(),
                            "the origin names the other repository"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.role.corpus.CorpusImportTest#refusedOrigins")
        @DisplayName("an origin outside the manifest's repository rule is refused, as the manifest refuses it")
        void refusedOrigin(String name, String uri) {
            var origin = URI.create(uri);
            var files = List.of(new SourceFile(ALPHA_FILE, Sha256.hex(CSV), false));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Origin(origin, ALPHA_COMMIT, ALPHA_FILE, 1),
                            "an origin outside the rule is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new SourceManifest("gamma", origin, ALPHA_COMMIT, "MIT", FetchKind.GIT, files),
                            "a manifest outside the rule is refused"));
        }
    }

    /**
     * The roots handed to one run: the corpus root and the cache root as passed, and the directory the corpus files
     * actually lie in.
     */
    record Roots(Path corpusArgument, Path cacheArgument, Path corpusFiles) {
    }

    /** Lays out the roots of one overlap case below the temporary directory, from the written corpus root. */
    @FunctionalInterface
    interface Layout {
        Roots apply(Path base, Path corpusRoot) throws IOException;
    }

    static Stream<Arguments> overlappingRoots() {
        return Stream.of(
                Arguments.of("the cache root below the corpus root", "lies below the corpus root",
                        (Layout) (base, corpus) -> new Roots(corpus, corpus.resolve("cache"), corpus)),
                Arguments.of("the cache root is the corpus root", "are both",
                        (Layout) (base, corpus) -> new Roots(corpus, corpus, corpus)),
                Arguments.of("the cache root is the corpus root, spelled with ..", "are both",
                        (Layout) (base, corpus) -> new Roots(corpus, corpus.resolve("sources/.."), corpus)),
                Arguments.of("the corpus root below the cache root", "lies below the cache root",
                        (Layout) (base, corpus) -> new Roots(corpus, base, corpus)),
                Arguments.of("the corpus root below <cache root>/items", "lies below the cache root",
                        (Layout) (base, corpus) -> {
                            var cache = base.resolve("outer");
                            var moved = cache.resolve(CorpusImport.ITEMS).resolve("corpus");
                            Files.createDirectories(moved.getParent());
                            Files.move(corpus, moved);
                            return new Roots(moved, cache, moved);
                        }),
                Arguments.of("the corpus root below the cache repositories", "lies below the cache root",
                        (Layout) (base, corpus) -> {
                            var cache = base.resolve("outer");
                            var moved = cache.resolve("repositories/alpha/corpus");
                            Files.createDirectories(moved.getParent());
                            Files.move(corpus, moved);
                            return new Roots(moved, cache, moved);
                        }),
                Arguments.of("a link to a corpus root below <cache root>/items", "lies below the cache root",
                        (Layout) (base, corpus) -> {
                            var cache = base.resolve("outer");
                            var moved = cache.resolve(CorpusImport.ITEMS).resolve("corpus");
                            Files.createDirectories(moved.getParent());
                            Files.move(corpus, moved);
                            return new Roots(Files.createSymbolicLink(base.resolve("link"), moved), cache, moved);
                        }),
                Arguments.of("a cache root that is a link to the corpus root", "are both",
                        (Layout) (base, corpus) -> new Roots(corpus,
                                Files.createSymbolicLink(base.resolve("link"), corpus), corpus)),
                Arguments.of("a cache root not yet created below a link into the corpus root",
                        "lies below the corpus root",
                        (Layout) (base, corpus) -> new Roots(corpus,
                                Files.createSymbolicLink(base.resolve("link"), corpus).resolve("cache"), corpus)));
    }

    @Nested
    @DisplayName("a corpus root and a cache root that overlap")
    class Overlap {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.role.corpus.CorpusImportTest#overlappingRoots")
        @DisplayName("are refused before anything is fetched, deleted or written, the corpus untouched")
        void refused(String name, String message, Layout layout) throws Exception {
            var roots = layout.apply(base, corpusRoot);
            var before = snapshot(roots.corpusFiles());
            var corpusImport = new CorpusImport(repository, lfs);
            var corpusArgument = roots.corpusArgument();
            var cacheArgument = roots.cacheArgument();

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> corpusImport.run(corpusArgument, cacheArgument),
                    "overlapping roots are refused before any fetch");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains(message),
                            "the refusal says how the roots overlap"),
                    () -> assertEquals(before, snapshot(roots.corpusFiles()),
                            "the corpus of the roots is untouched"),
                    () -> assertEquals(Set.of(), repository.cacheRoots, "no source is fetched"));
        }

        @Test
        @DisplayName("a cache root beside the corpus root whose name extends the corpus root's is accepted")
        void siblingWithSharedPrefix() {
            var result = new CorpusImport(repository, lfs).run(corpusRoot, base.resolve("corpus-cache"));

            assertEquals(Verdict.COMPLETE, result.verdict(), "the sibling cache root imports COMPLETE");
        }
    }

    /** The git part of the fetch, serving the files of each source from memory. */
    private static final class FakeRepository implements SourceRepository {

        /** The stored files, keyed {@code <source>:<path>}. */
        private final Map<String, byte[]> files = new HashMap<>();

        /** The failing steps, keyed {@code <source>:prepare}, {@code <source>:fetch} or {@code <source>:read:<path>}. */
        private final Map<String, SourceFetch> failures = new HashMap<>();

        /** The cache roots the import handed over. */
        private final Set<Path> cacheRoots = new HashSet<>();

        @Override
        public SourceFetch prepare(Path cacheRoot, SourceManifest manifest) {
            cacheRoots.add(cacheRoot);
            return failures.getOrDefault(manifest.name() + ":prepare", SourceFetch.done("prepared"));
        }

        @Override
        public SourceFetch fetchCommit(Path cacheRoot, SourceManifest manifest) {
            cacheRoots.add(cacheRoot);
            return failures.getOrDefault(manifest.name() + ":fetch", SourceFetch.done("fetched"));
        }

        @Override
        public SourceFetch readFile(Path cacheRoot, SourceManifest manifest, String path) {
            cacheRoots.add(cacheRoot);
            var failure = failures.get(manifest.name() + ":read:" + path);
            if (failure != null) {
                return failure;
            }
            var content = files.get(manifest.name() + ":" + path);
            return content == null ? SourceFetch.pinMissing(path + " is absent") : SourceFetch.fetched(content, path);
        }
    }

    /** The LFS part of the fetch, serving the objects from memory. */
    private static final class FakeLfs implements LfsObjectSource {

        /** The objects, keyed by their oid. */
        private final Map<String, byte[]> objects = new HashMap<>();

        /** The failing endpoints, keyed by the repository. */
        private final Map<URI, SourceFetch> failures = new HashMap<>();

        /** The repositories asked for an object, in order. */
        private final List<URI> asked = new ArrayList<>();

        @Override
        public SourceFetch object(URI repository, LfsPointer pointer) {
            asked.add(repository);
            var failure = failures.get(repository);
            if (failure != null) {
                return failure;
            }
            var object = objects.get(pointer.oid());
            return object == null ? SourceFetch.pinMissing("object " + pointer.oid() + " is absent")
                    : SourceFetch.fetched(object, pointer.oid());
        }
    }
}
