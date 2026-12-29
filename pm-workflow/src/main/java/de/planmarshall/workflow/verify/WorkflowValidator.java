/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.CycleMeasure;
import de.planmarshall.core.spi.FreeParam;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.InputDecl;
import de.planmarshall.workflow.ast.InputType;
import de.planmarshall.workflow.ast.LinkAction;
import de.planmarshall.workflow.ast.LinkForm;
import de.planmarshall.workflow.ast.LinkRelation;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.ParamSpec;
import de.planmarshall.workflow.ast.ParamType;
import de.planmarshall.workflow.ast.ReservedKeywords;
import de.planmarshall.workflow.ast.ResultGuard;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateMigration;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.StepCompletion;
import de.planmarshall.workflow.ast.UnitFrontmatter;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.setup.MachineOnboarding;

/**
 * The static verifier of one workflow unit (PM-IMPL-5, PM-TEST-3): it runs every check of {@link VerificationRule}
 * over a parsed {@link WorkflowDefinition} and returns every violation it finds as a value.
 * <p>
 * The verifier reads nothing on its own: the primitives a unit may name come from the {@link PrimitiveRegistry} and
 * the released state names from the baseline its caller passes. No check stops at the first violation, so the result
 * lists all of them, ordered by the declaration order of their state and then by rule.
 * <p>
 * Reachability is graph reachability over every transition, from the start state or from every entry-bound state.
 * <p>
 * The interface rules compare the unit with the entries, the exits and the type its frontmatter declares: rule 1 the
 * start state and the entry bindings, rule 2 the terminals and the exits, rule 3 that a unit with entries returns and
 * only such a unit is called, rule 4 that every exit is reached from an entry, rule 5 the entry a call names, and rule
 * 6 the row of the type ({@link VerificationRule#TYPE_FITS}). The call contract of Rule 6 reads the exits the callee
 * declares. The textual checks of the entry lines, a start beside an entry line and an entry bound twice, are the
 * parser's, and no rule repeats them.
 * <p>
 * Rule 9 judges the firings of a unit one step at a time: a firing of a step ends at the next opening of the same
 * step, at {@code finalize.merge-gate} or at a terminal state, and passes the opening of another step without ending,
 * so a step completed again after another step's opening is completed twice in one firing (ADR 021). The cycle
 * measures {@code STEP_LIST} and {@code ARCHIVE_STEPS} are checked as the specification states them (ADR 022).
 *
 * @since 0.1
 */
public final class WorkflowValidator {

    /**
     * The abort terminals. The engine enters them by the operator's abort, a transition no unit declares, so they
     * count as reachable from every state and are exempt from {@link VerificationRule#REACHABILITY}.
     */
    private static final Set<String> ABORT_TERMINALS = Set.of("plan.aborted", "epic.aborted");

    /**
     * The outcome id every abort terminal declares. The engine's end phase keys on it
     * ({@code WorkflowEngine.ended}), so a terminal of class failure with another id would end {@code completed}.
     */
    private static final String ABORTED_OUTCOME = "aborted";

    /*
     * The states the specification names for the firing model of Rule 9 (Workflow DSL, Static AST Verification
     * Rules, Rule 9 "Once per firing"). They are the only state ids the firing model names; every other opening is
     * derived from the unit (its start state and the link targets of its STEP_LIST hub), see ADR 007.
     */

    /** The region entry states, each the beginning state of the steps that share it. */
    private static final Set<String> REGION_ENTRY_STATES = Set.of("finalize.concurrent-wait",
            "finalize.merge-evidence-wait");

    /** The state of order 70; a firing ends on entry into it. */
    private static final String MERGE_GATE = "finalize.merge-gate";

    /** The states whose entry records every begun step whose firing is still open as {@code failed}. */
    private static final Set<String> IMPLICIT_FAILED_STATES = Set.of("plan.aborted", "plan.return",
            "finalize.hand-back");

    /** The namespace of the remediation units, the only callees whose {@code waived} outcome completes a step. */
    private static final String REMEDIATION_UNIT_PREFIX = "remediation.";

    /**
     * The last segment of the budget re-check of a remediation unit, {@code remediation-<class>.budget-check}; the
     * remediation invariants find the state by the same suffix.
     */
    private static final String BUDGET_CHECK_SUFFIX = ".budget-check";

    /** The primitive the budget re-check of a remediation unit runs. */
    private static final String CHECK_BUDGETS = "remediation.check-budgets";

    /** The control outcome every sub-workflow returns implicitly (Rule 6). */
    private static final String STEPPED_OUT = "stepped_out";

    /** The namespace of the landing variants, composed into the finalize phase, never called (interface rule 2). */
    private static final String LANDING_VARIANT_PREFIX = "landing.";

    /** The adjudication unit, the sub-workflow without entries that the engine runs in a frame of its own. */
    private static final String ADJUDICATION_UNIT = "adjudicate.decisions";

    /** The fallback states of the plan phases, the only targets of {@code stepped_out} in a plan unit (Rule 6). */
    private static final Set<String> PHASE_FALLBACK_STATES = Set.of("plan.return", "finalize.hand-back");

    /** The resting state of the resident machine unit (Workflow DSL, Machine Scope). */
    private static final String MACHINE_RESTING_STATE = MachineOnboarding.RESTING_STATE;

    /** The task protocol unit, the one compiled unit every model state runs once per task. */
    private static final String WORKER_TASK = "worker-task";

    private static final Set<String> CONDITION_KINDS = Set.of(
            "integrity_breach", "footprint_violation", "job_incomplete",
            "config_drift", "guard_indeterminate", "precondition_unmet");

    private static final List<String> RESERVED_TARGET_SUFFIXES = List.of(
            ".blocked", ".footprint-violation", ".config-drift");

    private static final Set<String> RESERVED_KEYWORDS = ReservedKeywords.ALL;

    private final PrimitiveRegistry registry;

    private final List<String> releasedStates;

    private final EntityKindRegistry entityKinds;

    private final QuestionClassRegistry questionClasses;

    private final SchemaRegistry schemas;

    private final WorkflowCatalog catalog;

    private final ConfigKeyRegistry configKeys;

    private final FactKindRegistry factKinds;

    /**
     * @param registry       the primitives a unit may name
     * @param releasedStates the state names of earlier releases, in the order they are reported
     * @throws NullPointerException if an argument or a released state name is {@code null}
     */
    public WorkflowValidator(PrimitiveRegistry registry, Collection<String> releasedStates) {
        this(registry, releasedStates, EntityKindRegistry.defaults(), QuestionClassRegistry.defaults(),
                SchemaRegistry.defaults(), WorkflowCatalog.empty());
    }

    /**
     * @param registry        the primitives a unit may name
     * @param releasedStates  the state names of earlier releases, in the order they are reported
     * @param entityKinds     the registered entity kinds
     * @param questionClasses the registered question classes
     * @param schemas         the registered named parameter schemas
     * @throws NullPointerException if an argument or a released state name is {@code null}
     */
    public WorkflowValidator(PrimitiveRegistry registry, Collection<String> releasedStates,
            EntityKindRegistry entityKinds, QuestionClassRegistry questionClasses, SchemaRegistry schemas) {
        this(registry, releasedStates, entityKinds, questionClasses, schemas, WorkflowCatalog.empty());
    }

    /**
     * @param registry        the primitives a unit may name
     * @param releasedStates  the state names of earlier releases, in the order they are reported
     * @param entityKinds     the registered entity kinds
     * @param questionClasses the registered question classes
     * @param schemas         the registered named parameter schemas
     * @param catalog         the registered sub-workflow catalog
     * @throws NullPointerException if an argument or a released state name is {@code null}
     */
    public WorkflowValidator(PrimitiveRegistry registry, Collection<String> releasedStates,
            EntityKindRegistry entityKinds, QuestionClassRegistry questionClasses, SchemaRegistry schemas,
            WorkflowCatalog catalog) {
        this(registry, releasedStates, entityKinds, questionClasses, schemas, catalog, ConfigKeyRegistry.empty(),
                FactKindRegistry.empty());
    }

