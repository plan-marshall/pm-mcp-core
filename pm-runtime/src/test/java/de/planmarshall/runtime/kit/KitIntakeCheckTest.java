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
}
