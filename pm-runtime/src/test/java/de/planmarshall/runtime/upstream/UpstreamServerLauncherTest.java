/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import static org.easymock.EasyMock.anyInt;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.catalogue.ServerTemplate.EnvValue;
import de.planmarshall.core.catalogue.ServerTemplate.State;
import de.planmarshall.core.catalogue.TemplateRef;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.spi.WithheldFilesPort;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.job.UpstreamServerScope;
import de.planmarshall.runtime.job.WorkerEgressProxy;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The launcher of local upstream MCP servers (Job Runtime § Local Upstream MCP Servers; Domain Extensions § Local MCP
 * Server Templates): the effective template is resolved before any spawn and refused as {@code template_unknown} or
 * {@code update_available}, the process runs through {@code pm-exec} with the record's argument vector and environment
 * allowlist, the listed confinement of a server and the egress proxy of its {@code egress_hosts}, and it writes no job record,
 * takes no slot and allocates no job id.
 * <p>
 * Contract literals that stay: the fixture paths and launcher option names, the JSON-RPC method names and protocol
 * response fields, the launcher and template refusals, the variable names {@code HOME}, {@code TMPDIR}, {@code PATH},
 * {@code HTTPS_PROXY}, {@code HTTP_PROXY}, {@code NO_PROXY} and {@code LC_ALL}, the loopback proxy response lines, and
 * the control address {@code 93.184.216.34}. The template ids, versions, digests, arguments and hosts are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@Timeout(value = 90, unit = TimeUnit.SECONDS)
@EnabledOnOs({OS.LINUX, OS.MAC})
@DisplayName("Upstream server launcher")
class UpstreamServerLauncherTest {

    /** The public control address of the worker egress proxy tests. */
    private static final String PUBLIC_IP = "93.184.216.34";

    @TempDir
    Path temp;

    private UpstreamFixture.Pool pool;

    @BeforeEach
    void setUp() throws IOException {
        pool = new UpstreamFixture.Pool(temp);
    }

    @AfterEach
    void tearDown() {
        if (pool != null) {
            pool.close();
        }
    }

    private UpstreamFixture.TemplateSpec fixtureSpec(String id, String version, State state, List<String> env,
            List<String> egressHosts, String... arguments) {
        return UpstreamFixture.template(id, version,
                UpstreamFixture.fixtureArgv(UpstreamFixture.fixtureServer(), arguments), env, egressHosts, state);
    }

    private static String distinct(String value) {
        var other = value;
        while (other.equals(value)) {
            other = UpstreamFixture.templateId();
        }
        return other;
    }

    @Test
    @DisplayName("a template the catalogue does not hold is refused template_unknown before any spawn")
    void unknownTemplateRefusedBeforeSpawn() {
        var held = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER, List.of(),
                List.of());
        var unknown = TemplateRef.parse(distinct(held.id()) + "@" + UpstreamFixture.version());
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var catalogue = UpstreamFixture.catalogue(pool.base, held);
        var launcher = pool.launcher(catalogue);
        var pin = UpstreamFixture.pin(catalogue);

        var refusal = assertThrows(UpstreamRefusal.class,
                () -> launcher.start(unknown, pin, pool.enrolment, owner),
                "the unknown template must be refused before spawn");

