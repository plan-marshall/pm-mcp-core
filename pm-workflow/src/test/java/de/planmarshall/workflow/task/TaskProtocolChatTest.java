/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.queue.QueueTaskRecord.TaskClass;
import de.planmarshall.core.role.RoleSkill;
import de.planmarshall.core.spi.ChatOfferBinding;

/**
 * The offer and submit rules of a {@code chat-reply} task (Model Work, Offer; The Chat Skill): it is offered on a
 * paused plan, only to the generation bound to its chat while one lives, never behind the plan's writer, a pause leaves
 * its reply, and its submit needs the chat skill.
 */
// Contract: the state id chat.reply, the chat skill's URI, the refusal code and the queue-task id grammar. The role,
// the entity and the plan are fixture data of TaskFixtures.
@EnableGeneratorController
@DisplayName("Task protocol, the chat-reply task")
class TaskProtocolChatTest {

    private static final String CHAT_TASK = "qt-00000000000000c1";
    private static final String WORK_TASK = "qt-00000000000000a1";
    private static final String CHAT_SKILL = "skill://pm/chat/SKILL.md";

    private final Set<String> paused = new HashSet<>();
    private final Map<String, String> bound = new HashMap<>();

    @BeforeEach
    void reseedFixtures() {
        TaskFixtures.reseed();
    }

    private static QueueTaskRecord chatTask() {
        return TaskFixtures.queued(CHAT_TASK, TaskFixtures.ROLE).taskClass(TaskClass.READ_ONLY)
                .stateId("chat.reply").entity("chat-reply-1").build();
    }

    private ChatOfferBinding binding() {
        ChatOfferBinding binding = createMock(ChatOfferBinding.class);
        expect(binding.generationOf(anyString()))
                .andAnswer(() -> Optional.ofNullable(bound.get((String) getCurrentArguments()[0]))).anyTimes();
        expect(binding.isChatGeneration(anyString()))
                .andAnswer(() -> bound.containsValue((String) getCurrentArguments()[0])).anyTimes();
        expect(binding.bindsChats()).andReturn(true).anyTimes();
        replay(binding);
        return binding;
    }

    private TaskProtocol protocol(QueueStore queue, TestLocks locks) {
        return TaskProtocol.builder(queue, locks).pause(TaskFixtures.pause(paused)).chatBinding(binding()).build();
    }

    @Test
    @DisplayName("a chat-reply task of a paused plan is offered, the plan's other task is not")
    void pausedPlanOffersTheChatTask(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(WORK_TASK, TaskFixtures.ROLE).build());
        queue.create(chatTask());
        paused.add(TaskFixtures.PLAN);
        bound.put(CHAT_TASK, TaskFixtures.GENERATION);
        var protocol = protocol(queue, locks);

