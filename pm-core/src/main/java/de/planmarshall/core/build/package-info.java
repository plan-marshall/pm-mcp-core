/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
/**
 * The build output parsers, the evaluation of a gate, and the compiled artifact pattern table.
 * <p>
 * A parser is a pure function of the log text: it reads the text of one build tool and returns a {@link
 * de.planmarshall.core.build.ParsedBuild} — the diagnostics the tool reported, the status it printed, the test counts it
 * aggregated and the verdict on whether it ran any test at all. The counts and the verdict may not be guessed: an
 * aggregation the parser cannot make is {@link de.planmarshall.core.build.TestCounts.Unmeasured} and carries no number,
 * and a {@code no_tests_ran} verdict needs the tool's own positive marker.
 * <p>
 * The parsers of the package are {@link de.planmarshall.core.build.MavenOutputParser}, {@link
 * de.planmarshall.core.build.GradleOutputParser}, {@link de.planmarshall.core.build.OpenRewriteLogParser}, {@link
 * de.planmarshall.core.build.NpmErrorParser}, {@link de.planmarshall.core.build.TypeScriptOutputParser}, {@link
 * de.planmarshall.core.build.EslintOutputParser}, {@link de.planmarshall.core.build.JestOutputParser}, {@link
 * de.planmarshall.core.build.TapOutputParser} and {@link de.planmarshall.core.build.PyprojectOutputParser}; each is
 * ported from the {@code plan-marshall} parser module of the same tool, and its tests are ported from that module's
 * pytest suite.
 * <p>
 * The package also carries the four native coverage report parsers — {@link de.planmarshall.core.build.JacocoReportParser},
 * {@link de.planmarshall.core.build.CoberturaReportParser}, {@link de.planmarshall.core.build.LcovReportParser} and
 * {@link de.planmarshall.core.build.IstanbulSummaryParser} — over the model {@link
 * de.planmarshall.core.build.CoverageReport} with its {@link de.planmarshall.core.build.CoverageMetrics}, {@link
 * de.planmarshall.core.build.CoverageItem} and {@link de.planmarshall.core.build.CoverageVerdict}. A parser returns a
 * {@link de.planmarshall.core.build.CoverageParseResult}: the parsed report, or a refusal that names the format, never a
 * report of zeros. The threshold verdict and the low-coverage list compare the line percentage only.
 * <p>
 * The package also carries the two native mutation report parsers — {@link
 * de.planmarshall.core.build.PitReportParser} ({@code pit-xml}) and {@link
 * de.planmarshall.core.build.MutationReportJsonParser} ({@code mutation-report-json}) — over the model {@link
 * de.planmarshall.core.build.MutationReport} with its closed {@link de.planmarshall.core.build.MutationStatus} and
 * {@link de.planmarshall.core.build.MutationFormat}, and the id-only registry {@link
 * de.planmarshall.core.build.MutationReportParsers}. Both parsers stream a report within the byte cap of the coverage
 * reports, skip embedded source text, refuse a DTD, a missing, cut, stale or unknown-status report naming the format,
 * and read the report whatever the job's exit code was. Their decisions are {@code core-build/028}.
 * <p>
 * The package also carries {@link de.planmarshall.core.build.UnparsedEvidence}, the bounded, redacted tail of a raw build
 * log and the URI of the full log, which a build that ended {@code failed_unparsed} hands on without inventing a
 * diagnostic.
 * <p>
 * The gate-honesty facts are pure functions of a run: {@link de.planmarshall.core.build.GateScope} computes the scope
 * from the {@code module} argument and names the whole-tree gate set, {@link de.planmarshall.core.build.GateFacts} types
 * the {@code gate_facts} object with its verdict, degraded dimensions, structural limits and uncovered split, and {@link
 * de.planmarshall.core.build.GateFactsWriter} writes it in the schema's order.
 * {@link de.planmarshall.core.build.TestScopeDivergence} resolves the scoped module set, classifies an outcome pair and
 * detects a test selection that excluded a modified module's tests, and {@link
 * de.planmarshall.core.build.SkippedTest} records the tests that skipped themselves.
 * {@link de.planmarshall.core.build.ExaminedPopulation} carries the modules a build log says it compiled and tested, and
 * {@link de.planmarshall.core.build.PopulationCheck} decides whether they cover the modules of the plan's realized
 * footprint.
 * {@link de.planmarshall.core.build.FailureFingerprint} and {@link
 * de.planmarshall.core.build.BaselineVerdictEngine} separate the base's failures from the plan's, fail-closed when the
 * base cannot be used.
 * <p>
 * The category table of the JVM parsers is compiled once, in {@link de.planmarshall.core.build.JvmCategoryPatterns}, and
 * shared by Maven and Gradle. The port reproduces the originals' parsing, and every behaviour it changes on purpose — an
 * {@code [ERROR]} line no pattern recognises is {@link de.planmarshall.core.build.Category#UNRECOGNIZED}, an unmeasured
 * population carries no number, a {@code no_tests_ran} verdict needs the tool's own marker, every test summary block is
 * summed, and a format drift is never read as zero findings — has a fixture of its own and is listed in
 * {@code pm-core/doc/adr/core-build/002} and {@code pm-core/doc/adr/core-build/003}.
 * <p>
 * Specification: {@code doc/specification/job-runtime/03-parsers-and-gates.adoc}. Developer guide:
 * {@code pm-core/doc/developer/core-build.adoc}. The decisions of the package are recorded in
 * {@code pm-core/doc/adr/core-build/}; the coverage model is {@code core-build/005}, and the reader of the coverage
 * reports, its XML hardening and its bounds are {@code core-build/008}. A build log the read cuts reports its Maven
 * test count as unmeasured, never as the tail's alone, and the failing count its tail still shows is one error
 * diagnostic ({@code core-build/011}).
 */
@NullMarked
package de.planmarshall.core.build;

import org.jspecify.annotations.NullMarked;
