/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The audit records built by the factories of {@link AuditEvent}: those of the store substrate (PM-IMPL-7) and those
 * of the enrolment store (PM-EXEC-2, PM-SEC-4, PM-SEC-5). Each event has its name, its category, its outcome and
 * exactly the details the specification names.
 */
@EnableGeneratorController
@DisplayName("Audit event")
class AuditEventTest {

    // static: an arbitrary id echoed in the event details, no assertion derives a different one
    private static final String TRANSACTION_ID = Generators.letterStrings(8, 20).next();
    // static: an arbitrary id echoed in the event details, no assertion derives a different one
    private static final String JOB_ID = "b-" + Generators.strings("0123456789abcdef", 16, 16).next();
    // static: an arbitrary id echoed in the event details, no assertion derives a different one
    private static final String QUEUE_TASK_ID = "qt-" + Generators.strings("0123456789abcdef", 16, 16).next();
    // static: an arbitrary id echoed in the event details, no assertion derives a different one
    private static final String GENERATION_ID = Generators.strings("0123456789abcdef", 16, 16).next();
    /** Fixture: a fixture state name, not a contract value. */
    private static final String STATE = "execute.review";

    @Test
    @DisplayName("a torn tail repair names the store, the bytes cut off, their SHA-256 and the id of the repair")
    void jsonlTailRepaired() {
        var store = Path.of("/base/projects/pm-mcp-core/plans/a-plan/findings.jsonl");
        var sha = "%064x".formatted(Generators.longs().next());
        var truncatedBytes = Generators.longs(1, 10_000).next();

        var event = AuditEvent.jsonlTailRepaired(store, truncatedBytes, sha, TRANSACTION_ID);

        assertAll(
                () -> assertEquals("jsonl_tail_repaired", event.event(), "torn tail repair event name"),
                () -> assertEquals("store", event.category(), "tail repair event category is store"),
                () -> assertEquals("succeeded", event.outcome(), "tail repair outcome is succeeded"),
                () -> assertEquals(Map.of("store", store.toString(), "truncated_bytes", truncatedBytes,
                                "truncated_sha256", sha, "transaction_id", TRANSACTION_ID), event.details(),
                        "tail repair details name store, bytes, hash, transaction"));
    }

    @Test
    @DisplayName("a kit tools change is a refused security record naming the item and the tools")
    void kitToolsChanged() {
        var itemId = "s" + Generators.letterStrings(3, 10).next();
        var tools = List.of(Generators.letterStrings(3, 10).next(), Generators.letterStrings(3, 10).next());
        var transactionId = "018f0000-0000-7000-8000-000000000001";

        var event = AuditEvent.kitToolsChanged(itemId, tools, transactionId);

        assertAll(
                () -> assertEquals("kit_tools_changed", event.event(), "the event name is kit_tools_changed"),
                () -> assertEquals("security", event.category(), "the event category is security"),
                () -> assertEquals("refused", event.outcome(), "the event outcome is refused"),
                () -> assertEquals(Map.of("item_id", itemId, "tools", tools, "transaction_id", transactionId),
                        event.details(), "the record names the item, the tools and its transaction"));
    }

    @Test
    @DisplayName("a harness update and a weights update name the harness id under the renamed key")
    void harnessEventsNameTheHarnessId() {
        var harnessId = "acme-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var updated = AuditEvent.harnessUpdated(harnessId, "1.0.0", "a".repeat(64), "2.0.0", "b".repeat(64));
        var weights = AuditEvent.harnessWeightsUpdated(harnessId, "model", "c".repeat(64), "d".repeat(64));

        assertAll(
                // 'harness_id' is the contract: the audit detail key the specification names after the rename
                () -> assertEquals("harness_id", AuditEvent.DETAIL_HARNESS_ID, "the detail key is the literal harness_id"),
                () -> assertEquals(harnessId, updated.details().get(AuditEvent.DETAIL_HARNESS_ID),
                        "the update names the harness id"),
                () -> assertEquals(harnessId, weights.details().get(AuditEvent.DETAIL_HARNESS_ID),
                        "the weights update names the harness id"),
                () -> assertFalse(updated.details().containsKey("client_id"),
                        "the update carries no former id key"));
    }

    @Test
    @DisplayName("the build network records name the project and carry the write's transaction when known")
    void buildNetworkEvents() {
        var project = CoreGenerators.lowerCaseWords(3, 8).next();
        var opened = AuditEvent.buildNetworkOpened(project, TRANSACTION_ID);
        var closed = AuditEvent.buildNetworkClosed(project, TRANSACTION_ID);
        var plain = AuditEvent.buildNetworkOpened(project);

        assertAll("the build network records name their project",
                () -> assertEquals("build_network_opened", opened.event(), "the open event has its name"),
                () -> assertEquals("build_network_closed", closed.event(), "the close event has its name"),
                () -> assertEquals(Map.of("project_id", project, "transaction_id", TRANSACTION_ID),
                        opened.details(), "the opened event names its transaction"),
                () -> assertEquals(Map.of("project_id", project, "transaction_id", TRANSACTION_ID),
                        closed.details(), "the closed event names its transaction"),
                () -> assertEquals(Map.of("project_id", project), plain.details(),
                        "an event without a transaction carries the project only"),
                () -> assertThrows(NullPointerException.class, () -> AuditEvent.buildNetworkClosed(project, null),
                        "a null transaction id is refused"));
    }

