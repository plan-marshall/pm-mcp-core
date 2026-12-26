/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;


import lombok.Builder;

import de.planmarshall.core.store.StrictJson;

/**
 * A batch of external texts for the screener (Model Work § Batch Format, {@code batch-v1.schema.json}), or one part of
 * it. A text above the split bound is a part of its own; the others are packed in their order.
 *
 * @param batchId the identifier of the batch, {@code BT-<n>}; the parts of a batch share it
 * @param items   the texts, never empty
 * @since 0.1
 */
public record SourceBatch(String batchId, List<Item> items) {

    /** The screening split bound: the most bytes of item text one part holds, the delimiters included. */
    public static final int SPLIT_BOUND_BYTES = 65_536;

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if there is no item
     */
    public SourceBatch {
        Objects.requireNonNull(batchId, "batchId");
        items = List.copyOf(Objects.requireNonNull(items, "items"));
        if (items.isEmpty()) {
            throw new IllegalArgumentException("A batch holds at least one item");
        }
    }

    /**
     * One text of a batch.
     *
     * @param itemId the identifier of the item in its batch
     * @param kind   {@code issue}, {@code pull_request} or {@code lesson}
     * @param source the forge the text came from, or the lesson store
     * @param fields the structured fields, never free text
     * @param text   the cleaned text between its spotlighting delimiters
     * @param sha256 the SHA-256 of the cleaned text without the delimiters, the key of the verdict cache
     * @since 0.1
     */
    @Builder
    public record Item(String itemId, String kind, String source, Map<String, String> fields, String text,
    String sha256) {

        /** @throws NullPointerException if a component is {@code null} */
        public Item {
            Objects.requireNonNull(itemId, "itemId");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(source, "source");
            fields = Map.copyOf(Objects.requireNonNull(fields, "fields"));
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(sha256, "sha256");
        }

        private int bytes() {
            return text.getBytes(StandardCharsets.UTF_8).length;
        }
    }

    /** @return the parts of the batch in item order, one screener task each; every item is in exactly one */
    public List<SourceBatch> parts() {
        var parts = new ArrayList<SourceBatch>();
        var part = new ArrayList<Item>();
        var bytes = 0L;
        for (var item : items) {
            if (!part.isEmpty() && bytes + item.bytes() > SPLIT_BOUND_BYTES) {
                parts.add(new SourceBatch(batchId, part));
                part.clear();
                bytes = 0;
            }
            part.add(item);
            bytes += item.bytes();
        }
        parts.add(new SourceBatch(batchId, part));
        return List.copyOf(parts);
    }

    /** @return the {@code batch-v1} document */
    public String json() {
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out)) {
            generator.writeStartObject();
            generator.writeStringField("batch_id", batchId);
            generator.writeArrayFieldStart("items");
            for (var item : items) {
                generator.writeStartObject();
                generator.writeStringField("item_id", item.itemId());
                generator.writeStringField("kind", item.kind());
                generator.writeStringField("source", item.source());
                generator.writeObjectFieldStart("fields");
                for (var field : new TreeMap<>(item.fields()).entrySet()) {
                    generator.writeStringField(field.getKey(), field.getValue());
                }
                generator.writeEndObject();
                generator.writeStringField("text", item.text());
                generator.writeStringField("sha256", item.sha256());
                generator.writeEndObject();
            }
            generator.writeEndArray();
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The batch cannot be written to memory", e);
        }
        return out.toString(StandardCharsets.UTF_8);
    }
}
