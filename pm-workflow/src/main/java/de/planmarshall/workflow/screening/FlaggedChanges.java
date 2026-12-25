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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ProtectedDiffAcceptance;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StrictJson;
import de.planmarshall.workflow.screening.PullRequestFlags.Flag;
import de.planmarshall.workflow.screening.PullRequestFlags.Reason;

/**
 * The file {@code flagged-changes.json} of a pull request source: the flags of the server's rule with the diffs, as the
 * operator is shown them (Filesystem Layout § The Source Directory). It is written with the source and never changed, so
 * what the operator accepts is what the file holds. It is evidence for the operator: no part of it goes to the screener
 * or to another model, because a diff is stored as the forge answered it and passes no cleaning.
 *
 * @param headSha the head commit the flags belong to
 * @param flags   the flags; never empty, because a pull request without one has no such file
 * @since 0.1
 */
public record FlaggedChanges(String headSha, List<Flag> flags) {

    /** The name of the file, beside {@code pull-request.md}. */
    public static final String FILE_NAME = "flagged-changes.json";

    private static final int FORMAT_VERSION = 1;
    private static final String FIELD_HEAD_SHA = "head_sha";
    private static final String FIELD_FLAGS = "flags";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_PATH = "path";
    private static final String FIELD_DIFF = "diff";

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if there is no flag
     */
    public FlaggedChanges {
        Objects.requireNonNull(headSha, "headSha");
        flags = List.copyOf(Objects.requireNonNull(flags, FIELD_FLAGS));
        if (flags.isEmpty()) {
            throw new IllegalArgumentException("A pull request without a flag has no flagged changes");
        }
    }

    /** @return what the operator accepts with the source: each file with exactly the diff that is shown here */
    public List<ProtectedDiffAcceptance> acceptances() {
        return flags.stream().flatMap(flag -> flag.acceptance().stream()).distinct().toList();
    }

    /** @return the bytes of the file */
    public byte[] write() {
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, FORMAT_VERSION);
            generator.writeStringField(FIELD_HEAD_SHA, headSha);
            generator.writeArrayFieldStart(FIELD_FLAGS);
            for (var flag : flags) {
                generator.writeStartObject();
                generator.writeStringField(FIELD_REASON, flag.reason().wireName());
                generator.writeStringField(FIELD_PATH, flag.path());
                generator.writeStringField(FIELD_DIFF, flag.diff());
                generator.writeEndObject();
            }
            generator.writeEndArray();
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The flagged changes cannot be written to memory", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file, for the refusal
     * @param document its bytes
     * @return the flagged changes
     * @throws StoreRefusal if the file is unreadable or of another format version
     */
    public static FlaggedChanges read(Path file, byte[] document) {
        return StrictJson.read(file, document, FORMAT_VERSION, FlaggedChanges::readDocument);
    }

    private static FlaggedChanges readDocument(JsonParser parser) throws IOException {
        var seen = new HashSet<String>();
        @Nullable String headSha = null;
        List<Flag> flags = List.of();
        StrictJson.requireObject(parser, "the document");
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            var field = StrictJson.nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> StrictJson.integer(parser, field);
                case FIELD_HEAD_SHA -> headSha = StrictJson.string(parser, field);
                case FIELD_FLAGS -> flags = StrictJson.array(parser, field, FlaggedChanges::readFlag);
                default -> throw StrictJson.undeclared(field);
            }
        }
        StrictJson.requireFields(seen, "document", FIELD_HEAD_SHA, FIELD_FLAGS);
        try {
            return new FlaggedChanges(Objects.requireNonNull(headSha), flags);
        } catch (IllegalArgumentException e) {
            throw StrictJson.unreadable(e.getMessage(), e);
        }
    }

    private static Flag readFlag(JsonParser parser, String name) throws IOException {
        var seen = new HashSet<String>();
        Optional<Reason> reason = Optional.empty();
        @Nullable String path = null;
        @Nullable String diff = null;
        StrictJson.requireObject(parser, name);
        while (parser.nextToken() != JsonToken.END_OBJECT) {
            var field = StrictJson.nextField(parser, seen);
            switch (field) {
                case FIELD_REASON -> reason = Reason.fromWireName(StrictJson.string(parser, field));
                case FIELD_PATH -> path = StrictJson.nullableString(parser, field).orElse(null);
                case FIELD_DIFF -> diff = StrictJson.nullableString(parser, field).orElse(null);
                default -> throw StrictJson.undeclared(field);
            }
        }
        StrictJson.requireFields(seen, name, FIELD_REASON, FIELD_PATH, FIELD_DIFF);
        try {
            return new Flag(reason.orElseThrow(() -> StrictJson.unreadable("not a reason of a flag")), path, diff);
        } catch (IllegalArgumentException e) {
            throw StrictJson.unreadable(e.getMessage(), e);
        }
    }
}
