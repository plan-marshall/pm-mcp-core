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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.workflow.ast.InputType;

/**
 * Rule 3, configuration reachability (PM-IMPL-5, PM-TEST-3; ADR {@code workflow-verify/056}): a link is active when
 * every key its {@code depends_on_config} clause names has the named value, a state or a transition that no combination
 * of the values reaches is refused, and one that some combinations miss is reported as an advisory with them. The
 * refusing fixtures of the clause are pinned by {@code WorkflowValidatorTest}; this class covers what a fixture cannot
 * state: the advisories, the boolean keys, the bound at its edge and the matched controls.
 */
// Every datum in this class is a contract: inline DSL sources, configuration keys and values, and message fragments.
@DisplayName("Rule 3: configuration reachability")
class ConfigReachabilityTest {

    private static final String MODE = "project.review.mode";

    private static final String SWITCH = "project.issues.write_back";

    private static final String DONE = """

            state verify.done terminal done success
            """;

    /** A key the configuration compiles no default for, so it can be absent. */
    private static final String OPTIONAL = "local-config.verify.optional";

    private static final ConfigKeyRegistry CONFIG = ConfigKeyRegistry.of(Stream.concat(
            Stream.of(new ConfigKeyRegistry.ConfigKey(MODE, new InputType.Enumeration(List.of("strict", "lenient")),
                            true), ConfigKeyRegistry.ConfigKey.ofBoolean(SWITCH, true),
                    ConfigKeyRegistry.ConfigKey.ofBoolean(OPTIONAL, false)),
            IntStream.rangeClosed(1, 9).mapToObj(index -> ConfigKeyRegistry.ConfigKey
                    .ofBoolean("local-config.verify.flag_" + index, true)))
            .toList());

    private static final WorkflowValidator VALIDATOR = new WorkflowValidator(TestPrimitives.registry(), List.of(),
            TestPrimitives.entityKinds(), QuestionClassRegistry.defaults(), SchemaRegistry.defaults(),
            TestPrimitives.catalog(),
            new WorkflowValidator.Reads(CONFIG, FactKindRegistry.empty()));

    /** A link of {@code test.proceed} into a target, with the clause when one is given. */
    private static String link(String relation, String id, String clause, String target) {
        var guard = clause.isEmpty() ? "" : """
                        guard in_worktree
                        depends_on_config [%s]
                """.formatted(clause);
        return """
                    link %s %s ()
                %s        do test.proceed
                            done -> %s
                """.formatted(relation, id, guard, target);
    }

    private static VerificationResult verify(String states) {
        return VALIDATOR.verify(VerifyFixtures.parseSource("inline.pmwf",
                VerifyFixtures.inlineUnit("verify.inline", "entity", states)));
    }

    /** Two states in a row, each left by a guarded link and by a plain one, and the last state behind them. */
    private static String chain(String firstClause, String secondClause) {
        return "state verify.entry\n" + link("next", "first", firstClause, "verify.middle")
                + link("alt", "plain", "", "verify.done")
                + "\nstate verify.middle\n" + link("next", "second", secondClause, "verify.late")
                + link("alt", "back", "", "verify.done")
                + "\nstate verify.late\n" + link("next", "finish", "", "verify.done") + DONE;
    }

    private static List<String> messages(List<Violation> found) {
        return found.stream().map(Violation::message).toList();
    }

    @Test
    @DisplayName("Should report a transition and a state only strict reaches, with the combination that misses them")
    void shouldReportWhatSomeCombinationsMiss() {
        var result = verify("state verify.entry\n" + link("next", "first", MODE + "=strict", "verify.middle")
                + link("alt", "plain", "", "verify.done")
                + "\nstate verify.middle\n" + link("next", "finish", "", "verify.done") + DONE);

        var advisories = result.advisories();

        assertAll(() -> assertEquals(List.of(), result.violations(), "a partly reached transition refuses nothing"),
                () -> assertTrue(result.passed(), "the unit passes with its advisories"),
                () -> assertEquals(List.of("verify.entry", "verify.middle"),
                        advisories.stream().map(Violation::stateId).toList(),
                        "the transition and its target state are reported"),
                () -> assertTrue(advisories.stream().allMatch(advisory -> advisory.message()
                                .endsWith("1 of 2 combinations of the depends_on_config values: " + MODE + "=lenient")),
                        "each advisory lists the missing combination"),
                () -> assertTrue(advisories.getFirst().message()
                                .startsWith("the transition 'done' -> 'verify.middle' of the state 'verify.entry'"),
                        "the first advisory names the transition"),
                () -> assertEquals(VerificationRule.REACHABILITY, advisories.getFirst().rule(),
                        "an advisory is reported under reachability"));
    }

