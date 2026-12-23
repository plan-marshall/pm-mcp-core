/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.entry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The check of the documents an operator picked as a source (State Catalogue § Documents as a Source,
 * {@code source-documents.check}): each file is a regular file, readable, within the compiled bounds of size and
 * count, and no link is followed out of a chosen directory. A pick names files, or one directory with its tree, of the
 * checkout or of the operator's home directory.
 * <p>
 * The check decides over the real path of what was picked, never over its name: a picked file that is a link is
 * followed and checked where it leads, and a link inside a chosen directory is followed only while it stays inside that
 * directory. A pick lies in the checkout when every document of it does, and in the home directory otherwise; a
 * document in neither is refused. The stored path of a document is its path below that root, so a directory keeps its
 * tree and two documents of one pick never share a stored path; a link of a chosen directory is stored under its own
 * name, so a pick lies in the checkout only when those names do as well. A refused pick names every refused path with its
 * cause, and the caller stores nothing of it. The check reads no content: {@link DocumentsIntake} reads each file once,
 * when it stores it, and checks the bound of the size again on what it read.
 *
 * @since 0.1
 */
@UtilityClass
public class DocumentsCheck {

    /** The most documents one pick stores, a compiled bound. */
    public static final int MAX_DOCUMENTS = 256;

    /**
     * The most entries of a chosen directory's tree the check visits, a compiled bound: directories, links and files
     * together. A tree over it is refused as {@code too_large}, so a tree of empty directories or of links that leave
     * it costs no more to refuse than this.
     */
    public static final int MAX_VISITED_ENTRIES = 16 * MAX_DOCUMENTS;

    /** The largest document a pick stores, in bytes, a compiled bound: 16 MiB. */
    public static final long MAX_DOCUMENT_BYTES = 16L * 1024 * 1024;

    /** The refusal of a path that does not exist, and of a chosen directory that holds no file. */
    public static final String NOT_FOUND = "not_found";

    /** The refusal of what is no regular file, is not readable, or cannot be stored under its name. */
    public static final String NOT_READABLE = "not_readable";

    /** The refusal of a document over the bound of the size, and of a pick over the bound of the count. */
    public static final String TOO_LARGE = "too_large";

    /** The refusal of a path outside the two roots, and of a link that leaves the chosen directory. */
    public static final String OUTSIDE_ALLOWED = "outside_allowed";

    /**
     * The two roots a pick is confined to.
     *
     * @param checkout the primary checkout of the project
     * @param home     the operator's home directory
     * @since 0.1
     */
    public record Roots(Path checkout, Path home) {

        /** @throws NullPointerException if a component is {@code null} */
        public Roots {
            checkout = Objects.requireNonNull(checkout, "checkout").toAbsolutePath().normalize();
            home = Objects.requireNonNull(home, "home").toAbsolutePath().normalize();
        }
    }

    /**
     * The root a pick lies in.
     *
     * @since 0.1
     */
    public enum Root {
        /** The primary checkout of the project. */
        CHECKOUT("checkout"),
        /** The operator's home directory, outside the checkout. */
        HOME("home");

        private final String wireName;

