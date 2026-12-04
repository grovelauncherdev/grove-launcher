package gg.grove.launcher.mods;

import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.DownloadTask;
import gg.grove.launcher.core.Downloader;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.game.instance.Instance;
import gg.grove.launcher.game.instance.InstanceStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

/**
 * Installs Modrinth projects into an isolated instance. Mod dependencies are
 * resolved before the mod itself, so a fresh instance starts working in one go.
 * Resource packs, shaders and datapacks use the same catalog but their own
 * folders; datapacks can also target a specific world.
 */
public final class ModService {

    private static final Logger log = LoggerFactory.getLogger(ModService.class);
    private static final String DISABLED = ".disabled";

    private final AppPaths paths;
    private final InstanceStore instances;
    private final ModrinthClient modrinth;
    private final Downloader downloader;
    private final ObjectMapper mapper;
    private final ExecutorService io;
    private final ConcurrentHashMap<String, ModStore> stores = new ConcurrentHashMap<>();

    public ModService(
            AppPaths paths,
            InstanceStore instances,
            ModrinthClient modrinth,
            Downloader downloader,
            ObjectMapper mapper,
            ExecutorService io
    ) {
        this.paths = paths;
        this.instances = instances;
        this.modrinth = modrinth;
        this.downloader = downloader;
        this.mapper = mapper;
        this.io = io;
    }

    public ModStore store(Instance instance) {
        return stores.computeIfAbsent(instance.id(),
                ignored -> new ModStore(instance.directory(paths.instances()), mapper));
    }

    public List<InstalledModView> installed(Instance instance) {
        ModStore store = store(instance);
        Path gameDir = instance.gameDir(paths.instances()).normalize();
        List<InstalledModView> views = new ArrayList<>();
        for (InstalledMod mod : store.list()) {
            Path file = gameDir.resolve(mod.relativePath()).normalize();
            if (!file.startsWith(gameDir)) {
                continue;
            }
            Path disabled = file.resolveSibling(file.getFileName() + DISABLED);
            views.add(InstalledModView.of(mod, Files.isRegularFile(file) || Files.isRegularFile(disabled)));
        }
        return views;
    }

    public void importExternal(Instance instance) {
        Path gameDir = instance.gameDir(paths.instances()).normalize();
        ModStore store = store(instance);
        for (ContentType type : ContentType.values()) {
            importDirectory(gameDir, store, type, type.directory(instance, paths.instances()));
        }

        Path saves = gameDir.resolve("saves");
        if (!Files.isDirectory(saves)) {
            return;
        }
        try (var worlds = Files.list(saves)) {
            for (Path world : worlds.filter(Files::isDirectory).toList()) {
                Path datapacks = world.resolve("datapacks");
                if (Files.isDirectory(datapacks)) {
                    importDirectory(gameDir, store, ContentType.DATAPACK, datapacks);
                }
            }
        } catch (IOException e) {
            log.debug("Could not scan datapacks in worlds for {}", instance.id(), e);
        }
    }

