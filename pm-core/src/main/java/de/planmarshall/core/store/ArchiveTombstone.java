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
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The tombstone {@code deleted.json} the cleanup leaves in the archived directory of a plan ({@code archive/<plan_id>/})
 * or an epics' machine store ({@code epics/<epic_id>/}) (Timeouts &amp; Budgets § One Cleanup; Filesystem Layout § Plan
 * &amp; Epic Archives): the deleted plan's or epic's identity, title, outcome or terminal reason, when it ended, when the
 * cleanup deleted it and the cleanup job. A tombstone keeps the id taken, is the marker by which ended work leaves the
 * plan or epic out, and gives a report's detail the date of the deletion.
 * <p>
 * A row names exactly one of {@code plan_id} and {@code epic_id}: a plan's tombstone carries the plan's outcome and no
 * terminal reason, an epic's tombstone the epic's terminal reason and no outcome; a document with both or neither, or
 * with the other kind's member, is refused naming the members.
 *
 * @param formatVersion  the format version of the document; 1
 * @param planId         the deleted plan; {@code null} for an epic's tombstone
 * @param epicId         the deleted epic; {@code null} for a plan's tombstone
 * @param title          the title shown to the operator; {@code null} where the item had none
 * @param outcome        the plan outcome; {@code null} for an epic's tombstone
 * @param terminalReason the epic's terminal reason; {@code null} for a plan's tombstone
 * @param endedAt        when the item ended
 * @param deletedAt      when the cleanup deleted the item
 * @param jobId          the cleanup job that deleted the item, {@code cln-} and at least four digits
 * @since 0.1
 */
