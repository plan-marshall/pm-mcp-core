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
import static de.planmarshall.core.store.StrictJson.array;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.stringList;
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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.OriginKind;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;

/**
 * Reads and writes one {@link EpicRegisterItem} of an epic's findings and watches registers {@code register.jsonl} (Store
 * Schemas § Findings and Watches Registers).
 * <p>
 * The reader follows {@link EpicHeaderCodec}: it checks the {@code format_version} first through
 * {@link StrictJson#read}, then reads every member strictly — each at most once, only the declared members, every
 * required member, one JSON type per member, and the bounds and the cross-member rules of {@link EpicRegisterItem}.
 * Whatever does not parse is a {@link StoreRefusal} naming the file and the member. The writer writes every required
 * member in the order of the schema — {@code trigger} and {@code promoted_to} as a JSON {@code null} while unset — and
 * omits the optional {@code drop_reason} while it is unset, so a document reads back byte for byte.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicRegisterItemCodec {

    private static final String FIELD_ITEM_ID = "item_id";
    private static final String FIELD_REGISTER = "register";
    private static final String FIELD_STATEMENT = "statement";
    private static final String FIELD_RULES = "rules";
    private static final String FIELD_ORIGIN = "origin";
    private static final String FIELD_STATE = "state";
    private static final String FIELD_DROP_REASON = "drop_reason";
    private static final String FIELD_TRIGGER = "trigger";
    private static final String FIELD_PROMOTED_TO = "promoted_to";
    private static final String FIELD_DISPOSITION_ORIGIN = "disposition_origin";
    private static final String FIELD_OPENED_AT = "opened_at";
    private static final String FIELD_UPDATED_AT = "updated_at";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_REF = "ref";
    private static final String FIELD_PLAN_ID = "plan_id";
    private static final String FIELD_PATHS = "paths";

    /** The refusal of an enumeration value the file does not declare; the member and the value are its two holes. */
    private static final String UNDECLARED_VALUE = "'%s' has the undeclared value '%s'";

    /** The members of a register item, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_ITEM_ID, FIELD_REGISTER,
            FIELD_STATEMENT, FIELD_RULES, FIELD_ORIGIN, FIELD_STATE, FIELD_DROP_REASON, FIELD_TRIGGER,
            FIELD_PROMOTED_TO, FIELD_DISPOSITION_ORIGIN, FIELD_OPENED_AT, FIELD_UPDATED_AT);

    /** The members of {@code disposition_origin}; all are required. */
    public static final List<String> DISPOSITION_ORIGIN_MEMBERS = ChatOriginJson.MEMBERS;

    /**
     * The members a register item requires: every member but the optional {@code drop_reason} and
     * {@code disposition_origin}.
     */
    public static final List<String> REQUIRED = List.of(FIELD_FORMAT_VERSION, FIELD_ITEM_ID, FIELD_REGISTER,
            FIELD_STATEMENT, FIELD_RULES, FIELD_ORIGIN, FIELD_STATE, FIELD_TRIGGER, FIELD_PROMOTED_TO, FIELD_OPENED_AT,
            FIELD_UPDATED_AT);

    /** The members of an origin, in the order of the schema. */
    public static final List<String> ORIGIN_MEMBERS = List.of(FIELD_KIND, FIELD_REF);

    /** The prefix of a record's {@link #version(EpicRegisterItem) version}. */
    public static final String VERSION_PREFIX = "sha256:";

    /**
     * The version of a register record: the SHA-256 of its written document. Two records have the same version
     * exactly when every member is the same, so an edit in the very instant of the record's last write has another
     * one.
     *
     * @param item the item
     * @return the version, {@code sha256:} and 64 lowercase hex digits
     */
    public static String version(EpicRegisterItem item) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(write(item));
            return VERSION_PREFIX + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is a required algorithm of the platform", e);
        }
    }

    /**
     * @param item the item
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(EpicRegisterItem item) {
        Objects.requireNonNull(item, "item");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, EpicRegisterItem.FORMAT_VERSION);
            generator.writeStringField(FIELD_ITEM_ID, item.itemId());
            generator.writeStringField(FIELD_REGISTER, item.register().wireName());
            generator.writeStringField(FIELD_STATEMENT, item.statement());
            generator.writeArrayFieldStart(FIELD_RULES);
            for (var rule : item.rules()) {
                generator.writeString(rule);
            }
            generator.writeEndArray();
            writeOrigin(generator, item.origin());
            generator.writeStringField(FIELD_STATE, item.state().wireName());
            if (item.dropReason() != null) {
                generator.writeStringField(FIELD_DROP_REASON, item.dropReason());
            }
            writeTrigger(generator, item.trigger());
            writeNullable(generator, FIELD_PROMOTED_TO, item.promotedTo());
            if (item.dispositionOrigin() != null) {
                ChatOriginJson.write(generator, FIELD_DISPOSITION_ORIGIN, item.dispositionOrigin());
            }
            writeInstant(generator, FIELD_OPENED_AT, item.openedAt());
            writeInstant(generator, FIELD_UPDATED_AT, item.updatedAt());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("A register item cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document a register item, UTF-8 encoded
     * @return the item
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of a register
     *                      item
     */
    public static EpicRegisterItem read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, EpicRegisterItem.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(String.valueOf(e.getMessage()), e);
            }
        });
    }

    private static void writeOrigin(JsonGenerator generator, Origin origin) throws IOException {
        generator.writeObjectFieldStart(FIELD_ORIGIN);
        generator.writeStringField(FIELD_KIND, origin.kind().wireName());
        writeNullable(generator, FIELD_REF, origin.ref());
        generator.writeEndObject();
    }

    private static void writeTrigger(JsonGenerator generator, @Nullable Trigger trigger) throws IOException {
        if (trigger == null) {
            generator.writeNullField(FIELD_TRIGGER);
            return;
        }
        generator.writeObjectFieldStart(FIELD_TRIGGER);
        generator.writeStringField(FIELD_KIND, trigger.kind().wireName());
        if (trigger.planId() != null) {
            generator.writeStringField(FIELD_PLAN_ID, trigger.planId());
        }
        if (!trigger.paths().isEmpty()) {
            generator.writeArrayFieldStart(FIELD_PATHS);
            for (var path : trigger.paths()) {
                generator.writeString(path);
            }
            generator.writeEndArray();
        }
        generator.writeEndObject();
    }

    private static void writeNullable(JsonGenerator generator, String field, @Nullable String value) throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }

    private static EpicRegisterItem readDocument(JsonParser parser) throws IOException {
        var item = EpicRegisterItem.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> item.formatVersion(EpicRegisterItem.FORMAT_VERSION);
                case FIELD_ITEM_ID -> item.itemId(string(parser, field));
                case FIELD_REGISTER -> item.register(declared(Register.of(string(parser, field)), field,
                        parser.getText()));
                case FIELD_STATEMENT -> item.statement(string(parser, field));
                case FIELD_RULES -> item.rules(stringList(parser, field));
                case FIELD_ORIGIN -> item.origin(readOrigin(parser, field));
                case FIELD_STATE -> item.state(declared(State.of(string(parser, field)), field, parser.getText()));
                case FIELD_DROP_REASON -> item.dropReason(string(parser, field));
                case FIELD_TRIGGER -> item.trigger(isNull(parser) ? null : readTrigger(parser, field));
                case FIELD_PROMOTED_TO -> item.promotedTo(nullableString(parser, field).orElse(null));
                case FIELD_DISPOSITION_ORIGIN -> item.dispositionOrigin(ChatOriginJson.read(parser, field));
                case FIELD_OPENED_AT -> item.openedAt(StrictJson.instant(parser, field));
                case FIELD_UPDATED_AT -> item.updatedAt(StrictJson.instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "register item", REQUIRED.toArray(String[]::new));
        return item.build();
    }

    private static Origin readOrigin(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        OriginKind kind = null;
        String ref = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_KIND -> kind = declared(OriginKind.of(string(parser, field)), field, parser.getText());
                case FIELD_REF -> ref = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, ORIGIN_MEMBERS.toArray(String[]::new));
        return new Origin(kind, ref);
    }

    private static Trigger readTrigger(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        TriggerKind kind = null;
        String planId = null;
        List<String> paths = List.of();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_KIND -> kind = declared(TriggerKind.of(string(parser, field)), field, parser.getText());
                case FIELD_PLAN_ID -> planId = nullableString(parser, field).orElse(null);
                case FIELD_PATHS -> paths = array(parser, field, StrictJson::string);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_KIND);
        return new Trigger(kind, planId, paths);
    }

    private static boolean isNull(JsonParser parser) {
        return parser.currentToken() == JsonToken.VALUE_NULL;
    }

    private static <E> E declared(Optional<E> value, String field, String wireName) {
        return value.orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(field, wireName)));
    }
}
