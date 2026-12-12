/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci.testing.generators;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Pull request fixture generator")
@EnableGeneratorController
class PullRequestFixtureGeneratorTest {

    private static final int DRAWS = 100;

    private final PullRequestFixtureGenerator generator = new PullRequestFixtureGenerator();

    @Test
    @DisplayName("Should yield two texts, an author, both branches and a full commit id on every draw")
    void shouldYieldTextsBranchesAndACommitId() {
        var fixtures = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        assertAll("the generated fixtures",
                () -> assertTrue(fixtures.stream().allMatch(fixture -> !fixture.title().isBlank()),
                        "Every title is a non-blank text"),
                () -> assertTrue(fixtures.stream().allMatch(fixture -> !fixture.body().isBlank()),
                        "Every body is a non-blank text"),
                () -> assertTrue(fixtures.stream().allMatch(fixture -> !fixture.author().isBlank()),
                        "Every author is a generated login"),
                () -> assertTrue(fixtures.stream().allMatch(fixture -> !fixture.baseBranch().isBlank()),
                        "Every base branch is a generated name"),
                () -> assertTrue(fixtures.stream().allMatch(fixture -> !fixture.headBranch().isBlank()),
                        "Every head branch is a generated name"),
                // The pattern is the contract: a full commit id is 40 lower-case hex characters
                () -> assertTrue(fixtures.stream().allMatch(fixture -> fixture.headSha().matches("[0-9a-f]{40}")),
                        "Every head sha is a full commit id"));
    }

    @Test
    @DisplayName("Should yield three distinct paths in descending order on every draw")
    void shouldYieldThreeDistinctDescendingPaths() {
        var fixtures = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        assertAll("the generated paths",
                () -> assertTrue(fixtures.stream().allMatch(fixture -> fixture.paths().size() == 3),
                        "Every fixture carries three paths"),
                () -> assertTrue(fixtures.stream().allMatch(fixture -> fixture.paths().stream().distinct().count() == 3),
                        "The three paths of a fixture are distinct"),
                () -> assertTrue(fixtures.stream().allMatch(fixture -> {
                    var paths = fixture.paths();
                    return paths.get(0).compareTo(paths.get(1)) > 0 && paths.get(1).compareTo(paths.get(2)) > 0;
                }), "The paths descend, so a sort is detected"));
    }

    @Test
    @DisplayName("Should yield a target project id from one on every draw")
    void shouldYieldATargetProjectId() {
        var fixtures = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        assertTrue(fixtures.stream().allMatch(fixture -> fixture.targetProjectId() > 0),
                "Every target project id is positive");
    }

    @Test
    @DisplayName("Should be registered by the module factory")
    void shouldBeRegisteredByTheModuleFactory() {
        var fixture = CiGenerators.pullRequests().next();

        assertFalse(fixture.paths().isEmpty(), "The factory yields the pull request fixture");
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(PullRequestFixture.class, generator.getType(), "The generator names the fixture type");
    }
}
