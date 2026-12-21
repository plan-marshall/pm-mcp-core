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

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.CycleMeasure;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.Lane;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.LaneClass;

/**
 * The passing units of the compiled-invariant tests and their inputs, read from {@code unit-fixtures/defaults/}. The
 * units are written for the tests and never copied from the shipped content of the product (PM-IMPL-5): the plan unit
 * {@code plan}, the seven phase sub-workflows it calls (PM-WF-16), the land lane as a sub-workflow of the execute phase,
 * and the project-ownable sub-workflows {@code adjudicate.decisions}, {@code replan}, {@code git.commit_and_push} and
 * {@code remediation.qgate-findings}. No phase file is merged into another: every phase is a unit of its own, and the
 * compiled invariants are decided over the call-resolved graph of the plan.
 * <p>
 * The plan unit routes the four lanes at {@code phases.init}: {@code deep} through refine, outline, plan, execute,
 * sanity-check and finalize; {@code light} through the light entry of outline, plan, execute, sanity-check and
 * finalize; {@code land} straight into the land entry of execute, then sanity-check and finalize, passing no refine,
 * outline or plan phase; {@code adopt} into the adopt entry of finalize alone.
 * <p>
 * The units name the primitives of {@link #registry()} and the entity kinds of {@link #entityKinds()}, which are
 * written for the tests as well. A refusing unit is the passing source with one named {@link Mutation}: a text that
 * occurs exactly once in one file, replaced by another.
 * <p>
 * The tests of the unit loaders in {@code workflow.unit} read the same units and registries, so the members they use
 * are public.
 */
// The contract of this class is the fixture file names, the DSL sources, the enum wire names, the mutation anchors and
// the finalize roster's step ids, orders, artifact tokens and cost size.
public final class InvariantFixtures {

    /** The classpath directory of the passing units. */
    public static final String ROOT = "unit-fixtures/defaults/";

    /** The file of the plan unit, which calls the phase sub-workflows. */
    public static final String PLAN_FILE = "plan.pmwf";

    /** The phase sub-workflows of the plan unit, in phase order. */
    public static final List<String> PLAN_FILES = List.of("init.pmwf", "refine.pmwf", "outline.pmwf",
            "phase-4-plan.pmwf", "execute.pmwf", "land.pmwf", "phase-sanity-check.pmwf", "finalize.pmwf");

    /** The file of the adjudication unit. */
    public static final String ADJUDICATION_FILE = "adjudicate-decisions.pmwf";

    /** The file of the re-planning unit. */
    public static final String REPLAN_FILE = "replan.pmwf";

    /** The file of the commit sub-workflow. */
    public static final String GIT_FILE = "git-commit-and-push.pmwf";

    /** The file of the Q-Gate remediation unit. */
    public static final String REMEDIATION_FILE = "remediation-qgate-findings.pmwf";

    /** The files of the project-ownable sub-workflows. */
    public static final List<String> SUB_UNIT_FILES = List.of(ADJUDICATION_FILE, REPLAN_FILE, GIT_FILE,
            REMEDIATION_FILE);

    /** The files of the axis-variant fixtures of the closed plan behaviour axis lists. */
    public static final List<String> AXIS_FILES = List.of("landing-pull-request.pmwf", "method-test-first.pmwf",
            "ask-every-phase.pmwf");

    /** The identifier of the merged plan unit. */
    static final String PLAN_UNIT = "plan";

    /** The project's re-planning unit is of another type than its default unit. */
    static final Mutation INTERFACE_TYPE = new Mutation("another type", REPLAN_FILE, "type: subworkflow",
            "type: task");

    /**
     * The project's re-planning unit declares the type of a plan instance, which only the plan unit's template, a
     * workflow or a recipe, admits as its composed form.
     */
    static final Mutation INTERFACE_INSTANCE_TYPE = new Mutation("the type of a plan instance", REPLAN_FILE,
            "type: subworkflow", "type: instance");

    /** The project's re-planning unit declares another entry than its default unit. */
    static final Mutation INTERFACE_ENTRY = new Mutation("another entry", REPLAN_FILE, "entry: main", "entry: begin");

    /** The project's re-planning unit declares another exit than its default unit. */
    static final Mutation INTERFACE_EXIT = new Mutation("another exit", REPLAN_FILE, "exit: declined",
            "exit: refused");

