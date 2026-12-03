package gg.grove.launcher.auth;

import gg.grove.launcher.auth.elyby.ElyByAuthProvider;
import gg.grove.launcher.auth.microsoft.MicrosoftAuthProvider;
import gg.grove.launcher.auth.offline.OfflineAuthProvider;
import gg.grove.launcher.auth.store.AccountStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The single entry point for accounts. The UI talks to this class, never to a
 * provider directly. The executor is owned by the service and closed with it.
 */
public final class AuthService implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final Duration REFRESH_MARGIN = Duration.ofMinutes(5);

    private final AccountStore store;
    private final MicrosoftAuthProvider microsoft;
    private final ElyByAuthProvider elyBy;
    private final OfflineAuthProvider offline;
    private final ExecutorService io;
    private final Clock clock;

    public AuthService(
            AccountStore store,
            MicrosoftAuthProvider microsoft,
            ElyByAuthProvider elyBy,
            OfflineAuthProvider offline,
            ExecutorService io,
            Clock clock
    ) {
        this.store = Objects.requireNonNull(store, "store");
        this.microsoft = Objects.requireNonNull(microsoft, "microsoft");
        this.elyBy = Objects.requireNonNull(elyBy, "elyBy");
        this.offline = Objects.requireNonNull(offline, "offline");
        this.io = Objects.requireNonNull(io, "io");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public List<MinecraftSession> accounts() {
        return store.accounts();
    }

    public List<AccountView> accountViews() {
        UUID activeId = store.active().map(MinecraftSession::uuid).orElse(null);
        return store.accounts().stream()
                .map(session -> AccountView.of(session, session.uuid().equals(activeId)))
                .toList();
    }

    public Optional<MinecraftSession> activeAccount() {
        return store.active();
    }

    public Optional<MinecraftSession> find(UUID accountId) {
        return store.find(accountId);
    }

    public CompletableFuture<MinecraftSession> signInMicrosoft(Consumer<DeviceCode> onDeviceCode) {
        Objects.requireNonNull(onDeviceCode, "onDeviceCode");
        return microsoft.requestDeviceCode()
                .thenCompose(code -> {
                    try {
                        onDeviceCode.accept(code);
                    } catch (RuntimeException e) {
                        log.warn("The device code listener failed, sign-in continues", e);
                    }
                    return microsoft.awaitSignIn(code);
                })
                .thenApply(session -> store.upsert(session, true));
    }

    public CompletableFuture<MinecraftSession> signInElyBy(String login, char[] password) {
        if (login == null || login.isBlank() || password == null) {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
            throw new AuthException(
                    "ely_login",
                    "Введите логин Ely.by.",
                    "Это почта или ник, указанные при регистрации."
            );
        }
        return elyBy.authenticate(login.trim(), password)
                .thenApply(session -> store.upsert(session, true));
    }

    public MinecraftSession signInOffline(String username) {
        return store.upsert(offline.signIn(username), true);
    }

    /**
     * Checks the stored token and renews it when needed. Offline accounts are
     * returned untouched.
     */
    public CompletableFuture<MinecraftSession> ensureFresh(UUID accountId) {
        MinecraftSession session = store.find(accountId).orElseThrow(AuthService::notFound);
        if (session.isOffline()) {
            return CompletableFuture.completedFuture(session);
        }

        AuthProvider provider = providerFor(session);
        CompletableFuture<MinecraftSession> step;
        if (session.type() == AccountType.MICROSOFT
                && session.canRefresh()
                && session.accessTokenExpiresSoon(clock, REFRESH_MARGIN)) {
            step = provider.refresh(session);
        } else {
            step = provider.validate(session).thenCompose(valid -> valid
                    ? CompletableFuture.completedFuture(session)
                    : provider.refresh(session));
        }

        return step.thenApply(fresh -> store.upsert(fresh, false));
    }

    public CompletableFuture<MinecraftSession> refresh(UUID accountId) {
        MinecraftSession session = store.find(accountId).orElseThrow(AuthService::notFound);
        return providerFor(session).refresh(session)
                .thenApply(fresh -> store.upsert(fresh, false));
    }

    public void setActive(UUID accountId) {
        if (store.find(accountId).isEmpty()) {
            throw notFound();
        }
        store.setActive(accountId);
    }

    /**
     * Stores a fresh skin or cape URL after the profile API changes it. The
     * account list is rewritten through the vault, just like a token refresh.
     */
    public MinecraftSession updateProfile(UUID accountId, GameProfile profile) {
        MinecraftSession session = store.find(accountId).orElseThrow(AuthService::notFound);
        MinecraftSession updated = session.withProfile(profile);
        return store.upsert(updated, false);
    }

    public CompletableFuture<Void> signOut(UUID accountId) {
        MinecraftSession session = store.find(accountId).orElse(null);
        if (session == null) {
            return CompletableFuture.completedFuture(null);
        }
        return providerFor(session).signOut(session)
                .exceptionally(error -> {
                    log.debug("Remote sign-out failed, removing the local account anyway", error);
                    return null;
                })
                .thenRun(() -> store.remove(accountId));
    }

    @Override
    public void close() {
        io.shutdown();
        try {
            if (!io.awaitTermination(2, TimeUnit.SECONDS)) {
                io.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            io.shutdownNow();
        }
    }

    private AuthProvider providerFor(MinecraftSession session) {
        return switch (session.type()) {
            case MICROSOFT -> microsoft;
            case ELY_BY -> elyBy;
            case OFFLINE -> offline;
        };
    }

    private static AuthException notFound() {
        return new AuthException(
                AuthException.ACCOUNT_MISSING,
                "Этот аккаунт больше не сохранён.",
                "Выберите другой аккаунт или войдите снова."
        );
    }
}
