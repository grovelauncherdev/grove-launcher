package gg.grove.launcher.ui;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.ptr.IntByReference;
import gg.grove.launcher.app.LauncherCore;
import me.friwi.jcefmaven.CefAppBuilder;
import me.friwi.jcefmaven.EnumProgress;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefMessageRouter;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefRequestHandlerAdapter;
import org.cef.network.CefRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The JCEF window. It owns the native browser, the splash that explains the
 * first-run download, and the shutdown order (page, browser, CEF, services).
 */
public final class GroveWindow {

    private static final Logger log = LoggerFactory.getLogger(GroveWindow.class);
    private static final Color INK = new Color(0x0e120f);
    private static final Color BONE = new Color(0xedf1e6);
    private static final Color MOSS = new Color(0xc6e6a1);

    private final LauncherCore core;
    private final WebServer web;
    private final GroveBridge bridge;
    private final JFrame frame = new JFrame("Grove");
    private final AtomicBoolean shuttingDown = new AtomicBoolean();
    private CefApp cefApp;
    private CefClient client;
    private CefBrowser browser;
    private JWindow splash;
    private JProgressBar splashBar;
    private JLabel splashStatus;

    public GroveWindow(LauncherCore core, WebServer web, GroveBridge bridge) {
        this.core = core;
        this.web = web;
        this.bridge = bridge;
    }

    public void start() {
        if (GraphicsEnvironment.isHeadless()) {
            log.error("Grove needs a desktop session");
            return;
        }
        showSplash();
        Thread.ofVirtual().name("grove-cef-init").start(this::initializeCef);
    }

    private void initializeCef() {
        try {
            CefAppBuilder builder = new CefAppBuilder();
            builder.setInstallDir(jcefInstallDir().toFile());
            builder.setProgressHandler(this::onCefProgress);
            CefSettings settings = builder.getCefSettings();
            settings.windowless_rendering_enabled = false;
            settings.cache_path = core.paths().cache().resolve("jcef-cache").toString();
            settings.log_severity = CefSettings.LogSeverity.LOGSEVERITY_WARNING;
            settings.locale = "ru";
            settings.background_color = settings.new ColorType(14, 18, 15, 255);
            String debugPort = System.getenv("GROVE_DEBUG_PORT");
            if (debugPort != null && !debugPort.isBlank()) {
                try {
                    settings.remote_debugging_port = Integer.parseInt(debugPort.trim());
                } catch (NumberFormatException e) {
                    log.warn("GROVE_DEBUG_PORT is not a number: {}", debugPort);
                }
            }
            builder.addJcefArgs(
                    "--ignore-gpu-blocklist",
                    "--enable-gpu-rasterization",
                    "--disable-features=Translate,MediaRouter",
                    "--disable-background-networking"
            );

            cefApp = builder.build();
            client = cefApp.createClient();
            client.addRequestHandler(new ExternalNavigation());
            client.addLifeSpanHandler(new CloseGuard());
            client.addLoadHandler(new LoadLogger());

            CefMessageRouter router = CefMessageRouter.create();
            router.addHandler(bridge, true);
            client.addMessageRouter(router);

            browser = client.createBrowser(web.baseUrl() + "/index.html", false, false);
            bridge.attach(browser);
            SwingUtilities.invokeLater(this::showMainWindow);
        } catch (Throwable error) {
            log.error("Could not start the browser", error);
            SwingUtilities.invokeLater(() -> fatal(error));
        }
    }

