package gg.grove.launcher.game.version;

import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.DownloadTask;
import gg.grove.launcher.core.Downloader;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.Platform;
import gg.grove.launcher.core.ProgressListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;

/**
 * Owns the shared Minecraft cache: version metadata, client jars, libraries,
 * assets and log configs. Instances only keep their worlds and mods, so two
 * instances of the same version never download the game twice.
 */
public final class MinecraftRepository {

    private static final Logger log = LoggerFactory.getLogger(MinecraftRepository.class);
    private static final URI MANIFEST_URI =
            URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
    private static final String RESOURCES_BASE = "https://resources.download.minecraft.net/";
    private static final Duration MANIFEST_TTL = Duration.ofMinutes(20);

    private final Path root;
    private final Path versionsDir;
    private final Path librariesDir;
    private final Path assetsDir;
    private final HttpJson http;
    private final Downloader downloader;
    private final ObjectMapper mapper;
    private final ExecutorService io;
    private final Map<String, VersionMeta> resolved = new LinkedHashMap<>();
    private VersionManifest manifest;
    private Instant manifestFetchedAt;

    public MinecraftRepository(
            AppPaths paths,
            HttpJson http,
            Downloader downloader,
            ObjectMapper mapper,
            ExecutorService io
    ) {
        this.root = paths.cache().resolve("minecraft");
        this.versionsDir = root.resolve("versions");
        this.librariesDir = root.resolve("libraries");
        this.assetsDir = root.resolve("assets");
        this.http = http;
        this.downloader = downloader;
        this.mapper = mapper;
        this.io = io;
    }

    public Path root() {
        return root;
    }

    public Path versionsDir() {
        return versionsDir;
    }

    public Path librariesDir() {
        return librariesDir;
    }

    public Path assetsDir() {
        return assetsDir;
    }

    public Path versionJsonPath(String id) {
        return versionsDir.resolve(id).resolve(id + ".json");
    }

    public CompletableFuture<VersionManifest> manifest(boolean refresh) {
        return CompletableFuture.supplyAsync(() -> {
            if (!refresh && manifest != null && manifestFetchedAt != null
                    && Instant.now().isBefore(manifestFetchedAt.plus(MANIFEST_TTL))) {
                return manifest;
            }
            Path cacheFile = root.resolve("version_manifest_v2.json");
            try {
                VersionManifest fresh = http.get(MANIFEST_URI, VersionManifest.class, null);
                if (fresh == null || fresh.versions() == null || fresh.versions().isEmpty()) {
                    throw new IOException("Empty version manifest");
                }
                Files.createDirectories(cacheFile.getParent());
                Path temp = cacheFile.resolveSibling("version_manifest_v2.json.tmp");
                mapper.writerWithDefaultPrettyPrinter().writeValue(temp.toFile(), fresh);
                Files.move(temp, cacheFile, StandardCopyOption.REPLACE_EXISTING);
                manifest = fresh;
                manifestFetchedAt = Instant.now();
                return fresh;
            } catch (Exception e) {
                if (Files.isRegularFile(cacheFile)) {
                    try {
                        VersionManifest cached = mapper.readValue(cacheFile.toFile(), VersionManifest.class);
                        manifest = cached;
                        manifestFetchedAt = Instant.now().minus(MANIFEST_TTL).plusSeconds(60);
                        log.warn("Version manifest refresh failed, using the cached copy", e);
                        return cached;
                    } catch (IOException parse) {
                        e.addSuppressed(parse);
                    }
                }
                throw new CompletionException(new LauncherException(
                        LauncherException.DOWNLOAD,
                        "Не получилось получить список версий Minecraft.",
                        "Проверьте интернет и попробуйте снова.",
                        e
                ));
            }
        }, io);
    }

    public VersionSummary summary(String id) {
        VersionManifest current = manifest;
        if (current == null || current.versions() == null) {
            return null;
        }
        return current.versions().stream()
                .filter(version -> version.id().equals(id))
                .findFirst()
                .orElse(null);
    }

