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

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.JobRecord.Egress;
import de.planmarshall.core.store.ProjectEnrolment;

/**
 * The egress lifecycle of a {@code build} or {@code project_script} job (Job Runtime § Build Egress &amp; Build Read
 * Set): it reuses {@link WorkerEgressProxy} as the job's {@code CONNECT} proxy, points the build tool at it in the
 * argument vector and the job environment, and closes it with the job. It opens no connection of its own, so the
 * outbound-call guard of the runtime stays on {@link WorkerEgressProxy}.
 * <p>
 * A project with {@code build_network: open} starts no proxy; the build tool is pointed at the machine's outbound proxy
 * where one is set and at none otherwise. A refused destination is handed to the audit sink by the proxy and is named
 * by {@link #failureEnvelope()} together with the enrolment field {@code egress_hosts} that admits it. In record mode
 * the proxy admits reachable destinations, reports each of at most {@value #MAX_DESTINATIONS} distinct admitted
 * {@code host:port} values through the caller's consumer, and refuses and audits a further distinct destination.
 *
 * @since 0.1
 */
public final class BuildEgress implements AutoCloseable {

    /** The enrolment field that admits a build host. */
    public static final String ENROLMENT_FIELD = "egress_hosts";

    private static final String ENROLMENT_FIELD_HINT =
            "admit the host in the enrolment field " + ENROLMENT_FIELD;

    /** The most refused or recorded destinations a build egress keeps. */
    public static final int MAX_DESTINATIONS = 64;

    private final @Nullable WorkerEgressProxy proxy;
    private final Egress egress;
    private final @Nullable String proxyUrl;
    private final List<String> configuredHosts;
    private final BoundedDestinations refusedHosts;

    /** Explicit resolver and connector seams for tests that observe destinations without opening a connection. */
    record Seams(WorkerEgressProxy.Resolver resolver, WorkerEgressProxy.TunnelConnector connector) {

        Seams {
            Objects.requireNonNull(resolver, "resolver");
            Objects.requireNonNull(connector, "connector");
        }
    }

    private final boolean recordMode;
    private final BoundedDestinations recordedAdmitted;

    private BuildEgress(@Nullable WorkerEgressProxy proxy, Egress egress, @Nullable String proxyUrl,
            List<String> configuredHosts, BoundedDestinations refusedHosts, boolean recordMode,
            BoundedDestinations recordedAdmitted) {
        this.proxy = proxy;
        this.egress = egress;
        this.proxyUrl = proxyUrl;
        this.configuredHosts = List.copyOf(configuredHosts);
        this.refusedHosts = refusedHosts;
        this.recordMode = recordMode;
        this.recordedAdmitted = recordedAdmitted;
    }

    /**
     * Starts the egress of a build job with the machine's outbound proxy unset.
     *
     * @param jobId      the job
     * @param enrolment  the verified enrolment
     * @param audit      the audit sink of the refusal records
     * @param recordMode whether the proxy runs in record mode
     * @param admitted   receives each admitted {@code host:port} in record mode
     * @return the started egress
     * @throws IOException if the loopback port cannot be bound
     */
    public static BuildEgress start(String jobId, ProjectEnrolment enrolment, AuditSink audit, boolean recordMode,
            Consumer<String> admitted) throws IOException {
        return start(jobId, enrolment, audit, recordMode, admitted, null);
    }

    /**
     * Starts the egress of a build job.
     *
     * @param jobId                the job
     * @param enrolment            the verified enrolment
     * @param audit                the audit sink of the refusal records
     * @param recordMode           whether the proxy runs in record mode
     * @param admitted             receives each admitted {@code host:port} in record mode
     * @param machineOutboundProxy the machine's outbound proxy URL, used only with {@code build_network: open}; may be
     *                             {@code null}
     * @return the started egress
     * @throws IOException if the loopback port cannot be bound
     */
    public static BuildEgress start(String jobId, ProjectEnrolment enrolment, AuditSink audit, boolean recordMode,
            Consumer<String> admitted, @Nullable String machineOutboundProxy) throws IOException {
        return start(jobId, enrolment, audit, recordMode, admitted, machineOutboundProxy, null);
    }

