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

import java.util.Objects;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Source;

/**
 * The chat about a start's pending entry (state-catalogue.adoc § Chatting with the Planning Role, Apply paths,
 * <i>A start</i>; State Catalogue § {@code start.sources}, {@code start-epic.sources}, {@code start.chat};
 * PM-WF-24).
 * <p>
 * {@link #offer} states when {@code start.sources} and {@code start-epic.sources} offer the act <i>chat</i>: once at
 * least one source is stored and every source from outside the machine is screened, where a lesson derived from
 * untrusted content counts as screened and stays marked untrusted; disabled with the routing's reason and detail while
 * the planning role does not qualify, and with the state's own guard while the sources are not yet stored and screened;
 * never for an entry a recipe is bound to. The chat's one change is a {@link Description}: a rewrite of a description
 * or an addition, which the called chat carries to its caller ({@code chat.carried}, exit {@code proposed}) and the
 * main workflow stores as a new source through {@code start.store-description}, with the chat and the turn of the
 * accepted proposal as its origin. Starting never waits for the chat: {@link #offer} is no guard of {@code start}.
 *
 * @since 0.1
 */
@UtilityClass
public class StartChat {

    /** The guard of a state whose entry holds no stored source yet. */
    public static final String SOURCES_NOT_STORED = "sources_not_stored";

    /** The guard of a state whose entry holds a source from outside the machine that is not screened. */
    public static final String SOURCES_NOT_SCREENED = "sources_not_screened";

    /** The detail of {@link #SOURCES_NOT_STORED}. */
    static final String NOT_STORED_DETAIL = "no source of the entry is stored yet";

    /** The detail of {@link #SOURCES_NOT_SCREENED}. */
    static final String NOT_SCREENED_DETAIL = "a source from outside the machine is not screened yet";

    /** The greatest length of a description, in characters, as {@code start.store-description} bounds it. */
    public static final int DESCRIPTION_MAX_LENGTH = 32_768;

    /**
     * Whether the act <i>chat</i> is offered.
     *
     * @since 0.1
     */
    public sealed interface Offer permits Offer.None, Offer.Disabled, Offer.Enabled {

        /**
         * The act is not offered: a recipe is bound to the entry.
         *
         * @since 0.1
         */
        record None() implements Offer {
        }

        /**
         * The act is offered disabled.
         *
         * @param reason the state's own guard ({@link #SOURCES_NOT_STORED}, {@link #SOURCES_NOT_SCREENED}), else the
         *               routing's closed reason by its wire name
         * @param detail the cause in words: what the guard waits for, else the routing's detail, which names the
         *               harness where the harness is the cause
         * @since 0.1
         */
        record Disabled(String reason, String detail) implements Offer {

            /** @throws NullPointerException if a component is {@code null} */
            public Disabled {
                Objects.requireNonNull(reason, "reason");
                Objects.requireNonNull(detail, "detail");
            }
        }

        /**
         * The act is offered.
         *
         * @param role      the planning role the chat routes to
         * @param untrusted whether a stored source is untrusted, so the chat's scope and its replies stay marked
         * @since 0.1
         */
        record Enabled(String role, boolean untrusted) implements Offer {

            /** @throws NullPointerException if the role is {@code null} */
            public Enabled {
                Objects.requireNonNull(role, "role");
            }
        }
    }

    /**
     * The one change a chat about an entry proposes: a description, a rewrite of one or an addition.
     *
     * @param text   the description, 1 to {@value StartChat#DESCRIPTION_MAX_LENGTH} characters and not blank
     * @param origin the chat and the turn of the proposal the operator accepted
     * @since 0.1
     */
    public record Description(String text, ChatOrigin origin) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the text is blank or too long
         */
        public Description {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(origin, "origin");
            if (text.isBlank() || text.codePointCount(0, text.length()) > DESCRIPTION_MAX_LENGTH) {
                throw new IllegalArgumentException(
                        "A description is 1 to %d characters and not blank".formatted(DESCRIPTION_MAX_LENGTH));
            }
        }
    }

    /**
     * @param entry the pending entry
     * @return the chat subject of the entry: the start of a plan or of an epic
     */
    public static ChatSubject subject(PendingEntryRecord entry) {
        Objects.requireNonNull(entry, "entry");
        var entryId = entry.entryId().value();
        return entry.kind() == PendingEntryRecord.Kind.EPIC ? new ChatSubject.StartEpic(entryId)
                : new ChatSubject.StartPlan(entryId);
    }

    /**
     * Decides the offer of the act <i>chat</i> at {@code start.sources} or {@code start-epic.sources}.
     *
     * @param entry   the pending entry
     * @param sources the entry's stored sources
     * @param route   the routing of the entry's chat subject, as {@link ChatRouting#route} answers it
     * @return the offer
     */
    public static Offer offer(PendingEntryRecord entry, SourceManifest sources, ChatRouting.Route route) {
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(route, "route");
        if (entry.bootstrap().recipe() != null) {
            return new Offer.None();
        }
        if (sources.sources().isEmpty()) {
            return new Offer.Disabled(SOURCES_NOT_STORED, NOT_STORED_DETAIL);
        }
        if (sources.sources().stream().anyMatch(StartChat::unscreened)) {
            return new Offer.Disabled(SOURCES_NOT_SCREENED, NOT_SCREENED_DETAIL);
        }
        return switch (route) {
            case ChatRouting.Route.Disabled disabled ->
                new Offer.Disabled(disabled.reason().wireName(), disabled.detail());
            case ChatRouting.Route.Enabled enabled -> new Offer.Enabled(enabled.role(), sources.sources().stream()
                    .anyMatch(source -> source.trust() != SourceManifest.Trust.TRUSTED));
        };
    }

    /**
     * Makes the accepted proposal of a chat about an entry the change its caller stores.
     *
     * @param proposal the description the chat proposed and the operator accepted
     * @param origin   the chat and the turn of the accepted proposal
     * @return the description {@code start.store-description} stores as a new source
     */
    public static Description carried(String proposal, ChatOrigin origin) {
        return new Description(proposal, origin);
    }

    /**
     * A source no model but the screener reads yet: one from outside the machine, or a lesson derived from untrusted
     * text, whose verdict is neither {@code clean} nor accepted by the operator.
     */
    private static boolean unscreened(Source source) {
        return source.trust() == SourceManifest.Trust.UNTRUSTED
                && source.verdict() != SourceManifest.Verdict.CLEAN
                && source.verdict() != SourceManifest.Verdict.ACCEPTED;
    }
}