    public CompletableFuture<VersionMeta> version(String id, boolean refresh) {
        return CompletableFuture.supplyAsync(() -> {
            Path file = versionJsonPath(id);
            if (!refresh && Files.isRegularFile(file)) {
                return readMeta(file);
            }
            try {
                if (manifest == null) {
                    manifest(false).join();
                }
                VersionSummary summary = summary(id);
                if (summary == null || summary.url() == null) {
                    if (Files.isRegularFile(file)) {
                        return readMeta(file);
                    }
                    throw new LauncherException(
                            LauncherException.VERSION,
                            "Версия " + id + " не найдена в списке Mojang.",
                            "Выберите другую версию."
                    );
                }
                VersionMeta fresh = http.get(URI.create(summary.url()), VersionMeta.class, null);
                saveMeta(id, fresh);
                return fresh;
            } catch (LauncherException e) {
                throw e;
            } catch (Exception e) {
                if (Files.isRegularFile(file)) {
                    log.warn("Could not refresh version {}, using the local copy", id, e);
                    return readMeta(file);
                }
                throw new CompletionException(new LauncherException(
                        LauncherException.DOWNLOAD,
                        "Не получилось скачать описание версии " + id + ".",
                        "Проверьте интернет и попробуйте снова.",
                        e
                ));
            }
        }, io);
    }

    public CompletableFuture<VersionMeta> resolve(String id) {
        return CompletableFuture.supplyAsync(() -> resolveBlocking(id, 0), io);
    }

    private VersionMeta resolveBlocking(String id, int depth) {
        if (depth > 8) {
            throw new LauncherException(
                    LauncherException.VERSION,
                    "Слишком длинная цепочка версий.",
                    "Похоже, файл версии повреждён. Пересоздайте инстанс."
            );
        }
        VersionMeta cached = resolved.get(id);
        if (cached != null) {
            return cached;
        }
        VersionMeta child = version(id, false).join();
        VersionMeta merged = child;
        if (child.inheritsFrom() != null && !child.inheritsFrom().isBlank()) {
            VersionMeta parent = resolveBlocking(child.inheritsFrom(), depth + 1);
            merged = VersionMetaMerger.merge(parent, child);
        }
        resolved.put(id, merged);
        return merged;
    }

