/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import org.easymock.EasyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.catalogue.CatalogueFinding;
import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.EnrolmentSidecar;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.TransactionId;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The machine's provider defaults and the revision rule of {@code machine-config.json} (Store Schemas § Machine
 * Configuration Store, § Machine Provider Defaults): the member is written and the other members of the operator's
 * document survive, among them {@code credentials.store}; a change against an older revision is refused with the current
 * value.
 * <p>
 * The member names, the format version, the provider, variant and credential-store wire names and the schema defaults
 * are the specified document format. The revisions, the limits, the credential keys and the free text of the members
 * the store copies through are generated; the free text keeps a dash, a dot and a space, because it goes through a
 * parse and a write of the document. {@code plan_defaults} carries a schema value, because the codec owns that member.
 */
@EnableGeneratorController
@DisplayName("Machine configuration store")
class MachineConfigurationStoreTest {

    @TempDir
    Path base;

    private Path file;
    private MachineConfigurationStore store;

    private long revision;
    private int maxBuildSlots;
    private int lspIdleTimeout;
    private String harness;
    private final String landing = "landing.main";
    private String githubKey;
    private Instant verifiedAt;

    @BeforeEach
    void createStore() {
        revision = Generators.longs(1, 1_000_000).next();
        maxBuildSlots = Generators.integers(1, 16).next();
        lspIdleTimeout = Generators.integers(60, 86_400).next();
        harness = freeText();
        githubKey = credentialKey();
        verifiedAt = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        store = new MachineConfigurationStore(MachineConfigurationStore.file(base), new TestLocks());
        file = base.resolve(MachineConfigurationStore.FILE_NAME);
    }

