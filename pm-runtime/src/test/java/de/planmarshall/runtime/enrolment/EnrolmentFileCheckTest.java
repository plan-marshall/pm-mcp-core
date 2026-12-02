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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreRefusal.Outcome;

/**
 * The per-use checks of an enrolment file (PM-SEC-4): a foreign owner, a mode broader than {@code 0600} and a symbolic
 * link are each refused with {@code enrolment_insecure}; a {@code 0600} and a narrower {@code 0400} file of the
 * running user pass.
 * <p>
 * Every datum of this test is a contract: the POSIX modes, the {@code {}} document, the reason codes and the fixed
 * project file name. The foreign user, the absent, link and replacement file names and their contents are generated.
 */
@EnableGeneratorController
@DisplayName("Enrolment file check")
class EnrolmentFileCheckTest {

    private static final String USER = System.getProperty("user.name");

    private static final String OWNER_ONLY = "rw-------";

    private static final String READ_ONLY = "r--------";

    private static final String CONTENT = "{}";

    private static final String WORLD_WRITABLE = "rw-rw-rw-";

    @TempDir
    Path directory;

    private Path file;
    private EnrolmentFileCheck check;
    private String absentName;
    private String linkName;
    private String danglingName;
    private String otherName;
    private String otherContent;
    private String validName;
    private String swapName;
    private String foreignUser;

    @BeforeEach
    void create() throws IOException {
        absentName = Generators.letterStrings(3, 12).next() + ".json";
        linkName = Generators.letterStrings(3, 12).next() + ".json";
        danglingName = Generators.letterStrings(3, 12).next() + ".json";
        otherName = Generators.letterStrings(3, 12).next() + ".json";
        otherContent = "{\"" + Generators.letterStrings(3, 12).next() + "\": true}";
        validName = Generators.letterStrings(3, 12).next() + ".json";
        swapName = Generators.letterStrings(3, 12).next() + ".json";
        foreignUser = USER + "-" + Generators.letterStrings(3, 12).next();
        file = Files.writeString(directory.resolve("pm-mcp-core.json"), CONTENT);
        check = new EnrolmentFileCheck(USER);
    }

