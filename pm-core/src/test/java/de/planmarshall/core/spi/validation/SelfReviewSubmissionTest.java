/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi.validation;

import static de.planmarshall.core.spi.validation.ValidationFixtures.criterion;
import static de.planmarshall.core.spi.validation.ValidationFixtures.intent;
import static de.planmarshall.core.spi.validation.ValidationFixtures.intentWithoutConstraints;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.Accepted;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.ConflictItem;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.CriterionItem;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.CriterionResult;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.Outcome;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.Refused;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.UnclaimedItem;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.UnclaimedKind;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.IntentRecord.CriterionKind;
import de.planmarshall.core.store.IntentRecord.VerifiedBy;
import de.planmarshall.core.testing.generators.CoreGenerators;

@EnableGeneratorController
@DisplayName("The self-review's submission of criteria, unclaimed and conflicts")
class SelfReviewSubmissionTest {

    // static: arbitrary non-blank evidence and reasons, only checked for presence.
    private static final String EVIDENCE = Generators.letterStrings(5, 30).next();
    private static final String REASON = Generators.letterStrings(5, 30).next();
    private static final Set<String> NO_OWN_CALLS = Set.of();

    @BeforeEach
    void reseedFixtures() {
        ValidationFixtures.reseed();
    }

    @Test
    @DisplayName("the fixture hub refuses a read before its reseed")
    void unseededHubRefused() {
        ValidationFixtures.clearFixtures();

        var refusal = assertThrows(IllegalStateException.class, ValidationFixtures::intent,
                "an unseeded hub refuses an intent record");

        assertTrue(refusal.getMessage().contains("call ValidationFixtures.reseed()"),
                "the refusal names the missing reseed");
    }

    @Nested
    @DisplayName("The criteria row: one item per criterion, judged once")
    class Criteria {

        @Test
        @DisplayName("a clean submission is accepted and the round is clean")
        void cleanSubmissionIsClean() {
            var accepted = assertInstanceOf(Accepted.class, validate(clean()),
                    "the clean submission over both criteria is accepted");

            assertEquals(RoundOutcome.CLEAN, accepted.outcome(), "the round outcome is clean");
            assertTrue(accepted.outcome().clean(), "a clean outcome counts as clean");
        }

        @Test
        @DisplayName("a submission that omits a criterion is refused, naming it")
        void omittedCriterionIsRefused() {
            var withoutFirst = assertInstanceOf(Refused.class,
                    validate(new SelfReviewSubmission(List.of(met("AC-2")), List.of(), null)),
                    "omitting the criterion AC-1 is refused");
            assertTrue(withoutFirst.detail().contains("AC-1"), "the refusal names the omitted AC-1");

            var withoutSecond = assertInstanceOf(Refused.class,
                    validate(new SelfReviewSubmission(List.of(met("AC-1")), List.of(), null)),
                    "omitting the criterion AC-2 is refused");
            assertTrue(withoutSecond.detail().contains("AC-2"), "the refusal names the omitted AC-2");
        }

        @Test
        @DisplayName("a criterion judged twice is refused, naming it")
        void duplicateCriterionIsRefused() {
            var refused = assertInstanceOf(Refused.class,
                    validate(withCriteria(met("AC-1"), met("AC-1"), met("AC-2"))),
                    "judging the criterion AC-1 twice is refused");

            assertTrue(refused.detail().contains("AC-1"), "the refusal names the duplicate AC-1");
        }

        @Test
        @DisplayName("a criterion the record does not hold is refused, naming it")
        void unknownCriterionIsRefused() {
            var refused = assertInstanceOf(Refused.class,
                    validate(withCriteria(met("AC-1"), met("AC-2"), met("AC-9"))),
                    "a criterion the record does not hold is refused");

            assertTrue(refused.detail().contains("AC-9"), "the refusal names the unknown AC-9");
        }

        @Test
        @DisplayName("a met criterion without evidence is refused, naming it")
        void metWithoutEvidenceIsRefused() {
            var refused = assertInstanceOf(Refused.class, validate(withCriteria(
                    new CriterionItem("AC-1", CriterionResult.MET, " ", null), met("AC-2"))),
                    "a met criterion without evidence is refused");

            assertTrue(refused.detail().contains("AC-1"), "the refusal names the evidence-less AC-1");
        }

        @Test
        @DisplayName("a not_verified criterion without a reason is refused, naming it")
        void notVerifiedWithoutReasonIsRefused() {
            var refused = assertInstanceOf(Refused.class, validate(withCriteria(
                    new CriterionItem("AC-1", CriterionResult.NOT_VERIFIED, null, null), met("AC-2"))),
                    "a not_verified criterion without a reason is refused");

            assertTrue(refused.detail().contains("AC-1"), "the refusal names the reason-less AC-1");
        }

