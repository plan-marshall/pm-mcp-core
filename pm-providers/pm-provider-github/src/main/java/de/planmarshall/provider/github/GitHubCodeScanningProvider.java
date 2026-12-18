/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.github;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.analysis.AnalysisCallResult;
import de.planmarshall.core.analysis.AnalysisOutcome;
import de.planmarshall.core.analysis.AnalysisResult;
import de.planmarshall.core.analysis.AnalysisResult.CountStatus;
import de.planmarshall.core.analysis.AnalysisStatus;
import de.planmarshall.core.analysis.CodeAnalysisProvider;
import de.planmarshall.core.analysis.Completeness;
import de.planmarshall.core.findings.Disposition;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingResponder;
import de.planmarshall.core.findings.FindingScope;
import de.planmarshall.core.findings.FindingSourceKey;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ResolveState;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.SuppressReason;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.findings.TransmitReason;
import de.planmarshall.provider.ci.CheckRuns;
import de.planmarshall.provider.ci.CiProvider;
import de.planmarshall.provider.ci.PullRequestObservation;
import de.planmarshall.provider.ci.PullRequestRef;
import de.planmarshall.provider.ci.RepositoryRef;
import de.planmarshall.provider.http.Result;

/**
 * The {@code github-code-scanning} code analysis provider: the code analysis contract of {@code pm-core} over the
 * GitHub code scanning reads of {@link GitHubClient}. The adapter is bound to one repository and the configured tool
 * names; it never runs a tool and never answers {@code not_run}.
 * <p>
 * A configured tool that uploaded no analysis of the head commit is never read as clean: while the head's CI is not
 * complete — including a complete check read that holds no check at all, the checks of the head not being registered
 * yet — the status is {@code running}; once {@code ci.checks} reports the head's CI complete (a complete read that
 * holds at least one check and whose checks all completed) the status is {@code undecidable}, naming the tool in the
 * analysis result's provider-owned {@code analysis_ref} identifier. An analysis whose tool is not the configured tool
 * is not that tool's report. An analysis that reports errors, and a repository whose code scanning is not enabled, are
 * {@code undecidable} too. The issues are the open alerts of the configured tools that are no base-branch alert: an
 * alert is excluded as the base branch's only when at least one instance, read completely, lies on the base branch's
 * reference (the observation's {@code baseBranch}); an alert with no instance on the base reference stays a finding of
 * the pull request whatever its first instance, and an alert of an unconfigured tool is no issue. An open configured
 * alert whose complete instances read is empty marks the issue read incomplete, so the status is never {@code passed}
 * while such an alert exists.
 * <p>
 * As a {@link FindingResponder} under the same key, the adapter transmits a {@code SUPPRESS} disposition as a GitHub
 * code scanning alert dismissal carrying the plan id and the reason; a finding the repository already has on its base
 * branch, a duplicate suppression, and a {@code FIX} or {@code ACCEPT} disposition transmit nothing.
 *
 * @since 0.1
 */
public final class GitHubCodeScanningProvider implements CodeAnalysisProvider, FindingResponder {

    /** The provider id: the adapter's id, the findings' provider and its registry key. */
    public static final String PROVIDER_ID = "github-code-scanning";

    private static final String MARKER_SEPARATOR = ":";
    private static final int DISMISSAL_COMMENT_MAX_LENGTH = 280;
    private static final int ANALYSIS_REF_MAX_LENGTH = 256;

    private final RepositoryRef repository;
    private final List<String> tools;
    private final GitHubClient reader;
    private final GitHubClient writer;
    private final CiProvider ci;
    private final String planId;
    private final Clock clock;

    /**
     * The outcome of one dismissal attempt: the closed transmission outcome and its reason.
     *
     * @param outcome the transmission outcome
     * @param reason  the reason the transmission did not fully succeed; {@code null} when the outcome is
     *                {@link TransmitOutcome#SENT}
     */
    public record Dismissal(TransmitOutcome outcome, @Nullable TransmitReason reason) {

        /**
         * @throws NullPointerException if the outcome is {@code null}
         */
        public Dismissal {
            Objects.requireNonNull(outcome, "outcome");
        }
    }

