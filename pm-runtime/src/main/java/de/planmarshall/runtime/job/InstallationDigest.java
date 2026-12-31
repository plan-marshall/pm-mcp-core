/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The digest of what a local upstream server template's pin names (Domain Extensions § Local MCP Server Templates,
 * What the pin covers; Job Runtime § Local Upstream MCP Servers): an executable is the file behind {@code argv[0]}
 * with links resolved; a package is the listing of every regular file and every symbolic link below its installation
 * prefix, in the byte order of the relative paths, the path, a zero byte, the SHA-256 of the file's content or of the
 * link's target text in hexadecimal, and a line feed. A link is never followed. The walk is bounded at
 * {@value #MAX_ENTRIES} entries; a special file, a file that cannot be read and a shared installation prefix are
 * refused. The byte order is unsigned UTF-8 byte order (ADR {@code runtime-job/048}).
 *
 * @since 0.1
 */
@UtilityClass
public final class InstallationDigest {

    /** A prefix that is shared with other installations is refused before a file is read. */
    public static final String SHARED_PREFIX = "shared_prefix";

    /** A file or directory cannot be read. */
    public static final String UNREADABLE = "unreadable";

    /** The walk exceeded its entry bound. */
    public static final String BOUNDS_EXCEEDED = "bounds_exceeded";

    /** A special file below the prefix cannot be part of a pin. */
    public static final String SPECIAL_FILE = "special_file";

    /** The named program or prefix is not a regular file or directory. */
    public static final String NOT_REGULAR = "not_regular";

    /** The most entries a package installation walk visits. */
    static final int MAX_ENTRIES = 100_000;

    private static final String[] SYSTEM_PREFIXES = {"/", "/bin", "/sbin", "/lib", "/lib64", "/usr", "/usr/local",
            "/etc", "/opt", "/var", "/tmp", "/dev", "/run"};

    private static final String[] HOME_SHARED = {".local", ".local/bin", ".local/sbin", ".local/share",
            ".local/lib", ".cargo", ".rustup", ".nvm", ".pyenv", ".npm-global"};

    /**
     * What the computation answered.
     *
     * @since 0.1
     */
    public sealed interface Result permits Result.Digest, Result.Refused {

        /**
         * The digest as lowercase hexadecimal SHA-256.
         *
         * @param sha256 the digest
         * @since 0.1
         */
        record Digest(String sha256) implements Result {

            /** @throws NullPointerException if the digest is {@code null} */
            public Digest {
                Objects.requireNonNull(sha256, "sha256");
            }
        }

        /**
         * The computation refused to produce a digest.
         *
         * @param reason one of the closed reasons
         * @since 0.1
         */
        record Refused(String reason) implements Result {

            /** @throws NullPointerException if the reason is {@code null} */
            public Refused {
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    private record Entry(String path, String sha256) {
    }

    /**
     * Digests the file behind an executable's path, links resolved.
     *
     * @param file the named file
     * @return the digest, or the refusal
     */
    public static Result executable(Path file) {
        Objects.requireNonNull(file, "file");
        Path real;
        try {
            real = file.toAbsolutePath().toRealPath();
        } catch (IOException _) {
            return new Result.Refused(UNREADABLE);
        }
        if (!Files.isRegularFile(real, LinkOption.NOFOLLOW_LINKS)) {
            return new Result.Refused(NOT_REGULAR);
        }
        try {
            return new Result.Digest(fileSha256(real));
        } catch (IOException _) {
            return new Result.Refused(UNREADABLE);
        }
    }

    /**
     * Digests the installation below a prefix, as the specification's listing writes it.
     *
     * @param prefix the installation prefix
     * @return the digest, or the refusal
     */
    public static Result packageInstallation(Path prefix) {
        return packageInstallation(prefix, MAX_ENTRIES);
    }

    /**
     * @param prefix     the installation prefix
     * @param maxEntries the bound of the walk, positive
     * @return the digest, or the refusal
     */
    static Result packageInstallation(Path prefix, int maxEntries) {
        Objects.requireNonNull(prefix, "prefix");
        var normalized = prefix.toAbsolutePath().normalize();
        if (isSharedPrefix(normalized)) {
            return new Result.Refused(SHARED_PREFIX);
        }
        Path root;
        try {
            root = normalized.toRealPath();
        } catch (IOException _) {
            return new Result.Refused(UNREADABLE);
        }
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return new Result.Refused(NOT_REGULAR);
        }
        if (isSharedPrefix(root)) {
            return new Result.Refused(SHARED_PREFIX);
        }
        var walk = new PackageWalk(root, maxEntries);
        try {
            Files.walkFileTree(root, walk);
        } catch (IOException _) {
            return new Result.Refused(UNREADABLE);
        }
        if (walk.refusal != null) {
            return new Result.Refused(walk.refusal);
        }
        var entries = new ArrayList<>(walk.entries);
        entries.sort((left, right) -> Arrays.compareUnsigned(left.path().getBytes(UTF_8),
                right.path().getBytes(UTF_8)));
        var digest = newSha256();
        for (var entry : entries) {
            digest.update(entry.path().getBytes(UTF_8));
            digest.update((byte) 0);
            digest.update(entry.sha256().getBytes(UTF_8));
            digest.update((byte) '\n');
        }
        return new Result.Digest(HexFormat.of().formatHex(digest.digest()));
    }

    /**
     * @param prefix a path
     * @return whether it is one of the closed shared installation prefixes
     */
    public static boolean isSharedPrefix(Path prefix) {
        Objects.requireNonNull(prefix, "prefix");
        var normalized = resolve(prefix.toAbsolutePath().normalize());
        return sharedPrefixes().contains(normalized);
    }

    private static Set<Path> sharedPrefixes() {
        var shared = new LinkedHashSet<Path>();
        for (var directory : SYSTEM_PREFIXES) {
            shared.add(resolve(Path.of(directory)));
        }
        var homeValue = System.getProperty("user.home");
        if (homeValue != null && !homeValue.isBlank()) {
            var home = Path.of(homeValue).toAbsolutePath().normalize();
            for (var at = home; at != null; at = at.getParent()) {
                shared.add(resolve(at));
            }
            for (var directory : HOME_SHARED) {
                shared.add(resolve(home.resolve(directory)));
            }
        }
        return shared;
    }

    private static Path resolve(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException _) {
            return path;
        }
    }

    private static final class PackageWalk extends SimpleFileVisitor<Path> {

        private final Path root;
        private final int maxEntries;
        private final List<Entry> entries = new ArrayList<>();
        private @Nullable String refusal;
        private int visited;

        PackageWalk(Path root, int maxEntries) {
            this.root = root;
            this.maxEntries = maxEntries;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
            if (!bounded()) {
                return FileVisitResult.TERMINATE;
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
            if (!bounded()) {
                return FileVisitResult.TERMINATE;
            }
            var relative = root.relativize(file).toString().replace(File.separatorChar, '/');
            if (attributes.isSymbolicLink()) {
                try {
                    var target = Files.readSymbolicLink(file).toString();
                    entries.add(new Entry(relative, sha256(target.getBytes(UTF_8))));
                } catch (IOException _) {
                    refusal = UNREADABLE;
                    return FileVisitResult.TERMINATE;
                }
                return FileVisitResult.CONTINUE;
            }
            if (!attributes.isRegularFile()) {
                refusal = SPECIAL_FILE;
                return FileVisitResult.TERMINATE;
            }
            try {
                entries.add(new Entry(relative, fileSha256(file)));
            } catch (IOException _) {
                refusal = UNREADABLE;
                return FileVisitResult.TERMINATE;
            }
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException failure) {
            refusal = UNREADABLE;
            return FileVisitResult.TERMINATE;
        }

        private boolean bounded() {
            visited++;
            if (visited > maxEntries) {
                refusal = BOUNDS_EXCEEDED;
                return false;
            }
            return true;
        }

        private static String sha256(byte[] bytes) {
            return HexFormat.of().formatHex(newSha256().digest(bytes));
        }
    }

    private static String fileSha256(Path file) throws IOException {
        var digest = newSha256();
        try (SeekableByteChannel channel = Files.newByteChannel(file, Set.of(StandardOpenOption.READ,
                     LinkOption.NOFOLLOW_LINKS))) {
            var buffer = ByteBuffer.allocate(64 * 1024);
            while (channel.read(buffer) >= 0) {
                buffer.flip();
                digest.update(buffer);
                buffer.clear();
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is available on every Java platform", e);
        }
    }
}
