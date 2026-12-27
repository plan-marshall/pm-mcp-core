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

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.spi.CredentialIdentity;
import de.planmarshall.core.spi.GrantCheckPort;
import de.planmarshall.core.spi.IngestionValidationPort;
import de.planmarshall.core.spi.IngestionValidationPort.Report;
import de.planmarshall.core.spi.IssueView;
import de.planmarshall.core.spi.ProviderReadPort;
import de.planmarshall.core.spi.ProviderReadResult;
import de.planmarshall.core.spi.PullRequestView;
import de.planmarshall.core.spi.SourceUrl;
import de.planmarshall.core.store.ChatOrigin;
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
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.text.HiddenCharacters;
import de.planmarshall.workflow.chat.StartChat;
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.screening.FlaggedChanges;
import de.planmarshall.workflow.screening.PullRequestChange;
import de.planmarshall.workflow.screening.PullRequestFlags;

/**
 * The per-kind logic of a start's sources (State Catalogue § Starting from the Clients and § Source Units; Phase
 * Workflows § Plan Source Contracts): the description, the issue, the pull request, the lesson and the local changes
 * as sources in the entry's source directory, and the removal of a stored source. Every write is a target of the
 * caller's {@link ScopeTransaction} of the workspace scope; the manifest is the record of the sources, so a stored
 * source is never rewritten and a removal deletes both the source's files and its manifest entry.
 * <p>
 * The engine never relies on a provider module: the issue view, the pull-request view and the credential identity
 * arrive through {@link ProviderReadPort} as data, and a cross-repository issue read asks {@link GrantCheckPort}
 * first. Issue and pull-request URLs use the shared framework-free {@link SourceUrl} contract; a pull request is
 * adopted only from the project's own repository. The lesson's premise check and retirement work over the shipped
 * {@link LessonStore}; the lesson's remedy travels in the manifest source, and a lesson derived from untrusted text is
 * stored untrusted and unscreened. Each source mutation reads and replaces the manifest in the caller's transaction;
 * a caller staging two transactions on one manifest must commit the first before reading and staging the second.
 *
 * @since 0.1
 */
@UtilityClass
public class StartSources {

    private static final CuiLogger LOGGER = new CuiLogger(StartSources.class);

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
    private static final String HTTPS = "https://";
    private static final String GITHUB = "github";
    private static final String GITLAB = "gitlab";
    private static final String FORGEJO = "forgejo";
    /** The forges a start reads; a derived provider is one of them. */
    private static final List<String> FORGES = List.of(GITHUB, GITLAB, FORGEJO);
    private static final String UNKNOWN_FORGE = "unknown_forge";
    private static final String MALFORMED_URL = "malformed_url";
    private static final String NOT_HTTPS = "not_https";
    private static final String URL_USER_INFO = "url_user_info";
    private static final String DOTTED_SEGMENT = "dotted_segment";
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

    private static final String PARAM_TEXT = "text";

    private static final String PARAM_NOW = "now";
    private static final String PARAM_VALIDATION = "validation";
    private static final String RATE_LIMITED = "rate_limited";

    private static final StoreOutcome INVALID_DESCRIPTION = new StoreOutcome.Failed("start.store-description",
            "invalid_description", "the description is 1 to %d characters".formatted(StartChat.DESCRIPTION_MAX_LENGTH),
            null);
    private static final String URL_NAMES_NO = "the URL names no ";
    private static final String ISSUE_WORD = "issue";
    private static final String PULL_REQUEST_WORD = "pull request";
    private static final String ANOTHER_REFERENCE = "the forge answered another reference than the one named, as for a "
            + "moved or renamed repository";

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
         * @param cleaning every change the level-1 validator made to an external text and every rule the text hit, for
         *                 the operator; empty for a source of this machine
         * @since 0.1
         */
        record Stored(Source source, SourceManifest manifest, List<Report> cleaning) implements StoreOutcome {

