/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.InstanceHeader;
import de.planmarshall.workflow.ast.InstanceInputs;
import de.planmarshall.workflow.ast.LandingSteps;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitFrontmatter;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.finalize.FinalizePipelineValidator;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.finalize.FootprintResolver;
import de.planmarshall.workflow.finalize.PipelineViolation;
import de.planmarshall.workflow.model.CompositionRefusal;
import de.planmarshall.workflow.model.ModelIdentity;
import de.planmarshall.workflow.model.RoleComposition;
import de.planmarshall.workflow.model.RoleUse;
import de.planmarshall.workflow.model.SkillCatalogue;
import de.planmarshall.workflow.unit.UnitResolver;
import de.planmarshall.workflow.unit.VerificationContext;
import de.planmarshall.workflow.verify.CompiledInvariants;
import de.planmarshall.workflow.verify.DeclarationBounds;
import de.planmarshall.workflow.verify.WorkflowCatalog;
import de.planmarshall.workflow.verify.WorkflowValidator;

/**
 * Composes one version of a plan instance and verifies it before anyone may write it (PM-IMPL-5, PM-WF-1, PM-EXT-7,
 * PM-WF-25).
 * <p>
 * A composition binds the variant of each plan behaviour axis from the facts of the request (the plan's own value,
 * else the project's, else the machine's, else the shipped plan default, {@link PlanFacts#bound(PlanFacts.Axis)}),
 * passes the declarations of every axis variant among the request's sub-units into the facts, evaluates the
 * composition rules against them, applies their prunes and bindings, the bound variants and the waivers in force to
 * the plan template ({@link InstancePruner}: each axis call site calls its bound variant, every other variant
 * of the axis is a pruned call with the reason {@code plan_default} and the level as source fact; from every event
 * after {@code start} on, the lane is known and the states of the other lane are pruned with the reason
 * {@code other_lane}), and builds the
 * instance header: the version after the one in force, the event, every input by digest (among the sub-units those
 * a call of the version reaches and the adjudication unit, which the engine runs for the decisions of the version
 * without a call site), the lane and posture, the
 * kept step lists, every
 * pruned element with its reason and source fact, every policy call with its effective arguments and their provenance,
 * and the waived gates. The composed unit is the template's states under the id {@code plan}, with the version as its
 * revision, the header as its {@code instance} line, the template's frontmatter with the type {@code instance}, and the
 * template's start state.
 * <p>
 * The event decides whether the composition reads the realized footprint of the facts (ADR
 * {@code workflow-plan/029}): {@code realized} reads it as supplied, the operator and post-run events carry it where
 * the previous version read one, and {@code start}, {@code outline}, {@code plan} and {@code replan} mask it, so the
 * prunes that read the plan's change hold from {@code realized} on only. The header's {@code plan_facts_digest} and
 * {@code realized_footprint_digest} are computed from the facts the composition read, after the landing axis of an
 * immune event has been pinned where the pin reads a variant (so the digest covers the pinned variant, not the
 * caller's; where it reads none, as for a plan on the shipped default with no landing call, the caller's facts stand).
 * <p>
 * A caller that names what the project provides has the bound landing variant validated before anything is composed
 * ({@link LandingVariantValidation}), and a variant that does not fit the project is refused with the reason; a caller
 * with no project known composes without that check. The check runs where the composition can bind the landing
 * variant: {@code start}, {@code override} and {@code config_adopted}. It is skipped for the events that cannot
 * change it ({@code waiver}, {@code replan}, {@code plan}, {@code empty_harvest}, {@code fallback}, {@code outline} and
 * {@code realized}), so an override or an adopted configuration that binds a variant onto a protected base branch is
 * refused while a running plan's own compositions are not (ADR {@code workflow-plan/021}); every one of those seven
 * events instead pins the landing axis to the variant the previous version binds where it can read one, so a caller's
 * changed variant cannot rebind it ({@link #previousLandingVariant(PlanInstance, List)}); a plan on the shipped default
 * with no landing call has none to read and stays unpinned ({@link #mergedLandingVariant(ComposedUnit, List)}). The pin
 * sets the axis at the plan level, which is visible in the header's {@code source_fact} of a {@code plan_default} prune
 * record and in the facts digest; ADR 021 and the guide state both.
 * <p>
 * The version is kept only if it passes every check, and is otherwise refused as a {@link CompositionResult.Refused}
 * value, the version in force staying:
 * <ol>
 * <li>the position rule: the version contains, per unit, the state the plan is in and the calling state of every
 * call-stack frame, else {@code position_not_contained};</li>
 * <li>the header schema ({@link HeaderSchemaCheck}), the static verification Rules 1-12 ({@link WorkflowValidator},
 * over a catalog of the compiled units and the request's sub-units, without a released baseline; an outcome whose
 * transitions all led into a state pruned with a prune record is settled by the record, so Rule 2 counts it as
 * routed, such as the {@code light} exit of {@code init.ready} in a {@code deep} version), the finalize
 * pipeline over the default descriptors of the kept steps, and the compiled invariants ({@link CompiledInvariants},
 * against the default units; a recipe template is compared against the recipe template itself with the general and
 * applicable plan-wide checks) as a {@link CompiledInvariants.Subject#COMPOSED_INSTANCE}, whose type {@code instance}
 * INV-GEN-1 admits against its template, with the lane the version is composed for, unknown for {@code start}, so
 * INV-INIT-2 holds per lane), else {@code invariant_failed} with every violation found.</li>
 * </ol>
 * Rules 13 and 14 — the resolution of every role a model state or a consultation names in the effective role set, the
 * quorum's model identity and every skill a {@code skill} clause names in the project's catalogue — run last over the
 * composed plan unit and every unit it calls, and refuse the version with their reason where one does not resolve
 * ({@link CompositionChecks}). Every event composes
 * the same way, the operator's {@code override} of one of the plan's own values among them, so an override whose
 * version does not contain the plan's position is refused {@code position_not_contained}. The composer reads no store
 * and writes nothing; a refused input is never an exception.
 *
 * @since 0.1
 */
