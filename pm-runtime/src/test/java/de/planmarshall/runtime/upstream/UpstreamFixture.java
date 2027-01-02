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

import static org.easymock.EasyMock.anyLong;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;

import de.cuioss.test.generator.Generators;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.Catalogue;
import de.planmarshall.core.catalogue.CatalogueAudit;
import de.planmarshall.core.catalogue.EffectiveRecord;
import de.planmarshall.core.catalogue.ServerTemplate;
import de.planmarshall.core.catalogue.ServerTemplateCatalogue;
import de.planmarshall.core.catalogue.TemplateRef;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.WithheldFilesPort;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.job.FakePmExec;
import de.planmarshall.runtime.job.InstallationDigest;
import de.planmarshall.runtime.job.JobConfinementComposer;
import de.planmarshall.runtime.job.JobEnvironmentComposer;
import de.planmarshall.runtime.job.PmExecLauncher;
import de.planmarshall.runtime.job.ProcessGroupSignals;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.job.WorkerEgressProxy;
import de.planmarshall.runtime.start.IncompleteTerminationException;
import de.planmarshall.runtime.test.AuditSinkDoubles;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.worker.VirtualClock;

/**
 * The fixture of the upstream-pool tests: the fixture MCP server and the fixture launcher {@code pm-exec}, a generated
 * project enrolment and template record, catalogue composition, the test's JSON-RPC exchange with the fixture server
 * and the launches the fixture launcher recorded.
 * <p>
 * Contract literals of this fixture: the launcher path {@code bin/pm-exec}, the launcher's option names and separator
 * {@code --}, the {@code /bin/sh} target and the fixture paths; all generated data are template ids, versions,
 * digests, project ids, arguments, environment values and hosts.
 */
@UtilityClass
final class UpstreamFixture {

    /** The fixture template id and version used by the tests, generated per call. */
    static String templateId() {
        return RuntimeGenerators.shortWords().next();
    }

    /** @return a generated template version */
    static String version() {
        return RuntimeGenerators.versions().next();
    }

    /** @return a generated SHA-256 digest */
    static String digest() {
        return RuntimeGenerators.sha256Digests().next();
    }

    /** @return a generated worker id, as a worker generation id of the job runtime */
    static String workerId() {
        return RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
    }

    /**
     * @param root the project root
     * @return the enrolment of a project at the root
     */
    static ProjectEnrolment enrolment(Path root) {
        var generated = CoreGenerators.projectEnrolments().next();
        return new ProjectEnrolment(generated.projectId(), root.toAbsolutePath().normalize().toString(),
                generated.enrolledAt(), false, null, null, List.of(), List.of(),
                ProjectEnrolment.Build.defaults(), Map.of(), new TreeMap<>(), new TreeMap<>(), new TreeMap<>(),
                List.of(), List.of(), null, List.of(), new TreeMap<>(), null, null);
    }

    /**
     * One fixture template record.
     *
     * @param id          the template_id
     * @param version     the record version
     * @param argv        the launch arguments
     * @param env         the environment allowlist
     * @param egressHosts the egress hosts
     * @param state       the lifetime state
     * @param packagePin  the package pin, or {@code null} for the digest of the program
     * @param envValues   the fixed environment values
     */
    record TemplateSpec(String id, String version, List<String> argv, List<String> env, List<String> egressHosts,
    ServerTemplate.State state, ServerTemplate.@Nullable PackagePin packagePin,
    List<ServerTemplate.EnvValue> envValues) {

        /** @return the same record with these fixed values */
        TemplateSpec fixing(ServerTemplate.EnvValue... values) {
            return new TemplateSpec(id, version, argv, env, egressHosts, state, packagePin, List.of(values));
        }

        TemplateRef reference() {
            return TemplateRef.parse(id + "@" + version);
        }
    }

    private static final Map<Path, Path> EXECUTABLE_COPIES = new ConcurrentHashMap<>();

    /**
     * @param script the fixture script
     * @return an executable copy of it whose file the template's executable pin can match
     */
    static synchronized Path executableCopy(Path script) {
        return EXECUTABLE_COPIES.computeIfAbsent(script.toAbsolutePath().normalize(), source -> {
            try {
                var target = source.resolveSibling(source.getFileName() + "-executable");
                Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
                Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rwx------"));
                return target;
            } catch (IOException e) {
                throw new UncheckedIOException("The fixture server copy cannot be written", e);
            }
        });
    }

