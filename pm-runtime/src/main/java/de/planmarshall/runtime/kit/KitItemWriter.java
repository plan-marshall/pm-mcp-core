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

import com.fasterxml.jackson.core.JsonGenerator;
import java.io.IOException;
import java.util.Map;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;

/**
 * Writes one entry of the registry's document. Every declared member is written, an absent value as JSON {@code null};
 * only {@code release_url} is left out, of a source whose kind has none.
 *
 * @since 0.1
 */
@UtilityClass
class KitItemWriter {

    static void write(JsonGenerator generator, ShippedOverride override) throws IOException {
        generator.writeObjectFieldStart(override.id());
        generator.writeStringField(KitFields.ORIGIN, KitOrigin.SHIPPED.value());
        generator.writeStringField(KitFields.REPLACED_BY, override.replacement());
        generator.writeEndObject();
    }

    static void write(JsonGenerator generator, KitItemRecord item) throws IOException {
        generator.writeObjectFieldStart(item.id());
        generator.writeStringField(KitFields.KIND, item.kind().wire());
        generator.writeStringField(KitFields.ORIGIN, item.origin().value());
        source(generator, KitFields.SOURCE, item.source());
        generator.writeStringField(KitFields.RECORDED_AT, item.recordedAt().toString());
        licence(generator, item.licence());
        generator.writeStringField(KitFields.SENDS_CONFIRMED, item.sendsConfirmed());
        digests(generator, item.digests());
        verdicts(generator, item.verdicts());
        labels(generator, item.labels());
        generator.writeStringField(KitFields.PROVIDES, item.provides());
        generator.writeStringField(KitFields.REFINES, item.refines());
        generator.writeStringField(KitFields.USE, item.reference() ? KitFields.USE_REFERENCE : null);
        status(generator, item.status());
        server(generator, item);
        generator.writeEndObject();
    }

    private static void source(JsonGenerator generator, String field, @Nullable KitSource source) throws IOException {
        if (source == null) {
            generator.writeNullField(field);
            return;
        }
        generator.writeObjectFieldStart(field);
        generator.writeStringField(KitFields.KIND, source.kind().wire());
        generator.writeStringField(KitFields.LOCATION, source.location());
        generator.writeStringField(KitFields.SUBPATH, source.subpath());
        generator.writeStringField(KitFields.PIN, source.pin());
        if (source.kind().statesReleaseUrl()) {
            generator.writeStringField(KitFields.RELEASE_URL,
                    source.releaseUrlValue().map(Object::toString).orElse(null));
        }
        generator.writeEndObject();
    }

    private static void licence(JsonGenerator generator, @Nullable KitLicence licence) throws IOException {
        if (licence == null) {
            generator.writeNullField(KitFields.LICENCE);
            return;
        }
        generator.writeObjectFieldStart(KitFields.LICENCE);
        generator.writeStringField(KitFields.NAME, licence.name());
        generator.writeStringField(KitFields.NOTICE, licence.notice());
        generator.writeStringField(KitFields.RESERVED_NAME, licence.reservedName());
        generator.writeStringField(KitFields.READ_FROM, licence.readFrom().wireName());
        generator.writeEndObject();
    }

    private static void digests(JsonGenerator generator, Map<String, String> digests) throws IOException {
        generator.writeObjectFieldStart(KitFields.DIGESTS);
        for (var digest : digests.entrySet()) {
            generator.writeStringField(digest.getKey(), digest.getValue());
        }
        generator.writeEndObject();
    }

    private static void verdicts(JsonGenerator generator, KitVerdicts verdicts) throws IOException {
        generator.writeObjectFieldStart(KitFields.VERDICTS);
        generator.writeStringField(KitFields.LEVEL_1, verdicts.levelOne().wire());
        generator.writeStringField(KitFields.SCREENER, verdicts.screener());
        generator.writeStringField(KitFields.ACCEPTED_REASON, verdicts.acceptedReason());
        generator.writeBooleanField(KitFields.UNTRUSTED, verdicts.untrusted());
        generator.writeEndObject();
    }

    private static void labels(JsonGenerator generator, ItemLabels labels) throws IOException {
        generator.writeObjectFieldStart(KitFields.LABELS);
        generator.writeStringField(KitFields.ECOSYSTEM, labels.ecosystem());
        KitJson.writeStrings(generator, KitFields.TECHNOLOGIES, labels.technologies());
        KitJson.writeStrings(generator, KitFields.CONCERNS, labels.concerns());
        KitJson.writeStrings(generator, KitFields.ACTIVITIES, labels.activities());
        generator.writeEndObject();
    }

    private static void status(JsonGenerator generator, KitStatus status) throws IOException {
        generator.writeObjectFieldStart(KitFields.STATUS);
        generator.writeStringField(KitFields.STATE, status.state().wire());
        generator.writeStringField(KitFields.REASON, status.reason());
        source(generator, KitFields.NEW_SOURCE, status.newSource());
        generator.writeEndObject();
    }

    private static void server(JsonGenerator generator, KitItemRecord item) throws IOException {
        var server = item.server();
        if (server == null) {
            generator.writeNullField(KitFields.SERVER);
            return;
        }
        generator.writeObjectFieldStart(KitFields.SERVER);
        generator.writeStringField(KitFields.CREDENTIAL_KEY, item.credentialKey().orElse(null));
        KitJson.writeInteger(generator, KitFields.CONNECT_TIMEOUT_SECONDS, server.connectTimeoutSeconds());
        KitJson.writeInteger(generator, KitFields.READ_TIMEOUT_SECONDS, server.readTimeoutSeconds());
        generator.writeArrayFieldStart(KitFields.TOOLS);
        for (var tool : server.tools()) {
            generator.writeStartObject();
            generator.writeStringField(KitFields.NAME, tool.name());
            generator.writeStringField(KitFields.DESCRIPTION, tool.description());
            json(generator, KitFields.INPUT_SCHEMA, tool.inputSchema());
            json(generator, KitFields.OUTPUT_SCHEMA, tool.outputSchema());
            json(generator, KitFields.ANNOTATIONS, tool.annotations());
            generator.writeEndObject();
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }

    private static void json(JsonGenerator generator, String field, @Nullable JsonObject value) throws IOException {
        generator.writeFieldName(field);
        if (value == null) {
            generator.writeNull();
        } else {
            generator.writeRawValue(value.toJson());
        }
    }
}
