package gg.grove.launcher.auth.elyby;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

final class ElyByDtos {

    private ElyByDtos() {
    }

    record AuthResponse(
            String accessToken,
            String clientToken,
            Profile selectedProfile,
            List<Profile> availableProfiles,
            User user
    ) {
    }

    record Profile(String id, String name, List<Property> properties) {
    }

    record Property(String name, String value, String signature) {
    }

    record User(String id, String username, List<Property> properties) {
    }

    record Textures(TextureMap textures) {
    }

    record TextureMap(
            @JsonProperty("SKIN") Texture skin,
            @JsonProperty("CAPE") Texture cape
    ) {
    }

    record Texture(String url, Metadata metadata) {
    }

    record Metadata(String model) {
    }
}
