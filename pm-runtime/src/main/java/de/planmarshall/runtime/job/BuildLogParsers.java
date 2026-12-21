/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.Diagnostic;
import de.planmarshall.core.build.EslintOutputParser;
import de.planmarshall.core.build.EslintResult;
import de.planmarshall.core.build.GradleOutputParser;
import de.planmarshall.core.build.JestOutputParser;
import de.planmarshall.core.build.MavenOutputParser;
import de.planmarshall.core.build.NpmErrorParser;
import de.planmarshall.core.build.ParsedBuild;
import de.planmarshall.core.build.PyprojectOutputParser;
import de.planmarshall.core.build.Severity;
import de.planmarshall.core.build.TapOutputParser;
import de.planmarshall.core.build.TestCountSummaries;
import de.planmarshall.core.build.TestCounts;
import de.planmarshall.core.build.TypeScriptOutputParser;

/**
 * The compiled build-log parsers of the runtime, each found by its id (Domain Extensions § Catalogues as Data, Build
 * Systems; § Validation).
 * <p>
 * The registry holds the parser of each build system under its wire name: {@code maven}, {@code gradle}, {@code npm}
 * and {@code pyproject}. The npm parser is the marker-dispatched family of npm, TypeScript, ESLint, Jest and TAP. An
 * id that is not registered is answered as empty, and a caller refuses it naming the id; there is no default parser.
 * The {@code project-script} id names the operator's enrolled script and is no compiled parser of this registry.
 * <p>
 * A cut Maven log reports {@link TestCounts.Unmeasured} instead of a tail-only count, because the cut fact reaches
 * the Maven count scan alone: ADR {@code core-build/011} passes the flag to that scan and to no other parser — the
 * other parsers read the text alone — and a parser whose figure a cut can falsify takes it in the same way when a
 * plan touches it. The other parsers read their count lines from the tail too — Gradle, pyproject, Jest and TAP each
 * build a {@link TestCounts} — and the population they derive from the tail is the one carried: measured, or
 * unmeasured by the rule of the parser that derived it. One rule is shared: every parser passes the counts of its
 * measured path to {@link TestCounts#from}, which reports a negative count, a count outside the {@code int} range, a
 * total outside it or a negative per-runner executed count as {@link TestCounts.Unmeasured}. Maven's cut arm returns
 * {@link TestCounts.Unmeasured} before that call, because a cut log's tail is no count of the whole run. Each parser
 * adds rules of its own before that call: Gradle a count figure outside the {@code long} range (read as {@code -1}),
 * a skipped count above its block total or a running sum past {@code Integer.MAX_VALUE}
 * ({@link GradleOutputParser}, {@code extractTestCounts}); Jest a count figure outside the {@code long} range (read as
 * {@code -1}), exact addition, a block whose parts do not add up to its total or a {@code Tests:} summary it cannot
 * read ({@link JestOutputParser}, {@code extractTestCounts}); Maven a count outside the {@code int} range, a skipped
 * count above its total, an ambiguous count line or per-class counts with no summary ({@link MavenOutputParser},
 * {@code CountScan}); pyproject a count figure outside the {@code long} range (read as {@code -1}) or a running sum
 * past {@code Integer.MAX_VALUE} ({@link PyprojectOutputParser}, {@code pytestTestCounts}); and TAP a total present in
 * the log that overflows the {@code long} range, or a total that is not the sum of its parts
 * ({@link TapOutputParser}, {@code SummarySum}). The carried population is deliberate: `BuildLogParsers` itself (the
 * contradiction rule and {@code failingTests}) and `ChangeLedgerRowStep` branch on {@code ParsedBuild.testCounts()},
 * and ADR {@code core-build/011} rejected a tail-only figure no consumer branches on, so the fact is stated rather than
 * added as a field (ADR {@code runtime-job/015}).
 * <p>
 * The population travels beside the contradiction: the result carries the parser's {@link TestCounts} in its three
 * states, so a consumer tells a log with no count line ({@code null}) from one the parser could not aggregate
 * ({@code Unmeasured}) and from a measured figure (ADR {@code runtime-job/015}).
 *
 * @since 0.1
 */