@Builder
public record ArchiveTombstone(int formatVersion, @Nullable String planId, @Nullable String epicId,
@Nullable String title, @Nullable String outcome, @Nullable String terminalReason, Instant endedAt, Instant deletedAt,
String jobId) {

    /** The one format version of the tombstone document. */
    public static final int FORMAT_VERSION = 1;

    private static final Pattern IDENTIFIER = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");
    private static final Pattern JOB_ID = Pattern.compile("^cln-\\d{4,}$");
    private static final int MAX_TITLE = 200;
    private static final String RECORD = "archive tombstone";
    private static final String REFUSED_VALUE = "%s: %s";

    private static final String FIELD_PLAN_ID = "plan_id";
    private static final String FIELD_EPIC_ID = "epic_id";
    private static final String FIELD_TITLE = "title";
    private static final String FIELD_OUTCOME = "outcome";
    private static final String FIELD_TERMINAL_REASON = "terminal_reason";
    private static final String FIELD_ENDED_AT = "ended_at";
    private static final String FIELD_DELETED_AT = "deleted_at";
    private static final String FIELD_JOB_ID = "job_id";

    /** The members of a tombstone, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_PLAN_ID, FIELD_EPIC_ID, FIELD_TITLE,
            FIELD_OUTCOME, FIELD_TERMINAL_REASON, FIELD_ENDED_AT, FIELD_DELETED_AT, FIELD_JOB_ID);

    /** The members every tombstone requires, in the order of the schema. */
    public static final List<String> REQUIRED = MEMBERS;

    /**
     * @throws NullPointerException     if the ended instant, the deletion instant or the job id is {@code null}
     * @throws IllegalArgumentException if the format version is another one, the tombstone names both or neither of
     *                                  {@code plan_id} and {@code epic_id}, a member belongs to the other kind, an
     *                                  identifier or the job id breaks its grammar, or the title exceeds 200 characters
     */
    // java:S3776 does not apply: the compact constructor is the schema's sequence of required and cross-kind checks.
    @SuppressWarnings("java:S3776")
    public ArchiveTombstone {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        if ((planId == null) == (epicId == null)) {
            throw new IllegalArgumentException(
                    "A tombstone names exactly one of 'plan_id' and 'epic_id', not both and not neither");
        }
        if (planId != null) {
            requireIdentifier(planId, FIELD_PLAN_ID);
            if (terminalReason != null) {
                throw new IllegalArgumentException("A plan's tombstone carries no 'terminal_reason'");
            }
            if (outcome == null) {
                throw new IllegalArgumentException("A plan's tombstone carries its 'outcome'");
            }
            if (PlanOutcome.of(outcome).isEmpty()) {
                throw new IllegalArgumentException("'outcome' is not a plan outcome: " + outcome);
            }
        } else {
            requireIdentifier(epicId, FIELD_EPIC_ID);
            if (outcome != null) {
                throw new IllegalArgumentException("An epic's tombstone carries no 'outcome'");
            }
            if (terminalReason == null) {
                throw new IllegalArgumentException("An epic's tombstone carries its 'terminal_reason'");
            }
            if (!WorkflowStatus.TERMINAL_REASONS.contains(terminalReason)) {
                throw new IllegalArgumentException("'terminal_reason' is not an epic terminal reason: " + terminalReason);
            }
        }
        if (title != null && title.codePointCount(0, title.length()) > MAX_TITLE) {
            throw new IllegalArgumentException("'title' has at most %d characters".formatted(MAX_TITLE));
        }
        Objects.requireNonNull(endedAt, FIELD_ENDED_AT);
        Objects.requireNonNull(deletedAt, FIELD_DELETED_AT);
        Objects.requireNonNull(jobId, FIELD_JOB_ID);
        if (!JOB_ID.matcher(jobId).matches()) {
            throw new IllegalArgumentException("Not a cleanup job id (cln- and 4 or more digits): " + jobId);
        }
    }

    /**
     * @param planId   the deleted plan
     * @param title    the title, or {@code null}
     * @param outcome  the plan outcome, by its wire name
     * @param endedAt  when the plan ended
     * @param deletedAt when the cleanup deleted it
     * @param jobId    the cleanup job
     * @return the plan's tombstone
     */
    public static ArchiveTombstone plan(String planId, @Nullable String title, String outcome, Instant endedAt,
            Instant deletedAt, String jobId) {
        return new ArchiveTombstone(FORMAT_VERSION, planId, null, title, outcome, null, endedAt, deletedAt, jobId);
    }

    /**
     * @param epicId         the deleted epic
     * @param title          the title, or {@code null}
     * @param terminalReason the epic's terminal reason, by its wire name
     * @param endedAt        when the epic ended
     * @param deletedAt      when the cleanup deleted its machine store
     * @param jobId          the cleanup job
     * @return the epic's tombstone
     */
    public static ArchiveTombstone epic(String epicId, @Nullable String title, String terminalReason, Instant endedAt,
            Instant deletedAt, String jobId) {
        return new ArchiveTombstone(FORMAT_VERSION, null, epicId, title, null, terminalReason, endedAt, deletedAt,
                jobId);
    }

    /**
     * @param tombstone the tombstone
     * @return the tombstone as one JSON object, UTF-8 encoded, without a newline
     */
    public static byte[] write(ArchiveTombstone tombstone) {
        Objects.requireNonNull(tombstone, "tombstone");
        var out = new ByteArrayOutputStream();
        try (JsonGenerator generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, FORMAT_VERSION);
            writeNullable(generator, FIELD_PLAN_ID, tombstone.planId());
            writeNullable(generator, FIELD_EPIC_ID, tombstone.epicId());
            writeNullable(generator, FIELD_TITLE, tombstone.title());
            writeNullable(generator, FIELD_OUTCOME, tombstone.outcome());
            writeNullable(generator, FIELD_TERMINAL_REASON, tombstone.terminalReason());
            writeInstant(generator, FIELD_ENDED_AT, tombstone.endedAt());
            writeInstant(generator, FIELD_DELETED_AT, tombstone.deletedAt());
            generator.writeStringField(FIELD_JOB_ID, tombstone.jobId());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("A tombstone cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document one tombstone, UTF-8 encoded
     * @return the tombstone
     * @throws StoreRefusal if the document declares another format version or does not have the tombstone's shape
     */
    public static ArchiveTombstone read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(REFUSED_VALUE.formatted(RECORD, e.getMessage()), e);
            }
        });
    }

    private static ArchiveTombstone readDocument(JsonParser parser) throws IOException {
        requireObject(parser, RECORD);
        var builder = ArchiveTombstone.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> builder.formatVersion(intValue(parser, field));
                case FIELD_PLAN_ID -> builder.planId(nullableString(parser, field).orElse(null));
                case FIELD_EPIC_ID -> builder.epicId(nullableString(parser, field).orElse(null));
                case FIELD_TITLE -> builder.title(nullableString(parser, field).orElse(null));
                case FIELD_OUTCOME -> builder.outcome(nullableString(parser, field).orElse(null));
                case FIELD_TERMINAL_REASON -> builder.terminalReason(nullableString(parser, field).orElse(null));
                case FIELD_ENDED_AT -> builder.endedAt(instant(parser, field));
                case FIELD_DELETED_AT -> builder.deletedAt(instant(parser, field));
                case FIELD_JOB_ID -> builder.jobId(string(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, RECORD, REQUIRED.toArray(String[]::new));
        return builder.build();
    }

    private static int intValue(JsonParser parser, String field) throws IOException {
        var value = StrictJson.integer(parser, field);
        if (value != (int) value) {
            throw unreadable("'%s' exceeds an integer".formatted(field));
        }
        return (int) value;
    }

    private static void writeNullable(JsonGenerator generator, String field, @Nullable String value) throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }

    private static void requireIdentifier(@Nullable String value, String name) {
        Objects.requireNonNull(value, name);
        if (!IDENTIFIER.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' is not an identifier: %s".formatted(name, value));
        }
    }
}
