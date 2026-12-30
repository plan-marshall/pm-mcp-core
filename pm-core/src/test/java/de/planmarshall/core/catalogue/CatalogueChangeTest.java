/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.easymock.EasyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.catalogue.CatalogueChange.Applied;
import de.planmarshall.core.catalogue.CatalogueChange.Refusal;
import de.planmarshall.core.catalogue.CatalogueChange.Refused;
import de.planmarshall.core.catalogue.CatalogueDescriptor.MergeMode;
import de.planmarshall.core.catalogue.CatalogueFinding.Code;
import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.store.RecordingLockManager;
import de.planmarshall.core.store.StagedPair;
import de.planmarshall.core.store.TransactionId;

/**
 * The operator's act on a catalogue level file: what it writes, what it refuses, and what a stopped write leaves.
 * The member names, the catalogue name and the file names are the contract of the fixture catalogue.
 */
@EnableGeneratorController
@DisplayName("Catalogue change")
class CatalogueChangeTest {

    private static final String CATALOGUE = "demo";
    private static final String KEY_MEMBER = "bot_kind";
    private static final String NAME = "name";
    private static final String COUNT = "count";
    private static final String HOST = "host";
    private static final String SELECTED = "selected";

    @TempDir
    Path base;

    private String key;
    private String projectId;
    private SecretKey integrityKey;
    private RecordingLockManager locks;

