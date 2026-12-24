/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.workflow.chat.ChatSubject;
import de.planmarshall.workflow.primitive.ChatApplyPrimitive.ApplyResult;

/**
 * The apply paths of {@code chat.apply} by the kind of the chat's subject (state-catalogue.adoc § Chatting with the
 * Planning Role, Apply paths): an accepted change goes to the path of its subject's kind and to no other, and a kind
 * without a path is refused with {@link #NO_APPLY_PATH} and changes nothing. The paths of this module are
 * {@link EndedWorkFollowUp} for an ended plan and an ended epic; the others are wired by the assembly.
 *
 * @since 0.1
 */
public final class ChatApplyPaths implements ChatApplyPrimitive.ApplyPort {

    /** The finding of an accepted change whose subject's kind has no apply path. */
    public static final String NO_APPLY_PATH = "no_apply_path";

    private final Map<ChatRecord.SubjectKind, ChatApplyPrimitive.ApplyPort> paths;

    /**
     * @param paths the apply path of each subject kind that has one
     * @throws NullPointerException if the map, a key or a path is {@code null}
     */
    public ChatApplyPaths(Map<ChatRecord.SubjectKind, ChatApplyPrimitive.ApplyPort> paths) {
        Objects.requireNonNull(paths, "paths");
        var copy = new EnumMap<ChatRecord.SubjectKind, ChatApplyPrimitive.ApplyPort>(ChatRecord.SubjectKind.class);
        paths.forEach((kind, path) -> copy.put(Objects.requireNonNull(kind, "kind"),
                Objects.requireNonNull(path, "path")));
        this.paths = copy;
    }

    /**
     * @param followUp the path of a chat about ended work
     * @return the paths with the follow-up for an ended plan and an ended epic
     */
    public static ChatApplyPaths ofEndedWork(EndedWorkFollowUp followUp) {
        Objects.requireNonNull(followUp, "followUp");
        return new ChatApplyPaths(Map.of(ChatRecord.SubjectKind.ENDED_PLAN, followUp,
                ChatRecord.SubjectKind.ENDED_EPIC, followUp));
    }

    /**
     * @param followUp the path of a chat about ended work
     * @param epics    the path of a chat about an epic
     * @return the paths this repository builds: the follow-up for ended work and the staged rows of an epic
     */
    public static ChatApplyPaths of(EndedWorkFollowUp followUp, EpicChatApplyPath epics) {
        Objects.requireNonNull(followUp, "followUp");
        Objects.requireNonNull(epics, "epics");
        return new ChatApplyPaths(Map.of(ChatRecord.SubjectKind.ENDED_PLAN, followUp,
                ChatRecord.SubjectKind.ENDED_EPIC, followUp, ChatRecord.SubjectKind.EPIC, epics));
    }

    @Override
    public ApplyResult apply(ChatSubject subject, String proposalId, String change, ChatOrigin origin) {
        Objects.requireNonNull(subject, "subject");
        var path = paths.get(subject.kind());
        return path == null ? ApplyResult.refused(NO_APPLY_PATH) : path.apply(subject, proposalId, change, origin);
    }
}
