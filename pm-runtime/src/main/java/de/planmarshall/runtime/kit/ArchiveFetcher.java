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

import de.cuioss.http.client.handler.HttpHandler;
import de.cuioss.http.client.handler.RedirectNotAllowedException;
import de.cuioss.http.client.handler.RedirectPolicy;
import de.cuioss.http.client.handler.RedirectPolicy.RedirectRefusal;
import de.cuioss.http.security.config.SecurityConfiguration;
import de.cuioss.http.security.core.HttpSecurityValidator;
import de.cuioss.http.security.exceptions.UrlSecurityException;
import de.cuioss.http.security.monitoring.SecurityEventCounter;
import de.cuioss.http.security.pipeline.PipelineFactory;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.SSLContext;
import org.jspecify.annotations.Nullable;

/**
 * The archive download of the kit's intake on the closed outbound list (Credentials &amp; Enrolment § The Kit's Fetches;
 * Kits § Intake, <em>Fetch and pin</em>): one bounded download over HTTPS through {@code cui-http}'s client, hashing
 * while it reads, placing the bytes from a temporary file in the intake directory only when their SHA-256 equals the
 * expected digest. The archive is stored under its digest ({@code <sha256>.archive}): no part of a URL, and so nothing
 * a redirect names, reaches the file name, and a file that is already there is never replaced. A differing digest, an
 * oversized body, a transfer beyond the time bound, a time bound above {@link Source.Limits#MAX_TIME_BOUND}, a redirect
 * to a non-HTTPS URL, a failed connection and a failing credential store each end in an {@link ArchiveFetchRefusal};
 * the temporary file is removed on every refusal, and if the filesystem refuses that removal the refusal's detail
 * names the cleanup failure while the intake owns removing its directory. After a placed archive the temporary name
 * is removed too; a removal the filesystem refuses then is not reported, and the name stays for the intake to remove
 * with its directory.
 * <p>
 * The request carries only the transfer: a {@code GET} with the compiled {@link #USER_AGENT} and, when the source's
 * origin has a credential entry, its {@code Authorization}; nothing about the machine and no body. The class is a plain
 * object with no entry point of its own: only the kit's operator-act path calls it, never start-up, a plan run or a
 * schedule ({@code KitCallersArchTest}).
 * <p>
 * The client of {@code cui-http} sets no proxy of its own, so it takes the JVM's default
 * {@link java.net.ProxySelector} when it is built, which is once per request here. A request takes the operator's
 * route only when {@link OperatorProxySelector}, made from the operator's {@code proxy} setting, is that default:
 * installing it is the composition's part, in {@code plan-marshall-mcp}, and no class of this module does it. Until
 * then a request takes the route of the JVM's own selector.
 *
 * @since 0.1
 */
public final class ArchiveFetcher {

    /** The compiled client name sent as {@code User-Agent}; it names no host fact. */
    public static final String USER_AGENT = "plan-marshall-mcp-kit";

    /** The prefix of the temporary file the download hashes before it is moved into place. */
    static final String TEMP_PREFIX = ".kit-fetch-";

    /** The suffix of the temporary file. */
    static final String TEMP_SUFFIX = ".part";

    /** The maximum number of cross-origin redirect hops followed; each request follows at most one same-origin hop. */
    static final int MAX_REDIRECT_HOPS = 10;

    private static final String USER_AGENT_HEADER = "User-Agent";
    private static final String AUTHORIZATION = "Authorization";
    /** The suffix of the stored archive, behind its SHA-256. */
    static final String ARCHIVE_SUFFIX = ".archive";

    private static final int SHA_256_HEX_LENGTH = 64;
    private static final String TRANSFER_TIMED_OUT = "the transfer timed out";
    private static final int MAX_CAUSE_DEPTH = 16;

    private static final HttpSecurityValidator PATH_PIPELINE;
    private static final HttpSecurityValidator PARAMETER_PIPELINE;

    static {
        var configuration = SecurityConfiguration.defaults();
        var counter = new SecurityEventCounter();
        PATH_PIPELINE = PipelineFactory.createUrlPathPipeline(configuration, counter);
        PARAMETER_PIPELINE = PipelineFactory.createUrlParameterPipeline(configuration, counter);
    }

    private final SourceCredential credential;
    private final @Nullable SSLContext sslContext;

    /**
     * @param credential the credential entries of the source origins
     */
    public ArchiveFetcher(SourceCredential credential) {
        this(credential, null);
    }

