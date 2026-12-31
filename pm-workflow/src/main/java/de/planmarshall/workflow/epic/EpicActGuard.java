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

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.workflow.task.PlanActRefusal;

/**
 * Answers whether an epic offers an act of Model Work § An Epic's Actions: an epic that has ended refuses every writing
 * act with {@code epic_ended}, an act of a released project with {@code project_released} before it, while chat stays
 * read-only and offered, and an active or a decomposing epic offers them all.
 * <p>
 * An epic has ended when its header's lifecycle is {@code terminal} or its machine scope records a terminal reason
 * ({@code completed}, {@code cancelled} or {@code released}). The header alone is not the test: a released epic keeps
 * its ledger header unchanged and records {@code released} in the machine store only, and the archive move sets
 * {@code lifecycle} {@code terminal} with {@code archived_at} before it lands, so an archive committed but not yet
 * landed already reads ended here.
 * <p>
 * Whether the project is released is a fact the caller hands in, as {@link
 * de.planmarshall.workflow.primitive.StartGate} has its lifecycle fact; the guard reads no enrolment. An epic ended by
 * a release answers {@code project_released} only while the project is released now: a project can be enrolled again,
 * and its old epic is then ended and nothing more.
 * <p>
 * The acts refused on an ended epic are the closed list {@link #refusedWhenEnded()}; the completeness test asserts that
 * it covers {@link EpicAct} at run time, so a writing act added without its rule fails the test rather than opening a
 * path on an ended epic. The guard builds and calls nothing: each engine caller adds the call with its own refusal test.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicActGuard {

    private static final EnumSet<EpicAct> REFUSED_WHEN_ENDED = EnumSet.of(
            EpicAct.NEXT_PLAN,
            EpicAct.DECOMPOSE_AGAIN,
            EpicAct.AUTOMATIC_SWITCH,
            EpicAct.SETTINGS,
            EpicAct.REVIEW,
            EpicAct.ARCHIVE,
            EpicAct.CANCEL);

    /** @return the writing acts an ended epic refuses, a copy of the closed rule set; chat is not one */
    public static Set<EpicAct> refusedWhenEnded() {
        return Collections.unmodifiableSet(EnumSet.copyOf(REFUSED_WHEN_ENDED));
    }

    /**
     * @param header                 the epic's ledger header
     * @param machineTerminalReason  the terminal reason the machine scope records, or {@code null} while it lives; the
     *                               workflow state store validates it to {@code completed}, {@code cancelled} or
     *                               {@code released}, and any non-null value reads as ended, so an unknown value fails
     *                               closed
     * @return whether the epic has ended
     */
    public static boolean ended(EpicHeader header, @Nullable String machineTerminalReason) {
        Objects.requireNonNull(header, "header");
        return header.lifecycle() == EpicHeader.Lifecycle.TERMINAL || machineTerminalReason != null;
    }

    /**
     * Why the epic refuses the act, or empty when it offers it.
     *
     * @param header                the epic's ledger header
     * @param machineTerminalReason the terminal reason the machine scope records, or {@code null} while it lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     * @param act                   the act
     * @return {@code project_released} and then {@code epic_ended} for a writing act, empty while offered
     */
    public static Optional<PlanActRefusal> refusal(EpicHeader header, @Nullable String machineTerminalReason,
            boolean projectReleased, EpicAct act) {
        Objects.requireNonNull(header, "header");
        Objects.requireNonNull(act, "act");
        if (!REFUSED_WHEN_ENDED.contains(act)) {
            return Optional.empty();
        }
        if (projectReleased) {
            return Optional.of(PlanActRefusal.PROJECT_RELEASED);
        }
        return ended(header, machineTerminalReason) ? Optional.of(PlanActRefusal.EPIC_ENDED) : Optional.empty();
    }

    /**
     * @param header                the epic's ledger header
     * @param machineTerminalReason the terminal reason the machine scope records, or {@code null} while it lives
     * @param projectReleased       whether the project is released now, handed in by the caller
     * @param act                   the act
     * @return whether the epic offers the act
     */
    public static boolean offers(EpicHeader header, @Nullable String machineTerminalReason, boolean projectReleased,
            EpicAct act) {
        return refusal(header, machineTerminalReason, projectReleased, act).isEmpty();
    }
}
