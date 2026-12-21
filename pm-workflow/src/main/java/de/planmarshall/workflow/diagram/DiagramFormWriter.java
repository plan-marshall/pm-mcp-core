/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.diagram;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;


import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import lombok.experimental.UtilityClass;

/**
 * Writes the answer of {@link PositionedLayout} as the JSON document a client reads (Workflow DSL Specification,
 * Positioned Layout, Form).
 * <p>
 * The document is written with the streaming {@link JsonGenerator} of {@code jackson-core}, not with an object mapper:
 * the fields follow the specification's order exactly, the boxes follow in layout order and the edges in the order they
 * are routed, and every coordinate is written as an integer. A laid-out graph reads
 * {@code {width, height, direction, nodes[], edges[]}}; a node {@code {node_id, kind, label_lines[], x, y, w, h}}; an
 * edge {@code {from, to, kind, label, back, points[]}}, a point being the array {@code [x, y]}. A graph the layout
 * refused reads {@code {status: "too_large", node_count}}.
 * <p>
 * The same answer always gives the same bytes: the writer formats no number and consults no locale.
 *
 * @since 0.1
 */
@UtilityClass
final class DiagramFormWriter {

    /** The status a refused graph is answered with. */
    private static final String TOO_LARGE = "too_large";

    private static final String WIDTH = "width";
    private static final String HEIGHT = "height";
    private static final String DIRECTION = "direction";
    private static final String NODES = "nodes";
    private static final String EDGES = "edges";
    private static final String NODE_ID = "node_id";
    private static final String KIND = "kind";
    private static final String LABEL_LINES = "label_lines";
    private static final String X = "x";
    private static final String Y = "y";
    private static final String W = "w";
    private static final String H = "h";
    private static final String FROM = "from";
    private static final String TO = "to";
    private static final String LABEL = "label";
    private static final String BACK = "back";
    private static final String POINTS = "points";
    private static final String STATUS = "status";
    private static final String NODE_COUNT = "node_count";

    private static final JsonFactory FACTORY = new JsonFactory();

    /**
     * Writes an answer.
     *
     * @param result the answer of the layout
     * @return the JSON document of the answer, as UTF-8 text
     * @throws UncheckedIOException if the document could not be written
     */
    static String write(LayoutResult result) {
        Objects.requireNonNull(result, "result");
        var out = new ByteArrayOutputStream();
        try (var generator = FACTORY.createGenerator(out, JsonEncoding.UTF8)) {
            switch (result) {
                case LayoutResult.Laid(LayoutForm form) -> writeForm(generator, form);
                case LayoutResult.TooLarge(int nodeCount) -> writeTooLarge(generator, nodeCount);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("the positioned form could not be written", e);
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static void writeForm(JsonGenerator generator, LayoutForm form) throws IOException {
        generator.writeStartObject();
        generator.writeNumberField(WIDTH, form.width());
        generator.writeNumberField(HEIGHT, form.height());
        generator.writeStringField(DIRECTION, form.direction().wireName());
        generator.writeArrayFieldStart(NODES);
        for (var node : form.nodes()) {
            writeNode(generator, node);
        }
        generator.writeEndArray();
        generator.writeArrayFieldStart(EDGES);
        for (var edge : form.edges()) {
            writeEdge(generator, edge);
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }

    private static void writeNode(JsonGenerator generator, LayoutForm.Node node) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(NODE_ID, node.nodeId());
        generator.writeStringField(KIND, node.kind());
        generator.writeArrayFieldStart(LABEL_LINES);
        for (var line : node.labelLines()) {
            generator.writeString(line);
        }
        generator.writeEndArray();
        generator.writeNumberField(X, node.x());
        generator.writeNumberField(Y, node.y());
        generator.writeNumberField(W, node.w());
        generator.writeNumberField(H, node.h());
        generator.writeEndObject();
    }

    private static void writeEdge(JsonGenerator generator, LayoutForm.Edge edge) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(FROM, edge.from());
        generator.writeStringField(TO, edge.to());
        generator.writeStringField(KIND, edge.kind());
        generator.writeStringField(LABEL, edge.label());
        generator.writeBooleanField(BACK, edge.back());
        generator.writeArrayFieldStart(POINTS);
        for (var point : edge.points()) {
            generator.writeStartArray();
            generator.writeNumber(point.x());
            generator.writeNumber(point.y());
            generator.writeEndArray();
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }

    private static void writeTooLarge(JsonGenerator generator, int nodeCount) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(STATUS, TOO_LARGE);
        generator.writeNumberField(NODE_COUNT, nodeCount);
        generator.writeEndObject();
    }
}
