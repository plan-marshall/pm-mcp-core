/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * The unit files of the test resources of the module, listed from the directories so that a unit added later is read
 * without a change here.
 */
final class UnitFiles {

    /** The directory of the units the parser of the product refuses. */
    static final String MALFORMED = "dsl/malformed";

    private static final String SUFFIX = ".pmwf";

    private UnitFiles() {
    }

    /**
     * Lists every unit of the test resources that the parser of the product reads.
     *
     * @return the classpath resources of the units outside {@link #MALFORMED}, sorted
     */
    static List<String> readable() {
        return all().stream().filter(resource -> !resource.startsWith(MALFORMED + "/")).toList();
    }

    /**
     * Lists the units the parser of the product refuses.
     *
     * @return the classpath resources of the units below {@link #MALFORMED}, sorted
     */
    static List<String> malformed() {
        return all().stream().filter(resource -> resource.startsWith(MALFORMED + "/")).toList();
    }

    /**
     * Reads a unit.
     *
     * @param resource the classpath resource
     * @return its text
     */
    static String read(String resource) {
        try {
            return Files.readString(root().resolve(resource), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> all() {
        var root = root();
        try (var files = Files.walk(root)) {
            return files.filter(path -> path.getFileName().toString().endsWith(SUFFIX))
                    .map(path -> root.relativize(path).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path root() {
        var marker = Objects.requireNonNull(UnitFiles.class.getClassLoader().getResource(MALFORMED), MALFORMED);
        try {
            return Path.of(marker.toURI()).getParent().getParent();
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }
}
