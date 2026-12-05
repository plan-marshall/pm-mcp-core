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
import static java.time.temporal.ChronoUnit.DAYS;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.SettingsConflict;

/**
 * The operator's projects {@code explorer.json} (Store Schemas § The Operator's Projects): the favourites in the
 * operator's order, the acts per UTC day within the window, the revision that refuses a stale change, and the cleanup
 * of a project that is no longer enrolled.
 */
@EnableGeneratorController
@DisplayName("Operator's projects store")
class ExplorerStoreTest {

    private static final Instant NOW = Instant.parse("2026-11-18T01:00:00Z");

    @TempDir
    Path base;

    private RecordingLockManager locks;
    private ExplorerStore store;

    @BeforeEach
    void createStore() {
        locks = new RecordingLockManager();
        store = new ExplorerStore(ExplorerStore.file(base), locks, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("Should read an absent document as no favourites and no activity")
    void readsAnAbsentDocumentAsEmpty() {
        var snapshot = store.read();

        assertAll(
                () -> assertEquals(0L, snapshot.revision(), "An absent document holds revision zero"),
                () -> assertTrue(snapshot.favourites().isEmpty(), "An absent document holds no favourite"),
                () -> assertTrue(snapshot.activity().isEmpty(), "An absent document holds no activity"));
    }

    @Test
    @DisplayName("Should keep the operator's order of the favourites")
    void keepsTheOrderOfTheFavourites() {
        var first = id();
        var second = id();
        var third = id();

        store.setFavourites(List.of(second, first, third), Set.of(first, second, third), 0);

        var snapshot = store.read();
        assertAll(
                () -> assertEquals(List.of(second, first, third), snapshot.favourites(),
                        "The favourites keep the operator's order"),
                () -> assertEquals(1L, snapshot.revision(), "A write increments the revision"));
    }

    @Test
    @DisplayName("Should move and remove a favourite in one ordered list")
    void movesAndRemovesAFavourite() {
        var first = id();
        var second = id();
        store.setFavourites(List.of(first, second), Set.of(first, second), 0);

        store.setFavourites(List.of(second), Set.of(first, second), 1);

        assertEquals(List.of(second), store.read().favourites(), "The moved favourite is alone, in order");
    }

    @Test
    @DisplayName("Should drop a favourite of a project that is no longer enrolled")
    void dropsAFavouriteOfAnUnenrolledProject() {
        var enrolled = id();
        var unenrolled = id();

        store.setFavourites(List.of(unenrolled, enrolled), Set.of(enrolled), 0);

        assertEquals(List.of(enrolled), store.read().favourites(), "Only an enrolled project stays a favourite");
    }

    @Test
    @DisplayName("Should refuse a change against an older revision with the current value")
    void refusesAStaleRevision() {
        var project = id();
        var other = id();
        var favourites = List.of(project);
        var enrolled = Set.of(project, other);
        store.setFavourites(favourites, enrolled, 0);
        var stale = List.of(other);

        var conflict = assertThrows(SettingsConflict.class,
                () -> store.setFavourites(stale, enrolled, 0),
                "A change against the read revision is refused");

        assertAll(
                () -> assertEquals(SettingsConflict.ERROR_CODE, conflict.code(), "The refusal code is conflict"),
                () -> assertEquals(0L, conflict.expectedRevision(), "The change's revision is carried"),
                () -> assertEquals(1L, conflict.currentRevision(), "The document's revision is carried"),
                () -> assertEquals(List.of(project),
                        ((ExplorerStore.Snapshot) conflict.currentValue()).favourites(),
                        "The current value is the document's favourites"),
                () -> assertEquals(List.of(project), store.read().favourites(),
                        "The stale proposal is not written"));
    }

    @Test
    @DisplayName("Should record the act on its UTC day and count the day's acts")
    void recordsTheActOnItsUtcDay() {
        var project = id();
        var day = LocalDate.ofInstant(NOW, ZoneOffset.UTC).toString();

        store.recordActivity(project, Set.of(project), 0);
        store.recordActivity(project, Set.of(project), 1);

        var activity = store.read().activity().get(project);
        assertAll(
                () -> assertEquals(NOW, activity.lastAt(), "The last act keeps the store clock's instant"),
                () -> assertEquals(Map.of(day, 2L), activity.days(), "Both acts count on the same UTC day"),
                () -> assertEquals(2L, activity.actsInWindow(LocalDate.parse(day)), "The window sums the day's acts"));
    }

    @Test
    @DisplayName("Should drop the days older than the compiled window on the next write")
    void dropsDaysOlderThanTheWindow() {
        var project = id();
        store.recordActivity(project, Set.of(project), 0);

        var laterInstant = NOW.plus(ExplorerStore.ACTIVITY_WINDOW_DAYS, DAYS);
        var later = new ExplorerStore(ExplorerStore.file(base), locks, Clock.fixed(laterInstant, ZoneOffset.UTC));
        later.recordActivity(project, Set.of(project), 1);

        var activity = later.read().activity().get(project);
        var today = LocalDate.ofInstant(laterInstant, ZoneOffset.UTC).toString();
        assertEquals(Map.of(today, 1L), activity.days(), "The window keeps only the act inside it");
    }

    @Test
    @DisplayName("Should keep the last act of a project whose counted days left the window")
    void keepsTheLastActOfAnIdleProject() {
        var idle = id();
        var active = id();
        store.recordActivity(idle, Set.of(idle, active), 0);

        var laterInstant = NOW.plus(ExplorerStore.ACTIVITY_WINDOW_DAYS, DAYS);
        var later = new ExplorerStore(ExplorerStore.file(base), locks, Clock.fixed(laterInstant, ZoneOffset.UTC));
        later.recordActivity(active, Set.of(idle, active), 1);

        var activity = later.read().activity().get(idle);
        assertAll(
                () -> assertEquals(NOW, activity.lastAt(), "The idle project keeps its last act"),
                () -> assertTrue(activity.days().isEmpty(), "No counted day survives outside the window"),
                () -> assertEquals(0L, activity.actsInWindow(LocalDate.ofInstant(laterInstant, ZoneOffset.UTC)),
                        "The idle project counts no act"));
    }

    @Test
    @DisplayName("Should count no expired act on a read before any write")
    void excludesExpiredDaysOnAReadBeforeAnyWrite() {
        var project = id();
        store.recordActivity(project, Set.of(project), 0);

        var laterInstant = NOW.plus(ExplorerStore.ACTIVITY_WINDOW_DAYS + 1L, DAYS);
        var later = new ExplorerStore(ExplorerStore.file(base), locks, Clock.fixed(laterInstant, ZoneOffset.UTC));
        var today = LocalDate.ofInstant(laterInstant, ZoneOffset.UTC);

        assertEquals(0L, later.read().activity().get(project).actsInWindow(today),
                "the expired act leaves the window on a read");
    }

    @Test
    @DisplayName("Should exclude a day after the day it is read at")
    void excludesDaysAfterTheReadDay() {
        var project = id();
        store.recordActivity(project, Set.of(project), 0);

        var earlierInstant = NOW.minus(1, DAYS);
        var earlier = new ExplorerStore(ExplorerStore.file(base), locks, Clock.fixed(earlierInstant, ZoneOffset.UTC));
        var today = LocalDate.ofInstant(earlierInstant, ZoneOffset.UTC);

        assertEquals(0L, earlier.read().activity().get(project).actsInWindow(today),
                "a day after the read day is excluded");
    }

    @Test
    @DisplayName("Should drop the activity of a project that is no longer enrolled")
    void dropsTheActivityOfAnUnenrolledProject() {
        var gone = id();
        var enrolled = id();
        store.recordActivity(gone, Set.of(gone, enrolled), 0);

        store.recordActivity(enrolled, Set.of(enrolled), 1);

        var activity = store.read().activity();
        assertAll(
                () -> assertEquals(Set.of(enrolled), activity.keySet(),
                        "Only the enrolled project keeps its activity"),
                () -> assertEquals(2L, store.read().revision(), "Both writes incremented the revision"));
    }

    @Test
    @DisplayName("Should refuse an act of a project that is not enrolled")
    void refusesAnActOfAnUnenrolledProject() {
        var project = id();

        assertThrows(IllegalArgumentException.class, () -> store.recordActivity(project, Set.of(), 0),
                "An act is recorded for an enrolled project");
    }

    @Test
    @DisplayName("Should refuse a duplicate favourite and a project id outside the grammar")
    void refusesWhatIsNoFavourite() {
        var project = id();
        var twice = List.of(project, project);
        var enrolled = Set.of(project);
        var invalid = List.of("No-Project");
        var invalidEnrolled = Set.of("No-Project");

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> store.setFavourites(twice, enrolled, 0),
                        "A favourite names a project once"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> store.setFavourites(invalid, invalidEnrolled, 0),
                        "A favourite is a valid project id"));
    }

