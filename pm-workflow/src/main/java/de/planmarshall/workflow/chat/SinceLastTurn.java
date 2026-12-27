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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatTurn;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome;
import de.planmarshall.core.store.NarrativeLine;

/**
 * The offer fact {@code since_last_turn} of a chat's turn (Model Work § Since the Last Turn): the narrative lines of
 * the chat's subject and the outcomes of the chat's own proposals since the turn the generation served last.
 * <p>
 * It is read from the notices of the transcript, so the role is told what the operator sees and nothing else.
 * <p>
 * The order is the caller's, and it is fixed: it writes the notices that are due, starts the reply turn, and only then
 * composes the fact. While a reply is written no notice is written, so every notice of the transcript stands either
 * before that reply turn, and is in the fact composed now, or behind it, and is in the next one. A fact composed
 * before the reply is started would miss a notice written between the two, and the next fact, read from the reply turn
 * on, would not hold it either.
 *
 * @param lines    the lines, in the order the transcript tells them
 * @param outcomes the outcomes of the chat's own proposals, in that order
 * @since 0.1
 */
public record SinceLastTurn(List<NarrativeLine> lines, List<ProposalOutcome> outcomes) {

    /** @throws NullPointerException if a component or an element is {@code null} */
    public SinceLastTurn {
        lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
        outcomes = List.copyOf(Objects.requireNonNull(outcomes, "outcomes"));
    }

    /**
     * @param turns        the turns of the chat's transcript, in their order, read after the reply turn of the offer
     *                     was started
     * @param previousTurn the reply turn the chat's generation served last; {@code null} on its first turn, which is
     *                     primed with the subject's core instead
     * @return what happened after that turn, with empty lists where nothing did; empty on a generation's first turn
     */
    public static Optional<SinceLastTurn> after(List<ChatTurn> turns, @Nullable TurnId previousTurn) {
        Objects.requireNonNull(turns, "turns");
        if (previousTurn == null) {
            return Optional.empty();
        }
        return Optional.of(of(turns.stream()
                .filter(turn -> turn.turnId().number().compareTo(previousTurn.number()) > 0).toList()));
    }

    /**
     * @param notice a turn of the transcript
     * @return what that turn tells; empty lists for a message and a reply
     */
    static SinceLastTurn of(ChatTurn notice) {
        return of(List.of(notice));
    }

    private static SinceLastTurn of(List<ChatTurn> turns) {
        var lines = new ArrayList<NarrativeLine>();
        var outcomes = new ArrayList<ProposalOutcome>();
        for (var turn : turns) {
            lines.addAll(turn.lines());
            if (turn.proposal() != null) {
                outcomes.add(turn.proposal());
            }
        }
        return new SinceLastTurn(lines, outcomes);
    }

    /**
     * One outcome with its finding. The detail is data and can hold what a worker submitted: it stands as one quoted
     * value with its quotes escaped and its further lines indented, so no part of it reads as an outcome or a turn.
     */
    private static String rendered(ProposalOutcome outcome) {
        var told = "proposal %s %s".formatted(outcome.turnId().value(), outcome.state().wireName());
        var finding = outcome.finding();
        if (finding == null) {
            return told;
        }
        var detail = finding.detail();
        return "%s (%s%s)".formatted(told, finding.key().wireName(),
                detail == null ? "" : ": \"%s\"".formatted(
                        ChatCore.indented(detail.replace("\\", "\\\\").replace("\"", "\\\""))));
    }

    /**
     * @return the lines and outcomes as text for the core's window: keys, identifiers and closed values, and the detail
     *         of a proposal's finding
     */
    String rendered() {
        return Stream.concat(
                lines.stream().map(line -> line.key().wireName() + line.args().entrySet().stream()
                        .map(argument -> " %s=%s".formatted(argument.getKey(), argument.getValue()))
                        .collect(Collectors.joining())),
                outcomes.stream().map(SinceLastTurn::rendered)).collect(Collectors.joining("; "));
    }
}
