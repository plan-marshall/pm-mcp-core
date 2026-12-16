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

import static de.planmarshall.core.store.StrictJson.array;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.stringList;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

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

import de.planmarshall.core.store.EpicIntent.SourceClaim;

/**
 * Reads and writes the epic intent block {@code epic-intent} of the epic header (Store Schemas § Epic Header, Epic
 * intent; Model Work § Epic Intent).
 * <p>
 * The block is the schema file {@code de/planmarshall/core/store/epic-intent-v1.schema.json}, version 1 in that file's
 * name; it carries no {@code format_version} member. The reader checks every member strictly — each at most once, only
 * the declared members, every required member — and the record's bounds, and refuses whatever does not parse as
 * {@link StoreRefusal} naming the file. The writer writes the members in the order of the schema and always every
 * member, because the block has no nullable member.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicIntentCodec {

    /** The version of the block, the {@code -v1} of its schema file's name. */
    public static final int FORMAT_VERSION = 1;

    private static final String FIELD_DESTINATION = "destination";
    private static final String FIELD_DONE_WHEN = "done_when";
    private static final String FIELD_NON_GOALS = "non_goals";
    private static final String FIELD_NOT_YET_SPECIFIED = "not_yet_specified";
    private static final String FIELD_SOURCE_CLAIMS = "source_claims";
    private static final String FIELD_CLAIM = "claim";
    private static final String FIELD_LANDED_IN = "landed_in";
    private static final String FIELD_REASON = "reason";

    /** The members of the block, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_DESTINATION, FIELD_DONE_WHEN, FIELD_NON_GOALS,
            FIELD_NOT_YET_SPECIFIED, FIELD_SOURCE_CLAIMS);

    /** The members the block requires: every member. */
    public static final List<String> REQUIRED = MEMBERS;

    /** The members of one source claim, in the order of the schema. */
    public static final List<String> SOURCE_CLAIM_MEMBERS = List.of(FIELD_CLAIM, FIELD_LANDED_IN, FIELD_REASON);

    /**
     * @param intent the intent
     * @return the block, UTF-8 encoded
     */
    public static byte[] write(EpicIntent intent) {
        Objects.requireNonNull(intent, "intent");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            write(generator, intent);
        } catch (IOException e) {
            throw new UncheckedIOException("Epic intent cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * Writes the block as one JSON object, in the order of the schema.
     *
     * @param generator the generator the enclosing document writes to
     * @param intent    the intent
     * @throws IOException if the generator cannot write
     */
    public static void write(JsonGenerator generator, EpicIntent intent) throws IOException {
        Objects.requireNonNull(intent, "intent");
        generator.writeStartObject();
        generator.writeStringField(FIELD_DESTINATION, intent.destination());
        writeStrings(generator, FIELD_DONE_WHEN, intent.doneWhen());
        writeStrings(generator, FIELD_NON_GOALS, intent.nonGoals());
        writeStrings(generator, FIELD_NOT_YET_SPECIFIED, intent.notYetSpecified());
        generator.writeArrayFieldStart(FIELD_SOURCE_CLAIMS);
        for (var claim : intent.sourceClaims()) {
            generator.writeStartObject();
            generator.writeStringField(FIELD_CLAIM, claim.claim());
            generator.writeStringField(FIELD_LANDED_IN, claim.landedIn());
            if (claim.reason() == null) {
                generator.writeNullField(FIELD_REASON);
            } else {
                generator.writeStringField(FIELD_REASON, claim.reason());
            }
            generator.writeEndObject();
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }

    /**
     * Reads the block from a document of its own, as the schema file describes it.
     *
     * @param file     the file the document was read from, named by a refusal
     * @param document the block, UTF-8 encoded
     * @return the intent
     * @throws StoreRefusal if the document does not have the one shape of the block
     */
    public static EpicIntent read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        try (var parser = StrictJson.factory().createParser(document)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw unreadable("the epic intent is not a JSON object");
            }
            var intent = read(parser);
            if (parser.nextToken() != null) {
                throw unreadable("content after the epic intent");
            }
            return intent;
        } catch (StrictJson.Malformed e) {
            throw StoreRefusal.unreadable(file, FORMAT_VERSION, String.valueOf(e.getMessage()), e.getCause());
        } catch (IllegalArgumentException | IOException e) {
            throw StoreRefusal.unreadable(file, FORMAT_VERSION, String.valueOf(e.getMessage()), e);
        }
    }

    /**
     * Reads the block from the parser, positioned on its start object.
     *
     * @param parser the parser, positioned on the start object of the block
     * @return the intent
     * @throws IOException if the document does not parse as JSON
     * @throws StrictJson.Malformed if the block does not have its one shape
     */
    public static EpicIntent read(JsonParser parser) throws IOException {
        requireObject(parser, "epic intent");
        String destination = null;
        List<String> doneWhen = List.of();
        List<String> nonGoals = List.of();
        List<String> notYetSpecified = List.of();
        List<SourceClaim> sourceClaims = List.of();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_DESTINATION -> destination = string(parser, field);
                case FIELD_DONE_WHEN -> doneWhen = stringList(parser, field);
                case FIELD_NON_GOALS -> nonGoals = stringList(parser, field);
                case FIELD_NOT_YET_SPECIFIED -> notYetSpecified = stringList(parser, field);
                case FIELD_SOURCE_CLAIMS -> sourceClaims = array(parser, field, EpicIntentCodec::readSourceClaim);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "epic intent", MEMBERS.toArray(String[]::new));
        try {
            return new EpicIntent(destination, doneWhen, nonGoals, notYetSpecified, sourceClaims);
        } catch (IllegalArgumentException e) {
            throw unreadable(String.valueOf(e.getMessage()), e);
        }
    }

    private static SourceClaim readSourceClaim(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String claim = null;
        @Nullable String landedIn = null;
        @Nullable String reason = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_CLAIM -> claim = string(parser, field);
                case FIELD_LANDED_IN -> landedIn = string(parser, field);
                case FIELD_REASON -> reason = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, SOURCE_CLAIM_MEMBERS.toArray(String[]::new));
        try {
            return new SourceClaim(claim, landedIn, reason);
        } catch (IllegalArgumentException e) {
            throw unreadable(String.valueOf(e.getMessage()), e);
        }
    }

    private static void writeStrings(JsonGenerator generator, String field, List<String> values) throws IOException {
        generator.writeArrayFieldStart(field);
        for (var value : values) {
            generator.writeString(value);
        }
        generator.writeEndArray();
    }
}