    /** @return a generated credential key of the grammar of {@link ProviderDefault}, with an inner dash */
    private static String credentialKey() {
        return CoreGenerators.lowerCaseWords(3, 12).next() + "-" + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    /** @return a generated free text with a dash, a dot and a space, none of which JSON escapes */
    private static String freeText() {
        return CoreGenerators.lowerCaseWords(3, 12).next() + "-" + CoreGenerators.lowerCaseWords(3, 12).next()
                + " " + CoreGenerators.lowerCaseWords(3, 12).next()
                + "." + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    /** @return the operator's document at the generated revision, with members the store does not own */
    private String document() {
        return """
                {"format_version":1,"revision":%d,"max_build_slots":%d,"lsp_idle_timeout_seconds":%d,
                 "credentials":{"store":"os"},
                 "harnesses":{"default":"%s"},
                 "plan_defaults":{"landing":"%s"}}""".formatted(revision, maxBuildSlots, lspIdleTimeout, harness,
                landing);
    }

    private ProviderDefaults defaults() {
        return new ProviderDefaults(Map.of(
                Provider.GITHUB, ProviderDefault.verified(result(), ProviderVariant.NATIVE)
                        .withCredentialKey(githubKey),
                Provider.SONAR, ProviderDefault.unavailable(null)));
    }

    private VerificationResult result() {
        return new VerificationResult(true, verifiedAt, List.of(
                new VerificationResult.Check("origin", true),
                new VerificationResult.Check("whoami", true)));
    }

    @Test
    @DisplayName("an absent document reads no provider at revision 0")
    void absent() {
        var read = store.read();

        assertAll(
                () -> assertTrue(read.providers().providers().isEmpty(), "an absent document holds no provider"),
                () -> assertEquals(0L, read.revision(), "an absent document is at revision 0"));
    }

    @Test
    @DisplayName("reads the provider defaults of the document and ignores the members it does not own")
    void read() throws Exception {
        var gitKey = credentialKey();
        Files.writeString(file, """
                {"format_version":1,"revision":%d,"max_build_slots":%d,"lsp_idle_timeout_seconds":%d,
                 "credentials":{"store":"file"},
                 "providers":{"git":{"available":true,"variant":"cli","credential_key":"%s",
                  "verification":{"passed":true,"at":"2026-10-29T10:00:00Z",
                   "checks":[{"check":"origin","ok":true}]}}}}"""
                .formatted(revision, maxBuildSlots, lspIdleTimeout, gitKey), UTF_8);

        var read = store.read();
        var git = read.providers().of(Provider.GIT).orElseThrow();

        assertAll(
                () -> assertEquals(revision, read.revision(), "the revision of the document must be read"),
                () -> assertTrue(git.available(), "the git provider must be available"),
                () -> assertEquals(ProviderVariant.CLI, git.variant(),
                        "the variant of git must be read"),
                () -> assertEquals(gitKey, git.credentialKey(),
                        "the credential key of git must be read"),
                () -> assertEquals(List.of(new VerificationResult.Check("origin", true)),
                        git.verification().checks(), "the verification's checks must be read"),
                () -> assertFalse(read.providers().available(Provider.GITHUB),
                        "an unnamed provider is not available"));
    }

    @Test
    @DisplayName("a write replaces providers alone, keeps credentials.store and the other members, and bumps the revision")
    void writeProviders() throws Exception {
        Files.writeString(file, document(), UTF_8);

        store.writeProviders(defaults(), revision);

        var read = store.read();
        var written = Files.readString(file, UTF_8);
        assertAll(
                () -> assertEquals(revision + 1, read.revision(), "the write must bump the revision by one"),
                () -> assertEquals(defaults(), read.providers(), "the written defaults must be read back"),
                () -> assertTrue(read.providers().available(Provider.GITHUB), "github must be available"),
                () -> assertFalse(read.providers().available(Provider.SONAR), "sonar must not be available"),
                () -> assertTrue(written.contains("\"credentials\":{\"store\":\"os\"}"),
                        "the credential store must be kept"),
                () -> assertTrue(written.contains("\"harnesses\":{\"default\":\"" + harness + "\"}"),
                        "the harness default must be kept verbatim"),
                () -> assertTrue(written.contains("\"landing\":\"" + landing + "\""),
                        "the plan default must be kept verbatim"),
                () -> assertTrue(written.contains("\"max_build_slots\":" + maxBuildSlots + ","),
                        "the build slot limit must be kept"));
    }

    @Test
    @DisplayName("a change against an older revision is refused with the current value, and nothing is written")
    void conflict() throws Exception {
        var document = document();
        Files.writeString(file, document, UTF_8);
        var stale = defaults();
        // One behind the current revision is the edge of the stale-revision check.
        long staleRevision = revision - 1;

        var conflict = assertThrows(SettingsConflict.class, () -> store.writeProviders(stale, staleRevision),
                "a write against an older revision is refused");

        assertAll(
                () -> assertEquals(staleRevision, conflict.expectedRevision(),
                        "the conflict must name the stale revision"),
                () -> assertEquals(revision, conflict.currentRevision(),
                        "the conflict must name the current revision"),
                () -> assertEquals(ProviderDefaults.none(), conflict.currentValue().orElseThrow(),
                        "the conflict must carry the current value"),
                () -> assertEquals(document, Files.readString(file, UTF_8),
                        "a refused write must leave the document"));
    }

    @Test
    @DisplayName("the revision check refuses a stale revision without writing, and answers the checked snapshot")
    void requireRevision() throws Exception {
        var document = document();
        Files.writeString(file, document, UTF_8);
        long staleRevision = revision - 1;

        var conflict = assertThrows(SettingsConflict.class, () -> store.requireRevision(staleRevision),
                "a stale revision is refused before any work");
        var checked = store.requireRevision(revision);

        assertAll(
                () -> assertEquals(staleRevision, conflict.expectedRevision(),
                        "the conflict must name the stale revision"),
                () -> assertEquals(revision, conflict.currentRevision(),
                        "the conflict must name the current revision"),
                () -> assertEquals(revision, checked.revision(), "the checked snapshot keeps the revision"),
                () -> assertEquals(document, Files.readString(file, UTF_8),
                        "the check writes nothing"));
    }

    @Test
    @DisplayName("an absent document is created with its required members at their schema defaults")
    void create() throws Exception {
        store.writeProviders(defaults(), 0L);

        var written = Files.readString(file, UTF_8);
        var read = store.read();
        assertAll(
                () -> assertEquals(defaults(), read.providers(), "the written defaults must be read back"),
                () -> assertEquals(1L, read.revision(), "a created document is at revision 1"),
                () -> assertTrue(written.contains("\"max_build_slots\":"
                                + MachineConfigurationCodec.DEFAULT_MAX_BUILD_SLOTS),
                        "the build slot limit takes its schema default"),
                () -> assertTrue(written.contains("\"lsp_idle_timeout_seconds\":"
                                + MachineConfigurationCodec.DEFAULT_LSP_IDLE_TIMEOUT_SECONDS),
                        "the LSP idle timeout takes its schema default"));
    }

    @Test
    @DisplayName("an empty set of defaults writes no providers member")
    void emptyProviders() throws Exception {
        Files.writeString(file, """
                {"format_version":1,"revision":%d,"max_build_slots":%d,"lsp_idle_timeout_seconds":%d,
                 "providers":{"git":{"available":true,"variant":"native",
                  "verification":{"passed":true,"at":"2026-10-29T10:00:00Z",
                   "checks":[{"check":"origin","ok":true}]}}}}""".formatted(revision, maxBuildSlots,
                lspIdleTimeout),
                UTF_8);

        store.writeProviders(ProviderDefaults.none(), revision);

        var written = Files.readString(file, UTF_8);
        assertAll(
                () -> assertTrue(store.read().providers().providers().isEmpty(),
                        "no provider may be read after the write"),
                () -> assertFalse(written.contains("\"providers\""), "no providers member may be written"));
    }

    @Test
    @DisplayName("a cli variant is refused for a provider without one")
    void cliVariantOfForgejo() {
        var cliForgejo = ProviderDefault.verified(result(), ProviderVariant.CLI);
        var cli = Map.of(Provider.FORGEJO, cliForgejo);

        var refused = assertThrows(IllegalArgumentException.class, () -> new ProviderDefaults(cli),
                "a cli variant of forgejo must be refused");

        // Contract literal: the wire name of the provider the refusal names
        assertTrue(refused.getMessage().contains("forgejo"), "the refusal must name the provider");
    }

    @Test
    @DisplayName("a newer format version is refused naming the file and an unknown provider is reported and skipped")
    void refusedDocuments() throws Exception {
        // A fixture path beside the store; format version 2 is the next, unsupported version
        var version = base.resolve("other.json");
        Files.writeString(version, "{\"format_version\":2,\"revision\":%d}".formatted(revision), UTF_8);
        // Longer than every provider wire name, so it names none of them
        var unknown = CoreGenerators.lowerCaseWords(13, 20).next();
        Files.writeString(file, ("{\"format_version\":1,\"revision\":%d,\"max_build_slots\":%d,"
                + "\"lsp_idle_timeout_seconds\":%d,\"providers\":{\"%s\":{\"available\":true}}}")
                .formatted(revision, maxBuildSlots, lspIdleTimeout, unknown), UTF_8);
        var versionBytes = Files.readAllBytes(version);

        var outdated = assertThrows(StoreRefusal.class,
                () -> MachineConfigurationCodec.read(version, versionBytes),
                "a newer format version must be refused");
        var read = store.read();

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.FORMAT_NEWER, outdated.outcome(),
                        "the refusal must name a newer format"),
                () -> assertEquals(version, outdated.file(), "the refusal must name the file"),
                () -> assertEquals(1, read.findings().size(),
                        "the unknown provider is reported as a finding"),
                () -> assertTrue(read.providers().providers().isEmpty(), "the unknown provider is skipped"));
    }

