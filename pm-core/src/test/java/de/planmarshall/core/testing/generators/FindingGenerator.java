/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import java.time.Instant;
import java.util.List;

import de.planmarshall.core.findings.Disposition;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.Finding.Reading;
import de.planmarshall.core.findings.FindingPhase;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.FindingType;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ResolveState;
import de.planmarshall.core.findings.ScopeClass;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.SuppressReason;
import de.planmarshall.core.findings.TransmitOutcome;

/**
 * Generates a valid {@link Finding} of source {@code security_audit} with every member set, so a round-trip test
 * covers each member of the ledger record.
 *
 * @since 0.1
 */
public final class FindingGenerator implements TypedGenerator<Finding> {

    @Override
    public Finding next() {
        var createdAt = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var updatedAt = createdAt.plusSeconds(Generators.integers(1, 600).next());
        var sha = "%040x".formatted(Generators.longs().next());
        var otherSha = "%040x".formatted(Generators.longs().next());
        var findingId = "F-" + Generators.integers(1, 999_999).next();
        var filePath = "src/" + Generators.letterStrings(3, 12).next() + ".java";
        var line = Generators.integers(1, 500).next();
        var queueTaskId = "qt-%016x".formatted(Generators.longs().next());
        var batchId = "BT-" + Generators.integers(1, 99_999).next();
        var botKind = "b" + CoreGenerators.lowerCaseWords(2, 6).next();
        var author = "a" + CoreGenerators.lowerCaseWords(2, 6).next();
        var summary = Generators.letterStrings(5, 40).next();
        var spanReason = Generators.letterStrings(5, 20).next();
        var spanStart = Generators.integers(0, 10).next();
        var spanEnd = Generators.integers(spanStart, 10).next();
        var evidenceRef = filePath + ":" + line;
        return Finding.builder()
                .formatVersion(Finding.FORMAT_VERSION)
                .findingId(findingId)
                .source(FindingSourceKind.SECURITY_AUDIT)
                .findingType(FindingType.SECURITY_GUARD_REMOVED)
                .phase(FindingPhase.PHASE_5_EXECUTE)
                .queueTaskId(queueTaskId)
                .batchId(batchId)
                .screen(new Finding.Screen(Finding.Screen.Verdict.SUSPICIOUS, true,
                        List.of(new Finding.Screen.Span(spanStart, spanEnd, spanReason))))
                .requirementRefs(List.of("PM-IMPL-" + Generators.integers(1, 99).next()))
                .severity(Severity.MAJOR)
                .submittedSeverity(Severity.BLOCKER)
                .security(new Finding.Security(new Finding.Security.Ingress(filePath, line),
                        Finding.Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                        Finding.Security.PrivilegesRequired.NONE, Finding.Security.EvidenceLevel.TEST_REPRODUCED,
                        filePath + ":" + Generators.letterStrings(3, 12).next(),
                        "cap-" + Generators.letterStrings(3, 8).next()))
                .blocking(true)
                .status(FindingStatus.RESOLVED)
                .ruleId("rule-" + Generators.letterStrings(3, 8).next())
                .domain(Generators.letterStrings(3, 8).next())
                .disposition(Disposition.SUPPRESS)
                .suppressReason(SuppressReason.CLAIM_REFUTED)
                .introducedBy(new Finding.IntroducedBy(RemediationClass.REVIEW_FINDINGS,
                        Generators.integers(1, 5).next(), sha))
                .resolution(Resolution.REJECTED)
                .scopeClass(ScopeClass.IN_FOOTPRINT)
                .carriedTo(new Finding.CarriedTo(Finding.CarriedTo.Target.LESSON,
                        Generators.letterStrings(3, 12).next(), createdAt))
                .filePath(filePath)
                .line(line)
                .summary(summary)
                .body(Generators.letterStrings(5, 60).next())
                .author(author)
                .botKind(botKind)
                .raisedAtHead(sha)
                .reading(Reading.SECOND)
                .reviewedCommitSha(otherSha)
                .editMarker(createdAt.plusSeconds(1))
                .evidence(new Finding.Evidence(Finding.Evidence.EvidenceClass.NONE, evidenceRef, true))
                .providerRef(new Finding.ProviderRef(Generators.integers(1, 9999).next(),
                        Generators.letterStrings(3, 12).next(), Generators.letterStrings(3, 12).next(),
                        Finding.ProviderRef.CommentKind.REVIEW_THREAD, null))
                .dispositionRationale(Generators.letterStrings(5, 30).next())
                .transmitOutcome(TransmitOutcome.PENDING)
                .transmitDisposition("SUPPRESS")
                .respondedAt(createdAt.plusSeconds(2))
                .resolveState(ResolveState.RESOLVED)
                .createdAt(createdAt)
                .updatedAt(updatedAt)
                .build();
    }

    @Override
    public Class<Finding> getType() {
        return Finding.class;
    }
}
