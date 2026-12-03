package gg.grove.launcher.update;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.HttpStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * Checks the GitHub releases feed for a newer build. The repository can be
 * changed with GROVE_UPDATE_REPO, so a fork keeps working without a rebuild.
 */
public final class UpdateService {

    private static final Logger log = LoggerFactory.getLogger(UpdateService.class);

    private final HttpJson http;
    private final ObjectMapper mapper;
    private final ExecutorService io;
    private final String currentVersion;
    private final String repository;

    public UpdateService(HttpJson http, ObjectMapper mapper, ExecutorService io, String currentVersion) {
        this.http = http;
        this.mapper = mapper;
        this.io = io;
        this.currentVersion = currentVersion;
        String configured = System.getenv("GROVE_UPDATE_REPO");
        this.repository = configured == null || configured.isBlank()
                ? "grovelauncherdev/grove-launcher"
                : configured.trim();
    }

    public String repository() {
        return repository;
    }

    public CompletableFuture<UpdateInfo> check() {
        return CompletableFuture.supplyAsync(() -> {
            URI uri = URI.create("https://api.github.com/repos/" + repository + "/releases/latest");
            try {
                JsonNode root = mapper.readTree(http.getText(uri));
                String tag = root.path("tag_name").asText("");
                String latest = tag.replaceFirst("^[vV]", "");
                String title = root.path("name").asText(latest);
                String notes = root.path("body").asText("");
                String page = root.path("html_url").asText("");
                Instant published = parseInstant(root.path("published_at").asText(""));
                JsonNode assets = root.path("assets");
                String download = null;
                String assetName = null;
                if (assets.isArray()) {
                    for (JsonNode asset : assets) {
                        String name = asset.path("name").asText("");
                        String lower = name.toLowerCase(Locale.ROOT);
                        if ((lower.endsWith(".exe") || lower.endsWith(".msi"))
                                && !lower.contains("offline")) {
                            download = asset.path("browser_download_url").asText(null);
                            assetName = name;
                            break;
                        }
                    }
                }
                boolean newer = compare(latest, currentVersion) > 0;
                return new UpdateInfo(
                        newer,
                        currentVersion,
                        latest,
                        title,
                        notes,
                        page,
                        download,
                        assetName,
                        published,
                        newer
                                ? "Доступна версия " + latest + "."
                                : "У вас последняя версия."
                );
            } catch (HttpStatusException e) {
                if (e.status() == 404) {
                    log.info("No public releases for {}", repository);
                    return UpdateInfo.none(currentVersion,
                            "Канал обновлений пока пуст. Эта сборка установлена вручную.");
                }
                log.debug("Update check failed", e);
                return UpdateInfo.none(currentVersion,
                        "Не получилось проверить обновления. Проверьте интернет.");
            } catch (Exception e) {
                log.debug("Update check failed", e);
                return UpdateInfo.none(currentVersion,
                        "Не получилось проверить обновления. Проверьте интернет.");
            }
        }, io);
    }

    /**
     * Compares dotted versions numerically; a pre-release suffix sorts before
     * the same release without it.
     */
    public static int compare(String left, String right) {
        String[] a = left.split("[^0-9A-Za-z]+");
        String[] b = right.split("[^0-9A-Za-z]+");
        int length = Math.max(a.length, b.length);
        for (int i = 0; i < length; i++) {
            String x = i < a.length ? a[i] : "0";
            String y = i < b.length ? b[i] : "0";
            boolean xNumber = x.matches("\\d+");
            boolean yNumber = y.matches("\\d+");
            if (xNumber && yNumber) {
                int comparison = Integer.compare(Integer.parseInt(x), Integer.parseInt(y));
                if (comparison != 0) {
                    return comparison;
                }
            } else if (xNumber != yNumber) {
                return xNumber ? 1 : -1;
            } else {
                int comparison = x.compareToIgnoreCase(y);
                if (comparison != 0) {
                    return comparison;
                }
            }
        }
        return 0;
    }

    private static Instant parseInstant(String value) {
        try {
            return value == null || value.isBlank() ? null : Instant.parse(value);
        } catch (Exception e) {
            return null;
        }
    }
}