public final class PlanInstanceComposer {

    /** The id of every plan instance unit. */
    public static final String PLAN_UNIT = "plan";

    /** The sub-units the header binds by digest rather than as composed files of the version. */
    private static final Set<String> BOUND_SUB_UNITS = Set.of("git.commit_and_push", "replan",
            DeclarationBounds.ADJUDICATION_UNIT);

    private static final String REQUEST_ARGUMENT = "request";

    private static final String RESOLVER_ARGUMENT = "resolver";

    /** The landing variant that lands into the main checkout's files and owns its own step at order 70. */
    private static final String LANDING_FILES = "landing.files";

    private final VerificationContext context;

    private final CompiledInvariants invariants;

    private final List<FinalizeStepDescriptor> defaultRoster;

    private final CompositionRules rules;

    private final CompositionChecks checks;

    private final Clock clock;

    /**
     * @param context       the registries and compiled units the verification reads
     * @param defaultUnits  the verified default units, the reference of the compiled invariants; the plan unit among
     *                      them
     * @param defaultRoster the descriptors of the default finalize steps
     * @param rules         the composition rules
     * @param checks        the effective role set and the project's skill catalogue of Rules 13 and 14
     * @param clock         the clock of {@code composed_at}
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public PlanInstanceComposer(VerificationContext context, Collection<WorkflowDefinition> defaultUnits,
            List<FinalizeStepDescriptor> defaultRoster, CompositionRules rules, CompositionChecks checks, Clock clock) {
        this.context = Objects.requireNonNull(context, "context");
        this.defaultRoster = List.copyOf(defaultRoster);
        this.invariants = new CompiledInvariants(context.registry(), defaultUnits,
                FinalizeStepDescriptor.rosterSteps(this.defaultRoster), CompiledInvariants.Subject.COMPOSED_INSTANCE);
        this.rules = Objects.requireNonNull(rules, "rules");
        this.checks = Objects.requireNonNull(checks, "checks");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * The composition events that cannot change the landing variant: they carry no override of the {@code LANDING} axis
     * and adopt no configuration that could. Every other event runs the landing check, so an {@code override} or
     * {@code config_adopted} that binds a variant onto a protected base branch is refused.
     * <p>
     * The composer pins the landing axis of every event of this set, where it can read one, to the variant the previous
     * version binds ({@link #previousLandingVariant(PlanInstance, List)}), so a caller whose facts carry a changed
     * project- or machine-level variant cannot rebind it
     * ({@link #landingImmuneFacts(CompositionRequest, PlanFacts)}). The landing check is
     * skipped for them because the kept variant is the one the plan was admitted with, and a base branch that became
     * protected since the start would otherwise refuse the plan work it was admitted to do. The pin covers all seven
     * events: {@code outline} and {@code realized} from the operator decision of 2026-12-03, the other five from the
     * operator's answer (A) of 2026-12-04 (PLAN-V2-264, question 1). A version that binds no landing variant has none to
     * keep, and the composition uses the facts' variant unchanged; so does a version bound to the shipped default, which
     * {@link #mergedLandingVariant(ComposedUnit, List)} does not read, so its immunity does not hold until the merge has
     * a production caller and that method reads the bound variant from a recorded signal (PLAN-V2-288).
     */
    static final Set<CompositionEvent> LANDING_IMMUNE = Set.of(CompositionEvent.WAIVER,
            CompositionEvent.REPLAN, CompositionEvent.PLAN, CompositionEvent.EMPTY_HARVEST, CompositionEvent.FALLBACK,
            CompositionEvent.OUTLINE, CompositionEvent.REALIZED);

    private static @Nullable String landingViolation(PlanFacts facts, LandingVariantValidation.@Nullable Project project,
            CompositionEvent event) {
        if (project == null || LANDING_IMMUNE.contains(event)) {
            return null;
        }
        var landing = facts.bound(PlanFacts.Axis.LANDING).variant();
        var verdict = LandingVariantValidation.validate(landing, project);
        return verdict.valid() ? null
                : "landing: the variant '%s' does not fit the project: %s".formatted(landing, verdict.reason());
    }

    /**
     * Composes the version of the event {@code realized} in the transaction that enters {@code execute.verify-sweep},
     * and again when a loop-back or a re-planning added tasks and the last of them committed (Phase Workflows §
     * Footprint-Driven Scope). The realized footprint is the one the footprint resolver answered
     * ({@link FootprintResolver}): a measured footprint replaces the footprint of the request's facts, and a footprint
     * that is not measured is supplied as absent, so the version keeps the steps a prune over the plan's change would
     * remove and records no footprint digest.
     *
     * @param request   what the composition reads; its event is {@link CompositionEvent#REALIZED}
     * @param footprint the realized footprint, as the footprint resolver answered it
     * @param project   what the project provides for the landing check; {@code null} where no project is known
     * @param resolver  the resolved units of the project, the machine and the compiled defaults
     * @return the composed version, or its refusal
     * @throws NullPointerException     if the request, the footprint or the resolver is {@code null}
     * @throws IllegalArgumentException if the request's event is not {@link CompositionEvent#REALIZED}
     */
    public CompositionResult composeRealized(CompositionRequest request, FootprintResolver.Resolution footprint,
            LandingVariantValidation.@Nullable Project project, UnitResolver resolver) {
        Objects.requireNonNull(request, REQUEST_ARGUMENT);
        Objects.requireNonNull(footprint, "footprint");
        Objects.requireNonNull(resolver, RESOLVER_ARGUMENT);
        if (request.event() != CompositionEvent.REALIZED) {
            throw new IllegalArgumentException(
                    "the realized composition composes the event realized, not " + request.event().wireName());
        }
        var facts = footprint.measured()
                ? request.facts().withRealizedFootprint(footprint.realizedFiles())
                : request.facts().withoutRealizedFootprint();
        return compose(CompositionRequest.builder()
                .planId(request.planId())
                .event(request.event())
                .template(request.template())
                .templates(request.templates())
                .subUnits(request.subUnits())
                .facts(facts)
                .configHash(request.configHash())
                .providersDigest(request.providersDigest())
                .waivers(request.waivers())
                .position(request.position())
                .previous(request.previous())
                .verificationSteps(request.verificationSteps())
                .finalizeSteps(request.finalizeSteps())
                .build(), project, resolver);
    }

