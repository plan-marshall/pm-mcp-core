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
import java.util.concurrent.ConcurrentHashMap;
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
 * chat generations, so they take no other task. The caller serves a turn before its task is offered, a fresh worker's
 * turn included, and tells the binding when a turn's task closed and when a chat ended; a turn that is bound to no
 * generation is offered to no worker. A served turn whose generation ended before its task closed is named by
 * {@link #turnsWithoutWorker()}, and the caller serves it again.
 *
 * @since 0.1
 */
public final class ChatWorkerBinding implements ChatOfferBinding {

    /** The chat idle release: a chat's worker without a turn for this long is released. */
    public static final Duration IDLE_RELEASE = Duration.ofSeconds(600);

    /** The offer bound: a turn whose changed paths exceed it re-primes the chat's worker. */
    public static final int OFFER_BOUND_PATHS = 200;

    private static final String QUEUE_TASK_ID = "queueTaskId";

    private final WorkerSupervisor supervisor;
    private final WorkerEnding ending;
    private final ChatCorePort core;
    private final Map<ChatId, Bound> bound = new HashMap<>();

    /**
     * The open turns by their task. A turn stays here when its generation ends before the task closed, so that
     * {@link #turnsWithoutWorker()} names it; it leaves with the close of its task, the end of its chat or a refusal.
     */
    private final Map<String, ServedTurn> turns = new ConcurrentHashMap<>();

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

        /**
         * The context of the generation's last turn reached its role's bound: the {@code token_budget} of the role's
         * recycling, or the role's {@code context_budget_tokens} where it declares no recycling.
         */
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
    public sealed interface Serving permits Serving.Warm, Serving.Fresh, Serving.Declined, Serving.Refused {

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

        /**
         * The turn is refused and nothing was started or primed: the chat's routing refuses the routed role's
         * configuration. The turn is not served again while the reason holds.
         *
         * @param reason the closed reason of the routing, as {@code chat_disabled_reason} names it
         * @since 0.1
         */
        record Refused(String reason) implements Serving {

            /** @throws NullPointerException if the reason is {@code null} */
            public Refused {
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    /**
     * One turn of a chat to serve.
     *
     * @param queueTaskId     the turn's {@code chat-reply} task
     * @param chat            the chat
     * @param role            the resolved configuration of the routed role
     * @param form            the form the turn's task was queued in: warm for an open chat whose role qualifies
     *                        warm, fresh for ended work and for a role that qualifies in the fresh form alone. It is
     *                        the qualification's answer and not the form of the role's artifact
     * @param planWorktree    the worktree of the plan the chat's scope names; {@code null} where the plan has none
     *                        or the scope is no plan
     * @param projectCheckout the project checkout
     * @param envelope        the contract envelope of the turn's task, for a turn a fresh worker serves;
     *                        {@code null} for a turn of a warm generation, which takes the contract with the offer
     * @param stateSkills     the skills of the task's state, the chat skill among them
     * @param domainSkills    the project's domain skills
     * @param endedWork       whether the chat is about ended work
     * @param changedPaths    the number of paths changed since the chat's previous turn
     * @param disabledReason  the closed reason the chat's routing refuses the routed role's configuration with now
     *                        (State Catalogue, {@code chat_disabled_reason}; {@code tool_set_advisory} for a role
     *                        that moved to a harness whose {@code read_only} tool set is only advice where the
     *                        platform confines no job); {@code null} where the routing holds
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Turn(String queueTaskId, ChatCorePort.Chat chat, EffectiveRole role, RoleForm form,
    @Nullable Path planWorktree, Path projectCheckout, @Nullable ContractEnvelope envelope, List<String> stateSkills,
    List<String> domainSkills, boolean endedWork, int changedPaths, @Nullable String disabledReason) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the count of changed paths is negative, the disabled reason is
         *                                  blank, ended work is not served fresh, a turn a fresh worker serves
         *                                  carries no envelope, or a turn of a warm generation carries one
         */
        public Turn {
            Objects.requireNonNull(queueTaskId, QUEUE_TASK_ID);
            Objects.requireNonNull(chat, "chat");
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(form, "form");
            Objects.requireNonNull(projectCheckout, "projectCheckout");
            stateSkills = List.copyOf(Objects.requireNonNull(stateSkills, "stateSkills"));
            domainSkills = List.copyOf(Objects.requireNonNull(domainSkills, "domainSkills"));
            if (changedPaths < 0) {
                throw new IllegalArgumentException("'changedPaths' must not be negative: " + changedPaths);
            }
            if (disabledReason != null && disabledReason.isBlank()) {
                throw new IllegalArgumentException("'disabledReason' must not be blank");
            }
            if (endedWork && form != RoleForm.FRESH) {
                throw new IllegalArgumentException("A chat about ended work is served fresh per turn");
            }
            if ((form == RoleForm.FRESH) != (envelope != null)) {
                throw new IllegalArgumentException(
                        "Only a turn a fresh worker serves carries the envelope of its task");
            }
        }

        /** @return whether a fresh worker serves the turn: ended work, or a role served in the fresh form */
        public boolean fresh() {
            return form == RoleForm.FRESH;
        }
    }

    /**
     * Serves one turn: by the chat's generation where it lives and no re-prime cause holds, else by a newly primed
     * generation of the chat, and by a fresh worker for ended work and a role served in the fresh form. A generation
     * that still serves an open turn of the chat is never replaced under that reply: the turn is served by it and
     * the re-prime waits for the next turn, which makes it although its own changed paths are few. The core is rendered before anything is ended, so a store that cannot
     * be read leaves the chat's generation as it is.
     * <p>
     * A turn whose routing refuses the routed role's configuration ({@link Turn#disabledReason()}) is refused: no
     * core is rendered and no worker is started, by the binding or fresh, so the chat is not primed anew for a
     * harness it may not run on. The generation the chat was served by before the role moved is ended, unless it
     * still writes the reply of an open turn; it is then ended when the chat ends or by its idle release.
     *
     * @param turn the turn
     * @return how the turn is served
     * @throws NullPointerException if the turn is {@code null}
     */
    public synchronized Serving serve(Turn turn) {
        Objects.requireNonNull(turn, "turn");
        var chatId = turn.chat().chatId();
        var entry = bound.get(chatId);
        var live = entry == null ? Optional.<WorkerGeneration>empty() : live(entry.generationId());
        var disabledReason = turn.disabledReason();
        if (disabledReason != null) {
            return refuse(turn, entry, live.orElse(null), disabledReason);
        }
        if (turn.fresh()) {
            return serveFresh(turn, live.orElse(null));
        }
        var waiting = entry == null ? null : entry.pending();
        var cause = live.map(generation -> cause(generation, turn).or(() -> Optional.ofNullable(waiting)))
                .orElseGet(() -> Optional.of(causeOfNone(entry)));
        if (live.isPresent() && (cause.isEmpty() || holdsTurn(live.get().generationId()))) {
            return bind(turn, live.get().generationId(), null, cause.orElse(null));
        }
        var launch = new ChatLaunch(turn.chat(), core, core.render(turn.chat()));
        live.ifPresent(generation -> ending.end(generation, EndCause.RECYCLE));
        var started = start(turn, launch);
        if (started.isEmpty()) {
            if (entry != null) {
                cancelIdle(entry);
                bound.put(chatId, new Bound(entry.generationId(), null, cause.orElseThrow()));
            }
            return new Serving.Declined();
        }
        return bind(turn, started.get(), cause.orElseThrow(), null);
    }

    /**
     * Records that a turn's task closed: the chat's generation is released when no further turn comes within the
     * chat idle release. A fresh worker's turn only leaves the binding.
     *
     * @param queueTaskId the closed {@code chat-reply} task
     * @throws NullPointerException if the task is {@code null}
     */
    public synchronized void turnClosed(String queueTaskId) {
        Objects.requireNonNull(queueTaskId, QUEUE_TASK_ID);
        var closed = turns.remove(queueTaskId);
        if (closed == null || holdsTurn(closed.generationId())) {
            return;
        }
        var generationId = closed.generationId();
        for (var entry : bound.entrySet()) {
            if (entry.getValue().generationId().equals(generationId)) {
                var chatId = entry.getKey();
                cancelIdle(entry.getValue());
                var at = supervisor.environment().clock().instant().plus(IDLE_RELEASE);
                var token = new Object();
                var timer = supervisor.environment().timers().schedule(at, () -> releaseIdle(chatId, token));
                entry.setValue(new Bound(generationId, new Idle(timer, token), entry.getValue().pending()));
                return;
            }
        }
    }

    /**
     * Records that a chat ended: its warm generation and every fresh worker that still serves a turn of it are
     * ended, and the binding keeps nothing of the chat.
     *
     * @param chatId the ended chat
     * @throws NullPointerException if the chat is {@code null}
     */
    public synchronized void chatEnded(ChatId chatId) {
        Objects.requireNonNull(chatId, "chatId");
        var entry = bound.remove(chatId);
        if (entry != null) {
            cancelIdle(entry);
            live(entry.generationId()).ifPresent(generation -> ending.end(generation, EndCause.RECYCLE));
        }
        var ofTheChat = turns.values().stream().filter(turn -> chatId.equals(turn.chatId())).distinct().toList();
        turns.values().removeAll(ofTheChat);
        ofTheChat.stream().map(turn -> live(turn.generationId())).flatMap(Optional::stream)
                .forEach(generation -> ending.end(generation, EndCause.RECYCLE));
    }

    /**
     * {@inheritDoc}
     * <p>
     * The answer takes no monitor, neither the binding's nor the supervisor's nor the ending's: an offer asks inside its
     * queue transaction, and a start waits for the queue lock under the supervisor's monitor. So an offer waits for no
     * re-prime, no release and no start of a chat (ADR {@code runtime-worker/042}).
     */
    @Override
    public Optional<String> generationOf(String queueTaskId) {
        Objects.requireNonNull(queueTaskId, QUEUE_TASK_ID);
        return Optional.ofNullable(turns.get(queueTaskId)).map(ServedTurn::generationId)
                .filter(supervisor::liveGeneration)
                .filter(generationId -> !ending.endRequested(generationId));
    }

    /**
     * {@inheritDoc}
     * <p>
     * Like {@link #generationOf} it takes no monitor. A generation of a chat is one from before its spawn on.
     */
    @Override
    public boolean isChatGeneration(String generationId) {
        Objects.requireNonNull(generationId, ModelSlots.GENERATION_ID);
        return supervisor.chatGeneration(generationId);
    }

    /**
     * The served turns that no live generation holds: their worker was lost, recycled or released before their task
     * closed. The caller serves each of them again, which binds it to a new generation of its chat; until then it is
     * offered to no worker.
     *
     * @return the {@code chat-reply} tasks of these turns, sorted
     */
    public synchronized List<String> turnsWithoutWorker() {
        return turns.entrySet().stream().filter(turn -> live(turn.getValue().generationId()).isEmpty())
                .map(Map.Entry::getKey).sorted().toList();
    }

    /**
     * Whether a served turn of a chat still stands with a generation: the turn waits to be taken, or its reply is
     * being written. Like {@link #generationOf} it takes no monitor, because the idle yield asks under its own.
     *
     * @param generationId the worker's generation
     * @return whether an open turn is bound to the generation
     */
    public boolean holdsTurn(String generationId) {
        Objects.requireNonNull(generationId, ModelSlots.GENERATION_ID);
        return turns.values().stream().anyMatch(turn -> turn.generationId().equals(generationId));
    }

    private Serving refuse(Turn turn, @Nullable Bound entry, @Nullable WorkerGeneration warm, String reason) {
        turns.computeIfPresent(turn.queueTaskId(),
                (_, served) -> live(served.generationId()).isEmpty() ? null : served);
        if (entry != null && (warm == null || !holdsTurn(warm.generationId()))) {
            cancelIdle(entry);
            bound.remove(turn.chat().chatId());
            if (warm != null) {
                ending.end(warm, EndCause.RECYCLE);
            }
        }
        return new Serving.Refused(reason);
    }

    private Serving serveFresh(Turn turn, @Nullable WorkerGeneration warm) {
        var started = start(turn, new ChatLaunch(turn.chat(), core, null));
        if (started.isEmpty()) {
            return new Serving.Declined();
        }
        // a warm generation the chat was served by before (its role qualified warm then) serves it no more; one
        // that still writes a reply keeps its entry, so the close of that turn arms its idle release
        if (warm == null || !holdsTurn(warm.generationId())) {
            var entry = bound.remove(turn.chat().chatId());
            if (entry != null) {
                cancelIdle(entry);
            }
            if (warm != null) {
                ending.end(warm, EndCause.RECYCLE);
            }
        }
        turns.put(turn.queueTaskId(), new ServedTurn(turn.chat().chatId(), started.get()));
        return new Serving.Fresh(started.get(), !turn.endedWork());
    }

    /**
     * @param reprime why the generation was newly primed for this turn, or {@code null}
     * @param waiting the cause of a re-prime that waits because the generation serves an open turn, or {@code null}
     */
    private Serving bind(Turn turn, String generationId, @Nullable Reprime reprime, @Nullable Reprime waiting) {
        var entry = bound.put(turn.chat().chatId(), new Bound(generationId, null, waiting));
        if (entry != null) {
            cancelIdle(entry);
        }
        turns.put(turn.queueTaskId(), new ServedTurn(turn.chat().chatId(), generationId));
        return new Serving.Warm(generationId, reprime);
    }

    private static void cancelIdle(Bound entry) {
        var idle = entry.idle();
        if (idle != null) {
            idle.timer().cancel();
        }
    }

    /**
     * The expiry of an idle timer. A timer that had already fired when a later turn cancelled it waits for the
     * monitor and would then see that turn's idle period: only the timer armed last, told by its token, releases.
     */
    private synchronized void releaseIdle(ChatId chatId, Object token) {
        var entry = bound.get(chatId);
        var idle = entry == null ? null : entry.idle();
        if (entry == null || idle == null || idle.token() != token || holdsTurn(entry.generationId())) {
            return;
        }
        live(entry.generationId()).ifPresent(generation -> ending.end(generation, EndCause.RECYCLE));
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
        int budget = turn.role().artifact().recyclingBounds().map(RoleArtifact.Recycling::tokenBudget)
                .orElseGet(turn.role()::contextBudgetTokens);
        var tokens = generation.contextTokens().tokens();
        if (tokens != null && tokens >= budget) {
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
        var pending = entry.pending();
        if (pending != null) {
            return pending;
        }
        var lost = ending.requestedCause(entry.generationId()).filter(EndCause.LOST::equals).isPresent()
                || supervisor.generation(entry.generationId())
                .map(generation -> generation.lifecycle() == WorkerLifecycle.LOST)
                .orElse(true);
        return lost ? Reprime.LOST : Reprime.RELEASED;
    }

    /**
     * What the binding keeps of a chat: its generation, the idle timer armed while no turn is open, and the cause
     * of a re-prime that was not made yet, because its start was declined or an open turn held it off, so that the next
     * turn makes and names it.
     */
    private record Bound(String generationId, @Nullable Idle idle, @Nullable Reprime pending) {
    }

    /** An open turn: its chat and the generation it was served by, which may have ended since. */
    private record ServedTurn(ChatId chatId, String generationId) {
    }

    /** An armed idle timer with the token its expiry is told by. */
    private record Idle(WorkerTimers.Cancellable timer, Object token) {
    }
}
