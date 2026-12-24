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
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.discovery.ModuleEdge;
import de.planmarshall.workflow.finalize.ChangeMap.Reach;

/**
 * The fixed-width text rendering of a change map (PM-WF-30), byte-stable for one map: lines end with a line feed and
 * every list is ordered.
 * <p>
 * The diagram draws one box per module: the modules the delta names (an added or a removed module, an end of an
 * added or a removed edge, a module with a removed or a replaced third-party dependency) and those the reach names
 * as having a path in the realized footprint, each with its direct neighbours; a map whose reach is not computed
 * draws the modules of the delta alone. Below a box stand the edges that start at its module — an
 * added edge {@code +-->}, a removed edge {@code --x}, an unchanged edge {@code --->} — and the removed and replaced
 * third-party dependencies of the module. A map of more than {@value #MAX_BOXES} boxes is rendered as the lists
 * alone. Below the diagram or the lists stand the descriptors that were not parsed, the modules that are not
 * comparable, the reach and the hard-to-undo decisions; a plan without such a
 * decision renders no such section. The rendering states what the change does and what was decided, and never that a
 * change can be undone.
 *
 * @since 0.1
 */
@UtilityClass
public final class ChangeMapRenderer {

    /** The most boxes a diagram draws. */
    public static final int MAX_BOXES = 20;

    /** The sentence of a complete map without a change, every edge of both trees known. */
    static final String NO_CHANGE = "No module, module edge or third-party dependency is added, removed or replaced.";

    /** The sentence of a complete map without a stated change whose edges are not all known. */
    static final String NO_CHANGE_EDGES_UNKNOWN = "No module or third-party dependency is added, removed or replaced; "
            + "the module edges are not all known.";

    private static final String EDGES_NOT_ALL_KNOWN = "Edges not all known";

    /** The arrow of an added edge. */
    public static final String ADDED_EDGE = "+-->";

    /** The arrow of a removed edge. */
    public static final String REMOVED_EDGE = "--x";

    private static final String KEPT_EDGE = "--->";
    private static final String INDENT = "  ";
    private static final String EDGE_INDENT = "    ";

    /**
     * @param map the change map
     * @return the rendering, ending with a line feed
     * @throws NullPointerException if the map is {@code null}
     */
    public static String render(ChangeMap map) {
        Objects.requireNonNull(map, "map");
        var lines = new ArrayList<String>();
        lines.add("Change map: " + map.state().wireName());
        if (map.cause() != null) {
            lines.add("Cause: " + oneLine(map.cause()));
        }
        lines.add("");
        var boxes = boxes(map);
        if (boxes.size() > MAX_BOXES || map.reach().touchedTotal() > map.reach().touched().size()) {
            lists(map, lines);
        } else if (boxes.isEmpty()) {
            if (map.state() == ChangeMap.State.COMPLETE && map.delta().thirdPartyAdded().isEmpty()
                    && map.delta().modulesNotComparable().isEmpty()
                    && map.delta().thirdPartyNotCompared() == null) {
                lines.add(map.delta().edgesPartial().isEmpty() ? NO_CHANGE : NO_CHANGE_EDGES_UNKNOWN);
                lines.add("");
            }
            thirdPartyAdded(map.delta(), lines);
            if (!map.delta().edgesPartial().isEmpty()) {
                list(EDGES_NOT_ALL_KNOWN, List.copyOf(new TreeSet<>(map.delta().edgesPartial())), lines);
                lines.add("");
            }
        } else {
            boxes.forEach(module -> box(module, map.delta(), lines));
            thirdPartyAdded(map.delta(), lines);
        }
        failedDescriptors(map.delta(), lines);
        notComparable(map.delta(), lines);
        thirdPartyNotCompared(map.delta(), lines);
        reach(map.reach(), lines);
        hardToUndo(map.hardToUndo(), lines);
        var decisionsNotComputed = map.hardToUndoNotComputed();
        if (decisionsNotComputed != null) {
            lines.add("");
            lines.add("Hard to undo: not computed (" + oneLine(decisionsNotComputed) + ")");
        }
        return lines.stream().map(ChangeMapRenderer::oneLineKeepingIndent).collect(Collectors.joining("\n")) + "\n";
    }

