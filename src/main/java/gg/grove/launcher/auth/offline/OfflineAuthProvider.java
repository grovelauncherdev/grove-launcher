package gg.grove.launcher.auth.offline;

import gg.grove.launcher.auth.AccountType;
import gg.grove.launcher.auth.AuthException;
import gg.grove.launcher.auth.AuthProvider;
import gg.grove.launcher.auth.MinecraftSession;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/**
 * Offline mode still needs a stable identity. Minecraft uses a version 3 UUID
 * derived from "OfflinePlayer:<name>", and so do we.
 */
public final class OfflineAuthProvider implements AuthProvider {

    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_]{3,16}");

    public MinecraftSession signIn(String username) {
        String name = username == null ? "" : username.trim();
        if (!USERNAME.matcher(name).matches()) {
            throw new AuthException(
                    "username_invalid",
                    "Такой ник не подойдёт.",
                    "Нужно от 3 до 16 символов: латинские буквы, цифры и подчёркивание."
            );
        }
        UUID uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        return new MinecraftSession(
                AccountType.OFFLINE,
                uuid,
                name,
                "",
                null,
                null,
                null,
                null,
                null,
                null,
                "classic",
                null
        );
    }

    @Override
    public AccountType type() {
        return AccountType.OFFLINE;
    }

    @Override
    public CompletableFuture<MinecraftSession> refresh(MinecraftSession session) {
        return CompletableFuture.completedFuture(session);
    }

    @Override
    public CompletableFuture<Boolean> validate(MinecraftSession session) {
        return CompletableFuture.completedFuture(true);
    }
}
