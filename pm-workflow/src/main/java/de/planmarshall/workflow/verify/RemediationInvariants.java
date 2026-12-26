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

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.InputDecl;
import de.planmarshall.workflow.ast.InputType;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.engine.RemediationAction;
import de.planmarshall.workflow.engine.RemediationOutcome;
import de.planmarshall.workflow.verify.CompiledInvariants.Check;
import de.planmarshall.workflow.verify.CompiledInvariants.Context;

/**
 * The invariants of the remediation units and their call sites, {@code INV-REM-1} to {@code INV-REM-7} (PM-IMPL-5,
 * PM-WF-16). The states of a remediation unit are named {@code remediation-<class>.<state>}; the checks find them by
 * their last segment ({@code gather}, {@code budget-check}, {@code decide}, ...).
 * <ul>
 * <li>{@link InvariantId#INV_REM_1}: the unit declares {@code retry_budget} and {@code fix_budget} as
 * {@code int[0..5]} and {@code actions} as a {@code list<enum[...]>} of the closed action set's bindable actions, and
 * no other input; its terminals are the class-admitted subset of {@code resolved} ({@code success}), {@code waived}
 * ({@code success}, only for a class with a {@code met}-waivable gate), {@code exhausted} ({@code failure}) and
 * {@code fix_requested} ({@code unsettled}), each reachable; {@code request_waiver} is admitted only for a class with
 * a waivable gate.</li>
 * <li>{@link InvariantId#INV_REM_2}: {@code budget-check} is the only state that enters {@code decide};
 * {@code choose} and {@code apply-fix} route {@code lost} and {@code infeasible} to {@code conservative}, which is an
 * {@code auto} state entering only {@code rerun} or the {@code exhausted} terminal; {@code screen} routes {@code lost}
 * to one of its continuations; {@code triage} routes {@code lost} and {@code infeasible} to {@code budget-check}. The
 * offered remedies and the budgets left are computed by {@code remediation.offer-actions} at runtime.</li>
 * <li>{@link InvariantId#INV_REM_3}: the {@code waived} terminal is entered only on {@code all_waived} of
 * {@code gather} or on {@code waived} of {@code waiver-wait}; {@code waiver-wait} is a {@code composite_job}, the only
 * state whose primitive awaits {@code OPERATOR_WAIVER}, is entered only on {@code request_waiver} of {@code choose},
 * and routes {@code declined} and {@code cancelled} to the {@code exhausted} terminal.</li>
 * <li>{@link InvariantId#INV_REM_4}: a call of {@code git.commit_and_push} in the unit routes {@code stepped_out} and a
 * {@code done} without a commit ({@code guard not result.commit}, or an unguarded {@code done}) to
 * {@code budget-check}. The charging in the transaction of the fix task's submit is the primitive's.</li>
 * <li>{@link InvariantId#INV_REM_5}: every call of a remediation unit in the plan unit routes {@code stepped_out} to the
 * phase's fallback ({@code plan.return} in Phases 1-4, {@code finalize.hand-back} afterwards) and {@code exhausted} to
 * it as well, or, from Phase 5 outside the {@code land} lane and from Phase 6 before the merge, to a call of the
 * re-planning unit {@code replan}; routes {@code waived} and
 * {@code fix_requested} as the default unit does at the same call; and binds {@code retry_budget} and
 * {@code fix_budget} at most 5.</li>
 * <li>{@link InvariantId#INV_REM_6}, tree part: no unit but a remediation unit runs a primitive of the
 * {@code remediation.} namespace, and a remediation unit runs none that its default unit does not run. The rest is the
 * named hook of the invariant.</li>
 * <li>{@link InvariantId#INV_REM_7}: every unit declares {@code gather} (a
 * {@code composite_job}, or an {@code auto} state that no cycle returns to), {@code budget-check}, {@code decide}
 * ({@code auto remediation.offer-actions}, routing {@code choice} to {@code choose}), {@code choose} (a
 * {@code job llm remediation-decision} state) and {@code conservative}, plus {@code rerun} where its actions include
 * {@code retry}, {@code fix-requested} where they include {@code loop_back}, {@code apply-fix} where the default unit
 * has it, and {@code waiver-wait} for a class with a waivable gate; only {@code decide}, {@code choose} and (for
 * {@code rerun}) {@code conservative} enter a remedy state.</li>
 * </ul>
 *
 * @since 0.1
 */
@UtilityClass
final class RemediationInvariants {

    /** The remediation units of the classes with a {@code met}-waivable gate. */
    static final Set<String> WAIVABLE_UNITS = Set.of("remediation.ci-failure", "remediation.review-findings",
            "remediation.analysis", "remediation.qgate-findings");

