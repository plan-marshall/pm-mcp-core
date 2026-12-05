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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The digests a {@code run_checkout_scripts} consent is keyed by (Store Schemas § Consent Before Acting): every script
 * the state would run is digested from the checkout at its repository-relative path, and a script that leaves the
 * checkout, repeats another, or is no regular file is refused rather than digested.
 */
// Every datum in this class is a contract: the script bodies, the relative paths and the checkout layout are the subject.
@DisplayName("Checkout script digests")
class CheckoutScriptsTest {

    @TempDir
    Path checkout;

    @Test
    @DisplayName("Should digest every named script in the order of the state")
    void digestsEachNamedScript() throws Exception {
        var first = "#!/bin/sh\necho first\n".getBytes(UTF_8);
        var second = "#!/bin/sh\necho second\n".getBytes(UTF_8);
        Files.createDirectories(checkout.resolve("scripts"));
        Files.write(checkout.resolve("scripts/first.sh"), first);
        Files.write(checkout.resolve("scripts/second.sh"), second);

        var digests = CheckoutScripts.digest(checkout, List.of("scripts/second.sh", "scripts/first.sh"));

        assertAll(
                () -> assertEquals(2, digests.size(), "Both named scripts are digested"),
                () -> assertEquals("scripts/second.sh", digests.getFirst().path(), "The state's order is kept"),
                () -> assertEquals(sha256(second), digests.getFirst().sha256(), "A digest is the file's SHA-256"),
                () -> assertEquals(sha256(first), digests.getLast().sha256(), "Each script gets its own digest"));
    }

    @Test
    @DisplayName("Should digest a script named with a redundant relative prefix")
    void normalizesTheRelativePath() throws Exception {
        Files.write(checkout.resolve("run.sh"), "#!/bin/sh\n".getBytes(UTF_8));

        var digests = CheckoutScripts.digest(checkout, List.of("./run.sh"));

        assertEquals("run.sh", digests.getFirst().path(), "The stored path is the normalized one");
    }

    @Test
    @DisplayName("Should refuse a path that leaves the checkout or is absolute")
    void refusesAPathOutsideTheCheckout() {
        var parentRelative = List.of("../outside.sh");
        var absolute = List.of(checkout.resolve("outside.sh").toString());
        var checkoutItself = List.of(".");

        assertAll(
                () -> assertRefused(parentRelative, "A parent-relative script is refused"),
                () -> assertRefused(absolute, "An absolute script path is refused"),
                () -> assertRefused(checkoutItself, "The checkout itself is no script"));
    }

    static Stream<Arguments> nonRegularPaths() {
        return Stream.of(
                Arguments.of(List.of("scripts/absent.sh"), "An absent script is refused"),
                Arguments.of(List.of("scripts"), "A directory is refused as a script"),
                Arguments.of(List.of("absent/run.sh"), "An absent intermediate directory is refused"),
                Arguments.of(List.of("plain.sh/child.sh"), "A file used as a directory is refused"));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("nonRegularPaths")
    @DisplayName("Should refuse a path that names no regular file")
    void refusesWhatIsNoRegularFile(List<String> paths, String message) throws Exception {
        Files.createDirectories(checkout.resolve("scripts"));
        Files.writeString(checkout.resolve("plain.sh"), "#!/bin/sh\n", UTF_8);

        assertRefused(paths, message);
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should refuse a symbolic link rather than follow it")
    void refusesASymbolicLink() throws Exception {
        Files.write(checkout.resolve("real.sh"), "#!/bin/sh\n".getBytes(UTF_8));
        Files.createSymbolicLink(checkout.resolve("link.sh"), checkout.resolve("real.sh"));
        var link = List.of("link.sh");

        assertRefused(link, "A symbolic link is refused as a consent script");
    }

    @Test
    @DisplayName("Should refuse the same script named twice")
    void refusesADuplicatePath() throws Exception {
        Files.write(checkout.resolve("run.sh"), "#!/bin/sh\n".getBytes(UTF_8));
        var twice = List.of("run.sh", "./run.sh");

        assertRefused(twice, "A consent names each script once");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should refuse a symbolic link in a parent directory of the script")
    void refusesASymbolicParent() throws Exception {
        var outside = Files.createDirectory(checkout.resolve("outside"));
        Files.write(outside.resolve("run.sh"), "#!/bin/sh\n".getBytes(UTF_8));
        Files.createSymbolicLink(checkout.resolve("linked"), outside);
        var throughLink = List.of("linked/run.sh");

        assertRefused(throughLink, "A parent directory that is a symbolic link is refused");
    }

    @Test
    @DisplayName("Should not pass a remembered consent that lacks an added script")
    void remembersOnlyTheListedDigests() {
        var first = new ConsentScript("scripts/first.sh", sha256("first".getBytes(UTF_8)));
        var added = new ConsentScript("scripts/added.sh", sha256("added".getBytes(UTF_8)));
        var snapshot = new ConsentStore.Snapshot(List.of(Consent.checkoutScripts("my-project", List.of(first),
                Instant.parse("2026-11-18T00:00:00Z"), Consent.Channel.CLI, null)), 1);

        assertAll(
                () -> assertTrue(snapshot.isRemembered(ConsentKind.RUN_CHECKOUT_SCRIPTS, "my-project",
                        List.of(first)), "The remembered list passes the scripts it covers"),
                () -> assertFalse(snapshot.isRemembered(ConsentKind.RUN_CHECKOUT_SCRIPTS, "my-project",
                        List.of(first, added)), "An added script asks again"));
    }

    private void assertRefused(List<String> paths, String message) {
        assertThrows(IllegalArgumentException.class, () -> CheckoutScripts.digest(checkout, paths), message);
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JVM carries SHA-256", e);
        }
    }
}