        assertAll("The template_unknown refusal",
                () -> assertEquals(UpstreamRefusal.Reason.TEMPLATE_UNKNOWN, refusal.reason(),
                        "the refusal reason is template_unknown"),
                () -> assertEquals("template_unknown", refusal.code(), "the refusal code is template_unknown"),
                () -> assertEquals(unknown, refusal.template(), "the refusal names the template"),
                () -> assertTrue(refusal.getMessage().contains(unknown.text()), "the refusal message names template"),
                () -> assertTrue(UpstreamFixture.launches(pool.argsLog).isEmpty(), "no process was started"));
    }

    @Test
    @DisplayName("a template reference at another version is refused update_available before any spawn")
    void updateAvailableRefusedBeforeSpawn() {
        var version = UpstreamFixture.version();
        var held = fixtureSpec(UpstreamFixture.templateId(), version, State.PER_WORKER, List.of(), List.of());
        var outdated = TemplateRef.parse(held.id() + "@" + distinctVersion(version));
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var catalogue = UpstreamFixture.catalogue(pool.base, held);
        var launcher = pool.launcher(catalogue);
        var pin = UpstreamFixture.pin(catalogue);

        var refusal = assertThrows(UpstreamRefusal.class,
                () -> launcher.start(outdated, pin, pool.enrolment, owner),
                "an outdated template must be refused before spawn");

        assertAll("The update_available refusal",
                () -> assertEquals(UpstreamRefusal.Reason.UPDATE_AVAILABLE, refusal.reason(),
                        "the refusal reason is update_available"),
                () -> assertEquals("update_available", refusal.code(), "the refusal code is update_available"),
                () -> assertEquals(outdated, refusal.template(), "the refusal names the outdated template"),
                () -> assertTrue(refusal.getMessage().contains(outdated.text()), "the message names the template"),
                () -> assertTrue(refusal.getMessage().contains(version), "the message names the effective version"),
                () -> assertTrue(UpstreamFixture.launches(pool.argsLog).isEmpty(), "no process was started"));
    }

    private static String distinctVersion(String version) {
        var other = UpstreamFixture.version();
        while (other.equals(version)) {
            other = UpstreamFixture.version();
        }
        return other;
    }

    private static String distinctPin(String pin) {
        var other = UpstreamFixture.digest();
        while (other.equals(pin)) {
            other = UpstreamFixture.digest();
        }
        return other;
    }

    @Test
    @DisplayName("a template whose recorded pin differs from the effective pin is refused update_available before spawn")
    void pinMismatchRefusedBeforeSpawn() {
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER, List.of(),
                List.of());
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var launcher = pool.launcher(catalogue);
        var recordedPin = distinctPin(UpstreamFixture.pin(catalogue));
        var reference = spec.reference();

        var refusal = assertThrows(UpstreamRefusal.class,
                () -> launcher.start(reference, recordedPin, pool.enrolment, owner),
                "a pin mismatch must be refused before spawn");

        assertAll("The update_available pin refusal",
                () -> assertEquals(UpstreamRefusal.Reason.UPDATE_AVAILABLE, refusal.reason(),
                        "the refusal reason is update_available"),
                () -> assertEquals("update_available", refusal.code(), "the refusal code is update_available"),
                () -> assertEquals(spec.reference(), refusal.template(), "the refusal names the template"),
                () -> assertTrue(refusal.getMessage().contains(UpstreamFixture.pin(catalogue)),
                        "the message names the effective pin"),
                () -> assertTrue(UpstreamFixture.launches(pool.argsLog).isEmpty(), "no process was started"));
    }

    @Test
    @DisplayName("matched control: a held template at current starts")
    void matchedControlCurrentTemplateStarts() throws Exception {
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER, List.of(),
                List.of(), "--telemetry=off");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var launcher = pool.launcher(catalogue);

        var instance = launcher.start(spec.reference(), UpstreamFixture.pin(catalogue), pool.enrolment, owner);
        pool.started.add(instance);
        UpstreamFixture.request(instance, "fixture/ping");

        assertAll("The matched control starts",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(), "the instance is running"),
                () -> assertEquals(1, UpstreamFixture.launches(pool.argsLog).size(), "one launch was recorded"),
                () -> assertEquals(spec.reference(), instance.templateRef(), "the instance names the template"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                RuntimeLogMessages.INFO.UPSTREAM_SERVER_STARTED.resolveIdentifierString());
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
        assertEquals(UpstreamServerInstance.State.ENDED, instance.state(), "the ended instance is retired");
    }

    @Test
    @DisplayName("the launch passes argv, env and confinement; group and socket are the fixture launcher's, not pm-exec's")
    void launchPassesArgvEnvironmentConfinementAndOwnGroup() throws Exception {
        var allowedEnv = List.of("HOME", "TMPDIR", "HTTPS_PROXY", "HTTP_PROXY", "NO_PROXY");
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER, allowedEnv,
                List.of(), "--stdio", "--telemetry=off");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var launcher = pool.launcher(catalogue);

        var instance = launcher.start(spec.reference(), UpstreamFixture.pin(catalogue), pool.enrolment, owner);
        pool.started.add(instance);

        var initialize = UpstreamFixture.request(instance, "initialize");
        var arguments = UpstreamFixture.resultText(UpstreamFixture.request(instance, "fixture/argv"), "argv");
        var environment = UpstreamFixture.environment(UpstreamFixture.request(instance, "fixture/env"));
        // Contract: the program is the first element of the fixture template's argument vector
        var confinement = pool.confinement.forUpstreamServer(pool.enrolment,
                new UpstreamServerScope(instance.id(), spec.argv().getFirst(), null), List.of());
        var expectedLaunch = new ArrayList<>(confinement.launcherArguments());
        expectedLaunch.add("--");
        expectedLaunch.addAll(spec.argv());

        assertAll("The launched child",
                () -> assertEquals("2.0", initialize.member("jsonrpc").flatMap(JsonNode::text).orElseThrow(),
                        "the child speaks JSON-RPC over stdio"),
                () -> assertEquals("upstream-fixture",
                        initialize.member("result").flatMap(result -> result.member("serverInfo"))
                                .flatMap(serverInfo -> serverInfo.member("name")).flatMap(JsonNode::text).orElseThrow(),
                        "the child answers the MCP initialize request"),
                () -> assertEquals("--stdio --telemetry=off", arguments, "the record's argv reaches the child"),
                () -> assertEquals(System.getProperty("user.home"), environment.get("HOME"),
                        "the allowed HOME value reaches the child"),
                () -> assertEquals(pool.systemTemp.toString(), environment.get("TMPDIR"),
                        "the allowed TMPDIR value reaches the child"),
                () -> assertFalse(environment.containsKey("PATH"), "a variable outside the allowlist is absent"),
                () -> assertFalse(environment.containsKey("LC_ALL"), "no unlisted locale reaches the child"),
                () -> assertTrue(environment.get("HTTPS_PROXY").startsWith("http://127.0.0.1:"),
                        "the allowlisted HTTPS_PROXY names the egress proxy"),
                () -> assertEquals(environment.get("HTTPS_PROXY"), environment.get("HTTP_PROXY"),
                        "the allowlisted HTTP_PROXY names the egress proxy"),
                () -> assertEquals("localhost,127.0.0.1", environment.get("NO_PROXY"),
                        "the allowlisted NO_PROXY keeps loopback"),
                () -> assertEquals(1, UpstreamFixture.launches(pool.argsLog).size(), "one launch was recorded"),
                () -> assertEquals("--listed-read", expectedLaunch.getFirst(),
                        "the server's read set is the listed one"),
                () -> assertFalse(expectedLaunch.contains("--deny-read"), "a listed read set denies nothing"),
                () -> assertEquals(expectedLaunch, UpstreamFixture.launches(pool.argsLog).getFirst(),
                        "the launcher receives confinement and record argv"),
                () -> assertEquals(instance.pid(), UpstreamFixture.processGroup(instance.pid()),
                        "the child is its own process group leader"),
                () -> assertFalse(UpstreamFixture.listensOnTcp(instance.pid()),
                        "the child opens no listening TCP socket"));
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
    }

    /**
     * What the fixture's own start adds: the shell's variables, the one of macOS, and the {@code LC_CTYPE} Python sets
     * for itself when it starts without a locale.
     */
    private static final Set<String> SET_BY_THE_FIXTURE = Set.of("PWD", "OLDPWD", "SHLVL", "_",
            "__CF_USER_TEXT_ENCODING", "LC_CTYPE");

    private Map<String, String> environmentOf(UpstreamFixture.TemplateSpec spec) throws Exception {
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var instance = pool.start(catalogue, spec, owner);
        var environment = new TreeMap<>(UpstreamFixture.environment(UpstreamFixture.request(instance, "fixture/env")));
        environment.keySet().removeAll(SET_BY_THE_FIXTURE);
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
        return environment;
    }

    @Test
    @DisplayName("the server gets the allowlisted variables and the fixed values of its record, and nothing else")
    void launchHandsOverTheFixedValues() throws Exception {
        var mode = new EnvValue("SAMPLE_MODE", Generators.letterStrings(4, 12).next());
        var directory = new EnvValue("SAMPLE_STATE_DIR", "/var/lib/" + Generators.letterStrings(4, 12).next());
        var plain = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER,
                List.of("HOME", "TMPDIR"), List.of(), "--stdio");
        var allowlisted = Map.of("HOME", System.getProperty("user.home"), "TMPDIR", pool.systemTemp.toString());
        var expected = new TreeMap<>(allowlisted);
        expected.put(mode.name(), mode.value());
        expected.put(directory.name(), directory.value());

        var fixed = environmentOf(plain.fixing(mode, directory));
        var control = environmentOf(plain);

        assertAll("The environment of the server",
                () -> assertEquals(expected, fixed, "allowlisted and fixed variables, nothing else"),
                () -> assertEquals(new TreeMap<>(allowlisted), control, "without fixed values nothing is added"));
    }

    @Test
    @DisplayName("a fixed value that names a path adds nothing to the confinement")
    void aFixedPathGrantsNothing() throws Exception {
        var outside = Files.createDirectories(temp.resolve("outside"));
        var plain = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER, List.of(),
                List.of(), "--stdio");

        environmentOf(plain);
        environmentOf(plain.fixing(new EnvValue("SAMPLE_STATE_DIR", outside.toString())));
        var launches = UpstreamFixture.launches(pool.argsLog);

        assertAll("The confinement beside a fixed path",
                () -> assertEquals(2, launches.size(), "both servers were launched"),
                () -> assertEquals(launches.getFirst(), launches.getLast(), "the fixed path grants nothing"),
                () -> assertFalse(launches.getLast().contains(outside.toString()), "the path is in no grant"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATH", "HTTPS_PROXY", "NODE_OPTIONS", "SAMPLE_TOKEN"})
    @DisplayName("a record that reached the launcher unchecked fixes no variable it may not: nothing is spawned")
    void anUncheckedFixedValueStartsNothing(String name) {
        var value = Generators.letterStrings(8, 16).next();
        var valid = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER, List.of(),
                List.of(), "--stdio");
        var unchecked = UpstreamFixture.unchecked(UpstreamFixture.catalogue(pool.base, valid),
                new EnvValue(name, value));
        var launcher = pool.launcher(unchecked);
        var reference = valid.reference();
        var pin = UpstreamFixture.pin(unchecked);
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> launcher.start(reference, pin, pool.enrolment, owner), "the fixed value refuses the start");

        assertAll("The refused start",
                () -> assertTrue(refusal.getMessage().contains(name), "the refusal names the variable"),
                () -> assertFalse(refusal.getMessage().contains(value), "the refusal does not contain the value"),
                () -> assertTrue(UpstreamFixture.launches(pool.argsLog).isEmpty(), "no process was started"));
    }

    @Test
    @DisplayName("a shared instance's confinement grants its worktree and lists the withheld files it is given")
    void sharedLaunchGrantsItsWorktreeAndListsTheWithheldFiles() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve(Generators.letterStrings(4, 12).next()));
        // Contract: .env is a name on the compiled list of ignored secret files
        var secret = worktree.resolve(".env");
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.SHARED, List.of(),
                List.of(), "--stdio");
        var owner = UpstreamServerOwner.worktree(worktree);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        WithheldFilesPort port = createMock(WithheldFilesPort.class);
        expect(port.withheldFiles(List.of(pool.projectRoot.toAbsolutePath().normalize())))
                .andReturn(List.of(secret)).once();
        replay(port);

        var instance = pool.launcher(catalogue, port).start(spec.reference(), UpstreamFixture.pin(catalogue),
                pool.enrolment, owner);
        pool.started.add(instance);
        UpstreamFixture.request(instance, "fixture/ping");

        var expected = pool.confinement.forUpstreamServer(pool.enrolment,
                new UpstreamServerScope(instance.id(), spec.argv().getFirst(), worktree), List.of(secret));
        var expectedLaunch = new ArrayList<>(expected.launcherArguments());
        expectedLaunch.add("--");
        expectedLaunch.addAll(spec.argv());
        assertAll("The shared launch",
                () -> assertEquals(expectedLaunch, UpstreamFixture.launches(pool.argsLog).getFirst(),
                        "the launcher receives the listed confinement"),
                () -> assertEquals(List.of(secret), expected.withheldPaths(), "the listed files are withheld"));
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO,
                RuntimeLogMessages.INFO.UPSTREAM_FILES_WITHHELD.resolveIdentifierString());
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.INFO, secret.toString());
        LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.UPSTREAM_WITHHELD_FILES_NOT_LISTED.resolveIdentifierString());
        verify(port);
    }

    @Test
    @DisplayName("a worktree a link below the project root leads to is listed beside the root")
    void aLinkedWorktreeOutsideTheRootIsListedToo() throws Exception {
        var checkout = Files.createDirectories(temp.resolve(Generators.letterStrings(4, 12).next()));
        var link = Files.createSymbolicLink(pool.projectRoot.resolve(Generators.letterStrings(4, 12).next()),
                checkout);
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.SHARED, List.of(),
                List.of(), "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        WithheldFilesPort port = createMock(WithheldFilesPort.class);
        expect(port.withheldFiles(List.of(pool.projectRoot.toAbsolutePath().normalize(),
                link.toAbsolutePath().normalize()))).andReturn(List.of()).once();
        replay(port);

        var instance = pool.launcher(catalogue, port).start(spec.reference(), UpstreamFixture.pin(catalogue),
                pool.enrolment, UpstreamServerOwner.worktree(link));
        pool.started.add(instance);

        assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(), "the linked worktree's server starts");
        verify(port);
    }

    @Test
    @DisplayName("a worktree outside the project root is listed for ignored secret files beside the root")
    void aWorktreeOutsideTheRootIsListedToo() throws Exception {
        var worktree = Files.createDirectories(temp.resolve(Generators.letterStrings(4, 12).next()));
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.SHARED, List.of(),
                List.of(), "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        WithheldFilesPort port = createMock(WithheldFilesPort.class);
        expect(port.withheldFiles(List.of(pool.projectRoot.toAbsolutePath().normalize(),
                worktree.toAbsolutePath().normalize()))).andReturn(List.of()).once();
        replay(port);

        var instance = pool.launcher(catalogue, port).start(spec.reference(), UpstreamFixture.pin(catalogue),
                pool.enrolment, UpstreamServerOwner.worktree(worktree));
        pool.started.add(instance);

        assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(), "the server of the worktree starts");
        verify(port);
    }

    @Test
    @DisplayName("a launcher without a listing of ignored secret files reports that at the start")
    void aLauncherWithoutAListingReportsIt() throws Exception {
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER, List.of(),
                List.of(), "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);

        var instance = pool.start(catalogue, spec, UpstreamServerOwner.worker(UpstreamFixture.workerId()));

        assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(), "the server starts without a listing");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                RuntimeLogMessages.WARN.UPSTREAM_WITHHELD_FILES_NOT_LISTED.resolveIdentifierString());
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, instance.id());
    }

    @Test
    @DisplayName("a listing that cannot be read starts no server and leaves no pending start")
    void anUnreadableListingStartsNoServer() throws Exception {
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER, List.of(),
                List.of(), "--stdio");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var failure = Generators.letterStrings(8, 24).next();
        WithheldFilesPort port = createMock(WithheldFilesPort.class);
        expect(port.withheldFiles(anyObject())).andThrow(new IOException(failure)).once();
        replay(port);
        var launcher = pool.launcher(catalogue, port);

        var thrown = assertThrows(IOException.class, () -> launcher.start(spec.reference(),
                UpstreamFixture.pin(catalogue), pool.enrolment, owner), "an unreadable listing fails the start");
        var retried = pool.start(catalogue, spec, owner);
        UpstreamFixture.request(retried, "fixture/ping");

        assertAll("The failed listing",
                () -> assertEquals(failure, thrown.getMessage(), "the listing's fault reaches the caller"),
                () -> assertEquals(1, UpstreamFixture.launches(pool.argsLog).size(),
                        "only the retried start spawned a process"),
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, retried.state(),
                        "the reservation was released for a retry"));
        verify(port);
    }

    @Test
    @DisplayName("a template with egress_hosts and no proxy variable in its allowlist is refused before any spawn")
    void egressHostsWithoutAProxyVariableAreRefused() {
        var host = RuntimeGenerators.shortWords().next() + ".test:" + Generators.integers(1, 65535).next();
        // Contract: HOME and NO_PROXY are allowlist names that carry no route to the egress proxy
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER,
                List.of("HOME", "NO_PROXY"), List.of(host), "--stdio");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);

        var refusal = assertThrows(UpstreamRefusal.class, () -> pool.start(catalogue, spec, owner),
                "egress hosts without a proxy variable are refused");

        assertAll("The proxy refusal",
                () -> assertEquals(UpstreamRefusal.Reason.PROXY_NOT_ALLOWLISTED, refusal.reason(),
                        "the reason is proxy_not_allowlisted"),
                () -> assertEquals(spec.reference(), refusal.template(), "the refusal names the template"),
                () -> assertTrue(UpstreamFixture.launches(pool.argsLog).isEmpty(), "no process is spawned"),
                () -> assertTrue(pool.registry.awaitQuiet(pool.clock.instant()), "no start stays pending"));
    }

    @Test
    @DisplayName("a template with egress_hosts and HTTP_PROXY alone is refused before any reservation or process")
    void egressHostsWithHttpProxyAloneAreRefused() {
        var host = RuntimeGenerators.shortWords().next() + ".test:" + Generators.integers(1, 65535).next();
        // Contract: HTTP_PROXY is the allowlist name that carries no route for HTTPS, the proxy serves CONNECT alone
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER,
                List.of("HTTP_PROXY"), List.of(host), "--stdio");
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);

        var refusal = assertThrows(UpstreamRefusal.class, () -> pool.start(catalogue, spec, owner),
                "egress hosts with HTTP_PROXY alone are refused");

        assertAll("The refusal of HTTP_PROXY alone",
                () -> assertEquals(UpstreamRefusal.Reason.PROXY_NOT_ALLOWLISTED, refusal.reason(),
                        "the reason is proxy_not_allowlisted"),
                () -> assertEquals(spec.reference(), refusal.template(), "the refusal names the template"),
                () -> assertTrue(refusal.getMessage().contains("HTTPS_PROXY"), "the message names HTTPS_PROXY"),
                () -> assertTrue(UpstreamFixture.launches(pool.argsLog).isEmpty(), "no process is spawned"),
                () -> assertTrue(pool.registry.awaitQuiet(pool.clock.instant()), "no start stays pending"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"HTTPS_PROXY", "HTTPS_PROXY,HTTP_PROXY", "HTTP_PROXY,HTTPS_PROXY"})
    @DisplayName("a template with egress_hosts and HTTPS_PROXY, alone or beside HTTP_PROXY, starts (matched control)")
    void egressHostsWithHttpsProxyStart(String variables) throws Exception {
        var host = RuntimeGenerators.shortWords().next() + ".test:" + Generators.integers(1, 65535).next();
        var allowlist = List.of(variables.split(","));
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER,
                allowlist, List.of(host), "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);

        var instance = pool.start(catalogue, spec, UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        var environment = UpstreamFixture.environment(UpstreamFixture.request(instance, "fixture/env"));

        assertAll("The allowlisted HTTPS_PROXY",
                () -> assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(),
                        "the server starts with HTTPS_PROXY"),
                () -> assertTrue(allowlist.stream().allMatch(
                                variable -> environment.get(variable).startsWith("http://127.0.0.1:")),
                        "every named variable carries the egress proxy"));
    }

    @Test
    @DisplayName("a template without egress_hosts needs no proxy variable (matched control)")
    void noEgressHostsNeedNoProxyVariable() throws Exception {
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER,
                List.of("HOME"), List.of(), "--stdio");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);

        var instance = pool.start(catalogue, spec, UpstreamServerOwner.worker(UpstreamFixture.workerId()));

        assertEquals(UpstreamServerInstance.State.RUNNING, instance.state(), "a server without hosts starts");
    }

    @Test
    @DisplayName("the egress proxy admits the record's hosts and refuses any other destination")
    void egressProxyAdmitsOnlyRecordHosts() throws Exception {
        var allowed = RuntimeGenerators.shortWords().next() + ".test:"
                + Generators.integers(1, 65535).next();
        var denied = RuntimeGenerators.shortWords().next() + ".test:"
                + Generators.integers(1, 65535).next();
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER,
                List.of("HTTPS_PROXY", "HTTP_PROXY", "NO_PROXY"), List.of(allowed));
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        WorkerEgressProxy.Resolver resolver = createMock(WorkerEgressProxy.Resolver.class);
        expect(resolver.resolve(anyString())).andReturn(List.of(InetAddress.getByName(PUBLIC_IP))).anyTimes();
        replay(resolver);
        WorkerEgressProxy.TunnelConnector connector = createMock(WorkerEgressProxy.TunnelConnector.class);
        connector.connect(anyObject(Socket.class), anyObject(InetAddress.class), anyInt());
        expectLastCall().andAnswer(() -> null).once();
        replay(connector);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var launcher = pool.launcher(catalogue, resolver, connector);

        var instance = launcher.start(spec.reference(), UpstreamFixture.pin(catalogue), pool.enrolment, owner);
        pool.started.add(instance);
        var environment = UpstreamFixture.environment(UpstreamFixture.request(instance, "fixture/env"));
        var proxy = URI.create(environment.get("HTTPS_PROXY"));

        var admittedStatus = connectStatus(proxy, allowed);
        var refusedStatus = connectStatus(proxy, denied);

        assertAll("The egress proxy of the instance",
                () -> assertEquals(200, admittedStatus, "the record's egress host tunnels"),
                () -> assertEquals(403, refusedStatus, "another destination is refused"),
                () -> verify(connector),
                () -> assertTrue(pool.auditEvents.stream().anyMatch(event -> AuditEvent.EGRESS_REFUSED
                                .equals(event.event()) && denied.equals(event.details().get(AuditEvent.DETAIL_DESTINATION))),
                        "the refused destination is audited"));
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
    }

    private static int connectStatus(URI proxy, String destination) throws IOException {
        try (var socket = new Socket(proxy.getHost(), proxy.getPort())) {
            var request = ("CONNECT " + destination + " HTTP/1.1\r\nHost: " + destination + "\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII);
            socket.getOutputStream().write(request);
            socket.getOutputStream().flush();
            var status = readHeadLine(socket.getInputStream());
            var columns = status.strip().split(" ");
            return Integer.parseInt(columns[1]);
        }
    }

    private static String readHeadLine(InputStream input) throws IOException {
        var bytes = new byte[256];
        int length = 0;
        int read;
        while ((read = input.read()) != -1) {
            if (read == '\n') {
                break;
            }
            if (read != '\r' && length < bytes.length) {
                bytes[length++] = (byte) read;
            }
        }
        return new String(bytes, 0, length, StandardCharsets.US_ASCII);
    }

    @Test
    @DisplayName("the launch writes no job record, takes no slot and allocates no job id")
    void launchWritesNoJobRecordNoSlotNoJobId() throws Exception {
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER, List.of(),
                List.of());
        var owner = UpstreamServerOwner.worker(UpstreamFixture.workerId());
        var projectJobs = JobRecordStore.ofProject(pool.base, pool.enrolment.projectId());
        var machineJobs = JobRecordStore.ofMachine(pool.base);
        var modelSlots = pool.base.resolve("state/model-slots.json");
        var buildSlots = pool.base.resolve("state/build-slots.json");
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var launcher = pool.launcher(catalogue);
        var projectBefore = projectJobs.records().size();
        var machineBefore = machineJobs.records().size();
        assertAll("No job state exists before the launch",
                () -> assertEquals(0, projectBefore, "the project starts with no job record"),
                () -> assertEquals(0, machineBefore, "the machine starts with no job record"),
                () -> assertFalse(Files.exists(modelSlots), "no model slot store exists before the launch"),
                () -> assertFalse(Files.exists(buildSlots), "no build slot store exists before the launch"));

        var instance = launcher.start(spec.reference(), UpstreamFixture.pin(catalogue), pool.enrolment, owner);
        pool.started.add(instance);
        UpstreamFixture.request(instance, "fixture/ping");

        assertAll("No job state is written by the pool process",
                () -> assertEquals(projectBefore, projectJobs.records().size(), "the project gains no job record"),
                () -> assertEquals(machineBefore, machineJobs.records().size(), "the machine gains no job record"),
                () -> assertFalse(Files.exists(modelSlots), "no model slot store is written"),
                () -> assertFalse(Files.exists(buildSlots), "no build slot store is written"),
                () -> assertTrue(JobId.parse(instance.id()).isEmpty(), "the instance id is no job id"),
                () -> assertEquals(1, UpstreamFixture.launches(pool.argsLog).size(), "one process was launched"));
        pool.registry.workerEnded(owner.id());
        UpstreamFixture.awaitProcessExit(instance);
    }

    @Test
    @DisplayName("a shared template reuses the live instance for a second start in the same worktree")
    void sharedTemplateReusesLiveInstance() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("wt"));
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.SHARED, List.of(),
                List.of());
        var owner = UpstreamServerOwner.worktree(worktree);
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var launcher = pool.launcher(catalogue);

        var first = launcher.start(spec.reference(), pin, pool.enrolment, owner);
        pool.started.add(first);
        UpstreamFixture.request(first, "fixture/ping");
        var second = launcher.start(spec.reference(), pin, pool.enrolment, owner);

        assertSame(first, second, "the second shared start returns the live instance");
        assertEquals(1, UpstreamFixture.launches(pool.argsLog).size(), "no second process was started");
        pool.registry.worktreeRemoved(worktree);
        UpstreamFixture.awaitProcessExit(first);
    }

    @Test
    @DisplayName("a shared template with a changed effective pin starts a new instance")
    void sharedTemplateChangedPinStartsNewInstance() throws Exception {
        var worktree = Files.createDirectories(pool.projectRoot.resolve("worktree"));
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.SHARED, List.of(),
                List.of());
        var owner = UpstreamServerOwner.worktree(worktree);
        var oldCatalogue = UpstreamFixture.catalogue(pool.base, spec);
        var oldPin = UpstreamFixture.pin(oldCatalogue);
        var oldLauncher = pool.launcher(oldCatalogue);
        var first = oldLauncher.start(spec.reference(), oldPin, pool.enrolment, owner);
        pool.started.add(first);
        UpstreamFixture.request(first, "fixture/ping");
        var newCatalogue = UpstreamFixture.catalogue(pool.base, spec);
        var newPin = UpstreamFixture.pin(newCatalogue);
        while (newPin.equals(oldPin)) {
            newCatalogue = UpstreamFixture.catalogue(pool.base, spec);
            newPin = UpstreamFixture.pin(newCatalogue);
        }
        var launcherCatalogue = newCatalogue;
        var launcherPin = newPin;
        var second = pool.launcher(launcherCatalogue).start(spec.reference(), launcherPin, pool.enrolment, owner);
        pool.started.add(second);
        UpstreamFixture.request(second, "fixture/ping");

        assertAll("The changed-pin shared start",
                () -> assertNotEquals(oldPin, launcherPin, "the effective pins differ"),
                () -> assertNotSame(first, second, "the new pin starts a new instance"),
                () -> assertNotEquals(first.id(), second.id(), "the new instance carries a new id"),
                () -> assertEquals(2, UpstreamFixture.launches(pool.argsLog).size(), "two processes were launched"));
        pool.registry.worktreeRemoved(worktree);
        UpstreamFixture.awaitProcessExit(first);
        UpstreamFixture.awaitProcessExit(second);
    }

    @Test
    @DisplayName("a per_worker template started for a second worker starts a second instance")
    void perWorkerTemplateStartsSecondInstanceForSecondWorker() throws Exception {
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER, List.of(),
                List.of());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var launcher = pool.launcher(catalogue);

        var first = launcher.start(spec.reference(), pin, pool.enrolment,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        pool.started.add(first);
        var second = launcher.start(spec.reference(), pin, pool.enrolment,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        UpstreamFixture.request(first, "fixture/ping");
        UpstreamFixture.request(second, "fixture/ping");

        assertAll("Two per-worker starts",
                () -> assertNotSame(first, second, "the second worker gets another instance"),
                () -> assertNotEquals(first.id(), second.id(), "the instances have distinct ids"),
                () -> assertEquals(2, UpstreamFixture.launches(pool.argsLog).size(), "two launches were recorded"));
        pool.registry.endIdle();
        UpstreamFixture.awaitProcessExit(first);
        UpstreamFixture.awaitProcessExit(second);
    }

    @Test
    @DisplayName("the instance id is unique and outside the job-id vocabulary")
    void instanceIdIsUniqueAndNoJobId() throws Exception {
        var spec = fixtureSpec(UpstreamFixture.templateId(), UpstreamFixture.version(), State.PER_WORKER, List.of(),
                List.of());
        var catalogue = UpstreamFixture.catalogue(pool.base, spec);
        var pin = UpstreamFixture.pin(catalogue);
        var launcher = pool.launcher(catalogue);
        var first = launcher.start(spec.reference(), pin, pool.enrolment,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        pool.started.add(first);
        var second = launcher.start(spec.reference(), pin, pool.enrolment,
                UpstreamServerOwner.worker(UpstreamFixture.workerId()));
        pool.started.add(second);

        assertAll("The instance ids",
                () -> assertFalse(first.id().isBlank(), "the instance id is not blank"),
                () -> assertNotEquals(first.id(), second.id(), "the instance ids are distinct"),
                () -> assertTrue(JobId.parse(first.id()).isEmpty(), "the instance id is no job id"));
        pool.registry.endIdle();
        UpstreamFixture.awaitProcessExit(first);
        UpstreamFixture.awaitProcessExit(second);
    }
}
