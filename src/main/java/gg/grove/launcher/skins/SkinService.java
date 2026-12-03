package gg.grove.launcher.skins;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.auth.AccountType;
import gg.grove.launcher.auth.AuthException;
import gg.grove.launcher.auth.AuthService;
import gg.grove.launcher.auth.GameProfile;
import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.core.HttpStatusException;
import gg.grove.launcher.core.LauncherException;
import gg.grove.launcher.core.UuidUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;

/**
 * The Minecraft profile skin endpoints. Microsoft hands the launcher a normal
 * Minecraft access token, so the same token that launches the game can upload a
 * skin without opening a browser.
 */
public final class SkinService {

    private static final Logger log = LoggerFactory.getLogger(SkinService.class);
    private static final URI PROFILE = URI.create("https://api.minecraftservices.com/minecraft/profile");
    private static final URI SKINS = URI.create("https://api.minecraftservices.com/minecraft/profile/skins");
    private static final URI ACTIVE_SKIN = URI.create("https://api.minecraftservices.com/minecraft/profile/skins/active");
    private static final int MAX_BYTES = 64 * 1024;

    private final HttpClient client;
    private final ObjectMapper mapper;
    private final AuthService auth;
    private final ExecutorService io;
    private final String userAgent;

    public SkinService(
            HttpClient client,
            ObjectMapper mapper,
            AuthService auth,
            ExecutorService io,
            String userAgent
    ) {
        this.client = client;
        this.mapper = mapper;
        this.auth = auth;
        this.io = io;
        this.userAgent = userAgent;
    }

    public record SkinFile(Path path, byte[] bytes, int width, int height) {
    }

