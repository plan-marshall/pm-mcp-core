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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate;
import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate.Granularity;
import de.planmarshall.core.recipe.RecipeDescriptor.DeliverableTemplate.Profile;
import de.planmarshall.core.recipe.RecipeDescriptor.Scope;
import de.planmarshall.core.recipe.RecipeDescriptor.TargetHarvester;
import de.planmarshall.core.recipe.RecipeDescriptor.TargetHarvester.Kind;
import de.planmarshall.core.recipe.RecipeRegistry.CompiledRecipe;
import de.planmarshall.core.recipe.RecipeRegistry.Origin;

/**
 * The recipe registry over the three sources: compiled built-ins and domain recipes, the machine's recipes and the
 * project's recipes, with a project recipe replacing the machine recipe of the same key and the duplicate-key,
 * half-recipe and built-in-key refusals.
 */
@EnableGeneratorController
@DisplayName("Recipe registry")
class RecipeRegistryTest {

    // Contract fixtures: the domain id, recipe keys, file suffixes and wire values are the schema contract.
    private static final String DOMAIN = "pm-dev-java-cui";

    @TempDir
    Path temp;

    private static RecipeDescriptor descriptor(String key, String domain) {
        return RecipeDescriptor.builder()
                .formatVersion(RecipeDescriptor.FORMAT_VERSION)
                .recipeKey(key)
                .displayName(Generators.letterStrings(3, 30).next())
                .description(Generators.letterStrings(5, 40).next())
                .domain(domain)
                .scope(Scope.MODULE)
                .defaultChangeType("tech_debt")
                .prTitleTemplate("feat(recipe): " + Generators.letterStrings(3, 30).next())
                .targetHarvester(new TargetHarvester(Kind.MODULE_PACKAGES, null))
                .deliverableTemplate(DeliverableTemplate.builder().granularity(Granularity.PER_MODULE)
                        .profile(Profile.IMPLEMENTATION).titlePattern("Fix {module}")
                        .steps(List.of("implement")).build())
                .build();
    }

    private static CompiledRecipe compiled(String key, String domain) {
        return new CompiledRecipe(domain, descriptor(key, domain), "compiled workflow " + key);
    }

    private static void write(Path directory, String key, @Nullable String domain,
            String workflowText) throws IOException {
        Files.createDirectories(directory);
        Files.write(directory.resolve(key + RecipeRegistry.DESCRIPTOR_SUFFIX),
                RecipeDescriptorCodec.write(descriptor(key, domain)));
        Files.writeString(directory.resolve(key + RecipeRegistry.WORKFLOW_SUFFIX), workflowText, UTF_8);
    }

    @Test
    @DisplayName("resolves the three sources and lets a project recipe replace a machine recipe")
    void threeSourcesAndReplacement() throws Exception {
        var machineBase = temp.resolve("machine");
        var projectRoot = temp.resolve("project");
        var compiled = List.of(compiled("built-in", null), compiled("domain-recipe", DOMAIN));
        write(machineBase.resolve(RecipeRegistry.MACHINE_DIRECTORY), "machine-only", null, "machine workflow one");
        write(machineBase.resolve(RecipeRegistry.MACHINE_DIRECTORY), "shared", null, "machine shared workflow");
        write(projectRoot.resolve(RecipeRegistry.PROJECT_DIRECTORY), "project-only", null, "project workflow one");
        write(projectRoot.resolve(RecipeRegistry.PROJECT_DIRECTORY), "shared", null, "project shared workflow");

        var registry = RecipeRegistry.of(compiled, machineBase, projectRoot);
        var shared = registry.find("shared").orElseThrow();

        assertAll(
                () -> assertEquals(Origin.COMPILED, registry.find("built-in").orElseThrow().origin(),
                        "a built-in is compiled"),
                () -> assertEquals(DOMAIN, registry.find("domain-recipe").orElseThrow().domainId(),
                        "a domain recipe carries its domain id"),
                () -> assertEquals(Origin.MACHINE, registry.find("machine-only").orElseThrow().origin(),
                        "a machine recipe comes from the machine"),
                () -> assertEquals(Origin.PROJECT, registry.find("project-only").orElseThrow().origin(),
                        "a project recipe comes from the project"),
                () -> assertEquals("project shared workflow", shared.workflowText(),
                        "a project recipe replaces the machine recipe of its key"),
                () -> assertEquals("machine workflow one", registry.find("machine-only").orElseThrow().workflowText(),
                        "the machine recipe keeps its workflow text"),
                () -> assertEquals(Set.of("built-in", "machine-only", "project-only", "shared"),
                        registry.offered(Set.of()).stream().map(RecipeRegistry.RecipeEntry::recipeKey)
                                .collect(Collectors.toSet()),
                        "no domain recipe is offered without its domain"),
                () -> assertTrue(registry.offered(Set.of(DOMAIN)).stream()
                                .anyMatch(entry -> "domain-recipe".equals(entry.recipeKey())),
                        "a domain recipe is offered inside its domain"));
    }

    @Test
    @DisplayName("fails the build when two compiled recipes carry one key")
    void duplicateCompiledKey() {
        var compiled = List.of(compiled("duplicate", null), compiled("duplicate", null));

        var exception = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(compiled, temp.resolve("machine"), temp.resolve("project")),
                "two compiled recipes with one key are refused");

