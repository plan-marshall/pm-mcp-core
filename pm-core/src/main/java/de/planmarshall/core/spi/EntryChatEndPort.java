/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.Objects;

import de.planmarshall.core.store.EntryId;

/**
 * The engine port through which a chat about a pending entry that is still open is ended before the entry's directory
 * moves or is deleted (State Catalogue § Starting a Plan, Creation; PM-WF-24): a running turn's task is withdrawn, an
 * unaccepted proposal dropped and the transcript written complete.
 * <p>
 * The engine implements the port ({@code pm-workflow}); no class of {@code pm-core} does. The engine's own steps that
 * move or delete an entry, the creation of its scope and its abandonment, call it, and the runtime calls it before the
 * release of a project deletes the project's entries, since the runtime may not depend on the engine. An entry without
 * an open chat is {@link EndResult.Ended} with no chat; a chat that cannot be ended is a {@link EndResult.Refused}
 * value, never an exception, and the caller then leaves the entry where it is.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface EntryChatEndPort {

    /**
     * Ends the chat about the entry where one is open.
     *
     * @param request the entry and the event that is about to move or delete it
     * @return whether the entry holds no open chat any more
     */
    EndResult end(EndRequest request);

    /**
     * The event that moves or deletes a pending entry.
     *
     * @since 0.1
     */
    enum Event {

        /** {@code start.create} or {@code start-epic.create}: the entry's directory moves into the new scope. */
        CREATION,

        /** The operator abandons the entry: its directory is deleted. */
        ABANDONMENT,

        /** The entry's project is released: its directory is deleted with the project's store. */
        RELEASE
    }

    /**
     * What the caller asks: the entry whose chat is ended, and why.
     *
     * @param entryId the pending entry
     * @param event   the event that is about to move or delete the entry
     * @since 0.1
     */
    record EndRequest(EntryId entryId, Event event) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public EndRequest {
            Objects.requireNonNull(entryId, "entryId");
            Objects.requireNonNull(event, "event");
        }
    }

    /**
     * Whether the entry's chat is ended.
     *
     * @since 0.1
     */
    sealed interface EndResult permits EndResult.Ended, EndResult.Refused {

        /**
         * No chat about the entry is open any more.
         *
         * @param chats the number of chats this call ended; 0 where none was open
         * @since 0.1
         */
        record Ended(int chats) implements EndResult {

            /**
             * @throws IllegalArgumentException if the number is negative
             */
            public Ended {
                if (chats < 0) {
                    throw new IllegalArgumentException("The number of ended chats is not negative");
                }
            }
        }

        /**
         * A chat is still open, so the entry is neither moved nor deleted.
         *
         * @param reason why the chat could not be ended
         * @since 0.1
         */
        record Refused(String reason) implements EndResult {

            /**
             * @throws NullPointerException     if the reason is {@code null}
             * @throws IllegalArgumentException if the reason is blank
             */
            public Refused {
                Objects.requireNonNull(reason, "reason");
                if (reason.isBlank()) {
                    throw new IllegalArgumentException("The reason of a refused end is not blank");
                }
            }
        }
    }
}
