/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.config.CompiledDefaults;
import de.planmarshall.core.config.EffectiveConfigKeys;

/**
 * The members and enumeration values the merged specification dropped are absent from their schema files, and the
 * object that held each of them is still closed, so a stored document carrying the dropped member fails the schema
 * instead of being tolerated (PLAN-V2-188; the scope estimate of the status metadata and of the outline record and
 * the added dependencies of an outline deliverable and the three pre-merge finding sources, PLAN-V2-189; the escalation
 * triggers {@code baseline_conflict} and {@code scope_lane_mismatch} of the old lane entries, PLAN-V2-190; the
 * {@code claim_refuted} description of the finding record, PLAN-V2-211; the missed sources of the qualification
 * record, whose grading reads the corpus's own items alone, PM-WORK-6). Each
 * negative control on a member or an enumeration value is matched with a
 * positive one beside it: a sibling member or value of the same enumeration stays, so the assertion cannot pass because
 * the reader lost the file. The deleted schema file has no such sibling; it is checked against the resource tree with a
 * surviving sibling resource as witness.
 * <p>
 * Cases assert the corrected descriptions instead of a member: the {@code change_type} description of the status,
 * the {@code decision_point} example, the outline's {@code change_type} description, the {@code scope_class} text, the
 * quality report's {@code footprint} description, the {@code claim_refuted} text, the two descriptions of the message
 * event, and the {@code required_check} sentence of the finding record. Each carries the
 * statement it must keep beside the one it must lose.
 * <p>
 * Every schema file here is test input (R10): the members it declares are the contract this test pins.
 */
// The contract of this class is the schema files, their member and value sets, and the specification's description
// prose; the replan record's free member values are chosen for their shape.
@DisplayName("The schema members the specification dropped are gone")
class RemovedSchemaMembersTest {

    private static final String STORE = "de/planmarshall/core/store/";
    private static final String FINDINGS = "de/planmarshall/core/findings/";
    private static final String DOMAIN = "de/planmarshall/core/domain/";
    private static final String QUALIFICATION = "de/planmarshall/core/role/qualification/";

    @Nested
    @DisplayName("Status schema")
    class StatusSchema {

        @Test
        @DisplayName("the assessment identifier counter is gone and the counter object stays closed")
        void assessmentCounterIsGone() {
            var counters = object(properties(status()).get("counters"));

            assertAll("The assessment counter is gone",
                    () -> assertFalse(properties(counters).containsKey("assessment_id"),
                            "the assessment counter should be absent"),
                    () -> assertEquals(Boolean.FALSE, counters.get("additionalProperties"),
                            "the counter object should stay closed"),
                    () -> assertTrue(properties(counters).containsKey("finding_id"),
                            "the finding counter should stay declared"));
        }

        @Test
        @DisplayName("the request aspect and the stale title flag are gone and metadata stays closed")
        void metadataMembersAreGone() {
            var metadata = object(properties(status()).get("metadata"));

            assertAll("The dropped metadata members are gone",
                    () -> assertFalse(properties(metadata).containsKey("request_aspect"),
                            "the request aspect should be absent"),
                    () -> assertFalse(properties(metadata).containsKey("pr_title_stale"),
                            "the stale title flag should be absent"),
                    () -> assertEquals(Boolean.FALSE, metadata.get("additionalProperties"),
                            "the metadata object should stay closed"),
                    () -> assertTrue(properties(metadata).containsKey("pr_title"),
                            "the pull-request title should stay declared"));
        }

        @Test
        @DisplayName("the three scope estimate members are gone and metadata stays closed")
        void scopeEstimateMembersAreGone() {
            var metadata = object(properties(status()).get("metadata"));

            assertAll("The scope estimate members are gone",
                    () -> assertFalse(properties(metadata).containsKey("scope_estimate"),
                            "the scope estimate should be absent"),
                    () -> assertFalse(properties(metadata).containsKey("scope_estimate_pre_route"),
                            "the pre-route scope estimate should be absent"),
                    () -> assertFalse(properties(metadata).containsKey("scope_estimate_provenance"),
                            "the scope estimate provenance should be absent"),
                    () -> assertEquals(Boolean.FALSE, metadata.get("additionalProperties"),
                            "the metadata object should stay closed"),
                    () -> assertTrue(properties(metadata).containsKey("change_type"),
                            "the change type should stay declared"));
        }

