/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.workspace;

import static de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.GrantCheckPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.GrantLog;
import de.planmarshall.core.store.GrantRecord;
import de.planmarshall.core.store.GrantRecord.Access;
import de.planmarshall.core.store.GrantRecord.RepoTarget;
import de.planmarshall.core.store.GrantRecord.Target;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * The one decision "may this plan, or this start, reach that target outside the project" (PM-SEC-2, PM-SEC-6; Store
 * Schemas § Access Grant Record): every access to another enrolled project (its checkout or its archived plans), every
 * provider read of an organisation, a group or a repository outside the project, and every read of an issue or a pull
 * request of another repository named as a source of a start asks it before it runs.
 * <p>
 * A plan's access is decided on the plan's store alone, on the lines given after the plan was created: the lines a
 * start left there are its record and grant the plan nothing. A start's source, asked before a plan exists, is decided
 * on the store of its pending entry and on the workspace's, whose lines count only under the enrolment they were given
 * under: a line given before the enrolment in force began grants nothing. A grant admits an access to the same target
 * with an access it covers; a read grant admits no write, and a grant of another plan, another entry or another target
 * admits nothing. With no grant the answer is {@link Held}: the condition {@code precondition_unmet} with the reason
 * {@code grant_missing}, which the engine holds for the operator with the grant as its act.
 * <p>
 * The check keeps no state. Every call reads the stores again, so the hold's retry after the operator's grant finds
 * it. Only a store whose bytes are the ones its digest sidecar records counts ({@link GrantLog#readVerified()}), so a
 * line written outside a transaction grants nothing, and a store that cannot be decided on is answered as no grant:
 * the check fails closed and never throws for it.
 * <p>
 * It implements the grant-check port of a start's cross-repository read ({@link GrantCheckPort}), whose target is the
 * URL of a repository.
 *
 * @since 0.1
 */
public final class AccessGrantCheck implements GrantCheckPort {

    /** The condition an access without a grant raises. */
    public static final String CONDITION = "precondition_unmet";

    /** The reason of the condition, {@code facts.reason}. */
    public static final String GRANT_MISSING = "grant_missing";

    private static final CuiLogger LOGGER = new CuiLogger(AccessGrantCheck.class);

    private static final String HTTPS = "https";

    private static final String NOT_VERIFIED = "a store does not match the digest sidecar of its scope";

    private static final String NO_ENROLMENT = "the project store names no enrolment in force";

    private final Path base;
    private final String projectId;
    @Nullable
    private final String providerHost;

    /**
     * One access outside the project, as the operation that needs it asks.
     *
     * @param target  the target the operation reaches
     * @param access  the access it needs
     * @param planId  the plan that asks; {@code null} when a start's source asks
     * @param entryId the pending entry of the start's source; {@code null} when a plan asks
     * @since 0.1
     */
    @Builder
    public record Question(Target target, Access access, @Nullable String planId, @Nullable EntryId entryId) {

        /**
         * @throws NullPointerException     if the target or the access is {@code null}
         * @throws IllegalArgumentException if neither or both of the plan id and the entry id are set
         */
        public Question {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(access, "access");
            if ((planId == null) == (entryId == null)) {
                throw new IllegalArgumentException("An access names either the plan or the entry that asks");
            }
        }

        /** @return the plan or the entry that asks, as a log record names it */
        String asker() {
            return planId != null ? planId : String.valueOf(entryId);
        }
    }

    /**
     * The answer of the check.
     *
     * @since 0.1
     */
    public sealed interface Decision permits Granted, Held {
    }

    /**
     * A grant admits the access.
     *
     * @param grant the line that admits it
     * @since 0.1
     */
    public record Granted(GrantRecord grant) implements Decision {

        /** @throws NullPointerException if the grant is {@code null} */
        public Granted {
            Objects.requireNonNull(grant, "grant");
        }
    }

    /**
     * No grant admits the access: it is held for the operator, whose act is the grant.
     *
     * @param question the access that found no grant
     * @since 0.1
     */
    public record Held(Question question) implements Decision {

        /** @throws NullPointerException if the question is {@code null} */
        public Held {
            Objects.requireNonNull(question, "question");
        }

        /** @return the condition the engine raises, {@code precondition_unmet} */
        public String condition() {
            return CONDITION;
        }

        /** @return the reason of the condition, {@code grant_missing} */
        public String reason() {
            return GRANT_MISSING;
        }

        /** @return the facts of the condition: the reason, the target and the needed access */
        public Map<String, String> facts() {
            return Map.of("reason", GRANT_MISSING, "target", question.target().name(), "access",
                    question.access().wireName());
        }
    }

    /**
     * @param base         the base directory of the runtime
     * @param projectId    the project whose plans and starts ask
     * @param providerHost the host of the project's provider, on which a repository without a host lies;
     *                     {@code null} where the project has no provider
     */
    public AccessGrantCheck(Path base, String projectId, @Nullable String providerHost) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.providerHost = providerHost;
    }

    /**
     * Decides one access.
     *
     * @param question the access
     * @return {@link Granted} with the line that admits it, or {@link Held} with the condition; a store that cannot be
     *         decided on is no grant
     */
    public Decision check(Question question) {
        Objects.requireNonNull(question, "question");
        var grant = grants(question).stream()
                .filter(line -> line.admits(question.target(), question.access(), providerHost)).findFirst();
        if (grant.isPresent()) {
            return new Granted(grant.orElseThrow());
        }
        LOGGER.warn(WARN.ACCESS_WITHOUT_GRANT_HELD, question.access().wireName(), question.target().name(),
                question.asker(), GRANT_MISSING);
        return new Held(question);
    }

    /**
     * The port of a start's cross-repository read: the target is the URL of the repository,
     * {@code https://<host>/<owner>/<name>}. A target that is no such URL, an access that is no access of a grant and
     * an entry id that is none are answered as not granted.
     */
    @Override
    public boolean isGranted(Request request) {
        Objects.requireNonNull(request, "request");
        var target = repository(request.target()).orElse(null);
        var access = Access.fromWireName(request.access()).orElse(null);
        var entry = EntryId.parse(request.entryId()).orElse(null);
        if (target == null || access == null || request.planId() == null && entry == null) {
            return false;
        }
        return check(new Question(target, access, request.planId(), entry)) instanceof Granted;
    }

    /**
     * The lines that can admit the access: the plan's own grants, or the entry's and the workspace's for a start. The
     * two stores of a start are decided apart, so a fault of the project's takes no grant from the entry.
     */
    private List<GrantRecord> grants(Question question) {
        var entryId = question.entryId();
        return entryId == null ? decided(question, () -> ofPlan(question))
                : Stream.of(
                        decided(question, () -> verified(GrantLog.ofEntry(JournalScope.workspace(base, projectId),
                                entryId), question).records()),
                        decided(question, () -> ofProject(question))).flatMap(List::stream).toList();
    }

    private List<GrantRecord> ofPlan(Question question) {
        var plan = JournalScope.plan(base, projectId, Objects.requireNonNull(question.planId(), "planId"));
        var status = verifiedStatus(plan, question).orElse(null);
        return status == null || WorkflowStatus.TERMINAL_PHASES.contains(status.phase()) ? List.of()
                : verified(GrantLog.ofPlan(plan), question).grantedSince(status.createdAt());
    }

    /** The lines the read gives; a store that cannot be read is logged and gives none. */
    private static List<GrantRecord> decided(Question question, Supplier<List<GrantRecord>> read) {
        try {
            return read.get();
        } catch (StoreRefusal | UncheckedIOException | IllegalArgumentException e) {
            LOGGER.warn(e, WARN.GRANT_STORE_NOT_DECIDABLE, question.asker(), e.getMessage());
            return List.of();
        }
    }

    /** The lines given for the project under its enrolment in force; a store with lines that names none is logged. */
    private List<GrantRecord> ofProject(Question question) {
        var lines = verified(GrantLog.ofWorkspace(JournalScope.workspace(base, projectId)), question);
        var project = new ProjectStore(base, projectId);
        if (!lines.records().isEmpty() && project.enrolmentInForce().isEmpty()) {
            LOGGER.warn(WARN.GRANT_STORE_NOT_DECIDABLE, question.asker(), NO_ENROLMENT);
            return List.of();
        }
        return lines.grantedUnder(project);
    }

    /**
     * The status of the plan as its digest sidecar verifies it: the creation instant tells a moved line from a grant
     * of the plan, so a status no transaction wrote decides nothing. A plan without a status has none; a status that
     * does not match the sidecar is logged and gives none.
     */
    private static Optional<WorkflowStatus> verifiedStatus(JournalScope plan, Question question) {
        try {
            return new WorkflowStatusStore(plan).readVerified();
        } catch (IllegalStateException _) {
            LOGGER.warn(WARN.GRANT_STORE_NOT_DECIDABLE, question.asker(), NOT_VERIFIED);
            return Optional.empty();
        }
    }

    /** The lines of a store that matches its digest sidecar; a store that does not is logged and gives none. */
    private static GrantLog.Lines verified(GrantLog log, Question question) {
        var lines = log.readIfVerified().orElse(null);
        if (lines == null) {
            LOGGER.warn(WARN.GRANT_STORE_NOT_DECIDABLE, question.asker(), NOT_VERIFIED);
            return new GrantLog.Lines(log.store(), List.of(), null);
        }
        return lines;
    }

    /** @return the repository of a URL {@code https://<host>/<owner>/<name>}; empty for anything else */
    private static Optional<Target> repository(String url) {
        try {
            var uri = new URI(url);
            var path = uri.getPath();
            if (!HTTPS.equals(uri.getScheme()) || uri.getHost() == null || path == null || path.length() < 2
                    || uri.getQuery() != null || uri.getFragment() != null || uri.getUserInfo() != null) {
                return Optional.empty();
            }
            var name = uri.getHost().toLowerCase(Locale.ROOT);
            var host = uri.getPort() < 0 ? name : name + ":" + uri.getPort();
            return Optional.of(new RepoTarget(path.substring(1), host));
        } catch (URISyntaxException | IllegalArgumentException _) {
            return Optional.empty();
        }
    }
}
