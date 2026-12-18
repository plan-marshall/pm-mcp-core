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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.EpicSettingsStore.MachineDefaults;
import de.planmarshall.core.store.EpicSettingsStore.Settings;

/**
 * The epic settings in {@code settings.epic} of {@code local-config.json}: the machine defaults as an input, the
 * compiled defaults from the configuration model's table, the bounds, the stale-revision refusal and the coexistence
 * with {@code settings.qualification} under one document revision.
 */
@DisplayName("Epic settings store")
class EpicSettingsStoreTest {

    @TempDir
    Path base;

    private Path file;
    private AtomicStoreFile storeFile;
    private RecordingLockManager locks;
    private EpicSettingsStore store;

    @BeforeEach
    void setUp() throws Exception {
        file = Files.createDirectories(base.resolve("projects").resolve("pm-mcp-core"))
                .resolve("local-config.json");
        storeFile = new AtomicStoreFile(file, LockKey.localConfiguration(base, "pm-mcp-core"));
        locks = new RecordingLockManager();
        store = new EpicSettingsStore(storeFile, locks, MachineDefaults.none());
    }

    @Test
    @DisplayName("Should read the compiled defaults of the table when every level is unset")
    void readsCompiledDefaults() {
        var read = store.read();

        assertAll(
                () -> assertEquals(1, read.settings().parallelizationScope(), "The scope should default to 1"),
                () -> assertTrue(read.settings().autoStart(), "Auto start should default to true"),
                () -> assertEquals(0, read.settings().overlapMaxFiles(), "Overlap should default to 0"),
                () -> assertEquals(0L, read.revision(), "A missing document should be revision 0"));
    }

    @Test
    @DisplayName("Should fall back to the machine value and then to the compiled default")
    void fallsBackToMachineThenCompiled() throws Exception {
        Files.writeString(file, "{\"format_version\":1,\"revision\":3,"
                + "\"settings\":{\"epic\":{\"auto_start\":false}}}", UTF_8);
        var machineStore = new EpicSettingsStore(storeFile, locks, new MachineDefaults(4, true, 7));

        var read = machineStore.read();

        assertEquals(4, read.settings().parallelizationScope(), "The project unset scope should take machine 4");
        assertFalse(read.settings().autoStart(), "The project value should win over the machine value");
        assertEquals(7, read.settings().overlapMaxFiles(), "The project unset overlap should take machine 7");
        assertEquals(3L, read.revision(), "The document revision should be read");

        Files.writeString(file, "{\"format_version\":1,\"revision\":3}", UTF_8);
        var machineFalse = new EpicSettingsStore(storeFile, locks, new MachineDefaults(1, false, 0));
        assertFalse(machineFalse.read().settings().autoStart(),
                "The machine auto_start false should win over the default");
    }

