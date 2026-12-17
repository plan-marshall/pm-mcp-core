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
        var current = read(file, document);
        var raw = new String(document, java.nio.charset.StandardCharsets.UTF_8);
        var spliced = splice(raw, current.revision() + 1, settings);
        return spliced.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * Replaces the {@code settings.epic} block and the revision by raw text splicing, so every other member of the
     * operator's document, {@code settings.qualification} included, keeps its exact bytes.
     */
    private static String splice(String raw, long nextRevision, EpicSettingsStore.Settings settings) {
        var rootStart = skipWhitespace(raw, 0);
        if (rootStart >= raw.length() || raw.charAt(rootStart) != '{') {
            throw unreadable("the local configuration is not a JSON object");
        }
        int revisionStart = -1;
        int revisionEnd = -1;
        int settingsStart = -1;
        int settingsEnd = -1;
        int rootClose = -1;
        int p = rootStart + 1;
        while (p < raw.length()) {
            p = skipWhitespace(raw, p);
            if (p < raw.length() && raw.charAt(p) == '}') {
                rootClose = p;
                break;
            }
            if (p >= raw.length() || raw.charAt(p) != '"') {
                throw unreadable("the local configuration is not a JSON object");
            }
            var keyEnd = stringEnd(raw, p);
            var key = raw.substring(p + 1, keyEnd - 1);
            p = skipWhitespace(raw, keyEnd);
            if (p >= raw.length() || raw.charAt(p) != ':') {
                throw unreadable("the local configuration is not a JSON object");
            }
            var valueStart = skipWhitespace(raw, p + 1);
            var valueEnd = valueEnd(raw, valueStart);
            if ("revision".equals(key)) {
                revisionStart = valueStart;
                revisionEnd = valueEnd;
            } else if ("settings".equals(key)) {
                settingsStart = valueStart;
                settingsEnd = valueEnd;
            }
            p = skipWhitespace(raw, valueEnd);
            if (p < raw.length() && raw.charAt(p) == ',') {
                p++;
            }
        }
        if (revisionStart < 0 || rootClose < 0) {
            throw unreadable("the local configuration lacks its revision");
        }
        var epicJson = "{\"parallelization_scope\":" + settings.parallelizationScope() + ",\"auto_start\":"
                + settings.autoStart() + ",\"overlap_max_files\":" + settings.overlapMaxFiles() + "}";
        var edits = new java.util.ArrayList<Edit>();
        edits.add(new Edit(revisionStart, revisionEnd, Long.toString(nextRevision)));
        if (settingsStart >= 0) {
            var settingsText = raw.substring(settingsStart, settingsEnd);
            edits.add(new Edit(settingsStart, settingsEnd, spliceSettings(settingsText, epicJson)));
        } else {
            var separator = isEmptyObject(raw, rootStart, rootClose) ? "" : ",";
            edits.add(new Edit(rootClose, rootClose,
                    separator + "\"settings\":{\"epic\":" + epicJson + "}"));
        }
        edits.sort((first, second) -> Integer.compare(second.start(), first.start()));
        var result = new StringBuilder(raw);
        for (var edit : edits) {
            result.replace(edit.start(), edit.end(), edit.replacement());
        }
        return result.toString();
    }

    private static String spliceSettings(String settingsText, String epicJson) {
        int epicStart = -1;
        int epicEnd = -1;
        int p = skipWhitespace(settingsText, 1);
        while (p < settingsText.length() && settingsText.charAt(p) != '}') {
            var keyEnd = stringEnd(settingsText, p);
            var key = settingsText.substring(p + 1, keyEnd - 1);
            p = skipWhitespace(settingsText, keyEnd) + 1;
            p = skipWhitespace(settingsText, p);
            var valueStart = p;
            var valueEnd = valueEnd(settingsText, valueStart);
            if ("epic".equals(key)) {
                epicStart = valueStart;
                epicEnd = valueEnd;
            }
            p = skipWhitespace(settingsText, valueEnd);
            if (p < settingsText.length() && settingsText.charAt(p) == ',') {
                p++;
            }
            p = skipWhitespace(settingsText, p);
        }
        if (epicStart >= 0) {
            return settingsText.substring(0, epicStart) + epicJson + settingsText.substring(epicEnd);
        }
        var close = settingsText.lastIndexOf('}');
        var separator = isEmptyObject(settingsText, 0, close) ? "" : ",";
        return settingsText.substring(0, close) + separator + "\"epic\":" + epicJson + settingsText.substring(close);
    }

    private static boolean isEmptyObject(String text, int open, int close) {
        return skipWhitespace(text, open + 1) == close;
    }

    private record Edit(int start, int end, String replacement) {
    }

    private static int skipWhitespace(String text, int start) {
        var p = start;
        while (p < text.length() && Character.isWhitespace(text.charAt(p))) {
            p++;
        }
        return p;
    }

    private static int stringEnd(String text, int start) {
        var p = start + 1;
        while (p < text.length()) {
            var character = text.charAt(p);
            if (character == '\\') {
                p += 2;
            } else if (character == '"') {
                return p + 1;
            } else {
                p++;
            }
        }
        throw unreadable("a string in the local configuration is not closed");
    }

    private static int valueEnd(String text, int start) {
        if (start >= text.length()) {
            throw unreadable("a member of the local configuration has no value");
        }
        var first = text.charAt(start);
        if (first == '"') {
            return stringEnd(text, start);
        }
        if (first == '{' || first == '[') {
            var depth = 0;
            var p = start;
            while (p < text.length()) {
                var character = text.charAt(p);
                if (character == '"') {
                    p = stringEnd(text, p);
                    continue;
                }
                if (character == '{' || character == '[') {
                    depth++;
                } else if (character == '}' || character == ']') {
                    depth--;
                    if (depth == 0) {
                        return p + 1;
                    }
                }
                p++;
            }
            throw unreadable("an object in the local configuration is not closed");
        }
        var p = start;
        while (p < text.length() && !Character.isWhitespace(text.charAt(p)) && ",}]".indexOf(text.charAt(p)) < 0) {
            p++;
        }
        return p;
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
