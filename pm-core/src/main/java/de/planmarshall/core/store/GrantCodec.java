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
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.GrantRecord.Access;
import de.planmarshall.core.store.GrantRecord.OrgTarget;
import de.planmarshall.core.store.GrantRecord.ProjectTarget;
import de.planmarshall.core.store.GrantRecord.RepoTarget;
import de.planmarshall.core.store.GrantRecord.Target;
import de.planmarshall.core.store.WaiverRecord.Channel;
import de.planmarshall.core.store.WaiverRecord.Operator;

/**
 * Reads and writes one line of an access grant store (PM-IMPL-2): a {@link GrantRecord} as the JSON object of one line
 * of {@code grants.jsonl}, in the shape of {@code grant-record.schema.json}.
 * <p>
 * The reader accepts exactly one shape through {@link StrictJson}: the {@code format_version} first, then every field
 * at most once, only the declared fields, every required field, one JSON type per field, and the value rules of the
 * record. A line names exactly one target: a line with two of {@code project_id}, {@code org} and {@code repo}, with
 * none of them, with a {@code host} beside anything but a {@code repo}, or with another access than {@code read} on
 * an organisation or a repository is refused. Whatever does not parse is a {@link StoreRefusal} naming the file; a
 * reader of the store adds the line ({@link GrantLog}).
 * <p>
 * The writer writes every field in the order of the schema and leaves out a member the record does not hold, so the
 * same record always gives the same bytes.
 *
 * @since 0.1
 */
@UtilityClass
public class GrantCodec {

    private static final String RECORD = "grant record";
    private static final String OPERATOR = "operator";

    private static final String FIELD_PROJECT_ID = "project_id";
    private static final String FIELD_ORG = "org";
    private static final String FIELD_REPO = "repo";
    private static final String FIELD_HOST = "host";
    private static final String FIELD_ACCESS = "access";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_AT = "at";
    private static final String FIELD_CHANNEL = "channel";
    private static final String FIELD_DEVICE_ID = "device_id";
    private static final String FIELD_OS_PRINCIPAL = "os_principal";

    /**
     * @param grant a grant record
     * @return the record as one JSON object, UTF-8 encoded, without a newline
     */
    public static byte[] write(GrantRecord grant) {
        Objects.requireNonNull(grant, "grant");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            write(generator, grant);
        } catch (IOException e) {
            throw new UncheckedIOException("Grant record cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the record was read from, named by a refusal
     * @param document one record, UTF-8 encoded
     * @return the record
     * @throws StoreRefusal if the record declares another format version or does not have the one shape of a grant
     *                      record
     */
    public static GrantRecord read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, GrantRecord.FORMAT_VERSION, GrantCodec::readObject);
    }

    private static void writeIfPresent(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value != null) {
            generator.writeStringField(field, value);
        }
    }

    private static void write(JsonGenerator generator, GrantRecord grant) throws IOException {
        generator.writeStartObject();
        generator.writeNumberField(FIELD_FORMAT_VERSION, GrantRecord.FORMAT_VERSION);
        switch (grant.target()) {
            case ProjectTarget(var projectId) -> generator.writeStringField(FIELD_PROJECT_ID, projectId);
            case OrgTarget(var org) -> generator.writeStringField(FIELD_ORG, org);
            case RepoTarget(var repo, var host) -> {
                generator.writeStringField(FIELD_REPO, repo);
                writeIfPresent(generator, FIELD_HOST, host);
            }
        }
        generator.writeStringField(FIELD_ACCESS, grant.access().wireName());
        generator.writeStringField(FIELD_REASON, grant.reason());
        generator.writeObjectFieldStart(OPERATOR);
        generator.writeStringField(FIELD_CHANNEL, grant.operator().channel().wireName());
        writeIfPresent(generator, FIELD_DEVICE_ID, grant.operator().deviceId());
        generator.writeStringField(FIELD_OS_PRINCIPAL, grant.operator().osPrincipal());
        generator.writeEndObject();
        writeInstant(generator, FIELD_AT, grant.at());
        generator.writeEndObject();
    }

    /** The target members of a line as they were read, before the one target is decided. */
    private static final class TargetMembers {
        @Nullable
        private String projectId;
        @Nullable
        private String org;
        @Nullable
        private String repo;
        @Nullable
        private String host;

        Target target() {
            var named = (projectId == null ? 0 : 1) + (org == null ? 0 : 1) + (repo == null ? 0 : 1);
            if (named != 1) {
                throw unreadable("%s names exactly one of '%s', '%s' and '%s', not %d".formatted(RECORD,
                        FIELD_PROJECT_ID, FIELD_ORG, FIELD_REPO, named));
            }
            var repository = repo;
            if (repository != null) {
                return new RepoTarget(repository, host);
            }
            if (host != null) {
                throw unreadable("%s: '%s' belongs to a '%s' alone".formatted(RECORD, FIELD_HOST, FIELD_REPO));
            }
            var project = projectId;
            return project != null ? new ProjectTarget(project) : new OrgTarget(Objects.requireNonNull(org, FIELD_ORG));
        }
    }

    private static GrantRecord readObject(JsonParser parser) throws IOException {
        requireObject(parser, RECORD);
        var grant = GrantRecord.builder();
        var members = new TargetMembers();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> integer(parser, field);
                case FIELD_PROJECT_ID -> members.projectId = string(parser, field);
                case FIELD_ORG -> members.org = string(parser, field);
                case FIELD_REPO -> members.repo = string(parser, field);
                case FIELD_HOST -> members.host = string(parser, field);
                case FIELD_ACCESS -> grant.access(
                        WaiverRecordCodec.enumValue(string(parser, field), Access::fromWireName, field));
                case FIELD_REASON -> grant.reason(string(parser, field));
                case OPERATOR -> grant.operator(readOperator(parser));
                case FIELD_AT -> grant.at(instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, RECORD, FIELD_FORMAT_VERSION, FIELD_ACCESS, FIELD_REASON, OPERATOR, FIELD_AT);
        try {
            return grant.target(members.target()).build();
        } catch (IllegalArgumentException e) {
            throw unreadable("%s: %s".formatted(RECORD, e.getMessage()), e);
        }
    }

    private static Operator readOperator(JsonParser parser) throws IOException {
        requireObject(parser, OPERATOR);
        @Nullable Channel channel = null;
        @Nullable String deviceId = null;
        @Nullable String osPrincipal = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_CHANNEL -> channel = WaiverRecordCodec.enumValue(string(parser, field),
                        Channel::fromWireName, field);
                case FIELD_DEVICE_ID -> deviceId = nullableString(parser, field).orElse(null);
                case FIELD_OS_PRINCIPAL -> osPrincipal = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, OPERATOR, FIELD_CHANNEL, FIELD_OS_PRINCIPAL);
        try {
            return new Operator(channel, deviceId, osPrincipal);
        } catch (IllegalArgumentException e) {
            throw unreadable("%s: %s".formatted(OPERATOR, e.getMessage()), e);
        }
    }
}
