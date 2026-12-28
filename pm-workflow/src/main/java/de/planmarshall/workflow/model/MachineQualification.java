/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.model;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;


import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;

import de.planmarshall.core.config.SharedSettings;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.corpus.ImportedItem;
import de.planmarshall.core.role.qualification.QualificationCheck;
import de.planmarshall.core.role.qualification.QualificationRecord;
import de.planmarshall.core.role.qualification.QualificationRecords;
import de.planmarshall.core.role.qualification.RoleTopics;
import de.planmarshall.core.store.QualificationSettings;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.core.store.StrictJson;

/**
 * The {@link QualificationLookup} of the machine scope (Model Work § Qualification Records, *In the machine scope*): a
 * task that runs where no project exists looks its record up in the set of the role's artifact alone, never in a
 * project set, and decides against the levels of {@code machine-config.json} {@code project_defaults.qualification},
 * falling back per key to the compiled defaults ({@code 80} and {@code 5}).
 * <p>
 * The levels are read at every call, so a changed machine configuration applies to an existing record at its next
 * check without re-grading. An absent {@code machine-config.json} falls back to both compiled defaults; an unreadable
 * one, including one with another {@code format_version} or a value outside its bound, is a {@link StoreRefusal} and
 * never a silent default, as an undeclared or wrong-typed member of the qualification block or a missing required
 * member is. A member of {@code project_defaults} the shared settings do not declare ({@link SharedSettings}) is
 * refused by its name as well, so a misspelled block ({@code qualificaton}) never leaves the levels at the compiled
 * defaults without a word; the codec of the machine configuration in {@code pm-runtime} refuses it with the same
 * names. The required top-level members are checked against the machine schema's bounds. Any other top-level member is
 * tolerated unread, because that codec reports an undeclared one (ADR {@code workflow-model/006}). The
 * document is parsed with the store's JSON factory, without the profile document's size bound. A record the strict codec
 * refuses counts as no valid record, so the role is re-qualified rather than the lookup failing (ADR
 * {@code core-role/002}).
 *
 * @since 0.1
 */
public final class MachineQualification implements QualificationLookup {

    private static final int FORMAT_VERSION = 1;
    // A copy of the bounds of machine-config.schema.json, pinned by MachineQualificationSchemaParityTest.
    private static final int MAX_BUILD_SLOTS = 16;
    private static final long LSP_IDLE_TIMEOUT_MIN = 60;
    private static final JsonFactory JSON = StrictJson.factory();

    private static final String FIELD_FORMAT_VERSION = "format_version";
    private static final String FIELD_REVISION = "revision";
    private static final String FIELD_MAX_BUILD_SLOTS = "max_build_slots";
    private static final String FIELD_LSP_IDLE_TIMEOUT = "lsp_idle_timeout_seconds";
    private static final String FIELD_PROJECT_DEFAULTS = SharedSettings.PROJECT_DEFAULTS;
    private static final String FIELD_QUALIFICATION = "qualification";
    private static final String FIELD_AGREEMENT_LEVEL = "agreement_level";
    private static final String FIELD_ALLOWED_GAP = "allowed_gap";
    private static final String FIELD_SKIP_ROLES = "skip_roles";
    private static final String FIELD_SKIP_DECISIONS = "skip_decisions";
    private static final Set<String> QUALIFICATION_MEMBERS = Set.of(FIELD_AGREEMENT_LEVEL, FIELD_ALLOWED_GAP,
            FIELD_SKIP_ROLES, FIELD_SKIP_DECISIONS);

    private final QualificationRecords records;
    private final Path machineConfig;
    private final Supplier<List<ImportedItem>> corpus;
    private final Function<String, RoleTopics> topics;
    private final String corpusRevision;

    /**
     * @param records        the records of the set of the role's artifact alone
     * @param machineConfig  the machine's {@code machine-config.json}
     * @param corpus         the effective corpus items
     * @param topics         the topics of a role, derived from that role's class and the corpus
     * @param corpusRevision the shipped corpus revision
     */
    public MachineQualification(QualificationRecords records, Path machineConfig,
            Supplier<List<ImportedItem>> corpus, Function<String, RoleTopics> topics, String corpusRevision) {
        this.records = Objects.requireNonNull(records, "records");
        this.machineConfig = Objects.requireNonNull(machineConfig, "machineConfig");
        this.corpus = Objects.requireNonNull(corpus, "corpus");
        this.topics = Objects.requireNonNull(topics, "topics");
        this.corpusRevision = Objects.requireNonNull(corpusRevision, "corpusRevision");
    }

