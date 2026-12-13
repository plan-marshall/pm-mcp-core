/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.NodeList;

/**
 * The dependency set of {@code pm-core}: the registry seam names no library type, so the module declares no metrics
 * library, and its POM stays the closed set the repository allows (Runtime Lifecycle Specification § The Runtime's
 * Metrics; operator decision 2026-11-30; ADR {@code core-config/011}).
 * <p>
 * The module's POM path and every artifact id in it are wire contracts of this test.
 */
@DisplayName("Core dependency set")
class CoreDependencySetTest {

    private static final Path POM = Path.of("pom.xml");

    /**
     * The module's declared dependencies at the head this plan started at: the foundation's own coordinates, the
     * coding-skill dependencies the repository allows, the JSON reader and the YAML reader it already carries, and the
     * test libraries. A new entry means a new decision, and this test is where it is taken.
     */
    private static final Set<String> DECLARED = Set.of("lombok", "pm-api", "cui-java-tools", "jspecify",
            "jackson-core", "snakeyaml", "cui-test-juli-logger", "cui-test-generator", "cui-test-value-objects",
            "cui-test-mockwebserver-junit5", "junit-jupiter", "json-schema-validator", "archunit-junit5", "easymock");

    private static Set<String> declaredArtifacts() throws Exception {
        var document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(POM.toFile());
        var nodes = (NodeList) XPathFactory.newInstance().newXPath()
                .evaluate("/project/dependencies/dependency/artifactId", document, XPathConstants.NODESET);
        var artifacts = new TreeSet<String>();
        for (var index = 0; index < nodes.getLength(); index++) {
            artifacts.add(nodes.item(index).getTextContent().trim());
        }
        return artifacts;
    }

    @Test
    @DisplayName("declares no metrics library, so the seam names no type of one")
    void noMetricsLibrary() throws Exception {
        var artifacts = declaredArtifacts();
        var pom = Files.readString(POM);

        assertFalse(artifacts.stream().anyMatch(artifact -> artifact.contains("micrometer")),
                "the module should declare no micrometer artifact");
        assertFalse(pom.contains("io.micrometer"), "the module's POM should name no micrometer group");
        assertFalse(artifacts.stream().anyMatch(artifact -> artifact.contains("quarkus")),
                "the module should declare no quarkus artifact");
    }

    @Test
    @DisplayName("declares exactly the dependency set the repository allows")
    void closedDependencySet() throws Exception {
        assertEquals(new TreeSet<>(DECLARED), declaredArtifacts(),
                "the module's POM should declare the closed dependency set");
    }
}
