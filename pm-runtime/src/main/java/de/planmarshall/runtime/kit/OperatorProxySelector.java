/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * The operator's {@code proxy} setting of {@code machine-config.json} as the route of the runtime's outbound HTTPS
 * calls (Credentials &amp; Enrolment § Outbound HTTPS Hardening: the calls honour the operator's {@code proxy} setting
 * and no other proxy source). {@code cui-http} has no proxy option and its client sets none, so a client takes the
 * JVM's default {@link ProxySelector} at the moment it is built and keeps it. The composition therefore installs this
 * selector at the daemon's start, before any handler of {@code cui-http} is built, with the setting or without one;
 * that installation is the part of {@code plan-marshall-mcp}, and no class of this module makes it.
 * <p>
 * The selector answers from the setting alone: a request to an {@code https} address goes through
 * {@code https_proxy}, unless its host is one of {@code no_proxy}; every other address, and every address when the
 * setting names no proxy, is reached directly. It reads no system property and no environment variable, which is why
 * it is installed also when the operator configured nothing: the JVM's own default selector would read them.
 * <p>
 * It opens no connection and is no destination class of the outbound-call guard.
 *
 * @since 0.1
 */
public final class OperatorProxySelector extends ProxySelector {

    private static final String HTTP = "http";
    private static final String HTTPS = "https";
    private static final int HTTP_PORT = 80;
    private static final List<Proxy> DIRECT = List.of(Proxy.NO_PROXY);

    private final List<Proxy> route;
    private final Set<String> directHosts;

    private OperatorProxySelector(List<Proxy> route, Set<String> directHosts) {
        this.route = route;
        this.directHosts = directHosts;
    }

    /**
     * Makes the selector of the operator's setting.
     *
     * @param httpsProxy the value of {@code proxy.https_proxy}, {@code http://host[:port]}, or {@code null} when the
     *                   operator set none
     * @param noProxy    the hosts of {@code proxy.no_proxy}, reached directly; a host is matched as a whole name,
     *                   whatever its case and without the white space around it, and in no other spelling: a name
     *                   with a trailing dot and the same name without one do not match each other, and neither do
     *                   two forms of one IP address
     * @return the selector to install as the JVM's default
     * @throws NullPointerException     if {@code noProxy} or one of its hosts is {@code null}
     * @throws IllegalArgumentException if the proxy address has another scheme than {@code http}, no host, user
     *                                  information, a path other than {@code /}, a query or a fragment; the
     *                                  message names its scheme and host only
     */
    public static OperatorProxySelector of(@Nullable URI httpsProxy, Collection<String> noProxy) {
        var directHosts = Objects.requireNonNull(noProxy, "noProxy").stream()
                .map(OperatorProxySelector::hostKey)
                .collect(Collectors.toUnmodifiableSet());
        if (httpsProxy == null) {
            return new OperatorProxySelector(DIRECT, directHosts);
        }
        var path = httpsProxy.getRawPath();
        if (!HTTP.equalsIgnoreCase(httpsProxy.getScheme()) || httpsProxy.getHost() == null
                || httpsProxy.getRawUserInfo() != null
                || (path != null && !path.isEmpty() && !"/".equals(path))
                || httpsProxy.getRawQuery() != null || httpsProxy.getRawFragment() != null) {
            throw new IllegalArgumentException("Not an HTTP proxy address: scheme " + httpsProxy.getScheme()
                    + ", host " + httpsProxy.getHost());
        }
        var port = httpsProxy.getPort() < 0 ? HTTP_PORT : httpsProxy.getPort();
        var address = InetSocketAddress.createUnresolved(httpsProxy.getHost(), port);
        return new OperatorProxySelector(List.of(new Proxy(Proxy.Type.HTTP, address)), directHosts);
    }

    /**
     * @param uri the address a connection is about to be opened to
     * @return the operator's proxy for an {@code https} address whose host is not one of {@code no_proxy}, otherwise
     *         the direct route
     */
    @Override
    public List<Proxy> select(URI uri) {
        var host = uri.getHost();
        if (host == null || !HTTPS.equalsIgnoreCase(uri.getScheme()) || directHosts.contains(hostKey(host))) {
            return DIRECT;
        }
        return route;
    }

    /**
     * Records nothing: the caller that could not connect reports the failure as its own refusal, and the selector has
     * one route to offer, so there is no other proxy to fall back to.
     */
    @Override
    public void connectFailed(URI uri, SocketAddress address, IOException failure) {
        // One route and no state: nothing to record.
    }

    /** @return the host in lower case, an IPv6 literal without its brackets */
    private static String hostKey(String host) {
        var name = host.strip().toLowerCase(Locale.ROOT);
        return name.startsWith("[") && name.endsWith("]") ? name.substring(1, name.length() - 1) : name;
    }
}