    @ParameterizedTest(name = "{0} then {1}")
    @CsvSource({"project.review.mode=strict, project.review.mode=lenient",
            "project.issues.write_back=true, project.issues.write_back=false"})
    @DisplayName("Should refuse the transition and the state behind two links that need different values of one key")
    void shouldRefuseWhatNoCombinationReaches(String first, String second) {
        var result = verify(chain(first, second));

        var violations = result.violations();

        assertAll(() -> assertEquals(List.of("verify.middle", "verify.late"),
                        violations.stream().map(Violation::stateId).toList(),
                        "the dead transition and the dead state are refused"),
                () -> assertTrue(violations.getFirst().message()
                        .startsWith("the transition 'done' -> 'verify.late' of the state 'verify.middle' is reached"
                                + " under no combination"), "the first refusal names the transition"),
                () -> assertTrue(violations.getLast().message()
                                .startsWith("the state 'verify.late' is reached under no combination"),
                        "the second refusal names the state"),
                () -> assertTrue(violations.stream().allMatch(v -> v.rule() == VerificationRule.REACHABILITY),
                        "both are refused under reachability"));
    }

    @Test
    @DisplayName("Should hold a link of two keys active only where both have their values")
    void shouldNeedEveryKeyOfAClause() {
        var result = verify("state verify.entry\n"
                + link("next", "first", MODE + "=strict, " + SWITCH + "=true", "verify.middle")
                + link("alt", "plain", "", "verify.done")
                + "\nstate verify.middle\n" + link("next", "finish", "", "verify.done") + DONE);

        var advisory = result.advisories().getFirst().message();

        assertAll(() -> assertEquals(List.of(), result.violations(), "one of four combinations reaches the link"),
                () -> assertTrue(advisory.contains("3 of 4 combinations"), "three combinations miss the link"),
                () -> assertTrue(advisory.endsWith(MODE + "=strict, " + SWITCH + "=false; " + MODE + "=lenient, "
                                + SWITCH + "=true; " + MODE + "=lenient, " + SWITCH + "=false"),
                        "the advisory lists the three in order"));
    }

    @Test
    @DisplayName("Should hold two links of the same value compatible, as a matched control")
    void shouldPassCompatibleLinks() {
        var result = verify(chain(MODE + "=strict", MODE + "=strict"));

        assertAll(() -> assertEquals(List.of(), result.violations(), "strict reaches every state and transition"),
                () -> assertEquals(3, result.advisories().size(),
                        "the first link and the two states behind it are reported"));
    }

    @Test
    @DisplayName("Should leave a unit without the clause alone, as a matched control")
    void shouldLeaveAUnitWithoutTheClauseAlone() {
        var result = verify(chain("", ""));

        assertAll(() -> assertEquals(List.of(), result.violations(), "a unit without the clause is not refused"),
                () -> assertEquals(List.of(), result.advisories(), "a unit without the clause has no advisory"));
    }

    @Test
    @DisplayName("Should enumerate nothing for a unit one of whose clauses is refused")
    void shouldNotCheckInPart() {
        var result = verify(chain(MODE + "=strict", MODE + "=relaxed"));

        assertAll(() -> assertEquals(List.of(VerificationRule.CONFIG_KEY_BINDING),
                        result.violations().stream().map(Violation::rule).toList(),
                        "only the value outside the domain is refused"),
                () -> assertTrue(messages(result.violations()).getFirst().contains(
                        "names the key 'project.review.mode', with the value 'relaxed', which its domain"
                                + " [strict, lenient] does not hold"), "the refusal names key, value and domain"),
                () -> assertEquals(List.of(), result.advisories(), "nothing is reported for the other clause"));
    }

    /** A unit whose one clause names that many boolean keys, each with a compiled default. */
    private static VerificationResult verifySwitches(int switches) {
        var clause = IntStream.rangeClosed(1, switches).mapToObj(index -> "local-config.verify.flag_" + index + "=true")
                .collect(Collectors.joining(", "));
        return verify("state verify.entry\n" + link("next", "first", clause, "verify.done")
                + link("alt", "plain", "", "verify.done") + DONE);
    }

    @Test
    @DisplayName("Should check a unit of 256 combinations, the bound (the number is the contract)")
    void shouldCheckAUnitAtTheBound() {
        var result = verifySwitches(8);

        assertAll(() -> assertEquals(List.of(), result.violations(), "a unit at the bound is not refused"),
                () -> assertEquals(1, result.advisories().size(), "the unit at the bound is checked"),
                () -> assertEquals(256, ConfigReachability.COMBINATION_CAP, "the bound is 256 combinations"));
    }

    @Test
    @DisplayName("Should refuse a unit of 512 combinations by name and check nothing of it")
    void shouldRefuseAboveTheBound() {
        var result = verifySwitches(9);

        assertAll(() -> assertEquals(1, result.violations().size(), "the unit above the bound is refused once"),
                () -> assertEquals(List.of(), result.advisories(), "a refused unit is not checked in part"),
                () -> assertTrue(messages(result.violations()).getFirst().startsWith(
                        "the unit 'verify.inline' spans 512 combinations"), "the refusal names the unit"));
    }

