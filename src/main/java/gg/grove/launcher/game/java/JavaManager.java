package gg.grove.launcher.game.java;

import com.fasterxml.jackson.databind.JsonNode;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.DownloadTask;
import gg.grove.launcher.core.Downloader;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.Json;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.Platform;
import gg.grove.launcher.core.ProgressListener;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Finds installed Java runtimes and downloads Temurin when a version needs one
 * that is not on the machine. Minecraft itself only needs a JRE, so the smaller
 * Temurin JRE archive is used.
 */
public final class JavaManager {

    private static final Logger log = LoggerFactory.getLogger(JavaManager.class);
    private static final Duration CACHE_TTL = Duration.ofSeconds(45);

    private final AppPaths paths;
    private final Path runtimesRoot;
    private final Downloader downloader;
    private final HttpJson http;
    private final List<JavaRuntime> cache = new ArrayList<>();
    private long cacheTime;

    public JavaManager(AppPaths paths, Downloader downloader, HttpJson http) {
        this.paths = paths;
        this.runtimesRoot = paths.runtimes();
        this.downloader = downloader;
        this.http = http;
    }

    public synchronized List<JavaRuntime> installed() {
        long now = System.currentTimeMillis();
        if (!cache.isEmpty() && now - cacheTime < CACHE_TTL.toMillis()) {
            return List.copyOf(cache);
        }
        Map<Path, JavaRuntime> found = new LinkedHashMap<>();
        for (Path candidate : candidates()) {
            JavaRuntime runtime = readRuntime(candidate);
            if (runtime != null) {
                found.putIfAbsent(runtime.executable(), runtime);
            }
        }
        cache.clear();
        cache.addAll(found.values().stream()
                .sorted(Comparator.comparingInt(JavaRuntime::major).reversed()
                        .thenComparing(JavaRuntime::version, Comparator.reverseOrder()))
                .toList());
        cacheTime = now;
        return List.copyOf(cache);
    }

    public Optional<JavaRuntime> runtimeAt(Path path) {
        if (path == null) {
            return Optional.empty();
        }
        Path executable = path;
        if (Files.isDirectory(path)) {
            executable = javaExecutable(path);
        }
        JavaRuntime runtime = readRuntime(executable);
        return Optional.ofNullable(runtime);
    }

    public Optional<JavaRuntime> find(int major) {
        return installed().stream().filter(runtime -> runtime.major() == major).findFirst();
    }

    public Optional<JavaRuntime> pick(int requiredMajor) {
        int wanted = normalizeMajor(requiredMajor);
        List<JavaRuntime> all = installed();
        Optional<JavaRuntime> exact = all.stream().filter(runtime -> runtime.major() == wanted).findFirst();
        if (exact.isPresent()) {
            return exact;
        }
        return all.stream().filter(runtime -> runtime.major() >= wanted).findFirst();
    }

    public synchronized JavaRuntime require(int requiredMajor, ProgressListener progress) {
        int wanted = normalizeMajor(requiredMajor);
        Optional<JavaRuntime> existing = pick(wanted);
        if (existing.isPresent()) {
            return existing.get();
        }
        JavaRuntime downloaded = downloadTemurin(wanted, progress);
        cache.clear();
        cacheTime = 0;
        return downloaded;
    }

