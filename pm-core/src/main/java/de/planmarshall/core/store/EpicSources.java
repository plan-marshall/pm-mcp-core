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
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;

/**
 * The sources of an epic in its git-tracked ledger, {@code sources/} beside {@code epic.json} in the epic's ledger
 * directory of the shared epic worktree (Filesystem Layout § The Source Directory; Store Schemas § Epic Header): the
 * copy of the entry's source directory the epic's creation makes, and the reader that gives adoption and every
 * decomposition the sources from the ledger.
 * <p>
 * The ledger directory is the one {@link EpicLedgerResolver} answers; this type derives no path of its own beyond the
 * name {@code sources} below it. The copy is no journaled store: like every file of the ledger its integrity is its git
 * history, and it is written under the epic lock, which the caller of {@link PendingEntryCreation#move} holds for the
 * epic's scope transaction. The copy is written file by file and its manifest last, so a ledger that holds a manifest
 * holds every file the manifest names; a copy a crash cut off is completed by its repetition, which keeps a file that
 * is there with the same content and refuses one that differs. The sources are never changed after the creation.
 *
 * @since 0.1
 */
public final class EpicSources {

    /** The name of the source directory inside the epic's ledger directory. */
    public static final String DIRECTORY_NAME = "sources";

    private static final String STAGED = ".sources-staged.tmp";

    private final Path ledgerDirectory;

    /**
     * @param ledgerDirectory the epic's ledger directory, as {@link EpicLedgerResolver#ledgerDirectory} answers it
     */
    public EpicSources(Path ledgerDirectory) {
        this.ledgerDirectory = Objects.requireNonNull(ledgerDirectory, "ledgerDirectory").toAbsolutePath().normalize();
    }

    /** @return the source directory of the ledger, absolute and normalized; it need not exist */
    public Path directory() {
        return ledgerDirectory.resolve(DIRECTORY_NAME);
    }

