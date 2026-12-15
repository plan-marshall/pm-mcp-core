/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonNumber;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;

/**
 * The {@code project-script} Axis-C resolver (Domain Extensions § Four-Axis Domain Architecture; § Out-of-Process
 * Project Script Jobs, {@code edge_resolver} Output): it folds the recorded outputs of the enrolled
 * {@code edge_resolver} project scripts into {@link RawEdge} values of the resolver {@code project-script}.
 * <p>
 * The resolver starts no job: it reads the recorded outputs of jobs that already ran. A script that failed, or whose
 * output violates the contract ({@code facts.edges} of {@code {from, to, detail}} with a detail at most 200
 * characters, empty {@code findings}, no other facts key, status {@code succeeded}, format version 1), contributes
 * zero edges and is reported: when no script yields a valid output the resolver answers {@link ResolverStatus#ERROR}
 * with zero edges, while a healthy script beside a failed one keeps its edges and the failure is carried as a note.
 * A script that succeeded with an empty {@code facts.edges} is a clean scan ({@link ResolverStatus#RAN}, zero edges),
 * and a project without an enrolled script answers {@link ResolverStatus#NOT_RUN}/{@link NonRunReason#ABSENT}.
 *
 * @since 0.1
 */
public final class ProjectScriptEdgeResolver implements EdgeDerivationAxis {

    /** The stable resolver id of this resolver. */
    public static final String RESOLVER_ID = "project-script";

    private static final int MAX_DETAIL_LENGTH = 200;
    private static final Set<String> OUTPUT_MEMBERS = Set.of("format_version", "status", "summary", "facts",
            "findings", "diagnostics");
    private static final Set<String> EDGE_MEMBERS = Set.of("from", "to", "detail");

    @Override
    public String resolverId() {
        return RESOLVER_ID;
    }

    @Override
    public ResolverExecutionResult deriveEdges(WorkspaceDiscoveryContext context) {
        Objects.requireNonNull(context, "context");
        var jobs = context.edgeResolverJobs();
        if (jobs.isEmpty()) {
            return ResolverSupport.notRun(RESOLVER_ID, NonRunReason.ABSENT,
                    "no enrolled edge_resolver project script is recorded");
        }
        var edges = new ArrayList<RawEdge>();
        var notes = new ArrayList<String>();
        var failures = new ArrayList<String>();
        var succeeded = 0;
        for (var job : jobs) {
            var validated = Validation.validate(job);
            if (validated.reason() != null) {
                var message = "project-script " + job.scriptId() + ": " + validated.reason();
                notes.add(message);
                failures.add(message);
            } else {
                succeeded++;
                edges.addAll(validated.edges());
            }
        }
        if (succeeded == 0) {
            return ResolverExecutionResult.builder()
                    .resolverId(RESOLVER_ID)
                    .status(ResolverStatus.ERROR)
                    .nonRunReason(NonRunReason.NONE)
                    .diagnosticMessage(String.join("; ", failures))
                    .edges(List.of())
                    .notes(List.copyOf(notes))
                    .build();
        }
        edges.sort(Comparator.comparing(RawEdge::fromModule)
                .thenComparing(RawEdge::toModule)
                .thenComparing(edge -> edge.detail() == null ? "" : edge.detail()));
        var unique = new ArrayList<RawEdge>();
        var seen = new TreeSet<String>();
        for (var edge : edges) {
            var key = edge.fromModule() + "\u0000" + edge.toModule() + "\u0000"
                    + (edge.detail() == null ? "" : edge.detail());
            if (seen.add(key)) {
                unique.add(edge);
            }
        }
        return ResolverSupport.ran(RESOLVER_ID, List.copyOf(unique), List.copyOf(notes));
    }

    /**
     * The validation outcome of one recorded script output.
     *
     * @param edges  the edges of a contract-valid output
     * @param reason why the output is refused, or {@code null} when it is valid
     */
    private record Validation(List<RawEdge> edges, String reason) {

        static Validation valid(List<RawEdge> edges) {
            return new Validation(List.copyOf(edges), null);
        }

        static Validation refused(String reason) {
            return new Validation(List.of(), reason);
        }

        static Validation validate(EdgeResolverJobOutput job) {
            var output = job.output();
            if (output == null) {
                return refused("the job produced no output");
            }
            if (!(output instanceof JsonObject(var members))) {
                return refused("the output is not a JSON object");
            }
            for (var member : members.keySet()) {
                if (!OUTPUT_MEMBERS.contains(member)) {
                    return refused("the output declares the undeclared member '" + member + "'");
                }
            }
            if (!(members.get("format_version") instanceof JsonNumber(var version, boolean integral))
                    || !integral || version.compareTo(BigDecimal.ONE) != 0) {
                return refused("the output does not carry format_version 1");
            }
            if (!(members.get("status") instanceof JsonString(var status))) {
                return refused("the output carries no readable status");
            }
            if (!"succeeded".equals(status)) {
                return refused("the script status is " + status);
            }
            if (!(members.get("summary") instanceof JsonString(var summary))
                    || summary.isBlank() || summary.length() > 160) {
                return refused("the output carries no valid summary");
            }
            if (!(members.get("findings") instanceof JsonList(var findings))) {
                return refused("the output carries no findings list");
            }
            if (!findings.isEmpty()) {
                return refused("the output carries findings although an edge resolver leaves them empty");
            }
            if (!(members.get("facts") instanceof JsonObject(var facts))) {
                return refused("the output carries no facts object");
            }
            if (!facts.keySet().equals(Set.of("edges"))) {
                return refused("the facts object must carry only the edges key");
            }
            if (!(facts.get("edges") instanceof JsonList(var declarations))) {
                return refused("the facts object carries no edges list");
            }
            var edges = new ArrayList<RawEdge>();
            for (var declaration : declarations) {
                if (!(declaration instanceof JsonObject(var edgeMembers))) {
                    return refused("an edge entry is not a JSON object");
                }
                for (var member : edgeMembers.keySet()) {
                    if (!EDGE_MEMBERS.contains(member)) {
                        return refused("an edge entry declares the undeclared member '" + member + "'");
                    }
                }
                var from = edgeMembers.get("from");
                var to = edgeMembers.get("to");
                if (!(from instanceof JsonString(var fromValue)) || fromValue.isBlank()
                        || !(to instanceof JsonString(var toValue)) || toValue.isBlank()) {
                    return refused("an edge entry carries no from and to module names");
                }
                var detail = edgeMembers.get("detail");
                String detailValue = null;
                if (detail != null) {
                    if (!(detail instanceof JsonString(var text))) {
                        return refused("an edge entry carries a non-string detail");
                    }
                    if (text.length() > MAX_DETAIL_LENGTH) {
                        return refused("an edge entry detail exceeds " + MAX_DETAIL_LENGTH + " characters");
                    }
                    detailValue = text;
                }
                edges.add(new RawEdge(fromValue, toValue, detailValue));
            }
            return valid(edges);
        }
    }
}