    /**
     * Composes and verifies the version the request asks for with the units resolved by level: every template and
     * sub-unit the resolver holds is taken at its level in force (the project copy, then the machine copy, then the
     * compiled default) with the origin of that level, a unit the resolver does not hold keeping the request's copy.
     *
     * @param request  what the composition reads
     * @param resolver the resolved units of the project, the machine and the compiled defaults
     * @return the composed version, or its refusal
     * @throws NullPointerException if an argument is {@code null}
     */
    public CompositionResult compose(CompositionRequest request, UnitResolver resolver) {
        Objects.requireNonNull(resolver, RESOLVER_ARGUMENT);
        return compose(resolvedRequest(request, resolver), (LandingVariantValidation.Project) null);
    }

    /**
     * Composes and verifies the version the request asks for with the units resolved by level and the project's
     * landing variant validation, like {@link #compose(CompositionRequest, LandingVariantValidation.Project)}.
     *
     * @param request  what the composition reads
     * @param project  what the project provides for the landing check; {@code null} where no project is known
     * @param resolver the resolved units of the project, the machine and the compiled defaults
     * @return the composed version, or its refusal
     * @throws NullPointerException if the request or resolver is {@code null}
     */
    public CompositionResult compose(CompositionRequest request, LandingVariantValidation.@Nullable Project project,
            UnitResolver resolver) {
        Objects.requireNonNull(resolver, RESOLVER_ARGUMENT);
        return compose(resolvedRequest(request, resolver), project);
    }

    private static CompositionRequest resolvedRequest(CompositionRequest request, UnitResolver resolver) {
        Objects.requireNonNull(request, REQUEST_ARGUMENT);
        var resolvedTemplate = resolver.resolve(request.template().id());
        var template = resolvedTemplate.map(UnitResolver.Resolved::unit).orElse(request.template());
        var templates = request.templates().stream().map(reference -> {
            if (resolvedTemplate.isEmpty()) {
                return reference;
            }
            if (!reference.unit().equals(request.template().id()) && !PLAN_UNIT.equals(reference.unit())) {
                return reference;
            }
            var resolved = resolvedTemplate.get().reference();
            return UnitReference.builder().unit(reference.unit()).file(resolved.file()).digest(resolved.digest())
                    .origin(resolved.origin()).build();
        }).toList();
        var subUnits = request.subUnits().stream().map(subUnit -> resolver.resolve(subUnit.definition().id())
                .<CompositionRequest.SubUnit>map(resolved -> new CompositionRequest.SubUnit(resolved.reference(),
                        resolved.unit())).orElse(subUnit)).toList();
        if (template == request.template() && templates.equals(request.templates())
                && subUnits.equals(request.subUnits())) {
            return request;
        }
        return new CompositionRequest(request.planId(), request.event(), template, templates, subUnits,
                request.facts(), request.configHash(), request.providersDigest(), request.waivers(),
                request.position(), request.previous(), request.verificationSteps(), request.finalizeSteps());
    }

    /**
     * Composes and verifies the version the request asks for, validating the bound landing variant against the project
     * where one is known (Workflow DSL § Plan Behaviour Axes, item 3); the check runs for the events that can change the
     * variant and is skipped for the ones that cannot ({@link #LANDING_IMMUNE}). At every immune event the landing axis
     * is pinned to the variant the previous version binds before anything is composed
     * ({@link #landingImmuneFacts(CompositionRequest, PlanFacts)}), so a caller's changed variant cannot rebind it.
     *
     * @param request what the composition reads
     * @param project what the project provides for the landing check; {@code null} where no project is known, which
     *                composes without the check
     * @return the composed version, or its refusal
     * @throws NullPointerException if the request is {@code null}
     */
    public CompositionResult compose(CompositionRequest request,
            LandingVariantValidation.@Nullable Project project) {
        Objects.requireNonNull(request, REQUEST_ARGUMENT);
        var read = factsRead(request);
        var facts = withVariantDeclarations(landingImmuneFacts(request, read), request.subUnits());
        var effects = withLandingStepPrune(CompositionRuleEvaluator.evaluate(rules, facts), facts, request);
        var bound = Arrays.stream(PlanFacts.Axis.values()).map(facts::bound).toList();
        var landingViolation = landingViolation(facts, project, request.event());
        if (landingViolation != null) {
            return new CompositionResult.Refused(CompositionResult.Refusal.INVARIANT_FAILED,
                    List.of(landingViolation));
        }
        PlanInstanceHeader.@Nullable Lane lanePruned = request.event() == CompositionEvent.START ? null : facts.lane();
        var pruned = InstancePruner.prune(request.template(), effects, bound, request.waivers(),
                request.verificationSteps(), request.finalizeSteps(), lanePruned);
        var version = request.nextVersion();
        var composed = composedUnits(request, pruned.states(), effects, bound, lanePruned, version);
        if (!composed.unresolved().isEmpty()) {
            return new CompositionResult.Refused(CompositionResult.Refusal.INVARIANT_FAILED,
                    composed.unresolved().stream()
                            .map("the call of '%s' names no sub-unit of the request"::formatted).toList());
        }
        var positionStates = new LinkedHashMap<String, Set<String>>();
        positionStates.put(PLAN_UNIT, pruned.states().keySet());
        positionStates.putAll(composed.positionStates());
        var missing = request.position().missingFrom(positionStates);
        if (!missing.isEmpty()) {
            return new CompositionResult.Refused(CompositionResult.Refusal.POSITION_NOT_CONTAINED, missing.stream()
                    .map(position -> "position: version %d does not contain the state '%s' of the unit '%s'"
                            .formatted(version, position.state(), position.unit()))
                    .toList());
        }
        var header = PlanInstanceHeader.builder()
                .planId(request.planId())
                .version(version)
                .event(request.event())
                .composedAt(clock.instant())
                .inputs(inputs(request, facts, composed, version))
                .lane(facts.lane())
                .posture(facts.posture())
                .steps(pruned.steps())
                .pruned(prunedElements(pruned.pruned(), composed.pruned()))
                .policyCalls(policyCalls(pruned.policyCalls(), composed.policyCalls()))
                .waivedGates(pruned.waivedGates())
                .build();
        var unit = unit(request.template(), header, pruned.states());
        var violations = verify(request, header, unit, lanePruned, pruned.settled());
        if (!violations.isEmpty()) {
            return new CompositionResult.Refused(CompositionResult.Refusal.INVARIANT_FAILED, violations);
        }
        var refusal = checkRules(unit, composed, request);
        if (refusal.isPresent()) {
            return refusal.get();
        }
        var text = WorkflowPrinter.print(unit);
        return new CompositionResult.Composed(PlanInstance.builder()
                .version(version)
                .header(header)
                .unit(unit)
                .text(text)
                .units(composed.units())
                .verified(Verified.of(version, PlanFacts.sha256(text)))
                .build());
    }

