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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.store.WorkflowStatus.PolicyCounter;
import de.planmarshall.core.store.WorkflowStatus.RoundRecord;

/**
 * The policy-counter schema and its codec parity (PM-WF-7, Store Schemas § Remediation Budget Accounting): the closed
 * members and their order, the round record's members and bounds, and the record's validation of them. The schema file
 * is the contract; the member names are its wire names.
 */
@DisplayName("Policy counter schema parity")
class PolicyCounterSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/policy-counter.schema.json";
    private static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";
    private static final Map<String, String> TESTS = Map.of("F-1", "src/AppTest.java:rejects");

    @Test
    @DisplayName("the schema's members and required set are those of the policy counter")
    void membersAndRequiredMatch() {
        var schema = SchemaResource.load(SCHEMA);
        var properties = SchemaResource.object(schema.get("properties"));
        var required = SchemaResource.array(schema.get("required")).stream().map(String::valueOf).toList();

        assertAll("the policy counter schema",
                () -> assertEquals(List.of("retry_used", "renewed_from", "fix_used", "last_retry", "rounds"),
                        List.copyOf(properties.keySet().stream().map(String::valueOf).toList()),
                        "the members are the codec's members in write order"),
                () -> assertEquals(List.of("retry_used", "fix_used"), required,
                        "the two counters are the required members"),
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the schema declares no additional properties"));
    }

    @Test
    @DisplayName("the round record's members, required set, bounds and commit pattern are the schema's")
    void roundRecordMatchesSchema() {
        var schema = SchemaResource.load(SCHEMA);
        var properties = SchemaResource.object(schema.get("properties"));
        var rounds = SchemaResource.object(properties.get("rounds"));
        var items = SchemaResource.object(rounds.get("items"));
        var itemProperties = SchemaResource.object(items.get("properties"));
        var required = SchemaResource.array(items.get("required")).stream().map(String::valueOf)
                .collect(Collectors.toUnmodifiableSet());
        var fixCommit = SchemaResource.object(itemProperties.get("fix_commit"));
        var pattern = Pattern.compile(String.valueOf(fixCommit.get("pattern")));
        var findingItems = SchemaResource.object(SchemaResource.object(itemProperties.get("findings")).get("items"));
        var findingPattern = Pattern.compile(String.valueOf(findingItems.get("pattern")));

        assertAll("the round record schema",
                () -> assertEquals(List.of("round", "findings", "reproduced_tests", "fix_commit"),
                        List.copyOf(itemProperties.keySet().stream().map(String::valueOf).toList()),
                        "the round record members are the codec's write order"),
                () -> assertEquals(Set.of("round", "findings", "reproduced_tests", "fix_commit"), required,
                        "all four members are required"),
                () -> assertEquals(1, ((Number) SchemaResource.object(itemProperties.get("round")).get("minimum"))
                        .intValue(), "the round starts at one"),
                () -> assertFalse(findingPattern.matcher(" ").find(),
                        "the finding pattern refuses a blank identifier"),
                () -> assertTrue(findingPattern.matcher("F-1").find(),
                        "the finding pattern admits a nonblank identifier"),
                () -> assertEquals(Boolean.FALSE, items.get("additionalProperties"),
                        "the round object declares no additional properties"),
                () -> assertTrue(pattern.matcher(COMMIT).matches(), "the commit pattern admits a full object name"),
                () -> assertEquals("^[0-9a-f]{40}$", pattern.pattern(), "the commit pattern is the 40-hex grammar"));
    }

    @Test
    @DisplayName("the schema's member order agrees with the codec's written output")
    void schemaAgreesWithCodecOutput() {
        var schema = SchemaResource.load(SCHEMA);
        var schemaCounter = SchemaResource.object(schema.get("properties"));
        var schemaRound = SchemaResource.object(SchemaResource.object(SchemaResource.object(
                schemaCounter.get("rounds")).get("items")).get("properties"));
        var counter = new PolicyCounter(1, 1, null, null,
                List.of(new RoundRecord(1, List.of("F-1"), TESTS, COMMIT)));
        var instant = Instant.parse("2026-01-01T00:00:00Z");
        var status = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId("policy-schema")
                .phase("phase-5-execute")
                .state("execute.deliverable-build")
                .callStack(List.of())
                .policyCounters(Map.of("qgate-findings", counter))
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(instant)
                .phaseEnteredAt(instant)
                .updatedAt(instant)
                .retained(Map.of())
                .build();
        var written = SchemaResource.object(SchemaResource.parse(
                new String(WorkflowStatusCodec.write(status), StandardCharsets.UTF_8)));
        var writtenCounter = SchemaResource.object(
                SchemaResource.object(written.get("policy_counters")).get("qgate-findings"));
        var writtenRound = SchemaResource.object(
                SchemaResource.array(writtenCounter.get("rounds")).getFirst());

        assertAll("the schema and the codec output",
                () -> assertEquals(List.copyOf(schemaCounter.keySet().stream().map(String::valueOf).toList()),
                        List.copyOf(writtenCounter.keySet().stream().map(String::valueOf).toList()),
                        "the counter member order is the schema's"),
                () -> assertEquals(List.copyOf(schemaRound.keySet().stream().map(String::valueOf).toList()),
                        List.copyOf(writtenRound.keySet().stream().map(String::valueOf).toList()),
                        "the round member order is the schema's"));
    }

    @Test
    @DisplayName("the round record refuses a round below one, a blank finding and a malformed commit")
    void roundRecordValidation() {
        var none = List.<String>of();
        var noTest = Map.<String, String>of();
        var foreignTest = Map.of("F-2", "a.Test");
        var blankTest = Map.of("F-1", " ");
        assertAll("the round record validation",
                () -> assertEquals(List.of(), new RoundRecord(1, List.of(), Map.of(), null).findings(),
                        "a round with no findings is explicit and empty"),
                () -> assertThrows(IllegalArgumentException.class, () -> new RoundRecord(0, none, noTest, null),
                        "a round below one is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> roundWithBlankFinding(),
                        "a blank finding id is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new RoundRecord(1, none, noTest, "abc"),
                        "a malformed commit is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> roundWithTests(foreignTest),
                        "a test of a finding not carried is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> roundWithTests(blankTest),
                        "a blank reproduced test is refused"));
    }

    private static RoundRecord roundWithBlankFinding() {
        return new RoundRecord(1, List.of(" "), Map.of(), null);
    }

    private static RoundRecord roundWithTests(Map<String, String> tests) {
        return new RoundRecord(1, List.of("F-1"), tests, null);
    }

    @Test
    @DisplayName("the policy counter keeps its round records and requires them non-null")
    void policyCounterKeepsRounds() {
        var rounds = List.of(new RoundRecord(1, List.of("F-1"), TESTS, COMMIT));
        var counter = PolicyCounter.builder().retryUsed(0).fixUsed(1).rounds(rounds).build();

        assertAll("the policy counter",
                () -> assertEquals(rounds, counter.rounds(), "the round records are kept"),
                () -> assertThrows(NullPointerException.class, () -> counterWithoutRounds(),
                        "a policy counter without rounds is refused"));
    }

    private static PolicyCounter counterWithoutRounds() {
        return PolicyCounter.builder().retryUsed(0).fixUsed(0).build();
    }
}
