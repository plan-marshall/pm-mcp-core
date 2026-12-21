/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.lsp;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;

/**
 * The language-server records of a runtime, each found by its {@code language_id} (Domain Extensions § Catalogues as
 * Data, Language Servers).
 *
 * @since 0.1
 */
public final class LanguageServerRecords {

    /** The resource path of the shipped language-server catalogue. */
    public static final String SHIPPED_RESOURCE = "/catalogues/language-servers.json";

    private final Map<String, LanguageServerRecord> records;

    private LanguageServerRecords(Map<String, LanguageServerRecord> records) {
        this.records = Collections.unmodifiableMap(new LinkedHashMap<>(records));
    }

    /** @return the shipped language-server catalogue */
    public static LanguageServerRecords compiled() {
        return parse(shippedDocument(), "catalogues/language-servers.json");
    }

    /**
     * @param document the catalogue document, UTF-8 encoded
     * @param fileName the document file, as a refusal names it
     * @return the catalogue
     * @throws LanguageServerRecordRefusal if the document is unreadable or a record breaks its schema
     */
    public static LanguageServerRecords parse(byte[] document, String fileName) {
        JsonNode root;
        try {
            root = JsonDocument.parse(document, fileName);
        } catch (ProfileRefusal refusal) {
            throw LanguageServerRecordRefusal.unreadable(fileName, refusal.pointer(), refusal.detail());
        }
        if (!root.isObject()) {
            throw LanguageServerRecordRefusal.invalid(fileName, "", "the catalogue is a JSON object");
        }
        for (var member : root.members().keySet()) {
            if (!Set.of("format_version", "records", "retired").contains(member)) {
                throw LanguageServerRecordRefusal.invalid(fileName, "/" + member,
                        "the catalogue declares no member '%s'".formatted(member));
            }
        }
        var version = root.member("format_version").orElseThrow(() -> LanguageServerRecordRefusal.invalid(fileName,
                "/format_version", "the catalogue requires 'format_version'"));
        var versionValue = version.integerValue().orElse(-1);
        if (versionValue != LanguageServerRecordValidator.FORMAT_VERSION) {
            throw LanguageServerRecordRefusal.invalid(fileName, "/format_version",
                    "'format_version' is %d, not %d".formatted(versionValue,
                            LanguageServerRecordValidator.FORMAT_VERSION));
        }
        var recordsNode = root.member("records").orElseThrow(() -> LanguageServerRecordRefusal.invalid(fileName,
                "/records", "the catalogue requires 'records'"));
        if (!recordsNode.isArray()) {
            throw LanguageServerRecordRefusal.invalid(fileName, "/records", "'records' is a JSON array");
        }
        var byId = new LinkedHashMap<String, LanguageServerRecord>();
        for (var index = 0; index < recordsNode.elements().size(); index++) {
            var languageServer = LanguageServerRecordValidator.validate(recordsNode.elements().get(index),
                    fileName + "[records/" + index + "]");
            if (byId.putIfAbsent(languageServer.languageId(), languageServer) != null) {
                throw LanguageServerRecordRefusal.invalid(fileName, "/records/" + index,
                        "the language id '%s' occurs twice".formatted(languageServer.languageId()));
            }
        }
        return new LanguageServerRecords(byId);
    }

    private static byte[] shippedDocument() {
        try (InputStream stream = LanguageServerRecords.class.getResourceAsStream(SHIPPED_RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("The shipped language-server catalogue is absent: "
                        + SHIPPED_RESOURCE);
            }
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("The shipped language-server catalogue is unreadable", e);
        }
    }

    /**
     * @param id the language id
     * @return the enabled record of that id; empty when the catalogue holds none
     */
    public Optional<LanguageServerRecord> find(String id) {
        return Optional.ofNullable(records.get(id)).filter(LanguageServerRecord::enabled);
    }

    /**
     * @param id the language id
     * @return the record of that id whether the switch is on or off; the proposal reports a switched-off record as
     *         {@code Disabled} rather than as absent
     */
    public Optional<LanguageServerRecord> findIncludingDisabled(String id) {
        return Optional.ofNullable(records.get(id));
    }

    /** @return the enabled records, in the catalogue's order */
    public List<LanguageServerRecord> records() {
        return records.values().stream().filter(LanguageServerRecord::enabled).toList();
    }

    /** @return the enabled language ids, in the catalogue's order */
    public Set<String> ids() {
        var ids = new LinkedHashSet<String>();
        for (var languageServer : records.values()) {
            if (languageServer.enabled()) {
                ids.add(languageServer.languageId());
            }
        }
        return Collections.unmodifiableSet(ids);
    }
}
