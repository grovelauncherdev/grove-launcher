package gg.grove.launcher.app;

import gg.grove.launcher.auth.AccountView;
import gg.grove.launcher.auth.AuthException;
import gg.grove.launcher.auth.GameProfile;
import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.auth.store.VaultException;
import gg.grove.launcher.core.DownloadTask;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.Platform;
import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.core.UserAgent;
import gg.grove.launcher.crash.CrashAnalysis;
import gg.grove.launcher.game.instance.Instance;
import gg.grove.launcher.game.instance.InstanceView;
import gg.grove.launcher.game.instance.LoaderType;
import gg.grove.launcher.game.launch.GameEventSink;
import gg.grove.launcher.game.launch.GameStart;
import gg.grove.launcher.game.loader.GameVersionOption;
import gg.grove.launcher.game.loader.LoaderVersion;
import gg.grove.launcher.game.settings.LauncherSettings;
import gg.grove.launcher.game.version.VersionManifest;
import gg.grove.launcher.mods.ContentType;
import gg.grove.launcher.mods.InstalledModView;
import gg.grove.launcher.mods.ModSearchResult;
import gg.grove.launcher.mods.ModpackService;
import gg.grove.launcher.mods.ModrinthDtos;
import gg.grove.launcher.skins.SkinService;
import gg.grove.launcher.update.UpdateInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JFileChooser;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The operations the window can ask for. Long work always runs as a task and
 * reports through the same event channel, so the page never freezes waiting for
 * a download.
 */
public final class GroveService implements GameEventSink {

    private static final Logger log = LoggerFactory.getLogger(GroveService.class);

    private final LauncherCore core;
    private final AtomicLong taskIds = new AtomicLong();
    private volatile UiSink sink = UiSink.NONE;

    public GroveService(LauncherCore core) {
        this.core = core;
    }

    public void setSink(UiSink sink) {
        this.sink = sink == null ? UiSink.NONE : sink;
    }

