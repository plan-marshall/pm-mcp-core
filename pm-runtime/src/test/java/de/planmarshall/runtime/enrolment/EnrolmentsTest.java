/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.enrolment;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.Serial;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LiveWork.Item;
import de.planmarshall.core.service.LiveWork.Kind;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.store.EnrolmentCodec;
import de.planmarshall.core.store.EnrolmentStore;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.GrantAct;
import de.planmarshall.core.store.GrantLog;
import de.planmarshall.core.store.GrantRecord;
import de.planmarshall.core.store.GrantRecord.Access;
import de.planmarshall.core.store.GrantRecord.RepoTarget;
import de.planmarshall.core.store.IdentityColour;
import de.planmarshall.core.store.IdentityGlyph;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LifecycleGate;
import de.planmarshall.core.store.PairRecovery;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.ArgumentSchema;
import de.planmarshall.core.store.ProjectEnrolment.Binding;
import de.planmarshall.core.store.ProjectEnrolment.Build;
import de.planmarshall.core.store.ProjectEnrolment.Interpreter;
import de.planmarshall.core.store.ProjectEnrolment.ProjectScript;
import de.planmarshall.core.store.ProjectEnrolment.SchemaType;
import de.planmarshall.core.store.ProjectEnrolment.WorkerKind;
import de.planmarshall.core.store.ProjectMark;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ProjectStoreIdentity;
import de.planmarshall.core.store.ReleaseRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreRefusal.Outcome;
import de.planmarshall.core.store.TransactionId;
import de.planmarshall.core.store.TransactionJournal;
import de.planmarshall.core.store.WaiverRecord.Channel;
import de.planmarshall.core.store.WaiverRecord.Operator;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.credentials.FileSecretStore;
import de.planmarshall.runtime.credentials.SecretStoreException;
import de.planmarshall.runtime.credentials.SecretStoreException.Reason;
import de.planmarshall.runtime.enrolment.Enrolments.IdentityMarkInUseException;
import de.planmarshall.runtime.enrolment.Enrolments.Release;
import de.planmarshall.runtime.enrolment.Enrolments.ReleaseAct;
import de.planmarshall.runtime.enrolment.Enrolments.ScopeActiveException;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.workspace.AccessGrantCheck;

