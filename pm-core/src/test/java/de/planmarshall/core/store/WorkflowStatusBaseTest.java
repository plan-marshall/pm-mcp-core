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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The base a plan was made on in its status: {@code main_sha} and the facts beside it. The member names are the contract
 * of the status schema.
 */
@EnableGeneratorController
@DisplayName("The base of a plan in its status")
class WorkflowStatusBaseTest {

    private static WorkflowStatus status(Map<String, String> retained) {
        var at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        return WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId("plan-base").phase("phase-1-init")
                .state("init.classify").callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of()).createdAt(at)
                .phaseEnteredAt(at).updatedAt(at).retained(retained).build();
    }

    @Test
    @DisplayName("holds the commit after a write and a read of the document, and none before the stamp")
    void mainSha() {
        var commit = Generators.strings("0123456789abcdef", 40, 40).next();

        var read = WorkflowStatusCodec.read(Path.of("status.json"),
                WorkflowStatusCodec.write(status(Map.of()).withMainSha(commit)));

        assertAll(
                () -> assertEquals(Optional.of(commit), read.mainSha(), "the document holds the commit"),
                () -> assertEquals(Optional.empty(), status(Map.of()).mainSha(), "no stamp is no commit"),
                () -> assertThrows(IllegalArgumentException.class, () -> read.withMainSha("main"),
                        "a branch name is no commit"));
    }

    @Test
    @DisplayName("reads a commit another writer spelled with an escape, and none in a member that is no string")
    void spelledMainSha() {
        var commit = "a" + Generators.strings("0123456789abcdef", 39, 39).next();
        var digits = "1".repeat(40);

        assertAll(
                () -> assertEquals(Optional.of(commit),
                        status(Map.of("main_sha", "\"\\u0061" + commit.substring(1) + "\"")).mainSha(),
                        "the escape is the character it stands for"),
                () -> assertEquals(Optional.empty(), status(Map.of("main_sha", digits)).mainSha(),
                        "a number is no commit"),
                () -> assertEquals(Optional.empty(), status(Map.of("main_sha", "\"" + commit)).mainSha(),
                        "a torn text is no commit"));
    }

    @Test
    @DisplayName("adds a fact once and keeps the others with everything in them")
    void facts() {
        var kept = "\"ci_status\":{\"checks\":[1,2]}";

        var torn = status(Map.of("facts", "{\"torn"));

        var once = status(Map.of("facts", "{" + kept + "}")).withFact("base_not_fetched");

        assertAll(
                () -> assertEquals("{" + kept + ",\"base_not_fetched\":true}", once.retained().get("facts"),
                        "the other fact is kept as it was"),
                () -> assertEquals(once.retained(), once.withFact("base_not_fetched").retained(),
                        "the fact is there once"),
                () -> assertEquals("{\"base_not_fetched\":true}",
                        status(Map.of()).withFact("base_not_fetched").retained().get("facts"),
                        "the first fact opens the object"),
                () -> assertThrows(UncheckedIOException.class,
                        () -> torn.withFact("base_not_fetched"),
                        "facts that are no JSON are not replaced"));
    }
}