    /**
     * @throws StoreRefusal if {@code machine-config.json} exists and is unreadable
     */
    @Override
    public Optional<RoleForm> qualifiedForm(String roleName, String qualificationDigest, RoleForm artifactForm) {
        Objects.requireNonNull(roleName, "roleName");
        Objects.requireNonNull(qualificationDigest, "qualificationDigest");
        Objects.requireNonNull(artifactForm, "artifactForm");
        var level = settings();
        var entry = stored(roleName).orElse(null);
        if (entry == null) {
            return Optional.empty();
        }
        var check = new QualificationCheck(topics.apply(roleName), corpus.get(), level);
        return Optional.ofNullable(
                check.check(roleName, entry, qualificationDigest, corpusRevision, artifactForm).qualifiedForm());
    }

    /**
     * @param roleName a role name
     * @return the role's record, or empty where the artifact's set holds none or the one it holds is refused
     */
    private Optional<QualificationRecord> stored(String roleName) {
        try {
            return records.lookup(roleName);
        } catch (StoreRefusal _) {
            // A refused record is no valid record, so the role is re-qualified; ADR core-role/002, operator J1.
            return Optional.empty();
        }
    }

    private QualificationSettings settings() {
        var document = read().orElse(null);
        if (document == null) {
            return QualificationSettings.defaults();
        }
        var root = parse(document);
        if (!root.isObject()) {
            throw unreadable("the document is not an object");
        }
        requireVersion(root);
        requireRequiredMembers(root);
        var defaults = root.member(FIELD_PROJECT_DEFAULTS).orElse(null);
        if (defaults == null) {
            return QualificationSettings.defaults();
        }
        if (!defaults.isObject()) {
            throw unreadable("'project_defaults' is not an object");
        }
        for (var member : defaults.members().keySet()) {
            var refusal = SharedSettings.refusalOf(member);
            if (refusal.isPresent()) {
                throw unreadable(refusal.get());
            }
        }
        var qualification = defaults.member(FIELD_QUALIFICATION).orElse(null);
        return qualification == null ? QualificationSettings.defaults() : settingsOf(qualification);
    }

    /** Reads the whole qualification block, the skip members of the project's acts included, so none is unchecked. */
    private QualificationSettings settingsOf(JsonNode qualification) {
        requireQualificationObject(qualification);
        var level = levelOf(qualification, FIELD_AGREEMENT_LEVEL, QualificationSettings.DEFAULT_AGREEMENT_LEVEL);
        var gap = levelOf(qualification, FIELD_ALLOWED_GAP, QualificationSettings.DEFAULT_ALLOWED_GAP);
        var skipRoles = skipRolesOf(qualification);
        var skipDecisions = skipDecisionsOf(qualification);
        try {
            return new QualificationSettings(level, gap, skipRoles, skipDecisions);
        } catch (IllegalArgumentException failure) {
            // The levels are checked above, so what the settings refuse is a role name or a role skipped twice.
            throw StoreRefusal.unreadable(machineConfig, FORMAT_VERSION,
                    "'%s': %s".formatted(FIELD_SKIP_ROLES, failure.getMessage()), failure);
        }
    }

    private List<String> skipRolesOf(JsonNode qualification) {
        var value = qualification.member(FIELD_SKIP_ROLES).orElse(null);
        if (value == null) {
            return List.of();
        }
        if (!value.isArray() || !value.elements().stream().allMatch(JsonNode::isString)) {
            throw unreadable("'%s' is not an array of strings".formatted(FIELD_SKIP_ROLES));
        }
        return value.elements().stream().map(JsonNode::text).flatMap(Optional::stream).toList();
    }

    private boolean skipDecisionsOf(JsonNode qualification) {
        var value = qualification.member(FIELD_SKIP_DECISIONS).orElse(null);
        if (value == null) {
            return false;
        }
        return value.booleanValue()
                .orElseThrow(() -> unreadable("'%s' is not a boolean".formatted(FIELD_SKIP_DECISIONS)));
    }

    private void requireQualificationObject(JsonNode qualification) {
        if (!qualification.isObject()) {
            throw unreadable("'project_defaults.qualification' is not an object");
        }
        for (var key : qualification.members().keySet()) {
            if (!QUALIFICATION_MEMBERS.contains(key)) {
                throw unreadable("'project_defaults.qualification' declares the undeclared member '%s'".formatted(key));
            }
        }
    }

    private void requireVersion(JsonNode root) {
        var version = root.member(FIELD_FORMAT_VERSION).orElse(null);
        if (version == null || !version.isInteger()) {
            throw unreadable("'format_version' is missing or not an integer");
        }
        var found = version.integerValue().orElseThrow();
        if (found == FORMAT_VERSION) {
            return;
        }
        if (found < Integer.MIN_VALUE || found > Integer.MAX_VALUE) {
            throw unreadable("'format_version' is outside the integer range: " + found);
        }
        throw StoreRefusal.ofVersion(machineConfig, (int) found, FORMAT_VERSION);
    }

