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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.TestProvidedCertificate;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import java.net.Inet6Address;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.net.ssl.SSLContext;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import okhttp3.tls.HandshakeCertificates;
import okhttp3.tls.HeldCertificate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.runtime.credentials.CredentialAccount;
import de.planmarshall.runtime.credentials.SecretStore;
import de.planmarshall.runtime.credentials.SecretStoreException;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The credential of the source's origin for the kit's fetches (Credentials &amp; Enrolment § The Kit's Fetches,
 * {@code PM-CRED-5}): a request to a host with a credential entry carries that entry's credential, a request to a host
 * without one carries none, no request carries the credential of another origin, and a redirect from the entry's host
 * to another host drops it at the cross-origin hop.
 */
@EnableMockWebServer(useHttps = true)
@TestProvidedCertificate(methodName = "createCerts")
@EnableGeneratorController
@EnableTestLogger
@ModuleDispatcher
@DisplayName("Source credential")
class SourceCredentialTest {

    private final Routing routing = new Routing();
    private MockWebServer server;
    private URI root;
    private SSLContext sslContext;

    @TempDir
    Path destination;

    /** One fixed certificate pair, so the server and the client trust the same material on every resolver call. */
    private static final HandshakeCertificates FIXTURE_CERTIFICATES = buildCertificates();

    /**
     * The fixture certificate names both hosts the cross-origin redirect test uses, localhost and 127.0.0.1.
     *
     * @return the server and client certificate material
     */
    static HandshakeCertificates createCerts() {
        return FIXTURE_CERTIFICATES;
    }

    private static HandshakeCertificates buildCertificates() {
        var localhost = new HeldCertificate.Builder()
                .addSubjectAlternativeName("localhost")
                .addSubjectAlternativeName("127.0.0.1")
                .addSubjectAlternativeName("::1")
                .build();
        return new HandshakeCertificates.Builder()
                .heldCertificate(localhost)
                .addTrustedCertificate(localhost.certificate())
                .build();
    }

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(MockWebServer mockWebServer, URIBuilder uriBuilder, SSLContext context) {
        server = mockWebServer;
        root = uriBuilder.build().resolve("/");
        sslContext = context;
    }

    private static String word() {
        return Generators.letterStrings(4, 16).next();
    }