    private JavaRuntime downloadTemurin(int major, ProgressListener progress) {
        String extension = Platform.current() == Platform.WINDOWS ? "zip" : "tar.gz";
        Path downloads = runtimesRoot.resolve(".downloads");
        Path archive = null;
        try {
            Files.createDirectories(downloads);
            progress.onProgress("java", 0, 1, "Ищу Java " + major);
            AdoptiumAsset asset = findTemurin(major);
            archive = downloads.resolve(asset.fileName() == null
                    ? "temurin-" + major + "-" + Platform.adoptiumOs() + "-"
                    + Platform.adoptiumArch() + "." + extension
                    : asset.fileName());
            progress.onProgress("java", 0, 1, "Java " + major);
            downloader.download(new DownloadTask(asset.link(), archive, null, null, asset.size(), "Java " + major), progress).join();
            progress.onProgress("java", 0, 1, "Распаковываю Java");

            Path temp = runtimesRoot.resolve(".tmp-" + System.nanoTime());
            Files.createDirectories(temp);
            try {
                extract(archive, temp);
                Path home = findJavaHome(temp);
                Path target = runtimesRoot.resolve("temurin-" + major);
                if (Files.isDirectory(target)) {
                    deleteTree(target);
                }
                Files.move(home, target, StandardCopyOption.ATOMIC_MOVE);
                Path executable = javaExecutable(target);
                JavaRuntime runtime = readRuntime(executable);
                if (runtime == null) {
                    throw new IOException("Downloaded Java is not usable");
                }
                progress.onProgress("java", 1, 1, "Java " + major + " готова");
                return runtime;
            } finally {
                deleteTree(temp);
            }
        } catch (LauncherException e) {
            throw e;
        } catch (Exception e) {
            throw new LauncherException(
                    LauncherException.JAVA,
                    "Не получилось скачать Java " + major + ".",
                    "Проверьте интернет или укажите установленную Java вручную в настройках.",
                    e
            );
        } finally {
            if (archive != null) {
                try {
                    Files.deleteIfExists(archive);
                } catch (IOException ignored) {
                    // The archive is only a cache; leaving it behind is harmless.
                }
            }
        }
    }

    /**
     * The old /binary/latest redirect endpoint is not reliable any more, so the
     * launcher asks the assets API for a direct package link instead.
     */
    private AdoptiumAsset findTemurin(int major) throws IOException, InterruptedException {
        String query = "https://api.adoptium.net/v3/assets/latest/" + major + "/hotspot"
                + "?architecture=" + Platform.adoptiumArch()
                + "&image_type=jre&os=" + Platform.adoptiumOs()
                + "&vendor=eclipse";
        JsonNode root = Json.mapper().readTree(http.getText(URI.create(query)));
        if (!root.isArray() || root.isEmpty()) {
            throw new IOException("No Temurin " + major + " build for this platform");
        }
        JsonNode pkg = root.get(0).path("binary").path("package");
        String link = pkg.path("link").asText("");
        if (link.isBlank()) {
            throw new IOException("Temurin " + major + " has no package link");
        }
        return new AdoptiumAsset(
                URI.create(link),
                pkg.path("name").asText(""),
                pkg.path("size").asLong(0)
        );
    }

    private record AdoptiumAsset(URI link, String fileName, long size) {
    }

    private List<Path> candidates() {
        List<Path> roots = new ArrayList<>();
        roots.add(runtimesRoot);
        String javaHome = System.getenv("JAVA_HOME");
        if (javaHome != null && !javaHome.isBlank()) {
            roots.add(Path.of(javaHome));
        }
        String currentHome = System.getProperty("java.home");
        if (currentHome != null && !currentHome.isBlank()) {
            roots.add(Path.of(currentHome));
        }
        String path = System.getenv("PATH");
        if (path != null) {
            for (String entry : path.split(java.io.File.pathSeparator)) {
                if (!entry.isBlank()) {
                    Path dir = Path.of(entry);
                    Path exe = dir.resolve(javaExecutableName());
                    if (Files.isRegularFile(exe)) {
                        roots.add(dir);
                    }
                }
            }
        }
        for (Path known : knownRoots()) {
            if (Files.isDirectory(known)) {
                roots.add(known);
            }
        }

        List<Path> executables = new ArrayList<>();
        for (Path root : roots) {
            if (Files.isRegularFile(root) && root.getFileName().toString().startsWith("java")) {
                executables.add(root);
                continue;
            }
            Path direct = javaExecutable(root);
            if (Files.isRegularFile(direct)) {
                executables.add(direct);
            }
            try {
                if (Files.isDirectory(root)) {
                    try (var stream = Files.walk(root, 4)) {
                        stream.filter(Files::isRegularFile)
                                .filter(file -> file.getFileName().toString().equals(javaExecutableName()))
                                .filter(file -> file.getParent() != null && "bin".equals(file.getParent().getFileName().toString()))
                                .limit(64)
                                .forEach(executables::add);
                    }
                }
            } catch (IOException e) {
                log.debug("Could not scan Java root {}", root, e);
            }
        }
        return executables;
    }

