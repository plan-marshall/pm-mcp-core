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
import org.junit.jupiter.api.BeforeEach;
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
import de.planmarshall.core.findings.Finding.Reading;
import de.planmarshall.core.findings.Finding.Screen;
import de.planmarshall.core.findings.Finding.Security;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The findings ledger record and the rules of its schema (PM-IMPL-1, PM-IMPL-2).
 */
@EnableGeneratorController
@DisplayName("Finding")
class FindingTest {

    // The drawn fixture values are assigned by reseed() from @BeforeEach, so they are drawn inside the seed of the
    // running test and a replay reproduces them.
    private static String HEAD;
    private static Instant CREATED;
    private static String FINDING_ID;
    private static String SUMMARY;
    private static String PROVIDER;
    private static String FILE_PATH;
    private static int LINE;
    private static String ISSUE_KEY;
    private static String CHECK_NAME;
    private static String AUTHOR;
    private static String BOT_KIND;
    private static String THREAD_ID;
    private static String COMMENT_ID;
    private static int PR_NUMBER;
    private static String SPAN_REASON;

    @BeforeEach
    void reseedFixtures() {
        reseed();
    }

    /** Draws the fixture values of one test, inside the seed the generator controller set for it. */
    static void reseed() {
        HEAD = "%040x".formatted(Generators.longs().next());
        CREATED = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        FINDING_ID = "F-" + Generators.integers(1, 99_999).next();
        SUMMARY = Generators.letterStrings(5, 40).next();
        PROVIDER = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
        FILE_PATH = "src/" + Generators.letterStrings(3, 12).next() + ".java";
        LINE = Generators.integers(1, 500).next();
        ISSUE_KEY = Generators.letterStrings(3, 20).next();
        CHECK_NAME = Generators.letterStrings(3, 20).next();
        AUTHOR = "a" + CoreGenerators.lowerCaseWords(3, 10).next();
        BOT_KIND = "b" + CoreGenerators.lowerCaseWords(3, 10).next();
        THREAD_ID = Generators.letterStrings(3, 20).next();
        COMMENT_ID = Generators.letterStrings(3, 20).next();
        PR_NUMBER = Generators.integers(1, 99_999).next();
        SPAN_REASON = Generators.letterStrings(5, 20).next();
    }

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

    private static Security security() {
        return new Security(new Security.Ingress(FILE_PATH, LINE),
                Security.AttackerPosition.REMOTE_UNAUTHENTICATED, Security.PrivilegesRequired.NONE,
                Security.EvidenceLevel.REASONED, null, null);
    }

    private static Finding.FindingBuilder securityAudit() {
        return base(FindingSourceKind.SECURITY_AUDIT)
                .raisedAtHead(HEAD)
                .security(security());
    }

    private static Finding.FindingBuilder review() {
        return base(FindingSourceKind.REVIEW)
                .provider(PROVIDER)
                .author(AUTHOR)
                .botKind(BOT_KIND)
                .reviewedCommitSha(HEAD)
                .screen(new Screen(Screen.Verdict.CLEAN, false, null))
                .providerRef(new ProviderRef(PR_NUMBER, THREAD_ID, COMMENT_ID,
                        ProviderRef.CommentKind.REVIEW_THREAD, null));
    }

    /**
     * @return the discriminator of each accepted source family; the test builds the fixture from the seeded statics
     */
    static Stream<String> sourceFamilies() {
        return Stream.of("analysis", "ci", "qgate", "review");
    }

    /**
     * @return the sources that require the head they were raised at; the test builds the fixture from the seeded statics
     */
    static Stream<FindingSourceKind> headRequiringSources() {
        return Stream.of(FindingSourceKind.SELF_REVIEW, FindingSourceKind.QGATE, FindingSourceKind.CODE_REVIEW,
                FindingSourceKind.SECURITY_AUDIT, FindingSourceKind.ARCH_GATE, FindingSourceKind.CI);
    }

    /**
     * @return the required member and the change that removes it, neither of them drawn
     */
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

    /**
     * Drops every seeded fixture value: the guard of the providers, which must read none of them before the
     * consumer's {@code @BeforeEach} reseeds.
     */
    static void clearFixtures() {
        HEAD = null;
        CREATED = null;
        FINDING_ID = null;
        SUMMARY = null;
        PROVIDER = null;
        FILE_PATH = null;
        LINE = 0;
        ISSUE_KEY = null;
        CHECK_NAME = null;
        AUTHOR = null;
        BOT_KIND = null;
        THREAD_ID = null;
        COMMENT_ID = null;
        PR_NUMBER = 0;
        SPAN_REASON = null;
    }

