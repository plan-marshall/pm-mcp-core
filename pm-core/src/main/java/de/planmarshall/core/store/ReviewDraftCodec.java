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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;
import de.planmarshall.core.store.ReviewDraft.Disposition;
import de.planmarshall.core.store.ReviewDraft.DraftedRow;
import de.planmarshall.core.store.ReviewDraft.Item;
import de.planmarshall.core.store.ReviewDraft.Proposal;
import de.planmarshall.core.store.ReviewDraft.ProposedChange;

/**
 * Reads and writes one {@link ReviewDraft} of {@code epics/<epic_id>/review.json} (Store Schemas § Review Dispositions).
 * <p>
 * The reader checks the {@code format_version} first through {@link StrictJson#read}, then reads every member strictly:
 * each at most once, only the declared members, every required member, one JSON type per member, and the bounds and
 * cross-member rules of {@link ReviewDraft}. The writer writes the top-level, item, proposal, disposition and row
 * members in the order of the schema, with a JSON {@code null} for an absent nullable member; inside a trigger the
 * optional {@code plan_id} and {@code paths} are omitted when absent, as in {@link EpicRegisterItemCodec}, so a
 * document reads back byte for byte. The disposition's {@code move_to_watches} trigger and its {@code promote} row are
 * objects of the same shape the schema file describes.
 *
 * @since 0.1
 */
@UtilityClass
public class ReviewDraftCodec {

    private static final String FIELD_REVISION = "revision";
    private static final String FIELD_REGISTER = "register";
    private static final String FIELD_ITEMS = "items";
    private static final String FIELD_PROPOSED_CHANGE = "proposed_change";
    private static final String FIELD_UPDATED_AT = "updated_at";
    private static final String FIELD_PREVIOUS = "previous";
    private static final String FIELD_PROPOSED = "proposed";
    private static final String FIELD_ITEM_ID = "item_id";
    private static final String FIELD_PROPOSAL = "proposal";
    private static final String FIELD_DISPOSITION = "disposition";
    private static final String FIELD_REVIEWED_VERSION = "reviewed_version";
    private static final String FIELD_ORIGIN = "origin";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_RATIONALE = "rationale";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_STATEMENT = "statement";
    private static final String FIELD_RULES = "rules";
    private static final String FIELD_ROW = "row";
    private static final String FIELD_TRIGGER = "trigger";
    private static final String FIELD_PLAN_ID = "plan_id";
    private static final String FIELD_WORKSTREAM_ID = "workstream_id";
    private static final String FIELD_PREREQUISITES = "prerequisites";
    private static final String FIELD_DECLARED_SURFACE = "declared_surface";
    private static final String FIELD_SPEC_SECTION = "spec_section";
    private static final String FIELD_DONE_WHEN = "done_when";
    private static final String FIELD_SECTION_TEXT = "section_text";
    private static final String FIELD_PATHS = "paths";
    private static final String FIELD_MODULES = "modules";
    private static final String UNDECLARED_VALUE = "'%s' has the undeclared value '%s'";

    /** The members of the draft, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_REVISION, FIELD_REGISTER, FIELD_ITEMS,
            FIELD_PROPOSED_CHANGE, FIELD_UPDATED_AT);

    /** The members the draft requires: every member. */
    public static final List<String> REQUIRED = MEMBERS;

    /** The members of one item, in the order of the schema. */
    public static final List<String> ITEM_MEMBERS = List.of(FIELD_ITEM_ID, FIELD_PROPOSAL, FIELD_DISPOSITION,
            FIELD_REVIEWED_VERSION, FIELD_ORIGIN);

    /** The members of a proposal, in the order of the schema. */
    public static final List<String> PROPOSAL_MEMBERS = List.of(FIELD_KIND, FIELD_RATIONALE);

    /** The members of the proposed change waiting for the operator, in the order of the schema. */
    public static final List<String> PROPOSED_CHANGE_MEMBERS = List.of(FIELD_ITEM_ID, FIELD_PREVIOUS, FIELD_PROPOSED);

    /** The members of a disposition, in the order of the schema. */
    public static final List<String> DISPOSITION_MEMBERS = List.of(FIELD_KIND, FIELD_REASON, FIELD_STATEMENT,
            FIELD_RULES, FIELD_ROW, FIELD_TRIGGER);

    /** The members of a drafted row, in the order of the schema. */
    public static final List<String> ROW_MEMBERS = List.of(FIELD_PLAN_ID, FIELD_WORKSTREAM_ID, FIELD_PREREQUISITES,
            FIELD_DECLARED_SURFACE, FIELD_SPEC_SECTION, FIELD_DONE_WHEN, FIELD_SECTION_TEXT);

    /** The members of a declared surface, in the order of the schema. */
    public static final List<String> DECLARED_SURFACE_MEMBERS = List.of(FIELD_PATHS, FIELD_MODULES);

    /** The members of a trigger, in the order of the register item's trigger. */
    public static final List<String> TRIGGER_MEMBERS = List.of(FIELD_KIND, FIELD_PLAN_ID, FIELD_PATHS);

