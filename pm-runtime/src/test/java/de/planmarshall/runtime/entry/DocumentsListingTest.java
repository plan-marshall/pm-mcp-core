/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.entry;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.entry.DocumentsCheck.Root;
import de.planmarshall.runtime.entry.DocumentsCheck.Roots;
import de.planmarshall.runtime.entry.DocumentsListing.Entry;
import de.planmarshall.runtime.entry.DocumentsListing.Listed;
import de.planmarshall.runtime.entry.DocumentsListing.Refused;
import de.planmarshall.runtime.entry.LoopbackOnly.Origin;

/**
 * The listing of files the web app picks documents from (State Catalogue § Documents as a Source): loopback-only for
 * the checkout as for the home directory, confined to its root, directories first. The refusal codes are the wire
 * contract; the names of the files and directories carry a fixed first letter, which fixes their order, and a
 * generated word; the contents are generated.
 */
@EnableGeneratorController
@DisplayName("Documents listing")
class DocumentsListingTest {

    @TempDir
    Path temp;

    private Path checkout;
    private Path home;
    private Path elsewhere;
    private Roots roots;

    @BeforeEach
    void createRoots() throws IOException {
        checkout = Files.createDirectory(temp.resolve("checkout"));
        home = Files.createDirectory(temp.resolve("home"));
        elsewhere = Files.createDirectory(temp.resolve("elsewhere"));
        roots = new Roots(checkout, home);
    }

    /** @return a name that sorts by its fixture prefix and is otherwise generated */
    private static String name(String prefix) {
        return prefix + "-" + CoreGenerators.lowerCaseWords(4, 10).next();
    }

    private static byte[] content() {
        return Generators.letterStrings(1, 200).next().getBytes(UTF_8);
    }

    private Path base(Root root) {
        return root == Root.CHECKOUT ? checkout : home;
    }

    @ParameterizedTest(name = "the listing of the root {0} is refused from the network")
    @EnumSource(Root.class)
    @DisplayName("a device on the network is refused loopback_only, for the checkout as for home")
    void refusedFromTheNetwork(Root root) throws Exception {
        Files.write(base(root).resolve(name("a")), content());

        assertEquals(new Refused("loopback_only"), DocumentsListing.list(roots, root, "", Origin.NETWORK_DEVICE),
                "a network device is refused the listing");
    }

    @ParameterizedTest(name = "the listing is answered for the origin {0}")
    @EnumSource(value = Origin.class, names = {"TERMINAL_CLIENT", "LOOPBACK_LISTENER"})
    @DisplayName("this machine is listed the directory: directories first, by name, files with their size")
    void listedOnThisMachine(Origin origin) throws Exception {
        var laterDirectory = name("y");
        var earlierDirectory = name("x");
        var laterFile = name("b");
        var earlierFile = name("a");
        var laterContent = content();
        var earlierContent = content();
        Files.createDirectory(checkout.resolve(laterDirectory));
        Files.createDirectory(checkout.resolve(earlierDirectory));
        Files.write(checkout.resolve(laterFile), laterContent);
        Files.write(checkout.resolve(earlierFile), earlierContent);

        var listing = DocumentsListing.list(roots, Root.CHECKOUT, "", origin);

        assertEquals(new Listed(List.of(new Entry(earlierDirectory, true, 0), new Entry(laterDirectory, true, 0),
                        new Entry(earlierFile, false, earlierContent.length),
                        new Entry(laterFile, false, laterContent.length))), listing,
                "directories come first, each group by name");
    }

    @Test
    @DisplayName("a directory below the home root is listed by its path below the root")
    void listedBelowHome() throws Exception {
        var directory = name("d");
        var nested = name("n");
        var file = name("f");
        var bytes = content();
        Files.createDirectories(home.resolve(directory).resolve(nested));
        Files.write(home.resolve(directory).resolve(nested).resolve(file), bytes);

        var listing = DocumentsListing.list(roots, Root.HOME, directory + "/" + nested, Origin.LOOPBACK_LISTENER);

        assertEquals(new Listed(List.of(new Entry(file, false, bytes.length))), listing,
                "the nested directory of home lists its file");
    }

    @Test
    @DisplayName("a path that leaves the root with .. is refused outside_allowed")
    void parentSegmentLeavesTheRoot() throws Exception {
        Files.write(elsewhere.resolve(name("a")), content());

        assertEquals(new Refused("outside_allowed"),
                DocumentsListing.list(roots, Root.CHECKOUT, "../elsewhere", Origin.TERMINAL_CLIENT),
                "a path that leaves the root is refused");
    }

    @Test
    @DisplayName("a directory that does not exist is refused not_found")
    void missingDirectory() {
        assertEquals(new Refused("not_found"),
                DocumentsListing.list(roots, Root.CHECKOUT, name("m"), Origin.TERMINAL_CLIENT),
                "a missing directory is refused not found");
    }

    @Test
    @DisplayName("a linked directory inside the root whose target is outside is refused outside_allowed")
    void linkedDirectoryLeavesTheRoot() throws Exception {
        var link = name("l");
        Files.write(elsewhere.resolve(name("a")), content());
        Files.createSymbolicLink(checkout.resolve(link), elsewhere);

        assertEquals(new Refused("outside_allowed"),
                DocumentsListing.list(roots, Root.CHECKOUT, link, Origin.LOOPBACK_LISTENER),
                "a link cannot lead a listing out of the root");
    }

    @Test
    @DisplayName("a link whose target leaves the root is not listed; a link that stays inside is")
    void linkEntryThatLeavesTheRootIsNotListed() throws Exception {
        var file = name("a");
        var inside = name("b");
        var outside = name("c");
        var outsideDirectory = name("d");
        var bytes = content();
        var target = Files.write(elsewhere.resolve(name("t")), content());
        Files.write(checkout.resolve(file), bytes);
        Files.createSymbolicLink(checkout.resolve(inside), checkout.resolve(file));
        Files.createSymbolicLink(checkout.resolve(outside), target);
        Files.createSymbolicLink(checkout.resolve(outsideDirectory), elsewhere);

        var listing = assertInstanceOf(Listed.class,
                DocumentsListing.list(roots, Root.CHECKOUT, "", Origin.TERMINAL_CLIENT),
                "the root of the checkout is listed");

        assertEquals(List.of(new Entry(file, false, bytes.length), new Entry(inside, false, bytes.length)),
                listing.entries(), "only entries that stay inside the root are listed");
    }
}