        @Test
        @DisplayName("the two escalation triggers of the old lane entries are gone and metadata stays closed")
        void oldLaneEscalationTriggersAreGone() {
            var metadata = object(properties(status()).get("metadata"));
            var triggers = strings(object(properties(metadata).get("escalation_trigger")), "enum");

            assertAll("The old lane escalation triggers are gone",
                    () -> assertFalse(triggers.contains("baseline_conflict"),
                            "the baseline conflict trigger should be absent"),
                    () -> assertFalse(triggers.contains("scope_lane_mismatch"),
                            "the scope-lane mismatch trigger should be absent"),
                    () -> assertTrue(triggers.contains("budget_cap"),
                            "the budget cap trigger should stay declared"),
                    () -> assertEquals(Boolean.FALSE, metadata.get("additionalProperties"),
                            "the metadata object should stay closed"));
        }

        @Test
        @DisplayName("the change type names the server's derivation at outline acceptance")
        void changeTypeNamesItsSingleWriter() {
            var changeType = object(properties(object(properties(status()).get("metadata"))).get("change_type"));
            var description = String.valueOf(changeType.get("description"));

            assertAll("The change type names its single writer",
                    () -> assertTrue(description.contains("outline acceptance"),
                            "the description should name the outline acceptance"),
                    () -> assertTrue(description.contains("Server-Derived change_type"),
                            "the description should name the derivation section"),
                    () -> assertFalse(description.contains("classify task"),
                            "the removed classify submit should be gone"));
        }
    }

    @Nested
    @DisplayName("Outline record schema")
    class OutlineRecordSchema {

        @Test
        @DisplayName("the scope estimate is gone and the summary stays required")
        void scopeEstimateIsGone() {
            var outline = schema(STORE + "outline-record-v1.schema.json");
            var required = strings(outline, "required");

            assertAll("The scope estimate is gone",
                    () -> assertFalse(properties(outline).containsKey("scope_estimate"),
                            "the scope estimate should be absent"),
                    () -> assertFalse(required.contains("scope_estimate"),
                            "the scope estimate should not be required"),
                    () -> assertEquals(Boolean.FALSE, outline.get("additionalProperties"),
                            "the outline record should stay closed"),
                    () -> assertTrue(required.contains("summary"),
                            "the summary should stay required"));
        }

        @Test
        @DisplayName("the added dependencies are gone and the satisfies entries stay required")
        void addedDependenciesAreGone() {
            var outline = schema(STORE + "outline-record-v1.schema.json");
            var item = object(properties(outline).get("deliverables"));
            var deliverable = object(item.get("items"));
            var required = strings(deliverable, "required");

            assertAll("The added dependencies are gone",
                    () -> assertFalse(properties(deliverable).containsKey("added_dependencies"),
                            "the added dependencies should be absent"),
                    () -> assertFalse(required.contains("added_dependencies"),
                            "the added dependencies should not be required"),
                    () -> assertEquals(Boolean.FALSE, deliverable.get("additionalProperties"),
                            "the deliverable item should stay closed"),
                    () -> assertTrue(required.contains("satisfies"),
                            "the satisfies entries should stay required"));
        }
    }

    @Nested
    @DisplayName("Finding record schema")
    class FindingRecordSchema {

        @Test
        @DisplayName("the three pre-merge sources are gone and code_review and ci stay")
        void preMergeSourcesAreGone() {
            var source = object(properties(schema(FINDINGS + "finding-record.schema.json")).get("source"));
            var sources = strings(source, "enum");

            assertAll("The pre-merge sources are gone",
                    () -> assertFalse(sources.contains("dependency_delta"),
                            "the dependency delta source should be absent"),
                    () -> assertFalse(sources.contains("fix_proof"),
                            "the fix proof source should be absent"),
                    () -> assertFalse(sources.contains("added_lines"),
                            "the added lines source should be absent"),
                    () -> assertTrue(sources.contains("code_review"),
                            "the code review source should stay declared"),
                    () -> assertTrue(sources.contains("ci"),
                            "the ci source should stay declared"));
        }

        @Test
        @DisplayName("the required check reads the checks of that moment, as the step catalogue words it")
        void requiredCheckReadsTheChecksOfThatMoment() {
            var finding = schema(FINDINGS + "finding-record.schema.json");
            var failure = object(properties(finding).get("ci_failure"));

            assertAll("The required flag reads the checks of that moment",
                    () -> assertTrue(String.valueOf(object(properties(object(failure)).get("required_check"))
                                    .get("description")).contains("from the checks read at that moment"),
                            "the description should name the checks read"),
                    () -> assertTrue(String.valueOf(object(properties(object(failure)).get("required_check"))
                                    .get("description")).contains("blocking false"),
                            "the description should keep the non-required filing"));
        }

