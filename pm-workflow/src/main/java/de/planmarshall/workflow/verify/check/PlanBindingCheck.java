/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify.check;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.spi.PrimitiveOutcome;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.workflow.ast.InputDecl;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.ReservedKeywords;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.verify.ConfigKeyRegistry;
import de.planmarshall.workflow.verify.EntityKindRegistry;
import de.planmarshall.workflow.verify.FactKindRegistry;
import de.planmarshall.workflow.verify.QuestionClassRegistry;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.Violation;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * Rule 1, the plan part: the entity kind and the roles of a model job, the class of a question, the configuration keys
 * and fact kinds a unit reads with the fallbacks of its inputs, and the job-starting outcomes of a primitive that
 * enqueues a job.
 *
 * @since 0.1
 */
public final class PlanBindingCheck implements RuleCheck {

    private static final Set<VerificationRule> RULES = Set.of(VerificationRule.ENTITY_KIND_BINDING,
            VerificationRule.ROLE_NAME_GRAMMAR, VerificationRule.QUESTION_CLASS_BINDING,
            VerificationRule.CONFIG_KEY_BINDING, VerificationRule.FACT_KIND_BINDING,
            VerificationRule.INPUT_DECLARATION, VerificationRule.JOB_STARTING_OUTCOME);

    private final PrimitiveRegistry registry;

    private final EntityKindRegistry entityKinds;

    private final QuestionClassRegistry questionClasses;

    private final WorkflowCatalog catalog;

    private final ConfigKeyRegistry configKeys;

    private final FactKindRegistry factKinds;

    /**
     * @param registry        the primitives a unit may name
     * @param entityKinds     the registered entity kinds
     * @param questionClasses the registered question classes
     * @param catalog         the registered sub-workflow catalog
     * @param configKeys      the keys of the closed configuration a unit may read
     * @param factKinds       the closed fact kinds a unit may read
     */
    public PlanBindingCheck(PrimitiveRegistry registry, EntityKindRegistry entityKinds,
            QuestionClassRegistry questionClasses, WorkflowCatalog catalog, ConfigKeyRegistry configKeys,
            FactKindRegistry factKinds) {
        this.registry = registry;
        this.entityKinds = entityKinds;
        this.questionClasses = questionClasses;
        this.catalog = catalog;
        this.configKeys = configKeys;
        this.factKinds = factKinds;
    }

    @Override
    public int specificationRule() {
        return 1;
    }

    @Override
    public CheckPart part() {
        return CheckPart.PLAN;
    }

    @Override
    public Set<VerificationRule> rules() {
        return RULES;
    }

    @Override
    public void check(CheckContext context, Findings findings) {
        var definition = context.definition();
        checkDeclaredReads(definition, findings);
        for (var state : definition.states().values()) {
            if (state.behavior() instanceof StateBehavior.ModelJob modelJob) {
                checkModelJobBinding(definition, state, modelJob, findings);
            } else if (state.behavior() instanceof StateBehavior.QuestionWait question) {
                checkQuestionBinding(state, question, findings);
            }
            checkJobStartingOutcomes(definition, state, findings);
        }
    }

    private static final Set<String> RESERVED_KEYWORDS = ReservedKeywords.ALL;

