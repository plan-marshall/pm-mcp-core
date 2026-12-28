/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dsl;

/**
 * The closed table of the grammar keywords and clauses of the workflow language (Workflow DSL § Grammar): one entry
 * per designer-facing statement or clause keyword with a template of its source form. The parser reads its statement
 * keyword constants from this table; its switch dispatch matches the same keyword text as compile-time literals
 * because Java switch labels require constants. The process designer's catalogue generates the keyword building blocks
 * from {@link #values()}, and every offered template is validated through the parser and verifier, so the catalogue
 * offers exactly what validation accepts.
 * <p>
 * A template contains the clause keyword and its placeholders in braces; the catalogue substitutes the values the
 * running assembly supplies (a primitive id, a role name, an entry) for the placeholders.
 *
 * @since 0.1
 */
public enum GrammarClause {

    /** The unit header: {@code workflow <unit_id> version <n> format <n>}. */
    WORKFLOW("workflow", "workflow {unit} version {version} format {format}", "the unit header"),

    /** The optional {@code derived_from <n>} clause of a project unit header. */
    DERIVED_FROM("derived_from", "derived_from {revision}", "the revision a project copy derives from"),

    /** The scope clause. */
    SCOPE("scope", "scope {scope}", "the scope the unit runs in"),

    /** The result schema declaration of a sub-workflow. */
    RESULT("result", "result schema[{schema}]", "the result schema of a sub-workflow"),

    /** The declaration of a bounded unit parameter. */
    DECLARE("declare", "declare {declaration_name} = {declaration_value}", "a declaration of the unit"),

    /** The decision declaration of the adjudication unit. */
    DECIDE("decide", "decide {decision_kind} -> {decision_mode}", "a decision kind of the adjudication unit"),

    /** A quorum decision declaration. */
    QUORUM("quorum", "decide {decision_kind} -> quorum({role}, {role_two}, {score})",
            "a quorum decision of the adjudication unit"),

    /** The start state of a unit without entries. */
    START("start", "start {start_state}", "the start state of a unit without entries"),

    /** The binding of a declared entry to a state. */
    ENTRY("entry", "entry {entry_name} -> {entry_state}", "the binding of a declared entry"),

    /** The migration of a released state name. */
    MIGRATE("migrate", "migrate {old_state} -> {new_state}", "the migration of a released state name"),

    /** A state declaration. */
    STATE("state", "state {state}", "a state declaration"),

    /** The terminal outcome and class of a terminal state. */
    TERMINAL("terminal", "terminal {outcome} {outcome_class}", "the outcome and class of a terminal state"),

    /** The skill clause of a state. */
    SKILL("skill", "skill pm /{skill}", "the skill clause of a state"),

    /** The facts clause of a state. */
    FACTS("facts", "facts {primitive}", "the facts clause of a state"),

    /** The fills clause of a state. */
    FILLS("fills", "fills slot.{slot} from {parameter}", "the fills clause of a state"),

    /** The auto state body. */
    AUTO("auto", "auto {primitive}", "the body of an auto state"),

    /** The job state body. */
    JOB("job", "job {primitive}", "the body of a job state"),

    /** The composite job state body. */
    COMPOSITE_JOB("composite_job", "composite_job {primitive}", "the body of a composite job state"),

    /** The call state body. */
    CALL("call", "call {unit} entry {entry_name}", "the body of a call state"),

    /** The question wait state body. */
    QUESTION("question", "question {question_class}", "the body of a question state"),

    /** A declared link of a resting state. */
    LINK("link", "link {relation} {link_id} ()", "a link clause of a resting state"),

    /** The guard of a link or transition. */
    GUARD("guard", "guard {guard}", "the guard of a link"),

    /** The configuration a guard needs: each key with the value under which the guard is active. */
    DEPENDS_ON_CONFIG("depends_on_config", "depends_on_config [{configuration_key}={configuration_value}]",
            "the configuration keys a guard depends on, each with the value it needs"),

    /** The action of a link. */
    DO("do", "do {primitive}", "the action of a link"),

    /** The model task state body. */
    LLM("llm", "job llm {entity_kind} role {role}", "the body of a model task state"),

    /** The fan-out clause of a model task state. */
    EACH("each", "each {primitive}", "the fan-out clause of a model task state"),

    /** The consultation clause of a model task state. */
    CONSULT("consult", "consult role {role}", "a consult clause of a model task state"),

    /** The asking form of a model task state. */
    ASK("ask", "ask", "the asking form of a model task state"),

    /** The fresh asking form of a model task state. */
    FRESH("fresh", "ask fresh", "the fresh asking form of a model task state"),

    /** The completion of a finalize step on a transition. */
    COMPLETES("completes", "completes {step} as {status}", "a step completion on a transition"),

    /** The conjunction of two guard expressions. */
    AND("and", "{left} and {right}", "the conjunction of two guard expressions"),

    /** The disjunction of two guard expressions. */
    OR("or", "{left} or {right}", "the disjunction of two guard expressions"),

    /** The negation of a guard expression. */
    NOT("not", "not {guard}", "the negation of a guard expression");

    private final String keyword;
    private final String template;
    private final String description;

    GrammarClause(String keyword, String template, String description) {
        this.keyword = keyword;
        this.template = template;
        this.description = description;
    }

    /**
     * @return the keyword the parser admits
     */
    public String keyword() {
        return keyword;
    }

    /**
     * @return the template of the clause, placeholders included
     */
    public String template() {
        return template;
    }

    /**
     * @return what the clause writes
     */
    public String description() {
        return description;
    }
}
