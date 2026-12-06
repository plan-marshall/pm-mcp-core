/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.EnrolmentSidecar;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The loader resolves the three profile sets as whole documents, binds a machine or project profile to its verification
 * record and its HMAC sidecar, and falls back to the next set when the nearest one does not count (PM-CLIENT-5,
 * Profile Sets).
 */
@EnableGeneratorController
@DisplayName("Client profile sets")
class ProfileLoaderTest {

    private static final String CLIENT = "acme-cli";
    // static: the enrolment and the record carry this one value, so their match is by construction
    private static final String EXECUTABLE = CoreGenerators.lowerCaseWords(3, 10).next();
    // static: the literal 'p' keeps it apart from CLIENT for every draw, so no seed makes them collide
    private static final String OTHER_CLIENT = "p" + CoreGenerators.lowerCaseWords(3, 10).next();
    private static final String OTHER_EXECUTABLE = EXECUTABLE + "-other";
    // static: an arbitrary project id that no assertion compares; the project set is read by its harness id
    private static final String PROJECT_ID = "proj" + CoreGenerators.lowerCaseWords(3, 10).next();
    // static: only the digest's shape is read; the record carrying it differs in the harness version already
    private static final long DIGEST_SEED = Generators.longs().next();
    // static: it only names the two HMAC keys, and the ~ below keeps them apart for every seed
    private static final long KEY_SEED = Generators.longs().next();
    private static final String SHA = "sha256:" + "%064x".formatted(DIGEST_SEED);
    private static final String OTHER_SHA = "sha256:" + "%064x".formatted(~DIGEST_SEED);
    private static final String KEY = "%032x".formatted(KEY_SEED);
    private static final String OTHER_KEY = "%032x".formatted(~KEY_SEED);
    // static: the name is written and read back in the same comparison, never against a literal
    private static final String PRO_NAME = "Acme CLI " + Generators.letterStrings(3, 8).next();
    private static final String EDITED_NAME = PRO_NAME + " edited";
    private static final String PROJECT_NAME = PRO_NAME + " project";
    // static: an arbitrary model of the record's model list, compared with nothing else
    private static final String MODEL = Generators.letterStrings(3, 10).next();
    // static: an arbitrary tool version the loader never reads; only the harness version decides the state
    private static final String TOOL_VERSION = Generators.integers(1, 9).next() + ".0.0";
    // static: an arbitrary tool commit the loader never compares
    private static final String TOOL_COMMIT = "%07x".formatted(Generators.integers(0, 0x0FFFFFF).next());
    // static: an arbitrary parsable instant carried in the record, never compared
    private static final String VERIFIED_AT = Instant.ofEpochSecond(
            Generators.longs(1_600_000_000L, 1_900_000_000L).next()).toString();

    private SecretKey key;
    private EnrolledHarness enrolled;
    private ProfileLoader loader;

    @BeforeEach
    void setUp() {
        key = new SecretKeySpec(KEY.getBytes(UTF_8), "HmacSHA256");
        enrolled = new EnrolledHarness(EXECUTABLE, "1.5.0", OTHER_SHA);
        loader = new ProfileLoader(key, Map.of(CLIENT, enrolled), ProfileRules.none());
    }

    @Test
    @DisplayName("a shipped profile is the effective profile of a machine without an installed one")
    void shippedProfileIsEffective() {
        var sets = ProfileSets.of(Map.of(CLIENT, shipped(ProfileFixtures.validBytes())));

        var loaded = loader.load(sets);

        assertAll(
                () -> assertEquals(LoadedProfile.State.VERIFIED, loaded.state(CLIENT).orElseThrow(),
                        "shipped profile loads as verified"),
                () -> assertEquals(ProfileSetKind.SHIPPED, loaded.effective(CLIENT).orElseThrow().kind(),
                        "effective set is the shipped one"),
                () -> assertNull(loaded.effective(CLIENT).orElseThrow().verificationRecord(),
                        "A shipped profile is bound to no installation record"),
                () -> assertEquals(List.of(), loaded.refused(), "no profile of the set is refused"));
    }

