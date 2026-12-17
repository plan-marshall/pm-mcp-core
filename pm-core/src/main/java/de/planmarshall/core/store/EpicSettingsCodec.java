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

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;
import static de.planmarshall.core.store.StrictJson.bool;
import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Objects;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Reads and writes the {@code settings.epic} member of a project's {@code local-config.json} (Store Schemas § Operator
 * Local Configuration, {@code epic-defaults}). The file is the operator's document and holds far more than these three
 * members, so the codec copies every other member, {@code settings.qualification} included, through untouched and
 * replaces that one block; the document's {@code revision} is incremented by one on every write.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicSettingsCodec {

    private static final String FIELD_REVISION = "revision";
    private static final String FIELD_SETTINGS = "settings";
    private static final String FIELD_EPIC = "epic";
    private static final String FIELD_SCOPE = "parallelization_scope";
    private static final String FIELD_AUTO_START = "auto_start";
    private static final String FIELD_OVERLAP = "overlap_max_files";

    /**
     * The project's own epic settings as the document records them, before the machine defaults and compiled
     * defaults are applied.
     *
     * @param revision             the document's revision
     * @param parallelizationScope the project's value; {@code null} when unset
     * @param autoStart            the project's value; {@code null} when unset
     * @param overlapMaxFiles      the project's value; {@code null} when unset
     * @since 0.1
     */
    @Builder
    public record Document(long revision, @Nullable Integer parallelizationScope, @Nullable Boolean autoStart,
    @Nullable Integer overlapMaxFiles) {

        /** @return the document of a file that does not exist */
        public static Document absent() {
            return new Document(0L, null, null, null);
        }
    }

    /**
     * Reads the project's epic settings and the document's revision.
     *
     * @param file     the document's file, named by a refusal
     * @param document the document, UTF-8 encoded
     * @return the project's values and the document's revision
     * @throws StoreRefusal if the document declares another format version or is unreadable
     */
    public static Document read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        var reader = new DocumentReader(file);
        try {
            reader.read(document, null);
        } catch (StrictJson.Malformed e) {
            throw StoreRefusal.unreadable(file, 1, String.valueOf(e.getMessage()), e);
        }
        return new Document(reader.revision, reader.scope, reader.autoStart, reader.overlap);
    }

    /**
     * Replaces the epic settings of a local configuration document, keeping every other member untouched.
     *
     * @param file     the document's file, named by a refusal
     * @param document the document, UTF-8 encoded
     * @param settings the settings to write
     * @return the document with the new settings and the next revision, UTF-8 encoded
     * @throws StoreRefusal if the document declares another format version or is unreadable
     */
    public static byte[] write(Path file, byte[] document, EpicSettingsStore.Settings settings) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(settings, "settings");
        var reader = new DocumentReader(file);
        try {
            reader.read(document, settings);
        } catch (StrictJson.Malformed e) {
            throw StoreRefusal.unreadable(file, 1, String.valueOf(e.getMessage()), e);
        }
        return Objects.requireNonNull(reader.rewritten, "rewritten");
    }

    private static final class DocumentReader {

        private final Path file;
        private long revision;
        private @Nullable Integer scope;
        private @Nullable Boolean autoStart;
        private @Nullable Integer overlap;
        private byte @Nullable [] rewritten;

        DocumentReader(Path file) {
            this.file = file;
        }

        void read(byte[] document, EpicSettingsStore.@Nullable Settings replacement) {
            try (var parser = StrictJson.factory().createParser(document)) {
                if (parser.nextToken() != JsonToken.START_OBJECT) {
                    throw unreadable("the local configuration is not a JSON object");
                }
                var seen = new HashSet<String>();
                var out = new ByteArrayOutputStream();
                try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
                    generator.writeStartObject();
                    var settingsSeen = copyTopLevel(parser, generator, replacement, seen);
                    requireVersionAndRevision(seen);
                    if (replacement != null && !settingsSeen) {
                        generator.writeObjectFieldStart(FIELD_SETTINGS);
                        writeEpic(generator, replacement);
                        generator.writeEndObject();
                    }
                    generator.writeEndObject();
                }
                if (replacement == null) {
                    return;
                }
                rewritten = out.toByteArray();
            } catch (IOException e) {
                throw StoreRefusal.unreadable(file, 1, String.valueOf(e.getMessage()), e);
            }
        }

        private boolean copyTopLevel(JsonParser parser, JsonGenerator generator,
                EpicSettingsStore.@Nullable Settings replacement, HashSet<String> seen) throws IOException {
            var settingsSeen = false;
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = nextField(parser, seen);
                switch (field) {
                    case FIELD_FORMAT_VERSION -> copyFormatVersion(parser, generator);
                    case FIELD_REVISION -> copyRevision(parser, generator, replacement);
                    case FIELD_SETTINGS -> {
                        settingsSeen = true;
                        copySettings(parser, generator, replacement);
                    }
                    default -> copyMember(parser, generator, field);
                }
            }
            return settingsSeen;
        }

        private static void copyFormatVersion(JsonParser parser, JsonGenerator generator) throws IOException {
            if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT || parser.getIntValue() != 1) {
                throw unreadable("'format_version' is not 1");
            }
            generator.writeNumberField(FIELD_FORMAT_VERSION, 1);
        }

        private void copyRevision(JsonParser parser, JsonGenerator generator,
                EpicSettingsStore.@Nullable Settings replacement) throws IOException {
            var documentRevision = integer(parser, FIELD_REVISION);
            if (replacement == null) {
                this.revision = documentRevision;
                generator.writeNumberField(FIELD_REVISION, documentRevision);
                return;
            }
            try {
                generator.writeNumberField(FIELD_REVISION, Math.addExact(documentRevision, 1));
            } catch (ArithmeticException e) {
                throw unreadable("'revision' cannot be incremented", e);
            }
        }

        private void copySettings(JsonParser parser, JsonGenerator generator,
                EpicSettingsStore.@Nullable Settings replacement) throws IOException {
            generator.writeFieldName(FIELD_SETTINGS);
            requireObject(parser, FIELD_SETTINGS);
            generator.writeStartObject();
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = nextField(parser, seen);
                if (FIELD_EPIC.equals(field)) {
                    readEpic(parser);
                    if (replacement != null) {
                        writeEpic(generator, replacement);
                    } else {
                        generator.writeFieldName(FIELD_EPIC);
                        // the original block is re-serialized from the read values below
                        writeReadEpic(generator);
                    }
                    continue;
                }
                generator.writeFieldName(field);
                generator.copyCurrentStructure(parser);
            }
            if (replacement != null && !seen.contains(FIELD_EPIC)) {
                writeEpic(generator, replacement);
            }
            generator.writeEndObject();
        }

        private void readEpic(JsonParser parser) throws IOException {
            requireObject(parser, FIELD_EPIC);
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = nextField(parser, seen);
                switch (field) {
                    case FIELD_SCOPE -> scope = (int) bounded(parser, field, 1, Integer.MAX_VALUE);
                    case FIELD_AUTO_START -> autoStart = bool(parser, field);
                    case FIELD_OVERLAP -> overlap = (int) bounded(parser, field, 0,
                            EpicSettingsStore.MAX_OVERLAP_MAX_FILES);
                    default -> throw undeclared(field);
                }
            }
        }

        private static long bounded(JsonParser parser, String field, int min, int max) throws IOException {
            var value = integer(parser, field);
            if (value < min || value > max) {
                throw unreadable("'%s' lies outside its bound: %d".formatted(field, value));
            }
            return value;
        }

        private void writeReadEpic(JsonGenerator generator) throws IOException {
            generator.writeStartObject();
            if (scope != null) {
                generator.writeNumberField(FIELD_SCOPE, scope);
            }
            if (autoStart != null) {
                generator.writeBooleanField(FIELD_AUTO_START, autoStart);
            }
            if (overlap != null) {
                generator.writeNumberField(FIELD_OVERLAP, overlap);
            }
            generator.writeEndObject();
        }

        private static void writeEpic(JsonGenerator generator, EpicSettingsStore.Settings settings)
                throws IOException {
            generator.writeObjectFieldStart(FIELD_EPIC);
            generator.writeNumberField(FIELD_SCOPE, settings.parallelizationScope());
            generator.writeBooleanField(FIELD_AUTO_START, settings.autoStart());
            generator.writeNumberField(FIELD_OVERLAP, settings.overlapMaxFiles());
            generator.writeEndObject();
        }

        private static void copyMember(JsonParser parser, JsonGenerator generator, String field) throws IOException {
            generator.writeFieldName(field);
            generator.copyCurrentStructure(parser);
        }

        private static void requireVersionAndRevision(HashSet<String> seen) {
            if (!seen.contains(FIELD_FORMAT_VERSION)) {
                throw unreadable("'format_version' is missing");
            }
            if (!seen.contains(FIELD_REVISION)) {
                throw unreadable("'revision' is missing");
            }
        }
    }
}
