/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The ADR trees of the repository link only to targets that exist: every relative {@code link:} macro in an
 * architecture decision record resolves to a file or directory inside the repository.
 */
@DisplayName("ADR link targets")
class AdrLinkTargetsTest {

    private static final Pattern LINK = Pattern.compile("link:([^\\[\\s]+)\\[");
    private static final Pattern DOC_CITATION =
            Pattern.compile("(?<![A-Za-z0-9_./-])(doc/specification/[A-Za-z0-9_./-]+\\.adoc)");

    private static Path repositoryRoot() {
        return Path.of("..").toAbsolutePath().normalize();
    }

    private static List<Path> adrDirectories(Path root) throws IOException {
        var directories = new ArrayList<Path>();
        addIfDirectory(directories, root.resolve("doc/adr"));
        for (var module : List.of("pm-core", "pm-runtime", "pm-workflow")) {
            addIfDirectory(directories, root.resolve(module).resolve("doc/adr"));
        }
        var providers = root.resolve("pm-providers");
        if (Files.isDirectory(providers)) {
            try (var children = Files.list(providers)) {
                children.forEach(provider -> addIfDirectory(directories, provider.resolve("doc/adr")));
            }
        }
        return directories;
    }

    private static void addIfDirectory(List<Path> directories, Path candidate) {
        if (Files.isDirectory(candidate)) {
            directories.add(candidate);
        }
    }

    @Test
    @DisplayName("every relative link in the ADR tree resolves to an existing path")
    void everyAdrLinkResolves() throws Exception {
        var root = repositoryRoot();
        var broken = new ArrayList<String>();
        for (var directory : adrDirectories(root)) {
            try (var files = Files.walk(directory)) {
                for (var file : files.filter(path -> path.toString().endsWith(".adoc")).toList()) {
                    collectBrokenLinks(root, file, broken);
                }
            }
        }
        assertEquals(List.of(), broken, "every ADR link resolves to an existing path");
    }

    @Test
    @DisplayName("every doc/specification citation in the ADR tree names an existing file")
    void everyAdrDocPathCitationResolves() throws Exception {
        var root = repositoryRoot();
        var broken = new ArrayList<String>();
        for (var directory : adrDirectories(root)) {
            try (var files = Files.walk(directory)) {
                for (var file : files.filter(path -> path.toString().endsWith(".adoc")).toList()) {
                    var matcher = DOC_CITATION.matcher(Files.readString(file));
                    while (matcher.find()) {
                        var cited = matcher.group(1);
                        // module-structure.adoc lives in the documentation repository, not here.
                        if ("doc/specification/module-structure.adoc".equals(cited)) {
                            continue;
                        }
                        if (!Files.isRegularFile(root.resolve(cited))) {
                            broken.add(root.relativize(file) + " -> " + cited);
                        }
                    }
                }
            }
        }
        assertEquals(List.of(), broken, "every doc path citation resolves to a file");
    }

    private static void collectBrokenLinks(Path root, Path file, List<String> broken) throws IOException {
        var matcher = LINK.matcher(Files.readString(file));
        while (matcher.find()) {
            var target = matcher.group(1);
            var fragment = target.indexOf('#');
            var path = fragment < 0 ? target : target.substring(0, fragment);
            if (path.isEmpty() || path.contains("://") || path.startsWith("mailto:")) {
                continue;
            }
            var resolved = file.getParent().resolve(path).normalize();
            if (path.endsWith(".adoc") && resolved.startsWith(root) && !Files.exists(resolved)) {
                broken.add(root.relativize(file) + " -> " + target);
            }
        }
    }
}
