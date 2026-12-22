/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.land;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;


import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.EpicLandingPort;
import de.planmarshall.core.spi.EpicLandingPort.OpenPullRequest;
import de.planmarshall.core.spi.EpicLandingPort.OpenRequest;
import de.planmarshall.core.spi.RemovalRequest;
import de.planmarshall.core.spi.ShortLandingGitPort;
import de.planmarshall.core.spi.ShortLandingGitPort.PrepareRequest;
import de.planmarshall.core.spi.ShortLandingGitPort.Result;
import de.planmarshall.core.spi.ShortLandingKind;
import de.planmarshall.workflow.land.ShortLanding.Landed;
import de.planmarshall.workflow.land.ShortLanding.Left;
import de.planmarshall.workflow.land.ShortLanding.Outcome;
import de.planmarshall.workflow.land.ShortLanding.PullRequestOpened;
import de.planmarshall.workflow.land.ShortLanding.Refused;

/**
 * The short landing's prepare and commit decisions: each kind under each landing in force, the three refusal causes,
 * and the pull request opened or reused through {@code EpicLandingPort}.
 */
@EnableGeneratorController
@DisplayName("ShortLanding")
class ShortLandingTest {

    private static final String MESSAGE = "chore(config): land the changed configuration";
    private static final Path CHECKOUT = Path.of("/tmp/project");

    private static ShortLanding.Request request(ShortLandingKind kind, String landing) {
        return ShortLanding.Request.builder()
                .kind(kind)
                .landing(landing)
                .primaryCheckout(CHECKOUT)
                .baseBranch("main")
                .branch("pm-mcp/land-" + kind.name().toLowerCase())
                .message(MESSAGE)
                .removal(kind == ShortLandingKind.REMOVAL ? new RemovalRequest(List.of(".marshall/old.md")) : null)
                .unitPath(kind == ShortLandingKind.UNIT ? ".marshall/config/unit.pmwf" : null)
                .unitContent(kind == ShortLandingKind.UNIT ? "# unit" : null)
                .setupPaths(kind == ShortLandingKind.SETUP ? List.of(".marshall/config/project.json") : List.of())
                .title("Short landing")
                .body("Body")
                .build();
    }

    private static ShortLandingGitPort.Result gitResult(ShortLandingGitPort.Outcome outcome, String refusal,
            String head, String branch) {
        return Result.builder().outcome(outcome).refusal(refusal).head(head).branch(branch).build();
    }

    @Test
    @DisplayName("every kind under landing.files prepares in the primary checkout and is left uncommitted")
    void filesLeavesUncommitted() {
        for (var kind : ShortLandingKind.values()) {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            expect(git.prepare(PrepareRequest.builder()
                    .kind(kind)
                    .landing("landing.files")
                    .primaryCheckout(CHECKOUT)
                    .baseBranch("main")
                    .branch("pm-mcp/land-" + kind.name().toLowerCase())
                    .message(MESSAGE)
                    .paths(switch (kind) {
                        case REMOVAL -> List.of(".marshall/old.md");
                        case UNIT -> List.of(".marshall/config/unit.pmwf");
                        case SETUP -> List.of(".marshall/config/project.json");
                    })
                    .unitContent(kind == ShortLandingKind.UNIT ? "# unit" : null)
                    .build())).andReturn(gitResult(ShortLandingGitPort.Outcome.LEFT, null, null, null));
            replay(git, epic);

            var outcome = ShortLanding.land(request(kind, "landing.files"), git, epic);
            verify(git, epic);

            assertInstanceOf(Left.class, outcome, "the files landing is left uncommitted");
        }
    }

    @Test
    @DisplayName("landing.main asks the port to prepare, commit and push onto the base branch")
    void mainLands() {
        ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
        EpicLandingPort epic = createMock(EpicLandingPort.class);
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(gitResult(ShortLandingGitPort.Outcome.LANDED, null, "abc123", "main"));
        replay(git, epic);

        var outcome = ShortLanding.land(request(ShortLandingKind.SETUP, "landing.main"), git, epic);
        verify(git, epic);

        assertAll("the main landing",
                () -> assertInstanceOf(Landed.class, outcome, "the main landing lands"),
                () -> assertEquals("abc123", ((Landed) outcome).head(), "the landed head is reported"));
    }

    @Test
    @DisplayName("landing.pull-request pushes a branch and opens one pull request through EpicLandingPort")
    void pullRequestOpensOne() {
        ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
        EpicLandingPort epic = createMock(EpicLandingPort.class);
        var branch = "pm-mcp/land-setup";
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(gitResult(ShortLandingGitPort.Outcome.BRANCH_PUSHED, null, "abc123", branch));
        expect(epic.openPullRequest(branch)).andReturn(Optional.empty());
        expect(epic.openPullRequest(OpenRequest.builder().branch(branch).baseBranch("main").head("abc123")
                .title("Short landing").body("Body").build()))
                .andReturn(new OpenPullRequest(7, "abc123", branch));
        replay(git, epic);

        var outcome = ShortLanding.land(request(ShortLandingKind.SETUP, "landing.pull-request"), git, epic);
        verify(git, epic);

        var opened = assertInstanceOf(PullRequestOpened.class, outcome, "one pull request is opened");
        assertEquals(7, opened.pullRequest().number(), "the opened pull request is reported");
    }

