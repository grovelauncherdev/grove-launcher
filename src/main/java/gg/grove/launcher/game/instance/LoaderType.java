package gg.grove.launcher.game.instance;

import java.util.Locale;

public enum LoaderType {
    VANILLA("Vanilla", "vanilla"),
    FABRIC("Fabric", "fabric"),
    QUILT("Quilt", "quilt"),
    FORGE("Forge", "forge"),
    NEOFORGE("NeoForge", "neoforge");

    private final String label;
    private final String id;

    LoaderType(String label, String id) {
        this.label = label;
        this.id = id;
    }

    public String label() {
        return label;
    }

    public String id() {
        return id;
    }

    public boolean isModded() {
        return this != VANILLA;
    }

    public static LoaderType fromId(String id) {
        if (id == null) {
            return VANILLA;
        }
        String normalized = id.toLowerCase(Locale.ROOT);
        for (LoaderType type : values()) {
            if (type.id.equals(normalized)) {
                return type;
            }
        }
        return VANILLA;
    }
}
