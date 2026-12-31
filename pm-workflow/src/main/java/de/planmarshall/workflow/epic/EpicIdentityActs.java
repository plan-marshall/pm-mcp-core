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
import java.util.function.Consumer;
import java.util.function.Supplier;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ActiveIdentity;
import de.planmarshall.core.config.EpicMarkProposal;
import de.planmarshall.core.config.IdentityMarkRules;
import de.planmarshall.core.service.AnnouncedMark;
import de.planmarshall.core.service.IdentityMarkAnnouncer;
import de.planmarshall.core.service.IdentityMarkEvent;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicColour;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicIdentity;
import de.planmarshall.core.store.EpicIdentityStore;
import de.planmarshall.core.store.EpicMark;
import de.planmarshall.core.store.IdentityMarkRefusal;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.LockLevel;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.workflow.task.PlanActRefusal;

/**
 * The acts that set an epic's identity mark (Provenance items 2, 4, 5 and 7; deliverable 3(c) for the event): the
 * read the form calls for the proposal, the act {@value #ACT_NAME} at {@code start-epic.ready} and in the epic's
 * settings, and the event {@code epic.mark_changed} each accepted change announces. {@link #changeInSettings} takes
 * the epic lock, reads the header and refuses an ended epic before it reads or writes the identity record, so the
 * ended-epic guard and the mark write are one atomic step; {@link EpicSettingsActs#setIdentityMark} delegates to it.
 * <p>
 * The mark is kept on the epic's machine-side record {@code epics/<epic_id>/identity.json}; the pair of the letters
 * is unique among the active epics of the project, and a used pair is refused with the free alternatives and
 * announces nothing. The acts are given the epics of the project, ended ones included, and read from the records of
 * each whether it is active, so the pair of an ended epic is free again whatever list a caller hands in; an ended epic
 * keeps its stored pair. Every act announces only after the owning write returned: at the start the write the caller
 * hands in, in the settings the act's own write of the record.
 * <p>
 * The check at {@code start-epic.ready} is made over the epics that exist then, and an epic being started is none of
 * them: two starts see neither each other nor each other's letters. So the creation checks the pair once more
 * ({@link #writeAtCreation}), under the workspace lock of the project, over the epics it reads under that lock.
 * Another epic is seen through its ledger header, so the creation writes the ledger of the new epic under that same
 * lock, as a step it is handed: it reads the epics, checks the pair, has the ledger written and writes the record,
 * and releases the lock only then. A refusal comes before the first write. The order of the two writes is the one of
 * the creation (State Catalogue, {@code start.create-scope} for an epic): first the ledger, then the machine store,
 * so a stop between the two leaves a ledger the start adopts and never a machine directory without one. A stop behind
 * the mark and before {@code status.json} leaves a machine directory that holds the mark alone: the start adopts that
 * epic too, because it asks for the status and not for the directory, and the epic keeps its mark. The workspace lock
 * stands before every epic lock in the lock order, so the header's and the record's own writes on the epic lock are
 * taken inside it.
 *
 * @since 0.1
 */
@UtilityClass
public final class EpicIdentityActs {

    /** The wire name of the act that sets an epic's identity mark. */
    public static final String ACT_NAME = "set_identity_mark";

    private static final String PARAM_REQUESTED = "requested";
    private static final String EPICS = "epics";

    /**
     * One epic of the project as the acts read it, ended ones included. Whether it is active is read from its records
     * ({@link EpicActGuard#ended}), never claimed by the caller.
     *
     * @param header                the epic's ledger header: its id, its title (the source of the proposed letters) and
     *                              its lifecycle
     * @param machineTerminalReason the terminal reason its machine scope records; {@code null} while it lives
     * @param mark                  the epic's current mark; {@code null} when it carries none
     * @since 0.1
     */
    public record ProjectEpic(EpicHeader header, @Nullable String machineTerminalReason, @Nullable EpicMark mark) {

        /** @throws NullPointerException if the header is {@code null} */
        public ProjectEpic {
            Objects.requireNonNull(header, "header");
        }

        private boolean isActive() {
            return !EpicActGuard.ended(header, machineTerminalReason);
        }
    }

    /**
     * The epic a creation writes the mark of.
     *
     * @param epicId the id of the epic being created
     * @param title  its title, which the refusal names the alternatives for
     * @since 0.1
     */
    public record Created(String epicId, String title) {