            /** @throws NullPointerException if a component is {@code null} */
            public Stored {
                Objects.requireNonNull(source, "source");
                Objects.requireNonNull(manifest, "manifest");
                cleaning = List.copyOf(Objects.requireNonNull(cleaning, "cleaning"));
            }

            private Stored(Source source, SourceManifest manifest) {
                this(source, manifest, List.of());
            }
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
     * @param host     the forge host, for example {@code github.com}
     * @param owner    the owner or organisation
     * @param name     the repository name
     * @param provider the project's derived provider (the derived fact {@code ci_provider}: {@code github},
     *                 {@code gitlab}, {@code forgejo}), which names the forge of the host whatever the host is called,
     *                 so a self-hosted forge is read by its own rules; {@code null} where the caller knows none, and
     *                 the forge is then read from the host name
     * @since 0.1
     */
    @Builder
    public record Repository(String host, String owner, String name, @Nullable String provider) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a component is blank, or the provider is none of the three forges
         */
        public Repository {
            Objects.requireNonNull(host, "host");
            Objects.requireNonNull(owner, "owner");
            Objects.requireNonNull(name, "name");
            host = normalizeHost(host);
            if (host.isBlank() || owner.isBlank() || name.isBlank()) {
                throw new IllegalArgumentException("A repository names its host, owner and name");
            }
            if (provider != null && !FORGES.contains(provider)) {
                throw new IllegalArgumentException("A derived provider is one of " + FORGES);
            }
        }

        /**
         * A repository whose forge is read from its host name.
         *
         * @param host  the forge host
         * @param owner the owner or organisation
         * @param name  the repository name
         */
        public Repository(String host, String owner, String name) {
            this(host, owner, name, null);
        }

        /** @return the repository's web base, without a trailing slash */
        public String webBase() {
            return HTTPS + host + "/" + owner + "/" + name;
        }

        /**
         * @return the forge key: that of a host whose forge is fixed ({@code github.com}, {@code gitlab.com},
         *         {@code codeberg.org}), which no provider overrides, else the derived provider, else the host name
         */
        public String forge() {
            return fixedForge(host).orElse(provider != null ? provider : hostName(host));
        }

