/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static de.planmarshall.workflow.engine.EngineFixtures.EXECUTE;
import static de.planmarshall.workflow.engine.EngineFixtures.PLAN_ID;
import static de.planmarshall.workflow.engine.EngineFixtures.T0;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.CycleMeasure;
import de.planmarshall.core.spi.FreeParam;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveRegistry;
import de.planmarshall.core.spi.PrimitiveResult;
import de.planmarshall.core.spi.WorkflowExecutionContext;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PlanHistory;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.engine.EngineFixtures.StepOutcome;
import de.planmarshall.workflow.verify.ConfigKeyRegistry;
import de.planmarshall.workflow.verify.FactKindRegistry;
import de.planmarshall.workflow.verify.QuestionClassRegistry;
import de.planmarshall.workflow.verify.SchemaRegistry;
import de.planmarshall.workflow.verify.WorkflowCatalog;
import de.planmarshall.workflow.verify.WorkflowValidator;

/**
 * A {@code secret} parameter of an operator link in the engine (Hypermedia Format, Free Parameter Descriptor Grammar):
 * a value outside its length range is refused before a binder or a primitive sees it, and the refused value is
 * repeated nowhere, in the refusal, the text of the event, a log line, the plan's history or a file of the plan.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("A secret parameter of an operator link")
class SecretParameterEngineTest {

    // The link, its parameter and its range are the contract the refusal names.
    private static final String STATES = """
            state execute.wait
                link submit enter [submit] (token: secret[8..64])
                    do test.enter
                        done -> completed
                        failed -> handed_back
            """;

    @TempDir
    Path base;

    private final EngineFixtures fixtures = new EngineFixtures();

    private final List<String> entered = new ArrayList<>();

    private final List<Map<String, String>> bound = new ArrayList<>();

    private JournalScope scope;

    private PlanHistory history;

    private WorkflowStatusStore store;

    private WorkflowEngine engine;

    /**
     * The parameter record of the link's primitive.
     *
     * @param token the secret the operator enters
     */
    record TokenParams(@FreeParam(minLength = 8, maxLength = 64, secret = true) String token) {
    }

    @BeforeEach
    void createEngine() throws IOException {
        // the project id only names the directory of the scope; nothing compares it
        scope = JournalScope.plan(base, "pm-mcp-core", PLAN_ID);
        Files.createDirectories(scope.journalFile().getParent());
        history = new PlanHistory(scope);
        store = new WorkflowStatusStore(scope);
        var registry = new PrimitiveRegistry(List.of(enter()));
        var validator = new WorkflowValidator(registry, List.of(), EngineFixtures.entityKinds(),
                QuestionClassRegistry.defaults(), SchemaRegistry.defaults(), WorkflowCatalog.empty(),
                ConfigKeyRegistry.empty(), FactKindRegistry.empty());
        engine = new WorkflowEngine(EngineFixtures.plan("execute.wait", STATES), WorkflowCatalog.empty(), validator,
                registry, binder(), fixtures.ports());
    }

    /** @return an EasyMock binder that records the parameters it is given and binds the token of the submission */
    @SuppressWarnings("unchecked")
    private WorkflowEngine.ParameterBinder binder() {
        WorkflowEngine.ParameterBinder binder = createMock(WorkflowEngine.ParameterBinder.class);
        expect(binder.bind(anyObject(), anyObject())).andReturn(new EngineFixtures.NoParams()).anyTimes();
        expect(binder.bind(anyObject(), anyObject(), anyObject())).andAnswer(() -> {
            var parameters = (Map<String, String>) getCurrentArguments()[2];
            bound.add(parameters);
            return new TokenParams(parameters.get("token"));
        }).anyTimes();
        replay(binder);
        return binder;
    }

    @SuppressWarnings("unchecked")
    private Primitive<TokenParams, StepOutcome> enter() {
        Primitive<TokenParams, StepOutcome> primitive = createMock(Primitive.class);
        expect(primitive.id()).andReturn("test.enter").anyTimes();
        expect(primitive.parameterType()).andReturn(TokenParams.class).anyTimes();
        expect(primitive.outcomeType()).andReturn(StepOutcome.class).anyTimes();
        expect(primitive.awaitedEvent()).andReturn(AwaitedEvent.NONE).anyTimes();
        expect(primitive.producedArtifacts()).andReturn(Set.of()).anyTimes();
        expect(primitive.requiredArtifacts()).andReturn(Set.of()).anyTimes();
        expect(primitive.waivableGates()).andReturn(Set.of()).anyTimes();
        expect(primitive.enqueuesJob()).andReturn(false).anyTimes();
        expect(primitive.cycleMeasure()).andReturn(CycleMeasure.NONE).anyTimes();
        expect(primitive.exhaustionOutcome()).andReturn(Optional.empty()).anyTimes();
        expect(primitive.execute(anyObject(WorkflowExecutionContext.class), anyObject(TokenParams.class)))
                .andAnswer(() -> {
                    entered.add(((TokenParams) getCurrentArguments()[1]).token());
                    return new PrimitiveResult<>(StepOutcome.DONE, Map.of(), null);
                }).anyTimes();
        replay(primitive);
        return primitive;
    }

    /** Runs in one transaction of the plan and commits it, as one locked call of the runtime does. */
    private void committed(Consumer<ScopeTransaction> writing) {
        inTransaction(writing, true);
    }

    /** Runs in one transaction of the plan that a refusal leaves without a write, so nothing is committed. */
    private void refused(Consumer<ScopeTransaction> writing) {
        inTransaction(writing, false);
    }

    private void inTransaction(Consumer<ScopeTransaction> writing, boolean commit) {
        try (var lock = EngineFixtures.holdingEverything()) {
            var transaction = ScopeTransaction.open(lock, scope, event -> {
                // no audit record is owed
            }, Clock.fixed(T0, ZoneOffset.UTC));
            writing.accept(transaction);
            if (commit) {
                transaction.commit();
            }
        }
    }

    private boolean writtenBelowTheBase(String value) {
        try (var files = Files.walk(base)) {
            return files.filter(Files::isRegularFile).anyMatch(file -> contains(file, value));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean contains(Path file, String value) {
        try {
            return new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).contains(value);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("a value outside the range is refused by name and rule, and appears in no answer, log, history or file")
    void refusedValueAppearsNowhere() {
        var value = Generators.letterStrings(65, 90).next();
        var status = EngineFixtures.planStatus(EXECUTE, "execute.wait");
        var act = new EngineEvent.OperatorAct("execute.wait", "enter", Map.of("token", value));
        var refusals = new ArrayList<IllegalArgumentException>();

        refused(transaction -> refusals.add(assertThrows(IllegalArgumentException.class,
                () -> engine.advance(status, act, store, transaction, history),
                "a secret outside its range is refused")));

        var message = refusals.getFirst().getMessage();
        assertAll(
                () -> assertTrue(message.contains("'token'"), "the refusal names the parameter"),
                () -> assertTrue(message.contains("8..64"), "the refusal names the rule it broke"),
                () -> assertFalse(message.contains(value), "the refusal does not repeat the value"),
                () -> assertFalse(act.toString().contains(value), "the event's text does not repeat the value"),
                () -> assertTrue(act.toString().contains("token"), "the event's text names the parameter"),
                () -> assertEquals(List.of(), bound, "no binder saw the refused value"),
                () -> assertEquals(List.of(), entered, "no primitive ran with the refused value"),
                () -> assertEquals(List.of(), history.read().records(), "no history line was written"),
                () -> assertFalse(writtenBelowTheBase(value), "no file of the plan holds the value"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.DEBUG, value),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.INFO, value),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, value),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.ERROR, value));
    }

    @Test
    @DisplayName("an act the state cannot take is refused without the value of its parameter")
    void misplacedActDoesNotRepeatTheValue() {
        var value = Generators.letterStrings(8, 64).next();
        var status = EngineFixtures.planStatus(EXECUTE, "execute.wait");
        var act = new EngineEvent.OperatorAct("execute.other", "enter", Map.of("token", value));

        var refusal = assertThrows(IllegalArgumentException.class, () -> engine.advance(status, act),
                "an act for another state is refused");

        assertAll(
                () -> assertFalse(refusal.getMessage().contains(value), "the refusal does not repeat the value"),
                () -> assertEquals(List.of(), bound, "no binder saw the value of the refused act"));
    }

    @Test
    @DisplayName("a value inside the range reaches the binder and the primitive, and no history line carries it")
    void fittingValueReachesThePrimitiveOnly() {
        var value = Generators.letterStrings(8, 64).next();
        var status = EngineFixtures.planStatus(EXECUTE, "execute.wait");
        var act = new EngineEvent.OperatorAct("execute.wait", "enter", Map.of("token", value));
        var steps = new ArrayList<EngineStep>();

        committed(transaction -> steps.add(engine.advance(status, act, store, transaction, history)));

        assertAll(
                () -> assertInstanceOf(EngineStep.Ended.class, steps.getFirst(), "the fitting secret ends the plan"),
                () -> assertEquals(List.of(value), entered, "the primitive received the secret"),
                () -> assertFalse(history.read().records().isEmpty(), "the advance wrote its history"),
                () -> assertFalse(writtenBelowTheBase(value), "no file of the plan holds the secret"));
    }
}
