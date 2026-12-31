/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.Catalogue;
import de.planmarshall.core.catalogue.ServerTemplate;
import de.planmarshall.core.catalogue.ServerTemplateCatalogue;
import de.planmarshall.core.catalogue.TemplateRef;
import de.planmarshall.core.catalogue.TemplateVerdict;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.WithheldFilesPort;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.runtime.job.InstallationDigest;
import de.planmarshall.runtime.job.JobConfinementComposer;
import de.planmarshall.runtime.job.JobEnvironmentComposer;
import de.planmarshall.runtime.job.PmExecLauncher;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.job.UpstreamServerScope;
import de.planmarshall.runtime.job.WorkerEgressProxy;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.worker.WorkerTimers;

/**
 * The launcher of local upstream MCP servers (Job Runtime § Local Upstream MCP Servers; Domain Extensions § Local MCP
 * Server Templates): it takes the template reference, the kit item's recorded pin and the project, resolves the
 * effective record through the catalogue's {@link TemplateVerdict}, and refuses a template the catalogue does not hold
 * or one whose effective record is not the referenced version and recorded pin before any process is spawned. A new
 * start also verifies the program against the template's pin before the spawn and refuses `program_unverified` on a
 * different digest, an unreadable file, a relative or bare `argv[0]`, a shared installation prefix or a regular file
 * named by an `argv` element after the first that lies outside the pin.
 * <p>
 * The process is started through {@link PmExecLauncher} with the record's argument vector and its own process group,
 * an environment built from the record's {@code env} allowlist only, the listed confinement of an upstream server of
 * the project ({@link JobConfinementComposer#forUpstreamServer}), and its network through a {@link WorkerEgressProxy}
 * that admits exactly the record's {@code egress_hosts} as a build job's proxy does. The proxy is advisory: the
 * allowlist is the only route by which the server learns of it, so a record with {@code egress_hosts} whose allowlist
 * does not name {@code HTTPS_PROXY} is refused, and keeping the server from every other route is {@code pm-exec}'s.
 * It is no job: the launcher writes no job record, takes no build or model slot and allocates no {@code job_id}; the
 * instance it returns carries its own id.
 * <p>
 * The process is spawned outside the registry monitor; a stop or an owner's end that arrives during the spawn refuses
 * the start with an {@link IllegalStateException} and ends the spawned process group. A launch that fails after its
 * spawn ends the whole process group, not only its leader.
 * <p>
 * A {@code shared} template reuses a live instance of the same owner and reference; concurrent starts of one reference
 * for one owner share one pending launch, and a {@code per_worker} template started for another worker starts another
 * instance. The instance's owner comes from the caller.
 *
 * @since 0.1
 */
public final class UpstreamServerLauncher {

    private static final CuiLogger LOGGER = new CuiLogger(UpstreamServerLauncher.class);