    /** The builder of the family the provider named, built from the statics the test's {@code @BeforeEach} seeded. */
    private static Finding.FindingBuilder familyBuilder(String family) {
        return switch (family) {
            case "analysis" -> analysis();
            case "ci" -> ci();
            case "qgate" -> qgate();
            case "review" -> review();
            default -> throw new IllegalArgumentException("unknown source family: " + family);
        };
    }

    private static Arguments required(String member, UnaryOperator<Finding.FindingBuilder> change) {
        return Arguments.of(member, change);
    }

    @Test
    @DisplayName("the providers read no fixture the seed has not set")
    void providersReadNoUnseededFixture() {
        clearFixtures();

        assertAll(
                () -> assertDoesNotThrow(() -> FindingTest.sourceFamilies().toList(),
                        "the source families run without a seeded fixture"),
                () -> assertDoesNotThrow(() -> FindingTest.headRequiringSources().toList(),
                        "the head-requiring sources run without a seeded fixture"),
                () -> assertDoesNotThrow(() -> FindingTest.requiredMembers().toList(),
                        "the required members run without a seeded fixture"));
    }

    @Test
    @DisplayName("the providers draw nothing, so the seeded statics survive them")
    void providersDrawNothing() {
        var head = HEAD;
        var findingId = FINDING_ID;
        var summary = SUMMARY;

        var families = FindingTest.sourceFamilies().toList();
        var heads = FindingTest.headRequiringSources().toList();
        var members = FindingTest.requiredMembers().toList();

        assertAll(
                () -> assertTrue(head != null && findingId != null && summary != null,
                        "the premise holds: the seed set the statics"),
                () -> assertEquals(head, HEAD, "the providers leave the head as the seed drew it"),
                () -> assertEquals(findingId, FINDING_ID, "the providers leave the id as the seed drew it"),
                () -> assertEquals(summary, SUMMARY, "the providers leave the summary as the seed drew it"),
                () -> assertEquals(4, families.size(), "the source families are the four discriminators"),
                () -> assertEquals(6, heads.size(), "the head-requiring sources are the six sources"),
                () -> assertEquals(9, members.size(), "the required members are the nine members"));
    }

