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

import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.spi.ChatCorePort;
import de.planmarshall.core.spi.ChatOfferBinding;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.runtime.launch.ChatLaunch;
import de.planmarshall.runtime.launch.ContractEnvelope;
import de.planmarshall.runtime.launch.LaunchRequest;

/**
 * Binds one warm generation of the routed role to each open chat (State Catalogue § What a Chat Knows; Model Work
 * § The Chat Worker). The first turn of a chat starts the generation, primed with the pushed core of the chat's subject
 * and its transcript window, in the subject's working directory: the plan worktree where the chat's scope is a plan
 * that has one, else the project checkout, where an epic's chat always runs. Every later turn is served by the same
 * generation, which keeps what it read, until one of the {@linkplain Reprime re-prime causes} holds; the turn is then
 * served by a new generation of the chat's own binding, primed again through the {@link ChatCorePort}, and never by
 * a fresh worker outside it.
 * <p>
 * The generation is released when no turn came for the {@linkplain #IDLE_RELEASE chat idle release}, and at once
 * where queued work waits for a slot, which is {@link WorkerRecycling#yieldIdleSlot()}'s doing: that yield takes an
 * idle chat generation first. A chat about ended work, whose archive never changes, and a chat whose routed role
 * qualifies in the fresh form alone are served by a fresh worker per turn that holds no slot between turns; the
 * second is a downgrade of the form, which the serving reports so that the turn's task records
 * {@code form_downgraded}.
 * <p>
 * As {@link ChatOfferBinding} the binding tells the task protocol which generation a {@code chat-reply} task belongs
 * to while that generation lives, so the turn is offered to no other worker of the role, and which generations are
 * chat generations, so they take no other task. The caller serves a turn before its task is offered.
 *
 * @since 0.1
 */
public final class ChatWorkerBinding implements ChatOfferBinding {

    /** The chat idle release: a chat's worker without a turn for this long is released. */
    public static final Duration IDLE_RELEASE = Duration.ofSeconds(600);

    /** The offer bound: a turn whose changed paths exceed it re-primes the chat's worker. */
    public static final int OFFER_BOUND_PATHS = 200;

    private final WorkerSupervisor supervisor;
    private final WorkerEnding ending;
    private final ChatCorePort core;
    private final Map<ChatId, Bound> bound = new HashMap<>();
    private final Map<String, String> turns = new HashMap<>();

    /**
     * @param supervisor the supervisor that starts and registers the chat's generations
     * @param ending     the one end path of a generation
     * @param core       the port the pushed core of a chat's subject is rendered through
     * @throws NullPointerException if an argument is {@code null}
     */
    public ChatWorkerBinding(WorkerSupervisor supervisor, WorkerEnding ending, ChatCorePort core) {
        this.supervisor = Objects.requireNonNull(supervisor, "supervisor");
        this.ending = Objects.requireNonNull(ending, "ending");
        this.core = Objects.requireNonNull(core, "core");
    }

    /**
     * Why a turn is served by a newly primed generation.
     *
     * @since 0.1
     */
    public enum Reprime {

        /** The chat's first turn. */
        FIRST_TURN("first_turn"),

        /** The generation was released: idle past the chat idle release, or for a slot queued work waited for. */
        RELEASED("released"),

        /** The generation's context reached its role's token budget. */
        TOKEN_BUDGET("token_budget"),

        /** The generation was lost. */
        LOST("lost"),

        /** The configuration digest of the routed role changed. */
        CONFIGURATION_CHANGED("configuration_changed"),

        /** The turn's changed paths exceed the offer bound. */
        CHANGED_PATHS("changed_paths");

        private final String wireName;

