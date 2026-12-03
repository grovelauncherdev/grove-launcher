package gg.grove.launcher.core;

import java.util.UUID;

public final class UuidUtil {

    private UuidUtil() {
    }

    /**
     * Minecraft returns profile ids without dashes. Accept both forms so the
     * same helper works for Mojang and Ely.by.
     */
    public static UUID fromUndashed(String value) {
        if (value == null) {
            throw new IllegalArgumentException("uuid is null");
        }
        String hex = value.replace("-", "").trim();
        if (hex.length() != 32) {
            throw new IllegalArgumentException("uuid must have 32 hex characters");
        }
        return new UUID(
                Long.parseUnsignedLong(hex.substring(0, 16), 16),
                Long.parseUnsignedLong(hex.substring(16), 16)
        );
    }

    public static String undashed(UUID uuid) {
        return uuid.toString().replace("-", "");
    }
}