    /**
     * Rule 1, the static reads: every {@code reads_config} key names a key of the closed configuration and no
     * {@code derived.} fact, every {@code reads_fact} names a known kind, and every input names none of the fact kinds
     * the unit reads and takes its fallback from a key the unit reads whose domain is assignable to the input type. The
     * registries are arguments of the verifier; the empty ones refuse every key and kind, so a unit that declares a read
     * fails closed. A value declared twice is the reader's refusal, which reports the line and the column; this check
     * does not repeat it (one owner per refusal).
     */
    private void checkDeclaredReads(WorkflowDefinition definition, Findings findings) {
        var frontmatter = definition.frontmatter();
        var stateId = Units.unitStateId(definition);
        var location = frontmatter.location();
        var readFacts = frontmatter.readsFact();
        for (var key : frontmatter.readsConfig()) {
            if ("derived".equals(key) || key.startsWith("derived.")) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.CONFIG_KEY_BINDING)
                        .stateId(stateId)
                        .location(location)
                        .message("the reads_config key '%s' names a derived fact; declare it with 'reads_fact'"
                                .formatted(key))
                        .build());
            } else if (!configKeys.contains(key)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.CONFIG_KEY_BINDING)
                        .stateId(stateId)
                        .location(location)
                        .message("the reads_config key '%s' is not a key of the closed configuration".formatted(key))
                        .build());
            }
        }
        for (var kind : readFacts) {
            if (!factKinds.contains(kind)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.FACT_KIND_BINDING)
                        .stateId(stateId)
                        .location(location)
                        .message("the reads_fact kind '%s' is not a known fact kind".formatted(kind))
                        .build());
            }
        }
        for (var input : frontmatter.inputs()) {
            if (readFacts.contains(input.name())) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.INPUT_DECLARATION)
                        .stateId(stateId)
                        .location(input.location())
                        .message("the input '%s' shadows the fact kind the unit reads".formatted(input.name()))
                        .build());
            }
            checkInputFallback(definition, input, stateId, findings);
        }
    }

    /**
     * Rule 1, an input fallback: the key is one the unit reads, its domain is assignable to the input type, and an input
     * with neither a default nor the optional form (so the fallback is its only source) needs a key with a compiled
     * default, so the fallback never leaves the input without a value.
     */
    private void checkInputFallback(WorkflowDefinition definition, InputDecl input, String stateId,
            Findings findings) {
        var fallback = input.fallback();
        if (fallback == null) {
            return;
        }
        if (!definition.frontmatter().readsConfig().contains(fallback)) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.INPUT_DECLARATION)
                    .stateId(stateId)
                    .location(input.location())
                    .message("the input_fallback '%s' of the input '%s' is not listed in reads_config"
                            .formatted(fallback, input.name()))
                    .build());
            return;
        }
        var key = configKeys.find(fallback);
        if (key.isEmpty()) {
            return;
        }
        if (!ConfigKeyRegistry.assignable(input.type(), key.get().domain())) {
            var domain = key.get().domain();
            findings.add(Violation.builder()
                    .rule(VerificationRule.INPUT_DECLARATION)
                    .stateId(stateId)
                    .location(input.location())
                    .message("the domain %s of the input_fallback '%s' of the input '%s' is not assignable to its type %s"
                            .formatted(domain == null ? "no closed input type" : domain.sourceText(), fallback,
                                    input.name(), input.type().sourceText()))
                    .build());
        }
        if (!input.optional() && input.defaultValue() == null && !key.get().compiledDefault()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.INPUT_DECLARATION)
                    .stateId(stateId)
                    .location(input.location())
                    .message("the input '%s' falls back to the configuration key '%s', which has no compiled default"
                            .formatted(input.name(), fallback) + " and no input_default")
                    .build());
        }
    }

    private void checkModelJobBinding(WorkflowDefinition definition, StateNode state, StateBehavior.ModelJob modelJob,
            Findings findings) {
        var entityKindOpt = entityKinds.find(modelJob.entityKind());
        if (entityKindOpt.isEmpty()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.ENTITY_KIND_BINDING)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the entity kind '%s' of the state '%s' is not registered"
                            .formatted(modelJob.entityKind(), state.id()))
                    .build());
        } else {
            var entityKind = entityKindOpt.get();
            if (registry.find(entityKind.returnEvaluationPrimitiveId()).isEmpty()) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the return-evaluation primitive '%s' of the entity kind '%s' is not registered"
                                .formatted(entityKind.returnEvaluationPrimitiveId(), entityKind.name()))
                        .build());
            }
            if (modelJob.ask() && !entityKind.hasEntityUnit()) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' declares 'ask' on the entity kind '%s', which has no entity unit"
                                .formatted(state.id(), entityKind.name()))
                        .build());
            }
            var unit = entityKind.entityUnit();
            if (unit != null && !catalog.contains(unit)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the entity unit '%s' of the entity kind '%s' is not registered"
                                .formatted(unit, entityKind.name()))
                        .build());
            }
        }

        var fanOutPrimitiveId = modelJob.fanOutPrimitiveId();
        if (fanOutPrimitiveId != null && registry.find(fanOutPrimitiveId).isEmpty()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.ENTITY_KIND_BINDING)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the primitive '%s' of the each clause is not registered".formatted(fanOutPrimitiveId))
                    .build());
        }

        var rolesPrimitiveId = modelJob.rolesPrimitiveId();
        if (rolesPrimitiveId != null) {
            if (!"adjudicate.decisions".equals(definition.id())) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the form 'role each' is admitted only in the unit 'adjudicate.decisions', but found in '%s'"
                                .formatted(definition.id()))
                        .build());
            }
            if (registry.find(rolesPrimitiveId).isEmpty()) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the primitive '%s' of the role each clause is not registered"
                                .formatted(rolesPrimitiveId))
                        .build());
            }
            if (modelJob.ask()) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.ENTITY_KIND_BINDING)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the state '%s' declares 'ask' on a 'role each' state".formatted(state.id()))
                        .build());
            }
        }

        var role = modelJob.roleName();
        if (role != null && !isValidRoleName(role)) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.ROLE_NAME_GRAMMAR)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the role '%s' of the state '%s' does not match the role-name grammar"
                            .formatted(role, state.id()))
                    .build());
        }

        for (var consultRole : modelJob.consultRoles()) {
            if (!isValidRoleName(consultRole)) {
                findings.add(Violation.builder()
                        .rule(VerificationRule.ROLE_NAME_GRAMMAR)
                        .stateId(state.id())
                        .location(state.location())
                        .message("the consulted role '%s' of the state '%s' does not match the role-name grammar"
                                .formatted(consultRole, state.id()))
                        .build());
            }
        }
    }

    private void checkQuestionBinding(StateNode state, StateBehavior.QuestionWait question,
            Findings findings) {
        if (questionClasses.find(question.questionClass()).isEmpty()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.QUESTION_CLASS_BINDING)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the question class '%s' of the state '%s' is not registered"
                            .formatted(question.questionClass(), state.id()))
                    .build());
        }
    }

    private void checkJobStartingOutcomes(WorkflowDefinition definition, StateNode state, Findings findings) {
        switch (state.behavior()) {
            case StateBehavior.AutoStep auto -> checkPrimitiveJobTransitions(definition, state, auto.primitiveId(),
                    auto.transitions(), findings);
            case StateBehavior.InteractiveLinks links -> {
                for (var link : links.links()) {
                    checkPrimitiveJobTransitions(definition, state, Units.primitiveOf(link), link.transitions(), findings);
                }
            }
            case StateBehavior.JobStep _, StateBehavior.ModelJob _, StateBehavior.QuestionWait _,
                StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ -> {
            }
        }
    }

    private void checkPrimitiveJobTransitions(WorkflowDefinition definition, StateNode state, String primitiveId,
            List<OutcomeTransition> transitions, Findings findings) {
        var primitiveOpt = registry.find(primitiveId);
        if (primitiveOpt.isEmpty()) {
            return;
        }
        var primitive = primitiveOpt.get();
        if (!primitive.enqueuesJob()) {
            return;
        }
        var jobStartingOutcomes = new HashSet<String>();
        for (var constant : primitive.outcomeType().getEnumConstants()) {
            var outcome = (PrimitiveOutcome) constant;
            if (outcome.startsJob()) {
                jobStartingOutcomes.add(outcome.wireName());
            }
        }
        if (jobStartingOutcomes.isEmpty()) {
            findings.add(Violation.builder()
                    .rule(VerificationRule.JOB_STARTING_OUTCOME)
                    .stateId(state.id())
                    .location(state.location())
                    .message("the primitive '%s' declares enqueuesJob() but has no job-starting outcome"
                            .formatted(primitiveId))
                    .build());
            return;
        }
        for (var transition : transitions) {
            var targetState = definition.states().get(transition.targetStateId());
            boolean isJobStarting = jobStartingOutcomes.contains(transition.outcomeName());
            if (isJobStarting) {
                if (targetState != null && !(targetState.behavior() instanceof StateBehavior.JobStep)) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.JOB_STARTING_OUTCOME)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the job-starting outcome '%s' of the primitive '%s' targets '%s', which is not a job state"
                                    .formatted(transition.outcomeName(), primitiveId, transition.targetStateId()))
                            .build());
                }
            } else {
                if (targetState != null && (targetState.behavior() instanceof StateBehavior.JobStep)) {
                    findings.add(Violation.builder()
                            .rule(VerificationRule.JOB_STARTING_OUTCOME)
                            .stateId(state.id())
                            .location(transition.location())
                            .message("the outcome '%s' of the primitive '%s' does not start a job, but targets the job state '%s'"
                                    .formatted(transition.outcomeName(), primitiveId, transition.targetStateId()))
                            .build());
                }
            }
        }
    }

    private static boolean isValidRoleName(String role) {
        return RoleName.matches(role) && !RESERVED_KEYWORDS.contains(role);
    }
}
