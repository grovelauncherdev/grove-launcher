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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;

/**
 * Installs Modrinth projects into an isolated instance. Dependencies are
 * resolved before the mod itself, so a fresh instance starts working in one go.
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
        Path modsDir = instance.modsDir(paths.instances());
        List<InstalledModView> views = new ArrayList<>();
        for (InstalledMod mod : store.list()) {
            Path file = modsDir.resolve(mod.fileName());
            Path disabled = modsDir.resolve(mod.fileName() + DISABLED);
            views.add(InstalledModView.of(mod, Files.isRegularFile(file) || Files.isRegularFile(disabled)));
        }
        return views;
    }

    public void importExternal(Instance instance) {
        Path modsDir = instance.modsDir(paths.instances());
        if (!Files.isDirectory(modsDir)) {
            return;
        }
        ModStore store = store(instance);
        try (var stream = Files.list(modsDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                        return name.endsWith(".jar") || name.endsWith(".jar" + DISABLED);
                    })
                    .forEach(path -> {
                        String fileName = path.getFileName().toString();
                        boolean disabled = fileName.endsWith(DISABLED);
                        String cleanName = disabled
                                ? fileName.substring(0, fileName.length() - DISABLED.length())
                                : fileName;
                        if (store.findByFile(cleanName).isPresent()) {
                            return;
                        }
                        String title = cleanName.replaceFirst("(?i)\\.jar$", "")
                                .replace('-', ' ').replace('_', ' ').trim();
                        store.put(new InstalledMod(
                                "local:" + cleanName,
                                "local",
                                title,
                                cleanName,
                                "вручную",
                                null,
                                0,
                                Instant.now(),
                                !disabled
                        ));
                    });
        } catch (IOException e) {
            log.debug("Could not scan mods folder for {}", instance.id(), e);
        }
    }

    public List<InstalledModView> install(
            Instance instance,
            String versionId,
            ProgressListener progress
    ) {
        List<InstalledModView> result = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        installRecursive(instance, versionId, null, visited, progress, result);
        return result;
    }

    private void installRecursive(
            Instance instance,
            String versionId,
            String projectId,
            Set<String> visited,
            ProgressListener progress,
            List<InstalledModView> result
    ) {
        if (versionId == null || versionId.isBlank() || !visited.add(versionId)) {
            return;
        }
        ModrinthDtos.Version version = modrinth.version(versionId).join();
        for (ModrinthDtos.Dependency dependency : version.dependenciesOrEmpty()) {
            if (!dependency.required()) {
                continue;
            }
            String childVersion = dependency.version_id();
            if (childVersion == null || childVersion.isBlank()) {
                if (dependency.project_id() != null) {
                    childVersion = newestFor(instance, dependency.project_id());
                }
            }
            if (childVersion != null) {
                installRecursive(instance, childVersion, dependency.project_id(), visited, progress, result);
            }
        }

        ModrinthDtos.Project project = null;
        try {
            project = modrinth.project(version.project_id()).join();
        } catch (RuntimeException e) {
            log.debug("Could not load project for {}", version.project_id(), e);
        }
        String name = project != null ? project.title() : version.name();
        String icon = project != null ? project.icon_url() : null;

        ModrinthDtos.File file = version.primaryFile();
        if (file == null || file.url() == null) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "У этого мода нет файла для скачивания.",
                    "Выберите другую версию на Modrinth."
            );
        }
        Path modsDir = instance.modsDir(paths.instances());
        try {
            Files.createDirectories(modsDir);
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "Не получилось создать папку mods.",
                    "Проверьте права на папку инстанса.",
                    e
            );
        }
        String fileName = file.filename();
        Path target = modsDir.resolve(fileName);
        progress.onProgress("mods", 0, 0, "Скачиваю " + name);
        String sha1 = file.hashes() == null ? null : file.hashes().sha1();
        downloader.download(DownloadTask.of(URI.create(file.url()), target, sha1, file.size(), name),
                progress).join();
        Path disabled = modsDir.resolve(fileName + DISABLED);
        try {
            Files.deleteIfExists(disabled);
        } catch (IOException e) {
            log.debug("Could not remove stale disabled copy {}", disabled, e);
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
                true
        );
        store(instance).put(installed);
        result.add(InstalledModView.of(installed, true));
        log.info("Installed mod {} {} into {}", name, version.version_number(), instance.id());
    }

    private String newestFor(Instance instance, String projectId) {
        String loader = ModrinthClient.loaderName(instance.loader());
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

    public void setEnabled(Instance instance, String fileName, boolean enabled) {
        Path modsDir = instance.modsDir(paths.instances());
        Path active = modsDir.resolve(fileName);
        Path disabled = modsDir.resolve(fileName + DISABLED);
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
                    "Не получилось переключить мод.",
                    "Закройте игру и попробуйте снова.",
                    e
            );
        }
        ModStore store = store(instance);
        store.findByFile(fileName).ifPresent(mod -> store.put(mod.withEnabled(enabled)));
    }

    public void remove(Instance instance, String fileName) {
        Path modsDir = instance.modsDir(paths.instances());
        try {
            Files.deleteIfExists(modsDir.resolve(fileName));
            Files.deleteIfExists(modsDir.resolve(fileName + DISABLED));
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.MODS,
                    "Не получилось удалить мод.",
                    "Закройте игру и попробуйте снова.",
                    e
            );
        }
        store(instance).remove(fileName);
    }

    public List<ModSearchResult> search(
            Instance instance,
            String query,
            String projectType,
            int limit,
            int offset
    ) {
        String loader = ModrinthClient.loaderName(instance.loader());
        return modrinth.search(query, instance.minecraftVersion(), loader, projectType, limit, offset).join();
    }

    public List<ModrinthDtos.Version> compatibleVersions(Instance instance, String projectId) {
        String loader = ModrinthClient.loaderName(instance.loader());
        return modrinth.versions(projectId, instance.minecraftVersion(), loader).join();
    }

    public Optional<InstalledModView> find(Instance instance, String projectId) {
        return store(instance).find(projectId).map(mod -> InstalledModView.of(mod, true));
    }
}
