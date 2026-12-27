/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.gitlab;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;


import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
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
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Result;
import de.planmarshall.provider.http.TokenSource;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;
import org.jspecify.annotations.Nullable;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The GitLab CI provider against a mock GitLab API.
 * <p>
 * Contract literals, kept by design: the provider id {@code gitlab} and the forge origin {@code https://gitlab.com};
 * the project {@code cuioss/pm} with the issue and merge-request numbers, because the paths of every static
 * {@code @MockResponseConfig} name them (PLAN-V2-62 fixture repository); the subgroup project {@code group/sub/project}
 * of the nested-path tests, for the same reason; the response bodies and headers of the static configurations, which
 * are recorded GitLab wire shapes with their bot-user naming rules ({@code project_N_bot_*}, {@code group_N_bot_*});
 * the URL grammar of the derived web URLs; the state, access-level, outcome and status names of the contract, of
 * GitLab and of HTTP. The titles, bodies, branches, commits, paths, project ids, comment texts and fork groups of the
 * dynamic reads are generated.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("GitLabCiProvider")
class GitLabCiProviderTest {

    /** The forge origin the provider is bound to (contract: the gitlab.com web origin). */
    private static final String WEB_ORIGIN = "https://gitlab.com";
    /** The provider id (contract: the CI provider id of GitLab). */
    private static final String FORGE = "gitlab";
    /** The group of the project the static mock paths name (contract: the PLAN-V2-62 fixture repository). */
    private static final String OWNER = "cuioss";
    /** The project the static mock paths name (contract: the PLAN-V2-62 fixture repository). */
    private static final String NAME = "pm";
    /** The project path of {@link #OWNER} and {@link #NAME}, as GitLab's {@code path_with_namespace} names it. */
    private static final String PROJECT_PATH = OWNER + "/" + NAME;
    /** The GitLab access level Developer, the lowest that may push (contract: GitLab's access levels). */
    private static final int DEVELOPER = 30;
    /** The GitLab access level Maintainer (contract: GitLab's access levels). */
    private static final int MAINTAINER = 40;
    /** The GitLab access level Reporter, below push (contract: GitLab's access levels). */
    private static final int REPORTER = 20;
    private static final RepositoryRef REPOSITORY = new RepositoryRef(FORGE, WEB_ORIGIN, OWNER, NAME);
    /** A personal access token (contract: the {@code glpat-} prefix of a GitLab personal token). */
    private static final String TOKEN = "glpat-token";
    private static final PullRequestRef MERGE_REQUEST = new PullRequestRef(REPOSITORY, 7);
    /** The project reads a test primes, answered by {@link #getModuleDispatcher()}. */
    private static final String PROJECTS_PATH = "/projects";
    /** The merge-request read of {@link #MERGE_REQUEST}; the path is GitLab's wire format. */
    private static final String MERGE_REQUEST_PATH = "/projects/cuioss%2Fpm/merge_requests/7";
    private static final String DIFFS_PATH = MERGE_REQUEST_PATH + "/diffs";

    private final List<HttpClient> clients = new CopyOnWriteArrayList<>();
    private final Map<String, MockResponse> primed = new ConcurrentHashMap<>();
    /** The answers to the write calls a test primes, keyed by method and path. */
    private final Map<String, MockResponse> primedWrites = new ConcurrentHashMap<>();
    /** The answers of the granted reads a test primes, keyed by method and request target. */
    private final Routing granted = new Routing();
    private final ModuleDispatcherElement grantedElement =
            granted.dispatcher("/", HttpMethodMapper.GET);

    /**
     * Answers the project, merge-request and diffs reads a test primed by their path, and the merge and merge-train
     * writes a test primed by method and path; those reads carry generated titles, branches, paths and project ids,
     * which a static {@code @MockResponseConfig} cannot. A path no test primed falls through to the
     * {@code @MockResponseConfig} of the test.
     */
    ModuleDispatcherElement getModuleDispatcher() {
        return new ModuleDispatcherElement() {
            @Override
            public String getBaseUrl() {
                return "/";
            }

            @Override
            public Optional<MockResponse> handleGet(RecordedRequest request) {
                MockResponse answer = primed.get(request.getUrl().encodedPath());
                return answer != null ? Optional.of(answer) : grantedElement.handleGet(request);
            }

            @Override
            public Optional<MockResponse> handlePost(RecordedRequest request) {
                return Optional.ofNullable(primedWrites.get("POST " + request.getUrl().encodedPath()));
            }

            @Override
            public Optional<MockResponse> handlePut(RecordedRequest request) {
                return Optional.ofNullable(primedWrites.get("PUT " + request.getUrl().encodedPath()));
            }

            @Override
            public Set<HttpMethodMapper> supportedMethods() {
                return Set.of(HttpMethodMapper.GET, HttpMethodMapper.POST, HttpMethodMapper.PUT);
            }
        };
    }

    @AfterEach
    void closeClients() {
        clients.forEach(HttpClient::close);
    }

    private HttpClient http(MockWebServer server) {
        URI baseUri = URI.create("http://" + server.getHostName() + ":" + server.getPort() + "/");
        HttpClient client = new HttpClient(HttpGenerators.endpointAt(baseUri).next(), () -> Optional.of(TOKEN),
                Map.of());
        clients.add(client);
        return client;
    }

    private GitLabCiProvider provider(MockWebServer server) {
        return new GitLabCiProvider(WEB_ORIGIN, http(server),
                Set.of(MergeMethod.SQUASH, MergeMethod.MERGE, MergeMethod.REBASE));
    }

    private IssueRef issue(String origin, String forge, String ownerOrPath, String name, int number) {
        return new IssueRef(new RepositoryRef(forge, origin, ownerOrPath, name), number);
    }

    /** @return a generated comment text */
    private static String comment() {
        return Generators.nonBlankStrings().next();
    }

    private static String authorization(RecordedRequest request) {
        return request == null ? null : request.getHeaders().get("Authorization");
    }

    /** The documented rule of the operator's login: {@code operatorLogin} where set, the credential's login otherwise. */
    private static String operatorLogin(Identity identity) {
        return identity.operatorLogin() == null ? identity.login() : identity.operatorLogin();
    }

    @Test
    @DisplayName("reads a personal access token identity with its scopes and expiry")
    @MockResponseConfig(path = "/personal_access_tokens/self", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":11,\"name\":\"cli\",\"user_id\":7,\"scopes\":[\"api\",\"read_user\"],"
                    + "\"active\":true,\"expires_at\":\"2026-12-01\"}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":7,\"username\":\"alice\",\"state\":\"active\",\"bot\":false}")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"project_access\":{\"access_level\":40},"
                    + "\"group_access\":{\"access_level\":50}}}")
    void readsTokenIdentity(MockWebServer server) {
        Identity identity = provider(server).whoami(REPOSITORY).value();

        assertAll("the token identity",
                () -> assertEquals("alice", identity.login(), "the username is read"),
                () -> assertNull(identity.operatorLogin(), "a GitLab token has no operator login"),
                () -> assertEquals("alice", operatorLogin(identity),
                        "the operator's login is the username"),
                () -> assertEquals("7", identity.userId(), "the provider user id is read"),
                () -> assertEquals(TokenKind.GITLAB_PERSONAL_TOKEN, identity.tokenKind(), "the kind is personal"),
                () -> assertEquals(List.of("api", "read_user"), identity.scopes(), "the scopes are read from the record"),
                () -> assertEquals(Instant.parse("2026-12-01T00:00:00Z"), identity.expiresAt(),
                        "the expiry instant is read"),
                () -> assertEquals(Map.of("project_access", "40", "group_access", "50"), identity.permissions(),
                        "the repository permissions are read"));
    }

    @Test
    @DisplayName("names a project and a group access token from its bot user")
    @MockResponseConfig(path = "/personal_access_tokens/self", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":12,\"name\":\"project\",\"user_id\":9,\"scopes\":[\"api\"],"
                    + "\"active\":true,\"expires_at\":\"2026-12-01\"}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":9,\"username\":\"project_42_bot_abc\",\"state\":\"active\",\"bot\":true}")
    void namesProjectToken(MockWebServer server) {
        var identity = provider(server).whoami(null).value();

        assertAll("the project token",
                () -> assertEquals(TokenKind.GITLAB_PROJECT_TOKEN, identity.tokenKind(), "the token kind is project"),
                () -> assertTrue(identity.permissions().isEmpty(), "no repository means no permissions"));
    }

    @Test
    @DisplayName("names a group access token from its bot user")
    @MockResponseConfig(path = "/personal_access_tokens/self", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":13,\"name\":\"group\",\"user_id\":9,\"scopes\":[\"api\"],"
                    + "\"active\":true,\"expires_at\":\"2026-12-01\"}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":9,\"username\":\"group_5_bot_xyz\",\"state\":\"active\",\"bot\":true}")
    void namesGroupToken(MockWebServer server) {
        var identity = provider(server).whoami(null).value();

        assertEquals(TokenKind.GITLAB_GROUP_TOKEN, identity.tokenKind(), "the token kind is a group token");
    }

    @Test
    @DisplayName("names an OAuth token from the refused token record")
    @MockResponseConfig(path = "/personal_access_tokens/self", method = HttpMethodMapper.GET, status = 400,
            stringContent = "{\"message\":\"400 Unauthorized\"}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":7,\"username\":\"alice\",\"state\":\"active\"}")
    void namesOAuthToken(MockWebServer server) {
        var identity = provider(server).whoami(null).value();

        assertEquals(TokenKind.GITLAB_OAUTH_TOKEN, identity.tokenKind(), "the token kind is an OAuth token");
    }

    @Test
    @DisplayName("reads an issue of a nested group project")
    @MockResponseConfig(path = "/projects/group%2Fsub%2Fproject/issues/9", method = HttpMethodMapper.GET,
            status = 200, stringContent = "{\"title\":\"A title\",\"description\":\"A body\",\"state\":\"opened\","
            + "\"web_url\":\"https://gitlab.com/group/sub/project/-/issues/9\","
            + "\"labels\":[\"bug\",\"docs\"],\"milestone\":{\"title\":\"M1\"},"
            + "\"assignees\":[{\"username\":\"alice\"}]}")
    void readsNestedProjectIssue(MockWebServer server) {
        var provider = provider(server);

        Result<Issue> result = provider.issueView(issue(WEB_ORIGIN, FORGE, "group/sub", "project", 9));

        Issue read = result.value();
        assertAll("the issue fields",
                () -> assertEquals("A title", read.title(), "the issue title is read"),
                () -> assertEquals("A body", read.body(), "the issue body is read"),
                () -> assertEquals(List.of("bug", "docs"), read.labels(), "the issue labels are read"),
                () -> assertEquals("M1", read.milestone(), "the milestone is read"),
                () -> assertEquals(List.of("alice"), read.assignees(), "the assignees are read"),
                () -> assertEquals("opened", read.state(), "the issue state is read"),
                () -> assertEquals("https://gitlab.com/group/sub/project/-/issues/9", read.url(),
                        "the issue web URL is read"));
    }

    @Test
    @DisplayName("passes a rate limit through with a reset instant")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/5", method = HttpMethodMapper.GET, status = 429,
            stringContent = "{\"message\":\"Too many requests\"}", headers = {"Retry-After=60"})
    void reportsRateLimit(MockWebServer server) {
        Instant before = Instant.now();
        var result = provider(server).issueView(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 5));
        Instant after = Instant.now();
        Instant reset = result.resetAt();

        assertAll("the rate limit",
                () -> assertEquals(Result.Outcome.RATE_LIMITED, result.outcome(), "the limit is an outcome"),
                () -> assertFalse(reset.isBefore(before.plusSeconds(60)),
                        "the reset instant is at least 60 seconds away"),
                () -> assertFalse(reset.isAfter(after.plusSeconds(60)),
                        "the reset instant is at most 60 seconds away"));
    }

    @Test
    @DisplayName("maps a forbidden and a missing issue")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/5", method = HttpMethodMapper.GET, status = 403,
            stringContent = "{\"message\":\"403 Forbidden\"}")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/6", method = HttpMethodMapper.GET, status = 404,
            stringContent = "{\"message\":\"404 Not found\"}")
    void mapsRefusals(MockWebServer server) {
        var provider = provider(server);

        assertAll("the refused reads",
                () -> assertEquals(Result.Outcome.PERMISSION_DENIED,
                        provider.issueView(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 5)).outcome(),
                        "a 403 is a permission refusal"),
                () -> assertEquals(Result.Outcome.NOT_FOUND,
                        provider.issueView(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 6)).outcome(),
                        "a 404 reads as not found"));
    }

    @Test
    @DisplayName("answers a malformed issue body with failed, never an exception")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/5", method = HttpMethodMapper.GET, status = 200,
            stringContent = "this is not json")
    void refusesMalformedBody(MockWebServer server) {
        var result = provider(server).issueView(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 5));

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a malformed body is a failure");
    }

    @Test
    @DisplayName("refuses an issue on another origin or of another forge")
    void refusesForeignIssues(MockWebServer server) {
        var provider = provider(server);

        assertAll("the refusals",
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.issueView(issue("https://gitlab.example.com", FORGE, OWNER, NAME, 5))
                                .outcome(),
                        "another origin is refused"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.issueView(issue(WEB_ORIGIN, "github", OWNER, NAME, 5)).outcome(),
                        "another forge is refused"));
    }

    @Test
    @DisplayName("reads the identity of a subgroup project")
    @MockResponseConfig(path = "/personal_access_tokens/self", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":11,\"name\":\"cli\",\"user_id\":7,\"scopes\":[\"api\"],\"active\":true}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":7,\"username\":\"alice\",\"state\":\"active\"}")
    @MockResponseConfig(path = "/projects/group%2Fsub%2Fproject", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"permissions\":{\"project_access\":{\"access_level\":40}}}")
    void readsSubgroupIdEntity(MockWebServer server) {
        var identity = provider(server)
                .whoami(new RepositoryRef("gitlab", WEB_ORIGIN, "group/sub", "project")).value();

        assertAll("the subgroup identity",
                () -> assertEquals("alice", identity.login(), "the username is read"),
                () -> assertEquals(Map.of("project_access", "40"), identity.permissions(),
                        "the subgroup permissions are read"));
    }

    @Test
    @DisplayName("posts a comment on issue 9 of a subgroup project")
    @MockResponseConfig(path = "/projects/group%2Fsub%2Fproject/issues/9/notes", method = HttpMethodMapper.POST,
            status = 201, stringContent = "{\"id\":9001}")
    void postsSubgroupComment(MockWebServer server) {
        var comment = provider(server)
                .issueComment(issue(WEB_ORIGIN, FORGE, "group/sub", "project", 9), comment())
                .value();

        assertEquals("https://gitlab.com/group/sub/project/-/issues/9#note_9001", comment.url(),
                "the subgroup comment URL is derived");
    }

    @Test
    @DisplayName("refuses a comment on issue 5 of another forge before sending")
    void refusesCommentOfAnotherForge(MockWebServer server) {
        var result = provider(server)
                .issueComment(issue(WEB_ORIGIN, "github", OWNER, NAME, 5), comment());

        assertAll("the comment of another forge",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "a comment of another forge is refused"),
                () -> assertEquals(0, server.getRequestCount(),
                        "no request is sent for another forge"));
    }

    @Test
    @DisplayName("posts a comment and derives its URL")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/5/notes", method = HttpMethodMapper.POST, status = 201,
            stringContent = "{\"id\":9001}")
    void postsComment(MockWebServer server) {
        Result<IssueComment> result = provider(server)
                .issueComment(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 5), comment());

        IssueComment comment = result.value();
        assertAll("the posted comment",
                () -> assertEquals("9001", comment.id(), "the comment note id is read"),
                () -> assertEquals("https://gitlab.com/cuioss/pm/-/issues/5#note_9001", comment.url(),
                        "the comment URL is derived"));
    }

    @Test
    @DisplayName("posts on the issue endpoint and never reads a merge-request path (the issue grammar is the contract)")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/9", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"title\":\"An issue\",\"description\":\"\",\"state\":\"opened\","
                    + "\"web_url\":\"https://gitlab.com/cuioss/pm/-/issues/9\"}")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/merge_requests/9", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{}")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/9/notes", method = HttpMethodMapper.POST, status = 201,
            stringContent = "{\"id\":9001}")
    void postsCommentWithoutReadingAMergeRequest(MockWebServer server) {
        var result = provider(server).issueComment(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 9), comment());

        assertAll("the issue-comment path",
                () -> assertTrue(result.isOk(), "the comment is posted"),
                () -> assertEquals("/projects/cuioss%2Fpm/issues/9/notes", server.takeRequest().getTarget(),
                        "the comment posts on the issue notes endpoint"),
                () -> assertEquals(1, server.getRequestCount(), "no merge-request path is read"));
    }

    @Test
    @DisplayName("maps a refused comment and refuses a blank body")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/5/notes", method = HttpMethodMapper.POST, status = 404,
            stringContent = "{\"message\":\"404 Not found\"}")
    void refusesComment(MockWebServer server) {
        var provider = provider(server);

        assertAll("the comment refusals",
                () -> assertEquals(Result.Outcome.NOT_FOUND,
                        provider.issueComment(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 5), comment()).outcome(),
                        "a refused post is mapped"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.issueComment(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 5), " ").outcome(),
                        "a blank body is refused"));
    }

    @Test
    @DisplayName("answers an anonymous read of a private issue with not found")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/9", method = HttpMethodMapper.GET, status = 404,
            stringContent = "{\"message\":\"404 Not found\"}")
    void refusesAnonymousPrivateIssue(MockWebServer server) throws Exception {
        URI baseUri = URI.create("http://" + server.getHostName() + ":" + server.getPort() + "/");
        HttpClient anonymous = new HttpClient(HttpGenerators.endpointAt(baseUri).next(), TokenSource.NONE, Map.of());
        clients.add(anonymous);

        var result = new GitLabCiProvider(WEB_ORIGIN, anonymous)
                .issueView(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 9));
        var request = server.takeRequest(5, TimeUnit.SECONDS);

        assertAll("the anonymous issue 9 read",
                () -> assertNotNull(request, "an anonymous read sends one request"),
                () -> assertEquals(Result.Outcome.NOT_FOUND, result.outcome(),
                        "a private issue is not found without a credential"),
                () -> assertNull(authorization(request),
                        "an anonymous read sends no Authorization header"));
    }

    @Test
    @DisplayName("reads an issue by the issue endpoint, never a merge request")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/7", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"title\":\"An issue\",\"description\":\"\",\"state\":\"opened\","
                    + "\"web_url\":\"https://gitlab.com/cuioss/pm/-/issues/7\"}")
    void readsIssueByTheIssueEndpoint(MockWebServer server) {
        var result = provider(server).issueView(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 7));

        assertAll("the issue endpoint",
                () -> assertTrue(result.isOk(), "the issue is read and is no merge request"),
                () -> assertEquals("/projects/cuioss%2Fpm/issues/7", server.takeRequest().getTarget(),
                        "the issue endpoint is read, not the merge-request one"));
    }

    @Test
    @DisplayName("refuses a whoami of another origin before sending")
    void refusesWhoamiOfAnotherOrigin(MockWebServer server) {
        // an origin other than the one the provider is bound to
        var other = new RepositoryRef(FORGE, "https://gitlab.example.com", OWNER, NAME);

        var result = provider(server).whoami(other);

        assertAll("the whoami of another origin",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "another origin is refused before sending"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for another origin"));
    }

    @Test
    @DisplayName("normalises the origin it is bound to")
    @MockResponseConfig(path = "/personal_access_tokens/self", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":11,\"name\":\"cli\",\"user_id\":7,\"scopes\":[\"api\"],"
                    + "\"active\":true,\"expires_at\":\"2026-12-01\"}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":7,\"username\":\"alice\",\"state\":\"active\"}")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{}")
    void normalisesOrigin(MockWebServer server) {
        // the same origin in another spelling: upper-case host and a trailing slash
        var provider = new GitLabCiProvider("https://GitLab.com/", http(server));

        var result = provider.whoami(REPOSITORY);

        assertEquals(Result.Outcome.OK, result.outcome(), "a normalised origin matches the reference");
    }

    @Test
    @DisplayName("falls back to the token user id when the user body carries a blank id")
    @MockResponseConfig(path = "/personal_access_tokens/self", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":11,\"name\":\"cli\",\"user_id\":7,\"scopes\":[\"api\"],\"active\":true}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":\"\",\"username\":\"alice\",\"state\":\"active\"}")
    void blankUserIdFallsBackToTokenUserId(MockWebServer server) {
        var identity = provider(server).whoami(null).value();

        assertAll("the blank user id",
                () -> assertEquals("alice", identity.login(), "the login is read from the user"),
                () -> assertEquals("7", identity.userId(), "a blank user id falls back to the token id"));
    }

    @Test
    @DisplayName("answers a blank token user id with failed, never an exception")
    @MockResponseConfig(path = "/personal_access_tokens/self", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":11,\"name\":\"cli\",\"user_id\":\"\",\"scopes\":[\"api\"],\"active\":true}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"username\":\"alice\",\"state\":\"active\"}")
    void answersBlankTokenUserIdWithFailed(MockWebServer server) {
        var result = provider(server).whoami(null);

        assertEquals(Result.Outcome.FAILED, result.outcome(),
                "a blank token user id is a returned failure");
    }

    @Test
    @DisplayName("prefers the user body id 8 over the token user id 7")
    @MockResponseConfig(path = "/personal_access_tokens/self", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":11,\"name\":\"cli\",\"user_id\":7,\"scopes\":[\"api\"],\"active\":true}")
    @MockResponseConfig(path = "/user", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"id\":8,\"username\":\"alice\",\"state\":\"active\"}")
    void userIdPrecedesTokenUserId(MockWebServer server) {
        var identity = provider(server).whoami(null).value();

        assertEquals("8", identity.userId(), "the user body id wins over the token id");
    }

    @Test
    @DisplayName("treats a blank milestone title of issue 11 as no milestone")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/11", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"title\":\"An issue\",\"description\":\"\",\"state\":\"opened\","
                    + "\"web_url\":\"https://gitlab.com/cuioss/pm/-/issues/11\",\"milestone\":{\"title\":\" \"}}")
    void blankMilestoneIsNoMilestone(MockWebServer server) {
        Issue read = provider(server).issueView(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 11)).value();

        assertNull(read.milestone(), "a blank milestone title is no milestone");
    }

    @Test
    @DisplayName("answers a missing issue 8 with not found although merge request 8 exists")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/issues/8", method = HttpMethodMapper.GET, status = 404,
            stringContent = "{\"message\":\"404 Not found\"}")
    @MockResponseConfig(path = "/projects/cuioss%2Fpm/merge_requests/8", method = HttpMethodMapper.GET, status = 200,
            stringContent = "{\"iid\":8}")
    void missingIssueIsNotFoundBesideMergeRequest(MockWebServer server) {
        var result = provider(server).issueView(issue(WEB_ORIGIN, FORGE, OWNER, NAME, 8));

        assertAll("the missing issue 8",
                () -> assertEquals(Result.Outcome.NOT_FOUND, result.outcome(),
                        "a missing issue 8 is not found"),
                () -> assertEquals(1, server.getRequestCount(),
                        "no merge-request path is requested for issue 8"),
                () -> assertEquals("/projects/cuioss%2Fpm/issues/8", server.takeRequest().getTarget(),
                        "the issue endpoint is the only request made"));
    }

    @Test
    @DisplayName("has the CI provider id")
    void hasProviderId(MockWebServer server) {
        assertEquals(FORGE, provider(server).id(), "the provider id is gitlab");
    }

    private static int forkId(PullRequestFixture fixture) {
        return fixture.targetProjectId() + Generators.integers(1, 1000).next();
    }

    /** @return a generated fork group that never names the target of the merge request */
    private static String forkGroup() {
        return CiGenerators.forgeNames().next();
    }

    /** @return a generated error message of a refused read, which the provider must not echo */
    private static String remoteText() {
        return Generators.letterStrings(12, 30).next();
    }

    // ---- ci.merge, ci.enqueue and ci.queue-membership ----

    private static String mergePath() {
        return MERGE_REQUEST_PATH + "/merge";
    }

    private static String trainAddPath() {
        return "/projects/cuioss%2Fpm/merge_trains/merge_requests/" + MERGE_REQUEST.number();
    }

    private String trainMembershipPath(String branch) {
        return "/projects/cuioss%2Fpm/merge_trains/" + URLEncoder.encode(branch, StandardCharsets.UTF_8);
    }

    private static Object requestBody(RecordedRequest request) {
        return Json.parse(request.getBody().utf8()).orElseThrow();
    }

    private void primeMerge(int status, Object body) {
        primeWrite("PUT", mergePath(), json(status, body));
    }

    @Test
    @DisplayName("ci.merge accepts the merge bound to the expected head")
    void mergeAccepted(MockWebServer server) throws Exception {
        String commit = comment();
        String head = comment();
        primeMerge(200, Map.of("merge_commit_sha", commit));

        var result = provider(server).merge(MERGE_REQUEST, head, MergeMethod.MERGE);
        var request = server.takeRequest(5, TimeUnit.SECONDS);

        assertAll("the accepted merge",
                () -> assertEquals(MergeOutcome.Kind.ACCEPTED, result.value().kind(), "the merge is accepted"),
                () -> assertEquals(Optional.of(commit), result.value().mergeCommit(), "the merge commit is read"),
                () -> assertEquals(Optional.of(head), Json.string(requestBody(request), "sha"),
                        "the head is sent as the expected head"),
                () -> assertEquals(1, server.getRequestCount(), "one merge request is sent"));
    }

    @Test
    @DisplayName("ci.merge accepts a fast-forward answer without a merge commit")
    void mergeWithoutCommit(MockWebServer server) {
        primeMerge(200, Map.of("state", "merged"));

        var result = provider(server).merge(MERGE_REQUEST, comment(), MergeMethod.REBASE);

        assertAll("the fast-forward merge",
                () -> assertEquals(MergeOutcome.Kind.ACCEPTED, result.value().kind(), "the merge is accepted"),
                () -> assertTrue(result.value().mergeCommit().isEmpty(), "no merge commit is returned"));
    }

    @Test
    @DisplayName("ci.merge fails closed when the derived fact is not supplied")
    void mergeWithoutFactIsRefused(MockWebServer server) {
        var result = new GitLabCiProvider(WEB_ORIGIN, http(server))
                .merge(MERGE_REQUEST, comment(), MergeMethod.SQUASH);

        assertAll("the missing fact",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the merge is not mergeable"),
                () -> assertEquals(MergeRefusal.METHOD_NOT_ALLOWED, result.value().refusal(),
                        "the method is refused"),
                () -> assertEquals(0, server.getRequestCount(), "nothing is sent without the fact"));
    }

    @Test
    @DisplayName("ci.merge refuses a method the derived fact does not allow before sending")
    void mergeMethodNotAllowed(MockWebServer server) {
        var restricted = new GitLabCiProvider(WEB_ORIGIN, http(server), Set.of(MergeMethod.MERGE));

        var result = restricted.merge(MERGE_REQUEST, comment(), MergeMethod.SQUASH);

        assertAll("the refused method",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the method refusal is not mergeable"),
                () -> assertEquals(MergeRefusal.METHOD_NOT_ALLOWED, result.value().refusal(),
                        "the derived fact names the refusal"),
                () -> assertEquals(0, server.getRequestCount(), "nothing is sent for the refused method"));
    }

    @Test
    @DisplayName("ci.merge answers a moved head as HEAD_MOVED and sends nothing further")
    void mergeHeadMoved(MockWebServer server) {
        primeMerge(409, Map.of("message", "SHA does not match HEAD of source branch"));

        var result = provider(server).merge(MERGE_REQUEST, comment(), MergeMethod.MERGE);

        assertAll("the moved head",
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, result.value().kind(),
                        "a 409 is the head-moved outcome"),
                () -> assertEquals(1, server.getRequestCount(), "no follow-up read follows the moved head"));
    }

    @ParameterizedTest(name = "{0} / {1} is {2}")
    @DisplayName("ci.merge classifies an ambiguous refusal by exactly one follow-up read")
    @CsvSource({"opened, need_rebase, behind", "opened, conflict, conflict", "opened, draft_status, draft",
            "opened, ci_still_running, checks_pending", "opened, ci_must_pass, checks_failed",
            "opened, not_approved, review_required", "opened, blocked_status, blocked",
            "opened, mergeable, unknown", "closed, need_rebase, closed", "merged, need_rebase, merged"})
    // the state and detailed-status names are GitLab's wire format; the third cell is the contract's wire name
    void mergeAmbiguousRefusal(String state, String mergeStatus, String expected, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMerge(405, Map.of("message", "405 Method Not Allowed"));
        prime(MERGE_REQUEST_PATH, json(200, mergeRequestBody(fixture, state, fixture.targetProjectId(), false,
                mergeStatus, null, fixture.author())));

        var result = provider(server).merge(MERGE_REQUEST, fixture.headSha(), MergeMethod.MERGE);

        assertAll("the ambiguous refusal",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the refusal is not mergeable"),
                () -> assertEquals(MergeRefusal.valueOf(expected.toUpperCase(Locale.ROOT)),
                        result.value().refusal(),
                        "the follow-up read decides the member"),
                () -> assertEquals(2, server.getRequestCount(),
                        "exactly one follow-up read follows the refusal"));
    }

    @ParameterizedTest(name = "{0} is {1}")
    @DisplayName("ci.merge classifies a 422 'Branch cannot be merged' from the merge request's detailed merge status")
    @CsvSource({"ci_must_pass, checks_failed", "conflict, conflict", "need_rebase, behind"})
    // the detailed-status names are GitLab's wire format; the second cell is the contract's wire name
    void merge422CannotBeMergedFromDetailedMergeStatus(String mergeStatus, String expected, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMerge(422, Map.of("message", "Branch cannot be merged"));
        prime(MERGE_REQUEST_PATH, json(200, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false,
                mergeStatus, null, fixture.author())));

        var result = provider(server).merge(MERGE_REQUEST, fixture.headSha(), MergeMethod.MERGE);

        assertAll("the 422 refusal",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the refusal is not mergeable"),
                () -> assertEquals(MergeRefusal.valueOf(expected.toUpperCase(Locale.ROOT)),
                        result.value().refusal(), "the merge request's status decides the 422"),
                () -> assertEquals(2, server.getRequestCount(),
                        "exactly one follow-up read follows the 422"));
    }

    @Test
    @DisplayName("ci.merge answers UNKNOWN when the follow-up read of a 422 fails")
    void merge422FailedFollowUpReadIsUnknown(MockWebServer server) {
        primeMerge(422, Map.of("message", "Branch cannot be merged"));
        prime(MERGE_REQUEST_PATH, json(500, Map.of("message", "Internal Server Error")));

        var result = provider(server).merge(MERGE_REQUEST, comment(), MergeMethod.MERGE);

        assertAll("the failed 422 follow-up read",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "a failed read is not a conflict"),
                () -> assertEquals(MergeRefusal.UNKNOWN, result.value().refusal(),
                        "a failed read leaves the 422 unknown"),
                () -> assertEquals(2, server.getRequestCount(),
                        "exactly one follow-up read follows the 422"));
    }

    @Test
    @DisplayName("ci.merge re-reads an ambiguous 422 once before it classifies")
    void mergeAmbiguous422(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMerge(422, Map.of("message", "Validation failed"));
        prime(MERGE_REQUEST_PATH, json(200, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false,
                "conflict", null, fixture.author())));

        var result = provider(server).merge(MERGE_REQUEST, fixture.headSha(), MergeMethod.MERGE);

        assertAll("the ambiguous 422",
                () -> assertEquals(MergeRefusal.CONFLICT, result.value().refusal(),
                        "the follow-up read decides the 422's member"),
                () -> assertEquals(2, server.getRequestCount(),
                        "exactly one follow-up read follows the 422"));
    }

    @Test
    @DisplayName("ci.merge, ci.enqueue and ci.queue-membership refuse another origin before sending")
    void mergeForeignOrigin(MockWebServer server) {
        var foreign = new PullRequestRef(new RepositoryRef(FORGE, "https://gitlab.example.com", OWNER, NAME),
                MERGE_REQUEST.number());
        var subject = provider(server);

        assertAll("the foreign reference",
                () -> assertEquals(Result.Outcome.REJECTED,
                        subject.merge(foreign, comment(), MergeMethod.MERGE).outcome(),
                        "a foreign merge is refused"),
                () -> assertEquals(Result.Outcome.REJECTED, subject.enqueue(foreign, comment()).outcome(),
                        "a foreign enqueue is refused"),
                () -> assertEquals(Result.Outcome.REJECTED, subject.queueMembership(foreign).outcome(),
                        "a foreign membership read is refused"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for a foreign origin"));
    }

    @Test
    @DisplayName("ci.enqueue answers ENQUEUED only when the merge train lists the merge request")
    void enqueueCountedByMembership(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false));
        primeWrite("POST", trainAddPath(), json(201, List.of(Map.of("id", 1, "status", "idle"))));
        prime(trainMembershipPath(fixture.baseBranch()), json(200, List.of(Map.of("status", "idle",
                "merge_request", Map.of("iid", MERGE_REQUEST.number())))));

        var result = provider(server).enqueue(MERGE_REQUEST, fixture.headSha());

        assertAll("the counted enqueue",
                () -> assertEquals(MergeOutcome.Kind.ENQUEUED, result.value().kind(),
                        "the train's car counts the enqueue"),
                () -> assertEquals(3, server.getRequestCount(),
                        "the train add and the membership's two reads are sent"));
    }

    @Test
    @DisplayName("ci.enqueue answers ENQUEUED_INDETERMINATE when the train lists no car")
    void enqueueIndeterminate(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false));
        primeWrite("POST", trainAddPath(), json(201, List.of()));
        prime(trainMembershipPath(fixture.baseBranch()), json(200, List.of()));

        var result = provider(server).enqueue(MERGE_REQUEST, fixture.headSha());

        assertEquals(MergeOutcome.Kind.ENQUEUED_INDETERMINATE, result.value().kind(),
                "no car of the train is not an enqueue");
    }

    @Test
    @DisplayName("ci.enqueue answers a moved head as HEAD_MOVED and reads no membership")
    void enqueueHeadMoved(MockWebServer server) {
        primeWrite("POST", trainAddPath(), json(409, Map.of("message", "SHA does not match HEAD of source branch")));

        var result = provider(server).enqueue(MERGE_REQUEST, comment());

        assertAll("the moved head",
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, result.value().kind(),
                        "a 409 is the head-moved outcome"),
                () -> assertEquals(1, server.getRequestCount(), "no membership read follows the moved head"));
    }

    @Test
    @DisplayName("ci.enqueue classifies an unclassified 409 by the follow-up read's moved head")
    void enqueue409FollowUpMovedHead(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeWrite("POST", trainAddPath(), json(409, Map.of("message", "Validation failed")));
        prime(MERGE_REQUEST_PATH, json(200, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false)));

        var result = provider(server).enqueue(MERGE_REQUEST, comment());

        assertAll("the moved head read",
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, result.value().kind(),
                        "another head is head moved"),
                () -> assertEquals(2, server.getRequestCount(), "exactly one follow-up read is sent"));
    }

    @Test
    @DisplayName("ci.enqueue classifies an unclassified 409 with an unchanged head as UNKNOWN")
    void enqueue409FollowUpUnchangedHead(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeWrite("POST", trainAddPath(), json(409, Map.of("message", "Validation failed")));
        prime(MERGE_REQUEST_PATH, json(200, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false)));

        var result = provider(server).enqueue(MERGE_REQUEST, fixture.headSha());

        assertAll("the unchanged head read",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the enqueue is refused"),
                () -> assertEquals(MergeRefusal.UNKNOWN, result.value().refusal(),
                        "an unchanged head is not a moved head"),
                () -> assertEquals(2, server.getRequestCount(), "exactly one follow-up read is sent"));
    }

    @Test
    @DisplayName("ci.enqueue classifies an unclassified 409 whose follow-up read fails as UNKNOWN")
    void enqueue409FollowUpFails(MockWebServer server) {
        primeWrite("POST", trainAddPath(), json(409, Map.of("message", "Validation failed")));
        prime(MERGE_REQUEST_PATH, json(500, Map.of("message", "Internal Server Error")));

        var result = provider(server).enqueue(MERGE_REQUEST, comment());

        assertAll("the failed follow-up read",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the enqueue is refused"),
                () -> assertEquals(MergeRefusal.UNKNOWN, result.value().refusal(),
                        "a failed read leaves the 409 unknown"),
                () -> assertEquals(2, server.getRequestCount(), "exactly one follow-up read is sent"));
    }

    @Test
    @DisplayName("ci.merge still answers a 409 as HEAD_MOVED with no second request")
    void merge409StaysHeadMoved(MockWebServer server) {
        primeMerge(409, Map.of("message", "Conflict"));

        var result = provider(server).merge(MERGE_REQUEST, comment(), MergeMethod.MERGE);

        assertAll("the merge call's 409",
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, result.value().kind(),
                        "the merge call's 409 stays head moved"),
                () -> assertEquals(1, server.getRequestCount(), "no follow-up read follows the merge 409"));
    }

    @Test
    @DisplayName("ci.enqueue answers the disabled train as BLOCKED and reads no membership")
    void enqueueNotMergeable(MockWebServer server) {
        // the same refusal as on the merge call: the queue the dispatch chose is not available, which no retry repairs
        primeWrite("POST", trainAddPath(),
                json(405, Map.of("message", "Merge trains are not enabled for this project")));

        var result = provider(server).enqueue(MERGE_REQUEST, comment());

        assertAll("the refused enqueue",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the refusal is not mergeable"),
                () -> assertEquals(MergeRefusal.BLOCKED, result.value().refusal(),
                        "the enqueue hands back instead of re-entering the queue"),
                () -> assertEquals(1, server.getRequestCount(), "no membership read follows the refusal"));
    }

    @Test
    @DisplayName("ci.merge answers the disabled train as QUEUE_REQUIRED")
    void mergeDisabledTrainIsQueueRequired(MockWebServer server) {
        // on the merge call the same refusal says that the base requires the queue
        primeMerge(405, Map.of("message", "Merge trains are not enabled for this project"));

        var result = provider(server).merge(MERGE_REQUEST, comment(), MergeMethod.MERGE);

        assertEquals(MergeRefusal.QUEUE_REQUIRED, result.value().refusal(),
                "the merge call's refusal names the queue requirement");
    }

    @Test
    @DisplayName("ci.merge refuses a blank expected head before sending")
    void mergeRefusesBlankExpectedHead(MockWebServer server) {
        var result = provider(server).merge(MERGE_REQUEST, " ", MergeMethod.MERGE);

        assertAll("the blank expected head",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "a blank head is refused before the merge"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for a blank head"));
    }

    @Test
    @DisplayName("ci.enqueue refuses a blank expected head before sending")
    void enqueueRefusesBlankExpectedHead(MockWebServer server) {
        var result = provider(server).enqueue(MERGE_REQUEST, "");

        assertAll("the blank expected head",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "a blank head is refused before the enqueue"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for a blank head"));
    }

    @Test
    @DisplayName("ci.queue-membership reads the active cars of the base branch's train")
    void queueMembershipQueued(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(MERGE_REQUEST_PATH, json(200, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false)));
        prime(trainMembershipPath(fixture.baseBranch()), json(200, List.of(Map.of("status", "idle",
                "merge_request", Map.of("iid", MERGE_REQUEST.number())))));

        var result = provider(server).queueMembership(MERGE_REQUEST);

        assertEquals(new QueueMembership(true, true), result.value(),
                "the train's active car is the membership");
    }

    @Test
    @DisplayName("ci.queue-membership answers a merge request outside the train as absent")
    void queueMembershipAbsent(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(MERGE_REQUEST_PATH, json(200, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false)));
        prime(trainMembershipPath(fixture.baseBranch()), json(200, List.of()));

        var result = provider(server).queueMembership(MERGE_REQUEST);

        assertEquals(new QueueMembership(false, true), result.value(),
                "a complete train without the car is not queued");
    }

    @Test
    @DisplayName("ci.queue-membership answers a 404 of the train read as incomplete")
    void queueMembershipNotFoundIncomplete(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        prime(MERGE_REQUEST_PATH, json(200, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false)));
        prime(trainMembershipPath(fixture.baseBranch()), json(404, Map.of("message", "404 Not Found")));

        var result = provider(server).queueMembership(MERGE_REQUEST);

        assertEquals(new QueueMembership(false, false), result.value(),
                "a missing train route is an incomplete absence");
    }

    /** @return the GitLab rows of the closed class's table, as the parameter source of the walk */
    static Stream<MergeRefusal.Row> gitlabRefusalRows() {
        return MergeRefusal.rows().stream().filter(row -> MergeRefusal.GITLAB.equals(row.forge()));
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("ci.merge walks every GitLab row of the closed class's table")
    @MethodSource("gitlabRefusalRows")
    void walksRefusalTable(MergeRefusal.Row row, MockWebServer server) {
        primeMerge(row.status(), Map.of("message", row.fragment()));

        var result = provider(server).merge(MERGE_REQUEST, comment(), MergeMethod.MERGE);

        assertAll("the row " + row.fragment(),
                () -> assertEquals(row.refusal(), result.value().refusal(),
                        "the row maps to its member"),
                () -> assertEquals(1, server.getRequestCount(), "a table row needs no follow-up read"));
    }

    @Test
    @DisplayName("the row-decided refusal statuses the client answers are the table's statuses")
    void refusalSetMatchesTheTable() {
        var statuses = new TreeSet<>(GitLabClient.refusalStatuses());
        // 409 is head_moved on the merge call, the merge-train add's 409 and 422 are classified by the follow-up read alone
        statuses.remove(409);
        statuses.remove(422);

        assertEquals(MergeRefusal.statuses(MergeRefusal.GITLAB), Set.copyOf(statuses),
                "table statuses match the row-decided refusals");
    }

    /**
     * The body of {@code GET projects/{id}/merge_requests/{iid}}; the member names are GitLab's wire format.
     *
     * @param sourceProjectId the id of the source project, {@code null} for a source project GitLab no longer knows
     */
    private static Map<String, Object> mergeRequestBody(PullRequestFixture fixture, String state,
            @Nullable Integer sourceProjectId, boolean allowCollaboration) {
        return mergeRequestBody(fixture, state, sourceProjectId, allowCollaboration, null, null, fixture.author());
    }

    /**
     * The same body with the observation's members: GitLab's detailed merge status, the merge commit and the author.
     *
     * @param mergeStatus    {@code detailed_merge_status}, {@code null} for an answer without it
     * @param mergeCommitSha the merge commit, {@code null} for an unmerged merge request
     * @param author         the author's username
     */
    private static Map<String, Object> mergeRequestBody(PullRequestFixture fixture, String state,
            @Nullable Integer sourceProjectId, boolean allowCollaboration, @Nullable String mergeStatus,
            @Nullable String mergeCommitSha, String author) {
        var body = new LinkedHashMap<String, Object>();
        body.put("state", state);
        body.put("title", fixture.title());
        body.put("description", fixture.body());
        body.put("author", Map.of("username", author));
        body.put("target_branch", fixture.baseBranch());
        body.put("source_branch", fixture.headBranch());
        body.put("sha", fixture.headSha());
        body.put("detailed_merge_status", mergeStatus);
        body.put("merge_commit_sha", mergeCommitSha);
        body.put("source_project_id", sourceProjectId);
        body.put("target_project_id", fixture.targetProjectId());
        body.put("allow_collaboration", allowCollaboration);
        // GitLab's wire format: the number of changed files as a string
        body.put("changes_count", String.valueOf(fixture.paths().size()));
        return body;
    }

    private static List<Map<String, Object>> diffsBody(List<String> paths) {
        return paths.stream().<Map<String, Object>>map(path -> Map.of("old_path", path, "new_path", path)).toList();
    }

    /**
     * The body of {@code GET projects/{id}}; the member names and access levels are GitLab's wire format.
     *
     * @param projectLevel the project access level, {@code null} when the credential is no project member
     * @param groupLevel   the group access level, {@code null} when the credential is no group member
     */
    private static Map<String, Object> projectBody(String path, @Nullable Integer projectLevel,
            @Nullable Integer groupLevel) {
        return projectBody(path, projectLevel, groupLevel, null);
    }

    /**
     * The same body with the project's merge-train setting.
     *
     * @param mergeTrains {@code merge_trains_enabled}, {@code null} for an answer without it
     */
    private static Map<String, Object> projectBody(String path, @Nullable Integer projectLevel,
            @Nullable Integer groupLevel, @Nullable Boolean mergeTrains) {
        var permissions = new LinkedHashMap<String, Object>();
        permissions.put("project_access", projectLevel == null ? null : Map.of("access_level", projectLevel));
        permissions.put("group_access", groupLevel == null ? null : Map.of("access_level", groupLevel));
        var body = new LinkedHashMap<String, Object>();
        body.put("path_with_namespace", path);
        body.put("permissions", permissions);
        body.put("merge_trains_enabled", mergeTrains);
        return body;
    }

    private static MockResponse json(int status, Object body) {
        return new MockResponse.Builder().code(status).addHeader("Content-Type", "application/json")
                .body(Json.write(body)).build();
    }

    private void prime(String path, MockResponse response) {
        primed.put(path, response);
    }

    private void primeWrite(String method, String path, MockResponse response) {
        primedWrites.put(method + " " + path, response);
    }

    private void primeMergeRequest(PullRequestFixture fixture, Map<String, Object> mergeRequest) {
        prime(MERGE_REQUEST_PATH, json(200, mergeRequest));
        prime(DIFFS_PATH, json(200, diffsBody(fixture.paths())));
    }

    /**
     * Primes an open same-project merge request whose diffs are the given entries, with the {@code changes_count}
     * that states exactly that many.
     */
    private void primeSameProjectWithDiffs(PullRequestFixture fixture, List<Map<String, Object>> diffs) {
        var mergeRequest = mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false);
        mergeRequest.put("changes_count", String.valueOf(diffs.size()));
        prime(MERGE_REQUEST_PATH, json(200, mergeRequest));
        prime(DIFFS_PATH, json(200, diffs));
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, DEVELOPER, null));
    }

    private void primeProject(int id, Map<String, Object> project) {
        prime(PROJECTS_PATH + "/" + id, json(200, project));
    }

    /** Primes an open same-project merge request and its project with the given project access level. */
    private void primeSameProject(PullRequestFixture fixture, @Nullable Integer projectLevel) {
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false));
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, projectLevel, null));
    }

    @Test
    @DisplayName("prView reads an open same-project merge request with Developer access as writable")
    void readsOpenSameProjectMergeRequest(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeSameProject(fixture, DEVELOPER);

        Result<PullRequest> result = provider(server).prView(MERGE_REQUEST);

        PullRequest read = result.value();
        assertAll("the open merge request",
                () -> assertEquals(PullRequest.State.OPEN, read.state(), "an opened merge request is OPEN"),
                () -> assertEquals(fixture.title(), read.title(), "the title is read unchanged"),
                () -> assertEquals(fixture.body(), read.body(), "the description is read as the body"),
                () -> assertEquals(fixture.baseBranch(), read.baseBranch(), "the target branch is the base"),
                () -> assertEquals(fixture.headBranch(), read.headBranch(), "the source branch is the head"),
                () -> assertEquals(fixture.headSha(), read.headSha(), "the head commit is read"),
                () -> assertEquals(Optional.of(REPOSITORY), read.headRepository(),
                        "the head repository is the project"),
                () -> assertTrue(read.headWritable(), "Developer access on the project is writable"),
                () -> assertEquals(fixture.paths(), read.changedPaths(), "the changed paths keep their order"),
                () -> assertEquals(PullRequest.PathCompleteness.COMPLETE, read.pathCompleteness(),
                        "a list read to its end is COMPLETE"));
    }

    @ParameterizedTest(name = "state {0} is {1}")
    @DisplayName("prView returns every GitLab state as a value, a locked one as CLOSED")
    @CsvSource({"opened, OPEN", "closed, CLOSED", "merged, MERGED", "locked, CLOSED"})
    // the state names are GitLab's wire format and the contract's enum constants
    void mapsStates(String state, PullRequest.State expected, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMergeRequest(fixture, mergeRequestBody(fixture, state, fixture.targetProjectId(), false));
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, MAINTAINER, null));

        Result<PullRequest> result = provider(server).prView(MERGE_REQUEST);

        assertAll("the state " + state,
                () -> assertEquals(Result.Outcome.OK, result.outcome(), "a non-open merge request is OK"),
                () -> assertEquals(expected, result.value().state(),
                        "the GitLab state is mapped to the contract"));
    }

    @Test
    @DisplayName("prView reads a fork without collaboration as not writable, without a target read")
    void forkWithoutCollaborationIsNotWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        int forkId = forkId(fixture);
        String group = forkGroup();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", forkId, false));
        primeProject(forkId, projectBody(group + "/" + NAME, MAINTAINER, null));

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertAll("the fork without collaboration",
                () -> assertFalse(read.headWritable(), "a fork without collaboration is not writable"),
                () -> assertEquals(Optional.of(new RepositoryRef(FORGE, WEB_ORIGIN, group, NAME)),
                        read.headRepository(), "the head repository is the fork"),
                () -> assertEquals(3, server.getRequestCount(), "no target project read is sent"));
    }

    @Test
    @DisplayName("prView reads a fork with collaboration and Developer group access on the target as writable")
    void forkWithCollaborationAndDeveloperAccessIsWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        int forkId = forkId(fixture);
        // a fork in a subgroup: a namespace of two generated segments
        String group = forkGroup() + "/" + forkGroup();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", forkId, true));
        primeProject(forkId, projectBody(group + "/" + NAME, null, null));
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, null, DEVELOPER));

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertAll("the fork with collaboration",
                () -> assertTrue(read.headWritable(), "collaboration and Developer access: writable"),
                () -> assertEquals(Optional.of(new RepositoryRef(FORGE, WEB_ORIGIN, group, NAME)),
                        read.headRepository(), "the head repository is the nested fork"));
    }

    @Test
    @DisplayName("prView reads a fork with collaboration but Reporter access on the target as not writable")
    void forkWithCollaborationBelowDeveloperIsNotWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        int forkId = forkId(fixture);
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", forkId, true));
        primeProject(forkId, projectBody(forkGroup() + "/" + NAME, MAINTAINER, null));
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, REPORTER, null));

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertFalse(read.headWritable(), "Reporter access on the target is not writable");
    }

    @ParameterizedTest(name = "access level {0}")
    @DisplayName("prView reads a same-project head below Developer access as not writable")
    @ValueSource(ints = {5, 10, 20})
    // the access levels are GitLab's wire format: Minimal, Guest, Reporter
    void accessBelowDeveloperIsNotWritable(int level, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeSameProject(fixture, level);

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertFalse(read.headWritable(), "an access level below 30 is not writable");
    }

    @Test
    @DisplayName("prView reads a head as not writable when neither access level is present")
    void absentAccessLevelIsNotWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false));
        primeProject(fixture.targetProjectId(), Map.of("path_with_namespace", PROJECT_PATH));

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertFalse(read.headWritable(), "an absent access level reads as not writable");
    }

    @Test
    @DisplayName("prView reads a source project GitLab no longer names as absent and not writable")
    void unnamedSourceProjectIsNotWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", null, true));

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertAll("the unnamed source project",
                () -> assertTrue(read.headRepository().isEmpty(), "an unnamed source project is absent"),
                () -> assertFalse(read.headWritable(), "an unnamed source project is not writable"),
                () -> assertEquals(2, server.getRequestCount(), "no project read is sent without a source"));
    }

    @Test
    @DisplayName("prView reads a deleted source project as absent and not writable")
    void deletedSourceProjectIsNotWritable(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        int forkId = forkId(fixture);
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", forkId, true));
        prime(PROJECTS_PATH + "/" + forkId, json(404, Map.of("message", remoteText())));

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertAll("the deleted source project",
                () -> assertTrue(read.headRepository().isEmpty(), "a deleted source project is absent"),
                () -> assertFalse(read.headWritable(), "a deleted source project is not writable"));
    }

    @Test
    @DisplayName("prView answers a source project path of one segment with FAILED")
    void refusesSourceProjectWithoutGroup(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        int forkId = forkId(fixture);
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", forkId, false));
        primeProject(forkId, projectBody(Generators.letterStrings(3, 10).next(), MAINTAINER, null));

        var result = provider(server).prView(MERGE_REQUEST);

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a path without a group is a failure");
    }

    @Test
    @DisplayName("prView reports a diff list cut by the page cap as PAGE_CAP")
    void reportsPageCap(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeSameProject(fixture, DEVELOPER);
        String next = "http://" + server.getHostName() + ":" + server.getPort() + DIFFS_PATH
                + "?per_page=100&page=2";
        prime(DIFFS_PATH, new MockResponse.Builder().code(200).addHeader("Content-Type", "application/json")
                .addHeader("Link", "<" + next + ">; rel=\"next\"").body(Json.write(diffsBody(fixture.paths())))
                .build());

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertAll("the capped list",
                () -> assertEquals(PullRequest.PathCompleteness.PAGE_CAP, read.pathCompleteness(),
                        "a list cut by the page cap is PAGE_CAP"),
                () -> assertEquals(GitLabClient.MAX_PAGES * fixture.paths().size(), read.changedPaths().size(),
                        "every page up to the cap is kept"));
    }

    @ParameterizedTest(name = "changes_count {0} with page cap {1} is {2}")
    @DisplayName("prView names GitLab's diff limit as PROVIDER_RESULT_CAP, after the local PAGE_CAP")
    @CsvSource({"'1000+', false, PROVIDER_RESULT_CAP", "'1000+', true, PAGE_CAP"})
    // "1000+" is GitLab's wire format for a list its diff limit capped; the outcome names are the contract's
    void reportsProviderResultCap(String changesCount, boolean pageCapped, PullRequest.PathCompleteness expected,
            MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        var mergeRequest = mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false);
        mergeRequest.put("changes_count", changesCount);
        primeMergeRequest(fixture, mergeRequest);
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, DEVELOPER, null));
        if (pageCapped) {
            String next = "http://" + server.getHostName() + ":" + server.getPort() + DIFFS_PATH
                    + "?per_page=100&page=2";
            prime(DIFFS_PATH, new MockResponse.Builder().code(200).addHeader("Content-Type", "application/json")
                    .addHeader("Link", "<" + next + ">; rel=\"next\"").body(Json.write(diffsBody(fixture.paths())))
                    .build());
        }

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertAll("the completeness of changes_count " + changesCount,
                () -> assertEquals(expected, read.pathCompleteness(), "the completeness follows the caps"),
                () -> assertFalse(read.changedPaths().isEmpty(), "the listed paths are kept"));
    }

    @ParameterizedTest(name = "changes_count {0} over three entries is {1}")
    @DisplayName("prView reads a list as complete only for a plain changes_count its three entries reach")
    @CsvSource(nullValues = "absent", value = {"'87+', PROVIDER_RESULT_CAP", "'3000+', PROVIDER_RESULT_CAP",
            "'', PROVIDER_RESULT_CAP", "absent, PROVIDER_RESULT_CAP", "'4', PROVIDER_RESULT_CAP",
            "'3 ', PROVIDER_RESULT_CAP", "'99999999999', PROVIDER_RESULT_CAP", "'3', COMPLETE", "'2', COMPLETE"})
    // the values are GitLab's wire format of changes_count: "<n>+" for a list one of its limits cut, empty while it
    // still counts; the outcome names are the contract's
    void readsOnlyAReachedPlainCountAsComplete(@Nullable String changesCount,
            PullRequest.PathCompleteness expected, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        var mergeRequest = mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false);
        mergeRequest.put("changes_count", changesCount);
        prime(MERGE_REQUEST_PATH, json(200, mergeRequest));
        prime(DIFFS_PATH, json(200, diffsBody(Generators.asCollectionGenerator(
                Generators.letterStrings(5, 20)).set(3).stream().toList())));
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, DEVELOPER, null));

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertAll("the completeness of changes_count " + changesCount,
                () -> assertEquals(expected, read.pathCompleteness(), "only a reached count is complete"),
                () -> assertEquals(3, read.changedPaths().size(), "the three listed paths are kept"));
    }

    @ParameterizedTest(name = "HTTP {0} is {1}")
    @DisplayName("prView maps a refused merge-request read by its status")
    @CsvSource({"404, NOT_FOUND", "403, PERMISSION_DENIED", "500, FAILED"})
    // the statuses and outcome names are the HTTP and contract vocabulary
    void mapsRefusedRead(int status, Result.Outcome expected, MockWebServer server) {
        prime(MERGE_REQUEST_PATH, json(status, Map.of("message", Generators.letterStrings(5, 20).next())));

        var result = provider(server).prView(MERGE_REQUEST);

        assertAll("the refused read",
                () -> assertEquals(expected, result.outcome(), "the status is mapped to its outcome"),
                () -> assertEquals(1, server.getRequestCount(), "nothing is read after a refused read"));
    }

    @Test
    @DisplayName("prView passes a rate limit through with its reset instant")
    void reportsMergeRequestRateLimit(MockWebServer server) {
        int seconds = Generators.integers(30, 3600).next();
        // the Retry-After header is the HTTP wire format GitLab answers a rate limit with
        prime(MERGE_REQUEST_PATH, new MockResponse.Builder().code(429)
                .addHeader("Retry-After", String.valueOf(seconds)).body("{\"message\":\"Too many requests\"}").build());

        Instant before = Instant.now();
        var result = provider(server).prView(MERGE_REQUEST);
        Instant after = Instant.now();
        Instant reset = result.resetAt();

        assertAll("the rate limit",
                () -> assertEquals(Result.Outcome.RATE_LIMITED, result.outcome(), "the limit is an outcome"),
                () -> assertFalse(reset.isBefore(before.plusSeconds(seconds)),
                        "the reset is no earlier than Retry-After"),
                () -> assertFalse(reset.isAfter(after.plusSeconds(seconds)),
                        "the reset is no later than Retry-After"));
    }

    @ParameterizedTest
    @DisplayName("prView answers a malformed merge-request body with FAILED, never an exception")
    @ValueSource(strings = {"this is not json", "{}", "{\"state\":\"opened\",\"title\":\"A title\"}",
            "{\"state\":\"draft\",\"title\":\"A title\",\"target_branch\":\"main\",\"source_branch\":\"topic\","
                    + "\"sha\":\"abc\",\"target_project_id\":1}"})
    // recorded-shape fixtures of an unusable merge-request body
    void refusesMalformedMergeRequest(String body, MockWebServer server) {
        prime(MERGE_REQUEST_PATH, new MockResponse.Builder().code(200).body(body).build());

        var result = provider(server).prView(MERGE_REQUEST);

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a malformed body is a failure");
    }

    @Test
    @DisplayName("prView answers a diffs page that is no JSON array with FAILED")
    void refusesMalformedDiffs(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeSameProject(fixture, DEVELOPER);
        prime(DIFFS_PATH, json(200, Map.of("new_path", fixture.paths().getFirst())));

        var result = provider(server).prView(MERGE_REQUEST);

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a diffs page without an array fails");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {".gitlab-ci.yml", "sub/CLAUDE.md"})
    @DisplayName("prView names a renamed file with its new and its old path, and any other file once")
    void readsBothPathsOfARename(String oldPath, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        // old_path, new_path and renamed_file are the members GitLab answers a diff with
        primeSameProjectWithDiffs(fixture, List.of(
                Map.of("old_path", oldPath, "new_path", "docs/moved.txt", "renamed_file", true),
                Map.of("old_path", "src/Main.java", "new_path", "src/Main.java", "renamed_file", false)));

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertAll("the renamed file",
                () -> assertEquals(List.of("docs/moved.txt", oldPath, "src/Main.java"), read.changedPaths(),
                        "both paths of the rename are named"),
                () -> assertEquals(PullRequest.PathCompleteness.COMPLETE, read.pathCompleteness(),
                        "the list is the whole one"));
    }

    @Test
    @DisplayName("prView keeps a file name of white space alone, which git allows")
    void blankFileNames(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeSameProjectWithDiffs(fixture,
                List.of(Map.of("new_path", "docs/moved.txt", "old_path", " ", "renamed_file", true),
                        Map.of("new_path", "\t", "old_path", "\t")));

        var read = provider(server).prView(MERGE_REQUEST);

        assertAll("the blank names",
                () -> assertEquals(Result.Outcome.OK, read.outcome(), "the list should be read"),
                () -> assertEquals(List.of("docs/moved.txt", " ", "\t"), read.value().changedPaths(),
                        "every path should be named"),
                () -> assertEquals(PullRequest.PathCompleteness.COMPLETE, read.value().pathCompleteness(),
                        "the list should be the whole one"));
    }

    @Test
    @DisplayName("prView never takes a list with a rename that names no old path for the whole one")
    void renameWithoutOldPath(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        // the count names the one entry, so only the missing old path keeps the list from being whole
        primeSameProjectWithDiffs(fixture, List.of(Map.of("new_path", "docs/moved.txt", "renamed_file", true)));

        PullRequest read = provider(server).prView(MERGE_REQUEST).value();

        assertEquals(PullRequest.PathCompleteness.PROVIDER_RESULT_CAP, read.pathCompleteness(),
                "the old path is missing from the list");
    }

    @Test
    @DisplayName("prView answers a diff without a new path with FAILED, never a shortened COMPLETE list")
    void refusesDiffWithoutNewPath(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        String remote = remoteText();
        primeSameProject(fixture, DEVELOPER);
        prime(DIFFS_PATH, json(200, List.of(Map.of("old_path", fixture.paths().getFirst(), "new_path",
                fixture.paths().getFirst()), Map.of("old_path", remote))));

        var result = provider(server).prView(MERGE_REQUEST);

        assertAll("the diff without a new path",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "a dropped diff is a failure"),
                () -> assertTrue(result.detail().contains("new path"), "the reason names the missing member"),
                () -> assertFalse(result.detail().contains(remote), "the reason carries no remote text"),
                () -> assertEquals(2, server.getRequestCount(), "no project read follows the failed diffs read"));
    }

    @ParameterizedTest(name = "HTTP {0} is {1}")
    @DisplayName("prView propagates a failing source project read of a fork other than 404")
    @CsvSource({"403, PERMISSION_DENIED", "500, FAILED"})
    // the statuses and outcome names are the HTTP and contract vocabulary
    void propagatesFailingSourceProjectRead(int status, Result.Outcome expected, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        int forkId = forkId(fixture);
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", forkId, true));
        prime(PROJECTS_PATH + "/" + forkId, json(status, Map.of("message", Generators.letterStrings(5, 20).next())));

        var result = provider(server).prView(MERGE_REQUEST);

        assertAll("the failing source project read",
                () -> assertEquals(expected, result.outcome(), "the failure is propagated as it is"),
                () -> assertEquals(3, server.getRequestCount(), "no target project read follows the failure"));
    }

    @ParameterizedTest(name = "HTTP {0} is {1}")
    @DisplayName("prView answers a failing target project read of a collaborating fork as a failure")
    @CsvSource({"404, FAILED", "403, PERMISSION_DENIED", "500, FAILED"})
    // the statuses and outcome names are the HTTP and contract vocabulary
    void failsOnFailingTargetProjectRead(int status, Result.Outcome expected, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        int forkId = forkId(fixture);
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", forkId, true));
        primeProject(forkId, projectBody(forkGroup() + "/" + NAME, MAINTAINER, null));
        prime(PROJECTS_PATH + "/" + fixture.targetProjectId(),
                json(status, Map.of("message", Generators.letterStrings(5, 20).next())));

        var result = provider(server).prView(MERGE_REQUEST);

        assertAll("the failing target project read",
                () -> assertEquals(expected, result.outcome(), "the target read failure is not a value"),
                () -> assertEquals(4, server.getRequestCount(), "the target project read was the last request"));
    }

    @Test
    @DisplayName("prView maps a refused diffs read")
    void mapsRefusedDiffs(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeSameProject(fixture, DEVELOPER);
        prime(DIFFS_PATH, json(403, Map.of("message", remoteText())));

        var result = provider(server).prView(MERGE_REQUEST);

        assertEquals(Result.Outcome.PERMISSION_DENIED, result.outcome(), "a refused diffs read is mapped");
    }

    @Test
    @DisplayName("prView answers a 404 of the diffs of an existing merge request with FAILED, not NOT_FOUND")
    void notFoundDiffsAreFailed(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        String remote = remoteText();
        primeSameProject(fixture, DEVELOPER);
        prime(DIFFS_PATH, json(404, Map.of("message", remote)));

        var result = provider(server).prView(MERGE_REQUEST);

        assertAll("the missing diffs endpoint",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(),
                        "an existing merge request is never not found"),
                () -> assertTrue(result.detail().contains("15.7"), "the reason names the GitLab version"),
                () -> assertFalse(result.detail().contains(remote), "the reason carries no remote text"),
                () -> assertEquals(2, server.getRequestCount(), "no project read follows the failed diffs read"));
    }

    @Test
    @DisplayName("prView answers a 404 of a project of an existing merge request with FAILED, not NOT_FOUND")
    void notFoundProjectIsFailed(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        String remote = remoteText();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false));
        prime(PROJECTS_PATH + "/" + fixture.targetProjectId(), json(404, Map.of("message", remote)));

        var result = provider(server).prView(MERGE_REQUEST);

        assertAll("the hidden target project",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(),
                        "an existing merge request is never not found"),
                () -> assertTrue(result.detail().contains("project"), "the reason names the project read"),
                () -> assertFalse(result.detail().contains(remote), "the reason carries no remote text"));
    }

    @ParameterizedTest(name = "source project path {0}")
    @DisplayName("prView refuses a source project path with a segment that is no plain segment with FAILED")
    @ValueSource(strings = {"group/..", "../pm", "group//pm", "group/pm name", "group/pm%2Fx"})
    // path-traversal, empty-segment, blank and escape values are the adversarial contract of a project path segment
    void refusesSourceProjectPathWithInvalidSegment(String path, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        int forkId = forkId(fixture);
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", forkId, false));
        primeProject(forkId, projectBody(path, MAINTAINER, null));

        var result = provider(server).prView(MERGE_REQUEST);

        assertAll("the refused source project path",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "an invalid segment is a failure"),
                () -> assertTrue(result.detail().contains("source project"), "the reason names the source"),
                () -> assertEquals(3, server.getRequestCount(), "no request is built from the remote path"));
    }

    @Test
    @DisplayName("prView maps a refused project read")
    void mapsRefusedProjectRead(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false));
        prime(PROJECTS_PATH + "/" + fixture.targetProjectId(), json(401, Map.of("message", remoteText())));

        var result = provider(server).prView(MERGE_REQUEST);

        assertEquals(Result.Outcome.AUTH_FAILED, result.outcome(), "a refused project read is mapped");
    }

    @Test
    @DisplayName("prView answers a project body without a path with FAILED")
    void refusesProjectWithoutPath(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false));
        primeProject(fixture.targetProjectId(), Map.of("permissions", Map.of()));

        var result = provider(server).prView(MERGE_REQUEST);

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a project without a path is a failure");
    }

    @ParameterizedTest(name = "{0} on {1}")
    @DisplayName("prView refuses a merge request of another origin or forge before sending")
    @CsvSource({"gitlab, https://gitlab.example.com", "github, https://gitlab.com", "forgejo, https://gitlab.com"})
    // the forge ids and origins are the contract's provider ids and web origins
    void refusesForeignMergeRequest(String forge, String origin, MockWebServer server) {
        var foreign = new PullRequestRef(new RepositoryRef(forge, origin, OWNER, NAME), MERGE_REQUEST.number());

        var result = provider(server).prView(foreign);

        assertAll("the foreign merge request",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a foreign merge request is refused"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for it"));
    }

    /** The merge-train read of the fixture project, without its query (the dispatcher keys on the path). */
    private static final String TRAIN_PATH = "/projects/cuioss%2Fpm/merge_trains";

    /** @return the rows of the shared observation table, as the parameter source of the walk */
    static Stream<PullRequestObservationRows.Row> observationRows() {
        return PullRequestObservationRows.rows().stream();
    }

    /** @return GitLab's state name of a contract state (its wire format) */
    private static String gitlabState(PullRequest.State state) {
        return switch (state) {
            case OPEN -> "opened";
            case MERGED -> "merged";
            case CLOSED -> "closed";
        };
    }

    /** @return GitLab's detailed merge status of a three-valued behind; {@code null} for an answer without it */
    private static @Nullable String gitlabMergeStatus(@Nullable Boolean behind) {
        if (behind == null) {
            return null;
        }
        return behind ? "need_rebase" : "mergeable";
    }

    /** @return a fixture whose recorded response carries the row's base, head commit and author */
    private static PullRequestFixture fixtureOf(PullRequestObservationRows.Row row) {
        var generated = CiGenerators.pullRequests().next();
        return PullRequestFixture.builder().title(generated.title()).body(generated.body()).author(row.author())
                .baseBranch(row.baseBranch()).headBranch(generated.headBranch()).headSha(row.headSha())
                .paths(generated.paths()).targetProjectId(generated.targetProjectId()).build();
    }

    /** Primes the merge train the row's queue state needs: a car, a refused read, or an empty list. */
    private void primeTrain(PullRequestObservationRows.Row row, String branch) {
        if (!Boolean.TRUE.equals(row.mergeQueueRequired())) {
            return;
        }
        String path = TRAIN_PATH + "/" + branch;
        switch (row.queueState()) {
            case QUEUED -> prime(path,
                    json(200, List.of(Map.of("merge_request", Map.of("iid", MERGE_REQUEST.number())))));
            case UNOBSERVABLE -> prime(path, json(403, Map.of("message", "Forbidden")));
            default -> prime(path, json(200, List.of()));
        }
    }

    @ParameterizedTest(name = "detailed_merge_status {0} is behind {1}")
    @DisplayName("prObserve walks every detailed_merge_status the adapter names")
    @CsvSource({"need_rebase, true", "mergeable, null", "approvals_syncing, null", "blocked_status, null",
            "checking, null", "ci_must_pass, null", "ci_still_running, null", "commits_status, null",
            "conflict, null", "discussions_not_resolved, null", "draft_status, null", "external_status_checks, null",
            "jira_association_missing, null", "locked_lfs_files, null", "locked_paths, null",
            "merge_request_blocked, null", "merge_time, null", "not_approved, null", "not_open, null",
            "preparing, null", "requested_changes, null", "security_policy_pipeline_check, null",
            "security_policy_violations, null", "status_checks_must_pass, null", "title_regex, null",
            "unchecked, null"})
    // the status names are GitLab's wire format; the second cell is the three-valued answer, null the answered absence
    void mapsBehindThreeValued(String mergeStatus, String expected, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false,
                mergeStatus, null, fixture.author()));
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, DEVELOPER, null, Boolean.FALSE));

        var observation = provider(server).prObserve(MERGE_REQUEST).value();

        assertEquals(expected, String.valueOf(observation.behind()), "the merge status maps the behind value");
    }

    /** @return the adapter's own catalogue, as the parameter source of the parity walk */
    static Stream<GitLabCiProvider.StatusAnswer> catalogueAnswers() {
        return GitLabCiProvider.statusAnswers().stream();
    }

    @ParameterizedTest(name = "{0} is behind {1}")
    @DisplayName("prObserve answers every status the adapter's catalogue names")
    @MethodSource("catalogueAnswers")
    // the walk is derived from the catalogue, so a status added to the adapter is exercised here without an edit;
    // the documented answers stay pinned independently by the CsvSource above and by GitLabMergeStatusTest
    void walksTheCatalogueThroughTheAdapter(GitLabCiProvider.StatusAnswer answer, MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false,
                answer.status(), null, fixture.author()));
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, DEVELOPER, null, Boolean.FALSE));

        var observation = provider(server).prObserve(MERGE_REQUEST).value();

        assertEquals(answer.behind(), observation.behind(),
                "every named status answers the catalogue's behind");
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("prObserve and prView walk a row of the shared observation table")
    @MethodSource("observationRows")
    void walksTheSharedObservationTable(PullRequestObservationRows.Row row, MockWebServer server) {
        var fixture = fixtureOf(row);
        primeMergeRequest(fixture, mergeRequestBody(fixture, gitlabState(row.prState()),
                fixture.targetProjectId(), false, gitlabMergeStatus(row.behind()), row.mergeCommitSha(),
                row.author()));
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, DEVELOPER, null,
                row.mergeQueueRequired()));
        primeTrain(row, fixture.baseBranch());
        var subject = provider(server);
        Instant before = Instant.now();

        var observation = subject.prObserve(MERGE_REQUEST).value();
        var pullRequest = subject.prView(MERGE_REQUEST).value();

        Instant after = Instant.now();
        // Fallback taken (ADR 014): GitLab maps only need_rebase -> true; mergeable does not assert behind == false
        Boolean expectedBehind = Boolean.TRUE.equals(row.behind()) ? Boolean.TRUE : null;
        assertAll("the row " + row.name(),
                () -> assertEquals(row.prState(), observation.prState(), "the row's state is observed"),
                () -> assertEquals(row.baseBranch(), observation.baseBranch(), "the row's base is observed"),
                () -> assertEquals(row.queueState(), observation.queueState(), "the row's queue state is observed"),
                () -> assertEquals(expectedBehind, observation.behind(), "the row's behind value is observed"),
                () -> assertEquals(row.mergeQueueRequired(), observation.mergeQueueRequired(),
                        "the row's queue requirement is observed"),
                () -> assertEquals(Optional.ofNullable(row.mergeCommitSha()), observation.mergeCommit(),
                        "the row's merge commit is observed"),
                () -> assertEquals(row.headSha(), observation.headSha(), "the row's head commit is observed"),
                () -> assertFalse(observation.observedAt().isBefore(before), "the read is stamped after it began"),
                () -> assertFalse(observation.observedAt().isAfter(after), "the read is stamped before it ended"),
                () -> assertEquals(row.author(), pullRequest.author(), "the row's author is read by the view"));
    }

    @Test
    @DisplayName("prObserve re-reads the merge request and its project on every call")
    void rereadsTheMergeRequestOnEveryCall(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeSameProject(fixture, DEVELOPER);
        var subject = provider(server);

        subject.prObserve(MERGE_REQUEST);
        subject.prObserve(MERGE_REQUEST);

        assertEquals(4, server.getRequestCount(), "each call reads the merge request and its project");
    }

    @Test
    @DisplayName("prObserve reads a car found on a page-capped train as QUEUED")
    void cutTrainWithCarIsQueued(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMergeRequest(fixture, mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false));
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, DEVELOPER, null, Boolean.TRUE));
        prime(TRAIN_PATH + "/" + fixture.baseBranch(), new MockResponse.Builder().code(200)
                .addHeader("Content-Type", "application/json")
                .addHeader("Link", "<https://elsewhere.invalid/merge_trains?page=2>; rel=\"next\"")
                .body(Json.write(List.of(Map.of("merge_request", Map.of("iid", MERGE_REQUEST.number()))))).build());

        var observation = provider(server).prObserve(MERGE_REQUEST).value();

        assertEquals(PullRequestObservation.QueueState.QUEUED, observation.queueState(),
                "the found car is the value, before the read's completeness");
    }

    @ParameterizedTest(name = "{0}, trains {1}, train {2} is {3}")
    @DisplayName("prObserve reads the queue state across the states, settings and train answers")
    @CsvSource({"opened, enabled, car, QUEUED", "opened, enabled, empty, NOT_QUEUED",
            "opened, enabled, cut, UNOBSERVABLE", "opened, enabled, refused, UNOBSERVABLE",
            "merged, enabled, car, QUEUED", "merged, enabled, empty, NOT_QUEUED",
            "merged, enabled, cut, NOT_QUEUED", "merged, enabled, refused, NOT_QUEUED",
            "closed, enabled, car, QUEUED", "closed, enabled, cut, NOT_QUEUED",
            "opened, disabled, none, NOT_QUEUED", "closed, disabled, none, NOT_QUEUED",
            "opened, absent, none, UNOBSERVABLE", "merged, absent, none, NOT_QUEUED",
            "closed, absent, none, NOT_QUEUED"})
    // the states are GitLab's wire format and the queue states the contract's; enabled, disabled and absent are the
    // three answers of the project's train setting, car, empty, cut and refused those of the train read, none no read
    void readsEveryStateSettingAndTrain(String state, String trains, String train, String expected,
            MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        primeMergeRequest(fixture, mergeRequestBody(fixture, state, fixture.targetProjectId(), false));
        primeProject(fixture.targetProjectId(), projectBody(PROJECT_PATH, DEVELOPER, null, switch (trains) {
            case "enabled" -> Boolean.TRUE;
            case "disabled" -> Boolean.FALSE;
            default -> null;
        }));
        primeTrainVariant(fixture.baseBranch(), train);

        var observation = provider(server).prObserve(MERGE_REQUEST).value();

        assertEquals(PullRequestObservation.QueueState.valueOf(expected), observation.queueState(),
                "the state, the train setting and the train decide");
    }

    /** Primes one of the train read's four answers: a car, an empty list, a cut read, or a refusal. */
    private void primeTrainVariant(String branch, String train) {
        String path = TRAIN_PATH + "/" + branch;
        switch (train) {
            case "car" -> prime(path, json(200,
                    List.of(Map.of("merge_request", Map.of("iid", MERGE_REQUEST.number())))));
            case "empty" -> prime(path, json(200, List.of()));
            case "cut" -> prime(path, new MockResponse.Builder().code(200)
                    .addHeader("Content-Type", "application/json")
                    .addHeader("Link", "<https://elsewhere.invalid/merge_trains?page=2>; rel=\"next\"")
                    .body(Json.write(List.of())).build());
            case "refused" -> prime(path, json(403, Map.of("message", "Forbidden")));
            default -> {
                // the project states no train setting, so no train is read
            }
        }
    }

    @Test
    @DisplayName("prObserve refuses a merge request without its author as FAILED")
    void refusesObservationWithoutAuthor(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        var body = mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false);
        body.remove("author");
        primeMergeRequest(fixture, body);

        var result = provider(server).prObserve(MERGE_REQUEST);

        assertAll("the missing author",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "an absent author is no default"),
                () -> assertEquals(1, server.getRequestCount(), "nothing is read after the failed read"));
    }

    @Test
    @DisplayName("prView refuses a merge request without its author as FAILED")
    void refusesViewWithoutAuthor(MockWebServer server) {
        var fixture = CiGenerators.pullRequests().next();
        var body = mergeRequestBody(fixture, "opened", fixture.targetProjectId(), false);
        body.remove("author");
        primeMergeRequest(fixture, body);

        var result = provider(server).prView(MERGE_REQUEST);

        assertEquals(Result.Outcome.FAILED, result.outcome(), "an absent author is no defaulted login");
    }

    @Test
    @DisplayName("prObserve answers a merge request GitLab does not know with NOT_FOUND")
    void unknownMergeRequestIsNotFound(MockWebServer server) {
        prime(MERGE_REQUEST_PATH, json(404, Map.of("message", "404 Not found")));

        var result = provider(server).prObserve(MERGE_REQUEST);

        assertEquals(Result.Outcome.NOT_FOUND, result.outcome(), "an absent merge request is not a failure");
    }

    @Test
    @DisplayName("prObserve refuses a merge request of another origin before sending")
    void refusesForeignObservation(MockWebServer server) {
        var foreign = new PullRequestRef(new RepositoryRef(FORGE, "https://gitlab.example.com", OWNER, NAME),
                MERGE_REQUEST.number());

        var result = provider(server).prObserve(foreign);

        assertAll("the foreign observation",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a foreign origin is refused"),
                () -> assertEquals(0, server.getRequestCount(), "no request is sent for it"));
    }

    /** The group of the granted reads the tests prime (contract: the primed paths name it). */
    private static final String GRANT_GROUP = "acme";
    /** The granted target of {@value #GRANT_GROUP}'s group. */
    private static final GrantedTarget GRANT = GrantedTarget.organisation(GRANT_GROUP);
    /** The group project read (contract: GitLab's URL grammar and page size). */
    private static final String GROUP_PROJECTS_PATH = "/groups/" + GRANT_GROUP
            + "/projects?include_subgroups=true&with_shared=false&per_page=100";
    /** The group code search (contract: GitLab's URL grammar and page size). */
    private static final String GROUP_SEARCH_PATH =
            "/groups/" + GRANT_GROUP + "/search?scope=blobs&search=needle&per_page=100";
    /** The project path of {@link #REPOSITORY} as GitLab encodes it in a URL. */
    private static final String PROJECT_API_PATH = "/projects/cuioss%2Fpm";
    /** The label read of {@link #REPOSITORY} (contract: GitLab's URL grammar and page size). */
    private static final String LABELS_PATH = PROJECT_API_PATH + "/labels?per_page=100";
    /** The tree read of the directory a file read classifies its entry in (contract: GitLab's URL grammar). */
    private static final String TREE_PATH = PROJECT_API_PATH + "/repository/tree?ref=main&path=src&per_page=100";
    /** The file read of {@code src/Main.java} (contract: the path is URL-encoded as one segment). */
    private static final String FILE_PATH = PROJECT_API_PATH + "/repository/files/src%2FMain.java?ref=main";
    /** The project id a search match names (contract: the id is opaque). */
    private static final String MATCHED_PROJECT_ID = "4242";

    /** @return one project row of the group read (contract: GitLab's wire member) */
    private static String projectRow(String pathWithNamespace) {
        return "{\"path_with_namespace\":\"" + pathWithNamespace + "\"}";
    }

    /** @return one tree entry (contract: GitLab's wire members, with the mode the entry classifier reads) */
    private static String treeEntry(String name, String type, String mode) {
        return "{\"id\":\"blob1\",\"name\":\"" + name + "\",\"type\":\"" + type + "\",\"path\":\"src/" + name
                + "\",\"mode\":\"" + mode + "\"}";
    }

    /** @return one search match (contract: GitLab's wire members) */
    private static String searchRow(String projectId, String path, String data) {
        return "{\"project_id\":" + projectId + ",\"path\":\"" + path + "\",\"data\":\"" + data + "\"}";
    }

    /** @return a file answer (contract: GitLab's wire members) */
    private static String fileBody(String encoding, String content) {
        return "{\"file_path\":\"src/Main.java\",\"encoding\":\"" + encoding + "\",\"content\":\"" + content
                + "\",\"blob_id\":\"blob1\",\"ref\":\"main\"}";
    }

    @Test
    @DisplayName("orgRepos reads the projects of a group")
    void orgReposReadsGroupProjects(MockWebServer server) {
        granted.on("GET", GROUP_PROJECTS_PATH,
                Routing.json(200, "[" + projectRow("acme/one") + "," + projectRow("acme/sub/two") + "]"));
        var provider = provider(server);

        Result<OrganisationRepositories> result = provider.orgRepos(GRANT);

        assertAll("the group project list",
                () -> assertTrue(result.isOk(), "the group read answers with a value"),
                () -> assertTrue(result.complete(), "a whole group result is complete"),
                () -> assertEquals(List.of(new RepositoryRef(FORGE, WEB_ORIGIN, "acme", "one"),
                                new RepositoryRef(FORGE, WEB_ORIGIN, "acme/sub", "two")), result.value().repositories(),
                        "the group path is split into owner and name"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "a whole page of projects is complete"));
    }

    @Test
    @DisplayName("orgRepos answers a group the credential cannot see as not_visible")
    void orgReposNotVisible(MockWebServer server) {
        granted.on("GET", GROUP_PROJECTS_PATH, Routing.json(404, "{\"message\":\"404 Group Not Found\"}"));
        var provider = provider(server);

        Result<OrganisationRepositories> result = provider.orgRepos(GRANT);

        assertAll("the invisible group",
                () -> assertTrue(result.isOk(), "an invisible group is no error"),
                () -> assertFalse(result.complete(), "an invisible group result is false"),
                () -> assertEquals(CheckRuns.Completeness.NOT_VISIBLE, result.value().completeness(),
                        "a group out of sight is not_visible"),
                () -> assertTrue(result.value().repositories().isEmpty(), "no project is claimed for it"));
    }

    @Test
    @DisplayName("orgRepos reports a group list beyond the page bound as page_cap and incomplete Result")
    void orgReposPageCap(MockWebServer server) {
        granted.on("GET", GROUP_PROJECTS_PATH,
                Routing.response(200, "[" + projectRow("acme/one") + "]",
                        Map.of("Content-Type", "application/json",
                                "Link", "<https://other.example/next>; rel=\"next\"")));
        var provider = provider(server);

        Result<OrganisationRepositories> result = provider.orgRepos(GRANT);

        assertAll("the cut group list",
                () -> assertTrue(result.isOk(), "a cut group read answers with a value"),
                () -> assertFalse(result.complete(), "a cut group result is incomplete"),
                () -> assertEquals(CheckRuns.Completeness.PAGE_CAP, result.value().completeness(),
                        "a list cut by the page bound is page_cap"));
    }

    @Test
    @DisplayName("labels reads the label list of the repository")
    void labelsReadsTheList(MockWebServer server) {
        String first = Generators.letterStrings(3, 8).next();
        String second = Generators.letterStrings(3, 8).next();
        granted.on("GET", LABELS_PATH,
                Routing.json(200, "[{\"name\":\"" + first + "\"},{\"name\":\"" + second + "\"}]"));

        Result<RepositoryLabels> result = provider(server).labels(GrantedTarget.repository(REPOSITORY));

        assertAll("the label list",
                () -> assertEquals(List.of(first, second), result.value().labels(),
                        "the label names are read in order"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "a whole page of labels is complete"));
    }

    @Test
    @DisplayName("repoFile reads one file at a ref with its blob identity")
    void repoFileReadsOneFile(MockWebServer server) {
        granted.on("GET", TREE_PATH, Routing.json(200, "[" + treeEntry("Main.java", "blob", "100644") + "]"));
        granted.on("GET", FILE_PATH, Routing.json(200, fileBody("base64", "aGVsbG8=")));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertAll("the file read",
                () -> assertTrue(result.isOk(), "the file read answers with a value"),
                () -> assertEquals("hello", result.value().content(), "the base64 content is decoded"),
                () -> assertEquals("blob1", result.value().objectId(), "the blob identity is carried"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "a blob the forge returned inline is complete"));
    }

    @Test
    @DisplayName("repoFile answers a directory as a closed refusal")
    void repoFileRefusesADirectory(MockWebServer server) {
        granted.on("GET", TREE_PATH, Routing.json(200, "[" + treeEntry("Main.java", "tree", "040000") + "]"));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertAll("the directory refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a directory is a refusal"),
                () -> assertEquals(RepositoryFile.Refusal.DIRECTORY.detail(), result.detail(),
                        "the refusal is the closed directory value"));
    }

    @Test
    @DisplayName("repoFile answers a symbolic link as a closed refusal")
    void repoFileRefusesASymbolicLink(MockWebServer server) {
        granted.on("GET", TREE_PATH, Routing.json(200, "[" + treeEntry("Main.java", "blob", "120000") + "]"));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertAll("the link refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a symbolic link is a refusal"),
                () -> assertEquals(RepositoryFile.Refusal.SYMBOLIC_LINK.detail(), result.detail(),
                        "a link is never followed"));
    }

    @Test
    @DisplayName("repoFile answers a submodule as a closed refusal")
    void repoFileRefusesASubmodule(MockWebServer server) {
        granted.on("GET", TREE_PATH, Routing.json(200, "[" + treeEntry("Main.java", "commit", "160000") + "]"));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertAll("the submodule refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a submodule is a refusal"),
                () -> assertEquals(RepositoryFile.Refusal.SUBMODULE.detail(), result.detail(),
                        "a submodule is never followed"));
    }

    @Test
    @DisplayName("repoFile answers a ref that does not resolve as NOT_FOUND")
    void repoFileRefNotFound(MockWebServer server) {
        granted.on("GET", TREE_PATH, Routing.json(404, "{\"message\":\"404 Tree Not Found\"}"));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertEquals(Result.Outcome.NOT_FOUND, result.outcome(), "an unresolved ref is not found");
    }

    @Test
    @DisplayName("repoFile answers a file beyond the inline content as provider_result_cap")
    void repoFileOversized(MockWebServer server) {
        granted.on("GET", TREE_PATH, Routing.json(200, "[" + treeEntry("Main.java", "blob", "100644") + "]"));
        granted.on("GET", FILE_PATH, Routing.json(200, fileBody("none", "")));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertAll("the oversized file",
                () -> assertTrue(result.isOk(), "an oversized file is a value, not a cut file"),
                () -> assertFalse(result.complete(), "an oversized file result is incomplete"),
                () -> assertEquals(CheckRuns.Completeness.PROVIDER_RESULT_CAP, result.value().completeness(),
                        "a file without inline content is provider_result_cap"),
                () -> assertTrue(result.value().content().isEmpty(), "no content is claimed for it"));
    }

    @Test
    @DisplayName("repoFile refuses a traversal segment before anything is sent")
    void repoFileRefusesTraversal(MockWebServer server) {
        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/../secret", "main");

        assertAll("the traversal refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a traversal path is a refusal"),
                () -> assertTrue(granted.requests().isEmpty(), "a traversal path sends no request"));
    }

    @Test
    @DisplayName("codeSearch reads the matches of a group with their project")
    void codeSearchReadsTheMatches(MockWebServer server) {
        String excerpt = Generators.letterStrings(6, 16).next();
        granted.on("GET", GROUP_SEARCH_PATH,
                Routing.json(200, "[" + searchRow(MATCHED_PROJECT_ID, "src/a.txt", excerpt) + "]"));
        granted.on("GET", "/projects/" + MATCHED_PROJECT_ID,
                Routing.json(200, "{\"path_with_namespace\":\"acme/tool\"}"));

        Result<CodeSearch> result = provider(server).codeSearch(GRANT, "needle");

        assertAll("the group search",
                () -> assertTrue(result.isOk(), "the search answers with a value"),
                () -> assertTrue(result.complete(), "a whole search result is complete"),
                () -> assertEquals(new RepositoryRef(FORGE, WEB_ORIGIN, "acme", "tool"),
                        result.value().matches().getFirst().repository(), "the match names its repository"),
                () -> assertEquals(excerpt, result.value().matches().getFirst().excerpt(),
                        "the matched excerpt is carried"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "a whole page of matches is complete"));
    }

    @Test
    @DisplayName("codeSearch refuses a query that carries its own qualifier")
    void codeSearchRefusesAForeignQualifier(MockWebServer server) {
        Result<CodeSearch> result = provider(server).codeSearch(GRANT, "needle org:other");

        assertAll("the foreign qualifier",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "a query naming another organisation is refused"),
                () -> assertTrue(granted.requests().isEmpty(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("codeSearch answers an unavailable group search as REJECTED")
    void codeSearchUnavailable(MockWebServer server) {
        granted.on("GET", GROUP_SEARCH_PATH,
                Routing.json(400, "{\"message\":\"Scope blobs is not available for this group\"}"));

        Result<CodeSearch> result = provider(server).codeSearch(GRANT, "needle");

        assertAll("the unavailable search",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "an unavailable group search is a refusal"),
                () -> assertTrue(result.detail().contains("Scope blobs is not available"),
                        "the provider's own reason is carried"));
    }

    @Test
    @DisplayName("codeSearch reports a page bound as page_cap")
    void codeSearchPageCap(MockWebServer server) {
        granted.on("GET", GROUP_SEARCH_PATH,
                Routing.response(200, "[" + searchRow(MATCHED_PROJECT_ID, "src/a.txt", "needle here") + "]",
                        Map.of("Content-Type", "application/json",
                                "Link", "<https://other.example/next>; rel=\"next\"")));
        granted.on("GET", "/projects/" + MATCHED_PROJECT_ID,
                Routing.json(200, "{\"path_with_namespace\":\"acme/tool\"}"));

        Result<CodeSearch> result = provider(server).codeSearch(GRANT, "needle");

        assertAll("the cut group search",
                () -> assertEquals(CheckRuns.Completeness.PAGE_CAP, result.value().completeness(),
                        "a search cut by the page bound is page_cap"),
                () -> assertFalse(result.complete(), "a cut search result is incomplete"));
    }

    @Test
    @DisplayName("codeSearch refuses a repository target before anything is sent")
    void codeSearchRefusesARepositoryTarget(MockWebServer server) {
        Result<CodeSearch> result = provider(server).codeSearch(GrantedTarget.repository(REPOSITORY), "needle");

        assertAll("the repository target",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "a search outside the granted group is refused"),
                () -> assertTrue(granted.requests().isEmpty(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("orgRepos refuses a repository target before anything is sent")
    void orgReposRefusesARepositoryTarget(MockWebServer server) {
        Result<OrganisationRepositories> result = provider(server).orgRepos(GrantedTarget.repository(REPOSITORY));

        assertAll("the repository target",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(),
                        "a repository list names an organisation"),
                () -> assertTrue(granted.requests().isEmpty(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("labels refuses an organisation target before anything is sent")
    void labelsRefusesAnOrganisationTarget(MockWebServer server) {
        Result<RepositoryLabels> result = provider(server).labels(GRANT);

        assertAll("the organisation target",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a label list names a repository"),
                () -> assertTrue(granted.requests().isEmpty(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("orgRepos answers a failed group read as a failure")
    void orgReposFailure(MockWebServer server) {
        granted.on("GET", GROUP_PROJECTS_PATH, Routing.json(500, "{\"message\":\"boom\"}"));

        Result<OrganisationRepositories> result = provider(server).orgRepos(GRANT);

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a server failure is no visibility answer");
    }

    @Test
    @DisplayName("orgRepos answers a page that is no array as a failure")
    void orgReposMalformedPage(MockWebServer server) {
        granted.on("GET", GROUP_PROJECTS_PATH, Routing.json(200, "{}"));

        Result<OrganisationRepositories> result = provider(server).orgRepos(GRANT);

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a page that is no array is a failure");
    }

    @Test
    @DisplayName("labels answers a label without a name as a failure")
    void labelsWithoutName(MockWebServer server) {
        granted.on("GET", LABELS_PATH, Routing.json(200, "[{\"color\":\"#fff\"}]"));

        Result<RepositoryLabels> result = provider(server).labels(GrantedTarget.repository(REPOSITORY));

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a label without its name is a failure");
    }

    @Test
    @DisplayName("repoFile answers a tree page that is no array as a failure")
    void repoFileMalformedTree(MockWebServer server) {
        granted.on("GET", TREE_PATH, Routing.json(200, "{}"));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a tree page that is no array is a failure");
    }

    @Test
    @DisplayName("repoFile answers an entry without a mode as a plain blob")
    void repoFileWithoutMode(MockWebServer server) {
        // contract: GitLab's tree entry members, without the mode this GitLab version did not report
        granted.on("GET", TREE_PATH, Routing.json(200,
                "[{\"id\":\"blob1\",\"name\":\"Main.java\",\"type\":\"blob\",\"path\":\"src/Main.java\"}]"));
        granted.on("GET", FILE_PATH, Routing.json(200, fileBody("base64", "aGVsbG8=")));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertAll("the entry without a mode",
                () -> assertTrue(result.isOk(), "an entry without a mode is a blob"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "a blob the forge returned inline is complete"));
    }

    @Test
    @DisplayName("repoFile answers a file without an identity as a failure")
    void repoFileWithoutIdentity(MockWebServer server) {
        granted.on("GET", TREE_PATH, Routing.json(200, "[" + treeEntry("Main.java", "blob", "100644") + "]"));
        granted.on("GET", FILE_PATH, Routing.json(200, "{}"));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a file without identity is a failure");
    }

    @Test
    @DisplayName("repoFile answers a content that is no base64 as a failure")
    void repoFileBadContent(MockWebServer server) {
        granted.on("GET", TREE_PATH, Routing.json(200, "[" + treeEntry("Main.java", "blob", "100644") + "]"));
        granted.on("GET", FILE_PATH, Routing.json(200, fileBody("base64", "a")));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a content that is no base64 is a failure");
    }

    @Test
    @DisplayName("repoFile refuses a blank path before anything is sent")
    void repoFileRefusesABlankPath(MockWebServer server) {
        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY), " ", "main");

        assertAll("the blank path",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a blank path is refused"),
                () -> assertTrue(granted.requests().isEmpty(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("codeSearch answers a failed search as a failure")
    void codeSearchFailure(MockWebServer server) {
        granted.on("GET", GROUP_SEARCH_PATH, Routing.json(500, "{\"message\":\"boom\"}"));

        Result<CodeSearch> result = provider(server).codeSearch(GRANT, "needle");

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a server failure is no refusal of the scope");
    }

    @Test
    @DisplayName("codeSearch answers a page that is no array as a failure")
    void codeSearchMalformedPage(MockWebServer server) {
        granted.on("GET", GROUP_SEARCH_PATH, Routing.json(200, "{}"));

        Result<CodeSearch> result = provider(server).codeSearch(GRANT, "needle");

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a page that is no array is a failure");
    }

    @Test
    @DisplayName("codeSearch keeps the outcome of a project it cannot read")
    void codeSearchUnresolvedProject(MockWebServer server) {
        granted.on("GET", GROUP_SEARCH_PATH,
                Routing.json(200, "[" + searchRow(MATCHED_PROJECT_ID, "src/a.txt", "needle here") + "]"));
        granted.on("GET", "/projects/" + MATCHED_PROJECT_ID, Routing.json(404, "{\"message\":\"404 Not found\"}"));

        Result<CodeSearch> result = provider(server).codeSearch(GRANT, "needle");

        assertEquals(Result.Outcome.NOT_FOUND, result.outcome(), "the project read's outcome is kept");
    }

    @Test
    @DisplayName("codeSearch answers a credential refusal of the search as its own outcome")
    void codeSearchAuthFailure(MockWebServer server) {
        granted.on("GET", GROUP_SEARCH_PATH, Routing.json(401, "{\"message\":\"401 Unauthorized\"}"));

        Result<CodeSearch> result = provider(server).codeSearch(GRANT, "needle");

        assertEquals(Result.Outcome.AUTH_FAILED, result.outcome(), "a credential refusal is no scope refusal");
    }

    @Test
    @DisplayName("repoFile answers a cut directory listing as a failure, never an absence")
    void repoFileCutListing(MockWebServer server) {
        granted.on("GET", TREE_PATH,
                Routing.response(200, "[" + treeEntry("Other.java", "blob", "100644") + "]",
                        Map.of("Content-Type", "application/json",
                                "Link", "<https://other.example/next>; rel=\"next\"")));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a cut listing is no definitive absence");
    }

    @Test
    @DisplayName("repoFile refuses an entry that changed between the two reads")
    void repoFileRefusesAChangedEntry(MockWebServer server) {
        granted.on("GET", TREE_PATH, Routing.json(200, "[" + treeEntry("Main.java", "blob", "100644") + "]"));
        granted.on("GET", FILE_PATH,
                Routing.json(200, "{\"file_path\":\"src/Main.java\",\"encoding\":\"base64\",\"content\":\"aGVsbG8=\""
                        + ",\"blob_id\":\"blob2\",\"ref\":\"main\"}"));

        Result<RepositoryFile> result = provider(server).repoFile(GrantedTarget.repository(REPOSITORY),
                "src/Main.java", "main");

        assertEquals(Result.Outcome.REJECTED, result.outcome(), "a moved ref is no whole file");
    }
}
