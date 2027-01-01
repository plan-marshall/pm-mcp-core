/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The closed consent kinds (Store Schemas § Consent Before Acting): which of them stand for what the runtime does later
 * and which an automatic onboarding run lists. The kinds named here are the rows of the specification's table, so they
 * stay as literals.
 */
@DisplayName("Consent kinds")
class ConsentKindTest {

    @Test
    @DisplayName("accept_unenforced_egress is a closed kind remembered for the machine")
    void acceptUnenforcedEgressIsAMachineKind() {
        var kind = ConsentKind.ACCEPT_UNENFORCED_EGRESS;

        assertAll(
                () -> assertEquals(kind, ConsentKind.of("accept_unenforced_egress").orElseThrow(),
                        "the wire name names the closed kind"),
                () -> assertEquals(ConsentKind.Remembered.MACHINE, kind.remembered(),
                        "the acceptance is kept for the machine"),
                () -> assertTrue(kind.rememberable(), "the acceptance is stored in consents.json"),
                () -> assertFalse(kind.projectScoped(), "the acceptance belongs to no project"));
    }

    @Test
    @DisplayName("the standing kinds are the two of transcription, the acceptance and the five of updates")
    void standingKinds() {
        var standing = EnumSet.noneOf(ConsentKind.class);
        Arrays.stream(ConsentKind.values()).filter(ConsentKind::standing).forEach(standing::add);

        assertEquals(EnumSet.of(ConsentKind.TRANSCRIBE_BROWSER, ConsentKind.TRANSCRIBE_PROVIDER,
                        ConsentKind.ACCEPT_UNENFORCED_EGRESS, ConsentKind.UPDATE_KIT_SKILL, ConsentKind.UPDATE_KIT_SERVER,
                        ConsentKind.UPDATE_PROJECT_SKILL, ConsentKind.INSTALL_RELEASE, ConsentKind.CHECK_KIT_UPDATES), standing,
                "the standing kinds allow what happens later");
    }

    @Test
    @DisplayName("the five update kinds are closed, remembered and standing")
    void updateConsents() {
        var kinds = EnumSet.of(ConsentKind.UPDATE_KIT_SKILL, ConsentKind.UPDATE_KIT_SERVER,
                ConsentKind.UPDATE_PROJECT_SKILL, ConsentKind.INSTALL_RELEASE, ConsentKind.CHECK_KIT_UPDATES);

        assertAll(
                () -> assertEquals(kinds.stream().map(ConsentKind::wireName).collect(Collectors.toSet()),
                        Set.of("update_kit_skill", "update_kit_server", "update_project_skill",
                                "install_release", "check_kit_updates"),
                        "the update kinds use their wire names"),
                () -> assertTrue(kinds.stream().allMatch(ConsentKind::rememberable),
                        "every update kind is remembered in consents.json"),
                () -> assertTrue(kinds.stream().allMatch(ConsentKind::standing),
                        "every update kind is standing"),
                () -> assertTrue(kinds.stream().noneMatch(ConsentKind::listedByAutoRun),
                        "no update kind is listed by auto_run"),
                () -> assertEquals(EnumSet.of(ConsentKind.UPDATE_PROJECT_SKILL),
                        kinds.stream().filter(ConsentKind::projectScoped).collect(Collectors
                                .toCollection(() -> EnumSet.noneOf(ConsentKind.class))),
                        "only update_project_skill is remembered per project"),
                () -> assertEquals(ConsentKind.UPDATE_KIT_SERVER, ConsentKind.of("update_kit_server").orElseThrow(),
                        "a wire name resolves to its update kind"));
    }

    @Test
    @DisplayName("scan_toolchains is a machine onboarding consent listed by auto_run")
    void scanToolchains() {
        var kind = ConsentKind.SCAN_TOOLCHAINS;

        assertAll(
                () -> assertEquals(kind, ConsentKind.of("scan_toolchains").orElseThrow(),
                        "the wire name names the closed kind"),
                () -> assertEquals(ConsentKind.Remembered.MACHINE, kind.remembered(),
                        "the scan is remembered for the machine"),
                () -> assertFalse(kind.projectScoped(), "the scan belongs to no project"),
                () -> assertFalse(kind.standing(), "the scan takes a plain yes"),
                () -> assertTrue(kind.listedByAutoRun(), "auto_run covers the scan"));
    }

    @Test
    @DisplayName("an automatic onboarding run lists no standing kind, no project kind and not itself")
    void autoRunNeverListsTheAcceptance() {
        var listed = EnumSet.noneOf(ConsentKind.class);
        Arrays.stream(ConsentKind.values()).filter(ConsentKind::listedByAutoRun).forEach(listed::add);

        assertAll(
                () -> assertFalse(listed.contains(ConsentKind.ACCEPT_UNENFORCED_EGRESS),
                        "auto_run never accepts unenforced egress"),
                () -> assertFalse(listed.contains(ConsentKind.TRANSCRIBE_BROWSER),
                        "auto_run never asks a transcription kind"),
                () -> assertFalse(listed.contains(ConsentKind.TRANSCRIBE_PROVIDER),
                        "auto_run never asks the provider's kind"),
                () -> assertFalse(listed.contains(ConsentKind.AUTO_RUN), "auto_run does not list itself"),
                () -> assertFalse(listed.contains(ConsentKind.INSPECT_CHECKOUT),
                        "auto_run lists no consent of a project"),
                () -> assertTrue(listed.contains(ConsentKind.SCAN_HARNESSES),
                        "auto_run lists the harness scan it runs"),
                () -> assertTrue(listed.contains(ConsentKind.VERIFY_HARNESS_PROFILE),
                        "auto_run lists a kind never remembered"));
    }
}
