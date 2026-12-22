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

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;
import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.map;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Function;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StrictJson;

/**
 * Reads and writes {@code kit/registry.json} (PM-SKILL-6): the registered items by id and the operator's decisions
 * about items of the release, as one closed document. Every read validates every item; one broken item refuses the
 * document, so no reader ever sees a part of it.
 *
 * @since 0.1
 */
@UtilityClass
public class KitRegistryCodec {

    /** The format version of the registry. */
    public static final int FORMAT_VERSION = 1;

    static final String FIELD_REVISION = "revision";
    private static final String FIELD_ITEMS = "items";

    /**
     * What the document holds.
     *
     * @param items    the registered items by id, in the order of the ids
     * @param shipped  the operator's decisions about items of the release by their id, in the order of the ids
     * @param revision the document's revision
     * @since 0.1
     */
    public record Document(Map<String, KitItemRecord> items, Map<String, ShippedOverride> shipped, long revision) {

        /**
         * @throws NullPointerException if a map is {@code null}
         * @throws KitRefusal           if an id has two entries or a replacement is no registered item
         */
        public Document {
            items = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(items, FIELD_ITEMS)));
            shipped = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(shipped, "shipped")));
            if (!Collections.disjoint(items.keySet(), shipped.keySet())) {
                throw KitRefusal.item("an id is both a registered item and a shipped entry");
            }
            for (var override : shipped.values()) {
                if (override.replacement() != null && !items.containsKey(override.replacement())) {
                    throw KitRefusal.item("the replacement of '%s' is not registered".formatted(override.id()));
                }
            }
        }

        /**
         * @param items    the registered items
         * @param shipped  the operator's decisions about items of the release
         * @param revision the document's revision
         * @return the document
         * @throws KitRefusal if an id is used twice or a replacement is no registered item
         */
        public static Document of(Collection<KitItemRecord> items, Collection<ShippedOverride> shipped,
                long revision) {
            return new Document(byId(items, KitItemRecord::id), byId(shipped, ShippedOverride::id), revision);
        }

        /** @return the registry of a machine without a document, at revision 0 */
        static Document empty() {
            return new Document(Map.of(), Map.of(), 0L);
        }

        private static <V> Map<String, V> byId(Collection<V> values, Function<V, String> id) {
            var byId = new HashMap<String, V>();
            for (var value : values) {
                if (byId.put(id.apply(value), value) != null) {
                    throw KitRefusal.item("the id '%s' is used twice".formatted(id.apply(value)));
                }
            }
            return byId;
        }
    }

    /**
     * @param file     the document's file, named by a refusal
     * @param document the document, UTF-8 encoded
     * @return what the document holds
     * @throws StoreRefusal if the document declares another format version, is unreadable or holds a broken item
     */
    public static Document read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, FORMAT_VERSION, KitRegistryCodec::document);
    }

    /**
     * @param document what to write
     * @return the document, UTF-8 encoded, its entries in the order of their ids
     */
    public static byte[] write(Document document) {
        Objects.requireNonNull(document, "document");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, FORMAT_VERSION);
            generator.writeNumberField(FIELD_REVISION, document.revision());
            generator.writeObjectFieldStart(FIELD_ITEMS);
            for (var item : document.items().values()) {
                KitItemWriter.write(generator, item);
            }
            for (var override : document.shipped().values()) {
                KitItemWriter.write(generator, override);
            }
            generator.writeEndObject();
            generator.writeEndObject();
        } catch (IOException e) {
            throw new IllegalStateException("The kit registry cannot be written", e);
        }
        return out.toByteArray();
    }

    private static Document document(JsonParser parser) throws IOException {
        var content = new Object() {
            private Map<String, KitEntry> entries = Map.of();
            private long revision;
        };
        KitJson.object(parser, "kit registry", field -> {
            switch (field) {
                case FIELD_FORMAT_VERSION -> integer(parser, field);
                case FIELD_REVISION -> content.revision = revision(parser);
                case FIELD_ITEMS -> content.entries = map(parser, field, KitItemReader::entry);
                default -> throw StrictJson.undeclared(field);
            }
        }, FIELD_FORMAT_VERSION, FIELD_REVISION, FIELD_ITEMS);
        var items = new ArrayList<KitItemRecord>();
        var shipped = new ArrayList<ShippedOverride>();
        for (var entry : content.entries.values()) {
            switch (entry) {
                case KitEntry.Registered(var item) -> items.add(item);
                case KitEntry.Shipped(var override) -> shipped.add(override);
            }
        }
        return KitJson.checked("the kit registry", () -> Document.of(List.copyOf(items), shipped, content.revision));
    }

    /**
     * @param parser the parser, positioned on the revision
     * @return the revision
     * @throws IOException if the document does not parse as JSON
     */
    static long revision(JsonParser parser) throws IOException {
        var revision = integer(parser, FIELD_REVISION);
        if (revision < 0) {
            throw unreadable("'revision' must not be negative: " + revision);
        }
        return revision;
    }
}
