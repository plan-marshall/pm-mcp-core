/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.OwnCall;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.generators.OwnCallGenerator;
import de.planmarshall.workflow.envelope.OwnCalls.Calls;
import de.planmarshall.workflow.envelope.OwnCalls.Refused;
import de.planmarshall.workflow.task.TaskRefusal;
import de.planmarshall.workflow.verify.SchemaRegistry;

/**
 * The submission parameter {@code own_calls:list<schema[own-call]>} of {@code submit:TASK-NNN} (PM-WF-11): the named
 * schema, the parameter's shape, each bound at its edge and the server checks of the items, which are proved over the
 * fixture intent record and outline of {@link SubmitFixture}.
 */
// The member names, the kinds and the refusal details are the contract of the schema own-call.
@EnableGeneratorController
@DisplayName("The own calls of a submit")
class OwnCallsTest {

    private static String text(int length) {
        return Generators.letterStrings(length, length).next();
    }

    private static Map<String, Object> design() {
        var item = new HashMap<String, Object>();
        item.put("call", text(20));
        item.put("options", List.of(text(8), text(8)));
        item.put("reason", text(20));
        item.put("touches", List.of("AC-1"));
        item.put("kind", "design");
        return item;
    }

    private static Map<String, Object> shortcut() {
        var item = design();
        item.put("kind", "shortcut");
        item.put("site", "pm-core/src/main/java/A.java:12");
        item.put("limit", text(12));
        item.put("ends_when", text(12));
        return item;
    }

    private static Map<String, Object> with(Map<String, Object> item, String member, Object value) {
        if (value == null) {
            item.remove(member);
        } else {
            item.put(member, value);
        }
        return item;
    }

    @ParameterizedTest
    @ValueSource(strings = {"call", "options", "reason", "site", "limit", "ends_when"})
    @DisplayName("refuses a hidden character in a member at the submit, naming the item, the member and the place")
    void refusesAHiddenCharacter(String member) {
        // A zero-width space, a hidden character of the class format.
        var hidden = "src/Some\u200Btext.java:12";
        var item = with(shortcut(), member, "options".equals(member) ? List.of(text(8), hidden) : hidden);

        var detail = refusedDetail(item);

        assertEquals("own_calls[1]: '%s' holds hidden_characters (format) at position 8".formatted(member), detail,
                "The writer reads what to correct");
    }

    private static String refusedDetail(Object item) {
        var refused = assertInstanceOf(Refused.class, OwnCalls.read(List.of(design(), item)),
                "The item is refused by the reader");
        assertEquals(TaskRefusal.INVALID_LINK_ARGS, refused.refusal(), "The refusal is invalid_link_args");
        return refused.detail();
    }

    @Test
    @DisplayName("are items of the named schema own-call, which the registry's defaults hold")
    void theSchemaIsRegistered() {
        assertAll("The named schema",
                () -> assertEquals("own-call", OwnCalls.SCHEMA, "The schema has its name"),
                () -> assertTrue(SchemaRegistry.defaults().contains(OwnCalls.SCHEMA),
                        "The default registry holds own-call"),
                () -> assertEquals("own_calls", OwnCalls.PARAMETER, "The parameter has its name"),
                () -> assertEquals("own_calls[3]", OwnCalls.item(3), "An item is named by its index"));
    }

    @Test
    @DisplayName("are required: a submit without the parameter is refused, and an empty list is accepted")
    void theParameterIsRequired() {
        var missing = assertInstanceOf(Refused.class, OwnCalls.read(null), "A missing parameter is refused");

        assertAll("The required parameter",
                () -> assertEquals(TaskRefusal.INVALID_LINK_ARGS, missing.refusal(),
                        "The refusal is invalid_link_args"),
                () -> assertEquals("the required parameter 'own_calls' is missing", missing.detail(),
                        "The refusal names the parameter"),
                () -> assertEquals(new Calls(List.of()), OwnCalls.read(List.of()),
                        "An empty list states no own call"));
    }

    @Test
    @DisplayName("are at most ten: ten items are read, eleven are refused")
    void atMostTenItems() {
        var ten = new ArrayList<Object>();
        for (var index = 0; index < 10; index++) {
            ten.add(index % 2 == 0 ? design() : shortcut());
        }
        var eleven = new ArrayList<>(ten);
        eleven.add(design());

        var read = assertInstanceOf(Calls.class, OwnCalls.read(ten), "Ten items are read as calls");
        var refused = assertInstanceOf(Refused.class, OwnCalls.read(eleven), "Eleven items are refused");

        assertAll("The bound of the list",
                () -> assertEquals(10, read.calls().size(), "Each of the ten items is a call"),
                () -> assertEquals(OwnCall.Kind.SHORTCUT, read.calls().get(1).kind(), "A shortcut is read as a shortcut"),
                () -> assertEquals("pm-core/src/main/java/A.java",
                        read.calls().get(1).sitePath().orElseThrow(), "The shortcut names its site"),
                () -> assertEquals("'own_calls' holds at most 10 items: 11", refused.detail(),
                        "The refusal names the bound"));
    }

