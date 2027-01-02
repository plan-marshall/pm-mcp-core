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
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;


import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.cuioss.workflow.dsl.Parsed;
import de.cuioss.workflow.dsl.UnitParser;
import de.cuioss.workflow.model.State;
import de.cuioss.workflow.model.StateBody;
import de.cuioss.workflow.model.Unit;
import de.cuioss.workflow.spi.Finding;
import de.cuioss.workflow.verify.Baseline;
import de.cuioss.workflow.verify.SettledOutcomes;
import de.cuioss.workflow.verify.Verifier;
import de.planmarshall.workflow.unit.VerificationContext;

/**
 * Holds workflow units against the generic rules of the shared core, with the plan dialect (PM-IMPL-5): the graph
 * rules every workflow obeys, whatever its dialect.
 * <p>
 * The verifier of the product stays the one that decides whether a unit is admitted; no caller of the product uses
 * this class yet. It shows where the generic rules and the rules of the product differ on the same units, before
 * the verifier of the product moves onto the core.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanUnitVerifier {

    /**
     * A finding of the core, in the words of the product.
     *
     * @param rule     the rule id of the core or of the dialect
     * @param resource the name of the unit text
     * @param line     the 1-based line, or 0 where the finding names none
     * @param column   the 1-based column, or 0 where the finding names none
     * @param message  what is wrong
     */
    @Builder
    public record CoreFinding(String rule, String resource, int line, int column, String message) {
    }

    /**
     * Verifies units together: each is read with the dialect of the given registries, and the units that are read
     * are held against the generic rules, with the calls between them.
     *
     * @param sources the text of each unit by the name of its resource
     * @param context the registries of the product
     * @return the findings of reading and of verifying, in the order the core gives them; empty when none
     */
    public static List<CoreFinding> verify(Map<String, String> sources, VerificationContext context) {
        return verify(sources, context, Map.of());
    }

    /**
     * Verifies units together with the outcomes the composition of an instance settled by its prune records, by unit
     * id and state id. An outcome of a state that waits for an actor, of a {@code job llm} state or of a question
     * state is never settled, as the verifier of the product settles none for them.
     *
     * @param sources the text of each unit by the name of its resource
     * @param context the registries of the product
     * @param settled by unit id, by state id, the outcomes the prune records settle
     * @return the findings of reading and of verifying, in the order the core gives them; empty when none
     * @throws NullPointerException if an argument is {@code null}
     */
    public static List<CoreFinding> verify(Map<String, String> sources, VerificationContext context,
            Map<String, Map<String, Set<String>>> settled) {
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(settled, "settled");
        var dialect = PlanDialect.create(context);
        var findings = new ArrayList<Finding>();
        var units = new ArrayList<Unit>();
        sources.forEach((resource, source) -> {
            switch (UnitParser.parse(resource, source, dialect)) {
                case Parsed.Refused(var refused) -> findings.addAll(refused);
                case Parsed.Ready ready -> units.add(ready.unit());
            }
        });
        findings.addAll(Verifier.verify(units, dialect, Baseline.none(),
                new SettledOutcomes(settledForCore(units, settled))).findings());
        return findings.stream().map(finding -> new CoreFinding(finding.rule(), finding.resource(), finding.line(),
                finding.column(), finding.message())).toList();
    }

    /**
     * @param units   the units the core read
     * @param settled by unit id, by state id, the outcomes the prune records settle
     * @return the settled outcomes without those of a state whose body is a wait or a step that the product never
     *         settles, which the core would lift as outcomes of its acts or steps
     */
    private static Map<String, Map<String, Set<String>>> settledForCore(List<Unit> units,
            Map<String, Map<String, Set<String>>> settled) {
        var excludedStates = new LinkedHashMap<String, Set<String>>();
        for (var unit : units) {
            var states = unit.states().stream()
                    .filter(PlanUnitVerifier::neverSettled)
                    .map(State::id).collect(Collectors.toSet());
            if (!states.isEmpty()) {
                excludedStates.put(unit.ref().id(), states);
            }
        }
        var accepted = new LinkedHashMap<String, Map<String, Set<String>>>();
        settled.forEach((unitId, outcomes) -> {
            var excluded = excludedStates.getOrDefault(unitId, Set.of());
            var kept = new LinkedHashMap<String, Set<String>>();
            outcomes.forEach((stateId, settledOutcomes) -> {
                if (!excluded.contains(stateId)) {
                    kept.put(stateId, Set.copyOf(settledOutcomes));
                }
            });
            if (!kept.isEmpty()) {
                accepted.put(unitId, kept);
            }
        });
        return accepted;
    }

    private static boolean neverSettled(State state) {
        if (state.body() instanceof StateBody.Wait) {
            return true;
        }
        if (state.body() instanceof StateBody.Step step) {
            return PlanStepKind.Kind.QUESTION.keyword().equals(step.kind())
                    || PlanStepKind.Kind.MODEL_JOB.keyword().equals(step.kind());
        }
        return false;
    }
}
