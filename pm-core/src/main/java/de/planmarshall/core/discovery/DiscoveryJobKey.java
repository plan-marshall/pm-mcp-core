/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ProjectEnrolment;

/**
 * The cache key of a discovery job and the decision it licenses (Domain Extensions § Server-Owned Module Discovery).
 * <p>
 * The key is a pure value over the four inputs the specification names: the hash of the build system's own descriptor
 * set, the digest of the resolved job template, the digest of the captured build environment and the digest of the
 * build tool's user settings file. The decision is {@link Decision#REUSE} when the recorded entry carries the same key
 * and {@link Decision#RUN} otherwise, so an unchanged key reuses the recorded output and any change of one input runs
 * the job again.
 * <p>
 * The file bytes arrive as input values, never read here: the caller reads them through the crawl's confined read
 * ({@link ConfinedFiles}), so this class reads no file of the user's home and no path outside the project root. The
 * descriptor set is selected from that listing by the build system's own rule (Maven: every {@code pom.xml},
 * {@code .mvn/maven.config} and {@code .mvn/jvm.config}; Gradle: {@code settings.gradle(.kts)}, every
 * {@code build.gradle(.kts)} — the build files under {@code buildSrc/} carry those names and are part of the set —,
 * {@code gradle.properties}, {@code gradle/libs.versions.toml} and every version catalog a settings file names; npm:
 * {@code package.json}, {@code tsconfig.json} and the lock files; {@code pyproject}: {@code pyproject.toml} and
 * {@code uv.lock}, so an enrolled job of a build system without a compiled template still runs when its own descriptors
 * change). A file outside the set, such as a {@code README.md}, leaves the key unchanged, and a listed path that escapes
 * the listing with {@code ..} or is absolute is no descriptor at all.
 *
 * @param descriptorDigest  the hash of the build system's descriptor set, 64 lower-case hexadecimal digits
 * @param templateDigest    the digest of the resolved job template, 64 lower-case hexadecimal digits
 * @param environmentDigest the digest of the captured build environment, 64 lower-case hexadecimal digits
 * @param settingsDigest    the digest of the build tool's user settings file, 64 lower-case hexadecimal digits
 * @since 0.1
 */
