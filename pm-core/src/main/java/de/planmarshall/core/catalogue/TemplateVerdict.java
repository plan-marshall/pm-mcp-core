/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import java.util.Objects;
import lombok.Builder;

/**
 * The verdict of one kit item reference against the effective local MCP server template catalogue (Domain Extensions §
 * Local MCP Server Templates): the consumer-visible field set is the template id, the version, the pin and the verdict.
 * The pin of an effective record is the canonical digest of that record, which a kit item records when its intake reads
 * the template.
 * <p>
 * The verdict is {@code current} when the effective record carries the referenced version and the item's recorded pin,
 * {@code update_available} when it carries another version or another pin (the verdict then carries the effective
 * record's version and pin for the caller's refusal text), and {@code template_unknown} when the effective catalogue
 * holds no record for the template id. When the effective catalogue holds no record for the id and the loader refused
 * an entry that could be the template's own, one that names its id or names no id, the absence cannot be trusted: the
 * result is the separate {@code catalogue_unreadable} verdict and is never reported as {@code template_unknown}. The
 * refusal of an entry that names another id says nothing about this template, and neither does a retired id, which the
 * catalogue ignores on purpose. A present effective record is judged against its own version and pin.
 *
 * @param templateId the template_id the caller read
 * @param version    the effective record's version when the record exists, otherwise the reference's version
 * @param pin        the effective record's pin when the record exists, otherwise the recorded pin
 * @param verdict    the verdict
 * @since 0.1
 */
@Builder
@SuppressWarnings("java:S6213") // the specification calls every catalogue entry a record
public record TemplateVerdict(String templateId, String version, String pin, Verdict verdict) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public TemplateVerdict {
        Objects.requireNonNull(templateId, "templateId");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(pin, "pin");
        Objects.requireNonNull(verdict, "verdict");
    }

    /** The closed set of template verdicts and their wire names. */
    public enum Verdict {

        /** The effective record carries the referenced version and the item's recorded pin. */
        CURRENT("current"),

        /** The effective record carries another version or another pin. */
        UPDATE_AVAILABLE("update_available"),

        /** The effective catalogue holds no record for the template id. */
        TEMPLATE_UNKNOWN("template_unknown"),

        /**
         * The catalogue loader refused an entry that could be the template's own, so its absence cannot be claimed.
         */
        CATALOGUE_UNREADABLE("catalogue_unreadable");

        private final String wireName;

        Verdict(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the verdict in the specification and in a refusal */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Evaluates a kit item reference and its recorded pin against the effective catalogue.
     *
     * @param reference    the template reference
     * @param recordedPin  the pin the kit item was recorded with
     * @param catalogue    the effective server-template catalogue
     * @return the verdict
     * @throws NullPointerException if a parameter is {@code null}
     */
    public static TemplateVerdict evaluate(TemplateRef reference, String recordedPin, Catalogue catalogue) {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(recordedPin, "recordedPin");
        Objects.requireNonNull(catalogue, "catalogue");
        var record = catalogue.record(reference.templateId());
        if (record.isEmpty()) {
            var verdict = catalogue.refused().stream().anyMatch(finding -> couldBe(reference.templateId(), finding))
                    ? Verdict.CATALOGUE_UNREADABLE : Verdict.TEMPLATE_UNKNOWN;
            return new TemplateVerdict(reference.templateId(), reference.version(), recordedPin, verdict);
        }
        var effective = record.get();
        var version = effective.members().get("version");
        if (version == null || version.text().isEmpty()) {
            return new TemplateVerdict(reference.templateId(), reference.version(), recordedPin,
                    Verdict.CATALOGUE_UNREADABLE);
        }
        var effectiveVersion = version.text().get();
        var effectivePin = ServerTemplateCatalogue.pin(effective);
        var current = effectiveVersion.equals(reference.version()) && effectivePin.equals(recordedPin);
        return new TemplateVerdict(reference.templateId(), effectiveVersion, effectivePin,
                current ? Verdict.CURRENT : Verdict.UPDATE_AVAILABLE);
    }

    /** A refused entry could be the template's own when it names its id or no id; a retired id is ignored, not lost. */
    private static boolean couldBe(String templateId, CatalogueFinding finding) {
        return finding.code() != CatalogueFinding.Code.RETIRED_CATALOGUE_RECORD
                && (finding.key() == null || templateId.equals(finding.key()));
    }
}
