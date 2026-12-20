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

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ConfinementOutcome;
import de.planmarshall.core.store.PathConfinement;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The recipe registry over the three sources of recipes (Domain Extensions § A Recipe Is a Workflow, Where recipes come
 * from): the compiled recipes of the domains and built-ins, the machine's recipes
 * ({@code <PM_MCP_BASE>/recipes/<recipe_id>.json} with {@code <recipe_id>.pmwf}, offered in every project), and the
 * project's recipes ({@code .marshall/recipes/}). A project's recipe takes the place of the machine's recipe of the
 * same key.
 * <p>
 * The registry is assembled once and fails closed: two compiled recipes with one key fail the build
 * ({@link IllegalArgumentException}); a compiled domain recipe registered under another domain than its descriptor
 * names, a machine or project recipe whose key equals a compiled recipe's, a descriptor without its workflow and a
 * workflow without its descriptor are refused at load. The workflow of a compiled recipe is compiled only and is
 * never resolved by level.
 *
 * @since 0.1
 */
public final class RecipeRegistry {

    /** The directory of the machine's recipes relative to {@code <PM_MCP_BASE>}. */
    public static final String MACHINE_DIRECTORY = "recipes";

    /** The directory of the project's recipes relative to the project root. */
    public static final String PROJECT_DIRECTORY = ".marshall/recipes";

    /** The suffix of a recipe descriptor file. */
    public static final String DESCRIPTOR_SUFFIX = ".json";

    /** The suffix of a recipe workflow file. */
    public static final String WORKFLOW_SUFFIX = ".pmwf";

    /** The largest recipe file read; a larger file is refused before it is read whole. */
    public static final int MAX_RECIPE_FILE_BYTES = 1024 * 1024;

    private final Map<String, RecipeEntry> entries;

    private RecipeRegistry(Map<String, RecipeEntry> entries) {
        this.entries = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
    }

    /**
     * The source a recipe came from.
     *
     * @since 0.1
     */
    public enum Origin {
        /** A compiled recipe of a domain or a built-in. */
        COMPILED("default"),
        /** A recipe placed at the machine level. */
        MACHINE("machine"),
        /** A recipe placed in the project. */
        PROJECT("project");

        private final String wireName;

        Origin(String wireName) {
            this.wireName = wireName;
        }

        /** @return the level name the configuration view uses */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One compiled recipe: a built-in ({@code domainId == null}) or a recipe of a domain bundle.
     *
     * @param domainId     the bundle's domain id; {@code null} for a built-in recipe
     * @param descriptor   the recipe descriptor
     * @param workflowText the text of the recipe's workflow
     * @since 0.1
     */
    public record CompiledRecipe(@Nullable String domainId, RecipeDescriptor descriptor, String workflowText) {

        /**
         * @throws NullPointerException     if the descriptor or workflow is {@code null}
         * @throws IllegalArgumentException if the domain id and the descriptor's domain disagree or the workflow is
         *                                  blank
         */
        public CompiledRecipe {
            Objects.requireNonNull(descriptor, "descriptor");
            Objects.requireNonNull(workflowText, "workflowText");
            if (!Objects.equals(domainId, descriptor.domain())) {
                throw new IllegalArgumentException(
                        "the compiled recipe '%s' is registered under domain '%s', but its descriptor names '%s'"
                                .formatted(descriptor.recipeKey(), domainId, descriptor.domain()));
            }
            if (workflowText.isBlank()) {
                throw new IllegalArgumentException("the compiled recipe '%s' names no workflow text"
                        .formatted(descriptor.recipeKey()));
            }
        }

        /** @return the recipe key */
        public String recipeKey() {
            return descriptor.recipeKey();
        }
    }

    /**
     * One recipe in force.
     *
     * @param descriptor the recipe descriptor
     * @param workflowText the text of the recipe's workflow
     * @param origin     the source of the recipe
     * @param domainId   the owning domain; {@code null} for a built-in, machine or project recipe
     * @param descriptorFile the file the descriptor was read from, as findings name it
     * @since 0.1
     */
    @Builder
    public record RecipeEntry(RecipeDescriptor descriptor, String workflowText, Origin origin,
    @Nullable String domainId, String descriptorFile) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public RecipeEntry {
            Objects.requireNonNull(descriptor, "descriptor");
            Objects.requireNonNull(workflowText, "workflowText");
            Objects.requireNonNull(origin, "origin");
            Objects.requireNonNull(descriptorFile, "descriptorFile");
        }

        /** @return the recipe key */
        public String recipeKey() {
            return descriptor.recipeKey();
        }
    }

