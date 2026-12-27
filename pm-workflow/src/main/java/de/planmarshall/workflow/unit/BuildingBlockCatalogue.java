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

import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.RoleSet;
import de.planmarshall.core.role.RoleSetKind;
import de.planmarshall.core.spi.FreeParam;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.InputDecl;
import de.planmarshall.workflow.ast.InputType;
import de.planmarshall.workflow.ast.LinkForm;
import de.planmarshall.workflow.ast.LinkRelation;
import de.planmarshall.workflow.ast.UnitFrontmatter.InterfaceElement;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.dsl.GrammarClause;
import de.planmarshall.workflow.dsl.GuardKind;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.verify.ConfigKeyRegistry;
import de.planmarshall.workflow.verify.DeclarationBounds;
import de.planmarshall.workflow.verify.EntityKind;
import de.planmarshall.workflow.verify.EntityKindRegistry;

/**
 * The catalogue of building blocks the process designer offers (Workflow DSL § Designing a Process, items 1 and 2).
 * <p>
 * A catalogue is built for one scope: the project scope lists what a project resolves (its copies over the machine's
 * over the compiled defaults, its effective role set); the machine scope lists the compiled and machine-level units
 * only and never a project copy, with the machine's role set. Every list is generated from its registry — the
 * {@link PrimitiveRegistry} for the primitives of {@code do}, {@code auto}, {@code job} and {@code guard}, the guard
 * kinds of the parser, {@link LinkRelation} and {@link LinkForm}, the verified units of the resolved levels, the
 * effective {@link RoleSet}, {@link DeclarationBounds} and the grammar clauses of {@link WorkflowParser} — and never
 * from a list kept apart.
 * <p>
 * Each offered block carries the text the designer inserts; a block whose template cannot be formed (an engine-owned
 * relation, a role when no entity kind's return-evaluation primitive is registered, a form when no primitive carries
 * the matching free-parameter shape) carries no template and is not offered by {@link Catalogue#blocks()}. The
 * template text is valid in a unit that carries the block's context: the catalogue test inserts every offered block
 * into a fixture unit and validates it.
 * <p>
 * The catalogue carries the runtime version the caller passes and a SHA-256 digest over its whole content: a change
 * of the version, of any resolved unit copy or of the effective role set changes the digest; an unchanged input
 * leaves it equal.
 *
 * @since 0.1
 */
@UtilityClass
public class BuildingBlockCatalogue {

    /** The project scope: project, machine and compiled copies and the project's effective role set. */
    public static final String PROJECT = "project";

    /** The machine scope: machine and compiled copies only and the machine's role set. */
    public static final String MACHINE = "machine";

    /**
     * The scope a catalogue is built for.
     *
     * @since 0.1
     */
    public enum Scope {

        /** The project scope: the project's copies over the machine's over the compiled defaults. */
        PROJECT("project"),

        /** The machine scope: the compiled and machine-level units and the machine's role set. */
        MACHINE("machine");

        private final String wireName;

