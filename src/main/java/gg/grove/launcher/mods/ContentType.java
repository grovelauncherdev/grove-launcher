package gg.grove.launcher.mods;

import gg.grove.launcher.game.instance.Instance;

import java.nio.file.Path;
import java.util.Locale;

/**
 * The kinds of content Modrinth can install into an instance. Mods need a
 * loader and live in {@code mods}; everything else has its own folder and is
 * compatible with vanilla.
 */
public enum ContentType {
    MOD("mod", "mods", "Моды", "мод", "мода", true, ".jar"),
    RESOURCE_PACK("resourcepack", "resourcepacks", "Ресурспаки", "ресурспак", "ресурспака", false, ".zip"),
    SHADER("shader", "shaderpacks", "Шейдеры", "шейдер", "шейдера", false, ".zip"),
    DATAPACK("datapack", "datapacks", "Датапаки", "датапак", "датапака", false, ".zip");

    private final String id;
    private final String folder;
    private final String label;
    private final String singular;
    private final String genitive;
    private final boolean needsLoader;
    private final String extension;

    ContentType(
            String id,
            String folder,
            String label,
            String singular,
            String genitive,
            boolean needsLoader,
            String extension
    ) {
        this.id = id;
        this.folder = folder;
        this.label = label;
        this.singular = singular;
        this.genitive = genitive;
        this.needsLoader = needsLoader;
        this.extension = extension;
    }

    public String id() {
        return id;
    }

    public String folder() {
        return folder;
    }

    public String label() {
        return label;
    }

    public String singular() {
        return singular;
    }

    public String genitive() {
        return genitive;
    }

    public boolean needsLoader() {
        return needsLoader;
    }

    public String extension() {
        return extension;
    }

    public boolean accepts(String fileName) {
        if (fileName == null) {
            return false;
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".disabled")) {
            lower = lower.substring(0, lower.length() - ".disabled".length());
        }
        return lower.endsWith(extension);
    }

    public Path directory(Instance instance, Path instancesRoot) {
        return instance.gameDir(instancesRoot).resolve(folder);
    }

    public static ContentType fromId(String value) {
        if (value == null || value.isBlank()) {
            return MOD;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT)
                .replace('-', '_');
        return switch (normalized) {
            case "resourcepack", "resource_pack", "resourcepacks" -> RESOURCE_PACK;
            case "shader", "shaders", "shaderpack", "shaderpacks" -> SHADER;
            case "datapack", "datapacks", "data_pack" -> DATAPACK;
            default -> MOD;
        };
    }

    public static ContentType fromProjectType(String value) {
        return fromId(value);
    }
}
