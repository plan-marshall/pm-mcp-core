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
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;

/**
 * The egress proxy (PM-SEC-5): the runtime's HTTP {@code CONNECT} proxy on a loopback port, one per worker generation
 * and one per build or project-script job. It admits a tunnel only to a host and port of its allowlist (the harness
 * profile's {@code headless.endpoints} for a worker, the enrolment's {@code egress_hosts} for a build job) and refuses
 * every other destination; in record mode it admits reachable destinations, reports each admitted host up to the
 * recorded bound and refuses and audits a further distinct destination.
 * <p>
 * The proxy matches the requested host by name before it resolves anything (ASCII case-insensitive, one trailing dot
 * removed, an IP literal compared as an address), resolves an admitted name through the {@link Resolver} seam and
 * refuses a name whose address is not public with the reason {@link RefusalReason#ADDRESS_NOT_PUBLIC}, and opens the
 * tunnel to exactly the address it checked. The proxy reads no content of a tunnel. Every refused destination is an
 * activity entry of the worker and counts toward an audit record {@code egress_refused} per worker generation. The
 * proxy is the worker's only route out where the platform can enforce it (the {@code pm-exec} launcher, the sandbox
 * profile or the worker's network namespace); this class enforces the destination allowlist of the tunnel and records
 * the refusals.
 * <p>
 * Specification: {@code doc/specification/job-runtime/02-confinement-and-environment.adoc} (Worker Egress Proxy,
 * Name Resolution).
 *
 * @since 0.1
 */
public final class WorkerEgressProxy implements AutoCloseable {

    /** The request method of a tunnel. */
    private static final String CONNECT = "CONNECT";

    /** The longest request line the proxy reads. */
    private static final int MAX_REQUEST_LINE = 8 * 1024;

    /** The groups and bytes of an IPv6 literal. */
    private static final int IPV6_GROUPS = 8;
    private static final int IPV6_BYTES = 16;

    /** How long a tunnel to an admitted destination may take to open. */
    private static final int CONNECT_TIMEOUT_MILLIS = 10_000;

    /** How long a client may take to send the request head. */
    private static final int REQUEST_HEAD_TIMEOUT_MILLIS = 10_000;

    /** The released resolver: the platform's name lookup. */
    private static final Resolver SYSTEM_RESOLVER = host -> List.of(InetAddress.getAllByName(host));

    /** The released connector: a direct socket to the address the proxy checked. */
    private static final TunnelConnector DIRECT_CONNECTOR = (socket, address, port) -> socket
            .connect(new InetSocketAddress(address, port), CONNECT_TIMEOUT_MILLIS);

    /**
     * @return the released connector, so a test proves it connects to the checked address and never to a resolution of
     *         that address's name
     */
    static TunnelConnector directConnector() {
        return DIRECT_CONNECTOR;
    }

    /**
     * Resolves an admitted name before the proxy opens a tunnel, so that a test can hand in a recording resolver.
     */
    @FunctionalInterface
    public interface Resolver {

        /**
         * Resolves a name.
         *
         * @param host the name to resolve
         * @return the addresses the name points to; not empty
         * @throws UnknownHostException if the name cannot be resolved
         */
        List<InetAddress> resolve(String host) throws UnknownHostException;
    }

    /**
     * Opens the tunnel to the address the proxy checked, so that a test can observe the connected address.
     */
    @FunctionalInterface
    public interface TunnelConnector {

        /**
         * Connects a socket to the checked address.
         *
         * @param socket  the socket to connect
         * @param address the address the proxy checked
         * @param port    the requested port
         * @throws IOException if the connection fails
         */
        void connect(Socket socket, InetAddress address, int port) throws IOException;
    }

    /** The closed reason a destination is refused, by its wire name in the {@code egress_refused} record. */
    public enum RefusalReason {

        /** The requested destination is no {@code host:port} or no endpoint of the profile. */
        DESTINATION_NOT_ADMITTED(AuditEvent.REASON_DESTINATION_NOT_ADMITTED),

        /** The requested destination resolves to an address that is not public. */
        ADDRESS_NOT_PUBLIC(AuditEvent.REASON_ADDRESS_NOT_PUBLIC),