    /**
     * @param registry        the primitives a unit may name
     * @param releasedStates  the state names of earlier releases, in the order they are reported
     * @param entityKinds     the registered entity kinds
     * @param questionClasses the registered question classes
     * @param schemas         the registered named parameter schemas
     * @param catalog         the registered sub-workflow catalog
     * @param configKeys      the keys of the closed configuration a unit may read
     * @param factKinds       the closed fact kinds a unit may read
     * @throws NullPointerException if an argument or a released state name is {@code null}
     */
    public WorkflowValidator(PrimitiveRegistry registry, Collection<String> releasedStates,
            EntityKindRegistry entityKinds, QuestionClassRegistry questionClasses, SchemaRegistry schemas,
            WorkflowCatalog catalog, ConfigKeyRegistry configKeys, FactKindRegistry factKinds) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.releasedStates = List.copyOf(new LinkedHashSet<>(List.copyOf(releasedStates)));
        this.entityKinds = Objects.requireNonNull(entityKinds, "entityKinds");
        this.questionClasses = Objects.requireNonNull(questionClasses, "questionClasses");
        this.schemas = Objects.requireNonNull(schemas, "schemas");
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.configKeys = Objects.requireNonNull(configKeys, "configKeys");
        this.factKinds = Objects.requireNonNull(factKinds, "factKinds");
    }

    /**
     * Runs every check over the unit.
     *
     * @param definition the parsed unit
     * @return every violation of the unit; {@link VerificationResult#passed()} when there is none
     * @throws NullPointerException if the definition is {@code null}
     */
    public VerificationResult verify(WorkflowDefinition definition) {
        return verify(definition, Map.of());
    }

    /**
     * Runs every check over a composed plan instance version, whose composition pruned states with a prune record.
     * Pruning removes a state and every transition into it; an outcome whose transitions all led into a state pruned
     * with a prune record of the closed reason set is settled by that record, and Rule 2 counts it as routed. Every
     * other unrouted outcome is refused as by {@link #verify(WorkflowDefinition)}, so a transition into a state
     * removed without a prune record is still refused.
     *
     * @param definition     the composed version
     * @param settledByPrune by state id, the outcomes of an auto or job state whose transitions led into a state the
     *                       composition pruned with a prune record; empty for a unit no composition pruned
     * @return every violation of the unit; {@link VerificationResult#passed()} when there is none
     * @throws NullPointerException if an argument is {@code null}
     */
    public VerificationResult verify(WorkflowDefinition definition, Map<String, Set<String>> settledByPrune) {
        Objects.requireNonNull(definition, "definition");
        Objects.requireNonNull(settledByPrune, "settledByPrune");
        var violations = new ArrayList<Violation>();
        var graph = UnitGraph.of(definition);
        var defaultLostRoute = routesLostByDefault(definition);
        checkSchemaBinding(definition, violations);
        checkDeclaredReads(definition, violations);
        checkStateIdUniqueness(definition, violations);
        checkStateExists(definition, violations);
        checkLeafTaskConstraint(definition, violations);
        var targetedAbortTerminals = new HashSet<String>();
        for (var state : definition.states().values()) {
            checkPrimitiveBinding(definition, state, violations);
            checkParameterEquivalence(state, violations);
            checkOutcomeCoverage(state, defaultLostRoute, settledByPrune.getOrDefault(state.id(), Set.of()),
                    violations);
            checkLinkIdentifiers(definition.scope(), state, violations);
            checkLinkCompatibility(state, violations);
            checkSecretParameters(definition, state, violations);
            checkJobStartingOutcomes(definition, state, violations);
            checkAbortTerminalTargeting(state, violations, targetedAbortTerminals);
            checkReservedTargets(state, violations);
        }
        checkStartOrEntries(definition, violations);
        checkStopPointsOrExits(definition, violations);
        checkAbortTerminalOutcome(definition, violations);
        checkExitsReached(definition, graph, violations);
        checkCalledUnitReturns(definition, violations);
        checkTypeFits(definition, violations);
        checkSubWorkflowCallContract(definition, violations);
        checkSlots(definition, violations);
        checkCallGraphDag(definition, violations);
        checkGateProducerCoverage(definition, graph, violations);
        checkStepCompletion(definition, graph, violations);
        checkOperatorLinks(definition, violations);
        checkCycleAwaitedEvent(definition, violations);
        checkReachability(definition, graph, violations);
        var advisories = new ArrayList<Violation>();
        ConfigReachability.check(definition, configKeys, graph, ABORT_TERMINALS, violations, advisories);
        checkExitPaths(definition, graph, defaultLostRoute, violations);
        checkReleasedStates(definition, violations);
        return new VerificationResult(ordered(definition, violations), ordered(definition, advisories));
    }

    /**
     * Rule 2: whether the engine routes the reserved outcome {@code lost} of a task state that declares no
     * {@code lost} transition to the phase's fallback. It does in a plan unit, and in a sub-workflow every caller chain
     * of which through the catalog ends in plan units (Workflow DSL, 02-units-jobs-decisions, Model Job States item 4;
     * ADR 025). A sub-workflow with a caller of another scope, directly or through other sub-workflows, or with no
     * caller at all, routes {@code lost} itself, like every other unit.
     *
     * @param definition the unit being verified
     * @return {@code true} when an undeclared {@code lost} takes the default route
     */
    private boolean routesLostByDefault(WorkflowDefinition definition) {
        return switch (definition.scope()) {
            case PLAN -> true;
            case SUBWORKFLOW -> catalog.calledOnlyFromPlanUnits(definition.id());
            case EPIC, WORKSPACE, MACHINE, ENTITY -> false;
        };
    }

    /**
     * The state a violation of the unit as a whole is reported at: its first starting state, the start state or the
     * state of its first entry binding; the unit's id when it declares neither.
     */
    private static String unitStateId(WorkflowDefinition definition) {
        return definition.startingStates().stream().findFirst().orElse(definition.id());
    }

    /** Names where control enters the unit, for a message: its start state, or the states its entries bind. */
    private static String startingPoint(WorkflowDefinition definition) {
        var startState = definition.startState();
        return startState != null ? "the start state '%s'".formatted(startState)
                : "the entry-bound states %s".formatted(definition.startingStates());
    }

    private void checkSchemaBinding(WorkflowDefinition definition, List<Violation> violations) {
        var schemaName = definition.resultSchema();
        if (schemaName != null && !schemas.contains(schemaName)) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.SCHEMA_BINDING)
                    .stateId(unitStateId(definition))
                    .location(definition.location())
                    .message("the result schema '%s' is not registered".formatted(schemaName))
                    .build());
        }
        for (var state : definition.states().values()) {
            for (var link : UnitGraph.declaredLinks(state.behavior())) {
                for (var param : link.freeParams()) {
                    checkParamSchema(param.name(), param.type(), param.location(), state.id(), violations);
                }
            }
        }
    }

    /**
     * Rule 1, the static reads: every {@code reads_config} key names a key of the closed configuration and no
     * {@code derived.} fact, every {@code reads_fact} names a known kind, and every input names none of the fact kinds
     * the unit reads and takes its fallback from a key the unit reads whose domain is assignable to the input type. The
     * registries are arguments of the verifier; the empty ones refuse every key and kind, so a unit that declares a read
     * fails closed. A value declared twice is the reader's refusal, which reports the line and the column; this check
     * does not repeat it (one owner per refusal).
     */
    private void checkDeclaredReads(WorkflowDefinition definition, List<Violation> violations) {
        var frontmatter = definition.frontmatter();
        var stateId = unitStateId(definition);
        var location = frontmatter.location();
        var readFacts = frontmatter.readsFact();
        for (var key : frontmatter.readsConfig()) {
            if ("derived".equals(key) || key.startsWith("derived.")) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.CONFIG_KEY_BINDING)
                        .stateId(stateId)
                        .location(location)
                        .message("the reads_config key '%s' names a derived fact; declare it with 'reads_fact'"
                                .formatted(key))
                        .build());
            } else if (!configKeys.contains(key)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.CONFIG_KEY_BINDING)
                        .stateId(stateId)
                        .location(location)
                        .message("the reads_config key '%s' is not a key of the closed configuration".formatted(key))
                        .build());
            }
        }
        for (var kind : readFacts) {
            if (!factKinds.contains(kind)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.FACT_KIND_BINDING)
                        .stateId(stateId)
                        .location(location)
                        .message("the reads_fact kind '%s' is not a known fact kind".formatted(kind))
                        .build());
            }
        }
        for (var input : frontmatter.inputs()) {
            if (readFacts.contains(input.name())) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.INPUT_DECLARATION)
                        .stateId(stateId)
                        .location(input.location())
                        .message("the input '%s' shadows the fact kind the unit reads".formatted(input.name()))
                        .build());
            }
            checkInputFallback(definition, input, stateId, violations);
        }
    }

    /**
     * Rule 1, an input fallback: the key is one the unit reads, its domain is assignable to the input type, and an input
     * with neither a default nor the optional form (so the fallback is its only source) needs a key with a compiled
     * default, so the fallback never leaves the input without a value.
     */
    private void checkInputFallback(WorkflowDefinition definition, InputDecl input, String stateId,
            List<Violation> violations) {
        var fallback = input.fallback();
        if (fallback == null) {
            return;
        }
        if (!definition.frontmatter().readsConfig().contains(fallback)) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.INPUT_DECLARATION)
                    .stateId(stateId)
                    .location(input.location())
                    .message("the input_fallback '%s' of the input '%s' is not listed in reads_config"
                            .formatted(fallback, input.name()))
                    .build());
            return;
        }
        var key = configKeys.find(fallback);
        if (key.isEmpty()) {
            return;
        }
        if (!ConfigKeyRegistry.assignable(input.type(), key.get().domain())) {
            var domain = key.get().domain();
            violations.add(Violation.builder()
                    .rule(VerificationRule.INPUT_DECLARATION)
                    .stateId(stateId)
                    .location(input.location())
                    .message("the domain %s of the input_fallback '%s' of the input '%s' is not assignable to its type %s"
                            .formatted(domain == null ? "no closed input type" : domain.sourceText(), fallback,
                                    input.name(), input.type().sourceText()))
                    .build());
        }
        if (!input.optional() && input.defaultValue() == null && !key.get().compiledDefault()) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.INPUT_DECLARATION)
                    .stateId(stateId)
                    .location(input.location())
                    .message("the input '%s' falls back to the configuration key '%s', which has no compiled default"
                            .formatted(input.name(), fallback) + " and no input_default")
                    .build());
        }
    }

    private static void checkStateIdUniqueness(WorkflowDefinition definition, List<Violation> violations) {
        for (var state : definition.states().values()) {
            if (state.behavior() instanceof StateBehavior.ModelJob modelJob && modelJob.ask()) {
                var askedStateId = state.id() + ".asked";
                if (definition.states().containsKey(askedStateId)) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.STATE_ID_UNIQUE)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the engine-made question state '%s' of the state '%s' collides with a declared state"
                                    .formatted(askedStateId, state.id()))
                            .build());
                }
            }
        }
    }

    private static void checkStateExists(WorkflowDefinition definition, List<Violation> violations) {
        var start = definition.startState();
        if (start != null && !definition.states().containsKey(start)) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.STATE_EXISTS)
                    .stateId(start)
                    .location(definition.location())
                    .message("the start state '%s' does not exist in the unit".formatted(start))
                    .build());
        }
        definition.entryBindings().forEach((entry, binding) -> {
            if (!definition.states().containsKey(binding.stateId())) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.STATE_EXISTS)
                        .stateId(binding.stateId())
                        .location(binding.location())
                        .message("the state '%s' the entry '%s' binds does not exist in the unit".formatted(
                                binding.stateId(), entry))
                        .build());
            }
        });
        for (var state : definition.states().values()) {
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                var target = transition.targetStateId();
                if (!isReservedTarget(target) && !isAbortTerminal(target)
                        && !definition.states().containsKey(target)) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.STATE_EXISTS)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the target state '%s' of the transition '%s' does not exist in the unit"
                                    .formatted(target, transition.outcomeName()))
                            .build());
                }
            }
        }
    }

    /** @return the names of the entries the frontmatter of the unit declares, in declaration order */
    private static List<String> declaredEntries(WorkflowDefinition definition) {
        return definition.frontmatter().entries().stream().map(UnitFrontmatter.InterfaceElement::name).toList();
    }

    /** @return the names of the exits the frontmatter of the unit declares, in declaration order */
    private static List<String> declaredExits(WorkflowDefinition definition) {
        return definition.frontmatter().exits().stream().map(UnitFrontmatter.InterfaceElement::name).toList();
    }

    /**
     * A landing variant, a sub-workflow composed into the finalize phase rather than called: its entries are the steps
     * it holds, and it declares no exit and no terminal (interface rule 2).
     */
    private static boolean isLandingVariant(WorkflowDefinition definition) {
        return definition.id().startsWith(LANDING_VARIANT_PREFIX);
    }

    /**
     * Interface rule 1: a unit whose frontmatter declares entries declares no start state and binds every declared
     * entry; no unit binds a name its frontmatter does not declare. The parser refuses a start beside an entry line and
     * an entry bound twice, and {@link VerificationRule#STATE_EXISTS} a bound state that does not exist, so neither is
     * repeated here.
     */
    private static void checkStartOrEntries(WorkflowDefinition definition, List<Violation> violations) {
        var entries = declaredEntries(definition);
        var unitStateId = unitStateId(definition);
        if (!entries.isEmpty()) {
            var start = definition.startState();
            if (start != null) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_START_OR_ENTRIES)
                        .stateId(unitStateId)
                        .location(definition.location())
                        .message(("the unit declares the entries %s and the start state '%s'; a unit "
                                + "with entries binds them instead").formatted(entries, start))
                        .build());
            }
            entries.stream().filter(entry -> !definition.entryBindings().containsKey(entry))
                    .forEach(entry -> violations.add(Violation.builder()
                            .rule(VerificationRule.INTERFACE_START_OR_ENTRIES)
                            .stateId(unitStateId)
                            .location(definition.frontmatter().location())
                            .message("the declared entry '%s' is bound to no state".formatted(entry))
                            .build()));
        }
        definition.entryBindings().forEach((entry, binding) -> {
            if (!entries.contains(entry)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_START_OR_ENTRIES)
                        .stateId(unitStateId)
                        .location(binding.location())
                        .message("the binding names the entry '%s', which the frontmatter does not declare"
                                .formatted(entry))
                        .build());
            }
        });
    }

    /**
     * Interface rule 2: a unit without exits declares a terminal, its stop point, except the resident workspace and
     * machine units; a resident machine unit declares no terminal at all; a unit with exits reports through its
     * terminals exactly its exits, plus {@code stepped_out} on a terminal of that class; a landing variant declares
     * neither an exit nor a terminal. A terminal {@code stepped_out} of another class is
     * {@link VerificationRule#SUBWORKFLOW_CALL_CONTRACT}'s and is not repeated here.
     */
    private static void checkStopPointsOrExits(WorkflowDefinition definition, List<Violation> violations) {
        var exits = declaredExits(definition);
        var terminals = definition.states().values().stream().filter(WorkflowValidator::isTerminal).toList();
        if (isLandingVariant(definition)) {
            if (!exits.isEmpty()) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                        .stateId(unitStateId(definition))
                        .location(definition.frontmatter().location())
                        .message("the landing variant declares the exits %s; it continues in the phase and declares none"
                                .formatted(exits))
                        .build());
            }
            terminals.forEach(terminal -> violations.add(Violation.builder()
                    .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                    .stateId(terminal.id())
                    .location(terminal.location())
                    .message("the landing variant declares the terminal '%s'; it continues in the phase and declares none"
                            .formatted(terminal.id()))
                    .build()));
            return;
        }
        if (definition.scope() == WorkflowScope.MACHINE) {
            terminals.forEach(terminal -> violations.add(Violation.builder()
                    .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                    .stateId(terminal.id())
                    .location(terminal.location())
                    .message("the resident machine unit declares the terminal '%s'; it lives on and rests in '%s'"
                            .formatted(terminal.id(), MACHINE_RESTING_STATE))
                    .build()));
            return;
        }
        if (exits.isEmpty()) {
            if (terminals.isEmpty() && definition.scope() != WorkflowScope.WORKSPACE) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                        .stateId(unitStateId(definition))
                        .location(definition.location())
                        .message("the unit declares neither an exit nor a terminal state")
                        .build());
            }
            return;
        }
        var reported = new HashSet<String>();
        for (var terminal : terminals) {
            var terminalOutcome = terminal.terminalOutcome();
            if (terminalOutcome == null) {
                continue;
            }
            var outcome = terminalOutcome.id();
            if (!exits.contains(outcome) && !STEPPED_OUT.equals(outcome)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                        .stateId(terminal.id())
                        .location(terminal.location())
                        .message("the terminal '%s' reports the outcome '%s', which is none of the exits %s"
                                .formatted(terminal.id(), outcome, exits))
                        .build());
            }
            reported.add(outcome);
        }
        exits.stream().filter(exit -> !reported.contains(exit))
                .forEach(exit -> violations.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_STOP_POINTS_OR_EXITS)
                        .stateId(unitStateId(definition))
                        .location(definition.frontmatter().location())
                        .message("the exit '%s' is the outcome of no terminal state".formatted(exit))
                        .build()));
    }

    /**
     * Interface rule 4: every exit of a unit with entries is reached from at least one entry. An exit no terminal
     * reports is {@link VerificationRule#INTERFACE_STOP_POINTS_OR_EXITS}'s and is not repeated here.
     */
    private static void checkExitsReached(WorkflowDefinition definition, UnitGraph graph,
            List<Violation> violations) {
        if (definition.entryBindings().isEmpty()) {
            return;
        }
        var reportedByTerminals = new HashSet<String>();
        for (var state : definition.states().values()) {
            var outcome = state.terminalOutcome();
            if (outcome != null) {
                reportedByTerminals.add(outcome.id());
            }
        }
        var reached = graph.outcomesReachedFromEntries(definition);
        declaredExits(definition).stream()
                .filter(exit -> reportedByTerminals.contains(exit) && !reached.contains(exit))
                .forEach(exit -> violations.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_EXIT_REACHED)
                        .stateId(unitStateId(definition))
                        .location(definition.frontmatter().location())
                        .message("the exit '%s' is reached from none of the entries %s".formatted(exit,
                                definition.entryBindings().keySet()))
                        .build()));
    }

    /**
     * Interface rule 3, the unit's own part: a unit with entries returns, so it declares an exit, a landing variant
     * excepted. That only a unit with entries is the target of a call is checked at the call.
     */
    private static void checkCalledUnitReturns(WorkflowDefinition definition, List<Violation> violations) {
        if (!declaredEntries(definition).isEmpty() && declaredExits(definition).isEmpty()
                && !isLandingVariant(definition)) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.INTERFACE_CALLED_UNIT)
                    .stateId(unitStateId(definition))
                    .location(definition.frontmatter().location())
                    .message("the unit declares the entries %s but no exit; a called unit returns through an exit"
                            .formatted(declaredEntries(definition)))
                    .build());
        }
    }

    /**
     * Interface rule 6: the scope of the unit and the presence of its entries and exits match the row of its type in
     * the Unit Types table. A {@code system} unit is started (scope {@code workspace}, {@code machine} or
     * {@code entity}, no entries, no exits) or called (scope {@code subworkflow}, entries and exits); the adjudication
     * unit is the {@code subworkflow} without entries, a landing variant the one without exits.
     */
    private static void checkTypeFits(WorkflowDefinition definition, List<Violation> violations) {
        var type = definition.frontmatter().type();
        var scope = definition.scope();
        var hasEntries = !declaredEntries(definition).isEmpty();
        var hasExits = !declaredExits(definition).isEmpty();
        var row = switch (type) {
            case WORKFLOW -> new TypeRow(EnumSet.of(WorkflowScope.PLAN, WorkflowScope.EPIC), false, false);
            case RECIPE, INSTANCE -> new TypeRow(EnumSet.of(WorkflowScope.PLAN), false, false);
            case SUBWORKFLOW -> new TypeRow(EnumSet.of(WorkflowScope.SUBWORKFLOW),
                    !ADJUDICATION_UNIT.equals(definition.id()), !isLandingVariant(definition));
            case SYSTEM -> scope == WorkflowScope.SUBWORKFLOW
                    ? new TypeRow(EnumSet.of(WorkflowScope.SUBWORKFLOW), true, true)
                    : new TypeRow(EnumSet.of(WorkflowScope.WORKSPACE, WorkflowScope.MACHINE, WorkflowScope.ENTITY),
                    false, false);
            case TASK -> new TypeRow(EnumSet.of(WorkflowScope.SUBWORKFLOW, WorkflowScope.ENTITY), false, true);
        };
        var location = definition.frontmatter().location();
        var unitStateId = unitStateId(definition);
        if (!row.scopes().contains(scope)) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.TYPE_FITS)
                    .stateId(unitStateId)
                    .location(location)
                    .message("a unit of the type '%s' has the scope %s, not %s"
                            .formatted(type.wireName(), row.scopes(), scope))
                    .build());
        }
        if (hasEntries != row.entries()) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.TYPE_FITS)
                    .stateId(unitStateId)
                    .location(location)
                    .message("a unit of the type '%s' and the scope %s declares %s, but this one declares %s"
                            .formatted(type.wireName(), scope, row.entries() ? "entries" : "no entry",
                                    hasEntries ? declaredEntries(definition) : "none"))
                    .build());
        }
        if (hasExits != row.exits()) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.TYPE_FITS)
                    .stateId(unitStateId)
                    .location(location)
                    .message("a unit of the type '%s' and the scope %s declares %s, but this one declares %s"
                            .formatted(type.wireName(), scope, row.exits() ? "exits" : "no exit",
                                    hasExits ? declaredExits(definition) : "none"))
                    .build());
        }
    }

    /**
     * One row of the Unit Types table as the verifier reads it.
     *
     * @param scopes  the scopes the type admits, in the order of {@link WorkflowScope}, which a message lists them in
     * @param entries whether the unit declares entries
     * @param exits   whether the unit declares exits
     */
    private record TypeRow(Set<WorkflowScope> scopes, boolean entries, boolean exits) {
    }

    /**
     * Interface rules 3 and 5 at a call: the callee declares entries, and the call names one of them, or omits it for a
     * callee with exactly one.
     */
    private static void checkCallEntry(StateNode state, StateBehavior.SubWorkflowCall call,
            WorkflowDefinition callee, List<Violation> violations) {
        var entries = declaredEntries(callee);
        if (entries.isEmpty()) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.INTERFACE_CALLED_UNIT)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the call targets '%s', which declares no entry; a unit without entries is never called"
                            .formatted(callee.id()))
                    .build());
            return;
        }
        var entry = call.entry();
        if (entry != null) {
            if (!entries.contains(entry)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.INTERFACE_CALL_ENTRY)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the call names the entry '%s', which '%s' does not declare; it declares %s"
                                .formatted(entry, callee.id(), entries))
                        .build());
            }
        } else if (entries.size() != 1) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.INTERFACE_CALL_ENTRY)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the call names no entry of '%s', which declares the entries %s; it names one of them"
                            .formatted(callee.id(), entries))
                    .build());
        }
    }

    private void checkParamSchema(String paramName, ParamType type, SourceLocation location, String stateId,
            List<Violation> violations) {
        switch (type) {
            case ParamType.SchemaRef(var schemaName) -> {
                if (!schemas.contains(schemaName)) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.SCHEMA_BINDING)
                            .stateId(stateId)
                            .location(location)
                            .message("the schema '%s' of the parameter '%s' is not registered"
                                    .formatted(schemaName, paramName))
                            .build());
                }
            }
            case ParamType.ListOf(var elementType) ->
                checkParamSchema(paramName, elementType, location, stateId, violations);
            case ParamType.Text _, ParamType.Secret _, ParamType.Int _, ParamType.EnumOf _ -> {
            }
        }
    }

    private void checkPrimitiveBinding(WorkflowDefinition definition, StateNode state, List<Violation> violations) {
        var factsPrimitiveId = state.factsPrimitiveId();
        if (factsPrimitiveId != null) {
            requireRegistered(state, factsPrimitiveId, "facts", state.location(), violations);
        }
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto ->
                requireRegistered(state, auto.primitiveId(), "auto", state.location(), violations);
            case StateBehavior.JobStep job -> requireRegistered(state, job.primitiveId(),
                    job.composite() ? "composite_job" : "job", state.location(), violations);
            case StateBehavior.ModelJob modelJob -> checkModelJobBinding(definition, state, modelJob, violations);
            case StateBehavior.QuestionWait question -> checkQuestionBinding(state, question, violations);
            case StateBehavior.InteractiveLinks _, StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ -> {
                // no primitive of its own: the links are checked below, the rest is outside these checks
            }
        }
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            requireRegistered(state, primitiveOf(link), "do of the link '%s'".formatted(link.idPattern()),
                    link.location(), violations);
            var guard = link.guard();
            if (guard != null) {
                UnitGraph.predicatesOf(guard.expr()).forEach(id -> requireRegistered(state, id,
                        "predicate of the link '%s'".formatted(link.idPattern()), link.location(), violations));
            }
        }
    }

    private void checkModelJobBinding(WorkflowDefinition definition, StateNode state, StateBehavior.ModelJob modelJob,
            List<Violation> violations) {
        var entityKindOpt = entityKinds.find(modelJob.entityKind());
        if (entityKindOpt.isEmpty()) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.ENTITY_KIND_BINDING)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the entity kind '%s' of the state '%s' is not registered"
                            .formatted(modelJob.entityKind(), state.id()))
                    .build());
        } else {
            var entityKind = entityKindOpt.get();
            if (registry.find(entityKind.returnEvaluationPrimitiveId()).isEmpty()) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the return-evaluation primitive '%s' of the entity kind '%s' is not registered"
                                .formatted(entityKind.returnEvaluationPrimitiveId(), entityKind.name()))
                        .build());
            }
            if (modelJob.ask() && !entityKind.hasEntityUnit()) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' declares 'ask' on the entity kind '%s', which has no entity unit"
                                .formatted(state.id(), entityKind.name()))
                        .build());
            }
            var unit = entityKind.entityUnit();
            if (unit != null && !catalog.contains(unit)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the entity unit '%s' of the entity kind '%s' is not registered"
                                .formatted(unit, entityKind.name()))
                        .build());
            }
        }

        var fanOutPrimitiveId = modelJob.fanOutPrimitiveId();
        if (fanOutPrimitiveId != null && registry.find(fanOutPrimitiveId).isEmpty()) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.ENTITY_KIND_BINDING)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the primitive '%s' of the each clause is not registered".formatted(fanOutPrimitiveId))
                    .build());
        }

        var rolesPrimitiveId = modelJob.rolesPrimitiveId();
        if (rolesPrimitiveId != null) {
            if (!"adjudicate.decisions".equals(definition.id())) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the form 'role each' is admitted only in the unit 'adjudicate.decisions', but found in '%s'"
                                .formatted(definition.id()))
                        .build());
            }
            if (registry.find(rolesPrimitiveId).isEmpty()) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the primitive '%s' of the role each clause is not registered"
                                .formatted(rolesPrimitiveId))
                        .build());
            }
            if (modelJob.ask()) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' declares 'ask' on a 'role each' state".formatted(state.id()))
                        .build());
            }
        }

        var role = modelJob.roleName();
        if (role != null && !isValidRoleName(role)) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.ROLE_NAME_GRAMMAR)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the role '%s' of the state '%s' does not match the role-name grammar"
                            .formatted(role, state.id()))
                    .build());
        }

        for (var consultRole : modelJob.consultRoles()) {
            if (!isValidRoleName(consultRole)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.ROLE_NAME_GRAMMAR)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the consulted role '%s' of the state '%s' does not match the role-name grammar"
                                .formatted(consultRole, state.id()))
                        .build());
            }
        }
    }

    private void checkQuestionBinding(StateNode state, StateBehavior.QuestionWait question,
            List<Violation> violations) {
        if (questionClasses.find(question.questionClass()).isEmpty()) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.QUESTION_CLASS_BINDING)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the question class '%s' of the state '%s' is not registered"
                            .formatted(question.questionClass(), state.id()))
                    .build());
        }
    }

    private void checkJobStartingOutcomes(WorkflowDefinition definition, StateNode state, List<Violation> violations) {
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto -> checkPrimitiveJobTransitions(definition, state, auto.primitiveId(),
                    auto.transitions(), violations);
            case StateBehavior.InteractiveLinks links -> {
                for (var link : links.links()) {
                    checkPrimitiveJobTransitions(definition, state, primitiveOf(link), link.transitions(), violations);
                }
            }
            case StateBehavior.JobStep _, StateBehavior.ModelJob _, StateBehavior.QuestionWait _,
                StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ -> {
            }
        }
    }

    private void checkPrimitiveJobTransitions(WorkflowDefinition definition, StateNode state, String primitiveId,
            List<OutcomeTransition> transitions, List<Violation> violations) {
        var primitiveOpt = registry.find(primitiveId);
        if (primitiveOpt.isEmpty()) {
            return;
        }
        var primitive = primitiveOpt.get();
        if (!primitive.enqueuesJob()) {
            return;
        }
        var jobStartingOutcomes = new HashSet<String>();
        for (var constant : primitive.outcomeType().getEnumConstants()) {
            var outcome = (PrimitiveOutcome) constant;
            if (outcome.startsJob()) {
                jobStartingOutcomes.add(outcome.wireName());
            }
        }
        if (jobStartingOutcomes.isEmpty()) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.JOB_STARTING_OUTCOME)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the primitive '%s' declares enqueuesJob() but has no job-starting outcome"
                            .formatted(primitiveId))
                    .build());
            return;
        }
        for (var transition : transitions) {
            var targetState = definition.states().get(transition.targetStateId());
            boolean isJobStarting = jobStartingOutcomes.contains(transition.outcomeName());
            if (isJobStarting) {
                if (targetState != null && !(targetState.behavior() instanceof StateBehavior.JobStep)) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.JOB_STARTING_OUTCOME)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the job-starting outcome '%s' of the primitive '%s' targets '%s', which is not a job state"
                                    .formatted(transition.outcomeName(), primitiveId, transition.targetStateId()))
                            .build());
                }
            } else {
                if (targetState != null && (targetState.behavior() instanceof StateBehavior.JobStep)) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.JOB_STARTING_OUTCOME)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the outcome '%s' of the primitive '%s' does not start a job, but targets the job state '%s'"
                                    .formatted(transition.outcomeName(), primitiveId, transition.targetStateId()))
                            .build());
                }
            }
        }
    }

    private static boolean isValidRoleName(String role) {
        return RoleName.matches(role) && !RESERVED_KEYWORDS.contains(role);
    }

    private void requireRegistered(StateNode state, String primitiveId, String site, SourceLocation location,
            List<Violation> violations) {
        if (registry.find(primitiveId).isEmpty()) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.PRIMITIVE_BINDING)
                    .stateId(state.id())
                    .location(location)
                    .message("the primitive '%s' of the %s is not registered".formatted(primitiveId, site))
                    .build());
        }
    }

    private void checkParameterEquivalence(StateNode state, List<Violation> violations) {
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            registry.find(primitiveOf(link))
                    .ifPresent(primitive -> compareFreeParameters(state, link, primitive, violations));
        }
    }

    private static void compareFreeParameters(StateNode state, LinkSpec link, Primitive<?, ?> primitive,
            List<Violation> violations) {
        var expected = new LinkedHashMap<String, FreeParam>();
        for (var component : primitive.parameterType().getRecordComponents()) {
            var freeParam = component.getAnnotation(FreeParam.class);
            if (freeParam != null) {
                expected.put(component.getName(), freeParam);
            }
        }
        var declared = new HashSet<String>();
        for (var param : link.freeParams()) {
            declared.add(param.name());
            var freeParam = expected.get(param.name());
            if (freeParam == null) {
                violations.add(parameterViolation(state, param.location(), link, primitive,
                        "declares the free parameter '%s', which the parameter record has not".formatted(param.name())));
            } else {
                compareType(state, link, primitive, param, freeParam, violations);
            }
        }
        expected.keySet().stream().filter(name -> !declared.contains(name))
                .forEach(name -> violations.add(parameterViolation(state, link.location(), link, primitive,
                        "omits the free parameter '%s' of the parameter record".formatted(name))));
    }

    private static void compareType(StateNode state, LinkSpec link, Primitive<?, ?> primitive, ParamSpec param,
            FreeParam freeParam, List<Violation> violations) {
        var stated = TextBounds.of(param.type());
        if (stated.isEmpty()) {
            violations.add(parameterViolation(state, param.location(), link, primitive,
                    "declares the free parameter '%s' as %s, but the parameter record declares a %s"
                            .formatted(param.name(), param.type(), typeName(freeParam.secret()))));
            return;
        }
        var bounds = stated.get();
        if (bounds.secret() != freeParam.secret()) {
            violations.add(parameterViolation(state, param.location(), link, primitive,
                    "declares the free parameter '%s' as a %s, but the parameter record declares a %s"
                            .formatted(param.name(), typeName(bounds.secret()), typeName(freeParam.secret()))));
            return;
        }
        var min = bounds.min();
        var max = bounds.max();
        if (min != freeParam.minLength() || max != freeParam.maxLength()) {
            violations.add(parameterViolation(state, param.location(), link, primitive,
                    "declares the free parameter '%s' with the length %d..%d, but the parameter record declares %d..%d"
                            .formatted(param.name(), min, max, freeParam.minLength(), freeParam.maxLength())));
        }
    }

    private static String typeName(boolean secret) {
        return secret ? "secret" : "text";
    }

    /** The length bounds of a text or a secret as the parameter record states them, and which of the two it is. */
    private record TextBounds(int min, int max, boolean secret) {

        /** @return the bounds of a {@code text} or a {@code secret} type; empty for every other type */
        static Optional<TextBounds> of(ParamType type) {
            return switch (type) {
                case ParamType.Text(var minLength, var maxLength) -> Optional.of(of(minLength, maxLength, false));
                case ParamType.Secret(var minLength, var maxLength) -> Optional.of(of(minLength, maxLength, true));
                case ParamType.Int _, ParamType.EnumOf _, ParamType.SchemaRef _, ParamType.ListOf _ ->
                    Optional.empty();
            };
        }

        private static TextBounds of(@Nullable Integer minLength, @Nullable Integer maxLength, boolean secret) {
            return new TextBounds(minLength != null ? minLength : 0,
                    maxLength != null ? maxLength : Integer.MAX_VALUE, secret);
        }
    }

    /**
     * Rule 12: a {@code secret} parameter stands only where the operator enters it and nothing keeps it. A link of a
     * worker unit is followed by a model, and a slot is written into the status of the scope, so both are refused.
     */
    private void checkSecretParameters(WorkflowDefinition definition, StateNode state, List<Violation> violations) {
        var fills = state.fills();
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            for (var param : link.freeParams()) {
                if (!(param.type() instanceof ParamType.Secret)) {
                    continue;
                }
                if (isWorkerUnit(definition)) {
                    violations.add(secretViolation(state, param, "the link '%s' declares the secret parameter '%s', "
                            + "but a model follows the links of the unit '%s'; a secret is entered by the operator only",
                            link.idPattern(), param.name(), definition.id()));
                }
                if (fills != null && fills.fromParam().equals(param.name())) {
                    violations.add(secretViolation(state, param, "the fills clause of '%s' takes the secret parameter "
                            + "'%s' of the link '%s'; a secret is never kept in a slot",
                            state.id(), param.name(), link.idPattern()));
                }
            }
        }
    }

    private static Violation secretViolation(StateNode state, ParamSpec param, String format, Object... arguments) {
        return Violation.builder()
                .rule(VerificationRule.LINK_COMPATIBILITY)
                .stateId(state.id())
                .location(param.location())
                .message(format.formatted(arguments))
                .build();
    }

    private static Violation parameterViolation(StateNode state, SourceLocation location, LinkSpec link,
            Primitive<?, ?> primitive, String detail) {
        return Violation.builder()
                .rule(VerificationRule.PARAMETER_EQUIVALENCE)
                .stateId(state.id())
                .location(location)
                .message("the link '%s' of the primitive '%s' %s".formatted(link.idPattern(), primitive.id(), detail))
                .build();
    }

    private void checkOutcomeCoverage(StateNode state, boolean defaultLostRoute, Set<String> settled,
            List<Violation> violations) {
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto ->
                coverOutcomes(state, auto.primitiveId(), auto.transitions(), settled, state.location(), violations);
            case StateBehavior.JobStep job ->
                coverOutcomes(state, job.primitiveId(), job.transitions(), settled, state.location(), violations);
            case StateBehavior.ModelJob modelJob ->
                coverModelJobOutcomes(state, modelJob, defaultLostRoute, violations);
            case StateBehavior.QuestionWait question ->
                coverQuestionOutcomes(state, question, violations);
            case StateBehavior.InteractiveLinks _, StateBehavior.SubWorkflowCall _,
                StateBehavior.TerminalState _ -> {
                // a call routes outcomes that no primitive of the registry declares
            }
        }
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            coverOutcomes(state, primitiveOf(link), link.transitions(), Set.of(), link.location(), violations);
        }
    }

    /**
     * Rule 2 over the transitions of one primitive; an outcome in {@code settled} a prune record settles. A routed name
     * that is no outcome of the primitive but the wire name of a reason of one of its outcomes is named as such, still
     * one violation of the rule: a reason is carried as data and never routed. An omitted per-reason edge is never
     * reported, because no reason is an outcome.
     */
    private void coverOutcomes(StateNode state, String primitiveId, List<OutcomeTransition> transitions,
            Set<String> settled, SourceLocation siteLocation, List<Violation> violations) {
        var primitive = registry.find(primitiveId);
        if (primitive.isEmpty()) {
            return;
        }
        var wireNames = wireNamesOf(primitive.get());
        var reasonOutcomes = reasonOutcomesOf(primitive.get());
        var routed = new HashSet<String>();
        for (var transition : transitions) {
            var outcome = transition.outcomeName();
            if (!wireNames.contains(outcome)) {
                var reasonOf = reasonOutcomes.get(outcome);
                violations.add(outcomeViolation(state, transition.location(), reasonOf == null
                        ? "routes the outcome '%s', which the primitive '%s' does not have".formatted(outcome,
                        primitiveId)
                        : ("routes '%s', which is a reason of the outcome '%s' of the primitive '%s': a reason is "
                        + "carried as data and never routed").formatted(outcome, reasonOf, primitiveId)));
            } else if (!routed.add(outcome)) {
                violations.add(outcomeViolation(state, transition.location(),
                        "routes the outcome '%s' of the primitive '%s' twice".formatted(outcome, primitiveId)));
            }
        }
        wireNames.stream().filter(outcome -> !routed.contains(outcome) && !settled.contains(outcome))
                .forEach(outcome -> violations.add(outcomeViolation(state, siteLocation,
                        "does not route the outcome '%s' of the primitive '%s'".formatted(outcome, primitiveId))));
    }

    private void coverModelJobOutcomes(StateNode state, StateBehavior.ModelJob modelJob, boolean defaultLostRoute,
            List<Violation> violations) {
        var entityKindOpt = entityKinds.find(modelJob.entityKind());
        if (entityKindOpt.isEmpty()) {
            return;
        }
        var primitiveOpt = registry.find(entityKindOpt.get().returnEvaluationPrimitiveId());
        if (primitiveOpt.isEmpty()) {
            return;
        }
        var primitive = primitiveOpt.get();
        var wireNames = wireNamesOf(primitive);
        var expectedOutcomes = new LinkedHashSet<>(wireNames);
        expectedOutcomes.add(UnitGraph.LOST_OUTCOME);

        var routed = new HashSet<String>();
        for (var transition : modelJob.transitions()) {
            var outcome = transition.outcomeName();
            if ("asked".equals(outcome)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.MODEL_JOB_OUTCOMES)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the state '%s' declares the outcome 'asked', which is engine-made".formatted(state.id()))
                        .build());
            } else if (!expectedOutcomes.contains(outcome)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.MODEL_JOB_OUTCOMES)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the state '%s' routes the outcome '%s', which the return-evaluation primitive '%s' does not have"
                                .formatted(state.id(), outcome, primitive.id()))
                        .build());
            } else if (!routed.add(outcome)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.MODEL_JOB_OUTCOMES)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the state '%s' routes the outcome '%s' twice".formatted(state.id(), outcome))
                        .build());
            }
        }

        for (var expected : wireNames) {
            if (!routed.contains(expected)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.MODEL_JOB_OUTCOMES)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' does not route the outcome '%s' of the return-evaluation primitive '%s'"
                                .formatted(state.id(), expected, primitive.id()))
                        .build());
            }
        }

        if (!defaultLostRoute && !routed.contains(UnitGraph.LOST_OUTCOME)) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.MODEL_JOB_OUTCOMES)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the state '%s' does not route the reserved outcome 'lost'".formatted(state.id()))
                    .build());
        }
    }

    private void coverQuestionOutcomes(StateNode state, StateBehavior.QuestionWait question,
            List<Violation> violations) {
        var qcOpt = questionClasses.find(question.questionClass());
        if (qcOpt.isEmpty()) {
            return;
        }
        var qc = qcOpt.get();
        var routed = new HashSet<String>();
        for (var transition : question.transitions()) {
            var outcome = transition.outcomeName();
            if (!qc.outcomes().contains(outcome)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.QUESTION_OUTCOMES)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the question state '%s' routes the outcome '%s', which the question class '%s' does not have"
                                .formatted(state.id(), outcome, qc.name()))
                        .build());
            } else if (!routed.add(outcome)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.QUESTION_OUTCOMES)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the question state '%s' routes the outcome '%s' of the question class '%s' twice"
                                .formatted(state.id(), outcome, qc.name()))
                        .build());
            }
        }
        for (var outcome : qc.outcomes()) {
            if (!routed.contains(outcome)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.QUESTION_OUTCOMES)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the question state '%s' does not route the outcome '%s' of the question class '%s'"
                                .formatted(state.id(), outcome, qc.name()))
                        .build());
            }
        }
    }

    private static Violation outcomeViolation(StateNode state, SourceLocation location, String detail) {
        return Violation.builder()
                .rule(VerificationRule.OUTCOME_COVERAGE)
                .stateId(state.id())
                .location(location)
                .message("the state '%s' %s".formatted(state.id(), detail))
                .build();
    }

    private static Set<String> wireNamesOf(Primitive<?, ?> primitive) {
        var wireNames = new LinkedHashSet<String>();
        for (var constant : primitive.outcomeType().getEnumConstants()) {
            wireNames.add(((PrimitiveOutcome) constant).wireName());
        }
        return wireNames;
    }

    /**
     * @return by the wire name of each reason an outcome of the primitive declares, the wire name of that outcome; a
     *         reason name two outcomes share maps to the first of them in declaration order
     */
    private static Map<String, String> reasonOutcomesOf(Primitive<?, ?> primitive) {
        var reasonOutcomes = new HashMap<String, String>();
        for (var constant : primitive.outcomeType().getEnumConstants()) {
            var outcome = (PrimitiveOutcome) constant;
            outcome.reasonType().ifPresent(type -> {
                for (var reason : type.getEnumConstants()) {
                    reasonOutcomes.putIfAbsent(reason.wireName(), outcome.wireName());
                }
            });
        }
        return reasonOutcomes;
    }

    private static void checkLinkIdentifiers(WorkflowScope scope, StateNode state, List<Violation> violations) {
        var identifiers = new HashSet<String>();
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            var pattern = link.idPattern();
            if (UnitGraph.isImplicitLink(scope, state, pattern)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.LINK_ID_UNIQUE)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' of the state '%s' repeats the identifier of the implicit link"
                                .formatted(pattern, state.id()))
                        .build());
            } else if (!identifiers.add(pattern)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.LINK_ID_UNIQUE)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' of the state '%s' repeats the identifier of another link"
                                .formatted(pattern, state.id()))
                        .build());
            }
        }
    }

    private static void checkLinkCompatibility(StateNode state, List<Violation> violations) {
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            if (link.rel() == LinkRelation.CONSULT || link.rel() == LinkRelation.ABORT) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.LINK_COMPATIBILITY)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the relation %s is engine-owned and must not be declared in a link clause"
                                .formatted(link.rel()))
                        .build());
            }
            if (!link.rel().allowedForms().contains(link.form())) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.LINK_COMPATIBILITY)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' of relation %s does not admit the form %s"
                                .formatted(link.idPattern(), link.rel(), link.form()))
                        .build());
            }
            if (link.form() == LinkForm.SUBMIT && link.freeParams().isEmpty()) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.LINK_COMPATIBILITY)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' has form 'submit' but declares no parameters"
                                .formatted(link.idPattern()))
                        .build());
            }
            if (link.form() == LinkForm.NOOP && !link.freeParams().isEmpty()) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.LINK_COMPATIBILITY)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' has form 'noop' but declares parameters"
                                .formatted(link.idPattern()))
                        .build());
            }
            if (link.rel() == LinkRelation.ESCALATE && !"request_waiver".equals(link.idPattern())) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.LINK_COMPATIBILITY)
                        .stateId(state.id())
                        .location(link.location())
                        .message("the link '%s' of relation ESCALATE must name 'request_waiver'"
                                .formatted(link.idPattern()))
                        .build());
            }
        }
    }

    private static void checkReachability(WorkflowDefinition definition, UnitGraph graph,
            List<Violation> violations) {
        var roots = definition.startingStates();
        var reached = graph.forwardClosure(Set.copyOf(roots));
        for (var state : definition.states().values()) {
            if (!reached.contains(state.id()) && !ABORT_TERMINALS.contains(state.id())) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.REACHABILITY)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' is not reachable from %s".formatted(state.id(), startingPoint(definition)))
                        .build());
            }
        }
    }

    private static void checkAbortTerminalTargeting(StateNode state, List<Violation> violations,
            Set<String> targetedAbortTerminals) {
        for (var transition : UnitGraph.allTransitions(state.behavior())) {
            var target = transition.targetStateId();
            if ("plan.aborted".equals(target)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.ABORT_TERMINAL_TARGETING)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the abort terminal 'plan.aborted' must not be targeted by any declared transition")
                        .build());
            } else if ("epic.aborted".equals(target)) {
                if (!"epic.next-work".equals(state.id()) || !"abort_landed".equals(transition.outcomeName())) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.ABORT_TERMINAL_TARGETING)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the abort terminal 'epic.aborted' may only be targeted by 'abort_landed' of 'epic.next-work'")
                            .build());
                } else if (!targetedAbortTerminals.add(target)) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.ABORT_TERMINAL_TARGETING)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the abort terminal 'epic.aborted' must be targeted by at most one declared transition")
                            .build());
                }
            }
        }
    }

    /**
     * Pins the outcome id of every abort terminal to {@code aborted}: the engine's end phase keys on it, so a terminal
     * of class failure with another id would end {@code completed} where it ends {@code aborted}.
     */
    private static void checkAbortTerminalOutcome(WorkflowDefinition definition, List<Violation> violations) {
        for (var state : definition.states().values()) {
            if (!ABORT_TERMINALS.contains(state.id())) {
                continue;
            }
            var outcome = state.terminalOutcome();
            if (outcome == null) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.ABORT_TERMINAL_TARGETING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the abort terminal '%s' is no terminal state".formatted(state.id()))
                        .build());
            } else if (!ABORTED_OUTCOME.equals(outcome.id())) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.ABORT_TERMINAL_TARGETING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the abort terminal '%s' declares the outcome '%s', not '%s'"
                                .formatted(state.id(), outcome.id(), ABORTED_OUTCOME))
                        .build());
            }
        }
    }

    private static void checkReservedTargets(StateNode state, List<Violation> violations) {
        for (var transition : UnitGraph.allTransitions(state.behavior())) {
            var target = transition.targetStateId();
            if (isReservedTarget(target)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.TARGET_NOT_RESERVED)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the transition '%s' targets '%s', which is a reserved condition or state identifier"
                                .formatted(transition.outcomeName(), target))
                        .build());
            }
        }
    }

    /**
     * Tells whether an identifier names a condition kind or a reserved state identifier
     * ({@code <phase>.blocked}, {@code <phase>.footprint-violation}, {@code <phase>.config-drift}); Rule 3 and the
     * compiled invariant {@link InvariantId#INV_GEN_3} share this one vocabulary.
     *
     * @param target a state identifier or a transition target
     * @return {@code true} when no unit may declare or target it
     */
    static boolean isReservedTarget(String target) {
        if (CONDITION_KINDS.contains(target)) {
            return true;
        }
        for (var suffix : RESERVED_TARGET_SUFFIXES) {
            if (target.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAbortTerminal(String target) {
        return ABORT_TERMINALS.contains(target);
    }

    private static void checkLeafTaskConstraint(WorkflowDefinition definition, List<Violation> violations) {
        boolean isWorkerUnit = definition.scope() == WorkflowScope.ENTITY || WORKER_TASK.equals(definition.id());
        if (isWorkerUnit) {
            for (var state : definition.states().values()) {
                if (state.behavior() instanceof StateBehavior.ModelJob) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.LEAF_TASK_CONSTRAINT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("a worker unit must not contain a model job state")
                            .build());
                }
                for (var link : UnitGraph.declaredLinks(state.behavior())) {
                    for (var transition : link.transitions()) {
                        var target = definition.states().get(transition.targetStateId());
                        if (target != null && target.behavior() instanceof StateBehavior.ModelJob) {
                            violations.add(Violation.builder()
                                    .rule(VerificationRule.LEAF_TASK_CONSTRAINT)
                                    .stateId(state.id())
                                    .location(transition.location())
                                    .message("a worker unit link transition must not enter a model job state")
                                    .build());
                        }
                    }
                }
            }
        }
        boolean isConsultation = definition.id().contains("consult") || "consultation".equals(definition.id());
        if (isConsultation) {
            for (var state : definition.states().values()) {
                for (var link : UnitGraph.declaredLinks(state.behavior())) {
                    if (link.rel() == LinkRelation.CONSULT || link.idPattern().startsWith("consult:")) {
                        violations.add(Violation.builder()
                                .rule(VerificationRule.LEAF_TASK_CONSTRAINT)
                                .stateId(state.id())
                                .location(link.location())
                                .message("a consultation task must not offer a consult link")
                                .build());
                    }
                }
                if (state.behavior() instanceof StateBehavior.ModelJob modelJob && !modelJob.consultRoles().isEmpty()) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.LEAF_TASK_CONSTRAINT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("a consultation task must not consult further roles")
                            .build());
                }
            }
        }
    }

    private void checkSubWorkflowCallContract(WorkflowDefinition definition, List<Violation> violations) {
        for (var state : definition.states().values()) {
            var terminalOutcome = state.terminalOutcome();
            if (terminalOutcome != null && STEPPED_OUT.equals(terminalOutcome.id())
                    && terminalOutcome.outcomeClass() != OutcomeClass.STEPPED_OUT) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the terminal '%s' declares the outcome 'stepped_out' with the class %s; only a terminal of class STEPPED_OUT declares it"
                                .formatted(state.id(), terminalOutcome.outcomeClass()))
                        .build());
            }

            if (definition.scope() == WorkflowScope.SUBWORKFLOW
                    && state.behavior() instanceof StateBehavior.InteractiveLinks links && !links.links().isEmpty()
                    && state.skillPath() == null) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the resting link state '%s' of a sub-workflow must declare a skill".formatted(state.id()))
                        .build());
            }

            if (!(state.behavior() instanceof StateBehavior.SubWorkflowCall)) {
                checkResultGuardOutsideCall(state, violations);
            }

            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                var calleeOpt = catalog.find(call.subWorkflowId());
                if (calleeOpt.isEmpty()) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the called sub-workflow '%s' is not registered".formatted(call.subWorkflowId()))
                            .build());
                    continue;
                }
                var callee = calleeOpt.get();
                if (callee.frontmatter().type() == UnitType.RECIPE) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the state '%s' calls the recipe workflow '%s'; a plan's general workflow routes into no recipe"
                                    .formatted(state.id(), callee.id()))
                            .build());
                }
                if (callee.scope() != WorkflowScope.SUBWORKFLOW) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the called workflow '%s' has scope %s, expected SUBWORKFLOW"
                                    .formatted(call.subWorkflowId(), callee.scope()))
                            .build());
                }

                checkCallEntry(state, call, callee, violations);

                // Rule 6: the exit contract of every sub-workflow is the exits its frontmatter declares plus the
                // control outcome stepped_out, which is part of it implicitly. Every call routes it, whatever the
                // callee's states are.
                var contractOutcomes = new LinkedHashSet<>(declaredExits(callee));
                contractOutcomes.add(STEPPED_OUT);

                // Rule 6: a result guard reads a field of the callee's result, so the callee declares a result
                // schema. Whether the field is a boolean or optional field of it is not checked (ADR 010).
                if (callee.resultSchema() == null) {
                    call.transitions().stream().filter(transition -> transition.resultGuard() != null)
                            .findFirst().ifPresent(transition -> violations.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the call guards the outcome '%s' on the result of '%s', which declares no result schema"
                                    .formatted(transition.outcomeName(), call.subWorkflowId()))
                            .build()));
                }

                var outcomeCounts = new HashMap<String, Integer>();
                var resultGuardsOnDone = new ArrayList<ResultGuard>();
                for (var transition : call.transitions()) {
                    var outcome = transition.outcomeName();
                    outcomeCounts.put(outcome, outcomeCounts.getOrDefault(outcome, 0) + 1);
                    if (STEPPED_OUT.equals(outcome)) {
                        checkSteppedOutTarget(definition, state, transition, violations);
                    }
                    var resultGuard = transition.resultGuard();
                    if (resultGuard != null) {
                        if (!"done".equals(outcome)) {
                            violations.add(Violation.builder()
                                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                    .stateId(state.id())
                                    .location(transition.location())
                                    .message("a result guard is admitted only on the outcome 'done', but found on '%s'"
                                            .formatted(outcome))
                                    .build());
                        } else {
                            resultGuardsOnDone.add(resultGuard);
                        }
                    }
                    if (!contractOutcomes.contains(outcome)) {
                        violations.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(transition.location())
                                .message("the call routes the outcome '%s', which is not in the exit contract of '%s'"
                                        .formatted(outcome, call.subWorkflowId()))
                                .build());
                    }
                }

                for (var contractOutcome : contractOutcomes) {
                    int count = outcomeCounts.getOrDefault(contractOutcome, 0);
                    if (count == 0) {
                        violations.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the call does not route the exit outcome '%s' of '%s'"
                                        .formatted(contractOutcome, call.subWorkflowId()))
                                .build());
                    } else if (count == 1 && !resultGuardsOnDone.isEmpty() && "done".equals(contractOutcome)) {
                        violations.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the call routes the exit outcome 'done' of '%s' once under a result guard; a guarded 'done' is admitted only as the complementary pair"
                                        .formatted(call.subWorkflowId()))
                                .build());
                    } else if (count == 2) {
                        if (!"done".equals(contractOutcome) || resultGuardsOnDone.size() != 2
                                || !areComplementary(resultGuardsOnDone.get(0), resultGuardsOnDone.get(1))) {
                            violations.add(Violation.builder()
                                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                    .stateId(state.id())
                                    .location(state.location())
                                    .message("the call routes the exit outcome '%s' of '%s' multiple times"
                                            .formatted(contractOutcome, call.subWorkflowId()))
                                    .build());
                        }
                    } else if (count > 2 || (count > 1 && !"done".equals(contractOutcome))) {
                        violations.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the call routes the exit outcome '%s' of '%s' multiple times"
                                        .formatted(contractOutcome, call.subWorkflowId()))
                                .build());
                    }
                }

                var declaredInputs = new LinkedHashMap<String, InputDecl>();
                for (var input : callee.frontmatter().inputs()) {
                    declaredInputs.put(input.name(), input);
                }
                for (var entry : call.paramBindings().entrySet()) {
                    var inputName = entry.getKey();
                    var callValue = entry.getValue();
                    var input = declaredInputs.get(inputName);
                    if (input == null) {
                        violations.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the input binding '%s' names an undeclared input of '%s'"
                                        .formatted(inputName, call.subWorkflowId()))
                                .build());
                    } else if (callValue instanceof CallValue.SlotRef slotRef) {
                        checkSlotBinding(definition, state, call.subWorkflowId(), input, slotRef, violations);
                    } else {
                        checkInputValueMatch(state, call.subWorkflowId(), input, callValue, violations);
                    }
                }
                for (var input : declaredInputs.values()) {
                    if (input.required() && !call.paramBindings().containsKey(input.name())) {
                        violations.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the call omits the required input '%s' of '%s'"
                                        .formatted(input.name(), call.subWorkflowId()))
                                .build());
                    }
                }
            }
        }
    }

    /**
     * Rule 6: a result guard reads the result of a called sub-workflow, so it sits only on the {@code done} of a call;
     * on the transition of any other state, its declared links included, it is refused.
     */
    private static void checkResultGuardOutsideCall(StateNode state, List<Violation> violations) {
        for (var transition : UnitGraph.allTransitions(state.behavior())) {
            if (transition.resultGuard() != null) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("a result guard is admitted only on the outcome 'done' of a call, but found on the outcome '%s' of the state '%s', which is no call"
                                .formatted(transition.outcomeName(), state.id()))
                        .build());
            }
        }
    }

    /**
     * Rule 6, where the {@code stepped_out} route of a call may lead. A terminal of class {@code SUCCESS} is never
     * admitted. In a plan unit the target is the phase's fallback state, {@code plan.return} or
     * {@code finalize.hand-back} (which of the two belongs to the calling phase is not checked); in an epic, workspace
     * or entity unit (the bootstrap units are entity units) a resting state of the calling unit; in a sub-workflow a
     * state that continues the unwinding or handles the failure: a terminal of class {@code STEPPED_OUT} or
     * {@code FAILURE}, or a link state whose own {@code step_out} continues it. A remediation unit may route it to its
     * budget re-check as well: the state {@code remediation-<class>.budget-check} that runs
     * {@code remediation.check-budgets} (INV-REM-4, ADR 024); any other target is refused there as in every
     * sub-workflow. A target that is not a state of the unit is refused by {@link VerificationRule#STATE_EXISTS}.
     */
    private static void checkSteppedOutTarget(WorkflowDefinition definition, StateNode state,
            OutcomeTransition transition, List<Violation> violations) {
        var target = definition.states().get(transition.targetStateId());
        if (target == null) {
            return;
        }
        var targetOutcome = target.terminalOutcome();
        var targetClass = targetOutcome == null ? null : targetOutcome.outcomeClass();
        String detail;
        if (targetClass == OutcomeClass.SUCCESS) {
            detail = "a terminal state of class SUCCESS";
        } else {
            detail = switch (definition.scope()) {
                case PLAN -> PHASE_FALLBACK_STATES.contains(target.id()) ? null
                        : "not the phase's fallback state 'plan.return' or 'finalize.hand-back'";
                case EPIC, WORKSPACE, MACHINE, ENTITY -> isRestingState(target) ? null
                        : "not a resting state of the unit";
                case SUBWORKFLOW -> subWorkflowSteppedOutDetail(definition, target, targetClass).orElse(null);
            };
        }
        if (detail != null) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                    .stateId(state.id())
                    .location(transition.location())
                    .message("the call routes 'stepped_out' to '%s', which is %s".formatted(target.id(), detail))
                    .build());
        }
    }

    /**
     * @param targetClass the outcome class of the target when it is a terminal state; {@code null} otherwise
     * @return an empty value when a sub-workflow may route {@code stepped_out} to the target, otherwise what the target
     *         is not
     */
    private static Optional<String> subWorkflowSteppedOutDetail(WorkflowDefinition definition, StateNode target,
            @Nullable OutcomeClass targetClass) {
        var continuesStepOut = target.behavior() instanceof StateBehavior.InteractiveLinks
                || targetClass == OutcomeClass.STEPPED_OUT || targetClass == OutcomeClass.FAILURE;
        if (continuesStepOut) {
            return Optional.empty();
        }
        if (!definition.id().startsWith(REMEDIATION_UNIT_PREFIX)) {
            return Optional.of(
                    "neither a terminal of class STEPPED_OUT or FAILURE nor a link state that continues the step-out");
        }
        return isBudgetCheck(target) ? Optional.empty()
                : Optional.of("neither a terminal of class STEPPED_OUT or FAILURE, nor a link state that continues the step-out, nor the budget re-check 'remediation-<class>%s' running '%s'"
                .formatted(BUDGET_CHECK_SUFFIX, CHECK_BUDGETS));
    }

    /**
     * The budget re-check of a remediation unit, told by its state id and its primitive together: the state's last
     * segment is {@code budget-check}, as the remediation invariants find it, and it is
     * {@code auto remediation.check-budgets}.
     */
    private static boolean isBudgetCheck(StateNode state) {
        return state.id().endsWith(BUDGET_CHECK_SUFFIX)
                && state.behavior() instanceof StateBehavior.AutoStep auto
                && CHECK_BUDGETS.equals(auto.primitiveId());
    }

    /** A state that rests between events: a link, question, {@code job}, {@code composite_job} or {@code job llm}. */
    private static boolean isRestingState(StateNode state) {
        return switch (state.behavior()) {
            case StateBehavior.InteractiveLinks _, StateBehavior.QuestionWait _, StateBehavior.JobStep _,
                StateBehavior.ModelJob _ -> true;
            case StateBehavior.AutoStep _, StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ -> false;
        };
    }

    private static boolean areComplementary(ResultGuard g1, ResultGuard g2) {
        return g1.field().equals(g2.field()) && g1.negated() != g2.negated();
    }

    private static void checkInputValueMatch(StateNode state, String subWorkflowId, InputDecl input,
            CallValue value, List<Violation> violations) {
        switch (input.type()) {
            case InputType.Enumeration(var allowedValues) -> {
                if (value instanceof CallValue.EnumValue(var enumVal)) {
                    if (!allowedValues.contains(enumVal)) {
                        violations.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the value '%s' of input '%s' is not in the allowed enum values %s of '%s'"
                                        .formatted(enumVal, input.name(), allowedValues, subWorkflowId))
                                .build());
                    }
                } else {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the input '%s' of '%s' expects an enum value, but found %s"
                                    .formatted(input.name(), subWorkflowId, value))
                            .build());
                }
            }
            case InputType.IntRange(var min, var max) -> {
                if (value instanceof CallValue.IntValue(var intVal)) {
                    var minVal = min != null ? min : Integer.MIN_VALUE;
                    var maxVal = max != null ? max : Integer.MAX_VALUE;
                    if (intVal < minVal || intVal > maxVal) {
                        violations.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the integer value %d of input '%s' is out of range [%d..%d] for '%s'"
                                        .formatted(intVal, input.name(), minVal, maxVal, subWorkflowId))
                                .build());
                    }
                } else {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the input '%s' of '%s' expects an int value, but found %s"
                                    .formatted(input.name(), subWorkflowId, value))
                            .build());
                }
            }
            case InputType.EnumList(var allowedValues) -> {
                if (value instanceof CallValue.EnumList(var listVals)) {
                    if (listVals.isEmpty()) {
                        violations.add(Violation.builder()
                                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                .stateId(state.id())
                                .location(state.location())
                                .message("the input '%s' of '%s' must not be an empty list"
                                        .formatted(input.name(), subWorkflowId))
                                .build());
                    } else {
                        for (var elem : listVals) {
                            if (!allowedValues.contains(elem)) {
                                violations.add(Violation.builder()
                                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                                        .stateId(state.id())
                                        .location(state.location())
                                        .message("the list value '%s' of input '%s' is not in the allowed enum values %s of '%s'"
                                                .formatted(elem, input.name(), allowedValues, subWorkflowId))
                                        .build());
                            }
                        }
                    }
                } else {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the input '%s' of '%s' expects a list value, but found %s"
                                    .formatted(input.name(), subWorkflowId, value))
                            .build());
                }
            }
            case InputType.Text _, InputType.CommitMessage _, InputType.Path _, InputType.PathList _ -> {
                violations.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the input '%s' of '%s' is a typed value and must be bound from a slot, not a literal"
                                .formatted(input.name(), subWorkflowId))
                        .build());
            }
        }
    }

    private void checkSlotBinding(WorkflowDefinition definition, StateNode state, String subWorkflowId,
            InputDecl input, CallValue.SlotRef slotRef, List<Violation> violations) {
        var slot = definition.frontmatter().slots().stream()
                .filter(candidate -> candidate.name().equals(slotRef.name())).findFirst();
        if (slot.isEmpty()) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the slot '%s' bound to the input '%s' of '%s' is not declared in the frontmatter"
                            .formatted(slotRef.name(), input.name(), subWorkflowId))
                    .build());
            return;
        }
        if (!assignable(slot.get().type(), input.type())) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the type %s of the slot '%s' is not assignable to the input type %s of '%s'"
                            .formatted(slot.get().type().sourceText(), slotRef.name(), input.type().sourceText(),
                                    subWorkflowId))
                    .build());
        }
    }

    private void checkSlots(WorkflowDefinition definition, List<Violation> violations) {
        var slotNames = new LinkedHashSet<String>();
        for (var slot : definition.frontmatter().slots()) {
            slotNames.add(slot.name());
        }
        var graph = UnitGraph.of(definition);
        var fillers = new LinkedHashMap<String, Set<String>>();
        var readers = new LinkedHashMap<String, Set<String>>();
        var doubled = new LinkedHashMap<String, Set<String>>();
        for (var state : definition.states().values()) {
            var fills = state.fills();
            if (fills == null) {
                continue;
            }
            if (!slotNames.contains(fills.slotName())) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the fills clause of '%s' names an undeclared slot '%s'"
                                .formatted(state.id(), fills.slotName()))
                        .build());
            }
            var isFiller = state.behavior() instanceof StateBehavior.ModelJob
                    || state.behavior() instanceof StateBehavior.InteractiveLinks;
            if (!isFiller) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the fills clause of '%s' is on a state that never fills a slot; only a task or an operator wait fills one"
                                .formatted(state.id()))
                        .build());
            } else {
                fillers.computeIfAbsent(fills.slotName(), name -> new LinkedHashSet<>()).add(state.id());
            }
            if (state.behavior() instanceof StateBehavior.InteractiveLinks links) {
                var found = links.links().stream().anyMatch(link -> link.freeParams().stream()
                        .anyMatch(param -> param.name().equals(fills.fromParam())));
                if (!found) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the fills clause of '%s' names the from-parameter '%s', which no operator link declares"
                                    .formatted(state.id(), fills.fromParam()))
                            .build());
                }
            }
        }
        for (var state : definition.states().values()) {
            if (!(state.behavior() instanceof StateBehavior.SubWorkflowCall call)) {
                continue;
            }
            for (var value : call.paramBindings().values()) {
                if (!(value instanceof CallValue.SlotRef slotRef) || !slotNames.contains(slotRef.name())) {
                    continue;
                }
                var filling = fillers.getOrDefault(slotRef.name(), Set.of());
                if (filling.isEmpty()) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the slot '%s' read at the call in '%s' is never filled in the unit"
                                    .formatted(slotRef.name(), state.id()))
                            .build());
                } else if (!dominatedByAny(graph, definition.startingStates(), filling, state.id())) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the slot '%s' read at the call in '%s' is not filled on every path that reaches it"
                                    .formatted(slotRef.name(), state.id()))
                            .build());
                }
                var readersOfSlot = readers.computeIfAbsent(slotRef.name(), name -> new LinkedHashSet<>());
                if (!readersOfSlot.add(state.id())) {
                    doubled.computeIfAbsent(slotRef.name(), name -> new LinkedHashSet<>()).add(state.id());
                }
            }
        }
        for (var entry : readers.entrySet()) {
            var filling = fillers.getOrDefault(entry.getKey(), Set.of());
            if (filling.isEmpty()) {
                continue;
            }
            for (var reader : entry.getValue()) {
                if (doubled.getOrDefault(entry.getKey(), Set.of()).contains(reader)
                        || onFillFreeCycle(graph, filling, reader)) {
                    reportSecondRead(definition, entry.getKey(), reader, reader, violations);
                }
                for (var earlier : entry.getValue()) {
                    if (!earlier.equals(reader) && !dominatedByAny(graph, Set.of(earlier), filling, reader)) {
                        reportSecondRead(definition, entry.getKey(), reader, earlier, violations);
                    }
                }
            }
        }
    }

    /**
     * Whether a state reaches itself again without passing one of the given filling states: the read on the way back
     * would find the value the read at that state consumed.
     *
     * @param graph      the unit graph
     * @param dominators the states that fill the slot
     * @param state      the state that reads it
     * @return whether a fill-free path of at least one transition leads from the state back to it
     */
    private static boolean onFillFreeCycle(UnitGraph graph, Set<String> dominators, String state) {
        var seen = new LinkedHashSet<String>();
        var queue = new ArrayDeque<String>();
        for (var next : graph.successors(state)) {
            if (!dominators.contains(next) && seen.add(next)) {
                queue.add(next);
            }
        }
        while (!queue.isEmpty()) {
            var current = queue.poll();
            if (current.equals(state)) {
                return true;
            }
            for (var next : graph.successors(current)) {
                if (!dominators.contains(next) && seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        return false;
    }

    /**
     * Reports a read of a slot at a state after another read of it, with the two states named.
     *
     * @param unit    the unit under check, for the location of the later read
     * @param slot    the slot read twice
     * @param later   the state that reads it second
     * @param earlier the state that read it first
     */
    private static void reportSecondRead(WorkflowDefinition unit, String slot, String later, String earlier,
            List<Violation> violations) {
        violations.add(Violation.builder()
                .rule(VerificationRule.SUBWORKFLOW_CALL_CONTRACT)
                .stateId(later)
                .location(unit.states().get(later).location())
                .message("the slot '%s' is read at '%s' after the read at '%s'; the first read consumes it"
                        .formatted(slot, later, earlier))
                .build());
    }

    /**
     * Whether every path from one of the starting states to the target passes one of the dominators.
     * <p>
     * The dominance is over states: it proves that the call is reached through a state that fills the slot, and it
     * cannot express the outcome a task settlement carried. The engine closes that dimension at run time: only the
     * outcome {@code submitted} fills a slot, and a call that binds an unfilled slot is refused with
     * {@code precondition_unmet} / {@code input_unbound}.
     *
     * @param graph        the graph of the unit
     * @param starts       the states the unit is entered at
     * @param dominators   the states one of which every path must pass
     * @param target       the state that must be dominated
     * @return whether one of the dominators dominates the target
     */
    private static boolean dominatedByAny(UnitGraph graph, Collection<String> starts, Set<String> dominators,
            String target) {
        if (dominators.contains(target)) {
            return true;
        }
        if (starts.contains(target)) {
            return false;
        }
        var seen = new LinkedHashSet<>(starts);
        var queue = new ArrayDeque<>(starts.stream().filter(start -> !dominators.contains(start)).toList());
        while (!queue.isEmpty()) {
            var current = queue.poll();
            for (var next : graph.successors(current)) {
                if (dominators.contains(next)) {
                    continue;
                }
                if (next.equals(target)) {
                    return false;
                }
                if (seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        return true;
    }

    private static boolean assignable(InputType slotType, InputType inputType) {
        return switch (slotType) {
            case InputType.Enumeration(var values) -> inputType instanceof InputType.Enumeration(var admitted)
                    && admitted.containsAll(values);
            case InputType.IntRange(var min, var max) -> inputType instanceof InputType.IntRange(var low, var high)
                    && (low == null || min != null && min >= low) && (high == null || max != null && max <= high);
            case InputType.EnumList(var values) -> inputType instanceof InputType.EnumList(var admitted)
                    && admitted.containsAll(values);
            case InputType.Text(var min, var max) -> inputType instanceof InputType.Text(var low, var high)
                    && (low == null || min != null && min >= low) && (high == null || max != null && max <= high);
            case InputType.CommitMessage(var min, var max) -> inputType instanceof InputType.CommitMessage(var low, var high)
                    && (low == null || min != null && min >= low) && (high == null || max != null && max <= high);
            case InputType.Path _ -> inputType instanceof InputType.Path;
            case InputType.PathList(var min, var max) -> inputType instanceof InputType.PathList(var low, var high)
                    && (low == null || min != null && min >= low) && (high == null || max != null && max <= high);
        };
    }

    private void checkCallGraphDag(WorkflowDefinition definition, List<Violation> violations) {
        for (var state : definition.states().values()) {
            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                var callStack = new ArrayList<String>();
                callStack.add(definition.id());
                checkDagDfs(state, call.subWorkflowId(), callStack, violations);
            }
        }
    }

    private void checkDagDfs(StateNode rootState, String calleeId, List<String> callStack,
            List<Violation> violations) {
        if (callStack.contains(calleeId)) {
            var cyclePath = new ArrayList<>(callStack);
            cyclePath.add(calleeId);
            violations.add(Violation.builder()
                    .rule(VerificationRule.CALL_GRAPH_DAG)
                    .stateId(rootState.id())
                    .location(rootState.location())
                    .message("the sub-workflow call graph contains a cycle: %s"
                            .formatted(String.join(" -> ", cyclePath)))
                    .build());
            return;
        }
        if (callStack.size() >= 5) {
            var depthPath = new ArrayList<>(callStack);
            depthPath.add(calleeId);
            violations.add(Violation.builder()
                    .rule(VerificationRule.CALL_GRAPH_DAG)
                    .stateId(rootState.id())
                    .location(rootState.location())
                    .message("the sub-workflow call stack exceeds the maximum depth 5: %s"
                            .formatted(String.join(" -> ", depthPath)))
                    .build());
            return;
        }
        var calleeOpt = catalog.find(calleeId);
        if (calleeOpt.isPresent()) {
            callStack.add(calleeId);
            for (var state : calleeOpt.get().states().values()) {
                if (state.behavior() instanceof StateBehavior.SubWorkflowCall nextCall) {
                    checkDagDfs(rootState, nextCall.subWorkflowId(), callStack, violations);
                }
            }
            callStack.removeLast();
        }
    }

    private void checkGateProducerCoverage(WorkflowDefinition definition, UnitGraph graph,
            List<Violation> violations) {
        var producersByArtifact = new HashMap<String, Set<String>>();
        for (var state : definition.states().values()) {
            for (var artifact : producedArtifactsOf(state)) {
                producersByArtifact.computeIfAbsent(artifact, _ -> new LinkedHashSet<>()).add(state.id());
            }
        }

        for (var state : definition.states().values()) {
            for (var artifact : requiredArtifactsOf(state)) {
                checkProducerCoverage(definition, graph, state, state.location(), artifact,
                        producersByArtifact.getOrDefault(artifact, Set.of()), violations);
            }
            for (var link : UnitGraph.declaredLinks(state.behavior())) {
                for (var artifact : requiredArtifactsOf(link)) {
                    checkProducerCoverage(definition, graph, state, link.location(), artifact,
                            producersByArtifact.getOrDefault(artifact, Set.of()), violations);
                }
            }
        }
    }

    private void checkProducerCoverage(WorkflowDefinition definition, UnitGraph graph, StateNode state,
            SourceLocation location, String artifact, Set<String> producers, List<Violation> violations) {
        var reachableWithout = graph.reachableWithoutProducers(definition.startingStates(), producers);
        if (reachableWithout.contains(state.id())) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.GATE_PRODUCER_COVERAGE)
                    .stateId(state.id())
                    .location(location)
                    .message("the state '%s' requires the artifact '%s', but there is a path from %s without a producer"
                            .formatted(state.id(), artifact, startingPoint(definition)))
                    .build());
        }
    }

    private Set<String> producedArtifactsOf(StateNode state) {
        var produced = new LinkedHashSet<String>();
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto ->
                registry.find(auto.primitiveId()).ifPresent(p -> produced.addAll(p.producedArtifacts()));
            case StateBehavior.JobStep job ->
                registry.find(job.primitiveId()).ifPresent(p -> produced.addAll(p.producedArtifacts()));
            default -> {
            }
        }
        var factsId = state.factsPrimitiveId();
        if (factsId != null) {
            registry.find(factsId).ifPresent(p -> produced.addAll(p.producedArtifacts()));
        }
        return produced;
    }

    private Set<String> requiredArtifactsOf(StateNode state) {
        var required = new LinkedHashSet<String>();
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto ->
                registry.find(auto.primitiveId()).ifPresent(p -> required.addAll(p.requiredArtifacts()));
            case StateBehavior.JobStep job ->
                registry.find(job.primitiveId()).ifPresent(p -> required.addAll(p.requiredArtifacts()));
            default -> {
            }
        }
        var factsId = state.factsPrimitiveId();
        if (factsId != null) {
            registry.find(factsId).ifPresent(p -> required.addAll(p.requiredArtifacts()));
        }
        return required;
    }

    private Set<String> requiredArtifactsOf(LinkSpec link) {
        var required = new LinkedHashSet<String>();
        var guard = link.guard();
        if (guard != null) {
            UnitGraph.predicatesOf(guard.expr()).forEach(predId ->
                    registry.find(predId).ifPresent(p -> required.addAll(p.requiredArtifacts())));
        }
        if (link.action() instanceof LinkAction.ExecutePrimitive(var primitiveId)) {
            registry.find(primitiveId).ifPresent(p -> required.addAll(p.requiredArtifacts()));
        }
        return required;
    }

    /**
     * Rule 9: every completion is admitted by the class of the outcome it is declared on, every firing completes each
     * of its steps exactly once on every path, and every cycle measure sits where the specification admits it.
     */
    private void checkStepCompletion(WorkflowDefinition definition, UnitGraph graph, List<Violation> violations) {
        var outcomeClasses = new HashMap<OutcomeTransition, Optional<OutcomeClass>>();
        for (var state : definition.states().values()) {
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                var outcomeClass = outcomeClassOf(definition, state, transition);
                outcomeClasses.put(transition, outcomeClass);
                var seenStepsOnTransition = new HashSet<String>();
                for (var completion : transition.completions()) {
                    if (!seenStepsOnTransition.add(completion.stepId())) {
                        violations.add(Violation.builder()
                                .rule(VerificationRule.STEP_COMPLETION)
                                .stateId(state.id())
                                .location(completion.location())
                                .message("the step '%s' is completed twice on the same transition"
                                        .formatted(completion.stepId()))
                                .build());
                    }
                    checkCompletionAdmission(state, transition, completion, outcomeClass.orElse(null), violations);
                }
            }
        }
        for (var state : definition.states().values()) {
            checkStateCycleMeasures(definition, graph, state, outcomeClasses, violations);
        }
        checkFirings(definition, graph, outcomeClasses, violations);
    }

    /**
     * Checks that the class of the outcome admits the status a completion settles the step with (Rule 9, "Class
     * admits the completion"). An outcome whose class cannot be established admits no completion.
     */
    private static void checkCompletionAdmission(StateNode state, OutcomeTransition transition,
            StepCompletion completion, @Nullable OutcomeClass outcomeClass, List<Violation> violations) {
        var stepId = completion.stepId();
        if (outcomeClass == null) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.STEP_COMPLETION)
                    .stateId(state.id())
                    .location(completion.location())
                    .message("the step '%s' is completed on the outcome '%s', whose class cannot be established"
                            .formatted(stepId, transition.outcomeName()))
                    .build());
            return;
        }
        var detail = switch (completion.status()) {
            case DONE -> outcomeClass == OutcomeClass.SUCCESS ? null
                    : "is completed as done on an outcome of class %s, which is not SUCCESS".formatted(outcomeClass);
            // Whether a lost or infeasible route is the declared conservative route of an optional step is not
            // checked: the AST declares no optional step and no conservative route (ADR 002, named seam).
            case SKIPPED -> outcomeClass == OutcomeClass.SUCCESS || outcomeClass == OutcomeClass.SKIP
                    || (outcomeClass == OutcomeClass.INDETERMINATE
                    && UnitGraph.LOST_OUTCOME.equals(transition.outcomeName()))
                    || (outcomeClass == OutcomeClass.FAILURE && "infeasible".equals(transition.outcomeName()))
                    ? null : "is completed as skipped on an outcome of class %s".formatted(outcomeClass);
            case FAILED -> outcomeClass != OutcomeClass.UNSETTLED && outcomeClass != OutcomeClass.STEPPED_OUT ? null
                    : "is completed as failed on an outcome of class %s".formatted(outcomeClass);
            case WAIVED -> isRemediationWaiver(state, transition) && outcomeClass == OutcomeClass.SUCCESS ? null
                    : "is completed as waived on a transition that is not the 'waived' outcome of a call to a"
                    + " remediation unit";
        };
        if (detail != null) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.STEP_COMPLETION)
                    .stateId(state.id())
                    .location(completion.location())
                    .message("the step '%s' %s".formatted(stepId, detail))
                    .build());
        }
    }

    private static boolean isRemediationWaiver(StateNode state, OutcomeTransition transition) {
        return state.behavior() instanceof StateBehavior.SubWorkflowCall call
                && call.subWorkflowId().startsWith(REMEDIATION_UNIT_PREFIX)
                && "waived".equals(transition.outcomeName());
    }

    /**
     * Checks every firing of the unit (Rule 9, "Once per firing"), one step at a time. A firing opens at an opening:
     * the start state, a named region entry state, or a link target of a {@link CycleMeasure#STEP_LIST} hub. An
     * opening begins the steps completed on a path from it before another opening is reached, but for a step
     * completed on a transition into it from outside that reach, which the opening follows rather than begins; a step
     * completed on a loop-back into the opening from inside the reach stays begun. A firing of a step ends at the
     * next opening of the same step once the step is completed (a re-entry into one of its openings while it is open
     * continues the firing), at {@link #MERGE_GATE}, or at a terminal state; it passes the opening of another step
     * without ending. Every such path completes the step exactly once. A path ends early, without judgement, on an
     * outcome of class {@code UNSETTLED} or {@code STEPPED_OUT}; entering one of {@link #IMPLICIT_FAILED_STATES}
     * completes the open step as {@code failed} (ADR 021).
     */
    private void checkFirings(WorkflowDefinition definition, UnitGraph graph,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses, List<Violation> violations) {
        var openings = openingsOf(definition);
        var stepsByOpening = new LinkedHashMap<String, Set<String>>();
        for (var opening : openings) {
            stepsByOpening.put(opening, stepsBegunAt(definition, graph, openings, opening, outcomeClasses));
        }
        var reported = new HashSet<Violation>();
        stepsByOpening.forEach((opening, steps) -> steps.forEach(stepId -> {
            var openingsOfStep = new HashSet<String>();
            stepsByOpening.forEach((candidate, begun) -> {
                if (begun.contains(stepId)) {
                    openingsOfStep.add(candidate);
                }
            });
            walkFiring(definition, openingsOfStep, opening, stepId, outcomeClasses, reported);
        }));
        reported.stream()
                .sorted(Comparator.comparing((Violation violation) -> violation.location().line())
                        .thenComparing(Violation::message))
                .forEach(violations::add);
    }

    /**
     * @return the steps an opening begins: those completed on a path from it before another opening is reached, less
     *         every step completed on a transition into it from a state outside that reach; a completion on a
     *         loop-back from inside the reach into the opening settles a firing of the opening itself and keeps the
     *         step
     */
    private static Set<String> stepsBegunAt(WorkflowDefinition definition, UnitGraph graph, Set<String> openings,
            String opening, Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses) {
        var reach = firingReach(definition, openings, opening, outcomeClasses);
        var steps = stepsCompletedIn(definition, reach);
        for (var source : graph.predecessors(opening)) {
            var sourceState = definition.states().get(source);
            if (sourceState == null || reach.contains(source)) {
                continue;
            }
            UnitGraph.allTransitions(sourceState.behavior()).stream()
                    .filter(transition -> opening.equals(transition.targetStateId()))
                    .flatMap(transition -> transition.completions().stream())
                    .forEach(completion -> steps.remove(completion.stepId()));
        }
        return steps;
    }

    private Set<String> openingsOf(WorkflowDefinition definition) {
        var openings = new LinkedHashSet<>(definition.startingStates());
        definition.states().keySet().stream().filter(REGION_ENTRY_STATES::contains).forEach(openings::add);
        for (var state : definition.states().values()) {
            if (cycleMeasureOf(state) == CycleMeasure.STEP_LIST) {
                for (var transition : UnitGraph.allTransitions(state.behavior())) {
                    var target = definition.states().get(transition.targetStateId());
                    if (target != null && !isTerminal(target) && !MERGE_GATE.equals(target.id())
                            && !IMPLICIT_FAILED_STATES.contains(target.id())) {
                        openings.add(target.id());
                    }
                }
            }
        }
        return openings;
    }

    /**
     * @return the states a path from the opening reaches before it ends or another opening is reached, the opening
     *         included
     */
    private static Set<String> firingReach(WorkflowDefinition definition, Set<String> openings, String opening,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses) {
        var seen = new LinkedHashSet<>(Set.of(opening));
        var queue = new ArrayDeque<>(List.of(opening));
        while (!queue.isEmpty()) {
            var state = definition.states().get(queue.poll());
            if (state == null) {
                continue;
            }
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                var target = transition.targetStateId();
                var targetState = definition.states().get(target);
                boolean ends = endsEarly(transition, outcomeClasses) || IMPLICIT_FAILED_STATES.contains(target)
                        || MERGE_GATE.equals(target) || targetState == null || isTerminal(targetState)
                        || (openings.contains(target) && !target.equals(opening));
                if (!ends && seen.add(target)) {
                    queue.add(target);
                }
            }
        }
        return seen;
    }

    /** @return the steps completed on a transition that leaves one of the states */
    private static Set<String> stepsCompletedIn(WorkflowDefinition definition, Set<String> stateIds) {
        var steps = new LinkedHashSet<String>();
        stateIds.stream().map(definition.states()::get).filter(Objects::nonNull)
                .flatMap(state -> UnitGraph.allTransitions(state.behavior()).stream())
                .flatMap(transition -> transition.completions().stream())
                .forEach(completion -> steps.add(completion.stepId()));
        return steps;
    }

    /** A position of a firing path: the state reached and whether the step has been completed on the way. */
    private record FiringPosition(String stateId, boolean completed) {
    }

    /**
     * Walks every path of a firing of one step from its opening and reports a second completion, a path that ends
     * without one, and a completion on the transition into an implicit-failed state.
     *
     * @param openingsOfStep the openings that begin the step; entering one ends the path once the step is completed
     */
    private void walkFiring(WorkflowDefinition definition, Set<String> openingsOfStep, String opening, String stepId,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses, Set<Violation> reported) {
        var start = new FiringPosition(opening, false);
        var seen = new HashSet<>(Set.of(start));
        var stack = new ArrayDeque<>(List.of(start));
        while (!stack.isEmpty()) {
            var position = stack.pop();
            var state = definition.states().get(position.stateId());
            if (state == null) {
                continue;
            }
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                var completion = transition.completions().stream()
                        .filter(candidate -> candidate.stepId().equals(stepId)).findFirst();
                if (completion.isPresent() && position.completed()) {
                    reported.add(Violation.builder()
                            .rule(VerificationRule.STEP_COMPLETION)
                            .stateId(state.id())
                            .location(completion.get().location())
                            .message("the step '%s' is completed twice in one firing from '%s'"
                                    .formatted(stepId, opening))
                            .build());
                    continue;
                }
                var completed = position.completed() || completion.isPresent();
                var target = transition.targetStateId();
                if (endsEarly(transition, outcomeClasses)) {
                    continue;
                }
                if (IMPLICIT_FAILED_STATES.contains(target)) {
                    if (completion.isPresent()) {
                        reported.add(Violation.builder()
                                .rule(VerificationRule.STEP_COMPLETION)
                                .stateId(state.id())
                                .location(completion.get().location())
                                .message("the step '%s' is completed on the transition into '%s', whose entry records the open firing as failed"
                                        .formatted(stepId, target))
                                .build());
                    }
                    continue;
                }
                var targetState = definition.states().get(target);
                // The next opening of the same step ends the firing once the step is completed; entering it while
                // the step is open continues the firing, and the opening of another step does not end it.
                boolean ends = MERGE_GATE.equals(target) || (targetState != null && isTerminal(targetState))
                        || (completed && openingsOfStep.contains(target));
                if (ends) {
                    if (!completed) {
                        reported.add(Violation.builder()
                                .rule(VerificationRule.STEP_COMPLETION)
                                .stateId(state.id())
                                .location(transition.location())
                                .message("the step '%s' is not completed on a firing path from '%s' that ends with the outcome '%s' into '%s'"
                                        .formatted(stepId, opening, transition.outcomeName(), target))
                                .build());
                    }
                } else if (targetState != null) {
                    var next = new FiringPosition(target, completed);
                    if (seen.add(next)) {
                        stack.push(next);
                    }
                }
            }
        }
    }

    private static boolean endsEarly(OutcomeTransition transition,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses) {
        return outcomeClasses.getOrDefault(transition, Optional.empty())
                .filter(outcomeClass -> outcomeClass == OutcomeClass.UNSETTLED
                        || outcomeClass == OutcomeClass.STEPPED_OUT)
                .isPresent();
    }

    private CycleMeasure cycleMeasureOf(StateNode state) {
        return primitiveOfState(state).map(Primitive::cycleMeasure).orElse(CycleMeasure.NONE);
    }

    private Optional<Primitive<?, ?>> primitiveOfState(StateNode state) {
        return switch (state.behavior()) {
            case StateBehavior.AutoStep auto -> registry.find(auto.primitiveId());
            case StateBehavior.JobStep job -> registry.find(job.primitiveId());
            case StateBehavior.ModelJob _, StateBehavior.QuestionWait _, StateBehavior.InteractiveLinks _,
                StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ -> Optional.empty();
        };
    }

    /**
     * Checks where a primitive's cycle measure may sit (Rule 9, "Cycle measures"), naming no state id: a
     * {@code STEP_LIST} hub belongs to a unit with a step list (a unit that completes steps), and every pass of it
     * settles exactly one step; an {@code ARCHIVE_STEPS} state belongs to an epic unit, with an archive path from it
     * to a terminal state that commits and lands (ADR 022); the transition of the exhaustion outcome of an
     * {@code ATTEMPT_CAP} primitive leaves every cycle through the state (that the outcome exists and has the class
     * {@code FAILURE} is refused at registration by {@code PrimitiveRegistry}).
     */
    private void checkStateCycleMeasures(WorkflowDefinition definition, UnitGraph graph, StateNode state,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses, List<Violation> violations) {
        var primitiveOpt = primitiveOfState(state);
        if (primitiveOpt.isEmpty()) {
            return;
        }
        var primitive = primitiveOpt.get();
        switch (primitive.cycleMeasure()) {
            case STEP_LIST -> {
                if (!hasStepList(definition)) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.STEP_COMPLETION)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the cycle measure STEP_LIST of the state '%s' is admitted only on the dispatch hub of a unit with a step list, but the unit '%s' completes no step"
                                    .formatted(state.id(), definition.id()))
                            .build());
                } else {
                    checkStepListPasses(definition, state, outcomeClasses, violations);
                }
            }
            case ARCHIVE_STEPS -> {
                if (definition.scope() != WorkflowScope.EPIC) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.STEP_COMPLETION)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the cycle measure ARCHIVE_STEPS of the state '%s' is admitted only in an epic unit, but the unit has scope %s"
                                    .formatted(state.id(), definition.scope()))
                            .build());
                } else if (!reachesTerminal(definition, graph, state)) {
                    violations.add(Violation.builder()
                            .rule(VerificationRule.STEP_COMPLETION)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the cycle measure ARCHIVE_STEPS of the state '%s' is admitted only on the archive path, but no path leads from it to a terminal state"
                                    .formatted(state.id()))
                            .build());
                } else {
                    checkArchiveCommitAndLand(definition, graph, state, violations);
                }
            }
            case ATTEMPT_CAP -> checkAttemptCap(graph, state, primitive, violations);
            case NONE -> {
                // no measure, nothing to place
            }
        }
    }

    private void checkAttemptCap(UnitGraph graph, StateNode state, Primitive<?, ?> primitive,
            List<Violation> violations) {
        // PrimitiveRegistry refuses to register an ATTEMPT_CAP primitive without an exhaustion outcome among its
        // outcomes of class FAILURE (ATTEMPT_CAP_WITHOUT_FAILURE_EXHAUSTION), so a registered primitive always has
        // one; a primitive that has none is still refused here rather than passed.
        var exhaustionOpt = primitive.exhaustionOutcome();
        if (exhaustionOpt.isEmpty()) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.STEP_COMPLETION)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the primitive '%s' of the state '%s' declares the cycle measure ATTEMPT_CAP but no exhaustion outcome"
                            .formatted(primitive.id(), state.id()))
                    .build());
            return;
        }
        var exhaustion = exhaustionOpt.get();
        for (var transition : UnitGraph.allTransitions(state.behavior())) {
            if (exhaustion.equals(transition.outcomeName())
                    && graph.forwardClosure(Set.of(transition.targetStateId())).contains(state.id())) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.STEP_COMPLETION)
                        .stateId(state.id())
                        .location(transition.location())
                        .message("the exhaustion transition '%s' of the attempt cap of the state '%s' does not leave the cycle"
                                .formatted(exhaustion, state.id()))
                        .build());
            }
        }
    }

    /**
     * A position of a pass of a dispatch hub: the state reached, the distinct steps settled on the way (at most two)
     * and the first of them completed a second time on the way ({@code null} while none is).
     */
    private record PassPosition(String stateId, Set<String> settled, @Nullable String repeated) {
    }

    /**
     * What the passes that leave a dispatch hub with one transition settle: the number of distinct steps of each pass
     * (at most two) and, per path, the first step that path completes a second time.
     */
    private record PassSettlements(Set<Integer> distinctCounts, Set<String> repeatedSteps) {
    }

    /**
     * Rule 9, {@code STEP_LIST}: every pass of the dispatch hub fires and settles exactly one completion of one step.
     * A pass is a path that leaves the hub on one of its outcomes and returns to it; a path that enters a terminal
     * state, {@link #MERGE_GATE} or an implicit-failed state leaves the step list instead, and one that ends early on
     * an {@code UNSETTLED} or {@code STEPPED_OUT} outcome hands its step back. Each outcome of the hub with a pass that
     * settles no step, or more than one distinct step, is refused at its transition, and so is a pass of it that
     * completes a step more than once: the first step a path of the pass completes a second time is named as
     * completed twice, whether or not the firing check also refuses the second completion (ADR 022). A pass that
     * repeats two steps names the first only; it is refused as settling more than one distinct step as well.
     */
    private static void checkStepListPasses(WorkflowDefinition definition, StateNode hub,
            Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses, List<Violation> violations) {
        for (var start : UnitGraph.allTransitions(hub.behavior())) {
            var settlements = passSettlements(definition, hub.id(), start, outcomeClasses);
            if (settlements.distinctCounts().contains(0)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.STEP_COMPLETION)
                        .stateId(hub.id())
                        .location(start.location())
                        .message("the cycle measure STEP_LIST of the state '%s' requires every pass to settle one step, but a pass that leaves it with the outcome '%s' settles none"
                                .formatted(hub.id(), start.outcomeName()))
                        .build());
            }
            if (settlements.distinctCounts().contains(2)) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.STEP_COMPLETION)
                        .stateId(hub.id())
                        .location(start.location())
                        .message("the cycle measure STEP_LIST of the state '%s' requires every pass to settle one step, but a pass that leaves it with the outcome '%s' settles more than one"
                                .formatted(hub.id(), start.outcomeName()))
                        .build());
            }
            for (var stepId : settlements.repeatedSteps()) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.STEP_COMPLETION)
                        .stateId(hub.id())
                        .location(start.location())
                        .message("the cycle measure STEP_LIST of the state '%s' requires every pass to settle one step once, but a pass that leaves it with the outcome '%s' completes the step '%s' twice"
                                .formatted(hub.id(), start.outcomeName(), stepId))
                        .build());
            }
        }
    }

    /**
     * @return the number of distinct steps settled, at most two, on each pass that leaves the hub with the transition
     *         and returns to it, and the first step each such path completes a second time, in name order; both empty when
     *         no path of it returns
     */
    private static PassSettlements passSettlements(WorkflowDefinition definition, String hubId,
            OutcomeTransition start, Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses) {
        var settlements = new PassSettlements(new HashSet<>(), new TreeSet<>());
        var seen = new HashSet<PassPosition>();
        var stack = new ArrayDeque<PassPosition>();
        advancePass(definition, hubId, start, new PassPosition(hubId, Set.of(), null), outcomeClasses, settlements,
                seen, stack);
        while (!stack.isEmpty()) {
            var position = stack.pop();
            var state = definition.states().get(position.stateId());
            for (var transition : UnitGraph.allTransitions(state.behavior())) {
                advancePass(definition, hubId, transition, position, outcomeClasses, settlements, seen, stack);
            }
        }
        return settlements;
    }

    private static void advancePass(WorkflowDefinition definition, String hubId, OutcomeTransition transition,
            PassPosition before, Map<OutcomeTransition, Optional<OutcomeClass>> outcomeClasses,
            PassSettlements settlements, Set<PassPosition> seen, ArrayDeque<PassPosition> stack) {
        if (endsEarly(transition, outcomeClasses)) {
            return;
        }
        var settledSteps = new LinkedHashSet<>(before.settled());
        var repeated = before.repeated();
        for (var completion : transition.completions()) {
            var stepId = completion.stepId();
            if (settledSteps.contains(stepId)) {
                if (repeated == null) {
                    repeated = stepId;
                }
            } else if (settledSteps.size() < 2) {
                settledSteps.add(stepId);
            }
        }
        var settled = Set.copyOf(settledSteps);
        var target = transition.targetStateId();
        if (hubId.equals(target)) {
            settlements.distinctCounts().add(settled.size());
            if (repeated != null) {
                settlements.repeatedSteps().add(repeated);
            }
            return;
        }
        var targetState = definition.states().get(target);
        if (targetState == null || isTerminal(targetState) || MERGE_GATE.equals(target)
                || IMPLICIT_FAILED_STATES.contains(target)) {
            return;
        }
        var next = new PassPosition(target, settled, repeated);
        if (seen.add(next)) {
            stack.push(next);
        }
    }

    /**
     * Rule 9, {@code ARCHIVE_STEPS}: the archive path of the state commits and lands before it ends in the terminal
     * (the remaining archive steps commit, land, archived). A cycle through the state passes a call of the commit
     * sub-workflow {@code git.commit_and_push}, and a cycle through it passes a {@code job} or {@code composite_job}
     * state, the landing; each part that is missing is refused at the state (ADR 022).
     */
    private static void checkArchiveCommitAndLand(WorkflowDefinition definition, UnitGraph graph, StateNode state,
            List<Violation> violations) {
        var onCycle = new LinkedHashSet<>(graph.forwardClosure(graph.successors(state.id())));
        onCycle.retainAll(graph.backwardClosure(Set.of(state.id())));
        var cycleStates = onCycle.stream().map(definition.states()::get).filter(Objects::nonNull).toList();
        var commits = cycleStates.stream().anyMatch(candidate -> candidate.behavior()
                instanceof StateBehavior.SubWorkflowCall call && CompiledInvariants.GIT_UNIT.equals(call.subWorkflowId()));
        var lands = cycleStates.stream().anyMatch(candidate -> candidate.behavior() instanceof StateBehavior.JobStep);
        if (!commits) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.STEP_COMPLETION)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the cycle measure ARCHIVE_STEPS of the state '%s' is admitted only on an archive path that commits, but no cycle through it passes a call of '%s'"
                            .formatted(state.id(), CompiledInvariants.GIT_UNIT))
                    .build());
        }
        if (!lands) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.STEP_COMPLETION)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the cycle measure ARCHIVE_STEPS of the state '%s' is admitted only on an archive path that lands, but no cycle through it passes a job state"
                            .formatted(state.id()))
                    .build());
        }
    }

    private static boolean hasStepList(WorkflowDefinition definition) {
        return definition.states().values().stream()
                .flatMap(state -> UnitGraph.allTransitions(state.behavior()).stream())
                .anyMatch(transition -> !transition.completions().isEmpty());
    }

    private static boolean reachesTerminal(WorkflowDefinition definition, UnitGraph graph, StateNode state) {
        return graph.forwardClosure(Set.of(state.id())).stream()
                .map(definition.states()::get)
                .anyMatch(reached -> reached != null && isTerminal(reached));
    }

    private Optional<OutcomeClass> outcomeClassOf(WorkflowDefinition definition, StateNode state,
            OutcomeTransition transition) {
        var outcomeName = transition.outcomeName();
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto -> {
                var primitive = registry.find(auto.primitiveId());
                if (primitive.isPresent()) {
                    for (var outcome : primitive.get().outcomeType().getEnumConstants()) {
                        var po = (PrimitiveOutcome) outcome;
                        if (po.wireName().equals(outcomeName)) {
                            return Optional.of(po.outcomeClass());
                        }
                    }
                }
            }
            case StateBehavior.JobStep job -> {
                var primitive = registry.find(job.primitiveId());
                if (primitive.isPresent()) {
                    for (var outcome : primitive.get().outcomeType().getEnumConstants()) {
                        var po = (PrimitiveOutcome) outcome;
                        if (po.wireName().equals(outcomeName)) {
                            return Optional.of(po.outcomeClass());
                        }
                    }
                }
            }
            case StateBehavior.ModelJob modelJob -> {
                if (UnitGraph.LOST_OUTCOME.equals(outcomeName)) {
                    return Optional.of(OutcomeClass.INDETERMINATE);
                }
                var entityKind = entityKinds.find(modelJob.entityKind());
                if (entityKind.isPresent()) {
                    var primitive = registry.find(entityKind.get().returnEvaluationPrimitiveId());
                    if (primitive.isPresent()) {
                        for (var outcome : primitive.get().outcomeType().getEnumConstants()) {
                            var po = (PrimitiveOutcome) outcome;
                            if (po.wireName().equals(outcomeName)) {
                                return Optional.of(po.outcomeClass());
                            }
                        }
                    }
                }
            }
            case StateBehavior.SubWorkflowCall call -> {
                if ("stepped_out".equals(outcomeName)) {
                    return Optional.of(OutcomeClass.STEPPED_OUT);
                }
                var callee = catalog.find(call.subWorkflowId());
                if (callee.isPresent()) {
                    for (var calleeState : callee.get().states().values()) {
                        var calleeOutcome = calleeState.terminalOutcome();
                        if (calleeOutcome != null && calleeOutcome.id().equals(outcomeName)) {
                            return Optional.of(calleeOutcome.outcomeClass());
                        }
                    }
                }
            }
            case StateBehavior.QuestionWait _ -> {
                // The resolution outcomes of a question class carry no outcome class: the specification gives each
                // class its closed outcome set and no class per outcome (Workflow DSL, Question States), and every
                // resolution enters a re-entrant state that decides. A completion on one is therefore refused.
                return Optional.empty();
            }
            case StateBehavior.InteractiveLinks _ -> {
                for (var link : UnitGraph.declaredLinks(state.behavior())) {
                    if (link.transitions().contains(transition)
                            && link.action() instanceof LinkAction.ExecutePrimitive(var primId)) {
                        var primitive = registry.find(primId);
                        if (primitive.isPresent()) {
                            for (var outcome : primitive.get().outcomeType().getEnumConstants()) {
                                var po = (PrimitiveOutcome) outcome;
                                if (po.wireName().equals(outcomeName)) {
                                    return Optional.of(po.outcomeClass());
                                }
                            }
                        }
                    }
                }
                return Optional.empty();
            }
            case StateBehavior.TerminalState _ -> {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * Rule 10: a declared {@code link} clause is an operator link, admitted in every unit and every scope; a unit a
     * worker acts in (the entity unit of every registered entity kind and the task protocol unit {@code worker-task})
     * renders its links from the entity kind instead and declares none, so a resting link state there would be
     * rendered to a model. Every unit a worker unit reaches through a call is a worker unit too (Rule 4) and is checked
     * with it.
     */
    private void checkOperatorLinks(WorkflowDefinition definition, List<Violation> violations) {
        if (!isWorkerUnit(definition)) {
            return;
        }
        for (var state : definition.states().values()) {
            if (state.behavior() instanceof StateBehavior.InteractiveLinks) {
                violations.add(Violation.builder()
                        .rule(VerificationRule.OPERATOR_LINKS_APART)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the resting link state '%s' declares links in the worker unit '%s'; a model acts only through "
                                .formatted(state.id(), definition.id())
                                + "the links of its task entity, never through a declared link clause")
                        .build());
            } else if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                firstCalleeWithLinks(call.subWorkflowId()).ifPresent(callee -> violations.add(Violation.builder()
                        .rule(VerificationRule.OPERATOR_LINKS_APART)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the sub-workflow '%s' reached by the call of the worker unit '%s' declares links, which a model "
                                .formatted(callee, definition.id())
                                + "never acts through")
                        .build()));
            }
        }
    }

    /**
     * @param definition a unit
     * @return whether a worker acts in the unit: it is {@code worker-task} or the entity unit of a registered kind
     */
    private boolean isWorkerUnit(WorkflowDefinition definition) {
        return WORKER_TASK.equals(definition.id()) || entityKinds.entityUnits().contains(definition.id());
    }

    /**
     * Walks the sub-workflows a call reaches, the callee and every unit it calls in turn. Each unit is visited once, so
     * a call cycle, which Rule 7 refuses, does not loop; an unregistered callee is refused by Rule 6 and contributes
     * nothing.
     *
     * @param calleeId the unit the call names
     * @return the first reached unit, in call order, that declares a resting link state
     */
    private Optional<String> firstCalleeWithLinks(String calleeId) {
        var visited = new HashSet<String>();
        var queue = new ArrayDeque<>(List.of(calleeId));
        while (!queue.isEmpty()) {
            var id = queue.poll();
            if (!visited.add(id)) {
                continue;
            }
            var calleeOpt = catalog.find(id);
            if (calleeOpt.isEmpty()) {
                continue;
            }
            for (var calleeState : calleeOpt.get().states().values()) {
                switch (calleeState.behavior()) {
                    case StateBehavior.InteractiveLinks _ -> {
                        return Optional.of(id);
                    }
                    case StateBehavior.SubWorkflowCall nested -> queue.add(nested.subWorkflowId());
                    default -> {
                        // no declared link and no further call
                    }
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Rule 11: every engine-chained cycle carries a cycle measure and every other cycle awaits an event. A unit with
     * more simple cycles than {@link UnitGraph#CYCLE_CAP} is refused as a whole instead of being searched to the end
     * (ADR 045).
     */
    private void checkCycleAwaitedEvent(WorkflowDefinition definition, List<Violation> violations) {
        var found = UnitGraph.findSimpleCycles(definition);
        if (found.isEmpty()) {
            var firstState = definition.states().get(unitStateId(definition));
            violations.add(Violation.builder()
                    .rule(VerificationRule.CYCLE_AWAITED_EVENT)
                    .stateId(unitStateId(definition))
                    .location(firstState != null ? firstState.location() : definition.location())
                    .message("the unit '%s' carries more than %d simple cycles, the most Rule 11 enumerates"
                            .formatted(definition.id(), UnitGraph.CYCLE_CAP))
                    .build());
            return;
        }
        var cycles = found.get();
        var reportedCycles = new HashSet<String>();
        for (var cycle : cycles) {
            var cycleKey = String.join(" -> ", cycle);
            if (!reportedCycles.add(cycleKey)) {
                continue;
            }
            if (isEngineChainedCycle(definition, cycle)) {
                if (!hasCycleMeasure(definition, cycle)) {
                    var firstState = definition.states().get(cycle.getFirst());
                    var location = firstState != null ? firstState.location() : definition.location();
                    violations.add(Violation.builder()
                            .rule(VerificationRule.CYCLE_AWAITED_EVENT)
                            .stateId(cycle.getFirst())
                            .location(location)
                            .message("the engine-chained cycle '%s' has no cycle measure".formatted(cycleKey))
                            .build());
                }
            } else {
                if (!hasAwaitedEvent(definition, cycle)) {
                    var firstState = definition.states().get(cycle.getFirst());
                    var location = firstState != null ? firstState.location() : definition.location();
                    violations.add(Violation.builder()
                            .rule(VerificationRule.CYCLE_AWAITED_EVENT)
                            .stateId(cycle.getFirst())
                            .location(location)
                            .message("the cycle '%s' has no awaited event".formatted(cycleKey))
                            .build());
                }
            }
        }
    }

    private static boolean isEngineChainedCycle(WorkflowDefinition definition, List<String> cycle) {
        for (int i = 0; i < cycle.size() - 1; i++) {
            var state = definition.states().get(cycle.get(i));
            if (state == null) {
                return false;
            }
            if (!(state.behavior() instanceof StateBehavior.AutoStep
                    || state.behavior() instanceof StateBehavior.SubWorkflowCall)) {
                return false;
            }
        }
        return true;
    }

    private boolean hasCycleMeasure(WorkflowDefinition definition, List<String> cycle) {
        for (int i = 0; i < cycle.size() - 1; i++) {
            var state = definition.states().get(cycle.get(i));
            if (state != null && state.behavior() instanceof StateBehavior.AutoStep auto) {
                var primitive = registry.find(auto.primitiveId());
                if (primitive.isPresent() && primitive.get().cycleMeasure() != CycleMeasure.NONE) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasAwaitedEvent(WorkflowDefinition definition, List<String> cycle) {
        for (int i = 0; i < cycle.size() - 1; i++) {
            var fromId = cycle.get(i);
            var toId = cycle.get(i + 1);
            if (stepAwaitsEvent(definition, fromId, toId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Decides whether the edge {@code fromId -> toId} waits for an event (Rule 11b). A {@code job},
     * {@code composite_job} or {@code job llm} state awaits its job or task on every edge. A question state awaits the
     * answer on the edges of its own resolution outcomes only.
     */
    private boolean stepAwaitsEvent(WorkflowDefinition definition, String fromId, String toId) {
        var state = definition.states().get(fromId);
        if (state == null) {
            return false;
        }
        return switch (state.behavior()) {
            case StateBehavior.JobStep _, StateBehavior.ModelJob _ -> true;
            case StateBehavior.QuestionWait question -> question.transitions().stream()
                    .anyMatch(transition -> toId.equals(transition.targetStateId()));
            case StateBehavior.InteractiveLinks _ -> traversedLinkAwaits(definition, state, toId);
            case StateBehavior.AutoStep auto -> registry.find(auto.primitiveId())
                    .map(p -> p.awaitedEvent() != AwaitedEvent.NONE).orElse(false);
            case StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ -> false;
        };
    }

    /**
     * Decides whether the edge {@code fromId -> toId} through a declared link of a resting link state waits for an
     * external event. A declared link of an operator wait awaits the operator's act; in a worker unit, whose links a
     * model follows, a {@code submit} link awaits the model and a {@code noop} link its primitive's awaited event.
     */
    private boolean traversedLinkAwaits(WorkflowDefinition definition, StateNode state, String toId) {
        var workerUnit = isWorkerUnit(definition);
        for (var link : UnitGraph.declaredLinks(state.behavior())) {
            boolean traverses = link.transitions().stream().anyMatch(t -> toId.equals(t.targetStateId()));
            if (!traverses) {
                continue;
            }
            if (!workerUnit || link.form() == LinkForm.SUBMIT) {
                return true;
            }
            var primitive = registry.find(primitiveOf(link));
            if (primitive.isPresent() && primitive.get().awaitedEvent() != AwaitedEvent.NONE) {
                return true;
            }
        }
        return false;
    }

    private static void checkExitPaths(WorkflowDefinition definition, UnitGraph graph, boolean defaultLostRoute,
            List<Violation> violations) {
        if (definition.scope() == WorkflowScope.WORKSPACE) {
            var roots = definition.startingStates();
            var returning = graph.backwardClosure(Set.copyOf(roots));
            definition.states().values().stream()
                    .filter(state -> !isTerminal(state) && !returning.contains(state.id()))
                    .forEach(state -> violations.add(Violation.builder()
                            .rule(VerificationRule.EXIT_PATH)
                            .stateId(state.id())
                            .location(state.location())
                            .message("the state '%s' has no path back to %s".formatted(state.id(), startingPoint(definition)))
                            .build()));
            return;
        }
        if (definition.scope() == WorkflowScope.MACHINE) {
            checkMachineExitPaths(definition, graph, violations);
            return;
        }
        var exits = new LinkedHashSet<String>();
        for (var state : definition.states().values()) {
            if (isTerminal(state) || UnitGraph.hasImplicitExit(definition.scope(), state, defaultLostRoute)) {
                exits.add(state.id());
            }
        }
        var leaving = graph.backwardClosure(exits);
        definition.states().values().stream().filter(state -> !leaving.contains(state.id()))
                .forEach(state -> violations.add(Violation.builder()
                        .rule(VerificationRule.EXIT_PATH)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' has no path to a terminal state".formatted(state.id()))
                        .build()));
    }

    /**
     * Rule 3 over a resident machine unit: it declares no terminal and returns from every state to its resting state
     * {@value #MACHINE_RESTING_STATE}, which the unit must declare (Workflow DSL, Machine Scope, item 7).
     */
    private static void checkMachineExitPaths(WorkflowDefinition definition, UnitGraph graph,
            List<Violation> violations) {
        if (!definition.states().containsKey(MACHINE_RESTING_STATE)) {
            violations.add(Violation.builder()
                    .rule(VerificationRule.EXIT_PATH)
                    .stateId(unitStateId(definition))
                    .location(definition.location())
                    .message("the resident machine unit declares no resting state '%s'"
                            .formatted(MACHINE_RESTING_STATE))
                    .build());
            return;
        }
        var returning = graph.backwardClosure(Set.of(MACHINE_RESTING_STATE));
        definition.states().values().stream()
                .filter(state -> !isTerminal(state) && !returning.contains(state.id()))
                .forEach(state -> violations.add(Violation.builder()
                        .rule(VerificationRule.EXIT_PATH)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' has no path back to the resting state '%s'"
                                .formatted(state.id(), MACHINE_RESTING_STATE))
                        .build()));
    }

    private void checkReleasedStates(WorkflowDefinition definition, List<Violation> violations) {
        for (var released : releasedStates) {
            if (definition.states().containsKey(released)) {
                continue;
            }
            var migrations = definition.migrations().stream()
                    .filter(migration -> migration.oldStateId().equals(released)).toList();
            if (migrations.stream().anyMatch(migration -> definition.states().containsKey(migration.newStateId()))) {
                continue;
            }
            var location = migrations.stream().findFirst().map(StateMigration::location)
                    .orElse(definition.location());
            var detail = migrations.isEmpty() ? "no migrate declaration names it"
                    : "its migrate declaration targets '%s', which is not a state"
                    .formatted(migrations.getFirst().newStateId());
            violations.add(Violation.builder()
                    .rule(VerificationRule.RELEASED_STATE)
                    .stateId(released)
                    .location(location)
                    .message("the released state '%s' is not a state of the unit and %s".formatted(released, detail))
                    .build());
        }
    }

    private static boolean isTerminal(StateNode state) {
        return state.behavior() instanceof StateBehavior.TerminalState;
    }

    private static String primitiveOf(LinkSpec link) {
        return switch (link.action()) {
            case LinkAction.ExecutePrimitive execute -> execute.primitiveId();
        };
    }

    /**
     * Orders the violations by the declaration order of their state, released names after every state, and within a
     * state by rule; the sort is stable, so violations of one state and rule keep the order they were found in.
     */
    private static List<Violation> ordered(WorkflowDefinition definition, List<Violation> violations) {
        Map<String, Integer> declarationIndex = new HashMap<>();
        for (var stateId : definition.states().keySet()) {
            declarationIndex.put(stateId, declarationIndex.size());
        }
        var afterEveryState = declarationIndex.size();
        var sorted = new ArrayList<>(violations);
        sorted.sort(Comparator
                .comparingInt((Violation violation) -> Optional.ofNullable(declarationIndex.get(violation.stateId()))
                        .orElse(afterEveryState))
                .thenComparing(Violation::rule));
        return sorted;
    }
}
