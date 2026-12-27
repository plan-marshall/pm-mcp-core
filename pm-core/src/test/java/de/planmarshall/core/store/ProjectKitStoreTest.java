/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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

import de.planmarshall.core.config.ConfigFileReader;
import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link ProjectKitStore} over a project's {@code local-config.json}: the round trip of the {@code kit} member, the
 * bytes of every other member, and the refusals that leave the file as it is. The member names and the layouts of the
 * documents are contracts; ids and tools are generated.
 */
@EnableGeneratorController
@DisplayName("Project kit store")
class ProjectKitStoreTest {

    private static final String PROJECT = "pm-mcp-core";

    @TempDir
    Path base;

    private Path file;
    private ProjectKitStore store;

    @BeforeEach
    void setUp() throws Exception {
        file = Files.createDirectories(base.resolve("projects").resolve(PROJECT)).resolve("local-config.json");
        store = new ProjectKitStore(new AtomicStoreFile(file, LockKey.localConfiguration(base, PROJECT)),
                new RecordingLockManager());
    }

    private static String id(String prefix) {
        return prefix + CoreGenerators.lowerCaseWords(4, 10).next();
    }

    private static ProjectKit kit() {
        var server = id("s");
        var skill = id("k-");
        return new ProjectKit(Set.of(server, skill), Map.of(server, Set.of(id("read."), id("click_"))),
                Set.of(id("off-")), Map.of(id("old-"), skill));
    }

    private void document(String text) throws IOException {
        Files.writeString(file, text, UTF_8);
    }

    private String document() throws IOException {
        return Files.readString(file, UTF_8);
    }

    @Test
    @DisplayName("a written kit is read back by the store and by the configuration reader")
    void roundTrip() throws Exception {
        document("{\"format_version\":1,\"revision\":4}");
        var kit = kit();

        store.write(kit, 4L);

        var reading = ConfigFileReader.read(ConfigFileReader.Kind.LOCAL_CONFIG, document());
        assertAll(
                () -> assertEquals(new ProjectKitStore.Snapshot(kit, 5L), store.read(), "the kit should be read back"),
                () -> assertEquals(ConfigFileReader.Status.VALID, reading.status(), "the document should stay valid"),
                () -> assertEquals(Optional.of(kit), ConfigFileReader.projectKit(reading),
                        "the configuration reader should agree"));
    }

    @Test
    @DisplayName("no kit is read as none, and a kit without items as the choice of no item")
    void absentAndEmpty() throws Exception {
        var missing = store.read();
        document("{\"format_version\":1,\"revision\":1}");
        var absent = store.read();
        store.write(ProjectKit.ofItems(List.of()), 1L);

        assertAll(
                () -> assertEquals(new ProjectKitStore.Snapshot(null, 0L), missing, "no document is revision 0"),
                () -> assertEquals(Optional.empty(), absent.kitValue(), "no member should be read as none"),
                () -> assertEquals(Optional.of(ProjectKit.ofItems(List.of())), store.read().kitValue(),
                        "the empty choice should stay a choice"));
    }

    @Test
    @DisplayName("a write replaces the member and the revision and keeps every other byte, also of an odd layout")
    void keepsOtherBytes() throws Exception {
        var head = "{ \"epic\" : {\"auto_start\" : false},\n  \"revision\":7 ,\"k\\u0069t\": ";
        var tail = "\n, \"integrations\":{\"git\":{ \"variant\":\"cli\"}}, \"format_version\": 1 }\n";
        document(head + "{\"items\":[\"" + id("x-") + "\"]}" + tail);
        var kit = kit();

        store.write(kit, 7L);

        var written = document();
        assertAll(
                () -> assertTrue(written.startsWith(head.replace("7", "8")), "the bytes before should be kept"),
                () -> assertTrue(written.endsWith(tail), "the bytes after should be kept"),
                () -> assertEquals(new ProjectKitStore.Snapshot(kit, 8L), store.read(), "the kit should be replaced"));
    }

    @Test
    @DisplayName("a write against another revision is a conflict and leaves the file as it is")
    void staleRevision() throws Exception {
        var text = "{\"format_version\":1,\"revision\":2}";
        document(text);
        var kit = kit();

        var refusal = assertThrows(StoreRefusal.class, () -> store.write(kit, 1L), "an old revision should be refused");

        assertEquals(StoreRefusal.Outcome.CONFLICT, refusal.outcome(), "the refusal should be a conflict");
        assertEquals(text, document(), "the file should be unchanged");
    }

    @Test
    @DisplayName("a kit that would make the document larger than its reader takes is refused, and nothing is written")
    void documentTooLarge() throws Exception {
        document("{\"format_version\":1,\"revision\":1" + " ".repeat(64 * 1024 - 60) + "}");
        var before = document();
        var kit = kit();

        var refusal = assertThrows(StoreRefusal.class, () -> store.write(kit, 1L), "the write should be refused");

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(), "the outcome should say why"),
                () -> assertEquals(before, document(), "the document should be as it was"));
    }

    @Test
    @DisplayName("a value the reader refuses is not written")
    void invalidValue() throws Exception {
        var text = "{\"format_version\":1,\"revision\":2}";
        document(text);
        var both = id("both-");
        var kit = new ProjectKit(Set.of(both), Map.of(), Set.of(both), Map.of());

        assertThrows(IllegalArgumentException.class, () -> store.write(kit, 2L), "a broken kit should be refused");

        assertEquals(text, document(), "the file should be unchanged");
    }

    @Test
    @DisplayName("the store never creates the operator's file, and the revision has an end")
    void absentFileAndLastRevision() throws Exception {
        var kit = kit();
        var refusal = assertThrows(StoreRefusal.class, () -> store.write(kit, 0L), "a missing file should be refused");
        var missing = Files.exists(file);
        document("{\"format_version\":1,\"revision\":" + Long.MAX_VALUE + "}");

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.ABSENT, refusal.outcome(), "the refusal should say absent"),
                () -> assertFalse(missing, "no file should have been created"),
                () -> assertThrows(StoreRefusal.class, () -> store.write(kit, Long.MAX_VALUE),
                        "the last revision should be refused"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[]", "{\"revision\":1}", "{\"format_version\":1}", "{\"format_version\":1,\"revision\":-1}",
            "{\"format_version\":1,\"revision\":\"1\"}", "{\"format_version\":1,\"revision\":1} {}",
            "{\"format_version\":1,\"revision\":1,\"kit\":[]}", "{\"format_version\":1,\"revision\":1,\"kit\":null}",
            "{\"format_version\":1,\"revision\":1,\"kit\":{\"items\":[\"ab\",\"ab\"]}}",
            "{\"format_version\":1,\"revision\":1,\"kit\":{},\"kit\":{}}"
    })
    @DisplayName("a malformed document is refused as unreadable, for a read and for a write")
    void malformed(String text) throws Exception {
        document(text);
        var kit = kit();

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE,
                        assertThrows(StoreRefusal.class, store::read, "the read should be refused").outcome(),
                        "the read should say unreadable"),
                () -> assertThrows(StoreRefusal.class, () -> store.write(kit, 1L), "the write should be refused"),
                () -> assertEquals(text, document(), "the file should be unchanged"));
    }

    @Test
    @DisplayName("a store file under another lock is refused")
    void anotherLock() {
        var wrong = new AtomicStoreFile(file, LockKey.workspace(base, PROJECT));
        var locks = new RecordingLockManager();

        assertThrows(IllegalArgumentException.class, () -> new ProjectKitStore(wrong, locks),
                "another lock should be refused");
    }
}
