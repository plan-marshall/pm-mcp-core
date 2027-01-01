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

import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.stream.Collectors;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.runtime.kit.KitCheckReport.Outcome;

/**
 * {@code kit check} of the registered items (Kits § The Registry, _Check_): the lookup goes to the release URL the
 * registry records for an item and to no address that is derived, and a release is newer only if it was published after
 * the recorded pin.
 */
@EnableMockWebServer(useHttps = true)
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("Kit intake: 'kit check' reads the recorded release URL")
class KitIntakeCheckTest {

    private final Routing routing = new Routing();
    private URI root;
    private KitIntakeFixture fixture;

    @TempDir
    Path base;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(URIBuilder uriBuilder, SSLContext sslContext) {
        root = uriBuilder.build().resolve("/");
        fixture = new KitIntakeFixture(base);
        fixture.releases = new ReleaseLookup(SourceCredential.none(), sslContext, fixture.clock);
    }

    private KitItemRecord archive(String id, KitReleaseUrl releaseUrl) {
        var item = KitItemFixtures.skill(id, KitSourceKind.ARCHIVE);
        var source = item.source();
        var recorded = item.toBuilder().recordedAt(fixture.clock.instant().minus(Duration.ofDays(3)))
                .provides("standards:" + word())
                .source(new KitSource(source.kind(), source.location(), source.subpath(), source.pin(), releaseUrl))
                .build();
        fixture.registry.add(recorded, fixture.registry.read().revision());
        return recorded;
    }

    private String releases(String path, Duration publishedAfterThePin) {
        var published = fixture.clock.instant().minus(Duration.ofDays(3)).plus(publishedAfterThePin);
        // The members 'latest_release' and 'published' are the wire format of a release document.
        routing.on("GET", path, Routing.json(200, "{\"latest_release\": \"%s\", \"published\": \"%s\"}"
                .formatted(word(), published)));
        return path;
    }

    private String releasesWithPin(String path, Duration publishedAfterThePin, URI pinUrl, String sha256) {
        var published = fixture.clock.instant().minus(Duration.ofDays(3)).plus(publishedAfterThePin);
        // The members 'latest_release', 'published' and 'pin' are the wire format of a release document.
        routing.on("GET", path, Routing.json(200,
                "{\"latest_release\": \"%s\", \"published\": \"%s\", \"pin\": {\"url\": \"%s\", \"sha256\": \"%s\"}}"
                        .formatted(word(), published, pinUrl, sha256)));
        return path;
    }

    private KitItemRecord archiveOn(String id, URI location, KitReleaseUrl releaseUrl) {
        var item = KitItemFixtures.skill(id, KitSourceKind.ARCHIVE);
        var source = new KitSource(KitSourceKind.ARCHIVE, location.toString(), null, item.source().pin(),
                releaseUrl);
        var recorded = item.toBuilder().recordedAt(fixture.clock.instant().minus(Duration.ofDays(3)))
                .provides("standards:" + word()).source(source).build();
        fixture.registry.add(recorded, fixture.registry.read().revision());
        return recorded;
    }

    private KitItemRecord recorded(String id) {
        return fixture.registry.read().registered().get(id);
    }

    private KitCheckReport.Outcome outcome(KitCheckReport report, String id) {
        return report.entries().stream().filter(entry -> entry.item().id().equals(id)).findFirst().orElseThrow()
                .finding().outcome();
    }

    @Test
    @DisplayName("the recorded URL is asked, 'none' reads no_release_source, a git source is not looked up")
    void recordedUrlOnly() {
        var newer = archive(id("n"), KitReleaseUrl.of(root.resolve(releases("/" + word(), Duration.ofDays(1)))));
        var older = archive(id("o"), KitReleaseUrl.of(root.resolve(releases("/" + word(),
                Duration.ofDays(-1)))));
        var none = archive(id("x"), KitReleaseUrl.none());
        var git = KitItemFixtures.skill(id("g")).toBuilder().provides("standards:" + word()).build();
        fixture.registry.add(git, fixture.registry.read().revision());

        var report = fixture.start().check();

        var outcomes = report.entries().stream().collect(Collectors.toMap(entry -> entry.item().id(),
                entry -> entry.finding().outcome()));
        assertAll(
                () -> assertEquals(Map.of(newer.id(), Outcome.NEWER, older.id(), Outcome.CURRENT, none.id(),
                                Outcome.NO_RELEASE_SOURCE, git.id(), Outcome.NOT_LOOKED_UP), outcomes,
                        "each item reads its own outcome"),
                () -> assertEquals(2, routing.requests().size(), "only the two recorded URLs are asked"));
    }

