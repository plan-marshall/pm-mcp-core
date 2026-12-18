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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate;
import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate.Granularity;
import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate.Profile;
import de.planmarshall.core.recipe.RecipeDescriptor.Scope;
import de.planmarshall.core.recipe.RecipeDescriptor.TargetHarvester;
import de.planmarshall.core.recipe.RecipeDescriptor.TargetHarvester.Kind;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The recipe descriptor and its codec over {@code recipe-descriptor-v1.schema.json}: a valid descriptor round-trips
 * and validates against the schema, and an unknown member, {@code lane}, {@code skill_uri} and a 38-character key are
 * refused.
 */
@EnableGeneratorController
@DisplayName("Recipe descriptor codec")
class RecipeDescriptorCodecTest {

    // Contract fixtures: the schema resource, its identifier and the descriptor's schema bounds are the closed contract.
    private static final String SCHEMA = "de/planmarshall/core/recipe/recipe-descriptor-v1.schema.json";
    private static final String PARAMETERS_SCHEMA =
            "{\"type\":\"object\",\"properties\":{\"module\":{\"type\":\"string\"}},\"required\":[\"module\"],"
                    + "\"additionalProperties\":false}";
    private static final String RAW_HARVESTER = "{\"kind\":\"discovered_modules\"}";
    private static final String RAW_DELIVERABLE =
            "{\"granularity\":\"per_module\",\"profile\":\"implementation\",\"title_pattern\":\"Fix {module}\","
                    + "\"steps\":[\"implement\"]}";

    private static RecipeDescriptor descriptor(String recipeKey) {
        return RecipeDescriptor.builder()
                .formatVersion(RecipeDescriptor.FORMAT_VERSION)
                .recipeKey(recipeKey)
                .displayName(Generators.letterStrings(3, 30).next())
                .description(Generators.letterStrings(5, 40).next())
                .domain("pm-dev-java-cui")
                .scope(Scope.MODULE)
                .defaultChangeType("tech_debt")
                .parametersSchema(PARAMETERS_SCHEMA)
                .prTitleTemplate("feat(recipe): " + Generators.letterStrings(3, 30).next())
                .targetHarvester(new TargetHarvester(Kind.DISCOVERED_MODULES, null))
                .deliverableTemplate(DeliverableTemplate.builder().granularity(Granularity.PER_MODULE)
                        .profile(Profile.IMPLEMENTATION).titlePattern("Fix {module}")
                        .steps(List.of("implement", "test")).build())
                .build();
    }

    @Test
    @DisplayName("a valid descriptor round-trips through its canonical codec")
    void roundTrip() {
        var descriptor = descriptor("cui-logging-enforce");

        var read = RecipeDescriptorCodec.read(RecipeDescriptorCodec.write(descriptor));

        assertAll(
                () -> assertEquals(descriptor, read, "the read descriptor equals the written one"),
                () -> assertFalse(descriptor.takesSources(), "a discovered-modules recipe takes no sources"));
    }

