/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.queue;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.QuestionRecord;

/**
 * The durable record of an answer delivered to a task ({@code queue/<queue_task_id>.answer.json}), beside the queue
 * task record the answer belongs to.
 * <p>
 * The record is written in the deciding transaction of the delivery, keyed by the queue task id, and carries the
 * answer's identity (its question and items), the generation that received it and the instant of delivery. A reader
 * accepts only {@code format_version} 1; an older reader that does not know the record ignores the file beside the
 * queue task record and refuses nothing from the queue task record itself, while a reader of this version refuses
 * any unknown member, duplicated member or absent required member of the record.
 *
 * @param queueTaskId  the task the answer was delivered to
 * @param questionId   the question the answer answers
 * @param generationId the generation that received the answer, or {@code null} when unknown (for example a suspended
 *                     task with no attempt)
 * @param deliveredAt  the instant of the delivery
 * @param answers      the answer items, one per answered part
 * @param boundTo      the task the answer of a closed task was handed to with an offer, which alone receives it
 *                     until it acknowledges the offer or ends; {@code null} while the answer is handed to no task,
 *                     which is also how a record written before the member existed is read
 * @since 0.1
 */
@Builder
public record DeliveredAnswerRecord(String queueTaskId, String questionId, @Nullable String generationId,
Instant deliveredAt, List<Item> answers, @Nullable String boundTo) {

    /** The current format version of the delivered-answer record. */
    public static final int FORMAT_VERSION = 1;

    private static final Pattern QUESTION_ID = Pattern.compile("Q-\\d{3,6}");
    private static final Pattern TASK_ID = Pattern.compile("TASK-\\d{3,}");
    private static final Pattern GENERATION = Pattern.compile("l-[0-9a-f]{16}");
    private static final Pattern BRANCH = Pattern.compile("[a-z][a-z0-9_]{1,31}");
    private static final List<String> BRANCH_RESERVED = List.of("value", "own");

    /**
     * One delivered answer item.
     *
     * @param questionId   the question the item answers
     * @param planTaskId   the plan task of a task question, or {@code null}
     * @param questionText the question that was asked
     * @param branchKey    the chosen branch key
     * @param label        the label of the chosen option or value
     * @param text         the operator's own words and note, or {@code null}
     * @param kind         how the answer was taken
     * @since 0.1
     */
    @Builder
    public record Item(String questionId, @Nullable String planTaskId, String questionText, String branchKey,
    String label, @Nullable String text, QuestionRecord.AnswerKind kind) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if an id breaks its form or a text is blank
         */
        public Item {
            Objects.requireNonNull(questionId, "questionId");
            Objects.requireNonNull(questionText, "questionText");
            Objects.requireNonNull(branchKey, "branchKey");
            Objects.requireNonNull(label, "label");
            Objects.requireNonNull(kind, "kind");
            if (!QUESTION_ID.matcher(questionId).matches()) {
                throw new IllegalArgumentException("Not a question id: " + questionId);
            }
            if (planTaskId != null && !TASK_ID.matcher(planTaskId).matches()) {
                throw new IllegalArgumentException("Not a plan task id: " + planTaskId);
            }
            if (questionText.isBlank() || branchKey.isBlank() || label.isBlank()) {
                throw new IllegalArgumentException("The question text, branch key and label must not be blank");
            }
            if (questionText.codePointCount(0, questionText.length()) > 500) {
                throw new IllegalArgumentException("'question_text' has at most 500 characters");
            }
            if (branchKey.codePointCount(0, branchKey.length()) > 400) {
                throw new IllegalArgumentException("'branch_key' has at most 400 characters");
            }
            for (var key : branchKey.split("\\+", -1)) {
                if (!BRANCH_RESERVED.contains(key) && !BRANCH.matcher(key).matches()) {
                    throw new IllegalArgumentException("Not a branch key: " + key);
                }
            }
            if (label.codePointCount(0, label.length()) > 2000) {
                throw new IllegalArgumentException("'label' has at most 2000 characters");
            }
            if (text != null && text.codePointCount(0, text.length()) > 6000) {
                throw new IllegalArgumentException("'text' has at most 6000 characters");
            }
        }
    }

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the ids break their forms or the generation id is not a generation
     */
    public DeliveredAnswerRecord {
        Objects.requireNonNull(queueTaskId, "queueTaskId");
        Objects.requireNonNull(questionId, "questionId");
        Objects.requireNonNull(deliveredAt, "deliveredAt");
        Objects.requireNonNull(answers, "answers");
        if (QueueTaskId.parse(queueTaskId).isEmpty()) {
            throw new IllegalArgumentException("Not a queue task id: " + queueTaskId);
        }
        if (!QUESTION_ID.matcher(questionId).matches()) {
            throw new IllegalArgumentException("Not a question id: " + questionId);
        }
        if (generationId != null && !GENERATION.matcher(generationId).matches()) {
            throw new IllegalArgumentException("Not a generation: " + generationId);
        }
        if (boundTo != null && QueueTaskId.parse(boundTo).isEmpty()) {
            throw new IllegalArgumentException("Not a queue task id: " + boundTo);
        }
        if (queueTaskId.equals(boundTo)) {
            throw new IllegalArgumentException("An answer is not bound to the task it was delivered to: " + boundTo);
        }
        answers = List.copyOf(answers);
        for (var item : answers) {
            Objects.requireNonNull(item, "answer item");
        }
    }

    /**
     * @param task the task the answer is handed to, or {@code null} to hand it to none
     * @return this record bound to that task
     * @throws IllegalArgumentException if the task is no queue task id or is the task of this record
     */
    public DeliveredAnswerRecord withBoundTo(@Nullable String task) {
        return new DeliveredAnswerRecord(queueTaskId, questionId, generationId, deliveredAt, answers, task);
    }
}
