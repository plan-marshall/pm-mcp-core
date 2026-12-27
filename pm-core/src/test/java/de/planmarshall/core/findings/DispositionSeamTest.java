/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.findings.DispositionSeam.Accepted;
import de.planmarshall.core.findings.DispositionSeam.FindingLookup;
import de.planmarshall.core.findings.DispositionSeam.GeneratedCodeLookup;
import de.planmarshall.core.findings.DispositionSeam.JobExecution;
import de.planmarshall.core.findings.DispositionSeam.JobRecordLookup;
import de.planmarshall.core.findings.DispositionSeam.Outcome;
import de.planmarshall.core.findings.DispositionSeam.Ports;
import de.planmarshall.core.findings.DispositionSeam.Refused;
import de.planmarshall.core.findings.DispositionSeam.RuleExceptionLookup;
import de.planmarshall.core.findings.DispositionSeam.StandingDecisionLookup;
import de.planmarshall.core.findings.DispositionSeam.Submission;
import de.planmarshall.core.findings.Finding.Evidence;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The disposition write seam (Store Schemas § Server-Written Resolution, § Closed Suppression Reason, § A {@code FIX}
 * Reply Follows the Fix): the contradiction refusal and matched control, the derived resolutions,
 * the {@code FIX} transmission gate and the owed ports over EasyMock doubles.
 */
@EnableGeneratorController
@DisplayName("Disposition seam")
class DispositionSeamTest {

    private static Finding stored(@Nullable Disposition disposition, @Nullable SuppressReason reason,
            @Nullable Evidence evidence, Resolution resolution, ScopeClass scopeClass) {
        return CoreGenerators.findings().next().toBuilder()
                .source(FindingSourceKind.QGATE)
                .phase(FindingPhase.PHASE_5_EXECUTE)
                .findingType(null)
                .security(null)
                .submittedSeverity(null)
                .disposition(disposition)
                .suppressReason(reason)
                .evidence(evidence)
                .resolution(resolution)
                .scopeClass(scopeClass)
                .build();
    }

    private static Finding fresh() {
        return stored(null, null, null, Resolution.PENDING, ScopeClass.IN_FOOTPRINT);
    }

    private static String reply() {
        return CoreGenerators.lowerCaseWords(2, 6).next();
    }

    private static Submission submission(Disposition disposition, @Nullable SuppressReason reason,
            @Nullable String evidenceRef, @Nullable String replyText) {
        return Submission.builder().disposition(disposition).suppressReason(reason).evidenceRef(evidenceRef)
                .replyText(replyText).build();
    }

    private static Ports ports(JobRecordLookup jobs, FindingLookup findings, RuleExceptionLookup rules,
            GeneratedCodeLookup generated, StandingDecisionLookup standing) {
        return Ports.builder().jobRecords(jobs).findings(findings).ruleExceptions(rules).generatedCode(generated)
                .standingDecisions(standing).build();
    }

    private static Ports unreplayedPorts() {
        return ports(createMock(JobRecordLookup.class), createMock(FindingLookup.class),
                createMock(RuleExceptionLookup.class), createMock(GeneratedCodeLookup.class),
                createMock(StandingDecisionLookup.class));
    }

    private static void replayAll(Ports ports) {
        replay(ports.jobRecords(), ports.findings(), ports.ruleExceptions(), ports.generatedCode(),
                ports.standingDecisions());
    }

    private static void verifyAll(Ports ports) {
        verify(ports.jobRecords(), ports.findings(), ports.ruleExceptions(), ports.generatedCode(),
                ports.standingDecisions());
    }

