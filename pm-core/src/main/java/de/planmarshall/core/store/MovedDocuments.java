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

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.RemovalRequest;

/**
 * The record {@value #FILE_NAME} of the documents a start took by move: where each original lies, what was stored of
 * it, and whether git tracks it (Filesystem Layout § The Source Directory). A move becomes final with the creation, so
 * nothing is deleted while the entry exists; the record moves with the entry's sources into the new scope, where
 * {@link MovedDocumentsCompletion} acts on it.
 * <p>
 * It lies beside {@code sources/} and not in it: the source directory of an epic is git-tracked, and the paths of the
 * operator's own files are no content of a repository.
 *
 * @param entryId   the pending entry the documents were moved into
 * @param documents the originals, each once
 * @since 0.1
 */
public record MovedDocuments(EntryId entryId, List<Document> documents) {

    /** The name of the record, in the entry's directory and in the directory of the scope it created. */
    public static final String FILE_NAME = "moved-documents.json";

    private static final int FORMAT_VERSION = 1;
    private static final Pattern SHA_256 = Pattern.compile("^[0-9a-f]{64}$");
    private static final String FIELD_ENTRY_ID = "entry_id";
    private static final String FIELD_DOCUMENTS = "documents";
    private static final String FIELD_ORIGINAL = "original";
    private static final String FIELD_STORED_PATH = "stored_path";
    private static final String FIELD_SHA256 = "sha256";
    private static final String FIELD_TRACKED_PATH = "tracked_path";

    /**
     * One moved document.
     *
     * @param original    the absolute path of the original
     * @param storedPath  the path of the stored copy below {@code sources/}, as the manifest names it
     * @param sha256      the SHA-256 of the stored content
     * @param trackedPath the path of the original below the checkout where git tracks it, its names joined with
     *                    {@code /}; {@code null} for an original git does not track
     * @since 0.1
     */
    @Builder
    public record Document(String original, String storedPath, String sha256, @Nullable String trackedPath) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the original is no absolute path, the stored path is none of a source
         *                                  directory, the digest is no SHA-256, or a removal cannot name the tracked
         *                                  path
         */
        public Document {
            Objects.requireNonNull(original, FIELD_ORIGINAL);
            Objects.requireNonNull(storedPath, "storedPath");
            Objects.requireNonNull(sha256, FIELD_SHA256);
            if (!Path.of(original).isAbsolute()) {
                throw new IllegalArgumentException("The original of a moved document is no absolute path: " + original);
            }
            if (!JournalScope.isStorePath(storedPath)) {
                throw new IllegalArgumentException("Not a path of the source directory: " + storedPath);
            }
            if (!SHA_256.matcher(sha256).matches()) {
                throw new IllegalArgumentException("Not the SHA-256 of a stored document: " + original);
            }
            if (trackedPath != null) {
                // The removal's own rule: a path it refuses must not be recorded and found at the landing
                Objects.requireNonNull(new RemovalRequest.Document(trackedPath, sha256));
            }
        }