    public void saveMeta(String id, VersionMeta meta) {
        try {
            Path file = versionJsonPath(id);
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(id + ".json.tmp");
            mapper.writerWithDefaultPrettyPrinter().writeValue(temp.toFile(), meta);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            resolved.remove(id);
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.VERSION,
                    "Не получилось сохранить описание версии " + id + ".",
                    "Проверьте права на папку лаунчера.",
                    e
            );
        }
    }

    public void saveRawMeta(String id, String json) {
        try {
            Path file = versionJsonPath(id);
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(id + ".json.tmp");
            Files.writeString(temp, json);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            resolved.remove(id);
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.VERSION,
                    "Не получилось сохранить профиль загрузчика.",
                    "Проверьте права на папку лаунчера.",
                    e
            );
        }
    }

    private VersionMeta readMeta(Path file) {
        try {
            return mapper.readValue(file.toFile(), VersionMeta.class);
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.VERSION,
                    "Файл версии повреждён.",
                    "Удалите папку cache\\minecraft\\versions и попробуйте снова.",
                    e
            );
        }
    }

    public CompletableFuture<PreparedVersion> prepare(
            VersionMeta meta,
            Path gameDir,
            ProgressListener progress
    ) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return prepareBlocking(meta, gameDir, progress);
            } catch (LauncherException e) {
                throw e;
            } catch (Exception e) {
                throw new CompletionException(LauncherException.download(e));
            }
        }, io);
    }

    private PreparedVersion prepareBlocking(VersionMeta meta, Path gameDir, ProgressListener progress) throws Exception {
        Files.createDirectories(versionsDir);
        Files.createDirectories(librariesDir);
        Files.createDirectories(assetsDir);

        progress.onProgress("client", 0, 1, "Клиент Minecraft");
        Path clientJar = prepareClient(meta, progress);
        progress.onProgress("client", 1, 1, "Клиент готов");

        List<DownloadTask> libraryTasks = new ArrayList<>();
        List<Path> classpath = new ArrayList<>();
        List<PreparedVersion.NativeJar> nativeJars = new ArrayList<>();
        Set<Path> seenClasspath = new LinkedHashSet<>();
        Platform platform = Platform.current();
        Map<String, Boolean> features = Map.of();

        for (Library library : meta.librariesOrEmpty()) {
            if (!Rule.allows(library.rules(), platform, features)) {
                continue;
            }
            MavenPath coordinate;
            try {
                coordinate = library.coordinate();
            } catch (RuntimeException e) {
                log.warn("Skipping a library with a malformed name: {}", library.name());
                continue;
            }

            if (library.isNative(platform)) {
                Artifact nativeArtifact = library.nativeArtifact(platform);
                if (nativeArtifact == null) {
                    log.debug("Native library has no artifact for this platform: {}", library.name());
                    continue;
                }
                Path target = libraryPath(nativeArtifact, coordinate);
                addLibraryTask(libraryTasks, nativeArtifact, target, library.url());
                nativeJars.add(new PreparedVersion.NativeJar(target, library.exclude()));
                continue;
            }

            Artifact artifact = library.artifact();
            Path target;
            if (artifact != null && artifact.path() != null && !artifact.path().isBlank()) {
                target = librariesDir.resolve(artifact.path());
            } else {
                target = librariesDir.resolve(coordinate.path());
            }
            if (artifact != null) {
                addLibraryTask(libraryTasks, artifact, target, library.url());
            } else if (!Files.isRegularFile(target)) {
                if (library.url() != null && !library.url().isBlank()) {
                    libraryTasks.add(new DownloadTask(
                            URI.create(withSlash(library.url()) + coordinate.path()),
                            target, null, null, 0, coordinate.artifact()
                    ));
                } else {
                    throw new LauncherException(
                            LauncherException.VERSION,
                            "В версии не хватает файла " + coordinate.artifact() + ".",
                            "Пересоздайте инстанс или обновите загрузчик.",
                            null
                    );
                }
            }
            if (seenClasspath.add(target)) {
                classpath.add(target);
            }
        }

        progress.onProgress("libraries", 0, libraryTasks.size(), "Библиотеки");
        downloader.downloadAll(libraryTasks, 10, "libraries", progress).join();
        progress.onProgress("libraries", libraryTasks.size(), libraryTasks.size(), "Библиотеки готовы");

        Path assetIndexFile = null;
        String assetIndexId = meta.effectiveAssets();
        Path gameAssets = assetsDir;
        if (meta.assetIndex() != null && assetIndexId != null) {
            assetIndexFile = assetsDir.resolve("indexes").resolve(assetIndexId + ".json");
            AssetIndex index = prepareAssets(meta.assetIndex(), assetIndexId, assetIndexFile, progress);
            if (index.virtual()) {
                gameAssets = assetsDir.resolve("virtual").resolve(assetIndexId);
                copyVirtualAssets(index, gameAssets, progress);
            } else if (index.mapToResources()) {
                gameAssets = gameDir.resolve("resources");
                copyVirtualAssets(index, gameAssets, progress);
            }
        }

        Path loggingConfig = prepareLogging(meta, progress);

        if (seenClasspath.add(clientJar)) {
            classpath.add(clientJar);
        }

        return new PreparedVersion(
                meta,
                clientJar,
                librariesDir,
                assetsDir,
                assetIndexId,
                loggingConfig,
                classpath,
                nativeJars,
                gameAssets
        );
    }

    private Path prepareClient(VersionMeta meta, ProgressListener progress) throws Exception {
        Artifact client = meta.downloads() == null ? null : meta.downloads().client();
        if (client == null || !client.hasUrl()) {
            throw new LauncherException(
                    LauncherException.VERSION,
                    "У этой версии нет клиента Minecraft.",
                    "Выберите другую версию."
            );
        }
        String relative = client.path() == null || client.path().isBlank()
                ? meta.id() + "/" + meta.id() + ".jar"
                : client.path();
        Path target = versionsDir.resolve(relative);
        downloader.download(DownloadTask.of(
                URI.create(client.url()), target, client.sha1(), client.size(), "Клиент Minecraft"
        ), progress).join();
        return target;
    }

    private AssetIndex prepareAssets(
            VersionMeta.AssetIndexRef ref,
            String assetIndexId,
            Path indexFile,
            ProgressListener progress
    ) throws Exception {
        if (!Files.isRegularFile(indexFile)) {
            if (ref.url() == null || ref.url().isBlank()) {
                throw new LauncherException(
                        LauncherException.VERSION,
                        "Не получилось найти список ресурсов Minecraft.",
                        "Проверьте интернет и попробуйте снова."
                );
            }
            downloader.download(DownloadTask.of(
                    URI.create(ref.url()), indexFile, ref.sha1(), ref.size(), "Список ресурсов"
            ), progress).join();
        }
        AssetIndex index = mapper.readValue(indexFile.toFile(), AssetIndex.class);
        List<DownloadTask> tasks = new ArrayList<>(index.objectsOrEmpty().size());
        for (Map.Entry<String, AssetIndex.AssetObject> entry : index.objectsOrEmpty().entrySet()) {
            AssetIndex.AssetObject object = entry.getValue();
            if (object.hash() == null || object.hash().length() < 2) {
                continue;
            }
            String hash = object.hash();
            Path target = assetsDir.resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
            tasks.add(DownloadTask.of(
                    URI.create(RESOURCES_BASE + hash.substring(0, 2) + "/" + hash),
                    target,
                    hash,
                    object.size(),
                    entry.getKey()
            ));
        }
        progress.onProgress("assets", 0, tasks.size(), "Ресурсы Minecraft");
        downloader.downloadAll(tasks, 16, "assets", progress).join();
        progress.onProgress("assets", tasks.size(), tasks.size(), "Ресурсы готовы");
        return index;
    }

    private void copyVirtualAssets(AssetIndex index, Path targetDir, ProgressListener progress) throws IOException {
        Files.createDirectories(targetDir);
        int total = index.objectsOrEmpty().size();
        int done = 0;
        for (Map.Entry<String, AssetIndex.AssetObject> entry : index.objectsOrEmpty().entrySet()) {
            String hash = entry.getValue().hash();
            if (hash == null || hash.length() < 2) {
                continue;
            }
            Path source = assetsDir.resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
            Path target = targetDir.resolve(entry.getKey());
            if (Files.isRegularFile(source)) {
                Files.createDirectories(target.getParent());
                Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            }
            done++;
            if (done % 200 == 0 || done == total) {
                progress.onProgress("assets", done, total, "Раскладываю ресурсы");
            }
        }
    }

    private Path prepareLogging(VersionMeta meta, ProgressListener progress) throws Exception {
        if (meta.logging() == null || meta.logging().client() == null) {
            return null;
        }
        VersionMeta.LoggingFile logging = meta.logging().client();
        Artifact file = logging.file();
        if (file == null || !file.hasUrl()) {
            return null;
        }
        String name = file.id() != null && !file.id().isBlank()
                ? file.id()
                : "client-" + (file.sha1() == null ? "log" : file.sha1()) + ".xml";
        Path target = assetsDir.resolve("log_configs").resolve(name);
        downloader.download(DownloadTask.of(
                URI.create(file.url()), target, file.sha1(), file.size(), "Настройки логов"
        ), progress).join();
        return target;
    }

    private void addLibraryTask(
            List<DownloadTask> tasks,
            Artifact artifact,
            Path target,
            String baseUrl
    ) {
        if (artifact.hasUrl()) {
            tasks.add(DownloadTask.of(
                    URI.create(artifact.url()), target, artifact.sha1(), artifact.size(), target.getFileName().toString()
            ));
        } else if (baseUrl != null && !baseUrl.isBlank()) {
            String relative = artifact.path() == null ? "" : artifact.path();
            tasks.add(new DownloadTask(
                    URI.create(withSlash(baseUrl) + relative),
                    target, artifact.sha1(), null, artifact.size(), target.getFileName().toString()
            ));
        }
    }

    private Path libraryPath(Artifact artifact, MavenPath coordinate) {
        if (artifact.path() != null && !artifact.path().isBlank()) {
            return librariesDir.resolve(artifact.path());
        }
        return librariesDir.resolve(coordinate.path());
    }

    private static String withSlash(String value) {
        return value.endsWith("/") ? value : value + "/";
    }
}