    public static SkinFile inspect(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            throw new LauncherException(
                    LauncherException.BAD_INPUT,
                    "Файл скина не найден.",
                    "Выберите PNG ещё раз."
            );
        }
        try {
            long size = Files.size(path);
            if (size <= 0) {
                throw badFile("Файл скина пустой.");
            }
            if (size > MAX_BYTES) {
                throw badFile("Файл скина больше 64 КБ.");
            }
            byte[] bytes = Files.readAllBytes(path);
            if (bytes.length < 24
                    || bytes[0] != (byte) 0x89 || bytes[1] != 'P' || bytes[2] != 'N' || bytes[3] != 'G'
                    || bytes[4] != 0x0D || bytes[5] != 0x0A || bytes[6] != 0x1A || bytes[7] != 0x0A) {
                throw badFile("Это не PNG.");
            }
            if (bytes[12] != 'I' || bytes[13] != 'H' || bytes[14] != 'D' || bytes[15] != 'R') {
                throw badFile("В PNG нет заголовка IHDR.");
            }
            int width = readInt(bytes, 16);
            int height = readInt(bytes, 20);
            if (width != 64 || (height != 64 && height != 32)) {
                throw badFile("Скин должен быть 64×64 или 64×32 пикселя.");
            }
            return new SkinFile(path, bytes, width, height);
        } catch (LauncherException e) {
            throw e;
        } catch (IOException e) {
            throw new LauncherException(
                    LauncherException.BAD_INPUT,
                    "Не получилось прочитать файл скина.",
                    "Проверьте, что файл не занят другой программой.",
                    e
            );
        }
    }

    public static String dataUrl(SkinFile file) {
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(file.bytes());
    }

    public CompletableFuture<GameProfile> upload(UUID accountId, Path path, String variant) {
        SkinFile skin = inspect(path);
        String model = "slim".equalsIgnoreCase(variant) ? "slim" : "classic";
        return CompletableFuture.supplyAsync(() -> {
            try {
                MinecraftSession session = requireMicrosoft(accountId);
                try {
                    GameProfile profile = sendSkin(session.accessToken(), skin, model);
                    auth.updateProfile(accountId, profile);
                    return profile;
                } catch (HttpStatusException e) {
                    if (e.status() != 401) {
                        throw skinError(e);
                    }
                    MinecraftSession fresh = auth.refresh(accountId).join();
                    GameProfile profile = sendSkin(fresh.accessToken(), skin, model);
                    auth.updateProfile(accountId, profile);
                    return profile;
                }
            } catch (AuthException e) {
                throw e;
            } catch (HttpStatusException e) {
                throw skinError(e);
            } catch (IOException e) {
                throw AuthException.network(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw AuthException.cancelled();
            } catch (RuntimeException e) {
                throw new CompletionException(e);
            }
        }, io);
    }

    public CompletableFuture<GameProfile> clear(UUID accountId) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                MinecraftSession session = requireMicrosoft(accountId);
                try {
                    sendDelete(session.accessToken());
                } catch (HttpStatusException e) {
                    if (e.status() == 401) {
                        MinecraftSession fresh = auth.refresh(accountId).join();
                        sendDelete(fresh.accessToken());
                    } else if (e.status() != 404) {
                        throw skinError(e);
                    }
                }
                MinecraftSession fresh = auth.ensureFresh(accountId).join();
                GameProfile profile = fetchProfile(fresh.accessToken());
                auth.updateProfile(accountId, profile);
                return profile;
            } catch (AuthException e) {
                throw e;
            } catch (HttpStatusException e) {
                throw skinError(e);
            } catch (IOException e) {
                throw AuthException.network(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw AuthException.cancelled();
            } catch (RuntimeException e) {
                throw new CompletionException(e);
            }
        }, io);
    }

    private MinecraftSession requireMicrosoft(UUID accountId) {
        MinecraftSession session = auth.ensureFresh(accountId).join();
        if (session.type() != AccountType.MICROSOFT) {
            throw new AuthException(
                    "skin_account",
                    "Смена скина доступна только для аккаунтов Microsoft.",
                    "Ely.by и офлайн-аккаунты меняют скин на своём сервере."
            );
        }
        if (!session.hasAccessToken()) {
            throw AuthException.expired();
        }
        return session;
    }

    private GameProfile sendSkin(String token, SkinFile skin, String model)
            throws IOException, InterruptedException {
        String boundary = "----GroveSkin" + UUID.randomUUID();
        byte[] body = multipart(boundary, model, skin.bytes());
        HttpRequest request = HttpRequest.newBuilder(SKINS)
                .timeout(Duration.ofSeconds(40))
                .header("Authorization", "Bearer " + token)
                .header("User-Agent", userAgent)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new HttpStatusException("POST", SKINS, response.statusCode(), response.body(), response.headers());
        }
        return parseProfile(response.body());
    }

    private void sendDelete(String token) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(ACTIVE_SKIN)
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token)
                .header("User-Agent", userAgent)
                .DELETE()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new HttpStatusException("DELETE", ACTIVE_SKIN, response.statusCode(), response.body(), response.headers());
        }
    }

    private GameProfile fetchProfile(String token) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(PROFILE)
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token)
                .header("User-Agent", userAgent)
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new HttpStatusException("GET", PROFILE, response.statusCode(), response.body(), response.headers());
        }
        return parseProfile(response.body());
    }

    private GameProfile parseProfile(String body) throws IOException {
        JsonNode root = mapper.readTree(body);
        String id = root.path("id").asText("");
        String name = root.path("name").asText("");
        if (id.isBlank() || name.isBlank()) {
            throw AuthException.badResponse(null);
        }
        UUID uuid;
        try {
            uuid = UuidUtil.fromUndashed(id);
        } catch (IllegalArgumentException e) {
            throw AuthException.badResponse(e);
        }

        String skinUrl = null;
        String model = "classic";
        JsonNode skins = root.path("skins");
        if (skins.isArray()) {
            for (JsonNode skin : skins) {
                if ("ACTIVE".equalsIgnoreCase(skin.path("state").asText())) {
                    skinUrl = https(skin.path("url").asText(null));
                    model = "SLIM".equalsIgnoreCase(skin.path("variant").asText()) ? "slim" : "classic";
                    break;
                }
            }
        }
        String capeUrl = null;
        JsonNode capes = root.path("capes");
        if (capes.isArray()) {
            for (JsonNode cape : capes) {
                if ("ACTIVE".equalsIgnoreCase(cape.path("state").asText())) {
                    capeUrl = https(cape.path("url").asText(null));
                    break;
                }
            }
        }
        return new GameProfile(uuid, name, skinUrl, capeUrl, model);
    }

    static byte[] multipart(String boundary, String model, byte[] png) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(png.length + 512);
        write(out, "--" + boundary + "\r\n");
        write(out, "Content-Disposition: form-data; name=\"variant\"\r\n\r\n");
        write(out, model + "\r\n");
        write(out, "--" + boundary + "\r\n");
        write(out, "Content-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n");
        write(out, "Content-Type: image/png\r\n\r\n");
        out.write(png);
        write(out, "\r\n--" + boundary + "--\r\n");
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String value) throws IOException {
        out.write(value.getBytes(StandardCharsets.UTF_8));
    }

    private static int readInt(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 24)
                | ((bytes[offset + 1] & 0xFF) << 16)
                | ((bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF);
    }

    private static LauncherException badFile(String message) {
        return new LauncherException(
                LauncherException.BAD_INPUT,
                message,
                "Нужен PNG 64×64 или 64×32, не больше 64 КБ."
        );
    }

    private static AuthException skinError(HttpStatusException e) {
        return switch (e.status()) {
            case 400 -> new AuthException(
                    "skin_file",
                    "Microsoft не принял файл скина.",
                    "Проверьте размер и формат PNG, затем попробуйте снова.",
                    e
            );
            case 401, 403 -> new AuthException(
                    "skin_forbidden",
                    "Microsoft не разрешил изменить скин.",
                    "Проверьте, что вошли в аккаунт с купленным Minecraft, и попробуйте снова.",
                    e
            );
            case 404 -> new AuthException(
                    "skin_profile",
                    "Профиль Minecraft не найден.",
                    "Войдите в аккаунт заново.",
                    e
            );
            case 429 -> new AuthException(
                    AuthException.RATE_LIMITED,
                    "Слишком много смен скина.",
                    "Подождите минуту и попробуйте снова.",
                    e
            );
            default -> e.status() >= 500
                    ? AuthException.server()
                    : new AuthException(
                            "skin",
                            "Не получилось изменить скин.",
                            "Попробуйте снова через минуту.",
                            e
                    );
        };
    }

    private static String https(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        return url.startsWith("http://") ? "https://" + url.substring("http://".length()) : url;
    }
}
