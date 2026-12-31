/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.assertions;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The check of a module's schema pins (PM-WATCH-STORE-65), shared by the {@code ConfigFileKindPinTest} of
 * {@code pm-core}, {@code pm-runtime} and {@code pm-workflow}: every schema file of a module is pinned with its format
 * version and the SHA-256 of its content.
 * <p>
 * The pin alone holds the digest of today, and a new digest pasted over it would pass. So a module also keeps its
 * <em>first digests</em>, a list to which a kind's new version adds a line and in which no line ever changes. A schema
 * whose digest is no longer the first one of its version was changed in place, and that passes only when the pin names
 * the ADR that decided it: an existing file of the repository that names the new digest.
 *
 * @since 0.1
 */
@UtilityClass
public class SchemaPins {

    /** The directory of the repository's root as a module's test sees it. */
    public static final Path REPOSITORY = Path.of("..");

    private static final Pattern FORMAT_VERSION = Pattern.compile(
            "\"format_version\"\\s*:\\s*\\{[^}]*?\"const\"\\s*:\\s*(\\d+)", Pattern.DOTALL);
    private static final Pattern FIRST_DIGEST = Pattern.compile("(\\S+\\.schema\\.json) (\\d+) ([0-9a-f]{64})");

    /**
     * What a module pins of one schema file.
     *
     * @param formatVersion the version the schema declares; {@code null} for a schema that declares none
     * @param digest        the SHA-256 of the file
     * @param reason        why the schema declares no version; {@code null} for a versioned kind
     * @param adr           the ADR that decided the latest change in place, relative to the repository; {@code null}
     *                      for a kind never changed under its version
     * @param adrNamesDigest whether the ADR must name the digest; true for an unversioned schema whose change names its
     *                      ADR, false for the legacy unversioned pins and versioned kinds
     */
    @Builder
    public record Pin(@Nullable Integer formatVersion, String digest, @Nullable String reason, @Nullable String adr,
    boolean adrNamesDigest) {

        /**
         * @param formatVersion  the version the schema declares; {@code null} for a schema that declares none
         * @param digest         the SHA-256 of the file
         * @param reason         why the schema declares no version; {@code null} for a versioned kind
         * @param adr            the ADR that decided the latest change in place; {@code null} for no ADR
         */
        public Pin(@Nullable Integer formatVersion, String digest, @Nullable String reason, @Nullable String adr) {
            this(formatVersion, digest, reason, adr, false);
        }

        /**
         * @param digest the SHA-256 of the file
         * @return the pin of a kind in version 1
         */
        public static Pin of(String digest) {
            return new Pin(1, digest, null, null, false);
        }

        /**
         * @param adr    the ADR that decided the change
         * @param digest the SHA-256 of the file
         * @return the pin of a kind changed in place under version 1
         */
        public static Pin changed(String adr, String digest) {
            return new Pin(1, digest, null, adr, false);
        }

        /**
         * @param reason why the schema declares no version
         * @param digest the SHA-256 of the file
         * @return the pin of a schema that is no versioned file kind
         */
        public static Pin unversioned(String reason, String digest) {
            return new Pin(null, digest, reason, null, false);
        }

        /**
         * @param reason why the schema declares no version
         * @param adr    the ADR that decided the change
         * @param digest the SHA-256 of the file
         * @return the pin of an unversioned schema whose change names its ADR
         */
        public static Pin unversionedChanged(String reason, String adr, String digest) {
            return new Pin(null, digest, reason, adr, true);
        }
    }

