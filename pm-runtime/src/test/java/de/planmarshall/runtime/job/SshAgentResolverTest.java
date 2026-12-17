/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.JobId;

/**
 * The SSH agent socket the enrolment records and the socket list of a CLI-variant {@code git} job that signs with SSH
 * (Credentials &amp; Enrolment § SSH signing): each {@code IdentityAgent} value form, the missing socket and the FIDO
 * key without a reachable agent.
 */
@DisplayName("SSH agent socket resolution")
class SshAgentResolverTest {

    @TempDir
    Path temp;

    private Path home;
    private Path defaultAgent;
    private Path customAgent;
    private SortedMap<String, String> environment;

    @BeforeEach
    void setUp() throws IOException {
        home = Files.createDirectories(temp.resolve("home"));
        defaultAgent = Files.createDirectories(temp.resolve("run")).resolve("ssh-agent.sock");
        customAgent = Files.createDirectories(temp.resolve("custom")).resolve("agent.sock");
        Files.writeString(defaultAgent, "socket");
        Files.writeString(customAgent, "socket");
        environment = new TreeMap<>();
        environment.put("SSH_AUTH_SOCK", defaultAgent.toString());
    }

    private SshAgentResolver.Resolution identity(String value) {
        return SshAgentResolver.fromSshG("host example.test\nidentityagent " + value + "\n", environment, home,
                "example.test");
    }

    @Test
    @DisplayName("the literal SSH_AUTH_SOCK and its environment references resolve to SSH_AUTH_SOCK")
    void authSockForms() {
        var literal = identity("SSH_AUTH_SOCK");
        var dollar = identity("$SSH_AUTH_SOCK");
        var braces = identity("${SSH_AUTH_SOCK}");

        assertAll("the SSH_AUTH_SOCK forms resolve to the environment's socket",
                () -> assertEquals(defaultAgent, literal.socket(), "the literal SSH_AUTH_SOCK resolves"),
                () -> assertEquals(defaultAgent, dollar.socket(), "the short environment reference resolves"),
                () -> assertEquals(defaultAgent, braces.socket(), "the braced environment reference resolves"),
                () -> assertNull(literal.missingCause(), "the existing socket has no missing cause"));
    }

    @Test
    @DisplayName("another environment reference and none resolve as the configuration names")
    void otherReferencesAndNone() throws IOException {
        var other = Files.createDirectories(temp.resolve("other")).resolve("agent.sock");
        Files.writeString(other, "socket");
        environment.put("MY_AGENT", other.toString());
        var custom = identity("${MY_AGENT}");
        var none = identity("none");

        assertAll("another variable and none resolve",
                () -> assertEquals(other, custom.socket(), "another environment reference resolves to its socket"),
                () -> assertNull(none.socket(), "IdentityAgent none resolves no socket"),
                () -> assertNull(none.missingCause(), "IdentityAgent none names no missing socket"));
    }

    @Test
    @DisplayName("a path with ~ or % tokens resolves against home and the host")
    void pathTokens() throws IOException {
        var homeAgent = Files.createDirectories(home.resolve("run")).resolve("ssh-agent.sock");
        Files.writeString(homeAgent, "socket");
        var tilde = identity("~/run/ssh-agent.sock");
        var percentHome = identity("%d/run/ssh-agent.sock");
        var percentHost = identity("%d/run/%h-agent.sock");

        assertAll("a path with ~ or % tokens resolves",
                () -> assertEquals(homeAgent, tilde.socket(), "~ resolves to the operator's home"),
                () -> assertEquals(homeAgent, percentHome.socket(), "%d resolves to the operator's home"),
                () -> assertTrue(percentHost.missingCause().contains("missing"),
                        "a %h token resolves and the absent socket is named"));
    }

    @Test
    @DisplayName("a missing socket and an unsupported reference are reported with their cause")
    void missingSocketAndBadReference() throws IOException {
        Files.delete(defaultAgent);
        var missing = identity("SSH_AUTH_SOCK");
        var unsupported = identity("~/run/%z.sock");

        assertAll("a missing socket and an unsupported token are named",
                () -> assertFalse(missing.reachable(), "a missing socket is not reachable"),
                () -> assertTrue(missing.missingCause().contains("missing"), "the cause says the socket is missing"),
                () -> assertTrue(unsupported.missingCause().contains("unsupported"),
                        "an unsupported token is named"));
    }

    @Test
    @DisplayName("a FIDO key without a reachable agent names the cause; with an agent it does not")
    void fidoKeyWithoutAgent() throws IOException {
        var present = identity("SSH_AUTH_SOCK");
        Files.delete(defaultAgent);
        var missing = identity("SSH_AUTH_SOCK");

        assertAll("a FIDO key needs an agent",
                () -> assertTrue(SshAgentResolver.fidoWithoutAgent("sk-ssh-ed25519@openssh.com", missing).isPresent(),
                        "a FIDO key without a reachable agent names a cause"),
                () -> assertTrue(SshAgentResolver.fidoWithoutAgent("sk-ssh-ed25519@openssh.com", present).isEmpty(),
                        "a FIDO key with a reachable agent needs no cause"),
                () -> assertTrue(SshAgentResolver.fidoWithoutAgent("ssh-ed25519", missing).isEmpty(),
                        "a non-FIDO key needs no agent cause"));
    }

    @Test
    @DisplayName("a git job that signs with SSH lists the recorded agent socket and not SSH_AUTH_SOCK")
    void gitJobListsRecordedSocket() throws IOException {
        var recorded = Files.createDirectories(temp.resolve("recorded")).resolve("agent.sock");
        Files.writeString(recorded, "socket");
        var project = Files.createDirectories(temp.resolve("project"));
        var enrolment = ConfinementFixture.enrolment(project, null, List.of(),
                Map.of("SSH_AUTH_SOCK", defaultAgent.toString()), List.of())
                .toBuilder().sshAgentSocket(recorded.toString()).build();
        var composer = new JobConfinementComposer(temp.resolve("base"), temp.resolve("tmp"), temp.resolve("dev"),
                null);

        var confinement = composer.forJob(enrolment, new JobId("g-0000000000000001"), List.of(), null, null,
                false);

        assertAll("the recorded SSH agent socket is on the git job's socket list",
                () -> assertTrue(confinement.socketPaths().contains(recorded),
                        "the recorded IdentityAgent socket is listed"),
                () -> assertFalse(confinement.socketPaths().contains(defaultAgent),
                        "SSH_AUTH_SOCK is not listed when another agent is recorded"));
    }
}
