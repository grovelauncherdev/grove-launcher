package gg.grove.launcher.game.version;

import java.util.Objects;

/**
 * A maven coordinate as it appears in Minecraft metadata, for example
 * {@code org.lwjgl:lwjgl:3.3.3:natives-windows@jar}.
 */
public record MavenPath(
        String group,
        String artifact,
        String version,
        String classifier,
        String extension
) {
    public MavenPath {
        Objects.requireNonNull(group, "group");
        Objects.requireNonNull(artifact, "artifact");
        Objects.requireNonNull(version, "version");
        extension = extension == null || extension.isBlank() ? "jar" : extension;
    }

    public static MavenPath parse(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Empty maven coordinate");
        }
        String coordinate = value.trim();
        String extension = "jar";
        int at = coordinate.indexOf('@');
        if (at >= 0) {
            extension = coordinate.substring(at + 1);
            coordinate = coordinate.substring(0, at);
        }
        String[] parts = coordinate.split(":");
        if (parts.length < 3) {
            throw new IllegalArgumentException("Not a maven coordinate: " + value);
        }
        String classifier = parts.length >= 4 && !parts[3].isBlank() ? parts[3] : null;
        return new MavenPath(parts[0], parts[1], parts[2], classifier, extension);
    }

    public String path() {
        String fileName = artifact + "-" + version
                + (classifier == null ? "" : "-" + classifier)
                + "." + extension;
        return group.replace('.', '/') + "/" + artifact + "/" + version + "/" + fileName;
    }

    public String moduleKey() {
        return group + ":" + artifact;
    }

    public String key() {
        return group + ":" + artifact + (classifier == null ? "" : ":" + classifier);
    }
}