    @Test
    @DisplayName("the store file must be machine-config.json below the base of its lock key")
    void foreignPath() {
        var foreign = base.resolve("state").resolve(MachineConfigurationStore.FILE_NAME);
        var storeFile = new AtomicStoreFile(foreign, LockKey.machineConfiguration(base));
        var locks = new TestLocks();

        var refused = assertThrows(IllegalArgumentException.class,
                () -> new MachineConfigurationStore(storeFile, locks),
                "a store file outside the base of its lock key is refused");

        assertTrue(refused.getMessage().contains(MachineConfigurationStore.FILE_NAME),
                "the refusal must name the expected file");
    }

    /** @return every provider the machine configures with a cli variant, at run time, so no name list can go stale */
    static Stream<Provider> providersWithACliVariant() {
        return allProviders().filter(Provider::hasCliVariant);
    }

    private static Stream<Provider> allProviders() {
        return ProviderCatalogue.shipped().records().stream().map(Provider::from);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("providersWithACliVariant")
    @DisplayName("an omitted variant is refused naming its own provider, never another one")
    void variantOmitted(Provider provider) {
        var defaults = Map.of(provider, ProviderDefault.verified(result(), null));
        var refused = assertThrows(IllegalArgumentException.class, () -> new ProviderDefaults(defaults),
                "a provider that records a cli variant must name one");

        assertAll(
                () -> assertTrue(refused.getMessage().contains("'" + provider.wireName() + "'"),
                        "the refusal names its own provider"),
                () -> assertTrue(allProviders()
                                .filter(other -> !other.equals(provider))
                                .noneMatch(other -> refused.getMessage()
                                        .contains("'" + other.wireName() + "'")),
                        "the refusal names no other provider"));
    }

    @Test
    @DisplayName("the verification result is written, read back and the other members kept")
    void verificationRoundTrip() throws Exception {
        Files.writeString(file, document(), UTF_8);
        var result = new VerificationResult(true, verifiedAt, List.of(
                new VerificationResult.Check("origin", true),
                new VerificationResult.Check("whoami", true)));
        var written = new ProviderDefaults(Map.of(Provider.GITHUB,
                ProviderDefault.verified(result, ProviderVariant.NATIVE).withCredentialKey(githubKey)));

        store.writeProviders(written, revision);

        var read = store.read().providers().of(Provider.GITHUB).orElseThrow();
        var text = Files.readString(file, UTF_8);
        assertAll(
                () -> assertEquals(result, read.verification(), "the verification result must round-trip"),
                () -> assertTrue(text.contains("\"credentials\":{\"store\":\"os\"}"),
                        "the credential store must be kept"));
    }

    @Test
    @DisplayName("an available provider without a verification result is refused")
    void unverifiedAvailableRefused() {
        var refused = assertThrows(IllegalArgumentException.class, this::unverifiedGithub,
                "an available provider without a result is refused");

        assertTrue(refused.getMessage().contains("verification"), "the refusal must name the verification");
    }

    private ProviderDefaults unverifiedGithub() {
        return new ProviderDefaults(Map.of(Provider.GITHUB,
                new ProviderDefault(true, ProviderVariant.NATIVE, null, null)));
    }

    @Test
    @DisplayName("a document that records a provider available without a verification result is refused")
    void documentWithoutVerification() throws Exception {
        Files.writeString(file, """
                {"format_version":1,"revision":%d,"max_build_slots":%d,"lsp_idle_timeout_seconds":%d,
                 "providers":{"git":{"available":true,"variant":"native"}}}""".formatted(revision, maxBuildSlots,
                lspIdleTimeout), UTF_8);

        var refused = assertThrows(StoreRefusal.class, store::read,
                "a document whose available provider has no result is refused");

        assertAll(
                () -> assertEquals(file, refused.file(), "the refusal must name the file"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, refused.outcome(),
                        "the refusal must read as unreadable"));
    }

    @Test
    @DisplayName("the store is guarded by the machine configuration lock only")
    void lockKey() {
        var wrong = new AtomicStoreFile(file, LockKey.consents(base));
        var wrongLocks = new TestLocks();

        var refused = assertThrows(IllegalArgumentException.class,
                () -> new MachineConfigurationStore(wrong, wrongLocks), "a store under another lock is refused");

        assertAll(
                () -> assertTrue(refused.getMessage().contains("machine configuration"),
                        "the refusal must name the expected lock"),
                () -> assertEquals(LockKey.machineConfiguration(base).lockFile(),
                        MachineConfigurationStore.file(base).lockKey().lockFile(),
                        "the store file uses the configuration lock"));
    }

    @Nested
    @DisplayName("The provider catalogue a read rests on")
    class ProviderLevelFile {

        private static final String PROVIDER = "gitlab-work";

        private SecretKey integrityKey;
        private List<CatalogueFinding> security;
        private TestLocks locks;
        private MachineConfigurationStore sealed;

        @BeforeEach
        void stopAWriteBehindTheFile() throws Exception {
            integrityKey = KeyGenerator.getInstance("HmacSHA256").generateKey();
            security = new ArrayList<>();
            locks = new TestLocks();
            sealed = new MachineConfigurationStore(MachineConfigurationStore.file(base), locks, integrityKey,
                    security::add);
            var level = Files.createDirectories(base.resolve("catalogues")).resolve("providers.json");
            var before = levelFile(1, "old.example.com");
            var after = levelFile(2, "gitlab.example.com");
            // what a write leaves that stopped between the file and its sidecar
            Files.write(level, after);
            Files.write(level.resolveSibling("providers.json.hmac"), sidecar(before));
            Files.write(level.resolveSibling("providers.json.hmac.tmp."
                    + TransactionId.generate(Clock.systemUTC()).value()), sidecar(after));
            Files.writeString(file, """
                    {"format_version":1,"revision":%d,"max_build_slots":%d,"lsp_idle_timeout_seconds":%d,
                     "providers":{"%s":{"available":false,"variant":"native"}}}""".formatted(revision, maxBuildSlots,
                    lspIdleTimeout, PROVIDER), UTF_8);
        }

        private byte[] levelFile(long levelRevision, String origin) {
            return """
                    {"format_version":1,"revision":%d,"records":[
                      {"provider_id":"%s","implementation":"gitlab","cli_variant":"glab","origins":["%s"],
                       "display_name":"GitLab Work"}]}""".formatted(levelRevision, PROVIDER, origin).getBytes(UTF_8);
        }

        private byte[] sidecar(byte[] document) throws Exception {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(integrityKey);
            return new EnrolmentSidecar(StoreDigest.of(document), HexFormat.of().formatHex(mac.doFinal(document)))
                    .write();
        }

        @Test
        @DisplayName("is settled first, so a stopped write is neither lost nor reported as tampered")
        void readSettlesAStoppedWrite() {
            var read = sealed.read();

            assertAll(
                    () -> assertTrue(read.providers().of(PROVIDER).isPresent(), "the provider is found"),
                    () -> assertTrue(read.findings().isEmpty(), "the read reports no finding"),
                    () -> assertTrue(security.isEmpty(), "no security record is written"),
                    () -> assertEquals(List.of(LockKey.catalogues(base)), locks.acquisitions(),
                            "the read takes the catalogue lock alone"));
        }

        @Test
        @DisplayName("is settled before a read of the ecosystems as well")
        void readOfTheEcosystemsSettlesAStoppedWrite() {
            sealed.readEcosystems();

            assertAll(
                    () -> assertTrue(security.isEmpty(), "no security record is written"),
                    () -> assertEquals(List.of(LockKey.catalogues(base)), locks.acquisitions(),
                            "the read takes the catalogue lock alone"));
        }

        static Stream<Arguments> writes() {
            return Stream.<Map.Entry<String, BiConsumer<MachineConfigurationStore, Long>>>of(
                    Map.entry("providers", (target, at) -> target.writeProviders(ProviderDefaults.none(), at)),
                    Map.entry("documents mode", (target, at) -> target.writeDocumentsMode(DocumentsMode.DEFAULT, at)),
                    Map.entry("cleanup", (target, at) -> target.writeCleanupDurations(CleanupDurations.defaults(),
                            at)),
                    Map.entry("plan defaults", (target, at) -> target.writePlanDefaults(PlanDefaults.shipped(), at)),
                    Map.entry("transcribe", (target, at) -> target.writeTranscribe(TranscribeConfiguration.off(), at)),
                    Map.entry("ecosystems", (target, at) -> target.writeEcosystems(Set.of(), at)))
                    .map(write -> Arguments.of(write.getKey(), write.getValue()));
        }

        @Test
        @DisplayName("control: the cases of the next two tests are all public writes of the store")
        void everyWriteIsACase() {
            var named = Stream.of(MachineConfigurationStore.class.getMethods()).map(Method::getName)
                    .filter(name -> name.startsWith("write")).distinct().count();

            assertEquals(named, writes().count(), "each public write of the store is a case");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("writes")
        @DisplayName("is settled by a write, which never takes the catalogue lock under its own")
        void writeTakesTheCatalogueLockFirst(String member, BiConsumer<MachineConfigurationStore, Long> write) {
            write.accept(sealed, revision);

            assertAll(
                    () -> assertEquals(List.of(LockKey.catalogues(base), LockKey.machineConfiguration(base)),
                            locks.acquisitions(), "each lock is taken once, in the lock order"),
                    () -> assertTrue(security.isEmpty(), "no security record is written"),
                    () -> assertEquals(revision + 1, sealed.read().revision(), "the document is written"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("writes")
        @DisplayName("is settled by a write under the lock manager of the runtime, which refuses a wrong order")
        void writePassesTheOrderOfTheRuntime(String member, BiConsumer<MachineConfigurationStore, Long> write) {
            AuditSink refusals = EasyMock.createMock(AuditSink.class);
            EasyMock.replay(refusals);
            var target = new MachineConfigurationStore(MachineConfigurationStore.file(base),
                    new FileLockManager(refusals), integrityKey, security::add);

            write.accept(target, revision);

            assertAll(
                    () -> assertEquals(revision + 1, target.read().revision(), "the document is written"),
                    () -> assertTrue(security.isEmpty(), "no security record is written"));
        }

        @Test
        @DisplayName("needs no lock when there is no machine configuration to read")
        void absentDocumentTakesNoLock() throws Exception {
            Files.delete(file);

            var read = sealed.read();

            assertAll(
                    () -> assertEquals(0L, read.revision(), "an absent document is at revision 0"),
                    () -> assertTrue(locks.acquisitions().isEmpty(), "no lock is taken by it"));
        }
    }

    @Nested
    @DisplayName("The machine's ecosystems")
    class Ecosystems {

        // 'java', 'docs' and 'general' are names of the closed axis, and '"java"' as a string is the defect.
        private static final String DEFECT = "\"ecosystems\":\"java\"";

        /** @return a document of every kind of member in the store's own spelling, with the given ecosystems member */
        private String full(String member, long atRevision) {
            return ("{\"format_version\":1,\"revision\":%d,\"max_build_slots\":%d,\"lsp_idle_timeout_seconds\":%d,"
                    + "\"credentials\":{\"store\":\"os\"},%s,\"harnesses\":{\"default\":\"%s\"},"
                    + "\"plan_defaults\":{\"landing\":\"%s\"}}").formatted(atRevision, maxBuildSlots, lspIdleTimeout,
                    member, harness, landing);
        }

        @Test
        @DisplayName("a write repairs a document whose ecosystems is a string and keeps every other member")
        void repairs() throws Exception {
            Files.writeString(file, full(DEFECT, revision), UTF_8);
            var before = store.readEcosystems();

            store.writeEcosystems(Set.of("docs"), before.revision());

            var after = store.readEcosystems();
            assertAll("the repaired document",
                    () -> assertTrue(before.defectValue().orElse("").contains("ecosystems"),
                            "the read names the defect of the member"),
                    () -> assertEquals(Set.of("general"), before.ecosystems(),
                            "an unreadable member offers general alone"),
                    () -> assertEquals(new MachineEcosystems(Set.of("general", "docs"), null, revision + 1), after,
                            "the written set reads back without a defect"),
                    () -> assertEquals(full("\"ecosystems\":[\"general\",\"docs\"]", revision + 1),
                            Files.readString(file, UTF_8), "every other member is unchanged"));
        }

        @Test
        @DisplayName("an outdated revision is refused with the current reading, also over an invalid member")
        void outdatedRevision() throws Exception {
            var document = full(DEFECT, revision);
            Files.writeString(file, document, UTF_8);
            var ecosystems = Set.of("docs");
            long stale = revision - 1;

            var conflict = assertThrows(SettingsConflict.class, () -> store.writeEcosystems(ecosystems, stale),
                    "a write against an older revision is refused");

            assertAll("the refused write",
                    () -> assertEquals(revision, conflict.currentRevision(), "the conflict names the current revision"),
                    () -> assertEquals(store.readEcosystems(), conflict.currentValue().orElseThrow(),
                            "the conflict carries the current reading"),
                    () -> assertEquals(document, Files.readString(file, UTF_8), "the document is left as it was"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"\"ecosystems\":[\"java\"]", DEFECT})
        @DisplayName("another invalid member refuses the read and the write, beside a valid and an invalid set")
        void otherInvalidMember(String member) throws Exception {
            var document = full(member, revision).replace("\"max_build_slots\":" + maxBuildSlots,
                    "\"max_build_slots\":\"many\"");
            Files.writeString(file, document, UTF_8);
            var ecosystems = Set.of("docs");

            var read = assertThrows(StoreRefusal.class, store::readEcosystems, "the read refuses the document");
            var write = assertThrows(StoreRefusal.class, () -> store.writeEcosystems(ecosystems, revision),
                    "the write refuses the document");

            assertAll("the refusals",
                    () -> assertTrue(read.getMessage().contains("max_build_slots"), "the read names the member"),
                    () -> assertTrue(write.getMessage().contains("max_build_slots"), "the write names the member"),
                    () -> assertEquals(document, Files.readString(file, UTF_8), "the document is left as it was"));
        }

        @Test
        @DisplayName("an invalid member still refuses the write of another setting")
        void otherWriteStaysRefused() throws Exception {
            var document = full(DEFECT, revision);
            Files.writeString(file, document, UTF_8);
            var providers = defaults();

            assertThrows(StoreRefusal.class, () -> store.writeProviders(providers, revision),
                    "only the member's own write repairs it");
            assertEquals(document, Files.readString(file, UTF_8), "the document is left as it was");
        }

        @Test
        @DisplayName("an absent document reads general alone and is created with the written set")
        void absentDocument() {
            var before = store.readEcosystems();

            store.writeEcosystems(Set.of("java"), before.revision());

            assertAll("a document that did not exist",
                    () -> assertEquals(new MachineEcosystems(Set.of("general"), null, 0L), before,
                            "an absent document is at revision 0"),
                    () -> assertEquals(new MachineEcosystems(Set.of("general", "java"), null, 1L),
                            store.readEcosystems(), "the created document holds the set"));
        }

        @Test
        @DisplayName("a set with a value that is no ecosystem id is the caller's error, before the revision is read")
        void invalidSet() {
            var invalid = Set.of("Not An Id");

            assertThrows(IllegalArgumentException.class, () -> store.writeEcosystems(invalid, revision),
                    "an invalid set is refused as an argument");
            assertFalse(Files.exists(file), "no document is created for it");
        }
    }
}
