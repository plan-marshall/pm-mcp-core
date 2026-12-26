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
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The landing store appends one record per plan under the epic lock, refuses a second record of one plan and a record
 * the strict codec refuses, repairs a torn tail before an append, and lists lock-free with an unreadable line named.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Landing store")
class LandingStoreTest {

    @TempDir
    Path base;

    private String project;
    private String epicId;
    private Path ledgerDirectory;
    private RecordingLockManager locks;
    private LandingStore store;
    private AuditSink auditSink;

    @BeforeEach
    void createStore() throws Exception {
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        ledgerDirectory = base.resolve("epics").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        locks = new RecordingLockManager();
        store = new LandingStore(ledgerDirectory, LockKey.epic(base, project, epicId), locks);
        auditSink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    /** The store's path derived from the ledger layout of the specification, never from the store under test. */
    private Path file() {
        return ledgerDirectory.resolve("landings.jsonl");
    }

    private static LandingRecord at(String planId) {
        return new LandingRecord(LandingRecord.FORMAT_VERSION, planId,
                CoreGenerators.landingEnvelopes(planId).next());
    }

    @Test
    @DisplayName("an appended record is contained, listed and found")
    void appendThenRead() {
        var landing = at("plan-store");

        var appended = store.append(auditSink, landing);

        assertAll("the appended record",
                () -> assertEquals(landing, appended, "the append returns the record it wrote"),
                () -> assertTrue(store.contains("plan-store"), "the store contains the plan"),
                () -> assertEquals(1, store.list().records().size(), "the store lists the one record"),
                () -> assertEquals(landing, store.find("plan-store").orElseThrow(),
                        "the store finds the record by its plan"),
                () -> assertFalse(store.contains("plan-absent"), "an unknown plan is not contained"));
    }

    @Test
    @DisplayName("a second record of one plan is refused and nothing is written")
    void secondRecordRefused() {
        store.append(auditSink, at("plan-twice"));

        var refusal = assertThrows(IllegalStateException.class,
                () -> store.append(auditSink, at("plan-twice")), "the second record is refused");

        assertAll("the refusal",
                () -> assertTrue(refusal.getMessage().contains("plan-twice"), "the refusal names the plan"),
                () -> assertEquals(1, store.list().records().size(), "the store still holds one record"));
    }

    @Test
    @DisplayName("a torn tail is repaired before the record is appended")
    void tornTailIsRepaired() throws Exception {
        Files.writeString(file(), "{\"format_version\":1", UTF_8, StandardOpenOption.CREATE,
                StandardOpenOption.APPEND);

        store.append(auditSink, at("plan-torn"));

        assertAll("the torn tail",
                () -> assertEquals(1, store.list().records().size(), "the record after the torn tail is read"),
                () -> assertEquals("plan-torn", store.list().records().getFirst().planId(),
                        "the read record is the appended one"),
                () -> assertTrue(store.list().unreadable().isEmpty(), "nothing is unreadable after the repair"));
    }

    @Test
    @DisplayName("an unreadable complete line is named and the others stay readable")
    void unreadableLineNamed() throws Exception {
        store.append(auditSink, at("plan-ok"));
        Files.writeString(file(), "not a record\n", UTF_8, StandardOpenOption.APPEND);

        var listing = store.list();

        assertAll("the unreadable line",
                () -> assertEquals(1, listing.records().size(), "the readable record stays readable"),
                () -> assertEquals(1, listing.unreadable().size(), "the unreadable line is named"),
                () -> assertEquals(2, listing.unreadable().getFirst().line(), "the line number counts from one"),
                () -> assertTrue(listing.unreadable().getFirst().reason().contains("landings.jsonl"),
                        "the refusal names the store"));
    }

    @Test
    @DisplayName("a plan whose only landing line is corrupt answers indeterminate and cannot be appended again")
    void corruptLineIsIndeterminate() throws Exception {
        var plan = generatedPlanId();
        Files.writeString(file(), "not a record\n", UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);

        var findRefusal = assertThrows(IllegalStateException.class, () -> store.find(plan),
                "an unreadable line makes the lookup indeterminate");
        var containsRefusal = assertThrows(IllegalStateException.class, () -> store.contains(plan),
                "contains cannot answer absent for an unreadable line");
        var appendRefusal = assertThrows(IllegalStateException.class,
                () -> store.append(auditSink, at(plan)),
                "the append is refused on an indeterminate plan");

        assertAll("the indeterminate landing store",
                () -> assertTrue(findRefusal.getMessage().contains(plan), "the refusal names the plan"),
                () -> assertTrue(findRefusal.getMessage().contains("indeterminate"), "the refusal names the state"),
                () -> assertTrue(containsRefusal.getMessage().contains(plan), "contains names the plan"),
                () -> assertTrue(appendRefusal.getMessage().contains(plan), "the append names the plan"),
                () -> assertEquals(1, lineCount(), "nothing is written for the refused append"),
                () -> assertTrue(store.list().records().isEmpty(), "no readable record is present"));
    }

    @Test
    @DisplayName("a readable line of the plan answers found beside a corrupt line of another plan")
    void readableRecordBesideCorruptLineIsFound() throws Exception {
        var plan = generatedPlanId();
        var landing = at(plan);
        store.append(auditSink, landing);
        Files.writeString(file(), "not a record\n", UTF_8, StandardOpenOption.APPEND);

        assertAll("the found record",
                () -> assertEquals(landing, store.find(plan).orElseThrow(), "the readable record is found"),
                () -> assertTrue(store.contains(plan), "the plan is contained"),
                () -> assertEquals(1, store.list().records().size(), "the readable record is listed"),
                () -> assertEquals(1, store.list().unreadable().size(), "the corrupt line is named"));
    }

    @Test
    @DisplayName("a store without a corrupt line answers absent and appends")
    void absentWithoutCorruptLineAppends() {
        var plan = generatedPlanId();
        var landing = at(plan);

        assertAll("the absent plan",
                () -> assertTrue(store.find(plan).isEmpty(), "an unknown plan is absent"),
                () -> assertFalse(store.contains(plan), "an unknown plan is not contained"),
                () -> assertEquals(landing, store.append(auditSink, landing), "the append writes the first record"),
                () -> assertEquals(landing, store.find(plan).orElseThrow(), "the appended record is found"));
    }

    @Test
    @DisplayName("a record the strict codec refuses is not written")
    void refusedRecordIsNotWritten() {
        var broken = new LandingEnvelope(Map.ofEntries(
                Map.entry(LandingEnvelopeCodec.FIELD_IDENTITY, validIdentity()),
                Map.entry(LandingEnvelopeCodec.FIELD_FIGURES, validFigures()),
                Map.entry(LandingEnvelopeCodec.FIELD_STEPS, "[]"),
                Map.entry(LandingEnvelopeCodec.FIELD_WAIVERS_AND_GAPS, "{}"),
                Map.entry(LandingEnvelopeCodec.FIELD_REVIEW, "{}"),
                Map.entry(LandingEnvelopeCodec.FIELD_FIX_BALANCE, "[]"),
                Map.entry(LandingEnvelopeCodec.FIELD_SIZE_BEFORE_FIX, "\"unknown\""),
                Map.entry(LandingEnvelopeCodec.FIELD_SIZE_AT_LANDING, "\"unknown\""),
                Map.entry(LandingEnvelopeCodec.FIELD_BINARY_FILES, "[]"),
                Map.entry(LandingEnvelopeCodec.FIELD_LATE_FINDINGS, "[]"),
                Map.entry(LandingEnvelopeCodec.FIELD_QUALITY_REPORT, "\"not_run\""),
                Map.entry(LandingEnvelopeCodec.FIELD_FINDINGS, "[]"),
                Map.entry(LandingEnvelopeCodec.FIELD_NARRATIVE, "\"n/a\""),
                Map.entry(LandingEnvelopeCodec.FIELD_AMENDMENTS, "[]"),
                Map.entry(LandingEnvelopeCodec.FIELD_QUESTIONS, "[]"),
                Map.entry(LandingEnvelopeCodec.FIELD_COMPLETE, "false"),
                Map.entry(LandingEnvelopeCodec.FIELD_MISSING_FACTS, "[]")));

        var refusal = assertThrows(StoreRefusal.class,
                () -> store.append(auditSink, new LandingRecord(LandingRecord.FORMAT_VERSION, "plan-refused",
                        broken)), "the codec refuses the record");

        assertAll("the refused record",
                () -> assertTrue(refusal.getMessage().contains("missing_facts"), "the refusal names the rule"),
                () -> assertFalse(Files.exists(file()), "nothing is written for the refused record"));
    }

    @Test
    @DisplayName("contains and list take no lock")
    void lockFreeReads() {
        locks.reset();

        store.contains("plan-absent");
        store.list();

        assertEquals(0, locks.transactions(), "no transaction is opened by a read");
    }

    private static String generatedPlanId() {
        return "plan-" + CoreGenerators.lowerCaseWords(4, 12).next();
    }

    private int lineCount() {
        try {
            return Files.readAllLines(file()).size();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String validIdentity() {
        return """
                {"plan_id":"plan-refused","outcome":"no_change","landing":"full","plan_sources":["local_changes"],\
                "recipe":null,"prs":[],"merge_state":{"value":"not_applicable","provenance":"derived"},"owed":[]}""";
    }

    private static String validFigures() {
        return """
                {"total_tokens":{"value":"unknown","provenance":"derived"},\
                "total_wall_seconds":{"value":"n/a","provenance":"derived"},"wait_lapses":[],\
                "realized_footprint":{"value":[],"provenance":"derived"}}""";
    }
}
