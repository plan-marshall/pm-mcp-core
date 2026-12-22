/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Set;


import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.InputScope;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.AnchorRefused;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.Anchored;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.BuildNeutralPort;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.RealizedFootprint;

/**
 * The deterministic verdict-currency algorithm and the anchor obligation (Phase Workflows § Deterministic Verdict
 * Currency Algorithm, § Fail-Closed {@code head_at_completion} Anchor Obligation). One case per verdict, one fixture per
 * input scope, the replaying rebase in both directions, the {@code open_ended} exception over the build-neutral port,
 * the skip basis of every decision and the server-derived anchor.
 */
@EnableGeneratorController
@DisplayName("Verdict currency evaluator")
class VerdictCurrencyEvaluatorTest {

    private static String head() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    private static String path() {
        return Generators.letterStrings(4, 12).next().toLowerCase(Locale.ROOT);
    }

    private static VerdictCurrencyEvaluator evaluator(boolean buildNeutral) {
        return new VerdictCurrencyEvaluator(path -> buildNeutral);
    }

    private static FinalizeStepDescriptor declared(String... globs) {
        return FinalizeFixtures.step("default:declared", 20).headDependent(InputScope.DECLARED, globs).build();
    }

    private static FinalizeStepDescriptor remoteState() {
        return FinalizeFixtures.step("default:ci-verify", 22).headDependent(InputScope.REMOTE_STATE).build();
    }

    private static FinalizeStepDescriptor openEnded() {
        return FinalizeFixtures.step("default:pre-push-quality-gate", 10).headDependent(InputScope.OPEN_ENDED).build();
    }

    private static FinalizeStepDescriptor footprint() {
        return FinalizeFixtures.step("default:simplify", 5).headDependent(InputScope.PLAN_FOOTPRINT).build();
    }

    @Nested
    @DisplayName("the six currency verdicts")
    class Verdicts {

        @Test
        @DisplayName("a missing anchor is stale and its basis records no recorded head")
        void missingAnchorIsStale() {
            var current = head();
            var changed = Set.of(path());

            var decision = evaluator(false).evaluate(declared("src/*.java"), null, current, false, changed,
                    RealizedFootprint.unresolvable());

            assertAll("Missing anchor",
                    () -> assertEquals(CurrencyVerdict.STALE_MISSING_ANCHOR, decision.verdict(),
                            "a missing anchor is the stale verdict"),
                    () -> assertFalse(decision.preserves(), "a stale verdict does not preserve"),
                    () -> assertEquals(CurrencyVerdict.STALE_MISSING_ANCHOR, decision.skipBasis().verdict(),
                            "the skip basis repeats the verdict"),
                    () -> assertNull(decision.skipBasis().hRec(), "a missing anchor records no head"),
                    () -> assertEquals(current, decision.skipBasis().hCur(), "the basis names the current head"),
                    () -> assertEquals(1, decision.skipBasis().changedPathsCount(),
                            "the basis counts the changed paths"));
        }

        @Test
        @DisplayName("an equal head without a replaying rebase is current")
        void equalHeadIsCurrent() {
            var same = head();

            var decision = evaluator(false).evaluate(remoteState(), same, same, false, Set.of(),
                    RealizedFootprint.unresolvable());

            assertAll("Current head",
                    () -> assertEquals(CurrencyVerdict.CURRENT_SAME_HEAD, decision.verdict(),
                            "the equal head is the current verdict"),
                    () -> assertTrue(decision.preserves(), "a current verdict preserves"),
                    () -> assertEquals(same, decision.skipBasis().hRec(), "the basis keeps the recorded head"));
        }

