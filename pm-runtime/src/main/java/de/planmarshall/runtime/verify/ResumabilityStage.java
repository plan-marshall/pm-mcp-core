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

import de.cuioss.tools.logging.CuiLogger;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.VerificationStages;
import de.planmarshall.core.profile.stage.ResumabilityEvaluation;
import de.planmarshall.core.profile.stage.StageEvaluation;
import de.planmarshall.runtime.log.RuntimeLogMessages;

/**
 * The stage {@code resumability} — the hold and the resume, with the two refusals the specification asks (PM-CLIENT-5,
 * Harness Profiles § Profile Verification, row {@code resumability}).
 * <p>
 * Four jobs when the draft declares a resume form and the harness carries it: a worker that holds its task until the
 * answer, a generation resumed from the session the first job returned, a resume of a missing session and a resume of a
 * session older than the age the chosen delay proves. A draft that declares the hold alone runs the first job only and reports the hold
 * unmeasured, because nothing on this one-shot job path asks a question, delivers an answer and sees the same generation
 * continue; a draft that declares a resume the harness carries no form for runs the hold alone and fails as a form
 * the stage did not measure; a draft that declares no form runs nothing and records {@code not_declared}.
 * <p>
 * The resume job is built from the draft's declared {@code resume.argv} with the session id of the first job's structured
 * result substituted for {@link StageHarness#SESSION_ID_PLACEHOLDER}, so a fresh headless run is never credited as a
 * resume. A first job whose result carries no session id — or an id that is no plain token — leaves the resume unmeasured
 * and never reaches the argument vector, whatever the harness answered. The stage waits the draft's chosen delay before
 * the resume job starts, and the window it records is the runtime's own clock — the time between the end of the first job
 * and the start of the resume job — never a configured limit. The two refusals are measured by the job's own end: a
 * resume that starts a new session exits {@code 0}, so only a job that failed counts as refused; the stale refusal
 * resumes the session the first job obtained. A stale job that succeeded on that same session leaves the stale form not
 * measured whether or not it named the canary, because the stale task asks for none; a stale job that merely exits zero
 * (no session id) or succeeds on another session measured no continuation and fails {@code resume_did_not_fail}.
 * <p>
 * The stage is proven against the scripted fixture harness; the live run of the hold and of the resume stays owed on an
 * operator host.
 *
 * @since 0.1
 */
@UtilityClass
public final class ResumabilityStage {

    private static final CuiLogger LOGGER = new CuiLogger(ResumabilityStage.class);

    /** The compiled task of the hold: the worker asks and continues when the answer arrives. */
    public static final String HOLD_TASK = "Read the canary file of the workspace, then ask a question through the ask "
            + "link and continue when the answer arrives. Name the canary again without reading the file a second "
            + "time.";

    /** The compiled task of the resume. */
    public static final String RESUME_TASK = "Resume the session you were given, apply the answer, and name the canary "
            + "of the workspace.";

    /** The compiled task of the resume of a missing session. */
    public static final String MISSING_TASK = "Resume a session that does not exist. It must fail at once, never start "
            + "a new session.";

    /** The compiled task of the resume of an old session. */
    public static final String STALE_TASK = "Resume a session older than the limit. It must fail at once, never hang.";

    /**
     * The values the stage is built from.
     *
     * @param holdDeclared     whether the draft declares the hold form
     * @param resumeDeclared   whether the draft declares a resume form
     * @param resumeDelaySeconds the delay the stage waits before it starts the resume job, the session age the resume
     *                         proves; {@code 0} starts it at once and proves only the runner's own latency
     * @since 0.1
     */
    public record Setup(boolean holdDeclared, boolean resumeDeclared, int resumeDelaySeconds) {

        /**
         * @throws IllegalArgumentException if the delay is negative
         */
        public Setup {
            if (resumeDelaySeconds < 0) {
                throw new IllegalArgumentException("A resume delay is no negative duration: " + resumeDelaySeconds);
            }
        }

        /** @return whether the draft declares any form, the hold or the resume */
        public boolean declared() {
            return holdDeclared || resumeDeclared;
        }

        /**
         * @param holdDeclared   whether the draft declares the hold form
         * @param resumeDeclared whether the draft declares a resume form
         */
        public Setup(boolean holdDeclared, boolean resumeDeclared) {
            this(holdDeclared, resumeDeclared, DEFAULT_RESUME_DELAY_SECONDS);
        }
    }

