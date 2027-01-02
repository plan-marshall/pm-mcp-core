/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;

/** Server-template records for the tests of single members: a complete record, and the catalogue of a machine patch. */
@UtilityClass
class ServerTemplateLevels {

    /** The {@code template_id} of every record. */
    static final String TEMPLATE_ID = "sample-server";

    /** The version of the release record. */
    static final String RELEASE_VERSION = "1.0.0";

    /** The version a machine patch gives the record. */
    static final String MACHINE_VERSION = "2.0.0";

    /**
     * @param envValues the JSON of {@code env_values}
     * @param licence   the JSON of {@code licence}
     * @return a complete record whose {@code env} names {@code PATH}
     */
    static JsonNode completeRecord(String envValues, String licence) {
        return json("""
                {"template_id":"%s","version":"%s",
                 "package":{"kind":"executable","name":"sample-server","sha256":"%s"},
                 "argv":["/opt/sample/bin/server"],"env":["PATH"],"env_values":%s,"egress_hosts":[],"state":"shared",
                 "tools_by_role_class":{},"licence":%s}""".formatted(TEMPLATE_ID, RELEASE_VERSION, "a".repeat(64),
                envValues, licence));
    }

    /**
     * @param base            the runtime base
     * @param release         the release record
     * @param redactionValues the values of the redaction registry
     * @return the catalogue of the release record alone
     */
    static Catalogue release(Path base, JsonNode release, Collection<String> redactionValues) {
        return ServerTemplateCatalogue.loadFrom(base, null,
                new ServerTemplateCatalogue.Release(List.of(release), Set.of()), null, null, CatalogueAudit.NONE,
                redactionValues);
    }

    /**
     * @param base            the runtime base
     * @param member          one member of the machine record, as JSON
     * @param redactionValues the values of the redaction registry
     * @return the catalogue of a valid release record under a machine record that changes its version and that member
     */
    static Catalogue patched(Path base, String member, Collection<String> redactionValues)
            throws IOException, GeneralSecurityException {
        var key = KeyGenerator.getInstance("HmacSHA256").generateKey();
        write(base, "{\"format_version\":1,\"revision\":1,\"records\":[{\"template_id\":\"" + TEMPLATE_ID
                + "\",\"version\":\"" + MACHINE_VERSION + "\"," + member + "}]}", key);
        return ServerTemplateCatalogue.loadFrom(base, null,
                new ServerTemplateCatalogue.Release(List.of(completeRecord("[]", "null")), Set.of()), key, null,
                CatalogueAudit.NONE, redactionValues);
    }

    /** @return the version of the record in force */
    static String version(Catalogue catalogue) {
        return catalogue.record(TEMPLATE_ID).orElseThrow().members().get("version").text().orElseThrow();
    }

    /** @return the parsed JSON */
    static JsonNode json(String content) {
        return JsonDocument.parse(content.getBytes(StandardCharsets.UTF_8), "record");
    }

    private static void write(Path base, String content, SecretKey key) throws IOException, GeneralSecurityException {
        var file = Files.createDirectories(base.resolve("catalogues")).resolve("server-templates.json");
        var bytes = content.getBytes(StandardCharsets.UTF_8);
        Files.write(file, bytes);
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(key);
        Files.writeString(file.resolveSibling("server-templates.json.hmac"),
                "{\"format_version\":1,\"size\":%d,\"sha256\":\"%s\",\"hmac\":\"%s\"}".formatted(bytes.length,
                        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),
                        HexFormat.of().formatHex(mac.doFinal(bytes))), StandardCharsets.UTF_8);
    }
}
