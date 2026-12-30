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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.finalize.FinalizePipelineValidator;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.finalize.PipelineViolation;
import de.planmarshall.workflow.model.CompositionRefusal;
import de.planmarshall.workflow.model.ModelIdentity;
import de.planmarshall.workflow.model.RoleComposition;
import de.planmarshall.workflow.model.RoleUse;
import de.planmarshall.workflow.model.SkillCatalogue;
import de.planmarshall.workflow.plan.CompositionChecks;
import de.planmarshall.workflow.plan.CompositionRequest;
import de.planmarshall.workflow.plan.CompositionResult;
import de.planmarshall.workflow.plan.CompositionRules;
import de.planmarshall.workflow.plan.PlanFacts;
import de.planmarshall.workflow.plan.PlanInstanceComposer;
import de.planmarshall.workflow.plan.PlanProcessStates;
import de.planmarshall.workflow.plan.UnitReference;
import de.planmarshall.workflow.verify.CompiledInvariants;
import de.planmarshall.workflow.verify.DeclarationBounds;
import de.planmarshall.workflow.verify.InvariantViolation;

/**
 * Validation of a workflow unit exactly as the level loads it, with a dry-run composition of a plan instance with the
 * unit in place (Workflow DSL § Designing a Process, item 3).
 * <p>
 * {@link #validate(Request)} takes the unit's text, kind and name and its target, a project or the machine. It runs
 * the frontmatter reader, the parser, the format check, the reserved-author check, Rules 1 to 12 of the static
 * verifier, the declaration bounds, the finalize pipeline over the effective finalize unit of the plan and the unit
 * being validated, the compiled invariants (including {@code INV-AXIS-1}) and a dry-run composition against the
 * project's effective configuration, roles, skills and providers (Rules 13 and 14, including a candidate sub-workflow
 * the plan does not reach). Every finding carries its rule or invariant, line, column and, for a finding of a
 * machine-level dry run, the project it belongs to.
 * <p>
 * For a project target the dry run composes one plan instance with the candidate in place at the project level. For a
 * machine target the dry run runs against every enrolled project the unit would reach (each project whose resolver
 * holds no project-level copy of the unit), each finding naming its project; with no enrolled project the dry run is
 * {@code not_run} with the reason {@code no_project}. The dry run composes in memory through
 * {@link PlanInstanceComposer}: it starts nothing, writes no store and returns the nodes of the composed process in
 * the form of the plan's process resource, each {@code planned} or {@code not_in_plan} with its prune reason.
 *
 * @since 0.1
 */
@UtilityClass
public class UnitValidation {

    /**
     * The named reason of a dry run that has no enrolled project to compose against.
     */
    public static final String NO_PROJECT = "no_project";

    /** The wire name of a dry-run status that did not run; its no-project reason is {@link #NO_PROJECT}. */
    public static final String NOT_RUN = DryRunStatus.NOT_RUN.wireName();

    /**
     * The resolved target of a validation: a project, or the machine with its enrolled projects.
     *
     * @since 0.1
     */
    public sealed interface Target permits ProjectTarget, MachineTarget {
    }

    /**
     * A project target: the validation runs as a project-level unit against the project's environment.
     *
     * @param environment the project environment
     * @since 0.1
     */
    public record ProjectTarget(Environment environment) implements Target {

        /** @throws NullPointerException if the environment is {@code null} */
        public ProjectTarget {
            Objects.requireNonNull(environment, "environment");
        }
    }

    /**
     * A machine target: the validation runs as a machine-level unit against {@code resolver}, and its dry run runs
     * against every enrolled project the unit would reach.
     *
     * @param resolver          the machine-level resolver (compiled and machine levels)
     * @param enrolledProjects  the environments of the enrolled projects
     * @since 0.1
     */
    public record MachineTarget(UnitResolver resolver, List<Environment> enrolledProjects) implements Target {

        /**
         * @throws NullPointerException if an argument or an element is {@code null}
         */
        public MachineTarget {
            Objects.requireNonNull(resolver, "resolver");
            Objects.requireNonNull(enrolledProjects, "enrolledProjects");
            enrolledProjects = List.copyOf(enrolledProjects);
        }
    }

