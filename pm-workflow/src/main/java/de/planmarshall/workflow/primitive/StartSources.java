/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import de.planmarshall.core.spi.CredentialIdentity;
import de.planmarshall.core.spi.GrantCheckPort;
import de.planmarshall.core.spi.IssueView;
import de.planmarshall.core.spi.ProviderReadPort;
import de.planmarshall.core.spi.ProviderReadResult;
import de.planmarshall.core.spi.PullRequestView;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.Lesson;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.PlanOverrides;
import de.planmarshall.core.store.PlanOverridesStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.store.StoreDigest;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The per-kind logic of a start's sources (State Catalogue § Starting from the Clients and § Source Units; Phase
 * Workflows § Plan Source Contracts): the description, the issue, the pull request, the lesson and the local changes
 * as sources in the entry's source directory, and the removal of a stored source. Every write is a target of the
 * caller's {@link ScopeTransaction} of the workspace scope; the manifest is the record of the sources, so a stored
 * source is never rewritten and a removal deletes both the source's files and its manifest entry.
 * <p>
 * The engine never relies on a provider module: the issue view, the pull-request view and the credential identity
 * arrive through {@link ProviderReadPort} as data, and a cross-repository read asks {@link GrantCheckPort} first.
 * The lesson's premise check and retirement work over the shipped {@link LessonStore}; the lesson's remedy travels in
 * the manifest source, and a lesson derived from untrusted text is stored untrusted and unscreened.
 *
 * @since 0.1
 */
@UtilityClass
public class StartSources {

    /** The stage of a source-issue failure. */
    public static final String SOURCE_ISSUE_FAILED = "source-issue.failed";

    /** The stage of a source-pr failure. */
    public static final String SOURCE_PR_FAILED = "source-pr.failed";

    /** The stage of a source-local-changes failure. */
    public static final String SOURCE_LOCAL_CHANGES_FAILED = "source-local-changes.failed";

    /** The cause of a cross-repository read without the operator's grant. */
    public static final String GRANT_MISSING = "grant_missing";

    /** The cause of a pull request whose head is not writable. */
    public static final String HEAD_NOT_WRITABLE = "head_not_writable";

    /** The cause of a closed or merged pull request. */
    public static final String PR_NOT_OPEN = "pr_not_open";

    /** The cause of a clean checkout asked to contribute local changes. */
    public static final String NO_LOCAL_CHANGES = "no_local_changes";

    /** The transition of {@code not_now} at the local-changes confirmation. */
    public static final String NOT_NOW_TARGET = "start.sources";

    private static final String SOURCES = PendingEntryStore.SOURCES;
    private static final String DESCRIPTION_PREFIX = "description-";
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final int MAX_ORIGIN_LENGTH = 512;
    private static final int MAX_SEGMENTS = 25;
    private static final int MAX_SEGMENT_LENGTH = 255;
    private static final int MAX_PATH_LENGTH = 2048;
    private static final String HTTPS = "https://";
    private static final String GITHUB = "github";
    private static final String GITLAB = "gitlab";
    private static final String FORGEJO = "forgejo";
    private static final String FILES_TAB = "files";
    private static final String COMMITS_TAB = "commits";
    private static final String CHECKS_TAB = "checks";
    private static final List<String> GITHUB_TABS = List.of(FILES_TAB, COMMITS_TAB, CHECKS_TAB);
    private static final List<String> FORGEJO_TABS = List.of(FILES_TAB, COMMITS_TAB);
    private static final List<String> GITLAB_TABS = List.of("diffs", COMMITS_TAB, "pipelines", "changes");
    private static final String UNKNOWN_FORGE = "unknown_forge";
    private static final String NOT_FOUND = "not_found";
    private static final String NOT_READABLE = "not_readable";
    private static final String DUPLICATE_SOURCE = "duplicate_source";
    private static final String SOURCE_LESSON_CHOOSE = "source-lesson.choose";
    private static final String ISSUE_FILE = "issue.md";
    private static final String ISSUE_JSON = "issue.json";
    private static final String PULL_REQUEST_FILE = "pull-request.md";
    private static final String PULL_REQUEST_JSON = "pull-request.json";
    private static final String PARAM_TRANSACTION = "transaction";
    private static final String PARAM_ENTRIES = "entries";
    private static final String PARAM_ENTRY_ID = "entryId";
    private static final String PARAM_REFERENCE = "reference";
    private static final String PENDING_ENTRY_MISSING = "The pending entry %s does not exist";
    private static final String URL_NAMES_NO = "the URL names no ";
    private static final String ISSUE_WORD = "issue";
    private static final String PULL_REQUEST_WORD = "pull request";

    /**
     * The chat origin of a description proposed by a chat.
     *
     * @param chatId the chat's id
     * @param turnId the turn's id
     * @since 0.1
     */
    public record ChatOrigin(String chatId, String turnId) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public ChatOrigin {
            Objects.requireNonNull(chatId, "chatId");
            Objects.requireNonNull(turnId, "turnId");
        }

        /** @return the origin record as a JSON object */
        public String json() {
            return "{\"kind\":\"chat\",\"chat_id\":\"%s\",\"turn_id\":\"%s\"}".formatted(escape(chatId),
                    escape(turnId));
        }