    /** The input of the retry budget. */
    static final String RETRY_BUDGET = "retry_budget";

    /** The input of the fix budget. */
    static final String FIX_BUDGET = "fix_budget";

    /** The input of the bound actions. */
    static final String ACTIONS = "actions";

    /** The hard cap of the retry and the fix budget. */
    static final int BUDGET_CAP = 5;

    /**
     * The bounded inputs of the remediation schema with their hard caps: the two budgets {@code INV-REM-1} requires as
     * required, call-bound values. The one definition of them, which
     * {@link CompiledInvariants#remediationBudgetParameters()} publishes. The remediation template has no input
     * {@code waiver_wait_seconds}: the operator wait has no time limit and no input of its own (INV-REM-3).
     */
    static final Map<String, Integer> BUDGET_CAPS = Map.of(RETRY_BUDGET, BUDGET_CAP, FIX_BUDGET, BUDGET_CAP);

    /** The actions a unit's {@code actions} input may bind. */
    static final Set<String> BINDABLE_ACTIONS = RemediationAction.BINDABLE;

    /** The primitive of {@code decide}. */
    static final String OFFER_ACTIONS = "remediation.offer-actions";

    /** The entity kind of the decision task of {@code choose}. */
    static final String DECISION_KIND = "remediation-decision";

    /** The re-planning unit a ceiling hands over to. */
    static final String REPLAN_UNIT = "replan";

    private static final String GATHER = "gather";
    private static final String SCREEN = "screen";
    private static final String TRIAGE = "triage";
    private static final String BUDGET_CHECK = "budget-check";
    private static final String DECIDE = "decide";
    private static final String CHOOSE = "choose";
    private static final String CONSERVATIVE = "conservative";
    private static final String RERUN = "rerun";
    private static final String APPLY_FIX = "apply-fix";
    private static final String FIX_REQUESTED = "fix-requested";
    private static final String WAIVER_WAIT_STATE = "waiver-wait";

    private static final String INFEASIBLE = "infeasible";
    private static final String EXHAUSTED = "exhausted";
    private static final String FIX_REQUESTED_OUTCOME = "fix_requested";

    /** The outcome of the terminal a phase sub-workflow leaves on when the plan unit routes it to the fallback. */
    private static final String RETURNED_OUTCOME = "returned";

    /** The outcome of the terminal a phase sub-workflow leaves on when the plan unit hands the plan back. */
    private static final String HAND_BACK_OUTCOME = "handed_back";

    private static final InputType BUDGET_TYPE = new InputType.IntRange(0, BUDGET_CAP);

    private static final Map<String, OutcomeClass> TERMINALS = Map.of("resolved", OutcomeClass.SUCCESS,
            GeneralInvariants.WAIVED, OutcomeClass.SUCCESS, EXHAUSTED, OutcomeClass.FAILURE, FIX_REQUESTED_OUTCOME,
            OutcomeClass.UNSETTLED);

    static Map<InvariantId, Check> checks() {
        return Map.of(
                InvariantId.INV_REM_1, RemediationInvariants::contract,
                InvariantId.INV_REM_2, RemediationInvariants::noDeadEnd,
                InvariantId.INV_REM_3, RemediationInvariants::waivedPath,
                InvariantId.INV_REM_4, RemediationInvariants::nestedCommits,
                InvariantId.INV_REM_5, RemediationInvariants::callers,
                InvariantId.INV_REM_6, RemediationInvariants::accounting,
                InvariantId.INV_REM_7, RemediationInvariants::fullTemplate);
    }

    // ----- INV-REM-1

    private static void contract(Context context) {
        var unit = context.unit();
        var expected = expectedParams();
        for (var input : unit.frontmatter().inputs()) {
            checkParam(context, expected, input);
        }
        reportMissingParams(context, expected.keySet());
        var reachable = context.reachable();
        for (var state : context.states()) {
            if (Context.isTerminal(state)) {
                checkTerminal(context, state, reachable);
            }
        }
    }

    /**
     * @return the inputs of the contract but {@code actions}, by name, with their declared types
     */
    private static Map<String, InputType> expectedParams() {
        var expected = new LinkedHashMap<String, InputType>();
        expected.put(RETRY_BUDGET, BUDGET_TYPE);
        expected.put(FIX_BUDGET, BUDGET_TYPE);
        return expected;
    }