        @ParameterizedTest(name = "{0}, reason ''{1}''")
        // the reason code is the contract; its text follows a separator
        @CsvSource({"MET,two_readings", "UNMET,two_readings", "MET,two_readings: strict or lenient",
                "UNMET,' two_readings (strict or lenient)'", "MET,Two_Readings", "MET,`two_readings`",
                "UNMET,(two_readings)", "UNMET,two readings: strict or lenient", "MET,'\u00a0two_readings'"})
        @DisplayName("a met or unmet criterion with the reason two_readings is refused, naming it")
        void twoReadingsAreNeverJudged(CriterionResult result, String reason) {
            var refused = assertInstanceOf(Refused.class, validate(withCriteria(
                    new CriterionItem("AC-1", result, EVIDENCE, reason), met("AC-2"))),
                    "a judged criterion with two readings is refused");

            assertAll("the refusal of the judged criterion",
                    () -> assertEquals("invalid_link_args", refused.code(), "the refusal carries its code"),
                    () -> assertTrue(refused.detail().contains("AC-1"), "the refusal names the criterion"),
                    () -> assertTrue(refused.detail().contains("two_readings"), "the refusal names the reason"));
        }

        @Test
        @DisplayName("the reason two_readings on not_verified is accepted, and another reason on unmet too")
        void twoReadingsOnNotVerified() {
            var unverified = assertInstanceOf(Accepted.class, validate(withCriteria(new CriterionItem("AC-1",
                    CriterionResult.NOT_VERIFIED, null, "two_readings: " + REASON), met("AC-2"))),
                    "two readings leave a criterion not verified");
            var unmet = assertInstanceOf(Accepted.class, validate(withCriteria(new CriterionItem("AC-1",
                    CriterionResult.UNMET, null, "two_readings_were_checked"), met("AC-2"))),
                    "another reason that starts alike is accepted");

            assertAll("the outcomes",
                    () -> assertEquals(RoundOutcome.CLEAN_UNVERIFIED, unverified.outcome(),
                            "the round is clean but unverified"),
                    () -> assertEquals(RoundOutcome.FINDINGS, unmet.outcome(), "the unmet criterion is a finding"));
        }

        @Test
        @DisplayName("a submission without the criteria list is refused")
        void absentCriteriaIsRefused() {
            var refused = assertInstanceOf(Refused.class,
                    validate(new SelfReviewSubmission(null, List.of(), null)),
                    "without the criteria list the submission is refused");

            assertTrue(refused.detail().contains("criteria"), "the refusal names the missing criteria list");
        }

        @Test
        @DisplayName("a record without constraints accepts the criteria-only submission")
        void recordWithoutConstraintsIsAccepted() {
            var withoutConstraints = intentWithoutConstraints(
                    criterion("AC-1", CriterionKind.NEW, VerifiedBy.TEST));

            var accepted = assertInstanceOf(Accepted.class, SelfReviewSubmission.validate(
                            withCriteria(met("AC-1")), withoutConstraints, NO_OWN_CALLS),
                    "a record without constraints accepts the submission");

            assertEquals(RoundOutcome.CLEAN, accepted.outcome(), "the criteria-only round is clean");
        }
    }

    @Nested
    @DisplayName("The unclaimed row: required, may be empty, each with its severity")
    class Unclaimed {

        @Test
        @DisplayName("a submission without the unclaimed list is refused")
        void absentUnclaimedIsRefused() {
            var refused = assertInstanceOf(Refused.class,
                    validate(new SelfReviewSubmission(List.of(met("AC-1"), met("AC-2")), null, null)),
                    "without the unclaimed list the submission is refused");

            assertTrue(refused.detail().contains("unclaimed"), "the refusal names the missing unclaimed list");
        }

        @Test
        @DisplayName("an empty unclaimed list states that none was found")
        void emptyUnclaimedStatesNoneFound() {
            var accepted = assertInstanceOf(Accepted.class,
                    validate(new SelfReviewSubmission(List.of(met("AC-1"), met("AC-2")), List.of(), null)),
                    "an empty unclaimed list is accepted as none found");

            assertEquals(RoundOutcome.CLEAN, accepted.outcome(), "an empty unclaimed list keeps the round clean");
        }

