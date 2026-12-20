/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The shared helpers of the archive deletions: measuring a store without its tombstone, naming the deletion refusal,
 * and finding an undischarged owed item in an archived status.
 */
@EnableGeneratorController
@DisplayName("Archive deletion helpers")
class ArchiveDeletionTest {

    @TempDir
    Path base;

    private static WorkflowStatus statusWithOwed(String owed) {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        return WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(planId)
                .title("Plan " + planId).phase("completed").state("plan.ended").outcome(PlanOutcome.MERGED)
                .callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of())
                .createdAt(now).phaseEnteredAt(now).updatedAt(now)
                .retained(owed == null ? Map.of() : Map.of("owed", owed)).build();
    }

    @Test
    @DisplayName("sizeOf returns zero for a missing root and sums regular files except the tombstone")
    void sizeOfMissingRootAndExceptTombstone() {
        var root = base.resolve("archive").resolve("plan-" + CoreGenerators.lowerCaseWords(3, 8).next());
        var missing = ArchiveDeletion.sizeOf(root, "deleted.json");
        var content = Generators.letterStrings(5, 20).next();
        try {
            Files.createDirectories(root.resolve("nested"));
            Files.writeString(root.resolve("request.md"), content);
            Files.writeString(root.resolve("nested").resolve("log.txt"), content);
            Files.writeString(root.resolve("deleted.json"), content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        var size = ArchiveDeletion.sizeOf(root, "deleted.json");

        assertAll("the directory size",
                () -> assertEquals(0L, missing, "a missing root measures zero bytes"),
                () -> assertEquals(2L * content.length(), size, "the tombstone is excluded from the size"));
    }

    @Test
    @DisplayName("reasonOf maps access denied, missing file and other IO failures to their wire reasons")
    void reasonOfMapsIoFailures() {
        var message = Generators.letterStrings(3, 10).next();

        assertAll("the IO reasons",
                () -> assertEquals("access_denied", ArchiveDeletion.reasonOf(new AccessDeniedException(message)),
                        "access denied maps to access_denied"),
                () -> assertEquals("not_found", ArchiveDeletion.reasonOf(new NoSuchFileException(message)),
                        "a missing file maps to not_found"),
                () -> assertEquals("io_failure", ArchiveDeletion.reasonOf(new IOException(message)),
                        "any other IO failure maps to io_failure"));
    }

    @Test
    @DisplayName("hasUndischargedOwed reads a non-array as false and a discharged or malformed owed member")
    void hasUndischargedOwedReadsTheOwedMember() {
        var owedId = "O-" + Generators.integers(1, 10).next();
        var nonArray = ArchiveDeletion.hasUndischargedOwed(statusWithOwed("123"));
        var discharged = ArchiveDeletion.hasUndischargedOwed(statusWithOwed(
                "[{\"owed_id\":\"" + owedId + "\",\"discharged_at\":\"2026-12-19T00:00:00Z\"}]"));
        var noOwed = ArchiveDeletion.hasUndischargedOwed(statusWithOwed(null));
        var pending = statusWithOwed("[{\"owed_id\":\"" + owedId + "\",\"discharged_at\":null}]");
        var malformed = statusWithOwed("[x]");

        assertAll("the owed member",
                () -> assertFalse(nonArray, "a non-array owed member holds no undischarged item"),
                () -> assertFalse(discharged, "a discharged item leaves nothing undischarged"),
                () -> assertFalse(noOwed, "an absent owed member holds nothing undischarged"),
                () -> assertTrue(ArchiveDeletion.hasUndischargedOwed(pending),
                        "a null discharged_at stays undischarged"),
                () -> assertThrows(UncheckedIOException.class,
                        () -> ArchiveDeletion.hasUndischargedOwed(malformed),
                        "a malformed owed member fails the read"));
    }
}
