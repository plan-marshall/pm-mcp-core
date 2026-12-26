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

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Reads and writes the {@code epic} member of a project's {@code local-config.json} (Store Schemas § Operator Local
 * Configuration, {@code epic-defaults}; the key is a member of the shared {@code $defs/settings} block at the document
 * root). The file is the operator's document and holds far more than these three values, so the codec copies every
 * other root-level member, {@code qualification} included, through untouched and replaces that one block; the
 * document's {@code revision} is incremented by one on every write.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicSettingsCodec {

    private static final String FIELD_REVISION = "revision";
    private static final String FIELD_EPIC = "epic";
    private static final String FIELD_SCOPE = "parallelization_scope";
    private static final String FIELD_AUTO_START = "auto_start";
    private static final String FIELD_OVERLAP = "overlap_max_files";

    private enum EpicField {
        SCOPE(FIELD_SCOPE),
        AUTO_START(FIELD_AUTO_START),
        OVERLAP(FIELD_OVERLAP);

        private final String wireName;

        EpicField(String wireName) {
            this.wireName = wireName;
        }

        static Optional<EpicField> of(String wireName) {
            for (var field : values()) {
                if (field.wireName.equals(wireName)) {
                    return Optional.of(field);
                }
            }
            return Optional.empty();
        }
    }

    static Set<String> epicFields() {
        var fields = new HashSet<String>();
        for (var field : EpicField.values()) {
            fields.add(field.wireName);
        }
        return Set.copyOf(fields);
    }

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
        StrictJson.requireCurrentVersion(file, document, EpicSettingsStore.FORMAT_VERSION);
        var reader = new DocumentReader(file);
        try {
            reader.read(document);
        } catch (StrictJson.Malformed e) {
            throw StoreRefusal.unreadable(file, EpicSettingsStore.FORMAT_VERSION, String.valueOf(e.getMessage()), e);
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
        long nextRevision;
        try {
            nextRevision = Math.addExact(current.revision(), 1);
        } catch (ArithmeticException e) {
            throw StoreRefusal.unreadable(file, EpicSettingsStore.FORMAT_VERSION,
                    "'revision' cannot be incremented: " + current.revision(), e);
        }
        var epicJson = "{\"parallelization_scope\":" + settings.parallelizationScope() + ",\"auto_start\":"
                + settings.autoStart() + ",\"overlap_max_files\":" + settings.overlapMaxFiles() + "}";
        return LocalConfigSplice.replace(new String(document, StandardCharsets.UTF_8), nextRevision, FIELD_EPIC, epicJson)
                .getBytes(StandardCharsets.UTF_8);
    }

    private static final class DocumentReader {

        private final Path file;
        private long revision;
        private @Nullable Integer scope;
        private @Nullable Boolean autoStart;
        private @Nullable Integer overlap;

        DocumentReader(Path file) {
            this.file = file;
        }

        void read(byte[] document) {
            try (var parser = StrictJson.factory().createParser(document)) {
                parser.nextToken();
                var seen = new HashSet<String>();
                while (parser.nextToken() == JsonToken.FIELD_NAME) {
                    var field = nextField(parser, seen);
                    switch (field) {
                        case FIELD_FORMAT_VERSION -> parser.skipChildren();
                        case FIELD_REVISION -> revision = readRevision(parser);
                        case FIELD_EPIC -> readEpic(parser);
                        default -> parser.skipChildren();
                    }
                }
                if (parser.nextToken() != null) {
                    throw unreadable("content after the local configuration");
                }
                requireRevision(seen);
            } catch (IOException e) {
                throw StoreRefusal.unreadable(file, 1, String.valueOf(e.getMessage()), e);
            }
        }

        private static long readRevision(JsonParser parser) throws IOException {
            var value = integer(parser, FIELD_REVISION);
            if (value < 0) {
                throw unreadable("'revision' must not be negative: " + value);
            }
            return value;
        }

        private void readEpic(JsonParser parser) throws IOException {
            requireObject(parser, FIELD_EPIC);
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = nextField(parser, seen);
                var epicField = EpicField.of(field).orElseThrow(() -> undeclared(field));
                switch (epicField) {
                    case SCOPE -> scope = (int) bounded(parser, field, 1, Integer.MAX_VALUE);
                    case AUTO_START -> autoStart = bool(parser, field);
                    case OVERLAP -> overlap = (int) bounded(parser, field, 0,
                            EpicSettingsStore.MAX_OVERLAP_MAX_FILES);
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

        private static void requireRevision(HashSet<String> seen) {
            if (!seen.contains(FIELD_REVISION)) {
                throw unreadable("'revision' is missing");
            }
        }
    }
}
