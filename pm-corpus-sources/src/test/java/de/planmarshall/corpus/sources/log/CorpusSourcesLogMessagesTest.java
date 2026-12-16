/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.corpus.sources.log;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.tools.logging.LogRecord;
import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.log.LogMessageListing;

/**
 * The holder numbers every message of {@code pm-corpus-sources} once (PM-IMPL-1): two messages with one identifier cannot
 * be told apart in a log, and an identifier outside the range of its level reads as another level.
 */
// Every datum in this class is a contract: the log-message identifiers, their level ranges and their templates.
@DisplayName("CorpusSourcesLogMessages")
class CorpusSourcesLogMessagesTest {

    /** The generated listing of this holder, resolved from the repository root above the module. */
    private static final Path GENERATED = repositoryRoot().resolve("doc").resolve("log-messages")
            .resolve("pm-corpus-sources.adoc");

    /** Setting this system property regenerates the committed listing instead of only comparing it. */
    private static final String REGENERATE = "planmarshall.log-messages.regenerate";

    @ParameterizedTest(name = "{0} holds identifiers {1} to {2}")
    @CsvSource({"INFO, 1, 99", "WARN, 100, 199", "ERROR, 200, 299"})
    @DisplayName("every message lies in the range of its level and carries the prefix")
    void ranges(String level, int first, int last) throws Exception {
        var records = records(level);

        assertFalse(records.isEmpty(), "the level holds at least one record");
        for (LogRecord logRecord : records) {
            assertEquals(CorpusSourcesLogMessages.PREFIX, logRecord.getPrefix(),
                    "Every record carries the holder prefix");
            assertTrue(logRecord.getIdentifier() >= first && logRecord.getIdentifier() <= last,
                    "the identifier lies in the level's range");
        }
    }

    @Test
    @DisplayName("no identifier is used twice")
    void unique() throws Exception {
        var all = new ArrayList<LogRecord>();
        for (String level : List.of("INFO", "WARN", "ERROR")) {
            all.addAll(records(level));
        }
        var seen = new HashSet<Integer>();

        for (LogRecord logRecord : all) {
            assertTrue(seen.add(logRecord.getIdentifier()), "no identifier is used by two records");
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "CORPUS_SOURCE_IMPORTED|INFO|1|Corpus source '%s' imported with %s items",
            "CORPUS_SOURCE_MISSED|WARN|100|Corpus source '%s' missed, its items are left out: %s",
            "CORPUS_LFS_OBJECT_UNAVAILABLE|WARN|101|LFS object '%s' of '%s' not downloaded: %s",
            "CORPUS_HTTPS_SOURCE_UNAVAILABLE|WARN|102|HTTPS source '%s' not fetched: %s",
            "CORPUS_SOURCE_HASH_MISMATCH|ERROR|200|Corpus source '%s' fails its hash: file '%s' expected %s, found %s"})
    @DisplayName("the import messages carry their identifier and template")
    void importMessages(String name, String level, int identifier, String template) throws Exception {
        var holder = Class.forName(CorpusSourcesLogMessages.class.getName() + "$" + level);
        var logRecord = (LogRecord) holder.getField(name).get(null);

        assertEquals(CorpusSourcesLogMessages.PREFIX, logRecord.getPrefix(),
                "The message prefix is the holder prefix");
        assertEquals(identifier, logRecord.getIdentifier(), "The message keeps its identifier");
        assertEquals(template, logRecord.getTemplate(), "The message keeps its template");
    }

    @Test
    @DisplayName("the prefix is not the prefix of the holder of pm-core")
    void prefixOwn() {
        assertNotEquals(CoreLogMessages.PREFIX, CorpusSourcesLogMessages.PREFIX,
                "The prefix differs from the core holder");
    }

    @Test
    @DisplayName("the committed listing is the holder's current generation")
    void generatedListingIsCurrent() throws Exception {
        var expected = LogMessageListing.render(CorpusSourcesLogMessages.class).getBytes(UTF_8);
        if (Boolean.getBoolean(REGENERATE)) {
            Files.write(GENERATED, expected);
        }
        var actual = Files.readAllBytes(GENERATED);

        assertTrue(LogMessageListing.same(expected, actual), "the committed listing matches the holder");
    }

    @Test
    @DisplayName("the byte check names a file with one identifier changed")
    void byteCheckNamesAChangedListing(@TempDir Path tempDir) throws Exception {
        var expected = LogMessageListing.render(CorpusSourcesLogMessages.class);
        var tampered = expected.replace("PM_CORPUS_SOURCES-1 |", "PM_CORPUS_SOURCES-99 |");
        var changed = tempDir.resolve("pm-corpus-sources.adoc");
        Files.writeString(changed, tampered, UTF_8);

        assertAll(
                () -> assertNotEquals(expected, tampered, "the control changes one identifier"),
                () -> assertFalse(LogMessageListing.same(expected.getBytes(UTF_8), Files.readAllBytes(changed)),
                        "a changed identifier is a mismatch"));
    }

    /** The directory above the working directory that holds {@code pm-core} and the root POM. */
    private static Path repositoryRoot() {
        var dir = Path.of("").toAbsolutePath();
        while (dir != null
                && !(Files.isDirectory(dir.resolve("pm-core")) && Files.isRegularFile(dir.resolve("pom.xml")))) {
            dir = dir.getParent();
        }
        assertNotNull(dir, "repository root not found above the working directory");
        return dir;
    }

    private static List<LogRecord> records(String level) throws ReflectiveOperationException {
        var holder = Class.forName(CorpusSourcesLogMessages.class.getName() + "$" + level);
        var records = new ArrayList<LogRecord>();
        for (Field field : holder.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && LogRecord.class.isAssignableFrom(field.getType())) {
                records.add((LogRecord) field.get(null));
            }
        }
        return records;
    }
}