    private static List<Path> knownRoots() {
        List<Path> roots = new ArrayList<>();
        String home = System.getProperty("user.home", "");
        switch (Platform.current()) {
            case WINDOWS -> {
                roots.add(Path.of("C:\\Program Files\\Java"));
                roots.add(Path.of("C:\\Program Files\\Eclipse Adoptium"));
                roots.add(Path.of("C:\\Program Files\\Microsoft"));
                roots.add(Path.of("C:\\Program Files\\Zulu"));
                roots.add(Path.of("C:\\Program Files\\BellSoft"));
                roots.add(Path.of("C:\\Program Files\\Amazon Corretto"));
                roots.add(Path.of("C:\\Program Files\\Semeru"));
                roots.add(Path.of("C:\\Program Files\\JetBrains\\JetBrains Runtime"));
                String local = System.getenv("LOCALAPPDATA");
                if (local != null) {
                    roots.add(Path.of(local, "Programs", "Eclipse Adoptium"));
                }
                roots.add(Path.of(home, ".jdks"));
                roots.add(Path.of(home, ".gradle", "jdks"));
            }
            case MACOS -> {
                roots.add(Path.of("/Library/Java/JavaVirtualMachines"));
                roots.add(Path.of(home, "Library", "Java", "JavaVirtualMachines"));
            }
            case LINUX -> {
                roots.add(Path.of("/usr/lib/jvm"));
                roots.add(Path.of(home, ".jdks"));
            }
        }
        return roots;
    }

    private JavaRuntime readRuntime(Path executable) {
        try {
            if (!Files.isRegularFile(executable)) {
                return null;
            }
            Path home = executable.getParent().getParent();
            String version = null;
            String vendor = "Java";
            Path release = home.resolve("release");
            if (Files.isRegularFile(release)) {
                for (String line : Files.readAllLines(release, StandardCharsets.UTF_8)) {
                    if (line.startsWith("JAVA_VERSION=")) {
                        version = stripQuotes(line.substring("JAVA_VERSION=".length()));
                    } else if (line.startsWith("IMPLEMENTOR=")) {
                        vendor = stripQuotes(line.substring("IMPLEMENTOR=".length()));
                    }
                }
            }
            if (version == null) {
                String[] fromProcess = probe(executable);
                version = fromProcess[0];
                vendor = fromProcess[1];
            }
            if (version == null) {
                return null;
            }
            int major = majorOf(version);
            if (major <= 0) {
                return null;
            }
            Path real = executable.toRealPath();
            boolean managed = real.startsWith(runtimesRoot.toAbsolutePath().normalize());
            return new JavaRuntime(real, home.toRealPath(), version, major, vendor, managed);
        } catch (Exception e) {
            log.debug("Could not inspect Java at {}", executable, e);
            return null;
        }
    }