        @Test
        @DisplayName("an unaffected declared input preserves the verdict")
        void unaffectedDeclaredInputPreserves() {
            var recorded = head();
            var current = head();
            var input = path() + ".java";

            var decision = evaluator(false).evaluate(declared(input), recorded, current, false,
                    Set.of("docs/" + path() + ".md"), RealizedFootprint.unresolvable());

            assertAll("Preserved inputs",
                    () -> assertEquals(CurrencyVerdict.PRESERVED_INPUTS_UNAFFECTED, decision.verdict(),
                            "an unaffected input preserves the verdict"),
                    () -> assertTrue(decision.preserves(), "a preserved verdict is a skip"),
                    () -> assertTrue(decision.skipBasis().inputsTouched().isEmpty(),
                            "no input path was touched"));
        }

        @Test
        @DisplayName("a replaying rebase of a remote-state step is stale")
        void replayingRebaseRemoteState() {
            var decision = evaluator(false).evaluate(remoteState(), head(), head(), true,
                    Set.of("upstream/" + path()), RealizedFootprint.unresolvable());

            assertAll("Replaying rebase",
                    () -> assertEquals(CurrencyVerdict.STALE_REBASE_ADVANCED, decision.verdict(),
                            "a remote-state step is stale after a replaying rebase"),
                    () -> assertTrue(decision.reFire(), "the stale verdict re-fires the step"),
                    () -> assertEquals(1, decision.skipBasis().inputsTouched().size(),
                            "the basis lists the changed path"));
        }

        @Test
        @DisplayName("a changed remote-state head is an unscoped stale change")
        void remoteStateHeadChangeIsUnscoped() {
            var decision = evaluator(false).evaluate(remoteState(), head(), head(), false,
                    Set.of(path()), RealizedFootprint.unresolvable());

            assertAll("Unscoped change",
                    () -> assertEquals(CurrencyVerdict.STALE_UNSCOPED_HEAD_CHANGE, decision.verdict(),
                            "a changed remote-state head is stale"),
                    () -> assertFalse(decision.skipBasis().inputsTouched().isEmpty(),
                            "the basis lists the changed paths"));
        }

        @Test
        @DisplayName("a changed declared input is stale with the touched paths")
        void changedDeclaredInputIsStale() {
            var touched = path() + ".java";
            var other = path() + ".txt";

            var decision = evaluator(false).evaluate(declared("*.java"), head(), head(), false,
                    Set.of(touched, other), RealizedFootprint.unresolvable());

            assertAll("Modified inputs",
                    () -> assertEquals(CurrencyVerdict.STALE_INPUTS_MODIFIED, decision.verdict(),
                            "a touched declared input is stale"),
                    () -> assertEquals(List.of(touched), decision.skipBasis().inputsTouched(),
                            "the basis lists only the touched input path"));
        }
    }

    @Nested
    @DisplayName("the four input scopes")
    class InputScopes {

        @Test
        @DisplayName("declared matches the step's globs")
        void declaredMatchesGlobs() {
            var path = "module/" + path() + ".java";

            var decision = evaluator(false).evaluate(declared("module/*.java"), head(), head(), false,
                    Set.of(path), RealizedFootprint.unresolvable());

            assertEquals(CurrencyVerdict.STALE_INPUTS_MODIFIED, decision.verdict(),
                    "a declared glob matches its path");
        }

        @Test
        @DisplayName("plan_footprint resolves to the realized footprint")
        void planFootprintResolvesToRealized() {
            var changed = path();
            var footprint = RealizedFootprint.resolved(List.of(changed));

            var decision = evaluator(false).evaluate(footprint(), head(), head(), false, Set.of(changed),
                    footprint);

            assertAll("Footprint scope",
                    () -> assertEquals(CurrencyVerdict.STALE_INPUTS_MODIFIED, decision.verdict(),
                            "a footprint path changed"),
                    () -> assertEquals(List.of(changed), decision.skipBasis().inputsTouched(),
                            "the touched footprint path is recorded"));
        }