    @Test
    @DisplayName("a contradicting disposition is refused naming the finding and its control is written")
    void contradictingDispositionIsRefused() {
        var finding = stored(Disposition.ACCEPT, null, null, Resolution.ACCEPTED, ScopeClass.OUT_OF_FOOTPRINT);
        var ports = unreplayedPorts();
        replayAll(ports);

        var refused = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.TOOL_LIMITATION, null, reply()), ports),
                "a disposition contradicting the record is refused");
        var control = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.ACCEPT, null, null, reply()), ports),
                "the consistent disposition is accepted");

        assertAll(
                () -> assertEquals(DispositionSeam.INVALID_LINK_ARGS, refused.code(),
                        "the refusal is invalid_link_args"),
                () -> assertTrue(refused.detail().contains(finding.findingId()), "the refusal names the finding"),
                () -> assertTrue(refused.detail().contains("contradicts"), "the refusal names the contradiction"),
                () -> assertEquals(Resolution.TAKEN_INTO_ACCOUNT, control.resolution(),
                        "an accept of out-of-footprint code is taken into account"),
                () -> assertTrue(control.replyTransmittable(), "an accept reply is transmittable"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("a security_guard_removed finding accepts only FIX")
    void securityGuardRemovedFindingAcceptsOnlyFix() {
        var guard = CoreGenerators.findings().next().toBuilder()
                .source(FindingSourceKind.SELF_REVIEW)
                .findingType(FindingType.SECURITY_GUARD_REMOVED)
                .security(null)
                .submittedSeverity(null)
                .disposition(null)
                .suppressReason(null)
                .resolution(Resolution.PENDING)
                .evidence(null)
                .build();
        var fixed = guard.toBuilder().resolution(Resolution.FIXED).build();
        var otherType = fresh().toBuilder().findingType(null).build();
        var ports = unreplayedPorts();
        replayAll(ports);

        var accept = assertInstanceOf(Refused.class, DispositionSeam.evaluate(guard,
                        submission(Disposition.ACCEPT, null, null, reply()), ports),
                "ACCEPT of a security_guard_removed finding is refused");
        var suppress = assertInstanceOf(Refused.class, DispositionSeam.evaluate(guard,
                        submission(Disposition.SUPPRESS, SuppressReason.TOOL_LIMITATION, null, reply()), ports),
                "SUPPRESS of a security_guard_removed finding is refused");
        var fix = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(fixed,
                        submission(Disposition.FIX, null, null, reply()), ports),
                "FIX resolves a fixed security_guard_removed finding");
        var pendingFix = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(guard,
                        submission(Disposition.FIX, null, null, reply()), ports),
                "FIX of a pending guard is accepted as pending");
        var otherControl = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(otherType,
                        submission(Disposition.ACCEPT, null, null, reply()), ports),
                "a finding of another type keeps its dispositions");

        assertAll(
                () -> assertEquals(DispositionSeam.INVALID_LINK_ARGS, accept.code(),
                        "the refusal is invalid_link_args"),
                () -> assertTrue(accept.detail().contains(guard.findingId()),
                        "the refusal names the finding"),
                () -> assertTrue(accept.detail().contains("security_guard_removed"),
                        "the refusal names the finding type"),
                () -> assertTrue(accept.detail().contains("only FIX"), "the refusal names the only disposition"),
                () -> assertTrue(suppress.detail().contains(guard.findingId()),
                        "the SUPPRESS refusal names the finding"),
                () -> assertEquals(Resolution.FIXED, fix.resolution(), "FIX resolves the guard finding fixed"),
                () -> assertTrue(fix.replyTransmittable(), "the FIX reply of a fixed guard is transmittable"),
                () -> assertEquals(Resolution.PENDING, pendingFix.resolution(),
                        "a pending guard stays pending under FIX"),
                () -> assertFalse(pendingFix.replyTransmittable(),
                        "a pending guard's FIX reply transmits nothing"),
                () -> assertEquals(Resolution.ACCEPTED, otherControl.resolution(),
                        "the control of another type keeps its acceptance"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("a security finding accepts only FIX")
    void securityFindingAcceptsOnlyFix() {
        var finding = CoreGenerators.findings().next().toBuilder()
                .disposition(null)
                .suppressReason(null)
                .resolution(Resolution.PENDING)
                .evidence(null)
                .build();
        var ports = unreplayedPorts();
        replayAll(ports);

        var accept = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.ACCEPT, null, null, reply()), ports),
                "ACCEPT of a security finding is refused");
        var suppress = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.TOOL_LIMITATION, null, reply()), ports),
                "SUPPRESS of a security finding is refused");
        var fix = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.FIX, null, null, reply()), ports),
                "FIX of a security finding is accepted");

        assertAll(
                () -> assertTrue(accept.detail().contains(finding.findingId()),
                        "the ACCEPT refusal names the finding"),
                () -> assertTrue(accept.detail().contains("security"), "the ACCEPT refusal names the cause"),
                () -> assertTrue(suppress.detail().contains(finding.findingId()),
                        "the SUPPRESS refusal names the finding"),
                () -> assertTrue(suppress.detail().contains("only FIX"),
                        "the SUPPRESS refusal names the cause"),
                () -> assertEquals(Resolution.PENDING, fix.resolution(),
                        "a pending security finding stays pending"),
                () -> assertFalse(fix.replyTransmittable(),
                        "the FIX reply transmits nothing before fixed"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("claim_refuted with a resolvable job id resolves rejected")
    void claimRefutedWithJobResolvesRejected() {
        var finding = fresh();
        var jobId = "b-0123456789abcdef";
        var ports = unreplayedPorts();
        expect(ports.jobRecords().resolveJob(jobId, finding.raisedAtHead()))
                .andReturn(Optional.of(new JobExecution(finding.createdAt().plusSeconds(30), reply())));
        replayAll(ports);

        var accepted = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, jobId, reply()), ports),
                "the refuted claim is accepted");

        assertAll(
                () -> assertEquals(Resolution.REJECTED, accepted.resolution(), "the resolution is rejected"),
                () -> assertTrue(accepted.replyTransmittable(), "a suppression reply is transmittable"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("claim_refuted with a file:line reference resolves suppressed")
    void claimRefutedWithFileLineResolvesSuppressed() {
        var finding = fresh();
        var ports = unreplayedPorts();
        replayAll(ports);

        var accepted = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(finding,
                submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, "src/App.java:12", reply()),
                ports), "the file:line reference is accepted");

        assertAll(
                () -> assertEquals(Resolution.SUPPRESSED, accepted.resolution(), "the resolution is suppressed"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("claim_refuted with an unresolvable job id or a malformed reference is refused")
    void claimRefutedJobMustResolveAndReferenceMustParse() {
        var finding = fresh();
        var missingId = "p-0123456789abcdef";
        var ports = unreplayedPorts();
        expect(ports.jobRecords().resolveJob(missingId, finding.raisedAtHead())).andReturn(Optional.empty());
        replayAll(ports);

        var missing = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, missingId, reply()), ports),
                "an unresolvable job is refused");
        var malformed = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, "not-a-job", reply()), ports),
                "a malformed reference is refused");
        var url = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED,
                                "https://example.org/job/1", reply()), ports),
                "a URL reference resolves suppressed");

        assertAll(
                () -> assertTrue(missing.detail().contains(finding.findingId()), "the refusal names the finding"),
                () -> assertTrue(missing.detail().contains("does not resolve"), "the refusal names the job"),
                () -> assertTrue(malformed.detail().contains(finding.findingId()), "the refusal names the finding"),
                () -> assertTrue(malformed.detail().contains("neither a job id"), "the refusal names the cause"),
                () -> assertEquals(Resolution.SUPPRESSED, url.resolution(), "a URL resolves suppressed"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("a FIX reply transmits nothing before the finding resolves fixed")
    void fixReplyTransmitsNothingBeforeFixed() {
        var pending = fresh();
        var fixed = pending.toBuilder().resolution(Resolution.FIXED).build();
        var ports = unreplayedPorts();
        replayAll(ports);

        var before = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(pending,
                        submission(Disposition.FIX, null, null, reply()), ports),
                "the FIX is accepted while pending");
        var after = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(fixed,
                        submission(Disposition.FIX, null, null, reply()), ports),
                "the FIX is accepted once fixed");

        assertAll(
                () -> assertEquals(Resolution.PENDING, before.resolution(), "the pending finding stays pending"),
                () -> assertFalse(before.replyTransmittable(), "the FIX reply transmits nothing before fixed"),
                () -> assertEquals(Resolution.FIXED, after.resolution(), "the fixed finding resolves fixed"),
                () -> assertTrue(after.replyTransmittable(), "the FIX reply transmits once fixed"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("a SUPPRESS without a reason is refused naming the finding")
    void suppressWithoutReasonIsRefused() {
        var finding = fresh();
        var ports = unreplayedPorts();
        replayAll(ports);

        var refused = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, null, null, reply()), ports),
                "a SUPPRESS without a reason is refused");

        assertAll(
                () -> assertEquals(DispositionSeam.INVALID_LINK_ARGS, refused.code(),
                        "the refusal is invalid_link_args"),
                () -> assertTrue(refused.detail().contains(finding.findingId()), "the refusal names the finding"),
                () -> assertTrue(refused.detail().contains("suppress_reason"), "the refusal names the reason"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("duplicate accepts a named finding at the same place that is no duplicate")
    void duplicateRequiresSamePlaceAndNotDuplicate() {
        var finding = fresh();
        var named = finding.toBuilder().findingId("F-2").resolution(Resolution.SUPPRESSED).build();
        var ports = unreplayedPorts();
        expect(ports.findings().current("F-2")).andReturn(Optional.of(named));
        expect(ports.findings().current("F-3")).andReturn(Optional.empty());
        var elsewhere = named.toBuilder().findingId("F-4").filePath("src/Other.java").build();
        expect(ports.findings().current("F-4")).andReturn(Optional.of(elsewhere));
        var duplicate = named.toBuilder().findingId("F-5").disposition(Disposition.SUPPRESS)
                .suppressReason(SuppressReason.DUPLICATE).build();
        expect(ports.findings().current("F-5")).andReturn(Optional.of(duplicate));
        replayAll(ports);

        var accepted = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.DUPLICATE, "F-2", reply()), ports),
                "the duplicate at the same place is accepted");
        var missing = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.DUPLICATE, "F-3", reply()), ports),
                "a missing named finding is refused");
        var moved = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.DUPLICATE, "F-4", reply()), ports),
                "a named finding elsewhere is refused");
        var itself = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.DUPLICATE, "F-5", reply()), ports),
                "a named duplicate is refused");

        assertAll(
                () -> assertEquals(Resolution.SUPPRESSED, accepted.resolution(), "the duplicate resolves suppressed"),
                () -> assertTrue(missing.detail().contains(finding.findingId()), "the refusal names the finding"),
                () -> assertTrue(moved.detail().contains("does not share"),
                        "the refusal names the place mismatch"),
                () -> assertTrue(itself.detail().contains("itself a duplicate"),
                        "the refusal names the duplicate chain"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("rule_exception and generated_code resolve through their ports")
    void externalEvidenceRulesUsePorts() {
        var finding = fresh();
        var ports = unreplayedPorts();
        expect(ports.ruleExceptions().permits(finding, "skills/java.md#rule")).andReturn(true).andReturn(false);
        expect(ports.generatedCode().isGenerated(finding.raisedAtHead(), finding.filePath()))
                .andReturn(true).andReturn(false);
        replayAll(ports);

        var ruleAccepted = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(finding,
                submission(Disposition.SUPPRESS, SuppressReason.RULE_EXCEPTION, "skills/java.md#rule", reply()),
                ports), "a permitted rule exception is accepted");
        var ruleRefused = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                submission(Disposition.SUPPRESS, SuppressReason.RULE_EXCEPTION, "skills/java.md#rule", reply()),
                ports), "a non-permitted rule exception is refused");
        var generatedAccepted = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.GENERATED_CODE, null, reply()), ports),
                "a generated path is accepted");
        var generatedRefused = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.GENERATED_CODE, null, reply()), ports),
                "a tracked path is refused");

        assertAll(
                () -> assertEquals(Resolution.SUPPRESSED, ruleAccepted.resolution(),
                        "a rule exception resolves suppressed"),
                () -> assertTrue(ruleRefused.detail().contains(finding.findingId()),
                        "the refusal names the finding"),
                () -> assertEquals(Resolution.SUPPRESSED, generatedAccepted.resolution(),
                        "a generated code path resolves suppressed"),
                () -> assertTrue(generatedRefused.detail().contains("not generated"),
                        "the refusal names the cause"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("tool_limitation requires a reply text saying what")
    void toolLimitationRequiresReplyText() {
        var finding = fresh();
        var ports = unreplayedPorts();
        replayAll(ports);

        var refused = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.TOOL_LIMITATION, null, " "), ports),
                "a tool limitation without reply text is refused");
        var accepted = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.TOOL_LIMITATION, null, reply()), ports),
                "a tool limitation with reply text is accepted");

        assertAll(
                () -> assertTrue(refused.detail().contains(finding.findingId()), "the refusal names the finding"),
                () -> assertEquals(Resolution.SUPPRESSED, accepted.resolution(),
                        "a tool limitation resolves suppressed"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("accept derives taken_into_account from the scope class or a standing decision")
    void acceptDerivesFromScopeClass() {
        var out = stored(null, null, null, Resolution.PENDING, ScopeClass.OUT_OF_FOOTPRINT);
        var inside = stored(null, null, null, Resolution.PENDING, ScopeClass.IN_FOOTPRINT);
        var ports = unreplayedPorts();
        expect(ports.standingDecisions().cites(inside, "ADR-012")).andReturn(true).andReturn(false);
        replayAll(ports);

        Outcome taken = DispositionSeam.evaluate(out, submission(Disposition.ACCEPT, null, null, reply()), ports);
        Outcome accepted = DispositionSeam.evaluate(inside, submission(Disposition.ACCEPT, null, null, reply()),
                ports);
        Outcome standing = DispositionSeam.evaluate(inside,
                submission(Disposition.ACCEPT, null, "ADR-012", reply()), ports);
        Refused unresolved = assertInstanceOf(Refused.class, DispositionSeam.evaluate(inside,
                        submission(Disposition.ACCEPT, null, "ADR-012", reply()), ports),
                "an unresolved standing decision is refused");

        assertAll(
                () -> assertEquals(Resolution.TAKEN_INTO_ACCOUNT, ((Accepted) taken).resolution(),
                        "out-of-footprint acceptance is taken into account"),
                () -> assertEquals(Resolution.ACCEPTED, ((Accepted) accepted).resolution(),
                        "in-footprint acceptance is accepted"),
                () -> assertEquals(Resolution.TAKEN_INTO_ACCOUNT, ((Accepted) standing).resolution(),
                        "a cited standing decision is taken into account"),
                () -> assertTrue(unresolved.detail().contains("standing decision"),
                        "the refusal names the standing decision"),
                () -> verifyAll(ports));
    }

    private static Finding sent(Disposition disposition, @Nullable SuppressReason reason, Resolution resolution,
            @Nullable String reply) {
        return fresh().toBuilder()
                .disposition(disposition)
                .suppressReason(reason)
                .resolution(resolution)
                .transmitOutcome(TransmitOutcome.SENT)
                .transmitDisposition(disposition.name())
                .dispositionRationale(reply)
                .build();
    }

    private static Ports portsWithJob(Finding finding, JobExecution job) {
        var jobId = "b-0123456789abcdef";
        var ports = unreplayedPorts();
        expect(ports.jobRecords().resolveJob(jobId, finding.raisedAtHead())).andReturn(Optional.of(job));
        replayAll(ports);
        return ports;
    }

    @Test
    @DisplayName("a sent finding is re-dispositioned with a new reply and re-derives the resolution")
    void sentFindingIsRedispositionedWithANewReply() {
        var oldReply = reply();
        var newReply = oldReply + "-" + reply();
        var stored = sent(Disposition.SUPPRESS, SuppressReason.TOOL_LIMITATION, Resolution.SUPPRESSED, oldReply);
        var storedWithoutReply = sent(Disposition.ACCEPT, null, Resolution.ACCEPTED, null);
        var ports = unreplayedPorts();
        replayAll(ports);

        var redispositioned = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(stored,
                        submission(Disposition.ACCEPT, null, null, newReply), ports),
                "a sent finding is re-dispositioned with a new reply");
        var firstReply = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(storedWithoutReply,
                        submission(Disposition.ACCEPT, null, null, newReply), ports),
                "a sent finding without a recorded reply takes a first reply");

        assertAll(
                () -> assertEquals(Resolution.ACCEPTED, redispositioned.resolution(),
                        "the re-disposition derives the new resolution"),
                () -> assertTrue(redispositioned.replyTransmittable(),
                        "the new reply is transmittable again"),
                () -> assertEquals(Resolution.ACCEPTED, firstReply.resolution(),
                        "the first reply derives the accepted resolution"),
                () -> assertTrue(firstReply.replyTransmittable(), "the first reply is transmittable"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("a bare re-disposition of a sent finding is refused naming the finding")
    void bareRedispositionOfSentFindingIsRefused() {
        var storedReply = reply();
        var stored = sent(Disposition.ACCEPT, null, Resolution.ACCEPTED, storedReply);
        var ports = unreplayedPorts();
        replayAll(ports);

        var noReply = assertInstanceOf(Refused.class, DispositionSeam.evaluate(stored,
                        submission(Disposition.ACCEPT, null, null, null), ports),
                "a re-disposition without a reply is refused");
        var sameReply = assertInstanceOf(Refused.class, DispositionSeam.evaluate(stored,
                        submission(Disposition.ACCEPT, null, null, storedReply), ports),
                "a re-disposition with the same reply is refused");

        assertAll(
                () -> assertEquals(DispositionSeam.INVALID_LINK_ARGS, noReply.code(),
                        "the refusal is invalid_link_args"),
                () -> assertTrue(noReply.detail().contains(stored.findingId()),
                        "the refusal names the finding"),
                () -> assertTrue(noReply.detail().contains("new reply_text"),
                        "the refusal names the missing new reply"),
                () -> assertTrue(sameReply.detail().contains(stored.findingId()),
                        "the same-reply refusal names the finding"),
                () -> assertTrue(sameReply.detail().contains("new reply_text"),
                        "the same-reply refusal names the new reply"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("a whitespace-only change of the reply is no new reply")
    void whitespaceOnlyReplyChangeIsNoNewReply() {
        var storedReply = reply() + " " + reply();
        var spacedReply = " \u2003" + storedReply.replace(" ", "\u2003") + "\u2003 ";
        var changedReply = storedReply + " " + reply();
        var stored = sent(Disposition.ACCEPT, null, Resolution.ACCEPTED, storedReply);
        var ports = unreplayedPorts();
        replayAll(ports);

        var spaced = assertInstanceOf(Refused.class, DispositionSeam.evaluate(stored,
                        submission(Disposition.ACCEPT, null, null, spacedReply), ports),
                "a whitespace-only reply change is refused");
        var changed = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(stored,
                        submission(Disposition.ACCEPT, null, null, changedReply), ports),
                "a reply with changed words is accepted");

        assertAll(
                () -> assertTrue(spaced.detail().contains("new reply_text"),
                        "the refusal names the missing new reply"),
                () -> assertEquals(Resolution.ACCEPTED, changed.resolution(),
                        "the changed reply re-derives the resolution"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("a transmitted refuted claim refuses every submission but claim_refuted")
    void transmittedRefutedClaimRefusesOtherSubmissions() {
        var oldReply = reply();
        var newReply = oldReply + " " + reply();
        var refuted = sent(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, Resolution.REJECTED, oldReply)
                .toBuilder()
                .evidence(new Evidence(Finding.Evidence.EvidenceClass.NONE, "src/App.java:12", true))
                .build();
        var ports = unreplayedPorts();
        replayAll(ports);

        var fix = assertInstanceOf(Refused.class, DispositionSeam.evaluate(refuted,
                        submission(Disposition.FIX, null, null, newReply), ports),
                "a FIX of a transmitted refuted claim is refused");
        var accept = assertInstanceOf(Refused.class, DispositionSeam.evaluate(refuted,
                        submission(Disposition.ACCEPT, null, null, newReply), ports),
                "an ACCEPT of a transmitted refuted claim is refused");
        var claimControl = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(refuted,
                submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, "src/App.java:12", newReply),
                ports), "claim_refuted of a transmitted refuted claim is accepted");

        assertAll(
                () -> assertTrue(fix.detail().contains("refuted claim"),
                        "the FIX refusal names the refuted claim"),
                () -> assertTrue(accept.detail().contains("refuted claim"),
                        "the ACCEPT refusal names the refuted claim"),
                () -> assertEquals(Resolution.SUPPRESSED, claimControl.resolution(),
                        "the claim_refuted control resolves suppressed"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("a transmitted rejected record refuses every submission but claim_refuted")
    void transmittedRejectedRecordRefusesOtherSubmissions() {
        var oldReply = reply();
        var newReply = oldReply + " " + reply();
        var rejected = sent(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, Resolution.REJECTED, oldReply);
        var otherPorts = unreplayedPorts();
        replayAll(otherPorts);
        var jobId = "b-0123456789abcdef";
        var controlPorts = portsWithJob(rejected,
                new JobExecution(rejected.createdAt().plusSeconds(1), newReply));

        var fix = assertInstanceOf(Refused.class, DispositionSeam.evaluate(rejected,
                        submission(Disposition.FIX, null, null, newReply), otherPorts),
                "a FIX of a transmitted rejected record is refused");
        var accept = assertInstanceOf(Refused.class, DispositionSeam.evaluate(rejected,
                        submission(Disposition.ACCEPT, null, null, newReply), otherPorts),
                "an ACCEPT of a transmitted rejected record is refused");
        var claimControl = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(rejected,
                        submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, jobId, newReply),
                        controlPorts),
                "claim_refuted of a transmitted rejected record is accepted");

        assertAll(
                () -> assertTrue(fix.detail().contains("recorded rejected"),
                        "the FIX refusal names the rejected record"),
                () -> assertTrue(accept.detail().contains("recorded rejected"),
                        "the ACCEPT refusal names the rejected record"),
                () -> assertEquals(Resolution.REJECTED, claimControl.resolution(),
                        "the claim_refuted control keeps the rejected resolution"),
                () -> verifyAll(otherPorts),
                () -> verifyAll(controlPorts));
    }

    @Test
    @DisplayName("a record holding a refuted claim refuses every submission but claim_refuted")
    void refutedClaimRefusesOtherSubmissions() {
        var refuted = fresh().toBuilder()
                .evidence(new Evidence(Finding.Evidence.EvidenceClass.NONE, "src/App.java:12", true))
                .build();
        var ports = unreplayedPorts();
        replayAll(ports);

        var accept = assertInstanceOf(Refused.class, DispositionSeam.evaluate(refuted,
                        submission(Disposition.ACCEPT, null, null, reply()), ports),
                "an ACCEPT of a refuted claim is refused");
        var fix = assertInstanceOf(Refused.class, DispositionSeam.evaluate(refuted,
                        submission(Disposition.FIX, null, null, reply()), ports),
                "a FIX of a refuted claim is refused");
        var claimControl = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(refuted,
                submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, "src/App.java:12", reply()),
                ports), "a claim_refuted submission of a refuted claim is accepted");

        assertAll(
                () -> assertTrue(accept.detail().contains(refuted.findingId()),
                        "the refusal names the finding"),
                () -> assertTrue(accept.detail().contains("refuted claim"),
                        "the refusal names the refuted claim"),
                () -> assertTrue(fix.detail().contains("refuted claim"),
                        "the FIX refusal names the refuted claim"),
                () -> assertEquals(Resolution.SUPPRESSED, claimControl.resolution(),
                        "the file:line claim_refuted resolves suppressed"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("a record resolved rejected refuses every submission but claim_refuted")
    void rejectedResolutionRefusesOtherSubmissions() {
        var rejected = fresh().toBuilder()
                .disposition(Disposition.SUPPRESS)
                .suppressReason(SuppressReason.CLAIM_REFUTED)
                .resolution(Resolution.REJECTED)
                .build();
        var otherSuppress = unreplayedPorts();
        replayAll(otherSuppress);
        var otherAccept = unreplayedPorts();
        replayAll(otherAccept);
        var jobId = "b-0123456789abcdef";
        var controlPorts = portsWithJob(rejected,
                new JobExecution(rejected.createdAt().plusSeconds(1), reply()));

        var suppress = assertInstanceOf(Refused.class, DispositionSeam.evaluate(rejected,
                        submission(Disposition.SUPPRESS, SuppressReason.TOOL_LIMITATION, null, reply()),
                        otherSuppress),
                "another suppress reason of a rejected record is refused");
        var accept = assertInstanceOf(Refused.class, DispositionSeam.evaluate(rejected,
                        submission(Disposition.ACCEPT, null, null, reply()), otherAccept),
                "an ACCEPT of a rejected record is refused");
        var claimControl = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(rejected,
                        submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, jobId, reply()),
                        controlPorts),
                "claim_refuted of a rejected record is accepted");

        assertAll(
                () -> assertTrue(suppress.detail().contains(rejected.findingId()),
                        "the suppression refusal names the finding"),
                () -> assertTrue(suppress.detail().contains("recorded rejected"),
                        "the suppression refusal names the rejected record"),
                () -> assertTrue(accept.detail().contains("recorded rejected"),
                        "the ACCEPT refusal names the rejected record"),
                () -> assertEquals(Resolution.REJECTED, claimControl.resolution(),
                        "a resolved job keeps the rejected resolution"),
                () -> assertTrue(claimControl.replyTransmittable(), "the rejected reply is transmittable"),
                () -> verifyAll(otherSuppress),
                () -> verifyAll(otherAccept),
                () -> verifyAll(controlPorts));
    }

    @Test
    @DisplayName("a recorded suppress reason refuses a different one and keeps the same one")
    void recordedSuppressReasonRefusesADifferentOne() {
        var stored = fresh().toBuilder()
                .disposition(Disposition.SUPPRESS)
                .suppressReason(SuppressReason.TOOL_LIMITATION)
                .resolution(Resolution.SUPPRESSED)
                .build();
        var ports = unreplayedPorts();
        replayAll(ports);

        var different = assertInstanceOf(Refused.class, DispositionSeam.evaluate(stored,
                        submission(Disposition.SUPPRESS, SuppressReason.GENERATED_CODE, null, reply()), ports),
                "a different suppress reason is refused");
        var same = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(stored,
                        submission(Disposition.SUPPRESS, SuppressReason.TOOL_LIMITATION, null, reply()), ports),
                "the recorded suppress reason is accepted");

        assertAll(
                () -> assertTrue(different.detail().contains(stored.findingId()),
                        "the refusal names the finding"),
                () -> assertTrue(different.detail().contains("recorded reason"),
                        "the refusal names the recorded reason"),
                () -> assertEquals(Resolution.SUPPRESSED, same.resolution(),
                        "the matching reason resolves suppressed"),
                () -> verifyAll(ports));
    }

    @Test
    @DisplayName("claim_refuted checks the job's executed-at and its cited result")
    void claimRefutedChecksExecutedAtAndCitedResult() {
        var finding = fresh();
        var jobId = "b-0123456789abcdef";
        var beforePorts = portsWithJob(finding,
                new JobExecution(finding.createdAt().minusSeconds(1), reply()));
        var atHeadPorts = portsWithJob(finding,
                new JobExecution(finding.createdAt(), reply()));
        var uncitedPorts = portsWithJob(finding,
                new JobExecution(finding.createdAt().plusSeconds(30), " "));

        var before = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, jobId, reply()), beforePorts),
                "a job executed before the finding was raised is refused");
        var atHead = assertInstanceOf(Accepted.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, jobId, reply()), atHeadPorts),
                "a job executed when the finding was raised is accepted");
        var uncited = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.CLAIM_REFUTED, jobId, reply()), uncitedPorts),
                "a job that cites no result is refused");

        assertAll(
                () -> assertTrue(before.detail().contains(finding.findingId()),
                        "the before refusal names the finding"),
                () -> assertTrue(before.detail().contains("before the finding was raised"),
                        "the before refusal names the ordering"),
                () -> assertEquals(Resolution.REJECTED, atHead.resolution(),
                        "a job at the raising instant resolves rejected"),
                () -> assertTrue(atHead.replyTransmittable(), "the accepted job's reply is transmittable"),
                () -> assertTrue(uncited.detail().contains("cites no result"),
                        "the uncited refusal names the missing result"),
                () -> verifyAll(beforePorts),
                () -> verifyAll(atHeadPorts),
                () -> verifyAll(uncitedPorts));
    }

    @Test
    @DisplayName("generated_code refuses a finding without a raised head without calling the port")
    void generatedCodeRequiresRaisedHead() {
        var finding = fresh().toBuilder()
                .source(FindingSourceKind.REVIEW)
                .provider("p" + CoreGenerators.lowerCaseWords(3, 10).next())
                .phase(null)
                .raisedAtHead(null)
                .build();
        var ports = unreplayedPorts();
        replayAll(ports);

        var refused = assertInstanceOf(Refused.class, DispositionSeam.evaluate(finding,
                        submission(Disposition.SUPPRESS, SuppressReason.GENERATED_CODE, null, reply()), ports),
                "generated_code needs a raised head");

        assertAll(
                () -> assertTrue(refused.detail().contains("raised_at_head"), "the refusal names the missing head"),
                () -> verifyAll(ports));
    }
}
