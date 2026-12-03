package gg.grove.launcher.game.version;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record Artifact(
        String id,
        String path,
        String sha1,
        long size,
        String url
) {
    public boolean hasUrl() {
        return url != null && !url.isBlank();
    }
}
