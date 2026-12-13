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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.KeptLandingEnvelope.LateFinding;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The kept landing envelope is written and replaced under the plan lock through the plan's transaction, so the plan's
 * digest sidecar covers it; a late finding is appended by a replace and never deletes the file; an unreadable document
 * is refused.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Kept landing envelope")
class KeptLandingEnvelopeTest {

    @TempDir
    Path base;

    private JournalScope scope;
    private KeptLandingEnvelope kept;

    @BeforeEach
    void createKept() throws Exception {
        var project = CoreGenerators.lowerCaseWords(4, 12).next();
        var planId = "plan-" + CoreGenerators.lowerCaseWords(4, 12).next();
        scope = JournalScope.plan(base, project, planId);
        Files.createDirectories(scope.pathBase());
        AuditSink auditSink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        kept = new KeptLandingEnvelope(scope, new RecordingLockManager(), auditSink,
                Clock.fixed(Instant.parse("2026-12-13T08:00:00Z"), ZoneOffset.UTC));
    }

    private LandingEnvelope envelope() {
        return CoreGenerators.landingEnvelopes(kept.planId()).next();
    }

    /** The file's path derived from the plan layout of the specification, never from the class under test. */
    private Path file() {
        return scope.pathBase().resolve("landing-envelope.json");
    }

    @Test
    @DisplayName("a kept envelope is written and read back unchanged")
    void roundTrip() {
        var envelope = envelope();

        kept.write(envelope);

        assertAll("the round trip",
                () -> assertTrue(Files.exists(file()), "the envelope lies in the plan directory"),
                () -> assertEquals(envelope, kept.read().orElseThrow(), "the envelope reads back unchanged"),
                () -> assertEquals(kept.planId(), scope.scopeId(), "the kept envelope names its plan"));
    }

    @Test
    @DisplayName("a second write replaces the kept envelope")
    void replace() {
        kept.write(envelope());
        var second = envelope();

        kept.write(second);

        assertAll("the replacement",
                () -> assertEquals(second, kept.read().orElseThrow(), "the second envelope is the kept one"),
                () -> assertEquals(1, DigestSidecar.load(scope.sidecarFile()).stores().size(),
                        "the sidecar still records the one store"));
    }

    @Test
    @DisplayName("the plan's digest sidecar covers the kept envelope")
    void digestSidecar() throws Exception {
        kept.write(envelope());

        var digest = DigestSidecar.load(scope.sidecarFile()).digest("landing-envelope.json").orElseThrow();

        assertTrue(digest.matches(Files.readAllBytes(file())), "the sidecar's digest is the file's");
    }

    @Test
    @DisplayName("late findings are appended by a replace, in their order, and neither is deleted")
    void lateFindingsInOrder() {
        kept.write(envelope());
        var first = new LateFinding("F-1", "review", "major", "lesson");
        var second = new LateFinding("F-2", "ci", "blocker", "follow-up");

        kept.appendLateFinding(first);
        kept.appendLateFinding(second);

        var findings = kept.read().orElseThrow().member(LandingEnvelopeCodec.FIELD_LATE_FINDINGS).orElseThrow();

        assertAll("the late findings",
                () -> assertTrue(findings.contains("F-1"), "the first finding stays in the envelope"),
                () -> assertTrue(findings.contains("F-2"), "the second finding is appended"),
                () -> assertTrue(findings.indexOf("F-1") < findings.indexOf("F-2"),
                        "the findings keep the order they were carried out"),
                () -> assertTrue(Files.exists(file()), "no writer deletes the kept envelope"));
    }

    @Test
    @DisplayName("a late finding without a kept envelope is refused and creates no directory")
    void lateFindingWithoutEnvelope() {
        var project = CoreGenerators.lowerCaseWords(4, 12).next();
        var planId = "plan-" + CoreGenerators.lowerCaseWords(4, 12).next();
        var fresh = JournalScope.plan(base.resolve("fresh"), project, planId);
        var freshKept = new KeptLandingEnvelope(fresh, new RecordingLockManager(),
                AuditSinkDoubles.capturing(newCapture(CaptureType.ALL)),
                Clock.fixed(Instant.parse("2026-12-13T08:00:00Z"), ZoneOffset.UTC));

        var refusal = assertThrows(StoreRefusal.class,
                () -> freshKept.appendLateFinding(new LateFinding("F-1", "review", "major", "lesson")),
                "a missing kept envelope is refused");

        assertAll("the refusal",
                () -> assertEquals(StoreRefusal.Outcome.ABSENT, refusal.outcome(), "the refusal is the absent document"),
                () -> assertFalse(Files.exists(fresh.pathBase()), "the refusal creates no plan directory"));
    }

    @Test
    @DisplayName("an unreadable kept envelope is refused")
    void unreadableDocument() throws Exception {
        Files.createDirectories(scope.pathBase());
        Files.writeString(file(), "not the envelope", UTF_8);

        assertThrows(StoreRefusal.class, kept::read, "the unreadable document is refused");
    }
}