    /**
     * @param id a sub-unit id
     * @return whether the version persists the unit as a composed file of its own: every sub-workflow a kept call
     *         reaches except the units the header binds by digest ({@code git.commit_and_push}, the
     *         {@code remediation.*} units, {@code replan} and the adjudication unit the engine runs)
     */
    static boolean isComposedUnit(String id) {
        return !id.startsWith("remediation.") && !BOUND_SUB_UNITS.contains(id);
    }

    /**
     * The composed files of the version and the states the position rule reads: one file per sub-workflow a kept call
     * reaches, walked over the pruned states of the composed units themselves, so a call pruned inside a composed unit
     * reaches nothing. The units the version only binds by digest ({@code git.commit_and_push}, the
     * {@code remediation.*} units, {@code replan}, {@code adjudicate.decisions}) stay content-addressed, and their
     * states are positions.
     *
     * @return the composed units in the order of the request's sub-units, and every state of them and of the reached
     *         digest-bound units by the unit that declares it
     */
    private static Composed composedUnits(CompositionRequest request, Map<String, StateNode> keptStates,
            RuleEffects effects, List<PlanFacts.BoundVariant> boundVariants, PlanInstanceHeader.@Nullable Lane lane,
            int version) {
        var byId = new LinkedHashMap<String, CompositionRequest.SubUnit>();
        request.subUnits().forEach(subUnit -> byId.put(subUnit.definition().id(), subUnit));
        var compositions = new LinkedHashMap<String, UnitComposition>();
        var positionStates = new LinkedHashMap<String, Set<String>>();
        var bound = new LinkedHashSet<String>();
        var visited = new HashSet<String>();
        var unresolved = new LinkedHashSet<String>();
        var prunes = new ArrayList<PrunedElement>();
        var queue = new ArrayDeque<String>();
        keptStates.values().forEach(state -> callee(state).ifPresent(queue::add));
        while (!queue.isEmpty()) {
            var id = queue.poll();
            if (visited.add(id)) {
                var subUnit = byId.get(id);
                if (subUnit == null) {
                    unresolved.add(id);
                } else if (isComposedUnit(id)) {
                    var composition = composeUnit(subUnit.definition(), request, effects, boundVariants, lane,
                            version);
                    compositions.put(id, composition);
                    prunes.addAll(composition.pruned());
                    positionStates.put(id, composition.file().definition().states().keySet());
                    composition.file().definition().states().values()
                            .forEach(state -> callee(state).ifPresent(queue::add));
                } else {
                    bound.add(id);
                    positionStates.put(id, subUnit.definition().states().keySet());
                    subUnit.definition().states().values()
                            .forEach(state -> callee(state).ifPresent(queue::add));
                }
            }
        }
        var ordered = request.subUnits().stream().map(subUnit -> subUnit.definition().id())
                .filter(compositions::containsKey).distinct().map(compositions::get).toList();
        return Composed.builder()
                .units(ordered.stream().map(UnitComposition::file).toList())
                .positionStates(positionStates)
                .policyCalls(ordered.stream().flatMap(composition -> composition.policyCalls().stream()).toList())
                .subUnits(bound)
                .pruned(prunes)
                .unresolved(unresolved)
                .build();
    }

    /**
     * @param ofThePlan   the elements the composition of the plan unit left out
     * @param ofTheComposed the elements the compositions of the composed units left out
     * @return every element left out, once, the plan unit's first: an id two compositions prune is listed with the
     *         reason of the first
     */
    private static List<PrunedElement> prunedElements(List<PrunedElement> ofThePlan,
            List<PrunedElement> ofTheComposed) {
        var seen = new LinkedHashSet<String>();
        var pruned = new ArrayList<PrunedElement>();
        for (var element : ofThePlan) {
            if (seen.add(element.element().wireName() + " " + element.id())) {
                pruned.add(element);
            }
        }
        for (var element : ofTheComposed) {
            if (seen.add(element.element().wireName() + " " + element.id())) {
                pruned.add(element);
            }
        }
        return List.copyOf(pruned);
    }

