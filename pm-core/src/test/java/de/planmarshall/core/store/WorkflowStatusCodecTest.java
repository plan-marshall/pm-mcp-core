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

import static de.planmarshall.core.store.QuestionRecordCodecTest.json;
import static de.planmarshall.core.store.QuestionRecordCodecTest.text;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.store.RetryCounters.RetryRule;
import de.planmarshall.core.store.StoreRefusal.Outcome;
import de.planmarshall.core.store.WorkflowStatus.BoundArg;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The status document of a scope (PM-ARCH-6, PM-WF-16, PM-WF-7, PM-SEC-3): the engine-owned members and the waiver
 * requests are read strictly and written in the one canonical form, every other member of the schema is re-emitted
 * byte for byte, and
 * {@code retry_counters} follows {@code counters}. A refusal names the file and the member, and our own past shapes
 * are not tolerated: a document outside the schema is refused, never read as something close to it. The plan and
 * workspace documents are golden wire documents, and the member names, the closed values, the refusal texts and the
 * grammar cases of the bound job id are contracts; the states and instants of an update, the waiver request ids, the
 * waiver ids, the rationale and the decline reason (with punctuation, a quoted word and a backslash, so the round trip
 * keeps its escapes), the device, the evidence, the comment reference and the policy counts are generated.
 */
@EnableGeneratorController
@DisplayName("Workflow status codec")
class WorkflowStatusCodecTest {

    // Fixture path: the file a refusal names.
    static final Path FILE = Path.of("/base/projects/p/plans/workflow-engine/mcp/status.json");

    static final String COUNTERS = "\"counters\":{\"finding_id\":7,\"task_id\":3}";
    static final String METADATA = "\"metadata\":{\"planning_lane\":\"deep\",\"track\":\"complex\"}";
    static final String STEPS = "\"steps\":{\"default:verify\":{\"outcome\":\"done\",\"firings\":[{\"fired_at\":"
            + "\"2026-10-12T09:00:00Z\",\"cause\":\"first\",\"loop_back_iteration\":0,\"outcome\":\"done\"}]}}";
    static final String FACTS = "\"facts\":{\"ratio\":1.50,\"note\":\"caf\\u00e9 \\\"q\\\"\",\"flag\":true,\"none\":null}";

    /** One filled slot in the canonical form (wire shape), the base of the slot refusal cases. */
    static final String SLOT = "{\"value\":\"feat: a message\",\"source\":\"task_submit\","
            + "\"filled_at\":\"2026-10-12T10:00:00Z\"}";

    /** @return the workspace document with one slot filled under the key {@code plan:message} */
    static String withSlot(String slot) {
        return WORKSPACE.replace("\"slots\":{}", "\"slots\":{\"plan:message\":" + slot + "}");
    }

    /** A plan status in the canonical form, with members of other components around the engine's (golden document). */
    static final String DOCUMENT = "{\"format_version\":1,\"scope_type\":\"plan\",\"scope_id\":\"workflow-engine\","
            + "\"title\":null,\"created_at\":\"2026-10-12T09:00:00Z\","
            + "\"phase_entered_at\":\"2026-10-12T10:00:00Z\","
            + "\"pause\":null,"
            + "\"main_sha\":\"0123456789abcdef0123456789abcdef01234567\",\"phase\":\"phase-6-finalize\","
            + "\"outcome\":null,"
            + "\"terminal_reason\":null,\"instance_version\":3,\"setup_aspect\":null,"
            + "\"state\":\"finalize.merge-sync\",\"call_stack\":[{\"caller_workflow_id\":\"finalize\","
            + "\"caller_state_id\":\"finalize.settle-commit\","
            + "\"subworkflow_id\":\"git.commit_and_push\",\"entry\":\"commit\","
            + "\"bound_args\":{\"message_mode\":\"step_or_fallback\","
            + "\"attempts\":3,\"paths\":[\"a.txt\",\"b.txt\"]},"
            + "\"arg_sources\":{\"message_mode\":{\"source\":\"literal\",\"source_ref\":null}},"
            + "\"command_id\":\"cmd-0123456789abcdef\",\"correlation_id\":\"cor-0123456789abcdef\","
            + "\"pushed_at\":\"2026-10-12T10:00:00Z\"}],\"slots\":{},"
            + "\"loop_back_iteration\":2," + COUNTERS + ","
            + "\"retry_counters\":{\"sync_failed\":{\"state_id\":\"finalize.merge-sync\",\"attempts\":1}},"
            + "\"commit_attempt_caps\":{\"change_set\":{\"staged_tree\":\"0123456789abcdef0123456789abcdef01234567\","
            + "\"message_digest\":\"" + "a".repeat(64) + "\",\"attempts\":2},"
            + "\"frame\":{\"frame_id\":\"finalize.settle-commit\",\"tasks\":1}},"
            + "\"outline_loop_backs\":1,\"outline_review_revisions\":2,\"policy_counters\":{\"ci-failure\":{\"retry_used\":1,\"renewed_from\":"
            + "{\"retry_used\":0,\"fix_used\":1,\"replan_id\":\"RP-1\"},\"fix_used\":2,\"last_retry\":{\"reason\":"
            + "\"flaky\",\"fingerprints\":[\"" + "a".repeat(64) + "\"]}}},\"waiver_requests\":[]," + METADATA + ","
            + STEPS + ","
            + "\"active_jobs\":{\"sync\":{\"job_id\":\"g-0123456789abcdef\",\"kind\":\"git\",\"status\":\"running\","
            + "\"started_at\":\"2026-10-12T10:01:00Z\"}},\"active_job\":{\"state_id\":\"finalize.merge-sync\","
            + "\"job_id\":\"g-0123456789abcdef\"},\"active_tasks\":{\"TASK-001\":{\"queue_task_id\":"
            + "\"qt-0123456789abcdef\",\"role\":\"implement\",\"state\":\"ended\",\"outcome\":\"lost\",\"reason\":"
            + "\"role_unqualified\"}},\"pending_condition\":{\"kind\":\"guard_indeterminate\",\"remedy_attempts\":1,"
            + "\"integrity\":null,\"facts\":{\"guard\":\"result.pushed\"},\"raised_at\":\"2026-10-12T10:03:00Z\"},"
            + FACTS + ",\"updated_at\":\"2026-10-12T10:04:00Z\"}";

    /** A workspace status in the canonical form, the matched control of the scope id refusals (golden document). */
    static final String WORKSPACE = "{\"format_version\":1,\"scope_type\":\"workspace\",\"scope_id\":null,"
            + "\"title\":null,\"created_at\":\"2026-10-12T09:00:00Z\","
            + "\"phase_entered_at\":\"2026-10-12T10:00:00Z\","
            + "\"pause\":null,"
            + "\"phase\":\"workspace\",\"outcome\":null,\"terminal_reason\":null,\"instance_version\":null,"
            + "\"setup_aspect\":null,"
            + "\"state\":\"setup.entry\",\"call_stack\":[],\"slots\":{},\"loop_back_iteration\":0,"
            + "\"retry_counters\":{},\"commit_attempt_caps\":null,\"active_jobs\":{},\"active_job\":null,\"active_tasks\":{},"
            + "\"pending_condition\":null,\"updated_at\":\"2026-10-12T10:04:00Z\"}";

    /** An epic status in the canonical form, the matched control of the epic-only {@code terminal_reason}. */
    static final String EPIC = "{\"format_version\":1,\"scope_type\":\"epic\",\"scope_id\":\"epic-1\","
            + "\"title\":null,\"created_at\":\"2026-10-12T09:00:00Z\","
            + "\"phase_entered_at\":\"2026-10-12T09:30:00Z\","
            + "\"pause\":null,"
            + "\"phase\":\"epic\",\"outcome\":null,\"terminal_reason\":\"completed\",\"instance_version\":null,"
            + "\"setup_aspect\":null,"
            + "\"state\":\"epic.archived\",\"call_stack\":[],\"slots\":{},\"loop_back_iteration\":0,"
            + "\"retry_counters\":{},\"commit_attempt_caps\":null,\"active_jobs\":{},\"active_job\":null,"
            + "\"active_tasks\":{},\"pending_condition\":null,\"updated_at\":\"2026-10-12T10:04:00Z\"}";

    /** A terminal plan status; the outcome is the typed member, the reason is not a member of the schema. */
    static final String ENDED = "{\"format_version\":1,\"scope_type\":\"plan\",\"scope_id\":\"workflow-engine\","
            + "\"title\":null,\"created_at\":\"2026-10-12T09:00:00Z\","
            + "\"phase_entered_at\":\"2026-10-12T10:00:00Z\",\"pause\":null,"
            + "\"phase\":\"aborted\",\"outcome\":\"cancelled\",\"terminal_reason\":null,\"instance_version\":null,"
            + "\"setup_aspect\":null,\"state\":\"plan.aborted\",\"call_stack\":[],\"slots\":{},"
            + "\"loop_back_iteration\":0,\"retry_counters\":{},\"commit_attempt_caps\":null,"
            + "\"outline_loop_backs\":0,\"outline_review_revisions\":0,\"policy_counters\":{},\"waiver_requests\":[],"
            + "\"active_jobs\":{},\"active_job\":null,\"active_tasks\":{},\"pending_condition\":null,"
            + "\"updated_at\":\"2026-10-12T10:04:00Z\"}";

