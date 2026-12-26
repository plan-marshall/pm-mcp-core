/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;


import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ProtectedDiffAcceptance;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StrictJson;

/**
 * The store {@code accepted-changes.json} of a plan: what the operator accepted of a pull request source after the
 * plan was created (Filesystem Layout § The Source Directory). It lies beside {@code sources/}, whose files never
 * change, and is absent until the first such acceptance. Every write is a transaction of the plan, so the plan's digest
 * sidecar covers it.
 *
 * @param acceptances the acceptances in the order they were given
 * @since 0.1
 */
public record AcceptedChanges(List<Acceptance> acceptances) {

    /** The name of the store, relative to the plan's directory. */
    public static final String FILE_NAME = "accepted-changes.json";

    private static final int FORMAT_VERSION = 1;
    private static final String FIELD_ACCEPTANCES = "acceptances";
    private static final String FIELD_SOURCE_ID = "source_id";
    private static final String FIELD_HEAD_SHA = "head_sha";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_ACCEPTED_AT = "accepted_at";
    private static final String FIELD_DIFFS = "diffs";
    private static final String FIELD_PATH = "path";
    private static final String FIELD_DIFF_DIGEST = "diff_digest";

    /**
     * The operator's word on the flagged files of one head.
     *
     * @param sourceId   the pull request source
     * @param headSha    the head whose flagged files were shown
     * @param reason     the operator's reason, 1 to {@link SourceManifest#MAX_VERDICT_REASON} characters
     * @param acceptedAt when it was given
     * @param diffs      the accepted files, each with exactly the diff that was shown; never empty
     * @since 0.1
     */
    @Builder
    public record Acceptance(String sourceId, String headSha, String reason, Instant acceptedAt,
    List<ProtectedDiffAcceptance> diffs) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the id or the head is blank, the reason does not fit its bound, or no diff
         *                                  is accepted
         */
        public Acceptance {
            requireNonBlank(sourceId, FIELD_SOURCE_ID);
            requireNonBlank(headSha, FIELD_HEAD_SHA);
            requireNonBlank(reason, FIELD_REASON);
            if (reason.length() > SourceManifest.MAX_VERDICT_REASON) {
                throw new IllegalArgumentException("'%s' has more than %d characters".formatted(FIELD_REASON,
                        SourceManifest.MAX_VERDICT_REASON));
            }
            Objects.requireNonNull(acceptedAt, "acceptedAt");
            diffs = List.copyOf(Objects.requireNonNull(diffs, FIELD_DIFFS));
            if (diffs.isEmpty()) {
                throw new IllegalArgumentException("An acceptance without a diff covers nothing");
            }
        }

