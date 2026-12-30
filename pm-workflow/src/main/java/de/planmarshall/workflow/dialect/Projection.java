/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;


import org.jspecify.annotations.Nullable;

import de.cuioss.workflow.model.Act;
import de.cuioss.workflow.model.ActionCall;
import de.cuioss.workflow.model.ArgValue;
import de.cuioss.workflow.model.Bounds;
import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.Form;
import de.cuioss.workflow.model.Guard;
import de.cuioss.workflow.model.Location;
import de.cuioss.workflow.model.OutcomeClass;
import de.cuioss.workflow.model.ParameterDeclaration;
import de.cuioss.workflow.model.ParameterType;
import de.cuioss.workflow.model.Route;
import de.cuioss.workflow.model.State;
import de.cuioss.workflow.model.StateBody;
import de.cuioss.workflow.model.Unit;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.ConfigCondition;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.GuardExpr;
import de.planmarshall.workflow.ast.GuardSpec;
import de.planmarshall.workflow.ast.InstanceHeader;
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
import de.planmarshall.workflow.ast.TerminalOutcome;
import de.planmarshall.workflow.ast.UnitFrontmatter;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.ValueDeclaration;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.dsl.RefusalRule;

/**
 * Turns a unit the shared core read with the plan dialect into the tree of the product, the
 * {@link WorkflowDefinition} the parser of the product builds of the same text (PM-IMPL-5). It is a bridge: every
 * caller of the product still takes that tree, until each of them takes the unit of the core.
 * <p>
 * The projection walks the unit in the order of its text and raises the first {@link Refusal}. It decides what the
 * core leaves to the dialect and no clause can decide alone:
 * <ul>
 * <li><b>Order and number</b>: one {@code instance} line; {@code result} first, once and in a sub-workflow only; a
 * name declared once; {@code skill}, {@code facts} and {@code fills} in this order and once each; one
 * {@code depends_on_config} on the guard of a link.</li>
 * <li><b>Guards</b>: a route is guarded by {@code result.<field>} alone, optionally negated; a link by the keyword
 * atoms and predicates, without arguments.</li>
 * <li><b>Names</b>: an action is {@code <domain>.<name>} without arguments; a reference is {@code slot.<name>}; a
 * word the dialect reserves and the core admits is refused wherever the product refuses it.</li>
 * </ul>
 * Where the core keeps no place, or reads two texts alike, the text is read again: the name of a link parameter, the
 * keyword of an entry binding, the lines of {@code start} and of a call, a reserved word within a line, parentheses
 * around a route guard and an empty pair of parentheses after a name that takes no argument.
 */
final class Projection {

    private static final String EXPECTED_BUT_FOUND = TokenCursor.EXPECTED_BUT_FOUND;
    private static final String START_OR_ENTRY = "the 'start <state>' line or an 'entry <name> -> <state>' line";
    private static final String A_STATE_BODY = "a state body (auto, job, composite_job, call, question or link)";
    private static final String A_GUARD =
            "a guard (in_worktree, has_open_findings, all_tasks_completed or predicate:<primitive>)";
    private static final String SLOT_PREFIX = "slot.";
    private static final Pattern PARAM_NAME = Pattern.compile("[a-z][a-z0-9_]*");
    private static final Pattern SEGMENT = Pattern.compile("[a-z][a-z0-9-]*");
    private static final String UNEXPECTED_PARENTHESIS = "unexpected '(' at the end of the line";
    private static final String AN_ENUM_VALUE = "an enum value";
    private static final Pattern ROUTE_GUARD = Pattern.compile("^\\s*guard\\s+(?:not\\s+)?(\\S)");
    private static final Pattern RANGE = Pattern.compile("\\s*(0|[1-9]\\d*)\\s*\\.\\.\\s*(0|[1-9]\\d*)\\s*");
    private static final List<String> STATE_CLAUSE_ORDER = List.of(PlanClause.SKILL.keyword(),
            PlanClause.FACTS.keyword(), PlanClause.FILLS.keyword());

    private final Unit unit;
    private final String[] lines;
    private final UnitOrigin origin;

    private Projection(Unit unit, String text, UnitOrigin origin) {
        this.unit = unit;
        lines = text.split("\n", -1);
        this.origin = origin;
    }

