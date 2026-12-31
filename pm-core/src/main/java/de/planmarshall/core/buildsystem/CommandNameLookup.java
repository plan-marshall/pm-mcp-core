/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.buildsystem;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ArgumentTemplateRules;
import de.planmarshall.core.store.ProjectEnrolment.Argv;

/**
 * Proposes the canonical-template per verb a project really has (Domain Extensions § Commands a Project Names Itself).
 * <p>
 * The lookup is a pure function of the build-system record and the command names the project's descriptor defines:
 * each verb takes the first name of its {@code command_names} list the project defines and the template that calls
 * it. A verb without a defined name is absent from the answer. npm calls {@code run <name>} with the module-argument
 * group {@code --workspace {module}}; {@code pw} calls {@code <name>} with the group {@code {module}}. A project
 * without an enrolled {@code pw} gets no proposal for Python.
 *
 * @since 0.1
 */
@UtilityClass
public class CommandNameLookup {

    /** The build-system id whose project names are the scripts of {@code package.json}. */
    public static final String NPM = "npm";

    /** The build-system id whose project names are the aliases {@code pw} runs. */
    public static final String PYPROJECT = "pyproject";

    /**
     * The lookup's answer: the proposed templates and the other package manager a package names, when it does.
     *
     * @param templates          the proposed canonical template per verb
     * @param otherPackageManager the package manager other than npm the package names; {@code null} when it is npm's
     * @since 0.1
     */
    public record Result(Map<String, Argv> templates, @Nullable String otherPackageManager) {

        /**
         * @throws NullPointerException if the template map is {@code null}
         */
        public Result {
            templates = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(templates, "templates")));
        }
    }

    /**
     * Answers the proposal for a package directory. For the npm record it asks the one package-manager check and
     * proposes nothing for a package of another manager or one whose descriptor cannot be checked, naming the manager
     * it found; another record, such as pyproject, is not selected by the JavaScript package manager.
     *
     * @param packageRoot       the directory of the package
     * @param workspaceRoot     the root the npm package directory may resolve its workspace owner within
     * @param buildSystemRecord the build-system record whose {@code command_names} are looked up
     * @param names             the command names the project's descriptor defines
     * @param pwEnrolled        whether the project has the wrapper {@code pw} enrolled
     * @return the proposed templates and the other package manager found, if any
     */
    public static Result lookup(Path packageRoot, Path workspaceRoot, BuildSystemRecord buildSystemRecord,
            Set<String> names, boolean pwEnrolled) {
        if (!NPM.equals(buildSystemRecord.buildSystemId())) {
            return new Result(propose(buildSystemRecord, names, pwEnrolled), null);
        }
        return switch (OtherPackageManager.inspectInWorkspace(packageRoot, workspaceRoot)) {
            case OtherPackageManager.Inspection.Other(var manager) ->
                new Result(Map.of(), manager);
            case OtherPackageManager.Inspection.Unchecked _ -> new Result(Map.of(), null);
            case OtherPackageManager.Inspection.Npm _ ->
                new Result(propose(buildSystemRecord, names, pwEnrolled), null);
        };
    }

    /**
     * Answers the proposed canonical template per verb.
     *
     * @param buildSystemRecord the build-system record whose {@code command_names} are looked up
     * @param names             the command names the project's descriptor defines
     * @param pwEnrolled        whether the project has the wrapper {@code pw} enrolled
     * @return the proposed template per verb; empty when the build system proposes nothing or no name is defined
     */
    public static Map<String, Argv> propose(BuildSystemRecord buildSystemRecord, Set<String> names,
            boolean pwEnrolled) {
        Objects.requireNonNull(buildSystemRecord, "buildSystemRecord");
        Objects.requireNonNull(names, "names");
        if (PYPROJECT.equals(buildSystemRecord.buildSystemId()) && !pwEnrolled) {
            return Map.of();
        }
        var proposals = new LinkedHashMap<String, Argv>();
        for (var entry : buildSystemRecord.commandNames().entrySet()) {
            if (ArgumentTemplateRules.SERVER_ONLY_VERBS.contains(entry.getKey())) {
                continue;
            }
            for (var name : entry.getValue()) {
                if (names.contains(name)) {
                    proposals.put(entry.getKey(), template(buildSystemRecord.buildSystemId(), name));
                    break;
                }
            }
        }
        return Collections.unmodifiableMap(proposals);
    }

    private static Argv template(String buildSystemId, String name) {
        if (NPM.equals(buildSystemId)) {
            return new Argv(List.of(new Argv.Literal("run"), new Argv.Literal(name),
                    new Argv.ModuleGroup(List.of("--workspace", "{module}"))));
        }
        return new Argv(List.of(new Argv.Literal(name), new Argv.ModuleGroup(List.of("{module}"))));
    }
}
