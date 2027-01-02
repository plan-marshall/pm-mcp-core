/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The start's new {@code core.spi} ports and their carried data: the credential identity, the grant question, the
 * epic-row and plan-location predicates, the provider read result and its views.
 */
@DisplayName("Start ports and carried data")
class StartPortsTest {

    @Test
    @DisplayName("Should resolve the operator login of a credential identity")
    void resolvesCredentialIdentity() {
        var app = new CredentialIdentity("github", "app-bot", "operator");
        var direct = new CredentialIdentity("gitlab", "operator", null);

        assertEquals("operator", app.effectiveOperatorLogin(), "An App should use the operator login");
        assertEquals(Optional.of("operator"), app.reportedOperatorLogin(), "An App should report its operator login");
        assertEquals("operator", direct.effectiveOperatorLogin(), "A direct credential should use its login");
        assertEquals(Optional.empty(), direct.reportedOperatorLogin(), "A direct credential reports no operator");
        assertThrows(NullPointerException.class, () -> new CredentialIdentity(null, "login", null),
                "A null forge should be refused");
        assertThrows(NullPointerException.class, () -> new CredentialIdentity("forge", null, null),
                "A null login should be refused");
    }

    @Test
    @DisplayName("Should validate the grant question and default to no grant")
    void validatesGrantQuestion() {
        var planRequest = GrantCheckPort.Request.builder().target("https://github.com/o/r").access("read")
                .planId("plan").build();
        var entryRequest = GrantCheckPort.Request.builder().target("https://github.com/o/r").access("read")
                .entryId("ent-1").build();

        assertEquals("plan", planRequest.planId(), "A plan request should carry its plan id");
        assertEquals("ent-1", entryRequest.entryId(), "An entry request should carry its entry id");
        assertFalse(GrantCheckPort.none().isGranted(planRequest), "The empty port should grant nothing");
        var withoutId = GrantCheckPort.Request.builder().target("https://github.com/o/r").access("read");
        var bothIds = GrantCheckPort.Request.builder().target("https://github.com/o/r").access("read")
                .planId("plan").entryId("ent-1");
        assertThrows(IllegalArgumentException.class, withoutId::build,
                "A request without either id should be refused");
        assertThrows(IllegalArgumentException.class, bothIds::build,
                "A request with both ids should be refused");
    }

    @Test
    @DisplayName("Should name the locations of a plan by their wire names")
    void namesThePlanLocations() {
        assertEquals(List.of("free", "live", "archived", "deleted", "unreadable", "live", "archived", "deleted",
                        "unreadable"),
                Arrays.stream(PlanLocationPort.Location.values()).map(PlanLocationPort.Location::wireName).toList(),
                "The locations should carry their wire names");
        assertEquals(List.of(false, false, false, false, false, true, true, true, true),
                Arrays.stream(PlanLocationPort.Location.values()).map(PlanLocationPort.Location::epic).toList(),
                "The epic places should be the epic locations alone");
    }

    @Test
    @DisplayName("Should ship no port that admits what it did not read")
    void portsHaveNoOpenDefault() {
        var defaults = Stream.of(PlanLocationPort.class, EpicQueueRowPort.class, GrantCheckPort.class)
                .flatMap(port -> Arrays.stream(port.getDeclaredMethods()))
                .filter(method -> Modifier.isStatic(method.getModifiers()) && !method.isSynthetic())
                .map(method -> method.getDeclaringClass().getSimpleName() + "." + method.getName()).toList();

        // GrantCheckPort.none() grants nothing, so it fails closed.
        assertEquals(List.of("GrantCheckPort.none"), defaults, "Only the closed default should be shipped");
    }

    @Test
    @DisplayName("Should carry the provider read result and validate its closed causes")
    void carriesProviderReadResult() {
        var ok = ProviderReadResult.ok("value");
        var failed = ProviderReadResult.failed("not_found");
        var limited = new ProviderReadResult.Failed<>("rate_limited", "slow", "2026-12-18T00:00:00Z");

        assertEquals(Optional.of("value"), ok.valueIfPresent(), "A success should show its value");
        assertEquals(Optional.empty(), failed.valueIfPresent(), "A failure should show no value");
        assertEquals("rate_limited", limited.reason(), "The cause should be kept");
        assertEquals("2026-12-18T00:00:00Z", limited.resetsAt(), "The reset should be kept");
        assertThrows(NullPointerException.class, () -> new ProviderReadResult.Ok<>(null),
                "A null success value should be refused");
        assertThrows(NullPointerException.class, () -> ProviderReadResult.failed(null),
                "A null failure cause should be refused");
        assertThrows(IllegalArgumentException.class, () -> ProviderReadResult.failed("timeout"),
                "A cause outside the closed set should be refused");
        assertThrows(IllegalArgumentException.class, () -> ProviderReadResult.failed("rate_limited"),
                "A rate-limited failure without reset should be refused");
        assertThrows(IllegalArgumentException.class,
                () -> new ProviderReadResult.Failed<>("rate_limited", "slow", "not-an-instant"),
                "A malformed rate-limit reset should be refused");
        assertThrows(IllegalArgumentException.class,
                () -> new ProviderReadResult.Failed<>("not_found", "gone", "2026-12-18T00:00:00Z"),
                "A non-rate-limited reset instant should be refused");
    }

    @Test
    @DisplayName("Should carry the issue and pull-request views as immutable data")
    void carriesProviderViews() {
        var issue = IssueView.builder().url("https://github.com/o/r/issues/1").title("title").body("body")
                .state("open").labels(List.of("bug")).milestone("1.0").assignees(List.of("operator"))
                .publicIssue(true).build();
        var pullRequest = PullRequestView.builder().url("https://github.com/o/r/pull/1")
                .state(PullRequestView.State.OPEN).title("title").body("body").author("operator")
                .baseBranch("main").headBranch("feature").headSha("abc").headWritable(true)
                .changedPaths(List.of("src/A.java")).changedPathsComplete(true).build();

        assertEquals("1.0", issue.milestone(), "The issue milestone should be kept");
        assertEquals(List.of("bug"), issue.labels(), "The issue labels should be kept");
        assertTrue(issue.publicIssue(), "The public issue flag should be kept");
        assertEquals(PullRequestView.State.OPEN, pullRequest.state(), "The pull request state should be kept");
        assertEquals(List.of("src/A.java"), pullRequest.changedPaths(), "The changed paths should be kept");
        var issueWithoutLabels = IssueView.builder().url("https://x").title("t").body("b").state("open")
                .labels(null).assignees(List.of());
        var pullRequestWithoutPaths = PullRequestView.builder().url("https://x")
                .state(PullRequestView.State.OPEN).title("t").body("b").author("a").baseBranch("main")
                .headBranch("feature").headSha("abc").headWritable(true).changedPaths(null);
        assertThrows(NullPointerException.class, issueWithoutLabels::build,
                "A null issue label list should be refused");
        assertThrows(NullPointerException.class, pullRequestWithoutPaths::build,
                "A null changed path list should be refused");
    }
}
