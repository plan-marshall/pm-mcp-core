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

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.ScopeEnd;

/**
 * The record {@value #FILE_NAME} of a project's release whose ends are not complete (PM-MIG-5): what the operator gave
 * the act, which the enrolment file has no member for and every end of a plan and an epic carries, and what the release
 * is ending. It lies in the
 * project store from the write of {@code released_at} until the last plan, epic, entry and run of the project ended,
 * so a release that stopped in between goes on with the same reason. An item is named in {@link #ending()} before its end
 * begins, because one that has ended is no live work any more, and a stop behind that end can have cut off what follows
 * it: the withdrawal of its tasks, its lessons, its report. It is dropped once all of that is done.
 * <p>
 * It is no state of the lifecycle: whether a project is released is told by {@code released_at} of its enrolment alone.
 * A record whose instant is not the one of the enrolment belongs to a release that stopped before it was recorded, or
 * to one a new enrolment ended. It ends nothing that lives, and is discarded once what follows the end of the named
 * plans and epics that live no more is made up.
 *
 * @param releasedAt the release instant, the same as {@code released_at} of the enrolment
 * @param reason     the operator's reason
 * @param channel    the client of the act
 * @param deviceId   the paired device of a {@code web} act; {@code null} where there is none
 * @param ending     what the release has begun to end and not ended, in that order; a resume asks for each
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ReleaseRecord(Instant releasedAt, String reason, ScopeEnd.Channel channel, @Nullable String deviceId,
List<Ending> ending) {

    /** The name of the record in the project's store directory. */
    public static final String FILE_NAME = "release.json";

    /** The format version that is read and written. */
    public static final int FORMAT_VERSION = 1;

    private static final String RECORD = "project release";
    private static final String FIELD_RELEASED_AT = "released_at";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_CHANNEL = "channel";
    private static final String FIELD_DEVICE_ID = "device_id";
    private static final String FIELD_ENDING = "ending";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_ID = "id";

    /**
     * Something of the project the release ends.
     *
     * @param kind what it is
     * @param id   its id
     * @since 0.1
     */
    public record Ending(Kind kind, String id) {

        /** @throws NullPointerException if a component is {@code null} */
        public Ending {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
        }
    }

    /**
     * What a release ends, in the order it ends them.
     *
     * @since 0.1
     */
    public enum Kind {
        /** A plan that has not ended. */
        PLAN("plan"),
        /** An epic that has not ended. */
        EPIC("epic"),
        /** A pending entry. */
        ENTRY("entry");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the kind in the record */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the reason is blank, or the device id is given on another channel than
     *                                  {@code web} or is none
     */
    public ReleaseRecord {
        Objects.requireNonNull(releasedAt, "releasedAt");
        Objects.requireNonNull(reason, FIELD_REASON);
        Objects.requireNonNull(channel, FIELD_CHANNEL);
        if (reason.isBlank()) {
            throw new IllegalArgumentException("The release of a project needs a reason");
        }
        PlanPauseRecord.requireSource(channel.wireName(), deviceId);
        ending = List.copyOf(Objects.requireNonNull(ending, FIELD_ENDING));
    }

    byte[] write() {
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(StrictJson.FIELD_FORMAT_VERSION, FORMAT_VERSION);
            StrictJson.writeInstant(generator, FIELD_RELEASED_AT, releasedAt);
            generator.writeStringField(FIELD_REASON, reason);
            generator.writeStringField(FIELD_CHANNEL, channel.wireName());
            generator.writeStringField(FIELD_DEVICE_ID, deviceId);
            generator.writeArrayFieldStart(FIELD_ENDING);
            for (var item : ending) {
                generator.writeStartObject();
                generator.writeStringField(FIELD_KIND, item.kind().wireName());
                generator.writeStringField(FIELD_ID, item.id());
                generator.writeEndObject();
            }
            generator.writeEndArray();
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The release record cannot be written to memory", e);
        }
        return out.toByteArray();
    }

    static ReleaseRecord read(Path file, byte[] document) {
        return StrictJson.read(file, document, FORMAT_VERSION, parser -> {
            try {
                return readObject(parser);
            } catch (IllegalArgumentException e) {
                throw StrictJson.unreadable("%s: %s".formatted(RECORD, e.getMessage()), e);
            }
        });
    }

    private static ReleaseRecord readObject(JsonParser parser) throws IOException {
        StrictJson.requireObject(parser, RECORD);
        var release = builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = StrictJson.nextField(parser, seen);
            switch (field) {
                case StrictJson.FIELD_FORMAT_VERSION -> StrictJson.integer(parser, field);
                case FIELD_RELEASED_AT -> release.releasedAt(StrictJson.instant(parser, field));
                case FIELD_REASON -> release.reason(StrictJson.string(parser, field));
                case FIELD_CHANNEL -> release.channel(channel(StrictJson.string(parser, field)));
                case FIELD_DEVICE_ID -> release.deviceId(StrictJson.nullableString(parser, field).orElse(null));
                case FIELD_ENDING -> release.ending(
                        StrictJson.array(parser, field, (item, _) -> ending(item)));
                default -> throw StrictJson.undeclared(field);
            }
        }
        StrictJson.requireFields(seen, RECORD, FIELD_RELEASED_AT, FIELD_REASON, FIELD_CHANNEL, FIELD_DEVICE_ID,
                FIELD_ENDING);
        return release.build();
    }

    private static Ending ending(JsonParser parser) throws IOException {
        StrictJson.requireObject(parser, FIELD_ENDING);
        var seen = new HashSet<String>();
        var values = new HashMap<String, String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = StrictJson.nextField(parser, seen);
            if (!FIELD_KIND.equals(field) && !FIELD_ID.equals(field)) {
                throw StrictJson.undeclared(field);
            }
            values.put(field, StrictJson.string(parser, field));
        }
        StrictJson.requireFields(seen, FIELD_ENDING, FIELD_KIND, FIELD_ID);
        return new Ending(kind(Objects.requireNonNull(values.get(FIELD_KIND), FIELD_KIND)),
                Objects.requireNonNull(values.get(FIELD_ID), FIELD_ID));
    }

    private static Kind kind(String wireName) {
        return Arrays.stream(Kind.values()).filter(value -> value.wireName().equals(wireName)).findFirst()
                .orElseThrow(() -> StrictJson.unreadable("'%s' is no kind: %s".formatted(FIELD_KIND, wireName), null));
    }

    private static ScopeEnd.Channel channel(String wireName) {
        return Arrays.stream(ScopeEnd.Channel.values()).filter(value -> value.wireName().equals(wireName)).findFirst()
                .orElseThrow(() -> StrictJson.unreadable("'%s' is no channel: %s".formatted(FIELD_CHANNEL, wireName),
                        null));
    }
}
