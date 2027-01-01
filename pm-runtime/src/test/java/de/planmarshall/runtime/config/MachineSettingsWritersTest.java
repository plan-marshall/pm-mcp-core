/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The machine's settings this store owns (Store Schemas § Machine Configuration Store, State Catalogue § The Machine's
 * Settings): how a start takes its documents ({@code sources.documents_mode}), the durations of the one cleanup
 * ({@code cleanup}) and the machine's default of each plan behaviour axis ({@code plan_defaults}). Each write replaces its
 * own member and keeps the operator's other members; a change against the
 * revision another change already advanced the document past is refused with {@code conflict} and the current value,
 * so the first change wins and the second is refused.
 * <p>
 * The member names, the format version and the wire values are the specified document format. The revisions, the days
 * and the free text of the members the store copies through are generated.
 */
@EnableGeneratorController
@DisplayName("Machine settings writers")
class MachineSettingsWritersTest {

    @TempDir
    Path base;

    private Path file;
    private MachineConfigurationStore store;

    private long revision;
    private int maxBuildSlots;
    private int lspIdleTimeout;
    private int plansAfterDays;
    private int epicsAfterDays;
    private int remindAfterDays;

    /** Draws the generated values under the per-test generator controller, so a failing run names its seed. */
    @BeforeEach
    void createStore() {
        revision = Generators.longs(1, 1_000_000).next();
        maxBuildSlots = Generators.integers(1, 16).next();
        lspIdleTimeout = Generators.integers(60, 86_400).next();
        plansAfterDays = Generators.integers(CleanupDuration.MIN_DAYS, 365).next();
        epicsAfterDays = Generators.integers(CleanupDuration.MIN_DAYS, 365).next();
        remindAfterDays = Generators.integers(CleanupDurations.MIN_REMIND_DAYS, 30).next();
        store = new MachineConfigurationStore(MachineConfigurationStore.file(base), new TestLocks());
        file = base.resolve(MachineConfigurationStore.FILE_NAME);
    }

    /** @return the operator's document at the generated revision, with members the store copies through */
    private String document() {
        return """
                {"format_version":1,"revision":%d,"max_build_slots":%d,"lsp_idle_timeout_seconds":%d,
                 "credentials":{"store":"os"},
                 "harnesses":{"default":"claude"}}""".formatted(revision, maxBuildSlots, lspIdleTimeout);
    }

    private CleanupDurations durations() {
        return CleanupDurations.builder()
                .plansAfterDays(CleanupDuration.ofDays(plansAfterDays))
                .epicsAfterDays(CleanupDuration.ofDays(epicsAfterDays))
                .logsAfterDays(CleanupDuration.never())
                .reportsAfterDays(CleanupDuration.ofDays(CleanupDuration.DEFAULT_DAYS))
                .unenrolledAfterDays(CleanupDuration.never())
                .remindAfterDays(remindAfterDays)
                .build();
    }

    @Test
    @DisplayName("the documents mode is written and the other members survive")
    void documentsMode() throws Exception {
        Files.writeString(file, document(), UTF_8);

        store.writeDocumentsMode(DocumentsMode.MOVE, revision);
        var read = store.read();

        assertAll(
                () -> assertEquals(DocumentsMode.MOVE, read.documentsMode(), "The written mode must be read back"),
                () -> assertEquals(revision + 1, read.revision(), "A write increments the document revision"),
                () -> assertTrue(Files.readString(file, UTF_8).contains("\"credentials\":{\"store\":\"os\"}"),
                        "The operator's credential store survives the write"),
                () -> assertTrue(Files.readString(file, UTF_8).contains("\"harnesses\":{\"default\":\"claude\"}"),
                        "The operator's harness default survives the write"));
    }

    @Test
    @DisplayName("the cleanup durations are written and read back, never included")
    void cleanupDurations() throws Exception {
        Files.writeString(file, document(), UTF_8);

        store.writeCleanupDurations(durations(), revision);
        var read = store.read();

        assertAll(
                () -> assertEquals(durations(), read.cleanup(), "The written durations must be read back"),
                () -> assertEquals(revision + 1, read.revision(), "A write increments the document revision"),
                () -> assertTrue(Files.readString(file, UTF_8).contains("\"logs_after_days\":\"never\""),
                        "A never duration is written as the schema's string"),
                () -> assertTrue(Files.readString(file, UTF_8).contains("\"credentials\":"),
                        "The operator's credential store survives the write"));
    }

