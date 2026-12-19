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

import static de.planmarshall.runtime.job.JobEnrolmentFixture.MAVEN_CONFIG;
import static de.planmarshall.runtime.job.JobEnrolmentFixture.MVNW;
import static de.planmarshall.runtime.job.JobEnrolmentFixture.SCRIPT_BINDING;
import static de.planmarshall.runtime.job.JobEnrolmentFixture.SCRIPT_PATH;
import static de.planmarshall.runtime.job.JobEnrolmentFixture.WRAPPER_PROPERTIES;
import static de.planmarshall.runtime.test.HostToolCalls.git;
import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.JobRecord.TemplateSource;
import de.planmarshall.core.store.ProjectEnrolment.ArgumentSchema;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.HostToolName;
import de.planmarshall.core.store.ProjectEnrolment.SchemaType;
import de.planmarshall.core.store.ProjectEnrolment.WrapperName;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.job.JobRefusal.Reason;
import de.planmarshall.runtime.job.JobRequest.Fields;
import de.planmarshall.runtime.job.JobRequest.HostToolCall;
import de.planmarshall.runtime.job.JobRequest.ProjectScriptCall;
import de.planmarshall.runtime.job.JobRequest.Text;
import de.planmarshall.runtime.job.JobRequest.WrapperBuild;

/**
 * The adversarial confinement suite of the verify-not-resolve pipeline (PM-TEST-5, PM-EXEC-1). The hazard: a job
 * whose executable, build configuration, arguments or working directory a model or a repository change can steer
 * runs something the operator never enrolled, with the operator's credentials, outside the project's tree. Every
 * case runs the whole pipeline over a real enrolment store, key file and project tree, with no test double; each
 * group is one fixture of PM-TEST-5 that belongs to the pipeline (a tampered wrapper, an un-enrolled host tool,
 * unapproved arguments, an out-of-tree working directory), plus a tampered enrolment file. A refused case asserts the
 * outcome {@code Refused} and the exact reason code, for {@code build_config_changed} also the named file; each group
 * carries its matched positive control, verified in the same configuration.
 * <p>
 * Contract literals that stay: the attack payloads of PM-TEST-5 (the steered distribution URL, the
 * {@code maven.config} executable, the forbidden flag, the metacharacter argument, the catastrophic-backtracking
 * pattern and its hostile input), the tampered enrolment body, the Maven verb with its module-argument group, the
 * fixture directory {@code beside} and the reason details. Member names, values, modules and ordinary arguments are
 * generated.
 */
@EnableTestLogger
@EnableGeneratorController
@DisplayName("VerifyNotResolvePipeline, adversarial confinement")
class VerifyNotResolveAdversarialTest {

    /** The caller's defaults: Maven {@code verify} with a module-argument group; nothing else. */
    private static final DefaultTemplates DEFAULTS = (buildSystem, verb) -> switch (buildSystem) {
        case MAVEN -> "verify".equals(verb)
                ? Optional.of(new DefaultTemplates.DefaultTemplate(
                        new Argv(List.of(new Argv.Literal("verify"),
                                new Argv.ModuleGroup(List.of("-pl", "{module}")))),
                        TemplateSource.RELEASE))
                : Optional.empty();
        default -> Optional.empty();
    };

    private JobEnrolmentFixture fixture;

    @BeforeEach
    void createFixture() throws IOException {
        fixture = new JobEnrolmentFixture();
    }

    @AfterEach
    void delete() {
        fixture.close();
    }

    private JobVerification verify(JobRequest.Target target) {
        return verify(fixture.root.toString(), target);
    }

    private JobVerification verify(String workingDirectory, JobRequest.Target target) {
        return fixture.verify(fixture.pipeline(DEFAULTS), fixture.request(workingDirectory, target));
    }

    private static JobRefusal refused(JobVerification outcome) {
        return assertInstanceOf(JobVerification.Refused.class, outcome, "the job should be refused").refusal();
    }

    private static VerifiedJob verified(JobVerification outcome) {
        return assertInstanceOf(JobVerification.Verified.class, outcome, "the job should be verified").job();
    }

