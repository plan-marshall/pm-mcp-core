/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.question;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueTaskRecord.FallbackReason;

/**
 * The resume gate (Model Work § Continuing after a Question, Resume refused): each refusal is decided from the stored
 * facts and the current facts handed in as values, in the closed order of the gate, and an intact suspension passes.
 */
@EnableGeneratorController
@DisplayName("Resume gate")
class ResumeGateTest {

    private static final Instant AT = Instant.parse("2026-12-16T10:00:00Z");

    private static String token() {
        return Generators.letterStrings(4, 20).next();
    }

    private static ResumeGate.Suspended suspended() {
        return ResumeGate.Suspended.builder()
                .sessionId("session-" + token())
                .suspendedAt(AT.minusSeconds(30))
                .resumeUntil(AT.plusSeconds(3600))
                .suspendedDigest("a".repeat(64))
                .suspendedHead("c".repeat(40))
                .harnessVersion("1.5.0")
                .build();
    }

    private static ResumeGate.Current current() {
        return new ResumeGate.Current("a".repeat(64), "1.5.0", "c".repeat(40));
    }

    @Test
    @DisplayName("an intact suspension passes the gate")
    void intactPasses() {
        var refusal = ResumeGate.refuse(suspended(), current(), AT);

        assertTrue(refusal.isEmpty(), "an intact suspension is not refused");
    }

    @Test
    @DisplayName("a missing session id refuses with session_missing before every other check")
    void sessionMissing() {
        var missing = ResumeGate.Suspended.builder()
                .sessionId(null)
                .resumeUntil(AT.minusSeconds(1))
                .suspendedDigest("b".repeat(64))
                .build();

        assertEquals(Optional.of(FallbackReason.SESSION_MISSING), ResumeGate.refuse(missing, current(), AT),
                "a missing session is session_missing before the expiry");
    }

    @Test
    @DisplayName("a suspension past its resume window refuses with resume_expired")
    void resumeExpired() {
        var expired = ResumeGate.Suspended.builder()
                .sessionId("session-" + token())
                .resumeUntil(AT.minusSeconds(1))
                .suspendedDigest("a".repeat(64))
                .suspendedHead("c".repeat(40))
                .harnessVersion("1.5.0")
                .build();

        assertAll(
                () -> assertEquals(Optional.of(FallbackReason.RESUME_EXPIRED),
                        ResumeGate.refuse(expired, current(), AT), "past the window is resume_expired"),
                () -> assertTrue(ResumeGate.refuse(expired, current(), AT.minusSeconds(1)).isEmpty(),
                        "at the window's end the suspension is intact"));
    }

    @Test
    @DisplayName("a changed role configuration digest refuses with configuration_changed")
    void configurationChanged() {
        var changed = new ResumeGate.Current("b".repeat(64), "1.5.0", "c".repeat(40));

        assertEquals(Optional.of(FallbackReason.CONFIGURATION_CHANGED), ResumeGate.refuse(suspended(), changed, AT),
                "a changed digest is configuration_changed");
    }

    @Test
    @DisplayName("a changed enrolled harness version refuses with harness_changed")
    void harnessChanged() {
        var changed = new ResumeGate.Current("a".repeat(64), "2.0.0", "c".repeat(40));

        assertEquals(Optional.of(FallbackReason.HARNESS_CHANGED), ResumeGate.refuse(suspended(), changed, AT),
                "a changed harness version is harness_changed");
    }

    @Test
    @DisplayName("a moved worktree head refuses with worktree_moved")
    void worktreeMoved() {
        var moved = new ResumeGate.Current("a".repeat(64), "1.5.0", "d".repeat(40));

        assertEquals(Optional.of(FallbackReason.WORKTREE_MOVED), ResumeGate.refuse(suspended(), moved, AT),
                "a moved worktree head is worktree_moved");
    }

    @Test
    @DisplayName("a suspension with an unknown comparison fact is refused, never accepted")
    void unknownFacts() {
        var absentLimit = ResumeGate.Suspended.builder()
                .sessionId("session-" + token())
                .resumeUntil(null)
                .build();
        var unknownDigest = ResumeGate.Suspended.builder()
                .sessionId("session-" + token())
                .resumeUntil(AT.plusSeconds(60))
                .suspendedDigest(null)
                .suspendedHead("c".repeat(40))
                .harnessVersion("1.5.0")
                .build();
        var unknownHead = ResumeGate.Suspended.builder()
                .sessionId("session-" + token())
                .resumeUntil(AT.plusSeconds(60))
                .suspendedDigest("a".repeat(64))
                .suspendedHead(null)
                .harnessVersion("1.5.0")
                .build();
        var unknownHarness = ResumeGate.Suspended.builder()
                .sessionId("session-" + token())
                .resumeUntil(AT.plusSeconds(60))
                .suspendedDigest("a".repeat(64))
                .suspendedHead("c".repeat(40))
                .harnessVersion(null)
                .build();

        assertAll(
                () -> assertEquals(Optional.of(FallbackReason.RESUME_EXPIRED),
                        ResumeGate.refuse(absentLimit, current(), AT),
                        "an absent resume limit cannot admit a resume"),
                () -> assertEquals(Optional.of(FallbackReason.CONFIGURATION_CHANGED),
                        ResumeGate.refuse(unknownDigest, current(), AT),
                        "an unknown stored digest is refused"),
                () -> assertEquals(Optional.of(FallbackReason.WORKTREE_MOVED),
                        ResumeGate.refuse(unknownHead, current(), AT),
                        "an unknown stored head is refused"),
                () -> assertEquals(Optional.of(FallbackReason.HARNESS_CHANGED),
                        ResumeGate.refuse(unknownHarness, current(), AT),
                        "an unknown harness version is refused"));
    }

    @Test
    @DisplayName("the gate answers the unacknowledged reason after an admitted resume")
    void unacknowledged() {
        assertEquals(FallbackReason.RESUME_UNACKNOWLEDGED, ResumeGate.unacknowledged(),
                "the unacknowledged reason is the gate's");
    }
}