    /**
     * Checks one declared input against the contract: {@code actions} against the action set, every other one
     * against its expected type.
     */
    private static void checkParam(Context context, Map<String, InputType> expected, InputDecl param) {
        var id = InvariantId.INV_REM_1;
        var unitId = context.unit().id();
        if (ACTIONS.equals(param.name())) {
            checkActions(context, param.type(), param.location());
            return;
        }
        var type = expected.get(param.name());
        if (type == null) {
            context.report(id, unitId, param.location(), "the unit '%s' declares the input '%s', which is not part of"
                    .formatted(unitId, param.name()) + " the contract");
        } else if (!type.equals(param.type())) {
            context.report(id, unitId, param.location(), "the unit '%s' declares the input '%s' as %s, not %s"
                    .formatted(unitId, param.name(), param.type().sourceText(), describe(type)));
        } else if ((RETRY_BUDGET.equals(param.name()) || FIX_BUDGET.equals(param.name()))
                && (!param.required() || param.defaultValue() != null)) {
            context.report(id, unitId, param.location(),
                    "the input '%s' of unit '%s' must be a required, call-bound budget: INV-REM-1 requires only"
                            .formatted(param.name(), unitId)
                            + " retry_budget and fix_budget, the remediation template having no other budget input");
        }
    }

    /**
     * Reports every input of the contract the unit does not declare, {@code actions} last.
     */
    private static void reportMissingParams(Context context, Set<String> expectedNames) {
        var id = InvariantId.INV_REM_1;
        var unit = context.unit();
        var declared = new LinkedHashSet<String>();
        unit.frontmatter().inputs().forEach(input -> declared.add(input.name()));
        expectedNames.stream().filter(name -> !declared.contains(name)).forEach(name -> context.reportUnit(id,
                "the unit does not declare the input '%s'".formatted(name)));
        if (!declared.contains(ACTIONS)) {
            context.reportUnit(id, "the unit does not declare the input '%s'".formatted(ACTIONS));
        }
    }

    /**
     * Checks one terminal: its outcome is one of the contract's with its class, {@code waived} only for a class with
     * a waivable gate, and it is reachable.
     */
    private static void checkTerminal(Context context, StateNode state, Set<String> reachable) {
        var id = InvariantId.INV_REM_1;
        var unitId = context.unit().id();
        var outcome = state.terminalOutcome();
        var expectedClass = outcome != null ? TERMINALS.get(outcome.id()) : null;
        var admitted = outcome == null || isAdmittedOutcome(unitId, outcome.id());
        if (outcome == null || expectedClass == null || expectedClass != outcome.outcomeClass()) {
            context.reportState(id, state, "the terminal '%s' of '%s' is none of resolved, waived, exhausted and"
                    .formatted(state.id(), unitId) + " fix_requested with its class");
        } else if (!admitted) {
            context.reportState(id, state, "the unit '%s' does not admit the outcome '%s'"
                    .formatted(unitId, outcome.id()));
        } else if (GeneralInvariants.WAIVED.equals(outcome.id()) && !WAIVABLE_UNITS.contains(unitId)) {
            context.reportState(id, state, "the class of '%s' has no waivable gate, so it ends nothing waived"
                    .formatted(unitId));
        }
        if (!reachable.contains(context.keyOf(state))) {
            context.reportState(id, state, "the terminal '%s' is not reachable".formatted(state.id()));
        }
    }

    /** Whether the unit's class admits the outcome, or the outcome is not a domain outcome at all. */
    private static boolean isAdmittedOutcome(String unitId, String outcomeId) {
        return RemediationOutcome.fromWireName(outcomeId)
                .flatMap(value -> RemediationOutcome.admittedBy(unitId)
                        .map(values -> values.contains(value)))
                .orElse(true);
    }

    private static void checkActions(Context context, InputType type, SourceLocation location) {
        var id = InvariantId.INV_REM_1;
        var actions = actionsOf(type);
        if (actions.isEmpty() || !BINDABLE_ACTIONS.containsAll(actions.get())) {
            context.report(id, context.unit().id(), location,
                    "the unit '%s' declares the input '%s' as %s, whose actions it does not admit; the bindable"
                            .formatted(context.unit().id(), ACTIONS, Context.sorted(actions.orElse(Set.of())))
                            + " actions are " + Context.sorted(BINDABLE_ACTIONS));
            return;
        }
        var unitId = context.unit().id();
        var admitted = RemediationAction.admittedBy(unitId).map(values -> values.stream()
                .map(RemediationAction::wireName).filter(BINDABLE_ACTIONS::contains).collect(Collectors.toSet()));
        if (admitted.isPresent() && !admitted.get().containsAll(actions.get())) {
            context.report(id, unitId, location, "the unit '%s' declares the actions %s, but its class admits only %s"
                    .formatted(unitId, Context.sorted(actions.get()), Context.sorted(admitted.get())));
        }
        var referenceActions = actionsOf(context.reference());
        if (referenceActions.isPresent() && !referenceActions.get().equals(actions.get())) {
            context.report(id, context.unit().id(), location, "the actions %s differ from the default unit's %s"
                    .formatted(Context.sorted(actions.get()), Context.sorted(referenceActions.get())));
        }
    }

