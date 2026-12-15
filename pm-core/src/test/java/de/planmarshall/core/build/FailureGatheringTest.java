/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.store.FailureEnvelope;
import de.planmarshall.core.store.FailureEnvelope.FailureClass;
import de.planmarshall.core.store.JobId;

/**
 * Tests {@link FailureGathering} and {@link TailParser} for the closed {@code build} kinds ({@code compile},
 * {@code test}, {@code quality_gate}, {@code arch_gate}, and {@code unparsed}), message bounds, schema compliance of
 * line numbers, secret redaction, and {@link ExcerptValidator} refusal on untrusted tails.
 */
@DisplayName("Failure gathering and tail parser")
class FailureGatheringTest {

    private static final String PLAN = "plan-one";
    private static final JobId JOB = new JobId("b-0123456789abcdef");
    private static final Instant AT = Instant.parse("2026-10-22T10:00:00Z");

    private static FailureGathering.Context context() {
        return new FailureGathering.Context(PLAN, JOB, "build-verify", "verify", "maven", false, false, AT);
    }

    @Test
    @DisplayName("maps build diagnostics across compile, test, quality_gate, and unparsed kinds")
    void gathersDiagnosticKinds() {
        var longMultiLine = "line1\nline2 " + "a".repeat(450);
        var compile = new Diagnostic("src/A.java", 0, null, longMultiLine, Category.COMPILATION_ERROR, Severity.ERROR,
                null);
        var test = new Diagnostic("src/ATest.java", 18, null, "expected <true> but was <false>",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var lint = new Diagnostic("src/B.js", 3, 5, "no-unused-vars", Category.LINT_ERROR, Severity.WARNING, null);
        var unparsed = new Diagnostic(null, null, null, "unrecognized error output", Category.UNRECOGNIZED,
                Severity.ERROR, null);
        var build = new ParsedBuild(List.of(compile, test, lint, unparsed), BuildStatus.FAILURE, false, null, false);

        var gathered = FailureGathering.fromBuild(context(), build, null, excerpt -> false);
        var envelopes = gathered.envelopes();

        assertAll(
                () -> assertEquals(4, envelopes.size(), "each diagnostic becomes one failure envelope"),
                () -> assertEquals(List.of("compile", "test", "quality_gate", "unparsed"),
                        envelopes.stream().map(FailureEnvelope::kind).toList(),
                        "diagnostics map to closed build failure kinds"),
                () -> assertEquals(FailureClass.BUILD, envelopes.getFirst().failureClass(),
                        "every envelope belongs to the build class"),
                () -> assertNull(envelopes.getFirst().line(), "diagnostic line zero normalizes to null for schema"),
                () -> assertFalse(envelopes.getFirst().message().contains("\n"),
                        "envelope message is collapsed to a single line"),
                () -> assertTrue(envelopes.getFirst().message().codePointCount(0,
                        envelopes.getFirst().message().length()) <= FailureEnvelope.MAX_MESSAGE_CODE_POINTS,
                        "envelope message stays within 400 code points"),
                () -> assertEquals(FailureFingerprint.of(compile), envelopes.getFirst().fingerprint(),
                        "compile fingerprint matches FailureFingerprint"),
                () -> assertEquals(FailureFingerprint.of(test), envelopes.get(1).fingerprint(),
                        "test fingerprint matches FailureFingerprint"));
    }

    @Test
    @DisplayName("gathers arch_gate violations and failed_unparsed build tail with ExcerptValidator gating")
    void gathersArchGateAndFailedUnparsedTail() {
        var arch = new FailureGathering.ArchViolation("pm-core", "src/Illegal.java", 12,
                "forbidden dependency password=secret999");
        var archGathered = FailureGathering.fromArchViolations(context(), List.of(arch));
        var emptyFailedBuild = new ParsedBuild(List.of(), BuildStatus.FAILURE, false, null, false);
        var tailLog = "compiling...\nfatal: token=tok12345 build broke\n";

        var unparsedAccepted = FailureGathering.fromBuild(context(), emptyFailedBuild, tailLog, excerpt -> false);
        var storeOnlyContext = FailureGathering.Context.builder()
                .planId(PLAN)
                .gatherJobId(null)
                .buildJobId(JOB)
                .gatherStateId("store-gather")
                .source("maven")
                .recordedAt(AT)
                .build();
        var storeOnlyUnparsed = FailureGathering.fromBuild(storeOnlyContext, emptyFailedBuild, tailLog,
                excerpt -> false);
        var unparsedRefused = FailureGathering.fromBuild(context(), emptyFailedBuild, tailLog, excerpt -> true);
        var directTail = TailParser.parse(PLAN, JOB, tailLog, excerpt -> false);

        assertAll(
                () -> assertEquals("arch_gate", archGathered.getFirst().kind(),
                        "arch violation uses the arch_gate failure kind"),
                () -> assertTrue(archGathered.getFirst().message().contains(SecretRedactor.REDACTED),
                        "arch violation message is secret redacted"),
                () -> assertEquals("unparsed", unparsedAccepted.envelopes().getFirst().kind(),
                        "empty failed build yields an unparsed envelope"),
                () -> assertEquals("unknown", unparsedAccepted.envelopes().getFirst().source(),
                        "tail fallback identifies source as unknown tool"),
                () -> assertEquals(1, unparsedAccepted.envelopes().size(),
                        "failed_unparsed produces one tail failure envelope"),
                () -> assertEquals(UnparsedEvidence.URI_TEMPLATE.formatted(PLAN, JOB),
                        directTail.excerptUri(), "tail parser populates canonical log resource URI"),
                () -> assertFalse(unparsedAccepted.excerptRefused(), "clean tail excerpt is accepted by validator"),
                () -> assertTrue(unparsedAccepted.excerpt().contains(SecretRedactor.REDACTED),
                        "tail excerpt is redacted before validation"),
                () -> assertNull(storeOnlyUnparsed.envelopes().getFirst().gatherJobId(),
                        "store-only gathering keeps gather_job_id null"),
                () -> assertEquals(UnparsedEvidence.URI_TEMPLATE.formatted(PLAN, JOB),
                        storeOnlyUnparsed.excerptUri(), "store-only gathering keeps tail log URI"),
                () -> assertTrue(storeOnlyUnparsed.excerpt().contains(SecretRedactor.REDACTED),
                        "store-only gathering retains redacted tail excerpt"),
                () -> assertTrue(unparsedRefused.excerptRefused(), "refused excerpt is marked as refused"),
                () -> assertNull(unparsedRefused.excerpt(), "refused excerpt text is not retained"));
    }
}