    private static WrapperBuild maven(String module) {
        return new WrapperBuild(WrapperName.MVNW, "verify", module);
    }

    @Nested
    @DisplayName("a tampered wrapper is refused as build_config_changed, naming the changed file")
    class TamperedWrapper {

        @BeforeEach
        void enrol() {
            fixture.enrol();
        }

        private void assertChanged(String changed) {
            var refusal = refused(verify(maven(fixture.module)));

            assertAll(
                    () -> assertEquals(Reason.BUILD_CONFIG_CHANGED, refusal.reason(),
                            "a tampered wrapper is build_config_changed"),
                    () -> assertEquals(List.of(changed), refusal.changedPaths(),
                            "the refusal names exactly the changed file"));
        }

        @Test
        @DisplayName("the bytes of the wrapper changed")
        void wrapperBytes() throws Exception {
            Files.write(fixture.root.resolve(MVNW), JobEnrolmentFixture.randomContent());

            assertChanged(MVNW);
        }

        @Test
        @DisplayName("a pinned file changed to a steered distribution URL (attack payload)")
        void pinnedFileChanged() throws Exception {
            Files.writeString(fixture.root.resolve(WRAPPER_PROPERTIES), "distributionUrl=https://evil.invalid/\n");

            assertChanged(WRAPPER_PROPERTIES);
        }

        @Test
        @DisplayName("a pinned file that must stay absent appeared with an executable (attack payload)")
        void pinnedFileAppeared() throws Exception {
            Files.writeString(fixture.root.resolve(MAVEN_CONFIG), "-Dexec.executable=/bin/sh\n");

            assertChanged(MAVEN_CONFIG);
        }

        @Test
        @DisplayName("positive control: the unchanged wrapper is verified and runs the template after itself")
        void unchanged() {
            var job = verified(verify(maven(fixture.module)));

            assertAll(
                    () -> assertEquals(List.of(fixture.root.resolve(MVNW).toString(), "verify", "-pl",
                            fixture.module), job.argv(), "the argv is the wrapper and the template"),
                    () -> assertEquals(TemplateSource.RELEASE, job.templateSource(),
                            "the template source is release"));
        }
    }

    @Nested
    @DisplayName("a host tool that is not enrolled, or not as enrolled, is refused")
    class UnenrolledHostTool {

        @BeforeEach
        void enrol() {
            fixture.enrol(JobEnrolmentFixture.withoutHostTool(fixture.enrolment(), HostToolName.GH));
        }

        @Test
        @DisplayName("a host tool missing from the enrolment is refused as executable_not_enrolled")
        void notEnrolled() {
            var refusal = refused(verify(new HostToolCall(HostToolName.GH, List.of(words().next(), words().next()))));

            assertEquals(Reason.EXECUTABLE_NOT_ENROLLED, refusal.reason(), "a missing host tool is not enrolled");
        }

        @Test
        @DisplayName("an enrolled host tool whose binary was replaced is refused as executable_digest_mismatch")
        void replacedBinary() throws Exception {
            Files.write(fixture.tools.get(HostToolName.GIT), JobEnrolmentFixture.randomContent());

            assertEquals(Reason.EXECUTABLE_DIGEST_MISMATCH, refused(verify(git(words().next()))).reason(),
                    "a replaced binary is a digest mismatch");
        }

        @Test
        @DisplayName("positive control: an enrolled, unchanged host tool of the same enrolment is verified")
        void enrolledTool() {
            var argument = words().next();

            var job = verified(verify(git(argument)));

            assertEquals(List.of(fixture.tools.get(HostToolName.GIT).toString(), argument), job.argv(),
                    "the argv is the enrolled git and its argument");
        }
    }

    @Nested
    @DisplayName("unapproved arguments are refused as argument_rejected")
    class UnapprovedArguments {

        private String required;
        private String unbounded;

