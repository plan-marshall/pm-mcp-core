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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.store.FailureEnvelope;
import de.planmarshall.core.store.FailureEnvelope.FailureClass;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * Tests {@link FailureGathering} and {@link TailParser} for the closed {@code build} kinds ({@code compile},
 * {@code test}, {@code quality_gate}, {@code arch_gate}, and {@code unparsed}), message bounds, schema compliance of
 * line numbers, secret redaction, and {@link ExcerptValidator} refusal on untrusted tails.
 */
@EnableGeneratorController
@DisplayName("Failure gathering and tail parser")
class FailureGatheringTest {

    private static String randomPlanId() {
        return "plan-" + CoreGenerators.lowerCaseWords(2, 5).next().replace(' ', '-');
    }

    private static JobId randomJobId() {
        return new JobId("b-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
    }

    private static Instant randomInstant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static FailureGathering.Context context(String planId, JobId jobId, Instant at) {
        var state = "state-" + CoreGenerators.lowerCaseWords(2, 4).next().replace(' ', '-');
        var gate = "gate-" + CoreGenerators.lowerCaseWords(2, 4).next().replace(' ', '-');
        var source = "tool-" + CoreGenerators.lowerCaseWords(1, 3).next().replace(' ', '-');
        return new FailureGathering.Context(planId, jobId, state, gate, source, false, false, at);
    }

    @Test
    @DisplayName("maps build diagnostics across compile, test, quality_gate, and unparsed kinds")
    void gathersDiagnosticKinds() {
        // Contract literals: bound 400+ overflow, line 0 -> null, closed kind names
        var longMultiLine = "line1\nline2 " + "a".repeat(450);
        var compile = new Diagnostic("src/A.java", 0, null, longMultiLine, Category.COMPILATION_ERROR, Severity.ERROR,
                null);
        var test = new Diagnostic("src/ATest.java", Generators.integers(1, 5000).next(), null,
                CoreGenerators.lowerCaseWords(3, 8).next(), Category.TEST_FAILURE, Severity.ERROR, null);
        var lint = new Diagnostic("src/B.js", Generators.integers(1, 5000).next(),
                Generators.integers(1, 80).next(), CoreGenerators.lowerCaseWords(2, 5).next(),
                Category.LINT_ERROR, Severity.WARNING, null);
        var unparsed = new Diagnostic(null, null, null, CoreGenerators.lowerCaseWords(3, 8).next(),
                Category.UNRECOGNIZED, Severity.ERROR, null);
        var build = new ParsedBuild(List.of(compile, test, lint, unparsed), BuildStatus.FAILURE, false, null, false);

        var gathered = FailureGathering.fromBuild(context(randomPlanId(), randomJobId(), randomInstant()),
                build, null, excerpt -> false);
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
        var planId = randomPlanId();
        var jobId = randomJobId();
        var at = randomInstant();
        var ctx = context(planId, jobId, at);
        // Contract literals: secret assignment patterns and closed kind/source ('arch_gate', 'unparsed', 'unknown')
        var arch = new FailureGathering.ArchViolation(
                "mod-" + CoreGenerators.lowerCaseWords(1, 3).next().replace(' ', '-'),
                "src/Illegal.java",
                Generators.integers(1, 5000).next(),
                CoreGenerators.lowerCaseWords(2, 6).next() + " password=secret" + Generators.integers(100, 999).next());
        var archGathered = FailureGathering.fromArchViolations(ctx, List.of(arch));
        var emptyFailedBuild = new ParsedBuild(List.of(), BuildStatus.FAILURE, false, null, false);
        var tailLog = CoreGenerators.lowerCaseWords(2, 5).next() + "\nfatal: token=tok"
                + Generators.integers(10000, 99999).next() + " " + CoreGenerators.lowerCaseWords(2, 4).next() + "\n";

        var unparsedAccepted = FailureGathering.fromBuild(ctx, emptyFailedBuild, tailLog, excerpt -> false);
        var storeOnlyContext = FailureGathering.Context.builder()
                .planId(planId)
                .gatherJobId(null)
                .buildJobId(jobId)
                .gatherStateId("state-" + CoreGenerators.lowerCaseWords(2, 4).next().replace(' ', '-'))
                .source(CoreGenerators.lowerCaseWords(1, 3).next().replace(' ', '-'))
                .recordedAt(at)
                .build();
        var storeOnlyUnparsed = FailureGathering.fromBuild(storeOnlyContext, emptyFailedBuild, tailLog,
                excerpt -> false);
        var unparsedRefused = FailureGathering.fromBuild(ctx, emptyFailedBuild, tailLog, excerpt -> true);
        var directTail = TailParser.parse(planId, jobId, tailLog, excerpt -> false);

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
                () -> assertEquals(UnparsedEvidence.URI_TEMPLATE.formatted(planId, jobId),
                        directTail.excerptUri(), "tail parser populates canonical log resource URI"),
                () -> assertFalse(unparsedAccepted.excerptRefused(), "clean tail excerpt is accepted by validator"),
                () -> assertTrue(unparsedAccepted.excerpt().contains(SecretRedactor.REDACTED),
                        "tail excerpt is redacted before validation"),
                () -> assertNull(storeOnlyUnparsed.envelopes().getFirst().gatherJobId(),
                        "store-only gathering keeps gather_job_id null"),
                () -> assertEquals(UnparsedEvidence.URI_TEMPLATE.formatted(planId, jobId),
                        storeOnlyUnparsed.excerptUri(), "store-only gathering keeps tail log URI"),
                () -> assertTrue(storeOnlyUnparsed.excerpt().contains(SecretRedactor.REDACTED),
                        "store-only gathering retains redacted tail excerpt"),
                () -> assertTrue(unparsedRefused.excerptRefused(), "refused excerpt is marked as refused"),
                () -> assertNull(unparsedRefused.excerpt(), "refused excerpt text is not retained"));
    }
}
