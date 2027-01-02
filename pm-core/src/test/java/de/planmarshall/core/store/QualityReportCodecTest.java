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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.SuppressReason;
import de.planmarshall.core.store.QualityReportRecord.Missing;
import de.planmarshall.core.store.QualityReportRecord.Mode;
import de.planmarshall.core.store.QualityReportRecord.Populations;
import de.planmarshall.core.store.QualityReportRecord.Status;
import de.planmarshall.core.store.ReportQualityChain.Presence;
import de.planmarshall.core.store.ReportQualityChain.StepRow;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The one shape of {@code quality-report.json} (PM-WF-30, PM-IMPL-2): what the codec writes fits the schema and reads
 * back, and a document with another shape is refused. The member names and the enumerated values are wire contracts.
 */
@EnableGeneratorController
@DisplayName("The codec of the quality report")
class QualityReportCodecTest {

    private static final String SCHEMA = "de/planmarshall/core/store/quality-report.schema.json";
    private static final Path FILE = Path.of(QualityReportStore.FILE_NAME);

    private QualityReportRecord report;

    @BeforeEach
    void createReport() {
        report = CoreGenerators.qualityReportRecords().next();
    }

    private static String written(QualityReportRecord report) {
        return new String(QualityReportCodec.write(report), UTF_8);
    }

    private static List<String> violations(String document) {
        return SchemaValidation.validate(SchemaValidation.compile(SchemaResource.text(SCHEMA)), document).stream()
                .map(Object::toString).toList();
    }

    private static void assertRoundTrip(QualityReportRecord report) {
        assertAll(() -> assertEquals(List.of(), violations(written(report)), "the document fits the schema"),
                () -> assertEquals(report, QualityReportCodec.read(FILE, QualityReportCodec.write(report)),
                        "the document reads back as it was written"));
    }

    @Test
    @DisplayName("the report of a plan, that of a corpus and one without reviews and usage are written and read")
    void roundTrips() {
        assertRoundTrip(report);
        assertRoundTrip(CoreGenerators.qualityReportRecords().corpus());
        var missing = List.of(new QualityReportRecord.Missing(report.plans().getFirst(), "no_pull_request"));
        assertRoundTrip(report.toBuilder().reviewRetrospective(null).reviewMissing(missing).spend(null)
                .spendMissing(missing).build());
    }

    @Test
    @DisplayName("the members of the document are those of the schema, and both sides require each of them")
    void parity() {
        var schema = SchemaParity.load(SCHEMA);
        var document = QualityReportCodec.write(report);

        assertAll(() -> assertEquals(SchemaParity.properties(schema), SchemaParity.members(document),
                        "the members in the order of the schema"),
                () -> assertEquals(SchemaParity.properties(schema), SchemaParity.required(schema),
                        "the schema requires every member"),
                () -> assertEquals(new TreeSet<>(SchemaParity.properties(schema)),
                        SchemaParity.requiredByCodec(document, QualityReportCodec::read),
                        "the codec refuses a document without one"));
    }

    @Test
    @DisplayName("every object of the schema is closed and requires all its members")
    void closed() {
        var open = new ArrayList<String>();
        collectOpen("report", SchemaParity.load(SCHEMA), open);

        assertEquals(List.of(), open, "no object takes or lacks a member");
    }

    private static void collectOpen(String path, Object value, List<String> open) {
        if (value instanceof Map<?, ?> object) {
            if (object.get("properties") instanceof Map<?, ?> properties
                    && !(Boolean.FALSE.equals(object.get("additionalProperties"))
                    && object.get("required") instanceof List<?> required
                    && required.equals(List.copyOf(properties.keySet())))) {
                open.add(path);
            }
            object.forEach((name, member) -> collectOpen(path + "." + name, member, open));
        } else if (value instanceof List<?> list) {
            list.forEach(element -> collectOpen(path, element, open));
        }
    }