        /** The name of the requested destination cannot be resolved. */
        NAME_UNRESOLVABLE(AuditEvent.REASON_NAME_UNRESOLVABLE);

        private final String wireName;

        RefusalReason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the reason in the {@code egress_refused} record */
        public String wireName() {
            return wireName;
        }
    }

    private final String generationId;
    private final Set<String> endpoints;
    private final List<Endpoint> admitted;
    private final Consumer<String> activity;
    private final AuditSink audit;
    private final Resolver resolver;
    private final TunnelConnector connector;
    private final boolean recordMode;
    private final Consumer<String> admittedCallback;
    private final Object admissionLock = new Object();
    private final Set<String> recordedAdmitted = ConcurrentHashMap.newKeySet();
    private final Map<String, Integer> reservedAdmitted = new HashMap<>();
    private final ServerSocket server;
    private final Set<Socket> open = ConcurrentHashMap.newKeySet();
    private final Set<Thread> handlers = ConcurrentHashMap.newKeySet();
    private final AtomicLong refused = new AtomicLong();
    private final Map<String, AtomicLong> refusedByDestination = new ConcurrentHashMap<>();

    /**
     * The seams through which the proxy resolves names and opens tunnels.
     *
     * @param resolver  the resolver of an admitted name
     * @param connector the connector of the checked address
     * @since 0.1
     */
    public record Connections(Resolver resolver, TunnelConnector connector) {

        /** @throws NullPointerException if resolver or connector is {@code null} */
        public Connections {
            Objects.requireNonNull(resolver, "resolver");
            Objects.requireNonNull(connector, "connector");
        }
    }

    /** The admission and reporting behavior of one proxy. */
    private record Behavior(boolean recordMode, Consumer<String> admitted, boolean allowEmpty) {

        Behavior {
            Objects.requireNonNull(admitted, "admitted");
        }
    }

    /** The most destinations whose refusals are counted per destination; the shared count stays exact beyond it. */
    static final int MAX_REFUSED_DESTINATIONS = 64;
    private final AtomicReference<@Nullable Thread> acceptor = new AtomicReference<>();
    private volatile boolean closed;

    private WorkerEgressProxy(String generationId, List<String> endpoints, Consumer<String> activity, AuditSink audit,
            Connections connections, Behavior behavior, ServerSocket server) {
        this.generationId = generationId;
        this.endpoints = endpoints.stream().map(WorkerEgressProxy::endpointText).collect(Collectors.toUnmodifiableSet());
        this.admitted = endpoints.stream().map(Endpoint::parse).flatMap(Optional::stream).toList();
        this.activity = activity;
        this.audit = audit;
        this.resolver = connections.resolver();
        this.connector = connections.connector();
        this.recordMode = behavior.recordMode();
        this.admittedCallback = behavior.admitted();
        this.server = server;
    }

    /**
     * Starts a proxy on a loopback port of the machine, resolving and connecting through the platform.
     *
     * @param generationId the worker generation the proxy serves
     * @param endpoints    the {@code host:port} destinations the proxy admits; not empty
     * @param activity     where a refused destination is recorded as an activity entry of the worker
     * @param audit        where the {@code egress_refused} records are handed over
     * @return the started proxy
     * @throws IOException              if the loopback port cannot be bound
     * @throws IllegalArgumentException if the generation id is empty or no endpoint is given
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static WorkerEgressProxy start(String generationId, List<String> endpoints, Consumer<String> activity,
            AuditSink audit) throws IOException {
        return start(generationId, endpoints, activity, audit, SYSTEM_RESOLVER, DIRECT_CONNECTOR);
    }

    /**
     * Starts a proxy on a loopback port of the machine with the given name resolver and tunnel connector.
     *
     * @param generationId the worker generation the proxy serves
     * @param endpoints    the {@code host:port} destinations the proxy admits; not empty
     * @param activity     where a refused destination is recorded as an activity entry of the worker
     * @param audit        where the {@code egress_refused} records are handed over
     * @param resolver     the resolver of an admitted name
     * @param connector    the connector of the checked address
     * @return the started proxy
     * @throws IOException              if the loopback port cannot be bound
     * @throws IllegalArgumentException if the generation id is empty or no endpoint is given
     * @throws NullPointerException     if an argument is {@code null}
     */
    public static WorkerEgressProxy start(String generationId, List<String> endpoints, Consumer<String> activity,
            AuditSink audit, Resolver resolver, TunnelConnector connector) throws IOException {
        return start(generationId, endpoints, activity, audit, new Connections(resolver, connector),
                new Behavior(false, _ -> {
                }, false));
    }