    @Test
    @DisplayName("a machine profile of a harness id the release does not ship adds a harness")
    void machineProfileAddsHarness(@TempDir Path machine) throws Exception {
        var document = ProfileFixtures.validBytes();
        write(machine, CLIENT, document, verificationRecord(document, "1.5.0", OTHER_SHA), sidecar(key, document));

        var loaded = loader.load(ProfileSets.withMachine(Map.of(), machine));

        assertAll(
                () -> assertEquals(List.of(), loaded.refused(), "no profile of the set is refused"),
                () -> assertEquals(LoadedProfile.State.VERIFIED, loaded.state(CLIENT).orElseThrow(),
                        "machine profile loads as verified"),
                () -> assertEquals(ProfileSetKind.MACHINE, loaded.effective(CLIENT).orElseThrow().kind(),
                        "effective set is the machine one"),
                () -> assertEquals(CLIENT, loaded.effective(CLIENT).orElseThrow().verificationRecord().harnessId(),
                        "The loaded profile carries the record it was bound to"));
    }

    @Test
    @DisplayName("a verified machine profile replaces the shipped document as a whole")
    void machineProfileReplacesShipped(@TempDir Path machine) throws Exception {
        var document = ProfileFixtures.valid().set("/display_name", PRO_NAME).bytes();
        write(machine, CLIENT, document, verificationRecord(document, "1.5.0", OTHER_SHA), sidecar(key, document));
        var shipped = shipped(ProfileFixtures.validBytes());

        var loaded = loader.load(ProfileSets.withMachine(Map.of(CLIENT, shipped), machine));

        assertAll(
                () -> assertEquals(List.of(), loaded.refused(), "no profile of the set is refused"),
                () -> assertEquals(ProfileSetKind.MACHINE, loaded.effective(CLIENT).orElseThrow().kind(),
                        "machine document replaces the shipped one"),
                () -> assertEquals(PRO_NAME, loaded.effective(CLIENT).orElseThrow().document()
                                .member("display_name").flatMap(JsonNode::text).orElseThrow(),
                        "machine display name wins"));
    }

    @Test
    @DisplayName("a machine profile without its record is refused and the shipped profile stays in force")
    void missingRecordFallsBack(@TempDir Path machine) throws Exception {
        var document = ProfileFixtures.validBytes();
        write(machine, CLIENT, document, null, sidecar(key, document));

        var loaded = loader.load(ProfileSets.withMachine(Map.of(CLIENT, shipped(ProfileFixtures.validBytes())),
                machine));

        assertAll(
                () -> assertEquals(ProfileSetKind.SHIPPED, loaded.effective(CLIENT).orElseThrow().kind(),
                        "shipped profile stays in force"),
                () -> assertEquals(ProfileRefusal.Outcome.PROFILE_UNVERIFIED, refusal(loaded).outcome(),
                        "missing record refusal outcome"),
                () -> assertEquals("profile_unverified", refusal(loaded).code(), "refusal code names unverified"));
    }

    @Test
    @DisplayName("a machine profile edited after its record is refused and the shipped profile stays in force")
    void editedAfterRecordFallsBack(@TempDir Path machine) throws Exception {
        var verified = ProfileFixtures.validBytes();
        var edited = ProfileFixtures.valid().set("/display_name", EDITED_NAME).bytes();
        write(machine, CLIENT, edited, verificationRecord(verified, "1.5.0", OTHER_SHA), sidecar(key, verified));

        var loaded = loader.load(ProfileSets.withMachine(Map.of(CLIENT, shipped(ProfileFixtures.validBytes())),
                machine));

        assertAll(
                () -> assertEquals(ProfileSetKind.SHIPPED, loaded.effective(CLIENT).orElseThrow().kind(),
                        "edited document keeps shipped set"),
                () -> assertEquals(ProfileRefusal.Outcome.PROFILE_UNVERIFIED, refusal(loaded).outcome(),
                        "edited record refusal outcome"));
    }

