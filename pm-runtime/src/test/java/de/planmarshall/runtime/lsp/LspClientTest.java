/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.lsp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.lsp.LspClient.LspLocation;

/**
 * The LSP client against the fixture language server.
 *
 * <p>
 * The names of the missing server executable and the missing source file are generated. The literals that stay are
 * the contract: the fixture server's modes, the fixture source {@code Main.java} with the positions the server
 * answers for it, the LSP language id {@code java}, the negotiated encoding {@code utf-32}, the fixture diagnostic's
 * message and the request bounds.
 */
@EnableTestLogger
@EnableGeneratorController
@DisplayName("LspClient against a fixture language server")
class LspClientTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    /**
     * The bound of the instance this class starts: it bounds {@code initialize}, the request that never answers and
     * the two shutdown waits of the server that ignores {@code exit} (one for the exit, one after {@code destroy()});
     * a server that dies before {@code initialize} reaches it
     * only as the process exits. The fixture JVM answers the initialize await in
     * 0.3 s to 0.5 s on an idle host and in up to about 1.3 s under load; on a host that runs the module's whole suite
     * beside the build daemon a fixture JVM has been observed taking 2.0 s to 2.7 s, which a 2 s bound failed at the
     * start rather than at the assertion. The bound is therefore 5 s: wide enough for that start, and still a bound the
     * assertions below it demonstrate.
     * <p>
     * One bound serves both roles, the initialize await and the waited request, because {@code LspClient.start} takes
     * one timeout for the whole instance (initialize, every request and the shutdown of {@code close}). That is the
     * client's contract, and a second bound would be a production change no test needs: the 5 s is a bound both roles
     * satisfy, and the two tests assert the refusal {@code Kind.TIMEOUT} and the terminated process, not the value.
     */
    private static final Duration WAITED_BOUND = Duration.ofSeconds(5);

    @TempDir
    Path workspace;

    private Path file;

    @BeforeEach
    void source() throws IOException {
        file = workspace.resolve("Main.java");
        Files.writeString(file, "class Main {\n  void a() {}\n  void b() { a(); }\n}\n");
    }

    @Test
    @DisplayName("initializes, negotiates utf-32, answers definition and shuts down")
    void definition() throws Exception {
        LspClient client = LspClient.start(FixtureLanguageServer.command("location"), workspace, TIMEOUT);
        try (client) {
            client.open(file, "java");

            List<LspLocation> locations = client.definition(file, 2, 13);

            assertEquals("utf-32", client.positionEncoding(), "the client negotiates the utf-32 encoding");
            assertEquals(List.of(new LspLocation(file.toUri().toString(), 3, 4, 3, 9)), locations,
                    "the definition is the fixture's location");
        }
        assertFalse(client.isAlive(), "the server process ended after shutdown and exit");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                RuntimeLogMessages.INFO.LSP_STARTED.resolveIdentifierString());
        LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.LSP_SHUTDOWN_FAILED.resolveIdentifierString());
    }

    @Test
    @DisplayName("reads location links and caches published diagnostics")
    void linksAndDiagnostics() throws Exception {
        try (LspClient client = LspClient.start(FixtureLanguageServer.command("links"), workspace, TIMEOUT)) {
            client.open(file, "java");

            List<LspLocation> locations = client.definition(file, 0, 0);

            assertEquals(List.of(new LspLocation(file.toUri().toString(), 3, 4, 3, 9)), locations,
                    "a location link is read as the fixture location");
            var diagnostics = client.awaitPublishedDiagnostics(file, TIMEOUT);
            assertEquals("fixture diagnostic", diagnostics.getFirst().getMessage().getLeft(),
                    "the published diagnostic is cached");
            assertTrue(client.isAlive(), "the server runs until the client is closed");
        }
    }

    @Test
    @DisplayName("reads a null definition answer as no location")
    void noDefinition() throws Exception {
        try (LspClient client = LspClient.start(FixtureLanguageServer.command("none"), workspace, TIMEOUT)) {
            assertTrue(client.definition(file, 0, 0).isEmpty(), "a null definition answer is no location");
        }
    }

    @Test
    @DisplayName("bounds a request that never answers")
    void timeout() throws Exception {
        try (LspClient client = LspClient.start(FixtureLanguageServer.command("hang"), workspace, WAITED_BOUND)) {
            var refusal = assertThrows(LspException.class, () -> client.definition(file, 0, 0),
                    "a request that never answers is refused");

            assertEquals(LspException.Kind.TIMEOUT, refusal.getKind(), "the refusal is a timeout");
        }
    }

    @Test
    @DisplayName("terminates a server that ignores exit")
    void stubborn() throws Exception {
        LspClient client = LspClient.start(FixtureLanguageServer.command("stubborn"), workspace, WAITED_BOUND);

        client.close();

        assertFalse(client.isAlive(), "a server that ignores exit is terminated");
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.LSP_SHUTDOWN_FAILED.resolveIdentifierString());
    }

    @Test
    @DisplayName("reports a server that cannot start or dies before initialize")
    void startFailures() throws Exception {
        var noServer = workspace.resolve("no-" + Generators.letterStrings(3, 12).next()).toString();
        var missingSource = workspace.resolve("missing-" + Generators.letterStrings(3, 12).next() + ".java");
        var missing = assertThrows(LspException.class,
                () -> LspClient.start(List.of(noServer), workspace, TIMEOUT), "a missing server does not start");
        var dies = assertThrows(LspException.class,
                () -> LspClient.start(FixtureLanguageServer.command("die"), workspace, WAITED_BOUND),
                "a server dying before initialize fails");
        LspException unreadable;
        try (LspClient client = LspClient.start(FixtureLanguageServer.command("location"), workspace, TIMEOUT)) {
            unreadable = assertThrows(LspException.class, () -> client.open(missingSource, "java"),
                    "opening a missing source file fails");
        }

        assertEquals(LspException.Kind.START_FAILED, missing.getKind(), "a missing server is a start failure");
        assertEquals(LspException.Kind.START_FAILED, dies.getKind(), "a dying server is a start failure");
        assertEquals(LspException.Kind.REQUEST_FAILED, unreadable.getKind(),
                "an unreadable source is a request failure");
    }
}