    /**
     * Starts a proxy for a build job, optionally in record mode, which admits reachable destinations and reports
     * each admitted {@code host:port} through {@code admitted}; the allowlist may be empty.
     *
     * @param generationId the job the proxy serves
     * @param endpoints    the {@code host:port} destinations the proxy admits; may be empty
     * @param activity     where a refused destination is recorded
     * @param audit        where the {@code egress_refused} records are handed over
     * @param recordMode   whether every reachable destination is admitted and recorded
     * @param admitted     receives each admitted {@code host:port} once in record mode
     * @return the started proxy
     * @throws IOException if the loopback port cannot be bound
     */
    public static WorkerEgressProxy startForBuild(String generationId, List<String> endpoints,
            Consumer<String> activity, AuditSink audit, boolean recordMode, Consumer<String> admitted)
            throws IOException {
        return start(generationId, endpoints, activity, audit, new Connections(SYSTEM_RESOLVER, DIRECT_CONNECTOR),
                new Behavior(recordMode, admitted, true));
    }

    /**
     * Starts a proxy for a build job, optionally in record mode, with explicit resolver and connector seams for a test.
     *
     * @param generationId the job the proxy serves
     * @param endpoints    the {@code host:port} destinations the proxy admits; may be empty
     * @param activity     where a refused destination is recorded
     * @param audit        where the {@code egress_refused} records are handed over
     * @param recordMode   whether every reachable destination is admitted and recorded
     * @param admitted     receives each admitted {@code host:port} once in record mode
     * @param connections  the resolver and connector seams
     * @return the started proxy
     * @throws IOException          if the loopback port cannot be bound
     * @throws NullPointerException if an argument is {@code null}
     */
    public static WorkerEgressProxy startForBuild(String generationId, List<String> endpoints, Consumer<String> activity,
            AuditSink audit, boolean recordMode, Consumer<String> admitted, Connections connections)
            throws IOException {
        return start(generationId, endpoints, activity, audit, connections, new Behavior(recordMode, admitted, true));
    }

    private static WorkerEgressProxy start(String generationId, List<String> endpoints, Consumer<String> activity,
            AuditSink audit, Connections connections, Behavior behavior) throws IOException {
        Objects.requireNonNull(generationId, "generationId");
        Objects.requireNonNull(endpoints, "endpoints");
        Objects.requireNonNull(activity, "activity");
        Objects.requireNonNull(audit, "audit");
        if (generationId.isEmpty()) {
            throw new IllegalArgumentException("A proxy serves a generation");
        }
        if (endpoints.isEmpty() && !behavior.allowEmpty()) {
            throw new IllegalArgumentException("A proxy admits at least one endpoint");
        }
        var server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        var proxy = new WorkerEgressProxy(generationId, endpoints, activity, audit, connections, behavior, server);
        proxy.acceptor.set(Thread.startVirtualThread(proxy::accept));
        return proxy;
    }

    /** @return the loopback port the proxy listens on */
    public int port() {
        return server.getLocalPort();
    }

    /** @return whether the proxy has been closed */
    boolean isClosed() {
        return closed;
    }

    /** @return the proxy's URL for {@code HTTPS_PROXY} and {@code HTTP_PROXY} */
    public String proxyUrl() {
        return "http://127.0.0.1:" + port();
    }

    /** @return the number of destinations refused so far */
    public long refusedCount() {
        return refused.get();
    }

    /**
     * @param destination a {@code host:port} the worker asked the proxy to reach
     * @return the number of refusals of exactly that destination so far, so a caller can tie a refusal to the request it
     *         measured instead of to the proxy's shared count; {@code 0} for a destination beyond the bounded record
     */
    public long refusedCount(String destination) {
        var count = refusedByDestination.get(destination.toLowerCase(Locale.ROOT));
        return count == null ? 0 : count.get();
    }

