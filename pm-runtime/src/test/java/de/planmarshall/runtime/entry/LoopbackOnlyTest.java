/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.entry;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.api.entry.ListenerKind;
import de.planmarshall.runtime.entry.LoopbackOnly.Act;
import de.planmarshall.runtime.entry.LoopbackOnly.Origin;

/**
 * The admission of the loopback-only acts of the documents intake (State Catalogue § Documents as a Source): the
 * listing of files, a move and documents outside the checkout are "accepted only from the terminal client and from a
 * browser on the loopback listener, never from a device on the network". The acts and the origins are the enums of the
 * class under test; the refusal code is the wire contract.
 */
@DisplayName("Loopback-only acts of the documents intake")
class LoopbackOnlyTest {

    @Nested
    @DisplayName("the admission of an act")
    class Admission {

        @ParameterizedTest(name = "{0} is refused from a device on the network")
        @EnumSource(value = Act.class, names = {"FILE_LISTING", "DOCUMENTS_MOVE", "DOCUMENTS_OUTSIDE_CHECKOUT"})
        @DisplayName("a loopback-only act is refused from a device on the network")
        void refusedFromTheNetwork(Act act) {
            assertFalse(LoopbackOnly.admits(act, Origin.NETWORK_DEVICE),
                    "a network device must be refused the act");
        }

        @ParameterizedTest(name = "{0} is admitted from the terminal client")
        @EnumSource(value = Act.class, names = {"FILE_LISTING", "DOCUMENTS_MOVE", "DOCUMENTS_OUTSIDE_CHECKOUT"})
        @DisplayName("a loopback-only act is admitted from the terminal client")
        void admittedFromTheTerminalClient(Act act) {
            assertTrue(LoopbackOnly.admits(act, Origin.TERMINAL_CLIENT),
                    "the terminal client must be admitted the act");
        }

        @ParameterizedTest(name = "{0} is admitted from the loopback listener")
        @EnumSource(value = Act.class, names = {"FILE_LISTING", "DOCUMENTS_MOVE", "DOCUMENTS_OUTSIDE_CHECKOUT"})
        @DisplayName("a loopback-only act is admitted from a browser on the loopback listener")
        void admittedFromTheLoopbackListener(Act act) {
            assertTrue(LoopbackOnly.admits(act, Origin.LOOPBACK_LISTENER),
                    "the loopback listener must be admitted the act");
        }

        @Test
        @DisplayName("matched control: documents in the checkout and their copy are admitted from the network")
        void theOtherActsAreAdmittedFromTheNetwork() {
            assertAll(
                    () -> assertTrue(LoopbackOnly.admits(Act.DOCUMENTS_IN_CHECKOUT, Origin.NETWORK_DEVICE),
                            "checkout documents are admitted from the network"),
                    () -> assertTrue(LoopbackOnly.admits(Act.DOCUMENTS_COPY, Origin.NETWORK_DEVICE),
                            "a copy is admitted from a network device"));
        }

        @Test
        @DisplayName("the acts refused from the network are exactly the acts the enum marks loopback-only")
        void theRefusedActsAreTheLoopbackOnlyActs() {
            var marked = Arrays.stream(Act.values()).filter(Act::loopbackOnly)
                    .collect(Collectors.toCollection(() -> EnumSet.noneOf(Act.class)));
            var refused = Arrays.stream(Act.values()).filter(act -> !LoopbackOnly.admits(act, Origin.NETWORK_DEVICE))
                    .collect(Collectors.toCollection(() -> EnumSet.noneOf(Act.class)));

            assertAll(
                    () -> assertEquals(marked, refused, "the refused acts are the loopback-only acts"),
                    () -> assertEquals(EnumSet.of(Act.FILE_LISTING, Act.DOCUMENTS_MOVE,
                                    Act.DOCUMENTS_OUTSIDE_CHECKOUT), marked,
                            "the catalogue names three loopback-only acts"),
                    () -> assertTrue(Arrays.stream(Act.values()).allMatch(act ->
                                    LoopbackOnly.admits(act, Origin.TERMINAL_CLIENT)
                                            && LoopbackOnly.admits(act, Origin.LOOPBACK_LISTENER)),
                            "this machine is admitted every act of the intake"));
        }
    }

    @Nested
    @DisplayName("the origin of a web request")
    class WebOrigin {

        @Test
        @DisplayName("a request on the loopback listener is the loopback listener")
        void loopback() {
            assertEquals(Origin.LOOPBACK_LISTENER, Origin.ofWeb(ListenerKind.LOOPBACK),
                    "the loopback listener is this machine's browser");
        }

        @Test
        @DisplayName("a request on the LAN listener is a device on the network")
        void lan() {
            assertEquals(Origin.NETWORK_DEVICE, Origin.ofWeb(ListenerKind.LAN),
                    "the LAN listener is a device on the network");
        }

        @Test
        @DisplayName("fail closed: a request whose listener is not known is a device on the network")
        void unknownListenerFailsClosed() {
            assertAll(
                    () -> assertEquals(Origin.NETWORK_DEVICE, Origin.ofWeb(null),
                            "an unknown listener is a device on the network"),
                    () -> assertFalse(Origin.ofWeb(null).onThisMachine(),
                            "an unknown listener is never this machine"));
        }

        @ParameterizedTest(name = "a request on the listener {0} is this machine only on loopback")
        @EnumSource(ListenerKind.class)
        @DisplayName("fail closed: every listener but the loopback one is a device on the network")
        void everyOtherListenerIsTheNetwork(ListenerKind listener) {
            assertEquals(listener == ListenerKind.LOOPBACK, Origin.ofWeb(listener).onThisMachine(),
                    "only the loopback listener is this machine");
        }
    }

    @Nested
    @DisplayName("the refusal of a request")
    class Refusal {

        @Test
        @DisplayName("the refusal is the contract literal loopback_only")
        void refusalCode() {
            assertEquals("loopback_only", LoopbackOnly.REFUSAL, "the refusal code is the wire contract");
        }

        @Test
        @DisplayName("the first refused act of a request is named, in the order of the acts")
        void firstRefusedAct() {
            var acts = Set.of(Act.DOCUMENTS_COPY, Act.DOCUMENTS_OUTSIDE_CHECKOUT, Act.DOCUMENTS_MOVE);

            assertEquals(Optional.of(Act.DOCUMENTS_MOVE), LoopbackOnly.refused(acts, Origin.NETWORK_DEVICE),
                    "the move is the first refused act of the request");
        }

        @Test
        @DisplayName("a request of admitted acts alone is refused no act")
        void noRefusedAct() {
            assertAll(
                    () -> assertEquals(Optional.empty(), LoopbackOnly.refused(
                                    Set.of(Act.DOCUMENTS_IN_CHECKOUT, Act.DOCUMENTS_COPY), Origin.NETWORK_DEVICE),
                            "a checkout copy is refused no act on the network"),
                    () -> assertEquals(Optional.empty(), LoopbackOnly.refused(EnumSet.allOf(Act.class),
                            Origin.LOOPBACK_LISTENER), "the loopback listener is refused no act"),
                    () -> assertEquals(Optional.empty(), LoopbackOnly.refused(EnumSet.allOf(Act.class),
                            Origin.TERMINAL_CLIENT), "the terminal client is refused no act"),
                    () -> assertEquals(Optional.empty(), LoopbackOnly.refused(Set.of(), Origin.NETWORK_DEVICE),
                            "a request of no act is refused no act"));
        }
    }
}