    /**
     * Projects a unit.
     *
     * @param unit        the unit the core read
     * @param text        the text the unit was read from
     * @param frontmatter the frontmatter of the text, as the reader of the product read it
     * @param origin      whether the unit is a default or a project unit
     * @return the tree of the product
     * @throws Refusal for the first place at which the product refuses what the core admits
     */
    static WorkflowDefinition project(Unit unit, String text, UnitFrontmatter frontmatter, UnitOrigin origin) {
        return new Projection(unit, text, origin).definition(frontmatter);
    }

    private WorkflowDefinition definition(UnitFrontmatter frontmatter) {
        var id = name(unit.ref().id(), unit.location());
        var derivedFrom = derivedFrom(id);
        var instance = instance();
        var scope = WorkflowScope.valueOf(unit.scope().toUpperCase(Locale.ROOT));
        var header = new ArrayList<>(unit.header());
        @Nullable String resultSchema = null;
        if (scope == WorkflowScope.SUBWORKFLOW && !header.isEmpty()
                && header.getFirst().keyword().equals(PlanClause.RESULT.keyword())) {
            resultSchema = Clauses.result(header.removeFirst());
        }
        var declarations = new LinkedHashMap<String, ValueDeclaration>();
        var decisions = new LinkedHashMap<String, DecisionDeclaration>();
        for (var clause : header) {
            declaration(clause, declarations, decisions);
        }
        var entries = entryBindings();
        @Nullable String start = unit.entries().isEmpty() ? name(unit.start(), startLine()) : null;
        var migrations = new ArrayList<StateMigration>();
        for (var migration : unit.migrations()) {
            migrations.add(new StateMigration(name(migration.from(), migration.location()),
                    name(migration.to(), migration.location()), Clauses.location(migration.location())));
        }
        var states = new LinkedHashMap<String, StateNode>();
        for (var state : unit.states()) {
            states.put(state.id(), state(state));
        }
        return new WorkflowDefinition(frontmatter, id, unit.ref().version(), scope, resultSchema, instance,
                declarations, decisions, unit.format(), origin, derivedFrom, start, entries, migrations, states,
                Clauses.location(unit.location()));
    }

    private Map<String, Integer> derivedFrom(String id) {
        var clause = unit.headerLine();
        if (clause == null) {
            return Map.of();
        }
        var revision = Clauses.derivedFrom(clause);
        if (origin == UnitOrigin.DEFAULT) {
            throw refuse(RefusalRule.STRUCTURE, clause.location(),
                    "'derived_from' is admitted only in a project unit, but '%s' is parsed as a default unit"
                            .formatted(id));
        }
        return Map.of(id, revision);
    }

    private @Nullable InstanceHeader instance() {
        if (unit.verbatim().isEmpty()) {
            return null;
        }
        if (unit.verbatim().size() > 1) {
            var second = unit.verbatim().get(1);
            throw refuse(RefusalRule.MISSING_SCOPE, second.location(),
                    "the unit declares no scope clause; found '%s'".formatted(second.keyword()));
        }
        return Clauses.instance(unit.verbatim().getFirst());
    }

    private void declaration(Clause clause, Map<String, ValueDeclaration> declarations,
            Map<String, DecisionDeclaration> decisions) {
        if (clause.keyword().equals(PlanClause.DECLARE.keyword())) {
            var declared = Clauses.declare(clause);
            if (declarations.containsKey(declared.name().text())) {
                throw TokenCursor.refuse(RefusalRule.DUPLICATE_ID, declared.name(),
                        "the parameter '%s' is declared twice", declared.name().text());
            }
            declarations.put(declared.name().text(), declared.value());
        } else if (clause.keyword().equals(PlanClause.DECIDE.keyword())) {
            var decided = Clauses.decide(clause);
            if (decisions.containsKey(decided.kind().text())) {
                throw TokenCursor.refuse(RefusalRule.DUPLICATE_ID, decided.kind(),
                        "the decision kind '%s' is declared twice", decided.kind().text());
            }
            decisions.put(decided.kind().text(), decided.decision());
        } else {
            throw refuse(RefusalRule.STRUCTURE, clause.location(),
                    EXPECTED_BUT_FOUND.formatted(START_OR_ENTRY, clause.keyword()));
        }
    }

    /** Finds the line of the start state, which the core keeps no place for. */
    private Location startLine() {
        var last = unit.states().isEmpty() ? lines.length : unit.states().getFirst().location().line() - 1;
        for (var number = unit.location().line() + 1; number <= last; number++) {
            if (PlanUnitReader.startsWithWord(lines[number - 1], "start")) {
                return new Location(unit.location().resource(), number, 1);
            }
        }
        return unit.location();
    }