    /**
     * @param credential  the credential entries of the source origins
     * @param sslContext  the SSL context of the test fixture server; {@code null} for the secure default
     */
    ArchiveFetcher(SourceCredential credential, @Nullable SSLContext sslContext) {
        this.credential = Objects.requireNonNull(credential, "credential");
        this.sslContext = sslContext;
    }

    /**
     * The source of an archive: a remote archive URL with its pin and bounds, or a local directory or checkout path read
     * in place without a request.
     *
     * @since 0.1
     */
    public sealed interface Source permits Source.Remote, Source.Local {

        /**
         * The bounds of one download.
         *
         * @param maxBytes  the largest body accepted, in bytes
         * @param timeBound the whole transfer's time bound
         * @since 0.1
         */
        record Limits(long maxBytes, Duration timeBound) {

            /** The largest time bound a download accepts; a larger one is refused as it bounds nothing. */
            public static final Duration MAX_TIME_BOUND = Duration.ofHours(24);

            /**
             * @throws NullPointerException     if {@code timeBound} is {@code null}
             * @throws IllegalArgumentException if a bound is not positive
             */
            public Limits {
                Objects.requireNonNull(timeBound, "timeBound");
                if (maxBytes <= 0) {
                    throw new IllegalArgumentException("The size bound must be positive: " + maxBytes);
                }
                if (timeBound.isZero() || timeBound.isNegative()) {
                    throw new IllegalArgumentException("The time bound must be positive: " + timeBound);
                }
            }
        }

        /**
         * A remote archive at its pin.
         *
         * @param url             the HTTPS URL of the archive
         * @param expectedSha256  the expected SHA-256 of the archive, 64 lowercase hexadecimal digits
         * @param limits          the size and time bounds
         * @since 0.1
         */
        record Remote(URI url, String expectedSha256, Limits limits) implements Source {

            /**
             * @throws NullPointerException     if a component is {@code null}
             * @throws IllegalArgumentException if the digest is not 64 lowercase hexadecimal digits
             */
            public Remote {
                Objects.requireNonNull(url, "url");
                Objects.requireNonNull(expectedSha256, "expectedSha256");
                Objects.requireNonNull(limits, "limits");
                if (!isSha256Hex(expectedSha256)) {
                    throw new IllegalArgumentException(
                            "The expected SHA-256 is not 64 lowercase hexadecimal digits");
                }
            }

            private static boolean isSha256Hex(String digest) {
                return digest.length() == SHA_256_HEX_LENGTH && digest.chars().allMatch(Remote::isLowercaseHex);
            }

            private static boolean isLowercaseHex(int digit) {
                return (digit >= '0' && digit <= '9') || (digit >= 'a' && digit <= 'f');
            }

            /**
             * @param url            the HTTPS URL of the archive
             * @param expectedSha256 the expected SHA-256, 64 lowercase hexadecimal digits
             * @param maxBytes       the size bound in bytes
             * @param timeBound      the time bound
             */
            public Remote(URI url, String expectedSha256, long maxBytes, Duration timeBound) {
                this(url, expectedSha256, new Limits(maxBytes, timeBound));
            }
        }

        /**
         * A local directory or checkout path, read in place without a request.
         *
         * @param path the local source path
         * @since 0.1
         */
        record Local(Path path) implements Source {

            /** @throws NullPointerException if {@code path} is {@code null} */
            public Local {
                Objects.requireNonNull(path, "path");
            }
        }
    }

    /**
     * The outcome of one fetch.
     *
     * @since 0.1
     */
    public sealed interface Result permits Result.Fetched, Result.Refused {

        /**
         * The archive was fetched and placed.
         *
         * @param location the placed archive or the local source path
         * @since 0.1
         */
        record Fetched(Path location) implements Result {

            /** @throws NullPointerException if {@code location} is {@code null} */
            public Fetched {
                Objects.requireNonNull(location, "location");
            }
        }

        /**
         * The fetch was refused and nothing was placed.
         *
         * @param refusal the typed refusal
         * @param detail  what refused, never a credential
         * @since 0.1
         */
        record Refused(ArchiveFetchRefusal refusal, String detail) implements Result {

            /**
             * @throws NullPointerException if a component is {@code null}
             */
            public Refused {
                Objects.requireNonNull(refusal, "refusal");
                Objects.requireNonNull(detail, "detail");
            }
        }
    }