/**
 * The operator writes of the enrolment store (PM-EXEC-2, PM-MIG-1, PM-IMPL-7): {@code enrol} writes a file and a
 * sidecar record the check accepts, {@code unenrol} is refused while the project has live work and otherwise removes
 * only the file and its sidecar, and a re-baseline makes a reviewed file pass again. Each write owes its audit record
 * in the project's intent file before the mutation and hands it over after it; a refused or stopped hand-over leaves
 * the record owed, and the next write or the replay hands it over with the same transaction id.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Enrolments")
class EnrolmentsTest {

    private static final String PROJECT = "pm-mcp-core";
    private static final String USER = System.getProperty("user.name");
    private static final String WORLD_WRITABLE = "rw-rw-rw-";
    private static final String AUDIT_LOG_FULL = "audit log full";
    private static final String OWNER_ONLY = "rw-------";
    private static final String STAGED_SEGMENT = ".tmp.";
    private static final Instant UNENROLLED_AT = Instant.parse("2026-12-10T09:30:00Z");

    @TempDir
    Path base;

    private final List<AuditEvent> events = new ArrayList<>();
    private final Map<String, List<Item>> liveWork = new HashMap<>();
    private final Clock clock = Clock.fixed(UNENROLLED_AT, ZoneOffset.UTC);
    private Path state;
    private AuditSink sink;
    private EnrolmentStore store;
    private EnrolmentKey key;
    private FileLockManager locks;
    private EnrolmentCheck check;
    private Enrolments enrolments;
    private String livePlan;
    private String liveEpic;
    private String liveJob;

    @BeforeEach
    void create() throws IOException {
        livePlan = CoreGenerators.lowerCaseWords(3, 20).next();
        liveEpic = CoreGenerators.lowerCaseWords(3, 20).next();
        liveJob = CoreGenerators.lowerCaseWords(3, 20).next();
        Files.createDirectories(base.resolve(EnrolmentStore.DIRECTORY_NAME));
        state = Files.createDirectories(base.resolve("state"));
        store = new EnrolmentStore(base);
        key = new EnrolmentKey(new FileSecretStore(base.resolve("credentials")), state, USER, new SecureRandom());
        sink = events::add;
        locks = new FileLockManager(sink);
        var fileCheck = new EnrolmentFileCheck(USER);
        check = new EnrolmentCheck(store, key, fileCheck, sink, cause -> {
        });
        enrolments = enrolmentsWith(key, sink);
    }

    private Enrolments enrolmentsWith(EnrolmentKey integrityKey, AuditSink auditSink) {
        return new Enrolments(store, integrityKey, new EnrolmentFileCheck(USER), locks,
                projectId -> liveWork.getOrDefault(projectId, List.of()), auditSink, clock);
    }

    private static ProjectEnrolment enrolment(boolean pilot, Instant releasedAt) {
        return enrolment(PROJECT, pilot, releasedAt);
    }

    private static ProjectEnrolment enrolment(String projectId, boolean pilot, Instant releasedAt) {
        return new ProjectEnrolment(projectId, "/home/dev/git/" + projectId, Instant.parse("2026-10-11T08:00:00Z"),
                pilot, null, releasedAt, List.of(), List.of(), Build.defaults(), Map.of(), new TreeMap<>(),
                new TreeMap<>(), new TreeMap<>(), List.of(), List.of(), null, List.of(), new TreeMap<>(), null, null);
    }

    /** The enrolment with one approved project script whose argument schema is the given one. */
    private static ProjectEnrolment withArgumentSchema(ProjectEnrolment enrolment, ArgumentSchema schema) {
        var scripts = new TreeMap<String, ProjectScript>();
        scripts.put("parse-log", new ProjectScript("scripts/parse-log.py", "0".repeat(64), Interpreter.PYTHON3,
                new Binding(WorkerKind.LOG_PARSER, "maven"), schema, 60));
        return new ProjectEnrolment(enrolment.projectId(), enrolment.projectRoot(), enrolment.enrolledAt(),
                enrolment.pilot(), enrolment.containerEngine(), enrolment.releasedAt(), enrolment.wrappers(),
                enrolment.hostTools(), enrolment.build(), enrolment.providers(), scripts,
                enrolment.languageServers(), enrolment.commandBudgets(), enrolment.writePaths(),
                enrolment.egressHosts(), enrolment.buildNetwork(), enrolment.buildCredentialFiles(),
                enrolment.buildEnvironment(), enrolment.sshAgentSocket(), enrolment.mark());
    }

    /** A string schema that matches by this pattern and admits strings up to this maximal length. */
    private static ArgumentSchema patternSchema(long maxLength) {
        return new ArgumentSchema(SchemaType.STRING, null, null, false, null, "^[a-z]+$", null, null, maxLength);
    }

    /** @return a failure of the audit sink, prepared before the call that meets it */
    private static UncheckedIOException auditFailure() {
        return new UncheckedIOException(new IOException(AUDIT_LOG_FULL));
    }

    /** @return an audit sink that fails every append with the given failure */
    private static AuditSink failingWith(UncheckedIOException failure) {
        return event -> {
            throw failure;
        };
    }

    private ProjectEnrolment verify() {
        try (var transaction = locks.openTransaction()) {
            return check.verify(transaction, PROJECT);
        }
    }

    /**
     * @param event     the name of a succeeded operator event
     * @param projectId the project
     * @return the record of the event as it is without its transaction id, which a test cannot know in advance
     */
    private static AuditEvent succeeded(String event, String projectId) {
        return new AuditEvent(event, AuditEvent.CATEGORY_OPERATOR, AuditEvent.OUTCOME_SUCCEEDED,
                Map.of(AuditEvent.DETAIL_PROJECT_ID, projectId));
    }

    private static List<AuditEvent> withoutTransactionIds(List<AuditEvent> records) {
        return records.stream().map(event -> {
            var details = new HashMap<>(event.details());
            details.remove(AuditEvent.DETAIL_TRANSACTION_ID);
            return new AuditEvent(event.event(), event.category(), event.outcome(), details);
        }).toList();
    }

    private static String transactionIdOf(AuditEvent event) {
        return (String) event.details().get(AuditEvent.DETAIL_TRANSACTION_ID);
    }

    /** @return the staged name a stopped write of the transaction leaves for the target */
    private static Path staged(Path target, TransactionId transactionId) {
        return target.resolveSibling(target.getFileName() + STAGED_SEGMENT + transactionId.value());
    }

    /**
     * Stages by hand what a stopped write of the project's pair leaves, as a write stages it (readable and writable by
     * its owner only); a {@code null} content leaves that name out.
     */
    private void stageByHand(byte[] fileContent, byte[] sidecarContent) throws IOException {
        var transactionId = TransactionId.generate(Clock.systemUTC());
        if (fileContent != null) {
            writeOwnerOnly(staged(store.file(PROJECT), transactionId), fileContent);
        }
        if (sidecarContent != null) {
            writeOwnerOnly(staged(store.sidecar(PROJECT), transactionId), sidecarContent);
        }
    }

    private static void writeOwnerOnly(Path file, byte[] content) throws IOException {
        Files.write(file, content);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString(OWNER_ONLY));
    }

    /** @return the sidecar record of the content under the integrity key, created if needed */
    private byte[] signed(byte[] content) {
        return EnrolmentHmac.sidecar(key.readOrCreate(), content).write();
    }

    private List<String> stagedNames() throws IOException {
        try (var entries = Files.list(store.directory())) {
            return entries.map(entry -> entry.getFileName().toString())
                    .filter(name -> name.contains(STAGED_SEGMENT)).toList();
        }
    }

    /** Settles the project's stopped writes as a recovery would, in its own transaction. */
    private List<PairRecovery> recoverPair() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(store.lockKey(PROJECT));
            return store.recoverPair(transaction, PROJECT);
        }
    }

    /** Every record carries a transaction id that is a valid, non-empty {@link TransactionId}. */
    private static void assertValidTransactionIds(List<AuditEvent> records) {
        assertFalse(records.isEmpty(), "the audit recorded at least one event");
        for (var event : records) {
            var id = transactionIdOf(event);
            assertEquals(id, new TransactionId(id).value(), "the transaction id round trips");
        }
    }

    @Nested
    @DisplayName("enrol")
    class Enrol {

        @Test
        @DisplayName("writes the file and a sidecar record that pass the check, creating the key")
        void writesCheckedPair() {
            var written = enrolments.enrol(enrolment(false, null), false);

            assertAll(
                    () -> assertEquals(written, verify(), "the written enrolment verifies"),
                    () -> assertArrayEquals(EnrolmentCodec.write(written), Files.readAllBytes(store.file(PROJECT)),
                            "the file holds the written enrolment"),
                    () -> assertTrue(Files.exists(key.keyFile()), "the integrity key file exists"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_WRITTEN, PROJECT)),
                            withoutTransactionIds(events), "one written event is audited"),
                    () -> assertValidTransactionIds(events),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                            INFO.ENROLMENT_WRITTEN.resolveIdentifierString()));
        }

        @Test
        @DisplayName("sets pilot from --pilot alone and clears a release")
        void pilotAndRelease() {
            var written = enrolments.enrol(enrolment(false, Instant.parse("2026-10-11T09:00:00Z")), true);

            assertAll(
                    () -> assertTrue(written.pilot(), "the enrolment is marked pilot"),
                    () -> assertNull(written.releasedAt(), "the release is cleared"),
                    () -> assertTrue(verify().pilot(), "the stored enrolment is pilot"));
        }

        @Test
        @DisplayName("enrolling again without --pilot clears pilot and keeps the pair valid")
        void reEnrol() {
            enrolments.enrol(enrolment(false, null), true);

            enrolments.enrol(enrolment(true, null), false);

            assertFalse(verify().pilot(), "the pilot flag is cleared");
        }

        @Test
        @DisplayName("enrol keeps the project's identity mark on the signed record")
        void keepsIdentityMark() {
            // A representative wire-format mark, kept literally as the contract value.
            var mark = new ProjectMark("CR", IdentityColour.OCEAN, IdentityGlyph.ANCHOR);
            var marked = enrolment(false, null).toBuilder().mark(mark).build();

            var written = enrolments.enrol(marked, false);

            assertAll(
                    () -> assertEquals(mark, written.mark(), "the written enrolment keeps the mark"),
                    () -> assertEquals(mark, verify().mark(), "the stored enrolment keeps the mark"));
        }

        @Test
        @DisplayName("admits an argument schema whose pattern's maxLength is at the global ceiling")
        void admitsPatternAtCeiling() {
            var ceiling = ArgumentSchema.PATTERN_MAX_LENGTH_CEILING;

            var written = enrolments.enrol(withArgumentSchema(enrolment(false, null), patternSchema(ceiling)), false);
            var schema = written.projectScripts().get("parse-log").argumentSchema();

            assertAll(
                    () -> assertEquals(written, verify(), "the written enrolment verifies"),
                    () -> assertEquals(ceiling, schema.maxLength().longValue(),
                            "the ceiling is accepted as maxLength"));
        }

        @Test
        @DisplayName("refuses an argument schema whose pattern's maxLength is above the ceiling, writing nothing")
        void refusesPatternAboveCeiling() {
            var above = ArgumentSchema.PATTERN_MAX_LENGTH_CEILING + 1;

            var candidate = withArgumentSchema(enrolment(false, null), patternSchema(above));

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.enrol(candidate, false),
                    "the candidate enrolment is refused");

            assertAll(
                    () -> assertEquals(Outcome.ENROLMENT_INVALID, refusal.outcome(),
                            "the refusal outcome is enrolment invalid"),
                    () -> assertTrue(refusal.getMessage().contains("maxLength " + above),
                            "the refusal names the maxLength over the ceiling"),
                    () -> assertFalse(Files.exists(store.file(PROJECT)), "no enrolment file is written"),
                    () -> assertFalse(Files.exists(store.sidecar(PROJECT)), "the sidecar file is not left behind"));
        }

        @Test
        @DisplayName("refuses a nested property above the ceiling and reports its name literally")
        void refusesNestedPropertyAboveCeiling() {
            var above = ArgumentSchema.PATTERN_MAX_LENGTH_CEILING + 1;
            var properties = new TreeMap<String, ArgumentSchema>();
            properties.put("100%s", patternSchema(above));
            var root = new ArgumentSchema(SchemaType.OBJECT, properties, null, false, null, null, null, null, null);

            var candidate = withArgumentSchema(enrolment(false, null), root);

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.enrol(candidate, false),
                    "the candidate enrolment is refused");

            assertAll(
                    () -> assertEquals(Outcome.ENROLMENT_INVALID, refusal.outcome(),
                            "the refusal outcome is enrolment invalid"),
                    () -> assertTrue(refusal.getMessage().contains("100%s"),
                            "the refusal names the property literally"),
                    () -> assertTrue(refusal.getMessage().contains("maxLength " + above),
                            "the refusal names the maxLength over the ceiling"),
                    () -> assertFalse(Files.exists(store.file(PROJECT)), "no enrolment file is written"));
        }

        @Test
        @DisplayName("refuses an untyped schema above the ceiling and admits a non-string one")
        void untypedAndNonStringSchemas() {
            var above = ArgumentSchema.PATTERN_MAX_LENGTH_CEILING + 1;
            var untyped = new ArgumentSchema(null, null, null, false, null, "^[a-z]+$", null, null, above);
            var objectSchema = new ArgumentSchema(SchemaType.OBJECT, new TreeMap<>(), null, false, null, "^[a-z]+$",
                    null, null, above);

            var candidate = withArgumentSchema(enrolment(false, null), untyped);

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.enrol(candidate, false),
                    "the candidate enrolment is refused");
            var written = enrolments.enrol(withArgumentSchema(enrolment(false, null), objectSchema), false);

            assertAll(
                    () -> assertEquals(Outcome.ENROLMENT_INVALID, refusal.outcome(),
                            "the refusal outcome is enrolment invalid"),
                    () -> assertTrue(refusal.getMessage().contains("maxLength " + above),
                            "the refusal names the maxLength over the ceiling"),
                    () -> assertEquals(above,
                            written.projectScripts().get("parse-log").argumentSchema().maxLength().longValue(),
                            "a non string schema admits above the ceiling"));
        }
    }

    @Nested
    @DisplayName("enrol never creates an integrity key while enrolment files exist")
    class KeySourceSwitch {

        private static final String OTHER = "other-project";
        private static final String THIRD = "third-project";

        private InMemoryKeyring keyring;
        private EnrolmentKey keyringKey;
        private Enrolments keyringEnrolments;

        @BeforeEach
        void keyring() {
            keyring = new InMemoryKeyring();
            keyringKey = new EnrolmentKey(keyring, state, USER, new SecureRandom());
            keyringEnrolments = enrolmentsWith(keyringKey, sink);
        }

        private ProjectEnrolment verifyWith(EnrolmentKey integrityKey, String projectId) {
            try (var transaction = locks.openTransaction()) {
                return new EnrolmentCheck(store, integrityKey, new EnrolmentFileCheck(USER), sink, cause -> {
                }).verify(transaction, projectId);
            }
        }

        private void assertRefusedForKeySwitch(StoreRefusal refusal, String firstProject) {
            assertAll(
                    () -> assertEquals(Outcome.ENROLMENT_TAMPERED, refusal.outcome(),
                            "the refusal outcome is enrolment tampered"),
                    () -> assertEquals(store.file(firstProject), refusal.file(),
                            "the refusal names the enrolment file"),
                    () -> assertTrue(refusal.getMessage().contains(EnrolmentCheck.KEY_ABSENT),
                            "the refusal names the absent key"),
                    () -> assertTrue(refusal.getMessage().contains("pm-operator accept-edit enrolment " + firstProject),
                            "the refusal names the accept-edit command"),
                    () -> assertEquals(List.of(AuditEvent.enrolmentTampered(firstProject, EnrolmentCheck.KEY_ABSENT)),
                            events, "one tampered event is audited"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.ENROLMENT_TAMPERED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("on a fresh base without key and enrolment file, the first enrol creates the key in the keyring")
        void freshBaseCreatesKey() {
            var written = keyringEnrolments.enrol(enrolment(false, null), false);

            assertAll(
                    () -> assertEquals(written, verifyWith(keyringKey, PROJECT),
                            "the keyring key verifies the project"),
                    () -> assertTrue(keyring.entries.containsKey(EnrolmentKey.ACCOUNT), "the key is in the keyring"),
                    () -> assertFalse(Files.exists(keyringKey.keyFile()), "no key file is created"));
        }

        @Test
        @DisplayName("from the key file to the keyring: refused, no key created, nothing written")
        void fileToKeyring() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var file = Files.readAllBytes(store.file(PROJECT));
            var sidecar = Files.readAllBytes(store.sidecar(PROJECT));
            events.clear();
            var other = enrolment(OTHER, false, null);

            var refusal = assertThrows(StoreRefusal.class, () -> keyringEnrolments.enrol(other, false),
                    "the key source switch is refused");

            assertRefusedForKeySwitch(refusal, PROJECT);
            assertAll(
                    () -> assertTrue(keyring.entries.isEmpty(), "the keyring stays empty"),
                    () -> assertFalse(Files.exists(store.file(OTHER)), "no file for the other project"),
                    () -> assertFalse(Files.exists(store.sidecar(OTHER)), "no sidecar for the other project"),
                    () -> assertArrayEquals(file, Files.readAllBytes(store.file(PROJECT)),
                            "the project file is unchanged"),
                    () -> assertArrayEquals(sidecar, Files.readAllBytes(store.sidecar(PROJECT)),
                            "the sidecar is unchanged"));
        }

        @Test
        @DisplayName("from the keyring to the key file: refused, no key file created, nothing written")
        void keyringToFile() {
            keyringEnrolments.enrol(enrolment(false, null), false);
            events.clear();
            var other = enrolment(OTHER, false, null);

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.enrol(other, false),
                    "the keyring to file switch is refused");

            assertRefusedForKeySwitch(refusal, PROJECT);
            assertAll(
                    () -> assertFalse(Files.exists(key.keyFile()), "no key file is created"),
                    () -> assertFalse(Files.exists(store.file(OTHER)), "no file for the other project"),
                    () -> assertFalse(Files.exists(store.sidecar(OTHER)), "no sidecar for the other project"));
        }

        @Test
        @DisplayName("a failing audit sink does not lift the refusal, and the refusal carries the failure")
        void failingSink() {
            enrolments.enrol(enrolment(false, null), false);
            var failure = auditFailure();
            var failing = enrolmentsWith(keyringKey, event -> {
                throw failure;
            });
            var other = enrolment(OTHER, false, null);

            var refusal = assertThrows(StoreRefusal.class, () -> failing.enrol(other, false),
                    "a failing sink does not lift the refusal");

            assertAll(
                    () -> assertEquals(Outcome.ENROLMENT_TAMPERED, refusal.outcome(),
                            "the refusal outcome is enrolment tampered"),
                    () -> assertEquals(List.of(failure), List.of(refusal.getSuppressed()),
                            "the sink failure is carried by the refusal"),
                    () -> assertTrue(keyring.entries.isEmpty(), "the keyring stays empty"),
                    () -> assertFalse(Files.exists(store.file(OTHER)), "no file for the other project"));
        }

        @Test
        @DisplayName("re-enrolling the only enrolled project after its key vanished is refused the same way")
        void reEnrolAfterKeyVanished() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var file = Files.readAllBytes(store.file(PROJECT));
            Files.delete(key.keyFile());
            events.clear();
            var again = enrolment(false, null);

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.enrol(again, true),
                    "a vanished key refuses the re-enrol");

            assertRefusedForKeySwitch(refusal, PROJECT);
            assertAll(
                    () -> assertFalse(Files.exists(key.keyFile()), "no key file is created"),
                    () -> assertArrayEquals(file, Files.readAllBytes(store.file(PROJECT)),
                            "the project file is unchanged"));
        }

        @Test
        @DisplayName("the re-baseline creates the new key; the other enrolments then fail by HMAC, one by one")
        void rebaselineIsTheWayOut() {
            enrolments.enrol(enrolment(false, null), false);
            enrolments.enrol(enrolment(THIRD, false, null), false);
            var refused = enrolment(OTHER, false, null);
            assertThrows(StoreRefusal.class, () -> keyringEnrolments.enrol(refused, false),
                    "the other project is refused first");
            events.clear();

            keyringEnrolments.rebaseline(PROJECT);
            var other = keyringEnrolments.enrol(refused, false);
            events.clear();

            var third = assertThrows(StoreRefusal.class, () -> verifyWith(keyringKey, THIRD),
                    "the third project fails by HMAC");
            assertAll(
                    () -> assertTrue(keyring.entries.containsKey(EnrolmentKey.ACCOUNT), "the key is in the keyring"),
                    () -> assertEquals(PROJECT, verifyWith(keyringKey, PROJECT).projectId(),
                            "the rebaselined project verifies"),
                    () -> assertEquals(other, verifyWith(keyringKey, OTHER),
                            "the other project verifies with the new key"),
                    () -> assertEquals(Outcome.ENROLMENT_TAMPERED, third.outcome(),
                            "the third project is tampered"),
                    () -> assertTrue(third.getMessage().contains(EnrolmentCheck.HMAC_MISMATCH),
                            "the third refusal names the HMAC mismatch"),
                    () -> assertTrue(third.getMessage().contains("pm-operator accept-edit enrolment " + THIRD),
                            "the third refusal names the accept-edit command"));
        }

        @Test
        @DisplayName("a key file with a mode broader than 0600 still fails the enrol as insecure and writes nothing")
        void insecureKey() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            Files.setPosixFilePermissions(key.keyFile(), PosixFilePermissions.fromString("rw-r--r--"));
            var other = enrolment(OTHER, false, null);

            var thrown = assertThrows(SecretStoreException.class, () -> enrolments.enrol(other, false),
                    "an unusable key throws on enrol");

            assertAll(
                    () -> assertEquals(Reason.INSECURE, thrown.reason(), "the insecure key reason is insecure"),
                    () -> assertFalse(Files.exists(store.file(OTHER)), "no file for the other project"),
                    () -> assertFalse(Files.exists(store.sidecar(OTHER)), "no sidecar for the other project"));
        }

        @Test
        @DisplayName("a malformed key file still fails the enrol as invalid and writes nothing")
        void malformedKey() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            Files.writeString(key.keyFile(), "not base64!");
            var other = enrolment(OTHER, false, null);

            var thrown = assertThrows(SecretStoreException.class, () -> enrolments.enrol(other, false),
                    "an unusable key throws on enrol");

            assertAll(
                    () -> assertEquals(Reason.INVALID, thrown.reason(), "the malformed key reason is invalid"),
                    () -> assertFalse(Files.exists(store.file(OTHER)), "no file for the other project"),
                    () -> assertFalse(Files.exists(store.sidecar(OTHER)), "no sidecar for the other project"));
        }
    }

    @Nested
    @DisplayName("unenrol")
    class Unenrol {

        // the target of the grants, by the grammar of a repository target
        private static final String REPOSITORY = "acme/sibling";
        private static final String FORGE = "forge.example";
        private static final String REASON = "the project moves to another tool";

        private ProjectStore createProjectStore() {
            var projectStore = new ProjectStore(base, PROJECT);
            try (var transaction = locks.openTransaction()) {
                projectStore.create(transaction, ProjectStoreIdentity.builder()
                        .projectId(PROJECT).projectRoot("/home/dev/git/" + PROJECT).displayName("pm mcp core")
                        .createdAt(Instant.parse("2026-10-11T08:00:00Z")).build());
            }
            return projectStore;
        }

        @Test
        @DisplayName("is refused with scope_active while the project has a live plan, epic and job, naming each")
        void refusedForLiveWork() {
            enrolments.enrol(enrolment(false, null), false);
            events.clear();
            var items = List.of(new Item(Kind.PLAN, livePlan), new Item(Kind.EPIC, liveEpic),
                    new Item(Kind.JOB, liveJob));
            liveWork.put(PROJECT, items);

            var refusal = assertThrows(ScopeActiveException.class, () -> enrolments.unenrol(PROJECT),
                    "live work refuses the unenrol");

            assertAll(
                    () -> assertEquals(PROJECT, refusal.projectId(), "the refusal names the project"),
                    () -> assertEquals(items, refusal.items(), "the refusal lists the live items"),
                    () -> assertTrue(refusal.getMessage().contains(ScopeActiveException.CODE),
                            "the message carries the scope code"),
                    () -> assertTrue(refusal.getMessage().contains(
                                    "plan " + livePlan + ", epic " + liveEpic + ", job " + liveJob),
                            "the message names each live item in order"),
                    () -> assertTrue(Files.exists(store.file(PROJECT)), "the enrolment file is kept"),
                    () -> assertTrue(Files.exists(store.sidecar(PROJECT)), "the sidecar file is kept"),
                    () -> assertEquals(List.of(AuditEvent.unenrolRefused(PROJECT)), events,
                            "one refused event is audited"),
                    () -> assertEquals(0, refusal.getSuppressed().length, "the refusal has no suppressed failure"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.UNENROL_REFUSED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("stays refused with scope_active when the audit sink fails, and carries the failure")
        void refusalSurvivesAFailingAuditSink() {
            enrolments.enrol(enrolment(false, null), false);
            var items = List.of(new Item(Kind.PLAN, livePlan));
            liveWork.put(PROJECT, items);
            var failure = auditFailure();
            var failing = enrolmentsWith(key, failingWith(failure));

            var refusal = assertThrows(ScopeActiveException.class, () -> failing.unenrol(PROJECT),
                    "the failing sink keeps the refusal");

            assertAll(
                    () -> assertEquals(PROJECT, refusal.projectId(), "the refusal names the project"),
                    () -> assertEquals(items, refusal.items(), "the refusal lists the live items"),
                    () -> assertTrue(refusal.getMessage().contains(ScopeActiveException.CODE),
                            "the message carries the scope code"),
                    () -> assertEquals(List.of(failure), List.of(refusal.getSuppressed()),
                            "the sink failure is carried by the refusal"),
                    () -> assertTrue(Files.exists(store.file(PROJECT)), "the enrolment file is kept"),
                    () -> assertTrue(Files.exists(store.sidecar(PROJECT)), "the sidecar file is kept"),
                    () -> assertTrue(store.auditOwingProjectIds().isEmpty(), "no project owes an audit record"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.UNENROL_REFUSED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("without live work removes file and sidecar and records the store's unenrolment")
        void removesOnlyThePair() {
            enrolments.enrol(enrolment(false, null), false);
            events.clear();
            var projectStore = createProjectStore();

            var removed = enrolments.unenrol(PROJECT);

            assertAll(
                    () -> assertTrue(removed, "the unenrol reports a removal"),
                    () -> assertFalse(Files.exists(store.file(PROJECT)), "the enrolment file is removed"),
                    () -> assertFalse(Files.exists(store.sidecar(PROJECT)), "the sidecar file is not left behind"),
                    () -> assertEquals(UNENROLLED_AT, ((ProjectStore.Present) projectStore.readIdentity()).identity()
                            .unenrolledAt(), "the store records the unenrolment instant"),
                    () -> assertTrue(Files.exists(projectStore.identityFile()), "the identity record is kept"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_REMOVED, PROJECT)),
                            withoutTransactionIds(events), "one removed event is audited"),
                    () -> assertValidTransactionIds(events),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                            INFO.ENROLMENT_REMOVED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("a repeated unenrolment keeps the first instant, so the cleanup window does not move")
        void repeatedUnenrolmentKeepsTheFirst() {
            enrolments.enrol(enrolment(false, null), false);
            var projectStore = createProjectStore();
            enrolments.unenrol(PROJECT);
            var second = new Enrolments(store, key, new EnrolmentFileCheck(USER), locks,
                    projectId -> List.of(), sink, Clock.offset(clock, Duration.ofDays(3)));

            second.unenrol(PROJECT);

            assertEquals(UNENROLLED_AT, ((ProjectStore.Present) projectStore.readIdentity()).identity().unenrolledAt(),
                    "the first unenrolment instant is kept");
        }

        @Test
        @DisplayName("enrolling again removes the unenrolment instant of the store")
        void enrolClearsTheUnenrolment() {
            var projectStore = createProjectStore();
            enrolments.unenrol(PROJECT);
            assertNotNull(((ProjectStore.Present) projectStore.readIdentity()).identity().unenrolledAt(),
                    "the store is marked as unenrolled first");
            enrolments.enrol(enrolment(false, null), false);

            assertNull(((ProjectStore.Present) projectStore.readIdentity()).identity().unenrolledAt(),
                    "the re-enrolment clears the unenrolment");
        }

        @Test
        @DisplayName("ends the project's grants: after a new enrolment only a grant given under it admits a start")
        void endsTheProjectsGrants() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            createProjectStore();
            Files.createDirectories(JournalScope.workspace(base, PROJECT).journalFile().getParent());
            grantToProject();
            var underTheFirst = isGranted();

            enrolments.enrol(enrolment(false, null), false);
            var afterAnotherWrite = isGranted();
            enrolments.unenrol(PROJECT);
            var unenrolled = isGranted();
            enrolments.enrol(enrolment(false, null), false);
            var underTheSecond = isGranted();
            grantToProject();
            var grantedAgain = isGranted();

            assertAll(
                    () -> assertTrue(underTheFirst, "control: the grant admits a start"),
                    () -> assertTrue(afterAnotherWrite, "control: an enrolment never ended keeps its grants"),
                    () -> assertFalse(unenrolled, "an unenrolled project has no grant in force"),
                    () -> assertFalse(underTheSecond, "the grant of the ended enrolment admits nothing"),
                    () -> assertTrue(grantedAgain, "the grant under the new enrolment admits a start"));
        }

        @Test
        @DisplayName("ends a grant whose write stopped behind its journal, also when the clock is set back afterwards")
        void endsAGrantThatIsOnlyJournaled() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            createProjectStore();
            var workspace = JournalScope.workspace(base, PROJECT);
            var grant = grantStoppedBehindItsJournal(workspace);

            enrolments.unenrol(PROJECT);
            enrolments.enrol(enrolment(false, null), false);
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                JournalRecovery.recover(transaction, workspace, sink);
            }

            assertAll("the grant of the ended enrolment",
                    () -> assertEquals(List.of(grant), GrantLog.ofWorkspace(workspace).read().records(),
                            "control: the line is in the store"),
                    () -> assertFalse(isGranted(), "it admits nothing under the new enrolment"));
        }

        /** A grant for the project, an hour ahead of the clock, whose write stopped before it was applied. */
        private GrantRecord grantStoppedBehindItsJournal(JournalScope workspace) throws IOException {
            Files.createDirectories(workspace.journalFile().getParent());
            var later = Clock.offset(clock, Duration.ofHours(1));
            var grant = CoreGenerators.grantRecords().next().toBuilder().at(later.instant())
                    .target(new RepoTarget(REPOSITORY, FORGE)).access(Access.READ).build();
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                var write = ScopeTransaction.open(transaction, workspace, sink, later, (step, _) -> {
                    if (step == ScopeTransaction.Step.JOURNAL) {
                        throw new IllegalStateException("the process stops behind the journal");
                    }
                });
                GrantLog.ofWorkspace(workspace).append(write, grant);
                assertThrows(IllegalStateException.class, write::commit, "the write stops behind its journal");
            }
            return grant;
        }

        @Test
        @DisplayName("is enrolled again beside a workspace journal that lost its staged file, which is logged")
        void enrolsBesideAJournalThatCannotBeApplied() throws Exception {
            var projectStore = createProjectStore();
            var workspace = JournalScope.workspace(base, PROJECT);
            grantStoppedBehindItsJournal(workspace);
            var journal = Files.readAllBytes(workspace.journalFile());
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                for (var target : TransactionJournal.read(workspace.journalFile(), journal).targets()) {
                    Files.delete(workspace.resolve(target.stagedPath()));
                }
            }

            enrolments.enrol(enrolment(false, null), false);

            assertAll("the enrolment beside the journal",
                    () -> assertEquals(Optional.empty(), projectStore.enrolmentInForce(),
                            "no instant is recorded, so no grant counts"),
                    () -> assertArrayEquals(journal, Files.readAllBytes(workspace.journalFile()),
                            "the journal is left in place"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.ENROL_JOURNAL_NOT_RECOVERED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("keeps a journaled grant out also when its journal is rolled forward only after the enrolment")
        void endsAGrantWhoseJournalIsRecoveredLater() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            createProjectStore();
            var workspace = JournalScope.workspace(base, PROJECT);
            var grant = grantStoppedBehindItsJournal(workspace);
            enrolments.unenrol(PROJECT);
            var journal = Files.readAllBytes(workspace.journalFile());
            Files.writeString(workspace.journalFile(), "{");
            enrolments.enrol(enrolment(false, null), false);
            Files.write(workspace.journalFile(), journal);

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                JournalRecovery.recover(transaction, workspace, sink);
            }
            var recoveredLater = isGranted();
            enrolments.enrol(enrolment(false, null), false);
            var enrolledAgain = isGranted();
            grantToProject();

            assertAll("the grant of the ended enrolment",
                    () -> assertEquals(grant, GrantLog.ofWorkspace(workspace).read().records().getFirst(),
                            "control: the line is in the store"),
                    () -> assertFalse(recoveredLater, "it admits nothing once its journal is applied"),
                    () -> assertFalse(enrolledAgain, "it admits nothing after the next enrolment"),
                    () -> assertTrue(isGranted(), "a grant under the next enrolment admits a start"));
        }

        @Test
        @DisplayName("goes on beside a workspace journal that cannot be read: the enrolment and its grants stay in force")
        void goesOnBesideAnUnreadableJournal() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var projectStore = createProjectStore();
            var inForce = projectStore.enrolmentInForce();
            var journal = JournalScope.workspace(base, PROJECT).journalFile();
            Files.createDirectories(journal.getParent());
            Files.writeString(journal, "{");

            enrolments.enrol(enrolment(false, null), false);

            assertAll("the enrolment written again",
                    () -> assertTrue(inForce.isPresent(), "control: an enrolment is in force"),
                    () -> assertEquals(inForce, projectStore.enrolmentInForce(), "the enrolment goes on"));
        }

        @Test
        @DisplayName("is enrolled again beside a workspace journal that cannot be read, which is logged")
        void enrolsBesideAnUnreadableJournal() throws Exception {
            var projectStore = createProjectStore();
            var journal = JournalScope.workspace(base, PROJECT).journalFile();
            Files.createDirectories(journal.getParent());
            Files.writeString(journal, "{");

            enrolments.enrol(enrolment(false, null), false);

            assertAll("the enrolment beside the journal",
                    () -> assertTrue(Files.exists(store.file(PROJECT)), "the project is enrolled"),
                    () -> assertEquals(Optional.empty(), projectStore.enrolmentInForce(),
                            "no instant is recorded, so no grant counts"),
                    () -> assertEquals("{", Files.readString(journal), "the journal is left in place"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.ENROL_JOURNAL_NOT_RECOVERED.resolveIdentifierString()));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("keeps the enrolment when the store can be read and its unenrolment cannot be recorded")
        void keepsTheEnrolmentWithoutARecord() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var projectStore = createProjectStore();
            var writable = Files.getPosixFilePermissions(projectStore.root());
            Files.setPosixFilePermissions(projectStore.root(), PosixFilePermissions.fromString("r-x------"));
            try {
                assumeFalse(Files.isWritable(projectStore.root()), "the user writes into a read-only directory");

                assertThrows(UncheckedIOException.class, () -> enrolments.unenrol(PROJECT),
                        "the unenrolment reports that it failed");
            } finally {
                Files.setPosixFilePermissions(projectStore.root(), writable);
            }

            assertAll("the project after the failed unenrolment",
                    () -> assertTrue(Files.exists(store.file(PROJECT)), "the project stays enrolled"),
                    () -> assertTrue(enrolments.unenrol(PROJECT), "the repeated unenrolment removes it"),
                    () -> assertEquals(Optional.empty(), projectStore.enrolmentInForce(), "no enrolment is in force"));
        }

        /** The operator's grant of one repository for the project, the same act every time. */
        private void grantToProject() {
            var workspace = JournalScope.workspace(base, PROJECT);
            var request = GrantAct.Request.builder().target(new RepoTarget(REPOSITORY, FORGE)).access(Access.READ)
                    .reason("read the issues of the sibling").operator(new Operator(Channel.CLI, null, "dev")).build();
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                assertInstanceOf(GrantAct.Granted.class, new GrantAct(base, PROJECT, store, clock)
                        .grantToProject(transaction, sink, request), "the operator's grant should be accepted");
            }
        }

        @Test
        @DisplayName("a release ends the project's grants before it is written; the control goes on without one")
        void releaseEndsTheProjectsGrants() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var projectStore = createProjectStore();
            Files.createDirectories(JournalScope.workspace(base, PROJECT).journalFile().getParent());
            grantToProject();
            var beforeTheRelease = isGranted();
            enrolments.releasedAt(check, PROJECT);
            var control = isGranted();

            var release = enrolments.release(check, PROJECT, new ReleaseAct(REASON, ScopeEnd.Channel.CLI, null));
            var released = isGranted();
            var inForce = projectStore.enrolmentInForce();
            enrolments.enrol(enrolment(false, null), false);
            var enrolledAgain = isGranted();

            assertAll(
                    () -> assertTrue(beforeTheRelease, "control: the grant admits a read"),
                    () -> assertTrue(control, "control: a project not released keeps its grant"),
                    () -> assertEquals(new Release(UNENROLLED_AT, true), release, "the release is recorded now"),
                    () -> assertEquals(Optional.of(UNENROLLED_AT), inForce,
                            "the store starts anew with the release instant"),
                    () -> assertFalse(released, "the grant admits nothing after the release"),
                    () -> assertFalse(enrolledAgain, "nor after the project is enrolled again"));
        }

        @Test
        @DisplayName("a release ends a grant whose write stopped behind its journal")
        void releaseEndsAJournaledGrant() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            createProjectStore();
            var workspace = JournalScope.workspace(base, PROJECT);
            var grant = grantStoppedBehindItsJournal(workspace);

            enrolments.release(check, PROJECT, new ReleaseAct(REASON, ScopeEnd.Channel.CLI, null));

            assertAll("the grant of the released enrolment",
                    () -> assertEquals(List.of(grant), GrantLog.ofWorkspace(workspace).read().records(),
                            "the journal is rolled forward first"),
                    () -> assertFalse(isGranted(), "the grant admits nothing"));
        }

        @Test
        @DisplayName("a release beside a journal that cannot be read leaves no instant, so no grant counts")
        void releasesBesideAnUnreadableJournal() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var projectStore = createProjectStore();
            var journal = JournalScope.workspace(base, PROJECT).journalFile();
            Files.createDirectories(journal.getParent());
            Files.writeString(journal, "{");

            enrolments.release(check, PROJECT, new ReleaseAct(REASON, ScopeEnd.Channel.CLI, null));

            assertAll("the release beside the journal",
                    () -> assertEquals(UNENROLLED_AT, verify().releasedAt(), "the project is released"),
                    () -> assertEquals(Optional.empty(), projectStore.enrolmentInForce(),
                            "no instant is recorded, so no grant counts"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.ENROL_JOURNAL_NOT_RECOVERED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("a release writes the instant, its audit record and the record of the open release")
        void releaseIsRecorded() {
            enrolments.enrol(enrolment(false, null), false);
            var projectStore = createProjectStore();
            events.clear();
            var act = new ReleaseAct(REASON, ScopeEnd.Channel.WEB, "dev-0123456789ab");

            var first = enrolments.release(check, PROJECT, act);
            var second = enrolments.release(check, PROJECT,
                    new ReleaseAct("another reason", ScopeEnd.Channel.CLI, null));

            assertAll("the recorded release",
                    () -> assertEquals(new Release(UNENROLLED_AT, true), first, "the first call records it"),
                    () -> assertEquals(new Release(UNENROLLED_AT, false), second, "the second changes nothing"),
                    () -> assertEquals(enrolment(false, UNENROLLED_AT), verify(),
                            "the instant is all that changed in the enrolment"),
                    () -> assertEquals(Optional.of(UNENROLLED_AT), enrolments.releasedAt(check, PROJECT),
                            "the release is read back"),
                    () -> assertEquals(Optional.of(act.at(UNENROLLED_AT)), projectStore.openRelease(),
                            "the open release keeps the first act"),
                    () -> assertEquals(1, events.size(), "one audit record is appended"),
                    () -> assertEquals(AuditEvent.projectReleased(PROJECT, REASON, "web", "dev-0123456789ab",
                            transactionIdOf(events.getFirst())), events.getFirst(), "it has the operator's act"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                            INFO.PROJECT_RELEASED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("the record of the open release takes along what an earlier release still owes")
        void releaseTakesTheOwedEndsAlong() {
            enrolments.enrol(enrolment(false, null), false);
            var projectStore = createProjectStore();
            var act = new ReleaseAct(REASON, ScopeEnd.Channel.CLI, null);
            var owed = List.of(new ReleaseRecord.Ending(ReleaseRecord.Kind.PLAN, RuntimeGenerators.planIds().next()));

            enrolments.release(check, PROJECT, act, owed);

            assertEquals(Optional.of(act.at(UNENROLLED_AT).toBuilder().ending(owed).build()),
                    projectStore.openRelease(), "the record names the owed end");
        }

        @Test
        @DisplayName("a release stopped behind the staging of its enrolment is found, and not recorded a second time")
        void releaseStoppedBehindItsStaging() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            createProjectStore();
            var released = EnrolmentCodec.write(enrolment(false, UNENROLLED_AT.minusSeconds(60)));
            stageByHand(released, signed(released));
            var before = verify().releasedAt();

            var found = enrolments.releasedAt(check, PROJECT);
            var again = enrolments.release(check, PROJECT, new ReleaseAct(REASON, ScopeEnd.Channel.CLI, null));

            assertAll("the stopped release",
                    () -> assertNull(before, "control: the file on disk tells of no release"),
                    () -> assertEquals(Optional.of(UNENROLLED_AT.minusSeconds(60)), found, "the staged one is found"),
                    () -> assertEquals(new Release(UNENROLLED_AT.minusSeconds(60), false), again,
                            "the first instant is kept"),
                    () -> assertEquals(List.of(), stagedNames(), "nothing stays staged"));
        }

        @Test
        @DisplayName("a released project that is enrolled again is offered the lifecycle again")
        void enrolledAgainAfterARelease() {
            enrolments.enrol(enrolment(true, null), true);
            enrolments.release(check, PROJECT, new ReleaseAct(REASON, ScopeEnd.Channel.CLI, null));
            var closed = LifecycleGate.RELEASE.decide(verify());

            enrolments.enrol(enrolment(true, UNENROLLED_AT), true);

            assertAll("the project enrolled again",
                    () -> assertEquals(LifecycleGate.Decision.LIFECYCLE_CLOSED, closed, "control: it was closed"),
                    () -> assertEquals(Optional.empty(), enrolments.releasedAt(check, PROJECT),
                            "no release of the project is left"),
                    () -> assertEquals(LifecycleGate.Decision.ADMITTED, LifecycleGate.RELEASE.decide(verify()),
                            "a start is admitted again"));
        }

        @Test
        @DisplayName("a release never signs an enrolment edited outside the runtime")
        void releaseRefusesAnEditedEnrolment() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var projectStore = createProjectStore();
            var edited = Files.readString(store.file(PROJECT)).replace("/home/dev/git/", "/home/other/git/");
            Files.writeString(store.file(PROJECT), edited);
            var act = new ReleaseAct(REASON, ScopeEnd.Channel.CLI, null);

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.release(check, PROJECT, act),
                    "the edited enrolment is refused");

            assertAll("the refused release",
                    () -> assertEquals(Outcome.ENROLMENT_TAMPERED, refusal.outcome(), "the refusal says tampered"),
                    () -> assertEquals(edited, Files.readString(store.file(PROJECT)), "the file stays as it is"),
                    () -> assertEquals(Optional.empty(), projectStore.openRelease(), "no release is left open"));
        }

        @Test
        @DisplayName("a release without a reason, or of a project that is not enrolled, is none")
        void releaseNeedsAReasonAndAProject() {
            var act = new ReleaseAct(REASON, ScopeEnd.Channel.CLI, null);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ReleaseAct(" ", ScopeEnd.Channel.CLI, null), "a blank reason is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ReleaseAct(REASON, ScopeEnd.Channel.CLI, "dev-0123456789ab"),
                            "a device on the terminal client is refused"),
                    () -> assertThrows(StoreRefusal.class, () -> enrolments.release(check, PROJECT, act),
                            "an absent enrolment is refused"));
        }

        private boolean isGranted() {
            return new AccessGrantCheck(base, PROJECT, FORGE).check(AccessGrantCheck.Question.builder()
                    .target(new RepoTarget(REPOSITORY, FORGE)).access(Access.READ)
                    .entryId(new EntryId("ent-0123456789abcdef")).build()) instanceof AccessGrantCheck.Granted;
        }

        @ParameterizedTest(name = "a directory in the place of the record: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("removes the enrolment and warns when the store's identity is unreadable")
        void removesDespiteAnUnreadableStoreIdentity(boolean directory) throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var root = Files.createDirectories(base.resolve("projects").resolve(PROJECT));
            var identity = root.resolve(ProjectStore.IDENTITY_FILE);
            if (directory) {
                Files.createDirectory(identity);
            } else {
                Files.writeString(identity, "{\"project_root\":\"/r\"}");
            }

            var removed = enrolments.unenrol(PROJECT);

            assertAll(
                    () -> assertTrue(removed, "the unenrol reports a removal"),
                    () -> assertFalse(Files.exists(store.file(PROJECT)), "the enrolment file is removed"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.UNENROL_STORE_NOT_MARKED.resolveIdentifierString()));
        }

        @Test
        @DisplayName("of a project that is not enrolled removes nothing and records nothing")
        void notEnrolled() {
            assertAll(
                    () -> assertFalse(enrolments.unenrol(PROJECT), "an unenrolled project removes nothing"),
                    () -> assertTrue(events.isEmpty(), "no audit event is appended"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(StagedOnly.class)
        @DisplayName("cancels a stopped first enrolment that left only staged files: audited, and it cannot come back")
        void cancelsAStagedOnlyEnrolment(StagedOnly staging) throws Exception {
            var content = EnrolmentCodec.write(enrolment(false, null));
            stageByHand(staging.file ? content : null, staging.sidecar ? signed(content) : null);

            var removed = enrolments.unenrol(PROJECT);
            var namesAfterUnenrol = stagedNames();
            var recovered = recoverPair();

            assertAll(
                    () -> assertTrue(removed, "the unenrol reports a removal"),
                    () -> assertEquals(List.of(), namesAfterUnenrol, "no staged file is left after the unenrol"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_REMOVED, PROJECT)),
                            withoutTransactionIds(events), "one removed event is audited"),
                    () -> assertValidTransactionIds(events),
                    () -> assertFalse(Files.exists(store.auditIntent(PROJECT)), "no audit intent is left"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                            INFO.ENROLMENT_REMOVED.resolveIdentifierString()),
                    () -> assertTrue(recovered.isEmpty(), "no stopped write is recovered"),
                    () -> assertFalse(Files.exists(store.file(PROJECT)), "the enrolment file is removed"),
                    () -> assertFalse(Files.exists(store.sidecar(PROJECT)), "the sidecar file is not left behind"),
                    () -> assertTrue(store.projectIds().isEmpty(), "no enrolment file is listed"));
        }

        @Test
        @DisplayName("of an enrolled project with a stopped write removes the pair and the staged files")
        void removesThePairAndItsStagedLeftovers() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            events.clear();
            var content = EnrolmentCodec.write(enrolment(true, null));
            stageByHand(content, signed(content));

            var removed = enrolments.unenrol(PROJECT);

            assertAll(
                    () -> assertTrue(removed, "the unenrol reports a removal"),
                    () -> assertTrue(stagedNames().isEmpty(), "no staged file is left"),
                    () -> assertFalse(Files.exists(store.file(PROJECT)), "the enrolment file is removed"),
                    () -> assertFalse(Files.exists(store.sidecar(PROJECT)), "the sidecar file is not left behind"),
                    () -> assertTrue(recoverPair().isEmpty(), "no pair is left to recover"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_REMOVED, PROJECT)),
                            withoutTransactionIds(events), "one removed event is audited"));
        }
    }

    /** The staged files a stopped first enrolment can leave, with neither a file nor a sidecar in place. */
    enum StagedOnly {
        COMPLETE_PAIR(true, true),
        FILE_ONLY(true, false),
        SIDECAR_ONLY(false, true);

        private final boolean file;
        private final boolean sidecar;

        StagedOnly(boolean file, boolean sidecar) {
            this.file = file;
            this.sidecar = sidecar;
        }
    }

    /**
     * A stopped write of the pair of an enrolled project, whether it leaves the new file in place once settled, and
     * the kinds of what the re-baseline reports it settled.
     */
    enum StoppedWrite {
        NOTHING_STAGED(false, List.of()),
        COMPLETE_PAIR(true, List.of(PairRecovery.Completed.class)),
        TORN_STAGED_SIDECAR(false, List.of(PairRecovery.Discarded.class)),
        STAGED_SIDECAR_ONLY(true, List.of(PairRecovery.Completed.class));

        private final boolean newFileInPlace;
        private final List<Class<? extends PairRecovery>> settled;

        StoppedWrite(boolean newFileInPlace, List<Class<? extends PairRecovery>> settled) {
            this.newFileInPlace = newFileInPlace;
            this.settled = settled;
        }
    }

    @Nested
    @DisplayName("re-baseline")
    class Rebaseline {

        @Test
        @DisplayName("makes a reviewed edit pass and reports the recorded and current size and SHA-256")
        void reviewedEdit() throws Exception {
            var written = enrolments.enrol(enrolment(false, null), false);
            var recorded = StoreDigest.of(EnrolmentCodec.write(written));
            var edited = EnrolmentCodec.write(enrolment(true, null));
            Files.write(store.file(PROJECT), edited);
            assertThrows(StoreRefusal.class, EnrolmentsTest.this::verify, "the edit fails the check");
            events.clear();

            var outcome = enrolments.rebaseline(PROJECT);

            assertAll(
                    () -> assertEquals(store.file(PROJECT), outcome.file(), "the report names the enrolment file"),
                    () -> assertEquals(recorded, outcome.recorded(), "the recorded digest is reported"),
                    () -> assertEquals(StoreDigest.of(edited), outcome.current(), "the current digest is reported"),
                    () -> assertTrue(outcome.settled().isEmpty(), "no stopped write is settled"),
                    () -> assertTrue(verify().pilot(), "the edited file now is pilot"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_REBASELINED, PROJECT)),
                            withoutTransactionIds(events), "one rebaselined event is audited"),
                    () -> assertValidTransactionIds(events),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                            INFO.ENROLMENT_REBASELINED.resolveIdentifierString()));
        }

        /** Leaves, beside the enrolled pair, what the stopped write leaves; the staged pair is a newer enrolment. */
        private void stop(StoppedWrite stopped, byte[] newFile) throws IOException {
            switch (stopped) {
                case COMPLETE_PAIR -> stageByHand(newFile, signed(newFile));
                case TORN_STAGED_SIDECAR -> {
                    var sidecar = signed(newFile);
                    stageByHand(newFile, Arrays.copyOf(sidecar, sidecar.length / 2));
                }
                case STAGED_SIDECAR_ONLY -> {
                    Files.write(store.file(PROJECT), newFile);
                    stageByHand(null, signed(newFile));
                }
                case NOTHING_STAGED -> {
                    // the matched control: no staged name, the re-baseline behaves as before
                }
            }
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(StoppedWrite.class)
        @DisplayName("settles a stopped write first, so the staged pair can never replace the re-baselined pair")
        void settlesAStoppedWriteFirst(StoppedWrite stopped) throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var oldFile = Files.readAllBytes(store.file(PROJECT));
            var newFile = EnrolmentCodec.write(enrolment(true, null));
            stop(stopped, newFile);
            var expected = stopped.newFileInPlace ? newFile : oldFile;

            var outcome = enrolments.rebaseline(PROJECT);

            var file = Files.readAllBytes(store.file(PROJECT));
            var sidecar = Files.readAllBytes(store.sidecar(PROJECT));
            var namesAfterRebaseline = stagedNames();
            var recovered = recoverPair();
            assertAll(
                    () -> assertEquals(List.of(), namesAfterRebaseline, "no staged file is left after the rebaseline"),
                    () -> assertArrayEquals(expected, file, "the settled file is the expected one"),
                    () -> assertEquals(StoreDigest.of(expected), store.decodeSidecar(PROJECT, sidecar).digest(),
                            "the sidecar digest matches the file"),
                    () -> assertEquals(StoreDigest.of(expected), outcome.current(),
                            "the current digest is the expected one"),
                    () -> assertEquals(stopped.settled,
                            outcome.settled().stream().map(PairRecovery::getClass).toList(),
                            "the settled kinds are as expected"),
                    () -> assertTrue(outcome.settled().stream()
                                    .filter(PairRecovery.Discarded.class::isInstance)
                                    .map(PairRecovery.Discarded.class::cast)
                                    .noneMatch(discarded -> discarded.reason().isBlank()),
                            "every discarded kind carries a reason"),
                    () -> assertTrue(recovered.isEmpty(), "no stopped write is recovered"),
                    () -> assertArrayEquals(file, Files.readAllBytes(store.file(PROJECT)),
                            "the project file is unchanged"),
                    () -> assertArrayEquals(sidecar, Files.readAllBytes(store.sidecar(PROJECT)),
                            "the sidecar is unchanged"),
                    () -> assertEquals(stopped.newFileInPlace, verify().pilot(),
                            "the pilot flag matches the stopped write"));
        }

        @Test
        @DisplayName("of a file without a readable sidecar reports no recorded values")
        void unreadableSidecar() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            Files.writeString(store.sidecar(PROJECT), "garbage");

            var outcome = enrolments.rebaseline(PROJECT);

            assertAll(
                    () -> assertNull(outcome.recorded(), "no recorded digest is reported"),
                    () -> assertFalse(verify().pilot(), "the file stays not pilot"));
        }

        @Test
        @DisplayName("of a project without an enrolment file is refused as absent and writes nothing")
        void absent() {
            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.rebaseline(PROJECT),
                    "the rebaseline is refused");

            assertAll(
                    () -> assertEquals(Outcome.ABSENT, refusal.outcome(), "the refusal outcome is absent"),
                    () -> assertFalse(Files.exists(store.sidecar(PROJECT)), "the sidecar file is not left behind"),
                    () -> assertTrue(events.isEmpty(), "no audit event is appended"));
        }

        @Test
        @DisplayName("of an insecure file is refused as enrolment_insecure and leaves the sidecar unchanged")
        void insecure() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var sidecar = Files.readAllBytes(store.sidecar(PROJECT));
            Files.setPosixFilePermissions(store.file(PROJECT), PosixFilePermissions.fromString(WORLD_WRITABLE));
            var reason = new EnrolmentFileCheck(USER).violation(store.file(PROJECT)).orElseThrow();
            events.clear();

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.rebaseline(PROJECT),
                    "the rebaseline is refused");

            assertAll(
                    () -> assertEquals(Outcome.ENROLMENT_INSECURE, refusal.outcome(),
                            "the refusal outcome is enrolment insecure"),
                    () -> assertArrayEquals(sidecar, Files.readAllBytes(store.sidecar(PROJECT)),
                            "the sidecar is unchanged"),
                    () -> assertTrue(refusal.getMessage().contains(reason), "the refusal names the insecure reason"),
                    () -> assertEquals(List.of(AuditEvent.enrolmentInsecure(PROJECT, reason)), events,
                            "one insecure event names the reason"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.ENROLMENT_INSECURE.resolveIdentifierString()),
                    () -> assertFalse(Files.exists(store.auditIntent(PROJECT)), "no audit intent is left"),
                    () -> assertTrue(events.stream()
                                    .noneMatch(event -> AuditEvent.ENROLMENT_REBASELINED.equals(event.event())),
                            "no rebaselined event is audited"));
        }

        @Test
        @DisplayName("of an insecure file stays refused when the audit sink fails, and carries the failure")
        void insecureRefusalSurvivesAFailingAuditSink() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            Files.setPosixFilePermissions(store.file(PROJECT), PosixFilePermissions.fromString(WORLD_WRITABLE));
            var failure = auditFailure();
            var failing = enrolmentsWith(key, failingWith(failure));

            var refusal = assertThrows(StoreRefusal.class, () -> failing.rebaseline(PROJECT),
                    "a failing sink keeps the refusal");

            assertAll(
                    () -> assertEquals(Outcome.ENROLMENT_INSECURE, refusal.outcome(),
                            "the refusal outcome is enrolment insecure"),
                    () -> assertEquals(List.of(failure), List.of(refusal.getSuppressed()),
                            "the sink failure is carried by the refusal"),
                    () -> assertFalse(Files.exists(store.auditIntent(PROJECT)), "no audit intent is left"));
        }

        @Test
        @DisplayName("of an enrolment file that is a symbolic link is refused and never follows it")
        void symbolicLinkIsRefusedAndNeverFollowed() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var content = Files.readAllBytes(store.file(PROJECT));
            var sidecar = Files.readAllBytes(store.sidecar(PROJECT));
            var real = Files.move(store.file(PROJECT), base.resolve("real.json"));
            Files.createSymbolicLink(store.file(PROJECT), real);
            events.clear();

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.rebaseline(PROJECT),
                    "the rebaseline is refused");

            assertAll(
                    () -> assertEquals(Outcome.ENROLMENT_INSECURE, refusal.outcome(),
                            "the refusal outcome is enrolment insecure"),
                    () -> assertTrue(refusal.getMessage().contains(EnrolmentFileCheck.SYMBOLIC_LINK),
                            "the refusal names the symbolic link reason"),
                    () -> assertArrayEquals(sidecar, Files.readAllBytes(store.sidecar(PROJECT)),
                            "the sidecar is unchanged"),
                    () -> assertArrayEquals(content, Files.readAllBytes(real), "the link target is untouched"),
                    () -> assertEquals(List.of(AuditEvent.enrolmentInsecure(PROJECT, EnrolmentFileCheck.SYMBOLIC_LINK)),
                            events, "one insecure event for the link"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.ENROLMENT_INSECURE.resolveIdentifierString()));
        }

        @Test
        @DisplayName("of a file that does not read as an enrolment is refused and leaves the sidecar unchanged")
        void unreadableFile() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var sidecar = Files.readAllBytes(store.sidecar(PROJECT));
            Files.writeString(store.file(PROJECT), "{\"format_version\":1}");

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.rebaseline(PROJECT),
                    "the rebaseline is refused");

            assertAll(
                    () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(), "the refusal outcome is unreadable"),
                    () -> assertArrayEquals(sidecar, Files.readAllBytes(store.sidecar(PROJECT)),
                            "the sidecar is unchanged"));
        }
    }

    /** What the audit log does with an append: the three ways it can fail and the working one. */
    private enum SinkMode {
        WORKING, REFUSING, STOPPING, ACCEPTING_THEN_STOPPING
    }

    /** What a killed process does to its caller: an unchecked failure that is not a refused append. */
    private static final class ProcessStopped extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        ProcessStopped() {
            super("process stopped at the audit append");
        }
    }

    @Test
    @DisplayName("enrol audits opening the build network once and clearing it once")
    void buildNetworkAuditedOnTransition() {
        var open = enrolment(false, null).toBuilder()
                .buildNetwork(ProjectEnrolment.BuildNetwork.OPEN).build();

        enrolments.enrol(open, false);
        assertAll("opening the build network is audited once with its transaction",
                () -> assertEquals(1, events.stream().filter(event -> networkEvent(event,
                        AuditEvent.BUILD_NETWORK_OPENED)).count(), "the open event is written once"),
                () -> assertTrue(events.stream().filter(event -> networkEvent(event,
                                AuditEvent.BUILD_NETWORK_OPENED)).allMatch(event -> event.details()
                                .containsKey(AuditEvent.DETAIL_TRANSACTION_ID)),
                        "the open event carries its transaction id"));

        enrolments.enrol(open, false);
        assertEquals(1, events.stream().filter(event -> networkEvent(event, AuditEvent.BUILD_NETWORK_OPENED)).count(),
                "enrolling open again writes no second open event");

        enrolments.enrol(enrolment(false, null), false);
        assertEquals(1, events.stream().filter(event -> networkEvent(event, AuditEvent.BUILD_NETWORK_CLOSED)).count(),
                "clearing the build network is audited");
    }

    private static boolean networkEvent(AuditEvent event, String name) {
        return name.equals(event.event()) && PROJECT.equals(event.details().get(AuditEvent.DETAIL_PROJECT_ID));
    }

    /** The audit log of the intent tests: it records into {@link #events} while working. */
    private final class SwitchableSink implements AuditSink {

        private SinkMode mode = SinkMode.WORKING;

        @Override
        public void append(AuditEvent event) {
            switch (mode) {
                case WORKING -> events.add(event);
                case REFUSING -> throw new UncheckedIOException(new IOException("the audit log cannot be written"));
                case STOPPING -> throw new ProcessStopped();
                case ACCEPTING_THEN_STOPPING -> {
                    events.add(event);
                    throw new ProcessStopped();
                }
            }
        }
    }

    @Nested
    @DisplayName("owe the audit record before the mutation and hand it over after it")
    class AuditIntent {

        private static final String ALPHA = "alpha-project";
        private static final String BETA = "beta-project";
        private static final String GAMMA = "gamma-project";
        private static final String NOT_JSON = "not json";
        private static final String NEWER_FORMAT = "{\"format_version\":2,\"owed_events\":[]}";
        private static final String ZETA = "zeta-project";
        private static final String REPLAYED = "Owed audit record '%s'";

        private SwitchableSink audit;
        private Enrolments owing;

        @BeforeEach
        void owing() {
            audit = new SwitchableSink();
            owing = enrolmentsWith(key, audit);
        }

        private List<AuditEvent> owed(String projectId) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(store.lockKey(projectId));
                return store.owedAudit(transaction, projectId);
            }
        }

        private boolean owes(String projectId) {
            return Files.exists(store.auditIntent(projectId));
        }

        /** Replays with a working sink: exactly the owed record, with its transaction id, once. */
        private void assertReplayedOnce(AuditEvent owedRecord) {
            audit.mode = SinkMode.WORKING;

            var replayed = owing.replayOwedAudit();

            assertAll(
                    () -> assertEquals(1, replayed, "one owed record is replayed"),
                    () -> assertEquals(List.of(owedRecord), events, "the owed record is audited"),
                    () -> assertFalse(owes(PROJECT), "the intent is gone after replay"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                            INFO.ENROLMENT_AUDIT_REPLAYED.resolveIdentifierString()));

            var again = owing.replayOwedAudit();

            assertAll(
                    () -> assertEquals(0, again, "a second replay replays nothing"),
                    () -> assertEquals(List.of(owedRecord), events, "the replayed record stays single"));
        }

        private void assertOwedOnce(String event) {
            var owed = owed(PROJECT);
            assertAll(
                    () -> assertTrue(owes(PROJECT), "the record is still owed"),
                    () -> assertEquals(List.of(succeeded(event, PROJECT)), withoutTransactionIds(owed),
                            "one owed record is stored"),
                    () -> assertValidTransactionIds(owed),
                    () -> assertTrue(events.isEmpty(), "no audit event is appended"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            CoreLogMessages.WARN.AUDIT_RECORD_DEFERRED.resolveIdentifierString()),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            "'" + event + "' with transaction id '" + transactionIdOf(owed.getFirst()) + "'"));
        }

        @Nested
        @DisplayName("with a working audit log")
        class Working {

            @Test
            @DisplayName("enrol records one enrolment_written with a valid transaction id and leaves no intent")
            void enrol() {
                owing.enrol(enrolment(false, null), false);

                assertNormalPath(AuditEvent.ENROLMENT_WRITTEN);
            }

            @Test
            @DisplayName("unenrol records one enrolment_removed with a valid transaction id and leaves no intent")
            void unenrol() {
                enrolments.enrol(enrolment(false, null), false);
                events.clear();

                owing.unenrol(PROJECT);

                assertNormalPath(AuditEvent.ENROLMENT_REMOVED);
            }

            @Test
            @DisplayName("rebaseline records one enrolment_rebaselined with a valid transaction id and leaves no intent")
            void rebaseline() {
                enrolments.enrol(enrolment(false, null), false);
                events.clear();

                owing.rebaseline(PROJECT);

                assertNormalPath(AuditEvent.ENROLMENT_REBASELINED);
            }

            private void assertNormalPath(String event) {
                assertAll(
                        () -> assertEquals(List.of(succeeded(event, PROJECT)), withoutTransactionIds(events),
                                "one event is appended with an id"),
                        () -> assertValidTransactionIds(events),
                        () -> assertFalse(owes(PROJECT), "the intent is gone after replay"),
                        () -> assertEquals(0, owing.replayOwedAudit(), "nothing remains to be replayed"),
                        () -> assertEquals(1, events.size(), "exactly one event is appended"),
                        () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.INFO,
                                INFO.ENROLMENT_AUDIT_REPLAYED.resolveIdentifierString()));
            }
        }

        @Nested
        @DisplayName("with an audit log that refuses the append after the mutation")
        class RefusedAppend {

            @Test
            @DisplayName("enrol writes without throwing, keeps enrolment_written owed and the replay hands it over once")
            void enrol() {
                audit.mode = SinkMode.REFUSING;

                var written = owing.enrol(enrolment(false, null), false);

                assertAll(
                        () -> assertEquals(written, verify(), "the written enrolment verifies"),
                        () -> assertOwedOnce(AuditEvent.ENROLMENT_WRITTEN));
                assertReplayedOnce(owed(PROJECT).getFirst());
            }

            @Test
            @DisplayName("unenrol removes the pair only, keeps enrolment_removed owed and the replay hands it over once")
            void unenrol() throws Exception {
                enrolments.enrol(enrolment(false, null), false);
                events.clear();
                var projectStore = Files.createDirectories(base.resolve("projects").resolve(PROJECT));
                var storeFile = Files.writeString(projectStore.resolve("store.json"), "{\"project_root\":\"/r\"}");
                var before = Files.readAllBytes(storeFile);
                audit.mode = SinkMode.REFUSING;

                var removed = owing.unenrol(PROJECT);

                assertAll(
                        () -> assertTrue(removed, "the unenrol reports a removal"),
                        () -> assertFalse(Files.exists(store.file(PROJECT)), "the enrolment file is removed"),
                        () -> assertFalse(Files.exists(store.sidecar(PROJECT)), "the sidecar file is not left behind"),
                        () -> assertArrayEquals(before, Files.readAllBytes(storeFile),
                                "the project store is unchanged"),
                        () -> assertOwedOnce(AuditEvent.ENROLMENT_REMOVED));
                assertReplayedOnce(owed(PROJECT).getFirst());
            }

            @Test
            @DisplayName("rebaseline rewrites the sidecar, keeps enrolment_rebaselined owed and the replay hands it over")
            void rebaseline() throws Exception {
                enrolments.enrol(enrolment(false, null), false);
                Files.write(store.file(PROJECT), EnrolmentCodec.write(enrolment(true, null)));
                events.clear();
                audit.mode = SinkMode.REFUSING;

                owing.rebaseline(PROJECT);

                assertAll(
                        () -> assertTrue(verify().pilot(), "the rebaselined file is pilot"),
                        () -> assertOwedOnce(AuditEvent.ENROLMENT_REBASELINED));
                assertReplayedOnce(owed(PROJECT).getFirst());
            }
        }

        @Nested
        @DisplayName("with a mutation that fails after the record was owed")
        class FailedMutation {

            /** Puts a directory with an entry where the sidecar is written or removed, so that neither can be done. */
            private void blockSidecar() throws IOException {
                Files.deleteIfExists(store.sidecar(PROJECT));
                var blocker = Files.createDirectory(store.sidecar(PROJECT));
                Files.writeString(blocker.resolve("blocker"), "x");
            }

            private void unblockSidecar() throws IOException {
                var blocker = store.sidecar(PROJECT);
                Files.delete(blocker.resolve("blocker"));
                Files.delete(blocker);
            }

            /** The intent owes exactly one record of the event, in its unconfirmed form, and nothing was handed over. */
            private AuditEvent assertOwedNotConfirmed(String event) {
                var owed = owed(PROJECT);
                assertAll(
                        () -> assertEquals(1, owed.size(), "the intent holds one record"),
                        () -> assertEquals(event, owed.getFirst().event(), "the owed record is that event"),
                        () -> assertEquals(AuditEvent.OUTCOME_FAILED, owed.getFirst().outcome(),
                                "the owed outcome is failed"),
                        () -> assertEquals(AuditEvent.REASON_NOT_CONFIRMED,
                                owed.getFirst().details().get(AuditEvent.DETAIL_REASON), "the reason is unconfirmed"),
                        () -> assertValidTransactionIds(owed),
                        () -> assertTrue(events.isEmpty(), "no audit event is appended"));
                return owed.getFirst();
            }

            /** The replay hands over the unconfirmed record, with its transaction id, and never a succeeded one. */
            private void assertReplayedNotConfirmed(AuditEvent unconfirmed) {
                var replayed = owing.replayOwedAudit();

                assertAll(
                        () -> assertEquals(1, replayed, "one owed record is replayed"),
                        () -> assertEquals(List.of(unconfirmed), events, "the unconfirmed record is handed over"),
                        () -> assertFalse(owes(PROJECT), "the intent file is gone"),
                        () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                                WARN.ENROLMENT_WRITE_NOT_CONFIRMED.resolveIdentifierString()));
            }

            @Test
            @DisplayName("enrol keeps its record owed as failed with the reason not_confirmed, and never as succeeded")
            void enrol() throws Exception {
                blockSidecar();
                var enrolment = enrolment(false, null);

                assertThrows(UncheckedIOException.class, () -> owing.enrol(enrolment, false),
                        "the blocked sidecar fails the write");

                assertReplayedNotConfirmed(assertOwedNotConfirmed(AuditEvent.ENROLMENT_WRITTEN));
            }

            @Test
            @DisplayName("unenrol keeps its record owed as failed with the reason not_confirmed, and never as succeeded")
            void unenrol() throws Exception {
                enrolments.enrol(enrolment(false, null), false);
                events.clear();
                blockSidecar();

                assertThrows(UncheckedIOException.class, () -> owing.unenrol(PROJECT),
                        "the blocked sidecar fails the unenrol");

                assertReplayedNotConfirmed(assertOwedNotConfirmed(AuditEvent.ENROLMENT_REMOVED));
            }

            @Test
            @DisplayName("the next write hands the unconfirmed record over before its own succeeded record")
            void nextWriteFlushesFirst() throws Exception {
                blockSidecar();
                var enrolment = enrolment(false, null);
                assertThrows(UncheckedIOException.class, () -> owing.enrol(enrolment, false),
                        "the blocked sidecar fails the write");
                var unconfirmed = assertOwedNotConfirmed(AuditEvent.ENROLMENT_WRITTEN);
                unblockSidecar();

                var written = owing.enrol(enrolment, false);

                assertAll(
                        () -> assertEquals(written, verify(), "the written enrolment verifies"),
                        () -> assertEquals(2, events.size(), "two events are appended"),
                        () -> assertEquals(unconfirmed, events.getFirst(), "the unconfirmed record comes first"),
                        () -> assertEquals(AuditEvent.OUTCOME_SUCCEEDED, events.getLast().outcome(),
                                "the last outcome is succeeded"),
                        () -> assertEquals(AuditEvent.ENROLMENT_WRITTEN, events.getLast().event(),
                                "the last event is enrolment written"),
                        () -> assertEquals(2, events.stream().map(EnrolmentsTest::transactionIdOf).distinct().count(),
                                "each event carries its own id"),
                        () -> assertFalse(owes(PROJECT), "the intent file is gone"),
                        () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                                WARN.ENROLMENT_WRITE_NOT_CONFIRMED.resolveIdentifierString()));
            }
        }

        @Nested
        @DisplayName("with a process that stops at the append")
        class Stopped {

            @Test
            @DisplayName("a stop after the mutation keeps the record, and a restarted runtime hands it over exactly once")
            void stopBeforeTheAppend() {
                audit.mode = SinkMode.STOPPING;
                var enrolment = enrolment(false, null);

                assertThrows(ProcessStopped.class, () -> owing.enrol(enrolment, false),
                        "a stop at the append throws");

                var owed = owed(PROJECT);
                assertAll(
                        () -> assertEquals(PROJECT, verify().projectId(), "the enrolment still verifies"),
                        () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_WRITTEN, PROJECT)),
                                withoutTransactionIds(owed), "one written record is owed"),
                        () -> assertTrue(events.isEmpty(), "no audit event is appended"));

                var restarted = new Enrolments(new EnrolmentStore(base), key, new EnrolmentFileCheck(USER),
                        new FileLockManager(sink), projectId -> List.of(), sink);
                var replayed = restarted.replayOwedAudit();

                assertAll(
                        () -> assertEquals(1, replayed, "one owed record is replayed"),
                        () -> assertEquals(owed, events, "the owed record is handed over"),
                        () -> assertFalse(owes(PROJECT), "the intent file is gone"));
            }

            @Test
            @DisplayName("a record whose intent outlived an accepted append is handed over again with the same "
                    + "transaction id")
            void recordWhoseIntentOutlivedAnAcceptedAppendIsHandedOverAgainWithTheSameTransactionId() {
                audit.mode = SinkMode.ACCEPTING_THEN_STOPPING;
                var enrolment = enrolment(false, null);

                assertThrows(ProcessStopped.class, () -> owing.enrol(enrolment, false),
                        "a stop at the append throws");
                assertTrue(owes(PROJECT), "the intent is still owed");
                audit.mode = SinkMode.WORKING;

                var replayed = owing.replayOwedAudit();

                assertAll(
                        () -> assertEquals(1, replayed, "one owed record is replayed"),
                        () -> assertEquals(2, events.size(), "two events are appended"),
                        () -> assertEquals(events.getFirst(), events.getLast(),
                                "the replayed record is appended twice"),
                        () -> assertEquals(1, events.stream().map(EnrolmentsTest::transactionIdOf).distinct().count(),
                                "both appends share one transaction id"),
                        () -> assertFalse(owes(PROJECT), "the intent file is gone"));
            }
        }

        @Nested
        @DisplayName("the next operation")
        class NextOperation {

            @Test
            @DisplayName("flushes what an earlier write still owes, in order, and logs only that record as replayed")
            void flushesInOrder() {
                audit.mode = SinkMode.REFUSING;
                owing.enrol(enrolment(false, null), false);
                audit.mode = SinkMode.WORKING;

                owing.rebaseline(PROJECT);

                assertAll(
                        () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_WRITTEN, PROJECT),
                                        succeeded(AuditEvent.ENROLMENT_REBASELINED, PROJECT)), withoutTransactionIds(events),
                                "both owed records are handed over"),
                        () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                                INFO.ENROLMENT_AUDIT_REPLAYED.resolveIdentifierString()),
                        () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                                REPLAYED.formatted(AuditEvent.ENROLMENT_WRITTEN)),
                        () -> assertFalse(owes(PROJECT), "the intent file is gone"));
            }

            @Test
            @DisplayName("an unenrol of a project no longer enrolled hands over what it owes and still returns false")
            void unenrolOfNotEnrolled() {
                enrolments.enrol(enrolment(false, null), false);
                events.clear();
                audit.mode = SinkMode.REFUSING;
                owing.unenrol(PROJECT);
                audit.mode = SinkMode.WORKING;

                var removed = owing.unenrol(PROJECT);

                assertAll(
                        () -> assertFalse(removed, "the second unenrol removes nothing"),
                        () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_REMOVED, PROJECT)),
                                withoutTransactionIds(events), "the owed removal is handed over"),
                        () -> assertFalse(owes(PROJECT), "the intent file is gone"));
            }
        }

        @Nested
        @DisplayName("nothing is owed for what changed nothing")
        class NothingOwed {

            @Test
            @DisplayName("an enrol refused for a switched key source")
            void keySourceRefusal() {
                enrolments.enrol(enrolment(false, null), false);
                var keyring = enrolmentsWith(new EnrolmentKey(new InMemoryKeyring(), state, USER, new SecureRandom()),
                        audit);
                var other = enrolment(ALPHA, false, null);

                assertThrows(StoreRefusal.class, () -> keyring.enrol(other, false),
                        "a switched key source refuses the enrol");

                assertAll(
                        () -> assertFalse(owes(ALPHA), "nothing is owed for alpha"),
                        () -> assertTrue(store.auditOwingProjectIds().isEmpty(), "no project owes an audit record"));
            }

            @Test
            @DisplayName("an enrol whose integrity key cannot be read")
            void unreadableKey() throws Exception {
                enrolments.enrol(enrolment(false, null), false);
                Files.writeString(key.keyFile(), "not base64!");
                var other = enrolment(ALPHA, false, null);

                assertThrows(SecretStoreException.class, () -> owing.enrol(other, false),
                        "an unreadable key refuses the enrol");

                assertAll(
                        () -> assertFalse(owes(ALPHA), "nothing is owed for alpha"),
                        () -> assertTrue(store.auditOwingProjectIds().isEmpty(), "no project owes an audit record"));
            }

            @Test
            @DisplayName("an unenrol refused for live work, which still audits unenrol_refused directly")
            void liveWorkRefusal() {
                enrolments.enrol(enrolment(false, null), false);
                events.clear();
                liveWork.put(PROJECT, List.of(new Item(Kind.PLAN, livePlan)));

                assertThrows(ScopeActiveException.class, () -> owing.unenrol(PROJECT),
                        "live work refuses the unenrol");

                assertAll(
                        () -> assertFalse(owes(PROJECT), "the intent file is gone"),
                        () -> assertEquals(List.of(AuditEvent.unenrolRefused(PROJECT)), events,
                                "one refused event is audited"));
            }

            @ParameterizedTest
            @ValueSource(strings = {"absent", "insecure", "unreadable"})
            @DisplayName("a refused re-baseline")
            void refusedRebaseline(String damage) throws Exception {
                if (!"absent".equals(damage)) {
                    enrolments.enrol(enrolment(false, null), false);
                }
                if ("insecure".equals(damage)) {
                    Files.setPosixFilePermissions(store.file(PROJECT), PosixFilePermissions.fromString(WORLD_WRITABLE));
                } else if ("unreadable".equals(damage)) {
                    Files.writeString(store.file(PROJECT), "{\"format_version\":1}");
                }
                events.clear();

                assertThrows(StoreRefusal.class, () -> owing.rebaseline(PROJECT),
                        "a refused rebaseline owes nothing");

                assertAll(
                        () -> assertFalse(owes(PROJECT), "the intent file is gone"),
                        () -> assertTrue(events.stream()
                                        .noneMatch(event -> AuditEvent.ENROLMENT_REBASELINED.equals(event.event())),
                                "no rebaselined event is audited"));
            }
        }

        @Test
        @DisplayName("the replay hands over every owing project in the order of its id, each with its own transaction")
        void twoProjects() throws Exception {
            audit.mode = SinkMode.REFUSING;
            owing.enrol(enrolment(ZETA, false, null), false);
            var zetaIntent = Files.readAllBytes(store.auditIntent(ZETA));
            owing.enrol(enrolment(ALPHA, false, null), false);
            var zetaAfter = Files.readAllBytes(store.auditIntent(ZETA));
            audit.mode = SinkMode.WORKING;

            var replayed = owing.replayOwedAudit();

            assertAll(
                    () -> assertArrayEquals(zetaIntent, zetaAfter, "the zeta intent is unchanged"),
                    () -> assertEquals(2, replayed, "two owed records are replayed"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_WRITTEN, ALPHA),
                                    succeeded(AuditEvent.ENROLMENT_WRITTEN, ZETA)), withoutTransactionIds(events),
                            "both projects are handed over"),
                    () -> assertEquals(2, events.stream().map(EnrolmentsTest::transactionIdOf).distinct().count(),
                            "each project keeps its own id"),
                    () -> assertTrue(store.auditOwingProjectIds().isEmpty(), "no project owes an audit record"));
        }

        @Test
        @DisplayName("an intent file of one project that is unreadable does not stop the replay for the later projects; "
                + "the first refusal is thrown after them, the later one suppressed, every such file kept")
        void unreadableIntentDoesNotStopTheReplay() throws Exception {
            audit.mode = SinkMode.REFUSING;
            owing.enrol(enrolment(ALPHA, false, null), false);
            owing.enrol(enrolment(ZETA, false, null), false);
            var unreadable = Files.writeString(store.auditIntent(BETA), NOT_JSON);
            var newer = Files.writeString(store.auditIntent(GAMMA), NEWER_FORMAT);
            audit.mode = SinkMode.WORKING;

            var refusal = assertThrows(StoreRefusal.class, owing::replayOwedAudit,
                    "the unreadable intent refuses the replay");

            assertAll(
                    () -> assertEquals(unreadable, refusal.file(), "the refusal names the unreadable intent"),
                    () -> assertEquals(1, refusal.getSuppressed().length, "one failure is suppressed"),
                    () -> assertEquals(newer, ((StoreRefusal) refusal.getSuppressed()[0]).file(),
                            "the newer intent is suppressed"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_WRITTEN, ALPHA),
                                    succeeded(AuditEvent.ENROLMENT_WRITTEN, ZETA)), withoutTransactionIds(events),
                            "both readable projects are handed over"),
                    () -> assertEquals(NOT_JSON, Files.readString(unreadable), "the unreadable intent is kept"),
                    () -> assertEquals(NEWER_FORMAT, Files.readString(newer), "the newer intent is kept"),
                    () -> assertEquals(List.of(BETA, GAMMA), List.copyOf(store.auditOwingProjectIds()),
                            "both intents are still owed"));
        }

        @Test
        @DisplayName("the replay of an intent file that is unreadable throws that refusal and nothing is suppressed")
        void singleUnreadableIntent() throws Exception {
            audit.mode = SinkMode.REFUSING;
            owing.enrol(enrolment(ZETA, false, null), false);
            var unreadable = Files.writeString(store.auditIntent(BETA), NOT_JSON);
            audit.mode = SinkMode.WORKING;

            var refusal = assertThrows(StoreRefusal.class, owing::replayOwedAudit,
                    "the unreadable intent refuses the replay");

            assertAll(
                    () -> assertEquals(unreadable, refusal.file(), "the refusal names the unreadable intent"),
                    () -> assertEquals(0, refusal.getSuppressed().length, "the refusal has no suppressed failure"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_WRITTEN, ZETA)),
                            withoutTransactionIds(events), "the one readable record is handed over"),
                    () -> assertEquals(NOT_JSON, Files.readString(unreadable), "the unreadable intent is kept"),
                    () -> assertEquals(List.of(BETA), List.copyOf(store.auditOwingProjectIds()),
                            "the intent is still owed"));
        }

        /** Owes one record for each project: the enrol of each meets a refusing sink. */
        private void oweRecords(String... projectIds) {
            audit.mode = SinkMode.REFUSING;
            for (var projectId : projectIds) {
                owing.enrol(enrolment(projectId, false, null), false);
            }
            audit.mode = SinkMode.WORKING;
        }

        /** Puts a directory where the project's intent file is: reading it fails on I/O, not as a refusal. */
        private Path directoryIntent(String projectId) throws IOException {
            return Files.createDirectory(store.auditIntent(projectId));
        }

        @Test
        @DisplayName("an intent file that fails on I/O does not stop the replay for the later projects")
        void unreadableIntentIoFailureDoesNotStopTheReplay() throws Exception {
            oweRecords(ZETA);
            var directory = directoryIntent(ALPHA);

            var failure = assertThrows(UncheckedIOException.class, owing::replayOwedAudit,
                    "the io failure is reported after the replay");

            assertAll(
                    () -> assertEquals(0, failure.getSuppressed().length, "the io failure suppresses nothing"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_WRITTEN, ZETA)),
                            withoutTransactionIds(events), "the zeta record is replayed before the failure"),
                    () -> assertTrue(Files.isDirectory(directory), "the intent directory is kept"),
                    () -> assertEquals(List.of(ALPHA), List.copyOf(store.auditOwingProjectIds()),
                            "only alpha is still owed"));
        }

        @Test
        @DisplayName("a refusal before an I/O failure is thrown, the I/O failure suppressed")
        void refusalBeforeIoFailureThrowsTheRefusal() throws Exception {
            oweRecords(ZETA);
            var unreadable = Files.writeString(store.auditIntent(BETA), NOT_JSON);
            var directory = directoryIntent(GAMMA);

            var refusal = assertThrows(StoreRefusal.class, owing::replayOwedAudit,
                    "the unreadable intent refuses the replay");

            assertAll(
                    () -> assertEquals(unreadable, refusal.file(), "the refusal names the unreadable intent"),
                    () -> assertEquals(1, refusal.getSuppressed().length, "one failure is suppressed"),
                    () -> assertInstanceOf(UncheckedIOException.class, refusal.getSuppressed()[0],
                            "the io failure is suppressed"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_WRITTEN, ZETA)),
                            withoutTransactionIds(events), "the zeta record is still handed over"),
                    () -> assertEquals(NOT_JSON, Files.readString(unreadable), "the unreadable intent is kept"),
                    () -> assertTrue(Files.isDirectory(directory), "the intent directory is kept"));
        }

        @Test
        @DisplayName("an I/O failure before a refusal is thrown, the refusal suppressed")
        void ioFailureBeforeRefusalThrowsTheIoFailure() throws Exception {
            oweRecords(ZETA);
            directoryIntent(ALPHA);
            var unreadable = Files.writeString(store.auditIntent(BETA), NOT_JSON);

            var failure = assertThrows(UncheckedIOException.class, owing::replayOwedAudit,
                    "the io failure surfaces only after the replay");

            assertAll(
                    () -> assertEquals(1, failure.getSuppressed().length, "the io failure suppresses the refusal"),
                    () -> assertEquals(unreadable,
                            assertInstanceOf(StoreRefusal.class, failure.getSuppressed()[0],
                                    "the suppressed refusal is a store refusal").file(),
                            "the suppressed refusal names the intent"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_WRITTEN, ZETA)),
                            withoutTransactionIds(events), "the zeta record precedes the failure"));
        }

        @Test
        @DisplayName("a stopped process still stops the replay at once")
        void aStoppedProcessStillStopsTheReplay() {
            oweRecords(ZETA, ALPHA);
            audit.mode = SinkMode.STOPPING;

            assertThrows(ProcessStopped.class, owing::replayOwedAudit, "a stop halts the replay at once");

            assertAll(
                    () -> assertEquals(List.of(ALPHA, ZETA), List.copyOf(store.auditOwingProjectIds()),
                            "both intents are still owed"),
                    () -> assertTrue(events.isEmpty(), "no audit event is appended"));
        }

        @Test
        @DisplayName("the intent file is not an enrolment: neither listed nor counted by the guard of the key")
        void intentIsNotAnEnrolment() throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            events.clear();
            audit.mode = SinkMode.REFUSING;
            owing.unenrol(PROJECT);
            Files.delete(key.keyFile());
            audit.mode = SinkMode.WORKING;

            var written = owing.enrol(enrolment(ALPHA, false, null), false);

            assertAll(
                    () -> assertEquals(ALPHA, written.projectId(), "the new enrolment names alpha"),
                    () -> assertTrue(Files.exists(key.keyFile()), "the integrity key file exists"),
                    () -> assertEquals(List.of(ALPHA), List.copyOf(store.projectIds()), "only alpha is enrolled"),
                    () -> assertEquals(List.of(PROJECT), List.copyOf(store.auditOwingProjectIds()),
                            "the project is still owed"),
                    () -> assertEquals(List.of(succeeded(AuditEvent.ENROLMENT_WRITTEN, ALPHA)),
                            withoutTransactionIds(events), "one written event is audited"));
        }

        /**
         * An unenrol stopped between the removal of the enrolment file and of its sidecar leaves an orphan sidecar and
         * the unconfirmed {@code enrolment_removed} record. The project recovery lists enrolment files only; the
         * background pass finds the project by its owed record, hands it over and removes the orphan sidecar.
         */
        @Nested
        @DisplayName("an unenrol stopped between the removal of the file and of the sidecar")
        class InterruptedUnenrol {

            /** Owes the unconfirmed record of an unenrol of the project, as the unenrol does before its mutation. */
            private AuditEvent oweRemoval(String projectId) {
                var unconfirmed = AuditEvent
                        .enrolmentRemoved(projectId, TransactionId.generate(Clock.systemUTC()).value()).notConfirmed();
                try (var transaction = locks.openTransaction()) {
                    transaction.acquire(store.lockKey(projectId));
                    store.oweAudit(transaction, projectId, unconfirmed);
                }
                return unconfirmed;
            }

            /** Leaves what the stop leaves: the sidecar without its file and the owed unconfirmed record. */
            private AuditEvent interruptUnenrol(String projectId) throws IOException {
                enrolments.enrol(enrolment(projectId, false, null), false);
                var unconfirmed = oweRemoval(projectId);
                Files.delete(store.file(projectId));
                events.clear();
                return unconfirmed;
            }

            /** Replaces the project's sidecar by a directory with an entry, so that it cannot be deleted. */
            private Path undeletableSidecar(String projectId) throws IOException {
                Files.delete(store.sidecar(projectId));
                var blocker = Files.createDirectory(store.sidecar(projectId));
                Files.writeString(blocker.resolve("entry"), projectId);
                return blocker;
            }

            private static Object projectOf(AuditEvent event) {
                return event.details().get(AuditEvent.DETAIL_PROJECT_ID);
            }

            @Test
            @DisplayName("the background pass hands the record over as not confirmed and removes the orphan sidecar")
            void settledByTheBackgroundPass() throws Exception {
                var unconfirmed = interruptUnenrol(PROJECT);

                var replayed = owing.replayOwedAuditOfUnenrolledProjects();
                var sidecarLeft = Files.exists(store.sidecar(PROJECT));
                var again = owing.replayOwedAuditOfUnenrolledProjects();

                assertAll(
                        () -> assertEquals(1, replayed, "one owed record is replayed"),
                        () -> assertEquals(List.of(unconfirmed), events, "the unconfirmed record is handed over"),
                        () -> assertEquals(AuditEvent.OUTCOME_FAILED, events.getFirst().outcome(),
                                "the handed over outcome is failed"),
                        () -> assertEquals(AuditEvent.REASON_NOT_CONFIRMED,
                                events.getFirst().details().get(AuditEvent.DETAIL_REASON), "the reason is unconfirmed"),
                        () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                                WARN.ENROLMENT_WRITE_NOT_CONFIRMED.resolveIdentifierString()),
                        () -> assertFalse(sidecarLeft, "the orphan sidecar is removed"),
                        () -> assertFalse(owes(PROJECT), "the intent file is gone"),
                        () -> assertTrue(store.projectIds().isEmpty(), "no enrolment file is listed"),
                        () -> assertTrue(store.auditOwingProjectIds().isEmpty(), "no project owes an audit record"),
                        () -> assertEquals(0, again, "a second background pass replays nothing"));
            }

            @Test
            @DisplayName("the sweep of every project hands the same record over but leaves the sidecar in place")
            void sweepOfEveryProjectRemovesNothing() throws Exception {
                var unconfirmed = interruptUnenrol(PROJECT);

                var replayed = owing.replayOwedAudit();

                assertAll(
                        () -> assertEquals(1, replayed, "one owed record is replayed"),
                        () -> assertEquals(List.of(unconfirmed), events, "the unconfirmed record is handed over"),
                        () -> assertTrue(Files.exists(store.sidecar(PROJECT)), "the sidecar file is kept"),
                        () -> assertFalse(owes(PROJECT), "the intent file is gone"));
            }

            @Test
            @DisplayName("a project whose enrolment file exists is left to its own recovery, even without a sidecar")
            void enrolmentFileLeftAlone() throws Exception {
                enrolments.enrol(enrolment(false, null), false);
                oweRemoval(PROJECT);
                Files.delete(store.sidecar(PROJECT));
                var file = Files.readAllBytes(store.file(PROJECT));
                var intent = Files.readAllBytes(store.auditIntent(PROJECT));
                events.clear();

                var replayed = owing.replayOwedAuditOfUnenrolledProjects();

                assertAll(
                        () -> assertEquals(0, replayed, "the sweep replays nothing"),
                        () -> assertTrue(events.isEmpty(), "no audit event is appended"),
                        () -> assertArrayEquals(file, Files.readAllBytes(store.file(PROJECT)),
                                "the project file is unchanged"),
                        () -> assertArrayEquals(intent, Files.readAllBytes(store.auditIntent(PROJECT)),
                                "the intent file is unchanged"));
            }

            @Test
            @DisplayName("a sidecar that cannot be removed fails only its project; the others are settled first")
            void isolation() throws Exception {
                interruptUnenrol(ALPHA);
                var blocker = undeletableSidecar(ALPHA);
                interruptUnenrol(ZETA);
                enrolments.enrol(enrolment(BETA, false, null), false);
                audit.mode = SinkMode.REFUSING;
                owing.unenrol(BETA);
                audit.mode = SinkMode.WORKING;
                events.clear();

                var failure = assertThrows(UncheckedIOException.class,
                        owing::replayOwedAuditOfUnenrolledProjects, "the blocker fails its project");

                assertAll(
                        () -> assertTrue(failure.getMessage().contains("'" + ALPHA + "'"),
                                "the failure names the blocked project"),
                        () -> assertEquals(0, failure.getSuppressed().length, "the failure suppresses nothing"),
                        () -> assertEquals(List.of(ALPHA, BETA, ZETA),
                                events.stream().map(InterruptedUnenrol::projectOf).toList(),
                                "the projects are settled in order"),
                        () -> assertTrue(Files.isDirectory(blocker), "the blocker stays a directory"),
                        () -> assertFalse(Files.exists(store.sidecar(ZETA)), "the zeta sidecar is removed"),
                        () -> assertTrue(store.auditOwingProjectIds().isEmpty(), "no project owes an audit record"));
            }

            @Test
            @DisplayName("running unenrol again removes the sidecar, hands both records over in order, and enrol works")
            void unenrolAgain() throws Exception {
                var unconfirmed = interruptUnenrol(PROJECT);

                var removed = owing.unenrol(PROJECT);
                var sidecarLeft = Files.exists(store.sidecar(PROJECT));
                var handedOver = List.copyOf(events);
                var written = owing.enrol(enrolment(false, null), false);

                assertAll(
                        () -> assertTrue(removed, "the unenrol reports a removal"),
                        () -> assertFalse(sidecarLeft, "the orphan sidecar is removed"),
                        () -> assertEquals(2, handedOver.size(), "two records are handed over"),
                        () -> assertEquals(unconfirmed, handedOver.getFirst(), "the unconfirmed record comes first"),
                        () -> assertEquals(succeeded(AuditEvent.ENROLMENT_REMOVED, PROJECT),
                                withoutTransactionIds(handedOver).getLast(), "the last record is the removal"),
                        () -> assertNotEquals(transactionIdOf(unconfirmed), transactionIdOf(handedOver.getLast()),
                                "both records have different ids"),
                        () -> assertEquals(written, verify(), "the written enrolment verifies"),
                        () -> assertFalse(owes(PROJECT), "the intent file is gone"));
            }
        }
    }

    /**
     * The enrolment policy before signing (PM-EXEC-1): {@code enrol} and the re-baseline refuse an enrolment that
     * violates it as {@code enrolment_invalid}, logged and audited, before the key is resolved or anything is owed.
     */
    @Nested
    @DisplayName("the enrolment policy")
    class Policy {

        private static final String PLACEHOLDER = "placeholder";
        private static final String WRITE_PATH = "write path";
        private static final String ENVIRONMENT = "environment";
        private static final String MISSING = "missing";

        /** A directory beside the base, outside it. */
        @TempDir
        Path outside;

        private ProjectEnrolment violating(String family) {
            var build = Build.defaults();
            var writePaths = List.<String>of();
            var environment = new TreeMap<String, String>();
            switch (family) {
                case PLACEHOLDER -> build = new Build(Map.of(ProjectEnrolment.BuildSystem.MAVEN,
                        new TreeMap<>(Map.of("verify", ProjectEnrolment.Argv.of("mvn", "{goal}")))), Map.of());
                case WRITE_PATH -> writePaths = List.of(base.resolve("cache").toString());
                default -> environment.put("GH_TOKEN", "ghp");
            }
            return enrolmentOf(build, writePaths, environment);
        }

        private static ProjectEnrolment enrolmentOf(Build build, List<String> writePaths,
                TreeMap<String, String> environment) {
            return new ProjectEnrolment(PROJECT, "/home/dev/git/" + PROJECT, Instant.parse("2026-10-11T08:00:00Z"),
                    false, null, null, List.of(), List.of(), build, Map.of(), new TreeMap<>(), new TreeMap<>(),
                    new TreeMap<>(), writePaths, List.of(), null, List.of(), environment, null, null);
        }

        private static ProjectEnrolment writingTo(Path writePath) {
            return enrolmentOf(Build.defaults(), List.of(writePath.toString()), new TreeMap<>());
        }

        @Test
        @DisplayName("enrol refuses a missing write-path leaf below a symbolic link into the base before anything exists")
        void enrolRefusedForMissingLeafBelowLinkIntoBase() throws Exception {
            var link = Files.createSymbolicLink(outside.resolve("link"), store.base());
            var enrolment = writingTo(link.resolve(MISSING));
            var reason = reasonOf(enrolment);

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.enrol(enrolment, false),
                    "a violating enrolment is refused");

            assertRefusedInvalid(refusal, reason);
            assertAll(
                    () -> assertFalse(reason.isEmpty(), "the policy reports a reason"),
                    () -> assertFalse(Files.exists(store.file(PROJECT)), "no enrolment file is written"),
                    () -> assertFalse(Files.exists(store.sidecar(PROJECT)), "the sidecar file is not left behind"),
                    () -> assertFalse(Files.exists(key.keyFile()), "no key file is created"),
                    () -> assertTrue(store.auditOwingProjectIds().isEmpty(), "no project owes an audit record"));
        }

        @Test
        @DisplayName("enrol writes an enrolment whose write path is an ordinary missing path outside the base")
        void enrolAdmitsMissingPathOutsideTheBase() {
            var enrolment = writingTo(outside.resolve(MISSING));

            var written = enrolments.enrol(enrolment, false);

            assertAll(
                    () -> assertEquals(written, verify(), "the written enrolment verifies"),
                    () -> assertEquals(enrolment.writePaths(), written.writePaths(), "the write paths are stored"),
                    () -> assertTrue(events.stream().noneMatch(
                                    event -> AuditEvent.ENROLMENT_INVALID.equals(event.event())),
                            "no invalid event is audited"));
        }

        private String reasonOf(ProjectEnrolment enrolment) {
            return String.join("; ", EnrolmentPolicy.violations(enrolment, store.base()));
        }

        private void assertRefusedInvalid(StoreRefusal refusal, String reason) {
            assertAll(
                    () -> assertEquals(Outcome.ENROLMENT_INVALID, refusal.outcome(),
                            "the refusal outcome is enrolment invalid"),
                    () -> assertEquals(store.file(PROJECT), refusal.file(), "the refusal names the enrolment file"),
                    () -> assertTrue(refusal.getMessage().contains(reason), "the refusal names the invalid reason"),
                    () -> assertEquals(List.of(AuditEvent.enrolmentInvalid(PROJECT, reason)), events,
                            "one invalid event names the reason"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.ENROLMENT_INVALID.resolveIdentifierString()),
                    () -> assertFalse(Files.exists(store.auditIntent(PROJECT)), "no audit intent is left"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {PLACEHOLDER, WRITE_PATH, ENVIRONMENT})
        @DisplayName("enrol refuses a violating enrolment before the key, the intent or a file exists")
        void enrolRefused(String family) {
            var enrolment = violating(family);
            var reason = reasonOf(enrolment);

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.enrol(enrolment, false),
                    "a violating enrolment is refused");

            assertRefusedInvalid(refusal, reason);
            assertAll(
                    () -> assertFalse(reason.isEmpty(), "the policy reports a reason"),
                    () -> assertFalse(Files.exists(store.file(PROJECT)), "no enrolment file is written"),
                    () -> assertFalse(Files.exists(store.sidecar(PROJECT)), "the sidecar file is not left behind"),
                    () -> assertFalse(Files.exists(key.keyFile()), "no key file is created"),
                    () -> assertTrue(store.auditOwingProjectIds().isEmpty(), "no project owes an audit record"));
        }

        @Test
        @DisplayName("a compliant enrolment is written and verifies, and nothing is refused")
        void compliantControl() {
            var written = enrolments.enrol(enrolment(false, null), false);

            assertAll(
                    () -> assertEquals(written, verify(), "the written enrolment verifies"),
                    () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN,
                            WARN.ENROLMENT_INVALID.resolveIdentifierString()),
                    () -> assertTrue(events.stream().noneMatch(
                                    event -> AuditEvent.ENROLMENT_INVALID.equals(event.event())),
                            "no invalid event is audited"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {PLACEHOLDER, WRITE_PATH, ENVIRONMENT})
        @DisplayName("the re-baseline refuses an edited file that violates the policy, and owes nothing")
        void rebaselineRefused(String family) throws Exception {
            enrolments.enrol(enrolment(false, null), false);
            var sidecar = Files.readAllBytes(store.sidecar(PROJECT));
            var edited = violating(family);
            Files.write(store.file(PROJECT), EnrolmentCodec.write(edited));
            Files.setPosixFilePermissions(store.file(PROJECT), PosixFilePermissions.fromString(OWNER_ONLY));
            var reason = reasonOf(edited);
            events.clear();

            var refusal = assertThrows(StoreRefusal.class, () -> enrolments.rebaseline(PROJECT),
                    "the rebaseline is refused");

            assertRefusedInvalid(refusal, reason);
            assertArrayEquals(sidecar, Files.readAllBytes(store.sidecar(PROJECT)), "the sidecar is unchanged");
        }

        @Test
        @DisplayName("a failing audit sink does not lift the refusal; its failure is the only suppressed exception")
        void failingSink() {
            var failure = auditFailure();
            var failing = enrolmentsWith(key, failingWith(failure));
            var enrolment = violating(ENVIRONMENT);

            var refusal = assertThrows(StoreRefusal.class, () -> failing.enrol(enrolment, false),
                    "a failing sink does not lift the refusal");

            assertAll(
                    () -> assertEquals(Outcome.ENROLMENT_INVALID, refusal.outcome(),
                            "the refusal outcome is enrolment invalid"),
                    () -> assertEquals(List.of(failure), List.of(refusal.getSuppressed()),
                            "the sink failure is carried by the refusal"),
                    () -> assertFalse(Files.exists(store.file(PROJECT)), "no enrolment file is written"));
        }
    }

    @Test
    @DisplayName("a re-baseline outcome refuses non-nullable components and keeps its own copy of what it settled")
    void rebaselineComponents() {
        var digest = StoreDigest.of(new byte[0]);
        var file = base.resolve("f");
        var none = List.<PairRecovery>of();
        var settled = new ArrayList<PairRecovery>();
        var outcome = new Enrolments.Rebaseline(file, null, digest, settled);
        settled.add(new PairRecovery.Completed(TransactionId.generate(Clock.systemUTC()), List.of(file)));
        var reported = outcome.settled();

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> new Enrolments.Rebaseline(null, null, digest, none), "a null file is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new Enrolments.Rebaseline(file, null, null, none), "a null digest is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new Enrolments.Rebaseline(file, null, digest, null), "a null settled list is refused"),
                () -> assertTrue(reported.isEmpty(), "the outcome keeps its own copy"),
                () -> assertThrows(UnsupportedOperationException.class, reported::clear,
                        "the settled list is unmodifiable"));
    }

    @Nested
    @DisplayName("the identity mark on the write path")
    class IdentityMarkOnTheWritePath {

        private static final String OTHER = "pm-mcp-other";

        private final ProjectMark taken = CoreGenerators.projectMarks().next();

        private ProjectEnrolment marked(String projectId, ProjectMark mark) {
            return enrolment(projectId, false, null).toBuilder().mark(mark).build();
        }

        @Test
        @DisplayName("a pair another active project holds is refused and nothing is written; another pair is enrolled")
        void refusesAPairInUse() {
            enrolments.enrol(marked(OTHER, taken), false);
            var before = List.copyOf(events);
            var requested = marked(PROJECT, taken);

            var thrown = assertThrows(IdentityMarkInUseException.class, () -> enrolments.enrol(requested, false),
                    "A pair in use should be refused");
            var refusal = thrown.refusal().orElseThrow();
            assertEquals(OTHER, refusal.owner(), "The refusal should name the holder");
            assertEquals(PROJECT, thrown.projectId(), "The refusal should name the project");
            LogAsserts.assertLogMessagePresent(TestLogLevel.WARN,
                    WARN.ENROLMENT_MARK_IN_USE.format(PROJECT, refusal.message()));
            assertFalse(Files.exists(store.file(PROJECT)), "A refused enrolment should write no file");
            assertEquals(before, events, "A refused enrolment should record no write");

            var free = new ProjectMark(CoreGenerators.projectMarks().otherThan(taken).letters(), taken.colour(),
                    taken.glyph());
            assertEquals(free, enrolments.enrol(marked(PROJECT, free), false).mark(),
                    "Another pair of the same look should be enrolled");
        }

        @Test
        @DisplayName("the pair of a released project is free, and the project is refused it when it comes back")
        void pairOfAReleasedProjectIsFree() {
            enrolments.enrol(marked(OTHER, taken), false);
            enrolments.release(check, OTHER, new ReleaseAct("moved", ScopeEnd.Channel.CLI, null));

            assertEquals(taken, enrolments.enrol(marked(PROJECT, taken), false).mark(),
                    "The pair of a released project should be free");
            var comesBack = marked(OTHER, taken);
            assertThrows(IdentityMarkInUseException.class, () -> enrolments.enrol(comesBack, false),
                    "The returning project should be refused the pair");
        }

        @Test
        @DisplayName("a project is enrolled again with its own pair")
        void ownPairIsNoConflict() {
            enrolments.enrol(marked(PROJECT, taken), false);

            assertEquals(taken, enrolments.enrol(marked(PROJECT, taken), true).mark(),
                    "The project's own pair should be no conflict");
        }

        @Test
        @DisplayName("the pair of a write that stopped after its staging is taken")
        void stoppedWriteOfANeighbourHoldsItsPair() throws Exception {
            enrolments.enrol(marked(OTHER, CoreGenerators.projectMarks().otherThan(taken)), false);
            var transactionId = TransactionId.generate(Clock.systemUTC());
            var content = EnrolmentCodec.write(marked(OTHER, taken));
            writeOwnerOnly(staged(store.file(OTHER), transactionId), content);
            writeOwnerOnly(staged(store.sidecar(OTHER), transactionId), signed(content));
            var requested = marked(PROJECT, taken);

            assertThrows(IdentityMarkInUseException.class, () -> enrolments.enrol(requested, false),
                    "A staged mark should count as held");
        }

        @Test
        @DisplayName("the pair of a stopped first enrolment is taken, although it owes no audit record any more")
        void stoppedFirstEnrolmentHoldsItsPair() throws Exception {
            var transactionId = TransactionId.generate(Clock.systemUTC());
            var content = EnrolmentCodec.write(marked(OTHER, taken));
            Files.createDirectories(store.directory());
            writeOwnerOnly(staged(store.file(OTHER), transactionId), content);
            writeOwnerOnly(staged(store.sidecar(OTHER), transactionId), signed(content));
            var requested = marked(PROJECT, taken);

            assertThrows(IdentityMarkInUseException.class, () -> enrolments.enrol(requested, false),
                    "The staged first enrolment should hold its pair");
        }

        @Test
        @DisplayName("a neighbour whose stopped write cannot be settled holds its pair and the staged one")
        void unsettledNeighbourHoldsBothPairs() throws Exception {
            var pending = CoreGenerators.projectMarks().otherThan(taken);
            enrolments.enrol(marked(OTHER, taken), false);
            var blocking = TransactionId.generate(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
            Files.createDirectories(staged(store.file(OTHER), blocking).resolve("in"));
            var transactionId = TransactionId.generate(Clock.systemUTC());
            var content = EnrolmentCodec.write(marked(OTHER, pending));
            writeOwnerOnly(staged(store.file(OTHER), transactionId), content);
            writeOwnerOnly(staged(store.sidecar(OTHER), transactionId), signed(content));

            for (var mark : List.of(taken, pending)) {
                var requested = marked(PROJECT, mark);
                assertThrows(IdentityMarkInUseException.class, () -> enrolments.enrol(requested, false),
                        "Neither pair of the neighbour should be free");
            }
        }

        @Test
        @DisplayName("a neighbour whose enrolment cannot be read holds no pair and blocks no enrolment")
        void unreadableNeighbourHoldsNoPair() throws Exception {
            enrolments.enrol(marked(OTHER, taken), false);
            writeOwnerOnly(store.file(OTHER), "{".getBytes(StandardCharsets.UTF_8));

            assertEquals(taken, enrolments.enrol(marked(PROJECT, taken), false).mark(),
                    "An unreadable neighbour should not block");
        }

        @Test
        @DisplayName("a neighbour edited outside the runtime holds the pair its file names")
        void editedNeighbourHoldsItsPair() throws Exception {
            enrolments.enrol(marked(OTHER, CoreGenerators.projectMarks().otherThan(taken)), false);
            writeOwnerOnly(store.file(OTHER), EnrolmentCodec.write(marked(OTHER, taken)));
            var requested = marked(PROJECT, taken);

            assertThrows(IdentityMarkInUseException.class, () -> enrolments.enrol(requested, false),
                    "The edited enrolment should hold its pair");
        }

        @Test
        @DisplayName("a neighbour whose stopped write cannot be settled holds the pair of its enrolment on disk")
        void unsettledNeighbourHoldsItsPair() throws Exception {
            enrolments.enrol(marked(OTHER, taken), false);
            Files.createDirectories(staged(store.file(OTHER), TransactionId.generate(Clock.systemUTC())).resolve("in"));
            var requested = marked(PROJECT, taken);

            assertThrows(IdentityMarkInUseException.class, () -> enrolments.enrol(requested, false),
                    "The enrolment on disk should hold its pair");
        }

        @Test
        @DisplayName("a re-baseline signs no pair another active project holds, but that of a released one")
        void rebaselineRefusesAPairInUse() throws Exception {
            enrolments.enrol(marked(OTHER, taken), false);
            enrolments.enrol(marked(PROJECT, CoreGenerators.projectMarks().otherThan(taken)), false);
            var signedBefore = Files.readAllBytes(store.sidecar(PROJECT));
            var edited = marked(PROJECT, taken);
            writeOwnerOnly(store.file(PROJECT), EnrolmentCodec.write(edited));
            var before = List.copyOf(events);

            assertThrows(IdentityMarkInUseException.class, () -> enrolments.rebaseline(PROJECT),
                    "The edited pair should be refused");
            assertArrayEquals(signedBefore, Files.readAllBytes(store.sidecar(PROJECT)), "Nothing should be signed");
            assertEquals(before, events, "A refused re-baseline should record nothing");

            writeOwnerOnly(store.file(PROJECT),
                    EnrolmentCodec.write(edited.toBuilder().releasedAt(UNENROLLED_AT).build()));
            enrolments.rebaseline(PROJECT);
            assertEquals(taken, verify().mark(), "A released project holds no pair and is signed");
        }

        /**
         * The neighbour's pair is written while this test holds the lock and the enrolment waits for it: the lock of
         * the credential stores for a neighbour that is enrolled for the first time, which nobody can find before, and
         * the neighbour's own lock for one whose enrolment changes.
         */
        @ParameterizedTest(name = "the neighbour is enrolled already: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("of two concurrent writes of one pair the second is refused")
        void concurrentWriteIsRefused(boolean neighbourEnrolled) throws Exception {
            enrolments.enrol(marked(PROJECT, CoreGenerators.projectMarks().otherThan(taken)), false);
            if (neighbourEnrolled) {
                enrolments.enrol(marked(OTHER, null), false);
            }
            var content = EnrolmentCodec.write(marked(OTHER, taken));
            var requested = marked(PROJECT, taken);
            var second = new FutureTask<>(() -> enrolments.enrol(requested, false));
            var thread = Thread.ofPlatform().unstarted(second);

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(neighbourEnrolled ? store.lockKey(OTHER) : EnrolmentKey.creationLock(base));
                thread.start();
                while (!second.isDone() && thread.getState() != Thread.State.WAITING
                        && thread.getState() != Thread.State.TIMED_WAITING) {
                    Thread.onSpinWait();
                }
                writeOwnerOnly(store.file(OTHER), content);
                writeOwnerOnly(store.sidecar(OTHER), signed(content));
            }

            var thrown = assertThrows(ExecutionException.class, () -> second.get(30, TimeUnit.SECONDS),
                    "The second write should be refused");
            assertInstanceOf(IdentityMarkInUseException.class, thrown.getCause(), "The pair should be in use");
        }
    }
}