    private void importDirectory(Path gameDir, ModStore store, ContentType type, Path directory) {
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (var stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> type.accepts(path.getFileName().toString()))
                    .forEach(path -> {
                        String fileName = path.getFileName().toString();
                        boolean disabled = fileName.endsWith(DISABLED);
                        String cleanName = disabled
                                ? fileName.substring(0, fileName.length() - DISABLED.length())
                                : fileName;
                        if (!type.accepts(cleanName)) {
                            return;
                        }
                        String location = relative(gameDir, disabled ? path.resolveSibling(cleanName) : path);
                        if (store.findByLocation(location).isPresent()) {
                            return;
                        }
                        String title = cleanName.replaceFirst("(?i)\\.[^.]+$", "")
                                .replace('-', ' ').replace('_', ' ').trim();
                        store.put(new InstalledMod(
                                "local:" + location,
                                "local",
                                title,
                                cleanName,
                                "Внешний файл",
                                null,
                                0,
                                Instant.now(),
                                !disabled,
                                type.id(),
                                location
                        ));
                    });
        } catch (IOException e) {
            log.debug("Could not scan {} for {}", directory, gameDir, e);
        }
    }

    public List<InstalledModView> install(
            Instance instance,
            String versionId,
            ProgressListener progress
    ) {
        return install(instance, versionId, null, null, progress);
    }

    public List<InstalledModView> install(
            Instance instance,
            String versionId,
            ContentType expectedType,
            String world,
            ProgressListener progress
    ) {
        List<InstalledModView> result = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        installRecursive(instance, versionId, null, expectedType, world, visited, progress, result);
        return result;
    }

    private void installRecursive(
            Instance instance,
            String versionId,
            String projectId,
            ContentType expectedType,
            String world,
            Set<String> visited,
            ProgressListener progress,
            List<InstalledModView> result
    ) {
        if (versionId == null || versionId.isBlank() || !visited.add(versionId)) {
            return;
        }
        ModrinthDtos.Version version = modrinth.version(versionId).join();

        ModrinthDtos.Project project = null;
        try {
            project = modrinth.project(version.project_id()).join();
        } catch (RuntimeException e) {
            log.debug("Could not load project for {}", version.project_id(), e);
        }

        ContentType type = expectedType == null
                ? ContentType.fromProjectType(project == null ? null : project.project_type())
                : expectedType;
        if (type == ContentType.MOD && project != null) {
            ContentType byProject = ContentType.fromProjectType(project.project_type());
            if (byProject != ContentType.MOD) {
                type = byProject;
            }
        }

        if (type == ContentType.MOD) {
            for (ModrinthDtos.Dependency dependency : version.dependenciesOrEmpty()) {
                if (!dependency.required()) {
                    continue;
                }
                String childVersion = dependency.version_id();
                if (childVersion == null || childVersion.isBlank()) {
                    if (dependency.project_id() != null) {
                        childVersion = newestFor(instance, dependency.project_id(), ContentType.MOD);
                    }
                }
                if (childVersion != null) {
                    installRecursive(instance, childVersion, dependency.project_id(),
                            ContentType.MOD, null, visited, progress, result);
                }
            }
        }

        String name = project != null ? project.title() : version.name();
        String icon = project != null ? project.icon_url() : null;

        ModrinthDtos.File file = version.primaryFile();
        if (file == null || file.url() == null) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "У проекта нет файла для скачивания.",
                    "Попробуйте другую версию на Modrinth."
            );
        }

        Path targetDir = targetDirectory(instance, type, world);
        try {
            Files.createDirectories(targetDir);
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "Не удалось подготовить папку " + type.folder() + ".",
                    "Проверьте права на папку сборки и попробуйте ещё раз.",
                    e
            );
        }

        String fileName = safeFileName(file.filename());
        Path target = targetDir.resolve(fileName);
        progress.onProgress("mods", 0, 0, "Скачиваю " + name);
        String sha1 = file.hashes() == null ? null : file.hashes().sha1();
        downloader.download(DownloadTask.of(URI.create(file.url()), target, sha1, file.size(), name),
                progress).join();
        Path disabled = target.resolveSibling(fileName + DISABLED);
        try {
            Files.deleteIfExists(disabled);
        } catch (IOException e) {
            log.debug("Could not remove stale disabled copy {}", disabled, e);
        }

        String location = relative(instance.gameDir(paths.instances()), target);
        ModStore store = store(instance);
        if (type != ContentType.DATAPACK) {
            store.findByProject(type, version.project_id()).ifPresent(old -> {
                if (!old.relativePath().equals(location)) {
                    deleteRelative(instance, old.relativePath());
                }
            });
        }

        InstalledMod installed = new InstalledMod(
                version.project_id() == null ? (projectId == null ? "unknown" : projectId) : version.project_id(),
                version.id(),
                name,
                fileName,
                version.version_number(),
                icon,
                version.downloads(),
                Instant.now(),
                true,
                type.id(),
                location
        );
        store.put(installed);
        result.add(InstalledModView.of(installed, true));
        log.info("Installed {} {} ({}) into {}", name, version.version_number(), type.id(), instance.id());
    }

    private Path targetDirectory(Instance instance, ContentType type, String world) {
        if (type == ContentType.DATAPACK && world != null && !world.isBlank()) {
            Path gameDir = instance.gameDir(paths.instances()).normalize();
            Path saves = gameDir.resolve("saves").normalize();
            Path worldDir = saves.resolve(world).normalize();
            if (!worldDir.startsWith(saves) || !Files.isDirectory(worldDir)) {
                throw new LauncherException(
                        LauncherException.BAD_INPUT,
                        "Мир не найден.",
                        "Выберите мир из списка или установите датапак в папку сборки."
                );
            }
            return worldDir.resolve("datapacks");
        }
        return type.directory(instance, paths.instances());
    }

    private String newestFor(Instance instance, String projectId, ContentType type) {
        String loader = type.needsLoader() ? ModrinthClient.loaderName(instance.loader()) : null;
        try {
            List<ModrinthDtos.Version> versions = modrinth
                    .versions(projectId, instance.minecraftVersion(), loader)
                    .join();
            return versions.isEmpty() ? null : versions.get(0).id();
        } catch (RuntimeException e) {
            log.debug("Could not resolve dependency {} for {}", projectId, instance.id(), e);
            return null;
        }
    }

    public void setEnabled(Instance instance, String location, boolean enabled) {
        ModStore store = store(instance);
        InstalledMod mod = store.findByLocation(location).orElse(null);
        String relative = mod != null ? mod.relativePath() : location;
        Path gameDir = instance.gameDir(paths.instances()).normalize();
        Path active = resolveInside(gameDir, relative);
        Path disabled = active.resolveSibling(active.getFileName() + DISABLED);
        try {
            if (enabled) {
                if (Files.isRegularFile(disabled)) {
                    Files.move(disabled, active, StandardCopyOption.REPLACE_EXISTING);
                }
            } else if (Files.isRegularFile(active)) {
                Files.move(active, disabled, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "Не удалось включить или выключить файл.",
                    "Закройте игру и проверьте папку сборки.",
                    e
            );
        }
        if (mod != null) {
            store.put(mod.withEnabled(enabled));
        }
    }

    public void remove(Instance instance, String location) {
        ModStore store = store(instance);
        InstalledMod mod = store.findByLocation(location).orElse(null);
        String relative = mod != null ? mod.relativePath() : location;
        Path gameDir = instance.gameDir(paths.instances()).normalize();
        Path active = resolveInside(gameDir, relative);
        Path disabled = active.resolveSibling(active.getFileName() + DISABLED);
        try {
            Files.deleteIfExists(active);
            Files.deleteIfExists(disabled);
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "Не удалось удалить файл.",
                    "Закройте игру и проверьте папку сборки.",
                    e
            );
        }
        if (mod != null) {
            store.removeByLocation(mod.relativePath());
        }
    }

    private void deleteRelative(Instance instance, String relative) {
        Path gameDir = instance.gameDir(paths.instances()).normalize();
        try {
            Path file = resolveInside(gameDir, relative);
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.resolveSibling(file.getFileName() + DISABLED));
        } catch (IOException | LauncherException e) {
            log.debug("Could not delete old content {} in {}", relative, instance.id(), e);
        }
    }

    private static Path resolveInside(Path root, String relative) {
        Path resolved = root.resolve(relative == null ? "" : relative).normalize();
        if (!resolved.startsWith(root) || resolved.equals(root)) {
            throw new LauncherException(
                    LauncherException.BAD_INPUT,
                    "Некорректный путь к файлу.",
                    "Обновите список контента и попробуйте снова."
            );
        }
        return resolved;
    }

    private static String relative(Path gameDir, Path file) {
        Path normalizedGame = gameDir.toAbsolutePath().normalize();
        Path normalizedFile = file.toAbsolutePath().normalize();
        if (!normalizedFile.startsWith(normalizedGame)) {
            return normalizedFile.toString();
        }
        return normalizedGame.relativize(normalizedFile).toString().replace('\\', '/');
    }

    private static String safeFileName(String value) {
        if (value == null || value.isBlank()) {
            return "download.bin";
        }
        try {
            String name = Path.of(value.replace('\\', '/')).getFileName().toString();
            if (name.isBlank() || ".".equals(name) || "..".equals(name)) {
                return "download.bin";
            }
            return name;
        } catch (RuntimeException e) {
            return value.replaceAll("[\\\\/:*?\"<>|]", "_");
        }
    }

    public List<ModSearchResult> search(
            Instance instance,
            String query,
            ContentType type,
            int limit,
            int offset
    ) {
        String loader = type.needsLoader() ? ModrinthClient.loaderName(instance.loader()) : null;
        return modrinth.search(query, instance.minecraftVersion(), loader, type.id(), limit, offset).join();
    }

    public List<ModrinthDtos.Version> compatibleVersions(
            Instance instance,
            String projectId,
            ContentType type
    ) {
        String loader;
        if (type != null && type.needsLoader()) {
            loader = ModrinthClient.loaderName(instance.loader());
        } else if (type == ContentType.DATAPACK) {
            // Datapacks are a loader on Modrinth projects that also ship mod
            // jars. Without this filter the list mixes both files.
            loader = "datapack";
        } else {
            loader = null;
        }
        return modrinth.versions(projectId, instance.minecraftVersion(), loader).join();
    }

    public List<String> worlds(Instance instance) {
        Path saves = instance.gameDir(paths.instances()).resolve("saves");
        if (!Files.isDirectory(saves)) {
            return List.of();
        }
        try (var stream = Files.list(saves)) {
            return stream.filter(Files::isDirectory)
                    .filter(path -> Files.isRegularFile(path.resolve("level.dat")))
                    .map(path -> path.getFileName().toString())
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
        } catch (IOException e) {
            log.debug("Could not list worlds for {}", instance.id(), e);
            return List.of();
        }
    }

    public Optional<InstalledModView> find(Instance instance, String projectId) {
        return store(instance).find(projectId).map(mod -> InstalledModView.of(mod, true));
    }
}
