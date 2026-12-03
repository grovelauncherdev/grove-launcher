package gg.grove.launcher.auth.store;

import gg.grove.launcher.auth.MinecraftSession;

import java.util.List;
import java.util.UUID;

public record AccountVault(
        List<MinecraftSession> accounts,
        UUID activeAccountId
) {
    public AccountVault {
        accounts = accounts == null ? List.of() : List.copyOf(accounts);
    }

    public static AccountVault empty() {
        return new AccountVault(List.of(), null);
    }
}