public final class BuildLogParsers {

    /** The implementation id of an enrolled build-log parser project script. */
    public static final String PROJECT_SCRIPT = "project-script";

    private static final String INSTALL_VERB = "install";
    private static final String CLEAN_INSTALL_VERB = "clean-install";
    private static final Pattern TYPESCRIPT_MARKER = Pattern.compile("\\berror TS\\d+\\b");
    private static final Pattern ESLINT_ROW = Pattern.compile("(?m)^[ \\t]*\\d+:\\d+[ \\t]+(?:error|warning)\\b");
    private static final Pattern ESLINT_SUMMARY = Pattern.compile("[✖✗][ \\t]*\\d+[ \\t]+problems?");
    private static final Pattern JEST_MARKER =
            Pattern.compile("(?m)^[ \\t]*(?:PASS|FAIL)[ \\t]+\\S+|^[ \\t]*Tests:[ \\t]+");
    private static final Pattern TAP_MARKER = Pattern.compile("(?m)^(?:TAP version \\d+|1\\.\\.\\d+|(?:not )?ok \\d+)");
    private static final Pattern NPM_MARKER = Pattern.compile("(?m)^(?:npm ERR!|npm error) ");

    private final Map<String, Parser> parsers;

    /**
     * @param parsers the parsers, at most one per id
     * @throws NullPointerException     if the collection, a parser or its id is {@code null}
     * @throws IllegalArgumentException if two parsers share an id
     */
    public BuildLogParsers(Collection<? extends Parser> parsers) {
        Objects.requireNonNull(parsers, "parsers");
        var byId = new LinkedHashMap<String, Parser>();
        for (var parser : parsers) {
            Objects.requireNonNull(parser, "parser");
            var id = Objects.requireNonNull(parser.id(), "parser id");
            if (byId.putIfAbsent(id, parser) != null) {
                throw new IllegalArgumentException("a second build-log parser is registered under the id '%s'"
                        .formatted(id));
            }
        }
        this.parsers = Collections.unmodifiableMap(byId);
    }

    /** @return the registry of the four compiled build-log parsers */
    public static BuildLogParsers compiled() {
        return new BuildLogParsers(List.of(
                parser("maven", (verb, output, cut) -> Optional.of(result(MavenOutputParser.parse(output, cut))),
                        TestCountSummaries::isMavenSummary),
                parser("gradle", (verb, output, cut) -> Optional.of(result(GradleOutputParser.parse(output))),
                        TestCountSummaries::isGradleSummary),
                parser("npm", BuildLogParsers::npm, TestCountSummaries::isNpmSummary),
                parser("pyproject", (verb, output, cut) -> Optional.of(result(PyprojectOutputParser.parse(output))),
                        TestCountSummaries::isPyprojectSummary)));
    }

