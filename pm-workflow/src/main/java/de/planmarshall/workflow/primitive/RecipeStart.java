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
import java.io.StringWriter;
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
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;


import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.recipe.RecipeDescriptor;
import de.planmarshall.core.recipe.RecipeDescriptorCodec;
import de.planmarshall.core.recipe.RecipeRegistry;
import de.planmarshall.core.recipe.RecipeRegistry.RecipeEntry;
import de.planmarshall.core.spi.PlanLocationPort;
import de.planmarshall.core.spi.RecipePlanCreationPort;
import de.planmarshall.core.store.EntryId;

/**
 * The recipe start logic: the recipe choice ({@code recipe.choose}, {@code recipe.parameters}) and the re-checked
 * hand-over of {@code start.recipe-create} (State Catalogue § Recipe Choice; Domain Extensions § A Recipe Is a
 * Workflow, Recipe Plan ID).
 * <p>
 * A recipe is chosen from those offered in the project — its domains' recipes, the machine's and the project's, a
 * project's recipe taking the place of the machine's of the same key. A recipe with a {@code parameters_schema} asks
 * for its parameters first; the parameters are validated against that schema, against the server-resolved option lists
 * ({@code x-pm-options}) where the schema names them, and a violation is {@value #INVALID_LINK_ARGS} naming the
 * parameter and the rule. The schema is the closed JSON Schema subset of {@link RecipeDescriptorCodec} (type and type
 * arrays, defaults, required, additional properties, enum/const by JSON equality, lengths in code points, unanchored
 * patterns, numeric bounds and multipleOf, array bounds and uniqueItems, object bounds and resolved x-pm-options);
 * {@code RecipeDescriptorCodec} refuses any keyword outside that subset at descriptor load, so no constraint is
 * silently ignored. A parameter whose option list resolves no option is refused {@value #PARAMETER_NO_OPTION}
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

    /** The plan title is not one line of at most 200 characters. */
    public static final String INVALID_TITLE = "invalid_title";

    /** The most characters a plan title may have (Store Schemas § A plan's title). */
    public static final int MAX_TITLE_LENGTH = 200;

    /** A parameter's {@code x-pm-options} list resolved no option, so the recipe cannot run. */
    public static final String PARAMETER_NO_OPTION = "parameter_no_option";

    /** The plan id prefix of every recipe plan. */
    public static final String PLAN_ID_PREFIX = "recipe-";

    /** The longest plan id the identifier grammar admits. */
    private static final int MAX_PLAN_ID_LENGTH = 64;

    private static final int TIMESTAMP_LENGTH = 19;

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss")
            .withZone(ZoneOffset.UTC);

    private static final JsonFactory JSON = new JsonFactory();

    private static final String RECIPE_KEY = "recipeKey";

    private static final String PARAMS = "params";

    private static final String PROPERTIES = "properties";

    private static final String ADDITIONAL_PROPERTIES = "additionalProperties";

    private static final String ITEMS = "items";

    private static final String DEFAULT = "default";

    private static final char POINTER_SEPARATOR = '/';

    private static final String POINTER_SEPARATOR_TEXT = String.valueOf(POINTER_SEPARATOR);

    private static final String POINTER_ROOT = POINTER_SEPARATOR_TEXT + "recipe_params";

    /**
     * @param recipeKey the recipe key
     * @param at        the creation instant, rendered in UTC
     * @return the recipe plan id {@code recipe-{recipe_key}-{yyyy-mm-dd-hh-mm-ss}}
     * @throws IllegalArgumentException if the key is no recipe key
     */
    public static String planId(String recipeKey, Instant at) {
        Objects.requireNonNull(recipeKey, RECIPE_KEY);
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
        return RecipeDescriptor.isValidRecipeKey(recipeKey);
    }

    /**
     * @param planId a candidate recipe plan id
     * @return whether the value follows the recipe plan id grammar and its 64-character bound
     */
    public static boolean isValidPlanId(String planId) {
        if (planId.length() > MAX_PLAN_ID_LENGTH || !planId.startsWith(PLAN_ID_PREFIX)
                || planId.length() < PLAN_ID_PREFIX.length() + 2 + TIMESTAMP_LENGTH) {
            return false;
        }
        var keyEnd = planId.length() - 1 - TIMESTAMP_LENGTH;
        if (planId.charAt(keyEnd) != '-') {
            return false;
        }
        return RecipeDescriptor.isValidRecipeKey(planId.substring(PLAN_ID_PREFIX.length(), keyEnd))
                && isTimestamp(planId.substring(keyEnd + 1));
    }

    private static boolean isTimestamp(String stamp) {
        if (stamp.length() != TIMESTAMP_LENGTH) {
            return false;
        }
        for (var index = 0; index < stamp.length(); index++) {
            var ch = stamp.charAt(index);
            if (index == 4 || index == 7 || index == 10 || index == 13 || index == 16) {
                if (ch != '-') {
                    return false;
                }
            } else if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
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
            digest.update(RecipeDescriptorCodec.write(entry.descriptor()));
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
            Objects.requireNonNull(recipeKey, RECIPE_KEY);
            Objects.requireNonNull(params, PARAMS);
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
            Objects.requireNonNull(recipeKey, RECIPE_KEY);
            Objects.requireNonNull(params, PARAMS);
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
            Objects.requireNonNull(recipeKey, RECIPE_KEY);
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
        Objects.requireNonNull(recipeKey, RECIPE_KEY);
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
        var validation = validateParameters(entry.descriptor().parametersSchemaText().orElseThrow(), supplied,
                optionLists);
        if (validation.violation() != null) {
            return new Refused(validation.violation().reason(), validation.violation().detail());
        }
        return chosen(entry, validation.params(), optionLists);
    }

    private static Choice chosen(RecipeEntry entry, String params, Map<String, List<String>> optionLists) {
        if (entry.descriptor().parametersSchemaText().isPresent()) {
            var validation = validateParameters(entry.descriptor().parametersSchemaText().orElseThrow(), params,
                    optionLists);
            if (validation.violation() != null) {
                return new Refused(validation.violation().reason(), validation.violation().detail());
            }
            params = validation.params();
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
     * @param params        the validated parameters JSON
     * @param title         the plan's title, changeable by the operator
     * @param at            the creation instant; the plan id is derived from it
     * @param planLocation  the port that decides whether the derived plan id is free
     * @param gate          the result of the start gate's re-check
     * @param optionLists   the server-resolved option lists, used when the parameters are re-checked
     * @param activeDomains the domains active in the project, which decide the recipes offered at the re-check
     * @since 0.1
     */
    @Builder
    public record CreateInput(EntryId entryId, String recipeKey, String recipeDigest, String params, String title,
    Instant at, PlanLocationPort planLocation, StartGate.Decision gate, Map<String, List<String>> optionLists,
    Set<String> activeDomains) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public CreateInput {
            Objects.requireNonNull(entryId, "entryId");
            Objects.requireNonNull(recipeKey, RECIPE_KEY);
            Objects.requireNonNull(recipeDigest, "recipeDigest");
            Objects.requireNonNull(params, PARAMS);
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(at, "at");
            Objects.requireNonNull(planLocation, "planLocation");
            Objects.requireNonNull(gate, "gate");
            Objects.requireNonNull(optionLists, "optionLists");
            Objects.requireNonNull(activeDomains, "activeDomains");
            optionLists = Map.copyOf(optionLists);
            activeDomains = Set.copyOf(activeDomains);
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
     * @param reason      the cause code
     * @param detail      the detail the caller reads; {@code null} when the reason is enough
     * @param alternative the free alternative a gate refusal offered, or {@code null}
     * @since 0.1
     */
    public record CreationRefused(String reason, @Nullable String detail,
    @Nullable String alternative) implements CreationResult {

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
        var titleRefusal = titleRefusal(input.title());
        if (titleRefusal.isPresent()) {
            return titleRefusal.get();
        }
        var entry = registry.offered(input.activeDomains()).stream()
                .filter(candidate -> candidate.recipeKey().equals(input.recipeKey())).findFirst();
        if (entry.isEmpty()) {
            return new CreationRefused(RECIPE_GONE, input.recipeKey(), null);
        }
        if (!digest(entry.get()).equals(input.recipeDigest())) {
            return new CreationRefused(RECIPE_CHANGED, input.recipeKey(), null);
        }
        var planId = planId(input.recipeKey(), input.at());
        var location = input.planLocation().locate(planId);
        if (location != PlanLocationPort.Location.FREE) {
            return new CreationRefused(PLAN_ID_TAKEN, StartGate.takenDetail(planId, location), null);
        }
        var gateRefusal = gateRefusal(input.gate());
        if (gateRefusal != null) {
            return gateRefusal;
        }
        var params = input.params();
        if (entry.get().descriptor().parametersSchemaText().isPresent()) {
            var validation = validateParameters(entry.get().descriptor().parametersSchemaText().orElseThrow(),
                    params, input.optionLists());
            if (validation.violation() != null) {
                return new CreationRefused(validation.violation().reason(), validation.violation().detail(), null);
            }
            params = validation.params();
        } else if (!isBlankObject(params)) {
            return new CreationRefused(INVALID_LINK_ARGS,
                    "the recipe takes no parameters, but recipe_params is non-empty", null);
        }
        return creationOutcome(port.create(RecipePlanCreationPort.Request.builder().entryId(input.entryId())
                .recipeKey(input.recipeKey()).params(params).planId(planId).title(input.title()).build()));
    }

    /**
     * Validates the plan's title as the state store states it: one line of at most
     * {@value #MAX_TITLE_LENGTH} characters.
     *
     * @param title the operator's title
     * @return the refusal when the title is no such line; empty when it is valid
     */
    private static Optional<CreationRefused> titleRefusal(String title) {
        var length = title.codePointCount(0, title.length());
        if (length == 0 || title.isBlank()) {
            return Optional.of(new CreationRefused(INVALID_TITLE, "the plan title is empty", null));
        }
        if (title.indexOf('\n') >= 0 || title.indexOf('\r') >= 0) {
            return Optional.of(new CreationRefused(INVALID_TITLE, "the plan title must be one line", null));
        }
        if (length > MAX_TITLE_LENGTH) {
            return Optional.of(new CreationRefused(INVALID_TITLE,
                    "the plan title holds %d characters, at most %d".formatted(length, MAX_TITLE_LENGTH), null));
        }
        return Optional.empty();
    }

    private static @Nullable CreationRefused gateRefusal(StartGate.Decision gate) {
        return switch (gate) {
            case StartGate.Refused(var reason, var file, var detail, var alternative) -> {
                var refusalDetail = detail != null ? detail : file;
                yield new CreationRefused(reason, refusalDetail, alternative);
            }
            case StartGate.Ready _, StartGate.FollowUp _ -> null;
        };
    }

    private static CreationResult creationOutcome(RecipePlanCreationPort.Outcome outcome) {
        return switch (outcome) {
            case RecipePlanCreationPort.Created(var createdPlanId) -> new Created(createdPlanId);
            case RecipePlanCreationPort.Refused(var reason, var detail) -> new CreationRefused(reason, detail, null);
        };
    }

    private record Violation(String reason, String detail) {
        // a validation violation before it becomes a refusal
    }

    private record Validation(@Nullable Violation violation, String params) {
        // the validated parameters, with schema defaults applied
    }

    private record Defaults(Object value, boolean changed) {
        // whether a schema default was added, and the value with its defaults
    }

    private static Validation validateParameters(String schemaText, String paramsJson,
            Map<String, List<String>> optionLists) {
        @Nullable Object schema;
        @Nullable Object params;
        try {
            schema = parse(schemaText);
            params = parse(paramsJson);
        } catch (IllegalArgumentException exception) {
            return new Validation(new Violation(INVALID_LINK_ARGS,
                    "recipe_params is not valid JSON: " + exception.getMessage()), paramsJson);
        }
        if (!(schema instanceof Map<?, ?> schemaObject)) {
            return new Validation(new Violation(INVALID_LINK_ARGS, "parameters_schema is not a JSON object"),
                    paramsJson);
        }
        if (!(params instanceof Map<?, ?> paramsObject)) {
            return new Validation(new Violation(INVALID_LINK_ARGS, "recipe_params must be a JSON object"), paramsJson);
        }
        var merged = withDefaults(schemaObject, toMutable(paramsObject));
        var effective = merged.changed() ? render(merged.value()) : paramsJson;
        var optionViolation = checkDeclaredOptions(schemaObject, optionLists, "");
        if (optionViolation != null) {
            return new Validation(optionViolation, paramsJson);
        }
        return new Validation(validateValue(schemaObject, merged.value(), optionLists, ""), effective);
    }

    private static LinkedHashMap<String, Object> toMutable(Map<?, ?> map) {
        var copy = new LinkedHashMap<String, Object>();
        map.forEach((key, value) -> copy.put(String.valueOf(key), value));
        return copy;
    }

    private static Defaults withDefaults(Map<?, ?> schema, LinkedHashMap<String, Object> value) {
        var properties = schema.get(PROPERTIES) instanceof Map<?, ?> map ? map : Map.of();
        var changed = applyPropertyDefaults(properties, value);
        changed |= applyAdditionalDefaults(schema, properties, value);
        return new Defaults(value, changed);
    }

    private static boolean applyPropertyDefaults(Map<?, ?> properties, LinkedHashMap<String, Object> value) {
        var changed = false;
        for (var entry : properties.entrySet()) {
            if (applyPropertyDefault(entry, value)) {
                changed = true;
            }
        }
        return changed;
    }

    private static boolean applyPropertyDefault(Map.Entry<?, ?> entry, LinkedHashMap<String, Object> value) {
        if (!(entry.getValue() instanceof Map<?, ?> propertySchema)) {
            return false;
        }
        var name = String.valueOf(entry.getKey());
        var changed = false;
        if (!value.containsKey(name) && propertySchema.containsKey(DEFAULT)) {
            value.put(name, propertySchema.get(DEFAULT));
            changed = true;
        }
        return applyValueDefaults(propertySchema, value, name) || changed;
    }

    private static boolean applyValueDefaults(Map<?, ?> schema, Map<String, Object> value, String name) {
        var current = value.get(name);
        if (!(current instanceof Map<?, ?> || current instanceof List<?>)) {
            return false;
        }
        var nested = withDefaultsValue(schema, current);
        if (!nested.changed()) {
            return false;
        }
        value.put(name, nested.value());
        return true;
    }

    private static boolean applyAdditionalDefaults(Map<?, ?> schema, Map<?, ?> properties,
            LinkedHashMap<String, Object> value) {
        if (!(schema.get(ADDITIONAL_PROPERTIES) instanceof Map<?, ?> additionalSchema)) {
            return false;
        }
        var changed = false;
        for (var entry : value.entrySet()) {
            if (properties.containsKey(entry.getKey())) {
                continue;
            }
            if (applyAdditionalDefault(additionalSchema, entry)) {
                changed = true;
            }
        }
        return changed;
    }

    private static boolean applyAdditionalDefault(Map<?, ?> additionalSchema, Map.Entry<String, Object> entry) {
        var current = entry.getValue();
        if (!(current instanceof Map<?, ?> || current instanceof List<?>)) {
            return false;
        }
        var nested = withDefaultsValue(additionalSchema, current);
        if (!nested.changed()) {
            return false;
        }
        entry.setValue(nested.value());
        return true;
    }

    private static Defaults withDefaultsValue(Map<?, ?> schema, Object value) {
        if (value instanceof Map<?, ?> map) {
            return withDefaults(schema, toMutable(map));
        }
        if (value instanceof List<?> list && schema.get(ITEMS) instanceof Map<?, ?> itemSchema) {
            var values = new ArrayList<Object>();
            var changed = false;
            for (var item : list) {
                var itemDefaults = withDefaultsValue(itemSchema, item);
                values.add(itemDefaults.value());
                changed |= itemDefaults.changed();
            }
            return new Defaults(values, changed);
        }
        return new Defaults(value, false);
    }

    private static @Nullable Violation checkDeclaredOptions(Map<?, ?> schema, Map<String, List<String>> optionLists,
            String path) {
        var optionsViolation = checkDeclaredOption(schema, optionLists, path);
        if (optionsViolation != null) {
            return optionsViolation;
        }
        var propertiesViolation = checkDeclaredPropertyOptions(schema, optionLists, path);
        if (propertiesViolation != null) {
            return propertiesViolation;
        }
        var additionalViolation = checkDeclaredAdditionalOptions(schema, optionLists, path);
        if (additionalViolation != null) {
            return additionalViolation;
        }
        return checkDeclaredItemsOptions(schema, optionLists, path);
    }

    private static @Nullable Violation checkDeclaredOption(Map<?, ?> schema, Map<String, List<String>> optionLists,
            String path) {
        if (!(schema.get("x-pm-options") instanceof String optionsName)) {
            return null;
        }
        var options = optionLists.getOrDefault(optionsName, List.of());
        if (!options.isEmpty()) {
            return null;
        }
        return new Violation(PARAMETER_NO_OPTION, "%s: parameter has no option: x-pm-options '%s' resolved none"
                .formatted(pointer(path), optionsName));
    }

    private static @Nullable Violation checkDeclaredPropertyOptions(Map<?, ?> schema,
            Map<String, List<String>> optionLists, String path) {
        if (!(schema.get(PROPERTIES) instanceof Map<?, ?> properties)) {
            return null;
        }
        for (var entry : properties.entrySet()) {
            if (entry.getValue() instanceof Map<?, ?> propertySchema) {
                var segment = escapeSegment(String.valueOf(entry.getKey()));
                var violation = checkDeclaredOptions(propertySchema, optionLists, childPath(path, segment));
                if (violation != null) {
                    return violation;
                }
            }
        }
        return null;
    }

    private static @Nullable Violation checkDeclaredAdditionalOptions(Map<?, ?> schema,
            Map<String, List<String>> optionLists, String path) {
        if (schema.get(ADDITIONAL_PROPERTIES) instanceof Map<?, ?> additionalSchema) {
            return checkDeclaredOptions(additionalSchema, optionLists, path);
        }
        return null;
    }

    private static @Nullable Violation checkDeclaredItemsOptions(Map<?, ?> schema,
            Map<String, List<String>> optionLists, String path) {
        if (schema.get(ITEMS) instanceof Map<?, ?> items) {
            return checkDeclaredOptions(items, optionLists, path);
        }
        return null;
    }

    private static String childPath(String path, String segment) {
        return path.isEmpty() ? segment : path + POINTER_SEPARATOR + segment;
    }

    private static @Nullable Violation validateObject(Map<?, ?> schema, Map<?, ?> value,
            Map<String, List<String>> optionLists, String path) {
        var boundsViolation = validateObjectBounds(schema, value, path);
        if (boundsViolation != null) {
            return boundsViolation;
        }
        var requiredViolation = validateRequired(schema, value, path);
        if (requiredViolation != null) {
            return requiredViolation;
        }
        var properties = schema.get(PROPERTIES) instanceof Map<?, ?> map ? map : Map.of();
        return validateObjectMembers(schema, value, properties, optionLists, path);
    }

    private static @Nullable Violation validateObjectBounds(Map<?, ?> schema, Map<?, ?> value, String path) {
        if (schema.get("minProperties") instanceof Number min && belowBound(value.size(), min)) {
            return new Violation(INVALID_LINK_ARGS, "%s: has fewer than minProperties %s"
                    .formatted(pointer(path), min));
        }
        if (schema.get("maxProperties") instanceof Number max && aboveBound(value.size(), max)) {
            return new Violation(INVALID_LINK_ARGS, "%s: has more than maxProperties %s"
                    .formatted(pointer(path), max));
        }
        return null;
    }

    private static boolean belowBound(long value, Number bound) {
        return BigDecimal.valueOf(value).compareTo(new BigDecimal(bound.toString())) < 0;
    }

    private static boolean aboveBound(long value, Number bound) {
        return BigDecimal.valueOf(value).compareTo(new BigDecimal(bound.toString())) > 0;
    }

    private static @Nullable Violation validateRequired(Map<?, ?> schema, Map<?, ?> value, String path) {
        for (var required : stringList(schema.get("required"))) {
            if (!value.containsKey(required)) {
                return new Violation(INVALID_LINK_ARGS, "%s: required parameter '%s' is missing"
                        .formatted(pointer(path), required));
            }
        }
        return null;
    }

    private static @Nullable Violation validateObjectMembers(Map<?, ?> schema, Map<?, ?> value,
            Map<?, ?> properties, Map<String, List<String>> optionLists, String path) {
        var additional = schema.get(ADDITIONAL_PROPERTIES);
        var closed = additional instanceof Boolean allowed && !allowed;
        for (var entry : value.entrySet()) {
            var violation = validateObjectMember(properties, additional, closed, entry, optionLists, path);
            if (violation != null) {
                return violation;
            }
        }
        return null;
    }

    private static @Nullable Violation validateObjectMember(Map<?, ?> properties, @Nullable Object additional,
            boolean closed, Map.Entry<?, ?> entry, Map<String, List<String>> optionLists, String path) {
        var name = String.valueOf(entry.getKey());
        var segment = escapeSegment(name);
        var childPath = childPath(path, segment);
        if (!properties.containsKey(name)) {
            if (closed) {
                return new Violation(INVALID_LINK_ARGS,
                        "%s: parameter '%s' is not declared by parameters_schema".formatted(pointer(path), name));
            }
            if (additional instanceof Map<?, ?> additionalSchema) {
                return validateValue(additionalSchema, entry.getValue(), optionLists, childPath);
            }
            return null;
        }
        if (!(properties.get(name) instanceof Map<?, ?> property)) {
            return null;
        }
        return validateValue(property, entry.getValue(), optionLists, childPath);
    }

    private static @Nullable Violation validateValue(Map<?, ?> schema, @Nullable Object value,
            Map<String, List<String>> optionLists, String path) {
        var optionsViolation = validateOptions(schema, value, optionLists, path);
        if (optionsViolation != null) {
            return optionsViolation;
        }
        if (schema.containsKey("type") && !matchesType(schema.get("type"), value)) {
            return new Violation(INVALID_LINK_ARGS, "%s: must be of type %s"
                    .formatted(pointer(path), schema.get("type")));
        }
        var constEnumViolation = validateConstEnum(schema, value, path);
        if (constEnumViolation != null) {
            return constEnumViolation;
        }
        if (value instanceof String text) {
            var stringViolation = validateString(schema, text, path);
            if (stringViolation != null) {
                return stringViolation;
            }
        }
        if (value instanceof BigDecimal number) {
            var numberViolation = validateNumber(schema, number, path);
            if (numberViolation != null) {
                return numberViolation;
            }
        }
        if (value instanceof List<?> list) {
            var arrayViolation = validateArray(schema, list, optionLists, path);
            if (arrayViolation != null) {
                return arrayViolation;
            }
        }
        if (value instanceof Map<?, ?> object) {
            return validateObject(schema, object, optionLists, path);
        }
        return null;
    }

    private static @Nullable Violation validateOptions(Map<?, ?> schema, @Nullable Object value,
            Map<String, List<String>> optionLists, String path) {
        if (!(schema.get("x-pm-options") instanceof String optionsName)) {
            return null;
        }
        var options = optionLists.getOrDefault(optionsName, List.of());
        if (options.isEmpty()) {
            return new Violation(PARAMETER_NO_OPTION, "%s: parameter has no option: x-pm-options '%s' resolved none"
                    .formatted(pointer(path), optionsName));
        }
        if (!(value instanceof String text) || !options.contains(text)) {
            return new Violation(INVALID_LINK_ARGS,
                    "%s: value '%s' is not in the resolved options".formatted(pointer(path), value));
        }
        return null;
    }

    private static @Nullable Violation validateConstEnum(Map<?, ?> schema, @Nullable Object value, String path) {
        if (schema.containsKey("const") && !jsonEquals(schema.get("const"), value)) {
            return new Violation(INVALID_LINK_ARGS, "%s: must equal the declared constant".formatted(pointer(path)));
        }
        if (schema.get("enum") instanceof List<?> allowed
                && allowed.stream().noneMatch(item -> jsonEquals(item, value))) {
            return new Violation(INVALID_LINK_ARGS, "%s: must be one of the declared enum values"
                    .formatted(pointer(path)));
        }
        return null;
    }

    private static @Nullable Violation validateString(Map<?, ?> schema, String text, String path) {
        var length = text.codePointCount(0, text.length());
        if (schema.get("minLength") instanceof Number min && belowBound(length, min)) {
            return new Violation(INVALID_LINK_ARGS, "%s: is shorter than minLength %s"
                    .formatted(pointer(path), min));
        }
        if (schema.get("maxLength") instanceof Number max && aboveBound(length, max)) {
            return new Violation(INVALID_LINK_ARGS, "%s: is longer than maxLength %s"
                    .formatted(pointer(path), max));
        }
        if (schema.get("pattern") instanceof String pattern) {
            try {
                if (!Pattern.compile(pattern).matcher(text).find()) {
                    return new Violation(INVALID_LINK_ARGS,
                            "%s: must match the pattern %s".formatted(pointer(path), pattern));
                }
            } catch (PatternSyntaxException exception) {
                return new Violation(INVALID_LINK_ARGS,
                        "%s: pattern is not valid: %s".formatted(pointer(path), exception.getMessage()));
            }
        }
        return null;
    }

    private static @Nullable Violation validateNumber(Map<?, ?> schema, BigDecimal number, String path) {
        var boundsViolation = validateNumberBounds(schema, number, path);
        if (boundsViolation != null) {
            return boundsViolation;
        }
        return validateMultipleOf(schema, number, path);
    }

    private static @Nullable Violation validateNumberBounds(Map<?, ?> schema, BigDecimal number, String path) {
        if (schema.get("minimum") instanceof Number min && number.compareTo(new BigDecimal(min.toString())) < 0) {
            return new Violation(INVALID_LINK_ARGS, "%s: is below minimum %s".formatted(pointer(path), min));
        }
        if (schema.get("maximum") instanceof Number max && number.compareTo(new BigDecimal(max.toString())) > 0) {
            return new Violation(INVALID_LINK_ARGS, "%s: is above maximum %s".formatted(pointer(path), max));
        }
        if (schema.get("exclusiveMinimum") instanceof Number min
                && number.compareTo(new BigDecimal(min.toString())) <= 0) {
            return new Violation(INVALID_LINK_ARGS, "%s: is not above exclusiveMinimum %s"
                    .formatted(pointer(path), min));
        }
        if (schema.get("exclusiveMaximum") instanceof Number max
                && number.compareTo(new BigDecimal(max.toString())) >= 0) {
            return new Violation(INVALID_LINK_ARGS, "%s: is not below exclusiveMaximum %s"
                    .formatted(pointer(path), max));
        }
        return null;
    }

    private static @Nullable Violation validateMultipleOf(Map<?, ?> schema, BigDecimal number, String path) {
        if (schema.get("multipleOf") instanceof Number multiple) {
            var divisor = new BigDecimal(multiple.toString());
            if (divisor.signum() <= 0 || number.remainder(divisor).compareTo(BigDecimal.ZERO) != 0) {
                return new Violation(INVALID_LINK_ARGS, "%s: must be a multiple of %s"
                        .formatted(pointer(path), multiple));
            }
        }
        return null;
    }

    private static @Nullable Violation validateArray(Map<?, ?> schema, List<?> list,
            Map<String, List<String>> optionLists, String path) {
        var boundsViolation = validateArrayBounds(schema, list, path);
        if (boundsViolation != null) {
            return boundsViolation;
        }
        var uniqueViolation = validateUniqueItems(schema, list, path);
        if (uniqueViolation != null) {
            return uniqueViolation;
        }
        return validateArrayItems(schema, list, optionLists, path);
    }

    private static @Nullable Violation validateArrayBounds(Map<?, ?> schema, List<?> list, String path) {
        if (schema.get("minItems") instanceof Number min && belowBound(list.size(), min)) {
            return new Violation(INVALID_LINK_ARGS, "%s: has fewer than minItems %s"
                    .formatted(pointer(path), min));
        }
        if (schema.get("maxItems") instanceof Number max && aboveBound(list.size(), max)) {
            return new Violation(INVALID_LINK_ARGS, "%s: has more than maxItems %s"
                    .formatted(pointer(path), max));
        }
        return null;
    }

    private static @Nullable Violation validateUniqueItems(Map<?, ?> schema, List<?> list, String path) {
        if (!Boolean.TRUE.equals(schema.get("uniqueItems"))) {
            return null;
        }
        for (var index = 0; index < list.size(); index++) {
            for (var other = index + 1; other < list.size(); other++) {
                if (jsonEquals(list.get(index), list.get(other))) {
                    return new Violation(INVALID_LINK_ARGS, "%s: items are not unique".formatted(pointer(path)));
                }
            }
        }
        return null;
    }

    private static @Nullable Violation validateArrayItems(Map<?, ?> schema, List<?> list,
            Map<String, List<String>> optionLists, String path) {
        if (!(schema.get(ITEMS) instanceof Map<?, ?> itemSchema)) {
            return null;
        }
        for (int index = 0; index < list.size(); index++) {
            var violation = validateValue(itemSchema, list.get(index), optionLists,
                    path + POINTER_SEPARATOR + index);
            if (violation != null) {
                return violation;
            }
        }
        return null;
    }

    private static boolean matchesType(@Nullable Object type, @Nullable Object value) {
        if (type instanceof List<?> types) {
            return types.stream().anyMatch(item -> item instanceof String name && matchesType(name, value));
        }
        return type instanceof String name && matchesType(name, value);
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

    private static boolean jsonEquals(@Nullable Object left, @Nullable Object right) {
        if (left == null || right == null) {
            return left == right;
        }
        if (left instanceof Number leftNumber && right instanceof Number rightNumber) {
            return new BigDecimal(leftNumber.toString()).compareTo(new BigDecimal(rightNumber.toString())) == 0;
        }
        if (left instanceof Map<?, ?> leftMap && right instanceof Map<?, ?> rightMap) {
            return mapsEqual(leftMap, rightMap);
        }
        if (left instanceof List<?> leftList && right instanceof List<?> rightList) {
            return listsEqual(leftList, rightList);
        }
        return left.equals(right);
    }

    private static boolean mapsEqual(Map<?, ?> left, Map<?, ?> right) {
        if (left.size() != right.size()) {
            return false;
        }
        for (var entry : left.entrySet()) {
            if (!right.containsKey(entry.getKey()) || !jsonEquals(entry.getValue(), right.get(entry.getKey()))) {
                return false;
            }
        }
        return true;
    }

    private static boolean listsEqual(List<?> left, List<?> right) {
        if (left.size() != right.size()) {
            return false;
        }
        for (var index = 0; index < left.size(); index++) {
            if (!jsonEquals(left.get(index), right.get(index))) {
                return false;
            }
        }
        return true;
    }

    private static String render(Object value) {
        try (var writer = new StringWriter()) {
            try (var generator = JSON.createGenerator(writer)) {
                writeJson(generator, value);
            }
            return writer.toString();
        } catch (IOException exception) {
            throw new IllegalStateException("the effective recipe parameters cannot be rendered", exception);
        }
    }

    private static void writeJson(JsonGenerator generator, @Nullable Object value) throws IOException {
        if (value == null) {
            generator.writeNull();
        } else if (value instanceof String text) {
            generator.writeString(text);
        } else if (value instanceof BigDecimal number) {
            generator.writeNumber(number);
        } else if (value instanceof Boolean flag) {
            generator.writeBoolean(flag);
        } else if (value instanceof Map<?, ?> map) {
            generator.writeStartObject();
            for (var entry : map.entrySet()) {
                generator.writeFieldName(String.valueOf(entry.getKey()));
                writeJson(generator, entry.getValue());
            }
            generator.writeEndObject();
        } else if (value instanceof List<?> list) {
            generator.writeStartArray();
            for (var item : list) {
                writeJson(generator, item);
            }
            generator.writeEndArray();
        } else {
            generator.writeString(String.valueOf(value));
        }
    }

    private static String pointer(String path) {
        return path.isEmpty() ? POINTER_ROOT : POINTER_ROOT + POINTER_SEPARATOR_TEXT + path;
    }

    private static String escapeSegment(String segment) {
        return segment.replace("~", "~0").replace(POINTER_SEPARATOR_TEXT, "~1");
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
    private static @Nullable Object parse(String json) {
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
