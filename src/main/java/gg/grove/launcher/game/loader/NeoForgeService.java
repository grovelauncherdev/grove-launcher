package gg.grove.launcher.game.loader;

import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.game.instance.LoaderType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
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

public final class NeoForgeService implements LoaderService {

    private static final Logger log = LoggerFactory.getLogger(NeoForgeService.class);
    private static final String METADATA_URL =
            "https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml";
    private static final Pattern VERSION = Pattern.compile("^(\\d+)\\.(\\d+)\\..+$");

    private final HttpJson http;
    private final ForgeInstaller installer;
    private final ExecutorService io;
    private final Map<String, List<LoaderVersion>> loaderCache = new ConcurrentHashMap<>();
    private volatile List<String> metadata;
    private volatile List<GameVersionOption> gameCache;

    public NeoForgeService(HttpJson http, ForgeInstaller installer, ExecutorService io) {
        this.http = http;
        this.installer = installer;
        this.io = io;
    }

    @Override
    public LoaderType type() {
        return LoaderType.NEOFORGE;
    }

    @Override
    public CompletableFuture<List<GameVersionOption>> gameVersions(boolean includeSnapshots) {
        if (gameCache != null) {
            return CompletableFuture.completedFuture(gameCache);
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                Map<String, String> prefixes = new LinkedHashMap<>();
                for (String version : metadata()) {
                    Matcher matcher = VERSION.matcher(version);
                    if (!matcher.matches()) {
                        continue;
                    }
                    String prefix = matcher.group(1) + "." + matcher.group(2);
                    prefixes.putIfAbsent(prefix, gameVersion(prefix));
                }
                List<GameVersionOption> options = prefixes.values().stream()
                        .distinct()
                        .map(id -> new GameVersionOption(id, "release", null, true))
                        .sorted(Comparator.comparing(GameVersionOption::id, MavenMetadata::compare).reversed())
                        .toList();
                gameCache = options;
                return options;
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.LOADER,
                        "NeoForge сейчас не отвечает.",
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
                String prefix = prefix(gameVersion);
                List<LoaderVersion> versions = new ArrayList<>();
                for (String full : metadata()) {
                    if (!full.startsWith(prefix + ".")) {
                        continue;
                    }
                    String lower = full.toLowerCase(Locale.ROOT);
                    boolean stable = !lower.contains("beta") && !lower.contains("alpha");
                    versions.add(new LoaderVersion(full, stable, false, full));
                }
                versions.sort(Comparator.comparing(LoaderVersion::version, MavenMetadata::compare).reversed());
                List<LoaderVersion> result = List.copyOf(versions);
                loaderCache.put(gameVersion, result);
                return result;
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.LOADER,
                        "Не получилось получить список NeoForge.",
                        "Попробуйте ещё раз через минуту.",
                        e
                ));
            }
        }, io);
    }

    @Override
    public CompletableFuture<String> install(String gameVersion, String loaderVersion, ProgressListener progress) {
        URI uri = URI.create("https://maven.neoforged.net/releases/net/neoforged/neoforge/"
                + loaderVersion + "/neoforge-" + loaderVersion + "-installer.jar");
        return installer.install(gameVersion, loaderVersion, uri, "neoforge-" + loaderVersion, progress);
    }

    private List<String> metadata() throws Exception {
        List<String> current = metadata;
        if (current != null) {
            return current;
        }
        String xml = http.getText(URI.create(METADATA_URL));
        List<String> parsed = MavenMetadata.versions(xml);
        metadata = parsed;
        log.info("Loaded {} NeoForge versions", parsed.size());
        return parsed;
    }

    public static String prefix(String gameVersion) {
        String value = gameVersion;
        if (value.startsWith("1.")) {
            value = value.substring(2);
        }
        String[] parts = value.split("\\.");
        String major = parts.length > 0 ? parts[0] : "0";
        String minor = parts.length > 1 ? parts[1] : "0";
        return major + "." + minor;
    }

    public static String gameVersion(String prefix) {
        String[] parts = prefix.split("\\.");
        int major;
        try {
            major = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return prefix;
        }
        if (major >= 26) {
            return prefix;
        }
        if (parts.length > 1 && !"0".equals(parts[1])) {
            return "1." + prefix;
        }
        return "1." + parts[0];
    }
}
