/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The {@code stalled_lessons} population (Store Schemas § Lesson Record, Claim; Domain Extensions § Recipe Workflows,
 * Harvest; PM-WF-31): the lessons with a stale claim, the population the recipe {@code lesson-cleanup} decides per
 * lesson.
 * <p>
 * A stale claim is a claim of a lesson that resolves {@link LessonResolution.State#PRESENT_UNREADABLE} — the store
 * cannot tell from an unreadable file whether a plan holds the claim, and `LessonStore.claims()` reports those ids
 * separately — or a claim of a lesson that resolves {@link LessonResolution.State#FOUND} or
 * {@link LessonResolution.State#EMPTY_SHELL} whose claiming plan has ended (no status, a status of another scope, or a
 * terminal phase). A claimed lesson of a live plan is a healthy claim and is not listed, and a plan status that cannot
 * be read is unknown rather than ended and is not listed either; an unclaimed lesson is not
 * listed. Each entry
 * carries the claiming plan where it can be read and the raw file of the lesson; a lesson whose file presence differs
 * from its listing is reported by its own state ({@code deleted_out_of_band} or {@code untracked}) and is never
 * omitted or read as absent.
 * <p>
 * The store-resolution discriminator accompanies every result, zero results included: {@link StoreResolution#RESOLVED}
 * means the store was resolved and scanned, {@link StoreResolution#ROOT_ABSENT} that the lesson directory does not
 * exist, and {@link StoreResolution#ROOT_UNREADABLE} that it exists and could not be scanned. An empty list is
 * therefore never a bare zero.
 *
 * @since 0.1
 */
@UtilityClass
public class StalledLessons {

    /** The discriminator of the lesson-store resolution of a population. */
    public enum StoreResolution {
        /** The lesson store was resolved and scanned. */
        RESOLVED("resolved"),
        /** The lesson directory does not exist: the store holds no lessons. */
        ROOT_ABSENT("root_absent"),
        /** The lesson store exists and could not be scanned. */
        ROOT_UNREADABLE("root_unreadable");

        private final String wireName;

        StoreResolution(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the resolution in a representation */
        public String wireName() {
            return wireName;
        }

        /** @return whether the store was resolved and scanned */
        public boolean scanned() {
            return this == RESOLVED;
        }
    }

    /**
     * One lesson with a stale claim, listed for the recipe's review task.
     *
     * @param lessonId     the lesson
     * @param claimingPlan the claiming plan where the claim can be read; {@code null} for a {@code present_unreadable}
     *                     lesson whose claim cannot be read and for a lesson whose file presence differs from its
     *                     listing
     * @param state        the resolution state of the lesson
     * @param rawFile      the raw file of the lesson as it was read; {@code null} when the file does not exist
     * @since 0.1
     */
    @Builder
    public record Entry(LessonId lessonId, @Nullable String claimingPlan, LessonResolution.State state,
    @Nullable String rawFile) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Entry {
            Objects.requireNonNull(lessonId, LessonResolution.LESSON_ID);
            Objects.requireNonNull(state, "state");
        }
    }

    /**
     * The population of lessons with a stale claim, with the discriminator of the store resolution.
     *
     * @param entries        the stale claims, in the order of the lesson ids
     * @param storeResolution whether the lesson store was resolved and scanned, absent or unreadable
     * @param detail         why the store could not be scanned; {@code null} otherwise
     * @since 0.1
     */
    public record Population(List<Entry> entries, StoreResolution storeResolution, @Nullable String detail) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Population {
            entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
            Objects.requireNonNull(storeResolution, "storeResolution");
        }

        /** @return whether the store was resolved and scanned */
        public boolean storeScanned() {
            return storeResolution.scanned();
        }
    }

    /**
     * Lists the lessons with a stale claim of the store: every {@code present_unreadable} lesson and every claimed
     * lesson whose claiming plan has ended.
     *
     * @param store the lesson store
     * @return the population with the store-resolution discriminator
     */
    public static Population population(LessonStore store) {
        Objects.requireNonNull(store, "store");
        Path directory = store.directoryPath();
        try {
            if (!Files.readAttributes(directory, BasicFileAttributes.class).isDirectory()) {
                return new Population(List.of(), StoreResolution.ROOT_UNREADABLE,
                        "the lesson store path is not a directory: " + directory);
            }
        } catch (NoSuchFileException absent) {
            return new Population(List.of(), StoreResolution.ROOT_ABSENT, null);
        } catch (IOException | SecurityException unreadable) {
            return new Population(List.of(), StoreResolution.ROOT_UNREADABLE,
                    "the lesson store path cannot be read: " + unreadable.getMessage());
        }
        var entries = new ArrayList<Entry>();
        try {
            var projectStore = directory.getParent();
            var projectId = projectStore.getFileName().toString();
            var base = projectStore.getParent().getParent();
            var sidecar = DigestSidecar.load(store.scope().sidecarFile());
            for (var resolution : store.list()) {
                var entry = entryOf(resolution, base, projectId, sidecar);
                if (entry != null) {
                    entries.add(entry);
                }
            }
        } catch (StoreRefusal | UncheckedIOException | IllegalArgumentException unreadable) {
            return new Population(List.of(), StoreResolution.ROOT_UNREADABLE, unreadable.getMessage());
        }
        return new Population(List.copyOf(entries), StoreResolution.RESOLVED, null);
    }

    @Nullable
    private static Entry entryOf(LessonResolution resolution, Path base, String projectId, DigestSidecar sidecar) {
        return switch (resolution) {
            case LessonResolution.PresentUnreadable present -> sidecar
                    .digest(LessonStore.storePath(present.lessonId())).isEmpty()
                    ? new Entry(present.lessonId(), null, LessonResolution.State.UNTRACKED,
                    raw(present.path()))
                    : new Entry(present.lessonId(), null, LessonResolution.State.PRESENT_UNREADABLE,
                    raw(present.path()));
            case LessonResolution.Found found -> {
                if (sidecar.digest(LessonStore.storePath(found.lessonId())).isEmpty()) {
                    yield new Entry(found.lessonId(), null, LessonResolution.State.UNTRACKED, raw(found.path()));
                }
                var claim = found.lesson().frontMatter().claim();
                yield claim != null && planEnded(base, projectId, claim.planId())
                        ? new Entry(found.lessonId(), claim.planId(), LessonResolution.State.FOUND,
                        raw(found.path()))
                        : null;
            }
            case LessonResolution.EmptyShell shell -> {
                if (sidecar.digest(LessonStore.storePath(shell.lessonId())).isEmpty()) {
                    yield new Entry(shell.lessonId(), null, LessonResolution.State.UNTRACKED, raw(shell.path()));
                }
                var claim = shell.lesson().frontMatter().claim();
                yield claim != null && planEnded(base, projectId, claim.planId())
                        ? new Entry(shell.lessonId(), claim.planId(), LessonResolution.State.EMPTY_SHELL,
                        raw(shell.path()))
                        : null;
            }
            case LessonResolution.DeletedOutOfBand deleted -> new Entry(deleted.lessonId(), null,
                    LessonResolution.State.DELETED_OUT_OF_BAND, null);
            case LessonResolution.Untracked untracked -> new Entry(untracked.lessonId(), null,
                    LessonResolution.State.UNTRACKED, raw(untracked.path()));
            case LessonResolution.Absent _, LessonResolution.StoreTampered _ -> null;
        };
    }

    private static boolean planEnded(Path base, String projectId, String planId) {
        try {
            var status = new WorkflowStatusStore(JournalScope.plan(base, projectId, planId)).read();
            if (status.isEmpty()) {
                return true;
            }
            var current = status.get();
            return current.scopeType() != JournalScopeType.PLAN
                    || WorkflowStatus.TERMINAL_PHASES.contains(current.phase());
        } catch (StoreRefusal | UncheckedIOException | IllegalArgumentException unreadable) {
            return false;
        }
    }

    @Nullable
    private static String raw(@Nullable Path path) {
        if (path == null) {
            return null;
        }
        return StoreSnapshot.read(path).content().map(bytes -> new String(bytes, StandardCharsets.UTF_8)).orElse(null);
    }
}
