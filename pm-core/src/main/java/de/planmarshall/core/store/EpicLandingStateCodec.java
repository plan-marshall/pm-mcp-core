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
import static de.planmarshall.core.store.StrictJson.instant;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;
import static de.planmarshall.core.store.StrictJson.writeInstant;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicLandingState.OpenPullRequest;

/**
 * Reads and writes the epic landing state {@code epic-landing-state.json} (Model Work § Epic Landing, item 8).
 * <p>
 * The reader checks the format version first through {@link StrictJson#read} and then reads the record strictly:
 * the members {@code format_version}, {@code head}, {@code outcome}, {@code cause}, {@code open_pull_request},
 * {@code retried} and {@code updated_at}, each once, only the declared members and every required member. The
 * schema file {@code de/planmarshall/core/store/epic-landing-state.schema.json} is pinned to this codec by
 * {@code EpicLandingStateSchemaParityTest} and is never consulted at run time.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicLandingStateCodec {

    private static final String FIELD_HEAD = "head";
    private static final String FIELD_OUTCOME = "outcome";
    private static final String FIELD_CAUSE = "cause";
    private static final String FIELD_OPEN_PULL_REQUEST = "open_pull_request";
    private static final String FIELD_RETRIED = "retried";
    private static final String FIELD_UPDATED_AT = "updated_at";
    private static final String FIELD_NUMBER = "number";
    private static final String FIELD_BRANCH = "branch";

    /** The members of the record, in the order of the schema file. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_HEAD, FIELD_OUTCOME, FIELD_CAUSE,
            FIELD_OPEN_PULL_REQUEST, FIELD_RETRIED, FIELD_UPDATED_AT);

    /** The members the record requires: every one of them. */
    public static final List<String> REQUIRED = MEMBERS;

    /**
     * @param state the landing state
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(EpicLandingState state) {
        Objects.requireNonNull(state, "state");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, EpicLandingState.FORMAT_VERSION);
            generator.writeStringField(FIELD_HEAD, state.head());
            generator.writeStringField(FIELD_OUTCOME, state.outcome().wireName());
            writeNullable(generator, FIELD_CAUSE, state.cause());
            writeOpenPullRequest(generator, state.openPullRequest());
            generator.writeBooleanField(FIELD_RETRIED, state.retried());
            writeInstant(generator, FIELD_UPDATED_AT, state.updatedAt());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The epic landing state cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document an epic landing state, UTF-8 encoded
     * @return the state
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of an epic
     *                      landing state
     */
    public static EpicLandingState read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, EpicLandingState.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(String.valueOf(e.getMessage()), e);
            }
        });
    }

    private static EpicLandingState readDocument(JsonParser parser) throws IOException {
        var builder = EpicLandingState.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> builder.formatVersion(EpicLandingState.FORMAT_VERSION);
                case FIELD_HEAD -> builder.head(string(parser, field));
                case FIELD_OUTCOME -> builder.outcome(outcome(string(parser, field)));
                case FIELD_CAUSE -> builder.cause(nullableString(parser, field).orElse(null));
                case FIELD_OPEN_PULL_REQUEST -> builder.openPullRequest(
                        parser.currentToken() == JsonToken.VALUE_NULL ? null : readOpenPullRequest(parser, field));
                case FIELD_RETRIED -> builder.retried(bool(parser, field));
                case FIELD_UPDATED_AT -> builder.updatedAt(instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "epic landing state", REQUIRED.toArray(String[]::new));
        return builder.build();
    }

    private static EpicLandingState.OpenPullRequest readOpenPullRequest(JsonParser parser, String name)
            throws IOException {
        requireObject(parser, name);
        var seen = new HashSet<String>();
        var number = 0L;
        String head = null;
        String branch = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_NUMBER -> number = StrictJson.integer(parser, field);
                case FIELD_HEAD -> head = string(parser, field);
                case FIELD_BRANCH -> branch = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_NUMBER, FIELD_HEAD, FIELD_BRANCH);
        if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
            throw unreadable("'%s' lies outside the integer range: %d".formatted(FIELD_NUMBER, number));
        }
        return new EpicLandingState.OpenPullRequest((int) number, head, branch);
    }

    private static EpicLandingState.Outcome outcome(String wireName) {
        for (var outcome : EpicLandingState.Outcome.values()) {
            if (outcome.wireName().equals(wireName)) {
                return outcome;
            }
        }
        throw unreadable("'%s' is not an outcome: %s".formatted(FIELD_OUTCOME, wireName));
    }

    private static void writeOpenPullRequest(JsonGenerator generator,
            @Nullable OpenPullRequest openPullRequest) throws IOException {
        if (openPullRequest == null) {
            generator.writeNullField(FIELD_OPEN_PULL_REQUEST);
            return;
        }
        generator.writeObjectFieldStart(FIELD_OPEN_PULL_REQUEST);
        generator.writeNumberField(FIELD_NUMBER, openPullRequest.number());
        generator.writeStringField(FIELD_HEAD, openPullRequest.head());
        generator.writeStringField(FIELD_BRANCH, openPullRequest.branch());
        generator.writeEndObject();
    }

    private static void writeNullable(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }
}
