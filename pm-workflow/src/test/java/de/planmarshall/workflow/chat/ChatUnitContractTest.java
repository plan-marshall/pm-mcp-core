/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.model.RoleUse;

/**
 * The contract of the compiled chat unit against a fixture copy of {@code chat.pmwf}: compiled only and never
 * designable, a called chat carries the caller's phase and exits ended or proposed, a hosted chat has its own state
 * and never touches its subject's state or call stack, one hosted chat per subject, and the task kind {@code chat-reply}
 * is of class {@code read_only}.
 */
@EnableGeneratorController
@DisplayName("Chat unit contract")
class ChatUnitContractTest {

    private static final String FIXTURE = "chat/chat.pmwf";

    private String subjectId;
    private ChatSubject subject;

    @BeforeEach
    void createSubject() {
        subjectId = "plan-" + Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT);
        subject = new ChatSubject.Plan(subjectId);
    }

    @Test
    @DisplayName("the compiled chat fixture satisfies the unit contract")
    void fixtureSatisfiesContract() throws Exception {
        var chat = parseFixture(UnitOrigin.DEFAULT);

        assertAll(
                () -> assertEquals("chat", chat.id(), "the fixture should be the chat unit"),
                () -> assertTrue(ChatUnitContract.validateUnit(chat).isEmpty(),
                        "the compiled chat fixture should have no violation"),
                () -> assertFalse(ChatUnitContract.isDesignable("chat"),
                        "the chat unit should never be designable"),
                () -> assertTrue(ChatUnitContract.isDesignable("remediation.qgate-findings"),
                        "a remediation unit should be designable"),
                () -> assertTrue(ChatUnitContract.isDesignable("landing.main"),
                        "a listed landing variant should be designable"),
                () -> assertAll("unknown axis variants",
                        () -> assertFalse(ChatUnitContract.isDesignable("landing.unknown"),
                                "an unknown landing variant should not be designable"),
                        () -> assertFalse(ChatUnitContract.isDesignable("method.unknown"),
                                "an unknown method variant should not be designable"),
                        () -> assertFalse(ChatUnitContract.isDesignable("ask.unknown"),
                                "an unknown ask variant should not be designable")),
                () -> assertEquals(ChatUnitContract.CALL_SITES, Set.of("decision.chat", "start.chat",
                                "start-epic.chat", "decomposition.chat", "review.chat"),
                        "the contract should name the five calling states"));
    }

    @Test
    @DisplayName("a designable chat unit is refused by the contract")
    void designableChatUnitIsRefused() throws Exception {
        var designable = parseFixture(UnitOrigin.PROJECT);

        var violations = ChatUnitContract.validateUnit(designable);

        assertTrue(violations.contains(ChatUnitContract.UNIT_NOT_DESIGNABLE),
                "a designable chat unit should be refused as not designable");
    }

    @Test
    @DisplayName("a chat unit whose frontmatter names another exit is refused")
    void frontmatterExitMismatchIsRefused() throws Exception {
        var mismatched = parse(readFixture().replace("exit: ended", "exit: bogus"), UnitOrigin.DEFAULT);

        var violations = ChatUnitContract.validateUnit(mismatched);

        assertTrue(violations.contains(ChatUnitContract.EXIT_CONTRACT_MISMATCH),
                "a frontmatter exit outside the contract should be refused");
    }

    @Test
    @DisplayName("a called chat reports the phase it is called in")
    void calledChatReportsCallerPhase() throws Exception {
        var chat = parseFixture(UnitOrigin.DEFAULT);
        var caller = parse("""
                ---
                name: phase-5-execute
                description: A phase unit written for the contract test.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow phase-5-execute version 1 format 1
                scope subworkflow
                entry main -> decision.chat

                state decision.chat
                    call chat entry open
                        ended -> done
                        proposed -> done

                state done terminal done success
                """, UnitOrigin.DEFAULT);

        var phase = ChatUnitContract.calledChatPhase(caller, Map.of("chat", chat));

        assertAll(
                () -> assertEquals(Optional.of(Phase.EXECUTE), phase,
                        "the called chat should carry the caller's phase"),
                () -> assertTrue(Phase.ofUnit("phase-5-execute").isPresent(),
                        "the caller should be a phase unit"));
    }

    @Test
    @DisplayName("a hosted chat keeps its own state and leaves the subject's state and call stack untouched")
    void hostedChatLeavesSubjectUntouched() {
        var hosts = new ChatUnitContract.HostedChats();
        var position = generatedPosition();
        var chatId = CoreGenerators.chatIds().next();

        var opened = hosts.open(subject, chatId, position);
        var advanced = hosts.advance(subject, "chat.turn");

        assertAll(
                () -> assertEquals("chat.open", opened.state(), "the hosted chat starts in its own state"),
                () -> assertEquals("chat.turn", advanced.state(), "the hosted chat advances its own state"),
                () -> assertEquals(chatId, advanced.chatId(), "the hosted chat keeps its id"),
                () -> assertEquals(position.currentState(), advanced.subjectPosition().currentState(),
                        "the subject's current state should be untouched"),
                () -> assertEquals(position.callStack(), advanced.subjectPosition().callStack(),
                        "the subject's call stack should be untouched"),
                () -> assertEquals(position, advanced.subjectPosition(),
                        "the subject's position should be the opened one"),
                () -> assertEquals(Optional.of(advanced), hosts.find(subject),
                        "the host should find the open hosted chat"));
    }

    @Test
    @DisplayName("a second hosted chat on one subject is refused")
    void secondHostedChatOnOneSubjectIsRefused() {
        var hosts = new ChatUnitContract.HostedChats();
        var position = generatedPosition();
        hosts.open(subject, CoreGenerators.chatIds().next(), position);
        var secondId = CoreGenerators.chatIds().next();

        var refusal = assertThrows(IllegalStateException.class,
                () -> hosts.open(subject, secondId, position),
                "a second hosted chat should be refused");
        hosts.close(subject);

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("already open"),
                        "the refusal should name the open chat"),
                () -> assertTrue(hosts.find(subject).isEmpty(),
                        "closing should release the subject's hosted chat"));
    }

    @Test
    @DisplayName("the task kind chat-reply reads as class read_only")
    void chatReplyKindIsReadOnly() {
        var classes = RoleUse.classesOf("chat-reply");
        var use = RoleUse.forModelJob("chat.reply", "chat-reply", "replan");

        assertAll(
                () -> assertEquals(Set.of(RoleClass.READ_ONLY), classes,
                        "the chat-reply kind should require read_only"),
                () -> assertEquals(Set.of(RoleClass.READ_ONLY), RoleUse.DECLARED_CLASSES.get("chat-reply"),
                        "the chat-reply kind should be declared in the table"),
                () -> assertEquals("chat-reply", RoleUse.CHAT_REPLY,
                        "the role use should name the chat-reply constant"),
                () -> assertEquals(Set.of(RoleClass.READ_ONLY), use.acceptedClasses(),
                        "a chat-reply model job should accept read_only"));
    }

    private static ChatUnitContract.SubjectPosition generatedPosition() {
        var state = CoreGenerators.lowerCaseWords(2, 8).next() + ".state";
        var callStack = List.of(CoreGenerators.lowerCaseWords(2, 8).next(),
                CoreGenerators.lowerCaseWords(2, 8).next());
        return new ChatUnitContract.SubjectPosition(state, callStack);
    }

    private static WorkflowDefinition parseFixture(UnitOrigin origin) throws IOException {
        return parse(readFixture(), origin);
    }

    private static WorkflowDefinition parse(String source, UnitOrigin origin) {
        var result = WorkflowParser.parse(FIXTURE, source, origin);
        return assertInstanceOf(ParseResult.Parsed.class, result, "the chat fixture should parse")
                .definition();
    }

    private static String readFixture() throws IOException {
        try (var in = ChatUnitContractTest.class.getClassLoader().getResourceAsStream(FIXTURE)) {
            assertNotNull(in, "the chat fixture should be on the test classpath");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
