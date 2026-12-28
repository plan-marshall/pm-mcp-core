/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.domain.DomainOverrides.Refusal;
import de.planmarshall.core.domain.DomainOverrides.Refusal.Reason;
import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link DomainOverridesReader} reads the sparse team file {@code .marshall/config/domains.json} of Store Schemas § Team
 * File {@code domains.json}: an absent file is no overrides, every declared member is read to its value, and a document
 * outside the closed schema — malformed JSON, another format version, a member the schema does not declare, a domain id
 * no catalogue holds, a detection glob that does not parse — is refused with its closed reason, never read as "no
 * overrides" (Domain Extensions § Configuration; Core Domain Developer Guide).
 * <p>
 * The fixture documents are written for the test into a fixture project root, and the domain ids and the globs are
 * generated or declared: the member names, the format version and the profile enumeration are the wire format, and the
 * test says so where it uses one literally.
 */
@EnableGeneratorController
@DisplayName("Domains override reader")
class DomainOverridesReaderTest {

    private static final String RELATIVE_PATH = ".marshall/config/domains.json";

    @TempDir
    Path projectRoot;

    private static String domainId() {
        return "d" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private static String glob() {
        return "**/*." + CoreGenerators.lowerCaseWords(1, 4).next();
    }

    private static DomainDescriptor descriptor(String domainId) {
        return DomainDescriptor.builder()
                .formatVersion(1)
                .domainId(domainId)
                .displayName(CoreGenerators.lowerCaseWords(3, 12).next())
                .alwaysOn(false)
                .providesFileGlobs(List.of("**/*.java"))
                .skillsByProfile(Map.of())
                .minimalProfiles(Set.of())
                .applicabilityRules(List.of())
                .techniquePreconditions(List.of())
                .edgeResolvers(Set.of())
                .claimPaths(List.of())
                .domainVerbs(Set.of())
                .build();
    }

    private static DomainCatalog catalog(String... domainIds) {
        return DomainCatalog.of(Arrays.stream(domainIds).map(DomainOverridesReaderTest::descriptor).toList());
    }

    private void write(String document) throws IOException {
        var path = projectRoot.resolve(RELATIVE_PATH);
        Files.createDirectories(path.getParent());
        Files.writeString(path, document, UTF_8);
    }

    private Refusal refused(DomainCatalog catalog) {
        return assertThrows(Refusal.class, () -> DomainOverridesReader.read(projectRoot, catalog),
                "The override file is refused as a whole");
    }

    @Nested
    @DisplayName("accepts")
    class Accepts {

        @Test
        @DisplayName("an absent file as no overrides")
        void absentFileIsNoOverrides() {
            var held = domainId();
            var overrides = DomainOverridesReader.read(projectRoot, catalog(held));

            assertAll("The absent override file",
                    () -> assertTrue(overrides.domains().isEmpty(), "No domain carries an override"),
                    () -> assertEquals(DomainOverrides.FORMAT_VERSION, overrides.formatVersion(),
                            "The format version is the compiled one"),
                    () -> assertFalse(overrides.isDisabled(held), "A domain without an override is not disabled"),
                    () -> assertFalse(overrides.isEnabled(held), "A domain without an override is not forced"),
                    () -> assertFalse(overrides.alwaysOn(held, false), "The descriptor default stays the floor"),
                    () -> assertEquals(List.of("**/*.java"), overrides.detectionGlobs(held, List.of("**/*.java")),
                            "The descriptor globs stay the detection globs"),
                    () -> assertTrue(overrides.disabledProfiles(held).isEmpty(), "No profile is disabled"));
        }

        @Test
        @DisplayName("every member of an override entry to its value")
        void everyMemberIsRead() throws Exception {
            var held = domainId();
            var first = glob();
            var second = glob();
            while (second.equals(first)) {
                second = glob();
            }
            var other = second;
            write("""
                    {
                      "format_version": 1,
                      "domains": {
                        "%s": {
                          "enabled": false,
                          "always_on": true,
                          "file_globs": ["%s", "%s"],
                          "disabled_profiles": ["quality", "security"]
                        }
                      }
                    }
                    """.formatted(held, first, other));

            var overrides = DomainOverridesReader.read(projectRoot, catalog(held));
            var override = overrides.override(held).orElseThrow();

            assertAll("The declared override",
                    () -> assertEquals(1, overrides.formatVersion(), "The format version is the file's"),
                    () -> assertEquals(Boolean.FALSE, override.enabled(), "The enabled member is read"),
                    () -> assertEquals(Boolean.TRUE, override.alwaysOn(), "The always-on member is read"),
                    () -> assertEquals(List.of(first, other), override.fileGlobs(),
                            "The detection globs keep their order"),
                    () -> assertEquals(Set.of(ActivatableProfile.QUALITY, ActivatableProfile.SECURITY),
                            override.disabledProfiles(), "The disabled profiles are the declared ones"));
        }

        @Test
        @DisplayName("the override as the detection's values")
        void overrideSuppliesTheDetectionValues() throws Exception {
            var held = domainId();
            var replacement = glob();
            write("""
                    {
                      "format_version": 1,
                      "domains": {
                        "%s": {
                          "enabled": false,
                          "always_on": true,
                          "file_globs": ["%s"],
                          "disabled_profiles": ["quality"]
                        }
                      }
                    }
                    """.formatted(held, replacement));

            var overrides = DomainOverridesReader.read(projectRoot, catalog(held));

            assertAll("The resolved override values",
                    () -> assertTrue(overrides.isDisabled(held), "An explicit false disables the domain"),
                    () -> assertTrue(overrides.alwaysOn(held, false), "The override wins over the descriptor"),
                    () -> assertEquals(List.of(replacement), overrides.detectionGlobs(held, List.of("**/*.java")),
                            "The override replaces the descriptor's globs"),
                    () -> assertEquals(Set.of(ActivatableProfile.QUALITY), overrides.disabledProfiles(held),
                            "The override carries the disabled profiles"));
        }

        @Test
        @DisplayName("a file that declares no domain entry")
        void emptyDomainsObjectIsNoOverride() throws Exception {
            write("""
                    { "format_version": 1, "domains": {} }
                    """);

            var overrides = DomainOverridesReader.read(projectRoot, catalog(domainId()));

            assertTrue(overrides.domains().isEmpty(), "An empty domains object overrides nothing");
        }
    }

    @Nested
    @DisplayName("bounded read")
    class BoundedRead {

        @Test
        @DisplayName("requests at most the bound plus one byte from the stream")
        void requestsAtMostBoundPlusOneByte() throws Exception {
            InputStream stream = createMock(InputStream.class);
            expect(stream.readNBytes(DescriptorReader.MAX_BYTES + 1))
                    .andReturn(new byte[DescriptorReader.MAX_BYTES + 1]);
            replay(stream);

            var refusal = assertThrows(Refusal.class, () -> DomainOverridesReader.readBounded(stream),
                    "An oversized stream is refused");

            assertAll("The bounded read",
                    () -> assertEquals(Reason.UNREADABLE, refusal.outcome(), "The oversized stream is unreadable"),
                    () -> assertTrue(refusal.detail().contains("override file"),
                            "The refusal names the override file"));
            verify(stream);
        }

        @Test
        @DisplayName("the path-level read drives a strict stream double through readNBytes")
        void pathLevelReadUsesReadNBytes() throws Exception {
            InputStream stream = createMock(InputStream.class);
            var content = new byte[]{'{', '}'};
            expect(stream.readNBytes(DescriptorReader.MAX_BYTES + 1)).andReturn(content);
            stream.close();
            expectLastCall();
            replay(stream);

            var read = DomainOverridesReader.read(Path.of("domains.json"), path -> stream);

            assertAll("The path-level bounded read",
                    () -> assertEquals(2, read.length, "The strict stream content is returned"),
                    () -> assertEquals((byte) '{', read[0], "The first byte is preserved"));
            verify(stream);
        }
    }

    @Nested
    @DisplayName("refuses")
    class Refuses {

        @Test
        @DisplayName("a malformed document, never as no overrides")
        void malformedDocumentIsRefused() throws Exception {
            write("""
                    { "format_version": 1, "domains": {
                    """);

            var refusal = refused(catalog(domainId()));

            assertAll("The malformed override file",
                    () -> assertEquals(Reason.UNREADABLE, refusal.outcome(), "A malformed file is unreadable"),
                    () -> assertTrue(refusal.getMessage().contains(RELATIVE_PATH), "The refusal names the file"));
        }

        @Test
        @DisplayName("another format version")
        void otherFormatVersionIsRefused() throws Exception {
            write("""
                    { "format_version": 2, "domains": {} }
                    """);

            var refusal = refused(catalog(domainId()));

            assertAll("The foreign format version",
                    () -> assertEquals(Reason.INVALID, refusal.outcome(), "A foreign version is invalid"),
                    () -> assertEquals("/format_version", refusal.pointer(),
                            "The refusal points at the format version"));
        }

        @Test
        @DisplayName("a member the schema does not declare")
        void unknownMemberIsRefused() throws Exception {
            var held = domainId();
            write("""
                    { "format_version": 1, "domains": { "%s": { "enabledd": true } } }
                    """.formatted(held));

            var refusal = refused(catalog(held));

            assertAll("The unknown override member",
                    () -> assertEquals(Reason.INVALID, refusal.outcome(), "An unknown member is invalid"),
                    () -> assertTrue(refusal.pointer().endsWith("/enabledd"), "The refusal points at the member"));
        }

        @Test
        @DisplayName("a domain id no catalogue holds")
        void unknownDomainIsRefused() throws Exception {
            var held = domainId();
            var absent = held + "x";
            write("""
                    { "format_version": 1, "domains": { "%s": { "enabled": true } } }
                    """.formatted(absent));

            var refusal = refused(catalog(held));

            assertAll("The override of an unheld domain",
                    () -> assertEquals(Reason.UNKNOWN_DOMAIN, refusal.outcome(),
                            "An override of no held domain is unknown"),
                    () -> assertTrue(refusal.detail().contains(absent), "The refusal names the domain id"));
        }

        @Test
        @DisplayName("a detection glob that does not parse")
        void blankGlobIsRefused() throws Exception {
            var held = domainId();
            write("""
                    { "format_version": 1, "domains": { "%s": { "file_globs": ["  "] } } }
                    """.formatted(held));

            var refusal = refused(catalog(held));

            assertAll("The unparsable detection glob",
                    () -> assertEquals(Reason.INVALID, refusal.outcome(), "A blank glob is invalid"),
                    () -> assertTrue(refusal.pointer().endsWith("/file_globs/0"),
                            "The refusal points at the glob"));
        }

        @Test
        @DisplayName("a document above the reader's byte bound")
        void oversizedDocumentIsRefused() throws Exception {
            write("{ \"format_version\": 1, \"padding\": \"%s\" }".formatted("a".repeat(DescriptorReader.MAX_BYTES)));

            var refusal = refused(catalog(domainId()));

            assertAll("The oversized override file",
                    () -> assertEquals(Reason.UNREADABLE, refusal.outcome(), "An oversized file is unreadable"),
                    () -> assertTrue(refusal.detail().contains("override file"),
                            "The refusal names the override file"));
        }

        @Test
        @DisplayName("a detection glob that occurs twice")
        void duplicateGlobIsRefused() throws Exception {
            var held = domainId();
            var glob = glob();
            write("""
                    { "format_version": 1, "domains": { "%s": { "file_globs": ["%s", "%s"] } } }
                    """.formatted(held, glob, glob));

            var refusal = refused(catalog(held));

            assertAll("The repeated detection glob",
                    () -> assertEquals(Reason.INVALID, refusal.outcome(), "A repeated glob is invalid"),
                    () -> assertTrue(refusal.pointer().endsWith("/file_globs/1"),
                            "The refusal points at the second glob"));
        }

        @Test
        @DisplayName("a disabled profile that occurs twice")
        void duplicateProfileIsRefused() throws Exception {
            var held = domainId();
            write("""
                    { "format_version": 1, "domains": { "%s": { "disabled_profiles": ["quality", "quality"] } } }
                    """.formatted(held));

            var refusal = refused(catalog(held));

            assertAll("The repeated disabled profile",
                    () -> assertEquals(Reason.INVALID, refusal.outcome(), "A repeated profile is invalid"),
                    () -> assertTrue(refusal.pointer().endsWith("/disabled_profiles/1"),
                            "The refusal points at the second profile"));
        }

        @Test
        @DisplayName("an entry that is no regular file")
        void nonRegularEntryIsRefused() throws Exception {
            Files.createDirectories(projectRoot.resolve(RELATIVE_PATH));

            var refusal = refused(catalog(domainId()));

            assertAll("The non-regular override entry",
                    () -> assertEquals(Reason.UNREADABLE, refusal.outcome(), "A directory is unreadable"),
                    () -> assertTrue(refusal.detail().contains("regular file"),
                            "The refusal names the entry's kind"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a broken symbolic link")
        void brokenSymlinkIsRefused() throws Exception {
            var path = projectRoot.resolve(RELATIVE_PATH);
            Files.createDirectories(path.getParent());
            Files.createSymbolicLink(path, projectRoot.resolve("absent.json"));

            var refusal = refused(catalog(domainId()));

            assertAll("The broken override link",
                    () -> assertEquals(Reason.UNREADABLE, refusal.outcome(), "A broken link is unreadable"),
                    () -> assertTrue(refusal.detail().contains("regular file"),
                            "The refusal names the entry's kind"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.domain.DomainOverridesReaderTest#documentsOutsideTheSchema")
        @DisplayName("a document outside the closed schema, at the member that breaks it")
        void documentOutsideTheSchemaIsRefused(String label, String template, String pointer, String detail)
                throws Exception {
            var held = domainId();
            write(template.replace("HELD", held));

            var refusal = refused(catalog(held));

            assertAll("The refusal of " + label,
                    () -> assertEquals(Reason.INVALID, refusal.outcome(), "The document is invalid"),
                    () -> assertEquals(pointer.replace("HELD", held), refusal.pointer(),
                            "The refusal points at the broken member"),
                    () -> assertEquals(detail, refusal.detail(), "The refusal says what breaks the schema"));
        }

        @Test
        @DisplayName("a glob of 257 characters, while one of exactly 256 is read")
        void globLongerThanTheBoundIsRefused() throws Exception {
            // the bound of 256 characters is the schema's maxLength
            var held = domainId();
            var atTheBound = "**/" + "a".repeat(253);
            var document = "{ \"format_version\": 1, \"domains\": { \"%s\": { \"file_globs\": [\"%s\"] } } }";
            write(document.formatted(held, atTheBound));
            var read = DomainOverridesReader.read(projectRoot, catalog(held));
            write(document.formatted(held, atTheBound + "a"));

            var refusal = refused(catalog(held));

            assertAll("The length bound of a detection glob",
                    () -> assertEquals(256, atTheBound.length(), "The fixture glob holds 256 characters"),
                    () -> assertEquals(1, read.domains().size(), "A glob of 256 characters is read"),
                    () -> assertEquals(Reason.INVALID, refusal.outcome(), "A glob of 257 characters is invalid"),
                    () -> assertTrue(refusal.pointer().endsWith("/file_globs/0"),
                            "The refusal points at the long glob"),
                    () -> assertTrue(refusal.detail().contains("longer than 256 characters"),
                            "The refusal names the bound"));
        }

        @Test
        @DisplayName("a member of the wrong JSON kind")
        void wrongKindIsRefused() throws Exception {
            var held = domainId();
            write("""
                    { "format_version": 1, "domains": { "%s": { "enabled": "true" } } }
                    """.formatted(held));

            var refusal = refused(catalog(held));

            assertEquals(Reason.INVALID, refusal.outcome(), "A non-boolean enabled is invalid");
        }
    }

    @Nested
    @DisplayName("keeps parity with the schema file")
    class SchemaParity {

        private static final String SCHEMA = "de/planmarshall/core/config/config-domains.schema.json";

        private static Map<?, ?> object(Object value) {
            return (Map<?, ?>) value;
        }

        @Test
        @DisplayName("the reader accepts the schema's member set and format version")
        void memberSetIsTheSchemas() {
            var schema = object(SchemaResource.parse(SchemaResource.text(SCHEMA)));
            var properties = object(schema.get("properties"));
            var domainEntry = object(object(object(properties.get("domains")).get("additionalProperties"))
                    .get("properties"));

            assertAll("The domains schema",
                    () -> assertEquals(DomainOverridesReader.rootMembers(), properties.keySet(),
                            "The root carries the reader's members"),
                    () -> assertEquals(1, ((Number) object(properties.get("format_version")).get("const")).intValue(),
                            "The schema's format version is the compiled one"),
                    () -> assertEquals(DomainOverridesReader.entryMembers(), domainEntry.keySet(),
                            "The override carries the reader's members"),
                    () -> assertEquals(RoleName.PATTERN.pattern(),
                            object(object(properties.get("domains")).get("propertyNames")).get("pattern"),
                            "The domain id grammar is the one definition"));
        }

        @Test
        @DisplayName("the schema enumerates the profiles the reader parses")
        void profileEnumerationIsTheSchemas() {
            var schema = object(SchemaResource.parse(SchemaResource.text(SCHEMA)));
            var entry = object(object(object(object(schema.get("properties")).get("domains"))
                    .get("additionalProperties")).get("properties"));

            assertAll("The disabled-profile enumeration",
                    () -> assertEquals(
                            Set.copyOf(Arrays.stream(ActivatableProfile.values()).map(ActivatableProfile::wire)
                                    .toList()),
                            Set.copyOf(SchemaResource.array(object(object(entry.get("disabled_profiles"))
                                    .get("items")).get("enum")).stream().map(String::valueOf).toList()),
                            "The profiles are the schema's enum"),
                    () -> assertEquals(1, ((Number) object(entry.get("file_globs")).get("minItems")).intValue(),
                            "One detection glob at least"),
                    () -> assertEquals(DomainOverridesReader.MAX_GLOB_LENGTH,
                            ((Number) object(object(entry.get("file_globs")).get("items")).get("maxLength"))
                                    .intValue(), "The schema's glob bound is the reader's"));
        }

        @ParameterizedTest
        @EnumSource(Reason.class)
        @DisplayName("each refusal outcome carries its closed code")
        void outcomesCarryTheirCodes(Reason reason) {
            var expected = switch (reason) {
                case UNREADABLE -> "overrides_unreadable";
                case INVALID -> "overrides_invalid";
                case UNKNOWN_DOMAIN -> "overrides_unknown_domain";
            };

            assertEquals(expected, reason.code(), "The outcome carries its closed code");
        }
    }

    /** The member names, the profile enumeration, the pointers and the details are the contract; HELD is a held id. */
    static Stream<Arguments> documentsOutsideTheSchema() {
        var entry = "{ \"format_version\": 1, \"domains\": { \"HELD\": { %s } } }";
        return Stream.of(
                Arguments.of("a profile outside the enumeration", entry.formatted("\"disabled_profiles\": [\"core\"]"),
                        "/domains/HELD/disabled_profiles/0", "'core' is no activatable profile"),
                Arguments.of("a root that is no object", "[]", "", "the document is no object"),
                Arguments.of("a domains member that is no object", "{ \"format_version\": 1, \"domains\": [] }",
                        "/domains", "the domains member is no object"),
                Arguments.of("a missing format version", "{ \"domains\": {} }", "",
                        "the document declares no format_version"),
                Arguments.of("a domain id outside the grammar",
                        "{ \"format_version\": 1, \"domains\": { \"Not_An_Id\": { \"enabled\": true } } }",
                        "/domains/Not_An_Id", "the domain id 'Not_An_Id' is outside its grammar"),
                Arguments.of("an empty file_globs", entry.formatted("\"file_globs\": []"),
                        "/domains/HELD/file_globs", "the detection globs are empty"),
                Arguments.of("a file_globs that is no array", entry.formatted("\"file_globs\": \"**/*.java\""),
                        "/domains/HELD/file_globs", "the detection globs are no array"));
    }
}