    @Test
    @DisplayName("Should refuse an empty enrolled set beside a favourite and write the deliberate prune")
    void refusesAnEmptyEnrolledSetBesideAFavourite() {
        var favourite = id();
        var favourites = List.of(favourite);
        var enrolled = Set.of(favourite);
        var noneEnrolled = Set.<String>of();
        var noFavourites = List.<String>of();
        store.setFavourites(favourites, enrolled, 0);
        store.recordActivity(favourite, enrolled, 1);
        var revision = store.read().revision();

        var refused = assertThrows(IllegalArgumentException.class,
                () -> store.setFavourites(favourites, noneEnrolled, revision),
                "an empty enrolled set beside a favourite is refused");
        assertAll(
                () -> assertEquals("An empty enrolled set is refused beside a favourite: it would drop every favourite"
                        + " and act", refused.getMessage(), "the refusal states what the call would drop"),
                () -> assertEquals(favourites, store.read().favourites(), "the refused call leaves the favourite"),
                () -> assertFalse(store.read().activity().isEmpty(), "the refused call leaves the act"));

        store.setFavourites(noFavourites, noneEnrolled, revision);

        assertAll(
                () -> assertEquals(noFavourites, store.read().favourites(), "the deliberate prune drops every favourite"),
                () -> assertTrue(store.read().activity().isEmpty(), "the deliberate prune drops every act"));
    }

