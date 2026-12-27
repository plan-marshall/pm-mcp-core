/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.profile.WorkerParameters;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.spi.ChatCorePort;
import de.planmarshall.core.spi.WorkerEndPort.EndRequest;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.WorkerState.ContextTokens;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.launch.PromptComposer;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.worker.ChatWorkerBinding.Reprime;
import de.planmarshall.runtime.worker.ChatWorkerBinding.Serving;

@EnableGeneratorController
@DisplayName("Chat worker binding")
class ChatWorkerBindingTest {

    /** The token budget of the fixture's warm role. */
    private static final int TOKEN_BUDGET = 20_000;

    /** The bound of a wait for another thread, in seconds. */
    private static final long BOUND_SECONDS = 10;

    private static final WorkerParameters PARAMETERS = new WorkerParameters(true, 270, false, 600, 3, 300, false);

    @TempDir
    Path base;

    private SupervisorTestFixture fixture;

    private SupervisorEnvironment environment;

    private WorkerSupervisor supervisor;

    private WorkerEnding ending;

    private ChatCorePort core;

    private ChatWorkerBinding binding;

    private ChatCorePort.Chat planChat;

    private Path checkout;

    private String coreText;

    @BeforeEach
    void setUp() throws IOException {
        fixture = new SupervisorTestFixture(base);
        environment = fixture.environment(SupervisorEnvironment.StartGuard.open(),
                SupervisorEnvironment.EligibilityGate.open());
        supervisor = new WorkerSupervisor(environment);
        ending = new WorkerEnding(environment, () -> false, () -> {
        });
        checkout = Files.createDirectories(base.resolve("checkout"));
        coreText = "core-" + Generators.letterStrings(20, 60).next();
        planChat = new ChatCorePort.Chat(CoreGenerators.chatIds().next(),
                new ChatRecord.Subject(ChatRecord.SubjectKind.PLAN, fixture.plan),
                new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, fixture.plan));
    }

    /** Binds the port mock that renders the fixture core the given number of times, and no more. */
    private void renders(ChatCorePort.Chat chat, int times) {
        core = createMock(ChatCorePort.class);
        if (times > 0) {
            expect(core.render(chat)).andReturn(new ChatCorePort.Core(coreText, 12, SupervisorTestFixture.NOW))
                    .times(times);
        }
        replay(core);
        binding = new ChatWorkerBinding(supervisor, ending, core);
    }

    /** Binds the port mock that renders the fixture core for either of two chats, as often as it is asked. */
    private void rendersEither(ChatCorePort.Chat first, ChatCorePort.Chat second) {
        core = createMock(ChatCorePort.class);
        var rendered = new ChatCorePort.Core(coreText, 12, SupervisorTestFixture.NOW);
        expect(core.render(first)).andReturn(rendered).atLeastOnce();
        expect(core.render(second)).andReturn(rendered).atLeastOnce();
        replay(core);
        binding = new ChatWorkerBinding(supervisor, ending, core);
    }

    private static ChatCorePort.Chat epicChat() {
        var epic = RuntimeGenerators.planIds().next();
        return new ChatCorePort.Chat(CoreGenerators.chatIds().next(),
                new ChatRecord.Subject(ChatRecord.SubjectKind.EPIC, epic),
                new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, epic));
    }

    private EffectiveRole warmRole() {
        return fixture.role(RoleClass.WRITER, RoleForm.WARM, 1);
    }

    private ChatWorkerBinding.Turn turn(ChatCorePort.Chat chat, EffectiveRole role) {
        return ChatWorkerBinding.Turn.builder()
                .queueTaskId(RuntimeGenerators.queueTaskIds().next())
                .chat(chat)
                .role(role)
                .form(RoleForm.WARM)
                .planWorktree(fixture.workdir)
                .projectCheckout(checkout)
                .stateSkills(List.of(PromptComposer.CHAT))
                .domainSkills(List.of())
                .endedWork(false)
                .changedPaths(0)
                .build();
    }

    private Serving.Warm warm(ChatWorkerBinding.Turn turn) {
        return assertInstanceOf(Serving.Warm.class, binding.serve(turn), "a warm generation serves the turn");
    }

    private WorkerGeneration generation(String generationId) {
        return supervisor.generation(generationId).orElseThrow();
    }

    @Nested
    @DisplayName("the generation of an open chat")
    class Bound {

        @Test
        @DisplayName("the first turn starts one warm generation bound to the chat, read_only and primed with the core")
        void firstTurnStartsTheChatsGeneration() {
            renders(planChat, 1);

            var served = warm(turn(planChat, warmRole()));

            var generation = generation(served.generationId());
            var start = fixture.starts.getFirst();
            assertAll("the chat's generation",
                    () -> assertEquals(Optional.of(Reprime.FIRST_TURN), served.reprimed(),
                            "the first turn primes the generation"),
                    () -> assertEquals(planChat.chatId(), generation.chat(), "the generation names its chat"),
                    () -> assertEquals(RoleForm.WARM, generation.form(), "the chat's generation is warm"),
                    () -> assertEquals(1, fixture.starts.size(), "one worker is started for the chat"),
                    () -> assertEquals(RoleClass.READ_ONLY, start.roleClass(),
                            "a writer role runs read_only for a chat"),
                    () -> assertTrue(start.launch().prompt().text().contains(coreText),
                            "the launch prompt holds the pushed core"));
            verify(core);
        }

        @Test
        @DisplayName("the matched control: the next turn is served by the same generation, and nothing is primed again")
        void nextTurnIsServedByTheSameGeneration() {
            renders(planChat, 1);
            var first = warm(turn(planChat, warmRole()));

            var second = warm(turn(planChat, warmRole()).toBuilder()
                    .changedPaths(ChatWorkerBinding.OFFER_BOUND_PATHS).build());

            assertAll("the same generation",
                    () -> assertEquals(first.generationId(), second.generationId(),
                            "the chat's generation serves the next turn"),
                    () -> assertEquals(Optional.empty(), second.reprimed(), "a live generation is not primed again"),
                    () -> assertEquals(1, fixture.starts.size(), "no second worker is started"));
            verify(core);
        }

        @Test
        @DisplayName("a plan's chat runs in the plan worktree")
        void planChatRunsInThePlanWorktree() {
            renders(planChat, 1);

            var served = warm(turn(planChat, warmRole()));

            var generation = generation(served.generationId());
            assertAll("the working directory of a plan's chat",
                    () -> assertEquals(LaunchRequest.WorkdirKind.PLAN_WORKTREE, generation.workdirKind(),
                            "a plan's chat runs in its worktree"),
                    () -> assertEquals(fixture.workdir, fixture.starts.getFirst().launch().workingDirectory(),
                            "the launch is fixed to the worktree"));
        }

        @Test
        @DisplayName("an epic's chat runs in the project checkout, whatever worktree is named")
        void epicChatRunsInTheProjectCheckout() {
            var epic = RuntimeGenerators.planIds().next();
            var epicChat = new ChatCorePort.Chat(CoreGenerators.chatIds().next(),
                    new ChatRecord.Subject(ChatRecord.SubjectKind.EPIC, epic),
                    new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, epic));
            renders(epicChat, 1);

            var served = warm(turn(epicChat, warmRole()));

            var generation = generation(served.generationId());
            assertAll("the working directory of an epic's chat",
                    () -> assertEquals(LaunchRequest.WorkdirKind.PROJECT_CHECKOUT, generation.workdirKind(),
                            "an epic's chat runs in the checkout"),
                    () -> assertEquals(checkout, fixture.starts.getFirst().launch().workingDirectory(),
                            "the launch is fixed to the checkout"));
        }

        @Test
        @DisplayName("a plan's chat without a plan worktree runs in the project checkout")
        void planChatWithoutAWorktreeRunsInTheCheckout() {
            renders(planChat, 1);

            var served = warm(turn(planChat, warmRole()).toBuilder().planWorktree(null).build());

            var generation = generation(served.generationId());
            assertAll("the working directory without a worktree",
                    () -> assertEquals(LaunchRequest.WorkdirKind.PROJECT_CHECKOUT, generation.workdirKind(),
                            "a chat without a worktree runs in the checkout"),
                    () -> assertEquals(checkout, fixture.starts.getFirst().launch().workingDirectory(),
                            "the launch is fixed to the checkout"),
                    () -> assertEquals(planChat.chatId(), generation.chat(), "the generation is the chat's own"));
        }

        @Test
        @DisplayName("the turn's task belongs to the chat's generation while it lives, and to none once it is lost")
        void turnBelongsToTheChatsGeneration() {
            renders(planChat, 1);
            var chatTurn = turn(planChat, warmRole());
            var served = warm(chatTurn);
            var other = supervisor.start(List.of(fixture.warmRequest(
                    fixture.role("planner", RoleClass.WRITER, RoleForm.WARM, 1), fixture.workdir))).getFirst();
            var otherId = assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, other,
                    "a worker of another role is started").generation().generationId();
            var whileLive = binding.generationOf(chatTurn.queueTaskId());

            supervisor.replaced(generation(served.generationId()).withLifecycle(WorkerLifecycle.LOST));

            assertAll("the offer binding",
                    () -> assertEquals(Optional.of(served.generationId()), whileLive,
                            "the turn belongs to the chat's generation"),
                    () -> assertTrue(binding.isChatGeneration(served.generationId()),
                            "the chat's generation takes its chat alone"),
                    () -> assertFalse(binding.isChatGeneration(otherId), "another worker is no chat generation"),
                    () -> assertEquals(Optional.empty(), binding.generationOf(chatTurn.queueTaskId()),
                            "a lost generation binds no turn"));
        }

        @Test
        @DisplayName("an offer is answered while a chat's start writes its record, and knows the starting generation")
        void offerDuringTheRecordWriteOfAStart() {
            var secondChat = epicChat();
            rendersEither(planChat, secondChat);
            var firstTurn = turn(planChat, warmRole());
            var first = warm(firstTurn);
            var queue = QueueStore.ofProject(base, fixture.project, new FileLockManager(_ -> {
            }));
            var offering = new CountDownLatch(1);
            var spawning = new CountDownLatch(1);
            var starting = new AtomicReference<String>();
            // the job runner writes the record of a project's worker under the queue lock of the project
            fixture.startHook = start -> {
                starting.set(start.launch().generationId());
                spawning.countDown();
                queue.updateAll(records -> records);
            };

            // virtual threads: a blocked pair fails the bound and holds back neither the test nor the JVM
            var offer = CompletableFuture.supplyAsync(() -> {
                var answers = new AtomicReference<Answers>();
                queue.updateAll(records -> {
                    offering.countDown();
                    await(spawning);
                    answers.set(new Answers(binding.generationOf(firstTurn.queueTaskId()).orElseThrow(),
                            binding.isChatGeneration(starting.get())));
                    return records;
                });
                return answers.get();
            }, Thread::startVirtualThread);
            await(offering);
            var start = CompletableFuture.supplyAsync(() -> binding.serve(turn(secondChat, warmRole())),
                    Thread::startVirtualThread);

            assertAll("neither thread waits for the other",
                    () -> assertEquals(new Answers(first.generationId(), true),
                            assertDoesNotThrow(() -> offer.get(BOUND_SECONDS, TimeUnit.SECONDS),
                                    "the offer ends within its bound"),
                            "the offer knows the bound and the starting chat"),
                    () -> assertInstanceOf(Serving.Warm.class,
                            assertDoesNotThrow(() -> start.get(BOUND_SECONDS, TimeUnit.SECONDS),
                                    "the start ends within its bound"), "the second chat is served"));
        }

        @Test
        @DisplayName("a generation whose start was refused is no chat's")
        void refusedStartIsNoChatGeneration() {
            renders(planChat, 1);
            fixture.refuseStart = true;

            var serving = binding.serve(turn(planChat, warmRole()));

            assertAll("a refused start",
                    () -> assertInstanceOf(Serving.Declined.class, serving, "the turn is declined"),
                    () -> assertFalse(binding.isChatGeneration(fixture.starts.getFirst().launch().generationId()),
                            "the refused generation is no chat's"));
        }

        private static void await(CountDownLatch latch) {
            assertTrue(assertDoesNotThrow(() -> latch.await(BOUND_SECONDS, TimeUnit.SECONDS),
                    "the wait is not interrupted here"), "the other thread arrives in time");
        }

        /** What the binding answered inside the queue transaction of an offer. */
        private record Answers(String generationOfTurn, boolean startingIsChat) {
        }
    }

    @Nested
    @DisplayName("the release of an idle generation")
    class Release {

        @Test
        @DisplayName("the generation is released after the idle release of 600 s, and the next turn primes a new one")
        void idleGenerationIsReleasedAfterTheIdleRelease() {
            renders(planChat, 2);
            var chatTurn = turn(planChat, warmRole());
            var first = warm(chatTurn);
            binding.turnClosed(chatTurn.queueTaskId());
            fixture.advance(ChatWorkerBinding.IDLE_RELEASE.minusSeconds(1));
            var beforeTheBound = ending.endRequested(first.generationId());

            fixture.advance(Duration.ofSeconds(1));
            var releasedAtTheBound = ending.requestedCause(first.generationId());
            var next = warm(turn(planChat, warmRole()));

            assertAll("the idle release",
                    () -> assertFalse(beforeTheBound, "the generation lives before the idle release"),
                    () -> assertEquals(Optional.of(EndCause.RECYCLE), releasedAtTheBound,
                            "the idle generation is released at 600 s"),
                    () -> assertNotEquals(first.generationId(), next.generationId(),
                            "the next turn is served by a new generation"),
                    () -> assertEquals(Optional.of(Reprime.RELEASED), next.reprimed(),
                            "the new generation is primed after the release"),
                    () -> assertEquals(planChat.chatId(), generation(next.generationId()).chat(),
                            "the new generation is the chat's own"));
            verify(core);
        }

        @Test
        @DisplayName("the matched control: a turn within the idle release keeps the generation")
        void turnWithinTheIdleReleaseKeepsTheGeneration() {
            renders(planChat, 1);
            var chatTurn = turn(planChat, warmRole());
            var first = warm(chatTurn);
            binding.turnClosed(chatTurn.queueTaskId());
            fixture.advance(ChatWorkerBinding.IDLE_RELEASE.minusSeconds(1));

            var second = warm(turn(planChat, warmRole()));
            fixture.advance(ChatWorkerBinding.IDLE_RELEASE.minusSeconds(1));

            assertAll("a turn within the idle release",
                    () -> assertEquals(first.generationId(), second.generationId(),
                            "the generation serves the turn in time"),
                    () -> assertFalse(ending.endRequested(first.generationId()),
                            "an open turn holds the idle release off"));
        }

        @Test
        @DisplayName("under slot pressure the idle chat generation is released at once, before another idle worker")
        void slotPressureReleasesTheChatGenerationFirst() {
            renders(planChat, 1);
            var plannerRole = fixture.role("planner", RoleClass.WRITER, RoleForm.WARM, 1);
            var planner = assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class,
                    supervisor.start(List.of(fixture.warmRequest(plannerRole, fixture.workdir))).getFirst(),
                    "an idle worker of another role is started").generation();
            supervisor.replaced(planner.withLifecycle(WorkerLifecycle.WAITING).withIdleWakeups(2L));
            var served = warm(turn(planChat, warmRole()));
            supervisor.replaced(generation(served.generationId()).withLifecycle(WorkerLifecycle.WAITING));
            var recycling = new WorkerRecycling(environment, ending, supervisor::generations,
                    _ -> Optional.of(new RoleArtifact.Recycling(null, TOKEN_BUDGET, null)), fixture.tasks, PARAMETERS);
            fixture.waitingRole = "implementer";

            var cause = recycling.yieldIdleSlot();

            assertAll("the yield under slot pressure",
                    () -> assertEquals(Optional.of(RecycleCause.IDLE_YIELD), cause, "an idle slot is yielded"),
                    () -> assertTrue(ending.endRequested(served.generationId()),
                            "the chat's idle generation is released"),
                    () -> assertFalse(ending.endRequested(planner.generationId()),
                            "the other idle worker keeps its slot"));
        }
    }

    @Nested
    @DisplayName("the close of a turn")
    class Closed {

        @Test
        @DisplayName("the close of a task the binding does not know leaves the open turn and its generation")
        void closeOfAnUnknownTaskChangesNothing() {
            renders(planChat, 1);
            var open = turn(planChat, warmRole());
            var served = warm(open);

            binding.turnClosed(RuntimeGenerators.queueTaskIds().next());
            fixture.advance(ChatWorkerBinding.IDLE_RELEASE);

            assertAll("an unknown task's close",
                    () -> assertEquals(Optional.of(served.generationId()), binding.generationOf(open.queueTaskId()),
                            "the open turn stays bound to its generation"),
                    () -> assertFalse(ending.endRequested(served.generationId()),
                            "no idle release is armed for the generation"));
        }

        @Test
        @DisplayName("the idle release counts from the close of the last open turn of the generation")
        void idleReleaseCountsFromTheLastClose() {
            renders(planChat, 1);
            var earlier = turn(planChat, warmRole());
            var later = turn(planChat, warmRole());
            var served = warm(earlier);
            warm(later);

            binding.turnClosed(earlier.queueTaskId());
            fixture.advance(ChatWorkerBinding.IDLE_RELEASE);
            var whileATurnIsOpen = ending.endRequested(served.generationId());
            binding.turnClosed(later.queueTaskId());
            fixture.advance(ChatWorkerBinding.IDLE_RELEASE);

            assertAll("the close of one of two turns",
                    () -> assertFalse(whileATurnIsOpen, "an open turn holds the idle release off"),
                    () -> assertEquals(Optional.of(EndCause.RECYCLE), ending.requestedCause(served.generationId()),
                            "the generation is released after the last close"));
        }

        @Test
        @DisplayName("of two chats each generation is released by the close of its own chat's turn")
        void eachChatsGenerationIsReleasedByItsOwnClose() {
            var epicChat = epicChat();
            rendersEither(planChat, epicChat);
            var planTurn = turn(planChat, warmRole());
            var epicTurn = turn(epicChat, warmRole());
            var ofThePlan = warm(planTurn);
            var ofTheEpic = warm(epicTurn);

            binding.turnClosed(epicTurn.queueTaskId());
            fixture.advance(ChatWorkerBinding.IDLE_RELEASE);
            var planEndedByTheEpicsClose = ending.endRequested(ofThePlan.generationId());
            var epicEnded = ending.requestedCause(ofTheEpic.generationId());
            binding.turnClosed(planTurn.queueTaskId());
            fixture.advance(ChatWorkerBinding.IDLE_RELEASE);

            assertAll("the closes of two chats",
                    () -> assertNotEquals(ofThePlan.generationId(), ofTheEpic.generationId(),
                            "each chat has a generation of its own"),
                    () -> assertEquals(Optional.of(EndCause.RECYCLE), epicEnded,
                            "the epic chat's generation is released"),
                    () -> assertFalse(planEndedByTheEpicsClose, "the other chat's close releases nothing"),
                    () -> assertEquals(Optional.of(EndCause.RECYCLE), ending.requestedCause(ofThePlan.generationId()),
                            "the plan chat's own close releases it"));
        }

        @Test
        @DisplayName("the close of a fresh worker's turn unbinds it and leaves the generation of another chat")
        void closeOfAFreshTurnLeavesTheOtherChat() {
            var epicChat = epicChat();
            rendersEither(planChat, epicChat);
            var open = turn(planChat, warmRole());
            var served = warm(open);
            var freshTurn = turn(epicChat, warmRole()).toBuilder()
                    .form(RoleForm.FRESH).envelope(fixture.envelope()).build();
            var fresh = assertInstanceOf(Serving.Fresh.class, binding.serve(freshTurn),
                    "the epic chat's turn is served fresh");
            var beforeTheClose = binding.generationOf(freshTurn.queueTaskId());

            binding.turnClosed(freshTurn.queueTaskId());
            fixture.advance(ChatWorkerBinding.IDLE_RELEASE);

            assertAll("the close of a fresh turn",
                    () -> assertEquals(Optional.of(fresh.generationId()), beforeTheClose,
                            "the fresh worker is offered its turn"),
                    () -> assertEquals(Optional.empty(), binding.generationOf(freshTurn.queueTaskId()),
                            "the closed turn is bound no more"),
                    () -> assertFalse(ending.endRequested(served.generationId()),
                            "the other chat's generation is left"),
                    () -> assertEquals(Optional.of(served.generationId()), binding.generationOf(open.queueTaskId()),
                            "the other chat's turn stays bound"));
        }
    }

    @Nested
    @DisplayName("the state the binding keeps")
    class State {

        @Test
        @DisplayName("the end of a chat the binding never served ends nothing")
        void endOfAnUnknownChatEndsNothing() {
            renders(planChat, 1);
            var open = turn(planChat, warmRole());
            var served = warm(open);

            binding.chatEnded(CoreGenerators.chatIds().next());

            assertAll("an unknown chat's end",
                    () -> assertFalse(ending.endRequested(served.generationId()),
                            "the served chat's generation is not ended"),
                    () -> assertEquals(Optional.of(served.generationId()), binding.generationOf(open.queueTaskId()),
                            "the served chat's turn stays bound"));
        }

        @Test
        @DisplayName("a turn with a negative number of changed paths is refused")
        void negativeChangedPathsAreRefused() {
            var negative = turn(planChat, warmRole()).toBuilder().changedPaths(-Generators.integers(1, 1000).next());

            var refused = assertThrows(IllegalArgumentException.class, negative::build,
                    "a negative count of paths is refused");

            assertTrue(refused.getMessage().contains("changedPaths"), "the refusal names the member");
        }

        @Test
        @DisplayName("a context below the role's token budget keeps the generation, and nothing is primed again")
        void contextBelowTheBudgetKeepsTheGeneration() {
            renders(planChat, 1);
            var opening = turn(planChat, warmRole());
            var first = warm(opening);
            binding.turnClosed(opening.queueTaskId());
            supervisor.replaced(generation(first.generationId())
                    .withContextTokens(ContextTokens.measured(TOKEN_BUDGET - 1)));

            var next = warm(turn(planChat, warmRole()));

            assertAll("a context below the budget",
                    () -> assertEquals(first.generationId(), next.generationId(),
                            "the generation serves the next turn"),
                    () -> assertEquals(Optional.empty(), next.reprimed(), "one token below the budget primes nothing"));
            verify(core);
        }

        @Test
        @DisplayName("an ended chat ends its generation, and its next turn would be a first turn")
        void endedChatIsForgotten() {
            renders(planChat, 2);
            var chatTurn = turn(planChat, warmRole());
            var first = warm(chatTurn);

            binding.chatEnded(planChat.chatId());
            var again = warm(turn(planChat, warmRole()));

            assertAll("an ended chat",
                    () -> assertEquals(Optional.of(EndCause.RECYCLE), ending.requestedCause(first.generationId()),
                            "the ended chat's generation is ended"),
                    () -> assertEquals(Optional.empty(), binding.generationOf(chatTurn.queueTaskId()),
                            "the ended chat's turn is bound no more"),
                    () -> assertEquals(Optional.of(Reprime.FIRST_TURN), again.reprimed(),
                            "nothing of the ended chat is kept"));
        }

        @Test
        @DisplayName("an ended chat ends the fresh worker that still serves a turn of it")
        void endedChatEndsItsFreshWorker() {
            renders(planChat, 1);
            var freshTurn = turn(planChat, warmRole()).toBuilder()
                    .form(RoleForm.FRESH).envelope(fixture.envelope()).build();
            var fresh = assertInstanceOf(Serving.Fresh.class, binding.serve(freshTurn), "the turn is served fresh");

            binding.chatEnded(planChat.chatId());

            assertAll("the fresh worker of an ended chat",
                    () -> assertEquals(Optional.of(EndCause.RECYCLE), ending.requestedCause(fresh.generationId()),
                            "the fresh worker is ended with its chat"),
                    () -> assertEquals(Optional.empty(), binding.generationOf(freshTurn.queueTaskId()),
                            "the ended chat's fresh turn is bound no more"));
        }

        @Test
        @DisplayName("a generation that still writes a reply is not replaced under it")
        void openTurnHoldsTheReprimeOff() {
            renders(planChat, 2);
            var open = turn(planChat, warmRole());
            var first = warm(open);
            var overBound = turn(planChat, warmRole()).toBuilder()
                    .changedPaths(ChatWorkerBinding.OFFER_BOUND_PATHS + 1).build();

            var during = warm(overBound);
            var endedDuring = ending.endRequested(first.generationId());
            binding.turnClosed(open.queueTaskId());
            binding.turnClosed(overBound.queueTaskId());
            var after = warm(turn(planChat, warmRole()).toBuilder()
                    .changedPaths(ChatWorkerBinding.OFFER_BOUND_PATHS + 1).build());

            assertAll("a re-prime cause during an open turn",
                    () -> assertEquals(first.generationId(), during.generationId(),
                            "the open turn's generation serves it"),
                    () -> assertEquals(Optional.empty(), during.reprimed(), "no re-prime under an open reply"),
                    () -> assertFalse(endedDuring, "the writing generation is not ended"),
                    () -> assertEquals(Optional.of(Reprime.CHANGED_PATHS), after.reprimed(),
                            "the next turn after the close re-primes"));
        }

        @Test
        @DisplayName("a re-prime whose start is declined keeps its cause for the turn that is served")
        void declinedReprimeKeepsItsCause() {
            renders(planChat, 3);
            var firstTurn = turn(planChat, warmRole());
            var first = warm(firstTurn);
            binding.turnClosed(firstTurn.queueTaskId());
            supervisor.replaced(generation(first.generationId())
                    .withConfigurationDigest(RuntimeGenerators.sha256Digests().next()));
            fixture.grant = false;
            var declined = binding.serve(turn(planChat, warmRole()));
            fixture.grant = true;

            var served = warm(turn(planChat, warmRole()));

            assertAll("a declined re-prime",
                    () -> assertInstanceOf(Serving.Declined.class, declined, "the start without a slot is declined"),
                    () -> assertEquals(Optional.of(Reprime.CONFIGURATION_CHANGED), served.reprimed(),
                            "the served turn names the first cause"));
        }
    }

    @Nested
    @DisplayName("the bounds of the chat's generation")
    class Bounds {

        /** The harness's bound on empty waits, which no chat's generation is ended by. */
        private static final int IDLE_WAKEUPS = 3;

        private EffectiveRole roleWithoutRecycling() {
            return fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
        }

        private WorkerRecycling recycling() {
            return new WorkerRecycling(environment, ending, supervisor::generations,
                    _ -> Optional.of(new RoleArtifact.Recycling(null, TOKEN_BUDGET, null)), fixture.tasks, PARAMETERS,
                    binding::holdsTurn);
        }

        private Serving.Warm closedFirstTurn(EffectiveRole role) {
            var opening = turn(planChat, role);
            var served = warm(opening);
            binding.turnClosed(opening.queueTaskId());
            return served;
        }

        @Test
        @DisplayName("the chat of a role without recycling is primed anew at the role's context budget")
        void contextBudgetReprimesARoleWithoutRecycling() {
            renders(planChat, 2);
            var role = roleWithoutRecycling();
            var first = closedFirstTurn(role);
            supervisor.replaced(generation(first.generationId())
                    .withContextTokens(ContextTokens.measured(role.contextBudgetTokens())));

            var next = warm(turn(planChat, role));

            assertAll("the context budget of a role without recycling",
                    () -> assertEquals(Optional.of(Reprime.TOKEN_BUDGET), next.reprimed(),
                            "the reached budget primes a new generation"),
                    () -> assertNotEquals(first.generationId(), next.generationId(),
                            "a new generation serves the turn"));
            verify(core);
        }

        @Test
        @DisplayName("the matched control: one token below the context budget keeps the generation")
        void belowTheContextBudgetKeepsTheGeneration() {
            renders(planChat, 1);
            var role = roleWithoutRecycling();
            var first = closedFirstTurn(role);
            supervisor.replaced(generation(first.generationId())
                    .withContextTokens(ContextTokens.measured(role.contextBudgetTokens() - 1)));

            var next = warm(turn(planChat, role));

            assertEquals(first.generationId(), next.generationId(), "the generation serves the next turn");
            verify(core);
        }

        @Test
        @DisplayName("a role's own token budget stands before its larger context budget")
        void tokenBudgetStandsBeforeTheContextBudget() {
            renders(planChat, 2);
            var first = closedFirstTurn(warmRole());
            supervisor.replaced(generation(first.generationId())
                    .withContextTokens(ContextTokens.measured(TOKEN_BUDGET)));

            var next = warm(turn(planChat, warmRole()));

            assertEquals(Optional.of(Reprime.TOKEN_BUDGET), next.reprimed(),
                    "the declared recycling budget decides");
        }

        @Test
        @DisplayName("empty waits past the idle wake-ups leave the chat's generation, the idle release ends it")
        void idleWakeUpsNeverEndTheChatsGeneration() {
            renders(planChat, 1);
            var served = closedFirstTurn(warmRole());
            var recycling = recycling();
            var last = generation(served.generationId()).withLifecycle(WorkerLifecycle.WAITING);

            for (var wait = 1; wait <= IDLE_WAKEUPS + 2; wait++) {
                last = last.withIdleWakeups(recycling.waitAgain(last).idleWakeups());
            }
            var wakeUps = last.idleWakeups();
            var endedByWaits = ending.endRequested(served.generationId());
            fixture.advance(ChatWorkerBinding.IDLE_RELEASE);

            assertAll("the empty waits of a chat's generation",
                    () -> assertEquals(IDLE_WAKEUPS + 2L, wakeUps, "every empty wait is still counted"),
                    () -> assertFalse(endedByWaits, "no number of empty waits ends the generation"),
                    () -> assertEquals(Optional.of(EndCause.RECYCLE), ending.requestedCause(served.generationId()),
                            "the chat idle release ends it"));
        }

        @Test
        @DisplayName("the matched control: a warm worker without a chat ends at the idle wake-ups")
        void idleWakeUpsEndAWorkerWithoutAChat() {
            renders(planChat, 0);
            var planner = assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class,
                    supervisor.start(List.of(fixture.warmRequest(
                            fixture.role("planner", RoleClass.WRITER, RoleForm.WARM, 1), fixture.workdir)))
                            .getFirst(), "a worker without a chat is started").generation();

            var result = recycling().waitAgain(planner.withLifecycle(WorkerLifecycle.WAITING)
                    .withIdleWakeups(IDLE_WAKEUPS - 1L));

            assertEquals(RecycleCause.IDLE, result.recycleCause(), "the idle bound ends the other worker");
        }

        @Test
        @DisplayName("a generation with a served turn nobody has taken is passed over by the yield")
        void yieldPassesOverAServedTurn() {
            renders(planChat, 1);
            var untaken = turn(planChat, warmRole());
            var served = warm(untaken);
            supervisor.replaced(generation(served.generationId()).withLifecycle(WorkerLifecycle.WAITING));
            fixture.waitingRole = "reviewer";
            var recycling = recycling();

            var whileServed = recycling.yieldIdleSlot();
            binding.turnClosed(untaken.queueTaskId());
            var afterTheClose = recycling.yieldIdleSlot();

            assertAll("the yield and a served turn",
                    () -> assertEquals(Optional.empty(), whileServed, "a served turn makes the generation busy"),
                    () -> assertEquals(Optional.of(RecycleCause.IDLE_YIELD), afterTheClose,
                            "without a turn its slot is yielded"));
        }

        @Test
        @DisplayName("a turn whose generation was lost before the offer is named and served to a new generation")
        void turnOfALostGenerationIsServedAgain() {
            renders(planChat, 2);
            var open = turn(planChat, warmRole());
            var first = warm(open);
            var whileLive = binding.turnsWithoutWorker();

            supervisor.replaced(generation(first.generationId()).withLifecycle(WorkerLifecycle.LOST));
            var afterTheLoss = binding.turnsWithoutWorker();
            var again = warm(open);

            assertAll("a turn without a worker",
                    () -> assertEquals(List.of(), whileLive, "a turn with a live worker is not named"),
                    () -> assertEquals(List.of(open.queueTaskId()), afterTheLoss, "the turn of the loss is named"),
                    () -> assertEquals(Optional.of(Reprime.LOST), again.reprimed(), "a new generation is primed"),
                    () -> assertEquals(Optional.of(again.generationId()), binding.generationOf(open.queueTaskId()),
                            "the turn is offered to the new generation"),
                    () -> assertEquals(List.of(), binding.turnsWithoutWorker(), "the served turn is named no more"));
        }

        @Test
        @DisplayName("a turn of a lost generation stays named while another chat's turn is served")
        void turnStaysNamedWhileAnotherChatIsServed() {
            var epicChat = epicChat();
            rendersEither(planChat, epicChat);
            var open = turn(planChat, warmRole());
            var first = warm(open);
            supervisor.replaced(generation(first.generationId()).withLifecycle(WorkerLifecycle.LOST));

            warm(turn(epicChat, warmRole()));

            assertEquals(List.of(open.queueTaskId()), binding.turnsWithoutWorker(),
                    "serving another chat drops no waiting turn");
        }

        @Test
        @DisplayName("a turn without a worker is forgotten when its chat ends and when it is refused")
        void turnWithoutAWorkerIsForgotten() {
            var epicChat = epicChat();
            rendersEither(planChat, epicChat);
            var ofThePlan = turn(planChat, warmRole());
            var ofTheEpic = turn(epicChat, warmRole());
            for (var served : List.of(warm(ofThePlan), warm(ofTheEpic))) {
                supervisor.replaced(generation(served.generationId()).withLifecycle(WorkerLifecycle.LOST));
            }
            var both = binding.turnsWithoutWorker();

            binding.chatEnded(planChat.chatId());
            var afterTheEnd = binding.turnsWithoutWorker();
            binding.serve(turn(epicChat, warmRole()).toBuilder().queueTaskId(ofTheEpic.queueTaskId())
                    .disabledReason("tool_set_advisory").build());

            assertAll("the turns that need no worker any more",
                    () -> assertEquals(2, both.size(), "both lost turns are named first"),
                    () -> assertEquals(List.of(ofTheEpic.queueTaskId()), afterTheEnd,
                            "the ended chat's turn is forgotten"),
                    () -> assertEquals(List.of(), binding.turnsWithoutWorker(), "a refused turn is forgotten"));
        }

        @Test
        @DisplayName("a re-prime for changed paths that waited for an open turn is made with the next turn")
        void waitingReprimeForChangedPathsIsKept() {
            renders(planChat, 2);
            var open = turn(planChat, warmRole());
            var first = warm(open);
            var overBound = turn(planChat, warmRole()).toBuilder()
                    .changedPaths(ChatWorkerBinding.OFFER_BOUND_PATHS + 1).build();
            var during = warm(overBound);
            binding.turnClosed(open.queueTaskId());
            binding.turnClosed(overBound.queueTaskId());

            var next = warm(turn(planChat, warmRole()));
            var closed = turn(planChat, warmRole());
            var afterwards = warm(closed);

            assertAll("a re-prime that waited",
                    () -> assertEquals(first.generationId(), during.generationId(),
                            "the open turn's generation serves it"),
                    () -> assertEquals(Optional.of(Reprime.CHANGED_PATHS), next.reprimed(),
                            "the next turn makes the waiting re-prime"),
                    () -> assertEquals(Optional.empty(), afterwards.reprimed(), "the cause is spent once"));
        }
    }

    @Nested
    @DisplayName("the re-prime of the chat's own worker")
    class Reprimed {

        private Serving.Warm first;

        private void firstTurn() {
            renders(planChat, 2);
            var opening = turn(planChat, warmRole());
            first = warm(opening);
            binding.turnClosed(opening.queueTaskId());
        }

        private void assertReprimed(Serving.Warm next, Reprime cause) {
            assertAll("the re-prime for " + cause.wireName(),
                    () -> assertEquals(Optional.of(cause), next.reprimed(), "the turn names its re-prime cause"),
                    () -> assertNotEquals(first.generationId(), next.generationId(),
                            "a new generation serves the turn"),
                    () -> assertEquals(planChat.chatId(), generation(next.generationId()).chat(),
                            "the new generation is the chat's own"),
                    () -> assertEquals(RoleForm.WARM, generation(next.generationId()).form(),
                            "the chat is never handed to a fresh worker"),
                    () -> assertEquals(2, fixture.starts.size(), "one new worker is started"));
            verify(core);
        }

        @Test
        @DisplayName("a generation whose context reached the role's token budget is replaced and primed again")
        void tokenBudgetReprimes() {
            firstTurn();
            supervisor.replaced(generation(first.generationId())
                    .withContextTokens(ContextTokens.measured(TOKEN_BUDGET)));

            var next = warm(turn(planChat, warmRole()));

            assertReprimed(next, Reprime.TOKEN_BUDGET);
            assertEquals(Optional.of(EndCause.RECYCLE), ending.requestedCause(first.generationId()),
                    "the spent generation is recycled");
        }

        @Test
        @DisplayName("a lost generation is replaced and primed again")
        void lossReprimes() {
            firstTurn();
            supervisor.replaced(generation(first.generationId()).withLifecycle(WorkerLifecycle.LOST));

            var next = warm(turn(planChat, warmRole()));

            assertReprimed(next, Reprime.LOST);
        }

        @Test
        @DisplayName("a generation whose end was asked for as lost is replaced and primed again as lost")
        void endAskedAsLostReprimes() {
            firstTurn();
            ending.end(generation(first.generationId()), EndCause.LOST);

            var next = warm(turn(planChat, warmRole()));

            assertReprimed(next, Reprime.LOST);
            assertEquals(Optional.of(EndCause.LOST), ending.requestedCause(first.generationId()),
                    "the lost generation keeps its own cause");
        }

        @Test
        @DisplayName("a generation the supervisor holds no more is replaced and primed again as lost")
        void forgottenGenerationReprimes() {
            firstTurn();
            var failed = generation(first.generationId()).withLifecycle(WorkerLifecycle.START_FAILED);
            supervisor.replaced(failed);
            supervisor.forgetStartFailures(failed.role(), failed.harness());

            var next = warm(turn(planChat, warmRole()));

            assertReprimed(next, Reprime.LOST);
            assertEquals(Optional.empty(), supervisor.generation(first.generationId()),
                    "the forgotten generation is gone from the registry");
        }

        @Test
        @DisplayName("a changed configuration digest replaces the generation and primes it again")
        void changedDigestReprimes() {
            firstTurn();
            supervisor.replaced(generation(first.generationId())
                    .withConfigurationDigest(RuntimeGenerators.sha256Digests().next()));

            var next = warm(turn(planChat, warmRole()));

            assertReprimed(next, Reprime.CONFIGURATION_CHANGED);
        }

        @Test
        @DisplayName("a role that moved to a refused harness is refused at the next turn and not primed anew")
        void roleOnARefusedHarnessIsRefusedAndNotPrimedAnew() {
            renders(planChat, 1);
            var opening = turn(planChat, warmRole());
            first = warm(opening);
            binding.turnClosed(opening.queueTaskId());
            supervisor.replaced(generation(first.generationId())
                    .withConfigurationDigest(RuntimeGenerators.sha256Digests().next()));
            // The reason is the contract: the fourth closed value of chat_disabled_reason.
            var moved = turn(planChat, warmRole()).toBuilder().disabledReason("tool_set_advisory").build();

            var refused = binding.serve(moved);
            var again = binding.serve(turn(planChat, warmRole()).toBuilder()
                    .disabledReason("tool_set_advisory").build());

            verify(core);
            assertAll("the refused turn",
                    () -> assertEquals(new Serving.Refused("tool_set_advisory"), refused,
                            "the turn is refused with the reason"),
                    () -> assertEquals(refused, again, "the next turn is refused the same way"),
                    () -> assertEquals(1, fixture.starts.size(), "no worker is started for the turn"),
                    () -> assertEquals(Optional.of(EndCause.RECYCLE), ending.requestedCause(first.generationId()),
                            "the generation of the old harness is ended"),
                    () -> assertTrue(binding.generationOf(moved.queueTaskId()).isEmpty(),
                            "the refused turn is bound to no generation"));
        }

        @Test
        @DisplayName("a refused turn of a fresh form starts no fresh worker and renders nothing")
        void refusedFreshTurnStartsNoWorker() {
            renders(planChat, 0);
            var role = fixture.role(RoleClass.WRITER, RoleForm.FRESH, 1);
            var fresh = turn(planChat, role).toBuilder().form(RoleForm.FRESH).envelope(fixture.envelope())
                    .disabledReason("tool_set_advisory").build();

            var refused = binding.serve(fresh);

            verify(core);
            assertAll("the refused fresh turn",
                    () -> assertInstanceOf(Serving.Refused.class, refused, "the fresh turn is refused"),
                    () -> assertEquals(0, fixture.starts.size(), "no fresh worker is started"));
        }

        @Test
        @DisplayName("a generation that still writes a reply is not ended under it by a refused turn")
        void refusedTurnLeavesAnOpenReply() {
            renders(planChat, 1);
            first = warm(turn(planChat, warmRole()));

            var refused = binding.serve(turn(planChat, warmRole()).toBuilder()
                    .disabledReason("tool_set_advisory").build());

            verify(core);
            assertAll("the refused turn beside an open reply",
                    () -> assertInstanceOf(Serving.Refused.class, refused, "the second turn is refused"),
                    () -> assertEquals(Optional.empty(), ending.requestedCause(first.generationId()),
                            "the generation that writes a reply lives on"));
        }

        @Test
        @DisplayName("a blank disabled reason is refused as a turn")
        void blankDisabledReasonIsRefused() {
            var builder = turn(planChat, warmRole()).toBuilder().disabledReason(" ");

            assertThrows(IllegalArgumentException.class, builder::build, "a blank reason is no reason");
        }

        @Test
        @DisplayName("a turn whose changed paths exceed the offer bound of 200 primes the chat's own worker again")
        void changedPathsOverTheBoundReprime() {
            firstTurn();

            var next = warm(turn(planChat, warmRole()).toBuilder()
                    .changedPaths(ChatWorkerBinding.OFFER_BOUND_PATHS + 1).build());

            assertReprimed(next, Reprime.CHANGED_PATHS);
        }
    }

    @Nested
    @DisplayName("a turn served fresh")
    class Fresh {

        private ChatWorkerBinding.Turn endedTurn(ChatCorePort.Chat ended) {
            return turn(ended, warmRole()).toBuilder().form(RoleForm.FRESH).endedWork(true).envelope(fixture.envelope())
                    .build();
        }

        @Test
        @DisplayName("a chat first served warm and then fresh gives up its warm generation")
        void freshTurnEndsTheWarmGeneration() {
            renders(planChat, 2);
            var warmTurn = turn(planChat, warmRole());
            var first = warm(warmTurn);
            binding.turnClosed(warmTurn.queueTaskId());

            var served = binding.serve(turn(planChat, warmRole()).toBuilder().form(RoleForm.FRESH)
                    .envelope(fixture.envelope()).build());

            assertAll("the change to the fresh form",
                    () -> assertInstanceOf(Serving.Fresh.class, served, "the turn is served fresh"),
                    () -> assertEquals(Optional.of(EndCause.RECYCLE), ending.requestedCause(first.generationId()),
                            "the warm generation is released"));
        }

        @Test
        @DisplayName("a fresh turn while the chat's warm generation still writes a reply leaves that generation")
        void freshTurnLeavesAWritingWarmGeneration() {
            renders(planChat, 2);
            var open = turn(planChat, warmRole());
            var first = warm(open);

            var served = binding.serve(turn(planChat, warmRole()).toBuilder().form(RoleForm.FRESH)
                    .envelope(fixture.envelope()).build());

            assertAll("a fresh turn beside an open warm turn",
                    () -> assertInstanceOf(Serving.Fresh.class, served, "the turn beside it is served fresh"),
                    () -> assertFalse(ending.endRequested(first.generationId()),
                            "the generation that writes is left alone"),
                    () -> assertEquals(Optional.of(first.generationId()), binding.generationOf(open.queueTaskId()),
                            "the open turn stays with its generation"));
        }

        @Test
        @DisplayName("a fresh turn whose start is declined is bound to no generation")
        void declinedFreshStartBindsNothing() {
            renders(planChat, 0);
            fixture.grant = false;
            var freshTurn = turn(planChat, warmRole()).toBuilder()
                    .form(RoleForm.FRESH).envelope(fixture.envelope()).build();

            var served = binding.serve(freshTurn);

            assertAll("a declined fresh start",
                    () -> assertInstanceOf(Serving.Declined.class, served, "the start without a slot is declined"),
                    () -> assertEquals(Optional.empty(), binding.generationOf(freshTurn.queueTaskId()),
                            "a declined turn is bound to no generation"),
                    () -> assertTrue(fixture.starts.isEmpty(), "no worker is started without a slot"));
        }

        @Test
        @DisplayName("ended work is served by a fresh worker per turn, bound to no chat between turns")
        void endedWorkIsServedFreshPerTurn() {
            var ended = new ChatCorePort.Chat(CoreGenerators.chatIds().next(),
                    new ChatRecord.Subject(ChatRecord.SubjectKind.ENDED_PLAN, fixture.plan),
                    new ChatRecord.Scope(ChatRecord.ScopeType.WORKSPACE, null));
            renders(ended, 2);

            var firstTurn = endedTurn(ended);
            var first = binding.serve(firstTurn);
            var second = binding.serve(endedTurn(ended));

            var firstFresh = assertInstanceOf(Serving.Fresh.class, first, "ended work is served fresh");
            var secondFresh = assertInstanceOf(Serving.Fresh.class, second, "every turn is served fresh");
            assertAll("ended work",
                    () -> assertNotEquals(firstFresh.generationId(), secondFresh.generationId(),
                            "each turn has a worker of its own"),
                    () -> assertEquals(RoleForm.FRESH, generation(firstFresh.generationId()).form(),
                            "the worker of ended work is fresh"),
                    () -> assertFalse(firstFresh.formDowngraded(), "ended work is no downgrade of the form"),
                    () -> assertEquals(LaunchRequest.WorkdirKind.PROJECT_CHECKOUT,
                            generation(firstFresh.generationId()).workdirKind(),
                            "ended work runs in the project checkout"),
                    () -> assertEquals(Optional.of(firstFresh.generationId()),
                            binding.generationOf(firstTurn.queueTaskId()),
                            "the fresh worker is offered its own turn"));
            verify(core);
        }

        @Test
        @DisplayName("a warm role that qualifies in the fresh form alone is served fresh per turn, form_downgraded")
        void freshOnlyRoleIsDowngraded() {
            renders(planChat, 1);

            var served = binding.serve(turn(planChat, warmRole()).toBuilder().form(RoleForm.FRESH)
                    .envelope(fixture.envelope()).build());

            var fresh = assertInstanceOf(Serving.Fresh.class, served, "a fresh-only role is served fresh");
            assertAll("the downgraded form",
                    () -> assertTrue(fresh.formDowngraded(), "the serving reports the downgrade"),
                    () -> assertEquals(RoleForm.FRESH, generation(fresh.generationId()).form(),
                            "the worker runs in the qualified form"),
                    () -> assertEquals(planChat.chatId(), generation(fresh.generationId()).chat(),
                            "the fresh worker is the chat's"));
            verify(core);
        }

        @Test
        @DisplayName("a turn a fresh worker serves without its envelope is refused, as a warm turn with one is")
        void envelopeFollowsTheForm() {
            var withoutEnvelope = turn(planChat, warmRole()).toBuilder().form(RoleForm.FRESH);
            var withEnvelope = turn(planChat, warmRole()).toBuilder().envelope(fixture.envelope());
            var endedWarm = turn(planChat, warmRole()).toBuilder().endedWork(true);

            assertAll("the envelope of a turn",
                    () -> assertThrows(IllegalArgumentException.class, withoutEnvelope::build,
                            "a fresh turn needs its envelope"),
                    () -> assertThrows(IllegalArgumentException.class, withEnvelope::build,
                            "a warm turn carries no envelope"),
                    () -> assertThrows(IllegalArgumentException.class, endedWarm::build,
                            "ended work is never served warm"));
        }
    }

    @Nested
    @DisplayName("the chat of a paused plan")
    class PausedPlan {

        private WorkerGeneration planWorker() {
            return assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class,
                    supervisor.start(List.of(fixture.warmRequest(
                            fixture.role("planner", RoleClass.WRITER, RoleForm.WARM, 1), fixture.workdir))).getFirst(),
                    "a worker of the plan is started").generation();
        }

        @Test
        @DisplayName("a pause now ends the plan's worker and leaves the chat's generation and its reply")
        void pauseNowLeavesTheChatsGeneration() {
            renders(planChat, 1);
            var served = warm(turn(planChat, warmRole()));
            var planWorker = planWorker();
            var recycling = new WorkerRecycling(environment, ending, supervisor::generations,
                    _ -> Optional.empty(), fixture.tasks, PARAMETERS);
            var calls = new SupervisorCalls(supervisor, ending, recycling, PARAMETERS, _ -> RoleClass.WRITER);

            calls.planPaused(fixture.plan);

            assertAll("a pause now",
                    () -> assertFalse(ending.endRequested(served.generationId()),
                            "the chat's generation is left"),
                    () -> assertEquals(Optional.of(EndCause.PAUSE_AT_ONCE),
                            ending.requestedCause(planWorker.generationId()), "the plan's worker is ended"),
                    () -> assertEquals(List.of(JobRunner.CancelCause.PLAN_PAUSED_NOW), fixture.cancels,
                            "one job is cancelled, the plan worker's"));
        }

        private PlanWorkerEnding.WorkerEnds endPort() {
            return PlanWorkerEnding.ending(supervisor, ending,
                    QueueStore.ofProject(base, fixture.project, new FileLockManager(_ -> {
                    })));
        }

        @Test
        @DisplayName("the end port's pause at once spares the chat's generation as well")
        void endPortPauseSparesTheChatsGeneration() {
            renders(planChat, 1);
            var served = warm(turn(planChat, warmRole()));
            var planWorker = planWorker();

            endPort().end(new PlanWorkerEnding.EndedScope(EndRequest.Scope.PLAN, fixture.plan),
                    EndCause.PAUSE_AT_ONCE);

            assertAll("the end port's pause",
                    () -> assertFalse(ending.endRequested(served.generationId()),
                            "the port leaves the chat's generation"),
                    () -> assertTrue(ending.endRequested(planWorker.generationId()),
                            "the port ends the plan's worker"));
        }

        @Test
        @DisplayName("the matched control: the plan's end ends the chat's generation too")
        void planEndEndsTheChatsGeneration() {
            renders(planChat, 1);
            var served = warm(turn(planChat, warmRole()));

            endPort().end(new PlanWorkerEnding.EndedScope(EndRequest.Scope.PLAN, fixture.plan),
                    EndCause.PLAN_ENDED);

            assertEquals(Optional.of(EndCause.PLAN_ENDED), ending.requestedCause(served.generationId()),
                    "the plan's end ends its chat worker");
        }

        @Test
        @DisplayName("the chat's worker holds a slot of its own while the plan's slots grant none")
        void chatWorkerHoldsItsOwnSlot() {
            ModelSlots chatSlots = createMock(ModelSlots.class);
            expect(chatSlots.claim(anyObject(String.class), anyObject(String.class))).andAnswer(() -> {
                var arguments = getCurrentArguments();
                return Optional.of(new ModelSlots.Lease((String) arguments[0], (String) arguments[1]));
            }).once();
            replay(chatSlots);
            supervisor = new WorkerSupervisor(environment, chatSlots);
            renders(planChat, 1);
            fixture.grant = false;

            var served = warm(turn(planChat, warmRole()));

            assertAll("the chat's own slot",
                    () -> assertEquals("implementer", generation(served.generationId()).slot().role(),
                            "the chat's generation holds its lease"),
                    () -> assertTrue(fixture.claimed.isEmpty(), "no slot of the plan's writer is claimed"));
            verify(chatSlots);
        }

        @Test
        @DisplayName("the matched control: without a slot the turn is declined and stays queued")
        void noSlotDeclinesTheTurn() {
            ModelSlots chatSlots = createMock(ModelSlots.class);
            expect(chatSlots.claim(anyObject(String.class), anyObject(String.class))).andReturn(Optional.empty());
            chatSlots.withdraw(anyObject(String.class));
            expectLastCall().once();
            replay(chatSlots);
            supervisor = new WorkerSupervisor(environment, chatSlots);
            renders(planChat, 1);
            var chatTurn = turn(planChat, warmRole());

            var served = binding.serve(chatTurn);

            assertAll("a turn without a slot",
                    () -> assertInstanceOf(Serving.Declined.class, served, "the turn is declined without a slot"),
                    () -> assertEquals(Optional.empty(), binding.generationOf(chatTurn.queueTaskId()),
                            "a declined turn is bound to no generation"),
                    () -> assertTrue(fixture.starts.isEmpty(), "no worker is started without a slot"));
            verify(chatSlots);
        }
    }
}