    @Test
    @DisplayName("outline_review_revisions is typed and round-trips")
    void outlineReviewRevisionsRoundTrips() {
        var status = read(DOCUMENT).withOutlineReviewRevisions(4);

        var bytes = WorkflowStatusCodec.write(status);
        var read = WorkflowStatusCodec.read(FILE, bytes);

        assertAll(
                () -> assertEquals(2, read(DOCUMENT).outlineReviewRevisions(),
                        "the outline review revisions should be typed"),
                () -> assertEquals(4, read.outlineReviewRevisions(),
                        "the outline review revisions should round-trip"),
                () -> assertTrue(new String(bytes, UTF_8).contains("\"outline_review_revisions\":4"),
                        "the outline review revisions should be written"));
    }

    @Test
    @DisplayName("watch_restarts is typed and round-trips when non-zero")
    void watchRestartsRoundTrips() {
        var status = read(DOCUMENT).withWatchRestarts(2);

        var bytes = WorkflowStatusCodec.write(status);
        var read = WorkflowStatusCodec.read(FILE, bytes);

        assertAll("Watch restarts",
                () -> assertEquals(2, read.watchRestarts(), "the typed watch restarts round-trip"),
                () -> assertFalse(read.retained().containsKey("watch_restarts"),
                        "watch_restarts is no retained member"),
                () -> assertTrue(new String(bytes, UTF_8).contains("\"watch_restarts\":2"),
                        "a non-zero count is written"));
    }

    @Test
    @DisplayName("watch_restarts is refused outside plan scopes on read and write")
    void watchRestartsRefusedOutsidePlanScopes() {
        var workspaceWithWatchRestarts = bytes(WORKSPACE.replace("\"retry_counters\":{}",
                "\"retry_counters\":{},\"watch_restarts\":1"));
        var workspace = read(WORKSPACE);
        var withWatchRestarts = workspace.withWatchRestarts(1);

        assertAll("watch_restarts scope",
                () -> assertThrows(StoreRefusal.class,
                        () -> WorkflowStatusCodec.read(FILE, workspaceWithWatchRestarts),
                        "a workspace document carrying watch_restarts is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> WorkflowStatusCodec.write(withWatchRestarts),
                        "writing watch_restarts on a workspace scope is refused"));
    }

    @Test
    @DisplayName("worktree_path and remediation_cause are typed members, not retained, and are written back")
    void worktreePathAndRemediationCauseAreTyped() {
        var path = "/" + Generators.letterStrings(4, 12).next() + "/.marshall/local/worktrees/workflow-engine";
        // deliverable is one of the schema's closed remediation causes
        var document = DOCUMENT.replaceFirst("\\{", "{\"worktree_path\":\"" + path
                + "\",\"remediation_cause\":\"deliverable\",");

        var status = read(document);
        var text = written(status);

        assertAll("The typed members",
                () -> assertFalse(status.retained().containsKey("worktree_path"),
                        "worktree_path is no retained member"),
                () -> assertFalse(status.retained().containsKey("remediation_cause"),
                        "remediation_cause is no retained member"),
                () -> assertTrue(text.contains("\"worktree_path\":\"" + path + "\""),
                        "the worktree path is written back"),
                () -> assertTrue(text.contains("\"remediation_cause\":\"deliverable\""),
                        "the remediation cause is written back"));
    }

    @Test
    @DisplayName("a remediation_cause outside the closed set, a worktree_path that is no string and either off a plan are refused")
    void worktreePathAndRemediationCauseAreReadStrictly() {
        var unknownCause = DOCUMENT.replaceFirst("\\{", "{\"remediation_cause\":\"elsewhere\",");
        var numericPath = DOCUMENT.replaceFirst("\\{", "{\"worktree_path\":7,");
        var workspacePath = WORKSPACE.replaceFirst("\\{", "{\"worktree_path\":\"/tmp/tree\",");
        var workspaceCause = WORKSPACE.replaceFirst("\\{", "{\"remediation_cause\":\"sweep\",");

        assertAll("The strict read",
                () -> assertThrows(StoreRefusal.class, () -> read(unknownCause),
                        "a cause outside the closed set is refused"),
                () -> assertThrows(StoreRefusal.class, () -> read(numericPath),
                        "a worktree path that is no string is refused"),
                () -> assertThrows(StoreRefusal.class, () -> read(workspacePath),
                        "a workspace carrying worktree_path is refused"),
                () -> assertThrows(StoreRefusal.class, () -> read(workspaceCause),
                        "a workspace carrying remediation_cause is refused"));
    }

    @Test
    @DisplayName("a malformed steps document is refused strictly")
    void malformedStepsRefused() {
        var unknownMember = DOCUMENT.replace(
                "\"outcome\":\"done\",\"firings\":[{\"fired_at\":\"2026-10-12T09:00:00Z\"",
                "\"outcome\":\"done\",\"unknown\":1,\"firings\":[{\"fired_at\":\"2026-10-12T09:00:00Z\"");
        var duplicatedMember = DOCUMENT.replace(
                "\"outcome\":\"done\",\"firings\":[{\"fired_at\":\"2026-10-12T09:00:00Z\"",
                "\"outcome\":\"done\",\"outcome\":\"done\",\"firings\":[{\"fired_at\":\"2026-10-12T09:00:00Z\"");
        var missingRequired = DOCUMENT.replace(
                "\"fired_at\":\"2026-10-12T09:00:00Z\",\"cause\":\"first\",\"loop_back_iteration\":0,\"outcome\":\"done\"",
                "\"fired_at\":\"2026-10-12T09:00:00Z\",\"cause\":\"first\",\"loop_back_iteration\":0");

        assertAll("malformed steps",
                () -> assertThrows(StoreRefusal.class, () -> read(unknownMember),
                        "an unknown member inside a step record is refused"),
                () -> assertThrows(StoreRefusal.class, () -> read(duplicatedMember),
                        "a duplicated member inside a step record is refused"),
                () -> assertThrows(StoreRefusal.class, () -> read(missingRequired),
                        "a missing required firing member is refused"));
    }

    @Test
    @DisplayName("the ended plan's outcome is read typed and round-trips")
    void endedOutcomeRoundTrips() {
        var read = WorkflowStatusCodec.read(Path.of("status.json"), ENDED.getBytes(UTF_8));

        assertAll("the terminal status",
                () -> assertEquals(PlanOutcome.CANCELLED, read.outcome(), "the outcome is read as its closed value"),
                () -> assertArrayEquals(ENDED.getBytes(UTF_8), WorkflowStatusCodec.write(read),
                        "the terminal document round-trips byte for byte"));
    }

    // static: only the source of the derived request ids, which are compared with themselves.
    private static final int REQUEST_NUMBER = Generators.integers(1, 99_000).next();
    static final String REQUEST_ID = "WR-" + REQUEST_NUMBER;
    static final String SECOND_REQUEST_ID = "WR-" + (REQUEST_NUMBER + 1);
    // static: only the source of the derived waiver ids, which are compared with themselves.
    private static final int WAIVER_NUMBER = Generators.integers(1, 99_000).next();
    private static final String WAIVED_ID = "W-" + WAIVER_NUMBER;
    private static final String RAISED_ID = "W-" + (WAIVER_NUMBER + 1);
    // static: an arbitrary rationale, only written and read back by the fixtures.
    private static final String RATIONALE = text(3);
    // static: an arbitrary decline reason, only written and read back by the fixtures.
    private static final String DECLINE_REASON = text(2);
    // static: a device id of the grammar of the record, only written and read back by the fixtures.
    private static final String DEVICE = WaiverRecordCodecTest.deviceId();
    // static: an arbitrary evidence uri, only written and read back by the fixtures.
    private static final String EVIDENCE_URI = "pm://plan/" + CoreGenerators.lowerCaseWords(3, 12).next()
            + "/evidence/EV-"
            + Generators.integers(1, 999).next();
    // static: an arbitrary comment ref, only written and read back by the fixtures.
    private static final String PR_COMMENT_REF = "IC_" + Generators.letterStrings(4, 12).next();
    // static: an arbitrary instant, only written and read back by the fixtures.
    private static final Instant REQUESTED_AT = instant();
    // static: an arbitrary offset after REQUESTED_AT, so the answer follows the request by construction.
    private static final Instant ANSWERED_AT = REQUESTED_AT.plusSeconds(Generators.integers(1, 86_400).next());