    @Test
    @DisplayName("Should report a stale revision before the empty enrolled refusal")
    void staleRevisionBeforeTheEmptyEnrolledRefusal() {
        var favourite = seededFavourite();
        var requested = List.of(favourite);
        var noneEnrolled = Set.<String>of();
        var stale = store.read().revision();

        var conflict = assertThrows(SettingsConflict.class,
                () -> store.setFavourites(requested, noneEnrolled, stale + 1),
                "a stale revision is the conflict first");

        assertEquals(SettingsConflict.ERROR_CODE, conflict.code(), "the refusal is the conflict");
    }

    @Test
    @DisplayName("Should write under the explorer document's lock in one transaction")
    void writesUnderTheDocumentsLock() {
        var favourite = id();

        store.setFavourites(List.of(favourite), Set.of(favourite), 0);

        assertAll(
                () -> assertEquals(1, locks.transactions(), "one write opens one transaction"),
                () -> assertTrue(locks.acquisitions().contains(ExplorerStore.file(base).lockKey()),
                        "the write takes the document's lock"),
                () -> assertTrue(Boolean.TRUE.equals(locks.holdChecks().get(ExplorerStore.file(base).lockKey())),
                        "the write is made while the document lock is held"),
                () -> assertTrue(locks.held().isEmpty(), "the lock is released after the write"));
    }

    /**
     * @return a favourite the document holds, written at revision zero
     */
    private String seededFavourite() {
        var favourite = id();
        store.setFavourites(List.of(favourite), Set.of(favourite), 0);
        return favourite;
    }

