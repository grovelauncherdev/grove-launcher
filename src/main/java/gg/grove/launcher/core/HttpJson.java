package gg.grove.launcher.core;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * Small JSON-over-HTTP helper. It deliberately knows nothing about accounts or
 * versions, so both the auth layer and the download layer can reuse it.
 */
public final class HttpJson {

    private final HttpClient client;
    private final ObjectMapper mapper;
    private final String userAgent;

    public HttpJson(HttpClient client, ObjectMapper mapper, String userAgent) {
        this.client = Objects.requireNonNull(client, "client");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.userAgent = Objects.requireNonNull(userAgent, "userAgent");
    }

    public static HttpJson create(String userAgent) {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .executor(Executors.newVirtualThreadPerTaskExecutor())
                .build();
        return new HttpJson(client, Json.mapper(), userAgent);
    }

    public <T> T get(URI uri, Class<T> type, String bearer) throws IOException, InterruptedException {
        HttpRequest.Builder builder = base(uri).GET();
        if (bearer != null && !bearer.isBlank()) {
            builder.header("Authorization", "Bearer " + bearer);
        }
        return send(builder.build(), type);
    }

    public String getText(URI uri) throws IOException, InterruptedException {
        HttpRequest request = base(uri).GET().build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        requireSuccess(request, response);
        return response.body();
    }

    public <T> T postJson(URI uri, Object body, Class<T> type, Map<String, String> headers)
            throws IOException, InterruptedException {
        String json = mapper.writeValueAsString(body);
        HttpRequest.Builder builder = base(uri)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        headers.forEach(builder::header);
        return send(builder.build(), type);
    }

    public <T> T postForm(URI uri, Map<String, String> form, Class<T> type)
            throws IOException, InterruptedException {
        HttpRequest request = base(uri)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(encodeForm(form), StandardCharsets.UTF_8))
                .build();
        return send(request, type);
    }

    public void postJsonNoContent(URI uri, Object body, Map<String, String> headers)
            throws IOException, InterruptedException {
        String json = mapper.writeValueAsString(body);
        HttpRequest.Builder builder = base(uri)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        headers.forEach(builder::header);
        sendNoContent(builder.build());
    }

    private <T> T send(HttpRequest request, Class<T> type) throws IOException, InterruptedException {
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        requireSuccess(request, response);
        if (type == Void.class) {
            return null;
        }
        return mapper.readValue(response.body(), type);
    }

    private void sendNoContent(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        requireSuccess(request, response);
    }

    private void requireSuccess(HttpRequest request, HttpResponse<String> response) throws HttpStatusException {
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            throw new HttpStatusException(request.method(), request.uri(), status, response.body(), response.headers());
        }
    }

    private HttpRequest.Builder base(URI uri) {
        return HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", userAgent)
                .header("Accept", "application/json");
    }

    private static String encodeForm(Map<String, String> form) {
        return form.entrySet().stream()
                .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8)
                        + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }
}