    /**
     * Reads the sources of the ledger and verifies them: every file the manifest names against its size and SHA-256,
     * and the directory against the manifest, so a file no manifest entry names and a link are refused as the
     * creation refuses them.
     *
     * @return the manifest of the ledger's sources; empty if the ledger holds none
     * @throws StoreRefusal         if the source directory is a link or no directory, the manifest is unreadable, a
     *                              file differs from its manifest entry, is a link or no regular file, or the
     *                              directory holds a file no manifest entry names
     * @throws UncheckedIOException if the directory cannot be read
     */
    public Optional<SourceManifest> read() {
        var directory = directory();
        // Before the manifest is looked for: a link is refused whatever its target holds
        requireNoLink(directory);
        if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)
                && !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw StoreRefusal.unreadable(directory, SourceManifest.FORMAT_VERSION,
                    "the source directory of the epic ledger is no directory", null);
        }
        var file = directory.resolve(SourceManifestCodec.FILE_NAME);
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        var manifest = SourceManifestCodec.read(file, readRegular(file));
        PendingEntryCreation.requireOnlyManifestFiles(directory, manifest);
        for (var source : manifest.sources()) {
            for (var stored : source.files()) {
                PendingEntryCreation.verified(directory, stored);
            }
        }
        return Optional.of(manifest);
    }

    /**
     * Reads one file of the ledger's sources, verified against its manifest entry.
     *
     * @param stored a file the manifest of {@link #read()} names
     * @return the content of the file
     * @throws StoreRefusal if the file differs from its manifest entry, is a link or no regular file
     */
    public byte[] content(SourceFile stored) {
        return PendingEntryCreation.verified(directory(), Objects.requireNonNull(stored, "stored"));
    }

    /**
     * The source list of the epic header for a manifest (Store Schemas § Epic Header, {@code sources[]}): per source
     * its id, its kind, its reference and one digest. The reference is {@code null} for a description and the local
     * changes, as the header's schema says. The digest of a source is the SHA-256 over one line per file,
     * {@code <sha256>  <path>} ended by a line feed, in the order of the paths: one rule for a source of one file and
     * of many, so the header's digest changes with any file's content, name or presence (ADR core-store/152).
     *
     * @param manifest a source manifest
     * @return the header's sources, in the order of the manifest
     * @throws IllegalArgumentException if a source is the staged section of an epic's queue row, which starts a plan
     *                                  and never an epic
     */
    public static List<EpicHeader.Source> headerSources(SourceManifest manifest) {
        Objects.requireNonNull(manifest, "manifest");
        return manifest.sources().stream().map(EpicSources::headerSource).toList();
    }

    private static EpicHeader.Source headerSource(Source source) {
        var kind = switch (source.kind()) {
            case DESCRIPTION -> EpicHeader.SourceKind.DESCRIPTION;
            case DOCUMENTS -> EpicHeader.SourceKind.DOCUMENTS;
            case ISSUE -> EpicHeader.SourceKind.ISSUE;
            case PR -> EpicHeader.SourceKind.PR;
            case LESSON -> EpicHeader.SourceKind.LESSON;
            case LOCAL_CHANGES -> EpicHeader.SourceKind.LOCAL_CHANGES;
            case EPIC_ROW -> throw new IllegalArgumentException(
                    "The source '%s' is an epic's queue row, which starts a plan and no epic".formatted(
                            source.sourceId()));
        };
        var reference = kind == EpicHeader.SourceKind.DESCRIPTION || kind == EpicHeader.SourceKind.LOCAL_CHANGES
                ? null
                : source.reference();
        var lines = new StringBuilder();
        source.files().stream()
                .sorted(Comparator.comparing(SourceFile::path))
                .forEach(file -> lines.append(file.sha256()).append("  ").append(file.path()).append('\n'));
        var digest = StoreDigest.of(lines.toString().getBytes(StandardCharsets.UTF_8)).sha256();
        return new EpicHeader.Source(source.sourceId(), kind, reference, digest);
    }

    /**
     * Checks, writing nothing, that the copy can be made: every file of the entry verifies against the manifest, and
     * the ledger's source directory, where it exists, is no link and holds no link, no file the manifest does not
     * name and no file or manifest of another content. The creation asks this before it stages a store of the epic's
     * machine scope, so a ledger that refuses leaves that scope untouched.
     *
     * @param sourceDirectory the entry's source directory
     * @param manifest        its manifest
     * @throws StoreRefusal as {@link #copy(Path, SourceManifest)} refuses
     */
    void check(Path sourceDirectory, SourceManifest manifest) {
        var directory = directory();
        requireNoLink(directory);
        var present = Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS);
        if (present) {
            PendingEntryCreation.requireOnlyManifestFiles(directory, manifest);
        }
        for (var source : manifest.sources()) {
            for (var stored : source.files()) {
                var content = PendingEntryCreation.verified(sourceDirectory, stored);
                if (present) {
                    requireSameOrAbsent(directory, stored.path(), content);
                }
            }
        }
        if (present) {
            requireSameOrAbsent(directory, SourceManifestCodec.FILE_NAME, SourceManifestCodec.write(manifest));
        }
    }

    /** Refuses a file of the ledger that is there with another content than the copy would write. */
    private static void requireSameOrAbsent(Path directory, String relativePath, byte[] content) {
        var file = directory.resolve(relativePath).normalize();
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try {
            if (!file.startsWith(directory) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                    || !file.toRealPath().startsWith(directory.toRealPath())
                    || !Arrays.equals(content, readRegular(file))) {
                throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                        "the ledger holds '%s' with another content than the entry's source".formatted(
                                relativePath), null);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The source '%s' of the epic ledger cannot be read".formatted(
                    relativePath), e);
        }
    }

    /**
     * Copies an entry's source directory into the ledger: every file verified against the manifest before it is
     * written, the manifest last, and every directory a file was written into forced to the disk before the copy
     * returns, with every directory above the ledger directory that this process can open, so the caller removes
     * the entry only after the copy is durable. The caller holds the epic lock.
     * <p>
     * A file that is in the ledger already with the content the manifest names is kept, so a copy a crash cut off is
     * completed by its repetition; a file that is there with another content, a file of the ledger's source directory
     * the manifest does not name, and a link there refuse the copy and write nothing further.
     *
     * @param sourceDirectory the entry's source directory
     * @param manifest        its manifest
     * @return the number of files the manifest names, each now in the ledger
     * @throws StoreRefusal         if a file of the entry differs from its manifest entry, or the ledger's source
     *                              directory holds a link, a file the manifest does not name, or a file or a manifest
     *                              of another content
     * @throws UncheckedIOException if the ledger cannot be written
     */
    int copy(Path sourceDirectory, SourceManifest manifest) {
        var directory = directory();
        requireNoLink(directory);
        var written = new LinkedHashSet<Path>();
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException("The source directory of the epic ledger cannot be created: " + directory,
                    e);
        }
        PendingEntryCreation.requireOnlyManifestFiles(directory, manifest);
        // Every file is verified before the first is written: a file that differs refuses with nothing placed
        var verified = new LinkedHashMap<String, byte[]>();
        for (var source : manifest.sources()) {
            for (var stored : source.files()) {
                verified.put(stored.path(), PendingEntryCreation.verified(sourceDirectory, stored));
            }
        }
        // The source directory, which may hold no file of its own, and the ledger directory, which holds the entry of
        // the source directory and of the staged name
        written.add(directory);
        written.add(ledgerDirectory);
        verified.forEach((path, content) -> place(directory, path, content, written));
        place(directory, SourceManifestCodec.FILE_NAME, SourceManifestCodec.write(manifest), written);
        force(written);
        forceAbove(ledgerDirectory);
        return verified.size();
    }

    /**
     * Writes one file of the copy, or keeps the one that is there with the same content. The file is staged beside the
     * source directory, in the ledger directory, and renamed into place: the staged name lies outside the source
     * directory, so no stored path can equal it, and a file of the copy is there whole or not at all.
     */
    private void place(Path directory, String relativePath, byte[] content, Set<Path> written) {
        var file = directory.resolve(relativePath).normalize();
        if (!file.startsWith(directory)) {
            throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                    "the source path '%s' leaves the source directory of the ledger".formatted(relativePath), null);
        }
        // The directory of the file and every directory above it up to the source directory: a file an earlier,
        // cut-off copy placed is kept below, and its directory may never have been forced
        for (var parent = file.getParent(); parent.startsWith(directory); parent = parent.getParent()) {
            written.add(parent);
        }
        try {
            if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                        || !file.toRealPath().startsWith(directory.toRealPath())
                        || !Arrays.equals(content, readRegular(file))) {
                    throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                            "the ledger holds '%s' with another content than the entry's source".formatted(
                                    relativePath), null);
                }
                return;
            }
            Files.createDirectories(file.getParent());
            if (!file.getParent().toRealPath().startsWith(directory.toRealPath())) {
                throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                        "the source path '%s' passes through a symbolic link of the ledger".formatted(relativePath),
                        null);
            }
            var staged = ledgerDirectory.resolve(STAGED);
            // Never through a link of that name, which a checkout of the ledger could carry: the name is removed and
            // created anew, and the content is forced to the disk before the rename makes it the file
            Files.deleteIfExists(staged);
            try (var channel = FileChannel.open(staged, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                var buffer = ByteBuffer.wrap(content);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }
            Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("The source '%s' cannot be written into the epic ledger".formatted(
                    relativePath), e);
        }
    }

    /** Forces the directories the copy wrote into, so their new entries outlast a stop of the host. */
    private static void force(Set<Path> directories) {
        for (var directory : directories) {
            try {
                SyncedFiles.forceDirectory(directory);
            } catch (IOException e) {
                throw new UncheckedIOException("The directory of the epic ledger cannot be forced: " + directory, e);
            }
        }
    }

    /**
     * Forces every directory above the ledger directory, up to the root of the file system. This copy or an earlier,
     * cut-off one may have created any of them, and nothing here knows which of them was durable before; a directory
     * this process cannot open it did not create, so the walk ends there.
     */
    private static void forceAbove(Path ledgerDirectory) {
        for (var above = ledgerDirectory.getParent(); above != null; above = above.getParent()) {
            try {
                SyncedFiles.forceDirectory(above);
            } catch (IOException _) {
                return;
            }
        }
    }

    private static void requireNoLink(Path directory) {
        if (Files.isSymbolicLink(directory)) {
            throw StoreRefusal.unreadable(directory, SourceManifest.FORMAT_VERSION,
                    "the source directory of the epic ledger is a symbolic link", null);
        }
    }

    private static byte[] readRegular(Path file) {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw StoreRefusal.unreadable(file, SourceManifest.FORMAT_VERSION,
                    "the file of the epic ledger's sources is no regular file", null);
        }
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("The file of the epic ledger's sources cannot be read: " + file, e);
        }
    }
}
