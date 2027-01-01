/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.net.ssl.SSLContext;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.api.MachinePaths;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.runtime.enrolment.EnrolmentWiring;
import de.planmarshall.runtime.start.AuditChainVerification;
import de.planmarshall.runtime.start.StartupSequence;
import de.planmarshall.runtime.test.TestBases;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.worker.EndCause;
import de.planmarshall.runtime.worker.PlanWorkerEnding;

/**
 * The integration guard of {@code PM-WATCH-TOOL-30} for the archive source, with a recording fixture archive server
 * (Kits § Intake, <em>Fetch and pin</em>; Credentials &amp; Enrolment § The Kit's Fetches): the fetch of an archive at
 * its pin makes the one request to the source's host and nothing else; the lookup makes only the lookup; a start of the
 * runtime, a plan run and a project onboarding without a kit act make no request; an archive whose SHA-256 differs and a
 * fetch beyond its bound each end refused with nothing written; a local directory and a checkout path are read in place
 * without a request. The git half of the Guard (a recording fixture git host) belongs to the providers epic.
 */
@EnableMockWebServer(useHttps = true)
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("Kit fetch integration guard")
class KitFetchIT {

    private final Routing routing = new Routing();
    private MockWebServer server;
    private URI root;
    private SSLContext sslContext;
    private Instant now;
    private ArchiveFetcher fetcher;
    private ReleaseLookup lookup;

    @TempDir
    Path intakeDirectory;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(MockWebServer mockWebServer, URIBuilder uriBuilder, SSLContext context) {
        server = mockWebServer;
        root = uriBuilder.build().resolve("/");
        sslContext = context;
        now = Instant.ofEpochSecond(Generators.longs(1_800_000_000L, 1_900_000_000L).next());
        fetcher = new ArchiveFetcher(SourceCredential.none(), sslContext);
        lookup = new ReleaseLookup(SourceCredential.none(), sslContext, Clock.fixed(now, ZoneOffset.UTC));
    }

    private static String word() {
        return Generators.letterStrings(4, 16).next();
    }

