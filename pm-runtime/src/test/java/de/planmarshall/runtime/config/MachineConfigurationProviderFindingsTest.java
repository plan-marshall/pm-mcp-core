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
                () -> assertTrue(read.findings().getFirst().pointer().startsWith("/providers/"),
                        "the pointer names the providers member"),
                () -> assertEquals(DocumentsMode.COPY, read.documentsMode(), "documents_mode comes back"),
                () -> assertEquals(14, read.cleanup().plansAfterDays().days(),
                        "the cleanup durations come back"),
                () -> assertEquals("landing.main", read.planDefaults().landing(), "plan_defaults comes back"));
    }

    @Test
    @DisplayName("documents-mode and transcribe writes keep switched-off, removed, retired and tampered provider keys byte for byte")
    void unrelatedWritesKeepProviderKeysByteForByte() throws Exception {
        var rawProviders = ("{ \"git\" : { \"available\" : false, \"variant\" : \"cli\" },\n"
                + "  \"%s\" : { \"available\" : true },\n"
                + "  \"%s\" : { \"available\" : false },\n"
                + "  \"%s\" : { \"available\" : \"tampered\", \"nested\" : [ 1, 2 ] } }")
                .formatted(ghost, ghost + "-retired", ghost + "/tampered~key");
        Files.writeString(file, document(rawProviders));

        var snapshot = store.read();
        var beforeProviders = providersBytes(Files.readString(file));
        store.writeDocumentsMode(DocumentsMode.MOVE, snapshot.revision());
        var afterModeProviders = providersBytes(Files.readString(file));
        store.writeTranscribe(TranscribeConfiguration.off(), snapshot.revision() + 1);
        var afterTranscribeProviders = providersBytes(Files.readString(file));
        var escapedPointer = "/providers/" + (ghost + "/tampered~key").replace("~", "~0").replace("/", "~1");

        assertAll("an unrelated write keeps every provider key byte for byte",
                () -> assertEquals(3, snapshot.findings().size(), "the read reports the three skipped keys"),
                () -> assertEquals(escapedPointer, snapshot.findings().getLast().pointer(),
                        "the pointer escapes the raw key"),
                () -> assertEquals(beforeProviders, afterModeProviders,
                        "the documents-mode write keeps the providers bytes"),
                () -> assertEquals(beforeProviders, afterTranscribeProviders,
                        "the transcribe write keeps the providers bytes"),
                () -> assertEquals(3, snapshot.findingMessages().size(), "the findings reader reports each finding"));
    }

    private static String providersBytes(String document) {
        var start = document.indexOf("\"providers\":");
        var open = document.indexOf('{', start);
        var depth = 0;
        for (var index = open; index < document.length(); index++) {
            var character = document.charAt(index);
            if (character == '{') {
                depth++;
            } else if (character == '}') {
                depth--;
                if (depth == 0) {
                    return document.substring(open, index + 1);
                }
            }
        }
        throw new AssertionError("the providers member is not closed");
    }

    @Test
    @DisplayName("the operator's providers write changes the providers member")
    void operatorProvidersWriteChangesProviders() throws Exception {
        Files.writeString(file, document("{\"" + ghost + "\":{\"available\":true}}"));

        var snapshot = store.read();
        store.writeProviders(ProviderDefaults.none(), snapshot.revision());
        var reread = store.read();

        assertAll("the operator's act writes the providers member",
                () -> assertTrue(reread.providers().providers().isEmpty(), "the member is empty on the act"),
                () -> assertTrue(reread.findings().isEmpty(), "the rewritten document has no finding"));
    }

    @Test
    @DisplayName("a finding message escapes a line break in an unknown provider key")
    void findingMessageEscapesLineBreaks() throws Exception {
        Files.writeString(file, document("{\"" + ghost + "\\n" + ghost + "\":{\"available\":true}}"));

        var snapshot = store.read();
        var message = snapshot.findingMessages().getFirst();

        assertAll("an unknown key with a newline renders one line",
                () -> assertTrue(snapshot.findings().getFirst().pointer().contains("\n"),
                        "the structured pointer keeps the raw newline"),
                () -> assertTrue(message.contains("\\n"), "the rendered message escapes the line break"),
                () -> assertFalse(message.contains("\n"), "the rendered message stays on one line"));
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
