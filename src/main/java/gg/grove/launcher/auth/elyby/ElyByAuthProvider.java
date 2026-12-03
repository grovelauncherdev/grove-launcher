package gg.grove.launcher.auth.elyby;

import gg.grove.launcher.auth.AccountType;
import gg.grove.launcher.auth.AuthException;
import gg.grove.launcher.auth.AuthProvider;
import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.HttpStatusException;
import gg.grove.launcher.core.Json;
import gg.grove.launcher.core.UuidUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Ely.by uses the official authserver protocol, the same one authlib-injector
 * speaks. The password is used once and cleared; only the access token and the
 * client token are stored.
 */
public final class ElyByAuthProvider implements AuthProvider {

    public static final URI DEFAULT_AUTH_SERVER = URI.create("https://authserver.ely.by/auth/");
    public static final URI DEFAULT_AUTHLIB_API = URI.create("https://authserver.ely.by/api/authlib-injector");

    private static final Logger log = LoggerFactory.getLogger(ElyByAuthProvider.class);

    private final HttpJson http;
    private final URI authServer;
    private final URI authlibApi;
    private final Executor executor;

    public static ElyByAuthProvider production(HttpJson http, Executor executor) {
        return new ElyByAuthProvider(http, DEFAULT_AUTH_SERVER, DEFAULT_AUTHLIB_API, executor);
    }

    public ElyByAuthProvider(HttpJson http, URI authServer, URI authlibApi, Executor executor) {
        this.http = Objects.requireNonNull(http, "http");
        this.authServer = withTrailingSlash(Objects.requireNonNull(authServer, "authServer"));
        this.authlibApi = Objects.requireNonNull(authlibApi, "authlibApi");
        this.executor = Objects.requireNonNull(executor, "executor");
    }

    public CompletableFuture<MinecraftSession> authenticate(String login, char[] password) {
        Objects.requireNonNull(login, "login");
        Objects.requireNonNull(password, "password");
        String clientToken = UUID.randomUUID().toString();

        try {
            return CompletableFuture.supplyAsync(() -> {
                String secret = new String(password);
                try {
                    ElyByDtos.AuthResponse response = http.postJson(
                            authServer.resolve("authenticate"),
                            Map.of(
                                    "username", login,
                                    "password", secret,
                                    "clientToken", clientToken,
                                    "requestUser", true
                            ),
                            ElyByDtos.AuthResponse.class,
                            Map.of()
                    );
                    return toSession(response, null, clientToken);
                } catch (HttpStatusException e) {
                    throw authError(e);
                } catch (IOException e) {
                    throw AuthException.network(e);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw AuthException.cancelled();
                } finally {
                    Arrays.fill(password, '\0');
                }
            }, executor);
        } catch (RuntimeException e) {
            Arrays.fill(password, '\0');
            throw e;
        }
    }

