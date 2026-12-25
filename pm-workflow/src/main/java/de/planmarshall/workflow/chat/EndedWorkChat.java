/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The chat about ended work (state-catalogue.adoc § Chatting with the Planning Role, Apply paths, <i>Ended work</i>;
 * PM-WF-24): read-only over the archived record, which it reads by its URI and never changes.
 * <p>
 * Its one proposal is a follow-up plan ({@link #PROPOSALS}): a description drafted in the chat that, once read back
 * and accepted, opens the start of a new plan in the project with that description stored. The description names the
 * ended plan, or for an ended epic the epic and the plan of it the chat was about where there was one;
 * {@link #proposal} appends that line to the draft before the read-back, so the operator accepts the text that is
 * stored, and {@link #refusal} refuses a description that does not name its subject. No lesson is offered: a lesson is
 * no proposal of this chat. The chat goes on after the follow-up is applied; the transcript lies in the chat directory
 * beside the archive entry, which is no member of the archived record.
 *
 * @since 0.1
 */
@UtilityClass
public class EndedWorkChat {

    private static final String SUBJECT = "subject";

    /** The one proposal of a chat about ended work: a follow-up plan. */
    public static final String FOLLOW_UP = "follow_up";

    /** The closed set of proposals a chat about ended work makes; a lesson is not among them. */
    public static final Set<String> PROPOSALS = Set.of(FOLLOW_UP);

    /** The finding of a follow-up whose subject is no ended plan and no ended epic. */
    public static final String NOT_ENDED_WORK = "not_ended_work";

    /** The finding of a follow-up whose description does not name the ended work it follows. */
    public static final String SUBJECT_NOT_NAMED = "subject_not_named";

    /** The finding of a follow-up whose description is blank or too long. */
    public static final String INVALID_DESCRIPTION = "invalid_description";

    /**
     * @param subject a chat subject
     * @return whether the subject is ended work: an ended plan or an ended epic
     */
    public static boolean isEndedWork(ChatSubject subject) {
        Objects.requireNonNull(subject, SUBJECT);
        return subject instanceof ChatSubject.EndedPlan || subject instanceof ChatSubject.EndedEpic;
    }

    /**
     * The line that names the ended work in a follow-up's description.
     *
     * @param subject    the ended plan or the ended epic the chat is about
     * @param planOfEpic the plan of an ended epic the chat was about; {@code null} where there was none, and for an
     *                   ended plan
     * @return the naming line
     * @throws IllegalArgumentException if the subject is no ended work, or a plan is named for an ended plan
     */
    public static String naming(ChatSubject subject, @Nullable String planOfEpic) {
        Objects.requireNonNull(subject, SUBJECT);
        return switch (subject) {
            case ChatSubject.EndedPlan(String planId) when planOfEpic == null ->
                "Follow-up of the ended plan %s.".formatted(planId);
            case ChatSubject.EndedEpic(String epicId) when planOfEpic == null ->
                "Follow-up of the ended epic %s.".formatted(epicId);
            case ChatSubject.EndedEpic(String epicId) ->
                "Follow-up of the ended epic %s, plan %s.".formatted(epicId, planOfEpic);
            default -> throw new IllegalArgumentException("A follow-up names an ended plan or an ended epic: "
                    + subject.kind().wireName());
        };
    }

    /**
     * Makes the description the chat proposes from its draft: the draft and the line that names the ended work. The
     * result is what the read-back shows and what is stored once the operator accepted it.
     *
     * @param subject    the ended plan or the ended epic the chat is about
     * @param planOfEpic the plan of an ended epic the chat was about; {@code null} where there was none
     * @param draft      the description drafted in the chat
     * @return the proposed description
     * @throws IllegalArgumentException if the subject is no ended work or the draft is blank
     */
    public static String proposal(ChatSubject subject, @Nullable String planOfEpic, String draft) {
        Objects.requireNonNull(draft, "draft");
        if (draft.isBlank()) {
            throw new IllegalArgumentException("The draft of a follow-up is not blank");
        }
        return draft.strip() + "\n\n" + naming(subject, planOfEpic);
    }

    /**
     * Checks an accepted follow-up before its start is opened.
     *
     * @param subject     the chat's subject
     * @param description the accepted description
     * @return the finding of the refusal; empty where the follow-up may be applied
     */
    public static Optional<String> refusal(ChatSubject subject, String description) {
        Objects.requireNonNull(subject, SUBJECT);
        Objects.requireNonNull(description, "description");
        if (!isEndedWork(subject)) {
            return Optional.of(NOT_ENDED_WORK);
        }
        if (description.isBlank()
                || description.codePointCount(0, description.length()) > StartChat.DESCRIPTION_MAX_LENGTH) {
            return Optional.of(INVALID_DESCRIPTION);
        }
        return names(subject, description) ? Optional.empty() : Optional.of(SUBJECT_NOT_NAMED);
    }

    /**
     * Whether a description names the ended work: one of its lines is the naming line of {@link #naming}, for an
     * ended epic with or without a plan of it. The id inside another word, or anywhere else in the text, names nothing.
     */
    private static boolean names(ChatSubject subject, String description) {
        var line = naming(subject, null);
        var stem = line.substring(0, line.length() - 1);
        var withPlan = subject instanceof ChatSubject.EndedEpic ? stem + ", plan " : null;
        return description.lines().map(String::strip).anyMatch(candidate -> candidate.equals(line)
                || withPlan != null && candidate.startsWith(withPlan) && candidate.endsWith(".")
                && candidate.length() > withPlan.length() + 1);
    }
}
