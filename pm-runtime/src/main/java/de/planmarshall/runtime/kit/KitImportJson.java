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

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonNull;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;
import de.planmarshall.core.role.corpus.MalformedJson;

/**
 * Reads the members an import uses from a document of another tool. A member the import does not use is ignored, unlike
 * in the kit's own closed documents; one it uses in another shape refuses the document.
 *
 * @since 0.1
 */
@UtilityClass
class KitImportJson {

    static JsonObject document(byte[] document) {
        Objects.requireNonNull(document, "document");
        if (document.length > KitImport.MAX_BYTES) {
            throw invalid("the document is larger than %d bytes".formatted(KitImport.MAX_BYTES));
        }
        try {
            return object(JsonValue.parse(document), "the document");
        } catch (MalformedJson _) {
            throw invalid("the document is no JSON object that names each member once");
        }
    }

    static JsonObject object(JsonValue value, String name) {
        if (value instanceof JsonObject object) {
            return object;
        }
        throw invalid(name + " is no object");
    }

    static Map<String, JsonValue> members(JsonObject object, String name) {
        return object(member(object, name), "'%s'".formatted(name)).members();
    }

    static List<JsonValue> elements(JsonObject object, String name) {
        if (member(object, name) instanceof JsonList(var elements)) {
            return elements;
        }
        throw invalid("'%s' is no array".formatted(name));
    }

    static JsonValue member(JsonObject object, String name) {
        return object.get(name).orElseThrow(() -> invalid("'%s' is missing".formatted(name)));
    }

    static String text(JsonObject object, String name) {
        return optionalText(object, name).orElseThrow(() -> invalid("'%s' is missing".formatted(name)));
    }

    /** An empty text and a {@code null} name nothing, as a missing member does. */
    static Optional<String> optionalText(JsonObject object, String name) {
        return switch (object.get(name).orElseGet(JsonNull::new)) {
            case JsonNull _ -> Optional.empty();
            case JsonString(var value) -> Optional.of(value).filter(text -> !text.isBlank());
            default -> throw notText(name);
        };
    }

    /** Refuses the document if one of the members it has is no text, whatever else is wrong with its entry. */
    static void requireTexts(JsonObject object, String... names) {
        for (var name : names) {
            var value = object.get(name).orElseGet(JsonNull::new);
            if (!(value instanceof JsonString || value instanceof JsonNull)) {
                throw notText(name);
            }
        }
    }

    /** Reports an entry whose source is refused, instead of refusing the document. */
    static KitImport.Entry entry(String name, Supplier<KitSource> source) {
        try {
            return new KitImport.Request(name, source.get());
        } catch (KitRefusal refusal) {
            if (refusal.reason() == KitRefusal.Reason.IMPORT_INVALID) {
                throw refusal;
            }
            return new KitImport.Refused(name, refusal.reason(), refusal.getMessage());
        }
    }

    /** A hexadecimal pin in the lower case the registry records; the other tools do not state the case. */
    static String pin(String hexadecimal) {
        return hexadecimal.toLowerCase(Locale.ROOT);
    }

    static KitRefusal pinMissing(String member) {
        return KitRefusal.of(KitRefusal.Reason.PIN_MISSING, "the entry names no '%s'".formatted(member));
    }

    static KitRefusal typeUnsupported() {
        return KitRefusal.of(KitRefusal.Reason.TYPE_UNSUPPORTED, "the import reads no entry of this type");
    }

    static KitRefusal sourceInvalid(String detail) {
        return KitRefusal.of(KitRefusal.Reason.SOURCE_INVALID, detail);
    }

    private static KitRefusal notText(String name) {
        return invalid("'%s' is no string".formatted(name));
    }

    static KitRefusal invalid(String detail) {
        return KitRefusal.of(KitRefusal.Reason.IMPORT_INVALID, detail);
    }
}
