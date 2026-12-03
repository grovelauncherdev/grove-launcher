package gg.grove.launcher.mods;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.DownloadTask;
import gg.grove.launcher.core.Downloader;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.game.instance.Instance;
import gg.grove.launcher.game.instance.LoaderType;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.Deflater;

/**
 * Reads and writes Modrinth modpacks (.mrpack). The archive is a plain ZIP with
 * a JSON index and an overrides folder; installing one is just a loader plus a
 * set of verified downloads.
 */
public final class ModpackService {

    private static final Logger log = LoggerFactory.getLogger(ModpackService.class);
    private static final String INDEX = "modrinth.index.json";
    private static final String OVERRIDES = "overrides/";
    private static final String CLIENT_OVERRIDES = "client-overrides/";

    private static final Set<String> EXPORT_SKIP = Set.of(
            "saves", "logs", "crash-reports", "screenshots", "backups", "natives",
            "downloads", "versions", "libraries", "assets", "runtime", ".mixin.out"
    );

    private final AppPaths paths;
    private final Downloader downloader;
    private final ObjectMapper mapper;

    public ModpackService(AppPaths paths, Downloader downloader, ObjectMapper mapper) {
        this.paths = paths;
        this.downloader = downloader;
        this.mapper = mapper;
    }

    public record Pack(
            String name,
            String version,
            String gameVersion,
            LoaderType loader,
            String loaderVersion,
            List<PackFile> files
    ) {
    }

    public record PackFile(
            String path,
            String sha1,
            String sha512,
            long size,
            List<String> downloads,
            boolean client
    ) {
    }

    public record InstallResult(int downloaded, int overridden, int skipped) {
    }