    /** The project's re-planning unit binds its entry to another state than its default unit. */
    static final Mutation INTERFACE_BINDING = new Mutation("another entry binding", REPLAN_FILE,
            "entry main -> replan.assess", "entry main -> replan.apply");

    /** The project's commit unit widens the domain of an input its default unit declares. */
    static final Mutation INTERFACE_INPUT_WIDENED = new Mutation("an input of a widened domain", GIT_FILE,
            "input_type: enum[push|no_push]", "input_type: enum[push|no_push|force]");

    /** The project's remediation unit widens the range of a budget input its default unit declares. */
    static final Mutation INTERFACE_INPUT_RANGE = new Mutation("an input of a widened range", REMEDIATION_FILE,
            "input: retry_budget\ninput_type: int[0..5]", "input: retry_budget\ninput_type: int[0..9]");

    /** The project's commit unit drops an input its default unit declares. */
    static final Mutation INTERFACE_INPUT_MISSING = new Mutation("an input the default unit declares", GIT_FILE,
            "input: push_mode\ninput_type: enum[push|no_push]\n", "");

    /** The project's commit unit weakens its commit-message input to a plain text. */
    static final Mutation INTERFACE_COMMIT_MESSAGE_WEAKENED = new Mutation("a commit message weakened to a text",
            GIT_FILE, "input: message\ninput_type: commit_message[1..2000]?",
            "input: message\ninput_type: text[1..2000]?");

    /** The project's commit unit weakens its path-list input to a single path. */
    static final Mutation INTERFACE_PATH_LIST_WEAKENED = new Mutation("a path list weakened to a path", GIT_FILE,
            "input: files\ninput_type: list<path>[0..500]?", "input: files\ninput_type: path?");

    /** The project's commit unit makes an input of its default unit optional. */
    static final Mutation INTERFACE_INPUT_OPTIONAL = new Mutation("an input made optional", GIT_FILE,
            "input_type: enum[push|no_push]", "input_type: enum[push|no_push]?");

    /** The project's commit unit gives an input of its default unit a default. */
    static final Mutation INTERFACE_INPUT_DEFAULT = new Mutation("an input given a default", GIT_FILE,
            "input_type: enum[push|no_push]", "input_type: enum[push|no_push]\ninput_default: push");

    /** The project's commit unit gives an input of its default unit a fallback. */
    static final Mutation INTERFACE_INPUT_FALLBACK = new Mutation("an input given a fallback", GIT_FILE,
            "input_type: enum[push|no_push]", "input_type: enum[push|no_push]\ninput_fallback: project.push_mode");

    /** The project's commit unit adds an input its default unit does not declare. */
    static final Mutation INTERFACE_INPUT_ADDED = new Mutation("an added input", GIT_FILE,
            "input: push_mode\ninput_type: enum[push|no_push]",
            "input: push_mode\ninput_type: enum[push|no_push]\ninput: extra\ninput_type: int");

    /** The project's commit unit only rewords the description of an input its default unit declares. */
    static final Mutation INTERFACE_INPUT_REWORDED = new Mutation("a reworded input description", GIT_FILE,
            "input: push_mode\ninput_type: enum[push|no_push]",
            "input: push_mode\ninput_type: enum[push|no_push]\ninput_description: The push mode the caller asks for.");

    /** The phase file of the init phase, which holds the split of the lanes at {@code init.ready}. */
    public static final String INIT_FILE = "init.pmwf";

    /** The phase file of the outline phase, which holds the authoring states of both lanes. */
    public static final String OUTLINE_FILE = "outline.pmwf";

    /**
     * The states of the light route of the outline phase unit: the light envelope {@code outline.light} and the light
     * gate {@code outline.light-gate}, in declaration order.
     */
    public static final List<String> LIGHT_ROUTE = List.of("outline.light", "outline.light-gate");

    /**
     * The shared states before the split of the lanes: every state reachable from {@code init.begin} without taking a
     * lane exit of {@code init.ready}, in declaration order.
     */
    public static final List<String> BEFORE_SPLIT = List.of("init.begin", "init.classify", "init.options",
            "init.stamp", "init.ready");

