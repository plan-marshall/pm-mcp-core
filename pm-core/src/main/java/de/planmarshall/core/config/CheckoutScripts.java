/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.channels.Channels;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * The digests a {@link ConsentKind#RUN_CHECKOUT_SCRIPTS run_checkout_scripts} consent is keyed by (Store Schemas §
 * Consent Before Acting): before the consent state is reached, every script the state would run is digested from the
 * checkout, and the remembered entry is passed only while it lists each of them with that digest.
 * <p>
 * The digests come from the checkout and change nothing. A script is read as the regular file it is, at its
 * repository-relative path, and the path is checked without following a link: a symbolic link between the checkout root
 * and the script, a path that leaves the checkout, an absent file and a directory are refused rather than digested, so no
 * consent ever covers a file outside the checkout. The digest itself is read through directory handles opened from the
 * checkout root ({@link java.nio.file.SecureDirectoryStream}): each component is opened relative to its parent with
 * {@code NOFOLLOW_LINKS}, and the script with the same option on the parent handle, so no component of the read can be a
 * symbolic link and no directory can be exchanged for a link between opening it and reading below it. The up-front check
 * names the path; the handles make the read itself link-free. A file system whose provider offers no secure traversal is
 * refused rather than read by path, because the check and the read would otherwise be two different lookups. The script's
 * type is read through the same parent handle before the open and again through that handle after it, so a directory, an
 * absent entry, a FIFO or a device that stands at the name is refused before it is read. Java offers no non-blocking open
 * for a file channel, so the second read narrows the window between the check and the open instead of removing it: a FIFO
 * swapped in during that window is not prevented from blocking the open. The second read looks at the name through the
 * parent handle, not at the opened channel, so a regular file swapped for another regular file after that read is not
 * seen by it; a script deleted between the path check and the open is refused as no regular file
 * (`NoSuchFileException` mapped to that refusal), the refusal an absent entry gets. The recorded path is spelled with
 * {@code /} on every platform.
 *
 * @since 0.1
 */
@UtilityClass
public final class CheckoutScripts {

    /**
     * Digests the scripts a {@code run_checkout_scripts} state would run.
     *
     * @param checkoutRoot the root of the checkout
     * @param scriptPaths  the scripts, relative to the root, in the order the state names them
     * @return one {@link ConsentScript} per path, in the same order
     * @throws NullPointerException     if an argument or a path is {@code null}
     * @throws IllegalArgumentException if a path is not relative, leaves the checkout, names no script or repeats
     *                                  another path, names no regular file, reaches it through a symbolic link, or the
     *                                  file system offers no secure directory traversal
     * @throws UncheckedIOException     if a script exists and cannot be read
     */
    public static List<ConsentScript> digest(Path checkoutRoot, List<String> scriptPaths) {
        Objects.requireNonNull(checkoutRoot, "checkoutRoot");
        Objects.requireNonNull(scriptPaths, "scriptPaths");
        var root = checkoutRoot.toAbsolutePath().normalize();
        var seen = new HashSet<String>();
        var digests = new ArrayList<ConsentScript>(scriptPaths.size());
        for (var scriptPath : scriptPaths) {
            var script = resolve(root, scriptPath);
            if (!seen.add(script.path())) {
                throw new IllegalArgumentException(
                        "A consent names each checkout script once: " + script.path());
            }
            digests.add(script);
        }
        return List.copyOf(digests);
    }