    /**
     * The composed files of a version, the states its position rule reads and the digest-bound units its kept calls
     * reach.
     *
     * @param units          the composed files, in the order of the request's sub-units
     * @param positionStates every state of the composed files and of the reached digest-bound units, by the unit that
     *                       declares it
     * @param policyCalls    every policy call of the composed files, each with the unit that holds it, in the order of
     *                       the request's sub-units
     * @param subUnits       the ids of the digest-bound units the kept calls reach
     * @param pruned         every element a composed unit's composition left out
     * @param unresolved     the ids a kept call names that the request supplies no sub-unit for
     */
    @Builder
    private record Composed(List<ComposedUnit> units, Map<String, Set<String>> positionStates,
    List<PolicyCall> policyCalls, Set<String> subUnits, List<PrunedElement> pruned,
    Set<String> unresolved) {
    }

    /**
     * One composed file and the elements its composition left out.
     *
     * @param file        the composed file
     * @param pruned      the elements the composition of the unit left out
     * @param policyCalls the policy calls the unit's own pruning kept, each held in the unit
     */
    private record UnitComposition(ComposedUnit file, List<PrunedElement> pruned, List<PolicyCall> policyCalls) {
    }

    /**
     * Composes the file of one phase sub-workflow or bound axis variant: the prunes of the composition that fall inside
     * it applied, the axis call sites it holds bound, and the version repeated, the frontmatter, id, type, entries and
     * exits of its template kept and no {@code instance} line added.
     */
    private static UnitComposition composeUnit(WorkflowDefinition definition, CompositionRequest request,
            RuleEffects effects, List<PlanFacts.BoundVariant> bound, PlanInstanceHeader.@Nullable Lane lane,
            int version) {
        var pruned = InstancePruner.prune(definition, effects, bound, request.waivers(), request.verificationSteps(),
                request.finalizeSteps(), lane);
        var composed = WorkflowDefinition.builder()
                .frontmatter(definition.frontmatter())
                .id(definition.id())
                .version(version)
                .scope(definition.scope())
                .resultSchema(definition.resultSchema())
                .instance(null)
                .declarations(definition.declarations())
                .decisions(definition.decisions())
                .formatVersion(definition.formatVersion())
                .origin(definition.origin())
                .derivedFrom(definition.derivedFrom())
                .startState(definition.startState())
                .entryBindings(definition.entryBindings())
                .migrations(definition.migrations())
                .states(pruned.states())
                .location(definition.location())
                .build();
        return new UnitComposition(ComposedUnit.of(definition.id(), composed), pruned.pruned(),
                pruned.policyCalls().stream().map(call -> call.withInUnit(definition.id())).toList());
    }

    /**
     * @param ofThePlan the plan unit's policy calls, without a unit
     * @param ofTheComposed the composed files' policy calls, each with the unit that holds it
     * @return every policy call, the plan unit's first and then those of the composed units in the order they were
     *         composed
     */
    static List<PolicyCall> policyCalls(List<PolicyCall> ofThePlan, List<PolicyCall> ofTheComposed) {
        var calls = new ArrayList<>(ofThePlan);
        calls.addAll(ofTheComposed);
        return List.copyOf(calls);
    }

    /**
     * The facts the composition reads, decided by the event (ADR {@code workflow-plan/029}): the realized footprint is
     * read as supplied at {@link CompositionEvent#REALIZED}, where an unreadable footprint is supplied as absent and
     * keeps the steps; it is carried by the events of {@link CompositionRequest#CARRYING_EVENTS} where the previous
     * version read one, whose request supplies the same footprint ({@link CompositionRequest} refuses one that does
     * not), and masked where the previous version read none; and it is masked at {@link CompositionEvent#START},
     * {@link CompositionEvent#OUTLINE}, {@link CompositionEvent#PLAN} and {@link CompositionEvent#REPLAN}, whatever
     * the request supplies, so those versions evaluate no prune that reads the plan's change.
     *
     * @param request what the composition reads
     * @return the request's facts, with the realized footprint masked where the event reads none
     */
    private static PlanFacts factsRead(CompositionRequest request) {
        var facts = request.facts();
        var previous = request.previous();
        var reads = request.event() == CompositionEvent.REALIZED
                || CompositionRequest.CARRYING_EVENTS.contains(request.event()) && previous != null
                && previous.header().inputs().realizedFootprintDigest() != null;
        return reads ? facts : facts.withoutRealizedFootprint();
    }

    /**
     * The facts the immunity of the events that cannot change the landing variant binds to: at every event of
     * {@link #LANDING_IMMUNE} the landing axis is pinned to the variant the previous version binds, so a caller's
     * changed project- or machine-level variant cannot rebind it. Every other event, and a previous version without a
     * landing call site, leaves the facts unchanged (ADR {@code workflow-plan/021}).
     * <p>
     * The pin sets the axis at {@link PlanFacts.Level#PLAN}, so the digest of the facts and the source fact of a
     * {@code plan_default} prune record are those of the pinned facts, not of the facts the caller supplied; the guide,
     * the specification and ADR 021 state both side effects.
     *
     * @param request what the composition reads
     * @param facts   the facts the composition read
     * @return the facts with the landing axis pinned at an immune event, else the facts unchanged
     */
    private static PlanFacts landingImmuneFacts(CompositionRequest request, PlanFacts facts) {
        if (!LANDING_IMMUNE.contains(request.event())) {
            return facts;
        }
        var previous = request.previous();
        if (previous == null) {
            return facts;
        }
        return previousLandingVariant(previous, request.subUnits())
                .map(variant -> facts.withBoundVariant(PlanFacts.Axis.LANDING, variant))
                .orElse(facts);
    }

    /**
     * @param previous the version in force
     * @return the landing variant its plan unit or a composed file binds, or empty when the version calls no landing
     *         variant
     */
    static Optional<String> previousLandingVariant(PlanInstance previous) {
        return previousLandingVariant(previous, List.of());
    }