    /**
     * The light envelope's accepted outline enters {@code outline.gate} directly, skipping the light gate
     * {@code outline.light-gate}.
     */
    public static final Mutation SKIPS_LIGHT_GATE = new Mutation("the light lane skips outline.light-gate",
            OUTLINE_FILE, "approved -> outline.light-gate", "approved -> outline.gate");

    /**
     * {@code outline.light-gate} without its {@code light -> deep} ratchet: its {@code deep} outcome stays routed, into
     * {@code outline.gate}, so every outcome of the unit is routed and only the ratchet transition of the default unit
     * is missing.
     */
    public static final Mutation WITHOUT_RATCHET = new Mutation(
            "outline.light-gate without the light -> deep ratchet", OUTLINE_FILE,
            "        pass -> outline.gate\n        deep -> outline.escalate-exit\n",
            "        pass -> outline.gate\n        deep -> outline.gate\n");

    /**
     * The light exit of {@code init.ready} still routed through the deleted light entry {@code init.light-gate}, a
     * state no unit declares any more.
     */
    public static final Mutation KEEPS_REMOVED_ENTRY = new Mutation("the light exit through the removed init.light-gate",
            INIT_FILE, "light -> init.light-exit", "light -> init.light-gate");

    /**
     * The changes that remove the light route from the plan unit, as a {@code deep} version holds it: the light exit
     * of {@code init.ready} and the states of the light route of the outline phase. The outcome {@code light} of
     * {@code init.ready} is left unrouted, as in a composed {@code deep} version.
     */
    public static final List<Mutation> WITHOUT_LIGHT_ROUTE = List.of(
            new Mutation("init.ready without its light exit", INIT_FILE, "        light -> init.light-exit\n", ""),
            new Mutation("without the states of the light route", OUTLINE_FILE, """
                    state outline.light
                        job llm change role outline
                            approved -> outline.light-gate
                            lost -> outline.return-exit

                    state outline.light-gate
                        auto test.gate
                            pass -> outline.gate
                            deep -> outline.escalate-exit

                    """, ""));

    private InvariantFixtures() {
    }

    /**
     * @param origin the origin the files are parsed with
     * @return the passing units by identifier, the merged plan unit first
     */
    public static Map<String, WorkflowDefinition> passingUnits(UnitOrigin origin) {
        return units(sources(), origin);
    }

    /**
     * @param origin    the origin the files are parsed with
     * @param mutations named changes, applied in order, each to the text the earlier ones left
     * @return the units by identifier after the changes, the merged plan unit first
     */
    public static Map<String, WorkflowDefinition> mutatedUnits(UnitOrigin origin, List<Mutation> mutations) {
        var sources = sources();
        mutations.forEach(mutation -> sources.put(mutation.file(), mutation.apply(sources.get(mutation.file()))));
        return units(sources, origin);
    }