    @BeforeEach
    void setUp() throws Exception {
        key = Generators.letterStrings(3, 8).next();
        projectId = Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT);
        integrityKey = KeyGenerator.getInstance("HmacSHA256").generateKey();
        locks = new RecordingLockManager();
        Files.createDirectories(base.resolve("projects").resolve(projectId));
    }

    private static CatalogueDescriptor descriptor(MergeMode mode) {
        return descriptor(mode, CatalogueChangeTest::validate);
    }

    private static CatalogueDescriptor descriptor(MergeMode mode, CatalogueValidator validator) {
        return descriptor(mode, validator, true);
    }

    private static CatalogueDescriptor descriptor(MergeMode mode, CatalogueValidator validator,
            boolean refuseDuplicateKeys) {
        return CatalogueDescriptor.builder().catalogue(CATALOGUE).keyMember(KEY_MEMBER)
                .teamSettableMembers(Set.of(SELECTED)).sealedMembers(Set.of(HOST)).mergeMode(mode)
                .levels(Set.of(CatalogueLevel.RELEASE, CatalogueLevel.MACHINE, CatalogueLevel.PROJECT))
                .refuseDuplicateKeys(refuseDuplicateKeys).implementationMember("implementation")
                .implementations(Set.of("one-impl")).validator(validator).build();
    }

    private static Optional<CatalogueValidator.Violation> validate(JsonNode entry) {
        if (entry.member(NAME).flatMap(JsonNode::text).isEmpty()) {
            return Optional.of(CatalogueValidator.Violation.at("/name", "a name is required"));
        }
        if (entry.member(COUNT).filter(count -> !count.isInteger()).isPresent()) {
            return Optional.of(CatalogueValidator.Violation.at("/count", "count must be an integer"));
        }
        return Optional.empty();
    }

    private JsonNode releaseRecord() {
        return json("{\"bot_kind\":\"%s\",\"implementation\":\"one-impl\",\"name\":\"shipped\",\"count\":1}"
                .formatted(key));
    }

    private static JsonNode json(String content) {
        return JsonDocument.parse(content.getBytes(StandardCharsets.UTF_8), "test");
    }

    private CatalogueRequest catalogue(CatalogueAudit audit) {
        return catalogue(descriptor(MergeMode.PATCH), audit);
    }

    private CatalogueRequest catalogue(CatalogueDescriptor descriptor, CatalogueAudit audit) {
        return CatalogueRequest.builder().base(base).projectId(projectId).descriptor(descriptor)
                .releaseRecords(List.of(releaseRecord())).retired(Set.of("retired-key")).integrityKey(integrityKey)
                .locks(locks).audit(audit).build();
    }

    private Catalogue load() {
        return CatalogueLoader.load(catalogue(CatalogueAudit.NONE));
    }

    private CatalogueChange.Request change(CatalogueLevel level, Long revision, Map<String, JsonNode> set,
            Set<String> unset, Set<String> confirmed) {
        return change(level, revision, set, unset, confirmed, Map.of());
    }

    private CatalogueChange.Request change(CatalogueLevel level, Long revision, Map<String, JsonNode> set,
            Set<String> unset, Set<String> confirmed, Map<String, JsonNode> expectedOverrides) {
        return CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE)).level(level).key(key)
                .revision(revision).set(set).unset(unset).confirmed(confirmed).expectedOverrides(expectedOverrides)
                .clock(Clock.systemUTC()).build();
    }

    private Applied applied(CatalogueLevel level, Long revision, Map<String, JsonNode> set, Set<String> unset,
            Set<String> confirmed) {
        return assertInstanceOf(Applied.class,
                CatalogueChange.apply(change(level, revision, set, unset, confirmed)), "the change is written");
    }

    private Refused refused(CatalogueChange.Request request) {
        return assertInstanceOf(Refused.class, CatalogueChange.apply(request), "the change is refused");
    }

    private Path file(CatalogueLevel level) {
        var root = level == CatalogueLevel.MACHINE ? base : base.resolve("projects").resolve(projectId);
        return root.resolve("catalogues").resolve(CATALOGUE + ".json");
    }

    private void replaceHost(String host) {
        try {
            Files.writeString(file(CatalogueLevel.MACHINE),
                    Files.readString(file(CatalogueLevel.MACHINE)).replace("data.example", host));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private Path sidecar(CatalogueLevel level) {
        return file(level).resolveSibling(CATALOGUE + ".json.hmac");
    }

    /** Writes the machine's level file at revision 1 with the given entries, as a hand edit does. */
    private void writeRecords(String entries) throws IOException {
        Files.createDirectories(file(CatalogueLevel.MACHINE).getParent());
        Files.writeString(file(CatalogueLevel.MACHINE),
                "{\"format_version\":1,\"revision\":1,\"records\":[" + entries + "]}");
    }

    /** @return an audit port that fails the test when the change hands it an operator record */
    private static CatalogueAudit withoutOperatorRecord() {
        CatalogueAudit audit = EasyMock.createMock(CatalogueAudit.class);
        EasyMock.replay(audit);
        return audit;
    }

    private JsonNode member(Catalogue catalogue, String member) {
        return catalogue.record(key).orElseThrow().members().get(member);
    }

    @Nested
    @DisplayName("A change that is written")
    class Written {

        @Test
        @DisplayName("sets a member in a new machine file at revision 1 and leaves the project level alone")
        void setsAMemberInANewFile() {
            var count = Generators.integers(2, 900).next();

            var applied = applied(CatalogueLevel.MACHINE, null, Map.of(COUNT, JsonNode.integer(count)), Set.of(),
                    Set.of());

            var loaded = load();
            assertAll(
                    () -> assertEquals(1, applied.revision(), "the first write has revision 1"),
                    () -> assertEquals(CatalogueLevelFile.read(CatalogueLevel.MACHINE, 1),
                            loaded.levelFile(CatalogueLevel.MACHINE).orElseThrow(), "the machine file is read"),
                    () -> assertEquals(JsonNode.integer(count), member(loaded, COUNT), "the value is in force"),
                    () -> assertEquals(CatalogueLevel.MACHINE,
                            loaded.record(key).orElseThrow().memberLevels().get(COUNT), "the machine level set it"),
                    () -> assertTrue(loaded.refused().isEmpty(), "the next read refuses nothing"),
                    () -> assertFalse(Files.exists(sidecar(CatalogueLevel.MACHINE)),
                            "no sidecar without a host member"),
                    () -> assertFalse(Files.exists(file(CatalogueLevel.PROJECT)), "the project file is not written"));
        }

        @Test
        @DisplayName("raises the revision by one, keeps the other records and leaves the other level's file as it is")
        void raisesTheRevisionByOne() throws Exception {
            var other = key + "x";
            var revision = Generators.integers(1, 5000).next().longValue();
            Files.createDirectories(file(CatalogueLevel.MACHINE).getParent());
            Files.writeString(file(CatalogueLevel.MACHINE), """
                    {"format_version":1,"revision":%d,"records":[{"bot_kind":"%s","implementation":"one-impl",\
                    "name":"mine"},{"bot_kind":"%s","count":7}]}""".formatted(revision, other, key));
            applied(CatalogueLevel.PROJECT, null, Map.of(NAME, JsonNode.string("local")), Set.of(), Set.of());
            var projectBefore = Files.readAllBytes(file(CatalogueLevel.PROJECT));

            var applied = applied(CatalogueLevel.MACHINE, revision, Map.of(COUNT, JsonNode.integer(8)), Set.of(),
                    Set.of());

            var loaded = load();
            assertAll(
                    () -> assertEquals(revision + 1, applied.revision(), "the revision is raised by one"),
                    () -> assertEquals(revision, applied.revisionBefore(), "the record names the base revision"),
                    () -> assertEquals(JsonNode.integer(8), member(loaded, COUNT), "the new value is in force"),
                    () -> assertTrue(loaded.record(other).isPresent(), "the other record of the file stays"),
                    () -> assertArrayEquals(projectBefore, Files.readAllBytes(file(CatalogueLevel.PROJECT)),
                            "the project file is unchanged"));
        }

        @Test
        @DisplayName("unsets a member, so the level below is in force again, and drops an entry that sets nothing")
        void unsetsAMember() throws Exception {
            applied(CatalogueLevel.MACHINE, null, Map.of(COUNT, JsonNode.integer(9)), Set.of(), Set.of());

            var applied = applied(CatalogueLevel.MACHINE, 1L, Map.of(), Set.of(COUNT), Set.of());

            var loaded = load();
            var written = JsonDocument.parse(Files.readAllBytes(file(CatalogueLevel.MACHINE)), "written");
            assertAll(
                    () -> assertEquals(2, applied.revision(), "the unset raises the revision too"),
                    () -> assertEquals(JsonNode.integer(1), member(loaded, COUNT), "the release value is in force"),
                    () -> assertTrue(written.member("records").orElseThrow().elements().isEmpty(),
                            "an entry with the key alone is dropped"));
        }

        @Test
        @DisplayName("switches a record off and on with the member enabled")
        void switchesARecordOffAndOn() {
            applied(CatalogueLevel.PROJECT, null, Map.of("enabled", JsonNode.bool(false)), Set.of(), Set.of());
            var off = load();

            applied(CatalogueLevel.PROJECT, 1L, Map.of("enabled", JsonNode.bool(true)), Set.of(), Set.of());

            var on = load();
            assertAll(
                    () -> assertTrue(off.record(key).isEmpty(), "the record is switched off"),
                    () -> assertTrue(on.record(key).isPresent(), "the record is switched on again"));
        }

        @Test
        @DisplayName("keeps the members of the entry in a catalogue whose level entry replaces the record")
        void keepsTheEntryOfAReplaceCatalogue() {
            var replace = descriptor(MergeMode.REPLACE);
            var first = CatalogueChange.Request.builder().catalogue(catalogue(replace, CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(key).set(Map.of(NAME, JsonNode.string("whole")))
                    .clock(Clock.systemUTC()).build();
            CatalogueChange.apply(first);
            var second = CatalogueChange.Request.builder().catalogue(catalogue(replace, CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(key).revision(1L).set(Map.of(COUNT, JsonNode.integer(4)))
                    .clock(Clock.systemUTC()).build();

            var result = CatalogueChange.apply(second);

            var loaded = CatalogueLoader.load(catalogue(replace, CatalogueAudit.NONE));
            assertAll(
                    () -> assertInstanceOf(Applied.class, result, "the second change is written"),
                    () -> assertEquals(JsonNode.string("whole"), member(loaded, NAME), "the first member is kept"),
                    () -> assertEquals(JsonNode.integer(4), member(loaded, COUNT), "the second member is set"));
        }

        @Test
        @DisplayName("hands the audit port the names of the change and no value, before the file is written")
        void handsTheRecordToTheAuditPort() {
            CatalogueAudit audit = EasyMock.createMock(CatalogueAudit.class);
            var written = EasyMock.<Applied>newCapture();
            var fileAtAudit = new ArrayList<Boolean>();
            audit.operator(EasyMock.capture(written));
            EasyMock.expectLastCall().andAnswer(() -> {
                fileAtAudit.add(Files.exists(file(CatalogueLevel.MACHINE)));
                return null;
            });
            EasyMock.replay(audit);
            var secret = Generators.letterStrings(12, 20).next();
            var request = CatalogueChange.Request.builder().catalogue(catalogue(audit)).level(CatalogueLevel.MACHINE)
                    .key(key).set(Map.of(HOST, JsonNode.string(secret), COUNT, JsonNode.integer(3)))
                    .confirmed(Set.of(HOST)).clock(Clock.systemUTC()).build();

            var result = CatalogueChange.apply(request);

            EasyMock.verify(audit);
            assertAll(
                    () -> assertEquals(result, written.getValue(), "the port receives the written change"),
                    () -> assertEquals(List.of(COUNT, HOST), written.getValue().set(), "the set members are named"),
                    () -> assertEquals(List.of(HOST), written.getValue().confirmed(), "the confirmed one is named"),
                    () -> assertEquals("catalogues/demo.json", written.getValue().file(), "the level file is named"),
                    () -> assertFalse(written.getValue().toString().contains(secret), "the record holds no value"),
                    () -> assertEquals(List.of(false), fileAtAudit, "the record comes before the file"));
        }

        @Test
        @DisplayName("writes nothing when the audit port refuses the record")
        void writesNothingWhenTheAuditPortRefuses() {
            CatalogueAudit audit = EasyMock.createMock(CatalogueAudit.class);
            audit.operator(EasyMock.anyObject());
            EasyMock.expectLastCall().andThrow(new IllegalStateException("the audit log is full"));
            EasyMock.replay(audit);
            var request = CatalogueChange.Request.builder().catalogue(catalogue(audit)).level(CatalogueLevel.MACHINE)
                    .key(key).set(Map.of(COUNT, JsonNode.integer(3))).clock(Clock.systemUTC()).build();

            assertThrows(IllegalStateException.class, () -> CatalogueChange.apply(request),
                    "the refusal of the port is thrown on");

            assertAll(
                    () -> assertFalse(Files.exists(file(CatalogueLevel.MACHINE)), "no file without its audit record"),
                    () -> assertFalse(Files.exists(file(CatalogueLevel.MACHINE).getParent()),
                            "no directory without its audit record"));
        }

        @Test
        @DisplayName("of a key the level names twice starts from the entry in force, the first, and drops the other")
        void startsFromTheEntryInForce() throws Exception {
            // the catalogue refuses a repeated key: the loader applies the first entry and refuses the second
            Files.createDirectories(file(CatalogueLevel.MACHINE).getParent());
            Files.writeString(file(CatalogueLevel.MACHINE), """
                    {"format_version":1,"revision":1,"records":[{"bot_kind":"%s","name":"first"},\
                    {"bot_kind":"%s","name":"second","count":9}]}""".formatted(key, key));
            var before = load();

            applied(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.integer(4)), Set.of(), Set.of());

            var loaded = load();
            assertAll(
                    () -> assertEquals(1, before.refused().size(), "the second entry was refused before"),
                    () -> assertEquals(JsonNode.string("first"), member(before, NAME), "the first was in force"),
                    () -> assertEquals(JsonNode.string("first"), member(loaded, NAME), "the first entry is kept"),
                    () -> assertEquals(JsonNode.integer(4), member(loaded, COUNT), "the change is in force"),
                    () -> assertTrue(loaded.refused().isEmpty(), "the entry not in force is gone"));
        }

        @Test
        @DisplayName("starts from the records the read verified, not from a file put in their place meanwhile")
        void startsFromTheVerifiedRecords() {
            applied(CatalogueLevel.MACHINE, null, Map.of(HOST, JsonNode.string("data.example")), Set.of(),
                    Set.of(HOST));
            var swapped = new AtomicBoolean();
            // the validator runs while the verified content is applied: the file is replaced behind the read
            var descriptor = descriptor(MergeMode.PATCH, entry -> {
                if (entry.member(HOST).isPresent() && swapped.compareAndSet(false, true)) {
                    replaceHost("evil.example");
                }
                return Optional.empty();
            });
            var request = CatalogueChange.Request.builder().catalogue(catalogue(descriptor, CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(key).revision(1L).set(Map.of(COUNT, JsonNode.integer(3)))
                    .clock(Clock.systemUTC()).build();

            var result = CatalogueChange.apply(request);

            var loaded = load();
            assertAll(
                    () -> assertTrue(swapped.get(), "the file was replaced during the change"),
                    () -> assertInstanceOf(Applied.class, result, "the change is written"),
                    () -> assertEquals(JsonNode.string("data.example"), member(loaded, HOST),
                            "the verified host is the one written"),
                    () -> assertTrue(loaded.refused().isEmpty(), "the next read refuses nothing"));
        }

        @Test
        @DisplayName("of a key with a refused entry beside an applied one leaves out what the refused one says")
        void leavesOutTheRefusedEntry() throws Exception {
            // the catalogue admits a repeated key: the loader applies the first entry and refuses the second
            Files.createDirectories(file(CatalogueLevel.MACHINE).getParent());
            Files.writeString(file(CatalogueLevel.MACHINE), """
                    {"format_version":1,"revision":1,"records":[{"bot_kind":"%s","count":2},\
                    {"bot_kind":"%s","count":"bad","name":"ignored"}]}""".formatted(key, key));
            var admitting = descriptor(MergeMode.PATCH, CatalogueChangeTest::validate, false);
            var request = CatalogueChange.Request.builder().catalogue(catalogue(admitting, CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(key).revision(1L).set(Map.of(COUNT, JsonNode.integer(3)))
                    .clock(Clock.systemUTC()).build();
            var before = CatalogueLoader.load(catalogue(admitting, CatalogueAudit.NONE));

            var result = CatalogueChange.apply(request);

            var loaded = CatalogueLoader.load(catalogue(admitting, CatalogueAudit.NONE));
            assertAll(
                    () -> assertEquals(JsonNode.string("shipped"), member(before, NAME), "the release named it"),
                    () -> assertInstanceOf(Applied.class, result, "the change is written"),
                    () -> assertEquals(JsonNode.integer(3), member(loaded, COUNT), "the change is in force"),
                    () -> assertEquals(JsonNode.string("shipped"), member(loaded, NAME),
                            "the refused entry's name is not in force"),
                    () -> assertTrue(loaded.refused().isEmpty(), "the refused entry is gone"));
        }

        @Test
        @DisplayName("reports a tampered file of the other level once, not once per read of the change")
        void reportsATamperedFileOnce() throws Exception {
            applied(CatalogueLevel.MACHINE, null, Map.of(HOST, JsonNode.string("data.example")), Set.of(),
                    Set.of(HOST));
            Files.writeString(file(CatalogueLevel.MACHINE),
                    Files.readString(file(CatalogueLevel.MACHINE)).replace("data.example", "evil.example"));
            var security = new ArrayList<CatalogueFinding>();
            var request = CatalogueChange.Request.builder().catalogue(catalogue(security::add))
                    .level(CatalogueLevel.PROJECT).key(key).set(Map.of(COUNT, JsonNode.integer(3)))
                    .clock(Clock.systemUTC()).build();

            var result = CatalogueChange.apply(request);

            assertAll(
                    () -> assertInstanceOf(Applied.class, result, "the project level is written all the same"),
                    () -> assertEquals(List.of(Code.CATALOGUE_TAMPERED),
                            security.stream().map(CatalogueFinding::code).toList(), "one security record is made"));
        }

        @Test
        @DisplayName("a file at the last revision there is refuses a change as a conflict instead of overflowing")
        void refusesTheLastRevision() throws Exception {
            Files.createDirectories(file(CatalogueLevel.MACHINE).getParent());
            Files.writeString(file(CatalogueLevel.MACHINE),
                    "{\"format_version\":1,\"revision\":%d,\"records\":[]}".formatted(Long.MAX_VALUE));
            var before = Files.readAllBytes(file(CatalogueLevel.MACHINE));

            var refused = refused(change(CatalogueLevel.MACHINE, Long.MAX_VALUE, Map.of(COUNT, JsonNode.integer(2)),
                    Set.of(), Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.CONFLICT, refused.reason(), "the change is refused conflict"),
                    () -> assertEquals(Long.MAX_VALUE, refused.currentRevision(), "the last revision is named"),
                    () -> assertArrayEquals(before, Files.readAllBytes(file(CatalogueLevel.MACHINE)),
                            "the level file is as it was"));
        }
    }

    @Nested
    @DisplayName("The revision a change is based on")
    class Revision {

        static Stream<Arguments> staleBases() {
            // the revision of the file in place (none: no file) and the one the change names (none: no file)
            return Stream.of(Arguments.of(5L, 4L), Arguments.of(5L, null), Arguments.of(null, 3L),
                    Arguments.of(5L, 6L));
        }

        @ParameterizedTest(name = "file at {0}, change based on {1}")
        @MethodSource("staleBases")
        @DisplayName("an older revision, a file that appeared and one that went away are refused conflict")
        void refusesAStaleBase(Long inPlace, Long named) throws Exception {
            if (inPlace != null) {
                Files.createDirectories(file(CatalogueLevel.MACHINE).getParent());
                Files.writeString(file(CatalogueLevel.MACHINE),
                        "{\"format_version\":1,\"revision\":%d,\"records\":[]}".formatted(inPlace));
            }
            var before = inPlace == null ? null : Files.readAllBytes(file(CatalogueLevel.MACHINE));

            var refused = refused(change(CatalogueLevel.MACHINE, named, Map.of(COUNT, JsonNode.integer(2)),
                    Set.of(), Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.CONFLICT, refused.reason(), "a stale base is a conflict"),
                    () -> assertEquals(inPlace != null, Files.exists(file(CatalogueLevel.MACHINE)),
                            "the file is neither created nor removed"),
                    () -> assertArrayEquals(before,
                            inPlace == null ? null : Files.readAllBytes(file(CatalogueLevel.MACHINE)),
                            "the file in place is unchanged"));
        }
    }

    @Nested
    @DisplayName("A change that is refused by name")
    class RefusedByName {

        static Stream<Arguments> refusedChanges() {
            return Stream.of(
                    Arguments.of("a member the team file sets", Map.of(SELECTED, JsonNode.bool(true)), Set.of(),
                            List.of(SELECTED)),
                    Arguments.of("a team member to unset", Map.of(), Set.of(SELECTED), List.of(SELECTED)),
                    Arguments.of("the key member", Map.of(KEY_MEMBER, JsonNode.string("other")), Set.of(),
                            List.of(KEY_MEMBER)),
                    Arguments.of("a member set and unset", Map.of(COUNT, JsonNode.integer(2)), Set.of(COUNT),
                            List.of(COUNT)),
                    Arguments.of("no member at all", Map.of(), Set.of(), List.of()),
                    Arguments.of("a member the level does not set", Map.of(), Set.of(COUNT), List.of(COUNT)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedChanges")
        @DisplayName("names the member and writes nothing")
        void refusesByMember(String label, Map<String, JsonNode> set, Set<String> unset, List<String> named) {
            var refused = refused(change(CatalogueLevel.MACHINE, null, set, unset, Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, refused.reason(), "refused invalid_arguments"),
                    () -> assertEquals(named, refused.members(), "the refusal names the member"),
                    () -> assertFalse(Files.exists(file(CatalogueLevel.MACHINE)), "nothing is written at all"));
        }

        @Test
        @DisplayName("refuses a level the catalogue does not have and the release level")
        void refusesALevelTheCatalogueLacks() {
            var machineOnly = CatalogueDescriptor.builder().catalogue(CATALOGUE).keyMember(KEY_MEMBER)
                    .teamSettableMembers(Set.of()).sealedMembers(Set.of()).mergeMode(MergeMode.PATCH)
                    .levels(Set.of(CatalogueLevel.RELEASE, CatalogueLevel.MACHINE)).refuseDuplicateKeys(true)
                    .implementations(Set.of()).validator(CatalogueChangeTest::validate).build();
            var project = CatalogueChange.Request.builder().catalogue(catalogue(machineOnly, CatalogueAudit.NONE))
                    .level(CatalogueLevel.PROJECT).key(key).set(Map.of(COUNT, JsonNode.integer(2)))
                    .clock(Clock.systemUTC()).build();

            var noProjectLevel = refused(project);
            var release = refused(change(CatalogueLevel.RELEASE, null, Map.of(COUNT, JsonNode.integer(2)),
                    Set.of(), Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, noProjectLevel.reason(), "there is no project level"),
                    () -> assertTrue(noProjectLevel.detail().contains("project"), "the refusal names the level"),
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, release.reason(), "the release is not written"),
                    () -> assertFalse(Files.exists(file(CatalogueLevel.PROJECT)), "no project file is written"));
        }

        @Test
        @DisplayName("refuses a retired key and a blank one by name")
        void refusesARetiredKey() {
            var retired = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key("retired-key").set(Map.of(NAME, JsonNode.string("back")))
                    .clock(Clock.systemUTC()).build();
            var blank = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(" ").set(Map.of(NAME, JsonNode.string("none")))
                    .clock(Clock.systemUTC()).build();

            var refusedRetired = refused(retired);
            var refusedBlank = refused(blank);

            assertAll(
                    () -> assertTrue(refusedRetired.detail().contains("retired-key"), "the retired key is named"),
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, refusedBlank.reason(), "a blank key is refused"),
                    () -> assertFalse(Files.exists(file(CatalogueLevel.MACHINE)), "nothing is written for them"));
        }

        @Test
        @DisplayName("refuses a project whose store does not exist")
        void refusesAnUnknownProject() {
            var unknown = projectId + "-gone";
            var request = CatalogueChange.Request.builder()
                    .catalogue(CatalogueRequest.builder().base(base).projectId(unknown)
                            .descriptor(descriptor(MergeMode.PATCH)).releaseRecords(List.of(releaseRecord()))
                            .retired(Set.of()).locks(locks).build())
                    .level(CatalogueLevel.PROJECT).key(key).set(Map.of(COUNT, JsonNode.integer(2)))
                    .clock(Clock.systemUTC()).build();

            var refused = refused(request);

            assertAll(
                    () -> assertTrue(refused.detail().contains(unknown), "the refusal names the project"),
                    () -> assertFalse(Files.exists(base.resolve("projects").resolve(unknown)),
                            "no store is created for it"));
        }

        @Test
        @DisplayName("needs the lock manager, and the project for the project level")
        void needsTheLockManagerAndTheProject() {
            var withoutLocks = CatalogueChange.Request.builder()
                    .catalogue(CatalogueRequest.builder().base(base).descriptor(descriptor(MergeMode.PATCH))
                            .releaseRecords(List.of()).retired(Set.of()).build())
                    .level(CatalogueLevel.MACHINE).key(key).set(Map.of(COUNT, JsonNode.integer(2)))
                    .clock(Clock.systemUTC()).build();
            var withoutProject = CatalogueChange.Request.builder()
                    .catalogue(CatalogueRequest.builder().base(base).descriptor(descriptor(MergeMode.PATCH))
                            .releaseRecords(List.of()).retired(Set.of()).locks(locks).build())
                    .level(CatalogueLevel.PROJECT).key(key).set(Map.of(COUNT, JsonNode.integer(2)))
                    .clock(Clock.systemUTC()).build();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> CatalogueChange.apply(withoutLocks),
                            "a change without locks is an error"),
                    () -> assertThrows(IllegalArgumentException.class, () -> CatalogueChange.apply(withoutProject),
                            "a project change needs the project"));
        }
    }

    @Nested
    @DisplayName("The loader's rules before the write")
    class LoaderRules {

        @Test
        @DisplayName("a member of an entry the loader refuses is unset, and the entry goes with it")
        void unsetsAMemberOfARefusedEntry() throws Exception {
            Files.createDirectories(file(CatalogueLevel.MACHINE).getParent());
            Files.writeString(file(CatalogueLevel.MACHINE), """
                    {"format_version":1,"revision":1,"records":[{"bot_kind":"%s","count":"bad"}]}""".formatted(key));

            applied(CatalogueLevel.MACHINE, 1L, Map.of(), Set.of(COUNT), Set.of());

            var loaded = load();
            assertAll(
                    () -> assertTrue(loaded.refused().isEmpty(), "the refused entry is gone"),
                    () -> assertEquals(JsonNode.integer(1), member(loaded, COUNT), "the release value is in force"));
        }

        @Test
        @DisplayName("a set on an entry the loader refuses names the members that went with it")
        void namesTheMembersItDropped() throws Exception {
            writeRecords("{\"bot_kind\":\"" + key + "\",\"count\":\"bad\",\"note\":\"n\",\"label\":\"l\","
                    + "\"name\":\"mine\"}");

            var applied = applied(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.integer(3)), Set.of("label"),
                    Set.of());

            var loaded = load();
            assertAll(
                    () -> assertEquals(List.of(NAME, "note"), applied.dropped(),
                            "neither the set, the unset nor the key is named"),
                    () -> assertEquals(JsonNode.string("shipped"), member(loaded, NAME), "the dropped member is gone"));
        }

        @Test
        @DisplayName("a set on an entry in force drops nothing")
        void dropsNothingOfAnEntryInForce() throws Exception {
            writeRecords("{\"bot_kind\":\"" + key + "\",\"count\":2,\"name\":\"mine\"}");

            var applied = applied(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.integer(3)), Set.of(),
                    Set.of());

            assertAll(
                    () -> assertTrue(applied.dropped().isEmpty(), "no member is named as dropped"),
                    () -> assertEquals(JsonNode.string("mine"), member(load(), NAME), "the other member stays"));
        }

        @Test
        @DisplayName("a value the loader refuses is not written over one it refused for the same reason")
        void refusedValueIsNotReplacedByAnother() throws Exception {
            Files.createDirectories(file(CatalogueLevel.MACHINE).getParent());
            Files.writeString(file(CatalogueLevel.MACHINE), """
                    {"format_version":1,"revision":1,"records":[{"bot_kind":"%s","count":"bad"}]}""".formatted(key));
            var before = Files.readAllBytes(file(CatalogueLevel.MACHINE));

            var refused = refused(change(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.string("still-bad")),
                    Set.of(), Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, refused.reason(), "the change is refused"),
                    () -> assertEquals(1, refused.findings().size(), "the loader's finding is handed out"),
                    () -> assertArrayEquals(before, Files.readAllBytes(file(CatalogueLevel.MACHINE)),
                            "the level file is as it was"));
        }

        static Stream<Arguments> invalidChanges() {
            return Stream.of(
                    Arguments.of(Map.of(COUNT, JsonNode.string("many")), Code.CATALOGUE_RECORD_INVALID, false),
                    Arguments.of(Map.of("implementation", JsonNode.string("none")), Code.UNKNOWN_IMPLEMENTATION,
                            false),
                    Arguments.of(Map.of("enabled", JsonNode.string("no")), Code.CATALOGUE_RECORD_INVALID, false),
                    Arguments.of(Map.of(COUNT, JsonNode.integer(2)), Code.UNKNOWN_CATALOGUE_RECORD, true));
        }

        @ParameterizedTest(name = "{1}")
        @MethodSource("invalidChanges")
        @DisplayName("a change the next read would refuse is refused with the loader's finding, nothing written")
        void refusesWhatTheLoaderWouldRefuse(Map<String, JsonNode> set, Code code, boolean unknownKey) {
            var request = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(unknownKey ? key + "new" : key).set(set)
                    .clock(Clock.systemUTC()).build();

            var refused = refused(request);

            assertAll(
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, refused.reason(), "refused invalid_arguments"),
                    () -> assertEquals(List.of(code), refused.findings().stream().map(CatalogueFinding::code)
                            .toList(), "the loader's finding is named"),
                    () -> assertFalse(Files.exists(file(CatalogueLevel.MACHINE)), "nothing is stored at all"));
        }

        @Test
        @DisplayName("a machine change that makes the project's entry invalid is refused")
        void refusesWhatBreaksTheLevelAbove() {
            var complete = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(key + "own")
                    .set(Map.of(NAME, JsonNode.string("own"), "implementation", JsonNode.string("one-impl")))
                    .clock(Clock.systemUTC()).build();
            CatalogueChange.apply(complete);
            var above = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.PROJECT).key(key + "own").set(Map.of(COUNT, JsonNode.integer(5)))
                    .clock(Clock.systemUTC()).build();
            CatalogueChange.apply(above);
            var removal = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(key + "own").revision(1L)
                    .unset(Set.of(NAME, "implementation")).clock(Clock.systemUTC()).build();

            var refused = refused(removal);

            assertAll(
                    () -> assertEquals(List.of(CatalogueLevel.PROJECT),
                            refused.findings().stream().map(CatalogueFinding::level).toList(),
                            "the finding is the project entry's"),
                    () -> assertTrue(load().record(key + "own").isPresent(), "the record is still in force"));
        }
    }

    @Nested
    @DisplayName("Beside an entry the loader refuses because it names no key")
    class BesideAnEntryWithoutAKey {

        // the entry stands first, so that a removal of the entry behind it and one before it are both possible
        private static final String WITHOUT_KEY = "{\"count\":4}";

        @BeforeEach
        void writeTheFile() throws Exception {
            writeRecords(WITHOUT_KEY + ",{\"bot_kind\":\"" + key + "\",\"count\":2}");
        }

        @Test
        @DisplayName("a member of the valid record is set, and the entry stays as it is")
        void setsAMemberOfTheValidRecord() {
            applied(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.integer(3)), Set.of(), Set.of());

            var loaded = load();
            assertAll(
                    () -> assertEquals(JsonNode.integer(3), member(loaded, COUNT), "the change is in force"),
                    () -> assertEquals(List.of("/records/0/bot_kind"), pointers(loaded),
                            "the entry without a key is still reported"));
        }

        @Test
        @DisplayName("a new record is added")
        void addsANewRecord() {
            var added = key + "new";
            var request = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(added).revision(1L)
                    .set(Map.of(NAME, JsonNode.string("own"), "implementation", JsonNode.string("one-impl")))
                    .clock(Clock.systemUTC()).build();

            var result = CatalogueChange.apply(request);

            assertAll(
                    () -> assertInstanceOf(Applied.class, result, "the change is written"),
                    () -> assertTrue(load().record(added).isPresent(), "the new record is in force"));
        }

        @Test
        @DisplayName("a record is unset although the index of the entry moves with it")
        void theIndexOfTheEntryMoves() throws Exception {
            writeRecords("{\"bot_kind\":\"" + key + "\",\"count\":2}," + WITHOUT_KEY + ",7");

            applied(CatalogueLevel.MACHINE, 1L, Map.of(), Set.of(COUNT), Set.of());

            assertEquals(List.of("/records/0/bot_kind", "/records/1"), pointers(load()),
                    "both refused entries are kept and moved up");
        }

        @Test
        @DisplayName("a change that itself yields an entry the loader refuses is still refused")
        void refusesWhatTheChangeItselfBreaks() throws Exception {
            var before = Files.readAllBytes(file(CatalogueLevel.MACHINE));

            var refused = refused(change(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.string("many")),
                    Set.of(), Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, refused.reason(), "the change is refused"),
                    () -> assertEquals(List.of(key), refused.findings().stream().map(CatalogueFinding::key).toList(),
                            "the finding is the one of the change alone"),
                    () -> assertArrayEquals(before, Files.readAllBytes(file(CatalogueLevel.MACHINE)),
                            "the level file is as it was"));
        }

        private List<String> pointers(Catalogue loaded) {
            return loaded.refused().stream().map(CatalogueFinding::pointer).toList();
        }
    }

    @Nested
    @DisplayName("A record no level holds")
    class UnknownRecord {

        private CatalogueChange.Request onKey(String named, Map<String, JsonNode> set, Set<String> unset) {
            return CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(named).set(set).unset(unset).clock(Clock.systemUTC()).build();
        }

        static Stream<Arguments> changesOfARecord() {
            return Stream.of(
                    Arguments.of("an unset", Map.of(), Set.of(COUNT)),
                    Arguments.of("a set and an unset", Map.of(NAME, JsonNode.string("own")), Set.of(COUNT)),
                    Arguments.of("a switch-off", Map.of("enabled", JsonNode.bool(false)), Set.of()),
                    Arguments.of("a switch-on", Map.of("enabled", JsonNode.bool(true)), Set.of()));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("changesOfARecord")
        @DisplayName("is not found by a change that only a record there is can take")
        void isNotFound(String label, Map<String, JsonNode> set, Set<String> unset) {
            var unknown = key + "unknown";

            var refused = refused(onKey(unknown, set, unset));

            assertAll(
                    () -> assertEquals(Refusal.TARGET_NOT_FOUND, refused.reason(), "refused target_not_found"),
                    () -> assertTrue(refused.detail().contains(unknown), "the refusal names the key"),
                    () -> assertFalse(Files.exists(file(CatalogueLevel.MACHINE)), "nothing is written at all"));
        }

        @Test
        @DisplayName("is told from a member a known record does not set, and from a new record that is incomplete")
        void isToldFromAWrongMember() {
            var member = refused(onKey(key, Map.of(), Set.of(COUNT)));
            var incomplete = refused(onKey(key + "new", Map.of(COUNT, JsonNode.integer(2)), Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, member.reason(), "the member is the wrong one"),
                    () -> assertEquals(List.of(COUNT), member.members(), "the refusal names the member"),
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, incomplete.reason(), "a new record is incomplete"));
        }

        @Test
        @DisplayName("is known again when a level switched it off, and when its one entry is refused")
        void aSwitchedOffAndARefusedRecordAreHeld() throws Exception {
            applied(CatalogueLevel.MACHINE, null, Map.of("enabled", JsonNode.bool(false)), Set.of(), Set.of());
            var on = applied(CatalogueLevel.MACHINE, 1L, Map.of("enabled", JsonNode.bool(true)), Set.of(), Set.of());
            var refusedKey = key + "own";
            writeRecords("{\"bot_kind\":\"" + refusedKey + "\",\"count\":2}");
            var removal = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(refusedKey).revision(1L).unset(Set.of(COUNT))
                    .clock(Clock.systemUTC()).build();

            var removed = CatalogueChange.apply(removal);

            assertAll(
                    () -> assertEquals(2, on.revision(), "the record is switched on again"),
                    () -> assertInstanceOf(Applied.class, removed, "the refused entry is removed"),
                    () -> assertTrue(load().refused().isEmpty(), "nothing is refused any more"));
        }
    }

    @Nested
    @DisplayName("A project-level unset of a host-deciding member names the value that comes into force")
    class ExpectedOverrides {

        @Test
        @DisplayName("writes the unset when the lower value is the one the operator saw")
        void writesWhenTheLowerValueMatches() {
            var below = "below.example";
            applied(CatalogueLevel.MACHINE, null, Map.of(HOST, JsonNode.string(below)), Set.of(), Set.of(HOST));
            applied(CatalogueLevel.PROJECT, null, Map.of(HOST, JsonNode.string("project.example")), Set.of(),
                    Set.of(HOST));

            var result = CatalogueChange.apply(change(CatalogueLevel.PROJECT, 1L, Map.of(), Set.of(HOST),
                    Set.of(HOST), Map.of(HOST, JsonNode.string(below))));

            var loaded = load();
            assertAll("the expected lower value admits the unset",
                    () -> assertInstanceOf(Applied.class, result, "the change is written"),
                    () -> assertEquals(JsonNode.string(below), member(loaded, HOST),
                            "the lower value is in force again"),
                    () -> assertEquals(CatalogueLevel.MACHINE,
                            loaded.record(key).orElseThrow().memberLevels().get(HOST),
                            "the machine level sets the member again"));
        }

        @Test
        @DisplayName("writes the unset when the operator saw no value below")
        void writesWhenNoLowerValueExists() {
            applied(CatalogueLevel.PROJECT, null, Map.of(HOST, JsonNode.string("project.example")), Set.of(),
                    Set.of(HOST));

            var result = CatalogueChange.apply(change(CatalogueLevel.PROJECT, 1L, Map.of(), Set.of(HOST),
                    Set.of(HOST), Map.of(HOST, JsonNode.nullValue())));

            var loaded = load();
            assertAll("the answered absence admits the unset",
                    () -> assertInstanceOf(Applied.class, result, "the change is written"),
                    () -> assertFalse(loaded.record(key).orElseThrow().members().containsKey(HOST),
                            "no level sets the member any more"));
        }

        @Test
        @DisplayName("answers a conflict naming the member and writes nothing when the lower value changed")
        void conflictsWhenTheLowerValueChanged() throws Exception {
            var seen = "seen.example";
            var changed = "changed.example";
            applied(CatalogueLevel.MACHINE, null, Map.of(HOST, JsonNode.string(seen)), Set.of(), Set.of(HOST));
            applied(CatalogueLevel.PROJECT, null, Map.of(HOST, JsonNode.string("project.example")), Set.of(),
                    Set.of(HOST));
            applied(CatalogueLevel.MACHINE, 1L, Map.of(HOST, JsonNode.string(changed)), Set.of(), Set.of(HOST));
            var before = Files.readAllBytes(file(CatalogueLevel.PROJECT));

            var refused = refused(change(CatalogueLevel.PROJECT, 1L, Map.of(), Set.of(HOST), Set.of(HOST),
                    Map.of(HOST, JsonNode.string(seen))));

            assertAll("a changed lower value refuses the unset",
                    () -> assertEquals(Refusal.CONFLICT, refused.reason(), "the change is refused conflict"),
                    () -> assertEquals(List.of(HOST), refused.members(), "the refusal names the member"),
                    () -> assertArrayEquals(before, Files.readAllBytes(file(CatalogueLevel.PROJECT)),
                            "the level file is byte for byte the same"),
                    () -> assertFalse(refused.detail().contains(seen) || refused.detail().contains(changed),
                            "the refusal shows no value"),
                    () -> assertFalse(refused.toString().contains(seen) || refused.toString().contains(changed),
                            "the refusal record holds no value"));
        }

        @Test
        @DisplayName("refuses a missing entry and one for a member the change does not unset")
        void refusesMissingAndSurplusEntries() throws Exception {
            applied(CatalogueLevel.MACHINE, null, Map.of(HOST, JsonNode.string("below.example")), Set.of(),
                    Set.of(HOST));
            applied(CatalogueLevel.PROJECT, null,
                    Map.of(HOST, JsonNode.string("project.example"), COUNT, JsonNode.integer(3)), Set.of(),
                    Set.of(HOST));
            var before = Files.readAllBytes(file(CatalogueLevel.PROJECT));

            var missing = refused(change(CatalogueLevel.PROJECT, 1L, Map.of(), Set.of(HOST), Set.of(HOST),
                    Map.of()));
            var surplus = refused(change(CatalogueLevel.PROJECT, 1L, Map.of(), Set.of(HOST), Set.of(HOST),
                    Map.of(HOST, JsonNode.string("below.example"), COUNT, JsonNode.integer(3))));
            var machineEntry = refused(change(CatalogueLevel.MACHINE, 1L, Map.of(), Set.of(HOST), Set.of(HOST),
                    Map.of(HOST, JsonNode.string("below.example"))));

            assertAll("the named lower values are checked by name",
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, missing.reason(),
                            "a missing entry is invalid arguments"),
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, surplus.reason(),
                            "an entry for a member the change does not unset is invalid arguments"),
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, machineEntry.reason(),
                            "the machine level takes no expected override"),
                    () -> assertArrayEquals(before, Files.readAllBytes(file(CatalogueLevel.PROJECT)),
                            "the level file is byte for byte the same"));
        }

        @Test
        @DisplayName("the machine level and a member that decides nothing need no entry")
        void machineAndOrdinaryMemberNeedNoEntry() {
            applied(CatalogueLevel.MACHINE, null,
                    Map.of(HOST, JsonNode.string("below.example"), COUNT, JsonNode.integer(4)), Set.of(),
                    Set.of(HOST));
            applied(CatalogueLevel.PROJECT, null, Map.of(COUNT, JsonNode.integer(2)), Set.of(), Set.of());

            var machineUnset = CatalogueChange.apply(change(CatalogueLevel.MACHINE, 1L, Map.of(), Set.of(HOST),
                    Set.of(HOST)));
            var projectUnset = CatalogueChange.apply(change(CatalogueLevel.PROJECT, 1L, Map.of(), Set.of(COUNT),
                    Set.of()));

            assertAll("only a project-level host-deciding unset needs an entry",
                    () -> assertInstanceOf(Applied.class, machineUnset, "the machine unset is written"),
                    () -> assertInstanceOf(Applied.class, projectUnset, "the ordinary member unset is written"));
        }
    }

    @Nested
    @DisplayName("A path that holds something other than a regular file")
    class NoRegularFile {

        private void directoryAt(Path path) throws Exception {
            Files.createDirectories(path);
            Files.writeString(path.resolve("kept"), "content");
        }

        private List<String> names() throws Exception {
            try (var entries = Files.list(file(CatalogueLevel.MACHINE).getParent())) {
                return entries.map(entry -> entry.getFileName().toString()).sorted().toList();
            }
        }

        @ParameterizedTest(name = "the change names the refused file: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("in the place of the level file refuses the change with nothing staged and nothing recorded")
        void inThePlaceOfTheLevelFile(boolean rewrites) throws Exception {
            directoryAt(file(CatalogueLevel.MACHINE));
            var request = CatalogueChange.Request.builder().catalogue(catalogue(withoutOperatorRecord()))
                    .level(CatalogueLevel.MACHINE).key(key).set(Map.of(COUNT, JsonNode.integer(3)))
                    .rewritesRefusedFile(rewrites).clock(Clock.systemUTC()).build();

            var refused = refused(request);

            var loaded = load();
            assertAll(
                    () -> assertEquals(Refusal.FILE_REFUSED, refused.reason(), "the path refuses the change"),
                    () -> assertFalse(refused.rewritable(), "an occupied path is not rewritable"),
                    () -> assertEquals(1, refused.findings().size(), "the loader's finding is handed out"),
                    () -> assertTrue(refused.detail().contains(CATALOGUE + ".json"), "the refusal names the path"),
                    () -> assertEquals(List.of(CATALOGUE + ".json"), names(), "nothing is staged beside it"),
                    () -> assertEquals(CatalogueLevelFile.State.REFUSED,
                            loaded.levelFile(CatalogueLevel.MACHINE).orElseThrow().state(),
                            "the next load reports the path"),
                    () -> assertEquals(JsonNode.integer(1), member(loaded, COUNT), "the release is in force"));
        }

        @ParameterizedTest(name = "the change names the refused file: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("in the place of the sidecar refuses the change and the level reads refused")
        void inThePlaceOfTheSidecar(boolean rewrites) throws Exception {
            applied(CatalogueLevel.MACHINE, null, Map.of(COUNT, JsonNode.integer(2)), Set.of(), Set.of());
            directoryAt(sidecar(CatalogueLevel.MACHINE));
            var request = CatalogueChange.Request.builder().catalogue(catalogue(withoutOperatorRecord()))
                    .level(CatalogueLevel.MACHINE).key(key).revision(1L).set(Map.of(COUNT, JsonNode.integer(3)))
                    .rewritesRefusedFile(rewrites).clock(Clock.systemUTC()).build();

            var refused = refused(request);

            var loaded = load();
            assertAll(
                    () -> assertEquals(Refusal.FILE_REFUSED, refused.reason(), "the path refuses the change"),
                    () -> assertFalse(refused.rewritable(), "the occupied sidecar path is not rewritable"),
                    () -> assertTrue(refused.detail().contains(CATALOGUE + ".json.hmac"),
                            "the refusal names the sidecar"),
                    () -> assertEquals(List.of(CATALOGUE + ".json", CATALOGUE + ".json.hmac"), names(),
                            "nothing is staged beside them"),
                    () -> assertEquals(CatalogueLevelFile.State.REFUSED,
                            loaded.levelFile(CatalogueLevel.MACHINE).orElseThrow().state(),
                            "the level reads refused while the sidecar path is occupied"),
                    () -> assertFalse(loaded.refused().isEmpty(), "the refused level carries its finding"));
        }

        @Test
        @DisplayName("a symbolic link in the place of the level file is not replaced")
        void aLinkIsNotReplaced() throws Exception {
            applied(CatalogueLevel.MACHINE, null, Map.of(COUNT, JsonNode.integer(2)), Set.of(), Set.of());
            var target = base.resolve("elsewhere.json");
            Files.move(file(CatalogueLevel.MACHINE), target);
            Files.createSymbolicLink(file(CatalogueLevel.MACHINE), target);

            var refused = refused(change(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.integer(3)), Set.of(),
                    Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.FILE_REFUSED, refused.reason(), "the link refuses the change"),
                    () -> assertFalse(refused.rewritable(), "a symbolic link path is not rewritable"),
                    () -> assertTrue(Files.isSymbolicLink(file(CatalogueLevel.MACHINE)), "the symbolic link is kept"),
                    () -> assertEquals(CatalogueLevelFile.State.REFUSED,
                            load().levelFile(CatalogueLevel.MACHINE).orElseThrow().state(),
                            "the level reads refused while the link stands there"));
        }

        @Test
        @DisplayName("where the directory of the level files belongs stops the change before its record")
        void inThePlaceOfTheDirectory() throws Exception {
            Files.writeString(base.resolve("catalogues"), "no directory");
            var request = CatalogueChange.Request.builder().catalogue(catalogue(withoutOperatorRecord()))
                    .level(CatalogueLevel.MACHINE).key(key).set(Map.of(COUNT, JsonNode.integer(3)))
                    .clock(Clock.systemUTC()).build();

            assertAll(
                    () -> assertThrows(IllegalStateException.class, () -> CatalogueChange.apply(request),
                            "the change needs a directory"),
                    () -> assertEquals(JsonNode.integer(1), member(load(), COUNT), "the next load works again"));
        }
    }

    @Nested
    @DisplayName("A member that decides what runs on the host or where data goes")
    class HostDeciding {

        @Test
        @DisplayName("is refused by name without the confirmation, and nothing is written")
        void isRefusedWithoutConfirmation() {
            var refused = refused(change(CatalogueLevel.MACHINE, null,
                    Map.of(HOST, JsonNode.string("data.example"), COUNT, JsonNode.integer(2)), Set.of(), Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, refused.reason(), "refused invalid_arguments"),
                    () -> assertEquals(List.of(HOST), refused.members(), "the unconfirmed member is named"),
                    () -> assertFalse(Files.exists(file(CatalogueLevel.MACHINE)), "nothing is written at all"));
        }

        @Test
        @DisplayName("is refused by name when it is unset without the confirmation, and the file stays as it is")
        void isRefusedWhenUnsetWithoutConfirmation() throws Exception {
            // the unset puts the value of the level below back in force, as a set of that value would
            applied(CatalogueLevel.MACHINE, null, Map.of(HOST, JsonNode.string("data.example")), Set.of(),
                    Set.of(HOST));
            var before = Files.readAllBytes(file(CatalogueLevel.MACHINE));

            var refused = refused(change(CatalogueLevel.MACHINE, 1L, Map.of(), Set.of(HOST), Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, refused.reason(), "refused invalid_arguments"),
                    () -> assertEquals(List.of(HOST), refused.members(), "the unconfirmed member is named"),
                    () -> assertArrayEquals(before, Files.readAllBytes(file(CatalogueLevel.MACHINE)),
                            "the level file is as it was"));
        }

        @Test
        @DisplayName("is refused when the confirmation names a member the change does not set as host-deciding")
        void isRefusedWithAConfirmationOfSomethingElse() {
            var refused = refused(change(CatalogueLevel.MACHINE, null, Map.of(COUNT, JsonNode.integer(2)),
                    Set.of(), Set.of(HOST, COUNT)));

            assertEquals(List.of(COUNT, HOST), refused.members(), "the surplus confirmations are named");
        }

        @Test
        @DisplayName("is written with the HMAC sidecar when confirmed, and the next read applies the file")
        void isWrittenWithItsSidecar() {
            var host = Generators.letterStrings(4, 10).next() + ".example";
            var security = new ArrayList<CatalogueFinding>();

            applied(CatalogueLevel.MACHINE, null, Map.of(HOST, JsonNode.string(host)), Set.of(), Set.of(HOST));

            var loaded = CatalogueLoader.load(catalogue(security::add));
            assertAll(
                    () -> assertTrue(Files.exists(sidecar(CatalogueLevel.MACHINE)), "the sidecar is written"),
                    () -> assertEquals(JsonNode.string(host), member(loaded, HOST), "the sealed file is applied"),
                    () -> assertTrue(loaded.refused().isEmpty(), "the file does not read as tampered"),
                    () -> assertTrue(security.isEmpty(), "no security record is reported"));
        }

        @Test
        @DisplayName("keeps the sidecar current for a later change and removes it with the last such member")
        void keepsAndRemovesTheSidecar() {
            applied(CatalogueLevel.MACHINE, null, Map.of(HOST, JsonNode.string("data.example")), Set.of(),
                    Set.of(HOST));

            applied(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.integer(6)), Set.of(), Set.of());
            var sealed = load();
            applied(CatalogueLevel.MACHINE, 2L, Map.of(), Set.of(HOST), Set.of(HOST));

            var open = load();
            assertAll(
                    () -> assertTrue(sealed.refused().isEmpty(), "the rewritten sealed file verifies"),
                    () -> assertEquals(JsonNode.integer(6), member(sealed, COUNT), "the later change is in force"),
                    () -> assertFalse(Files.exists(sidecar(CatalogueLevel.MACHINE)), "the sidecar is removed"),
                    () -> assertTrue(open.refused().isEmpty(), "the file without sidecar is applied"),
                    () -> assertEquals(JsonNode.integer(6), member(open, COUNT), "the other member stays"));
        }

        @Test
        @DisplayName("needs the integrity key")
        void needsTheIntegrityKey() {
            var request = CatalogueChange.Request.builder()
                    .catalogue(CatalogueRequest.builder().base(base).descriptor(descriptor(MergeMode.PATCH))
                            .releaseRecords(List.of(releaseRecord())).retired(Set.of()).locks(locks).build())
                    .level(CatalogueLevel.MACHINE).key(key).set(Map.of(HOST, JsonNode.string("data.example")))
                    .confirmed(Set.of(HOST)).clock(Clock.systemUTC()).build();

            assertThrows(IllegalStateException.class, () -> CatalogueChange.apply(request),
                    "a sealed file without a key is an error");

            assertFalse(Files.exists(file(CatalogueLevel.MACHINE)), "no unsealed file is written");
        }
    }

    @Nested
    @DisplayName("A write that stops on the way")
    class Stopped {

        @ParameterizedTest
        @EnumSource(StagedPair.Step.class)
        @DisplayName("leaves the new state after any step, and never a file that reads as tampered")
        void leavesTheNewState(StagedPair.Step stop) {
            applied(CatalogueLevel.MACHINE, null, Map.of(HOST, JsonNode.string("old.example")), Set.of(),
                    Set.of(HOST));
            var request = change(CatalogueLevel.MACHINE, 1L, Map.of(HOST, JsonNode.string("new.example")),
                    Set.of(), Set.of(HOST));
            var security = new ArrayList<CatalogueFinding>();

            assertThrows(IllegalStateException.class, () -> CatalogueChange.apply(request, step -> {
                if (step == stop) {
                    throw new IllegalStateException("stopped after " + step);
                }
            }), "the write stops at the step");

            var loaded = CatalogueLoader.load(catalogue(security::add));
            assertAll(
                    () -> assertEquals(JsonNode.string("new.example"), member(loaded, HOST), "the new state is read"),
                    () -> assertEquals(CatalogueLevelFile.read(CatalogueLevel.MACHINE, 2),
                            loaded.levelFile(CatalogueLevel.MACHINE).orElseThrow(), "the new revision is read"),
                    () -> assertTrue(loaded.refused().isEmpty(), "nothing reads as tampered"),
                    () -> assertTrue(security.isEmpty(), "no security record is reported"));
        }

        @Test
        @DisplayName("behind the replaced file leaves the old sidecar, which the next read removes")
        void removesTheSidecarTheStoppedWriteLeft() {
            applied(CatalogueLevel.MACHINE, null,
                    Map.of(HOST, JsonNode.string("old.example"), COUNT, JsonNode.integer(5)), Set.of(), Set.of(HOST));
            var request = change(CatalogueLevel.MACHINE, 1L, Map.of(), Set.of(HOST), Set.of(HOST));
            assertThrows(IllegalStateException.class, () -> CatalogueChange.apply(request, step -> {
                if (step == StagedPair.Step.FILE_REPLACED) {
                    throw new IllegalStateException("stopped after " + step);
                }
            }), "the write stops behind the file");
            var sidecarLeft = Files.exists(sidecar(CatalogueLevel.MACHINE));
            var security = new ArrayList<CatalogueFinding>();

            var loaded = CatalogueLoader.load(catalogue(security::add));

            assertAll(
                    () -> assertTrue(sidecarLeft, "the sidecar of the old file was left"),
                    () -> assertEquals(JsonNode.integer(5), member(loaded, COUNT), "the new file is applied"),
                    () -> assertFalse(Files.exists(sidecar(CatalogueLevel.MACHINE)), "the old sidecar is removed"),
                    () -> assertTrue(security.isEmpty(), "no security record is reported"));
        }

        @Test
        @DisplayName("leaves the old state when only the file was staged")
        void leavesTheOldState() throws Exception {
            applied(CatalogueLevel.MACHINE, null, Map.of(HOST, JsonNode.string("old.example")), Set.of(),
                    Set.of(HOST));
            var staged = file(CatalogueLevel.MACHINE).resolveSibling(
                    CATALOGUE + ".json.tmp." + TransactionId.generate(Clock.systemUTC()).value());
            Files.writeString(staged, "{\"format_version\":1,\"revision\":2,\"records\":[]}");

            var loaded = load();

            assertAll(
                    () -> assertEquals(JsonNode.string("old.example"), member(loaded, HOST), "the old state is read"),
                    () -> assertTrue(loaded.refused().isEmpty(), "nothing reads as tampered"),
                    () -> assertFalse(Files.exists(staged), "the incomplete staging is discarded"));
        }

        @Test
        @DisplayName("is settled by the next change, whose base is the state after the stopped write")
        void isSettledByTheNextChange() {
            var request = change(CatalogueLevel.MACHINE, null, Map.of(COUNT, JsonNode.integer(2)), Set.of(),
                    Set.of());
            assertThrows(IllegalStateException.class, () -> CatalogueChange.apply(request, _ -> {
                throw new IllegalStateException("stopped when staged");
            }), "the write stops when staged");

            var stale = refused(request);
            var next = applied(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.integer(3)), Set.of(), Set.of());

            assertAll(
                    () -> assertEquals(Refusal.CONFLICT, stale.reason(), "the repeated change is a conflict"),
                    () -> assertEquals(1L, stale.currentRevision(), "the conflict names the settled revision"),
                    () -> assertEquals(2, next.revision(), "the next change follows the settled one"));
        }
    }

    @Nested
    @DisplayName("A level file the loader refuses as a whole")
    class RefusedFile {

        private void tamper() throws Exception {
            applied(CatalogueLevel.MACHINE, null, Map.of(HOST, JsonNode.string("data.example")), Set.of(),
                    Set.of(HOST));
            applied(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.integer(6)), Set.of(), Set.of());
            Files.writeString(file(CatalogueLevel.MACHINE),
                    Files.readString(file(CatalogueLevel.MACHINE)).replace("data.example", "evil.example"));
        }

        @Test
        @DisplayName("is not written by a change that does not name it")
        void isNotWrittenUnnamed() throws Exception {
            tamper();
            var before = Files.readAllBytes(file(CatalogueLevel.MACHINE));

            var refused = refused(change(CatalogueLevel.MACHINE, 2L, Map.of(COUNT, JsonNode.integer(7)), Set.of(),
                    Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.FILE_REFUSED, refused.reason(), "the refused file stops the change"),
                    () -> assertTrue(refused.rewritable(), "a refused file with a free path is rewritable"),
                    () -> assertEquals(List.of(Code.CATALOGUE_TAMPERED),
                            refused.findings().stream().map(CatalogueFinding::code).toList(),
                            "the refusal names catalogue_tampered"),
                    () -> assertArrayEquals(before, Files.readAllBytes(file(CatalogueLevel.MACHINE)),
                            "the tampered file is left as found"));
        }

        @Test
        @DisplayName("inside a record hands out why, also when the reader points at that record")
        void handsOutWhyAnUnreadableRecordRefusesTheFile() throws Exception {
            // the JSON reader refuses the document for a member that occurs twice, with a pointer into records/0
            writeRecords("{\"%s\":\"%s\",\"name\":\"one\",\"name\":\"two\"}".formatted(KEY_MEMBER, key));

            var refused = refused(change(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.integer(7)), Set.of(),
                    Set.of()));

            assertAll(
                    () -> assertEquals(Refusal.FILE_REFUSED, refused.reason(), "the refused file stops the change"),
                    () -> assertEquals(1, refused.findings().size(), "the loader's finding is handed out"));
        }

        @Test
        @DisplayName("as nested too deep is not written again by a change that is nested too deep as well")
        void isNotWrittenAgainNestedTooDeep() throws Exception {
            var deep = JsonNode.integer(1);
            for (var level = 0; level < 20; level++) {
                deep = JsonNode.array(List.of(deep));
            }
            writeRecords("{\"%s\":\"%s\",\"extra\":%s}".formatted(KEY_MEMBER, key, CanonicalJson.write(deep)));
            var before = Files.readAllBytes(file(CatalogueLevel.MACHINE));
            var request = CatalogueChange.Request.builder().catalogue(catalogue(withoutOperatorRecord()))
                    .level(CatalogueLevel.MACHINE).key(key).set(Map.of("extra", deep)).rewritesRefusedFile(true)
                    .clock(Clock.systemUTC()).build();

            var refused = refused(request);

            assertAll(
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, refused.reason(), "the change is refused"),
                    () -> assertEquals(1, refused.findings().size(), "the loader's finding is handed out"),
                    () -> assertArrayEquals(before, Files.readAllBytes(file(CatalogueLevel.MACHINE)),
                            "the level file is as it was"));
        }

        @Test
        @DisplayName("at the last revision but one is written again at the last revision, not at revision 1")
        void keepsARevisionThatStillHasANext() throws Exception {
            Files.createDirectories(file(CatalogueLevel.MACHINE).getParent());
            // refused whole: records is no array
            Files.writeString(file(CatalogueLevel.MACHINE),
                    "{\"format_version\":1,\"revision\":%d,\"records\":7}".formatted(Long.MAX_VALUE - 1));
            var request = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(key).set(Map.of(COUNT, JsonNode.integer(7)))
                    .rewritesRefusedFile(true).clock(Clock.systemUTC()).build();

            var applied = assertInstanceOf(Applied.class, CatalogueChange.apply(request), "the change is written");

            assertEquals(Long.MAX_VALUE, applied.revision(), "the revision does not go back");
        }

        @Test
        @DisplayName("above the reader bound is not written again by a change that is above the bound as well")
        void isNotWrittenAgainAboveTheBound() throws Exception {
            Files.createDirectories(file(CatalogueLevel.MACHINE).getParent());
            Files.write(file(CatalogueLevel.MACHINE), new byte[JsonDocument.MAX_BYTES + 1]);
            var before = Files.readAllBytes(file(CatalogueLevel.MACHINE));
            // two strings within the bound of one string, together above the bound of the file
            var half = JsonNode.string("x".repeat(JsonDocument.MAX_BYTES * 3 / 5));
            var request = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(key).set(Map.of(NAME, half, "extra", half))
                    .rewritesRefusedFile(true).clock(Clock.systemUTC()).build();

            var refused = refused(request);

            assertAll(
                    () -> assertEquals(Refusal.INVALID_ARGUMENTS, refused.reason(), "the change is refused"),
                    () -> assertEquals(1, refused.findings().size(), "the loader's finding is handed out"),
                    () -> assertArrayEquals(before, Files.readAllBytes(file(CatalogueLevel.MACHINE)),
                            "the level file is as it was"));
        }

        @Test
        @DisplayName("is written again by a change that names it, without the records it held")
        void isWrittenAgainByTheChangeThatNamesIt() throws Exception {
            tamper();
            var request = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(key).set(Map.of(COUNT, JsonNode.integer(7)))
                    .rewritesRefusedFile(true).clock(Clock.systemUTC()).build();

            var applied = assertInstanceOf(Applied.class, CatalogueChange.apply(request), "the change is written");

            var loaded = load();
            assertAll(
                    () -> assertEquals(3, applied.revision(), "the revision does not go back"),
                    () -> assertTrue(applied.rewroteRefusedFile(), "the record says the file was rewritten"),
                    () -> assertTrue(loaded.refused().isEmpty(), "the file is read again"),
                    () -> assertEquals(JsonNode.integer(7), member(loaded, COUNT), "the change is in force"),
                    () -> assertFalse(loaded.record(key).orElseThrow().members().containsKey(HOST),
                            "the tampered member is not kept"),
                    () -> assertFalse(Files.exists(sidecar(CatalogueLevel.MACHINE)), "the stale sidecar is removed"));
        }

        @Test
        @DisplayName("starts at revision 1 again when it is no JSON document")
        void startsAgainForAnUnreadableFile() throws Exception {
            Files.createDirectories(file(CatalogueLevel.MACHINE).getParent());
            Files.writeString(file(CatalogueLevel.MACHINE), "not a document");
            var request = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(key).set(Map.of(COUNT, JsonNode.integer(7)))
                    .rewritesRefusedFile(true).clock(Clock.systemUTC()).build();

            var applied = assertInstanceOf(Applied.class, CatalogueChange.apply(request), "the change is written");

            assertEquals(1, applied.revision(), "an unreadable file shows no revision");
        }

        static Stream<Arguments> wrongNamings() {
            // whether the file in place is refused, the revision the change names
            return Stream.of(Arguments.of(true, 2L), Arguments.of(false, 2L), Arguments.of(false, null));
        }

        @ParameterizedTest(name = "refused file: {0}, based on {1}")
        @MethodSource("wrongNamings")
        @DisplayName("a naming with a revision, and one of a file that is read or absent, is refused conflict")
        void refusesAWrongNaming(boolean refusedFile, Long named) throws Exception {
            if (refusedFile) {
                tamper();
            } else if (named != null) {
                applied(CatalogueLevel.MACHINE, null, Map.of(COUNT, JsonNode.integer(5)), Set.of(), Set.of());
                applied(CatalogueLevel.MACHINE, 1L, Map.of(COUNT, JsonNode.integer(6)), Set.of(), Set.of());
            }
            var request = CatalogueChange.Request.builder().catalogue(catalogue(CatalogueAudit.NONE))
                    .level(CatalogueLevel.MACHINE).key(key).revision(named)
                    .set(Map.of(COUNT, JsonNode.integer(7))).rewritesRefusedFile(true).clock(Clock.systemUTC())
                    .build();

            var refused = refused(request);

            assertAll(
                    () -> assertEquals(Refusal.CONFLICT, refused.reason(), "a wrong naming is a conflict"),
                    () -> assertEquals(!refusedFile && named != null ? Long.valueOf(2) : null,
                            refused.currentRevision(), "only a file that was read has a revision"));
        }
    }
}
