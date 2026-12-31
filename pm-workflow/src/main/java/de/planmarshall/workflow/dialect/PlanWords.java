/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.cuioss.workflow.model.Form;
import de.cuioss.workflow.spi.Keywords;
import de.cuioss.workflow.spi.Options;
import de.cuioss.workflow.spi.Scope;
import de.cuioss.workflow.spi.Words;
import de.planmarshall.core.config.LimitProperties;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.LinkForm;
import de.planmarshall.workflow.ast.LinkRelation;
import de.planmarshall.workflow.ast.ReservedKeywords;
import de.planmarshall.workflow.ast.UnitType;
import de.planmarshall.workflow.ast.WorkflowScope;
import de.planmarshall.workflow.dsl.UnitLimits;

/**
 * The closed vocabularies and the options of the plan dialect (PM-IMPL-5): what the shared core is told about the
 * words of the workflow language of the product, read from the enums and the limits of the product. The chain limit
 * alone is written here a second time, because the engine keeps its own to its package.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanWords {

    /** The class of the outcome of a call an actor left through {@code step_out}; the core names it the same. */
    public static final String STEPPED_OUT = Options.STEPPED_OUT;

    /** The greatest depth of the call stack. */
    public static final int CALL_DEPTH = WorkflowStatus.MAX_CALL_DEPTH;

    /** The greatest number of states a step passes without resting, the chain limit of the engine of the product. */
    public static final int CHAIN_LIMIT = 1_000;

    /**
     * The reserved keywords of the product that the dialect leaves out of the reserved list it hands the core:
     * {@code consult} is also a link relation of the product, so the core reads it from the relations list. The
     * projection refuses it wherever the product refuses it.
     */
    public static final Set<String> RESERVED_OUTSIDE_LINK_IDS = Set.of("consult");

    private static final String[] FRONTMATTER_KEYS = {"name", "description", "icon", "entry", "entry_description",
            "exit_description", "reads_config", "reads_fact", "input_default", "input_fallback", "input_description",
            "slot", "slot_type", "slot_description", "modification_date", "version", "author", "signature"};

    /**
     * Builds the words of the dialect.
     * <ul>
     * <li><b>Scopes</b>: every {@link WorkflowScope}. A unit of any scope may have a terminal state and need not: a
     * landing variant is a sub-workflow without one. A sub-workflow is called; a unit of another scope never is.</li>
     * <li><b>Unit types</b>: every {@link UnitType}.</li>
     * <li><b>Relations</b>: every {@link LinkRelation}, each with its default form.</li>
     * <li><b>Outcome class</b>: {@code stepped_out} beside the classes of the core.</li>
     * <li><b>Frontmatter keys</b>: the keys of the unit frontmatter the core does not read itself.</li>
     * <li><b>Types</b>: the slot-bound input types {@code commit_message}, {@code path} and {@code list<path>}, and
     * the parameter types {@code secret} and {@code schema}.</li>
     * <li><b>Placeholder</b>: {@code entity}, as in the link id {@code id:<entity>}.</li>
     * <li><b>Reserved words</b>: the reserved keywords of the product that are no keyword of the text format.</li>
     * </ul>
     *
     * @return the words
     */
    public static Words words() {
        var words = Words.builder();
        for (var scope : WorkflowScope.values()) {
            words.scope(word(scope), Scope.Terminal.OPTIONAL, scope == WorkflowScope.SUBWORKFLOW);
        }
        words.unitTypes(Arrays.stream(UnitType.values()).map(PlanWords::word).toArray(String[]::new));
        for (var relation : LinkRelation.values()) {
            words.relations(word(relation));
            words.form(word(relation), relation.defaultForm() == LinkForm.SUBMIT ? Form.SUBMIT : Form.NOOP);
        }
        return words.outcomeClasses(STEPPED_OUT)
                .frontmatterKeys(FRONTMATTER_KEYS)
                .inputTypes("commit_message", "path", "list<path>")
                .parameterTypes("secret", "schema")
                .placeholders("entity")
                .reserved(ReservedKeywords.ALL.stream()
                        .filter(word -> !Keywords.ALL.contains(word) && !RESERVED_OUTSIDE_LINK_IDS.contains(word))
                        .sorted().toArray(String[]::new))
                .build();
    }

    /**
     * Builds the options of the dialect: a call depth of {@value #CALL_DEPTH}, a chain limit of
     * {@value #CHAIN_LIMIT}, the size bounds of {@link UnitLimits}, and an actor may leave a called unit through
     * {@code step_out}.
     *
     * @return the options
     */
    public static Options options() {
        var sizes = new Options.SizeBounds(LimitProperties.readInt(UnitLimits.RESOURCE, UnitLimits.MAX_UNIT_FILE_BYTES),
                LimitProperties.readInt(UnitLimits.RESOURCE, UnitLimits.MAX_FRONTMATTER_LINES),
                LimitProperties.readInt(UnitLimits.RESOURCE, UnitLimits.MAX_ECHO_LENGTH));
        return new Options(CALL_DEPTH, CHAIN_LIMIT, sizes, true);
    }

    private static String word(Enum<?> constant) {
        return constant.name().toLowerCase(Locale.ROOT);
    }
}
