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

import static de.planmarshall.core.store.StrictJson.array;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.stringList;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.StrictJson;
import de.planmarshall.workflow.chat.ChatSubject;
import de.planmarshall.workflow.chat.EpicChatApply;
import de.planmarshall.workflow.chat.EpicChatApply.RowChange;
import de.planmarshall.workflow.epic.WorkspaceView;
import de.planmarshall.workflow.primitive.ChatApplyPrimitive.ApplyResult;

/**
 * The apply path of {@code chat.apply} for a chat about an epic (state-catalogue.adoc § Chatting with the Planning
 * Role, Apply paths; PM-WF-24): it reads the accepted change, which {@code chat.apply} carries as structured data,
 * into the staged rows it changes and hands them to the epic's {@link EpicChatApply}.
 * <p>
 * The change is one JSON object with the member {@code rows}, an array of at least one object; each names a staged row
 * by {@code plan_id} and gives the {@code prerequisites} and the {@code declared_surface} ({@code paths},
 * {@code modules}) the row has from now on, the members of the queue row itself (Store Schemas § Queue Row). The
 * reading is strict: an unknown or a missing member, a member of another type and text that is no JSON refuse the
 * change as {@link EpicChatApply#INVALID_CHANGE} with what is wrong, and write nothing. A subject that is no epic has
 * no path here.
 *
 * @since 0.1
 */
public final class EpicChatApplyPath implements ChatApplyPrimitive.ApplyPort {

    private static final String ROWS = "rows";
    private static final String PLAN_ID = "plan_id";
    private static final String PREREQUISITES = "prerequisites";
    private static final String DECLARED_SURFACE = "declared_surface";
    private static final String PATHS = "paths";
    private static final String MODULES = "modules";
    private static final String CHANGE = "change";

    private final Epics epics;

    /**
     * What the path needs of the epic a chat is about.
     *
     * @since 0.1
     */
    public interface Epics {

        /**
         * @param epicId an epic
         * @return the epic's apply path over its ledger and its lock
         */
        EpicChatApply path(String epicId);

        /**
         * @param epicId an epic
         * @return the workspace the changed surfaces resolve against
         */
        WorkspaceView view(String epicId);
    }

    /**
     * @param epics the epics a chat may be about
     */
    public EpicChatApplyPath(Epics epics) {
        this.epics = Objects.requireNonNull(epics, "epics");
    }

    @Override
    public ApplyResult apply(ChatSubject subject, String proposalId, String change, ChatOrigin origin) {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(change, CHANGE);
        Objects.requireNonNull(origin, "origin");
        if (!(subject instanceof ChatSubject.Epic(String epicId))) {
            return ApplyResult.refused(ChatApplyPaths.NO_APPLY_PATH);
        }
        List<RowChange> rows;
        try {
            rows = decode(change);
        } catch (StrictJson.Malformed | IllegalArgumentException | IOException e) {
            return ApplyResult.refused("%s: %s".formatted(EpicChatApply.INVALID_CHANGE, e.getMessage()));
        }
        return switch (epics.path(epicId).apply(rows, epics.view(epicId), origin)) {
            case EpicChatApply.Applied _ -> ApplyResult.applied();
            case EpicChatApply.Refused refused -> ApplyResult.refused(refused.finding());
        };
    }

    /**
     * @param change the accepted change as its JSON text
     * @return the changed rows, in the order of the change
     * @throws StrictJson.Malformed     if the text has not the shape of a change
     * @throws IllegalArgumentException if a surface holds an empty path or module
     * @throws IOException              if the text does not parse as JSON
     */
    static List<RowChange> decode(String change) throws IOException {
        try (var parser = StrictJson.factory().createParser(change)) {
            parser.nextToken();
            requireObject(parser, CHANGE);
            @Nullable List<RowChange> rows = null;
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = nextField(parser, seen);
                if (!ROWS.equals(field)) {
                    throw undeclared(field);
                }
                rows = array(parser, field, EpicChatApplyPath::row);
            }
            requireFields(seen, CHANGE, ROWS);
            if (parser.nextToken() != null) {
                throw unreadable("the change is one object");
            }
            return Objects.requireNonNull(rows, ROWS);
        }
    }

    private static RowChange row(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String planId = null;
        @Nullable List<String> prerequisites = null;
        @Nullable DeclaredSurface surface = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case PLAN_ID -> planId = string(parser, field);
                case PREREQUISITES -> prerequisites = stringList(parser, field);
                case DECLARED_SURFACE -> surface = surface(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, PLAN_ID, PREREQUISITES, DECLARED_SURFACE);
        return new RowChange(Objects.requireNonNull(planId, PLAN_ID),
                Objects.requireNonNull(prerequisites, PREREQUISITES),
                Objects.requireNonNull(surface, DECLARED_SURFACE));
    }

    private static DeclaredSurface surface(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable List<String> paths = null;
        @Nullable List<String> modules = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case PATHS -> paths = stringList(parser, field);
                case MODULES -> modules = stringList(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, PATHS, MODULES);
        return new DeclaredSurface(Objects.requireNonNull(paths, PATHS), Objects.requireNonNull(modules, MODULES));
    }
}