    @Test
    @DisplayName("a written descriptor validates against the shipped schema and names its members")
    void schemaParity() {
        var written = new String(RecipeDescriptorCodec.write(descriptor("code-review")), UTF_8);
        var schema = SchemaResource.load(SCHEMA);
        var propertiesByMember = schemaProperties(schema);
        var properties = propertiesByMember.keySet();
        var harvesterProperties = schemaProperties(propertiesByMember.get("target_harvester"));
        var deliverableProperties = schemaProperties(propertiesByMember.get("deliverable_template"));
        var errors = SchemaValidation.validate(SchemaValidation.compile(SchemaResource.text(SCHEMA)), written);

        assertAll(
                () -> assertEquals(Set.of(), Set.copyOf(errors), "the written descriptor satisfies the schema"),
                () -> assertEquals(Set.copyOf(RecipeDescriptorCodec.FIELDS),
                        Set.copyOf(properties).stream()
                                .filter(name -> !"lane".equals(name) && !"skill_uri".equals(name))
                                .collect(Collectors.toSet()),
                        "the codec fields are the schema members minus two"),
                () -> assertEquals(Set.copyOf(RecipeDescriptorCodec.REQUIRED),
                        Set.copyOf(SchemaResource.array(schema.get("required")).stream().map(String::valueOf)
                                .toList()), "the required fields equal the schema's required list"),
                () -> assertEquals(List.of(Scope.MODULE.wireName(), Scope.CODEBASE_WIDE.wireName()),
                        enumValues(propertiesByMember, "scope"), "the scope values equal the schema"),
                () -> assertEquals(List.of(Kind.DISCOVERED_MODULES.wireName(), Kind.MODULE_PACKAGES.wireName(),
                                Kind.MARKDOWN_SECTIONS.wireName(), Kind.ASCII_DIAGRAM_BLOCKS.wireName(),
                                Kind.STALLED_LESSONS.wireName(), Kind.FOOTPRINT_DIFF.wireName(),
                                Kind.PROJECT_SCRIPT.wireName(), Kind.REQUEST_SCOPED.wireName()),
                        enumValues(harvesterProperties, "kind"), "the harvester kinds equal the schema"),
                () -> assertEquals(List.of(Granularity.PER_TARGET.wireName(), Granularity.PER_MODULE.wireName(),
                                Granularity.SINGLE_PLAN_WIDE.wireName()),
                        enumValues(deliverableProperties, "granularity"),
                        "the granularity values equal the schema"),
                () -> assertEquals(List.of(Profile.IMPLEMENTATION.wireName(), Profile.MODULE_TESTING.wireName(),
                                Profile.INTEGRATION_TESTING.wireName(), Profile.VERIFICATION.wireName(),
                                Profile.DOCUMENTATION.wireName()),
                        enumValues(deliverableProperties, "profile"), "the profile values equal the schema"));
    }