        /** @return whether git tracked the original when it was stored */
        public boolean tracked() {
            return trackedPath != null;
        }
    }

    /** @throws NullPointerException if a component is {@code null} */
    public MovedDocuments {
        Objects.requireNonNull(entryId, "entryId");
        documents = List.copyOf(Objects.requireNonNull(documents, FIELD_DOCUMENTS));
    }

    /**
     * Adds moved documents. An original that is recorded already was picked again: the later copy stands for it.
     *
     * @param added the documents of a further move
     * @return the record with them
     */
    public MovedDocuments with(List<Document> added) {
        var byOriginal = new LinkedHashMap<String, Document>();
        documents.forEach(document -> byOriginal.put(document.original(), document));
        added.forEach(document -> byOriginal.put(document.original(), document));
        return new MovedDocuments(entryId, List.copyOf(byOriginal.values()));
    }

    /**
     * Takes originals out that stay where they are.
     *
     * @param kept the originals
     * @return the record without them
     */
    public MovedDocuments without(Collection<Path> kept) {
        var paths = kept.stream().map(Path::toString).collect(Collectors.toUnmodifiableSet());
        return new MovedDocuments(entryId,
                documents.stream().filter(document -> !paths.contains(document.original())).toList());
    }

    /**
     * Keeps the documents the manifest still holds: the original of a source the operator removed again is no moved
     * document any more.
     *
     * @param manifest the source manifest
     * @return the record of the documents whose copy the manifest names with the same digest
     */
    public MovedDocuments heldBy(SourceManifest manifest) {
        return new MovedDocuments(entryId,
                documents.stream().filter(document -> storedFile(manifest, document).isPresent()).toList());
    }

    static Optional<SourceManifest.SourceFile> storedFile(SourceManifest manifest, Document document) {
        return manifest.sources().stream().flatMap(source -> source.files().stream())
                .filter(file -> file.path().equals(document.storedPath()) && file.sha256().equals(document.sha256()))
                .findFirst();
    }

    /** @return the documents git tracks, which the short landing {@code git.land-removal} removes */
    public RemovalRequest removal() {
        return new RemovalRequest(tracked().stream().map(document -> new RemovalRequest.Document(
                Objects.requireNonNull(document.trackedPath(), "trackedPath"), document.sha256())).toList());
    }

    List<Document> tracked() {
        return documents.stream().filter(Document::tracked).toList();
    }

    /** @return the documents git does not track, which the completion deletes where they were */
    public List<Document> untracked() {
        return documents.stream().filter(document -> !document.tracked()).toList();
    }

    /**
     * @param scope a plan or an epic
     * @return the record of the documents its start moved; empty when it moved none, or every move is complete
     * @throws StoreRefusal         if the record is unreadable or of another format version
     * @throws UncheckedIOException if it cannot be read
     */
    public static Optional<MovedDocuments> of(JournalScope scope) {
        return readFrom(Objects.requireNonNull(scope, "scope").resolve(FILE_NAME));
    }

    /** Reads the record of a pending entry, which names the entry it lies in. */
    static Optional<MovedDocuments> ofEntry(Path file, EntryId entryId) {
        var moved = readFrom(file);
        if (moved.isPresent() && !moved.get().entryId().equals(entryId)) {
            throw StoreRefusal.unreadable(file, FORMAT_VERSION, "the moved documents of the entry %s name the entry %s"
                    .formatted(entryId, moved.get().entryId()), null);
        }
        return moved;
    }

    private static Optional<MovedDocuments> readFrom(Path file) {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.of(read(file, in.readAllBytes()));
        } catch (IOException e) {
            throw new UncheckedIOException("The record of the moved documents cannot be read: " + file, e);
        }
    }

    byte[] write() {
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out)) {
            generator.writeStartObject();
            generator.writeNumberField(StrictJson.FIELD_FORMAT_VERSION, FORMAT_VERSION);
            generator.writeStringField(FIELD_ENTRY_ID, entryId.value());
            generator.writeArrayFieldStart(FIELD_DOCUMENTS);
            for (var document : documents) {
                generator.writeStartObject();
                generator.writeStringField(FIELD_ORIGINAL, document.original());
                generator.writeStringField(FIELD_STORED_PATH, document.storedPath());
                generator.writeStringField(FIELD_SHA256, document.sha256());
                generator.writeStringField(FIELD_TRACKED_PATH, document.trackedPath());
                generator.writeEndObject();
            }
            generator.writeEndArray();
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The moved documents cannot be written to memory", e);
        }
        return out.toByteArray();
    }

    static MovedDocuments read(Path file, byte[] document) {
        return StrictJson.read(file, document, FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw StrictJson.unreadable(e.getMessage(), e);
            }
        });
    }

    private static MovedDocuments readDocument(JsonParser parser) throws IOException {
        var seen = new HashSet<String>();
        @Nullable String entryId = null;
        List<Document> documents = List.of();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = StrictJson.nextField(parser, seen);
            switch (field) {
                case StrictJson.FIELD_FORMAT_VERSION -> parser.skipChildren();
                case FIELD_ENTRY_ID -> entryId = StrictJson.string(parser, field);
                case FIELD_DOCUMENTS -> documents = StrictJson.array(parser, field, MovedDocuments::readMoved);
                default -> throw StrictJson.undeclared(field);
            }
        }
        StrictJson.requireFields(seen, "moved documents", FIELD_ENTRY_ID, FIELD_DOCUMENTS);
        return new MovedDocuments(new EntryId(Objects.requireNonNull(entryId, FIELD_ENTRY_ID)), documents);
    }

    private static Document readMoved(JsonParser parser, String name) throws IOException {
        StrictJson.requireObject(parser, name);
        var document = Document.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = StrictJson.nextField(parser, seen);
            switch (field) {
                case FIELD_ORIGINAL -> document.original(StrictJson.string(parser, field));
                case FIELD_STORED_PATH -> document.storedPath(StrictJson.string(parser, field));
                case FIELD_SHA256 -> document.sha256(StrictJson.string(parser, field));
                case FIELD_TRACKED_PATH -> document.trackedPath(StrictJson.nullableString(parser, field)
                        .orElse(null));
                default -> throw StrictJson.undeclared(field);
            }
        }
        StrictJson.requireFields(seen, "moved document", FIELD_ORIGINAL, FIELD_STORED_PATH, FIELD_SHA256,
                FIELD_TRACKED_PATH);
        return document.build();
    }
}