    private static Optional<Set<String>> actionsOf(InputType type) {
        if (type instanceof InputType.EnumList(var values)) {
            return Optional.of(Set.copyOf(values));
        }
        return Optional.empty();
    }

    /**
     * @param definition a remediation unit
     * @return the values of its {@code actions} input; empty when it declares none
     */
    static Optional<Set<String>> actionsOf(WorkflowDefinition definition) {
        return definition.frontmatter().inputs().stream().filter(input -> ACTIONS.equals(input.name())).findFirst()
                .flatMap(input -> actionsOf(input.type()));
    }

    private static String describe(InputType type) {
        return type.sourceText();
    }

    // ----- INV-REM-2

    private static void noDeadEnd(Context context) {
        var id = InvariantId.INV_REM_2;
        context.stateWithSuffix(DECIDE).ifPresent(decide -> context.graph().predecessors(context.keyOf(decide)).stream()
                .map(key -> context.stateByKey(key).map(StateNode::id).orElse(key))
                .filter(source -> !hasSuffix(source, BUDGET_CHECK))
                .forEach(source -> context.reportState(id, decide, "'%s' is entered from '%s', not only from '%s'"
                        .formatted(decide.id(), source, BUDGET_CHECK))));
        for (var suffix : List.of(CHOOSE, APPLY_FIX)) {
            context.stateWithSuffix(suffix).ifPresent(state -> requireRoutes(context, id, state,
                    List.of(CompiledInvariants.LOST, INFEASIBLE), CONSERVATIVE));
        }
        context.stateWithSuffix(TRIAGE).ifPresent(state -> requireRoutes(context, id, state,
                List.of(CompiledInvariants.LOST, INFEASIBLE), BUDGET_CHECK));
        context.stateWithSuffix(CONSERVATIVE).ifPresent(conservative -> {
            if (!(conservative.behavior() instanceof StateBehavior.AutoStep)) {
                context.reportState(id, conservative, "'%s' is not an auto state".formatted(conservative.id()));
            }
            for (var transition : Context.transitions(conservative)) {
                var target = context.state(transition.targetStateId());
                var admitted = hasSuffix(transition.targetStateId(), RERUN) || target
                        .filter(state -> Context.reports(state, EXHAUSTED)).isPresent();
                if (!admitted) {
                    context.reportTransition(id, conservative, transition, "'%s' routes '%s' to '%s', neither the"
                            .formatted(conservative.id(), transition.outcomeName(), transition.targetStateId())
                            + " single retry nor the exhausted terminal");
                }
            }
        });
        context.stateWithSuffix(SCREEN).ifPresent(screen -> {
            var lost = Context.transitionsOn(screen, CompiledInvariants.LOST);
            var continuations = Context.transitions(screen).stream()
                    .filter(transition -> !CompiledInvariants.LOST.equals(transition.outcomeName()))
                    .map(OutcomeTransition::targetStateId).toList();
            if (lost.isEmpty()) {
                context.reportState(id, screen, "'%s' routes no 'lost'".formatted(screen.id()));
            }
            lost.stream().filter(transition -> !continuations.contains(transition.targetStateId()))
                    .forEach(transition -> context.reportTransition(id, screen, transition,
                            "'%s' routes 'lost' to '%s', not to its continuation".formatted(screen.id(),
                                    transition.targetStateId())));
        });
    }

    private static void requireRoutes(Context context, InvariantId id, StateNode state, List<String> outcomes,
            String targetSuffix) {
        if (Context.transitionsOn(state, CompiledInvariants.LOST).isEmpty()) {
            context.reportState(id, state, "'%s' routes no 'lost'".formatted(state.id()));
        }
        for (var outcome : outcomes) {
            Context.transitionsOn(state, outcome).stream()
                    .filter(transition -> !hasSuffix(transition.targetStateId(), targetSuffix))
                    .forEach(transition -> context.reportTransition(id, state, transition,
                            "'%s' routes '%s' to '%s', not to '%s'".formatted(state.id(), outcome,
                                    transition.targetStateId(), targetSuffix)));
        }
    }

    // ----- INV-REM-3