    private static ConsentScript resolve(Path root, String scriptPath) {
        var given = Objects.requireNonNull(scriptPath, "scriptPath");
        if (given.isEmpty() || Path.of(given).isAbsolute()) {
            throw new IllegalArgumentException("A checkout script is named relative to the checkout: " + given);
        }
        var path = Path.of(given).normalize();
        if (path.toString().isEmpty() || ".".equals(path.toString()) || path.startsWith("..")) {
            throw new IllegalArgumentException("A checkout script lies inside the checkout: " + given);
        }
        var file = root.resolve(path).normalize();
        if (!file.startsWith(root) || file.equals(root)) {
            throw new IllegalArgumentException("A checkout script lies inside the checkout: " + given);
        }
        requireNoSymbolicLink(root, path);
        try {
            return new ConsentScript(portable(path), sha256(root, path));
        } catch (NoSuchFileException | NotDirectoryException e) {
            throw new IllegalArgumentException("A checkout script is a regular file: " + given, e);
        } catch (IOException e) {
            throw new UncheckedIOException("A checkout script cannot be read: " + given, e);
        }
    }

    /** Refuses a symbolic link anywhere between the checkout root and the script. */
    private static void requireNoSymbolicLink(Path root, Path relative) {
        var current = root;
        for (var component : relative) {
            current = current.resolve(component);
            if (Files.isSymbolicLink(current)) {
                throw new IllegalArgumentException(
                        "A checkout script reaches no symbolic link: " + relative);
            }
        }
    }

    /**
     * Refuses a component the secure directory stream does not read as a regular file: the type is read through the
     * handle the directory keeps, so a FIFO or a device that stands where the script was checked is refused before it is
     * opened instead of read. An absent entry is refused the same way, with the same refusal a directory gets.
     */
    static void requireRegularFile(SecureDirectoryStream<Path> directory, Path name, Path relative)
            throws IOException {
        var view = directory.getFileAttributeView(name, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (view == null) {
            throw new IllegalArgumentException("A checkout script is a regular file: " + relative);
        }
        try {
            if (!view.readAttributes().isRegularFile()) {
                throw new IllegalArgumentException("A checkout script is a regular file: " + relative);
            }
        } catch (NoSuchFileException e) {
            throw new IllegalArgumentException("A checkout script is a regular file: " + relative, e);
        }
    }

    /** The path a consent records, spelled with {@code /} on every platform. */
    private static String portable(Path relative) {
        return relative.toString().replace(File.separatorChar, '/');
    }

    /**
     * Digests the script through directory handles opened from the checkout root, so every component is the directory
     * that was checked and no component can be replaced by a symbolic link in between.
     */
    private static String sha256(Path root, Path relative) throws IOException {
        var stream = Files.newDirectoryStream(root);
        if (!(stream instanceof SecureDirectoryStream<Path> secureRoot)) {
            stream.close();
            throw new IllegalArgumentException(
                    "The checkout's file system offers no secure directory traversal: " + root);
        }
        var opened = new ArrayList<SecureDirectoryStream<Path>>();
        opened.add(secureRoot);
        try {
            var components = new ArrayList<Path>();
            relative.forEach(components::add);
            var current = secureRoot;
            for (var index = 0; index < components.size() - 1; index++) {
                current = current.newDirectoryStream(components.get(index), LinkOption.NOFOLLOW_LINKS);
                opened.add(current);
            }
            var last = components.getLast();
            return digest(current, last, relative);
        } finally {
            for (var index = opened.size() - 1; index >= 0; index--) {
                opened.get(index).close();
            }
        }
    }

    /**
     * Digests the script through the directory handle it was checked on: the type is read before the open and again
     * after it, and the bytes come from the opened channel. The second read is of the name through the parent handle,
     * not of the opened channel, so it narrows the window between the check and the open rather than removing it; a
     * FIFO swapped in during that window is not prevented from blocking the open.
     */
    static String digest(SecureDirectoryStream<Path> directory, Path name, Path relative) throws IOException {
        requireRegularFile(directory, name, relative);
        try (var channel = directory.newByteChannel(name,
                     Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS));
             var digest = new DigestInputStream(Channels.newInputStream(channel),
                     MessageDigest.getInstance("SHA-256"))) {
            requireRegularFile(directory, name, relative);
            digest.transferTo(OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(digest.getMessageDigest().digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JVM carries SHA-256", e);
        }
    }
}
