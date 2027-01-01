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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// The findings are the contract: each names a rule of the shared core, a default unit of the test resources and a
// place in it.
@DisplayName("The generic rules of the shared core over the default units")
class PlanUnitVerifierTest {

    private static final String DEFAULTS = "unit-fixtures/defaults/";

    // The rule id, the state ids of the plan vocabulary and the fixture are contracts of the workflow language.
    private static final String ABORT_TERMINALS = """
            ---
            name: Demo
            description: A unit that declares the abort terminals without a route to them.
            type: workflow
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow demo version 1 format 1
            scope plan
            start demo.begin
            state demo.begin
                auto test.proceed
                    done -> demo.done
            state demo.done terminal done success
            state demo.finished terminal done success
            state plan.aborted terminal aborted failure
            state epic.aborted terminal aborted failure
            state demo.stray
                auto test.proceed
                    done -> demo.done
            """;

    @Test
    @DisplayName("takes the abort terminals for states the engine enters and refuses another unreached state")
    void abortTerminalsAreEnteredByTheEngine() {
        var messages = PlanUnitVerifier.verify(Map.of("demo.pmwf", ABORT_TERMINALS), PlanDialectTest.context())
                .stream().filter(finding -> "verify.graph".equals(finding.rule()))
                .map(PlanUnitVerifier.CoreFinding::message).toList();

        assertAll(
                () -> assertEquals(2, messages.size(), "the stray state and the terminal are unreached"),
                () -> assertTrue(messages.stream().anyMatch(message -> message.contains("'demo.stray'")),
                        "the finding names the stray state"),
                () -> assertTrue(messages.stream().anyMatch(message -> message.contains("'demo.finished'")),
                        "the finding names the unreachable terminal"));
    }

    @Test
    @DisplayName("find, in the default units the product admits, two unrouted outcomes")
    void findingsOverTheDefaultUnits() {
        var sources = new LinkedHashMap<String, String>();
        UnitFiles.readable().stream().filter(resource -> resource.startsWith(DEFAULTS))
                .forEach(resource -> sources.put(resource.substring(DEFAULTS.length()), UnitFiles.read(resource)));
        assertFalse(sources.isEmpty(), "the directory holds the default units");

        var findings = PlanUnitVerifier.verify(sources, PlanDialectTest.context()).stream()
                .map(finding -> "%s %s %d:%d".formatted(finding.rule(), finding.resource(), finding.line(),
                        finding.column()))
                .toList();

        assertEquals(List.of("verify.outcomes remediation-merge-conflict.pmwf 43:5",
                        "verify.outcomes remediation-merge-conflict.pmwf 43:5"), findings,
                "the findings of the generic rules");
    }

    @Test
    @DisplayName("report a text the core does not read as the finding of its parser")
    void unreadTextIsAFinding() {
        var resource = UnitFiles.MALFORMED + "/missing-scope.pmwf";
        var sources = new LinkedHashMap<String, String>();
        sources.put(resource, UnitFiles.read(resource));

        var findings = PlanUnitVerifier.verify(sources, PlanDialectTest.context());

        assertEquals(List.of("dsl.missing-scope"), findings.stream().map(PlanUnitVerifier.CoreFinding::rule).toList(),
                "the parser's finding is reported");
    }
}