    @Test
    @DisplayName("a cross-scope reconciliation names the rule, the store it wrote and the id of the record")
    void crossScopeReconciled() {
        var event = AuditEvent.crossScopeReconciled("plan_end", "lessons/2026-10-10-01.md", TRANSACTION_ID);

        assertAll(
                () -> assertEquals("cross_scope_reconciled", event.event(), "cross-scope event name"),
                () -> assertEquals("store", event.category(), "cross-scope category is store"),
                () -> assertEquals("succeeded", event.outcome(), "cross-scope outcome is succeeded"),
                () -> assertEquals(Map.of("reconciliation", "plan_end", "store", "lessons/2026-10-10-01.md",
                                "transaction_id", TRANSACTION_ID), event.details(),
                        "cross-scope details name rule, store and transaction"));
    }

    @Test
    @DisplayName("the record's own side only: it names the scope, the span and the position it is handed, and the ids "
            + "only when a caller passes them, which none does yet")
    void planStalled() {
        var progress = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var scopeId = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
        var idleSeconds = Generators.longs(1, 100_000).next();
        var callPath = List.of(Generators.letterStrings(3, 12).next(), Generators.letterStrings(3, 12).next());
        var instanceVersion = Generators.integers(1, 100).next();

        var event = AuditEvent.planStalled("plan", scopeId, STATE, "no_progress", progress, idleSeconds,
                callPath, instanceVersion, TRANSACTION_ID, JOB_ID, QUEUE_TASK_ID, GENERATION_ID);

        assertAll(
                () -> assertEquals("plan_stalled", event.event(), "stall record event name is plan_stalled"),
                () -> assertEquals("transition", event.category(), "stall record category is transition"),
                () -> assertEquals("warning", event.outcome(), "stall record outcome is warning"),
                () -> assertEquals(Map.ofEntries(Map.entry("scope_type", "plan"), Map.entry("scope_id", scopeId),
                                Map.entry("state", STATE), Map.entry("cause", "no_progress"),
                                Map.entry("idle_since", progress.toString()), Map.entry("idle_seconds", idleSeconds),
                                Map.entry("call_path", callPath), Map.entry("instance_version", instanceVersion),
                                Map.entry("transaction_id", TRANSACTION_ID), Map.entry("job_id", JOB_ID),
                                Map.entry("queue_task_id", QUEUE_TASK_ID), Map.entry("generation_id", GENERATION_ID)),
                        event.details(), "stall details name scope, span, position and ids"));
    }

    @Test
    @DisplayName("a stall record leaves the position and the ids it does not have out of its details")
    void planStalledWithoutPositionOrIds() {
        var progress = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var scopeId = "e" + CoreGenerators.lowerCaseWords(3, 10).next();
        var idleSeconds = Generators.longs(1, 100_000).next();

        var event = AuditEvent.planStalled("epic", scopeId, "epic.next-work", "no_progress", progress, idleSeconds,
                List.of(), null, null, null, null, null);

        assertAll(
                () -> assertEquals(Map.of("scope_type", "epic", "scope_id", scopeId, "state", "epic.next-work",
                        "cause", "no_progress", "idle_since", progress.toString(), "idle_seconds",
                        idleSeconds), event.details(), "the six details stay exactly as they were"),
                () -> assertFalse(event.details().containsKey("call_path"), "an empty path leaves its key out"),
                () -> assertFalse(event.details().containsKey("instance_version"), "an absent version leaves its key out"),
                () -> assertFalse(event.details().containsKey("job_id"), "an absent job id leaves its key out"),
                () -> assertFalse(event.details().containsKey("queue_task_id"), "an absent task id leaves its key out"),
                () -> assertFalse(event.details().containsKey("generation_id"), "an absent generation leaves its key out"));
    }

    @Test
    @DisplayName("a stall record copies the call path it is handed")
    void planStalledCopiesTheCallPath() {
        var progress = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var scopeId = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
        var callSite = Generators.letterStrings(3, 12).next();
        var deeperCallSite = Generators.letterStrings(3, 12).next();
        var callPath = new ArrayList<>(List.of(callSite));

        var event = AuditEvent.planStalled("plan", scopeId, STATE, "no_progress", progress,
                Generators.longs(1, 100_000).next(), callPath, null, null, null, null, null);
        callPath.add(deeperCallSite);

        assertEquals(List.of(callSite), event.details().get("call_path"),
                "the call path is copied, not shared");
    }

