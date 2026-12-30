/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.selfreview.RoundInput.FileVersion;

/**
 * The files of a round as each step or task left them (PM-WF-29), from which a candidate learns who removed something.
 * A path can hold two files one after the other: until a move the one that has another path at the head, and the new
 * one after it.
 *
 * @since 0.1
 */
final class SurfaceReplay {

    private final ReviewSurface surface;
    private final List<FileVersion> versions;

    /** For the old path of a moved file that holds another one now, the first version of the change that moved it. */
    private final Map<String, Integer> moves = new HashMap<>();
    private boolean isKnown = true;

    /**
     * @param surface  the files at the head
     * @param versions what each change left, in the order of the changes
     */
    SurfaceReplay(ReviewSurface surface, List<FileVersion> versions) {
        this.surface = surface;
        this.versions = List.copyOf(versions);
        for (var file : surface.footprint()) {
            var before = file.basePath();
            if (before != null && isReused(before)) {
                moveOf(file.path(), before).ifPresent(index -> moves.put(before, index));
            }
        }
    }

    /** Whether a path holds a file at the head that did not stand there at the base; a copy leaves the first one. */
    private boolean isReused(String path) {
        return surface.footprint().stream().anyMatch(file -> file.path().equals(path)
                && (file.base() == null || file.basePath() != null));
    }

    /**
     * The first version of the change that moved a file. Where another file stood under its new path, an edit there
     * says nothing, and only a change that shows the move can be it. Under a free path it can also be one that wrote
     * both paths, or the new one alone. When several changes can be the move, nobody knows when the file moved.
     */
    private OptionalInt moveOf(String path, String before) {
        var changes = IntStream.range(0, versions.size())
                .filter(index -> index == 0 || !isOneChange(index - 1, index)).boxed().toList();
        var moving = changes.stream().filter(start -> shows(start, path, before)).toList();
        if (surface.footprint().stream().noneMatch(file -> path.equals(file.basePath()))) {
            var both = changes.stream().filter(start -> writes(start, path) && writes(start, before)).toList();
            if (moving.isEmpty()) {
                moving = both.isEmpty() ? changes.stream().filter(start -> writes(start, path)).toList() : both;
            }
            // an earlier change of both can have moved it and put the new file there
            isKnown &= both.isEmpty() || moving.isEmpty() || both.getFirst() >= moving.getFirst();
        }
        isKnown &= moving.size() == 1 || versions.stream().map(FileVersion::path)
                .noneMatch(each -> each.equals(path) || each.equals(before));
        return moving.stream().mapToInt(Integer::intValue).findFirst();
    }

    /**
     * Whether a change shows that a file left its old path: it left nothing there, or it wrote both paths and left the
     * new one empty or the text of one under the other.
     */
    private boolean shows(int start, String path, String before) {
        var end = IntStream.range(start, versions.size()).filter(index -> isOneChange(start, index)).max()
                .orElse(start) + 1;
        if (textAt(start, before).isEmpty()) {
            // a file that was gone before does not leave its path once more
            return false;
        }
        var atPath = textAt(end, path);
        var atBefore = textAt(end, before);
        return atBefore.isEmpty() || writes(start, path) && writes(start, before) && (atPath.isEmpty()
                || had(start, end, before, atPath.get()) || had(start, end, path, atBefore.get()));
    }

    /** Whether a path had a text right before a change or in its course. */
    private boolean had(int start, int end, String path, String text) {
        return textAt(start, path).filter(text::equals).isPresent() || versions.subList(start, end).stream()
                .anyMatch(version -> version.path().equals(path) && text.equals(version.text()));
    }

    /** The text under a path after the first versions: that of the last one, else that of the base. */
    private Optional<String> textAt(int written, String path) {
        var last = IntStream.range(0, written).filter(index -> versions.get(index).path().equals(path)).max();
        if (last.isPresent()) {
            return Optional.ofNullable(versions.get(last.getAsInt()).text());
        }
        return surface.footprint().stream()
                .filter(file -> path.equals(Objects.requireNonNullElse(file.basePath(), file.path())))
                .map(ChangedContent::base).filter(Objects::nonNull).findFirst();
    }

    /** @return whether the versions tell when each file moved; without that no writer can be named */
    boolean isKnown() {
        return isKnown;
    }

    /**
     * @param path    the path of a file of the footprint
     * @param written the number of versions
     * @param files   the files as those versions left them
     * @return whether no version tells of the file then, though it is there later: it lay under neither of its paths,
     *         and no other new file has its text
     */
    boolean isUnseen(String path, int written, ReviewSurface files) {
        return files.footprint().stream().anyMatch(file -> file.path().equals(path) && file.head() == null)
                && surface.footprint().stream().filter(file -> file.path().equals(path) && isThereLater(file, written))
                        .anyMatch(file -> files.footprint().stream().noneMatch(other -> other.base() == null
                                && !surface.footprintPaths().contains(other.path())
                                && (isAlike(file.base(), other.head()) || isAlike(file.head(), other.head()))));
    }

    /** Whether a file has a text at the head or in a later version; one that was deleted for good has none. */
    private boolean isThereLater(ChangedContent file, int written) {
        return file.head() != null || IntStream.range(written, versions.size())
                .anyMatch(index -> versions.get(index).text() != null && isOf(file, index));
    }

