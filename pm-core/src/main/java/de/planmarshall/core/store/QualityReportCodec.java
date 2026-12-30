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

import com.fasterxml.jackson.core.JsonEncoding;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.SuppressReason;
import de.planmarshall.core.store.QualityReportRecord.Instrument;
import de.planmarshall.core.store.QualityReportRecord.Missing;
import de.planmarshall.core.store.QualityReportRecord.Mode;
import de.planmarshall.core.store.QualityReportRecord.Note;
import de.planmarshall.core.store.QualityReportRecord.Populations;
import de.planmarshall.core.store.QualityReportRecord.Status;
import de.planmarshall.core.store.ReportCount.State;
import de.planmarshall.core.store.ReportCount.Stratum;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.core.store.ReportQualityChain.Presence;
import de.planmarshall.core.store.ReportQualityChain.Stage;
import de.planmarshall.core.store.ReportQualityChain.StepRow;
import de.planmarshall.core.store.ReportQualityChain.YieldFigures;

/**
 * Reads and writes {@code quality-report.json} (PM-WF-30, PM-IMPL-2): a {@link QualityReportRecord} in the one shape
 * {@code quality-report.schema.json} declares. Every member is written, an absent value as {@code null}, and the reader
 * accepts a document only with every member and no other. {@code gates_merge} is written {@code false} for every
 * instrument, and a document that says otherwise is refused.
 *
 * @since 0.1
 */
@UtilityClass
public class QualityReportCodec {

    static final String PLAN_ID = "plan_id";
    static final String REASON = "reason";
    static final String COVERAGE = "coverage";
    static final String FINDINGS = "findings";

    private static final String POPULATION = "population";
    private static final String STATE = "state";
    private static final String STATUS = "status";
    private static final String VERSION = "version";
    private static final String VERSIONS = "versions";
    private static final String YIELD = "yield";

    /**
     * @param report a report
     * @return the report as one JSON document, UTF-8 encoded
     */
    public static byte[] write(QualityReportRecord report) {
        Objects.requireNonNull(report, "report");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            JsonFields.write(generator, document(report));
        } catch (IOException e) {
            throw new UncheckedIOException("A quality report cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document the document, UTF-8 encoded
     * @return the report
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of a report
     */
    public static QualityReportRecord read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, QualityReportRecord.FORMAT_VERSION,
                parser -> JsonFields.read(parser, "quality report", QualityReportCodec::report));
    }

    /**
     * @param pairs the names and values of an object, in turn
     * @return the object, in the order given
     */
    static Map<String, @Nullable Object> members(@Nullable Object... pairs) {
        var members = new LinkedHashMap<String, @Nullable Object>();
        for (var index = 0; index < pairs.length; index += 2) {
            members.put(String.valueOf(pairs[index]), pairs[index + 1]);
        }
        return members;
    }

    static <T> List<Object> list(Collection<T> values, Function<T, Object> writer) {
        return values.stream().map(writer).toList();
    }

    static <E> E wire(JsonFields fields, String field, Function<String, Optional<E>> values) {
        var name = fields.text(field);
        return values.apply(name).orElseThrow(() -> StrictJson.unreadable("'%s' has the undeclared value '%s'"
                .formatted(field, name)));
    }

    private static Map<String, @Nullable Object> document(QualityReportRecord report) {
        var reviews = report.reviewRetrospective();
        var spend = report.spend();
        var repaired = report.repairedLandings();
        return members(StrictJson.FIELD_FORMAT_VERSION, QualityReportRecord.FORMAT_VERSION,
                "mode", report.mode().wireName(),
                "plans", report.plans(),
                "computed_at", report.computedAt(),
                "engine_version", report.engineVersion(),
                "populations", members("with_plan_instance", report.populations().withPlanInstance(),
                "indeterminate", report.populations().indeterminate()),
                "repaired_landings", repaired == null ? null : count(repaired),
                "quality_chain", chain(report.qualityChain()),
                "review_retrospective", reviews == null ? null : ReportReviewsCodec.write(reviews),
                "review_missing", list(report.reviewMissing(), QualityReportCodec::missing),
                "footprint", list(report.footprint(), ReportFootprintCodec::write),
                "spend", spend == null ? null : ReportSpendCodec.write(spend),
                "spend_missing", list(report.spendMissing(), QualityReportCodec::missing),
                "instruments", list(report.instruments(), QualityReportCodec::instrument),
                "instrument_census", count(report.instrumentCensus()));
    }

