/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import de.cuioss.test.generator.TypedGenerator;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.profile.EndpointProfile;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleSkill;
import de.planmarshall.core.role.qualification.DecisionCalibrationRecord;
import de.planmarshall.core.spi.Command;
import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.CleanupEvent;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicIntent;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.FollowUpRecord;
import de.planmarshall.core.store.GrantRecord;
import de.planmarshall.core.store.LandingEnvelope;
import de.planmarshall.core.store.LeaseRecord;
import de.planmarshall.core.store.MergeMutex.Holder;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.OwnCall;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ReportEvent;
import de.planmarshall.core.store.ReviewDraft;
import de.planmarshall.core.store.SelfReviewRoundRecord;
import de.planmarshall.core.store.StepRecord;

/**
 * Registers the generator artifact of {@code pm-core} in one place: one factory method per
 * {@link TypedGenerator}, so a test names the factory rather than the generator class. The CUI framework selects a
 * generator for a parameterized test through {@code @TypeGeneratorFactorySource(factoryClass = CoreGenerators.class,
 * factoryMethod = "roleSkills")}, which is the library's factory registration; its {@code @GeneratorsSource} reads
 * only the built-in {@code GeneratorType} enum and cannot name an artifact generator.
 *
 * @since 0.1
 */
@UtilityClass
public class CoreGenerators {

    /** @return a generator of reviewed delta rounds of the self-review with a finding */
    public static TypedGenerator<SelfReviewRoundRecord> selfReviewRounds() {
        return new SelfReviewRoundRecordGenerator();
    }

    /** @return a generator of valid findings with every member set */
    public static TypedGenerator<Finding> findings() {
        return new FindingGenerator();
    }

    /** @return a generator of valid review participation records with every member set */
    public static TypedGenerator<ReviewParticipationRecord> reviewParticipationRecords() {
        return new ReviewParticipationRecordGenerator();
    }

    /** @return a generator of valid role skills */
    public static TypedGenerator<RoleSkill> roleSkills() {
        return new RoleSkillGenerator();
    }

    /** @return a generator of valid chat origins, the chat and the turn of an accepted proposal */
    public static TypedGenerator<ChatOrigin> chatOrigins() {
        return new ChatOriginGenerator();
    }

    /** @return a generator of valid scopes of a queue task, of a generated type */
    public static TypedGenerator<QueueTaskRecord.Scope> queueTaskScopes() {
        return new QueueTaskScopeGenerator();
    }

    /** @return a generator of valid chat ids */
    public static TypedGenerator<ChatId> chatIds() {
        return new ChatIdGenerator();
    }

    /**
     * @param name the role name the artifact and its skill URI carry
     * @return a generator of valid read-only effective roles
     */
    public static TypedGenerator<EffectiveRole> effectiveRoles(String name) {
        return new EffectiveRoleGenerator(name);
    }

    /** @return a generator of valid project enrolments */
    public static TypedGenerator<ProjectEnrolment> projectEnrolments() {
        return new ProjectEnrolmentGenerator();
    }

    /** @return a generator of identity marks of a project */
    public static ProjectMarkGenerator projectMarks() {
        return new ProjectMarkGenerator();
    }

    /** @return a generator of valid endpoint profiles */
    public static TypedGenerator<EndpointProfile> endpointProfiles() {
        return new EndpointProfileGenerator();
    }

    /** @return a generator of valid lease records */
    public static TypedGenerator<LeaseRecord> leaseRecords() {
        return new LeaseRecordGenerator();
    }

    /** @return a generator of valid merge-mutex holder leases */
    public static TypedGenerator<Holder> mergeMutexHolders() {
        return new MergeMutexHolderGenerator();
    }

    /** @return a generator of valid epic intents */
    public static TypedGenerator<EpicIntent> epicIntents() {
        return new EpicIntentGenerator();
    }

    /** @return a generator of valid epic headers with every member set */
    public static TypedGenerator<EpicHeader> epicHeaders() {
        return new EpicHeaderGenerator();
    }

