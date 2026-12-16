/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.id.HarnessId;

/**
 * Reads the shipped profile set from the resources of {@code pm-api} (PM-CLIENT-5, Profile Sets): the documents
 * {@code classpath:/profiles/<harness_id>.json}, found through the index {@code META-INF/pm-api/profiles.index}
 * (Domain Extensions § Levels and Level Files: found by name, never by listing).
 * <p>
 * The index has one harness id per line; a blank line and a line that starts with {@code #} are ignored. Every line
 * names the resource {@code profiles/<harness_id>.json}; a line naming no resource refuses the read, and so does a
 * resource the index does not name, because it is never read. The reader never lists a resource directory: a native
 * image exposes no directory listing, and the reader works from a directory of the build or from the JAR of the
 * dependency through the same index lookup.
 *
 * @since 0.1
 */
@UtilityClass
public final class ShippedProfiles {

    /** The index resource that names the shipped profile documents. */
    public static final String INDEX = "META-INF/pm-api/profiles.index";

    private static final String DIRECTORY = "profiles";
    /** The suffix of a shipped profile document. */
    private static final String PROFILE_SUFFIX = ".json";
    private static final Pattern HARNESS_ID = HarnessId.PATTERN;

    /**
     * @param loader the loader of the resources
     * @return the shipped profiles by harness id
     * @throws UncheckedIOException if the index cannot be listed or a resource cannot be read
     */
    public static ProfileSets read(ClassLoader loader) {
        var ids = new TreeMap<String, String>();
        try {
            Enumeration<URL> indexes = loader.getResources(INDEX);
            if (!indexes.hasMoreElements()) {
                throw new IllegalStateException("The shipped profiles index is absent: " + INDEX);
            }
            while (indexes.hasMoreElements()) {
                readIndex(indexes.nextElement(), ids);
            }
            var documents = new LinkedHashMap<String, byte[]>();
            for (var entry : ids.entrySet()) {
                var resource = DIRECTORY + "/" + entry.getKey() + PROFILE_SUFFIX;
                var document = loader.getResource(resource);
                if (document == null) {
                    throw new IllegalStateException(
                            "The profiles index line '%s' names no resource %s".formatted(entry.getValue(), resource));
                }
                documents.put(entry.getKey(), read(document));
            }
            var shipped = new LinkedHashMap<String, ProfileSets.ShippedProfile>();
            for (var entry : documents.entrySet()) {
                shipped.put(entry.getKey(), new ProfileSets.ShippedProfile(entry.getValue()));
            }
            return ProfileSets.of(shipped);
        } catch (IOException e) {
            throw new UncheckedIOException("The shipped profiles index or a profile cannot be read", e);
        }
    }

    /**
     * @return the shipped profiles of this classpath
     */
    public static ProfileSets read() {
        return read(ShippedProfiles.class.getClassLoader());
    }

    private static void readIndex(URL index, Map<String, String> ids) throws IOException {
        var content = new String(read(index), StandardCharsets.UTF_8);
        var lineNumber = 0;
        for (var raw : content.split("\\r?\\n", -1)) {
            lineNumber++;
            var line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (!HARNESS_ID.matcher(line).matches()) {
                throw new IllegalStateException(
                        "The profiles index line %d is not a harness id: '%s'".formatted(lineNumber, line));
            }
            ids.putIfAbsent(line, line);
        }
    }

    private static byte[] read(URL resource) throws IOException {
        try (InputStream stream = resource.openStream()) {
            return stream.readAllBytes();
        }
    }
}
