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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What of an installation of npm fits the lockfile of its tree. Contract literals that stay: the names of the files and
 * folders of npm, the members of its lockfile and the layout of its tree.
 */
@EnableGeneratorController
@DisplayName("InstalledPackages")
class InstalledPackagesTest {

    private static final String LOCKFILE = "package-lock.json";

    @TempDir
    Path machine;

    private Path tree;
    private String version;
    private String other;

    @BeforeEach
    void setUp() throws IOException {
        tree = Files.createDirectory(machine.resolve("app"));
        version = "%s.%s.%s".formatted(Generators.integers(0, 99).next(), Generators.integers(0, 99).next(),
                Generators.integers(0, 99).next());
        other = version + "-rc.1";
        Files.writeString(tree.resolve("package.json"), "{\"name\":\"app\"}");
    }

    private void lockfile(String places) throws IOException {
        Files.writeString(tree.resolve(LOCKFILE), """
                {"name":"app","lockfileVersion":3,"requires":true,"packages":{"":{"name":"app","dependencies":{"a":"*"}}%s}}
                """.formatted(places.isEmpty() ? "" : "," + places));
    }

    private String locked(String place, String more) {
        return "\"%s\":{\"version\":\"%s\"%s}".formatted(place, version, more);
    }

    private void installed(String place, String name, String installedVersion) throws IOException {
        var folder = Files.createDirectories(tree.resolve(place));
        Files.writeString(folder.resolve("package.json"),
                "{\"dependencies\":{\"version\":\"9\"},\"name\":\"%s\",\"version\":\"%s\"}".formatted(name, installedVersion));
    }

    private void assertFits(String message) {
        assertEquals(Set.of(), InstalledPackages.differences(tree), message);
    }

    private void assertDiffers(String expected, String message) {
        var differences = InstalledPackages.differences(tree);
        assertTrue(differences.stream().anyMatch(found -> found.contains(expected)), () -> message + ": " + differences);
    }

    @Nested
    @DisplayName("fits")
    class Fits {

        @Test
        @DisplayName("when every package has the version the lockfile names, a nested one and one of a scope as well")
        void sameVersions() throws Exception {
            lockfile(locked("node_modules/a", "") + "," + locked("node_modules/@scope/b", "") + ","
                    + locked("node_modules/a/node_modules/c", ",\"dev\":true"));
            installed("node_modules/a", "a", version);
            installed("node_modules/@scope/b", "@scope/b", version);
            installed("node_modules/a/node_modules/c", "c", version);

            assertFits("the installation is the one of the lockfile");
        }

        @Test
        @DisplayName("when a package is linked by hand, whatever its version is and whatever it needs itself")
        void linkedByHand() throws Exception {
            lockfile(locked("node_modules/a", "") + "," + locked("node_modules/a/node_modules/c", ""));
            var byHand = Files.createDirectory(machine.resolve("a"));
            Files.writeString(byHand.resolve("package.json"), "{\"name\":\"a\",\"version\":\"%s\"}".formatted(other));
            Files.createDirectory(tree.resolve("node_modules"));
            Files.createSymbolicLink(tree.resolve("node_modules/a"), byHand);

            assertFits("the linked package is the operator's");
        }

        @Test
        @DisplayName("when the folder of a whole scope is linked by hand")
        void scopeLinkedByHand() throws Exception {
            lockfile(locked("node_modules/@scope/b", "") + "," + locked("node_modules/@scope/c", ""));
            var byHand = Files.createDirectories(machine.resolve("scope/b"));
            Files.writeString(byHand.resolve("package.json"), "{\"name\":\"@scope/b\",\"version\":\"%s\"}".formatted(other));
            Files.createDirectory(tree.resolve("node_modules"));
            Files.createSymbolicLink(tree.resolve("node_modules/@scope"), byHand.getParent());

            assertFits("the packages of the scope are the operator's");
        }

        @Test
        @DisplayName("when npm left an optional package out")
        void optionalLeftOut() throws Exception {
            lockfile(locked("node_modules/a", "") + ","
                    + locked("node_modules/a-darwin-arm64", ",\"cpu\":[\"arm64\"],\"optional\":true,\"os\":[\"darwin\"]"));
            installed("node_modules/a", "a", version);

            assertFits("the package of another platform is left out");
        }

