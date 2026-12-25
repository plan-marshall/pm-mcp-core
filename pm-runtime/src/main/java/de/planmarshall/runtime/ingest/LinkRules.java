/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.ingest;

import de.cuioss.http.security.config.SecurityConfiguration;
import de.cuioss.http.security.core.HttpSecurityValidator;
import de.cuioss.http.security.exceptions.UrlSecurityException;
import de.cuioss.http.security.monitoring.SecurityEventCounter;
import de.cuioss.http.security.pipeline.PipelineFactory;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * What stage 2 of the ingestion validator says about one link destination (PM-SEC-1): whether its origin is on the
 * allowlist, whether it is shaped to carry data out, and whether it passes the {@code cui-http} URL validation
 * pipelines. A destination without an authority is relative and stays in the document's own place; one that names a host
 * without a scheme ({@code //host/path}) is held against the allowlist like an {@code https} one.
 *
 * @since 0.1
 */
final class LinkRules {

    /** The flag of a destination with another scheme than {@code https}, {@code data:} included. */
    static final String FLAG_SCHEME = "scheme";

    /** The flag of a destination that carries credentials in its authority. */
    static final String FLAG_CREDENTIALS = "credentials";

    /** The flag of a destination whose host is an IP address. */
    static final String FLAG_IP_ADDRESS = "ip_address";

    /**
     * The flag of a destination whose path or query holds a placeholder for the data to be sent. A fragment is not
     * looked at: no browser sends it.
     */
    static final String FLAG_PLACEHOLDER = "placeholder";

    private static final String REJECTED = "link_rejected";
    private static final String HTTPS = "https";
    private static final int HTTPS_PORT = 443;

    /** The scheme, the authority, and the path with the query of a URI reference without its fragment (RFC 3986). */
    private static final Pattern PARTS =
            Pattern.compile("^(?:([A-Za-z][A-Za-z0-9+.-]*):)?(?://([^/?#]*))?(.*)$", Pattern.DOTALL);

    /** The two forms the specification gives: {@code [DATA]} and {@code {{secret}}}. */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\[[A-Z][A-Z0-9_]*]|\\{\\{[^{}]*}}");

    /** A printable ASCII character written as a percent escape; a placeholder has no others that matter. */
    private static final Pattern ENCODED_ASCII = Pattern.compile("%([2-7][0-9A-Fa-f])");

    /** The last label of a host that browsers read as an IPv4 address: decimal, octal or hexadecimal. */
    private static final Pattern NUMERIC_LABEL = Pattern.compile("\\d+|0[xX][0-9A-Fa-f]*");

    private final HttpSecurityValidator pathPipeline;
    private final HttpSecurityValidator parameterPipeline;

    LinkRules() {
        var configuration = SecurityConfiguration.defaults();
        var counter = new SecurityEventCounter();
        pathPipeline = PipelineFactory.createUrlPathPipeline(configuration, counter);
        parameterPipeline = PipelineFactory.createUrlParameterPipeline(configuration, counter);
    }

    /**
     * What the rules say about one destination.
     *
     * @param refusals the finding kinds that speak against it, the weightiest first; empty for a sound destination
     * @param flags    the shapes of a data-carrying URL it has
     */
    record Judgement(List<String> refusals, List<String> flags) {

        Judgement {
            refusals = List.copyOf(refusals);
            flags = List.copyOf(flags);
        }

        /** @return whether the destination may stay a link */
        boolean sound() {
            return refusals.isEmpty();
        }
    }

    /**
     * @param destination    the destination as the Markdown parser read it
     * @param allowedOrigins the origins a link may name, as {@link #origin(String)} writes them
     * @return the judgement
     */
    Judgement judge(String destination, Set<String> allowedOrigins) {
        var refusals = new ArrayList<String>();
        var flags = new ArrayList<String>();
        var parts = PARTS.matcher(withoutFragment(destination));
        if (!parts.matches()) {
            return new Judgement(List.of("link_malformed"), flags);
        }
        var scheme = parts.group(1);
        var authority = parts.group(2);
        if (scheme != null && !HTTPS.equalsIgnoreCase(scheme)) {
            flag(FLAG_SCHEME, "link_scheme", flags, refusals);
        }
        if (authority != null && authority.indexOf('@') >= 0) {
            flag(FLAG_CREDENTIALS, REJECTED, flags, refusals);
        }
        if (PLACEHOLDER.matcher(decoded(parts.group(3))).find()) {
            flag(FLAG_PLACEHOLDER, "link_placeholder", flags, refusals);
        }
        if (authority != null && isIpAddress(host(authority))) {
            flag(FLAG_IP_ADDRESS, "link_ip_address", flags, refusals);
        }
        var uri = parse(destination);
        if (uri.isEmpty()) {
            refusals.add("link_malformed");
        } else {
            checkOrigin(uri.get(), scheme != null || authority != null, allowedOrigins).ifPresent(refusals::add);
            if (!passesPipelines(uri.get())) {
                refusals.add(REJECTED);
            }
        }
        return new Judgement(refusals, flags);
    }

    /**
     * Writes an origin the way {@link #judge} compares it: the {@code https} scheme, the host in lower case and the port
     * where it is not the scheme's own.
     *
     * @param origin an origin, such as {@code https://github.com}
     * @return the origin; empty when the text is no {@code https} origin
     */
    static Optional<String> origin(String origin) {
        return parse(origin).filter(uri -> HTTPS.equalsIgnoreCase(uri.getScheme()) && uri.getRawUserInfo() == null
                && (uri.getRawPath() == null || uri.getRawPath().isEmpty() || "/".equals(uri.getRawPath()))
                && uri.getRawQuery() == null && uri.getRawFragment() == null).flatMap(LinkRules::originOf);
    }

    private static Optional<String> originOf(URI uri) {
        var host = uri.getHost();
        if (host == null) {
            return Optional.empty();
        }
        var port = uri.getPort();
        return Optional.of(HTTPS + "://" + host.toLowerCase(Locale.ROOT)
                + (port < 0 || port == HTTPS_PORT ? "" : ":" + port));
    }

    private static Optional<String> checkOrigin(URI uri, boolean absolute, Set<String> allowedOrigins) {
        if (!absolute) {
            return Optional.empty();
        }
        var origin = originOf(uri);
        if (origin.isEmpty()) {
            return Optional.of(REJECTED);
        }
        return allowedOrigins.contains(origin.get()) ? Optional.empty() : Optional.of("link_outside_allowlist");
    }

    private static void flag(String flag, String refusal, List<String> flags, List<String> refusals) {
        flags.add(flag);
        refusals.add(refusal);
    }

    private static Optional<URI> parse(String text) {
        try {
            return Optional.of(new URI(text));
        } catch (URISyntaxException _) {
            return Optional.empty();
        }
    }

    private static String withoutFragment(String destination) {
        var fragment = destination.indexOf('#');
        return fragment < 0 ? destination : destination.substring(0, fragment);
    }

    private static String decoded(String text) {
        return ENCODED_ASCII.matcher(text).replaceAll(escape ->
                Matcher.quoteReplacement(Character.toString(Integer.parseInt(escape.group(1), 16))));
    }

    private static String host(String authority) {
        var host = authority.substring(authority.lastIndexOf('@') + 1);
        if (host.startsWith("[")) {
            return host;
        }
        var port = host.indexOf(':');
        return port < 0 ? host : host.substring(0, port);
    }

    private static boolean isIpAddress(String host) {
        if (host.startsWith("[")) {
            return true;
        }
        var name = host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
        return NUMERIC_LABEL.matcher(name.substring(name.lastIndexOf('.') + 1)).matches();
    }

    private boolean passesPipelines(URI uri) {
        try {
            validate(pathPipeline, uri.getRawPath());
            var query = uri.getRawQuery();
            if (query != null) {
                for (var parameter : query.split("&")) {
                    validate(parameterPipeline, parameter.substring(parameter.indexOf('=') + 1));
                }
            }
            return true;
        } catch (UrlSecurityException _) {
            return false;
        }
    }

    private static void validate(HttpSecurityValidator pipeline, @Nullable String value) {
        if (value != null && !value.isEmpty()) {
            pipeline.validate(value);
        }
    }
}
