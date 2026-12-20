/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The secure read of the architecture enrichment file (Domain Extensions § Configuration File Kinds, Architecture
 * enrichment; ADR core-architecture/007): the canonical path is confined to the project root, the read is bound to
 * the checked directory through a secure directory stream without following links, and a filesystem without one
 * refuses as {@code unreadable_document}. The fixture paths are the contract of the read.
 */
@EnableGeneratorController
@DisplayName("The enrichment file secure read")
class EnrichmentFileSecureReadTest {

    private static String module() {
        return Generators.letterStrings(6, 10).next().toLowerCase(Locale.ROOT);
    }

    private static String document(String module) {
        return "{\"format_version\": 1, \"module_path\": \"" + module + "\", \"responsibility\": \"does things\"}";
    }

    private static Path write(Path root, String module) throws IOException {
        var file = root.resolve(EnrichmentFile.relativePath(module));
        Files.createDirectories(file.getParent());
        Files.writeString(file, document(module), StandardCharsets.UTF_8);
        return file;
    }

    @Test
    @DisplayName("a symlink to a file inside the root reads like the same file unlinked")
    void readsASymlinkInsideTheRoot(@TempDir Path root, @TempDir Path controlRoot) throws Exception {
        var realModule = module();
        var linkedModule = module();
        var real = write(root, realModule);
        Files.writeString(real, document(linkedModule), StandardCharsets.UTF_8);
        var linked = root.resolve(EnrichmentFile.relativePath(linkedModule));
        Files.createDirectories(linked.getParent());
        Files.createSymbolicLink(linked, linked.getParent().relativize(real));
        write(controlRoot, linkedModule);

        var linkedReading = EnrichmentFile.read(root, linkedModule, linkedModule);
        var controlReading = EnrichmentFile.read(controlRoot, linkedModule, linkedModule);

        assertAll("A link inside the root reads like the unlinked file",
                () -> assertInstanceOf(EnrichmentFile.Reading.Present.class, linkedReading,
                        "The link inside the root is read: " + linkedReading),
                () -> assertInstanceOf(EnrichmentFile.Reading.Present.class, controlReading,
                        "The unlinked control file is read"),
                () -> assertEquals(((EnrichmentFile.Reading.Present) controlReading).enrichment(),
                        ((EnrichmentFile.Reading.Present) linkedReading).enrichment(),
                        "The linked file yields the same enrichment"));
    }

    @Test
    @DisplayName("a symlink to a file outside the root is refused outside_project_root")
    void refusesASymlinkOutsideTheRoot(@TempDir Path root, @TempDir Path outside) throws Exception {
        var module = module();
        var target = outside.resolve("enriched.json");
        Files.writeString(target, document(module), StandardCharsets.UTF_8);
        var link = root.resolve(EnrichmentFile.relativePath(module));
        Files.createDirectories(link.getParent());
        Files.createSymbolicLink(link, target);

        var reading = EnrichmentFile.read(root, module, module);

        var refused = assertInstanceOf(EnrichmentFile.Reading.Refused.class, reading,
                "The link outside the root is refused");
        assertEquals(EnrichmentFile.Refusal.OUTSIDE_PROJECT_ROOT, refused.refusal().rule(),
                "The refusal names outside_project_root");
    }

    @Test
    @DisplayName("a symlinked .marshall directory outside the root is refused outside_project_root")
    void refusesASymlinkedMarshallDirectoryOutsideTheRoot(@TempDir Path root, @TempDir Path outside)
            throws Exception {
        var module = module();
        var target = outside.resolve(EnrichmentFile.RELATIVE_DIRECTORY).resolve(module).resolve("enriched.json");
        Files.createDirectories(target.getParent());
        Files.writeString(target, document(module), StandardCharsets.UTF_8);
        Files.createSymbolicLink(root.resolve(".marshall"), outside.resolve(".marshall"));

        var reading = EnrichmentFile.read(root, module, module);

        var refused = assertInstanceOf(EnrichmentFile.Reading.Refused.class, reading,
                "The symlinked .marshall tree is refused");
        assertEquals(EnrichmentFile.Refusal.OUTSIDE_PROJECT_ROOT, refused.refusal().rule(),
                "The refusal names outside_project_root");
    }

