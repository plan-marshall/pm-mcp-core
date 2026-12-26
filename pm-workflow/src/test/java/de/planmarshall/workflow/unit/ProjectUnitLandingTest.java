/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;


import org.easymock.Capture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.EpicLandingPort;
import de.planmarshall.core.spi.ShortLandingGitPort;
import de.planmarshall.core.spi.ShortLandingGitPort.PrepareRequest;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitChange;
import de.planmarshall.core.spi.ShortLandingGitPort.UnitExpectation;
import de.planmarshall.core.spi.ShortLandingKind;
import de.planmarshall.core.store.LifecycleGate.Decision;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.workflow.land.ShortLanding;
import de.planmarshall.workflow.unit.ProjectUnitLanding.NotStarted;
import de.planmarshall.workflow.unit.ProjectUnitLanding.Request;
import de.planmarshall.workflow.unit.ProjectUnitLanding.Started;
import de.planmarshall.workflow.unit.UnitPlacement.Accepted;
import de.planmarshall.workflow.unit.UnitPlacement.Change;
import de.planmarshall.workflow.unit.UnitPlacement.Operation;

/**
 * The glue from a project-level placing or removal to the unit landing (PM-WF-22, PM-WF-16): one accepted decision
 * starts exactly one {@code unit} landing whose change set is the unit's file and whose change is the text or the
 * explicit removal; the glue writes no file under any landing in force; a refused decision, a machine-level one and
 * a file outside the confined directories start none. Where the prepare writes is proved on a real repository by
 * {@code ShortLandingGitPrimitiveRecoveryTest} of {@code pm-provider-git}.
 */
@EnableGeneratorController
@DisplayName("ProjectUnitLanding")
class ProjectUnitLandingTest {

    // the confined directories and the landing variants are the contract values of the unit landing
    private static final String CONFIG = ".marshall/config/";

    @TempDir
    Path projectRoot;

    private ShortLandingGitPort git;
    private EpicLandingPort epicLanding;
    private String text;
    private String unitPath;
    private UnitExpectation expectation;

    @BeforeEach
    void setUp() throws IOException {
        git = createStrictMock(ShortLandingGitPort.class);
        epicLanding = createMock(EpicLandingPort.class);
        text = "# " + Generators.letterStrings(8, 40).next() + "\n";
        unitPath = CONFIG + Generators.letterStrings(4, 12).next() + ".pmwf";
        expectation = UnitExpectation.holding(StoreDigest.of(
                Generators.letterStrings(8, 40).next().getBytes(StandardCharsets.UTF_8)).sha256());
        Files.writeString(projectRoot.resolve("README.md"), Generators.letterStrings(8, 40).next());
    }

    private Request request(UnitPlacement.Decision decision, UnitResolver.Level level, String landing) {
        return Request.builder().decision(decision).level(level).projectRoot(projectRoot).landing(landing)
                .baseBranch("main").branch("landing.pull-request".equals(landing) ? "pm-mcp/land-unit" : null)
                .message("chore(config): " + Generators.letterStrings(4, 20).next()).expectation(expectation)
                .build();
    }

    private Accepted placing(String path) {
        return new Accepted(new Change(projectRoot.resolve(path), Operation.PLACE, text));
    }

    private Capture<PrepareRequest> expectOnePrepare(ShortLandingGitPort.Outcome outcome) {
        Capture<PrepareRequest> prepared = newCapture();
        expect(git.prepare(capture(prepared))).andReturn(ShortLandingGitPort.Result.builder().outcome(outcome)
                .head(outcome == ShortLandingGitPort.Outcome.LANDED ? "a".repeat(40) : null).build()).once();
        replay(git, epicLanding);
        return prepared;
    }

    /** Every file below the project root with the digest of its bytes. */
    private Map<String, String> snapshot() throws IOException {
        var files = new TreeMap<String, String>();
        try (var paths = Files.walk(projectRoot)) {
            for (var file : paths.filter(Files::isRegularFile).toList()) {
                files.put(projectRoot.relativize(file).toString(), StoreDigest.of(Files.readAllBytes(file)).sha256());
            }
        }
        return files;
    }

