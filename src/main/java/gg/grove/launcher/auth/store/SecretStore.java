package gg.grove.launcher.auth.store;

import java.util.Optional;

public interface SecretStore {

    Optional<String> read(String service, String account);

    void write(String service, String account, String secret);

    void delete(String service, String account);
}