    private static String digest(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 is required", failure);
        }
    }

    private static Optional<String> header(RecordedRequest request, String name) {
        for (var headerName : request.getHeaders().names()) {
            if (headerName.equalsIgnoreCase(name)) {
                var values = request.getHeaders().values(headerName);
                return values.isEmpty() ? Optional.empty() : Optional.of(values.get(0));
            }
        }
        return Optional.empty();
    }

    private String otherHost() {
        var host = root.getHost();
        if (!"localhost".equalsIgnoreCase(host)) {
            return "localhost";
        }
        var address = server.getSocketAddress().getAddress();
        return address instanceof Inet6Address ? "[::1]" : "127.0.0.1";
    }

    private ArchiveFetcher.Source.Remote remote(String path, String content, long maxBytes, Duration timeBound) {
        return new ArchiveFetcher.Source.Remote(root.resolve(path),
                digest(content.getBytes(StandardCharsets.UTF_8)), maxBytes, timeBound);
    }

    @Test
    @DisplayName("the origin's entry is sent, a host without one gets none, and no foreign entry is sent")
    void entryOfOriginIsSentAndOthersGetNone() throws Exception {
        var pathWithEntry = "/" + word();
        var contentWithEntry = word();
        routing.on("GET", pathWithEntry, Routing.response(200, contentWithEntry, Map.of()));
        var pathWithoutEntry = "/" + word();
        var contentWithoutEntry = word();
        routing.on("GET", pathWithoutEntry, Routing.response(200, contentWithoutEntry, Map.of()));
        var secret = word();
        var account = CredentialAccount.global("kit-" + word());
        SecretStore store = createMock(SecretStore.class);
        expect(store.get(account)).andReturn(Optional.of(secret));
        replay(store);
        var withEntry = new ArchiveFetcher(
                new SourceCredential(store, List.of(new SourceCredential.Entry(root, account))), sslContext);
        var withoutEntry = new ArchiveFetcher(SourceCredential.none(), sslContext);

        var first = withEntry.fetch(remote(pathWithEntry, contentWithEntry, 1024, Duration.ofSeconds(5)), destination);
        var firstRequest = server.takeRequest(2, TimeUnit.SECONDS);
        var second = withoutEntry.fetch(remote(pathWithoutEntry, contentWithoutEntry, 1024, Duration.ofSeconds(5)),
                destination);
        var secondRequest = server.takeRequest(2, TimeUnit.SECONDS);

        SecretStore otherStore = createMock(SecretStore.class);
        replay(otherStore);
        var foreignEntry = new ArchiveFetcher(
                new SourceCredential(otherStore,
                        List.of(new SourceCredential.Entry(URI.create("https://other.example/"), account))),
                sslContext);
        var thirdPath = "/" + word();
        var thirdContent = word();
        routing.on("GET", thirdPath, Routing.response(200, thirdContent, Map.of()));
        var third = foreignEntry.fetch(remote(thirdPath, thirdContent, 1024, Duration.ofSeconds(5)), destination);
        var thirdRequest = server.takeRequest(2, TimeUnit.SECONDS);

        assertAll("the credential follows the origin of its entry",
                () -> assertInstanceOf(ArchiveFetcher.Result.Fetched.class, first, "the first fetch succeeds"),
                () -> assertInstanceOf(ArchiveFetcher.Result.Fetched.class, second, "the second fetch succeeds"),
                () -> assertInstanceOf(ArchiveFetcher.Result.Fetched.class, third, "the third fetch succeeds"),
                () -> assertEquals(Optional.of("Bearer " + secret), header(firstRequest, "Authorization"),
                        "the entry's credential is sent to its host"),
                () -> assertTrue(header(secondRequest, "Authorization").isEmpty(),
                        "a host without an entry receives no credential"),
                () -> assertTrue(header(thirdRequest, "Authorization").isEmpty(),
                        "another origin's entry is never sent"));
        verify(store);
        verify(otherStore);
    }

    @Test
    @DisplayName("a cross-origin redirect drops the credential at the hop")
    void crossOriginRedirectStripsAuthorization() throws Exception {
        var fromPath = "/" + word();
        var toPath = "/" + word();
        var content = word();
        var otherRoot = URI.create("https://" + otherHost() + ":" + root.getPort() + "/");
        routing.on("GET", fromPath, Routing.response(302, "",
                Map.of("Location", otherRoot.resolve(toPath).toString())));
        routing.on("GET", toPath, Routing.response(200, content, Map.of()));
        var secret = word();
        var account = CredentialAccount.global("kit-" + word());
        SecretStore store = createMock(SecretStore.class);
        expect(store.get(account)).andReturn(Optional.of(secret));
        replay(store);
        var fetcher = new ArchiveFetcher(
                new SourceCredential(store, List.of(new SourceCredential.Entry(root, account))), sslContext);

        var result = fetcher.fetch(remote(fromPath, content, 1024, Duration.ofSeconds(5)), destination);

        var first = server.takeRequest(2, TimeUnit.SECONDS);
        var second = server.takeRequest(2, TimeUnit.SECONDS);
        assertAll("the credential is dropped at the cross-origin hop",
                () -> assertInstanceOf(ArchiveFetcher.Result.Fetched.class, result, "the redirected fetch succeeds"),
                () -> assertEquals(Optional.of("Bearer " + secret), header(first, "Authorization"),
                        "the first request carries the entry's credential"),
                () -> assertTrue(header(second, "Authorization").isEmpty(),
                        "the cross-origin hop carries no Authorization"),
                () -> assertEquals(toPath, second.getTarget(), "the redirect target is the source's path"),
                () -> assertEquals(
                        destination.resolve(digest(content.getBytes(StandardCharsets.UTF_8)) + ".archive"),
                        ((ArchiveFetcher.Result.Fetched) result).location(),
                        "the stored name is the digest, not the redirect's"),
                () -> assertFalse(Files.exists(destination.resolve(toPath.substring(1))),
                        "no file carries the redirect's last segment"));
        verify(store);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(SecretStoreException.Reason.class)
    @DisplayName("a failing credential store is its own outcome with the store's reason, and is logged")
    void failingStoreIsItsOwnOutcome(SecretStoreException.Reason reason) {
        var account = CredentialAccount.global("kit-" + word());
        var description = word();
        SecretStore store = createMock(SecretStore.class);
        expect(store.get(account)).andThrow(new SecretStoreException(reason, description));
        replay(store);
        var credential = new SourceCredential(store, List.of(new SourceCredential.Entry(root, account)));

        var lookup = credential.credentialFor(root);

        assertAll("a store that fails is not a host without an entry",
                () -> assertEquals(new SourceCredential.Lookup.StoreFailed(reason), lookup,
                        "the outcome carries the store's reason"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.KIT_CREDENTIAL_STORE_FAILED.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, reason.code()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        SourceCredential.originKey(root)));
        verify(store);
    }

    @Test
    @DisplayName("the matched control: an entry whose secret is absent from the store yields none")
    void absentSecretYieldsNone() {
        var account = CredentialAccount.global("kit-" + word());
        SecretStore store = createMock(SecretStore.class);
        expect(store.get(account)).andReturn(Optional.empty());
        replay(store);
        var credential = new SourceCredential(store, List.of(new SourceCredential.Entry(root, account)));

        var lookup = credential.credentialFor(root);

        assertAll("an absent entry is none and no failure",
                () -> assertEquals(new SourceCredential.Lookup.None(), lookup, "an absent secret yields none"),
                () -> assertEquals(new SourceCredential.Lookup.None(), SourceCredential.none().credentialFor(root),
                        "a source without entries yields none"),
                () -> LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, SourceCredential.class));
        verify(store);
    }

    @Test
    @DisplayName("a failing credential store refuses the fetch without a request and without the secret's place")
    void failingStoreRefusesTheFetch() {
        var path = "/" + word();
        var content = word();
        routing.on("GET", path, Routing.response(200, content, Map.of()));
        var account = CredentialAccount.global("kit-" + word());
        SecretStore store = createMock(SecretStore.class);
        expect(store.get(account)).andThrow(
                new SecretStoreException(SecretStoreException.Reason.LOCKED, word()));
        replay(store);
        var fetcher = new ArchiveFetcher(
                new SourceCredential(store, List.of(new SourceCredential.Entry(root, account))), sslContext);

        var result = fetcher.fetch(remote(path, content, 1024, Duration.ofSeconds(5)), destination);

        var refused = assertInstanceOf(ArchiveFetcher.Result.Refused.class, result, "the fetch is refused");
        assertAll("the fetch fails closed before anything is sent",
                () -> assertEquals(ArchiveFetchRefusal.UNREACHABLE, refused.refusal(),
                        "a failing store is refused unreachable"),
                // The reason code is the contract of the credential store's failure.
                () -> assertTrue(refused.detail().contains("credential_store_locked"),
                        "the detail names the store's reason code"),
                () -> assertEquals(0, routing.requests().size(), "the fixture server saw no request"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.KIT_CREDENTIAL_STORE_FAILED.resolveIdentifierString()));
        verify(store);
    }

    @Test
    @DisplayName("a found credential never prints its secret")
    void foundNeverPrintsItsSecret() {
        var secret = "S" + Generators.letterStrings(12, 16).next();

        var found = new SourceCredential.Lookup.Found(secret);

        assertAll("the outcome carries the secret and prints none",
                () -> assertEquals(secret, found.secret(), "the outcome carries the secret"),
                () -> assertFalse(found.toString().contains(secret), "the printed outcome hides the secret"));
    }

    @Test
    @DisplayName("duplicate origin entries are refused")
    void duplicateOriginEntriesRefused() {
        SecretStore store = createMock(SecretStore.class);
        replay(store);
        var account = CredentialAccount.global("kit-" + word());

        var duplicate = List.of(new SourceCredential.Entry(root, account),
                new SourceCredential.Entry(root, account));

        assertThrows(IllegalArgumentException.class, () -> new SourceCredential(store, duplicate),
                "Two entries for one origin are refused");
        verify(store);
    }

    @Test
    @DisplayName("a non-HTTP target resolves to no credential")
    void nonHttpTargetHasNoCredential() {
        SecretStore store = createMock(SecretStore.class);
        replay(store);
        var credential = new SourceCredential(store,
                List.of(new SourceCredential.Entry(root, CredentialAccount.global("kit-" + word()))));

        assertAll("a target without a scheme or a host has no origin",
                () -> assertEquals(new SourceCredential.Lookup.None(),
                        credential.credentialFor(URI.create("urn:example:" + word())),
                        "A non-HTTP target has no credential"),
                () -> assertEquals(new SourceCredential.Lookup.None(),
                        credential.credentialFor(URI.create("/" + word())),
                        "A relative target has no credential"));
        verify(store);
    }

    @Test
    @DisplayName("the origin rule matches scheme, host and effective port only")
    void originRuleMatchesExactOrigin() {
        var secret = word();
        var account = CredentialAccount.global("kit-" + word());
        SecretStore store = createMock(SecretStore.class);
        expect(store.get(account)).andReturn(Optional.of(secret));
        replay(store);
        var credential = new SourceCredential(store,
                List.of(new SourceCredential.Entry(URI.create("https://a.example"), account)));
        var nonOrigin = URI.create("https://a.example/org");
        var none = new SourceCredential.Lookup.None();

        assertAll("only the entry's exact origin resolves the credential",
                () -> assertEquals(new SourceCredential.Lookup.Found(secret),
                        credential.credentialFor(URI.create("https://A.EXAMPLE:443/x")),
                        "scheme, host and default port match"),
                () -> assertEquals(none, credential.credentialFor(URI.create("https://a.example:8443/x")),
                        "a different port is another origin"),
                () -> assertEquals(none, credential.credentialFor(URI.create("http://a.example/x")),
                        "cleartext is another origin"),
                () -> assertEquals(none, credential.credentialFor(URI.create("https://b.example/x")),
                        "another host is another origin"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SourceCredential.Entry(nonOrigin, account),
                        "An entry with a path is not an origin"));
        verify(store);
    }

    static Stream<Arguments> originsWithUserinfo() {
        // The shapes are the contract: userinfo before a host, before a registry name, on cleartext and with a path.
        return Stream.of(
                Arguments.of("an HTTPS origin", "https://%s:%s@source.example"),
                Arguments.of("a registry-based authority", "https://%s:%s@source_host"),
                Arguments.of("a cleartext origin", "http://%s:%s@source.example"),
                Arguments.of("an origin with a path", "https://%s:%s@source.example/org"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("originsWithUserinfo")
    @DisplayName("an origin with userinfo is refused with a message that names neither the user nor the password")
    void userinfoNeverReachesTheMessage(String shape, String template) {
        var user = "U" + Generators.letterStrings(12, 16).next();
        var password = "P" + Generators.letterStrings(12, 16).next();
        var origin = URI.create(template.formatted(user, password));
        var account = CredentialAccount.global("kit-" + word());

        var refusal = assertThrows(IllegalArgumentException.class, () -> new SourceCredential.Entry(origin, account),
                "An origin with userinfo is no credential origin");

        assertAll("the refusal names the scheme and the host only",
                () -> assertFalse(refusal.getMessage().contains(user), "the message does not name the user"),
                () -> assertFalse(refusal.getMessage().contains(password),
                        "the message does not name the password"),
                () -> assertTrue(refusal.getMessage().contains(origin.getScheme()),
                        "the message names the origin's scheme"));
    }
}
