/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.recipe;

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;
import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.stringList;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate;
import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate.Granularity;
import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate.Profile;
import de.planmarshall.core.recipe.RecipeDescriptor.Scope;
import de.planmarshall.core.recipe.RecipeDescriptor.TargetHarvester;
import de.planmarshall.core.recipe.RecipeDescriptor.TargetHarvester.Kind;
import de.planmarshall.core.store.StrictJson;

/**
 * Reads and writes the canonical JSON of a {@link RecipeDescriptor} over {@code recipe-descriptor-v1.schema.json}
 * (Domain Extensions § A Recipe Is a Workflow, Declarative Recipe Descriptor Schema). The schema is the closed contract:
 * an unknown member is refused, and the two members the schema still lists but the specification removed from a recipe
 * descriptor — {@code lane} and {@code skill_uri} — are refused as well.
 * <p>
 * The writer emits the members the schema requires, in schema order, omitting an absent {@code domain} and an absent
 * {@code parameters_schema}. The reader accepts any member order, refuses a member twice and enforces the schema's
 * bounds before a value of the descriptor is used.
 *
 * @since 0.1
 */
@UtilityClass
public class RecipeDescriptorCodec {

    /** The descriptor's file format version. */
    public static final int FORMAT_VERSION = RecipeDescriptor.FORMAT_VERSION;

    private static final String RECIPE_KEY = "recipe_key";
    private static final String DISPLAY_NAME = "display_name";
    private static final String DESCRIPTION = "description";
    private static final String DOMAIN = "domain";
    private static final String SCOPE = "scope";
    private static final String DEFAULT_CHANGE_TYPE = "default_change_type";
    private static final String PR_TITLE_TEMPLATE = "pr_title_template";
    private static final String PARAMETERS_SCHEMA = "parameters_schema";
    private static final String TARGET_HARVESTER = "target_harvester";
    private static final String DELIVERABLE_TEMPLATE = "deliverable_template";
    private static final String KIND = "kind";
    private static final String PROJECT_SCRIPT_ID = "project_script_id";
    private static final String GRANULARITY = "granularity";
    private static final String PROFILE = "profile";
    private static final String TITLE_PATTERN = "title_pattern";
    private static final String STEPS = "steps";
    private static final String LANE = "lane";
    private static final String SKILL_URI = "skill_uri";
    private static final String SCHEMA_TYPE = "type";
    private static final String SCHEMA_PROPERTIES = "properties";
    private static final String SCHEMA_REQUIRED = "required";
    private static final String SCHEMA_ITEMS = "items";
    private static final String SCHEMA_ADDITIONAL_PROPERTIES = "additionalProperties";
    private static final String SCHEMA_PATTERN = "pattern";
    private static final String SCHEMA_MULTIPLE_OF = "multipleOf";
    private static final String SCHEMA_EXAMPLES = "examples";
    private static final String SCHEMA_CONST = "const";
    private static final String SCHEMA_DEFAULT = "default";

    /** The members the codec reads and writes, in schema order. */
    static final List<String> FIELDS = List.of(FIELD_FORMAT_VERSION, RECIPE_KEY, DISPLAY_NAME, DESCRIPTION, DOMAIN,
            SCOPE, DEFAULT_CHANGE_TYPE, PR_TITLE_TEMPLATE, PARAMETERS_SCHEMA, TARGET_HARVESTER, DELIVERABLE_TEMPLATE);

    /** The members the schema requires. */
    static final List<String> REQUIRED = List.of(FIELD_FORMAT_VERSION, RECIPE_KEY, DISPLAY_NAME, DESCRIPTION, SCOPE,
            DEFAULT_CHANGE_TYPE, PR_TITLE_TEMPLATE, TARGET_HARVESTER, DELIVERABLE_TEMPLATE);

