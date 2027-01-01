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

import static de.planmarshall.runtime.kit.KitItemFixtures.QUARKUS_LABELS;
import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.kit.KitChange;
import de.planmarshall.core.kit.KitItem;
import de.planmarshall.core.kit.KitLevel;
import de.planmarshall.core.kit.KitOffer;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ScopeIntegrity;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * {@link EpicSelectionStore} (Kits § The Levels, Epic; Store Schemas § Operator Local Configuration, {@code kit}): the
 * round trip of a selection, an epic without one, the refusal of what the project does not offer, and the place of the
 * file and its lock. The paths and member names are contracts; ids are generated.
 */
@EnableGeneratorController
@DisplayName("Kit selection of an epic")
class EpicSelectionStoreTest {

    @TempDir
    Path base;

    private final String projectId = id("project-");
    private final String epicId = id("epic-");
    private final KitItem chosen = item("chosen-");
    private final KitItem further = item("further-");
    private final KitItem outside = item("outside-");
    private final KitItem own = item("own-");
    private final KitItem server = item("s");
    private final KitOffer offer = KitOffer.builder().items(List.of(chosen, further, outside, own, server))
            .tools(Map.of(server.id(), Set.of("read", "click"))).shipped(Set.of()).own(Set.of(own.id()))
            .ecosystems(Set.of("java")).build();
    private final KitLevel project = KitLevel.of(new ProjectKit(Set.of(chosen.id(), further.id(), server.id()),
            Map.of(server.id(), Set.of("read")), Set.of(), Map.of()), offer);
    private final Clock clock = Clock.fixed(KitItemFixtures.instant(), ZoneOffset.UTC);
    private final AuditSink auditSink = createNiceMock(AuditSink.class);
    private final FileLockManager locks = new FileLockManager(_ -> {
    });
    private JournalScope scope;
    private EpicSelectionStore store;
    private Path file;

    @BeforeEach
    void setUp() {
        replay(auditSink);
        scope = JournalScope.epic(base, projectId, epicId);
        store = new EpicSelectionStore(scope, locks, auditSink, clock);
        file = base.resolve("projects").resolve(projectId).resolve("epics").resolve(epicId).resolve("kit.json");
    }

    private static KitItem item(String prefix) {
        return new KitItem(id(prefix), QUARKUS_LABELS, null, null);
    }

    private EpicSelectionStore.Selection written(ProjectKit selection, long revision) {
        return assertInstanceOf(EpicSelectionStore.Outcome.Written.class,
                store.write(selection, project, offer, revision), "the selection should be written").selection();
    }