    /**
     * @param draft the draft
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(ReviewDraft draft) {
        Objects.requireNonNull(draft, "draft");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, ReviewDraft.FORMAT_VERSION);
            generator.writeNumberField(FIELD_REVISION, draft.revision());
            generator.writeStringField(FIELD_REGISTER, draft.register().wireName());
            generator.writeArrayFieldStart(FIELD_ITEMS);
            for (var item : draft.items()) {
                writeItem(generator, item);
            }
            generator.writeEndArray();
            writeProposedChange(generator, draft.proposedChange());
            writeInstant(generator, FIELD_UPDATED_AT, draft.updatedAt());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("A review draft cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document a review draft, UTF-8 encoded
     * @return the draft
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of a review
     *                      draft
     */
    public static ReviewDraft read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, ReviewDraft.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(String.valueOf(e.getMessage()), e);
            }
        });
    }

    private static void writeProposedChange(JsonGenerator generator,
            @Nullable ProposedChange change) throws IOException {
        if (change == null) {
            generator.writeNullField(FIELD_PROPOSED_CHANGE);
            return;
        }
        generator.writeObjectFieldStart(FIELD_PROPOSED_CHANGE);
        generator.writeStringField(FIELD_ITEM_ID, change.itemId());
        if (change.previous() == null) {
            generator.writeNullField(FIELD_PREVIOUS);
        } else {
            generator.writeFieldName(FIELD_PREVIOUS);
            writeDispositionValue(generator, change.previous());
        }
        generator.writeFieldName(FIELD_PROPOSED);
        writeDispositionValue(generator, change.proposed());
        generator.writeEndObject();
    }

    private static void writeItem(JsonGenerator generator, Item item) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(FIELD_ITEM_ID, item.itemId());
        if (item.proposal() == null) {
            generator.writeNullField(FIELD_PROPOSAL);
        } else {
            generator.writeObjectFieldStart(FIELD_PROPOSAL);
            generator.writeStringField(FIELD_KIND, item.proposal().kind().wireName());
            generator.writeStringField(FIELD_RATIONALE, item.proposal().rationale());
            generator.writeEndObject();
        }
        if (item.disposition() == null) {
            generator.writeNullField(FIELD_DISPOSITION);
        } else {
            generator.writeFieldName(FIELD_DISPOSITION);
            writeDispositionValue(generator, item.disposition());
        }
        if (item.reviewedVersion() == null) {
            generator.writeNullField(FIELD_REVIEWED_VERSION);
        } else {
            generator.writeStringField(FIELD_REVIEWED_VERSION, item.reviewedVersion());
        }
        if (item.origin() == null) {
            generator.writeNullField(FIELD_ORIGIN);
        } else {
            ChatOriginJson.write(generator, FIELD_ORIGIN, item.origin());
        }
        generator.writeEndObject();
    }

    private static void writeDispositionValue(JsonGenerator generator, Disposition disposition) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(FIELD_KIND, disposition.kind().wireName());
        writeNullable(generator, FIELD_REASON, disposition.reason());
        writeNullable(generator, FIELD_STATEMENT, disposition.statement());
        if (disposition.rules() == null) {
            generator.writeNullField(FIELD_RULES);
        } else {
            generator.writeArrayFieldStart(FIELD_RULES);
            for (var rule : disposition.rules()) {
                generator.writeString(rule);
            }
            generator.writeEndArray();
        }
        if (disposition.row() == null) {
            generator.writeNullField(FIELD_ROW);
        } else {
            writeRow(generator, disposition.row());
        }
        if (disposition.trigger() == null) {
            generator.writeNullField(FIELD_TRIGGER);
        } else {
            writeTrigger(generator, disposition.trigger());
        }
        generator.writeEndObject();
    }

    private static void writeRow(JsonGenerator generator, DraftedRow row) throws IOException {
        generator.writeObjectFieldStart(FIELD_ROW);
        generator.writeStringField(FIELD_PLAN_ID, row.planId());
        writeNullable(generator, FIELD_WORKSTREAM_ID, row.workstreamId());
        generator.writeArrayFieldStart(FIELD_PREREQUISITES);
        for (var prerequisite : row.prerequisites()) {
            generator.writeString(prerequisite);
        }
        generator.writeEndArray();
        generator.writeObjectFieldStart(FIELD_DECLARED_SURFACE);
        generator.writeArrayFieldStart(FIELD_PATHS);
        for (var path : row.declaredSurface().paths()) {
            generator.writeString(path);
        }
        generator.writeEndArray();
        generator.writeArrayFieldStart(FIELD_MODULES);
        for (var module : row.declaredSurface().modules()) {
            generator.writeString(module);
        }
        generator.writeEndArray();
        generator.writeEndObject();
        generator.writeStringField(FIELD_SPEC_SECTION, row.specSection());
        generator.writeStringField(FIELD_DONE_WHEN, row.doneWhen());
        generator.writeStringField(FIELD_SECTION_TEXT, row.sectionText());
        generator.writeEndObject();
    }

    private static void writeTrigger(JsonGenerator generator, Trigger trigger) throws IOException {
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

    private static ReviewDraft readDocument(JsonParser parser) throws IOException {
        var draft = ReviewDraft.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> draft.formatVersion(ReviewDraft.FORMAT_VERSION);
                case FIELD_REVISION -> draft.revision(StrictJson.integer(parser, field));
                case FIELD_REGISTER -> draft.register(register(string(parser, field)));
                case FIELD_ITEMS -> draft.items(array(parser, field, ReviewDraftCodec::readItem));
                case FIELD_PROPOSED_CHANGE -> draft.proposedChange(isNull(parser) ? null
                        : readProposedChange(parser, field));
                case FIELD_UPDATED_AT -> draft.updatedAt(StrictJson.instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "review draft", REQUIRED.toArray(String[]::new));
        return draft.build();
    }

    private static ProposedChange readProposedChange(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        String itemId = null;
        Disposition previous = null;
        Disposition proposed = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_ITEM_ID -> itemId = string(parser, field);
                case FIELD_PREVIOUS -> previous = isNull(parser) ? null : readDisposition(parser, field);
                case FIELD_PROPOSED -> proposed = readDisposition(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, PROPOSED_CHANGE_MEMBERS.toArray(String[]::new));
        return new ProposedChange(itemId, previous, proposed);
    }

    private static Item readItem(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        String itemId = null;
        Proposal proposal = null;
        Disposition disposition = null;
        String reviewedVersion = null;
        ChatOrigin origin = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_REVIEWED_VERSION -> reviewedVersion = StrictJson.nullableString(parser, field).orElse(null);
                case FIELD_ORIGIN -> origin = isNull(parser) ? null : ChatOriginJson.read(parser, field);
                case FIELD_ITEM_ID -> itemId = string(parser, field);
                case FIELD_PROPOSAL -> proposal = isNull(parser) ? null : readProposal(parser, field);
                case FIELD_DISPOSITION -> disposition = isNull(parser) ? null : readDisposition(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, ITEM_MEMBERS.toArray(String[]::new));
        return new Item(itemId, proposal, disposition, reviewedVersion, origin);
    }

    private static Proposal readProposal(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        Proposal.Kind kind = null;
        String rationale = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_KIND -> kind = declared(Proposal.Kind.of(string(parser, field)), field, parser.getText());
                case FIELD_RATIONALE -> rationale = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, PROPOSAL_MEMBERS.toArray(String[]::new));
        return new Proposal(kind, rationale);
    }

    private static Disposition readDisposition(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        Disposition.Kind kind = null;
        String reason = null;
        String statement = null;
        List<String> rules = null;
        DraftedRow row = null;
        Trigger trigger = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_KIND -> kind = declared(Disposition.Kind.of(string(parser, field)), field,
                        parser.getText());
                case FIELD_REASON -> reason = nullableString(parser, field).orElse(null);
                case FIELD_STATEMENT -> statement = nullableString(parser, field).orElse(null);
                case FIELD_RULES -> rules = isNull(parser) ? null : stringList(parser, field);
                case FIELD_ROW -> row = isNull(parser) ? null : readRow(parser, field);
                case FIELD_TRIGGER -> trigger = isNull(parser) ? null : readTrigger(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_KIND);
        return Disposition.builder().kind(kind).reason(reason).statement(statement).rules(rules).row(row)
                .trigger(trigger).build();
    }

    private static DraftedRow readRow(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var row = DraftedRow.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_PLAN_ID -> row.planId(string(parser, field));
                case FIELD_WORKSTREAM_ID -> row.workstreamId(nullableString(parser, field).orElse(null));
                case FIELD_PREREQUISITES -> row.prerequisites(stringList(parser, field));
                case FIELD_DECLARED_SURFACE -> row.declaredSurface(readDeclaredSurface(parser, field));
                case FIELD_SPEC_SECTION -> row.specSection(string(parser, field));
                case FIELD_DONE_WHEN -> row.doneWhen(string(parser, field));
                case FIELD_SECTION_TEXT -> row.sectionText(string(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, ROW_MEMBERS.toArray(String[]::new));
        return row.build();
    }

    private static DeclaredSurface readDeclaredSurface(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        List<String> paths = null;
        List<String> modules = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_PATHS -> paths = stringList(parser, field);
                case FIELD_MODULES -> modules = stringList(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, DECLARED_SURFACE_MEMBERS.toArray(String[]::new));
        return new DeclaredSurface(paths, modules);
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
                case FIELD_PATHS -> paths = stringList(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_KIND);
        return new Trigger(kind, planId, paths);
    }

    private static boolean isNull(JsonParser parser) {
        return parser.currentToken() == JsonToken.VALUE_NULL;
    }

    private static Register register(String wireName) {
        return Register.of(wireName).orElseThrow(
                () -> unreadable(UNDECLARED_VALUE.formatted(FIELD_REGISTER, wireName)));
    }

    private static <E> E declared(Optional<E> value, String field, String wireName) {
        return value.orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(field, wireName)));
    }
}
