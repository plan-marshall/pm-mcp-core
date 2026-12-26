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

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StrictJson;

/**
 * Reads and writes {@code epics/<epic_id>/kit.json} (PM-SKILL-6; Store Schemas § Operator Local Configuration,
 * {@code kit}): the shape of the project's {@code kit} beside the document's own members, so the rules of the value have
 * one home, {@link ProjectKit#from}.
 *
 * @since 0.1
 */
@UtilityClass
class EpicSelectionCodec {

    /** The format version of the selection. */
    static final int FORMAT_VERSION = 1;

    private static final String FIELD_REVISION = "revision";

    /**
     * What the document holds.
     *
     * @param kit      the epic's selection, or {@code null} for an epic without a document
     * @param revision the document's revision
     */
    record Document(@Nullable ProjectKit kit, long revision) {

        /** @return the document of an epic that made no choice */
        static Document absent() {
            return new Document(null, 0L);
        }
    }

    /**
     * @param file     the document's file, named by a refusal
     * @param document the document, UTF-8 encoded
     * @return what the document holds
     * @throws StoreRefusal if the document declares another format version, is unreadable or breaks a rule of the value
     */
    static Document read(Path file, byte[] document) {
        StrictJson.requireCurrentVersion(file, document, FORMAT_VERSION);
        try {
            var members = new LinkedHashMap<>(JsonDocument.parse(document, String.valueOf(file.getFileName())).members());
            members.remove(StrictJson.FIELD_FORMAT_VERSION);
            var revision = Optional.ofNullable(members.remove(FIELD_REVISION)).filter(JsonNode::isInteger)
                    .map(node -> node.integerValue().orElseThrow()).filter(value -> value >= 0)
                    .orElseThrow(() -> new IllegalArgumentException("'revision' is not an integer of at least 0"));
            var kit = ProjectKit.from(JsonNode.object(members));
            if (!members.keySet().equals(kit.toNode().members().keySet())) {
                throw new IllegalArgumentException("a member of the selection is missing");
            }
            return new Document(kit, revision);
        } catch (ProfileRefusal | IllegalArgumentException e) {
            throw StoreRefusal.unreadable(file, FORMAT_VERSION, String.valueOf(e.getMessage()), e);
        }
    }

    /**
     * @param document a selection
     * @return the document, UTF-8 encoded
     */
    static byte[] write(Document document) {
        var kit = Objects.requireNonNull(document.kit(), "kit");
        var members = new LinkedHashMap<>(kit.toNode().members());
        members.put(StrictJson.FIELD_FORMAT_VERSION, JsonNode.integer(FORMAT_VERSION));
        members.put(FIELD_REVISION, JsonNode.integer(document.revision()));
        return CanonicalJson.write(JsonNode.object(members)).getBytes(UTF_8);
    }
}