        Root(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the root in the origin of a stored source */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * What the operator picked.
     *
     * @param paths    the picked paths, files or one directory; a relative path is resolved against the checkout
     * @param byOthers whether the operator marked the documents as written by others
     * @since 0.1
     */
    public record Pick(List<Path> paths, boolean byOthers) {

        /**
         * @throws NullPointerException     if the paths or one of them is {@code null}
         * @throws IllegalArgumentException if no path is picked
         */
        public Pick {
            paths = List.copyOf(Objects.requireNonNull(paths, "paths"));
            if (paths.isEmpty()) {
                throw new IllegalArgumentException("A pick names at least one path");
            }
        }
    }

    /**
     * One checked document.
     *
     * @param file         the real path of the file
     * @param storedPath   the path the document is stored under below {@code documents/<n>/}, its path below the
     *                     pick's root, its names joined with {@code /}
     * @param size         the size of the file when it was checked, in bytes
     * @param checkoutPath the path of the file below the checkout, its names joined with {@code /}; {@code null} for
     *                     a file outside the checkout, which git cannot track there
     * @since 0.1
     */
    @Builder
    public record Document(Path file, String storedPath, long size, @Nullable String checkoutPath) {

        /** @throws NullPointerException if the file or the stored path is {@code null} */
        public Document {
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(storedPath, "storedPath");
        }
    }

    /**
     * One refused path of a pick.
     *
     * @param path  the refused path, as it was picked or found in the chosen directory
     * @param cause the cause: {@code not_found}, {@code not_readable}, {@code too_large} or {@code outside_allowed}
     * @since 0.1
     */
    public record Refusal(String path, String cause) {

        /** @throws NullPointerException if a component is {@code null} */
        public Refusal {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(cause, "cause");
        }
    }

    /**
     * The answer of a check.
     *
     * @since 0.1
     */
    public sealed interface Checked permits Admitted, Refused {
    }

    /**
     * Every document of the pick passed.
     *
     * @param root      the root the pick lies in
     * @param documents the documents, in the order of their stored paths
     * @param byOthers  whether the operator marked them as written by others
     * @since 0.1
     */
    public record Admitted(Root root, List<Document> documents, boolean byOthers) implements Checked {

        /** @throws NullPointerException if a component is {@code null} */
        public Admitted {
            Objects.requireNonNull(root, "root");
            documents = List.copyOf(Objects.requireNonNull(documents, "documents"));
        }
    }

    /**
     * The pick is refused; nothing of it is stored.
     *
     * @param refusals the refused paths with their causes, at least one
     * @since 0.1
     */
    public record Refused(List<Refusal> refusals) implements Checked {

        /** @throws NullPointerException if the refusals are {@code null} */
        public Refused {
            refusals = List.copyOf(Objects.requireNonNull(refusals, "refusals"));
        }
    }

    /**
     * One candidate of the pick: the real file, the path it is stored under, which for a link inside a chosen
     * directory is the link's own, and the path it was named by.
     */
    private record Candidate(Path real, Path stored, String named) {
    }

    /**
     * Checks a pick.
     *
     * @param roots the checkout and the home directory
     * @param pick  what the operator picked
     * @return the checked documents, or every refused path with its cause
     */
    public static Checked check(Roots roots, Pick pick) {
        Objects.requireNonNull(roots, "roots");
        Objects.requireNonNull(pick, "pick");
        var refusals = new ArrayList<Refusal>();
        var checkout = realOrSelf(roots.checkout());
        var home = realOrSelf(roots.home());
        var candidates = new ArrayList<Candidate>();
        var single = pick.paths().size() == 1;
        for (var picked : pick.paths()) {
            var path = roots.checkout().resolve(picked).normalize();
            gather(path, single, checkout, home, candidates, refusals);
        }
        if (candidates.size() > MAX_DOCUMENTS) {
            refusals.add(new Refusal(pick.paths().getFirst().toString(), TOO_LARGE));
        }
        var documents = new ArrayList<Document>();
        // The root holds the files and the names they are stored under: a link of the chosen directory keeps its own
        // name, which lies outside the checkout where the directory does
        var inCheckout = candidates.stream().allMatch(
                candidate -> candidate.real().startsWith(checkout) && candidate.stored().startsWith(checkout));
        var root = inCheckout ? checkout : home;
        for (var candidate : candidates) {
            examine(candidate, root, checkout, documents, refusals);
        }
        if (!refusals.isEmpty()) {
            return new Refused(refusals);
        }
        documents.sort(Comparator.comparing(Document::storedPath));
        return new Admitted(inCheckout ? Root.CHECKOUT : Root.HOME, documents, pick.byOthers());
    }

    /**
     * Gathers the files one picked path stands for: the file itself, or the files of the one chosen directory. A path
     * outside both roots, a path that does not exist and a directory among several picked paths are refused here.
     */
    private static void gather(Path path, boolean single, Path checkout, Path home, List<Candidate> candidates,
            List<Refusal> refusals) {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            refusals.add(new Refusal(path.toString(), NOT_FOUND));
            return;
        }
        Path real;
        try {
            real = path.toRealPath();
        } catch (IOException _) {
            refusals.add(new Refusal(path.toString(), NOT_READABLE));
            return;
        }
        if (!real.startsWith(checkout) && !real.startsWith(home)) {
            refusals.add(new Refusal(path.toString(), OUTSIDE_ALLOWED));
            return;
        }
        if (!Files.isDirectory(real, LinkOption.NOFOLLOW_LINKS)) {
            candidates.add(new Candidate(real, real, path.toString()));
            return;
        }
        if (!single) {
            refusals.add(new Refusal(path.toString(), NOT_READABLE));
            return;
        }
        gatherDirectory(real, candidates, refusals);
    }