        @Test
        @DisplayName("a plan_footprint path with glob characters matches itself literally")
        void planFootprintMatchesLiteralPaths() {
            var literal = "web/src/routes/[id]/+page.svelte";

            var decision = evaluator(false).evaluate(footprint(), head(), head(), false, Set.of(literal),
                    RealizedFootprint.resolved(List.of(literal, "docs/" + path() + ".md")));

            assertAll("Literal footprint path",
                    () -> assertEquals(CurrencyVerdict.STALE_INPUTS_MODIFIED, decision.verdict(),
                            "a footprint path with glob characters matches literally"),
                    () -> assertEquals(List.of(literal), decision.skipBasis().inputsTouched(),
                            "the touched literal path is recorded"));
        }

        @Test
        @DisplayName("an unresolvable plan_footprint is stale fail-closed")
        void unresolvableFootprintIsStale() {
            var changed = path();

            var decision = evaluator(false).evaluate(footprint(), head(), head(), false, Set.of(changed),
                    RealizedFootprint.unresolvable());

            assertAll("Unresolvable footprint",
                    () -> assertEquals(CurrencyVerdict.STALE_UNSCOPED_HEAD_CHANGE, decision.verdict(),
                            "an unresolvable footprint is stale"),
                    () -> assertEquals(List.of(changed), decision.skipBasis().inputsTouched(),
                            "the changed path is named fail-closed"));
        }

        @Test
        @DisplayName("an open_ended step is current on a build-neutral change")
        void openEndedBuildNeutralIsCurrent() {
            BuildNeutralPort port = EasyMock.createMock(BuildNeutralPort.class);
            var neutral = "docs/" + path() + ".md";
            EasyMock.expect(port.isBuildNeutral(neutral)).andReturn(true);
            EasyMock.replay(port);

            var decision = new VerdictCurrencyEvaluator(port).evaluate(openEnded(), head(), head(), false,
                    Set.of(neutral), RealizedFootprint.unresolvable());

            assertAll("Open-ended build-neutral exception",
                    () -> assertEquals(CurrencyVerdict.PRESERVED_INPUTS_UNAFFECTED, decision.verdict(),
                            "a build-neutral change preserves the open-ended verdict"),
                    () -> assertTrue(decision.skipBasis().inputsTouched().isEmpty(),
                            "a build-neutral change touches no input"));
            EasyMock.verify(port);
        }

        @Test
        @DisplayName("an open_ended step is stale after a replaying rebase of a non-neutral change")
        void openEndedReplayingRebaseIsStale() {
            BuildNeutralPort port = EasyMock.createMock(BuildNeutralPort.class);
            var source = "src/" + path() + ".java";
            EasyMock.expect(port.isBuildNeutral(source)).andReturn(false);
            EasyMock.replay(port);

            var decision = new VerdictCurrencyEvaluator(port).evaluate(openEnded(), head(), head(), true,
                    Set.of(source), RealizedFootprint.unresolvable());

            assertAll("Open-ended replaying rebase",
                    () -> assertEquals(CurrencyVerdict.STALE_REBASE_ADVANCED, decision.verdict(),
                            "a replaying rebase stales the open-ended verdict"),
                    () -> assertEquals(List.of(source), decision.skipBasis().inputsTouched(),
                            "the non-neutral path is recorded"));
            EasyMock.verify(port);
        }

        @Test
        @DisplayName("equal heads with a replaying rebase are stale")
        void equalHeadsWithRebaseIsStale() {
            var same = head();

            var decision = evaluator(false).evaluate(remoteState(), same, same, true, Set.of(),
                    RealizedFootprint.unresolvable());

            assertEquals(CurrencyVerdict.STALE_REBASE_ADVANCED, decision.verdict(),
                    "equal heads with rebase=true are stale");
        }

