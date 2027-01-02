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

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.LandingSteps;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Posture;
import de.planmarshall.workflow.unit.VerificationContext;
import de.planmarshall.workflow.verify.InvariantFixtures;
import de.planmarshall.workflow.verify.QuestionClassRegistry;
import de.planmarshall.workflow.verify.SchemaRegistry;

/**
 * The inputs of the composer tests: the plan template {@code plan/plan-template-fixture.pmwf}, written for these
 * tests and never copied from a unit of the product, the sub-units it calls (the commit and the remediation unit from
 * the fixtures of the invariant tests, {@link InvariantFixtures}, and the three asking variants written here), the
 * registries of the verification, which come from the invariant fixtures as well, and a request per event over facts
 * that make no shipped rule hold.
 * <p>
 * The asking variants declare the shipped values of their schema: {@code ask.every-phase} waits after every phase but
 * the outline, {@code ask.key-points} and {@code ask.questions-only} after none ({@code wait_after = []});
 * {@code ask.questions-only} merges by itself ({@code self_merge = true}), the other two do not.
 * <p>
 * The cases of the lanes compose the merged plan unit of the invariant fixtures instead
 * ({@link #mergedComposer()}, {@link #mergedRequest}), whose phase files hold both lanes and their per-lane rework
 * routes.
 */
// Every datum in this class is a contract: the fixture identifiers, instant and DSL documents are the fixed inputs the tests assert against.
final class PlanFixtures {

    /** The classpath resource of the plan template. */
    static final String TEMPLATE_FILE = "plan/plan-template-fixture.pmwf";

    /** The classpath resource of the plan unit that reaches its phases through the router. */
    static final String ROUTED_PLAN_FILE = "unit-fixtures/routed/plan.pmwf";

    /** The position of the routed plan test at the init state the router composes after the start. */
    static final InstancePosition ROUTED_START = InstancePosition.of("phase-1-init", "p1.main");

    /** The shipped composition rules the fixture composers use. */
    private static final CompositionRules SHIPPED_RULES = ((CompositionRules.Loaded) CompositionRules.shipped())
            .rules();

    /** The classpath resource of the plan unit that models the per-lane phase calls and their rework. */
    static final String PER_LANE_FILE = "plan/per-lane-rework.pmwf";

    /** The identifiers of the phase units the per-lane plan unit calls. */
    private static final List<String> PER_LANE_PHASE_UNITS = List.of("phase-plan", "phase-execute",
            "phase-plan-light", "phase-execute-light");

    /** The call site of the asking axis in the template, which calls {@link #QUESTIONS_ONLY}. */
    static final String ASK_SITE = "phases.ask";

    /** The asking variant that waits after every phase but the outline and leaves the merge to the operator. */
    static final String EVERY_PHASE = "ask.every-phase";

    /** The asking variant that reviews the outline and leaves the merge to the operator. */
    static final String KEY_POINTS = "ask.key-points";

    /** The asking variant that reviews no outline and merges by itself, the shipped plan default. */
    static final String QUESTIONS_ONLY = "ask.questions-only";

    /** The text of each asking variant by its file name, in the order of {@link #subUnits()}. */
    private static final Map<String, String> VARIANT_TEXTS = variantTexts();

    /** The plan of every request. */
    static final String PLAN_ID = "plan-fixture";

    /** The instant of every composition. */
    static final Instant COMPOSED_AT = Instant.parse("2026-10-14T08:00:00Z");

    /** The state of the template that calls the CI-failure remediation unit. */
    static final String REMEDIATION_SITE = "finalize.remediate";

    /** The Phase 5 verification steps of the plan. */
    static final List<String> VERIFICATION_STEPS = List.of("verify:quality-gate", "verify:module-tests");

    /** The Phase 6 steps of the plan with their order. */
    static final List<CompositionRequest.Step> FINALIZE_STEPS = List.of(
            new CompositionRequest.Step("default:finalize-step-simplify", 5),
            new CompositionRequest.Step("default:pre-push-quality-gate", 10),
            new CompositionRequest.Step("default:push", 11),
            new CompositionRequest.Step("default:create-pr", 20),
            new CompositionRequest.Step("default:ci-verify", 22),
            new CompositionRequest.Step("default:automatic-review", 30),
            new CompositionRequest.Step("default:analysis-roundtrip", 40),
            new CompositionRequest.Step("default:branch-cleanup", 70),
            new CompositionRequest.Step("default:lessons-capture", 991),
            new CompositionRequest.Step("default:emit-landing", 1000),
            new CompositionRequest.Step("default:archive-plan", 1100));

    private PlanFixtures() {
    }