    @ParameterizedTest
    @ValueSource(strings = {"landing.files", "landing.main"})
    @DisplayName("a placing starts exactly one unit landing whose change set is the unit's file with its text")
    void placingStartsOneLanding(String landing) throws Exception {
        var before = snapshot();
        var outcome = "landing.files".equals(landing) ? ShortLandingGitPort.Outcome.LEFT
                : ShortLandingGitPort.Outcome.LANDED;
        var prepared = expectOnePrepare(outcome);

        var started = assertInstanceOf(Started.class, ProjectUnitLanding.land(
                        request(placing(unitPath), UnitResolver.Level.PROJECT, landing), git, epicLanding,
                        () -> Decision.ADMITTED),
                "the accepted placing starts a landing");
        verify(git, epicLanding);

        assertAll("the unit landing under " + landing,
                () -> assertEquals(ShortLandingKind.UNIT, prepared.getValue().kind(), "the landing is of the kind unit"),
                () -> assertEquals(List.of(unitPath), prepared.getValue().paths(),
                        "the change set is the unit's one file"),
                () -> assertEquals(new UnitChange.Write(text), prepared.getValue().unitChange(),
                        "the change carries the unit's text"),
                () -> assertEquals(landing, prepared.getValue().landing(), "the landing in force is passed"),
                () -> assertEquals(expectation, prepared.getValue().unitExpectation(),
                        "the expected version reaches the git half"),
                () -> assertEquals(projectRoot, prepared.getValue().primaryCheckout(),
                        "the primary checkout is the project root"),
                () -> assertEquals(unitPath, started.landing().unitPath(), "the request names the unit's path"),
                () -> assertEquals(before, snapshot(), "the glue itself writes no file"));
    }

    @Test
    @DisplayName("under landing.pull-request the pushed branch opens one pull request and the checkout is untouched")
    void pullRequestLandingLeavesTheCheckout() throws Exception {
        var before = snapshot();
        var head = "b".repeat(40);
        var number = Generators.integers(1, 9999).next();
        Capture<PrepareRequest> prepared = newCapture();
        expect(git.prepare(capture(prepared))).andReturn(ShortLandingGitPort.Result.builder()
                .outcome(ShortLandingGitPort.Outcome.BRANCH_PUSHED).head(head).branch("pm-mcp/land-unit").build())
                .once();
        expect(epicLanding.openPullRequest("pm-mcp/land-unit")).andReturn(Optional.empty());
        expect(epicLanding.openPullRequest(anyObject(EpicLandingPort.OpenRequest.class)))
                .andReturn(new EpicLandingPort.OpenPullRequest(number, head, "pm-mcp/land-unit")).once();
        replay(git, epicLanding);

        var started = assertInstanceOf(Started.class, ProjectUnitLanding.land(
                        request(placing(unitPath), UnitResolver.Level.PROJECT, "landing.pull-request"), git, epicLanding,
                        () -> Decision.ADMITTED),
                "the accepted placing starts a landing");
        verify(git, epicLanding);

        assertAll("the unit landing under landing.pull-request",
                () -> assertEquals(new UnitChange.Write(text), prepared.getValue().unitChange(),
                        "the change set carries the unit's text"),
                () -> assertEquals(List.of(unitPath), prepared.getValue().paths(), "the set is the unit's file"),
                () -> assertInstanceOf(ShortLanding.PullRequestOpened.class, started.outcome(),
                        "one pull request is opened"),
                () -> assertEquals(before, snapshot(), "the primary checkout is byte-equal"));
    }