    public Map<String, Object> bootstrap() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("app", Map.of(
                "name", "Grove",
                "version", UserAgent.VERSION,
                "platform", Platform.current().name().toLowerCase(Locale.ROOT),
                "root", core.paths().root().toString()
        ));
        result.put("accounts", accounts());
        result.put("instances", instances());
        result.put("settings", core.settings().get());
        result.put("javas", javas());
        result.put("gpus", gpus());
        result.put("running", core.games().runningIds());
        result.put("updateRepository", core.updates().repository());
        return result;
    }

    public List<AccountView> accounts() {
        return core.auth().accountViews();
    }

    public List<InstanceView> instances() {
        List<InstanceView> views = new ArrayList<>();
        for (Instance instance : core.instances().list()) {
            core.mods().importExternal(instance);
            views.add(InstanceView.of(
                    instance,
                    core.paths().instances(),
                    core.games().isRunning(instance.id()),
                    core.mods().store(instance).list().size(),
                    requiredJava(instance)
            ));
        }
        return views;
    }

    public Map<String, Object> instance(String id) {
        Instance instance = core.instances().require(id);
        core.mods().importExternal(instance);
        return Map.of("instance", InstanceView.of(
                instance,
                core.paths().instances(),
                core.games().isRunning(instance.id()),
                core.mods().store(instance).list().size(),
                requiredJava(instance)
        ));
    }

    private int requiredJava(Instance instance) {
        try {
            return core.repository().resolve(instance.versionId()).join().requiredJavaMajor();
        } catch (Exception e) {
            log.debug("Could not resolve the required Java version for {}", instance.id(), e);
            return 21;
        }
    }

    public LauncherSettings settings() {
        return core.settings().get();
    }

    public String startMicrosoft() {
        return runTask("Вход через Microsoft", task -> {
            MinecraftSession session = core.auth().signInMicrosoft(code -> emit("auth.deviceCode", map(
                    "userCode", code.userCode(),
                    "verificationUri", code.bestVerificationUri().toString(),
                    "expiresAt", code.expiresAt() == null ? null : code.expiresAt().toString()
            ))).join();
            emit("accounts.changed", Map.of());
            return Map.of("username", session.username());
        });
    }

    public String startElyBy(String login, String password) {
        return runTask("Вход через Ely.by", task -> {
            char[] secret = password == null ? new char[0] : password.toCharArray();
            try {
                MinecraftSession session = core.auth().signInElyBy(login, secret).join();
                emit("accounts.changed", Map.of());
                return Map.of("username", session.username());
            } finally {
                java.util.Arrays.fill(secret, '\0');
            }
        });
    }

    public Map<String, Object> signInOffline(String username) {
        MinecraftSession session = core.auth().signInOffline(username);
        emit("accounts.changed", Map.of());
        return Map.of("username", session.username());
    }

    public void setActiveAccount(String uuid) {
        core.auth().setActive(UUID.fromString(uuid));
        emit("accounts.changed", Map.of());
    }

    public String signOut(String uuid) {
        return runTask("Удаление аккаунта", task -> {
            core.auth().signOut(UUID.fromString(uuid)).join();
            emit("accounts.changed", Map.of());
            return Map.of("removed", uuid);
        });
    }

    public String refreshAccount(String uuid) {
        return runTask("Обновление сессии", task -> {
            MinecraftSession session = core.auth().ensureFresh(UUID.fromString(uuid)).join();
            emit("accounts.changed", Map.of());
            return Map.of("username", session.username());
        });
    }

    public String loadVersions(boolean refresh) {
        return runTask("Список версий Minecraft", task -> {
            VersionManifest manifest = core.repository().manifest(refresh).join();
            List<Map<String, Object>> versions = new ArrayList<>();
            if (manifest.versions() != null) {
                for (var version : manifest.versions()) {
                    versions.add(map(
                            "id", version.id(),
                            "type", version.type(),
                            "releaseTime", version.releaseTime() == null
                                    ? null
                                    : version.releaseTime().toString()
                    ));
                }
            }
            return Map.of("versions", versions, "latest", manifest.latest());
        });
    }

    public String loadLoaderGameVersions(String loaderId) {
        LoaderType type = LoaderType.fromId(loaderId);
        return runTask("Версии " + type.label(), task -> {
            if (type == LoaderType.VANILLA) {
                return Map.of("versions", List.of());
            }
            List<GameVersionOption> options = core.loaders().get(type)
                    .gameVersions(true).join();
            return Map.of("versions", options);
        });
    }

    public String loadLoaderVersions(String loaderId, String gameVersion) {
        LoaderType type = LoaderType.fromId(loaderId);
        return runTask("Версии " + type.label(), task -> {
            if (type == LoaderType.VANILLA) {
                return Map.of("versions", List.of());
            }
            List<LoaderVersion> options = core.loaders().get(type)
                    .versions(gameVersion).join();
            return Map.of("versions", options);
        });
    }

    public String createInstance(Map<String, Object> params) {
        return runTask("Создание сборки", task -> {
            String name = string(params, "name");
            String gameVersion = string(params, "minecraftVersion");
            LoaderType loader = LoaderType.fromId(string(params, "loader"));
            String loaderVersion = string(params, "loaderVersion");
            int memory = integer(params, "memoryMb", core.settings().get().memoryMb());
            int width = integer(params, "width", core.settings().get().width());
            int height = integer(params, "height", core.settings().get().height());
            String javaPath = string(params, "javaPath");

            String versionId;
            if (loader == LoaderType.VANILLA) {
                versionId = gameVersion;
            } else {
                if (loaderVersion == null || loaderVersion.isBlank()) {
                    throw new LauncherException(
                            LauncherException.BAD_INPUT,
                            "Выберите версию " + loader.label() + ".",
                            "Без неё сборка не запустится."
                    );
                }
                versionId = core.loaders().install(loader, gameVersion, loaderVersion, task.progress()).join();
            }

            Instance instance = core.instances().create(
                    name, gameVersion, loader, loaderVersion, versionId,
                    memory, width, height, javaPath
            );
            core.settings().update(core.settings().get().withActiveInstance(instance.id()));
            emit("instances.changed", Map.of());
            emit("instances.selected", Map.of("id", instance.id()));
            return Map.of("id", instance.id());
        });
    }

    public void updateInstance(String id, Map<String, Object> params) {
        Instance instance = core.instances().require(id);
        Instance next = instance;
        if (params.containsKey("name")) {
            next = next.withName(gg.grove.launcher.game.instance.InstanceStore
                    .validateName(string(params, "name")));
        }
        if (params.containsKey("memoryMb")) {
            next = next.withMemory(integer(params, "memoryMb", next.memoryMb()));
        }
        if (params.containsKey("javaPath")) {
            next = next.withJavaPath(string(params, "javaPath"));
        }
        if (params.containsKey("jvmArgs")) {
            next = next.withJvmArgs(stringList(params.get("jvmArgs")));
        }
        if (params.containsKey("width") || params.containsKey("height")
                || params.containsKey("fullscreen")) {
            next = next.withResolution(
                    integer(params, "width", next.width()),
                    integer(params, "height", next.height()),
                    bool(params, "fullscreen", next.fullscreen())
            );
        }
        if (params.containsKey("demo")) {
            next = next.withDemo(bool(params, "demo", next.demo()));
        }
        core.instances().save(next);
        emit("instances.changed", Map.of());
        return;
    }

    public void deleteInstance(String id) {
        core.games().stop(id);
        core.instances().delete(id);
        LauncherSettings settings = core.settings().get();
        if (id.equals(settings.activeInstanceId())) {
            core.settings().update(settings.withActiveInstance(null));
        }
        emit("instances.changed", Map.of());
    }

    public void selectInstance(String id) {
        core.settings().update(core.settings().get().withActiveInstance(id));
    }

    public String launch(String id) {
        return runTask("Запуск игры", task -> {
            Instance instance = core.instances().require(id);
            MinecraftSession session = core.auth().activeAccount().orElseThrow(() ->
                    new AuthException(
                            AuthException.ACCOUNT_MISSING,
                            "Сначала войдите в аккаунт.",
                            "Откройте меню аккаунта слева и добавьте профиль."
                    ));
            MinecraftSession fresh = core.auth().ensureFresh(session.uuid()).join();
            GameStart start = core.games().launch(
                    instance,
                    fresh,
                    core.settings().get().javaPath(),
                    core.settings().get().gpu(),
                    this,
                    task.progress()
            );
            if (core.settings().get().closeOnLaunch()) {
                emit("app.hide", Map.of());
            }
            return Map.of("pid", start.pid(), "logFile", start.logFile());
        });
    }

    public void stop(String id) {
        boolean stopped = core.games().stop(id);
        emit("game.stopping", Map.of("instanceId", id, "stopped", stopped));
    }

    public List<String> logs(String id, int lines) {
        Instance instance = core.instances().require(id);
        return core.games().latestLog(instance, Math.max(20, Math.min(2000, lines)));
    }

    public CrashAnalysis crash(String id) {
        return core.crashAnalyzer().analyze(core.instances().require(id));
    }

    public List<InstalledModView> installedMods(String id) {
        Instance instance = core.instances().require(id);
        core.mods().importExternal(instance);
        return core.mods().installed(instance);
    }

    public String searchMods(Map<String, Object> params) {
        String instanceId = string(params, "instanceId");
        String query = string(params, "query");
        ContentType type = ContentType.fromId(string(params, "projectType"));
        int limit = integer(params, "limit", 20);
        int offset = integer(params, "offset", 0);
        return runTask("Поиск на Modrinth", task -> {
            Instance instance = core.instances().require(instanceId);
            List<ModSearchResult> results = core.mods().search(
                    instance,
                    query,
                    type,
                    limit,
                    offset
            );
            return Map.of("results", results, "offset", offset, "limit", limit);
        });
    }

    public String modVersions(String instanceId, String projectId, String contentType) {
        ContentType type = ContentType.fromId(contentType);
        return runTask("Версии " + type.genitive(), task -> {
            Instance instance = core.instances().require(instanceId);
            List<ModrinthDtos.Version> versions = core.mods()
                    .compatibleVersions(instance, projectId, type);
            List<Map<String, Object>> simple = new ArrayList<>();
            for (ModrinthDtos.Version version : versions) {
                ModrinthDtos.File file = version.primaryFile();
                simple.add(map(
                        "id", version.id(),
                        "name", version.name(),
                        "versionNumber", version.version_number(),
                        "type", version.version_type(),
                        "downloads", version.downloads(),
                        "published", version.date_published(),
                        "fileName", file == null ? null : file.filename(),
                        "fileSize", file == null ? null : file.size()
                ));
            }
            return Map.of("versions", simple);
        });
    }

    public String installMod(String instanceId, String versionId, String contentType, String world) {
        ContentType type = ContentType.fromId(contentType);
        return runTask("Установка " + type.genitive(), task -> {
            Instance instance = core.instances().require(instanceId);
            List<InstalledModView> installed = core.mods()
                    .install(instance, versionId, type, world, task.progress());
            emit("mods.changed", Map.of("instanceId", instanceId));
            return Map.of("installed", installed);
        });
    }

    public List<String> contentWorlds(String instanceId) {
        return core.mods().worlds(core.instances().require(instanceId));
    }

    public void toggleMod(String instanceId, String location, boolean enabled) {
        Instance instance = core.instances().require(instanceId);
        core.mods().setEnabled(instance, location, enabled);
        emit("mods.changed", Map.of("instanceId", instanceId));
    }

    public void removeMod(String instanceId, String location) {
        Instance instance = core.instances().require(instanceId);
        core.mods().remove(instance, location);
        emit("mods.changed", Map.of("instanceId", instanceId));
    }

    /* Modpacks */

    public String searchModpacks(Map<String, Object> params) {
        String query = string(params, "query");
        String gameVersion = trimToNull(string(params, "gameVersion"));
        String loader = trimToNull(string(params, "loader"));
        int limit = Math.max(1, Math.min(40, integer(params, "limit", 20)));
        int offset = Math.max(0, integer(params, "offset", 0));
        return runTask("Поиск сборок", task -> {
            List<ModSearchResult> results = core.modrinth().search(
                    query,
                    gameVersion,
                    loader,
                    "modpack",
                    limit,
                    offset
            ).join();
            return Map.of("results", results, "offset", offset, "limit", limit);
        });
    }

    public String modpackVersions(String projectId) {
        return runTask("Версии сборки", task -> {
            List<ModrinthDtos.Version> versions = core.modrinth()
                    .versions(projectId, null, null).join();
            List<Map<String, Object>> simple = new ArrayList<>();
            for (ModrinthDtos.Version version : versions) {
                if (simple.size() >= 60) {
                    break;
                }
                ModrinthDtos.File file = version.primaryFile();
                simple.add(map(
                        "id", version.id(),
                        "name", version.name(),
                        "versionNumber", version.version_number(),
                        "type", version.version_type(),
                        "downloads", version.downloads(),
                        "published", version.date_published(),
                        "gameVersions", version.game_versions(),
                        "loaders", version.loaders(),
                        "fileName", file == null ? null : file.filename(),
                        "fileSize", file == null ? null : file.size()
                ));
            }
            return Map.of("versions", simple);
        });
    }

    public String installModpack(Map<String, Object> params) {
        return runTask("Установка сборки", task -> {
            String versionId = string(params, "versionId");
            if (versionId == null || versionId.isBlank()) {
                throw new LauncherException(
                        LauncherException.BAD_INPUT,
                        "Выберите версию сборки.",
                        "Обновите список версий и попробуйте снова."
                );
            }
            int memory = integer(params, "memoryMb", core.settings().get().memoryMb());
            int width = integer(params, "width", core.settings().get().width());
            int height = integer(params, "height", core.settings().get().height());
            String preferredName = string(params, "name");

            ModrinthDtos.Version version = core.modrinth().version(versionId).join();
            ModrinthDtos.File file = version.primaryFile();
            if (file == null || file.url() == null || file.filename() == null
                    || !file.filename().toLowerCase(Locale.ROOT).endsWith(".mrpack")) {
                throw new LauncherException(
                        LauncherException.MODS,
                        "У этой версии сборки нет .mrpack файла.",
                        "Выберите другую версию на Modrinth."
                );
            }
            Path cache = core.paths().cache().resolve("modpacks");
            Files.createDirectories(cache);
            String safeName = file.filename().replaceAll("[^A-Za-z0-9._-]", "-");
            Path archive = cache.resolve(version.id() + "-" + safeName);
            String sha1 = file.hashes() == null ? null : file.hashes().sha1();
            String sha512 = file.hashes() == null ? null : file.hashes().sha512();
            task.progress().onProgress("modpack", 0, 0, "Скачиваю " + version.name());
            core.downloader().download(new DownloadTask(
                    URI.create(file.url()),
                    archive,
                    sha1,
                    sha512,
                    file.size(),
                    "Сборка " + version.name()
            ), task.progress()).join();
            return installArchive(archive, preferredName, memory, width, height, task.progress());
        });
    }

    public Map<String, Object> chooseModpackArchive() {
        if (GraphicsEnvironment.isHeadless()) {
            return Map.of();
        }
        final Path[] chosen = new Path[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                JFileChooser chooser = new JFileChooser();
                chooser.setDialogTitle("Открыть сборку Modrinth");
                chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
                chooser.setFileFilter(new FileNameExtensionFilter(
                        "Modrinth modpack (*.mrpack)", "mrpack", "zip"));
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    chosen[0] = chooser.getSelectedFile().toPath();
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Map.of();
        } catch (Exception e) {
            log.debug("Modpack chooser failed", e);
            return Map.of();
        }
        return chosen[0] == null ? Map.of() : map("path", chosen[0].toString());
    }

    public String importModpack(String path) {
        return runTask("Импорт сборки", task -> {
            Path archive = Path.of(path == null ? "" : path);
            if (!Files.isRegularFile(archive)) {
                throw new LauncherException(
                        LauncherException.BAD_INPUT,
                        "Файл сборки не найден.",
                        "Выберите .mrpack ещё раз."
                );
            }
            String name = archive.getFileName().toString().toLowerCase(Locale.ROOT);
            if (!name.endsWith(".mrpack") && !name.endsWith(".zip")) {
                throw new LauncherException(
                        LauncherException.BAD_INPUT,
                        "Grove открывает .mrpack и .zip.",
                        "Выберите файл сборки Modrinth."
                );
            }
            LauncherSettings settings = core.settings().get();
            return installArchive(
                    archive,
                    null,
                    settings.memoryMb(),
                    settings.width(),
                    settings.height(),
                    task.progress()
            );
        });
    }

    public String exportModpack(String id) {
        return runTask("Экспорт сборки", task -> {
            Instance instance = core.instances().require(id);
            Path target = chooseExportPath(instance);
            if (target == null) {
                return Map.of("cancelled", true);
            }
            core.modpacks().export(instance, target);
            return map("path", target.toString(), "name", target.getFileName().toString());
        });
    }

    private Map<String, Object> installArchive(
            Path archive,
            String preferredName,
            int memory,
            int width,
            int height,
            ProgressListener progress
    ) {
        ModpackService.Pack pack = core.modpacks().read(archive);
        String name = preferredName == null || preferredName.isBlank()
                ? pack.name()
                : preferredName;
        name = instanceName(name);
        LoaderType loader = pack.loader();
        String loaderVersion = pack.loaderVersion();
        if (loader != LoaderType.VANILLA && (loaderVersion == null || loaderVersion.isBlank())) {
            throw new LauncherException(
                    LauncherException.LOADER,
                    "В сборке не указана версия " + loader.label() + ".",
                    "Попросите автора обновить сборку или установите её вручную."
            );
        }
        String runtimeId = core.loaders()
                .install(loader, pack.gameVersion(), loaderVersion, progress).join();
        Instance instance = core.instances().create(
                name,
                pack.gameVersion(),
                loader,
                loaderVersion,
                runtimeId,
                memory,
                width,
                height,
                null
        );
        ModpackService.InstallResult result;
        try {
            result = core.modpacks().install(instance, pack, archive, progress);
        } catch (RuntimeException e) {
            try {
                core.instances().delete(instance.id());
            } catch (RuntimeException cleanup) {
                log.warn("Could not remove the half-installed instance {}", instance.id(), cleanup);
            }
            throw e;
        }
        core.mods().importExternal(instance);
        core.settings().update(core.settings().get().withActiveInstance(instance.id()));
        emit("instances.changed", Map.of());
        emit("instances.selected", Map.of("id", instance.id()));
        return map(
                "id", instance.id(),
                "name", name,
                "files", result.downloaded(),
                "overrides", result.overridden(),
                "skipped", result.skipped()
        );
    }

    private Path chooseExportPath(Instance instance) {
        String safeName = instance.name().replaceAll("[^\\p{L}\\p{N}._ -]", "").trim();
        if (safeName.isBlank()) {
            safeName = "grove-pack";
        }
        if (safeName.length() > 60) {
            safeName = safeName.substring(0, 60).trim();
        }
        if (GraphicsEnvironment.isHeadless()) {
            return core.paths().root().resolve("exports").resolve(safeName + ".mrpack");
        }
        final Path[] chosen = new Path[1];
        try {
            String initial = safeName;
            SwingUtilities.invokeAndWait(() -> {
                JFileChooser chooser = new JFileChooser();
                chooser.setDialogTitle("Сохранить сборку как .mrpack");
                chooser.setFileFilter(new FileNameExtensionFilter(
                        "Modrinth modpack (*.mrpack)", "mrpack"));
                chooser.setSelectedFile(new File(initial + ".mrpack"));
                if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                    String path = chooser.getSelectedFile().getAbsolutePath();
                    if (!path.toLowerCase(Locale.ROOT).endsWith(".mrpack")) {
                        path += ".mrpack";
                    }
                    chosen[0] = Path.of(path);
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.debug("Export chooser failed", e);
            return null;
        }
        return chosen[0];
    }

    private static String instanceName(String value) {
        String name = value == null ? "" : value.trim();
        if (name.isEmpty()) {
            name = "Сборка Modrinth";
        }
        if (name.length() > 48) {
            name = name.substring(0, 48).trim();
        }
        return name;
    }

    /* Skins */

    public Map<String, Object> chooseSkin() {
        if (GraphicsEnvironment.isHeadless()) {
            return Map.of();
        }
        final Path[] chosen = new Path[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                JFileChooser chooser = new JFileChooser();
                chooser.setDialogTitle("Выберите скин");
                chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
                chooser.setFileFilter(new FileNameExtensionFilter("PNG (*.png)", "png"));
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    chosen[0] = chooser.getSelectedFile().toPath();
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Map.of();
        } catch (Exception e) {
            log.debug("Skin chooser failed", e);
            return Map.of();
        }
        if (chosen[0] == null) {
            return Map.of();
        }
        SkinService.SkinFile file = SkinService.inspect(chosen[0]);
        return map(
                "path", chosen[0].toString(),
                "name", chosen[0].getFileName().toString(),
                "width", file.width(),
                "height", file.height(),
                "size", file.bytes().length,
                "dataUrl", SkinService.dataUrl(file)
        );
    }

    public String uploadSkin(String uuid, String path, String variant) {
        return runTask("Смена скина", task -> {
            if (uuid == null || uuid.isBlank()) {
                throw new AuthException(
                        AuthException.ACCOUNT_MISSING,
                        "Сначала выберите аккаунт Microsoft.",
                        "Откройте меню аккаунта слева."
                );
            }
            GameProfile profile = core.skins()
                    .upload(UUID.fromString(uuid), Path.of(path == null ? "" : path), variant)
                    .join();
            emit("accounts.changed", Map.of());
            return map(
                    "username", profile.name(),
                    "skinUrl", profile.skinUrl(),
                    "skinModel", profile.skinModel()
            );
        });
    }

    public String clearSkin(String uuid) {
        return runTask("Сброс скина", task -> {
            GameProfile profile = core.skins().clear(UUID.fromString(uuid)).join();
            emit("accounts.changed", Map.of());
            return map("username", profile.name(), "skinUrl", profile.skinUrl());
        });
    }

    public LauncherSettings saveSettings(Map<String, Object> params) {
        LauncherSettings current = core.settings().get();
        LauncherSettings next = new LauncherSettings(
                integer(params, "memoryMb", current.memoryMb()),
                integer(params, "width", current.width()),
                integer(params, "height", current.height()),
                bool(params, "fullscreen", current.fullscreen()),
                params.containsKey("jvmArgs") ? stringList(params.get("jvmArgs")) : current.jvmArgs(),
                stringOrDefault(params, "theme", current.theme()),
                bool(params, "closeOnLaunch", current.closeOnLaunch()),
                params.containsKey("activeInstanceId")
                        ? string(params, "activeInstanceId")
                        : current.activeInstanceId(),
                bool(params, "autoUpdate", current.autoUpdate()),
                bool(params, "showSnapshots", current.showSnapshots()),
                params.containsKey("javaPath") ? string(params, "javaPath") : current.javaPath(),
                params.containsKey("gpu") ? string(params, "gpu") : current.gpu(),
                params.containsKey("accent") ? string(params, "accent") : current.accent()
        );
        LauncherSettings saved = core.settings().update(next);
        emit("settings.changed", Map.of());
        return saved;
    }

    public LauncherSettings saveAppearance(Map<String, Object> params) {
        LauncherSettings current = core.settings().get();
        LauncherSettings next = current
                .withTheme(stringOrDefault(params, "theme", current.theme()))
                .withAccent(params.containsKey("accent") ? string(params, "accent") : current.accent());
        return core.settings().update(next);
    }

    public List<Map<String, Object>> javas() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (var runtime : core.javaManager().installed()) {
            result.add(map(
                    "path", runtime.executable().toString(),
                    "home", runtime.home().toString(),
                    "version", runtime.version(),
                    "major", runtime.major(),
                    "vendor", runtime.vendor(),
                    "managed", runtime.managed(),
                    "label", runtime.label()
            ));
        }
        return result;
    }

    public List<Map<String, Object>> gpus() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (var gpu : gg.grove.launcher.game.settings.GpuDetector.detect()) {
            result.add(map(
                    "name", gpu.name(),
                    "kind", gpu.kind().id(),
                    "kindLabel", gpu.kind().label()
            ));
        }
        return result;
    }

    public String downloadJava(int major) {
        return runTask("Загрузка Java " + major, task -> {
            var runtime = core.javaManager().require(major, task.progress());
            emit("java.changed", Map.of());
            return Map.of("path", runtime.executable().toString(), "label", runtime.label());
        });
    }

    public String chooseJava() {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            return null;
        }
        final String[] chosen = new String[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                JFileChooser chooser = new JFileChooser();
                chooser.setDialogTitle("Выберите java.exe");
                chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
                chooser.setFileFilter(new FileNameExtensionFilter(
                        Platform.current() == Platform.WINDOWS ? "java.exe" : "java",
                        Platform.current() == Platform.WINDOWS ? "exe" : ""
                ));
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    chosen[0] = chooser.getSelectedFile().getAbsolutePath();
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.debug("File chooser failed", e);
            return null;
        }
        return chosen[0];
    }

    public void openFolder(String id) {
        Instance instance = core.instances().require(id);
        open(instance.gameDir(core.paths().instances()));
    }

    public void openLauncherFolder() {
        open(core.paths().root());
    }

    public void openUrl(String url) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (scheme == null || !(scheme.equals("https") || scheme.equals("http"))) {
                return;
            }
            if (Desktop.isDesktopSupported()
                    && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri);
            }
        } catch (Exception e) {
            log.debug("Could not open {}", url, e);
        }
    }

    public String checkUpdate() {
        return runTask("Проверка обновлений", task -> core.updates().check().join());
    }

    public String downloadUpdate(String url, String fileName) {
        return runTask("Загрузка обновления", task -> {
            URI uri = URI.create(url);
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                throw new LauncherException(
                        LauncherException.UPDATE,
                        "Ссылка на обновление выглядит небезопасно.",
                        "Откройте страницу релиза вручную."
                );
            }
            String safeName = (fileName == null || fileName.isBlank() ? "Grove-update.exe" : fileName)
                    .replaceAll("[^A-Za-z0-9._-]", "-");
            Path directory = core.paths().root().resolve("updates");
            Files.createDirectories(directory);
            Path target = directory.resolve(safeName);
            core.downloader().download(
                    gg.grove.launcher.core.DownloadTask.of(uri, target, null, 0, safeName),
                    task.progress()
            ).join();
            return Map.of("path", target.toString(), "name", safeName);
        });
    }

    public void openUpdate(String path) {
        Path file = Path.of(path);
        if (!Files.isRegularFile(file)) {
            return;
        }
        if (!file.toAbsolutePath().normalize().startsWith(
                core.paths().root().resolve("updates").toAbsolutePath().normalize())) {
            return;
        }
        try {
            new ProcessBuilder(file.toString()).start();
            emit("app.quit", Map.of());
        } catch (Exception e) {
            log.warn("Could not start the update", e);
            throw new LauncherException(
                    LauncherException.UPDATE,
                    "Не получилось открыть установщик.",
                    "Откройте файл вручную: " + file
            );
        }
    }

    private void open(Path path) {
        try {
            Files.createDirectories(path);
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(path.toFile());
            }
        } catch (Exception e) {
            log.debug("Could not open {}", path, e);
        }
    }

    private String runTask(String label, TaskBody body) {
        String taskId = "task-" + taskIds.incrementAndGet();
        emit("task.start", map("id", taskId, "label", label));
        core.io().submit(() -> {
            TaskContext context = new TaskContext(taskId);
            try {
                Object result = body.run(context);
                emit("task.done", map("id", taskId, "label", label, "result", result));
            } catch (Throwable error) {
                Throwable cause = unwrap(error);
                log.warn("Task '{}' failed: {}", label, cause.toString());
                log.debug("Task '{}' failure details", label, cause);
                emit("task.error", map("id", taskId, "label", label, "error", errorOf(cause)));
            }
        });
        return taskId;
    }

    public static Map<String, Object> errorOf(Throwable error) {
        Throwable cause = unwrap(error);
        if (cause instanceof LauncherException launcher) {
            return map(
                    "code", launcher.code(),
                    "message", launcher.userMessage(),
                    "hint", launcher.hint().orElse(null)
            );
        }
        if (cause instanceof AuthException auth) {
            return map(
                    "code", auth.code(),
                    "message", auth.userMessage(),
                    "hint", auth.hint().orElse(null)
            );
        }
        if (cause instanceof VaultException vault) {
            return map(
                    "code", "vault",
                    "message", vault.userMessage(),
                    "hint", vault.hint().orElse(null)
            );
        }
        if (cause instanceof java.net.http.HttpTimeoutException) {
            return map(
                    "code", "timeout",
                    "message", "Сервер не ответил вовремя.",
                    "Проверьте интернет и попробуйте снова."
            );
        }
        return map(
                "code", "unexpected",
                "message", "Что-то пошло не так.",
                "Подробности записаны в лог лаунчера."
        );
    }

    public static Throwable unwrap(Throwable error) {
        Throwable current = error;
        while ((current instanceof CompletionException || current instanceof ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private void emit(String type, Object payload) {
        try {
            sink.event(type, payload);
        } catch (RuntimeException e) {
            log.debug("UI event {} was dropped", type, e);
        }
    }

    @Override
    public void gameStarted(String instanceId, long pid) {
        emit("game.started", map("instanceId", instanceId, "pid", pid));
    }

    @Override
    public void gameLog(String instanceId, String line) {
        emit("game.log", map("instanceId", instanceId, "line", line));
    }

    @Override
    public void gameExited(String instanceId, int exitCode, CrashAnalysis crash) {
        emit("game.exit", map("instanceId", instanceId, "exitCode", exitCode, "crash", crash));
        emit("instances.changed", Map.of());
    }

    @Override
    public void progress(String instanceId, String stage, int done, int total, String detail) {
        emit("progress", map(
                "taskId", null,
                "instanceId", instanceId,
                "stage", stage,
                "done", done,
                "total", total,
                "detail", detail
        ));
    }

    public static Map<String, Object> map(Object... pairs) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            result.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return result;
    }

    private static String string(Map<String, Object> params, String key) {
        Object value = params.get(key);
        return value == null ? null : value.toString();
    }

    private static String stringOrDefault(Map<String, Object> params, String key, String fallback) {
        String value = string(params, key);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static int integer(Map<String, Object> params, String key, int fallback) {
        Object value = params.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
        return fallback;
    }

    private static boolean bool(Map<String, Object> params, String key, boolean fallback) {
        Object value = params.get(key);
        if (value instanceof Boolean flag) {
            return flag;
        }
        if (value instanceof String text) {
            return Boolean.parseBoolean(text);
        }
        return fallback;
    }

    private static List<String> stringList(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?> list) {
            List<String> result = new ArrayList<>();
            for (Object item : list) {
                if (item != null && !item.toString().isBlank()) {
                    result.add(item.toString());
                }
            }
            return result;
        }
        String text = value.toString().trim();
        if (text.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String part : text.split("\\s+")) {
            if (!part.isBlank()) {
                result.add(part);
            }
        }
        return result;
    }

    public interface UiSink {
        void event(String type, Object payload);

        UiSink NONE = (type, payload) -> {
        };
    }

    private interface TaskBody {
        Object run(TaskContext context) throws Exception;
    }

    private final class TaskContext {
        private final String taskId;

        private TaskContext(String taskId) {
            this.taskId = taskId;
        }

        private ProgressListener progress() {
            return (stage, done, total, detail) -> emit("progress", map(
                    "taskId", taskId,
                    "stage", stage,
                    "done", done,
                    "total", total,
                    "detail", detail
            ));
        }
    }
}
