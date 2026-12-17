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
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.corpus.JsonValue;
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
    private static final int MAX_SUMMARY_LENGTH = 160;
    private static final String FACTS = "facts";
    private static final Set<String> OUTPUT_MEMBERS = Set.of("format_version", "status", "summary", FACTS,
            "findings", "diagnostics");
    private static final Set<String> EDGE_MEMBERS = Set.of("from", "to", "detail");

    @Override
    public String resolverId() {
        return RESOLVER_ID;
    }

    @Override
    public boolean mayDeriveEdgesFor(DiscoveredModuleFacts module) {
        return true;
    }

    @Override
    public boolean absentIsClean() {
        return true;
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
                var message = DiagnosticText.sanitize("project-script " + job.scriptId() + ": " + validated.reason());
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
                    .diagnosticMessage(DiagnosticText.sanitize(String.join("; ", failures)))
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
    private record Validation(List<RawEdge> edges, @Nullable String reason) {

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
            return validateObject(members);
        }

        private static Validation validateObject(Map<String, JsonValue> members) {
            var headerFailure = headerFailure(members);
            return headerFailure.map(Validation::refused)
                    .orElseGet(() -> validateFacts(((JsonObject) members.get(FACTS)).members()));
        }

        private static Optional<String> headerFailure(Map<String, JsonValue> members) {
            var undeclared = unknownMember(members.keySet(), OUTPUT_MEMBERS);
            if (undeclared.isPresent()) {
                return Optional.of("the output declares the undeclared member '"
                        + DiagnosticText.sanitize(undeclared.get()) + "'");
            }
            if (!(members.get("format_version") instanceof JsonNumber(var version, boolean integral))
                    || !integral || version.compareTo(BigDecimal.ONE) != 0) {
                return Optional.of("the output does not carry format_version 1");
            }
            if (!(members.get("status") instanceof JsonString(var status))) {
                return Optional.of("the output carries no readable status");
            }
            if (!"succeeded".equals(status)) {
                return Optional.of("the script status is " + DiagnosticText.sanitize(status));
            }
            if (!(members.get("summary") instanceof JsonString(var summary))
                    || summary.isBlank()
                    || summary.codePointCount(0, summary.length()) > MAX_SUMMARY_LENGTH) {
                return Optional.of("the output carries no valid summary");
            }
            if (!(members.get("findings") instanceof JsonList(var findings))) {
                return Optional.of("the output carries no findings list");
            }
            if (!findings.isEmpty()) {
                return Optional.of("the output carries findings although an edge resolver leaves them empty");
            }
            if (!(members.get(FACTS) instanceof JsonObject)) {
                return Optional.of("the output carries no facts object");
            }
            var diagnostics = members.get("diagnostics");
            if (diagnostics != null && !isStringList(diagnostics)) {
                return Optional.of("the output carries an invalid diagnostics list");
            }
            return Optional.empty();
        }

        private static boolean isStringList(JsonValue value) {
            return value instanceof JsonList(var entries)
                    && entries.stream().allMatch(JsonString.class::isInstance);
        }

        private static Validation validateFacts(Map<String, JsonValue> facts) {
            if (!facts.keySet().equals(Set.of("edges"))) {
                return refused("the facts object must carry only the edges key");
            }
            if (!(facts.get("edges") instanceof JsonList(var declarations))) {
                return refused("the facts object carries no edges list");
            }
            var edges = new ArrayList<RawEdge>();
            for (var declaration : declarations) {
                var failure = addEdge(edges, declaration);
                if (failure.isPresent()) {
                    return refused(failure.get());
                }
            }
            return valid(edges);
        }

        private static Optional<String> addEdge(List<RawEdge> edges, JsonValue declaration) {
            if (!(declaration instanceof JsonObject(var edgeMembers))) {
                return Optional.of("an edge entry is not a JSON object");
            }
            var undeclared = unknownMember(edgeMembers.keySet(), EDGE_MEMBERS);
            if (undeclared.isPresent()) {
                return Optional.of("an edge entry declares the undeclared member '"
                        + DiagnosticText.sanitize(undeclared.get()) + "'");
            }
            var from = edgeMembers.get("from");
            var to = edgeMembers.get("to");
            if (!(from instanceof JsonString(var fromValue)) || fromValue.isBlank()
                    || !(to instanceof JsonString(var toValue)) || toValue.isBlank()) {
                return Optional.of("an edge entry carries no from and to module names");
            }
            var detail = edgeMembers.get("detail");
            if (detail == null) {
                edges.add(new RawEdge(fromValue, toValue, null));
                return Optional.empty();
            }
            if (!(detail instanceof JsonString(var text))) {
                return Optional.of("an edge entry carries a non-string detail");
            }
            if (text.codePointCount(0, text.length()) > MAX_DETAIL_LENGTH) {
                return Optional.of("an edge entry detail exceeds " + MAX_DETAIL_LENGTH + " characters");
            }
            edges.add(new RawEdge(fromValue, toValue, text));
            return Optional.empty();
        }

        private static Optional<String> unknownMember(Set<String> members, Set<String> allowed) {
            for (var member : members) {
                if (!allowed.contains(member)) {
                    return Optional.of(member);
                }
            }
            return Optional.empty();
        }
    }
}
