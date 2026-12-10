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
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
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
// The contract of this class is the script bodies, the relative paths and the checkout layout; the snapshot's project
// id and grant instant are chosen for their shape.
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

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should refuse a FIFO before it is opened")
    void refusesAFifo() throws Exception {
        Files.createDirectories(checkout.resolve("scripts"));
        var fifo = checkout.resolve("scripts/fifo.sh");
        assumeTrue(createFifo(fifo), "the platform must offer mkfifo for the fixture");
        var paths = List.of("scripts/fifo.sh");

        var refusal = assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> CheckoutScripts.digest(checkout, paths),
                        "A FIFO is refused as a consent script"),
                "The FIFO must be refused without opening it");

        assertTrue(refusal.getMessage().contains("scripts/fifo.sh"), "The refusal names the FIFO");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("Should refuse a device before it is opened")
    void refusesADevice() {
        var device = Path.of("/dev/null");
        assumeTrue(Files.exists(device, LinkOption.NOFOLLOW_LINKS), "the platform must carry /dev/null");
        var parent = device.getParent();
        var paths = List.of(device.getFileName().toString());

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> CheckoutScripts.digest(parent, paths),
                "A device is refused as a consent script");

        assertTrue(refusal.getMessage().contains("is a regular file"), "The refusal says no regular file");
    }

    @Test
    @DisplayName("Should refuse a name the handle offers no attribute view for")
    void refusesANameWithoutAnAttributeView() {
        var name = Path.of("run.sh");
        var directory = directoryHandle();
        expect(directory.getFileAttributeView(name, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS))
                .andReturn(null);
        replay(directory);

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> CheckoutScripts.requireRegularFile(directory, name, name),
                "A name without an attribute view is refused");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("is a regular file"),
                        "The refusal says no regular file"),
                () -> verify(directory));
    }

    @Test
    @DisplayName("Should refuse a name whose type changed after the open")
    void refusesATypeChangeAfterTheOpen() throws Exception {
        var name = Path.of("run.sh");
        BasicFileAttributes attributes = createMock(BasicFileAttributes.class);
        BasicFileAttributeView view = createMock(BasicFileAttributeView.class);
        SeekableByteChannel channel = createMock(SeekableByteChannel.class);
        var directory = directoryHandle();
        expect(attributes.isRegularFile()).andReturn(true).anyTimes();
        expect(view.readAttributes()).andReturn(attributes).anyTimes();
        expect(directory.getFileAttributeView(name, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS))
                .andReturn(view).andReturn(null);
        expect(directory.newByteChannel(name, Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)))
                .andReturn(channel);
        expect(channel.read(anyObject(ByteBuffer.class))).andReturn(-1).anyTimes();
        channel.close();
        expectLastCall().anyTimes();
        replay(attributes, view, channel, directory);

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> CheckoutScripts.digest(directory, name, name),
                "A name whose type changed after the open is refused");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("is a regular file"),
                        "The refusal says no regular file"),
                () -> verify(attributes, view, channel, directory));
    }

    /** Makes a FIFO with the platform's {@code mkfifo}; plain Java has no API that creates one. */
    private static boolean createFifo(Path fifo) throws InterruptedException {
        try {
            var process = new ProcessBuilder("mkfifo", fifo.toString()).redirectErrorStream(true).start();
            try {
                return process.waitFor() == 0 && Files.exists(fifo, LinkOption.NOFOLLOW_LINKS);
            } finally {
                process.destroy();
            }
        } catch (IOException _) {
            return false;
        }
    }

    // EasyMock needs the raw interface; the handle is used as a SecureDirectoryStream<Path> and never escapes.
    @SuppressWarnings("unchecked")
    private static SecureDirectoryStream<Path> directoryHandle() {
        return createMock(SecureDirectoryStream.class);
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