        @Test
        @DisplayName("mixed neutral and non-neutral paths stale an open_ended step with only the non-neutral touched")
        void mixedNeutralAndNonNeutralPaths() {
            BuildNeutralPort port = EasyMock.createMock(BuildNeutralPort.class);
            var neutral = "docs/" + path() + ".md";
            var source = "src/" + path() + ".java";
            EasyMock.expect(port.isBuildNeutral(neutral)).andReturn(true);
            EasyMock.expect(port.isBuildNeutral(source)).andReturn(false);
            EasyMock.replay(port);

            var decision = new VerdictCurrencyEvaluator(port).evaluate(openEnded(), head(), head(), false,
                    Set.of(neutral, source), RealizedFootprint.unresolvable());

            assertAll("Mixed neutral paths",
                    () -> assertEquals(CurrencyVerdict.STALE_UNSCOPED_HEAD_CHANGE, decision.verdict(),
                            "a non-neutral path stales the open-ended verdict"),
                    () -> assertEquals(List.of(source), decision.skipBasis().inputsTouched(),
                            "only the non-neutral path is recorded touched"));
            EasyMock.verify(port);
        }

        @Test
        @DisplayName("an open_ended step is stale for any non-build-neutral change")
        void openEndedNonNeutralIsStale() {
            BuildNeutralPort port = EasyMock.createMock(BuildNeutralPort.class);
            var source = "src/" + path() + ".java";
            EasyMock.expect(port.isBuildNeutral(source)).andReturn(false);
            EasyMock.replay(port);

            var decision = new VerdictCurrencyEvaluator(port).evaluate(openEnded(), head(), head(), false,
                    Set.of(source), RealizedFootprint.unresolvable());

            assertAll("Open-ended stale change",
                    () -> assertEquals(CurrencyVerdict.STALE_UNSCOPED_HEAD_CHANGE, decision.verdict(),
                            "a non-build-neutral change stales the open-ended verdict"),
                    () -> assertEquals(List.of(source), decision.skipBasis().inputsTouched(),
                            "the non-neutral path is recorded"));
            EasyMock.verify(port);
        }
    }

    @Nested
    @DisplayName("a replaying rebase is decided by the touched inputs")
    class ReplayingRebase {

        @Test
        @DisplayName("an upstream change to a declared input re-fires in the replaying direction")
        void upstreamInputChangeReFires() {
            var input = path() + ".java";

            var decision = evaluator(false).evaluate(declared(input), head(), head(), true, Set.of(input),
                    RealizedFootprint.unresolvable());

            assertEquals(CurrencyVerdict.STALE_INPUTS_MODIFIED, decision.verdict(),
                    "an upstream change to the input re-fires the step");
        }

        @Test
        @DisplayName("an unrelated upstream change preserves in the other direction")
        void unrelatedUpstreamChangePreserves() {
            var input = path() + ".java";

            var decision = evaluator(false).evaluate(declared(input), head(), head(), true,
                    Set.of("upstream/" + path() + ".md"), RealizedFootprint.unresolvable());

            assertEquals(CurrencyVerdict.PRESERVED_INPUTS_UNAFFECTED, decision.verdict(),
                    "an unrelated upstream change preserves the step");
        }

        @Test
        @DisplayName("an unrelated upstream change preserves a plan_footprint step")
        void unrelatedUpstreamChangePreservesFootprint() {
            var input = path() + ".java";

            var decision = evaluator(false).evaluate(footprint(), head(), head(), true,
                    Set.of("upstream/" + path() + ".md"), RealizedFootprint.resolved(List.of(input)));

            assertEquals(CurrencyVerdict.PRESERVED_INPUTS_UNAFFECTED, decision.verdict(),
                    "an unrelated upstream change preserves the footprint step");
        }

        @Test
        @DisplayName("an upstream change to a footprint path re-fires the step")
        void upstreamFootprintChangeReFires() {
            var input = path() + ".java";

            var decision = evaluator(false).evaluate(footprint(), head(), head(), true, Set.of(input),
                    RealizedFootprint.resolved(List.of(input)));

            assertEquals(CurrencyVerdict.STALE_INPUTS_MODIFIED, decision.verdict(),
                    "an upstream change to a footprint path re-fires the step");
        }
    }

    @Nested
    @DisplayName("the anchor obligation")
    class AnchorObligation {