        @Test
        @DisplayName("an unclaimed behaviour without a severity is refused, naming its file")
        void unclaimedWithoutSeverityIsRefused() {
            var file = "pm-core/src/main/java/de/planmarshall/core/Example.java";
            var refused = assertInstanceOf(Refused.class, validate(new SelfReviewSubmission(
                    List.of(met("AC-1"), met("AC-2")),
                    List.of(new UnclaimedItem(file, "changes a default", UnclaimedKind.CHANGES_DEFAULT, null)), null)),
                    "an unclaimed behaviour without a severity is refused");

            assertTrue(refused.detail().contains(file), "the refusal names the severity-less file");
        }

        @Test
        @DisplayName("an unclaimed behaviour without a file is refused")
        void unclaimedWithoutFileIsRefused() {
            var refused = assertInstanceOf(Refused.class, validate(new SelfReviewSubmission(
                    List.of(met("AC-1"), met("AC-2")),
                    List.of(new UnclaimedItem(" ", "changes a default", UnclaimedKind.CHANGES_DEFAULT,
                            Severity.MINOR)), null)),
                    "an unclaimed behaviour without a file is refused");

            assertTrue(refused.detail().contains("file"), "the refusal says the unclaimed item has no file");
        }

        @Test
        @DisplayName("an unclaimed behaviour without an effect is refused, naming its file")
        void unclaimedWithoutEffectIsRefused() {
            var file = "pm-core/src/main/java/de/planmarshall/core/Example.java";
            var refused = assertInstanceOf(Refused.class, validate(new SelfReviewSubmission(
                    List.of(met("AC-1"), met("AC-2")),
                    List.of(new UnclaimedItem(file, " ", UnclaimedKind.OTHER, Severity.MINOR)), null)),
                    "an unclaimed behaviour without an effect is refused");

            assertTrue(refused.detail().contains(file), "the refusal names the effect-less file");
        }

        private static SelfReviewSubmission unclaimed(UnclaimedKind kind, Severity severity) {
            return new SelfReviewSubmission(List.of(met("AC-1"), met("AC-2")), List.of(new UnclaimedItem(
                    CoreGenerators.lowerCaseWords(3, 12).next() + ".java", EVIDENCE, kind, severity)), null);
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = UnclaimedKind.class, names = "OTHER", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("an effect on data, a default or existing callers is a finding at every severity")
        void blockingEffectIsAFinding(UnclaimedKind kind) {
            for (var severity : Severity.values()) {
                var submission = unclaimed(kind, severity);

                var accepted = assertInstanceOf(Accepted.class, validate(submission),
                        "an unclaimed behaviour with its kind is accepted");

                assertAll("the blocking effect at " + severity,
                        () -> assertEquals(RoundOutcome.FINDINGS, accepted.outcome(),
                                "the effect makes the round findings"),
                        () -> assertEquals(List.of(), submission.listedUnclaimed(),
                                "a finding is not listed a second time"),
                        () -> assertEquals(severity, submission.unclaimed().getFirst().severity(),
                                "the finding keeps the submitted severity"));
            }
        }

        @Test
        @DisplayName("every other effect is no finding, keeps the round clean and is listed")
        void otherEffectIsListed() {
            var submission = unclaimed(UnclaimedKind.OTHER, Severity.BLOCKER);

            var accepted = assertInstanceOf(Accepted.class, validate(submission),
                    "an unclaimed behaviour of another effect is accepted");

            assertAll("the other effect",
                    () -> assertEquals(RoundOutcome.CLEAN, accepted.outcome(), "the round stays clean"),
                    () -> assertEquals(submission.unclaimed(), submission.listedUnclaimed(),
                            "the behaviour is listed for the body"));
        }

        @Test
        @DisplayName("an unclaimed behaviour without a kind is refused, naming its file")
        void unclaimedWithoutKindIsRefused() {
            var submission = unclaimed(null, Severity.MINOR);

            var refused = assertInstanceOf(Refused.class, validate(submission),
                    "an unclaimed behaviour without a kind is refused");

            assertAll("the refusal of the missing kind",
                    () -> assertEquals("invalid_link_args", refused.code(), "the refusal carries its code"),
                    () -> assertTrue(refused.detail().contains(submission.unclaimed().getFirst().file()),
                            "the refusal names the file"),
                    () -> assertTrue(refused.detail().contains("kind"), "the refusal names the missing kind"));
        }

        @Test
        @DisplayName("the kinds carry their names of the specification (wire names)")
        void wireNames() {
            assertEquals(List.of("rewrites_data", "changes_default", "changes_callers", "other"),
                    Arrays.stream(UnclaimedKind.values()).map(UnclaimedKind::wireName).toList(),
                    "the kinds are the closed set of the submission");
        }
    }

