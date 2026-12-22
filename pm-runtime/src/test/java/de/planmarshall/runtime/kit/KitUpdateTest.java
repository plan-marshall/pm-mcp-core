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

import static de.planmarshall.runtime.kit.KitItemFixtures.digest;
import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.skill;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What {@code kit update} shows the operator (PM-SKILL-6): the files of the new pin against the recorded digests, and a
 * status that carries the new pin without applying it. The file names are fixture paths; digests and pins are generated.
 */
@EnableGeneratorController
@DisplayName("Kit update")
class KitUpdateTest {

    private static KitItemRecord recorded(Map<String, String> digests) {
        return skill(id("a")).toBuilder().digests(digests).build();
    }

    private static KitSource newer(KitItemRecord item) {
        return new KitSource(item.source().kind(), item.source().location(), item.source().subpath(),
                KitItemFixtures.commit(), null);
    }

    @Test
    @DisplayName("each file is added, removed, changed or unchanged by its digest, in the order of the paths")
    void everyClass() {
        var same = digest();
        var item = recorded(Map.of("SKILL.md", digest(), "same.md", same, "z-gone.md", digest(),
                "gone.md", digest()));
        var offered = Map.of("SKILL.md", digest(), "same.md", same, "new.md", digest(), "a-new.md", digest());

        var diff = KitUpdate.of(item, newer(item), offered).diff();

        assertAll(
                () -> assertEquals(List.of("a-new.md", "new.md"), List.copyOf(diff.added()),
                        "the added files are listed"),
                () -> assertEquals(List.of("gone.md", "z-gone.md"), List.copyOf(diff.removed()),
                        "the removed files are listed"),
                () -> assertEquals(List.of("SKILL.md"), List.copyOf(diff.changed()), "the changed file is listed"),
                () -> assertFalse(diff.isEmpty(), "the update changes the content"));
    }

    @Test
    @DisplayName("a new pin of the same content has an empty diff and is still an update")
    void sameContent() {
        var item = skill(id("a"));

        var update = KitUpdate.of(item, newer(item), item.digests());

        assertAll(
                () -> assertTrue(update.diff().isEmpty(), "no file differs by its digest"),
                () -> assertEquals(KitStatus.State.UPDATE_AVAILABLE, update.status().state(),
                        "the newer pin is still offered"));
    }

    @Test
    @DisplayName("a file whose content moved to another path is one removed and one added")
    void movedFile() {
        var skillFile = digest();
        var moved = digest();
        var item = recorded(Map.of("SKILL.md", skillFile, "old.md", moved));

        var diff = KitUpdate.of(item, newer(item), Map.of("SKILL.md", skillFile, "new.md", moved)).diff();

        assertEquals(new KitUpdateDiff(Set.of("new.md"), Set.of("old.md"), Set.of()),
                diff, "a move is no change of a file");
    }

    @Test
    @DisplayName("a server is compared by the digest of its tool list")
    void server() {
        var item = KitItemFixtures.server(id("s"), KitSourceKind.TEMPLATE);
        var source = new KitSource(KitSourceKind.TEMPLATE, item.source().location(), null, digest(), null);

        var diff = KitUpdate.of(item, source, Map.of(KitDigests.TOOL_LIST, digest())).diff();

        assertEquals(Set.of(KitDigests.TOOL_LIST), diff.changed(), "the tool list is what changed");
    }

    @Test
    @DisplayName("the status carries the new pin, and the recorded item keeps its pin, digests and status")
    void neverApplied() {
        var item = skill(id("a"));
        var source = newer(item);
        var offered = new HashMap<>(item.digests());
        offered.put("new.md", digest());

        var update = KitUpdate.of(item, source, offered);

        assertAll(
                () -> assertEquals(KitStatus.updateAvailable(source), update.status(), "the status names the pin"),
                () -> assertEquals(item, update.recorded(), "the recorded item is unchanged"),
                () -> assertFalse(update.recorded().digests().containsKey("new.md"),
                        "the new file is not recorded"));
    }

    @Test
    @DisplayName("an available update never makes a refused item usable")
    void refusedItem() {
        var item = skill(id("a")).toBuilder().status(KitStatus.refused("level_1")).build();

        var update = KitUpdate.of(item, newer(item), item.digests());

        assertEquals(KitStatus.refused("level_1"), update.status(), "the refusal stands until the intake");
    }

    @Test
    @DisplayName("the recorded pin, or a source of another kind, is no update")
    void noUpdate() {
        var item = skill(id("a"));
        var digests = item.digests();
        var recorded = item.source();
        var otherKind = skill(id("b"), KitSourceKind.ARCHIVE).source();

        assertAll(
                () -> assertEquals(KitRefusal.Reason.ITEM_INVALID, assertThrows(KitRefusal.class,
                                () -> KitUpdate.of(item, recorded, digests), "the same pin is refused").reason(),
                        "the recorded pin is no update"),
                () -> assertEquals(KitRefusal.Reason.ITEM_INVALID, assertThrows(KitRefusal.class,
                                () -> KitUpdate.of(item, otherKind, digests), "another kind is refused").reason(),
                        "another kind of source is no update"));
    }
}
