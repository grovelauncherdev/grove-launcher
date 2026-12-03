package gg.grove.launcher.game.launch;

import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.Platform;
import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.crash.CrashAnalysis;
import gg.grove.launcher.crash.CrashAnalyzer;
import gg.grove.launcher.game.instance.Instance;
import gg.grove.launcher.game.instance.InstanceStore;
import gg.grove.launcher.game.java.JavaManager;
import gg.grove.launcher.game.java.JavaRuntime;
import gg.grove.launcher.game.settings.GpuPreferences;
import gg.grove.launcher.game.version.MinecraftRepository;
import gg.grove.launcher.game.version.PreparedVersion;
import gg.grove.launcher.game.version.VersionMeta;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * One running game per instance. Output is mirrored to a launcher log and to
 * the UI, and a non-zero exit triggers the crash analyzer.
 */
public final class GameManager implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(GameManager.class);
    private static final int TAIL_LINES = 400;

    private final AppPaths paths;
    private final InstanceStore instances;
    private final MinecraftRepository repository;
    private final JavaManager javaManager;
    private final GameLauncher launcher;
    private final CrashAnalyzer crashAnalyzer;
    private final ExecutorService io;
    private final Map<String, RunningGame> running = new ConcurrentHashMap<>();
    private final Map<String, Deque<String>> tails = new ConcurrentHashMap<>();
    private final Set<String> stopping = ConcurrentHashMap.newKeySet();

    public GameManager(
            AppPaths paths,
            InstanceStore instances,
            MinecraftRepository repository,
            JavaManager javaManager,
            GameLauncher launcher,
            CrashAnalyzer crashAnalyzer,
            ExecutorService io
    ) {
        this.paths = paths;
        this.instances = instances;
        this.repository = repository;
        this.javaManager = javaManager;
        this.launcher = launcher;
        this.crashAnalyzer = crashAnalyzer;
        this.io = io;
    }

    public GameStart launch(
            Instance instance,
            MinecraftSession session,
            String defaultJavaPath,
            String gpuMode,
            GameEventSink sink,
            ProgressListener progress
    ) {
        if (running.containsKey(instance.id())) {
            throw new LauncherException(
                    LauncherException.ALREADY_RUNNING,
                    "Эта сборка уже запущена.",
                    "Закройте игру или нажмите «Остановить»."
            );
        }

        VersionMeta meta = repository.resolve(instance.versionId()).join();
        Path gameDir = instance.gameDir(paths.instances());
        Path nativesDir = instance.nativesDir(paths.instances());
        try {
            Files.createDirectories(gameDir);
            Files.createDirectories(instance.modsDir(paths.instances()));
            Files.createDirectories(instance.logsDir(paths.instances()));
            Files.createDirectories(instance.crashReportsDir(paths.instances()));
            Files.createDirectories(nativesDir);
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.LAUNCH,
                    "Не получилось подготовить папку игры.",
                    "Проверьте свободное место и права на папку лаунчера.",
                    e
            );
        }

        PreparedVersion prepared = repository.prepare(meta, gameDir, progress).join();
        JavaRuntime java = chooseJava(instance, defaultJavaPath, meta, progress);
        GpuPreferences.apply(java.executable(), gpuMode);
        launcher.extractNatives(prepared, nativesDir);
        Path authlib = session.authServer() == null || session.authServer().isBlank()
                ? null
                : launcher.ensureAuthlibInjector(progress);

        List<String> command = launcher.command(
                instance, session, prepared, java, gameDir, nativesDir, authlib
        );

        String stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now());
        Path logFile = instance.logsDir(paths.instances()).resolve("launcher-" + stamp + ".log");
        Process process;
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.directory(gameDir.toFile());
            builder.redirectErrorStream(true);
            process = builder.start();
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.LAUNCH,
                    "Игра не запустилась.",
                    "Проверьте, что Java на месте и папка игры доступна для записи.",
                    e
            );
        }

        RunningGame game = new RunningGame(instance.id(), process, logFile, Instant.now());
        running.put(instance.id(), game);
        instances.markPlayed(instance.id());
        sink.gameStarted(instance.id(), process.pid());
        Thread.ofVirtual().name("grove-game-" + instance.id()).start(() -> pump(game, instance, sink));
        log.info("Launched {} with {} (pid {})", instance.name(), java.label(), process.pid());
        return new GameStart(instance.id(), process.pid(), logFile.toString());
    }

    public boolean stop(String instanceId) {
        RunningGame game = running.get(instanceId);
        if (game == null) {
            return false;
        }
        Process process = game.process();
        stopping.add(instanceId);
        if (Platform.current() == Platform.WINDOWS) {
            try {
                new ProcessBuilder("taskkill", "/PID", Long.toString(process.pid()), "/T", "/F")
                        .redirectErrorStream(true)
                        .start()
                        .waitFor(4, TimeUnit.SECONDS);
            } catch (Exception e) {
                log.debug("taskkill failed for {}", process.pid(), e);
            }
        }
        process.descendants().forEach(ProcessHandle::destroy);
        process.destroy();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
        return true;
    }

    public boolean isRunning(String instanceId) {
        return running.containsKey(instanceId);
    }

    public List<String> runningIds() {
        return List.copyOf(running.keySet());
    }

    public List<String> latestLog(Instance instance, int lines) {
        Path gameLog = instance.logsDir(paths.instances()).resolve("latest.log");
        Path source = Files.isRegularFile(gameLog) ? gameLog : latestLauncherLog(instance);
        if (source == null) {
            Deque<String> tail = tails.get(instance.id());
            if (tail != null) {
                return tail.stream().skip(Math.max(0, tail.size() - lines)).toList();
            }
            return List.of();
        }
        try {
            List<String> all = Files.readAllLines(source, StandardCharsets.UTF_8);
            int from = Math.max(0, all.size() - lines);
            return all.subList(from, all.size());
        } catch (IOException e) {
            return List.of();
        }
    }

    public CrashAnalysis analyze(Instance instance) {
        return crashAnalyzer.analyze(instance);
    }

    public Optional<RunningGame> runningGame(String instanceId) {
        return Optional.ofNullable(running.get(instanceId));
    }

    private Path latestLauncherLog(Instance instance) {
        Path directory = instance.logsDir(paths.instances());
        if (!Files.isDirectory(directory)) {
            return null;
        }
        try (var stream = Files.list(directory)) {
            return stream.filter(path -> path.getFileName().toString().startsWith("launcher-"))
                    .max(java.util.Comparator.comparingLong(path -> path.toFile().lastModified()))
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private JavaRuntime chooseJava(
            Instance instance,
            String defaultJavaPath,
            VersionMeta meta,
            ProgressListener progress
    ) {
        String custom = instance.javaPathOrNull() != null ? instance.javaPathOrNull() : defaultJavaPath;
        if (custom != null && !custom.isBlank()) {
            JavaRuntime runtime = javaManager.runtimeAt(Path.of(custom)).orElseThrow(() ->
                    new LauncherException(
                            LauncherException.JAVA,
                            "Указанная Java не найдена.",
                            "Выберите другой файл java.exe в настройках или оставьте поле пустым."
                    ));
            if (runtime.major() < JavaManager.normalizeMajor(meta.requiredJavaMajor())) {
                throw LauncherException.javaMissing(meta.requiredJavaMajor());
            }
            return runtime;
        }
        return javaManager.require(meta.requiredJavaMajor(), progress);
    }

    private void pump(RunningGame game, Instance instance, GameEventSink sink) {
        int exitCode = -1;
        Deque<String> tail = tails.computeIfAbsent(instance.id(), ignored -> new ArrayDeque<>());
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(game.process().getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter writer = Files.newBufferedWriter(
                     game.logFile(),
                     StandardCharsets.UTF_8,
                     StandardOpenOption.CREATE,
                     StandardOpenOption.APPEND)) {
            String line;
            while ((line = reader.readLine()) != null) {
                writer.write(line);
                writer.newLine();
                if (tail.size() >= TAIL_LINES) {
                    tail.removeFirst();
                }
                tail.addLast(line);
                sink.gameLog(instance.id(), line);
            }
            writer.flush();
            exitCode = game.process().waitFor();
        } catch (Exception e) {
            log.warn("Could not stream the game log for {}", instance.id(), e);
            try {
                exitCode = game.process().waitFor();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        } finally {
            running.remove(instance.id());
            boolean userStop = stopping.remove(instance.id());
            CrashAnalysis crash = exitCode == 0 || userStop
                    ? CrashAnalysis.none()
                    : crashAnalyzer.analyze(instance);
            if (exitCode != 0) {
                log.warn("Game {} exited with code {}", instance.id(), exitCode);
            }
            sink.gameExited(instance.id(), exitCode, crash);
        }
    }

    @Override
    public void close() {
        for (String id : List.copyOf(running.keySet())) {
            stop(id);
        }
    }

    public record RunningGame(String instanceId, Process process, Path logFile, Instant startedAt) {
    }
}