    private void requireRequiredMembers(JsonNode root) {
        requireInteger(root, FIELD_REVISION, 0, Long.MAX_VALUE);
        requireInteger(root, FIELD_MAX_BUILD_SLOTS, 1, MAX_BUILD_SLOTS);
        requireInteger(root, FIELD_LSP_IDLE_TIMEOUT, LSP_IDLE_TIMEOUT_MIN, Integer.MAX_VALUE);
    }

    private void requireInteger(JsonNode root, String field, long minimum, long maximum) {
        var value = root.member(field).orElse(null);
        if (value == null || !value.isInteger()) {
            throw unreadable("'%s' is missing or not an integer".formatted(field));
        }
        var read = value.integerValue().orElseThrow();
        if (read < minimum) {
            throw unreadable("'%s' is below %d".formatted(field, minimum));
        }
        if (read > maximum) {
            throw unreadable("'%s' exceeds %d".formatted(field, maximum));
        }
    }

    private int levelOf(JsonNode qualification, String field, int fallback) {
        var value = qualification.member(field).orElse(null);
        if (value == null) {
            return fallback;
        }
        if (!value.isInteger()) {
            throw unreadable("'%s' is not an integer".formatted(field));
        }
        var read = value.integerValue().orElseThrow();
        if (read < 0 || read > 100) {
            throw unreadable("'%s' lies outside 0 to 100: %d".formatted(field, read));
        }
        return (int) read;
    }

    private JsonNode parse(byte[] document) {
        try (var parser = JSON.createParser(document)) {
            if (parser.nextToken() == null) {
                throw unreadable("the document is empty");
            }
            var root = readValue(parser);
            if (parser.nextToken() != null) {
                throw unreadable("content after the document");
            }
            return root;
        } catch (JsonProcessingException failure) {
            throw StoreRefusal.unreadable(machineConfig, FORMAT_VERSION, jsonProblem(failure), failure);
        } catch (IOException failure) {
            throw StoreRefusal.unreadable(machineConfig, FORMAT_VERSION, String.valueOf(failure.getMessage()), failure);
        } catch (IllegalArgumentException failure) {
            throw StoreRefusal.unreadable(machineConfig, FORMAT_VERSION, failure.getMessage(), failure);
        }
    }

    private static JsonNode readValue(JsonParser parser) throws IOException {
        return switch (parser.currentToken()) {
            case START_OBJECT -> readObject(parser);
            case START_ARRAY -> readArray(parser);
            case VALUE_STRING -> JsonNode.string(parser.getText());
            case VALUE_NUMBER_INT -> parser.getNumberType() == JsonParser.NumberType.BIG_INTEGER
                    ? JsonNode.decimal(parser.getDecimalValue())
                    : JsonNode.integer(parser.getLongValue());
            case VALUE_NUMBER_FLOAT -> JsonNode.decimal(parser.getDecimalValue());
            case VALUE_TRUE -> JsonNode.bool(true);
            case VALUE_FALSE -> JsonNode.bool(false);
            case VALUE_NULL -> JsonNode.nullValue();
            case null, default -> throw new IOException("not a JSON value");
        };
    }

    private static JsonNode readObject(JsonParser parser) throws IOException {
        var members = new LinkedHashMap<String, JsonNode>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var name = parser.currentName();
            parser.nextToken();
            if (members.put(name, readValue(parser)) != null) {
                throw new IllegalArgumentException("member '%s' occurs twice".formatted(name));
            }
        }
        return JsonNode.object(members);
    }

    private static JsonNode readArray(JsonParser parser) throws IOException {
        var elements = new ArrayList<JsonNode>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            elements.add(readValue(parser));
        }
        return JsonNode.array(elements);
    }

    private static String jsonProblem(JsonProcessingException failure) {
        var location = failure.getLocation();
        if (location == null) {
            return String.valueOf(failure.getOriginalMessage());
        }
        return "%s (line %d, column %d)".formatted(failure.getOriginalMessage(), location.getLineNr(),
                location.getColumnNr());
    }

    private Optional<byte[]> read() {
        try {
            return StoreSnapshot.read(machineConfig).content();
        } catch (UncheckedIOException unreadable) {
            throw StoreRefusal.unreadable(machineConfig, FORMAT_VERSION, String.valueOf(unreadable.getMessage()),
                    unreadable);
        }
    }

    private StoreRefusal unreadable(String detail) {
        return StoreRefusal.unreadable(machineConfig, FORMAT_VERSION, detail, null);
    }
}
