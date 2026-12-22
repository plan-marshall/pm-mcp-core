/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.runtime.lock.FileLockManager;

/** The transaction both kit stores share: nothing is written that the same store could not read again. */
@EnableGeneratorController
@DisplayName("Kit document file")
class KitDocumentFileTest {

    @TempDir
    Path base;

    @Test
    @DisplayName("a document that could not be read back is refused and leaves the file as it is")
    void unreadableDocument() {
        var kept = KitItemFixtures.word();
        var unreadable = kept + "!";
        var format = new KitDocumentFile.Format<String>((_, bytes) -> {
            var text = new String(bytes, UTF_8);
            if (text.equals(unreadable)) {
                throw KitRefusal.item("the document is broken");
            }
            return text;
        }, text -> text.getBytes(UTF_8), String::length);
        var storeFile = KitDocumentFile.file(base, "sample.json");
        var file = new KitDocumentFile<>(storeFile, new FileLockManager(_ -> {
        }), format, "");
        file.change(0L, _ -> kept);

        var revision = kept.length();
        var refusal = assertThrows(KitRefusal.class, () -> file.change(revision, _ -> unreadable),
                "an unreadable document should be refused");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("broken"), "the reader's refusal is passed on"),
                () -> assertEquals(kept, Files.readString(storeFile.store()), "the last document is still there"));
    }
}