    /**
     * Builds the registry over the three sources.
     *
     * @param compiled    the compiled built-in and domain recipes
     * @param machineBase the runtime base directory {@code <PM_MCP_BASE>}
     * @param projectRoot the project root; its {@code .marshall/recipes/} is the project's source
     * @return the registry
     * @throws NullPointerException     if an argument or an element is {@code null}
     * @throws IllegalArgumentException if a compiled key occurs twice, a machine or project recipe reuses a compiled
     *                                  key, a descriptor has no workflow or a workflow has no descriptor
     */
    public static RecipeRegistry of(List<CompiledRecipe> compiled, Path machineBase, Path projectRoot) {
        Objects.requireNonNull(compiled, "compiled");
        Objects.requireNonNull(machineBase, "machineBase");
        Objects.requireNonNull(projectRoot, "projectRoot");
        var entries = new LinkedHashMap<String, RecipeEntry>();
        for (var recipe : compiled) {
            Objects.requireNonNull(recipe, "compiled recipe");
            if (entries.containsKey(recipe.recipeKey())) {
                throw new IllegalArgumentException("the recipe key '%s' occurs in two compiled recipes"
                        .formatted(recipe.recipeKey()));
            }
            entries.put(recipe.recipeKey(), new RecipeEntry(recipe.descriptor(), recipe.workflowText(),
                    Origin.COMPILED, recipe.domainId(), "classpath:/recipes/" + recipe.recipeKey()
                    + DESCRIPTOR_SUFFIX));
        }
        var compiledKeys = Set.copyOf(entries.keySet());
        var machine = load(machineBase, MACHINE_DIRECTORY, MACHINE_DIRECTORY, Origin.MACHINE, compiledKeys);
        for (var entry : machine.values()) {
            entries.put(entry.recipeKey(), entry);
        }
        var project = load(projectRoot, PROJECT_DIRECTORY, PROJECT_DIRECTORY, Origin.PROJECT, compiledKeys);
        for (var entry : project.values()) {
            entries.put(entry.recipeKey(), entry);
        }
        return new RecipeRegistry(entries);
    }

    private static Map<String, RecipeEntry> load(Path root, String relativeDirectory, String label, Origin origin,
            Set<String> compiled) {
        if (!exists(root, root.toString())) {
            return Map.of();
        }
        var directory = confinedDirectory(root, relativeDirectory);
        if (directory.isEmpty()) {
            return Map.of();
        }
        var confined = directory.get();
        var descriptors = new TreeMap<String, Path>();
        var workflows = new TreeMap<String, Path>();
        partition(listFiles(confined), descriptors, workflows);
        var entries = new LinkedHashMap<String, RecipeEntry>();
        for (var descriptor : descriptors.entrySet()) {
            entries.put(descriptor.getKey(), loadEntry(descriptor, workflows, label, origin, compiled));
        }
        requireEveryWorkflowHasDescriptor(descriptors, workflows, label);
        return entries;
    }

    /**
     * Confines the recipe directory to its level root after normalisation and link resolution; a symlinked
     * {@code .marshall} or {@code recipes} directory that leaves the checkout (or the machine base) is refused. An
     * absent directory is empty (not an error); a present path that is no directory is refused.
     */
    private static Optional<Path> confinedDirectory(Path root, String relativeDirectory) {
        var outcome = PathConfinement.confine(new WorkspaceRoots(root.toAbsolutePath(), Set.of()), relativeDirectory);
        if (outcome instanceof ConfinementOutcome.Rejected(var reason)) {
            throw new IllegalArgumentException("the recipe directory '%s/%s' is refused: %s".formatted(root,
                    relativeDirectory, reason));
        }
        var directory = ((ConfinementOutcome.Confined) outcome).path();
        if (!exists(directory, labelFor(root, relativeDirectory))) {
            return Optional.empty();
        }
        if (!Files.isDirectory(directory)) {
            throw new IllegalArgumentException("the recipe directory '%s' is no readable directory".formatted(directory));
        }
        return Optional.of(directory);
    }

    private static String labelFor(Path root, String relativeDirectory) {
        return root + "/" + relativeDirectory;
    }

    private static boolean exists(Path path, String description) {
        try {
            Files.readAttributes(path, BasicFileAttributes.class);
            return true;
        } catch (NoSuchFileException _) {
            return false;
        } catch (IOException exception) {
            throw new IllegalArgumentException("the recipe path '%s' cannot be inspected: %s".formatted(description,
                    exception.getMessage()), exception);
        }
    }

    private static List<Path> listFiles(Path directory) {
        try (Stream<Path> listing = Files.list(directory)) {
            return listing.sorted().toList();
        } catch (IOException exception) {
            throw new IllegalArgumentException("the recipe directory '%s' cannot be listed: %s".formatted(directory,
                    exception.getMessage()), exception);
        }
    }

