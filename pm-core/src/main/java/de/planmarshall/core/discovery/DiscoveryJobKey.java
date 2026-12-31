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
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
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
 * descriptor set is selected from that listing by the build system's own rule:
 * <ul>
 * <li>Maven: every {@code pom.xml} and every file directly in a {@code .mvn} directory, which holds the options, the
 * settings and the core extensions of the build.</li>
 * <li>Gradle: every {@code *.gradle} and {@code *.gradle.kts}, {@code gradle.properties},
 * {@code gradle/libs.versions.toml}, every version catalog a settings file names, and the build logic the build compiles
 * itself: every file below a {@code buildSrc/} directory and every file below a build a settings file names literally
 * with {@code includeBuild}. A catalog import or an {@code includeBuild} whose argument is an expression names a file
 * this class cannot resolve, so the first selects every {@code .toml} of the listing and the second every file that ends
 * with {@code .gradle}, {@code .kts}, {@code .kt}, {@code .java} or {@code .groovy}. That is a run too many for a file
 * the build does not read; a resource of a build included by an expression is in no key, so its change alone reuses the
 * recorded output. A text in quotes that holds a {@code $} or a backslash is an expression as well.</li>
 * <li>npm: {@code package.json}, {@code tsconfig.json} and the lock files.</li>
 * <li>{@code pyproject}: {@code pyproject.toml} and {@code uv.lock}, so an enrolled job of a build system without a
 * compiled template still runs when its own descriptors change.</li>
 * </ul>
 * A file outside the set, such as a {@code README.md} outside these directories, leaves the key unchanged, and a listed
 * path that escapes the listing with {@code ..} or is absolute is no descriptor at all. A build that a settings file
 * includes from outside the project root is therefore in no key: the listing holds none of its files.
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

    /** A text in quotes the build tool reads as it stands: one with a {@code $} or a backslash is an expression. */
    private static final String LITERAL = "[\"']([^\"'$\\\\]+)[\"']";

    /** A catalog import of one literal file, {@code from(files("x"))} and Groovy's {@code from files("x")}. */
    private static final Pattern NAMED_CATALOG = Pattern.compile("\\bfrom(?:\\s*\\(\\s*files\\s*\\(\\s*" + LITERAL
            + "\\s*\\)\\s*\\)|[ \\t]+files\\s*\\(\\s*" + LITERAL + "\\s*\\))");

    /** Every catalog import, whatever its argument. */
    private static final Pattern IMPORT_CALL = Pattern.compile("\\bfrom(?:\\s*\\(|[ \\t]+\\S)");

    /** An included build of one literal directory, {@code includeBuild("x")} and Groovy's {@code includeBuild 'x'}. */
    private static final Pattern NAMED_BUILD = Pattern.compile("\\bincludeBuild(?:\\s*\\(\\s*" + LITERAL
            + "\\s*[,)]|[ \\t]+" + LITERAL + "[ \\t]*(?=[,;{}\\r\\n/]|$))");

    /** Every mention of an included build, whatever its argument. */
    private static final Pattern INCLUDE_CALL = Pattern.compile("\\bincludeBuild\\b");
    private static final String SHA_256 = "SHA-256";
    private static final String GRADLE_DIRECTORY = "gradle";
    private static final String LIBRARY_CATALOG = "libs.versions.toml";
    private static final String TOML = ".toml";
    private static final String MAVEN_DIRECTORY = ".mvn";
    private static final String POM = "pom.xml";
    private static final String GRADLE_PROPERTIES = "gradle.properties";
    private static final String BUILD_SOURCE_DIRECTORY = "buildSrc";

    /** The endings of the scripts of a Gradle build. */
    private static final List<String> GRADLE_SCRIPTS = List.of(".gradle", ".gradle.kts");

    /** The endings of the files build logic is written in, which an expression can name anywhere in the listing. */
    private static final List<String> BUILD_SOURCES = List.of(".gradle", ".kts", ".kt", ".java", ".groovy");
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
        var listing = new TreeMap<String, byte[]>();
        files.forEach((path, content) -> {
            var candidate = isAbsolute(path) ? "" : normalize(path);
            if (!escapes(candidate)) {
                listing.put(candidate, content);
            }
        });
        var descriptor = descriptorSet(buildSystem, listing);
        var digest = newDigest();
        listing.forEach((path, content) -> {
            if (descriptor.test(path)) {
                update(digest, path);
                update(digest, HexFormat.of().formatHex(newDigest().digest(content)));
            }
        });
        return HexFormat.of().formatHex(digest.digest());
    }

    /**
     * @param buildSystem the build system of the job
     * @param listing     the normalized listing
     * @return whether a path of the listing is a descriptor of the build system
     */
    private static Predicate<String> descriptorSet(ProjectEnrolment.BuildSystem buildSystem,
            Map<String, byte[]> listing) {
        return switch (buildSystem) {
            case MAVEN -> path -> POM.equals(fileName(path)) || MAVEN_DIRECTORY.equals(fileName(parent(path)));
            case GRADLE -> {
                var named = NamedBySettings.read(listing);
                yield path -> isGradleDescriptor(path) || named.selects(path);
            }
            case NPM -> path -> NPM_DESCRIPTORS.contains(fileName(path));
            case PYPROJECT -> path -> PYPROJECT_DESCRIPTORS.contains(fileName(path));
        };
    }

    private static boolean isGradleDescriptor(String path) {
        var name = fileName(path);
        return endsWithAny(name, GRADLE_SCRIPTS) || GRADLE_PROPERTIES.equals(name)
                || LIBRARY_CATALOG.equals(name) && GRADLE_DIRECTORY.equals(fileName(parent(path)))
                || List.of(parent(path).split("/")).contains(BUILD_SOURCE_DIRECTORY);
    }

    private static boolean endsWithAny(String path, List<String> endings) {
        return endings.stream().anyMatch(path::endsWith);
    }

    /**
     * What the settings files of a Gradle build name beside the files every Gradle build has.
     *
     * @param catalogs          the version catalogs a settings file imports by a literal path
     * @param anyCatalog        whether a settings file imports a catalog by an expression
     * @param includedBuilds    the directories of the builds a settings file includes by a literal path
     * @param anyIncludedBuild  whether a settings file includes a build by an expression
     */
    @Builder
    private record NamedBySettings(Set<String> catalogs, boolean anyCatalog, Set<String> includedBuilds,
    boolean anyIncludedBuild) {

        private static NamedBySettings read(Map<String, byte[]> listing) {
            var catalogs = new HashSet<String>();
            var includedBuilds = new HashSet<String>();
            var anyCatalog = false;
            var anyIncludedBuild = false;
            for (var entry : listing.entrySet()) {
                if (GRADLE_SETTINGS.contains(fileName(entry.getKey()))) {
                    var directory = parent(entry.getKey());
                    var text = new String(entry.getValue(), StandardCharsets.UTF_8);
                    anyCatalog |= !namesAll(text, directory, NAMED_CATALOG, IMPORT_CALL, catalogs);
                    anyIncludedBuild |= !namesAll(text, directory, NAMED_BUILD, INCLUDE_CALL, includedBuilds);
                }
            }
            return builder().catalogs(catalogs).anyCatalog(anyCatalog).includedBuilds(includedBuilds)
                    .anyIncludedBuild(anyIncludedBuild).build();
        }

        /**
         * Collects the paths the literal calls of a settings file name.
         *
         * @return whether every call names its path literally; an absolute path is none, because the listing holds
         *         relative ones
         */
        private static boolean namesAll(String text, String directory, Pattern literalCall, Pattern anyCall,
                Set<String> paths) {
            var literals = literalCall.matcher(text).results()
                    .map(call -> call.group(call.group(1) == null ? 2 : 1))
                    .filter(path -> !isAbsolute(path)).toList();
            literals.forEach(path -> paths.add(normalize(directory + "/" + path)));
            return literals.size() >= anyCall.matcher(text).results().count();
        }

        private boolean selects(String path) {
            return catalogs.contains(path)
                    || anyCatalog && path.endsWith(TOML)
                    || includedBuilds.stream().anyMatch(build -> build.isEmpty() || path.startsWith(build + "/"))
                    || anyIncludedBuild && endsWithAny(path, BUILD_SOURCES);
        }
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
                case ProjectEnrolment.Argv.ChangeGroup(var arguments) -> {
                    update(digest, "change-group");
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