    /**
     * The source of the effective server-template catalogue of a project.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface CatalogueSource {

        /**
         * @param project the project
         * @return the effective catalogue of the server templates
         */
        Catalogue load(ProjectEnrolment project);
    }

    /**
     * The optional seams of the launcher.
     *
     * @param resolver      the egress proxy's resolver seam; {@code null} with {@code connector} for the platform
     * @param connector     the egress proxy's connector seam; {@code null} with {@code resolver} for the platform
     * @param withheldFiles lists the ignored secret files a server may not open; {@code null} for none, which every
     *                      start then reports
     * @since 0.1
     */
    public record Seams(WorkerEgressProxy.@Nullable Resolver resolver,
    WorkerEgressProxy.@Nullable TunnelConnector connector, @Nullable WithheldFilesPort withheldFiles) {
    }

    private final PmExecLauncher launcher;
    private final JobConfinementComposer confinement;
    private final JobEnvironmentComposer environment;
    private final UpstreamServerRegistry registry;
    private final TerminationProtocol termination;
    private final InstantSource clock;
    private final WorkerTimers timers;
    private final AuditSink audit;
    private final CatalogueSource catalogueSource;
    private final WorkerEgressProxy.@Nullable Resolver resolver;
    private final WorkerEgressProxy.@Nullable TunnelConnector connector;
    private final @Nullable WithheldFilesPort withheldFiles;
    private final UpstreamProgramRefusal programRefusal;

    /**
     * @param launcher        the {@code pm-exec} launcher
     * @param confinement     the confinement composer
     * @param environment     the composer of the job environment
     * @param registry        the registry of live instances
     * @param termination     the termination protocol of an instance's process group
     * @param clock           the clock of the idle timeout
     * @param timers          the timers of the idle timeout
     * @param audit           the sink of the egress-refused audit records
     * @param catalogueSource the source of the effective server-template catalogue
     * @throws NullPointerException if an argument is {@code null}
     */
    // java:S107 does not apply: the launcher is built once by the assembly from its runtime seams; the seams stay
    // explicit collaborators as in HoldActs.
    @SuppressWarnings("java:S107")
    public UpstreamServerLauncher(PmExecLauncher launcher, JobConfinementComposer confinement,
            JobEnvironmentComposer environment, UpstreamServerRegistry registry, TerminationProtocol termination,
            InstantSource clock, WorkerTimers timers, AuditSink audit, CatalogueSource catalogueSource) {
        this(launcher, confinement, environment, registry, termination, clock, timers, audit, catalogueSource,
                new Seams(null, null, null), UpstreamProgramRefusal.NONE);
    }

    /**
     * @param launcher        the {@code pm-exec} launcher
     * @param confinement     the confinement composer
     * @param environment     the composer of the job environment
     * @param registry        the registry of live instances
     * @param termination     the termination protocol of an instance's process group
     * @param clock           the clock of the idle timeout
     * @param timers          the timers of the idle timeout
     * @param audit           the sink of the egress-refused audit records
     * @param catalogueSource the source of the effective server-template catalogue
     * @param resolver        the egress proxy's resolver seam; {@code null} with {@code connector} for the platform
     * @param connector       the egress proxy's connector seam; {@code null} with {@code resolver} for the platform
     * @throws NullPointerException     if a required argument is {@code null}
     * @throws IllegalArgumentException if only one of resolver and connector is given
     */
    // java:S107 does not apply: the launcher is built once by the assembly from its runtime seams; the seams stay
    // explicit collaborators as in HoldActs.
    @SuppressWarnings("java:S107")
    public UpstreamServerLauncher(PmExecLauncher launcher, JobConfinementComposer confinement,
            JobEnvironmentComposer environment, UpstreamServerRegistry registry, TerminationProtocol termination,
            InstantSource clock, WorkerTimers timers, AuditSink audit, CatalogueSource catalogueSource,
            WorkerEgressProxy.@Nullable Resolver resolver, WorkerEgressProxy.@Nullable TunnelConnector connector) {
        this(launcher, confinement, environment, registry, termination, clock, timers, audit, catalogueSource,
                new Seams(resolver, connector, null), UpstreamProgramRefusal.NONE);
    }

    /**
     * @param launcher        the {@code pm-exec} launcher
     * @param confinement     the confinement composer
     * @param environment     the composer of the job environment
     * @param registry        the registry of live instances
     * @param termination     the termination protocol of an instance's process group
     * @param clock           the clock of the idle timeout
     * @param timers          the timers of the idle timeout
     * @param audit           the sink of the egress-refused audit records
     * @param catalogueSource the source of the effective server-template catalogue
     * @param programRefusal  the port told about an unverified program
     * @throws NullPointerException if a required argument is {@code null}
     */
    // java:S107 does not apply: the launcher is built once by the assembly from its runtime seams.
    @SuppressWarnings("java:S107")
    public UpstreamServerLauncher(PmExecLauncher launcher, JobConfinementComposer confinement,
            JobEnvironmentComposer environment, UpstreamServerRegistry registry, TerminationProtocol termination,
            InstantSource clock, WorkerTimers timers, AuditSink audit, CatalogueSource catalogueSource,
            UpstreamProgramRefusal programRefusal) {
        this(launcher, confinement, environment, registry, termination, clock, timers, audit, catalogueSource,
                new Seams(null, null, null), programRefusal);
    }

    /**
     * @param launcher        the {@code pm-exec} launcher
     * @param confinement     the confinement composer
     * @param environment     the composer of the job environment
     * @param registry        the registry of live instances
     * @param termination     the termination protocol of an instance's process group
     * @param clock           the clock of the idle timeout
     * @param timers          the timers of the idle timeout
     * @param audit           the sink of the egress-refused audit records
     * @param catalogueSource the source of the effective server-template catalogue
     * @param seams           the optional seams: the egress proxy's resolver and connector, and the listing of the
     *                        ignored secret files
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if only one of resolver and connector is given
     */
    // java:S107 does not apply: the launcher is built once by the assembly from its runtime seams; the seams stay
    // explicit collaborators as in HoldActs.
    @SuppressWarnings("java:S107")
    public UpstreamServerLauncher(PmExecLauncher launcher, JobConfinementComposer confinement,
            JobEnvironmentComposer environment, UpstreamServerRegistry registry, TerminationProtocol termination,
            InstantSource clock, WorkerTimers timers, AuditSink audit, CatalogueSource catalogueSource, Seams seams) {
        this(launcher, confinement, environment, registry, termination, clock, timers, audit, catalogueSource, seams,
                UpstreamProgramRefusal.NONE);
    }

    /**
     * @param launcher        the {@code pm-exec} launcher
     * @param confinement     the confinement composer
     * @param environment     the composer of the job environment
     * @param registry        the registry of live instances
     * @param termination     the termination protocol of an instance's process group
     * @param clock           the clock of the idle timeout
     * @param timers          the timers of the idle timeout
     * @param audit           the sink of the egress-refused audit records
     * @param catalogueSource the source of the effective server-template catalogue
     * @param seams           the optional seams: the egress proxy's resolver and connector, and the listing of the
     *                        ignored secret files
     * @param programRefusal  the port told about an unverified program
     * @throws NullPointerException     if a required argument is {@code null}
     * @throws IllegalArgumentException if only one of resolver and connector is given
     */
    // java:S107 does not apply: the launcher is built once by the assembly from its runtime seams.
    @SuppressWarnings("java:S107")
    public UpstreamServerLauncher(PmExecLauncher launcher, JobConfinementComposer confinement,
            JobEnvironmentComposer environment, UpstreamServerRegistry registry, TerminationProtocol termination,
            InstantSource clock, WorkerTimers timers, AuditSink audit, CatalogueSource catalogueSource, Seams seams,
            UpstreamProgramRefusal programRefusal) {
        Objects.requireNonNull(seams, "seams");
        var egressResolver = seams.resolver();
        var egressConnector = seams.connector();
        this.withheldFiles = seams.withheldFiles();
        this.launcher = Objects.requireNonNull(launcher, "launcher");
        this.confinement = Objects.requireNonNull(confinement, "confinement");
        this.environment = Objects.requireNonNull(environment, "environment");
        this.registry = Objects.requireNonNull(registry, "registry");
        this.termination = Objects.requireNonNull(termination, "termination");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.timers = Objects.requireNonNull(timers, "timers");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.catalogueSource = Objects.requireNonNull(catalogueSource, "catalogueSource");
        this.programRefusal = Objects.requireNonNull(programRefusal, "programRefusal");
        if ((egressResolver == null) != (egressConnector == null)) {
            throw new IllegalArgumentException("The egress proxy seams are both given or both absent");
        }
        this.resolver = egressResolver;
        this.connector = egressConnector;
    }

    /**
     * Starts the upstream server of a template record, or returns the live {@code shared} instance of the same owner
     * and reference.
     *
     * @param reference    the template reference naming the catalogue record
     * @param recordedPin  the pin the kit item recorded at its intake, compared with the effective record's pin
     * @param project      the project whose catalogue and confinement apply
     * @param owner        the single owner of the instance
     * @return the started or reused instance
     * @throws UpstreamRefusal  before any spawn when the template is unknown, outdated, its catalogue unreadable, it
     *                          names {@code egress_hosts} without {@code HTTPS_PROXY} in its {@code env} allowlist, or
     *                          the program does not verify against the template's pin ({@code program_unverified})
     * @throws IOException      if the process cannot be started or the ignored secret files cannot be listed
     * @throws IllegalStateException if the owner is a worker that ended before the start, or the owner ended or the
     *                               runtime stopped admitting starts while the start began or its process spawned
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the owner kind does not match the template state, or the project root is
     *                                  one no server can be confined to (the home, a credential location, the base)
     */
    public UpstreamServerInstance start(TemplateRef reference, String recordedPin, ProjectEnrolment project,
            UpstreamServerOwner owner) throws IOException {
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(recordedPin, "recordedPin");
        Objects.requireNonNull(project, "project");
        Objects.requireNonNull(owner, "owner");
        var start = registry.beginStart(owner);
        UpstreamServerRegistry.Claim claim;
        ServerTemplate template;
        try {
            var catalogue = Objects.requireNonNull(catalogueSource.load(project), "catalogue");
            var verdict = TemplateVerdict.evaluate(reference, recordedPin, catalogue);
            switch (verdict.verdict()) {
                case CURRENT -> {
                    // the effective record is the one the reference and recorded pin name
                }
                case UPDATE_AVAILABLE -> throw UpstreamRefusal.updateAvailable(reference, verdict.version(),
                        verdict.pin());
                case TEMPLATE_UNKNOWN -> throw UpstreamRefusal.templateUnknown(reference);
                case CATALOGUE_UNREADABLE -> throw UpstreamRefusal.catalogueUnreadable(reference);
            }
            template = ServerTemplateCatalogue.find(catalogue, reference.templateId())
                    .orElseThrow(() -> new IllegalStateException(
                            "The current template record cannot be projected: " + reference.text()));
            requireProxyAllowlisted(template, reference);
            var expectedOwner = template.state() == ServerTemplate.State.PER_WORKER ? UpstreamServerOwner.Type.WORKER
                    : UpstreamServerOwner.Type.WORKTREE;
            if (owner.type() != expectedOwner) {
                throw new IllegalArgumentException("An upstream template in state '%s' needs owner '%s', not '%s'"
                        .formatted(template.state().wireName(), expectedOwner.wireName(), owner.type().wireName()));
            }
            claim = registry.claim(owner, reference, recordedPin, start);
        } finally {
            registry.endStart(start);
        }
        if (claim instanceof UpstreamServerRegistry.Claim.Active(UpstreamServerInstance instance)) {
            instance.touch();
            return instance;
        }
        if (claim instanceof UpstreamServerRegistry.Claim.Follower(
                CompletableFuture<UpstreamServerInstance> started)) {
            var instance = await(started);
            instance.touch();
            return instance;
        }
        var reservation = ((UpstreamServerRegistry.Claim.Leader) claim).reservation();
        var instanceId = UpstreamServerInstance.newId();
        WorkerEgressProxy proxy = null;
        Process spawned = null;
        var registered = false;
        Throwable failure = null;
        try {
            verifyProgram(template, reference, recordedPin, project, owner);
            // the listing reads the project's git state; like the spawn it runs outside the registry monitor
            var scope = scope(instanceId, template, owner);
            var withheld = withheldFiles(project, scope);
            var startedProxy = startEgress(instanceId, template.egressHosts());
            proxy = startedProxy;
            spawned = registry.launch(reservation, instanceId, termination, () -> {
                var launched = launcher.launchPiped(new PmExecLauncher.Piped(workingDirectory(owner, project),
                        template.argv(),
                        environment.forUpstreamServer(project, template.env(), startedProxy.proxyUrl()),
                        confinement.forUpstreamServer(project, scope, withheld)));
                return launched.process();
            });
            var idleTimeout = template.state() == ServerTemplate.State.SHARED ? UpstreamIdleTimer.IDLE_TIMEOUT : null;
            var instance = new UpstreamServerInstance(instanceId, reference, owner,
                    new UpstreamServerInstance.ProcessBinding(spawned, termination, proxy),
                    new UpstreamServerInstance.IdleSettings(clock, idleTimeout, timers),
                    () -> registry.activeEnded(instanceId), () -> registry.processExited(instanceId));
            registry.register(instance, reservation);
            registered = true;
            LOGGER.info(INFO.UPSTREAM_SERVER_STARTED, reference.text(), instanceId, spawned.pid());
            return instance;
        } catch (UpstreamRefusal refusal) {
            failure = refusal;
            throw refusal;
        } catch (IOException e) {
            failure = e;
            throw e;
        } finally {
            if (!registered) {
                if (spawned != null) {
                    // before the reservation goes, so that a drain never finds the process untracked
                    registry.endSpawned(new UpstreamServerRegistry.Spawned(instanceId, spawned, termination));
                }
                registry.cancel(reservation, failure);
                if (proxy != null) {
                    proxy.close();
                }
            }
        }
    }

    /** Verifies the program against the template's pin and tells the refusal port. */
    private void verifyProgram(ServerTemplate template, TemplateRef reference, String recordedPin,
            ProjectEnrolment project, UpstreamServerOwner owner) {
        try {
            requireVerifiedProgram(template, reference, project, owner);
        } catch (UpstreamRefusal refusal) {
            try {
                programRefusal.programUnverified(reference, recordedPin);
            }
            // The refusal port is a store owner's adapter whose registry read may fail any runtime way.
            // cui-rewrite:disable InvalidExceptionUsageRecipe
            catch (RuntimeException failure) {
                refusal.addSuppressed(failure);
            }
            throw refusal;
        }
    }

    private static final String PROGRAM_QUOTED = "the program '";
    private static final String PREFIX_QUOTED = "the installation prefix '";

    private static void requireVerifiedProgram(ServerTemplate template, TemplateRef reference,
            ProjectEnrolment project, UpstreamServerOwner owner) {
        var program = programPath(template, reference);
        var workingDirectory = workingDirectory(owner, project).toAbsolutePath().normalize();
        var covered = coveredProgram(program, template.packagePin(), reference);
        requireNoScriptOutsidePin(template, reference, workingDirectory, covered);
    }

    private record Program(Path argv0, Path real) {
    }

    private static Program programPath(ServerTemplate template, TemplateRef reference) {
        if (template.argv().isEmpty()) {
            throw unverified(reference, "the record names no program");
        }
        Path first;
        try {
            first = Path.of(template.argv().getFirst());
        } catch (InvalidPathException _) {
            throw unverified(reference, "the first argv element is no path");
        }
        if (!first.isAbsolute()) {
            throw unverified(reference, "argv[0] '" + first + "' is no absolute path");
        }
        Path program;
        try {
            program = first.toRealPath();
        } catch (IOException _) {
            throw unverified(reference, PROGRAM_QUOTED + first + "' cannot be read");
        }
        if (!Files.isRegularFile(program)) {
            throw unverified(reference, PROGRAM_QUOTED + first + "' is no regular file");
        }
        return new Program(first, program);
    }

    private static Predicate<Path> coveredProgram(Program program, ServerTemplate.PackagePin pin,
            TemplateRef reference) {
        if ("executable".equals(pin.kind())) {
            requireDigest(reference, pin.sha256(), InstallationDigest.executable(program.real()),
                    "the executable '" + program.argv0() + "'");
            return program.real()::equals;
        }
        if (!"package".equals(pin.kind())) {
            throw unverified(reference, "the pin kind '" + pin.kind() + "' is unknown");
        }
        var parent = program.real().getParent();
        var prefix = parent == null ? null : parent.getParent();
        if (prefix == null) {
            throw unverified(reference, PROGRAM_QUOTED + program.argv0() + "' names no installation prefix");
        }
        requireNotSharedPrefix(reference, prefix);
        var result = InstallationDigest.packageInstallation(prefix);
        if (result instanceof InstallationDigest.Result.Refused(var reason)
                && InstallationDigest.SHARED_PREFIX.equals(reason)) {
            throw sharedPrefix(reference, prefix);
        }
        requireDigest(reference, pin.sha256(), result, "the package '" + program.argv0() + "'");
        Path resolved;
        try {
            resolved = prefix.toRealPath();
        } catch (IOException _) {
            throw unverified(reference, PREFIX_QUOTED + prefix + "' cannot be read");
        }
        return candidate -> candidate.startsWith(resolved);
    }

    private static void requireNotSharedPrefix(TemplateRef reference, Path prefix) {
        if (InstallationDigest.isSharedPrefix(prefix)) {
            throw sharedPrefix(reference, prefix);
        }
    }

    private static UpstreamRefusal sharedPrefix(TemplateRef reference, Path prefix) {
        return unverified(reference, PREFIX_QUOTED + prefix
                + "' is a shared directory; install the server in a directory of its own or pin the single"
                + " executable");
    }

    private static void requireDigest(TemplateRef reference, String expected, InstallationDigest.Result result,
            String what) {
        if (result instanceof InstallationDigest.Result.Refused(var reason)) {
            if (InstallationDigest.SHARED_PREFIX.equals(reason)) {
                throw unverified(reference, what + " lies in a shared directory; install the server in a directory of"
                        + " its own or pin the single executable");
            }
            throw unverified(reference, what + " cannot be verified: " + reason);
        }
        var digest = ((InstallationDigest.Result.Digest) result).sha256();
        if (!expected.equals(digest)) {
            throw unverified(reference, what + " is not what the template's pin names");
        }
    }

    private static void requireNoScriptOutsidePin(ServerTemplate template, TemplateRef reference, Path workingDirectory,
            Predicate<Path> covered) {
        for (var index = 1; index < template.argv().size(); index++) {
            var named = pathOf(template.argv().get(index));
            if (named != null) {
                var absolute = named.isAbsolute() ? named : workingDirectory.resolve(named);
                if (Files.isRegularFile(absolute)) {
                    requireInsidePin(reference, absolute, covered);
                }
            }
        }
    }

    private static @Nullable Path pathOf(String element) {
        try {
            return Path.of(element);
        } catch (InvalidPathException _) {
            return null;
        }
    }

    private static void requireInsidePin(TemplateRef reference, Path named, Predicate<Path> covered) {
        Path real;
        try {
            real = named.toRealPath();
        } catch (IOException _) {
            throw unverified(reference, "the file '" + named + "' named by argv cannot be read");
        }
        if (!covered.test(real)) {
            throw unverified(reference, "the file '" + named + "' named by argv lies outside the template's pin;"
                    + " start the server by the start script of its installation");
        }
    }

    private static UpstreamRefusal unverified(TemplateRef reference, String detail) {
        return UpstreamRefusal.programUnverified(reference, detail);
    }

    /**
     * Refuses a template that names {@code egress_hosts} and not {@code HTTPS_PROXY}: the allowlist is the only route
     * by which the server learns of its egress proxy, so without that variable it would start with hosts nothing
     * applies to it. {@code HTTP_PROXY} beside {@code HTTPS_PROXY} is allowed; alone it is refused.
     */
    private static void requireProxyAllowlisted(ServerTemplate template, TemplateRef reference) {
        if (!template.egressHosts().isEmpty() && !namesProxy(template.env())) {
            throw UpstreamRefusal.proxyNotAllowlisted(reference);
        }
    }

    /** @return what the confinement of the instance is composed for: its program and the worktree it serves */
    private static UpstreamServerScope scope(String instanceId, ServerTemplate template, UpstreamServerOwner owner) {
        var program = template.argv().isEmpty() ? null : template.argv().getFirst();
        var worktree = owner.type() == UpstreamServerOwner.Type.WORKTREE ? Path.of(owner.id()) : null;
        return new UpstreamServerScope(instanceId, program, worktree);
    }

    /**
     * @return whether an {@code env} allowlist names {@code HTTPS_PROXY}, the variable that carries the egress proxy.
     *         {@code HTTP_PROXY} alone is no route: the proxy serves {@code CONNECT} alone, and a client reads
     *         {@code HTTP_PROXY} for plain HTTP only (ADR runtime-upstream/007)
     */
    private static boolean namesProxy(List<String> allowlist) {
        return allowlist.contains(JobEnvironmentComposer.HTTPS_PROXY);
    }

    /**
     * Lists the ignored secret files of the server's project and of a worktree it serves outside the project root, also
     * one a link below the project root leads to. The
     * listing is read at each start and kept nowhere, because a file written since the last start is as secret as an
     * older one.
     *
     * @throws IOException if they cannot be listed; the server is then not started, because it would read files nobody
     *                     named
     */
    private List<Path> withheldFiles(ProjectEnrolment project, UpstreamServerScope scope) throws IOException {
        if (withheldFiles == null) {
            LOGGER.warn(WARN.UPSTREAM_WITHHELD_FILES_NOT_LISTED, scope.instanceId());
            return List.of();
        }
        var root = Path.of(project.projectRoot()).toAbsolutePath().normalize();
        var roots = new ArrayList<Path>();
        roots.add(root);
        var worktree = scope.worktree();
        if (worktree != null && !resolved(worktree).startsWith(resolved(root))) {
            roots.add(worktree.toAbsolutePath().normalize());
        }
        return withheldFiles.withheldFiles(roots);
    }

    /**
     * @return the path with its links followed, so a worktree reached through a link below the project root counts as
     *         the checkout it is; the normalized path when it does not exist
     */
    private static Path resolved(Path path) {
        var normalized = path.toAbsolutePath().normalize();
        try {
            return normalized.toRealPath();
        } catch (IOException _) {
            return normalized;
        }
    }

    private static UpstreamServerInstance await(CompletableFuture<UpstreamServerInstance> started) throws IOException {
        try {
            return started.get();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while joining an upstream server start");
        } catch (ExecutionException e) {
            var cause = e.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("The upstream server start failed", cause);
        }
    }

    private WorkerEgressProxy startEgress(String instanceId, List<String> egressHosts) throws IOException {
        if (resolver != null && connector != null) {
            return WorkerEgressProxy.startForBuild(instanceId, egressHosts, _ -> {
            }, audit, false, _ -> {
            }, new WorkerEgressProxy.Connections(resolver, connector));
        }
        return WorkerEgressProxy.startForBuild(instanceId, egressHosts, _ -> {
        }, audit, false, _ -> {
        });
    }

    private static Path workingDirectory(UpstreamServerOwner owner, ProjectEnrolment project) {
        if (owner.type() == UpstreamServerOwner.Type.WORKTREE) {
            return Path.of(owner.id());
        }
        return Path.of(project.projectRoot()).toAbsolutePath().normalize();
    }
}
