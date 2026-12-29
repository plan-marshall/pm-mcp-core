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
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import de.cuioss.workflow.model.StateBody;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.dsl.RefusalRule;
import lombok.Builder;
import lombok.experimental.UtilityClass;

/**
 * The decoders of the step kinds of the plan dialect: each reads the tokens and the clauses the shared core keeps of
 * one step into what the tree of the product holds for the state body, or raises a {@link Refusal} (PM-IMPL-5).
 */
@UtilityClass
class Steps {

    private static final Set<String> QUESTION_CLASSES = Arrays.stream(QuestionRecord.QuestionClass.values())
            .map(value -> value.name().toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
    private static final String EACH = "each";

    /** What the line and the clauses of a {@code job llm} step say. */
    @Builder
    record ModelJobHead(String entityKind, @Nullable String roleName, @Nullable String fanOutPrimitiveId,
            @Nullable String rolesPrimitiveId, StateBehavior.AskForm askForm, List<String> consultRoles) {
    }

    /** Reads the primitive of a {@code job} or {@code composite_job} step, which carries no clause. */
    static String job(StateBody.Step step) {
        var line = TokenCursor.of(step);
        var primitive = line.primitiveId();
        line.expectEnd();
        refuseClauses(step);
        return primitive;
    }

    /** Reads a {@code job llm} step with its {@code consult} clauses. */
    static ModelJobHead modelJob(StateBody.Step step) {
        var line = TokenCursor.of(step);
        var entityKind = line.checkedIdentifier("an entity kind");
        line.expect("role");
        @Nullable String roleName = null;
        @Nullable String fanOut = null;
        @Nullable String roles = null;
        if (line.consumeIf(EACH)) {
            roles = line.primitiveId();
        } else {
            roleName = line.roleName();
            if (line.consumeIf(EACH)) {
                fanOut = line.primitiveId();
            }
        }
        var askForm = StateBehavior.AskForm.NONE;
        if (line.consumeIf("ask")) {
            askForm = line.consumeIf("fresh") ? StateBehavior.AskForm.ASK_FRESH : StateBehavior.AskForm.ASK;
        }
        line.expectEnd();
        var consult = new ArrayList<String>();
        for (var clause : step.clauses()) {
            consult.add(Clauses.consult(clause));
        }
        return ModelJobHead.builder().entityKind(entityKind).roleName(roleName).fanOutPrimitiveId(fanOut)
                .rolesPrimitiveId(roles).askForm(askForm).consultRoles(consult).build();
    }

    /** Reads the question class of a {@code question} step, which carries no clause. */
    static String question(StateBody.Step step) {
        var line = TokenCursor.of(step);
        var questionClass = line.next("a question class");
        if (!TokenCursor.isIdent(questionClass) || !QUESTION_CLASSES.contains(questionClass.text())) {
            throw TokenCursor.refuse(RefusalRule.STRUCTURE, questionClass, TokenCursor.EXPECTED_BUT_FOUND,
                    "a question class", questionClass.text());
        }
        line.expectEnd();
        refuseClauses(step);
        return questionClass.text();
    }

    private static void refuseClauses(StateBody.Step step) {
        if (!step.clauses().isEmpty()) {
            var clause = step.clauses().getFirst();
            throw new Refusal(RefusalRule.STRUCTURE, clause.location().line(), clause.location().column(),
                    TokenCursor.EXPECTED_BUT_FOUND.formatted("an outcome transition '<outcome> -> <state>'",
                            clause.keyword()));
        }
    }
}