    /**
     * A packaged Grove carries its browser next to the launcher, so the first
     * start does not wait for a 300 MB download. During development the cache
     * inside GROVE_HOME is used instead.
     */
    private Path jcefInstallDir() {
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null && !appPath.isBlank()) {
            try {
                Path bundled = Path.of(appPath).toAbsolutePath().getParent()
                        .resolve("app").resolve("jcef");
                if (Files.isRegularFile(bundled.resolve("build_meta.json"))
                        && Files.isRegularFile(bundled.resolve("install.lock"))
                        && Files.isWritable(bundled)) {
                    log.info("Using the bundled browser at {}", bundled);
                    return bundled;
                }
            } catch (Exception e) {
                log.warn("Could not inspect the bundled browser", e);
            }
        }
        return core.paths().cache().resolve("jcef");
    }

    private void showSplash() {
        splash = new JWindow();
        JPanel panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(new Color(0x12, 0x18, 0x13));
                    g.fillRoundRect(0, 0, getWidth(), getHeight(), 28, 28);
                } finally {
                    g.dispose();
                }
            }
        };
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(36, 40, 34, 40));

        JLabel mark = new JLabel(new ImageIconScaled(GroveIcon.create(96), 64, 64));
        mark.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel name = new JLabel("Grove");
        name.setForeground(BONE);
        name.setFont(new Font("Segoe UI", Font.BOLD, 30));
        name.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel tagline = new JLabel("Тихий лаунчер для Minecraft");
        tagline.setForeground(new Color(0x9d, 0xaa, 0x97));
        tagline.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        tagline.setAlignmentX(Component.LEFT_ALIGNMENT);

        splashStatus = new JLabel("Готовлю окно");
        splashStatus.setForeground(MOSS);
        splashStatus.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        splashStatus.setAlignmentX(Component.LEFT_ALIGNMENT);

        splashBar = new JProgressBar(0, 1000);
        splashBar.setValue(0);
        splashBar.setStringPainted(false);
        splashBar.setForeground(MOSS);
        splashBar.setBackground(new Color(0x22, 0x2c, 0x24));
        splashBar.setBorderPainted(false);
        splashBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 6));
        splashBar.setPreferredSize(new Dimension(360, 6));

        JLabel note = new JLabel("Первый запуск скачивает движок окна. Это один раз.");
        note.setForeground(new Color(0x72, 0x7e, 0x6f));
        note.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        note.setAlignmentX(Component.LEFT_ALIGNMENT);

        panel.add(mark);
        panel.add(Box.createVerticalStrut(14));
        panel.add(name);
        panel.add(Box.createVerticalStrut(4));
        panel.add(tagline);
        panel.add(Box.createVerticalStrut(28));
        panel.add(splashStatus);
        panel.add(Box.createVerticalStrut(8));
        panel.add(splashBar);
        panel.add(Box.createVerticalStrut(10));
        panel.add(note);

        splash.setContentPane(panel);
        splash.setBackground(new Color(0, 0, 0, 0));
        splash.setSize(440, 330);
        splash.setLocationRelativeTo(null);
        splash.setVisible(true);
    }

    private void onCefProgress(EnumProgress progress, float value) {
        SwingUtilities.invokeLater(() -> {
            if (splashStatus == null || splashBar == null) {
                return;
            }
            String text = switch (progress) {
                case LOCATING -> "Проверяю движок окна";
                case DOWNLOADING -> "Скачиваю движок окна";
                case EXTRACTING -> "Распаковываю движок окна";
                case INSTALL -> "Устанавливаю движок окна";
                case INITIALIZING -> "Запускаю окно";
                case INITIALIZED -> "Почти готово";
            };
            splashStatus.setText(text);
            if (value < 0) {
                splashBar.setIndeterminate(true);
            } else {
                splashBar.setIndeterminate(false);
                splashBar.setValue(Math.round(Math.max(0f, Math.min(1f, value)) * 1000));
            }
        });
    }

    private void showMainWindow() {
        if (shuttingDown.get()) {
            return;
        }
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setMinimumSize(new Dimension(1120, 720));
        frame.setSize(1340, 860);
        frame.setLocationRelativeTo(null);
        Image icon = GroveIcon.create(64);
        frame.setIconImage(icon);
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(INK);
        if (browser != null) {
            root.add(browser.getUIComponent(), BorderLayout.CENTER);
        }
        frame.setContentPane(root);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                requestClose();
            }
        });
        frame.setVisible(true);
        setTitleBarTone(core.settings().get().theme());
        if (splash != null) {
            splash.dispose();
            splash = null;
        }
        if (browser != null) {
            browser.setFocus(true);
        }
        log.info("Window is open");
    }

    public void setTitleBarTone(String tone) {
        boolean light = "light".equals(tone) || "frost".equals(tone);
        SwingUtilities.invokeLater(() -> styleTitleBar(frame, light));
    }

    private static void styleTitleBar(JFrame window, boolean light) {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            return;
        }
        try {
            HWND hwnd = new HWND(Native.getWindowPointer(window));
            IntByReference dark = new IntByReference(light ? 0 : 1);
            if (Dwmapi.INSTANCE.DwmSetWindowAttribute(hwnd, 20, dark.getPointer(), 4) != 0) {
                Dwmapi.INSTANCE.DwmSetWindowAttribute(hwnd, 19, dark.getPointer(), 4);
            }
            IntByReference caption = new IntByReference(light ? 0x00e5eff2 : 0x00121a16);
            Dwmapi.INSTANCE.DwmSetWindowAttribute(hwnd, 35, caption.getPointer(), 4);
            IntByReference text = new IntByReference(light ? 0x001b221a : 0x00dfe9ec);
            Dwmapi.INSTANCE.DwmSetWindowAttribute(hwnd, 36, text.getPointer(), 4);
        } catch (Throwable error) {
            log.debug("Could not style the native window frame", error);
        }
    }

    private interface Dwmapi extends Library {
        Dwmapi INSTANCE = Native.load("dwmapi", Dwmapi.class);

        int DwmSetWindowAttribute(HWND hwnd, int attribute, Pointer value, int size);
    }

    public void minimize() {
        SwingUtilities.invokeLater(() -> {
            if (!shuttingDown.get()) {
                frame.setState(JFrame.ICONIFIED);
            }
        });
    }

    public void quit() {
        SwingUtilities.invokeLater(this::requestClose);
    }

    private void requestClose() {
        if (!core.games().runningIds().isEmpty()) {
            Object[] options = {"Свернуть", "Закрыть игру и лаунчер"};
            int choice = JOptionPane.showOptionDialog(
                    frame,
                    "Игра ещё запущена. Если закрыть лаунчер, она тоже закроется.",
                    "Grove",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.QUESTION_MESSAGE,
                    null,
                    options,
                    options[0]
            );
            if (choice != 1) {
                frame.setState(JFrame.ICONIFIED);
                return;
            }
        }
        shutdown();
    }

    private void shutdown() {
        if (!shuttingDown.compareAndSet(false, true)) {
            return;
        }
        log.info("Shutting down");
        bridge.detach();
        try {
            if (browser != null) {
                browser.close(true);
            }
        } catch (RuntimeException e) {
            log.debug("Could not close the browser", e);
        }
        try {
            if (client != null) {
                client.dispose();
            }
        } catch (RuntimeException e) {
            log.debug("Could not dispose the client", e);
        }
        try {
            if (cefApp != null) {
                cefApp.dispose();
            }
        } catch (RuntimeException e) {
            log.debug("Could not dispose CEF", e);
        }
        try {
            web.close();
        } catch (RuntimeException e) {
            log.debug("Could not stop the web server", e);
        }
        try {
            core.close();
        } catch (RuntimeException e) {
            log.debug("Could not close the core", e);
        }
        if (splash != null) {
            splash.dispose();
        }
        frame.dispose();
        System.exit(0);
    }

    private void fatal(Throwable error) {
        if (splash != null) {
            splash.dispose();
            splash = null;
        }
        String detail = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
        JOptionPane.showMessageDialog(
                null,
                "Не получилось открыть окно Grove.\n\n"
                        + detail
                        + "\n\nПроверьте интернет: движок окна скачивается один раз.\n"
                        + "Подробности в логе: " + core.paths().logs(),
                "Grove",
                JOptionPane.ERROR_MESSAGE
        );
        shutdown();
    }

    private final class ExternalNavigation extends CefRequestHandlerAdapter {
        @Override
        public boolean onBeforeBrowse(
                CefBrowser browser,
                org.cef.browser.CefFrame frame,
                CefRequest request,
                boolean userInitiated,
                boolean isRedirect
        ) {
            String url = request.getURL();
            if (url == null || url.startsWith(web.baseUrl())) {
                return false;
            }
            openExternally(url);
            return true;
        }

        @Override
        public boolean onOpenURLFromTab(
                CefBrowser browser,
                org.cef.browser.CefFrame frame,
                String targetUrl,
                boolean userGesture
        ) {
            openExternally(targetUrl);
            return true;
        }
    }

    private void openExternally(String url) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (scheme == null) {
                return;
            }
            if (scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http")) {
                if (Desktop.isDesktopSupported()
                        && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(uri);
                }
            }
        } catch (Exception e) {
            log.debug("Could not open {} externally", url, e);
        }
    }

    private final class CloseGuard extends CefLifeSpanHandlerAdapter {
        @Override
        public void onBeforeClose(CefBrowser browser) {
            log.info("Browser closed");
        }
    }

    private final class LoadLogger extends CefLoadHandlerAdapter {
        @Override
        public void onLoadError(
                CefBrowser browser,
                org.cef.browser.CefFrame frame,
                org.cef.handler.CefLoadHandler.ErrorCode errorCode,
                String errorText,
                String failedUrl
        ) {
            log.warn("Page load failed: {} ({}) at {}", errorText, errorCode, failedUrl);
        }
    }

    private static final class ImageIconScaled extends javax.swing.ImageIcon {
        private final Image scaled;

        private ImageIconScaled(Image source, int width, int height) {
            super(source);
            this.scaled = source.getScaledInstance(width, height, Image.SCALE_SMOOTH);
        }

        @Override
        public synchronized void paintIcon(Component component, Graphics graphics, int x, int y) {
            graphics.drawImage(scaled, x, y, component);
        }

        @Override
        public int getIconWidth() {
            return scaled.getWidth(null);
        }

        @Override
        public int getIconHeight() {
            return scaled.getHeight(null);
        }
    }
}