    /**
     * Starts the egress of a build job with explicit resolver and connector seams, so a test observes admitted and
     * refused destinations without opening a connection.
     */
    public static BuildEgress start(String jobId, ProjectEnrolment enrolment, AuditSink audit, boolean recordMode,
            Consumer<String> admitted, @Nullable String machineOutboundProxy, @Nullable Seams seams)
            throws IOException {
        Objects.requireNonNull(jobId, "jobId");
        Objects.requireNonNull(enrolment, "enrolment");
        Objects.requireNonNull(audit, "audit");
        Objects.requireNonNull(admitted, "admitted");
        if (enrolment.buildNetwork() == ProjectEnrolment.BuildNetwork.OPEN) {
            var outbound = machineOutboundProxy == null ? null : validProxy(machineOutboundProxy);
            return new BuildEgress(null, Egress.OPEN, outbound, List.of(), new BoundedDestinations(), false,
                    new BoundedDestinations());
        }
        var refused = new BoundedDestinations();
        var recorded = new BoundedDestinations();
        AuditSink jobAudit = event -> {
            if (AuditEvent.EGRESS_REFUSED.equals(event.event())) {
                audit.append(AuditEvent.egressRefusedJob(jobId,
                        String.valueOf(event.details().get(AuditEvent.DETAIL_DESTINATION)),
                        String.valueOf(event.details().get(AuditEvent.DETAIL_REASON))));
            } else {
                audit.append(event);
            }
        };
        Consumer<String> captured = host -> {
            if (recorded.add(host)) {
                admitted.accept(host);
            }
        };
        Consumer<String> refusedCallback = refused::add;
        var proxy = seams != null
                ? WorkerEgressProxy.startForBuild(jobId, enrolment.egressHosts(), refusedCallback, jobAudit,
                recordMode, captured, new WorkerEgressProxy.Connections(seams.resolver(), seams.connector()))
                : WorkerEgressProxy.startForBuild(jobId, enrolment.egressHosts(), refusedCallback, jobAudit,
                recordMode, captured);
        return new BuildEgress(proxy, Egress.UNENFORCED, proxy.proxyUrl(), enrolment.egressHosts(), refused,
                recordMode, recorded);
    }

    /** The bounded destination set: the check and the add are one atomic step. */
    private static final class BoundedDestinations {

        private final Set<String> values = ConcurrentHashMap.newKeySet();

        synchronized boolean add(String destination) {
            if (values.contains(destination) || values.size() >= MAX_DESTINATIONS) {
                return false;
            }
            return values.add(destination);
        }

        List<String> sorted() {
            return values.stream().sorted().toList();
        }
    }

    /**
     * The egress value the job record carries while the launch report cannot state platform enforcement.
     *
     * @return {@code open} under the opt-in and {@code unenforced} otherwise
     */
    public Egress egress() {
        return egress;
    }

    /**
     * @return the proxy URL the build tool is pointed at — the loopback proxy or the machine's outbound proxy under
     *         {@code build_network: open} — empty when no proxy is configured
     */
    public Optional<String> proxyUrl() {
        return Optional.ofNullable(proxyUrl);
    }

    /**
     * @return the hosts the egress admits, as recorded in the job record: the enrolment's allowlist, or in record mode
     *         the distinct hosts the proxy admitted, sorted; empty with the open network
     */
    public List<String> admittedHosts() {
        return recordMode ? recordedAdmitted.sorted() : configuredHosts;
    }

    /**
     * @return the distinct destinations the proxy refused so far, sorted
     */
    public List<String> refusedHosts() {
        return refusedHosts.sorted();
    }

