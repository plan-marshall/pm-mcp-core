/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
/**
 * The chat engine: the closed set of chat subjects, their routing to the planning role, the unit contract of the
 * compiled unit {@code chat}, and what a chat may change for each subject.
 * <p>
 * The chat primitives ({@code chat.open}, {@code chat.route}, {@code chat.apply}, {@code chat.end},
 * {@code chat.carried}) are plain classes of {@code de.planmarshall.workflow.primitive}; this package holds no builder
 * of them.
 * <p>
 * The routing follows state-catalogue.adoc § Chatting with the Planning Role, Routing: every subject routes to its
 * planning role, and the chat is offered disabled with a reason while the role does not qualify or no role exists.
 * {@link de.planmarshall.workflow.chat.ChatUnitContract} states the contract of the compiled unit {@code chat}: compiled
 * only and never designable, and a called chat carries its caller's phase with the exits {@code ended} and
 * {@code proposed}. That a subject holds one open chat is the rule of the chat record's store. The developer guide is
 * {@code pm-workflow/doc/developer/workflow-chat.adoc}.
 * <p>
 * {@link de.planmarshall.workflow.chat.EpicChatApply} amends an epic's staged rows through the re-cut checks,
 * {@link de.planmarshall.workflow.chat.StartChat} is the offer and the one change of a start's chat,
 * {@link de.planmarshall.workflow.chat.EntryChatEnd} ends an entry's chat before the entry is moved or deleted, and
 * {@link de.planmarshall.workflow.chat.EndedWorkChat} holds the rules of a chat about ended work.
 * <p>
 * For a plan's chat, {@link de.planmarshall.workflow.chat.ProposalWindow} is the plan's proposal window across its
 * chats, {@link de.planmarshall.workflow.chat.PlanChatApply} queues an accepted revision and applies it at the plan's
 * next task boundary, and {@link de.planmarshall.workflow.chat.IntentRevision} proposes a changed intent as a revision
 * or, outside the plan's surface, as a follow-up plan.
 * <p>
 * {@link de.planmarshall.workflow.chat.ChatCore} renders the pushed core of a chat's subject with its transcript
 * window from the structured store, and {@link de.planmarshall.workflow.chat.ChatContextSummary} is the summary of
 * what the role is given, derived from the same reading.
 * <p>
 * Specification: {@code doc/specification/state-catalogue.adoc} § Chatting with the Planning Role.
 */
@NullMarked
package de.planmarshall.workflow.chat;

import org.jspecify.annotations.NullMarked;