    @Nested
    @DisplayName("The conflicts row: optional, each naming a held record and a severity")
    class Conflicts {

        @ParameterizedTest
        @ValueSource(strings = {"CN-1", "NG-1", "DC-1"})
        @DisplayName("a conflict against a held record is accepted and makes the round findings")
        void heldRecordConflictIsAccepted(String item) {
            var accepted = assertInstanceOf(Accepted.class,
                    validate(withConflict(new ConflictItem(item, "works against it", Severity.MAJOR))),
                    "a conflict against a held record is accepted");

            assertEquals(RoundOutcome.FINDINGS, accepted.outcome(), "a conflict makes the round findings");
        }

        @Test
        @DisplayName("a submission without conflicts states that none was found")
        void absentConflictsStatesNoneFound() {
            var accepted = assertInstanceOf(Accepted.class,
                    validate(new SelfReviewSubmission(List.of(met("AC-1"), met("AC-2")), List.of(), null)),
                    "a submission without conflicts is accepted as none found");

            assertEquals(RoundOutcome.CLEAN, accepted.outcome(), "no conflict keeps the round clean");
        }

        @Test
        @DisplayName("a conflict naming an item the records do not hold is refused, naming it")
        void unknownRecordConflictIsRefused() {
            var refused = assertInstanceOf(Refused.class,
                    validate(withConflict(new ConflictItem("CN-9", "works against it", Severity.MAJOR))),
                    "a conflict against an unknown constraint is refused");

            assertTrue(refused.detail().contains("CN-9"), "the refusal names the unknown CN-9");
        }

        @Test
        @DisplayName("a conflict naming a criterion is refused, naming it")
        void criterionConflictIsRefused() {
            var refused = assertInstanceOf(Refused.class,
                    validate(withConflict(new ConflictItem("AC-1", "works against it", Severity.MAJOR))),
                    "a criterion is no record a conflict may name");

            assertTrue(refused.detail().contains("AC-1"), "the refusal names the criterion AC-1");
        }

        @Test
        @DisplayName("a conflict without a record is refused")
        void conflictWithoutRecordIsRefused() {
            var refused = assertInstanceOf(Refused.class,
                    validate(withConflict(new ConflictItem(" ", "works against it", Severity.MAJOR))),
                    "a conflict without a record is refused");

            assertTrue(refused.detail().contains("record"), "the refusal says the conflict names no record");
        }

        @Test
        @DisplayName("a conflict naming an own call in the given set is accepted")
        void ownCallConflictInTheSetIsAccepted() {
            var submission = withConflict(new ConflictItem("D-3", "works against it", Severity.MAJOR));

            var accepted = assertInstanceOf(Accepted.class,
                    SelfReviewSubmission.validate(submission, intentRecord(), Set.of("D-3")),
                    "an own call the given set holds is accepted");
            assertEquals(RoundOutcome.FINDINGS, accepted.outcome(), "the own-call conflict makes the round findings");
        }

        @Test
        @DisplayName("a conflict naming an own call the given set does not hold is refused")
        void ownCallConflictNotInTheSetIsRefused() {
            var refused = assertInstanceOf(Refused.class,
                    validate(withConflict(new ConflictItem("D-3", "works against it", Severity.MAJOR))),
                    "an own call no record holds is refused");

            assertTrue(refused.detail().contains("D-3"), "the refusal names the unknown own call D-3");
        }

        @Test
        @DisplayName("a conflict without a severity is refused, naming its record")
        void conflictWithoutSeverityIsRefused() {
            var refused = assertInstanceOf(Refused.class,
                    validate(withConflict(new ConflictItem("CN-1", "works against it", null))),
                    "a conflict without a severity is refused");

            assertTrue(refused.detail().contains("CN-1"), "the refusal names the severity-less CN-1");
        }

        @Test
        @DisplayName("a conflict without the change it opposes is refused, naming its record")
        void conflictWithoutAgainstIsRefused() {
            var refused = assertInstanceOf(Refused.class,
                    validate(withConflict(new ConflictItem("CN-1", " ", Severity.MAJOR))),
                    "a conflict without its against text is refused");

            assertTrue(refused.detail().contains("CN-1"), "the refusal names the against-less CN-1");
        }
    }

    @Nested
    @DisplayName("The round outcome derived from the new shape")
    class Outcomes {

