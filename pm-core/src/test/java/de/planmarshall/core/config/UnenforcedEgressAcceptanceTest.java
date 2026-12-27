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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The operator's acceptance of unenforced egress (Job Runtime § Worker Egress): the consent
 * {@code accept_unenforced_egress}, read from the consent store at every question, so that a withdrawal holds from the
 * next question on, and a store that cannot be read counts as not accepted.
 */
@EnableGeneratorController
@DisplayName("Acceptance of unenforced egress")
class UnenforcedEgressAcceptanceTest {

    // static: the grant instant is read straight back from the stored entry, so no seed can change it
    private static final Instant GRANTED = Instant.ofEpochSecond(
            Generators.longs(1_600_000_000L, 1_900_000_000L).next());

    @TempDir
    Path base;

    private ConsentStore store;
    private UnenforcedEgressAcceptance acceptance;

    @BeforeEach
    void createStore() {
        store = new ConsentStore(ConsentStore.file(base), new TestLocks(), _ -> {
        });
        acceptance = new UnenforcedEgressAcceptance(store);
    }

    private void accept() {
        store.grant(Consent.machine(ConsentKind.ACCEPT_UNENFORCED_EGRESS, GRANTED, Consent.Channel.CLI, null),
                store.read().revision());
    }

    @Test
    @DisplayName("a machine without the consent has not accepted")
    void notAcceptedWithoutTheConsent() {
        assertAll(
                () -> assertFalse(acceptance.getAsBoolean(), "an empty store holds no acceptance"),
                () -> assertTrue(acceptance.current().isEmpty(), "the status shows no acceptance"));
    }

    @Test
    @DisplayName("the stored consent is the acceptance the status shows")
    void acceptedWithTheConsent() {
        accept();

        var shown = acceptance.current().orElseThrow();
        assertAll(
                () -> assertTrue(acceptance.getAsBoolean(), "the stored consent is the acceptance"),
                () -> assertEquals(GRANTED, shown.grantedAt(), "the status shows when it was accepted"),
                () -> assertEquals(Consent.Channel.CLI, shown.channel(), "the status shows the channel used"));
    }

    @Test
    @DisplayName("a withdrawal holds from the next question on, in the same reader")
    void withdrawalHoldsAtTheNextQuestion() {
        accept();
        var before = acceptance.getAsBoolean();

        store.withdraw(ConsentKind.ACCEPT_UNENFORCED_EGRESS, null, store.read().revision());

        assertAll(
                () -> assertTrue(before, "the acceptance held before its withdrawal"),
                () -> assertFalse(acceptance.getAsBoolean(), "the withdrawn acceptance no longer holds"),
                () -> assertTrue(acceptance.current().isEmpty(), "the status shows it no longer"));
    }

    @Test
    @DisplayName("a store that cannot be read counts as not accepted")
    void unreadableStoreIsNotAccepted() throws IOException {
        accept();
        // not JSON at all: the strict reader refuses the document
        Files.writeString(base.resolve("consents.json"), "{ no consents");

        assertAll(
                () -> assertFalse(acceptance.getAsBoolean(), "an unreadable store accepts nothing"),
                () -> assertTrue(acceptance.current().isEmpty(), "an unreadable store shows nothing"));
    }

    @ParameterizedTest(name = "{0} is not the acceptance")
    @EnumSource(value = ConsentKind.class, names = {"SCAN_HARNESSES", "CHECK_UPDATES", "TRANSCRIBE_BROWSER"})
    @DisplayName("another remembered machine consent is no acceptance")
    void anotherKindIsNoAcceptance(ConsentKind kind) {
        store.grant(Consent.machine(kind, GRANTED, Consent.Channel.CLI, null), store.read().revision());

        assertFalse(acceptance.getAsBoolean(), "only its own kind accepts unenforced egress");
    }
}
