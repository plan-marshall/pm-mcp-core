/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.assertions.SchemaPins;
import de.planmarshall.core.testing.assertions.SchemaPins.Pin;

/**
 * Pins every schema of {@code pm-core} as a per-kind table of path, format version and SHA-256 (PM-WATCH-STORE-65),
 * checked by {@link SchemaPins}: an edit under an unchanged version fails, also when its new digest is pasted over the
 * pin, because the first digest of every version is kept in {@code schema-first-digests.txt}; it passes only with the
 * ADR that decided it, a file that names the new digest. A schema without a {@code format_version} is listed with its
 * stated reason or fails, and a schema file missing from the pin fails.
 * <p>
 * The in-place format-version-1 changes, those made before the first digests were kept (2026-12-26) and those since. A
 * pin names the ADR of the last change of its schema, so an earlier one of the same schema stands in this list alone:
 * <ul>
 * <li>{@code de/planmarshall/core/store/job-record.schema.json}: adds required {@code gate_facts.uncovered_changes} and
 * the build job's {@code template_source} in place under {@code format_version: 1} per standing rule R13 — decided by
 * ADR {@code pm-core/doc/adr/core-build/021-the-failure-gathering-tail-parser-and-uncovered-changes.adoc} and PLAN-AR-15
 * deliverable 3; {@code de/planmarshall/core/store/fact-module-discovery.schema.json} replaces the closed
 * {@code build_systems} enumeration by the id grammar and {@code de/planmarshall/core/buildsystem/build-system-v1.schema.json}
 * is added at version 1 by PLAN-AR-15 deliverable 2.</li>
 * <li>{@code de/planmarshall/core/store/review-draft.schema.json}: adds the member {@code proposed_change}
 * (the one proposed change waiting for the operator's answer) under {@code format_version: 1} per standing rule R13 —
 * decided by ADR {@code pm-core/doc/adr/core-store/187-the-review-draft-holds-the-proposed-change.adoc}, for
 * PLAN-CL-129 deliverable 6.</li>
 * <li>{@code de/planmarshall/core/store/review-draft.schema.json}: adds the disposition's {@code trigger} and the drafted
 * row's shape under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/121-the-review-draft-carries-the-watch-trigger-and-the-drafted-row-with-its-section-text.adoc}.</li>
 * <li>{@code de/planmarshall/core/store/decomposition-draft.schema.json} and {@code review-draft.schema.json}: add the
 * required {@code revision} under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/185-the-epic-drafts-carry-a-revision-and-refuse-a-stale-write.adoc}, for
 * PLAN-CL-128 deliverables 1 and 3.</li>
 * <li>{@code de/planmarshall/core/role/qualification/qualification-record.schema.json}: drops the required
 * {@code missed_sources} in place under {@code format_version: 1}; no record of the old shape is shipped, because the
 * daemon does not grade yet. The two schemas of the corpus sources left {@code pm-core} for the repository
 * {@code pm-mcp-verification} (ADR 001 of that repository, which supersedes ADR 036).</li>
 * <li>{@code de/planmarshall/core/role/qualification/qualification-record.schema.json}: describes the verdict-less
 * check's {@code judge_no_verdict} refusal in place under {@code format_version: 1} — decided by ADR
 * {@code pm-core/doc/adr/core-role/008-the-judge-check-gates-the-grading.adoc} and PLAN-CL-122 deliverable 3, which
 * the pin names since.</li>
 * <li>{@code de/planmarshall/core/store/job-record.schema.json}: adds the worker endpoints, profile source and digest,
 * build egress and hosts, in place under {@code format_version: 1} per PLAN-CL-73 and R13; {@code lease-owner.schema.json}
 * names the recording build in the entry description.</li>
 * <li>{@code de/planmarshall/core/store/change-ledger-record.schema.json}: adds the member {@code build_system} and its
 * tie to a canonical gate row in place under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/186-a-row-names-its-build-system.adoc}, for PLAN-AR-38 deliverable 1.</li>
 * <li>{@code de/planmarshall/core/store/change-ledger-record.schema.json}: adds {@code baseline_debt_only} to the closed
 * proof-source enumeration and makes the debt-only provenance one rule in place under {@code format_version: 1} per
 * standing rule R13 — decided by ADR {@code pm-core/doc/adr/core-build/024-the-fail-closed-verdict-reports-no-debt-and-the-red-needs-a-measured-cause.adoc}
 * (and ADR {@code core-build/022} for the proof sources), for PLAN-AR-19 and PLAN-AR-23. PLAN-AR-30 deliverable 3
 * rewords the description of {@code proof_source} from "no baseline diagnostic" to "no error-severity baseline
 * diagnostic", the rule that ADR has stated since its amendment of 2026-12-23; a description only, so no record
 * changes and the version stays 1.</li>
 * <li>{@code de/planmarshall/core/store/change-ledger-record.schema.json} and
 * {@code de/planmarshall/core/store/references.schema.json}: add the origin {@code remediation_fix} and the member
 * {@code remediation} in place under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/162-the-fix-commit-is-an-origin-of-the-commit-row.adoc} and PLAN-CL-85 deliverable
 * 1; the pin names the ADR of the last change.</li>
 * <li>{@code de/planmarshall/core/store/landing-envelope.schema.json}: gives {@code fix_balance} its closed row and adds
 * {@code size_before_fix}, {@code size_at_landing} and {@code binary_files} in place per standing rule R13 — decided by
 * ADR {@code pm-core/doc/adr/core-store/163-the-fix-balance-of-the-landing-envelope-has-a-closed-shape.adoc} and
 * PLAN-CL-85 deliverable 4. The envelope is a type plus codec without a format version of its own.</li>
 * <li>{@code de/planmarshall/core/store/metrics.schema.json}: adds the wait reason {@code asleep} in place under
 * {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/173-a-sleep-of-the-machine-is-a-wait-reason-of-its-own.adoc} and PLAN-CL-111
 * deliverable 1; adds {@code condition_hold} and {@code stalled} in the same way — decided by ADR
 * {@code pm-core/doc/adr/core-store/178-a-hold-of-the-operator-is-a-wait-reason-of-its-own.adoc}; the pin
 * names the ADR of the last change.</li>
 * <li>{@code de/planmarshall/core/store/policy-counter.schema.json}: adds the required {@code reproduced_tests} to a
 * round record in place per standing rule R13 — decided by ADR
 * {@code pm-workflow/doc/adr/workflow-verify/054-a-round-names-the-test-of-each-finding-and-takes-its-commit-once.adoc}
 * and PLAN-CL-85 deliverable 7. The counter is a type plus codec without a format version of its own.</li>
 * <li>{@code de/planmarshall/core/store/job-record.schema.json}: adds required
 * {@code gate_facts.diagnostic_paths_outside_root} in place under {@code format_version: 1} per standing rule R13 —
 * decided by ADR {@code pm-core/doc/adr/core-build/014-the-gate-facts-are-typed-and-written-as-the-schema-states.adoc}
 * and PLAN-AR-19; ADR {@code core-store/072} is about job-record egress, not this change.</li>
 * <li>{@code de/planmarshall/core/queue/queue-task.schema.json}: adds the attempt end {@code usage_limit} under
 * {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-queue/017-an-attempt-that-ended-at-the-usage-limit-has-an-end-of-its-own.adoc}, for
 * PLAN-CL-121 deliverable 3.</li>
 * <li>{@code de/planmarshall/core/store/report-event.schema.json}: clarifies the {@code created_at} description as the
 * sink-call instant in place under {@code format_version: 1} — decided by ADR
 * {@code pm-core/doc/adr/core-store/110-the-report-journal-is-one-leaf-locked-journal.adoc} and PLAN-CL-31; and adds
 * the event {@code unread} in the same way — decided by ADR
 * {@code pm-core/doc/adr/core-store/188-a-reading-is-taken-back-by-an-event-of-its-own.adoc}, for PLAN-CL-121
 * deliverable 4, which the pin names since.</li>
 * <li>{@code de/planmarshall/core/findings/finding-record.schema.json}: ties {@code finding_type} to {@code source} and
 * adds {@code security.reproduced_test}, in place under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-findings/009-the-finding-type-member-and-the-in-place-version-1-rollback.adoc} and
 * {@code pm-core/doc/adr/core-findings/010-the-reproduced-test-binding-and-the-held-seam-rules.adoc}, for
 * PLAN-CL-96 deliverables 2 and 6(a); and replaces the two forge-named review sources by the one source
 * {@code review}, which carries its provider — decided by ADR
 * {@code pm-core/doc/adr/core-findings/014-a-review-comment-has-the-one-source-review.adoc}, which names the digest,
 * for PLAN-CL-113 deliverable 2.</li>
 * <li>{@code de/planmarshall/core/domain/domain-descriptor-v1.schema.json}: aligns the {@code kit.skills} key grammar
 * and the skill short-name grammar on {@code [a-z0-9][a-z0-9-]{0,63}} in place under {@code format_version: 1} per R13
 * — decided by ADR
 * {@code pm-core/doc/adr/core-domain/009-the-optional-skill-technology-follows-the-placement-and-the-label-rules-are-typed.adoc},
 * for PLAN-AR-22 deliverable 2.</li>
 * <li>{@code de/planmarshall/core/store/job-record.schema.json}: aligns the budget-key prefix with the build-system
 * id grammar (a hyphen is admitted) in place under {@code format_version: 1} per R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/132-the-job-record-budget-key-accepts-the-build-system-id-grammar.adoc}, for
 * PLAN-AR-22 deliverable 3(c); and ties {@code template_source} to {@code kind=build} (a non-build job carries null)
 * — decided by ADR
 * {@code pm-runtime/doc/adr/runtime-job/034-the-default-template-level-and-the-template-source-kind-tie.adoc}, for
 * PLAN-AR-22 deliverable 4(a).</li>
 * <li>{@code de/planmarshall/core/store/job-record.schema.json}: bounds {@code egress_hosts} at 64 in place under
 * {@code format_version: 1} per R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/133-the-job-record-egress-bound-and-the-unreadable-older-records.adoc}, for
 * PLAN-CL-95 deliverable 8(a).</li>
 * <li>{@code de/planmarshall/core/store/job-record.schema.json}: adds the required member {@code tree} in place under
 * {@code format_version: 1} per R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/180-the-job-record-names-the-tree-of-its-job.adoc}, for PLAN-CL-120
 * deliverable 4.</li>
 * <li>{@code de/planmarshall/core/store/build-timings.schema.json}: aligns the budget-key prefix with the build-system
 * id grammar (a hyphen is admitted), sharing {@code JobRecord.BUDGET_KEY_PATTERN} in place under
 * {@code format_version: 1} per R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/132-the-job-record-budget-key-accepts-the-build-system-id-grammar.adoc}, for
 * PLAN-AR-22 deliverable 3(c).</li>
 * <li>{@code de/planmarshall/core/role/qualification/qualification-record.schema.json}: adds the {@code kit-item}
 * topic result in place under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-role/012-the-kit-item-topic.adoc} and PLAN-KIT-04 deliverable 3.</li>
 * <li>{@code de/planmarshall/core/config/local-config.schema.json}: adds the {@code kit} whitelist in place under
 * {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-config/016-an-absent-kit-is-not-an-empty-kit.adoc} and PLAN-KIT-05 deliverable 2.</li>
 * <li>{@code de/planmarshall/core/store/task-record.schema.json}: adds {@code derivation_depends_on} in place under
 * {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/143-the-task-record-tracks-derivation-owned-dependencies.adoc} and PLAN-CL-87
 * deliverables 2 and 3; and adds the member {@code snapshot} in place under {@code format_version: 1} per standing
 * rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/145-the-task-snapshot-is-a-sorted-path-and-content-digest-set.adoc} and
 * PLAN-CL-47 deliverable 1; and adds the members {@code submit}, {@code verification_state}, {@code own_calls} and
 * {@code snapshot.end_order} in place under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/154-the-task-record-holds-the-submit-and-the-order-of-the-ends.adoc} and
 * PLAN-CL-48 deliverables 3, 6 and 7; and adds the optional member {@code declared_paths} in place under
 * {@code format_version: 1} per standing rule R13 — decided by the amendment of 2026-12-24 of ADR
 * {@code pm-workflow/doc/adr/workflow-plan/045-describe-tasks-derives-again-and-packs-from-handed-in-values.adoc},
 * for PLAN-CL-83 deliverable 7; and adds the optional member {@code replaces} in place under
 * {@code format_version: 1} per standing rule R13 — decided by the amendment of 2026-12-25 of ADR
 * {@code pm-workflow/doc/adr/workflow-engine/038-an-answered-infeasible-task-is-settled-by-its-re-planning-record.adoc},
 * for PLAN-CL-106 deliverable 1, which the pin names since.</li>
 * <li>{@code de/planmarshall/core/store/status.schema.json}: adds the optional members {@code outline_gate_passed} and
 * {@code queued_revision} in place under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/153-the-status-says-that-the-outline-gate-passed-and-holds-the-queued-revision.adoc},
 * for PLAN-CL-77 deliverables 2 and 7(b); and adds the optional member {@code post_run_only} in place under
 * {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/175-the-status-says-that-the-plan-left-its-run-without-landing.adoc}, for
 * PLAN-CL-114 deliverable 1; says of {@code main_sha} which commit it is and what is read at it, in place under
 * {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/181-main-sha-is-the-commit-of-the-base-ref-a-plan-is-made-on.adoc}, for PLAN-CL-120
 * deliverable 5; and admits the probe job reference ({@code v-}) in the {@code active_jobs}, {@code active_job} and
 * firing job ids, with the {@code probe} kind of {@code active_jobs}, in place under {@code format_version: 1} per
 * standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/183-the-status-admits-the-probe-job-reference-in-place.adoc}, for PLAN-CL-122
 * deliverable 4, which the pin names since.</li>
 * <li>{@code de/planmarshall/core/store/decision-record.schema.json} ({@code after_chat} from a boolean to the chat and
 * the turn), {@code queue-row.schema.json} ({@code origin}, {@code promoted_from}), {@code register-item.schema.json}
 * ({@code disposition_origin}), {@code review-draft.schema.json} ({@code reviewed_version}, {@code origin}; the pin names
 * this record since, after ADR {@code core-store/121}), {@code decomposition-draft.schema.json} (a row's
 * {@code origin}) and {@code replan-record.schema.json} ({@code chat.chat_id}, {@code chat.turn_id}; no versioned file
 * kind): the chat origin in place under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/157-the-chat-origin-is-one-closed-object-on-every-record-a-chat-led-to.adoc},
 * for PLAN-CL-79 deliverables 5 and 6.</li>
 * <li>{@code de/planmarshall/core/store/history-line.schema.json}: adds the optional member {@code caller_path}, the
 * calling step of each frame of {@code call_path}, in place under {@code format_version: 1} per standing rule R13 —
 * decided by the amendment of 2026-12-23 of ADR
 * {@code pm-workflow/doc/adr/workflow-plan/036-the-node-id-is-the-path-of-state-ids.adoc}, for PLAN-CL-104
 * deliverable 2; and says that {@code outcome} of an {@code instance} line names the composition event, in place under
 * {@code format_version: 1} per standing rule R13 — decided by the amendment of 2026-12-28 of ADR
 * {@code pm-workflow/doc/adr/workflow-engine/042-the-engine-clears-a-queued-revision-where-the-plan-leaves-its-window.adoc},
 * for PLAN-CL-117 deliverable 1, which the pin names since.</li>
 * <li>{@code de/planmarshall/core/store/chat-record.schema.json}: adds the scope type {@code entry}, the scope of a
 * decision asked in a pending entry, in place under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/112-the-chat-record-is-one-file-per-subject-at-the-transcripts-location.adoc}
 * (amended) and PLAN-CL-76; {@code de/planmarshall/core/store/queue-row.schema.json} raises the bound of
 * {@code ordinal} to 69, {@code PLAN-} and the longest plan id — decided by ADR
 * {@code pm-core/doc/adr/core-store/158-the-ordinal-of-a-queue-row-admits-every-valid-plan-id.adoc} and PLAN-CL-76
 * deliverable 2(d); and says which refusals of a start hold the row, in place under {@code format_version: 1} per
 * standing rule R13 — decided by ADR
 * {@code pm-workflow/doc/adr/workflow-epic/020-a-refused-start-holds-its-row-and-every-run-asks-again.adoc}, for PLAN-CL-117
 * deliverable 4, which the pin names since.</li>
 * <li>{@code de/planmarshall/core/store/fact-module-discovery.schema.json}: adds the optional module members
 * {@code ecosystems} and {@code technologies} (the kit facts with their evidence) in place per standing rule R13 —
 * decided by ADR {@code pm-core/doc/adr/core-discovery/013-the-module-record-carries-the-kit-facts.adoc} (PLAN-KIT-08
 * deliverable 2).</li>
 * <li>{@code de/planmarshall/core/queue/activity-entry.schema.json}: adds the optional {@code call_id} in place under
 * {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-queue/015-the-call-id-is-an-optional-member-left-out-when-absent.adoc}, for PLAN-CL-102
 * deliverable 8; {@code harness-profile-v1.schema.json} gains the optional pointer {@code call_id} of a tool call and
 * of its result by the same ADR.</li>
 * <li>{@code de/planmarshall/core/queue/queue-task.schema.json}: adds the value {@code plan_revised} to the closed
 * list {@code continuation.fallback_reason} in place under {@code format_version: 1} per standing rule R13 — decided by
 * ADR {@code pm-core/doc/adr/core-queue/016-a-held-task-withdrawn-by-a-revision-falls-back-with-plan-revised.adoc},
 * for PLAN-CL-114 deliverable 2.</li>
 * <li>{@code de/planmarshall/core/config/consents.schema.json}: adds the five consents to updates and the onboarding
 * consent {@code scan_toolchains} in place under {@code format_version: 1} per standing rule R13 — decided by ADRs
 * {@code pm-core/doc/adr/core-config/021-the-update-consents-are-standing-consents-of-their-own.adoc} and
 * {@code pm-core/doc/adr/core-config/022-scan-toolchains-is-a-machine-onboarding-consent.adoc}, for PLAN-KIT-21
 * deliverables 1 and 5(a), which the pin names since.</li>
 * <li>{@code de/planmarshall/core/architecture/enriched.schema.json}, {@code de/planmarshall/core/config/consents.schema.json},
 * {@code de/planmarshall/core/store/chat-turn.schema.json} and the status list of
 * {@code de/planmarshall/core/store/queue-row.schema.json}: the ADR their pins below name decided the change.</li>
 * <li>{@code de/planmarshall/core/config/config-workflow.schema.json}: a deliverable lists every canonical verb but
 * {@code prepare}, in place under {@code format_version: 1} per standing rule R13 — the ADR its pin names decided it.
 * {@code build-system-v1.schema.json} admits a template for {@code prepare}: the amendment of 2026-12-28 of ADR
 * {@code pm-core/doc/adr/core-buildsystem/002-the-build-system-record-grammars-and-ids-are-closed-and-tied.adoc};
 * and adds the required {@code command_names} member under its unversioned shape — decided by ADR
 * {@code pm-core/doc/adr/core-buildsystem/004-the-command-names-a-project-gives-its-build-verbs.adoc}, which names the
 * new digest, for PLAN-AR-37 deliverable 1.</li>
 * <li>{@code de/planmarshall/core/catalogue/server-template-v1.schema.json}: adds the required members
 * {@code env_values} and {@code licence} under its unversioned shape — decided by ADRs
 * {@code pm-core/doc/adr/core-catalogue/010-a-server-template-fixes-values-as-a-list-of-entries.adoc}, which names the
 * new digest, and {@code 012-a-server-template-states-the-licence-of-its-server.adoc}, for PLAN-KIT-22 deliverables 2
 * and 5.</li>
 * </ul>
 */
