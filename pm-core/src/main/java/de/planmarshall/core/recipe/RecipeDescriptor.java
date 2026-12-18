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

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.validation.ConventionalCommitValidator;
import de.planmarshall.core.store.OutlineRecord.ChangeType;

/**
 * The declarative descriptor of one recipe ({@code recipe-descriptor-v1.schema.json}; Domain Extensions § A Recipe Is
 * a Workflow). A recipe is its descriptor and its workflow and no other file: the descriptor names the key, what the
 * recipe does and the target harvester and deliverable template its workflow runs, and it carries no execution-profile
 * seed ({@code lane}) and no skill of its own ({@code skill_uri}). The workflow is the file of the same id beside the
 * descriptor.
 *
 * @param formatVersion      the descriptor format version, {@code 1}
 * @param recipeKey          the registry key, at most 37 characters so the recipe plan id fits the plan_id grammar
 * @param displayName        the name the operator sees, 3 to 100 characters
 * @param description        what the recipe does, shown at the operator's choice
 * @param domain             the owning domain; {@code null} for a built-in recipe
 * @param scope              the reach of the harvest
 * @param defaultChangeType  the change type of the deliverables the recipe derives, one of the closed {@code change_type}
 *                           values
 * @param parametersSchema   the recipe's free input schema as the JSON object text; {@code null} when the recipe takes
 *                           no parameters
 * @param prTitleTemplate    the Conventional Commit title template, 1 to 72 characters
 * @param targetHarvester    the deterministic harvester of the recipe's targets
 * @param deliverableTemplate the template of the deliverables the harvester derives
 * @since 0.1
 */
