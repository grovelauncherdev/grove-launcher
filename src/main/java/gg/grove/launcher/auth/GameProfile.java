package gg.grove.launcher.auth;

import java.util.Objects;

public record GameProfile(
        java.util.UUID id,
        String name,
        String skinUrl,
        String capeUrl,
        String skinModel
) {
    public GameProfile {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        skinModel = "slim".equalsIgnoreCase(skinModel) ? "slim" : "classic";
    }
}
