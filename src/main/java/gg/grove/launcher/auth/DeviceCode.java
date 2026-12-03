package gg.grove.launcher.auth;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;

public record DeviceCode(
        String deviceCode,
        String userCode,
        URI verificationUri,
        URI verificationUriComplete,
        Instant expiresAt,
        Duration interval
) {
    /**
     * Microsoft sometimes returns a link that already contains the code. Open
     * that one when it exists, otherwise the player has to type the code.
     */
    public URI bestVerificationUri() {
        return verificationUriComplete != null ? verificationUriComplete : verificationUri;
    }
}
