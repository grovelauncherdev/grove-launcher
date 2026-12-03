package gg.grove.launcher.auth.microsoft;

import com.fasterxml.jackson.databind.JsonNode;
import gg.grove.launcher.auth.AccountType;
import gg.grove.launcher.auth.AuthException;
import gg.grove.launcher.auth.AuthProvider;
import gg.grove.launcher.auth.DeviceCode;
import gg.grove.launcher.auth.GameProfile;
import gg.grove.launcher.auth.MinecraftSession;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.HttpStatusException;
import gg.grove.launcher.core.Json;
import gg.grove.launcher.core.Sleeper;
import gg.grove.launcher.core.UuidUtil;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Microsoft sign-in, from the device code to a Minecraft profile.
 *
 * Flow: device code -> Microsoft token -> Xbox Live -> XSTS -> Minecraft
 * access token -> profile. The refresh token is rotated by Microsoft, so it is
 * replaced on every refresh.
 */
public final class MicrosoftAuthProvider implements AuthProvider {

    private final HttpJson http;
    private final String clientId;
    private final MicrosoftEndpoints endpoints;
    private final Executor executor;
    private final Clock clock;
    private final Sleeper sleeper;

    public static MicrosoftAuthProvider production(HttpJson http, String clientId, Executor executor) {
        return new MicrosoftAuthProvider(
                http,
                clientId,
                MicrosoftEndpoints.production(clientId),
                executor,
                Clock.systemUTC(),
                Sleeper.real()
        );
    }

    public MicrosoftAuthProvider(
            HttpJson http,
            String clientId,
            MicrosoftEndpoints endpoints,
            Executor executor,
            Clock clock,
            Sleeper sleeper
    ) {
        this.http = Objects.requireNonNull(http, "http");
        this.clientId = Objects.requireNonNull(clientId, "clientId");
        this.endpoints = Objects.requireNonNull(endpoints, "endpoints");
        this.executor = Objects.requireNonNull(executor, "executor");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
    }