    @Test
    @DisplayName("of two documents-mode changes against one revision the second is refused")
    void documentsModeFirstChangeWins() throws Exception {
        Files.writeString(file, document(), UTF_8);

        store.writeDocumentsMode(DocumentsMode.COPY, revision);
        var conflict = assertThrows(SettingsConflict.class,
                () -> store.writeDocumentsMode(DocumentsMode.MOVE, revision),
                "A change against the consumed revision is refused");

        assertAll(
                () -> assertEquals(SettingsConflict.ERROR_CODE, conflict.code(), "The refusal carries the conflict code"),
                () -> assertEquals(SettingsConflict.HTTP_STATUS, conflict.status(), "The refusal carries status 409"),
                () -> assertEquals(DocumentsMode.COPY, conflict.currentValue().orElseThrow(), "The refusal names the current mode"),
                () -> assertEquals(DocumentsMode.COPY, store.read().documentsMode(),
                        "The refused change must not overwrite the first one"));
    }

    @Test
    @DisplayName("of two cleanup changes against one revision the second is refused")
    void cleanupFirstChangeWins() throws Exception {
        Files.writeString(file, document(), UTF_8);
        var accepted = durations();
        var refused = CleanupDurations.builder()
                .plansAfterDays(CleanupDuration.never())
                .epicsAfterDays(CleanupDuration.never())
                .logsAfterDays(CleanupDuration.never())
                .reportsAfterDays(CleanupDuration.never())
                .unenrolledAfterDays(CleanupDuration.never())
                .remindAfterDays(CleanupDurations.DEFAULT_REMIND_DAYS)
                .build();

        store.writeCleanupDurations(accepted, revision);
        var conflict = assertThrows(SettingsConflict.class,
                () -> store.writeCleanupDurations(refused, revision),
                "A change against the consumed revision is refused");

        assertAll(
                () -> assertEquals(accepted, conflict.currentValue().orElseThrow(), "The refusal names the current durations"),
                () -> assertEquals(accepted, store.read().cleanup(), "The refused change must not overwrite"),
                () -> assertEquals(revision + 1, store.read().revision(), "Only one write advances the revision"));
    }

    @Test
    @DisplayName("an absent document is created with the setting and the required members")
    void absentDocumentIsCreated() {
        store.writeDocumentsMode(DocumentsMode.ASK, 0L);
        store.writeCleanupDurations(durations(), 1L);

        var read = store.read();

        assertAll(
                () -> assertEquals(DocumentsMode.ASK, read.documentsMode(), "The created document holds the mode"),
                () -> assertEquals(durations(), read.cleanup(), "The created document holds the durations"),
                () -> assertEquals(2L, read.revision(), "Each creation write increments the revision"));
    }

    @Test
    @DisplayName("a write of one member keeps the other member of the document and sources")
    void otherMemberSurvives() throws Exception {
        Files.writeString(file, """
                {"format_version":1,"revision":%d,"max_build_slots":%d,"lsp_idle_timeout_seconds":%d,
                 "sources":{"documents_mode":"move"}}""".formatted(revision, maxBuildSlots, lspIdleTimeout), UTF_8);

        store.writeCleanupDurations(durations(), revision);
        var read = store.read();

        assertAll(
                () -> assertEquals(DocumentsMode.MOVE, read.documentsMode(),
                        "The documents mode survives a cleanup write"),
                () -> assertEquals(durations(), read.cleanup(), "The cleanup durations are written"));
    }

    @Test
    @DisplayName("an incomplete cleanup member keeps each explicit value and defaults the rest")
    void incompleteCleanupSurvives() throws Exception {
        Files.writeString(file, """
                {"format_version":1,"revision":%d,"max_build_slots":%d,"lsp_idle_timeout_seconds":%d,
                 "cleanup":{"plans_after_days":%d}}""".formatted(revision, maxBuildSlots, lspIdleTimeout,
                plansAfterDays), UTF_8);

        store.writeDocumentsMode(DocumentsMode.COPY, revision);
        var read = store.read();

        assertAll(
                () -> assertEquals(DocumentsMode.COPY, read.documentsMode(),
                        "The write records its own documents mode"),
                () -> assertTrue(Files.readString(file, UTF_8).contains("\"plans_after_days\":" + plansAfterDays),
                        "The incomplete cleanup member survives unchanged"),
                () -> assertEquals(CleanupDuration.ofDays(plansAfterDays), read.cleanup().plansAfterDays(),
                        "The explicit cleanup duration is reported, never a default"),
                () -> assertEquals(CleanupDurations.defaults().epicsAfterDays(), read.cleanup().epicsAfterDays(),
                        "An absent cleanup member reads at the schema default"));
    }

