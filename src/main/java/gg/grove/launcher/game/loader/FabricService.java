package gg.grove.launcher.game.loader;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.game.instance.LoaderType;
import gg.grove.launcher.game.version.MinecraftRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;

public final class FabricService implements LoaderService {

    private static final Logger log = LoggerFactory.getLogger(FabricService.class);
    private static final String GAME_URL = "https://meta.fabricmc.net/v2/versions/game";
    private static final String LOADER_URL = "https://meta.fabricmc.net/v2/versions/loader";
    private static final String PROFILE_URL = "https://meta.fabricmc.net/v2/versions/loader/%s/%s/profile/json";

    private final HttpJson http;
    private final ObjectMapper mapper;
    private final MinecraftRepository repository;
    private final ExecutorService io;

    public FabricService(HttpJson http, ObjectMapper mapper, MinecraftRepository repository, ExecutorService io) {
        this.http = http;
        this.mapper = mapper;
        this.repository = repository;
        this.io = io;
    }

    @Override
    public LoaderType type() {
        return LoaderType.FABRIC;
    }

    @Override
    public CompletableFuture<List<GameVersionOption>> gameVersions(boolean includeSnapshots) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonNode root = mapper.readTree(http.getText(URI.create(GAME_URL)));
                List<GameVersionOption> versions = new ArrayList<>();
                for (JsonNode node : root) {
                    boolean stable = node.path("stable").asBoolean(false);
                    if (!includeSnapshots && !stable) {
                        continue;
                    }
                    versions.add(new GameVersionOption(
                            node.path("version").asText(),
                            stable ? "release" : "snapshot",
                            null,
                            stable
                    ));
                }
                return versions;
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.LOADER,
                        "Fabric сейчас не отвечает.",
                        "Проверьте интернет или выберите другую версию позже.",
                        e
                ));
            }
        }, io);
    }

    @Override
    public CompletableFuture<List<LoaderVersion>> versions(String gameVersion) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                JsonNode root = mapper.readTree(http.getText(URI.create(LOADER_URL)));
                List<LoaderVersion> versions = new ArrayList<>();
                for (JsonNode node : root) {
                    String version = node.path("version").asText();
                    if (version.isBlank()) {
                        continue;
                    }
                    versions.add(new LoaderVersion(
                            version,
                            node.path("stable").asBoolean(false),
                            false,
                            node.path("build").asText("")
                    ));
                }
                return versions;
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.LOADER,
                        "Не получилось получить список Fabric.",
                        "Попробуйте ещё раз через минуту.",
                        e
                ));
            }
        }, io);
    }

    @Override
    public CompletableFuture<String> install(String gameVersion, String loaderVersion, ProgressListener progress) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                progress.onProgress("loader", 0, 1, "Профиль Fabric");
                String game = URLEncoder.encode(gameVersion, StandardCharsets.UTF_8);
                String loader = URLEncoder.encode(loaderVersion, StandardCharsets.UTF_8);
                String json = http.getText(URI.create(PROFILE_URL.formatted(game, loader)));
                JsonNode node = mapper.readTree(json);
                String id = node.path("id").asText();
                if (id.isBlank()) {
                    throw new IllegalStateException("Fabric profile has no id");
                }
                repository.saveRawMeta(id, json);
                progress.onProgress("loader", 1, 1, "Fabric готов");
                log.info("Installed Fabric profile {} for {}", id, gameVersion);
                return id;
            } catch (LauncherException e) {
                throw e;
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.LOADER,
                        "Не получилось установить Fabric.",
                        "Проверьте интернет и попробуйте снова.",
                        e
                ));
            }
        }, io);
    }
}