    /** The closed JSON Schema keyword subset the dependency-free parameter validator enforces. */
    static final Set<String> SUPPORTED_SCHEMA_KEYWORDS = Set.of("$schema", "$id", "$comment", "title", DESCRIPTION,
            SCHEMA_DEFAULT, "deprecated", "readOnly", "writeOnly", SCHEMA_EXAMPLES, "x-pm-options", SCHEMA_TYPE,
            SCHEMA_PROPERTIES, SCHEMA_REQUIRED, SCHEMA_ADDITIONAL_PROPERTIES, "minProperties", "maxProperties",
            SCHEMA_ITEMS, "minItems", "maxItems", "uniqueItems", SCHEMA_CONST, "enum", "minLength", "maxLength",
            SCHEMA_PATTERN, "minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", SCHEMA_MULTIPLE_OF);

    private static final Set<String> SUPPORTED_SCHEMA_TYPES = Set.of("object", "array", "string", "integer",
            "number", "boolean", "null");

    private static final Set<String> NON_NEGATIVE_INTEGER_KEYWORDS = Set.of("minProperties", "maxProperties",
            "minItems", "maxItems", "minLength", "maxLength");

    private static final Set<String> NUMBER_KEYWORDS = Set.of("minimum", "maximum", "exclusiveMinimum",
            "exclusiveMaximum");

    private static final Set<String> BOOLEAN_KEYWORDS = Set.of("uniqueItems", "deprecated", "readOnly", "writeOnly");

    private static final Set<String> STRING_KEYWORDS = Set.of("$schema", "$id", "$comment", "title", DESCRIPTION,
            SCHEMA_PATTERN, "x-pm-options");

    /**
     * @return the closed JSON Schema keyword subset the codec admits for {@code parameters_schema}
     */
    public static Set<String> supportedSchemaKeywords() {
        return SUPPORTED_SCHEMA_KEYWORDS;
    }

