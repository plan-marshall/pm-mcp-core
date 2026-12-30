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
     * says nothing, and the move is the only change that shows it. When none does, or several do, nobody knows when
     * the files changed places.
     */
    private OptionalInt moveOf(String path, String before) {
        var isTaken = surface.footprint().stream().anyMatch(file -> path.equals(file.basePath()));
        if (!isTaken) {
            return firstWrite(path, before);
        }
        var moving = IntStream.range(0, versions.size()).filter(index -> index == 0 || !isOneChange(index - 1, index))
                .filter(start -> shows(start, path, before)).toArray();
        if (moving.length == 1) {
            return OptionalInt.of(moving[0]);
        }
        isKnown &= versions.stream().map(FileVersion::path).noneMatch(each -> each.equals(path) || each.equals(before));
        return OptionalInt.empty();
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
     * @param path  the path of a file at the head
     * @param files the files as some change left them
     * @return whether the file lay under neither of its paths then, though the head has it; its text is not known there
     */
    boolean isElsewhere(String path, ReviewSurface files) {
        return surface.footprint().stream().anyMatch(file -> file.path().equals(path) && file.head() != null)
                && files.footprint().stream().anyMatch(file -> file.path().equals(path) && file.head() == null);
    }

    /** Whether the change that begins at a version wrote a path. */
    private boolean writes(int start, String path) {
        return IntStream.range(start, versions.size()).filter(index -> isOneChange(start, index))
                .anyMatch(index -> versions.get(index).path().equals(path));
    }

    private OptionalInt firstWrite(String path, String before) {
        var first = IntStream.range(0, versions.size()).filter(index -> versions.get(index).path().equals(path)
                || versions.get(index).path().equals(before) && versions.get(index).text() == null).findFirst();
        return first.isEmpty() ? first : IntStream.rangeClosed(0, first.getAsInt())
                .filter(index -> isOneChange(index, first.getAsInt())).findFirst();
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
     * What the last change that wrote a file left. A move writes both of its paths, and the text is under one; it
     * counts when no other change came in between.
     */
    private Optional<FileVersion> last(ChangedContent file, int written) {
        var latest = Stream.of(file.path(), Objects.requireNonNullElse(file.basePath(), file.path())).distinct()
                .map(path -> IntStream.range(0, written)
                        .filter(index -> versions.get(index).path().equals(path) && isOf(file, index)).max())
                .flatMapToInt(OptionalInt::stream).boxed().sorted(Comparator.reverseOrder()).toList();
        if (latest.isEmpty()) {
            return Optional.empty();
        }
        var end = latest.getFirst();
        return latest.stream().filter(index -> isOneChange(index, end)).map(versions::get)
                .filter(version -> version.text() != null).findFirst().or(() -> Optional.of(versions.get(end)));
    }

    private static void add(List<ChangedContent> files, ChangedContent file, @Nullable String text) {
        if (text != null || file.base() != null) {
            files.add(new ChangedContent(file.path(), file.basePath(), file.base(), text));
        }
    }
}
