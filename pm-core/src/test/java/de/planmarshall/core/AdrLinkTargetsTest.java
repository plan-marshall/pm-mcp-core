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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The ADR trees of the repository link only to targets that exist: every relative {@code link:}, {@code xref:} and
 * {@code include::} target of an architecture decision record that resolves inside the repository names an existing
 * file or directory. A target that resolves outside the repository root (a sibling checkout, such as the documentation
 * repository) is counted and not checked, because the sibling is no part of this build. The scan is non-vacuous: it
 * counts the ADR files and links it scanned against a known floor, and a planted control, written into a temporary
 * directory, proves that the checker reports a broken {@code link:}, {@code xref:} and {@code include::} target,
 * leaves a valid one unreported, and counts a target outside the root without checking it.
 */
@DisplayName("ADR link targets")
class AdrLinkTargetsTest {

    private static final Pattern LINK = Pattern.compile("(?:link:|xref:|include::)([^\\[\\s]+)\\[");
    private static final Pattern DOC_CITATION =
            Pattern.compile("(?<![A-Za-z0-9_./-])(doc/specification/[A-Za-z0-9_./-]+\\.adoc)");
    private static final Pattern NUMBERED_ADR = Pattern.compile("(\\d{3})-.+\\.adoc");

    /**
     * The ADR numbers of {@code pm-core/doc/adr/core-store/} that more than one file carries, each with the number of
     * its files: the debt found when the guard was added (PLAN-CL-43). It may only fall: a renumbered duplicate is
     * removed here, and no number is ever added.
     */
    private static final Map<String, Integer> DUPLICATE_NUMBER_BASELINE = Map.of(
            "104", 2, "121", 2, "126", 2, "131", 2, "132", 2, "133", 2, "140", 2);
    private static final int FILE_FLOOR = 300;
    private static final int LINK_FLOOR = 800;

    private record Scan(int files, int links, List<String> broken) {
    }

    private static Path repositoryRoot() {
        try {
            var location = Path.of(AdrLinkTargetsTest.class.getProtectionDomain().getCodeSource().getLocation()
                    .toURI());
            var module = location.getParent().getParent();
            return module.getParent().toAbsolutePath().normalize();
        } catch (URISyntaxException e) {
            throw new IllegalStateException("the test class location is not a file URI", e);
        }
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
    @DisplayName("every relative link in the ADR tree resolves to an existing file or directory")
    void everyAdrLinkResolves() throws Exception {
        var root = repositoryRoot();
        var scan = scan(root);

        assertAll("ADR link scan",
                () -> assertEquals(List.of(), scan.broken(), "every ADR link resolves to an existing path"),
                () -> assertTrue(scan.files() >= FILE_FLOOR,
                        "the scan examined at least the known floor of ADR files: " + scan.files()),
                () -> assertTrue(scan.links() >= LINK_FLOOR,
                        "the scan examined at least the known floor of links: " + scan.links()));
    }

    @Test
    @DisplayName("a planted broken link:, xref: and include:: is reported, a valid or outside-root target is not")
    void plantedBrokenLinkIsReported(@TempDir Path temp) throws Exception {
        var adrDir = Files.createDirectories(temp.resolve("doc/adr"));
        var brokenFile = adrDir.resolve("broken.adoc");
        // contract: the three macros of the checker's grammar, each with a target that does not exist
        Files.writeString(brokenFile,
                "link:missing.adoc[missing]\nxref:absent.adoc#anchor[absent]\ninclude::missing.txt[]\n");
        var validFile = adrDir.resolve("valid.adoc");
        Files.writeString(validFile, "link:broken.adoc[exists]\nxref:broken.adoc#anchor[exists]\n");
        var outsideFile = adrDir.resolve("outside.adoc");
        Files.writeString(outsideFile, "xref:../../../sibling/absent.adoc[outside the root]\n");
        var reportedIn = temp.relativize(brokenFile);
        var broken = new ArrayList<String>();
        collectBrokenLinks(temp, brokenFile, broken, new int[2]);
        var valid = new ArrayList<String>();
        var validCounts = new int[2];
        collectBrokenLinks(temp, validFile, valid, validCounts);
        var outside = new ArrayList<String>();
        var outsideCounts = new int[2];
        collectBrokenLinks(temp, outsideFile, outside, outsideCounts);

        assertAll("planted control",
                () -> assertEquals(List.of(reportedIn + " -> missing.adoc", reportedIn + " -> absent.adoc#anchor",
                        reportedIn + " -> missing.txt"), broken, "each planted broken target is reported"),
                () -> assertTrue(valid.isEmpty(), "a planted valid link is not reported"),
                () -> assertEquals(2, validCounts[1], "both planted valid links are counted"),
                () -> assertTrue(outside.isEmpty(), "a target outside the root is not checked"),
                () -> assertEquals(1, outsideCounts[1], "the target outside the root is counted"));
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

    @Test
    @DisplayName("no ADR number of core-store is carried by two files beyond the pinned baseline")
    void coreStoreAdrNumbersAreUniqueBeyondTheBaseline() throws Exception {
        var directory = repositoryRoot().resolve("pm-core/doc/adr/core-store");
        var filesPerNumber = new TreeMap<String, Integer>();
        try (var files = Files.list(directory)) {
            for (var file : files.toList()) {
                var matcher = NUMBERED_ADR.matcher(file.getFileName().toString());
                if (matcher.matches()) {
                    filesPerNumber.merge(matcher.group(1), 1, Integer::sum);
                }
            }
        }
        filesPerNumber.values().removeIf(count -> count < 2);

        assertEquals(new TreeMap<>(DUPLICATE_NUMBER_BASELINE), filesPerNumber,
                "the duplicate ADR numbers are the pinned baseline");
    }

    private static Scan scan(Path root) throws IOException {
        var broken = new ArrayList<String>();
        var counts = new int[2];
        for (var directory : adrDirectories(root)) {
            try (var files = Files.walk(directory)) {
                for (var file : files.filter(path -> path.toString().endsWith(".adoc")).toList()) {
                    counts[0]++;
                    collectBrokenLinks(root, file, broken, counts);
                }
            }
        }
        return new Scan(counts[0], counts[1], List.copyOf(broken));
    }

    private static void collectBrokenLinks(Path root, Path file, List<String> broken, int[] counts)
            throws IOException {
        var text = Files.readString(file).replaceAll("`[^`]*`", "");
        var matcher = LINK.matcher(text);
        while (matcher.find()) {
            var target = matcher.group(1);
            var fragment = target.indexOf('#');
            var path = fragment < 0 ? target : target.substring(0, fragment);
            if (path.isEmpty() || path.contains("://") || path.startsWith("mailto:") || path.startsWith("{")) {
                continue;
            }
            counts[1]++;
            var resolved = file.getParent().resolve(path).normalize();
            if (resolved.startsWith(root) && !Files.exists(resolved)) {
                broken.add(root.relativize(file) + " -> " + target);
            }
        }
    }
}
