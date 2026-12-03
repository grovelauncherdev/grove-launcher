package gg.grove.launcher.auth.store;

import gg.grove.launcher.auth.AccountType;
import gg.grove.launcher.auth.MinecraftSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The account list is small, so a lock plus a full rewrite is simpler and safer
 * than a database. The vault write happens before the in-memory state changes.
 */
public final class AccountStore {

    private static final Logger log = LoggerFactory.getLogger(AccountStore.class);

    private final TokenVault vault;
    private final ReentrantLock lock = new ReentrantLock();
    private AccountVault data;
    private VaultException loadProblem;

    public AccountStore(TokenVault vault) {
        this.vault = Objects.requireNonNull(vault, "vault");
        this.data = load();
    }

    private AccountVault load() {
        try {
            return vault.read(AccountVault.class).orElse(AccountVault.empty());
        } catch (VaultException e) {
            loadProblem = e;
            log.warn("Stored accounts could not be read: {}", e.code(), e);
            if (VaultException.CORRUPT.equals(e.code()) || VaultException.DECRYPT.equals(e.code())) {
                try {
                    vault.quarantine().ifPresent(path ->
                            log.warn("Damaged account vault moved to {}", path));
                } catch (VaultException quarantineFailure) {
                    log.warn("Could not move the damaged account vault", quarantineFailure);
                }
            }
            return AccountVault.empty();
        }
    }

    public Optional<VaultException> loadProblem() {
        return Optional.ofNullable(loadProblem);
    }

    public List<MinecraftSession> accounts() {
        lock.lock();
        try {
            return data.accounts();
        } finally {
            lock.unlock();
        }
    }

    public Optional<MinecraftSession> find(UUID uuid) {
        lock.lock();
        try {
            return findLocked(uuid);
        } finally {
            lock.unlock();
        }
    }

    public Optional<MinecraftSession> find(AccountType type, UUID uuid) {
        lock.lock();
        try {
            return data.accounts().stream()
                    .filter(session -> session.type() == type && session.uuid().equals(uuid))
                    .findFirst();
        } finally {
            lock.unlock();
        }
    }

    public Optional<MinecraftSession> active() {
        lock.lock();
        try {
            UUID activeId = data.activeAccountId();
            if (activeId != null) {
                Optional<MinecraftSession> active = findLocked(activeId);
                if (active.isPresent()) {
                    return active;
                }
            }
            return data.accounts().stream().findFirst();
        } finally {
            lock.unlock();
        }
    }

    public MinecraftSession upsert(MinecraftSession session, boolean makeActive) {
        Objects.requireNonNull(session, "session");
        lock.lock();
        try {
            List<MinecraftSession> next = new ArrayList<>(data.accounts());
            int index = indexOf(next, session);
            if (index >= 0) {
                next.set(index, session);
            } else {
                next.add(session);
            }

            UUID previousActiveId = data.activeAccountId();
            boolean activeStillExists = previousActiveId != null
                    && next.stream().anyMatch(item -> item.uuid().equals(previousActiveId));
            UUID activeId = previousActiveId;
            if (makeActive || activeId == null || !activeStillExists) {
                activeId = session.uuid();
            }

            AccountVault nextVault = new AccountVault(next, activeId);
            vault.write(nextVault);
            data = nextVault;
            loadProblem = null;
            return session;
        } finally {
            lock.unlock();
        }
    }

    public void remove(UUID uuid) {
        lock.lock();
        try {
            List<MinecraftSession> next = new ArrayList<>(data.accounts());
            boolean removed = next.removeIf(session -> session.uuid().equals(uuid));
            if (!removed) {
                return;
            }

            UUID activeId = data.activeAccountId();
            if (uuid.equals(activeId)) {
                activeId = next.isEmpty() ? null : next.get(0).uuid();
            }
            AccountVault nextVault = new AccountVault(next, activeId);
            vault.write(nextVault);
            data = nextVault;
        } finally {
            lock.unlock();
        }
    }

    public void setActive(UUID uuid) {
        lock.lock();
        try {
            if (findLocked(uuid).isEmpty()) {
                throw new IllegalArgumentException("Account is not stored: " + uuid);
            }
            AccountVault nextVault = new AccountVault(data.accounts(), uuid);
            vault.write(nextVault);
            data = nextVault;
        } finally {
            lock.unlock();
        }
    }

    private Optional<MinecraftSession> findLocked(UUID uuid) {
        return data.accounts().stream()
                .filter(session -> session.uuid().equals(uuid))
                .findFirst();
    }

    private static int indexOf(List<MinecraftSession> sessions, MinecraftSession target) {
        for (int i = 0; i < sessions.size(); i++) {
            MinecraftSession current = sessions.get(i);
            if (current.type() == target.type() && current.uuid().equals(target.uuid())) {
                return i;
            }
        }
        return -1;
    }
}