    /** @return the destinations the proxy admits, lower-case */
    public Set<String> endpoints() {
        return endpoints;
    }

    private void accept() {
        while (!closed) {
            try {
                var socket = server.accept();
                open.add(socket);
                var handler = Thread.ofVirtual().unstarted(() -> {
                    try {
                        handle(socket);
                    } finally {
                        handlers.remove(Thread.currentThread());
                    }
                });
                handlers.add(handler);
                handler.start();
            } catch (IOException _) {
                if (!closed) {
                    // The listener cannot accept any more connections; nothing is left to serve
                    close();
                }
            }
        }
    }

    private void handle(Socket client) {
        try (client) {
            var input = client.getInputStream();
            client.setSoTimeout(REQUEST_HEAD_TIMEOUT_MILLIS);
            var requestLine = readLine(input);
            if (requestLine.isEmpty()) {
                return;
            }
            var parts = requestLine.get().split(" ");
            if (parts.length < 2 || !CONNECT.equalsIgnoreCase(parts[0])) {
                refuse(client.getOutputStream(), parts.length >= 2 ? parts[1] : requestLine.get(),
                        RefusalReason.DESTINATION_NOT_ADMITTED);
                return;
            }
            var requested = parts[1];
            var destination = Destination.parse(requested);
            if (destination.isEmpty()) {
                refuse(client.getOutputStream(), requested, RefusalReason.DESTINATION_NOT_ADMITTED);
                return;
            }
            if (!recordMode && admit(destination.get()).isEmpty()) {
                refuse(client.getOutputStream(), requested, RefusalReason.DESTINATION_NOT_ADMITTED);
                return;
            }
            drainHeaders(input);
            client.setSoTimeout(0);
            var checked = checkAddress(destination.get());
            switch (checked) {
                case Refused(RefusalReason reason) -> refuse(client.getOutputStream(), requested, reason);
                case Resolved(InetAddress address) -> tunnel(client, destination.get(), address);
            }
        } catch (IOException _) {
            // A broken client or destination ends its tunnel only; the proxy stays up
        } finally {
            open.remove(client);
        }
    }

    /** @return the admitted endpoint the destination names, or empty if it names none */
    private Optional<Endpoint> admit(Destination destination) {
        var literal = destination.literal();
        for (var endpoint : admitted) {
            if (endpoint.port() != destination.port()) {
                continue;
            }
            if (literal != null && endpoint.literal() != null && literal.equals(endpoint.literal())) {
                return Optional.of(endpoint);
            }
            if (literal == null && endpoint.literal() == null && endpoint.host().equals(destination.host())) {
                return Optional.of(endpoint);
            }
        }
        return Optional.empty();
    }

    /** @return the address the proxy checked, or the reason it refused the tunnel */
    private Resolution checkAddress(Destination destination) {
        var literal = destination.literal();
        if (literal != null) {
            return isPublic(literal) ? new Resolved(literal) : new Refused(RefusalReason.ADDRESS_NOT_PUBLIC);
        }
        List<InetAddress> addresses;
        try {
            addresses = resolver.resolve(destination.host());
        } catch (UnknownHostException _) {
            return new Refused(RefusalReason.NAME_UNRESOLVABLE);
        }
        if (addresses.isEmpty()) {
            return new Refused(RefusalReason.NAME_UNRESOLVABLE);
        }
        for (var address : addresses) {
            if (!isPublic(address)) {
                return new Refused(RefusalReason.ADDRESS_NOT_PUBLIC);
            }
        }
        return new Resolved(addresses.getFirst());
    }

    private void refuse(OutputStream out, String destination, RefusalReason reason) throws IOException {
        refused.incrementAndGet();
        // The per-destination record is bounded: a worker that names unbounded destinations cannot grow it without
        // limit, and the shared total stays the exact count of every refusal.
        recordRefusedDestination(destination);
        var shaped = shapeDestination(destination);
        RuntimeException auditFailure = null;
        try {
            audit.append(AuditEvent.egressRefused(generationId, shaped, reason.wireName()));
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException failure) {
            // the audit sink may fail with any runtime fault; the refusal is still answered and the failure rethrown
            auditFailure = failure;
        }
        try {
            activity.accept(destination);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException _) {
            // the activity sink never silences the audit record or the refusal answer
        }
        respond(out, "403 Forbidden");
        if (auditFailure != null) {
            throw auditFailure;
        }
    }

