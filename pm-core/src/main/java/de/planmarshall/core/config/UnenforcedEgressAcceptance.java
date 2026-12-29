/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.io.UncheckedIOException;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import de.planmarshall.core.store.StoreRefusal;

/**
 * Whether the operator accepted unenforced egress for the machine (Job Runtime § Worker Egress and § Build Egress): the
 * consent {@link ConsentKind#ACCEPT_UNENFORCED_EGRESS}, read from {@link ConsentStore} every time it is asked.
 * <p>
 * The acceptance is no value of a start of the runtime. On a machine without enforced egress the assembly has each
 * start of a worker ask {@link #getAsBoolean()} through the refusal of the self-check's result, whose egress need no
 * eligibility gate asks for a shipped harness profile, and each start of a {@code build} or {@code project_script}
 * job through the refusal of its own; the gate asks it for a harness profile of the operator whose verification
 * recorded unenforced egress. A withdrawal in the machine settings stops the next worker and the next job, and nothing
 * recorded changes. A store that cannot be read counts as not accepted: the worker or the job is refused
 * {@code egress_unenforced}, the closed side.
 * <p>
 * {@link #current()} is the value the runtime status shows for as long as the acceptance holds.
 *
 * @since 0.1
 */
public final class UnenforcedEgressAcceptance implements BooleanSupplier {

    private final ConsentStore store;

    /**
     * @param store the machine's consent store
     */
    public UnenforcedEgressAcceptance(ConsentStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    /**
     * @return whether the acceptance holds now; {@code false} also while the store cannot be read
     */
    @Override
    public boolean getAsBoolean() {
        return current().isPresent();
    }

    /**
     * @return the stored consent while the acceptance holds, with the instant, the channel and the device it was given
     *         through; empty when the operator has not accepted, has withdrawn the consent, or the store cannot be read
     */
    public Optional<Consent> current() {
        try {
            return store.read().consents().stream()
                    .filter(consent -> consent.kind() == ConsentKind.ACCEPT_UNENFORCED_EGRESS).findFirst();
        } catch (StoreRefusal | UncheckedIOException _) {
            return Optional.empty();
        }
    }
}
