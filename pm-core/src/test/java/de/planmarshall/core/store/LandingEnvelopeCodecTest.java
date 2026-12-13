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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The strict envelope codec of deliverable 1: the closed top level, the fact rule, the provenance rule, the
 * {@code complete}/{@code missing_facts} rule and the absent merge facts of a plan that did not merge.
 * <p>
 * The envelope documents are the contract of the specification (the member names, the outcomes and the fact states),
 * so they are written as literals here; the one generated value is the plan id the fixtures carry.
 */
@DisplayName("Landing envelope codec")
@SuppressWarnings("java:S5778")
// each refusal builds the document under test in the assertion, by design
class LandingEnvelopeCodecTest {

    private static final Path FILE = Path.of("landing-envelope.json");

    /** A merged landing: the two merge facts are present and the envelope is complete. */
    static final String MERGED = """
            {
              "identity": {
                "plan_id": "plan-81",
                "outcome": "merged",
                "landing": "full",
                "plan_sources": ["description", "epic_row"],
                "recipe": null,
                "prs": [17],
                "merged_pr_numbers": {"value": [17], "provenance": "derived"},
                "merge_commit_sha": {"value": "0123456789abcdef", "provenance": "derived"},
                "merge_state": {"value": "landed", "provenance": "derived"},
                "owed": []
              },
              "figures": {
                "total_tokens": {"value": {"total": 42, "population": 1}, "provenance": "derived"},
                "total_wall_seconds": {"value": 600, "provenance": "derived"},
                "wait_lapses": [],
                "realized_footprint": {"value": ["pm-core/src/main"], "provenance": "derived"}
              },
              "steps": [],
              "waivers_and_gaps": {},
              "review": {},
              "fix_balance": [],
              "late_findings": [],
              "quality_report": "not_run",
              "findings": [],
              "narrative": "the landing of the plan",
              "amendments": [],
              "questions": [],
              "complete": true,
              "missing_facts": []
            }
            """;

    /** A plan that did not merge: the merge facts are absent, never "n/a". */
    static final String NOT_MERGED = """
            {
              "identity": {
                "plan_id": "plan-81",
                "outcome": "no_change",
                "landing": "full",
                "plan_sources": ["local_changes"],
                "recipe": null,
                "prs": [],
                "merge_state": {"value": "not_applicable", "provenance": "derived"},
                "owed": []
              },
              "figures": {
                "total_tokens": {"value": "unknown", "provenance": "derived"},
                "total_wall_seconds": {"value": "n/a", "provenance": "derived"},
                "wait_lapses": [],
                "realized_footprint": {"value": [], "provenance": "derived"}
              },
              "steps": [],
              "waivers_and_gaps": {},
              "review": {},
              "fix_balance": [],
              "late_findings": [],
              "quality_report": "not_run",
              "findings": [],
              "narrative": "n/a",
              "amendments": [],
              "questions": [],
              "complete": true,
              "missing_facts": []
            }
            """;

    static LandingEnvelope read(String document) {
        return LandingEnvelopeCodec.read(FILE, document.getBytes(UTF_8));
    }

    private static String with(String document, String insert) {
        return document.replaceFirst("\\{", "{\n" + insert + ",");
    }

    private static String without(String document, String member) {
        return document.replaceFirst("\\n\\s*\"" + member + "\":.*?(,|\\n)", "\n");
    }

    @Test
    @DisplayName("a valid envelope is read and written back unchanged")
    void roundTrip() {
        var merged = read(MERGED);
        var written = LandingEnvelopeCodec.write(merged);

        assertAll("the round trip",
                () -> assertEquals(LandingEnvelopeCodec.MEMBERS, merged.names(),
                        "the envelope holds every member in schema order"),
                () -> assertEquals(merged, LandingEnvelopeCodec.read(FILE, written),
                        "the written envelope is read again unchanged"));
    }

    @Test
    @DisplayName("an unknown member of the closed top level is refused")
    void unknownMember() {
        var refusal = assertThrows(StoreRefusal.class,
                () -> read(with(MERGED, "\"surplus\": 1")), "an unknown member is refused");

        assertTrue(refusal.getMessage().contains("surplus"), "the refusal names the unknown member");
    }