        /** @throws NullPointerException if a component is {@code null} */
        public Created {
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
     * The act was refused on an ended epic or in a released project before the mark was checked or written.
     *
     * @param refusal the refusal code of the act guard, {@code epic_ended} or {@code project_released}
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
     * @param epicTitle the epic's title to propose the letters for
     * @param epics     the other epics of the project; ended ones do not count
     * @return the proposed epic mark
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static EpicMark propose(String epicTitle, List<ProjectEpic> epics) {
        Objects.requireNonNull(epicTitle, "epicTitle");
        Objects.requireNonNull(epics, EPICS);
        var colours = new ArrayList<EpicColour>();
        for (var epic : epics) {
            var mark = epic.mark();
            if (epic.isActive() && mark != null) {
                colours.add(mark.colour());
            }
        }
        return EpicMarkProposal.propose(epicTitle, identities(epics), colours);
    }

    /**
     * Sets the epic's mark at {@code start-epic.ready}. The epic is not created yet, so the owning write keeps the mark
     * with the start's entry, from which {@code start.create-scope} writes it to the epic's machine-side record; the
     * accepted change announces {@code epic.mark_changed} with no old mark.
     *
     * @param epicId    the id of the epic being started
     * @param title     the title of the epic being started
     * @param requested the mark the operator took from the proposal or chose
     * @param epics     the epics of the project, ended ones included
     * @param write     the owning write of the accepted mark; what it throws ends the act unannounced
     * @param events    where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Result setAtStart(String epicId, String title, EpicMark requested, List<ProjectEpic> epics,
            Consumer<EpicMark> write, IdentityMarkAnnouncer events) {
        Objects.requireNonNull(epicId, "epicId");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(requested, PARAM_REQUESTED);
        Objects.requireNonNull(epics, EPICS);
        Objects.requireNonNull(write, "write");
        Objects.requireNonNull(events, "events");
        var refusal = IdentityMarkRules.pairInUse(title, requested.letters(), identities(epics));
        if (refusal.isPresent()) {
            return new Refused(refusal.get());
        }
        write.accept(requested);
        events.announce(IdentityMarkEvent.EPIC_MARK_CHANGED, epicId, null, AnnouncedMark.of(requested));
        return new Applied(requested, null);
    }

    /**
     * Creates the ledger and the mark of an epic that is being created ({@code start.create-scope}), and checks the
     * pair once more before: under the workspace lock of the project it reads the epics of the project, refuses a
     * pair another active epic took since {@link #setAtStart} accepted it, with the refusal that act gives, then has
     * the ledger of the new epic written and writes the mark to its machine-side record. All four steps run under the
     * one lock, so a second creation of the project reads the header and the record the first wrote: without the
     * ledger step inside, the first epic would be invisible to the second between its record and its ledger.
     * <p>
     * A refused creation writes nothing: the refusal comes before the ledger step. The ledger is written before the
     * record, so a creation that stops between the two leaves a ledger without a machine directory, which the start
     * adopts ({@code start-epic.adopt}); such an epic reads as one without a mark. A creation that stops behind the
     * record leaves an epic without {@code status.json}, which the start adopts with its mark: an epic is adoptable
     * when {@code epics/<epic_id>/} holds neither a {@code status.json} nor the tombstone {@code deleted.json},
     * whatever else is in it. What the ledger step throws ends the act with the record unwritten. The change was
     * announced when the start accepted it; the creation announces nothing.
     * <p>
     * The ledger step runs under the workspace lock, which every creation and every change of a mark in the project
     * waits for: it only writes the ledger and calls nothing that waits. A creation can be repeated after a stop, so
     * the step looks first whether the header of the epic stands and then leaves the ledger as it is.
     *
     * @param locks       the lock manager of the runtime
     * @param projectLock the workspace lock of the project, {@link LockKey#workspace}
     * @param store       the store of the new epic's machine-side record
     * @param created     the id and the title of the epic being created
     * @param requested   the mark the start accepted
     * @param epics       reads the epics of the project from their ledger headers, ended ones included; called under
     *                    the lock
     * @param ledger      writes the ledger of the new epic, its header {@code epic.json} above all; called under the
     *                    lock once the pair is free, before the record is written
     * @return the applied mark, or the refusal naming the holder and the free alternatives
     * @throws NullPointerException     if an argument, the list read or an element of it is {@code null}
     * @throws IllegalArgumentException if the lock is not a workspace lock
     */
    public static Result writeAtCreation(LockManager locks, LockKey projectLock, EpicIdentityStore store,
            Created created, EpicMark requested, Supplier<List<ProjectEpic>> epics, Runnable ledger) {
        Objects.requireNonNull(locks, "locks");
        Objects.requireNonNull(projectLock, "projectLock");
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(created, "created");
        Objects.requireNonNull(requested, PARAM_REQUESTED);
        Objects.requireNonNull(epics, EPICS);
        Objects.requireNonNull(ledger, "ledger");
        if (projectLock.level() != LockLevel.WORKSPACE) {
            throw new IllegalArgumentException("The creation of an epic checks its letters under the workspace lock"
                    + " of the project, not under " + projectLock.level());
        }
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(projectLock);
            var others = Objects.requireNonNull(epics.get(), EPICS).stream()
                    .filter(epic -> !created.epicId().equals(epic.header().epicId())).toList();
            var refusal = IdentityMarkRules.pairInUse(created.title(), requested.letters(), identities(others));
            if (refusal.isPresent()) {
                return new Refused(refusal.get());
            }
            ledger.run();
            store.write(new EpicIdentity(requested));
            return new Applied(requested, null);
        }
    }