    public CompletableFuture<DeviceCode> requestDeviceCode() {
        return CompletableFuture.supplyAsync(() -> {
            try {
                Map<String, String> form = new java.util.LinkedHashMap<>();
                form.put("client_id", clientId);
                form.put("scope", endpoints.scope());
                if (endpoints.flow() == MicrosoftEndpoints.Flow.LEGACY_LIVE) {
                    form.put("response_type", "device_code");
                }
                MicrosoftDtos.DeviceCodeResponse response = http.postForm(
                        endpoints.deviceCode(),
                        form,
                        MicrosoftDtos.DeviceCodeResponse.class
                );
                if (response.deviceCode() == null || response.userCode() == null || response.verificationUri() == null) {
                    throw AuthException.badResponse(null);
                }
                Duration interval = Duration.ofSeconds(Math.max(1, response.interval()));
                return new DeviceCode(
                        response.deviceCode(),
                        response.userCode(),
                        uri(response.verificationUri()),
                        uri(response.verificationUriComplete()),
                        Instant.now(clock).plusSeconds(Math.max(1, response.expiresIn())),
                        interval
                );
            } catch (HttpStatusException e) {
                throw tokenError(e, "Microsoft не выдал код для входа.");
            } catch (IOException e) {
                throw AuthException.network(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw AuthException.cancelled();
            }
        }, executor);
    }

    public CompletableFuture<MinecraftSession> awaitSignIn(DeviceCode code) {
        return CompletableFuture.supplyAsync(() -> exchange(poll(code), null), executor);
    }

    private MicrosoftDtos.MsTokens poll(DeviceCode code) {
        Duration interval = code.interval();
        while (true) {
            if (!Instant.now(clock).isBefore(code.expiresAt())) {
                throw AuthException.expired();
            }
            try {
                return http.postForm(
                        endpoints.token(),
                        Map.of(
                                "grant_type", "urn:ietf:params:oauth:grant-type:device_code",
                                "client_id", clientId,
                                "device_code", code.deviceCode()
                        ),
                        MicrosoftDtos.MsTokens.class
                );
            } catch (HttpStatusException e) {
                String error = oauthError(e);
                switch (error) {
                    case "authorization_pending" -> {
                        // The player has not finished in the browser yet.
                    }
                    case "slow_down" -> interval = interval.plusSeconds(5);
                    case "expired_token", "bad_verification_code" -> throw AuthException.expired();
                    case "authorization_declined", "access_denied" -> throw AuthException.cancelled();
                    default -> throw tokenError(e, "Microsoft не пустил в аккаунт.");
                }
            } catch (IOException e) {
                throw AuthException.network(e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw AuthException.cancelled();
            }

            try {
                sleeper.sleep(interval);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw AuthException.cancelled();
            }
        }
    }

    private MinecraftSession exchange(MicrosoftDtos.MsTokens tokens, String previousRefreshToken) {
        if (tokens == null || tokens.accessToken() == null) {
            throw AuthException.badResponse(null);
        }
        try {
            MicrosoftDtos.XboxToken xbox = http.postJson(
                    endpoints.xboxLive(),
                    Map.of(
                            "Properties", Map.of(
                                    "AuthMethod", "RPS",
                                    "SiteName", "user.auth.xboxlive.com",
                                    "RpsTicket", endpoints.prefixRpsTicket()
                                            ? "d=" + tokens.accessToken()
                                            : tokens.accessToken()
                            ),
                            "RelyingParty", "http://auth.xboxlive.com",
                            "TokenType", "JWT"
                    ),
                    MicrosoftDtos.XboxToken.class,
                    Map.of()
            );
            String userHash = userHash(xbox);
            String xboxToken = requireToken(xbox);

            MicrosoftDtos.XboxToken xsts = http.postJson(
                    endpoints.xsts(),
                    Map.of(
                            "Properties", Map.of(
                                    "SandboxId", "RETAIL",
                                    "UserTokens", List.of(xboxToken)
                            ),
                            "RelyingParty", "rp://api.minecraftservices.com/",
                            "TokenType", "JWT"
                    ),
                    MicrosoftDtos.XboxToken.class,
                    Map.of()
            );
            String xstsToken = requireToken(xsts);

            MicrosoftDtos.MinecraftLogin login = http.postJson(
                    endpoints.minecraftLogin(),
                    Map.of("identityToken", "XBL3.0 x=" + userHash + ";" + xstsToken),
                    MicrosoftDtos.MinecraftLogin.class,
                    Map.of()
            );
            if (login.accessToken() == null) {
                throw AuthException.badResponse(null);
            }

            MicrosoftDtos.ProfileResponse response = http.get(
                    endpoints.minecraftProfile(),
                    MicrosoftDtos.ProfileResponse.class,
                    login.accessToken()
            );
            GameProfile profile = toProfile(response);

            String refreshToken = tokens.refreshToken() != null ? tokens.refreshToken() : previousRefreshToken;
            Instant expiresAt = login.expiresIn() > 0
                    ? Instant.now(clock).plusSeconds(login.expiresIn())
                    : null;

            return new MinecraftSession(
                    AccountType.MICROSOFT,
                    profile.id(),
                    profile.name(),
                    login.accessToken(),
                    refreshToken,
                    null,
                    expiresAt,
                    null,
                    profile.skinUrl(),
                    profile.capeUrl(),
                    profile.skinModel(),
                    userHash
            );
        } catch (HttpStatusException e) {
            if (e.status() == 401 && e.header("XErr") != null) {
                throw xboxError(e);
            }
            if (e.status() == 404) {
                throw new AuthException(
                        "no_minecraft",
                        "В этом аккаунте нет Minecraft: Java Edition.",
                        "Проверьте, что вошли в тот аккаунт, где куплена игра."
                );
            }
            if (e.status() == 429) {
                throw rateLimited();
            }
            if (e.status() >= 500) {
                throw AuthException.server();
            }
            throw new AuthException(
                    "microsoft",
                    "Microsoft не пустил в игру.",
                    "Попробуйте снова через минуту.",
                    e
            );
        } catch (IOException e) {
            throw AuthException.network(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw AuthException.cancelled();
        }
    }

    @Override
    public CompletableFuture<MinecraftSession> refresh(MinecraftSession session) {
        return CompletableFuture.supplyAsync(() -> {
            if (!session.canRefresh()) {
                throw AuthException.expired();
            }
            try {
                MicrosoftDtos.MsTokens tokens = http.postForm(
                        endpoints.token(),
                        Map.of(
                                "grant_type", "refresh_token",
                                "client_id", clientId,
                                "refresh_token", session.refreshToken(),
                                "scope", endpoints.scope()
                        ),
                        MicrosoftDtos.MsTokens.class
                );
                return exchange(tokens, session.refreshToken());
            } catch (HttpStatusException e) {
                String error = oauthError(e);
                if ("invalid_grant".equals(error) || e.status() == 401) {
                    throw AuthException.expired();
                }
                throw tokenError(e, "Не удалось обновить сессию Microsoft.");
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
            if (!session.hasAccessToken()) {
                return false;
            }
            try {
                http.get(endpoints.minecraftProfile(), MicrosoftDtos.ProfileResponse.class, session.accessToken());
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
                        "microsoft",
                        "Не удалось проверить сессию Microsoft.",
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
    public AccountType type() {
        return AccountType.MICROSOFT;
    }

    private GameProfile toProfile(MicrosoftDtos.ProfileResponse response) {
        if (response == null || response.id() == null || response.name() == null) {
            throw AuthException.badResponse(null);
        }
        UUID id;
        try {
            id = UuidUtil.fromUndashed(response.id());
        } catch (IllegalArgumentException e) {
            throw AuthException.badResponse(e);
        }

        String skinUrl = null;
        String capeUrl = null;
        String model = "classic";

        if (response.skins() != null) {
            for (MicrosoftDtos.Skin skin : response.skins()) {
                if ("ACTIVE".equalsIgnoreCase(skin.state())) {
                    skinUrl = https(skin.url());
                    model = "SLIM".equalsIgnoreCase(skin.variant()) ? "slim" : "classic";
                    break;
                }
            }
        }
        if (response.capes() != null) {
            for (MicrosoftDtos.Cape cape : response.capes()) {
                if ("ACTIVE".equalsIgnoreCase(cape.state())) {
                    capeUrl = https(cape.url());
                    break;
                }
            }
        }
        return new GameProfile(id, response.name(), skinUrl, capeUrl, model);
    }

    private AuthException tokenError(HttpStatusException e, String fallback) {
        String error = oauthError(e);
        return switch (error) {
            case "invalid_grant" -> AuthException.expired();
            case "invalid_client", "unauthorized_client" -> new AuthException(
                    "config",
                    "Лаунчер не смог представиться Microsoft.",
                    "Обновите лаунчер. Если ошибка останется, напишите нам.",
                    e
            );
            case "temporarily_unavailable", "server_error" -> AuthException.server();
            case "invalid_request" -> AuthException.badResponse(e);
            default -> {
                if (e.status() == 429) {
                    yield rateLimited();
                }
                if (e.status() >= 500) {
                    yield AuthException.server();
                }
                yield new AuthException("microsoft", fallback, "Попробуйте снова через минуту.", e);
            }
        };
    }

    private AuthException xboxError(HttpStatusException e) {
        String code = e.header("XErr");
        return switch (code == null ? "" : code) {
            case "2148916233" -> new AuthException(
                    "xbox_profile",
                    "У аккаунта нет профиля Xbox.",
                    "Создайте его на xbox.com и вернитесь сюда."
            );
            case "2148916235" -> new AuthException(
                    "xbox_region",
                    "Xbox Live не работает в вашем регионе.",
                    "Вход в Minecraft из этого региона недоступен."
            );
            case "2148916236", "2148916237" -> new AuthException(
                    "xbox_age",
                    "Xbox Live просит подтвердить возраст.",
                    "Зайдите на xbox.com, подтвердите данные и попробуйте снова."
            );
            case "2148916238" -> new AuthException(
                    "xbox_child",
                    "Аккаунт принадлежит ребёнку.",
                    "Попросите организатора семейной группы разрешить вход."
            );
            case "2148916227" -> new AuthException(
                    "xbox_banned",
                    "Xbox Live заблокировал этот аккаунт.",
                    "Подробности можно посмотреть на enforcement.xbox.com."
            );
            default -> new AuthException(
                    "xbox",
                    "Xbox Live не пустил в аккаунт.",
                    "Попробуйте снова. Если не поможет, проверьте состояние аккаунта на xbox.com.",
                    e
            );
        };
    }

    private static AuthException rateLimited() {
        return new AuthException(
                AuthException.RATE_LIMITED,
                "Слишком много попыток входа.",
                "Подождите минуту и попробуйте снова."
        );
    }

    private static String requireToken(MicrosoftDtos.XboxToken token) {
        if (token == null || token.token() == null || token.token().isBlank()) {
            throw AuthException.badResponse(null);
        }
        return token.token();
    }

    private static String userHash(MicrosoftDtos.XboxToken token) {
        if (token == null
                || token.displayClaims() == null
                || token.displayClaims().xui() == null
                || token.displayClaims().xui().isEmpty()
                || token.displayClaims().xui().get(0).uhs() == null) {
            throw AuthException.badResponse(null);
        }
        return token.displayClaims().xui().get(0).uhs();
    }

    private String oauthError(HttpStatusException e) {
        if (e.body().isBlank()) {
            return "";
        }
        try {
            JsonNode node = Json.mapper().readTree(e.body());
            return node.path("error").asText("");
        } catch (IOException ignored) {
            return "";
        }
    }

    private static URI uri(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return URI.create(value);
        } catch (IllegalArgumentException e) {
            throw AuthException.badResponse(e);
        }
    }

    private static String https(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        return url.startsWith("http://") ? "https://" + url.substring("http://".length()) : url;
    }
}