    @Override
    public CompletableFuture<MinecraftSession> refresh(MinecraftSession session) {
        return CompletableFuture.supplyAsync(() -> {
            if (!session.canRefresh()) {
                throw AuthException.expired();
            }
            try {
                ElyByDtos.AuthResponse response = http.postJson(
                        authServer.resolve("refresh"),
                        Map.of(
                                "accessToken", session.accessToken(),
                                "clientToken", session.clientToken()
                        ),
                        ElyByDtos.AuthResponse.class,
                        Map.of()
                );
                return toSession(response, session, session.clientToken());
            } catch (HttpStatusException e) {
                if (e.status() == 400 || e.status() == 401 || e.status() == 403) {
                    throw AuthException.expired();
                }
                if (e.status() == 429) {
                    throw rateLimited();
                }
                if (e.status() >= 500) {
                    throw AuthException.server();
                }
                throw new AuthException(
                        "elyby",
                        "Ely.by не обновил сессию.",
                        "Попробуйте снова через минуту.",
                        e
                );
            } catch (IOException e) {
                throw AuthException.network(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw AuthException.cancelled();
            }
        }, executor);
    }

    @Override
    public CompletableFuture<Boolean> validate(MinecraftSession session) {
        return CompletableFuture.supplyAsync(() -> {
            if (!session.hasAccessToken() || session.clientToken() == null) {
                return false;
            }
            try {
                http.postJsonNoContent(
                        authServer.resolve("validate"),
                        Map.of(
                                "accessToken", session.accessToken(),
                                "clientToken", session.clientToken()
                        ),
                        Map.of()
                );
                return true;
            } catch (HttpStatusException e) {
                if (e.status() == 401 || e.status() == 403) {
                    return false;
                }
                if (e.status() == 429) {
                    throw rateLimited();
                }
                if (e.status() >= 500) {
                    throw AuthException.server();
                }
                throw new AuthException(
                        "elyby",
                        "Ely.by не смог проверить сессию.",
                        "Попробуйте снова через минуту.",
                        e
                );
            } catch (IOException e) {
                throw AuthException.network(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw AuthException.cancelled();
            }
        }, executor);
    }

    @Override
    public CompletableFuture<Void> signOut(MinecraftSession session) {
        return CompletableFuture.runAsync(() -> {
            if (!session.hasAccessToken() || session.clientToken() == null) {
                return;
            }
            try {
                http.postJsonNoContent(
                        authServer.resolve("invalidate"),
                        Map.of(
                                "accessToken", session.accessToken(),
                                "clientToken", session.clientToken()
                        ),
                        Map.of()
                );
            } catch (IOException e) {
                log.debug("Ely.by token invalidation failed", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, executor);
    }

    @Override
    public AccountType type() {
        return AccountType.ELY_BY;
    }

    private MinecraftSession toSession(
            ElyByDtos.AuthResponse response,
            MinecraftSession previous,
            String fallbackClientToken
    ) {
        if (response == null || response.accessToken() == null) {
            throw AuthException.badResponse(null);
        }
        String clientToken = response.clientToken() != null ? response.clientToken() : fallbackClientToken;
        ElyByDtos.Profile profile = response.selectedProfile();

        if (profile == null) {
            if (previous == null) {
                throw new AuthException(
                        "ely_profile",
                        "На аккаунте Ely.by нет игрового профиля.",
                        "Заведите ник на ely.by и вернитесь в лаунчер."
                );
            }
            return previous.withTokens(response.accessToken(), null, clientToken, null);
        }
        if (profile.id() == null || profile.name() == null) {
            throw AuthException.badResponse(null);
        }

        UUID uuid;
        try {
            uuid = UuidUtil.fromUndashed(profile.id());
        } catch (IllegalArgumentException e) {
            throw AuthException.badResponse(e);
        }

        String skinUrl = null;
        String capeUrl = null;
        String model = "classic";
        ElyByDtos.Textures textures = parseTextures(profile.properties());
        if (textures != null && textures.textures() != null) {
            ElyByDtos.Texture skin = textures.textures().skin();
            if (skin != null) {
                skinUrl = https(skin.url());
                if (skin.metadata() != null && "slim".equalsIgnoreCase(skin.metadata().model())) {
                    model = "slim";
                }
            }
            ElyByDtos.Texture cape = textures.textures().cape();
            if (cape != null) {
                capeUrl = https(cape.url());
            }
        }
        if (skinUrl == null) {
            skinUrl = "https://skinsystem.ely.by/skins/"
                    + URLEncoder.encode(profile.name(), StandardCharsets.UTF_8) + ".png";
        }

        return new MinecraftSession(
                AccountType.ELY_BY,
                uuid,
                profile.name(),
                response.accessToken(),
                null,
                clientToken,
                null,
                authlibApi.toString(),
                skinUrl,
                capeUrl,
                model,
                null
        );
    }

    private ElyByDtos.Textures parseTextures(List<ElyByDtos.Property> properties) {
        if (properties == null) {
            return null;
        }
        for (ElyByDtos.Property property : properties) {
            if (!"textures".equals(property.name()) || property.value() == null) {
                continue;
            }
            try {
                byte[] decoded = Base64.getDecoder().decode(property.value());
                return Json.mapper().readValue(decoded, ElyByDtos.Textures.class);
            } catch (IllegalArgumentException | IOException e) {
                log.debug("Ely.by sent an unreadable textures property", e);
                return null;
            }
        }
        return null;
    }

    private AuthException authError(HttpStatusException e) {
        if (e.status() == 429) {
            return rateLimited();
        }
        if (e.status() == 400 || e.status() == 401 || e.status() == 403) {
            return new AuthException(
                    AuthException.BAD_CREDENTIALS,
                    "Ely.by не принял логин или пароль.",
                    "Проверьте раскладку и попробуйте снова. Логин обычно совпадает с почтой.",
                    e
            );
        }
        if (e.status() >= 500) {
            return AuthException.server();
        }
        return new AuthException(
                "elyby",
                "Ely.by не принял вход.",
                "Попробуйте снова через минуту.",
                e
        );
    }

    private static AuthException rateLimited() {
        return new AuthException(
                AuthException.RATE_LIMITED,
                "Слишком много попыток входа.",
                "Подождите минуту и попробуйте снова."
        );
    }

    private static URI withTrailingSlash(URI uri) {
        String value = uri.toString();
        return value.endsWith("/") ? uri : URI.create(value + "/");
    }

    private static String https(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        return url.startsWith("http://") ? "https://" + url.substring("http://".length()) : url;
    }
}
