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

import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.easymock.Capture;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.recipe.RecipeDescriptor;
import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate;
import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate.Granularity;
import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate.Profile;
import de.planmarshall.core.recipe.RecipeDescriptor.Scope;
import de.planmarshall.core.recipe.RecipeDescriptor.TargetHarvester;
import de.planmarshall.core.recipe.RecipeDescriptor.TargetHarvester.Kind;
import de.planmarshall.core.recipe.RecipeDescriptorCodec;
import de.planmarshall.core.recipe.RecipeRegistry;
import de.planmarshall.core.recipe.RecipeRegistry.CompiledRecipe;
import de.planmarshall.core.spi.PlanLocationPort;
import de.planmarshall.core.spi.RecipePlanCreationPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.workflow.primitive.RecipeStart.CreateInput;
import de.planmarshall.workflow.primitive.RecipeStart.NeedsParameters;
import de.planmarshall.workflow.primitive.RecipeStart.RecipeChosen;
import de.planmarshall.workflow.primitive.RecipeStart.Refused;
import de.planmarshall.workflow.primitive.RecipeStart.RequestScoped;

/**
 * The recipe choice and {@code start.recipe-create}: parameters validated against the recipe's own schema, optionless
 * parameters refused with their reason, the unchangeable recipe plan id, the recipe still unchanged at creation and the
 * single hand-over through the creation port.
 */
@EnableGeneratorController
@DisplayName("RecipeStart")
class RecipeStartTest {

    // Contract fixtures: the JSON schema texts, refusal codes, recipe keys, title/change-type values and timestamp are
    // the closed wire contract of recipes.
    private static final String PARAMETERS_SCHEMA =
            "{\"type\":\"object\",\"properties\":{\"modules\":{\"type\":\"array\",\"minItems\":1,"
                    + "\"items\":{\"type\":\"string\"}}},\"required\":[\"modules\"],\"additionalProperties\":false}";
    private static final String OPTIONS_SCHEMA =
            "{\"type\":\"object\",\"properties\":{\"domain\":{\"type\":\"string\",\"x-pm-options\":\"domains\"}},"
                    + "\"required\":[\"domain\"],\"additionalProperties\":false}";
    private static final Instant AT = Instant.parse("2026-12-18T13:14:15Z");

    @TempDir
    Path temp;

    private static RecipeDescriptor descriptor(String key, String domain, String parametersSchema, Kind kind) {
        return descriptor(key, domain, parametersSchema, kind, Scope.MODULE);
    }

    private static RecipeDescriptor descriptor(String key, String domain, String parametersSchema, Kind kind,
            Scope scope) {
        return RecipeDescriptor.builder()
                .formatVersion(RecipeDescriptor.FORMAT_VERSION)
                .recipeKey(key)
                .displayName(Generators.letterStrings(3, 30).next())
                .description(Generators.letterStrings(5, 40).next())
                .domain(domain)
                .scope(kind == Kind.REQUEST_SCOPED ? Scope.CODEBASE_WIDE : scope)
                .defaultChangeType("tech_debt")
                .parametersSchema(parametersSchema)
                .prTitleTemplate("feat(recipe): " + Generators.letterStrings(3, 30).next())
                .targetHarvester(new TargetHarvester(kind, null))
                .deliverableTemplate(DeliverableTemplate.builder().granularity(Granularity.PER_MODULE)
                        .profile(Profile.IMPLEMENTATION).titlePattern("Fix {module}")
                        .steps(List.of("implement")).build())
                .build();
    }

    private RecipeRegistry registry(RecipeDescriptor descriptor, String workflowText) {
        return RecipeRegistry.of(List.of(new CompiledRecipe(descriptor.domain(), descriptor, workflowText)),
                temp.resolve("machine"), temp.resolve("project"));
    }

    private RecipeRegistry registry(RecipeDescriptor descriptor) {
        return registry(descriptor, "a workflow for " + descriptor.recipeKey());
    }

    @Nested
    @DisplayName("Plan id")
    class PlanId {

        @Test
        @DisplayName("renders recipe-{key}-{UTC timestamp} and pins the grammar")
        void grammar() {
            var planId = RecipeStart.planId("code-review", AT);
            var maxKey = "a".repeat(37);
            var maxPlanId = RecipeStart.planId(maxKey, AT);
            var tooLongKey = "a".repeat(38);

            assertAll(
                    () -> assertEquals("recipe-code-review-2026-12-18-13-14-15", planId,
                            "the plan id carries the recipe key and UTC timestamp"),
                    () -> assertTrue(RecipeStart.isValidPlanId(planId), "the rendered plan id fits the grammar"),
                    () -> assertEquals(64, maxPlanId.length(), "a 37-character key yields a 64-character id"),
                    () -> assertTrue(RecipeStart.isValidPlanId(maxPlanId), "the longest recipe plan id is valid"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> RecipeStart.planId(tooLongKey, AT),
                            "a 38-character recipe key is refused"),
                    () -> assertFalse(RecipeStart.isValidPlanId("recipe-bad"), "an incomplete id is refused"),
                    () -> assertFalse(RecipeStart.isValidRecipeKey("bad-"), "a trailing hyphen is refused"),
                    () -> assertFalse(RecipeStart.isValidRecipeKey("bad--key"), "a double hyphen is refused"),
                    () -> assertFalse(RecipeStart.isValidRecipeKey("Bad"), "an uppercase key is refused"),
                    () -> assertEquals("recipe-code-review-2026-12-18-23-30-00",
                            RecipeStart.planId("code-review", OffsetDateTime.parse("2026-12-19T01:30:00+02:00")
                                    .toInstant()), "the timestamp is rendered in UTC"));
        }
    }

    @Nested
    @DisplayName("Recipe choice")
    class ChoiceTests {

        @Test
        @DisplayName("chooses a parameterless recipe, asks parameters and pauses for request-scoped sources")
        void chooses() {
            var plain = registry(descriptor("plain-recipe", null, null, Kind.DISCOVERED_MODULES));
            var parameterized = registry(descriptor("param-recipe", null, PARAMETERS_SCHEMA,
                    Kind.DISCOVERED_MODULES));
            var requestScoped = registry(descriptor("surgical-fix", null, null, Kind.REQUEST_SCOPED));
            var domainRecipe = registry(descriptor("domain-recipe", "pm-dev-java-cui", null,
                    Kind.DISCOVERED_MODULES));

            var chosen = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.choose(plain, Set.of(), "plain-recipe"), "a plain recipe is chosen at once");
            var needs = assertInstanceOf(NeedsParameters.class,
                    RecipeStart.choose(parameterized, Set.of(), "param-recipe"), "a parameterized recipe asks");
            var scoped = assertInstanceOf(RequestScoped.class,
                    RecipeStart.choose(requestScoped, Set.of(), "surgical-fix"), "a request-scoped recipe gathers");
            var unavailable = assertInstanceOf(Refused.class,
                    RecipeStart.choose(domainRecipe, Set.of(), "domain-recipe"), "domain recipe is hidden");
            var offered = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.choose(domainRecipe, Set.of("pm-dev-java-cui"), "domain-recipe"),
                    "domain recipe is offered in its domain");