    /**
     * One project's effective environment for a dry run: its resolver, roles, skills, configuration facts and
     * provider digest.
     *
     * @param projectId       the project identifier
     * @param resolver        the project's unit resolver
     * @param roles           the project's effective role resolver
     * @param skills          the project's skill catalogue
     * @param facts           the plan facts built from the project's effective configuration
     * @param configHash      the SHA-256 over the effective configuration
     * @param providersDigest the SHA-256 over the provider configuration, or {@code null}
     * @since 0.1
     */
    @Builder
    public record Environment(String projectId, UnitResolver resolver, RoleResolver roles, SkillCatalogue skills,
    PlanFacts facts, String configHash, @Nullable String providersDigest) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Environment {
            Objects.requireNonNull(projectId, "projectId");
            Objects.requireNonNull(resolver, "resolver");
            Objects.requireNonNull(roles, "roles");
            Objects.requireNonNull(skills, "skills");
            Objects.requireNonNull(facts, "facts");
            Objects.requireNonNull(configHash, "configHash");
        }
    }

    /**
     * One validation request.
     *
     * @param kind              the kind of named unit (workflow unit or recipe workflow)
     * @param name              the unit's name, used as the resource name of its diagnostics
     * @param text              the unit's source text
     * @param origin            the origin the unit is read as
     * @param target            the project or machine target
     * @param context           the verification context with the registries and compiled units
     * @param defaultRoster     the default finalize step descriptors
     * @param verificationSteps the Phase 5 verification steps of the plan
     * @param finalizeSteps     the Phase 6 finalize steps of the plan
     * @since 0.1
     */
    @Builder
    public record Request(UnitNames.Kind kind, String name, String text, UnitOrigin origin, Target target,
    VerificationContext context, List<FinalizeStepDescriptor> defaultRoster, List<String> verificationSteps,
    List<CompositionRequest.Step> finalizeSteps) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Request {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(origin, "origin");
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(context, "context");
            defaultRoster = List.copyOf(defaultRoster);
            verificationSteps = List.copyOf(verificationSteps);
            finalizeSteps = List.copyOf(finalizeSteps);
        }
    }

    /**
     * One finding of a validation: the rule or invariant, the line and column in the unit text, what is wrong and,
     * for a finding of a machine-level dry run, the project it belongs to.
     *
     * @param rule      the rule or invariant identifier: the parser's refusal rule, the verification rule, the
     *                  declaration code, the pipeline rule, an invariant wire id, or the composition refusal of Rules
     *                  13 and 14
     * @param line      the 1-based line
     * @param column    the 1-based column
     * @param message   what is wrong
     * @param projectId the project the finding belongs to, or {@code null}
     * @since 0.1
     */
    @Builder
    public record Finding(String rule, int line, int column, String message, @Nullable String projectId) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Finding {
            Objects.requireNonNull(rule, "rule");
            Objects.requireNonNull(message, "message");
        }
    }

    /** The status of one dry run. */
    public enum DryRunStatus {

        /** The composition composed a version. */
        COMPOSED("composed"),

        /** The composition was refused. */
        REFUSED("refused"),

        /** The dry run did not run. */
        NOT_RUN("not_run");

        private final String wireName;

        DryRunStatus(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the status */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One dry run of a project.
     *
     * @param projectId the project identifier, or {@code null} for a machine dry run with no enrolled project
     * @param status    the status of the dry run
     * @param reason    the reason of a {@link DryRunStatus#REFUSED} or {@link DryRunStatus#NOT_RUN} run, otherwise
     *                  {@code null}
     * @param nodes     the process nodes of a composed instance, {@code planned} or {@code not_in_plan} with the
     *                  prune reasons; empty when no composition was produced
     * @since 0.1
     */
    @Builder
    public record DryRun(@Nullable String projectId, DryRunStatus status, @Nullable String reason,
    List<PlanProcessStates.NodeState> nodes) {

        /** @throws NullPointerException if the status is {@code null} */
        public DryRun {
            Objects.requireNonNull(status, "status");
            nodes = List.copyOf(nodes);
        }
    }

    /**
     * The result of one validation: every finding and the dry run(s) of its target.
     *
     * @param findings the findings in stage order; empty when the unit is valid
     * @param dryRuns  the dry runs of the target
     * @param unit     the parsed unit, or {@code null} when the unit did not parse
     * @since 0.1
     */
    public record Result(List<Finding> findings, List<DryRun> dryRuns, @Nullable WorkflowDefinition unit) {

        /** @throws NullPointerException if a list or an element is {@code null} */
        public Result {
            findings = List.copyOf(findings);
            dryRuns = List.copyOf(dryRuns);
        }

        /**
         * @return whether the unit has no finding
         */
        public boolean valid() {
            return findings.isEmpty();
        }
    }

    /**
     * Validates one unit at its target level exactly as its loader does and runs the dry-run composition. A text
     * whose UTF-8 encoding holds more bytes than {@link ProjectUnitLoader#MAX_UNIT_FILE_BYTES}, the cap of the project
     * and of the machine loader, is refused first with the loaders' own finding {@link UnitFinding#UNIT_TOO_LARGE}:
     * it is not parsed and no dry run runs for it.
     *
     * @param request the validation request
     * @return the findings and the dry run(s)
     * @throws NullPointerException if the request is {@code null}
     */
    public static Result validate(Request request) {
        Objects.requireNonNull(request, "request");
        var bytes = request.text().getBytes(StandardCharsets.UTF_8).length;
        if (bytes > ProjectUnitLoader.MAX_UNIT_FILE_BYTES) {
            var findings = List.of(new Finding(UnitFinding.UNIT_TOO_LARGE, 1, 1,
                    "'%s' holds %d bytes, a unit file holds at most %d".formatted(request.name(), bytes,
                            ProjectUnitLoader.MAX_UNIT_FILE_BYTES), null));
            return new Result(findings, notEnrolledDryRun(request.target()), null);
        }
        return validateWithinTheCap(request);
    }

    /**
     * Validates a text without the size check: the text of a candidate that passed it, or the printed text of a unit
     * a level already holds, as a removal validates the unit of the next level. The cap bounds a unit's file, which
     * that level's loader checked, and a printed text is no file.
     *
     * @param request the validation request
     * @return the findings and the dry run(s)
     */
    static Result validateWithinTheCap(Request request) {
        var findings = new ArrayList<Finding>();
        if (request.origin() != UnitOrigin.DEFAULT) {
            checkAuthor(request.name(), request.text(), findings);
        }
        var parsed = WorkflowParser.parse(request.name(), request.text(), request.origin());
        if (parsed instanceof ParseResult.Refused(var diagnostic)) {
            findings.add(new Finding(diagnostic.rule().name(), diagnostic.line(), diagnostic.column(),
                    diagnostic.message(), null));
            return new Result(findings, notEnrolledDryRun(request.target()), null);
        }
        var unit = ((ParseResult.Parsed) parsed).definition();
        if (unit.formatVersion() != ProjectUnitLoader.COMPILED_FORMAT_VERSION) {
            var code = unit.formatVersion() < ProjectUnitLoader.COMPILED_FORMAT_VERSION
                    ? UnitFinding.FORMAT_OUTDATED : UnitFinding.FORMAT_NEWER;
            findings.add(new Finding(code, unit.location().line(), unit.location().column(),
                    "'%s' declares format %d, this release compiles format %d".formatted(request.name(),
                            unit.formatVersion(), ProjectUnitLoader.COMPILED_FORMAT_VERSION), null));
            return new Result(findings, notEnrolledDryRun(request.target()), unit);
        }
        staticChecks(request, unit, findings);
        if (!findings.isEmpty()) {
            return new Result(findings, notEnrolledDryRun(request.target()), unit);
        }
        return dryRun(request, unit, findings);
    }

    private static List<DryRun> notEnrolledDryRun(Target target) {
        if (target instanceof MachineTarget machine && machine.enrolledProjects().isEmpty()) {
            return List.of(DryRun.builder().projectId(null).status(DryRunStatus.NOT_RUN).reason(NO_PROJECT)
                    .nodes(List.of()).build());
        }
        return List.of();
    }

    private static void staticChecks(Request request, WorkflowDefinition unit, List<Finding> findings) {
        var context = request.context();
        var resolver = staticResolver(request.target());
        var defaultUnits = defaultUnits(context, resolver);
        var others = otherUnits(context, resolver, unit.id());
        var rules = context.validator(others, List.of()).verify(unit);
        rules.violations().forEach(violation -> findings.add(new Finding(violation.rule().name(),
                violation.location().line(), violation.location().column(), violation.message(), null)));
        DeclarationBounds.check(unit).forEach(finding -> findings.add(new Finding(finding.code(),
                finding.location().line(), finding.location().column(),
                "'%s' (bound %s): %s".formatted(finding.name(), finding.bound(), finding.message()), null)));
        var pipeline = pipeline(request, unit, findings);
        if (defaultUnits.containsKey(unit.id())) {
            var invariants = new CompiledInvariants(context.registry(), defaultUnits.values(),
                    FinalizeStepDescriptor.rosterSteps(request.defaultRoster()),
                    CompiledInvariants.Subject.PROJECT_REPLACEMENT);
            invariants.check(unit, others, rules, PipelineViolation.findings(pipeline), null).stream()
                    .filter(violation -> !CompiledInvariants.reReports(violation, unit, rules))
                    .forEach(violation -> findings.add(invariantFinding(violation)));
        }
    }

    private static Finding invariantFinding(InvariantViolation violation) {
        return new Finding(violation.id().wireId(), violation.location().line(), violation.location().column(),
                violation.message(), null);
    }

    private static List<PipelineViolation> pipeline(Request request, WorkflowDefinition unit, List<Finding> findings) {
        var effectiveFinalize = effectiveFinalize(request, unit).orElse(null);
        if (effectiveFinalize == null) {
            return List.of();
        }
        var completed = completedSteps(effectiveFinalize);
        var roster = request.defaultRoster().stream().filter(step -> completed.contains(step.name())).toList();
        var violations = FinalizePipelineValidator.validate(roster);
        if (Phase.PLAN_UNIT.equals(unit.id()) || Phase.FINALIZE.unitId().equals(unit.id())) {
            for (var violation : violations) {
                var location = completingLocation(effectiveFinalize, violation.stepName());
                findings.add(new Finding(violation.rule().name(), location.line(), location.column(),
                        "step '%s': %s".formatted(violation.stepName(), violation.message()), null));
            }
        }
        return violations;
    }

    private static Optional<WorkflowDefinition> effectiveFinalize(Request request, WorkflowDefinition unit) {
        if (Phase.FINALIZE.unitId().equals(unit.id())) {
            return Optional.of(unit);
        }
        var resolver = staticResolver(request.target());
        return resolver.resolve(Phase.FINALIZE.unitId()).map(UnitResolver.Resolved::unit)
                .or(() -> Optional.ofNullable(defaultUnits(request.context(), resolver)
                        .get(Phase.FINALIZE.unitId())));
    }

    private static SourceLocation completingLocation(WorkflowDefinition unit, String step) {
        return unit.states().values().stream().filter(state -> completes(state, step))
                .map(StateNode::location).findFirst().orElse(unit.location());
    }

    private static boolean completes(StateNode state, String step) {
        return transitions(state).stream().anyMatch(transition -> transition.completions().stream()
                .anyMatch(completion -> step.equals(completion.stepId())));
    }

    private static Set<String> completedSteps(WorkflowDefinition unit) {
        var steps = new LinkedHashSet<String>();
        for (var state : unit.states().values()) {
            for (var transition : transitions(state)) {
                for (var completion : transition.completions()) {
                    steps.add(completion.stepId());
                }
            }
        }
        return steps;
    }

    private static List<OutcomeTransition> transitions(StateNode state) {
        var transitions = new ArrayList<OutcomeTransition>();
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto -> transitions.addAll(auto.transitions());
            case StateBehavior.JobStep job -> transitions.addAll(job.transitions());
            case StateBehavior.ModelJob job -> transitions.addAll(job.transitions());
            case StateBehavior.SubWorkflowCall call -> transitions.addAll(call.transitions());
            case StateBehavior.QuestionWait question -> transitions.addAll(question.transitions());
            case StateBehavior.InteractiveLinks(var links) -> links.forEach(link -> transitions.addAll(link.transitions()));
            case StateBehavior.TerminalState _ -> {
                // a terminal state has no transition
            }
        }
        return transitions;
    }

    private static Result dryRun(Request request, WorkflowDefinition unit, List<Finding> findings) {
        var target = request.target();
        if (target instanceof ProjectTarget(Environment environment)) {
            var run = dryRunProject(request, environment, unit, false);
            findings.addAll(run.findings());
            return new Result(findings, List.of(run.dryRun()), unit);
        }
        var machine = (MachineTarget) target;
        if (machine.enrolledProjects().isEmpty()) {
            return new Result(findings, List.of(DryRun.builder().projectId(null).status(DryRunStatus.NOT_RUN)
                    .reason(NO_PROJECT).nodes(List.of()).build()), unit);
        }
        var runs = new ArrayList<DryRun>();
        for (var environment : machine.enrolledProjects()) {
            if (environment.resolver().resolvedAt(UnitResolver.Level.PROJECT).containsKey(unit.id())) {
                continue;
            }
            var run = dryRunProject(request, environment, unit, true);
            findings.addAll(run.findings());
            runs.add(run.dryRun());
        }
        return new Result(findings, runs, unit);
    }

    private record ProjectRun(DryRun dryRun, List<Finding> findings) {
    }

    private static ProjectRun dryRunProject(Request request, Environment environment, WorkflowDefinition unit,
            boolean machineLevel) {
        var projectId = environment.projectId();
        var modified = withCandidate(environment.resolver(), unit, machineLevel);
        if (modified.isEmpty()) {
            return new ProjectRun(DryRun.builder().projectId(projectId).status(DryRunStatus.REFUSED)
                    .reason("invariant_failed").nodes(List.of()).build(), List.of(new Finding("invariant_failed",
                    unit.location().line(), unit.location().column(),
                    "the resolved levels refuse the candidate unit", projectId)));
        }
        var resolver = modified.get();
        var candidateRefusal = candidateCompositionFinding(environment, unit);
        if (candidateRefusal.isPresent()) {
            var finding = candidateRefusal.get();
            return new ProjectRun(DryRun.builder().projectId(projectId).status(DryRunStatus.REFUSED)
                    .reason(finding.rule()).nodes(List.of()).build(), List.of(finding));
        }
        var template = templateOf(resolver, unit).orElse(null);
        if (template == null) {
            return new ProjectRun(DryRun.builder().projectId(projectId).status(DryRunStatus.NOT_RUN)
                    .reason("no_plan").nodes(List.of()).build(), List.of());
        }
        var start = template.startState() != null ? template.startState()
                : template.states().keySet().iterator().next();
        var templateReference = resolver.resolve(template.id()).map(UnitResolver.Resolved::reference)
                .map(reference -> new UnitReference("plan", reference.file(), reference.digest(),
                        reference.origin()))
                .orElseGet(() -> new UnitReference("plan", template.location().resourceName(), sha256(
                        WorkflowPrinter.print(template)), UnitOrigin.DEFAULT));
        var subUnits = subUnits(request, resolver, template.id());
        var compositionRequest = new CompositionRequest("dry-run", CompositionEvent.START, template,
                List.of(templateReference), subUnits, environment.facts(), environment.configHash(),
                environment.providersDigest(), List.of(), InstancePosition.at(start), null,
                request.verificationSteps(), request.finalizeSteps());
        var composer = new PlanInstanceComposer(request.context(), defaultUnits(request.context(),
                resolver).values(), request.defaultRoster(), compositionRules(), new CompositionChecks(
                environment.roles(), environment.skills()), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        return switch (composer.compose(compositionRequest, resolver)) {
            case CompositionResult.Composed(var instance) -> new ProjectRun(DryRun.builder().projectId(projectId)
                            .status(DryRunStatus.COMPOSED).nodes(PlanProcessStates.derive(instance, List.of())).build(),
                    List.of());
            case CompositionResult.Refused(var refusal, var violations) -> refused(environment, unit, refusal,
                    violations);
        };
    }

    private static ProjectRun refused(Environment environment, WorkflowDefinition unit,
            CompositionResult.Refusal refusal, List<String> violations) {
        var findings = new ArrayList<Finding>();
        if (violations.isEmpty()) {
            findings.add(new Finding(refusal.wireName(), unit.location().line(), unit.location().column(),
                    "the composition is refused: " + refusal.wireName(), environment.projectId()));
        } else {
            for (var violation : violations) {
                var location = locate(environment, unit, violation);
                findings.add(new Finding(refusal.wireName(), location.line(), location.column(), violation,
                        environment.projectId()));
            }
        }
        return new ProjectRun(DryRun.builder().projectId(environment.projectId()).status(DryRunStatus.REFUSED)
                .reason(refusal.wireName()).nodes(List.of()).build(), findings);
    }

    private static SourceLocation locate(Environment environment, WorkflowDefinition unit, String violation) {
        var candidates = new ArrayList<WorkflowDefinition>();
        candidates.add(unit);
        environment.resolver().resolved().values().forEach(resolved -> candidates.add(resolved.unit()));
        for (var candidate : candidates) {
            for (var state : candidate.states().values()) {
                if (violation.contains(state.id())) {
                    return state.location();
                }
            }
        }
        return unit.location();
    }

    private static Optional<WorkflowDefinition> templateOf(UnitResolver resolver, WorkflowDefinition unit) {
        if (PlanInstanceComposer.PLAN_UNIT.equals(unit.id()) || unit.frontmatter().type() == UnitType.RECIPE) {
            return Optional.of(unit);
        }
        return resolver.resolve(PlanInstanceComposer.PLAN_UNIT).map(UnitResolver.Resolved::unit);
    }

    /**
     * Runs the role, quorum and skill checks of Rules 13 and 14 for the candidate unit itself, so a sub-workflow the
     * composed plan does not reach is checked against the project's effective roles and skill catalogue too.
     *
     * @param environment the project environment
     * @param unit        the candidate unit
     * @return the finding of the first refused role, quorum or skill; empty when the candidate passes
     */
    private static Optional<Finding> candidateCompositionFinding(Environment environment, WorkflowDefinition unit) {
        try {
            var uses = new ArrayList<RoleUse>();
            for (var state : unit.states().values()) {
                if (state.behavior() instanceof StateBehavior.ModelJob job) {
                    if (job.roleName() != null) {
                        uses.add(RoleUse.forModelJob(state.id(), job.entityKind(), job.roleName()));
                    }
                    job.consultRoles().forEach(role -> uses.add(RoleUse.forConsultation(state.id(), role)));
                }
            }
            new RoleComposition(environment.roles()).check(uses);
            var quorums = new ArrayList<ModelIdentity.ListedQuorum>();
            unit.decisions().forEach((kind, declaration) -> {
                if (declaration instanceof DecisionDeclaration.Quorum quorum) {
                    quorums.add(new ModelIdentity.ListedQuorum(kind, quorum.roles()));
                }
            });
            ModelIdentity.check(environment.roles(), quorums, unit.id());
            for (var state : unit.states().values()) {
                var skill = state.skillPath();
                if (skill != null && !environment.skills().resolves(skill)) {
                    throw CompositionRefusal.skillUnresolved(skill, state.id());
                }
            }
            return Optional.empty();
        } catch (CompositionRefusal refusal) {
            var state = unit.states().get(refusal.stateId());
            var location = state != null ? state.location() : unit.location();
            return Optional.of(new Finding(refusal.reason().wireName(), location.line(), location.column(),
                    refusal.getMessage(), environment.projectId()));
        }
    }

    private static CompositionRules compositionRules() {
        var loaded = CompositionRules.shipped();
        if (loaded instanceof CompositionRules.Loaded(var rules)) {
            return rules;
        }
        throw new IllegalStateException("the shipped composition rules cannot be read");
    }

    private static Optional<UnitResolver> withCandidate(UnitResolver original, WorkflowDefinition unit,
            boolean machineLevel) {
        var compiled = levelDefinitions(original, UnitResolver.Level.COMPILED);
        var machine = levelDefinitions(original, UnitResolver.Level.MACHINE);
        var project = levelDefinitions(original, UnitResolver.Level.PROJECT);
        if (machineLevel) {
            machine.put(unit.id(), unit);
        } else {
            project.put(unit.id(), unit);
        }
        return switch (UnitResolver.of(compiled, UnitLoadResult.verified(machine), UnitLoadResult.verified(project))) {
            case UnitResolver.Accepted(var resolved) -> Optional.of(resolved);
            case UnitResolver.Refused _ -> Optional.empty();
        };
    }

    private static Map<String, WorkflowDefinition> levelDefinitions(UnitResolver resolver, UnitResolver.Level level) {
        var definitions = new LinkedHashMap<String, WorkflowDefinition>();
        resolver.resolvedAt(level).forEach((id, resolved) -> definitions.put(id, resolved.unit()));
        return definitions;
    }

    private static List<CompositionRequest.SubUnit> subUnits(Request request, UnitResolver resolver, String templateId) {
        var seen = new LinkedHashSet<String>();
        var subUnits = new ArrayList<CompositionRequest.SubUnit>();
        resolver.resolved().forEach((id, resolved) -> {
            if (!id.equals(templateId) && seen.add(id)) {
                subUnits.add(new CompositionRequest.SubUnit(resolved.reference(), resolved.unit()));
            }
        });
        for (var compiled : request.context().compiledUnits()) {
            if (!compiled.id().equals(templateId) && seen.add(compiled.id())) {
                subUnits.add(new CompositionRequest.SubUnit(new UnitReference(compiled.id(),
                        compiled.location().resourceName(), sha256(WorkflowPrinter.print(compiled)),
                        UnitOrigin.DEFAULT), compiled));
            }
        }
        return List.copyOf(subUnits);
    }

    private static UnitResolver staticResolver(Target target) {
        return switch (target) {
            case ProjectTarget(Environment environment) -> environment.resolver();
            case MachineTarget(var resolver, _) -> resolver;
        };
    }

    private static Map<String, WorkflowDefinition> defaultUnits(VerificationContext context, UnitResolver resolver) {
        var defaults = new LinkedHashMap<String, WorkflowDefinition>();
        resolver.resolvedAt(UnitResolver.Level.COMPILED).forEach((id, resolved) ->
                defaults.put(id, resolved.unit()));
        context.compiledUnits().forEach(unit -> defaults.putIfAbsent(unit.id(), unit));
        return defaults;
    }

    private static List<WorkflowDefinition> otherUnits(VerificationContext context, UnitResolver resolver,
            String candidateId) {
        var units = new LinkedHashMap<String, WorkflowDefinition>();
        context.compiledUnits().forEach(unit -> units.put(unit.id(), unit));
        resolver.resolved().forEach((id, resolved) -> units.put(id, resolved.unit()));
        units.remove(candidateId);
        return List.copyOf(units.values());
    }

    private static void checkAuthor(String name, String source, List<Finding> findings) {
        ProjectUnitLoader.rawAuthor(source)
                .filter(author -> ProjectUnitLoader.RESERVED_AUTHOR.equals(
                        ProjectUnitLoader.normalised(author.value())))
                .ifPresent(author -> findings.add(new Finding(UnitFinding.AUTHOR_RESERVED, author.line(),
                        author.column(), "the unit '%s' names the author '%s', which only a delivered unit carries"
                        .formatted(name, ProjectUnitLoader.RESERVED_AUTHOR), null)));
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
