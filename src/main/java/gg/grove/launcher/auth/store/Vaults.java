package gg.grove.launcher.auth.store;

import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.Json;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Vaults {

    private static final Logger log = LoggerFactory.getLogger(Vaults.class);

    private Vaults() {
    }

    public static SecretStore openSecretStore(AppPaths paths) {
        try {
            return new KeyringSecretStore();
        } catch (SecretStoreException e) {
            log.warn("System keychain is unavailable, falling back to a local key file: {}", e.getMessage());
            return new FileSecretStore(paths.accountsKeyFile());
        }
    }

    public static AccountStore openAccountStore(AppPaths paths) {
        TokenVault vault = new TokenVault(paths.accountsVault(), openSecretStore(paths), Json.mapper());
        return new AccountStore(vault);
    }
}