    private void recordRefusedDestination(String destination) {
        var key = destination.toLowerCase(Locale.ROOT);
        synchronized (refusedByDestination) {
            if (refusedByDestination.containsKey(key) || refusedByDestination.size() < MAX_REFUSED_DESTINATIONS) {
                refusedByDestination.computeIfAbsent(key, entry -> new AtomicLong()).incrementAndGet();
            }
        }
    }

    private boolean reserveAdmitted(String key) {
        synchronized (admissionLock) {
            if (recordedAdmitted.contains(key)) {
                return true;
            }
            if (reservedAdmitted.containsKey(key)) {
                reservedAdmitted.merge(key, 1, Integer::sum);
                return true;
            }
            if (recordedAdmitted.size() + reservedAdmitted.size() >= MAX_REFUSED_DESTINATIONS) {
                return false;
            }
            reservedAdmitted.put(key, 1);
            return true;
        }
    }

    private boolean recordAdmitted(String key) {
        synchronized (admissionLock) {
            reservedAdmitted.remove(key);
            return recordedAdmitted.add(key);
        }
    }

    private void releaseAdmission(String key) {
        synchronized (admissionLock) {
            var count = reservedAdmitted.get(key);
            if (count == null) {
                return;
            }
            if (count <= 1) {
                reservedAdmitted.remove(key);
            } else {
                reservedAdmitted.put(key, count - 1);
            }
        }
    }

    private static String shapeDestination(String destination) {
        var shaped = new StringBuilder(destination.length());
        for (var index = 0; index < destination.length(); index++) {
            var character = destination.charAt(index);
            shaped.append(Character.isISOControl(character) ? '?' : character);
        }
        var value = shaped.length() > 259 ? shaped.substring(0, 259) : shaped.toString();
        var padded = new StringBuilder(value);
        while (padded.length() < 3) {
            padded.append('?');
        }
        return padded.toString();
    }

    private void tunnel(Socket client, Destination destination, InetAddress address) throws IOException {
        var key = recordMode ? recordKey(destination) : null;
        var reserved = false;
        if (recordMode) {
            if (!reserveAdmitted(key)) {
                refuse(client.getOutputStream(), key, RefusalReason.DESTINATION_NOT_ADMITTED);
                return;
            }
            reserved = true;
        }
        try (var remote = new Socket()) {
            open.add(remote);
            if (closed) {
                return;
            }
            try {
                connector.connect(remote, address, destination.port());
                if (recordMode) {
                    var newlyRecorded = recordAdmitted(key);
                    reserved = false;
                    if (newlyRecorded) {
                        admittedCallback.accept(key);
                    }
                }
                respond(client.getOutputStream(), "200 Connection Established");
                var up = Thread.startVirtualThread(() -> copy(client, remote));
                copy(remote, client);
                up.join();
            } finally {
                open.remove(remote);
            }
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        } finally {
            if (reserved) {
                releaseAdmission(key);
            }
            open.remove(client);
        }
    }

    private static String recordKey(Destination destination) {
        return (destination.host().contains(":") ? "[" + destination.host() + "]" : destination.host()) + ":"
                + destination.port();
    }

    private static void copy(Socket from, Socket to) {
        try {
            from.getInputStream().transferTo(to.getOutputStream());
        } catch (IOException _) {
            // the other end closed the tunnel
        } finally {
            try {
                to.shutdownOutput();
            } catch (IOException _) {
                // already closed
            }
        }
    }