    private static QualityReportRecord report(JsonFields fields) {
        fields.number(StrictJson.FIELD_FORMAT_VERSION);
        return QualityReportRecord.builder()
                .mode(wire(fields, "mode", name -> WireNamed.of(Mode.values(), name)))
                .plans(fields.texts("plans"))
                .computedAt(fields.instant("computed_at"))
                .engineVersion(fields.text("engine_version"))
                .populations(fields.object("populations", each -> new Populations(each.texts("with_plan_instance"),
                        each.texts("indeterminate"))))
                .repairedLandings(fields.objectOrNull("repaired_landings", QualityReportCodec::count).orElse(null))
                .qualityChain(fields.object("quality_chain", QualityReportCodec::chain))
                .reviewRetrospective(fields.objectOrNull("review_retrospective", ReportReviewsCodec::read).orElse(null))
                .reviewMissing(fields.objects("review_missing", QualityReportCodec::missing))
                .footprint(fields.objects("footprint", ReportFootprintCodec::read))
                .spend(fields.objectOrNull("spend", ReportSpendCodec::read).orElse(null))
                .spendMissing(fields.objects("spend_missing", QualityReportCodec::missing))
                .instruments(fields.objects("instruments", QualityReportCodec::instrument))
                .instrumentCensus(count(fields, "instrument_census"))
                .build();
    }

    private static Map<String, @Nullable Object> missing(Missing missing) {
        return members(PLAN_ID, missing.planId(), REASON, missing.reason());
    }

    private static Missing missing(JsonFields fields) {
        return new Missing(fields.text(PLAN_ID), fields.text(REASON));
    }

    static Map<String, @Nullable Object> count(ReportCount count) {
        var zeroReason = count.zeroReason();
        return members("value", count.value(),
                POPULATION, count.population(),
                STATE, count.state().wireName(),
                "withheld_reason", count.withheldReason(),
                "zero_reason", zeroReason == null ? null : zeroReason.wireName(),
                "stores_reached", count.storesReached(),
                "stores_expected", count.storesExpected(),
                "strata", list(count.strata(), stratum -> members(VERSION, stratum.version(),
                "count", count(stratum.count()))));
    }

    static ReportCount count(JsonFields fields, String field) {
        return fields.object(field, QualityReportCodec::count);
    }

    static ReportCount count(JsonFields fields) {
        return ReportCount.builder()
                .value(fields.numberOrNull("value").orElse(null))
                .population(fields.longNumber(POPULATION))
                .state(wire(fields, STATE, State::fromWireName))
                .withheldReason(fields.textOrNull("withheld_reason").orElse(null))
                .zeroReason(fields.textOrNull("zero_reason").map(name -> ZeroReason.fromWireName(name).orElseThrow(
                        () -> StrictJson.unreadable("'zero_reason' has the undeclared value '%s'".formatted(name))))
                        .orElse(null))
                .storesReached(fields.intOrNull("stores_reached").orElse(null))
                .storesExpected(fields.intOrNull("stores_expected").orElse(null))
                .strata(fields.objects("strata", each -> new Stratum(each.text(VERSION), count(each, "count"))))
                .build();
    }

    private static Map<String, @Nullable Object> chain(ReportQualityChain chain) {
        return members("steps", list(chain.steps(), QualityReportCodec::step),
                COVERAGE, count(chain.coverage()),
                "admitted", count(chain.admitted()),
                YIELD, yieldFigures(chain.found()),
                "unattributed", count(chain.unattributed()),
                "second_reading_yield", count(chain.secondReadingYield()),
                "escape_distance", figures(chain.escapeDistance(), Stage::wireName),
                "apart", figures(chain.apart(), FindingSourceKind::wireName));
    }

    private static ReportQualityChain chain(JsonFields fields) {
        return ReportQualityChain.builder()
                .steps(fields.objects("steps", QualityReportCodec::step))
                .coverage(count(fields, COVERAGE))
                .admitted(count(fields, "admitted"))
                .found(fields.object(YIELD, QualityReportCodec::yieldFigures))
                .unattributed(count(fields, "unattributed"))
                .secondReadingYield(count(fields, "second_reading_yield"))
                .escapeDistance(figures(fields, "escape_distance", Stage.class, List.of(Stage.values()),
                        Stage::wireName))
                .apart(figures(fields, "apart", FindingSourceKind.class, ReportQualityChain.SOURCES_APART,
                        FindingSourceKind::wireName))
                .build();
    }