    /** @return a generator of valid epic queue rows with every member set */
    public static TypedGenerator<EpicQueueRow> epicQueueRows() {
        return new EpicQueueRowGenerator();
    }

    /** @return a generator of valid decision calibration records with every member set */
    public static TypedGenerator<DecisionCalibrationRecord> decisionCalibrationRecords() {
        return new DecisionCalibrationRecordGenerator();
    }

    /** @return a generator of valid message events with every optional member set */
    public static TypedGenerator<MessageEvent> messageEvents() {
        return new MessageEventGenerator();
    }

    /** @return a generator of valid report events with every member of a report set */
    public static TypedGenerator<ReportEvent> reportEvents() {
        return new ReportEventGenerator();
    }

    /** @return a generator of valid cleanup job events with every member of a job item set */
    public static TypedGenerator<CleanupEvent> cleanupEvents() {
        return new CleanupEventGenerator();
    }

    /** @return a generator of valid access grant records of a generated target shape */
    public static TypedGenerator<GrantRecord> grantRecords() {
        return new GrantRecordGenerator();
    }

    /** @return a generator of valid open register items */
    public static TypedGenerator<EpicRegisterItem> epicRegisterItems() {
        return new EpicRegisterItemGenerator();
    }

    /** @return a generator of valid review drafts with a proposal and a disposition */
    public static TypedGenerator<ReviewDraft> reviewDrafts() {
        return new ReviewDraftGenerator();
    }

    /** @return a generator of valid decided decision records with every member set */
    public static TypedGenerator<DecisionRecord> decisionRecords() {
        return new DecisionRecordGenerator();
    }

    /** @return a generator of valid landing envelopes with every member set */
    public static TypedGenerator<LandingEnvelope> landingEnvelopes() {
        return new LandingEnvelopeGenerator();
    }

    /**
     * @param planId the plan id every generated envelope names
     * @return a generator of valid landing envelopes of one plan
     */
    public static TypedGenerator<LandingEnvelope> landingEnvelopes(String planId) {
        return new LandingEnvelopeGenerator(planId);
    }

    /**
     * @return a generator of valid own calls of the kind {@code design}
     */
    public static TypedGenerator<OwnCall> ownCalls() {
        return new OwnCallGenerator();
    }

    /** @return a generator of valid step records with every optional member set */
    public static TypedGenerator<StepRecord> stepRecords() {
        return new StepRecordGenerator();
    }

    /** @return a generator of valid commands */
    public static TypedGenerator<Command> commands() {
        return new CommandGenerator();
    }

    /**
     * @param minLength the shortest text the generator yields
     * @param maxLength the longest text the generator yields
     * @return a generator of free text carrying spaces, a quote, a backslash and a non-ASCII character
     */
    public static TypedGenerator<String> punctuatedTexts(int minLength, int maxLength) {
        return new PunctuatedTextGenerator(minLength, maxLength);
    }

    /**
     * @param minLength the shortest word the generator yields
     * @param maxLength the longest word the generator yields
     * @return a generator of lower-case words of letters
     */
    public static TypedGenerator<String> lowerCaseWords(int minLength, int maxLength) {
        return new WordGenerator(minLength, maxLength);
    }

    /** @return a generator of valid re-planning triggers of a generated kind */
    public static ReplanTriggerGenerator replanTriggers() {
        return new ReplanTriggerGenerator();
    }

    /** @return a generator of valid re-planning records in the form of a generated decider */
    public static ReplanRecordGenerator replanRecords() {
        return new ReplanRecordGenerator();
    }

    /** @return a generator of valid follow-up records of a generated kind */
    public static TypedGenerator<FollowUpRecord> followUpRecords() {
        return new FollowUpRecordGenerator();
    }

    /** @return a generator of valid gap records of a generated cause */
    public static GapRecordGenerator gapRecords() {
        return new GapRecordGenerator();
    }

    /** @return a generator of quality reports of one plan with every section filled */
    public static QualityReportRecordGenerator qualityReportRecords() {
        return new QualityReportRecordGenerator();
    }
}