    @Test
    @DisplayName("the plan defaults are written and the other members survive")
    void planDefaultsMember() throws Exception {
        Files.writeString(file, document(), UTF_8);

        store.writePlanDefaults(planDefaults(), revision);
        var read = store.read();

        assertAll(
                () -> assertEquals(planDefaults(), read.planDefaults(), "The written plan defaults are read back"),
                () -> assertEquals(revision + 1, read.revision(), "A write increments the document revision"),
                () -> assertTrue(Files.readString(file, UTF_8).contains("\"posture\":\"full\""),
                        "The recorded posture is written"),
                () -> assertTrue(Files.readString(file, UTF_8).contains("\"credentials\":{\"store\":\"os\"}"),
                        "The operator's credential store survives the write"));
    }

    @Test
    @DisplayName("of two plan-default changes against one revision the second is refused")
    void planDefaultsFirstChangeWins() throws Exception {
        Files.writeString(file, document(), UTF_8);
        var accepted = planDefaults();
        var refused = PlanDefaults.builder().landing("landing.files").method("method.tests-after")
                .asking("ask.questions-only").build();

        store.writePlanDefaults(accepted, revision);
        var conflict = assertThrows(SettingsConflict.class,
                () -> store.writePlanDefaults(refused, revision),
                "A change against the consumed revision is refused");

        assertAll(
                () -> assertEquals(SettingsConflict.ERROR_CODE, conflict.code(), "The refusal carries the conflict code"),
                () -> assertEquals(SettingsConflict.HTTP_STATUS, conflict.status(), "The refusal carries status 409"),
                () -> assertEquals(accepted, conflict.currentValue().orElseThrow(), "The refusal names the current defaults"),
                () -> assertEquals(accepted, store.read().planDefaults(),
                        "The refused change must not overwrite the first one"),
                () -> assertEquals(revision + 1, store.read().revision(), "Only one write advances the revision"));
    }

    @Test
    @DisplayName("an incomplete plan-defaults member keeps its explicit value and defaults the rest")
    void incompletePlanDefaultsSurvive() throws Exception {
        Files.writeString(file, """
                {"format_version":1,"revision":%d,"max_build_slots":%d,"lsp_idle_timeout_seconds":%d,
                 "plan_defaults":{"posture":"full"}}""".formatted(revision, maxBuildSlots, lspIdleTimeout), UTF_8);

        store.writeDocumentsMode(DocumentsMode.COPY, revision);
        var read = store.read();

        assertAll(
                () -> assertEquals("full", read.planDefaults().posture(),
                        "The explicit posture is read, never defaulted away"),
                () -> assertEquals(PlanDefaults.shipped().landing(), read.planDefaults().landing(),
                        "An absent landing reads at the schema default"),
                () -> assertEquals(PlanDefaults.shipped().asking(), read.planDefaults().asking(),
                        "An absent asking reads at the schema default"),
                () -> assertTrue(Files.readString(file, UTF_8).contains("\"plan_defaults\":{\"posture\":\"full\"}"),
                        "The incomplete member survives another setting's write"));
    }

    @Test
    @DisplayName("the codec refuses a plan default that is no variant of its axis")
    void refusesUnknownPlanDefault() {
        var unknown = document().replace("\"credentials\"", "\"plan_defaults\":{\"landing\":\"landing.squash\"},"
                + "\"credentials\"").getBytes(UTF_8);

        assertThrows(StoreRefusal.class, () -> MachineConfigurationCodec.read(file, unknown),
                "An unknown landing variant is refused");
    }

    private PlanDefaults planDefaults() {
        return PlanDefaults.builder()
                .landing("landing.main")
                .method("method.test-first")
                .asking("ask.key-points")
                .posture("full")
                .build();
    }

    @Test
    @DisplayName("the codec refuses a duration below the schema minimum and an unknown mode")
    void refusesInvalidValues() {
        var belowMinimum = CleanupDuration.MIN_DAYS - 1;
        var unknownMode = document().replace("\"credentials\"", "\"sources\":{\"documents_mode\":\"keep\"},"
                + "\"credentials\"").getBytes(UTF_8);
        var tooShort = document().replace("\"credentials\"", "\"cleanup\":{\"plans_after_days\":"
                + belowMinimum + "},\"credentials\"").getBytes(UTF_8);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> CleanupDuration.ofDays(belowMinimum), "A duration below seven days is refused"),
                () -> assertThrows(StoreRefusal.class,
                        () -> MachineConfigurationCodec.read(file, unknownMode),
                        "An unknown documents mode is refused"),
                () -> assertThrows(StoreRefusal.class,
                        () -> MachineConfigurationCodec.read(file, tooShort),
                        "A duration below the schema minimum is refused"));
    }
}
