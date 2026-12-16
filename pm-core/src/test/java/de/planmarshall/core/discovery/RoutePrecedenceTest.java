/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.BuildMapRoute;
import de.planmarshall.core.domain.DeclarativeBuildSystemAxisB;
import de.planmarshall.core.domain.RoutePrecedenceRule;

/**
 * The one cross-domain route precedence of the build map (Domain Extensions § Route Precedence): the
 * longest glob string claims a path, equal lengths break by the glob's alphabetical order, a path no route claims is
 * unclaimed, and the answer never depends on the order of domains or entries. The one rule is
 * {@link RoutePrecedenceRule}, which Axis B and this precedence both call rather than copy. The globs are the build-map
 * dialect, so the fixtures write them literally.
 */
@DisplayName("The route precedence")
class RoutePrecedenceTest {

    private static BuildMapEntry entry(String glob, BuildMapRole role, BuildClass buildClass) {
        return new BuildMapEntry(new BuildMapRoute(glob, role), buildClass);
    }

    private static BuildMap map(Map<String, List<BuildMapEntry>> routes) {
        return new BuildMap(new LinkedHashMap<>(routes));
    }

    /**
     * @return a two-domain route map in insertion order, so an order-dependent precedence is observable
     */
    private static Map<String, List<BuildMapEntry>> routes(String first, List<BuildMapEntry> firstEntries,
            String second, List<BuildMapEntry> secondEntries) {
        var routes = new LinkedHashMap<String, List<BuildMapEntry>>();
        routes.put(first, firstEntries);
        routes.put(second, secondEntries);
        return routes;
    }

    /** @return one argument triple per ordering of the two domains and the two entries of the one domain */
    static Stream<Arguments> permutations() {
        var one = List.of(
                entry("a/*/c", BuildMapRole.PRODUCTION, BuildClass.COMPILE),
                entry("a/b/*", BuildMapRole.TEST, BuildClass.MODULE_TESTS));
        var reversed = List.of(one.get(1), one.get(0));
        var two = List.of(entry("*/b/c", BuildMapRole.PRODUCTION, BuildClass.COMPILE));
        return Stream.of(
                Arguments.of(List.of("one", "two"), one, two),
                Arguments.of(List.of("one", "two"), reversed, two),
                Arguments.of(List.of("two", "one"), one, two),
                Arguments.of(List.of("two", "one"), reversed, two));
    }

    @Nested
    @DisplayName("across the domains")
    class AcrossDomains {

        @Test
        @DisplayName("takes the longest glob of every domain")
        void takesTheLongestGlob() {
            var map = map(routes(
                    "maven", List.of(entry("*.json", BuildMapRole.CONFIG, BuildClass.VERIFY)),
                    "npm", List.of(entry("package.json", BuildMapRole.CONFIG, BuildClass.VERIFY))));

            var claim = new RoutePrecedence(map).classify("package.json").orElseThrow();

            assertAll("The longest glob claims the path",
                    () -> assertEquals("npm", claim.domain(), "The claim names its domain"),
                    () -> assertEquals("package.json", claim.entry().glob(), "The longest glob wins"));
        }

        @Test
        @DisplayName("takes the alphabetically first glob of equal lengths")
        void takesTheAlphabeticallyFirstOfEqualLengths() {
            // Both globs are five characters long and both claim a/b/c; '*' sorts before 'a'.
            var map = map(routes(
                    "one", List.of(entry("a/*/c", BuildMapRole.PRODUCTION, BuildClass.COMPILE)),
                    "two", List.of(entry("*/b/c", BuildMapRole.PRODUCTION, BuildClass.COMPILE))));

            var claim = new RoutePrecedence(map).classify("a/b/c").orElseThrow();

            assertEquals("*/b/c", claim.entry().glob(), "The alphabetically first glob wins the tie");
        }

        @Test
        @DisplayName("breaks an equal glob by the alphabetically first domain")
        void breaksAnEqualGlobByDomain() {
            var map = map(routes(
                    "alpha", List.of(entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY)),
                    "zeta", List.of(entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY))));

            var claim = new RoutePrecedence(map).classify("pom.xml").orElseThrow();