    /**
     * Changes the epic's mark in its settings under the epic lock: it reads the epic's header, refuses an ended epic
     * with {@code epic_ended} and a released project with {@code project_released} before it, before touching the
     * record, checks the pair in use among the other active epics of the project (the epic's own pair is not a conflict
     * with itself), writes the epic's machine-side record when accepted and announces {@code epic.mark_changed} once
     * with the old and new mark.
     *
     * @param store                 the store of the epic's machine-side record
     * @param headers               the store of the epic's header
     * @param machineTerminalReason the machine scope's terminal reason, or {@code null} while the epic lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     * @param requested             the new mark
     * @param epics                 the epics of the project, this epic and ended ones included
     * @param events                where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument other than {@code machineTerminalReason} or an element is
     *                              {@code null}
     * @throws StoreRefusal         if the epic's header is absent or unreadable
     */
    public static Result changeInSettings(EpicIdentityStore store, EpicHeaderStore headers,
            @Nullable String machineTerminalReason, boolean projectReleased, EpicMark requested,
            List<ProjectEpic> epics, IdentityMarkAnnouncer events) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(headers, "headers");
        Objects.requireNonNull(requested, PARAM_REQUESTED);
        Objects.requireNonNull(epics, EPICS);
        Objects.requireNonNull(events, "events");
        return store.underLock(() -> changeInSettingsLocked(store, headers, machineTerminalReason, projectReleased,
                requested, epics, events));
    }

    private static Result changeInSettingsLocked(EpicIdentityStore store, EpicHeaderStore headers,
            @Nullable String machineTerminalReason, boolean projectReleased, EpicMark requested,
            List<ProjectEpic> epics, IdentityMarkAnnouncer events) {
        var header = headers.read()
                .orElseThrow(() -> StoreRefusal.absent(headers.store(), EpicHeader.FORMAT_VERSION));
        var actRefusal = EpicActGuard.refusal(header, machineTerminalReason, projectReleased, EpicAct.SETTINGS);
        if (actRefusal.isPresent()) {
            return new ActRefused(actRefusal.get().wireName());
        }
        var others = epics.stream().filter(epic -> !header.epicId().equals(epic.header().epicId())).toList();
        var refusal = IdentityMarkRules.pairInUse(header.title(), requested.letters(), identities(others));
        if (refusal.isPresent()) {
            return new Refused(refusal.get());
        }
        var previous = store.read().map(EpicIdentity::mark).orElse(null);
        store.write(new EpicIdentity(requested));
        events.announce(IdentityMarkEvent.EPIC_MARK_CHANGED, header.epicId(),
                previous == null ? null : AnnouncedMark.of(previous), AnnouncedMark.of(requested));
        return new Applied(requested, previous);
    }

    /** @return the active ones of the epics, by the state their records hold */
    private static List<ActiveIdentity> identities(List<ProjectEpic> epics) {
        return epics.stream().filter(ProjectEpic::isActive).map(epic -> {
            var mark = epic.mark();
            return new ActiveIdentity(epic.header().title(), mark == null ? null : mark.letters());
        }).toList();
    }
}
