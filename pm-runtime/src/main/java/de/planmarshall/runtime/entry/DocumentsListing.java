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
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

import de.planmarshall.runtime.entry.DocumentsCheck.Root;
import de.planmarshall.runtime.entry.DocumentsCheck.Roots;
import de.planmarshall.runtime.entry.LoopbackOnly.Act;
import de.planmarshall.runtime.entry.LoopbackOnly.Origin;

/**
 * The listing of files the web app picks documents from (State Catalogue § Documents as a Source): one directory of
 * the checkout or of the operator's home directory, confined to that root. The listing is a file operation and opens
 * no connection.
 * <p>
 * The listing is loopback-only ({@link LoopbackOnly}): it is answered for the terminal client and the loopback
 * listener and refused {@code loopback_only} for a device on the network, for the checkout as for the home directory.
 * A directory is listed where its real path lies inside the root, so a link cannot lead a listing out of it; an entry
 * whose real path leaves the root is not listed.
 *
 * @since 0.1
 */
@UtilityClass
public class DocumentsListing {

    /**
     * One entry of a listed directory.
     *
     * @param name      the name of the entry
     * @param directory whether the entry is a directory
     * @param size      the size of a file, in bytes; 0 for a directory
     * @since 0.1
     */
    public record Entry(String name, boolean directory, long size) {

        /** @throws NullPointerException if the name is {@code null} */
        public Entry {
            Objects.requireNonNull(name, "name");
        }
    }

    /**
     * The answer of a listing.
     *
     * @since 0.1
     */
    public sealed interface Listing permits Listed, Refused {
    }

    /**
     * The entries of the directory, directories first, each group by name.
     *
     * @param entries the entries
     * @since 0.1
     */
    public record Listed(List<Entry> entries) implements Listing {

        /** @throws NullPointerException if the entries are {@code null} */
        public Listed {
            entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
        }
    }

    /**
     * The listing is refused.
     *
     * @param cause {@code loopback_only}, {@code not_found}, {@code not_readable} or {@code outside_allowed}
     * @since 0.1
     */
    public record Refused(String cause) implements Listing {

        /** @throws NullPointerException if the cause is {@code null} */
        public Refused {
            Objects.requireNonNull(cause, "cause");
        }
    }

    /**
     * Lists one directory of a root.
     *
     * @param roots     the checkout and the home directory
     * @param root      the root the directory lies in
     * @param directory the directory below the root, its names joined with {@code /}; empty for the root itself
     * @param origin    where the request came from
     * @return the entries, or the refusal
     */
    public static Listing list(Roots roots, Root root, String directory, Origin origin) {
        Objects.requireNonNull(roots, "roots");
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(directory, "directory");
        Objects.requireNonNull(origin, "origin");
        if (!LoopbackOnly.admits(Act.FILE_LISTING, origin)) {
            return new Refused(LoopbackOnly.REFUSAL);
        }
        var base = root == Root.CHECKOUT ? roots.checkout() : roots.home();
        var named = base.resolve(directory).normalize();
        if (!named.startsWith(base)) {
            return new Refused(DocumentsCheck.OUTSIDE_ALLOWED);
        }
        if (!Files.isDirectory(named)) {
            return new Refused(DocumentsCheck.NOT_FOUND);
        }
        try {
            var realBase = base.toRealPath();
            var real = named.toRealPath();
            if (!real.startsWith(realBase)) {
                return new Refused(DocumentsCheck.OUTSIDE_ALLOWED);
            }
            return new Listed(entries(real, realBase));
        } catch (IOException _) {
            return new Refused(DocumentsCheck.NOT_READABLE);
        }
    }

    private static List<Entry> entries(Path directory, Path realBase) throws IOException {
        var entries = new ArrayList<Entry>();
        try (var children = Files.list(directory)) {
            for (var child : children.toList()) {
                if (Files.isSymbolicLink(child) && !inside(child, realBase)) {
                    continue;
                }
                if (Files.isDirectory(child)) {
                    entries.add(new Entry(child.getFileName().toString(), true, 0));
                } else if (Files.isRegularFile(child)) {
                    entries.add(new Entry(child.getFileName().toString(), false, Files.size(child)));
                }
            }
        }
        entries.sort(Comparator.comparing((Entry entry) -> !entry.directory()).thenComparing(Entry::name));
        return entries;
    }

    private static boolean inside(Path link, Path realBase) {
        try {
            return link.toRealPath().startsWith(realBase);
        } catch (IOException _) {
            return false;
        }
    }
}
