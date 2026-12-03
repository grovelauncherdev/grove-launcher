package gg.grove.launcher.game.loader;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.DownloadTask;
import gg.grove.launcher.core.Downloader;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.game.java.JavaManager;
import gg.grove.launcher.game.java.JavaRuntime;
import gg.grove.launcher.game.version.Artifact;
import gg.grove.launcher.game.version.Library;
import gg.grove.launcher.game.version.MavenPath;
import gg.grove.launcher.game.version.MinecraftRepository;
import gg.grove.launcher.game.version.VersionMeta;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Runs the official Forge and NeoForge install profiles in a private cache.
 * The installer never touches the player's .minecraft and never opens a window:
 * its processors are executed with the Java runtime that the game needs.
 */
public final class ForgeInstaller {

    private static final Logger log = LoggerFactory.getLogger(ForgeInstaller.class);
    private static final Pattern COORD = Pattern.compile("\\[([^\\]]+)]");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Z0-9_]+)}");
    private static final Set<String> REQUIRED_OUTPUTS = Set.of(
            "MC_SLIM", "MC_EXTRA", "MC_SRG", "PATCHED", "MERGED_MAPPINGS", "MOJMAPS", "MAPPINGS"
    );

    private final Path installerCache;
    private final Path dataCache;
    private final Downloader downloader;
    private final MinecraftRepository repository;
    private final JavaManager javaManager;
    private final ObjectMapper mapper;
    private final ExecutorService io;

    public ForgeInstaller(
            AppPaths paths,
            Downloader downloader,
            MinecraftRepository repository,
            JavaManager javaManager,
            ObjectMapper mapper,
            ExecutorService io
    ) {
        this.installerCache = paths.cache().resolve("installers");
        this.dataCache = paths.cache().resolve("installer-data");
        this.downloader = downloader;
        this.repository = repository;
        this.javaManager = javaManager;
        this.mapper = mapper;
        this.io = io;
    }

    public CompletableFuture<String> install(
            String gameVersion,
            String loaderVersion,
            URI installerUri,
            String hint,
            ProgressListener progress
    ) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return installBlocking(gameVersion, loaderVersion, installerUri, hint, progress);
            } catch (LauncherException e) {
                throw e;
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.LOADER,
                        "Не получилось установить " + hint + ".",
                        "Проверьте интернет и свободное место. Подробности в логе.",
                        e
                ));
            }
        }, io);
    }

    private String installBlocking(
            String gameVersion,
            String loaderVersion,
            URI installerUri,
            String hint,
            ProgressListener progress
    ) throws Exception {
        Files.createDirectories(installerCache);
        String safeHint = hint.replaceAll("[^A-Za-z0-9._-]", "-");
        Path installer = installerCache.resolve(safeHint + "-installer.jar");
        progress.onProgress("loader", 0, 4, "Скачиваю " + hint);
        downloader.download(DownloadTask.of(installerUri, installer, null, 0, hint), progress).join();

        progress.onProgress("loader", 1, 4, "Читаю профиль " + hint);
        try (ZipFile zip = new ZipFile(installer.toFile())) {
            InstallProfile profile = readProfile(zip);
            ObjectNode versionJson = readVersionJson(zip, profile, gameVersion, hint);
            String id = versionJson.path("id").asText("");
            if (id.isBlank()) {
                id = profile.version() == null || profile.version().isBlank() ? hint : profile.version();
                versionJson.put("id", id);
            }
            repository.saveRawMeta(id, mapper.writeValueAsString(versionJson));

            extractMaven(zip);

            progress.onProgress("loader", 2, 4, "Библиотеки " + hint);
            downloadInstallLibraries(profile, progress);

            Path clientJar = ensureClient(gameVersion, progress);

            if (!profile.processorsOrEmpty().isEmpty()) {
                runProcessors(profile, zip, installer, clientJar, gameVersion, hint, progress);
            } else {
                installLegacy(profile, zip, id);
            }

            progress.onProgress("loader", 4, 4, hint + " готов");
            log.info("Installed {} for Minecraft {}", id, gameVersion);
            return id;
        }
    }

    private InstallProfile readProfile(ZipFile zip) throws IOException {
        ZipEntry entry = zip.getEntry("install_profile.json");
        if (entry == null) {
            throw new LauncherException(
                    LauncherException.LOADER,
                    "В установщике нет профиля.",
                    "Скачайте установщик заново."
            );
        }
        try (InputStream input = zip.getInputStream(entry)) {
            return mapper.readValue(input, InstallProfile.class);
        }
    }

    private ObjectNode readVersionJson(
            ZipFile zip,
            InstallProfile profile,
            String gameVersion,
            String hint
    ) throws IOException {
        ZipEntry entry = zip.getEntry("version.json");
        ObjectNode node;
        if (entry != null) {
            try (InputStream input = zip.getInputStream(entry)) {
                JsonNode parsed = mapper.readTree(input);
                if (!parsed.isObject()) {
                    throw new IOException("version.json is not an object");
                }
                node = (ObjectNode) parsed;
            }
        } else if (profile.versionInfo() != null && profile.versionInfo().isObject()) {
            node = (ObjectNode) profile.versionInfo().deepCopy();
        } else {
            node = mapper.createObjectNode();
        }

        if (node.path("id").asText("").isBlank()) {
            String id = profile.version() == null || profile.version().isBlank() ? hint : profile.version();
            node.put("id", id);
        }
        if (!node.hasNonNull("inheritsFrom")) {
            node.put("inheritsFrom", gameVersion);
        }
        if (!node.hasNonNull("type")) {
            node.put("type", "release");
        }
        return node;
    }

    private void extractMaven(ZipFile zip) throws IOException {
        var entries = zip.entries();
        while (entries.hasMoreElements()) {
            ZipEntry entry = entries.nextElement();
            if (entry.isDirectory() || !entry.getName().startsWith("maven/")) {
                continue;
            }
            String relative = entry.getName().substring("maven/".length());
            Path target = safeResolve(repository.librariesDir(), relative);
            if (Files.isRegularFile(target)) {
                continue;
            }
            Files.createDirectories(target.getParent());
            try (InputStream input = zip.getInputStream(entry)) {
                Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private void downloadInstallLibraries(InstallProfile profile, ProgressListener progress) {
        List<DownloadTask> tasks = new ArrayList<>();
        for (Library library : profile.librariesOrEmpty()) {
            MavenPath coordinate;
            try {
                coordinate = library.coordinate();
            } catch (RuntimeException e) {
                log.warn("Skipping malformed installer library {}", library.name());
                continue;
            }
            Path target = library.artifact() != null && library.artifact().path() != null
                    ? repository.librariesDir().resolve(library.artifact().path())
                    : repository.librariesDir().resolve(coordinate.path());
            if (Files.isRegularFile(target)) {
                continue;
            }
            Artifact artifact = library.artifact();
            if (artifact != null && artifact.hasUrl()) {
                tasks.add(DownloadTask.of(
                        URI.create(artifact.url()), target, artifact.sha1(), artifact.size(),
                        coordinate.artifact()
                ));
            } else {
                String url = library.url() != null && !library.url().isBlank()
                        ? withSlash(library.url()) + coordinate.path()
                        : knownUrl(coordinate);
                if (url != null) {
                    tasks.add(DownloadTask.of(URI.create(url), target, null, 0, coordinate.artifact()));
                }
            }
        }
        if (!tasks.isEmpty()) {
            downloader.downloadAll(tasks, 10, "loader", progress).join();
        }
    }

    private Path ensureClient(String gameVersion, ProgressListener progress) {
        VersionMeta base = repository.resolve(gameVersion).join();
        Artifact client = base.downloads() == null ? null : base.downloads().client();
        if (client == null || !client.hasUrl()) {
            throw new LauncherException(
                    LauncherException.VERSION,
                    "Не получилось найти клиент Minecraft " + gameVersion + ".",
                    "Проверьте интернет и попробуйте снова."
            );
        }
        String relative = client.path() == null || client.path().isBlank()
                ? gameVersion + "/" + gameVersion + ".jar"
                : client.path();
        Path target = repository.versionsDir().resolve(relative);
        downloader.download(DownloadTask.of(
                URI.create(client.url()), target, client.sha1(), client.size(), "Клиент Minecraft"
        ), progress).join();
        return target;
    }

    private void runProcessors(
            InstallProfile profile,
            ZipFile zip,
            Path installer,
            Path clientJar,
            String gameVersion,
            String hint,
            ProgressListener progress
    ) throws Exception {
        int requiredJava = repository.resolve(gameVersion).join().requiredJavaMajor();
        JavaRuntime java = javaManager.require(requiredJava, progress);
        Map<String, String> data = resolveData(profile, zip, installer, clientJar, gameVersion, hint);
        List<InstallProfile.Processor> processors = profile.processorsOrEmpty().stream()
                .filter(InstallProfile.Processor::appliesToClient)
                .toList();
        int index = 0;
        for (InstallProfile.Processor processor : processors) {
            index++;
            progress.onProgress("loader", 3, 4, "Настройка " + hint + " (" + index + "/" + processors.size() + ")");
            runProcessor(processor, data, java, installer, clientJar, gameVersion, hint, progress);
        }
        verifyOutputs(data);
    }

    private Map<String, String> resolveData(
            InstallProfile profile,
            ZipFile zip,
            Path installer,
            Path clientJar,
            String gameVersion,
            String hint
    ) throws IOException {
        Map<String, String> data = new LinkedHashMap<>();
        for (Map.Entry<String, InstallProfile.DataEntry> entry : profile.dataOrEmpty().entrySet()) {
            String value = entry.getValue().forClient();
            if (value == null || value.isBlank()) {
                continue;
            }
            data.put(entry.getKey(), resolveValue(value, zip, installer, hint));
        }
        data.put("SIDE", "client");
        data.put("MINECRAFT_JAR", clientJar.toString());
        data.put("MINECRAFT_VERSION", gameVersion);
        data.put("ROOT", repository.root().toString());
        data.put("INSTALLER", installer.toString());
        data.put("LIBRARY_DIR", repository.librariesDir().toString());
        return data;
    }

    private String resolveValue(String raw, ZipFile zip, Path installer, String hint) throws IOException {
        String value = raw.trim();
        if (value.length() >= 2
                && ((value.startsWith("'") && value.endsWith("'"))
                || (value.startsWith("\"") && value.endsWith("\"")))) {
            value = value.substring(1, value.length() - 1);
        }
        if (value.startsWith("/")) {
            return extractInstallerData(zip, value.substring(1), hint).toString();
        }
        if (value.startsWith("[") && value.endsWith("]")) {
            return resolveCoordinate(value.substring(1, value.length() - 1)).toString();
        }
        return value;
    }

    private Path extractInstallerData(ZipFile zip, String relative, String hint) throws IOException {
        String safeHint = hint.replaceAll("[^A-Za-z0-9._-]", "-");
        Path base = dataCache.resolve(safeHint);
        Path target = safeResolve(base, relative);
        if (Files.isRegularFile(target)) {
            return target;
        }
        ZipEntry entry = zip.getEntry(relative);
        if (entry == null) {
            entry = zip.getEntry("/" + relative);
        }
        if (entry == null) {
            throw new IOException("Installer data is missing: " + relative);
        }
        Files.createDirectories(target.getParent());
        try (InputStream input = zip.getInputStream(entry)) {
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return target;
    }

    private void runProcessor(
            InstallProfile.Processor processor,
            Map<String, String> data,
            JavaRuntime java,
            Path installer,
            Path clientJar,
            String gameVersion,
            String hint,
            ProgressListener progress
    ) throws Exception {
        if (processor.jar() == null || processor.jar().isBlank()) {
            throw new IOException("Processor has no jar");
        }
        List<MavenPath> coordinates = new ArrayList<>();
        coordinates.add(MavenPath.parse(processor.jar()));
        for (String entry : processor.classpathOrEmpty()) {
            coordinates.add(MavenPath.parse(entry));
        }

        Set<Path> classpath = new LinkedHashSet<>();
        Path processorJar = null;
        for (MavenPath coordinate : coordinates) {
            Path jar = repository.librariesDir().resolve(coordinate.path());
            if (!Files.isRegularFile(jar)) {
                downloadCoordinate(coordinate);
            }
            if (!Files.isRegularFile(jar)) {
                throw new IOException("Processor library is missing: " + coordinate.key());
            }
            if (processorJar == null) {
                processorJar = jar;
            }
            classpath.add(jar);
        }
        if (processorJar == null) {
            throw new IOException("Processor jar is missing");
        }
        String mainClass = mainClassOf(processorJar);

        List<String> command = new ArrayList<>();
        command.add(java.executable().toString());
        command.add("-Xmx1G");
        command.add("-Dfile.encoding=UTF-8");
        command.add("-cp");
        command.add(String.join(File.pathSeparator, classpath.stream().map(Path::toString).toList()));
        command.add(mainClass);
        for (String arg : processor.argsOrEmpty()) {
            command.add(substitute(arg, data, installer, clientJar, gameVersion));
        }

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(repository.root().toFile());
        builder.redirectErrorStream(true);
        Process process = builder.start();
        Deque<String> tail = new ArrayDeque<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                log.debug("[{}] {}", hint, line);
                progress.onLog(line);
                if (tail.size() >= 30) {
                    tail.removeFirst();
                }
                tail.addLast(line);
            }
        }
        if (!process.waitFor(15, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new IOException("Installer processor timed out");
        }
        if (process.exitValue() != 0) {
            throw new IOException("Installer processor failed with exit code "
                    + process.exitValue() + ": " + String.join("\n", tail));
        }
    }

    private String substitute(String arg, Map<String, String> data, Path installer, Path clientJar, String gameVersion) {
        Matcher placeholder = PLACEHOLDER.matcher(arg);
        StringBuilder replaced = new StringBuilder();
        while (placeholder.find()) {
            String key = placeholder.group(1);
            String value = data.get(key);
            if (value == null) {
                value = switch (key) {
                    case "SIDE" -> "client";
                    case "MINECRAFT_JAR" -> clientJar.toString();
                    case "MINECRAFT_VERSION" -> gameVersion;
                    case "ROOT" -> repository.root().toString();
                    case "INSTALLER" -> installer.toString();
                    case "LIBRARY_DIR" -> repository.librariesDir().toString();
                    default -> placeholder.group();
                };
            }
            placeholder.appendReplacement(replaced, Matcher.quoteReplacement(value));
        }
        placeholder.appendTail(replaced);

        Matcher coord = COORD.matcher(replaced.toString());
        StringBuilder result = new StringBuilder();
        while (coord.find()) {
            Path path = resolveCoordinate(coord.group(1));
            coord.appendReplacement(result, Matcher.quoteReplacement(path.toString()));
        }
        coord.appendTail(result);
        return result.toString();
    }

    private Path resolveCoordinate(String value) {
        return repository.librariesDir().resolve(MavenPath.parse(value).path());
    }

    private void verifyOutputs(Map<String, String> data) throws IOException {
        for (String key : REQUIRED_OUTPUTS) {
            String value = data.get(key);
            if (value == null || value.isBlank()) {
                continue;
            }
            Path path = Path.of(value);
            if (!Files.isRegularFile(path)) {
                throw new IOException("Installer did not create " + key + ": " + path);
            }
        }
    }

    private void installLegacy(InstallProfile profile, ZipFile zip, String id) throws IOException {
        InstallProfile.Install install = profile.install();
        if (install == null || install.filePath() == null || install.filePath().isBlank()) {
            log.debug("No legacy install payload for {}", id);
            return;
        }
        String entryName = install.filePath();
        ZipEntry entry = zip.getEntry(entryName);
        if (entry == null) {
            entry = zip.getEntry("maven/" + entryName);
        }
        if (entry == null) {
            throw new IOException("Legacy Forge payload is missing: " + entryName);
        }
        String coordinate = install.path();
        Path target;
        if (coordinate != null && coordinate.contains(":")) {
            target = repository.librariesDir().resolve(MavenPath.parse(coordinate).path());
        } else {
            target = repository.librariesDir().resolve("net/minecraftforge/forge/")
                    .resolve(install.version() == null ? id : install.version())
                    .resolve(Path.of(entryName).getFileName().toString());
        }
        Files.createDirectories(target.getParent());
        try (InputStream input = zip.getInputStream(entry)) {
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private String mainClassOf(Path jar) throws IOException {
        try (JarFile file = new JarFile(jar.toFile())) {
            var manifest = file.getManifest();
            if (manifest == null) {
                throw new IOException("Processor jar has no manifest: " + jar);
            }
            String main = manifest.getMainAttributes().getValue("Main-Class");
            if (main == null || main.isBlank()) {
                throw new IOException("Processor jar has no Main-Class: " + jar);
            }
            return main.trim();
        }
    }

    private void downloadCoordinate(MavenPath coordinate) {
        String url = knownUrl(coordinate);
        if (url == null) {
            return;
        }
        Path target = repository.librariesDir().resolve(coordinate.path());
        try {
            downloader.download(DownloadTask.of(
                    URI.create(url), target, null, 0, coordinate.artifact()
            ), ProgressListener.NONE).join();
        } catch (Exception e) {
            log.debug("Could not download processor library {} from {}", coordinate.key(), url);
        }
    }

    private String knownUrl(MavenPath coordinate) {
        String group = coordinate.group();
        if (group.startsWith("net.neoforged")) {
            return "https://maven.neoforged.net/releases/" + coordinate.path();
        }
        if (group.startsWith("net.minecraftforge") || group.startsWith("cpw.mods")) {
            return "https://maven.minecraftforge.net/" + coordinate.path();
        }
        if (group.startsWith("net.minecraft") || group.startsWith("com.mojang")) {
            return "https://libraries.minecraft.net/" + coordinate.path();
        }
        return "https://repo1.maven.org/maven2/" + coordinate.path();
    }

    private static Path safeResolve(Path base, String relative) throws IOException {
        Path target = base.resolve(relative).normalize();
        if (!target.startsWith(base.normalize())) {
            throw new IOException("Path escapes the installer cache: " + relative);
        }
        return target;
    }

    private static String withSlash(String value) {
        return value.endsWith("/") ? value : value + "/";
    }
}
