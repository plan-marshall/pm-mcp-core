/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.config.ConfigValueDomain;
import de.planmarshall.core.config.EffectiveConfigKeys;
import de.planmarshall.core.store.DerivedFactKind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@code ci_provider} derivation over a closed probe interface.
 * <p>
 * Contract literals, kept by design: the three provider ids, the three built-in hosts, the derived-fact kind, the
 * outcome {@code ci_provider_undetermined} and the configuration key {@code project.ci_provider}.
 */
@DisplayName("CiProviderDerivation")
class CiProviderDerivationTest {

    @Test
    @DisplayName("names the ci_provider kind and its three-value set")
    void namesTheKindAndValueSet() {
        var key = EffectiveConfigKeys.find("project.ci_provider");

        assertAll("the spec constants",
                () -> assertEquals(DerivedFactKind.CI_PROVIDER, CiProviderDerivation.kind(),
                        "the kind is the CI provider derived fact"),
                () -> assertEquals(List.of("github", "gitlab", "forgejo"), CiProviderDerivation.values(),
                        "the fact carries the three provider values"),
                () -> assertTrue(key.isPresent(), "the project.ci_provider key exists"),
                () -> assertInstanceOf(ConfigValueDomain.Text.class, key.orElseThrow().domain(), "the configuration domain accepts the provider ids"));
    }

    @Test
    @DisplayName("answers the three built-in hosts from the table without a probe request")
    void builtInHostsAnswerWithoutProbing() {
        HostProbe github = createMock(HostProbe.class);
        HostProbe gitlab = createMock(HostProbe.class);
        HostProbe forgejo = createMock(HostProbe.class);
        replay(github, gitlab, forgejo);
        var derivation = CiProviderDerivation.withDefaultHosts(List.of(github, gitlab, forgejo));

        assertAll("the built-in hosts",
                () -> assertEquals("github", derivation.derive("github.com").provider(),
                        "github.com is github from the host alone"),
                () -> assertEquals("gitlab", derivation.derive("gitlab.com").provider(),
                        "gitlab.com is gitlab from the host alone"),
                () -> assertEquals("forgejo", derivation.derive("codeberg.org").provider(),
                        "codeberg.org is forgejo from the host alone"));
        verify(github, gitlab, forgejo);
    }

    @Test
    @DisplayName("asks all three probes for another host and answers one detected provider")
    void asksAllThreeProbesAndAnswersOneDetected() {
        String host = CoreGenerators.lowerCaseWords(3, 10).next() + ".example";
        HostProbe github = createMock(HostProbe.class);
        HostProbe gitlab = createMock(HostProbe.class);
        HostProbe forgejo = createMock(HostProbe.class);
        expect(github.probe(host)).andReturn(HostProbe.notThisProvider());
        expect(gitlab.probe(host)).andReturn(HostProbe.notThisProvider());
        expect(forgejo.probe(host)).andReturn(HostProbe.detected("forgejo"));
        replay(github, gitlab, forgejo);
        var derivation = CiProviderDerivation.withDefaultHosts(List.of(github, gitlab, forgejo));

        var result = derivation.derive(host);

        assertAll("the single detected answer",
                () -> assertTrue(result.isDerived(), "the derivation is derived"),
                () -> assertEquals("forgejo", result.provider(), "the one detected provider wins"));
        verify(github, gitlab, forgejo);
    }

    @Test
    @DisplayName("answers undetermined for two detected providers without deciding by order")
    void twoDetectedAreUndetermined() {
        String host = CoreGenerators.lowerCaseWords(3, 10).next() + ".example";
        HostProbe first = createMock(HostProbe.class);
        HostProbe second = createMock(HostProbe.class);
        HostProbe third = createMock(HostProbe.class);
        expect(first.probe(host)).andReturn(HostProbe.detected("github"));
        expect(second.probe(host)).andReturn(HostProbe.detected("gitlab"));
        expect(third.probe(host)).andReturn(HostProbe.notThisProvider());
        replay(first, second, third);
        var derivation = CiProviderDerivation.withDefaultHosts(List.of(first, second, third));

        var result = derivation.derive(host);

        assertAll("the conflict",
                () -> assertFalse(result.isDerived(), "a conflict is never decided"),
                () -> assertEquals(CiProviderDerivation.UNDETERMINED_OUTCOME, result.outcome(),
                        "the outcome is ci_provider_undetermined"),
                () -> assertTrue(result.value().isEmpty(), "no provider value is stored"));
        verify(first, second, third);
    }

