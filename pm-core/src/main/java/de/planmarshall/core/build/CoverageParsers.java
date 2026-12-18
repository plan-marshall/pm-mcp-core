/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The compiled coverage report parsers of a runtime, each found by its id (Domain Extensions § Catalogues as Data,
 * Build Systems; § Validation).
 * <p>
 * The registry holds the four compiled parsers of {@code core.build} under the ids of {@link CoverageFormat}:
 * {@code jacoco}, {@code cobertura}, {@code lcov} and {@code istanbul}. An id that is not registered is answered as
 * empty, and a caller refuses it naming the id; there is no default parser.
 *
 * @since 0.1
 */
public final class CoverageParsers {

    private final Map<String, Parser> parsers;

    /**
     * @param parsers the parsers, at most one per id
     * @throws NullPointerException     if the collection, a parser or its id is {@code null}
     * @throws IllegalArgumentException if two parsers share an id
     */
    public CoverageParsers(Collection<? extends Parser> parsers) {
        Objects.requireNonNull(parsers, "parsers");
        var byId = new LinkedHashMap<String, Parser>();
        for (var parser : parsers) {
            Objects.requireNonNull(parser, "parser");
            var id = Objects.requireNonNull(parser.id(), "parser id");
            if (byId.putIfAbsent(id, parser) != null) {
                throw new IllegalArgumentException("a second coverage parser is registered under the id '%s'"
                        .formatted(id));
            }
        }
        this.parsers = Collections.unmodifiableMap(byId);
    }

    /** @return the registry of the four compiled coverage parsers */
    public static CoverageParsers compiled() {
        return new CoverageParsers(Arrays.stream(CoverageFormat.values())
                .map(format -> switch (format) {
                    case JACOCO -> parser(format, JacocoReportParser::parse, JacocoReportParser::parse);
                    case COBERTURA -> parser(format, CoberturaReportParser::parse, CoberturaReportParser::parse);
                    case LCOV -> parser(format, LcovReportParser::parse, LcovReportParser::parse);
                    case ISTANBUL -> parser(format, IstanbulSummaryParser::parse, IstanbulSummaryParser::parse);
                })
                .toList());
    }

    private static Parser parser(CoverageFormat format, TextParse text, FileParse file) {
        return new Parser() {
            @Override
            public String id() {
                return format.id();
            }

            @Override
            public CoverageParseResult parse(String report) {
                return text.parse(report);
            }

            @Override
            public CoverageParseResult parse(Path reportFile) {
                return file.parse(reportFile);
            }
        };
    }

    /**
     * @param id the id of a coverage parser
     * @return the parser registered under the id; empty if none is
     */
    public Optional<Parser> find(String id) {
        return Optional.ofNullable(parsers.get(id));
    }

    /**
     * @param id the id of a coverage parser
     * @return the parser registered under the id
     * @throws IllegalArgumentException if no parser is registered under the id, naming the id
     */
    public Parser require(String id) {
        var parser = parsers.get(id);
        if (parser == null) {
            throw new IllegalArgumentException("The coverage parser id '%s' is not registered".formatted(id));
        }
        return parser;
    }

    /**
     * @return the registered ids, in the order the parsers were passed
     */
    public Set<String> ids() {
        return parsers.keySet();
    }

    /** A compiled coverage parser by its id. */
    public interface Parser {

        /** @return the id of the parser, the format's id */
        String id();

        /**
         * @param report the report text
         * @return the parsed report or the refusal
         */
        CoverageParseResult parse(String report);

        /**
         * @param reportFile the report file
         * @return the parsed report or the refusal
         */
        CoverageParseResult parse(Path reportFile);
    }

    @FunctionalInterface
    private interface TextParse {
        CoverageParseResult parse(String report);
    }

    @FunctionalInterface
    private interface FileParse {
        CoverageParseResult parse(Path reportFile);
    }
}
