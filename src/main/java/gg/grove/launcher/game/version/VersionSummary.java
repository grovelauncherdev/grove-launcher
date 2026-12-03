package gg.grove.launcher.game.version;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record VersionSummary(
        String id,
        String type,
        String url,
        Instant time,
        Instant releaseTime,
        String sha1,
        Integer complianceLevel
) {
    public boolean isRelease() {
        return "release".equals(type);
    }
}
