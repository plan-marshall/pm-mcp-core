/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.icon;

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.shortWords;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.LockKey;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The harness icon store: the file and index one accept step writes, the mode of the file, the atomic replacement and
 * the refusals of a harness id that cannot name a file and a target that is a symbolic link.
 *
 * <p>
 * The harness ids are generated words, the instants and the source URLs are generated, and the icon bytes are the
 * minimal SVG document and PNG image the wire format names. The literals that stay are the contract: the file names
 * {@code icons/index.json}, {@code icons/<harness_id>.svg} and {@code icons/<harness_id>.png}, the media types
 * {@code image/svg+xml} and {@code image/png}, and the permissions {@code rw-------} the file must have.
 */
@EnableGeneratorController
@DisplayName("Icon store")
class IconStoreTest {

    private static final String SVG_TEXT = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 16 16\">"
            + "<path d=\"M0 0h16v16H0z\" fill=\"#336699\"/></svg>";
    private static final byte[] SVG = SVG_TEXT.getBytes(StandardCharsets.UTF_8);
    private static final String SVG_LATIN1_TEXT = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 16 16\">"
            + "<text>é</text></svg>";

    @TempDir
    Path base;

    private IconStore store;
    private Instant fetchedAt;

    @BeforeEach
    void setUp() {
        fetchedAt = Instant.ofEpochSecond(Generators.integers(0, Integer.MAX_VALUE).next());
        store = new IconStore(base, new FileLockManager(event -> {
        }));
    }

    @Test
    @DisplayName("writes an SVG icon and its index entry under the icons directory")
    void writesSvg() throws Exception {
        var harnessId = harnessId();
        var sourceUrl = "https://example.invalid/" + Generators.letterStrings(8, 8).next() + ".svg";

        var stored = store.accept(harnessId, sourceUrl, fetchedAt, SVG);

        assertEquals(base.resolve("icons").resolve(harnessId + ".svg"), stored.file(), "the file is icons/<id>.svg");
        assertTrue(Files.exists(stored.file()), "the icon file is written");
        var index = store.index();
        var entry = index.find(harnessId).orElseThrow();
        assertEquals(sourceUrl, entry.sourceUrl(), "the index records the source URL");
        assertEquals("image/svg+xml", entry.mediaType(), "the index records the media type");
        assertEquals(Files.size(stored.file()), entry.size(), "the index records the stored file size");
        assertEquals(fetchedAt, entry.fetchedAt(), "the index records the fetch time");
    }

