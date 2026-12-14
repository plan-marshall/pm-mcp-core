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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.plan.PlanFacts;
import lombok.experimental.UtilityClass;

/**
 * The contract of the compiled unit {@code chat} (state-catalogue.adoc § Chatting with the Planning Role; workflow-dsl
 * § Workflow Definition Units, § Reusable Sub-Workflows): the unit is compiled into the binary and never designable,
 * a chat called by a state stands on the call stack and carries the caller's phase with the exits {@code ended} and
 * {@code proposed}, and a hosted chat is an instance with its own state that never moves its subject's state or call
 * stack, one at a time per subject.
 * <p>
 * The engine's {@code CallGraphExpansion} carries the phase of a called sub-workflow at verification time; this class
 * states the contract over a parsed unit and exposes the phase a called chat carries so the contract can be checked
 * against a fixture copy of the unit whose text is owed to the assembly.
 *
 * @since 0.1
 */
@UtilityClass
public class ChatUnitContract {

    /** The identifier of the compiled chat unit. */
    public static final String UNIT_ID = "chat";

    /** The closed set of states that call the chat. */
    public static final Set<String> CALL_SITES = Set.of("decision.chat", "start.chat", "start-epic.chat",
            "decomposition.chat", "review.chat");

    /** The exit contract of the chat unit. */
    public static final Set<String> EXITS = Set.of("ended", "proposed");

    /** The violation of a unit that is not compiled only. */
    public static final String UNIT_NOT_DESIGNABLE = "unit_not_designable";

    /** The violation of a unit that is not the chat unit. */
    public static final String UNIT_ID_MISMATCH = "unit_id_mismatch";

    /** The violation of a unit that is not a sub-workflow. */
    public static final String UNIT_TYPE_MISMATCH = "unit_type_mismatch";

    /** The violation of a unit whose exits are not {@code ended} and {@code proposed}. */
    public static final String EXIT_CONTRACT_MISMATCH = "exit_contract_mismatch";

    private static final String SUBJECT = "subject";

    // The unit identifiers workflow-dsl § Designable Workflow Units and Compiled Invariants makes designable;
    // recipe workflows are designable by recipe key and are no unit identifier.
    private static final Set<String> DESIGNED_UNITS;
    private static final String REMEDIATION_PREFIX = "remediation.";

    static {
        var names = new LinkedHashSet<String>();
        names.addAll(Phase.unitIds());
        names.addAll(Set.of("land", "sanity-check", "git.commit_and_push", "replan", "adjudicate.decisions"));
        for (var axis : PlanFacts.Axis.values()) {
            names.addAll(axis.variants());
        }
        DESIGNED_UNITS = Set.copyOf(names);
    }

    /**
     * @param unitId a unit identifier
     * @return whether the unit is designable and may be placed by a project or machine
     */
    public static boolean isDesignable(String unitId) {
        Objects.requireNonNull(unitId, "unitId");
        return DESIGNED_UNITS.contains(unitId) || unitId.startsWith(REMEDIATION_PREFIX);
    }

    /**
     * Checks a parsed unit against the chat contract.
     *
     * @param unit the parsed unit
     * @return the contract violations; empty when the unit satisfies the contract
     */
    public static List<String> validateUnit(WorkflowDefinition unit) {
        Objects.requireNonNull(unit, "unit");
        var violations = new ArrayList<String>();
        if (!UNIT_ID.equals(unit.id())) {
            violations.add(UNIT_ID_MISMATCH);
        }
        if (unit.origin() != UnitOrigin.DEFAULT || isDesignable(unit.id())) {
            violations.add(UNIT_NOT_DESIGNABLE);
        }
        if (unit.frontmatter().type() != UnitType.SUBWORKFLOW) {
            violations.add(UNIT_TYPE_MISMATCH);
        }
        if (!declaredExits(unit).equals(EXITS) || !frontmatterExits(unit).equals(EXITS)) {
            violations.add(EXIT_CONTRACT_MISMATCH);
        }
        return List.copyOf(violations);
    }

    /**
     * The phase a chat called from the given root carries: the phase of the enclosing phase sub-workflow on the call
     * stack, as the engine's call-graph expansion carries it into every called sub-workflow that is no phase itself.
     *
     * @param root     the calling unit or the root unit that reaches the chat
     * @param callable the callable units by identifier, the chat unit among them under {@value #UNIT_ID}
     * @return the phase the called chat carries; empty when no phase encloses the call
     */
    public static Optional<Phase> calledChatPhase(WorkflowDefinition root,
            Map<String, WorkflowDefinition> callable) {
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(callable, "callable");
        var units = new LinkedHashMap<String, WorkflowDefinition>();
        units.put(root.id(), root);
        units.putAll(callable);
        var phases = new LinkedHashMap<String, Phase>();
        var queue = new ArrayDeque<Map.Entry<String, Optional<Phase>>>();
        var rootPhase = Phase.ofUnit(root.id());
        rootPhase.ifPresent(phase -> phases.put(root.id(), phase));
        queue.add(Map.entry(root.id(), rootPhase));
        var seen = new HashSet<String>();
        while (!queue.isEmpty()) {
            var current = queue.poll();
            var definition = seen.add(current.getKey()) ? units.get(current.getKey()) : null;
            if (definition != null) {
                for (var state : definition.states().values()) {
                    if (state.behavior() instanceof StateBehavior.SubWorkflowCall call
                            && units.containsKey(call.subWorkflowId())) {
                        var phase = Phase.ofUnit(call.subWorkflowId()).or(current::getValue);
                        phase.ifPresent(found -> phases.putIfAbsent(call.subWorkflowId(), found));
                        queue.add(Map.entry(call.subWorkflowId(), phase));
                    }
                }
            }
        }
        return Optional.ofNullable(phases.get(UNIT_ID));
    }