    private static void partition(List<Path> files, Map<String, Path> descriptors, Map<String, Path> workflows) {
        for (var file : files) {
            var name = file.getFileName().toString();
            if (name.endsWith(DESCRIPTOR_SUFFIX)) {
                descriptors.put(name.substring(0, name.length() - DESCRIPTOR_SUFFIX.length()), file);
            } else if (name.endsWith(WORKFLOW_SUFFIX)) {
                workflows.put(name.substring(0, name.length() - WORKFLOW_SUFFIX.length()), file);
            }
        }
    }

    private static RecipeEntry loadEntry(Map.Entry<String, Path> descriptor, Map<String, Path> workflows,
            String label, Origin origin, Set<String> compiled) {
        var fileLabel = label + "/" + descriptor.getKey() + DESCRIPTOR_SUFFIX;
        var workflowFile = workflows.get(descriptor.getKey());
        if (workflowFile == null) {
            throw new IllegalArgumentException("the recipe descriptor '%s' names no workflow beside it"
                    .formatted(fileLabel));
        }
        var descriptorValue = RecipeDescriptorCodec.read(descriptor.getValue(),
                read(descriptor.getValue(), fileLabel));
        if (!descriptorValue.recipeKey().equals(descriptor.getKey())) {
            throw new IllegalArgumentException("the recipe descriptor '%s' declares the key '%s'"
                    .formatted(fileLabel, descriptorValue.recipeKey()));
        }
        if (compiled.contains(descriptorValue.recipeKey())) {
            throw new IllegalArgumentException(
                    "the recipe '%s' at '%s' reuses a compiled recipe key".formatted(descriptorValue.recipeKey(),
                            fileLabel));
        }
        var workflowLabel = label + "/" + descriptor.getKey() + WORKFLOW_SUFFIX;
        var workflowText = decode(read(workflowFile, workflowLabel), workflowLabel);
        return new RecipeEntry(descriptorValue, workflowText, origin, null, fileLabel);
    }

    private static void requireEveryWorkflowHasDescriptor(Map<String, Path> descriptors,
            Map<String, Path> workflows, String label) {
        for (var workflow : workflows.keySet()) {
            if (!descriptors.containsKey(workflow)) {
                throw new IllegalArgumentException("the recipe workflow '%s/%s%s' carries no descriptor"
                        .formatted(label, workflow, WORKFLOW_SUFFIX));
            }
        }
    }

    private static byte[] read(Path file, String label) {
        if (Files.isSymbolicLink(file)) {
            throw new IllegalArgumentException("the recipe file '%s' is a symbolic link".formatted(label));
        }
        try {
            var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile()) {
                throw new IllegalArgumentException("the recipe file '%s' is no regular file".formatted(label));
            }
            if (attributes.size() > MAX_RECIPE_FILE_BYTES) {
                throw tooLarge(label);
            }
            try (InputStream source = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                var bytes = source.readNBytes(MAX_RECIPE_FILE_BYTES + 1);
                if (bytes.length > MAX_RECIPE_FILE_BYTES) {
                    throw tooLarge(label);
                }
                return bytes;
            }
        } catch (NoSuchFileException _) {
            throw new IllegalArgumentException("the recipe file '%s' does not exist".formatted(label));
        } catch (IOException exception) {
            throw new IllegalArgumentException("the recipe file '%s' cannot be read: %s".formatted(label,
                    exception.getMessage()), exception);
        }
    }

    private static IllegalArgumentException tooLarge(String label) {
        return new IllegalArgumentException("the recipe file '%s' holds more than %d bytes"
                .formatted(label, MAX_RECIPE_FILE_BYTES));
    }

    private static String decode(byte[] bytes, String label) {
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException exception) {
            throw new IllegalArgumentException("the recipe workflow '%s' is not UTF-8".formatted(label), exception);
        }
    }

    /** @return every recipe in force by key, in compiled then machine/project order */
    public Map<String, RecipeEntry> recipes() {
        return entries;
    }

    /**
     * @param recipeKey the recipe key
     * @return the recipe in force; empty when the registry holds none of that key
     */
    public Optional<RecipeEntry> find(String recipeKey) {
        return Optional.ofNullable(entries.get(Objects.requireNonNull(recipeKey, "recipeKey")));
    }

    /**
     * @param activeDomainIds the domains active in the project
     * @return the recipes offered in the project: every built-in, machine and project recipe, and the domain recipes
     *         whose domain is active
     */
    public List<RecipeEntry> offered(Set<String> activeDomainIds) {
        Objects.requireNonNull(activeDomainIds, "activeDomainIds");
        var offered = new ArrayList<RecipeEntry>();
        for (var entry : entries.values()) {
            if (entry.origin() != Origin.COMPILED || entry.domainId() == null
                    || activeDomainIds.contains(entry.domainId())) {
                offered.add(entry);
            }
        }
        return List.copyOf(offered);
    }
}
