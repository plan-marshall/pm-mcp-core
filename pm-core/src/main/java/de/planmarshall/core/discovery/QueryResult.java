/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.List;
import java.util.Objects;

import de.planmarshall.core.architecture.DerivationMerge;

/**
 * The closed result type of the architecture queries (Domain Extensions § Architecture Query Resources, Resource
 * Contracts): an answer that carries the provenance of its facts, an explicit {@link Indeterminate} answer, or one of
 * the closed refusal outcomes {@link NotFound}, {@link Unattributed} and {@link Refused}.
 * <p>
 * A query that could not examine its population answers {@link Indeterminate} and never an empty payload; a path no
 * module root and no claim bounds is {@link Unattributed}; an unknown module id is {@link NotFound}; and a read of an
 * unenrolled project is {@link Refused} with the closed code {@link Refused#PROJECT_NOT_ENROLLED}. Every answer names
 * the provenance of the facts it carries as a list of {@link Provenance} pairs (fact and source).
 *
 * @param <T> the payload type of an answered query
 * @since 0.1
 */
@SuppressWarnings("java:S2326") // the type parameter types the payload of every permitted answer record
public sealed interface QueryResult<T>
        permits QueryResult.Answered, QueryResult.Indeterminate, QueryResult.NotFound, QueryResult.Unattributed,
        QueryResult.Refused {

    /**
     * One provenance statement: the fact and the source it was read from.
     *
     * @param fact   the fact the answer relies on
     * @param source the source of the fact
     * @since 0.1
     */
    record Provenance(String fact, String source) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Provenance {
            Objects.requireNonNull(fact);
            Objects.requireNonNull(source);
        }
    }

    /**
     * A populated answer with the provenance of its facts.
     *
     * @param value      the answer payload
     * @param provenance the provenance of the facts the payload states
     * @param <T>        the payload type
     * @since 0.1
     */
    record Answered<T>(T value, List<Provenance> provenance) implements QueryResult<T> {

        /**
         * @throws NullPointerException if the value or the provenance list is {@code null}
         */
        public Answered {
            Objects.requireNonNull(value);
            provenance = List.copyOf(Objects.requireNonNull(provenance));
        }
    }

    /**
     * An answer the query could not certify: the population was not examined completely, or the merged graph is empty
     * over two or more modules (Domain Extensions § Empty Graph Is Not Clean). The resolver status reports travel with
     * the answer so a gate reading the graph can see why the resolvers contributed nothing.
     *
     * @param reason          what could not be examined
     * @param provenance      the provenance of the facts the answer relies on
     * @param resolverReports the Axis-C resolver status reports; empty when the answer is not about the graph
     * @param <T>             the payload type the query would have carried
     * @since 0.1
     */
    record Indeterminate<T>(String reason, List<Provenance> provenance,
    List<DerivationMerge.ResolverStatusReport> resolverReports) implements QueryResult<T> {

        /**
         * @throws NullPointerException if the reason, the provenance list or the resolver reports are {@code null}
         */
        public Indeterminate {
            Objects.requireNonNull(reason);
            provenance = List.copyOf(Objects.requireNonNull(provenance));
            resolverReports = List.copyOf(Objects.requireNonNull(resolverReports));
        }

        /**
         * @param reason     what could not be examined
         * @param provenance the provenance of the facts the answer relies on
         * @param <T>        the payload type the query would have carried
         * @return an indeterminate answer without resolver status reports
         */
        public static <T> Indeterminate<T> of(String reason, List<Provenance> provenance) {
            return new Indeterminate<>(reason, provenance, List.of());
        }
    }

    /**
     * The closed not-found outcome: the query asked for a module the discovery did not find.
     *
     * @param subject    the unknown subject, for example the module id
     * @param provenance the provenance of the facts the answer relies on
     * @param code       the closed outcome code
     * @param <T>        the payload type the query would have carried
     * @since 0.1
     */
    record NotFound<T>(String subject, List<Provenance> provenance, String code) implements QueryResult<T> {

        /** The closed outcome code of an unknown module id. */
        private static final String NOT_FOUND_CODE = "module_not_found";

        /**
         * @param subject    the unknown subject
         * @param provenance the provenance of the facts the answer relies on
         */
        public NotFound(String subject, List<Provenance> provenance) {
            this(subject, provenance, NOT_FOUND_CODE);
        }

        /**
         * @throws NullPointerException     if the subject, the provenance list or the code is {@code null}
         * @throws IllegalArgumentException if the code is not the closed not-found code
         */
        public NotFound {
            Objects.requireNonNull(subject);
            provenance = List.copyOf(Objects.requireNonNull(provenance));
            if (!NOT_FOUND_CODE.equals(Objects.requireNonNull(code))) {
                throw new IllegalArgumentException("A NotFound answer carries the closed code " + NOT_FOUND_CODE);
            }
        }
    }

    /**
     * The closed unattributed outcome: no module root and no path claim bounds the path (Domain Extensions § The Owning
     * Module).
     *
     * @param path       the path as the query received it
     * @param provenance the provenance of the facts the answer relies on
     * @param code       the closed outcome code
     * @param <T>        the payload type the query would have carried
     * @since 0.1
     */
    record Unattributed<T>(String path, List<Provenance> provenance, String code) implements QueryResult<T> {

        /** The closed outcome code of a path no module root and no claim bounds. */
        private static final String UNATTRIBUTED_CODE = "path_unattributed";

        /**
         * @param path       the path as the query received it
         * @param provenance the provenance of the facts the answer relies on
         */
        public Unattributed(String path, List<Provenance> provenance) {
            this(path, provenance, UNATTRIBUTED_CODE);
        }

        /**
         * @throws NullPointerException     if the path, the provenance list or the code is {@code null}
         * @throws IllegalArgumentException if the code is not the closed unattributed code
         */
        public Unattributed {
            Objects.requireNonNull(path);
            provenance = List.copyOf(Objects.requireNonNull(provenance));
            if (!UNATTRIBUTED_CODE.equals(Objects.requireNonNull(code))) {
                throw new IllegalArgumentException("An Unattributed answer carries the closed code "
                        + UNATTRIBUTED_CODE);
            }
        }
    }

    /**
     * A read refused with a closed outcome code: the project is not enrolled (Domain Extensions § Resource Contracts).
     *
     * @param code       the closed outcome code
     * @param reason     what the refusal states
     * @param provenance the provenance of the facts the refusal relies on
     * @param <T>        the payload type the query would have carried
     * @since 0.1
     */
    record Refused<T>(String code, String reason, List<Provenance> provenance) implements QueryResult<T> {

        /** The closed outcome code of a read of a project that is not enrolled. */
        public static final String PROJECT_NOT_ENROLLED = "project_not_enrolled";

        /**
         * @throws NullPointerException if the code, the reason or the provenance list is {@code null}
         */
        public Refused {
            Objects.requireNonNull(code);
            Objects.requireNonNull(reason);
            provenance = List.copyOf(Objects.requireNonNull(provenance));
        }
    }
}
