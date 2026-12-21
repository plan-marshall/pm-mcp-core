/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ActiveIdentity;
import de.planmarshall.core.config.EpicMarkProposal;
import de.planmarshall.core.config.IdentityMarkRules;
import de.planmarshall.core.service.IdentityMarkAnnouncer;
import de.planmarshall.core.service.IdentityMarkEvent;
import de.planmarshall.core.store.EpicColour;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicIdentity;
import de.planmarshall.core.store.EpicIdentityStore;
import de.planmarshall.core.store.EpicMark;
import de.planmarshall.core.store.IdentityMarkRefusal;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The acts that set an epic's identity mark (Provenance items 2, 4, 5 and 7; deliverable 3(c) for the event): the
 * read the form calls for the proposal, the act {@value #ACT_NAME} at {@code start-epic.ready} and in the epic's
 * settings, and the event {@code epic.mark_changed} each accepted change announces. {@link #changeInSettings} takes
 * the epic lock, reads the header and refuses an ended epic before it reads or writes the identity record, so the
 * ended-epic guard and the mark write are one atomic step; {@link EpicSettingsActs#setIdentityMark} delegates to it.
 * <p>
 * The mark is kept on the epic's machine-side record {@code epics/<epic_id>/identity.json}; the pair of the letters
 * is unique among the active epics of the project, and a used pair is refused with the free alternatives and
 * announces nothing. At the start the accepted mark travels into the epic's creation; in the settings the act writes
 * the record. The pair of an ended epic is free again and an ended epic keeps its stored pair.
 *
 * @since 0.1
 */
@UtilityClass
public final class EpicIdentityActs {

    /** The wire name of the act that sets an epic's identity mark. */
    public static final String ACT_NAME = "set_identity_mark";

    private static final String ACTIVE_EPICS = "activeEpics";
    private static final String ACTIVE_EPICS_ELEMENT = "activeEpics element";

    /**
     * One active epic of the project as the acts read it.
     *
     * @param epicId the epic's id
     * @param title  the epic's title, the source of the proposed letters
     * @param mark   the epic's current mark; {@code null} when it carries none
     * @since 0.1
     */
    public record ActiveEpic(String epicId, String title, @Nullable EpicMark mark) {

        /**
         * @throws NullPointerException if the epic id or the title is {@code null}
         */
        public ActiveEpic {
            Objects.requireNonNull(epicId, "epicId");
            Objects.requireNonNull(title, "title");
        }
    }

    /** The result of an epic identity mark act: the applied mark or the refusal. */
    public sealed interface Result permits Applied, Refused, ActRefused {
    }

    /**
     * The mark was applied.
     *
     * @param mark     the applied mark
     * @param previous the mark before the change; {@code null} when the epic carried none
     * @since 0.1
     */
    public record Applied(EpicMark mark, @Nullable EpicMark previous) implements Result {

        /** @throws NullPointerException if the mark is {@code null} */
        public Applied {
            Objects.requireNonNull(mark, "mark");
        }
    }

    /**
     * The mark was refused because its letters pair is in use among the active epics of the project.
     *
     * @param refusal the refusal naming the holder and the free alternatives
     * @since 0.1
     */
    public record Refused(IdentityMarkRefusal refusal) implements Result {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    /**
     * The act was refused on an ended epic before the mark was checked or written.
     *
     * @param refusal the refusal code of the act guard, {@code act_not_available}
     * @since 0.1
     */
    public record ActRefused(String refusal) implements Result {

        /** @throws NullPointerException if the refusal is {@code null} */
        public ActRefused {
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    /**
     * Proposes the epic's mark: the first of the six tones of the project's hue that no active epic of the project
     * uses, repeating from the seventh active epic, and the letters by the proposal rule over the title and the
     * active epics of the project. This is a read the form calls before the act; it announces nothing.
     *
     * @param epicTitle    the epic's title to propose the letters for
     * @param activeEpics  the active epics of the project other than the one proposed
     * @return the proposed epic mark
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static EpicMark propose(String epicTitle, List<ActiveEpic> activeEpics) {
        Objects.requireNonNull(epicTitle, "epicTitle");
        Objects.requireNonNull(activeEpics, ACTIVE_EPICS);
        var identities = identities(activeEpics);
        var colours = new ArrayList<EpicColour>();
        for (var active : activeEpics) {
            Objects.requireNonNull(active, ACTIVE_EPICS_ELEMENT);
            if (active.mark() != null) {
                colours.add(active.mark().colour());
            }
        }
        return EpicMarkProposal.propose(epicTitle, identities, colours);
    }

    /**
     * Sets the epic's mark at {@code start-epic.ready}. The epic is not created yet, so the other active epics of the
     * project are the ones handed in; the accepted mark travels into the epic's creation and announces
     * {@code epic.mark_changed} with no old pair.
     *
     * @param epicId       the id of the epic being started
     * @param title        the title of the epic being started
     * @param requested    the mark the operator took from the proposal or chose
     * @param activeEpics  the active epics of the project other than the one started
     * @param events       where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Result setAtStart(String epicId, String title, EpicMark requested, List<ActiveEpic> activeEpics,
            IdentityMarkAnnouncer events) {
        Objects.requireNonNull(epicId, "epicId");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(requested, "requested");
        Objects.requireNonNull(activeEpics, ACTIVE_EPICS);
        Objects.requireNonNull(events, "events");
        var refusal = IdentityMarkRules.pairInUse(title, requested.letters(), identities(activeEpics));
        if (refusal.isPresent()) {
            return new Refused(refusal.get());
        }
        events.announce(IdentityMarkEvent.EPIC_MARK_CHANGED, epicId, null, requested.letters());
        return new Applied(requested, null);
    }

    /**
     * Changes the epic's mark in its settings under the epic lock: it reads the epic's header, refuses an ended epic
     * with {@code act_not_available} before touching the record, checks the pair in use among the other active epics
     * of the project (the epic's own pair is not a conflict with itself), writes the epic's machine-side record
     * when accepted and announces {@code epic.mark_changed} once with the old and new pair.
     *
     * @param store                the store of the epic's machine-side record
     * @param headers              the store of the epic's header
     * @param machineTerminalReason the machine scope's terminal reason, or {@code null} while the epic lives
     * @param requested            the new mark
     * @param activeEpics          the active epics of the project, including this epic
     * @param events               where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument other than {@code machineTerminalReason} or an element is
     *                              {@code null}
     * @throws StoreRefusal         if the epic's header is absent or unreadable
     */
    public static Result changeInSettings(EpicIdentityStore store, EpicHeaderStore headers,
            @Nullable String machineTerminalReason, EpicMark requested, List<ActiveEpic> activeEpics,
            IdentityMarkAnnouncer events) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(headers, "headers");
        Objects.requireNonNull(requested, "requested");
        Objects.requireNonNull(activeEpics, ACTIVE_EPICS);
        Objects.requireNonNull(events, "events");
        return store.underLock(
                () -> changeInSettingsLocked(store, headers, machineTerminalReason, requested, activeEpics, events));
    }

    private static Result changeInSettingsLocked(EpicIdentityStore store, EpicHeaderStore headers,
            @Nullable String machineTerminalReason, EpicMark requested, List<ActiveEpic> activeEpics,
            IdentityMarkAnnouncer events) {
        var header = headers.read()
                .orElseThrow(() -> StoreRefusal.absent(headers.store(), EpicHeader.FORMAT_VERSION));
        if (!EpicActGuard.offers(header, machineTerminalReason, EpicAct.SETTINGS)) {
            return new ActRefused(EpicActGuard.ACT_NOT_AVAILABLE);
        }
        var others = new ArrayList<ActiveEpic>();
        for (var active : activeEpics) {
            Objects.requireNonNull(active, ACTIVE_EPICS_ELEMENT);
            if (!header.epicId().equals(active.epicId())) {
                others.add(active);
            }
        }
        var refusal = IdentityMarkRules.pairInUse(header.title(), requested.letters(), identities(others));
        if (refusal.isPresent()) {
            return new Refused(refusal.get());
        }
        var previous = store.read().map(EpicIdentity::mark).orElse(null);
        store.write(new EpicIdentity(requested));
        events.announce(IdentityMarkEvent.EPIC_MARK_CHANGED, header.epicId(),
                previous == null ? null : previous.letters(), requested.letters());
        return new Applied(requested, previous);
    }

    private static List<ActiveIdentity> identities(List<ActiveEpic> activeEpics) {
        var identities = new ArrayList<ActiveIdentity>();
        for (var active : activeEpics) {
            Objects.requireNonNull(active, ACTIVE_EPICS_ELEMENT);
            identities.add(new ActiveIdentity(active.title(),
                    active.mark() == null ? null : active.mark().letters()));
        }
        return identities;
    }
}
