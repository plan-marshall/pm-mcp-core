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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The build test of the shipped profile set (PM-CLIENT-5, Profile Sets; Domain Extensions § Levels and Level Files):
 * every profile the index names loads and validates, its {@code harness_id} is the name of its resource, and the
 * detection precedences are pairwise different. The reader finds the documents through
 * {@code META-INF/pm-api/profiles.index} and never lists a resource directory.
 */
@EnableGeneratorController
@DisplayName("Shipped harness profiles")
class ShippedProfilesTest {

    // static: an arbitrary jar file name in a temp directory, never asserted
    private static final String JAR = Generators.letterStrings(3, 10).next() + ".jar";
    // static: a harness id of the registry grammar; the fixtures below name it in their index
    private static final String HARNESS_ID = Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT);

    @Test
    @DisplayName("every shipped profile loads and validates")
    void everyShippedProfileValidates() {
        var shipped = ShippedProfiles.read().shipped();

        assertFalse(shipped.isEmpty(), "pm-api ships a profile under classpath:/profiles/");
        assertAll(shipped.keySet().stream().map(harnessId -> (Executable) () -> {
            var document = shipped.get(harnessId).document();
            var profile = ProfileValidator.validate(document, "profiles/" + harnessId + ".json", ProfileRules.none());
            assertEquals(harnessId, ProfileValidator.harnessId(profile), "harness id equals its resource name");
        }).toList());
    }

    @Test
    @DisplayName("the detection precedences of the shipped profiles are pairwise different")
    void precedencesArePairwiseDifferent() {
        var shipped = ShippedProfiles.read().shipped();
        var seen = new HashSet<Long>();
        for (var entry : shipped.entrySet()) {
            var profile = ProfileValidator.validate(entry.getValue().document(),
                    "profiles/" + entry.getKey() + ".json", ProfileRules.none());
            var detection = profile.member("detection").filter(value -> !value.isNull());
            if (detection.isEmpty()) {
                continue;
            }
            var precedence = detection.get().member("precedence");
            if (precedence.isEmpty() || precedence.get().integerValue().isEmpty()) {
                continue;
            }
            var value = precedence.get().integerValue().getAsLong();
            assertTrue(seen.add(value), "No two shipped profiles share a detection precedence");
        }
    }

    @Test
    @DisplayName("every profile the index names is read")
    void everyProfileNamedByTheIndexIsRead(@TempDir Path directory) throws Exception {
        var document = ProfileFixtures.validBytes();
        var resources = directory.resolve("root");
        var profiles = Files.createDirectories(resources.resolve("profiles"));
        var meta = Files.createDirectories(resources.resolve("META-INF/pm-api"));
        Files.writeString(meta.resolve("profiles.index"), "# index\n\n" + HARNESS_ID + "\n");
        Files.write(profiles.resolve(HARNESS_ID + ".json"), document);

        try (var loader = new URLClassLoader(new URL[]{resources.toUri().toURL()}, null)) {
            var shipped = ShippedProfiles.read(loader).shipped();

            assertEquals(Set.of(HARNESS_ID), shipped.keySet(), "the index names the shipped profile");
            assertArrayEquals(document, shipped.get(HARNESS_ID).document(), "document bytes are kept unchanged");
        }
    }

    @Test
    @DisplayName("a profile resource the index omits is not found")
    void aProfileResourceTheIndexOmitsIsNotRead(@TempDir Path directory) throws Exception {
        var document = ProfileFixtures.validBytes();
        var resources = directory.resolve("root");
        var profiles = Files.createDirectories(resources.resolve("profiles"));
        var meta = Files.createDirectories(resources.resolve("META-INF/pm-api"));
        var unindexed = Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT);
        Files.writeString(meta.resolve("profiles.index"), HARNESS_ID + "\n");
        Files.write(profiles.resolve(HARNESS_ID + ".json"), document);
        Files.write(profiles.resolve(unindexed + ".json"), document);

        try (var loader = new URLClassLoader(new URL[]{resources.toUri().toURL()}, null)) {
            var shipped = ShippedProfiles.read(loader).shipped();

            assertAll("Only the indexed profile is found",
                    () -> assertEquals(Set.of(HARNESS_ID), shipped.keySet(), "the unindexed profile is not found"),
                    () -> assertFalse(shipped.containsKey(unindexed), "the unindexed profile is absent"));
        }
    }

    @Test
    @DisplayName("an index line naming no resource refuses the read")
    void anIndexLineNamingNoResourceRefuses(@TempDir Path directory) throws Exception {
        var resources = directory.resolve("root");
        Files.createDirectories(resources.resolve("profiles"));
        var meta = Files.createDirectories(resources.resolve("META-INF/pm-api"));
        Files.writeString(meta.resolve("profiles.index"), HARNESS_ID + "\n");

        try (var loader = new URLClassLoader(new URL[]{resources.toUri().toURL()}, null)) {
            var thrown = assertThrows(IllegalStateException.class, () -> ShippedProfiles.read(loader),
                    "the index line naming no resource is refused");

            assertTrue(thrown.getMessage().contains(HARNESS_ID), "the refusal names the index line");
        }
    }

    @Test
    @DisplayName("an index line that is not a harness id refuses the read")
    void anIndexLineThatIsNoHarnessIdRefuses(@TempDir Path directory) throws Exception {
        var resources = directory.resolve("root");
        var profiles = Files.createDirectories(resources.resolve("profiles"));
        var meta = Files.createDirectories(resources.resolve("META-INF/pm-api"));
        var invalidName = CoreGenerators.lowerCaseWords(1, 1).next();
        Files.writeString(meta.resolve("profiles.index"), invalidName + "\n");
        Files.write(profiles.resolve(invalidName + ".json"), ProfileFixtures.validBytes());

        try (var loader = new URLClassLoader(new URL[]{resources.toUri().toURL()}, null)) {
            var thrown = assertThrows(IllegalStateException.class, () -> ShippedProfiles.read(loader),
                    "an index line that is not a harness id is refused");

            assertTrue(thrown.getMessage().contains(invalidName), "the refusal names the refused line");
        }
    }

    @Test
    @DisplayName("nothing lists a directory: a JAR classpath entry works without a directory entry")
    void readsAJarWithoutADirectoryEntry(@TempDir Path directory) throws Exception {
        var document = ProfileFixtures.validBytes();
        var jarFile = directory.resolve(JAR);
        try (var jar = new JarOutputStream(Files.newOutputStream(jarFile))) {
            addEntry(jar, ShippedProfiles.INDEX, (HARNESS_ID + "\n").getBytes(StandardCharsets.UTF_8));
            addEntry(jar, "profiles/" + HARNESS_ID + ".json", document);
        }

        try (var loader = new URLClassLoader(new URL[]{jarFile.toUri().toURL()}, null)) {
            var shipped = ShippedProfiles.read(loader).shipped();

            assertEquals(Set.of(HARNESS_ID), shipped.keySet(), "the JAR index names the shipped profile");
            assertArrayEquals(document, shipped.get(HARNESS_ID).document(), "document bytes are kept unchanged");
        }
    }

    private static void addEntry(JarOutputStream jar, String name, byte[] content) throws IOException {
        jar.putNextEntry(new ZipEntry(name));
        jar.write(content);
        jar.closeEntry();
    }
}
