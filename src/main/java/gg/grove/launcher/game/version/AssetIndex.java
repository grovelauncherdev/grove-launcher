package gg.grove.launcher.game.version;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AssetIndex(
        Map<String, AssetObject> objects,
        boolean virtual,
        @JsonProperty("map_to_resources") boolean mapToResources
) {
    public Map<String, AssetObject> objectsOrEmpty() {
        return objects == null ? Map.of() : objects;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AssetObject(String hash, long size) {
    }
}
