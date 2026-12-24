/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.queue;

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;
import static de.planmarshall.core.store.StrictJson.array;
import static de.planmarshall.core.store.StrictJson.instant;
import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;
import static de.planmarshall.core.store.StrictJson.writeInstant;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.DeliveredAnswerRecord.Item;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StrictJson;

/**
 * The strict codec of the delivered-answer record ({@code queue/<queue_task_id>.answer.json}).
 * <p>
 * The reader accepts {@code format_version} 1 only, every declared member at most once and each with its one JSON
 * type, refuses an unknown member and an absent required member, and gives the same {@link StoreRefusal} for an
 * unreadable file as every other store codec. The writer writes the members in the order of the schema. The member
 * {@code bound_to} is the one optional member: it is written only for a bound record, and a record without it, as
 * every record written before the member existed, is read as unbound.
 *
 * @since 0.1
 */
@UtilityClass
public class DeliveredAnswerCodec {

    private static final String RECORD = "delivered-answer record";

    private static final String FIELD_QUEUE_TASK_ID = "queue_task_id";
    private static final String FIELD_QUESTION_ID = "question_id";
    private static final String FIELD_GENERATION_ID = "generation_id";
    private static final String FIELD_DELIVERED_AT = "delivered_at";
    private static final String FIELD_ANSWERS = "answers";
    private static final String FIELD_BOUND_TO = "bound_to";
    private static final String FIELD_PLAN_TASK_ID = "plan_task_id";
    private static final String FIELD_QUESTION_TEXT = "question_text";
    private static final String FIELD_BRANCH_KEY = "branch_key";
    private static final String FIELD_LABEL = "label";
    private static final String FIELD_TEXT = "text";
    private static final String FIELD_KIND = "kind";

    /**
     * @param deliveredAnswer the delivered-answer record
     * @return the record as one JSON object, UTF-8 encoded
     */
    public static byte[] write(DeliveredAnswerRecord deliveredAnswer) {
        Objects.requireNonNull(deliveredAnswer, "deliveredAnswer");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, DeliveredAnswerRecord.FORMAT_VERSION);
            generator.writeStringField(FIELD_QUEUE_TASK_ID, deliveredAnswer.queueTaskId());
            generator.writeStringField(FIELD_QUESTION_ID, deliveredAnswer.questionId());
            if (deliveredAnswer.generationId() == null) {
                generator.writeNullField(FIELD_GENERATION_ID);
            } else {
                generator.writeStringField(FIELD_GENERATION_ID, deliveredAnswer.generationId());
            }
            writeInstant(generator, FIELD_DELIVERED_AT, deliveredAnswer.deliveredAt());
            generator.writeArrayFieldStart(FIELD_ANSWERS);
            for (var item : deliveredAnswer.answers()) {
                generator.writeStartObject();
                generator.writeStringField(FIELD_QUESTION_ID, item.questionId());
                if (item.planTaskId() == null) {
                    generator.writeNullField(FIELD_PLAN_TASK_ID);
                } else {
                    generator.writeStringField(FIELD_PLAN_TASK_ID, item.planTaskId());
                }
                generator.writeStringField(FIELD_QUESTION_TEXT, item.questionText());
                generator.writeStringField(FIELD_BRANCH_KEY, item.branchKey());
                generator.writeStringField(FIELD_LABEL, item.label());
                if (item.text() == null) {
                    generator.writeNullField(FIELD_TEXT);
                } else {
                    generator.writeStringField(FIELD_TEXT, item.text());
                }
                generator.writeStringField(FIELD_KIND, item.kind().wireName());
                generator.writeEndObject();
            }
            generator.writeEndArray();
            if (deliveredAnswer.boundTo() != null) {
                generator.writeStringField(FIELD_BOUND_TO, deliveredAnswer.boundTo());
            }
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Delivered-answer record cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the record was read from, named by a refusal
     * @param document the record, UTF-8 encoded
     * @return the record
     * @throws StoreRefusal if the record declares another format version or does not have the one shape
     */
    public static DeliveredAnswerRecord read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, DeliveredAnswerRecord.FORMAT_VERSION, DeliveredAnswerCodec::readObject);
    }

    private static DeliveredAnswerRecord readObject(JsonParser parser) throws IOException {
        requireObject(parser, RECORD);
        var builder = DeliveredAnswerRecord.builder();
        var seen = new HashSet<String>();
        @Nullable List<Item> answers = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> integer(parser, field);
                case FIELD_QUEUE_TASK_ID -> builder.queueTaskId(string(parser, field));
                case FIELD_QUESTION_ID -> builder.questionId(string(parser, field));
                case FIELD_GENERATION_ID -> builder.generationId(nullableString(parser, field).orElse(null));
                case FIELD_DELIVERED_AT -> builder.deliveredAt(instant(parser, field));
                case FIELD_ANSWERS -> answers = array(parser, field, DeliveredAnswerCodec::readItem);
                case FIELD_BOUND_TO -> builder.boundTo(string(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, RECORD, FIELD_FORMAT_VERSION, FIELD_QUEUE_TASK_ID, FIELD_QUESTION_ID,
                FIELD_GENERATION_ID, FIELD_DELIVERED_AT, FIELD_ANSWERS);
        builder.answers(answers);
        try {
            return builder.build();
        } catch (IllegalArgumentException e) {
            throw unreadable("%s: %s".formatted(RECORD, e.getMessage()), e);
        }
    }

    private static Item readItem(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var builder = Item.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_QUESTION_ID -> builder.questionId(string(parser, field));
                case FIELD_PLAN_TASK_ID -> builder.planTaskId(nullableString(parser, field).orElse(null));
                case FIELD_QUESTION_TEXT -> builder.questionText(string(parser, field));
                case FIELD_BRANCH_KEY -> builder.branchKey(string(parser, field));
                case FIELD_LABEL -> builder.label(string(parser, field));
                case FIELD_TEXT -> builder.text(nullableString(parser, field).orElse(null));
                case FIELD_KIND -> builder.kind(
                        enumValue(string(parser, field),
                                text -> QuestionRecord.fromWireName(QuestionRecord.AnswerKind.class, text), field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_QUESTION_ID, FIELD_PLAN_TASK_ID, FIELD_QUESTION_TEXT, FIELD_BRANCH_KEY,
                FIELD_LABEL, FIELD_TEXT, FIELD_KIND);
        try {
            return builder.build();
        } catch (IllegalArgumentException e) {
            throw unreadable("%s: %s".formatted(name, e.getMessage()), e);
        }
    }

    private static <T> T enumValue(String text, Function<String, Optional<T>> of, String field) {
        return of.apply(text).orElseThrow(() -> unreadable("'%s' has the undeclared value '%s'".formatted(field, text)));
    }
}