    /** @return the fixture MCP server resource path */
    static Path fixtureServer() {
        var resource = UpstreamFixture.class.getClassLoader().getResource("upstream-fixture/mcp-server.sh");
        try {
            return Path.of(Objects.requireNonNull(resource, "the fixture server resource is absent").toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException("The fixture server path is not a file URL", e);
        }
    }

    /**
     * @param script the fixture server path
     * @param extra  template arguments after the script path
     * @return the template argument vector of the fixture server; the executable copy is the program
     */
    static List<String> fixtureArgv(Path script, String... extra) {
        var argv = new ArrayList<String>();
        argv.add(executableCopy(script).toString());
        argv.addAll(List.of(extra));
        return List.copyOf(argv);
    }

    /**
     * Installs the fixture launcher at {@code <home>/bin/pm-exec}.
     *
     * @param home    the fake PM_MCP_HOME
     * @param argsLog the file every launch's arguments are appended to
     * @return the home
     */
    static Path installLauncher(Path home, Path argsLog) {
        try {
            var resource = UpstreamFixture.class.getClassLoader().getResourceAsStream("upstream-fixture/pm-exec-fixture.py");
            var text = new String(Objects.requireNonNull(resource, "the fixture launcher resource is absent")
                    .readAllBytes(), StandardCharsets.UTF_8)
                    .replace("__PYTHON__", pythonExecutable().toString())
                    .replace("__ARGS_FILE__", pythonString(argsLog.toString()));
            var launcher = home.resolve("bin/pm-exec");
            Files.createDirectories(launcher.getParent());
            Files.writeString(launcher, text, StandardCharsets.UTF_8);
            Files.setPosixFilePermissions(launcher, PosixFilePermissions.fromString("rwx------"));
            return home;
        } catch (IOException e) {
            throw new UncheckedIOException("The fixture launcher cannot be written", e);
        }
    }

    private static String pythonString(String value) {
        return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    /**
     * @param pidFile the file the helper's process id is written to
     * @return a started shell that leads a process group of its own and has a helper process in it
     * @throws IOException if the process cannot start
     */
    static Process groupWithHelper(Path pidFile) throws IOException {
        // setsid(1) is absent on macOS, so the interpreter of the fixture launcher makes the group
        return new ProcessBuilder(pythonExecutable().toString(), "-c",
                "import os, sys; os.setsid(); os.execv(sys.argv[1], sys.argv[1:])", "/bin/sh", "-c",
                FakePmExec.tool("sleep") + " 60 & echo $! > '" + pidFile + "'; wait")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }

    /**
     * @param pidFile the file a helper's process id is written to
     * @return whether the id is written completely
     */
    static boolean helperStarted(Path pidFile) {
        try {
            return Files.isRegularFile(pidFile) && Files.readString(pidFile, StandardCharsets.UTF_8).endsWith("\n");
        } catch (IOException _) {
            return false;
        }
    }

    /**
     * @param pidFile the file the helper's process id was written to
     * @return whether the helper lives
     * @throws IOException if the file cannot be read
     */
    static boolean helperLives(Path pidFile) throws IOException {
        return helper(pidFile).map(ProcessHandle::isAlive).orElse(false);
    }

    /**
     * @param pidFile the file the helper's process id was written to
     * @return the helper, when a process of that id exists
     * @throws IOException if the file cannot be read
     */
    static Optional<ProcessHandle> helper(Path pidFile) throws IOException {
        return ProcessHandle.of(Long.parseLong(Files.readString(pidFile, StandardCharsets.UTF_8).strip()));
    }

    private static Path pythonExecutable() {
        var path = System.getenv().getOrDefault("PATH", "");
        for (var directory : path.split(Pattern.quote(File.pathSeparator))) {
            if (directory.isEmpty()) {
                continue;
            }
            for (var name : List.of("python3", "python")) {
                var candidate = Path.of(directory).resolve(name);
                if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                    return candidate.toAbsolutePath().normalize();
                }
            }
        }
        for (var fallback : List.of(Path.of("/usr/bin/python3"), Path.of("/usr/local/bin/python3"))) {
            if (Files.isRegularFile(fallback) && Files.isExecutable(fallback)) {
                return fallback;
            }
        }
        throw new IllegalStateException("No Python 3 executable is available for the fixture launcher");
    }

    /**
     * @param id          template id
     * @param version     template version
     * @param argv        launch arguments
     * @param env         environment allowlist
     * @param egressHosts egress hosts
     * @param state       lifetime state
     * @return the template spec
     */
    static TemplateSpec template(String id, String version, List<String> argv, List<String> env,
            List<String> egressHosts, ServerTemplate.State state) {
        return new TemplateSpec(id, version, List.copyOf(argv), List.copyOf(env), List.copyOf(egressHosts), state, null,
                List.of());
    }

    /**
     * @param id          the template_id
     * @param version     the record version
     * @param argv        the launch arguments
     * @param env         the environment allowlist
     * @param egressHosts the egress hosts
     * @param state       the lifetime state
     * @param packagePin  the package pin the record carries
     * @return the template spec
     */
    static TemplateSpec templateWithPin(String id, String version, List<String> argv, List<String> env,
            List<String> egressHosts, ServerTemplate.State state, ServerTemplate.PackagePin packagePin) {
        return new TemplateSpec(id, version, List.copyOf(argv), List.copyOf(env), List.copyOf(egressHosts), state,
                packagePin, List.of());
    }

    /**
     * @param base the runtime base the catalogue loads its levels from
     * @param spec the template record
     * @return the effective catalogue holding the record
     */
    static Catalogue catalogue(Path base, TemplateSpec spec) {
        var packageMembers = new LinkedHashMap<String, JsonNode>();
        if (spec.packagePin() != null) {
            var pin = spec.packagePin();
            packageMembers.put("kind", JsonNode.string(pin.kind()));
            packageMembers.put("name", JsonNode.string(pin.name()));
            if (pin.version() != null) {
                packageMembers.put("version", JsonNode.string(pin.version()));
            }
            packageMembers.put("sha256", JsonNode.string(pin.sha256()));
        } else {
            var program = Path.of(spec.argv().getFirst());
            var computed = InstallationDigest.executable(program);
            if (!(computed instanceof InstallationDigest.Result.Digest result)) {
                throw new IllegalStateException("The fixture executable cannot be digested: " + program);
            }
            packageMembers.put("kind", JsonNode.string("executable"));
            packageMembers.put("name", JsonNode.string(RuntimeGenerators.shortWords().next()));
            packageMembers.put("sha256", JsonNode.string(result.sha256()));
        }
        var recordMembers = new LinkedHashMap<String, JsonNode>();
        recordMembers.put("template_id", JsonNode.string(spec.id()));
        recordMembers.put("version", JsonNode.string(spec.version()));
        recordMembers.put("package", JsonNode.object(packageMembers));
        recordMembers.put("argv", array(spec.argv()));
        recordMembers.put("env", array(spec.env()));
        recordMembers.put("env_values", JsonNode.array(spec.envValues().stream().map(fixed -> JsonNode.object(Map.of(
                "name", JsonNode.string(fixed.name()), "value", JsonNode.string(fixed.value())))).toList()));
        recordMembers.put("egress_hosts", array(spec.egressHosts()));
        recordMembers.put("state", JsonNode.string(spec.state().wireName()));
        recordMembers.put("tools_by_role_class", JsonNode.object(new LinkedHashMap<>()));
        recordMembers.put("licence", JsonNode.nullValue());
        var release = new ServerTemplateCatalogue.Release(List.of(JsonNode.object(recordMembers)), Set.of());
        return ServerTemplateCatalogue.loadFrom(base, null, release, null, null, CatalogueAudit.NONE, Set.of());
    }

    /**
     * @param valid a catalogue holding one valid record
     * @param fixed a fixed value the validator of the catalogue refuses
     * @return the catalogue as it reads when its record had passed unchecked with that value
     */
    static Catalogue unchecked(Catalogue valid, ServerTemplate.EnvValue fixed) {
        var checked = valid.records().getFirst();
        var members = new LinkedHashMap<>(checked.members());
        members.put("env_values", JsonNode.array(List.of(JsonNode.object(Map.of("name", JsonNode.string(fixed.name()),
                "value", JsonNode.string(fixed.value()))))));
        return new Catalogue(valid.name(), valid.digest(), List.of(new EffectiveRecord(checked.key(), true, members,
                        checked.memberLevels(), checked.changedLevels(), checked.overridden())), valid.switchedOff(),
                valid.levelFiles(), valid.refused());
    }

    /**
     * @param catalogue the effective catalogue holding one record
     * @return the effective record's pin, what a kit item records at its intake
     */
    static String pin(Catalogue catalogue) {
        return ServerTemplateCatalogue.pin(catalogue.records().getFirst());
    }

    private static JsonNode array(List<String> values) {
        return JsonNode.array(values.stream().map(JsonNode::string).toList());
    }

    /**
     * @param argsLog the launcher's record file
     * @return every launch's argument vector, in launch order
     */
    static List<List<String>> launches(Path argsLog) {
        if (!Files.isRegularFile(argsLog)) {
            return List.of();
        }
        try {
            var launches = new ArrayList<List<String>>();
            List<String> current = null;
            for (var line : Files.readAllLines(argsLog, StandardCharsets.UTF_8)) {
                if ("LAUNCH".equals(line)) {
                    current = new ArrayList<>();
                    launches.add(current);
                } else if (current != null) {
                    current.add(line);
                }
            }
            return launches.stream().map(List::copyOf).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("The launch record cannot be read", e);
        }
    }

    /**
     * Sends one JSON-RPC request over the instance's stdin and reads its response line from stdout.
     *
     * @param instance the instance
     * @param method   the request method
     * @return the parsed JSON-RPC response
     * @throws IOException if the exchange fails
     */
    static JsonNode request(UpstreamServerInstance instance, String method) throws IOException {
        var line = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"" + method + "\"}\n";
        instance.stdin().write(line.getBytes(StandardCharsets.UTF_8));
        instance.stdin().flush();
        return JsonDocument.parse(readLine(instance.stdout()).getBytes(StandardCharsets.UTF_8), "upstream-fixture");
    }

    /**
     * @param input an input stream
     * @return the next line without its line end
     * @throws IOException if the stream cannot be read
     */
    static String readLine(InputStream input) throws IOException {
        var bytes = new ByteArrayOutputStream();
        int read;
        while ((read = input.read()) != -1) {
            if (read == '\n') {
                break;
            }
            if (read != '\r') {
                bytes.write(read);
            }
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    /**
     * @param response a fixture response
     * @param member   a string member of the result
     * @return the member's text
     */
    static String resultText(JsonNode response, String member) {
        return response.member("result").flatMap(result -> result.member(member)).flatMap(JsonNode::text)
                .orElseThrow(() -> new AssertionError("The response carries no result member " + member + ": "
                        + response));
    }

    /**
     * @param response a response of {@code fixture/env}
     * @return the child's environment, split at its first equals sign per entry
     */
    static Map<String, String> environment(JsonNode response) {
        var environment = new TreeMap<String, String>();
        for (var entry : resultText(response, "env").split(";")) {
            var separator = entry.indexOf('=');
            if (separator > 0) {
                environment.put(entry.substring(0, separator), entry.substring(separator + 1));
            }
        }
        return environment;
    }

    /**
     * @param instance an instance
     * @throws Exception if the process does not end in time
     */
    static void awaitProcessExit(UpstreamServerInstance instance) throws Exception {
        instance.exited().get(15, TimeUnit.SECONDS);
    }

    /**
     * @param script what the signalling primitive answers for a process-group id and a signal; a signal to a bare
     *               process id is answered as no such process
     * @return the scripted signalling primitive
     */
    static ProcessGroupSignals signals(BiFunction<Long, ProcessGroupSignals.Signal, ProcessGroupSignals.Answer> script) {
        ProcessGroupSignals signals = createMock(ProcessGroupSignals.class);
        expect(signals.signalGroup(anyLong(), anyObject(ProcessGroupSignals.Signal.class))).andAnswer(() -> {
            var arguments = getCurrentArguments();
            return script.apply((Long) arguments[0], (ProcessGroupSignals.Signal) arguments[1]);
        }).anyTimes();
        expect(signals.signalProcess(anyLong(), anyObject(ProcessGroupSignals.Signal.class)))
                .andReturn(new ProcessGroupSignals.NoSuchProcess()).anyTimes();
        replay(signals);
        return signals;
    }

    /**
     * Waits until a condition holds, for at most 15 seconds.
     *
     * @param what      what is waited for, named in the failure
     * @param condition the condition
     * @throws AssertionError if the condition does not hold in time
     */
    static void await(String what, BooleanSupplier condition) {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Not reached within 15 seconds: " + what);
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(5));
        }
    }

    /**
     * @param port a TCP port of the loopback address
     * @return whether a listener accepts a connection on it
     */
    static boolean accepts(int port) {
        try (var _ = new Socket(InetAddress.getLoopbackAddress(), port)) {
            return true;
        } catch (IOException _) {
            return false;
        }
    }

    /**
     * @param pid a process id
     * @return the process-group id of the process
     * @throws IOException if the process table cannot be read
     */
    static long processGroup(long pid) throws IOException {
        var procStat = Path.of("/proc", Long.toString(pid), "stat");
        if (Files.isRegularFile(procStat)) {
            var stat = Files.readString(procStat, StandardCharsets.UTF_8);
            var fields = stat.substring(stat.lastIndexOf(')') + 2).split(" ");
            return Long.parseLong(fields[2]);
        }
        try {
            var process = new ProcessBuilder("/bin/ps", "-o", "pgid=", "-p", Long.toString(pid))
                    .redirectErrorStream(true).start();
            var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            if (!process.waitFor(Duration.ofSeconds(5))) {
                process.destroyForcibly();
                throw new IOException("ps did not answer in time");
            }
            return Long.parseLong(output);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while reading the process group", e);
        }
    }

    /**
     * @param pid a process id
     * @return every descriptor of the process by its fd number and link target
     * @throws IOException if the descriptor table cannot be read
     */
    static Map<String, String> descriptors(long pid) throws IOException {
        var directory = Path.of("/proc", Long.toString(pid), "fd");
        if (!Files.isDirectory(directory)) {
            throw new IOException("The descriptor table of the process is not readable on this platform");
        }
        var descriptors = new TreeMap<String, String>();
        try (var entries = Files.list(directory)) {
            for (var entry : entries.toList()) {
                try {
                    descriptors.put(entry.getFileName().toString(), Files.readSymbolicLink(entry).toString());
                } catch (IOException _) {
                    // the descriptor closed during the listing
                }
            }
        }
        return descriptors;
    }

    /**
     * @param pid a process id
     * @return whether the process listens on any TCP socket
     * @throws IOException if the socket table cannot be read
     */
    static boolean listensOnTcp(long pid) throws IOException {
        var procFd = Path.of("/proc", Long.toString(pid), "fd");
        if (Files.isDirectory(procFd)) {
            var inodes = new HashSet<String>();
            for (var target : descriptors(pid).values()) {
                if (target.startsWith("socket:[") && target.endsWith("]")) {
                    inodes.add(target.substring("socket:[".length(), target.length() - 1));
                }
            }
            for (var table : List.of("/proc/net/tcp", "/proc/net/tcp6")) {
                var file = Path.of(table);
                if (!Files.isRegularFile(file)) {
                    continue;
                }
                for (var line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    var columns = line.strip().split("\\s+");
                    if (columns.length > 9 && "0A".equals(columns[3]) && inodes.contains(columns[9])) {
                        return true;
                    }
                }
            }
            return false;
        }
        var lsof = Path.of("/usr/sbin/lsof");
        if (!Files.isExecutable(lsof)) {
            throw new IOException("No socket table is readable on this platform");
        }
        try {
            var process = new ProcessBuilder(lsof.toString(), "-nP", "-a", "-p", Long.toString(pid), "-iTCP",
                    "-sTCP:LISTEN", "-Fn").redirectErrorStream(true).start();
            var lines = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            if (!process.waitFor(Duration.ofSeconds(5))) {
                process.destroyForcibly();
                throw new IOException("lsof did not answer in time");
            }
            return lines.stream().anyMatch(line -> line.startsWith("n"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while reading the socket table", e);
        }
    }

    /**
     * One test's runtime base, project, fixture launcher, registry and clock.
     */
    static final class Pool {

        final Path base;
        final Path projectRoot;
        final Path systemTemp;
        final Path argsLog;
        final ProjectEnrolment enrolment;
        final JobConfinementComposer confinement;
        final JobEnvironmentComposer environment;
        final VirtualClock clock;
        final List<AuditEvent> auditEvents = new CopyOnWriteArrayList<>();
        final AuditSink audit;
        final UpstreamServerRegistry registry;
        final PmExecLauncher launcher;
        final List<UpstreamServerInstance> started = new ArrayList<>();
        TerminationProtocol termination = new TerminationProtocol(ProcessGroupSignals.system());

        Pool(Path temp) throws IOException {
            base = Files.createDirectories(temp.resolve("base"));
            projectRoot = Files.createDirectories(temp.resolve("project"));
            systemTemp = Files.createDirectories(temp.resolve("system-temp"));
            argsLog = temp.resolve("launches.log");
            var home = installLauncher(temp.resolve("home"), argsLog);
            enrolment = enrolment(projectRoot);
            // the pool's own temporary directory: /tmp holds the base of a test and would be left out of the write set
            confinement = new JobConfinementComposer(base, systemTemp, Path.of("/dev"), null);
            environment = new JobEnvironmentComposer(base, systemTemp, Path.of("/dev"));
            clock = new VirtualClock(Instant.ofEpochSecond(
                    Generators.longs(0, 4_000_000_000L).next()));
            audit = AuditSinkDoubles.recording(auditEvents);
            registry = new UpstreamServerRegistry(clock);
            launcher = new PmExecLauncher(home);
        }

        /** @return a refusal port that fails the test when it is told of a program */
        static UpstreamProgramRefusal untold() {
            UpstreamProgramRefusal port = createMock(UpstreamProgramRefusal.class);
            replay(port);
            return port;
        }

        /**
         * @param catalogue the effective catalogue to answer
         * @return a launcher over this pool's collaborators
         */
        UpstreamServerLauncher launcher(Catalogue catalogue) {
            return launcher(catalogue, untold());
        }

        /**
         * @param catalogue the effective catalogue to answer
         * @param resolver  the proxy's resolver seam
         * @param connector the proxy's connector seam
         * @return a launcher over this pool's collaborators with explicit proxy seams
         */
        UpstreamServerLauncher launcher(Catalogue catalogue, WorkerEgressProxy.Resolver resolver,
                WorkerEgressProxy.TunnelConnector connector) {
            return new UpstreamServerLauncher(launcher, confinement, environment, registry, termination, clock, clock,
                    audit, project -> catalogue, new UpstreamServerLauncher.Seams(resolver, connector, null), untold());
        }

        /**
         * @param catalogue     the effective catalogue to answer
         * @param programRefusal the port told about an unverified program
         * @return a launcher over this pool's collaborators with that port
         */
        UpstreamServerLauncher launcher(Catalogue catalogue, UpstreamProgramRefusal programRefusal) {
            return new UpstreamServerLauncher(launcher, confinement, environment, registry, termination, clock, clock,
                    audit, project -> catalogue, programRefusal);
        }

        /**
         * @param catalogue     the effective catalogue to answer
         * @param withheldFiles the listing of the ignored secret files
         * @return a launcher over this pool's collaborators with that listing
         */
        UpstreamServerLauncher launcher(Catalogue catalogue, WithheldFilesPort withheldFiles) {
            return new UpstreamServerLauncher(launcher, confinement, environment, registry, termination, clock, clock,
                    audit, project -> catalogue, new UpstreamServerLauncher.Seams(null, null, withheldFiles), untold());
        }

        /**
         * @param catalogue the effective catalogue
         * @param spec      the template record
         * @param owner     the instance's owner
         * @return the started instance
         * @throws IOException if the process cannot start
         */
        UpstreamServerInstance start(Catalogue catalogue, TemplateSpec spec, UpstreamServerOwner owner)
                throws IOException {
            var instance = launcher(catalogue).start(spec.reference(), pin(catalogue), enrolment, owner);
            started.add(instance);
            return instance;
        }

        /**
         * @param catalogue the effective catalogue
         * @param spec      the template record
         * @param owner     the instance's owner
         * @param resolver  the proxy's resolver seam
         * @param connector the proxy's connector seam
         * @return the started instance
         * @throws IOException if the process cannot start
         */
        UpstreamServerInstance start(Catalogue catalogue, TemplateSpec spec, UpstreamServerOwner owner,
                WorkerEgressProxy.Resolver resolver, WorkerEgressProxy.TunnelConnector connector) throws IOException {
            var instance = launcher(catalogue, resolver, connector).start(spec.reference(), pin(catalogue), enrolment,
                    owner);
            started.add(instance);
            return instance;
        }

        /** Ends every instance and waits for the fixture processes to exit. */
        void close() {
            try {
                registry.close();
            } catch (IOException _) {
                // the drain only records that starts are no longer admitted
            }
            try {
                registry.terminateRemaining();
            } catch (IncompleteTerminationException _) {
                // a test whose signals fail or are refused asserts that itself; the leaders are ended by their handles
            }
            for (var instance : started) {
                try {
                    instance.exited().get(5, TimeUnit.SECONDS);
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException | TimeoutException _) {
                    // the fixture process did not exit; the next test has its own base
                }
            }
        }
    }
}
