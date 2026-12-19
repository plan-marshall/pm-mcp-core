/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.setup;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.service.IdentityMarkEvent;
import de.planmarshall.core.store.IdentityColour;
import de.planmarshall.core.store.IdentityGlyph;
import de.planmarshall.core.store.IdentityMarkRefusal;
import de.planmarshall.workflow.epic.EpicIdentityActs;

/**
 * The specification states the names of the acts, the refusal, the events, the machine-side record and the closed
 * glyph set the clients read: this test holds the specification files to the constants the engine carries.
 */
@DisplayName("Identity mark specification")
class IdentityMarkSpecificationTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of("../doc/specification", path), StandardCharsets.UTF_8);
    }

    private static String traceability() throws IOException {
        return Files.readString(Path.of("../doc/Traceability.adoc"), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("the state catalogue and the enrolment specification state the acts, refusal and events")
    void specificationStatesTheNames() throws Exception {
        var identity = read("state-catalogue/15-project-onboarding.adoc");
        var epicStart = read("state-catalogue/09-bootstrap-and-lessons.adoc");
        var lifecycle = read("credentials-and-enrolment/02-enrolment-and-project-lifecycle.adoc");
        var epicLedger = read("store-schemas/04-epic-and-change-ledger.adoc");

        assertAll("the specification names of the identity marks",
                () -> assertTrue(identity.contains(ProjectMarkActs.ACT_NAME), "The project onboarding names the act"),
                () -> assertTrue(identity.contains(IdentityMarkRefusal.REASON), "The onboarding names the refusal"),
                () -> assertTrue(identity.contains(IdentityMarkEvent.PROJECT_MARK_CHANGED.wireName()),
                        "The onboarding names the project event"),
                () -> assertTrue(epicStart.contains(EpicIdentityActs.ACT_NAME), "The epic start names the act"),
                () -> assertTrue(epicStart.contains(IdentityMarkRefusal.REASON), "The epic start names the refusal"),
                () -> assertTrue(epicStart.contains(IdentityMarkEvent.EPIC_MARK_CHANGED.wireName()),
                        "The epic start names the epic event"),
                () -> assertTrue(lifecycle.contains(ProjectMarkActs.ACT_NAME), "The lifecycle names the act"),
                () -> assertTrue(lifecycle.contains(IdentityMarkRefusal.REASON), "The lifecycle names the refusal"),
                () -> assertTrue(lifecycle.contains(IdentityMarkEvent.PROJECT_MARK_CHANGED.wireName()),
                        "The lifecycle names the project event"),
                () -> assertTrue(lifecycle.contains(IdentityMarkEvent.EPIC_MARK_CHANGED.wireName()),
                        "The lifecycle names the epic event"),
                () -> assertTrue(lifecycle.contains("epics/<epic_id>/identity.json"),
                        "The lifecycle names the epic machine record"),
                () -> assertTrue(epicLedger.contains("epic.mark_changed"), "The epic ledger names the epic event"),
                () -> assertTrue(epicLedger.contains("identity.json"), "The epic ledger names the identity record"));
    }

    @Test
    @DisplayName("the enrolment store states the closed glyph and colour sets once")
    void enrolmentStoreStatesTheClosedSets() throws Exception {
        var store = read("store-schemas/11-enrolment-store.adoc");

        assertAll("the closed sets are stated in the enrolment store specification",
                () -> assertTrue(Arrays.stream(IdentityGlyph.values())
                                .allMatch(glyph -> store.contains(glyph.wireName())),
                        "Every glyph wire name should be stated"),
                () -> assertTrue(Arrays.stream(IdentityColour.values())
                                .allMatch(colour -> store.contains(colour.wireName())),
                        "Every identity colour wire name should be stated"));
    }

    @Test
    @DisplayName("the traceability names the classes, act, refusal and events of the identity marks")
    void traceabilityNamesTheClasses() throws Exception {
        var traceability = traceability();

        assertAll("the traceability lines of the identity marks",
                () -> assertTrue(traceability.contains("ProjectMark"), "The project mark is traced"),
                () -> assertTrue(traceability.contains("EpicMark"), "The epic mark is traced"),
                () -> assertTrue(traceability.contains("EpicIdentityStore"), "The epic record store is traced"),
                () -> assertTrue(traceability.contains("ProjectMarkActs"), "The project acts are traced"),
                () -> assertTrue(traceability.contains("EpicIdentityActs"), "The epic acts are traced"),
                () -> assertTrue(traceability.contains(ProjectMarkActs.ACT_NAME), "The act name is traced"),
                () -> assertTrue(traceability.contains(IdentityMarkRefusal.REASON), "The refusal name is traced"),
                () -> assertTrue(traceability.contains(IdentityMarkEvent.PROJECT_MARK_CHANGED.wireName()),
                        "The project event name is traced"),
                () -> assertTrue(traceability.contains(IdentityMarkEvent.EPIC_MARK_CHANGED.wireName()),
                        "The epic event name is traced"));
    }
}
