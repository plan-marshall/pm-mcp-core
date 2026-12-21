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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.id.RoleName;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The compiled declaration schemas of the units that declare parameters, and the check of a unit's {@code declare} and
 * {@code decide} lines against them (PM-IMPL-5, PM-WF-17, PM-WF-18, PM-WF-25).
 * <p>
 * A schema is the closed set of the names a unit declares, each with its type, its bounds and its shipped value. The
 * schemas exist for {@value #ADJUDICATION_UNIT} and {@value #REPLAN_UNIT}, which take a decision with declared
 * parameters, for {@value #FINALIZE_UNIT}, which declares the security severity cap table ({@value #SECURITY_SEVERITY_CAPS}),
 * and for the variants of the method and the asking axis, which declare their choices: the method variants
 * {@value #METHOD_TEST_FIRST} and {@value #METHOD_TESTS_AFTER} the {@value #ORDER} of a deliverable's tasks, the asking
 * variants {@value #ASK_EVERY_PHASE}, {@value #ASK_KEY_POINTS} and {@value #ASK_QUESTIONS_ONLY} the phases after
 * which the plan waits for the operator ({@value #WAIT_AFTER}), whether the outline is reviewed ({@value #OUTLINE_REVIEW}) and whether the
 * plan merges itself ({@value #SELF_MERGE}). A variant's choices are enumeration values and lists of them, never a
 * boolean value: {@code true} and {@code false} are the two values of an enumeration. A unit declares every name of its
 * schema exactly once, and a unit without a schema declares nothing. The integer bounds admit the shipped value and
 * stricter values only; an enumeration bound admits every value of its enumeration, so a designed variant may change
 * its choice. The unit {@value #ADJUDICATION_UNIT} alone also carries the {@code decide} lines: each of the closed decision
 * kinds ({@link DecisionDeclaration#DECISION_KINDS}, the one set the parser reads as well) at most once, {@code ask} or a quorum of {@value #MIN_QUORUM_ROLES} to {@value #MAX_QUORUM_ROLES} distinct
 * roles with a score of {@value #MIN_QUORUM_SCORE} to {@value #MAX_QUORUM_SCORE}.
 * <p>
 * A missing, unknown or ill-typed declaration, a value outside its bounds, a declaration in a unit without a schema,
 * a {@code decide} line outside {@value #ADJUDICATION_UNIT}, and a quorum outside its bounds each yield a
 * {@link Finding} with the code {@value #DECLARATION_INVALID}, the file, the line and the bound. A finding names the
 * line of the offending {@code declare} or {@code decide} line; a missing declaration, which has no line, names the
 * line of the unit header. The parser already refuses a name or a decision kind declared twice and a decision kind
 * outside the closed set. The check lives beside the invariants because {@link InvariantId#INV_ADJ_1} and
 * {@link InvariantId#INV_REPLAN_1} use it, and the loader of the project units calls it.
 *
 * @since 0.1
 */
@UtilityClass
public final class DeclarationBounds {

    /** The code of every finding of this check. */
    public static final String DECLARATION_INVALID = "declaration_invalid";

    /** The adjudication unit, which carries the decision declarations. */
    public static final String ADJUDICATION_UNIT = "adjudicate.decisions";

    /** The re-planning unit. */
    public static final String REPLAN_UNIT = "replan";

    /** The finalize phase unit, which declares the security severity cap table. */
    public static final String FINALIZE_UNIT = "phase-6-finalize";

    /** The method variant that runs each deliverable's testing tasks before its implementing ones. */
    public static final String METHOD_TEST_FIRST = "method.test-first";

    /** The method variant that runs each deliverable's testing tasks after its implementing ones. */
    public static final String METHOD_TESTS_AFTER = "method.tests-after";

    /** The asking variant that waits after every phase but the outline, reviews the outline and does not merge. */
    public static final String ASK_EVERY_PHASE = "ask.every-phase";

    /** The asking variant that waits at no phase boundary, reviews the outline and does not merge. */
    public static final String ASK_KEY_POINTS = "ask.key-points";

    /** The asking variant that waits at no phase boundary, reviews no outline and merges by itself. */
    public static final String ASK_QUESTIONS_ONLY = "ask.questions-only";

    /** The declaration of a method variant: the order of a deliverable's testing and implementing tasks. */
    public static final String ORDER = "order";

    /** The declaration of an asking variant: the phases after which the plan waits for the operator. */
    public static final String WAIT_AFTER = "wait_after";

    /** The declaration of an asking variant: whether the outline is reviewed. */
    public static final String OUTLINE_REVIEW = "outline_review";

    /** The declaration of an asking variant: whether the plan merges itself. */
    public static final String SELF_MERGE = "self_merge";

    /** The declaration of the finalize phase unit: the security severity cap table. */
    public static final String SECURITY_SEVERITY_CAPS = "security_severity_caps";

    /** The shipped security severity cap table (Phase Workflows § Security Audit Calibration, item 3). */
    private static final List<String> SHIPPED_SECURITY_SEVERITY_CAPS = List.of(
            "evidence_level-reasoned-major",
            "privileges_required-low-major",
            "privileges_required-high-minor",
            "attacker_position-adjacent-major",
            "attacker_position-local-major",
            "attacker_position-trusted_operator-minor");

    /** The values of {@value #ORDER}. */
    private static final EnumOf TASK_ORDERS = new EnumOf(List.of("tests_first", "tests_after"));

    /** The phases {@value #WAIT_AFTER} lists from. */
    private static final EnumListOf WAIT_PHASES = new EnumListOf(List.of("init", "refine", "outline", "plan",
            "execute"));

    /** The yes of a yes-or-no choice. */
    private static final String YES = "true";

    /** The no of a yes-or-no choice. */
    private static final String NO = "false";

    /** The two values of a yes-or-no choice, an enumeration and never a boolean value. */
    private static final EnumOf YES_OR_NO = new EnumOf(List.of(YES, NO));

    /** The fewest roles of a quorum. */
    public static final int MIN_QUORUM_ROLES = 1;

    /** The most roles of a quorum. */
    public static final int MAX_QUORUM_ROLES = 3;

    /** The lowest score of a quorum. */
    public static final int MIN_QUORUM_SCORE = 50;

    /** The highest score of a quorum. */
    public static final int MAX_QUORUM_SCORE = 100;

    /** The declaration of the adjudication unit that carries the calibration level. */
    public static final String MAX_FALSE_AUTO_PERCENT = "max_false_auto_percent";

    /** The lowest calibration level an adjudication unit may declare. */
    public static final int MIN_MAX_FALSE_AUTO_PERCENT = 0;

    /** The highest calibration level an adjudication unit may declare. */
    public static final int MAX_MAX_FALSE_AUTO_PERCENT = 10;

    /** The shipped calibration level of the adjudication unit. */
    public static final int SHIPPED_MAX_FALSE_AUTO_PERCENT = 5;

    private static final String QUORUM_BOUND = "quorum of %d to %d distinct roles with a score of %d to %d"
            .formatted(MIN_QUORUM_ROLES, MAX_QUORUM_ROLES, MIN_QUORUM_SCORE, MAX_QUORUM_SCORE);

    private static final Map<String, List<Declaration>> SCHEMAS = Map.of(
            ADJUDICATION_UNIT, List.of(
                    new Declaration("vote_wait_seconds", new IntRange(60, 1800), new CallValue.IntValue(900)),
                    new Declaration(MAX_FALSE_AUTO_PERCENT,
                            new IntRange(MIN_MAX_FALSE_AUTO_PERCENT, MAX_MAX_FALSE_AUTO_PERCENT),
                            new CallValue.IntValue(SHIPPED_MAX_FALSE_AUTO_PERCENT)),
                    new Declaration("kind_recipe_candidate", new DecisionKind(), new CallValue.EnumValue("approach")),
                    new Declaration("kind_outline_review", new DecisionKind(), new CallValue.EnumValue("scope"))),
            REPLAN_UNIT, List.of(
                    new Declaration("replan_budget", new IntRange(0, 5), new CallValue.IntValue(3)),
                    new Declaration("conflict_min_files", new IntRange(1, 50), new CallValue.IntValue(10)),
                    new Declaration("prerequisite_wait_seconds", new IntRange(3600, 604800),
                            new CallValue.IntValue(604800))),
            FINALIZE_UNIT, List.of(
                    new Declaration(SECURITY_SEVERITY_CAPS, new CapTable(),
                            new CallValue.EnumList(SHIPPED_SECURITY_SEVERITY_CAPS))),
            METHOD_TEST_FIRST, methodSchema("tests_first"),
            METHOD_TESTS_AFTER, methodSchema("tests_after"),
            ASK_EVERY_PHASE, askingSchema(List.of("init", "refine", "plan", "execute"), YES, NO),
            ASK_KEY_POINTS, askingSchema(List.of(), YES, NO),
            ASK_QUESTIONS_ONLY, askingSchema(List.of(), NO, YES));

    private static List<Declaration> methodSchema(String order) {
        return List.of(new Declaration(ORDER, TASK_ORDERS, new CallValue.EnumValue(order)));
    }

    private static List<Declaration> askingSchema(List<String> waitAfter, String outlineReview, String selfMerge) {
        return List.of(new Declaration(WAIT_AFTER, WAIT_PHASES, new CallValue.EnumList(waitAfter)),
                new Declaration(OUTLINE_REVIEW, YES_OR_NO, new CallValue.EnumValue(outlineReview)),
                new Declaration(SELF_MERGE, YES_OR_NO, new CallValue.EnumValue(selfMerge)));
    }

    /**
     * @param unitId the identifier of a unit
     * @return the declarations of the unit's compiled schema in schema order; empty when the unit has no schema
     */
    public static Optional<List<Declaration>> schema(String unitId) {
        return Optional.ofNullable(SCHEMAS.get(unitId));
    }

    /**
     * @return the identifiers of the units that have a compiled declaration schema, sorted by identifier
     */
    public static List<String> schemaUnitIds() {
        return SCHEMAS.keySet().stream().sorted().toList();
    }

    /**
     * Checks the {@code declare} and {@code decide} lines of a unit against the compiled schema of its identifier.
     *
     * @param unit the unit
     * @return every finding, the {@code declare} lines first in schema order, then the {@code decide} lines in
     *         declaration order; empty when the unit's declarations lie within their bounds
     * @throws NullPointerException if the unit is {@code null}
     */
    public static List<Finding> check(WorkflowDefinition unit) {
        Objects.requireNonNull(unit, "unit");
        var findings = new ArrayList<Finding>();
        var schema = SCHEMAS.get(unit.id());
        if (schema == null) {
            unit.declarations().forEach((name, declaration) -> findings.add(Finding.builder()
                    .name(name)
                    .location(declaration.location())
                    .bound("no declaration schema")
                    .message("the unit '%s' has no declaration schema, so it declares no '%s'"
                            .formatted(unit.id(), name))
                    .build()));
        } else {
            checkDeclarations(unit, schema, findings);
        }
        checkDecisions(unit, findings);
        return List.copyOf(findings);
    }

    private static void checkDeclarations(WorkflowDefinition unit, List<Declaration> schema, List<Finding> findings) {
        var known = new HashSet<String>();
        for (var declaration : schema) {
            known.add(declaration.name());
            var bound = declaration.bound().describe();
            var declared = unit.declarations().get(declaration.name());
            if (declared == null) {
                findings.add(Finding.builder()
                        .name(declaration.name())
                        .location(unit.location())
                        .bound(bound)
                        .message("the unit '%s' does not declare '%s'".formatted(unit.id(), declaration.name()))
                        .build());
            } else if (!declaration.bound().admits(declared.value())) {
                findings.add(Finding.builder()
                        .name(declaration.name())
                        .location(declared.location())
                        .bound(bound)
                        .message("the value %s of '%s' lies outside %s".formatted(describe(declared.value()),
                                declaration.name(), bound))
                        .build());
            }
        }
        unit.declarations().forEach((name, declared) -> {
            if (!known.contains(name)) {
                findings.add(Finding.builder()
                        .name(name)
                        .location(declared.location())
                        .bound("the schema of '%s'".formatted(unit.id()))
                        .message("'%s' is not a declaration of the schema of '%s'".formatted(name, unit.id()))
                        .build());
            }
        });
    }

    private static void checkDecisions(WorkflowDefinition unit, List<Finding> findings) {
        for (var entry : unit.decisions().entrySet()) {
            var location = entry.getValue().location();
            var name = "decide " + entry.getKey();
            if (!ADJUDICATION_UNIT.equals(unit.id())) {
                findings.add(Finding.builder()
                        .name(name)
                        .location(location)
                        .bound("decide lines only in " + ADJUDICATION_UNIT)
                        .message("the unit '%s' carries the decision declaration '%s'".formatted(unit.id(),
                                entry.getKey()))
                        .build());
                continue;
            }
            if (!DecisionDeclaration.DECISION_KINDS.contains(entry.getKey())) {
                findings.add(Finding.builder()
                        .name(name)
                        .location(location)
                        .bound("a decision kind of " + DecisionDeclaration.DECISION_KINDS)
                        .message("'%s' is not a decision kind".formatted(entry.getKey()))
                        .build());
            }
            if (entry.getValue() instanceof DecisionDeclaration.Quorum quorum) {
                checkQuorum(name, location, quorum, findings);
            }
        }
    }

    private static void checkQuorum(String name, SourceLocation location, DecisionDeclaration.Quorum quorum,
            List<Finding> findings) {
        var roles = quorum.roles();
        if (roles.size() < MIN_QUORUM_ROLES || roles.size() > MAX_QUORUM_ROLES) {
            findings.add(Finding.builder()
                    .name(name)
                    .location(location)
                    .bound(QUORUM_BOUND)
                    .message("the quorum lists %d roles".formatted(roles.size()))
                    .build());
        }
        if (new HashSet<>(roles).size() != roles.size()) {
            findings.add(Finding.builder()
                    .name(name)
                    .location(location)
                    .bound(QUORUM_BOUND)
                    .message("the quorum lists a role twice: " + roles)
                    .build());
        }
        for (var role : roles) {
            if (!RoleName.matches(role)) {
                findings.add(Finding.builder()
                        .name(name)
                        .location(location)
                        .bound(QUORUM_BOUND)
                        .message("the quorum lists '%s', which is not a role name".formatted(role))
                        .build());
            }
        }
        if (quorum.score() < MIN_QUORUM_SCORE || quorum.score() > MAX_QUORUM_SCORE) {
            findings.add(Finding.builder()
                    .name(name)
                    .location(location)
                    .bound(QUORUM_BOUND)
                    .message("the quorum's score %d lies outside %d to %d".formatted(quorum.score(), MIN_QUORUM_SCORE,
                            MAX_QUORUM_SCORE))
                    .build());
        }
    }

    private static String describe(CallValue value) {
        return switch (value) {
            case CallValue.IntValue(var number) -> Integer.toString(number);
            case CallValue.EnumValue(var text) -> "'%s'".formatted(text);
            case CallValue.EnumList(var values) -> values.toString();
            case CallValue.SlotRef(var name) -> "slot." + name;
        };
    }

    /**
     * The type and the bounds of a declared value.
     */
    public sealed interface Bound permits IntRange, DecisionKind, EnumOf, EnumListOf, CapTable {

        /**
         * @param value a declared value
         * @return {@code true} when the value has the bound's type and lies within it
         */
        boolean admits(CallValue value);

        /**
         * @return the bound as it is named in a finding, for example {@code int[60..1800]}
         */
        String describe();
    }

    /**
     * An integer from {@code min} to {@code max}, both included.
     *
     * @param min the least value
     * @param max the greatest value
     */
    public record IntRange(int min, int max) implements Bound {

        @Override
        public boolean admits(CallValue value) {
            return value instanceof CallValue.IntValue(var number) && number >= min && number <= max;
        }

        @Override
        public String describe() {
            return "int[%d..%d]".formatted(min, max);
        }
    }

    /**
     * One of the closed decision kinds ({@link DecisionDeclaration#DECISION_KINDS}), the set the parser admits on a
     * {@code decide} line.
     */
    public record DecisionKind() implements Bound {

        @Override
        public boolean admits(CallValue value) {
            return value instanceof CallValue.EnumValue(var kind) && DecisionDeclaration.DECISION_KINDS.contains(kind);
        }

        @Override
        public String describe() {
            return "enum[%s]".formatted(String.join("|", DecisionDeclaration.DECISION_KINDS));
        }
    }

    /**
     * One value of a closed enumeration.
     *
     * @param values the values of the enumeration, in their declared order
     */
    public record EnumOf(List<String> values) implements Bound {

        /**
         * Copies the values into an unmodifiable list.
         *
         * @param values the values of the enumeration
         * @throws NullPointerException if the list or a value is {@code null}
         */
        public EnumOf {
            values = List.copyOf(values);
        }

        @Override
        public boolean admits(CallValue value) {
            return value instanceof CallValue.EnumValue(var text) && values.contains(text);
        }

        @Override
        public String describe() {
            return "enum[%s]".formatted(String.join("|", values));
        }
    }

    /**
     * A list of distinct values of a closed enumeration, the empty list among them.
     *
     * @param values the values of the enumeration, in their declared order
     */
    public record EnumListOf(List<String> values) implements Bound {

        /**
         * Copies the values into an unmodifiable list.
         *
         * @param values the values of the enumeration
         * @throws NullPointerException if the list or a value is {@code null}
         */
        public EnumListOf {
            values = List.copyOf(values);
        }

        @Override
        public boolean admits(CallValue value) {
            return value instanceof CallValue.EnumList(var listed) && values.containsAll(listed);
        }

        @Override
        public String describe() {
            return "list<enum[%s]>".formatted(String.join("|", values));
        }
    }

    /**
     * A list of security severity cap rows (Phase Workflows § Security Audit Calibration, item 3): every element names a
     * field of the {@code security} object, one of its values and a value of the severity enumeration, in the form
     * {@code <field>-<value>-<severity>}. The list holds at most one cap per condition, so a condition carries one
     * highest severity; an empty list removes every cap. A row outside the closed fields and values, a severity outside
     * the severity enumeration, a malformed or repeated condition and a value that is no list are refused.
     *
     * @since 0.1
     */
    public record CapTable() implements Bound {

        @Override
        public boolean admits(CallValue value) {
            if (!(value instanceof CallValue.EnumList(var tokens))) {
                return false;
            }
            var conditions = new HashSet<String>();
            for (var token : tokens) {
                var cap = SecurityCalibration.Cap.parse(token);
                if (cap.isEmpty()) {
                    return false;
                }
                if (!conditions.add(cap.get().field() + "-" + cap.get().value())) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public String describe() {
            return "cap-table[<field>-<value>-<severity>]";
        }
    }

    /**
     * One declaration of a schema.
     *
     * @param name    the name the unit declares
     * @param bound   its type and bounds
     * @param shipped the value of the default unit
     */
    public record Declaration(String name, Bound bound, CallValue shipped) {

        /**
         * Refuses a missing component.
         *
         * @param name    the name the unit declares
         * @param bound   its type and bounds
         * @param shipped the value of the default unit
         * @throws NullPointerException if a component is {@code null}
         */
        public Declaration {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(bound, "bound");
            Objects.requireNonNull(shipped, "shipped");
        }
    }

    /**
     * One finding {@value DeclarationBounds#DECLARATION_INVALID}, a value and never an exception.
     *
     * @param name     the declared name, or {@code decide <kind>} for a decision declaration
     * @param location the file and the line of the offending {@code declare} or {@code decide} line; of the unit
     *                 header for a missing declaration
     * @param bound    the bound the declaration violates
     * @param message  what is wrong
     */
    @Builder
    public record Finding(String name, SourceLocation location, String bound, String message) {

        /**
         * Refuses a missing component.
         *
         * @param name     the declared name
         * @param location the file and the line
         * @param bound    the bound
         * @param message  what is wrong
         * @throws NullPointerException if a component is {@code null}
         */
        public Finding {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(location, "location");
            Objects.requireNonNull(bound, "bound");
            Objects.requireNonNull(message, "message");
        }

        /**
         * @return {@value DeclarationBounds#DECLARATION_INVALID}, the code of every finding of the check
         */
        public String code() {
            return DECLARATION_INVALID;
        }
    }
}