    /**
     * @param resource a classpath resource
     * @return its text
     */
    static String read(String resource) {
        try (var in = PlanFixtures.class.getClassLoader().getResourceAsStream(resource)) {
            Objects.requireNonNull(in, () -> "missing fixture " + resource);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * @param file   the file name, the resource name of every location of the tree
     * @param source the text; it must follow the grammar
     * @param origin the origin of the unit
     * @return the tree
     */
    static WorkflowDefinition parse(String file, String source, UnitOrigin origin) {
        var result = WorkflowParser.parse(file, source, origin);
        if (result instanceof ParseResult.Refused refused) {
            throw new AssertionError("the unit text follows the grammar: " + refused.diagnostic());
        }
        return assertInstanceOf(ParseResult.Parsed.class, result, "the unit text follows the grammar").definition();
    }

    /**
     * @return the plan template as the project owns it
     */
    static WorkflowDefinition template() {
        return parse(TEMPLATE_FILE, read(TEMPLATE_FILE), UnitOrigin.PROJECT);
    }

    /**
     * @return the sub-units the template calls, with their references
     */
    static List<CompositionRequest.SubUnit> subUnits() {
        return Stream.concat(Stream.of(InvariantFixtures.GIT_FILE, InvariantFixtures.CI_REMEDIATION_FILE),
                VARIANT_TEXTS.keySet().stream()).map(file -> subUnit(file, subUnitText(file))).toList();
    }

    /**
     * @param file the file of a sub-unit of {@link #subUnits()} or of {@link #withAdjudication(CompositionRequest)}
     * @return its text
     */
    static String subUnitText(String file) {
        return VARIANT_TEXTS.containsKey(file) ? VARIANT_TEXTS.get(file) : InvariantFixtures.read(file);
    }

    /**
     * @param request a request of this class
     * @return the request whose sub-units also hold the adjudication unit {@code adjudicate.decisions} of the invariant
     *         fixtures, which no call site of the template calls
     */
    static CompositionRequest withAdjudication(CompositionRequest request) {
        var subUnits = new ArrayList<>(request.subUnits());
        subUnits.add(subUnit(InvariantFixtures.ADJUDICATION_FILE, subUnitText(InvariantFixtures.ADJUDICATION_FILE)));
        return new CompositionRequest(request.planId(), request.event(), request.template(), request.templates(),
                subUnits, request.facts(), request.configHash(), request.providersDigest(), request.waivers(),
                request.position(), request.previous(), request.verificationSteps(), request.finalizeSteps());
    }

    static CompositionRequest.SubUnit subUnit(String file, String text) {
        var definition = parse(file, text, UnitOrigin.DEFAULT);
        return new CompositionRequest.SubUnit(new UnitReference(definition.id(), file, PlanFacts.sha256(text),
                UnitOrigin.DEFAULT), definition);
    }

    private static Map<String, String> variantTexts() {
        var texts = new LinkedHashMap<String, String>();
        texts.put(fileOf(EVERY_PHASE), variant(EVERY_PHASE, "[init, refine, plan, execute]", "true", "false"));
        texts.put(fileOf(KEY_POINTS), variant(KEY_POINTS, "[]", "true", "false"));
        texts.put(fileOf(QUESTIONS_ONLY), variant(QUESTIONS_ONLY, "[]", "false", "true"));
        return Collections.unmodifiableMap(texts);
    }

    private static String fileOf(String variant) {
        return variant.replace('.', '-') + ".pmwf";
    }

    /**
     * An asking variant written for these tests: one pass state and the {@code continue} terminal, declaring the
     * choices of the asking schema.
     */
    private static String variant(String id, String waitAfter, String outlineReview, String selfMerge) {
        var prefix = id.replace('.', '-');
        return """
                ---
                name: %1$s
                description: An asking variant written for the composer tests.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: continue
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow %1$s version 1 format 1
                scope subworkflow
                declare wait_after = %3$s
                declare outline_review = %4$s
                declare self_merge = %5$s
                entry main -> %2$s.pass

                state %2$s.pass
                    auto test.proceed
                        done -> %2$s.done

                state %2$s.done terminal continue success
                """.formatted(id, prefix, waitAfter, outlineReview, selfMerge);
    }

    /** The phase files of the routed plan test, each a unit of its own with the interface the plan calls. */
    private static final List<String> ROUTED_PHASE_FILES = List.of("phase-1-init", "phase-2-refine",
            "phase-3-outline", "phase-4-plan", "phase-5-execute", "phase-sanity-check", "phase-6-finalize");

    /**
     * @return a composer whose default units are the routed plan unit and its seven phase units
     */
    static FixtureComposer routedComposer() {
        var defaults = new ArrayList<WorkflowDefinition>();
        defaults.add(parse(ROUTED_PLAN_FILE, read(ROUTED_PLAN_FILE), UnitOrigin.DEFAULT));
        ROUTED_PHASE_FILES.forEach(id -> defaults.add(parse(id + ".pmwf", routedPhaseText(id),
                UnitOrigin.DEFAULT)));
        return new FixtureComposer(new PlanInstanceComposer(context(), defaults, List.of(),
                ((CompositionRules.Loaded) CompositionRules.shipped()).rules(), CompositionChecks.NONE,
                Clock.fixed(COMPOSED_AT, ZoneOffset.UTC)));
    }

    /**
     * @param event    the composition event
     * @param facts    the facts of the plan
     * @param previous the version in force, {@code null} for the start event
     * @param position the position of the plan
     * @return the request over the routed plan unit and its seven phase units
     */
    static CompositionRequest routedRequest(CompositionEvent event, PlanFacts facts, @Nullable PlanInstance previous,
            InstancePosition position) {
        var text = read(ROUTED_PLAN_FILE);
        var template = parse(ROUTED_PLAN_FILE, text, UnitOrigin.PROJECT);
        var subUnits = ROUTED_PHASE_FILES.stream()
                .map(id -> subUnit(id + ".pmwf", routedPhaseText(id))).toList();
        return new CompositionRequest(PLAN_ID, event, template,
                List.of(new UnitReference("plan", ROUTED_PLAN_FILE, PlanFacts.sha256(text), UnitOrigin.PROJECT)),
                subUnits, facts, PlanFacts.sha256("effective configuration"), null, List.of(), position, previous,
                List.of(), List.of());
    }

    /**
     * What the composition of the request settles, by unit id and state id, as the verifier of the shared core
     * takes it. The request's plan unit is the only unit whose settled outcomes are recorded: composing a file
     * drops them (PLAN-SE-12).
     *
     * @param request what the composition reads
     * @return by unit id, by state id, the outcomes the prune records of the composition settle
     */
    static Map<String, Map<String, Set<String>>> settled(CompositionRequest request) {
        var read = factsRead(request);
        var facts = withDeclarations(landingImmuneFacts(request, read), request.subUnits());
        var effects = withLandingStepPrune(CompositionRuleEvaluator.evaluate(SHIPPED_RULES, facts), facts, request);
        var bound = Arrays.stream(PlanFacts.Axis.values()).map(facts::bound).toList();
        PlanInstanceHeader.@Nullable Lane lane = request.event() == CompositionEvent.START ? null : facts.lane();
        var settled = InstancePruner.prune(request.template(), effects, bound, request.waivers(),
                request.verificationSteps(), request.finalizeSteps(), lane).settled();
        return settled.isEmpty() ? Map.of() : Map.of(request.template().id(), settled);
    }

    private static PlanFacts factsRead(CompositionRequest request) {
        var previous = request.previous();
        var reads = request.event() == CompositionEvent.REALIZED
                || CompositionRequest.CARRYING_EVENTS.contains(request.event()) && previous != null
                && previous.header().inputs().realizedFootprintDigest() != null;
        return reads ? request.facts() : request.facts().withoutRealizedFootprint();
    }

    private static PlanFacts landingImmuneFacts(CompositionRequest request, PlanFacts facts) {
        if (!PlanInstanceComposer.LANDING_IMMUNE.contains(request.event())) {
            return facts;
        }
        var previous = request.previous();
        if (previous == null) {
            return facts;
        }
        return PlanInstanceComposer.previousLandingVariant(previous, request.subUnits())
                .map(variant -> facts.withBoundVariant(PlanFacts.Axis.LANDING, variant))
                .orElse(facts);
    }

    private static PlanFacts withDeclarations(PlanFacts facts, List<CompositionRequest.SubUnit> subUnits) {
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

    private static RuleEffects withLandingStepPrune(RuleEffects effects, PlanFacts facts, CompositionRequest request) {
        var bound = facts.bound(PlanFacts.Axis.LANDING);
        var landingFiles = "landing.files".equals(bound.variant());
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

    private static String routedPhaseText(String id) {
        return switch (id) {
            case "phase-1-init" -> routedPhase(id, "p1", "p1.main", List.of("start"),
                    List.of("deep", "light", "land", "adopt"), "test.lane",
                    List.of("deep", "light", "land", "adopt"));
            case "phase-2-refine" -> routedPhase(id, "p2", "p2.main", List.of("start"),
                    List.of("done", "returned"), "test.gate", List.of("pass", "deep"));
            case "phase-3-outline" -> routedPhase(id, "p3", "p3.main", List.of("start", "light", "rework"),
                    List.of("done", "returned", "escalate_to_deep"), "test.gather",
                    List.of("findings", "all_waived", "clean"));
            case "phase-4-plan" -> routedPhase(id, "p4", "p4.main", List.of("start"),
                    List.of("execute", "rework", "returned"), "test.gather",
                    List.of("findings", "all_waived", "clean"));
            case "phase-5-execute" -> routedPhase(id, "p5", "p5.main", List.of("start", "land", "reentry"),
                    List.of("done", "rework", "returned"), "test.gather",
                    List.of("findings", "all_waived", "clean"));
            case "phase-sanity-check" -> routedPhase(id, "ps", "ps.main", List.of("start"),
                    List.of("passed", "hand_back"), "test.gate", List.of("pass", "deep"));
            case "phase-6-finalize" -> routedPhase(id, "p6", "p6.main", List.of("start", "adopt", "hand_back"),
                    List.of("completed", "handed_back", "returned", "reentry"), "test.deliver",
                    List.of("completed", "handed_back", "returned", "reentry"));
            default -> throw new IllegalArgumentException("no routed phase unit " + id);
        };
    }

    /**
     * A phase unit written for the routed plan test: one auto state with the primitive's outcomes mapped to its
     * declared exits, each entry bound to the one state.
     */
    private static String routedPhase(String id, String prefix, String startState, List<String> entries,
            List<String> exits, String primitive, List<String> outcomes) {
        var frontmatter = new StringBuilder();
        frontmatter.append("entry: ").append(entries.getFirst()).append('\n');
        entries.stream().skip(1).forEach(entry -> frontmatter.append("entry: ").append(entry).append('\n'));
        exits.forEach(exit -> frontmatter.append("exit: ").append(exit).append('\n'));
        var bindings = new StringBuilder();
        entries.forEach(entry -> bindings.append("entry ").append(entry).append(" -> ").append(startState)
                .append('\n'));
        var transitions = new StringBuilder();
        var terminals = new StringBuilder();
        for (var index = 0; index < outcomes.size(); index++) {
            var terminal = prefix + ".exit" + index;
            transitions.append("        ").append(outcomes.get(index)).append(" -> ").append(terminal).append('\n');
            terminals.append("\nstate ").append(terminal).append(" terminal ").append(exits.get(index))
                    .append(" success\n");
        }
        return """
                ---
                name: %1$s
                description: A phase sub-workflow written for the routed plan test.
                type: subworkflow
                icon: workflow.default
                %2$s
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow %1$s version 1 format 1
                scope subworkflow
                %3$s
                state %4$s
                    auto %5$s
                %6$s
                %7$s
                """.formatted(id, frontmatter.toString().stripTrailing(), bindings, startState, primitive,
                        transitions, terminals);
    }

    /**
     * @return the registries of the verification and the entity unit the remediation unit names
     */
    static VerificationContext context() {
        return new VerificationContext(InvariantFixtures.registry(), InvariantFixtures.entityKinds(),
                QuestionClassRegistry.defaults(), SchemaRegistry.defaults(), List.of(InvariantFixtures.entityUnit()));
    }

    /**
     * @param rules the composition rules
     * @return a composer whose default units are the template and its sub-units, over the test roster
     */
    static FixtureComposer composer(CompositionRules rules) {
        var defaults = new ArrayList<WorkflowDefinition>();
        defaults.add(parse(TEMPLATE_FILE, read(TEMPLATE_FILE), UnitOrigin.DEFAULT));
        subUnits().forEach(subUnit -> defaults.add(subUnit.definition()));
        return new FixtureComposer(new PlanInstanceComposer(context(), defaults, InvariantFixtures.defaultRoster(),
                rules, CompositionChecks.NONE, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC)));
    }

    /**
     * @return a composer with the shipped composition rules
     */
    static FixtureComposer composer() {
        return composer(((CompositionRules.Loaded) CompositionRules.shipped()).rules());
    }

    /**
     * @return a composer that evaluates no composition rule, for the cases about the binding of the axes alone
     */
    static FixtureComposer composerWithoutRules() {
        return composer(((CompositionRules.Loaded) CompositionRules.parse(
                "{\"format_version\": 1, \"revision\": \"t0\", \"rules\": []}".getBytes(StandardCharsets.UTF_8)))
                .rules());
    }

    /**
     * @return facts that make no shipped rule hold: a deep plan of full posture with a push remote and an analysis
     *         provider, whose asking axis no level sets, so the shipped {@link #QUESTIONS_ONLY} merges by itself
     */
    static PlanFacts.Builder facts() {
        return PlanFacts.builder().lane(Lane.DEEP).posture(Posture.FULL)
                .configuration("integrations.sonar", "sonarcloud").configuration("derived.push_remote", "origin");
    }

    /**
     * @param level   the level that sets the asking axis
     * @param variant the asking variant it sets
     * @return the facts of {@link #facts()} with the asking axis set at the level
     */
    static PlanFacts.Builder asking(PlanFacts.Level level, String variant) {
        return facts().axis(PlanFacts.Axis.ASKING, level, variant);
    }

    /**
     * @return the facts of {@link #facts()} with the asking axis set at all three levels: the plan's own value
     *         {@link #EVERY_PHASE}, the project's {@link #KEY_POINTS}, the machine's {@link #QUESTIONS_ONLY}
     */
    static PlanFacts.Builder askingAtEveryLevel() {
        return asking(PlanFacts.Level.PLAN, EVERY_PHASE).axis(PlanFacts.Axis.ASKING, PlanFacts.Level.PROJECT,
                KEY_POINTS).axis(PlanFacts.Axis.ASKING, PlanFacts.Level.MACHINE, QUESTIONS_ONLY);
    }

    /**
     * @param event the composition event
     * @return the facts of {@link #facts()} with the {@code post_run} fact the event composes: {@code returned} for a
     *         fallback, {@code empty_harvest} for an empty harvest, unset for every other event
     */
    static PlanFacts.Builder facts(CompositionEvent event) {
        return facts().postRun(postRunOf(event).orElse(null));
    }

    /**
     * @param event the composition event
     * @return the {@code post_run} fact a request of the event carries, empty for an event without one
     */
    static Optional<String> postRunOf(CompositionEvent event) {
        return switch (event) {
            case FALLBACK -> Optional.of(CompositionRequest.POST_RUN_RETURNED);
            case EMPTY_HARVEST -> Optional.of(CompositionRequest.POST_RUN_EMPTY_HARVEST);
            default -> Optional.empty();
        };
    }

    /**
     * @param event    the composition event
     * @param facts    the facts of the plan
     * @param previous the version in force, {@code null} for the start event
     * @param waivers  the waivers in force
     * @param position the position of the plan
     * @return the request over the template and its sub-units
     */
    static CompositionRequest request(CompositionEvent event, PlanFacts facts, @Nullable PlanInstance previous,
            List<Waiver> waivers, InstancePosition position) {
        return request(PLAN_ID, event, facts, previous, waivers, position);
    }

    /**
     * @param planId   the plan
     * @param event    the composition event
     * @param facts    the facts of the plan
     * @param previous the version in force, {@code null} for the start event
     * @param waivers  the waivers in force
     * @param position the position of the plan
     * @return the request over the template and its sub-units
     */
    static CompositionRequest request(String planId, CompositionEvent event, PlanFacts facts,
            @Nullable PlanInstance previous, List<Waiver> waivers, InstancePosition position) {
        var text = read(TEMPLATE_FILE);
        return new CompositionRequest(planId, event, template(), List.of(new UnitReference("plan", TEMPLATE_FILE,
                        PlanFacts.sha256(text), UnitOrigin.PROJECT)), subUnits(), facts,
                PlanFacts.sha256("effective configuration"), null, waivers, position, previous,
                VERIFICATION_STEPS, FINALIZE_STEPS);
    }

    /**
     * @param facts the facts of the plan
     * @return the request of version 1 at the start state
     */
    static CompositionRequest start(PlanFacts facts) {
        return request(CompositionEvent.START, facts, null, List.of(),
                InstancePosition.at("finalize.push-barrier"));
    }

    /**
     * @return a composer with the shipped composition rules whose default units are the passing units of the invariant
     *         fixtures, the merged plan unit of their seven phase files with both lanes among them
     */
    static FixtureComposer mergedComposer() {
        return mergedComposer(((CompositionRules.Loaded) CompositionRules.shipped()).rules());
    }

    /**
     * @param rules  the composition rules
     * @param checks the role and skill ports of Rules 13 and 14
     * @return a composer over the plan unit of the invariant fixtures and its phase units
     */
    static FixtureComposer mergedComposer(CompositionRules rules, CompositionChecks checks) {
        return new FixtureComposer(new PlanInstanceComposer(context(),
                InvariantFixtures.passingUnits(UnitOrigin.DEFAULT).values(), InvariantFixtures.defaultRoster(),
                rules, checks, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC)));
    }

    /**
     * @param rules the composition rules
     * @return a composer over the plan unit of the invariant fixtures and its phase units
     */
    static FixtureComposer mergedComposer(CompositionRules rules) {
        return new FixtureComposer(new PlanInstanceComposer(context(),
                InvariantFixtures.passingUnits(UnitOrigin.DEFAULT).values(), InvariantFixtures.defaultRoster(),
                rules, CompositionChecks.NONE, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC)));
    }

    /**
     * A request over the plan unit of the invariant fixtures, the project's units after the changes, and its
     * sub-units: the plan unit calls the seven phase sub-workflows and the land lane, so the phase units are sub-units
     * of the version and no phase file is merged into the plan.
     *
     * @param event     the composition event
     * @param facts     the facts of the plan
     * @param previous  the version in force, {@code null} for the start event
     * @param position  the position of the plan
     * @param mutations the changes of the fixture files the project's units carry; empty for the passing units
     * @return the request; its template is the plan unit's own file
     */
    static CompositionRequest mergedRequest(CompositionEvent event, PlanFacts facts, @Nullable PlanInstance previous,
            InstancePosition position, List<InvariantFixtures.Mutation> mutations) {
        return mergedRequest(event, facts, previous, position, mutations, List.of());
    }

    /**
     * @param event     the composition event
     * @param facts     the facts of the plan
     * @param previous  the version in force, {@code null} for the start event
     * @param position  the position of the plan
     * @param mutations the changes of the fixture files the project's units carry; empty for the passing units
     * @param waivers   the waivers in force
     * @return the request; its template is the plan unit's own file
     */
    static CompositionRequest mergedRequest(CompositionEvent event, PlanFacts facts, @Nullable PlanInstance previous,
            InstancePosition position, List<InvariantFixtures.Mutation> mutations, List<Waiver> waivers) {
        var units = InvariantFixtures.mutatedUnits(UnitOrigin.PROJECT, mutations);
        var plan = units.get("plan");
        var templates = List.of(new UnitReference("plan", InvariantFixtures.PLAN_FILE,
                PlanFacts.sha256(WorkflowPrinter.print(plan)), UnitOrigin.PROJECT));
        var subUnits = Stream.concat(InvariantFixtures.PLAN_FILES.stream(), InvariantFixtures.SUB_UNIT_FILES.stream())
                .map(file -> subUnitOf(file, units.get(parse(file, InvariantFixtures.read(file),
                        UnitOrigin.DEFAULT).id())))
                .toList();
        return new CompositionRequest(PLAN_ID, event, plan, templates, subUnits, facts,
                PlanFacts.sha256("effective configuration"), null, waivers, position, previous,
                VERIFICATION_STEPS, FINALIZE_STEPS);
    }

    /**
     * @param file       the file the sub-unit lives in
     * @param definition the sub-unit of the project's units
     * @return the sub-unit with its reference, its digest taken from its printed form
     */
    private static CompositionRequest.SubUnit subUnitOf(String file, WorkflowDefinition definition) {
        return new CompositionRequest.SubUnit(new UnitReference(definition.id(), file,
                PlanFacts.sha256(WorkflowPrinter.print(definition)), UnitOrigin.DEFAULT), definition);
    }

    /**
     * @return a composer with the shipped composition rules whose default units are the per-lane plan unit and the
     *         phase units it calls
     */
    static FixtureComposer perLaneComposer() {
        return perLaneComposer(((CompositionRules.Loaded) CompositionRules.shipped()).rules());
    }

    /**
     * @param rules the composition rules
     * @return a composer over the per-lane plan unit and the phase units it calls
     */
    static FixtureComposer perLaneComposer(CompositionRules rules) {
        var defaults = new ArrayList<WorkflowDefinition>();
        defaults.add(parse(PER_LANE_FILE, read(PER_LANE_FILE), UnitOrigin.DEFAULT));
        phaseUnits().forEach(subUnit -> defaults.add(subUnit.definition()));
        return new FixtureComposer(new PlanInstanceComposer(context(), defaults, InvariantFixtures.defaultRoster(),
                rules, CompositionChecks.NONE, Clock.fixed(COMPOSED_AT, ZoneOffset.UTC)));
    }

    /**
     * @param event    the composition event
     * @param facts    the facts of the plan
     * @param previous the version in force, {@code null} for the start event
     * @param position the position of the plan
     * @return the request over the per-lane plan unit, the project's unit, and the phase units it calls
     */
    static CompositionRequest perLaneRequest(CompositionEvent event, PlanFacts facts, @Nullable PlanInstance previous,
            InstancePosition position) {
        var text = read(PER_LANE_FILE);
        return new CompositionRequest(PLAN_ID, event, parse(PER_LANE_FILE, text, UnitOrigin.PROJECT),
                List.of(new UnitReference("plan", PER_LANE_FILE, PlanFacts.sha256(text), UnitOrigin.PROJECT)),
                phaseUnits(), facts, PlanFacts.sha256("effective configuration"), null, List.of(), position,
                previous, VERIFICATION_STEPS, FINALIZE_STEPS);
    }

    /**
     * @return the phase units the per-lane plan unit calls, each with its reference
     */
    static List<CompositionRequest.SubUnit> phaseUnits() {
        return PER_LANE_PHASE_UNITS.stream().map(id -> subUnit(id + ".pmwf", phaseUnit(id))).toList();
    }

    /**
     * A phase unit written for these tests: the exits a phase returns to the plan unit, so a call state of the
     * per-lane fixture routes them to its own lane.
     *
     * @param id the identifier of the phase unit
     * @return its text
     */
    static String phaseUnit(String id) {
        var prefix = id.replace('.', '-');
        return """
                ---
                name: %1$s
                description: A phase call target written for the composer tests.
                type: subworkflow
                icon: workflow.default
                entry: begin
                exit: ready
                exit: fix_requested
                exit: loop_back
                exit: returned
                modification_date: 2026-10-21
                version: 0.1.0
                author: plan-marshall
                ---
                workflow %1$s version 1 format 1
                scope subworkflow
                entry begin -> %2$s.begin

                state %2$s.begin
                    auto test.gate
                        pass -> %2$s.ready
                        deep -> %2$s.deliver

                state %2$s.deliver
                    auto test.deliver
                        completed -> %2$s.fix
                        handed_back -> %2$s.loop
                        returned -> %2$s.returned
                        reentry -> %2$s.returned

                state %2$s.ready terminal ready success

                state %2$s.fix terminal fix_requested success

                state %2$s.loop terminal loop_back success

                state %2$s.returned terminal returned failure
                """.formatted(id, prefix);
    }

    /**
     * An asking variant whose body holds a policy call, so one version carries the plan unit's own policy call beside
     * a composed unit's call. Its declarations are the shipped {@code ask.questions-only} ones.
     */
    private static final String VARIANT_WITH_POLICY_CALL = """
            ---
            name: ask.questions-only
            description: An asking variant holding a policy call, written for the composer tests.
            type: subworkflow
            icon: workflow.default
            entry: main
            exit: continue
            exit: returned
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow ask.questions-only version 1 format 1
            scope subworkflow
            declare wait_after = []
            declare outline_review = false
            declare self_merge = true
            entry main -> questions-only.pass

            state questions-only.pass
                auto test.proceed
                    done -> questions-only.remediate

            state questions-only.remediate
                call remediation.ci-failure(retry_budget = 3, fix_budget = 3, actions = [retry, fix])
                    resolved -> questions-only.done
                    waived -> questions-only.done
                    exhausted -> questions-only.returned
                    fix_requested -> questions-only.returned
                    stepped_out -> questions-only.returned

            state questions-only.done terminal continue success

            state questions-only.returned terminal returned failure
            """;

    /**
     * The transitions of the template's asking call the policy-call fixture rewrites: it routes the variant's
     * {@code returned} exit beside {@code continue}.
     */
    private static final String ASK_CONTINUE = "        continue -> finalize.remediate\n";

    /** See {@link #ASK_CONTINUE}. */
    private static final String ASK_RETURNED = "        returned -> finalize.hand-back\n";

    /** See {@link #ASK_CONTINUE}. */
    private static final String ASK_STEPPED_OUT = "        stepped_out -> finalize.hand-back\n";

    /**
     * @return the start request over the template whose bound asking variant carries a policy call, so the version
     *         holds the plan unit's own call beside a composed unit's call
     */
    static CompositionRequest requestWithComposedPolicyCall() {
        var templateText = read(TEMPLATE_FILE).replace(ASK_CONTINUE + ASK_STEPPED_OUT,
                ASK_CONTINUE + ASK_RETURNED + ASK_STEPPED_OUT);
        var template = parse(TEMPLATE_FILE, templateText, UnitOrigin.PROJECT);
        var request = request(CompositionEvent.START, facts().build(), null, List.of(),
                InstancePosition.at("finalize.push-barrier"));
        var withTemplate = new CompositionRequest(request.planId(), request.event(), template,
                List.of(new UnitReference("plan", TEMPLATE_FILE, PlanFacts.sha256(templateText),
                        UnitOrigin.PROJECT)),
                request.subUnits(), request.facts(), request.configHash(), request.providersDigest(),
                request.waivers(), request.position(), request.previous(), request.verificationSteps(),
                request.finalizeSteps());
        return withSubUnit(withTemplate, QUESTIONS_ONLY, fileOf(QUESTIONS_ONLY), VARIANT_WITH_POLICY_CALL);
    }

    /**
     * @param request the request to change
     * @param id      the id of the sub-unit to replace
     * @param file    the file the replacement is parsed from, and names
     * @param text    the replacement's text
     * @return the request with the sub-unit of that id replaced
     */
    private static CompositionRequest withSubUnit(CompositionRequest request, String id, String file,
            String text) {
        var definition = parse(file, text, UnitOrigin.DEFAULT);
        var reference = new UnitReference(definition.id(), file, PlanFacts.sha256(text), UnitOrigin.DEFAULT);
        var replaced = request.subUnits().stream()
                .map(subUnit -> id.equals(subUnit.definition().id())
                        ? new CompositionRequest.SubUnit(reference, definition) : subUnit)
                .toList();
        return new CompositionRequest(request.planId(), request.event(), request.template(), request.templates(),
                replaced, request.facts(), request.configHash(), request.providersDigest(), request.waivers(),
                request.position(), request.previous(), request.verificationSteps(), request.finalizeSteps());
    }

    /** The call site of the landing axis in the template the immunity tests compose. */
    static final String LANDING_SITE = "finalize.land-axis";

    /** The template's merge-queue exit as the fixture writes it, straight to the landing step. */
    private static final String LANDING_AUTO = """
            state finalize.merge-queue-exit
                auto test.proceed
                    done -> finalize.land
            """;

    /** The same exit through a call of the landing axis, so a composition binds one of its variants. */
    private static final String LANDING_CALL = """
            state finalize.merge-queue-exit
                auto test.proceed
                    done -> finalize.land-axis

            state finalize.land-axis
                call landing.pull-request
                    done -> finalize.land
                    stepped_out -> finalize.hand-back
            """;

    /**
     * @param event    the composition event
     * @param facts    the facts of the plan
     * @param previous the version in force, {@code null} for the start event
     * @param position the position of the plan
     * @return the request over the template whose landing step calls the landing axis, with the three landing variants
     *         among its sub-units
     */
    static CompositionRequest landingRequest(CompositionEvent event, PlanFacts facts,
            @Nullable PlanInstance previous, InstancePosition position) {
        var text = read(TEMPLATE_FILE).replace(LANDING_AUTO, LANDING_CALL);
        var template = parse(TEMPLATE_FILE, text, UnitOrigin.PROJECT);
        var subUnits = new ArrayList<>(subUnits());
        PlanFacts.Axis.LANDING.variants()
                .forEach(variant -> subUnits.add(subUnit(variant.replace('.', '-') + ".pmwf", landingVariant(variant))));
        return new CompositionRequest(PLAN_ID, event, template,
                List.of(new UnitReference("plan", TEMPLATE_FILE, PlanFacts.sha256(text), UnitOrigin.PROJECT)),
                subUnits, facts, PlanFacts.sha256("effective configuration"), null, List.of(), position, previous,
                VERIFICATION_STEPS, FINALIZE_STEPS);
    }

    /**
     * @return a composer whose default units are the template with the landing call and its sub-units, the three
     *         landing variants among them
     */
    static FixtureComposer landingComposer() {
        var defaults = new ArrayList<WorkflowDefinition>();
        defaults.add(parse(TEMPLATE_FILE, read(TEMPLATE_FILE).replace(LANDING_AUTO, LANDING_CALL), UnitOrigin.DEFAULT));
        subUnits().forEach(subUnit -> defaults.add(subUnit.definition()));
        PlanFacts.Axis.LANDING.variants().forEach(variant -> defaults
                .add(parse(variant.replace('.', '-') + ".pmwf", landingVariant(variant), UnitOrigin.DEFAULT)));
        return new FixtureComposer(new PlanInstanceComposer(context(), defaults, InvariantFixtures.defaultRoster(),
                ((CompositionRules.Loaded) CompositionRules.shipped()).rules(), CompositionChecks.NONE,
                Clock.fixed(COMPOSED_AT, ZoneOffset.UTC)));
    }

    /**
     * @param event    the composition event
     * @param facts    the facts of the plan
     * @param previous the version in force, whose landing variant is merged into the finalize phase, {@code null} for
     *                 the start event
     * @return the request over the plain template, with the three landing variants as merged step-state trees
     */
    static CompositionRequest mergedLandingRequest(CompositionEvent event, PlanFacts facts,
            @Nullable PlanInstance previous, InstancePosition position) {
        var text = read(TEMPLATE_FILE);
        var template = parse(TEMPLATE_FILE, text, UnitOrigin.PROJECT);
        var subUnits = new ArrayList<CompositionRequest.SubUnit>();
        subUnits().stream()
                .filter(subUnit -> PlanFacts.Axis.ofVariant(subUnit.definition().id()).orElse(null)
                        != PlanFacts.Axis.LANDING)
                .forEach(subUnits::add);
        PlanFacts.Axis.LANDING.variants().forEach(variant -> subUnits
                .add(subUnit(variant.replace('.', '-') + ".pmwf", mergedLandingVariant(variant))));
        return new CompositionRequest(PLAN_ID, event, template,
                List.of(new UnitReference("plan", TEMPLATE_FILE, PlanFacts.sha256(text), UnitOrigin.PROJECT)),
                subUnits, facts, PlanFacts.sha256("effective configuration"), null, List.of(), position, previous,
                VERIFICATION_STEPS, FINALIZE_STEPS);
    }

    /**
     * @return a composer over the plain template and the merged landing variants
     */
    static FixtureComposer mergedLandingComposer() {
        var defaults = new ArrayList<WorkflowDefinition>();
        defaults.add(parse(TEMPLATE_FILE, read(TEMPLATE_FILE), UnitOrigin.DEFAULT));
        subUnits().stream()
                .filter(subUnit -> PlanFacts.Axis.ofVariant(subUnit.definition().id()).orElse(null)
                        != PlanFacts.Axis.LANDING)
                .forEach(subUnit -> defaults.add(subUnit.definition()));
        PlanFacts.Axis.LANDING.variants().forEach(variant -> defaults
                .add(parse(variant.replace('.', '-') + ".pmwf", mergedLandingVariant(variant), UnitOrigin.DEFAULT)));
        return new FixtureComposer(new PlanInstanceComposer(context(), defaults, InvariantFixtures.defaultRoster(),
                ((CompositionRules.Loaded) CompositionRules.shipped()).rules(), CompositionChecks.NONE,
                Clock.fixed(COMPOSED_AT, ZoneOffset.UTC)));
    }

    /**
     * @param admitted a version whose landed variant is {@code landing.main}
     * @return the version with the finalize phase's merged {@code finalize.land-main} state, as the assembly's merge
     *         writes it
     */
    static PlanInstance mergedLandingVersion(PlanInstance admitted) {
        var phase = parse("phase-6-finalize.pmwf", mergedFinalize("finalize.land-main"), UnitOrigin.DEFAULT);
        return new PlanInstance(admitted.version(), admitted.header(), admitted.unit(), admitted.text(),
                List.of(ComposedUnit.of(phase.id(), phase)), null);
    }

    /**
     * @param admitted a version whose landed variant is {@code landing.main}
     * @return the version with the finalize phase's own shipped step {@code finalize.push-barrier}, as an unmerged
     *         phase writes it
     */
    static PlanInstance unmergedLandingVersion(PlanInstance admitted) {
        var phase = parse("phase-6-finalize.pmwf", mergedFinalize("finalize.push-barrier"), UnitOrigin.DEFAULT);
        return new PlanInstance(admitted.version(), admitted.header(), admitted.unit(), admitted.text(),
                List.of(ComposedUnit.of(phase.id(), phase)), null);
    }

    private static String mergedFinalize(String step) {
        return """
                ---
                name: phase-6-finalize
                description: The finalize phase with one landing step of the fixture.
                type: subworkflow
                icon: workflow.default
                entry: start
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow phase-6-finalize version 1 format 1
                scope subworkflow
                entry start -> %1$s

                state %1$s
                    auto test.proceed
                        done -> finalize.done

                state finalize.done terminal done success
                """.formatted(step);
    }

    /**
     * A landing variant written as the assembly's merge composes it: its one step state keeps the {@code finalize.}
     * prefix of the finalize phase instead of being called.
     */
    private static String mergedLandingVariant(String id) {
        var prefix = id.replace('.', '-');
        var step = switch (id) {
            case "landing.pull-request" -> "push-barrier";
            case "landing.files" -> "land-files";
            default -> "land-main";
        };
        return """
                ---
                name: %1$s
                description: A landing variant merged into the finalize phase by the fixture.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow %1$s version 1 format 1
                scope subworkflow
                entry main -> finalize.%3$s

                state finalize.%3$s
                    auto test.proceed
                        done -> %2$s.done

                state %2$s.done terminal done success
                """.formatted(id, prefix, step);
    }

    /**
     * A landing variant written for the composer tests: one pass state and its {@code done} exit.
     *
     * @param id the identifier of the variant
     * @return its text
     */
    private static String landingVariant(String id) {
        var prefix = id.replace('.', '-');
        return """
                ---
                name: %1$s
                description: A landing variant written for the composer tests.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow %1$s version 1 format 1
                scope subworkflow
                entry main -> %2$s.pass

                state %2$s.pass
                    auto test.proceed
                        done -> %2$s.done

                state %2$s.done terminal done success
                """.formatted(id, prefix);
    }
}