            assertAll(
                    () -> assertEquals("plain-recipe", chosen.recipeKey(), "the chosen recipe names its key"),
                    () -> assertFalse(chosen.chatOffered(), "a recipe start offers no chat"),
                    () -> assertEquals("param-recipe", needs.recipeKey(), "the parameter step names the recipe"),
                    () -> assertEquals("surgical-fix", scoped.recipeKey(), "the request-scoped step names it"),
                    () -> assertFalse(scoped.chatOffered(), "a request-scoped recipe start offers no chat"),
                    () -> assertEquals(RecipeStart.RECIPE_UNAVAILABLE, unavailable.reason(),
                            "an unoffered domain recipe is refused"),
                    () -> assertEquals("domain-recipe", offered.recipeKey(), "the domain recipe is chosen"));
        }

        @Test
        @DisplayName("validates parameters against the recipe schema and names the parameter and rule")
        void validatesParameters() {
            var registry = registry(descriptor("param-recipe", null, PARAMETERS_SCHEMA, Kind.DISCOVERED_MODULES));
            var entry = registry.find("param-recipe").orElseThrow();
            var valid = "{\"modules\":[\"pm-core\"]}";

            var accepted = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(entry, valid, Map.of()), "valid parameters are accepted");
            var missing = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(entry, "{}", Map.of()), "a missing required parameter is refused");
            var wrongType = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(entry, "{\"modules\":\"pm-core\"}", Map.of()),
                    "a parameter of another type is refused");
            var undeclared = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(entry, "{\"modules\":[\"pm-core\"],\"x\":1}", Map.of()),
                    "an undeclared parameter is refused");

            assertAll(
                    () -> assertEquals(valid, accepted.params(), "the accepted parameters are kept"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS, missing.reason(),
                            "a missing parameter is invalid_link_args"),
                    () -> assertTrue(missing.detail().contains("modules"), "the detail names the parameter"),
                    () -> assertTrue(missing.detail().contains("required"), "the detail names the rule"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS, wrongType.reason(),
                            "a wrong type is invalid_link_args"),
                    () -> assertTrue(wrongType.detail().contains("modules"), "the detail names the parameter"),
                    () -> assertTrue(wrongType.detail().contains("type"), "the detail names the type rule"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS, undeclared.reason(),
                            "an undeclared parameter is invalid_link_args"));
        }

        @Test
        @DisplayName("refuses a parameter whose x-pm-options resolved no option with its reason")
        void refusesParameterWithoutOption() {
            var registry = registry(descriptor("options-recipe", null, OPTIONS_SCHEMA, Kind.DISCOVERED_MODULES));
            var entry = registry.find("options-recipe").orElseThrow();
            var params = "{\"domain\":\"java\"}";

            var noOption = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(entry, params, Map.of()),
                    "an empty option list refuses the recipe");
            var valid = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(entry, params, Map.of("domains", List.of("java", "kotlin"))),
                    "an offered option is accepted");
            var notOffered = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(entry, "{\"domain\":\"python\"}",
                            Map.of("domains", List.of("java", "kotlin"))),
                    "a value outside the resolved option list is refused");

            assertAll(
                    () -> assertEquals(RecipeStart.PARAMETER_NO_OPTION, noOption.reason(),
                            "an optionless parameter carries the no-option reason"),
                    () -> assertTrue(noOption.detail().contains("domain"), "the detail names the parameter"),
                    () -> assertTrue(noOption.detail().contains("domains"), "the detail names the option set"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS, notOffered.reason(),
                            "a value outside the options is invalid_link_args"),
                    () -> assertEquals("options-recipe", valid.recipeKey(), "the recipe is chosen"));
        }

        @Test
        @DisplayName("refuses a declared optional x-pm-options parameter whose option list resolves none")
        void refusesOmittedParameterWithoutOption() {
            var optionalOptionsSchema =
                    "{\"type\":\"object\",\"properties\":{\"domain\":{\"type\":\"string\","
                            + "\"enum\":[\"java\",\"kotlin\"],\"x-pm-options\":\"domains\"}},"
                            + "\"additionalProperties\":false}";
            var registry = registry(descriptor("optional-options", null, optionalOptionsSchema,
                    Kind.DISCOVERED_MODULES));
            var entry = registry.find("optional-options").orElseThrow();

            var refused = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(entry, "{}", Map.of()),
                    "an omitted optional parameter is refused");

            assertAll(
                    () -> assertEquals(RecipeStart.PARAMETER_NO_OPTION, refused.reason(),
                            "the refusal carries parameter_no_option"),
                    () -> assertTrue(refused.detail().contains("domain"), "the detail names the parameter"),
                    () -> assertTrue(refused.detail().contains("domains"), "the detail names the option set"));
        }

        @Test
        @DisplayName("applies schema defaults to the validated parameters")
        void appliesSchemaDefaults() {
            var defaultedSchema =
                    "{\"type\":\"object\",\"properties\":{\"count\":{\"type\":\"integer\",\"default\":50}},"
                            + "\"additionalProperties\":false}";
            var registry = registry(descriptor("defaulted-recipe", null, defaultedSchema,
                    Kind.DISCOVERED_MODULES));
            var entry = registry.find("defaulted-recipe").orElseThrow();

            var chosen = RecipeStart.provideParameters(entry, "{}", Map.of());
            var chosenValue = assertInstanceOf(RecipeChosen.class, chosen,
                    () -> chosen instanceof Refused refused ? refused.reason() + " " + refused.detail()
                            : "the schema default is applied to the chosen parameters");

            assertEquals("{\"count\":50}", chosenValue.params(), "the chosen parameters carry the default");
        }

        @Test
        @DisplayName("validates type arrays, code points, unanchored patterns, JSON equality and object rules")
        void validatesExtendedSchemaKeywords() {
            var schema = "{\"type\":\"object\",\"properties\":{"
                    + "\"maybe\":{\"type\":[\"integer\",\"null\"]},"
                    + "\"code\":{\"type\":\"string\",\"pattern\":\"[a-z]+\"},"
                    + "\"emoji\":{\"type\":\"string\",\"maxLength\":2},"
                    + "\"ratio\":{\"type\":\"number\",\"multipleOf\":0.5,\"exclusiveMinimum\":0,"
                    + "\"exclusiveMaximum\":10},"
                    + "\"tags\":{\"type\":\"array\",\"uniqueItems\":true,\"items\":{\"type\":\"string\"}},"
                    + "\"cfg\":{\"type\":\"object\",\"required\":[\"name\"]},"
                    + "\"closed\":{\"type\":\"object\",\"additionalProperties\":false},"
                    + "\"flag\":{\"const\":null},\"number\":{\"enum\":[1]}},"
                    + "\"additionalProperties\":false}";
            var registry = registry(descriptor("extended-recipe", null, schema, Kind.DISCOVERED_MODULES));
            var entry = registry.find("extended-recipe").orElseThrow();
            var valid = "{\"maybe\":null,\"code\":\"abc-def\",\"emoji\":\"😀😀\",\"ratio\":1.5,"
                    + "\"tags\":[\"a\",\"b\"],\"cfg\":{\"name\":\"x\"},\"closed\":{},\"flag\":null,\"number\":1.0}";
            var validResult = RecipeStart.provideParameters(entry, valid, Map.of());
            var validChosen = assertInstanceOf(RecipeChosen.class, validResult,
                    () -> validResult instanceof Refused refused ? refused.reason() + " " + refused.detail()
                            : "the valid extended parameters are accepted");
            var wrongType = RecipeStart.provideParameters(entry, "{\"maybe\":\"x\"}", Map.of());
            var badPattern = RecipeStart.provideParameters(entry, "{\"code\":\"123\"}", Map.of());
            var longCode = RecipeStart.provideParameters(entry, "{\"emoji\":\"abc\"}", Map.of());
            var badMultiple = RecipeStart.provideParameters(entry, "{\"ratio\":0.3}", Map.of());
            var duplicate = RecipeStart.provideParameters(entry, "{\"tags\":[\"a\",\"a\"]}", Map.of());
            var missingRequired = RecipeStart.provideParameters(entry, "{\"cfg\":{}}", Map.of());
            var undeclared = RecipeStart.provideParameters(entry, "{\"closed\":{\"x\":1}}", Map.of());
            var badConst = RecipeStart.provideParameters(entry, "{\"flag\":true}", Map.of());
            var badEnum = RecipeStart.provideParameters(entry, "{\"number\":2}", Map.of());
            var badItem = RecipeStart.provideParameters(entry, "{\"tags\":[1]}", Map.of());

            assertAll(
                    () -> assertEquals("extended-recipe", validChosen.recipeKey(),
                            "the valid extended parameters are accepted"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, wrongType, "wrong type is refused").reason(),
                            "a type array refuses an unmatched type"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, badPattern, "pattern mismatch is refused").reason(),
                            "an unanchored pattern applies find semantics"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, longCode, "long code point value is refused").reason(),
                            "maxLength counts Unicode code points"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, badMultiple, "non-multiple value is refused").reason(),
                            "multipleOf refuses a non-multiple value"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, duplicate, "duplicate array item is refused").reason(),
                            "uniqueItems refuses duplicate items"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, missingRequired,
                                    "missing required parameter is refused").reason(),
                            "required is checked without a properties map"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, undeclared,
                                    "undeclared nested key is refused").reason(),
                            "additionalProperties false holds without properties"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, badConst, "const null mismatch is refused").reason(),
                            "const null refuses a non-null value"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, badEnum, "numeric enum mismatch is refused").reason(),
                            "enum compares numbers by mathematical value"),
                    () -> assertTrue(assertInstanceOf(Refused.class, badItem, "invalid array item is refused")
                                    .detail().contains("/recipe_params/tags/0"),
                            "the nested pointer names the array element"));
        }

        @Test
        @DisplayName("refuses non-empty parameters for a recipe without a parameters schema")
        void parameterlessRecipeRefusesParameters() {
            var registry = registry(descriptor("plain-recipe", null, null, Kind.DISCOVERED_MODULES));
            var entry = registry.find("plain-recipe").orElseThrow();

            var refused = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(entry, "{\"x\":1}", Map.of()),
                    "a parameterless recipe refuses parameters");
            var empty = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(entry, "{}", Map.of()),
                    "empty parameters are accepted without a schema");
            var absent = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(entry, null, Map.of()),
                    "absent parameters are accepted without a schema");

            assertAll(
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS, refused.reason(),
                            "non-empty parameters on a parameterless recipe are invalid"),
                    () -> assertEquals("{}", empty.params(), "empty parameters stay empty"),
                    () -> assertEquals("{}", absent.params(), "absent parameters become an empty object"));
        }

        @Test
        @DisplayName("applies nested defaults and refuses optionless item schemas")
        void appliesNestedDefaultsAndItemOptions() {
            var defaultsSchema = "{\"type\":\"object\",\"properties\":{"
                    + "\"nested\":{\"type\":\"object\",\"properties\":{\"x\":{\"type\":\"string\","
                    + "\"default\":\"d\"}}},"
                    + "\"flag\":{\"type\":\"boolean\",\"default\":true},"
                    + "\"text\":{\"type\":\"string\",\"default\":\"s\"},"
                    + "\"items\":{\"type\":\"array\",\"default\":[\"a\"]},"
                    + "\"nothing\":{\"type\":\"null\",\"default\":null}},"
                    + "\"additionalProperties\":false}";
            var defaultsEntry = registry(descriptor("defaults-recipe", null, defaultsSchema,
                    Kind.DISCOVERED_MODULES)).find("defaults-recipe").orElseThrow();
            var defaulted = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(defaultsEntry, "{\"nested\":{}}", Map.of()),
                    "nested defaults are applied to the parameters");

            var itemsSchema = "{\"type\":\"object\",\"properties\":{\"tags\":{\"type\":\"array\","
                    + "\"items\":{\"type\":\"string\",\"x-pm-options\":\"tags\"}}},"
                    + "\"additionalProperties\":false}";
            var itemsEntry = registry(descriptor("items-recipe", null, itemsSchema,
                    Kind.DISCOVERED_MODULES)).find("items-recipe").orElseThrow();
            var itemsNoOption = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(itemsEntry, "{}", Map.of()),
                    "an optionless item schema refuses the recipe");

            assertAll(
                    () -> assertTrue(defaulted.params().contains("\"nested\":{\"x\":\"d\"}"),
                            "the nested string default is applied"),
                    () -> assertTrue(defaulted.params().contains("\"flag\":true"),
                            "the boolean default is applied"),
                    () -> assertTrue(defaulted.params().contains("\"text\":\"s\""),
                            "the string default is applied"),
                    () -> assertTrue(defaulted.params().contains("\"items\":[\"a\"]"),
                            "the array default is applied"),
                    () -> assertTrue(defaulted.params().contains("\"nothing\":null"),
                            "the null default is applied"),
                    () -> assertEquals(RecipeStart.PARAMETER_NO_OPTION, itemsNoOption.reason(),
                            "the optionless item schema carries parameter_no_option"),
                    () -> assertTrue(itemsNoOption.detail().contains("tags"),
                            "the optionless item refusal names the parameter"));
        }

        @Test
        @DisplayName("validates object bounds, additional properties and length limits")
        void validatesObjectBoundsAndLimits() {
            var boundsSchema = "{\"type\":\"object\",\"minProperties\":1,\"maxProperties\":1,"
                    + "\"additionalProperties\":true}";
            var boundsEntry = registry(descriptor("bounds-recipe", null, boundsSchema,
                    Kind.DISCOVERED_MODULES)).find("bounds-recipe").orElseThrow();
            var tooFew = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(boundsEntry, "{}", Map.of()),
                    "an object below minProperties is refused");
            var tooMany = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(boundsEntry, "{\"a\":1,\"b\":2}", Map.of()),
                    "an object above maxProperties is refused");
            var withinBounds = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(boundsEntry, "{\"a\":1}", Map.of()),
                    "an object within bounds is accepted");

            var additionalSchema = "{\"type\":\"object\",\"additionalProperties\":{\"type\":\"string\"}}";
            var additionalEntry = registry(descriptor("additional-recipe", null, additionalSchema,
                    Kind.DISCOVERED_MODULES)).find("additional-recipe").orElseThrow();
            var badAdditional = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(additionalEntry, "{\"extra\":1}", Map.of()),
                    "an additional property of the wrong type is refused");
            var goodAdditional = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(additionalEntry, "{\"extra\":\"ok\"}", Map.of()),
                    "an additional property of the right type is accepted");

            var limitsSchema = "{\"type\":\"object\",\"properties\":{"
                    + "\"short\":{\"type\":\"string\",\"minLength\":2},"
                    + "\"long\":{\"type\":\"string\",\"maxLength\":2},"
                    + "\"few\":{\"type\":\"array\",\"minItems\":2},"
                    + "\"many\":{\"type\":\"array\",\"maxItems\":1},"
                    + "\"validArray\":{\"type\":\"array\"}},\"additionalProperties\":false}";
            var limitsEntry = registry(descriptor("limits-recipe", null, limitsSchema,
                    Kind.DISCOVERED_MODULES)).find("limits-recipe").orElseThrow();
            var tooShort = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(limitsEntry, "{\"short\":\"x\"}", Map.of()),
                    "a string below minLength is refused");
            var tooLong = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(limitsEntry, "{\"long\":\"abc\"}", Map.of()),
                    "a string above maxLength is refused");
            var tooFewItems = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(limitsEntry, "{\"few\":[\"a\"]}", Map.of()),
                    "an array below minItems is refused");
            var tooManyItems = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(limitsEntry, "{\"many\":[\"a\",\"b\"]}", Map.of()),
                    "an array above maxItems is refused");
            var unconstrainedArray = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(limitsEntry, "{\"validArray\":[\"a\"]}", Map.of()),
                    "an array without items schema is accepted");

            assertAll(
                    () -> assertTrue(tooFew.detail().contains("minProperties"),
                            "the minProperties refusal names its rule"),
                    () -> assertTrue(tooMany.detail().contains("maxProperties"),
                            "the maxProperties refusal names its rule"),
                    () -> assertEquals("bounds-recipe", withinBounds.recipeKey(),
                            "an object within its bounds is accepted"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS, badAdditional.reason(),
                            "a wrong additional property is invalid_link_args"),
                    () -> assertEquals("additional-recipe", goodAdditional.recipeKey(),
                            "a valid additional property is accepted"),
                    () -> assertTrue(tooShort.detail().contains("minLength"),
                            "the minLength refusal names its rule"),
                    () -> assertTrue(tooLong.detail().contains("maxLength"),
                            "the maxLength refusal names its rule"),
                    () -> assertTrue(tooFewItems.detail().contains("minItems"),
                            "the minItems refusal names its rule"),
                    () -> assertTrue(tooManyItems.detail().contains("maxItems"),
                            "the maxItems refusal names its rule"),
                    () -> assertEquals("limits-recipe", unconstrainedArray.recipeKey(),
                            "an array without items schema is accepted"));
        }

        @Test
        @DisplayName("validates number bounds")
        void validatesNumberBounds() {
            var numberSchema = "{\"type\":\"object\",\"properties\":{"
                    + "\"low\":{\"type\":\"number\",\"minimum\":1},"
                    + "\"high\":{\"type\":\"number\",\"maximum\":5},"
                    + "\"above\":{\"type\":\"number\",\"exclusiveMinimum\":1},"
                    + "\"below\":{\"type\":\"number\",\"exclusiveMaximum\":5}},"
                    + "\"additionalProperties\":false}";
            var numberEntry = registry(descriptor("number-recipe", null, numberSchema,
                    Kind.DISCOVERED_MODULES)).find("number-recipe").orElseThrow();
            var belowMinimum = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(numberEntry, "{\"low\":0}", Map.of()),
                    "a number below minimum is refused");
            var aboveMaximum = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(numberEntry, "{\"high\":6}", Map.of()),
                    "a number above maximum is refused");
            var atExclusiveMinimum = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(numberEntry, "{\"above\":1}", Map.of()),
                    "a number at exclusiveMinimum is refused");
            var atExclusiveMaximum = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(numberEntry, "{\"below\":5}", Map.of()),
                    "a number at exclusiveMaximum is refused");
            var withinNumbers = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(numberEntry, "{\"low\":1,\"high\":5,\"above\":2,\"below\":4}",
                            Map.of()),
                    "numbers within their bounds are accepted");

            assertAll(
                    () -> assertTrue(belowMinimum.detail().contains("minimum"),
                            "the minimum refusal names its rule"),
                    () -> assertTrue(aboveMaximum.detail().contains("maximum"),
                            "the maximum refusal names its rule"),
                    () -> assertTrue(atExclusiveMinimum.detail().contains("exclusiveMinimum"),
                            "the exclusiveMinimum refusal names its rule"),
                    () -> assertTrue(atExclusiveMaximum.detail().contains("exclusiveMaximum"),
                            "the exclusiveMaximum refusal names its rule"),
                    () -> assertEquals("number-recipe", withinNumbers.recipeKey(),
                            "numbers within their bounds are accepted"));
        }

        @Test
        @DisplayName("validates boolean types and JSON equality for const and enum")
        void validatesBooleanTypesAndJsonEquality() {
            var equalitySchema = "{\"type\":\"object\",\"properties\":{"
                    + "\"b\":{\"type\":\"boolean\"},"
                    + "\"obj\":{\"const\":{\"a\":1}},"
                    + "\"arr\":{\"const\":[1,2]},"
                    + "\"enumObj\":{\"enum\":[{\"k\":1}]}},\"additionalProperties\":false}";
            var equalityEntry = registry(descriptor("equality-recipe", null, equalitySchema,
                    Kind.DISCOVERED_MODULES)).find("equality-recipe").orElseThrow();
            var equalValues = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(equalityEntry,
                            "{\"b\":true,\"obj\":{\"a\":1},\"arr\":[1,2],\"enumObj\":{\"k\":1}}", Map.of()),
                    "equal objects, arrays and booleans are accepted");
            var wrongBoolean = RecipeStart.provideParameters(equalityEntry, "{\"b\":\"true\"}", Map.of());
            var wrongObjectValue = RecipeStart.provideParameters(equalityEntry, "{\"obj\":{\"a\":2}}", Map.of());
            var missingObjectKey = RecipeStart.provideParameters(equalityEntry, "{\"obj\":{\"b\":1}}", Map.of());
            var shortObject = RecipeStart.provideParameters(equalityEntry, "{\"obj\":{}}", Map.of());
            var shortArray = RecipeStart.provideParameters(equalityEntry, "{\"arr\":[1]}", Map.of());
            var wrongArrayElement = RecipeStart.provideParameters(equalityEntry, "{\"arr\":[1,3]}", Map.of());
            var wrongEnumObject = RecipeStart.provideParameters(equalityEntry, "{\"enumObj\":{\"k\":2}}", Map.of());

            assertAll(
                    () -> assertEquals("equality-recipe", equalValues.recipeKey(),
                            "equal objects, arrays and booleans are accepted"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, wrongBoolean, "a non-boolean is refused").reason(),
                            "a non-boolean value is invalid_link_args"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, wrongObjectValue,
                                    "a wrong object value is refused").reason(),
                            "a wrong object const is invalid_link_args"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, missingObjectKey,
                                    "a missing object key is refused").reason(),
                            "a missing const key is invalid_link_args"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, shortObject, "a short object is refused").reason(),
                            "a shorter object const is invalid_link_args"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, shortArray, "a short array is refused").reason(),
                            "a shorter array const is invalid_link_args"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, wrongArrayElement,
                                    "a wrong array element is refused").reason(),
                            "a wrong array const element is invalid_link_args"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, wrongEnumObject,
                                    "a wrong enum object is refused").reason(),
                            "a wrong enum object is invalid_link_args"));
        }

        @Test
        @DisplayName("enforces root enum and applies defaults inside arrays and additional objects")
        void enforcesRootEnumAndAppliesDeepDefaults() {
            var rootSchema = "{\"type\":\"object\",\"enum\":[{\"mode\":\"safe\"}],"
                    + "\"properties\":{\"mode\":{\"type\":\"string\"}},\"additionalProperties\":false}";
            var rootEntry = registry(descriptor("root-enum", null, rootSchema, Kind.DISCOVERED_MODULES))
                    .find("root-enum").orElseThrow();
            var excluded = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(rootEntry, "{\"mode\":\"other\"}", Map.of()),
                    "a root enum excludes another parameter object");
            var included = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(rootEntry, "{\"mode\":\"safe\"}", Map.of()),
                    "a root enum accepts its declared parameter object");

            var arrayDefaultsSchema = "{\"type\":\"object\",\"properties\":{\"items\":{\"type\":\"array\","
                    + "\"items\":{\"type\":\"object\",\"properties\":{\"mode\":{\"type\":\"string\","
                    + "\"default\":\"safe\"}},\"required\":[\"mode\"]}}},\"additionalProperties\":false}";
            var arrayEntry = registry(descriptor("array-defaults", null, arrayDefaultsSchema,
                    Kind.DISCOVERED_MODULES)).find("array-defaults").orElseThrow();
            var withArrayDefaults = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(arrayEntry, "{\"items\":[{}]}", Map.of()),
                    "defaults inside array item objects are applied");

            var additionalDefaultsSchema = "{\"type\":\"object\",\"additionalProperties\":{\"type\":\"object\","
                    + "\"properties\":{\"mode\":{\"type\":\"string\",\"default\":\"safe\"}},"
                    + "\"required\":[\"mode\"]}}";
            var additionalEntry = registry(descriptor("additional-defaults", null, additionalDefaultsSchema,
                    Kind.DISCOVERED_MODULES)).find("additional-defaults").orElseThrow();
            var withAdditionalDefaults = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(additionalEntry, "{\"extra\":{}}", Map.of()),
                    "defaults inside additional property objects are applied");

            var explicitNullSchema = "{\"type\":\"object\",\"properties\":{\"value\":{\"type\":[\"string\",\"null\"],"
                    + "\"default\":\"x\"}},\"additionalProperties\":false}";
            var nullEntry = registry(descriptor("explicit-null", null, explicitNullSchema,
                    Kind.DISCOVERED_MODULES)).find("explicit-null").orElseThrow();
            var explicitNull = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(nullEntry, "{\"value\":null}", Map.of()),
                    "an explicit null parameter is preserved");

            assertAll(
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS, excluded.reason(),
                            "a value outside the root enum is invalid_link_args"),
                    () -> assertEquals("root-enum", included.recipeKey(), "a root enum match is accepted"),
                    () -> assertTrue(withArrayDefaults.params().contains("\"mode\":\"safe\""),
                            "the array item default is applied"),
                    () -> assertTrue(withAdditionalDefaults.params().contains("\"extra\":{\"mode\":\"safe\"}"),
                            "the additional property default is applied"),
                    () -> assertTrue(explicitNull.params().contains("\"value\":null"),
                            "the explicit null parameter is preserved"));
        }

        @Test
        @DisplayName("checks additionalProperties options and compares bounds without int overflow")
        void checksAdditionalOptionsAndLargeBounds() {
            var additionalOptionsSchema = "{\"type\":\"object\",\"additionalProperties\":{\"type\":\"string\","
                    + "\"x-pm-options\":\"modules\"}}";
            var additionalEntry = registry(descriptor("additional-options", null, additionalOptionsSchema,
                    Kind.DISCOVERED_MODULES)).find("additional-options").orElseThrow();
            var optionless = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(additionalEntry, "{}", Map.of()),
                    "additionalProperties options are checked without extras");
            var withOptions = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(additionalEntry, "{}", Map.of("modules", List.of("pm-core"))),
                    "nonempty additionalProperties options accept an empty object");

            var nonStringSchema = "{\"type\":\"object\",\"properties\":{\"choice\":{\"type\":[\"string\",\"integer\"],"
                    + "\"enum\":[\"pm-core\",1],\"x-pm-options\":\"modules\"}},\"required\":[\"choice\"],"
                    + "\"additionalProperties\":false}";
            var nonStringEntry = registry(descriptor("non-string-option", null, nonStringSchema,
                    Kind.DISCOVERED_MODULES)).find("non-string-option").orElseThrow();
            var nonString = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(nonStringEntry, "{\"choice\":1}",
                            Map.of("modules", List.of("pm-core"))),
                    "a non-string option value is refused");
            var stringChoice = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(nonStringEntry, "{\"choice\":\"pm-core\"}",
                            Map.of("modules", List.of("pm-core"))),
                    "a resolved string option value is accepted");

            var boundsSchema = "{\"type\":\"object\",\"properties\":{"
                    + "\"arr\":{\"type\":\"array\",\"minItems\":2147483648},"
                    + "\"str\":{\"type\":\"string\",\"minLength\":0,\"maxLength\":2147483648}},"
                    + "\"additionalProperties\":false}";
            var boundsEntry = registry(descriptor("large-bounds", null, boundsSchema, Kind.DISCOVERED_MODULES))
                    .find("large-bounds").orElseThrow();
            var emptyArray = assertInstanceOf(Refused.class,
                    RecipeStart.provideParameters(boundsEntry, "{\"arr\":[]}", Map.of()),
                    "a large minItems bound refuses an empty array");
            var boundedString = assertInstanceOf(RecipeChosen.class,
                    RecipeStart.provideParameters(boundsEntry, "{\"str\":\"x\"}", Map.of()),
                    "a large maxLength bound accepts a short string");

            assertAll(
                    () -> assertEquals(RecipeStart.PARAMETER_NO_OPTION, optionless.reason(),
                            "the additional optionless schema is refused"),
                    () -> assertTrue(optionless.detail().contains("modules"),
                            "the optionless refusal names the option set"),
                    () -> assertEquals("additional-options", withOptions.recipeKey(),
                            "the additional option set accepts an empty object"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS, nonString.reason(),
                            "the non-string option value is invalid_link_args"),
                    () -> assertEquals("non-string-option", stringChoice.recipeKey(),
                            "the resolved string option value is accepted"),
                    () -> assertTrue(emptyArray.detail().contains("2147483648"),
                            "the minItems refusal keeps the large bound"),
                    () -> assertEquals("large-bounds", boundedString.recipeKey(),
                            "the large maxLength bound accepts the short string"));
        }

        @Test
        @DisplayName("covers every codec-supported schema keyword with a validation outcome")
        void coversEverySupportedSchemaKeyword() {
            record Case(String schema, String params, boolean refused) {
            }
            var cases = new LinkedHashMap<String, Case>();
            cases.put("$schema", new Case("{\"type\":\"object\",\"$schema\":\"s\"}", "{}", false));
            cases.put("$id", new Case("{\"type\":\"object\",\"$id\":\"i\"}", "{}", false));
            cases.put("$comment", new Case("{\"type\":\"object\",\"$comment\":\"c\"}", "{}", false));
            cases.put("title", new Case("{\"type\":\"object\",\"title\":\"T\"}", "{}", false));
            cases.put("description", new Case("{\"type\":\"object\",\"description\":\"D\"}", "{}", false));
            cases.put("default", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"string\","
                    + "\"default\":\"x\"}},\"additionalProperties\":false}", "{}", false));
            cases.put("deprecated", new Case("{\"type\":\"object\",\"deprecated\":true}", "{}", false));
            cases.put("readOnly", new Case("{\"type\":\"object\",\"readOnly\":false}", "{}", false));
            cases.put("writeOnly", new Case("{\"type\":\"object\",\"writeOnly\":false}", "{}", false));
            cases.put("examples", new Case("{\"type\":\"object\",\"examples\":[]}", "{}", false));
            cases.put("x-pm-options", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"string\","
                    + "\"x-pm-options\":\"opts\"}},\"additionalProperties\":false}", "{}", true));
            cases.put("type", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"string\"}},"
                    + "\"additionalProperties\":false}", "{\"p\":1}", true));
            cases.put("properties", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"string\"}},"
                    + "\"additionalProperties\":false}", "{\"p\":1}", true));
            cases.put("required", new Case("{\"type\":\"object\",\"required\":[\"p\"],"
                    + "\"properties\":{\"p\":{\"type\":\"string\"}},\"additionalProperties\":false}", "{}", true));
            cases.put("additionalProperties", new Case("{\"type\":\"object\",\"additionalProperties\":false}",
                    "{\"x\":1}", true));
            cases.put("minProperties", new Case("{\"type\":\"object\",\"minProperties\":1}", "{}", true));
            cases.put("maxProperties", new Case("{\"type\":\"object\",\"maxProperties\":0}", "{\"a\":1}", true));
            cases.put("items", new Case("{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"array\","
                    + "\"items\":{\"type\":\"string\"}}},\"additionalProperties\":false}", "{\"a\":[1]}", true));
            cases.put("minItems", new Case("{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"array\","
                    + "\"minItems\":1}},\"additionalProperties\":false}", "{\"a\":[]}", true));
            cases.put("maxItems", new Case("{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"array\","
                    + "\"maxItems\":1}},\"additionalProperties\":false}", "{\"a\":[1,2]}", true));
            cases.put("uniqueItems", new Case("{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"array\","
                    + "\"uniqueItems\":true}},\"additionalProperties\":false}", "{\"a\":[1,1]}", true));
            cases.put("const", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"const\":\"a\"}},"
                    + "\"additionalProperties\":false}", "{\"p\":\"b\"}", true));
            cases.put("enum", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"enum\":[\"a\"]}},"
                    + "\"additionalProperties\":false}", "{\"p\":\"b\"}", true));
            cases.put("minLength", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"string\","
                    + "\"minLength\":2}},\"additionalProperties\":false}", "{\"p\":\"x\"}", true));
            cases.put("maxLength", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"string\","
                    + "\"maxLength\":1}},\"additionalProperties\":false}", "{\"p\":\"xx\"}", true));
            cases.put("pattern", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"string\","
                    + "\"pattern\":\"[a-z]+\"}},\"additionalProperties\":false}", "{\"p\":\"1\"}", true));
            cases.put("minimum", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"number\","
                    + "\"minimum\":1}},\"additionalProperties\":false}", "{\"p\":0}", true));
            cases.put("maximum", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"number\","
                    + "\"maximum\":1}},\"additionalProperties\":false}", "{\"p\":2}", true));
            cases.put("exclusiveMinimum", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"number\","
                    + "\"exclusiveMinimum\":1}},\"additionalProperties\":false}", "{\"p\":1}", true));
            cases.put("exclusiveMaximum", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"number\","
                    + "\"exclusiveMaximum\":1}},\"additionalProperties\":false}", "{\"p\":1}", true));
            cases.put("multipleOf", new Case("{\"type\":\"object\",\"properties\":{\"p\":{\"type\":\"number\","
                    + "\"multipleOf\":2}},\"additionalProperties\":false}", "{\"p\":3}", true));

            assertEquals(cases.keySet(), RecipeDescriptorCodec.supportedSchemaKeywords(), "the cases cover every codec schema keyword");
            for (var entry : cases.entrySet()) {
                var descriptor = descriptor("keyword-case", null, entry.getValue().schema(), Kind.DISCOVERED_MODULES);
                var recipe = registry(descriptor).find("keyword-case").orElseThrow();
                var result = RecipeStart.provideParameters(recipe, entry.getValue().params(), Map.of());
                assertEquals(entry.getValue().refused(), result instanceof Refused,
                        "each keyword validates its declared outcome");
            }
        }

        @Test
        @DisplayName("refuses malformed parameter JSON, non-objects and duplicate members")
        void refusesMalformedParameterJson() {
            var schema = "{\"type\":\"object\",\"additionalProperties\":true}";
            var entry = registry(descriptor("json-recipe", null, schema, Kind.DISCOVERED_MODULES))
                    .find("json-recipe").orElseThrow();
            var empty = RecipeStart.provideParameters(entry, "", Map.of());
            var trailing = RecipeStart.provideParameters(entry, "{} 1", Map.of());
            var broken = RecipeStart.provideParameters(entry, "{bad", Map.of());
            var duplicate = RecipeStart.provideParameters(entry, "{\"a\":1,\"a\":2}", Map.of());
            var nonObject = RecipeStart.provideParameters(entry, "[]", Map.of());
            var parameterless = registry(descriptor("plain-json", null, null, Kind.DISCOVERED_MODULES))
                    .find("plain-json").orElseThrow();
            var badParameterless = RecipeStart.provideParameters(parameterless, "{", Map.of());

            assertAll(
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, empty, "empty JSON is refused").reason(),
                            "empty JSON parameters are invalid_link_args"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, trailing, "trailing content is refused").reason(),
                            "trailing JSON content is invalid_link_args"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, broken, "broken JSON is refused").reason(),
                            "broken JSON parameters are invalid_link_args"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, duplicate, "duplicate members are refused").reason(),
                            "duplicate JSON members are invalid_link_args"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, nonObject, "a non-object JSON is refused").reason(),
                            "non-object JSON parameters are invalid_link_args"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            assertInstanceOf(Refused.class, badParameterless,
                                    "broken JSON on a parameterless recipe is refused").reason(),
                            "broken parameterless JSON is invalid_link_args"));
        }
    }

    @Test
    @DisplayName("rejects missing values in the creation port request and outcomes")
    void rejectsMissingPortValues() {
        var entry = new EntryId("ent-0123456789abcdef");
        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> new RecipePlanCreationPort.Request(null, "key", "{}", "plan-1", "title"),
                        "a null entry id is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new RecipePlanCreationPort.Request(entry, null, "{}", "plan-1", "title"),
                        "a null recipe key is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new RecipePlanCreationPort.Request(entry, "key", null, "plan-1", "title"),
                        "null params are refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new RecipePlanCreationPort.Request(entry, "key", "{}", null, "title"),
                        "a null plan id is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new RecipePlanCreationPort.Request(entry, "key", "{}", "plan-1", null),
                        "a null title is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new RecipePlanCreationPort.Created(null),
                        "a null created plan id is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new RecipePlanCreationPort.Refused(null, null),
                        "a null refused reason is refused"));
    }

    @Nested
    @DisplayName("Creation re-check")
    class Creation {

        private static final EntryId ENTRY = new EntryId("ent-0123456789abcdef");

        private CreateInput input(String key, String digest, String params, PlanLocationPort location,
                StartGate.Decision gate, String title) {
            return CreateInput.builder().entryId(ENTRY).recipeKey(key).recipeDigest(digest).params(params)
                    .title(title).at(AT).planLocation(location).gate(gate).optionLists(Map.of())
                    .activeDomains(Set.of()).build();
        }

        @Test
        @DisplayName("refuses a domain recipe whose domain is not active and accepts it when active")
        void offeredByActiveDomain() {
            var descriptor = descriptor("domain-recipe", "pm-dev-java", null, Kind.DISCOVERED_MODULES);
            var registry = registry(descriptor);
            var entry = registry.find("domain-recipe").orElseThrow();
            var planId = RecipeStart.planId("domain-recipe", AT);
            var title = Generators.letterStrings(5, 30).next();

            RecipePlanCreationPort refusalPort = createMock(RecipePlanCreationPort.class);
            replay(refusalPort);
            var refused = RecipeStart.create(CreateInput.builder().entryId(ENTRY).recipeKey("domain-recipe")
                    .recipeDigest(RecipeStart.digest(entry)).params("{}").title(title).at(AT)
                    .planLocation(createMock(PlanLocationPort.class)).gate(new StartGate.Ready()).optionLists(Map.of())
                    .activeDomains(Set.of()).build(), registry, refusalPort);

            PlanLocationPort location = createMock(PlanLocationPort.class);
            RecipePlanCreationPort port = createMock(RecipePlanCreationPort.class);
            expect(location.locate(planId)).andReturn(PlanLocationPort.Location.FREE);
            expect(port.create(EasyMock.anyObject(RecipePlanCreationPort.Request.class)))
                    .andReturn(new RecipePlanCreationPort.Created(planId));
            replay(location, port);
            var accepted = RecipeStart.create(CreateInput.builder().entryId(ENTRY).recipeKey("domain-recipe")
                    .recipeDigest(RecipeStart.digest(entry)).params("{}").title(title).at(AT)
                    .planLocation(location).gate(new StartGate.Ready()).optionLists(Map.of())
                    .activeDomains(Set.of("pm-dev-java")).build(), registry, port);

            verify(port);
            assertAll(
                    () -> assertInstanceOf(RecipeStart.CreationRefused.class, refused,
                            "an inactive domain recipe is refused"),
                    () -> assertEquals(RecipeStart.RECIPE_GONE,
                            ((RecipeStart.CreationRefused) refused).reason(),
                            "an inactive domain recipe is refused as gone"),
                    () -> assertInstanceOf(RecipeStart.Created.class, accepted,
                            "an active domain recipe is created"));
        }

        @Test
        @DisplayName("refuses an empty, multi-line or over-long title without touching the location or the port")
        void refusesInvalidTitle() {
            var descriptor = descriptor("code-review", null, null, Kind.DISCOVERED_MODULES);
            var registry = registry(descriptor);
            var entry = registry.find("code-review").orElseThrow();
            PlanLocationPort location = createMock(PlanLocationPort.class);
            RecipePlanCreationPort port = createMock(RecipePlanCreationPort.class);
            replay(location, port);

            var empty = RecipeStart.create(input("code-review", RecipeStart.digest(entry), "{}", location,
                    new StartGate.Ready(), " "), registry, port);
            var multiline = RecipeStart.create(input("code-review", RecipeStart.digest(entry), "{}", location,
                    new StartGate.Ready(), "one\ntwo"), registry, port);
            var longTitle = RecipeStart.create(input("code-review", RecipeStart.digest(entry), "{}", location,
                    new StartGate.Ready(), "a".repeat(RecipeStart.MAX_TITLE_LENGTH + 1)), registry, port);

            assertAll(
                    () -> assertEquals(RecipeStart.INVALID_TITLE,
                            ((RecipeStart.CreationRefused) empty).reason(),
                            "an empty title is invalid_title"),
                    () -> assertEquals(RecipeStart.INVALID_TITLE,
                            ((RecipeStart.CreationRefused) multiline).reason(),
                            "a multi-line title is invalid_title"),
                    () -> assertEquals(RecipeStart.INVALID_TITLE,
                            ((RecipeStart.CreationRefused) longTitle).reason(),
                            "a title of 201 characters is invalid_title"));
        }

        @Test
        @DisplayName("hands an unchanged start over through the port once with the derived plan id")
        void unchangedStartHandsOverOnce() {
            var descriptor = descriptor("code-review", null, null, Kind.DISCOVERED_MODULES);
            var registry = registry(descriptor);
            var entry = registry.find("code-review").orElseThrow();
            var planId = RecipeStart.planId("code-review", AT);
            var title = Generators.letterStrings(5, 30).next();
            PlanLocationPort location = createMock(PlanLocationPort.class);
            RecipePlanCreationPort port = createMock(RecipePlanCreationPort.class);
            Capture<RecipePlanCreationPort.Request> captured = newCapture();
            expect(location.locate(planId)).andReturn(PlanLocationPort.Location.FREE);
            expect(port.create(capture(captured))).andReturn(new RecipePlanCreationPort.Created(planId));
            replay(location, port);

            var result = RecipeStart.create(input("code-review", RecipeStart.digest(entry), "{}", location,
                    new StartGate.Ready(), title), registry, port);

            var created = assertInstanceOf(RecipeStart.Created.class, result, "the start creates the plan");
            verify(location, port);
            assertAll(
                    () -> assertEquals(planId, created.planId(), "the created plan carries the derived id"),
                    () -> assertEquals(planId, captured.getValue().planId(), "the port gets the derived id"),
                    () -> assertEquals("code-review", captured.getValue().recipeKey(), "the port gets the key"),
                    () -> assertEquals(title, captured.getValue().title(), "the port gets the operator's title"),
                    () -> assertEquals(ENTRY, captured.getValue().entryId(), "the port gets the entry id"));
        }

        @Test
        @DisplayName("refuses a recipe gone or changed, a taken id and a closed gate without calling the port")
        void refusalsDoNotCallPort() {
            var descriptor = descriptor("code-review", null, null, Kind.DISCOVERED_MODULES);
            var current = registry(descriptor);
            var entry = current.find("code-review").orElseThrow();
            var planId = RecipeStart.planId("code-review", AT);

            RecipePlanCreationPort port = createMock(RecipePlanCreationPort.class);
            replay(port);
            PlanLocationPort location = createMock(PlanLocationPort.class);
            replay(location);
            var gone = RecipeStart.create(input("code-review", "digest", "{}", location, new StartGate.Ready(),
                    "title"), registry(descriptor("other", null, null, Kind.DISCOVERED_MODULES)), port);
            var changed = RecipeStart.create(input("code-review", RecipeStart.digest(entry), "{}", location,
                    new StartGate.Ready(), "title"), registry(descriptor, "a changed workflow"), port);
            var changedDescriptor = RecipeStart.create(input("code-review", RecipeStart.digest(entry), "{}", location,
                    new StartGate.Ready(), "title"), registry(descriptor("code-review", null, null,
                    Kind.DISCOVERED_MODULES, Scope.CODEBASE_WIDE)), port);

            PlanLocationPort takenLocation = createMock(PlanLocationPort.class);
            expect(takenLocation.locate(planId)).andReturn(PlanLocationPort.Location.ARCHIVED);
            replay(takenLocation);
            var taken = RecipeStart.create(input("code-review", RecipeStart.digest(entry), "{}", takenLocation,
                    new StartGate.Ready(), "title"), current, port);

            PlanLocationPort gateLocation = createMock(PlanLocationPort.class);
            expect(gateLocation.locate(planId)).andReturn(PlanLocationPort.Location.FREE);
            replay(gateLocation);
            var gate = RecipeStart.create(input("code-review", RecipeStart.digest(entry), "{}", gateLocation,
                    StartGate.Refused.builder().reason(StartGate.CONFIG_DIRTY)
                            .file(".marshall/config/workflow.json").build(), "title"), current, port);

            verify(port);
            assertAll(
                    () -> assertInstanceOf(RecipeStart.CreationRefused.class, gone, "a gone recipe is refused"),
                    () -> assertEquals(RecipeStart.RECIPE_GONE, ((RecipeStart.CreationRefused) gone).reason(),
                            "a gone recipe names recipe_gone"),
                    () -> assertInstanceOf(RecipeStart.CreationRefused.class, changed, "a changed recipe is refused"),
                    () -> assertEquals(RecipeStart.RECIPE_CHANGED, ((RecipeStart.CreationRefused) changed).reason(),
                            "a changed recipe names recipe_changed"),
                    () -> assertEquals(RecipeStart.RECIPE_CHANGED,
                            ((RecipeStart.CreationRefused) changedDescriptor).reason(),
                            "a descriptor-only change names recipe_changed"),
                    () -> assertEquals(RecipeStart.PLAN_ID_TAKEN,
                            ((RecipeStart.CreationRefused) taken).reason(), "a taken id names plan_id_taken"),
                    () -> assertEquals(planId + ": archived", ((RecipeStart.CreationRefused) taken).detail(),
                            "a taken id names where it was found"),
                    () -> assertEquals(StartGate.CONFIG_DIRTY,
                            ((RecipeStart.CreationRefused) gate).reason(), "a closed gate keeps its reason"),
                    () -> assertTrue(((RecipeStart.CreationRefused) gate).detail()
                                    .contains(".marshall/config/workflow.json"),
                            "the gate refusal keeps its file detail"));
        }

        @Test
        @DisplayName("refuses invalid parameters at creation without calling the port")
        void refusesInvalidParametersAtCreation() {
            var descriptor = descriptor("code-review", null, PARAMETERS_SCHEMA, Kind.DISCOVERED_MODULES);
            var registry = registry(descriptor);
            var entry = registry.find("code-review").orElseThrow();
            var planId = RecipeStart.planId("code-review", AT);
            PlanLocationPort location = createMock(PlanLocationPort.class);
            RecipePlanCreationPort port = createMock(RecipePlanCreationPort.class);
            expect(location.locate(planId)).andReturn(PlanLocationPort.Location.FREE).times(2);
            replay(location, port);

            var missing = RecipeStart.create(input("code-review", RecipeStart.digest(entry), "{}", location,
                    new StartGate.Ready(), "title"), registry, port);
            var undeclared = RecipeStart.create(input("code-review", RecipeStart.digest(entry),
                    "{\"modules\":[\"pm-core\"],\"x\":1}", location, new StartGate.Ready(), "title"), registry, port);

            verify(location, port);
            assertAll(
                    () -> assertInstanceOf(RecipeStart.CreationRefused.class, missing,
                            "missing parameters refuse the creation"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            ((RecipeStart.CreationRefused) missing).reason(),
                            "missing parameters are invalid_link_args"),
                    () -> assertTrue(((RecipeStart.CreationRefused) missing).detail().contains("modules"),
                            "the refusal names the missing parameter"),
                    () -> assertInstanceOf(RecipeStart.CreationRefused.class, undeclared,
                            "undeclared parameters refuse the creation"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            ((RecipeStart.CreationRefused) undeclared).reason(),
                            "undeclared parameters are invalid_link_args"),
                    () -> assertTrue(((RecipeStart.CreationRefused) undeclared).detail().contains("x"),
                            "the refusal names the undeclared parameter"));
        }

        @Test
        @DisplayName("hands the port's refusal back and calls it only once")
        void portRefusalReturned() {
            var descriptor = descriptor("code-review", null, null, Kind.DISCOVERED_MODULES);
            var registry = registry(descriptor);
            var entry = registry.find("code-review").orElseThrow();
            var planId = RecipeStart.planId("code-review", AT);
            PlanLocationPort location = createMock(PlanLocationPort.class);
            RecipePlanCreationPort port = createMock(RecipePlanCreationPort.class);
            expect(location.locate(planId)).andReturn(PlanLocationPort.Location.FREE);
            expect(port.create(EasyMock.anyObject(RecipePlanCreationPort.Request.class)))
                    .andReturn(new RecipePlanCreationPort.Refused("plan_id_taken", planId));
            replay(location, port);

            var result = RecipeStart.create(input("code-review", RecipeStart.digest(entry), "{}", location,
                    new StartGate.Ready(), "title"), registry, port);

            verify(location, port);
            assertAll(
                    () -> assertInstanceOf(RecipeStart.CreationRefused.class, result,
                            "the port refusal becomes a refusal"),
                    () -> assertEquals("plan_id_taken", ((RecipeStart.CreationRefused) result).reason(),
                            "the port refusal keeps its reason"));
        }

        @Test
        @DisplayName("validates schema parameters before handing the creation over")
        void validSchemaParametersHandedOver() {
            var descriptor = descriptor("param-recipe", null, PARAMETERS_SCHEMA, Kind.DISCOVERED_MODULES);
            var registry = registry(descriptor);
            var entry = registry.find("param-recipe").orElseThrow();
            var planId = RecipeStart.planId("param-recipe", AT);
            var params = "{\"modules\":[\"pm-core\"]}";
            PlanLocationPort location = createMock(PlanLocationPort.class);
            RecipePlanCreationPort port = createMock(RecipePlanCreationPort.class);
            Capture<RecipePlanCreationPort.Request> captured = newCapture();
            expect(location.locate(planId)).andReturn(PlanLocationPort.Location.FREE);
            expect(port.create(capture(captured))).andReturn(new RecipePlanCreationPort.Created(planId));
            replay(location, port);

            var result = RecipeStart.create(input("param-recipe", RecipeStart.digest(entry), params, location,
                    new StartGate.Ready(), "title"), registry, port);

            verify(location, port);
            assertAll(
                    () -> assertInstanceOf(RecipeStart.Created.class, result,
                            "valid schema parameters create the plan"),
                    () -> assertEquals(params, captured.getValue().params(),
                            "the validated parameters reach the creation port"));
        }

        @Test
        @DisplayName("refuses non-empty parameters for a parameterless recipe at creation")
        void parameterlessCreationRefusesParameters() {
            var descriptor = descriptor("plain-recipe", null, null, Kind.DISCOVERED_MODULES);
            var registry = registry(descriptor);
            var entry = registry.find("plain-recipe").orElseThrow();
            var planId = RecipeStart.planId("plain-recipe", AT);
            PlanLocationPort location = createMock(PlanLocationPort.class);
            RecipePlanCreationPort port = createMock(RecipePlanCreationPort.class);
            expect(location.locate(planId)).andReturn(PlanLocationPort.Location.FREE);
            replay(location, port);

            var result = RecipeStart.create(input("plain-recipe", RecipeStart.digest(entry), "{\"x\":1}", location,
                    new StartGate.Ready(), "title"), registry, port);

            verify(location, port);
            assertAll(
                    () -> assertInstanceOf(RecipeStart.CreationRefused.class, result,
                            "non-empty parameters create nothing for a recipe"),
                    () -> assertEquals(RecipeStart.INVALID_LINK_ARGS,
                            ((RecipeStart.CreationRefused) result).reason(),
                            "non-empty parameters are invalid_link_args"),
                    () -> assertTrue(((RecipeStart.CreationRefused) result).detail().contains("recipe_params"),
                            "the refusal names the recipe_params member"));
        }
    }
}
