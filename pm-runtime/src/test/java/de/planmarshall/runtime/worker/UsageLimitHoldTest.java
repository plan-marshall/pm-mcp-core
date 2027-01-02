/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.WorkerState;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The hold of a role at the usage limit of its harness's account (Model Work § Usage-Limit Hold) over a clock the test
 * moves. The two hours to the reset and the bound of 604800 s are the contract's.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Usage-limit hold")
class UsageLimitHoldTest {

    private static final Instant NOW = Instant.parse("2027-01-02T10:00:00Z");

    private static final Instant RESET = NOW.plus(Duration.ofHours(2));

    private final AtomicReference<Instant> now = new AtomicReference<>(NOW);

    private final List<AuditEvent> audits = new ArrayList<>();

    private final UsageLimitHold hold = new UsageLimitHold(audits::add, now::get);

    private String role;

    private String harness;

    private String digest;

    private String output;

    @BeforeEach
    void draw() {
        role = RuntimeGenerators.words().next();
        harness = RuntimeGenerators.words().next();
        digest = RuntimeGenerators.sha256Digests().next();
        output = Generators.letterStrings(3, 40).next();
    }

    private WorkerGeneration worker() {
        return worker(role);
    }

    private WorkerGeneration worker(String ofRole) {
        var jobId = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        return WorkerGeneration.builder().generationId(jobId).role(ofRole).harness(harness)
                .model(RuntimeGenerators.words().next()).form(RoleForm.WARM)
                .workdirKind(LaunchRequest.WorkdirKind.PROJECT_CHECKOUT).workdir(Path.of("/project"))
                .configurationDigest(digest).startedAt(now.get()).jobId(JobId.parse(jobId).orElseThrow())
                .slot(new ModelSlots.Lease(jobId, ofRole)).lifecycle(WorkerLifecycle.STARTING)
                .servedTasks(List.of()).contextTokens(WorkerState.ContextTokens.NOT_MEASURED).build();
    }

    private WorkerGeneration probe() {
        now.set(RESET);
        assertFalse(hold.holds(role, harness, digest), "the reset admits the probe");
        var probe = worker();
        hold.started(probe);
        return probe;
    }

    /** Reports the end of a worker that left no result and has the hold it began recorded, as the pass does. */
    private boolean ended(WorkerGeneration worker, @Nullable Instant resetsAt, String text) {
        var reported = hold.ended(worker, resetsAt, text, () -> false);
        hold.announce(reported);
        return reported.atTheLimit();
    }

    private boolean held() {
        return !hold.inForce().isEmpty();
    }

