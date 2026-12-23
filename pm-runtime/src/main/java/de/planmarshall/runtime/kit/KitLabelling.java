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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.core.kit.KitAxis;
import de.planmarshall.core.kit.KitItem;
import de.planmarshall.core.kit.KitTechnology;
import de.planmarshall.core.kit.KitVocabulary;
import de.planmarshall.core.kit.ProvidesConflict;
import de.planmarshall.runtime.kit.KitIntakeStep.ConfirmationRefusal;

/**
 * The checks of an item's labels against the vocabulary and the registry (PM-SKILL-6), for the labeller's proposal and
 * for the operator's confirmation alike: a label is a name of its axis, the ecosystem is one the machine has, a
 * technology belongs to the item's ecosystem, and one job is done by one item.
 *
 * @since 0.1
 */
@UtilityClass
class KitLabelling {

    /** The confirmation places the item in an ecosystem the machine lacks. */
    static final String ECOSYSTEM_NOT_ON_MACHINE = "ecosystem_not_on_machine";

    /** The confirmation names a label the vocabulary does not have on that axis. */
    static final String LABEL_UNKNOWN = "label_unknown";

    /** Another available item does the job the item provides. */
    static final String PROVIDES_CONFLICT = ProvidesConflict.CONFLICT_REASON;

    /**
     * What the labels are checked against.
     *
     * @param vocabulary the merged vocabulary
     * @param schema     the labels the machine's ecosystems allow
     * @param registry   the registry
     */
    record Ground(KitVocabulary vocabulary, KitLabelSchema schema, KitRegistry registry) {

        static Ground of(KitVocabulary vocabulary, Set<String> machineEcosystems, KitRegistry registry) {
            return new Ground(vocabulary, KitLabelSchema.of(vocabulary, machineEcosystems), registry);
        }
    }

    /**
     * @param proposal the labeller's proposal
     * @param ground   the vocabulary and the registry
     * @return why the proposal is not shown; empty for a valid one
     */
    static List<String> problems(KitLabelProposal proposal, Ground ground) {
        var problems = new ArrayList<String>();
        var technology = proposal.technology();
        labels(proposal.labels(), ground, technology).ifPresent(refusal -> problems.add(refusal.detail()));
        if (isNoJob(proposal.provides())) {
            problems.add("'provides' is not '<kind>:<subject>'");
        }
        if (isNoJob(proposal.refines()) || proposal.refines() != null && ground.registry().available().stream()
                .noneMatch(item -> proposal.refines().equals(item.provides()))) {
            problems.add("'refines' names no job of an available item");
        }
        if (technology != null && (ground.vocabulary().isLabel(technology.name())
                || !ground.schema().ecosystems().contains(technology.ecosystem()))) {
            problems.add("the proposed technology is a label already or of an ecosystem the machine lacks");
        }
        var known = ground.registry().available().stream().map(KitItem::id).collect(Collectors.toSet());
        if (!known.containsAll(proposal.overlaps())) {
            problems.add("an overlap names no available item");
        }
        return problems;
    }

    /**
     * @param labels     the labels of the item
     * @param ground     the vocabulary and the registry
     * @param technology a technology the vocabulary lacks and the labels may name, or {@code null}
     * @return why the labels are refused; empty if every label stands
     */
    static Optional<ConfirmationRefusal> labels(ItemLabels labels, Ground ground,
            @Nullable OperatorTechnology technology) {
        var schema = ground.schema();
        var vocabulary = ground.vocabulary();
        var ecosystem = labels.ecosystem();
        if (ecosystem != null && !schema.ecosystems().contains(ecosystem)) {
            return Optional.of(vocabulary.isLabelOnAxis(ecosystem, KitAxis.ECOSYSTEM)
                    ? refusal(ECOSYSTEM_NOT_ON_MACHINE, "the machine has no ecosystem '%s'".formatted(ecosystem))
                    : unknown(KitAxis.ECOSYSTEM, ecosystem));
        }
        for (var name : labels.technologies()) {
            var proposed = technology != null && technology.name().equals(name);
            var owner = proposed ? technology.ecosystem()
                    : vocabulary.technology(name).map(KitTechnology::ecosystem).orElse(null);
            if (owner == null) {
                return Optional.of(unknown(KitAxis.TECHNOLOGY, name));
            }
            if (!proposed && !schema.technologies().contains(name)) {
                return Optional.of(refusal(ECOSYSTEM_NOT_ON_MACHINE,
                        "the machine has no ecosystem '%s' of the technology '%s'".formatted(owner, name)));
            }
            if (!owner.equals(ecosystem)) {
                return Optional.of(refusal(LABEL_UNKNOWN,
                        "the technology '%s' is none of the item's ecosystem".formatted(name)));
            }
        }
        return outside(labels.concerns(), schema.concerns(), KitAxis.CONCERN)
                .or(() -> outside(labels.activities(), schema.activities(), KitAxis.ACTIVITY));
    }

    /**
     * @param item     the item as it would be recorded
     * @param replaces the shipped item it takes the place of, or {@code null}
     * @param registry the registry
     * @return the conflict with another available item that does the same job; empty if the item alone does it
     */
    static Optional<ConfirmationRefusal> providesConflict(KitItem item, @Nullable String replaces,
            KitRegistry registry) {
        var provides = item.provides();
        if (provides == null) {
            return Optional.empty();
        }
        return registry.available().stream()
                .filter(other -> !other.id().equals(item.id()) && !other.id().equals(replaces))
                .filter(other -> provides.equals(other.provides()))
                .findFirst()
                .map(holder -> refusal(PROVIDES_CONFLICT,
                        new ProvidesConflict(provides, holder.id(), item.id()).message()));
    }

    static ConfirmationRefusal refusal(String reason, String detail) {
        return new ConfirmationRefusal(reason, detail);
    }

    private static Optional<ConfirmationRefusal> outside(Set<String> names, Set<String> allowed, KitAxis axis) {
        return names.stream().filter(name -> !allowed.contains(name)).findFirst().map(name -> unknown(axis, name));
    }

    private static ConfirmationRefusal unknown(KitAxis axis, String name) {
        return refusal(LABEL_UNKNOWN, "'%s' is no %s of the vocabulary".formatted(name, axis.wire()));
    }

    private static boolean isNoJob(@Nullable String job) {
        return job != null && !KitGrammar.PROVIDES.matcher(job).matches();
    }
}