    @Test
    @DisplayName("answers the undetermined outcome when no probe detects the host")
    void noAnswerIsUndetermined() {
        String host = CoreGenerators.lowerCaseWords(3, 10).next() + ".example";
        HostProbe github = createMock(HostProbe.class);
        HostProbe gitlab = createMock(HostProbe.class);
        HostProbe forgejo = createMock(HostProbe.class);
        expect(github.probe(host)).andReturn(HostProbe.notThisProvider());
        expect(gitlab.probe(host)).andReturn(HostProbe.undetermined("transport failed"));
        expect(forgejo.probe(host)).andReturn(HostProbe.notThisProvider());
        replay(github, gitlab, forgejo);
        var derivation = CiProviderDerivation.withDefaultHosts(List.of(github, gitlab, forgejo));

        var result = derivation.derive(host);

        assertAll("the absent answer",
                () -> assertFalse(result.isDerived(), "no answer is undetermined"),
                () -> assertEquals("ci_provider_undetermined", result.outcome(),
                        "the outcome is ci_provider_undetermined"));
        verify(github, gitlab, forgejo);
    }

    @Test
    @DisplayName("refuses an unusable host as undetermined without probing")
    void unusableHostIsUndetermined() {
        HostProbe probe = createMock(HostProbe.class);
        replay(probe);
        var derivation = CiProviderDerivation.withDefaultHosts(List.of(probe));

        var result = derivation.derive("http://not-a-host/path");

        assertAll("the unusable host",
                () -> assertFalse(result.isDerived(), "a host with a scheme is undetermined"),
                () -> assertEquals("ci_provider_undetermined", result.outcome(),
                        "the outcome is ci_provider_undetermined"));
        verify(probe);
    }

    @Test
    @DisplayName("refuses a detected provider outside the three-value set as undetermined")
    void detectedProviderOutsideTheValueSetIsUndetermined() {
        String host = CoreGenerators.lowerCaseWords(3, 10).next() + ".example";
        HostProbe probe = createMock(HostProbe.class);
        expect(probe.probe(host)).andReturn(HostProbe.detected("bitbucket"));
        replay(probe);
        var derivation = CiProviderDerivation.withDefaultHosts(List.of(probe));

        var result = derivation.derive(host);

        assertAll("the value outside the closed set",
                () -> assertFalse(result.isDerived(), "a provider outside the value set is refused"),
                () -> assertEquals(CiProviderDerivation.UNDETERMINED_OUTCOME, result.outcome(),
                        "the outcome is the undetermined outcome"));
        verify(probe);
    }

    @Test
    @DisplayName("counts an out-of-set detected provider in the conflict without deriving a winner")
    void outOfSetDetectedParticipatesInConflict() {
        String host = CoreGenerators.lowerCaseWords(3, 10).next() + ".example";
        HostProbe first = createMock(HostProbe.class);
        HostProbe second = createMock(HostProbe.class);
        expect(first.probe(host)).andReturn(HostProbe.detected("bitbucket"));
        expect(second.probe(host)).andReturn(HostProbe.detected("github"));
        replay(first, second);
        var derivation = CiProviderDerivation.withDefaultHosts(List.of(first, second));

        var result = derivation.derive(host);

        assertAll("the conflict with an out-of-set answer",
                () -> assertFalse(result.isDerived(), "a conflicting pair is never decided"),
                () -> assertEquals(CiProviderDerivation.UNDETERMINED_OUTCOME, result.outcome(),
                        "the conflict outcome is undetermined"));
        verify(first, second);
    }
}
