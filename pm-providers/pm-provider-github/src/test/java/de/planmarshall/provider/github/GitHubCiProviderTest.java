/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.github;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.jspecify.annotations.Nullable;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import de.cuioss.test.mockwebserver.mockresponse.MockResponseConfig;
import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.provider.ci.CheckRuns;
import de.planmarshall.provider.ci.CodeSearch;
import de.planmarshall.provider.ci.GrantedTarget;
import de.planmarshall.provider.ci.Identity;
import de.planmarshall.provider.ci.Issue;
import de.planmarshall.provider.ci.IssueComment;
import de.planmarshall.provider.ci.IssueRef;
import de.planmarshall.provider.ci.MergeMethod;
import de.planmarshall.provider.ci.MergeOutcome;
import de.planmarshall.provider.ci.MergeRefusal;
import de.planmarshall.provider.ci.OrganisationRepositories;
import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.ci.PullRequestObservation;
import de.planmarshall.provider.ci.PullRequestRef;
import de.planmarshall.provider.ci.QueueMembership;
import de.planmarshall.provider.ci.RepositoryFile;
import de.planmarshall.provider.ci.RepositoryLabels;
import de.planmarshall.provider.ci.RepositoryRef;
import de.planmarshall.provider.ci.TokenKind;
import de.planmarshall.provider.ci.testing.generators.CiGenerators;
import de.planmarshall.provider.ci.testing.generators.PullRequestFixture;
import de.planmarshall.provider.ci.testing.generators.PullRequestObservationRows;
import de.planmarshall.provider.http.Endpoint;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Result;
import de.planmarshall.provider.http.TokenSource;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The GitHub CI provider against a mock GitHub API.
 * <p>
 * Contract literals, kept by design: the provider id {@code github} and the forge origin {@code https://github.com};
 * the repository {@code cuioss/pm} with the issue and pull-request numbers, because the paths of every static
 * {@code @MockResponseConfig} name them; the token prefixes {@code ghp_}, {@code github_pat_}, {@code ghs_} and
 * {@code ghu_}, from which the provider derives the token kind (PLAN-V2-62); the response bodies and headers of the
 * static configurations, which are recorded GitHub wire shapes with the expiry formats GitHub sends; the URL grammar
 * of the derived web URLs; the GraphQL and REST member names of the observation and of the branch rules, the merge
 * states, the {@code merge_queue} rule type and the {@code ghost} login of a deleted account; the state, outcome and
 * status names of the contract and of HTTP. The titles, bodies, branches, commits, paths, comment texts and fork owners
 * of the dynamic reads are generated.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("GitHubCiProvider")
class GitHubCiProviderTest {

    /** The forge origin the provider is bound to (contract: the github.com web origin). */
    private static final String WEB_ORIGIN = "https://github.com";
    /** The provider id (contract: the CI provider id of GitHub). */
    private static final String FORGE = "github";
    /** The owner of the repository the static mock paths name (contract: the PLAN-V2-62 fixture repository). */
    private static final String OWNER = "cuioss";
    /** The repository the static mock paths name (contract: the PLAN-V2-62 fixture repository). */
    private static final String NAME = "pm";
    /** A classic personal access token (contract: the {@code ghp_} prefix names the kind, PLAN-V2-62). */
    private static final String CLASSIC_TOKEN = "ghp_classic";
    /** A fine-grained personal access token (contract: the {@code github_pat_} prefix names the kind). */
    private static final String FINE_GRAINED_TOKEN = "github_pat_fine";
    /** A token whose prefix names no kind (contract: no known prefix). */
    private static final String OPAQUE_TOKEN = "opaque-token";
    /** An App installation token (contract: the {@code ghs_} prefix). */
    private static final String INSTALLATION_TOKEN = "ghs_installation";
    /** An App user access token (contract: the {@code ghu_} prefix). */
    private static final String USER_TOKEN = "ghu_operator";
    /** The App JWT the installation lookup carries; its value is opaque to the provider. */
    private static final String APP_JWT = "jwt";
    /** The prefix of an Authorization header carrying a token (contract: RFC 6750). */
    private static final String BEARER = "Bearer ";

    private static final RepositoryRef REPOSITORY = new RepositoryRef(FORGE, WEB_ORIGIN, OWNER, NAME);
    private static final PullRequestRef PULL_REQUEST = new PullRequestRef(REPOSITORY, 7);
    /** The repository reads of the GitHub REST API (contract: GitHub's URL grammar). */
    private static final String REPOSITORIES_PATH = "/repos";
    /** The repository read of {@link #REPOSITORY}, the permission read a test may prime. */
    private static final String REPOSITORY_PATH = REPOSITORIES_PATH + "/" + OWNER + "/" + NAME;
    /** The pull-request reads of {@link #PULL_REQUEST}, answered by {@link #getModuleDispatcher()}. */
    private static final String PULLS_PATH = REPOSITORY_PATH + "/pulls";
    /** The branch-rules read of the base branch (contract: GitHub's URL grammar). */
    private static final String RULES_PATH = REPOSITORY_PATH + "/rules/branches/";
    /** The GraphQL read of the observation (contract: GitHub's GraphQL path). */
    private static final String GRAPHQL_PATH = "/graphql";
    /** The issue reads of {@link #REPOSITORY}, answered by {@link #getModuleDispatcher()} when a test primed one. */
    private static final String ISSUES_PATH = REPOSITORY_PATH + "/issues/";

    private final List<HttpClient> clients = new CopyOnWriteArrayList<>();
    private final List<InstallationTokens> tokenMinters = new CopyOnWriteArrayList<>();
    private final List<GitHubCiProvider> closeableProviders = new CopyOnWriteArrayList<>();
    /** The answers of the granted reads a test primes, keyed by method and request target. */
    private final Routing granted = new Routing();
    private final ModuleDispatcherElement grantedElement =
            granted.dispatcher("/", HttpMethodMapper.GET, HttpMethodMapper.POST);
    private final AtomicReference<MockResponse> pullResponse = new AtomicReference<>();
    private final AtomicReference<MockResponse> filesResponse = new AtomicReference<>();
    private final AtomicReference<MockResponse> repositoryResponse = new AtomicReference<>();
    private final AtomicReference<MockResponse> issueResponse = new AtomicReference<>();
    private final AtomicReference<MockResponse> rulesResponse = new AtomicReference<>();
    private final AtomicReference<MockResponse> graphqlResponse = new AtomicReference<>();
    private final AtomicReference<MockResponse> mergeResponse = new AtomicReference<>();
    /** The sequential GraphQL answers a test needs beyond one; an empty queue falls back to the single answer. */
    private final List<MockResponse> graphqlQueue = new CopyOnWriteArrayList<>();

    /**
     * Answers the reads a test primes: the pull request, its changed files, the repository's permissions, an issue,
     * the base branch's rules and the GraphQL observation read. Their bodies carry generated titles, bodies, branches,
     * paths, logins and commit ids, which a static {@code @MockResponseConfig} cannot; the issue read is the guard of
     * {@code issueComment}, and the repository's permission read is answered only when a test primed it, so a test can
     * vary the permission between two reads. The base URL is the root of every path the dispatcher answers rather than
     * one of them, because a dispatcher whose base URL equals the path of a static configuration is refused as a
     * conflict; an unprimed path falls through to the static configurations.
     */
    ModuleDispatcherElement getModuleDispatcher() {
        return new ModuleDispatcherElement() {
            @Override
            public String getBaseUrl() {
                return "/";
            }

            @Override
            public Optional<MockResponse> handleGet(RecordedRequest request) {
                String path = request.getUrl().encodedPath();
                if (REPOSITORY_PATH.equals(path)) {
                    return Optional.ofNullable(repositoryResponse.get());
                }
                if (path.startsWith(RULES_PATH)) {
                    return Optional.ofNullable(rulesResponse.get());
                }
                if (path.startsWith(ISSUES_PATH)) {
                    return Optional.ofNullable(issueResponse.get());
                }
                if (path.startsWith(PULLS_PATH)) {
                    boolean files = path.endsWith("/files");
                    return Optional.ofNullable(files ? filesResponse.get() : pullResponse.get());
                }
                return grantedElement.handleGet(request);
            }

            @Override
            public Optional<MockResponse> handlePost(RecordedRequest request) {
                if (!GRAPHQL_PATH.equals(request.getUrl().encodedPath())) {
                    return grantedElement.handlePost(request);
                }
                return Optional.ofNullable(graphqlQueue.isEmpty() ? graphqlResponse.get() : graphqlQueue.removeFirst());
            }

            @Override
            public Optional<MockResponse> handlePut(RecordedRequest request) {
                return request.getUrl().encodedPath().endsWith("/merge")
                        ? Optional.ofNullable(mergeResponse.get()) : Optional.empty();
            }

            @Override
            public Set<HttpMethodMapper> supportedMethods() {
                return Set.of(HttpMethodMapper.GET, HttpMethodMapper.POST, HttpMethodMapper.PUT);
            }
        };
    }

    @AfterEach
    void closeClients() {
        closeableProviders.forEach(GitHubCiProvider::close);
        clients.forEach(HttpClient::close);
        tokenMinters.forEach(InstallationTokens::close);
    }

    private HttpClient http(URIBuilder uriBuilder, TokenSource tokens) {
        return http(uriBuilder.build().resolve("/"), tokens);
    }

    private HttpClient http(MockWebServer server, TokenSource tokens) {
        return http(URI.create("http://" + server.getHostName() + ":" + server.getPort() + "/"), tokens);
    }

    private HttpClient http(URI baseUri, TokenSource tokens) {
        HttpClient client = new HttpClient(HttpGenerators.endpointAt(baseUri).next(), tokens,
                InstallationTokens.HEADERS);
        clients.add(client);
        return client;
    }

    private GitHubCiProvider tokenProvider(MockWebServer server, String token) {
        TokenSource tokens = () -> Optional.of(token);
        HttpClient http = http(server, tokens);
        return GitHubCiProvider.forToken(WEB_ORIGIN, http, tokens);
    }

    private IssueRef issue(String origin, String forge, int number) {
        return new IssueRef(new RepositoryRef(forge, origin, OWNER, NAME), number);
    }

    /** @return a generated comment text */
    private static String comment() {
        return Generators.nonBlankStrings().next();
    }

    private GitHubCiProvider appProvider(MockWebServer server) {
        HttpClient readHttp = http(server, () -> Optional.of(INSTALLATION_TOKEN));
        HttpClient userHttp = http(server, () -> Optional.of(USER_TOKEN));
        GitHubClient appClient = new GitHubClient(http(server, () -> Optional.of(APP_JWT)),
                GitHubClient.GRAPHQL_PATH);
        return GitHubCiProvider.forApp(WEB_ORIGIN, readHttp, appClient, userHttp);
    }

    private GitHubCiProvider appProviderWithOrgTokens(URIBuilder uriBuilder, Instant now) {
        URI baseUri = uriBuilder.build().resolve("/");
        Endpoint endpoint = HttpGenerators.endpointAt(baseUri).next();
        HttpClient readHttp = http(uriBuilder, () -> Optional.of(INSTALLATION_TOKEN));
        HttpClient userHttp = http(uriBuilder, () -> Optional.of(USER_TOKEN));
        GitHubClient appClient = new GitHubClient(http(uriBuilder, () -> Optional.of(APP_JWT)),
                GitHubClient.GRAPHQL_PATH);
        var minter = new InstallationTokens(endpoint, "Iv23" + Generators.letterStrings(8, 12).next(),
                () -> TestKeys.PKCS8_PEM, _ -> {
                }, Clock.fixed(now, ZoneOffset.UTC));
        tokenMinters.add(minter);
        var created = GitHubCiProvider.forApp(WEB_ORIGIN, readHttp, appClient, userHttp, minter);
        closeableProviders.add(created);
        return created;
    }

    private static RecordedRequest firstRequest(List<RecordedRequest> requests, String method, String targetPrefix) {
        return requests.stream()
                .filter(request -> method.equals(request.getMethod())
                        && request.getTarget().startsWith(targetPrefix))
                .findFirst().orElseThrow();
    }

    private static String authorization(RecordedRequest request) {
        return request == null ? null : request.getHeaders().get("Authorization");
    }

    @Test
    @DisplayName("reads a personal access token identity with its scopes and expiry")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"octocat\",\"id\":583231}",
            headers = {"x-oauth-scopes=repo, read:org",
                    "github-authentication-token-expiration=2026-11-01 12:00:00 UTC"})
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true,\"pull\":true}}")
    void readsTokenIdentity(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);

        Result<Identity> result = provider.whoami(REPOSITORY);

        Identity identity = result.value();
        assertAll("the token identity",
                () -> assertEquals("octocat", identity.login(), "the login is read from the user"),
                () -> assertNull(identity.operatorLogin(), "a personal token has no operator login"),
                () -> assertEquals("octocat", operatorLogin(identity),
                        "the operator's login is the token's own login"),
                () -> assertEquals("583231", identity.userId(), "the provider user id is read"),
                () -> assertEquals(TokenKind.GITHUB_CLASSIC_PAT, identity.tokenKind(), "the token kind is a classic PAT"),
                () -> assertEquals(Map.of("push", "true", "pull", "true"), identity.permissions(),
                        "the repository permissions are read"),
                () -> assertEquals(List.of("repo", "read:org"), identity.scopes(), "the scopes are read from the header"),
                () -> assertEquals(Instant.parse("2026-11-01T12:00:00Z"), identity.expiresAt(),
                        "the expiry instant is read"));
    }

    @Test
    @DisplayName("names a fine-grained token from its prefix")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"octocat\",\"id\":1}")
    void namesFineGrainedToken(MockWebServer server) {
        var provider = tokenProvider(server, FINE_GRAINED_TOKEN);

        var identity = provider.whoami(null).value();

        assertAll("the fine-grained identity",
                () -> assertEquals(TokenKind.GITHUB_FINE_GRAINED_PAT, identity.tokenKind(), "the token kind is fine-grained"),
                () -> assertTrue(identity.permissions().isEmpty(), "no repository means no permissions"));
    }

    @Test
    @DisplayName("refuses a token whose prefix names no kind")
    void refusesUnknownPrefix(MockWebServer server) {
        var provider = tokenProvider(server, OPAQUE_TOKEN);

        var result = provider.whoami(REPOSITORY);

        assertAll("the unknown kind",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "the kind is not guessed"),
                () -> assertTrue(result.detail().contains("prefix"), "the detail names the prefix"));
    }

    @Test
    @DisplayName("refuses whoami without a credential")
    void refusesWithoutCredential(MockWebServer server) {
        var provider = GitHubCiProvider.forToken(WEB_ORIGIN, http(server, TokenSource.NONE), TokenSource.NONE);

        assertEquals(Result.Outcome.AUTH_FAILED, provider.whoami(REPOSITORY).outcome(),
                "a missing credential is an auth failure");
    }

    @Test
    @DisplayName("reads both identities of a GitHub App")
    @MockResponseConfig(path = "/app", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"slug\":\"plan-marshall\",\"id\":123}")
    @MockResponseConfig(path = "/users/plan-marshall%5Bbot%5D", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":456}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"operator\"}")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"admin\":false,\"push\":true}}")
    void readsAppIdentity(MockWebServer server) throws Exception {
        HttpClient readHttp = http(server, () -> Optional.of(INSTALLATION_TOKEN));
        HttpClient userHttp = http(server, () -> Optional.of(USER_TOKEN));
        GitHubClient appClient = new GitHubClient(http(server, () -> Optional.of(APP_JWT)),
                GitHubClient.GRAPHQL_PATH);
        var provider = GitHubCiProvider.forApp(WEB_ORIGIN, readHttp, appClient, userHttp);

        Identity identity = provider.whoami(REPOSITORY).value();
        var appRequest = server.takeRequest(5, TimeUnit.SECONDS);
        var botRequest = server.takeRequest(5, TimeUnit.SECONDS);
        var operatorRequest = server.takeRequest(5, TimeUnit.SECONDS);
        var permissionsRequest = server.takeRequest(5, TimeUnit.SECONDS);

        assertAll("the App identity",
                () -> assertEquals("plan-marshall[bot]", identity.login(), "the bot login is derived"),
                () -> assertEquals("456", identity.userId(), "the bot user id is read"),
                () -> assertEquals(TokenKind.GITHUB_APP, identity.tokenKind(), "the token kind is the App"),
                () -> assertEquals("operator", identity.operatorLogin(), "the operator login is read"),
                () -> assertEquals("operator", operatorLogin(identity),
                        "the operator's login is the App operator's login"),
                () -> assertEquals(Map.of("admin", "false", "push", "true"), identity.permissions(),
                        "the repository permissions are read"),
                () -> assertEquals(BEARER + APP_JWT, authorization(appRequest),
                        "the installation lookup carries the JWT"),
                () -> assertEquals(BEARER + INSTALLATION_TOKEN, authorization(botRequest),
                        "the bot read carries the installation token"),
                () -> assertEquals(BEARER + USER_TOKEN, authorization(operatorRequest),
                        "the operator read carries the user token"),
                () -> assertEquals(BEARER + INSTALLATION_TOKEN, authorization(permissionsRequest),
                        "the permission read carries the installation token"));
    }

    @Test
    @DisplayName("sends the installation token to read issue 5")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/5", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"title\":\"A title\",\"state\":\"open\","
                    + "\"html_url\":\"https://github.com/cuioss/pm/issues/5\"}")
    void readsIssueWithInstallationToken(MockWebServer server) throws Exception {
        var provider = appProvider(server);

        provider.issueView(issue(WEB_ORIGIN, FORGE, 5));
        var request = server.takeRequest(5, TimeUnit.SECONDS);

        assertEquals(BEARER + INSTALLATION_TOKEN, authorization(request),
                "the issue read carries the installation token");
    }

    @Test
    @DisplayName("reads one issue with its structured fields")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/5", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"title\":\"A title\",\"body\":\"A body\",\"state\":\"open\","
                    + "\"html_url\":\"https://github.com/cuioss/pm/issues/5\","
                    + "\"labels\":[{\"name\":\"bug\"},{\"name\":\"docs\"}],"
                    + "\"milestone\":{\"title\":\"M1\"},\"assignees\":[{\"login\":\"octocat\"}]}")
    void readsIssue(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);

        Result<Issue> result = provider.issueView(issue(WEB_ORIGIN, FORGE, 5));

        Issue read = result.value();
        assertAll("the issue fields",
                () -> assertEquals("A title", read.title(), "the issue title is read"),
                () -> assertEquals("A body", read.body(), "the issue body is read"),
                () -> assertEquals(List.of("bug", "docs"), read.labels(), "the issue labels are read"),
                () -> assertEquals("M1", read.milestone(), "the milestone is read"),
                () -> assertEquals(List.of("octocat"), read.assignees(), "the assignees are read"),
                () -> assertEquals("open", read.state(), "the issue state is read"),
                () -> assertEquals("https://github.com/cuioss/pm/issues/5", read.url(), "the issue web URL is read"));
    }

    @Test
    @DisplayName("treats a blank milestone title of issue 11 as no milestone")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/11", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"title\":\"An issue\",\"body\":\"\",\"state\":\"open\","
                    + "\"html_url\":\"https://github.com/cuioss/pm/issues/11\",\"milestone\":{\"title\":\" \"}}")
    void blankMilestoneIsNoMilestone(MockWebServer server) {
        Issue read = tokenProvider(server, CLASSIC_TOKEN)
                .issueView(issue(WEB_ORIGIN, FORGE, 11)).value();

        assertNull(read.milestone(), "a blank milestone title is no milestone");
    }

    @Test
    @DisplayName("reads an expiry header with a numeric offset +0000")
    @SuppressWarnings("java:S5976")
    // three wire forms; a static @MockResponseConfig cannot vary a parameter
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"octocat\",\"id\":1}",
            headers = {"github-authentication-token-expiration=2026-11-01 12:00:00 +0000"})
    void readsOffsetExpiryNumeric(MockWebServer server) {
        Identity identity = tokenProvider(server, CLASSIC_TOKEN).whoami(null).value();

        assertEquals(Instant.parse("2026-11-01T12:00:00Z"), identity.expiresAt(),
                "a numeric offset expiry is the same instant");
    }

    @Test
    @DisplayName("reads an expiry header with a colon offset +00:00")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"octocat\",\"id\":1}",
            headers = {"github-authentication-token-expiration=2026-11-01 12:00:00 +00:00"})
    void readsOffsetExpiryColon(MockWebServer server) {
        Identity identity = tokenProvider(server, CLASSIC_TOKEN).whoami(null).value();

        assertEquals(Instant.parse("2026-11-01T12:00:00Z"), identity.expiresAt(),
                "a colon offset expiry is the same instant");
    }

    @Test
    @DisplayName("reads an ISO expiry header with an offset")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"octocat\",\"id\":1}",
            headers = {"github-authentication-token-expiration=2026-11-01T14:00:00+02:00"})
    void readsIsoOffsetExpiry(MockWebServer server) {
        Identity identity = tokenProvider(server, CLASSIC_TOKEN).whoami(null).value();

        assertEquals(Instant.parse("2026-11-01T12:00:00Z"), identity.expiresAt(),
                "an ISO offset expiry is the same instant");
    }

    @Test
    @DisplayName("reads a T-separated expiry header with a numeric offset +0200")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"octocat\",\"id\":1}",
            headers = {"github-authentication-token-expiration=2026-11-01T14:00:00+0200"})
    void readsIsoNumericOffsetExpiry(MockWebServer server) {
        Identity identity = tokenProvider(server, CLASSIC_TOKEN).whoami(null).value();

        assertEquals(Instant.parse("2026-11-01T12:00:00Z"), identity.expiresAt(),
                "a T-separated numeric offset expiry is the same instant");
    }

    @Test
    @DisplayName("drops an offset expiry with an invalid day of month")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"octocat\",\"id\":1}",
            headers = {"github-authentication-token-expiration=2026-02-30 12:00:00 +0000"})
    void dropsInvalidOffsetExpiry(MockWebServer server) {
        Identity identity = tokenProvider(server, CLASSIC_TOKEN).whoami(null).value();

        assertNull(identity.expiresAt(), "an invalid day of month is no expiry");
    }

    @Test
    @DisplayName("answers a pull request number with a refusal")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/7", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"title\":\"A pull request\",\"state\":\"open\","
                    + "\"html_url\":\"https://github.com/cuioss/pm/pull/7\","
                    + "\"pull_request\":{\"url\":\"https://api.github.com/repos/cuioss/pm/pulls/7\"}}")
    void refusesPullRequest(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);

        var result = provider.issueView(issue(WEB_ORIGIN, FORGE, 7));

        assertAll("the pull request refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a pull request is refused"),
                () -> assertEquals("is a pull request", result.detail(), "the reason names the pull request"));
    }

    @Test
    @DisplayName("answers an anonymous read of a private issue with not found")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/9", method = HttpMethodMapper.GET, status = 404,
            stringContent = "{\"message\":\"Not Found\"}")
    void refusesAnonymousPrivateIssue(MockWebServer server) throws Exception {
        var provider = GitHubCiProvider.forToken(WEB_ORIGIN, http(server, TokenSource.NONE), TokenSource.NONE);

        var result = provider.issueView(issue(WEB_ORIGIN, FORGE, 9));
        var request = server.takeRequest(5, TimeUnit.SECONDS);

        assertAll("the anonymous issue 9 read",
                () -> assertNotNull(request, "an anonymous read sends one request"),
                () -> assertEquals(Result.Outcome.NOT_FOUND, result.outcome(),
                        "a private issue is not found without a credential"),
                () -> assertNull(authorization(request),
                        "an anonymous read sends no Authorization header"));
    }

    @Test
    @DisplayName("passes a rate limit through with its reset instant")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/5", method = HttpMethodMapper.GET, status = 403,
            stringContent = "{\"message\":\"API rate limit exceeded\"}",
            headers = {"x-ratelimit-remaining=0", "x-ratelimit-reset=1791194400"})
    void reportsRateLimit(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);

        var result = provider.issueView(issue(WEB_ORIGIN, FORGE, 5));

        assertAll("the rate limit",
                () -> assertEquals(Result.Outcome.RATE_LIMITED, result.outcome(), "the limit is an outcome"),
                () -> assertEquals(1791194400L, result.resetAt().getEpochSecond(),
                        "the reset instant is read"));
    }

    @Test
    @DisplayName("maps a forbidden and a missing issue")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/5", method = HttpMethodMapper.GET, status = 403,
            stringContent = "{\"message\":\"Forbidden\"}")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/6", method = HttpMethodMapper.GET, status = 404,
            stringContent = "{\"message\":\"Not Found\"}")
    void mapsRefusals(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);

        assertAll("the refused reads",
                () -> assertEquals(Result.Outcome.PERMISSION_DENIED,
                        provider.issueView(issue(WEB_ORIGIN, FORGE, 5)).outcome(),
                        "a 403 is a permission refusal"),
                () -> assertEquals(Result.Outcome.NOT_FOUND,
                        provider.issueView(issue(WEB_ORIGIN, FORGE, 6)).outcome(),
                        "a 404 reads as not found"));
    }

    @Test
    @DisplayName("answers a malformed issue body with failed, never an exception")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/5", method = HttpMethodMapper.GET, status = 200,
            stringContent = "this is not json")
    void refusesMalformedBody(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);

        var result = provider.issueView(issue(WEB_ORIGIN, FORGE, 5));

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a malformed body is a failure");
    }

    @Test
    @DisplayName("refuses an issue on another origin before sending")
    void refusesAnotherOrigin(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);

        var result = provider.issueView(issue("https://github.example.com", FORGE, 5));

        assertAll("the origin refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "another origin is refused"),
                () -> assertTrue(result.detail().contains("origin"), "the detail names the origin"));
    }

    @Test
    @DisplayName("refuses an issue of another forge before sending")
    void refusesAnotherForge(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);

        var result = provider.issueView(issue(WEB_ORIGIN, "forgejo", 5));

        assertAll("the forge refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "another forge is refused"),
                () -> assertTrue(result.detail().contains("forgejo"), "the detail names the forge"));
    }

    @Test
    @DisplayName("refuses a comment on issue 5 of another origin before sending")
    void refusesCommentOfAnotherOrigin(MockWebServer server) {
        var result = tokenProvider(server, CLASSIC_TOKEN)
                .issueComment(issue("https://github.example.com", FORGE, 5), comment());

        assertAll("the comment of another origin",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "a comment of another origin is refused"),
                () -> assertEquals(0, server.getRequestCount(),
                        "no request is sent for another origin"));
    }

    @Test
    @DisplayName("posts a comment and derives its URL")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/5/comments", method = HttpMethodMapper.POST, status = 201,
            stringContent = "{\"id\":9001}")
    void postsComment(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);
        issueResponse.set(issueBody(5, false));

        Result<IssueComment> result = provider.issueComment(issue(WEB_ORIGIN, FORGE, 5), comment());

        IssueComment comment = result.value();
        assertAll("the posted comment",
                () -> assertEquals("9001", comment.id(), "the comment id is read"),
                () -> assertEquals("https://github.com/cuioss/pm/issues/5#issuecomment-9001", comment.url(),
                        "the comment URL is derived"),
                () -> assertEquals(2, server.getRequestCount(), "the issue read precedes the post"));
    }

    @Test
    @DisplayName("refuses a comment on a pull-request number without posting (the pull_request member is the flag)")
    void refusesCommentOnPullRequest(MockWebServer server) throws Exception {
        var provider = tokenProvider(server, CLASSIC_TOKEN);
        var number = Generators.integers(1, 100_000).next();
        issueResponse.set(issueBody(number, true));

        var result = provider.issueComment(issue(WEB_ORIGIN, FORGE, number), comment());
        var request = server.takeRequest(5, TimeUnit.SECONDS);

        assertAll("the pull-request comment refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a pull-request number is refused"),
                () -> assertEquals("is a pull request", result.detail(), "the reason names the pull request"),
                () -> assertEquals("/repos/cuioss/pm/issues/" + number, request == null ? null : request.getTarget(),
                        "the issue named by the number is read before the refusal"),
                () -> assertEquals(1, server.getRequestCount(), "no comment is posted for a pull request"));
    }

    @Test
    @DisplayName("fails a guard read whose answer is not JSON before posting (the pull_request member is the flag)")
    void failsAGuardReadThatIsNotJson(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);
        var number = Generators.integers(1, 100_000).next();
        issueResponse.set(new MockResponse.Builder().code(200).addHeader("Content-Type", "application/json")
                .body("not json").build());

        var result = provider.issueComment(issue(WEB_ORIGIN, FORGE, number), comment());

        assertAll("the non-JSON guard read",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "a non-JSON answer fails the read"),
                () -> assertEquals("the issue response is not JSON", result.detail(), "the reason names the answer"),
                () -> assertEquals(1, server.getRequestCount(), "no comment is posted after a non-JSON answer"));
    }

    @Test
    @DisplayName("posts a comment on a plain issue whose answer has no title, state or URL (ADR provider-ci/011)")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/5/comments", method = HttpMethodMapper.POST, status = 201,
            stringContent = "{\"id\":9001}")
    void postsCommentOnIssueWithoutTitle(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);
        // a plain-issue answer without the members the full issue parse needs; "number" is GitHub's wire name
        issueResponse.set(json(200, Map.of("number", 5)));

        var result = provider.issueComment(issue(WEB_ORIGIN, FORGE, 5), comment());

        assertAll("the comment on a title-less issue",
                () -> assertEquals(Result.Outcome.OK, result.outcome(), "the comment is posted on the issue"),
                () -> assertEquals("9001", result.value().id(), "the posted comment id is read"),
                () -> assertEquals(2, server.getRequestCount(), "the guard read precedes the post"));
    }

    @ParameterizedTest(name = "a {0} of the guard read answers the issueView outcome")
    @CsvSource({"404, NOT_FOUND", "403, PERMISSION_DENIED", "429, RATE_LIMITED", "500, FAILED"})
    @DisplayName("propagates a failed guard read and sends no post (the status mapping is the contract)")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/7/comments", method = HttpMethodMapper.POST, status = 201,
            stringContent = "{\"id\":9001}")
    void propagatesFailedGuardRead(int status, Result.Outcome expected, MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);
        issueResponse.set(new MockResponse.Builder().code(status).addHeader("Content-Type", "application/json")
                .body("{\"message\":\"refused\"}").build());

        var result = provider.issueComment(issue(WEB_ORIGIN, FORGE, 7), comment());

        assertAll("the failed guard read",
                () -> assertEquals(expected, result.outcome(), "the read's outcome is propagated"),
                () -> assertEquals(1, server.getRequestCount(), "no post is sent after a failed read"));
    }

    @Test
    @DisplayName("maps a refused comment and refuses a blank body")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/5/comments", method = HttpMethodMapper.POST, status = 404,
            stringContent = "{\"message\":\"Not Found\"}")
    void refusesComment(MockWebServer server) {
        var provider = tokenProvider(server, CLASSIC_TOKEN);
        issueResponse.set(issueBody(5, false));

        assertAll("the comment refusals",
                () -> assertEquals(Result.Outcome.NOT_FOUND,
                        provider.issueComment(issue(WEB_ORIGIN, FORGE, 5), comment()).outcome(),
                        "a refused post is mapped"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.issueComment(issue(WEB_ORIGIN, FORGE, 5), " ").outcome(),
                        "a blank body is refused"));
    }

    @Test
    @DisplayName("maps a refused identity read and a body without a login")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 401,
            stringContent = "{\"message\":\"Bad credentials\"}")
    void mapsRefusedIdentity(MockWebServer server) {
        assertEquals(Result.Outcome.AUTH_FAILED, tokenProvider(server, CLASSIC_TOKEN).whoami(null).outcome(),
                "a refused user read is an auth failure");
    }

    @Test
    @DisplayName("answers a user body without a login with failed")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":1}")
    void refusesUserWithoutLogin(MockWebServer server) {
        assertEquals(Result.Outcome.FAILED, tokenProvider(server, CLASSIC_TOKEN).whoami(null).outcome(),
                "a user body without a login is a failure");
    }

    @Test
    @DisplayName("maps a refused repository permission read")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"octocat\",\"id\":1}")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 404,
            stringContent = "{\"message\":\"Not Found\"}")
    void mapsRefusedPermissions(MockWebServer server) {
        assertEquals(Result.Outcome.NOT_FOUND, tokenProvider(server, CLASSIC_TOKEN).whoami(REPOSITORY).outcome(),
                "a refused permission read is mapped");
    }

    @Test
    @DisplayName("reads an ISO expiry header and skips an unreadable one")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"octocat\",\"id\":1}",
            headers = {"x-oauth-scopes=repo, ,read:org",
                    "github-authentication-token-expiration=2026-11-01T12:00:00Z"})
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{}")
    void readsExpiryVariants(MockWebServer server) {
        Identity identity = tokenProvider(server, CLASSIC_TOKEN).whoami(REPOSITORY).value();

        assertAll("the header variants",
                () -> assertEquals(List.of("repo", "read:org"), identity.scopes(),
                        "the empty scope is dropped"),
                () -> assertEquals(Instant.parse("2026-11-01T12:00:00Z"), identity.expiresAt(),
                        "an ISO expiry header is read"),
                () -> assertTrue(identity.permissions().isEmpty(), "a body without permissions is empty"));
    }

    @Test
    @DisplayName("drops an expiry header it cannot parse")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"octocat\",\"id\":1}",
            headers = {"github-authentication-token-expiration=not-a-date"})
    void dropsUnreadableExpiry(MockWebServer server) {
        var identity = tokenProvider(server, CLASSIC_TOKEN).whoami(null).value();

        assertNull(identity.expiresAt(), "an unreadable expiry is dropped");
    }

    @Test
    @DisplayName("maps a refused App read")
    @MockResponseConfig(path = "/app", method = HttpMethodMapper.GET, status = 401,
            stringContent = "{\"message\":\"Bad credentials\"}")
    void mapsRefusedApp(MockWebServer server) {
        var provider = appProvider(server);

        assertEquals(Result.Outcome.AUTH_FAILED, provider.whoami(null).outcome(),
                "a refused App JWT is an auth failure");
    }

    @Test
    @DisplayName("maps a refused bot user read and a body without an id")
    @MockResponseConfig(path = "/app", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"slug\":\"plan-marshall\",\"id\":123}")
    @MockResponseConfig(path = "/users/plan-marshall%5Bbot%5D", method = HttpMethodMapper.GET, status = 404,
            stringContent = "{\"message\":\"Not Found\"}")
    void mapsRefusedBotUser(MockWebServer server) {
        assertEquals(Result.Outcome.NOT_FOUND, appProvider(server).whoami(null).outcome(),
                "a refused bot user read is mapped");
    }

    @Test
    @DisplayName("answers a bot user body without an id with failed")
    @MockResponseConfig(path = "/app", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"slug\":\"plan-marshall\",\"id\":123}")
    @MockResponseConfig(path = "/users/plan-marshall%5Bbot%5D", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{}")
    void refusesBotUserWithoutId(MockWebServer server) {
        assertEquals(Result.Outcome.FAILED, appProvider(server).whoami(null).outcome(),
                "a bot body without an id is a failure");
    }

    @Test
    @DisplayName("maps a refused operator read and a body without a login")
    @MockResponseConfig(path = "/app", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"slug\":\"plan-marshall\",\"id\":123}")
    @MockResponseConfig(path = "/users/plan-marshall%5Bbot%5D", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":456}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 401,
            stringContent = "{\"message\":\"Bad credentials\"}")
    void mapsRefusedOperator(MockWebServer server) {
        assertEquals(Result.Outcome.AUTH_FAILED, appProvider(server).whoami(null).outcome(),
                "a refused operator read is an auth failure");
    }

    @Test
    @DisplayName("answers an operator body without a login with failed")
    @MockResponseConfig(path = "/app", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"slug\":\"plan-marshall\",\"id\":123}")
    @MockResponseConfig(path = "/users/plan-marshall%5Bbot%5D", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":456}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{}")
    void refusesOperatorWithoutLogin(MockWebServer server) {
        assertEquals(Result.Outcome.FAILED, appProvider(server).whoami(null).outcome(),
                "an operator body without a login is a failure");
    }

    @Test
    @DisplayName("normalises the origin it is bound to")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"login\":\"octocat\",\"id\":1}")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{}")
    void normalisesOrigin(MockWebServer server) {
        HttpClient http = http(server, () -> Optional.of(CLASSIC_TOKEN));
        // the same origin in another spelling: upper-case host and a trailing slash
        var provider = GitHubCiProvider.forToken("https://GitHub.com/", http, () -> Optional.of(CLASSIC_TOKEN));

        var result = provider.whoami(REPOSITORY);

        assertEquals(Result.Outcome.OK, result.outcome(), "a normalised origin matches the reference");
    }

    @Test
    @DisplayName("refuses a whoami of another origin before sending")
    void refusesWhoamiOfAnotherOrigin(MockWebServer server) {
        // an origin other than the one the provider is bound to
        var other = new RepositoryRef(FORGE, "https://github.example.com", OWNER, NAME);

        var result = tokenProvider(server, CLASSIC_TOKEN).whoami(other);

        assertAll("the whoami of another origin",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "another origin is refused before sending"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for another origin"));
    }

    @Test
    @DisplayName("posts an App comment with the user access token")
    @MockResponseConfig(path = "/repos/cuioss/pm/issues/5/comments", method = HttpMethodMapper.POST, status = 201,
            stringContent = "{\"id\":9001}")
    void postsAppCommentWithUserToken(MockWebServer server) throws Exception {
        var provider = appProvider(server);
        issueResponse.set(issueBody(5, false));

        var result = provider.issueComment(issue(WEB_ORIGIN, FORGE, 5), comment());
        var readRequest = server.takeRequest(5, TimeUnit.SECONDS);
        var commentRequest = server.takeRequest(5, TimeUnit.SECONDS);

        assertAll("the App comment",
                () -> assertNotNull(readRequest, "the guard read reaches the server"),
                () -> assertNotNull(commentRequest, "the comment request reaches the server"),
                () -> assertTrue(result.isOk(), "the comment is posted"),
                () -> assertEquals(BEARER + USER_TOKEN, authorization(readRequest),
                        "the user access token reads the issue"),
                () -> assertEquals(BEARER + USER_TOKEN, authorization(commentRequest),
                        "the user access token authors the comment"));
    }

    /** @return a generated fork owner that never names the base of the pull request */
    private static String forkOwner() {
        return CiGenerators.forgeNames().next();
    }

    /** @return the body of a repository read with that push permission; the member names are GitHub's wire format */
    private static MockResponse permissions(boolean push) {
        return json(200, Map.of("permissions", Map.of("push", push, "pull", true)));
    }

    /**
     * The body of {@code GET repos/{owner}/{repo}/pulls/{n}}; the member names are GitHub's wire format.
     *
     * @param headOwner the owner of the head repository, {@code null} for a deleted head repository
     */
    private static Map<String, Object> pullBody(PullRequestFixture fixture, String state, boolean merged,
            @Nullable String headOwner, boolean maintainerCanModify, int changedFiles) {
        return pullBody(fixture, state, merged, headOwner, NAME, maintainerCanModify, changedFiles);
    }

    /**
     * The same body with the head repository named by owner and name, and the changed-file count as the JSON value a
     * test puts on the wire, which is a number for GitHub and anything for a malformed response.
     */
    private static Map<String, Object> pullBody(PullRequestFixture fixture, String state, boolean merged,
            @Nullable String headOwner, String headName, boolean maintainerCanModify, Object changedFiles) {
        var head = new LinkedHashMap<String, Object>();
        head.put("ref", fixture.headBranch());
        head.put("sha", fixture.headSha());
        head.put("repo", headOwner == null ? null
                : Map.of("name", headName, "owner", Map.of("login", headOwner)));
        var body = new LinkedHashMap<String, Object>();
        body.put("state", state);
        body.put("merged", merged);
        body.put("title", fixture.title());
        body.put("body", fixture.body());
        body.put("user", Map.of("login", fixture.author()));
        body.put("base", Map.of("ref", fixture.baseBranch(), "repo", Map.of("full_name", OWNER + "/" + NAME)));
        body.put("head", head);
        body.put("maintainer_can_modify", maintainerCanModify);
        body.put("changed_files", changedFiles);
        // the GraphQL node id an enqueue needs, as GitHub's REST pull-request payload carries it; distinct from the head
        body.put("node_id", "PR_" + fixture.headSha());
        return body;
    }

    private static List<Map<String, Object>> filesBody(List<String> paths) {
        return paths.stream().<Map<String, Object>>map(path -> Map.of("filename", path)).toList();
    }

    private static MockResponse json(int status, Object body) {
        return new MockResponse.Builder().code(status).addHeader("Content-Type", "application/json")
                .body(Json.write(body)).build();
    }

    /**
     * The body of {@code GET repos/{owner}/{repo}/issues/{n}}; the member names are GitHub's wire format and the
     * {@code pull_request} member is the flag the guard reads.
     */
    private static MockResponse issueBody(int number, boolean pullRequest) {
        var body = new LinkedHashMap<String, Object>();
        body.put("title", "An issue");
        body.put("state", "open");
        body.put("html_url", "https://github.com/" + OWNER + "/" + NAME + "/issues/" + number);
        if (pullRequest) {
            body.put("pull_request", Map.of("url", "https://api.github.com/repos/" + OWNER + "/" + NAME
                    + "/pulls/" + number));
        }
        return json(200, body);
    }

    private void prime(PullRequestFixture fixture, Map<String, Object> pull) {
        pullResponse.set(json(200, pull));
        filesResponse.set(json(200, filesBody(fixture.paths())));
    }

    private void primeOpen(PullRequestFixture fixture, @Nullable String headOwner, boolean maintainerCanModify) {
        prime(fixture, pullBody(fixture, "open", false, headOwner, maintainerCanModify, fixture.paths().size()));
    }

    @Test
    @DisplayName("prView reads an open pull request of the base repository as writable")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true,\"pull\":true}}")
    void readsOpenPullRequest(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, OWNER, false);

        Result<PullRequest> result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        PullRequest read = result.value();
        assertAll("the open pull request",
                () -> assertEquals(PullRequest.State.OPEN, read.state(), "an open pull request is OPEN"),
                () -> assertEquals(fixture.author(), read.author(), "the author login is read from the user"),
                () -> assertEquals(fixture.title(), read.title(), "the title is read unchanged"),
                () -> assertEquals(fixture.body(), read.body(), "the body is read unchanged"),
                () -> assertEquals(fixture.baseBranch(), read.baseBranch(), "the base branch is read"),
                () -> assertEquals(fixture.headBranch(), read.headBranch(), "the head branch is read"),
                () -> assertEquals(fixture.headSha(), read.headSha(), "the head commit is read"),
                () -> assertEquals(Optional.of(REPOSITORY), read.headRepository(),
                        "the head repository is the base repository"),
                () -> assertTrue(read.headWritable(), "a pushable base-repository head is writable"),
                () -> assertEquals(fixture.paths(), read.changedPaths(), "the changed paths keep their order"),
                () -> assertEquals(PullRequest.PathCompleteness.COMPLETE, read.pathCompleteness(),
                        "a full list of every changed file is COMPLETE"));
    }

    @ParameterizedTest(name = "state {0} with merged {1} is {2}")
    @DisplayName("prView returns every state as a value, never as a failure")
    @CsvSource({"open, false, OPEN", "closed, false, CLOSED", "closed, true, MERGED"})
    // the state names are GitHub's wire format and the contract's enum constants
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true}}")
    void mapsStates(String state, boolean merged, PullRequest.State expected, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, state, merged, "cuioss", false, fixture.paths().size()));

        Result<PullRequest> result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertAll("the state " + state,
                () -> assertEquals(Result.Outcome.OK, result.outcome(), "a non-open pull request is OK"),
                () -> assertEquals(expected, result.value().state(),
                        "the state is mapped from state and merged"));
    }

    @Test
    @DisplayName("prView reads a fork head with maintainer edits but no push on the base as not writable, "
            + "and the same fork with push as writable")
    void forkWithoutPushIsNotWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        String owner = forkOwner();
        primeOpen(fixture, owner, true);
        repositoryResponse.set(permissions(false));

        PullRequest withoutPush = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();
        repositoryResponse.set(permissions(true));
        PullRequest withPush = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();

        assertAll("the fork without and with push",
                () -> assertFalse(withoutPush.headWritable(), "a fork without push on the base is not writable"),
                () -> assertTrue(withPush.headWritable(), "the same fork with push on the base is writable"),
                () -> assertEquals(Optional.of(new RepositoryRef(FORGE, WEB_ORIGIN, owner, NAME)),
                        withoutPush.headRepository(), "the head repository is the fork"));
    }

    @Test
    @DisplayName("prView reads a fork head with maintainer edits and push on the base as writable")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true}}")
    void forkWithMaintainerEditsAndPushIsWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, forkOwner(), true);

        PullRequest read = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();

        assertTrue(read.headWritable(), "maintainer edits and push on the base: writable");
    }

    @Test
    @DisplayName("prView reads a fork head without maintainer edits as not writable, without a permission read")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true}}")
    void forkWithoutMaintainerEditsIsNotWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, forkOwner(), false);

        PullRequest read = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();

        assertAll("the fork without maintainer edits",
                () -> assertFalse(read.headWritable(), "a fork without maintainer edits is not writable"),
                () -> assertEquals(2, server.getRequestCount(), "no permission read is sent for the fork"));
    }

    @Test
    @DisplayName("prView reads a deleted head repository as absent and not writable")
    void deletedHeadRepositoryIsNotWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, null, true);

        PullRequest read = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();

        assertAll("the deleted head repository",
                () -> assertTrue(read.headRepository().isEmpty(), "a deleted head repository is absent"),
                () -> assertFalse(read.headWritable(), "a deleted head repository is not writable"),
                () -> assertEquals(2, server.getRequestCount(), "no permission read is sent without a head"));
    }

    @Test
    @DisplayName("prView reads a head as not writable when the permission member is absent")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"pull\":true}}")
    void absentPushMemberIsNotWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, OWNER, false);

        PullRequest read = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();

        assertFalse(read.headWritable(), "an absent push member reads as not writable");
    }

    @Test
    @DisplayName("prView reports a changed-file list cut by the page cap as PAGE_CAP")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true}}")
    void reportsPageCap(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, OWNER, false);
        String next = "http://" + server.getHostName() + ":" + server.getPort() + PULLS_PATH
                + "/7/files?per_page=100&page=2";
        filesResponse.set(new MockResponse.Builder().code(200).addHeader("Content-Type", "application/json")
                .addHeader("Link", "<" + next + ">; rel=\"next\"").body(Json.write(filesBody(fixture.paths())))
                .build());

        PullRequest read = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();

        assertAll("the capped list",
                () -> assertEquals(PullRequest.PathCompleteness.PAGE_CAP, read.pathCompleteness(),
                        "a list cut by the page cap is PAGE_CAP"),
                () -> assertEquals(GitHubClient.MAX_FILE_PAGES * fixture.paths().size(),
                        read.changedPaths().size(), "every page up to the cap is kept"));
    }

    @Test
    @DisplayName("prView reports a complete list shorter than changed_files as PROVIDER_RESULT_CAP")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true}}")
    void reportsProviderResultCap(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        // One more than the listed count is the lowest cap case the provider reports.
        int changedFiles = fixture.paths().size() + 1;
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, changedFiles));

        PullRequest read = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();

        assertAll("the provider-capped list",
                () -> assertEquals(PullRequest.PathCompleteness.PROVIDER_RESULT_CAP, read.pathCompleteness(),
                        "a short complete list is PROVIDER_RESULT_CAP"),
                () -> assertEquals(fixture.paths(), read.changedPaths(), "the listed paths are kept"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {".github/workflows/build.yml", "sub/CLAUDE.md"})
    @DisplayName("prView names a renamed file with its new and its old path, and counts it as one file")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true}}")
    void readsBothPathsOfARename(String oldPath, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        // filename, previous_filename and status are the members GitHub answers a renamed file with
        var files = json(200, List.of(
                Map.of("filename", "docs/moved.txt", "previous_filename", oldPath, "status", "renamed"),
                Map.of("filename", "src/Main.java", "status", "modified")));
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, 2));
        filesResponse.set(files);
        PullRequest whole = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, 3));
        filesResponse.set(files);
        PullRequest cut = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();

        assertAll("the renamed file",
                () -> assertEquals(List.of("docs/moved.txt", oldPath, "src/Main.java"), whole.changedPaths(),
                        "both paths of the rename are named"),
                () -> assertEquals(PullRequest.PathCompleteness.COMPLETE, whole.pathCompleteness(),
                        "two of two files are the whole list"),
                () -> assertEquals(PullRequest.PathCompleteness.PROVIDER_RESULT_CAP, cut.pathCompleteness(),
                        "a second path stands for no missing file"));
    }

    @Test
    @DisplayName("prView keeps a file name of white space alone, which git allows")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true}}")
    void blankFileNames(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, 2));
        filesResponse.set(json(200, List.of(Map.of("filename", "docs/moved.txt", "status", "renamed",
                "previous_filename", " "), Map.of("filename", "\t", "status", "added"))));

        var read = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertAll("the blank names",
                () -> assertEquals(Result.Outcome.OK, read.outcome(), "the list should be read"),
                () -> assertEquals(List.of("docs/moved.txt", " ", "\t"), read.value().changedPaths(),
                        "every path should be named"),
                () -> assertEquals(PullRequest.PathCompleteness.COMPLETE, read.value().pathCompleteness(),
                        "the list should be the whole one"));
    }

    @Test
    @DisplayName("prView never takes a list with a rename that names no old path for the whole one")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true}}")
    void renameWithoutOldPath(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, 1));
        filesResponse.set(json(200, List.of(Map.of("filename", "docs/moved.txt", "status", "renamed"))));

        PullRequest read = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();

        assertEquals(PullRequest.PathCompleteness.PROVIDER_RESULT_CAP, read.pathCompleteness(),
                "the old path is missing from the list");
    }

    @ParameterizedTest(name = "HTTP {0} is {1}")
    @DisplayName("prView maps a refused pull-request read by its status")
    @CsvSource({"404, NOT_FOUND", "403, PERMISSION_DENIED", "500, FAILED"})
    // the statuses and outcome names are the HTTP and contract vocabulary
    void mapsRefusedRead(int status, Result.Outcome expected, MockWebServer server) {
        pullResponse.set(json(status, Map.of("message", Generators.letterStrings(5, 20).next())));

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertAll("the refused read",
                () -> assertEquals(expected, result.outcome(), "the status is mapped to its outcome"),
                () -> assertEquals(1, server.getRequestCount(), "nothing is read after a refused read"));
    }

    @Test
    @DisplayName("prView passes a rate limit through with its reset instant")
    void reportsPullRequestRateLimit(MockWebServer server) {
        long reset = Generators.longs(1_800_000_000L, 1_900_000_000L).next();
        // the rate-limit header names are GitHub's wire format
        pullResponse.set(new MockResponse.Builder().code(403).addHeader("x-ratelimit-remaining", "0")
                .addHeader("x-ratelimit-reset", String.valueOf(reset))
                .body("{\"message\":\"API rate limit exceeded\"}").build());

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertAll("the rate limit",
                () -> assertEquals(Result.Outcome.RATE_LIMITED, result.outcome(), "the limit is an outcome"),
                () -> assertEquals(reset, result.resetAt().getEpochSecond(),
                        "the reset instant is read from the header"));
    }

    @ParameterizedTest
    @DisplayName("prView answers a malformed pull-request body with FAILED, never an exception")
    @ValueSource(strings = {"this is not json", "{}", "{\"state\":\"open\",\"title\":\"A title\"}",
            "{\"state\":\"draft\",\"title\":\"A title\",\"base\":{\"ref\":\"main\"},"
                    + "\"head\":{\"ref\":\"topic\",\"sha\":\"abc\"},\"changed_files\":1}"})
    // recorded-shape fixtures of an unusable pull-request body
    void refusesMalformedPullRequest(String body, MockWebServer server) {
        pullResponse.set(new MockResponse.Builder().code(200).body(body).build());

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a malformed body is a failure");
    }

    @Test
    @DisplayName("prView answers a changed-files page that is no JSON array with FAILED")
    void refusesMalformedFiles(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, OWNER, false);
        filesResponse.set(json(200, Map.of("filename", fixture.paths().getFirst())));

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a files page without an array fails");
    }

    @Test
    @DisplayName("prView answers a changed-files entry without a filename with FAILED, not PROVIDER_RESULT_CAP")
    void refusesFilesEntryWithoutFilename(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, fixture.paths().size() + 1));
        var entries = new ArrayList<Object>(filesBody(fixture.paths()));
        entries.add(Generators.integers(1, fixture.paths().size()).next(),
                Map.of("status", Generators.letterStrings(3, 10).next()));
        filesResponse.set(json(200, entries));

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertAll("the entry without a filename",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(),
                        "an entry without a filename is a failure"),
                // the reason text is the contract of the failure
                () -> assertTrue(result.detail().contains("a changed-files entry carries no usable filename"),
                        "the reason names the entry without a filename"),
                () -> assertEquals(2, server.getRequestCount(), "no permission read follows the failed read"));
    }

    @Test
    @DisplayName("prView maps a refused changed-files read")
    void mapsRefusedFiles(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, OWNER, false);
        filesResponse.set(json(403, Map.of("message", Generators.letterStrings(5, 20).next())));

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertEquals(Result.Outcome.PERMISSION_DENIED, result.outcome(), "a refused files read is mapped");
    }

    @Test
    @DisplayName("prView maps a refused permission read")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 401,
            stringContent = "{\"message\":\"Bad credentials\"}")
    void mapsRefusedPermissionRead(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, OWNER, false);

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertEquals(Result.Outcome.AUTH_FAILED, result.outcome(), "a refused permission read is mapped");
    }

    @Test
    @DisplayName("prView reads a head as not writable when the App's user token gets 404 on the permission read")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 404,
            stringContent = "{\"message\":\"Not Found\"}")
    void notFoundPermissionReadIsNotWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, OWNER, false);

        var result = appProvider(server).prView(PULL_REQUEST);

        PullRequest read = result.value();
        assertAll("the pull request with a hidden repository",
                () -> assertEquals(Result.Outcome.OK, result.outcome(), "a 404 permission read is no failure"),
                () -> assertFalse(read.headWritable(), "a hidden repository is not writable"),
                () -> assertEquals(PullRequest.State.OPEN, read.state(), "the state of the pull request is kept"),
                () -> assertEquals(fixture.paths(), read.changedPaths(), "the changed paths are kept"),
                () -> assertEquals(Optional.of(REPOSITORY), read.headRepository(), "the head repository is kept"));
    }

    @Test
    @DisplayName("prView reads a fork head as not writable when the permission read of the base is 404")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 404,
            stringContent = "{\"message\":\"Not Found\"}")
    void notFoundBasePermissionReadIsNotWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, forkOwner(), true);

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertAll("the fork with a hidden base",
                () -> assertEquals(Result.Outcome.OK, result.outcome(), "a 404 permission read is no failure"),
                () -> assertFalse(result.value().headWritable(),
                        "a hidden base repository is not writable"));
    }

    @Test
    @DisplayName("prView answers a 404 of the changed files of a read pull request with FAILED, not NOT_FOUND")
    void notFoundFilesAreFailed(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        String remote = Generators.letterStrings(12, 30).next();
        primeOpen(fixture, OWNER, false);
        filesResponse.set(json(404, Map.of("message", remote)));

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertAll("the missing files",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(),
                        "an existing pull request is never not found"),
                () -> assertFalse(result.detail().contains(remote), "the reason carries no remote text"),
                () -> assertTrue(result.detail().contains("changed-files"), "the reason names the files read"),
                () -> assertEquals(2, server.getRequestCount(), "no permission read follows the failed files read"));
    }

    @ParameterizedTest(name = "head repository {0}/{1}")
    @DisplayName("prView refuses a head repository that is no plain path segment with FAILED")
    @CsvSource({"'..', pm", "'fork/evil', pm", "cuioss, '..'", "cuioss, 'pm/../x'", "'ow ner', pm"})
    // path-traversal, separator and blank values are the adversarial contract of a plain path segment
    void refusesHeadRepositoryThatIsNoSegment(String owner, String name, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, owner, name, true, fixture.paths().size()));

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertAll("the refused head repository",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "a non-segment head is a failure"),
                () -> assertTrue(result.detail().contains("head repository"), "the reason names the head"),
                () -> assertEquals(2, server.getRequestCount(),
                        "no request is built from the remote head names"));
    }

    @ParameterizedTest(name = "changed_files {0}")
    @DisplayName("prView answers a negative or non-numeric changed_files with FAILED")
    @ValueSource(strings = {"-1", "many", "1.5", "99999999999"})
    // values GitHub never sends: below zero, no number, a fraction and a count beyond the int range
    void refusesUnusableChangedFileCount(String count, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, "cuioss", "pm", false, count));

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertAll("the unusable count",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "an unusable count is a failure"),
                () -> assertEquals(1, server.getRequestCount(), "nothing is read after the failed pull request"));
    }

    @ParameterizedTest(name = "{0} on {1}")
    @DisplayName("prView refuses a pull request of another origin or forge before sending")
    @CsvSource({"github, https://github.example.com", "forgejo, https://github.com",
            "gitlab, https://gitlab.com"})
    // the forge ids and origins are the contract's provider ids and web origins
    void refusesForeignPullRequest(String forge, String origin, MockWebServer server) {
        var foreign = new PullRequestRef(new RepositoryRef(forge, origin, OWNER, NAME), PULL_REQUEST.number());

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(foreign);

        assertAll("the foreign pull request",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a foreign pull request is refused"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for it"));
    }

    @Test
    @DisplayName("prView of an App reads the push fact with the user access token")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true}}")
    void readsAppPermissionWithUserToken(MockWebServer server) throws Exception {
        var fixture = CiGenerators.pullRequests().next();
        primeOpen(fixture, OWNER, false);

        var result = appProvider(server).prView(PULL_REQUEST);
        var pullRequest = server.takeRequest(5, TimeUnit.SECONDS);
        var files = server.takeRequest(5, TimeUnit.SECONDS);
        var permission = server.takeRequest(5, TimeUnit.SECONDS);

        assertAll("the App pull-request read",
                () -> assertTrue(result.value().headWritable(), "the user may push to the head"),
                () -> assertEquals(BEARER + INSTALLATION_TOKEN, authorization(pullRequest),
                        "the pull request is read with the installation"),
                () -> assertEquals(BEARER + INSTALLATION_TOKEN, authorization(files),
                        "the files are read with the installation token"),
                () -> assertEquals(BEARER + USER_TOKEN, authorization(permission),
                        "the push fact is read with the user token"));
    }

    @Test
    @DisplayName("has the CI provider id")
    void hasProviderId(MockWebServer server) {
        assertEquals(FORGE, tokenProvider(server, CLASSIC_TOKEN).id(), "the provider id is github");
    }

    /** The documented rule of the operator's login: {@code operatorLogin} where set, the credential's login otherwise. */
    private static String operatorLogin(Identity identity) {
        return identity.operatorLogin() == null ? identity.login() : identity.operatorLogin();
    }

    /**
     * Primes the GraphQL observation answer; the member names are GitHub's GraphQL wire format.
     *
     * @param mergeStateStatus GitHub's merge state, {@code null} for an answer without one
     * @param inQueue          whether the answer carries a merge-queue entry
     * @param mergeCommitSha   the merge commit, {@code null} for an unmerged pull request
     */
    private void primeObservation(String state, String baseBranch, String headSha,
            @Nullable String mergeStateStatus, boolean inQueue, @Nullable String mergeCommitSha) {
        primeObservation(state, baseBranch, headSha, mergeStateStatus, inQueue, mergeCommitSha, null, null);
    }

    /**
     * Primes the GraphQL observation answer with the refusal-reading members; {@code null} omits that member.
     */
    private void primeObservation(String state, String baseBranch, String headSha,
            @Nullable String mergeStateStatus, boolean inQueue, @Nullable String mergeCommitSha,
            @Nullable String reviewDecision, @Nullable String rollupState) {
        var pullRequest = new LinkedHashMap<String, Object>();
        pullRequest.put("state", state);
        pullRequest.put("baseRefName", baseBranch);
        pullRequest.put("headRefOid", headSha);
        pullRequest.put("mergeStateStatus", mergeStateStatus);
        if (reviewDecision != null) {
            pullRequest.put("reviewDecision", reviewDecision);
        }
        if (rollupState != null) {
            pullRequest.put("commits", Map.of("nodes", List.of(Map.of("commit",
                    Map.of("statusCheckRollup", Map.of("state", rollupState))))));
        }
        pullRequest.put("mergeQueueEntry", inQueue ? Map.of("state", "QUEUED") : null);
        pullRequest.put("mergeCommit", mergeCommitSha == null ? null : Map.of("oid", mergeCommitSha));
        graphqlResponse.set(
                json(200, Map.of("data", Map.of("repository", Map.of("pullRequest", pullRequest)))));
    }

    @Test
    @DisplayName("prObserve ignores the refusal-reading members of the observation")
    void observesWithRefusalMembersPresent(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeObservation("OPEN", fixture.baseBranch(), fixture.headSha(), "BLOCKED", false, null,
                "REVIEW_REQUIRED", "PENDING");
        rulesResponse.set(json(200, List.of()));

        var observation = tokenProvider(server, CLASSIC_TOKEN).prObserve(PULL_REQUEST).value();

        assertAll("the observation with refusal members",
                () -> assertEquals(PullRequest.State.OPEN, observation.prState(), "the state is still observed"),
                () -> assertEquals(fixture.baseBranch(), observation.baseBranch(), "the base is still observed"),
                () -> assertEquals(fixture.headSha(), observation.headSha(), "the head is still observed"),
                () -> assertNull(observation.behind(), "BLOCKED still says nothing about ancestry"),
                () -> assertEquals(PullRequestObservation.QueueState.NOT_QUEUED, observation.queueState(),
                        "the queue state is unchanged by the new members"),
                () -> assertEquals(Boolean.FALSE, observation.mergeQueueRequired(),
                        "the queue requirement is unchanged by the new members"),
                () -> assertTrue(observation.mergeCommit().isEmpty(), "the merge commit is still absent"));
    }

    @Test
    @DisplayName("prObserve reports a missing merge state as an unspecified behind value")
    void observesWithMissingMergeStateStatus(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeObservation("OPEN", fixture.baseBranch(), fixture.headSha(), null, false, null);
        rulesResponse.set(json(200, List.of()));

        var observation = tokenProvider(server, CLASSIC_TOKEN).prObserve(PULL_REQUEST).value();

        assertAll("the missing merge state",
                () -> assertEquals(PullRequest.State.OPEN, observation.prState(), "the state is still observed"),
                () -> assertEquals(fixture.headSha(), observation.headSha(), "the head is still observed"),
                () -> assertNull(observation.behind(), "a missing merge state says nothing about ancestry"));
    }

    @Test
    @DisplayName("prObserve reads an open pull request neither behind nor queued")
    void observesOpenPullRequest(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeObservation("OPEN", fixture.baseBranch(), fixture.headSha(), "CLEAN", false, null);
        rulesResponse.set(json(200, List.of()));
        Instant before = Instant.now();

        Result<PullRequestObservation> result = tokenProvider(server, CLASSIC_TOKEN).prObserve(PULL_REQUEST);

        Instant after = Instant.now();
        PullRequestObservation observation = result.value();
        assertAll("the observation",
                () -> assertEquals(Result.Outcome.OK, result.outcome(), "the observation is a value"),
                () -> assertEquals(PullRequest.State.OPEN, observation.prState(), "an open pull request is OPEN"),
                () -> assertEquals(fixture.baseBranch(), observation.baseBranch(), "the base branch is read"),
                () -> assertEquals(fixture.headSha(), observation.headSha(), "the head commit is read"),
                () -> assertEquals(PullRequestObservation.QueueState.NOT_QUEUED, observation.queueState(),
                        "no entry on an unqueued base is NOT_QUEUED"),
                () -> assertEquals(Boolean.FALSE, observation.behind(), "a clean merge state is not behind"),
                () -> assertEquals(Boolean.FALSE, observation.mergeQueueRequired(), "the rules carry no queue rule"),
                () -> assertTrue(observation.mergeCommit().isEmpty(), "an unmerged pull request has no merge commit"),
                () -> assertFalse(observation.observedAt().isBefore(before), "the read is stamped after it began"),
                () -> assertFalse(observation.observedAt().isAfter(after), "the read is stamped before it ended"));
    }

    @ParameterizedTest(name = "mergeStateStatus {0} is behind {1}")
    @DisplayName("prObserve maps GitHub's merge state to the three-valued behind")
    @CsvSource({"BEHIND, true", "DIRTY, true", "CLEAN, false", "HAS_HOOKS, false", "BLOCKED, null", "DRAFT, null", "UNKNOWN, null"})
    // the merge-state names are GitHub's GraphQL wire format; null is the contract's answered absence
    void mapsBehindThreeValued(String mergeStateStatus, String expected, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeObservation("OPEN", fixture.baseBranch(), fixture.headSha(), mergeStateStatus, false, null);
        rulesResponse.set(json(200, List.of()));

        var observation = tokenProvider(server, CLASSIC_TOKEN).prObserve(PULL_REQUEST).value();

        assertEquals(expected, String.valueOf(observation.behind()), "the merge state maps the behind value");
    }

    @ParameterizedTest(name = "state {0}")
    @DisplayName("prObserve maps every GraphQL state, the merged commit included")
    @ValueSource(strings = {"OPEN", "CLOSED", "MERGED"})
    // the state names are GitHub's GraphQL wire format and the contract's enum constants
    void mapsEveryObservationState(String state, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        boolean merged = "MERGED".equals(state);
        primeObservation(state, fixture.baseBranch(), fixture.headSha(), "CLEAN", false,
                merged ? fixture.headSha() : null);
        rulesResponse.set(json(200, List.of()));

        var observation = tokenProvider(server, CLASSIC_TOKEN).prObserve(PULL_REQUEST).value();

        assertAll("the state " + state,
                () -> assertEquals(state, observation.prState().name(), "the state is mapped from GraphQL"),
                () -> assertEquals(merged, observation.mergeCommit().isPresent(),
                        "only a merged pull request carries a merge commit"));
    }

    @Test
    @DisplayName("prObserve reads a queue entry as QUEUED")
    void observesQueueEntryAsQueued(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeObservation("OPEN", fixture.baseBranch(), fixture.headSha(), "CLEAN", true, null);
        rulesResponse.set(json(200, List.of(Map.of("type", "merge_queue"))));

        var observation = tokenProvider(server, CLASSIC_TOKEN).prObserve(PULL_REQUEST).value();

        assertAll("the queue entry",
                () -> assertEquals(PullRequestObservation.QueueState.QUEUED, observation.queueState(),
                        "an entry of the queue is QUEUED"),
                () -> assertEquals(Boolean.TRUE, observation.mergeQueueRequired(),
                        "the base requires the merge queue"),
                () -> assertEquals(Boolean.FALSE, observation.behind(), "a blocked pull request is not behind"));
    }

    @Test
    @DisplayName("prObserve reports the state that would be ejected as UNOBSERVABLE")
    void observesEjectedAsUnobservable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeObservation("OPEN", fixture.baseBranch(), fixture.headSha(), "CLEAN", false, null);
        rulesResponse.set(json(200, List.of(Map.of("type", "merge_queue"))));

        var observation = tokenProvider(server, CLASSIC_TOKEN).prObserve(PULL_REQUEST).value();

        assertAll("the unobservable queue",
                () -> assertEquals(PullRequestObservation.QueueState.UNOBSERVABLE, observation.queueState(),
                        "no entry on a queued base cannot tell ejected from unqueued"));
    }

    @Test
    @DisplayName("prObserve reports an unreadable rules read as a null queue requirement")
    void unreadableRulesAreNull(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeObservation("OPEN", fixture.baseBranch(), fixture.headSha(), "CLEAN", false, null);
        rulesResponse.set(json(403, Map.of("message", "Resource not accessible by integration")));

        Result<PullRequestObservation> result = tokenProvider(server, CLASSIC_TOKEN).prObserve(PULL_REQUEST);

        assertAll("the unreadable rules",
                () -> assertEquals(Result.Outcome.OK, result.outcome(), "unreadable rules are no failure"),
                () -> assertNull(result.value().mergeQueueRequired(), "the requirement is unknown, not false"),
                () -> assertEquals(PullRequestObservation.QueueState.UNOBSERVABLE, result.value().queueState(),
                        "an unknown requirement leaves the queue state unobservable"));
    }

    @ParameterizedTest(name = "{0}, entry {1}, rules {2} is {3}")
    @DisplayName("prObserve reads the queue state of a pull request that is no longer open")
    @CsvSource({"OPEN, false, required, UNOBSERVABLE", "OPEN, false, unrequired, NOT_QUEUED",
            "OPEN, false, unreadable, UNOBSERVABLE", "OPEN, true, required, QUEUED",
            "MERGED, false, required, NOT_QUEUED", "MERGED, false, unrequired, NOT_QUEUED",
            "MERGED, false, unreadable, NOT_QUEUED", "MERGED, true, required, QUEUED",
            "CLOSED, false, required, NOT_QUEUED", "CLOSED, false, unrequired, NOT_QUEUED",
            "CLOSED, false, unreadable, NOT_QUEUED", "CLOSED, true, required, QUEUED"})
    // the states are GitHub's GraphQL wire format and the queue states the contract's; required, unrequired and
    // unreadable are this test's three answers of the branch-rules read
    void readsEveryStateEntryAndRuleAnswer(String state, boolean inQueue, String rules, String expected,
            MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeObservation(state, fixture.baseBranch(), fixture.headSha(), "CLEAN", inQueue,
                "MERGED".equals(state) ? fixture.headSha() : null);
        primeRules(rules);

        var observation = tokenProvider(server, CLASSIC_TOKEN).prObserve(PULL_REQUEST).value();

        assertEquals(PullRequestObservation.QueueState.valueOf(expected), observation.queueState(),
                "the state, the entry and the rules decide the queue state");
    }

    /** Primes one of the rules read's three answers: a merge-queue rule, an empty list, or a refusal. */
    private void primeRules(String rules) {
        switch (rules) {
            case "required" -> rulesResponse.set(json(200, List.of(Map.of("type", "merge_queue"))));
            case "unrequired" -> rulesResponse.set(json(200, List.of()));
            default -> rulesResponse.set(json(403, Map.of("message", "Resource not accessible by integration")));
        }
    }

    @Test
    @DisplayName("prObserve re-reads the forge on every call")
    void rereadsTheForgeOnEveryCall(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeObservation("OPEN", fixture.baseBranch(), fixture.headSha(), "CLEAN", false, null);
        rulesResponse.set(json(200, List.of()));
        var provider = tokenProvider(server, CLASSIC_TOKEN);

        provider.prObserve(PULL_REQUEST);
        provider.prObserve(PULL_REQUEST);

        assertEquals(4, server.getRequestCount(), "each call reads the pull request and the rules");
    }

    @Test
    @DisplayName("prObserve refuses an answer without the head commit as FAILED")
    void refusesIncompleteObservation(MockWebServer server) {
        graphqlResponse.set(json(200, Map.of("data", Map.of("repository", Map.of("pullRequest",
                Map.of("state", "OPEN", "baseRefName", "main"))))));

        Result<PullRequestObservation> result = tokenProvider(server, CLASSIC_TOKEN).prObserve(PULL_REQUEST);

        assertAll("the incomplete answer",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "a missing member is no default"),
                () -> assertEquals(1, server.getRequestCount(), "no rules read follows the failed observation"));
    }

    @Test
    @DisplayName("prObserve answers a pull request GitHub does not know with NOT_FOUND")
    void unknowPullRequestIsNotFound(MockWebServer server) {
        graphqlResponse.set(json(200, Map.of("data", Map.of("repository", Map.of()))));

        var result = tokenProvider(server, CLASSIC_TOKEN).prObserve(PULL_REQUEST);

        assertEquals(Result.Outcome.NOT_FOUND, result.outcome(), "an absent pull request is not a failure");
    }

    @Test
    @DisplayName("prObserve refuses a pull request of another origin before sending")
    void refusesForeignObservation(MockWebServer server) {
        var foreign = new PullRequestRef(new RepositoryRef(FORGE, "https://github.example.com", OWNER, NAME),
                PULL_REQUEST.number());

        var result = tokenProvider(server, CLASSIC_TOKEN).prObserve(foreign);

        assertAll("the foreign observation",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a foreign origin is refused"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for it"));
    }

    @Test
    @DisplayName("prView reads the deleted account's ghost login as it is")
    @MockResponseConfig(path = "/repos/cuioss/pm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"push\":true}}")
    void readsGhostLogin(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        var body = pullBody(fixture, "open", false, OWNER, false, fixture.paths().size());
        body.put("user", Map.of("login", "ghost"));
        prime(fixture, body);

        PullRequest read = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST).value();

        assertEquals("ghost", read.author(), "the deleted account's login is read as is");
    }

    @Test
    @DisplayName("prView refuses a pull request without its author as FAILED")
    void refusesMissingAuthor(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        var body = pullBody(fixture, "open", false, OWNER, false, fixture.paths().size());
        body.remove("user");
        prime(fixture, body);

        var result = tokenProvider(server, CLASSIC_TOKEN).prView(PULL_REQUEST);

        assertAll("the missing author",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "an absent author is no default"),
                () -> assertEquals(1, server.getRequestCount(), "nothing is read after the failed read"));
    }

    // ---- ci.merge, ci.enqueue and ci.queue-membership ----

    private static Object requestJson(RecordedRequest request) {
        return Json.parse(request.getBody().utf8()).orElseThrow();
    }

    private void primeMerge(int status, @Nullable String message) {
        mergeResponse.set(message == null ? json(status, Map.of()) : json(status, Map.of("message", message)));
    }

    /** @return an enqueue answer that reports a queue entry, the answer a test never counts on its own */
    private static MockResponse enqueueAnswer() {
        return json(200, Map.of("data", Map.of("enqueuePullRequest",
                Map.of("mergeQueueEntry", Map.of("state", "QUEUED")))));
    }

    /** @return a GraphQL refusal answer carrying the message; the type is GitHub's error type */
    private static MockResponse enqueueRefusal(String message) {
        return json(200, Map.of("errors", List.of(Map.of("type", "UNPROCESSABLE", "message", message))));
    }

    /** @return a merge-queue answer listing the numbers, with its page info; the member names are GitHub's */
    private static MockResponse queueEntries(List<Integer> numbers, boolean hasNext, @Nullable String cursor) {
        var nodes = numbers.stream().<Map<String, Object>>map(number ->
                Map.of("pullRequest", Map.of("number", number))).toList();
        var pageInfo = new LinkedHashMap<String, Object>();
        pageInfo.put("hasNextPage", hasNext);
        pageInfo.put("endCursor", cursor);
        return json(200, Map.of("data", Map.of("repository",
                Map.of("mergeQueue", Map.of("entries", Map.of("nodes", nodes, "pageInfo", pageInfo))))));
    }

    /** @return the GraphQL observation answer of the follow-up read; {@code null} is an absent member */
    private static MockResponse observation(String state, @Nullable String mergeStateStatus) {
        return observation(state, mergeStateStatus, "head", null, null);
    }

    /** @return the GraphQL observation answer with the given head commit; {@code null} is an absent member */
    private static MockResponse observation(String state, @Nullable String mergeStateStatus, String headSha) {
        return observation(state, mergeStateStatus, headSha, null, null);
    }

    /**
     * The GraphQL observation answer of the follow-up read with the review decision and the head commit's check
     * rollup; {@code null} is an absent member and the member is omitted from the answer.
     */
    private static MockResponse observation(String state, @Nullable String mergeStateStatus, String headSha,
            @Nullable String reviewDecision, @Nullable String rollupState) {
        var pullRequest = new LinkedHashMap<String, Object>();
        pullRequest.put("state", state);
        pullRequest.put("baseRefName", "main");
        pullRequest.put("headRefOid", headSha);
        pullRequest.put("mergeStateStatus", mergeStateStatus);
        if (reviewDecision != null) {
            pullRequest.put("reviewDecision", reviewDecision);
        }
        if (rollupState != null) {
            pullRequest.put("commits", Map.of("nodes", List.of(Map.of("commit",
                    Map.of("statusCheckRollup", Map.of("state", rollupState))))));
        }
        pullRequest.put("mergeQueueEntry", null);
        pullRequest.put("mergeCommit", null);
        return json(200, Map.of("data", Map.of("repository", Map.of("pullRequest", pullRequest))));
    }

    /** @return the merge-queue answer with an empty entry list, the membership read of a not-queued head */
    private static MockResponse emptyQueue() {
        return queueEntries(List.of(), false, null);
    }

    @Test
    @DisplayName("ci.merge accepts the merge bound to the expected head")
    void mergeAccepted(MockWebServer server) throws Exception {
        String commit = comment();
        String head = comment();
        mergeResponse.set(json(200, Map.of("sha", commit, "merged", true)));

        Result<MergeOutcome> result = tokenProvider(server, CLASSIC_TOKEN)
                .merge(PULL_REQUEST, head, MergeMethod.SQUASH);
        var request = server.takeRequest(5, TimeUnit.SECONDS);

        assertAll("the accepted merge",
                () -> assertEquals(MergeOutcome.Kind.ACCEPTED, result.value().kind(), "the merge is accepted"),
                () -> assertEquals(Optional.of(commit), result.value().mergeCommit(), "the merge commit is read"),
                () -> assertEquals("PUT", request.getMethod(), "the merge call is sent as a PUT"),
                () -> assertEquals(Optional.of(head), Json.string(requestJson(request), "sha"),
                        "the head is sent as the expected head"),
                () -> assertEquals(1, server.getRequestCount(), "one merge request is sent"));
    }

    @ParameterizedTest(name = "method {0}")
    @DisplayName("ci.merge sends every merge method as its own request")
    @EnumSource(MergeMethod.class)
    void mergeMethods(MergeMethod method, MockWebServer server) throws Exception {
        String head = comment();
        mergeResponse.set(json(200, Map.of("sha", comment())));

        tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, head, method);
        var request = server.takeRequest(5, TimeUnit.SECONDS);

        assertAll("the method " + method,
                () -> assertEquals(Optional.of(method.wireName()),
                        Json.string(requestJson(request), "merge_method"), "the method reaches the forge"),
                () -> assertEquals(Optional.of(head), Json.string(requestJson(request), "sha"),
                        "the head reaches the forge"));
    }

    @Test
    @DisplayName("ci.merge answers a moved head as HEAD_MOVED and sends nothing further")
    void mergeHeadMoved(MockWebServer server) {
        primeMerge(409, "Head branch was modified. Review and try the merge again.");

        var result = tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, comment(), MergeMethod.SQUASH);

        assertAll("the moved head",
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, result.value().kind(),
                        "a 409 is the head-moved outcome"),
                () -> assertEquals(1, server.getRequestCount(), "no follow-up read follows the moved head"));
    }

    @Test
    @DisplayName("ci.merge answers a 409 without a moved-head marker text as HEAD_MOVED and reads nothing")
    void merge409WithoutMarkerIsHeadMoved(MockWebServer server) {
        // the refusal text carries no moved-head marker, so only the 409 status can classify it
        primeMerge(409, "the base branch refused the merge");

        var result = tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, comment(), MergeMethod.SQUASH);

        assertAll("the bare 409",
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, result.value().kind(),
                        "a 409 without a marker is still the head-moved outcome"),
                () -> assertEquals(1, server.getRequestCount(), "no follow-up read follows the 409 status"));
    }

    @Test
    @DisplayName("ci.merge classifies a table refusal without a follow-up read")
    void mergeMethodNotAllowed(MockWebServer server) {
        primeMerge(405, "Merge commits are not allowed on this repository");

        var result = tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, comment(), MergeMethod.MERGE);

        assertAll("the table refusal",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the refusal is not mergeable"),
                () -> assertEquals(MergeRefusal.METHOD_NOT_ALLOWED, result.value().refusal(),
                        "the table maps the text to its member"),
                () -> assertEquals(1, server.getRequestCount(), "no follow-up read follows a table row"));
    }

    @ParameterizedTest(name = "{0} / {1} is {2}")
    @DisplayName("ci.merge classifies an ambiguous refusal by exactly one follow-up read")
    @CsvSource({"OPEN, BEHIND, behind", "OPEN, DIRTY, conflict", "OPEN, DRAFT, draft",
            "OPEN, BLOCKED, blocked", "OPEN, UNSTABLE, checks_failed", "OPEN, HAS_HOOKS, blocked",
            "OPEN, CLEAN, unknown", "OPEN, UNKNOWN, unknown", "CLOSED, BEHIND, closed", "MERGED, BEHIND, merged"})
    // the state and merge-state names are GitHub's GraphQL wire format; the third cell is the contract's wire name
    void mergeAmbiguousRefusal(String state, String mergeStateStatus, String expected, MockWebServer server) {
        primeMerge(405, "Pull Request is not mergeable");
        graphqlQueue.add(observation(state, mergeStateStatus));

        var result = tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, comment(), MergeMethod.SQUASH);

        assertAll("the ambiguous refusal",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the refusal is not mergeable"),
                () -> assertEquals(MergeRefusal.valueOf(expected.toUpperCase(Locale.ROOT)),
                        result.value().refusal(),
                        "the follow-up read decides the member"),
                () -> assertEquals(2, server.getRequestCount(),
                        "exactly one follow-up read follows the refusal"));
    }

    /** Contract: GitHub's GraphQL CheckRun member names and value spellings for a context node. */
    private static Map<String, Object> checkRunNode(boolean required, String status, @Nullable String conclusion) {
        var node = new LinkedHashMap<String, Object>();
        node.put("__typename", "CheckRun");
        node.put("name", "check-" + comment());
        node.put("status", status);
        if (conclusion != null) {
            node.put("conclusion", conclusion);
        }
        node.put("isRequired", required);
        return node;
    }

    /** Contract: GitHub's GraphQL StatusContext member names and state spellings for a context node. */
    private static Map<String, Object> statusContextNode(boolean required, String state) {
        var node = new LinkedHashMap<String, Object>();
        node.put("__typename", "StatusContext");
        node.put("context", "ci/" + comment());
        node.put("state", state);
        node.put("isRequired", required);
        return node;
    }

    /**
     * The GraphQL observation answer of a BLOCKED pull request with the check rollup contexts and each context's
     * required flag; the member names are GitHub's GraphQL wire format.
     */
    private static MockResponse observationWithChecks(@Nullable String reviewDecision, String rollupState,
            List<Map<String, Object>> nodes) {
        var rollup = new LinkedHashMap<String, Object>();
        rollup.put("state", rollupState);
        var contexts = new LinkedHashMap<String, Object>();
        contexts.put("pageInfo", Map.of("hasNextPage", false));
        contexts.put("nodes", nodes);
        rollup.put("contexts", contexts);
        var pullRequest = new LinkedHashMap<String, Object>();
        pullRequest.put("state", "OPEN");
        pullRequest.put("baseRefName", "main");
        pullRequest.put("headRefOid", "head");
        pullRequest.put("mergeStateStatus", "BLOCKED");
        if (reviewDecision != null) {
            pullRequest.put("reviewDecision", reviewDecision);
        }
        pullRequest.put("commits",
                Map.of("nodes", List.of(Map.of("commit", Map.of("statusCheckRollup", rollup)))));
        pullRequest.put("mergeQueueEntry", null);
        pullRequest.put("mergeCommit", null);
        return json(200, Map.of("data", Map.of("repository", Map.of("pullRequest", pullRequest))));
    }

    private void assertBlockedRefusal(MockResponse observationAnswer, MergeRefusal expected, MockWebServer server) {
        primeMerge(405, "Pull Request is not mergeable");
        graphqlQueue.add(observationAnswer);

        var result = tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, comment(), MergeMethod.SQUASH);

        assertAll("the blocked refusal " + expected,
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the refusal is not mergeable"),
                () -> assertEquals(expected, result.value().refusal(),
                        "the observation's required checks decide the class"),
                () -> assertEquals(2, server.getRequestCount(),
                        "exactly one follow-up read follows the refusal"));
    }

    @Test
    @DisplayName("a BLOCKED pull request with a required pending check reads checks_pending")
    void mergeBlockedRequiredPendingCheckIsPending(MockWebServer server) {
        assertBlockedRefusal(observationWithChecks(null, "PENDING",
                List.of(checkRunNode(true, "IN_PROGRESS", null))), MergeRefusal.CHECKS_PENDING, server);
    }

    @Test
    @DisplayName("a BLOCKED pull request with a required expected status reads checks_pending")
    void mergeBlockedRequiredExpectedStatusIsPending(MockWebServer server) {
        assertBlockedRefusal(observationWithChecks("APPROVED", "PENDING",
                List.of(statusContextNode(true, "EXPECTED"))), MergeRefusal.CHECKS_PENDING, server);
    }

    @Test
    @DisplayName("a BLOCKED pull request with a required failing check reads checks_failed")
    void mergeBlockedRequiredFailingCheckIsFailed(MockWebServer server) {
        assertBlockedRefusal(observationWithChecks(null, "FAILURE",
                List.of(checkRunNode(true, "COMPLETED", "FAILURE"))), MergeRefusal.CHECKS_FAILED, server);
    }

    @Test
    @DisplayName("a BLOCKED pull request with a required errored status reads checks_failed")
    void mergeBlockedRequiredErroredStatusIsFailed(MockWebServer server) {
        assertBlockedRefusal(observationWithChecks("APPROVED", "ERROR",
                List.of(statusContextNode(true, "ERROR"))), MergeRefusal.CHECKS_FAILED, server);
    }

    @Test
    @DisplayName("a non-required pending check masks no other blocker and reads blocked")
    void mergeBlockedNonRequiredPendingCheckIsBlocked(MockWebServer server) {
        assertBlockedRefusal(observationWithChecks(null, "PENDING",
                List.of(checkRunNode(false, "IN_PROGRESS", null))), MergeRefusal.BLOCKED, server);
    }

    @Test
    @DisplayName("a non-required failing check masks no other blocker and reads blocked")
    void mergeBlockedNonRequiredFailingCheckIsBlocked(MockWebServer server) {
        assertBlockedRefusal(observationWithChecks("APPROVED", "FAILURE",
                List.of(checkRunNode(false, "COMPLETED", "FAILURE"))), MergeRefusal.BLOCKED, server);
    }

    @Test
    @DisplayName("a BLOCKED pull request with no required check at all reads blocked")
    void mergeBlockedNoRequiredCheckIsBlocked(MockWebServer server) {
        assertBlockedRefusal(observationWithChecks(null, "PENDING", List.of()), MergeRefusal.BLOCKED, server);
    }

    @Test
    @DisplayName("a source that does not name the required checks reads blocked")
    void mergeBlockedSourceWithoutRequiredChecksIsBlocked(MockWebServer server) {
        assertBlockedRefusal(observation("OPEN", "BLOCKED", "head", "APPROVED", "PENDING"), MergeRefusal.BLOCKED,
                server);
    }

    @Test
    @DisplayName("the review decision keeps its precedence over a required pending check")
    void mergeBlockedReviewDecisionKeepsPrecedence(MockWebServer server) {
        assertBlockedRefusal(observationWithChecks("REVIEW_REQUIRED", "PENDING",
                List.of(checkRunNode(true, "IN_PROGRESS", null))), MergeRefusal.REVIEW_REQUIRED, server);
    }

    @Test
    @DisplayName("ci.merge answers an observation without a merge state as UNKNOWN")
    void mergeMissingMergeStateStatusIsUnknown(MockWebServer server) {
        primeMerge(405, "Pull Request is not mergeable");
        graphqlQueue.add(observation("OPEN", null, "head"));

        var result = tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, comment(), MergeMethod.SQUASH);

        assertAll("the missing merge state",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the refusal is not mergeable"),
                () -> assertEquals(MergeRefusal.UNKNOWN, result.value().refusal(),
                        "a missing merge state is unknown, no guessed class"),
                () -> assertEquals(2, server.getRequestCount(),
                        "exactly one follow-up read follows the refusal"));
    }

    @Test
    @DisplayName("ci.merge re-reads an ambiguous 422 once before it classifies")
    void mergeAmbiguous422(MockWebServer server) {
        primeMerge(422, "Validation failed, or the endpoint has been spammed.");
        graphqlQueue.add(observation("OPEN", "DIRTY"));

        var result = tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, comment(), MergeMethod.SQUASH);

        assertAll("the ambiguous 422",
                () -> assertEquals(MergeRefusal.CONFLICT, result.value().refusal(),
                        "the follow-up read decides the 422's member"),
                () -> assertEquals(2, server.getRequestCount(),
                        "exactly one follow-up read follows the 422"));
    }

    @Test
    @DisplayName("ci.enqueue answers a not-mergeable refusal with its class and reads no membership")
    void enqueueNotMergeable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, fixture.paths().size()));
        graphqlQueue.add(enqueueRefusal("Pull request is not mergeable"));
        graphqlQueue.add(observation("OPEN", "DRAFT", fixture.headSha()));

        var result = tokenProvider(server, CLASSIC_TOKEN).enqueue(PULL_REQUEST, fixture.headSha());

        assertAll("the refused enqueue",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the refusal is not mergeable"),
                () -> assertEquals(MergeRefusal.DRAFT, result.value().refusal(),
                        "the follow-up read decides the member"),
                () -> assertEquals(3, server.getRequestCount(), "no membership read follows the refusal"));
    }

    @Test
    @DisplayName("ci.merge and ci.enqueue refuse another origin before sending")
    void mergeForeignOrigin(MockWebServer server) {
        var foreign = new PullRequestRef(new RepositoryRef(FORGE, "https://github.example.com", OWNER, NAME),
                PULL_REQUEST.number());
        var provider = tokenProvider(server, CLASSIC_TOKEN);

        assertAll("the foreign reference",
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.merge(foreign, comment(), MergeMethod.SQUASH).outcome(),
                        "a foreign merge is refused"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.enqueue(foreign, comment()).outcome(),
                        "a foreign enqueue is refused"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.queueMembership(foreign).outcome(),
                        "a foreign membership read is refused"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for a foreign origin"));
    }

    @Test
    @DisplayName("ci.enqueue answers ENQUEUED only when the membership read finds the pull request")
    void enqueueCountedByMembership(MockWebServer server) throws Exception {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, fixture.paths().size()));
        graphqlQueue.add(enqueueAnswer());
        graphqlQueue.add(queueEntries(List.of(PULL_REQUEST.number()), false, null));

        var result = tokenProvider(server, CLASSIC_TOKEN).enqueue(PULL_REQUEST, fixture.headSha());
        server.takeRequest(5, TimeUnit.SECONDS);
        var enqueue = server.takeRequest(5, TimeUnit.SECONDS);

        assertAll("the counted enqueue",
                () -> assertEquals(MergeOutcome.Kind.ENQUEUED, result.value().kind(),
                        "the membership read counts the enqueue"),
                () -> assertEquals(Optional.of("PR_" + fixture.headSha()),
                        Json.string(requestJson(enqueue), "variables", "pullRequestId"),
                        "the pull request's node id is sent"),
                () -> assertEquals(Optional.of(fixture.headSha()),
                        Json.string(requestJson(enqueue), "variables", "expectedHeadOid"),
                        "the expected head is sent"),
                () -> assertEquals(4, server.getRequestCount(),
                        "the pull, the enqueue and two membership reads are sent"));
    }

    @Test
    @DisplayName("ci.enqueue answers ENQUEUED_INDETERMINATE when the membership read is empty")
    void enqueueIndeterminate(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, fixture.paths().size()));
        graphqlQueue.add(enqueueAnswer());
        graphqlQueue.add(emptyQueue());

        var result = tokenProvider(server, CLASSIC_TOKEN).enqueue(PULL_REQUEST, fixture.headSha());

        assertEquals(MergeOutcome.Kind.ENQUEUED_INDETERMINATE, result.value().kind(),
                "an empty membership read is not an enqueue");
    }

    @Test
    @DisplayName("ci.enqueue answers a moved head as HEAD_MOVED and reads no membership")
    void enqueueHeadMoved(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, fixture.paths().size()));
        graphqlQueue.add(enqueueRefusal("Head branch was modified. Review and try the merge again."));
        // whatever head an observation would report, the marker fast path reads none
        graphqlQueue.add(observation("OPEN", "CLEAN", comment()));

        var result = tokenProvider(server, CLASSIC_TOKEN).enqueue(PULL_REQUEST, fixture.headSha());

        assertAll("the moved head",
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, result.value().kind(),
                        "the refusal text names the moved head"),
                () -> assertEquals(2, server.getRequestCount(),
                        "a marker text requests no observation and no membership read"));
    }

    @Test
    @DisplayName("ci.enqueue answers HEAD_MOVED when the observation reports another head and no marker matched")
    void enqueueObservationReportsAnotherHead(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, fixture.paths().size()));
        graphqlQueue.add(enqueueRefusal("Pull request is not mergeable"));
        graphqlQueue.add(observation("OPEN", "CLEAN", comment()));

        var result = tokenProvider(server, CLASSIC_TOKEN).enqueue(PULL_REQUEST, fixture.headSha());

        assertAll("the moved head read from the observation",
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, result.value().kind(),
                        "another head in the observation is a moved head"),
                () -> assertEquals(3, server.getRequestCount(),
                        "one follow-up read and no membership read"));
    }

    @Test
    @DisplayName("ci.enqueue classifies from the observation when its head is the expected one")
    void enqueueObservationReportsExpectedHead(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, fixture.paths().size()));
        graphqlQueue.add(enqueueRefusal("Pull request is not mergeable"));
        graphqlQueue.add(observation("OPEN", "DRAFT", fixture.headSha()));

        var result = tokenProvider(server, CLASSIC_TOKEN).enqueue(PULL_REQUEST, fixture.headSha());

        assertAll("the expected head is classified from the observation",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the expected head keeps the refusal not mergeable"),
                () -> assertEquals(MergeRefusal.DRAFT, result.value().refusal(),
                        "the observation's merge state decides the class"),
                () -> assertEquals(3, server.getRequestCount(),
                        "one follow-up read and no membership read"));
    }

    @Test
    @DisplayName("ci.enqueue answers UNKNOWN when the follow-up read fails and no marker matched")
    void enqueueFailedFollowUpReadIsUnknown(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, fixture.paths().size()));
        graphqlQueue.add(enqueueRefusal("Pull request is not mergeable"));
        graphqlQueue.add(json(200, Map.of("data", Map.of("repository", Map.of("pullRequest",
                Map.of("state", "OPEN"))))));

        var result = tokenProvider(server, CLASSIC_TOKEN).enqueue(PULL_REQUEST, fixture.headSha());

        assertAll("the failed follow-up read",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "a failed read is not a moved head without a marker"),
                () -> assertEquals(MergeRefusal.UNKNOWN, result.value().refusal(),
                        "a failed read and no marker is unknown"),
                () -> assertEquals(3, server.getRequestCount(),
                        "one follow-up read and no membership read"));
    }

    @Test
    @DisplayName("ci.queue-membership reads the pull request's base branch's queue")
    void queueMembershipReads(MockWebServer server) throws Exception {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, fixture.paths().size()));
        graphqlQueue.add(queueEntries(List.of(PULL_REQUEST.number()), false, null));

        Result<QueueMembership> result = tokenProvider(server, CLASSIC_TOKEN).queueMembership(PULL_REQUEST);
        var pullRead = server.takeRequest(5, TimeUnit.SECONDS);
        var entriesRead = server.takeRequest(5, TimeUnit.SECONDS);

        assertAll("the membership read",
                () -> assertEquals(new QueueMembership(true, true), result.value(),
                        "the read finds the pull request in the queue"),
                () -> assertEquals(Optional.of(GitHubClient.MERGE_QUEUE_ENTRIES),
                        Json.string(requestJson(entriesRead), "query"), "the fixed document is sent"),
                () -> assertEquals(Optional.of(fixture.baseBranch()),
                        Json.string(requestJson(entriesRead), "variables", "branch"),
                        "the base branch's queue is read"),
                () -> assertEquals("GET", pullRead.getMethod(), "the pull request is read first"));
    }

    @Test
    @DisplayName("ci.queue-membership answers a not-queued pull request as absent")
    void queueMembershipAbsent(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, fixture.paths().size()));
        graphqlQueue.add(emptyQueue());

        var result = tokenProvider(server, CLASSIC_TOKEN).queueMembership(PULL_REQUEST);

        assertEquals(new QueueMembership(false, true), result.value(),
                "a complete read without the entry is not queued");
    }

    @Test
    @DisplayName("ci.merge answers a failing required check as CHECKS_FAILED")
    void failingRequiredCheckIsFailed(MockWebServer server) {
        // the refusal text is GitHub's documented wording of a protected branch's failing required check
        primeMerge(405, "Required status check \"build\" is failing.");

        var result = tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, comment(), MergeMethod.SQUASH);

        assertEquals(MergeRefusal.CHECKS_FAILED, result.value().refusal(),
                "a failing required check no longer waits as pending");
    }

    @Test
    @DisplayName("ci.merge answers a pending required check as CHECKS_PENDING")
    void pendingRequiredCheckIsPending(MockWebServer server) {
        primeMerge(405, "Required status check \"build\" is expected.");

        var result = tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, comment(), MergeMethod.SQUASH);

        assertEquals(MergeRefusal.CHECKS_PENDING, result.value().refusal(),
                "a required check not reported yet still waits");
    }

    @Test
    @DisplayName("ci.merge refuses a blank expected head before sending")
    void mergeRefusesBlankExpectedHead(MockWebServer server) {
        var result = tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, " ", MergeMethod.SQUASH);

        assertAll("the blank expected head",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "a blank head is refused before the merge"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for a blank head"));
    }

    @Test
    @DisplayName("ci.enqueue refuses a blank expected head before sending")
    void enqueueRefusesBlankExpectedHead(MockWebServer server) {
        var result = tokenProvider(server, CLASSIC_TOKEN).enqueue(PULL_REQUEST, "");

        assertAll("the blank expected head",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "a blank head is refused before the enqueue"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for a blank head"));
    }

    /** @return the GitHub rows of the closed class's table, as the parameter source of the walk */
    static Stream<MergeRefusal.Row> githubRefusalRows() {
        return MergeRefusal.rows().stream().filter(row -> MergeRefusal.GITHUB.equals(row.forge()));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("ci.merge walks every GitHub row of the closed class's table")
    @MethodSource("githubRefusalRows")
    void walksRefusalTable(MergeRefusal.Row row, MockWebServer server) {
        primeMerge(row.status(), row.fragment());

        var result = tokenProvider(server, CLASSIC_TOKEN).merge(PULL_REQUEST, comment(), MergeMethod.SQUASH);

        assertAll("the row " + row.fragment(),
                () -> assertEquals(row.refusal(), result.value().refusal(),
                        "the row maps to its member"),
                () -> assertEquals(1, server.getRequestCount(), "a table row needs no follow-up read"));
    }

    @Test
    @DisplayName("the refusal statuses the client answers are the table's statuses")
    void refusalSetMatchesTheTable() {
        var statuses = new TreeSet<>(GitHubClient.refusalStatuses());
        statuses.remove(409);

        assertEquals(MergeRefusal.statuses(MergeRefusal.GITHUB), Set.copyOf(statuses),
                "a status without a row or a row without a status fails");
    }

    /** @return the rows of the shared observation table, as the parameter source of the walk */
    static Stream<PullRequestObservationRows.Row> observationRows() {
        return PullRequestObservationRows.rows().stream();
    }

    /** @return GitHub's merge state of a three-valued behind (its GraphQL wire format) */
    private static String gitHubMergeState(@Nullable Boolean behind) {
        if (behind == null) {
            return "UNKNOWN";
        }
        return behind ? "BEHIND" : "CLEAN";
    }

    /** Primes the branch-rules answer the row's queue requirement needs: a rule, an empty list, or a refusal. */
    private void primeRulesFor(PullRequestObservationRows.Row row) {
        if (row.mergeQueueRequired() == null) {
            rulesResponse.set(json(403, Map.of("message", "Resource not accessible by integration")));
        } else if (row.mergeQueueRequired()) {
            rulesResponse.set(json(200, List.of(Map.of("type", "merge_queue"))));
        } else {
            rulesResponse.set(json(200, List.of()));
        }
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("prObserve and prView walk a row of the shared observation table")
    @MethodSource("observationRows")
    void walksTheSharedObservationTable(PullRequestObservationRows.Row row, MockWebServer server) {
        primeObservation(row.prState().name(), row.baseBranch(), row.headSha(), gitHubMergeState(row.behind()),
                row.queueState() == PullRequestObservation.QueueState.QUEUED, row.mergeCommitSha());
        primeRulesFor(row);
        var generated = CiGenerators.pullRequests().next();
        var fixture = PullRequestFixture.builder().title(generated.title()).body(generated.body())
                .author(row.author()).baseBranch(generated.baseBranch()).headBranch(generated.headBranch())
                .headSha(generated.headSha()).paths(generated.paths())
                .targetProjectId(generated.targetProjectId()).build();
        prime(fixture, pullBody(fixture, "open", false, OWNER, false, fixture.paths().size()));
        repositoryResponse.set(permissions(true));
        var subject = tokenProvider(server, CLASSIC_TOKEN);
        Instant before = Instant.now();

        var observation = subject.prObserve(PULL_REQUEST).value();
        PullRequest pullRequest = subject.prView(PULL_REQUEST).value();

        Instant after = Instant.now();
        assertAll("the row " + row.name(),
                () -> assertEquals(row.prState(), observation.prState(), "the row's state is observed"),
                () -> assertEquals(row.baseBranch(), observation.baseBranch(), "the row's base is observed"),
                () -> assertEquals(row.queueState(), observation.queueState(), "the row's queue state is observed"),
                () -> assertEquals(row.behind(), observation.behind(), "the row's behind value is observed"),
                () -> assertEquals(row.mergeQueueRequired(), observation.mergeQueueRequired(),
                        "the row's queue requirement is observed"),
                () -> assertEquals(Optional.ofNullable(row.mergeCommitSha()), observation.mergeCommit(),
                        "the row's merge commit is observed"),
                () -> assertEquals(row.headSha(), observation.headSha(), "the row's head commit is observed"),
                () -> assertFalse(observation.observedAt().isBefore(before), "the read is stamped after it began"),
                () -> assertFalse(observation.observedAt().isAfter(after), "the read is stamped before it ended"),
                () -> assertEquals(row.author(), pullRequest.author(), "the row's author is read by the view"));
    }

    /** The organisation and repository of the granted reads the tests prime (contract: the primed paths name them). */
    private static final String GRANT_ORGANISATION = "acme";
    /** The repository of the granted reads a test addresses. */
    private static final String GRANT_REPOSITORY = "lib";
    /** The granted target of {@value #GRANT_ORGANISATION}'s organisation. */
    private static final GrantedTarget GRANT = GrantedTarget.organisation(GRANT_ORGANISATION);
    /** The repositories read of the granted organisation (contract: GitHub's URL grammar and its page size). */
    private static final String ORGANISATION_PATH =
            "/orgs/" + GRANT_ORGANISATION + "/repos?type=all&per_page=100";
    /** The label read of the granted repository (contract: GitHub's URL grammar and its page size). */
    private static final String LABELS_PATH =
            "/repos/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/labels?per_page=100";
    /** The code search of the granted organisation (contract: the query, qualifier and page size). */
    private static final String SEARCH_PATH = "/search/code?q=needle+org%3A" + GRANT_ORGANISATION + "&per_page=100";
    /** The contents read of the granted repository (contract: GitHub's URL grammar). */
    private static final String CONTENTS_PATH =
            "/repos/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/contents";

    /** @return one repository row of the organisation read (contract: GitHub's wire members) */
    private static String repositoryRow(String owner, String name) {
        return "{\"name\":\"" + name + "\",\"owner\":{\"login\":\"" + owner + "\"}}";
    }

    /** @return one search item of the code-search read (contract: GitHub's wire members) */
    private static String searchItem(String owner, String name, String path, String fragment) {
        return "{\"repository\":{\"full_name\":\"" + owner + "/" + name + "\"},\"path\":\"" + path
                + "\",\"text_matches\":[{\"fragment\":\"" + fragment + "\"}]}";
    }

    /** @return a code-search answer page with its own result count (contract: GitHub's wire members) */
    private static String searchPage(int totalCount, boolean incompleteResults, String... items) {
        return "{\"total_count\":" + totalCount + ",\"incomplete_results\":" + incompleteResults + ",\"items\":["
                + String.join(",", items) + "]}";
    }

    /** @return a rate-limited answer naming the given reset instant */
    private static MockResponse rateLimited(long resetEpochSecond) {
        return Routing.response(403, "{\"message\":\"API rate limit exceeded\"}",
                Map.of("Content-Type", "application/json", "x-ratelimit-remaining", "0",
                        "x-ratelimit-reset", String.valueOf(resetEpochSecond)));
    }

    @Test
    @DisplayName("orgRepos reports a list beyond the page bound as page_cap")
    void orgReposPageCap(MockWebServer server) {
        granted.on("GET", ORGANISATION_PATH,
                Routing.response(200, "[" + repositoryRow(GRANT_ORGANISATION, "one") + "]",
                        Map.of("Content-Type", "application/json",
                                "Link", "<https://other.example/next>; rel=\"next\"")));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<OrganisationRepositories> result = provider.orgRepos(GRANT);

        assertAll("the cut organisation list",
                () -> assertTrue(result.isOk(), "the organisation read answers with a value"),
                () -> assertFalse(result.complete(), "a cut organisation result is false"),
                () -> assertEquals(CheckRuns.Completeness.PAGE_CAP, result.value().completeness(),
                        "a list beyond the page bound is page_cap"),
                () -> assertEquals(List.of(new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, "one")),
                        result.value().repositories(), "the repository the read saw is returned"));
    }

    @Test
    @DisplayName("orgRepos answers an organisation without an installation as not_visible")
    void orgReposNotVisible(MockWebServer server) {
        granted.on("GET", ORGANISATION_PATH, Routing.json(404, "{\"message\":\"Not Found\"}"));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<OrganisationRepositories> result = provider.orgRepos(GRANT);

        assertAll("the invisible organisation",
                () -> assertTrue(result.isOk(), "an invisible organisation is no error"),
                () -> assertFalse(result.complete(), "an invisible org result is false"),
                () -> assertEquals(CheckRuns.Completeness.NOT_VISIBLE, result.value().completeness(),
                        "a missing installation is not_visible"),
                () -> assertTrue(result.value().repositories().isEmpty(), "no repository is claimed for it"));
    }

    @Test
    @DisplayName("labels reads the label list of the granted repository")
    void labelsReadsTheList(MockWebServer server) {
        String first = Generators.letterStrings(3, 8).next();
        String second = Generators.letterStrings(3, 8).next();
        granted.on("GET", LABELS_PATH,
                Routing.json(200, "[{\"name\":\"" + first + "\"},{\"name\":\"" + second + "\"}]"));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryLabels> result = provider.labels(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)));

        assertAll("the label list",
                () -> assertTrue(result.isOk(), "the label read answers with a value"),
                () -> assertEquals(List.of(first, second), result.value().labels(),
                        "the label names are read in order"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "a whole page of labels is complete"));
    }

    @Test
    @DisplayName("a rate-limited read carries its reset instant and is not retried")
    void rateLimitedReadCarriesResetAt(MockWebServer server) {
        long reset = Instant.now().plusSeconds(600).getEpochSecond();
        granted.on("GET", LABELS_PATH, rateLimited(reset));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryLabels> result = provider.labels(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)));

        assertAll("the rate-limited label read",
                () -> assertEquals(Result.Outcome.RATE_LIMITED, result.outcome(),
                        "a refused rate limit is its own outcome"),
                () -> assertEquals(Instant.ofEpochSecond(reset), result.resetAt(),
                        "the reset instant is the forge's answer"),
                () -> assertEquals(1, granted.requests().size(), "a rate-limited read is never retried"));
    }

    @Test
    @DisplayName("a repository on another origin is refused before anything is sent")
    void anotherOriginIsRefused(MockWebServer server) {
        var provider = tokenProvider(server, INSTALLATION_TOKEN);
        var foreign = new RepositoryRef(FORGE, "https://github.example.com", GRANT_ORGANISATION, GRANT_REPOSITORY);

        assertAll("the foreign repository",
                () -> assertEquals(Result.Outcome.REJECTED, provider.labels(GrantedTarget.repository(foreign))
                        .outcome(), "a foreign repository is refused for the label read"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.repoFile(GrantedTarget.repository(foreign), "a.txt", "main").outcome(),
                        "a foreign repository is refused for the file read"),
                () -> assertTrue(granted.requests().isEmpty(), "a refused read sends no request"));
    }

    @Test
    @DisplayName("codeSearch reports the incomplete-results flag as provider_result_cap")
    void codeSearchIncompleteResults(MockWebServer server) {
        String excerpt = Generators.letterStrings(6, 16).next();
        granted.on("GET", SEARCH_PATH,
                Routing.json(200, searchPage(1, true,
                        searchItem(GRANT_ORGANISATION, GRANT_REPOSITORY, "src/a.txt", excerpt))));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<CodeSearch> result = provider.codeSearch(GRANT, "needle");

        assertAll("the incomplete search",
                () -> assertTrue(result.isOk(), "the search answers with a value"),
                () -> assertFalse(result.complete(), "an incomplete search result is false"),
                () -> assertEquals(CheckRuns.Completeness.PROVIDER_RESULT_CAP, result.value().completeness(),
                        "the incomplete-results flag is provider_result_cap"),
                () -> assertEquals(1, result.value().matches().size(), "the match the read saw is returned"),
                () -> assertEquals(excerpt, result.value().matches().getFirst().excerpt(),
                        "the matched excerpt is carried"),
                () -> assertEquals("application/vnd.github.text-match+json",
                        granted.requests().getFirst().getHeaders().get("Accept"),
                        "the search names the text-match media type"));
    }

    @Test
    @DisplayName("codeSearch answers a complete search as complete")
    void codeSearchComplete(MockWebServer server) {
        granted.on("GET", SEARCH_PATH,
                Routing.json(200, searchPage(1, false,
                        searchItem(GRANT_ORGANISATION, GRANT_REPOSITORY, "src/a.txt", "needle here"))));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<CodeSearch> result = provider.codeSearch(GRANT, "needle");

        assertAll("the complete search",
                () -> assertTrue(result.complete(), "a complete search result is true"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "a search that listed its whole count is complete"),
                () -> assertEquals(new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY),
                        result.value().matches().getFirst().repository(), "the match names its repository"),
                () -> assertEquals("src/a.txt", result.value().matches().getFirst().path(),
                        "the match names its path"));
    }

    @Test
    @DisplayName("codeSearch reports a page bound as page_cap")
    void codeSearchPageCap(MockWebServer server) {
        granted.on("GET", SEARCH_PATH,
                Routing.response(200, searchPage(5, false,
                        searchItem(GRANT_ORGANISATION, GRANT_REPOSITORY, "src/a.txt", "needle here")),
                        Map.of("Content-Type", "application/json",
                                "Link", "<https://other.example/next>; rel=\"next\"")));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<CodeSearch> result = provider.codeSearch(GRANT, "needle");

        assertAll("the cut code search",
                () -> assertEquals(CheckRuns.Completeness.PAGE_CAP, result.value().completeness(),
                        "a search cut by the page bound is page_cap"),
                () -> assertFalse(result.complete(), "a cut search result is incomplete"));
    }

    @Test
    @DisplayName("repoFile reads one file at a ref with its blob identity")
    void repoFileReadsOneFile(MockWebServer server) {
        // contract: the base64 content and the blob identity are GitHub's wire shape
        String commitSha = Generators.letterStrings(12, 16).next();
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/commits/main",
                Routing.json(200, "{\"sha\":\"" + commitSha + "\"}"));
        granted.on("GET", CONTENTS_PATH + "/README.md?ref=" + commitSha,
                Routing.json(200, "{\"type\":\"file\",\"encoding\":\"base64\",\"sha\":\"abc123\","
                        + "\"content\":\"aGVsbG8=\\n\"}"));
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY
                + "/git/trees/" + commitSha,
                Routing.json(200, "{\"sha\":\"root\",\"tree\":[{\"path\":\"README.md\",\"mode\":\"100644\","
                        + "\"type\":\"blob\",\"sha\":\"abc123\"}],\"truncated\":false}"));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryFile> result = provider.repoFile(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)), "README.md", "main");

        assertAll("the file read",
                () -> assertTrue(result.isOk(), "the file read answers with a value"),
                () -> assertEquals("hello", result.value().content(), "the base64 content is decoded"),
                () -> assertEquals("abc123", result.value().objectId(), "the blob identity is carried"),
                () -> assertEquals("main", result.value().ref(), "the ref the file was read at is carried"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "a file the forge returned inline is complete"));
    }

    @Test
    @DisplayName("repoFile answers a directory as a closed refusal")
    void repoFileRefusesADirectory(MockWebServer server) {
        String commitSha = Generators.letterStrings(12, 16).next();
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/commits/main",
                Routing.json(200, "{\"sha\":\"" + commitSha + "\"}"));
        granted.on("GET", CONTENTS_PATH + "/src?ref=" + commitSha, Routing.json(200,
                "[{\"type\":\"file\",\"name\":\"a.txt\"}]"));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryFile> result = provider.repoFile(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)), "src", "main");

        assertAll("the directory refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a directory is a refusal"),
                () -> assertEquals(RepositoryFile.Refusal.DIRECTORY.detail(), result.detail(),
                        "the refusal is the closed directory value"));
    }

    @Test
    @DisplayName("repoFile answers a file above the inline limit as provider_result_cap")
    void repoFileOversized(MockWebServer server) {
        String commitSha = Generators.letterStrings(12, 16).next();
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/commits/main",
                Routing.json(200, "{\"sha\":\"" + commitSha + "\"}"));
        granted.on("GET", CONTENTS_PATH + "/big.bin?ref=" + commitSha,
                Routing.json(200, "{\"type\":\"file\",\"encoding\":\"none\",\"sha\":\"def456\",\"content\":\"\"}"));
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY
                + "/git/trees/" + commitSha,
                Routing.json(200, "{\"sha\":\"root\",\"tree\":[{\"path\":\"big.bin\",\"mode\":\"100644\","
                        + "\"type\":\"blob\",\"sha\":\"def456\"}],\"truncated\":false}"));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryFile> result = provider.repoFile(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)), "big.bin", "main");

        assertAll("the oversized file",
                () -> assertTrue(result.isOk(), "an oversized file is a value, not a cut file"),
                () -> assertFalse(result.complete(), "an oversized file result is incomplete"),
                () -> assertEquals(CheckRuns.Completeness.PROVIDER_RESULT_CAP, result.value().completeness(),
                        "a file beyond the inline limit is provider_result_cap"),
                () -> assertTrue(result.value().content().isEmpty(), "no content is claimed for it"));
    }

    @Test
    @DisplayName("repoFile refuses a traversal segment before anything is sent")
    void repoFileRefusesTraversal(MockWebServer server) {
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryFile> result = provider.repoFile(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)), "../secret", "main");

        assertAll("the traversal refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a traversal path is a refusal"),
                () -> assertTrue(granted.requests().isEmpty(), "a traversal path sends no request"));
    }

    /** @return hand-written installation-token org fixture without total_private_repos (no live response captured) */
    private static String organisationBody(int publicRepos) {
        return "{\"login\":\"" + GRANT_ORGANISATION + "\",\"public_repos\":" + publicRepos + "}";
    }

    /** @return hand-written user-token org fixture carrying both public_repos and total_private_repos */
    private static String organisationBody(int publicRepos, int privateRepos) {
        return "{\"login\":\"" + GRANT_ORGANISATION + "\",\"public_repos\":" + publicRepos
                + ",\"total_private_repos\":" + privateRepos + "}";
    }

    @Test
    @DisplayName("orgRepos answers a whole organisation as complete")
    void orgReposComplete(MockWebServer server) {
        granted.on("GET", ORGANISATION_PATH, Routing.json(200, "[" + repositoryRow(GRANT_ORGANISATION, "one") + ","
                + repositoryRow(GRANT_ORGANISATION, "two") + "]"));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION, Routing.json(200, organisationBody(1, 1)));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<OrganisationRepositories> result = provider.orgRepos(GRANT);

        assertAll("the complete organisation",
                () -> assertTrue(result.complete(), "a full org result is complete"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "a list that reaches the reported total is complete"));
    }

    @Test
    @DisplayName("orgRepos answers a hand-written installation fixture without total_private_repos as not_visible")
    void orgReposOutsideTheInstallation(MockWebServer server) {
        granted.on("GET", ORGANISATION_PATH, Routing.json(200, "[" + repositoryRow(GRANT_ORGANISATION, "one") + "]"));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION, Routing.json(200, organisationBody(1)));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<OrganisationRepositories> result = provider.orgRepos(GRANT);

        assertAll("the installation answer without total_private_repos",
                () -> assertFalse(result.complete(), "an unprovable org result is false"),
                () -> assertEquals(CheckRuns.Completeness.NOT_VISIBLE, result.value().completeness(),
                        "absent total_private_repos is not_visible"),
                () -> assertEquals(1, result.value().repositories().size(), "the visible repository is returned"));
    }

    @Test
    @DisplayName("orgRepos answers an empty hand-written fixture without total_private_repos as not_visible")
    void orgReposEmptyWithoutPrivateTotal(MockWebServer server) {
        granted.on("GET", ORGANISATION_PATH, Routing.json(200, "[]"));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION, Routing.json(200, organisationBody(0)));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<OrganisationRepositories> result = provider.orgRepos(GRANT);

        assertAll("the empty list without private repository count",
                () -> assertFalse(result.complete(), "an empty list without private count is false"),
                () -> assertEquals(CheckRuns.Completeness.NOT_VISIBLE, result.value().completeness(),
                        "zero public repos cannot prove no private repo"),
                () -> assertTrue(result.value().repositories().isEmpty(), "no repository is claimed for it"));
    }

    @Test
    @DisplayName("orgRepos answers fewer listed repositories than public plus private total as not_visible")
    void orgReposBelowPublicPlusPrivateTotal(MockWebServer server) {
        granted.on("GET", ORGANISATION_PATH, Routing.json(200, "[" + repositoryRow(GRANT_ORGANISATION, "one") + "]"));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION, Routing.json(200, organisationBody(1, 2)));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<OrganisationRepositories> result = provider.orgRepos(GRANT);

        assertAll("the partly visible organisation",
                () -> assertFalse(result.complete(), "a partial org result is incomplete"),
                () -> assertEquals(CheckRuns.Completeness.NOT_VISIBLE, result.value().completeness(),
                        "hidden private repos are not_visible"),
                () -> assertEquals(1, result.value().repositories().size(), "the visible repository is returned"));
    }

    @Test
    @DisplayName("orgRepos refuses a repository target before anything is sent")
    void orgReposRefusesARepositoryTarget(MockWebServer server) {
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<OrganisationRepositories> result = provider.orgRepos(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)));

        assertAll("the repository target",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a repository list names an organisation"),
                () -> assertTrue(granted.requests().isEmpty(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("codeSearch refuses a query that carries its own qualifier")
    void codeSearchRefusesAForeignQualifier(MockWebServer server) {
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<CodeSearch> result = provider.codeSearch(GRANT, "needle org:other");

        assertAll("the foreign qualifier",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "a query naming another organisation is refused"),
                () -> assertTrue(granted.requests().isEmpty(), "the refusal sends no request"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"(org:other", "\"unclosed phrase", "needle OR other", "NOT needle", "(needle)",
            "\"foo\"bar", "-org:other", "user:octocat", "\"\""})
    @DisplayName("codeSearch refuses grouping, boolean operators and unbalanced quotes before sending")
    void codeSearchRefusesScopeBypassForms(String query, MockWebServer server) {
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<CodeSearch> result = provider.codeSearch(GRANT, query);

        assertAll("the refused search syntax",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "unsafe search syntax is refused locally"),
                () -> assertTrue(granted.requests().isEmpty(), "unsafe search syntax sends no request"));
    }

    @Test
    @DisplayName("codeSearch accepts balanced quoted phrases alongside plain terms")
    void codeSearchAcceptsBalancedQuotedPhrases(MockWebServer server) {
        granted.on("GET", "/search/code?q=%22exact+phrase%22+needle+org%3A" + GRANT_ORGANISATION + "&per_page=100",
                Routing.json(200, searchPage(0, false)));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<CodeSearch> result = provider.codeSearch(GRANT, "\"exact phrase\" needle");

        assertAll("the balanced quoted search",
                () -> assertTrue(result.isOk(), "a balanced quoted phrase search succeeds"),
                () -> assertEquals(1, granted.requests().size(), "the search reaches the forge once"));
    }

    @Test
    @DisplayName("repoFile refuses an internal symlink resolved as type file via its Git tree mode 120000")
    void repoFileRefusesSymlinkTypedAsFileByTreeMode(MockWebServer server) {
        String commitSha = Generators.letterStrings(12, 16).next();
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/commits/main",
                Routing.json(200, "{\"sha\":\"" + commitSha + "\"}"));
        granted.on("GET", CONTENTS_PATH + "/docs/link.txt?ref=" + commitSha,
                Routing.json(200, "{\"type\":\"file\",\"encoding\":\"base64\",\"sha\":\"target123\","
                        + "\"content\":\"aGVsbG8=\\n\"}"));
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY
                + "/git/trees/" + commitSha + "%3Adocs",
                Routing.json(200, "{\"sha\":\"tree123\",\"tree\":[{\"path\":\"link.txt\",\"mode\":\"120000\","
                        + "\"type\":\"blob\",\"sha\":\"linkblob\"}],\"truncated\":false}"));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryFile> result = provider.repoFile(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)), "docs/link.txt", "main");

        assertAll("the file-typed symlink refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "a tree-mode 120000 symlink is refused"),
                () -> assertEquals(RepositoryFile.Refusal.SYMBOLIC_LINK.detail(), result.detail(),
                        "a tree-mode 120000 answers symbolic link"));
    }

    @Test
    @DisplayName("codeSearch accepts a text that merely contains a qualifier's letters")
    void codeSearchAcceptsQualifierLikeText(MockWebServer server) {
        granted.on("GET", "/search/code?q=reorganize%3A+build+org%3A" + GRANT_ORGANISATION + "&per_page=100",
                Routing.json(200, searchPage(0, false)));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<CodeSearch> result = provider.codeSearch(GRANT, "reorganize: build");

        assertAll("the qualifier-like text",
                () -> assertTrue(result.isOk(), "a word ending in org is no qualifier"),
                () -> assertEquals(1, granted.requests().size(), "the search reaches the forge"));
    }

    @Test
    @DisplayName("repoFile answers a symbolic link as a closed refusal")
    void repoFileRefusesASymbolicLink(MockWebServer server) {
        String commitSha = Generators.letterStrings(12, 16).next();
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/commits/main",
                Routing.json(200, "{\"sha\":\"" + commitSha + "\"}"));
        granted.on("GET", CONTENTS_PATH + "/link.txt?ref=" + commitSha,
                Routing.json(200, "{\"type\":\"symlink\",\"target\":\"../../etc/passwd\"}"));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryFile> result = provider.repoFile(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)), "link.txt", "main");

        assertAll("the link refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a symbolic link is a refusal"),
                () -> assertEquals(RepositoryFile.Refusal.SYMBOLIC_LINK.detail(), result.detail(),
                        "a link is never followed"));
    }

    @Test
    @DisplayName("repoFile answers a submodule as a closed refusal")
    void repoFileRefusesASubmodule(MockWebServer server) {
        String commitSha = Generators.letterStrings(12, 16).next();
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/commits/main",
                Routing.json(200, "{\"sha\":\"" + commitSha + "\"}"));
        granted.on("GET", CONTENTS_PATH + "/vendor?ref=" + commitSha,
                Routing.json(200, "{\"type\":\"submodule\",\"submodule_git_url\":\"https://example.com/x.git\"}"));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryFile> result = provider.repoFile(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)), "vendor", "main");

        assertAll("the submodule refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a submodule is a refusal"),
                () -> assertEquals(RepositoryFile.Refusal.SUBMODULE.detail(), result.detail(),
                        "a submodule is never followed"));
    }

    @Test
    @DisplayName("repoFile answers a path the ref does not hold as NOT_FOUND")
    void repoFileMissingAtRef(MockWebServer server) {
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/commits/nope",
                Routing.json(404, "{\"message\":\"No commit found for the ref nope\"}"));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryFile> result = provider.repoFile(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)), "absent.txt", "nope");

        assertEquals(Result.Outcome.NOT_FOUND, result.outcome(), "an unresolved ref is not found");
    }

    @Test
    @DisplayName("orgRepos answers an organisation whose total it cannot read as not_visible")
    void orgReposWithoutTheTotal(MockWebServer server) {
        granted.on("GET", ORGANISATION_PATH, Routing.json(200, "[" + repositoryRow(GRANT_ORGANISATION, "one") + "]"));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION, Routing.json(404, "{\"message\":\"Not Found\"}"));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<OrganisationRepositories> result = provider.orgRepos(GRANT);

        assertEquals(CheckRuns.Completeness.NOT_VISIBLE, result.value().completeness(),
                "a list that cannot be shown whole is never complete");
    }

    @Test
    @DisplayName("labels refuses an organisation target before anything is sent")
    void labelsRefusesAnOrganisationTarget(MockWebServer server) {
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryLabels> result = provider.labels(GRANT);

        assertAll("the organisation target",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a label list names a repository"),
                () -> assertTrue(granted.requests().isEmpty(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("codeSearch refuses a repository target before anything is sent")
    void codeSearchRefusesARepositoryTarget(MockWebServer server) {
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<CodeSearch> result = provider.codeSearch(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)), "needle");

        assertAll("the repository target",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a code search names an organisation"),
                () -> assertTrue(granted.requests().isEmpty(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("orgRepos keeps a rate limit of the coverage probe")
    void orgReposRateLimitedProbe(MockWebServer server) {
        long reset = Instant.now().plusSeconds(600).getEpochSecond();
        granted.on("GET", ORGANISATION_PATH, Routing.json(200, "[" + repositoryRow(GRANT_ORGANISATION, "one") + "]"));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION, rateLimited(reset));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<OrganisationRepositories> result = provider.orgRepos(GRANT);

        assertAll("the rate-limited probe",
                () -> assertEquals(Result.Outcome.RATE_LIMITED, result.outcome(),
                        "a refused coverage probe is its own outcome"),
                () -> assertEquals(Instant.ofEpochSecond(reset), result.resetAt(),
                        "the reset instant of the probe is kept"));
    }

    @Test
    @DisplayName("orgRepos refuses a group path GitHub cannot name before anything is sent")
    void orgReposRefusesAGroupPath(MockWebServer server) {
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<OrganisationRepositories> result = provider.orgRepos(GrantedTarget.organisation("group/sub"));

        assertAll("the group path",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a GitHub organisation is one name"),
                () -> assertTrue(granted.requests().isEmpty(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("forApp mints the organisation token of GRANTED_READ for orgRepos")
    void appOrgReposUsesOrganisationToken(URIBuilder uriBuilder) {
        long installationId = Generators.integers(100, 999_999).next();
        String orgToken = "ghs_" + Generators.letterStrings(16, 24).next();
        Instant now = Instant.ofEpochSecond(1_750_000_000L);
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION + "/installation",
                Routing.json(200, "{\"id\":" + installationId + "}"));
        granted.on("POST", "/app/installations/" + installationId + "/access_tokens",
                Routing.json(201, "{\"token\":\"" + orgToken + "\",\"expires_at\":\""
                        + now.plusSeconds(3600) + "\"}"));
        granted.on("GET", ORGANISATION_PATH, Routing.json(200, "[" + repositoryRow(GRANT_ORGANISATION, "one") + "]"));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION, Routing.json(200, organisationBody(1, 0)));

        Result<OrganisationRepositories> result = appProviderWithOrgTokens(uriBuilder, now).orgRepos(GRANT);

        RecordedRequest mint = firstRequest(granted.requests(), "POST", "/app/installations/");
        Map<?, ?> mintBody = (Map<?, ?>) Json.parse(mint.getBody().utf8()).orElseThrow();
        RecordedRequest read = firstRequest(granted.requests(), "GET", ORGANISATION_PATH);
        assertAll("the App organisation repository read",
                () -> assertTrue(result.isOk(), "the organisation read answers OK"),
                () -> assertFalse(mintBody.containsKey("repositories"), "the mint request omits repositories"),
                () -> assertEquals(GitHubOperation.GRANTED_READ.permissions(), mintBody.get("permissions"),
                        "the mint carries GRANTED_READ permissions"),
                () -> assertEquals(BEARER + orgToken, authorization(read),
                        "the read sends the minted organisation token"));
    }

    @Test
    @DisplayName("orgRepos with an App credential proves COMPLETE when the installation selects all repositories")
    void appOrgReposCompleteWhenAllSelected(URIBuilder uriBuilder) {
        long installationId = Generators.integers(100, 999_999).next();
        String orgToken = "ghs_" + Generators.letterStrings(16, 24).next();
        Instant now = Instant.ofEpochSecond(1_750_000_000L);
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION + "/installation",
                Routing.json(200, "{\"id\":" + installationId + "}"));
        granted.on("POST", "/app/installations/" + installationId + "/access_tokens",
                Routing.json(201, "{\"token\":\"" + orgToken + "\",\"expires_at\":\""
                        + now.plusSeconds(3600) + "\"}"));
        granted.on("GET", ORGANISATION_PATH,
                Routing.json(200, "[" + repositoryRow(GRANT_ORGANISATION, "one") + "]"));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION, Routing.json(200, organisationBody(1)));
        granted.on("GET", "/installation/repositories?per_page=100",
                Routing.json(200, "{\"total_count\":1,\"repository_selection\":\"all\"}"));

        Result<OrganisationRepositories> result = appProviderWithOrgTokens(uriBuilder, now).orgRepos(GRANT);

        assertAll("the all-selected installation",
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "all repositories selected proves complete"),
                () -> assertTrue(result.complete(), "the result is complete"));
    }

    static Stream<Arguments> appOrgNotVisibleRows() {
        return Stream.of(
                Arguments.of("selected subset", "{\"total_count\":1,\"repository_selection\":\"selected\"}"),
                Arguments.of("absent selection", "{\"total_count\":1}"),
                Arguments.of("below total", "{\"total_count\":2,\"repository_selection\":\"all\"}"));
    }

    @ParameterizedTest(name = "the {0} installation stays NOT_VISIBLE")
    @MethodSource("appOrgNotVisibleRows")
    @DisplayName("orgRepos with an App credential stays NOT_VISIBLE unless the installation proves the whole set")
    void appOrgReposNotVisibleUnlessProven(String label, String installationAnswer, URIBuilder uriBuilder) {
        long installationId = Generators.integers(100, 999_999).next();
        String orgToken = "ghs_" + Generators.letterStrings(16, 24).next();
        Instant now = Instant.ofEpochSecond(1_750_000_000L);
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION + "/installation",
                Routing.json(200, "{\"id\":" + installationId + "}"));
        granted.on("POST", "/app/installations/" + installationId + "/access_tokens",
                Routing.json(201, "{\"token\":\"" + orgToken + "\",\"expires_at\":\""
                        + now.plusSeconds(3600) + "\"}"));
        granted.on("GET", ORGANISATION_PATH,
                Routing.json(200, "[" + repositoryRow(GRANT_ORGANISATION, "one") + "]"));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION, Routing.json(200, organisationBody(1)));
        granted.on("GET", "/installation/repositories?per_page=100", Routing.json(200, installationAnswer));

        Result<OrganisationRepositories> result = appProviderWithOrgTokens(uriBuilder, now).orgRepos(GRANT);

        assertAll("the " + label + " installation",
                () -> assertEquals(CheckRuns.Completeness.NOT_VISIBLE, result.value().completeness(),
                        "an unproven installation is not_visible"),
                () -> assertFalse(result.complete(), "the result is incomplete"));
    }

    @Test
    @DisplayName("forApp mints the organisation token of GRANTED_READ for codeSearch")
    void appCodeSearchUsesOrganisationToken(URIBuilder uriBuilder) {
        long installationId = Generators.integers(100, 999_999).next();
        String orgToken = "ghs_" + Generators.letterStrings(16, 24).next();
        Instant now = Instant.ofEpochSecond(1_750_000_000L);
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION + "/installation",
                Routing.json(200, "{\"id\":" + installationId + "}"));
        granted.on("POST", "/app/installations/" + installationId + "/access_tokens",
                Routing.json(201, "{\"token\":\"" + orgToken + "\",\"expires_at\":\""
                        + now.plusSeconds(3600) + "\"}"));
        granted.on("GET", SEARCH_PATH, Routing.json(200, searchPage(1, false,
                searchItem(GRANT_ORGANISATION, GRANT_REPOSITORY, "src/a.txt", "needle here"))));

        Result<CodeSearch> result = appProviderWithOrgTokens(uriBuilder, now).codeSearch(GRANT, "needle");

        RecordedRequest mint = firstRequest(granted.requests(), "POST", "/app/installations/");
        Map<?, ?> mintBody = (Map<?, ?>) Json.parse(mint.getBody().utf8()).orElseThrow();
        RecordedRequest read = firstRequest(granted.requests(), "GET", SEARCH_PATH);
        assertAll("the App code search",
                () -> assertTrue(result.isOk(), "the code search answers OK"),
                () -> assertFalse(mintBody.containsKey("repositories"), "the mint request omits repositories"),
                () -> assertEquals(GitHubOperation.GRANTED_READ.permissions(), mintBody.get("permissions"),
                        "the mint carries GRANTED_READ permissions"),
                () -> assertEquals(BEARER + orgToken, authorization(read),
                        "the search sends the minted organisation token"));
    }

    @Test
    @DisplayName("forApp mints a repository-scoped token of GRANTED_READ for repoFile")
    void appRepoFileUsesRepositoryScopedToken(URIBuilder uriBuilder) {
        long installationId = Generators.integers(100, 999_999).next();
        String repoToken = "ghs_" + Generators.letterStrings(16, 24).next();
        String commitSha = Generators.letterStrings(12, 16).next();
        Instant now = Instant.ofEpochSecond(1_750_000_000L);
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/installation",
                Routing.json(200, "{\"id\":" + installationId + "}"));
        granted.on("POST", "/app/installations/" + installationId + "/access_tokens",
                Routing.json(201, "{\"token\":\"" + repoToken + "\",\"expires_at\":\""
                        + now.plusSeconds(3600) + "\"}"));
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/commits/main",
                Routing.json(200, "{\"sha\":\"" + commitSha + "\"}"));
        granted.on("GET", CONTENTS_PATH + "/README.md?ref=" + commitSha,
                Routing.json(200, "{\"type\":\"file\",\"encoding\":\"base64\",\"sha\":\"abc123\","
                        + "\"content\":\"aGVsbG8=\\n\"}"));
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY
                + "/git/trees/" + commitSha,
                Routing.json(200, "{\"sha\":\"root\",\"tree\":[{\"path\":\"README.md\",\"mode\":\"100644\","
                        + "\"type\":\"blob\",\"sha\":\"abc123\"}],\"truncated\":false}"));

        Result<RepositoryFile> result = appProviderWithOrgTokens(uriBuilder, now).repoFile(
                GrantedTarget.repository(new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)),
                "README.md", "main");

        RecordedRequest mint = firstRequest(granted.requests(), "POST", "/app/installations/");
        Map<?, ?> mintBody = (Map<?, ?>) Json.parse(mint.getBody().utf8()).orElseThrow();
        RecordedRequest read = firstRequest(granted.requests(), "GET", CONTENTS_PATH);
        assertAll("the App file read",
                () -> assertTrue(result.isOk(), "the repository file read answers OK"),
                () -> assertEquals(List.of(GRANT_REPOSITORY), mintBody.get("repositories"),
                        "the mint request narrows to the addressed repository"),
                () -> assertEquals(GitHubOperation.GRANTED_READ.permissions(), mintBody.get("permissions"),
                        "the mint carries GRANTED_READ permissions"),
                () -> assertEquals(BEARER + repoToken, authorization(read),
                        "the file read sends the repository-scoped token"));
    }

    @Test
    @DisplayName("forApp mints a repository-scoped token of LABELS_READ for labels")
    void appLabelsUsesRepositoryScopedToken(URIBuilder uriBuilder) {
        long installationId = Generators.integers(100, 999_999).next();
        String repoToken = "ghs_" + Generators.letterStrings(16, 24).next();
        Instant now = Instant.ofEpochSecond(1_750_000_000L);
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/installation",
                Routing.json(200, "{\"id\":" + installationId + "}"));
        granted.on("POST", "/app/installations/" + installationId + "/access_tokens",
                Routing.json(201, "{\"token\":\"" + repoToken + "\",\"expires_at\":\""
                        + now.plusSeconds(3600) + "\"}"));
        granted.on("GET", LABELS_PATH, Routing.json(200, "[{\"name\":\"bug\"}]"));

        Result<RepositoryLabels> result = appProviderWithOrgTokens(uriBuilder, now).labels(
                GrantedTarget.repository(new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)));

        RecordedRequest mint = firstRequest(granted.requests(), "POST", "/app/installations/");
        Map<?, ?> mintBody = (Map<?, ?>) Json.parse(mint.getBody().utf8()).orElseThrow();
        RecordedRequest read = firstRequest(granted.requests(), "GET", LABELS_PATH);
        assertAll("the App labels read",
                () -> assertTrue(result.isOk(), "the labels read answers OK"),
                () -> assertEquals(List.of(GRANT_REPOSITORY), mintBody.get("repositories"),
                        "the mint request narrows to the addressed repository"),
                () -> assertEquals(GitHubOperation.LABELS_READ.permissions(), mintBody.get("permissions"),
                        "the mint carries LABELS_READ permissions"),
                () -> assertEquals(BEARER + repoToken, authorization(read),
                        "the labels read sends the repository-scoped token"));
    }

    @Test
    @DisplayName("forApp refuses granted reads when no matching installation exists")
    void appGrantedReadsRefusedWithoutOrgInstallation(URIBuilder uriBuilder) {
        Instant now = Instant.ofEpochSecond(1_750_000_000L);
        String orgInstallationPath = "/orgs/" + GRANT_ORGANISATION + "/installation";
        String repoInstallationPath = REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY
                + "/installation";
        for (int attempt = 0; attempt < 2; attempt++) {
            granted.on("GET", orgInstallationPath, Routing.json(404, "{\"message\":\"Not Found\"}"));
            granted.on("GET", repoInstallationPath, Routing.json(404, "{\"message\":\"Not Found\"}"));
        }
        var provider = appProviderWithOrgTokens(uriBuilder, now);
        var repoTarget = GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY));

        assertAll("the App granted reads without installation",
                () -> assertEquals(Result.Outcome.REJECTED, provider.orgRepos(GRANT).outcome(),
                        "orgRepos refuses missing org installation"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.codeSearch(GRANT, "needle").outcome(),
                        "codeSearch refuses missing org installation"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.repoFile(repoTarget, "README.md", "main")
                        .outcome(), "repoFile refuses missing repo installation"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.labels(repoTarget).outcome(),
                        "labels refuses missing repo installation"),
                () -> assertTrue(granted.requests().stream().noneMatch(request ->
                                request.getTarget().startsWith(ORGANISATION_PATH)
                                        || request.getTarget().startsWith(SEARCH_PATH)
                                        || request.getTarget().startsWith(CONTENTS_PATH)
                                        || request.getTarget().startsWith(LABELS_PATH)),
                        "no granted read falls back to repo token"));
    }

    @Test
    @DisplayName("forApp preserves RATE_LIMITED from a failed token mint and sends no unauthenticated read")
    void appGrantedReadPreservesMintRateLimit(URIBuilder uriBuilder) {
        long installationId = Generators.integers(100, 999_999).next();
        Instant now = Instant.ofEpochSecond(1_750_000_000L);
        long reset = now.plusSeconds(120).getEpochSecond();
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION + "/installation",
                Routing.json(200, "{\"id\":" + installationId + "}"));
        granted.on("POST", "/app/installations/" + installationId + "/access_tokens", rateLimited(reset));

        Result<OrganisationRepositories> result = appProviderWithOrgTokens(uriBuilder, now).orgRepos(GRANT);

        assertAll("the rate-limited granted-read mint",
                () -> assertEquals(Result.Outcome.RATE_LIMITED, result.outcome(),
                        "mint 429 propagates rate limit outcome"),
                () -> assertEquals(Instant.ofEpochSecond(reset), result.resetAt(),
                        "mint 429 preserves rate-limit reset instant"),
                () -> assertTrue(granted.requests().stream()
                                .noneMatch(request -> request.getTarget().startsWith(ORGANISATION_PATH)),
                        "no unauthenticated orgRepos read is sent"));
    }

    @Test
    @DisplayName("repoFile pins ref to its commit SHA so contents and parent tree read one revision")
    void repoFilePinsCommitWhenRefMoves(MockWebServer server) {
        String pinnedSha = Generators.letterStrings(12, 16).next();
        String movedSha = Generators.letterStrings(12, 16).next();
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY + "/commits/main",
                Routing.json(200, "{\"sha\":\"" + pinnedSha + "\"}"));
        granted.on("GET", CONTENTS_PATH + "/README.md?ref=" + pinnedSha,
                Routing.json(200, "{\"type\":\"file\",\"encoding\":\"base64\",\"sha\":\"abc123\","
                        + "\"content\":\"aGVsbG8=\\n\"}"));
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY
                + "/git/trees/" + pinnedSha,
                Routing.json(200, "{\"sha\":\"root\",\"tree\":[{\"path\":\"README.md\",\"mode\":\"100644\","
                        + "\"type\":\"blob\",\"sha\":\"abc123\"}],\"truncated\":false}"));
        granted.on("GET", REPOSITORIES_PATH + "/" + GRANT_ORGANISATION + "/" + GRANT_REPOSITORY
                + "/git/trees/" + movedSha,
                Routing.json(500, "{\"message\":\"unexpected moved tree read\"}"));
        var provider = tokenProvider(server, INSTALLATION_TOKEN);

        Result<RepositoryFile> result = provider.repoFile(GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY)), "README.md", "main");

        assertAll("the commit-pinned file read",
                () -> assertTrue(result.isOk(), "the commit-pinned read succeeds"),
                () -> assertEquals("main", result.value().ref(), "the caller ref is preserved on value"),
                () -> assertTrue(granted.requests().stream()
                                .anyMatch(request -> request.getTarget().endsWith("?ref=" + pinnedSha)),
                        "contents read uses resolved commit SHA"),
                () -> assertTrue(granted.requests().stream()
                                .anyMatch(request -> request.getTarget().endsWith("/git/trees/" + pinnedSha)),
                        "tree verification uses the same commit SHA"));
    }

    @Test
    @DisplayName("forApp refreshes a cached installation id when minting returns NOT_FOUND")
    void appGrantedReadRefreshesRetiredInstallationId(URIBuilder uriBuilder) {
        long oldId = Generators.integers(100, 499_999).next();
        long newId = Generators.integers(500_000, 999_999).next();
        String oldToken = "ghs_" + Generators.letterStrings(12, 16).next();
        String newToken = "ghs_" + Generators.letterStrings(12, 16).next();
        Instant start = Instant.ofEpochSecond(1_750_000_000L);
        Instant later = start.plusSeconds(3500);
        var clockNow = new AtomicReference<>(start);
        var clock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return clockNow.get();
            }
        };
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION + "/installation",
                Routing.json(200, "{\"id\":" + oldId + "}"));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION + "/installation",
                Routing.json(200, "{\"id\":" + newId + "}"));
        granted.on("POST", "/app/installations/" + oldId + "/access_tokens",
                Routing.json(201, "{\"token\":\"" + oldToken + "\",\"expires_at\":\""
                        + start.plusSeconds(3600) + "\"}"));
        granted.on("POST", "/app/installations/" + oldId + "/access_tokens",
                Routing.json(404, "{\"message\":\"Not Found\"}"));
        granted.on("POST", "/app/installations/" + newId + "/access_tokens",
                Routing.json(201, "{\"token\":\"" + newToken + "\",\"expires_at\":\""
                        + later.plusSeconds(3600) + "\"}"));
        granted.on("GET", ORGANISATION_PATH, Routing.json(200, "[" + repositoryRow(GRANT_ORGANISATION, "one") + "]"));
        granted.on("GET", ORGANISATION_PATH, Routing.json(200, "[" + repositoryRow(GRANT_ORGANISATION, "one") + "]"));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION, Routing.json(200, organisationBody(1, 0)));
        granted.on("GET", "/orgs/" + GRANT_ORGANISATION, Routing.json(200, organisationBody(1, 0)));

        var minter = new InstallationTokens(HttpGenerators.endpointAt(uriBuilder.build().resolve("/")).next(),
                "Iv23" + Generators.letterStrings(8, 12).next(), () -> TestKeys.PKCS8_PEM, _ -> {
                }, clock);
        tokenMinters.add(minter);
        var provider = GitHubCiProvider.forApp(WEB_ORIGIN, http(uriBuilder, () -> Optional.of(INSTALLATION_TOKEN)),
                new GitHubClient(http(uriBuilder, () -> Optional.of(APP_JWT)), GitHubClient.GRAPHQL_PATH),
                http(uriBuilder, () -> Optional.of(USER_TOKEN)), minter);
        closeableProviders.add(provider);

        Result<OrganisationRepositories> first = provider.orgRepos(GRANT);
        clockNow.set(later);
        Result<OrganisationRepositories> refreshed = provider.orgRepos(GRANT);

        List<RecordedRequest> reads = granted.requests().stream()
                .filter(request -> request.getTarget().startsWith(ORGANISATION_PATH))
                .toList();
        assertAll("the refreshed installation lookup",
                () -> assertTrue(first.isOk(), "initial org read succeeds"),
                () -> assertTrue(refreshed.isOk(), "reinstalled App read succeeds after 404"),
                () -> assertEquals(2, reads.size(), "both org reads execute cleanly"),
                () -> assertEquals(BEARER + oldToken, authorization(reads.get(0)),
                        "first read carries initial installation token"),
                () -> assertEquals(BEARER + newToken, authorization(reads.get(1)),
                        "second read carries refreshed installation token"));
    }

    @Test
    @DisplayName("forApp without InstallationTokens refuses every granted read before sending")
    void appGrantedReadsRefusedWithoutInstallationTokens(MockWebServer server) {
        var provider = appProvider(server);
        var repoTarget = GrantedTarget.repository(
                new RepositoryRef(FORGE, WEB_ORIGIN, GRANT_ORGANISATION, GRANT_REPOSITORY));

        assertAll("the App granted reads without token minter",
                () -> assertEquals(Result.Outcome.REJECTED, provider.orgRepos(GRANT).outcome(),
                        "orgRepos refuses App without token minter"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.codeSearch(GRANT, "needle").outcome(),
                        "codeSearch refuses App without token minter"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.repoFile(repoTarget, "README.md", "main")
                        .outcome(), "repoFile refuses App without token minter"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.labels(repoTarget).outcome(),
                        "labels refuses App without token minter"),
                () -> assertTrue(granted.requests().isEmpty(), "refused reads send no request"));
    }
}