    @ParameterizedTest(name = "{0} of {1} characters accepted: {2}")
    @CsvSource({"call,9,false", "call,10,true", "call,500,true", "call,501,false", "reason,9,false",
            "reason,10,true", "reason,500,true", "reason,501,false", "limit,0,false", "limit,1,true",
            "limit,500,true", "limit,501,false", "ends_when,0,false", "ends_when,1,true", "ends_when,500,true",
            "ends_when,501,false"})
    @DisplayName("hold each text member to its bounds, at each edge, and a refusal names the item and the member")
    void textMembersAtTheirEdges(String member, int length, boolean accepted) {
        var item = with(shortcut(), member, text(length));

        if (accepted) {
            assertInstanceOf(Calls.class, OwnCalls.read(List.of(item)), "The member at its edge is read");
        } else {
            assertTrue(refusedDetail(item).startsWith("own_calls[1]: '%s'".formatted(member)),
                    "The refusal names the item and the member");
        }
    }

    @ParameterizedTest(name = "{0} options of {1} characters accepted: {2}")
    @CsvSource({"0,5,false", "1,1,true", "4,200,true", "5,5,false", "2,201,false", "2,0,false"})
    @DisplayName("hold one to four options of 1 to 200 characters, at each edge")
    void optionsAtTheirEdges(int count, int length, boolean accepted) {
        var options = new ArrayList<String>();
        for (var index = 0; index < count; index++) {
            options.add(text(length));
        }
        var item = with(design(), "options", options);

        if (accepted) {
            assertInstanceOf(Calls.class, OwnCalls.read(List.of(item)), "The options at their edge are read");
        } else {
            assertTrue(refusedDetail(item).startsWith("own_calls[1]: 'options"),
                    "The refusal names the item and its options");
        }
    }

    @ParameterizedTest(name = "a shortcut without {0}")
    @ValueSource(strings = {"site", "limit", "ends_when"})
    @DisplayName("of the kind shortcut are refused without site, limit or ends_when")
    void aShortcutNeedsItsMembers(String member) {
        var detail = refusedDetail(with(shortcut(), member, null));

        assertTrue(detail.startsWith("own_calls[1]: '%s'".formatted(member)),
                "The refusal names the item and the member");
    }

    @Test
    @DisplayName("are refused for an unknown kind, an undeclared member, another type and an item that is no object")
    void theShapeOfAnItem() {
        assertAll("The shape of an item",
                () -> assertEquals("own_calls[1]: 'kind' is design or shortcut: refactor",
                        refusedDetail(with(design(), "kind", "refactor")), "An unknown kind is named"),
                () -> assertEquals("own_calls[1]: 'kind' is required", refusedDetail(with(design(), "kind", null)),
                        "A missing kind is named"),
                () -> assertEquals("own_calls[1]: 'note' is no member of the schema own-call",
                        refusedDetail(with(design(), "note", "x")), "An undeclared member is named"),
                () -> assertEquals("own_calls[1]: 'call' is text", refusedDetail(with(design(), "call", 7)),
                        "A member of another type is named"),
                () -> assertEquals("own_calls[1]: 'touches' is a list of text",
                        refusedDetail(with(design(), "touches", List.of(7))), "A list of another type is named"),
                () -> assertEquals("own_calls[1]: 'options' is required and is a list of text",
                        refusedDetail(with(design(), "options", null)), "A missing list is named"),
                () -> assertEquals("own_calls[1] is no object of the schema own-call", refusedDetail("a call"),
                        "An item that is no object is named"),
                () -> assertTrue(refusedDetail(with(design(), "touches", List.of("TASK-001")))
                        .startsWith("own_calls[1]: 'touches'"), "An identifier of another form is named"),
                () -> assertTrue(refusedDetail(with(design(), "site", "a/B.java:3"))
                        .startsWith("own_calls[1]: 'site'"), "A design call with a site is named"));
    }