    private static void respond(OutputStream out, String status) throws IOException {
        out.write(("HTTP/1.1 " + status + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    private static void drainHeaders(InputStream input) throws IOException {
        while (true) {
            var line = readLine(input);
            if (line.isEmpty() || line.get().isEmpty()) {
                return;
            }
        }
    }

    private static Optional<String> readLine(InputStream input) throws IOException {
        var buffer = new StringBuilder();
        int read;
        while ((read = input.read()) != -1) {
            if (read == '\n') {
                return Optional.of(buffer.toString());
            }
            if (read != '\r') {
                buffer.append((char) read);
            }
            if (buffer.length() > MAX_REQUEST_LINE) {
                throw new IOException("The request line is too long");
            }
        }
        return buffer.isEmpty() ? Optional.empty() : Optional.of(buffer.toString());
    }

    @Override
    public void close() {
        closed = true;
        try {
            server.close();
        } catch (IOException _) {
            // already closed
        }
        var thread = acceptor.get();
        if (thread != null && thread != Thread.currentThread()) {
            try {
                thread.join(1_000);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
            }
        }
        for (var socket : open) {
            try {
                socket.close();
            } catch (IOException _) {
                // already closed
            }
        }
        for (var handler : List.copyOf(handlers)) {
            if (handler == Thread.currentThread()) {
                continue;
            }
            try {
                handler.join();
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
            }
        }
        open.clear();
    }

    /** @return the endpoint text in the normalized form the proxy matches: lower-case, one trailing dot removed */
    private static String endpointText(String endpoint) {
        return Destination.parse(endpoint).map(destination -> destination.host() + ":" + destination.port())
                .orElseGet(() -> endpoint.toLowerCase(Locale.ROOT));
    }

    /**
     * @param address an address
     * @return whether the address may carry a tunnel: neither loopback, link-local, private, carrier-grade NAT,
     *         unspecified, multicast nor an IPv6 form that carries such an IPv4 address
     */
    private static boolean isPublic(InetAddress address) {
        if (address instanceof Inet4Address inet4) {
            return isPublicV4(inet4.getAddress());
        }
        if (address instanceof Inet6Address inet6) {
            return isPublicV6(inet6.getAddress());
        }
        return false;
    }

    private static boolean isPublicV4(byte[] octets) {
        var first = octets[0] & 0xff;
        var second = octets[1] & 0xff;
        if (first == 0 || first == 127 || first == 10) {
            return false;
        }
        if (first == 172 && (second & 0xf0) == 16) {
            return false;
        }
        if (first == 192 && second == 168) {
            return false;
        }
        if (first == 169 && second == 254) {
            return false;
        }
        if (first == 100 && (second & 0xc0) == 64) {
            return false;
        }
        return (first & 0xf0) != 224 && first < 240;
    }

    private static boolean isPublicV6(byte[] octets) {
        var embedded = embeddedV4(octets);
        if (embedded.isPresent()) {
            return isPublicV4(embedded.get());
        }
        var allZero = true;
        for (var octet : octets) {
            allZero = allZero && octet == 0;
        }
        if (allZero) {
            return false;
        }
        if (isLoopbackV6(octets)) {
            return false;
        }
        var first = octets[0] & 0xff;
        var second = octets[1] & 0xff;
        if (first == 0xfe && (second & 0xc0) == 0x80) {
            return false;
        }
        if (first == 0xfe && (second & 0xc0) == 0xc0) {
            return false;
        }
        if ((first & 0xfe) == 0xfc) {
            return false;
        }
        return first != 0xff;
    }

    private static boolean isLoopbackV6(byte[] octets) {
        for (var index = 0; index < 15; index++) {
            if (octets[index] != 0) {
                return false;
            }
        }
        return octets[15] == 1;
    }

    /** @return the IPv4 address the IPv6 form carries; empty if it carries none */
    private static Optional<byte[]> embeddedV4(byte[] octets) {
        if (matches(octets, 0, 0x20, 0x02)) {
            return Optional.of(lastFour(octets, 2));
        }
        if (matches(octets, 0, 0x20, 0x01, 0x00, 0x00)) {
            return Optional.of(invert(lastFour(octets, 12)));
        }
        if (matches(octets, 0, 0x00, 0x64, 0xff, 0x9b, 0x00, 0x01)) {
            return Optional.of(new byte[]{octets[6], octets[7], octets[9], octets[10]});
        }
        if (matches(octets, 0, 0x00, 0x64, 0xff, 0x9b) && matches(octets, 4, 0, 0, 0, 0, 0, 0, 0, 0)) {
            return Optional.of(lastFour(octets, 12));
        }
        if (matches(octets, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0) && matches(octets, 10, 0xff, 0xff)) {
            return Optional.of(lastFour(octets, 12));
        }
        if (matches(octets, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)) {
            return Optional.of(lastFour(octets, 12));
        }
        return Optional.empty();
    }

    private static boolean matches(byte[] octets, int offset, int... values) {
        if (offset + values.length > octets.length) {
            return false;
        }
        for (var index = 0; index < values.length; index++) {
            if ((octets[offset + index] & 0xff) != values[index]) {
                return false;
            }
        }
        return true;
    }

    private static byte[] lastFour(byte[] octets, int offset) {
        return new byte[]{octets[offset], octets[offset + 1], octets[offset + 2], octets[offset + 3]};
    }

    private static byte[] invert(byte[] octets) {
        var inverted = new byte[octets.length];
        for (var index = 0; index < octets.length; index++) {
            inverted[index] = (byte) ~octets[index];
        }
        return inverted;
    }

    /** A {@code host:port} destination of a {@code CONNECT} request. */
    private record Destination(String host, int port, @Nullable InetAddress literal) {

        static Optional<Destination> parse(String text) {
            var separator = text.lastIndexOf(':');
            if (separator <= 0 || separator == text.length() - 1) {
                return Optional.empty();
            }
            var portText = text.substring(separator + 1);
            if (!isPort(portText)) {
                return Optional.empty();
            }
            var host = normalizeHost(text.substring(0, separator));
            if (host.isEmpty()) {
                return Optional.empty();
            }
            var literal = asLiteral(host);
            if (literal == null && (looksLikeDottedQuad(host) || host.contains(":"))) {
                return Optional.empty();
            }
            return Optional.of(new Destination(host, Integer.parseInt(portText), literal));
        }

        /**
         * @return the address the text is a literal of, or {@code null} if the text is no literal; never a name lookup,
         *         so a colon text that is no IPv6 literal cannot reach the machine's resolver
         */
        @Nullable
        private static InetAddress asLiteral(String host) {
            if (isDottedQuad(host)) {
                return ipv4(host);
            }
            if (!host.contains(":")) {
                return null;
            }
            return ipv6(host);
        }

        /**
         * @param text a bracketed-stripped, lower-cased host
         * @return the address the text is a literal of, or {@code null} when it is no IPv6 literal: the eight groups,
         *         at most one {@code ::}, and a dotted-quad tail allowed as the last group; a zone id, an empty group
         *         and a name after a colon are none
         */
        @Nullable
        private static InetAddress ipv6(String text) {
            var values = ipv6Groups(text);
            if (values == null) {
                return null;
            }
            var octets = new byte[IPV6_BYTES];
            for (var index = 0; index < IPV6_GROUPS; index++) {
                octets[2 * index] = (byte) (values.get(index) >> 8);
                octets[2 * index + 1] = (byte) (values.get(index) & 0xff);
            }
            try {
                return InetAddress.getByAddress(octets);
            } catch (UnknownHostException _) {
                return null;
            }
        }

        /** @return the eight 16-bit groups of an IPv6 text, or {@code null} when the text is no IPv6 literal */
        @Nullable
        private static List<Integer> ipv6Groups(String text) {
            if (text.isEmpty() || text.indexOf('%') >= 0) {
                return null;
            }
            var compression = text.indexOf("::");
            if (compression >= 0 && text.indexOf("::", compression + 1) >= 0) {
                return null;
            }
            if (compression >= 0 && text.substring(0, compression).indexOf('.') >= 0) {
                // a dotted quad occupies the address's final 32 bits, never a group before the compression
                return null;
            }
            var head = groups(compression < 0 ? text : text.substring(0, compression));
            if (head == null) {
                return null;
            }
            if (compression < 0) {
                return head.size() == IPV6_GROUPS ? head : null;
            }
            return completedGroups(head, groups(text.substring(compression + 2)));
        }

        /** @return the head and tail groups with the {@code ::} zeros in between, or {@code null} when they overrun */
        @Nullable
        private static List<Integer> completedGroups(List<Integer> head, @Nullable List<Integer> tail) {
            if (tail == null || head.size() + tail.size() > IPV6_GROUPS - 1) {
                return null;
            }
            var values = new ArrayList<>(head);
            for (var index = head.size() + tail.size(); index < IPV6_GROUPS; index++) {
                values.add(0);
            }
            values.addAll(tail);
            return values;
        }

        /**
         * @param part a colon-separated part of an IPv6 text
         * @return its 16-bit groups, a dotted-quad tail as the last two; {@code null} when a group is none
         */
        @Nullable
        private static List<Integer> groups(String part) {
            var groups = new ArrayList<Integer>();
            if (part.isEmpty()) {
                return groups;
            }
            var elements = part.split(":", -1);
            for (var index = 0; index < elements.length; index++) {
                var element = elements[index];
                if (element.indexOf('.') >= 0) {
                    if (index != elements.length - 1 || !isDottedQuad(element)) {
                        return null;
                    }
                    var octets = ipv4Octets(element);
                    groups.add((octets[0] & 0xff) << 8 | (octets[1] & 0xff));
                    groups.add((octets[2] & 0xff) << 8 | (octets[3] & 0xff));
                    continue;
                }
                if (element.isEmpty() || element.length() > 4 || !isHex(element)) {
                    return null;
                }
                groups.add(Integer.parseInt(element, 16));
            }
            return groups;
        }

        private static boolean isHex(String text) {
            for (var index = 0; index < text.length(); index++) {
                var digit = text.charAt(index);
                var hex = digit >= '0' && digit <= '9' || digit >= 'a' && digit <= 'f';
                if (!hex) {
                    return false;
                }
            }
            return true;
        }

        /** @return the octets of a dotted quad text; every caller has checked {@link #isDottedQuad} first */
        private static byte[] ipv4Octets(String text) {
            var parts = text.split("\\.", -1);
            var octets = new byte[4];
            for (var index = 0; index < parts.length; index++) {
                octets[index] = (byte) Integer.parseInt(parts[index]);
            }
            return octets;
        }

        /** @return the IPv4 address the text names, or {@code null} when it is no address; never a name lookup */
        @Nullable
        private static InetAddress ipv4(String text) {
            try {
                return InetAddress.getByAddress(ipv4Octets(text));
            } catch (UnknownHostException _) {
                return null;
            }
        }

        /** @return whether the text is four dot-separated groups of up to three ASCII digits, whatever their value */
        private static boolean looksLikeDottedQuad(String text) {
            var parts = text.split("\\.", -1);
            if (parts.length != 4) {
                return false;
            }
            for (var part : parts) {
                if (part.isEmpty() || part.length() > 3) {
                    return false;
                }
                for (var index = 0; index < part.length(); index++) {
                    var digit = part.charAt(index);
                    if (digit < '0' || digit > '9') {
                        return false;
                    }
                }
            }
            return true;
        }

        /** @return whether the text is four ASCII decimal octets, each within 0-255, the shape of an IPv4 literal */
        private static boolean isDottedQuad(String text) {
            if (!looksLikeDottedQuad(text)) {
                return false;
            }
            for (var part : text.split("\\.", -1)) {
                if (Integer.parseInt(part) > 255) {
                    return false;
                }
            }
            return true;
        }

        private static boolean isPort(String text) {
            if (text.length() > 5 || text.charAt(0) == '0') {
                return false;
            }
            for (var index = 0; index < text.length(); index++) {
                var digit = text.charAt(index);
                if (digit < '0' || digit > '9') {
                    return false;
                }
            }
            return Integer.parseInt(text) <= 65535;
        }

        private static String normalizeHost(String host) {
            var value = host;
            if (value.startsWith("[") && value.endsWith("]")) {
                value = value.substring(1, value.length() - 1);
            }
            value = value.toLowerCase(Locale.ROOT);
            if (value.endsWith(".")) {
                value = value.substring(0, value.length() - 1);
            }
            return value;
        }
    }

    /** An admitted endpoint of the profile. */
    private record Endpoint(String host, int port, @Nullable InetAddress literal) {

        static Optional<Endpoint> parse(String endpoint) {
            return Destination.parse(endpoint).map(destination ->
                    new Endpoint(destination.host(), destination.port(), destination.literal()));
        }
    }

    /** The result of a check of the address an admitted destination reached. */
    private sealed interface Resolution permits Resolved, Refused {
    }

    private record Resolved(InetAddress address) implements Resolution {
    }

    private record Refused(RefusalReason reason) implements Resolution {
    }
}
