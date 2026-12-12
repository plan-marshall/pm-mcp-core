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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The documentation scan yields one {@code documentation} module for a {@code doc/} or {@code docs/} directory holding
 * {@code .adoc} or {@code .md} files, or for a root {@code README.adoc}, with its outbound cross-document references
 * (Domain Extensions § Server-Owned Module Discovery, Documentation row). The fixture tree is the contract.
 */
@DisplayName("Documentation scan")
class DocumentationScanTest {

    @Test
    @DisplayName("yields the doc module and its component references")
    void yieldsDocModuleAndReferences(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "doc/guide.adoc", "see link:../doc/reference.adoc[the reference]\n");
        DiscoveryFixtures.file(root, "doc/reference.adoc", "reference\n");

        var module = Objects.requireNonNull(DocumentationScan.scan(root).module());

        assertAll(
                () -> assertEquals("doc", module.documentationRoot(), "The doc directory is the root"),
                () -> assertTrue(module.componentRefs().contains("doc/reference.adoc"),
                        "The cross-document reference is materialized"));
    }

    @Test
    @DisplayName("reads a Markdown link in a docs directory")
    void readsMarkdownLink(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "docs/one.md", "[two](two.md)\n");
        DiscoveryFixtures.file(root, "docs/two.md", "# two\n");

        var module = Objects.requireNonNull(DocumentationScan.scan(root).module());

        assertEquals(List.of("docs/two.md"), module.componentRefs(),
                "The Markdown link target is materialized");
    }

    @Test
    @DisplayName("falls back to a root README.adoc")
    void fallsBackToReadme(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "README.adoc", "readme\n");

        var module = Objects.requireNonNull(DocumentationScan.scan(root).module());

        assertEquals(".", module.documentationRoot(), "A root readme is the documentation root");
    }

    @Test
    @DisplayName("yields nothing for a project without documentation")
    void yieldsNothingWithoutDocumentation(@TempDir Path root) {
        assertNull(DocumentationScan.scan(root).module(),
                "An empty project carries no documentation module");
    }

    @Test
    @DisplayName("reads at most the documented number of documents")
    void readsAtMostTheDocumentedNumber(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "doc/target.adoc", "target\n");
        for (var index = 0; index < DocumentationScan.MAX_FILES; index++) {
            DiscoveryFixtures.file(root, "doc/a%04d.adoc".formatted(index), "");
        }
        DiscoveryFixtures.file(root, "doc/z-extra.adoc", "link:target.adoc[target]\n");

        var module = Objects.requireNonNull(DocumentationScan.scan(root).module());

        assertFalse(module.componentRefs().contains("doc/target.adoc"),
                "A document beyond the scan bound is not read");
    }
}