    /**
     * @param previous the version in force
     * @param subUnits every sub-unit the composition may reach, among them the landing variants
     * @return the landing variant its plan unit calls, a composed file calls, or the finalize phase merged without a
     *         call, or empty when the version binds none
     */
    static Optional<String> previousLandingVariant(PlanInstance previous,
            List<CompositionRequest.SubUnit> subUnits) {
        var inThePlan = landingVariantIn(previous.unit());
        if (inThePlan.isPresent()) {
            return inThePlan;
        }
        for (var composed : previous.units()) {
            var inTheFile = landingVariantIn(composed.definition());
            if (inTheFile.isPresent()) {
                return inTheFile;
            }
            var merged = mergedLandingVariant(composed, subUnits);
            if (merged.isPresent()) {
                return merged;
            }
        }
        return Optional.empty();
    }

    /**
     * The merge of {@link LandingStepComposition} carries the bound variant's step states into the finalize phase
     * without a call, so the variant is read from the steps the phase declares: a landing variant whose every step
     * state the composed phase carries is the bound one, and the merge refuses two variants that declare one state.
     * The shipped variant is not read: the specification declares its step state ({@code finalize.push-barrier}) a state
     * of the finalize phase itself, so an unmerged phase carries it and would look like a merge of it, and the pin keeps
     * the facts' variant instead. Reading the shipped variant would pin it for every unmerged plan. Only a non-shipped
     * variant's states prove a merge.
     * <p>
     * The skip is required by the specification, but the gap it leaves is not refuted: a plan bound to the shipped
     * default ({@code landing.pull-request}) whose plan unit and composed files carry no landing call is unpinned, so an
     * immune event whose facts carry another variant rebinds the landing axis mid-plan. The gap is inert only while
     * {@link LandingStepComposition#merge} has no production caller (in this module or in the assembly that owns the
     * wiring): the merge carries a non-shipped bound variant's step states into the phase and writes the axis's prunes
     * with the binding level as source fact, but it records no bound variant id and refuses the shipped variant's steps.
     * It becomes live when such a caller appears, and from then on the pin must read the variant the composition bound
     * from a signal recorded where it binds. {@code LandingStepCompositionTest} carries the tripwire of PLAN-V2-288 that
     * fails when a production class of this module appears as such a caller; the assembly that owns the wiring is
     * outside the test's reach and owes the recorded signal.
     */
    private static Optional<String> mergedLandingVariant(ComposedUnit composed,
            List<CompositionRequest.SubUnit> subUnits) {
        if (!LandingStepComposition.holdsLandingSteps(composed.definition())) {
            return Optional.empty();
        }
        var shipped = PlanFacts.Axis.LANDING.shipped();
        var present = composed.definition().states().keySet();
        for (var subUnit : subUnits) {
            var definition = subUnit.definition();
            if (PlanFacts.Axis.ofVariant(definition.id()).orElse(null) != PlanFacts.Axis.LANDING
                    || definition.id().equals(shipped)) {
                continue;
            }
            var steps = LandingStepComposition.stepStates(definition);
            if (!steps.isEmpty() && present.containsAll(steps)) {
                return Optional.of(definition.id());
            }
        }
        return Optional.empty();
    }

