/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;

/**
 * Reads and writes the {@code kit} member of a project's {@code local-config.json} (Store Schemas § Operator Local
 * Configuration, {@code kit}). Every other member of the operator's document is left to its own reader and keeps its
 * exact bytes on a write; the document's {@code revision} is incremented by one.
 *
 * @since 0.1
 */
@UtilityClass
class ProjectKitCodec {

    private static final String FIELD_REVISION = "revision";
    private static final String FIELD_KIT = "kit";

    /**
     * What the document records.
     *
     * @param revision the document's revision
     * @param kit      the project's kit, or {@code null} where the document records none
     */
    record Document(long revision, @Nullable ProjectKit kit) {
    }

    /**
     * @param file     the document's file, named by a refusal
     * @param document the document, UTF-8 encoded
     * @return the revision and the kit
     * @throws StoreRefusal if the document declares another format version, is unreadable or holds a kit that breaks a
     *                      rule of {@link ProjectKit#from(JsonNode)}
     */
    static Document read(Path file, byte[] document) {
        StrictJson.requireCurrentVersion(file, document, ProjectKitStore.FORMAT_VERSION);
        try {
            var root = JsonDocument.parse(document, String.valueOf(file.getFileName()));
            var revision = root.member(FIELD_REVISION).filter(JsonNode::isInteger)
                    .map(node -> node.integerValue().orElseThrow()).filter(value -> value >= 0)
                    .orElseThrow(() -> new IllegalArgumentException("'revision' is not an integer of at least 0"));
            return new Document(revision, root.member(FIELD_KIT).map(ProjectKit::from).orElse(null));
        } catch (ProfileRefusal | IllegalArgumentException e) {
            throw StoreRefusal.unreadable(file, ProjectKitStore.FORMAT_VERSION, String.valueOf(e.getMessage()), e);
        }
    }

    /**
     * @param file     the document's file, named by a refusal
     * @param document the document, UTF-8 encoded
     * @param kit      the kit to write
     * @return the document with the kit and the next revision, UTF-8 encoded
     * @throws StoreRefusal if the document is refused by {@link #read} or its revision cannot be incremented
     */
    static byte[] write(Path file, byte[] document, ProjectKit kit) {
        var revision = read(file, document).revision();
        if (revision == Long.MAX_VALUE) {
            throw StoreRefusal.unreadable(file, ProjectKitStore.FORMAT_VERSION,
                    "'revision' cannot be incremented: " + revision, null);
        }
        return LocalConfigSplice.replace(new String(document, StandardCharsets.UTF_8), revision + 1, FIELD_KIT,
                CanonicalJson.write(kit.toNode())).getBytes(StandardCharsets.UTF_8);
    }
}
