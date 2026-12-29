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
import java.util.HashSet;
import java.util.List;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.Location;
import de.cuioss.workflow.model.Token;
import de.planmarshall.workflow.ast.ConfigCondition;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.InstanceHeader;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.StepCompletion;
import de.planmarshall.workflow.ast.StepCompletionStatus;
import de.planmarshall.workflow.ast.ValueDeclaration;
import de.planmarshall.workflow.dsl.InstanceHeaderReader;
import de.planmarshall.workflow.dsl.RefusalRule;

/**
 * The decoders of the clauses of the plan dialect: each reads the tokens the shared core keeps of one clause into the
 * value the tree of the product holds for it, or raises a {@link Refusal} (PM-IMPL-5).
 * <p>
 * A decoder is the one owner of what its clause may write. The check of the clause ({@link PlanClause}) runs it and
 * drops the value; the projection runs it again and keeps the value. What holds between clauses (an order, a name
 * declared twice) is not decided here but by the reader, which sees them all.
 */
@UtilityClass
class Clauses {

    private static final Set<String> DECISION_KINDS = Set.copyOf(DecisionDeclaration.DECISION_KINDS);
    private static final String COLON = ":";

    /** A {@code declare} line: the token of the declared name and the value with the place of the keyword. */
    record Declared(Token name, ValueDeclaration value) {
    }

    /** A {@code decide} line: the token of the decision kind and how the kind is decided. */
    record Decided(Token kind, DecisionDeclaration decision) {
    }

    static SourceLocation location(Location location) {
        return new SourceLocation(location.resource(), location.line(), location.column());
    }

    static Declared declare(Clause clause) {
        var line = TokenCursor.of(clause);
        var name = line.paramName();
        line.expect("=");
        var value = new ValueDeclaration(line.callValue(), location(clause.location()));
        line.expectEnd();
        return new Declared(name, value);
    }

    static Decided decide(Clause clause) {
        var line = TokenCursor.of(clause);
        var kind = line.next("a decision kind");
        if (!TokenCursor.isIdent(kind) || !DECISION_KINDS.contains(kind.text())) {
            throw TokenCursor.refuse(RefusalRule.STRUCTURE, kind, TokenCursor.EXPECTED_BUT_FOUND, "a decision kind",
                    kind.text());
        }
        line.expect("->");
        var decision = decision(line, location(clause.location()));
        line.expectEnd();
        return new Decided(kind, decision);
    }

    private static DecisionDeclaration decision(TokenCursor line, SourceLocation location) {
        var mode = line.next("'ask' or 'quorum'");
        if ("ask".equals(mode.text())) {
            return new DecisionDeclaration.Ask(location);
        }
        if (!"quorum".equals(mode.text())) {
            throw TokenCursor.refuse(RefusalRule.STRUCTURE, mode, TokenCursor.EXPECTED_BUT_FOUND, "'ask' or 'quorum'",
                    mode.text());
        }
        line.expect("(");
        var roles = new ArrayList<String>();
        roles.add(line.roleName());
        line.expect(",");
        while (!line.hasNext() || TokenCursor.kindOf(line.peek().text()) != TokenCursor.Kind.INT) {
            roles.add(line.roleName());
            line.expect(",");
        }
        var score = line.positiveInt();
        line.expect(")");
        return new DecisionDeclaration.Quorum(roles, score, location);
    }

    static String result(Clause clause) {
        var line = TokenCursor.of(clause);
        line.expect("schema");
        line.expect("[");
        var schema = line.segment("a schema name");
        line.expect("]");
        line.expectEnd();
        return schema;
    }

    static InstanceHeader instance(Clause clause) {
        if (clause.tokens().isEmpty() || !clause.tokens().getFirst().text().startsWith("{")) {
            throw new Refusal(RefusalRule.INSTANCE_HEADER, clause.location().line(), clause.location().column(),
                    "the instance line carries no JSON object");
        }
        var json = clause.tokens().getFirst();
        try {
            return InstanceHeaderReader.read(json.text());
        } catch (InstanceHeaderReader.HeaderRefusal refusal) {
            var column = json.location().column() + refusal.column().orElse(1) - 1;
            throw new Refusal(RefusalRule.INSTANCE_HEADER, json.location().line(), column, refusal.getMessage());
        }
    }

    static int derivedFrom(Clause clause) {
        var line = TokenCursor.of(clause);
        var revision = line.positiveInt();
        line.expectEnd();
        return revision;
    }

    static String skill(Clause clause) {
        var line = TokenCursor.of(clause);
        line.expect("pm");
        var path = new StringBuilder("pm");
        do {
            line.expect("/");
            path.append('/').append(line.identifier("a segment of the skill path").text());
        } while (line.hasNext() && "/".equals(line.peek().text()));
        line.expectEnd();
        return path.toString();
    }

    static String facts(Clause clause) {
        var line = TokenCursor.of(clause);
        var primitive = line.primitiveId();
        line.expectEnd();
        return primitive;
    }

    static StateNode.Fills fills(Clause clause) {
        var line = TokenCursor.of(clause);
        line.expect("slot");
        line.expect(".");
        var slot = line.paramName();
        line.expect("from");
        var from = line.paramName();
        line.expectEnd();
        return new StateNode.Fills(slot.text(), from.text());
    }

    static StepCompletion completes(Clause clause) {
        var line = TokenCursor.of(clause);
        var step = line.segment("a step segment") + COLON;
        line.expect(COLON);
        step += line.segment("a step segment");
        line.expect("as");
        var status = line.keyword(StepCompletionStatus.class, "a step completion");
        line.expectEnd();
        return new StepCompletion(step, status, location(clause.location()));
    }

    static List<ConfigCondition> dependsOnConfig(Clause clause) {
        var line = TokenCursor.of(clause);
        line.expect("[");
        var conditions = new ArrayList<ConfigCondition>();
        var keys = new HashSet<String>();
        do {
            conditions.add(configCondition(line, keys));
        } while (line.consumeIf(","));
        line.expect("]");
        line.expectEnd();
        return conditions;
    }

    private static ConfigCondition configCondition(TokenCursor line, Set<String> seen) {
        var first = line.next("a configuration key");
        var key = line.configKey(first);
        if (!line.hasNext() || !"=".equals(line.peek().text())) {
            throw TokenCursor.refuse(RefusalRule.STRUCTURE, first,
                    "the configuration key '%s' names no value; an entry of depends_on_config is key=value", key);
        }
        line.expect("=");
        var value = line.configValue();
        if (!seen.add(key)) {
            throw TokenCursor.refuse(RefusalRule.STRUCTURE, first,
                    "the configuration key '%s' is named twice in one depends_on_config clause", key);
        }
        return new ConfigCondition(key, value);
    }

    static String consult(Clause clause) {
        var line = TokenCursor.of(clause);
        line.expect("role");
        var role = line.roleName();
        line.expectEnd();
        return role;
    }
}
