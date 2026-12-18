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

    private static final String SCHEMA = "de/planmarshall/core/recipe/recipe-descriptor-v1.schema.json";
    private static final String PARAMETERS_SCHEMA =
            "{\"type\":\"object\",\"properties\":{\"module\":{\"type\":\"string\"}},\"required\":[\"module\"],"
                    + "\"additionalProperties\":false}";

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
                .prTitleTemplate(Generators.letterStrings(3, 30).next())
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
        var properties = SchemaResource.object(schema.get("properties")).keySet();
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
                                .toList()), "the required fields equal the schema's required list"));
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
        return assertThrows(StoreRefusal.class,
                () -> RecipeDescriptorCodec.read(Path.of("descriptor.json"), json.getBytes(UTF_8)),
                "the invalid descriptor document is refused");
    }

    private static String message(StoreRefusal refusal) {
        return refusal.getMessage();
    }
}
