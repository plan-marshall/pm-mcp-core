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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The resident-surface calculator's contract (Harness Profiles § Harness-Resident Surface Inventory): for every shipped
 * profile the per-component and total bytes are the fixture's resident subset, the population is recorded, and the
 * injection mechanism decides residency (a resident and an on-demand profile differ, the shim skill follows
 * {@code skills_extension}, the launch prompt and delivered skills never count).
 * <p>
 * The component set is a fixture written for the test, a generator of names, kinds and byte lengths, never the
 * product's descriptions; the profile documents are the release's own.
 */
@EnableGeneratorController
@DisplayName("ResidentSurface")
class ResidentSurfaceTest {

    private static final String SCHEMA_RESIDENCY = "/skill_loading/schema_residency";
    private static final String SKILLS_EXTENSION = "/skill_loading/skills_extension";

    static Stream<String> shippedProfiles() {
        return ShippedProfiles.read().shipped().keySet().stream().sorted();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("shippedProfiles")
    @DisplayName("the resident surface per component and in total is the fixture's resident subset")
    void measuresTheResidentSubset(String harnessId) {
        var profile = shipped(harnessId);
        var served = servedComponents();

        var surface = ResidentSurface.measure(profile, served);

        var expected = expectedResident(profile, served);
        var checks = new ArrayList<Executable>();
        checks.add(() -> assertEquals(expected.size(), surface.components().size(),
                "the resident component count is the expected one"));
        for (var index = 0; index < expected.size(); index++) {
            var position = index;
            checks.add(() -> assertEquals(expected.get(position), surface.components().get(position),
                    "the resident component carries its kind and bytes"));
        }
        checks.add(() -> assertEquals(expectedTotal(expected), surface.totalBytes(),
                "the total is the resident components' byte sum"));
        checks.add(() -> assertEquals(served.size(), surface.population().count(),
                "the population counts the served set"));
        checks.add(() -> assertEquals(ResidentSurface.Criteria.SERVED_SET_AFTER_DOMAIN_FILTERING,
                surface.population().criteria(), "the population names its criteria"));
        assertAll(checks);
    }

    @Test
    @DisplayName("a resident and an on-demand profile over one component set differ in total")
    void residentAndOnDemandDiffer() {
        var name = CoreGenerators.lowerCaseWords(3, 12).next();
        var bytes = Generators.integers(1, 512).next();
        var served = List.of(new ResidentSurface.MeasuredComponent(name, ResidentSurface.Kind.TOOL_SCHEMA, bytes));

        var resident = ResidentSurface.measure(
                loaded(ProfileFixtures.valid().set(SCHEMA_RESIDENCY, "resident")), served);
        var onDemand = ResidentSurface.measure(
                loaded(ProfileFixtures.valid().set(SCHEMA_RESIDENCY, "on_demand")), served);

        assertAll(
                () -> assertEquals(bytes, resident.totalBytes(), "a resident profile counts the tool schema"),
                () -> assertEquals(0, onDemand.totalBytes(), "an on-demand profile keeps the tool schema out"),
                () -> assertNotEquals(resident.totalBytes(), onDemand.totalBytes(),
                        "the two total measures differ"));
    }

    @Test
    @DisplayName("a shim skill counts only where the harness lacks the skills extension")
    void shimSkillFollowsTheExtension() {
        var name = CoreGenerators.lowerCaseWords(3, 12).next();
        var bytes = Generators.integers(1, 512).next();
        var served = List.of(new ResidentSurface.MeasuredComponent(name, ResidentSurface.Kind.SHIM_SKILL, bytes));

        var without = ResidentSurface.measure(loaded(ProfileFixtures.valid().set(SKILLS_EXTENSION, false)), served);
        var with = ResidentSurface.measure(loaded(ProfileFixtures.valid().set(SKILLS_EXTENSION, true)), served);

        assertAll(
                () -> assertEquals(bytes, without.totalBytes(), "a harness without the extension counts the shim"),
                () -> assertEquals(0, with.totalBytes(), "a harness with the extension counts no shim"));
    }

    @Test
    @DisplayName("the launch prompt and the delivered skills are never resident")
    void promptAndDeliveredSkillsAreNotResident() {
        var promptName = CoreGenerators.lowerCaseWords(3, 12).next();
        var skillName = CoreGenerators.lowerCaseWords(3, 12).next();
        var promptBytes = Generators.integers(1, 512).next();
        var skillBytes = Generators.integers(1, 512).next();
        var served = List.of(
                new ResidentSurface.MeasuredComponent(promptName, ResidentSurface.Kind.LAUNCH_PROMPT, promptBytes),
                new ResidentSurface.MeasuredComponent(skillName, ResidentSurface.Kind.DELIVERED_SKILL, skillBytes));

        var surface = ResidentSurface.measure(shipped("claude"), served);

        assertAll(
                () -> assertEquals(0, surface.totalBytes(), "neither component is resident"),
                () -> assertTrue(surface.components().isEmpty(), "no resident component is recorded"),
                () -> assertEquals(2, surface.population().count(), "both components are in the population"));
    }

    @Test
    @DisplayName("the measured component set is the population, resident or not")
    void populationIsTheServedSet() {
        var toolName = CoreGenerators.lowerCaseWords(3, 12).next();
        var promptName = CoreGenerators.lowerCaseWords(3, 12).next();
        var toolBytes = Generators.integers(1, 512).next();
        var promptBytes = Generators.integers(1, 512).next();
        var served = List.of(
                new ResidentSurface.MeasuredComponent(toolName, ResidentSurface.Kind.TOOL_SCHEMA, toolBytes),
                new ResidentSurface.MeasuredComponent(promptName, ResidentSurface.Kind.LAUNCH_PROMPT, promptBytes));

        var surface = ResidentSurface.measure(loaded(ProfileFixtures.valid().set(SCHEMA_RESIDENCY, "on_demand")),
                served);

        assertAll(
                () -> assertEquals(2, surface.population().count(), "the population is the whole served set"),
                () -> assertEquals(0, surface.totalBytes(), "no component of this set is resident"));
    }

    private static LoadedProfile shipped(String harnessId) {
        var document = Optional.ofNullable(ShippedProfiles.read().shipped().get(harnessId))
                .orElseThrow(() -> new IllegalStateException("the release ships " + harnessId));
        return LoadedProfile.builder().harnessId(harnessId).kind(ProfileSetKind.SHIPPED)
                .document(JsonDocument.parse(document.document(), "profiles/" + harnessId + ".json"))
                .bytes(document.document()).state(LoadedProfile.State.VERIFIED).build();
    }

    private static LoadedProfile loaded(ProfileFixtures.ProfileFixture fixture) {
        return LoadedProfile.builder().harnessId("acme-cli").kind(ProfileSetKind.SHIPPED).document(fixture.tree())
                .bytes(fixture.bytes()).state(LoadedProfile.State.VERIFIED).build();
    }

    private static List<ResidentSurface.MeasuredComponent> servedComponents() {
        var kinds = ResidentSurface.Kind.values();
        var components = new ArrayList<ResidentSurface.MeasuredComponent>();
        for (var index = 0; index < 24; index++) {
            components.add(new ResidentSurface.MeasuredComponent(
                    "component-" + CoreGenerators.lowerCaseWords(3, 12).next(),
                    kinds[index % kinds.length],
                    Generators.integers(1, 512).next()));
        }
        return List.copyOf(components);
    }

    private static List<ResidentSurface.Component> expectedResident(LoadedProfile profile,
            List<ResidentSurface.MeasuredComponent> served) {
        var skill = profile.document().member("skill_loading").orElseThrow();
        var residentSchemas = "resident".equals(skill.member("schema_residency")
                .flatMap(JsonNode::text).orElseThrow());
        var skillsExtension = skill.member("skills_extension").flatMap(JsonNode::booleanValue).orElseThrow();
        var expected = new ArrayList<ResidentSurface.Component>();
        for (var component : served) {
            var resident = switch (component.kind()) {
                case TOOL_SCHEMA -> residentSchemas;
                case SHIM_SKILL -> !skillsExtension;
                case LAUNCH_PROMPT, DELIVERED_SKILL -> false;
            };
            if (resident) {
                expected.add(new ResidentSurface.Component(component.name(), component.kind(),
                        component.utf8Bytes()));
            }
        }
        return List.copyOf(expected);
    }

    private static int expectedTotal(List<ResidentSurface.Component> components) {
        return components.stream().mapToInt(ResidentSurface.Component::utf8Bytes).sum();
    }
}