    /**
     * Fetches an archive or resolves a local source in place.
     *
     * @param source               the remote archive or local source
     * @param destinationDirectory the intake directory where the temporary file is hashed and the archive placed
     * @return the placed location or the typed refusal
     */
    public Result fetch(Source source, Path destinationDirectory) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(destinationDirectory, "destinationDirectory");
        return switch (source) {
            case Source.Local(Path path) -> Files.exists(path)
                    ? new Result.Fetched(path)
                    : new Result.Refused(ArchiveFetchRefusal.UNREACHABLE, "the local source does not exist");
            case Source.Remote remote -> fetchRemote(remote, destinationDirectory);
        };
    }

    private Result fetchRemote(Source.Remote remote, Path destinationDirectory) {
        if (remote.limits().timeBound().compareTo(Source.Limits.MAX_TIME_BOUND) > 0) {
            return new Result.Refused(ArchiveFetchRefusal.TIME_BOUND_INVALID,
                    "the time bound exceeds " + Source.Limits.MAX_TIME_BOUND);
        }
        if (!validatedHttps(remote.url())) {
            return new Result.Refused(ArchiveFetchRefusal.UNREACHABLE,
                    "the source URL is not a valid HTTPS URL");
        }
        try {
            Files.createDirectories(destinationDirectory);
        } catch (IOException failure) {
            return new Result.Refused(ArchiveFetchRefusal.UNREACHABLE,
                    "the intake directory is unavailable: " + failure.getClass().getSimpleName());
        }
        Path temporary = null;
        try {
            try {
                temporary = Files.createTempFile(destinationDirectory, TEMP_PREFIX, TEMP_SUFFIX);
                var result = download(remote, destinationDirectory, temporary);
                if (result instanceof Result.Fetched) {
                    return result;
                }
                return removeTemporary((Result.Refused) result, temporary);
            } catch (IOException failure) {
                return removeTemporary(new Result.Refused(ArchiveFetchRefusal.UNREACHABLE,
                                "the temporary file could not be written: " + failure.getClass().getSimpleName()),
                        temporary);
            }
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException _) {
                    // The refusal detail names a removal failure; this last cleanup is best effort.
                }
            }
        }
    }

    private Result download(Source.Remote remote, Path destinationDirectory, Path temporary) {
        var transfer = new Transfer(destinationDirectory, temporary, System.nanoTime());
        var current = remote.url();
        for (var hop = 0; hop <= MAX_REDIRECT_HOPS; hop++) {
            var bound = remaining(remote.limits().timeBound(), transfer.started());
            if (bound.isEmpty()) {
                return timedOut();
            }
            var outcome = attempt(remote, current, hop == 0, transfer, bound.get());
            switch (outcome) {
                case AttemptOutcome.Next(URI next) -> current = next;
                case AttemptOutcome.Done(Result result) -> {
                    return result;
                }
            }
        }
        return new Result.Refused(ArchiveFetchRefusal.REDIRECT_REFUSED, "too many redirects");
    }

    private AttemptOutcome attempt(Source.Remote remote, URI current, boolean firstHop, Transfer transfer,
            Duration bound) {
        if (!validatedHttps(current)) {
            return AttemptOutcome.done(new Result.Refused(ArchiveFetchRefusal.REDIRECT_REFUSED,
                    "the redirect target is not a valid HTTPS URL"));
        }
        try (var handler = handler(current, bound)) {
            return AttemptOutcome.done(execute(remote, current, firstHop, handler, transfer, bound));
        } catch (RedirectNotAllowedException refusal) {
            if (refusal.getReason() == RedirectRefusal.CROSS_ORIGIN
                    && validatedHttps(refusal.getTo())) {
                return new AttemptOutcome.Next(refusal.getTo());
            }
            return AttemptOutcome.done(new Result.Refused(ArchiveFetchRefusal.REDIRECT_REFUSED,
                    "redirect refused: " + refusal.getReason()));
        } catch (IOException failure) {
            return AttemptOutcome.done(
                    endedBy(failure, elapsed(transfer.started()), remote.limits().timeBound()));
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return AttemptOutcome.done(new Result.Refused(ArchiveFetchRefusal.UNREACHABLE,
                    "the transfer was interrupted"));
        } catch (IllegalArgumentException | IllegalStateException failure) {
            return AttemptOutcome.done(new Result.Refused(ArchiveFetchRefusal.UNREACHABLE,
                    "the request could not be built: " + failure.getClass().getSimpleName()));
        }
    }

    /**
     * The refusal of a transfer that ended with a failure.
     *
     * @param failure   the failure that ended it
     * @param elapsed   the time since the transfer started
     * @param timeBound the bound of the transfer
     * @return {@link ArchiveFetchRefusal#TIMED_OUT} for a timeout and for a failure once the bound has passed,
     *         {@link ArchiveFetchRefusal#UNREACHABLE} for every other one
     */
    static Result endedBy(IOException failure, Duration elapsed, Duration timeBound) {
        if (failure instanceof HttpTimeoutException || elapsed.compareTo(timeBound) >= 0) {
            return timedOut();
        }
        return new Result.Refused(ArchiveFetchRefusal.UNREACHABLE,
                "the source could not be reached: " + failure.getClass().getSimpleName());
    }

    private Result execute(Source.Remote remote, URI current, boolean firstHop, HttpHandler handler,
            Transfer transfer, Duration bound) throws IOException, InterruptedException {
        var request = handler.requestBuilder().uri(current)
                .timeout(bound)
                .header(USER_AGENT_HEADER, USER_AGENT);
        if (firstHop) {
            var credentialOfOrigin = credential.credentialFor(current);
            if (credentialOfOrigin instanceof SourceCredential.Lookup.StoreFailed(var reason)) {
                return new Result.Refused(ArchiveFetchRefusal.UNREACHABLE,
                        "the credential store failed: " + reason.code());
            }
            if (credentialOfOrigin instanceof SourceCredential.Lookup.Found(var secret)) {
                request.header(AUTHORIZATION, "Bearer " + secret);
            }
        }
        request.GET();
        var answer = handler.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        if (answer.statusCode() < 200 || answer.statusCode() >= 300) {
            closeQuietly(answer.body());
            return new Result.Refused(ArchiveFetchRefusal.UNREACHABLE,
                    "the source answered HTTP " + answer.statusCode());
        }
        try (var body = answer.body()) {
            var bodyBound = remaining(remote.limits().timeBound(), transfer.started());
            if (bodyBound.isEmpty()) {
                return timedOut();
            }
            var digest = copyAndHash(body, transfer.temporary(), remote.limits().maxBytes(), bodyBound.get());
            if (digest.isEmpty()) {
                return new Result.Refused(ArchiveFetchRefusal.TOO_LARGE, "the body exceeds the size bound");
            }
            if (!digest.get().equals(remote.expectedSha256())) {
                return new Result.Refused(ArchiveFetchRefusal.DIGEST_MISMATCH,
                        "the archive's SHA-256 differs from the expected one");
            }
        }
        return placeArchive(transfer.temporary(),
                transfer.destinationDirectory().resolve(remote.expectedSha256() + ARCHIVE_SUFFIX));
    }

    /** Whether the transfer ended by its bound: the watchdog fired, or the client's own timeout ended the body. */
    private static boolean endedByTimeout(boolean watchdogFired, Throwable failure) {
        return watchdogFired || causedByTimeout(failure);
    }

    /**
     * Whether a failure of the transfer is the HTTP client's own timeout. The request carries the same bound as the
     * watchdog of {@link #copyAndHash}, and a client whose request timeout covers the body can end the stream before
     * the watchdog does, with an {@link IOException} that holds the timeout in its cause chain.
     */
    private static boolean causedByTimeout(Throwable failure) {
        var seen = 0;
        for (var cause = failure; cause != null && seen < MAX_CAUSE_DEPTH; cause = cause.getCause(), seen++) {
            if (cause instanceof HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }

    private static Result timedOut() {
        return new Result.Refused(ArchiveFetchRefusal.TIMED_OUT, TRANSFER_TIMED_OUT);
    }

    /**
     * Places the hashed bytes under the archive's name by a hard link, which the filesystem creates only when no file
     * has that name: a file that is already there stays as it is, also when another writer creates it at the same
     * moment. The temporary name of the bytes is removed by the caller.
     */
    private static Result placeArchive(Path temporary, Path target) {
        try {
            Files.createLink(target, temporary);
            return new Result.Fetched(target);
        } catch (FileAlreadyExistsException _) {
            return new Result.Refused(ArchiveFetchRefusal.UNREACHABLE,
                    "the archive's name in the destination directory is taken");
        } catch (IOException | UnsupportedOperationException failure) {
            return new Result.Refused(ArchiveFetchRefusal.UNREACHABLE,
                    "the archive could not be placed: " + failure.getClass().getSimpleName());
        }
    }

    private static Result removeTemporary(Result.Refused refusal, @Nullable Path temporary) {
        if (temporary == null) {
            return refusal;
        }
        try {
            Files.deleteIfExists(temporary);
            return refusal;
        } catch (IOException failure) {
            return new Result.Refused(refusal.refusal(),
                    refusal.detail() + "; the temporary file could not be removed: "
                            + failure.getClass().getSimpleName());
        }
    }

    private record Transfer(Path destinationDirectory, Path temporary, long started) {
    }

    private sealed interface AttemptOutcome permits AttemptOutcome.Next, AttemptOutcome.Done {

        static AttemptOutcome done(Result result) {
            return new Done(result);
        }

        record Next(URI next) implements AttemptOutcome {
        }

        record Done(Result result) implements AttemptOutcome {
        }
    }

    private HttpHandler handler(URI uri, Duration bound) {
        var seconds = (int) Math.max(1, Math.ceil(bound.toMillis() / 1000.0));
        var builder = HttpHandler.builder()
                .uri(uri)
                .connectionTimeoutSeconds(seconds)
                .readTimeoutSeconds(seconds)
                .redirectPolicy(RedirectPolicy.builder().maxHops(1).build());
        if (sslContext != null) {
            builder.sslContext(sslContext);
        }
        return builder.build();
    }

    /**
     * Copies the body to the temporary file while hashing it, actively closing the stream when the remaining time bound
     * expires so a stalled read cannot block beyond it.
     *
     * @param body      the response body stream
     * @param target    the temporary file
     * @param maxBytes  the size bound
     * @param remaining the time left for the transfer
     * @return the hex SHA-256 of the bytes, or empty when the body exceeded {@code maxBytes}
     * @throws IOException on a stream, file or timeout failure
     */
    static Optional<String> copyAndHash(InputStream body, Path target, long maxBytes, Duration remaining)
            throws IOException {
        if (remaining.isZero() || remaining.isNegative()) {
            throw new HttpTimeoutException(TRANSFER_TIMED_OUT);
        }
        var timedOut = new AtomicBoolean();
        var watchdog = Thread.ofVirtual().start(() -> {
            try {
                TimeUnit.NANOSECONDS.sleep(remaining.toNanos());
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                return;
            }
            timedOut.set(true);
            closeQuietly(body);
        });
        var digest = sha256();
        var buffer = new byte[8192];
        long total = 0;
        var readStarted = System.nanoTime();
        try (var out = Files.newOutputStream(target, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            int read;
            while ((read = body.read(buffer)) != -1) {
                if (timedOut.get() || elapsed(readStarted).compareTo(remaining) >= 0) {
                    throw new HttpTimeoutException(TRANSFER_TIMED_OUT);
                }
                total += read;
                if (total > maxBytes) {
                    return Optional.empty();
                }
                digest.update(buffer, 0, read);
                out.write(buffer, 0, read);
            }
            if (timedOut.get() || elapsed(readStarted).compareTo(remaining) >= 0) {
                throw new HttpTimeoutException(TRANSFER_TIMED_OUT);
            }
        } catch (IOException failure) {
            if (endedByTimeout(timedOut.get(), failure)) {
                throw new HttpTimeoutException(TRANSFER_TIMED_OUT);
            }
            throw failure;
        } finally {
            watchdog.interrupt();
        }
        return Optional.of(HexFormat.of().formatHex(digest.digest()));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 is required", failure);
        }
    }

    private static Duration elapsed(long started) {
        return Duration.ofNanos(System.nanoTime() - started);
    }

    private static Optional<Duration> remaining(Duration budget, long started) {
        var left = budget.minus(elapsed(started));
        return left.isZero() || left.isNegative() ? Optional.empty() : Optional.of(left);
    }

    private static void closeQuietly(InputStream body) {
        try {
            body.close();
        } catch (IOException _) {
            // Nothing was read from this unsuccessful answer; the close is best effort.
        }
    }

    /**
     * Validates an HTTPS source URL through the {@code cui-http} URL security pipelines (scheme, host, user
     * information, path and query parameters).
     *
     * @param uri the URL to validate
     * @return whether the URL is an acceptable HTTPS URL
     */
    static boolean validatedHttps(@Nullable URI uri) {
        if (!SourceCredential.httpsOrigin(uri)) {
            return false;
        }
        try {
            var path = uri.getRawPath();
            if (path != null && !path.isEmpty()) {
                PATH_PIPELINE.validate(path);
            }
            var query = uri.getRawQuery();
            if (query != null) {
                for (var parameter : query.split("&")) {
                    var separator = parameter.indexOf('=');
                    PARAMETER_PIPELINE.validate(separator < 0 ? parameter : parameter.substring(separator + 1));
                }
            }
            return true;
        } catch (UrlSecurityException _) {
            return false;
        }
    }
}
