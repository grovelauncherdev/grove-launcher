package gg.grove.launcher.auth;

import java.util.concurrent.CompletableFuture;

public interface AuthProvider {

    AccountType type();

    CompletableFuture<MinecraftSession> refresh(MinecraftSession session);

    /**
     * Returns false only when the server says the token is no longer valid.
     * Network trouble throws {@link AuthException#network(Throwable)} instead of
     * forcing a fresh sign-in.
     */
    CompletableFuture<Boolean> validate(MinecraftSession session);

    default CompletableFuture<Void> signOut(MinecraftSession session) {
        return CompletableFuture.completedFuture(null);
    }
}
