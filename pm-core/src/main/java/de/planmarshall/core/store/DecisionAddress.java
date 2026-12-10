/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The address of a decision (Model Work Specification, The Decision Structure): the {@code question_id} of its first
 * question, qualified by the scope it belongs to as {@code <scope_id>/<question_id>}, for example
 * {@code fix-relay/Q-007}.
 * <p>
 * The decision is no new identifier kind: it is named by the {@code question_id} of its first question, which is the
 * {@code question_set} of every part of the set. The scope id is the plan, the epic, the entry of a start, or
 * {@code workspace} for the workspace scope.
 *
 * @param scopeId    the scope the decision belongs to
 * @param questionId the question id of the decision's first question
 * @since 0.1
 */
public record DecisionAddress(String scopeId, String questionId) {

    private static final Pattern QUESTION_ID = Pattern.compile("Q-\\d{3,6}");
    private static final Pattern SCOPE_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");
    private static final String SEPARATOR = "/";

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the scope id is no scope identifier or the question id is no question id
     */
    public DecisionAddress {
        Objects.requireNonNull(scopeId, "scopeId");
        Objects.requireNonNull(questionId, "questionId");
        if (!SCOPE_ID.matcher(scopeId).matches()) {
            throw new IllegalArgumentException("Not a scope id: " + scopeId);
        }
        if (!QUESTION_ID.matcher(questionId).matches()) {
            throw new IllegalArgumentException("Not a question id (Q- and 3 to 6 digits): " + questionId);
        }
    }

    /** @return the address as its one text form, {@code <scope_id>/<question_id>} */
    @Override
    public String toString() {
        return scopeId + SEPARATOR + questionId;
    }

    /**
     * @param text a text of the form {@code <scope_id>/<question_id>}
     * @return the address
     * @throws IllegalArgumentException if the text is no decision address
     */
    public static DecisionAddress parse(String text) {
        Objects.requireNonNull(text, "text");
        var separator = text.lastIndexOf(SEPARATOR);
        if (separator <= 0 || separator == text.length() - 1) {
            throw new IllegalArgumentException("Not a decision address (<scope_id>/<question_id>): " + text);
        }
        return new DecisionAddress(text.substring(0, separator), text.substring(separator + 1));
    }

    /**
     * @param scopeId     the scope the decision belongs to
     * @param questionSet the {@code question_set} of a part of the decision
     * @return the address of the decision the part belongs to
     * @throws IllegalArgumentException if the set is no question id
     */
    public static DecisionAddress ofPart(String scopeId, String questionSet) {
        return new DecisionAddress(scopeId, questionSet);
    }
}