    @Nested
    @DisplayName("accepted")
    class Accepted {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.findings.FindingTest#sourceFamilies")
        @DisplayName("a well-formed finding of each source family is accepted")
        void sourceFamily(String family) {
            var builder = familyBuilder(family);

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

        @Test
        @DisplayName("claim_refuted builds a rejected and a suppressed record")
        void claimRefutedBuildsBothOutcomes() {
            var rejected = qgate().disposition(Disposition.SUPPRESS).suppressReason(SuppressReason.CLAIM_REFUTED)
                    .resolution(Resolution.REJECTED).build();
            var suppressed = qgate().disposition(Disposition.SUPPRESS).suppressReason(SuppressReason.CLAIM_REFUTED)
                    .resolution(Resolution.SUPPRESSED).build();

            assertAll(
                    () -> assertEquals(Resolution.REJECTED, rejected.resolution(),
                            "a job-id claim_refuted resolves rejected"),
                    () -> assertEquals(SuppressReason.CLAIM_REFUTED, rejected.suppressReason(),
                            "the rejected record keeps claim_refuted"),
                    () -> assertEquals(Resolution.SUPPRESSED, suppressed.resolution(),
                            "a file:line or URL claim_refuted resolves suppressed"),
                    () -> assertEquals(SuppressReason.CLAIM_REFUTED, suppressed.suppressReason(),
                            "the suppressed record keeps claim_refuted"));
        }

        @Test
        @DisplayName("a record built with every new member carries them all")
        void everyNewMember() {
            var ruleId = "rule-" + Generators.letterStrings(3, 10).next();
            var domain = Generators.letterStrings(3, 10).next();
            var capRule = "cap-" + Generators.letterStrings(3, 10).next();
            var builder = securityAudit()
                    .submittedSeverity(Severity.BLOCKER)
                    .ruleId(ruleId)
                    .domain(domain)
                    .reading(Reading.SECOND)
                    .security(new Security(new Security.Ingress(FILE_PATH, LINE),
                            Security.AttackerPosition.LOCAL, Security.PrivilegesRequired.HIGH,
                            Security.EvidenceLevel.TEST_REPRODUCED, "src/AppTest.java:shouldReject", capRule));

            var finding = builder.build();

            assertAll(
                    () -> assertEquals(Severity.MAJOR, finding.severity(), "the calibrated severity is kept"),
                    () -> assertEquals(Severity.BLOCKER, finding.submittedSeverity(),
                            "the submitted severity is recorded"),
                    () -> assertEquals(FILE_PATH, finding.security().ingress().filePath(),
                            "the ingress path is recorded"),
                    () -> assertEquals(LINE, finding.security().ingress().line(), "the ingress line is recorded"),
                    () -> assertEquals(Security.AttackerPosition.LOCAL, finding.security().attackerPosition(),
                            "the attacker position is recorded"),
                    () -> assertEquals(Security.PrivilegesRequired.HIGH,
                            finding.security().privilegesRequired(), "the privileges are recorded"),
                    () -> assertEquals(Security.EvidenceLevel.TEST_REPRODUCED,
                            finding.security().evidenceLevel(), "the evidence level is recorded"),
                    () -> assertEquals(capRule, finding.security().capRule(), "the cap rule is recorded"),
                    () -> assertEquals(Reading.SECOND, finding.reading(), "the reading is recorded"),
                    () -> assertEquals(ruleId, finding.ruleId(), "the rule id is recorded"),
                    () -> assertEquals(domain, finding.domain(), "the domain is recorded"));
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
        @DisplayName("an empty rule id or domain is refused")
        void emptyRuleIdAndDomain() {
            assertAll(
                    () -> assertRefused(securityAudit().ruleId(""), "rule_id must not be empty"),
                    () -> assertRefused(securityAudit().domain(""), "domain must not be empty"));
        }

        @Test
        @DisplayName("a security-audit finding without security is refused")
        void securityAuditWithoutSecurity() {
            assertRefused(securityAudit().security(null), "security is required iff source is security_audit");
        }

        @Test
        @DisplayName("a security object on a finding of another source is refused")
        void securityOnOtherSource() {
            assertRefused(qgate().security(security()), "security is required iff source is security_audit");
        }

        @Test
        @DisplayName("a submitted severity on a finding of another source is refused")
        void submittedSeverityOnOtherSource() {
            assertRefused(qgate().submittedSeverity(Severity.BLOCKER),
                    "submitted_severity is set only for source security_audit");
        }

        @Test
        @DisplayName("a security ingress with an empty path or a line below 1 is refused")
        void securityIngress() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Security.Ingress("", LINE), "an empty ingress path is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Security.Ingress(FILE_PATH, 0), "an ingress line below 1 is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new Security(null, Security.AttackerPosition.LOCAL,
                                    Security.PrivilegesRequired.NONE, Security.EvidenceLevel.REASONED, null, null),
                            "a security without ingress is refused"));
        }

        @Test
        @DisplayName("reproduced_test is required exactly with test_reproduced and not blank")
        void reproducedTestBinding() {
            var ingress = new Security.Ingress(FILE_PATH, LINE);
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Security(ingress,
                                    Security.AttackerPosition.LOCAL, Security.PrivilegesRequired.NONE,
                                    Security.EvidenceLevel.TEST_REPRODUCED, null, null),
                            "test_reproduced without reproduced_test is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Security(ingress,
                                    Security.AttackerPosition.LOCAL, Security.PrivilegesRequired.NONE,
                                    Security.EvidenceLevel.REASONED, "src/AppTest.java:test", null),
                            "reasoned with reproduced_test is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Security(ingress,
                                    Security.AttackerPosition.LOCAL, Security.PrivilegesRequired.NONE,
                                    Security.EvidenceLevel.TEST_REPRODUCED, " ", null),
                            "a blank reproduced_test is refused"));
        }

        @Test
        @DisplayName("an analysis finding without a provider is refused")
        void analysisWithoutProvider() {
            assertRefused(analysis().provider(null), "provider is required iff source is analysis or review");
        }

        @Test
        @DisplayName("a review finding without a provider is refused")
        void reviewWithoutProvider() {
            assertRefused(review().provider(null), "provider is required iff source is analysis or review");
        }

        @Test
        @DisplayName("a provider on a finding of another source is refused")
        void providerOnOtherSource() {
            assertRefused(qgate().provider(PROVIDER), "provider is required iff source is analysis or review");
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
        void raisedAtHeadRequired(FindingSourceKind source) {
            var builder = switch (source) {
                case QGATE -> qgate().raisedAtHead(null);
                case CI -> ci().raisedAtHead(null);
                default -> base(source);
            };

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
