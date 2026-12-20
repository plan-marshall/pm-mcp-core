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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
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
                        "a domain recipe is offered inside its domain"),
                () -> assertEquals(Set.of("built-in", "domain-recipe", "machine-only", "project-only", "shared"),
                        registry.recipes().keySet(), "the recipe map names every recipe in force"),
                () -> assertEquals("default", Origin.COMPILED.wireName(),
                        "the compiled origin names the default wire value"),
                () -> assertEquals("machine", Origin.MACHINE.wireName(),
                        "the machine origin names the machine wire value"),
                () -> assertEquals("project", Origin.PROJECT.wireName(),
                        "the project origin names the project wire value"));
    }

    @Test
    @DisplayName("refuses a symlinked .marshall or recipes directory that leaves the checkout or machine base")
    void refusesEscapingSymlink() throws Exception {
        var outside = Files.createDirectories(temp.resolve("outside"));
        write(outside.resolve("recipes"), "outside-recipe", null, "outside workflow");
        var machineBase = Files.createDirectories(temp.resolve("symlink-machine"));
        var projectLinkedMarshall = Files.createDirectories(temp.resolve("project-linked-marshall"));
        Files.createSymbolicLink(projectLinkedMarshall.resolve(".marshall"), outside);
        var projectLinkedRecipes = temp.resolve("project-linked-recipes");
        Files.createDirectories(projectLinkedRecipes.resolve(".marshall"));
        Files.createSymbolicLink(projectLinkedRecipes.resolve(RecipeRegistry.PROJECT_DIRECTORY),
                outside.resolve("recipes"));
        var machineLinkedRecipes = Files.createDirectories(temp.resolve("machine-linked-recipes"));
        Files.createSymbolicLink(machineLinkedRecipes.resolve(RecipeRegistry.MACHINE_DIRECTORY),
                outside.resolve("recipes"));
        var noRecipes = List.<RecipeRegistry.CompiledRecipe>of();
        var absentProject = temp.resolve("project-absent");

        var linkedMarshall = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(noRecipes, machineBase, projectLinkedMarshall),
                "a symlinked .marshall leaving the checkout is refused");
        var linkedRecipes = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(noRecipes, machineBase, projectLinkedRecipes),
                "a linked recipes directory is refused");
        var linkedMachine = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(noRecipes, machineLinkedRecipes, absentProject),
                "a linked machine recipes directory is refused");

        assertAll(
                () -> assertTrue(linkedMarshall.getMessage().contains("refused"),
                        "the .marshall link refusal names the refusal"),
                () -> assertTrue(linkedRecipes.getMessage().contains("refused"),
                        "the recipes link refusal names the refusal"),
                () -> assertTrue(linkedMachine.getMessage().contains("refused"),
                        "the machine recipes link refusal names the refusal"));
    }

    @Test
    @DisplayName("refuses a blank compiled workflow, a mismatched key and unreadable directories")
    void refusesMalformedRegistrySources() throws Exception {
        var blankDescriptor = descriptor("blank-workflow", null);
        var noCompiled = List.<CompiledRecipe>of();
        var mismatchProject = temp.resolve("mismatch-project");
        var fileProject = temp.resolve("file-project");
        var blank = assertThrows(IllegalArgumentException.class,
                () -> new CompiledRecipe(null, blankDescriptor, "   "),
                "a compiled recipe with a blank workflow is refused");
        var mismatchBase = temp.resolve("mismatch-machine");
        var mismatchDir = Files.createDirectories(mismatchBase.resolve(RecipeRegistry.MACHINE_DIRECTORY));
        Files.write(mismatchDir.resolve("mismatch.json"),
                RecipeDescriptorCodec.write(descriptor("other-key", null)));
        Files.writeString(mismatchDir.resolve("mismatch.pmwf"), "a workflow", UTF_8);
        var mismatch = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(noCompiled, mismatchBase, mismatchProject),
                "a descriptor whose key differs from its file name is refused");
        var regularFileBase = temp.resolve("file-machine");
        Files.createDirectories(regularFileBase);
        Files.writeString(regularFileBase.resolve(RecipeRegistry.MACHINE_DIRECTORY), "not a directory", UTF_8);
        var notDirectory = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(noCompiled, regularFileBase, fileProject),
                "a recipe directory that is a regular file is refused");
        assertAll(
                () -> assertTrue(blank.getMessage().contains("workflow"),
                        "the blank workflow refusal names the workflow"),
                () -> assertTrue(mismatch.getMessage().contains("other-key"),
                        "the key mismatch refusal names the declared key"),
                () -> assertTrue(notDirectory.getMessage().contains("no readable directory"),
                        "the directory refusal names the unreadable directory"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("refuses a recipe root whose traversal is denied")
    void refusesInaccessibleRecipeRoot() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "POSIX file attributes are required");
        var restrictedBase = Files.createDirectories(temp.resolve("restricted-base"));
        Files.setPosixFilePermissions(restrictedBase, PosixFilePermissions.fromString("---------"));
        try {
            assumeTrue(traversalDenied(restrictedBase), "filesystem permissions deny traversal");
            var inaccessibleBase = restrictedBase.resolve("child");
            var noCompiled = List.<CompiledRecipe>of();
            var absentProject = temp.resolve("project-absent");
            var inspectionFailure = assertThrows(IllegalArgumentException.class,
                    () -> RecipeRegistry.of(noCompiled, inaccessibleBase, absentProject),
                    "a root that cannot be inspected is refused");
            assertTrue(inspectionFailure.getMessage().contains("restricted-base"),
                    "the inspection refusal names the root");
        } finally {
            Files.setPosixFilePermissions(restrictedBase, PosixFilePermissions.fromString("rwx------"));
        }
    }

    private static boolean traversalDenied(Path directory) {
        try (var listing = Files.list(directory)) {
            listing.toList();
            return false;
        } catch (AccessDeniedException _) {
            return true;
        } catch (IOException _) {
            return false;
        }
    }

    @Test
    @DisplayName("refuses a non-regular recipe file and a workflow that is not UTF-8")
    void refusesNonRegularFileAndInvalidUtf8() throws Exception {
        var machineBase = temp.resolve("bad-files-machine");
        var projectRoot = temp.resolve("bad-files-project");
        var noCompiled = List.<CompiledRecipe>of();
        var recipes = Files.createDirectories(machineBase.resolve(RecipeRegistry.MACHINE_DIRECTORY));
        Files.write(recipes.resolve("broken.json"), RecipeDescriptorCodec.write(descriptor("broken", null)));
        Files.createDirectories(recipes.resolve("broken.pmwf"));
        var notRegular = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(noCompiled, machineBase, projectRoot),
                "a non-regular recipe workflow file is refused");
        Files.delete(recipes.resolve("broken.pmwf"));
        Files.writeString(recipes.resolve("broken.pmwf"), "a workflow", UTF_8);
        Files.delete(recipes.resolve("broken.json"));
        var utfBase = temp.resolve("utf-machine");
        var utfRecipes = Files.createDirectories(utfBase.resolve(RecipeRegistry.MACHINE_DIRECTORY));
        Files.write(utfRecipes.resolve("utf.json"), RecipeDescriptorCodec.write(descriptor("utf", null)));
        Files.write(utfRecipes.resolve("utf.pmwf"), new byte[]{(byte) 0xFF});
        var invalidUtf8 = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(noCompiled, utfBase, projectRoot),
                "a non-UTF-8 recipe workflow is refused");

        assertAll(
                () -> assertTrue(notRegular.getMessage().contains("no regular file"),
                        "the non-regular refusal names the file kind"),
                () -> assertTrue(invalidUtf8.getMessage().contains("not UTF-8"),
                        "the decoding refusal names the encoding"));
    }

    @Test
    @DisplayName("fails the build when two compiled recipes carry one key")
    void duplicateCompiledKey() {
        var compiled = List.of(compiled("duplicate", null), compiled("duplicate", null));
        var machineBase = temp.resolve("machine");
        var projectRoot = temp.resolve("project");

        var exception = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(compiled, machineBase, projectRoot),
                "two compiled recipes with one key are refused");

        assertTrue(exception.getMessage().contains("duplicate"),
                "the refusal names the duplicate recipe key");
    }

    @Test
    @DisplayName("refuses a descriptor without its workflow and a workflow without its descriptor")
    void halfRecipes() throws Exception {
        var machineBase = temp.resolve("machine");
        var projectRoot = temp.resolve("project");
        var noCompiled = List.<CompiledRecipe>of();
        var recipes = machineBase.resolve(RecipeRegistry.MACHINE_DIRECTORY);
        Files.createDirectories(recipes);
        Files.write(recipes.resolve("half.json"), RecipeDescriptorCodec.write(descriptor("half", null)));
        var missingWorkflow = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(noCompiled, machineBase, projectRoot),
                "a descriptor without its workflow is refused");
        Files.delete(recipes.resolve("half.json"));
        Files.writeString(recipes.resolve("half.pmwf"), "a workflow without a descriptor", UTF_8);
        var missingDescriptor = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(noCompiled, machineBase, projectRoot),
                "a workflow without its descriptor is refused");

        assertAll(
                () -> assertTrue(missingWorkflow.getMessage().contains("workflow"),
                        "the refusal names the missing workflow"),
                () -> assertTrue(missingDescriptor.getMessage().contains("descriptor"),
                        "the refusal names the missing descriptor"));
    }

    @Test
    @DisplayName("a built-in's workflow is never resolved by level")
    void builtInWorkflowNeverResolvedByLevel() throws Exception {
        var machineBase = Files.createDirectories(temp.resolve("built-in-machine"));
        var projectRoot = Files.createDirectories(temp.resolve("built-in-project"));
        write(machineBase.resolve(RecipeRegistry.MACHINE_DIRECTORY), "machine-only", null, "machine workflow");
        write(projectRoot.resolve(RecipeRegistry.PROJECT_DIRECTORY), "project-only", null, "project workflow");
        var registry = RecipeRegistry.of(List.of(compiled("built-in", null)), machineBase, projectRoot);
        var builtIn = registry.find("built-in").orElseThrow();

        assertAll(
                () -> assertEquals(Origin.COMPILED, builtIn.origin(),
                        "the built-in workflow keeps the compiled origin"),
                () -> assertEquals("compiled workflow built-in", builtIn.workflowText(),
                        "the built-in workflow keeps the compiled text"));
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
        var projectRoot = temp.resolve("project");
        var noCompiled = List.<CompiledRecipe>of();
        var recipes = Files.createDirectories(machineBase.resolve(RecipeRegistry.MACHINE_DIRECTORY));
        var outside = Files.writeString(temp.resolve("outside.json"),
                new String(RecipeDescriptorCodec.write(descriptor("linked", null)), UTF_8), UTF_8);
        Files.createSymbolicLink(recipes.resolve("linked.json"), outside);
        Files.writeString(recipes.resolve("linked.pmwf"), "a linked workflow", UTF_8);
        var linked = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(noCompiled, machineBase, projectRoot),
                "a symbolic link recipe file is refused");
        Files.delete(recipes.resolve("linked.json"));
        Files.delete(recipes.resolve("linked.pmwf"));
        var oversized = Files.write(recipes.resolve("large.pmwf"),
                new byte[RecipeRegistry.MAX_RECIPE_FILE_BYTES + 1]);
        Files.write(recipes.resolve("large.json"), RecipeDescriptorCodec.write(descriptor("large", null)));
        var tooLarge = assertThrows(IllegalArgumentException.class,
                () -> RecipeRegistry.of(noCompiled, machineBase, projectRoot),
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
        var domainDescriptor = descriptor("domain-recipe", DOMAIN);
        var exception = assertThrows(IllegalArgumentException.class,
                () -> new CompiledRecipe(null, domainDescriptor, "a workflow"),
                "a compiled recipe under another domain is refused");

        assertTrue(exception.getMessage().contains(DOMAIN),
                "the refusal names the descriptor's domain");
    }
}
