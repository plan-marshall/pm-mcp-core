/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.entry;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.api.entry.ListenerKind;
import de.planmarshall.api.resource.ApiErrorCode;

/**
 * The admission of the loopback-only acts of the documents intake (State Catalogue § Documents as a Source): the
 * listing of files, a move, and documents outside the checkout are accepted from the terminal client and from a
 * browser on the loopback listener, never from a device on the network. Every other act of the intake, the pick of
 * documents inside the checkout and their copy, is accepted from all three.
 * <p>
 * The decision is taken over the listener a request arrived on, never over what the request names: a request on the
 * LAN listener is refused also when it names a loopback address, because the origin is the listener's identity the
 * assembly hands in and no address is read here. A web request whose listener is not known is a request of the
 * network: the admission fails closed.
 *
 * @since 0.1
 */
@UtilityClass
public class LoopbackOnly {

    /** The refusal of a loopback-only act that arrived from a device on the network, {@code loopback_only}. */
    public static final String REFUSAL = ApiErrorCode.LOOPBACK_ONLY.wire();

    /**
     * Where a request came from.
     *
     * @since 0.1
     */
    public enum Origin {
        /** The terminal client, over the local API of this machine. */
        TERMINAL_CLIENT,
        /** A browser on the loopback listener. */
        LOOPBACK_LISTENER,
        /** A device on the network, on the LAN listener. */
        NETWORK_DEVICE;

        /**
         * @param listener the web listener the request arrived on; {@code null} where the assembly could not tell
         * @return the origin of a web request: the loopback listener for that listener alone, a device on the
         *         network for the LAN listener and for a listener that is not known
         */
        public static Origin ofWeb(@Nullable ListenerKind listener) {
            return listener == ListenerKind.LOOPBACK ? LOOPBACK_LISTENER : NETWORK_DEVICE;
        }

        /** @return whether the origin is this machine: the terminal client or the loopback listener */
        public boolean onThisMachine() {
            return this != NETWORK_DEVICE;
        }
    }

    /**
     * An act of the documents intake.
     *
     * @since 0.1
     */
    public enum Act {
        /** The listing of the files of the checkout or of the home directory. */
        FILE_LISTING(true),
        /** A move of documents: the only deletion of the operator's files the runtime makes. */
        DOCUMENTS_MOVE(true),
        /** The choice of documents outside the checkout. */
        DOCUMENTS_OUTSIDE_CHECKOUT(true),
        /** The choice of documents inside the checkout. */
        DOCUMENTS_IN_CHECKOUT(false),
        /** A copy of documents. */
        DOCUMENTS_COPY(false);

        private final boolean loopbackOnly;

        Act(boolean loopbackOnly) {
            this.loopbackOnly = loopbackOnly;
        }

        /** @return whether the act is accepted from this machine alone */
        public boolean loopbackOnly() {
            return loopbackOnly;
        }
    }

    /**
     * @param act    an act of the documents intake
     * @param origin where the request came from
     * @return whether the act is admitted from that origin
     */
    public static boolean admits(Act act, Origin origin) {
        Objects.requireNonNull(act, "act");
        Objects.requireNonNull(origin, "origin");
        return !act.loopbackOnly() || origin.onThisMachine();
    }

    /**
     * @param acts   the acts one request performs
     * @param origin where the request came from
     * @return the first act of the request the origin is refused, in the order of {@link Act}; empty if every act is
     *         admitted
     */
    public static Optional<Act> refused(Set<Act> acts, Origin origin) {
        Objects.requireNonNull(acts, "acts");
        Objects.requireNonNull(origin, "origin");
        return acts.stream().sorted().filter(act -> !admits(act, origin)).findFirst();
    }
}