    /**
     * @param descriptor a descriptor
     * @return its canonical JSON, UTF-8 encoded, without a newline
     */
    public static byte[] write(RecipeDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "descriptor");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            write(generator, descriptor);
        } catch (IOException exception) {
            throw new UncheckedIOException("Recipe descriptor cannot be written", exception);
        }
        return out.toByteArray();
    }

    /**
     * @param document one recipe descriptor document, UTF-8 encoded
     * @return the descriptor
     * @throws de.planmarshall.core.store.StoreRefusal if the document is not one valid descriptor
     */
    public static RecipeDescriptor read(byte[] document) {
        return read(Path.of("recipe-descriptor.json"), document);
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document one recipe descriptor document, UTF-8 encoded
     * @return the descriptor
     * @throws de.planmarshall.core.store.StoreRefusal if the document is not one valid descriptor
     */
    public static RecipeDescriptor read(Path file, byte[] document) {
        return StrictJson.read(file, document, FORMAT_VERSION, parser -> readObject(parser, document));
    }

    private static void write(JsonGenerator generator, RecipeDescriptor descriptor) throws IOException {
        generator.writeStartObject();
        generator.writeNumberField(FIELD_FORMAT_VERSION, descriptor.formatVersion());
        generator.writeStringField(RECIPE_KEY, descriptor.recipeKey());
        generator.writeStringField(DISPLAY_NAME, descriptor.displayName());
        generator.writeStringField(DESCRIPTION, descriptor.description());
        if (descriptor.domain() != null) {
            generator.writeStringField(DOMAIN, descriptor.domain());
        }
        generator.writeStringField(SCOPE, descriptor.scope().wireName());
        generator.writeStringField(DEFAULT_CHANGE_TYPE, descriptor.defaultChangeType());
        if (descriptor.parametersSchema() != null) {
            generator.writeFieldName(PARAMETERS_SCHEMA);
            generator.writeRawValue(descriptor.parametersSchema());
        }
        generator.writeStringField(PR_TITLE_TEMPLATE, descriptor.prTitleTemplate());
        generator.writeObjectFieldStart(TARGET_HARVESTER);
        generator.writeStringField(KIND, descriptor.targetHarvester().kind().wireName());
        if (descriptor.targetHarvester().projectScriptId() != null) {
            generator.writeStringField(PROJECT_SCRIPT_ID, descriptor.targetHarvester().projectScriptId());
        }
        generator.writeEndObject();
        generator.writeObjectFieldStart(DELIVERABLE_TEMPLATE);
        generator.writeStringField(GRANULARITY, descriptor.deliverableTemplate().granularity().wireName());
        generator.writeStringField(PROFILE, descriptor.deliverableTemplate().profile().wireName());
        generator.writeStringField(TITLE_PATTERN, descriptor.deliverableTemplate().titlePattern());
        generator.writeArrayFieldStart(STEPS);
        for (var step : descriptor.deliverableTemplate().steps()) {
            generator.writeString(step);
        }
        generator.writeEndArray();
        generator.writeEndObject();
        generator.writeEndObject();
    }

    private static RecipeDescriptor readObject(JsonParser parser, byte[] document) throws IOException {
        requireObject(parser, "recipe descriptor");
        int formatVersion = 0;
        String recipeKey = null;
        String displayName = null;
        String description = null;
        String domain = null;
        Scope scope = null;
        String defaultChangeType = null;
        String parametersSchema = null;
        String prTitleTemplate = null;
        TargetHarvester targetHarvester = null;
        DeliverableTemplate deliverableTemplate = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> formatVersion = Math.toIntExact(integer(parser, field));
                case RECIPE_KEY -> recipeKey = string(parser, field);
                case DISPLAY_NAME -> displayName = string(parser, field);
                case DESCRIPTION -> description = string(parser, field);
                case DOMAIN -> domain = string(parser, field);
                case SCOPE -> scope = closed(parser, field, Scope::fromWireName);
                case DEFAULT_CHANGE_TYPE -> defaultChangeType = string(parser, field);
                case PR_TITLE_TEMPLATE -> prTitleTemplate = string(parser, field);
                case PARAMETERS_SCHEMA -> parametersSchema = parametersSchema(parser, document);
                case TARGET_HARVESTER -> targetHarvester = readTargetHarvester(parser);
                case DELIVERABLE_TEMPLATE -> deliverableTemplate = readDeliverableTemplate(parser);
                case LANE, SKILL_URI -> throw unreadable("'%s' is not admitted in a recipe descriptor".formatted(field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "recipe descriptor", REQUIRED.toArray(String[]::new));
        try {
            requireFormatVersion(formatVersion);
            if (parametersSchema != null) {
                requireParametersSchema(parametersSchema);
            }
            return RecipeDescriptor.builder().formatVersion(formatVersion).recipeKey(recipeKey)
                    .displayName(displayName).description(description).domain(domain).scope(scope)
                    .defaultChangeType(defaultChangeType).parametersSchema(parametersSchema)
                    .prTitleTemplate(prTitleTemplate).targetHarvester(targetHarvester)
                    .deliverableTemplate(deliverableTemplate).build();
        } catch (IllegalArgumentException exception) {
            throw unreadable("recipe descriptor: " + exception.getMessage(), exception);
        }
    }

    private static void requireFormatVersion(int formatVersion) {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' must be %d, found %d".formatted(FORMAT_VERSION,
                    formatVersion));
        }
    }

    private static String parametersSchema(JsonParser parser, byte[] document) throws IOException {
        requireObject(parser, PARAMETERS_SCHEMA);
        var start = parser.currentTokenLocation().getByteOffset();
        parser.skipChildren();
        parser.finishToken();
        var end = parser.currentLocation().getByteOffset();
        return new String(document, Math.toIntExact(start), Math.toIntExact(end - start), StandardCharsets.UTF_8)
                .strip();
    }

    static Set<String> parameterNames(@Nullable String parametersSchema) {
        if (parametersSchema == null) {
            return Set.of();
        }
        try (var parser = StrictJson.factory().createParser(parametersSchema)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IllegalArgumentException("'parameters_schema' must be a JSON object");
            }
            var names = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var name = parser.currentName();
                parser.nextToken();
                if (SCHEMA_PROPERTIES.equals(name)) {
                    if (parser.currentToken() != JsonToken.START_OBJECT) {
                        throw new IllegalArgumentException("'parameters_schema.properties' must be a JSON object");
                    }
                    while (parser.nextToken() == JsonToken.FIELD_NAME) {
                        names.add(parser.currentName());
                        parser.nextToken();
                        parser.skipChildren();
                    }
                } else {
                    parser.skipChildren();
                }
            }
            return Set.copyOf(names);
        } catch (IOException exception) {
            throw new IllegalArgumentException("'parameters_schema' is not JSON: " + exception.getMessage(),
                    exception);
        }
    }

    static void requireParametersSchema(String parametersSchema) {
        try (var parser = StrictJson.factory().createParser(parametersSchema)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IllegalArgumentException("'parameters_schema' must be a JSON object");
            }
            validateSchemaObject(parser, true);
            if (parser.nextToken() != null) {
                throw new IllegalArgumentException("'parameters_schema' carries content after its object");
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("'parameters_schema' is not JSON: " + exception.getMessage(),
                    exception);
        }
    }

    private static void validateSchemaObject(JsonParser parser, boolean root) throws IOException {
        var sawType = false;
        var members = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var name = parser.currentName();
            requireSchemaMember(members, name);
            var token = parser.nextToken();
            if (SCHEMA_TYPE.equals(name)) {
                sawType = validateSchemaType(parser, token, root) || sawType;
            } else if (SCHEMA_PROPERTIES.equals(name)) {
                validateSchemaProperties(parser, token);
            } else if (SCHEMA_ITEMS.equals(name)) {
                validateNestedSchema(parser, token, name);
            } else if (SCHEMA_ADDITIONAL_PROPERTIES.equals(name)) {
                validateAdditionalSchema(parser, token);
            } else {
                validateScalarSchemaKeyword(parser, name, token);
            }
        }
        requireSchemaObjectEnd(parser);
        if (root && !sawType) {
            throw new IllegalArgumentException("'parameters_schema' must declare the member 'type': 'object'");
        }
    }

    private static void requireSchemaMember(Set<String> members, String name) {
        if (!members.add(name)) {
            throw new IllegalArgumentException("'parameters_schema' member '%s' occurs twice".formatted(name));
        }
        if (!SUPPORTED_SCHEMA_KEYWORDS.contains(name)) {
            throw new IllegalArgumentException("'parameters_schema' uses unsupported JSON Schema keyword '%s'"
                    .formatted(name));
        }
    }

    private static boolean validateSchemaType(JsonParser parser, JsonToken token, boolean root) throws IOException {
        if (root && token != JsonToken.VALUE_STRING) {
            throw new IllegalArgumentException("'parameters_schema.type' must be 'object'");
        }
        var type = schemaType(parser, token, SCHEMA_TYPE);
        if (root && !"object".equals(type)) {
            throw new IllegalArgumentException("'parameters_schema.type' must be 'object'");
        }
        return root;
    }

    private static void validateSchemaProperties(JsonParser parser, JsonToken token) throws IOException {
        if (token != JsonToken.START_OBJECT) {
            throw new IllegalArgumentException("'parameters_schema.properties' must be a JSON object");
        }
        var propertyNames = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var propertyName = parser.currentName();
            if (!propertyNames.add(propertyName)) {
                throw new IllegalArgumentException("'parameters_schema.properties' member '%s' occurs twice"
                        .formatted(propertyName));
            }
            parser.nextToken();
            if (parser.currentToken() != JsonToken.START_OBJECT) {
                throw new IllegalArgumentException("a schema of 'parameters_schema.properties' must be a JSON object");
            }
            validateSchemaObject(parser, false);
        }
        requireSchemaObjectEnd(parser);
    }

    private static void validateNestedSchema(JsonParser parser, JsonToken token, String keyword) throws IOException {
        if (token != JsonToken.START_OBJECT) {
            throw new IllegalArgumentException("'parameters_schema.%s' must be a JSON schema object".formatted(keyword));
        }
        validateSchemaObject(parser, false);
    }

    private static void validateAdditionalSchema(JsonParser parser, JsonToken token) throws IOException {
        if (token == JsonToken.START_OBJECT) {
            validateSchemaObject(parser, false);
        } else if (token != JsonToken.VALUE_TRUE && token != JsonToken.VALUE_FALSE) {
            throw new IllegalArgumentException(
                    "'parameters_schema.additionalProperties' must be a boolean or a schema object");
        }
    }

    private static void validateScalarSchemaKeyword(JsonParser parser, String name, JsonToken token)
            throws IOException {
        if (SCHEMA_REQUIRED.equals(name)) {
            requireUniqueStringArray(parser, token, name);
        } else if ("enum".equals(name) || SCHEMA_EXAMPLES.equals(name)) {
            requireArray(parser, token, name);
        } else if (SCHEMA_MULTIPLE_OF.equals(name)) {
            validatePositiveMultiple(parser, token);
        } else if (SCHEMA_CONST.equals(name) || SCHEMA_DEFAULT.equals(name)) {
            validateLiteralValue(parser, token);
        } else {
            validateCategorizedSchemaKeyword(parser, name, token);
        }
    }

    private static void requireArray(JsonParser parser, JsonToken token, String keyword) throws IOException {
        if (token != JsonToken.START_ARRAY) {
            throw new IllegalArgumentException("'parameters_schema.%s' must be an array".formatted(keyword));
        }
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            validateLiteralValue(parser, parser.currentToken());
        }
    }

    private static void validateLiteralValue(JsonParser parser, JsonToken token) throws IOException {
        if (token == JsonToken.START_OBJECT) {
            var members = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var name = parser.currentName();
                if (!members.add(name)) {
                    throw new IllegalArgumentException(
                            "'parameters_schema' literal member '%s' occurs twice".formatted(name));
                }
                parser.nextToken();
                validateLiteralValue(parser, parser.currentToken());
            }
            if (parser.currentToken() != JsonToken.END_OBJECT) {
                throw new IllegalArgumentException("'parameters_schema' literal object is malformed");
            }
        } else if (token == JsonToken.START_ARRAY) {
            while (parser.nextToken() != JsonToken.END_ARRAY) {
                validateLiteralValue(parser, parser.currentToken());
            }
        }
    }

    private static void validatePositiveMultiple(JsonParser parser, JsonToken token) throws IOException {
        requireNumber(token, SCHEMA_MULTIPLE_OF);
        if (parser.getDecimalValue().signum() <= 0) {
            throw new IllegalArgumentException("'parameters_schema.multipleOf' must be positive");
        }
    }

    private static void validateCategorizedSchemaKeyword(JsonParser parser, String name, JsonToken token)
            throws IOException {
        if (NON_NEGATIVE_INTEGER_KEYWORDS.contains(name)) {
            requireNonNegativeInteger(parser, name, token);
        } else if (NUMBER_KEYWORDS.contains(name)) {
            requireNumber(token, name);
        } else if (BOOLEAN_KEYWORDS.contains(name)) {
            requireBoolean(name, token);
        } else if (STRING_KEYWORDS.contains(name)) {
            validateStringKeyword(parser, name, token);
        } else {
            parser.skipChildren();
        }
    }

    private static void requireNonNegativeInteger(JsonParser parser, String name, JsonToken token)
            throws IOException {
        if (token != JsonToken.VALUE_NUMBER_INT || parser.getBigIntegerValue().signum() < 0) {
            throw new IllegalArgumentException("'parameters_schema.%s' must be a non-negative integer".formatted(name));
        }
    }

    private static void requireNumber(JsonToken token, String keyword) {
        if (token != JsonToken.VALUE_NUMBER_INT && token != JsonToken.VALUE_NUMBER_FLOAT) {
            throw new IllegalArgumentException("'parameters_schema.%s' must be a number".formatted(keyword));
        }
    }

    private static void requireBoolean(String name, JsonToken token) {
        if (token != JsonToken.VALUE_TRUE && token != JsonToken.VALUE_FALSE) {
            throw new IllegalArgumentException("'parameters_schema.%s' must be a boolean".formatted(name));
        }
    }

    private static void validateStringKeyword(JsonParser parser, String name, JsonToken token) throws IOException {
        if (token != JsonToken.VALUE_STRING) {
            throw new IllegalArgumentException("'parameters_schema.%s' must be a string".formatted(name));
        }
        if (SCHEMA_PATTERN.equals(name)) {
            try {
                Pattern.compile(parser.getText());
            } catch (PatternSyntaxException exception) {
                throw new IllegalArgumentException("'parameters_schema.pattern' is not a valid pattern", exception);
            }
        }
    }

    private static void requireSchemaObjectEnd(JsonParser parser) {
        if (parser.currentToken() != JsonToken.END_OBJECT) {
            throw new IllegalArgumentException("a schema of 'parameters_schema' is malformed");
        }
    }

    private static String schemaType(JsonParser parser, JsonToken token, String keyword) throws IOException {
        if (token == JsonToken.VALUE_STRING) {
            var type = parser.getText();
            if (!SUPPORTED_SCHEMA_TYPES.contains(type)) {
                throw new IllegalArgumentException("'parameters_schema.%s' names the unsupported type '%s'"
                        .formatted(keyword, type));
            }
            return type;
        }
        if (token != JsonToken.START_ARRAY) {
            throw new IllegalArgumentException("'parameters_schema.type' must be a string or an array of strings");
        }
        String first = null;
        var count = 0;
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            if (parser.currentToken() != JsonToken.VALUE_STRING) {
                throw new IllegalArgumentException("'parameters_schema.type' must contain only strings");
            }
            var type = parser.getText();
            if (!SUPPORTED_SCHEMA_TYPES.contains(type)) {
                throw new IllegalArgumentException("'parameters_schema.type' names the unsupported type '%s'"
                        .formatted(type));
            }
            if (first == null) {
                first = type;
            }
            count++;
        }
        if (count == 0) {
            throw new IllegalArgumentException("'parameters_schema.type' must not be an empty array");
        }
        return first;
    }

    private static void requireUniqueStringArray(JsonParser parser, JsonToken token, String keyword) throws IOException {
        if (token != JsonToken.START_ARRAY) {
            throw new IllegalArgumentException("'parameters_schema.%s' must be an array of strings".formatted(keyword));
        }
        var seen = new HashSet<String>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            if (parser.currentToken() != JsonToken.VALUE_STRING) {
                throw new IllegalArgumentException("'parameters_schema.%s' must contain only strings".formatted(keyword));
            }
            if (!seen.add(parser.getText())) {
                throw new IllegalArgumentException("'parameters_schema.%s' member '%s' occurs twice"
                        .formatted(keyword, parser.getText()));
            }
        }
    }

    private static TargetHarvester readTargetHarvester(JsonParser parser) throws IOException {
        requireObject(parser, TARGET_HARVESTER);
        Kind kind = null;
        String projectScriptId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case KIND -> kind = closed(parser, field, Kind::fromWireName);
                case PROJECT_SCRIPT_ID -> projectScriptId = parser.currentToken() == JsonToken.VALUE_NULL ? null
                        : string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, TARGET_HARVESTER, KIND);
        try {
            return new TargetHarvester(kind, projectScriptId);
        } catch (IllegalArgumentException exception) {
            throw unreadable("target_harvester: " + exception.getMessage(), exception);
        }
    }

    private static DeliverableTemplate readDeliverableTemplate(JsonParser parser) throws IOException {
        requireObject(parser, DELIVERABLE_TEMPLATE);
        Granularity granularity = null;
        Profile profile = null;
        String titlePattern = null;
        List<String> steps = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case GRANULARITY -> granularity = closed(parser, field, Granularity::fromWireName);
                case PROFILE -> profile = closed(parser, field, Profile::fromWireName);
                case TITLE_PATTERN -> titlePattern = string(parser, field);
                case STEPS -> steps = stringList(parser, STEPS);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, DELIVERABLE_TEMPLATE, GRANULARITY, PROFILE, TITLE_PATTERN, STEPS);
        try {
            return DeliverableTemplate.builder().granularity(granularity).profile(profile).titlePattern(titlePattern)
                    .steps(steps).build();
        } catch (IllegalArgumentException exception) {
            throw unreadable("deliverable_template: " + exception.getMessage(), exception);
        }
    }

    private static <E> E closed(JsonParser parser, String field, Function<String, Optional<E>> values)
            throws IOException {
        var name = string(parser, field);
        return values.apply(name).orElseThrow(() -> unreadable("'%s' has the unknown value '%s'".formatted(field,
                name)));
    }
}