@DisplayName("pm-core configuration file kind pin")
class ConfigFileKindPinTest {

    /** The schema the matched pair copies and changes. */
    private static final String FIXTURE = "de/planmarshall/core/config/consents.schema.json";
    private static final Map<String, Pin> PINS = pins();

    private static Map<String, Pin> pins() {
        var pins = new LinkedHashMap<String, Pin>();
        pins.put("de/planmarshall/core/analysis/analysis-result.schema.json",
                Pin.changed("pm-core/doc/adr/core-analysis/003-the-analysis-provider-grammar-is-provider-id.adoc",
                        "96ed0abe31d9c8c5a8067ba3007a231744366bfff58b74f87d291e978c2692b3"));
        pins.put("de/planmarshall/core/architecture/enriched.schema.json",
                Pin.changed("pm-core/doc/adr/core-architecture/007-the-enrichment-file-is-closed-by-a-schema-and-degrades-by-a-typed-refusal.adoc",
                        "18c0b966cb5eab06a3d52623c5f2683d24329949de8212d75263363c4887e6bc"));
        pins.put("de/planmarshall/core/buildsystem/build-system-v1.schema.json",
                Pin.unversionedChanged("a build-system record is a type plus codec, not a versioned file kind",
                        "pm-core/doc/adr/core-buildsystem/004-the-command-names-a-project-gives-its-build-verbs.adoc",
                        "7497a2a6406fc2e3d7a4fec04edb0e7591824443a32b1e680b9927387473ecff"));
        pins.put("de/planmarshall/core/catalogue/server-template-v1.schema.json",
                Pin.unversionedChanged("a server-template record is a type plus validator, not a versioned file kind",
                        "pm-core/doc/adr/core-catalogue/010-a-server-template-fixes-values-as-a-list-of-entries.adoc",
                        "580025732f1c5a187ea6cbb3903142af7061c8c5a0b71b9173337e5445827120"));
        pins.put("de/planmarshall/core/config/config-build-map.schema.json",
                Pin.of("9350122fc1cabee3e7d3dc598767be3aadb647fc64b46125ab60f331c9b9d70f"));
        pins.put("de/planmarshall/core/config/config-domains.schema.json",
                Pin.of("b93c0bbb549ddc6c95274a090048b9cd55f533dc76b08d9241cf258bb94aa45e"));
        pins.put("de/planmarshall/core/config/config-project.schema.json",
                Pin.of("1eff6bfcb36fd5e816658fe215957ab99e5bea18c05bf58a94c311bc1cfe8082"));
        pins.put("de/planmarshall/core/config/config-workflow.schema.json",
                Pin.changed("pm-core/doc/adr/core-config/020-a-deliverable-cannot-list-the-verb-that-prepares-a-tree.adoc",
                        "33ff52bb47cf4685ee3725c36cf14c40e413e2b2c828de9d65f9efb10fe1da05"));
        pins.put("de/planmarshall/core/config/consents.schema.json",
                Pin.changed(
                        "pm-core/doc/adr/core-config/022-scan-toolchains-is-a-machine-onboarding-consent.adoc",
                        "11f2ec7ed531516c86be8147dd186d8f8505921e0cbb5882f09470cb8757d361"));
        pins.put("de/planmarshall/core/config/local-config.schema.json",
                Pin.changed("pm-core/doc/adr/core-config/016-an-absent-kit-is-not-an-empty-kit.adoc",
                        "1ebc9309af6921c31d9c2251c1556ceeb444e28c1a3fe3cc60a6f9f9b7904ff6"));
        pins.put("de/planmarshall/core/config/model-catalogue.schema.json",
                Pin.of("f1e9f8bec2b0c1d0143f1342baca89fac784f9acc09b5ed7b5f1495b9227c041"));
        pins.put("de/planmarshall/core/config/role-assignments.schema.json",
                Pin.of("2f00d61f8cdd487eea43659759ecba71992aba375de7079d9bfd3b630c473207"));
        pins.put("de/planmarshall/core/domain/domain-descriptor-v1.schema.json",
                Pin.changed("pm-core/doc/adr/core-domain/009-the-optional-skill-technology-follows-the-placement-and-the-label-rules-are-typed.adoc",
                        "7fe9f1da2db55bd55f5902a5de47db72e0b27f5d0cf997676df8b9db51b118db"));
        pins.put("de/planmarshall/core/findings/finding-record.schema.json",
                Pin.changed("pm-core/doc/adr/core-findings/015-the-finding-provider-grammar-is-provider-id.adoc",
                        "9ac00ccf8cd593264e7232103c8f093956608b6c169287a94b81d4decf0d2ce2"));
        pins.put("de/planmarshall/core/findings/review-bot-registry.schema.json",
                Pin.unversioned("the registry is a shipped reference list, a type plus codec without format_version",
                        "c47ade5bd7d1ce4e18846ed4e722d4e39cc87a0a67af3e68005eab8d85be8643"));
        pins.put("de/planmarshall/core/findings/review-participation.schema.json",
                Pin.of("196694fc2f919dd62340d76b78c00f7a7072493954a5be36ffd4bf32745edd63"));
        pins.put("de/planmarshall/core/profile/endpoint-profile.schema.json",
                Pin.unversioned("a harness profile is a published contract pinned by schema_version, not format_version",
                        "8fcb517bd0b0ce190ebe7ade29abd3614b437c0a68b524f334c51f259a5e44bb"));
        pins.put("de/planmarshall/core/profile/harness-profile-v1.schema.json",
                Pin.unversioned("a harness profile is a published contract pinned by schema_version, not format_version;"
                        + " amended by ADR core-profile/032",
                        "d8eed74aa72481316f48ac1c2c1ca8219b74f2f3b64dab8c0e934b558be2e6c9"));
        pins.put("de/planmarshall/core/queue/activity-entry.schema.json",
                Pin.changed("pm-core/doc/adr/core-queue/015-the-call-id-is-an-optional-member-left-out-when-absent.adoc",
                        "280cc03652a95bf17ebfa32d2bd84ef5e240477f6119c7a1403624a43a9c192a"));
        pins.put("de/planmarshall/core/queue/queue-task.schema.json",
                Pin.changed("pm-core/doc/adr/core-queue/017-an-attempt-that-ended-at-the-usage-limit-has-an-end-of-its-own.adoc",
                        "85cb44b0bae90ab562b0a4b396d0ec69cfb2dca0ba53676c1820918aaf3536f5"));
        pins.put("de/planmarshall/core/recipe/recipe-descriptor-v1.schema.json",
                Pin.of("19b82bcdd173a3f371cb5411e4e8b2ca7296461e3dde54e51d9edb22aa24c944"));
        pins.put("de/planmarshall/core/role/role-artifact-v1.schema.json",
                Pin.of("d7d828e239c984bed5d0a20b203acef87395ca624c81d1eaf7e66136d2e1d518"));
        pins.put("de/planmarshall/core/role/corpus/imported-item.schema.json",
                Pin.unversioned("a corpus item is a type plus codec, not a versioned file kind",
                        "370b510e2e033f811fd4f98c60600eae18c981d172559ac9d8805ac24e1338cb"));
        pins.put("de/planmarshall/core/role/corpus/verification-item.schema.json",
                Pin.unversioned("a verification item is a published contract pinned by schema_version",
                        "0ed9b16e8d577bb8b9c7ab1dcce3088cd86acba53a2931a9a38bbba397dc4ad6"));
        pins.put("de/planmarshall/core/role/qualification/decision-calibration-record.schema.json",
                Pin.of("cc8f7d9088f2fbc4278d74a371a34ad8effc9ee9db74214841c869e6f65d7ea5"));
        pins.put("de/planmarshall/core/role/qualification/judge-check-record.schema.json",
                Pin.of("f0d5aac854b674e15cec4c979705a30fc39d79d58d37bfa56b97195d16e119d6"));
        pins.put("de/planmarshall/core/role/qualification/judge-score-v1.schema.json",
                Pin.unversioned("a judge score is a type plus codec, not a versioned file kind",
                        "79a2fb70f83d4bde520d7157620b1014fe8bf72e4e739a112a24688770879291"));
        pins.put("de/planmarshall/core/role/qualification/qualification-record.schema.json",
                Pin.changed("pm-core/doc/adr/core-role/008-the-judge-check-gates-the-grading.adoc",
                        "bc88851d641f18c0eb113c96a5177d440b34807b31b2e070ec2d901e6454e2c9"));
        pinStore(pins);
        return Map.copyOf(pins);
    }