    private static String digest(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 is required", failure);
        }
    }

    private Path[] entries(Path directory) throws IOException {
        try (var stream = Files.list(directory)) {
            return stream.toArray(Path[]::new);
        }
    }

    @Test
    @DisplayName("the fetch of an archive at its pin makes the one request to the source's host and nothing else")
    void archiveFetchMakesOneRequest() {
        var path = "/" + word();
        var content = word() + "-" + word();
        routing.on("GET", path, Routing.response(200, content, Map.of()));
        var request = new ArchiveFetcher.Source.Remote(root.resolve(path),
                digest(content.getBytes(StandardCharsets.UTF_8)), 1024, Duration.ofSeconds(5));

        var result = fetcher.fetch(request, intakeDirectory);

        var fetched = assertInstanceOf(ArchiveFetcher.Result.Fetched.class, result, "the archive is fetched");
        assertAll("the archive fetch makes exactly one request and writes only the archive",
                () -> assertEquals(content, Files.readString(fetched.location()),
                        "the placed archive carries the source body"),
                () -> assertEquals(1, routing.requests().size(), "the fetch makes exactly one request"),
                () -> assertEquals(1, server.getRequestCount(), "the fixture server saw one request"),
                () -> assertEquals("GET", routing.requests().getFirst().getMethod(),
                        "the fetch is a GET request"),
                () -> assertEquals(path, routing.requests().getFirst().getTarget(),
                        "the fetch targets the source's path"),
                () -> assertEquals(1, entries(intakeDirectory).length,
                        "only the placed archive remains in the intake"));
    }

    @Test
    @DisplayName("the lookup makes only the lookup request and writes nothing")
    void releaseLookupMakesOnlyItsRequest() {
        var path = "/" + word();
        var latest = word();
        routing.on("GET", path, Routing.json(200, "{\"latest_release\":\"" + latest + "\",\"published\":\"" + now + "\"}"));

        var result = lookup.lookup(new ReleaseLookup.Request(root.resolve(path), now.minus(Duration.ofDays(3)),
                root));

        var newer = assertInstanceOf(ReleaseLookup.Result.Newer.class, result, "the lookup reports a release");
        assertAll("the lookup makes only the lookup and writes nothing",
                () -> assertEquals(latest, newer.release(), "the lookup reports the source's latest release"),
                () -> assertEquals(1, routing.requests().size(), "the lookup makes exactly one request"),
                () -> assertEquals(1, server.getRequestCount(), "the fixture server saw one request"),
                () -> assertEquals("GET", routing.requests().getFirst().getMethod(),
                        "the lookup is a GET request"),
                () -> assertEquals(path, routing.requests().getFirst().getTarget(),
                        "the lookup targets the source's path"),
                () -> assertEquals(0, entries(intakeDirectory).length,
                        "the lookup writes nothing into the intake directory"));
    }

    /**
     * The guarded section of the no-kit-act guard: a runtime start, a project onboarding and a plan worker end, with
     * one act run between them. The guard passes an act that does nothing; its matched control passes one kit act, so
     * the counts the guard asserts as zero are shown to move when a kit act runs inside the section.
     *
     * @param actInsideTheSection what runs inside the section, after the runtime start
     */
    private void startOnboardAndEndAPlan(Runnable actInsideTheSection) throws Exception {
        var runtimeBase = TestBases.create("pkrs");
        try {
            var paths = new MachinePaths(runtimeBase, MachinePaths.Os.current());
            List<AuditEvent> events = new CopyOnWriteArrayList<>();
            var outcome = new StartupSequence(paths, System.getProperty("user.name"), AuditChainVerification.NONE,
                    events::add).run(new SecureRandom());
            var ready = assertInstanceOf(StartupSequence.Outcome.Ready.class, outcome,
                    "the runtime start steps reach the ready outcome");
            try (var _ = ready.lock()) {
                assertTrue(Files.exists(paths.runtimeToken()), "The runtime start wrote its token");
            }
        } finally {
            TestBases.delete(runtimeBase);
        }
        actInsideTheSection.run();
        var onboardingBase = TestBases.create("pkos");
        try {
            List<AuditEvent> events = new CopyOnWriteArrayList<>();
            var wiring = new EnrolmentWiring(onboardingBase, events::add);
            var generated = CoreGenerators.projectEnrolments().next();
            var projectId = RuntimeGenerators.projectIds().next();
            var enrolment = new ProjectEnrolment(projectId, generated.projectRoot(), generated.enrolledAt(), false,
                    null, null, List.of(), List.of(), ProjectEnrolment.Build.defaults(), Map.of(), new TreeMap<>(),
                    new TreeMap<>(), new TreeMap<>(), List.of(), List.of(), null, List.of(), new TreeMap<>(), null,
                    null);
            var enrolled = wiring.enrolments.enrol(enrolment, false);
            assertEquals(projectId, enrolled.projectId(), "The onboarding enrolment is written unmodified");
        } finally {
            TestBases.delete(onboardingBase);
        }
        var planId = RuntimeGenerators.planIds().next();
        PlanWorkerEnding.WorkerEnds workers = createMock(PlanWorkerEnding.WorkerEnds.class);
        PlanWorkerEnding.JobCancels jobs = createMock(PlanWorkerEnding.JobCancels.class);
        var scope = new PlanWorkerEnding.EndedScope(WorkerEndPort.EndRequest.Scope.PLAN, planId);
        expect(workers.end(scope, EndCause.PLAN_ENDED)).andReturn(0);
        expect(jobs.cancel(scope, EndCause.PLAN_ENDED.cancelCause())).andReturn(0);
        replay(workers, jobs);
        var ended = new PlanWorkerEnding(workers, jobs)
                .end(new WorkerEndPort.EndRequest(planId, WorkerEndPort.PLAN_ENDED, now));
        assertEquals(new WorkerEndPort.EndResult.Ended(0), ended, "The plan ending request has no job to cancel");
        verify(workers, jobs);
    }

    @Test
    @DisplayName("a runtime start, a plan worker end and an onboarding without a kit act make no request")
    void noKitActMakesNoRequest() throws Exception {
        startOnboardAndEndAPlan(() -> {
            // No kit act: the section runs as the runtime runs it without the operator's kit verbs.
        });

        var mainClasses = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("de.planmarshall.runtime");
        var called = Set.copyOf(KitCallersArchTest.CALLED_TYPES);
        var separateCallers = mainClasses.stream()
                .filter(javaClass -> !isKitPackage(javaClass))
                .filter(javaClass -> javaClass.getDirectDependenciesFromSelf().stream()
                        .anyMatch(dependency -> called.contains(dependency.getTargetClass().getName())))
                .map(JavaClass::getName)
                .toList();

        assertAll("no non-kit class calls the fetchers and the fixture server saw no request",
                () -> assertTrue(mainClasses.contain(ArchiveFetcher.class), "The import contains ArchiveFetcher"),
                () -> assertTrue(mainClasses.contain(ReleaseLookup.class), "The import contains ReleaseLookup"),
                () -> assertEquals(List.of(), separateCallers,
                        "No start-up or plan class calls the kit fetchers"),
                () -> assertEquals(0, routing.requests().size(), "The fixture saw no request without a kit act"),
                () -> assertEquals(0, server.getRequestCount(), "The mock server saw no request without a kit act"));
    }

    @Test
    @DisplayName("the matched control: one kit act inside the same section is counted by the same two counters")
    void oneKitActInsideTheSectionIsCounted() throws Exception {
        var path = "/" + word();
        var content = word();
        routing.on("GET", path, Routing.response(200, content, Map.of()));
        var request = new ArchiveFetcher.Source.Remote(root.resolve(path),
                digest(content.getBytes(StandardCharsets.UTF_8)), 1024, Duration.ofSeconds(5));

        startOnboardAndEndAPlan(() -> fetcher.fetch(request, intakeDirectory));

        assertAll("the counters of the no-kit-act guard see a kit act in its section",
                () -> assertEquals(1, routing.requests().size(), "The fixture saw the one request of the kit act"),
                () -> assertEquals(1, server.getRequestCount(), "The mock server saw the request of the kit act"));
    }

    @Test
    @DisplayName("an archive whose SHA-256 differs ends refused with nothing written")
    void digestMismatchRefusedWithNothingWritten() {
        var path = "/" + word();
        var content = word();
        routing.on("GET", path, Routing.response(200, content, Map.of()));
        var request = new ArchiveFetcher.Source.Remote(root.resolve(path),
                digest(word().getBytes(StandardCharsets.UTF_8)), 1024, Duration.ofSeconds(5));

        var result = fetcher.fetch(request, intakeDirectory);

        var refused = assertInstanceOf(ArchiveFetcher.Result.Refused.class, result, "the archive is refused");
        assertAll("a differing digest leaves nothing written",
                () -> assertEquals(ArchiveFetchRefusal.DIGEST_MISMATCH, refused.refusal(),
                        "the refusal is digest_mismatch"),
                () -> assertEquals(0, entries(intakeDirectory).length,
                        "the intake directory stays empty"));
    }

    @Test
    @DisplayName("a fetch beyond its bound ends refused with nothing written")
    void fetchBeyondBoundRefusedWithNothingWritten() {
        var path = "/" + word();
        var content = word() + word() + word();
        routing.on("GET", path, Routing.response(200, content, Map.of()));
        var request = new ArchiveFetcher.Source.Remote(root.resolve(path),
                digest(content.getBytes(StandardCharsets.UTF_8)), 2, Duration.ofSeconds(5));

        var result = fetcher.fetch(request, intakeDirectory);

        var refused = assertInstanceOf(ArchiveFetcher.Result.Refused.class, result, "the archive is refused");
        assertAll("a fetch beyond its bound leaves nothing written",
                () -> assertEquals(ArchiveFetchRefusal.TOO_LARGE, refused.refusal(),
                        "the refusal is too_large"),
                () -> assertEquals(0, entries(intakeDirectory).length,
                        "the intake directory stays empty"));
    }

    @Test
    @DisplayName("a local directory and a checkout path are read in place without a request")
    void localSourcesReadInPlaceWithoutRequest() throws Exception {
        var localDirectory = Files.createDirectory(intakeDirectory.resolve(word()));
        var checkoutPath = Files.createDirectory(intakeDirectory.resolve(word()));

        var fromDirectory = fetcher.fetch(new ArchiveFetcher.Source.Local(localDirectory), intakeDirectory);
        var fromCheckout = fetcher.fetch(new ArchiveFetcher.Source.Local(checkoutPath), intakeDirectory);

        assertAll("local sources are read in place without a request",
                () -> assertEquals(localDirectory,
                        assertInstanceOf(ArchiveFetcher.Result.Fetched.class, fromDirectory,
                                "the local directory is read in place").location(),
                        "the directory location is returned as given"),
                () -> assertEquals(checkoutPath,
                        assertInstanceOf(ArchiveFetcher.Result.Fetched.class, fromCheckout,
                                "the checkout path is read in place").location(),
                        "the checkout path is returned as given"),
                () -> assertEquals(0, routing.requests().size(), "The fixture saw no request for a local source"),
                () -> assertEquals(0, server.getRequestCount(), "The mock server saw no request for a local source"));
    }

    private static boolean isKitPackage(JavaClass javaClass) {
        return "de.planmarshall.runtime.kit".equals(javaClass.getPackageName())
                || javaClass.getPackageName().startsWith("de.planmarshall.runtime.kit.");
    }
}