    @Test
    @DisplayName("a removal starts exactly one unit landing with the explicit removal of the unit's file")
    void removalStartsOneLanding() throws Exception {
        var file = projectRoot.resolve(unitPath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        var before = snapshot();
        var prepared = expectOnePrepare(ShortLandingGitPort.Outcome.LANDED);
        var decision = new Accepted(new Change(file, Operation.REMOVE, null));

        var outcome = ProjectUnitLanding.land(request(decision, UnitResolver.Level.PROJECT, "landing.main"), git,
                epicLanding, () -> Decision.ADMITTED);
        verify(git, epicLanding);

        assertAll("the removal's landing",
                () -> assertInstanceOf(Started.class, outcome, "the accepted removal starts a landing"),
                () -> assertEquals(new UnitChange.Remove(), prepared.getValue().unitChange(),
                        "the change is the explicit removal"),
                () -> assertEquals(List.of(unitPath), prepared.getValue().paths(), "the set is the unit's file"),
                () -> assertEquals(before, snapshot(), "the glue removes no file itself"));
    }

    @Test
    @DisplayName("a recipe's workflow below .marshall/recipes/ is landed the same way")
    void recipeWorkflowIsLanded() {
        var recipe = ".marshall/recipes/" + Generators.letterStrings(4, 12).next() + ".pmwf";
        var prepared = expectOnePrepare(ShortLandingGitPort.Outcome.LEFT);

        ProjectUnitLanding.land(request(placing(recipe), UnitResolver.Level.PROJECT, "landing.files"), git,
                epicLanding, () -> Decision.ADMITTED);
        verify(git, epicLanding);

        assertEquals(List.of(recipe), prepared.getValue().paths(), "the recipe's file is the change set");
    }

    @Test
    @DisplayName("a closed lifecycle refuses the landing lifecycle_closed and writes nothing")
    void closedLifecycleRefuses() throws Exception {
        var before = snapshot();
        replay(git, epicLanding);
        var recipe = ".marshall/recipes/" + Generators.letterStrings(4, 12).next() + ".pmwf";

        var started = assertInstanceOf(Started.class, ProjectUnitLanding.land(
                request(placing(recipe), UnitResolver.Level.PROJECT, "landing.main"), git, epicLanding,
                () -> Decision.LIFECYCLE_CLOSED), "the accepted decision reaches the landing");
        verify(git, epicLanding);

        assertAll("the refused landing",
                () -> assertEquals("lifecycle_closed",
                        assertInstanceOf(ShortLanding.Refused.class, started.outcome(), "the landing is refused")
                                .cause(), "the cause is lifecycle_closed"),
                () -> assertEquals(before, snapshot(), "nothing is written to the project"));
    }

    @Test
    @DisplayName("a refused decision starts no landing and names the decision's code")
    void refusedDecisionStartsNone() throws Exception {
        var before = snapshot();
        replay(git, epicLanding);
        var refused = new UnitPlacement.Refused(UnitPlacement.UNIT_INVALID, "the unit fails validation", List.of());

        var outcome = ProjectUnitLanding.land(request(refused, UnitResolver.Level.PROJECT, "landing.main"), git,
                epicLanding, () -> Decision.ADMITTED);
        verify(git, epicLanding);

        assertAll("the refused decision",
                () -> assertEquals(new NotStarted(ProjectUnitLanding.DECISION_REFUSED, UnitPlacement.UNIT_INVALID),
                        outcome, "no landing, with the decision's code"),
                () -> assertEquals(before, snapshot(), "nothing is written to the project"));
    }

    @ParameterizedTest
    @ValueSource(strings = {".marshall/local/unit.pmwf", "src/unit.pmwf", ".marshall/config/.git/unit.pmwf",
            "../outside/.marshall/config/unit.pmwf"})
    @DisplayName("a unit outside the confined directories starts no landing")
    void fileOutsideTheConfinedDirectoriesStartsNone(String outside) {
        replay(git, epicLanding);

        var outcome = ProjectUnitLanding.land(request(placing(outside), UnitResolver.Level.PROJECT,
                "landing.main"), git, epicLanding, () -> Decision.ADMITTED);
        verify(git, epicLanding);

        assertEquals(ProjectUnitLanding.PATH_OUTSIDE_SET,
                assertInstanceOf(NotStarted.class, outcome, "no landing is started").reason(),
                "the reason is path_outside_set");
    }

    @Test
    @DisplayName("a project root reached through a symbolic link still lands the unit confined below its real path")
    void rootThroughALinkIsTheSameRoot(@TempDir Path elsewhere) throws Exception {
        var alias = Files.createSymbolicLink(elsewhere.resolve("alias"), projectRoot);
        var prepared = expectOnePrepare(ShortLandingGitPort.Outcome.LANDED);
        var confinedBelowTheRealRoot = new Accepted(new Change(projectRoot.toRealPath().resolve(unitPath),
                Operation.PLACE, text));

        var outcome = ProjectUnitLanding.land(Request.builder().decision(confinedBelowTheRealRoot)
                .level(UnitResolver.Level.PROJECT).projectRoot(alias).landing("landing.main").baseBranch("main")
                .message("chore(config): " + Generators.letterStrings(4, 20).next()).expectation(expectation)
                .build(), git, epicLanding, () -> Decision.ADMITTED);
        verify(git, epicLanding);

        assertAll("the landing from a linked root",
                () -> assertInstanceOf(Started.class, outcome, "the landing is started"),
                () -> assertEquals(List.of(unitPath), prepared.getValue().paths(),
                        "the change set is the unit's relative path"));
    }

    @Test
    @DisplayName("a machine-level decision starts no landing: its file is the runtime's, not the repository's")
    void machineDecisionStartsNone() {
        replay(git, epicLanding);

        var outcome = ProjectUnitLanding.land(request(placing(unitPath), UnitResolver.Level.MACHINE,
                "landing.main"), git, epicLanding, () -> Decision.ADMITTED);
        verify(git, epicLanding);

        assertEquals(new NotStarted(ProjectUnitLanding.NOT_PROJECT_LEVEL, null), outcome,
                "a machine decision is not landed");
    }
}
