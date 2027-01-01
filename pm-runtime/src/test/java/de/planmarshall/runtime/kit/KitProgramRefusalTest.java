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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.catalogue.TemplateRef;

/**
 * The kit's implementation of the upstream program-refusal port (Job Runtime § Local Upstream MCP Servers): every
 * registered item of the template and pin becomes {@code refused} with {@code program_unverified}, and no other item
 * changes.
 */
@EnableGeneratorController
@DisplayName("Kit program refusal port")
class KitProgramRefusalTest {

    @TempDir
    Path base;

    private KitIntakeFixture fixture;
    private KitProgramRefusal refusal;

    @BeforeEach
    void createFixture() {
        fixture = new KitIntakeFixture(base);
        refusal = new KitProgramRefusal(fixture.registry);
    }

    private KitItemRecord server(String templateId, String version, String pin) {
        var template = templateId + "@" + version;
        var baseServer = KitItemFixtures.server(id("s"), KitSourceKind.TEMPLATE);
        var item = baseServer.toBuilder()
                .source(new KitSource(KitSourceKind.TEMPLATE, template, null, pin, null)).build();
        return fixture.registry.add(item, fixture.registry.read().revision()).registered().get(item.id());
    }

    @Test
    @DisplayName("every registered item of the template and pin is refused program_unverified")
    void refusesEveryItemOfTemplateAndPin() {
        var templateId = id("template");
        var version = "1.0.0";
        var pin = KitItemFixtures.digest();
        var first = server(templateId, version, pin);
        var second = server(templateId, version, pin);
        var otherPin = server(templateId, version, KitItemFixtures.digest());
        var otherTemplate = server(id("template"), version, pin);
        var reference = TemplateRef.parse(templateId + "@" + version);

        refusal.programUnverified(reference, pin);

        var registry = fixture.registry.read();
        assertAll("The items of the template and pin",
                () -> assertEquals(KitStatus.refused(KitProgramRefusal.PROGRAM_UNVERIFIED),
                        registry.registered().get(first.id()).status(), "the first item is refused"),
                () -> assertEquals(KitStatus.refused(KitProgramRefusal.PROGRAM_UNVERIFIED),
                        registry.registered().get(second.id()).status(), "the second item is refused"),
                () -> assertEquals(KitStatus.active(), registry.registered().get(otherPin.id()).status(),
                        "an item of another pin stays active"),
                () -> assertEquals(KitStatus.active(), registry.registered().get(otherTemplate.id()).status(),
                        "an item of another template stays active"));
    }

    @Test
    @DisplayName("a second refusal writes nothing")
    void secondRefusalWritesNothing() {
        var templateId = id("template");
        var pin = KitItemFixtures.digest();
        server(templateId, "1.0.0", pin);
        var reference = TemplateRef.parse(templateId + "@1.0.0");
        refusal.programUnverified(reference, pin);
        var revision = fixture.registry.read().revision();

        refusal.programUnverified(reference, pin);

        assertEquals(revision, fixture.registry.read().revision(), "the revision stays after the second call");
    }
}
