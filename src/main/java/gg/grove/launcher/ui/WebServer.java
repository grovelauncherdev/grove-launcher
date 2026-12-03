package gg.grove.launcher.ui;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.Hash;
import gg.grove.launcher.core.UserAgent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;

/**
 * Serves the bundled interface from localhost. A real origin (instead of
 * file://) keeps ES modules, textures and the Java bridge on the same footing
 * and lets the skin proxy add the missing CORS headers.
 */
public final class WebServer implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(WebServer.class);
    private static final Set<String> SKIN_HOSTS = Set.of(
            "textures.minecraft.net",
            "ely.by",
            "skinsystem.ely.by",
            "crafatar.com",
            "mc-heads.net",
            "minotar.net"
    );
    private static final Map<String, String> MIME = Map.ofEntries(
            Map.entry("html", "text/html; charset=utf-8"),
            Map.entry("css", "text/css; charset=utf-8"),
            Map.entry("js", "text/javascript; charset=utf-8"),
            Map.entry("mjs", "text/javascript; charset=utf-8"),
            Map.entry("json", "application/json; charset=utf-8"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("webp", "image/webp"),
            Map.entry("woff2", "font/woff2"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("txt", "text/plain; charset=utf-8")
    );

    private final AppPaths paths;
    private final HttpServer server;
    private final HttpClient client;
    private final String baseUrl;

    public WebServer(AppPaths paths) throws IOException {
        this.paths = paths;
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                // Ely.by answers the legacy skin URL with a redirect to plain
                // HTTP. Java refuses that downgrade, so redirects are followed
                // by hand and the target is upgraded back to HTTPS.
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.server.createContext("/", this::handle);
        this.baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public String baseUrl() {
        return baseUrl;
    }

    public void start() {
        server.start();
        log.info("Interface is served at {}", baseUrl);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String method = exchange.getRequestMethod();
            if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
                send(exchange, 405, "text/plain; charset=utf-8", "Method not allowed".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String rawPath = exchange.getRequestURI().getPath();
            if ("/api/skin".equals(rawPath)) {
                serveSkin(exchange);
                return;
            }
            if ("/api/health".equals(rawPath)) {
                send(exchange, 200, "text/plain; charset=utf-8", "ok".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String path = rawPath.equals("/") ? "/index.html" : rawPath;
            if (path.contains("..")) {
                send(exchange, 400, "text/plain; charset=utf-8", "Bad path".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String resource = "/web" + path;
            try (InputStream input = WebServer.class.getResourceAsStream(resource)) {
                if (input == null) {
                    send(exchange, 404, "text/plain; charset=utf-8",
                            "Not found".getBytes(StandardCharsets.UTF_8));
                    return;
                }
                byte[] bytes = input.readAllBytes();
                String mime = mimeOf(path);
                boolean cache = path.startsWith("/assets/");
                exchange.getResponseHeaders().set("Cache-Control",
                        cache ? "public, max-age=86400" : "no-store");
                exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
                send(exchange, 200, mime, bytes);
            }
        } catch (Exception e) {
            log.debug("Web request failed", e);
            try {
                send(exchange, 500, "text/plain; charset=utf-8",
                        "Internal error".getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
                // The browser may have closed the connection already.
            }
        }
    }

    private void serveSkin(HttpExchange exchange) throws IOException {
        String query = exchange.getRequestURI().getRawQuery();
        String raw = null;
        if (query != null) {
            for (String pair : query.split("&")) {
                int equals = pair.indexOf('=');
                if (equals > 0 && "url".equals(pair.substring(0, equals))) {
                    raw = URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8);
                    break;
                }
            }
        }
        if (raw == null || raw.isBlank()) {
            send(exchange, 400, "text/plain; charset=utf-8", "No url".getBytes(StandardCharsets.UTF_8));
            return;
        }
        URI uri;
        try {
            uri = URI.create(raw);
        } catch (IllegalArgumentException e) {
            send(exchange, 400, "text/plain; charset=utf-8", "Bad url".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || host == null
                || !(scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"))
                || !allowedHost(host)) {
            send(exchange, 403, "text/plain; charset=utf-8", "Host not allowed".getBytes(StandardCharsets.UTF_8));
            return;
        }
        Path cacheDir = paths.cache().resolve("skins");
        Files.createDirectories(cacheDir);
        Path cached = cacheDir.resolve(Hash.text("SHA-1", raw) + ".png");
        byte[] bytes;
        if (Files.isRegularFile(cached)) {
            bytes = Files.readAllBytes(cached);
        } else {
            URI current = secure(uri);
            bytes = null;
            for (int hop = 0; hop <= 5 && current != null; hop++) {
                HttpRequest request = HttpRequest.newBuilder(current)
                        .timeout(Duration.ofSeconds(20))
                        .header("User-Agent", UserAgent.value())
                        .header("Accept", "image/png,image/*;q=0.8")
                        .GET()
                        .build();
                HttpResponse<byte[]> response;
                try {
                    response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    send(exchange, 502, "text/plain; charset=utf-8", "Interrupted".getBytes(StandardCharsets.UTF_8));
                    return;
                }
                int status = response.statusCode();
                if (status >= 300 && status < 400) {
                    String location = response.headers().firstValue("Location").orElse(null);
                    current = location == null ? null : redirect(current, location);
                    continue;
                }
                if (status != 200 || response.body().length == 0
                        || response.body().length > 4 * 1024 * 1024) {
                    send(exchange, 502, "text/plain; charset=utf-8", "Skin unavailable".getBytes(StandardCharsets.UTF_8));
                    return;
                }
                bytes = response.body();
                break;
            }
            if (bytes == null) {
                send(exchange, 502, "text/plain; charset=utf-8", "Skin unavailable".getBytes(StandardCharsets.UTF_8));
                return;
            }
            Path temp = cached.resolveSibling(cached.getFileName() + ".part");
            Files.write(temp, bytes);
            Files.move(temp, cached, StandardCopyOption.REPLACE_EXISTING);
        }
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Cache-Control", "public, max-age=3600");
        send(exchange, 200, "image/png", bytes);
    }

    /**
     * Skin servers still hand out plain HTTP locations. The image itself is
     * public, so upgrading the scheme is safe and keeps Java's client from
     * refusing the hop.
     */
    private static URI secure(URI uri) {
        if (!"http".equalsIgnoreCase(uri.getScheme())) {
            return uri;
        }
        try {
            return new URI("https", uri.getUserInfo(), uri.getHost(), -1,
                    uri.getPath(), uri.getQuery(), uri.getFragment());
        } catch (URISyntaxException e) {
            return uri;
        }
    }

    static URI redirect(URI current, String location) {
        try {
            URI next = current.resolve(location);
            String scheme = next.getScheme();
            if (scheme == null
                    || !(scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"))
                    || !allowedHost(next.getHost())) {
                return null;
            }
            return secure(next);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean allowedHost(String host) {
        if (host == null) {
            return false;
        }
        String normalized = host.toLowerCase(Locale.ROOT);
        for (String allowed : SKIN_HOSTS) {
            if (normalized.equals(allowed) || normalized.endsWith("." + allowed)) {
                return true;
            }
        }
        return false;
    }

    private static String mimeOf(String path) {
        int dot = path.lastIndexOf('.');
        String extension = dot < 0 ? "" : path.substring(dot + 1).toLowerCase(Locale.ROOT);
        return MIME.getOrDefault(extension, "application/octet-stream");
    }

    private static void send(HttpExchange exchange, int status, String contentType, byte[] body)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        if ("HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
