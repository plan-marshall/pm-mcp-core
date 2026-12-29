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
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.check.BindingCheck;
import de.planmarshall.workflow.verify.check.CallContractCheck;
import de.planmarshall.workflow.verify.check.CallGraphCheck;
import de.planmarshall.workflow.verify.check.CheckContext;
import de.planmarshall.workflow.verify.check.CycleBoundCheck;
import de.planmarshall.workflow.verify.check.Findings;
import de.planmarshall.workflow.verify.check.GateProducerCheck;
import de.planmarshall.workflow.verify.check.LeafTaskCheck;
import de.planmarshall.workflow.verify.check.LinkFormCheck;
import de.planmarshall.workflow.verify.check.OperatorLinksCheck;
import de.planmarshall.workflow.verify.check.OutcomeClassCheck;
import de.planmarshall.workflow.verify.check.OutcomeCoverageCheck;
import de.planmarshall.workflow.verify.check.PlanBindingCheck;
import de.planmarshall.workflow.verify.check.PlanCallContractCheck;
import de.planmarshall.workflow.verify.check.PlanCycleCheck;
import de.planmarshall.workflow.verify.check.PlanExemptions;
import de.planmarshall.workflow.verify.check.PlanLinkCheck;
import de.planmarshall.workflow.verify.check.PlanOutcomeCoverageCheck;
import de.planmarshall.workflow.verify.check.PlanStepCompletionCheck;
import de.planmarshall.workflow.verify.check.PlanStructureCheck;
import de.planmarshall.workflow.verify.check.PlanVocabulary;
import de.planmarshall.workflow.verify.check.ReleasedStateCheck;
import de.planmarshall.workflow.verify.check.RuleCheck;
import de.planmarshall.workflow.verify.check.StructureCheck;

/**
 * The static verifier of one workflow unit (PM-IMPL-5, PM-TEST-3): it runs every check of {@link VerificationRule}
 * over a parsed {@link WorkflowDefinition} and returns every violation it finds as a value.
 * <p>
 * The verifier reads nothing on its own: the primitives a unit may name come from the {@link PrimitiveRegistry} and
 * the released state names from the baseline its caller passes. No check stops at the first violation, so the result
 * lists all of them, ordered by the declaration order of their state and then by rule.
 * <p>
 * Each rule is a {@link RuleCheck} of its own in {@code de.planmarshall.workflow.verify.check}, and a rule that mixes what
 * holds for every workflow with what holds for a plan is two of them, a general one and a plan one. The verifier holds
 * the list and runs it in one fixed order: the order in which the rules were first reached when they were methods of
 * this class, the general part of a rule before its plan part. A check writes its findings and reads those of no
 * other (ADR 057).
 * <p>
 * Reachability is graph reachability over every transition, from the start state or from every entry-bound state.
 * <p>
 * The interface rules compare the unit with the entries, the exits and the type its frontmatter declares: rule 1 the
 * start state and the entry bindings, rule 2 the terminals and the exits, rule 3 that a unit with entries returns and
 * only such a unit is called, rule 4 that every exit is reached from an entry, rule 5 the entry a call names, and rule
 * 6 the row of the type ({@link VerificationRule#TYPE_FITS}). The call contract of Rule 6 reads the exits the callee
 * declares. The textual checks of the entry lines, a start beside an entry line and an entry bound twice, are the
 * parser's, and no rule repeats them.
 *
 * @since 0.1
 */
public final class WorkflowValidator {

    /**
     * What a unit may read, the registries the static reads of Rule 1 and the configuration reachability of Rule 3
     * are held against.
     *
     * @param configKeys the keys of the closed configuration a unit may read
     * @param factKinds  the closed fact kinds a unit may read
     * @since 0.1
     */
    public record Reads(ConfigKeyRegistry configKeys, FactKindRegistry factKinds) {

        /**
         * Refuses a missing registry.
         *
         * @param configKeys the keys of the closed configuration a unit may read
         * @param factKinds  the closed fact kinds a unit may read
         * @throws NullPointerException if a registry is {@code null}
         */
        public Reads {
            Objects.requireNonNull(configKeys, "configKeys");
            Objects.requireNonNull(factKinds, "factKinds");
        }