    @Test
    @DisplayName("a newer release with a pin on the source's host records update_available with that pin")
    void newerReleaseWithPinRecordsUpdateAvailable() {
        var id = id("p");
        var pinUrl = root.resolve("/" + word() + ".zip");
        var sha = KitItemFixtures.digest();
        var releaseUrl = KitReleaseUrl.of(root.resolve(
                releasesWithPin("/" + word(), Duration.ofDays(1), pinUrl, sha)));
        archiveOn(id, root.resolve("/" + word() + ".zip"), releaseUrl);

        var report = fixture.start().check();

        var item = recorded(id);
        assertAll(
                () -> assertEquals(Outcome.NEWER, outcome(report, id), "the newer release is reported"),
                () -> assertEquals(KitStatus.State.UPDATE_AVAILABLE, item.status().state(),
                        "the item is update_available"),
                () -> assertEquals(pinUrl.toString(), item.status().newSource().location(),
                        "the new source is the pin's address"),
                () -> assertEquals(sha, item.status().newSource().pin(), "the new source has the pin's digest"));
    }

    @Test
    @DisplayName("no pin leaves the status; a malformed pin and an older release write nothing")
    void matchedControlsWriteNothing() {
        var withoutPin = id("n");
        archiveOn(withoutPin, root.resolve("/" + word() + ".zip"),
                KitReleaseUrl.of(root.resolve(releases("/" + word(), Duration.ofDays(1)))));
        var older = id("o");
        var pinUrl = root.resolve("/" + word() + ".zip");
        archiveOn(older, root.resolve("/" + word() + ".zip"),
                KitReleaseUrl.of(root.resolve(releasesWithPin("/" + word(), Duration.ofDays(-1), pinUrl,
                        KitItemFixtures.digest()))));
        var otherHost = id("h");
        archiveOn(otherHost, root.resolve("/" + word() + ".zip"), KitReleaseUrl.of(root.resolve(releasesWithPin(
                "/" + word(), Duration.ofDays(1), URI.create("https://" + word() + ".example/a.zip"),
                KitItemFixtures.digest()))));
        var notHttps = id("t");
        archiveOn(notHttps, root.resolve("/" + word() + ".zip"), KitReleaseUrl.of(root.resolve(releasesWithPin(
                "/" + word(), Duration.ofDays(1), URI.create("http://127.0.0.1/a.zip"), KitItemFixtures.digest()))));
        var before = fixture.registry.read().revision();

        var report = fixture.start().check();

        assertAll(
                () -> assertEquals(Outcome.NEWER, outcome(report, withoutPin), "a release without pin is reported"),
                () -> assertEquals(KitStatus.active(), recorded(withoutPin).status(),
                        "a release without pin leaves the status"),
                () -> assertEquals(Outcome.CURRENT, outcome(report, older), "the older release is no newer release"),
                () -> assertEquals(KitStatus.active(), recorded(older).status(), "the older release writes nothing"),
                () -> assertEquals(Outcome.FAILED, outcome(report, otherHost), "a pin on another host fails"),
                () -> assertEquals(Outcome.FAILED, outcome(report, notHttps), "a pin that is no HTTPS address fails"),
                () -> assertEquals(before, fixture.registry.read().revision(), "a malformed pin writes nothing"));
        assertAll(
                () -> assertEquals(ReleaseLookup.MALFORMED_RESPONSE, failureOf(report, otherHost),
                        "a pin on another host is malformed_response"),
                () -> assertEquals(ReleaseLookup.MALFORMED_RESPONSE, failureOf(report, notHttps),
                        "a pin that is no HTTPS address is malformed_response"));
    }

    private static String failureOf(KitCheckReport report, String id) {
        return report.entries().stream().filter(entry -> entry.item().id().equals(id)).findFirst().orElseThrow()
                .finding().failure().reasonCode();
    }

    @Test
    @DisplayName("a registry that moved meanwhile is read again and update_available is recorded")
    void registryMovedMeanwhile() {
        var id = id("m");
        var pinUrl = root.resolve("/" + word() + ".zip");
        archiveOn(id, root.resolve("/" + word() + ".zip"), KitReleaseUrl.of(root.resolve(
                releasesWithPin("/" + word(), Duration.ofDays(1), pinUrl, KitItemFixtures.digest()))));
        fixture.beforeStoreWrite = () -> {
            var current = fixture.registry.read();
            fixture.registry.changeStatus(id, KitStatus.active(), current.revision());
        };

        fixture.start().check();

        assertEquals(KitStatus.State.UPDATE_AVAILABLE, recorded(id).status().state(),
                "the status is recorded after reading the registry again");
    }

    @Test
    @DisplayName("a refused item stays refused beside a newer release with a pin")
    void refusedItemStaysRefused() {
        var id = id("r");
        var pinUrl = root.resolve("/" + word() + ".zip");
        archiveOn(id, root.resolve("/" + word() + ".zip"), KitReleaseUrl.of(root.resolve(
                releasesWithPin("/" + word(), Duration.ofDays(1), pinUrl, KitItemFixtures.digest()))));
        fixture.registry.refuse(id, "rule_violation", entry -> true);

        fixture.start().check();

        var item = recorded(id);
        assertAll(
                () -> assertEquals(KitStatus.State.REFUSED, item.status().state(), "the refused item stays refused"),
                () -> assertEquals("rule_violation", item.status().reason(), "the refusal keeps its reason"));
    }
}