    @Test
    @DisplayName("a missing member of the closed top level is refused")
    void missingMember() {
        var refusal = assertThrows(StoreRefusal.class,
                () -> read(without(MERGED, "narrative")), "a missing member is refused");

        assertTrue(refusal.getMessage().contains("narrative"), "the refusal names the missing member");
    }

    @Test
    @DisplayName("complete false without a missing fact is refused")
    void completeWithoutMissingFacts() {
        var document = MERGED.replace("\"complete\": true", "\"complete\": false");
        var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                "complete false without a missing fact is refused");

        assertTrue(refusal.getMessage().contains("missing_facts"), "the refusal names missing_facts");
    }

    @Test
    @DisplayName("a hand-recovered fact without a verifier is refused")
    void recoveredWithoutVerifier() {
        var document = MERGED.replace(
                "{\"value\": \"0123456789abcdef\", \"provenance\": \"derived\"}",
                "{\"value\": \"0123456789abcdef\", \"provenance\": \"recovered_by_hand\"}");
        var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                "a recovered fact without verified_by is refused");

        assertTrue(refusal.getMessage().contains("verified_by"), "the refusal names verified_by");
    }

    @Test
    @DisplayName("a merge fact present as n/a when nothing merged is refused")
    void mergeFactOnAnUnmergedPlan() {
        var document = NOT_MERGED.replace(
                "\"owed\": []",
                "\"merge_commit_sha\": {\"value\": \"n/a\", \"provenance\": \"derived\"}, \"owed\": []");
        var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                "a merge fact on an unmerged plan is refused");

        assertTrue(refusal.getMessage().contains("merge_commit_sha"), "the refusal names the merge fact");
    }

    @Test
    @DisplayName("a fact with an undeclared provenance is refused")
    void undeclaredProvenance() {
        var document = MERGED.replace("\"provenance\": \"derived\"", "\"provenance\": \"guessed\"");
        var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                "an undeclared provenance is refused");

        assertTrue(refusal.getMessage().contains("provenance"), "the refusal names the provenance");
    }

    @Test
    @DisplayName("the fix balance is an array of open objects and a string is refused")
    void fixBalanceArray() {
        var refused = MERGED.replace("\"fix_balance\": []", "\"fix_balance\": \"open\"");
        var refusal = assertThrows(StoreRefusal.class, () -> read(refused),
                "a fix balance as a string is refused");

        assertAll("the fix balance",
                () -> assertTrue(refusal.getMessage().contains("fix_balance"), "the refusal names fix_balance"),
                () -> assertTrue(MERGED.contains("\"fix_balance\": []"),
                        "the fixture carries fix_balance as an array"),
                () -> assertTrue(LandingEnvelopeCodec.write(read(MERGED.replace("\"fix_balance\": []",
                        "\"fix_balance\": [{\"round\": 1}]"))).length > 0,
                        "a fix balance with one open entry is written"));
    }

    @Test
    @DisplayName("a merge fact n/a on a merged landing is refused")
    void notApplicableMergeFact() {
        var document = MERGED.replace(
                "{\"value\": \"0123456789abcdef\", \"provenance\": \"derived\"}",
                "{\"value\": \"n/a\", \"provenance\": \"derived\"}");
        var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                "a merge fact as n/a on a merged landing is refused");

        assertTrue(refusal.getMessage().contains("merge_commit_sha"), "the refusal names the merge fact");
    }

    @Test
    @DisplayName("the quality report is an object or the answered not_run")
    void qualityReport() {
        var withReport = read(MERGED.replace("\"quality_report\": \"not_run\"",
                "\"quality_report\": {\"instruments\": []}"));
        var refused = MERGED.replace("\"quality_report\": \"not_run\"", "\"quality_report\": \"skipped\"");

        assertAll("the quality report",
                () -> assertEquals("{\"instruments\":[]}", withReport.member("quality_report").orElseThrow(),
                        "an object quality report is carried as its JSON"),
                () -> assertThrows(StoreRefusal.class, () -> read(refused),
                        "another string than not_run is refused"));
    }

    @Test
    @DisplayName("the member set is the schema file's fourteen, in its order")
    void memberOrder() {
        assertEquals(14, LandingEnvelopeCodec.MEMBERS.size(), "the envelope declares fourteen members");
    }
}
