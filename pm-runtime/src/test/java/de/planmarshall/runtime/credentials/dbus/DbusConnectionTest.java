/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.credentials.dbus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The D-Bus connection (SASL, Hello and calls over a Unix socket).
 * <p>
 * The call's string argument is generated; the SASL lines, the bus and interface names, the error names and the bus
 * addresses are the D-Bus wire contract. The unique name {@code :1.7} is the fake bus's own fixture value.
 */
@EnableGeneratorController
@DisplayName("DbusConnection: SASL, Hello and calls over a Unix socket")
class DbusConnectionTest {

    private static final long UID = 501;
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    @TempDir
    Path temp;

    private String callArgument;

    @BeforeEach
    void draw() {
        callArgument = Generators.letterStrings(1, 20).next();
    }

    private FakeBus bus(FakeBus.Handler handler) throws Exception {
        return new FakeBus(temp.resolve("bus"), UID, handler);
    }

    @Test
    @DisplayName("the bus object path is the bus name as a path")
    void busPathIsTheBusNameAsAPath() {
        assertEquals("/org/freedesktop/DBus", DbusConnection.BUS_PATH, "bus object path is the bus name as a path");
    }

    @Nested
    @DisplayName("open")
    class Open {

        @Test
        @DisplayName("authenticates with the hex-encoded uid and receives the unique name")
        void hello() throws Exception {
            try (var bus = bus(_ -> null); var connection = DbusConnection.open(temp.resolve("bus"), UID, TIMEOUT)) {
                assertEquals(":1.7", connection.uniqueName(), "bus assigns the unique name :1.7");
                assertEquals(List.of("AUTH EXTERNAL 353031", "BEGIN"), bus.authLines(),
                        "SASL lines carry hex uid and BEGIN");
                assertEquals("Hello", bus.calls().getFirst().member(), "Hello is the first call on the bus");
            }
        }

        @Test
        @DisplayName("fails when the bus refuses the identity")
        void rejected() throws Exception {
            try (var _ = bus(_ -> null)) {
                var socket = temp.resolve("bus");
                var e = assertThrows(DbusException.class, () -> DbusConnection.open(socket, 0, TIMEOUT),
                        "open fails when the bus refuses identity");
                assertEquals("org.freedesktop.DBus.Error.AuthFailed", e.errorName(),
                        "refusal reports AuthFailed error name");
            }
        }

        @Test
        @DisplayName("fails without a bus")
        void noBus() {
            var socket = temp.resolve("missing");

            var e = assertThrows(DbusException.class, () -> DbusConnection.open(socket, UID, TIMEOUT),
                    "open fails without a reachable bus socket");
            assertEquals(DbusException.LOCAL, e.errorName(), "missing socket yields the local error");
        }
    }

    @Nested
    @DisplayName("call")
    class Call {

        @Test
        @DisplayName("returns the reply body of its own serial")
        void reply() throws Exception {
            FakeBus.Handler echo = call -> new FakeBus.Reply("su", List.of(call.member(), 42L));
            try (var _ = bus(echo); var connection = DbusConnection.open(temp.resolve("bus"), UID, TIMEOUT)) {
                var body = connection.call("org.example", "/o", "org.example.I", "Ping", "s", List.of(callArgument));

                assertEquals(List.of("Ping", 42L), body, "reply body carries method name and int");
            }
        }

        @Test
        @DisplayName("throws an error reply with its name")
        void error() throws Exception {
            FakeBus.Handler refuse = _ -> new FakeBus.ErrorReply("org.freedesktop.DBus.Error.ServiceUnknown", "gone");
            try (var _ = bus(refuse); var connection = DbusConnection.open(temp.resolve("bus"), UID, TIMEOUT)) {
                var e = assertThrows(DbusException.class,
                        () -> connection.call("org.example", "/o", "org.example.I", "Ping", "", List.of()),
                        "error reply is thrown as DbusException");

                assertEquals("org.freedesktop.DBus.Error.ServiceUnknown", e.errorName(),
                        "error name is preserved on the exception");
                assertTrue(e.getMessage().contains("gone"), "error message text is kept in the exception");
            }
        }

        @Test
        @DisplayName("gives up after the timeout instead of hanging")
        void timeout() throws Exception {
            try (var _ = bus(_ -> null);
                 var connection = DbusConnection.open(temp.resolve("bus"), UID, Duration.ofMillis(300))) {
                long start = System.nanoTime();
                var e = assertThrows(DbusException.class,
                        () -> connection.call("org.example", "/o", "org.example.I", "Ping", "", List.of()),
                        "call gives up after the short timeout");

                assertTrue(e.getMessage().contains("no answer"), "the failure says the call got no answer");
                assertTrue(Duration.ofNanos(System.nanoTime() - start).toMillis() < 3000,
                        "timeout returns well before the three second mark");
            }
        }
    }

    @Nested
    @DisplayName("sessionBusSocket")
    class SessionBusSocket {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(delimiter = '|', value = {
                "unix:path=/run/user/1000/bus | /run/user/1000/bus",
                "unix:abstract=/tmp/dbus-x,guid=1;unix:path=/tmp/a%20b,guid=2 | /tmp/a b",
                "unix:abstract=/tmp/dbus-x,guid=1 | ''",
                "tcp:host=localhost,port=1 | ''"})
        @DisplayName("takes the first unix:path address, skips abstract sockets")
        void address(String address, String expected) {
            var socket = DbusConnection.sessionBusSocket(Map.of("DBUS_SESSION_BUS_ADDRESS", address));

            assertEquals(expected.isEmpty() ? Optional.empty() : Optional.of(Path.of(expected)), socket,
                    "first unix path address is selected");
        }

        @Test
        @DisplayName("falls back to $XDG_RUNTIME_DIR/bus without an address")
        void runtimeDir() {
            assertEquals(Optional.of(Path.of("/run/user/7/bus")),
                    DbusConnection.sessionBusSocket(Map.of("XDG_RUNTIME_DIR", "/run/user/7")),
                    "XDG_RUNTIME_DIR supplies the fallback bus path");
            assertEquals(Optional.empty(), DbusConnection.sessionBusSocket(new HashMap<>()),
                    "no address and no runtime dir yields empty");
        }
    }
}
