/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.core.role.RoleValidationReason;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.model.AvailabilityGuard;
import de.planmarshall.workflow.model.QualificationLookup;

/**
 * The per-declaration availability and validation check of a quorum (Model Work § Decision Declarations; deliverable 1):
 * every refusal names its declaration and its role, the model identity refuses two listed roles of one model, and a
 * declaration whose roles are read-only, qualified, available and on different models passes.
 */
@EnableGeneratorController
@DisplayName("Quorum availability")
class QuorumAvailabilityTest {

    private static final String SITE = "adjudicate.decisions";
    private static final String DECLARATION = "decide approach -> quorum(quorum-a, quorum-b, 90)";
    private static final String MODEL_A = "model-" + CoreGenerators.lowerCaseWords(3, 12).next();
    private static final String MODEL_B = "model-" + CoreGenerators.lowerCaseWords(3, 12).next();

    private static QuorumAvailability.Result check(DecisionDeclaration declaration,
            RoleResolver resolver, QualificationLookup lookup,
            AvailabilityGuard guard) {
        return QuorumAvailability.check("approach", declaration, resolver, lookup, guard, SITE);
    }

    private static QuorumAvailability.Refusal refusal(QuorumAvailability.Result result) {
        var refused = assertInstanceOf(QuorumAvailability.Refused.class, result,
                "the declaration check should refuse");
        return refused.refusal();
    }

    private static Map<String, EffectiveRole> pair(EffectiveRole first, EffectiveRole second) {
        return Map.of(first.artifact().name(), first, second.artifact().name(), second);
    }

    @Nested
    @DisplayName("Matched control")
    class MatchedControl {

        @Test
        @DisplayName("an ask declaration lists no role and a passing quorum lists its roles in order")
        void passingControl() {
            var resolver = QuorumFixtures.resolver(pair(QuorumFixtures.readOnly("quorum-a", MODEL_A),
                    QuorumFixtures.readOnly("quorum-b", MODEL_B)));
            var ask = new DecisionDeclaration.Ask(
                    new SourceLocation("adjudicate-decisions.pmwf", 16, 1));
            var quorum = QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90);

            var askResult = check(ask, resolver, QuorumFixtures.qualified(), QuorumFixtures.noGuard());
            var quorumResult = check(quorum, resolver, QuorumFixtures.qualified(), QuorumFixtures.noGuard());

            assertAll("The passing declarations pass the check",
                    () -> assertInstanceOf(QuorumAvailability.Ask.class, askResult,
                            "an ask declaration is no quorum check"),
                    () -> assertTrue(askResult.listedRoles().isEmpty(), "an ask declaration lists no role"),
                    () -> assertInstanceOf(QuorumAvailability.Available.class, quorumResult,
                            "a valid quorum is available"),
                    () -> assertEquals(List.of("quorum-a", "quorum-b"),
                            quorumResult.listedRoles().orElseThrow().stream()
                                    .map(QuorumAvailability.ListedRole::name).toList(),
                            "the listed roles keep their declared order"));
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("an undefined role is quorum_invalid and names the declaration and the role")
        void undefinedRoleIsQuorumInvalid() {
            var quorum = QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90);
            var resolver = QuorumFixtures.resolverOf(QuorumFixtures.readOnly("quorum-a", MODEL_A));

            var refusal = refusal(check(quorum, resolver, QuorumFixtures.qualified(), QuorumFixtures.noGuard()));

            assertAll("An undefined role is quorum_invalid",
                    () -> assertEquals(QuorumAvailability.QUORUM_INVALID, refusal.reason(),
                            "the reason should be quorum_invalid"),
                    () -> assertEquals(DECLARATION, refusal.declaration(),
                            "the refusal names the declaration"),
                    () -> assertTrue(refusal.detail().contains("quorum-b"),
                            "the refusal detail names the role"));
        }

        @Test
        @DisplayName("a role on a harness that is not eligible is unavailable, not invalid")
        void harnessEligibilityIsUnavailable() {
            var quorum = QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90);
            RoleResolver resolver = createMock(RoleResolver.class);
            expect(resolver.resolve("quorum-a"))
                    .andReturn(new RoleResolution.Defined(QuorumFixtures.readOnly("quorum-a", MODEL_A)))
                    .anyTimes();
            expect(resolver.resolve("quorum-b"))
                    .andReturn(new RoleResolution.Undefined("quorum-b", RoleValidationReason.HARNESS_NOT_ELIGIBLE,
                            "the harness is not eligible for workers"))
                    .anyTimes();
            replay(resolver);

            var refusal = refusal(check(quorum, resolver, QuorumFixtures.qualified(), QuorumFixtures.noGuard()));