    @Test
    @DisplayName("Should refuse a value outside its bound")
    void refusesOutOfBoundValue() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> new Settings(0, true, 0),
                "A scope below 1 should be refused");
        assertThrows(IllegalArgumentException.class, () -> new Settings(1, true, 21),
                "An overlap above 20 should be refused");
        Files.writeString(file, "{\"format_version\":1,\"revision\":1,"
                + "\"settings\":{\"epic\":{\"overlap_max_files\":21}}}", UTF_8);
        assertThrows(StoreRefusal.class, store::read,
                "An out-of-bound document value should be refused on read");
    }

    @Test
    @DisplayName("Should keep qualification byte-equal on an epic write and epic equal on a qualification write")
    void coexistsWithQualification() throws Exception {
        Files.writeString(file, "{\"format_version\":1,\"revision\":5,"
                + "\"settings\":{\"commit_identity\":{\"name\":\"Oliver\",\"email\":\"oliver@example.org\"},"
                + "\"qualification\":{\"agreement_level\":75,\"allowed_gap\":4,\"skip_roles\":[\"review\"],"
                + "\"skip_decisions\":true},\"epic\":{\"parallelization_scope\":2,\"auto_start\":false,"
                + "\"overlap_max_files\":3}},\"integrations\":{\"git\":{\"variant\":\"cli\"}}}", UTF_8);
        var qualificationStore = new QualificationSettingsStore(storeFile, locks);
        var before = qualificationStore.read().settings();
        var qualificationBlockBefore = qualificationBlock(Files.readString(file, UTF_8));

        store.write(new Settings(3, true, 5), 5);
        var afterEpicWrite = qualificationStore.read().settings();
        var qualificationAfter = QualificationSettingsCodec.read(file, Files.readAllBytes(file));
        var rawAfter = Files.readString(file, UTF_8);

        assertEquals(before, afterEpicWrite, "An epic write should leave qualification equal");
        assertTrue(rawAfter.contains(qualificationBlockBefore),
                "An epic write should keep the qualification bytes");
        assertEquals(new Settings(3, true, 5), store.read().settings(), "The epic settings should be written");
        assertEquals(6L, store.read().revision(), "An epic write should increment the revision");

        var qualification = new QualificationSettings(90, 9, List.of(), false);
        qualificationStore.write(qualification, 6);
        assertEquals(qualification, qualificationStore.read().settings(), "The qualification write should land");
        assertEquals(new Settings(3, true, 5), store.read().settings(), "The epic settings should stay equal");
        assertEquals(7L, store.read().revision(), "The qualification write should increment the revision");
        assertEquals(75, qualificationAfter.settings().agreementLevel(),
                "The qualification block should survive the epic write");
    }

    @Test
    @DisplayName("Should refuse a write against an older revision with conflict")
    void refusesStaleRevision() throws Exception {
        Files.writeString(file, "{\"format_version\":1,\"revision\":2}", UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> store.write(new Settings(2, true, 1), 1),
                "A stale revision should be refused");

        assertEquals(StoreRefusal.Outcome.CONFLICT, refusal.outcome(), "The refusal should be a conflict");
        assertEquals(2L, store.read().revision(), "A refused write should leave the revision unchanged");
    }

    @Test
    @DisplayName("Should splice escaped member names without adding a duplicate member")
    void splicesEscapedMemberNames() throws Exception {
        Files.writeString(file, "{\"format_version\":1,\"revis\\u0069on\":2,"
                + "\"sett\\u0069ngs\":{\"ep\\u0069c\":{\"auto_start\":false}}}", UTF_8);

        store.write(new Settings(2, true, 1), 2);

        assertEquals(new Settings(2, true, 1), store.read().settings(),
                "The escaped epic member should be replaced");
        assertEquals(3L, store.read().revision(), "The escaped revision member should be incremented");
    }

    @Test
    @DisplayName("Should refuse trailing content, a negative revision and another format version")
    void refusesMalformedDocuments() throws Exception {
        Files.writeString(file, "{\"format_version\":1,\"revision\":0} {}", UTF_8);
        assertThrows(StoreRefusal.class, store::read, "Content after the root should be refused");
        Files.writeString(file, "{\"format_version\":1,\"revision\":-1}", UTF_8);
        assertThrows(StoreRefusal.class, store::read, "A negative revision should be refused");
        Files.writeString(file, "{\"format_version\":2,\"revision\":0}", UTF_8);
        var newer = assertThrows(StoreRefusal.class, store::read, "A newer format version should be refused");
        assertEquals(StoreRefusal.Outcome.FORMAT_NEWER, newer.outcome(),
                "Version 2 should be refused as format_newer");
        Files.writeString(file, "{\"format_version\":0,\"revision\":0}", UTF_8);
        var outdated = assertThrows(StoreRefusal.class, store::read, "An outdated format version should be refused");
        assertEquals(StoreRefusal.Outcome.FORMAT_OUTDATED, outdated.outcome(),
                "Version 0 should be refused as format_outdated");
    }

    @Test
    @DisplayName("Should refuse to increment an exhausted revision")
    void refusesExhaustedRevision() throws Exception {
        Files.writeString(file, "{\"format_version\":1,\"revision\":" + Long.MAX_VALUE + "}", UTF_8);

        assertThrows(StoreRefusal.class, () -> store.write(new Settings(1, true, 0), Long.MAX_VALUE),
                "An exhausted revision should be refused before writing");
        assertEquals("{\"format_version\":1,\"revision\":" + Long.MAX_VALUE + "}", Files.readString(file, UTF_8),
                "A refused write should leave the document unchanged");
    }

    private static String qualificationBlock(String document) {
        var start = document.indexOf("\"qualification\":");
        var p = document.indexOf('{', start);
        var depth = 0;
        while (p < document.length()) {
            var character = document.charAt(p);
            if (character == '{') {
                depth++;
            } else if (character == '}') {
                depth--;
                if (depth == 0) {
                    return document.substring(start, p + 1);
                }
            }
            p++;
        }
        throw new IllegalArgumentException("no qualification block in the document");
    }
}