            assertEquals("alpha", claim.domain(), "An equal glob is broken by the domain's order");
        }

        @Test
        @DisplayName("breaks an identical glob in one domain by the role, not by the entry order")
        void breaksAnIdenticalGlobInOneDomain() {
            var verifyFirst = new LinkedHashMap<String, List<BuildMapEntry>>();
            verifyFirst.put("maven", List.of(
                    entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY),
                    entry("pom.xml", BuildMapRole.PRODUCTION, BuildClass.COMPILE)));
            var compileFirst = new LinkedHashMap<String, List<BuildMapEntry>>();
            compileFirst.put("maven", List.of(
                    entry("pom.xml", BuildMapRole.PRODUCTION, BuildClass.COMPILE),
                    entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY)));

            var firstClaim = new RoutePrecedence(map(verifyFirst)).classify("pom.xml").orElseThrow();
            var secondClaim = new RoutePrecedence(map(compileFirst)).classify("pom.xml").orElseThrow();

            assertAll("A duplicate glob is broken by the role",
                    () -> assertEquals(BuildMapRole.CONFIG, firstClaim.entry().role(),
                            "The alphabetically first role wins"),
                    () -> assertEquals(firstClaim, secondClaim,
                            "The entry order decides nothing even for a duplicate glob"));
        }

        @Test
        @DisplayName("breaks an identical glob and role by the build class, not by the entry order")
        void breaksAnIdenticalGlobAndRoleByTheBuildClass() {
            var verifyFirst = new LinkedHashMap<String, List<BuildMapEntry>>();
            verifyFirst.put("maven", List.of(
                    entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY),
                    entry("pom.xml", BuildMapRole.CONFIG, BuildClass.COMPILE)));
            var compileFirst = new LinkedHashMap<String, List<BuildMapEntry>>();
            compileFirst.put("maven", List.of(
                    entry("pom.xml", BuildMapRole.CONFIG, BuildClass.COMPILE),
                    entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY)));

            var firstClaim = new RoutePrecedence(map(verifyFirst)).classify("pom.xml").orElseThrow();
            var secondClaim = new RoutePrecedence(map(compileFirst)).classify("pom.xml").orElseThrow();

            assertAll("A duplicate route is broken by the build class",
                    () -> assertEquals(BuildClass.COMPILE, firstClaim.entry().buildClass(),
                            "The alphabetically first build class wins"),
                    () -> assertEquals(firstClaim, secondClaim,
                            "The entry order decides nothing for a duplicate route either"));
        }

        @Test
        @DisplayName("gives one result whatever the order of domains and entries")
        void givesOneResultWhateverTheOrder() {
            var first = new LinkedHashMap<String, List<BuildMapEntry>>();
            first.put("one", List.of(entry("a/*/c", BuildMapRole.PRODUCTION, BuildClass.COMPILE),
                    entry("a/b/*", BuildMapRole.TEST, BuildClass.MODULE_TESTS)));
            first.put("two", List.of(entry("*/b/c", BuildMapRole.PRODUCTION, BuildClass.COMPILE)));
            var reversed = new LinkedHashMap<String, List<BuildMapEntry>>();
            reversed.put("two", List.of(entry("*/b/c", BuildMapRole.PRODUCTION, BuildClass.COMPILE)));
            reversed.put("one", List.of(entry("a/b/*", BuildMapRole.TEST, BuildClass.MODULE_TESTS),
                    entry("a/*/c", BuildMapRole.PRODUCTION, BuildClass.COMPILE)));

            var firstClaim = new RoutePrecedence(map(first)).classify("a/b/c").orElseThrow();
            var reversedClaim = new RoutePrecedence(map(reversed)).classify("a/b/c").orElseThrow();

            assertEquals(firstClaim, reversedClaim, "The order of domains and entries decides nothing");
        }

        @Test
        @DisplayName("takes a path-bearing route over the bare basename it matches")
        void takesAPathBearingRouteOverTheBareBasename() {
            var map = map(routes(
                    "maven-reactor", List.of(
                            entry("services/*/pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY)),
                    "maven", List.of(entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY))));

            var claim = new RoutePrecedence(map).classify("services/auth/pom.xml").orElseThrow();

            assertEquals("services/*/pom.xml", claim.entry().glob(),
                    "The longer path-bearing glob beats the bare basename");
        }

        @ParameterizedTest(name = "{0} / entries {1}")
        @MethodSource("de.planmarshall.core.discovery.RoutePrecedenceTest#permutations")
        @DisplayName("is invariant under a permutation of domains and entries")
        void isInvariantUnderAPermutation(List<String> domains, List<BuildMapEntry> oneEntries,
                List<BuildMapEntry> twoEntries) {
            // The contract expectation: the glob "*/b/c" is the alphabetically first of the equal lengths.
            var expected = new RoutePrecedence.Claim("two",
                    entry("*/b/c", BuildMapRole.PRODUCTION, BuildClass.COMPILE));
            var ordered = new LinkedHashMap<String, List<BuildMapEntry>>();
            for (var domain : domains) {
                ordered.put(domain, "one".equals(domain) ? oneEntries : twoEntries);
            }

            assertEquals(expected, new RoutePrecedence(map(ordered)).classify("a/b/c").orElseThrow(),
                    "A permutation yields the one claim");
        }

        @Test
        @DisplayName("reports a path no route claims as unclaimed")
        void reportsAnUnclaimedPath() {
            var map = map(Map.of("maven", List.of(entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY))));

            assertTrue(new RoutePrecedence(map).classify("doc/guide.adoc").isEmpty(),
                    "A path of no route is unclaimed");
        }

        @Test
        @DisplayName("reports every path of an empty map as unclaimed")
        void reportsAnEmptyMap() {
            assertTrue(new RoutePrecedence(map(Map.of())).classify("pom.xml").isEmpty(),
                    "An empty map claims no path");
        }
    }

    @Nested
    @DisplayName("as the one rule Axis B applies")
    class OneRule {

        @Test
        @DisplayName("the rule takes the longest glob within one build system")
        void theRuleTakesTheLongestGlob() {
            var routes = List.of(entry("*.json", BuildMapRole.CONFIG, BuildClass.VERIFY).route(),
                    entry("package.json", BuildMapRole.CONFIG, BuildClass.VERIFY).route());

            var claimed = RoutePrecedenceRule.claiming(routes, "package.json");

            assertAll("The rule takes the longest glob",
                    () -> assertTrue(claimed.isPresent(), "The rule claims a matching path"),
                    () -> assertEquals("package.json", claimed.orElseThrow().glob(),
                            "The longest glob wins within the build system"));
        }

        @Test
        @DisplayName("the rule reports no claim for a path no route matches")
        void theRuleReportsNoClaim() {
            var routes = List.of(entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY).route());

            assertTrue(RoutePrecedenceRule.claiming(routes, "build.gradle").isEmpty(),
                    "A path of no route has no claim");
        }

        @Test
        @DisplayName("the rule breaks an identical glob by the role, not by the route order")
        void theRuleBreaksAnIdenticalGlobByTheRole() {
            var configFirst = List.of(
                    entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY).route(),
                    entry("pom.xml", BuildMapRole.PRODUCTION, BuildClass.COMPILE).route());
            var productionFirst = List.of(
                    entry("pom.xml", BuildMapRole.PRODUCTION, BuildClass.COMPILE).route(),
                    entry("pom.xml", BuildMapRole.CONFIG, BuildClass.VERIFY).route());

            var firstClaim = RoutePrecedenceRule.claiming(configFirst, "pom.xml").orElseThrow();
            var secondClaim = RoutePrecedenceRule.claiming(productionFirst, "pom.xml").orElseThrow();

            assertAll("The rule is a total order over routes",
                    () -> assertEquals(BuildMapRole.CONFIG, firstClaim.role(),
                            "The alphabetically first role wins"),
                    () -> assertEquals(firstClaim, secondClaim,
                            "The route order decides nothing either"));
        }

        @Test
        @DisplayName("Axis B classifies a path by the shared rule")
        void axisBClassifiesByTheSharedRule() {
            var axisB = DeclarativeBuildSystemAxisB.builder()
                    .buildSystemId("maven")
                    .servedDomainKey("maven")
                    .classifyGlobs(List.of(
                            new BuildMapRoute("a/*/c", BuildMapRole.PRODUCTION),
                            new BuildMapRoute("*/b/c", BuildMapRole.TEST)))
                    .buildClassOverrides(Map.of())
                    .canonicalCommandTemplates(Map.of())
                    .discoveryCommandTemplates(Map.of())
                    .build();

            var classified = axisB.classifyPaths(List.of("a/b/c"));

            assertEquals("*/b/c", classified.get(0).glob(),
                    "Axis B applies the same longest-then-alphabetical rule");
        }
    }
}