    /**
     * Refuses parentheses after a name that takes no argument: the core reads an empty pair as no argument, and the
     * product admits none.
     */
    private void noParenthesis(Location at, String written) {
        var line = lines[at.line() - 1];
        var start = line.indexOf(written, Math.max(0, at.column() - 1));
        if (start < 0) {
            return;
        }
        var next = start + written.length();
        while (next < line.length() && Character.isWhitespace(line.charAt(next))) {
            next++;
        }
        if (next < line.length() && line.charAt(next) == '(') {
            throw new Refusal(RefusalRule.STRUCTURE, at.line(), next + 1, UNEXPECTED_PARENTHESIS);
        }
    }

    private Map<String, WorkflowDefinition.EntryBinding> entryBindings() {
        var bindings = new LinkedHashMap<String, WorkflowDefinition.EntryBinding>();
        if (unit.entries().isEmpty()) {
            return bindings;
        }
        var places = new ArrayList<SourceLocation>();
        var last = unit.states().isEmpty() ? lines.length : unit.states().getFirst().location().line() - 1;
        for (var number = unit.location().line() + 1; number <= last; number++) {
            var line = lines[number - 1];
            var stripped = line.stripLeading();
            if (stripped.startsWith("entry") && !stripped.startsWith("entry_")
                    && (stripped.length() == 5 || Character.isWhitespace(stripped.charAt(5)))) {
                places.add(new SourceLocation(unit.location().resource(), number,
                        line.length() - stripped.length() + 1));
            }
        }
        var index = 0;
        for (var entry : unit.entries().entrySet()) {
            var place = index < places.size() ? places.get(index) : Clauses.location(unit.location());
            bindings.put(entry.getKey(), new WorkflowDefinition.EntryBinding(name(entry.getValue(),
                    new Location(unit.location().resource(), place.line(), place.column())), place));
            index++;
        }
        return bindings;
    }

    private StateNode state(State state) {
        @Nullable String skill = null;
        @Nullable String facts = null;
        StateNode.@Nullable Fills fills = null;
        var terminal = state.body() instanceof StateBody.Terminal;
        var rank = -1;
        for (var clause : state.clauses()) {
            var next = STATE_CLAUSE_ORDER.indexOf(clause.keyword());
            if (next <= rank) {
                throw refuse(RefusalRule.STRUCTURE, clause.location(),
                        EXPECTED_BUT_FOUND.formatted(terminal ? "a state" : A_STATE_BODY, clause.keyword()));
            }
            rank = next;
            switch (next) {
                case 0 -> skill = Clauses.skill(clause);
                case 1 -> facts = Clauses.facts(clause);
                default -> fills = Clauses.fills(clause);
            }
        }
        @Nullable TerminalOutcome outcome = null;
        if (state.body() instanceof StateBody.Terminal(var name, var outcomeClass)) {
            outcome = new TerminalOutcome(name(name, state.location()), outcomeClass(outcomeClass));
        }
        return new StateNode(name(state.id(), state.location()), outcome, skill, facts, fills, behavior(state),
                Clauses.location(state.location()));
    }

    private static de.planmarshall.core.spi.OutcomeClass outcomeClass(OutcomeClass outcomeClass) {
        return switch (outcomeClass) {
            case OutcomeClass.Core core -> de.planmarshall.core.spi.OutcomeClass.valueOf(core.name());
            case OutcomeClass.OfDialect(var word) ->
                de.planmarshall.core.spi.OutcomeClass.valueOf(word.toUpperCase(Locale.ROOT));
        };
    }

    private StateBehavior behavior(State state) {
        return switch (state.body()) {
            case StateBody.Terminal _ -> new StateBehavior.TerminalState();
            case StateBody.Auto(var action, var routes) ->
                new StateBehavior.AutoStep(primitiveId(action), transitions(routes));
            case StateBody.Call(var called, var entry, var args, var routes) -> {
                var at = callLine(state);
                yield new StateBehavior.SubWorkflowCall(name(called, at), entry, bindings(args, at),
                        transitions(routes));
            }
            case StateBody.Wait(var acts) -> new StateBehavior.InteractiveLinks(acts.stream().map(this::link).toList());
            case StateBody.Step step -> step(step);
        };
    }

