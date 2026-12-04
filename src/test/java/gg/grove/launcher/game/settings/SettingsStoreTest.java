package gg.grove.launcher.game.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import gg.grove.launcher.core.AppPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SettingsStoreTest {

    @TempDir
    Path temp;

    @Test
    void keepsThemeAndAccentAcrossReloads() throws Exception {
        AppPaths paths = new AppPaths(temp);
        ObjectMapper mapper = new ObjectMapper();
        SettingsStore store = new SettingsStore(paths, mapper);

        store.update(store.get()
                .withTheme("sakura")
                .withAccent("#ABCDEF"));

        SettingsStore reopened = new SettingsStore(paths, mapper);
        assertThat(reopened.get().theme()).isEqualTo("sakura");
        assertThat(reopened.get().accent()).isEqualTo("#abcdef");
        assertThat(Files.readString(temp.resolve("settings.json"))).contains("\"accent\" : \"#abcdef\"");
    }

    @Test
    void readsSettingsSavedBeforeAccentExisted() throws Exception {
        Files.writeString(temp.resolve("settings.json"), """
                {
                  "memoryMb" : 4096,
                  "width" : 1280,
                  "height" : 720,
                  "fullscreen" : false,
                  "jvmArgs" : [ ],
                  "theme" : "ember",
                  "closeOnLaunch" : false,
                  "activeInstanceId" : null,
                  "autoUpdate" : true,
                  "showSnapshots" : false,
                  "javaPath" : null,
                  "gpu" : "auto"
                }
                """);

        LauncherSettings settings = new SettingsStore(new AppPaths(temp), new ObjectMapper()).get();

        assertThat(settings.theme()).isEqualTo("ember");
        assertThat(settings.accent()).isNull();
    }

    @Test
    void dropsAccentValuesThatAreNotHexColors() {
        assertThat(LauncherSettings.defaults().withAccent("nonsense").accent()).isNull();
        assertThat(LauncherSettings.defaults().withAccent("#abc").accent()).isEqualTo("#aabbcc");
    }
}
