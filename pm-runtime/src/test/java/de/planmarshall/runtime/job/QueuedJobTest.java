/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/** The hand-over of a queued job (PM-EXEC-4): the first cancel that was accepted is the one the running job gets. */
@EnableGeneratorController
@DisplayName("A queued job")
class QueuedJobTest {

    @TempDir
    Path base;

    private QueuedJob job;

    @BeforeEach
    void create() {
        job = QueuedJob.ofDrain(1, queued(), JobRecordStore.ofMachine(base));
        job.claimAdmission();
    }

    private static JobRecord queued() {
        return JobRecord.builder().jobId(new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next()))
                .execution(JobRecord.Execution.PROCESS).scope(new Scope(Scope.Type.WORKSPACE, null))
                .budgetKey("maven:verify").budgetSeconds(300)
                .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .status(Status.QUEUED).confinement(JobRecord.Confinement.UNAVAILABLE)
                .egress(JobRecord.Egress.UNENFORCED).clampedValues(List.of())
                .createdAt(Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next())).build();
    }

    @Test
    @DisplayName("a cancel that comes while another one is handed over waits, and then finds that the job has left")
    void firstCancelIsHandedOver() {
        var first = job.defer(CancelCause.ENGINE_CANCEL);
        var handedOver = new CopyOnWriteArrayList<CancelCause>();
        var asked = new CountDownLatch(1);
        var second = new ArrayList<CompletableFuture<List<CancelCause>>>();

        var cancelled = job.handOver(cause -> {
            second.add(CompletableFuture.supplyAsync(() -> {
                asked.countDown();
                return !job.defer(CancelCause.DRAIN) && job.hasLeft() ? List.copyOf(handedOver) : List.of();
            }));
            awaitQuietly(asked);
            handedOver.add(cause);
        });

        assertAll(
                () -> assertTrue(first, "the first cancel is accepted"),
                () -> assertTrue(cancelled, "the hand-over tells of the cancel"),
                () -> assertEquals(List.of(CancelCause.ENGINE_CANCEL), handedOver, "the first cause is handed over"),
                () -> assertEquals(List.of(CancelCause.ENGINE_CANCEL), second.getFirst().get(20, TimeUnit.SECONDS),
                        "the second one is sent on behind the first"));
    }

    @Test
    @DisplayName("an admission that ends without a start settles by the cancel it kept, also when that fails at first")
    void cancelIsKeptAfterTheAdmission() {
        job.defer(CancelCause.ENGINE_CANCEL);

        var kept = job.endAdmission();
        var meanwhile = job.claimSettlement(CancelCause.DRAIN);
        job.giveBack();
        var later = job.claimSettlement(CancelCause.DRAIN);

        assertAll(
                () -> assertEquals(Optional.of(CancelCause.ENGINE_CANCEL), kept, "the kept cancel is settled at once"),
                () -> assertEquals(Optional.empty(), meanwhile, "no other cancel settles the job meanwhile"),
                () -> assertEquals(Optional.of(CancelCause.ENGINE_CANCEL), later, "the first cause stays the cause"));
    }

    @Test
    @DisplayName("matched control: without a cancel the job waits again, and the next one settles it by its cause")
    void waitsAgain() {
        var kept = job.endAdmission();
        var next = job.claimSettlement(CancelCause.DRAIN);

        assertAll(
                () -> assertEquals(Optional.empty(), kept, "there is nothing to settle by"),
                () -> assertEquals(Optional.of(CancelCause.DRAIN), next, "the next cancel decides the fate"));
    }

    @Test
    @DisplayName("matched control: without a cancel nothing is handed over, and the job has left")
    void nothingToHandOver() {
        var before = job.hasLeft();
        var handedOver = new ArrayList<CancelCause>();

        var cancelled = job.handOver(handedOver::add);

        assertAll(
                () -> assertFalse(before, "a job that is being admitted has not left"),
                () -> assertFalse(cancelled, "no cancel came during the admission"),
                () -> assertTrue(handedOver.isEmpty(), "the running job is not cancelled"),
                () -> assertTrue(job.hasLeft(), "a later cancel goes to the running job"));
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(20, TimeUnit.SECONDS);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }
}