    private static Map<String, @Nullable Object> step(StepRow step) {
        var found = step.found();
        return members(PLAN_ID, step.planId(),
                "step_id", step.stepId(),
                "presence", step.presence().wireName(),
                REASON, step.reason(),
                "firings", step.firings(),
                "assurance_verdict", step.assuranceVerdict(),
                "structural_limit", step.structuralLimit(),
                VERSIONS, step.versions(),
                YIELD, found == null ? null : yieldFigures(found));
    }

    private static StepRow step(JsonFields fields) {
        return StepRow.builder()
                .planId(fields.text(PLAN_ID))
                .stepId(fields.text("step_id"))
                .presence(wire(fields, "presence", name -> WireNamed.of(Presence.values(), name)))
                .reason(fields.textOrNull(REASON).orElse(null))
                .firings(fields.number("firings"))
                .assuranceVerdict(fields.textOrNull("assurance_verdict").orElse(null))
                .structuralLimit(fields.textOrNull("structural_limit").orElse(null))
                .versions(fields.texts(VERSIONS))
                .found(fields.objectOrNull(YIELD, QualityReportCodec::yieldFigures).orElse(null))
                .build();
    }

    private static Map<String, @Nullable Object> yieldFigures(YieldFigures found) {
        return members("by_resolution", figures(found.byResolution(), Resolution::wireName),
                "by_source", figures(found.bySource(), FindingSourceKind::wireName),
                "by_severity", figures(found.bySeverity(), Severity::wireName),
                "by_suppress_reason", figures(found.bySuppressReason(), SuppressReason::wireName),
                "scored", count(found.scored()),
                "recorded_decisions", count(found.recordedDecisions()),
                "committed", count(found.committed()),
                "released", count(found.released()));
    }

    private static YieldFigures yieldFigures(JsonFields fields) {
        return YieldFigures.builder()
                .byResolution(figures(fields, "by_resolution", Resolution.class, List.of(Resolution.values()),
                        Resolution::wireName))
                .bySource(figures(fields, "by_source", FindingSourceKind.class, List.of(FindingSourceKind.values()),
                        FindingSourceKind::wireName))
                .bySeverity(figures(fields, "by_severity", Severity.class, List.of(Severity.values()),
                        Severity::wireName))
                .bySuppressReason(figures(fields, "by_suppress_reason", SuppressReason.class,
                        List.of(SuppressReason.values()), SuppressReason::wireName))
                .scored(count(fields, "scored"))
                .recordedDecisions(count(fields, "recorded_decisions"))
                .committed(count(fields, "committed"))
                .released(count(fields, "released"))
                .build();
    }

    private static <E> Map<String, @Nullable Object> figures(Map<E, ReportCount> figures, Function<E, String> name) {
        var members = new LinkedHashMap<String, @Nullable Object>();
        figures.forEach((key, count) -> members.put(name.apply(key), count(count)));
        return members;
    }

    private static <E extends Enum<E>> Map<E, ReportCount> figures(JsonFields fields, String field, Class<E> type,
            Collection<E> keys, Function<E, String> name) {
        return fields.object(field, each -> {
            var figures = new EnumMap<E, ReportCount>(type);
            keys.forEach(key -> figures.put(key, count(each, name.apply(key))));
            return figures;
        });
    }

    private static Map<String, @Nullable Object> instrument(Instrument instrument) {
        return members("instrument", instrument.instrument(),
                VERSIONS, instrument.versions(),
                "gates_merge", false,
                "proves", instrument.proves(),
                "falsifiable_preconditions", instrument.falsifiablePreconditions(),
                "self_included", instrument.selfIncluded(),
                "self_included_reason", instrument.selfIncludedReason(),
                STATUS, instrument.status().wireName(),
                REASON, instrument.reason(),
                FINDINGS, list(instrument.findings(), note -> members(PLAN_ID, note.planId(), "code", note.code(),
                "detail", note.detail())));
    }

    private static Instrument instrument(JsonFields fields) {
        if (fields.bool("gates_merge")) {
            throw StrictJson.unreadable("an instrument of the report gates no merge");
        }
        return Instrument.builder()
                .instrument(fields.text("instrument"))
                .versions(fields.texts(VERSIONS))
                .proves(fields.text("proves"))
                .falsifiablePreconditions(fields.texts("falsifiable_preconditions"))
                .selfIncluded(fields.bool("self_included"))
                .selfIncludedReason(fields.textOrNull("self_included_reason").orElse(null))
                .status(wire(fields, STATUS, name -> WireNamed.of(Status.values(), name)))
                .reason(fields.textOrNull(REASON).orElse(null))
                .findings(fields.objects(FINDINGS, each -> new Note(each.text(PLAN_ID), each.text("code"),
                        each.text("detail"))))
                .build();
    }
}