    /** The modules a diagram draws, ordered: the named and the touched modules with their direct neighbours. */
    static Set<String> boxes(ChangeMap map) {
        var delta = map.delta();
        var named = new TreeSet<String>();
        named.addAll(delta.modulesAdded());
        named.addAll(delta.modulesRemoved());
        for (var edge : concat(delta.edgesAdded(), delta.edgesRemoved())) {
            named.add(edge.from());
            named.add(edge.to());
        }
        delta.thirdPartyRemoved().forEach(coordinate -> named.add(coordinate.module()));
        delta.replaced().forEach(replaced -> named.add(replaced.module()));
        named.addAll(map.reach().touched());
        var boxes = new TreeSet<>(named);
        for (var edge : concat(delta.headEdges(), delta.edgesRemoved())) {
            if (named.contains(edge.from())) {
                boxes.add(edge.to());
            }
            if (named.contains(edge.to())) {
                boxes.add(edge.from());
            }
        }
        return boxes;
    }

    private static void box(String module, ChangeMapDelta delta, List<String> lines) {
        var label = new StringBuilder(module);
        if (delta.modulesAdded().contains(module)) {
            label.append(" [added]");
        }
        if (delta.modulesRemoved().contains(module)) {
            label.append(" [removed]");
        }
        if (delta.edgesPartial().contains(module)) {
            label.append(" [edges_partial]");
        }
        var border = "+" + "-".repeat(label.length() + 2) + "+";
        lines.add(border);
        lines.add("| " + label + " |");
        lines.add(border);
        edgesOf(module, delta, lines);
        thirdPartyOf(module, delta, lines);
        lines.add("");
    }

    private static void edgesOf(String module, ChangeMapDelta delta, List<String> lines) {
        for (var edge : delta.headEdges()) {
            if (edge.from().equals(module)) {
                var arrow = delta.edgesAdded().contains(edge) ? ADDED_EDGE : KEPT_EDGE;
                lines.add(EDGE_INDENT + arrow + " " + edge.to());
            }
        }
        for (var edge : delta.edgesRemoved()) {
            if (edge.from().equals(module)) {
                lines.add(EDGE_INDENT + REMOVED_EDGE + "  " + edge.to());
            }
        }
    }

    private static void thirdPartyOf(String module, ChangeMapDelta delta, List<String> lines) {
        for (var coordinate : delta.thirdPartyRemoved()) {
            if (coordinate.module().equals(module)) {
                lines.add(EDGE_INDENT + "removed: " + coordinate.text() + scope(coordinate.scope()));
            }
        }
        for (var replaced : delta.replaced()) {
            if (replaced.module().equals(module)) {
                lines.add(EDGE_INDENT + "replaced: " + replaced.removed() + " by " + replaced.added()
                        + scope(replaced.scope()));
            }
        }
    }

    private static void lists(ChangeMap map, List<String> lines) {
        var delta = map.delta();
        lines.add("More than %d modules: the map is listed, not drawn.".formatted(MAX_BOXES));
        list("Modules added", delta.modulesAdded(), lines);
        list("Modules removed", delta.modulesRemoved(), lines);
        list("Edges added", delta.edgesAdded().stream().map(edge -> edge(edge, ADDED_EDGE)).toList(), lines);
        list("Edges removed", delta.edgesRemoved().stream().map(edge -> edge(edge, REMOVED_EDGE)).toList(), lines);
        list(EDGES_NOT_ALL_KNOWN, List.copyOf(new TreeSet<>(delta.edgesPartial())), lines);
        list("Third-party removed", delta.thirdPartyRemoved().stream()
                .map(coordinate -> coordinate.module() + ": " + coordinate.text() + scope(coordinate.scope()))
                .toList(), lines);
        list("Third-party replaced", delta.replaced().stream()
                .map(replaced -> replaced.module() + ": " + replaced.removed() + " by " + replaced.added()
                        + scope(replaced.scope()))
                .toList(), lines);
        lines.add("");
        thirdPartyAdded(delta, lines);
    }