    private StateBehavior step(StateBody.Step step) {
        if (step.kind().equals(PlanStepKind.Kind.MODEL_JOB.keyword())) {
            var head = Steps.modelJob(step);
            return new StateBehavior.ModelJob(head.entityKind(), head.roleName(), head.fanOutPrimitiveId(),
                    head.rolesPrimitiveId(), head.askForm(), head.consultRoles(), transitions(step.routes()));
        }
        if (step.kind().equals(PlanStepKind.Kind.QUESTION.keyword())) {
            return new StateBehavior.QuestionWait(Steps.question(step), transitions(step.routes()));
        }
        return new StateBehavior.JobStep(Steps.job(step),
                step.kind().equals(PlanStepKind.Kind.COMPOSITE_JOB.keyword()), transitions(step.routes()));
    }

    /** Finds the line of the call of a state, which the core keeps no place for. */
    private Location callLine(State state) {
        for (var number = state.location().line(); number <= Math.min(state.lastLine(), lines.length); number++) {
            var line = lines[number - 1];
            var stripped = line.stripLeading();
            if (PlanUnitReader.startsWithWord(line, "call")) {
                return new Location(state.location().resource(), number, line.length() - stripped.length() + 1);
            }
        }
        return state.location();
    }

    private Map<String, CallValue> bindings(Map<String, ArgValue> args, Location at) {
        var bindings = new LinkedHashMap<String, CallValue>();
        args.forEach((name, value) -> bindings.put(name(name, at), callValue(value, at)));
        return bindings;
    }

    private CallValue callValue(ArgValue value, Location at) {
        return switch (value) {
            case ArgValue.EnumValue(var word) -> new CallValue.EnumValue(word);
            case ArgValue.IntValue(var number) -> new CallValue.IntValue(number);
            case ArgValue.EnumList(var words) -> new CallValue.EnumList(words);
            case ArgValue.Reference(var reference) when reference.startsWith(SLOT_PREFIX)
                    && PARAM_NAME.matcher(reference.substring(SLOT_PREFIX.length())).matches() ->
                new CallValue.SlotRef(name(reference.substring(SLOT_PREFIX.length()), at));
            case ArgValue.Reference(var reference) -> throw refuse(RefusalRule.STRUCTURE, at,
                    EXPECTED_BUT_FOUND.formatted(AN_ENUM_VALUE, reference));
            case ArgValue.TextValue(var text) -> throw refuse(RefusalRule.STRUCTURE, at,
                    EXPECTED_BUT_FOUND.formatted(AN_ENUM_VALUE, text));
            case ArgValue.TextList _ -> throw refuse(RefusalRule.STRUCTURE, at,
                    EXPECTED_BUT_FOUND.formatted(AN_ENUM_VALUE, "a text"));
        };
    }

    private LinkSpec link(Act act) {
        var relation = LinkRelation.valueOf(act.relation().toUpperCase(Locale.ROOT));
        var params = new ArrayList<ParamSpec>();
        var from = 0;
        var line = lines[act.location().line() - 1];
        for (var parameter : act.parameters()) {
            var place = parameterPlace(line, parameter.name(), from);
            from = place + parameter.name().length();
            var at = new Location(act.location().resource(), act.location().line(), place + 1);
            params.add(new ParamSpec(name(parameter.name(), at), paramType(parameter, at), parameter.optional(),
                    Clauses.location(at)));
        }
        return new LinkSpec(relation, act.id(), act.form() == Form.SUBMIT ? LinkForm.SUBMIT : LinkForm.NOOP, params,
                act.guard() == null ? null : linkGuard(act.guard()),
                new LinkAction.ExecutePrimitive(primitiveId(act.action())), transitions(act.routes()),
                Clauses.location(act.location()));
    }

    /** Finds a parameter name on the line of its link, after the opening parenthesis and the names before it. */
    private static int parameterPlace(String line, String name, int from) {
        var start = Math.max(from, line.indexOf('(') + 1);
        var matcher = Pattern.compile("(?<![a-z0-9_])" + Pattern.quote(name) + "\\s*:").matcher(line);
        return matcher.find(start) ? matcher.start() : start;
    }