    private static Optional<String> landingVariantIn(WorkflowDefinition unit) {
        for (var state : unit.states().values()) {
            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call
                    && PlanFacts.Axis.LANDING.variants().contains(call.subWorkflowId())) {
                return Optional.of(call.subWorkflowId());
            }
        }
        return Optional.empty();
    }

    /**
     * @return the facts with the declarations of every axis variant among the sub-units, as its tree declares them
     */
    private static PlanFacts withVariantDeclarations(PlanFacts facts, List<CompositionRequest.SubUnit> subUnits) {
        var read = facts;
        for (var subUnit : subUnits) {
            var definition = subUnit.definition();
            if (PlanFacts.Axis.ofVariant(definition.id()).isPresent()) {
                var declared = new LinkedHashMap<String, CallValue>();
                definition.declarations().forEach((name, declaration) -> declared.put(name, declaration.value()));
                read = read.withDeclarations(definition.id(), declared);
            }
        }
        return read;
    }

    /**
     * @return the inputs of the header: the composed files of the version as its templates, the digest-bound sub-units
     *         the kept calls reach, and the adjudication unit {@value DeclarationBounds#ADJUDICATION_UNIT} whenever the
     *         request supplies it, which no call site calls because the engine runs it for the decisions of the version;
     *         the plan facts digest and the realized footprint digest are those of the facts the composition read
     */
    private CompositionInputs inputs(CompositionRequest request, PlanFacts facts, Composed composed, int version) {
        var composedIds = new LinkedHashSet<String>();
        composed.units().forEach(unit -> composedIds.add(unit.unit()));
        var templates = new ArrayList<UnitReference>();
        for (var reference : request.templates()) {
            templates.add(UnitReference.builder()
                    .unit(reference.unit())
                    .file(PlanInstanceStore.versionPath(version))
                    .digest(reference.digest())
                    .origin(reference.origin())
                    .build());
        }
        for (var unit : composed.units()) {
            var source = request.subUnits().stream()
                    .filter(subUnit -> subUnit.definition().id().equals(unit.unit())).findFirst().orElseThrow();
            templates.add(UnitReference.builder()
                    .unit(unit.unit())
                    .file(unit.file())
                    .digest(unit.digest())
                    .origin(source.reference().origin())
                    .build());
        }
        var subUnits = request.subUnits().stream().map(CompositionRequest.SubUnit::reference)
                .filter(reference -> !composedIds.contains(reference.unit()))
                .filter(reference -> composed.subUnits().contains(reference.unit())
                        || DeclarationBounds.ADJUDICATION_UNIT.equals(reference.unit()))
                .toList();
        return CompositionInputs.builder()
                .configHash(request.configHash())
                .templates(templates)
                .subUnits(subUnits)
                .compositionRulesRevision(rules.revision())
                .compositionRulesDigest(rules.digest())
                .planFactsDigest(facts.digest())
                .realizedFootprintDigest(facts.realizedFootprintDigest().orElse(null))
                .providersDigest(request.providersDigest())
                .build();
    }

    /**
     * The landing axis keeps one step at the merge-gate order (70): {@code landing.files} keeps its hand-over step
     * {@code default:land-files} and prunes {@code default:branch-cleanup}; every other landing variant keeps
     * {@code default:branch-cleanup} and prunes {@code default:land-files}. The unbound step of the roster is listed
     * with the reason {@code plan_default} and the binding level as source fact, so the kept step list of the header
     * holds one step at order 70 and the finalize pipeline validator receives only the kept steps of its default
     * roster.
     *
     * @param effects the effects of the composition rules
     * @param facts   the facts of the plan
     * @param request the request, whose finalize steps are the roster the prune resolves against
     * @return the effects with the prune of the unbound landing step appended when the roster holds both landing
     *         steps
     */
    private static RuleEffects withLandingStepPrune(RuleEffects effects, PlanFacts facts, CompositionRequest request) {
        var bound = facts.bound(PlanFacts.Axis.LANDING);
        var landingFiles = LANDING_FILES.equals(bound.variant());
        var unboundStep = landingFiles ? LandingSteps.BRANCH_CLEANUP : LandingSteps.LAND_FILES;
        var boundStep = landingFiles ? LandingSteps.LAND_FILES : LandingSteps.BRANCH_CLEANUP;
        var ids = request.finalizeSteps().stream().map(CompositionRequest.Step::id).toList();
        if (!ids.contains(unboundStep) || !ids.contains(boundStep)) {
            return effects;
        }
        var prunes = new ArrayList<>(effects.prunes());
        prunes.add(PrunedElement.builder()
                .element(PrunedElement.Kind.STEP)
                .id(unboundStep)
                .reason(PruneReason.PLAN_DEFAULT)
                .sourceFact(bound.sourceFact())
                .build());
        return new RuleEffects(prunes, effects.bindings());
    }

    private static Optional<String> callee(StateNode state) {
        return state.behavior() instanceof StateBehavior.SubWorkflowCall call ? Optional.of(call.subWorkflowId())
                : Optional.empty();
    }

    private static WorkflowDefinition unit(WorkflowDefinition template, PlanInstanceHeader header,
            Map<String, StateNode> states) {
        var inputs = header.inputs();
        var instance = InstanceHeader.builder()
                .planId(header.planId())
                .version(header.version())
                .event(header.event().wireName())
                .inputs(InstanceInputs.builder()
                        .configHash(inputs.configHash())
                        .templates(unitRefs(inputs.templates()))
                        .subUnits(unitRefs(inputs.subUnits()))
                        .compositionRules(new InstanceInputs.CompositionRules(inputs.compositionRulesRevision(),
                                inputs.compositionRulesDigest()))
                        .planFactsDigest(inputs.planFactsDigest())
                        .realizedFootprintDigest(inputs.realizedFootprintDigest())
                        .providersDigest(inputs.providersDigest())
                        .build())
                .json(HeaderJson.write(header))
                .build();
        return WorkflowDefinition.builder()
                .frontmatter(instanceFrontmatter(template.frontmatter()))
                .id(PLAN_UNIT)
                .version(header.version())
                .scope(template.scope())
                .resultSchema(template.resultSchema())
                .instance(instance)
                .declarations(template.declarations())
                .decisions(template.decisions())
                .formatVersion(template.formatVersion())
                .origin(template.origin())
                .derivedFrom(Map.<String, Integer>of())
                .startState(template.startState())
                .entryBindings(template.entryBindings())
                .migrations(template.migrations())
                .states(states)
                .location(template.location())
                .build();
    }

    /** The frontmatter of a composed version: the template's, with the type {@link UnitType#INSTANCE}. */
    private static UnitFrontmatter instanceFrontmatter(UnitFrontmatter template) {
        return UnitFrontmatter.builder()
                .name(template.name())
                .description(template.description())
                .type(UnitType.INSTANCE)
                .icon(template.icon())
                .entries(template.entries())
                .exits(template.exits())
                .readsConfig(template.readsConfig())
                .readsFact(template.readsFact())
                .inputs(template.inputs())
                .slots(template.slots())
                .modificationDate(template.modificationDate())
                .version(template.version())
                .author(template.author())
                .signature(template.signature())
                .location(template.location())
                .build();
    }

    private static List<InstanceInputs.UnitRef> unitRefs(List<UnitReference> references) {
        return references.stream().map(reference -> InstanceInputs.UnitRef.builder()
                .unit(reference.unit())
                .file(reference.file())
                .digest(reference.digest())
                .origin(UnitReference.wireName(reference.origin()))
                .build())
                .toList();
    }

    /**
     * Runs the checks beyond the tree (Workflow DSL § Static AST Verification Rules, Rules 13 and 14) over the composed
     * plan unit and every unit it calls: every role a {@code job llm} state or a {@code consult role} clause names
     * resolves in the effective role set and fits its use, every quorum declaration lists defined {@code read_only}
     * roles on pairwise different models by their model identity, and every skill a {@code skill} clause names resolves
     * in the project's skill catalogue.
     *
     * @param planUnit the composed plan unit
     * @param composed the composed files and the digest-bound units the version reaches
     * @return the refusal of the first check that fails, empty when every check passes or no check is wired
     */
    private Optional<CompositionResult.Refused> checkRules(WorkflowDefinition planUnit, Composed composed,
            CompositionRequest request) {
        var reachable = reachableUnits(planUnit, composed, request);
        try {
            if (checks.roles() != null) {
                new RoleComposition(checks.roles()).check(roleUses(reachable));
                for (var unit : reachable) {
                    ModelIdentity.check(checks.roles(), quorumsOf(unit), unit.id());
                }
            }
            if (checks.skills() != null) {
                checkSkills(reachable, checks.skills());
            }
        } catch (CompositionRefusal refusal) {
            return Optional.of(new CompositionResult.Refused(refusalOf(refusal.reason()),
                    List.of(refusal.getMessage())));
        }
        return Optional.empty();
    }

    /**
     * @return the composed plan unit, the composed files of the version and the digest-bound sub-units its kept calls
     *         reach
     */
    private static List<WorkflowDefinition> reachableUnits(WorkflowDefinition planUnit, Composed composed,
            CompositionRequest request) {
        var reachable = new ArrayList<WorkflowDefinition>();
        reachable.add(planUnit);
        composed.units().forEach(unit -> reachable.add(unit.definition()));
        request.subUnits().stream()
                .filter(subUnit -> composed.subUnits().contains(subUnit.definition().id())
                        || DeclarationBounds.ADJUDICATION_UNIT.equals(subUnit.definition().id()))
                .forEach(subUnit -> reachable.add(subUnit.definition()));
        return reachable;
    }

    /** @return every role the units name, a model state's own role and the roles it consults */
    private static List<RoleUse> roleUses(List<WorkflowDefinition> units) {
        var uses = new ArrayList<RoleUse>();
        for (var unit : units) {
            for (var state : unit.states().values()) {
                if (state.behavior() instanceof StateBehavior.ModelJob job) {
                    if (job.roleName() != null) {
                        uses.add(RoleUse.forModelJob(state.id(), job.entityKind(), job.roleName()));
                    }
                    job.consultRoles().forEach(role -> uses.add(RoleUse.forConsultation(state.id(), role)));
                }
            }
        }
        return uses;
    }

    /** @return the quorum declarations of a unit, in the order of their decision kinds */
    private static List<ModelIdentity.ListedQuorum> quorumsOf(WorkflowDefinition unit) {
        var quorums = new ArrayList<ModelIdentity.ListedQuorum>();
        unit.decisions().forEach((decisionKind, declaration) -> {
            if (declaration instanceof DecisionDeclaration.Quorum quorum) {
                quorums.add(new ModelIdentity.ListedQuorum(decisionKind, quorum.roles()));
            }
        });
        return quorums;
    }

    /**
     * @throws CompositionRefusal {@code skill_unresolved} at the first {@code skill} clause the project's catalogue
     *                             does not resolve
     */
    private static void checkSkills(List<WorkflowDefinition> units, SkillCatalogue catalogue) {
        for (var unit : units) {
            for (var state : unit.states().values()) {
                var skill = state.skillPath();
                if (skill != null && !catalogue.resolves(skill)) {
                    throw CompositionRefusal.skillUnresolved(skill, state.id());
                }
            }
        }
    }

    private static CompositionResult.Refusal refusalOf(CompositionRefusal.Reason reason) {
        return switch (reason) {
            case ROLE_UNDEFINED -> CompositionResult.Refusal.ROLE_UNDEFINED;
            case CLASS_MISMATCH -> CompositionResult.Refusal.CLASS_MISMATCH;
            case QUORUM_INVALID -> CompositionResult.Refusal.QUORUM_INVALID;
            case QUORUM_NOT_DIVERSE -> CompositionResult.Refusal.QUORUM_NOT_DIVERSE;
            case SKILL_UNRESOLVED -> CompositionResult.Refusal.SKILL_UNRESOLVED;
        };
    }

    /**
     * @return every violation of the header schema, the static rules, the finalize pipeline and the compiled
     *         invariants, each listed once
     */
    private List<String> verify(CompositionRequest request, PlanInstanceHeader header, WorkflowDefinition unit,
            PlanInstanceHeader.@Nullable Lane lane, Map<String, Set<String>> settled) {
        var found = new ArrayList<String>();
        HeaderSchemaCheck.check(header).forEach(violation -> found.add("header '%s': %s"
                .formatted(violation.pointer(), violation.reason())));
        var catalog = new ArrayList<>(context.compiledUnits());
        request.subUnits().forEach(subUnit -> catalog.add(subUnit.definition()));
        var validator = new WorkflowValidator(context.registry(), List.of(), context.entityKinds(),
                context.questionClasses(), context.schemas(), new WorkflowCatalog(catalog),
                new WorkflowValidator.Reads(context.configKeys(), context.factKinds()));
        var result = validator.verify(unit, settled);
        result.violations().forEach(violation -> found.add("Rule %d (%s) in '%s': %s".formatted(
                violation.rule().specificationRule(), violation.rule(), violation.stateId(), violation.message())));
        var keptSteps = header.steps().phase6();
        var pipeline = FinalizePipelineValidator.validate(defaultRoster.stream()
                .filter(step -> keptSteps.contains(step.name())).toList());
        pipeline.forEach(violation -> found.add("pipeline step '%s' (%s): %s".formatted(violation.stepName(),
                violation.rule(), violation.message())));
        var recipeTemplate = request.template().frontmatter().type() == UnitType.RECIPE;
        var laneName = lane == null ? null : lane.wireName();
        var pipelineFindings = PipelineViolation.findings(pipeline);
        var invariantViolations = recipeTemplate
                ? invariants.check(unit, request.template(), catalog, result, pipelineFindings, laneName)
                : invariants.check(unit, catalog, result, pipelineFindings, laneName);
        invariantViolations.stream()
                .filter(violation -> !CompiledInvariants.reReports(violation, unit, result))
                .forEach(violation -> found.add("%s in '%s': %s".formatted(violation.id().wireId(),
                        violation.stateId(), violation.message())));
        return found;
    }
}