    @Test
    @DisplayName("a refusal two hours ahead holds its role on its harness until the reset and reports it once")
    void aRefusalHoldsTheRole() {
        var limited = ended(worker(), RESET, output);

        assertAll(
                () -> assertTrue(limited, "the worker ended at the usage limit"),
                () -> assertTrue(hold.holds(role, harness, digest), "the role is held on the harness"),
                () -> assertFalse(hold.holds(role + "-other", harness, digest), "another role learns it from its own"),
                () -> assertFalse(hold.holds(role, harness + "-other", digest), "another harness is not held"),
                () -> assertEquals(List.of(new UsageLimitHold.Hold(role, harness, digest, RESET, output)),
                        hold.inForce(), "the clients read the reset and the text"),
                () -> assertEquals(List.of(new AuditEvent("worker_starts_held", "job", "warning", Map.of("role", role,
                                "harness", harness, "resets_at", RESET.toString(), "harness_error", output))), audits,
                        "the audit log records the hold once"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKER_STARTS_HELD.resolveIdentifierString());
    }

    @Test
    @DisplayName("one second before the reset the role is held, at the reset one probe starts and no second")
    void oneProbeAtTheReset() {
        ended(worker(), RESET, output);
        now.set(RESET.minusSeconds(1));
        var before = hold.holds(role, harness, digest);

        probe();

        assertAll(
                () -> assertTrue(before, "the hold lasts until the reset"),
                () -> assertTrue(hold.holds(role, harness, digest), "a second start waits for the probe"),
                () -> assertTrue(held(), "the hold is shown while its probe runs"));
    }

    @Test
    @DisplayName("a hold whose reset passed and that runs no probe keeps nothing back and is not shown")
    void aPassedHoldIsNotShown() {
        ended(worker(), RESET, output);

        now.set(RESET);

        assertFalse(held(), "the next task of the role starts");
    }

    @Test
    @DisplayName("a start that brought no worker gives the probe back at once")
    void aDeclinedProbe() {
        ended(worker(), RESET, output);
        now.set(RESET);
        hold.holds(role, harness, digest);

        hold.probeDeclined(role, harness, digest);

        assertFalse(hold.holds(role, harness, digest), "the next start is the probe");
    }

    @Test
    @DisplayName("a running probe is not given back by a start that is held beside it")
    void aRunningProbeIsKept() {
        ended(worker(), RESET, output);
        probe();

        hold.probeDeclined(role, harness, digest);

        assertTrue(hold.holds(role, harness, digest), "the running probe keeps the hold");
    }

    @Test
    @DisplayName("the probe's first call ends the hold, the call of a worker beside it does not")
    void theFirstCallOfTheProbe() {
        ended(worker(), RESET, output);
        var probe = probe();
        hold.firstCall(worker().generationId());
        var afterAnother = hold.holds(role, harness, digest);

        hold.firstCall(probe.generationId());

        assertAll(
                () -> assertTrue(afterAnother, "another worker's call proves nothing"),
                () -> assertFalse(hold.holds(role, harness, digest), "the probe's first call ends the hold"));
    }

    @Test
    @DisplayName("the submitted task of a probe that makes no call ends the hold")
    void theResultOfTheProbe() {
        ended(worker(), RESET, output);
        var probe = probe();

        hold.submitted(probe.generationId());

        assertFalse(hold.holds(role, harness, digest), "the probe's result ends the hold");
    }

    @Test
    @DisplayName("a result accepted after the worker's end takes the hold back that end began")
    void aLateResult() {
        var worker = worker();
        ended(worker, RESET, output);

        hold.submitted(worker.generationId());

        assertFalse(hold.holds(role, harness, digest), "a worker with a result holds nothing");
    }

    @Test
    @DisplayName("a probe that reports a later reset renews the hold and frees the next probe")
    void aLaterResetRenews() {
        ended(worker(), RESET, output);
        var probe = probe();
        var later = RESET.plus(Duration.ofHours(5));

        var limited = ended(probe, later, output);
        var heldBefore = hold.holds(role, harness, digest);
        now.set(later);

        assertAll(
                () -> assertTrue(limited, "the probe ended at the usage limit"),
                () -> assertTrue(heldBefore, "the renewed hold keeps the role back"),
                () -> assertFalse(hold.holds(role, harness, digest), "the later reset admits the next probe"),
                () -> assertEquals(2, audits.size(), "the renewal is recorded as well"));
    }

    @Test
    @DisplayName("a probe that ends with the same reset, or without one, ends the hold and is an end like any other")
    void aProbeWithoutALaterReset() {
        ended(worker(), RESET, output);
        var same = ended(probe(), RESET, output);
        var afterTheSame = hold.holds(role, harness, digest);
        now.set(NOW);
        ended(worker(), RESET, output);
        var none = ended(probe(), null, output);

        assertAll(
                () -> assertFalse(same, "the same reset is no evidence again"),
                () -> assertFalse(afterTheSame, "the hold is over after it"),
                () -> assertFalse(none, "a probe without a line proves no limit"),
                () -> assertFalse(hold.holds(role, harness, digest), "the hold is over after that one too"));
    }

    @Test
    @DisplayName("a worker that ran beside the first ends at the same limit, without a second record")
    void aSecondWorkerAtTheSameLimit() {
        var second = worker();
        ended(worker(), RESET, output);

        assertAll(
                () -> assertTrue(ended(second, RESET, output), "the second worker met the same limit"),
                () -> assertTrue(ended(second, RESET, output), "a repeated end answers the same"),
                () -> assertEquals(1, audits.size(), "the hold is recorded once"));
    }

    @Test
    @DisplayName("the end of a worker beside the probe leaves the hold and the probe alone")
    void anEndBesideTheProbe() {
        var beside = worker();
        ended(worker(), RESET, output);
        probe();

        var limited = ended(beside, null, output);

        assertAll(
                () -> assertFalse(limited, "an end without a line is no limit's end"),
                () -> assertTrue(hold.holds(role, harness, digest), "the probe still runs"));
    }

    @Test
    @DisplayName("a later reset of a worker beside the running probe leaves the hold to the probe")
    void aLaterResetBesideTheProbe() {
        var beside = worker();
        ended(worker(), RESET, output);
        var probe = probe();
        var later = RESET.plus(Duration.ofHours(5));

        var limited = ended(beside, later, output);
        var resets = hold.inForce().stream().map(UsageLimitHold.Hold::resetsAt).toList();
        hold.firstCall(probe.generationId());

        assertAll(
                () -> assertTrue(limited, "the worker beside it met the limit"),
                () -> assertEquals(List.of(RESET), resets, "the hold keeps the reset it has"),
                () -> assertFalse(held(), "the probe's first call ends the hold"));
    }

    @Test
    @DisplayName("a result accepted while the output was read leaves no hold and no record")
    void aResultAcceptedMeanwhile() {
        var worker = worker();

        var reported = hold.ended(worker, RESET, output, () -> true);
        hold.announce(reported);

        assertAll(
                () -> assertFalse(reported.atTheLimit(), "a worker with a result met no limit"),
                () -> assertFalse(held(), "the role is not held for it"),
                () -> assertEquals(List.of(), audits, "nothing is recorded as held"));
    }

    @ParameterizedTest
    // Contract: a reset in the past, at the present instant, and one second beyond the bound of 604800 s
    @ValueSource(longs = {-7_200, 0, 604_801})
    @DisplayName("a reset that does not lie ahead within the bound holds nothing")
    void aResetOutsideTheBound(long seconds) {
        var limited = ended(worker(), NOW.plusSeconds(seconds), output);

        assertAll(
                () -> assertFalse(limited, "the end is handled as every other"),
                () -> assertFalse(hold.holds(role, harness, digest), "the role is not held for it"),
                () -> assertEquals(List.of(), audits, "nothing is recorded as held"));
    }

    @Test
    @DisplayName("a reset at the bound of 604800 s holds")
    void aResetAtTheBound() {
        assertTrue(ended(worker(), NOW.plusSeconds(604_800), output), "the bound itself is admitted");
    }

    @Test
    @DisplayName("another configuration of the role starts at once and leaves the hold of the first alone")
    void anotherConfigurationBesideIt() {
        ended(worker(), RESET, output);

        var other = hold.holds(role, harness, digest + "0");

        assertAll(
                () -> assertFalse(other, "another configuration is not held"),
                () -> assertTrue(hold.holds(role, harness, digest), "the first configuration stays held"));
    }

    @Test
    @DisplayName("two configurations of one role are held apart, each with its own probe")
    void twoConfigurationsAtTheLimit() {
        var first = digest;
        ended(worker(), RESET, output);
        digest = first + "0";
        ended(worker(), RESET, output);
        var probe = probe();
        var firstProbe = hold.holds(role, harness, first);

        hold.firstCall(probe.generationId());

        assertAll(
                () -> assertEquals(2, audits.size(), "each hold is recorded once"),
                () -> assertFalse(firstProbe, "the other configuration has its own probe"),
                () -> assertTrue(hold.holds(role, harness, first), "its probe is not settled by the call"),
                () -> assertFalse(hold.holds(role, harness, digest), "the probe's own hold is over"));
    }

    @Test
    @DisplayName("a new enrolment ends the holds of every role there and takes no report of an older worker")
    void aNewEnrolment() {
        var older = worker();
        ended(worker(), RESET, output);
        ended(worker(role + "-other"), RESET, output);
        now.set(NOW.plusSeconds(60));
        hold.harnessEnrolled(harness + "-other");
        var afterAnother = hold.inForce().size();

        hold.harnessEnrolled(harness);

        assertAll(
                () -> assertEquals(2, afterAnother, "another harness's enrolment ends none"),
                () -> assertFalse(held(), "the enrolment ends the holds of the harness"),
                () -> assertFalse(ended(older, RESET, output), "an older worker speaks of the old account"),
                () -> assertTrue(ended(worker(), RESET, output), "a worker started since may hold again"));
    }

    @Test
    @DisplayName("a record the audit log refuses costs the hold nothing, and the repeated end adds no record")
    void aRefusedRecord() {
        var refusal = new IllegalStateException(RuntimeGenerators.words().next());
        var refusing = new UsageLimitHold(_ -> {
            throw refusal;
        }, now::get);
        var worker = worker();

        var reported = refusing.ended(worker, RESET, output, () -> false);

        assertThrows(IllegalStateException.class, () -> refusing.announce(reported),
                "the failure of the sink is passed on");
        var repeated = refusing.ended(worker, RESET, output, () -> false);

        assertAll(
                () -> assertTrue(refusing.holds(role, harness, digest), "the role is held all the same"),
                () -> assertTrue(repeated.atTheLimit(), "the repeated end is the limit's"),
                () -> assertDoesNotThrow(() -> refusing.announce(repeated), "the repeated end begins no hold"));
    }

    @Test
    @DisplayName("a start admitted before the hold is held when it asks again, and the question admits no probe")
    void aStartAdmittedBeforeTheHold() {
        var before = hold.heldMeanwhile(role, harness, digest);

        ended(worker(), RESET, output);
        now.set(RESET);

        assertAll(
                () -> assertFalse(before, "without a hold the start goes on"),
                () -> assertTrue(hold.heldMeanwhile(role, harness, digest), "the hold begun meanwhile counts"),
                () -> assertFalse(hold.heldMeanwhile(role, harness, digest + "-other"),
                        "another configuration is not held"),
                () -> assertFalse(hold.holds(role, harness, digest), "the probe is still to be admitted"));
    }

    @Test
    @DisplayName("the admitted probe that asks again is not held, and a start beside the running probe is")
    void theProbeAsksAgain() {
        ended(worker(), RESET, output);
        now.set(RESET);
        hold.holds(role, harness, digest);
        var admitted = hold.heldMeanwhile(role, harness, digest);

        hold.started(worker());

        assertAll(
                () -> assertFalse(admitted, "the admitted probe itself goes on"),
                () -> assertTrue(hold.heldMeanwhile(role, harness, digest), "a start beside the probe is held"));
    }
}
