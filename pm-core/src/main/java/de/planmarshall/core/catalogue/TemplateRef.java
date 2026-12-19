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

/**
 * The kit item reference to a local MCP server template: {@code template_id@version}, the template id by the grammar of
 * the catalogue's key member and the version by the grammar of the record's version member (Domain Extensions § Local
 * MCP Server Templates; Kits Specification § The Machine Registry).
 *
 * @param templateId the template_id side of the reference
 * @param version    the version side of the reference
 * @since 0.1
 */
public record TemplateRef(String templateId, String version) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the template_id or the version is outside its grammar
     */
    public TemplateRef {
        Objects.requireNonNull(templateId, "templateId");
        Objects.requireNonNull(version, "version");
        if (!ServerTemplateCatalogue.TEMPLATE_ID.matcher(templateId).matches()) {
            throw new IllegalArgumentException("template_id is not a valid template id: " + templateId);
        }
        if (!ServerTemplateCatalogue.VERSION.matcher(version).matches()) {
            throw new IllegalArgumentException("version is not a valid version: " + version);
        }
    }

    /**
     * Parses {@code template_id@version}, refusing a text with no at-sign, with more than one, or with an empty side
     * naming which side is wrong.
     *
     * @param text the reference text
     * @return the parsed reference
     * @throws NullPointerException     if {@code text} is {@code null}
     * @throws IllegalArgumentException if the text is not a valid reference
     */
    public static TemplateRef parse(String text) {
        Objects.requireNonNull(text, "text");
        var at = text.indexOf('@');
        if (at < 0) {
            throw new IllegalArgumentException("missing '@' in template reference: " + text);
        }
        if (text.indexOf('@', at + 1) >= 0) {
            throw new IllegalArgumentException("more than one '@' in template reference: " + text);
        }
        var templateId = text.substring(0, at);
        var version = text.substring(at + 1);
        if (templateId.isEmpty()) {
            throw new IllegalArgumentException("empty template_id in template reference: " + text);
        }
        if (version.isEmpty()) {
            throw new IllegalArgumentException("empty version in template reference: " + text);
        }
        return new TemplateRef(templateId, version);
    }

    /** @return the text form {@code template_id@version} */
    public String text() {
        return templateId + "@" + version;
    }

    /** @return the text form {@code template_id@version} */
    @Override
    public String toString() {
        return text();
    }
}