        @Test
        @DisplayName("one not_verified criterion makes the round clean_unverified")
        void notVerifiedIsCleanUnverified() {
            var accepted = assertInstanceOf(Accepted.class,
                    validate(withCriteria(met("AC-1"),
                            notVerified("AC-2", SelfReviewSubmission.TWO_READINGS + ": " + REASON))),
                    "a not_verified criterion keeps the submission accepted");

            assertEquals(RoundOutcome.CLEAN_UNVERIFIED, accepted.outcome(),
                    "the round outcome is clean_unverified");
            assertTrue(accepted.outcome().clean(), "a clean_unverified round continues like clean");
        }

        @Test
        @DisplayName("an unmet criterion makes the round findings")
        void unmetIsFindings() {
            var accepted = assertInstanceOf(Accepted.class,
                    validate(withCriteria(unmet("AC-1"), met("AC-2"))),
                    "an unmet criterion keeps the submission accepted");

            assertEquals(RoundOutcome.FINDINGS, accepted.outcome(), "the round outcome is findings");
            assertFalse(accepted.outcome().clean(), "a findings round is not clean");
        }

        @Test
        @DisplayName("the wire names of the results and the outcomes are the contract")
        void wireNamesAreTheContract() {
            assertAll("wire names",
                    () -> assertEquals("met", CriterionResult.MET.wireName(), "the met wire name is pinned"),
                    () -> assertEquals("unmet", CriterionResult.UNMET.wireName(), "the unmet wire name is pinned"),
                    () -> assertEquals("not_verified", CriterionResult.NOT_VERIFIED.wireName(),
                            "the not_verified wire name is pinned"),
                    () -> assertEquals("clean", RoundOutcome.CLEAN.wireName(), "the clean wire name is pinned"),
                    () -> assertEquals("clean_unverified", RoundOutcome.CLEAN_UNVERIFIED.wireName(),
                            "the clean_unverified wire name is pinned"),
                    () -> assertEquals("findings", RoundOutcome.FINDINGS.wireName(),
                            "the findings wire name is pinned"));
        }

        @Test
        @DisplayName("a clean and a clean_unverified half combine to clean_unverified, never clean")
        void combinationTakesTheWeakerOutcome() {
            assertEquals(RoundOutcome.CLEAN_UNVERIFIED, RoundOutcome.CLEAN.combine(RoundOutcome.CLEAN_UNVERIFIED),
                    "a clean_unverified half never combines to clean");
            assertEquals(RoundOutcome.CLEAN_UNVERIFIED, RoundOutcome.CLEAN_UNVERIFIED.combine(RoundOutcome.CLEAN),
                    "the weaker outcome wins in either order");
            assertEquals(RoundOutcome.FINDINGS, RoundOutcome.CLEAN_UNVERIFIED.combine(RoundOutcome.FINDINGS),
                    "a findings half wins over clean_unverified");
        }

        @Test
        @DisplayName("every refusal carries the invalid_link_args code")
        void refusalCarriesInvalidLinkArgs() {
            var refused = assertInstanceOf(Refused.class, validate(withCriteria(met("AC-1"))),
                    "a submission omitting AC-2 is refused");

            assertEquals(SelfReviewSubmission.INVALID_LINK_ARGS, refused.code(),
                    "the refusal is the invalid_link_args of the submission");
        }
    }

    private static Outcome validate(SelfReviewSubmission submission) {
        return SelfReviewSubmission.validate(submission, intentRecord(), NO_OWN_CALLS);
    }

    private static SelfReviewSubmission clean() {
        return new SelfReviewSubmission(List.of(met("AC-1"), met("AC-2")), List.of(), null);
    }

    private static SelfReviewSubmission withCriteria(CriterionItem... criteria) {
        return new SelfReviewSubmission(List.of(criteria), List.of(), null);
    }

    private static SelfReviewSubmission withConflict(ConflictItem conflict) {
        return new SelfReviewSubmission(List.of(met("AC-1"), met("AC-2")), List.of(), List.of(conflict));
    }

    private static CriterionItem met(String id) {
        return new CriterionItem(id, CriterionResult.MET, EVIDENCE, null);
    }

    private static CriterionItem unmet(String id) {
        return new CriterionItem(id, CriterionResult.UNMET, null, null);
    }

    private static CriterionItem notVerified(String id, String reason) {
        return new CriterionItem(id, CriterionResult.NOT_VERIFIED, null, reason);
    }

    private static IntentRecord intentRecord() {
        return intent(criterion("AC-1", CriterionKind.NEW, VerifiedBy.TEST),
                criterion("AC-2", CriterionKind.UNCHANGED, VerifiedBy.TEST));
    }
}