    private ParamType paramType(ParameterDeclaration parameter, Location at) {
        return switch (parameter.type()) {
            case ParameterType.ListType(var element) -> {
                if (element instanceof ParameterType.OfDialect(var word, var _) && "secret".equals(word)) {
                    throw refuse(RefusalRule.STRUCTURE, at,
                            "a secret is never the element of a list: 'list<secret>' is no type");
                }
                yield new ParamType.ListOf(scalar(element, at));
            }
            case ParameterType.Scalar scalar -> scalar(scalar, at);
        };
    }

    private ParamType scalar(ParameterType.Scalar type, Location at) {
        return switch (type) {
            case ParameterType.TextType(var bounds) -> new ParamType.Text(low(bounds, at), high(bounds));
            case ParameterType.IntType(var bounds) -> new ParamType.Int(low(bounds, at), high(bounds));
            case ParameterType.EnumType(var values) -> new ParamType.EnumOf(values);
            case ParameterType.OfDialect(var word, var argument) when "schema".equals(word) -> {
                if (argument == null || !SEGMENT.matcher(argument.strip()).matches()) {
                    throw refuse(RefusalRule.STRUCTURE, at, EXPECTED_BUT_FOUND.formatted("a schema name",
                            argument == null ? "" : argument));
                }
                yield new ParamType.SchemaRef(argument.strip());
            }
            case ParameterType.OfDialect(var _, var argument) -> {
                var bounds = secretBounds(argument, at);
                yield new ParamType.Secret(low(bounds, at), high(bounds));
            }
        };
    }

