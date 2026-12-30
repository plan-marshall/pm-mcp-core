/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import static de.planmarshall.workflow.engine.ReplanFixtures.PLAN;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Clock;
import java.time.ZoneOffset;
import de.planmarshall.core.spi.BaseRefPort;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.primitive.BaseStamp.Found;
import de.planmarshall.workflow.primitive.BaseStamp.Unmet;
import de.planmarshall.workflow.testing.LockDoubles;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The base ref of a project and the base stamp of a plan. The fact {@code base_not_fetched} is the contract of the
 * specification.
 */
@EnableGeneratorController
@DisplayName("Base stamp")
class BaseStampTest {

    @TempDir
    Path base;

    private final BaseRefPort refs = createStrictMock(BaseRefPort.class);
    private String branch;
    private String remote;
    private String local;

    @BeforeEach
    void create() {
        branch = Generators.letterStrings(4, 12).next();
        remote = "a" + WorkflowGenerators.commitShas().next().substring(1);
        local = "b" + remote.substring(1);
    }

    private void project(boolean fetched, @Nullable String remoteTip) throws IOException {
        expect(refs.hasPushRemote()).andReturn(true);
        refs.fetch(branch);
        if (!fetched) {
            expectLastCall().andThrow(new IOException("unreachable"));
        }
        expect(refs.remoteTip(branch)).andReturn(Optional.ofNullable(remoteTip));
    }

    private BaseStamp.BaseRef read() {
        replay(refs);
        var found = BaseStamp.baseRef(branch, refs);
        verify(refs);
        return found;
    }

    @Test
    @DisplayName("is the branch of the remote, fetched before it is read")
    void remoteBranch() throws IOException {
        project(true, remote);

        assertEquals(new Found(remote, false), read(), "the fetched commit is the base");
    }

    @Test
    @DisplayName("is the local branch in a project without a push remote, which nothing fetches")
    void withoutRemote() throws IOException {
        expect(refs.hasPushRemote()).andReturn(false);
        expect(refs.localTip(branch)).andReturn(Optional.of(local));

        assertEquals(new Found(local, false), read(), "the local commit is the base");
    }

    @Test
    @DisplayName("is the commit fetched last after a fetch that failed, and says so")
    void fetchFailed() throws IOException {
        project(false, remote);

        assertEquals(new Found(remote, true), read(), "the last fetched commit is the base");
    }

    @Test
    @DisplayName("is the local branch where nothing was ever fetched, and says so")
    void neverFetched() throws IOException {
        project(false, null);
        expect(refs.localTip(branch)).andReturn(Optional.of(local));

        assertEquals(new Found(local, true), read(), "the local commit is the base");
    }

    @Test
    @DisplayName("is unmet only where neither branch exists, and where git cannot say")
    void unmet() throws IOException {
        project(false, null);
        expect(refs.localTip(branch)).andReturn(Optional.empty());
        BaseRefPort broken = createStrictMock(BaseRefPort.class);
        var cause = Generators.letterStrings(4, 12).next();
        expect(broken.hasPushRemote()).andThrow(new IOException(cause));
        replay(broken);

        var neither = assertInstanceOf(Unmet.class, read(), "a project without the branch has no base");
        var unread = assertInstanceOf(Unmet.class, BaseStamp.baseRef(branch, broken), "git could not say which commit");

        assertAll(
                () -> assertTrue(neither.reason().contains(branch), "the reason names the missing branch"),
                () -> assertTrue(unread.reason().contains(cause), "the reason names what git answered"));
    }

    @Test
    @DisplayName("is written once with its fact, and a re-entered state never moves it")
    void writtenOnce() {
        var plan = new ReplanFixtures(base);

        var first = plan.committed(transaction -> BaseStamp.stamp(plan.scope(), transaction, new Found(remote, true)));
        var second = plan.committed(transaction -> BaseStamp.stamp(plan.scope(), transaction, new Found(local, false)));

        assertAll(
                () -> assertEquals(remote, first, "the first stamp is written"),
                () -> assertEquals(remote, second, "the second call keeps the first stamp"),
                () -> assertEquals(Optional.of(remote), plan.status().mainSha(), "the status holds the first stamp"),
                () -> assertEquals("{\"base_not_fetched\":true}", plan.status().retained().get("facts"),
                        "the facts say that the base was not fetched"));
    }

    @Test
    @DisplayName("a fetched base adds no fact, and a scope without a status is refused")
    void fetchedBase() {
        var plan = new ReplanFixtures(base);
        var absent = JournalScope.plan(base, ReplanFixtures.PROJECT, PLAN + "-absent");
        var found = new Found(remote, false);
        var transaction = ScopeTransaction.open(LockDoubles.holdingEverything(), absent, _ -> {
            // the refusal owes no audit record
        }, Clock.fixed(ReplanFixtures.AT, ZoneOffset.UTC));
        plan.committed(stamped -> BaseStamp.stamp(plan.scope(), stamped, new Found(remote, false)));

        assertAll(
                () -> assertNull(plan.status().retained().get("facts"), "a fetched base needs no fact"),
                () -> assertThrows(IllegalStateException.class, () -> BaseStamp.stamp(absent, transaction, found),
                        "a plan without a status is refused"));
    }
}