        /**
         * The forge of a host as this project reads it: the project's own host is its derived provider's, every other
         * host is read from its name as before.
         *
         * <p>The hosts are compared by their names: a URL resolution asks with the name alone, so a port of the
         * project's host does not make it another host here. The port stays part of the repository a grant covers.
         *
         * @param otherHost a host, with or without a port
         * @return the forge key
         */
        String forgeOfHost(String otherHost) {
            return hostName(otherHost).equals(hostName(host)) ? forge() : forgeOf(otherHost);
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
     * @param forge           the forge key the reference was resolved with: the project's derived provider for a
     *                        reference on its own host, else the key of the host name
     * @since 0.1
     */
    @Builder
    public record ResolvedReference(String url, String host, String owner, String name, int number,
    boolean otherRepository, String forge) {

        /** @throws NullPointerException if the forge is {@code null} */
        public ResolvedReference {
            Objects.requireNonNull(forge, "forge");
        }

        /** @return the repository target the grant check names */
        public String target() {
            return HTTPS + host + "/" + owner + "/" + name;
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
     * @param validation the level-1 validator every fetched text passes before it is stored
     * @param hooksDirectory the project's effective {@code core.hooksPath}, repository-relative, whose files a foreign
     *                  pull request may not change unseen; {@code null} where none is set
     * @since 0.1
     */
    @Builder
    public record SourceRequest(String reference, Repository own, @Nullable String planId, GrantCheckPort grants,
    ProviderReadPort provider, IngestionValidationPort validation, @Nullable String hooksDirectory) {

        /** @throws NullPointerException if a required component is {@code null} */
        public SourceRequest {
            Objects.requireNonNull(reference, PARAM_REFERENCE);
            Objects.requireNonNull(own, "own");
            Objects.requireNonNull(grants, "grants");
            Objects.requireNonNull(provider, "provider");
            Objects.requireNonNull(validation, PARAM_VALIDATION);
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
     * @param validation  the level-1 validator for {@code USE}; nullable otherwise
     * @since 0.1
     */
    @Builder
    public record PremiseTargets(@Nullable LessonStore lessonStore, @Nullable ScopeTransaction lessonTx,
    LessonId lessonId, @Nullable ScopeTransaction entryTx, @Nullable PendingEntryStore entries,
    @Nullable EntryId entryId, @Nullable IngestionValidationPort validation) {
    }

    /**
     * The reference cannot be resolved.
     *
     * @param cause  the cause, for example {@code malformed_url}
     * @param detail the detail the operator reads
     * @since 0.1
     */
    public record ReferenceRefused(String cause, String detail) implements Referenced {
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
            var kind = pullRequest ? SourceUrl.Kind.PULL_REQUEST : SourceUrl.Kind.ISSUE;
            var url = new SourceUrl(own.forge(), HTTPS + host, own.owner(), own.name(), number, kind)
                    .canonicalUrl();
            return resolved(url, host, own.owner(), own.name(), number, own);
        }
        var resolution = SourceUrl.resolve(text, host -> Optional.of(own.forgeOfHost(host)));
        if (resolution.outcome() != SourceUrl.Outcome.RESOLVED) {
            var cause = switch (resolution.failure()) {
                case UNKNOWN_FORGE -> UNKNOWN_FORGE;
                case MALFORMED_URL, PATH, SEGMENTS -> MALFORMED_URL;
                case NOT_HTTPS -> NOT_HTTPS;
                case USER_INFO -> URL_USER_INFO;
                case DOTTED_SEGMENT -> DOTTED_SEGMENT;
                case NON_NUMERIC, GRAMMAR, TAB, REPOSITORY -> NOT_READABLE;
                case NUMBER_RANGE -> NOT_FOUND;
                case NONE -> throw new IllegalStateException("A failed resolution carries a failure");
            };
            return new ReferenceRefused(cause, resolution.detail());
        }
        var source = Objects.requireNonNull(resolution.resolved(), "resolved");
        var expected = pullRequest ? SourceUrl.Kind.PULL_REQUEST : SourceUrl.Kind.ISSUE;
        if (source.kind() != expected) {
            return new ReferenceRefused(NOT_READABLE, URL_NAMES_NO
                    + (pullRequest ? PULL_REQUEST_WORD : ISSUE_WORD));
        }
        return resolved(source.canonicalUrl(), source.hostPort(), source.ownerOrPath(), source.name(),
                source.number(), own);
    }

    private static Referenced resolved(String url, String host, String owner, String name, int number,
            Repository own) {
        if (url.length() > MAX_ORIGIN_LENGTH) {
            return new ReferenceRefused(NOT_READABLE, "the reference URL is longer than 512 characters");
        }
        boolean other = !host.equalsIgnoreCase(own.host()) || !owner.equalsIgnoreCase(own.owner())
                || !name.equalsIgnoreCase(own.name());
        return new Resolved(new ResolvedReference(url, host, owner, name, number, other, own.forgeOfHost(host)));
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
        Objects.requireNonNull(text, PARAM_TEXT);
        Objects.requireNonNull(now, PARAM_NOW);
        if (invalidDescription(text)) {
            return INVALID_DESCRIPTION;
        }
        var manifest = entries.readSources(entryId)
                .orElseThrow(() -> new IllegalArgumentException(PENDING_ENTRY_MISSING
                        .formatted(entryId)));
        var source = description(manifest, text, origin, now);
        var updated = manifest.withSource(source);
        entries.replaceSources(transaction, entryId, updated);
        transaction.create(entryTarget(entryId, source.reference()), text.getBytes(StandardCharsets.UTF_8));
        return new StoreOutcome.Stored(source, updated);
    }

    /**
     * Creates a pending entry with its first description stored, in the one transaction: the entry a follow-up from
     * a chat about ended work opens ({@code start.open}, {@code follow_up}), which exists only with its description.
     *
     * @param transaction the workspace transaction
     * @param entries     the pending entry store
     * @param entry       the new entry's record
     * @param text        the description text
     * @param origin      the chat and the turn of the proposal the operator accepted
     * @param now         the instant the source is added
     * @return the stored source, or the failure of a description outside its bounds, which creates nothing
     * @throws IllegalArgumentException if an entry of the id exists already
     */
    public static StoreOutcome createWithDescription(ScopeTransaction transaction, PendingEntryStore entries,
            PendingEntryRecord entry, String text, ChatOrigin origin, Instant now) {
        Objects.requireNonNull(transaction, PARAM_TRANSACTION);
        Objects.requireNonNull(entries, PARAM_ENTRIES);
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(text, PARAM_TEXT);
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(now, PARAM_NOW);
        if (invalidDescription(text)) {
            return INVALID_DESCRIPTION;
        }
        var source = description(SourceManifest.empty(), text, origin, now);
        var manifest = SourceManifest.empty().withSource(source);
        entries.create(transaction, entry, manifest);
        transaction.create(entryTarget(entry.entryId(), source.reference()), text.getBytes(StandardCharsets.UTF_8));
        return new StoreOutcome.Stored(source, manifest);
    }

    /**
     * The pending entry {@link #createWithDescription} opened for one accepted proposal: its first description is the
     * text and names the chat and the turn. An entry without its record, or whose record or manifest cannot be read, is
     * passed over: it is no start a caller could go on with.
     *
     * @param entries the pending entry store; the caller holds the workspace lock and has recovered the workspace
     * @param text    the accepted description text
     * @param origin  the chat and the turn of the accepted proposal
     * @return the entry; empty when none is pending, also when its start was created or abandoned since
     */
    static Optional<EntryId> entryDescribedBy(PendingEntryStore entries, String text, ChatOrigin origin) {
        var files = List.of(file(text.getBytes(StandardCharsets.UTF_8), DESCRIPTION_PREFIX + "1.md"));
        return entries.entryIds().stream().filter(entryId -> readableSources(entries, entryId).stream()
                .anyMatch(source -> origin.equals(source.chatOrigin()) && files.equals(source.files()))).findFirst();
    }

    private static List<Source> readableSources(PendingEntryStore entries, EntryId entryId) {
        try {
            return entries.read(entryId).flatMap(_ -> entries.readSources(entryId)).map(SourceManifest::sources)
                    .orElse(List.of());
        } catch (StoreRefusal | UncheckedIOException _) {
            return List.of();
        }
    }

    private static boolean invalidDescription(String text) {
        var length = text.codePointCount(0, text.length());
        return length < 1 || length > StartChat.DESCRIPTION_MAX_LENGTH || text.isBlank();
    }

    /** The manifest entry of the next description of a manifest: trusted, never screened. */
    private static Source description(SourceManifest manifest, String text, @Nullable ChatOrigin origin,
            Instant now) {
        var index = nextIndex(manifest, Kind.DESCRIPTION, DESCRIPTION_PREFIX, ".md");
        var fileName = DESCRIPTION_PREFIX + index + ".md";
        return Source.builder().sourceId(nextSourceId(manifest, "description_" + index)).kind(Kind.DESCRIPTION)
                .reference(fileName).origin(origin == null ? "operator" : ChatOrigin.KIND).chatOrigin(origin)
                .trust(Trust.TRUSTED).files(List.of(file(text.getBytes(StandardCharsets.UTF_8), fileName)))
                .addedAt(now).build();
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
            return readFailed(SOURCE_ISSUE_FAILED, failed, ref);
        }
        if (!(read instanceof ProviderReadResult.Ok<?>(var answer)) || !(answer instanceof IssueView issue)) {
            throw new IllegalStateException("The provider read answered no issue view");
        }
        if (!names(issue.url(), ref, SourceUrl.Kind.ISSUE)) {
            return new StoreOutcome.Failed(SOURCE_ISSUE_FAILED, NOT_READABLE, ANOTHER_REFERENCE, null);
        }
        var manifest = entries.readSources(entryId)
                .orElseThrow(() -> new IllegalArgumentException(PENDING_ENTRY_MISSING
                        .formatted(entryId)));
        var directory = "issues/" + sourceDirectoryKey(ref) + "/";
        if (hasFile(manifest, directory + ISSUE_FILE)) {
            return new StoreOutcome.Failed(SOURCE_ISSUE_FAILED, DUPLICATE_SOURCE, ref.url(), null);
        }
        var cleaning = new Cleaning(request.validation(), ref.url());
        var title = cleaning.line(issue.title());
        var markdown = "# " + title + "\n\n" + cleaning.text(issue.body()) + "\n";
        var markdownBytes = markdown.getBytes(StandardCharsets.UTF_8);
        var milestone = issue.milestone() == null ? "null"
                : "\"" + escape(cleaning.line(issue.milestone())) + "\"";
        var json = "{\"url\":\"" + escape(issue.url()) + "\",\"title\":\"" + escape(title)
                + "\",\"state\":\"" + escape(issue.state()) + "\",\"labels\":"
                + stringArray(cleaning.lines(issue.labels())) + ",\"milestone\":" + milestone + ",\"assignees\":"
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
        return new StoreOutcome.Stored(source, updated, cleaning.reports());
    }

    /**
     * Stores a pull request as a source: resolves the reference to its URL, reads it through the provider port, stores
     * its head, holds the changed files a foreign pull request may not change unseen in
     * {@link FlaggedChanges#FILE_NAME}, and marks its changed files untrusted unless the operator authored the pull request (the operator's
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
        if (ref.otherRepository()) {
            if (!granted(ref, request.planId(), entryId, request.grants())) {
                return new StoreOutcome.Failed(SOURCE_PR_FAILED, GRANT_MISSING,
                        "no grant covers " + ref.target(), null);
            }
            return new StoreOutcome.Failed(SOURCE_PR_FAILED, NOT_READABLE,
                    "the pull request is not in the project's repository", null);
        }
        var read = request.provider().readPullRequest(ref.url());
        if (read instanceof ProviderReadResult.Failed<?> failed) {
            return readFailed(SOURCE_PR_FAILED, failed, ref);
        }
        if (!(read instanceof ProviderReadResult.Ok<?>(var answer))
                || !(answer instanceof PullRequestView pullRequest)) {
            throw new IllegalStateException("The provider read answered no pull-request view");
        }
        if (!names(pullRequest.url(), ref, SourceUrl.Kind.PULL_REQUEST)) {
            return new StoreOutcome.Failed(SOURCE_PR_FAILED, NOT_READABLE, ANOTHER_REFERENCE, null);
        }
        if (pullRequest.state() != PullRequestView.State.OPEN) {
            return new StoreOutcome.Failed(SOURCE_PR_FAILED, PR_NOT_OPEN, "the pull request is not open", null);
        }
        if (!pullRequest.headWritable()) {
            return new StoreOutcome.Failed(SOURCE_PR_FAILED, HEAD_NOT_WRITABLE, pullRequest.headSha(), null);
        }
        var authored = isOperatorAuthored(pullRequest,
                request.provider().credentialIdentity(ref.forge()).orElse(null));
        var manifest = entries.readSources(entryId)
                .orElseThrow(() -> new IllegalArgumentException(PENDING_ENTRY_MISSING
                        .formatted(entryId)));
        var directory = "pull-request/" + sourceDirectoryKey(ref) + "/";
        if (hasFile(manifest, directory + PULL_REQUEST_FILE)) {
            return new StoreOutcome.Failed(SOURCE_PR_FAILED, DUPLICATE_SOURCE, ref.url(), null);
        }
        var cleaning = new Cleaning(request.validation(), ref.url());
        var markdown = "# " + cleaning.line(pullRequest.title()) + "\n\n" + cleaning.text(pullRequest.body()) + "\n";
        var markdownBytes = markdown.getBytes(StandardCharsets.UTF_8);
        var json = "{\"url\":\"" + escape(pullRequest.url()) + "\",\"head_sha\":\""
                + escape(pullRequest.headSha()) + "\",\"head_branch\":\"" + escape(pullRequest.headBranch())
                + "\",\"base_branch\":\"" + escape(pullRequest.baseBranch()) + "\",\"author\":\""
                + escape(pullRequest.author()) + "\",\"operator_authored\":" + authored
                + ",\"changed_files_trusted\":" + authored + ",\"changed_paths\":"
                + stringArray(pullRequest.changedPaths()) + ",\"changed_paths_complete\":"
                + pullRequest.changedPathsComplete() + "}\n";
        var jsonBytes = json.getBytes(StandardCharsets.UTF_8);
        var sourceId = nextSourceId(manifest, "pr_" + ref.number());
        var files = new ArrayList<>(List.of(file(markdownBytes, directory + PULL_REQUEST_FILE),
                file(jsonBytes, directory + PULL_REQUEST_JSON)));
        var held = authored ? Optional.<byte[]>empty() : flaggedChanges(pullRequest, request);
        held.ifPresent(bytes -> files.add(file(bytes, directory + FlaggedChanges.FILE_NAME)));
        var source = Source.builder().sourceId(sourceId).kind(Kind.PR).reference(ref.url()).origin(ref.url())
                .trust(Trust.UNTRUSTED).files(files).addedAt(now).verdict(Verdict.UNSCREENED).build();
        entries.createSourceParent(entryId, directory + PULL_REQUEST_FILE);
        var updated = manifest.withSource(source);
        entries.replaceSources(transaction, entryId, updated);
        transaction.create(entryTarget(entryId, directory + PULL_REQUEST_FILE), markdownBytes);
        transaction.create(entryTarget(entryId, directory + PULL_REQUEST_JSON), jsonBytes);
        held.ifPresent(bytes -> transaction.create(entryTarget(entryId, directory + FlaggedChanges.FILE_NAME), bytes));
        return new StoreOutcome.Stored(source, updated, cleaning.reports());
    }

    /**
     * What the rule over the changed files holds of a pull request the operator did not author, with the diffs the
     * operator is shown. The diffs are read only where the rule hits; a failed read leaves the files flagged without
     * their diff, so that an acceptance covers no later head of them.
     */
    private static Optional<byte[]> flaggedChanges(PullRequestView pullRequest, SourceRequest request) {
        var change = PullRequestChange.of(pullRequest, request.hooksDirectory());
        var paths = List.copyOf(PullRequestFlags.pathsToShow(change));
        var diffs = paths.isEmpty() ? Map.<String, String>of() : diffs(pullRequest, request, paths);
        var flags = PullRequestFlags.flags(change, diffs, List.of());
        return flags.isEmpty() ? Optional.empty()
                : Optional.of(new FlaggedChanges(pullRequest.headSha(), flags).write());
    }

    private static Map<String, String> diffs(PullRequestView pullRequest, SourceRequest request, List<String> paths) {
        var read = request.provider().readPullRequestDiffs(pullRequest.url(), pullRequest.headSha(), paths);
        if (read instanceof ProviderReadResult.Failed<?> failed) {
            LOGGER.warn(WorkflowLogMessages.WARN.FLAGGED_DIFFS_UNREAD, pullRequest.url(), failed.reason());
        }
        return read.valueIfPresent().orElse(Map.of());
    }

    /**
     * @param pullRequest the pull request
     * @param identity    the credential identity; {@code null} where the forge reported none
     * @return whether the operator's forge login authored the pull request; never without a login to compare, so a pull
     *         request without an author stays untrusted
     */
    public static boolean isOperatorAuthored(PullRequestView pullRequest, @Nullable CredentialIdentity identity) {
        Objects.requireNonNull(pullRequest, "pullRequest");
        if (identity == null || pullRequest.author().isBlank()) {
            return false;
        }
        return identity.effectiveOperatorLogin().equalsIgnoreCase(pullRequest.author());
    }

    /**
     * Whether the answer of the forge names the reference that was resolved and granted. A forge follows the redirect
     * of a renamed or transferred repository, so its answer can be the content of one no grant covers.
     */
    private static boolean names(String answered, ResolvedReference ref, SourceUrl.Kind kind) {
        return SourceUrl.resolve(answered,
                host -> Optional.of(hostName(host).equals(hostName(ref.host())) ? ref.forge() : forgeOf(host)))
                .url()
                .filter(url -> url.kind() == kind && url.number() == ref.number()
                        && url.target().equalsIgnoreCase(ref.target()))
                .isPresent();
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
        var refusal = StartGate.lessonRefusal(resolution);
        if (refusal.isEmpty() && resolution instanceof LessonResolution.Found found) {
            return new LessonAvailable(found.lesson());
        }
        return new LessonUnavailable(refusal.orElseGet(() -> resolution.state().wireName()));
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
                    Objects.requireNonNull(targets.entryId(), PARAM_ENTRY_ID), lesson, evidence,
                    Objects.requireNonNull(targets.validation(), PARAM_VALIDATION), now);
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
     * {@code derived_from_untrusted}, in which case it is stored untrusted and unscreened. The remedy of a trusted
     * lesson travels as the reference of the manifest source, and the evidence of a failed premise as its origin. Both
     * become part of {@code request.md}, which models read, so those of an untrusted lesson are written into its file
     * instead, where the screener sees them and the verdict holds them back.
     *
     * @param transaction the workspace transaction
     * @param entries     the pending entry store
     * @param entryId     the entry
     * @param lesson      the lesson
     * @param evidence    the premise evidence, or {@code null}
     * @param validation  the level-1 validator, which only a lesson derived from untrusted text passes
     * @param now         the instant the source is added
     * @return the stored source, or the duplicate failure
     */
    public static StoreOutcome storeLesson(ScopeTransaction transaction, PendingEntryStore entries,
            EntryId entryId, Lesson lesson, @Nullable String evidence, IngestionValidationPort validation, Instant now) {
        Objects.requireNonNull(transaction, PARAM_TRANSACTION);
        Objects.requireNonNull(entries, PARAM_ENTRIES);
        Objects.requireNonNull(entryId, PARAM_ENTRY_ID);
        Objects.requireNonNull(lesson, "lesson");
        Objects.requireNonNull(validation, PARAM_VALIDATION);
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
        var untrusted = frontMatter.derivedFromUntrusted();
        var cleaning = new Cleaning(validation, null);
        var remedy = frontMatter.remedy();
        var statement = remedy.statement() + (remedy.check() != null ? " (check: " + remedy.check() + ")" : "");
        var kind = "remedy " + remedy.kind().wireName() + ": ";
        var body = untrusted ? untrustedLesson(cleaning, lesson.body(), kind + statement, evidence) : lesson.body();
        var reference = kind + (untrusted ? "in the stored lesson" : statement);
        var origin = evidence == null || untrusted ? "lesson-store" : evidence;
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
        return new StoreOutcome.Stored(source, updated, cleaning.reports());
    }

    private static String untrustedLesson(Cleaning cleaning, String body, String remedy, @Nullable String evidence) {
        var text = cleaning.text(body).stripTrailing() + "\n\n" + cleaning.text(remedy).strip() + "\n";
        return evidence == null ? text : text + "\n" + cleaning.text("premise " + evidence).strip() + "\n";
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

    /**
     * The level-1 cleaning of the texts of one source, which collects what the validator reports. An identifier (a
     * login, a branch, a path) is no text: it is stored as the forge names it, or it would name something else.
     */
    private static final class Cleaning {

        private static final Pattern LINE_BREAKS = Pattern.compile("\\R+");

        private final IngestionValidationPort validation;
        private final @Nullable String sourceUrl;
        private final List<Report> collected = new ArrayList<>();

        private Cleaning(IngestionValidationPort validation, @Nullable String sourceUrl) {
            this.validation = validation;
            this.sourceUrl = sourceUrl;
        }

        private String text(String text) {
            var cleaned = validation.clean(text, sourceUrl);
            collected.addAll(cleaned.reports());
            return cleaned.text();
        }

        /** A text of one line, which a line break in it cannot turn into more. */
        private String line(String text) {
            return LINE_BREAKS.matcher(text(text).strip()).replaceAll(" ");
        }

        private List<String> lines(List<String> texts) {
            return texts.stream().map(this::line).toList();
        }

        private List<Report> reports() {
            return List.copyOf(collected);
        }
    }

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

    /** The failure of a fetch with the provider's cause. Nothing here fetches again: the operator does, or nobody. */
    private static StoreOutcome readFailed(String stage, ProviderReadResult.Failed<?> failed, ResolvedReference ref) {
        if (RATE_LIMITED.equals(failed.reason())) {
            LOGGER.warn(WorkflowLogMessages.WARN.SOURCE_RATE_LIMITED, ref.url(), failed.resetsAt());
        }
        return new StoreOutcome.Failed(stage, failed.reason(), issueFailureDetail(failed, ref.forge()),
                failed.resetsAt());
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

    private static String normalizeHost(String host) {
        var name = host.toLowerCase(Locale.ROOT);
        return name.endsWith(":443") ? name.substring(0, name.length() - 4) : name;
    }

    private static String forgeOf(String host) {
        return fixedForge(host).orElseGet(() -> hostName(host));
    }

    /** The name of a host in lower case, without its port; an IPv6 literal keeps its brackets. */
    private static String hostName(String host) {
        var name = normalizeHost(host);
        var bracket = name.indexOf(']');
        if (name.startsWith("[") && bracket > 0) {
            return name.substring(0, bracket + 1);
        }
        var colon = name.lastIndexOf(':');
        return colon > 0 && name.indexOf(':') == colon ? name.substring(0, colon) : name;
    }

    /**
     * The forge of a host whose forge is fixed by its whole name; empty for every other host. Such a host takes the
     * provider of its project, and without one it is its own key.
     */
    private static Optional<String> fixedForge(String host) {
        return switch (hostName(host)) {
            case "github.com" -> Optional.of(GITHUB);
            case "gitlab.com" -> Optional.of(GITLAB);
            case "codeberg.org" -> Optional.of(FORGEJO);
            default -> Optional.empty();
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

    /**
     * A JSON string of a value as the forge names it. A hidden character of an identifier is written as its escape: it
     * names the same thing, and whoever reads the file sees it.
     */
    private static String escape(String value) {
        var out = new StringBuilder(value.length() + 16);
        value.codePoints().forEach(character -> {
            switch (character) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    var text = Character.toString(character);
                    if (character < 0x20 || HiddenCharacters.isHidden(text)) {
                        text.chars().forEach(unit -> out.append(String.format(Locale.ROOT, "\\u%04x", unit)));
                    } else {
                        out.append(text);
                    }
                }
            }
        });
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
        var identity = (ref.target() + "/" + ref.number()).toLowerCase(Locale.ROOT);
        var hash = StoreDigest.of(identity.getBytes(StandardCharsets.UTF_8)).sha256().substring(0, 12);
        var label = slug(ref.forge() + "-" + ref.owner() + "-" + ref.name());
        if (label.length() > 64) {
            label = label.substring(0, 64);
            while (label.endsWith("-")) {
                label = label.substring(0, label.length() - 1);
            }
        }
        return label + "-" + ref.number() + "-" + hash;
    }
}