    private static void waivedPath(Context context) {
        for (var edge : context.allEdges()) {
            checkWaivedEntry(context, edge.source(), edge.transition());
            checkWaiverWaitEntry(context, edge.source(), edge.transition());
            checkOfferedAction(context, edge.source(), edge.transition());
        }
        for (var state : context.states()) {
            checkWaiverWait(context, state);
        }
    }

    /**
     * A decision offers {@code request_waiver} only for a class with a waivable gate; an action outside the closed
     * action set is refused with the unit named.
     */
    private static final Set<String> DECISION_OUTCOMES = Set.of("retry", "fix", ExecuteInvariants.LOOP_BACK,
            RemediationAction.REQUEST_WAIVER.wireName(), "choice", "none", INFEASIBLE, CompiledInvariants.LOST);

    private static void checkOfferedAction(Context context, StateNode source, OutcomeTransition transition) {
        var unitId = context.unit().id();
        var outcome = transition.outcomeName();
        if (!hasSuffix(source.id(), CHOOSE) && !hasSuffix(source.id(), DECIDE)) {
            return;
        }
        if (!DECISION_OUTCOMES.contains(outcome)) {
            context.reportTransition(InvariantId.INV_REM_1, source, transition,
                    "the unit '%s' routes the action outcome '%s' outside the closed action set"
                            .formatted(unitId, outcome));
        } else if (RemediationAction.REQUEST_WAIVER.wireName().equals(outcome)
                && !WAIVABLE_UNITS.contains(unitId)) {
            context.reportTransition(InvariantId.INV_REM_1, source, transition,
                    "the unit '%s' offers '%s', which its class does not admit"
                            .formatted(unitId, RemediationAction.REQUEST_WAIVER.wireName()));
        }
    }

    /**
     * A transition enters the {@code waived} terminal only on {@code all_waived} of {@code gather} or on
     * {@code waived} of {@code waiver-wait}.
     */
    private static void checkWaivedEntry(Context context, StateNode source, OutcomeTransition transition) {
        var entersWaived = context.state(transition.targetStateId())
                .filter(state -> Context.reports(state, GeneralInvariants.WAIVED)).isPresent();
        var admitted = hasSuffix(source.id(), GATHER) && GeneralInvariants.ALL_WAIVED.equals(transition.outcomeName())
                || hasSuffix(source.id(), WAIVER_WAIT_STATE)
                && GeneralInvariants.WAIVED.equals(transition.outcomeName());
        if (entersWaived && !admitted) {
            context.reportTransition(InvariantId.INV_REM_3, source, transition,
                    "'%s' enters the waived terminal on '%s'".formatted(source.id(), transition.outcomeName()));
        }
    }

    /**
     * A transition enters {@code waiver-wait} only on {@code request_waiver} of the decision task {@code choose}.
     */
    private static void checkWaiverWaitEntry(Context context, StateNode source, OutcomeTransition transition) {
        var entersWait = hasSuffix(transition.targetStateId(), WAIVER_WAIT_STATE);
        var admittedEntry = hasSuffix(source.id(), CHOOSE) && "request_waiver".equals(transition.outcomeName());
        if (entersWait && !admittedEntry) {
            context.reportTransition(InvariantId.INV_REM_3, source, transition,
                    "the unit '%s' enters the waiver wait '%s' from '%s' on '%s', not from the decision task on"
                            .formatted(context.unit().id(), transition.targetStateId(), source.id(),
                                    transition.outcomeName())
                            + " 'request_waiver'");
        }
    }

    /**
     * Only {@code waiver-wait} awaits an operator waiver, and it is a {@code composite_job}.
     */
    private static void checkWaiverWait(Context context, StateNode state) {
        var id = InvariantId.INV_REM_3;
        var awaitsWaiver = context.primitive(state)
                .filter(primitive -> primitive.awaitedEvent() == AwaitedEvent.OPERATOR_WAIVER).isPresent();
        var isWait = hasSuffix(state.id(), WAIVER_WAIT_STATE);
        if (awaitsWaiver && !isWait) {
            context.reportState(id, state, "'%s' awaits an operator waiver but is not the waiver wait"
                    .formatted(state.id()));
        }
        if (isWait && !(state.behavior() instanceof StateBehavior.JobStep job && job.composite())) {
            context.reportState(id, state, "the waiver wait '%s' is not a composite_job".formatted(state.id()));
        }
        if (isWait) {
            checkWaiverWaitRoutes(context, id, state);
        }
    }

