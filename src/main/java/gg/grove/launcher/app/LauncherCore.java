package gg.grove.launcher.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.auth.AuthService;
import gg.grove.launcher.auth.elyby.ElyByAuthProvider;
import gg.grove.launcher.auth.microsoft.MicrosoftAuthProvider;
import gg.grove.launcher.auth.offline.OfflineAuthProvider;
import gg.grove.launcher.auth.store.AccountStore;
import gg.grove.launcher.auth.store.Vaults;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.core.Downloader;
import gg.grove.launcher.core.HttpJson;
import gg.grove.launcher.core.Json;
import gg.grove.launcher.core.UserAgent;
import gg.grove.launcher.crash.CrashAnalyzer;
import gg.grove.launcher.game.instance.InstanceStore;
import gg.grove.launcher.game.java.JavaManager;
import gg.grove.launcher.game.launch.GameLauncher;
import gg.grove.launcher.game.launch.GameManager;
import gg.grove.launcher.game.loader.FabricService;
import gg.grove.launcher.game.loader.ForgeInstaller;
import gg.grove.launcher.game.loader.ForgeService;
import gg.grove.launcher.game.loader.LoaderRegistry;
import gg.grove.launcher.game.loader.NeoForgeService;
import gg.grove.launcher.game.loader.QuiltService;
import gg.grove.launcher.game.settings.SettingsStore;
import gg.grove.launcher.game.version.MinecraftRepository;
import gg.grove.launcher.mods.ModService;
import gg.grove.launcher.mods.ModpackService;
import gg.grove.launcher.mods.ModrinthClient;
import gg.grove.launcher.skins.SkinService;
import gg.grove.launcher.update.UpdateService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Builds the launcher once and shares the services between the window, the
 * bridge and background tasks. There is exactly one HTTP client and one worker
 * pool, so shutdown is predictable.
 */
public final class LauncherCore implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(LauncherCore.class);

    private static final String MS_CLIENT_ID = System.getenv().getOrDefault(
            "GROVE_MS_CLIENT_ID",
            "00000000402b5328"
    );

    private final AppPaths paths;
    private final ObjectMapper mapper;
    private final HttpClient httpClient;
    private final ExecutorService io;
    private final HttpJson http;
    private final Downloader downloader;
    private final AccountStore accountStore;
    private final AuthService auth;
    private final MinecraftRepository repository;
    private final JavaManager javaManager;
    private final InstanceStore instances;
    private final SettingsStore settings;
    private final LoaderRegistry loaders;
    private final ForgeInstaller forgeInstaller;
    private final GameLauncher gameLauncher;
    private final CrashAnalyzer crashAnalyzer;
    private final GameManager games;
    private final ModrinthClient modrinth;
    private final ModService mods;
    private final ModpackService modpacks;
    private final SkinService skins;
    private final UpdateService updates;

    public LauncherCore(AppPaths paths) throws IOException {
        this.paths = paths;
        paths.ensureDirectories();
        this.mapper = Json.mapper();
        this.io = Executors.newVirtualThreadPerTaskExecutor();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(java.time.Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .executor(io)
                .build();
        this.http = new HttpJson(httpClient, mapper, UserAgent.value());
        this.downloader = new Downloader(httpClient, io, UserAgent.value());
        this.accountStore = Vaults.openAccountStore(paths);
        this.auth = new AuthService(
                accountStore,
                MicrosoftAuthProvider.production(http, MS_CLIENT_ID, io),
                ElyByAuthProvider.production(http, io),
                new OfflineAuthProvider(),
                io,
                Clock.systemUTC()
        );
        this.repository = new MinecraftRepository(paths, http, downloader, mapper, io);
        this.javaManager = new JavaManager(paths, downloader, http);
        this.instances = new InstanceStore(paths.instances(), mapper);
        this.settings = new SettingsStore(paths, mapper);
        this.forgeInstaller = new ForgeInstaller(paths, downloader, repository, javaManager, mapper, io);
        this.loaders = new LoaderRegistry(
                new FabricService(http, mapper, repository, io),
                new QuiltService(http, mapper, repository, io),
                new ForgeService(http, mapper, forgeInstaller, io),
                new NeoForgeService(http, forgeInstaller, io)
        );
        this.gameLauncher = new GameLauncher(paths, downloader, mapper, http);
        this.crashAnalyzer = new CrashAnalyzer(paths);
        this.games = new GameManager(paths, instances, repository, javaManager,
                gameLauncher, crashAnalyzer, io);
        this.modrinth = new ModrinthClient(http, mapper, io);
        this.mods = new ModService(paths, instances, modrinth, downloader, mapper, io);
        this.modpacks = new ModpackService(paths, downloader, mapper);
        this.skins = new SkinService(httpClient, mapper, auth, io, UserAgent.value());
        this.updates = new UpdateService(http, mapper, io, UserAgent.VERSION);
        log.info("Grove {} is ready at {}", UserAgent.VERSION, paths.root());
    }

    public Downloader downloader() {
        return downloader;
    }

    public AppPaths paths() {
        return paths;
    }

    public ObjectMapper mapper() {
        return mapper;
    }

    public ExecutorService io() {
        return io;
    }

    public AuthService auth() {
        return auth;
    }

    public AccountStore accountStore() {
        return accountStore;
    }

    public MinecraftRepository repository() {
        return repository;
    }

    public JavaManager javaManager() {
        return javaManager;
    }

    public InstanceStore instances() {
        return instances;
    }

    public SettingsStore settings() {
        return settings;
    }

    public LoaderRegistry loaders() {
        return loaders;
    }

    public GameManager games() {
        return games;
    }

    public GameLauncher gameLauncher() {
        return gameLauncher;
    }

    public CrashAnalyzer crashAnalyzer() {
        return crashAnalyzer;
    }

    public ModService mods() {
        return mods;
    }

    public ModpackService modpacks() {
        return modpacks;
    }

    public SkinService skins() {
        return skins;
    }

    public ModrinthClient modrinth() {
        return modrinth;
    }

    public UpdateService updates() {
        return updates;
    }

    @Override
    public void close() {
        try {
            games.close();
        } catch (RuntimeException e) {
            log.debug("Could not stop all games", e);
        }
        auth.close();
        io.shutdown();
        try {
            if (!io.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS)) {
                io.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            io.shutdownNow();
        }
    }
}
