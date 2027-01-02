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
import java.util.Comparator;
import java.util.List;


import lombok.experimental.UtilityClass;

import de.cuioss.workflow.model.Act;
import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.Field;
import de.cuioss.workflow.model.Guard;
import de.cuioss.workflow.model.Route;
import de.cuioss.workflow.model.State;
import de.cuioss.workflow.model.StateBody;
import de.cuioss.workflow.model.Unit;

/**
 * Brings a unit of the shared core into the canonical order of the workflow language of the product, so that the
 * printer of the core writes the text the printer of the product writes (PM-IMPL-5).
 * <p>
 * The core prints a unit in the order of its text; the printer of the product prints it in grammar order. Three things
 * can stand in another order in a text the product admits:
 * <ul>
 * <li><b>Frontmatter fields</b> are sorted by the field table of the product; the fields of one group (an entry with
 * its description, an input with its type) keep the order of the text.</li>
 * <li><b>Header clauses</b>: {@code result}, then every {@code declare}, then every {@code decide}.</li>
 * <li><b>Guards</b>: a guard whose first term is a guard of the same operator is written without the parentheses
 * around that term, because the tree of the product does not keep them.</li>
 * </ul>
 */
@UtilityClass
class Canonical {

    private static final List<List<String>> FIELD_GROUPS = List.of(List.of("name"), List.of("description"),
            List.of("type"), List.of("icon"), List.of("entry", "entry_description"),
            List.of("exit", "exit_description"), List.of("reads_config"), List.of("reads_fact"),
            List.of("input", "input_type", "input_default", "input_fallback", "input_description"),
            List.of("slot", "slot_type", "slot_description"), List.of("modification_date"), List.of("version"),
            List.of("author"), List.of("signature"));

    private static final List<String> HEADER_ORDER = List.of(PlanClause.RESULT.keyword(),
            PlanClause.DECLARE.keyword(), PlanClause.DECIDE.keyword());

    static Unit of(Unit unit) {
        var frontmatter = new ArrayList<>(unit.frontmatter());
        frontmatter.sort(Comparator.comparingInt(Canonical::groupOf));
        var header = new ArrayList<>(unit.header());
        header.sort(Comparator.comparingInt((Clause clause) -> HEADER_ORDER.indexOf(clause.keyword())));
        var states = unit.states().stream().map(Canonical::state).toList();
        return new Unit(unit.ref(), unit.format(), unit.headerLine(), unit.verbatim(), unit.scope(), unit.type(),
                frontmatter, header, unit.inputs(), unit.entries(), unit.exits(), unit.start(), states,
                unit.migrations(), unit.location(), unit.startsAt());
    }

    private static int groupOf(Field field) {
        for (var group = 0; group < FIELD_GROUPS.size(); group++) {
            if (FIELD_GROUPS.get(group).contains(field.key())) {
                return group;
            }
        }
        return FIELD_GROUPS.size();
    }

    private static State state(State state) {
        var body = switch (state.body()) {
            case StateBody.Wait(var acts) -> new StateBody.Wait(acts.stream().map(Canonical::act).toList());
            case StateBody.Auto(var action, var routes) -> new StateBody.Auto(action, routes(routes));
            case StateBody.Call(var unit, var entry, var args, var routes) ->
                new StateBody.Call(unit, entry, args, routes(routes));
            case StateBody.Step(var kind, var tokens, var clauses, var routes, var location) ->
                new StateBody.Step(kind, tokens, clauses, routes(routes), location);
            case StateBody.Terminal terminal -> terminal;
        };
        return new State(state.id(), body, state.clauses(), state.location(), state.lastLine());
    }

    private static Act act(Act act) {
        return new Act(act.relation(), act.form(), act.id(), act.parameters(),
                act.guard() == null ? null : guard(act.guard()), act.action(), routes(act.routes()), act.clauses(),
                act.location());
    }

    private static List<Route> routes(List<Route> routes) {
        return routes.stream().map(route -> new Route(route.outcome(), route.target(),
                route.guard() == null ? null : guard(route.guard()), route.clauses(), route.location())).toList();
    }

    private static Guard guard(Guard guard) {
        return new Guard(expression(guard.expression()), guard.clauses());
    }

    private static Guard.Expression expression(Guard.Expression expression) {
        return switch (expression) {
            case Guard.And(var terms) -> {
                var flat = terms(terms);
                yield new Guard.And(flat.getFirst() instanceof Guard.And(var inner) ? joined(inner, flat) : flat);
            }
            case Guard.Or(var terms) -> {
                var flat = terms(terms);
                yield new Guard.Or(flat.getFirst() instanceof Guard.Or(var inner) ? joined(inner, flat) : flat);
            }
            case Guard.Not(var term) -> new Guard.Not(expression(term));
            case Guard.Atom atom -> atom;
        };
    }

    private static List<Guard.Expression> terms(List<Guard.Expression> terms) {
        return terms.stream().map(Canonical::expression).toList();
    }

    private static List<Guard.Expression> joined(List<Guard.Expression> inner, List<Guard.Expression> outer) {
        var all = new ArrayList<>(inner);
        all.addAll(outer.subList(1, outer.size()));
        return all;
    }
}