    private static List<String> enumeration(String path) {
        Object at = SchemaParity.load(SCHEMA);
        for (var name : path.split(" ")) {
            at = SchemaParity.object(at).get(name);
        }
        return ((List<?>) at).stream().filter(String.class::isInstance).map(String::valueOf).toList();
    }

    static Stream<Arguments> enumerations() {
        return Stream.of(
                Arguments.of("the states", names(ReportCount.State.values(), ReportCount.State::wireName),
                        "$defs count properties state enum"),
                Arguments.of("the presences", names(Presence.values(), WireNamed::wireName),
                        "properties quality_chain properties steps items properties presence enum"),
                Arguments.of("the reasons of a zero", names(ReportCount.ZeroReason.values(),
                        ReportCount.ZeroReason::wireName), "$defs count properties zero_reason enum"),
                Arguments.of("the assurance verdicts", assuranceVerdicts(),
                        "properties quality_chain properties steps items properties assurance_verdict enum"),
                Arguments.of("the populations of a phase", names(MetricsRow.Population.values(),
                        MetricsRow.Population::wireName),
                        "$defs spend properties per_phase items properties usage_population enum"),
                Arguments.of("the populations of a spend class", names(MetricsRow.Population.values(),
                        MetricsRow.Population::wireName),
                        "$defs spend properties per_spend_class items properties usage_population enum"),
                Arguments.of("the populations of a cause", names(MetricsRow.Population.values(),
                        MetricsRow.Population::wireName),
                        "$defs spend properties per_step items properties causes items properties usage_population enum"),
                Arguments.of("the deficits", names(ReportReviews.Deficit.values(), WireNamed::wireName),
                        "$defs reviews properties plans items properties review_deficit enum"),
                Arguments.of("the gate verdicts", names(ReportReviews.GateVerdict.values(), WireNamed::wireName),
                        "$defs reviews properties plans items properties gate_verdict enum"),
                Arguments.of("the reviewed trees", names(ReportReviews.ReviewedTree.values(), WireNamed::wireName),
                        "$defs reviews properties pull_requests items properties reviewed_tree enum"),
                Arguments.of("the bypasses", names(ReportReviews.BypassKind.values(), WireNamed::wireName),
                        "$defs reviews properties pull_requests items properties bypasses items properties kind enum"),
                Arguments.of("the participations", names(ReportReviews.Participation.values(), WireNamed::wireName),
                        "$defs reviews properties reviewers items properties participation enum"),
                Arguments.of("the phases", names(MetricsRow.Phase.values(), MetricsRow.Phase::wireName),
                        "$defs spend properties per_phase items properties phase enum"),
                Arguments.of("the boundaries", names(ReportSpend.Boundary.values(), WireNamed::wireName),
                        "$defs spend properties per_phase items properties boundary enum"),
                Arguments.of("the spend classes", names(MetricsRow.SpendClass.values(),
                        MetricsRow.SpendClass::wireName),
                        "$defs spend properties per_spend_class items properties spend_class enum"),
                Arguments.of("the outcomes", names(MetricsRow.Outcome.values(), MetricsRow.Outcome::wireName),
                        "$defs spend properties per_spend_class items properties outcome enum"),
                Arguments.of("the causes", names(Firing.Cause.values(), Firing.Cause::wireName),
                        "$defs spend properties per_step items properties causes items properties cause enum"),
                Arguments.of("the statuses", names(Status.values(), WireNamed::wireName),
                        "properties instruments items properties status enum"),
                Arguments.of("the resolutions", names(Resolution.values(), Resolution::wireName),
                        "$defs yield properties by_resolution required"),
                Arguments.of("the sources", names(FindingSourceKind.values(), FindingSourceKind::wireName),
                        "$defs yield properties by_source required"),
                Arguments.of("the severities", names(Severity.values(), Severity::wireName),
                        "$defs yield properties by_severity required"),
                Arguments.of("the reasons of a suppression", names(SuppressReason.values(), SuppressReason::wireName),
                        "$defs yield properties by_suppress_reason required"));
    }