    private void mode(String permissions) throws IOException {
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString(permissions));
    }

    @ParameterizedTest(name = "mode {0} passes")
    @ValueSource(strings = {OWNER_ONLY, READ_ONLY})
    @DisplayName("a file of the running user with no permission bit outside 0600 passes")
    void passes(String permissions) throws Exception {
        mode(permissions);

        assertAll(
                () -> assertDoesNotThrow(() -> check.check(file),
                        "an owner-only file passes the check"),
                () -> assertTrue(check.violation(file).isEmpty(),
                        "an owner-only file has no violation"));
    }

    @ParameterizedTest(name = "mode {0} ({1}) is refused")
    @CsvSource({"rw-r-----, 0640", "rw-r--r--, 0644", "rwx------, 0700", "rw----rw-, 0606"})
    @DisplayName("a mode broader than 0600 is refused as enrolment_insecure naming the file and the mode")
    void broaderMode(String permissions, String octal) throws Exception {
        mode(permissions);

        var refusal = assertThrows(StoreRefusal.class, () -> check.check(file),
                "a broader mode is refused as insecure");

        assertAll(
                () -> assertEquals(Outcome.ENROLMENT_INSECURE, refusal.outcome(),
                        "the outcome is enrolment_insecure"),
                () -> assertEquals(file, refusal.file(),
                        "the refusal names the offending file"),
                () -> assertTrue(refusal.getMessage().contains("mode %s broader than 0600".formatted(octal)),
                        "the refusal names the mode broader than 0600"));
    }

    @Test
    @DisplayName("a symbolic link is refused, also when its target would pass")
    void symbolicLink() throws Exception {
        mode(OWNER_ONLY);
        var link = Files.createSymbolicLink(directory.resolve(linkName), file);

        var refusal = assertThrows(StoreRefusal.class, () -> check.check(link),
                "a symbolic link is refused");

        assertAll(
                () -> assertEquals(Outcome.ENROLMENT_INSECURE, refusal.outcome(),
                        "the outcome is enrolment_insecure"),
                () -> assertEquals(link, refusal.file(),
                        "the refusal names the symbolic link"),
                () -> assertTrue(refusal.getMessage().contains(EnrolmentFileCheck.SYMBOLIC_LINK),
                        "the reason is the symbolic link"));
    }

    @Test
    @DisplayName("a file owned by another user than the expected one is refused as a foreign owner")
    void foreignOwner() throws Exception {
        mode(OWNER_ONLY);
        var foreignCheck = new EnrolmentFileCheck(foreignUser);

        var refusal = assertThrows(StoreRefusal.class, () -> foreignCheck.check(file),
                "a foreign owner is refused");

        assertAll(
                () -> assertEquals(Outcome.ENROLMENT_INSECURE, refusal.outcome(),
                        "the outcome is enrolment_insecure"),
                () -> assertTrue(refusal.getMessage().contains("foreign owner " + USER),
                        "the refusal names the foreign owner"));
    }

    @Test
    @DisplayName("a file that does not exist cannot be checked")
    void missingFile() {
        var missing = directory.resolve(absentName);

        assertThrows(UncheckedIOException.class, () -> check.check(missing),
                "a missing file cannot be checked");
    }

    @Test
    @DisplayName("a check without the expected user is refused")
    void missingUser() {
        assertThrows(NullPointerException.class, () -> new EnrolmentFileCheck(null),
                "a missing user is refused");
    }

    /**
     * The no-follow snapshot: the checks and the read are bound to one open of the file, and the bytes of a link
     * target, of an insecure file or of a file that changed while it was read are never handed out.
     */
    @Nested
    @DisplayName("snapshot")
    class Snapshot {

        private static final byte[] BYTES = CONTENT.getBytes(StandardCharsets.UTF_8);

        private static final Runnable NOTHING = () -> {
            // the seam changes nothing
        };

        @ParameterizedTest(name = "mode {0} is read in full")
        @ValueSource(strings = {OWNER_ONLY, READ_ONLY})
        @DisplayName("a file that passes the checks is read in full")
        void aPassingFileIsReadInFull(String permissions) throws Exception {
            mode(permissions);

            var snapshot = check.snapshot(file);

            assertAll(
                    () -> assertTrue(snapshot.violation().isEmpty(), "the snapshot reports no violation"),
                    () -> assertArrayEquals(BYTES, snapshot.content().orElseThrow(),
                            "the snapshot carries the file bytes"),
                    () -> assertFalse(snapshot.isAbsent(), "the snapshot is not an absent one"));
        }

        @Test
        @DisplayName("a file that does not exist is an absent snapshot, not an exception")
        void anAbsentFileIsAnAbsentSnapshotNotAnException() {
            var missing = directory.resolve(absentName);

            var snapshot = check.snapshot(missing);

            assertAll(
                    () -> assertTrue(snapshot.violation().isEmpty(), "an absent file has no violation"),
                    () -> assertTrue(snapshot.content().isEmpty(), "an absent file has no content"),
                    () -> assertTrue(snapshot.isAbsent(), "an absent file is an absent snapshot"),
                    () -> assertThrows(UncheckedIOException.class, () -> check.check(missing),
                            "checking an absent file is an I/O failure"));
        }

        @ParameterizedTest(name = "a link whose target exists: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("a symbolic link is refused without reading its target")
        void aSymbolicLinkIsRefusedWithoutReadingItsTarget(boolean targetExists) throws Exception {
            mode(OWNER_ONLY);
            var target = targetExists ? file : directory.resolve(danglingName);
            var link = Files.createSymbolicLink(directory.resolve(linkName), target);

            var snapshot = check.snapshot(link);

            assertAll(
                    () -> assertEquals(EnrolmentFileCheck.SYMBOLIC_LINK, snapshot.violation().orElseThrow(),
                            "the link is the reported violation"),
                    () -> assertTrue(snapshot.content().isEmpty(), "a refused link yields no content"),
                    () -> assertFalse(snapshot.isAbsent(), "a refused link is not an absent one"));
        }

        @ParameterizedTest(name = "mode {0}, expected owner {1}")
        @CsvSource({"rw-r--r--, ", "rwx------, ", "rw-------, someone-else"})
        @DisplayName("a broader mode or a foreign owner is refused with the reason of the violation")
        void aBroaderModeOrAForeignOwnerIsRefusedWithTheReasonOfViolation(String permissions, String owner)
                throws Exception {
            mode(permissions);
            var ownerCheck = new EnrolmentFileCheck(owner == null ? USER : owner);
            var expected = ownerCheck.violation(file).orElseThrow();

            var snapshot = ownerCheck.snapshot(file);

            assertAll(
                    () -> assertEquals(expected, snapshot.violation().orElseThrow(),
                            "the violation is the expected reason"),
                    () -> assertTrue(snapshot.content().isEmpty(), "a refused file yields no content"));
        }

        @Test
        @DisplayName("a file that cannot be opened for another reason than a link or its removal is an I/O failure")
        void anUnreadableFileIsAnIoFailure() throws Exception {
            Assumptions.assumeFalse("root".equals(USER), "root reads a file of mode 0000");
            mode("---------");

            var failure = assertThrows(UncheckedIOException.class, () -> check.snapshot(file),
                    "an unreadable file is an I/O failure");

            assertTrue(failure.getMessage().contains(file.toString()), "the I/O failure names the unreadable file");
        }

        @Test
        @DisplayName("a file replaced atomically while it was read is refused")
        void aFileReplacedWhileItWasReadIsRefused() throws Exception {
            mode(OWNER_ONLY);
            var other = writeOwnerOnly(otherName, otherContent);

            var snapshot = check.snapshot(file, () -> replace(other));

            assertAll(
                    () -> assertEquals(EnrolmentFileCheck.CHANGED_WHILE_READ, snapshot.violation().orElseThrow(),
                            "a replaced file is refused as changed"),
                    () -> assertTrue(snapshot.content().isEmpty(), "a replaced file yields no content"));
        }

        @Test
        @DisplayName("a file replaced by a symbolic link while it was read is refused")
        void aFileReplacedByALinkWhileItWasReadIsRefused() throws Exception {
            mode(OWNER_ONLY);
            var valid = writeOwnerOnly(validName, CONTENT);
            var link = Files.createSymbolicLink(directory.resolve(swapName), valid);

            var snapshot = check.snapshot(file, () -> replace(link));

            assertAll(
                    () -> assertTrue(snapshot.violation().isPresent(), "a swapped link is a violation"),
                    () -> assertTrue(snapshot.content().isEmpty(), "a swapped link yields no content"));
        }

        @Test
        @DisplayName("a mode loosened while the file was read is refused with the ordinary reason")
        void aModeLoosenedWhileItWasReadIsRefused() throws Exception {
            mode(OWNER_ONLY);

            var snapshot = check.snapshot(file, () -> loosen(file));

            assertAll(
                    () -> assertEquals("mode 0666 broader than 0600", snapshot.violation().orElseThrow(),
                            "a loosened mode is named as found"),
                    () -> assertTrue(snapshot.content().isEmpty(), "a loosened mode yields no content"));
        }

        @Test
        @DisplayName("a seam that changes nothing returns the content")
        void aSeamThatChangesNothingReturnsTheContent() throws Exception {
            mode(OWNER_ONLY);

            var snapshot = check.snapshot(file, NOTHING);

            assertAll(
                    () -> assertTrue(snapshot.violation().isEmpty(), "the unchanged file has no violation"),
                    () -> assertArrayEquals(BYTES, snapshot.content().orElseThrow(),
                            "the unchanged file is read in full"));
        }

        @Test
        @DisplayName("the seam runs once for a present file and never for an absent or a refused one")
        void theSeamRunsOncePerReadFile() throws Exception {
            mode(OWNER_ONLY);
            var runs = new AtomicInteger();
            Runnable counting = runs::incrementAndGet;
            check.snapshot(file, counting);
            var afterRead = runs.get();
            check.snapshot(directory.resolve(absentName), counting);
            mode(WORLD_WRITABLE);
            check.snapshot(file, counting);

            assertAll(
                    () -> assertEquals(1, afterRead, "the seam runs once for a present file"),
                    () -> assertEquals(1, runs.get(), "the seam runs once in total"));
        }

        private Path writeOwnerOnly(String name, String content) throws IOException {
            var written = Files.writeString(directory.resolve(name), content);
            Files.setPosixFilePermissions(written, PosixFilePermissions.fromString(OWNER_ONLY));
            return written;
        }

        private void replace(Path replacement) {
            try {
                Files.move(replacement, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private static void loosen(Path target) {
            try {
                Files.setPosixFilePermissions(target, PosixFilePermissions.fromString(WORLD_WRITABLE));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