        var first = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);
        var second = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), TaskFixtures.AT.plusSeconds(1));

        assertAll(
                () -> assertEquals(List.of(CHAT_TASK), TaskFixtures.offeredIds(first),
                        "the paused plan offers its chat-reply task"),
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), second,
                        "the paused plan's work task stays queued"));
    }

    @Test
    @DisplayName("a pause now leaves the leased chat-reply task and ends the plan's work attempt")
    void pauseNowLeavesTheReply(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(chatTask());
        queue.create(TaskFixtures.queued(WORK_TASK, TaskFixtures.REVIEWER).taskClass(TaskClass.READ_ONLY).build());
        bound.put(CHAT_TASK, TaskFixtures.GENERATION);
        var protocol = protocol(queue, locks);
        var chat = TaskFixtures.task(protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT));
        protocol.acknowledge(TaskFixtures.call(chat), TaskFixtures.AT.plusSeconds(1));
        protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR, TaskFixtures.REVIEWER), TaskFixtures.AT);

        paused.add(TaskFixtures.PLAN);
        var ended = protocol.pausePlan(TaskFixtures.PLAN, TaskFixtures.AT.plusSeconds(2));

        var reply = queue.read(CHAT_TASK).orElseThrow();
        assertAll(
                () -> assertEquals(1, ended, "the pause ends the work attempt alone"),
                () -> assertNotNull(reply.lease(), "the chat-reply task keeps its lease"),
                () -> assertEquals(Status.EXECUTING, reply.status(), "the reply goes on executing"),
                () -> assertEquals(Status.QUEUED, queue.read(WORK_TASK).orElseThrow().status(),
                        "the work task is queued again"));
    }

    @Test
    @DisplayName("a chat-reply task is offered only to the generation bound to its chat while one lives")
    void offeredToTheBoundGenerationOnly(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(chatTask());
        bound.put(CHAT_TASK, TaskFixtures.SUCCESSOR);
        var protocol = protocol(queue, locks);

        var other = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);
        var own = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), TaskFixtures.AT.plusSeconds(1));

        assertAll(
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), other,
                        "another worker of the role is not offered it"),
                () -> assertEquals(List.of(CHAT_TASK), TaskFixtures.offeredIds(own),
                        "the chat's generation is offered its turn"));
    }

    @Test
    @DisplayName("a chat's generation is offered no other task, and a turn bound to no generation waits for its chat's")
    void chatGenerationTakesNoOtherTask(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(WORK_TASK, TaskFixtures.ROLE).build());
        queue.create(chatTask());
        bound.put("qt-00000000000000c9", TaskFixtures.SUCCESSOR);
        var protocol = protocol(queue, locks);

        var chatWorker = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), TaskFixtures.AT);
        var roleWorker = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT.plusSeconds(1));
        var fresh = protocol.wait(TaskFixtures.waitFor(TaskFixtures.THIRD), TaskFixtures.AT.plusSeconds(2));

        assertAll(
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), chatWorker,
                        "another chat's generation takes neither task"),
                () -> assertEquals(List.of(WORK_TASK), TaskFixtures.offeredIds(roleWorker),
                        "the role's worker takes the work task"),
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), fresh,
                        "an unbound turn is offered to no role worker"));
    }

    @Test
    @DisplayName("the matched control: where no chat is bound, the turn is a task of its role")
    void withoutABindingTheTurnIsARoleTask(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(chatTask());
        var protocol = TaskProtocol.builder(queue, locks).pause(TaskFixtures.pause(paused)).build();

        var roleWorker = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);

        assertEquals(List.of(CHAT_TASK), TaskFixtures.offeredIds(roleWorker),
                "an unbound protocol offers the turn by role");
    }

    @Test
    @DisplayName("where no chat is bound, a pause holds the turn back like the plan's other work")
    void withoutABindingThePauseHoldsTheTurn(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(chatTask());
        paused.add(TaskFixtures.PLAN);
        var protocol = TaskProtocol.builder(queue, locks).pause(TaskFixtures.pause(paused)).build();

        var roleWorker = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);

        assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), roleWorker,
                "a role worker gets no turn of a paused plan");
    }

    @Test
    @DisplayName("a chat-reply task of class read_only never waits behind the plan's leased writer")
    void neverWaitsBehindTheWriter(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(WORK_TASK, TaskFixtures.ROLE).build());
        bound.put(CHAT_TASK, TaskFixtures.SUCCESSOR);
        var protocol = protocol(queue, locks);
        protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);
        queue.create(chatTask());

        var chat = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), TaskFixtures.AT.plusSeconds(1));

        assertEquals(List.of(CHAT_TASK), TaskFixtures.offeredIds(chat), "the chat turn is offered beside the writer");
    }

    @Test
    @DisplayName("a submit of a chat-reply task whose required set lacks the chat skill is refused skills_not_loaded")
    void submitWithoutTheChatSkillIsRefused(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(chatTask());
        bound.put(CHAT_TASK, TaskFixtures.GENERATION);
        var protocol = protocol(queue, locks);
        var call = TaskFixtures.call(
                TaskFixtures.task(protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT)));
        protocol.acknowledge(call, TaskFixtures.AT.plusSeconds(1));
        var roleSkill = new RoleSkill("skill://pm/role/replan/SKILL.md", "a".repeat(64));
        var chatSkill = new RoleSkill(CHAT_SKILL, "b".repeat(64));
        protocol.deliverSkills(TaskFixtures.GENERATION, List.of(roleSkill));

        var without = protocol.submit(call, List.of(roleSkill), TaskFixtures.AT.plusSeconds(2));
        var bare = protocol.submit(call, TaskFixtures.AT.plusSeconds(2));
        var undelivered = protocol.submit(call, List.of(roleSkill, chatSkill), TaskFixtures.AT.plusSeconds(2));
        protocol.deliverSkills(TaskFixtures.GENERATION, List.of(chatSkill));
        var with = protocol.submit(call, List.of(roleSkill, chatSkill), TaskFixtures.AT.plusSeconds(3));

        var refused = assertInstanceOf(CallResult.Refused.class, without, "a set without the chat skill is refused");
        assertAll(
                () -> assertEquals(TaskRefusal.SKILLS_NOT_LOADED, refused.refusal(),
                        "the refusal is skills_not_loaded"),
                () -> assertEquals(List.of(CHAT_SKILL), refused.missingSkills(), "the refusal names the chat skill"),
                () -> assertInstanceOf(CallResult.Refused.class, bare, "a submit with no set is refused too"),
                () -> assertInstanceOf(CallResult.Refused.class, undelivered,
                        "an undelivered chat skill refuses the submit"),
                () -> assertInstanceOf(CallResult.Accepted.class, with,
                        "the delivered chat skill lets the submit pass"));
    }
}