    public Pack read(Path archive) {
        if (archive == null || !Files.isRegularFile(archive)) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "Файл сборки не найден.",
                    "Выберите .mrpack ещё раз."
            );
        }
        try (ZipFile zip = ZipFile.builder().setPath(archive).get()) {
            ZipArchiveEntry entry = zip.getEntry(INDEX);
            if (entry == null) {
                throw new LauncherException(
                        LauncherException.MODS,
                        "В файле нет modrinth.index.json.",
                        "Похоже, это не сборка Modrinth."
                );
            }
            Index index;
            try (InputStream input = zip.getInputStream(entry)) {
                index = mapper.readValue(input.readAllBytes(), Index.class);
            }
            if (index == null) {
                throw brokenIndex(null);
            }
            if (index.formatVersion() != 0 && index.formatVersion() != 1) {
                throw new LauncherException(
                        LauncherException.MODS,
                        "Формат сборки пока не поддерживается.",
                        "Обновите Grove и попробуйте снова."
                );
            }
            if (index.game() != null && !index.game().isBlank()
                    && !"minecraft".equalsIgnoreCase(index.game())) {
                throw new LauncherException(
                        LauncherException.MODS,
                        "Это не сборка Minecraft.",
                        "Откройте .mrpack от Minecraft."
                );
            }
            Map<String, String> dependencies = index.dependencies() == null
                    ? Map.of()
                    : index.dependencies();
            String gameVersion = dependencies.get("minecraft");
            if (gameVersion == null || gameVersion.isBlank()) {
                throw new LauncherException(
                        LauncherException.MODS,
                        "В сборке не указана версия Minecraft.",
                        "Попросите автора обновить сборку."
                );
            }

            List<PackFile> files = new ArrayList<>();
            if (index.files() != null) {
                for (IndexFile file : index.files()) {
                    if (file == null || file.path() == null || file.path().isBlank()) {
                        continue;
                    }
                    safeRelative(file.path());
                    Map<String, String> hashes = file.hashes() == null ? Map.of() : file.hashes();
                    String client = file.env() == null ? null : file.env().get("client");
                    boolean clientSide = client == null || !"unsupported".equalsIgnoreCase(client);
                    List<String> downloads = file.downloads() == null
                            ? List.of()
                            : List.copyOf(file.downloads());
                    files.add(new PackFile(
                            file.path(),
                            hashes.get("sha1"),
                            hashes.get("sha512"),
                            Math.max(0, file.fileSize()),
                            downloads,
                            clientSide
                    ));
                }
            }

            String name = index.name();
            if (name == null || name.isBlank()) {
                name = archive.getFileName().toString().replaceFirst("(?i)\\.mrpack$", "")
                        .replaceFirst("(?i)\\.zip$", "");
            }
            Loader loader = loader(dependencies);
            String loaderVersion = dependencies.get(loader.dependency());
            return new Pack(
                    name.trim(),
                    index.versionId() == null ? "" : index.versionId(),
                    gameVersion,
                    loader.type(),
                    loaderVersion == null ? "" : loaderVersion,
                    List.copyOf(files)
            );
        } catch (LauncherException e) {
            throw e;
        } catch (Exception e) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "Не получилось прочитать сборку.",
                    "Файл повреждён или скачался не до конца.",
                    e
            );
        }
    }

    public InstallResult install(
            Instance instance,
            Pack pack,
            Path archive,
            ProgressListener progress
    ) {
        Path gameDir = instance.gameDir(paths.instances());
        List<DownloadTask> tasks = new ArrayList<>();
        int skipped = 0;
        for (PackFile file : pack.files()) {
            if (!file.client()) {
                skipped++;
                continue;
            }
            if (file.downloads().isEmpty()) {
                // Some packs ship a file in overrides instead of a download.
                skipped++;
                continue;
            }
            URI uri;
            try {
                uri = URI.create(file.downloads().get(0));
            } catch (IllegalArgumentException e) {
                skipped++;
                continue;
            }
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"))) {
                skipped++;
                continue;
            }
            Path target = safeResolve(gameDir, file.path());
            tasks.add(new DownloadTask(
                    uri,
                    target,
                    file.sha1(),
                    file.sha512(),
                    file.size(),
                    target.getFileName().toString()
            ));
        }

        try {
            if (!tasks.isEmpty()) {
                downloader.downloadAll(tasks, 6, "modpack", progress).join();
            }
            progress.onProgress("modpack", 0, 0, "Распаковываю настройки сборки");
            int overridden = extractOverrides(gameDir, archive);
            log.info("Installed modpack {} into {}: {} files, {} overrides, {} skipped",
                    pack.name(), instance.id(), tasks.size(), overridden, skipped);
            return new InstallResult(tasks.size(), overridden, skipped);
        } catch (LauncherException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "Не получилось установить сборку.",
                    "Проверьте интернет и свободное место, затем попробуйте снова.",
                    e
            );
        }
    }

    public void export(Instance instance, Path target) {
        Path gameDir = instance.gameDir(paths.instances());
        Path absoluteTarget = target.toAbsolutePath().normalize();
        Path parent = absoluteTarget.getParent();
        Path temp = absoluteTarget.resolveSibling(absoluteTarget.getFileName() + ".part");
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Map<String, Object> index = new LinkedHashMap<>();
            index.put("formatVersion", 1);
            index.put("game", "minecraft");
            index.put("versionId", "1.0.0");
            index.put("name", instance.name());
            index.put("summary", "Сборка Grove");
            index.put("files", List.of());

            Map<String, String> dependencies = new LinkedHashMap<>();
            dependencies.put("minecraft", instance.minecraftVersion());
            if (instance.loader() != LoaderType.VANILLA && !instance.loaderVersion().isBlank()) {
                dependencies.put(loaderKey(instance.loader()), instance.loaderVersion());
            }
            index.put("dependencies", dependencies);

            try (ZipArchiveOutputStream zip = new ZipArchiveOutputStream(temp)) {
                zip.setEncoding("UTF-8");
                zip.setLevel(Deflater.DEFAULT_COMPRESSION);
                addEntry(zip, INDEX, mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(index));

                if (Files.isDirectory(gameDir)) {
                    try (var stream = Files.walk(gameDir)) {
                        for (Path file : stream.filter(Files::isRegularFile).sorted().toList()) {
                            Path normalized = file.toAbsolutePath().normalize();
                            if (normalized.equals(absoluteTarget) || normalized.equals(temp)) {
                                continue;
                            }
                            String relative = gameDir.relativize(file).toString().replace('\\', '/');
                            if (skipExport(relative)) {
                                continue;
                            }
                            ZipArchiveEntry entry = new ZipArchiveEntry("overrides/" + relative);
                            zip.putArchiveEntry(entry);
                            try (InputStream input = Files.newInputStream(file)) {
                                input.transferTo(zip);
                            }
                            zip.closeArchiveEntry();
                        }
                    }
                }
            }
            try {
                Files.move(temp, absoluteTarget,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(temp, absoluteTarget, StandardCopyOption.REPLACE_EXISTING);
            }
            log.info("Exported {} to {}", instance.id(), absoluteTarget);
        } catch (LauncherException e) {
            throw e;
        } catch (Exception e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
                // The original error matters more.
            }
            throw new LauncherException(
                    LauncherException.MODS,
                    "Не получилось сохранить сборку.",
                    "Проверьте свободное место и права на выбранную папку.",
                    e
            );
        }
    }

    private int extractOverrides(Path gameDir, Path archive) {
        int count = 0;
        try (ZipFile zip = ZipFile.builder().setPath(archive).get()) {
            Enumeration<ZipArchiveEntry> entries = zip.getEntries();
            while (entries.hasMoreElements()) {
                ZipArchiveEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName().replace('\\', '/');
                String relative = null;
                if (name.startsWith(OVERRIDES)) {
                    relative = name.substring(OVERRIDES.length());
                } else if (name.startsWith(CLIENT_OVERRIDES)) {
                    relative = name.substring(CLIENT_OVERRIDES.length());
                }
                if (relative == null || relative.isBlank()) {
                    continue;
                }
                Path target = safeResolve(gameDir, relative);
                Path parent = target.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                try (InputStream input = zip.getInputStream(entry)) {
                    Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
                }
                count++;
            }
            return count;
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "Не получилось распаковать настройки сборки.",
                    "Файл сборки повреждён. Скачайте его заново.",
                    e
            );
        }
    }

    private static void addEntry(ZipArchiveOutputStream zip, String name, byte[] bytes) throws IOException {
        ZipArchiveEntry entry = new ZipArchiveEntry(name);
        entry.setSize(bytes.length);
        zip.putArchiveEntry(entry);
        zip.write(bytes);
        zip.closeArchiveEntry();
    }

    private static boolean skipExport(String relative) {
        String first = relative.contains("/")
                ? relative.substring(0, relative.indexOf('/'))
                : relative;
        if (EXPORT_SKIP.contains(first)) {
            return true;
        }
        String name = relative.substring(relative.lastIndexOf('/') + 1);
        return name.equals("usercache.json")
                || name.equals("launcher_profiles.json")
                || name.equals("launcher_accounts.json")
                || name.equals("launcher_log.txt")
                || name.equals("realms_persistence.json")
                || name.startsWith("hs_err_pid")
                || name.endsWith(".part")
                || name.endsWith(".tmp")
                || name.endsWith(".log");
    }

    private static Path safeResolve(Path root, String relative) {
        Path normalizedRoot = root.toAbsolutePath().normalize();
        String cleaned = safeRelative(relative);
        Path resolved;
        try {
            resolved = normalizedRoot.resolve(cleaned).normalize();
        } catch (InvalidPathException e) {
            throw badPath(relative, e);
        }
        if (!resolved.startsWith(normalizedRoot) || resolved.equals(normalizedRoot)) {
            throw badPath(relative, null);
        }
        return resolved;
    }

    private static String safeRelative(String relative) {
        String cleaned = relative == null ? "" : relative.replace('\\', '/').trim();
        if (cleaned.isEmpty()
                || cleaned.startsWith("/")
                || cleaned.matches("^[A-Za-z]:.*")
                || cleaned.contains("\u0000")) {
            throw badPath(relative, null);
        }
        for (String part : cleaned.split("/")) {
            if ("..".equals(part)) {
                throw badPath(relative, null);
            }
        }
        return cleaned;
    }

    private static LauncherException brokenIndex(Throwable cause) {
        return new LauncherException(
                LauncherException.MODS,
                "Не получилось прочитать сборку.",
                "Файл повреждён или скачался не до конца.",
                cause
        );
    }

    private static LauncherException badPath(String path, Throwable cause) {
        return new LauncherException(
                LauncherException.MODS,
                "В сборке небезопасный путь к файлу.",
                "Файл «" + path + "» пропущен. Скачайте сборку из надёжного источника.",
                cause
        );
    }

    private static Loader loader(Map<String, String> dependencies) {
        if (dependencies.containsKey("fabric-loader")) {
            return new Loader(LoaderType.FABRIC, "fabric-loader");
        }
        if (dependencies.containsKey("quilt-loader")) {
            return new Loader(LoaderType.QUILT, "quilt-loader");
        }
        if (dependencies.containsKey("neoforge")) {
            return new Loader(LoaderType.NEOFORGE, "neoforge");
        }
        if (dependencies.containsKey("forge")) {
            return new Loader(LoaderType.FORGE, "forge");
        }
        return new Loader(LoaderType.VANILLA, null);
    }

    private static String loaderKey(LoaderType loader) {
        return switch (loader) {
            case FABRIC -> "fabric-loader";
            case QUILT -> "quilt-loader";
            case FORGE -> "forge";
            case NEOFORGE -> "neoforge";
            case VANILLA -> "minecraft";
        };
    }

    private record Loader(LoaderType type, String dependency) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Index(
            int formatVersion,
            String game,
            String versionId,
            String name,
            String summary,
            List<IndexFile> files,
            Map<String, String> dependencies
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record IndexFile(
            String path,
            Map<String, String> hashes,
            Map<String, String> env,
            List<String> downloads,
            long fileSize
    ) {
    }
}
