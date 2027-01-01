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

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.StateBody;
import de.cuioss.workflow.spi.Spelling;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.ConfigCondition;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.StateBehavior;

/**
 * The canonical spelling of the plan dialect for the tokens the shared core keeps and does not read: the tokens of a
 * clause, those of the body of a step kind, and the argument of a type of the dialect (PM-IMPL-5). It writes them as
 * {@link de.planmarshall.workflow.dsl.WorkflowPrinter} writes them, so that two texts that differ in blanks alone print
 * as one text and have one digest.
 * <p>
 * The implementation holds no state and checks nothing: the core checks nothing of what a {@link Spelling} answers, so
 * a text outside the grammar of the plan dialect falls back to the tokens as they were read.
 *
 * @since 0.1
 */
final class PlanSpelling implements Spelling {

    /** The spelling of the plan dialect. */
    static final Spelling INSTANCE = new PlanSpelling();

    private static final String LIST_SEPARATOR = ", ";
    private static final Pattern RANGE = Pattern.compile("\\s*(\\d+)\\s*\\.\\.\\s*(\\d+)\\s*");
    private static final String SCHEMA = "schema";

    private PlanSpelling() {
    }

    @Override
    public Optional<String> clause(Clause clause) {
        try {
            return switch (clause.keyword()) {
                case "derived_from" -> Optional.of(String.valueOf(Clauses.derivedFrom(clause)));
                case "instance" -> clause.tokens().isEmpty()
                        ? Optional.empty() : Optional.of(clause.tokens().getFirst().text());
                case "result" -> Optional.of("schema[" + Clauses.result(clause) + "]");
                case "declare" -> declared(clause);
                case "decide" -> decided(clause);
                case "skill" -> Optional.of(Clauses.skill(clause));
                case "facts" -> Optional.of(Clauses.facts(clause));
                case "fills" -> filled(clause);
                case "completes" -> completed(clause);
                case "depends_on_config" -> config(clause);
                case "consult" -> Optional.of("role " + Clauses.consult(clause));
                default -> Optional.empty();
            };
        } catch (Refusal _) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<String> step(StateBody.Step step) {
        try {
            return switch (step.kind()) {
                case "job", "composite_job" -> Optional.of(Steps.job(step));
                case "job llm" -> Optional.of(modelJob(step));
                case "question" -> Optional.of(Steps.question(step));
                default -> Optional.empty();
            };
        } catch (Refusal _) {
            return Optional.empty();
        }
    }

    @Override
    public String typeArgument(String word, String argument) {
        if (SCHEMA.equals(word)) {
            return argument.strip();
        }
        var range = RANGE.matcher(argument);
        return range.matches() ? range.group(1) + ".." + range.group(2) : argument;
    }

    private static Optional<String> declared(Clause clause) {
        var declared = Clauses.declare(clause);
        return Optional.of(declared.name().text() + " = " + value(declared.value().value()));
    }

    private static Optional<String> decided(Clause clause) {
        var decided = Clauses.decide(clause);
        return Optional.of(decided.kind().text() + " -> " + decision(decided.decision()));
    }

    private static Optional<String> filled(Clause clause) {
        var fills = Clauses.fills(clause);
        return Optional.of("slot." + fills.slotName() + " from " + fills.fromParam());
    }

    private static Optional<String> completed(Clause clause) {
        var completion = Clauses.completes(clause);
        return Optional.of(completion.stepId() + " as " + completion.status().name().toLowerCase(Locale.ROOT));
    }

    private static Optional<String> config(Clause clause) {
        var conditions = Clauses.dependsOnConfig(clause);
        return Optional.of("[" + conditions.stream().map(PlanSpelling::condition)
                .collect(Collectors.joining(LIST_SEPARATOR)) + "]");
    }

    private static String condition(ConfigCondition condition) {
        return condition.key() + "=" + condition.value();
    }

    private static String modelJob(StateBody.Step step) {
        var head = Steps.modelJob(step);
        var text = new StringBuilder(head.entityKind()).append(" role");
        if (head.roleName() != null) {
            text.append(' ').append(head.roleName());
        }
        if (head.fanOutPrimitiveId() != null) {
            text.append(" each ").append(head.fanOutPrimitiveId());
        }
        if (head.rolesPrimitiveId() != null) {
            text.append(" each ").append(head.rolesPrimitiveId());
        }
        if (head.askForm() != StateBehavior.AskForm.NONE) {
            text.append(' ').append(head.askForm().sourceText());
        }
        return text.toString();
    }

    private static String decision(DecisionDeclaration decision) {
        return switch (decision) {
            case DecisionDeclaration.Ask _ -> "ask";
            case DecisionDeclaration.Quorum(var roles, var score, _) ->
                "quorum(" + String.join(LIST_SEPARATOR, roles) + LIST_SEPARATOR + score + ")";
        };
    }

    private static String value(CallValue value) {
        return switch (value) {
            case CallValue.EnumValue(var word) -> word;
            case CallValue.IntValue(var number) -> String.valueOf(number);
            case CallValue.EnumList(var values) -> "[" + String.join(LIST_SEPARATOR, values) + "]";
            case CallValue.SlotRef(var name) -> "slot." + name;
        };
    }
}