    private static TreeSet<String> assuranceVerdicts() {
        var verdicts = new TreeSet<>(StepRecord.ASSURANCE_VERDICTS);
        verdicts.add(StepRow.UNADJUDICATED);
        return verdicts;
    }

    private static <E> TreeSet<String> names(E[] values, Function<E, String> name) {
        return new TreeSet<>(Arrays.stream(values).map(name).toList());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("enumerations")
    @DisplayName("the values of the record are those of the schema")
    void enumeratedValues(String name, TreeSet<String> values, String path) {
        assertEquals(values, new TreeSet<>(enumeration(path)), name + " are those of the schema");
    }

    @ParameterizedTest(name = "{1}")
    @CsvSource(delimiter = '|', textBlock = """
            "gates_merge":false      | "gates_merge":true
            "mode":"plan"            | "mode":"epic"
            "mode":"plan"            | "mode":"corpus"
            "presence":"fired"       | "presence":"ran"
            "state":"withheld"       | "state":"measured"
            "self_included":true     | "self_included":false
            "assurance_verdict":"checked" | "assurance_verdict":"passed"
            "step_id":"default:self-review" | "step_id":"self-review"
            "step_id":"default:step-fired" | "step_id":"fired"
            "state":"measured","cause":null | "state":"","cause":null
            "code":"admitted_not_fired" | "code":""
            "instrument":"presence"  | "instrument":""
            "state":"withheld"       | "state":"hidden"
            "firings":0              | "firings":-1
            "firings":0              | "firings":4294967296
            "firings":0              | "firings":0,"score":1
            "firings":0              | "firings":0.5
            "firings":0              | "firings":"0"
            "engine_version":"0.1"   | "engine_version":null
            "engine_version":"0.1"   | "engine_version":"0.1","engine_version":"0.1"
            "format_version":1       | "format_version":2
            """, quoteCharacter = '\'')
    @DisplayName("a document that does not have the one shape of a report is refused")
    void refused(String from, String to) {
        var document = written(report);
        var changed = document.replace(from, to).getBytes(UTF_8);

        assertTrue(document.contains(from), "the document holds what is changed");
        assertThrows(StoreRefusal.class, () -> QualityReportCodec.read(FILE, changed),
                "the changed document is refused");
    }

    @Test
    @DisplayName("a population larger than an integer is read back, because tokens can reach it")
    void largePopulation() {
        var population = Integer.MAX_VALUE + Generators.longs(1L, 1_000_000L).next();

        assertRoundTrip(report.toBuilder().qualityChain(chainWith(ReportCount.unmeasured(population))).build());
        assertRoundTrip(report.toBuilder().qualityChain(chainWith(ReportCount.unmeasured(Long.MAX_VALUE))).build());
    }

    private ReportQualityChain chainWith(ReportCount unattributed) {
        var chain = report.qualityChain();
        return new ReportQualityChain(chain.steps(), chain.coverage(), chain.admitted(), chain.found(), unattributed,
                chain.secondReadingYield(), chain.escapeDistance(), chain.apart());
    }

    @Test
    @DisplayName("an admitted step that did not run may say why, and one that ran does not")
    void reasonOfAStep() {
        var row = StepRow.builder().planId(report.plans().getFirst()).stepId("default:self-review").firings(0)
                .versions(List.of());
        row.presence(Presence.ADMITTED_NOT_FIRED).reason("no_change");

        assertEquals("no_change", row.build().reason(), "the reason the step was skipped for");
        row.presence(Presence.AFTER_WINDOW);
        assertThrows(IllegalArgumentException.class, row::build, "a step after the report needs no reason");
        row.presence(Presence.NOT_ADMITTED).reason(null);
        assertThrows(IllegalArgumentException.class, row::build, "a step that was left out says why");
    }

    @Test
    @DisplayName("an instant in another writing is refused")
    void instant() {
        var computedAt = report.computedAt().toString();
        var changed = written(report).replace(computedAt, computedAt.replace("Z", "+00:00")).getBytes(UTF_8);

        assertThrows(StoreRefusal.class, () -> QualityReportCodec.read(FILE, changed),
                "one instant has one writing");
    }

    @Test
    @DisplayName("a footprint without the change ledger is read back, and names nobody's changes")
    void footprintWithoutLedger() {
        var difference = new ReportFootprint.Difference(List.of("a/A.java"), List.of("b/B.java"));
        var unread = ReportFootprint.builder().planId(report.plans().getFirst())
                .state(ReportFootprint.CHANGE_LEDGER_UNREAD).cause("no_changes").declaredDerived(difference)
                .declaredRealized(difference).derivedRealized(difference).modifyShortfall(List.of("a/A.java"))
                .untouchedConditional(List.of()).untouchedReadOnly(List.of()).coverage(ReportCount.unmeasured(1))
                .unplanned(List.of()).autofixPaths(List.of()).deliverables(List.of()).build();
        var unplanned = unread.toBuilder().unplanned(List.of("b/B.java"));
        var autofix = unread.toBuilder().autofixPaths(List.of("b/B.java"));
        var uncompared = unread.toBuilder().declaredRealized(null);
        var noDeliverables = unread.toBuilder().deliverablesUnread("no_deliverables").build();

        assertRoundTrip(report.toBuilder().footprint(List.of(unread)).build());
        assertRoundTrip(report.toBuilder().footprint(List.of(noDeliverables)).build());
        assertThrows(IllegalArgumentException.class, unplanned::build, "nobody knows that it was unplanned");
        assertThrows(IllegalArgumentException.class, autofix::build, "nor that a quality gate made it");
        assertThrows(IllegalArgumentException.class, uncompared::build, "the capture itself was compared");
    }

    private static StepRow stepOfAnotherPlan() {
        return StepRow.builder().planId("other").stepId("default:self-review").presence(Presence.AFTER_WINDOW)
                .versions(List.of()).build();
    }

    private static ReportReviews withReviewerOfAnotherPlan(QualityReportRecord report) {
        var reviews = Objects.requireNonNull(report.reviewRetrospective());
        return new ReportReviews(reviews.plans(), reviews.pullRequests(), List.of(new ReportReviews.ReviewerRow("other",
                        "bot", true, ReportReviews.Participation.UNMEASURABLE, List.of(), ReportCount.unmeasurable(),
                        ReportCount.unmeasurable(), List.of())), reviews.coverage(), reviews.gateEscapes(),
                reviews.notEscapes());
    }

    static Stream<Arguments> contradictions() {
        var corpus = CoreGenerators.qualityReportRecords().corpus();
        var first = corpus.plans().getFirst();
        var unreadable = corpus.spendMissing().getFirst();
        return Stream.<Arguments>of(
                refused("reviews missing for a plan that has them", each -> corpus.toBuilder()
                        .reviewMissing(List.of(new Missing(first, "no_pull_request"))).build()),
                refused("a plan without reviews and without a reason", each -> corpus.toBuilder()
                        .reviewMissing(List.of()).build()),
                refused("usage missing twice for a plan", each -> corpus.toBuilder()
                        .spendMissing(List.of(unreadable, unreadable)).build()),
                refused("a plan without a footprint", each -> each.toBuilder().footprint(List.of()).build()),
                refused("a footprint twice", each -> each.toBuilder().footprint(List.of(
                        each.footprint().getFirst(), each.footprint().getFirst())).build()),
                refused("a step of another plan", each -> each.toBuilder().qualityChain(new ReportQualityChain(
                        List.of(stepOfAnotherPlan()), each.qualityChain().coverage(), each.qualityChain().admitted(),
                        each.qualityChain().found(), each.qualityChain().unattributed(),
                        each.qualityChain().secondReadingYield(), each.qualityChain().escapeDistance(),
                        each.qualityChain().apart())).build()),
                refused("a reviewer of another plan", each -> each.toBuilder()
                        .reviewRetrospective(withReviewerOfAnotherPlan(each)).build()),
                refused("a note on another plan", each -> each.toBuilder().instruments(List.of(
                        each.instruments().getFirst(), each.instruments().getLast().toBuilder().findings(List.of(
                                new QualityReportRecord.Note("other", "admitted_not_fired", "a step"))).build()))
                        .build()),
                refused("no plan", each -> each.toBuilder().plans(List.of()).build()),
                refused("a plan twice", each -> each.toBuilder().mode(Mode.CORPUS)
                        .repairedLandings(ReportCount.unmeasurable())
                        .plans(List.of(each.plans().getFirst(), each.plans().getFirst())).build()),
                refused("a repaired landing of one plan", each -> each.toBuilder()
                        .repairedLandings(ReportCount.unmeasurable()).build()),
                refused("a plan in no population", each -> each.toBuilder()
                        .populations(new Populations(List.of(), List.of())).build()),
                refused("missing reviews without a reason", each -> each.toBuilder().reviewRetrospective(null)
                        .build()),
                refused("missing usage without a reason", each -> each.toBuilder().spend(null).build()),
                refused("another plan without reviews", each -> each.toBuilder().reviewRetrospective(null)
                        .reviewMissing(List.of(new Missing("other", "no_pull_request"))).build()),
                refused("another plan without usage", each -> each.toBuilder().spend(null)
                        .spendMissing(List.of(new Missing("other", "unreadable"))).build()),
                refused("a census that counts too few", each -> each.toBuilder()
                        .instrumentCensus(ReportCount.unmeasurable()).build()),
                refused("no census among the instruments", each -> each.toBuilder()
                        .instruments(each.instruments().subList(1, 2)).instrumentCensus(ReportCount.unmeasured(1))
                        .build()),
                refused("an instrument twice", each -> each.toBuilder().instruments(List.of(
                        each.instruments().getFirst(), each.instruments().getFirst())).build()));
    }

    static Stream<Arguments> negativeNumbers() {
        var negative = -Generators.integers(1, 1_000).next();
        return Stream.of(
                Arguments.of("a deliverable", (Executable) () -> new ReportFootprint.Deliverable(negative,
                        ReportCount.unmeasurable(), List.of())),
                Arguments.of("a round", (Executable) () -> new ReportReviews.Reviewed(negative, "bot", null)),
                Arguments.of("a pull request", (Executable) () -> new ReportReviews.PullRequestRow("plan", negative,
                        ReportReviews.ReviewedTree.NOT_MERGED, List.of(), null, List.of())),
                Arguments.of("a reviewed pull request", (Executable) () -> new ReportReviews.ReviewerRow("plan",
                        "bot", true, ReportReviews.Participation.MEASURED, List.of(1, negative),
                        ReportCount.unmeasurable(), ReportCount.unmeasurable(), List.of())));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("negativeNumbers")
    @DisplayName("a negative number the reader refuses cannot be written either")
    void negativeNumber(String name, Executable row) {
        assertThrows(IllegalArgumentException.class, row, "the number of %s is refused".formatted(name));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"NOT_ADMITTED, posture", "ADMITTED_NOT_FIRED, no_change", "AFTER_WINDOW,"})
    @DisplayName("a step that did not run has no firing")
    void firingsWithoutARun(Presence presence, @Nullable String reason) {
        var row = StepRow.builder().planId(report.plans().getFirst()).stepId("default:self-review")
                .presence(presence).reason(reason).versions(List.of());

        assertEquals(0, row.firings(0).build().firings(), "without a firing the row is fine");
        row.firings(Generators.integers(1, 9).next());
        assertThrows(IllegalArgumentException.class, row::build, "a firing would mean that the step ran");
    }

    private static Arguments refused(String name, UnaryOperator<QualityReportRecord> change) {
        return Arguments.of(name, change);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("contradictions")
    @DisplayName("a report whose parts contradict each other is refused")
    void contradiction(String name, UnaryOperator<QualityReportRecord> change) {
        assertThrows(IllegalArgumentException.class, () -> change.apply(report), "%s is refused".formatted(name));
    }
}