    /**
     * Gathers the files of the chosen directory with its tree. A link is followed only while it stays inside the
     * directory: a link that leaves it is refused, a link to a directory inside it is not walked a second time.
     */
    private static void gatherDirectory(Path directory, List<Candidate> candidates, List<Refusal> refusals) {
        var before = candidates.size();
        var visited = 0;
        try (var walk = Files.walk(directory)) {
            var entries = walk.iterator();
            // The walk ends one file over the bound of the documents and one entry over the bound of the visits: a
            // tree of any size, of empty directories or of links that leave it as well, costs no more to refuse
            while (entries.hasNext() && candidates.size() - before <= MAX_DOCUMENTS) {
                var entry = entries.next();
                if (++visited > MAX_VISITED_ENTRIES) {
                    refusals.add(new Refusal(directory.toString(), TOO_LARGE));
                    return;
                }
                gatherEntry(entry, directory, candidates, refusals);
            }
        } catch (IOException | UncheckedIOException _) {
            refusals.add(new Refusal(directory.toString(), NOT_READABLE));
            return;
        }
        if (candidates.size() == before && refusals.isEmpty()) {
            refusals.add(new Refusal(directory.toString(), NOT_FOUND));
        }
    }

    /** Gathers one entry of the chosen directory's tree: a file, or a link that stays inside the directory. */
    private static void gatherEntry(Path entry, Path directory, List<Candidate> candidates, List<Refusal> refusals)
            throws IOException {
        if (Files.isSymbolicLink(entry)) {
            var target = entry.toRealPath();
            if (!target.startsWith(directory)) {
                refusals.add(new Refusal(entry.toString(), OUTSIDE_ALLOWED));
            } else if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
                candidates.add(new Candidate(target, entry, entry.toString()));
            }
        } else if (!Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
            candidates.add(new Candidate(entry, entry, entry.toString()));
        }
    }

    /** Checks one candidate: a regular file, readable, within the bound of the size. */
    private static void examine(Candidate candidate, Path root, Path checkout, List<Document> documents,
            List<Refusal> refusals) {
        var file = candidate.real();
        if (!file.startsWith(root) || !candidate.stored().startsWith(root)) {
            // A pick of both roots where the checkout lies outside the home directory: one root holds it not
            refusals.add(new Refusal(candidate.named(), OUTSIDE_ALLOWED));
            return;
        }
        if (!Files.isRegularFile(file) || !Files.isReadable(file)) {
            refusals.add(new Refusal(candidate.named(), NOT_READABLE));
            return;
        }
        long size;
        try {
            size = Files.size(file);
        } catch (IOException _) {
            refusals.add(new Refusal(candidate.named(), NOT_READABLE));
            return;
        }
        if (size > MAX_DOCUMENT_BYTES) {
            refusals.add(new Refusal(candidate.named(), TOO_LARGE));
            return;
        }
        documents.add(new Document(file, slashPath(root, candidate.stored()), size,
                file.startsWith(checkout) ? slashPath(checkout, file) : null));
    }

    private static Path realOrSelf(Path directory) {
        try {
            return directory.toRealPath();
        } catch (IOException _) {
            return directory;
        }
    }

    /** @return the path of a file below a base directory, its names joined with {@code /} */
    static String slashPath(Path base, Path file) {
        return StreamSupport.stream(base.relativize(file).spliterator(), false)
                .map(Path::toString)
                .collect(Collectors.joining("/"));
    }
}