        @Test
        @DisplayName("a done of a head-dependent step adopts the server-derived head")
        void doneAdoptsServerDerivedHead() {
            var derived = head();

            var result = VerdictCurrencyEvaluator.requireCompletionAnchor(remoteState(), "done", () -> derived);

            var anchored = assertInstanceOf(Anchored.class, result, "a valid derived head is admitted");
            assertEquals(derived, anchored.headAtCompletion(), "the anchored completion carries the derived head");
        }

        @Test
        @DisplayName("a done without a derived head is refused missing_head_at_completion")
        void doneWithoutHeadIsRefused() {
            var result = VerdictCurrencyEvaluator.requireCompletionAnchor(remoteState(), "done", () -> null);

            var refused = assertInstanceOf(AnchorRefused.class, result, "an absent derived head is refused");
            assertAll("Missing anchor refusal",
                    () -> assertEquals(VerdictCurrencyEvaluator.MISSING_HEAD_AT_COMPLETION, refused.code(),
                            "the refusal code is missing_head_at_completion"),
                    () -> assertTrue(refused.detail().contains("ci-verify"),
                            "the refusal names the head-dependent step"));
        }

        @Test
        @DisplayName("a short, non-hex or wrong-length derived head is refused and a 64-digit head admitted")
        void malformedDerivedHeadIsRefused() {
            var shortHead = Generators.strings("0123456789abcdef", 7, 7).next();
            var nonHexHead = Generators.strings("ghijklmnopqrstuv", 40, 40).next();
            var wrongLengthHead = Generators.strings("0123456789abcdef", 41, 41).next();
            var longHead = Generators.strings("0123456789abcdef", 64, 64).next();

            var shortResult = VerdictCurrencyEvaluator.requireCompletionAnchor(remoteState(), "done", () -> shortHead);
            var nonHexResult = VerdictCurrencyEvaluator.requireCompletionAnchor(remoteState(), "done",
                    () -> nonHexHead);
            var wrongResult = VerdictCurrencyEvaluator.requireCompletionAnchor(remoteState(), "done",
                    () -> wrongLengthHead);
            var longResult = VerdictCurrencyEvaluator.requireCompletionAnchor(remoteState(), "done", () -> longHead);

            assertAll("Malformed and long derived heads",
                    () -> assertInstanceOf(AnchorRefused.class, shortResult, "a short derived head is refused"),
                    () -> assertInstanceOf(AnchorRefused.class, nonHexResult, "a non-hex derived head is refused"),
                    () -> assertInstanceOf(AnchorRefused.class, wrongResult,
                            "a wrong-length derived head is refused"),
                    () -> assertEquals(longHead, assertInstanceOf(Anchored.class, longResult,
                                    "a 64-digit derived head is admitted").headAtCompletion(),
                            "the 64-digit derived head is carried unchanged"));
        }

        @Test
        @DisplayName("a failed outcome and a non-head-dependent step need no head")
        void otherCompletionNeedsNoHead() {
            var failed = VerdictCurrencyEvaluator.requireCompletionAnchor(remoteState(), "failed", () -> null);
            var plain = VerdictCurrencyEvaluator.requireCompletionAnchor(
                    FinalizeFixtures.step("default:push", 11).build(), "done", () -> null);

            assertAll("No head required",
                    () -> assertNull(assertInstanceOf(Anchored.class, failed, "a failed outcome is admitted")
                            .headAtCompletion(), "a failed outcome carries no head"),
                    () -> assertNull(assertInstanceOf(Anchored.class, plain, "a plain step is admitted")
                            .headAtCompletion(), "a non-head-dependent step carries no head"));
        }
    }

    @Nested
    @DisplayName("the fnmatch glob dialect")
    class Globs {