    @Test
    @DisplayName("Should name the most used and the most recent projects in their order")
    void namesMostUsedAndRecent() {
        var often = id();
        var recently = id();
        var snapshot = new ExplorerStore.Snapshot(List.of(), Map.of(
                often, new ExplorerStore.Activity(NOW, Map.of("2026-11-17", 3L)),
                recently, new ExplorerStore.Activity(NOW.plusSeconds(60), Map.of("2026-11-18", 1L))), 0);

        assertAll(
                () -> assertEquals(List.of(often, recently), snapshot.mostUsed(2, LocalDate.parse("2026-11-18")),
                        "The most used project comes first"),
                () -> assertEquals(List.of(recently, often), snapshot.recent(2),
                        "The most recent project comes first"));
    }

    @Test
    @DisplayName("Should count the activity window back from the day it is read at")
    void countsTheWindowBackFromTheReadDay() {
        var inside = id();
        var outside = id();
        var today = LocalDate.parse("2026-12-03");
        var snapshot = new ExplorerStore.Snapshot(List.of(), Map.of(
                inside, new ExplorerStore.Activity(NOW, Map.of(today.minusDays(29).toString(), 1L)),
                outside, new ExplorerStore.Activity(NOW, Map.of(today.minusDays(30).toString(), 5L))), 0);

        assertAll(
                () -> assertEquals(List.of(inside, outside), snapshot.mostUsed(2, today),
                        "day 29 of the window is in and day 30 is out"),
                () -> assertEquals(List.of(outside, inside), snapshot.mostUsed(2, today.minusDays(1)),
                        "read one day earlier, the same acts swap sides"));
    }

    @Test
    @DisplayName("Should drop a favourite of an unenrolled project on an activity write too")
    void dropsAFavouriteOnAnActivityWrite() {
        var gone = id();
        var enrolled = id();
        store.setFavourites(List.of(gone), Set.of(gone), 0);

        store.recordActivity(enrolled, Set.of(enrolled), 1);

        assertEquals(List.of(), store.read().favourites(), "The activity write drops the unenrolled favourite");
    }

    @Test
    @DisplayName("Should refuse a write whose revision cannot advance")
    void refusesAnExhaustedRevision() throws Exception {
        var project = id();
        var document = new ExplorerStore.Snapshot(List.of(), Map.of(), Long.MAX_VALUE);
        Files.write(base.resolve("explorer.json"), ExplorerCodec.write(base.resolve("explorer.json"), document));

        var enrolled = Set.of(project);
        var favourites = List.of(project);
        assertThrows(StoreRefusal.class, () -> store.setFavourites(favourites, enrolled, Long.MAX_VALUE),
                "An exhausted revision leaves the document as it is");
    }

    @Test
    @DisplayName("Should refuse an act whose daily count cannot advance")
    void refusesAnExhaustedDayCount() throws Exception {
        var project = id();
        var day = LocalDate.ofInstant(NOW, ZoneOffset.UTC).toString();
        var document = new ExplorerStore.Snapshot(List.of(),
                Map.of(project, new ExplorerStore.Activity(NOW, Map.of(day, Long.MAX_VALUE))), 1);
        Files.write(base.resolve("explorer.json"), ExplorerCodec.write(base.resolve("explorer.json"), document));

        var enrolled = Set.of(project);
        assertThrows(StoreRefusal.class, () -> store.recordActivity(project, enrolled, 1),
                "A count that cannot advance leaves the document as it is");
    }

    @Test
    @DisplayName("Should refuse a document with a member the schema does not name")
    void refusesAnUndeclaredMember() throws Exception {
        var valid = "{\"format_version\": %d, \"revision\": 0, \"favourites\": [], \"activity\": {}}"
                .formatted(ExplorerStore.FORMAT_VERSION);
        Files.writeString(base.resolve("explorer.json"),
                valid.replaceFirst("\\{", "{\"extra\": true, "), UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> store.read(),
                "An undeclared member is refused as an unreadable store");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(), "The refusal is unreadable");
    }

    private static String id() {
        return "p" + Generators.letterStrings(5, 10).next().toLowerCase(Locale.ROOT);
    }
}
