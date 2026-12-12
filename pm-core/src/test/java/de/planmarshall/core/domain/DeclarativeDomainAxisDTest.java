/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * Axis D as the declarative implementation answers it (Domain Extensions § Sealed Java Interfaces for Axes A–D): the
 * attributor id is the descriptor's {@code domain_id}, the descriptor's claims become the attributor's claim set in
 * declaration order, and the attributor keeps no note of its own. The axis is sealed with this one implementation, which
 * is the permits decision of PLAN-AR-01 deliverable 1(d) (ADR core-domain/004).
 * <p>
 * The descriptor fixtures are built for the test; the path prefixes and the module ids are generated, and the claim
 * shape is the descriptor's wire contract.
 */
@EnableGeneratorController
@DisplayName("Axis D adapter")
class DeclarativeDomainAxisDTest {

    private static String word() {
        return CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private static PathClaim claim() {
        return new PathClaim(word() + "/" + word(), word());
    }

    private static DomainDescriptor descriptor(String domainId, List<PathClaim> claims) {
        return DomainDescriptor.builder()
                .formatVersion(1)
                .domainId(domainId)
                .displayName("Synthetic " + domainId)
                .providesFileGlobs(List.of())
                .skillsByProfile(Map.of())
                .minimalProfiles(Set.of())
                .applicabilityRules(List.of())
                .techniquePreconditions(List.of())
                .edgeResolvers(Set.of())
                .claimPaths(claims)
                .domainVerbs(Set.of())
                .build();
    }

    @Nested
    @DisplayName("on a descriptor that declares claims")
    class WithClaims {

        @Test
        @DisplayName("answers the descriptor's domain id as its attributor id")
        void answersTheDomainIdAsAttributorId() {
            var domainId = word();
            var axis = new DeclarativeDomainAxisD(descriptor(domainId, List.of(claim())));

            assertEquals(domainId, axis.attributorId(), "The attributor id is the descriptor's domain id");
        }

        @Test
        @DisplayName("turns the declared claims into the claim set in declaration order")
        void turnsClaimsIntoTheClaimSet() {
            var first = claim();
            var second = claim();
            var axis = new DeclarativeDomainAxisD(descriptor(word(), List.of(first, second)));

            var claimSet = axis.claimPaths();

            assertAll("The claim set of the descriptor",
                    () -> assertEquals(List.of(
                                    new PathOwnershipClaim(first.pathPrefix(), first.targetModule()),
                                    new PathOwnershipClaim(second.pathPrefix(), second.targetModule())),
                            claimSet.claims(), "The claims keep the descriptor's declaration order"),
                    () -> assertTrue(claimSet.notes().isEmpty(), "The adapter suppresses no declared claim"));
        }
    }

    @Nested
    @DisplayName("on a descriptor that declares no claim")
    class WithoutClaims {

        @Test
        @DisplayName("answers the empty claim set and still names its attributor id")
        void answersTheEmptyClaimSet() {
            var domainId = word();
            var axis = new DeclarativeDomainAxisD(descriptor(domainId, List.of()));

            var claimSet = axis.claimPaths();

            assertAll("The empty claim set of the descriptor",
                    () -> assertTrue(claimSet.claims().isEmpty(), "A descriptor without claims claims nothing"),
                    () -> assertTrue(claimSet.notes().isEmpty(), "A descriptor without claims notes nothing"),
                    () -> assertEquals(domainId, axis.attributorId(), "The attributor id stays the domain id"));
        }
    }

    @Nested
    @DisplayName("as a sealed contract")
    class SealedContract {

        @Test
        @DisplayName("permits the declarative adapter and no other implementation")
        void permitsTheDeclarativeAdapterOnly() {
            assertAll("The Axis-D permits clause",
                    () -> assertTrue(PathOwnershipAxis.class.isSealed(), "Axis D is sealed over its one adapter"),
                    () -> assertEquals(Set.of(DeclarativeDomainAxisD.class),
                            Set.of(PathOwnershipAxis.class.getPermittedSubclasses()),
                            "Axis D permits the declarative adapter only"));
        }

        @Test
        @DisplayName("refuses a null descriptor")
        void refusesANullDescriptor() {
            assertThrows(NullPointerException.class, () -> new DeclarativeDomainAxisD(null),
                    "The adapter refuses a null descriptor");
        }
    }
}