    private static void checkWaiverWaitRoutes(Context context, InvariantId id, StateNode state) {
        var routed = new LinkedHashSet<String>();
        for (var transition : Context.transitions(state)) {
            if (!"declined".equals(transition.outcomeName()) && !"cancelled".equals(transition.outcomeName())) {
                continue;
            }
            routed.add(transition.outcomeName());
            var exhausted = context.state(transition.targetStateId())
                    .filter(Context::isTerminal)
                    .filter(target -> Context.reports(target, EXHAUSTED))
                    .isPresent();
            if (!exhausted) {
                context.reportTransition(id, state, transition,
                        "the waiver wait '%s' of '%s' routes '%s' to '%s', not to the exhausted terminal"
                                .formatted(state.id(), context.unit().id(), transition.outcomeName(),
                                        transition.targetStateId()));
            }
        }
        for (var required : List.of("declined", "cancelled")) {
            if (!routed.contains(required)) {
                context.reportState(id, state,
                        "the waiver wait '%s' of '%s' has no '%s' route to the exhausted terminal"
                                .formatted(state.id(), context.unit().id(), required));
            }
        }
    }

    // ----- INV-REM-4

    private static void nestedCommits(Context context) {
        var id = InvariantId.INV_REM_4;
        for (var state : context.states()) {
            if (Context.callee(state).filter(CompiledInvariants.GIT_UNIT::equals).isEmpty()) {
                continue;
            }
            for (var transition : Context.transitions(state)) {
                var commitLess = CompiledInvariants.STEPPED_OUT.equals(transition.outcomeName())
                        || SubWorkflowInvariants.DONE.equals(transition.outcomeName())
                        && isUnguardedOrNegated(transition);
                if (commitLess && !hasSuffix(transition.targetStateId(), BUDGET_CHECK)) {
                    context.reportTransition(id, state, transition,
                            "the nested commit '%s' routes '%s' without a commit to '%s', not to '%s'".formatted(
                                    state.id(), transition.outcomeName(), transition.targetStateId(), BUDGET_CHECK));
                }
            }
        }
    }

    /** Whether the transition carries no result guard, or a negated one. */
    private static boolean isUnguardedOrNegated(OutcomeTransition transition) {
        var guard = transition.resultGuard();
        return guard == null || guard.negated();
    }

    // ----- INV-REM-5