    @Test
    @DisplayName("a stall record without its scope, state, cause, instant or call path is refused")
    void planStalledRefusesMissingValues() {
        var progress = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var scopeId = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
        var state = Generators.letterStrings(3, 10).next();
        var idleSeconds = Generators.longs(1, 1_000).next();

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planStalled(null, scopeId, state, "no_progress", progress, idleSeconds,
                                List.of(), null, null, null, null, null),
                        "stall record needs a scope type"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planStalled("plan", null, state, "no_progress", progress, idleSeconds,
                                List.of(), null, null, null, null, null),
                        "stall record needs a scope id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planStalled("plan", scopeId, null, "no_progress", progress, idleSeconds,
                                List.of(), null, null, null, null, null),
                        "stall record needs a state"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planStalled("plan", scopeId, state, null, progress, idleSeconds,
                                List.of(), null, null, null, null, null),
                        "stall record needs a cause"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planStalled("plan", scopeId, state, "no_progress", null, idleSeconds,
                                List.of(), null, null, null, null, null),
                        "stall record needs an idle instant"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planStalled("plan", scopeId, state, "no_progress", progress, idleSeconds,
                                null, null, null, null, null, null),
                        "stall record needs a call path"));
    }

    @Nested
    @DisplayName("worker start failures")
    class WorkerStartFailures {

        // static: the project id is echoed in the event details, no assertion derives a different one
        private static final String PROJECT =
                "p" + CoreGenerators.lowerCaseWords(3, 10).next();

        @Test
        @DisplayName("a start failure is a failed operator record naming the project, role, harness and error text")
        void workerStartFailed() {
            var detail = Generators.letterStrings(10, 60).next();

            var event = AuditEvent.workerStartFailed(PROJECT, "supervisor", "claude", detail);

            assertAll(
                    () -> assertEquals("worker_start_failed", event.event(), "start failure event name"),
                    () -> assertEquals(AuditEvent.WORKER_START_FAILED, event.event(),
                            "start failure constant agrees"),
                    () -> assertEquals("operator", event.category(), "start failure category is operator"),
                    () -> assertEquals("failed", event.outcome(), "start failure outcome is failed"),
                    () -> assertEquals(Map.of("project_id", PROJECT, "role", "supervisor", "harness", "claude",
                                    "harness_error", detail), event.details(),
                            "start failure names project, role, harness, error"));
        }

        @Test
        @DisplayName("stopped and held starts are job warnings with the details of the audit log section")
        void stoppedAndHeldStarts() {
            var detail = Generators.letterStrings(10, 60).next();
            // Contract: the two records of Store Schemas, Audit Log
            var stopped = AuditEvent.workerStartsStopped("supervisor", "claude", 3, detail);
            var held = AuditEvent.workerStartsHeld("supervisor", "claude", Instant.parse("2027-01-02T12:00:00Z"),
                    detail);
            Map<String, Object> details = Map.of("role", "supervisor", "harness", "claude", "start_failures", 3,
                    "harness_error", detail);

            assertAll(
                    () -> assertEquals(new AuditEvent("worker_starts_stopped", "job", "warning", details), stopped,
                            "the record of stopped starts"),
                    () -> assertEquals(new AuditEvent("worker_starts_held", "job", "warning", Map.of("role",
                            "supervisor", "harness", "claude", "resets_at", "2027-01-02T12:00:00Z", "harness_error",
                            detail)), held, "the record of starts held at the limit"));
        }

        @Test
        @DisplayName("a start failure without its project, role, harness or error text is refused")
        void workerStartFailedRefusesMissingValues() {
            var detail = Generators.letterStrings(5, 20).next();

            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> AuditEvent.workerStartFailed(null, "supervisor", "claude", detail),
                            "start failure needs a project id"),
                    () -> assertThrows(NullPointerException.class,
                            () -> AuditEvent.workerStartFailed(PROJECT, null, "claude", detail),
                            "start failure needs a role"),
                    () -> assertThrows(NullPointerException.class,
                            () -> AuditEvent.workerStartFailed(PROJECT, "supervisor", null, detail),
                            "start failure needs a harness"),
                    () -> assertThrows(NullPointerException.class,
                            () -> AuditEvent.workerStartFailed(PROJECT, "supervisor", "claude", null),
                            "start failure needs the error text"));
        }
    }

    @Nested
    @DisplayName("roll-forward of a transaction")
    class RolledForward {

        @Test
        @DisplayName("for a plan scope it names the scope type, the scope id, the transaction and the targets")
        void planScope() {
            var scopeId = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
            var targets = List.of("mcp/status.json", "findings.jsonl");

            var event = AuditEvent.transactionRolledForward("plan", scopeId, TRANSACTION_ID, targets);

            assertAll(
                    () -> assertEquals("transaction_rolled_forward", event.event(), "roll-forward event name"),
                    () -> assertEquals("store", event.category(), "roll-forward category is store"),
                    () -> assertEquals("succeeded", event.outcome(), "roll-forward outcome is succeeded"),
                    () -> assertEquals(Map.of("scope_type", "plan", "scope_id", scopeId, "transaction_id",
                                    TRANSACTION_ID, "targets", targets), event.details(),
                            "roll-forward details name scope, transaction, targets"));
        }

        /** The matched case to the one above: the workspace scope has no id, so the detail is left out. */
        @Test
        @DisplayName("for the workspace scope it leaves the scope id out")
        void workspaceScope() {
            var event = AuditEvent.transactionRolledForward("workspace", null, TRANSACTION_ID,
                    List.of("pending/ent-0123abcd.json"));

            assertAll(
                    () -> assertFalse(event.details().containsKey("scope_id"), "workspace record has no scope id"),
                    () -> assertEquals(Map.of("scope_type", "workspace", "transaction_id", TRANSACTION_ID, "targets",
                                    List.of("pending/ent-0123abcd.json")), event.details(),
                            "workspace record names type, transaction, targets"));
        }

        @Test
        @DisplayName("the targets are copied: a later change of the caller's list does not reach the record")
        void targetsCopied() {
            var targets = new ArrayList<>(List.of("mcp/status.json"));
            var scopeId = "e" + CoreGenerators.lowerCaseWords(3, 10).next();

            var event = AuditEvent.transactionRolledForward("epic", scopeId, TRANSACTION_ID, targets);
            targets.add("status.json");

            assertEquals(List.of("mcp/status.json"), event.details().get("targets"),
                    "targets list is copied, not shared");
        }
    }

    @Test
    @DisplayName("a removed pending entry names the entry, its directory, the run instant and the transaction")
    void pendingEntryRemoved() {
        var entryId = "ent-" + CoreGenerators.lowerCaseWords(4, 8).next();
        var directory = "pending/" + entryId;
        // The instant carries a fraction, so removed_at's documented form (a fraction when there is one) is guarded
        var removedAt = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next(),
                Generators.longs(1, 999_999_999L).next());

        var event = AuditEvent.pendingEntryRemoved(entryId, directory, removedAt, TRANSACTION_ID);

        assertAll(
                () -> assertEquals("pending_entry_removed", event.event(), "pending removal event name"),
                () -> assertEquals(AuditEvent.PENDING_ENTRY_REMOVED, event.event(),
                        "pending removal constant agrees"),
                () -> assertEquals("store", event.category(), "pending removal category is store"),
                () -> assertEquals("succeeded", event.outcome(), "pending removal outcome is succeeded"),
                () -> assertEquals(Map.of("entry_id", entryId, "store", directory, "removed_at",
                                removedAt.toString(), "transaction_id", TRANSACTION_ID), event.details(),
                        "pending removal names entry, directory, instant, transaction"),
                () -> assertTrue(String.valueOf(event.details().get(AuditEvent.DETAIL_REMOVED_AT))
                                .matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3,9}Z"),
                        "removed_at is an ISO-8601 instant with its fraction"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.pendingEntryRemoved(null, directory, removedAt, TRANSACTION_ID),
                        "removal needs an entry id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.pendingEntryRemoved(entryId, null, removedAt, TRANSACTION_ID),
                        "removal needs a directory"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.pendingEntryRemoved(entryId, directory, null, TRANSACTION_ID),
                        "removal needs the run instant"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.pendingEntryRemoved(entryId, directory, removedAt, null),
                        "removal needs a transaction id"));
    }

    @ParameterizedTest(name = "{0}-digit fraction")
    @ValueSource(ints = {0, 3, 6, 9})
    @DisplayName("removed_at is the whole-second form or carries exactly 3, 6 or 9 fraction digits")
    void removedAtFraction(int digits) {
        var nanos = switch (digits) {
            case 0 -> 0;
            case 3 -> 1_000_000;
            case 6 -> 1_000;
            default -> 1;
        };
        // Contract literals: the fraction forms Instant.toString writes, and none for a whole second
        var fraction = switch (digits) {
            case 0 -> "";
            case 3 -> "\\.\\d{3}";
            case 6 -> "\\.\\d{6}";
            default -> "\\.\\d{9}";
        };
        var entryId = "ent-" + CoreGenerators.lowerCaseWords(4, 8).next();
        var removedAt = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next(), nanos);

        var event = AuditEvent.pendingEntryRemoved(entryId, "pending/" + entryId, removedAt, TRANSACTION_ID);

        var removedAtValue = String.valueOf(event.details().get(AuditEvent.DETAIL_REMOVED_AT));
        assertAll(
                () -> assertEquals(removedAt.toString(), removedAtValue,
                        "removed_at is the instant's ISO-8601 form"),
                () -> assertTrue(removedAtValue.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}" + fraction + "Z"),
                        "removed_at has the fraction length Instant writes"));
    }

    @Nested
    @DisplayName("enrolment events")
    class Enrolment {

        // static: the project id is echoed in the event details, no assertion derives a different one
        private static final String PROJECT =
                "p" + CoreGenerators.lowerCaseWords(3, 10).next();

        @Test
        @DisplayName("a tampered enrolment is a refused security event naming the project and the reason")
        void enrolmentTampered() {
            var event = AuditEvent.enrolmentTampered(PROJECT, "hmac_mismatch");

            assertAll(
                    () -> assertEquals("enrolment_tampered", event.event(), "tampered enrolment event name"),
                    () -> assertEquals("security", event.category(), "tampered enrolment category is security"),
                    () -> assertEquals("refused", event.outcome(), "tampered enrolment outcome is refused"),
                    () -> assertEquals(Map.of("project_id", PROJECT, "reason", "hmac_mismatch"), event.details(),
                            "tampered enrolment names project and reason"));
        }

        @Test
        @DisplayName("an insecure enrolment is a refused security event naming the project and the reason")
        void enrolmentInsecure() {
            var event = AuditEvent.enrolmentInsecure(PROJECT, "mode broader than 0600");

            assertAll(
                    () -> assertEquals("enrolment_insecure", event.event(), "insecure enrolment event name"),
                    () -> assertEquals("security", event.category(), "insecure enrolment category is security"),
                    () -> assertEquals("refused", event.outcome(), "insecure enrolment outcome is refused"),
                    () -> assertEquals(Map.of("project_id", PROJECT, "reason", "mode broader than 0600"),
                            event.details(), "insecure enrolment names project and reason"));
        }

        /** Built like the insecure record above, which is its matched control: same shape, another event name. */
        @Test
        @DisplayName("an invalid enrolment is a refused security event naming the project and the reason, no transaction")
        void enrolmentInvalid() {
            var reason = "build_environment: GH_TOKEN is a credential variable";

            var event = AuditEvent.enrolmentInvalid(PROJECT, reason);
            var insecure = AuditEvent.enrolmentInsecure(PROJECT, reason);

            assertAll(
                    () -> assertEquals("enrolment_invalid", event.event(), "invalid enrolment event name"),
                    () -> assertEquals(AuditEvent.ENROLMENT_INVALID, event.event(),
                            "invalid enrolment constant agrees"),
                    () -> assertEquals("security", event.category(), "invalid enrolment category is security"),
                    () -> assertEquals("refused", event.outcome(), "invalid enrolment outcome is refused"),
                    () -> assertEquals(Map.of("project_id", PROJECT, "reason", reason), event.details(),
                            "invalid enrolment names project and reason"),
                    () -> assertFalse(event.details().containsKey("transaction_id"),
                            "invalid enrolment carries no transaction"),
                    () -> assertEquals(insecure.category(), event.category(), "invalid matches insecure category"),
                    () -> assertEquals(insecure.outcome(), event.outcome(), "invalid matches insecure outcome"),
                    () -> assertEquals(insecure.details(), event.details(), "invalid matches insecure details"));
        }

        @Test
        @DisplayName("an unenrol refused for live work is a refused operator event with the reason scope_active")
        void unenrolRefused() {
            var event = AuditEvent.unenrolRefused(PROJECT);

            assertAll(
                    () -> assertEquals("unenrol_refused", event.event(), "unenrol refusal event name"),
                    () -> assertEquals("operator", event.category(), "unenrol refusal category is operator"),
                    () -> assertEquals("refused", event.outcome(), "unenrol refusal outcome is refused"),
                    () -> assertEquals(Map.of("project_id", PROJECT, "reason", "scope_active"), event.details(),
                            "unenrol refusal names the reason scope_active"));
        }

        @Test
        @DisplayName("a written enrolment is a succeeded operator event naming the project and the transaction")
        void enrolmentWritten() {
            assertSucceededOperatorEvent("enrolment_written", AuditEvent.enrolmentWritten(PROJECT, TRANSACTION_ID));
        }

        @Test
        @DisplayName("a removed enrolment is a succeeded operator event naming the project and the transaction")
        void enrolmentRemoved() {
            assertSucceededOperatorEvent("enrolment_removed", AuditEvent.enrolmentRemoved(PROJECT, TRANSACTION_ID));
        }

        @Test
        @DisplayName("a re-baselined enrolment is a succeeded operator event naming the project and the transaction")
        void enrolmentRebaselined() {
            assertSucceededOperatorEvent("enrolment_rebaselined",
                    AuditEvent.enrolmentRebaselined(PROJECT, TRANSACTION_ID));
        }

        @Test
        @DisplayName("a released project is a succeeded operator event with the reason, the channel and the device")
        void projectReleased() {
            var fromTheWeb = AuditEvent.projectReleased(PROJECT, "moved away", "web", "dev-0123456789ab",
                    TRANSACTION_ID);
            var fromTheTerminal = AuditEvent.projectReleased(PROJECT, "moved away", "cli", null, TRANSACTION_ID);

            assertAll(
                    () -> assertEquals("project_released", fromTheWeb.event(), "the release has its event name"),
                    () -> assertEquals("operator", fromTheWeb.category(), "the release is an operator record"),
                    () -> assertEquals("succeeded", fromTheWeb.outcome(), "the release is a succeeded act"),
                    () -> assertEquals(Map.of("project_id", PROJECT, "reason", "moved away", "channel", "web",
                                    "device_id", "dev-0123456789ab", "transaction_id", TRANSACTION_ID),
                            fromTheWeb.details(), "the record names the whole act"),
                    () -> assertFalse(fromTheTerminal.details().containsKey("device_id"),
                            "the terminal client names no device"));
        }

        /** The matched control to the three above: a refusal changed nothing, is not owed and carries no transaction. */
        @Test
        @DisplayName("the refusal records carry no transaction id and equal what they were")
        void refusalsWithoutTransaction() {
            var refusals = List.of(AuditEvent.enrolmentTampered(PROJECT, "hmac_mismatch"),
                    AuditEvent.enrolmentInsecure(PROJECT, "symbolic link"), AuditEvent.unenrolRefused(PROJECT));

            assertAll(
                    () -> assertTrue(refusals.stream()
                                    .noneMatch(event -> event.details().containsKey("transaction_id")),
                            "refusal records carry no transaction id"),
                    () -> assertEquals(List.of(
                                    new AuditEvent("enrolment_tampered", "security", "refused",
                                            Map.of("project_id", PROJECT, "reason", "hmac_mismatch")),
                                    new AuditEvent("enrolment_insecure", "security", "refused",
                                            Map.of("project_id", PROJECT, "reason", "symbolic link")),
                                    new AuditEvent("unenrol_refused", "operator", "refused",
                                            Map.of("project_id", PROJECT, "reason", "scope_active"))), refusals,
                            "refusal records equal the expected three"));
        }

        @Test
        @DisplayName("the unconfirmed form of a succeeded record: failed, reason not_confirmed, same transaction")
        void notConfirmed() {
            var succeeded = AuditEvent.enrolmentWritten(PROJECT, TRANSACTION_ID);

            var unconfirmed = succeeded.notConfirmed();

            assertAll(
                    () -> assertEquals("enrolment_written", unconfirmed.event(), "unconfirmed keeps the event name"),
                    () -> assertEquals("operator", unconfirmed.category(), "unconfirmed keeps the category"),
                    () -> assertEquals("failed", unconfirmed.outcome(), "unconfirmed outcome is failed"),
                    () -> assertEquals(Map.of("project_id", PROJECT, "transaction_id", TRANSACTION_ID, "reason",
                            "not_confirmed"), unconfirmed.details(), "unconfirmed names reason not_confirmed"),
                    () -> assertEquals("succeeded", succeeded.outcome(), "the original outcome stays succeeded"));
        }

        @Test
        @DisplayName("only a succeeded record with a transaction id has an unconfirmed form")
        void notConfirmedRefused() {
            var refusal = AuditEvent.unenrolRefused(PROJECT);
            var unconfirmed = AuditEvent.enrolmentRemoved(PROJECT, TRANSACTION_ID).notConfirmed();
            var withoutTransaction = new AuditEvent("enrolment_written", "operator", "succeeded",
                    Map.of("project_id", PROJECT));

            assertAll(
                    () -> assertThrows(IllegalStateException.class, refusal::notConfirmed,
                            "a refusal has no unconfirmed form"),
                    () -> assertThrows(IllegalStateException.class, unconfirmed::notConfirmed,
                            "an unconfirmed record cannot be unconfirmed again"),
                    () -> assertThrows(IllegalStateException.class, withoutTransaction::notConfirmed,
                            "a record without transaction has no unconfirmed form"));
        }

        private void assertSucceededOperatorEvent(String name, AuditEvent event) {
            assertAll(
                    () -> assertEquals(name, event.event(), "succeeded operator event name"),
                    () -> assertEquals("operator", event.category(), "succeeded operator category"),
                    () -> assertEquals("succeeded", event.outcome(), "succeeded operator outcome"),
                    () -> assertEquals(Map.of("project_id", PROJECT, "transaction_id", TRANSACTION_ID),
                            event.details(), "succeeded operator names project and transaction"));
        }
    }

    @Test
    @DisplayName("a missing store, scope type, transaction, target list, project or reason is refused")
    void missingArguments() {
        var targets = List.of("mcp/status.json");
        var store = Path.of(Generators.letterStrings(3, 10).next());
        var storeName = Generators.letterStrings(5, 20).next();
        var project = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
        var scopeId = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
        var reconciliation = Generators.letterStrings(5, 20).next();
        var reason = Generators.letterStrings(5, 20).next();
        var sha = "%064x".formatted(Generators.longs().next());
        var truncatedBytes = Generators.longs(1, 1_000).next();

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.jsonlTailRepaired(null, truncatedBytes, sha, TRANSACTION_ID),
                        "tail repair needs a store"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.jsonlTailRepaired(store, truncatedBytes, null, TRANSACTION_ID),
                        "tail repair needs the SHA-256"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.jsonlTailRepaired(store, truncatedBytes, sha, null),
                        "tail repair needs a transaction id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.transactionRolledForward(null, null, TRANSACTION_ID, targets),
                        "roll-forward needs a scope type"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.transactionRolledForward("plan", scopeId, null, targets),
                        "roll-forward needs a transaction id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.transactionRolledForward("plan", scopeId, TRANSACTION_ID, null),
                        "roll-forward needs a target list"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.crossScopeReconciled(null, storeName, TRANSACTION_ID),
                        "cross-scope needs a reconciliation rule"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.crossScopeReconciled(reconciliation, null, TRANSACTION_ID),
                        "cross-scope needs a store"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.crossScopeReconciled(reconciliation, storeName, null),
                        "cross-scope needs a transaction id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.enrolmentTampered(null, reason),
                        "tampered enrolment needs a project id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.enrolmentTampered(project, null),
                        "tampered enrolment needs a reason"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.enrolmentInsecure(null, reason),
                        "insecure enrolment needs a project id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.enrolmentInsecure(project, null),
                        "insecure enrolment needs a reason"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.enrolmentInvalid(null, reason),
                        "invalid enrolment needs a project id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.enrolmentInvalid(project, null),
                        "invalid enrolment needs a reason"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.enrolmentWritten(null, TRANSACTION_ID),
                        "written enrolment needs a project id"),
                () -> assertThrows(NullPointerException.class, () -> AuditEvent.enrolmentWritten(project, null),
                        "written enrolment needs a transaction id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.enrolmentRemoved(null, TRANSACTION_ID),
                        "removed enrolment needs a project id"),
                () -> assertThrows(NullPointerException.class, () -> AuditEvent.enrolmentRemoved(project, null),
                        "removed enrolment needs a transaction id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.enrolmentRebaselined(null, TRANSACTION_ID),
                        "rebaselined enrolment needs a project id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.enrolmentRebaselined(project, null),
                        "rebaselined enrolment needs a transaction id"),
                () -> assertThrows(NullPointerException.class, () -> AuditEvent.unenrolRefused(null),
                        "unenrol refusal needs a project id"));
    }

    @Test
    @DisplayName("the operator's pause names the plan, the point, the channel and, on web, the device")
    void planPausedNamesTheAct() {
        var planId = CoreGenerators.lowerCaseWords(2, 8).next();
        var device = "dev-" + Generators.strings("0123456789abcdef", 12, 12).next();

        var cli = AuditEvent.planPaused(planId, PlanPauseRecord.NOW, PlanPauseRecord.CLI, null, TRANSACTION_ID);
        var web = AuditEvent.planPaused(planId, PlanPauseRecord.AFTER_TASK, PlanPauseRecord.WEB, device,
                TRANSACTION_ID);

        assertAll(
                // the event name, the category and the detail keys are the contract the audit log names
                () -> assertEquals("plan_paused", cli.event(), "the pause event name is the contract"),
                () -> assertEquals("operator", cli.category(), "the pause is an operator record"),
                () -> assertEquals("succeeded", cli.outcome(), "a written pause succeeded"),
                () -> assertEquals(Map.of("plan_id", planId, "channel", "cli", "point", "now", "transaction_id",
                        TRANSACTION_ID), cli.details(), "a cli pause carries no device and names the point"),
                () -> assertEquals(device, web.details().get("device_id"), "a web pause names the paired device"),
                () -> assertEquals("after_task", web.details().get("point"), "the pause keeps its point"));
    }

    @Test
    @DisplayName("the operator's start names the plan and the channel, and a web start its device")
    void planStartedNamesTheAct() {
        var planId = CoreGenerators.lowerCaseWords(2, 8).next();
        var device = "dev-" + Generators.strings("0123456789abcdef", 12, 12).next();

        var cli = AuditEvent.planStarted(planId, PlanPauseRecord.CLI, null, TRANSACTION_ID);
        var web = AuditEvent.planStarted(planId, PlanPauseRecord.WEB, device, TRANSACTION_ID);

        assertAll(
                () -> assertEquals("plan_started", cli.event(), "the start event name is the contract"),
                () -> assertEquals("operator", cli.category(), "the start is an operator record"),
                () -> assertEquals("succeeded", cli.outcome(), "a written start succeeded"),
                () -> assertFalse(cli.details().containsKey("device_id"), "a cli start carries no device"),
                () -> assertFalse(cli.details().containsKey("point"), "a start names no pause point"),
                () -> assertEquals(device, web.details().get("device_id"), "a web start names the paired device"));
    }

    @Test
    @DisplayName("an operator act on a plan refuses a missing plan, point, channel or transaction")
    void planActivityActsRefuseMissingValues() {
        var planId = CoreGenerators.lowerCaseWords(2, 8).next();

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planPaused(null, PlanPauseRecord.NOW, PlanPauseRecord.CLI, null,
                                TRANSACTION_ID),
                        "a pause needs the plan it paused"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planPaused(planId, null, PlanPauseRecord.CLI, null, TRANSACTION_ID),
                        "a pause needs its point"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planPaused(planId, PlanPauseRecord.NOW, null, null, TRANSACTION_ID),
                        "a pause needs its channel"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planPaused(planId, PlanPauseRecord.NOW, PlanPauseRecord.CLI, null, null),
                        "a pause needs its transaction id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planStarted(null, PlanPauseRecord.CLI, null, TRANSACTION_ID),
                        "a start needs the plan it started"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planStarted(planId, null, null, TRANSACTION_ID),
                        "a start needs its channel"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planStarted(planId, PlanPauseRecord.CLI, null, null),
                        "a start needs its transaction id"));
    }

    @Test
    @DisplayName("the overdue record names the scope, the state, the cause, the wait reason, the awaited and the crossing")
    void planOverdue() {
        var progress = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var scopeId = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
        var awaited = Map.<String, Object>of("kind", "wait", "id", "finalize.watch-ci", "since",
                progress.minusSeconds(3_000).toString(), "duration", 600L, "last_change",
                progress.minusSeconds(1_000).toString());
        var overdueSince = progress.plusSeconds(600);

        var event = AuditEvent.planOverdue("plan", scopeId, STATE, "no_change", "ci", awaited, overdueSince,
                TRANSACTION_ID, JOB_ID, QUEUE_TASK_ID, GENERATION_ID);

        assertAll(
                () -> assertEquals("plan_overdue", event.event(), "overdue record event name is plan_overdue"),
                () -> assertEquals(AuditEvent.PLAN_OVERDUE, event.event(), "the overdue constant agrees"),
                () -> assertEquals("transition", event.category(), "overdue record category is transition"),
                () -> assertEquals("warning", event.outcome(), "overdue record outcome is warning"),
                () -> assertEquals(Map.ofEntries(Map.entry("scope_type", "plan"), Map.entry("scope_id", scopeId),
                                Map.entry("state", STATE), Map.entry("cause", "no_change"),
                                Map.entry("wait_reason", "ci"), Map.entry("awaited", awaited),
                                Map.entry("overdue_since", overdueSince.toString()),
                                Map.entry("transaction_id", TRANSACTION_ID), Map.entry("job_id", JOB_ID),
                                Map.entry("queue_task_id", QUEUE_TASK_ID),
                                Map.entry("generation_id", GENERATION_ID)), event.details(),
                        "overdue details name scope, wait and awaited"));
    }

    @Test
    @DisplayName("an overdue record leaves the correlation ids it does not have out of its details")
    void planOverdueWithoutIds() {
        var progress = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var scopeId = "e" + CoreGenerators.lowerCaseWords(3, 10).next();
        var awaited = Map.<String, Object>of("kind", "wait", "id", "finalize.watch-ci",
                "since", progress.toString());

        var event = AuditEvent.planOverdue("epic", scopeId, "epic.active", "long_running", "ci", awaited,
                progress.plusSeconds(600), null, null, null, null);

        assertAll(
                () -> assertEquals(Map.of("scope_type", "epic", "scope_id", scopeId, "state", "epic.active",
                                "cause", "long_running", "wait_reason", "ci", "awaited", awaited,
                                "overdue_since", progress.plusSeconds(600).toString()), event.details(),
                        "the seven required details stay exactly as named"),
                () -> assertFalse(event.details().containsKey("transaction_id"), "a null transaction is left out"),
                () -> assertFalse(event.details().containsKey("job_id"), "a null job id is left out"),
                () -> assertFalse(event.details().containsKey("queue_task_id"), "a null task id is left out"),
                () -> assertFalse(event.details().containsKey("generation_id"), "a null generation is left out"));
    }

    @Test
    @DisplayName("an overdue record refuses a missing scope, state, cause, wait reason, awaited or instant")
    void planOverdueRefusesMissingValues() {
        var progress = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var scopeId = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
        var awaited = Map.<String, Object>of("kind", "wait", "id", "finalize.watch-ci");

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planOverdue(null, scopeId, STATE, "no_change", "ci", awaited, progress,
                                null, null, null, null),
                        "an overdue record needs a scope type"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planOverdue("plan", null, STATE, "no_change", "ci", awaited, progress,
                                null, null, null, null),
                        "an overdue record needs a scope id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planOverdue("plan", scopeId, null, "no_change", "ci", awaited, progress,
                                null, null, null, null),
                        "an overdue record needs a state"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planOverdue("plan", scopeId, STATE, null, "ci", awaited, progress,
                                null, null, null, null),
                        "an overdue record needs a cause"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planOverdue("plan", scopeId, STATE, "no_change", null, awaited, progress,
                                null, null, null, null),
                        "an overdue record needs a wait reason"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planOverdue("plan", scopeId, STATE, "no_change", "ci", null, progress,
                                null, null, null, null),
                        "an overdue record needs the awaited value"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.planOverdue("plan", scopeId, STATE, "no_change", "ci", awaited, null,
                                null, null, null, null),
                        "an overdue record needs its overdue instant"));
    }

    @Test
    @DisplayName("a cleanup deletion names kind, id, project, job, channel and size, leaving project out when none")
    void cleanupDeletedRecordsTheDeletedItem() {
        var kind = Generators.letterStrings(3, 8).next();
        var id = CoreGenerators.lowerCaseWords(3, 8).next();
        var project = CoreGenerators.lowerCaseWords(3, 8).next();
        var job = "cln-" + Generators.strings("0123456789", 4, 4).next();
        var channel = "cli";
        var size = Generators.longs(1, 10_000).next();

        var withProject = AuditEvent.cleanupDeleted(kind, id, project, job, channel, size);
        var withoutProject = AuditEvent.cleanupDeleted(kind, id, null, job, channel, size);

        assertAll(
                () -> assertEquals("cleanup_deleted", withProject.event(), "cleanup deletion event name"),
                () -> assertEquals("store", withProject.category(), "cleanup deletion category is store"),
                () -> assertEquals("succeeded", withProject.outcome(), "cleanup deletion outcome is succeeded"),
                () -> assertEquals(Map.of(AuditEvent.DETAIL_KIND, kind, AuditEvent.DETAIL_ID, id,
                                AuditEvent.DETAIL_PROJECT_ID, project, AuditEvent.DETAIL_JOB_ID, job,
                                AuditEvent.DETAIL_CHANNEL, channel, AuditEvent.DETAIL_SIZE_BYTES, size),
                        withProject.details(), "cleanup deletion details name project and size"),
                () -> assertFalse(withoutProject.details().containsKey(AuditEvent.DETAIL_PROJECT_ID),
                        "a cleanup deletion without a project leaves the key out"));
    }

    @Test
    @DisplayName("a cleanup deletion refuses a missing kind, id, job or channel")
    void cleanupDeletedRefusesMissingValues() {
        var kind = Generators.letterStrings(3, 8).next();
        var id = CoreGenerators.lowerCaseWords(3, 8).next();

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.cleanupDeleted(null, id, null, "cln-0001", "cli", 1),
                        "a cleanup deletion needs a kind"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.cleanupDeleted(kind, null, null, "cln-0001", "cli", 1),
                        "a cleanup deletion needs an id"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.cleanupDeleted(kind, id, null, null, "cli", 1),
                        "a cleanup deletion needs a job"),
                () -> assertThrows(NullPointerException.class,
                        () -> AuditEvent.cleanupDeleted(kind, id, null, "cln-0001", null, 1),
                        "a cleanup deletion needs a channel"));
    }

    @Test
    @DisplayName("an accepted screening names the entry, the source, its digest, the verdict it had and the reason")
    void screenAcceptedNamesWhatWasAccepted() {
        var entry = "ent-" + Generators.strings("0123456789abcdef", 16, 16).next();
        var source = CoreGenerators.lowerCaseWords(3, 8).next();
        var sha = "%064x".formatted(Generators.longs().next());
        var reason = CoreGenerators.lowerCaseWords(3, 20).next();

        var accepted = AuditEvent.AcceptedSource.builder().entryId(entry).sourceId(source).sha256(sha)
                .verdict("suspicious").build();
        var event = AuditEvent.screenAccepted(accepted, reason,
                new AuditEvent.ActingOperator("web", "dev-0123456789ab", "operator"), TRANSACTION_ID);
        var fromTheTerminal = AuditEvent.screenAccepted(accepted, reason,
                new AuditEvent.ActingOperator("cli", null, "operator"), TRANSACTION_ID);

        assertAll(
                () -> assertEquals("screen_accepted", event.event(), "accepted screening event name"),
                () -> assertEquals("security", event.category(), "accepted screening category is security"),
                () -> assertEquals("succeeded", event.outcome(), "accepted screening outcome is succeeded"),
                () -> assertEquals(Map.of("entry_id", entry, "source_id", source, "sha256", sha, "os_principal",
                                "operator", "verdict",
                                "suspicious", "reason", reason, "channel", "web", "device_id",
                                "dev-0123456789ab", "transaction_id", TRANSACTION_ID), event.details(),
                        "accepted screening details name what it covers"),
                () -> assertFalse(fromTheTerminal.details().containsKey("device_id"),
                        "the terminal client has no paired device"));
    }

    @Test
    @DisplayName("an accepted later head names the plan, the source, the head, the shown diffs and the reason")
    void screenAcceptedNamesTheHeadOfAPlan() {
        var plan = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var source = CoreGenerators.lowerCaseWords(3, 8).next();
        var head = "%040x".formatted(Generators.longs().next());
        var sha = "%064x".formatted(Generators.longs().next());
        var reason = CoreGenerators.lowerCaseWords(3, 20).next();

        var accepted = AuditEvent.AcceptedHead.builder().planId(plan).sourceId(source).headSha(head).sha256(sha)
                .build();
        var event = AuditEvent.screenAccepted(accepted, reason,
                new AuditEvent.ActingOperator("web", "dev-0123456789ab", "operator"), TRANSACTION_ID);
        var fromTheTerminal = AuditEvent.screenAccepted(accepted, reason,
                new AuditEvent.ActingOperator("cli", null, "operator"), TRANSACTION_ID);

        assertAll(
                () -> assertEquals("screen_accepted", event.event(), "accepted later head event name"),
                () -> assertEquals("security", event.category(), "accepted later head category is security"),
                () -> assertEquals("succeeded", event.outcome(), "accepted later head outcome is succeeded"),
                () -> assertEquals(Map.of("plan_id", plan, "source_id", source, "head_sha", head, "sha256", sha,
                                "os_principal", "operator", "verdict", "suspicious", "reason", reason, "channel", "web",
                                "device_id", "dev-0123456789ab", "transaction_id", TRANSACTION_ID), event.details(),
                        "accepted later head details name what it covers"),
                () -> assertFalse(fromTheTerminal.details().containsKey("device_id"),
                        "the terminal client has no paired device"));
    }
}
