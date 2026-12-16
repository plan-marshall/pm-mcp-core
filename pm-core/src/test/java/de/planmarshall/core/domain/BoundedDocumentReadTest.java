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
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.InputStream;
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
import de.planmarshall.core.testing.generators.CoreGenerators;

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
        void readsWithinLimit(@TempDir Path root) throws Exception {
            var file = root.resolve(CoreGenerators.lowerCaseWords(1, 3).next() + ".md");
            var text = "# " + CoreGenerators.lowerCaseWords(1, 3).next() + "\n";
            Files.writeString(file, text, UTF_8);

            var outcome = BoundedDocumentRead.read(root, file);
            var document = assertInstanceOf(Document.class, outcome, "A document within the limit is read");

            assertEquals(text, document.text(), "A document within the limit is read whole");
        }

        @Test
        @DisplayName("refuses a document one byte over the limit without decoding it")
        void refusesOneByteOverTheLimit(@TempDir Path root) throws Exception {
            var file = root.resolve("oversized.md");
            var bytes = new byte[BoundedDocumentRead.MAX_BYTES + 1];
            Arrays.fill(bytes, (byte) 0xFF);
            Files.write(file, bytes);

            var outcome = BoundedDocumentRead.read(root, file);
            var oversized = assertInstanceOf(Oversized.class, outcome, "One byte over the limit is refused");

            assertAll("The oversized document",
                    () -> assertEquals(BoundedDocumentRead.MAX_BYTES, oversized.limitBytes(),
                            "The refusal names the limit"));
        }

        @Test
        @DisplayName("refuses a stream longer than the size the path reported")
        void streamLongerThanReportedSizeIsOversized(@TempDir Path root) throws Exception {
            var file = root.resolve(CoreGenerators.lowerCaseWords(1, 3).next() + ".md");
            Files.writeString(file, CoreGenerators.lowerCaseWords(1, 3).next(), UTF_8);
            InputStream stream = createMock(InputStream.class);
            expect(stream.readNBytes(BoundedDocumentRead.MAX_BYTES + 1))
                    .andReturn(new byte[BoundedDocumentRead.MAX_BYTES + 1]);
            stream.close();
            expectLastCall();
            replay(stream);

            var outcome = BoundedDocumentRead.read(root, file, path -> stream);

            var oversized = assertInstanceOf(Oversized.class, outcome, "The longer stream is refused as oversized");
            assertAll("The oversized stream",
                    () -> assertEquals(BoundedDocumentRead.MAX_BYTES, oversized.limitBytes(),
                            "The refusal names the read limit"));
            verify(stream);
        }
    }

    @Nested
    @DisplayName("unreadable documents")
    class UnreadableDocuments {

        @Test
        @DisplayName("reports a non-UTF-8 document as unreadable")
        void nonUtf8IsUnreadable(@TempDir Path root) throws Exception {
            var file = root.resolve("broken.md");
            Files.write(file, new byte[]{(byte) 0xFF, (byte) 0xFE, 0x00});

            var outcome = BoundedDocumentRead.read(root, file);

            assertInstanceOf(Unreadable.class, outcome, "A non-UTF-8 document is unreadable");
        }

        @Test
        @DisplayName("reports a document outside the root as unreadable")
        void outsideRootIsUnreadable(@TempDir Path base) throws Exception {
            var root = base.resolve("repo");
            Files.createDirectories(root);
            var outside = base.resolve("outside.md");
            Files.writeString(outside, "# Outside\n", UTF_8);

            var outcome = BoundedDocumentRead.read(root, outside);

            assertInstanceOf(Unreadable.class, outcome, "A document outside the root is refused");
        }
    }
}