    /**
     * @return the failure-envelope sentence naming the refused hosts and the enrolment field that admits them; empty
     *         when no destination was refused
     */
    public Optional<String> failureEnvelope() {
        var refused = refusedHosts();
        if (refused.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of("build egress refused hosts: %s; %s".formatted(String.join(", ", refused),
                ENROLMENT_FIELD_HINT));
    }

    /**
     * Points the build tool at the proxy in the composed argument vector: JVM builds through the four proxy system
     * properties, npm through {@code --proxy} and {@code --https-proxy}, pip through {@code --proxy}. The environment
     * rows are composed by {@link JobEnvironmentComposer}.
     *
     * @param argv      the verified argument vector
     * @param budgetKey the budget key naming the build system
     * @return the argument vector with the proxy flags, or the vector unchanged without a proxy
     */
    public List<String> toolArguments(List<String> argv, String budgetKey) {
        Objects.requireNonNull(argv, "argv");
        Objects.requireNonNull(budgetKey, "budgetKey");
        if (proxyUrl == null) {
            return argv;
        }
        var separator = budgetKey.indexOf(':');
        var buildSystem = (separator < 0 ? budgetKey : budgetKey.substring(0, separator))
                .toLowerCase(Locale.ROOT);
        return switch (buildSystem) {
            case "maven", "gradle" -> withJvmProxy(argv);
            case "npm" -> append(argv, "--proxy", proxyUrl, "--https-proxy", proxyUrl);
            case "pyproject" -> isPipCommand(argv) ? append(argv, "--proxy", proxyUrl) : argv;
            default -> argv;
        };
    }

    private static boolean isPipCommand(List<String> argv) {
        if (argv.isEmpty()) {
            return false;
        }
        var executable = argv.getFirst();
        var separator = Math.max(executable.lastIndexOf('/'), executable.lastIndexOf('\\'));
        var name = executable.substring(separator + 1);
        if (name.startsWith("pip")) {
            return true;
        }
        return argv.size() >= 3 && "-m".equals(argv.get(1)) && "pip".equals(argv.get(2));
    }

    private List<String> withJvmProxy(List<String> argv) {
        var uri = URI.create(validProxy(proxyUrl));
        var host = uri.getHost();
        var port = uri.getPort();
        var withProxy = new ArrayList<String>(argv);
        var flags = List.of("-Dhttps.proxyHost=" + host, "-Dhttps.proxyPort=" + port,
                "-Dhttp.proxyHost=" + host, "-Dhttp.proxyPort=" + port);
        // a wrapper starts at argv[0]; an interpreted wrapper starts with the interpreter and the wrapper script
        var insertAt = Math.min(1, withProxy.size());
        withProxy.addAll(insertAt, flags);
        return List.copyOf(withProxy);
    }

    /**
     * Validates a caller-supplied outbound proxy URL: an http or https URL with a host and a port and no user
     * information.
     *
     * @param value the proxy URL
     * @return the same URL when valid
     * @throws IllegalArgumentException when the URL has no host or port, carries user information or cannot be parsed
     */
    public static String validProxy(String value) {
        Objects.requireNonNull(value, "proxy");
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException _) {
            throw new IllegalArgumentException("The outbound proxy URL is malformed");
        }
        var scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!("http".equals(scheme) || "https".equals(scheme)) || uri.getHost() == null || uri.getHost().isEmpty()
                || uri.getPort() < 1 || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("The outbound proxy URL needs http(s), a host, a port and no userinfo");
        }
        return value;
    }

    private static List<String> append(List<String> argv, String flag, String value) {
        return append(argv, flag, value, null, null);
    }

    private static List<String> append(List<String> argv, String flag, String value, @Nullable String secondFlag,
            @Nullable String secondValue) {
        var withProxy = new ArrayList<>(argv);
        var insertAt = withProxy.indexOf("--");
        if (insertAt < 0) {
            insertAt = withProxy.size();
        }
        var flags = new ArrayList<String>();
        flags.add(flag);
        flags.add(value);
        if (secondFlag != null && secondValue != null) {
            flags.add(secondFlag);
            flags.add(secondValue);
        }
        withProxy.addAll(insertAt, flags);
        return List.copyOf(withProxy);
    }

    /**
     * @return the proxy the egress runs, empty with the open network; exposed for a test that observes the proxy's
     *         lifecycle
     */
    public Optional<WorkerEgressProxy> proxy() {
        return Optional.ofNullable(proxy);
    }

    @Override
    public void close() {
        if (proxy != null) {
            proxy.close();
        }
    }
}
