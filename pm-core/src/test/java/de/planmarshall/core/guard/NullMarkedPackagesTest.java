/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.guard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * Guards {@code @NullMarked} on every production package of the reactor.
 * <p>
 * The contract of the coding skills is that every production package carries a {@code package-info.java} annotated
 * with {@code org.jspecify.annotations.NullMarked}. The scan finds the production source trees of the reactor by
 * walking up from the module's working directory to the repository root, so a later plan that adds a package or a
 * module without the annotation fails this build instead of leaving the contract incomplete.
 */
@EnableGeneratorController
@DisplayName("Production packages are @NullMarked")
@SuppressWarnings("java:S5976") // the three source shapes fail for different reasons; merging them would hide which one fired
class NullMarkedPackagesTest {

    private static final String PRODUCTION_SOURCE = "src/main/java";

    private static final String PACKAGE_INFO = "package-info.java";

    private static final Pattern NULL_MARKED_DECLARATION =
            Pattern.compile("(?m)^\\s*@(?:org\\.jspecify\\.annotations\\.)?NullMarked\\b");

    @Test
    @DisplayName("every production package of the reactor is @NullMarked")
    void everyProductionPackageIsNullMarked() {
        var root = repositoryRoot();
        var unmarked = new ArrayList<Path>();
        for (var productionRoot : productionRoots(root)) {
            unmarked.addAll(unmarkedPackages(productionRoot));
        }

        assertEquals(List.of(), unmarked, "Every production package must be @NullMarked");
    }

    @Test
    @DisplayName("a package without package-info.java is reported")
    void packageWithoutPackageInfoIsReported(@TempDir Path temp) throws Exception {
        var packagePath = generatedPackagePath();
        var packageDir = packageDirectory(temp, packagePath);
        var className = "C" + Generators.letterStrings(3, 10).next();
        writeSource(packageDir, className + ".java", "final class " + className + " {}");

        assertTrue(unmarkedPackages(temp).contains(packageDir), "A package without package-info must be reported");
    }

    @Test
    @DisplayName("a package-info.java without @NullMarked is reported")
    void packageInfoWithoutNullMarkedIsReported(@TempDir Path temp) throws Exception {
        var packagePath = generatedPackagePath();
        var packageDir = packageDirectory(temp, packagePath);
        writeSource(packageDir, PACKAGE_INFO, "package " + dotted(packagePath) + ";");

        assertTrue(unmarkedPackages(temp).contains(packageDir), "An unannotated package must be reported");
    }

    @Test
    @DisplayName("an annotated package is not reported")
    void annotatedPackageIsNotReported(@TempDir Path temp) throws Exception {
        var packagePath = generatedPackagePath();
        var packageDir = packageDirectory(temp, packagePath);
        writeSource(packageDir, PACKAGE_INFO,
                "@NullMarked\npackage " + dotted(packagePath)
                        + ";\n\nimport org.jspecify.annotations.NullMarked;");

        assertFalse(unmarkedPackages(temp).contains(packageDir), "An annotated package must not be reported");
    }

    @Test
    @DisplayName("a package-info.java with only the import is reported")
    void packageInfoWithOnlyTheImportIsReported(@TempDir Path temp) throws Exception {
        var packagePath = generatedPackagePath();
        var packageDir = packageDirectory(temp, packagePath);
        writeSource(packageDir, PACKAGE_INFO,
                "package " + dotted(packagePath) + ";\n\nimport org.jspecify.annotations.NullMarked;");

        assertTrue(unmarkedPackages(temp).contains(packageDir), "An import alone must not mark the package");
    }

    @Test
    @DisplayName("a commented-out @NullMarked is reported")
    void commentedNullMarkedIsReported(@TempDir Path temp) throws Exception {
        var packagePath = generatedPackagePath();
        var packageDir = packageDirectory(temp, packagePath);
        writeSource(packageDir, PACKAGE_INFO,
                "/*\n@NullMarked\n*/\npackage " + dotted(packagePath) + ";");

        assertTrue(unmarkedPackages(temp).contains(packageDir), "A commented annotation must not mark the package");
    }

    private static String generatedPackagePath() {
        return String.join("/", packageSegment(), packageSegment(), packageSegment());
    }

    private static String dotted(String packagePath) {
        return packagePath.replace('/', '.');
    }

    private static String packageSegment() {
        return "p" + CoreGenerators.lowerCaseWords(3, 10).next();
    }

    private static Path repositoryRoot() {
        var configured = System.getProperty("pm.root");
        if (configured != null && !configured.isBlank()) {
            var candidate = Path.of(configured).toAbsolutePath().normalize();
            if (Files.isDirectory(candidate.resolve("pm-core"))) {
                return candidate;
            }
        }
        var current = Path.of("").toAbsolutePath().normalize();
        for (var candidate = current; candidate != null; candidate = candidate.getParent()) {
            if (Files.isDirectory(candidate.resolve("pm-core"))
                    && Files.isDirectory(candidate.resolve("pm-providers"))) {
                return candidate;
            }
        }
        return fail("the root of the pm-mcp-core reactor was not found");
    }

    private static List<Path> productionRoots(Path root) {
        var roots = new ArrayList<Path>();
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                    if (!directory.equals(root) && isSkipped(directory)) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    if (directory.endsWith(PRODUCTION_SOURCE)) {
                        roots.add(directory);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        roots.sort(Comparator.naturalOrder());
        return roots;
    }

    private static boolean isSkipped(Path directory) {
        var name = directory.getFileName().toString();
        return name.startsWith(".") || "target".equals(name) || "node_modules".equals(name);
    }

    private static List<Path> unmarkedPackages(Path productionRoot) {
        if (!Files.isDirectory(productionRoot)) {
            return List.of();
        }
        try (var files = Files.walk(productionRoot)) {
            return files.filter(Files::isRegularFile)
                    .filter(file -> file.toString().endsWith(".java"))
                    .map(Path::getParent)
                    .distinct()
                    .filter(packageDir -> !isNullMarked(packageDir))
                    .sorted()
                    .toList();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static boolean isNullMarked(Path packageDir) {
        var packageInfo = packageDir.resolve(PACKAGE_INFO);
        if (!Files.isRegularFile(packageInfo)) {
            return false;
        }
        try {
            var source = Files.readString(packageInfo)
                    .replaceAll("(?s)/\\*.*?\\*/", "")
                    .replaceAll("//[^\\n]*", "");
            return NULL_MARKED_DECLARATION.matcher(source).find();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static Path packageDirectory(Path root, String name) throws IOException {
        var directory = root.resolve(name.replace('.', '/'));
        Files.createDirectories(directory);
        return directory;
    }

    private static void writeSource(Path directory, String name, String content) throws IOException {
        Files.writeString(directory.resolve(name), content);
    }
}
