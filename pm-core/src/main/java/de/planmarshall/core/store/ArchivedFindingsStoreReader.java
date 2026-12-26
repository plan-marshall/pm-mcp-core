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
import java.nio.file.DirectoryIteratorException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingCodec;
import de.planmarshall.core.spi.ArchivedFindingsReader;

/**
 * The adapter of {@link ArchivedFindingsReader} over {@code PLAN-CL-15}'s archive layout (Filesystem Layout § Plan &amp;
 * Epic Archives): the archived plan's directory {@code archive/<plan_id>/} holds the whole former plan directory, so
 * its findings ledger is {@code archive/<plan_id>/findings.jsonl}, read through the strict {@link FindingCodec} and the
 * versioned line reader ({@link JsonlStoreFile}).
 * <p>
 * A missing archive directory is an empty archive, never an unreadable one. An archive root that is a symbolic link, is
 * no directory or cannot be inspected or listed is named {@code archive} in the unreadable list; a plan directory that
 * is a symbolic link, cannot be inspected, whose ledger exists and cannot be read, or whose ledger holds a refused
 * line is named by its plan id and contributes no findings (never a partial history). An archive entry that is no
 * directory or whose name is outside the plan-id grammar (or is the reserved entry form) is no plan and is skipped.
 * <p>
 * The per-round record of {@code PLAN-CL-41} deliverable 5 has not landed yet, so the reader answers no round records;
 * a finding without a round record is listed by {@code SecurityHistory} with its fix commit stated as unknown. The
 * round-record half is owed to the plan that lands the record, whose member lies in the archived plan's machine store.
 *
 * @since 0.1
 */
public final class ArchivedFindingsStoreReader implements ArchivedFindingsReader {

    /** The name the archive root is reported under when it cannot be read. */
    public static final String ARCHIVE_NAME = "archive";

    private static final String FINDINGS_LEDGER = FindingLedger.FILE_NAME;
    static final long MAX_LEDGER_BYTES = 16L * 1024 * 1024;

    private final ProjectStore store;

    /**
     * @param store the project store that holds the archive directory
     * @throws NullPointerException if the store is {@code null}
     */
    public ArchivedFindingsStoreReader(ProjectStore store) {
        this.store = Objects.requireNonNull(store, "store");
    }

    @Override
    public Archive readArchive() {
        var archiveDirectory = store.directory(ProjectStore.Directory.ARCHIVE);
        var unreadable = new ArrayList<String>();
        var plans = new ArrayList<Plan>();
        for (var entry : entries(archiveDirectory, unreadable)) {
            readPlan(entry, unreadable).ifPresent(plans::add);
        }
        return new Archive(plans, unreadable);
    }

    private Optional<Plan> readPlan(Path entry, List<String> unreadable) {
        return readPlan(entry, unreadable, ArchivedFindingsStoreReader::attributesNoFollow);
    }

    Optional<Plan> readPlan(Path entry, List<String> unreadable, AttributeReader attributes) {
        var planId = entry.getFileName().toString();
        if (!LockKey.isIdentifier(planId) || EntryId.parse(planId).isPresent()) {
            return Optional.empty();
        }
        BasicFileAttributes read;
        try {
            read = attributes.read(entry);
        } catch (NoSuchFileException _) {
            return Optional.empty();
        } catch (IOException _) {
            unreadable.add(planId);
            return Optional.empty();
        }
        if (read.isSymbolicLink()) {
            unreadable.add(planId);
            return Optional.empty();
        }
        if (!read.isDirectory()) {
            return Optional.empty();
        }
        var findings = readFindings(planId, entry);
        if (findings.isEmpty()) {
            unreadable.add(planId);
            return Optional.empty();
        }
        return Optional.of(new Plan(planId, findings.get(), List.of()));
    }

    private static List<Path> entries(Path archiveDirectory, List<String> unreadable) {
        return entries(archiveDirectory, unreadable, ArchivedFindingsStoreReader::attributesNoFollow,
                ArchivedFindingsStoreReader::listDirectory);
    }

    static List<Path> entries(Path archiveDirectory, List<String> unreadable, AttributeReader attributes,
            DirectoryLister lister) {
        BasicFileAttributes read;
        try {
            read = attributes.read(archiveDirectory);
        } catch (NoSuchFileException _) {
            return List.of();
        } catch (IOException _) {
            unreadable.add(ARCHIVE_NAME);
            return List.of();
        }
        if (read.isSymbolicLink() || !read.isDirectory()) {
            unreadable.add(ARCHIVE_NAME);
            return List.of();
        }
        try {
            return lister.list(archiveDirectory);
        } catch (NoSuchFileException _) {
            return List.of();
        } catch (IOException | DirectoryIteratorException _) {
            unreadable.add(ARCHIVE_NAME);
            return List.of();
        }
    }

    private static BasicFileAttributes attributesNoFollow(Path path) throws IOException {
        return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    }

    private static List<Path> listDirectory(Path directory) throws IOException {
        try (var stream = Files.newDirectoryStream(directory)) {
            var entries = new ArrayList<Path>();
            for (var entry : stream) {
                entries.add(entry);
            }
            entries.sort(Comparator.comparing(entry -> entry.getFileName().toString()));
            return entries;
        }
    }

    private Optional<List<Finding>> readFindings(String planId, Path planDirectory) {
        var ledger = planDirectory.resolve(FINDINGS_LEDGER);
        var lockKey = LockKey.plan(store.base(), store.projectId(), planId);
        try {
            var attributes = attributesNoFollow(ledger);
            if (!attributes.isRegularFile() || attributes.size() > MAX_LEDGER_BYTES) {
                return Optional.empty();
            }
            byte[] bytes;
            try (var stream = Files.newInputStream(ledger, LinkOption.NOFOLLOW_LINKS)) {
                bytes = stream.readNBytes((int) Math.min(MAX_LEDGER_BYTES + 1, Integer.MAX_VALUE));
            }
            if (bytes.length > MAX_LEDGER_BYTES) {
                return Optional.empty();
            }
            var lines = new JsonlStoreFile(ledger, lockKey).parse(bytes);
            if (lines.tornTailOffset() != null) {
                return Optional.empty();
            }
            var entries = lines.decode(Finding.FORMAT_VERSION, content -> decode(ledger, content));
            var findings = new ArrayList<Finding>(entries.size());
            for (var entry : entries) {
                if (entry instanceof JsonlStoreFile.Accepted<Finding> accepted) {
                    findings.add(accepted.value());
                } else {
                    return Optional.empty();
                }
            }
            return Optional.of(List.copyOf(findings));
        } catch (NoSuchFileException _) {
            return Optional.of(List.of());
        } catch (IOException | UncheckedIOException _) {
            return Optional.empty();
        }
    }

    @FunctionalInterface
    interface AttributeReader {
        BasicFileAttributes read(Path path) throws IOException;
    }

    @FunctionalInterface
    interface DirectoryLister {
        List<Path> list(Path directory) throws IOException;
    }

    /**
     * Reads one line of a findings ledger.
     *
     * @throws StoreRefusal if the line is no finding record
     */
    static Finding decode(Path ledger, byte[] bytes) {
        try {
            return FindingCodec.read(bytes);
        } catch (IllegalArgumentException e) {
            throw StoreRefusal.unreadable(ledger, Finding.FORMAT_VERSION, e.getMessage(), e);
        }
    }
}
