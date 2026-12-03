package gg.grove.launcher.game.launch;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.auth.AccountType;
import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.DownloadTask;
import gg.grove.launcher.core.Downloader;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.Json;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.Platform;
import gg.grove.launcher.core.ProgressListener;
import gg.grove.launcher.core.UserAgent;
import gg.grove.launcher.game.instance.Instance;
import gg.grove.launcher.game.java.JavaRuntime;
import gg.grove.launcher.game.version.PreparedVersion;
import gg.grove.launcher.game.version.Rule;
import gg.grove.launcher.game.version.VersionMeta;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class GameLauncher {

    private static final Logger log = LoggerFactory.getLogger(GameLauncher.class);
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^}]+)}");
    private static final String AUTHLIB_META_URL =
            "https://authlib-injector.yushi.moe/artifact/latest.json";
    private static final String AUTHLIB_FALLBACK_URL =
            "https://authlib-injector.yushi.moe/artifact/56/authlib-injector-1.2.8.jar";
    private static final Duration AUTHLIB_MAX_AGE = Duration.ofDays(14);

    private final AppPaths paths;
    private final Downloader downloader;
    private final ObjectMapper mapper;
    private final HttpJson http;

    public GameLauncher(AppPaths paths, Downloader downloader, ObjectMapper mapper, HttpJson http) {
        this.paths = paths;
        this.downloader = downloader;
        this.mapper = mapper;
        this.http = http;
    }

    public void extractNatives(PreparedVersion prepared, Path nativesDir) {
        try {
            if (Files.exists(nativesDir)) {
                deleteTree(nativesDir);
            }
            Files.createDirectories(nativesDir);
            for (PreparedVersion.NativeJar nativeJar : prepared.nativeJars()) {
                if (!Files.isRegularFile(nativeJar.jar())) {
                    continue;
                }
                try (ZipFile zip = new ZipFile(nativeJar.jar().toFile())) {
                    var entries = zip.entries();
                    while (entries.hasMoreElements()) {
                        ZipEntry entry = entries.nextElement();
                        if (entry.isDirectory()) {
                            continue;
                        }
                        String name = entry.getName();
                        if (name.startsWith("META-INF/") || excluded(name, nativeJar.excludes())) {
                            continue;
                        }
                        Path target = nativesDir.resolve(name).normalize();
                        if (!target.startsWith(nativesDir.normalize())) {
                            continue;
                        }
                        Files.createDirectories(target.getParent());
                        try (InputStream input = zip.getInputStream(entry)) {
                            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
                        }
                    }
                }
            }
            flattenNatives(nativesDir);
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.LAUNCH,
                    "Не получилось подготовить библиотеки игры.",
                    "Удалите папку natives у инстанса и попробуйте снова.",
                    e
            );
        }
    }

    /**
     * Newer versions point java.library.path at natives/java and expect the
     * libraries there, while their native jars keep platform folders inside.
     * Older versions use the natives root, so both layouts stay available.
     */
    private void flattenNatives(Path nativesDir) throws IOException {
        Path javaDir = nativesDir.resolve("java");
        Files.createDirectories(javaDir);
        Files.createDirectories(nativesDir.resolve("lwjgl"));
        Files.createDirectories(nativesDir.resolve("netty"));
        Files.createDirectories(nativesDir.resolve("jna"));
        try (var stream = Files.walk(nativesDir)) {
            for (Path path : stream.filter(Files::isRegularFile).toList()) {
                if (path.startsWith(javaDir)) {
                    continue;
                }
                String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!name.endsWith(".dll") && !name.endsWith(".so")
                        && !name.endsWith(".dylib") && !name.endsWith(".jnilib")) {
                    continue;
                }
                Files.copy(path, javaDir.resolve(path.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /**
     * authlib-injector is only needed for Ely.by skins and the Ely.by session
     * server. A missing download must not stop the game: the launcher falls
     * back to the cached copy, then to a plain launch without the agent.
     */
    public Path ensureAuthlibInjector(ProgressListener progress) {
        Path directory = paths.cache().resolve("authlib-injector");
        Path target = directory.resolve("authlib-injector.jar");
        try {
            Files.createDirectories(directory);
            if (fresh(target)) {
                return target;
            }
            try {
                downloader.download(DownloadTask.of(
                        authlibUri(), target, null, 0, "authlib-injector"
                ), progress).join();
                return target;
            } catch (Exception e) {
                if (Files.isRegularFile(target) && Files.size(target) > 0) {
                    log.warn("Could not refresh authlib-injector, keeping the cached copy", e);
                    return target;
                }
                log.warn("authlib-injector is unavailable, starting without it", e);
                return null;
            }
        } catch (Exception e) {
            log.warn("authlib-injector is unavailable, starting without it", e);
            return null;
        }
    }

    static URI authlibUri(String metadata) {
        try {
            JsonNode root = Json.mapper().readTree(metadata);
            URI uri = URI.create(root.path("download_url").asText(""));
            String host = uri.getHost();
            boolean trusted = host != null
                    && (host.equals("authlib-injector.yushi.moe")
                    || host.equals("github.com")
                    || host.equals("objects.githubusercontent.com"));
            if ("https".equalsIgnoreCase(uri.getScheme()) && trusted) {
                return uri;
            }
        } catch (Exception ignored) {
            // The pinned build below is the fallback for a broken response.
        }
        return URI.create(AUTHLIB_FALLBACK_URL);
    }

    private URI authlibUri() {
        try {
            return authlibUri(http.getText(URI.create(AUTHLIB_META_URL)));
        } catch (Exception e) {
            log.debug("Could not resolve the latest authlib-injector build", e);
            return URI.create(AUTHLIB_FALLBACK_URL);
        }
    }

    private static boolean fresh(Path target) throws IOException {
        return Files.isRegularFile(target)
                && Files.size(target) > 0
                && Files.getLastModifiedTime(target).toInstant()
                .isAfter(Instant.now().minus(AUTHLIB_MAX_AGE));
    }

    public List<String> command(
            Instance instance,
            MinecraftSession session,
            PreparedVersion prepared,
            JavaRuntime java,
            Path gameDir,
            Path nativesDir,
            Path authlibInjector
    ) {
        VersionMeta meta = prepared.meta();
        Platform platform = Platform.current();
        Path assetsDir = prepared.assetsDir();
        String assetIndex = prepared.assetIndexId() == null ? "" : prepared.assetIndexId();
        String uuid = session.uuid().toString().replace("-", "");
        String accessToken = session.isOffline() || session.accessToken().isBlank()
                ? "0"
                : session.accessToken();
        String userType = session.type() == AccountType.MICROSOFT ? "msa" : "legacy";
        String xuid = session.xuid() == null || session.xuid().isBlank() ? "0" : session.xuid();
        String classpath = String.join(File.pathSeparator,
                prepared.classpath().stream().map(Path::toString).toList());

        Map<String, String> values = new LinkedHashMap<>();
        values.put("auth_player_name", session.username());
        values.put("version_name", meta.id());
        values.put("game_directory", gameDir.toString());
        values.put("assets_root", assetsDir.toString());
        values.put("assets_index_name", assetIndex);
        values.put("auth_uuid", uuid);
        values.put("auth_access_token", accessToken);
        values.put("auth_session", "token:" + accessToken + ":" + uuid);
        values.put("clientid", "");
        values.put("auth_xuid", xuid);
        values.put("user_type", userType);
        values.put("version_type", meta.type() == null ? "release" : meta.type());
        values.put("user_properties", "{}");
        values.put("natives_directory", nativesDir.toString());
        values.put("launcher_name", "Grove");
        values.put("launcher_version", UserAgent.VERSION);
        values.put("classpath", classpath);
        values.put("classpath_separator", File.pathSeparator);
        values.put("library_directory", prepared.librariesDir().toString());
        values.put("game_assets", prepared.gameAssets().toString());
        values.put("resolution_width", Integer.toString(instance.width()));
        values.put("resolution_height", Integer.toString(instance.height()));
        values.put("path", prepared.loggingConfig() == null ? "" : prepared.loggingConfig().toString());

        Map<String, Boolean> features = new LinkedHashMap<>();
        features.put("is_demo_user", instance.demo());
        features.put("has_custom_resolution", instance.width() > 0 && instance.height() > 0);
        features.put("has_quick_plays_support", false);
        features.put("is_quick_play_singleplayer", false);
        features.put("is_quick_play_multiplayer", false);
        features.put("is_quick_play_realms", false);

        List<String> jvm = new ArrayList<>();
        jvm.add("-Xmx" + instance.memoryMb() + "M");
        jvm.add("-Xms" + Math.min(instance.memoryMb(), 1024) + "M");
        jvm.add("-XX:+UseG1GC");
        jvm.add("-XX:+ParallelRefProcEnabled");
        jvm.add("-XX:MaxGCPauseMillis=200");
        jvm.add("-Dfile.encoding=UTF-8");
        jvm.add("-Dstdout.encoding=UTF-8");
        jvm.add("-Dstderr.encoding=UTF-8");
        jvm.add("-Dminecraft.launcher.brand=Grove");
        jvm.add("-Dminecraft.launcher.version=" + UserAgent.VERSION);
        jvm.add("-Djava.library.path=" + nativesDir);
        jvm.add("-Dorg.lwjgl.system.SharedLibraryExtractPath=" + nativesDir);
        jvm.add("-Djna.tmpdir=" + nativesDir);
        jvm.add("-Dio.netty.native.workdir=" + nativesDir);

        if (instance.jvmArgs() != null) {
            for (String arg : instance.jvmArgs()) {
                if (arg != null && !arg.isBlank()) {
                    jvm.add(substitute(arg, values));
                }
            }
        }

        if (meta.arguments() != null && !meta.arguments().jvmOrEmpty().isEmpty()) {
            jvm.addAll(evaluate(meta.arguments().jvmOrEmpty(), platform, features, values));
        } else {
            jvm.add("-Djava.library.path=" + nativesDir);
            jvm.add("-cp");
            jvm.add(classpath);
        }

        if (!hasArg(jvm, "-cp") && !hasArg(jvm, "-classpath") && !hasArg(jvm, "--class-path")) {
            jvm.add("-cp");
            jvm.add(classpath);
        }

        if (prepared.loggingConfig() != null && !hasArgStartingWith(jvm, "-Dlog4j.configurationFile=")) {
            jvm.add("-Dlog4j.configurationFile=" + prepared.loggingConfig());
        }

        if (platform == Platform.MACOS && !jvm.contains("-XstartOnFirstThread")) {
            jvm.add("-XstartOnFirstThread");
        }

        if (authlibInjector != null && session.authServer() != null && !session.authServer().isBlank()) {
            jvm.add("-javaagent:" + authlibInjector + "=" + session.authServer());
        }

        List<String> game = new ArrayList<>();
        boolean modern = meta.arguments() != null && !meta.arguments().gameOrEmpty().isEmpty();
        if (modern) {
            game.addAll(evaluate(meta.arguments().gameOrEmpty(), platform, features, values));
        } else if (meta.minecraftArguments() != null && !meta.minecraftArguments().isBlank()) {
            for (String arg : splitLegacy(meta.minecraftArguments())) {
                game.add(substitute(arg, values));
            }
        }

        ensurePair(game, "--username", session.username());
        ensurePair(game, "--version", meta.id());
        ensurePair(game, "--gameDir", gameDir.toString());
        ensurePair(game, "--assetsDir", assetsDir.toString());
        ensurePair(game, "--uuid", uuid);
        ensurePair(game, "--accessToken", accessToken);
        ensurePair(game, "--versionType", meta.type() == null ? "release" : meta.type());
        if (modern) {
            if (!assetIndex.isBlank()) {
                ensurePair(game, "--assetIndex", assetIndex);
            }
            ensurePair(game, "--userType", userType);
            ensurePair(game, "--userProperties", "{}");
            ensurePair(game, "--clientId", "");
            ensurePair(game, "--xuid", xuid);
        }
        if (instance.demo() && !game.contains("--demo")) {
            game.add("--demo");
        }

        List<String> command = new ArrayList<>();
        command.add(java.executable().toString());
        command.addAll(jvm);
        command.add(meta.mainClass());
        command.addAll(game);
        log.debug("Launch command for {}: {}", instance.id(), redact(command));
        return command;
    }

    private List<String> evaluate(
            List<Object> arguments,
            Platform platform,
            Map<String, Boolean> features,
            Map<String, String> values
    ) {
        List<String> result = new ArrayList<>();
        for (Object element : arguments) {
            if (element instanceof String text) {
                String substituted = substitute(text, values);
                if (!substituted.isEmpty()) {
                    result.add(substituted);
                }
            } else if (element instanceof Map<?, ?> map) {
                List<Rule> rules = null;
                Object rawRules = map.get("rules");
                if (rawRules != null) {
                    try {
                        rules = mapper.convertValue(rawRules, new TypeReference<List<Rule>>() {
                        });
                    } catch (RuntimeException e) {
                        log.debug("Skipping a malformed argument rule", e);
                        continue;
                    }
                }
                if (!Rule.allows(rules, platform, features)) {
                    continue;
                }
                Object value = map.get("value");
                if (value instanceof String text) {
                    result.add(substitute(text, values));
                } else if (value instanceof List<?> list) {
                    for (Object item : list) {
                        if (item != null) {
                            result.add(substitute(item.toString(), values));
                        }
                    }
                }
            }
        }
        return result;
    }

    private static String substitute(String value, Map<String, String> values) {
        Matcher matcher = PLACEHOLDER.matcher(value);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String replacement = values.get(matcher.group(1));
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement == null ? "" : replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static void ensurePair(List<String> args, String flag, String value) {
        if (!hasArg(args, flag)) {
            args.add(flag);
            args.add(value);
        }
    }

    private static boolean hasArg(List<String> args, String flag) {
        return args.contains(flag);
    }

    private static boolean hasArgStartingWith(List<String> args, String prefix) {
        return args.stream().anyMatch(arg -> arg.startsWith(prefix));
    }

    private static boolean excluded(String name, List<String> excludes) {
        for (String exclude : excludes) {
            if (name.startsWith(exclude)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> splitLegacy(String value) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        char quote = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (quoted) {
                if (c == quote) {
                    quoted = false;
                } else {
                    current.append(c);
                }
            } else if (c == '"' || c == '\'') {
                quoted = true;
                quote = c;
            } else if (Character.isWhitespace(c)) {
                if (!current.isEmpty()) {
                    parts.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            parts.add(current.toString());
        }
        return parts;
    }

    private static List<String> redact(List<String> command) {
        List<String> copy = new ArrayList<>(command);
        for (int i = 0; i < copy.size() - 1; i++) {
            if ("--accessToken".equals(copy.get(i)) || "--auth_access_token".equals(copy.get(i))) {
                copy.set(i + 1, "***");
            }
        }
        return copy;
    }

    private static void deleteTree(Path root) throws IOException {
        try (var stream = Files.walk(root)) {
            stream.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // Best effort; the next extraction overwrites files anyway.
                }
            });
        }
    }
}