        Reprime(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the cause in a record */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * How a turn is served.
     *
     * @since 0.1
     */
    public sealed interface Serving permits Serving.Warm, Serving.Fresh, Serving.Declined {

        /**
         * The chat's own warm generation serves the turn.
         *
         * @param generationId the generation bound to the chat
         * @param reprime      why the generation was newly primed for this turn; {@code null} when the generation of
         *                     the chat's previous turn serves it
         * @since 0.1
         */
        record Warm(String generationId, @Nullable Reprime reprime) implements Serving {

            /** @throws NullPointerException if the generation is {@code null} */
            public Warm {
                Objects.requireNonNull(generationId, ModelSlots.GENERATION_ID);
            }

            /** @return why the generation was newly primed; empty for the generation of the previous turn */
            public Optional<Reprime> reprimed() {
                return Optional.ofNullable(reprime);
            }
        }

        /**
         * A fresh worker serves this one turn and holds no slot afterwards.
         *
         * @param generationId   the fresh generation
         * @param formDowngraded whether the routed role's warm form was downgraded, because it qualifies in the
         *                       fresh form alone; {@code false} for a chat about ended work, which is served fresh
         *                       by its kind
         * @since 0.1
         */
        record Fresh(String generationId, boolean formDowngraded) implements Serving {

            /** @throws NullPointerException if the generation is {@code null} */
            public Fresh {
                Objects.requireNonNull(generationId, ModelSlots.GENERATION_ID);
            }
        }

        /**
         * No worker was started: the supervisor declined the start (no slot, a held guard, a refused launch). The
         * turn stays queued and is served again.
         *
         * @since 0.1
         */
        record Declined() implements Serving {
        }
    }

    /**
     * One turn of a chat to serve.
     *
     * @param queueTaskId     the turn's {@code chat-reply} task
     * @param chat            the chat
     * @param role            the resolved configuration of the routed role
     * @param planWorktree    the worktree of the plan the chat's scope names; {@code null} where the plan has none
     *                        or the scope is no plan
     * @param projectCheckout the project checkout
     * @param envelope        the contract envelope of the turn's task, for a turn a fresh worker serves;
     *                        {@code null} for a turn of a warm generation, which takes the contract with the offer
     * @param stateSkills     the skills of the task's state, the chat skill among them
     * @param domainSkills    the project's domain skills
     * @param endedWork       whether the chat is about ended work
     * @param changedPaths    the number of paths changed since the chat's previous turn
     * @since 0.1
     */
    @Builder
    public record Turn(String queueTaskId, ChatCorePort.Chat chat, EffectiveRole role, @Nullable Path planWorktree,
    Path projectCheckout, @Nullable ContractEnvelope envelope, List<String> stateSkills, List<String> domainSkills,
    boolean endedWork, int changedPaths) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the count of changed paths is negative, a turn a fresh worker serves
         *                                  carries no envelope, or a turn of a warm generation carries one
         */
        public Turn {
            Objects.requireNonNull(queueTaskId, "queueTaskId");
            Objects.requireNonNull(chat, "chat");
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(projectCheckout, "projectCheckout");
            stateSkills = List.copyOf(Objects.requireNonNull(stateSkills, "stateSkills"));
            domainSkills = List.copyOf(Objects.requireNonNull(domainSkills, "domainSkills"));
            if (changedPaths < 0) {
                throw new IllegalArgumentException("'changedPaths' must not be negative: " + changedPaths);
            }
            if ((endedWork || role.form() == RoleForm.FRESH) != (envelope != null)) {
                throw new IllegalArgumentException(
                        "Only a turn a fresh worker serves carries the envelope of its task");
            }
        }

        /** @return whether a fresh worker serves the turn: ended work, or a role in the fresh form */
        public boolean fresh() {
            return envelope != null;
        }
    }

    /**
     * Serves one turn: by the chat's generation where it lives and no re-prime cause holds, else by a newly primed
     * generation of the chat, and by a fresh worker for ended work and a role in the fresh form.
     *
     * @param turn the turn
     * @return how the turn is served
     * @throws NullPointerException if the turn is {@code null}
     */
    public synchronized Serving serve(Turn turn) {
        Objects.requireNonNull(turn, "turn");
        var chatId = turn.chat().chatId();
        var entry = bound.get(chatId);
        if (entry != null && entry.idle() != null) {
            entry.idle().cancel();
        }
        if (turn.fresh()) {
            return start(turn, new ChatLaunch(turn.chat(), core, null))
                    .<Serving>map(generationId -> new Serving.Fresh(generationId, !turn.endedWork()))
                    .orElseGet(Serving.Declined::new);
        }
        var live = entry == null ? Optional.<WorkerGeneration>empty() : live(entry.generationId());
        var cause = live.map(generation -> cause(generation, turn)).orElseGet(() -> Optional.of(causeOfNone(entry)));
        if (live.isPresent() && cause.isEmpty()) {
            bound.put(chatId, new Bound(entry.generationId(), null));
            turns.put(turn.queueTaskId(), entry.generationId());
            return new Serving.Warm(entry.generationId(), null);
        }
        live.ifPresent(generation -> ending.end(generation, EndCause.RECYCLE));
        var started = start(turn, new ChatLaunch(turn.chat(), core, core.render(turn.chat())));
        if (started.isEmpty()) {
            return new Serving.Declined();
        }
        bound.put(chatId, new Bound(started.get(), null));
        turns.put(turn.queueTaskId(), started.get());
        return new Serving.Warm(started.get(), cause.orElseThrow());
    }

