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
import java.util.HashSet;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.ScopeEnd;

/**
 * The record {@value #FILE_NAME} of a project's release whose ends are not complete (PM-MIG-5): what the operator gave
 * the act, which the enrolment file has no member for and every end of a plan and an epic carries. It lies in the
 * project store from the write of {@code released_at} until the last plan, epic, entry and run of the project ended,
 * so a release that stopped in between goes on with the same reason.
 * <p>
 * It is no state of the lifecycle: whether a project is released is told by {@code released_at} of its enrolment alone.
 * A record whose instant is not the one of the enrolment belongs to a release that stopped before it was recorded, or
 * to one a new enrolment ended, and is discarded.
 *
 * @param releasedAt the release instant, the same as {@code released_at} of the enrolment
 * @param reason     the operator's reason
 * @param channel    the client of the act
 * @param deviceId   the paired device of a {@code web} act; {@code null} where there is none
 * @since 0.1
 */
@Builder
public record ReleaseRecord(Instant releasedAt, String reason, ScopeEnd.Channel channel, @Nullable String deviceId) {

    /** The name of the record in the project's store directory. */
    public static final String FILE_NAME = "release.json";

    /** The format version that is read and written. */
    public static final int FORMAT_VERSION = 1;

    private static final String RECORD = "project release";
    private static final String FIELD_RELEASED_AT = "released_at";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_CHANNEL = "channel";
    private static final String FIELD_DEVICE_ID = "device_id";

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
                default -> throw StrictJson.undeclared(field);
            }
        }
        StrictJson.requireFields(seen, RECORD, FIELD_RELEASED_AT, FIELD_REASON, FIELD_CHANNEL, FIELD_DEVICE_ID);
        return release.build();
    }

    private static ScopeEnd.Channel channel(String wireName) {
        return Arrays.stream(ScopeEnd.Channel.values()).filter(value -> value.wireName().equals(wireName)).findFirst()
                .orElseThrow(() -> StrictJson.unreadable("'%s' is no channel: %s".formatted(FIELD_CHANNEL, wireName),
                        null));
    }
}
