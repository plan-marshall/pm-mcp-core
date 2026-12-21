/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.recipe.RecipeDescriptor;
import de.planmarshall.core.recipe.RecipeRegistry;
import de.planmarshall.core.store.ConfinementOutcome;
import de.planmarshall.core.store.MachineUnitStore;
import de.planmarshall.core.store.PathConfinement;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The unit names and their confined target paths (Workflow DSL § Designing a Process, item 6). Every act that names a
 * unit accepts only a name of the canonical unit-name grammar — the identifier registry's {@code state_id} for a
 * workflow unit (no path separator, no {@code ..}, no absolute path), the recipe key grammar for a recipe's workflow —
 * and writes or deletes only after the resolved path lies inside its target directory
 * ({@code <PM_MCP_BASE>/workflows/}, {@code <PM_MCP_BASE>/recipes/}, {@code .marshall/config/},
 * {@code .marshall/recipes/}) after normalisation and the resolution of links.
 * <p>
 * A malformed name or a path outside its directory is refused {@value #UNIT_NAME_INVALID} before anything is read,
 * written or removed; a well-formed name that {@link DesignableUnits} does not list as designable for its kind (a
 * compiled-only unit, an axis variant outside its closed list, a built-in or domain recipe key) is refused
 * {@value #UNIT_NOT_DESIGNABLE}. Both are values, never exceptions.
 *
 * @since 0.1
 */
@UtilityClass
public class UnitNames {

    /** The refusal of a name outside the canonical unit-name grammar or a path outside its target directory. */
    public static final String UNIT_NAME_INVALID = "unit_name_invalid";

    /** The refusal of a well-formed name the designable set does not list for its kind. */
    public static final String UNIT_NOT_DESIGNABLE = "unit_not_designable";

    /** The refusal when the confined store could not be written or deleted. */
    public static final String UNIT_STORE_IO_FAILED = "unit_store_io_failed";

    /** The longest {@code state_id} the identifier registry admits. */
    public static final int MAX_STATE_ID_LENGTH = 64;

    private static final int MAX_SEGMENT_LENGTH = 32;

    /** What a named unit is: a workflow unit in the unit store or a recipe's workflow. */
    public enum Kind {

        /** A workflow unit, under {@code <PM_MCP_BASE>/workflows/} or {@code .marshall/config/}. */
        WORKFLOW,

        /** A recipe's workflow, under {@code <PM_MCP_BASE>/recipes/} or {@code .marshall/recipes/}. */
        RECIPE
    }

    /**
     * What naming a unit resolved to.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Accepted, Refused {
    }

    /**
     * The name was accepted and the confined path resolved (and, for a placing or a removing, the file change was
     * made).
     *
     * @param file the canonical confined file path
     * @since 0.1
     */
    public record Accepted(Path file) implements Outcome {

        /** @throws NullPointerException if the file is {@code null} */
        public Accepted {
            Objects.requireNonNull(file, "file");
        }
    }

    /**
     * The name was refused before anything was read, written or removed.
     *
     * @param code   {@value #UNIT_NAME_INVALID}, {@value #UNIT_NOT_DESIGNABLE} or {@value #UNIT_STORE_IO_FAILED}
     * @param detail what was refused
     * @since 0.1
     */
    public record Refused(String code, String detail) implements Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * @param kind a kind of named unit
     * @param name the candidate name
     * @return whether the name follows the canonical grammar of the kind
     * @throws NullPointerException if an argument is {@code null}
     */
    public static boolean isValidName(Kind kind, String name) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(name, "name");
        return switch (kind) {
            case WORKFLOW -> isStateId(name);
            case RECIPE -> RecipeDescriptor.isValidRecipeKey(name);
        };
    }

    private static boolean isStateId(String name) {
        if (name.isEmpty() || name.length() > MAX_STATE_ID_LENGTH) {
            return false;
        }
        for (var segment : name.split("\\.", -1)) {
            if (!isStateIdSegment(segment)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isStateIdSegment(String segment) {
        if (segment.isEmpty() || segment.length() > MAX_SEGMENT_LENGTH) {
            return false;
        }
        if (segment.charAt(0) < 'a' || segment.charAt(0) > 'z') {
            return false;
        }
        for (var index = 1; index < segment.length(); index++) {
            if (!isStateIdPart(segment.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isStateIdPart(int ch) {
        return ch >= 'a' && ch <= 'z' || ch >= '0' && ch <= '9' || ch == '_' || ch == '-';
    }

    /**
     * Validates a unit name, its designability for the kind and the confinement of its target path, without touching
     * the filesystem.
     *
     * @param level              the target level, {@link UnitResolver.Level#MACHINE} or
     *                           {@link UnitResolver.Level#PROJECT}
     * @param kind               the kind of named unit
     * @param name               the unit name (a workflow unit's identifier or a recipe's key)
     * @param machineBase        the runtime base directory {@code <PM_MCP_BASE>}
     * @param projectRoot        the project root
     * @param compiledRecipeKeys the keys of the built-in and domain recipes, which are compiled only
     * @return the confined file path, or the refusal
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Outcome confine(UnitResolver.Level level, Kind kind, String name, Path machineBase,
            Path projectRoot, Collection<String> compiledRecipeKeys) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(machineBase, "machineBase");
        Objects.requireNonNull(projectRoot, "projectRoot");
        Objects.requireNonNull(compiledRecipeKeys, "compiledRecipeKeys");
        if (!isValidName(kind, name)) {
            return new Refused(UNIT_NAME_INVALID, "the unit name '%s' is not a canonical %s name".formatted(name,
                    kind.name().toLowerCase(Locale.ROOT)));
        }
        if (kind == Kind.WORKFLOW && !DesignableUnits.isDesignable(name)) {
            return new Refused(UNIT_NOT_DESIGNABLE, "the unit '%s' is not designable".formatted(name));
        }
        if (kind == Kind.RECIPE
                && DesignableUnits.recipeVerdict(name, compiledRecipeKeys) != DesignableUnits.Verdict.DESIGNABLE) {
            return new Refused(UNIT_NOT_DESIGNABLE, "the recipe key '%s' belongs to a built-in or domain recipe"
                    .formatted(name));
        }
        if (level == UnitResolver.Level.COMPILED) {
            throw new IllegalArgumentException("the compiled level holds no unit target");
        }
        var root = (level == UnitResolver.Level.MACHINE ? machineBase : projectRoot).toAbsolutePath();
        var directory = relativeDirectory(level, kind);
        var file = relativeFile(level, kind, name);
        var roots = new WorkspaceRoots(root, Set.of());
        var confinedDirectory = PathConfinement.confine(roots, directory);
        if (confinedDirectory instanceof ConfinementOutcome.Rejected(var reason)) {
            return new Refused(UNIT_NAME_INVALID, "the unit directory '%s' is refused: %s".formatted(directory,
                    reason));
        }
        var directoryPath = ((ConfinementOutcome.Confined) confinedDirectory).path();
        var confinedFile = PathConfinement.confine(roots, file);
        if (confinedFile instanceof ConfinementOutcome.Rejected(var reason)) {
            return new Refused(UNIT_NAME_INVALID, "the unit path '%s' is refused: %s".formatted(file,
                    reason));
        }
        var filePath = ((ConfinementOutcome.Confined) confinedFile).path();
        if (!filePath.startsWith(directoryPath) || filePath.equals(directoryPath)) {
            return new Refused(UNIT_NAME_INVALID, "the unit path '%s' leaves its directory '%s'".formatted(name,
                    directory));
        }
        if (Files.isSymbolicLink(root.resolve(file))) {
            return new Refused(UNIT_NAME_INVALID, "the unit path '%s' is a symbolic link".formatted(file));
        }
        return new Accepted(filePath);
    }

    /**
     * Places a unit at the level: validates its name, designability and confinement, then stages its text beside the
     * target and replaces the target atomically where the filesystem supports it.
     *
     * @param level              the target level
     * @param kind               the kind of named unit
     * @param name               the unit name
     * @param text               the text to write
     * @param machineBase        the runtime base directory
     * @param projectRoot        the project root
     * @param compiledRecipeKeys the keys of the built-in and domain recipes
     * @return the confined file path after the write, or the refusal; nothing is touched on a refusal
     */
    public static Outcome place(UnitResolver.Level level, Kind kind, String name, String text, Path machineBase,
            Path projectRoot, Collection<String> compiledRecipeKeys) {
        Objects.requireNonNull(text, "text");
        var confined = confine(level, kind, name, machineBase, projectRoot, compiledRecipeKeys);
        if (!(confined instanceof Accepted(var file))) {
            return confined;
        }
        var parent = file.getParent();
        if (parent == null) {
            return new Refused(UNIT_STORE_IO_FAILED, "the unit file '%s' has no parent directory".formatted(file));
        }
        var created = new ArrayList<Path>();
        try {
            created.addAll(createDirectories(parent));
            writeStaged(parent, file, text);
            return confined;
        } catch (IOException exception) {
            deleteCreatedDirectories(created);
            return new Refused(UNIT_STORE_IO_FAILED, "the unit file '%s' cannot be written: %s".formatted(file,
                    exception.getMessage()));
        }
    }

    private static void writeStaged(Path parent, Path target, String text) throws IOException {
        var staged = Files.createTempFile(parent, ".unit-", ".tmp");
        try {
            Files.writeString(staged, text, StandardCharsets.UTF_8);
            moveReplacing(staged, target);
        } catch (IOException exception) {
            deleteQuietly(staged);
            throw exception;
        }
    }

    private static List<Path> createDirectories(Path directory) throws IOException {
        var missing = new ArrayList<Path>();
        for (var current = directory; current != null && !Files.exists(current); current = current.getParent()) {
            missing.add(current);
        }
        var created = new ArrayList<Path>();
        for (var index = missing.size() - 1; index >= 0; index--) {
            var path = missing.get(index);
            try {
                Files.createDirectory(path);
                created.add(path);
            } catch (FileAlreadyExistsException exception) {
                if (!Files.isDirectory(path)) {
                    throw exception;
                }
            } catch (IOException exception) {
                deleteCreatedDirectories(created);
                throw exception;
            }
        }
        return created;
    }

    /**
     * Replaces the target atomically; a filesystem without atomic replacement refuses the placement instead of risking
     * an undefined target on a failed non-atomic replace.
     */
    private static void moveReplacing(Path source, Path target) throws IOException {
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException _) {
            // Best-effort cleanup: the original refusal code is returned, so a cleanup failure leaves residue.
        }
    }

    private static void deleteCreatedDirectories(List<Path> created) {
        for (var index = created.size() - 1; index >= 0; index--) {
            try {
                Files.deleteIfExists(created.get(index));
            } catch (IOException _) {
                // Best-effort cleanup: a non-empty or unremovable directory can remain after a refused placement.
            }
        }
    }

    /**
     * Removes a unit at the level: validates its name, designability and confinement, then deletes the confined file
     * when it exists.
     *
     * @param level              the target level
     * @param kind               the kind of named unit
     * @param name               the unit name
     * @param machineBase        the runtime base directory
     * @param projectRoot        the project root
     * @param compiledRecipeKeys the keys of the built-in and domain recipes
     * @return the confined file path after the delete, or the refusal; nothing is touched on a refusal
     */
    public static Outcome remove(UnitResolver.Level level, Kind kind, String name, Path machineBase, Path projectRoot,
            Collection<String> compiledRecipeKeys) {
        var confined = confine(level, kind, name, machineBase, projectRoot, compiledRecipeKeys);
        if (!(confined instanceof Accepted(var file))) {
            return confined;
        }
        try {
            Files.deleteIfExists(file);
            return confined;
        } catch (IOException exception) {
            return new Refused(UNIT_STORE_IO_FAILED, "the unit file '%s' cannot be removed: %s".formatted(file,
                    exception.getMessage()));
        }
    }

    private static String relativeDirectory(UnitResolver.Level level, Kind kind) {
        return switch (level) {
            case MACHINE -> kind == Kind.WORKFLOW ? MachineUnitStore.DIRECTORY : RecipeRegistry.MACHINE_DIRECTORY;
            case PROJECT -> kind == Kind.WORKFLOW ? stripTrailingSeparator(ProjectUnitLoader.CONFIG_DIRECTORY)
                    : RecipeRegistry.PROJECT_DIRECTORY;
            case COMPILED -> throw new IllegalArgumentException("the compiled level holds no unit target");
        };
    }

    private static String relativeFile(UnitResolver.Level level, Kind kind, String name) {
        var directory = relativeDirectory(level, kind);
        var file = kind == Kind.WORKFLOW ? DesignableUnits.fileName(name) : name + DesignableUnits.FILE_SUFFIX;
        return directory + "/" + file;
    }

    private static String stripTrailingSeparator(String directory) {
        return directory.endsWith("/") ? directory.substring(0, directory.length() - 1) : directory;
    }
}