    /**
     * Holds the schema files below a root against their pins and the first digests of their versions.
     *
     * @param root       the resource root of the module
     * @param pins       the pins by the path below the root
     * @param first      the lines of the module's list of first digests; a blank line or one that starts with
     *                   {@code #} is a comment
     * @param repository the root of the repository, below which an ADR is looked for
     * @return one line per violation; empty when every schema is pinned as it is
     */
    public static List<String> findings(Path root, Map<String, Pin> pins, List<String> first, Path repository) {
        var findings = new ArrayList<String>();
        var present = schemas(root);
        present.keySet().stream().filter(path -> !pins.containsKey(path))
                .forEach(path -> findings.add(path + ": missing from the pin"));
        var digests = firstDigests(first, findings);
        pins.forEach((path, pin) -> {
            var bytes = present.get(path);
            if (bytes == null) {
                findings.add(path + ": the pinned schema is missing");
                return;
            }
            versionFinding(bytes, pin).ifPresent(finding -> findings.add(path + ": " + finding));
            var digest = digest(bytes);
            if (!digest.equals(pin.digest())) {
                findings.add(path + ": the schema digest differs from its pin");
            }
            adrFinding(digest, pin, digests.get(path + " " + pin.formatVersion()), repository)
                    .ifPresent(finding -> findings.add(path + ": " + finding));
        });
        return List.copyOf(findings);
    }

    /**
     * @param content the content of a file
     * @return its SHA-256 as 64 lower-case hexadecimal digits
     */
    public static String digest(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JDK provides no SHA-256", e);
        }
    }

    private static Map<String, String> firstDigests(List<String> lines, List<String> findings) {
        var digests = new LinkedHashMap<String, String>();
        for (var line : lines) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            var matcher = FIRST_DIGEST.matcher(line);
            if (!matcher.matches()) {
                findings.add("no line of the first digests: " + line);
            } else if (digests.putIfAbsent(matcher.group(1) + " " + matcher.group(2), matcher.group(3)) != null) {
                findings.add("a version has two first digests: " + matcher.group(1) + " " + matcher.group(2));
            }
        }
        return digests;
    }

    private static Optional<String> versionFinding(byte[] schema, Pin pin) {
        var matcher = FORMAT_VERSION.matcher(new String(schema, StandardCharsets.UTF_8));
        if (matcher.find()) {
            var version = Integer.valueOf(matcher.group(1));
            return version.equals(pin.formatVersion()) ? Optional.empty()
                    : Optional.of("the schema declares version " + version + ", the pin " + pin.formatVersion());
        }
        if (pin.formatVersion() != null) {
            return Optional.of("the schema declares no format_version, the pin version " + pin.formatVersion());
        }
        return pin.reason() == null || pin.reason().isBlank()
                ? Optional.of("a schema without format_version needs a stated reason") : Optional.empty();
    }

    private static Optional<String> adrFinding(String digest, Pin pin, @Nullable String first, Path repository) {
        var adr = pin.adr();
        if (adr != null && !isAdrOf(repository, adr)) {
            return Optional.of("the pin names an ADR that is no file of the repository: " + adr);
        }
        if (pin.formatVersion() == null) {
            if (!pin.adrNamesDigest()) {
                return Optional.empty();
            }
            return adr != null && read(repository.resolve(adr)).contains(digest) ? Optional.empty()
                    : Optional.of("the ADR does not name the digest " + digest);
        }
        if (first == null) {
            return Optional.of("version " + pin.formatVersion() + " has no first digest");
        }
        if (first.equals(digest)) {
            return Optional.empty();
        }
        if (adr == null) {
            return Optional.of("changed under version " + pin.formatVersion() + " and the pin names no ADR");
        }
        return read(repository.resolve(adr)).contains(digest) ? Optional.empty()
                : Optional.of("changed under version " + pin.formatVersion() + " and the ADR does not name the digest "
                + digest);
    }

    private static boolean isAdrOf(Path repository, String adr) {
        var file = repository.resolve(adr);
        try {
            return adr.endsWith(".adoc") && Files.isRegularFile(file)
                    && file.toRealPath().startsWith(repository.toRealPath());
        } catch (IOException e) {
            throw new UncheckedIOException("The ADR should be readable: " + file, e);
        }
    }

    private static Map<String, byte[]> schemas(Path root) {
        var present = new LinkedHashMap<String, byte[]>();
        try (Stream<Path> paths = Files.walk(root)) {
            for (var path : paths.filter(file -> file.toString().endsWith(".schema.json")).sorted().toList()) {
                present.put(root.relativize(path).toString().replace('\\', '/'), Files.readAllBytes(path));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The schema resources should be readable", e);
        }
        return present;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("The file should be readable: " + file, e);
        }
    }
}