    private @Nullable Bounds secretBounds(@Nullable String argument, Location at) {
        if (argument == null) {
            return null;
        }
        var matcher = RANGE.matcher(argument);
        if (!matcher.matches()) {
            throw refuse(RefusalRule.STRUCTURE, at, EXPECTED_BUT_FOUND.formatted("an integer", argument));
        }
        try {
            return new Bounds(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
        } catch (IllegalArgumentException _) {
            throw refuse(RefusalRule.STRUCTURE, at, "the integer '%s' is out of range".formatted(argument));
        }
    }

    private @Nullable Integer low(@Nullable Bounds bounds, Location at) {
        if (bounds == null) {
            return null;
        }
        if (bounds.high() < 1) {
            throw refuse(RefusalRule.STRUCTURE, at,
                    EXPECTED_BUT_FOUND.formatted("a positive integer", bounds.high()));
        }
        return bounds.low();
    }

    private static @Nullable Integer high(@Nullable Bounds bounds) {
        return bounds == null ? null : bounds.high();
    }

    private GuardSpec linkGuard(Guard guard) {
        var expression = expression(guard.expression());
        var conditions = new ArrayList<ConfigCondition>();
        for (var index = 0; index < guard.clauses().size(); index++) {
            var clause = guard.clauses().get(index);
            if (index > 0) {
                throw refuse(RefusalRule.STRUCTURE, clause.location(), EXPECTED_BUT_FOUND
                        .formatted("the 'do <primitive>' action of the link", clause.keyword()));
            }
            conditions.addAll(Clauses.dependsOnConfig(clause));
        }
        return new GuardSpec(expression, conditions);
    }

    private GuardExpr expression(Guard.Expression expression) {
        return switch (expression) {
            case Guard.And(var terms) -> terms.stream().map(this::expression).reduce(GuardExpr.And::new).orElseThrow();
            case Guard.Or(var terms) -> terms.stream().map(this::expression).reduce(GuardExpr.Or::new).orElseThrow();
            case Guard.Not(var term) -> new GuardExpr.Not(expression(term));
            case Guard.Atom atom -> atom(atom);
        };
    }

    private GuardExpr atom(Guard.Atom atom) {
        if (atom.args().isEmpty()) {
            noParenthesis(atom.location(), atom.id());
        }
        if (!atom.args().isEmpty() || PlanAtom.RESULT.equals(atom.id())) {
            throw refuse(RefusalRule.STRUCTURE, atom.location(), EXPECTED_BUT_FOUND.formatted(A_GUARD, atom.id()));
        }
        return switch (atom.id()) {
            case PlanAtom.IN_WORKTREE -> new GuardExpr.InWorktree();
            case PlanAtom.HAS_OPEN_FINDINGS -> new GuardExpr.HasOpenFindings();
            case PlanAtom.ALL_TASKS_COMPLETED -> new GuardExpr.AllTasksCompleted();
            default -> new GuardExpr.CustomPredicate(primitiveId(atom.id(), atom.location()));
        };
    }

    private List<OutcomeTransition> transitions(List<Route> routes) {
        var transitions = new ArrayList<OutcomeTransition>();
        for (var route : routes) {
            var completions = new ArrayList<StepCompletion>();
            for (var clause : route.clauses()) {
                completions.add(Clauses.completes(clause));
            }
            transitions.add(new OutcomeTransition(name(route.outcome(), route.location()),
                    name(route.target(), route.location()), route.guard() == null ? null : resultGuard(route.guard()),
                    completions, Clauses.location(route.location())));
        }
        return transitions;
    }

    private ResultGuard resultGuard(Guard guard) {
        var negated = guard.expression() instanceof Guard.Not;
        var term = guard.expression() instanceof Guard.Not(var inner) ? inner : guard.expression();
        if (!(term instanceof Guard.Atom atom) || !PlanAtom.RESULT.equals(atom.id())) {
            throw refuse(RefusalRule.STRUCTURE, firstAtom(term).location(),
                    EXPECTED_BUT_FOUND.formatted("'result'", firstAtom(term).id()));
        }
        if (!guard.clauses().isEmpty()) {
            var clause = guard.clauses().getFirst();
            throw refuse(RefusalRule.STRUCTURE, clause.location(),
                    EXPECTED_BUT_FOUND.formatted("a state", clause.keyword()));
        }
        var written = ROUTE_GUARD.matcher(lines[atom.location().line() - 1]);
        if (written.find() && written.group(1).charAt(0) == '(') {
            throw new Refusal(RefusalRule.STRUCTURE, atom.location().line(), written.start(1) + 1,
                    EXPECTED_BUT_FOUND.formatted("'result'", "("));
        }
        var field = text(atom.args().get(PlanAtom.RESULT_FIELD));
        if (field == null || !PARAM_NAME.matcher(field).matches()) {
            throw refuse(RefusalRule.STRUCTURE, atom.location(),
                    EXPECTED_BUT_FOUND.formatted("a parameter name", field == null ? "" : field));
        }
        noParenthesis(atom.location(), "." + field);
        return new ResultGuard(name(field, atom.location()), negated);
    }

    private static Guard.Atom firstAtom(Guard.Expression expression) {
        return switch (expression) {
            case Guard.Atom atom -> atom;
            case Guard.Not(var term) -> firstAtom(term);
            case Guard.And(var terms) -> firstAtom(terms.getFirst());
            case Guard.Or(var terms) -> firstAtom(terms.getFirst());
        };
    }

    private static @Nullable String text(@Nullable ArgValue value) {
        return switch (value) {
            case ArgValue.EnumValue(var word) -> word;
            case ArgValue.TextValue(var word) -> word;
            case ArgValue.Reference(var word) -> word;
            case ArgValue.IntValue(var number) -> String.valueOf(number);
            case ArgValue.EnumList _, ArgValue.TextList _ -> null;
            case null -> null;
        };
    }

    private String primitiveId(ActionCall action) {
        if (!action.args().isEmpty()) {
            throw refuse(RefusalRule.STRUCTURE, action.location(), UNEXPECTED_PARENTHESIS);
        }
        noParenthesis(action.location(), action.id());
        return primitiveId(action.id(), action.location());
    }

    private String primitiveId(String id, Location at) {
        if (id.split("\\.", -1).length != 2) {
            throw refuse(RefusalRule.STRUCTURE, at,
                    EXPECTED_BUT_FOUND.formatted("a primitive identifier '<domain>.<name>'", id));
        }
        return name(id, at);
    }

    /** Refuses a name one of whose segments the dialect reserves and the core admits. */
    private String name(String value, Location at) {
        for (var segment : value.split("\\.", -1)) {
            if (ReservedKeywords.ALL.contains(segment)) {
                var line = lines[at.line() - 1];
                var matcher = Pattern.compile("(?<![a-z0-9_-])" + Pattern.quote(segment) + "(?![a-z0-9_-])")
                        .matcher(line);
                var column = matcher.find(Math.max(0, at.column() - 1)) ? matcher.start() + 1 : at.column();
                throw new Refusal(RefusalRule.RESERVED_KEYWORD, at.line(), column,
                        "'%s' is a reserved keyword and cannot be a name".formatted(segment));
            }
        }
        return value;
    }

    private static Refusal refuse(RefusalRule rule, Location at, String message) {
        return new Refusal(rule, at.line(), at.column(), message);
    }

}