    @Test
    @DisplayName("a machine profile whose HMAC sidecar fails is refused and the shipped profile stays in force")
    void failingHmacFallsBack(@TempDir Path machine) throws Exception {
        var document = ProfileFixtures.validBytes();
        var otherKey = new SecretKeySpec(OTHER_KEY.getBytes(UTF_8), "HmacSHA256");
        write(machine, CLIENT, document, verificationRecord(document, "1.5.0", OTHER_SHA), sidecar(otherKey, document));

        var loaded = loader.load(ProfileSets.withMachine(Map.of(CLIENT, shipped(ProfileFixtures.validBytes())),
                machine));

        assertAll(
                () -> assertEquals(ProfileSetKind.SHIPPED, loaded.effective(CLIENT).orElseThrow().kind(),
                        "HMAC failure keeps shipped set"),
                () -> assertEquals(ProfileRefusal.Outcome.PROFILE_UNVERIFIED, refusal(loaded).outcome(),
                        "bad sidecar refusal outcome"));
    }

    @Test
    @DisplayName("a record of another build inside the supported range marks the profile verified_on_other_build")
    void otherBuildInsideRange(@TempDir Path machine) throws Exception {
        var document = ProfileFixtures.validBytes();
        write(machine, CLIENT, document, verificationRecord(document, "1.0.0", SHA), sidecar(key, document));

        var loaded = loader.load(ProfileSets.withMachine(Map.of(), machine));

        assertAll(
                () -> assertEquals(List.of(), loaded.refused(), "no profile of the set is refused"),
                () -> assertEquals(LoadedProfile.State.VERIFIED_ON_OTHER_BUILD,
                        loaded.state(CLIENT).orElseThrow(), "other-build record marks the state"),
                () -> assertTrue(loaded.verifiedOnOtherBuild(CLIENT), "same harness other build is verified"));
    }

    @Test
    @DisplayName("a record of a build outside the supported range is refused")
    void otherBuildOutsideRangeRefused(@TempDir Path machine) throws Exception {
        var document = ProfileFixtures.validBytes();
        write(machine, CLIENT, document, verificationRecord(document, "1.5.0", OTHER_SHA), sidecar(key, document));
        var shipped = shipped(ProfileFixtures.validBytes());
        var newer = new ProfileLoader(key, Map.of(CLIENT, new EnrolledHarness(EXECUTABLE, "2.5.0", OTHER_SHA)),
                ProfileRules.none());

        var loaded = newer.load(ProfileSets.withMachine(Map.of(CLIENT, shipped), machine));

        assertAll(
                () -> assertEquals(ProfileSetKind.SHIPPED, loaded.effective(CLIENT).orElseThrow().kind(),
                        "out-of-range build leaves shipped set"),
                () -> assertEquals(ProfileRefusal.Outcome.HARNESS_VERSION_UNSUPPORTED, refusal(loaded).outcome(),
                        "unsupported harness refusal outcome"));
    }

    @Test
    @DisplayName("a project profile whose detection differs from the machine one is refused")
    void projectDetectionDiffersRefused(@TempDir Path project) throws Exception {
        var base = ProfileFixtures.validBytes();
        var projectDocument = ProfileFixtures.valid().set("/headless/argv", List.of("--other"))
                .set("/detection/precedence", 10).bytes();
        write(project, CLIENT, projectDocument, verificationRecord(projectDocument, "1.5.0", OTHER_SHA),
                sidecar(key, projectDocument));

        var loaded = loader.load(ProfileSets.withProject(
                Map.of(CLIENT, shipped(base)), null, project), PROJECT_ID);

        assertAll(
                () -> assertEquals(ProfileSetKind.SHIPPED, loaded.effective(CLIENT).orElseThrow().kind(),
                        "detection mismatch leaves shipped set"),
                () -> assertEquals("/detection", refusal(loaded).pointer(), "refusal points at detection block"));
    }

