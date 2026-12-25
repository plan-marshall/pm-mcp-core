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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Disposition;
import de.planmarshall.core.store.EpicQueueRow.FollowUp;
import de.planmarshall.core.store.EpicQueueRow.Held;
import de.planmarshall.core.store.EpicQueueRow.Intake;
import de.planmarshall.core.store.EpicQueueRow.Partition;
import de.planmarshall.core.store.EpicQueueRow.Status;

/**
 * The queue row holds every member of the schema file in its bounds, its status vocabulary is the closed plan
 * vocabulary of the specification with its partition and the one derived fact, and a consumer changes a group of
 * members through the row's copy method.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic queue row")
class EpicQueueRowTest {

    private static final Instant AT = Instant.parse("2026-12-11T09:00:00Z");

    /** The closed plan vocabulary of the specification (Model Work § Git-Distributed Epic Ledger). */
    private static final Set<String> STATUSES = Set.of("staged", "running", "pausing", "paused", "handed_back",
            "parked", "merged", "completed", "returned", "cancelled", "abandoned", "superseded", "split", "retired",
            "transferred", "resolved");

    private static String planId() {
        return "plan-" + Generators.integers(1_000, 999_999).next();
    }

    private static EpicQueueRow row() {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId())
                .ordinal("PLAN-%03d".formatted(Generators.integers(1, 999).next()))
                .position(Generators.integers(0, 1_000).next())
                .workstreamId("ws-" + Generators.integers(1, 99).next())
                .status(Generators.enumValues(Status.class).next())
                .held(null)
                .prerequisites(List.of())
                .declaredSurface(new DeclaredSurface(List.of("pm-core/src/main"), List.of("pm-core")))
                .specSection("queue-row")
                .doneWhen("x".repeat(10 + Generators.integers(0, 200).next()))
                .intake(null)
                .followUp(null)
                .disposition(null)
                .stagedAt(Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next()))
                .startedAt(null)
                .updatedAt(Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next()))
                .build();
    }

    private static EpicQueueRow.EpicQueueRowBuilder copyOf(EpicQueueRow row) {
        return EpicQueueRow.builder()
                .formatVersion(row.formatVersion())
                .planId(row.planId())
                .ordinal(row.ordinal())
                .position(row.position())
                .workstreamId(row.workstreamId())
                .status(row.status())
                .held(row.held())
                .prerequisites(row.prerequisites())
                .declaredSurface(row.declaredSurface())
                .specSection(row.specSection())
                .doneWhen(row.doneWhen())
                .intake(row.intake())
                .followUp(row.followUp())
                .disposition(row.disposition())
                .stagedAt(row.stagedAt())
                .startedAt(row.startedAt())
                .updatedAt(row.updatedAt());
    }

    @Test
    @DisplayName("a row of the file's bounds and every optional member is accepted")
    void acceptsARowOfTheFilesBounds() {
        var row = copyOf(row())
                .ordinal("x".repeat(69))
                .doneWhen("x".repeat(300))
                .held(new Held("role_unavailable", AT))
                .prerequisites(List.of(planId()))
                .intake(new Intake("epic-a", planId(), "the epic's queue", "msg-0001"))
                .followUp(new FollowUp(planId(), "FU-1", FollowUp.Kind.SPLIT, "refs/heads/feature/x"))
                .disposition(new Disposition(Disposition.Kind.TRANSFERRED, "msg-0002", AT))
                .build();

        assertAll("a row of the file's bounds",
                () -> assertEquals(EpicQueueRow.ORDINAL_MAX_LENGTH, row.ordinal().length(),
                        "the ordinal is at its ceiling"),
                () -> assertEquals(300, row.doneWhen().length(), "the done_when is at its ceiling"),
                () -> assertEquals(FollowUp.Kind.SPLIT, row.followUp().kind(), "the follow-up kind is kept"),
                () -> assertEquals(Disposition.Kind.TRANSFERRED, row.disposition().kind(),
                        "the disposition kind is kept"));
    }

    @Test
    @DisplayName("the status wire names are the specification's closed vocabulary")
    void statusWireNamesAreTheClosedVocabulary() {
        var wireNames = Arrays.stream(Status.values()).map(Status::wireName)
                .collect(Collectors.toUnmodifiableSet());

        assertEquals(STATUSES, wireNames, "the statuses are the specification's sixteen");
    }

    @Test
    @DisplayName("the status partition is live, terminal.shipped and terminal.closed_unshipped")
    void statusPartitionIsTheSpecifications() {
        var live = statuses(Partition.LIVE);
        var shipped = statuses(Partition.TERMINAL_SHIPPED);
        var closed = statuses(Partition.TERMINAL_CLOSED_UNSHIPPED);

        assertAll("the status partition",
                () -> assertEquals(Set.of("staged", "running", "pausing", "paused", "handed_back", "parked"), live,
                        "the live partition is the specification's"),
                () -> assertEquals(Set.of("merged", "completed"), shipped, "the shipped partition is the two"),
                () -> assertEquals(Set.of("returned", "cancelled", "abandoned", "superseded", "split", "retired",
                        "transferred", "resolved"), closed, "the closed-unshipped partition is the eight"),
                () -> assertEquals("terminal.closed_unshipped",
                        Partition.TERMINAL_CLOSED_UNSHIPPED.wireName(), "the partition's wire name is the schema's"));
    }

    private static Set<String> statuses(Partition partition) {
        return Arrays.stream(Status.values()).filter(status -> status.partition() == partition)
                .map(Status::wireName).collect(Collectors.toUnmodifiableSet());
    }

    @ParameterizedTest
    @EnumSource(Status.class)
    @DisplayName("running, pausing and paused count toward the parallelization scope")
    void countsTowardTheScopeOnlyForTheThree(Status status) {
        var expected = status == Status.RUNNING || status == Status.PAUSING || status == Status.PAUSED;

        assertEquals(expected, status.countsTowardParallelizationScope(),
                "only running, pausing and paused count toward the scope");
    }

    @Test
    @DisplayName("the format version is the file's constant")
    void formatVersionIsTheConstant() {
        var refusal = assertThrows(IllegalArgumentException.class,
                () -> copyOf(row()).formatVersion(2).build(), "another format version is refused");

        assertTrue(refusal.getMessage().contains("format_version"), "the refusal names the format version");
    }

    @Test
    @DisplayName("a member out of its pattern is refused with the member named")
    void patternsAreRefused() {
        var row = row();
        assertAll("the patterns",
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).planId("Plan 1").build(), "a plan id out of its grammar")
                        .getMessage().contains("plan_id"), "the refusal names the plan_id"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).workstreamId("Workstream 1").build(),
                        "a workstream id out of its grammar")
                        .getMessage().contains("workstream_id"), "the refusal names the workstream_id"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).specSection("Not An Anchor").build(), "a spec section out of grammar")
                        .getMessage().contains("spec_section"), "the refusal names the spec_section"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> new Held("Role-Unavailable", AT), "a hold reason out of its grammar")
                        .getMessage().contains("reason"), "the refusal names the hold reason"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).prerequisites(List.of("Plan 1")).build(),
                        "a prerequisite out of its grammar")
                        .getMessage().contains("prerequisites"), "the refusal names the prerequisites"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> new Intake("Epic A", row.planId(), "x", "msg-0001"),
                        "a source epic out of its grammar")
                        .getMessage().contains("source_epic"), "the refusal names the source_epic"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> new Intake("epic-a", row.planId(), "x", "message"),
                        "a message id out of its grammar")
                        .getMessage().contains("message_id"), "the refusal names the message_id"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> new FollowUp(row.planId(), "FU-x", FollowUp.Kind.DEFERRED, null),
                        "a follow-up id out of its grammar")
                        .getMessage().contains("follow_up_id"), "the refusal names the follow_up_id"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> new Disposition(Disposition.Kind.LEFT_ALONE, "1", AT),
                        "a disposition message id out of its grammar")
                        .getMessage().contains("message_id"), "the refusal names the message_id"));
    }

    @Test
    @DisplayName("a length or numeric bound of the file is enforced in both directions")
    void boundsAreEnforced() {
        var row = row();
        assertAll("the bounds",
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).position(-1).build(), "a position below its floor")
                        .getMessage().contains("position"), "the refusal names the position floor"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).ordinal("").build(), "an ordinal below its floor")
                        .getMessage().contains("ordinal"), "the refusal names the ordinal floor"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).ordinal("x".repeat(70)).build(), "an ordinal above its ceiling")
                        .getMessage().contains("ordinal"), "the refusal names the ordinal ceiling"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).doneWhen("x".repeat(9)).build(), "a done_when below its floor")
                        .getMessage().contains("done_when"), "the refusal names the done_when floor"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> copyOf(row).doneWhen("x".repeat(301)).build(),
                        "a done_when above its ceiling")
                        .getMessage().contains("done_when"), "the refusal names the done_when ceiling"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> new DeclaredSurface(List.of(""), List.of("pm-core")),
                        "an empty declared path")
                        .getMessage().contains("paths"), "the refusal names the declared paths"),
                () -> assertTrue(assertThrows(IllegalArgumentException.class,
                        () -> new DeclaredSurface(List.of("pm-core"), List.of("")),
                        "an empty declared module")
                        .getMessage().contains("modules"), "the refusal names the declared modules"));
    }

    @Test
    @DisplayName("a duplicate prerequisite is refused and the list is kept unique")
    void duplicatePrerequisitesAreRefused() {
        var prerequisite = planId();

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> copyOf(row()).prerequisites(List.of(prerequisite, prerequisite)).build(),
                "a prerequisite twice is refused");

        assertTrue(refusal.getMessage().contains("prerequisites"), "the refusal names the prerequisites");
    }

    @Test
    @DisplayName("a copy method changes its group and leaves every other member as it was")
    void copyMethodsChangeTheirGroup() {
        var row = row();
        var status = row.status() == Status.STAGED ? Status.RUNNING : Status.STAGED;
        var held = new Held("row_unknown", AT);
        var surface = new DeclaredSurface(List.of("pm-core/src/test"), List.of("pm-core"));
        var disposition = new Disposition(Disposition.Kind.LEFT_ALONE, "msg-0003", AT);

        assertAll("the copy methods",
                () -> assertEquals(status, row.withStatus(status, AT).status(), "the status is the new one"),
                () -> assertEquals(row.planId(), row.withStatus(status, AT).planId(), "the identity is unchanged"),
                () -> assertEquals(held, row.withHeld(held, AT).held(), "the hold is the new one"),
                () -> assertNull(row.withHeld(held, AT).withHeld(null, AT).held(), "a null hold clears it"),
                () -> assertEquals(surface, row.withStaging(List.of(), surface, AT).declaredSurface(),
                        "the staging surface is the new one"),
                () -> assertEquals(42, row.withPosition(42, AT).position(), "the position is the new one"),
                () -> assertEquals(disposition, row.disposed(disposition, AT).disposition(),
                        "the disposition is the new one"),
                () -> assertEquals(AT, row.withPosition(42, AT).updatedAt(), "the write's instant is kept"),
                () -> assertNotEquals(row, row.withStatus(status, AT), "the copy is a new row"));
    }
}
