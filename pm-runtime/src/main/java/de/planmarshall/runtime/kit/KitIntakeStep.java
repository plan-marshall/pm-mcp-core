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

import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Where an intake stands after an act (PM-SKILL-6): at one of its three outcomes, {@link Recorded}, {@link Refused} or
 * {@link Rejected}, or at one of the operator's two waits, {@link Suspicious} or {@link Proposed}. Only
 * {@link Recorded} wrote anything; a refused and a rejected intake leave the registry, the machine skill directory and
 * the credential store as they were and delete the intake area.
 *
 * @since 0.1
 */
public sealed interface KitIntakeStep {

    /**
     * The outcome {@code refused}: a failed fetch or connection, or a refusal of level 1. Nothing was written.
     *
     * @param reason the closed reason, {@code source_unreachable} for a failed fetch or connection
     * @param detail what was refused, never an address or a credential
     * @param report the findings of level 1 with the files, the rules and the refused lines; empty for another reason
     * @since 0.1
     */
    record Refused(String reason, String detail, KitLevelOneReport report) implements KitIntakeStep {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
            Objects.requireNonNull(report, "report");
        }
    }

    /**
     * The outcome {@code rejected}: the operator rejected the item at the screening or at the confirmation. Nothing was
     * written.
     *
     * @param intakeId the rejected intake
     * @since 0.1
     */
    record Rejected(String intakeId) implements KitIntakeStep {

        /** @throws NullPointerException if the id is {@code null} */
        public Rejected {
            Objects.requireNonNull(intakeId, "intakeId");
        }
    }

    /**
     * The outcome {@code recorded}: the confirmation wrote the item with the status {@code active}.
     *
     * @param item     the recorded item
     * @param registry the registry as it was written
     * @since 0.1
     */
    record Recorded(KitItemRecord item, KitRegistry registry) implements KitIntakeStep {

        /** @throws NullPointerException if a component is {@code null} */
        public Recorded {
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(registry, "registry");
        }
    }

    /**
     * The operator's wait on a suspicious item, with the screener's spans and the server's: reject it, or accept it as
     * untrusted with a reason.
     *
     * @param intake the intake
     * @since 0.1
     */
    record Suspicious(KitIntakeCase intake) implements KitIntakeStep {

        /** @throws NullPointerException if the intake is {@code null} */
        public Suspicious {
            Objects.requireNonNull(intake, "intake");
        }
    }

    /**
     * The operator's wait on the confirmation, with the labeller's proposal beside the author's own labels and, for an
     * update, the diff: confirm with the labels as edited, or reject.
     *
     * @param intake  the intake
     * @param refusal why the last confirmation was refused, so that the operator can correct it; {@code null} before
     *                the first one
     * @since 0.1
     */
    record Proposed(KitIntakeCase intake, @Nullable ConfirmationRefusal refusal) implements KitIntakeStep {

        /** @throws NullPointerException if the intake is {@code null} */
        public Proposed {
            Objects.requireNonNull(intake, "intake");
        }

        /** @return why the last confirmation was refused; empty before the first one */
        public Optional<ConfirmationRefusal> refusalValue() {
            return Optional.ofNullable(refusal);
        }
    }

    /**
     * A confirmation that was refused. Nothing of the item was written, and the wait stays open.
     *
     * @param reason the closed reason, such as {@code ecosystem_not_on_machine}, {@code name_taken} or
     *               {@code provides_conflict}
     * @param detail what was refused
     * @since 0.1
     */
    record ConfirmationRefusal(String reason, String detail) {

        /** @throws NullPointerException if a component is {@code null} */
        public ConfirmationRefusal {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
        }
    }
}