    /**
     * @param file the name of a fixture file, for example {@code init.pmwf}
     * @return the text of the passing fixture
     */
    public static String read(String file) {
        try (var in = InvariantFixtures.class.getClassLoader().getResourceAsStream(ROOT + file)) {
            Objects.requireNonNull(in, () -> "missing fixture " + ROOT + file);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * @return the text of every fixture file by name, the plan unit first, then the phase sub-workflows
     */
    static Map<String, String> sources() {
        var sources = new LinkedHashMap<String, String>();
        sources.put(PLAN_FILE, read(PLAN_FILE));
        PLAN_FILES.forEach(file -> sources.put(file, read(file)));
        SUB_UNIT_FILES.forEach(file -> sources.put(file, read(file)));
        AXIS_FILES.forEach(file -> sources.put(file, read(file)));
        return sources;
    }

    /**
     * Parses one file; it must follow the grammar.
     *
     * @param file   the file name, the resource name of every source location of the tree
     * @param source the text
     * @param origin the origin the file is parsed with
     * @return the tree
     */
    static WorkflowDefinition parse(String file, String source, UnitOrigin origin) {
        var result = WorkflowParser.parse(file, source, origin);
        return assertInstanceOf(ParseResult.Parsed.class, result, "the unit text follows the grammar").definition();
    }

    /**
     * Parses the fixture files, each as a unit of its own: no phase file is merged into another.
     *
     * @param sources the text of every fixture file by name
     * @param origin  the origin the files are parsed with
     * @return the units by identifier, the plan unit first, then the phase sub-workflows in phase order
     */
    static Map<String, WorkflowDefinition> units(Map<String, String> sources, UnitOrigin origin) {
        var units = new LinkedHashMap<String, WorkflowDefinition>();
        sources.forEach((file, source) -> {
            var unit = parse(file, source, origin);
            units.put(unit.id(), unit);
        });
        return units;
    }

    /**
     * @return the passing units by identifier, parsed as default units
     */
    static Map<String, WorkflowDefinition> defaultUnits() {
        return units(sources(), UnitOrigin.DEFAULT);
    }

    /**
     * @param file the name of a fixture file
     * @return the identifier of the unit the file declares
     */
    public static String unitOf(String file) {
        return parse(file, read(file), UnitOrigin.DEFAULT).id();
    }

    /**
     * @param mutation a named change of one file
     * @return the unit of the changed file, parsed as a project unit
     */
    static WorkflowDefinition mutatedUnit(Mutation mutation) {
        var sources = sources();
        sources.put(mutation.file(), mutation.apply(sources.get(mutation.file())));
        return units(sources, UnitOrigin.PROJECT).get(unitOf(mutation.file()));
    }

    /**
     * @param text   the text of a file
     * @param anchor a text that occurs exactly once in it
     * @return the line, counted from 1, on which the anchor begins
     */
    public static int lineOf(String text, String anchor) {
        var index = uniqueIndex(text, anchor);
        return (int) text.substring(0, index).chars().filter(character -> character == '\n').count() + 1;
    }

    private static int uniqueIndex(String text, String fragment) {
        var index = text.indexOf(fragment);
        if (index < 0 || text.indexOf(fragment, index + 1) >= 0) {
            throw new IllegalArgumentException("'%s' does not occur exactly once".formatted(fragment));
        }
        return index;
    }

    /**
     * @return the primitives the fixture units name: those of {@link TestPrimitives} they use and the ones written
     *         for these tests
     */
    public static PrimitiveRegistry registry() {
        return new PrimitiveRegistry(List.of(
                new TestPrimitives.Fixed<>(TestPrimitives.PROCEED, TestPrimitives.NoParams.class,
                        TestPrimitives.DoneOutcome.class),
                new TestPrimitives.Fixed<>(TestPrimitives.BUILD, TestPrimitives.NoParams.class,
                        TestPrimitives.JobOutcome.class),
                new TestPrimitives.Fixed<>(TestPrimitives.EVALUATE_CHANGE, TestPrimitives.NoParams.class,
                        TestPrimitives.EvaluateChangeOutcome.class),
                new TestPrimitives.Fixed<>(TestPrimitives.EVALUATE_JUDGEMENT, TestPrimitives.NoParams.class,
                        TestPrimitives.JudgementOutcome.class),
                new TestPrimitives.Measured<>(TestPrimitives.CAPPED, TestPrimitives.AttemptOutcome.class,
                        CycleMeasure.ATTEMPT_CAP, Optional.of("exhausted")),
                new Declared<>("test.classify", ClassifyOutcome.class),
                new Declared<>("test.lane", LaneOutcome.class),
                new Declared<>("test.gate", GateOutcome.class),
                new Declared<>("test.analyze", AnalyzeOutcome.class),
                new Declared<>("test.qgate", QgateOutcome.class),
                new Declared<>("test.route", RouteOutcome.class),
                new Declared<>("test.next-task", NextTaskOutcome.class),
                new Declared<>("test.merge", MergeOutcome.class),
                new Declared<>("test.merge-barrier", BarrierOutcome.class),
                new Declared<>("test.deliver", DeliverOutcome.class),
                new Declared<>("test.evaluate-decision", DecisionOutcome.class),
                new Declared<>("test.evaluate-merge-decision", MergeDecisionOutcome.class),
                new Declared<>(TestPrimitives.CHECK_BUDGETS, BudgetOutcome.class),
                new Declared<>("test.conservative", ConservativeOutcome.class),
                new Declared<>("test.sanity", SanityOutcome.class),
                new Declared<>("remediation.offer-actions", OfferOutcome.class),
                new Declared<>("test.gather", GatherOutcome.class, AwaitedEvent.NONE, Set.of("qgate")),
                new Declared<>("test.waiver-wait", WaiverWaitOutcome.class, AwaitedEvent.OPERATOR_WAIVER,
                        Set.of("qgate")),
                new Declared<>("git.stage-and-commit", CommitOutcome.class),
                new Declared<>("git.execute-push", PushOutcome.class),
                new Declared<>("git.push-with-lease", LeasePushOutcome.class)));
    }

    /**
     * @return the default entity kinds plus {@code change}, {@code vote} and {@code remediation-decision}, written for
     *         these tests
     */
    public static EntityKindRegistry entityKinds() {
        return EntityKindRegistry.defaults()
                .with(new EntityKind(TestPrimitives.CHANGE_KIND, "entity", TestPrimitives.EVALUATE_CHANGE))
                .with(new EntityKind("vote", null, TestPrimitives.EVALUATE_JUDGEMENT))
                .with(new EntityKind("remediation-decision", null, "test.evaluate-decision"));
    }

    /**
     * @param units the sub-workflows a call may name
     * @return a catalog of the units and of the entity unit {@code entity}
     */
    public static WorkflowCatalog catalog(Collection<WorkflowDefinition> units) {
        var definitions = new ArrayList<>(units);
        definitions.add(entityUnit());
        return new WorkflowCatalog(definitions);
    }

    /**
     * @return the entity unit {@code entity}, which no project owns and the {@code job llm} states of the fixtures
     *         name
     */
    public static WorkflowDefinition entityUnit() {
        return parse("entity.pmwf", """
                ---
                name: Entity unit
                description: The entity unit of the invariant tests.
                type: task
                icon: workflow.default
                exit: submitted
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow entity version 1 format 1
                scope entity
                start entity.completed

                state entity.completed terminal submitted success
                """, UnitOrigin.DEFAULT);
    }

    /**
     * @return the static verifier over the fixture registries and the catalog of the passing sub-workflows, without a
     *         released baseline
     */
    static WorkflowValidator validator() {
        return validator(entityKinds());
    }

    /**
     * @param entityKinds the entity kinds the validator resolves a job state's return-evaluation primitive through
     * @return the static verifier over the fixture registries and the catalog of the passing sub-workflows, without a
     *         released baseline
     */
    static WorkflowValidator validator(EntityKindRegistry entityKinds) {
        var subUnits = defaultUnits().values().stream().filter(unit -> !PLAN_UNIT.equals(unit.id())).toList();
        return new WorkflowValidator(registry(), List.of(), entityKinds, QuestionClassRegistry.defaults(),
                SchemaRegistry.defaults(), catalog(subUnits));
    }

    /**
     * @return the compiled invariants for project replacements, with the passing units as defaults and
     *         {@link #defaultRoster()}
     */
    static CompiledInvariants invariants() {
        return invariants(defaultUnits().values(), CompiledInvariants.Subject.PROJECT_REPLACEMENT);
    }

    /**
     * @param defaults the default units, the reference of the checked units
     * @param subject  what the checked units are
     * @return the compiled invariants over the defaults, with {@link #defaultRoster()}
     */
    static CompiledInvariants invariants(Collection<WorkflowDefinition> defaults, CompiledInvariants.Subject subject) {
        return new CompiledInvariants(registry(), defaults, defaultRoster(), subject);
    }

    /**
     * The default finalize roster of the tests: the mandatory steps {@code default:create-pr},
     * {@code default:branch-cleanup}, {@code default:emit-landing} and {@code default:archive-plan}, which the
     * finalize fixture completes, and the prunable {@code default:sonar-roundtrip}, which it does not.
     *
     * @return the roster; it passes the finalize pipeline validator
     */
    public static List<FinalizeStepDescriptor> defaultRoster() {
        return List.of(
                step("default:create-pr", 20, LaneClass.CORE, false, List.of(), List.of()),
                step("default:sonar-roundtrip", 40, LaneClass.PRUNABLE, false, List.of(), List.of()),
                step("default:branch-cleanup", 70, LaneClass.CORE, false, List.of("worktree"), List.of("worktree")),
                step("default:emit-landing", 1000, LaneClass.DERIVED_STATE, true, List.of("plan-directory"),
                        List.of()),
                step("default:archive-plan", 1100, LaneClass.CORE, false, List.of("plan-directory"),
                        List.of("plan-directory")));
    }

    /**
     * @param name          the step id
     * @param order         the order of the step
     * @param laneClass     the class of its lane
     * @param postRunReview whether it reviews the run after the merge
     * @param reads         the artifacts it reads
     * @param destroys      the artifacts it destroys
     * @return a descriptor that declares nothing else
     */
    public static FinalizeStepDescriptor step(String name, int order, LaneClass laneClass, boolean postRunReview,
            List<String> reads, List<String> destroys) {
        return new FinalizeStepDescriptor(name, order, true, Set.of(), "a step written for the test", false, false,
                null, List.of(), false, postRunReview, reads, destroys, List.of(),
                new Lane(laneClass, null, null, "S"), List.of(), List.of(), null, List.of(), null, List.of());
    }

    /**
     * One named change of a passing fixture: a text that occurs exactly once in the file, replaced by another.
     *
     * @param name    what the change does to the unit
     * @param file    the fixture file it changes
     * @param find    the text it replaces
     * @param replace the text it puts in its place
     */
    public record Mutation(String name, String file, String find, String replace) {

        /**
         * @param source the text of the file
         * @return the changed text
         * @throws IllegalArgumentException if the text to replace does not occur exactly once
         */
        String apply(String source) {
            var index = uniqueIndex(source, find);
            return source.substring(0, index) + replace + source.substring(index + find.length());
        }

        /**
         * @return the changed text of the file
         */
        String applied() {
            return apply(read(file));
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** A primitive written for these tests: its outcomes, its awaited event and its waivable gates. */
    static final class Declared<R extends Enum<R> & PrimitiveOutcome> implements Primitive<TestPrimitives.NoParams, R> {

        private final String id;
        private final Class<R> outcomeType;
        private final AwaitedEvent awaitedEvent;
        private final Set<String> waivableGates;

        Declared(String id, Class<R> outcomeType) {
            this(id, outcomeType, AwaitedEvent.NONE, Set.of());
        }

        Declared(String id, Class<R> outcomeType, AwaitedEvent awaitedEvent, Set<String> waivableGates) {
            this.id = id;
            this.outcomeType = outcomeType;
            this.awaitedEvent = awaitedEvent;
            this.waivableGates = waivableGates;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public Class<TestPrimitives.NoParams> parameterType() {
            return TestPrimitives.NoParams.class;
        }

        @Override
        public Class<R> outcomeType() {
            return outcomeType;
        }

        @Override
        public PrimitiveResult<R> execute(WorkflowExecutionContext context, TestPrimitives.NoParams parameters) {
            return new PrimitiveResult<>(outcomeType.getEnumConstants()[0], Map.of(), null);
        }

        @Override
        public AwaitedEvent awaitedEvent() {
            return awaitedEvent;
        }

        @Override
        public Set<String> waivableGates() {
            return waivableGates;
        }
    }

    enum ClassifyOutcome implements PrimitiveOutcome {
        PROCEED("proceed"), UNCLEAR("unclear");

        private final String wireName;

        ClassifyOutcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    enum LaneOutcome implements PrimitiveOutcome {
        DEEP("deep"), LIGHT("light"), LAND("land"), ADOPT("adopt");

        private final String wireName;

        LaneOutcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    enum GateOutcome implements PrimitiveOutcome {
        PASS("pass"), DEEP("deep");

        private final String wireName;

        GateOutcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    enum AnalyzeOutcome implements PrimitiveOutcome {
        CONFIDENT("confident"), LESSON("lesson");

        private final String wireName;

        AnalyzeOutcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    enum QgateOutcome implements PrimitiveOutcome {
        PASS("pass"), BLOCKING("blocking");

        private final String wireName;

        QgateOutcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    enum RouteOutcome implements PrimitiveOutcome {
        EXECUTE("execute");

        private final String wireName;

        RouteOutcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    enum NextTaskOutcome implements PrimitiveOutcome {
        NEXT_TASK("next_task"), DELIVERABLE_DONE("deliverable_done");

        private final String wireName;

        NextTaskOutcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    enum MergeOutcome implements PrimitiveOutcome {
        MERGED("merged", OutcomeClass.SUCCESS), PR_MERGED("pr_merged", OutcomeClass.SUCCESS),
        NOT_MERGED("not_merged", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        MergeOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    /** The outcomes of the merge barrier: the merge goes on, or it is left to the operator. */
    enum BarrierOutcome implements PrimitiveOutcome {
        PASS("pass"), PASS_HAND_BACK("pass_hand_back");

        private final String wireName;

        BarrierOutcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    enum DeliverOutcome implements PrimitiveOutcome {
        COMPLETED("completed"), HANDED_BACK("handed_back"), RETURNED("returned"), REENTRY("reentry");

        private final String wireName;

        DeliverOutcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    /** The outcomes of the sanity-check phase's bounded verdict: it passes or hands the plan back. */
    enum SanityOutcome implements PrimitiveOutcome {
        PASSED("passed", OutcomeClass.SUCCESS), HAND_BACK("hand_back", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        SanityOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    /** The outcomes of the return evaluation of a remediation decision. */
    enum DecisionOutcome implements PrimitiveOutcome {
        RETRY("retry", OutcomeClass.SUCCESS), FIX("fix", OutcomeClass.SUCCESS),
        LOOP_BACK("loop_back", OutcomeClass.SUCCESS), REQUEST_WAIVER("request_waiver", OutcomeClass.SUCCESS),
        INFEASIBLE("infeasible", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        DecisionOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    /** The outcomes of the return evaluation of a remediation merge-conflict decision. */
    enum MergeDecisionOutcome implements PrimitiveOutcome {
        RETRY("retry", OutcomeClass.SUCCESS), FIX("fix", OutcomeClass.SUCCESS),
        INFEASIBLE("infeasible", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        MergeDecisionOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    /** The outcomes of the budget re-check {@code remediation.check-budgets}, as the Unit Template names them. */
    enum BudgetOutcome implements PrimitiveOutcome {
        BUDGET_LEFT("budget_left", OutcomeClass.SUCCESS), EXHAUSTED_WAIT("exhausted_wait", OutcomeClass.SUCCESS),
        EXHAUSTED("exhausted", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        BudgetOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    enum ConservativeOutcome implements PrimitiveOutcome {
        RETRY("retry", OutcomeClass.SUCCESS), GIVE_UP("give_up", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        ConservativeOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    enum OfferOutcome implements PrimitiveOutcome {
        CHOICE("choice", OutcomeClass.SUCCESS), NONE("none", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        OfferOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    enum GatherOutcome implements PrimitiveOutcome {
        FINDINGS("findings"), ALL_WAIVED("all_waived"), CLEAN("clean");

        private final String wireName;

        GatherOutcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    enum WaiverWaitOutcome implements PrimitiveOutcome {
        WAIVED("waived", OutcomeClass.SUCCESS), RAISED("raised", OutcomeClass.SUCCESS),
        DECLINED("declined", OutcomeClass.FAILURE), CANCELLED("cancelled", OutcomeClass.FAILURE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        WaiverWaitOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    enum CommitOutcome implements PrimitiveOutcome {
        COMMITTED;

        @Override
        public String wireName() {
            return "committed";
        }

        @Override
        public OutcomeClass outcomeClass() {
            return OutcomeClass.SUCCESS;
        }
    }

    enum PushOutcome implements PrimitiveOutcome {
        PUSHED("pushed", OutcomeClass.SUCCESS), SKIPPED("skipped", OutcomeClass.SKIP),
        REJECTED("rejected", OutcomeClass.FAILURE), PUSH_STATE_UNKNOWN("push_state_unknown", OutcomeClass.INDETERMINATE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        PushOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }

    enum LeasePushOutcome implements PrimitiveOutcome {
        PUSHED("pushed", OutcomeClass.SUCCESS), PUSH_STATE_UNKNOWN("push_state_unknown", OutcomeClass.INDETERMINATE);

        private final String wireName;
        private final OutcomeClass outcomeClass;

        LeasePushOutcome(String wireName, OutcomeClass outcomeClass) {
            this.wireName = wireName;
            this.outcomeClass = outcomeClass;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        @Override
        public OutcomeClass outcomeClass() {
            return outcomeClass;
        }
    }
}