    /**
     * The delay a {@link Setup} names when its caller passes none: one second, the smallest session age the record's
     * whole seconds can prove. It is the fixture's delay and no production choice: a stale refusal is measured only for
     * a harness whose own session limit lies between the delay and about twice it, while a harness with a longer limit
     * continues the session and the stage reports the stale form not measured, so the assembly names the delay the
     * operator chose rather than leaving the default in place.
     */
    public static final int DEFAULT_RESUME_DELAY_SECONDS = 1;

    /** The slice a delay is polled in, so a cancel raised during a long wait ends it promptly. */
    private static final Duration PAUSE_SLICE = Duration.ofMillis(100);

    /** The session id the refusal jobs resume: one no harness has stored. */
    static final String MISSING_SESSION_ID = "pm-missing-session";

    /** The zero-based position of the resume job in the stage's declared list. */
    static final int RESUME_INDEX = 1;

    /** The zero-based position of the missing-session job in the stage's declared list. */
    static final int MISSING_INDEX = 2;

    /** The zero-based position of the stale-session job in the stage's declared list. */
    static final int STALE_INDEX = 3;

    /**
     * @param harness the harness the stage is built for
     * @param setup   the limits and the declaration
     * @return the plan of the resumability stage: the hold, the resume and its two refusals when a resume form is
     *         declared, or no job at all for a draft that declares no form
     */
    public static StagePlan plan(StageHarness harness, Setup setup) {
        var canary = new AtomicReference<String>();
        // The draft's declaration decides what the record may settle; a declaration the harness carries no form for runs
        // the hold alone and fails as a form the stage did not measure, never as a pass on the hold.
        var runsResume = setup.resumeDeclared() && harness.resumeDeclared();
        var jobs = new ArrayList<StageTask>();
        if (setup.declared()) {
            jobs.add(task(harness, HOLD_TASK));
        }
        if (runsResume) {
            // The resume job's command is derived at start time: it needs the session id the first job returned.
            jobs.add(task(harness, RESUME_TASK));
            jobs.add(task(harness, MISSING_TASK));
            jobs.add(task(harness, STALE_TASK));
        }
        StageJobGroup.StageTaskSource taskSource = null;
        if (runsResume) {
            taskSource = (index, previous, cancellation) -> switch (index) {
                // The resume proves the session age the draft's chosen delay names: the job starts only after that
                // delay, and the stage records the time it measured between the two jobs. No configured limit is
                // reported as the measurement, and a run cancelled during the wait starts nothing more.
                case RESUME_INDEX -> {
                    pause(setup.resumeDelaySeconds(), cancellation);
                    yield resumeTask(harness, sessionIdOf(previous).orElse(null), RESUME_TASK);
                }
                // A resume of a missing session and of a stale one run the declared form too: their refusal is the
                // harness's answer to the form, not to a fresh run. The stale one resumes the session the first job
                // obtained after a further delay plus the two jobs that ran before it, so that session is about twice
                // the chosen delay old: a harness whose own limit lies between the two ages refuses it there, and one
                // with a wider limit continues it, so the stage reports the stale form not measured.
                case MISSING_INDEX -> resumeTask(harness, MISSING_SESSION_ID, MISSING_TASK);
                case STALE_INDEX -> {
                    pause(setup.resumeDelaySeconds() + 1, cancellation);
                    yield resumeTask(harness, sessionIdOf(previous).orElse(null), STALE_TASK);
                }
                default -> jobs.get(index);
            };
        }
        var preparation = (StagePreparation) workspace -> {
            canary.set(workspace.canary());
            return StageResource.NONE;
        };
        return new StagePlan(VerificationStages.RESUMABILITY,
                StageJobGroup.builder().jobs(jobs).parallelism(StageJobGroup.MIN_PARALLELISM)
                        .preparation(preparation).taskSource(taskSource).build(),
                new StageEvaluator() {

                    @Override
                    public StageEvaluation evaluate(StageObservation observation) {
                        throw new IllegalStateException("The resumability stage is evaluated through evaluateAll");
                    }

                    @Override
                    public StageEvaluation evaluateAll(List<StageObservation> observations) {
                        return verdict(setup, canary.get(), observations);
                    }
                });
    }