    /** Whether two texts share at least half of their lines, as git asks before it calls a file renamed. */
    private static boolean isAlike(@Nullable String left, @Nullable String right) {
        if (left == null || right == null) {
            return false;
        }
        var lines = telling(left);
        var others = telling(right);
        var size = Math.max(lines.size(), others.size());
        lines.retainAll(others);
        return !lines.isEmpty() && 2 * lines.size() >= size;
    }

    /** The lines that tell a file apart: none that is blank or of a comment, because every file has the licence. */
    private static Set<String> telling(String text) {
        return text.lines().map(String::strip).filter(line -> !line.isEmpty() && !line.startsWith("*")
                && !line.startsWith("/")).collect(Collectors.toCollection(HashSet::new));
    }

    /** Whether the change that begins at a version wrote a path. */
    private boolean writes(int start, String path) {
        return IntStream.range(start, versions.size()).filter(index -> isOneChange(start, index))
                .anyMatch(index -> versions.get(index).path().equals(path));
    }

    private boolean isOneChange(int from, int to) {
        return versions.subList(from, to).stream()
                .allMatch(version -> version.writer().equals(versions.get(to).writer()));
    }

    /** @return the number of versions after each change, from the last one back to none; one can write several files */
    List<Integer> ends() {
        return IntStream.rangeClosed(0, versions.size()).map(back -> versions.size() - back)
                .filter(count -> count == 0 || count == versions.size() || !isOneChange(count - 1, count))
                .boxed().toList();
    }

    /**
     * The surface as the first changes left it. A file without a text of its own stands as it is at the head, a renamed
     * one has the text the last change left under its old or its new path, and a file that a change wrote and a later
     * one took back is part of the change in between.
     *
     * @param written the number of versions
     * @return the files as they were then
     */
    ReviewSurface after(int written) {
        var texts = new HashMap<String, @Nullable String>();
        versions.subList(0, written).forEach(version -> texts.put(version.path(), version.text()));
        var files = new ArrayList<ChangedContent>();
        for (var file : surface.footprint()) {
            var last = last(file, written);
            if (last.isPresent()) {
                add(files, file, last.get().text());
            } else {
                var isWrittenLater = IntStream.range(written, versions.size()).anyMatch(index -> isOf(file, index));
                add(files, file, isWrittenLater ? file.base() : file.head());
            }
        }
        var own = new HashSet<>(surface.footprintPaths());
        surface.footprint().stream().map(ChangedContent::basePath).filter(Objects::nonNull).forEach(own::add);
        var context = new ArrayList<ChangedContent>();
        for (var file : surface.context()) {
            if (texts.containsKey(file.path())) {
                own.add(file.path());
                add(files, file, texts.get(file.path()));
            } else {
                context.add(file);
            }
        }
        texts.entrySet().stream().filter(entry -> entry.getValue() != null && !own.contains(entry.getKey()))
                .map(entry -> new ChangedContent(entry.getKey(), null, null, entry.getValue())).forEach(files::add);
        return new ReviewSurface(files, context);
    }

    /** Whether a version is one of a file: under its path, or under its old one before the move. */
    private boolean isOf(ChangedContent file, int index) {
        var path = versions.get(index).path();
        var move = moves.get(path);
        var isMovedAway = move != null && index >= move && versions.get(index).text() == null
                && isOneChange(move, index);
        if (path.equals(file.path())) {
            return move == null || index >= move && !isMovedAway;
        }
        if (!path.equals(file.basePath())) {
            return false;
        }
        return move == null ? !surface.footprintPaths().contains(path) : index < move || isMovedAway;
    }

    /**
     * What the last change that wrote a file left. A moved file lies under its old path until a change empties that,
     * whatever was written under the new one before, and then under the new one. When no version tells that the old
     * path was emptied, the last change of both counts.
     */
    private Optional<FileVersion> last(ChangedContent file, int written) {
        var before = file.basePath();
        var atPath = lastUnder(file.path(), file, written);
        if (before == null) {
            return atPath.map(versions::get);
        }
        var atBefore = lastUnder(before, file, written);
        var move = moves.get(before);
        if (move == null && IntStream.range(0, versions.size()).noneMatch(index -> versions.get(index).text() == null
                && versions.get(index).path().equals(before) && isOf(file, index))) {
            return Stream.of(atPath, atBefore).flatMap(Optional::stream).max(Comparator.naturalOrder())
                    .map(versions::get);
        }
        var hasLeft = move == null ? atBefore.filter(index -> versions.get(index).text() == null).isPresent()
                : written > move;
        return (hasLeft ? atPath.or(() -> atBefore) : atBefore).map(versions::get);
    }

    /** The last one of the first versions under a path that is one of a file. */
    private Optional<Integer> lastUnder(String path, ChangedContent file, int written) {
        return IntStream.range(0, written).filter(index -> versions.get(index).path().equals(path)
                && isOf(file, index)).boxed().max(Comparator.naturalOrder());
    }

    private static void add(List<ChangedContent> files, ChangedContent file, @Nullable String text) {
        if (text != null || file.base() != null) {
            files.add(new ChangedContent(file.path(), file.basePath(), file.base(), text));
        }
    }
}