    private String[] probe(Path executable) {
        try {
            Process process = new ProcessBuilder(executable.toString(), "-XshowSettings:properties", "-version")
                    .redirectErrorStream(true)
                    .start();
            String output;
            try (InputStream input = process.getInputStream()) {
                output = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
            if (!process.waitFor(6, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return new String[]{null, "Java"};
            }
            String version = null;
            String vendor = "Java";
            for (String line : output.split("\\R")) {
                String trimmed = line.trim();
                if (trimmed.startsWith("java.version =")) {
                    version = trimmed.substring("java.version =".length()).trim();
                } else if (trimmed.startsWith("java.vendor =")) {
                    vendor = trimmed.substring("java.vendor =".length()).trim();
                }
            }
            return new String[]{version, vendor};
        } catch (Exception e) {
            return new String[]{null, "Java"};
        }
    }

    private void extract(Path archive, Path destination) throws IOException {
        String name = archive.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".zip")) {
            extractZip(archive, destination);
        } else if (name.endsWith(".tar.gz")) {
            extractTarGz(archive, destination);
        } else {
            throw new IOException("Unknown archive type: " + name);
        }
    }

    private void extractZip(Path archive, Path destination) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                Path target = safeResolve(destination, entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(zip, target, StandardCopyOption.REPLACE_EXISTING);
                    makeExecutable(target);
                }
                zip.closeEntry();
            }
        }
    }

    private void extractTarGz(Path archive, Path destination) throws IOException {
        try (InputStream file = Files.newInputStream(archive);
             GzipCompressorInputStream gzip = new GzipCompressorInputStream(file);
             TarArchiveInputStream tar = new TarArchiveInputStream(gzip)) {
            TarArchiveEntry entry;
            while ((entry = tar.getNextEntry()) != null) {
                Path target = safeResolve(destination, entry.getName());
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                } else if (entry.isSymbolicLink()) {
                    // Temurin archives do not rely on symlinks for the JRE layout.
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(tar, target, StandardCopyOption.REPLACE_EXISTING);
                    makeExecutable(target);
                }
            }
        }
    }

    private static Path safeResolve(Path destination, String name) throws IOException {
        Path target = destination.resolve(name).normalize();
        if (!target.startsWith(destination.normalize())) {
            throw new IOException("Archive entry escapes the destination: " + name);
        }
        return target;
    }

    private static void makeExecutable(Path path) {
        if (Platform.current() == Platform.WINDOWS) {
            return;
        }
        try {
            var permissions = Files.getPosixFilePermissions(path);
            permissions.add(java.nio.file.attribute.PosixFilePermission.OWNER_EXECUTE);
            permissions.add(java.nio.file.attribute.PosixFilePermission.GROUP_EXECUTE);
            permissions.add(java.nio.file.attribute.PosixFilePermission.OTHERS_EXECUTE);
            Files.setPosixFilePermissions(path, permissions);
        } catch (Exception ignored) {
            // Windows and unusual file systems do not support POSIX permissions.
        }
    }

    private static Path findJavaHome(Path extracted) throws IOException {
        Path direct = javaExecutable(extracted);
        if (Files.isRegularFile(direct)) {
            return extracted;
        }
        try (var stream = Files.list(extracted)) {
            for (Path child : stream.toList()) {
                if (Files.isDirectory(child) && Files.isRegularFile(javaExecutable(child))) {
                    return child;
                }
            }
        }
        throw new IOException("Java executable not found after extraction");
    }

    private static Path javaExecutable(Path home) {
        return home.resolve("bin").resolve(javaExecutableName());
    }

    private static String javaExecutableName() {
        return Platform.current() == Platform.WINDOWS ? "java.exe" : "java";
    }

    public static int normalizeMajor(int major) {
        return major == 16 ? 17 : major;
    }

    public static int majorOf(String version) {
        if (version == null) {
            return 0;
        }
        String cleaned = version.trim();
        if (cleaned.startsWith("1.")) {
            cleaned = cleaned.substring(2);
        }
        int end = 0;
        while (end < cleaned.length() && Character.isDigit(cleaned.charAt(end))) {
            end++;
        }
        if (end == 0) {
            return 0;
        }
        try {
            return Integer.parseInt(cleaned.substring(0, end));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String stripQuotes(String value) {
        String trimmed = value.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static void deleteTree(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Best effort cleanup.
                }
            });
        } catch (IOException ignored) {
            // Best effort cleanup.
        }
    }
}