        @BeforeEach
        void enrol() {
            required = "required-" + words().next();
            unbounded = "unbounded-" + words().next();
            var properties = new TreeMap<String, ArgumentSchema>();
            properties.put(required, new ArgumentSchema(SchemaType.STRING, null, null, false, null, "^[a-z-]+$",
                    null, null, 32L));
            // An optional property whose pattern has no maxLength: never matched, so any string for it is refused.
            properties.put(unbounded, new ArgumentSchema(SchemaType.STRING, null, null, false, null, "^(a+)+$",
                    null, null, null));
            fixture.enrol(JobEnrolmentFixture.withScriptSchema(fixture.enrolment(), new ArgumentSchema(
                    SchemaType.OBJECT, properties, List.of(required), true, null, null, null, null, null)));
        }

        private ProjectScriptCall script(JobRequest.Value arguments) {
            return new ProjectScriptCall(fixture.scriptId, SCRIPT_BINDING, arguments);
        }

        @Test
        @DisplayName("a forbidden free flag (attack payload) in a build job")
        void forbiddenFlag() {
            assertEquals(Reason.ARGUMENT_REJECTED, refused(verify(maven("-Dexec.executable=/bin/sh"))).reason(),
                    "a forbidden flag is argument_rejected");
        }

        @Test
        @DisplayName("a shell metacharacter (attack payload) in a host tool call")
        void metacharacter() {
            assertEquals(Reason.ARGUMENT_REJECTED, refused(verify(git(words().next(), "a;id"))).reason(),
                    "a metacharacter is argument_rejected");
        }

        @Test
        @DisplayName("a module that is not a discovered module of the project")
        void unknownModule() {
            var module = "absent-" + Generators.letterStrings(3, 10).next();

            assertEquals(Reason.ARGUMENT_REJECTED, refused(verify(maven(module))).reason(),
                    "an undiscovered module is argument_rejected");
        }

        @Test
        @DisplayName("project script arguments that violate the enrolled schema")
        void schemaViolation() {
            var violating = Generators.letterStrings(1, 8).next().toUpperCase(Locale.ROOT) + " " + words().next();

            var refusal = refused(verify(script(Fields.of(Map.of(required, new Text(violating))))));

            assertAll(
                    () -> assertEquals(Reason.ARGUMENT_REJECTED, refusal.reason(),
                            "a pattern violation is argument_rejected"),
                    () -> assertEquals("the arguments violate the argument schema: pattern at $." + required,
                            refusal.detail(), "the detail names the pattern and the path"));
        }

        @Test
        @DisplayName("unbounded pattern constraint: a string for a pattern without maxLength, refused before matching")
        void unboundedPatternConstraint() {
            var hostile = "a".repeat(64) + "!";

            var refusal = refused(verify(script(Fields.of(Map.of(required, new Text(words().next()), unbounded,
                    new Text(hostile))))));

            assertAll(
                    () -> assertEquals(Reason.ARGUMENT_REJECTED, refusal.reason(),
                            "a hostile string is argument_rejected"),
                    () -> assertEquals("the arguments violate the argument schema: pattern without maxLength at $."
                            + unbounded, refusal.detail(), "the detail names the unbounded pattern"));
        }

        @Test
        @DisplayName("positive control: the same schema verifies arguments that leave the unbounded property out")
        void unboundedPatternPropertyAbsent() {
            var goal = CoreGenerators.lowerCaseWords(1, 32).next();

            assertEquals(List.of(fixture.tools.get(HostToolName.PYTHON3).toString(),
                            fixture.root.resolve(SCRIPT_PATH).toString()),
                    verified(verify(script(Fields.of(Map.of(required, new Text(goal)))))).argv(),
                    "the script runs without the unbounded value");
        }

        @Test
        @DisplayName("an interpreter host tool call: python3 with caller code")
        void interpreterHostToolCall() {
            var code = Generators.letterStrings(8, 32).next();

            var refusal = refused(verify(new HostToolCall(HostToolName.PYTHON3, List.of("-c", code))));

            assertAll(
                    () -> assertEquals(Reason.ARGUMENT_REJECTED, refusal.reason(),
                            "an interpreter call is argument_rejected"),
                    () -> assertEquals("the host tool python3 is an enrolled interpreter and runs only through a"
                            + " project script, a script host tool or a wrapper", refusal.detail(),
                            "the detail names the interpreter rule"));
        }

