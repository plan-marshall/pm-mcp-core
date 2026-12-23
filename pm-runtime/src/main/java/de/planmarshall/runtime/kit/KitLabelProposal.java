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

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.kit.ItemLabels;

/**
 * What the labeller proposes for an item (PM-SKILL-6). Nothing of it is binding: the operator confirms or edits it, and
 * only the confirmation is recorded.
 *
 * @param labels         the labels per axis
 * @param provides       the job the item does, or {@code null}
 * @param refines        the job of the general item it refines, or {@code null}
 * @param contradictions every statement of the item that contradicts the item it refines
 * @param reference      whether the item is reference material
 * @param technology     a technology the vocabulary lacks, with its detection rule, or {@code null}
 * @param overlaps       the registered items whose {@code provides} or description the item overlaps
 * @since 0.1
 */
@Builder(toBuilder = true)
public record KitLabelProposal(ItemLabels labels, @Nullable String provides, @Nullable String refines,
List<String> contradictions, boolean reference, @Nullable OperatorTechnology technology, Set<String> overlaps) {

    /**
     * @throws NullPointerException if the labels, the contradictions or the overlaps are {@code null}
     */
    public KitLabelProposal {
        Objects.requireNonNull(labels, "labels");
        contradictions = List.copyOf(Objects.requireNonNull(contradictions, "contradictions"));
        overlaps = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(overlaps, "overlaps")));
    }

    /** @return the proposed technology; empty where the vocabulary lacks none */
    public Optional<OperatorTechnology> technologyValue() {
        return Optional.ofNullable(technology);
    }
}
