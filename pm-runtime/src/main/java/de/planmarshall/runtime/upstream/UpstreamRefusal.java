/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import java.io.Serial;
import java.util.Objects;

import de.planmarshall.core.catalogue.TemplateRef;

/**
 * The typed refusal of a local upstream MCP server launch (Job Runtime § Local Upstream MCP Servers): the effective
 * catalogue does not hold the template ({@code template_unknown}), the effective record carries another version or pin
 * ({@code update_available}), the catalogue could not be read ({@code catalogue_unreadable}), or the record names
 * {@code egress_hosts} while its {@code env} allowlist does not name {@code HTTPS_PROXY}
 * ({@code proxy_not_allowlisted}). Every refusal names the template reference and happens before any process is
 * started.
 *
 * @since 0.1
 */
public final class UpstreamRefusal extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Why the launch was refused. The set is closed; the code is the reason as it is recorded.
     *
     * @since 0.1
     */
    public enum Reason {

        /** The effective catalogue holds no record for the template id. */
        TEMPLATE_UNKNOWN("template_unknown"),

        /** The effective record carries another version or another pin than the item. */
        UPDATE_AVAILABLE("update_available"),

        /** The catalogue loader refused an entry that could be the template's own, so its absence cannot be claimed. */
        CATALOGUE_UNREADABLE("catalogue_unreadable"),

        /**
         * The record names {@code egress_hosts} and its {@code env} allowlist does not name {@code HTTPS_PROXY}, so
         * the server could not be told of the egress proxy that admits those hosts. {@code HTTP_PROXY} alone does
         * not satisfy it: the proxy serves {@code CONNECT} alone.
         */
        PROXY_NOT_ALLOWLISTED("proxy_not_allowlisted"),

        /** The program on disk is not what the template's pin names, or cannot be verified. */
        PROGRAM_UNVERIFIED("program_unverified");

        private final String code;

        Reason(String code) {
            this.code = code;
        }

        /** @return the wire code of the reason */
        public String code() {
            return code;
        }
    }

    private final Reason reason;
    private final String templateId;
    private final String version;

    /**
     * @param reason   why the launch is refused
     * @param template the refused template reference
     * @param detail   the diagnostic detail naming the template and the effective record where one exists
     * @throws NullPointerException     if reason, template or detail is {@code null}
     * @throws IllegalArgumentException if the detail is empty
     */
    public UpstreamRefusal(Reason reason, TemplateRef template, String detail) {
        super(message(reason, template, detail));
        this.reason = reason;
        this.templateId = template.templateId();
        this.version = template.version();
    }

    private static String message(Reason reason, TemplateRef template, String detail) {
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(template, "template");
        var text = Objects.requireNonNull(detail, "detail");
        if (text.isEmpty()) {
            throw new IllegalArgumentException("A refusal detail is not empty");
        }
        return "%s: upstream server template '%s' refused: %s".formatted(reason.code(), template.text(), text);
    }

    /**
     * @param template a template the effective catalogue does not hold
     * @return the refusal
     */
    public static UpstreamRefusal templateUnknown(TemplateRef template) {
        return new UpstreamRefusal(Reason.TEMPLATE_UNKNOWN, template,
                "the effective catalogue holds no record for " + template.templateId());
    }

    /**
     * @param template         the item's reference
     * @param effectiveVersion the effective record's version
     * @param effectivePin     the effective record's pin
     * @return the refusal naming the effective record
     */
    public static UpstreamRefusal updateAvailable(TemplateRef template, String effectiveVersion, String effectivePin) {
        Objects.requireNonNull(effectiveVersion, "effectiveVersion");
        Objects.requireNonNull(effectivePin, "effectivePin");
        return new UpstreamRefusal(Reason.UPDATE_AVAILABLE, template,
                "the effective record carries version '%s' and pin '%s'".formatted(effectiveVersion, effectivePin));
    }

    /**
     * @param template the item's reference
     * @return the refusal of a catalogue the loader refused
     */
    public static UpstreamRefusal catalogueUnreadable(TemplateRef template) {
        return new UpstreamRefusal(Reason.CATALOGUE_UNREADABLE, template,
                "the effective catalogue could not be read; the absence of the template is not trusted");
    }

    /**
     * @param template the item's reference
     * @return the refusal of a record with {@code egress_hosts} whose {@code env} allowlist does not name
     *         {@code HTTPS_PROXY}
     */
    public static UpstreamRefusal proxyNotAllowlisted(TemplateRef template) {
        return new UpstreamRefusal(Reason.PROXY_NOT_ALLOWLISTED, template,
                "the record names egress_hosts and its env allowlist does not name HTTPS_PROXY");
    }

    /**
     * @param template the item's reference
     * @param detail   why the program could not be verified
     * @return the refusal of a program that is not what the template's pin names
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the detail is empty
     */
    public static UpstreamRefusal programUnverified(TemplateRef template, String detail) {
        return new UpstreamRefusal(Reason.PROGRAM_UNVERIFIED, template, detail);
    }

    /** @return why the launch was refused */
    public Reason reason() {
        return reason;
    }

    /** @return the wire code of {@link #reason()} */
    public String code() {
        return reason.code();
    }

    /** @return the refused template reference */
    public TemplateRef template() {
        return new TemplateRef(templateId, version);
    }
}