        @Test
        @DisplayName("when a package is installed under another name, which the lockfile states")
        void alias() throws Exception {
            lockfile(locked("node_modules/short", ",\"name\":\"a\""));
            installed("node_modules/short", "a", version);

            assertFits("the lockfile names the package behind the alias");
        }

        @Test
        @DisplayName("when a workspace holds its own packages and is linked at the root")
        void workspace() throws Exception {
            lockfile("\"packages/w\":{\"version\":\"1.0.0\"},\"node_modules/w\":{\"resolved\":\"packages/w\",\"link\":true},"
                    + locked("packages/w/node_modules/a", ""));
            installed("packages/w", "w", "1.0.0");
            installed("packages/w/node_modules/a", "a", version);
            Files.createDirectory(tree.resolve("node_modules"));
            Files.createSymbolicLink(tree.resolve("node_modules/w"), Path.of("../packages/w"));

            assertFits("the package of the workspace is found there");
        }

        @Test
        @DisplayName("when npm copied a package of the project, which the lockfile names as a link")
        void copiedByNpm() throws Exception {
            // Contract: npm 9.0 to 9.3 copies such a package unless install-links is off, and writes the same lockfile.
            lockfile("\"packages/w\":{\"version\":\"1.0.0\"},\"node_modules/w\":{\"resolved\":\"packages/w\",\"link\":true}");
            installed("node_modules/w", "w", "1.0.0");

            assertFits("the copy is the package of the lockfile");
        }

        @Test
        @DisplayName("when npm and the tools keep folders of their own there")
        void foldersOfTools() throws Exception {
            lockfile(locked("node_modules/a", ""));
            installed("node_modules/a", "a", version);
            Files.createDirectories(tree.resolve("node_modules/.bin"));
            Files.createDirectories(tree.resolve("node_modules/.cache/tool"));
            Files.writeString(tree.resolve("node_modules/.package-lock.json"), "{}");

            assertFits("a name with a dot is no package");
        }

        @Test
        @DisplayName("without a lockfile as soon as there is an installation")
        void withoutLockfile() throws Exception {
            installed("node_modules/a", "a", version);

            assertFits("nothing says what should be there");
        }
    }

    @Nested
    @DisplayName("does not fit")
    class Differs {

        @Test
        @DisplayName("when there is no installation, with and without a lockfile")
        void missingInstallation() throws Exception {
            var without = InstalledPackages.differences(tree);
            lockfile(locked("node_modules/a", ""));

            assertAll(
                    () -> assertFalse(without.isEmpty(), "a package without a lockfile is installed"),
                    () -> assertDiffers("node_modules is missing", "the missing folder is the difference"));
        }

        @Test
        @DisplayName("when one package has another version, a nested one as well")
        void otherVersion() throws Exception {
            lockfile(locked("node_modules/a", "") + "," + locked("node_modules/a/node_modules/c", ""));
            installed("node_modules/a", "a", version);
            installed("node_modules/a/node_modules/c", "c", other);

            assertDiffers("node_modules/a/node_modules/c is c " + other, "the other version is named");
        }

        @Test
        @DisplayName("when another package lies at the place")
        void otherPackage() throws Exception {
            lockfile(locked("node_modules/a", ""));
            installed("node_modules/a", "fork-of-a", version);

            assertDiffers("fork-of-a", "the other package is named");
        }

        @Test
        @DisplayName("when a package is missing that no platform leaves out")
        void missingPackage() throws Exception {
            lockfile(locked("node_modules/a", "") + "," + locked("node_modules/b", ""));
            installed("node_modules/a", "a", version);

            assertDiffers("node_modules/b is missing", "the missing package is named");
        }

        @Test
        @DisplayName("when a package lies there that the lockfile does not name")
        void unnamedPackage() throws Exception {
            lockfile(locked("node_modules/a", "") + "," + locked("node_modules/c", ""));
            installed("node_modules/a", "a", version);
            installed("node_modules/c", "c", version);
            installed("node_modules/a/node_modules/c", "c", other);

            assertDiffers("node_modules/a/node_modules/c is not in the lockfile", "it hides the one of the lockfile");
        }

