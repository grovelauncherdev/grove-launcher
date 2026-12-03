package gg.grove.launcher.game.version;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record VersionManifest(
        Latest latest,
        List<VersionSummary> versions
) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Latest(String release, String snapshot) {
    }
}