@Builder
public record DiscoveryJobKey(String descriptorDigest, String templateDigest, String environmentDigest,
String settingsDigest) {

    /** The decision a cache key licenses for the recorded entry. */
    public enum Decision {
        /** The recorded entry carries the same key: its output stands. */
        REUSE,
        /** The key differs from the recorded one: the job runs again. */
        RUN
    }

    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern NAMED_CATALOG = Pattern.compile(
            "from\\s*\\(\\s*files\\s*\\(\\s*[\"']([^\"']+)[\"']\\s*\\)\\s*\\)");
    private static final String SHA_256 = "SHA-256";
    private static final String GRADLE_DIRECTORY = "gradle";
    private static final String LIBRARY_CATALOG = "libs.versions.toml";
    private static final String TOML = ".toml";
    private static final Pattern IMPORT_CALL = Pattern.compile("from\\s*\\(");
    private static final String MAVEN_DIRECTORY = ".mvn";
    private static final String POM = "pom.xml";
    private static final String GRADLE_PROPERTIES = "gradle.properties";
    private static final Set<String> GRADLE_DESCRIPTORS = Set.of("settings.gradle", "settings.gradle.kts", "build.gradle",
            "build.gradle.kts", GRADLE_PROPERTIES);
    private static final Set<String> GRADLE_SETTINGS = Set.of("settings.gradle", "settings.gradle.kts");

    /** The descriptor files of an npm project's job: the manifest, its TypeScript configuration and its lock files. */
    private static final Set<String> NPM_DESCRIPTORS = Set.of("package.json", "tsconfig.json", "package-lock.json",
            "npm-shrinkwrap.json");

    /** The descriptor files of a Python project's job. */
    private static final Set<String> PYPROJECT_DESCRIPTORS = Set.of("pyproject.toml", "uv.lock");

    /**
     * @throws NullPointerException     if a digest is {@code null}
     * @throws IllegalArgumentException if a digest is not 64 lower-case hexadecimal digits
     */
    public DiscoveryJobKey {
        requireDigest(descriptorDigest, "descriptorDigest");
        requireDigest(templateDigest, "templateDigest");
        requireDigest(environmentDigest, "environmentDigest");
        requireDigest(settingsDigest, "settingsDigest");
    }

    /**
     * @param buildSystem       the build system whose discovery job the key belongs to
     * @param files             the crawl's confined file listing, repository-relative path to the file's bytes
     * @param template          the resolved job template
     * @param environmentDigest the digest of the captured build environment
     * @param settingsDigest    the digest of the build tool's user settings file
     * @return the key of the job over the four inputs
     */
    public static DiscoveryJobKey of(ProjectEnrolment.BuildSystem buildSystem, Map<String, byte[]> files,
            ProjectEnrolment.Argv template, String environmentDigest, String settingsDigest) {
        Objects.requireNonNull(buildSystem, "buildSystem");
        Objects.requireNonNull(files, "files");
        Objects.requireNonNull(template, "template");
        return new DiscoveryJobKey(descriptorDigest(buildSystem, files), templateDigest(template), environmentDigest,
                settingsDigest);
    }

    /**
     * @return the cache key of the job: the SHA-256 over the four digests in their declared order, each prefixed with
     *         its length, which is what a recorded entry is compared against
     */
    public String key() {
        var digest = newDigest();
        for (var part : List.of(descriptorDigest, templateDigest, environmentDigest, settingsDigest)) {
            update(digest, part);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /**
     * @param recordedKey the key the recorded entry carries; {@code null} when the store holds no entry
     * @return {@link Decision#REUSE} when the recorded key equals {@link #key()}, {@link Decision#RUN} otherwise
     */
    public Decision decision(@Nullable String recordedKey) {
        return key().equals(recordedKey) ? Decision.REUSE : Decision.RUN;
    }

    private static String descriptorDigest(ProjectEnrolment.BuildSystem buildSystem, Map<String, byte[]> files) {
        var selected = new TreeMap<String, byte[]>();
        files.forEach((path, content) -> {
            if (isAbsolute(path)) {
                return;
            }
            var candidate = normalize(path);
            if (escapes(candidate)) {
                return;
            }
            if (inDescriptorSet(buildSystem, candidate, files)) {
                selected.put(candidate, content);
            }
        });
        var digest = newDigest();
        selected.forEach((path, content) -> {
            update(digest, path);
            update(digest, HexFormat.of().formatHex(newDigest().digest(content)));
        });
        return HexFormat.of().formatHex(digest.digest());
    }

    private static boolean inDescriptorSet(ProjectEnrolment.BuildSystem buildSystem, String path,
            Map<String, byte[]> files) {
        return switch (buildSystem) {
            case MAVEN -> isMavenDescriptor(path);
            case GRADLE -> isGradleDescriptor(path) || isNamedCatalog(path, files);
            case NPM -> NPM_DESCRIPTORS.contains(fileName(path));
            case PYPROJECT -> PYPROJECT_DESCRIPTORS.contains(fileName(path));
        };
    }

    private static boolean isMavenDescriptor(String path) {
        return POM.equals(fileName(path))
                || isMavenConfiguration(path, "maven.config")
                || isMavenConfiguration(path, "jvm.config");
    }

    private static boolean isMavenConfiguration(String path, String name) {
        return name.equals(fileName(path)) && MAVEN_DIRECTORY.equals(fileName(parent(path)));
    }

    private static boolean isGradleDescriptor(String path) {
        var name = fileName(path);
        return GRADLE_DESCRIPTORS.contains(name)
                || LIBRARY_CATALOG.equals(name) && GRADLE_DIRECTORY.equals(fileName(parent(path)));
    }

    private static boolean isNamedCatalog(String path, Map<String, byte[]> files) {
        if (!path.endsWith(TOML)) {
            return false;
        }
        return files.entrySet().stream()
                .filter(entry -> !isAbsolute(entry.getKey()))
                .map(entry -> Map.entry(normalize(entry.getKey()), entry.getValue()))
                .filter(entry -> !escapes(entry.getKey()))
                .filter(entry -> GRADLE_SETTINGS.contains(fileName(entry.getKey())))
                .anyMatch(entry -> namesCatalog(entry.getKey(), entry.getValue(), path));
    }

    /**
     * @return whether a settings file's catalogs include the path: the literal {@code from(files("<path>"))} forms it
     *         names, and — when it builds a catalog from an expression the parser cannot resolve — every catalog file of
     *         the listing, so a catalog the parser cannot name still changes the key
     */
    private static boolean namesCatalog(String settings, byte[] content, String path) {
        var parent = parent(settings);
        var directory = parent.isEmpty() ? "" : parent + "/";
        var text = new String(content, StandardCharsets.UTF_8);
        var matcher = NAMED_CATALOG.matcher(text);
        var named = new ArrayList<String>();
        while (matcher.find()) {
            named.add(matcher.group(1));
        }
        var literal = named.stream()
                .filter(catalog -> !catalog.startsWith("/"))
                .map(catalog -> normalize(directory + catalog))
                .toList();
        if (literal.contains(path)) {
            return true;
        }
        var imports = IMPORT_CALL.matcher(text).results().count();
        return literal.size() < imports && path.endsWith(TOML);
    }

    private static String templateDigest(ProjectEnrolment.Argv template) {
        var digest = newDigest();
        for (var element : template.elements()) {
            switch (element) {
                case ProjectEnrolment.Argv.Literal(var value) -> {
                    update(digest, "literal");
                    update(digest, value);
                }
                case ProjectEnrolment.Argv.ModuleGroup(var arguments) -> {
                    update(digest, "module-group");
                    update(digest, Integer.toString(arguments.size()));
                    arguments.forEach(argument -> update(digest, argument));
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /**
     * @param path a repository-relative path as a listing names it
     * @return the path with backward slashes folded and every {@code .} and {@code ..} segment resolved
     */
    private static String normalize(String path) {
        var resolved = new ArrayDeque<String>();
        for (var segment : path.replace('\\', '/').split("/")) {
            if (segment.isEmpty() || ".".equals(segment)) {
                continue;
            }
            if ("..".equals(segment)) {
                if (resolved.isEmpty() || "..".equals(resolved.peekLast())) {
                    resolved.addLast("..");
                } else {
                    resolved.pollLast();
                }
            } else {
                resolved.addLast(segment);
            }
        }
        return String.join("/", resolved);
    }

    /** @return whether a normalized path names no file of the listing: an escaping {@code ..} or an empty name */
    private static boolean escapes(String path) {
        return path.isEmpty() || "..".equals(path) || path.startsWith("../");
    }

    /** @return whether a listing path is absolute, so that it names no file of this checkout */
    private static boolean isAbsolute(String path) {
        return path.startsWith("/") || path.startsWith("\\") || path.matches("^[A-Za-z]:.*");
    }

    private static String fileName(String path) {
        var slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    private static String parent(String path) {
        var slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    private static void update(MessageDigest digest, String value) {
        var bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
        digest.update(bytes);
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance(SHA_256);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(SHA_256 + " is available on every JVM", e);
        }
    }

    private static void requireDigest(String digest, String name) {
        Objects.requireNonNull(digest, name);
        if (!DIGEST.matcher(digest).matches()) {
            throw new IllegalArgumentException("A digest is 64 lower-case hexadecimal digits: " + name);
        }
    }
}
