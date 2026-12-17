/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.catalogue.CatalogueFinding;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The machine configuration stays readable when a provider key names no effective record (PLAN-CL-93 defect M4): the
 * key is reported as a finding {@code unknown_catalogue_record} and skipped, the document's other members come back,
 * and the store can rewrite the document without that key on the operator's act. A key naming a record in force is
 * unchanged.
 */
@EnableGeneratorController
@DisplayName("Machine configuration provider findings")
class MachineConfigurationProviderFindingsTest {

    @TempDir
    Path base;

    private Path file;
    private MachineConfigurationStore store;
    private String ghost;

    @BeforeEach
    void createStore() {
        file = base.resolve(MachineConfigurationStore.FILE_NAME);
        store = new MachineConfigurationStore(MachineConfigurationStore.file(base), new TestLocks());
        ghost = CoreGenerators.lowerCaseWords(4, 10).next();
    }

    private String document(String providers) {
        return """
                {"format_version":1,"revision":3,"max_build_slots":2,"lsp_idle_timeout_seconds":120,
                 "sources":{"documents_mode":"copy"},
                 "cleanup":{"plans_after_days":14,"epics_after_days":14,"logs_after_days":14,
                   "reports_after_days":14,"unenrolled_after_days":14,"remind_after_days":4},
                 "plan_defaults":{"landing":"landing.main","method":"method.test-first","asking":"ask.key-points"},
                 "providers":%s}""".formatted(providers);
    }

    @Test
    @DisplayName("a provider key naming no effective record is reported and skipped; the other members come back")
    void unknownProviderKeyIsSkippedAndReported() {
        var bytes = document("{\"" + ghost + "\":{\"available\":true}}").getBytes(UTF_8);

        var read = MachineConfigurationCodec.read(file, bytes);

        assertAll("the unknown provider key is reported and skipped",
                () -> assertTrue(read.providers().providers().isEmpty(), "the unknown key is skipped"),
                () -> assertEquals(1, read.findings().size(), "one finding is reported"),
                () -> assertEquals(CatalogueFinding.Code.UNKNOWN_CATALOGUE_RECORD,
                        read.findings().getFirst().code(), "the finding code is unknown_catalogue_record"),
                () -> assertEquals("/providers/" + ghost, read.findings().getFirst().pointer(),
                        "the finding points at the provider key"),
                () -> assertEquals(DocumentsMode.COPY, read.documentsMode(), "documents_mode comes back"),
                () -> assertEquals(14, read.cleanup().plansAfterDays().days(),
                        "the cleanup durations come back"),
                () -> assertEquals("landing.main", read.planDefaults().landing(), "plan_defaults comes back"));
    }

    @Test
    @DisplayName("the store reads such a document and rewrites it without the key")
    void storeRewritesWithoutTheKey() throws Exception {
        Files.writeString(file, document("{\"" + ghost + "\":{\"available\":true}}"));

        var snapshot = store.read();
        store.writeProviders(ProviderDefaults.none(), snapshot.revision());
        var rewritten = Files.readString(file);
        var reread = store.read();

        assertAll("the store rewrites the document without the unknown key",
                () -> assertEquals(1, snapshot.findings().size(), "the read reports the key as a finding"),
                () -> assertEquals(CatalogueFinding.Code.UNKNOWN_CATALOGUE_RECORD,
                        snapshot.findings().getFirst().code(), "the read's finding names the code"),
                () -> assertFalse(rewritten.contains(ghost), "the rewritten document drops the key"),
                () -> assertTrue(reread.providers().providers().isEmpty(), "no provider survives the rewrite"),
                () -> assertTrue(reread.findings().isEmpty(), "the rewritten document has no finding"));
    }

    @Test
    @DisplayName("a provider key that names a record in force is unchanged")
    void knownProviderKeyIsUnchanged() {
        var bytes = document("{\"github\":{\"available\":true,\"variant\":\"cli\","
                + "\"verification\":{\"passed\":true,\"at\":\"2026-01-01T00:00:00Z\","
                + "\"checks\":[{\"check\":\"origin\",\"ok\":true}]}}}")
                .getBytes(UTF_8);

        var read = MachineConfigurationCodec.read(file, bytes);

        assertAll("a provider in force is unchanged",
                () -> assertTrue(read.providers().providers().containsKey(Provider.GITHUB),
                        "the known provider survives"),
                () -> assertTrue(read.findings().isEmpty(), "no finding is reported for a record in force"),
                () -> assertEquals(DocumentsMode.COPY, read.documentsMode(), "documents_mode comes back"));
    }
}
