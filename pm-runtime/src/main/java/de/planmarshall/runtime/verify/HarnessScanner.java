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

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.HarnessCandidate;
import de.planmarshall.core.profile.HarnessProbe;
import de.planmarshall.core.profile.HarnessScan;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.runtime.job.ProbeCandidate.Kind;

/**
 * The harness scan and the login and model probes of one profile verification (PM-CLIENT-5, Harness Profiles § Harness
 * Scan, § Login Probe): it probes the executables it was given through the {@link StageWorkers} port and builds the
 * scan and probe values of {@code pm-core}.
 * <p>
 * Every probe asks the operator's {@link StageConsent} before it starts anything: the version probe needs
 * {@code scan_harnesses}, the login probe {@code probe_harness_login} and the model probe {@code probe_harness_models}.
 * A refused kind starts no job; the harness is then read as not found (for the scan) or as not passed (for the probe),
 * never as one the scan invented a value for. The probe budget is the port's: a task names its {@link Kind}, which the
 * probe job runs under {@code probe:<kind>} (15 s version, 30 s models, 120 s login).
 *
 * @since 0.1
 */
public final class HarnessScanner {

    /** The longest version the scan reads from a probe's output. */
    private static final int MAX_VERSION = 64;

    private static final Pattern VERSION = Pattern.compile("\\d+\\.\\d+\\.\\d+(?:-[A-Za-z0-9.-]+)?");

    private final StageWorkers workers;

    private final StageConsent consent;

    /**
     * @param workers the port that starts a probe and reads its output
     * @param consent the operator's consent, asked before every probe
     */
    public HarnessScanner(StageWorkers workers, StageConsent consent) {
        this.workers = Objects.requireNonNull(workers, "workers");
        this.consent = Objects.requireNonNull(consent, "consent");
    }

    /**
     * Runs the version probe of every target and builds the scan from what the probes answered.
     *
     * @param targets the harnesses to scan
     * @return the scan: a target whose probe was refused, did not succeed or printed no version is not found
     * @throws IOException if a probe cannot be started
     */
    public HarnessScan scan(List<HarnessTarget> targets) throws IOException {
        var candidates = new ArrayList<HarnessCandidate>();
        for (var target : targets) {
            candidates.add(candidate(target));
        }
        return new HarnessScan(candidates);
    }

    /**
     * Runs the login probe of every chosen harness.
     *
     * @param chosen the harnesses the operator chose
     * @return the probe: the chosen harnesses and the ones whose login probe did not succeed or was refused
     * @throws IOException              if a probe cannot be started
     * @throws IllegalArgumentException if no harness was chosen
     */
    public HarnessProbe login(List<HarnessTarget> chosen) throws IOException {
        var failed = new ArrayList<String>();
        for (var target : chosen) {
            if (probe(target, Kind.LOGIN, ConsentKind.PROBE_HARNESS_LOGIN, target.loginArguments()).isEmpty()) {
                failed.add(target.harnessId());
            }
        }
        return new HarnessProbe(chosen.stream().map(HarnessTarget::harnessId).toList(), failed);
    }

    /**
     * Runs the model probe of every chosen harness.
     *
     * @param chosen the harnesses to probe
     * @return the harness ids whose model probe did not succeed or was refused
     * @throws IOException if a probe cannot be started
     */
    public List<String> models(List<HarnessTarget> chosen) throws IOException {
        var failed = new ArrayList<String>();
        for (var target : chosen) {
            if (probe(target, Kind.MODELS, ConsentKind.PROBE_HARNESS_MODELS, target.modelsArguments()).isEmpty()) {
                failed.add(target.harnessId());
            }
        }
        return List.copyOf(failed);
    }

    private HarnessCandidate candidate(HarnessTarget target) throws IOException {
        var output = probe(target, Kind.VERSION, ConsentKind.SCAN_HARNESSES, target.versionArguments());
        var version = output.flatMap(HarnessScanner::version).orElse(null);
        if (version == null) {
            return HarnessCandidate.builder()
                    .harnessId(target.harnessId())
                    .displayName(target.displayName())
                    .found(false)
                    .supported(false)
                    .workerEligible(false)
                    .installHint(target.installHint())
                    .build();
        }
        var supported = target.supports(version);
        return HarnessCandidate.builder()
                .harnessId(target.harnessId())
                .displayName(target.displayName())
                .found(true)
                .version(version)
                .executablePath(target.executable().toString())
                .supported(supported)
                .workerEligible(supported && target.workerEligible())
                .installHint(target.installHint())
                .build();
    }

    /**
     * @return the output of a probe that ran and succeeded; empty when the consent was refused or the probe did not
     *         succeed
     */
    private Optional<String> probe(HarnessTarget target, Kind kind, ConsentKind consentKind, List<String> arguments)
            throws IOException {
        if (!consent.granted(consentKind)) {
            return Optional.empty();
        }
        var argv = new ArrayList<String>(arguments.size() + 1);
        argv.add(target.executable().toString());
        argv.addAll(arguments);
        var task = new StageTask(VerificationStages.IDENTITY, consentKind, kind, argv, target.workingDirectory(), null);
        var job = workers.start(task);
        return job.await() == StageJobOutcome.SUCCEEDED ? Optional.of(job.output()) : Optional.empty();
    }

    /**
     * @param output a version probe's output
     * @return the first version the output names; empty when it names none
     */
    private static Optional<String> version(String output) {
        var matcher = VERSION.matcher(output);
        if (!matcher.find()) {
            return Optional.empty();
        }
        var found = matcher.group();
        return found.length() <= MAX_VERSION ? Optional.of(found) : Optional.empty();
    }
}