    private static Parser parser(String id, Parse parse, Predicate<Diagnostic> summary) {
        return new Parser() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public Optional<JobEvidence.ParseResult> parse(String verb, String output, boolean outputCut) {
                return parse.parse(verb, output, outputCut);
            }

            @Override
            public boolean isTestCountSummary(Diagnostic diagnostic) {
                return summary.test(diagnostic);
            }
        };
    }

    /**
     * Whether a diagnostic is a test-count summary line of any registered parser rather than a located failure. The
     * rule belongs to the parser registry, so a Maven {@code Tests run:} line, a Gradle
     * {@code N tests completed, M failed} line and a Jest {@code Tests: ... total} line are all recognised.
     *
     * @param diagnostic the diagnostic to classify
     * @return whether any registered parser counts the diagnostic as its test-count summary
     */
    public boolean isTestCountSummary(Diagnostic diagnostic) {
        Objects.requireNonNull(diagnostic, "diagnostic");
        return parsers.values().stream().anyMatch(parser -> parser.isTestCountSummary(diagnostic));
    }

    /**
     * @param id the id of a build-log parser
     * @return the parser registered under the id; empty if none is
     */
    public Optional<Parser> find(String id) {
        return Optional.ofNullable(parsers.get(id));
    }

    /**
     * @param id the id of a build-log parser
     * @return the parser registered under the id
     * @throws IllegalArgumentException if no parser is registered under the id, naming the id
     */
    public Parser require(String id) {
        var parser = parsers.get(id);
        if (parser == null) {
            throw new IllegalArgumentException("The build-log parser id '%s' is not registered".formatted(id));
        }
        return parser;
    }

    /**
     * @return the registered ids, in the order the parsers were passed
     */
    public Set<String> ids() {
        return parsers.keySet();
    }

    private static Optional<JobEvidence.ParseResult> npm(String verb, String output, boolean outputCut) {
        if (TYPESCRIPT_MARKER.matcher(output).find()) {
            return Optional.of(result(TypeScriptOutputParser.parse(output)));
        }
        if (ESLINT_ROW.matcher(output).find() || ESLINT_SUMMARY.matcher(output).find()) {
            EslintResult eslint = EslintOutputParser.parse(output);
            return Optional.of(result(eslint.build(), eslint.problems() != null && eslint.problems().errors() > 0));
        }
        if (JEST_MARKER.matcher(output).find()) {
            return Optional.of(result(JestOutputParser.parse(output)));
        }
        if (TAP_MARKER.matcher(output).find()) {
            return Optional.of(result(TapOutputParser.parse(output)));
        }
        if (NPM_MARKER.matcher(output).find() || NpmErrorParser.INSTALL_SUMMARY.matcher(output).find()) {
            return Optional.of(result(NpmErrorParser.parse(output), false, installVerb(verb)));
        }
        return Optional.empty();
    }

    private static boolean installVerb(String verb) {
        return INSTALL_VERB.equals(verb) || CLEAN_INSTALL_VERB.equals(verb);
    }

    private static JobEvidence.ParseResult result(ParsedBuild build) {
        return result(build, false);
    }

    private static JobEvidence.ParseResult result(ParsedBuild build, boolean unplacedErrors) {
        return result(build, unplacedErrors, true);
    }

    private static JobEvidence.ParseResult result(ParsedBuild build, boolean unplacedErrors, boolean markerAdmitted) {
        var contradicting = build.diagnostics().stream()
                .anyMatch(diagnostic -> diagnostic.severity() == Severity.ERROR)
                || unplacedErrors || failingTests(build.testCounts());
        return new JobEvidence.ParseResult(markerAdmitted && build.successMarker(), build.diagnostics().size(),
                contradicting, null, build.testCounts());
    }

    private static boolean failingTests(@Nullable TestCounts counts) {
        return counts instanceof TestCounts.Measured measured && measured.failed() > 0;
    }

    /** A compiled build-log parser by its id. */
    public interface Parser {

        /** @return the id of the parser, the build system's wire name */
        String id();

        /**
         * @param verb        the verb of the job's budget key
         * @param output      the job's output after its launch report
         * @param outputCut   whether the job log was cut
         * @return what the parser found, or empty when the log carries no marker of any tool of the parser
         */
        Optional<JobEvidence.ParseResult> parse(String verb, String output, boolean outputCut);

        /**
         * @param diagnostic a diagnostic parsed from this parser's log
         * @return whether the diagnostic is this parser's test-count summary line, not a located failure
         */
        boolean isTestCountSummary(Diagnostic diagnostic);
    }

    @FunctionalInterface
    private interface Parse {
        Optional<JobEvidence.ParseResult> parse(String verb, String output, boolean outputCut);
    }
}