        @Test
        @DisplayName("matches a bare basename at any depth and an explicit path whole")
        void matchesBasenameAndWholePath() {
            assertAll("Glob matching",
                    () -> assertTrue(VerdictCurrencyEvaluator.fnmatch("a/b/Foo.java", "Foo.java"),
                            "a bare basename matches at any depth"),
                    () -> assertTrue(VerdictCurrencyEvaluator.fnmatch("a/b/Foo.java", "a/*/Foo.java"),
                            "a star spans path segments"),
                    () -> assertTrue(VerdictCurrencyEvaluator.fnmatch("a/b/Foo.java", "a/b/Fo?.java"),
                            "a question mark matches one character"),
                    () -> assertTrue(VerdictCurrencyEvaluator.fnmatch("a/b/Foo.java", "a/b/[FG]oo.java"),
                            "a bracket class matches one character"),
                    () -> assertFalse(VerdictCurrencyEvaluator.fnmatch("a/b/Foo.java", "a/b/[!F]oo.java"),
                            "a negated class refuses the excluded character"),
                    () -> assertFalse(VerdictCurrencyEvaluator.fnmatch("a/b/Foo.java", "a/b/Bar.java"),
                            "a different name does not match"));
        }

        @Test
        @DisplayName("an escaped literal character matches itself")
        void escapedLiteralMatches() {
            assertAll("Escaped glob characters",
                    () -> assertTrue(VerdictCurrencyEvaluator.fnmatch("a", "\\a"),
                            "an escaped literal character matches itself"),
                    () -> assertTrue(VerdictCurrencyEvaluator.fnmatch("a?b", "a\\?b"),
                            "an escaped question mark matches a literal question mark"),
                    () -> assertFalse(VerdictCurrencyEvaluator.fnmatch("ab", "a\\?b"),
                            "an escaped question mark matches no other character"));
        }

        @Test
        @DisplayName("a leading literal bracket in a class matches directly or under negation")
        void leadingLiteralBracketMatches() {
            assertAll("Leading bracket in a class",
                    () -> assertTrue(VerdictCurrencyEvaluator.fnmatch("src/]file.java", "src/[]]file.java"),
                            "a bracket class matches a leading literal bracket"),
                    () -> assertTrue(VerdictCurrencyEvaluator.fnmatch("src/a.java", "src/[!]]*.java"),
                            "a negated bracket class matches another character"),
                    () -> assertFalse(VerdictCurrencyEvaluator.fnmatch("src/]a.java", "src/[!]]*.java"),
                            "a negated bracket class rejects its literal bracket"),
                    () -> assertTrue(VerdictCurrencyEvaluator.fnmatch("src/[file.java", "src/[[]file.java"),
                            "a bracket class containing a literal bracket validates"));
        }

        @Test
        @DisplayName("refuses a blank or unclosed glob")
        void refusesMalformedGlob() {
            assertAll("Malformed glob",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> VerdictCurrencyEvaluator.fnmatch("a", " "), "a blank glob is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> VerdictCurrencyEvaluator.fnmatch("a", "a/[bc"), "an unclosed class is refused"));
        }
    }

    @Test
    @DisplayName("every currency verdict name is accepted by the persisted skip basis")
    void verdictNamesMatchPersistedVocabulary() {
        var current = head();
        for (var verdict : CurrencyVerdict.values()) {
            assertDoesNotThrow(() -> new StepRecord.SkipBasis(verdict.name(), null, current, 0, List.of()),
                    "the persisted skip basis accepts every currency verdict");
        }
    }

    @Test
    @DisplayName("a non-head-dependent step is refused and an invalid current head is refused")
    void refusesNonHeadDependentStepAndBadHead() {
        var plain = FinalizeFixtures.step("default:push", 3).build();
        var remote = remoteState();
        var current = head();
        var malformed = "short";
        var noChanges = Set.<String>of();
        var unresolved = RealizedFootprint.unresolvable();
        var evaluator = evaluator(false);

        assertAll("Refusals",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> evaluator.evaluate(plain, current, current, false, noChanges, unresolved),
                        "a non-head-dependent step is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> evaluator.evaluate(remote, current, malformed, false, noChanges, unresolved),
                        "a malformed current head is refused"));
    }
}
