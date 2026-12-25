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

import static de.planmarshall.workflow.finalize.SectionFixtures.byLoopBack;
import static de.planmarshall.workflow.finalize.SectionFixtures.byTask;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.store.LandingEnvelope;
import de.planmarshall.core.store.LandingEnvelopeCodec;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The unplanned changes of a plan enter the {@code waivers_and_gaps} of its landing envelope with their provenance
 * (PM-IMPL-7; Phase Workflows § Landing Envelope, <em>Waivers &amp; Gaps</em>). An envelope that dropped them would
 * hide from the epic what the plan changed beyond its surface. The member names are the contract.
 */
@EnableGeneratorController
@DisplayName("The unplanned changes in the landing envelope")
class LandingGapsTest {

    private static final Map<String, String> DELIVERABLES = Map.of("TASK-001", "D2");

    private static LandingEnvelope envelope(String waiversAndGaps) {
        var members = new LinkedHashMap<>(CoreGenerators.landingEnvelopes().next().members());
        members.put("waivers_and_gaps", waiversAndGaps);
        return new LandingEnvelope(members);
    }

    @Test
    @DisplayName("carries two changes with their provenance through the codec, keeping the rest (wire names)")
    void carriesTheChangesWithTheirProvenance() {
        var before = envelope("{\"waivers\":[{\"id\":\"W-1\"}]}");
        var changes = List.of(byTask("pkg/__init__.py", "TASK-001"), byLoopBack("doc/\"a\".adoc", 2));

        var after = LandingGaps.withUnplannedChanges(before, changes, DELIVERABLES);
        var read = LandingEnvelopeCodec.read(Path.of("landing.json"), LandingEnvelopeCodec.write(after));

        assertAll(
                () -> assertEquals("""
                        {"waivers":[{"id":"W-1"}],"unplanned_changes":[\
                        {"path":"pkg/__init__.py","provenance":"task","task_id":"TASK-001","deliverable_id":"D2"},\
                        {"path":"doc/\\"a\\".adoc","provenance":"loop_back","loop_back_iteration":2}]}""",
                        read.member("waivers_and_gaps").orElseThrow(), "Both changes carry their provenance"),
                () -> assertEquals(before.names(), read.names(), "No other member is added or dropped"),
                () -> assertEquals(before.member("figures"), read.member("figures"), "The other members stay"));
    }

    @Test
    @DisplayName("replaces the list of an earlier composition and states an empty one for a plan without a change")
    void replacesAnEarlierList() {
        var before = envelope("{\"unplanned_changes\":[{\"path\":\"old\"}],\"gaps\":[]}");

        var after = LandingGaps.withUnplannedChanges(before, List.of(), DELIVERABLES);

        assertEquals("{\"gaps\":[],\"unplanned_changes\":[]}", after.member("waivers_and_gaps").orElseThrow(),
                "The list stands once and says there is none");
    }

    @Test
    @DisplayName("refuses an envelope whose waivers_and_gaps is no object")
    void refusesAMemberOfAnotherKind() {
        var broken = envelope("[]");
        List<UnplannedChange> none = List.of();

        assertThrows(IllegalArgumentException.class,
                () -> LandingGaps.withUnplannedChanges(broken, none, DELIVERABLES),
                "The member is an object in the schema");
    }

    @Test
    @DisplayName("needs no change of the schema, which leaves the members of waivers_and_gaps open")
    void theSchemaAdmitsTheMember() {
        var schema = SchemaResource.object(SchemaResource.load(
                "de/planmarshall/core/store/landing-envelope.schema.json").get("properties"));
        var member = SchemaResource.object(schema.get("waivers_and_gaps"));

        assertAll(
                () -> assertEquals("object", member.get("type"), "The member is an object"),
                () -> assertFalse(member.containsKey("additionalProperties"), "The schema closes no member of it"),
                () -> assertFalse(member.containsKey("properties"), "The schema types no member of it"));
    }
}