        Scope(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the value of the scope in a representation
         */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The way a primitive is used in a unit.
     *
     * @since 0.1
     */
    public enum PrimitiveUse {

        /** The {@code do} action of a link. */
        DO("do"),

        /** The {@code auto} state body. */
        AUTO("auto"),

        /** The {@code job} state body. */
        JOB("job"),

        /** The {@code predicate:} guard atom. */
        GUARD("guard");

        private final String wireName;

        PrimitiveUse(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the keyword of the use
         */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One component of a primitive's parameter record.
     *
     * @param name      the component name
     * @param type      the component type
     * @param free      whether the component carries {@link FreeParam}
     * @param minLength the least text length of a free parameter, or {@code null} when it is not free
     * @param maxLength the greatest text length of a free parameter, or {@code null} when it is not free
     * @since 0.1
     */
    @Builder
    public record Parameter(String name, String type, boolean free, @Nullable Integer minLength,
    @Nullable Integer maxLength) {
    }

    /**
     * One outcome of a primitive.
     *
     * @param wireName     the outcome's wire name
     * @param outcomeClass the outcome class wire name
     * @param startsJob    whether the outcome starts a job
     * @since 0.1
     */
    public record Outcome(String wireName, String outcomeClass, boolean startsJob) {
    }

    /**
     * One building block for a primitive in one use.
     *
     * @param use        the use of the primitive
     * @param id         the primitive id
     * @param parameters the parameter record components
     * @param outcomes   the primitive's outcomes
     * @param template   the text the designer inserts
     * @since 0.1
     */
    @Builder
    public record PrimitiveBlock(PrimitiveUse use, String id, List<Parameter> parameters, List<Outcome> outcomes,
    String template) {

        /** @throws NullPointerException if any argument is {@code null} */
        public PrimitiveBlock {
            Objects.requireNonNull(use, "use");
            Objects.requireNonNull(id, "id");
            parameters = List.copyOf(parameters);
            outcomes = List.copyOf(outcomes);
            Objects.requireNonNull(template, "template");
        }
    }

    /**
     * One guard building block: a condition kind or a combinator.
     *
     * @param id       the condition kind or combinator keyword
     * @param template the guard line the designer inserts, or {@code null} when it cannot be formed
     * @since 0.1
     */
    public record GuardBlock(String id, @Nullable String template) {

        /** @throws NullPointerException if the id is {@code null} */
        public GuardBlock {
            Objects.requireNonNull(id, "id");
        }
    }

    /**
     * One link relation with its forms.
     *
     * @param relation    the relation keyword
     * @param defaultForm the form a clause omitting its form takes
     * @param forms       the allowed forms in {@link LinkForm} order
     * @param declarable  whether a unit may declare a link of the relation
     * @param template    the example link state, or {@code null} when it cannot be formed
     * @since 0.1
     */
    @Builder
    public record LinkRelationBlock(String relation, String defaultForm, List<String> forms, boolean declarable,
    @Nullable String template) {

        /** @throws NullPointerException if a required component is {@code null} */
        public LinkRelationBlock {
            Objects.requireNonNull(relation, "relation");
            Objects.requireNonNull(defaultForm, "defaultForm");
            forms = List.copyOf(forms);
        }
    }

    /**
     * One link form.
     *
     * @param form     the form keyword
     * @param template the example link state, or {@code null} when it cannot be formed
     * @since 0.1
     */
    public record LinkFormBlock(String form, @Nullable String template) {

        /** @throws NullPointerException if the form is {@code null} */
        public LinkFormBlock {
            Objects.requireNonNull(form, "form");
        }
    }

    /**
     * One declared entry or exit of a sub-workflow.
     *
     * @param name        the entry or exit name
     * @param description what a caller hands over or may assume, or {@code null}
     * @since 0.1
     */
    public record InterfaceEntry(String name, @Nullable String description) {

        /** @throws NullPointerException if the name is {@code null} */
        public InterfaceEntry {
            Objects.requireNonNull(name, "name");
        }
    }

    /**
     * One parameter (input) declared by a sub-workflow.
     *
     * @param name        the input name
     * @param type        the type source text
     * @param optional    whether the optional form is declared
     * @param defaultValue the default value in source form, or {@code null}
     * @param fallback    the fallback configuration key, or {@code null}
     * @param description the description, or {@code null}
     * @since 0.1
     */
    @Builder
    public record ParameterDecl(String name, String type, boolean optional, @Nullable String defaultValue,
    @Nullable String fallback, @Nullable String description) {
    }

    /**
     * One call template of a sub-workflow entry.
     *
     * @param entry    the entry name
     * @param template the text the designer inserts
     * @since 0.1
     */
    public record CallTemplate(String entry, String template) {

        /** @throws NullPointerException if a component is {@code null} */
        public CallTemplate {
            Objects.requireNonNull(entry, "entry");
            Objects.requireNonNull(template, "template");
        }
    }

    /**
     * One reusable or compiled sub-workflow of the scope.
     *
     * @param id          the unit id
     * @param name        the frontmatter name
     * @param description the frontmatter description
     * @param type        the frontmatter type wire name
     * @param scope       the workflow scope wire name
     * @param level       the level in force for the unit
     * @param entries     the declared entries
     * @param exits       the declared exit names
     * @param parameters  the declared inputs
     * @param calls       one call template per declared entry
     * @since 0.1
     */
    @Builder
    public record SubWorkflowBlock(String id, String name, String description, String type, String scope, String level,
    List<InterfaceEntry> entries, List<String> exits, List<ParameterDecl> parameters, List<CallTemplate> calls) {

        /** @throws NullPointerException if a required component is {@code null} */
        public SubWorkflowBlock {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(level, "level");
            entries = List.copyOf(entries);
            exits = List.copyOf(exits);
            parameters = List.copyOf(parameters);
            calls = List.copyOf(calls);
        }
    }

    /**
     * One role of the effective role set.
     *
     * @param name        the role name
     * @param roleClass   the role class wire name
     * @param description what the role is for
     * @param template    the example model task state, or {@code null} when it cannot be formed
     * @since 0.1
     */
    @Builder
    public record RoleBlock(String name, String roleClass, String description, @Nullable String template) {

        /** @throws NullPointerException if a required component is {@code null} */
        public RoleBlock {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(roleClass, "roleClass");
            Objects.requireNonNull(description, "description");
        }
    }

    /**
     * One declarable parameter of a unit with its compiled bound.
     *
     * @param unitId   the identifier of the unit whose schema declares the parameter
     * @param name     the parameter name
     * @param bound    the compiled bound text
     * @param shipped  the shipped value in source form
     * @param template the declaration line the designer inserts
     * @since 0.1
     */
    @Builder
    public record DeclarationBlock(String unitId, String name, String bound, String shipped, String template) {

        /** @throws NullPointerException if a component is {@code null} */
        public DeclarationBlock {
            Objects.requireNonNull(unitId, "unitId");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(bound, "bound");
            Objects.requireNonNull(shipped, "shipped");
            Objects.requireNonNull(template, "template");
        }
    }

    /**
     * One keyword or clause of the grammar with its template.
     *
     * @param keyword     the clause keyword
     * @param description what the clause writes
     * @param template    the concrete source template derived from the assembly's registries, or {@code null} when
     *                    the registry cannot form it
     * @since 0.1
     */
    public record KeywordBlock(String keyword, String description, @Nullable String template) {

        /** @throws NullPointerException if a required component is {@code null} */
        public KeywordBlock {
            Objects.requireNonNull(keyword, "keyword");
            Objects.requireNonNull(description, "description");
        }
    }

    /**
     * One offered block with its insertion text.
     *
     * @param kind     the kind of block ({@code primitive:auto}, {@code guard}, {@code call}, …)
     * @param id       the block identifier
     * @param entry    the sub-workflow entry for a {@code call} block, or {@code null}
     * @param template the text to insert
     * @since 0.1
     */
    @Builder
    public record Block(String kind, String id, @Nullable String entry, String template) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Block {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(template, "template");
        }
    }

    /**
     * The inputs of one catalogue build: the verified registries, the resolver of the scope, the effective role set
     * of the scope and the runtime version.
     *
     * @param context        the verification context with the primitive registry, entity kinds and compiled units
     * @param resolver       the unit resolver of the scope
     * @param roles          the effective role set of the scope
     * @param runtimeVersion the runtime version the catalogue carries
     * @since 0.1
     */
    @Builder
    public record Input(VerificationContext context, UnitResolver resolver, RoleSet roles, String runtimeVersion) {

        /** @throws NullPointerException if an argument is {@code null} */
        public Input {
            Objects.requireNonNull(context, "context");
            Objects.requireNonNull(resolver, "resolver");
            Objects.requireNonNull(roles, "roles");
            Objects.requireNonNull(runtimeVersion, "runtimeVersion");
        }
    }

    /**
     * The generated catalogue of one scope.
     *
     * @param scope         the scope of the catalogue
     * @param runtimeVersion the runtime version the catalogue carries
     * @param digest        the SHA-256 digest over the catalogue's content, 64 lowercase hexadecimal characters
     * @param primitives    the primitive blocks of {@code do}, {@code auto}, {@code job} and {@code guard}
     * @param guards        the guard condition kinds and combinators
     * @param linkRelations the link relations
     * @param linkForms     the link forms
     * @param subWorkflows  the reusable and compiled sub-workflows of the scope
     * @param roles         the roles of the effective role set
     * @param declarations  the declarable parameters with their compiled bounds
     * @param keywords      the grammar keywords and clauses
     * @since 0.1
     */
    @Builder
    public record Catalogue(Scope scope, String runtimeVersion, String digest, List<PrimitiveBlock> primitives,
    List<GuardBlock> guards, List<LinkRelationBlock> linkRelations, List<LinkFormBlock> linkForms,
    List<SubWorkflowBlock> subWorkflows, List<RoleBlock> roles, List<DeclarationBlock> declarations,
    List<KeywordBlock> keywords) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Catalogue {
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(runtimeVersion, "runtimeVersion");
            Objects.requireNonNull(digest, "digest");
            primitives = List.copyOf(primitives);
            guards = List.copyOf(guards);
            linkRelations = List.copyOf(linkRelations);
            linkForms = List.copyOf(linkForms);
            subWorkflows = List.copyOf(subWorkflows);
            roles = List.copyOf(roles);
            declarations = List.copyOf(declarations);
            keywords = List.copyOf(keywords);
        }

        /**
         * @return every offered block with a template, flattened in catalogue order
         */
        public List<Block> blocks() {
            var blocks = new ArrayList<Block>();
            for (var primitive : primitives) {
                blocks.add(new Block("primitive:" + primitive.use().wireName(), primitive.id(), null,
                        primitive.template()));
            }
            for (var guard : guards) {
                if (guard.template() != null) {
                    blocks.add(new Block("guard", guard.id(), null, guard.template()));
                }
            }
            for (var relation : linkRelations) {
                if (relation.template() != null) {
                    blocks.add(new Block("link-relation", relation.relation(), null, relation.template()));
                }
            }
            for (var form : linkForms) {
                if (form.template() != null) {
                    blocks.add(new Block("link-form", form.form(), null, form.template()));
                }
            }
            for (var subWorkflow : subWorkflows) {
                for (var call : subWorkflow.calls()) {
                    blocks.add(new Block("call", subWorkflow.id(), call.entry(), call.template()));
                }
            }
            for (var role : roles) {
                if (role.template() != null) {
                    blocks.add(new Block("role", role.name(), null, role.template()));
                }
            }
            for (var declaration : declarations) {
                blocks.add(new Block("declaration", declaration.unitId() + ":" + declaration.name(), null,
                        declaration.template()));
            }
            for (var keyword : keywords) {
                if (keyword.template() != null) {
                    blocks.add(new Block("keyword", keyword.keyword(), null, keyword.template()));
                }
            }
            return List.copyOf(blocks);
        }
    }

    /**
     * Builds the project-scope catalogue: the project's copies over the machine's over the compiled defaults, and the
     * project's effective role set.
     *
     * @param input the catalogue inputs
     * @return the catalogue
     * @throws NullPointerException if the input is {@code null}
     */
    public static Catalogue project(Input input) {
        return build(Scope.PROJECT, input);
    }

    /**
     * Builds the machine-scope catalogue: the compiled and machine-level units only, with the machine's role set.
     *
     * @param input the catalogue inputs
     * @return the catalogue
     * @throws NullPointerException if the input is {@code null}
     */
    public static Catalogue machine(Input input) {
        return build(Scope.MACHINE, input);
    }

    /**
     * Builds a catalogue for one scope.
     *
     * @param scope the scope
     * @param input the catalogue inputs
     * @return the catalogue with its content digest
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Catalogue build(Scope scope, Input input) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(input, "input");
        var context = input.context();
        var registry = context.registry();
        var primitives = primitiveBlocks(registry);
        var units = scopedUnits(scope, input);
        var subWorkflows = subWorkflowBlocks(units);
        var templateContext = new TemplateContext(context, primitives, subWorkflows, input.roles());
        var guards = guardBlocks(templateContext);
        var relations = linkRelationBlocks(templateContext);
        var forms = linkFormBlocks(templateContext);
        var roles = roleBlocks(context.entityKinds(), input.roles(), scope, templateContext);
        var declarations = declarationBlocks();
        var keywords = keywordBlocks(templateContext, roles, declarations);
        var content = new Catalogue(scope, input.runtimeVersion(), "", primitives, guards, relations, forms,
                subWorkflows, roles, declarations, keywords);
        var digest = digest(content);
        return new Catalogue(scope, content.runtimeVersion(), digest, content.primitives(), content.guards(),
                content.linkRelations(), content.linkForms(), content.subWorkflows(), content.roles(),
                content.declarations(), content.keywords());
    }

    private static List<PrimitiveBlock> primitiveBlocks(PrimitiveRegistry registry) {
        var blocks = new ArrayList<PrimitiveBlock>();
        var registryPrimitives = registry.ids().stream().map(registry::find).flatMap(Optional::stream).toList();
        var support = new PrimitiveSupport(registryPrimitives);
        for (var use : PrimitiveUse.values()) {
            for (var primitive : registryPrimitives) {
                var template = switch (use) {
                    case AUTO -> stateWithPrimitive("auto", primitive);
                    case JOB -> stateWithPrimitive("job", primitive);
                    case DO -> linkState("catalogue_link", LinkRelation.NEXT, LinkForm.NOOP, primitive, null,
                            support);
                    case GUARD -> linkState("catalogue_guard", LinkRelation.NEXT, LinkForm.NOOP, primitive,
                            "predicate:" + primitive.id(), support);
                };
                blocks.add(new PrimitiveBlock(use, primitive.id(), parameters(primitive), outcomes(primitive),
                        template));
            }
        }
        return List.copyOf(blocks);
    }

    private static List<Parameter> parameters(Primitive<?, ?> primitive) {
        var parameters = new ArrayList<Parameter>();
        for (var component : primitive.parameterType().getRecordComponents()) {
            var free = component.getAnnotation(FreeParam.class);
            parameters.add(new Parameter(component.getName(), component.getType().getSimpleName(), free != null,
                    free == null ? null : free.minLength(), free == null ? null : free.maxLength()));
        }
        return List.copyOf(parameters);
    }

    private static List<Outcome> outcomes(Primitive<?, ?> primitive) {
        var outcomes = new ArrayList<Outcome>();
        for (var constant : primitive.outcomeType().getEnumConstants()) {
            var outcome = (PrimitiveOutcome) constant;
            outcomes.add(new Outcome(outcome.wireName(), outcome.outcomeClass().name().toLowerCase(Locale.ROOT),
                    outcome.startsJob()));
        }
        return List.copyOf(outcomes);
    }

    private static String stateWithPrimitive(String keyword, Primitive<?, ?> primitive) {
        var out = new StringBuilder();
        out.append("state catalogue.block\n");
        out.append("    ").append(keyword).append(' ').append(primitive.id()).append('\n');
        var jobStarting = jobStarting(primitive);
        for (var outcome : outcomeNames(primitive)) {
            var target = "auto".equals(keyword) && primitive.enqueuesJob() && jobStarting.contains(outcome)
                    ? "catalogue.job" : "catalogue.done";
            out.append("        ").append(outcome).append(" -> ").append(target).append('\n');
        }
        if ("auto".equals(keyword)) {
            appendJobState(out, primitive);
        }
        return out.toString();
    }

    private static void appendJobState(StringBuilder out, Primitive<?, ?> primitive) {
        if (!primitive.enqueuesJob()) {
            return;
        }
        out.append("\nstate catalogue.job\n");
        out.append("    job ").append(primitive.id()).append('\n');
        for (var outcome : outcomeNames(primitive)) {
            out.append("        ").append(outcome).append(" -> catalogue.done\n");
        }
    }

    private static String linkState(String linkId, LinkRelation relation, LinkForm requestedForm,
            Primitive<?, ?> primitive, @Nullable String guardExpression, PrimitiveSupport support) {
        var form = requestedForm;
        var free = freeParams(primitive);
        if (form == LinkForm.SUBMIT && free.isEmpty() || form == LinkForm.NOOP && !free.isEmpty()) {
            form = support.preferredForm(primitive);
        }
        var relationText = relation.name().toLowerCase(Locale.ROOT);
        var out = new StringBuilder();
        out.append("state catalogue.block\n");
        out.append("    skill pm /catalogue\n");
        out.append("    link ").append(relationText).append(' ').append(linkId).append(" [")
                .append(form.name().toLowerCase(Locale.ROOT)).append("] (");
        out.append(form == LinkForm.SUBMIT ? free : "");
        out.append(")\n");
        if (guardExpression != null) {
            out.append("        guard ").append(guardExpression).append('\n');
        }
        out.append("        do ").append(primitive.id()).append('\n');
        var jobStarting = jobStarting(primitive);
        for (var outcome : outcomeNames(primitive)) {
            var target = primitive.enqueuesJob() && jobStarting.contains(outcome) ? "catalogue.job"
                    : "catalogue.done";
            out.append("            ").append(outcome).append(" -> ").append(target).append('\n');
        }
        appendJobState(out, primitive);
        return out.toString();
    }

    private static List<String> outcomeNames(Primitive<?, ?> primitive) {
        return Arrays.stream(primitive.outcomeType().getEnumConstants()).map(constant -> ((PrimitiveOutcome) constant)
                .wireName()).toList();
    }

    private static Set<String> jobStarting(Primitive<?, ?> primitive) {
        var names = new LinkedHashSet<String>();
        for (var constant : primitive.outcomeType().getEnumConstants()) {
            var outcome = (PrimitiveOutcome) constant;
            if (outcome.startsJob()) {
                names.add(outcome.wireName());
            }
        }
        return names;
    }

    private static String freeParams(Primitive<?, ?> primitive) {
        var parts = new ArrayList<String>();
        for (var component : primitive.parameterType().getRecordComponents()) {
            var free = component.getAnnotation(FreeParam.class);
            if (free == null) {
                continue;
            }
            var scalar = free.secret() ? "secret" : "text";
            var type = free.minLength() == 0 && free.maxLength() == Integer.MAX_VALUE ? scalar
                    : "%s[%d..%d]".formatted(scalar, free.minLength(), free.maxLength());
            parts.add(component.getName() + ": " + type);
        }
        return String.join(", ", parts);
    }

    private static List<GuardBlock> guardBlocks(TemplateContext template) {
        var blocks = new ArrayList<GuardBlock>();
        for (var kind : GuardKind.values()) {
            var expression = kind == GuardKind.PREDICATE
                    ? template.firstPrimitive().map(primitive -> "predicate:" + primitive.id())
                    : Optional.of(kind.keyword());
            blocks.add(new GuardBlock(kind.keyword(), guardTemplate(template, expression).orElse(null)));
        }
        blocks.add(new GuardBlock(GrammarClause.AND.keyword(),
                guardTemplate(template, Optional.of("in_worktree and has_open_findings")).orElse(null)));
        blocks.add(new GuardBlock(GrammarClause.OR.keyword(),
                guardTemplate(template, Optional.of("in_worktree or has_open_findings")).orElse(null)));
        blocks.add(new GuardBlock(GrammarClause.NOT.keyword(),
                guardTemplate(template, Optional.of("not in_worktree")).orElse(null)));
        return List.copyOf(blocks);
    }

    private static Optional<String> guardTemplate(TemplateContext template, Optional<String> expression) {
        if (expression.isEmpty()) {
            return Optional.empty();
        }
        return template.supportPrimitive()
                .map(support -> linkState("catalogue_guard", LinkRelation.NEXT, LinkForm.NOOP, support,
                        expression.get(), template.support()));
    }

    private static List<LinkRelationBlock> linkRelationBlocks(TemplateContext template) {
        var blocks = new ArrayList<LinkRelationBlock>();
        for (var relation : LinkRelation.values()) {
            var forms = Arrays.stream(LinkForm.values()).filter(relation.allowedForms()::contains)
                    .map(form -> form.name().toLowerCase(Locale.ROOT)).toList();
            var declarable = relation != LinkRelation.CONSULT && relation != LinkRelation.ABORT;
            String example = null;
            if (declarable) {
                var form = usableForm(relation, template.support());
                if (form.isPresent()) {
                    var primitive = template.support().forForm(form.get()).orElseThrow();
                    var linkId = relation == LinkRelation.ESCALATE ? "request_waiver" : "catalogue_link";
                    example = linkState(linkId, relation, form.get(), primitive, null, template.support());
                }
            }
            blocks.add(new LinkRelationBlock(relation.name().toLowerCase(Locale.ROOT),
                    relation.defaultForm().name().toLowerCase(Locale.ROOT), forms, declarable, example));
        }
        return List.copyOf(blocks);
    }

    private static Optional<LinkForm> usableForm(LinkRelation relation, PrimitiveSupport support) {
        var preferred = relation.defaultForm();
        if (relation.allowedForms().contains(preferred) && support.forForm(preferred).isPresent()) {
            return Optional.of(preferred);
        }
        return Arrays.stream(LinkForm.values()).filter(relation.allowedForms()::contains)
                .filter(form -> support.forForm(form).isPresent()).findFirst();
    }

    private static List<LinkFormBlock> linkFormBlocks(TemplateContext template) {
        var blocks = new ArrayList<LinkFormBlock>();
        for (var form : LinkForm.values()) {
            var example = template.support().forForm(form)
                    .map(primitive -> linkState("catalogue_link", LinkRelation.NEXT, form, primitive, null,
                            template.support()))
                    .orElse(null);
            blocks.add(new LinkFormBlock(form.name().toLowerCase(Locale.ROOT), example));
        }
        return List.copyOf(blocks);
    }

    private static Map<String, ScopedUnit> scopedUnits(Scope scope, Input input) {
        var units = new LinkedHashMap<String, ScopedUnit>();
        var resolver = input.resolver();
        if (scope == Scope.PROJECT) {
            for (var entry : resolver.resolved().entrySet()) {
                units.put(entry.getKey(), new ScopedUnit(entry.getValue().unit(),
                        entry.getValue().level().wireName()));
            }
        } else {
            resolver.resolvedAt(UnitResolver.Level.COMPILED).forEach((id, resolved) ->
                    units.put(id, new ScopedUnit(resolved.unit(), resolved.level().wireName())));
            resolver.resolvedAt(UnitResolver.Level.MACHINE).forEach((id, resolved) ->
                    units.put(id, new ScopedUnit(resolved.unit(), resolved.level().wireName())));
        }
        return units;
    }

    private record ScopedUnit(WorkflowDefinition definition, String level) {
    }

    private static List<SubWorkflowBlock> subWorkflowBlocks(Map<String, ScopedUnit> units) {
        var blocks = new ArrayList<SubWorkflowBlock>();
        for (var entry : units.values()) {
            var unit = entry.definition();
            if (unit.scope() != WorkflowScope.SUBWORKFLOW) {
                continue;
            }
            var frontmatter = unit.frontmatter();
            var entries = frontmatter.entries().stream().map(element -> new InterfaceEntry(element.name(),
                    element.description())).toList();
            var exits = frontmatter.exits().stream().map(InterfaceElement::name).toList();
            var parameters = frontmatter.inputs().stream().map(input -> parameterDecl(input)).toList();
            var calls = new ArrayList<CallTemplate>();
            for (var element : frontmatter.entries()) {
                calls.add(new CallTemplate(element.name(), callTemplate(unit, element.name())));
            }
            blocks.add(new SubWorkflowBlock(unit.id(), frontmatter.name(), frontmatter.description(),
                    frontmatter.type().wireName(), unit.scope().name().toLowerCase(Locale.ROOT), entry.level(),
                    entries, exits, parameters, calls));
        }
        return List.copyOf(blocks);
    }

    private static ParameterDecl parameterDecl(InputDecl input) {
        return new ParameterDecl(input.name(), input.type().sourceText(), input.optional(),
                input.defaultValue() == null ? null : valueText(input.defaultValue()), input.fallback(),
                input.description());
    }

    private static String callTemplate(WorkflowDefinition callee, String entryName) {
        var out = new StringBuilder();
        out.append("state catalogue.block\n");
        out.append("    call ").append(callee.id()).append(" entry ").append(entryName);
        var bindings = new ArrayList<String>();
        for (var input : callee.frontmatter().inputs()) {
            if (input.required()) {
                bindings.add(input.name() + " = " + bindingValue(input));
            }
        }
        if (!bindings.isEmpty()) {
            out.append('(').append(String.join(", ", bindings)).append(')');
        }
        out.append('\n');
        var exits = new LinkedHashSet<String>();
        callee.frontmatter().exits().forEach(element -> exits.add(element.name()));
        for (var exit : exits) {
            out.append("        ").append(exit).append(" -> catalogue.done\n");
        }
        out.append("        stepped_out -> catalogue.stepped\n");
        return out.toString();
    }

    private static String bindingValue(InputDecl input) {
        return switch (input.type()) {
            case InputType.Enumeration(var values) -> values.getFirst();
            case InputType.IntRange(var min, var max) -> Integer.toString(min == null ? 0 : min);
            case InputType.EnumList(var values) -> "[" + values.getFirst() + "]";
            case InputType.Text _, InputType.CommitMessage _, InputType.Path _, InputType.PathList _ ->
                "slot." + input.name();
        };
    }

    private static String valueText(CallValue value) {
        return switch (value) {
            case CallValue.IntValue(var number) -> Integer.toString(number);
            case CallValue.EnumValue(var text) -> text;
            case CallValue.EnumList(var values) -> "[" + String.join(", ", values) + "]";
            case CallValue.SlotRef(var name) -> "slot." + name;
        };
    }

    private static List<RoleBlock> roleBlocks(EntityKindRegistry kinds, RoleSet roles, Scope scope,
            TemplateContext template) {
        var roleKinds = kinds.kinds();
        var entityKind = roleKinds.stream().filter(kind -> template.registry().find(kind.returnEvaluationPrimitiveId())
                .isPresent()).findFirst().orElse(null);
        var blocks = new ArrayList<RoleBlock>();
        for (var entry : roles.effective().entrySet()) {
            var name = entry.getKey();
            if (scope == Scope.MACHINE && roles.kind(name).map(kind -> kind == RoleSetKind.PROJECT).orElse(false)) {
                continue;
            }
            var artifact = entry.getValue();
            blocks.add(new RoleBlock(name, artifact.roleClass().wireName(), artifact.description(),
                    roleTemplate(entityKind, template.registry(), name).orElse(null)));
        }
        return List.copyOf(blocks);
    }

    private static Optional<String> roleTemplate(@Nullable EntityKind kind, PrimitiveRegistry registry, String role) {
        if (kind == null) {
            return Optional.empty();
        }
        var primitive = registry.find(kind.returnEvaluationPrimitiveId());
        if (primitive.isEmpty()) {
            return Optional.empty();
        }
        var out = new StringBuilder();
        out.append("state catalogue.block\n");
        out.append("    job llm ").append(kind.name()).append(" role ").append(role).append('\n');
        var outcomes = new LinkedHashSet<>(outcomeNames(primitive.get()));
        outcomes.add("lost");
        for (var outcome : outcomes) {
            out.append("        ").append(outcome).append(" -> catalogue.done\n");
        }
        return Optional.of(out.toString());
    }

    private static List<DeclarationBlock> declarationBlocks() {
        var blocks = new ArrayList<DeclarationBlock>();
        for (var unitId : DeclarationBounds.schemaUnitIds()) {
            DeclarationBounds.schema(unitId).ifPresent(declarations -> declarations.forEach(declaration -> {
                var shipped = valueText(declaration.shipped());
                blocks.add(new DeclarationBlock(unitId, declaration.name(), declaration.bound().describe(), shipped,
                        "declare " + declaration.name() + " = " + shipped));
            }));
        }
        return List.copyOf(blocks);
    }

    private static List<KeywordBlock> keywordBlocks(TemplateContext template, List<RoleBlock> roles,
            List<DeclarationBlock> declarations) {
        var values = keywordValues(template, roles, declarations);
        var blocks = new ArrayList<KeywordBlock>();
        for (var clause : WorkflowParser.clauses()) {
            var clauseValues = new LinkedHashMap<>(values);
            if (clause == GrammarClause.WORKFLOW) {
                clauseValues.put("unit", "catalogue");
            }
            var guardKey = guardKey(template.context());
            guardKey.ifPresent(key -> {
                clauseValues.put("configuration_key", key.key());
                clauseValues.put("configuration_value", key.guardValues().getFirst());
            });
            var formable = clause == GrammarClause.QUORUM ? roles.size() >= 2
                    : clause != GrammarClause.DEPENDS_ON_CONFIG || guardKey.isPresent();
            String rendered = formable ? substitute(clause.template(), clauseValues) : null;
            blocks.add(new KeywordBlock(clause.keyword(), clause.description(), rendered));
        }
        return List.copyOf(blocks);
    }

    /**
     * The key the example of the {@code depends_on_config} clause names: the first key of the closed configuration
     * whose values a guard may name, so that the example passes Rule 3 of the verifier that reads the same registry.
     *
     * @param context the verification context of the catalogue
     * @return the key, or empty when the registry holds none a clause may name
     */
    private static Optional<ConfigKeyRegistry.ConfigKey> guardKey(VerificationContext context) {
        return context.configKeys().keys().values().stream()
                .filter(key -> !key.guardValues().isEmpty() && !key.key().contains("*"))
                .findFirst();
    }

    private static Map<String, String> keywordValues(TemplateContext template, List<RoleBlock> roles,
            List<DeclarationBlock> declarations) {
        var values = new LinkedHashMap<String, String>();
        var subWorkflow = template.subWorkflows().stream().filter(unit -> !unit.entries().isEmpty()).findFirst()
                .or(() -> template.subWorkflows().stream().findFirst());
        values.put("unit", subWorkflow.map(SubWorkflowBlock::id).orElse("catalogue"));
        values.put("version", "1");
        values.put("format", "1");
        values.put("revision", "1");
        values.put("scope", "subworkflow");
        values.put("schema", "commit-result");
        var declaration = declarations.isEmpty() ? "replan_budget = 3"
                : declarations.getFirst().name() + " = " + declarations.getFirst().shipped();
        values.put("declaration_name", declarations.isEmpty() ? "replan_budget" : declarations.getFirst().name());
        values.put("declaration_value", declarations.isEmpty() ? "3" : declarations.getFirst().shipped());
        values.put("decision_kind", DecisionDeclaration.DECISION_KINDS.getFirst());
        values.put("decision_mode", "ask");
        values.put("start_state", "catalogue.example");
        values.put("entry_name", subWorkflow.flatMap(unit -> unit.entries().stream().findFirst())
                .map(InterfaceEntry::name).orElse("main"));
        values.put("entry_state", "catalogue.example");
        values.put("old_state", "catalogue.old");
        values.put("new_state", "catalogue.example");
        values.put("state", "catalogue.example");
        values.put("outcome", "done");
        values.put("outcome_class", "success");
        values.put("skill", "catalogue");
        values.put("primitive", template.firstPrimitive().map(Primitive::id).orElse("catalogue.primitive"));
        values.put("slot", "catalogue_slot");
        values.put("parameter", template.freeParameter().orElse("catalogue_parameter"));
        values.put("question_class", "clarification");
        values.put("relation", "next");
        values.put("link_id", "catalogue_link");
        values.put("guard", "in_worktree");
        values.put("role", roles.isEmpty() ? "catalogue" : roles.getFirst().name());
        values.put("role_two", roles.size() > 1 ? roles.get(1).name() : roles.isEmpty() ? "catalogue" : roles.getFirst().name());
        values.put("score", "75");
        values.put("entity_kind", template.roleEntityKind().orElse("screen"));
        values.put("step", "default:create-pr");
        values.put("status", "done");
        values.put("left", "in_worktree");
        values.put("right", "has_open_findings");
        return values;
    }

    private static String substitute(String template, Map<String, String> values) {
        var result = template;
        for (var entry : values.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return result;
    }

    @Builder
    private record TemplateContext(VerificationContext context, List<PrimitiveBlock> primitives,
    List<SubWorkflowBlock> subWorkflows, RoleSet roles) {

        private PrimitiveRegistry registry() {
            return context.registry();
        }

        private List<Primitive<?, ?>> registryPrimitives() {
            return registry().ids().stream().map(registry()::find).flatMap(Optional::stream).toList();
        }

        private Optional<Primitive<?, ?>> firstPrimitive() {
            return registryPrimitives().stream().findFirst();
        }

        private Optional<Primitive<?, ?>> supportPrimitive() {
            return firstPrimitive();
        }

        private PrimitiveSupport support() {
            return new PrimitiveSupport(registryPrimitives());
        }

        private Optional<String> freeParameter() {
            return registryPrimitives().stream()
                    .flatMap(primitive -> Arrays.stream(primitive.parameterType().getRecordComponents()))
                    .filter(component -> component.getAnnotation(FreeParam.class) != null)
                    .map(RecordComponent::getName).findFirst();
        }

        private Optional<String> roleEntityKind() {
            return context.entityKinds().kinds().stream()
                    .filter(kind -> registry().find(kind.returnEvaluationPrimitiveId()).isPresent())
                    .map(EntityKind::name).findFirst();
        }
    }

    private record PrimitiveSupport(List<Primitive<?, ?>> primitives) {

        private Optional<Primitive<?, ?>> forForm(LinkForm form) {
            var wanted = form == LinkForm.SUBMIT;
            var matching = primitives.stream().filter(primitive -> hasFreeParameters(primitive) == wanted).toList();
            return matching.stream().filter(primitive -> !primitive.enqueuesJob()).findFirst()
                    .or(() -> matching.stream().findFirst());
        }

        private LinkForm preferredForm(Primitive<?, ?> primitive) {
            return hasFreeParameters(primitive) ? LinkForm.SUBMIT : LinkForm.NOOP;
        }

        private static boolean hasFreeParameters(Primitive<?, ?> primitive) {
            return Arrays.stream(primitive.parameterType().getRecordComponents())
                    .anyMatch(component -> component.getAnnotation(FreeParam.class) != null);
        }
    }

    private static String digest(Catalogue catalogue) {
        var canonical = new StringBuilder();
        canonical.append(catalogue.scope().wireName()).append('\n').append(catalogue.runtimeVersion()).append('\n');
        canonical.append(catalogue.primitives()).append('\n');
        canonical.append(catalogue.guards()).append('\n');
        canonical.append(catalogue.linkRelations()).append('\n');
        canonical.append(catalogue.linkForms()).append('\n');
        canonical.append(catalogue.subWorkflows()).append('\n');
        canonical.append(catalogue.roles()).append('\n');
        canonical.append(catalogue.declarations()).append('\n');
        canonical.append(catalogue.keywords()).append('\n');
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
