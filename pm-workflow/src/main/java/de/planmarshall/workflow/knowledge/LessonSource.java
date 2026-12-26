/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.Lesson;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.StoreIntegrity;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.workflow.knowledge.KnowledgeAnswer.NotSearched;

/**
 * The lessons of the project as a source of the knowledge index (PM-TOOL-3): one unit per lesson file, active or
 * retired. The listing reads the names and the attributes of the files; a lesson is read through
 * {@link LessonStore#get(LessonId)} and no second reader. A lesson is searched only when it decodes and its digest
 * verifies; every other lesson is named with its state, one the sidecar records and whose file is gone included.
 *
 * @since 0.1
 */
final class LessonSource implements KnowledgeSource {

    /** The directory of the lesson files in a link, relative to the project's store. */
    static final String LINK_DIRECTORY = "lessons/";

    private static final String KEY_PREFIX = "lesson:";
    private static final String UNREADABLE = "unreadable";

    private final LessonStore store;

    LessonSource(LessonStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    @Override
    public KnowledgeKind kind() {
        return KnowledgeKind.LESSON;
    }

    @Override
    public Listing list() {
        var lessonFiles = new TreeMap<String, Path>();
        var scope = new StringBuilder();
        try (var files = Files.list(store.directoryPath())) {
            for (var file : files.sorted().toList()) {
                var name = file.getFileName().toString();
                var lessonId = LessonId.fromFileName(name);
                if (lessonId.isPresent()) {
                    lessonFiles.put(lessonId.get().value(), file);
                } else {
                    // The sidecar and the journal of the scope decide whether a lesson counts as verified.
                    scope.append(name).append('=').append(FileStamps.of(file)).append(';');
                }
            }
        } catch (NoSuchFileException _) {
            return new Listing(List.of(), List.of());
        } catch (IOException | UncheckedIOException _) {
            return new Listing(List.of(), List.of(notSearched(LINK_DIRECTORY, UNREADABLE)));
        }
        for (var lessonId : recorded()) {
            lessonFiles.putIfAbsent(lessonId.value(), store.store(lessonId));
        }
        var units = new ArrayList<Unit>();
        lessonFiles.forEach((lessonId, file) -> units.add(new Unit(lessonId, FileStamps.of(file) + '|' + scope)));
        return new Listing(units, List.of());
    }

    /** The lessons the sidecar records; none when it cannot be read, which every lesson then reports itself. */
    private Set<LessonId> recorded() {
        try {
            return store.recordedIds();
        } catch (StoreRefusal | UncheckedIOException _) {
            return Set.of();
        }
    }

    @Override
    public Reading read(Unit unit, Listing listing) {
        LessonResolution resolution;
        try {
            resolution = store.get(new LessonId(unit.key()));
        } catch (StoreRefusal | UncheckedIOException | JournalScope.SymbolicLinkRefusal _) {
            return unread(unit.key(), UNREADABLE);
        }
        return switch (resolution) {
            case LessonResolution.Found(_, Lesson lesson, _, StoreIntegrity integrity) ->
                searched(unit.key(), lesson, integrity);
            case LessonResolution.EmptyShell(_, Lesson lesson, _, StoreIntegrity integrity) ->
                searched(unit.key(), lesson, integrity);
            case LessonResolution.PresentUnreadable unreadable ->
                unread(unit.key(), unreadable.reason().wireName());
            case LessonResolution.Absent _, LessonResolution.DeletedOutOfBand _, LessonResolution.StoreTampered _,
                LessonResolution.Untracked _ -> unread(unit.key(), resolution.state().wireName());
        };
    }

    private static Reading searched(String lessonId, Lesson lesson, StoreIntegrity integrity) {
        if (integrity != StoreIntegrity.VERIFIED) {
            return unread(lessonId, integrity.code());
        }
        var frontMatter = lesson.frontMatter();
        var retired = frontMatter.retired();
        var status = retired == null ? frontMatter.status().wireName()
                : "%s (%s)".formatted(frontMatter.status().wireName(), retired.verdict().wireName());
        var into = retired == null ? null : retired.into();
        var entry = KnowledgeEntry.builder().key(key(lessonId)).kind(KnowledgeKind.LESSON).identifier(lessonId)
                .title(redacted(frontMatter.title())).status(status).text(redacted(lesson.body())).component(frontMatter.component())
                .at(lastWritten(frontMatter)).link(LINK_DIRECTORY + LessonStore.storePath(frontMatter.lessonId()))
                .successorKey(into == null ? null : key(into.value()))
                .trust(new KnowledgeEntry.Marked(frontMatter.derivedFromUntrusted())).build();
        return new Reading(List.of(entry), List.of(), 1);
    }

    /** A lesson is stored as it was submitted: what looks like a secret is masked before the index holds it. */
    private static String redacted(String text) {
        return SecretRedactor.redactText(text).orElse("");
    }

    private static Instant lastWritten(LessonFrontMatter frontMatter) {
        var revisions = frontMatter.revisions();
        return revisions.isEmpty() ? frontMatter.createdAt() : revisions.getLast().at();
    }

    private static String key(String lessonId) {
        return KEY_PREFIX + lessonId;
    }

    private static Reading unread(String lessonId, String reason) {
        return new Reading(List.of(), List.of(notSearched(lessonId, reason)), 0);
    }

    private static NotSearched notSearched(String source, String reason) {
        return NotSearched.builder().kind(KnowledgeKind.LESSON).source(source).reason(reason).partial(false).build();
    }
}