    @Test
    @DisplayName("Should count the absence of a key without a compiled default as one more combination")
    void shouldEnumerateAnAbsentKey() {
        var result = verify("state verify.entry\n" + link("next", "on", OPTIONAL + "=true", "verify.mid")
                + link("alt", "off", OPTIONAL + "=false", "verify.mid") + link("alt", "plain", "", "verify.done")
                + "\nstate verify.mid\n" + link("next", "finish", "", "verify.done") + DONE);

        assertAll(() -> assertEquals(List.of(), result.violations(), "a state some combination reaches passes"),
                () -> assertTrue(messages(result.advisories()).stream().anyMatch(message -> message.startsWith(
                        "the state 'verify.mid' is not reached under 1 of 3 combinations") && message.endsWith(
                        OPTIONAL + "=" + ConfigReachability.UNSET)), "the absent key is the combination that misses"));
    }

    /** The refusals of a state that keeps no way on, by their message. */
    private static List<String> withoutAWayOn(VerificationResult result) {
        return messages(result.violations()).stream().filter(message -> message.contains("no way on")).toList();
    }

    @Test
    @DisplayName("Should refuse a state a combination that reaches it leaves without a way on, and name it")
    void shouldRefuseAStateWithoutAWayOn() {
        var result = verify("state verify.entry\n" + link("next", "strict_way", MODE + "=strict", "verify.done")
                + DONE);

        assertAll(() -> assertEquals(List.of("the state 'verify.entry' keeps no way on under 1 of the 2 combinations"
                                + " of the depends_on_config values that reach it: " + MODE + "=lenient"),
                        messages(result.violations()), "the state is refused with the combination"),
                () -> assertEquals(VerificationRule.REACHABILITY, result.violations().getFirst().rule(),
                        "it is refused under reachability"),
                () -> assertEquals("verify.entry", result.violations().getFirst().stateId(),
                        "the refusal stands at the state"));
    }

    @Test
    @DisplayName("Should count the absence of a key without a compiled default among the values that leave no way on")
    void shouldRefuseWhereTheAbsentKeyLeavesNoWayOn() {
        var result = verify("state verify.entry\n" + link("next", "on", OPTIONAL + "=true", "verify.done")
                + link("alt", "off", OPTIONAL + "=false", "verify.done") + DONE);

        var refused = withoutAWayOn(result);

        assertAll(() -> assertEquals(1, refused.size(), "the state is refused once"),
                () -> assertTrue(refused.getFirst().endsWith(OPTIONAL + "=" + ConfigReachability.UNSET),
                        "the absent key is the combination named"));
    }

    @Test
    @DisplayName("Should judge a state under the combinations that reach it alone")
    void shouldJudgeOnlyTheCombinationsThatReachTheState() {
        var result = verify(chain(MODE + "=strict", "")).violations();
        var behind = verify("state verify.entry\n" + link("next", "first", MODE + "=strict", "verify.middle")
                + link("alt", "plain", "", "verify.done")
                + "\nstate verify.middle\n" + link("next", "second", MODE + "=strict", "verify.done") + DONE);

        assertAll(() -> assertEquals(List.of(), result, "a state with a plain link keeps its way on"),
                () -> assertEquals(List.of(), behind.violations(), "lenient never reaches the state behind strict"));
    }

    @Test
    @DisplayName("Should pass a state whose links cover every value, and one an operator can step out of")
    void shouldPassAStateThatKeepsAWayOn() {
        var covered = verify("state verify.entry\n" + link("next", "strict_way", MODE + "=strict", "verify.done")
                + link("alt", "lenient_way", MODE + "=lenient", "verify.done") + DONE);
        var steppedOut = VALIDATOR.verify(VerifyFixtures.parseSource("inline.pmwf", VerifyFixtures.inlineUnit(
                "verify.inline", "subworkflow", "state verify.entry\n"
                + link("next", "strict_way", MODE + "=strict", "verify.done") + DONE)));

        assertAll(() -> assertEquals(List.of(), covered.violations(), "one of the two links is always active"),
                () -> assertEquals(List.of(), withoutAWayOn(steppedOut), "the implicit step_out is a way on"));
    }

    @Test
    @DisplayName("Should pass the unit that uses every construct and report what only strict reaches")
    void shouldPassEveryConstructWithItsValue() {
        var validator = new WorkflowValidator(TestPrimitives.registry(), List.of("verify.entry"),
                TestPrimitives.entityKinds(), QuestionClassRegistry.defaults(), SchemaRegistry.defaults(),
                TestPrimitives.catalog(),
                new WorkflowValidator.Reads(CONFIG, FactKindRegistry.empty()));

        var result = validator.verify(VerifyFixtures.parse(VerifyFixtures.PASSING + "/every-construct.pmwf"));

        assertAll(() -> assertEquals(List.of(), result.violations(), "the every-construct unit passes"),
                () -> assertTrue(result.advisories().stream().allMatch(advisory -> advisory.message()
                        .endsWith(MODE + "=lenient")), "every advisory names the lenient mode as missing"),
                () -> assertEquals(2, result.advisories().size(),
                        "the two transitions of the guarded link are partly reached"));
    }
}
