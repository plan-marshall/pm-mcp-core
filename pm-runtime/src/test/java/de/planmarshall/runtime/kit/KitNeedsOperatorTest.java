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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.NeedsOperatorSource.Entry;
import de.planmarshall.core.service.NeedsOperatorSource.Kind;

/**
 * The {@code kit_refused} producer of the needs-operator port (Runtime &amp; Interaction Model § What Needs the
 * Operator; Kits § The Machine Registry): a refused item counts in its origin's scope, an active or update_available
 * item counts nothing, and a project's skill does not count for the machine.
 */
@EnableGeneratorController
@DisplayName("Kit needs operator source")
class KitNeedsOperatorTest {

    @TempDir
    Path base;

    private KitIntakeFixture fixture;
    private final String projectId = id("p");

    @BeforeEach
    void createFixture() {
        fixture = new KitIntakeFixture(base);
    }

    private KitItemRecord add(KitItemRecord item) {
        return fixture.registry.add(item, fixture.registry.read().revision()).registered().get(item.id());
    }

    private KitItemRecord refused(KitItemRecord item, String reason) {
        return item.toBuilder().status(KitStatus.refused(reason)).build();
    }

    private KitItemRecord projectSkill(String reason) {
        return refused(KitItemFixtures.skill(id("sk")).toBuilder().origin(KitOrigin.project(projectId)).build(),
                reason);
    }

    private KitNeedsOperator source(KitOrigin origin) {
        return new KitNeedsOperator(fixture.registry, origin);
    }

    private void update(KitItemRecord item) {
        fixture.registry.update(item, fixture.registry.read().revision());
    }

    private static List<Entry> contributions(KitOrigin origin, KitRegistryStore registry) {
        return new KitNeedsOperator(registry, origin).contributions();
    }

    @Test
    @DisplayName("a refused item of each reason counts under kit_refused for the machine")
    void machineRefusedReasons() {
        add(refused(KitItemFixtures.skill(id("sk")), KitLevelOneReport.CONTENT_CHANGED));
        add(refused(KitItemFixtures.server(id("s"), KitSourceKind.REMOTE), "tools_changed"));
        add(refused(KitItemFixtures.server(id("t"), KitSourceKind.TEMPLATE), KitProgramRefusal.PROGRAM_UNVERIFIED));

        var contributions = contributions(KitOrigin.MACHINE, fixture.registry);

        assertAll("The machine's refused items",
                () -> assertEquals(1, contributions.size(), "one entry is contributed"),
                () -> assertEquals(Kind.KIT_REFUSED, contributions.getFirst().kind(), "the kind is kit_refused"),
                () -> assertEquals(3L, contributions.getFirst().count(), "the three reasons count together"),
                () -> assertFalse(contributions.getFirst().address().isBlank(), "the entry has an address"),
                () -> assertEquals(List.of(Kind.KIT_REFUSED), source(KitOrigin.MACHINE).ownedKinds(),
                        "the source owns kit_refused"));
    }

    @Test
    @DisplayName("a project's skill counts for its project and not for the machine")
    void projectSkillCountsForItsProject() {
        add(projectSkill(KitLevelOneReport.CONTENT_CHANGED));
        add(refused(KitItemFixtures.skill(id("mi")), KitLevelOneReport.CONTENT_CHANGED));

        var machine = contributions(KitOrigin.MACHINE, fixture.registry);
        var project = contributions(KitOrigin.project(projectId), fixture.registry);

        assertAll("The project's scope",
                () -> assertEquals(1L, machine.getFirst().count(), "the machine counts its own item alone"),
                () -> assertEquals(1, project.size(), "the project has an entry"),
                () -> assertEquals(Kind.KIT_REFUSED, project.getFirst().kind(), "the project's kind is kit_refused"),
                () -> assertEquals(1L, project.getFirst().count(), "the project counts its skill"));
    }

    @Test
    @DisplayName("an active item counts nothing")
    void activeCountsNothing() {
        add(KitItemFixtures.skill(id("a")));

        var machine = contributions(KitOrigin.MACHINE, fixture.registry);

        assertTrue(machine.isEmpty(), "an active item means no contribution");
    }

    @Test
    @DisplayName("an update_available item counts nothing")
    void updateAvailableCountsNothing() {
        var active = add(KitItemFixtures.skill(id("a")));
        var newer = new KitSource(KitSourceKind.GIT, active.source().location(), active.source().subpath(),
                KitItemFixtures.commit(), null);
        update(active.toBuilder().status(KitStatus.updateAvailable(newer)).build());

        var machine = contributions(KitOrigin.MACHINE, fixture.registry);

        assertTrue(machine.isEmpty(), "an update_available item means no contribution");
    }

    @Test
    @DisplayName("the contribution is empty for a scope without refused items")
    void emptyScope() {
        add(refused(KitItemFixtures.skill(id("sk")), KitLevelOneReport.CONTENT_CHANGED));

        var project = contributions(KitOrigin.project(projectId), fixture.registry);

        assertTrue(project.isEmpty(), "the project without refused items contributes nothing");
        assertEquals(1L, source(KitOrigin.MACHINE).contributions().getFirst().count(),
                "the machine counts its own item");
    }
}
