package gg.grove.launcher.auth;

import java.time.Instant;
import java.util.UUID;

/**
 * A safe snapshot for the UI. No access token or refresh token crosses the JS
 * bridge.
 */
public record AccountView(
        AccountType type,
        UUID uuid,
        String username,
        String skinUrl,
        String capeUrl,
        String skinModel,
        boolean active
) {
    public static AccountView of(MinecraftSession session, boolean active) {
        return new AccountView(
                session.type(),
                session.uuid(),
                session.username(),
                session.skinUrl(),
                session.capeUrl(),
                session.skinModel(),
                active
        );
    }
}