            assertAll("A harness eligibility refusal is unavailable",
                    () -> assertEquals(QuorumAvailability.ROLE_UNAVAILABLE, refusal.reason(),
                            "the reason should be role_unavailable"),
                    () -> assertEquals(DECLARATION, refusal.declaration(),
                            "the refusal names the declaration"));
        }

        @Test
        @DisplayName("a role whose harness is unknown is unavailable rather than invalid")
        void harnessUnknownIsUnavailable() {
            var quorum = QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90);
            RoleResolver resolver = createMock(RoleResolver.class);
            expect(resolver.resolve("quorum-a"))
                    .andReturn(new RoleResolution.Defined(QuorumFixtures.readOnly("quorum-a", MODEL_A)))
                    .anyTimes();
            expect(resolver.resolve("quorum-b"))
                    .andReturn(new RoleResolution.Undefined("quorum-b", RoleValidationReason.HARNESS_UNKNOWN,
                            "no harness profile has the harness"))
                    .anyTimes();
            replay(resolver);

            var refusal = refusal(check(quorum, resolver, QuorumFixtures.qualified(), QuorumFixtures.noGuard()));

            assertEquals(QuorumAvailability.ROLE_UNAVAILABLE, refusal.reason(),
                    "an unknown harness should be role_unavailable");
        }

        @Test
        @DisplayName("each listed role is resolved once for all inspection stages")
        void eachRoleResolvedOnce() {
            var quorum = QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90);
            RoleResolver resolver = createMock(RoleResolver.class);
            expect(resolver.resolve("quorum-a"))
                    .andReturn(new RoleResolution.Defined(QuorumFixtures.readOnly("quorum-a", MODEL_A))).once();
            expect(resolver.resolve("quorum-b"))
                    .andReturn(new RoleResolution.Undefined("quorum-b", RoleValidationReason.HARNESS_NOT_ELIGIBLE,
                            "the harness is not eligible for workers")).once();
            replay(resolver);

            var refusal = refusal(check(quorum, resolver, QuorumFixtures.qualified(), QuorumFixtures.noGuard()));

            assertAll("One resolution determines validation, availability and task membership",
                    () -> assertEquals(QuorumAvailability.ROLE_UNAVAILABLE, refusal.reason(),
                            "the harness eligibility refusal is unavailable"),
                    () -> verify(resolver));
        }

        @Test
        @DisplayName("a role that is not read_only is quorum_invalid")
        void nonReadOnlyRoleIsQuorumInvalid() {
            var quorum = QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90);
            var resolver = QuorumFixtures.resolverOf(QuorumFixtures.readOnly("quorum-a", MODEL_A),
                    QuorumFixtures.role("quorum-b", RoleClass.WRITER, RoleForm.FRESH, "opencode", MODEL_B,
                            null));

            var refusal = refusal(check(quorum, resolver, QuorumFixtures.qualified(), QuorumFixtures.noGuard()));

            assertAll("A writer role is refused quorum_invalid",
                    () -> assertEquals(QuorumAvailability.QUORUM_INVALID, refusal.reason(),
                            "the reason should be quorum_invalid"),
                    () -> assertTrue(refusal.detail().contains("read_only"),
                            "the detail names the required class"));
        }

        @Test
        @DisplayName("a listed role whose start-failure guard holds is role_unavailable")
        void holdingGuardIsUnavailable() {
            var quorum = QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90);
            var resolver = QuorumFixtures.resolver(pair(QuorumFixtures.readOnly("quorum-a", MODEL_A),
                    QuorumFixtures.readOnly("quorum-b", MODEL_B)));

            var refusal = refusal(check(quorum, resolver, QuorumFixtures.qualified(),
                    QuorumFixtures.guardHolds(Set.of("quorum-b"))));

            assertAll("A holding guard is role_unavailable",
                    () -> assertEquals(QuorumAvailability.ROLE_UNAVAILABLE, refusal.reason(),
                            "the reason should be role_unavailable"),
                    () -> assertTrue(refusal.detail().contains("guard"),
                            "the detail names the start-failure guard"));
        }

        @Test
        @DisplayName("a listed role without a qualification record is role_unqualified")
        void unqualifiedRole() {
            var quorum = QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90);
            var resolver = QuorumFixtures.resolver(pair(QuorumFixtures.readOnly("quorum-a", MODEL_A),
                    QuorumFixtures.readOnly("quorum-b", MODEL_B)));

            var refusal = refusal(check(quorum, resolver,
                    QuorumFixtures.qualifiedExcept(Set.of("quorum-b")), QuorumFixtures.noGuard()));

            assertAll("An unqualified role is role_unqualified",
                    () -> assertEquals(QuorumAvailability.ROLE_UNQUALIFIED, refusal.reason(),
                            "the reason should be role_unqualified"),
                    () -> assertEquals(DECLARATION, refusal.declaration(),
                            "the refusal names the declaration"));
        }

        @Test
        @DisplayName("the validation refusal holds before unavailable and unqualified refusals")
        void validationOrder() {
            var quorum = QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90);
            var resolver = QuorumFixtures.resolverOf(QuorumFixtures.readOnly("quorum-a", MODEL_A));

            var refusal = refusal(check(quorum, resolver, QuorumFixtures.unqualified(),
                    QuorumFixtures.guardHolds(Set.of("quorum-a"))));

            assertEquals(QuorumAvailability.QUORUM_INVALID, refusal.reason(),
                    "validation should win over the later refusals");
        }

        @Test
        @DisplayName("availability before qualification when both hold")
        void availabilityBeforeQualification() {
            var quorum = QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90);
            var resolver = QuorumFixtures.resolver(pair(QuorumFixtures.readOnly("quorum-a", MODEL_A),
                    QuorumFixtures.readOnly("quorum-b", MODEL_B)));

            var refusal = refusal(check(quorum, resolver, QuorumFixtures.unqualified(),
                    QuorumFixtures.guardHolds(Set.of("quorum-a"))));

            assertEquals(QuorumAvailability.ROLE_UNAVAILABLE, refusal.reason(),
                    "availability should win over qualification");
        }
    }

    @Nested
    @DisplayName("Model identity (PM-WATCH-DISP-67)")
    class ModelIdentity {

        @ParameterizedTest(name = "{0} and {1} are one model")
        @CsvSource({
                "sonnet, openrouter/sonnet",
                "sonnet, openrouter/anthropic/sonnet",
                "sonnet, sonnet:free",
                "Sonnet, sonnet",
                "qwen3:32b, qwen3:8b"})
        @DisplayName("one- and two-segment router prefixes, a variant, case and local tags refuse the quorum")
        void oneModelRefusesTheQuorum(String first, String second) {
            var resolver = QuorumFixtures.resolver(pair(QuorumFixtures.readOnly("quorum-a", first),
                    QuorumFixtures.readOnly("quorum-b", second)));

            var refusal = refusal(check(QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90), resolver,
                    QuorumFixtures.qualified(), QuorumFixtures.noGuard()));

            assertAll("One model refuses the quorum",
                    () -> assertEquals(QuorumAvailability.QUORUM_NOT_DIVERSE, refusal.reason(),
                            "the reason should be quorum_not_diverse"),
                    () -> assertTrue(refusal.detail().contains("quorum-a")
                            && refusal.detail().contains("quorum-b"),
                            "the refusal names both listed roles"));
        }

        @Test
        @DisplayName("two roles with equal weights identities under different names are one model")
        void equalWeightsIdentity() {
            var first = QuorumFixtures.role("quorum-a", RoleClass.READ_ONLY, RoleForm.FRESH, "opencode",
                    "sonnet", "weights-1");
            var second = QuorumFixtures.role("quorum-b", RoleClass.READ_ONLY, RoleForm.FRESH, "claude-code",
                    "sonnet-v2", "weights-1");
            var resolver = QuorumFixtures.resolver(pair(first, second));

            var refusal = refusal(check(QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90), resolver,
                    QuorumFixtures.qualified(), QuorumFixtures.noGuard()));

            assertAll("Equal weights identities refuse the quorum",
                    () -> assertEquals(QuorumAvailability.QUORUM_NOT_DIVERSE, refusal.reason(),
                            "the reason should be quorum_not_diverse"),
                    () -> assertTrue(refusal.detail().contains("weights-1"),
                            "the shared identity is named in the refusal"));
        }

        @Test
        @DisplayName("matched control: two models on one harness and two vendors' weights compose")
        void matchedControl() {
            var sameHarness = QuorumFixtures.resolver(pair(QuorumFixtures.readOnly("quorum-a", "sonnet"),
                    QuorumFixtures.readOnly("quorum-b", "opus")));
            var twoVendors = QuorumFixtures.resolver(pair(
                    QuorumFixtures.role("quorum-a", RoleClass.READ_ONLY, RoleForm.FRESH, "opencode",
                            "shared-name", "weights-a"),
                    QuorumFixtures.role("quorum-b", RoleClass.READ_ONLY, RoleForm.FRESH, "opencode",
                            "shared-name", "weights-b")));

            assertAll("Different models pass the check",
                    () -> assertInstanceOf(QuorumAvailability.Available.class,
                            check(QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90), sameHarness,
                                    QuorumFixtures.qualified(), QuorumFixtures.noGuard()),
                            "two models on one harness pass"),
                    () -> assertInstanceOf(QuorumAvailability.Available.class,
                            check(QuorumFixtures.quorum(List.of("quorum-a", "quorum-b"), 90), twoVendors,
                                    QuorumFixtures.qualified(), QuorumFixtures.noGuard()),
                            "one stem from two vendors with different weights passes"));
        }
    }
}
