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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.domain.BoundedDocumentRead.Document;
import de.planmarshall.core.domain.BoundedDocumentRead.Oversized;
import de.planmarshall.core.domain.BoundedDocumentRead.Unreadable;

/**
 * {@link BoundedDocumentRead} is the one confined, size-bounded document read of the cross-reference resolvers: it
 * reads a document within the 1 MiB limit, refuses one byte over the limit without reading it whole, and reports an
 * unreadable or non-UTF-8 document or one outside the root as unreadable.
 */
@EnableGeneratorController
@DisplayName("Bounded document read")
class BoundedDocumentReadTest {

    @Nested
    @DisplayName("the size bound")
    class Bound {

        @Test
        @DisplayName("reads a document within the limit")
        void readsWithinLimit(@TempDir Path root) throws IOException {
            var file = root.resolve("guide.md");
            var text = "# Guide\n";
            Files.writeString(file, text, UTF_8);

            var outcome = BoundedDocumentRead.read(root, file);

            assertEquals(text, assertInstanceOf(Document.class, outcome).text(),
                    "A document within the limit is read whole");
        }

        @Test
        @DisplayName("refuses a document one byte over the limit without decoding it")
        void refusesOneByteOverTheLimit(@TempDir Path root) throws IOException {
            var file = root.resolve("oversized.md");
            var bytes = new byte[BoundedDocumentRead.MAX_BYTES + 1];
            Arrays.fill(bytes, (byte) 0xFF);
            Files.write(file, bytes);

            var outcome = BoundedDocumentRead.read(root, file);

            assertAll("The oversized document",
                    () -> assertInstanceOf(Oversized.class, outcome,
                            "One byte over the limit is refused as oversized"),
                    () -> assertEquals(BoundedDocumentRead.MAX_BYTES,
                            assertInstanceOf(Oversized.class, outcome).limitBytes(),
                            "The refusal names the limit"));
        }
    }

    @Nested
    @DisplayName("unreadable documents")
    class UnreadableDocuments {

        @Test
        @DisplayName("reports a non-UTF-8 document as unreadable")
        void nonUtf8IsUnreadable(@TempDir Path root) throws IOException {
            var file = root.resolve("broken.md");
            Files.write(file, new byte[] { (byte) 0xFF, (byte) 0xFE, 0x00 });

            var outcome = BoundedDocumentRead.read(root, file);

            assertInstanceOf(Unreadable.class, outcome, "A non-UTF-8 document is unreadable");
        }

        @Test
        @DisplayName("reports a document outside the root as unreadable")
        void outsideRootIsUnreadable(@TempDir Path base) throws IOException {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            var outside = base.resolve("outside.md");
            Files.writeString(outside, "# Outside\n", UTF_8);

            var outcome = BoundedDocumentRead.read(root, outside);

            assertInstanceOf(Unreadable.class, outcome, "A document outside the root is refused");
        }
    }
}
