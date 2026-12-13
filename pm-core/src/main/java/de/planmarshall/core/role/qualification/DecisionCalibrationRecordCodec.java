/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import static de.planmarshall.core.store.StrictJson.instant;
import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.Declaration;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.Item;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.RoleConfig;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord.Vote;
import de.planmarshall.core.store.DecisionPart.DecisionKind;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StrictJson;

/**
 * Reads and writes a decision calibration record (Store Schemas § Decision Calibration Record) in exactly one shape, as
 * {@link JudgeCheckCodec} does for a judge check record: every member of the schema is written, the token split is
 * written as the pair it is or as {@code unmeasured} at each part, and whatever does not parse is a {@link StoreRefusal}
 * naming the record file.
 *
 * @since 0.1
 */
@UtilityClass
public class DecisionCalibrationRecordCodec {

    /** The member that carries the format version. */
    static final String FORMAT_VERSION = "format_version";

    private static final String DECISION_KIND = "decision_kind";
    private static final String DECLARATION_DIGEST = "declaration_digest";
    private static final String DECLARATION = "declaration";
    private static final String ROLES = "roles";
    private static final String CORPUS_REVISION = "corpus_revision";
    private static final String ITEMS_GRADED = "items_graded";
    private static final String AUTO_SHARE = "auto_share";
    private static final String FALSE_AUTO_SHARE = "false_auto_share";
    private static final String CONSTANT_BASELINE = "constant_baseline";
    private static final String GRADED_AT = "graded_at";
    private static final String ITEMS = "items";

    private static final String SCORE = "score";
    private static final String ROLE = "role";
    private static final String FORM = "form";
    private static final String QUALIFICATION_DIGEST = "qualification_digest";
    private static final String HARNESS = "harness";
    private static final String MODEL = "model";

    private static final String ITEM_ID = "item_id";
    private static final String VOTES = "votes";
    private static final String DECIDED = "decided";
    private static final String AGREED_OPTION = "agreed_option";
    private static final String FALSE_AUTO = "false_auto";
    private static final String TOTAL_TOKENS = "total_tokens";
    private static final String TOKENS_IN = "tokens_in";
    private static final String TOKENS_OUT = "tokens_out";
    private static final String DURATION_MS = "duration_ms";

    private static final String BRANCH_KEY = "branch_key";
    private static final String CONFIDENCE = "confidence";

    /** The members of a decision calibration record, in the order of its schema. */
    static final List<String> MEMBERS = List.of(FORMAT_VERSION, DECISION_KIND, DECLARATION_DIGEST, DECLARATION, ROLES,
            CORPUS_REVISION, ITEMS_GRADED, AUTO_SHARE, FALSE_AUTO_SHARE, CONSTANT_BASELINE, GRADED_AT, ITEMS);

    /** The members of a declaration, in the order of its schema. */
    static final List<String> DECLARATION_MEMBERS = List.of(ROLES, SCORE);

    /** The members of a role configuration, in the order of its schema. */
    static final List<String> ROLE_MEMBERS = List.of(ROLE, FORM, QUALIFICATION_DIGEST, HARNESS, MODEL);

    /** The members of an item, in the order of its schema. */
    static final List<String> ITEM_MEMBERS = List.of(ITEM_ID, VOTES, DECIDED, AGREED_OPTION, FALSE_AUTO, TOTAL_TOKENS,
            TOKENS_IN, TOKENS_OUT, DURATION_MS);

    /** The members of a vote, in the order of its schema. */
    static final List<String> VOTE_MEMBERS = List.of(ROLE, BRANCH_KEY, CONFIDENCE);

