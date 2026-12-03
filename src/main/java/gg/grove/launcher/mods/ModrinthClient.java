package gg.grove.launcher.mods;

import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.LauncherException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;

public final class ModrinthClient {

    private static final Logger log = LoggerFactory.getLogger(ModrinthClient.class);
    private static final String API = "https://api.modrinth.com/v2";

    private final HttpJson http;
    private final ObjectMapper mapper;
    private final ExecutorService io;

    public ModrinthClient(HttpJson http, ObjectMapper mapper, ExecutorService io) {
        this.http = http;
        this.mapper = mapper;
        this.io = io;
    }

    public CompletableFuture<List<ModSearchResult>> search(
            String query,
            String gameVersion,
            String loader,
            String projectType,
            int limit,
            int offset
    ) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                List<String> facets = new ArrayList<>();
                facets.add("[\"project_type:" + projectType + "\"]");
                if (gameVersion != null && !gameVersion.isBlank()) {
                    facets.add("[\"versions:" + gameVersion + "\"]");
                }
                if (loader != null && !loader.isBlank()) {
                    facets.add("[\"categories:" + loader + "\"]");
                }
                StringBuilder url = new StringBuilder(API).append("/search?limit=").append(limit)
                        .append("&offset=").append(offset)
                        .append("&index=relevance");
                if (query != null && !query.isBlank()) {
                    url.append("&query=").append(URLEncoder.encode(query, StandardCharsets.UTF_8));
                }
                if (!facets.isEmpty()) {
                    url.append("&facets=").append(URLEncoder.encode("[" + String.join(",", facets) + "]",
                            StandardCharsets.UTF_8));
                }
                ModrinthDtos.SearchResponse response = mapper.readValue(
                        http.getText(URI.create(url.toString())),
                        ModrinthDtos.SearchResponse.class
                );
                List<ModSearchResult> results = new ArrayList<>();
                for (ModrinthDtos.Hit hit : response.hitsOrEmpty()) {
                    results.add(new ModSearchResult(
                            hit.project_id(),
                            hit.slug(),
                            hit.title(),
                            hit.description(),
                            hit.icon_url(),
                            hit.author(),
                            hit.downloads(),
                            hit.categories() == null ? List.of() : hit.categories(),
                            hit.project_type()
                    ));
                }
                return results;
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.MODS,
                        "Modrinth не ответил.",
                        "Проверьте интернет и попробуйте ещё раз.",
                        e
                ));
            }
        }, io);
    }

    public CompletableFuture<ModrinthDtos.Project> project(String idOrSlug) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return mapper.readValue(
                        http.getText(URI.create(API + "/project/" + encode(idOrSlug))),
                        ModrinthDtos.Project.class
                );
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.MODS,
                        "Не получилось открыть страницу мода.",
                        "Возможно, мод скрыт или удалён с Modrinth.",
                        e
                ));
            }
        }, io);
    }

    public CompletableFuture<List<ModrinthDtos.Version>> versions(
            String idOrSlug,
            String gameVersion,
            String loader
    ) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                StringBuilder url = new StringBuilder(API)
                        .append("/project/").append(encode(idOrSlug)).append("/version");
                List<String> params = new ArrayList<>();
                if (gameVersion != null && !gameVersion.isBlank()) {
                    params.add("game_versions=" + URLEncoder.encode(
                            "[\"" + gameVersion + "\"]", StandardCharsets.UTF_8));
                }
                if (loader != null && !loader.isBlank() && !"vanilla".equals(loader)) {
                    params.add("loaders=" + URLEncoder.encode(
                            "[\"" + loader + "\"]", StandardCharsets.UTF_8));
                }
                if (!params.isEmpty()) {
                    url.append('?').append(String.join("&", params));
                }
                ModrinthDtos.Version[] versions = mapper.readValue(
                        http.getText(URI.create(url.toString())),
                        ModrinthDtos.Version[].class
                );
                List<ModrinthDtos.Version> sorted = new ArrayList<>(List.of(versions));
                sorted.sort((left, right) -> {
                    int byType = Integer.compare(typeRank(right.version_type()), typeRank(left.version_type()));
                    if (byType != 0) {
                        return byType;
                    }
                    return nullSafe(right.date_published()).compareTo(nullSafe(left.date_published()));
                });
                return sorted;
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.MODS,
                        "Не получилось получить версии мода.",
                        "Проверьте, что мод поддерживает выбранную версию игры.",
                        e
                ));
            }
        }, io);
    }

    public CompletableFuture<ModrinthDtos.Version> version(String versionId) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return mapper.readValue(
                        http.getText(URI.create(API + "/version/" + encode(versionId))),
                        ModrinthDtos.Version.class
                );
            } catch (Exception e) {
                throw new CompletionException(new LauncherException(
                        LauncherException.MODS,
                        "Не получилось скачать версию мода.",
                        "Попробуйте выбрать другую версию.",
                        e
                ));
            }
        }, io);
    }

    public static String loaderName(gg.grove.launcher.game.instance.LoaderType loader) {
        return switch (loader) {
            case FABRIC -> "fabric";
            case QUILT -> "quilt";
            case FORGE -> "forge";
            case NEOFORGE -> "neoforge";
            case VANILLA -> "vanilla";
        };
    }

    public static Set<String> loaderNames(gg.grove.launcher.game.instance.LoaderType loader) {
        Set<String> names = new LinkedHashSet<>();
        String primary = loaderName(loader);
        names.add(primary);
        if ("quilt".equals(primary)) {
            names.add("fabric");
        }
        return names;
    }

    private static int typeRank(String type) {
        if (type == null) {
            return 0;
        }
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "release" -> 3;
            case "beta" -> 2;
            case "alpha" -> 1;
            default -> 0;
        };
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