    private static void thirdPartyAdded(ChangeMapDelta delta, List<String> lines) {
        if (delta.thirdPartyAdded().isEmpty()) {
            return;
        }
        list("Third-party added", delta.thirdPartyAdded().stream()
                .map(coordinate -> coordinate.module() + ": " + coordinate.text() + scope(coordinate.scope()))
                .toList(), lines);
        lines.add("");
    }

    private static void failedDescriptors(ChangeMapDelta delta, List<String> lines) {
        if (delta.failedDescriptors().isEmpty()) {
            return;
        }
        list("Descriptors not parsed", delta.failedDescriptors().stream()
                .map(descriptor -> descriptor.side() + " " + descriptor.path() + ": " + oneLine(descriptor.message()))
                .toList(), lines);
        lines.add("");
    }

    private static void thirdPartyNotCompared(ChangeMapDelta delta, List<String> lines) {
        var notCompared = delta.thirdPartyNotCompared();
        if (notCompared != null) {
            lines.add("Third-party dependencies: not compared (" + oneLine(notCompared) + ")");
            lines.add("");
        }
    }

    private static void notComparable(ChangeMapDelta delta, List<String> lines) {
        if (delta.modulesNotComparable().isEmpty()) {
            return;
        }
        list("Modules not comparable (below a submodule or a symbolic link one side does not read)",
                delta.modulesNotComparable(), lines);
        lines.add("");
    }

    private static void reach(Reach reach, List<String> lines) {
        if (!reach.computed()) {
            lines.add("Reach: not computed (" + oneLine(String.valueOf(reach.notComputed())) + ")");
            return;
        }
        lines.add("Reach");
        lines.add(INDENT + "modules with a changed path: " + names(reach.touchedTotal(), reach.touched()));
        lines.add(INDENT + "modules that depend on them directly: " + (reach.dependentsNotComputed() == null
                ? names(reach.dependentsTotal(), reach.dependents())
                : "not computed (" + reach.dependentsNotComputed() + ")"));
    }

    private static void hardToUndo(List<HardToUndo.Entry> entries, List<String> lines) {
        if (entries.isEmpty()) {
            return;
        }
        lines.add("");
        lines.add("Hard to undo");
        for (var entry : entries) {
            var decider = entry.decider() == null ? "decider not recorded" : entry.decider().wireName();
            lines.add(INDENT + entry.reversibility().wireName() + ": " + oneLine(entry.title()) + " -> "
                    + oneLine(entry.optionTaken()) + " (" + decider + ") " + entry.uri());
        }
    }

    private static void list(String heading, List<String> items, List<String> lines) {
        if (items.isEmpty()) {
            return;
        }
        lines.add(heading);
        items.forEach(item -> lines.add(INDENT + item));
    }

    private static String names(int total, List<String> names) {
        if (total == 0) {
            return "0";
        }
        var more = total > names.size() ? ", and %d more".formatted(total - names.size()) : "";
        return total + " (" + String.join(", ", names) + more + ")";
    }

    private static String edge(ModuleEdge edge, String arrow) {
        return edge.from() + " " + arrow + " " + edge.to();
    }

    private static String scope(String scope) {
        return scope.isEmpty() ? "" : " (" + scope + ")";
    }

    private static List<ModuleEdge> concat(List<ModuleEdge> first, List<ModuleEdge> second) {
        var all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    /**
     * A line of the rendering as one line: every run of control, format and line-separator characters a value
     * brought in becomes one space, and the indentation of the line stays.
     */
    private static String oneLineKeepingIndent(String line) {
        return line.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+", " ");
    }

    /** A text on one line: every run of white space and control characters becomes one space. */
    private static String oneLine(String text) {
        return text.replaceAll("[\\s\\p{Cntrl}]+", " ").strip();
    }
}