    @Test
    @DisplayName("refuses malformed schema members, keyword values and type arrays")
    void refusesMalformedSchemaMembers() {
        var base = descriptor("code-review");
        var title = base.prTitleTemplate();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> copy(base, "[]", title),
                        "a non-object schema is refused at load"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\"} trailing", title),
                        "trailing schema content is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"items\":1}", title),
                        "a non-object items schema is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"items\":{\"minLength\":-1}}", title),
                        "an invalid nested items keyword is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"additionalProperties\":1}", title),
                        "an invalid additionalProperties value is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"additionalProperties\":{\"minLength\":\"x\"}}",
                                title),
                        "an invalid nested additionalProperties is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> copy(base, "{\"properties\":{}}", title),
                        "a schema without a root type is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> copy(base, "{\"type\":[\"object\"]}", title),
                        "a root type array is refused at load"),
                () -> assertThrows(IllegalArgumentException.class, () -> copy(base, "{\"type\":\"string\"}", title),
                        "a non-object root type is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"properties\":[]}", title),
                        "a non-object properties member is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"properties\":{\"x\":[]}}", title),
                        "a non-object property schema is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"enum\":1}", title),
                        "a non-array enum keyword is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"examples\":1}", title),
                        "a non-array examples keyword is refused"));
    }

    @Test
    @DisplayName("refuses malformed schema keyword values and type arrays")
    void refusesMalformedSchemaKeywordValues() {
        var base = descriptor("code-review");
        var title = base.prTitleTemplate();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base,
                                "{\"type\":\"object\",\"properties\":{\"n\":{\"type\":\"number\","
                                        + "\"multipleOf\":\"2\"}}}", title),
                        "a non-numeric multipleOf is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base,
                                "{\"type\":\"object\",\"properties\":{\"n\":{\"type\":\"number\","
                                        + "\"multipleOf\":0}}}", title),
                        "a non-positive multipleOf is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base,
                                "{\"type\":\"object\",\"properties\":{\"s\":{\"type\":\"string\","
                                        + "\"minLength\":\"x\"}}}", title),
                        "a non-integer minLength is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base,
                                "{\"type\":\"object\",\"properties\":{\"s\":{\"type\":\"string\","
                                        + "\"minLength\":-1}}}", title),
                        "a negative minLength is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base,
                                "{\"type\":\"object\",\"properties\":{\"n\":{\"type\":\"number\","
                                        + "\"minimum\":\"5\"}}}", title),
                        "a string minimum is refused at load"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"deprecated\":\"true\"}", title),
                        "a string boolean keyword is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"title\":5}", title),
                        "a numeric string keyword is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base,
                                "{\"type\":\"object\",\"properties\":{\"s\":{\"type\":\"string\","
                                        + "\"pattern\":\"[\"}}}", title),
                        "an invalid pattern is refused at load"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base,
                                "{\"type\":\"object\",\"properties\":{\"s\":{\"type\":\"bogus\"}}}", title),
                        "an unsupported nested type is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base,
                                "{\"type\":\"object\",\"properties\":{\"s\":{\"type\":5}}}", title),
                        "a numeric type keyword is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base,
                                "{\"type\":\"object\",\"properties\":{\"s\":{\"type\":[\"string\",2]}}}", title),
                        "a non-string type array item is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base,
                                "{\"type\":\"object\",\"properties\":{\"s\":{\"type\":[\"string\",\"bogus\"]}}}",
                                title),
                        "an unsupported type array item is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"properties\":{\"s\":{\"type\":[]}}}", title),
                        "an empty type array is refused at load"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"required\":\"x\"}", title),
                        "a non-array required keyword is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"required\":[\"a\",1]}", title),
                        "a non-string required item is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"properties\":{\"x\":{\"type\":\"object\","
                                + "\"default\":{\"a\":1,\"a\":2}}}}", title),
                        "a duplicate default literal member is refused"));
    }

    @Test
    @DisplayName("accepts every keyword of the closed schema subset and all descriptor bounds")
    void acceptsClosedSchemaSubsetAndMapsRawMembers() {
        var schema = "{\"type\":\"object\",\"minProperties\":0,\"maxProperties\":8,\"properties\":{"
                + "\"s\":{\"type\":[\"string\",\"null\"],\"title\":\"S\",\"description\":\"D\",\"$schema\":\"s\","
                + "\"$id\":\"i\",\"$comment\":\"c\",\"pattern\":\"[a-z]+\",\"minLength\":1,\"maxLength\":5,"
                + "\"enum\":[\"a\",\"b\"],\"examples\":[\"a\"],\"const\":\"a\",\"default\":\"a\","
                + "\"x-pm-options\":\"opts\"},"
                + "\"n\":{\"type\":\"number\",\"minimum\":0,\"maximum\":10,\"exclusiveMinimum\":-1,"
                + "\"exclusiveMaximum\":11,\"multipleOf\":2.5},"
                + "\"b\":{\"type\":\"boolean\",\"deprecated\":true,\"readOnly\":false,\"writeOnly\":false,"
                + "\"default\":true},"
                + "\"o\":{\"type\":\"object\",\"additionalProperties\":{\"type\":\"string\"},\"minProperties\":1,"
                + "\"maxProperties\":2,\"properties\":{\"inner\":{\"type\":\"object\",\"properties\":{"
                + "\"x\":{\"type\":\"string\",\"default\":\"d\"}}}}},"
                + "\"a\":{\"type\":\"array\",\"minItems\":1,\"maxItems\":3,\"uniqueItems\":true,"
                + "\"items\":{\"type\":\"string\"},\"default\":[\"x\"]},"
                + "\"z\":{\"type\":\"null\",\"default\":null,\"enum\":[null],\"const\":null}"
                + "},\"required\":[\"s\"],\"additionalProperties\":false}";
        var base = descriptor("code-review");
        var accepted = copy(base, schema, base.prTitleTemplate());
        var projectHarvester = "{\"kind\":\"project_script\",\"project_script_id\":\"project-script\"}";
        var projectDescriptor = RecipeDescriptorCodec.read(
                rawDocument(null, projectHarvester, RAW_DELIVERABLE).getBytes(UTF_8));
        var written = RecipeDescriptorCodec.write(projectDescriptor);
        var rewritten = RecipeDescriptorCodec.read(written);
        var noSchema = copy(base, null, base.prTitleTemplate());

        assertAll(
                () -> assertEquals(schema, accepted.parametersSchema(),
                        "the closed schema subset is accepted whole"),
                () -> assertEquals("project-script", rewritten.targetHarvester().projectScriptId(),
                        "the project script id round-trips through the codec"),
                () -> assertEquals(Kind.PROJECT_SCRIPT, rewritten.targetHarvester().kind(),
                        "the project script kind round-trips through the codec"),
                () -> assertEquals("pm-dev-java-cui", base.domainId().orElseThrow(),
                        "the descriptor publishes its domain id"),
                () -> assertTrue(RecipeDescriptorCodec.read(rawDocument(null).getBytes(UTF_8)).domainId().isEmpty(),
                        "a descriptor without a domain publishes none"),
                () -> assertEquals(PARAMETERS_SCHEMA, base.parametersSchemaText().orElseThrow(),
                        "the descriptor publishes its schema text"),
                () -> assertTrue(noSchema.parametersSchemaText().isEmpty(),
                        "a descriptor without a schema publishes none"),
                () -> assertTrue(Scope.fromWireName("bogus").isEmpty(), "an unknown scope has no value"),
                () -> assertTrue(Kind.fromWireName("bogus").isEmpty(), "an unknown harvester kind has no value"),
                () -> assertTrue(Granularity.fromWireName("bogus").isEmpty(), "an unknown granularity has no value"),
                () -> assertTrue(Profile.fromWireName("bogus").isEmpty(), "an unknown profile has no value"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new TargetHarvester(Kind.PROJECT_SCRIPT, null),
                        "a project script harvester requires its script id"));
    }

    @Test
    @DisplayName("refuses malformed raw descriptor members and bounds")
    void refusesMalformedRawDescriptorMembers() {
        var base = descriptor("code-review");
        var title = base.prTitleTemplate();
        var harvesterExtra = "{\"kind\":\"discovered_modules\",\"extra\":1}";
        var harvesterMissing = "{\"kind\":\"project_script\"}";
        var deliverableExtra = "{\"granularity\":\"per_module\",\"profile\":\"implementation\","
                + "\"title_pattern\":\"Fix {module}\",\"steps\":[\"implement\"],\"extra\":1}";
        var formatTwo = rawDocument(null).replace("\"format_version\":1", "\"format_version\":2");
        var badChangeType = rawDocument(null).replace("\"tech_debt\"", "\"bogus\"");
        var emptyTitle = rawDocument(null).replace("\"feat(recipe): x\"", "\"\"");
        var harvester = new TargetHarvester(Kind.DISCOVERED_MODULES, null);
        var template = DeliverableTemplate.builder().granularity(Granularity.PER_MODULE)
                .profile(Profile.IMPLEMENTATION).titlePattern("Fix {module}").steps(List.of("implement")).build();

        assertAll(
                () -> assertTrue(refused(formatTwo).getMessage().contains("format_version"),
                        "a wrong format version is refused by the codec"),
                () -> assertTrue(refused(badChangeType).getMessage().contains("default_change_type"),
                        "an unknown default change type is refused"),
                () -> assertTrue(refused(emptyTitle).getMessage().contains("pr_title_template"),
                        "an empty title template is refused at load"),
                () -> assertTrue(refused(rawDocument(null, harvesterExtra, RAW_DELIVERABLE)).getMessage()
                                .contains("extra"),
                        "an unknown harvester member is refused"),
                () -> assertTrue(refused(rawDocument(null, harvesterMissing, RAW_DELIVERABLE)).getMessage()
                                .contains("project_script"),
                        "a project script harvester without id is refused"),
                () -> assertTrue(refused(rawDocument(null, RAW_HARVESTER, deliverableExtra)).getMessage()
                                .contains("extra"),
                        "an unknown deliverable template member is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> copy(base, "   ", title),
                        "a blank parameters schema is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new RecipeDescriptor(2, "code-review", "Recipe", "A recipe", null, Scope.MODULE,
                                "tech_debt", null, title, harvester, template),
                        "a wrong descriptor format version is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new RecipeDescriptor(1, "code-review", "Recipe", "A recipe", null, Scope.MODULE,
                                "bogus", null, title, harvester, template),
                        "an unknown descriptor change type is refused"));
    }

    @Test
    @DisplayName("refuses invalid schema text, literal titles and code-point bound violations")
    void refusesInvalidDescriptorContent() {
        var base = descriptor("code-review");
        var schema = base.parametersSchema();
        var longTitle = copy(base, schema, "feat: " + "😀".repeat(66));
        var title = base.prTitleTemplate();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "not-json", title),
                        "non-JSON parameters schema text is refused"),
                () -> assertEquals(schema,
                        copy(base, "  " + schema + "  ", title).parametersSchema(),
                        "padded schema text is stripped by the closed record"),
                () -> assertEquals(copy(base, schema, title),
                        RecipeDescriptorCodec.read(RecipeDescriptorCodec.write(base)),
                        "the descriptor round-trips for equality"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, schema, "not a commit"),
                        "a literal non-conventional pr_title_template is refused"),
                () -> assertEquals(72, longTitle.prTitleTemplate().codePointCount(0,
                                longTitle.prTitleTemplate().length()),
                        "a 72-code-point title is accepted above its UTF-16 length"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> withDisplayName(base, "😀😀"),
                        "a two-code-point display name is refused"));
    }

    @Test
    @DisplayName("refuses unbound placeholders, malformed placeholders and multi-line title templates")
    void validatesTitleTemplatePlaceholders() {
        var base = descriptor("code-review");
        var schema = base.parametersSchema();
        var bound = copy(base, schema, "feat: fix {module}");
        var unbound = "feat: fix {other}";
        var noSchemaUnbound = "feat: fix {module}";
        var malformed = "feat: fix {module";
        var multiline = "feat: fix\n\nDetails";

        assertAll(
                () -> assertEquals("feat: fix {module}", bound.prTitleTemplate(),
                        "a bound placeholder is accepted in the title"),
                () -> assertThrows(IllegalArgumentException.class, () -> copy(base, schema, unbound),
                        "an unbound placeholder is refused at load"),
                () -> assertThrows(IllegalArgumentException.class, () -> copy(base, null, noSchemaUnbound),
                        "a placeholder without schema is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> copy(base, schema, malformed),
                        "a malformed placeholder is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> copy(base, schema, multiline),
                        "a multi-line title template is refused"));
    }

    @Test
    @DisplayName("refuses a parameters_schema with an unsupported JSON Schema keyword")
    void refusesUnsupportedSchemaKeyword() {
        var base = descriptor("code-review");
        var title = base.prTitleTemplate();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"properties\":{\"x\":{\"anyOf\":"
                                + "[{\"type\":\"integer\"},{\"type\":\"string\"}]}}}", title),
                        "unsupported anyOf keyword is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"properties\":{\"x\":{\"type\":\"object\","
                                + "\"not\":{\"type\":\"null\"}}}}", title),
                        "unsupported not keyword is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"patternProperties\":{}}", title),
                        "unsupported patternProperties refused"));
    }

    @Test
    @DisplayName("refuses malformed schema keyword values and duplicate schema members")
    void refusesMalformedSchemaKeywords() {
        var base = descriptor("code-review");
        var title = base.prTitleTemplate();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"properties\":{\"n\":{\"type\":\"integer\","
                                + "\"minimum\":\"5\"}}}", title),
                        "a string minimum is refused at load"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"properties\":{\"n\":{\"type\":\"integer\"},"
                                + "\"n\":{\"type\":\"string\"}}}", title),
                        "a duplicate property schema is refused at load"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"type\":\"object\"}", title),
                        "a duplicate schema keyword is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"properties\":{\"n\":{\"type\":\"string\","
                                + "\"pattern\":\"[\"}}}", title),
                        "an invalid pattern is refused at load"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"properties\":{\"n\":{\"type\":\"string\","
                                + "\"maxLength\":-1}}}", title),
                        "a negative maxLength is refused at load"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copy(base, "{\"type\":\"object\",\"required\":[\"a\",\"a\"]}", title),
                        "a duplicate required member is refused"));
    }

    private static RecipeDescriptor withDisplayName(RecipeDescriptor base, String displayName) {
        return RecipeDescriptor.builder().formatVersion(1).recipeKey("short-name")
                .displayName(displayName).description("x").scope(Scope.MODULE)
                .defaultChangeType("tech_debt").prTitleTemplate("feat(recipe): x")
                .targetHarvester(new TargetHarvester(Kind.DISCOVERED_MODULES, null))
                .deliverableTemplate(base.deliverableTemplate()).build();
    }

    private static String rawDocument(String parametersSchema) {
        return rawDocument(parametersSchema, RAW_HARVESTER, RAW_DELIVERABLE);
    }

    private static String rawDocument(String parametersSchema, String harvester, String deliverable) {
        var schema = parametersSchema == null ? "" : ",\"parameters_schema\":" + parametersSchema;
        return "{\"format_version\":1,\"recipe_key\":\"code-review\",\"display_name\":\"Recipe\","
                + "\"description\":\"A recipe\",\"scope\":\"module\",\"default_change_type\":\"tech_debt\","
                + "\"pr_title_template\":\"feat(recipe): x\"" + schema + ",\"target_harvester\":" + harvester
                + ",\"deliverable_template\":" + deliverable + "}";
    }

    private static Map<?, ?> schemaProperties(Object schemaOrMember) {
        return SchemaResource.object(SchemaResource.object(schemaOrMember).get("properties"));
    }

    private static List<String> enumValues(Map<?, ?> properties, String member) {
        return SchemaResource.array(SchemaResource.object(properties.get(member)).get("enum")).stream()
                .map(String::valueOf).toList();
    }

    private static RecipeDescriptor copy(RecipeDescriptor base, String schema, String title) {
        return RecipeDescriptor.builder().formatVersion(base.formatVersion()).recipeKey(base.recipeKey())
                .displayName(base.displayName()).description(base.description()).domain(base.domain())
                .scope(base.scope()).defaultChangeType(base.defaultChangeType()).parametersSchema(schema)
                .prTitleTemplate(title).targetHarvester(base.targetHarvester())
                .deliverableTemplate(base.deliverableTemplate()).build();
    }

    @Test
    @DisplayName("refuses an unknown member, lane and skill_uri")
    void refusesUnknownMembers() {
        var base = new String(RecipeDescriptorCodec.write(descriptor("code-review")), UTF_8);
        var injected = "{\"unknown\":true," + base.substring(1);
        var lane = "{\"lane\":{}," + base.substring(1);
        var skill = "{\"skill_uri\":\"skill://pm/recipe/code-review\"," + base.substring(1);

        assertAll(
                () -> assertTrue(message(refused(injected)).contains("unknown"), "an unknown member is refused"),
                () -> assertTrue(message(refused(lane)).contains("lane"), "a lane member is refused"),
                () -> assertTrue(message(refused(skill)).contains("skill_uri"), "a skill_uri is refused"));
    }

    @Test
    @DisplayName("refuses a recipe key of 38 characters")
    void refusesLongKey() {
        var key37 = "a".repeat(37);
        var key38 = "a".repeat(38);
        var written = new String(RecipeDescriptorCodec.write(descriptor(key37)), UTF_8)
                .replace("\"recipe_key\":\"%s\"".formatted(key37), "\"recipe_key\":\"%s\"".formatted(key38));

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> descriptor(key38),
                        "the descriptor refuses a 38-character key"),
                () -> assertTrue(message(refused(written)).contains("recipe_key"),
                        "the codec refuses a 38-character recipe_key"));
    }

    private static StoreRefusal refused(String json) {
        var file = Path.of("descriptor.json");
        var bytes = json.getBytes(UTF_8);
        return assertThrows(StoreRefusal.class,
                () -> RecipeDescriptorCodec.read(file, bytes),
                "the invalid descriptor document is refused");
    }

    private static String message(StoreRefusal refusal) {
        return refusal.getMessage();
    }
}
