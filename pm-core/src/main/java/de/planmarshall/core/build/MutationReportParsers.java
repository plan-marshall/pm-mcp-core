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

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The compiled mutation report parsers of a runtime, each found by its id (Job Runtime § Native Mutation Report Parsers;
 * Domain Extensions § Catalogues as Data, Build Systems).
 * <p>
 * The registry holds the two compiled parsers of {@code core.build} under the ids of {@link MutationFormat}:
 * {@code pit-xml} and {@code mutation-report-json}. An id that is not registered is answered as empty, and a caller
 * refuses it naming the id; there is no default parser. Like {@link CoverageParsers}, the registry carries the ids and a
 * report is parsed through the concrete parser's static {@code parse} methods.
 *
 * @since 0.1
 */
public final class MutationReportParsers {

    private final Map<String, Parser> parsers;

    /**
     * @param parsers the parsers, at most one per id
     * @throws NullPointerException     if the collection, a parser or its id is {@code null}
     * @throws IllegalArgumentException if two parsers share an id
     */
    public MutationReportParsers(Collection<? extends Parser> parsers) {
        Objects.requireNonNull(parsers, "parsers");
        var byId = new LinkedHashMap<String, Parser>();
        for (var parser : parsers) {
            Objects.requireNonNull(parser, "parser");
            var id = Objects.requireNonNull(parser.id(), "parser id");
            if (byId.putIfAbsent(id, parser) != null) {
                throw new IllegalArgumentException("a second mutation report parser is registered under the id '%s'"
                        .formatted(id));
            }
        }
        this.parsers = Collections.unmodifiableMap(byId);
    }

    /** @return the registry of the two compiled mutation report parsers */
    public static MutationReportParsers compiled() {
        return new MutationReportParsers(Arrays.stream(MutationFormat.values())
                .map(MutationReportParsers::parser)
                .toList());
    }

    private static Parser parser(MutationFormat format) {
        return format::id;
    }

    /**
     * @param id the id of a mutation report parser
     * @return the parser registered under the id; empty if none is
     */
    public Optional<Parser> find(String id) {
        return Optional.ofNullable(parsers.get(id));
    }

    /**
     * @param id the id of a mutation report parser
     * @return the parser registered under the id
     * @throws IllegalArgumentException if no parser is registered under the id, naming the id
     */
    public Parser require(String id) {
        var parser = parsers.get(id);
        if (parser == null) {
            throw new IllegalArgumentException("The mutation report parser id '%s' is not registered".formatted(id));
        }
        return parser;
    }

    /**
     * @return the registered ids, in the order the parsers were passed
     */
    public Set<String> ids() {
        return parsers.keySet();
    }

    /** A compiled mutation report parser by its id. */
    @FunctionalInterface
    public interface Parser {

        /** @return the id of the parser, the format's id */
        String id();
    }
}
