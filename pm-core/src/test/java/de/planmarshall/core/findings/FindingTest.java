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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.findings.Finding.CarriedTo;
import de.planmarshall.core.findings.Finding.CiFailure;
import de.planmarshall.core.findings.Finding.Evidence;
import de.planmarshall.core.findings.Finding.ProviderRef;
import de.planmarshall.core.findings.Finding.Screen;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The findings ledger record and the rules of its schema (PM-IMPL-1, PM-IMPL-2).
 */
@EnableGeneratorController
@DisplayName("Finding")
class FindingTest {

    // static: a well-formed 40-digit hash the builder only echoes, never compared
    private static final String HEAD = "%040x".formatted(Generators.longs().next());
    // static: the creation instant is echoed through the builder, no assertion compares it
    private static final Instant CREATED = Instant.ofEpochSecond(
            Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    // static: a well-formed finding id the builder only echoes, never compared
    private static final String FINDING_ID = "F-" + Generators.integers(1, 99_999).next();
    // static: a non-empty summary inside the bound, only echoed, never compared
    private static final String SUMMARY = Generators.letterStrings(5, 40).next();
    // static: a well-formed provider id, only echoed or set where the source refuses it
    private static final String PROVIDER = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
    // static: an arbitrary in-tree file path that the builder only echoes, never compared
    private static final String FILE_PATH = "src/" + Generators.letterStrings(3, 12).next() + ".java";
    // static: a line inside the positive range, only echoed, never compared
    private static final int LINE = Generators.integers(1, 500).next();
    // static: a short issue key only set where the source refuses it, never compared
    private static final String ISSUE_KEY = Generators.letterStrings(3, 20).next();
    // static: a non-empty check name the builder only echoes, no assertion compares it
    private static final String CHECK_NAME = Generators.letterStrings(3, 20).next();
    // static: a well-formed author login the builder only echoes, never compared
    private static final String AUTHOR = "a" + CoreGenerators.lowerCaseWords(3, 10).next();
    // static: a well-formed bot login the builder only echoes, never compared
    private static final String BOT_KIND = "b" + CoreGenerators.lowerCaseWords(3, 10).next();
    // static: a well-formed thread id the builder only echoes, never compared
    private static final String THREAD_ID = Generators.letterStrings(3, 20).next();
    // static: a well-formed comment id the builder only echoes, never compared
    private static final String COMMENT_ID = Generators.letterStrings(3, 20).next();
    // static: a positive pull-request number the builder only echoes, never compared
    private static final int PR_NUMBER = Generators.integers(1, 99_999).next();
    // static: a short span reason the builder only echoes, no assertion compares it
    private static final String SPAN_REASON = Generators.letterStrings(5, 20).next();

    private static Finding.FindingBuilder base(FindingSourceKind source) {
        return Finding.builder()
                .formatVersion(Finding.FORMAT_VERSION)
                .findingId(FINDING_ID)
                .source(source)
                .severity(Severity.MAJOR)
                .blocking(true)
                .status(FindingStatus.OPEN)
                .resolution(Resolution.PENDING)
                .summary(SUMMARY)
                .transmitOutcome(TransmitOutcome.PENDING)
                .resolveState(ResolveState.NOT_APPLICABLE)
                .createdAt(CREATED);
    }

    private static Finding.FindingBuilder analysis() {
        return base(FindingSourceKind.ANALYSIS)
                .provider(PROVIDER)
                .filePath(FILE_PATH)
                .line(LINE)
                .providerRef(new ProviderRef(null, null, null, null, ISSUE_KEY));
    }

    private static Finding.FindingBuilder ci() {
        return base(FindingSourceKind.CI)
                .raisedAtHead(HEAD)
                .ciFailure(new CiFailure(CHECK_NAME, CiFailure.FailureClass.FAILURE, CiFailure.FailureKind.TEST,
                        true));
    }

    private static Finding.FindingBuilder qgate() {
        return base(FindingSourceKind.QGATE)
                .phase(FindingPhase.PHASE_5_EXECUTE)
                .raisedAtHead(HEAD);
    }

    private static Finding.FindingBuilder review() {
        return base(FindingSourceKind.GITHUB_PR)
                .author(AUTHOR)
                .botKind(BOT_KIND)
                .reviewedCommitSha(HEAD)
                .screen(new Screen(Screen.Verdict.CLEAN, false, null))
                .providerRef(new ProviderRef(PR_NUMBER, THREAD_ID, COMMENT_ID,
                        ProviderRef.CommentKind.REVIEW_THREAD, null));
    }

    static Stream<Arguments> sourceFamilies() {
        return Stream.of(
                Arguments.of("analysis", analysis()),
                Arguments.of("ci", ci()),
                Arguments.of("qgate", qgate()),
                Arguments.of("review", review()));
    }

    static Stream<Arguments> headRequiringSources() {
        return Stream.of(
                Arguments.of(FindingSourceKind.SELF_REVIEW, base(FindingSourceKind.SELF_REVIEW)),
                Arguments.of(FindingSourceKind.QGATE, qgate().raisedAtHead(null)),
                Arguments.of(FindingSourceKind.CODE_REVIEW, base(FindingSourceKind.CODE_REVIEW)),
                Arguments.of(FindingSourceKind.SECURITY_AUDIT, base(FindingSourceKind.SECURITY_AUDIT)),
                Arguments.of(FindingSourceKind.ARCH_GATE, base(FindingSourceKind.ARCH_GATE)),
                Arguments.of(FindingSourceKind.CI, ci().raisedAtHead(null)));
    }

    static Stream<Arguments> requiredMembers() {
        return Stream.<Arguments>of(
                required("finding_id", builder -> builder.findingId(null)),
                required("source", builder -> builder.source(null)),
                required("severity", builder -> builder.severity(null)),
                required("status", builder -> builder.status(null)),
                required("resolution", builder -> builder.resolution(null)),
                required("summary", builder -> builder.summary(null)),
                required("transmit_outcome", builder -> builder.transmitOutcome(null)),
                required("resolve_state", builder -> builder.resolveState(null)),
                required("created_at", builder -> builder.createdAt(null)));
    }

    private static Arguments required(String member, UnaryOperator<Finding.FindingBuilder> change) {
        return Arguments.of(member, change);
    }

    @Nested
    @DisplayName("accepted")
    class Accepted {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.findings.FindingTest#sourceFamilies")
        @DisplayName("a well-formed finding of each source family is accepted")
        void sourceFamily(String family, Finding.FindingBuilder builder) {
            assertDoesNotThrow(builder::build, "a well-formed finding of this source builds");
        }

        @Test
        @DisplayName("the requirement references are copied and cannot be changed afterwards")
        void requirementRefsCopied() {
            var first = "PM-" + Generators.integers(1, 99).next();
            var second = "PM-" + Generators.integers(100, 199).next();
            var third = "PM-" + Generators.integers(200, 299).next();
            var refs = new ArrayList<>(List.of(first));

            var finding = qgate().requirementRefs(refs).build();
            refs.add(second);
            var held = finding.requirementRefs();

            assertAll(
                    () -> assertEquals(List.of(first), held, "copied requirement refs keep the original"),
                    () -> assertThrows(UnsupportedOperationException.class,
                            () -> held.add(third), "copied requirement refs are unmodifiable"));
        }

        @Test
        @DisplayName("a screen without spans has an empty list of spans")
        void screenWithoutSpans() {
            var screen = new Screen(Screen.Verdict.CLEAN, false, null);

            assertTrue(screen.spans().isEmpty(), "a screen without spans has an empty span list");
        }

        @Test
        @DisplayName("a finding without external text, triage or transmission keeps those members null")
        void optionalMembersNull() {
            var finding = qgate().build();

            assertAll(
                    () -> assertNull(finding.provider(), "provider stays null without external source"),
                    () -> assertNull(finding.ciFailure(), "ci failure stays null on a qgate finding"),
                    () -> assertNull(finding.screen(), "screen stays null without a review"),
                    () -> assertNull(finding.requirementRefs(), "requirement refs stay null when absent"),
                    () -> assertNull(finding.disposition(), "disposition stays null when not triaged"),
                    () -> assertNull(finding.transmitReason(), "transmit reason stays null when unset"),
                    () -> assertNull(finding.updatedAt(), "updated at stays null when never updated"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = TransmitOutcome.class, names = {"NOT_SENT", "SENT_UNRESOLVED", "SKIPPED_NO_ADDRESS",
                "PARTIAL"})
        @DisplayName("a transmit reason is accepted for an outcome that is neither pending nor sent")
        void transmitReasonForUnsentOutcome(TransmitOutcome outcome) {
            var builder = review().transmitOutcome(outcome).transmitReason(TransmitReason.REPLY_FAILED);

            assertDoesNotThrow(builder::build, "a transmit reason fits an unsent outcome");
        }

        @Test
        @DisplayName("the nested members of a carried and resolved finding are accepted")
        void carriedAndResolved() {
            var lessonRef = Generators.letterStrings(3, 12).next();
            var evidenceRef = FILE_PATH + ":" + LINE;
            var spanStart = Generators.integers(0, 10).next();
            // The end is drawn at or after the start so the test states the span it means.
            var spanEnd = Generators.integers(spanStart, 10).next();
            var builder = analysis()
                    .status(FindingStatus.CARRIED)
                    .disposition(Disposition.SUPPRESS)
                    .suppressReason(SuppressReason.DUPLICATE)
                    .scopeClass(ScopeClass.IN_FOOTPRINT)
                    .carriedTo(new CarriedTo(CarriedTo.Target.LESSON, lessonRef, CREATED))
                    .evidence(new Evidence(Evidence.EvidenceClass.NONE, evidenceRef, true))
                    .screen(new Screen(Screen.Verdict.SUSPICIOUS, true,
                            List.of(new Screen.Span(spanStart, spanEnd, SPAN_REASON))));

            assertDoesNotThrow(builder::build, "a carried and resolved finding builds");
        }
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("the removed verifier and substitute evidence classes are refused by wire name, none stays")
        void removedEvidenceClassesAreRefused() {
            assertAll(
                    () -> assertTrue(Evidence.EvidenceClass.fromWireName("verifier").isEmpty(),
                            "the verifier evidence class should be refused"),
                    () -> assertTrue(Evidence.EvidenceClass.fromWireName("substitute").isEmpty(),
                            "the substitute evidence class should be refused"),
                    () -> assertEquals(Evidence.EvidenceClass.NONE,
                            Evidence.EvidenceClass.fromWireName("none").orElseThrow(),
                            "the none evidence class should stay"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.findings.FindingTest#requiredMembers")
        @DisplayName("a missing required member is refused")
        void requiredMember(String member, UnaryOperator<Finding.FindingBuilder> change) {
            var builder = change.apply(qgate());

            var refusal = assertThrows(NullPointerException.class, builder::build,
                    "the missing member raises a refusal");

            assertEquals(member, refusal.getMessage(), "the refusal names the missing member");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(ints = {0, 2})
        @DisplayName("a format version other than 1 is refused")
        void formatVersion(int version) {
            var builder = qgate().formatVersion(version);

            assertRefused(builder, "format_version");
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"", "F-", "F-1a", "f-1", "X-1"})
        @DisplayName("a finding id outside its pattern is refused")
        void findingId(String findingId) {
            assertRefused(qgate().findingId(findingId), "finding_id");
        }

        @Test
        @DisplayName("an analysis finding without a provider is refused")
        void analysisWithoutProvider() {
            assertRefused(analysis().provider(null), "provider is required iff source is analysis");
        }

        @Test
        @DisplayName("a provider on a finding of another source is refused")
        void providerOnOtherSource() {
            assertRefused(qgate().provider(PROVIDER), "provider is required iff source is analysis");
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"ab", "Upper", "-leading", "trailing-", "with space"})
        @DisplayName("a provider outside the provider id pattern is refused")
        void providerPattern(String provider) {
            assertRefused(analysis().provider(provider), "provider must match");
        }

        @Test
        @DisplayName("a CI finding without its CI failure is refused")
        void ciWithoutFailure() {
            assertRefused(ci().ciFailure(null), "ci_failure is required iff source is ci");
        }

        @Test
        @DisplayName("a CI failure on a finding of another source is refused")
        void ciFailureOnOtherSource() {
            var failure = new CiFailure(CHECK_NAME, CiFailure.FailureClass.FAILURE, CiFailure.FailureKind.TEST, true);

            assertRefused(qgate().ciFailure(failure), "ci_failure is required iff source is ci");
        }

        @Test
        @DisplayName("a CI failure with an empty check name is refused")
        void ciFailureCheckName() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new CiFailure("", CiFailure.FailureClass.FAILURE, CiFailure.FailureKind.UNKNOWN, false),
                    "an empty check name is refused");

            assertTrue(refusal.getMessage().contains("ci_failure.check_name"),
                    "the refusal names ci_failure.check_name");
        }

        @Test
        @DisplayName("a quality-gate finding without its phase is refused")
        void qgateWithoutPhase() {
            assertRefused(qgate().phase(null), "phase is required for source qgate");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.findings.FindingTest#headRequiringSources")
        @DisplayName("a finding of a source that needs the head it was raised at is refused without it")
        void raisedAtHeadRequired(FindingSourceKind source, Finding.FindingBuilder builder) {
            assertRefused(builder, "raised_at_head is required for source " + source.wireName());
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"0123456789ABCDEF0123456789ABCDEF01234567", "0123456789abcdef",
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"})
        @DisplayName("a raised-at head outside the hash pattern is refused")
        void raisedAtHeadPattern(String head) {
            assertRefused(qgate().raisedAtHead(head), "raised_at_head");
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"not-a-commit", "0123456789ABCDEF0123456789ABCDEF01234567",
                "0123456789abcdef0123456789abcdef012345678",
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"})
        @DisplayName("a reviewed commit outside the 40-digit hash pattern of the schema is refused")
        void reviewedCommitPattern(String commit) {
            assertRefused(review().reviewedCommitSha(commit), "reviewed_commit_sha");
        }

        @Test
        @DisplayName("an issue key on a finding of another source than analysis is refused")
        void issueKeyOnOtherSource() {
            var reference = new ProviderRef(PR_NUMBER, null, null, null, ISSUE_KEY);

            assertRefused(review().providerRef(reference), "provider_ref.issue_key is set only for source analysis");
        }

        @Test
        @DisplayName("an issue key longer than 256 characters is refused")
        void issueKeyLength() {
            var issueKey = "k".repeat(257);

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new ProviderRef(null, null, null, null, issueKey),
                    "an overlong issue key is refused");

            assertTrue(refusal.getMessage().contains("provider_ref.issue_key"),
                    "the refusal names provider_ref.issue_key");
        }

        @Test
        @DisplayName("a pull-request number of the provider reference below 1 is refused")
        void providerRefPrNumber() {
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new ProviderRef(0, null, null, null, null),
                    "a pull-request number below 1 is refused");

            assertTrue(refusal.getMessage().contains("provider_ref.pr_number"),
                    "the refusal names provider_ref.pr_number");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Screen.Verdict.class)
        @DisplayName("a screen whose withheld flag disagrees with its verdict is refused")
        void screenWithheld(Screen.Verdict verdict) {
            var withheld = verdict != Screen.Verdict.SUSPICIOUS;

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> new Screen(verdict, withheld, null),
                    "a withheld flag disagreeing with verdict is refused");

            assertTrue(refusal.getMessage().contains("screen.withheld"), "the refusal names screen.withheld");
        }

        @Test
        @DisplayName("a flagged span with a negative offset or an overlong reason is refused")
        void screenSpan() {
            var overlong = "r".repeat(201);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Screen.Span(-1, 4, SPAN_REASON),
                            "a negative start offset is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Screen.Span(0, -1, SPAN_REASON),
                            "a negative end offset is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Screen.Span(0, 4, overlong),
                            "an overlong span reason is refused"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = TransmitOutcome.class, names = {"PENDING", "SENT"})
        @DisplayName("a transmit reason while the outcome is pending or sent is refused")
        void transmitReason(TransmitOutcome outcome) {
            var builder = review().transmitOutcome(outcome).transmitReason(TransmitReason.REPLY_FAILED);

            assertRefused(builder, "transmit_reason must be null when transmit_outcome is pending or sent");
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"qt-0123", "qt-0123456789ABCDEF", "QT-0123456789abcdef"})
        @DisplayName("a queue task id outside its pattern is refused")
        void queueTaskId(String queueTaskId) {
            assertRefused(qgate().queueTaskId(queueTaskId), "queue_task_id");
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"BT-", "bt-1", "BT-x"})
        @DisplayName("a batch id outside its pattern is refused")
        void batchId(String batchId) {
            assertRefused(review().batchId(batchId), "batch_id");
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"", "Bot", "-bot", "bbbbbbbbbbb" + "bbbbbbbbbbb" + "bbbbbbbbbbb"})
        @DisplayName("a bot kind outside the login pattern is refused")
        void botKind(String botKind) {
            assertRefused(review().botKind(botKind), "bot_kind");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(ints = {0, -1})
        @DisplayName("a line below 1 is refused")
        void line(int line) {
            assertRefused(analysis().line(line), "line must be at least 1");
        }

        @Test
        @DisplayName("an empty summary is refused")
        void summary() {
            assertRefused(qgate().summary(""), "summary must not be empty");
        }

        @Test
        @DisplayName("an empty or overlong requirement reference is refused")
        void requirementRefs() {
            assertAll(
                    () -> assertRefused(qgate().requirementRefs(List.of("")), "requirement_refs"),
                    () -> assertRefused(qgate().requirementRefs(List.of("r".repeat(121))), "requirement_refs"));
        }

        private static void assertRefused(Finding.FindingBuilder builder, String rule) {
            var refusal = assertThrows(IllegalArgumentException.class, builder::build,
                    "building the invalid finding is refused");

            assertTrue(refusal.getMessage().contains(rule), "the refusal message names the broken rule");
        }
    }
}
