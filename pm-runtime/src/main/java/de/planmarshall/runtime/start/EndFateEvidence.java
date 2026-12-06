/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.io.UncheckedIOException;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The evidence of the leases step that the job of a slot ended (PM-ARCH-7, PM-IMPL-7): it reads the job record a slot
 * names and owes the audit record of the release before it answers, so a release of the step is never silent.
 * <p>
 * The record of a slot is the job's own: a model slot names the worker generation it was granted to, and a build slot's
 * key is the id of the job that holds it, so {@link JobId#parse(String)} of the name is the whole mapping. A name that
 * parses as no job id, an absent record and a record whose job did not end are no evidence and release nothing; a
 * record that cannot be read is reported and releases nothing.
 * <p>
 * The record is the one event {@code slot_released} (Store Schemas § Security &amp; Transition Audit Log): a
 * {@code store} record with the outcome {@code succeeded} and the details the specification names, its
 * {@code transaction_id} derived from the slot kind and the job id alone, so a record handed over again after a stop is
 * the same record and a reader drops the duplicate. It is built here and not in {@link AuditEvent}, whose factory set
 * the plan's surface does not open.
 *
 * @since 0.1
 */
final class EndFateEvidence {

    /** The name of the audit record of a released slot. */
    static final String SLOT_RELEASED = "slot_released";

    /** The slot kind of a released model slot. */
    static final String SLOT_KIND_MODEL = "model";

    /** The slot kind of a released build slot. */
    static final String SLOT_KIND_BUILD = "build";

    /** The detail of a release record that names the kind of the released slot. */
    static final String DETAIL_SLOT_KIND = "slot_kind";

    /** The detail of a release record that holds the wire name of the job's fate. */
    static final String DETAIL_FATE = "fate";

    /** The reason of a record that exists and cannot be read: the slot stays, the recovery goes on. */
    static final String JOB_RECORD_UNREADABLE = "job_record_unreadable";

    /** The segment before the slot kind in the {@code transaction_id} of a release record. */
    private static final String TRANSACTION_ID_PREFIX = "slot-release-";

    private final JobRecordStore jobs;
    private final AuditSink audit;

    /**
     * @param jobs  the job records of the project
     * @param audit where the record of a release is handed over
     */
    EndFateEvidence(JobRecordStore jobs, AuditSink audit) {
        this.jobs = Objects.requireNonNull(jobs, "jobs");
        this.audit = Objects.requireNonNull(audit, "audit");
    }

    /**
     * What the record of the job a slot names says about the slot's evidence.
     *
     * @since 0.1
     */
    sealed interface Look {

        /**
         * The job ended: its record carries an end fate.
         *
         * @param job the settled record
         */
        record Ended(JobRecord job) implements Look {

            /** @throws NullPointerException if the record is {@code null} */
            public Ended {
                Objects.requireNonNull(job, "job");
            }
        }

        /**
         * The slot is no evidence of an abandonment: its name is no job id, its record is absent, or its job did not
         * end.
         */
        record Kept() implements Look {
        }

        /**
         * The record of the job cannot be read: no evidence, reported by the step.
         *
         * @param reason the code of the refusal
         */
        record Unreadable(String reason) implements Look {

            /** @throws NullPointerException if the reason is {@code null} */
            public Unreadable {
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    /**
     * Reads the record of the job a slot's name states.
     *
     * @param name the key of a lease, or the job id of a model slot
     * @return the settled record, no evidence, or the refusal of its record
     */
    Look look(String name) {
        var jobId = JobId.parse(name);
        if (jobId.isEmpty()) {
            return new Look.Kept();
        }
        Optional<JobRecord> stored;
        try {
            stored = jobs.read(jobId.get());
        } catch (StoreRefusal e) {
            return new Look.Unreadable(e.outcome().code());
        } catch (UncheckedIOException _) {
            // A record that exists and cannot be read says nothing about the slot (the answer to question 3, reading B):
            // the slot or lease stays and the recovery of the project goes on.
            return new Look.Unreadable(JOB_RECORD_UNREADABLE);
        }
        if (stored.isEmpty()) {
            return new Look.Kept();
        }
        var job = stored.get();
        return job.status().isSettled() ? new Look.Ended(job) : new Look.Kept();
    }

    /**
     * Hands the record of one release over before the slot goes. A record handed over again after a stop carries the
     * same transaction id, so the reader of the audit log drops the duplicate.
     *
     * @param projectId the project whose slot is released
     * @param slotKind  {@link #SLOT_KIND_MODEL} or {@link #SLOT_KIND_BUILD}
     * @param job       the settled record of the job the slot served
     * @throws java.io.UncheckedIOException if the record cannot be appended; the caller keeps the slot then
     */
    void recordRelease(String projectId, String slotKind, JobRecord job) {
        var fate = Objects.requireNonNull(job.fate(), "the fate of a settled job");
        audit.append(AuditEvent.builder().event(SLOT_RELEASED).category(AuditEvent.CATEGORY_STORE)
                .outcome(AuditEvent.OUTCOME_SUCCEEDED)
                .details(Map.of(AuditEvent.DETAIL_PROJECT_ID, projectId, DETAIL_SLOT_KIND, slotKind,
                        AuditEvent.DETAIL_JOB_ID, job.jobId().value(), DETAIL_FATE, fate.wireName(),
                        AuditEvent.DETAIL_TRANSACTION_ID, transactionId(slotKind, job.jobId())))
                .build());
    }

    /**
     * @param slotKind the kind of the released slot
     * @param jobId    the job the slot served
     * @return the {@code transaction_id} of the release record: one value per job and slot kind, so a record handed
     *         over again is recognised as the same
     */
    static String transactionId(String slotKind, JobId jobId) {
        return TRANSACTION_ID_PREFIX + slotKind + "-" + jobId.value();
    }
}