    @Test
    @DisplayName("a symlinked .marshall directory inside the root is read")
    void readsASymlinkedMarshallDirectoryInsideTheRoot(@TempDir Path root) throws Exception {
        var module = module();
        var store = root.resolve("real-marshall");
        var target = store.resolve("project-architecture").resolve(module).resolve("enriched.json");
        Files.createDirectories(target.getParent());
        Files.writeString(target, document(module), StandardCharsets.UTF_8);
        Files.createSymbolicLink(root.resolve(".marshall"), root.relativize(store));

        var reading = EnrichmentFile.read(root, module, module);

        assertInstanceOf(EnrichmentFile.Reading.Present.class, reading,
                "The symlinked .marshall tree inside the root is read");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("an unreadable document is refused unreadable_document")
    void refusesAnUnreadableDocument(@TempDir Path root) throws Exception {
        Assumptions.assumeFalse("root".equals(System.getProperty("user.name")),
                "root reads a mode-000 file");
        var module = module();
        var file = write(root, module);
        var permissions = Files.getPosixFilePermissions(file);
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("---------"));
            var reading = EnrichmentFile.read(root, module, module);

            var refused = assertInstanceOf(EnrichmentFile.Reading.Refused.class, reading,
                    "The unreadable document is refused");
            assertEquals(EnrichmentFile.Refusal.UNREADABLE_DOCUMENT, refused.refusal().rule(),
                    "The refusal names unreadable_document");
        } finally {
            Files.setPosixFilePermissions(file, permissions);
        }
    }

    @Test
    @DisplayName("a filesystem without a SecureDirectoryStream refuses unreadable_document")
    void refusesWithoutASecureDirectoryStream(@TempDir Path temp) throws Exception {
        var module = module();
        var zip = temp.resolve("project.zip");
        try (var fileSystem = FileSystems.newFileSystem(URI.create("jar:" + zip.toUri()), Map.of("create", "true"))) {
            var root = fileSystem.getPath("/");
            var file = root.resolve(EnrichmentFile.relativePath(module));
            Files.createDirectories(file.getParent());
            Files.writeString(file, document(module), StandardCharsets.UTF_8);

            var reading = EnrichmentFile.read(root, module, module);

            var refused = assertInstanceOf(EnrichmentFile.Reading.Refused.class, reading,
                    "A filesystem without a secure directory stream refuses");
            assertEquals(EnrichmentFile.Refusal.UNREADABLE_DOCUMENT, refused.refusal().rule(),
                    "The refusal names unreadable_document");
        }
    }

    @ParameterizedTest(name = "module id [{0}]")
    @ValueSource(strings = {"../escape", "a/b", "bad char", "", "-leading", ".."})
    @DisplayName("refuses a module id outside the identifier grammar before building a path")
    void refusesAnInvalidModuleId(String invalidModule, @TempDir Path root) {
        var reading = EnrichmentFile.read(root, invalidModule, invalidModule);

        var refused = assertInstanceOf(EnrichmentFile.Reading.Refused.class, reading,
                "The invalid module id is refused");
        assertEquals("invalid_module_id", refused.refusal().rule(),
                "The refusal names invalid_module_id");
    }

    @Test
    @DisplayName("accepts a module id with consecutive dots inside a component")
    void acceptsConsecutiveDotsInsideAModuleId(@TempDir Path root) throws Exception {
        var module = module() + ".." + module();
        write(root, module);

        var reading = EnrichmentFile.read(root, module, module);

        assertInstanceOf(EnrichmentFile.Reading.Present.class, reading,
                "The dotted module id is accepted");
    }

    @Test
    @DisplayName("reports an InvalidPathException as its own rule, not as not_regular_file")
    void reportsAnInvalidPathAsItsOwnRule() {
        var module = module();
        Path root = createMock(Path.class);
        expect(root.resolve(anyString())).andThrow(new InvalidPathException("enriched.json", "invalid path"));
        replay(root);

        var reading = EnrichmentFile.read(root, module, module);

        var refused = assertInstanceOf(EnrichmentFile.Reading.Refused.class, reading,
                "The invalid path is refused");
        assertEquals("invalid_path", refused.refusal().rule(),
                "The refusal names invalid_path");
    }
}