    @Test
    @DisplayName("a project profile changes how a harness works, not which harness it is")
    void projectProfileReplacesWholeDocument(@TempDir Path project) throws Exception {
        var base = ProfileFixtures.validBytes();
        var projectDocument = ProfileFixtures.valid().set("/display_name", PROJECT_NAME).bytes();
        write(project, CLIENT, projectDocument, verificationRecord(projectDocument, "1.5.0", OTHER_SHA),
                sidecar(key, projectDocument));

        var loaded = loader.load(ProfileSets.withProject(Map.of(CLIENT, shipped(base)), null, project),
                PROJECT_ID);

        assertAll(
                () -> assertEquals(ProfileSetKind.PROJECT, loaded.effective(CLIENT).orElseThrow().kind(),
                        "project document becomes effective"),
                () -> assertEquals(PROJECT_NAME, loaded.effective(CLIENT).orElseThrow().document()
                                .member("display_name").flatMap(JsonNode::text).orElseThrow(),
                        "project display name wins"));
    }

    @Test
    @DisplayName("a record that names another harness is refused")
    void recordHarnessIdMismatchFallsBack(@TempDir Path machine) throws Exception {
        var document = ProfileFixtures.validBytes();
        write(machine, CLIENT, document, verificationRecord(document, "1.5.0", OTHER_SHA, OTHER_CLIENT, EXECUTABLE),
                sidecar(key, document));

        var loaded = loader.load(ProfileSets.withMachine(Map.of(CLIENT, shipped(ProfileFixtures.validBytes())),
                machine));

        assertAll(
                () -> assertEquals(ProfileSetKind.SHIPPED, loaded.effective(CLIENT).orElseThrow().kind(),
                        "record harness mismatch keeps shipped set"),
                () -> assertEquals(ProfileRefusal.Outcome.PROFILE_UNVERIFIED, refusal(loaded).outcome(),
                        "harness mismatch refusal outcome"));
    }

    @Test
    @DisplayName("a project profile of a harness without a headless block equals its base")
    void projectWithNullHeadlessEqualsBase(@TempDir Path project) throws Exception {
        var base = ProfileFixtures.valid().set("/headless", null)
                .set("/worker/eligible", false)
                .set("/worker/restricted_models", null).bytes();
        write(project, CLIENT, base, verificationRecord(base, "1.5.0", OTHER_SHA), sidecar(key, base));

        var loaded = loader.load(ProfileSets.withProject(Map.of(CLIENT, shipped(base)), null, project),
                PROJECT_ID);

        assertAll(
                () -> assertEquals(List.of(), loaded.refused(), "no profile of the set is refused"),
                () -> assertEquals(ProfileSetKind.PROJECT, loaded.effective(CLIENT).orElseThrow().kind(),
                        "effective set is the project one"));
    }

    @Test
    @DisplayName("a profile whose harness id is not its file name is refused")
    void harnessIdMustEqualFileName(@TempDir Path machine) throws Exception {
        var document = ProfileFixtures.valid().set("/harness_id", OTHER_CLIENT).bytes();
        write(machine, CLIENT, document, verificationRecord(document, "1.5.0", OTHER_SHA), sidecar(key, document));

        var loaded = loader.load(ProfileSets.withMachine(Map.of(CLIENT, shipped(ProfileFixtures.validBytes())),
                machine));

        assertAll(
                () -> assertEquals(ProfileSetKind.SHIPPED, loaded.effective(CLIENT).orElseThrow().kind(),
                        "harness id mismatch keeps shipped set"),
                () -> assertEquals("/harness_id", refusal(loaded).pointer(), "refusal points at harness_id"));
    }

