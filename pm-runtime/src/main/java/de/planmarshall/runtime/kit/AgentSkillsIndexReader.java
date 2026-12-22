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

import static de.planmarshall.runtime.kit.KitImportJson.invalid;
import static de.planmarshall.runtime.kit.KitImportJson.optionalText;
import static de.planmarshall.runtime.kit.KitImportJson.sourceInvalid;
import static de.planmarshall.runtime.kit.KitImportJson.text;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.role.corpus.JsonValue.JsonObject;

/**
 * Reads an agent-skills index, version 0.2.0 (Kits § Import Formats): an entry with a SHA-256 becomes a request for its
 * archive or its single file. The index announces no releases, so the source states that it has no release URL.
 *
 * @since 0.1
 */
@UtilityClass
class AgentSkillsIndexReader {

    private static final String SCHEMA = "https://schemas.agentskills.io/discovery/0.2.0/schema.json";
    private static final String FIELD_DIGEST = "digest";
    private static final String FIELD_TYPE = "type";
    private static final String FIELD_URL = "url";
    private static final String DIGEST_PREFIX = "sha256:";

    static List<KitImport.Entry> read(URI index, byte[] document) {
        if (!KitGrammar.isHttpsUrl(index)) {
            throw sourceInvalid("the address of the index is not HTTPS");
        }
        var content = KitImportJson.document(document);
        if (!SCHEMA.equals(text(content, "$schema"))) {
            throw invalid("the index is not of version 0.2.0");
        }
        var names = new HashSet<String>();
        var entries = new ArrayList<KitImport.Entry>();
        for (var element : KitImportJson.elements(content, "skills")) {
            var entry = KitImportJson.object(element, "an element of 'skills'");
            var name = text(entry, "name");
            if (!names.add(name)) {
                throw invalid("the index names a skill twice");
            }
            entries.add(KitImportJson.entry(name, () -> source(index, entry)));
        }
        return entries;
    }

    private static KitSource source(URI index, JsonObject entry) {
        KitImportJson.requireTexts(entry, FIELD_DIGEST, FIELD_TYPE, FIELD_URL);
        var digest = optionalText(entry, FIELD_DIGEST).orElseThrow(() -> KitImportJson.pinMissing(FIELD_DIGEST));
        var kind = switch (text(entry, FIELD_TYPE)) {
            case "archive" -> KitSourceKind.ARCHIVE;
            case "skill-md" -> KitSourceKind.RELEASE_ASSET;
            default -> throw KitImportJson.typeUnsupported();
        };
        if (!digest.startsWith(DIGEST_PREFIX)) {
            throw KitRefusal.of(KitRefusal.Reason.PIN_INVALID, "'%s' is no SHA-256".formatted(FIELD_DIGEST));
        }
        return new KitSource(kind, location(index, text(entry, FIELD_URL)), null,
                KitImportJson.pin(digest.substring(DIGEST_PREFIX.length())), KitReleaseUrl.none());
    }

    private static String location(URI index, String url) {
        try {
            return index.resolve(url).toString();
        } catch (IllegalArgumentException _) {
            throw sourceInvalid("the address of the skill is no URL");
        }
    }
}
