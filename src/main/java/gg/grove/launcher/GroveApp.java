package gg.grove.launcher;

import gg.grove.launcher.app.GroveService;
import gg.grove.launcher.app.LauncherCore;
import gg.grove.launcher.core.AppPaths;
import gg.grove.launcher.ui.GroveBridge;
import gg.grove.launcher.ui.GroveWindow;
import gg.grove.launcher.ui.WebServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JOptionPane;
import java.awt.GraphicsEnvironment;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Grove's entry point. The browser is the interface; everything below it is
 * plain Java so the same services can be driven from a terminal while testing.
 */
public final class GroveApp {

    private static final Logger log = LoggerFactory.getLogger(GroveApp.class);

    private GroveApp() {
    }

    public static void main(String[] args) {
        System.setProperty("file.encoding", "UTF-8");
        AppPaths paths = AppPaths.defaultPaths();
        System.setProperty("grove.logs", paths.logs().toString());
        Thread.setDefaultUncaughtExceptionHandler((thread, error) ->
                log.error("Uncaught error in {}", thread.getName(), error));

        try {
            paths.ensureDirectories();
        } catch (Exception e) {
            fatal(null, "Не получилось создать папку лаунчера:\n" + paths.root(), e);
            return;
        }

        if (GraphicsEnvironment.isHeadless()) {
            log.error("No desktop session, Grove cannot open its window");
            return;
        }

        LauncherCore core;
        try {
            core = new LauncherCore(paths);
        } catch (Throwable e) {
            fatal(null, "Не получилось запустить Grove.\nПодробности в логе: " + paths.logs(), e);
            return;
        }

        try {
            WebServer web = new WebServer(paths);
            web.start();
            GroveService service = new GroveService(core);
            AtomicReference<GroveWindow> windowRef = new AtomicReference<>();
            GroveBridge bridge = new GroveBridge(
                    service,
                    core.mapper(),
                    web.baseUrl(),
                    () -> {
                        GroveWindow window = windowRef.get();
                        if (window != null) {
                            window.minimize();
                        }
                    },
                    () -> {
                        GroveWindow window = windowRef.get();
                        if (window != null) {
                            window.quit();
                        }
                    },
                    tone -> {
                        GroveWindow window = windowRef.get();
                        if (window != null) {
                            window.setTitleBarTone(tone);
                        }
                    }
            );
            GroveWindow window = new GroveWindow(core, web, bridge);
            windowRef.set(window);
            window.start();
        } catch (Throwable e) {
            log.error("Could not start the interface", e);
            core.close();
            fatal(null, "Не получилось открыть интерфейс Grove.\nПодробности в логе: " + paths.logs(), e);
        }
    }

    private static void fatal(java.awt.Component parent, String message, Throwable error) {
        log.error(message, error);
        try {
            JOptionPane.showMessageDialog(parent, message, "Grove", JOptionPane.ERROR_MESSAGE);
        } catch (RuntimeException ignored) {
            // There may be no display at all; the log is the only channel left.
        }
    }
}
