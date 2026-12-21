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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.JobId;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The SSH agent socket the enrolment records and the socket list of a CLI-variant {@code git} job that signs with SSH
 * (Credentials &amp; Enrolment § SSH signing): each {@code IdentityAgent} value form, the missing socket and the FIDO
 * key without a reachable agent.
 */
@EnableGeneratorController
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
    void otherReferencesAndNone() throws Exception {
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
    void pathTokens() throws Exception {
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
    void missingSocketAndBadReference() throws Exception {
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
    void fidoKeyWithoutAgent() throws Exception {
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
    @DisplayName("a quoted IdentityAgent path with spaces resolves and a relative path is refused")
    void quotedPathWithSpacesAndRelativePath() throws Exception {
        var spacedDirectory = Files.createDirectories(temp.resolve("run dir"));
        var spacedSocket = spacedDirectory.resolve("agent sock.sock");
        Files.writeString(spacedSocket, "socket");
        var quoted = identity("\"" + spacedSocket + "\"");
        var relative = identity("./agent.sock");

        assertAll("the quoted form resolves and the relative path is refused",
                () -> assertEquals(spacedSocket.toAbsolutePath().normalize(), quoted.socket(),
                        "the quoted path with spaces resolves"),
                () -> assertNull(relative.socket(), "a relative IdentityAgent path resolves no socket"),
                () -> assertTrue(relative.missingCause().contains("not absolute"),
                        "the relative path names its cause"));
    }

    @Test
    @DisplayName("the enrolment producer seam records the quoted IdentityAgent socket and guards a FIDO key")
    void enrolmentProducerSeamRecordsSocket() throws Exception {
        var spacedDirectory = Files.createDirectories(temp.resolve("run dir"));
        var spacedSocket = spacedDirectory.resolve("agent sock.sock");
        Files.writeString(spacedSocket, "socket");
        var sshG = "host example.test\nidentityagent \"" + spacedSocket + "\"\n";
        var project = Files.createDirectories(temp.resolve("project"));
        var enrolment = ConfinementFixture.enrolment(project, null, List.of(), Map.of(), List.of());
        SshAgentEnrolment.SshGJob producing = createMock(SshAgentEnrolment.SshGJob.class);
        expect(producing.output("example.test")).andReturn(Optional.of(sshG));
        replay(producing);
        SshAgentEnrolment.SshGJob withholding = createMock(SshAgentEnrolment.SshGJob.class);
        expect(withholding.output("example.test"))
                .andReturn(Optional.of("host example.test\nidentityagent none\n"));
        replay(withholding);
        var produced = SshAgentEnrolment.recordSocket(enrolment, "example.test", producing, home);
        var fidoCause = SshAgentEnrolment.fidoFailure("example.test", "sk-ssh-ed25519@openssh.com", withholding,
                new TreeMap<>(), home);

        assertAll("the producer seam records the socket and the FIDO guard names the cause",
                () -> assertEquals(spacedSocket.toAbsolutePath().normalize().toString(),
                        produced.sshAgentSocket(), "the quoted socket is recorded in the enrolment"),
                () -> assertTrue(fidoCause.isPresent(), "a FIDO key without a reachable agent names a cause"),
                () -> assertTrue(fidoCause.orElseThrow().contains("no agent"),
                        "the FIDO cause names the missing agent"));
    }

    @Test
    @DisplayName("a refused ssh -G job leaves the enrolment unchanged and names the FIDO cause")
    void producerSeamHandlesFailedJobs() throws Exception {
        var project = Files.createDirectories(temp.resolve("project"));
        var enrolment = ConfinementFixture.enrolment(project, null, List.of(), Map.of(), List.of());
        SshAgentEnrolment.SshGJob refused = createMock(SshAgentEnrolment.SshGJob.class);
        expect(refused.output("example.test")).andReturn(Optional.empty()).times(3);
        replay(refused);
        SshAgentEnrolment.SshGJob noSocket = createMock(SshAgentEnrolment.SshGJob.class);
        expect(noSocket.output("example.test")).andReturn(Optional.of("host example.test\nidentityagent none\n"));
        replay(noSocket);

        var unchanged = SshAgentEnrolment.recordSocket(enrolment, "example.test", refused, home);
        var unresolved = SshAgentEnrolment.recordSocket(enrolment, "example.test", noSocket, home);
        var fidoCause = SshAgentEnrolment.fidoFailure("example.test", "sk-ssh-ed25519@openssh.com", refused,
                new TreeMap<>(), home);
        var noCause = SshAgentEnrolment.fidoFailure("example.test", "ssh-ed25519", refused, new TreeMap<>(), home);

        assertAll("a failed ssh -G job leaves the enrolment unchanged",
                () -> assertEquals(enrolment, unchanged, "a failed ssh -G job leaves the enrolment unchanged"),
                () -> assertEquals(enrolment, unresolved, "an unresolved socket leaves the enrolment unchanged"),
                () -> assertTrue(fidoCause.isPresent(), "a failed ssh -G job names the FIDO cause"),
                () -> assertTrue(fidoCause.orElseThrow().contains("no output"), "the FIDO cause names the empty job"),
                () -> assertTrue(noCause.isEmpty(), "a non-FIDO key needs no agent cause"));
    }

    @Test
    @DisplayName("the real ssh -G output fixture is parsed for the IdentityAgent value and the socket")
    void realSshGOutputFixture() throws Exception {
        var sshG = new String(SshAgentResolverTest.class.getResourceAsStream("/ssh-g-example-test.txt")
                .readAllBytes(), StandardCharsets.UTF_8);
        environment.put("MY_AGENT", defaultAgent.toString());

        var resolution = SshAgentResolver.fromSshG(sshG, environment, home, "example.test");

        assertAll("a real ssh -G output fixture resolves the agent socket",
                () -> assertEquals("$MY_AGENT", SshAgentResolver.identityAgent(sshG),
                        "the fixture names the environment reference"),
                () -> assertEquals(defaultAgent, resolution.socket(), "the fixture resolves to the socket"),
                () -> assertTrue(resolution.reachable(), "the fixture socket is reachable"));
    }

    @Test
    @DisplayName("a socket the resolution reports missing is never recorded in the enrolment")
    void missingSocketNeverRecorded() throws Exception {
        var missing = temp.resolve("missing-agent.sock");
        var project = Files.createDirectories(temp.resolve("project"));
        var enrolment = ConfinementFixture.enrolment(project, null, List.of(), Map.of(), List.of());
        SshAgentEnrolment.SshGJob reporting = createMock(SshAgentEnrolment.SshGJob.class);
        expect(reporting.output("example.test"))
                .andReturn(Optional.of("host example.test\nidentityagent " + missing + "\n"));
        replay(reporting);

        var recorded = SshAgentEnrolment.recordSocket(enrolment, "example.test", reporting, home);

        assertEquals(enrolment, recorded, "a missing socket is never recorded in the enrolment");
    }

    @Test
    @DisplayName("an explicit missing IdentityAgent suppresses the ambient SSH_AUTH_SOCK fallback")
    void explicitMissingIdentityAgentSuppressesAmbientFallback() throws Exception {
        var missing = temp.resolve("missing-explicit-agent.sock");
        var project = Files.createDirectories(temp.resolve("project"));
        var enrolment = ConfinementFixture.enrolment(project, null, List.of(),
                Map.of("SSH_AUTH_SOCK", defaultAgent.toString()), List.of());
        SshAgentEnrolment.SshGJob reporting = createMock(SshAgentEnrolment.SshGJob.class);
        expect(reporting.output("example.test"))
                .andReturn(Optional.of("host example.test\nidentityagent " + missing + "\n"));
        replay(reporting);

        var recorded = SshAgentEnrolment.recordSocket(enrolment, "example.test", reporting, home);
        var composer = new JobConfinementComposer(temp.resolve("base"), temp.resolve("tmp"), temp.resolve("dev"),
                null);
        var confinement = composer.forJob(recorded,
                new JobId(RuntimeGenerators.jobIds(JobId.Kind.GIT).next()), List.of(), null, null, false);

        assertAll("a missing explicit IdentityAgent is not replaced by the ambient agent",
                () -> assertNull(recorded.sshAgentSocket(), "the missing socket is not recorded"),
                () -> assertFalse(recorded.buildEnvironment().containsKey("SSH_AUTH_SOCK"),
                        "SSH_AUTH_SOCK is removed from the environment"),
                () -> assertFalse(confinement.socketPaths().contains(defaultAgent),
                        "the ambient agent is not on the git job's socket list"));
    }

    @Test
    @DisplayName("an unreachable explicit selection clears a previously recorded enrolment socket")
    void unreachableSelectionClearsRecordedSocket() throws Exception {
        var missing = temp.resolve("missing-cleared-agent.sock");
        var previous = Files.createDirectories(temp.resolve("previous")).resolve("agent.sock");
        Files.writeString(previous, "socket");
        var project = Files.createDirectories(temp.resolve("project"));
        var enrolment = ConfinementFixture.enrolment(project, null, List.of(), Map.of(), List.of())
                .toBuilder().sshAgentSocket(previous.toString()).build();
        SshAgentEnrolment.SshGJob reporting = createMock(SshAgentEnrolment.SshGJob.class);
        expect(reporting.output("example.test"))
                .andReturn(Optional.of("host example.test\nidentityagent " + missing + "\n"));
        replay(reporting);

        var recorded = SshAgentEnrolment.recordSocket(enrolment, "example.test", reporting, home);

        assertNull(recorded.sshAgentSocket(), "the previous socket is cleared on an explicit miss");
    }

    @Test
    @DisplayName("a socket removed after resolution is reported missing and a FIDO key fails the verification")
    void removedSocketReportedMissing() throws Exception {
        var present = identity("SSH_AUTH_SOCK");
        Files.delete(defaultAgent);
        var removed = identity("SSH_AUTH_SOCK");

        assertAll("a removed socket is never treated as present",
                () -> assertTrue(present.reachable(), "the socket is reachable before it is removed"),
                () -> assertFalse(removed.reachable(), "the removed socket is not reachable"),
                () -> assertTrue(removed.missingCause().contains("missing"), "the cause says it is missing"),
                () -> assertTrue(SshAgentResolver.fidoWithoutAgent("sk-ssh-ed25519@openssh.com", removed).isPresent(),
                        "a FIDO verification fails with the removed socket"));
    }

    @Test
    @DisplayName("a git job that signs with SSH lists the recorded agent socket and not SSH_AUTH_SOCK")
    void gitJobListsRecordedSocket() throws Exception {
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
