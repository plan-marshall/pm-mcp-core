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
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.kit.ItemLabels;

/**
 * The operator's confirmation of an intake (PM-SKILL-6): the labels and {@code provides} as edited, a proposed technology
 * accepted or not, an overlap with a shipped item resolved, and the revisions the operator saw. The labels and
 * {@code provides} are the operator's record, never the item's content.
 *
 * @param labels             the labels per axis
 * @param provides           the job the item does, or {@code null}
 * @param refines            the job the item refines, or {@code null}
 * @param reference          whether the item is looked up instead of followed
 * @param technology         the proposed technology the operator accepts into the vocabulary, or {@code null}
 * @param replaces           the shipped item of the same {@code provides} this item takes the place of, or {@code null}
 * @param registryRevision   the revision of the registry the operator saw
 * @param vocabularyRevision the revision of the vocabulary the operator saw
 * @since 0.1
 */
@Builder(toBuilder = true)
public record KitConfirmation(ItemLabels labels, @Nullable String provides, @Nullable String refines,
boolean reference, @Nullable OperatorTechnology technology, @Nullable String replaces, long registryRevision,
long vocabularyRevision) {

    /**
     * @throws NullPointerException if the labels are {@code null}
     */
    public KitConfirmation {
        Objects.requireNonNull(labels, "labels");
    }

    /** @return the accepted technology; empty where none is accepted */
    public Optional<OperatorTechnology> technologyValue() {
        return Optional.ofNullable(technology);
    }

    /** @return the shipped item this one replaces; empty where it replaces none */
    public Optional<String> replacesValue() {
        return Optional.ofNullable(replaces);
    }
}
