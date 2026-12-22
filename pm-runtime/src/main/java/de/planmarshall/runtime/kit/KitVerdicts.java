/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * What the intake found (PM-SKILL-6): the verdict of level 1, and the screener's with the operator's acceptance of a
 * suspicious item, which marks the item {@code untrusted} for as long as it is registered.
 *
 * @param levelOne       the verdict of the ingestion check
 * @param screener       {@link IntakeVerdict#CLEAN} or {@link IntakeVerdict#SUSPICIOUS}, or {@code null} where the item
 *                       was never screened
 * @param acceptedReason why the operator accepted a suspicious item, or {@code null} where nobody did
 * @since 0.1
 */
public record KitVerdicts(LevelOne levelOne, @Nullable String screener, @Nullable String acceptedReason) {

    /** The verdict of level 1. */
    public enum LevelOne {

        /** Every rule held. */
        PASSED("passed"),

        /** At least one rule refused the item. */
        REFUSED("refused");

        private final String wire;

        LevelOne(String wire) {
            this.wire = wire;
        }

        /** @return the verdict's wire name */
        public String wire() {
            return wire;
        }

        /**
         * @param wire a wire name
         * @return the verdict of that name; empty if there is none
         */
        public static Optional<LevelOne> ofWire(String wire) {
            return Arrays.stream(values()).filter(verdict -> verdict.wire.equals(wire)).findFirst();
        }
    }

    /**
     * @throws NullPointerException if the verdict of level 1 is {@code null}
     * @throws KitRefusal           if the screener's verdict is outside its closed list, or an acceptance has no
     *                              suspicious verdict or no reason
     */
    public KitVerdicts {
        Objects.requireNonNull(levelOne, "levelOne");
        if (screener != null && !IntakeVerdict.CLEAN.equals(screener) && !IntakeVerdict.SUSPICIOUS.equals(screener)) {
            throw KitRefusal.item("not a screener's verdict: " + screener);
        }
        if (acceptedReason != null && (acceptedReason.isBlank() || !IntakeVerdict.SUSPICIOUS.equals(screener))) {
            throw KitRefusal.item("only a suspicious item is accepted as untrusted, and with a reason");
        }
    }

    /** @return the verdicts of an item that passed level 1 and the screener */
    public static KitVerdicts clean() {
        return new KitVerdicts(LevelOne.PASSED, IntakeVerdict.CLEAN, null);
    }

    /**
     * @param reason why the operator accepts the item although the screener flagged it
     * @return the verdicts of a suspicious item the operator accepted
     * @throws KitRefusal if the reason is blank
     */
    public static KitVerdicts acceptedAsUntrusted(String reason) {
        return new KitVerdicts(LevelOne.PASSED, IntakeVerdict.SUSPICIOUS, Objects.requireNonNull(reason, "reason"));
    }

    /** @return whether the operator accepted the item although it is suspicious */
    public boolean untrusted() {
        return acceptedReason != null;
    }

    /** @return whether the item may be used: level 1 passed, and the screener found it clean or it was accepted */
    public boolean passed() {
        return levelOne == LevelOne.PASSED && (IntakeVerdict.CLEAN.equals(screener) || untrusted());
    }
}