    @Test
    @DisplayName("pass the server checks when every identifier exists and the site is a changed path")
    void aCallThatFitsThePlanPasses() {
        var path = "module/" + text(8) + ".java";
        var calls = List.of(
                OwnCallGenerator.design().touches(List.of("AC-1", "NG-1", "CN-1", "D1", "D2")).build(),
                OwnCallGenerator.shortcut(path).touches(List.of()).build(),
                // The matched control: a decision a role took may be touched by an own call.
                OwnCallGenerator.design().touches(List.of(SubmitFixture.ROLE_DECISION)).build());

        var violation = OwnCallChecks.check(calls, SubmitFixture.intent(), SubmitFixture.outline(), List.of(path));

        assertTrue(violation.isEmpty(), "No item violates a server check");
    }

    @ParameterizedTest(name = "touches {0}")
    @ValueSource(strings = {"AC-2", "NG-9", "CN-7", "DC-8", "D3"})
    @DisplayName("are refused for an identifier the intent record and the outline do not hold, naming the item")
    void anUnknownIdentifierIsRefused(String identifier) {
        var calls = List.of(CoreGenerators.ownCalls().next(),
                OwnCallGenerator.design().touches(List.of("AC-1", identifier)).build());

        var violation = OwnCallChecks.check(calls, SubmitFixture.intent(), SubmitFixture.outline(), List.of())
                .orElseThrow();

        assertAll("The unknown identifier",
                () -> assertEquals(1, violation.index(), "The second item is at fault"),
                () -> assertEquals(TaskRefusal.INVALID_LINK_ARGS, violation.refusal(),
                        "The refusal is invalid_link_args"),
                () -> assertEquals("own_calls[1]: 'touches' names '%s', which the intent record and the outline do "
                        .formatted(identifier) + "not hold", violation.detail(),
                        "The refusal names the item and the identifier"));
    }

    @Test
    @DisplayName("are refused for a shortcut whose site is no path the task changed, naming the item")
    void aSiteOutsideTheChangedPathsIsRefused() {
        var changed = "module/" + text(8) + ".java";
        var other = "other/" + text(8) + ".java";

        var violation = OwnCallChecks.check(List.of(OwnCallGenerator.shortcut(other).build()),
                SubmitFixture.intent(), SubmitFixture.outline(), List.of(changed)).orElseThrow();

        var detail = violation.detail();
        assertAll("The site off the changed paths",
                () -> assertEquals(0, violation.index(), "The first item is at fault"),
                () -> assertEquals("own_calls[0]: 'site' names '%s', which is no path the task changed"
                        .formatted(other), violation.detail(), "The refusal names the item and the site"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new OwnCallChecks.Violation(-1, detail),
                        "An item has no negative index"));
    }

    @ParameterizedTest(name = "touches {0} decided by {1}")
    @CsvSource({"DC-2,operator", "DC-3,quorum"})
    @DisplayName("are refused when they touch a decision of the operator or of a quorum, naming the item")
    void aDecisionOfTheOperatorOrAQuorumIsNoOwnCall(String decision, String decider) {
        var calls = List.of(OwnCallGenerator.design().touches(List.of(SubmitFixture.ROLE_DECISION)).build(),
                OwnCallGenerator.design().touches(List.of("AC-1", decision)).build());

        var violation = OwnCallChecks.check(calls, SubmitFixture.intent(), SubmitFixture.outline(), List.of())
                .orElseThrow();

        assertAll("The decision that is not the role's",
                () -> assertEquals(1, violation.index(), "The second item is at fault"),
                () -> assertEquals(("own_calls[1]: 'touches' names '%s', a decision of the %s: ask it as a task "
                        + "question, ask:TASK-NNN").formatted(decision, decider), violation.detail(),
                        "The refusal names the item and the way out"));
    }

    @Test
    @DisplayName("are recorded with the whole call as the choice up to 64 characters, and cut beyond")
    void theChoiceOfTheRecord() {
        var atBound = text(64);
        var beyond = text(65);
        var operator = DecisionRecord.Decider.builder().kind(DeciderKind.OPERATOR)
                .channel(DecisionRecord.Channel.CLI).answer(DecisionRecord.AnswerKind.CHOSEN)
                .build();
        var context = OwnCallRecords.Context.builder().decider(operator);

        assertAll("The choice of the decision record",
                // The decision point is the contract of the record.
                () -> assertEquals("execute.own-call", OwnCallRecords.DECISION_POINT,
                        "The decision point has its name"),
                () -> assertEquals(atBound, OwnCallRecords.choice(atBound), "A call at the bound is kept whole"),
                () -> assertEquals(beyond.substring(0, 63) + "…", OwnCallRecords.choice(beyond),
                        "A call beyond the bound is cut to it"),
                () -> assertEquals(64, OwnCallRecords.choice(beyond).length(), "The cut choice fits the bound"),
                () -> assertThrows(IllegalArgumentException.class, context::build,
                        "An own call is decided by a role alone"));
    }
}