        @Test
        @DisplayName("the source description names none of the three and still describes ci")
        void sourceDescriptionDropsThePreMergeSources() {
            var source = object(properties(schema(FINDINGS + "finding-record.schema.json")).get("source"));
            var description = String.valueOf(source.get("description"));

            assertAll("The source description drops the three",
                    () -> assertFalse(description.contains("dependency_delta"),
                            "the description should not name dependency_delta"),
                    () -> assertFalse(description.contains("fix_proof"),
                            "the description should not name fix_proof"),
                    () -> assertFalse(description.contains("added_lines"),
                            "the description should not name added_lines"),
                    () -> assertTrue(description.contains("ci is a failed CI check"),
                            "the description should still describe ci"));
        }
    }

    @Nested
    @DisplayName("Queue row schema")
    class QueueRowSchema {

        @Test
        @DisplayName("the re-grounding members are gone and the row stays closed")
        void regroundingMembersAreGone() {
            var row = schema(STORE + "queue-row.schema.json");
            var required = strings(row, "required");

            assertAll("The re-grounding members are gone",
                    () -> assertFalse(properties(row).containsKey("regrounded_at_sha"),
                            "the re-grounding commit should be absent"),
                    () -> assertFalse(properties(row).containsKey("reground_verdict"),
                            "the re-grounding verdict should be absent"),
                    () -> assertFalse(required.contains("regrounded_at_sha"),
                            "the re-grounding commit should not be required"),
                    () -> assertFalse(required.contains("reground_verdict"),
                            "the re-grounding verdict should not be required"),
                    () -> assertEquals(Boolean.FALSE, row.get("additionalProperties"),
                            "the queue row should stay closed"),
                    () -> assertTrue(required.contains("done_when"),
                            "the completion criterion should stay required"));
        }

        @Test
        @DisplayName("prose pin: the status description names the merged-with-another-head observation in its abandoned clause")
        void abandonedClauseNamesTheMergedWithAnotherHeadObservation() {
            var row = schema(STORE + "queue-row.schema.json");
            var description = String.valueOf(object(properties(row).get("status")).get("description"));
            var abandoned = description.substring(description.indexOf("abandoned ("));

            assertTrue(abandoned.contains("merged with another head"),
                    "the abandoned clause should name a merged-with-another-head");
        }
    }

    @Nested
    @DisplayName("Qualification record schema")
    class QualificationRecordSchema {

        @Test
        @DisplayName("the missed sources are gone and the record stays closed")
        void missedSourcesAreGone() {
            var record = schema(QUALIFICATION + "qualification-record.schema.json");
            var required = strings(record, "required");

            assertAll("The missed sources are gone",
                    () -> assertFalse(properties(record).containsKey("missed_sources"),
                            "the missed sources should be absent"),
                    () -> assertFalse(required.contains("missed_sources"),
                            "the missed sources should not be required"),
                    () -> assertEquals(Boolean.FALSE, record.get("additionalProperties"),
                            "the qualification record should stay closed"),
                    () -> assertTrue(required.contains("corpus_revision"),
                            "the corpus revision should stay required"));
        }
    }

    @Nested
    @DisplayName("Event schemas")
    class EventSchemas {

        @Test
        @DisplayName("the epic overlap report is gone and the wait report stays")
        void epicOverlapReportIsGone() {
            var event = schema(STORE + "report-event.schema.json");
            var kinds = strings(object(properties(event).get("kind")), "enum");

            assertAll("The epic overlap report is gone",
                    () -> assertFalse(kinds.contains("epic.overlap_found"),
                            "the overlap report should be absent"),
                    () -> assertTrue(kinds.contains("epic.waits_overlap"),
                            "the wait report should stay declared"),
                    () -> assertEquals(Boolean.FALSE, event.get("additionalProperties"),
                            "the report event should stay closed"));
        }

