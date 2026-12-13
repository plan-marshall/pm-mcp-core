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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes a fixture repository into a temporary directory. The descriptor texts are the fixture content, the contract
 * of the parser under test, not generated data.
 */
final class DiscoveryFixtures {

    private DiscoveryFixtures() {
    }

    /**
     * @param root     the fixture root
     * @param relative the file's repository-relative path
     * @param content  the file content
     * @return the written file
     * @throws IOException if the file cannot be written
     */
    static Path file(Path root, String relative, String content) throws IOException {
        var path = root.resolve(relative);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content, StandardCharsets.UTF_8);
        return path;
    }

    /**
     * @param root     the fixture root
     * @param relative the directory's repository-relative path
     * @return the created directory
     * @throws IOException if the directory cannot be created
     */
    static Path directory(Path root, String relative) throws IOException {
        return Files.createDirectories(root.resolve(relative));
    }

    /**
     * Creates a symbolic link inside the fixture root. The link target is the fixture's own, so a test can point it
     * outside the root and prove that the confined read refuses it.
     *
     * @param root     the fixture root
     * @param relative the link's repository-relative path
     * @param target   the link target
     * @return the created link
     * @throws IOException if the link cannot be created
     */
    static Path symlink(Path root, String relative, Path target) throws IOException {
        var link = root.resolve(relative);
        Files.createDirectories(link.getParent());
        return Files.createSymbolicLink(link, target);
    }
}
