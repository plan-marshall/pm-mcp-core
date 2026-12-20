/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.LessonFrontMatter.Audience;

/**
 * The audience classification of a lesson (Store Schemas § Lesson Record, Audience Classification; PM-ARCH-2,
 * PM-WATCH-STORE-34): a lesson is {@code upstream} iff its component names a component the distribution ships, read
 * from the catalogue the caller passes, and every other component is {@code local}.
 * <p>
 * The component values the table pins are the contract the specification and the watch item name — the shipped
 * finalize-step identifier {@code default:ci-verify}, the project-prefixed {@code api-sheriff:maven-build} and the
 * unprefixed {@code integration-tests}; the synthetic catalogue entry is generated.
 */
@EnableGeneratorController
@DisplayName("Lesson audience classification")
class LessonAudiencesTest {

    /** The shipped catalogue a caller passes to the classification; the identifiers are contract values. */
    private static final Set<String> SHIPPED = Set.of("java-core", "default:ci-verify", "lesson-cleanup");

    static Stream<Arguments> components() {
        return Stream.of(
                Arguments.of("a shipped skill identifier", "java-core", Audience.UPSTREAM),
                Arguments.of("a shipped finalize step identifier", "default:ci-verify", Audience.UPSTREAM),
                Arguments.of("a shipped recipe identifier", "lesson-cleanup", Audience.UPSTREAM),
                Arguments.of("a project-prefixed component", "api-sheriff:maven-build", Audience.LOCAL),
                Arguments.of("a component without a bundle prefix", "integration-tests", Audience.LOCAL),
                Arguments.of("a case-variant of a shipped component", "JAVA-CORE", Audience.LOCAL));
    }

    @ParameterizedTest(name = "{0} is classified {2}")
    @MethodSource("components")
    @DisplayName("classifies each component against the catalogue it is given")
    void classifiesEachComponent(String kind, String component, Audience expected) {
        assertEquals(expected, LessonAudiences.classify(component, SHIPPED),
                "the component is classified against the catalogue");
    }

    @Test
    @DisplayName("a consumer's own prefixed component stays local")
    void consumerPrefixedComponentStaysLocal() {
        assertEquals(Audience.LOCAL, LessonAudiences.classify("api-sheriff:maven-build", Set.of("java-core")),
                "a consumer component is not a shipped component");
    }

    @Test
    @DisplayName("reads the catalogue it is given and no file of the repository")
    void readsOnlyTheGivenCatalogue() {
        var synthetic = Generators.letterStrings(8, 20).next();

        assertAll("the given catalogue decides",
                () -> assertEquals(Audience.UPSTREAM,
                        LessonAudiences.classify(synthetic, Set.of(synthetic)),
                        "a catalogue entry is upstream without a file"),
                () -> assertEquals(Audience.LOCAL, LessonAudiences.classify("pm-core", Set.of()),
                        "a repository directory is local with no entry"));
    }
}