    private static Set<String> declaredExits(WorkflowDefinition unit) {
        var exits = new LinkedHashSet<String>();
        for (var state : unit.states().values()) {
            var outcome = state.terminalOutcome();
            if (outcome != null && !"stepped_out".equals(outcome.id())) {
                exits.add(outcome.id());
            }
        }
        return exits;
    }

    private static Set<String> frontmatterExits(WorkflowDefinition unit) {
        var exits = new LinkedHashSet<String>();
        unit.frontmatter().exits().forEach(element -> exits.add(element.name()));
        return exits;
    }

    /**
     * The hosted chats of one runtime: one instance per subject at a time, each with its own state. A hosted chat
     * never touches its subject's current state or call stack.
     *
     * @since 0.1
     */
    public static final class HostedChats {

        private final Map<String, HostedChat> openBySubject = new LinkedHashMap<>();

        /**
         * Opens a hosted chat for the subject, one at a time per subject.
         *
         * @param subject        the subject the chat is about
         * @param chatId         the chat's id
         * @param subjectPosition the subject's current state and call stack, which the hosted chat never moves
         * @return the opened hosted chat in its own start state {@code chat.open}
         * @throws IllegalStateException if the subject already has an open hosted chat
         */
        public HostedChat open(ChatSubject subject, ChatId chatId, SubjectPosition subjectPosition) {
            Objects.requireNonNull(subject, SUBJECT);
            Objects.requireNonNull(chatId, "chatId");
            Objects.requireNonNull(subjectPosition, "subjectPosition");
            var key = key(subject);
            if (openBySubject.containsKey(key)) {
                throw new IllegalStateException("a hosted chat is already open for the subject: " + subject.id());
            }
            var hosted = new HostedChat(subject, chatId, new HostedState("chat.open", subjectPosition));
            openBySubject.put(key, hosted);
            return hosted;
        }

        /**
         * @param subject the subject of the hosted chat
         * @return the subject's open hosted chat; empty when none is open
         */
        public Optional<HostedChat> find(ChatSubject subject) {
            Objects.requireNonNull(subject, SUBJECT);
            return Optional.ofNullable(openBySubject.get(key(subject)));
        }

        /**
         * Advances the hosted chat's own state, leaving the subject's state and call stack untouched.
         *
         * @param subject the subject of the hosted chat
         * @param state   the chat's next state
         * @return the advanced hosted chat
         * @throws IllegalStateException if the subject has no open hosted chat
         */
        public HostedChat advance(ChatSubject subject, String state) {
            Objects.requireNonNull(subject, SUBJECT);
            Objects.requireNonNull(state, "state");
            var current = openBySubject.get(key(subject));
            if (current == null) {
                throw new IllegalStateException("no hosted chat is open for the subject: " + subject.id());
            }
            var advanced = current.to(state);
            openBySubject.put(key(subject), advanced);
            return advanced;
        }

        /**
         * Closes the subject's hosted chat.
         *
         * @param subject the subject of the hosted chat
         * @throws IllegalStateException if the subject has no open hosted chat
         */
        public void close(ChatSubject subject) {
            Objects.requireNonNull(subject, SUBJECT);
            if (openBySubject.remove(key(subject)) == null) {
                throw new IllegalStateException("no hosted chat is open for the subject: " + subject.id());
            }
        }

        private static String key(ChatSubject subject) {
            return subject.kind().wireName() + ":" + subject.id();
        }
    }

    /**
     * The subject's current state and call stack as read when the hosted chat opens; the hosted chat carries this
     * snapshot unchanged and never writes it.
     *
     * @param currentState the subject's current state
     * @param callStack    the subject's call stack
     * @since 0.1
     */
    public record SubjectPosition(String currentState, List<String> callStack) {

        /**
         * @throws NullPointerException     if the state or call stack is {@code null}
         * @throws IllegalArgumentException if the state is blank
         */
        public SubjectPosition {
            Objects.requireNonNull(currentState, "currentState");
            Objects.requireNonNull(callStack, "callStack");
            if (currentState.isBlank()) {
                throw new IllegalArgumentException("A subject current state is not blank");
            }
            callStack = List.copyOf(callStack);
        }
    }

    /**
     * One hosted chat instance: its subject, its id, its own state and the subject position it leaves untouched.
     *
     * @param subject    the subject the chat is about
     * @param chatId     the chat id
     * @param hostedState the chat's own state and the subject position
     * @since 0.1
     */
    public record HostedChat(ChatSubject subject, ChatId chatId, HostedState hostedState) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public HostedChat {
            Objects.requireNonNull(subject, SUBJECT);
            Objects.requireNonNull(chatId, "chatId");
            Objects.requireNonNull(hostedState, "hostedState");
        }

        /** @return the chat's own state */
        public String state() {
            return hostedState.state();
        }

        /** @return the subject's position, unchanged by the hosted chat */
        public SubjectPosition subjectPosition() {
            return hostedState.subjectPosition();
        }

        private HostedChat to(String nextState) {
            return new HostedChat(subject, chatId, new HostedState(nextState, hostedState.subjectPosition()));
        }
    }

    /**
     * The hosted chat's own state beside the subject position snapshot it leaves untouched.
     *
     * @param state           the chat's own state
     * @param subjectPosition the subject's current state and call stack
     * @since 0.1
     */
    public record HostedState(String state, SubjectPosition subjectPosition) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the state is blank
         */
        public HostedState {
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(subjectPosition, "subjectPosition");
            if (state.isBlank()) {
                throw new IllegalArgumentException("A hosted chat state is not blank");
            }
        }
    }
}
