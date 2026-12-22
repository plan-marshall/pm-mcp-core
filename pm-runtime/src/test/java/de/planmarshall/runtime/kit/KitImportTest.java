/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static de.planmarshall.runtime.kit.KitItemFixtures.commit;
import static de.planmarshall.runtime.kit.KitItemFixtures.digest;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The import of a {@code skills-lock.json} and of an agent-skills index (PM-SKILL-6; Kits § Import Formats). The member
 * names, the versions, the address forms and the reason codes are contracts of the two documents; names, commits and
 * digests are generated.
 */
@EnableGeneratorController
@DisplayName("Kit import")
class KitImportTest {

    private static KitImport.Entry only(KitImport document) {
        assertEquals(1, document.entries().size(), "the document has one entry");
        return document.entries().getFirst();
    }

    private static KitSource source(KitImport document) {
        return assertInstanceOf(KitImport.Request.class, only(document), "the entry becomes a request").source();
    }

    private static KitRefusal.Reason reason(KitImport document) {
        return assertInstanceOf(KitImport.Refused.class, only(document), "the entry is reported refused").reason();
    }

    @Nested
    @DisplayName("skills-lock.json")
    class SkillsLock {

        private final String name = word();
        private final String commit = commit();

        private KitImport lock(String members) {
            return KitImport.skillsLock("{\"version\": 2, \"skills\": {\"%s\": {%s}}}".formatted(name, members)
                    .getBytes(UTF_8));
        }

        private KitImport pinned(String type, String source, String path) {
            return lock("\"sourceType\": \"%s\", \"source\": \"%s\", \"commit\": \"%s\", \"skillPath\": \"%s\""
                    .formatted(type, source, commit, path));
        }

        @Test
        @DisplayName("a github entry becomes a request for its repository, commit and directory")
        void github() {
            var document = lock("""
                    "source": "acme/skills", "ref": "main", "commit": "%s", "sourceType": "github",
                    "skillPath": "skills/alpha/SKILL.md", "computedHash": "%s", "pluginName": "x"\
                    """.formatted(commit, digest()));

            assertEquals(new KitImport.Request(name, new KitSource(KitSourceKind.GIT, "github.com/acme/skills",
                    "skills/alpha", commit, null)), only(document), "the entry is read without its unused members");
        }

        @ParameterizedTest(name = "{0} {1}")
        @CsvSource({
                "gitlab, https://gitlab.example/group/sub/repo.git, gitlab.example/group/sub/repo",
                "git, https://git.example:8443/owner/repo/, git.example:8443/owner/repo",
                "git, git@git.example:owner/repo.git, git.example/owner/repo",
                "git, ssh://git@git.example:2222/owner/repo.git, git.example/owner/repo",
                "github, git@github.com:owner/repo.git, github.com/owner/repo"
        })
        @DisplayName("an HTTPS or SSH address is mapped to host, owner and repository")
        void addresses(String type, String address, String location) {
            assertEquals(location, source(pinned(type, address, "SKILL.md")).location(),
                    "the address is mapped to one form");
        }

