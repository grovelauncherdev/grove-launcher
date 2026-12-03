package gg.grove.launcher.auth.microsoft;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

final class MicrosoftDtos {

    private MicrosoftDtos() {
    }

    record DeviceCodeResponse(
            @JsonProperty("device_code") String deviceCode,
            @JsonProperty("user_code") String userCode,
            @JsonProperty("verification_uri") String verificationUri,
            @JsonProperty("verification_uri_complete") String verificationUriComplete,
            @JsonProperty("expires_in") long expiresIn,
            @JsonProperty("interval") long interval
    ) {
    }

    record MsTokens(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("refresh_token") String refreshToken,
            @JsonProperty("expires_in") long expiresIn,
            @JsonProperty("token_type") String tokenType,
            @JsonProperty("scope") String scope
    ) {
    }

    record XboxToken(
            @JsonProperty("Token") String token,
            @JsonProperty("DisplayClaims") DisplayClaims displayClaims
    ) {
    }

    record DisplayClaims(@JsonProperty("xui") List<Xui> xui) {
    }

    record Xui(@JsonProperty("uhs") String uhs) {
    }

    record MinecraftLogin(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("expires_in") long expiresIn
    ) {
    }

    record ProfileResponse(
            @JsonProperty("id") String id,
            @JsonProperty("name") String name,
            @JsonProperty("skins") List<Skin> skins,
            @JsonProperty("capes") List<Cape> capes
    ) {
    }

    record Skin(String id, String state, String url, String variant) {
    }

    record Cape(String id, String state, String url, String alias) {
    }
}