    private static void pinStore(Map<String, Pin> pins) {
        pins.put("de/planmarshall/core/store/archive-tombstone.schema.json",
                Pin.of("dbfe131db76b3c6de616f774405e2d0a194f3c90e257adfb543aa41f2a571ae3"));
        pins.put("de/planmarshall/core/store/audit-head.schema.json",
                Pin.of("4db029b3e168214c78f522d7944cc88a6e74571b1640f630da15c4a7c7fab6b9"));
        pins.put("de/planmarshall/core/store/audit-index-entry.schema.json",
                Pin.of("ffef14fa6fc18f8d272bd51e2243c805bf3a9d7bc9f082a44f48d48f3c9d6193"));
        pins.put("de/planmarshall/core/store/audit-record.schema.json",
                Pin.of("c7f2215ad8dae2540215872e94adc04b0732e17454bb1f7cd72620e360780489"));
        pins.put("de/planmarshall/core/store/build-timings.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/132-the-job-record-budget-key-accepts-the-build-system-id-grammar.adoc",
                        "c0e94cc54d6019fe929a66f5dba8297d7fd3fad3a454aaba392fa308f00a0356"));
        pins.put("de/planmarshall/core/store/change-ledger-record.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/186-a-row-names-its-build-system.adoc",
                        "110dd487b3f485d24f29e5d705c112a62236a59e7e3140851e5280f942bf5f25"));
        pins.put("de/planmarshall/core/store/chat-record.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/112-the-chat-record-is-one-file-per-subject-at-the-transcripts-location.adoc",
                        "aa445f4b50079d20934a49c7206e0afeb42b91570673866cb4568062eb6adea7"));
        pins.put("de/planmarshall/core/store/chat-turn.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/172-a-notice-turn-carries-narrative-lines-or-one-proposals-state.adoc",
                        "32fcbf5b3a8bf88aef0f7a4dd6f4db8238759f0459cdcc1fc93dd909e8640add"));
        pins.put("de/planmarshall/core/store/cleanup-event.schema.json",
                Pin.of("8d86429d5ae6146bf0a395981e30112795ddfc32526a875ac2118969ab1dc41d"));
        pins.put("de/planmarshall/core/store/decision-record.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/157-the-chat-origin-is-one-closed-object-on-every-record-a-chat-led-to.adoc",
                        "58cdd5e9966753881c4a1b19b61ed43582a03d53b63774f3270ae1ce5f776d8f"));
        pins.put("de/planmarshall/core/store/decomposition-draft.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/185-the-epic-drafts-carry-a-revision-and-refuse-a-stale-write.adoc",
                        "58ab7091adcec41f8efc743d4e3440f43a6d463462fd335a4d86be31be799427"));
        pins.put("de/planmarshall/core/store/derived-facts.schema.json",
                Pin.of("53cc6189d71c9b03bb4fbae6d07cead818fc5bd40e17e6431790f0183ec8bf41"));
        pins.put("de/planmarshall/core/store/epic-intent-v1.schema.json",
                Pin.unversioned("an epic intent is a type plus codec, not a versioned file kind",
                        "9a8553a1c7fac5e0fe11434ce9d5fefafdfe4afa41bd225668d668642a71d0c4"));
        pins.put("de/planmarshall/core/store/epic-landing-state.schema.json",
                Pin.of("164cc1a4c7c64f63e9be7b432c74c6231569ad6276a0951dc044b0f28b9f7724"));
        pins.put("de/planmarshall/core/store/epic.schema.json",
                Pin.of("d68284fd0e31b650b0b099111835457bdc7ed7937294c17e980e060830d14313"));
        pins.put("de/planmarshall/core/store/explorer.schema.json",
                Pin.of("5a30b6a2cea0dfb068495bd808e47d2c515e7671efee5105096a2de388ab63c3"));
        pins.put("de/planmarshall/core/store/fact-cost-calibration.schema.json",
                Pin.unversioned("a cost calibration fact is a type plus codec, not a versioned file kind",
                        "6742d82fb7b2872d7e80c7236e4d9727bb0cca0278dd8cd9923b855f7cfa8086"));
        pins.put("de/planmarshall/core/store/fact-module-discovery.schema.json",
                Pin.unversioned("a module discovery fact is a type plus codec, not a versioned file kind",
                        "3e03ae7678f6b357a918a0ec8222589a0b106fd2237b772435d4e23dcfbc5d0f"));
        pins.put("de/planmarshall/core/store/failure-envelope.schema.json",
                Pin.of("3e447165c63183d0659240fa0a7daed8ccff86388685b3cc61b319beb096b28d"));
        pins.put("de/planmarshall/core/store/follow-up-record.schema.json",
                Pin.unversioned("a follow-up record is a type plus codec, not a versioned file kind",
                        "e7d8186e42239d10d7f950407448259b80d3a52da26395ac41c103fc48138468"));
        pins.put("de/planmarshall/core/store/gap-record.schema.json",
                Pin.unversioned("a gap record is a type plus codec, not a versioned file kind",
                        "32e2b636c10c2e32acc98e6be220ba57e0bf73cc7d6cf51aab60c9b62f24d757"));
        pins.put("de/planmarshall/core/store/git-metadata-baseline.schema.json",
                Pin.of("a9c8ea5998bcaead19870ce8322dbd4ece2ae02ddd8e8b8065fd713e66aae124"));
        pins.put("de/planmarshall/core/store/grant-record.schema.json",
                Pin.of("0f8d999db4dd68165cc01d29ffff82ee983d0dd02b08d309b1b249fdd9fbd6a8"));
        pins.put("de/planmarshall/core/store/history-line.schema.json",
                Pin.changed("pm-workflow/doc/adr/workflow-engine/042-the-engine-clears-a-queued-revision-where-the-plan-leaves-its-window.adoc",
                        "0e27f06e1d036cd352666b5561b0eff4160128196ba1f2e0d029a99fdf3a22e9"));
        pins.put("de/planmarshall/core/store/intent-record-v1.schema.json",
                Pin.unversioned("an intent record is a type plus codec, not a versioned file kind",
                        "7bd68f82eef34ee663f327f337e8b53e19495a9864553ee3c27a59838e63d176"));
        pins.put("de/planmarshall/core/store/intent.schema.json",
                Pin.of("2ee188725d4423b4cc7342faa20d13ae6a6a5c32db8014a8863f6556c0447b56"));
        pins.put("de/planmarshall/core/store/job-record.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/180-the-job-record-names-the-tree-of-its-job.adoc",
                        "7e17c8e8c0a4029a0b240553f45bbdda12870d038004bb815348c7810815c1ab"));
        pins.put("de/planmarshall/core/store/landing-envelope.schema.json",
                Pin.unversioned("a landing envelope is a type plus codec, not a versioned file kind",
                        "91d312dd0315f27ca3dc556b792daae608e77926e602f0aa3098d9abc2419c3d"));
        pins.put("de/planmarshall/core/store/landing-record.schema.json",
                Pin.of("99d5b820a3a9f4fdaac0768dd5faa0ccd16795fb4dcd945b0729b79658a52535"));
        pins.put("de/planmarshall/core/store/lease-owner.schema.json",
                Pin.unversioned("a lease owner is a type plus codec, not a versioned file kind",
                        "a1106f25772c15efa65f6acc3280cf9f9c2359ff38d4a1ec49bc5d6094f09d7a"));
        pins.put("de/planmarshall/core/store/lesson-front-matter.schema.json",
                Pin.of("0b63613010ed6c1824f2b6f11453035073aaa627f27ea3aa668b41c6f72b095a"));
        pins.put("de/planmarshall/core/store/message-event.schema.json",
                Pin.of("1cab12da3841f139009bdef848d200558a20b4ac497ef849407842b184389f89"));
        pins.put("de/planmarshall/core/store/metrics.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/178-a-hold-of-the-operator-is-a-wait-reason-of-its-own.adoc",
                        "3417cfc12f774ecd84bbc2792fa6cd3fed04d827cd4b2b166c05cd8314402e4c"));
        pins.put("de/planmarshall/core/store/outline-record-v1.schema.json",
                Pin.unversioned("an outline record is a type plus codec, not a versioned file kind",
                        "eaa3fff02fcbd5ffe9f165fefe0f9ccecab95c3aff07b4fd1d560b3514f038e1"));
        pins.put("de/planmarshall/core/store/outline.schema.json",
                Pin.of("9e764e949fa32ddb707ff9b1c8b4a2ca26e3999a91784274d2a77ab0f6539630"));
        pins.put("de/planmarshall/core/store/owed-item.schema.json",
                Pin.unversioned("an owed item is a type plus codec, not a versioned file kind",
                        "97f6fd12a4fb880d681739550abab73f83e215f54ae36f4452da3118379f4fbb"));
        pins.put("de/planmarshall/core/store/pending-entry.schema.json",
                Pin.of("8f6bdd8e8ab72778b2fa3609347db59980501da66b7a838032c3298b799693e3"));
        pins.put("de/planmarshall/core/store/plan-overrides.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/184-the-plan-overrides-provider-grammar-is-provider-id.adoc",
                        "d031f8841f252e4bd87307f42c807108ae21e6099432e5dc131e07e23b7e56e2"));
        pins.put("de/planmarshall/core/store/policy-counter.schema.json",
                Pin.unversioned("a policy counter is a type plus codec, not a versioned file kind",
                        "579dadfc50d082efea6bcc8698ac4d3567d0eae44804acf24c3de56dab6778de"));
        pins.put("de/planmarshall/core/store/quality-report.schema.json",
                Pin.changed(
                        "pm-core/doc/adr/core-store/182-the-quality-report-lists-rows-and-the-figures-derived-from-them.adoc",
                        "211e71c2ba54b79cc5fe71caebabf3b22e81956c0918b90ef4df170ffeb43593"));
        pins.put("de/planmarshall/core/store/queue-row.schema.json",
                Pin.changed(
                        "pm-workflow/doc/adr/workflow-epic/020-a-refused-start-holds-its-row-and-every-run-asks-again.adoc",
                        "dc0a2c76c551e2a6d729b5896d76e15588893c7799c82d399618ae9563a9f38b"));
        pins.put("de/planmarshall/core/store/references.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/162-the-fix-commit-is-an-origin-of-the-commit-row.adoc",
                        "5c2fe307caf8a12e7ab8ca4f13048e0bff79e06ebd5e97fc34b06fd3f62ade69"));
        pins.put("de/planmarshall/core/store/register-item.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/157-the-chat-origin-is-one-closed-object-on-every-record-a-chat-led-to.adoc",
                        "260ac013ca249c9c2c0400d8574893c8037c55dcdabea746272e465f0e2bcc87"));
        pins.put("de/planmarshall/core/store/replan-record.schema.json",
                Pin.unversioned("a replan record is a type plus codec, not a versioned file kind",
                        "824128fafa7ffb00eaa3960cd312ab01e19a7d87a64ca8fd27f6a47458aa1996"));
        pins.put("de/planmarshall/core/store/report-event.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/188-a-reading-is-taken-back-by-an-event-of-its-own.adoc",
                        "a34609e36de00a33df59d08f958239fdc0d7afa41c427b3c6d010679f79e405a"));
        pins.put("de/planmarshall/core/store/merge-queue.schema.json",
                Pin.of("459e215be12db62bf8c22da288b2866ed31601f9e0b90cf33e6bc91493eafc47"));
        pins.put("de/planmarshall/core/store/review-draft.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/187-the-review-draft-holds-the-proposed-change.adoc",
                        "c283045a522f43acd375b9b259c208b5d5f837b06d815a97ef900bf91df9c22f"));
        pins.put("de/planmarshall/core/store/sanity-dependencies.schema.json",
                Pin.of("196ff69b16b928fa58e780a8e172017e8fa4451af2c4bf1e40c1e1699739134e"));
        pins.put("de/planmarshall/core/store/sanity-markers.schema.json",
                Pin.of("0b724f54f2978ca017a168e61fc63ddbdc608a50fff19b2b579b36d1eac43e4f"));
        pins.put("de/planmarshall/core/store/screen-verdict.schema.json",
                Pin.of("d6c0f8b6e53ed8e43bccf8029735c92cdfdbf13c210a4c36d7244a95fa6c546a"));
        pins.put("de/planmarshall/core/store/self-review-round.schema.json",
                Pin.of("9effe329d9996f9568d8c8551784e9e0dc8bb4cac784ad4b9a12d224f2a01d12"));
        pins.put("de/planmarshall/core/store/status.schema.json",
                Pin.changed("pm-core/doc/adr/core-store/183-the-status-admits-the-probe-job-reference-in-place.adoc",
                        "6d8c3887f0bd2e1a189be24130848f3d506d9c1f68ae98b49cf90476391ba9d8"));
        pins.put("de/planmarshall/core/store/task-record.schema.json",
                Pin.changed("pm-workflow/doc/adr/workflow-engine/038-an-answered-infeasible-task-is-settled-by-its-re-planning-record.adoc",
                        "dd8d993d9e4ec97de576c222252c1998ad97ec8cacf8f063152c13834b56153a"));
        pins.put("de/planmarshall/core/store/usage-aggregate.schema.json",
                Pin.of("26316435549d186abbf9d840edd6b0382a049fba66263103745b2b17b4e94f3d"));
        pins.put("de/planmarshall/core/store/waiver-request.schema.json",
                Pin.unversioned("a waiver request is a type plus codec, not a versioned file kind",
                        "8fba9fd385fc57c3357441941a9954ff8c91b7aa874b51a3dfb38b33e5bcb277"));
    }

    @Test
    @DisplayName("Should pin every schema of the module with its version and digest")
    void shouldPinEverySchemaKind() throws Exception {
        assertEquals(List.of(), SchemaPins.findings(Path.of("src/main/resources"), PINS, firstDigests(),
                SchemaPins.REPOSITORY), "Every schema of the module should match its pin");
    }

    @Test
    @DisplayName("Should refuse a digest pasted over the pin of an unchanged version until an ADR names it")
    void shouldRefuseAPastedDigest(@TempDir Path temp) throws Exception {
        var resources = Files.createDirectories(temp.resolve("resources"));
        var schema = resources.resolve(FIXTURE.substring(FIXTURE.lastIndexOf('/') + 1));
        var name = schema.getFileName().toString();
        var content = Files.readString(Path.of("src/main/resources", FIXTURE), StandardCharsets.UTF_8);
        var first = List.of(name + " 1 " + SchemaPins.digest(content.getBytes(StandardCharsets.UTF_8)));
        Files.writeString(schema, content + "\n", StandardCharsets.UTF_8);
        var changed = SchemaPins.digest(Files.readAllBytes(schema));
        Files.writeString(temp.resolve("001-decides.adoc"), "The digest is " + changed + ".");
        Files.writeString(temp.resolve("002-other.adoc"), "Another decision.");
        var old = Pin.of(SchemaPins.digest(content.getBytes(StandardCharsets.UTF_8)));

        assertFalse(findings(resources, name, old, first, temp).isEmpty(), "An edited schema should fail its pin");
        assertEquals(List.of(name + ": changed under version 1 and the pin names no ADR"),
                findings(resources, name, Pin.of(changed), first, temp), "A pasted digest should fail without an ADR");
        assertEquals(1, findings(resources, name, Pin.changed("003-missing.adoc", changed), first, temp).size(),
                "An ADR that is no file should fail");
        assertEquals(1, findings(resources, name, Pin.changed("002-other.adoc", changed), first, temp).size(),
                "An ADR that does not name the digest should fail");
        assertEquals(List.of(), findings(resources, name, Pin.changed("001-decides.adoc", changed), first, temp),
                "The ADR that names the digest should pass");
    }

    private static List<String> findings(Path resources, String name, Pin pin, List<String> first, Path repository) {
        return SchemaPins.findings(resources, Map.of(name, pin), first, repository);
    }

    private static List<String> firstDigests() throws IOException {
        return Files.readAllLines(Path.of("src/test/resources/schema-first-digests.txt"), StandardCharsets.UTF_8);
    }
}