        @Test
        @DisplayName("the sourceUrl stands over the source, and a skill at the root has no subpath")
        void sourceUrlAndRoot() {
            var source = source(lock("""
                    "sourceType": "gitlab", "source": "group/repo", "commit": "%s", "skillPath": "SKILL.md",
                    "sourceUrl": "https://gitlab.example/group/repo.git"\
                    """.formatted(commit)));

            assertAll(
                    () -> assertEquals("gitlab.example/group/repo", source.location(), "the full address is used"),
                    () -> assertTrue(source.subpathValue().isEmpty(), "the root has no subpath"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"local", "download", "well-known", "github"})
        @DisplayName("an entry without a commit is reported as pin_missing")
        void unpinned(String type) {
            assertEquals("pin_missing", reason(lock("\"sourceType\": \"%s\", \"source\": \"acme/skills\""
                    .formatted(type))).wire(), "an unpinned entry is reported");
        }

        @ParameterizedTest(name = "{0} {1} {2}")
        @CsvSource({
                "gitlab, group/sub/repo, SKILL.md, SOURCE_INVALID",
                "git, http://git.example/owner/repo, SKILL.md, SOURCE_INVALID",
                "git, https://user:secret@git.example/owner/repo, SKILL.md, SOURCE_INVALID",
                "git, https://git.example/owner/repo?token=x, SKILL.md, SOURCE_INVALID",
                "github, acme/../skills, SKILL.md, SOURCE_INVALID",
                "github, acme/skills, ../other/SKILL.md, SOURCE_INVALID",
                "github, acme/skills, skills/alpha/README.md, SOURCE_INVALID",
                "npm, acme/skills, SKILL.md, TYPE_UNSUPPORTED"
        })
        @DisplayName("a pinned entry that names no usable source is reported with its reason, without the address")
        void unusable(String type, String address, String path, KitRefusal.Reason reason) {
            var entry = assertInstanceOf(KitImport.Refused.class, only(pinned(type, address, path)),
                    "the entry should be refused");

            assertAll(
                    () -> assertEquals(reason, entry.reason(), "the reason is the closed one"),
                    () -> assertFalse(entry.detail().contains(address), "the detail names no address"));
        }

        @Test
        @DisplayName("a commit in upper-case digits is the same pin")
        void upperCaseCommit() {
            var source = source(lock("\"sourceType\": \"github\", \"source\": \"acme/skills\", \"commit\": \"%s\""
                    .formatted(commit.toUpperCase(Locale.ROOT))));

            assertEquals(commit, source.pin(), "the pin is written in lower case");
        }

        @Test
        @DisplayName("a commit that is no full one is reported as pin_invalid")
        void shortCommit() {
            assertEquals(KitRefusal.Reason.PIN_INVALID, reason(lock(
                    "\"sourceType\": \"github\", \"source\": \"acme/skills\", \"commit\": \"%s\""
                            .formatted(commit.substring(0, 12)))), "a short commit is no pin");
        }

        @Test
        @DisplayName("one unusable entry leaves the others, in the order of the document")
        void mixed() {
            var document = KitImport.skillsLock("""
                    {"version": 2, "skills": {
                     "zeta": {"sourceType": "local", "source": "./zeta"},
                     "alpha": {"sourceType": "github", "source": "acme/skills", "commit": "%s"}}}
                    """.formatted(commit).getBytes(UTF_8));

            assertAll(
                    () -> assertEquals(List.of("zeta", "alpha"),
                            document.entries().stream().map(KitImport.Entry::name).toList(), "the document's order is kept"),
                    () -> assertInstanceOf(KitImport.Request.class, document.entries().getLast(),
                            "the pinned entry is a request"));
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "", "[]", "{\"version\": 2", "{\"skills\": {}}", "{\"version\": 1, \"skills\": {}}",
                "{\"version\": \"2\", \"skills\": {}}", "{\"version\": 2}", "{\"version\": 2, \"skills\": []}",
                "{\"version\": 2, \"skills\": {\"a\": 1}}",
                "{\"version\": 2, \"skills\": {\"a\": {\"commit\": 5}}}",
                "{\"version\": 2, \"skills\": {\"a\": {\"commit\": \"abc\"}}}",
                "{\"version\": 2, \"skills\": {\"a\": {}, \"a\": {}}}",
                "{\"version\": 2, \"skills\": {\"a\": {\"sourceType\": 5}}}",
                "{\"version\": 2, \"skills\": {\"a\": {\"skillPath\": []}}}",
                "{\"version\": 2, \"skills\": {\"a\": {\"sourceUrl\": \"https://h.example/o/r\", \"source\": 5}}}"
        })
        @DisplayName("a malformed document or one of another version is refused as a whole")
        void malformed(String document) {
            var bytes = document.getBytes(UTF_8);

            var refusal = assertThrows(KitRefusal.class, () -> KitImport.skillsLock(bytes),
                    "the document should be refused");

            assertEquals("import_invalid", refusal.reason().wire(), "the wire code is the specified one");
        }
    }

    @Nested
    @DisplayName("agent-skills index")
    class Index {

        private static final String SCHEMA = "https://schemas.agentskills.io/discovery/0.2.0/schema.json";
        private static final URI INDEX = URI.create("https://skills.example/.well-known/agent-skills/index.json");

        private final String name = word();
        private final String digest = digest();

        private KitImport index(String entries) {
            return KitImport.agentSkillsIndex(INDEX, "{\"$schema\": \"%s\", \"skills\": [%s]}"
                    .formatted(SCHEMA, entries).getBytes(UTF_8));
        }

        private String entry(String type, String url) {
            return "{\"name\": \"%s\", \"type\": \"%s\", \"description\": \"d\", \"url\": \"%s\", \"digest\": \"%s\"}"
                    .formatted(name, type, url, "sha256:" + digest);
        }

        @ParameterizedTest(name = "{0} {1}")
        @CsvSource({
                "archive, ARCHIVE, a.tar.gz, https://skills.example/.well-known/agent-skills/a.tar.gz",
                "archive, ARCHIVE, https://cdn.example/a.zip, https://cdn.example/a.zip",
                "skill-md, RELEASE_ASSET, /files/a/SKILL.md, https://skills.example/files/a/SKILL.md"
        })
        @DisplayName("an entry becomes a request for its address, pinned by its digest, with no release URL")
        void valid(String type, KitSourceKind kind, String url, String location) {
            assertEquals(new KitImport.Request(name, new KitSource(kind, location, null, digest,
                    KitReleaseUrl.none())), only(index(entry(type, url))), "the entry is resolved and pinned");
        }

