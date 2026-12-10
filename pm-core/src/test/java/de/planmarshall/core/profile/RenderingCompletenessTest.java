/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The build-time completeness test over every profile the release ships (Harness Profiles § Rendering Invariants,
 * Profile Completeness): a set of fixture templates the test owns renders for every shipped profile and leaves no raw
 * or missing form.
 * <p>
 * The fixtures are written for the test and never copied from the product: a template that names every placeholder,
 * with and without a technique-guarded section. The placeholder tokens and the skill URI are the notation's contract;
 * the profile documents are the release's own.
 */
@DisplayName("Rendering completeness over the shipped profiles")
class RenderingCompletenessTest {

    // a skill URI of the notation's contract, never resolved against a catalogue here
    private static final String SKILL_URI = "skill://pm/domain/java/testing";
    private static final String TECHNIQUE = "java-25";

    static Stream<String> shippedProfiles() {
        return ShippedProfiles.read().shipped().keySet().stream().sorted();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("shippedProfiles")
    @DisplayName("every fixture template renders for every shipped profile")
    void everyFixtureRendersForEveryShippedProfile(String harnessId) {
        var profile = shipped(harnessId);
        var checks = new ArrayList<Executable>();
        for (var fixture : fixtures()) {
            var outcome = HarnessProfileRenderer.render(fixture.name(), fixture.text(), profile,
                    fixture.techniques());
            var guarded = fixture.text().contains("{{#technique:");
            var met = fixture.techniques().isMet(TECHNIQUE);
            checks.add(() -> {
                var rendered = rendered(outcome, harnessId, fixture.name());
                assertAll(
                        () -> assertFalse(rendered.contains("{{"), "no unresolved token remains for " + harnessId),
                        () -> assertFalse(rendered.contains("}}"), "no closing token remains for " + harnessId),
                        () -> assertEquals(guarded && met, rendered.contains("INNER"),
                                "the guarded span presence matches the status"),
                        () -> assertEquals(guarded && !met,
                                rendered.contains(HarnessProfileRenderer.TECHNIQUE_NOT_ADOPTED_MARKER),
                                "the marker presence matches the technique status"));
            });
        }
        assertAll(checks);
    }

    private static List<Fixture> fixtures() {
        var everyPlaceholder = everyPlaceholder();
        return List.of(
                new Fixture("plain", "before " + everyPlaceholder + " after",
                        TechniqueStates.of(Map.of(TECHNIQUE, true))),
                new Fixture("guarded-met", "A{{#technique:" + TECHNIQUE + "}}INNER " + everyPlaceholder
                        + "{{/technique}}Z", TechniqueStates.of(Map.of(TECHNIQUE, true))),
                new Fixture("guarded-unmet", "A{{#technique:" + TECHNIQUE + "}}INNER " + everyPlaceholder
                        + "{{/technique}}Z", TechniqueStates.none()));
    }

    private static String everyPlaceholder() {
        var template = new StringBuilder();
        for (var placeholder : ToolPlaceholder.values()) {
            template.append("{{tool:").append(placeholder.member()).append("}} ");
        }
        return template.append("{{skill_load:").append(SKILL_URI).append("}}").toString();
    }

    private static LoadedProfile shipped(String harnessId) {
        var document = Optional.ofNullable(ShippedProfiles.read().shipped().get(harnessId))
                .orElseThrow(() -> new IllegalStateException("the release ships " + harnessId));
        return LoadedProfile.builder().harnessId(harnessId).kind(ProfileSetKind.SHIPPED)
                .document(JsonDocument.parse(document.document(), "profiles/" + harnessId + ".json"))
                .bytes(document.document()).state(LoadedProfile.State.VERIFIED).build();
    }

    private static String rendered(RenderOutcome outcome, String harnessId, String fixture) {
        var rendered = assertInstanceOf(RenderOutcome.Rendered.class, outcome,
                "the fixture renders for " + harnessId + ": " + fixture);
        return new String(rendered.bytes(), UTF_8);
    }

    /** One fixture template: its name, its text, and the technique status it renders with. */
    private record Fixture(String name, String text, TechniqueStates techniques) {
    }
}