        /**
         * @return the reads of a verifier without a configuration and without fact kinds: both registries empty
         */
        public static Reads none() {
            return new Reads(ConfigKeyRegistry.empty(), FactKindRegistry.empty());
        }
    }

    private final List<RuleCheck> checks;

    /**
     * @param registry       the primitives a unit may name
     * @param releasedStates the state names of earlier releases, in the order they are reported
     * @throws NullPointerException if an argument or a released state name is {@code null}
     */
    public WorkflowValidator(PrimitiveRegistry registry, Collection<String> releasedStates) {
        this(registry, releasedStates, EntityKindRegistry.defaults(), QuestionClassRegistry.defaults(),
                SchemaRegistry.defaults(), WorkflowCatalog.empty());
    }

    /**
     * @param registry        the primitives a unit may name
     * @param releasedStates  the state names of earlier releases, in the order they are reported
     * @param entityKinds     the registered entity kinds
     * @param questionClasses the registered question classes
     * @param schemas         the registered named parameter schemas
     * @throws NullPointerException if an argument or a released state name is {@code null}
     */
    public WorkflowValidator(PrimitiveRegistry registry, Collection<String> releasedStates,
            EntityKindRegistry entityKinds, QuestionClassRegistry questionClasses, SchemaRegistry schemas) {
        this(registry, releasedStates, entityKinds, questionClasses, schemas, WorkflowCatalog.empty());
    }

    /**
     * @param registry        the primitives a unit may name
     * @param releasedStates  the state names of earlier releases, in the order they are reported
     * @param entityKinds     the registered entity kinds
     * @param questionClasses the registered question classes
     * @param schemas         the registered named parameter schemas
     * @param catalog         the registered sub-workflow catalog
     * @throws NullPointerException if an argument or a released state name is {@code null}
     */
    public WorkflowValidator(PrimitiveRegistry registry, Collection<String> releasedStates,
            EntityKindRegistry entityKinds, QuestionClassRegistry questionClasses, SchemaRegistry schemas,
            WorkflowCatalog catalog) {
        this(registry, releasedStates, entityKinds, questionClasses, schemas, catalog, Reads.none());
    }

    /**
     * @param registry        the primitives a unit may name
     * @param releasedStates  the state names of earlier releases, in the order they are reported
     * @param entityKinds     the registered entity kinds
     * @param questionClasses the registered question classes
     * @param schemas         the registered named parameter schemas
     * @param catalog         the registered sub-workflow catalog
     * @param reads           what a unit may read: the keys of the closed configuration and the closed fact kinds
     * @throws NullPointerException if an argument or a released state name is {@code null}
     */
    public WorkflowValidator(PrimitiveRegistry registry, Collection<String> releasedStates,
            EntityKindRegistry entityKinds, QuestionClassRegistry questionClasses, SchemaRegistry schemas,
            WorkflowCatalog catalog, Reads reads) {
        Objects.requireNonNull(registry, "registry");
        var released = List.copyOf(new LinkedHashSet<>(List.copyOf(releasedStates)));
        Objects.requireNonNull(entityKinds, "entityKinds");
        Objects.requireNonNull(questionClasses, "questionClasses");
        Objects.requireNonNull(schemas, "schemas");
        Objects.requireNonNull(catalog, "catalog");
        Objects.requireNonNull(reads, "reads");
        var configKeys = reads.configKeys();
        var factKinds = reads.factKinds();
        var exemptions = new PlanExemptions(catalog);
        this.checks = List.of(
                new BindingCheck(registry, schemas),
                new PlanBindingCheck(registry, entityKinds, questionClasses, catalog, configKeys, factKinds),
                new StructureCheck(exemptions),
                new PlanStructureCheck(),
                new LeafTaskCheck(),
                new OutcomeCoverageCheck(registry),
                new PlanOutcomeCoverageCheck(registry, entityKinds, questionClasses, catalog),
                new LinkFormCheck(),
                new PlanLinkCheck(entityKinds),
                new CallContractCheck(catalog, exemptions),
                new PlanCallContractCheck(catalog),
                new CallGraphCheck(catalog),
                new GateProducerCheck(registry),
                new OutcomeClassCheck(registry, entityKinds, catalog),
                new PlanStepCompletionCheck(registry, entityKinds, catalog),
                new OperatorLinksCheck(entityKinds, catalog),
                new CycleBoundCheck(),
                new PlanCycleCheck(registry, entityKinds),
                new ConfigReachabilityCheck(configKeys, PlanVocabulary.ABORT_TERMINALS),
                new ReleasedStateCheck(released));
    }

