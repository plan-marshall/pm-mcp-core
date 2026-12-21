/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

/**
 * The refusal of a kit vocabulary build: a label claimed on two axes, a technology declared in two ecosystems, a second
 * differing definition of one technology name, a parent outside the technology's ecosystem or a parent cycle, a
 * technology without a detection rule, an alias that is a second label or names an unknown target, an operator
 * technology naming an unknown label, or an operator technology shadowing a compiled one.
 *
 * @since 0.1
 */
public final class KitVocabularyRefusal extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /** The closed reason of a vocabulary refusal. */
    public enum Reason {

        LABEL_ON_TWO_AXES("label_on_two_axes"),
        TECHNOLOGY_ECOSYSTEM_CONFLICT("technology_of_two_ecosystems"),
        PARENT_OUTSIDE_ECOSYSTEM("parent_outside_ecosystem"),
        TECHNOLOGY_WITHOUT_DETECTION_RULE("technology_without_detection_rule"),
        ALIAS_IS_A_LABEL("alias_is_a_label"),
        OPERATOR_TECHNOLOGY_SHADOWS_COMPILED("operator_technology_shadows_compiled"),
        UNKNOWN_LABEL("unknown_label"),
        ALIAS_TARGET_UNKNOWN("alias_target_unknown"),
        PARENT_CYCLE("parent_cycle"),
        DUPLICATE_TECHNOLOGY_DEFINITION("duplicate_technology_definition");

        private final String wire;

        Reason(String wire) {
            this.wire = wire;
        }

        /** @return the reason's wire name */
        public String wire() {
            return wire;
        }
    }

    private final Reason reason;

    private KitVocabularyRefusal(Reason reason, String detail) {
        super(reason.wire() + ": " + detail);
        this.reason = reason;
    }

    /**
     * @param reason the closed reason
     * @param detail what the vocabulary refuses
     * @return the refusal
     */
    public static KitVocabularyRefusal of(Reason reason, String detail) {
        return new KitVocabularyRefusal(reason, detail);
    }

    /** @return the closed reason */
    public Reason reason() {
        return reason;
    }
}
