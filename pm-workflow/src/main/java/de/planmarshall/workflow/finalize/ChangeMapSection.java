/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.discovery.ModuleEdge;

/**
 * The server-owned section {@code ## Change Map} (PM-WF-30): the rendered change map of a plan with its reach and its
 * hard-to-undo decisions.
 * <p>
 * The section wraps the one rendering of {@link ChangeMapRenderer#render(ChangeMap)} in a fenced block, because the
 * rendering is a fixed-width text diagram; no second renderer exists. A map that is empty
 * ({@link ChangeMap#isEmpty()}) has no section. The renderer turns every hidden character of a value into a space, so
 * the hidden-character check is applied to the values of the map the section is given and never to the rendering: a
 * module id, a coordinate, a diagnostic, a cause, a reason, and the title and the option of a decision.
 *
 * @since 0.1
 */
@UtilityClass
public final class ChangeMapSection {

    /** The heading of the section. */
    public static final String HEADING = "## Change Map";

    private static final String FIELD = "change_map.";

    /** One value of the map with the name of its field. */
    private record Value(String field, String text) {
    }

    /**
     * @param map the change map
     * @return the section with the rendered map; omitted for an empty map; refused when a value of the map holds a
     *         hidden character, naming the field as {@code change_map.<member>}
     * @throws NullPointerException if the map is {@code null}
     */
    public static BodySection render(ChangeMap map) {
        Objects.requireNonNull(map, "map");
        if (map.isEmpty()) {
            return new BodySection.Omitted();
        }
        for (var value : values(map)) {
            var refused = BodySection.check(value.field(), value.text());
            if (refused.isPresent()) {
                return refused.get();
            }
        }
        var rendering = ChangeMapRenderer.render(map);
        var fence = "`".repeat(Math.max(3, longestBacktickRun(rendering) + 1));
        return new BodySection.Rendered(HEADING,
                HEADING + "\n\n" + fence + "text\n" + rendering + fence);
    }

    /** The longest run of backticks in the rendering: the fence around it is one longer, so no value closes it. */
    private static int longestBacktickRun(String text) {
        var longest = 0;
        var run = 0;
        for (var index = 0; index < text.length(); index++) {
            run = text.charAt(index) == '`' ? run + 1 : 0;
            longest = Math.max(longest, run);
        }
        return longest;
    }

    private static List<Value> values(ChangeMap map) {
        var values = new ArrayList<Value>();
        var delta = map.delta();
        add(values, "cause", map.cause());
        add(values, "hard_to_undo_not_computed", map.hardToUndoNotComputed());
        addAll(values, "modules_added", delta.modulesAdded());
        addAll(values, "modules_removed", delta.modulesRemoved());
        addAll(values, "modules_not_comparable", delta.modulesNotComparable());
        addAll(values, "edges_partial", delta.edgesPartial().stream().sorted().toList());
        edges(values, "head_edges", delta.headEdges());
        edges(values, "edges_added", delta.edgesAdded());
        edges(values, "edges_removed", delta.edgesRemoved());
        coordinates(values, "third_party_added", delta.thirdPartyAdded());
        coordinates(values, "third_party_removed", delta.thirdPartyRemoved());
        for (var index = 0; index < delta.replaced().size(); index++) {
            var replaced = delta.replaced().get(index);
            var member = "replaced[%d].".formatted(index);
            add(values, member + "module", replaced.module());
            add(values, member + "scope", replaced.scope());
            add(values, member + "removed", replaced.removed());
            add(values, member + "added", replaced.added());
        }
        for (var index = 0; index < delta.failedDescriptors().size(); index++) {
            var descriptor = delta.failedDescriptors().get(index);
            var member = "failed_descriptors[%d].".formatted(index);
            add(values, member + "side", descriptor.side());
            add(values, member + "path", descriptor.path());
            add(values, member + "message", descriptor.message());
        }
        add(values, "third_party_not_computed", delta.thirdPartyFailure());
        add(values, "third_party_not_computed", delta.thirdPartyNotCompared());
        add(values, "reach.not_computed", map.reach().notComputed());
        add(values, "reach.dependents_not_computed", map.reach().dependentsNotComputed());
        addAll(values, "reach.touched", map.reach().touched());
        addAll(values, "reach.dependents", map.reach().dependents());
        for (var index = 0; index < map.hardToUndo().size(); index++) {
            var entry = map.hardToUndo().get(index);
            add(values, "hard_to_undo[%d].title".formatted(index), entry.title());
            add(values, "hard_to_undo[%d].option".formatted(index), entry.optionTaken());
            add(values, "hard_to_undo[%d].uri".formatted(index), entry.uri());
        }
        return values;
    }

    private static void edges(List<Value> values, String member, List<ModuleEdge> edges) {
        for (var index = 0; index < edges.size(); index++) {
            add(values, "%s[%d].from".formatted(member, index), edges.get(index).from());
            add(values, "%s[%d].to".formatted(member, index), edges.get(index).to());
        }
    }

    private static void coordinates(List<Value> values, String member, List<ChangeMapDelta.Coordinate> coordinates) {
        for (var index = 0; index < coordinates.size(); index++) {
            var coordinate = coordinates.get(index);
            add(values, "%s[%d].module".formatted(member, index), coordinate.module());
            add(values, "%s[%d].coordinate".formatted(member, index), coordinate.text());
            add(values, "%s[%d].scope".formatted(member, index), coordinate.scope());
        }
    }

    private static void add(List<Value> values, String member, @Nullable String text) {
        if (text != null) {
            values.add(new Value(FIELD + member, text));
        }
    }

    private static void addAll(List<Value> values, String member, List<String> texts) {
        for (var index = 0; index < texts.size(); index++) {
            values.add(new Value("%s%s[%d]".formatted(FIELD, member, index), texts.get(index)));
        }
    }
}