    @Test
    @DisplayName("two profiles of one detection precedence do not both take effect")
    void precedenceIsUnique(@TempDir Path machine) throws Exception {
        var document = ProfileFixtures.validBytes();
        write(machine, CLIENT, document, verificationRecord(document, "1.5.0", OTHER_SHA), sidecar(key, document));
        var other = ProfileFixtures.valid().set("/harness_id", OTHER_CLIENT)
                .set("/headless/executable", OTHER_EXECUTABLE).bytes();
        write(machine, OTHER_CLIENT, other,
                verificationRecord(other, "1.5.0", OTHER_SHA, OTHER_CLIENT, OTHER_EXECUTABLE), sidecar(key, other));
        var otherLoader = new ProfileLoader(key, Map.of(CLIENT, enrolled, OTHER_CLIENT,
                new EnrolledHarness(OTHER_EXECUTABLE, "1.5.0", OTHER_SHA)), ProfileRules.none());

        var loaded = otherLoader.load(ProfileSets.withMachine(Map.of(), machine));

        assertAll(
                () -> assertTrue(loaded.effective(CLIENT).isPresent(), "first profile of precedence is present"),
                () -> assertFalse(loaded.effective(OTHER_CLIENT).isPresent(),
                        "second profile of same precedence is absent"),
                () -> assertTrue(loaded.refused().stream()
                                .anyMatch(refused -> "/detection/precedence".equals(refused.refusal().pointer())),
                        "precedence refusal is recorded"));
    }

    private static ProfileSets.ShippedProfile shipped(byte[] document) {
        return new ProfileSets.ShippedProfile(document);
    }

    private static ProfileRefusal refusal(ProfileSet loaded) {
        assertEquals(1, loaded.refused().size(), "exactly one profile of the set is refused");
        return loaded.refused().getFirst().refusal();
    }

    private byte[] verificationRecord(byte[] document, String version, String sha) {
        return verificationRecord(document, version, sha, CLIENT, EXECUTABLE);
    }

    private byte[] verificationRecord(byte[] document, String version, String sha, String harnessId, String executable) {
        var profile = JsonDocument.parse(document, harnessId);
        var recordBytes = new LinkedHashMap<String, Object>();
        recordBytes.put("format_version", 1);
        recordBytes.put("harness_id", harnessId);
        recordBytes.put("profile_schema_version", 1);
        recordBytes.put("profile_digest", CanonicalJson.digest(profile));
        recordBytes.put("verified_at", VERIFIED_AT);
        recordBytes.put("tool", Map.of("version", TOOL_VERSION, "commit", TOOL_COMMIT));
        recordBytes.put("harness", Map.of("executable", executable,
                "version", version, "executable_sha256", sha, "models", List.of(MODEL)));
        recordBytes.put("platform", Map.of("os", "linux", "arch", "x86_64", "confinement", "landlock"));
        recordBytes.put("stages", Map.of("identity", Map.of("status", "passed"),
                "launch", Map.of("status", "passed")));
        recordBytes.put("values", List.of());
        return CanonicalJson.write(ProfileFixtures.node(recordBytes)).getBytes(UTF_8);
    }

    private static byte[] sidecar(SecretKey key, byte[] document) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            var hmac = HexFormat.of().formatHex(mac.doFinal(document));
            return new EnrolmentSidecar(StoreDigest.of(document), hmac).write();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void write(Path directory, String harnessId, byte[] document, byte[] recordBytes, byte[] hmac)
            throws IOException {
        Files.createDirectories(directory.resolve("verification"));
        Files.write(directory.resolve(harnessId + ".json"), document);
        if (recordBytes != null) {
            Files.write(directory.resolve("verification").resolve(harnessId + ".json"), recordBytes);
        }
        Files.write(directory.resolve(harnessId + ".json.hmac"), hmac);
    }
}
