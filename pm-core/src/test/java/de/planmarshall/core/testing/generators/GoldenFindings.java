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

import lombok.experimental.UtilityClass;

/**
 * Golden documents of the findings ledger that more than one module compares with. {@code pm-core} validates each one
 * against {@code finding-record.schema.json}; a module without a schema validator compares what it writes with it, so
 * a member the schema refuses is noticed there too.
 *
 * @since 0.1
 */
@UtilityClass
public class GoldenFindings {

    /** The id of the golden finding of the mutation step. */
    public static final String MUTATION_FINDING_ID = "F-7";

    /** The creation instant of the golden finding of the mutation step. */
    public static final String MUTATION_CREATED_AT = "2026-01-01T00:00:00Z";

    /**
     * The finding the mutation step files for the mutant {@code MATH} that survives in line 42 of
     * {@code src/main/java/a/B.java}, as the codec of the findings ledger writes it.
     */
    public static final String MUTATION = """
            {"format_version":1,"finding_id":"F-7","source":"mutation","finding_type":"surviving_mutant",\
            "provider":null,"ci_failure":null,"phase":null,"queue_task_id":null,"batch_id":null,"screen":null,\
            "requirement_refs":null,"severity":"minor","submitted_severity":null,"security":null,\
            "blocking":false,"status":"open","rule_id":null,"domain":null,"disposition":null,\
            "suppress_reason":null,"introduced_by":null,"resolution":"pending","scope_class":null,\
            "carried_to":null,"file_path":"src/main/java/a/B.java","line":42,\
            "summary":"Surviving mutant in src/main/java/a/B.java:42 (MATH): survived",\
            "body":null,"author":null,"bot_kind":null,"raised_at_head":null,"reading":null,\
            "reviewed_commit_sha":null,"edit_marker":null,"evidence":null,"provider_ref":null,\
            "disposition_rationale":null,"transmit_outcome":"pending","transmit_reason":null,\
            "transmit_disposition":null,"responded_at":null,"resolve_state":"not_applicable",\
            "created_at":"2026-01-01T00:00:00Z","updated_at":null}""";
}
