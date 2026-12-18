/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import de.planmarshall.core.recipe.RecipeDescriptor;
import de.planmarshall.core.recipe.RecipeRegistry;
import de.planmarshall.core.recipe.RecipeRegistry.RecipeEntry;
import de.planmarshall.core.spi.PlanLocationPort;
import de.planmarshall.core.spi.RecipePlanCreationPort;
import de.planmarshall.core.store.EntryId;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The recipe start logic: the recipe choice ({@code recipe.choose}, {@code recipe.parameters}) and the re-checked
 * hand-over of {@code start.recipe-create} (State Catalogue § Recipe Choice; Domain Extensions § A Recipe Is a
 * Workflow, Recipe Plan ID).
 * <p>
 * A recipe is chosen from those offered in the project — its domains' recipes, the machine's and the project's, a
 * project's recipe taking the place of the machine's of the same key. A recipe with a {@code parameters_schema} asks
 * for its parameters first; the parameters are validated against that schema, against the server-resolved option lists
 * ({@code x-pm-options}) where the schema names them, and a violation is {@value #INVALID_LINK_ARGS} naming the
 * parameter and the rule. A parameter whose option list resolves no option is refused {@value #PARAMETER_NO_OPTION}
 * with its reason, so the recipe cannot run. A request-scoped recipe takes the sources of a request like a plan and
 * offers no chat.
 * <p>
 * A recipe plan's id is {@code recipe-{recipe_key}-{yyyy-mm-dd-hh-mm-ss}} in UTC and cannot be changed; the title is
 * the operator's. The creation re-checks that the recipe still exists unchanged, that the id is free and that the start
 * gate still holds; each refusal returns the state to {@code start.ready} with its cause and writes nothing. When the
 * re-checks hold the creation is handed over once through {@link RecipePlanCreationPort}; this class builds no write
 * order of its own.
 *
 * @since 0.1
 */
@UtilityClass
public class RecipeStart {

    /** The refusal code of invalid recipe parameters; the detail names the parameter and the rule. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The recipe is not offered in the project. */
    public static final String RECIPE_UNAVAILABLE = "recipe_unavailable";

    /** The recipe disappeared between the choice and the creation. */
    public static final String RECIPE_GONE = "recipe_gone";

    /** The recipe changed between the choice and the creation. */
    public static final String RECIPE_CHANGED = "recipe_changed";

    /** The derived plan id is taken when the creation is re-checked. */
    public static final String PLAN_ID_TAKEN = StartGate.PLAN_ID_TAKEN;

    /** A parameter's {@code x-pm-options} list resolved no option, so the recipe cannot run. */
    public static final String PARAMETER_NO_OPTION = "parameter_no_option";

    /** The plan id prefix of every recipe plan. */
    public static final String PLAN_ID_PREFIX = "recipe-";

    /** The grammar of a recipe plan id ({@code recipe-{recipe_key}-{yyyy-mm-dd-hh-mm-ss}}, UTC). */
    public static final Pattern PLAN_ID_PATTERN = Pattern.compile(
            "^recipe-[a-z][a-z0-9]*(-[a-z0-9]+)*-[0-9]{4}-[0-9]{2}-[0-9]{2}-[0-9]{2}-[0-9]{2}-[0-9]{2}$");

    /** The 27 fixed characters of a recipe plan id; with a 37-character recipe key it reaches 64. */
    private static final int PLAN_ID_FIXED_LENGTH = 27;

    /** The longest plan id the identifier grammar admits. */
    private static final int MAX_PLAN_ID_LENGTH = 64;

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss")
            .withZone(ZoneOffset.UTC);

    private static final JsonFactory JSON = new JsonFactory();

    /**
     * @param recipeKey the recipe key
     * @param at        the creation instant, rendered in UTC
     * @return the recipe plan id {@code recipe-{recipe_key}-{yyyy-mm-dd-hh-mm-ss}}
     * @throws IllegalArgumentException if the key is no recipe key
     */
    public static String planId(String recipeKey, Instant at) {
        Objects.requireNonNull(recipeKey, "recipeKey");
        Objects.requireNonNull(at, "at");
        if (!isValidRecipeKey(recipeKey)) {
            throw new IllegalArgumentException("'recipe_key' is no recipe key: " + recipeKey);
        }
        return PLAN_ID_PREFIX + recipeKey + "-" + STAMP.format(at);
    }

    /**
     * @param recipeKey a candidate recipe key
     * @return whether the key is a recipe key of at most 37 characters
     */
    public static boolean isValidRecipeKey(String recipeKey) {
        return recipeKey != null && recipeKey.length() <= RecipeDescriptor.MAX_RECIPE_KEY_LENGTH
                && RecipeDescriptor.RECIPE_KEY.matcher(recipeKey).matches();
    }

    /**
     * @param planId a candidate recipe plan id
     * @return whether the value follows the recipe plan id grammar and its 64-character bound
     */
    public static boolean isValidPlanId(String planId) {
        return planId != null && planId.length() <= MAX_PLAN_ID_LENGTH
                && PLAN_ID_PATTERN.matcher(planId).matches();
    }

    /**
     * @param entry a recipe in force
     * @return the digest the creation re-check compares the recipe against
     */
    public static String digest(RecipeEntry entry) {
        Objects.requireNonNull(entry, "entry");
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(entry.descriptor().recipeKey().getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(entry.workflowText().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    /**
     * What the recipe choice answers.
     *
     * @since 0.1
     */
    public sealed interface Choice permits RecipeChosen, RequestScoped, NeedsParameters, Refused {
    }

    /**
     * A recipe without parameters is chosen.
     *
     * @param recipeKey   the recipe key
     * @param params      the validated parameters, {@code "{}"} for a recipe without parameters
     * @param chatOffered whether a chat is offered while starting; always {@code false} for a recipe
     * @since 0.1
     */
    public record RecipeChosen(String recipeKey, String params, boolean chatOffered) implements Choice {

        /** @throws NullPointerException if a component is {@code null} */
        public RecipeChosen {
            Objects.requireNonNull(recipeKey, "recipeKey");
            Objects.requireNonNull(params, "params");
        }
    }

    /**
     * A request-scoped recipe is chosen: its start gathers the sources of a request like a plan.
     *
     * @param recipeKey   the recipe key
     * @param params      the validated parameters, {@code "{}"} when the recipe declares none
     * @param chatOffered whether a chat is offered while collecting the sources; always {@code false}
     * @since 0.1
     */
    public record RequestScoped(String recipeKey, String params, boolean chatOffered) implements Choice {

        /** @throws NullPointerException if a component is {@code null} */
        public RequestScoped {
            Objects.requireNonNull(recipeKey, "recipeKey");
            Objects.requireNonNull(params, "params");
        }
    }

    /**
     * The recipe declares a {@code parameters_schema}, so the start asks for the parameters first.
     *
     * @param recipeKey the recipe key
     * @since 0.1
     */
    public record NeedsParameters(String recipeKey) implements Choice {

        /** @throws NullPointerException if the key is {@code null} */
        public NeedsParameters {
            Objects.requireNonNull(recipeKey, "recipeKey");
        }
    }

    /**
     * A recipe start refusal.
     *
     * @param reason the closed reason code
     * @param detail the detail the operator reads; {@code null} when the reason is enough
     * @since 0.1
     */
    public record Refused(String reason, @Nullable String detail) implements Choice {

        /** @throws NullPointerException if the reason is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Chooses a recipe for {@code recipe.choose}.
     *
     * @param registry       the registry in force
     * @param activeDomains  the domains active in the project
     * @param recipeKey      the chosen recipe key
     * @return the next step, or the refusal when the recipe is not offered
     */
    public static Choice choose(RecipeRegistry registry, Set<String> activeDomains, String recipeKey) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(activeDomains, "activeDomains");
        Objects.requireNonNull(recipeKey, "recipeKey");
        var offered = registry.offered(activeDomains).stream()
                .filter(entry -> entry.recipeKey().equals(recipeKey)).findFirst();
        if (offered.isEmpty()) {
            return new Refused(RECIPE_UNAVAILABLE, recipeKey);
        }
        var entry = offered.get();
        if (entry.descriptor().parametersSchemaText().isPresent()) {
            return new NeedsParameters(recipeKey);
        }
        return chosen(entry, "{}", Map.of());
    }

    /**
     * Binds the recipe's parameters for {@code recipe.parameters} or the {@code no_parameters} path.
     *
     * @param entry       the chosen recipe
     * @param paramsJson  the supplied parameters as a JSON object text; {@code null} for none
     * @param optionLists the server-resolved {@code x-pm-options} lists by option set name
     * @return the chosen recipe, or the refusal naming the parameter and the rule
     */
    public static Choice provideParameters(RecipeEntry entry, @Nullable String paramsJson,
            Map<String, List<String>> optionLists) {
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(optionLists, "optionLists");
        if (entry.descriptor().parametersSchemaText().isEmpty()) {
            if (paramsJson != null && !isBlankObject(paramsJson)) {
                return new Refused(INVALID_LINK_ARGS,
                        "the recipe takes no parameters, but recipe_params is non-empty");
            }
            return chosen(entry, "{}", optionLists);
        }
        var supplied = paramsJson == null ? "{}" : paramsJson;
        var violation = validateParameters(entry.descriptor().parametersSchemaText().orElseThrow(), supplied,
                optionLists);
        if (violation != null) {
            return new Refused(violation.reason(), violation.detail());
        }
        return chosen(entry, supplied, optionLists);
    }

    private static Choice chosen(RecipeEntry entry, String params, Map<String, List<String>> optionLists) {
        var violation = entry.descriptor().parametersSchemaText().isPresent()
                ? validateParameters(entry.descriptor().parametersSchemaText().orElseThrow(), params, optionLists)
                : null;
        if (violation != null) {
            return new Refused(violation.reason(), violation.detail());
        }
        return entry.descriptor().takesSources() ? new RequestScoped(entry.recipeKey(), params, false)
                : new RecipeChosen(entry.recipeKey(), params, false);
    }

    /**
     * The values of a creation re-check of {@code start.recipe-create}.
     *
     * @param entryId     the pending entry that carries the chosen recipe
     * @param recipeKey   the chosen recipe key
     * @param recipeDigest the digest of the chosen recipe at the choice
     * @param params      the validated parameters JSON
     * @param title       the plan's title, changeable by the operator
     * @param at          the creation instant; the plan id is derived from it
     * @param planLocation the port that decides whether the derived plan id is free
     * @param gate        the result of the start gate's re-check
     * @param optionLists the server-resolved option lists, used when the parameters are re-checked
     * @since 0.1
     */
    @Builder
    public record CreateInput(EntryId entryId, String recipeKey, String recipeDigest, String params, String title,
    Instant at, PlanLocationPort planLocation, StartGate.Decision gate, Map<String, List<String>> optionLists) {

        /**
         * @throws NullPointerException if a required component is {@code null}; an absent option map is empty
         */
        public CreateInput {
            Objects.requireNonNull(entryId, "entryId");
            Objects.requireNonNull(recipeKey, "recipeKey");
            Objects.requireNonNull(recipeDigest, "recipeDigest");
            Objects.requireNonNull(params, "params");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(at, "at");
            Objects.requireNonNull(planLocation, "planLocation");
            Objects.requireNonNull(gate, "gate");
            optionLists = optionLists == null ? Map.of() : Map.copyOf(optionLists);
        }
    }

    /**
     * The outcome of the creation re-check and the hand-over.
     *
     * @since 0.1
     */
    public sealed interface CreationResult permits Created, CreationRefused {
    }

    /**
     * The creation sequence reported the plan created.
     *
     * @param planId the created plan id
     * @since 0.1
     */
    public record Created(String planId) implements CreationResult {

        /** @throws NullPointerException if the plan id is {@code null} */
        public Created {
            Objects.requireNonNull(planId, "planId");
        }
    }

    /**
     * The creation was refused and nothing was written.
     *
     * @param reason the cause code
     * @param detail the detail the caller reads; {@code null} when the reason is enough
     * @since 0.1
     */
    public record CreationRefused(String reason, @Nullable String detail) implements CreationResult {

        /** @throws NullPointerException if the reason is {@code null} */
        public CreationRefused {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Runs the creation re-check of {@code start.recipe-create} and hands a passing start over to the creation
     * sequence.
     *
     * @param input    the values of the re-check
     * @param registry the registry in force
     * @param port     the creation hand-over port
     * @return created with the derived plan id, or refused with its cause; the port is called at most once and no
     *         time after a refusal
     */
    public static CreationResult create(CreateInput input, RecipeRegistry registry, RecipePlanCreationPort port) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(port, "port");
        var entry = registry.find(input.recipeKey());
        if (entry.isEmpty()) {
            return new CreationRefused(RECIPE_GONE, input.recipeKey());
        }
        if (!digest(entry.get()).equals(input.recipeDigest())) {
            return new CreationRefused(RECIPE_CHANGED, input.recipeKey());
        }
        var planId = planId(input.recipeKey(), input.at());
        if (!input.planLocation().isFree(planId)) {
            return new CreationRefused(PLAN_ID_TAKEN, planId);
        }
        if (input.gate() instanceof StartGate.Refused refused) {
            var detail = refused.detail() != null ? refused.detail() : refused.file();
            return new CreationRefused(refused.reason(), detail);
        }
        if (entry.get().descriptor().parametersSchemaText().isPresent()) {
            var violation = validateParameters(entry.get().descriptor().parametersSchemaText().orElseThrow(),
                    input.params(), input.optionLists());
            if (violation != null) {
                return new CreationRefused(violation.reason(), violation.detail());
            }
        } else if (!isBlankObject(input.params())) {
            return new CreationRefused(INVALID_LINK_ARGS,
                    "the recipe takes no parameters, but recipe_params is non-empty");
        }
        var outcome = port.create(RecipePlanCreationPort.Request.builder().entryId(input.entryId())
                .recipeKey(input.recipeKey()).params(input.params()).planId(planId).title(input.title()).build());
        return switch (outcome) {
            case RecipePlanCreationPort.Created created -> new Created(created.planId());
            case RecipePlanCreationPort.Refused refused -> new CreationRefused(refused.reason(), refused.detail());
        };
    }

    private record Violation(String reason, String detail) {
        // a validation violation before it becomes a refusal
    }

    private static @Nullable Violation validateParameters(String schemaText, String paramsJson,
            Map<String, List<String>> optionLists) {
        Object schema;
        Object params;
        try {
            schema = parse(schemaText);
            params = parse(paramsJson);
        } catch (IllegalArgumentException exception) {
            return new Violation(INVALID_LINK_ARGS, "recipe_params is not valid JSON: " + exception.getMessage());
        }
        if (!(schema instanceof Map<?, ?> schemaObject)) {
            return new Violation(INVALID_LINK_ARGS, "parameters_schema is not a JSON object");
        }
        if (!(params instanceof Map<?, ?> paramsObject)) {
            return new Violation(INVALID_LINK_ARGS, "recipe_params must be a JSON object");
        }
        var violation = validateObject(schemaObject, paramsObject, optionLists, "");
        if (violation != null) {
            return violation;
        }
        return null;
    }

    private static @Nullable Violation validateObject(Map<?, ?> schema, Map<?, ?> value,
            Map<String, List<String>> optionLists, String path) {
        var properties = schema.get("properties") instanceof Map<?, ?> map ? map : Map.of();
        for (var required : stringList(schema.get("required"))) {
            if (!value.containsKey(required)) {
                return new Violation(INVALID_LINK_ARGS, "%s: required parameter '%s' is missing"
                        .formatted(pointer(path), required));
            }
        }
        var closed = schema.get("additionalProperties") instanceof Boolean allowed && !allowed;
        for (var entry : value.entrySet()) {
            var name = String.valueOf(entry.getKey());
            var childPath = path.isEmpty() ? name : path + "/" + name;
            if (!properties.containsKey(name)) {
                if (closed) {
                    return new Violation(INVALID_LINK_ARGS,
                            "%s: parameter '%s' is not declared by parameters_schema".formatted(pointer(path), name));
                }
                continue;
            }
            var propertySchema = properties.get(name);
            if (!(propertySchema instanceof Map<?, ?> property)) {
                continue;
            }
            var violation = validateValue(property, entry.getValue(), optionLists, childPath);
            if (violation != null) {
                return violation;
            }
        }
        return null;
    }

    private static @Nullable Violation validateValue(Map<?, ?> schema, @Nullable Object value,
            Map<String, List<String>> optionLists, String path) {
        var optionsName = schema.get("x-pm-options") instanceof String name ? name : null;
        if (optionsName != null) {
            var options = optionLists.getOrDefault(optionsName, List.of());
            if (options.isEmpty()) {
                return new Violation(PARAMETER_NO_OPTION, "%s: parameter has no option: x-pm-options '%s' resolved none"
                        .formatted(pointer(path), optionsName));
            }
            if (value instanceof String text && !options.contains(text)) {
                return new Violation(INVALID_LINK_ARGS,
                        "%s: value '%s' is not in the resolved options".formatted(pointer(path), text));
            }
        }
        if (schema.get("type") instanceof String type && !matchesType(type, value)) {
            return new Violation(INVALID_LINK_ARGS, "%s: must be of type %s".formatted(pointer(path), type));
        }
        if (schema.get("const") != null && !schema.get("const").equals(value)) {
            return new Violation(INVALID_LINK_ARGS, "%s: must equal the declared constant".formatted(pointer(path)));
        }
        if (schema.get("enum") instanceof List<?> allowed && allowed.stream().noneMatch(item -> item.equals(value))) {
            return new Violation(INVALID_LINK_ARGS, "%s: must be one of the declared enum values"
                    .formatted(pointer(path)));
        }
        if (value instanceof String text) {
            if (schema.get("minLength") instanceof Number min && text.length() < min.intValue()) {
                return new Violation(INVALID_LINK_ARGS, "%s: is shorter than minLength %d"
                        .formatted(pointer(path), min.intValue()));
            }
            if (schema.get("maxLength") instanceof Number max && text.length() > max.intValue()) {
                return new Violation(INVALID_LINK_ARGS, "%s: is longer than maxLength %d"
                        .formatted(pointer(path), max.intValue()));
            }
            if (schema.get("pattern") instanceof String pattern) {
                try {
                    if (!Pattern.compile(pattern).matcher(text).matches()) {
                        return new Violation(INVALID_LINK_ARGS,
                                "%s: must match the pattern %s".formatted(pointer(path), pattern));
                    }
                }
                /*TODO: Catch specific not RuntimeException. Suppress: // cui-rewrite:disable InvalidExceptionUsageRecipe*/
                catch (RuntimeException exception) {
                    return new Violation(INVALID_LINK_ARGS,
                            "%s: pattern is not valid: %s".formatted(pointer(path), exception.getMessage()));
                }
            }
        }
        if (value instanceof BigDecimal number) {
            if (schema.get("minimum") instanceof Number min && number.compareTo(new BigDecimal(min.toString())) < 0) {
                return new Violation(INVALID_LINK_ARGS, "%s: is below minimum %s"
                        .formatted(pointer(path), min));
            }
            if (schema.get("maximum") instanceof Number max && number.compareTo(new BigDecimal(max.toString())) > 0) {
                return new Violation(INVALID_LINK_ARGS, "%s: is above maximum %s"
                        .formatted(pointer(path), max));
            }
        }
        if (value instanceof List<?> list) {
            if (schema.get("minItems") instanceof Number min && list.size() < min.intValue()) {
                return new Violation(INVALID_LINK_ARGS, "%s: has fewer than minItems %d"
                        .formatted(pointer(path), min.intValue()));
            }
            if (schema.get("maxItems") instanceof Number max && list.size() > max.intValue()) {
                return new Violation(INVALID_LINK_ARGS, "%s: has more than maxItems %d"
                        .formatted(pointer(path), max.intValue()));
            }
            if (schema.get("items") instanceof Map<?, ?> itemSchema) {
                for (int index = 0; index < list.size(); index++) {
                    var violation = validateValue(itemSchema, list.get(index), optionLists,
                            path + "/" + index);
                    if (violation != null) {
                        return violation;
                    }
                }
            }
        }
        if (value instanceof Map<?, ?> object && schema.get("properties") instanceof Map<?, ?>) {
            return validateObject(schema, object, optionLists, path);
        }
        return null;
    }

    private static boolean matchesType(String type, @Nullable Object value) {
        return switch (type) {
            case "object" -> value instanceof Map<?, ?>;
            case "array" -> value instanceof List<?>;
            case "string" -> value instanceof String;
            case "integer" -> value instanceof BigDecimal number && number.stripTrailingZeros().scale() <= 0;
            case "number" -> value instanceof BigDecimal;
            case "boolean" -> value instanceof Boolean;
            case "null" -> value == null;
            default -> false;
        };
    }

    private static String pointer(String path) {
        return path.isEmpty() ? "/recipe_params" : "/recipe_params/" + path.replace("~", "~0").replace("/", "~1");
    }

    private static boolean isBlankObject(String json) {
        try {
            var value = parse(json);
            return value instanceof Map<?, ?> map && map.isEmpty();
        } catch (IllegalArgumentException _) {
            return false;
        }
    }

    private static List<String> stringList(@Nullable Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        var strings = new ArrayList<String>();
        for (var item : list) {
            strings.add(String.valueOf(item));
        }
        return strings;
    }

    /**
     * Parses a JSON value into maps, lists, strings, numbers ({@link BigDecimal}), booleans and {@code null}.
     */
    private static Object parse(String json) {
        try (JsonParser parser = JSON.createParser(json)) {
            if (parser.nextToken() == null) {
                throw new IllegalArgumentException("the JSON is empty");
            }
            var value = readValue(parser);
            if (parser.nextToken() != null) {
                throw new IllegalArgumentException("content after the JSON value");
            }
            return value;
        } catch (IOException exception) {
            throw new IllegalArgumentException(exception.getMessage(), exception);
        }
    }

    private static @Nullable Object readValue(JsonParser parser) throws IOException {
        return switch (parser.currentToken()) {
            case START_OBJECT -> {
                var map = new LinkedHashMap<String, Object>();
                while (parser.nextToken() == JsonToken.FIELD_NAME) {
                    var name = parser.currentName();
                    parser.nextToken();
                    var value = readValue(parser);
                    if (map.containsKey(name)) {
                        throw new IllegalArgumentException("member '%s' occurs twice".formatted(name));
                    }
                    map.put(name, value);
                }
                yield map;
            }
            case START_ARRAY -> {
                var list = new ArrayList<Object>();
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    list.add(readValue(parser));
                }
                yield list;
            }
            case VALUE_STRING -> parser.getText();
            case VALUE_NUMBER_INT, VALUE_NUMBER_FLOAT -> parser.getDecimalValue();
            case VALUE_TRUE -> Boolean.TRUE;
            case VALUE_FALSE -> Boolean.FALSE;
            case VALUE_NULL -> null;
            default -> throw new IllegalArgumentException("unexpected JSON token " + parser.currentToken());
        };
    }
}
