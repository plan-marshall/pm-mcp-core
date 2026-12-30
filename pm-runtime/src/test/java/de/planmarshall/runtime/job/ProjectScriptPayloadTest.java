/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord.SelfReportContradiction;
import de.planmarshall.core.store.ProjectEnrolment.WorkerKind;
import de.planmarshall.runtime.job.ProjectScriptPayload.Input;
import de.planmarshall.runtime.job.ProjectScriptPayload.Output;
import de.planmarshall.runtime.job.ProjectScriptPayload.Status;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The two payloads of a project script (PM-EXT-5) keep to their schemas, and an answer that does not is none.
 * <p>
 * Contract literals that stay: the members and the values the two schemas declare; both files are read from the class
 * path.
 */
@EnableGeneratorController
@DisplayName("The payloads of a project script")
class ProjectScriptPayloadTest {

    private static final String INPUT = "de/planmarshall/runtime/job/project-script-input-v1.schema.json";
    private static final String OUTPUT = "de/planmarshall/runtime/job/project-script-output-v1.schema.json";

    private String summary;

    @BeforeEach
    void draw() {
        summary = RuntimeGenerators.words().next();
    }

    private static Map<?, ?> properties(Map<?, ?> schema) {
        return SchemaResource.object(schema.get("properties"));
    }

    private static List<String> names(Iterable<?> values) {
        var names = new ArrayList<String>();
        values.forEach(value -> names.add(String.valueOf(value)));
        return names;
    }

    private String answer(String status, String findings) {
        return "{\"format_version\":1,\"status\":\"" + status + "\",\"summary\":\"" + summary
                + "\",\"facts\":{\"a\":[1]},\"findings\":[" + findings + "],\"diagnostics\":[\"x\"]}";
    }

    private static Input input(String planId) {
        return Input.builder().jobId(new JobId(RuntimeGenerators.jobIds(JobId.Kind.PROJECT_SCRIPT).next()))
                .planId(planId).workerKind(WorkerKind.TREE_SETUP).workspaceRoot(Path.of("/project"))
                .worktree(Path.of("/project/tree")).worktreeSha(RuntimeGenerators.sha256Digests().next()).build();
    }

    @Test
    @DisplayName("the input holds the members of its schema in its order, with the values of the run")
    void inputKeepsItsSchema() {
        var run = input(RuntimeGenerators.planIds().next());

        var written = SchemaResource.object(SchemaResource.parse(
                new String(ProjectScriptPayload.write(run), StandardCharsets.UTF_8)));

        assertAll(
                () -> assertEquals(names(properties(SchemaResource.load(INPUT)).keySet()), names(written.keySet()),
                        "the members are those of the schema in order"),
                () -> assertEquals(run.jobId().value(), written.get("job_id"), "the input names the job"),
                () -> assertEquals(run.planId(), written.get("plan_id"), "the input names the plan"),
                () -> assertEquals("tree_setup", written.get("worker_kind"), "the input names the worker kind"),
                () -> assertEquals("/project", written.get("workspace_root"), "the input names the checkout"),
                () -> assertEquals("/project/tree", written.get("worktree_path"), "the input names the tree"),
                () -> assertEquals(run.worktreeSha(), written.get("worktree_sha"), "the input has the tree's digest"));
    }

    @Test
    @DisplayName("the plan of a run without one is null")
    void inputWithoutPlan() {
        var written = new String(ProjectScriptPayload.write(input(null)), StandardCharsets.UTF_8);

        assertTrue(written.contains("\"plan_id\":null"), "a run of no plan names none");
    }

    @Test
    @DisplayName("the members, the bounds and the values of an answer are those of its schema")
    void outputKeepsItsSchema() {
        var output = properties(SchemaResource.load(OUTPUT));
        var items = SchemaResource.object(SchemaResource.object(output.get("findings")).get("items"));
        var finding = properties(items);
        assertAll(
                () -> assertEquals(ProjectScriptPayload.OUTPUT_MEMBERS, names(output.keySet()),
                        "the members of the answer are the schema's"),
                () -> assertEquals(ProjectScriptPayload.FINDING_MEMBERS, names(finding.keySet()),
                        "the members of a finding are the schema's"),
                () -> assertEquals(Arrays.stream(Status.values()).map(Status::wireName).toList(),
                        names(SchemaResource.array(SchemaResource.object(output.get("status")).get("enum"))),
                        "the statuses are those of the schema"),
                () -> assertEquals(ProjectScriptPayload.SEVERITIES,
                        names(SchemaResource.array(SchemaResource.object(finding.get("severity")).get("enum"))),
                        "the severities are those of the schema"),
                () -> assertEquals(ProjectScriptPayload.MAX_SUMMARY,
                        ((Number) SchemaResource.object(output.get("summary")).get("maxLength")).intValue(),
                        "the longest summary is the schema's"),
                () -> assertEquals(ProjectScriptPayload.MAX_MESSAGE,
                        ((Number) SchemaResource.object(finding.get("message")).get("maxLength")).intValue(),
                        "the longest message is the schema's"));
    }

