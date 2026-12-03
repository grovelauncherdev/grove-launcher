package gg.grove.launcher.auth;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The signed-in identity and the tokens needed to launch the game. This type is
 * internal: the JS bridge only ever receives {@link AccountView}.
 */
public record MinecraftSession(
        AccountType type,
        UUID uuid,
        String username,
        String accessToken,
        String refreshToken,
        String clientToken,
        Instant accessTokenExpiresAt,
        String authServer,
        String skinUrl,
        String capeUrl,
        String skinModel,
        String xuid
) {
    public MinecraftSession {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(uuid, "uuid");
        username = username == null ? "" : username;
        accessToken = accessToken == null ? "" : accessToken;
        skinModel = "slim".equalsIgnoreCase(skinModel) ? "slim" : "classic";
    }

    @JsonIgnore
    public boolean hasAccessToken() {
        return !accessToken.isBlank();
    }

    @JsonIgnore
    public boolean canRefresh() {
        return switch (type) {
            case MICROSOFT -> refreshToken != null && !refreshToken.isBlank();
            case ELY_BY -> hasAccessToken() && clientToken != null && !clientToken.isBlank();
            case OFFLINE -> false;
        };
    }

    @JsonIgnore
    public boolean isOffline() {
        return type == AccountType.OFFLINE;
    }

    @JsonIgnore
    public boolean accessTokenExpiresSoon(Clock clock, Duration margin) {
        return accessTokenExpiresAt != null
                && !Instant.now(clock).plus(margin).isBefore(accessTokenExpiresAt);
    }

    public MinecraftSession withTokens(String accessToken, String refreshToken, String clientToken, Instant expiresAt) {
        return new MinecraftSession(
                type, uuid, username, accessToken, refreshToken, clientToken, expiresAt,
                authServer, skinUrl, capeUrl, skinModel, xuid
        );
    }

    public MinecraftSession withProfile(GameProfile profile) {
        return new MinecraftSession(
                type, profile.id(), profile.name(), accessToken, refreshToken, clientToken,
                accessTokenExpiresAt, authServer, profile.skinUrl(), profile.capeUrl(),
                profile.skinModel(), xuid
        );
    }

    @Override
    public String toString() {
        return "MinecraftSession["
                + "type=" + type
                + ", uuid=" + uuid
                + ", username='" + username + '\''
                + ", accessToken=***"
                + ", refreshToken=***"
                + ", clientToken=***"
                + ", accessTokenExpiresAt=" + accessTokenExpiresAt
                + ", authServer='" + authServer + '\''
                + ", skinModel='" + skinModel + '\''
                + ", xuid='" + xuid + '\''
                + ']';
    }
}