    /**
     * @return the checks of the verifier, in the order it runs them
     */
    List<RuleCheck> checks() {
        return checks;
    }

    /**
     * Runs every check over the unit.
     *
     * @param definition the parsed unit
     * @return every violation of the unit; {@link VerificationResult#passed()} when there is none
     * @throws NullPointerException if the definition is {@code null}
     */
    public VerificationResult verify(WorkflowDefinition definition) {
        return verify(definition, Map.of());
    }

    /**
     * Runs every check over a composed plan instance version, whose composition pruned states with a prune record.
     * Pruning removes a state and every transition into it; an outcome whose transitions all led into a state pruned
     * with a prune record of the closed reason set is settled by that record, and Rule 2 counts it as routed. Every
     * other unrouted outcome is refused as by {@link #verify(WorkflowDefinition)}, so a transition into a state
     * removed without a prune record is still refused.
     *
     * @param definition     the composed version
     * @param settledByPrune by state id, the outcomes of an auto or job state whose transitions led into a state the
     *                       composition pruned with a prune record; empty for a unit no composition pruned
     * @return every violation of the unit; {@link VerificationResult#passed()} when there is none
     * @throws NullPointerException if an argument is {@code null}
     */
    public VerificationResult verify(WorkflowDefinition definition, Map<String, Set<String>> settledByPrune) {
        return run(checks, definition, settledByPrune);
    }

    /**
     * Runs a list of checks over one unit, each into the same findings, and orders what they found.
     *
     * @param checks         the checks, in the order they run
     * @param definition     the unit
     * @param settledByPrune by state id, the outcomes a prune record of the composition settles
     * @return every finding of the checks
     * @throws NullPointerException if an argument is {@code null}
     */
    static VerificationResult run(List<RuleCheck> checks, WorkflowDefinition definition,
            Map<String, Set<String>> settledByPrune) {
        Objects.requireNonNull(definition, "definition");
        Objects.requireNonNull(settledByPrune, "settledByPrune");
        var context = new CheckContext(definition, UnitGraph.of(definition), settledByPrune);
        var collected = new Collected();
        for (var check : checks) {
            check.check(context, collected);
        }
        return new VerificationResult(ordered(definition, collected.violations),
                ordered(definition, collected.advisories));
    }

    /** What the checks of one verification wrote; only the verifier reads it. */
    private static final class Collected implements Findings {

        private final List<Violation> violations = new ArrayList<>();

        private final List<Violation> advisories = new ArrayList<>();

        @Override
        public void add(Violation violation) {
            violations.add(violation);
        }

        @Override
        public void advise(Violation advisory) {
            advisories.add(advisory);
        }
    }

    /**
     * Orders the violations by the declaration order of their state, released names after every state, and within a
     * state by rule; the sort is stable, so violations of one state and rule keep the order they were found in.
     */
    private static List<Violation> ordered(WorkflowDefinition definition, List<Violation> violations) {
        Map<String, Integer> declarationIndex = new HashMap<>();
        for (var stateId : definition.states().keySet()) {
            declarationIndex.put(stateId, declarationIndex.size());
        }
        var afterEveryState = declarationIndex.size();
        var sorted = new ArrayList<>(violations);
        sorted.sort(Comparator
                .comparingInt((Violation violation) -> Optional.ofNullable(declarationIndex.get(violation.stateId()))
                        .orElse(afterEveryState))
                .thenComparing(Violation::rule));
        return sorted;
    }
}
