/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionRecord.ChatReference;

/**
 * One answer of either client, sent through the one scope-qualified answer endpoint (Model Work Specification, Answers
 * &amp; Amendments; Store Schemas Specification, Answers from the Terminal Client).
 * <p>
 * The request names the decision by the {@code question_id} of its first question and the revision it answers, and gives
 * an answer per part it answers. The channel is no field a client sends: the runtime records it from the transport of
 * the request ({@code cli} on the runtime's socket, {@code web} on a paired device's listener with its
 * {@code deviceId}). The request names the decision-log record the answer names, which the caller appends in the same
 * transaction of the decision's scope.
 *
 * @param scopeId     the scope of the decision; {@code null} or empty for the workspace
 * @param questionId  the question id of the decision's first question
 * @param revision    the revision the answer answers
 * @param parts       the answer per question id of the decision's parts
 * @param channel     the channel the runtime recorded from the transport
 * @param deviceId    the paired device of a web answer, {@code dev-} and 12 hex digits; {@code null} otherwise
 * @param decisionId the decision-log record the answered line names, {@code D-} and 4 to 7 digits
 * @param afterChat   whether the answer followed a chat in the decision
 * @param chat        the chat and the turn the answer followed; {@code null} when it followed none
 * @param noneFitsOffered whether _none fits_ is offered by the decision: a part may be answered _none fits_ where it
 *                    is, and the runtime raises it from the decision's declaration, never a client
 * @since 0.1
 */
@Builder
public record AnswerRequest(@Nullable String scopeId, String questionId, int revision,
Map<String, PartAnswer> parts, QuestionChannel channel, @Nullable String deviceId, String decisionId,
boolean afterChat, @Nullable ChatReference chat, boolean noneFitsOffered) {

    private static final Pattern QUESTION_ID = Pattern.compile("Q-\\d{3,6}");
    private static final Pattern DECISION_ID = Pattern.compile("D-\\d{4,7}");
    private static final Pattern DEVICE_ID = Pattern.compile("dev-[0-9a-f]{12}");

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if an id breaks its form, the revision counts below 1, or the channel and the
     *                                  device disagree
     */
    public AnswerRequest {
        Objects.requireNonNull(questionId, "questionId");
        Objects.requireNonNull(parts, "parts");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(decisionId, "decisionId");
        parts = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(parts));
        if (!QUESTION_ID.matcher(questionId).matches()) {
            throw new IllegalArgumentException("Not a question id (Q- and 3 to 6 digits): " + questionId);
        }
        if (revision < 1) {
            throw new IllegalArgumentException("A revision counts from 1: " + revision);
        }
        if (!DECISION_ID.matcher(decisionId).matches()) {
            throw new IllegalArgumentException("Not a decision id (D- and 4 to 7 digits): " + decisionId);
        }
        if ((channel == QuestionChannel.WEB) != (deviceId != null)) {
            throw new IllegalArgumentException("A web answer names its device, and no other channel does");
        }
        if (deviceId != null && !DEVICE_ID.matcher(deviceId).matches()) {
            throw new IllegalArgumentException("Not a device id (dev- and 12 hex digits): " + deviceId);
        }
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("An answer answers at least one part");
        }
        if (!afterChat && chat != null) {
            throw new IllegalArgumentException("A chat belongs to an answer that followed one");
        }
    }

    /** @return the question ids the request answers */
    public List<String> answeredParts() {
        return parts.keySet().stream().toList();
    }
}