    static byte[] bytes(String document) {
        return document.getBytes(UTF_8);
    }

    static WorkflowStatus read(String document) {
        return WorkflowStatusCodec.read(FILE, bytes(document));
    }

    private static String written(WorkflowStatus status) {
        return new String(WorkflowStatusCodec.write(status), UTF_8);
    }

    /** @return a dotted state identifier, the form of a state id */
    private static String stateId() {
        return CoreGenerators.lowerCaseWords(3, 12).next() + "."
                + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next());
    }

    /** One CI-wait entry in the canonical form, its members in schema order (wire shape). */
    static final String CI_WAIT = "{\"expected_duration_seconds\":3600,\"since\":\"2026-10-12T09:00:00Z\","
            + "\"last_change\":\"2026-10-12T09:30:00Z\",\"observed_at\":\"2026-10-12T10:00:00Z\","
            + "\"retry_after\":\"2026-10-12T10:05:00Z\"}";

    /** @return the workspace document with one CI-wait record under the state id {@code finalize.watch-ci-and-bots} */
    static String withCiWait(String wait) {
        return WORKSPACE.replace("\"active_jobs\":{}",
                "\"ci_waits\":{\"finalize.watch-ci-and-bots\":" + wait + "},\"active_jobs\":{}");
    }

    @Nested
    @DisplayName("the CI waits")
    class CiWaits {

        @Test
        @DisplayName("a status with a CI-wait record round-trips through the codec")
        void ciWaitRoundTrip() {
            var document = withCiWait(CI_WAIT);
            var status = read(document);
            var written = new String(WorkflowStatusCodec.write(status), UTF_8);

            assertAll(
                    () -> assertEquals(document, written, "the CI-wait document round-trips byte for byte"),
                    () -> assertEquals(Optional.of(Duration.ofSeconds(3_600)),
                            status.ciWait("finalize.watch-ci-and-bots").map(CiWaitRecord::expectedDuration),
                            "the record is read by the wait's state id"),
                    () -> assertEquals(status, read(written), "the record is read back equal"));
        }

        @Test
        @DisplayName("an absent CI-wait record reads as absent and an empty map is omitted on write")
        void absentCiWaitReadAsAbsent() {
            var status = read(WORKSPACE);

            assertAll(
                    () -> assertTrue(status.ciWaits().isEmpty(), "the absent member reads as the empty map"),
                    () -> assertFalse(status.ciWait("finalize.watch-ci-and-bots").isPresent(),
                            "an absent wait reads as absent"),
                    () -> assertArrayEquals(bytes(WORKSPACE), WorkflowStatusCodec.write(status),
                            "an empty ci_waits map is omitted on write"));
        }

        @Test
        @DisplayName("a deferral at the cap round-trips and none is written as null")
        void deferralCapAndAbsentDeferral() {
            var at = Instant.parse("2026-10-12T10:00:00Z");
            var waitRecord = CiWaitRecord.builder().expectedDuration(Duration.ofSeconds(60)).since(at)
                    .lastObservedChange(at).observedAt(at).retryAfter(at.plus(CiWaitRecord.RETRY_AFTER_CAP)).build();
            var status = read(WORKSPACE).withCiWaits(Map.of("finalize.watch-ci-and-bots", waitRecord));
            var written = new String(WorkflowStatusCodec.write(status), UTF_8);
            var withoutDeferral = CiWaitRecord.builder().expectedDuration(Duration.ofSeconds(60)).since(at)
                    .lastObservedChange(at).observedAt(at).build();
            var statusWithout = status.withCiWaits(Map.of("finalize.watch-ci-and-bots", withoutDeferral));

            assertAll(
                    () -> assertEquals(waitRecord, read(written).ciWait("finalize.watch-ci-and-bots").orElseThrow(),
                            "the capped deferral round-trips"),
                    () -> assertTrue(new String(WorkflowStatusCodec.write(statusWithout), UTF_8)
                            .contains("\"retry_after\":null"), "an absent deferral is written as null"));
        }
    }

    @Nested
    @DisplayName("round trip")
    class RoundTrip {

        @Test
        @DisplayName("a document in the canonical form is written back byte for byte (golden document)")
        void byteForByte() {
            var status = read(DOCUMENT);

            assertArrayEquals(bytes(DOCUMENT), WorkflowStatusCodec.write(status),
                    "the plan document should be written back as read");
        }

        @Test
        @DisplayName("the workspace document is written back byte for byte, without the plan-only members (golden)")
        void workspaceByteForByte() {
            assertArrayEquals(bytes(WORKSPACE), WorkflowStatusCodec.write(read(WORKSPACE)),
                    "the workspace document should be written as read");
        }

        @Test
        @DisplayName("a status with a filled slot round-trips through the codec")
        void slotRoundTrip() {
            var status = read(WORKSPACE).toBuilder().slots(Map.of("commit",
                    new WorkflowStatus.Slot("feat: a message", "task_submit", "qt-0123456789abcdef",
                            Instant.parse("2026-10-12T10:00:00Z")))).build();

            var readBack = read(new String(WorkflowStatusCodec.write(status)));

            assertEquals(status.slots(), readBack.slots(), "the slot round-trips through the codec");
        }

        @Test
        @DisplayName("a frame with every provenance is written back byte for byte")
        void everyProvenance() {
            // the closed provenance set and its wire shape are the contract
            var sources = "{\"a\":{\"source\":\"literal\",\"source_ref\":null},"
                    + "\"b\":{\"source\":\"config\",\"source_ref\":\"test.mode\"},"
                    + "\"c\":{\"source\":\"default\",\"source_ref\":null},"
                    + "\"d\":{\"source\":\"task_submit\",\"source_ref\":\"change\"},"
                    + "\"e\":{\"source\":\"operator_answer\",\"source_ref\":\"proceed\"}}";
            var document = DOCUMENT.replace(
                    "\"arg_sources\":{\"message_mode\":{\"source\":\"literal\",\"source_ref\":null}}",
                    "\"arg_sources\":" + sources);

            var status = read(document);
            var covered = status.callStack().getFirst().argSources().values().stream()
                    .map(WorkflowStatus.CallFrame.ArgSource::source)
                    .collect(Collectors.toSet());
            assertAll(
                    () -> assertEquals(WorkflowStatus.CallFrame.ArgSource.SOURCES, covered,
                            "the parsed fixture covers every provenance"),
                    () -> assertArrayEquals(bytes(document), WorkflowStatusCodec.write(status),
                            "every provenance should round-trip byte for byte"));
        }

        @Test
        @DisplayName("the five scope members round-trip as typed members: title, both instants and both scope members")
        void scopeMembersRoundTrip() {
            var title = "A plan of " + CoreGenerators.lowerCaseWords(2, 10).next();
            var status = read(DOCUMENT).withTitle(title);
            var epic = read(EPIC);
            var workspace = read(WORKSPACE).withSetupAspect("plan_marshall");

            var readBack = read(written(status));
            var epicBack = read(written(epic));
            var workspaceBack = read(written(workspace));

            assertAll(
                    () -> assertEquals(title, status.title(), "the title should be typed"),
                    () -> assertEquals(Instant.parse("2026-10-12T09:00:00Z"), status.createdAt(),
                            "the creation instant should be typed"),
                    () -> assertEquals(Instant.parse("2026-10-12T10:00:00Z"), status.phaseEnteredAt(),
                            "the phase instant should be typed"),
                    () -> assertEquals(title, readBack.title(), "the title should round-trip"),
                    () -> assertEquals(status.createdAt(), readBack.createdAt(),
                            "the creation instant should round-trip"),
                    () -> assertEquals(status.phaseEnteredAt(), readBack.phaseEnteredAt(),
                            "the phase instant should round-trip"),
                    () -> assertEquals("completed", epicBack.terminalReason(),
                            "the epic's terminal reason should round-trip"),
                    () -> assertEquals("plan_marshall", workspaceBack.setupAspect(),
                            "the workspace's setup aspect should round-trip"),
                    () -> assertNull(epicBack.title(), "an epic carries no title, as the schema declares"),
                    () -> assertNull(epicBack.setupAspect(), "an epic carries no setup aspect"),
                    () -> assertNull(readBack.terminalReason(), "a plan carries no terminal reason"),
                    () -> assertNull(readBack.setupAspect(), "a plan carries no setup aspect"));
        }

        @Test
        @DisplayName("a status in the sanity-check phase round-trips and an undeclared phase is refused")
        void sanityCheckPhaseRoundTrips() {
            var status = read(DOCUMENT).withPhase("phase-sanity-check");
            var unknownPhase = read(DOCUMENT).toBuilder().phase("phase-7-unknown");

            assertAll(
                    () -> assertEquals("phase-sanity-check", read(written(status)).phase(),
                            "the sanity-check phase should round-trip"),
                    () -> assertThrows(IllegalArgumentException.class, unknownPhase::build,
                            "a phase outside the closed set should be refused"));
        }

        @Test
        @DisplayName("the epic document is written back byte for byte (golden document, matched control)")
        void epicByteForByte() {
            assertArrayEquals(bytes(EPIC), WorkflowStatusCodec.write(read(EPIC)),
                    "the epic document should be written as read");
        }

        @Test
        @DisplayName("a title of 200 code points with astral characters is the schema's longest title")
        void titleLengthCountsCodePoints() {
            // the schema's maxLength is 200 code points; each astral character is two UTF-16 units
            var title = "\uD83D\uDE00".repeat(WorkflowStatus.MAX_TITLE_LENGTH);
            var longest = read(DOCUMENT).withTitle(title);
            var tooLong = read(DOCUMENT).toBuilder().title(title + "\uD83D\uDE00");

            assertAll(
                    () -> assertEquals(title, read(written(longest)).title(),
                            "the longest title should round-trip"),
                    () -> assertThrows(IllegalArgumentException.class, tooLong::build,
                            "a title of 201 code points should be refused"));
        }

        @Test
        @DisplayName("the engine-owned members are typed (the values of the golden document)")
        void typedMembers() {
            var status = read(DOCUMENT);

            var frame = status.callStack().getFirst();
            assertAll(
                    () -> assertEquals(JournalScopeType.PLAN, status.scopeType(), "the scope type should be plan"),
                    () -> assertEquals("workflow-engine", status.scopeId(), "the scope id should be typed"),
                    () -> assertEquals("phase-6-finalize", status.phase(), "the phase should be typed"),
                    () -> assertEquals("finalize.merge-sync", status.state(), "the state should be typed"),
                    () -> assertEquals("git.commit_and_push", frame.subworkflowId(),
                            "the frame subworkflow should be typed"),
                    () -> assertEquals("commit", frame.entry(), "the frame entry should be typed"),
                    () -> assertEquals(Map.of("message_mode", new BoundArg.StringArg("step_or_fallback"),
                                    "attempts", new BoundArg.IntegerArg(3),
                                    "paths", new BoundArg.StringSetArg(new LinkedHashSet<>(List.of("a.txt", "b.txt")))),
                            frame.boundArgs(), "the bound arguments should be typed"),
                    () -> assertEquals(Instant.parse("2026-10-12T10:00:00Z"), frame.pushedAt(),
                            "the push instant should be typed"),
                    () -> assertEquals(CommandId.parse("cmd-0123456789abcdef"),
                            Optional.of(frame.commandId()), "the command id should be typed"),
                    () -> assertEquals(CorrelationId.parse("cor-0123456789abcdef"),
                            Optional.of(frame.correlationId()), "the correlation id should be typed"),
                    () -> assertEquals("literal", frame.argSources().get("message_mode").source(),
                            "the arg provenance should be typed"),
                    () -> assertEquals(2, status.loopBackIteration(), "the loop-back iteration should be typed"),
                    () -> assertEquals(1, status.outlineLoopBacks(), "the outline loop-backs should be typed"),
                    () -> assertEquals(2, status.outlineReviewRevisions(),
                            "the outline review revisions should be typed"),
                    () -> assertEquals(2, status.policyCounters().get("ci-failure").fixUsed(),
                            "the policy counter should be typed"),
                    () -> assertEquals(1, status.retryCounters().attemptsOf(RetryRule.SYNC_FAILED,
                            "finalize.merge-sync"), "the retry counter should be typed"),
                    () -> assertEquals("g-0123456789abcdef", status.activeJob().jobId(),
                            "the active job should be typed"),
                    () -> assertEquals("running", status.activeJobs().get("sync").status(),
                            "the active jobs should be typed"),
                    () -> assertEquals("role_unqualified", status.activeTasks().get("TASK-001").reason(),
                            "the active tasks should be typed"),
                    () -> assertEquals("{\"guard\":\"result.pushed\"}", status.pendingCondition().facts(),
                            "the condition facts should be kept as text"),
                    () -> assertEquals(Instant.parse("2026-10-12T10:04:00Z"), status.updatedAt(),
                            "the update instant should be typed"),
                    () -> assertEquals(7, status.counters().counter(IdentifierCounters.Kind.FINDING_ID),
                            "the counters should be typed"),
                    () -> assertTrue(status.amendments().isEmpty(), "the absent amendments should read empty"));
        }

        @Test
        @DisplayName("the members of other components are kept as their exact text, in schema order")
        void retainedVerbatim() {
            var status = read(DOCUMENT);

            assertEquals(List.of("main_sha", "metadata", "facts"),
                    List.copyOf(status.retained().keySet()), "the retained members should keep schema order");
            assertAll(
                    () -> assertEquals(7, status.counters().counter(IdentifierCounters.Kind.FINDING_ID),
                            "the counters should be read typed"),
                    () -> assertEquals(METADATA, "\"metadata\":" + status.retained().get("metadata"),
                            "the metadata should be kept as their text"),
                    () -> assertEquals("done", status.steps().get("default:verify").outcome().wireName(),
                            "the steps should be read as typed records"),
                    () -> assertEquals(FACTS, "\"facts\":" + status.retained().get("facts"),
                            "the facts should be kept as their text"));
        }

        @Test
        @DisplayName("a status with a probe job in active_jobs, active_job and a firing is written and read back")
        void probeJobRoundTrips() {
            var probe = "v-0123456789abcdef";
            var document = DOCUMENT
                    .replace("\"job_id\":\"g-0123456789abcdef\",\"kind\":\"git\"",
                            "\"job_id\":\"" + probe + "\",\"kind\":\"probe\"")
                    .replace("\"job_id\":\"g-0123456789abcdef\"}", "\"job_id\":\"" + probe + "\"}")
                    .replace("\"loop_back_iteration\":0,\"outcome\":\"done\"",
                            "\"loop_back_iteration\":0,\"job_id\":\"" + probe + "\",\"outcome\":\"done\"");
            var status = read(document);

            var reread = read(written(status));

            assertAll("the probe job references",
                    () -> assertEquals(probe, status.activeJobs().get("sync").jobId(),
                            "active_jobs holds the probe job"),
                    () -> assertEquals("probe", status.activeJobs().get("sync").kind(),
                            "active_jobs names the probe kind"),
                    () -> assertEquals(probe, status.activeJob().jobId(), "active_job holds the probe job"),
                    () -> assertEquals(probe,
                            status.steps().get("default:verify").currentFiring().orElseThrow().jobId(),
                            "the firing holds the probe job"),
                    () -> assertEquals(written(status), written(reread), "the status is written again the same"));
        }

        @Test
        @DisplayName("an engine update leaves every member of other components untouched")
        void engineUpdateKeepsRetained() {
            var status = read(DOCUMENT);
            var state = stateId();

            var updated = written(status.withActiveJob(null).withActiveJobs(Map.of())
                    .withState(state).withUpdatedAt(instant()));

            assertAll(
                    () -> assertTrue(updated.contains(COUNTERS), "the counters should stay untouched"),
                    () -> assertTrue(updated.contains(METADATA), "the metadata should stay untouched"),
                    () -> assertTrue(updated.contains(STEPS), "the steps should stay untouched"),
                    () -> assertTrue(updated.contains(FACTS), "the facts should stay untouched"),
                    () -> assertTrue(updated.contains("\"state\":" + json(state)),
                            "the new state should be written"),
                    () -> assertTrue(updated.contains("\"active_job\":null"),
                            "the cleared active job should be null"));
        }

        @Test
        @DisplayName("retry_counters is written directly after counters")
        void retryCountersAfterCounters() {
            var state = stateId();
            var status = read(DOCUMENT).withRetryCounters(RetryCounters.empty()
                    .attempt(RetryRule.PUSH_FAILED, state));

            assertTrue(written(status).contains(COUNTERS
                            + ",\"retry_counters\":{\"push_failed\":{\"state_id\":" + json(state) + ",\"attempts\":1}},"),
                    "the retry counters should follow the counters");
        }

        @Test
        @DisplayName("an absent retry_counters reads as empty and is written as {}")
        void absentRetryCounters() {
            var document = WORKSPACE.replace("\"retry_counters\":{},", "");

            var status = read(document);

            assertAll(
                    () -> assertTrue(status.retryCounters().isEmpty(), "the absent counters should read empty"),
                    () -> assertArrayEquals(bytes(WORKSPACE), WorkflowStatusCodec.write(status),
                            "the empty counters should be written as {}"));
        }

        @Test
        @DisplayName("every retry rule round-trips by its key")
        void everyRetryRule() {
            var counters = RetryCounters.empty();
            for (var rule : RetryRule.values()) {
                counters = counters.attempt(rule, "state." + rule.wireName());
            }
            var status = read(WORKSPACE).withRetryCounters(counters);

            assertEquals(counters, read(written(status)).retryCounters(), "every retry rule should round-trip");
        }

        @Test
        @DisplayName("the commit attempt caps round-trip by both of their counters")
        void commitAttemptCapsRoundTrip() {
            var caps = new CommitAttemptCaps(new CommitAttemptCaps.ChangeSet("b".repeat(40), "c".repeat(64), 2),
                    new CommitAttemptCaps.Frame("finalize.settle-commit", 1));

            var status = read(WORKSPACE).withCommitAttemptCaps(caps);

            assertAll(
                    () -> assertEquals(caps, read(written(status)).commitAttemptCaps(),
                            "both caps should round-trip"),
                    () -> assertTrue(written(status).contains(
                                    "\"retry_counters\":{},\"commit_attempt_caps\":{\"change_set\":"),
                            "the caps should follow the retry counters"));
        }

        @Test
        @DisplayName("absent commit attempt caps read as null and are written as null")
        void absentCommitAttemptCaps() {
            var status = read(WORKSPACE.replace("\"commit_attempt_caps\":null,", ""));

            assertAll(
                    () -> assertNull(status.commitAttemptCaps(), "the absent caps should read as null"),
                    () -> assertArrayEquals(bytes(WORKSPACE), WorkflowStatusCodec.write(status),
                            "the absent caps should be written as null"));
        }

    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of("an unknown member", DOCUMENT.replace("\"loop_back_iteration\":2,",
                        "\"loop_back_iteration\":2,\"engine_cache\":{},"), "undeclared field 'engine_cache'"),
                Arguments.of("the deleted freshness_reconcile member",
                        WORKSPACE.replace("\"retry_counters\":{},",
                                "\"retry_counters\":{},\"freshness_reconcile\":null,"),
                        "undeclared field 'freshness_reconcile'"),
                Arguments.of("a member of the wrong type", DOCUMENT.replace("\"loop_back_iteration\":2",
                        "\"loop_back_iteration\":\"2\""), "'loop_back_iteration' must be an integer"),
                Arguments.of("a member twice", DOCUMENT.replace("\"loop_back_iteration\":2,",
                        "\"loop_back_iteration\":2,\"loop_back_iteration\":2,"), "field 'loop_back_iteration' twice"),
                Arguments.of("a missing required member", DOCUMENT.replace("\"state\":\"finalize.merge-sync\",", ""),
                        "field 'state' of the document is missing"),
                Arguments.of("a status without created_at",
                        DOCUMENT.replace("\"created_at\":\"2026-10-12T09:00:00Z\",", ""),
                        "field 'created_at' of the document is missing"),
                Arguments.of("a status without phase_entered_at",
                        DOCUMENT.replace("\"phase_entered_at\":\"2026-10-12T10:00:00Z\",", ""),
                        "field 'phase_entered_at' of the document is missing"),
                Arguments.of("a terminal reason on a plan",
                        DOCUMENT.replace("\"terminal_reason\":null", "\"terminal_reason\":\"completed\""),
                        "'terminal_reason' is kept for the epic scope only: plan"),
                Arguments.of("a terminal reason outside its closed values",
                        EPIC.replace("\"terminal_reason\":\"completed\"", "\"terminal_reason\":\"stopped\""),
                        "'terminal_reason' has the undeclared value 'stopped'"),
                Arguments.of("an outcome outside its closed values",
                        ENDED.replace("\"outcome\":\"cancelled\"", "\"outcome\":\"stopped\""),
                        "'outcome' has the undeclared value 'stopped'"),
                Arguments.of("an outcome before the terminal",
                        DOCUMENT.replace("\"outcome\":null", "\"outcome\":\"merged\""),
                        "'outcome' 'merged' names the phase 'completed'"),
                Arguments.of("an outcome naming another phase",
                        ENDED.replace("\"phase\":\"aborted\"", "\"phase\":\"completed\""),
                        "'outcome' 'cancelled' names the phase 'aborted'"),
                Arguments.of("a blank title", DOCUMENT.replace("\"title\":null", "\"title\":\"\""),
                        "'title' must not be blank"),
                Arguments.of("a title with a line break",
                        DOCUMENT.replace("\"title\":null", "\"title\":\"a\\ntitle\""),
                        "'title' must not carry a line break"),
                Arguments.of("a setup aspect outside the grammar",
                        WORKSPACE.replace("\"setup_aspect\":null", "\"setup_aspect\":\"Setup Aspect\""),
                        "'setup_aspect' does not match"),
                Arguments.of("a phase outside the schema", DOCUMENT.replace("\"phase\":\"phase-6-finalize\"",
                        "\"phase\":\"6-finalize\""), "'phase' has the undeclared value '6-finalize'"),
                Arguments.of("a call stack deeper than 5", DOCUMENT.replace("\"call_stack\":[", "\"call_stack\":["
                        + (frame() + ",").repeat(5)), "'call_stack' has 6 frames, at most 5 are allowed"),
                Arguments.of("a call frame without its entry", DOCUMENT.replace("\"entry\":\"commit\",", ""),
                        "field 'entry' of the call frame is missing"),
                Arguments.of("an entry of the wrong type", DOCUMENT.replace("\"entry\":\"commit\"", "\"entry\":7"),
                        "'entry' must be a string"),
                Arguments.of("a null entry", DOCUMENT.replace("\"entry\":\"commit\"", "\"entry\":null"),
                        "'entry' must be a string"),
                Arguments.of("a blank entry", DOCUMENT.replace("\"entry\":\"commit\"", "\"entry\":\" \""),
                        "'entry' must not be blank"),
                Arguments.of("a scope id for the workspace", WORKSPACE.replace("\"scope_id\":null",
                        "\"scope_id\":\"workspace\""), "'scope_id' must be null for the workspace scope"),
                Arguments.of("no scope id for a plan", DOCUMENT.replace("\"scope_id\":\"workflow-engine\"",
                        "\"scope_id\":null"), "'scope_id' must be set for a plan scope"),
                Arguments.of("a policy class outside the closed set", DOCUMENT.replace(
                                "\"policy_counters\":{\"ci-failure\":", "\"policy_counters\":{\"spend\":"),
                        "'policy_counters key' has the undeclared value 'spend'"),
                Arguments.of("a retry rule outside the closed set", DOCUMENT.replace("\"sync_failed\":",
                        "\"re_enter\":"), "'retry_counters' has the undeclared key 're_enter'"),
                Arguments.of("negative attempts", DOCUMENT.replace("\"attempts\":1}", "\"attempts\":-1}"),
                        "'attempts' of a retry counter must be at least 0: -1"),
                Arguments.of("a retry counter without state", DOCUMENT.replace(
                                "\"state_id\":\"finalize.merge-sync\",\"attempts\":1", "\"attempts\":1"),
                        "field 'state_id' of the retry counter 'sync_failed' is missing"),
                Arguments.of("a binding of another state", DOCUMENT.replace(
                        "\"active_job\":{\"state_id\":\"finalize.merge-sync\"",
                        "\"active_job\":{\"state_id\":\"finalize.merge-gate\""), "'active_job' is bound to"),
                Arguments.of("plan-only members in the workspace", WORKSPACE.replace("\"retry_counters\":{},",
                        "\"retry_counters\":{},\"outline_loop_backs\":1,"), "kept for plan scopes only"),
                Arguments.of("an integrity without its breach", DOCUMENT.replace("\"integrity\":null",
                                "\"integrity\":[{\"kind\":\"store_tampered\",\"store\":\"mcp/status.json\","
                                        + "\"recorded_size\":null,\"current_size\":null,"
                                        + "\"recorded_digest\":\"x\",\"current_digest\":null,\"parts\":[]}]"),
                        "'pending_condition.integrity' is required for integrity_breach and only for it"),
                Arguments.of("the lesson store as scope", WORKSPACE.replace("\"scope_type\":\"workspace\"",
                        "\"scope_type\":\"lessons\""), "'scope_type' has the undeclared value 'lessons'"),
                Arguments.of("a command id of 15 digits", DOCUMENT.replace("cmd-0123456789abcdef",
                        "cmd-0123456789abcde"), "'command_id' is malformed: cmd-0123456789abcde"),
                Arguments.of("a command id with an upper-case digit", DOCUMENT.replace("cmd-0123456789abcdef",
                        "cmd-0123456789ABCDEf"), "'command_id' is malformed: cmd-0123456789ABCDEf"),
                Arguments.of("a correlation id in the command member", DOCUMENT.replace("cmd-0123456789abcdef",
                        "cor-0123456789abcdef"), "'command_id' is malformed: cor-0123456789abcdef"),
                Arguments.of("a correlation id of 15 digits", DOCUMENT.replace("cor-0123456789abcdef",
                        "cor-0123456789abcde"), "'correlation_id' is malformed: cor-0123456789abcde"),
                Arguments.of("an unknown provenance", DOCUMENT.replace("\"source\":\"literal\"",
                        "\"source\":\"invented\""), "'arg_sources.source' has the undeclared value 'invented'"),
                Arguments.of("a slot without its value", withSlot(SLOT.replace("\"value\":\"feat: a message\",", "")),
                        "field 'value' of the slot 'plan:message' is missing"),
                Arguments.of("a slot without its filled_at",
                        withSlot(SLOT.replace(",\"filled_at\":\"2026-10-12T10:00:00Z\"", "")),
                        "field 'filled_at' of the slot 'plan:message' is missing"),
                Arguments.of("a slot with an unknown provenance",
                        withSlot(SLOT.replace("\"task_submit\"", "\"literal\"")),
                        "'slots.source' has the undeclared value 'literal'"),
                Arguments.of("a CI wait with a negative expected duration",
                        withCiWait(CI_WAIT.replace("\"expected_duration_seconds\":3600",
                                "\"expected_duration_seconds\":-1")),
                        "'ci_waits.expected_duration_seconds' must not be negative"),
                Arguments.of("a CI wait whose last change is before its beginning",
                        withCiWait(CI_WAIT.replace("\"last_change\":\"2026-10-12T09:30:00Z\"",
                                "\"last_change\":\"2026-10-12T08:59:59Z\"")),
                        "'ci_waits.last_change' is before 'ci_waits.since'"),
                Arguments.of("a CI wait whose retry-after is beyond the cap",
                        withCiWait(CI_WAIT.replace("\"retry_after\":\"2026-10-12T10:05:00Z\"",
                                "\"retry_after\":\"2026-10-12T11:00:01Z\"")),
                        "'ci_waits.retry_after' is beyond the cap"),
                Arguments.of("a CI wait without its since member",
                        withCiWait(CI_WAIT.replace("\"since\":\"2026-10-12T09:00:00Z\",", "")),
                        "field 'since' of the ci wait 'finalize.watch-ci-and-bots' is missing"),
                Arguments.of("a CI wait with an unknown member",
                        withCiWait(CI_WAIT.replace("{\"expected_duration_seconds\"",
                                "{\"made_up\":1,\"expected_duration_seconds\"")),
                        "undeclared field 'made_up'"));
    }

    /** @return one call frame in the canonical form (wire shape) */
    private static String frame() {
        return "{\"caller_workflow_id\":\"w\",\"caller_state_id\":\"s\","
                + "\"subworkflow_id\":\"x\",\"entry\":\"main\",\"bound_args\":{},"
                + "\"arg_sources\":{},\"command_id\":\"cmd-0123456789abcdef\","
                + "\"correlation_id\":\"cor-0123456789abcdef\",\"pushed_at\":\"2026-10-12T10:00:00Z\"}";
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("matched control: the canonical documents are read")
        void controlsAreRead() {
            assertAll(
                    () -> assertDoesNotThrow(() -> read(DOCUMENT), "the plan document should be read"),
                    () -> assertDoesNotThrow(() -> read(WORKSPACE), "the workspace document should be read"),
                    () -> assertDoesNotThrow(() -> read(DOCUMENT.replace("\"call_stack\":[", "\"call_stack\":["
                            + (frame() + ",").repeat(3))), "a call stack of exactly 4 frames"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.store.WorkflowStatusCodecTest#refusals")
        @DisplayName("a document outside the schema is refused as unreadable, naming the file and the member")
        void refusedAsUnreadable(String name, String document, String detail) {
            var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                    "the document should be refused by the reader");

            assertAll(
                    () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(), "the refusal should be unreadable"),
                    () -> assertEquals(FILE, refusal.file(), "the refusal should name the file read"),
                    () -> assertTrue(refusal.getMessage().contains(detail),
                            "the refusal should carry the expected detail"));
        }

        @Test
        @DisplayName("another format version is refused as outdated or newer before any member is read")
        void otherFormatVersion() {
            var newerDocument = DOCUMENT.replace("\"format_version\":1", "\"format_version\":2");
            var outdatedDocument = DOCUMENT.replace("\"format_version\":1", "\"format_version\":0")
                    .replace("\"loop_back_iteration\":2", "\"loop_back_iteration\":\"2\"");

            var newer = assertThrows(StoreRefusal.class, () -> read(newerDocument),
                    "a newer document should be refused");
            var outdated = assertThrows(StoreRefusal.class, () -> read(outdatedDocument),
                    "an outdated document should be refused");

            assertAll(
                    () -> assertEquals(Outcome.FORMAT_NEWER, newer.outcome(), "the newer version should be reported"),
                    () -> assertEquals(Outcome.FORMAT_OUTDATED, outdated.outcome(),
                            "the outdated version should be reported"));
        }

        @Test
        @DisplayName("a retained member outside the schema is not written")
        void writeRefusesForeignRetained() {
            var status = read(WORKSPACE).withRetained(Map.of("engine_cache", "{}"));

            assertThrows(IllegalArgumentException.class, () -> WorkflowStatusCodec.write(status),
                    "a foreign retained member should be refused");
        }

        @ParameterizedTest(name = "a terminal reason on the {0} scope")
        @ValueSource(strings = {"plan", "workspace", "machine"})
        @DisplayName("a terminal reason on a scope that is not an epic is refused with the member named")
        void terminalReasonIsEpicOnly(String scope) {
            var document = switch (scope) {
                case "plan" -> EPIC.replace("\"scope_type\":\"epic\"", "\"scope_type\":\"plan\"");
                case "workspace" -> EPIC.replace("\"scope_type\":\"epic\",\"scope_id\":\"epic-1\"",
                        "\"scope_type\":\"workspace\",\"scope_id\":null");
                case "machine" -> EPIC.replace("\"scope_type\":\"epic\",\"scope_id\":\"epic-1\"",
                        "\"scope_type\":\"machine\",\"scope_id\":null");
                default -> throw new IllegalArgumentException("the fixture names no scope: " + scope);
            };

            var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                    "a non-epic scope with a terminal reason should be refused");

            assertTrue(refusal.getMessage().contains("'terminal_reason' is kept for the epic scope only: " + scope),
                    "the refusal should name the member and the scope");
        }

        // The scope names and the member name are the wire format of the status document.
        @ParameterizedTest(name = "a title on the {0} scope")
        @ValueSource(strings = {"epic", "workspace", "machine"})
        @DisplayName("a title on a scope that is not a plan is refused with the member named")
        void titleIsPlanOnly(String scope) {
            var title = Generators.letterStrings(5, 40).next();
            var titled = EPIC.replace("\"title\":null", "\"title\":\"" + title + "\"")
                    .replace("\"terminal_reason\":\"completed\"", "\"terminal_reason\":null");
            var document = switch (scope) {
                case "epic" -> titled;
                case "workspace" -> titled.replace("\"scope_type\":\"epic\",\"scope_id\":\"epic-1\"",
                        "\"scope_type\":\"workspace\",\"scope_id\":null");
                case "machine" -> titled.replace("\"scope_type\":\"epic\",\"scope_id\":\"epic-1\"",
                        "\"scope_type\":\"machine\",\"scope_id\":null");
                default -> throw new IllegalArgumentException("the fixture names no scope: " + scope);
            };

            var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                    "a title outside a plan should be refused");

            assertTrue(refusal.getMessage().contains("'title' is kept for the plan scope only: " + scope),
                    "the refusal should name the member and the scope");
        }

        @Test
        @DisplayName("an epic's status cannot be built with a title, and a plan's keeps its title")
        void titleCannotBeWrittenOutsideAPlan() {
            var title = Generators.letterStrings(5, 40).next();
            var epicWithTitle = read(EPIC).toBuilder().title(title);

            var refused = assertThrows(IllegalArgumentException.class, epicWithTitle::build,
                    "the builder refuses an epic's title");
            var plan = read(DOCUMENT).toBuilder().title(title).build();

            assertAll("the title's scope",
                    () -> assertTrue(refused.getMessage().contains("'title' is kept for the plan scope only: epic"),
                            "the write-side refusal names the scope"),
                    () -> assertEquals(title, read(written(plan)).title(),
                            "a plan's title is written and read"));
        }

        @Test
        @DisplayName("a status of a non-epic scope cannot be built with a terminal reason, so it cannot be written")
        void terminalReasonCannotBeWritten() {
            var withTerminalReason = read(DOCUMENT).toBuilder().terminalReason("completed");

            var refused = assertThrows(IllegalArgumentException.class, withTerminalReason::build,
                    "the builder refuses a plan's terminal reason");

            assertTrue(refused.getMessage().contains("'terminal_reason' is kept for the epic scope only: plan"),
                    "the write-side refusal should name the member and the scope");
        }
    }

    /**
     * One waiver request in the canonical form.
     *
     * @param outcome  the outcome as JSON text, {@code null} for a pending request
     * @param waiverId the waiver id as JSON text
     * @param answered the answered act as JSON text
     */
    static String request(String outcome, String waiverId, String answered) {
        return "{\"request_id\":" + json(REQUEST_ID) + ",\"gate\":\"retry_budget:ci-failure\",\"policy\":"
                + "\"remediation.ci-failure\",\"rationale\":" + json(RATIONALE) + ",\"evidence_uri\":"
                + json(EVIDENCE_URI) + ",\"requested_at\":" + json(REQUESTED_AT.toString()) + ",\"outcome\":"
                + outcome + ",\"waiver_id\":" + waiverId + ",\"answered\":" + answered
                + ",\"pr_comment_ref\":" + json(PR_COMMENT_REF) + "}";
    }

    static final String ANSWERED_WEB = "{\"channel\":\"web\",\"device_id\":" + json(DEVICE) + ",\"reason\":null,"
            + "\"at\":" + json(ANSWERED_AT.toString()) + "}";
    static final String ANSWERED_CLI = "{\"channel\":\"cli\",\"device_id\":null,\"reason\":" + json(DECLINE_REASON)
            + ",\"at\":" + json(ANSWERED_AT.toString()) + "}";
    static final String PENDING = request("null", "null", "null");

    static String withRequests(String... requests) {
        return DOCUMENT.replace("\"waiver_requests\":[]", "\"waiver_requests\":[" + String.join(",", requests) + "]");
    }

    /** @return the text as the JSON string the codec writes, without escapes */
    private static String quoted(String text) {
        return "\"" + text + "\"";
    }

    static Stream<Arguments> requestsPerOutcome() {
        return Stream.of(
                Arguments.of("pending", PENDING, null),
                Arguments.of("waived", request("\"waived\"", json(WAIVED_ID), ANSWERED_WEB),
                        WaiverRequestOutcome.WAIVED),
                Arguments.of("raised", request("\"raised\"", json(RAISED_ID), ANSWERED_WEB),
                        WaiverRequestOutcome.RAISED),
                Arguments.of("declined", request("\"declined\"", "null", ANSWERED_CLI), WaiverRequestOutcome.DECLINED),
                Arguments.of("cancelled", request("\"cancelled\"", "null", "null"), WaiverRequestOutcome.CANCELLED));
    }

    static Stream<Arguments> requestRefusals() {
        var notARequestId = "W-" + REQUEST_NUMBER;
        var notAWaiverId = "WR-" + WAIVER_NUMBER;
        return Stream.of(
                Arguments.of("an unknown outcome", request("\"lapsed\"", "null", "null"),
                        "'waiver_requests.outcome' has the undeclared value 'lapsed'"),
                Arguments.of("the outcome expired, which no request has", request("\"expired\"", "null", "null"),
                        "'waiver_requests.outcome' has the undeclared value 'expired'"),
                Arguments.of("a time limit member", PENDING.replace("\"pr_comment_ref\"",
                                "\"expires_at\":" + json(instant().toString()) + ",\"pr_comment_ref\""),
                        "undeclared field 'expires_at'"),
                Arguments.of("a missing rationale", PENDING.replace("\"rationale\":" + json(RATIONALE) + ",", ""),
                        "field 'rationale' of the waiver request 'waiver_requests[0]' is missing"),
                Arguments.of("an empty rationale", PENDING.replace(json(RATIONALE), quoted("")),
                        "The rationale of a waiver request has 1 to 2000 characters, not 0"),
                Arguments.of("a rationale over 2000 characters", PENDING.replace(json(RATIONALE),
                                quoted("r".repeat(2001))),
                        "The rationale of a waiver request has 1 to 2000 characters, not 2001"),
                Arguments.of("a request id of another form", PENDING.replace(json(REQUEST_ID), json(notARequestId)),
                        "Not a waiver request id (WR- and digits): " + notARequestId),
                Arguments.of("a waiver id of another form", request("\"waived\"", json(notAWaiverId), ANSWERED_WEB),
                        "Not a waiver id (W- and digits): " + notAWaiverId),
                Arguments.of("an answer through another channel", request("\"declined\"", "null",
                        ANSWERED_CLI.replace("\"cli\"", "\"quorum\"")),
                        "'answered.channel' has the undeclared value 'quorum'"),
                Arguments.of("an answer without its device id", request("\"declined\"", "null",
                        ANSWERED_CLI.replace("\"device_id\":null,", "")), "field 'device_id' of the answered is missing"),
                Arguments.of("an answer from a device id of another form", request("\"waived\"", json(WAIVED_ID),
                        ANSWERED_WEB.replace(DEVICE, "dev-XYZ")),
                        "Not a device id (dev- and 12 hex digits): dev-XYZ"),
                Arguments.of("a decline reason over 2000 characters", request("\"declined\"", "null",
                        ANSWERED_CLI.replace(json(DECLINE_REASON), quoted("r".repeat(2001)))),
                        "The reason of an answer has at most 2000 characters, not 2001"),
                Arguments.of("a rationale over 2000 supplementary characters", PENDING.replace(json(RATIONALE),
                                quoted(WaiverRecordCodecTest.SUPPLEMENTARY.repeat(2001))),
                        "The rationale of a waiver request has 1 to 2000 characters, not 2001"),
                Arguments.of("a decline reason over 2000 supplementary characters", request("\"declined\"", "null",
                        ANSWERED_CLI.replace(json(DECLINE_REASON),
                                quoted(WaiverRecordCodecTest.SUPPLEMENTARY.repeat(2001)))),
                        "The reason of an answer has at most 2000 characters, not 2001"),
                Arguments.of("a request that is no object", json(REQUEST_ID),
                        "'waiver_requests[0]' must be an object"));
    }

    @Nested
    @DisplayName("the waiver requests")
    class WaiverRequests {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.store.WorkflowStatusCodecTest#requestsPerOutcome")
        @DisplayName("a request of each outcome, and a pending one, is typed and written back byte for byte")
        void roundTripPerOutcome(String name, String request, WaiverRequestOutcome outcome) {
            var document = withRequests(request);

            var status = read(document);

            var typed = status.waiverRequests().getFirst();
            assertAll(
                    () -> assertArrayEquals(bytes(document), WorkflowStatusCodec.write(status),
                            "the request should be written back byte for byte"),
                    () -> assertEquals(1, status.waiverRequests().size(), "the status should hold one request"),
                    () -> assertEquals(outcome, typed.outcome(), "the outcome should be typed"),
                    () -> assertEquals(REQUEST_ID, typed.requestId(), "the request id should be typed"),
                    () -> assertEquals("retry_budget:ci-failure", typed.gate(), "the gate should be typed"),
                    () -> assertEquals(REQUESTED_AT, typed.requestedAt(), "the request instant should be typed"),
                    () -> assertFalse(status.retained().containsKey("waiver_requests"),
                            "the requests should no longer be retained"));
        }

        @Test
        @DisplayName("the members of a request and of its answer are typed")
        void typedRequest() {
            var request = read(withRequests(request("\"waived\"", json(WAIVED_ID), ANSWERED_WEB))).waiverRequests()
                    .getFirst();

            assertAll(
                    () -> assertEquals("remediation.ci-failure", request.policy(), "the policy should be typed"),
                    () -> assertEquals(RATIONALE, request.rationale(), "the rationale should keep its escapes"),
                    () -> assertEquals(EVIDENCE_URI, request.evidenceUri(), "the evidence uri should be typed"),
                    () -> assertEquals(WAIVED_ID, request.waiverId(), "the waiver id should be typed"),
                    () -> assertEquals(PR_COMMENT_REF, request.prCommentRef(), "the comment ref should be typed"),
                    () -> assertEquals(WaiverRecord.Channel.WEB, request.answered().channel(),
                            "the answer channel should be typed"),
                    () -> assertEquals(DEVICE, request.answered().deviceId(), "the answer device should be typed"),
                    () -> assertNull(request.answered().reason(), "a waived answer should carry no reason"),
                    () -> assertEquals(ANSWERED_AT, request.answered().at(), "the answer instant should be typed"));
        }

        @ParameterizedTest(name = "{0} supplementary characters")
        @ValueSource(ints = {1, 1500, 2000})
        @DisplayName("a rationale and a decline reason are counted in characters, as the schema counts them (bounds)")
        void textLengthInCodePoints(int characters) {
            var text = WaiverRecordCodecTest.SUPPLEMENTARY.repeat(characters);
            var declined = request("\"declined\"", "null", ANSWERED_CLI.replace(json(DECLINE_REASON), quoted(text)))
                    .replace(json(RATIONALE), quoted(text));

            var request = read(withRequests(declined)).waiverRequests().getFirst();

            assertAll(
                    () -> assertEquals(text, request.rationale(), "the rationale should be read whole"),
                    () -> assertEquals(text, request.answered().reason(), "the decline reason should be read whole"));
        }

        @Test
        @DisplayName("several requests keep the order of the document")
        void order() {
            var second = PENDING.replace(json(REQUEST_ID), json(SECOND_REQUEST_ID));
            var document = withRequests(request("\"declined\"", "null", ANSWERED_CLI), second);

            var status = read(document);

            assertAll(
                    () -> assertEquals(List.of(REQUEST_ID, SECOND_REQUEST_ID),
                            status.waiverRequests().stream().map(WaiverRequest::requestId).toList(),
                            "the requests should keep the document order"),
                    () -> assertArrayEquals(bytes(document), WorkflowStatusCodec.write(status),
                            "the requests should be written back as read"));
        }

        @Test
        @DisplayName("a document without waiver_requests reads as no request and is written with []")
        void absentReadsEmpty() {
            var document = DOCUMENT.replace("\"waiver_requests\":[],", "");

            var status = read(document);

            assertAll(
                    () -> assertEquals(List.of(), status.waiverRequests(), "an absent member should read empty"),
                    () -> assertArrayEquals(bytes(DOCUMENT), WorkflowStatusCodec.write(status),
                            "the empty requests should be written as []"));
        }

        @Test
        @DisplayName("a request with only its required members reads its other members as null")
        void requiredOnly() {
            var minimal = "{\"request_id\":" + json(REQUEST_ID) + ",\"gate\":\"ci\",\"rationale\":" + json(RATIONALE)
                    + ",\"requested_at\":" + json(REQUESTED_AT.toString()) + "}";

            var request = read(withRequests(minimal)).waiverRequests().getFirst();

            assertAll(
                    () -> assertNull(request.policy(), "an absent policy should read as null"),
                    () -> assertNull(request.evidenceUri(), "an absent evidence should read as null"),
                    () -> assertNull(request.outcome(), "an absent outcome should read as null"),
                    () -> assertNull(request.waiverId(), "an absent waiver id should read as null"),
                    () -> assertNull(request.answered(), "an absent answer should read as null"),
                    () -> assertNull(request.prCommentRef(), "an absent comment ref should read as null"));
        }

        @Test
        @DisplayName("a second pending request is refused: at most one awaits the operator")
        void onePendingAtATime() {
            var second = PENDING.replace(json(REQUEST_ID), json(SECOND_REQUEST_ID));
            var document = withRequests(PENDING, second);
            var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                    "two pending requests should be refused");
            var status = read(DOCUMENT);
            var pending = read(withRequests(PENDING)).waiverRequests().getFirst();
            var duplicated = List.of(pending, pending.toBuilder().requestId(SECOND_REQUEST_ID).build());

            assertAll(
                    () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(), "the refusal should be unreadable"),
                    () -> assertEquals(FILE, refusal.file(), "the refusal should name the file read"),
                    () -> assertTrue(refusal.getMessage().contains("waiver_requests"),
                            "the refusal should name the waiver requests"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> status.withWaiverRequests(duplicated),
                            "two pending requests should not be set"));
        }

        @Test
        @DisplayName("the same request id filed twice is refused, whatever its outcome")
        void requestIdTwice() {
            var declined = request("\"declined\"", "null", ANSWERED_CLI);
            var document = withRequests(declined, PENDING);
            var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                    "a request id filed twice should be refused");

            assertAll(
                    () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(), "the refusal should be unreadable"),
                    () -> assertTrue(refusal.getMessage().contains(REQUEST_ID),
                            "the refusal should name the request id"));
        }

        @Test
        @DisplayName("a null component is refused, never turned into an empty list")
        void nullComponentRefused() {
            var builder = read(DOCUMENT).toBuilder().waiverRequests(null);

            var thrown = assertThrows(NullPointerException.class, builder::build,
                    "a null waiver request list should be refused");

            assertEquals("waiverRequests", thrown.getMessage(), "the refusal should name the component");
        }

        @Test
        @DisplayName("the workspace scope carries no waiver request and is written without the member")
        void planScopeOnly() {
            var workspace = read(WORKSPACE);
            var pending = read(withRequests(PENDING)).waiverRequests();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> workspace.withWaiverRequests(pending),
                            "the workspace should take no waiver request"),
                    () -> assertFalse(written(workspace).contains("waiver_requests"),
                            "the workspace should omit the member"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.store.WorkflowStatusCodecTest#requestRefusals")
        @DisplayName("a request outside its schema is refused as unreadable, naming the file and the member")
        void refused(String name, String request, String detail) {
            var document = withRequests(request);

            var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                    "the request should be refused by the reader");

            assertAll(
                    () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(), "the refusal should be unreadable"),
                    () -> assertEquals(FILE, refusal.file(), "the refusal should name the file read"),
                    () -> assertTrue(refusal.getMessage().contains(detail),
                            "the refusal should carry the expected detail"));
        }
    }

    @Nested
    @DisplayName("the policy classes")
    class PolicyClasses {

        private static final Set<String> SIX_CLASSES = Set.of("ci-failure", "review-findings", "build-failure",
                "merge-conflict", "qgate-findings", "analysis");

        @Test
        @DisplayName("the closed set holds exactly the six remediation policy classes (the closed set is the contract)")
        void exactlySix() {
            assertEquals(SIX_CLASSES, WorkflowStatus.POLICY_CLASSES, "the policy classes should be the six");
        }

        @Test
        @DisplayName("a policy counter with round records round-trips through the codec")
        void policyCounterRoundsRoundTrip() {
            var commit = "0123456789abcdef0123456789abcdef01234567";
            var counter = WorkflowStatus.PolicyCounter.builder().retryUsed(1).fixUsed(2)
                    .rounds(List.of(new WorkflowStatus.RoundRecord(1, List.of("F-1", "F-2"),
                                    Map.of("F-2", "src/AppTest.java:rejects"), commit),
                            new WorkflowStatus.RoundRecord(2, List.of(), Map.of(), null)))
                    .build();
            var status = read(DOCUMENT).withPolicyCounters(Map.of("review-findings", counter));

            var reread = read(written(status));

            assertAll("the round records round-trip",
                    () -> assertEquals(counter.rounds(), reread.policyCounters().get("review-findings").rounds(),
                            "the round records survive the round trip"),
                    () -> assertEquals(written(status), written(reread),
                            "the status is written again the same"));
        }

        @Test
        @DisplayName("a status with counters for each of the six classes round-trips")
        void sixClassesRoundTrip() {
            var counters = new LinkedHashMap<String, WorkflowStatus.PolicyCounter>();
            SIX_CLASSES.stream().sorted().forEach(policyClass -> counters.put(policyClass,
                    new WorkflowStatus.PolicyCounter(Generators.integers(0, 20).next(),
                            Generators.integers(0, 20).next(), null, null, List.of())));
            var status = read(DOCUMENT).withPolicyCounters(counters);

            var reread = read(written(status));

            assertAll(
                    () -> assertEquals(counters, reread.policyCounters(), "the policy counters should round-trip"),
                    () -> assertEquals(written(status), written(reread),
                            "the status should be written again the same"));
        }
    }

    @Nested
    @DisplayName("the bound job id")
    class BoundJobId {

        private static final String STATE = "finalize.merge-sync";

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"g-0123456789abcdef", "v-0123456789abcdef", "finalize.merge-sync", "sync", "a.b.c",
                "a_b-c.d9"})
        @DisplayName("a job id or a dotted state identifier is accepted (grammar cases are the contract)")
        void accepted(String jobId) {
            assertDoesNotThrow(() -> new WorkflowStatus.ActiveJob(STATE, jobId), "the bound job id should be accepted");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"", "G-0123456789abcdef", "1sync", "Sync", "sync.", ".sync", "sync..x", "sync.1x",
                "a.-b", "sync merge"})
        @DisplayName("a value of neither shape is refused (grammar cases are the contract)")
        void refused(String jobId) {
            assertThrows(IllegalArgumentException.class, () -> new WorkflowStatus.ActiveJob(STATE, jobId),
                    "the bound job id should be refused");
        }

        @Test
        @DisplayName("every segment is at most 32 characters long (the length boundary)")
        void segmentLength() {
            var longest = "a" + "b".repeat(31);
            var tooLong = "a" + "b".repeat(32);

            assertAll(
                    () -> assertDoesNotThrow(() -> new WorkflowStatus.ActiveJob(STATE, longest + "." + longest),
                            "segments of 32 characters should be accepted"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new WorkflowStatus.ActiveJob(STATE, longest + "." + tooLong),
                            "a second segment of 33 should be refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new WorkflowStatus.ActiveJob(STATE, tooLong),
                            "a single segment of 33 should be refused"));
        }
    }
}