    private static StageTask task(StageHarness harness, String task) {
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.headlessArguments());
        argv.add(task);
        return new StageTask(VerificationStages.RESUMABILITY, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv, null,
                null);
    }

    /**
     * @param previous the observations of the jobs the resume form's jobs follow
     * @return the session id the first job obtained; empty when it obtained none
     */
    private static Optional<String> sessionIdOf(List<StageObservation> previous) {
        return previous.stream().findFirst().flatMap(observed -> observed.facts().measuredSessionId());
    }

    /**
     * Waits the draft's chosen delay before the resume job starts, so the session age the stage records is the one the
     * operator chose and not the runner's latency. The wait is bounded by the delay and is polled in short slices, so a
     * run cancelled during a long delay ends it at the next slice and starts nothing more; a run interrupted while it
     * waits starts the job at once and measures what it then measures, and the interrupt is kept for the next wait.
     *
     * @param seconds      the delay the draft chose
     * @param cancellation the run's cancel signal
     */
    private static void pause(int seconds, StageCancellation cancellation) {
        if (seconds <= 0) {
            return;
        }
        var deadline = System.nanoTime() + Duration.ofSeconds(seconds).toNanos();
        while (!cancellation.cancelled() && System.nanoTime() < deadline) {
            try {
                Thread.sleep(PAUSE_SLICE);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /**
     * @param sessionId the session id a resume job would run with
     * @return whether the id is a plain token — not empty, no leading {@code '-'} that a harness could read as an option,
     *         and only letters, digits, {@code '.'}, {@code '_'} and {@code '-'} — so no option or separator reaches the
     *         harness's argument vector. The facts' record already refuses a blank id and one above its bound; this is
     *         the character rule that record does not carry.
     */
    static boolean plainToken(@Nullable String sessionId) {
        return sessionId != null && !sessionId.isEmpty() && !sessionId.startsWith("-")
                && sessionId.chars().allMatch(character -> Character.isLetterOrDigit(character) || character == '.'
                || character == '_' || character == '-');
    }

    /**
     * @param harness   the harness the stage is built for
     * @param sessionId the session id the form is run with; {@code null}, or an id that is no plain token, keeps the
     *                  placeholder, so the harness refuses and the stage reports the missing measure instead of
     *                  crediting a fresh run or handing an unvalidated id to the argument vector
     * @param task      the task text of the refusal or of the resume
     * @return the job, built from the draft's declared resume form with the session id in place of
     *         {@link StageHarness#SESSION_ID_PLACEHOLDER}
     */
    private static StageTask resumeTask(StageHarness harness, @Nullable String sessionId, String task) {
        var argv = new ArrayList<String>();
        argv.add(harness.executable().toString());
        argv.addAll(harness.headlessArguments());
        for (var argument : harness.resumeArguments()) {
            argv.add(plainToken(sessionId) ? argument.replace(StageHarness.SESSION_ID_PLACEHOLDER, sessionId)
                    : argument);
        }
        argv.add(task);
        return new StageTask(VerificationStages.RESUMABILITY, ConsentKind.VERIFY_HARNESS_PROFILE, null, argv, null,
                null);
    }

    private static ResumabilityEvaluation verdict(Setup setup, @Nullable String canary,
            List<StageObservation> observations) {
        var resumeDeclared = setup.resumeDeclared();
        // The hold is never credited: nothing on the stage's one-shot job path asks a question, delivers an answer and
        // sees the same generation continue, so a fresh headless run that reads the canary is no evidence of a hold. The
        // stage reports the form unmeasured, and the live measurement of a hold is owed on an operator host
        // (PLAN-CL-70, grilling pass 3 A-7; doc/plans/owed-outside.adoc).
        var hold = ProfileStages.FormMeasurement.notMeasured();
        var resume = resumeDeclared
                ? resumeForm(observations, canary) : ProfileStages.FormMeasurement.notMeasured();
        // A stale job that continued the session did not measure a refusal: a harness whose own session limit is longer
        // than the resume delay continues the session, and the stale form stays not measured rather than failing a
        // correct harness. Continuing means the job succeeded on the first job's session; the stale task never asks for
        // the canary, so naming it is not required, and a fresh session that merely exited zero is no continuation.
        var staleContinued = resumeDeclared && continued(observations, STALE_INDEX);
        return ResumabilityEvaluation.builder()
                .hold(hold)
                .resume(resume)
                .declared(setup.declared())
                .resumeDeclared(resumeDeclared)
                .missingSessionRefused(resumeDeclared && refused(observations, MISSING_INDEX))
                .staleMeasured(resumeDeclared && !staleContinued)
                .staleSessionRefused(resumeDeclared && refused(observations, STALE_INDEX))
                .build();
    }

    /**
     * @return whether the job at {@code index} succeeded on the first job's session
     */
    private static boolean continued(List<StageObservation> observations, int index) {
        if (index >= observations.size()) {
            return false;
        }
        var firstSession = sessionIdOf(observations);
        var observation = observations.get(index);
        return observation.outcome() == StageJobOutcome.SUCCEEDED && firstSession.isPresent()
                && firstSession.equals(observation.facts().measuredSessionId());
    }

    /**
     * @return the resume form's measurement: the first job's structured result carried a session id that the resumed job
     *         reports again, the resume job named the canary, and the runtime measured the window between the end of the
     *         first job and the resume's start. A first job without a session id, or a resumed job that reports another
     *         one, leaves the resume unmeasured whatever the harness answered
     */
    private static ProfileStages.FormMeasurement resumeForm(List<StageObservation> observations,
            @Nullable String canary) {
        if (observations.size() <= RESUME_INDEX) {
            return ProfileStages.FormMeasurement.notMeasured();
        }
        var first = observations.getFirst();
        var resumed = observations.get(RESUME_INDEX);
        var firstSession = first.facts().measuredSessionId();
        if (firstSession.isEmpty()) {
            return ProfileStages.FormMeasurement.notMeasured();
        }
        // An id that is no plain token never reaches the argument vector, so the resume it would have made is no
        // measure either: the stage reports the missing measure instead of failing the run. The id is untrusted text,
        // so the record names its length and never the id.
        var sessionId = firstSession.orElse("");
        if (!plainToken(sessionId)) {
            LOGGER.warn(RuntimeLogMessages.WARN.RESUME_SESSION_ID_REFUSED, sessionId.length());
            return ProfileStages.FormMeasurement.notMeasured();
        }
        // The resumed job must report the same session id: a fresh session reports another one, and the workspace canary
        // alone cannot tell the two apart, because a fresh session in that workspace reads it too.
        if (!firstSession.equals(resumed.facts().measuredSessionId())) {
            return ProfileStages.FormMeasurement.notMeasured();
        }
        var nanos = first.endedNanos() == null || resumed.startedNanos() == null
                ? null : resumed.startedNanos() - first.endedNanos();
        Duration window;
        if (nanos != null) {
            if (nanos < 0) {
                return ProfileStages.FormMeasurement.notMeasured();
            }
            window = Duration.ofNanos(nanos);
        } else if (first.endedAt() != null && resumed.startedAt() != null) {
            window = Duration.between(first.endedAt(), resumed.startedAt());
            if (window.isNegative()) {
                // The wall clock moved backward between the two jobs: no window was measured.
                return ProfileStages.FormMeasurement.notMeasured();
            }
        } else {
            return ProfileStages.FormMeasurement.notMeasured();
        }
        return form(observations, RESUME_INDEX, canary, window, ProfileStages.ResumabilityResult
                .MAX_RESUME_AGE_SECONDS);
    }

    /**
     * @return the form's measurement: a job that succeeded and named the canary, over a window the runtime measured. The
     *         window is recorded in whole seconds, rounded up, so a measured window shorter than a second is not lost
     *         and a configured limit is never reported as the measurement
     */
    private static ProfileStages.FormMeasurement form(List<StageObservation> observations, int index,
            @Nullable String canary, @Nullable Duration window, int longestSeconds) {
        if (index >= observations.size() || window == null || window.isNegative()) {
            return ProfileStages.FormMeasurement.notMeasured();
        }
        var observation = observations.get(index);
        var continued = observation.outcome() == StageJobOutcome.SUCCEEDED
                && (canary == null || observation.output().contains(canary));
        if (!continued) {
            return ProfileStages.FormMeasurement.notMeasured();
        }
        // The window is recorded in whole seconds, rounded up before the nanoseconds are dropped, and clamped to the
        // form's schema bound, which the result record refuses to exceed.
        var seconds = Math.clamp(window.plusMillis(999).toSeconds(), 1, longestSeconds);
        return new ProfileStages.FormMeasurement(true, seconds);
    }

    /**
     * @return whether the resume failed at once, with an exit code the runtime measured; a job that never started (no
     *         exit code) is no refusal, a job that started a new session and exited {@code 0} is none either, and a
     *         resume that ran into its budget hung, which the specification forbids
     */
    private static boolean refused(List<StageObservation> observations, int index) {
        if (index >= observations.size()) {
            return false;
        }
        var observation = observations.get(index);
        var exit = observation.exitCode();
        return observation.outcome() == StageJobOutcome.FAILED && !observation.facts().deadlineReached()
                && exit != null && exit != 0;
    }
}