    /**
     * Records that a turn's task closed: the chat's generation is released when no further turn comes within the
     * chat idle release.
     *
     * @param queueTaskId the closed {@code chat-reply} task
     * @throws NullPointerException if the task is {@code null}
     */
    public synchronized void turnClosed(String queueTaskId) {
        Objects.requireNonNull(queueTaskId, "queueTaskId");
        var generationId = turns.remove(queueTaskId);
        if (generationId == null || turns.containsValue(generationId)) {
            return;
        }
        for (var entry : bound.entrySet()) {
            if (entry.getValue().generationId().equals(generationId)) {
                var chatId = entry.getKey();
                var at = supervisor.environment().clock().instant().plus(IDLE_RELEASE);
                var idle = supervisor.environment().timers().schedule(at, () -> releaseIdle(chatId, generationId));
                entry.setValue(new Bound(generationId, idle));
                return;
            }
        }
    }

    @Override
    public synchronized Optional<String> generationOf(String queueTaskId) {
        Objects.requireNonNull(queueTaskId, "queueTaskId");
        return Optional.ofNullable(turns.get(queueTaskId)).filter(generationId -> live(generationId).isPresent());
    }

    @Override
    public boolean isChatGeneration(String generationId) {
        Objects.requireNonNull(generationId, ModelSlots.GENERATION_ID);
        return supervisor.generation(generationId).map(generation -> generation.chat() != null).orElse(false);
    }

    private synchronized void releaseIdle(ChatId chatId, String generationId) {
        var entry = bound.get(chatId);
        if (entry == null || !entry.generationId().equals(generationId) || turns.containsValue(generationId)) {
            return;
        }
        live(generationId).ifPresent(generation -> ending.end(generation, EndCause.RECYCLE));
    }

    private Optional<String> start(Turn turn, ChatLaunch launch) {
        var scope = turn.chat().scope();
        var inWorktree = scope.type() == ChatRecord.ScopeType.PLAN && turn.planWorktree() != null;
        var request = WorkerStartRequest.builder()
                .role(turn.role())
                .workdirKind(inWorktree ? LaunchRequest.WorkdirKind.PLAN_WORKTREE
                        : LaunchRequest.WorkdirKind.PROJECT_CHECKOUT)
                .planId(inWorktree ? scope.id() : null)
                .workdir(inWorktree ? turn.planWorktree() : turn.projectCheckout())
                .envelope(turn.envelope())
                .writesFreeText(true)
                .stateSkills(turn.stateSkills())
                .domainSkills(turn.domainSkills())
                .zeroToolPrompt("")
                .resumeSessionId(null)
                .chat(launch)
                .build();
        return supervisor.start(request, List.of());
    }

    private Optional<WorkerGeneration> live(String generationId) {
        return supervisor.generation(generationId)
                .filter(generation -> !generation.terminal())
                .filter(generation -> !ending.endRequested(generationId));
    }

    private static Optional<Reprime> cause(WorkerGeneration generation, Turn turn) {
        if (!generation.configurationDigest().equals(turn.role().configurationDigest())) {
            return Optional.of(Reprime.CONFIGURATION_CHANGED);
        }
        var budget = turn.role().artifact().recyclingBounds().map(RoleArtifact.Recycling::tokenBudget);
        var tokens = generation.contextTokens().tokens();
        if (budget.isPresent() && tokens != null && tokens >= budget.get()) {
            return Optional.of(Reprime.TOKEN_BUDGET);
        }
        if (turn.changedPaths() > OFFER_BOUND_PATHS) {
            return Optional.of(Reprime.CHANGED_PATHS);
        }
        return Optional.empty();
    }

    private Reprime causeOfNone(@Nullable Bound entry) {
        if (entry == null) {
            return Reprime.FIRST_TURN;
        }
        var lost = ending.requestedCause(entry.generationId()).filter(EndCause.LOST::equals).isPresent()
                || supervisor.generation(entry.generationId())
                        .map(generation -> generation.lifecycle() == WorkerLifecycle.LOST)
                        .orElse(true);
        return lost ? Reprime.LOST : Reprime.RELEASED;
    }

    private record Bound(String generationId, WorkerTimers.@Nullable Cancellable idle) {
    }
}