    /**
     * @param entry a decision calibration record
     * @return the document, in its one canonical text
     */
    public static byte[] write(DecisionCalibrationRecord entry) {
        Objects.requireNonNull(entry, "entry");
        return CanonicalJson.write(document(entry)).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * @param file     the record file, named by a refusal
     * @param document the document
     * @return the record
     * @throws StoreRefusal if the document does not have the shape of a decision calibration record
     */
    public static DecisionCalibrationRecord read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, DecisionCalibrationRecord.FORMAT_VERSION,
                DecisionCalibrationRecordCodec::readRecord);
    }

    private static DecisionCalibrationRecord readRecord(JsonParser parser) throws IOException {
        requireObject(parser, "decision calibration record");
        var seen = new HashSet<String>();
        @Nullable DecisionKind decisionKind = null;
        @Nullable String digest = null;
        @Nullable Declaration declaration = null;
        @Nullable List<RoleConfig> roles = null;
        @Nullable String corpusRevision = null;
        int itemsGraded = -1;
        @Nullable BigDecimal autoShare = null;
        @Nullable BigDecimal falseAutoShare = null;
        @Nullable BigDecimal constantBaseline = null;
        @Nullable Instant gradedAt = null;
        @Nullable List<Item> items = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FORMAT_VERSION -> version(parser, field);
                case DECISION_KIND -> decisionKind = closed(parser, field, DecisionKind::fromWireName);
                case DECLARATION_DIGEST -> digest = string(parser, field);
                case DECLARATION -> declaration = readDeclaration(parser, field);
                case ROLES -> roles = StrictJson.array(parser, field, DecisionCalibrationRecordCodec::readRoleConfig);
                case CORPUS_REVISION -> corpusRevision = string(parser, field);
                case ITEMS_GRADED -> itemsGraded = count(parser, field);
                case AUTO_SHARE -> autoShare = decimal(parser, field);
                case FALSE_AUTO_SHARE -> falseAutoShare = decimal(parser, field);
                case CONSTANT_BASELINE -> constantBaseline = decimal(parser, field);
                case GRADED_AT -> gradedAt = instant(parser, field);
                case ITEMS -> items = StrictJson.array(parser, field, DecisionCalibrationRecordCodec::readItem);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "decision calibration record", MEMBERS.toArray(String[]::new));
        try {
            return new DecisionCalibrationRecord(decisionKind, digest, declaration, roles, corpusRevision, itemsGraded,
                    autoShare, falseAutoShare, constantBaseline, gradedAt, items);
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static Declaration readDeclaration(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var seen = new HashSet<String>();
        @Nullable List<String> roles = null;
        int score = Integer.MIN_VALUE;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case ROLES -> roles = StrictJson.stringList(parser, field);
                case SCORE -> score = intValue(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, DECLARATION_MEMBERS.toArray(String[]::new));
        try {
            return new Declaration(roles, score);
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static RoleConfig readRoleConfig(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var seen = new HashSet<String>();
        @Nullable String role = null;
        @Nullable RoleForm form = null;
        @Nullable String qualificationDigest = null;
        @Nullable String harness = null;
        @Nullable String model = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case ROLE -> role = string(parser, field);
                case FORM -> form = closed(parser, field, RoleForm::fromWireName);
                case QUALIFICATION_DIGEST -> qualificationDigest = string(parser, field);
                case HARNESS -> harness = string(parser, field);
                case MODEL -> model = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, ROLE_MEMBERS.toArray(String[]::new));
        try {
            return new RoleConfig(role, form, qualificationDigest, harness, model);
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static Item readItem(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var seen = new HashSet<String>();
        @Nullable String itemId = null;
        @Nullable List<Vote> votes = null;
        boolean decided = false;
        @Nullable String agreedOption = null;
        boolean falseAuto = false;
        @Nullable Long total = null;
        @Nullable Long tokensIn = null;
        @Nullable Long tokensOut = null;
        @Nullable Long duration = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case ITEM_ID -> itemId = string(parser, field);
                case VOTES -> votes = StrictJson.array(parser, field, DecisionCalibrationRecordCodec::readVote);
                case DECIDED -> decided = StrictJson.bool(parser, field);
                case AGREED_OPTION -> agreedOption = nullableString(parser, field).orElse(null);
                case FALSE_AUTO -> falseAuto = StrictJson.bool(parser, field);
                case TOTAL_TOKENS -> total = tokenCount(parser, field, 1);
                case TOKENS_IN -> tokensIn = tokenCount(parser, field, 0);
                case TOKENS_OUT -> tokensOut = tokenCount(parser, field, 0);
                case DURATION_MS -> duration = parser.currentToken() == JsonToken.VALUE_NULL ? null
                        : integer(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, ITEM_MEMBERS.toArray(String[]::new));
        try {
            return new Item(itemId, votes, decided, agreedOption, falseAuto, new TokenTotal(total, tokensIn, tokensOut),
                    duration);
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static Vote readVote(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var seen = new HashSet<String>();
        @Nullable String role = null;
        @Nullable String branchKey = null;
        @Nullable Integer confidence = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case ROLE -> role = string(parser, field);
                case BRANCH_KEY -> branchKey = nullableString(parser, field).orElse(null);
                case CONFIDENCE -> confidence = parser.currentToken() == JsonToken.VALUE_NULL ? null
                        : intValue(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, VOTE_MEMBERS.toArray(String[]::new));
        try {
            return new Vote(role, branchKey, confidence);
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static @Nullable Long tokenCount(JsonParser parser, String field, long minimum) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_STRING) {
            var text = string(parser, field);
            if (TokenTotal.UNMEASURED_MARK.equals(text)) {
                return null;
            }
            throw unreadable("'%s' is a count or '%s': %s".formatted(field, TokenTotal.UNMEASURED_MARK, text));
        }
        var value = integer(parser, field);
        if (value < minimum) {
            throw unreadable("'%s' must be at least %d: %d".formatted(field, minimum, value));
        }
        return value;
    }

    private static int count(JsonParser parser, String field) throws IOException {
        var value = integer(parser, field);
        if (value < 0 || value > Integer.MAX_VALUE) {
            throw unreadable("'%s' is a count: %d".formatted(field, value));
        }
        return (int) value;
    }

    private static int intValue(JsonParser parser, String field) throws IOException {
        var value = integer(parser, field);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw unreadable("'%s' is an integer: %d".formatted(field, value));
        }
        return (int) value;
    }

    private static void version(JsonParser parser, String field) throws IOException {
        var value = integer(parser, field);
        if (value != DecisionCalibrationRecord.FORMAT_VERSION) {
            throw unreadable(
                    "'%s' must be %d: %d".formatted(field, DecisionCalibrationRecord.FORMAT_VERSION, value));
        }
    }

    private static BigDecimal decimal(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT
                && parser.currentToken() != JsonToken.VALUE_NUMBER_FLOAT) {
            throw unreadable("'%s' must be a number".formatted(field));
        }
        try {
            return parser.getDecimalValue();
        } catch (NumberFormatException e) {
            throw unreadable("'%s' is not a representable decimal".formatted(field), e);
        }
    }

    private static <E> E closed(JsonParser parser, String field, Function<String, Optional<E>> lookup)
            throws IOException {
        var wireName = string(parser, field);
        return lookup.apply(wireName)
                .orElseThrow(() -> unreadable("'%s' has the undeclared value '%s'".formatted(field, wireName)));
    }

    private static JsonNode document(DecisionCalibrationRecord entry) {
        var members = new LinkedHashMap<String, JsonNode>();
        members.put(FORMAT_VERSION, JsonNode.integer(DecisionCalibrationRecord.FORMAT_VERSION));
        members.put(DECISION_KIND, JsonNode.string(entry.decisionKind().wireName()));
        members.put(DECLARATION_DIGEST, JsonNode.string(entry.declarationDigest()));
        members.put(DECLARATION, declarationDocument(entry.declaration()));
        members.put(ROLES, JsonNode.array(
                entry.roles().stream().map(DecisionCalibrationRecordCodec::roleConfigDocument).toList()));
        members.put(CORPUS_REVISION, JsonNode.string(entry.corpusRevision()));
        members.put(ITEMS_GRADED, JsonNode.integer(entry.itemsGraded()));
        members.put(AUTO_SHARE, JsonNode.decimal(entry.autoShare()));
        members.put(FALSE_AUTO_SHARE, JsonNode.decimal(entry.falseAutoShare()));
        members.put(CONSTANT_BASELINE, JsonNode.decimal(entry.constantBaseline()));
        members.put(GRADED_AT, JsonNode.string(entry.gradedAt().toString()));
        members.put(ITEMS, JsonNode.array(entry.items().stream().map(DecisionCalibrationRecordCodec::itemDocument)
                .toList()));
        return JsonNode.object(members);
    }

    private static JsonNode declarationDocument(Declaration declaration) {
        var members = new LinkedHashMap<String, JsonNode>();
        members.put(ROLES, JsonNode.array(declaration.roles().stream().map(JsonNode::string).toList()));
        members.put(SCORE, JsonNode.integer(declaration.score()));
        return JsonNode.object(members);
    }

    private static JsonNode roleConfigDocument(RoleConfig config) {
        var members = new LinkedHashMap<String, JsonNode>();
        members.put(ROLE, JsonNode.string(config.role()));
        members.put(FORM, JsonNode.string(config.form().wireName()));
        members.put(QUALIFICATION_DIGEST, JsonNode.string(config.qualificationDigest()));
        members.put(HARNESS, JsonNode.string(config.harness()));
        members.put(MODEL, JsonNode.string(config.model()));
        return JsonNode.object(members);
    }

    private static JsonNode itemDocument(Item item) {
        var members = new LinkedHashMap<String, JsonNode>();
        members.put(ITEM_ID, JsonNode.string(item.itemId()));
        members.put(VOTES, JsonNode.array(item.votes().stream().map(DecisionCalibrationRecordCodec::voteDocument)
                .toList()));
        members.put(DECIDED, JsonNode.bool(item.decided()));
        members.put(AGREED_OPTION, item.agreedOption() == null
                ? JsonNode.nullValue()
                : JsonNode.string(item.agreedOption()));
        members.put(FALSE_AUTO, JsonNode.bool(item.falseAuto()));
        tokens(members, item.totalTokens());
        members.put(DURATION_MS, item.durationMs() == null ? JsonNode.nullValue() : JsonNode.integer(item.durationMs()));
        return JsonNode.object(members);
    }

    private static JsonNode voteDocument(Vote vote) {
        var members = new LinkedHashMap<String, JsonNode>();
        members.put(ROLE, JsonNode.string(vote.role()));
        members.put(BRANCH_KEY, vote.branchKey() == null ? JsonNode.nullValue() : JsonNode.string(vote.branchKey()));
        members.put(CONFIDENCE, vote.confidence() == null ? JsonNode.nullValue() : JsonNode.integer(vote.confidence()));
        return JsonNode.object(members);
    }

    /**
     * Writes the split the record declares: {@code total_tokens} and the pair {@code tokens_in}/{@code tokens_out},
     * each measured or {@code unmeasured}.
     */
    private static void tokens(Map<String, JsonNode> members, TokenTotal total) {
        members.put(TOTAL_TOKENS, total.measured()
                ? JsonNode.integer(total.tokens())
                : JsonNode.string(TokenTotal.UNMEASURED_MARK));
        members.put(TOKENS_IN, total.splitIn().isPresent()
                ? JsonNode.integer(total.splitIn().getAsLong())
                : JsonNode.string(TokenTotal.UNMEASURED_MARK));
        members.put(TOKENS_OUT, total.splitOut().isPresent()
                ? JsonNode.integer(total.splitOut().getAsLong())
                : JsonNode.string(TokenTotal.UNMEASURED_MARK));
    }
}