        @Test
        @DisplayName("a digest in upper-case digits is the same pin")
        void upperCaseDigest() {
            var source = source(index(entry("archive", "a.zip")
                    .replace(digest, digest.toUpperCase(Locale.ROOT))));

            assertEquals(digest, source.pin(), "the pin is written in lower case");
        }

        @Test
        @DisplayName("an entry without a digest is reported as pin_missing")
        void unpinned() {
            assertEquals(KitRefusal.Reason.PIN_MISSING, reason(index(
                    "{\"name\": \"%s\", \"type\": \"archive\", \"url\": \"a.zip\"}".formatted(name))),
                    "an unpinned entry is reported");
        }

        @Test
        @DisplayName("a digest without its algorithm, or of another one, is reported as pin_invalid")
        void otherDigest() {
            var valid = entry("archive", "a.zip");

            assertAll(
                    () -> assertEquals(KitRefusal.Reason.PIN_INVALID, reason(index(valid.replace("sha256:", ""))),
                            "a bare digest names no algorithm"),
                    () -> assertEquals(KitRefusal.Reason.PIN_INVALID,
                            reason(index(valid.replace("sha256:", "sha512:"))), "another algorithm is no pin"));
        }

        @ParameterizedTest
        @CsvSource({
                "bundle, a.zip, TYPE_UNSUPPORTED",
                "archive, http://skills.example/a.zip, SOURCE_INVALID",
                "archive, file:///etc/passwd, SOURCE_INVALID",
                "archive, https://user:secret@cdn.example/a.zip, SOURCE_INVALID",
                "archive, 'a b.zip', SOURCE_INVALID"
        })
        @DisplayName("another type or an address that is not HTTPS is reported with its reason")
        void unusable(String type, String url, KitRefusal.Reason reason) {
            assertEquals(reason, reason(index(entry(type, url))), "the reason is the closed one");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{}", "{\"skills\": []}",
                "{\"$schema\": \"https://schemas.agentskills.io/discovery/0.1.0/schema.json\", \"skills\": []}",
                "{\"$schema\": \"https://schemas.agentskills.io/discovery/0.2.0/schema.json\"}",
                "{\"$schema\": \"https://schemas.agentskills.io/discovery/0.2.0/schema.json\", \"skills\": {}}",
                "{\"$schema\": \"https://schemas.agentskills.io/discovery/0.2.0/schema.json\", \"skills\": [{}]}",
                "{\"$schema\": \"https://schemas.agentskills.io/discovery/0.2.0/schema.json\", "
                        + "\"skills\": [{\"name\": \"a\", \"type\": 5}]}",
                "{\"$schema\": \"https://schemas.agentskills.io/discovery/0.2.0/schema.json\", "
                        + "\"skills\": [{\"name\": \"a\", \"url\": 5}]}"
        })
        @DisplayName("a malformed index or one of another version is refused as a whole")
        void malformed(String document) {
            var bytes = document.getBytes(UTF_8);

            var refusal = assertThrows(KitRefusal.class, () -> KitImport.agentSkillsIndex(INDEX, bytes),
                    "the index should be refused");

            assertEquals(KitRefusal.Reason.IMPORT_INVALID, refusal.reason(), "the reason is the closed one");
        }

        @Test
        @DisplayName("an index that names one skill twice is refused as a whole")
        void namedTwice() {
            var twice = entry("archive", "a.zip") + "," + entry("archive", "b.zip");

            assertEquals(KitRefusal.Reason.IMPORT_INVALID, assertThrows(KitRefusal.class, () -> index(twice),
                    "an ambiguous index should be refused").reason(), "the reason is the closed one");
        }

        @Test
        @DisplayName("an index address that is not HTTPS is refused")
        void indexAddress() {
            var address = URI.create("http://skills.example/index.json");

            assertThrows(KitRefusal.class, () -> KitImport.agentSkillsIndex(address, new byte[0]),
                    "a plain address should be refused");
        }
    }

    @Test
    @DisplayName("a document over the size bound is refused before it is parsed")
    void tooLarge() {
        var refusal = assertThrows(KitRefusal.class,
                () -> KitImport.skillsLock(new byte[KitImport.MAX_BYTES + 1]), "the size bound should hold");

        assertEquals(KitRefusal.Reason.IMPORT_INVALID, refusal.reason(), "the reason is the closed one");
    }
}
