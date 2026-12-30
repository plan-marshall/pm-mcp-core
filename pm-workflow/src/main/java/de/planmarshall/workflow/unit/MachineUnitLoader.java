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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.store.MachineUnitStore;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.StepCompletion;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.finalize.FinalizePipelineValidator;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.finalize.PipelineViolation;
import de.planmarshall.workflow.log.WorkflowLogMessages.INFO;
import de.planmarshall.workflow.log.WorkflowLogMessages.WARN;
import de.planmarshall.workflow.verify.CompiledInvariants;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * Loads and verifies the units placed at the machine level, {@code <PM_MCP_BASE>/workflows/} (Workflow DSL § Designable
 * Workflow Units, levels; Filesystem Layout § Machine-Wide Runtime Layout). The machine unit store is read through the
 * {@link MachineUnitStore} of {@code pm-core}; this class opens no machine path itself.
 * <p>
 * An absent machine unit is no finding: the {@link UnitResolver} defers to the compiled default. A unit that is present
 * but cannot be read, parsed, verified or checked against the compiled invariants is a {@link UnitFinding} naming the
 * file and line, and the resolver falls back to no other level for that unit. A machine unit naming the reserved
 * author {@value ProjectUnitLoader#RESERVED_AUTHOR} is refused like a project unit.
 *
 * @since 0.1
 */
public final class MachineUnitLoader {

    /** The directory of the machine unit files, relative to {@code <PM_MCP_BASE>}. */
    public static final String DIRECTORY = MachineUnitStore.DIRECTORY;

    private static final CuiLogger LOGGER = new CuiLogger(MachineUnitLoader.class);

    private final VerificationContext context;

    private final Map<String, WorkflowDefinition> defaultUnits;

    private final List<FinalizeStepDescriptor> defaultRoster;

    private final List<String> unitFiles;

    private final MachineUnitStore store;

    /**
     * @param context       the inputs of the static verifier
     * @param defaultUnits  the verified default units by identifier, the reference of the invariants
     * @param defaultRoster the descriptors of the default finalize steps
     * @param unitFiles     the names of the machine-ownable unit files
     * @param store         the machine unit store
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public MachineUnitLoader(VerificationContext context, Map<String, WorkflowDefinition> defaultUnits,
            List<FinalizeStepDescriptor> defaultRoster, List<String> unitFiles, MachineUnitStore store) {
        this.context = Objects.requireNonNull(context, "context");
        this.defaultUnits = Map.copyOf(defaultUnits);
        this.defaultRoster = List.copyOf(defaultRoster);
        this.unitFiles = List.copyOf(unitFiles);
        this.store = Objects.requireNonNull(store, "store");
    }

    /**
     * Loads and verifies the machine units that exist.
     *
     * @return the verified machine units by identifier, or every finding
     */
    public UnitLoadResult load() {
        var findings = new ArrayList<UnitFinding>();
        var units = new LinkedHashMap<String, WorkflowDefinition>();
        var planFile = store.pathOf(DefaultUnitLoader.PLAN_FILE);
        for (var file : unitFiles) {
            var path = store.pathOf(file);
            switch (store.read(file, ProjectUnitLoader.MAX_UNIT_FILE_BYTES)) {
                case MachineUnitStore.Absent _ -> {
                    // absent machine copy defers to the compiled default
                }
                case MachineUnitStore.Refused(var kind, var reason) -> {
                    var findingKind = switch (kind) {
                        case INVALID_NAME, SYMBOLIC_LINK, LEAVES_STORE -> UnitFinding.Kind.CONFINEMENT;
                        case NOT_REGULAR -> UnitFinding.Kind.NOT_REGULAR;
                        case TOO_LARGE -> UnitFinding.Kind.TOO_LARGE;
                        case UNREADABLE, NOT_UTF8 -> UnitFinding.Kind.UNREADABLE;
                    };
                    var code = switch (kind) {
                        case INVALID_NAME, SYMBOLIC_LINK, LEAVES_STORE -> "path_traversal_rejected";
                        case TOO_LARGE -> UnitFinding.UNIT_TOO_LARGE;
                        case NOT_REGULAR, UNREADABLE, NOT_UTF8 -> UnitFinding.UNIT_UNREADABLE;
                    };
                    findings.add(UnitFinding.builder()
                            .kind(findingKind)
                            .code(code)
                            .file(path)
                            .line(0)
                            .message(reason)
                            .build());
                }
                case MachineUnitStore.Present(var text) -> parse(path, text, findings)
                        .ifPresent(unit -> UnitFinding.putUnique(units, unit, planFile, findings));
            }
        }
        var ordered = new LinkedHashMap<String, WorkflowDefinition>();
        var plan = units.remove(Phase.PLAN_UNIT);
        if (plan != null) {
            ordered.put(plan.id(), plan);
        }
        ordered.putAll(units);
        var resolved = new LinkedHashMap<String, WorkflowDefinition>(defaultUnits);
        resolved.putAll(ordered);
        var invariants = new CompiledInvariants(context.registry(), defaultUnits.values(),
                FinalizeStepDescriptor.rosterSteps(defaultRoster), CompiledInvariants.Subject.PROJECT_REPLACEMENT);
        for (var unit : ordered.values()) {
            var callable = resolved.values().stream().filter(other -> !other.id().equals(unit.id())).toList();
            var rules = context.validator(callable, List.of()).verify(unit);
            rules.violations().forEach(violation -> findings.add(UnitFinding.at(UnitFinding.Kind.RULE,
                    violation.rule().name(), violation.location(), violation.message())));
            DeclarationBounds.check(unit).forEach(finding -> findings.add(UnitFinding.at(
                    UnitFinding.Kind.DECLARATION, finding.code(), finding.location(),
                    "'%s' (bound %s): %s".formatted(finding.name(), finding.bound(), finding.message()))));
            var finalizeUnit = resolved.getOrDefault(Phase.FINALIZE.unitId(), unit);
            var pipeline = Phase.PLAN_UNIT.equals(unit.id())
                    ? FinalizePipelineValidator.validate(roster(finalizeUnit)) : List.<PipelineViolation>of();
            pipeline.forEach(violation -> findings.add(UnitFinding.at(UnitFinding.Kind.PIPELINE,
                    violation.rule().name(), completingStateOrHeader(finalizeUnit, violation.stepName()),
                    "step '%s': %s".formatted(violation.stepName(), violation.message()))));
            invariants.check(unit, callable, rules, PipelineViolation.findings(pipeline), null).stream()
                    .filter(violation -> !CompiledInvariants.reReports(violation, unit, rules))
                    .forEach(violation -> findings.add(UnitFinding.at(UnitFinding.Kind.INVARIANT,
                            violation.id().wireId(), violation.location(), violation.message())));
        }
        if (findings.isEmpty()) {
            LOGGER.info(INFO.MACHINE_UNITS_VERIFIED, ordered.size());
            return UnitLoadResult.verified(ordered);
        }
        findings.forEach(finding -> LOGGER.warn(WARN.MACHINE_UNIT_REFUSED, finding.file(), finding.line(),
                finding.code()));
        return UnitLoadResult.refused(findings);
    }

    private static Optional<WorkflowDefinition> parse(String path, String source, List<UnitFinding> findings) {
        ProjectUnitLoader.checkAuthor(path, source, findings, "machine");
        return switch (WorkflowParser.parse(path, source, UnitOrigin.MACHINE)) {
            case ParseResult.Refused(var diagnostic) -> {
                findings.add(UnitFinding.builder()
                        .kind(UnitFinding.Kind.PARSE)
                        .code(diagnostic.rule().name())
                        .file(path)
                        .line(diagnostic.line())
                        .message(diagnostic.message())
                        .build());
                yield Optional.empty();
            }
            case ParseResult.Parsed(var unit) -> {
                if (unit.formatVersion() == ProjectUnitLoader.COMPILED_FORMAT_VERSION) {
                    yield Optional.of(unit);
                }
                var code = unit.formatVersion() < ProjectUnitLoader.COMPILED_FORMAT_VERSION
                        ? UnitFinding.FORMAT_OUTDATED : UnitFinding.FORMAT_NEWER;
                findings.add(UnitFinding.at(UnitFinding.Kind.FORMAT, code, unit.location(),
                        "'%s' declares format %d, this release compiles format %d".formatted(path,
                                unit.formatVersion(), ProjectUnitLoader.COMPILED_FORMAT_VERSION)));
                yield Optional.empty();
            }
        };
    }

    private List<FinalizeStepDescriptor> roster(WorkflowDefinition plan) {
        var completed = new LinkedHashSet<String>();
        completions(plan).forEach(completion -> completed.add(completion.stepId()));
        var roster = new ArrayList<FinalizeStepDescriptor>();
        defaultRoster.stream().filter(step -> completed.contains(step.name())).forEach(roster::add);
        return roster;
    }

    private static List<StepCompletion> completions(WorkflowDefinition unit) {
        var completions = new ArrayList<StepCompletion>();
        for (var state : unit.states().values()) {
            transitions(state).forEach(transition -> completions.addAll(transition.completions()));
        }
        return completions;
    }

    private static List<OutcomeTransition> transitions(StateNode state) {
        var transitions = new ArrayList<OutcomeTransition>();
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto -> transitions.addAll(auto.transitions());
            case StateBehavior.JobStep job -> transitions.addAll(job.transitions());
            case StateBehavior.ModelJob job -> transitions.addAll(job.transitions());
            case StateBehavior.SubWorkflowCall call -> transitions.addAll(call.transitions());
            case StateBehavior.QuestionWait question -> transitions.addAll(question.transitions());
            case StateBehavior.InteractiveLinks(var links) ->
                links.forEach(link -> transitions.addAll(link.transitions()));
            case StateBehavior.TerminalState _ -> {
                // a terminal state has no transition
            }
        }
        return transitions;
    }

    private static SourceLocation completingStateOrHeader(WorkflowDefinition unit, String step) {
        return unit.states().values().stream()
                .filter(state -> transitions(state).stream().anyMatch(transition -> transition.completions().stream()
                        .anyMatch(completion -> step.equals(completion.stepId()))))
                .map(StateNode::location).findFirst().orElse(unit.location());
    }
}