    @Test
    @DisplayName("a crash between the push and the open is resumed by reusing the pull request the provider shows")
    void resumeReusesOpenPullRequest() {
        ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
        EpicLandingPort epic = createMock(EpicLandingPort.class);
        var branch = "pm-mcp/land-unit";
        expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                .andReturn(gitResult(ShortLandingGitPort.Outcome.BRANCH_PUSHED, null, "abc123", branch));
        expect(epic.openPullRequest(branch)).andReturn(Optional.of(new OpenPullRequest(9, "abc123", branch)));
        replay(git, epic);

        var outcome = ShortLanding.land(request(ShortLandingKind.UNIT, "landing.pull-request"), git, epic);
        verify(git, epic);

        var opened = assertInstanceOf(PullRequestOpened.class, outcome, "the open pull request is reused");
        assertEquals(9, opened.pullRequest().number(), "no second pull request is opened");
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("an open pull request reporting another head is refused instead of reused")
        void pullRequestHeadMismatchRefused() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            var branch = "pm-mcp/land-unit";
            expect(git.prepare(org.easymock.EasyMock.anyObject(PrepareRequest.class)))
                    .andReturn(gitResult(ShortLandingGitPort.Outcome.BRANCH_PUSHED, null, "abc123", branch));
            expect(epic.openPullRequest(branch)).andReturn(Optional.of(new OpenPullRequest(9, "other", branch)));
            replay(git, epic);

            var outcome = ShortLanding.land(request(ShortLandingKind.UNIT, "landing.pull-request"), git, epic);
            verify(git, epic);

            var refused = assertInstanceOf(Refused.class, outcome, "the mismatched pull request is refused");
            assertEquals(ShortLanding.PULL_REQUEST_HEAD_MISMATCH, refused.cause(),
                    "the cause names the head mismatch");
        }

        @Test
        @DisplayName("an empty change set is refused nothing_to_land without a git call")
        void emptyChangeSet() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            replay(git, epic);
            var request = ShortLanding.Request.builder().kind(ShortLandingKind.REMOVAL)
                    .landing("landing.files").primaryCheckout(CHECKOUT).baseBranch("main").message(MESSAGE)
                    .removal(new RemovalRequest(List.of())).build();

            var outcome = ShortLanding.land(request, git, epic);
            verify(git, epic);

            var refused = assertInstanceOf(Refused.class, outcome, "the empty set is refused");
            assertEquals(ShortLanding.NOTHING_TO_LAND, refused.cause(), "the cause is nothing_to_land");
        }

        @Test
        @DisplayName("a setup path under recipes is refused path_outside_set while a unit admits it")
        void pathOutsideTheKindSet() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            replay(git, epic);
            var setup = ShortLanding.Request.builder().kind(ShortLandingKind.SETUP).landing("landing.files")
                    .primaryCheckout(CHECKOUT).baseBranch("main").message(MESSAGE)
                    .setupPaths(List.of(".marshall/recipes/a.md")).build();

            var refused = assertInstanceOf(Refused.class, ShortLanding.land(setup, git, epic),
                    "the recipe path is outside the setup set");
            assertEquals(ShortLanding.PATH_OUTSIDE_SET, refused.cause(), "the cause is path_outside_set");
            assertAll("the unit kind admits the recipe path",
                    () -> assertTrue(ShortLandingKind.UNIT
                            .admits(".marshall/recipes/a.md"), "the unit admits the recipe path"));
            verify(git, epic);
        }

        @Test
        @DisplayName("base_unreachable from the git port is carried as the refusal cause")
        void baseUnreachable() {
            ShortLandingGitPort git = createMock(ShortLandingGitPort.class);
            EpicLandingPort epic = createMock(EpicLandingPort.class);
            expect(git.prepare(EasyMock.anyObject(PrepareRequest.class)))
                    .andReturn(gitResult(ShortLandingGitPort.Outcome.REFUSED, ShortLanding.BASE_UNREACHABLE,
                            null, null));
            replay(git, epic);

            Outcome outcome = ShortLanding.land(request(ShortLandingKind.UNIT, "landing.main"), git, epic);
            verify(git, epic);

            var refused = assertInstanceOf(Refused.class, outcome, "the unreachable base is refused");
            assertEquals(ShortLanding.BASE_UNREACHABLE, refused.cause(), "the cause is base_unreachable");
        }
    }
}