@Builder
public record RecipeDescriptor(int formatVersion, String recipeKey, String displayName, String description,
@Nullable String domain, Scope scope, String defaultChangeType, @Nullable String parametersSchema,
String prTitleTemplate, TargetHarvester targetHarvester, DeliverableTemplate deliverableTemplate) {

    /** The one descriptor format version. */
    public static final int FORMAT_VERSION = 1;

    /** The most characters a recipe key may have (Identifier Registry § Recipe Plan ID). */
    public static final int MAX_RECIPE_KEY_LENGTH = 37;

    /** The rough grammar of a recipe key; the separator rules are checked beside it. */
    private static final Pattern RECIPE_KEY = Pattern.compile("[a-z][a-z0-9-]*");

    private static final Pattern PROJECT_SCRIPT_ID = Pattern.compile("^[a-z][a-z0-9-]{0,63}$");

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a member lies outside its schema bound
     */
    public RecipeDescriptor {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("A recipe descriptor is format version %d: %d"
                    .formatted(FORMAT_VERSION, formatVersion));
        }
        Objects.requireNonNull(recipeKey, "recipeKey");
        if (!isValidRecipeKey(recipeKey)) {
            throw new IllegalArgumentException("'recipe_key' is no recipe key of at most %d characters: %s"
                    .formatted(MAX_RECIPE_KEY_LENGTH, recipeKey));
        }
        Objects.requireNonNull(displayName, "displayName");
        var displayNameLength = displayName.codePointCount(0, displayName.length());
        if (displayNameLength < 3 || displayNameLength > 100) {
            throw new IllegalArgumentException("'display_name' must have 3 to 100 characters");
        }
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(defaultChangeType, "defaultChangeType");
        if (ChangeType.fromWireName(defaultChangeType).isEmpty()) {
            throw new IllegalArgumentException("'default_change_type' is no change type: " + defaultChangeType);
        }
        if (parametersSchema != null) {
            parametersSchema = parametersSchema.strip();
            if (parametersSchema.isBlank()) {
                throw new IllegalArgumentException("'parameters_schema' must be a JSON object when present");
            }
            RecipeDescriptorCodec.requireParametersSchema(parametersSchema);
        }
        Objects.requireNonNull(prTitleTemplate, "prTitleTemplate");
        var titleLength = prTitleTemplate.codePointCount(0, prTitleTemplate.length());
        if (titleLength < 1 || titleLength > 72) {
            throw new IllegalArgumentException("'pr_title_template' must have 1 to 72 characters");
        }
        validateTitleTemplate(prTitleTemplate, RecipeDescriptorCodec.parameterNames(parametersSchema));
        if (!new ConventionalCommitValidator().validate(prTitleTemplate).isEmpty()) {
            throw new IllegalArgumentException("'pr_title_template' is no Conventional Commit title");
        }
        Objects.requireNonNull(targetHarvester, "targetHarvester");
        Objects.requireNonNull(deliverableTemplate, "deliverableTemplate");
    }

    private static void validateTitleTemplate(String template, Set<String> bindings) {
        requireSingleLineTitle(template);
        var placeholderStart = -1;
        for (var index = 0; index < template.length(); index++) {
            var character = template.charAt(index);
            if (character == '{') {
                if (placeholderStart >= 0) {
                    throw malformedPlaceholder();
                }
                placeholderStart = index;
            } else if (character == '}') {
                if (placeholderStart < 0) {
                    throw malformedPlaceholder();
                }
                requireBoundPlaceholder(template, placeholderStart, index, bindings);
                placeholderStart = -1;
            }
        }
        if (placeholderStart >= 0) {
            throw malformedPlaceholder();
        }
    }

    private static void requireSingleLineTitle(String template) {
        if (template.indexOf('\n') >= 0 || template.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("'pr_title_template' must be a single line");
        }
    }

    private static void requireBoundPlaceholder(String template, int start, int end, Set<String> bindings) {
        var name = template.substring(start + 1, end);
        if (!bindings.contains(name)) {
            throw new IllegalArgumentException("'pr_title_template' names the unbound placeholder '%s'".formatted(name));
        }
    }

    private static IllegalArgumentException malformedPlaceholder() {
        return new IllegalArgumentException("'pr_title_template' has a malformed placeholder");
    }

    /**
     * @param recipeKey a candidate recipe key
     * @return whether the key is a recipe key of at most 37 characters
     */
    public static boolean isValidRecipeKey(String recipeKey) {
        return recipeKey.length() <= MAX_RECIPE_KEY_LENGTH && RECIPE_KEY.matcher(recipeKey).matches()
                && !recipeKey.endsWith("-") && !recipeKey.contains("--");
    }

    /**
     * @return whether the recipe takes the sources of a request ({@code target_harvester.kind: request_scoped})
     */
    public boolean takesSources() {
        return targetHarvester.kind() == TargetHarvester.Kind.REQUEST_SCOPED;
    }

    /** @return the owning domain; empty for a built-in recipe */
    public Optional<String> domainId() {
        return Optional.ofNullable(domain);
    }

    /** @return the parameters schema; empty when the recipe takes no parameters */
    public Optional<String> parametersSchemaText() {
        return Optional.ofNullable(parametersSchema);
    }

    /** The reach of a recipe's harvest. */
    public enum Scope {
        /** The targets lie inside the modules the operator chose in its parameters. */
        MODULE("module"),
        /** The whole checkout of the plan. */
        CODEBASE_WIDE("codebase_wide");

        private final String wireName;

        Scope(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value in the descriptor JSON */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the value in the descriptor JSON
         * @return the scope of that value; empty when no scope has it
         */
        public static Optional<Scope> fromWireName(String wireName) {
            for (var scope : values()) {
                if (scope.wireName.equals(wireName)) {
                    return Optional.of(scope);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * The deterministic target harvester of a recipe.
     *
     * @param kind             the harvester kind
     * @param projectScriptId  an enrolled project script id; required for {@code project_script} and optional,
     *                         {@code null} when absent, for the other kinds
     * @since 0.1
     */
    public record TargetHarvester(Kind kind, @Nullable String projectScriptId) {

        /**
         * @throws NullPointerException     if the kind is {@code null}
         * @throws IllegalArgumentException if a project-script harvester names no script or the script id breaks its
         *                                  grammar
         */
        public TargetHarvester {
            Objects.requireNonNull(kind, "kind");
            if (kind == Kind.PROJECT_SCRIPT && projectScriptId == null) {
                throw new IllegalArgumentException("a project_script harvester names its project_script_id");
            }
            if (projectScriptId != null && !PROJECT_SCRIPT_ID.matcher(projectScriptId).matches()) {
                throw new IllegalArgumentException("'project_script_id' is no project script id: "
                        + projectScriptId);
            }
        }

        /** The closed set of target harvester kinds. */
        public enum Kind {
            /** Enumerates the discovered modules. */
            DISCOVERED_MODULES("discovered_modules"),
            /** Enumerates the packages of a module. */
            MODULE_PACKAGES("module_packages"),
            /** Scans markdown sections. */
            MARKDOWN_SECTIONS("markdown_sections"),
            /** Scans ASCII diagram blocks. */
            ASCII_DIAGRAM_BLOCKS("ascii_diagram_blocks"),
            /** Selects stalled lessons. */
            STALLED_LESSONS("stalled_lessons"),
            /** Harvests the plan's footprint diff. */
            FOOTPRINT_DIFF("footprint_diff"),
            /** Calls an enrolled project script. */
            PROJECT_SCRIPT("project_script"),
            /** Takes no harvest; the recipe takes the sources of a request. */
            REQUEST_SCOPED("request_scoped");

            private final String wireName;

            Kind(String wireName) {
                this.wireName = wireName;
            }

            /** @return the value in the descriptor JSON */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the value in the descriptor JSON
             * @return the kind of that value; empty when no kind has it
             */
            public static Optional<Kind> fromWireName(String wireName) {
                for (var kind : values()) {
                    if (kind.wireName.equals(wireName)) {
                        return Optional.of(kind);
                    }
                }
                return Optional.empty();
            }
        }
    }

    /**
     * The template of the deliverables the recipe's harvester derives.
     *
     * @param granularity   the granularity of a derived deliverable
     * @param profile       the task profile of the derived deliverables
     * @param titlePattern  the title pattern of a derived deliverable
     * @param steps         the steps of a derived deliverable
     * @since 0.1
     */
    @Builder
    public record DeliverableTemplate(Granularity granularity, Profile profile, String titlePattern,
    List<String> steps) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public DeliverableTemplate {
            Objects.requireNonNull(granularity, "granularity");
            Objects.requireNonNull(profile, "profile");
            Objects.requireNonNull(titlePattern, "titlePattern");
            steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
        }

        /** The granularity of a derived deliverable. */
        public enum Granularity {
            /** One deliverable per harvested target. */
            PER_TARGET("per_target"),
            /** One deliverable per module. */
            PER_MODULE("per_module"),
            /** One deliverable for the whole plan. */
            SINGLE_PLAN_WIDE("single_plan_wide");

            private final String wireName;

            Granularity(String wireName) {
                this.wireName = wireName;
            }

            /** @return the value in the descriptor JSON */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the value in the descriptor JSON
             * @return the granularity of that value; empty when none has it
             */
            public static Optional<Granularity> fromWireName(String wireName) {
                for (var value : values()) {
                    if (value.wireName.equals(wireName)) {
                        return Optional.of(value);
                    }
                }
                return Optional.empty();
            }
        }

        /** The task profile of a derived deliverable. */
        public enum Profile {
            /** Production code. */
            IMPLEMENTATION("implementation"),
            /** Module tests. */
            MODULE_TESTING("module_testing"),
            /** Multi-module and end-to-end tests. */
            INTEGRATION_TESTING("integration_testing"),
            /** Verification without a change. */
            VERIFICATION("verification"),
            /** Documentation. */
            DOCUMENTATION("documentation");

            private final String wireName;

            Profile(String wireName) {
                this.wireName = wireName;
            }

            /** @return the value in the descriptor JSON */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the value in the descriptor JSON
             * @return the profile of that value; empty when none has it
             */
            public static Optional<Profile> fromWireName(String wireName) {
                for (var value : values()) {
                    if (value.wireName.equals(wireName)) {
                        return Optional.of(value);
                    }
                }
                return Optional.empty();
            }
        }
    }
}