        @Test
        @DisplayName("the overlap message kind and its two descriptions are gone")
        void overlapMessageKindIsGone() {
            var event = schema(STORE + "message-event.schema.json");
            var kind = object(properties(event).get("kind"));
            var payload = object(properties(event).get("payload"));
            var kindDescription = String.valueOf(kind.get("description"));
            var payloadDescription = String.valueOf(payload.get("description"));

            assertAll("The overlap message kind is gone",
                    () -> assertFalse(strings(kind, "enum").contains("overlap_found"),
                            "the overlap kind should be absent"),
                    () -> assertTrue(strings(kind, "enum").contains("advisory"),
                            "the advisory kind should stay declared"),
                    () -> assertFalse(kindDescription.contains("overlap_found"),
                            "the kind description should not name overlap"),
                    () -> assertTrue(kindDescription.contains("advisory"),
                            "the kind description should still name advisory"),
                    () -> assertFalse(payloadDescription.contains("other_plan_id"),
                            "the payload description should not name the sibling"),
                    () -> assertTrue(payloadDescription.contains("landing_notification"),
                            "the payload description should stay described"),
                    () -> assertEquals(Boolean.FALSE, event.get("additionalProperties"),
                            "the message event should stay closed"));
        }
    }

    @Nested
    @DisplayName("Domain descriptor schema")
    class DomainDescriptorSchema {

        @Test
        @DisplayName("the edge resolvers reference the id grammar with no closed enum")
        void edgeResolversCarryTheIdGrammar() {
            var descriptor = schema(DOMAIN + "domain-descriptor-v1.schema.json");
            var edgeResolvers = object(properties(descriptor).get("edge_resolvers"));
            var items = object(edgeResolvers.get("items"));

            assertAll("The edge resolvers carry the id grammar",
                    () -> assertEquals("#/$defs/id", items.get("$ref"),
                            "the edge resolvers reference the id grammar"),
                    () -> assertFalse(items.containsKey("enum"),
                            "the edge resolvers hold no closed enum"));
        }
    }

    @Nested
    @DisplayName("Review bot registry schema")
    class ReviewBotRegistrySchema {

        @Test
        @DisplayName("the structural caps are gone and the registry stays closed")
        void structuralCapsAreGone() {
            var registry = schema(FINDINGS + "review-bot-registry.schema.json");

            assertAll("The structural caps are gone",
                    () -> assertFalse(properties(registry).containsKey("structural_caps"),
                            "the structural caps should be absent"),
                    () -> assertEquals(Boolean.FALSE, registry.get("additionalProperties"),
                            "the registry should stay closed"),
                    () -> assertTrue(properties(registry).containsKey("rate_limit_class"),
                            "the rate-limit class should stay declared"));
        }

        @Test
        @DisplayName("no_new_commits_class is gone and the catalogue members and bounds are declared")
        void removedAndAddedMembersArePinned() {
            var registry = schema(FINDINGS + "review-bot-registry.schema.json");
            var declared = properties(registry);
            var trigger = object(declared.get("trigger_token"));
            var interval = object(declared.get("rate_interval_seconds"));
            var ceiling = object(declared.get("attempt_ceiling"));

            assertAll("The removed and added members are pinned",
                    () -> assertFalse(declared.containsKey("no_new_commits_class"),
                            "no_new_commits_class should be absent"),
                    () -> assertTrue(declared.containsKey("implementation"),
                            "implementation should be declared"),
                    () -> assertTrue(declared.containsKey("enabled"), "enabled should be declared"),
                    () -> assertTrue(declared.containsKey("footer_patterns"),
                            "footer_patterns should be declared"),
                    () -> assertEquals("64", String.valueOf(trigger.get("maxLength")),
                            "the trigger mention is bounded to 64"),
                    () -> assertEquals("86400", String.valueOf(interval.get("maximum")),
                            "the rate interval is bounded to 86400"),
                    () -> assertEquals("12", String.valueOf(ceiling.get("maximum")),
                            "the attempt ceiling is bounded to 12"));
        }
    }

    @Nested
    @DisplayName("Removed project and local-config members")
    class RemovedProjectAndLocalMembers {

