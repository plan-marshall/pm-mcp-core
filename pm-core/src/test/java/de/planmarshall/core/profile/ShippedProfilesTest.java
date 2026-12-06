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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The build test of the shipped profile set (PM-CLIENT-5, Profile Sets): every profile the release ships loads and
 * validates, its {@code harness_id} is the name of its resource, and the detection precedences are pairwise different.
 */
@EnableGeneratorController
@DisplayName("Shipped harness profiles")
class ShippedProfilesTest {

    // static: an arbitrary jar file name in a temp directory, never asserted
    private static final String JAR = Generators.letterStrings(3, 10).next() + ".jar";
    // static: the literal 'profiles/nested/' keeps the entry out of the shipped set for every draw
    private static final String NESTED = "profiles/nested/" + Generators.letterStrings(3, 10).next() + ".json";
    // static: the literal 'elsewhere/' keeps the entry out of the shipped set for every draw
    private static final String ELSEWHERE = "elsewhere/" + Generators.letterStrings(3, 10).next() + ".json";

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
    @DisplayName("a shipped set is read from the JAR of the dependency")
    void readsAJar(@TempDir Path directory) throws Exception {
        var document = ProfileFixtures.validBytes();
        var jarFile = directory.resolve(JAR);
        try (var jar = new JarOutputStream(Files.newOutputStream(jarFile))) {
            addEntry(jar, "profiles/", null);
            addEntry(jar, "profiles/acme-cli.json", document);
            addEntry(jar, NESTED, document);
            addEntry(jar, ELSEWHERE, document);
        }

        try (var loader = new URLClassLoader(new URL[]{jarFile.toUri().toURL()}, null)) {
            var shipped = ShippedProfiles.read(loader).shipped();

            assertEquals(Set.of("acme-cli"), shipped.keySet(), "only a document directly below profiles/ is shipped");
            assertArrayEquals(document, shipped.get("acme-cli").document(), "document bytes are kept unchanged");
        }
    }

    @Test
    @DisplayName("a shipped file that is not named by a harness id refuses the read")
    void refusesAFileNameThatIsNoHarnessId(@TempDir Path directory) throws Exception {
        var profiles = Files.createDirectories(directory.resolve("profiles"));
        Files.write(profiles.resolve("Acme CLI.json"), ProfileFixtures.validBytes());

        try (var loader = new URLClassLoader(new URL[]{directory.toUri().toURL()}, null)) {
            var thrown = assertThrows(IllegalStateException.class, () -> ShippedProfiles.read(loader),
                    "file name without harness id is refused");

            assertTrue(thrown.getMessage().contains("Acme CLI.json"), "the refusal names the refused file name");
        }
    }

    @Test
    @DisplayName("a shipped file named by one character refuses the read (the registry grammar's lower bound)")
    void refusesAOneCharacterFileName(@TempDir Path directory) throws Exception {
        var profiles = Files.createDirectories(directory.resolve("profiles"));
        var fileName = CoreGenerators.lowerCaseWords(1, 1).next() + ".json";
        Files.write(profiles.resolve(fileName), ProfileFixtures.validBytes());

        try (var loader = new URLClassLoader(new URL[]{directory.toUri().toURL()}, null)) {
            var thrown = assertThrows(IllegalStateException.class, () -> ShippedProfiles.read(loader),
                    "a one-character file name is refused");

            assertTrue(thrown.getMessage().contains(fileName), "the refusal names the refused file name");
        }
    }

    private static void addEntry(JarOutputStream jar, String name, byte[] content) throws IOException {
        jar.putNextEntry(new ZipEntry(name));
        if (content != null) {
            jar.write(content);
        }
        jar.closeEntry();
    }
}