        @Test
        @DisplayName("when a package of the project was copied there and has another version since")
        void copyOfAnotherVersion() throws Exception {
            lockfile("\"packages/w\":{\"version\":\"1.0.1\"},\"node_modules/w\":{\"resolved\":\"packages/w\",\"link\":true}");
            installed("node_modules/w", "w", "1.0.0");

            assertDiffers("node_modules/w is w 1.0.0", "the copy is the one of before");
        }

        @Test
        @DisplayName("when a link leads nowhere")
        void brokenLink() throws Exception {
            lockfile(locked("node_modules/a", ""));
            Files.createDirectory(tree.resolve("node_modules"));
            Files.createSymbolicLink(tree.resolve("node_modules/a"), machine.resolve("gone"));

            assertDiffers("node_modules/a leads nowhere", "the broken link is named");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "", "<<<<<<< HEAD", "[]", "{\"lockfileVersion\":3}", "{\"packages\":[]}", "{\"packages\":{\"node_modules/a\":1}}",
                "{\"packages\":{\"node_modules/a\":{\"version\":\"1", "{\"packages\":{}", "{\"lockfileVersion\":1,\"dependencies\":{\"a\":{}}}"
        })
        @DisplayName("when the lockfile names no places or cannot be read")
        void unreadableLockfile(String content) throws Exception {
            installed("node_modules/a", "a", version);
            Files.writeString(tree.resolve(LOCKFILE), content);

            assertDiffers("it cannot be compared", "what cannot be decided does not fit");
        }

        @Test
        @DisplayName("when the lockfile is no regular file")
        void noRegularLockfile() throws Exception {
            installed("node_modules/a", "a", version);
            Files.createDirectory(tree.resolve(LOCKFILE));

            assertDiffers("it cannot be compared", "what cannot be decided does not fit");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"", "[]", "{\"name\":\"a\",\"version\":"})
        @DisplayName("when the descriptor of a package cannot be read")
        void unreadableDescriptor(String content) throws Exception {
            lockfile(locked("node_modules/a", ""));
            installed("node_modules/a", "a", version);
            Files.writeString(tree.resolve("node_modules/a/package.json"), content);

            assertDiffers("node_modules/a cannot be compared", "what cannot be decided does not fit");
        }

        @Test
        @DisplayName("when the folder of a package is empty")
        void emptyFolder() throws Exception {
            lockfile(locked("node_modules/a", ""));
            Files.createDirectories(tree.resolve("node_modules/a"));

            assertDiffers("node_modules/a cannot be compared", "an interrupted installation does not fit");
        }

        @Test
        @DisplayName("and every difference is named, one within a package that differs as well")
        void everyDifference() throws Exception {
            lockfile(locked("node_modules/a", "") + "," + locked("node_modules/a/node_modules/c", "") + ","
                    + locked("node_modules/b", "") + "," + locked("node_modules/d", ""));
            installed("node_modules/a", "a", other);
            installed("node_modules/a/node_modules/c", "c", other);
            installed("node_modules/b", "b", version);
            Files.writeString(tree.resolve("node_modules/b/package.json"), "");

            var differences = InstalledPackages.differences(tree);

            assertAll(
                    () -> assertEquals(4, differences.size(), () -> "each place is named once: " + differences),
                    () -> assertDiffers("node_modules/a is a " + other, "the package has another version"),
                    () -> assertDiffers("node_modules/a/node_modules/c is c " + other, "so has the one within it"),
                    () -> assertDiffers("node_modules/b cannot be compared", "the unreadable one is named by its place"),
                    () -> assertDiffers("node_modules/d is missing", "the missing one is named beside them"));
        }

        @Test
        @DisplayName("by the lockfile npm reads first")
        void shrinkwrapFirst() throws Exception {
            lockfile(locked("node_modules/a", ""));
            installed("node_modules/a", "a", version);
            Files.writeString(tree.resolve("npm-shrinkwrap.json"),
                    "{\"packages\":{\"node_modules/a\":{\"version\":\"%s\"}}}".formatted(other));

            assertDiffers("node_modules/a is a " + version, "npm-shrinkwrap.json goes before package-lock.json");
        }
    }
}
