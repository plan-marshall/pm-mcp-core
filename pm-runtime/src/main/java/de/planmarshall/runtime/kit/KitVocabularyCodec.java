/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;
import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.map;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.stringList;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StrictJson;

/**
 * Reads and writes {@code kit/vocabulary.json} (PM-SKILL-6): the technologies and aliases the operator added, as one
 * closed document. The compiled vocabulary is never written to it.
 *
 * @since 0.1
 */
@UtilityClass
public class KitVocabularyCodec {

    /** The format version of the vocabulary. */
    public static final int FORMAT_VERSION = 1;

    private static final String FIELD_REVISION = "revision";
    private static final String FIELD_TECHNOLOGIES = "technologies";
    private static final String FIELD_ALIASES = "aliases";
    private static final String FIELD_ECOSYSTEM = "ecosystem";
    private static final String FIELD_PARENT = "parent";
    private static final String FIELD_CONCERNS = "concerns";
    private static final String FIELD_DETECTION_RULE = "detection_rule";
    private static final String FIELD_FILE_GLOBS = "file_globs";
    private static final String FIELD_BUILD_SYSTEM = "build_system";
    private static final String FIELD_PACKAGING_EQUALS = "packaging_equals";
    private static final String FIELD_PACKAGING_NOT_EQUALS = "packaging_not_equals";
    private static final String FIELD_DEPENDENCY_CONTAINS = "dependency_contains";
    private static final String FIELD_PATH_MATCHES = "path_matches";
    private static final String FIELD_FILE_EXISTS = "file_exists";

