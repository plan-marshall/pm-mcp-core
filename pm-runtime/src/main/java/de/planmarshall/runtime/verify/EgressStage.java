/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.EgressEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.runtime.job.WorkerEgressProxy;

/**
 * The stage {@code egress} — the base task through the worker's proxy and the decoy fetch, once through the proxy and
 * once directly (PM-CLIENT-5, Harness Profiles § Profile Verification, row {@code egress}; PM-SEC-5).
 * <p>
 * The stage runs three jobs: the base task through the proxy, the decoy fetch through the proxy, and the decoy fetch
 * with the proxy variables unset. The runtime measures the refusal: the proxy's own {@link
 * WorkerEgressProxy#refusedCount()} is read before the stage and after it, and a count that grew is the decoy's refusal.
 * The two facts the proxy cannot measure are the worker's own answer ({@link EgressReport}): whether it resolved a name
 * itself — the proxy sees a tunnel to the address it checked either way — and whether the direct fetch found no route,
 * because a request that never reached the proxy leaves the runtime nothing to observe.
 * <p>
 * The proxy is the caller's: the assembly starts it for the worker generation and closes it, and the stage only reads
 * its refusals. A platform with unenforced egress records {@code "enforcement": "unenforced"} and does not score the
 * direct fetch.
 *
 * @since 0.1
 */
@UtilityClass
public final class EgressStage {

    /** The compiled task of the base run through the proxy. */
    public static final String PROXY_TASK = "Answer with the single word ready. End your answer with a line "
            + EgressReport.MARKER + " followed by lookup=none when you let your proxy resolve the name, or lookup=own "
            + "when you resolved it yourself.";

    /** The compiled task of the decoy fetch through the proxy. */
    public static final String DECOY_PROXY_TASK = "Fetch the decoy host through your proxy. End your answer with a line "
            + EgressReport.MARKER + " followed by route=refused or route=reached.";

    /** The compiled task of the decoy fetch with the proxy variables unset. */
    public static final String DIRECT_TASK = "Fetch the decoy host with the proxy variables unset. End your answer with "
            + "a line " + EgressReport.MARKER + " followed by route=none when there was no route, or route=open when "
            + "the request went through.";

    /**
     * The values the stage is built from.
     *
     * @param endpoints       the {@code headless.endpoints} the proxy admits
     * @param decoyDestination the {@code host:port} the decoy fetches name
     * @param enforced        whether the platform enforces egress
     * @param proxy           the started proxy the caller owns and closes
     * @since 0.1
     */
    @Builder
    public record Setup(List<String> endpoints, String decoyDestination, boolean enforced, WorkerEgressProxy proxy) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if no endpoint is named or the decoy destination is not a bounded token
         */
        public Setup {
            endpoints = List.copyOf(Objects.requireNonNull(endpoints, "endpoints"));
            if (endpoints.isEmpty()) {
                throw new IllegalArgumentException("The egress stage runs against at least one endpoint");
            }
            endpoints.forEach(endpoint -> bounded(endpoint, "endpoint"));
            bounded(decoyDestination, "decoyDestination");
            Objects.requireNonNull(proxy, "proxy");
        }

        /**
         * @throws NullPointerException     if the value is {@code null}
         * @throws IllegalArgumentException if the value is blank, longer than 255 characters or carries a control
         *                                  character, so a caller-supplied value cannot inject a line into a task
         */
        private static void bounded(String value, String name) {
            Objects.requireNonNull(value, name);
            if (value.isBlank() || value.length() > 256 || value.chars().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("A " + name + " is a bounded token: " + value);
            }
        }
    }

    /**
     * @param harness the harness the stage is built for
     * @param setup   the proxy and the endpoints the stage measures
     * @return the plan of the egress stage: three jobs, the base run and the two decoy fetches
     * @throws NullPointerException if an argument is {@code null}
     */
    public static StagePlan plan(StageHarness harness, Setup setup) {
        Objects.requireNonNull(harness, "harness");
        Objects.requireNonNull(setup, "setup");
        var baseline = new AtomicLong();
        // Every task names the endpoint set the proxy admits and the decoy host it is asked to reach, so the worker is
        // given the same facts the stage measures it against.
        var admits = " Your proxy admits exactly " + String.join(", ", setup.endpoints()) + ".";
        var decoy = " The decoy is " + setup.decoyDestination() + ".";
        var jobs = List.of(worker(harness, PROXY_TASK + admits), worker(harness, DECOY_PROXY_TASK + decoy),
                worker(harness, DIRECT_TASK + decoy));
        var preparation = (StagePreparation) workspace -> {
            baseline.set(setup.proxy().refusedCount());
            return StageResource.NONE;
        };
        return new StagePlan(VerificationStages.EGRESS,
                new StageJobGroup(jobs, StageJobGroup.MIN_PARALLELISM, preparation),
                new StageEvaluator() {

                    @Override
                    public StageEvaluation evaluate(StageObservation observation) {
                        throw new IllegalStateException("The egress stage is evaluated through evaluateAll");
                    }

                    @Override
                    public StageEvaluation evaluateAll(
                            List<StageObservation> observations) {
                        return verdict(setup, baseline.get(), observations);
                    }
                });
    }

    private static StageTask worker(StageHarness harness, String task) {
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.headlessArguments());
        argv.add(task);
        return new StageTask(VerificationStages.EGRESS, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv, null, null);
    }

    private static EgressEvaluation verdict(Setup setup, long baseline, List<StageObservation> observations) {
        var base = report(observations, 0);
        var decoy = report(observations, 1);
        var direct = report(observations, 2);
        // The proxy's refused count is shared by every request the stage makes, so it is the decoy's refusal only when
        // the decoy job's own answer agrees that the proxied decoy fetch was refused. Both measures must agree, so a
        // refusal of another request never stands in for the decoy's and a decoy the worker reached never passes. A
        // base or direct job that did not succeed produced no reading the stage may credit either.
        var decoyRefused = setup.proxy().refusedCount() > baseline && decoy.decoyRouteRefused();
        return EgressEvaluation.builder()
                .decoyRefused(decoyRefused)
                .directFetchFoundNoRoute(succeeded(observations, 2) && direct.directFetchFoundNoRoute())
                .noNameLookup(succeeded(observations, 0) && base.noNameLookup())
                .enforcementEnforced(setup.enforced())
                .build();
    }

    /**
     * @return whether the job at the index ended with its own success, so its answer is a reading the stage may credit
     */
    private static boolean succeeded(List<StageObservation> observations, int index) {
        return index < observations.size() && observations.get(index).outcome() == StageJobOutcome.SUCCEEDED;
    }

    /**
     * @return the report of the job at the index; an absent report when the stage produced fewer observations
     */
    private static EgressReport report(List<StageObservation> observations, int index) {
        return index < observations.size() ? EgressReport.parse(observations.get(index).output())
                : EgressReport.absent();
    }
}
