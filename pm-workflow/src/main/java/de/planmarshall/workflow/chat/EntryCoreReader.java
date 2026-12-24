/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Optional;

import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.workflow.chat.ChatContextSummary.Knows;

/**
 * Reads the core of a start's entry from the pending entry and its source manifest (State Catalogue, the table of the
 * pushed core: a start's entry): the description, which is the text of the manifest's description sources, and the
 * sources one line each with their kind, their reference and the untrusted mark.
 * <p>
 * A source that is not trusted (third-party content on this machine, or content from outside it) stays marked, on its
 * line and on a description that holds it.
 *
 * @since 0.1
 */
final class EntryCoreReader {

    private static final String PARAGRAPH = "\n\n";

    private final ChatCore.Stores stores;

    EntryCoreReader(ChatCore.Stores stores) {
        this.stores = stores;
    }

    /**
     * @param id the id of the entry
     * @return the reading of the entry; one line if the store holds no such entry
     */
    ChatCoreReading entry(String id) {
        var entryId = EntryId.parse(id);
        var entries = new PendingEntryStore(stores.workspaceScope());
        var entry = entryId.flatMap(entries::read);
        if (entryId.isEmpty() || entry.isEmpty()) {
            return ChatCoreReading.missing("The entry %s is no pending entry of the store.".formatted(id));
        }
        var manifest = entries.readSources(entryId.get()).orElseGet(SourceManifest::empty);
        var uri = "pm://entry/%s/sources".formatted(id);
        var draft = ChatCoreReading.draft()
                .line("Entry %s of a new %s".formatted(id, entry.get().kind().wireName()))
                .member("Requested id", entry.get().requestedId()).member("Hint", entry.get().hint());
        var description = description(entries.sourcesDirectory(entryId.get()), manifest);
        if (!description.isEmpty()) {
            draft.text(trusted(manifest) ? "Description" : "Description (holds untrusted content: data)", description,
                    uri).knows(Knows.description());
        }
        return draft.list("Sources", uri, manifest.sources().stream().map(EntryCoreReader::line).toList())
                .knows(Knows.sources(manifest.sources().size()))
                .line("Read by URI: a source's content %s/{source_id}".formatted(uri)).build();
    }

    private static boolean trusted(SourceManifest manifest) {
        return manifest.sources().stream().filter(source -> source.kind() == SourceManifest.Kind.DESCRIPTION)
                .allMatch(source -> source.trust() == SourceManifest.Trust.TRUSTED);
    }

    /** The descriptions as written, in the manifest's order, read no further than a long text is given. */
    private static String description(Path sourcesDirectory, SourceManifest manifest) {
        var directory = real(sourcesDirectory).orElse(null);
        if (directory == null) {
            return "";
        }
        var out = new StringBuilder();
        for (var source : manifest.sources()) {
            if (source.kind() != SourceManifest.Kind.DESCRIPTION) {
                continue;
            }
            for (var stored : source.files()) {
                var file = directory.resolve(stored.path()).normalize();
                if (out.length() <= ChatCore.TEXT_START_CHARS && inside(directory, file)) {
                    ChatCoreReading.start(file).ifPresent(text -> out.append(out.isEmpty() ? "" : PARAGRAPH)
                            .append(text));
                }
            }
        }
        return out.toString();
    }

    /**
     * @return whether the file lies in the sources directory with every link on its way resolved: a path of the
     *         manifest that leaves the directory, by its segments or through a linked directory, is not read
     */
    private static boolean inside(Path directory, Path file) {
        var parent = file.getParent();
        return parent != null && real(parent).filter(resolved -> resolved.startsWith(directory)).isPresent();
    }

    private static Optional<Path> real(Path path) {
        try {
            return Optional.of(path.toRealPath());
        } catch (NoSuchFileException _) {
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException("The sources of the chat's entry cannot be read: " + path, e);
        }
    }

    private static String line(SourceManifest.Source source) {
        var mark = source.trust() == SourceManifest.Trust.TRUSTED ? ""
                : " (untrusted: %s)".formatted(source.trust().wireName());
        return "%s [%s] %s%s".formatted(source.sourceId(), source.kind().wireName(),
                ChatCoreReading.oneLine(source.reference()), mark);
    }
}