        private static String escape(String value) {
            return StartSources.escape(value);
        }
    }

    /**
     * The outcome of storing a source.
     *
     * @since 0.1
     */
    public sealed interface StoreOutcome permits StoreOutcome.Stored, StoreOutcome.Failed, StoreOutcome.None {

        /**
         * The source was stored.
         *
         * @param source   the manifest source
         * @param manifest the manifest after the store
         * @since 0.1
         */
        record Stored(Source source, SourceManifest manifest) implements StoreOutcome {
        }

        /**
         * The source failed with its cause.
         *
         * @param stage  the state that names the failure, for example {@code source-issue.failed}
         * @param cause  the closed cause
         * @param detail   the detail the operator reads; {@code null} where the cause is enough
         * @param resetsAt the reset instant of a rate limit, as the forge reported it; {@code null} otherwise
         * @since 0.1
         */
        @Builder
        record Failed(String stage, String cause, @Nullable String detail,
        @Nullable String resetsAt) implements StoreOutcome {
        }

        /**
         * Nothing was added: a removed or retired lesson, or {@code not_now}.
         *
         * @param target the state the source unit returns to
         * @since 0.1
         */
        record None(String target) implements StoreOutcome {
        }
    }

    /**
     * The project's own repository.
     *
     * @param host  the forge host, for example {@code github.com}
     * @param owner the owner or organisation
     * @param name  the repository name
     * @since 0.1
     */
    public record Repository(String host, String owner, String name) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a component is blank
         */
        public Repository {
            Objects.requireNonNull(host, "host");
            Objects.requireNonNull(owner, "owner");
            Objects.requireNonNull(name, "name");
            if (host.isBlank() || owner.isBlank() || name.isBlank()) {
                throw new IllegalArgumentException("A repository names its host, owner and name");
            }
        }

        /** @return the repository's web base, without a trailing slash */
        public String webBase() {
            return HTTPS + host + "/" + owner + "/" + name;
        }

        /** @return the forge key of the host */
        public String forge() {
            return forgeOf(host);
        }
    }

    /**
     * A resolved issue or pull-request reference.
     *
     * @param url             the URL that is the source's reference and origin
     * @param host            the forge host
     * @param owner           the repository's owner
     * @param name            the repository name
     * @param number          the issue or pull-request number
     * @param otherRepository whether the reference names another repository than the project's own
     * @since 0.1
     */
    @Builder
    public record ResolvedReference(String url, String host, String owner, String name, int number,
    boolean otherRepository) {

        /** @return the repository target the grant check names */
        public String target() {
            return HTTPS + host + "/" + owner + "/" + name;
        }

        /** @return the forge key of the host */
        public String forge() {
            return forgeOf(host);
        }
    }

    /**
     * Resolves an issue reference (a number or a URL) to the URL of the issue.
     *
     * @param reference the reference the operator named
     * @param own       the project's own repository
     * @return the resolved reference, or a failure with its cause
     */
    public static Referenced resolveIssueReference(String reference, Repository own) {
        return resolve(reference, own, false);
    }

    /**
     * Resolves a pull-request reference (a number or a URL) to the URL of the pull request.
     *
     * @param reference the reference the operator named
     * @param own       the project's own repository
     * @return the resolved reference, or a failure with its cause
     */
    public static Referenced resolvePullRequestReference(String reference, Repository own) {
        return resolve(reference, own, true);
    }

    /**
     * The result of resolving a reference.
     *
     * @since 0.1
     */
    public sealed interface Referenced permits Resolved, ReferenceRefused {
    }

    /**
     * The reference resolved.
     *
     * @param reference the resolved reference
     * @since 0.1
     */
    public record Resolved(ResolvedReference reference) implements Referenced {
    }

    /**
     * The request one issue or pull-request source store reads through the grant and provider ports.
     *
     * @param reference the issue or pull-request reference
     * @param own       the project's own repository
     * @param planId    the plan id for the grant check; {@code null} for a start's source
     * @param grants    the grant-check port
     * @param provider  the provider read port
     * @since 0.1
     */
    @Builder
    public record SourceRequest(String reference, Repository own, @Nullable String planId, GrantCheckPort grants,
    ProviderReadPort provider) {

        /** @throws NullPointerException if a required component is {@code null} */
        public SourceRequest {
            Objects.requireNonNull(reference, PARAM_REFERENCE);
            Objects.requireNonNull(own, "own");
            Objects.requireNonNull(grants, "grants");
            Objects.requireNonNull(provider, "provider");
        }
    }

    /**
     * The stores and transactions one premise answer addresses.
     *
     * @param lessonStore the lesson store; required for {@code RETIRE}
     * @param lessonTx    the open transaction of the lesson store for {@code RETIRE}; nullable otherwise
     * @param lessonId    the lesson id
     * @param entryTx     the workspace transaction for {@code USE}; nullable otherwise
     * @param entries     the pending entry store for {@code USE}; nullable otherwise
     * @param entryId     the entry for {@code USE}; nullable otherwise
     * @since 0.1
     */
    @Builder
    public record PremiseTargets(@Nullable LessonStore lessonStore, @Nullable ScopeTransaction lessonTx,
    LessonId lessonId, @Nullable ScopeTransaction entryTx, @Nullable PendingEntryStore entries,
    @Nullable EntryId entryId) {
    }

    /**
     * The reference cannot be resolved.
     *
     * @param cause  the cause, for example {@code unknown_forge}
     * @param detail the detail the operator reads
     * @since 0.1
     */
    public record ReferenceRefused(String cause, String detail) implements Referenced, Parsed {
    }

    private static Referenced resolve(String reference, Repository own, boolean pullRequest) {
        Objects.requireNonNull(reference, PARAM_REFERENCE);
        Objects.requireNonNull(own, "own");
        var text = reference.trim();
        if (NUMBER.matcher(text).matches()) {
            int number;
            try {
                number = Integer.parseInt(text);
            } catch (NumberFormatException _) {
                return new ReferenceRefused(NOT_FOUND, "the number is outside the forge's range");
            }
            if (number < 1) {
                return new ReferenceRefused(NOT_FOUND, "a number starts at 1");
            }
            var host = own.host().toLowerCase(Locale.ROOT);
            var url = canonicalUrl(host, own.owner(), own.name(), number, pullRequest, own.forge());
            return resolved(url, host, own.owner(), own.name(), number, own);
        }
        URI uri;
        try {
            uri = new URI(text);
        } catch (URISyntaxException _) {
            return new ReferenceRefused(UNKNOWN_FORGE, "the reference is neither a number nor a URL");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.isOpaque() || uri.getHost() == null
                || uri.getUserInfo() != null) {
            return new ReferenceRefused(UNKNOWN_FORGE, "the reference is neither a number nor an https URL");
        }
        var path = uri.getPath();
        if (path == null || !path.startsWith("/") || path.contains("\\") || path.length() > MAX_PATH_LENGTH) {
            return new ReferenceRefused(UNKNOWN_FORGE, "the reference URL path is not a plain path");
        }
        var segments = pathSegments(path);
        if (segments.isEmpty()) {
            return new ReferenceRefused(UNKNOWN_FORGE, "the reference URL path is not a plain path");
        }
        var host = uri.getHost().toLowerCase(Locale.ROOT);
        var forge = forgeOf(host);
        var parsed = GITLAB.equals(forge) ? parseGitLab(segments, pullRequest)
                : parseGitHubOrForgejo(segments, pullRequest, forge);
        if (parsed instanceof ReferenceRefused refused) {
            return refused;
        }
        var referenceValue = (ParsedUrl) parsed;
        var url = canonicalUrl(host, referenceValue.owner(), referenceValue.name(), referenceValue.number(),
                pullRequest, forge);
        return resolved(url, host, referenceValue.owner(), referenceValue.name(), referenceValue.number(), own);
    }

    private sealed interface Parsed permits ParsedUrl, ParsedNumber, ReferenceRefused {
    }

    private record ParsedUrl(String owner, String name, int number) implements Parsed {
    }

    private static Parsed parseGitLab(List<String> segments, boolean pullRequest) {
        int operation;
        boolean tabbed;
        if (segments.size() >= 5 && "-".equals(segments.get(segments.size() - 3))) {
            operation = segments.size() - 2;
            tabbed = false;
        } else if (segments.size() >= 6 && "-".equals(segments.get(segments.size() - 4))) {
            operation = segments.size() - 3;
            tabbed = true;
        } else {
            return new ReferenceRefused(NOT_READABLE,
                    "a GitLab URL ends with /-/issues/<n> or /-/merge_requests/<n>");
        }
        var marker = segments.get(operation).toLowerCase(Locale.ROOT);
        var expected = pullRequest ? "merge_requests" : "issues";
        if (!expected.equals(marker)) {
            return new ReferenceRefused(NOT_READABLE, URL_NAMES_NO
                    + (pullRequest ? PULL_REQUEST_WORD : ISSUE_WORD));
        }
        if (tabbed && (!pullRequest || !GITLAB_TABS.contains(segments.getLast()))) {
            return new ReferenceRefused(NOT_READABLE, "the URL names no pull request");
        }
        var repository = segments.subList(0, operation - 1);
        var number = number(segments.get(operation + 1), pullRequest);
        if (number instanceof ReferenceRefused refused) {
            return refused;
        }
        var name = repository.getLast();
        var owner = String.join("/", repository.subList(0, repository.size() - 1));
        return new ParsedUrl(owner, name, ((ParsedNumber) number).value());
    }

    private static Parsed parseGitHubOrForgejo(List<String> segments, boolean pullRequest, String forge) {
        if (segments.size() != 4 && !(pullRequest && segments.size() == 5)) {
            return new ReferenceRefused(NOT_READABLE, "the URL names no repository issue or pull request");
        }
        var marker = segments.get(2).toLowerCase(Locale.ROOT);
        boolean markerMatches;
        if (pullRequest) {
            markerMatches = switch (forge) {
                case GITHUB -> "pull".equals(marker);
                case FORGEJO -> "pulls".equals(marker);
                default -> "pull".equals(marker) || "pulls".equals(marker);
            };
        } else {
            markerMatches = "issues".equals(marker);
        }
        if (!markerMatches) {
            return new ReferenceRefused(NOT_READABLE, URL_NAMES_NO
                    + (pullRequest ? PULL_REQUEST_WORD : ISSUE_WORD));
        }
        if (segments.size() == 5) {
            var allowed = switch (forge) {
                case GITHUB -> GITHUB_TABS;
                case FORGEJO -> FORGEJO_TABS;
                default -> List.of(FILES_TAB, COMMITS_TAB, CHECKS_TAB);
            };
            if (!allowed.contains(segments.get(4))) {
                return new ReferenceRefused(NOT_READABLE, "the URL names no pull request tab");
            }
        }
        var number = number(segments.get(3), pullRequest);
        if (number instanceof ReferenceRefused refused) {
            return refused;
        }
        return new ParsedUrl(segments.get(0), segments.get(1), ((ParsedNumber) number).value());
    }

    private record ParsedNumber(int value) implements Parsed {
    }

    private static Parsed number(String segment, boolean pullRequest) {
        if (!NUMBER.matcher(segment).matches()) {
            return new ReferenceRefused(NOT_READABLE, URL_NAMES_NO
                    + (pullRequest ? PULL_REQUEST_WORD : ISSUE_WORD));
        }
        int number;
        try {
            number = Integer.parseInt(segment);
        } catch (NumberFormatException _) {
            return new ReferenceRefused(NOT_FOUND, "the number is outside the forge's range");
        }
        if (number < 1) {
            return new ReferenceRefused(NOT_FOUND, "a number starts at 1");
        }
        return new ParsedNumber(number);
    }

    private static List<String> pathSegments(String path) {
        var segments = new ArrayList<>(List.of(path.substring(1).split("/", -1)));
        if (!segments.isEmpty() && segments.getLast().isEmpty()) {
            segments.removeLast();
        }
        if (segments.isEmpty() || segments.size() > MAX_SEGMENTS) {
            return List.of();
        }
        for (var segment : segments) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)
                    || segment.length() > MAX_SEGMENT_LENGTH) {
                return List.of();
            }
        }
        return segments;
    }

    private static Referenced resolved(String url, String host, String owner, String name, int number,
            Repository own) {
        if (url.length() > MAX_ORIGIN_LENGTH) {
            return new ReferenceRefused(NOT_READABLE, "the reference URL is longer than 512 characters");
        }
        boolean other = !host.equalsIgnoreCase(own.host()) || !owner.equalsIgnoreCase(own.owner())
                || !name.equalsIgnoreCase(own.name());
        return new Resolved(new ResolvedReference(url, host, owner, name, number, other));
    }

    private static String canonicalUrl(String host, String owner, String name, int number, boolean pullRequest,
            String forge) {
        var base = HTTPS + host + "/" + owner + "/" + name;
        if (GITLAB.equals(forge)) {
            return base + (pullRequest ? "/-/merge_requests/" : "/-/issues/") + number;
        }
        if (FORGEJO.equals(forge)) {
            return base + (pullRequest ? "/pulls/" : "/issues/") + number;
        }
        return base + (pullRequest ? "/pull/" : "/issues/") + number;
    }

    /**
     * Stores a description as {@code description-<n>.md} and its manifest entry: trusted, never screened. A second
     * description is a new entry; a stored description is never rewritten.
     *
     * @param transaction the workspace transaction
     * @param entries     the pending entry store
     * @param entryId     the entry
     * @param text        the description text
     * @param origin      the chat origin; {@code null} for the operator's own description
     * @param now         the instant the source is added
     * @return the stored source
     * @throws IllegalArgumentException if the entry does not exist
     */
    public static StoreOutcome storeDescription(ScopeTransaction transaction, PendingEntryStore entries,
            EntryId entryId, String text, @Nullable ChatOrigin origin, Instant now) {
        Objects.requireNonNull(transaction, PARAM_TRANSACTION);
        Objects.requireNonNull(entries, PARAM_ENTRIES);
        Objects.requireNonNull(entryId, PARAM_ENTRY_ID);
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(now, "now");
        var length = text.codePointCount(0, text.length());
        if (length < 1 || length > 32768 || text.isBlank()) {
            return new StoreOutcome.Failed("start.store-description", "invalid_description",
                    "the description is 1 to 32768 characters", null);
        }
        var manifest = entries.readSources(entryId)
                .orElseThrow(() -> new IllegalArgumentException(PENDING_ENTRY_MISSING
                        .formatted(entryId)));
        var index = nextIndex(manifest, Kind.DESCRIPTION, DESCRIPTION_PREFIX, ".md");
        var fileName = DESCRIPTION_PREFIX + index + ".md";
        var sourceId = nextSourceId(manifest, "description_" + index);
        var bytes = text.getBytes(StandardCharsets.UTF_8);
        var source = Source.builder().sourceId(sourceId).kind(Kind.DESCRIPTION).reference(fileName)
                .origin(origin == null ? "operator" : origin.json()).trust(Trust.TRUSTED)
                .files(List.of(file(bytes, fileName))).addedAt(now).build();
        var updated = manifest.withSource(source);
        entries.replaceSources(transaction, entryId, updated);
        transaction.create(entryTarget(entryId, fileName), bytes);
        return new StoreOutcome.Stored(source, updated);
    }

    /**
     * Removes a stored source: its manifest entry and the source's files. The manifest stays valid under
     * {@link SourceManifest}'s own rules.
     *
     * @param transaction the workspace transaction
     * @param entries     the pending entry store
     * @param entryId     the entry
     * @param sourceId    the source to remove
     * @return the manifest after the removal; empty when no source of that id is stored
     */
    public static Optional<SourceManifest> removeSource(ScopeTransaction transaction, PendingEntryStore entries,
            EntryId entryId, String sourceId) {
        Objects.requireNonNull(transaction, PARAM_TRANSACTION);
        Objects.requireNonNull(entries, PARAM_ENTRIES);
        Objects.requireNonNull(entryId, PARAM_ENTRY_ID);
        Objects.requireNonNull(sourceId, "sourceId");
        var manifest = entries.readSources(entryId);
        if (manifest.isEmpty() || manifest.get().source(sourceId).isEmpty()) {
            return Optional.empty();
        }
        var source = manifest.get().source(sourceId).get();
        var remaining = new ArrayList<Source>(manifest.get().sources());
        remaining.remove(source);
        var updated = new SourceManifest(manifest.get().revision() + 1, remaining);
        entries.replaceSources(transaction, entryId, updated);
        for (var file : source.files()) {
            transaction.delete(entryTarget(entryId, file.path()));
        }
        return Optional.of(updated);
    }

    /**
     * Stores an issue as a source: resolves the reference to the URL of the project's own repository or of the named
     * repository (under the operator's grant), reads it through the provider port, and stores it untrusted and
     * unscreened. An unreadable issue fails the source with its cause and stores nothing.
     *
     * @param transaction  the workspace transaction
     * @param entries      the pending entry store
     * @param entryId      the entry
     * @param request      the reference and the ports of the read
     * @param now          the instant the source is added
     * @return the stored source or the failure
     */
    public static StoreOutcome storeIssue(ScopeTransaction transaction, PendingEntryStore entries, EntryId entryId,
            SourceRequest request, Instant now) {
        Objects.requireNonNull(transaction, PARAM_TRANSACTION);
        Objects.requireNonNull(entries, PARAM_ENTRIES);
        Objects.requireNonNull(entryId, PARAM_ENTRY_ID);
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(now, "now");
        var resolved = resolveIssueReference(request.reference(), request.own());
        if (resolved instanceof ReferenceRefused(var cause, var detail)) {
            return new StoreOutcome.Failed(SOURCE_ISSUE_FAILED, cause, detail, null);
        }
        if (!(resolved instanceof Resolved(var ref))) {
            throw new IllegalStateException("The reference resolver answered no reference");
        }
        if (ref.otherRepository() && !granted(ref, request.planId(), entryId, request.grants())) {
            return new StoreOutcome.Failed(SOURCE_ISSUE_FAILED, GRANT_MISSING,
                    "no grant covers " + ref.target(), null);
        }
        var read = request.provider().readIssue(ref.url());
        if (read instanceof ProviderReadResult.Failed<?> failed) {
            return new StoreOutcome.Failed(SOURCE_ISSUE_FAILED, failed.reason(),
                    issueFailureDetail(failed, ref.forge()), failed.resetsAt());
        }
        if (!(read instanceof ProviderReadResult.Ok<?>(var answer)) || !(answer instanceof IssueView issue)) {
            throw new IllegalStateException("The provider read answered no issue view");
        }
        var manifest = entries.readSources(entryId)
                .orElseThrow(() -> new IllegalArgumentException(PENDING_ENTRY_MISSING
                        .formatted(entryId)));
        var directory = "issues/" + sourceDirectoryKey(ref) + "/";
        if (hasFile(manifest, directory + ISSUE_FILE)) {
            return new StoreOutcome.Failed(SOURCE_ISSUE_FAILED, DUPLICATE_SOURCE, ref.url(), null);
        }
        var markdown = "# " + issue.title() + "\n\n" + issue.body() + "\n";
        var markdownBytes = markdown.getBytes(StandardCharsets.UTF_8);
        var milestone = issue.milestone() == null ? "null" : "\"" + escape(issue.milestone()) + "\"";
        var json = "{\"url\":\"" + escape(issue.url()) + "\",\"title\":\"" + escape(issue.title())
                + "\",\"state\":\"" + escape(issue.state()) + "\",\"labels\":"
                + stringArray(issue.labels()) + ",\"milestone\":" + milestone + ",\"assignees\":"
                + stringArray(issue.assignees()) + "}\n";
        var jsonBytes = json.getBytes(StandardCharsets.UTF_8);
        var sourceId = nextSourceId(manifest, "issue_" + ref.number());
        var files = List.of(file(markdownBytes, directory + ISSUE_FILE), file(jsonBytes, directory + ISSUE_JSON));
        var source = Source.builder().sourceId(sourceId).kind(Kind.ISSUE).reference(ref.url()).origin(ref.url())
                .trust(Trust.UNTRUSTED).files(files).addedAt(now).verdict(Verdict.UNSCREENED).build();
        entries.createSourceParent(entryId, directory + ISSUE_FILE);
        var updated = manifest.withSource(source);
        entries.replaceSources(transaction, entryId, updated);
        transaction.create(entryTarget(entryId, directory + ISSUE_FILE), markdownBytes);
        transaction.create(entryTarget(entryId, directory + ISSUE_JSON), jsonBytes);
        return new StoreOutcome.Stored(source, updated);
    }

    /**
     * Stores a pull request as a source: resolves the reference to its URL, reads it through the provider port, stores
     * its head and marks its changed files untrusted unless the operator authored the pull request (the operator's
     * login is the credential identity's login or its operator login). A closed pull request fails {@code pr_not_open},
     * a head the credential cannot write fails {@code head_not_writable}.
     *
     * @param transaction the workspace transaction
     * @param entries     the pending entry store
     * @param entryId     the entry
     * @param request     the reference and the ports of the read
     * @param now         the instant the source is added
     * @return the stored source or the failure
     */
    public static StoreOutcome storePullRequest(ScopeTransaction transaction, PendingEntryStore entries,
            EntryId entryId, SourceRequest request, Instant now) {
        Objects.requireNonNull(transaction, PARAM_TRANSACTION);
        Objects.requireNonNull(entries, PARAM_ENTRIES);
        Objects.requireNonNull(entryId, PARAM_ENTRY_ID);
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(now, "now");
        var resolved = resolvePullRequestReference(request.reference(), request.own());
        if (resolved instanceof ReferenceRefused(var cause, var detail)) {
            return new StoreOutcome.Failed(SOURCE_PR_FAILED, cause, detail, null);
        }
        if (!(resolved instanceof Resolved(var ref))) {
            throw new IllegalStateException("The reference resolver answered no reference");
        }
        if (ref.otherRepository() && !granted(ref, request.planId(), entryId, request.grants())) {
            return new StoreOutcome.Failed(SOURCE_PR_FAILED, GRANT_MISSING, "no grant covers " + ref.target(),
                    null);
        }
        var read = request.provider().readPullRequest(ref.url());
        if (read instanceof ProviderReadResult.Failed<?> failed) {
            return new StoreOutcome.Failed(SOURCE_PR_FAILED, failed.reason(),
                    issueFailureDetail(failed, ref.forge()), failed.resetsAt());
        }
        if (!(read instanceof ProviderReadResult.Ok<?>(var answer))
                || !(answer instanceof PullRequestView pullRequest)) {
            throw new IllegalStateException("The provider read answered no pull-request view");
        }
        if (pullRequest.state() != PullRequestView.State.OPEN) {
            return new StoreOutcome.Failed(SOURCE_PR_FAILED, PR_NOT_OPEN, "the pull request is not open", null);
        }
        if (!pullRequest.headWritable()) {
            return new StoreOutcome.Failed(SOURCE_PR_FAILED, HEAD_NOT_WRITABLE, pullRequest.headSha(), null);
        }
        var authored = isOperatorAuthored(pullRequest, request.provider().credentialIdentity(ref.forge()));
        var manifest = entries.readSources(entryId)
                .orElseThrow(() -> new IllegalArgumentException(PENDING_ENTRY_MISSING
                        .formatted(entryId)));
        var directory = "pull-request/" + sourceDirectoryKey(ref) + "/";
        if (hasFile(manifest, directory + PULL_REQUEST_FILE)) {
            return new StoreOutcome.Failed(SOURCE_PR_FAILED, DUPLICATE_SOURCE, ref.url(), null);
        }
        var markdown = "# " + pullRequest.title() + "\n\n" + pullRequest.body() + "\n";
        var markdownBytes = markdown.getBytes(StandardCharsets.UTF_8);
        var json = "{\"url\":\"" + escape(pullRequest.url()) + "\",\"head_sha\":\""
                + escape(pullRequest.headSha()) + "\",\"head_branch\":\"" + escape(pullRequest.headBranch())
                + "\",\"base_branch\":\"" + escape(pullRequest.baseBranch()) + "\",\"author\":\""
                + escape(pullRequest.author()) + "\",\"operator_authored\":" + authored
                + ",\"changed_files_trusted\":" + authored + ",\"changed_paths\":"
                + stringArray(pullRequest.changedPaths()) + "}\n";
        var jsonBytes = json.getBytes(StandardCharsets.UTF_8);
        var sourceId = nextSourceId(manifest, "pr_" + ref.number());
        var files = List.of(file(markdownBytes, directory + PULL_REQUEST_FILE),
                file(jsonBytes, directory + PULL_REQUEST_JSON));
        var source = Source.builder().sourceId(sourceId).kind(Kind.PR).reference(ref.url()).origin(ref.url())
                .trust(Trust.UNTRUSTED).files(files).addedAt(now).verdict(Verdict.UNSCREENED).build();
        entries.createSourceParent(entryId, directory + PULL_REQUEST_FILE);
        var updated = manifest.withSource(source);
        entries.replaceSources(transaction, entryId, updated);
        transaction.create(entryTarget(entryId, directory + PULL_REQUEST_FILE), markdownBytes);
        transaction.create(entryTarget(entryId, directory + PULL_REQUEST_JSON), jsonBytes);
        return new StoreOutcome.Stored(source, updated);
    }

    /**
     * @param pullRequest the pull request
     * @param identity    the credential identity, if any
     * @return whether the operator's forge login authored the pull request
     */
    public static boolean isOperatorAuthored(PullRequestView pullRequest, Optional<CredentialIdentity> identity) {
        Objects.requireNonNull(pullRequest, "pullRequest");
        Objects.requireNonNull(identity, "identity");
        return identity.map(value -> value.effectiveOperatorLogin().equalsIgnoreCase(pullRequest.author()))
                .orElse(false);
    }

    /**
     * Writes the base branch of a {@code pr} start into the plan's {@code overrides.json} as the plan's own value,
     * with the server channel (Store Schemas § Plan Overrides). The call inside the creation transaction is
     * {@code PLAN-CL-82}'s; this write is the create target it calls.
     *
     * @param store      the plan's overrides store
     * @param transaction the plan's open transaction
     * @param baseBranch the pull request's base branch
     * @param at         the instant of the write
     * @return the overrides document as written
     */
    public static PlanOverrides writePullRequestBaseBranch(PlanOverridesStore store, ScopeTransaction transaction,
            String baseBranch, Instant at) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(transaction, PARAM_TRANSACTION);
        Objects.requireNonNull(baseBranch, "baseBranch");
        Objects.requireNonNull(at, "at");
        if (baseBranch.isBlank()) {
            throw new IllegalArgumentException("A pull request's base branch is never blank");
        }
        var current = store.read();
        var values = current.toBuilder().baseBranch(baseBranch).build();
        return store.write(transaction, values, current.revision(),
                new PlanOverrides.UpdatedBy(PlanOverrides.Channel.SERVER, null), at);
    }

    /**
     * Clears the recipe binding of an entry, the {@code back} transition's drop of a request-scoped recipe's recipe
     * and parameters.
     *
     * @param entryRecord the entry's record
     * @return the record with no recipe bound
     */
    public static PendingEntryRecord dropRecipeBinding(PendingEntryRecord entryRecord) {
        Objects.requireNonNull(entryRecord, "entryRecord");
        if (entryRecord.bootstrap().recipe() == null) {
            return entryRecord;
        }
        return entryRecord.withBootstrap(entryRecord.bootstrap().toBuilder().recipe(null).build());
    }

    /**
     * The result of checking a lesson before a start stores it.
     *
     * @since 0.1
     */
    public sealed interface LessonCheck permits LessonAvailable, LessonUnavailable {
    }

    /**
     * The lesson is available.
     *
     * @param lesson the lesson
     * @since 0.1
     */
    public record LessonAvailable(Lesson lesson) implements LessonCheck {
    }

    /**
     * The lesson cannot be claimed or read, mapped from the shipped refusals of {@code LessonStore.claim}: {@code
     * claimed}, {@code retired}, or the resolution state's wire name.
     *
     * @param cause the refusal cause
     * @since 0.1
     */
    public record LessonUnavailable(String cause) implements LessonCheck {
    }

    /**
     * Checks the lesson through the lesson store and its current resolution. A lesson claimed by another plan, a
     * retired lesson, or a lesson whose resolution is not {@code found} is unavailable with the mapped cause; no new
     * refusal state is introduced.
     *
     * @param store       the lesson store
     * @param transaction an open transaction of the lesson store
     * @param lessonId    the lesson
     * @return the lesson or the mapped refusal cause
     */
    public static LessonCheck checkLesson(LessonStore store, ScopeTransaction transaction, LessonId lessonId) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(transaction, PARAM_TRANSACTION);
        Objects.requireNonNull(lessonId, "lessonId");
        var resolution = store.get(transaction, lessonId);
        return switch (resolution) {
            case LessonResolution.Found found -> available(found.lesson());
            case LessonResolution.EmptyShell _ -> unavailable("empty_shell");
            default -> new LessonUnavailable(resolution.state().wireName());
        };
    }

    private static LessonCheck available(Lesson lesson) {
        var frontMatter = lesson.frontMatter();
        if (frontMatter.status() == LessonFrontMatter.Status.RETIRED) {
            return unavailable("retired");
        }
        if (frontMatter.claim() != null) {
            return unavailable("claimed");
        }
        return new LessonAvailable(lesson);
    }

    private static LessonCheck unavailable(String cause) {
        return new LessonUnavailable(cause);
    }

    /**
     * The premise check of a lesson: whether every cited reference still exists in the current tree.
     *
     * @since 0.1
     */
    public sealed interface PremiseResult permits PremiseHolds, PremiseGone {
    }

    /** Every cited reference still exists. */
    public record PremiseHolds() implements PremiseResult {
    }

    /**
     * A premise no longer holds.
     *
     * @param evidence the evidence shown to the operator
     * @since 0.1
     */
    public record PremiseGone(String evidence) implements PremiseResult {
    }

    /**
     * Checks a lesson's premise: every cited reference exists in the current tree.
     *
     * @param cited    the cited references
     * @param present  whether a reference is present in the current tree
     * @return holds, or gone with the missing references as evidence
     */
    public static PremiseResult checkPremise(List<String> cited, Predicate<String> present) {
        Objects.requireNonNull(cited, "cited");
        Objects.requireNonNull(present, "present");
        var missing = new ArrayList<String>();
        for (var reference : cited) {
            Objects.requireNonNull(reference, PARAM_REFERENCE);
            if (!present.test(reference)) {
                missing.add(reference);
            }
        }
        if (missing.isEmpty()) {
            return new PremiseHolds();
        }
        return new PremiseGone("missing: " + String.join(", ", missing));
    }

    /**
     * The operator's answer to a premise wait.
     *
     * @since 0.1
     */
    public enum PremiseAnswer {
        /** Use the lesson anyway, with the evidence. */
        USE,
        /** Retire the lesson in the lesson store. */
        RETIRE,
        /** Add nothing; the lesson stays as it is. */
        REMOVE
    }

    /**
     * Applies the premise answer: {@code USE} stores the lesson with the evidence, {@code RETIRE} retires it in the
     * lesson store and adds no source, {@code REMOVE} adds nothing.
     *
     * @param answer   the operator's answer
     * @param lesson   the lesson
     * @param evidence the evidence of the failed premise
     * @param targets  the stores and transactions the answer addresses
     * @param now      the instant of the transition
     * @return the stored source for {@code USE}, none otherwise
     */
    public static StoreOutcome premiseAnswer(PremiseAnswer answer, Lesson lesson, String evidence,
            PremiseTargets targets, Instant now) {
        Objects.requireNonNull(answer, "answer");
        Objects.requireNonNull(lesson, "lesson");
        Objects.requireNonNull(targets, "targets");
        return switch (answer) {
            case USE -> storeLesson(Objects.requireNonNull(targets.entryTx(), "entryTx"),
                    Objects.requireNonNull(targets.entries(), PARAM_ENTRIES),
                    Objects.requireNonNull(targets.entryId(), PARAM_ENTRY_ID), lesson, evidence, now);
            case RETIRE -> retirePremise(targets, evidence, now);
            case REMOVE -> new StoreOutcome.None("source-lesson.done");
        };
    }

    private static StoreOutcome retirePremise(PremiseTargets targets, String evidence, Instant now) {
        var lessonStore = Objects.requireNonNull(targets.lessonStore(), "lessonStore");
        var lessonTx = Objects.requireNonNull(targets.lessonTx(), "lessonTx");
        var retired = lessonStore.retire(lessonTx, targets.lessonId(), LessonFrontMatter.Retired.builder()
                .at(now).by("source-lesson.premise").verdict(LessonFrontMatter.Retired.Verdict.OBSOLETE)
                .reason("premise no longer holds: " + evidence)
                .lessonState(LessonFrontMatter.Retired.LessonState.FOUND).build());
        if (retired instanceof LessonResolution.Retired) {
            return new StoreOutcome.None("source-lesson.done");
        }
        if (retired instanceof LessonResolution.Unavailable unavailable) {
            return new StoreOutcome.Failed(SOURCE_LESSON_CHOOSE, unavailable.refusal().wireName(),
                    unavailable.claimingPlan(), null);
        }
        return new StoreOutcome.Failed(SOURCE_LESSON_CHOOSE, "unavailable", null, null);
    }

    /**
     * Stores a lesson as a source: {@code lesson-<id>.md}, trusted and never screened unless the lesson is
     * {@code derived_from_untrusted}, in which case it is stored untrusted and unscreened. The lesson's remedy travels
     * in the manifest source: a remedy of kind {@code check} stores its statement as the reference; evidence from a
     * failed premise travels in the origin.
     *
     * @param transaction the workspace transaction
     * @param entries     the pending entry store
     * @param entryId     the entry
     * @param lesson      the lesson
     * @param evidence    the premise evidence, or {@code null}
     * @param now         the instant the source is added
     * @return the stored source, or the duplicate failure
     */
    public static StoreOutcome storeLesson(ScopeTransaction transaction, PendingEntryStore entries,
            EntryId entryId, Lesson lesson, @Nullable String evidence, Instant now) {
        Objects.requireNonNull(transaction, PARAM_TRANSACTION);
        Objects.requireNonNull(entries, PARAM_ENTRIES);
        Objects.requireNonNull(entryId, PARAM_ENTRY_ID);
        Objects.requireNonNull(lesson, "lesson");
        Objects.requireNonNull(now, "now");
        var manifest = entries.readSources(entryId)
                .orElseThrow(() -> new IllegalArgumentException(PENDING_ENTRY_MISSING
                        .formatted(entryId)));
        var frontMatter = lesson.frontMatter();
        var lessonId = frontMatter.lessonId();
        var fileName = "lesson-" + lessonId.value() + ".md";
        if (hasFile(manifest, fileName)) {
            return new StoreOutcome.Failed(SOURCE_LESSON_CHOOSE, DUPLICATE_SOURCE, lessonId.value(), null);
        }
        var body = lesson.body();
        var remedy = frontMatter.remedy();
        var reference = "remedy " + remedy.kind().wireName() + ": " + remedy.statement()
                + (remedy.check() != null ? " (check: " + remedy.check() + ")" : "");
        var origin = evidence != null ? evidence : "lesson-store";
        var untrusted = frontMatter.derivedFromUntrusted();
        var bytes = body.getBytes(StandardCharsets.UTF_8);
        var sourceId = nextSourceId(manifest, "lesson_" + slug(lessonId.value()).replace('-', '_'));
        var builder = Source.builder().sourceId(sourceId).kind(Kind.LESSON).reference(truncate(reference, 2048))
                .origin(truncate(origin, 512)).trust(untrusted ? Trust.UNTRUSTED : Trust.TRUSTED)
                .files(List.of(file(bytes, fileName))).addedAt(now);
        if (untrusted) {
            builder.verdict(Verdict.UNSCREENED);
        }
        var source = builder.build();
        entries.createSourceParent(entryId, fileName);
        var updated = manifest.withSource(source);
        entries.replaceSources(transaction, entryId, updated);
        transaction.create(entryTarget(entryId, fileName), bytes);
        return new StoreOutcome.Stored(source, updated);
    }

    /**
     * Stores the local-changes source: a clean checkout fails the source {@code no_local_changes}, a changed one stores
     * the capture request.
     *
     * @param transaction the workspace transaction
     * @param entries     the pending entry store
     * @param entryId     the entry
     * @param hasChanges  whether the checkout has local changes
     * @param baseBranch  the base branch the preview names
     * @param now         the instant the source is added
     * @return the stored source or the failure
     */
    public static StoreOutcome storeLocalChanges(ScopeTransaction transaction, PendingEntryStore entries,
            EntryId entryId, boolean hasChanges, String baseBranch, Instant now) {
        Objects.requireNonNull(transaction, PARAM_TRANSACTION);
        Objects.requireNonNull(entries, PARAM_ENTRIES);
        Objects.requireNonNull(entryId, PARAM_ENTRY_ID);
        Objects.requireNonNull(baseBranch, "baseBranch");
        Objects.requireNonNull(now, "now");
        if (!hasChanges) {
            return new StoreOutcome.Failed(SOURCE_LOCAL_CHANGES_FAILED, NO_LOCAL_CHANGES,
                    "the checkout has no changes", null);
        }
        var manifest = entries.readSources(entryId)
                .orElseThrow(() -> new IllegalArgumentException(PENDING_ENTRY_MISSING
                        .formatted(entryId)));
        var fileName = "local-changes/capture-request.json";
        if (hasFile(manifest, fileName)) {
            return new StoreOutcome.Failed(SOURCE_LOCAL_CHANGES_FAILED, DUPLICATE_SOURCE, null, null);
        }
        var bytes = ("{\"kind\":\"capture_request\",\"base_branch\":\"" + escape(baseBranch) + "\"}\n")
                .getBytes(StandardCharsets.UTF_8);
        var sourceId = nextSourceId(manifest, "local_changes");
        var source = Source.builder().sourceId(sourceId).kind(Kind.LOCAL_CHANGES)
                .reference("refs/pm-mcp/captures/pending").origin("local_changes").trust(Trust.TRUSTED)
                .files(List.of(file(bytes, fileName))).addedAt(now).build();
        entries.createSourceParent(entryId, fileName);
        var updated = manifest.withSource(source);
        entries.replaceSources(transaction, entryId, updated);
        transaction.create(entryTarget(entryId, fileName), bytes);
        return new StoreOutcome.Stored(source, updated);
    }

    /**
     * The {@code not_now} answer of {@code source-local-changes.confirm}: it returns to {@code start.sources} and adds
     * nothing.
     *
     * @return the none outcome naming {@code start.sources}
     */
    public static StoreOutcome.None notNow() {
        return new StoreOutcome.None(NOT_NOW_TARGET);
    }

    // ---------------------------------------------------------------- helpers

    private static boolean hasFile(SourceManifest manifest, String path) {
        return manifest.sources().stream().flatMap(source -> source.files().stream())
                .anyMatch(file -> file.path().equals(path));
    }

    private static boolean granted(ResolvedReference reference, @Nullable String planId, EntryId entryId,
            GrantCheckPort grants) {
        var request = GrantCheckPort.Request.builder().target(reference.target()).access("read")
                .planId(planId).entryId(planId == null ? entryId.value() : null).build();
        return grants.isGranted(request);
    }

    private static String issueFailureDetail(ProviderReadResult.Failed<?> failed, String forge) {
        var detail = failed.detail();
        if ("no_credential".equals(failed.reason())) {
            if (detail != null) {
                return detail;
            }
            return "the issue is not public and the forge '" + forge + "' has no credential";
        }
        if (detail != null) {
            return detail;
        }
        return failed.reason();
    }

    private static String forgeOf(String host) {
        return switch (host.toLowerCase(Locale.ROOT)) {
            case "github.com" -> GITHUB;
            case "gitlab.com" -> GITLAB;
            case "codeberg.org" -> FORGEJO;
            default -> host.toLowerCase(Locale.ROOT);
        };
    }

    private static SourceFile file(byte[] bytes, String path) {
        return new SourceFile(path, bytes.length, StoreDigest.of(bytes).sha256());
    }

    private static int nextIndex(SourceManifest manifest, Kind kind, String prefix, String suffix) {
        int max = 0;
        for (var source : manifest.sources()) {
            if (source.kind() != kind) {
                continue;
            }
            for (var stored : source.files()) {
                var path = stored.path();
                if (path.startsWith(prefix) && path.endsWith(suffix)) {
                    var middle = path.substring(prefix.length(), path.length() - suffix.length());
                    if (NUMBER.matcher(middle).matches()) {
                        max = Math.max(max, Integer.parseInt(middle));
                    }
                }
            }
        }
        return max + 1;
    }

    private static String nextSourceId(SourceManifest manifest, String candidate) {
        var value = candidate;
        var suffix = 2;
        while (manifest.source(value).isPresent() || value.length() > 64) {
            value = candidate.substring(0, Math.min(candidate.length(), 58)) + "_" + suffix++;
        }
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
    }

    private static String slug(String value) {
        var out = new StringBuilder(value.length());
        var lastHyphen = false;
        for (int index = 0; index < value.length(); index++) {
            var character = Character.toLowerCase(value.charAt(index));
            if ((character >= 'a' && character <= 'z') || (character >= '0' && character <= '9')) {
                out.append(character);
                lastHyphen = false;
            } else if (!out.isEmpty() && !lastHyphen) {
                out.append('-');
                lastHyphen = true;
            }
        }
        if (!out.isEmpty() && out.charAt(out.length() - 1) == '-') {
            out.setLength(out.length() - 1);
        }
        return out.isEmpty() ? "source" : out.toString();
    }

    private static String escape(String value) {
        var out = new StringBuilder(value.length() + 16);
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (character < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) character));
                    } else {
                        out.append(character);
                    }
                }
            }
        }
        return out.toString();
    }

    private static String stringArray(List<String> values) {
        var out = new StringBuilder("[");
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                out.append(',');
            }
            out.append('"').append(escape(values.get(index))).append('"');
        }
        return out.append(']').toString();
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String entryTarget(EntryId entryId, String relativeToSources) {
        return PendingEntryStore.entryPath(entryId, SOURCES + "/" + relativeToSources);
    }

    private static String sourceDirectoryKey(ResolvedReference ref) {
        return encodeSegment(ref.forge()) + "-" + encodeSegment(ref.owner()) + "-" + encodeSegment(ref.name())
                + "-" + ref.number();
    }

    private static String encodeSegment(String value) {
        var out = new StringBuilder();
        for (byte raw : value.getBytes(StandardCharsets.UTF_8)) {
            int character = raw & 0xff;
            if ((character >= 'a' && character <= 'z') || (character >= 'A' && character <= 'Z')
                    || (character >= '0' && character <= '9') || character == '-' || character == '_'
                    || character == '.') {
                out.append((char) character);
            } else {
                var hex = "0123456789ABCDEF";
                out.append('%').append(hex.charAt((character >> 4) & 0xf)).append(hex.charAt(character & 0xf));
            }
        }
        return out.isEmpty() ? "source" : out.toString();
    }
}
