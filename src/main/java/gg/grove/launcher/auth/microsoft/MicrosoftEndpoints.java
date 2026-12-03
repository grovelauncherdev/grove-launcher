package gg.grove.launcher.auth.microsoft;

import java.net.URI;

/**
 * Microsoft has two device-code flavours. The classic Live client id still
 * works with the legacy endpoints, while a custom Azure application has to use
 * the v2 consumer endpoints. The two flows differ in the scope, the extra
 * response_type field and the "d=" prefix on the Xbox RpsTicket.
 */
public record MicrosoftEndpoints(
        URI deviceCode,
        URI token,
        URI xboxLive,
        URI xsts,
        URI minecraftLogin,
        URI minecraftProfile,
        Flow flow
) {
    public enum Flow {
        LEGACY_LIVE,
        MODERN_V2
    }

    public static final String LEGACY_CLIENT_ID = "00000000402b5328";
    public static final String LEGACY_SCOPE = "service::user.auth.xboxlive.com::MBI_SSL";
    public static final String MODERN_SCOPE = "XboxLive.signin offline_access";

    public MicrosoftEndpoints(
            URI deviceCode,
            URI token,
            URI xboxLive,
            URI xsts,
            URI minecraftLogin,
            URI minecraftProfile
    ) {
        this(deviceCode, token, xboxLive, xsts, minecraftLogin, minecraftProfile, Flow.MODERN_V2);
    }

    /**
     * The default Grove client id is the classic Xbox Live one. Custom Azure
     * applications need the v2 flow instead.
     */
    public static MicrosoftEndpoints production(String clientId) {
        if (clientId == null || clientId.isBlank() || LEGACY_CLIENT_ID.equals(clientId)) {
            return legacy();
        }
        return modern();
    }

    public static MicrosoftEndpoints legacy() {
        return new MicrosoftEndpoints(
                URI.create("https://login.live.com/oauth20_connect.srf"),
                URI.create("https://login.live.com/oauth20_token.srf"),
                URI.create("https://user.auth.xboxlive.com/user/authenticate"),
                URI.create("https://xsts.auth.xboxlive.com/xsts/authorize"),
                URI.create("https://api.minecraftservices.com/authentication/login_with_xbox"),
                URI.create("https://api.minecraftservices.com/minecraft/profile"),
                Flow.LEGACY_LIVE
        );
    }

    public static MicrosoftEndpoints modern() {
        return new MicrosoftEndpoints(
                URI.create("https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"),
                URI.create("https://login.microsoftonline.com/consumers/oauth2/v2.0/token"),
                URI.create("https://user.auth.xboxlive.com/user/authenticate"),
                URI.create("https://xsts.auth.xboxlive.com/xsts/authorize"),
                URI.create("https://api.minecraftservices.com/authentication/login_with_xbox"),
                URI.create("https://api.minecraftservices.com/minecraft/profile"),
                Flow.MODERN_V2
        );
    }

    public String scope() {
        return flow == Flow.LEGACY_LIVE ? LEGACY_SCOPE : MODERN_SCOPE;
    }

    public boolean prefixRpsTicket() {
        return flow == Flow.MODERN_V2;
    }
}