    private static void callers(Context context) {
        var afterMerge = afterMerge(context);
        for (var state : context.states()) {
            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call
                    && call.subWorkflowId().startsWith(CompiledInvariants.REMEDIATION_PREFIX)) {
                checkRemediationCall(context, state, call, afterMerge);
            }
        }
    }

    /**
     * Checks one call of a remediation unit: the routing of each of its outcomes and the bound budgets.
     */
    private static void checkRemediationCall(Context context, StateNode state, StateBehavior.SubWorkflowCall call,
            Set<String> afterMerge) {
        var early = context.phaseOf(state).filter(CompiledInvariants.PHASES_BEFORE_EXECUTE::contains).isPresent();
        var fallback = early ? CompiledInvariants.PLAN_RETURN : CompiledInvariants.HAND_BACK;
        var replanAdmitted = replanAdmitted(context, state, afterMerge);
        for (var transition : Context.transitions(state)) {
            checkCallerRoute(context, state, transition, fallback, replanAdmitted);
        }
        checkBudgetBindings(context, InvariantId.INV_REM_5, state, call);
    }

    /**
     * @return {@code true} when the call may route {@code exhausted} to the re-planning unit: from Phase 5 outside
     *         the {@code land} lane and from Phase 6 before the merge
     */
    private static boolean replanAdmitted(Context context, StateNode state, Set<String> afterMerge) {
        return context.inPhase(state, CompiledInvariants.PHASE_EXECUTE) && !state.id().startsWith("land.")
                || context.inPhase(state, CompiledInvariants.PHASE_FINALIZE)
                && !afterMerge.contains(context.keyOf(state));
    }

    /**
     * Checks the route of one outcome of a remediation call; {@code resolved} continues the caller's flow.
     */
    private static void checkCallerRoute(Context context, StateNode state, OutcomeTransition transition,
            String fallback, boolean replanAdmitted) {
        switch (transition.outcomeName()) {
            case CompiledInvariants.STEPPED_OUT -> requireFallback(context, state, transition, fallback);
            case EXHAUSTED -> requireFallbackOrReplan(context, state, transition, fallback, replanAdmitted);
            case GeneralInvariants.WAIVED, FIX_REQUESTED_OUTCOME -> requireReferenceRoute(context,
                    InvariantId.INV_REM_5, state, transition);
            default -> {
                // resolved continues the caller's flow
            }
        }
    }

    /**
     * {@code stepped_out} routes to the phase's fallback. The fallback of a phase that is its own unit is the exit the
     * plan unit turns into the fallback state, so a route into that exit is the fallback route too.
     */
    private static void requireFallback(Context context, StateNode state, OutcomeTransition transition,
            String fallback) {
        var target = transition.targetStateId();
        if (!fallback.equals(target) && !isFallbackExit(context, target, fallback)) {
            context.reportTransition(InvariantId.INV_REM_5, state, transition,
                    "'%s' routes 'stepped_out' to '%s', not".formatted(state.id(), target)
                            + " to the fallback '%s'".formatted(fallback));
        }
    }

    /**
     * @return {@code true} when the target is the terminal a phase sub-workflow leaves on when the plan unit turns that
     *         outcome into the given fallback state
     */
    static boolean isFallbackExit(Context context, String target, String fallback) {
        var accepted = CompiledInvariants.HAND_BACK.equals(fallback)
                ? Set.of(HAND_BACK_OUTCOME, RETURNED_OUTCOME, CompiledInvariants.STEPPED_OUT)
                : Set.of(RETURNED_OUTCOME, CompiledInvariants.STEPPED_OUT);
        var state = context.state(target).orElse(null);
        if (state == null) {
            return false;
        }
        if (Context.isTerminal(state)) {
            return reportsOneOf(state, accepted);
        }
        var key = context.keyFor(target);
        var terminals = context.graph().forwardClosure(Set.of(key)).stream()
                .map(context::stateByKey).flatMap(Optional::stream)
                .filter(Context::isTerminal).toList();
        return !terminals.isEmpty() && terminals.stream().allMatch(terminal -> reportsOneOf(terminal, accepted));
    }

    private static boolean reportsOneOf(StateNode state, Set<String> outcomes) {
        var outcome = state.terminalOutcome();
        return outcome != null && outcomes.contains(outcome.id());
    }

    /**
     * {@code exhausted} routes to the phase's fallback or, where admitted, to a call of the re-planning unit.
     */
    private static void requireFallbackOrReplan(Context context, StateNode state, OutcomeTransition transition,
            String fallback, boolean replanAdmitted) {
        var target = transition.targetStateId();
        var toReplan = replanAdmitted && context.state(target).flatMap(Context::callee)
                .filter(REPLAN_UNIT::equals).isPresent();
        if (!fallback.equals(target) && !isFallbackExit(context, target, fallback) && !toReplan) {
            context.reportTransition(InvariantId.INV_REM_5, state, transition,
                    "'%s' routes 'exhausted' to '%s', not to".formatted(state.id(), target)
                            + " the fallback '%s'%s".formatted(fallback,
                            replanAdmitted ? " or a re-planning call" : ""));
        }
    }

    private static Set<String> afterMerge(Context context) {
        var mergeTargets = context.allEdges().stream()
                .filter(edge -> FinalizeInvariants.MERGED.equals(edge.transition().outcomeName()))
                .map(CompiledInvariants.Edge::targetKey)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return context.graph().forwardClosure(mergeTargets);
    }

    private static void requireReferenceRoute(Context context, InvariantId id, StateNode state,
            OutcomeTransition transition) {
        var counterpart = context.referenceState(state.id())
                .filter(reference -> Context.callee(reference).equals(Context.callee(state)));
        if (counterpart.isEmpty()) {
            return;
        }
        var routes = Context.transitionsOn(counterpart.get(), transition.outcomeName()).stream()
                .map(RemediationInvariants::route).toList();
        if (!routes.contains(route(transition))) {
            context.reportTransition(id, state, transition, "'%s' routes '%s' as %s, the default unit as %s"
                    .formatted(state.id(), transition.outcomeName(), route(transition), routes));
        }
    }

    private static String route(OutcomeTransition transition) {
        return transition.targetStateId() + transition.completions().stream()
                .map(completion -> " completes %s as %s".formatted(completion.stepId(), completion.status()))
                .reduce("", String::concat);
    }

    private static void checkBudgetBindings(Context context, InvariantId id, StateNode state,
            StateBehavior.SubWorkflowCall call) {
        for (var entry : BUDGET_CAPS.entrySet()) {
            if (call.paramBindings().get(entry.getKey()) instanceof CallValue.IntValue(var value)
                    && (value < 0 || value > entry.getValue())) {
                context.reportState(id, state, "'%s' binds %s=%d above the hard cap %d".formatted(state.id(),
                        entry.getKey(), value, entry.getValue()));
            }
        }
    }

    // ----- INV-REM-6

    private static void accounting(Context context) {
        var id = InvariantId.INV_REM_6;
        var known = new LinkedHashSet<String>();
        context.referenceStates()
                .forEach(state -> Context.primitiveId(state).ifPresent(known::add));
        for (var state : context.states()) {
            var remediationUnit = context.ownerOf(state)
                    .filter(owner -> owner.startsWith(CompiledInvariants.REMEDIATION_PREFIX)).isPresent();
            Context.primitiveId(state).filter(primitive -> primitive.startsWith(CompiledInvariants.REMEDIATION_PREFIX))
                    .filter(primitive -> !remediationUnit || !known.contains(primitive))
                    .ifPresent(primitive -> context.reportState(id, state, remediationUnit
                            ? "'%s' runs the remediation primitive '%s', which the default unit does not run"
                            .formatted(state.id(), primitive)
                            : "'%s' runs the remediation primitive '%s' outside a remediation unit"
                            .formatted(state.id(), primitive)));
        }
    }

    // ----- INV-REM-7

    private static void fullTemplate(Context context) {
        var id = InvariantId.INV_REM_7;
        var unit = context.unit();
        var required = new LinkedHashSet<>(List.of(GATHER, BUDGET_CHECK, DECIDE, CHOOSE, CONSERVATIVE));
        var actions = actionsOf(unit).orElse(Set.of());
        if (actions.contains("retry")) {
            required.add(RERUN);
        }
        if (actions.contains(ExecuteInvariants.LOOP_BACK)) {
            required.add(FIX_REQUESTED);
        }
        if (context.referenceStateWithSuffix(APPLY_FIX).isPresent()) {
            required.add(APPLY_FIX);
        }
        if (WAIVABLE_UNITS.contains(unit.id())) {
            required.add(WAIVER_WAIT_STATE);
        }
        required.stream().filter(suffix -> context.stateWithSuffix(suffix).isEmpty())
                .forEach(suffix -> context.reportUnit(id, "the template state '%s' is missing".formatted(suffix)));
        context.stateWithSuffix(GATHER).ifPresent(gather -> checkGather(context, id, gather));
        context.stateWithSuffix(DECIDE).ifPresent(decide -> {
            if (!(decide.behavior() instanceof StateBehavior.AutoStep auto && OFFER_ACTIONS.equals(auto.primitiveId()))) {
                context.reportState(id, decide, "'%s' is not 'auto %s'".formatted(decide.id(), OFFER_ACTIONS));
            }
            var choiceToChoose = Context.transitionsOn(decide, "choice").stream()
                    .anyMatch(transition -> hasSuffix(transition.targetStateId(), CHOOSE));
            if (!choiceToChoose) {
                context.reportState(id, decide, "'%s' does not route 'choice' to '%s'".formatted(decide.id(), CHOOSE));
            }
        });
        context.stateWithSuffix(CHOOSE).ifPresent(choose -> {
            if (!(choose.behavior() instanceof StateBehavior.ModelJob job && DECISION_KIND.equals(job.entityKind()))) {
                context.reportState(id, choose, "'%s' is not a 'job llm %s' state".formatted(choose.id(), DECISION_KIND));
            }
        });
        requireEntries(context, id, RERUN, Set.of(DECIDE, CHOOSE, CONSERVATIVE));
        requireEntries(context, id, APPLY_FIX, Set.of(DECIDE, CHOOSE));
        requireEntries(context, id, FIX_REQUESTED, Set.of(DECIDE, CHOOSE));
    }

    private static void checkGather(Context context, InvariantId id, StateNode gather) {
        switch (gather.behavior()) {
            case StateBehavior.JobStep job when job.composite() -> {
                // the evidence job
            }
            case StateBehavior.AutoStep _ -> {
                var onCycle = context.graph().forwardClosure(context.graph().successors(context.keyOf(gather)))
                        .contains(context.keyOf(gather));
                if (onCycle) {
                    context.reportState(id, gather, "the auto state '%s' lies on a cycle of the unit".formatted(
                            gather.id()));
                }
            }
            default -> context.reportState(id, gather, "'%s' is neither a composite_job nor an auto state"
                    .formatted(gather.id()));
        }
    }

    private static void requireEntries(Context context, InvariantId id, String remedy, Set<String> admitted) {
        for (var state : Context.statesWithSuffix(context.unit(), remedy)) {
            context.graph().predecessors(context.keyOf(state)).stream()
                    .map(key -> context.stateByKey(key).map(StateNode::id).orElse(key))
                    .filter(source -> admitted.stream().noneMatch(suffix -> hasSuffix(source, suffix)))
                    .forEach(source -> context.reportState(id, state, "the remedy state '%s' is entered from '%s',"
                            .formatted(state.id(), source) + " past '%s'".formatted(DECIDE)));
        }
    }

    private static boolean hasSuffix(String stateId, String suffix) {
        return stateId.endsWith("." + suffix);
    }
}