        private static void requireNonBlank(String value, String field) {
            if (Objects.requireNonNull(value, field).isBlank()) {
                throw new IllegalArgumentException("'%s' must not be blank".formatted(field));
            }
        }
    }

    /** @throws NullPointerException if the acceptances are {@code null} or hold {@code null} */
    public AcceptedChanges {
        acceptances = List.copyOf(Objects.requireNonNull(acceptances, FIELD_ACCEPTANCES));
    }

    /**
     * @param acceptance a further acceptance
     * @return these acceptances with the further one at the end
     */
    AcceptedChanges with(Acceptance acceptance) {
        return new AcceptedChanges(Stream.concat(acceptances.stream(), Stream.of(acceptance)).toList());
    }

    /**
     * @param sourceId a source of the plan
     * @return every diff that was accepted for that source
     */
    List<ProtectedDiffAcceptance> of(String sourceId) {
        return acceptances.stream().filter(acceptance -> acceptance.sourceId().equals(sourceId))
                .flatMap(acceptance -> acceptance.diffs().stream()).distinct().toList();
    }

    /** @return the bytes of the store */
    byte[] write() {
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, FORMAT_VERSION);
            generator.writeArrayFieldStart(FIELD_ACCEPTANCES);
            for (var acceptance : acceptances) {
                generator.writeStartObject();
                generator.writeStringField(FIELD_SOURCE_ID, acceptance.sourceId());
                generator.writeStringField(FIELD_HEAD_SHA, acceptance.headSha());
                generator.writeStringField(FIELD_REASON, acceptance.reason());
                StrictJson.writeInstant(generator, FIELD_ACCEPTED_AT, acceptance.acceptedAt());
                generator.writeArrayFieldStart(FIELD_DIFFS);
                for (var diff : acceptance.diffs()) {
                    generator.writeStartObject();
                    generator.writeStringField(FIELD_PATH, diff.path());
                    generator.writeStringField(FIELD_DIFF_DIGEST, diff.diffDigest());
                    generator.writeEndObject();
                }
                generator.writeEndArray();
                generator.writeEndObject();
            }
            generator.writeEndArray();
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The accepted changes cannot be written to memory", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the store, for the refusal
     * @param document its bytes
     * @return the accepted changes
     * @throws StoreRefusal if the store is unreadable or of another format version
     */
    static AcceptedChanges read(Path file, byte[] document) {
        return StrictJson.read(file, document, FORMAT_VERSION, AcceptedChanges::readDocument);
    }

    private static AcceptedChanges readDocument(JsonParser parser) throws IOException {
        var seen = new HashSet<String>();
        List<Acceptance> acceptances = List.of();
        StrictJson.requireObject(parser, "the document");
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            var field = StrictJson.nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> StrictJson.integer(parser, field);
                case FIELD_ACCEPTANCES ->
                    acceptances = StrictJson.array(parser, field, AcceptedChanges::readAcceptance);
                default -> throw StrictJson.undeclared(field);
            }
        }
        StrictJson.requireFields(seen, "document", FIELD_ACCEPTANCES);
        return new AcceptedChanges(acceptances);
    }

    private static Acceptance readAcceptance(JsonParser parser, String name) throws IOException {
        var seen = new HashSet<String>();
        var acceptance = Acceptance.builder();
        StrictJson.requireObject(parser, name);
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            var field = StrictJson.nextField(parser, seen);
            switch (field) {
                case FIELD_SOURCE_ID -> acceptance.sourceId(StrictJson.string(parser, field));
                case FIELD_HEAD_SHA -> acceptance.headSha(StrictJson.string(parser, field));
                case FIELD_REASON -> acceptance.reason(StrictJson.string(parser, field));
                case FIELD_ACCEPTED_AT -> acceptance.acceptedAt(StrictJson.instant(parser, field));
                case FIELD_DIFFS -> acceptance.diffs(StrictJson.array(parser, field, AcceptedChanges::readDiff));
                default -> throw StrictJson.undeclared(field);
            }
        }
        StrictJson.requireFields(seen, name, FIELD_SOURCE_ID, FIELD_HEAD_SHA, FIELD_REASON, FIELD_ACCEPTED_AT,
                FIELD_DIFFS);
        try {
            return acceptance.build();
        } catch (IllegalArgumentException e) {
            throw StrictJson.unreadable(e.getMessage(), e);
        }
    }

    private static ProtectedDiffAcceptance readDiff(JsonParser parser, String name) throws IOException {
        var seen = new HashSet<String>();
        @Nullable String path = null;
        @Nullable String digest = null;
        StrictJson.requireObject(parser, name);
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            var field = StrictJson.nextField(parser, seen);
            switch (field) {
                case FIELD_PATH -> path = StrictJson.string(parser, field);
                case FIELD_DIFF_DIGEST -> digest = StrictJson.string(parser, field);
                default -> throw StrictJson.undeclared(field);
            }
        }
        StrictJson.requireFields(seen, name, FIELD_PATH, FIELD_DIFF_DIGEST);
        try {
            return new ProtectedDiffAcceptance(Objects.requireNonNull(path), Objects.requireNonNull(digest));
        } catch (IllegalArgumentException e) {
            throw StrictJson.unreadable(e.getMessage(), e);
        }
    }
}