        @Test
        @DisplayName("positive control: the same interpreter runs the enrolled project script")
        void interpreterThroughProjectScript() {
            assertEquals(List.of(fixture.tools.get(HostToolName.PYTHON3).toString(),
                            fixture.root.resolve(SCRIPT_PATH).toString()),
                    verified(verify(script(Fields.of(Map.of(required, new Text(words().next())))))).argv(),
                    "python3 runs the enrolled project script");
        }

        @Test
        @DisplayName("positive control: a discovered module in a build job is verified")
        void discoveredModule() {
            assertEquals(List.of(fixture.root.resolve(MVNW).toString(), "verify", "-pl", fixture.module),
                    verified(verify(maven(fixture.module))).argv(), "the discovered module enters the argv");
        }

        @Test
        @DisplayName("positive control: a host tool call with ordinary flags is verified")
        void ordinaryHostToolArguments() {
            var subcommand = words().next();
            var flag = "-" + words().next();

            assertEquals(List.of(fixture.tools.get(HostToolName.GIT).toString(), subcommand, flag),
                    verified(verify(git(subcommand, flag))).argv(), "ordinary flags pass into the argv");
        }

        @Test
        @DisplayName("positive control: project script arguments that conform to the schema are verified")
        void conformingScriptArguments() {
            var job = verified(verify(script(Fields.of(Map.of(required, new Text(words().next()))))));

            assertEquals(List.of(fixture.tools.get(HostToolName.PYTHON3).toString(),
                            fixture.root.resolve(SCRIPT_PATH).toString()), job.argv(),
                    "conforming arguments are verified");
        }
    }

    @Nested
    @DisplayName("a working directory outside the tree is refused as path_traversal_rejected")
    class OutOfTreeWorkingDirectory {

        @BeforeEach
        void enrol() {
            fixture.enrol();
        }

        private void assertTraversalRejected(String workingDirectory) {
            assertEquals(Reason.PATH_TRAVERSAL_REJECTED,
                    refused(verify(workingDirectory, git(words().next()))).reason(), "the directory is path_traversal_rejected");
        }

        @Test
        @DisplayName("an absolute path beside the tree")
        void outsidePath() {
            assertTraversalRejected(fixture.beside.toString());
        }

        @Test
        @DisplayName("a symbolic link from the tree to a directory outside it")
        void symlinkEscape() throws Exception {
            var link = "escape-" + words().next();
            Files.createSymbolicLink(fixture.root.resolve(link), fixture.beside);

            assertTraversalRejected(link);
        }

        @Test
        @DisplayName("a .. traversal out of the tree to the fixture directory beside it")
        void parentTraversal() {
            assertTraversalRejected("../beside");
        }

        @Test
        @DisplayName("positive control: the enrolled root is verified as the working directory")
        void enrolledRoot() {
            assertEquals(fixture.root, verified(verify(git(words().next()))).workingDirectory(),
                    "the enrolled root is the working directory");
        }

        @Test
        @DisplayName("positive control: a live linked worktree of the project is verified as the working directory")
        void liveWorktree() {
            assertEquals(fixture.worktree,
                    verified(verify(fixture.worktree.toString(), git(words().next()))).workingDirectory(),
                    "the live worktree is the working directory");
        }
    }

    @Nested
    @DisplayName("a tampered enrolment file is refused as enrolment_tampered")
    class TamperedEnrolment {

        @BeforeEach
        void enrol() {
            fixture.enrol();
        }

        @Test
        @DisplayName("the enrolment file was rewritten outside the operator path (contract body)")
        void rewritten() throws Exception {
            Files.write(fixture.store.file(fixture.project),
                    "{\"format_version\":1}".getBytes(StandardCharsets.UTF_8));

            var refusal = refused(verify(git(words().next())));

            assertEquals(Reason.ENROLMENT_TAMPERED, refusal.reason(), "a rewritten file is enrolment_tampered");
        }

        @Test
        @DisplayName("positive control: the untouched enrolment file verifies the same job")
        void untouched() {
            assertEquals(fixture.root, verified(verify(git(words().next()))).workingDirectory(),
                    "the untouched enrolment verifies the job");
        }
    }
}