        assertTrue(exception.getMessage().contains("duplicate"),
                "the refusal names the duplicate recipe key");
    }

    @Test
    @DisplayName("refuses a descriptor without its workflow and a workflow without its descriptor")
    void halfRecipes() throws Exception {
        var machineBase = temp.resolve("machine");
        var recipes = machineBase.resolve(RecipeRegistry.MACHINE_DIRECTORY);
        Files.createDirectories(recipes);
        Files.write(recipes.resolve("half.json"), RecipeDescriptorCodec.write(descriptor("half", null)));
        var missingWorkflow = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(List.of(), machineBase, temp.resolve("project")),
                "a descriptor without its workflow is refused");
        Files.delete(recipes.resolve("half.json"));
        Files.writeString(recipes.resolve("half.pmwf"), "a workflow without a descriptor", UTF_8);
        var missingDescriptor = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(List.of(), machineBase, temp.resolve("project")),
                "a workflow without its descriptor is refused");

        assertAll(
                () -> assertTrue(missingWorkflow.getMessage().contains("workflow"),
                        "the refusal names the missing workflow"),
                () -> assertTrue(missingDescriptor.getMessage().contains("descriptor"),
                        "the refusal names the missing descriptor"));
    }

    @Test
    @DisplayName("refuses a machine or project recipe reusing a compiled recipe key")
    void compiledKeyAtMachineRefused() throws Exception {
        var machineBase = temp.resolve("machine");
        var projectRoot = temp.resolve("project");
        write(machineBase.resolve(RecipeRegistry.MACHINE_DIRECTORY), "built-in", null, "machine workflow");
        write(projectRoot.resolve(RecipeRegistry.PROJECT_DIRECTORY), "built-in", null, "project workflow");
        var compiled = List.of(compiled("built-in", null));

        var machine = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(compiled, machineBase, projectRoot),
                "a machine recipe with a compiled key is refused");

        var projectBase = temp.resolve("project-only-machine");
        var projectOnlyRoot = temp.resolve("project-only");
        write(projectOnlyRoot.resolve(RecipeRegistry.PROJECT_DIRECTORY), "built-in", null, "project workflow");
        var project = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(compiled, projectBase, projectOnlyRoot),
                "a project recipe with a compiled key is refused");

        assertAll(
                () -> assertTrue(machine.getMessage().contains("built-in"),
                        "the refusal names the compiled recipe key"),
                () -> assertTrue(machine.getMessage().contains("compiled"),
                        "the refusal names the compiled recipe"),
                () -> assertTrue(project.getMessage().contains("built-in"),
                        "the project refusal names the compiled recipe key"),
                () -> assertTrue(project.getMessage().contains("compiled"),
                        "the project refusal names the compiled recipe"),
                () -> assertTrue(Files.exists(projectRoot.resolve(RecipeRegistry.PROJECT_DIRECTORY)
                                .resolve("built-in.json")),
                        "the project fixture stays where it was written"));
    }

    @Test
    @DisplayName("refuses a symbolic link and a file above the recipe size bound")
    void refusesLinkAndOversizedFile() throws Exception {
        var machineBase = temp.resolve("machine");
        var recipes = Files.createDirectories(machineBase.resolve(RecipeRegistry.MACHINE_DIRECTORY));
        var outside = Files.writeString(temp.resolve("outside.json"),
                new String(RecipeDescriptorCodec.write(descriptor("linked", null)), UTF_8), UTF_8);
        Files.createSymbolicLink(recipes.resolve("linked.json"), outside);
        Files.writeString(recipes.resolve("linked.pmwf"), "a linked workflow", UTF_8);
        var linked = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(List.of(), machineBase, temp.resolve("project")),
                "a symbolic link recipe file is refused");
        Files.delete(recipes.resolve("linked.json"));
        Files.delete(recipes.resolve("linked.pmwf"));
        var oversized = Files.write(recipes.resolve("large.pmwf"),
                new byte[RecipeRegistry.MAX_RECIPE_FILE_BYTES + 1]);
        Files.write(recipes.resolve("large.json"), RecipeDescriptorCodec.write(descriptor("large", null)));
        var tooLarge = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(List.of(), machineBase, temp.resolve("project")),
                "an oversized recipe file is refused");

        assertAll(
                () -> assertTrue(linked.getMessage().contains("symbolic link"),
                        "the refusal names the symbolic link"),
                () -> assertTrue(tooLarge.getMessage().contains("more than"),
                        "the refusal names the size bound"),
                () -> assertTrue(Files.exists(oversized), "the oversized fixture stays where it was written"));
    }

    @Test
    @DisplayName("refuses a compiled domain recipe registered under another domain")
    void compiledDomainMismatch() {
        var exception = assertThrows(IllegalArgumentException.class,
                () -> new CompiledRecipe(null, descriptor("domain-recipe", DOMAIN), "a workflow"),
                "a compiled recipe under another domain is refused");

        assertTrue(exception.getMessage().contains(DOMAIN),
                "the refusal names the descriptor's domain");
    }
}
