/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ProtectedDiffAcceptance;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.workflow.screening.AcceptedChanges.Acceptance;

/** The store {@code accepted-changes.json} of a plan: its member names are the contract. */
@EnableGeneratorController
@DisplayName("The accepted changes of a plan")
class AcceptedChangesTest {

    private static final Path FILE = Path.of("accepted-changes.json");
    private static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");

    private static Acceptance acceptance(String sourceId, String diffDigest) {
        return Acceptance.builder().sourceId(sourceId).headSha("def456").reason("seen").acceptedAt(NOW)
                .diffs(List.of(new ProtectedDiffAcceptance(".mcp.json", diffDigest))).build();
    }

    @Test
    @DisplayName("is read back as it was written, and answers the diffs of one source")
    void roundTrip() {
        var first = acceptance("pr_7", Generators.letterStrings(8, 64).next());
        var changes = new AcceptedChanges(List.of(first)).with(acceptance("pr_8", "other"));

        var read = AcceptedChanges.read(FILE, changes.write());

        assertAll("the store",
                () -> assertEquals(changes, read, "every acceptance should be read back"),
                () -> assertEquals(first.diffs(), read.of("pr_7"), "one source has its own diffs"),
                () -> assertEquals(List.of(), read.of("pr_9"), "an unknown source has no diff"));
    }

    @Test
    @DisplayName("is written in the format the specification names")
    void format() {
        var written = new String(new AcceptedChanges(List.of(acceptance("pr_7", "abc"))).write(),
                StandardCharsets.UTF_8);

        assertEquals("{\"format_version\":1,\"acceptances\":[{\"source_id\":\"pr_7\",\"head_sha\":\"def456\","
                + "\"reason\":\"seen\",\"accepted_at\":\"2026-12-17T10:00:00Z\",\"diffs\":[{\"path\":\".mcp.json\","
                + "\"diff_digest\":\"abc\"}]}]}", written, "the document should have the named members");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"format_version\":2,\"acceptances\":[]}", "{\"format_version\":1}",
            "{\"format_version\":1,\"acceptances\":[],\"more\":1}",
            "{\"format_version\":1,\"acceptances\":[{\"source_id\":\"pr_7\"}]}",
            "{\"format_version\":1,\"acceptances\":[{\"source_id\":\"pr_7\",\"more\":1}]}",
            "{\"format_version\":1,\"acceptances\":[{\"source_id\":\"pr_7\",\"head_sha\":\"a\",\"reason\":\"r\","
                    + "\"accepted_at\":\"2026-12-17T10:00:00Z\",\"diffs\":[]}]}",
            "{\"format_version\":1,\"acceptances\":[{\"source_id\":\"pr_7\",\"head_sha\":\"a\",\"reason\":\"r\","
                    + "\"accepted_at\":\"2026-12-17T10:00:00Z\",\"diffs\":[{\"path\":\"a\"}]}]}",
            "{\"format_version\":1,\"acceptances\":[{\"source_id\":\"pr_7\",\"head_sha\":\"a\",\"reason\":\"r\","
                    + "\"accepted_at\":\"2026-12-17T10:00:00Z\",\"diffs\":[{\"path\":\"a\",\"more\":\"b\"}]}]}",
            "{\"format_version\":1,\"acceptances\":[{\"source_id\":\"pr_7\",\"head_sha\":\"a\",\"reason\":\"r\","
                    + "\"accepted_at\":\"2026-12-17T10:00:00Z\",\"diffs\":[{\"path\":\"\",\"diff_digest\":\"b\"}]}]}"})
    @DisplayName("refuses another version, a missing or an undeclared member and an acceptance that covers nothing")
    void refusesDocuments(String document) {
        var content = document.getBytes(StandardCharsets.UTF_8);

        assertThrows(StoreRefusal.class, () -> AcceptedChanges.read(FILE, content), "the document should be refused");
    }

    @Test
    @DisplayName("refuses a blank id, a blank head and a reason outside its bounds")
    void refusesValues() {
        var valid = acceptance("pr_7", "abc");
        var tooLong = "x".repeat(SourceManifest.MAX_VERDICT_REASON + 1);

        assertAll("the values",
                () -> assertThrows(IllegalArgumentException.class, () -> new Acceptance(" ", valid.headSha(),
                        valid.reason(), NOW, valid.diffs()), "a blank source should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Acceptance("pr_7", " ",
                        valid.reason(), NOW, valid.diffs()), "a blank head should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Acceptance("pr_7", valid.headSha(),
                        "", NOW, valid.diffs()), "an empty reason should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Acceptance("pr_7", valid.headSha(),
                        tooLong, NOW, valid.diffs()), "a reason over the bound should be refused"));
    }
}