        @Test
        @DisplayName("review.bot_registry, upstream_mcp and their keys and defaults are gone")
        void removedConfigMembersAreGone() {
            var project = schema("de/planmarshall/core/config/config-project.schema.json");
            var review = object(properties(project).get("review"));
            var local = schema("de/planmarshall/core/config/local-config.schema.json");

            assertAll("The removed configuration members are gone",
                    () -> assertFalse(properties(review).containsKey("bot_registry"),
                            "review.bot_registry should be absent"),
                    () -> assertTrue(properties(review).containsKey("required_bots"),
                            "review.required_bots should stay declared"),
                    () -> assertFalse(properties(local).containsKey("upstream_mcp"),
                            "upstream_mcp should be absent"),
                    () -> assertTrue(properties(local).containsKey("plan_defaults"),
                            "plan_defaults should stay declared"),
                    () -> assertTrue(EffectiveConfigKeys
                                    .find("project.review.bot_registry").isEmpty(),
                            "the bot registry key should be absent"),
                    () -> assertTrue(EffectiveConfigKeys
                                    .find("local-config.upstream_mcp").isEmpty(),
                            "the upstream_mcp key should be absent"),
                    () -> assertTrue(CompiledDefaults
                                    .row("local-config.upstream_mcp.servers.*.connect_timeout_seconds").isEmpty(),
                            "the upstream timeout default should be absent"));
        }
    }

    @Nested
    @DisplayName("Assessment record schema")
    class AssessmentRecordSchema {

        @Test
        @DisplayName("the assessment record schema is no longer a resource of the module")
        void assessmentRecordSchemaIsGone() {
            var resources = Path.of("src/main/resources");

            assertAll("The assessment record schema is gone",
                    () -> assertTrue(Files.exists(resources.resolve(FINDINGS + "review-bot-registry.schema.json")),
                            "the findings resources should stay readable"),
                    () -> assertFalse(Files.exists(resources.resolve(FINDINGS + "assessment-record.schema.json")),
                            "the assessment record schema should be gone"));
        }

        @Test
        @DisplayName("the footprint description no longer names the assessment comparison")
        void footprintDescriptionDropsTheAssessment() {
            var qualityReport = schema(STORE + "quality-report.schema.json");
            var description = String.valueOf(object(properties(qualityReport).get("footprint"))
                    .get("description"));

            assertAll("The footprint drops the assessment",
                    () -> assertFalse(description.contains("assessment"),
                            "the assessment comparison should be absent"),
                    () -> assertTrue(description.contains("reconciliation"),
                            "the reconciliation should stay described"));
        }
    }

    @Nested
    @DisplayName("Corrected descriptions")
    class CorrectedDescriptions {

        @Test
        @DisplayName("the decision record no longer offers the removed classify point")
        void decisionPointsDropTheClassifyExample() {
            var decision = schema(STORE + "decision-record.schema.json");
            var description = String.valueOf(object(properties(decision).get("decision_point"))
                    .get("description"));

            assertAll("The removed decision point is gone",
                    () -> assertFalse(description.contains("outline.classify-change-type"),
                            "the removed classify point should be absent"),
                    () -> assertTrue(description.contains("outline.change-type"),
                            "the derivation point should be the example"),
                    () -> assertTrue(description.contains("remediation.choose"),
                            "a declared decision point should stay named"));
        }

        @Test
        @DisplayName("the outline record names the deliverable's own type, from which the server derives the plan's")
        void outlineChangeTypeDropsTheRefusal() {
            var outline = schema(STORE + "outline-record-v1.schema.json");
            var deliverables = object(properties(outline).get("deliverables"));
            var description = String.valueOf(object(properties(object(deliverables.get("items")))
                    .get("change_type")).get("description"));

            assertAll("The refusal is gone from the description",
                    () -> assertFalse(description.contains("Scope Disagreement Refusal"),
                            "the removed refusal should be absent"),
                    () -> assertFalse(description.contains("reconciled"),
                            "the dropped reconciliation should be absent"),
                    () -> assertTrue(description.contains("from which the server derives the plan's"),
                            "the derivation should be described"));
        }

        @Test
        @DisplayName("the claim_refuted description names the job-id rule and no verifier sub-state")
        void claimRefutedNamesTheJobIdRule() {
            var finding = schema(FINDINGS + "finding-record.schema.json");
            var evidence = object(properties(finding).get("evidence"));
            var description = String.valueOf(object(properties(evidence).get("claim_refuted")).get("description"));

            assertAll("The claim refuted rule reads the executed job",
                    () -> assertTrue(description.contains("job id"),
                            "the description should name the job id rule"),
                    () -> assertTrue(description.contains("raised_at_head"),
                            "the description should name the raised head"),
                    () -> assertFalse(description.contains("refutation sub-state"),
                            "the verifier sub-state should be gone"),
                    () -> assertFalse(description.contains("substitute evidence"),
                            "the substitute evidence should be gone"));
        }

