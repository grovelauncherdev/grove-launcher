package gg.grove.launcher.game.loader;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.game.instance.LoaderType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ForgeService implements LoaderService {

    private static final Logger log = LoggerFactory.getLogger(ForgeService.class);
    private static final String METADATA_URL =
            "https://maven.minecraftforge.net/net/minecraftforge/forge/maven-metadata.xml";
    private static final String PROMOTIONS_URL =
            "https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json";
    private static final Pattern VERSION = Pattern.compile("^(\\d+(?:\\.\\d+)+)-(.+)$");

    private final HttpJson http;
    private final ObjectMapper mapper;
    private final ForgeInstaller installer;
    private final ExecutorService io;
    private final Map<String, List<LoaderVersion>> loaderCache = new ConcurrentHashMap<>();
    private volatile List<String> metadata;
    private volatile Map<String, String> promotions;
    private volatile List<GameVersionOption> gameCache;

    public ForgeService(HttpJson http, ObjectMapper mapper, ForgeInstaller installer, ExecutorService io) {
        this.http = http;
        this.mapper = mapper;
        this.installer = installer;
        this.io = io;
    }

    @Override
    public LoaderType type() {
        return LoaderType.FORGE;
    }

    @Override
    public CompletableFuture<List<GameVersionOption>> gameVersions(boolean includeSnapshots) {
        if (gameCache != null) {
            return CompletableFuture.completedFuture(gameCache);
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                Map<String, Boolean> seen = new LinkedHashMap<>();
                for (String version : metadata()) {
                    Matcher matcher = VERSION.matcher(version);
                    if (matcher.matches()) {
                        seen.putIfAbsent(matcher.group(1), true);
                    }
                }
                List<GameVersionOption> options = seen.keySet().stream()
                        .map(id -> new GameVersionOption(id, "release", null, true))
                        .sorted(Comparator.comparing(GameVersionOption::id, MavenMetadata::compare).reversed())
                        .toList();
                gameCache = options;
                return options;
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.LOADER,
                        "Forge сейчас не отвечает.",
                        "Проверьте интернет и попробуйте снова.",
                        e
                ));
            }
        }, io);
    }

    @Override
    public CompletableFuture<List<LoaderVersion>> versions(String gameVersion) {
        List<LoaderVersion> cached = loaderCache.get(gameVersion);
        if (cached != null) {
            return CompletableFuture.completedFuture(cached);
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                String prefix = gameVersion + "-";
                String recommended = promotions().get(gameVersion + "-recommended");
                List<LoaderVersion> versions = new ArrayList<>();
                for (String full : metadata()) {
                    if (!full.startsWith(prefix)) {
                        continue;
                    }
                    String forgeVersion = full.substring(prefix.length());
                    if (forgeVersion.contains("-mdk") || forgeVersion.isBlank()) {
                        continue;
                    }
                    String lower = forgeVersion.toLowerCase(Locale.ROOT);
                    boolean stable = !lower.contains("beta") && !lower.contains("alpha");
                    versions.add(new LoaderVersion(
                            forgeVersion,
                            stable,
                            forgeVersion.equals(recommended),
                            forgeVersion
                    ));
                }
                versions.sort(Comparator.comparing(LoaderVersion::version, MavenMetadata::compare).reversed());
                List<LoaderVersion> result = List.copyOf(versions);
                loaderCache.put(gameVersion, result);
                return result;
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.LOADER,
                        "Не получилось получить список Forge.",
                        "Попробуйте ещё раз через минуту.",
                        e
                ));
            }
        }, io);
    }

    @Override
    public CompletableFuture<String> install(String gameVersion, String loaderVersion, ProgressListener progress) {
        String full = gameVersion + "-" + loaderVersion;
        URI uri = URI.create("https://maven.minecraftforge.net/net/minecraftforge/forge/"
                + full + "/forge-" + full + "-installer.jar");
        return installer.install(gameVersion, loaderVersion, uri, gameVersion + "-forge-" + loaderVersion, progress);
    }

    private List<String> metadata() throws Exception {
        List<String> current = metadata;
        if (current != null) {
            return current;
        }
        String xml = http.getText(URI.create(METADATA_URL));
        List<String> parsed = MavenMetadata.versions(xml);
        metadata = parsed;
        log.info("Loaded {} Forge versions", parsed.size());
        return parsed;
    }

    private Map<String, String> promotions() {
        Map<String, String> current = promotions;
        if (current != null) {
            return current;
        }
        try {
            JsonNode root = mapper.readTree(http.getText(URI.create(PROMOTIONS_URL)));
            JsonNode promos = root.path("promos");
            Map<String, String> parsed = new HashMap<>();
            promos.fields().forEachRemaining(entry -> parsed.put(entry.getKey(), entry.getValue().asText()));
            promotions = parsed;
            return parsed;
        } catch (Exception e) {
            log.debug("Forge promotions are unavailable", e);
            promotions = Map.of();
            return promotions;
        }
    }
}
