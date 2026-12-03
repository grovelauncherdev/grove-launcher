package gg.grove.launcher.game.version;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record VersionMeta(
        String id,
        String type,
        String mainClass,
        String assets,
        AssetIndexRef assetIndex,
        Downloads downloads,
        JavaVersion javaVersion,
        List<Library> libraries,
        Arguments arguments,
        String minecraftArguments,
        Logging logging,
        String inheritsFrom,
        Instant releaseTime,
        Instant time
) {
    public List<Library> librariesOrEmpty() {
        return libraries == null ? List.of() : libraries;
    }

    public String effectiveAssets() {
        if (assets != null && !assets.isBlank()) {
            return assets;
        }
        return assetIndex == null ? null : assetIndex.id();
    }

    public int requiredJavaMajor() {
        return javaVersion == null || javaVersion.majorVersion() == null ? 8 : javaVersion.majorVersion();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AssetIndexRef(String id, String sha1, long size, long totalSize, String url) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Downloads(
            Artifact client,
            Artifact server,
            @JsonProperty("client_mappings") Artifact clientMappings,
            @JsonProperty("server_mappings") Artifact serverMappings
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record JavaVersion(String component, Integer majorVersion) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Arguments(List<Object> game, List<Object> jvm) {
        public List<Object> gameOrEmpty() {
            return game == null ? List.of() : game;
        }

        public List<Object> jvmOrEmpty() {
            return jvm == null ? List.of() : jvm;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Logging(LoggingFile client) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LoggingFile(String argument, Artifact file, String type) {
    }
}