    @Test
    @DisplayName("writes the icon file with mode 0600")
    void writesOwnerOnly() throws Exception {
        var stored = store.accept(harnessId(), "https://example.invalid/a.svg", fetchedAt, SVG);

        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(stored.file())),
                "the icon file is readable by its owner alone");
    }

    @Test
    @DisplayName("writes the index and the directory owner-only")
    void writesIndexAndDirectoryOwnerOnly() {
        store.accept(harnessId(), "https://example.invalid/a.svg", fetchedAt, SVG);

        assertAll(
                () -> assertEquals("rw-------",
                        PosixFilePermissions.toString(Files.getPosixFilePermissions(store.indexFile())),
                        "the index file is readable by its owner alone"),
                () -> assertEquals("rwx------",
                        PosixFilePermissions.toString(Files.getPosixFilePermissions(store.directory())),
                        "the icons directory is readable by its owner alone"));
    }

    @Test
    @DisplayName("makes an accept wait while another transaction holds the icons lock")
    void excludesTwoAccepts() throws Exception {
        var lockManager = new FileLockManager(event -> {
        });
        var lockedStore = new IconStore(base, lockManager);
        var harnessId = harnessId();
        var worker = new AtomicReference<Thread>();
        try (var executor = Executors.newSingleThreadExecutor();
             var held = lockManager.openTransaction()) {
            held.acquire(LockKey.icons(base));
            Future<StoredIcon> accept = executor.submit(() -> {
                worker.set(Thread.currentThread());
                return lockedStore.accept(harnessId, "https://example.invalid/a.svg", fetchedAt, SVG);
            });
            var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (!accept.isDone() && !parkedOnTheLock(worker.get()) && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
            var doneWhileHeld = accept.isDone();
            var contentionObserved = !doneWhileHeld && parkedOnTheLock(worker.get());
            var indexWhileHeld = Files.exists(lockedStore.indexFile());

            held.close();
            var stored = accept.get(30, TimeUnit.SECONDS);

            assertAll(
                    () -> assertTrue(contentionObserved, "the accept was seen waiting on the held lock"),
                    () -> assertFalse(doneWhileHeld, "the accept does not finish while the lock is held"),
                    () -> assertFalse(indexWhileHeld, "no index is written while the lock is held"),
                    () -> assertEquals(stored.entry(), lockedStore.index().find(harnessId).orElseThrow(),
                            "the accept completes once the lock is released"));
        }
    }

    private static boolean parkedOnTheLock(Thread thread) {
        return thread != null && thread.getState() == Thread.State.WAITING;
    }

    @Test
    @DisplayName("writes a PNG icon with its extension and media type")
    void writesPng() {
        var harnessId = harnessId();

        var stored = store.accept(harnessId, "https://example.invalid/a.png", fetchedAt, PngFixtures.png());

        assertEquals(base.resolve("icons").resolve(harnessId + ".png"), stored.file(), "the file is icons/<id>.png");
        assertEquals("image/png", store.index().find(harnessId).orElseThrow().mediaType(),
                "the index records the PNG media type");
    }

    @Test
    @DisplayName("replaces an existing icon of the same harness")
    void replacesExisting() throws Exception {
        var harnessId = harnessId();
        store.accept(harnessId, "https://example.invalid/a.svg", fetchedAt, SVG);
        var other = SVG.clone();
        var second = store.accept(harnessId, "https://example.invalid/b.svg", fetchedAt.plusSeconds(1), other);

        assertEquals("https://example.invalid/b.svg", second.entry().sourceUrl(),
                "the index entry is replaced with the new source");
        assertEquals(List.of(harnessId), store.index().entries().keySet().stream().toList(),
                "the index still holds exactly one entry");
        try (var files = Files.list(base.resolve("icons"))) {
            assertEquals(0, files.filter(path -> path.getFileName().toString().endsWith(".staged")).count(),
                    "no staged file is left behind");
        }
    }

    @Test
    @DisplayName("refuses a harness id that could leave the icons directory")
    void refusesTravellingHarnessId() {
        var candidate = "../outside";

        var refusal = assertThrows(IconRefusal.class,
                () -> store.accept(candidate, "https://example.invalid/a.svg", fetchedAt, SVG),
                "a harness id outside the grammar is refused");

        assertAll(
                () -> assertEquals(IconRefusal.HARNESS_ID_INVALID, refusal.code(),
                        "the refusal names the harness id"),
                () -> assertFalse(refusal.getMessage().contains(candidate),
                        "the refusal message does not echo the id"),
                () -> assertFalse(Files.exists(base.resolve("outside.svg")),
                        "nothing is written outside the directory"));
    }

    @ParameterizedTest(name = "refuses {0}")
    @DisplayName("refuses an empty userinfo and an encoded @ in the authority (contract URLs, JDK URI measured)")
    @ValueSource(strings = {"https://@example.invalid/a.svg",
            "https://user%40example.invalid@example.invalid/a.svg",
            "https://example.invalid%40other.invalid/a.svg"})
    void refusesAnAtInTheAuthority(String sourceUrl) {
        var harnessId = harnessId();

        var refusal = assertThrows(IconRefusal.class,
                () -> store.accept(harnessId, sourceUrl, fetchedAt, SVG),
                "an @ form in the authority is refused");

        assertEquals(IconRefusal.SOURCE_URL_INVALID, refusal.code(), "the refusal names the source URL");
    }

    @Test
    @DisplayName("accepts an encoded @ in the path of the source URL (contract URL, JDK URI measured)")
    void acceptsAnEncodedAtInThePath() {
        var sourceUrl = "https://example.invalid/a%40b.svg";

        var stored = store.accept(harnessId(), sourceUrl, fetchedAt, SVG);

        assertEquals(sourceUrl, stored.entry().sourceUrl(), "the source URL is recorded unchanged");
    }

    @Test
    @DisplayName("refuses a target that is a symbolic link")
    void refusesSymlinkTarget() throws Exception {
        var harnessId = harnessId();
        var outside = base.resolve("outside.svg");
        Files.writeString(outside, "untouched", StandardCharsets.UTF_8);
        Files.createDirectories(base.resolve("icons"));
        Files.createSymbolicLink(base.resolve("icons").resolve(harnessId + ".svg"), outside);

        var refusal = assertThrows(IconRefusal.class,
                () -> store.accept(harnessId, "https://example.invalid/a.svg", fetchedAt, SVG),
                "a symbolic link as the target is refused");

        assertEquals(IconRefusal.TARGET_IS_LINK, refusal.code(), "the refusal names the link");
        assertEquals("untouched", Files.readString(outside), "the link target is never written through");
    }

    @Test
    @DisplayName("reads back the index it wrote")
    void readsBackIndex() {
        var harnessId = harnessId();
        var stored = store.accept(harnessId, "https://example.invalid/a.svg", fetchedAt, SVG);

        var fresh = new IconStore(base, new FileLockManager(event -> {
        }));

        assertEquals(stored.entry(), fresh.find(harnessId).orElseThrow().entry(),
                "a fresh store reads the entry back unchanged");
    }

    @Test
    @DisplayName("does not serve a file that differs from its index entry")
    void doesNotServeAChangedFile() throws Exception {
        var harnessId = harnessId();
        var stored = store.accept(harnessId, "https://example.invalid/a.svg", fetchedAt, SVG);
        var storedBytes = Files.readAllBytes(stored.file());
        storedBytes[storedBytes.length - 5] = (byte) (storedBytes[storedBytes.length - 5] ^ 0x01);
        Files.write(stored.file(), storedBytes);

        assertTrue(store.find(harnessId).isEmpty(), "a file whose digest differs is not served");
    }

    @Test
    @DisplayName("replaces an icon of the other media type without leaving the old file")
    void replacesAcrossMediaTypes() {
        var harnessId = harnessId();
        var svg = store.accept(harnessId, "https://example.invalid/a.svg", fetchedAt, SVG);

        var png = store.accept(harnessId, "https://example.invalid/a.png", fetchedAt, PngFixtures.png());

        assertTrue(Files.notExists(svg.file()), "the replaced SVG file is removed");
        assertFalse(Files.notExists(png.file()), "the PNG file is written");
    }

    @Test
    @DisplayName("does not serve a file larger than the bound or of another size")
    void doesNotServeAFileOutsideTheBound() throws Exception {
        var harnessId = harnessId();
        var stored = store.accept(harnessId, "https://example.invalid/a.svg", fetchedAt, SVG);
        Files.write(stored.file(), new byte[IconSanitiser.MAX_BYTES + 1]);
        var tooLarge = store.find(harnessId).isEmpty();
        Files.write(stored.file(), new byte[3]);
        var tooShort = store.find(harnessId).isEmpty();

        assertAll(
                () -> assertTrue(tooLarge, "a file above the bound is not served"),
                () -> assertTrue(tooShort, "a file of another size is not served"));
    }

    @Test
    @DisplayName("refuses a source URL without a host or with whitespace")
    void refusesAMalformedSource() {
        var harnessId = harnessId();
        var withoutHost = assertThrows(IconRefusal.class,
                () -> store.accept(harnessId, "https:///a.svg", fetchedAt, SVG),
                "a source URL without a host is refused");
        var withWhitespace = assertThrows(IconRefusal.class,
                () -> store.accept(harnessId, "https://example.invalid/a b.svg", fetchedAt, SVG),
                "a source URL with whitespace is refused");

        assertAll(
                () -> assertEquals(IconRefusal.SOURCE_URL_INVALID, withoutHost.code(), "the host is required"),
                () -> assertEquals(IconRefusal.SOURCE_URL_INVALID, withWhitespace.code(),
                        "whitespace is refused"));
    }

    @Test
    @DisplayName("refuses a source that is not an https URL")
    void refusesNonHttpsSource() {
        var harnessId = harnessId();
        var refusal = assertThrows(IconRefusal.class,
                () -> store.accept(harnessId, "http://example.invalid/a.svg", fetchedAt, SVG),
                "a source that is not https is refused");

        assertEquals(IconRefusal.SOURCE_URL_INVALID, refusal.code(), "the refusal names the source URL");
    }

    @Test
    @DisplayName("refuses a source URL that carries userinfo")
    void refusesSourceWithUserinfo() {
        var harnessId = harnessId();
        var refusal = assertThrows(IconRefusal.class,
                () -> store.accept(harnessId, "https://user:secret@example.invalid/a.svg", fetchedAt, SVG),
                "a source URL with userinfo is refused");

        assertEquals(IconRefusal.SOURCE_URL_INVALID, refusal.code(),
                "the refusal names the source URL");
    }

    @Test
    @DisplayName("refuses a source URL above the bound")
    void refusesASourceUrlAboveTheBound() {
        var harnessId = harnessId();
        var sourceUrl = "https://example.invalid/" + "a".repeat(2048) + ".svg";

        var refusal = assertThrows(IconRefusal.class,
                () -> store.accept(harnessId, sourceUrl, fetchedAt, SVG),
                "a source URL above 2048 characters is refused");

        assertEquals(IconRefusal.SOURCE_URL_INVALID, refusal.code(), "the refusal names the source URL");
    }

    @Test
    @DisplayName("refuses an index with a format version the store does not read")
    void refusesAForeignIndexVersion() {
        assertThrows(IllegalArgumentException.class, () -> new IconIndex(2, Map.of()),
                "an index of another format version is refused");
    }

    @Test
    @DisplayName("refuses an index that is a symbolic link")
    void refusesASymlinkedIndex() throws Exception {
        var outside = base.resolve("outside-index.json");
        Files.writeString(outside, "{\"format_version\":1,\"entries\":{}}", StandardCharsets.UTF_8);
        Files.createDirectories(base.resolve("icons"));
        Files.createSymbolicLink(base.resolve("icons").resolve("index.json"), outside);

        var refusal = assertThrows(IconRefusal.class, () -> store.index(), "a linked index is refused");

        assertEquals(IconRefusal.TARGET_IS_LINK, refusal.code(), "the refusal names the link");
    }

    @Test
    @DisplayName("refuses an index that does not read as the store's index")
    void refusesUnreadableIndex() throws Exception {
        Files.createDirectories(base.resolve("icons"));
        Files.writeString(base.resolve("icons").resolve("index.json"), "{\"format_version\":1}",
                StandardCharsets.UTF_8);

        var refusal = assertThrows(IconRefusal.class, () -> store.index(), "an unreadable index is refused");

        assertEquals(IconRefusal.INDEX_UNREADABLE, refusal.code(), "the refusal names the index");
    }

    @Test
    @DisplayName("reports its directory and its index file")
    void reportsItsPaths() {
        assertAll(
                () -> assertEquals(base.resolve("icons"), store.directory(), "the directory is icons/"),
                () -> assertEquals(base.resolve("icons").resolve("index.json"), store.indexFile(),
                        "the index is icons/index.json"));
    }

    @Test
    @DisplayName("refuses a store directory that is a symbolic link")
    void refusesASymlinkedDirectory() throws Exception {
        Files.createDirectories(base.resolve("elsewhere"));
        Files.createSymbolicLink(base.resolve("icons"), base.resolve("elsewhere"));
        var id = harnessId();

        var refusal = assertThrows(IconRefusal.class,
                () -> store.accept(id, "https://example.invalid/a.svg", fetchedAt, SVG),
                "a store directory that is a link is refused");

        assertEquals(IconRefusal.TARGET_IS_LINK, refusal.code(), "the refusal names the link");
    }

    @Test
    @DisplayName("refuses an index of a format version the store does not read")
    void refusesAnIndexOfAnotherVersion() throws Exception {
        Files.createDirectories(base.resolve("icons"));
        Files.writeString(base.resolve("icons").resolve("index.json"), "{\"format_version\":2,\"entries\":{}}",
                StandardCharsets.UTF_8);

        var refusal = assertThrows(IconRefusal.class, () -> store.index(), "an index of version 2 is refused");

        assertEquals(IconRefusal.INDEX_UNREADABLE, refusal.code(), "the refusal names the index");
    }

    @Test
    @DisplayName("refuses an index entry of another media type or size")
    void refusesABadEntry() {
        var digest = "0".repeat(64);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new IconIndexEntry("https://example.invalid/a", digest, 1, "image/gif",
                                Instant.EPOCH), "a media type the store does not keep is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new IconIndexEntry("https://example.invalid/a", digest, 0, "image/png",
                                Instant.EPOCH), "an empty icon is refused"));
    }

    @Test
    @DisplayName("repairs an unreadable index so a later accept proceeds")
    void recoversAnUnreadableIndex() throws Exception {
        Files.createDirectories(base.resolve("icons"));
        Files.writeString(base.resolve("icons").resolve("index.json"), "{not an index", StandardCharsets.UTF_8);
        var id = harnessId();
        var wedged = assertThrows(IconRefusal.class,
                () -> store.accept(id, "https://example.invalid/a.svg", fetchedAt, SVG),
                "an unreadable index wedges the store");

        store.recover();
        var stored = store.accept(id, "https://example.invalid/a.svg", fetchedAt, SVG);

        assertAll(
                () -> assertEquals(IconRefusal.INDEX_UNREADABLE, wedged.code(), "the wedge names the index"),
                () -> assertTrue(Files.exists(stored.file()), "an accept succeeds after the recovery"),
                () -> assertTrue(Files.exists(base.resolve("icons").resolve("index.json.corrupt")),
                        "the unreadable index is moved aside"));
    }

    @Test
    @DisplayName("sweeps an orphan icon and a staged leftover")
    void sweepsOrphansAndStaged() throws Exception {
        var kept = store.accept(harnessId(), "https://example.invalid/a.svg", fetchedAt, SVG);
        var orphan = base.resolve("icons").resolve("orphan.svg");
        var staged = base.resolve("icons").resolve("a.svg.123.staged");
        var backup = base.resolve("icons").resolve("index.json.backup");
        Files.writeString(orphan, "orphan", StandardCharsets.UTF_8);
        Files.writeString(staged, "staged", StandardCharsets.UTF_8);
        Files.writeString(backup, "backup", StandardCharsets.UTF_8);

        store.recover();

        assertAll(
                () -> assertTrue(Files.exists(kept.file()), "a named icon is kept"),
                () -> assertTrue(Files.notExists(orphan), "an orphan icon is swept"),
                () -> assertTrue(Files.notExists(staged), "a staged leftover is swept"),
                () -> assertTrue(Files.exists(backup), "an unrelated dotted file is kept"));
    }

    @Test
    @DisplayName("keeps an index whose read fails transiently and propagates the failure")
    void transientIndexReadFailureDoesNotQuarantine() throws Exception {
        var id = harnessId();
        var stored = store.accept(id, "https://example.invalid/a.svg", fetchedAt, SVG);
        var icons = base.resolve("icons");
        var index = icons.resolve("index.json");
        Files.setPosixFilePermissions(index, Set.of());
        Assumptions.assumeFalse(Files.isReadable(index),
                "the process cannot read the index");
        try {
            assertThrows(UncheckedIOException.class, store::recover,
                    "a transient index read failure propagates");

            assertAll("A transient index read failure quarantines nothing",
                    () -> assertTrue(Files.exists(index), "the index is kept in place"),
                    () -> assertTrue(Files.notExists(icons.resolve("index.json.corrupt")),
                            "no quarantine file is created"),
                    () -> assertTrue(Files.exists(stored.file()), "the stored icon is kept"));
        } finally {
            Files.setPosixFilePermissions(index, PosixFilePermissions.fromString("rw-------"));
        }
        assertAll("The store still serves its icon after the failure",
                () -> assertTrue(store.index().find(id).isPresent(), "the index still names the icon"),
                () -> assertTrue(store.find(id).isPresent(), "the icon is still served"));
    }

    @Test
    @DisplayName("removes one harness's icon and entry and leaves the others")
    void removesOneHarness() {
        var first = harnessId();
        var second = distinctFrom(first);
        var firstStored = store.accept(first, "https://example.invalid/a.svg", fetchedAt, SVG);
        store.accept(second, "https://example.invalid/b.svg", fetchedAt, SVG);

        var removed = store.remove(first);

        assertAll(
                () -> assertTrue(removed, "the removal reports the icon it removed"),
                () -> assertTrue(Files.notExists(firstStored.file()), "the removed icon file is gone"),
                () -> assertTrue(store.index().find(first).isEmpty(), "the removed entry is gone"),
                () -> assertTrue(store.index().find(second).isPresent(), "the other entry is kept"));
    }

    @Test
    @DisplayName("deletes the replaced media type in a directory that holds another icon")
    void deletesTheOtherMediaInANonEmptyDirectory() {
        var kept = harnessId();
        var replaced = distinctFrom(kept);
        var keptStored = store.accept(kept, "https://example.invalid/a.svg", fetchedAt, SVG);
        var png = store.accept(replaced, "https://example.invalid/b.png", fetchedAt, PngFixtures.png());

        var svg = store.accept(replaced, "https://example.invalid/c.svg", fetchedAt, SVG);

        assertAll(
                () -> assertTrue(Files.notExists(png.file()), "the replaced PNG is removed"),
                () -> assertTrue(Files.exists(svg.file()), "the new SVG is written"),
                () -> assertTrue(Files.exists(keptStored.file()), "the other harness's icon is kept"));
    }

    @Test
    @DisplayName("sweeps the dot-only names .svg and .png and keeps .hidden (contract file names)")
    void sweepsDotOnlyIconNames() throws Exception {
        var icons = base.resolve("icons");
        Files.createDirectories(icons);
        var dotSvg = icons.resolve(".svg");
        var dotPng = icons.resolve(".png");
        var hidden = icons.resolve(".hidden");
        var noDot = icons.resolve(Generators.letterStrings(4, 8).next());
        var directory = icons.resolve(Generators.letterStrings(4, 8).next() + ".svg");
        var outside = base.resolve("outside.png");
        var link = icons.resolve(Generators.letterStrings(4, 8).next() + ".png");
        Files.writeString(dotSvg, "orphan", StandardCharsets.UTF_8);
        Files.write(dotPng, PngFixtures.png());
        Files.writeString(hidden, "hidden", StandardCharsets.UTF_8);
        Files.writeString(noDot, "plain", StandardCharsets.UTF_8);
        Files.createDirectories(directory);
        Files.writeString(outside, "outside", StandardCharsets.UTF_8);
        Files.createSymbolicLink(link, outside);

        store.recover();

        assertAll(
                () -> assertTrue(Files.notExists(dotSvg), "a regular .svg file is swept"),
                () -> assertTrue(Files.notExists(dotPng), "a regular .png file is swept"),
                () -> assertTrue(Files.exists(hidden), "a regular .hidden file is kept"),
                () -> assertTrue(Files.exists(noDot), "a file without a dot is kept"),
                () -> assertTrue(Files.isDirectory(directory), "a directory named like an icon is kept"),
                () -> assertTrue(Files.isSymbolicLink(link), "a symbolic link named like an icon is kept"),
                () -> assertTrue(Files.exists(outside), "the target of the symbolic link is kept"));
    }

    @Test
    @DisplayName("sweeps past a non-empty directory named like a staged leftover")
    void sweepsPastAStagedDirectory() throws Exception {
        var kept = store.accept(harnessId(), "https://example.invalid/a.svg", fetchedAt, SVG);
        var icons = base.resolve("icons");
        var stagedDirectory = icons.resolve(Generators.letterStrings(4, 8).next() + ".staged");
        Files.createDirectories(stagedDirectory);
        Files.writeString(stagedDirectory.resolve("inside"), "inside", StandardCharsets.UTF_8);
        var orphan = icons.resolve("orphan.png");
        Files.writeString(orphan, "orphan", StandardCharsets.UTF_8);

        store.recover();

        assertAll(
                () -> assertTrue(Files.isDirectory(stagedDirectory), "a directory named .staged is left alone"),
                () -> assertTrue(Files.notExists(orphan), "the sweep goes on past the directory"),
                () -> assertTrue(Files.exists(kept.file()), "a named icon is kept"));
    }

    @Test
    @DisplayName("keeps the first quarantined index when a second recovery quarantines another")
    void keepsTheFirstQuarantinedIndex() throws Exception {
        var icons = base.resolve("icons");
        Files.createDirectories(icons);
        var first = "{first " + Generators.letterStrings(4, 12).next();
        var second = "{second " + Generators.letterStrings(4, 12).next();
        Files.writeString(icons.resolve("index.json"), first, StandardCharsets.UTF_8);
        store.recover();
        Files.writeString(icons.resolve("index.json"), second, StandardCharsets.UTF_8);

        store.recover();

        assertAll(
                () -> assertEquals(first, Files.readString(icons.resolve("index.json.corrupt")),
                        "the first quarantined index is kept"),
                () -> assertEquals(second, Files.readString(icons.resolve("index.json.corrupt.1")),
                        "the second goes to the next free name"),
                () -> assertTrue(Files.notExists(icons.resolve("index.json")),
                        "no index is left at its name"));
    }

    @Test
    @DisplayName("takes the next free quarantine name past an occupied one")
    void takesTheNextFreeQuarantineName() throws Exception {
        var icons = base.resolve("icons");
        Files.createDirectories(icons);
        Files.writeString(icons.resolve("index.json.corrupt"), "first", StandardCharsets.UTF_8);
        Files.writeString(icons.resolve("index.json.corrupt.1"), "second", StandardCharsets.UTF_8);
        var third = "{third " + Generators.letterStrings(4, 12).next();
        Files.writeString(icons.resolve("index.json"), third, StandardCharsets.UTF_8);

        store.recover();

        assertAll(
                () -> assertEquals("first", Files.readString(icons.resolve("index.json.corrupt")),
                        "the first quarantined index is untouched"),
                () -> assertEquals("second", Files.readString(icons.resolve("index.json.corrupt.1")),
                        "the second quarantined index is untouched"),
                () -> assertEquals(third, Files.readString(icons.resolve("index.json.corrupt.2")),
                        "the third goes to the next free name"));
    }

    @Test
    @DisplayName("removes nothing and reports false for a harness the store does not know")
    void removesNothingForAnUnknownHarness() {
        var known = harnessId();
        var unknown = distinctFrom(known);
        var stored = store.accept(known, "https://example.invalid/a.svg", fetchedAt, SVG);

        var removed = store.remove(unknown);

        assertAll(
                () -> assertFalse(removed, "nothing is reported removed"),
                () -> assertTrue(Files.exists(stored.file()), "the known icon file is kept"),
                () -> assertTrue(store.index().find(known).isPresent(), "the known entry is kept"));
    }

    @Test
    @DisplayName("repairs an unreadable index on remove without sweeping and reports false")
    void removeRepairsTheIndexOnly() throws Exception {
        var known = harnessId();
        var unknown = distinctFrom(known);
        var stored = store.accept(known, "https://example.invalid/a.svg", fetchedAt, SVG);
        var icons = base.resolve("icons");
        Files.writeString(icons.resolve("index.json"), "{not an index", StandardCharsets.UTF_8);

        var removed = store.remove(unknown);

        assertAll(
                () -> assertFalse(removed, "nothing is reported removed"),
                () -> assertTrue(Files.exists(icons.resolve("index.json.corrupt")),
                        "the unreadable index is moved aside"),
                () -> assertTrue(Files.exists(stored.file()), "remove does not sweep the other icon"),
                () -> assertTrue(store.index().entries().isEmpty(), "the repaired index reads empty"));
    }

    @Test
    @DisplayName("sweeps a file whose entry names the other media type")
    void sweepsTheOtherMediaOfAnEntry() throws Exception {
        var harnessId = harnessId();
        var kept = store.accept(harnessId, "https://example.invalid/a.svg", fetchedAt, SVG);
        var otherMedia = base.resolve("icons").resolve(harnessId + ".png");
        Files.write(otherMedia, PngFixtures.png());

        store.recover();

        assertAll(
                () -> assertTrue(Files.notExists(otherMedia), "the file of the other media type is swept"),
                () -> assertTrue(Files.exists(kept.file()), "the file the entry names is kept"));
    }

    @Test
    @DisplayName("leaves every quarantined index alone when it sweeps")
    void leavesTheQuarantinedIndexAlone() throws Exception {
        store.accept(harnessId(), "https://example.invalid/a.svg", fetchedAt, SVG);
        var icons = base.resolve("icons");
        var corrupt = icons.resolve("index.json.corrupt");
        var corruptNext = icons.resolve("index.json.corrupt.1");
        Files.writeString(corrupt, "first", StandardCharsets.UTF_8);
        Files.writeString(corruptNext, "second", StandardCharsets.UTF_8);

        store.recover();

        assertAll(
                () -> assertTrue(Files.exists(corrupt), "index.json.corrupt is not swept"),
                () -> assertTrue(Files.exists(corruptNext), "index.json.corrupt.1 is not swept"));
    }

    @Test
    @DisplayName("sweeps every icon file, intact ones included, when the index is unreadable")
    void unreadableIndexSweepsIntactIcons() throws Exception {
        var firstId = harnessId();
        var first = store.accept(firstId, "https://example.invalid/a.svg", fetchedAt, SVG);
        var second = store.accept(distinctFrom(firstId), "https://example.invalid/b.png", fetchedAt,
                PngFixtures.png());
        Files.writeString(base.resolve("icons").resolve("index.json"), "{not an index", StandardCharsets.UTF_8);

        store.recover();

        assertAll(
                () -> assertTrue(Files.notExists(first.file()), "an intact SVG icon is swept"),
                () -> assertTrue(Files.notExists(second.file()), "an intact PNG icon is swept"),
                () -> assertTrue(Files.exists(base.resolve("icons").resolve("index.json.corrupt")),
                        "the unreadable index is kept aside"));
    }

    @Test
    @DisplayName("accepts a UTF-16 and a non-UTF-8 SVG document")
    void acceptsUtf16AndNonUtf8Documents() {
        var utf16 = store.accept(harnessId(), "https://example.invalid/a.svg", fetchedAt,
                utf16(StandardCharsets.UTF_16LE, SVG_TEXT));
        var latin1 = store.accept(harnessId(), "https://example.invalid/b.svg", fetchedAt,
                ("<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>" + SVG_LATIN1_TEXT)
                        .getBytes(StandardCharsets.ISO_8859_1));

        assertAll(
                () -> assertEquals("image/svg+xml", utf16.entry().mediaType(),
                        "a UTF-16 document is stored as an SVG"),
                () -> assertEquals("image/svg+xml", latin1.entry().mediaType(),
                        "an ISO-8859-1 document is stored as an SVG"));
    }

    private static byte[] utf16(Charset charset, String text) {
        var body = text.getBytes(charset);
        var marked = new byte[body.length + 2];
        if (StandardCharsets.UTF_16BE.equals(charset)) {
            marked[0] = (byte) 0xFE;
            marked[1] = (byte) 0xFF;
        } else {
            marked[0] = (byte) 0xFF;
            marked[1] = (byte) 0xFE;
        }
        System.arraycopy(body, 0, marked, 2, body.length);
        return marked;
    }

    private static String harnessId() {
        return shortWords().next();
    }

    private static String distinctFrom(String other) {
        var candidate = harnessId();
        while (candidate.equals(other)) {
            candidate = harnessId();
        }
        return candidate;
    }
}