    /**
     * @param repository the repository the adapter reads; its forge is {@code github}
     * @param tools      the configured SARIF tool names, non-empty and each non-blank
     * @param reader     the GitHub client authenticated for {@link GitHubOperation#CODE_SCANNING_READ}
     * @param writer     the GitHub client authenticated with the user access token for the dismissal
     *                   ({@link GitHubOperation#CODE_SCANNING_DISMISS})
     * @param ci         the CI provider of the module, the source of the head's {@code ci.checks} read and of the
     *                   pull request observation ({@code prObserve}) that names the base branch reference
     * @param planId     the id of the plan the dismissal comment names, non-blank
     * @param clock      the clock of the observation and finding creation instants
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the repository is not a GitHub repository, the tool list is empty or
     *                                  carries a blank name, or the plan id is blank
     */
    public GitHubCodeScanningProvider(RepositoryRef repository, List<String> tools, GitHubClient reader,
            GitHubClient writer, CiProvider ci, String planId, Clock clock) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.reader = Objects.requireNonNull(reader, "reader");
        this.writer = Objects.requireNonNull(writer, "writer");
        this.ci = Objects.requireNonNull(ci, "ci");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (!GitHubCiProvider.PROVIDER_ID.equals(repository.forge())) {
            throw new IllegalArgumentException("the code scanning adapter reads a github repository");
        }
        var copied = List.copyOf(Objects.requireNonNull(tools, "tools"));
        if (copied.isEmpty() || copied.stream().anyMatch(tool -> tool == null || tool.isBlank())) {
            throw new IllegalArgumentException("the configured tools are a non-empty list of tool names");
        }
        this.tools = copied;
        if (Objects.requireNonNull(planId, "planId").isBlank()) {
            throw new IllegalArgumentException("the plan id is never blank");
        }
        this.planId = planId;
    }

    @Override
    public String id() {
        return PROVIDER_ID;
    }

    @Override
    public AnalysisCallResult<AnalysisResult> status(FindingScope target) {
        if (target.kind() != FindingScope.Kind.PULL_REQUEST) {
            return AnalysisCallResult.status(AnalysisOutcome.OK, undecidable(target, "pull-request-required"));
        }
        var analyses = new LinkedHashMap<String, List<CodeScanningAlert.Analysis>>();
        Optional<AnalysisCallResult<AnalysisResult>> failure = readAnalyses(target, analyses);
        if (failure.isPresent()) {
            return failure.get();
        }
        failure = inspectAnalyses(target, analyses);
        if (failure.isPresent()) {
            return failure.get();
        }
        IssueAnswer answer = readIssues(target);
        return switch (answer) {
            case IssueFailure(var outcome) -> AnalysisCallResult.status(outcome, null);
            case IssueNotEnabled _ -> AnalysisCallResult.status(AnalysisOutcome.OK,
                    undecidable(target, "code-scanning-not-enabled"));
            case IssueOk(var findings, var completeness) -> statusOfIssues(target, findings, completeness);
        };
    }

    private Optional<AnalysisCallResult<AnalysisResult>> readAnalyses(FindingScope target,
            Map<String, List<CodeScanningAlert.Analysis>> into) {
        for (String tool : tools) {
            Result<CodeScanningRead> read = reader.codeScanningAnalyses(repository.ownerOrPath(), repository.name(),
                    target.commitSha(), tool);
            if (!read.isOk()) {
                return Optional.of(AnalysisCallResult.status(outcomeOf(read), null));
            }
            if (read.value() instanceof CodeScanningRead.NotEnabled) {
                return Optional.of(AnalysisCallResult.status(AnalysisOutcome.OK,
                        undecidable(target, "code-scanning-not-enabled")));
            }
            var available = (CodeScanningRead.Available<List<CodeScanningAlert.Analysis>>) read.value();
            if (!available.complete()) {
                return Optional.of(AnalysisCallResult.status(AnalysisOutcome.OK,
                        undecidable(target, "incomplete-analysis-read")));
            }
            into.put(tool, available.value());
        }
        return Optional.empty();
    }

    private record ToolInspection(boolean headSeen, @Nullable AnalysisCallResult<AnalysisResult> failure) {
    }

    private ToolInspection inspectTool(FindingScope target, String tool,
            List<CodeScanningAlert.Analysis> analyses) {
        boolean headSeen = false;
        for (CodeScanningAlert.Analysis analysis : analyses) {
            if (!tool.equals(analysis.tool()) || !analysis.commitSha().equals(target.commitSha())) {
                continue;
            }
            headSeen = true;
            if (analysis.errors()) {
                return new ToolInspection(true, AnalysisCallResult.status(AnalysisOutcome.OK,
                        undecidable(target, "analysis-errors" + MARKER_SEPARATOR + tool)));
            }
        }
        return new ToolInspection(headSeen, null);
    }

    private Optional<AnalysisCallResult<AnalysisResult>> inspectAnalyses(FindingScope target,
            Map<String, List<CodeScanningAlert.Analysis>> analyses) {
        var missing = new LinkedHashSet<String>();
        for (var entry : analyses.entrySet()) {
            ToolInspection inspection = inspectTool(target, entry.getKey(), entry.getValue());
            if (inspection.failure() != null) {
                return Optional.of(inspection.failure());
            }
            if (!inspection.headSeen()) {
                missing.add(entry.getKey());
            }
        }
        if (missing.isEmpty()) {
            return Optional.empty();
        }
        Result<CheckRuns> checks = ci.checks(repository, target.commitSha());
        if (!checks.isOk()) {
            return Optional.of(AnalysisCallResult.status(outcomeOf(checks), null));
        }
        if (!ciComplete(Objects.requireNonNull(checks.value()))) {
            return Optional.of(AnalysisCallResult.status(AnalysisOutcome.OK, running(target)));
        }
        return Optional.of(AnalysisCallResult.status(AnalysisOutcome.OK,
                undecidable(target, "missing-analysis" + MARKER_SEPARATOR + String.join(",", missing))));
    }

    private AnalysisCallResult<AnalysisResult> statusOfIssues(FindingScope target, List<Finding> findings,
            Completeness completeness) {
        if (completeness == Completeness.INCOMPLETE) {
            return AnalysisCallResult.status(AnalysisOutcome.OK, undecidable(target, "incomplete-issue-read"));
        }
        long count = findings.size();
        if (count > 0) {
            return AnalysisCallResult.status(AnalysisOutcome.OK, result(target, AnalysisStatus.FINDINGS, count, count));
        }
        return AnalysisCallResult.status(AnalysisOutcome.OK, result(target, AnalysisStatus.PASSED, 0L, 0));
    }

    private AnalysisResult result(FindingScope target, AnalysisStatus status, @Nullable Long count,
            long issuesFetched) {
        return AnalysisResult.builder().formatVersion(AnalysisResult.FORMAT_VERSION).provider(PROVIDER_ID).target(target)
                .status(status).gate(null)
                .countStatus(count == null ? CountStatus.INDETERMINATE : CountStatus.MEASURED)
                .newCodeIssueCount(count).issuesFetched(issuesFetched).workPerformed(false).analysisRef(null)
                .observedAt(clock.instant()).build();
    }

    private AnalysisResult running(FindingScope target) {
        return result(target, AnalysisStatus.RUNNING, null, 0);
    }

    private AnalysisResult undecidable(FindingScope target, String marker) {
        return AnalysisResult.builder().formatVersion(AnalysisResult.FORMAT_VERSION).provider(PROVIDER_ID).target(target)
                .status(AnalysisStatus.UNDECIDABLE).gate(null).countStatus(CountStatus.INDETERMINATE)
                .newCodeIssueCount(null).issuesFetched(0).workPerformed(false)
                .analysisRef(boundedMarker(marker)).observedAt(clock.instant()).build();
    }

    private static String boundedMarker(String marker) {
        return marker.length() <= ANALYSIS_REF_MAX_LENGTH ? marker : marker.substring(0, ANALYSIS_REF_MAX_LENGTH);
    }

    private static boolean ciComplete(CheckRuns runs) {
        return runs.completeness().complete() && !runs.checks().isEmpty()
                && runs.checks().stream().allMatch(check -> check.state() == CheckRuns.State.COMPLETED);
    }

    @Override
    public AnalysisCallResult<List<Finding>> issues(FindingScope target) {
        if (target.kind() != FindingScope.Kind.PULL_REQUEST) {
            return AnalysisCallResult.issues(AnalysisOutcome.OK, List.of(), Completeness.INCOMPLETE);
        }
        IssueAnswer answer = readIssues(target);
        return switch (answer) {
            case IssueOk(var findings, var completeness) -> AnalysisCallResult.issues(AnalysisOutcome.OK, findings,
                    completeness);
            case IssueNotEnabled _ -> AnalysisCallResult.issues(AnalysisOutcome.OK, List.of(),
                    Completeness.INCOMPLETE);
            case IssueFailure(var outcome) -> AnalysisCallResult.issues(outcome, null, null);
        };
    }

    private sealed interface IssueAnswer permits IssueOk, IssueNotEnabled, IssueFailure {
    }

    private record IssueOk(List<Finding> findings, Completeness completeness) implements IssueAnswer {
    }

    private record IssueNotEnabled() implements IssueAnswer {
    }

    private record IssueFailure(AnalysisOutcome outcome) implements IssueAnswer {
    }

    private IssueAnswer readIssues(FindingScope target) {
        int prNumber = Objects.requireNonNull(target.prNumber(), "pr_number");
        Set<String> configured = Set.copyOf(tools);
        Result<CodeScanningRead> alertsRead = reader.codeScanningAlerts(repository.ownerOrPath(), repository.name(),
                pullRequestRef(prNumber), configured);
        if (!alertsRead.isOk()) {
            return new IssueFailure(outcomeOf(alertsRead));
        }
        if (alertsRead.value() instanceof CodeScanningRead.NotEnabled) {
            return new IssueNotEnabled();
        }
        var availableAlerts = (CodeScanningRead.Available<List<CodeScanningAlert>>) alertsRead.value();
        Result<String> baseRead = baseBranchReference(prNumber, availableAlerts.value(), configured);
        if (!baseRead.isOk()) {
            return new IssueFailure(outcomeOf(baseRead));
        }
        String baseRef = Objects.requireNonNull(baseRead.value());
        boolean complete = availableAlerts.complete();
        var findings = new ArrayList<Finding>();
        for (CodeScanningAlert alert : availableAlerts.value()) {
            if (!configured.contains(alert.tool())) {
                continue;
            }
            AlertRead read = readAlert(alert, baseRef, prNumber);
            if (read instanceof AlertFailure(var failure)) {
                return failure;
            }
            if (read instanceof AlertFound(var alertComplete, var finding)) {
                complete = complete && alertComplete;
                findings.add(finding);
            } else if (read instanceof AlertSkipped(var alertComplete)) {
                complete = complete && alertComplete;
            }
        }
        return new IssueOk(List.copyOf(findings), complete ? Completeness.COMPLETE : Completeness.INCOMPLETE);
    }

    private sealed interface AlertRead permits AlertFound, AlertSkipped, AlertFailure {
    }

    private record AlertFound(boolean complete, Finding finding) implements AlertRead {
    }

    private record AlertSkipped(boolean complete) implements AlertRead {
    }

    private record AlertFailure(IssueAnswer failure) implements AlertRead {
    }

    private AlertRead readAlert(CodeScanningAlert alert, String baseRef, int prNumber) {
        Result<CodeScanningRead> instancesRead = reader.codeScanningAlertInstances(repository.ownerOrPath(),
                repository.name(), alert.number());
        if (!instancesRead.isOk()) {
            return new AlertFailure(new IssueFailure(outcomeOf(instancesRead)));
        }
        if (instancesRead.value() instanceof CodeScanningRead.NotEnabled) {
            return new AlertFailure(new IssueNotEnabled());
        }
        var instances = (CodeScanningRead.Available<List<CodeScanningAlert.Instance>>) instancesRead.value();
        boolean complete = instances.complete() && !instances.value().isEmpty();
        boolean liesOnBase = instances.complete()
                && instances.value().stream().anyMatch(instance -> baseRef.equals(instance.ref()));
        return liesOnBase ? new AlertSkipped(complete) : new AlertFound(complete, findingOf(alert, prNumber));
    }

    private Result<String> baseBranchReference(int prNumber, List<CodeScanningAlert> alerts, Set<String> configured) {
        if (alerts.stream().noneMatch(alert -> configured.contains(alert.tool()))) {
            return Result.ok("");
        }
        Result<PullRequestObservation> observation = ci.prObserve(new PullRequestRef(repository, prNumber));
        if (!observation.isOk()) {
            return observation.asFailure();
        }
        String baseBranch = Objects.requireNonNull(observation.value()).baseBranch();
        return Result.ok(baseBranch.startsWith("refs/") ? baseBranch : "refs/heads/" + baseBranch);
    }

    private Finding findingOf(CodeScanningAlert alert, int prNumber) {
        return Finding.builder()
                .formatVersion(Finding.FORMAT_VERSION)
                .findingId("F-" + alert.number())
                .source(FindingSourceKind.ANALYSIS)
                .provider(PROVIDER_ID)
                .providerRef(Finding.ProviderRef.builder().prNumber(prNumber).issueKey(String.valueOf(alert.number()))
                        .build())
                .ruleId(alert.tool() + "/" + alert.ruleId())
                .severity(severityOf(alert))
                .blocking(true)
                .status(FindingStatus.OPEN)
                .resolution(Resolution.PENDING)
                .filePath(alert.path())
                .line(alert.line())
                .summary(alert.message())
                .body(alert.help())
                .transmitOutcome(TransmitOutcome.PENDING)
                .resolveState(ResolveState.NOT_APPLICABLE)
                .createdAt(clock.instant())
                .build();
    }

    static Severity severityOf(CodeScanningAlert alert) {
        Optional<Severity> fromSecurity = switch (lower(alert.securitySeverity())) {
            case "critical" -> Optional.of(Severity.CRITICAL);
            case "high" -> Optional.of(Severity.MAJOR);
            case "medium" -> Optional.of(Severity.MINOR);
            case "low" -> Optional.of(Severity.INFO);
            default -> Optional.empty();
        };
        if (fromSecurity.isPresent()) {
            return fromSecurity.get();
        }
        return switch (lower(alert.ruleLevel())) {
            case "error" -> Severity.MAJOR;
            case "warning" -> Severity.MINOR;
            default -> Severity.INFO;
        };
    }

    private static String lower(@Nullable String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static boolean onPullRequest(CodeScanningAlert.Instance instance, int prNumber) {
        String ref = instance.ref();
        return ref.equals("refs/pull/" + prNumber + "/head") || ref.equals(pullRequestRef(prNumber));
    }

    static String pullRequestRef(int prNumber) {
        return "refs/pull/" + prNumber + "/merge";
    }

    @Override
    public FindingSourceKey key() {
        return FindingSourceKey.analysis(PROVIDER_ID);
    }

    @Override
    public void respond(Finding finding, Disposition disposition, String reason) {
        transmit(finding, disposition, reason);
    }

    /**
     * Transmits the disposition of one finding on the provider and answers its transmission outcome. Only a
     * {@link Disposition#SUPPRESS} with a transmittable {@link SuppressReason} is sent, as a dismissal of the alert
     * after re-reading its instances: a dismissal is sent only when every instance of a complete, non-empty instances
     * read lies on the finding's pull request ({@code refs/pull/<n>/merge} or {@code refs/pull/<n>/head}); an alert
     * with any instance off the pull request, an empty or incomplete or failed instances read, and a refused
     * dismissal are never a success.
     *
     * @param finding     the finding to answer
     * @param disposition the disposition of triage
     * @param reason      the reason the dismissal carries
     * @return the transmission outcome and its reason; the reason is {@code null} for {@link TransmitOutcome#SENT}
     * @throws NullPointerException if an argument is {@code null}
     */
    public Dismissal transmit(Finding finding, Disposition disposition, String reason) {
        Objects.requireNonNull(finding, "finding");
        Objects.requireNonNull(disposition, "disposition");
        Objects.requireNonNull(reason, "reason");
        if (disposition != Disposition.SUPPRESS) {
            return new Dismissal(TransmitOutcome.NOT_SENT, TransmitReason.NOTHING_TO_TRANSMIT);
        }
        SuppressReason suppressReason = finding.suppressReason();
        if (suppressReason == null) {
            return new Dismissal(TransmitOutcome.NOT_SENT, TransmitReason.NOTHING_TO_TRANSMIT);
        }
        Optional<String> dismissedReason = dismissedReason(suppressReason);
        if (dismissedReason.isEmpty()) {
            return new Dismissal(TransmitOutcome.NOT_SENT, TransmitReason.NOTHING_TO_TRANSMIT);
        }
        Finding.ProviderRef ref = finding.providerRef();
        if (ref == null || ref.issueKey() == null || ref.issueKey().isBlank()) {
            return new Dismissal(TransmitOutcome.SKIPPED_NO_ADDRESS, TransmitReason.NO_PROVIDER_ADDRESS);
        }
        int alertNumber;
        try {
            alertNumber = Integer.parseInt(ref.issueKey());
        } catch (NumberFormatException _) {
            return new Dismissal(TransmitOutcome.SKIPPED_NO_ADDRESS, TransmitReason.NO_PROVIDER_ADDRESS);
        }
        if (alertNumber < 1) {
            return new Dismissal(TransmitOutcome.SKIPPED_NO_ADDRESS, TransmitReason.NO_PROVIDER_ADDRESS);
        }
        if (ref.prNumber() == null) {
            return new Dismissal(TransmitOutcome.NOT_SENT, TransmitReason.PR_NUMBER_UNRECORDED);
        }
        Result<CodeScanningRead> instancesRead = reader.codeScanningAlertInstances(repository.ownerOrPath(),
                repository.name(), alertNumber);
        if (!instancesRead.isOk()) {
            return new Dismissal(TransmitOutcome.NOT_SENT, transmitReason(instancesRead));
        }
        if (instancesRead.value() instanceof CodeScanningRead.NotEnabled) {
            return new Dismissal(TransmitOutcome.NOT_SENT, TransmitReason.PROVIDER_REJECTED);
        }
        var instances = (CodeScanningRead.Available<List<CodeScanningAlert.Instance>>) instancesRead.value();
        if (!instances.complete()) {
            return new Dismissal(TransmitOutcome.NOT_SENT, TransmitReason.PROVIDER_UNREACHABLE);
        }
        if (instances.value().isEmpty()
                || instances.value().stream().anyMatch(instance -> !onPullRequest(instance, ref.prNumber()))) {
            return new Dismissal(TransmitOutcome.NOT_SENT, TransmitReason.BELONGS_TO_OTHER_PR);
        }
        Result<Boolean> written = writer.dismissCodeScanningAlert(repository.ownerOrPath(), repository.name(),
                alertNumber, dismissedReason.get(), dismissalComment(reason));
        return written.isOk() ? new Dismissal(TransmitOutcome.SENT, null)
                : new Dismissal(TransmitOutcome.NOT_SENT, transmitReason(written));
    }

    private static Optional<String> dismissedReason(SuppressReason reason) {
        return switch (reason) {
            case CLAIM_REFUTED -> Optional.of("false positive");
            case RULE_EXCEPTION, GENERATED_CODE, TOOL_LIMITATION -> Optional.of("won't fix");
            case DUPLICATE -> Optional.empty();
        };
    }

    private String dismissalComment(String reason) {
        String comment = "plan " + planId + ": " + reason;
        return comment.length() <= DISMISSAL_COMMENT_MAX_LENGTH ? comment
                : comment.substring(0, DISMISSAL_COMMENT_MAX_LENGTH);
    }

    private static TransmitReason transmitReason(Result<?> result) {
        return switch (result.outcome()) {
            case AUTH_FAILED, PERMISSION_DENIED, REJECTED -> TransmitReason.PROVIDER_REJECTED;
            default -> TransmitReason.PROVIDER_UNREACHABLE;
        };
    }

    private static AnalysisOutcome outcomeOf(Result<?> result) {
        return switch (result.outcome()) {
            case AUTH_FAILED -> AnalysisOutcome.AUTH_FAILED;
            case PERMISSION_DENIED -> AnalysisOutcome.PERMISSION_DENIED;
            default -> AnalysisOutcome.PROVIDER_UNAVAILABLE;
        };
    }
}
