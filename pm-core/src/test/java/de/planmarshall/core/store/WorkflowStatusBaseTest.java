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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The base a plan was made on in its status: {@code main_sha} and the facts beside it, and the last push of its branch,
 * {@code branch_pushed_at}. The member names are the contract of the status schema.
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
    @DisplayName("names the instant of the last push for the head that was pushed, and for no other")
    void pushOfTheHead() {
        var at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        var head = "a" + Generators.strings("0123456789abcdef", 39, 39).next();
        var other = "b" + head.substring(1);
        var member = "{\"at\":\"" + at + "\",\"head_sha\":\"" + head + "\"}";

        var read = WorkflowStatusCodec.read(Path.of("status.json"),
                WorkflowStatusCodec.write(status(Map.of("branch_pushed_at", member))));

        assertAll(
                () -> assertEquals(Optional.of(new BranchPush(at, head)), read.branchPushedAt(),
                        "the document holds the last push"),
                () -> assertEquals(Optional.of(at), read.pushedAt(head), "the pushed head has its instant"),
                () -> assertEquals(Optional.empty(), read.pushedAt(other), "another head was not pushed then"),
                () -> assertEquals(member, read.retained().get("branch_pushed_at"),
                        "the member is written back as it was read"));
    }

    @ParameterizedTest(name = "{0}")
    // the shapes another writer or a torn file can leave; the member names are the contract
    @ValueSource(strings = {"null", "{}", "[]", "\"2026-12-01T10:00:00Z\"", "{\"at\":\"2026-12-01T10:00:00Z\"}",
            "{\"head_sha\":\"0123456789abcdef0123456789abcdef01234567\"}",
            "{\"at\":1700000000,\"head_sha\":\"0123456789abcdef0123456789abcdef01234567\"}",
            "{\"at\":\"yesterday\",\"head_sha\":\"0123456789abcdef0123456789abcdef01234567\"}",
            "{\"at\":\"2026-12-01T10:00:00Z\",\"head_sha\":\"main\"}",
            "{\"at\":\"2026-12-01T10:00:00Z\",\"head_sha\":[1]}",
            "{\"at\":\"2026-12-01T10:00:00Z\",\"head_sha\":\"0123456789abcdef0123456789abcdef01234567\""})
    @DisplayName("names no push where the member holds none that can be read")
    void unreadablePush(String member) {
        var status = status(Map.of("branch_pushed_at", member));

        assertAll(
                () -> assertEquals(Optional.empty(), status.branchPushedAt(), "no push can be read from the member"),
                () -> assertEquals(Optional.empty(), status.pushedAt("0123456789abcdef0123456789abcdef01234567"),
                        "no head has an instant then"));
    }

    @Test
    @DisplayName("names no push before the first one, and reads past a member it does not know")
    void pushBesideAnotherMember() {
        var head = Generators.strings("0123456789abcdef", 40, 40).next();
        // contract: the two members of the schema; the third is another writer's
        var member = "{\"remote\":{\"head_sha\":\"x\"},\"at\":\"2026-12-01T10:00:00Z\",\"head_sha\":\"" + head + "\"}";

        assertAll(
                () -> assertEquals(Optional.empty(), status(Map.of()).branchPushedAt(), "no push is recorded yet"),
                () -> assertEquals(Optional.of(Instant.parse("2026-12-01T10:00:00Z")),
                        status(Map.of("branch_pushed_at", member)).pushedAt(head),
                        "another member does not hide the push"));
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