    @Test
    @DisplayName("the last line that is an object is the answer")
    void lastObject() {
        var finding = "{\"category\":\"c\",\"severity\":\"major\",\"message\":\"m\",\"file\":null,\"line\":3,"
                + "\"column\":null,\"rule_id\":\"r\"}";
        var output = "{not an answer\n" + answer("failed", "") + "\ntext\n" + answer("succeeded", finding) + "\nbye\n";

        assertEquals(Optional.of(new Output(Status.SUCCEEDED, summary, 1)), ProjectScriptPayload.read(output),
                "the last object line is read with its finding");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "", "no object at all", "{", "{}",
            "{\"format_version\":2,\"status\":\"succeeded\",\"summary\":\"s\",\"facts\":{},\"findings\":[]}",
            "{\"format_version\":1,\"status\":\"done\",\"summary\":\"s\",\"facts\":{},\"findings\":[]}",
            "{\"format_version\":1,\"status\":\"succeeded\",\"summary\":\"\",\"facts\":{},\"findings\":[]}",
            "{\"format_version\":1,\"status\":\"succeeded\",\"summary\":\"s\",\"facts\":[],\"findings\":[]}",
            "{\"format_version\":1,\"status\":\"succeeded\",\"summary\":\"s\",\"facts\":{}}",
            "{\"format_version\":1,\"status\":\"succeeded\",\"summary\":\"s\",\"facts\":{},\"findings\":[],\"x\":1}",
            "{\"format_version\":1,\"status\":\"succeeded\",\"summary\":\"s\",\"facts\":{},\"findings\":[{}]}",
            "{\"format_version\":1,\"status\":\"succeeded\",\"summary\":\"s\",\"facts\":{},\"findings\":"
                    + "[{\"category\":\"c\",\"severity\":\"bad\",\"message\":\"m\"}]}",
            "{\"format_version\":1,\"status\":\"succeeded\",\"summary\":\"s\",\"facts\":{},\"findings\":"
                    + "[{\"category\":\"c\",\"severity\":\"info\",\"message\":\"m\",\"line\":0}]}",
            "{\"format_version\":1,\"status\":\"succeeded\",\"summary\":\"s\",\"facts\":{},\"findings\":"
                    + "[{\"category\":\"c\",\"severity\":\"info\",\"message\":\"m\",\"more\":0}]}"})
    @DisplayName("an output without a line that keeps to the schema holds no answer")
    void noAnswer(String output) {
        assertEquals(Optional.empty(), ProjectScriptPayload.read(output), "nothing is taken for an answer");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"1", "1.0", "1e2", "9223372036854775808"})
    @DisplayName("a position is every number the schema calls an integer from 1")
    void wholeNumbers(String line) {
        var finding = "{\"category\":\"c\",\"severity\":\"info\",\"message\":\"m\",\"line\":" + line + "}";

        assertEquals(Optional.of(new Output(Status.SUCCEEDED, summary, 1)),
                ProjectScriptPayload.read(answer("succeeded", finding)), "the position keeps to the schema");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"1.0", "1e0", "10e-1"})
    @DisplayName("the format version is every number the schema takes for 1")
    void versionAsNumber(String version) {
        var output = answer("succeeded", "").replace("\"format_version\":1", "\"format_version\":" + version);

        assertEquals(Optional.of(new Output(Status.SUCCEEDED, summary, 0)), ProjectScriptPayload.read(output),
                "the version keeps to the schema");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"1.5", "0", "\"1\"", "null", "true", "1,\"format_version\":1"})
    @DisplayName("another format version, a second one and one that is no number make no answer")
    void otherVersion(String version) {
        var output = answer("succeeded", "").replace("\"format_version\":1", "\"format_version\":" + version);

        assertEquals(Optional.empty(), ProjectScriptPayload.read(output), "the version is refused");
    }

    @Test
    @DisplayName("text behind the answer on its line makes no answer")
    void textBehindTheAnswer() {
        assertEquals(Optional.empty(), ProjectScriptPayload.read(answer("succeeded", "") + " {}"),
                "the line holds more than the answer");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"0.0", "-1", "1.5", "\"1\"", "true"})
    @DisplayName("a position that is no integer from 1 makes no answer")
    void noPosition(String line) {
        var finding = "{\"category\":\"c\",\"severity\":\"info\",\"message\":\"m\",\"line\":" + line + "}";

        assertEquals(Optional.empty(), ProjectScriptPayload.read(answer("succeeded", finding)),
                "the position is refused");
    }

    @Test
    @DisplayName("the bound of a summary counts characters as the schema does, one outside the basic plane once")
    void longestSummary() {
        summary = "\uD83D\uDE00".repeat(ProjectScriptPayload.MAX_SUMMARY);

        assertEquals(Optional.of(new Output(Status.SUCCEEDED, summary, 0)),
                ProjectScriptPayload.read(answer("succeeded", "")), "a summary at its bound is read");
    }

    @Test
    @DisplayName("a summary longer than its bound is no answer")
    void longSummary() {
        summary = "s".repeat(ProjectScriptPayload.MAX_SUMMARY + 1);

        assertEquals(Optional.empty(), ProjectScriptPayload.read(answer("succeeded", "")),
                "a summary beyond its bound is refused");
    }

    @Test
    @DisplayName("a status that contradicts the exit code is recorded and no success")
    void contradiction() {
        var code = Generators.integers(1, 120).next();
        var claimed = TreeSetupCheck.parse(answer("succeeded", ""), code);
        var denied = TreeSetupCheck.parse(answer("failed", ""), 0);
        var agreed = TreeSetupCheck.parse(answer("succeeded", ""), 0);
        var none = TreeSetupCheck.parse(summary, 0);

        assertAll(
                () -> assertEquals(new SelfReportContradiction("succeeded", (long) code, "exit code " + code),
                        claimed.selfReportContradiction(), "a claimed success contradicts a failing exit"),
                () -> assertEquals(new SelfReportContradiction("failed", 0L, "exit code 0"),
                        denied.selfReportContradiction(), "a claimed failure contradicts a clean exit"),
                () -> assertNull(agreed.selfReportContradiction(), "an agreeing answer contradicts nothing"),
                () -> assertEquals(List.of(true, false), List.of(agreed.successMarker(), none.successMarker()),
                        "only an answer is the evidence of a success"));
    }
}