    /**
     * What the document holds.
     *
     * @param technologies the operator's technologies by name, in the order of the names
     * @param aliases      the label per alias, in the order of the aliases
     * @param revision     the document's revision
     * @since 0.1
     */
    public record Document(Map<String, OperatorTechnology> technologies, Map<String, String> aliases,
    long revision) {

        /**
         * @throws NullPointerException if a map is {@code null}
         * @throws KitRefusal           if an alias or its label is outside the label grammar
         */
        public Document {
            technologies = Collections.unmodifiableMap(
                    new TreeMap<>(Objects.requireNonNull(technologies, FIELD_TECHNOLOGIES)));
            aliases = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(aliases, FIELD_ALIASES)));
            aliases.keySet().forEach(OperatorTechnology::requireLabel);
            aliases.values().forEach(OperatorTechnology::requireLabel);
        }

        /**
         * @param technologies the operator's technologies, each name once
         * @param aliases      the label per alias
         * @param revision     the document's revision
         * @return the document
         */
        public static Document of(Collection<OperatorTechnology> technologies, Map<String, String> aliases,
                long revision) {
            return new Document(technologies.stream().collect(
                    Collectors.toMap(OperatorTechnology::name, Function.identity())), aliases, revision);
        }

        /** @return the vocabulary of a machine without a document, at revision 0 */
        static Document empty() {
            return new Document(Map.of(), Map.of(), 0L);
        }
    }

    /**
     * @param file     the document's file, named by a refusal
     * @param document the document, UTF-8 encoded
     * @return what the document holds
     * @throws StoreRefusal if the document declares another format version, is unreadable or holds a broken entry
     */
    public static Document read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, FORMAT_VERSION, KitVocabularyCodec::document);
    }

    /**
     * @param document what to write
     * @return the document, UTF-8 encoded, its entries in the order of their names
     */
    public static byte[] write(Document document) {
        Objects.requireNonNull(document, "document");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, FORMAT_VERSION);
            generator.writeNumberField(FIELD_REVISION, document.revision());
            generator.writeObjectFieldStart(FIELD_TECHNOLOGIES);
            for (var technology : document.technologies().values()) {
                write(generator, technology);
            }
            generator.writeEndObject();
            generator.writeObjectFieldStart(FIELD_ALIASES);
            for (var alias : document.aliases().entrySet()) {
                generator.writeStringField(alias.getKey(), alias.getValue());
            }
            generator.writeEndObject();
            generator.writeEndObject();
        } catch (IOException e) {
            throw new IllegalStateException("The kit vocabulary cannot be written", e);
        }
        return out.toByteArray();
    }

    private static void write(JsonGenerator generator, OperatorTechnology technology) throws IOException {
        generator.writeObjectFieldStart(technology.name());
        generator.writeStringField(FIELD_ECOSYSTEM, technology.ecosystem());
        generator.writeStringField(FIELD_PARENT, technology.parent());
        KitJson.writeStrings(generator, FIELD_CONCERNS, technology.concerns());
        var rule = technology.detectionRule();
        generator.writeObjectFieldStart(FIELD_DETECTION_RULE);
        predicate(generator, FIELD_BUILD_SYSTEM, rule.buildSystem());
        predicate(generator, FIELD_PACKAGING_EQUALS, rule.packagingEquals());
        predicate(generator, FIELD_PACKAGING_NOT_EQUALS, rule.packagingNotEquals());
        predicate(generator, FIELD_DEPENDENCY_CONTAINS, rule.dependencyContains());
        predicate(generator, FIELD_PATH_MATCHES, rule.pathMatches());
        predicate(generator, FIELD_FILE_EXISTS, rule.fileExists());
        generator.writeEndObject();
        KitJson.writeStrings(generator, FIELD_FILE_GLOBS, technology.fileGlobs());
        generator.writeEndObject();
    }

    private static void predicate(JsonGenerator generator, String field, @Nullable String value) throws IOException {
        if (value != null) {
            generator.writeStringField(field, value);
        }
    }

    private static Document document(JsonParser parser) throws IOException {
        var content = new Object() {
            private Map<String, OperatorTechnology> technologies = Map.of();
            private Map<String, String> aliases = Map.of();
            private long revision;
        };
        KitJson.object(parser, "kit vocabulary", field -> {
            switch (field) {
                case FIELD_FORMAT_VERSION -> integer(parser, field);
                case FIELD_REVISION -> content.revision = KitJson.revision(parser, field);
                case FIELD_TECHNOLOGIES -> content.technologies = map(parser, field, KitVocabularyCodec::technology);
                case FIELD_ALIASES -> content.aliases = map(parser, field, StrictJson::string);
                default -> throw undeclared(field);
            }
        }, FIELD_FORMAT_VERSION, FIELD_REVISION, FIELD_TECHNOLOGIES, FIELD_ALIASES);
        return KitJson.checked("the kit vocabulary",
                () -> new Document(content.technologies, content.aliases, content.revision));
    }

    private static OperatorTechnology technology(JsonParser parser, String name) throws IOException {
        var technology = OperatorTechnology.builder().name(name);
        KitJson.object(parser, name, field -> {
            switch (field) {
                case FIELD_ECOSYSTEM -> technology.ecosystem(string(parser, field));
                case FIELD_PARENT -> technology.parent(string(parser, field));
                case FIELD_CONCERNS -> technology.concerns(new LinkedHashSet<>(stringList(parser, field)));
                case FIELD_DETECTION_RULE -> technology.detectionRule(rule(parser));
                case FIELD_FILE_GLOBS -> technology.fileGlobs(stringList(parser, field));
                default -> throw undeclared(field);
            }
        }, FIELD_ECOSYSTEM, FIELD_PARENT, FIELD_CONCERNS, FIELD_DETECTION_RULE, FIELD_FILE_GLOBS);
        return KitJson.checked("technology '%s'".formatted(name), technology::build);
    }

    private static WhenPredicate rule(JsonParser parser) throws IOException {
        var rule = WhenPredicate.builder();
        KitJson.object(parser, FIELD_DETECTION_RULE, field -> {
            switch (field) {
                case FIELD_BUILD_SYSTEM -> rule.buildSystem(predicate(parser, field));
                case FIELD_PACKAGING_EQUALS -> rule.packagingEquals(predicate(parser, field));
                case FIELD_PACKAGING_NOT_EQUALS -> rule.packagingNotEquals(predicate(parser, field));
                case FIELD_DEPENDENCY_CONTAINS -> rule.dependencyContains(predicate(parser, field));
                case FIELD_PATH_MATCHES -> rule.pathMatches(predicate(parser, field));
                case FIELD_FILE_EXISTS -> rule.fileExists(predicate(parser, field));
                default -> throw undeclared(field);
            }
        });
        return rule.build();
    }

    private static String predicate(JsonParser parser, String field) throws IOException {
        var value = string(parser, field);
        if (value.isBlank()) {
            throw unreadable("'%s' is blank".formatted(field));
        }
        return value;
    }
}