    private void document(String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, UTF_8);
    }

    @Test
    @DisplayName("a written selection is read back with every member, at the next revision")
    void roundTrip() {
        var selection = new ProjectKit(Set.of(chosen.id(), own.id(), server.id()),
                Map.of(server.id(), Set.of("read")), Set.of(further.id()), Map.of("old-" + word(), own.id()));

        var written = written(selection, 0L);

        assertAll(
                () -> assertEquals(new EpicSelectionStore.Selection(selection, 1L), written, "revision 1 is written"),
                () -> assertEquals(written, store.read(), "the selection should be read back"),
                () -> assertTrue(Files.isRegularFile(file), "the file should lie in the epic's directory"));
    }

    @Test
    @DisplayName("an epic without the file has its project's kit; one that chose no item has none")
    void absentAndEmpty() {
        var absent = store.read();
        var level = absent.level(project, offer);
        var none = written(ProjectKit.ofItems(List.of()), 0L);

        assertAll(
                () -> assertEquals(Optional.empty(), absent.kitValue(), "no file should be read as no choice"),
                () -> assertEquals(0L, absent.revision(), "no file should be revision 0"),
                () -> assertEquals(project, level, "the project's kit should hold"),
                () -> assertEquals(Optional.of(ProjectKit.ofItems(List.of())), store.read().kitValue(),
                        "the choice of none should stay a choice"),
                () -> assertEquals(List.of(), none.level(project, offer).items(), "the epic should have no item"));
    }

    @Test
    @DisplayName("a selection outside the project's whitelist is refused, and nothing is written")
    void outsideTheWhitelist() {
        var item = ProjectKit.ofItems(List.of(chosen.id(), outside.id()));
        var tool = new ProjectKit(Set.of(server.id()), Map.of(server.id(), Set.of("click")), Set.of(), Map.of());

        var refusedItem = store.write(item, project, offer, 0L);
        var refusedTool = store.write(tool, project, offer, 0L);

        assertAll(
                () -> assertEquals(KitChange.Reason.ITEM_NOT_REGISTERED, reason(refusedItem),
                        "the item outside should be refused"),
                () -> assertEquals(KitChange.Reason.TOOL_NOT_OFFERED, reason(refusedTool),
                        "the tool the project lacks is refused"),
                () -> assertFalse(Files.exists(file), "no file should be written"));
    }

    private static KitChange.Reason reason(EpicSelectionStore.Outcome outcome) {
        return assertInstanceOf(EpicSelectionStore.Outcome.Refused.class, outcome, "the write should be refused")
                .refusal().reason();
    }

    @Test
    @DisplayName("an item the project denied after the selection stops no other change, and cannot be picked anew")
    void changedBesideAWithdrawnItem() {
        written(ProjectKit.ofItems(List.of(chosen.id(), further.id())), 0L);
        var narrowed = KitLevel.of(ProjectKit.ofItems(List.of(further.id())), offer);
        var beside = ProjectKit.ofItems(List.of(chosen.id(), own.id()));

        var kept = assertInstanceOf(EpicSelectionStore.Outcome.Written.class, store.write(beside, narrowed, offer, 1L),
                "the other items should be free to change").selection();
        store.write(ProjectKit.ofItems(List.of(own.id())), narrowed, offer, 2L);
        var anew = store.write(beside, narrowed, offer, 3L);

        assertAll(
                () -> assertEquals(beside, kept.kit(), "the withdrawn item should stay recorded"),
                () -> assertEquals(KitChange.Reason.ITEM_NOT_REGISTERED, reason(anew),
                        "a withdrawn item cannot be picked again"));
    }

    @Test
    @DisplayName("a tool the project took back stops no other change, and a tool added beside it is held to the offer")
    void changedBesideAWithdrawnTool() {
        written(new ProjectKit(Set.of(server.id()), Map.of(server.id(), Set.of("read")), Set.of(), Map.of()), 0L);
        var narrowed = KitLevel.of(new ProjectKit(Set.of(chosen.id(), server.id()), Map.of(server.id(), Set.of()),
                Set.of(), Map.of()), offer);

        var added = store.write(new ProjectKit(Set.of(server.id()), Map.of(server.id(), Set.of("read", "click")),
                Set.of(), Map.of()), narrowed, offer, 1L);
        var beside = store.write(new ProjectKit(Set.of(server.id(), chosen.id()), Map.of(server.id(), Set.of("read")),
                Set.of(), Map.of()), narrowed, offer, 1L);

        assertAll(
                () -> assertEquals(KitChange.Reason.TOOL_NOT_OFFERED, reason(added), "the added tool is not offered"),
                () -> assertInstanceOf(EpicSelectionStore.Outcome.Written.class, beside,
                        "another item should be free to change"));
    }

    @Test
    @DisplayName("what the project denies after the selection is absent from the epic")
    void narrowedLater() {
        var selection = written(ProjectKit.ofItems(List.of(chosen.id(), further.id(), own.id())), 0L);

        var narrower = KitLevel.of(ProjectKit.ofItems(List.of(chosen.id())), offer);

        assertEquals(List.of(chosen, own), selection.level(narrower, offer).items(),
                "the item the project denied should be absent");
    }

    @Test
    @DisplayName("a write against another revision is refused with the current selection")
    void staleRevision() {
        var first = written(ProjectKit.ofItems(List.of(chosen.id())), 0L);
        var second = ProjectKit.ofItems(List.of(further.id()));

        var conflict = assertThrows(SettingsConflict.class, () -> store.write(second, project, offer, 0L),
                "an old revision should be refused");

        assertEquals(1L, conflict.currentRevision(), "the conflict should name the revision");
        assertEquals(first, conflict.currentValue().orElseThrow(), "the conflict should carry the selection");
        assertEquals(first, store.read(), "the first selection should stay");
    }

    @Test
    @DisplayName("a value the reader refuses is not written")
    void invalidValue() {
        var both = new ProjectKit(Set.of(chosen.id()), Map.of(), Set.of(chosen.id()), Map.of());

        assertThrows(StoreRefusal.class, () -> store.write(both, project, offer, 0L), "a broken value is refused");

        assertFalse(Files.exists(file), "no file should be written");
    }

    @Test
    @DisplayName("a write is a transaction of the epic's scope, whose digest shows an edit made outside of it")
    void coveredByTheScope() throws Exception {
        written(ProjectKit.ofItems(List.of(chosen.id())), 0L);
        written(ProjectKit.ofItems(List.of(further.id())), 1L);
        var verified = verification();

        Files.writeString(file, Files.readString(file) + " ");

        assertAll(
                () -> assertInstanceOf(ScopeIntegrity.Verified.class, verified, "the last write should be recorded"),
                () -> assertInstanceOf(ScopeIntegrity.Mismatch.class, verification(), "an edit should be seen"),
                () -> assertTrue(Files.exists(base.resolve("projects").resolve(projectId).resolve("locks")
                        .resolve("epic-" + epicId + ".lock")), "the epic's lock should have been taken"));
    }

    private ScopeIntegrity.Verification verification() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            return ScopeIntegrity.verify(transaction, scope, "kit.json", auditSink);
        }
    }

    @Test
    @DisplayName("a scope that is no epic's is refused")
    void anotherScope() {
        var workspace = JournalScope.workspace(base, projectId);

        assertThrows(IllegalArgumentException.class, () -> new EpicSelectionStore(workspace, locks, auditSink, clock),
                "only an epic has a selection of its own");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "[]", "{\"format_version\":1}",
            "{\"format_version\":1,\"revision\":1,\"items\":[],\"tools\":{},\"switched_off\":[]}",
            "{\"format_version\":1,\"revision\":0,\"items\":[],\"tools\":{},\"switched_off\":[],\"replacements\":{}}",
            "{\"format_version\":1,\"revision\":-1,\"items\":[],\"tools\":{},\"switched_off\":[],\"replacements\":{}}",
            "{\"format_version\":1,\"revision\":1,\"items\":[\"ab\",\"ab\"],\"tools\":{},\"switched_off\":[],\"replacements\":{}}",
            "{\"format_version\":1,\"revision\":1,\"items\":[],\"tools\":{},\"switched_off\":[],\"replacements\":{},\"x\":1}",
            "{\"format_version\":1,\"revision\":1,\"items\":[],\"tools\":{},\"switched_off\":[],\"replacements\":{}} {}"
    })
    @DisplayName("a malformed document is refused as unreadable and never read as no choice")
    void malformed(String text) throws Exception {
        document(text);

        var refusal = assertThrows(StoreRefusal.class, store::read, "the document should be refused");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(), "the refusal should say unreadable");
    }

    @Test
    @DisplayName("a document of a later format version is refused as newer")
    void newerFormat() throws Exception {
        document("{\"format_version\":2,\"revision\":1}");

        assertEquals(StoreRefusal.Outcome.FORMAT_NEWER,
                assertThrows(StoreRefusal.class, store::read, "a later version should be refused").outcome(),
                "the refusal should say newer");
    }
}