        @Test
        @DisplayName("the finding record reads the realized footprint, unplanned changes included")
        void scopeClassReadsTheRealizedFootprint() {
            var finding = schema(FINDINGS + "finding-record.schema.json");
            var description = String.valueOf(object(properties(finding).get("scope_class"))
                    .get("description"));

            assertAll("The scope class reads the realized footprint",
                    () -> assertTrue(description.contains("realized footprint"),
                            "the description should name the realized footprint"),
                    () -> assertFalse(description.contains("effective footprint"),
                            "the dropped footprint wording should be absent"),
                    () -> assertTrue(description.contains("unplanned"),
                            "the description should include unplanned changes"));
        }
    }

    @Nested
    @DisplayName("Re-planning record schema")
    class ReplanRecordSchema {

        @Test
        @DisplayName("the base-advance and downstream-limit trigger kinds are gone, the three kept kinds stay")
        void triggerKindsAreGone() {
            var defs = object(schema(STORE + "replan-record.schema.json").get("$defs"));
            var trigger = object(defs.get("trigger"));
            var kinds = strings(object(properties(trigger).get("kind")), "enum");

            assertAll("The removed trigger kinds are gone",
                    () -> assertFalse(kinds.contains("base_advanced"),
                            "the base advance trigger should be absent"),
                    () -> assertFalse(kinds.contains("downstream_limit"),
                            "the downstream limit trigger should be absent"),
                    () -> assertEquals(List.of("infeasible", "merge_conflict", "ceiling"), kinds,
                            "the three kept trigger kinds are declared in order"));
        }

        @Test
        @DisplayName("the validator refuses a removed trigger kind and accepts a record of a kept kind")
        void removedTriggerKindsAreRefusedByTheValidator() {
            var replan = SchemaValidation.compile(SchemaResource.text(STORE + "replan-record.schema.json"));

            var baseAdvanced = SchemaValidation.validate(replan, replanRecord("base_advanced"));
            var downstreamLimit = SchemaValidation.validate(replan, replanRecord("downstream_limit"));
            var mergeConflict = SchemaValidation.validate(replan, replanRecord("merge_conflict"));

            assertAll("The validator reads the trigger kind of a document",
                    () -> assertFalse(baseAdvanced.isEmpty(),
                            "the base advance trigger should be refused"),
                    () -> assertFalse(downstreamLimit.isEmpty(),
                            "the downstream limit trigger should be refused"),
                    () -> assertEquals(List.of(), mergeConflict,
                            "the merge conflict record should be valid"));
        }

        /**
         * @param kind a trigger kind
         * @return a replan record valid in every member but its trigger kind (the schema's own contract)
         */
        private static String replanRecord(String kind) {
            return """
                    {"replan_id":"RP-1","trigger":{"kind":"%s","evidence_key":"the base commit and HEAD",
                    "checkpoint":"finalize.merge-sync","phase":"finalize","raised_at":"2026-01-01T00:00:00Z"},
                    "decided_by":"task","action":"continue","recorded_at":"2026-01-01T00:00:00Z"}"""
                    .formatted(kind);
        }
    }

    @Nested
    @DisplayName("Positive controls")
    class PositiveControls {

        @Test
        @DisplayName("the neighbouring members the specification kept are still declared")
        void neighboursAreStillDeclared() {
            var registerItem = schema(STORE + "register-item.schema.json");
            var trigger = object(properties(registerItem).get("trigger"));
            var epic = schema(STORE + "epic.schema.json");

            assertAll("The kept neighbours are still declared",
                    () -> assertTrue(strings(object(properties(trigger).get("kind")), "enum")
                                    .contains("base_advanced"),
                            "the base advance trigger should stay declared"),
                    () -> assertTrue(properties(epic).containsKey("overlap_max_files"),
                            "the overlap limit should stay declared"));
        }
    }

    private static Map<?, ?> status() {
        return schema(STORE + "status.schema.json");
    }

    private static Map<?, ?> schema(String resource) {
        return SchemaResource.load(resource);
    }

    private static Map<?, ?> properties(Map<?, ?> node) {
        return SchemaResource.object(node.get("properties"));
    }

    private static Map<?, ?> object(Object node) {
        return SchemaResource.object(node);
    }

    private static List<String> strings(Map<?, ?> node, String member) {
        return SchemaResource.array(node.get(member)).stream().map(String::valueOf).toList();
    }
}
