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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The Maven descriptor parser reads only what a {@code pom.xml} declares literally — coordinates, packaging, the parent
 * and the {@code <modules>} reactor hierarchy — with DTD support and external entities off (Domain Extensions §
 * Server-Owned Module Discovery, Maven row). The POM texts are the fixture content, the contract of the parser.
 */
@DisplayName("Maven descriptor parser")
class PomDescriptorParserTest {

    private static final String POM = "pom.xml";

    private static PomDescriptorParser.MavenDescriptor parse(String pom) {
        return PomDescriptorParser.parse(pom.getBytes(StandardCharsets.UTF_8), POM);
    }

    @Test
    @DisplayName("reads the coordinates, packaging, parent and modules")
    void readsReactorHierarchy() {
        var descriptor = parse("""
                <?xml version="1.0" encoding="UTF-8"?>
                <project xmlns="http://maven.apache.org/POM/4.0.0">
                  <parent>
                    <groupId>de.planmarshall</groupId>
                    <artifactId>parent</artifactId>
                  </parent>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>reactor</artifactId>
                  <version>0.1.0</version>
                  <packaging>pom</packaging>
                  <modules>
                    <module>one</module>
                    <module>two</module>
                  </modules>
                </project>
                """);

        assertAll(
                () -> assertEquals("de.planmarshall", descriptor.groupId(), "The group id is read literally"),
                () -> assertEquals("reactor", descriptor.artifactId(), "The artifact id is read literally"),
                () -> assertEquals("0.1.0", descriptor.version(), "The version is read literally"),
                () -> assertEquals("pom", descriptor.packaging(), "The packaging is read literally"),
                () -> assertEquals("de.planmarshall", descriptor.parentGroupId(), "The parent group id is read"),
                () -> assertEquals("parent", descriptor.parentArtifactId(), "The parent artifact id is read"),
                () -> assertEquals(List.of("one", "two"), descriptor.modules(), "The modules are read in order"));
    }

    @Test
    @DisplayName("defaults the packaging to jar and leaves a missing parent empty")
    void defaultsPackagingAndParent() {
        var descriptor = parse("""
                <project>
                  <artifactId>leaf</artifactId>
                </project>
                """);

        assertAll(
                () -> assertEquals("jar", descriptor.packaging(), "A POM without packaging defaults to jar"),
                () -> assertNull(descriptor.parentArtifactId(), "A POM without parent carries no parent id"),
                () -> assertEquals(List.of(), descriptor.modules(), "A POM without modules declares none"));
    }

    @Test
    @DisplayName("ignores a nested project element of plugin configuration")
    void ignoresNestedProject() {
        var pom = """
                <project>
                  <artifactId>real</artifactId>
                  <build><plugins><plugin><configuration>
                    <project><artifactId>fake</artifactId><packaging>pom</packaging></project>
                  </configuration></plugin></plugins></build>
                </project>
                """;

        var descriptor = parse(pom);

        assertAll(
                () -> assertEquals("real", descriptor.artifactId(), "The root artifact id is kept"),
                () -> assertEquals("jar", descriptor.packaging(), "The nested packaging is ignored"));
    }

    @Test
    @DisplayName("joins the text events of one element")
    void joinsTextEvents() {
        var pom = "<project><artifactId>my<![CDATA[-app]]></artifactId></project>";

        assertEquals("my-app", parse(pom).artifactId(), "The split text events are joined");
    }

    @Test
    @DisplayName("refuses XML that is not well formed")
    void refusesMalformedXml() {
        var pom = "<project><artifactId>broken</artifactId>";

        assertThrows(DescriptorParseException.class, () -> parse(pom),
                "A POM that is not well formed must be refused");
    }

    @Test
    @DisplayName("ignores a modules block inside a profile")
    void ignoresProfileModules() {
        var pom = """
                <project>
                  <artifactId>reactor</artifactId>
                  <profiles>
                    <profile>
                      <modules><module>profiled</module></modules>
                    </profile>
                  </profiles>
                </project>
                """;

        var descriptor = parse(pom);

        assertEquals(List.of(), descriptor.modules(), "A profile modules block is no reactor module");
    }

    @Test
    @DisplayName("refuses a POM without an artifact id")
    void refusesMissingArtifactId() {
        var pom = "<project><groupId>de.planmarshall</groupId></project>";

        assertThrows(DescriptorParseException.class, () -> parse(pom),
                "A POM without an artifact id must be refused");
    }

    @Test
    @DisplayName("does not resolve an external entity of a DOCTYPE")
    void doesNotResolveExternalEntity() {
        var pom = """
                <?xml version="1.0"?>
                <!DOCTYPE project [ <!ENTITY leak SYSTEM "file:///etc/passwd"> ]>
                <project><artifactId>&leak;</artifactId></project>
                """;

        assertThrows(DescriptorParseException.class, () -> parse(pom),
                "An external entity must not be resolved by the parser");
    }
}
