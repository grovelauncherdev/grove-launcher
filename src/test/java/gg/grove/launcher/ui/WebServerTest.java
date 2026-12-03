package gg.grove.launcher.ui;

import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;

class WebServerTest {

    @Test
    void upgradesAnElyByRedirectBackToHttps() {
        URI current = URI.create("https://skinsystem.ely.by/skins/yapesdalis.png");

        assertThat(WebServer.redirect(current, "http://ely.by/storage/skins/abc.png"))
                .isEqualTo(URI.create("https://ely.by/storage/skins/abc.png"));
    }

    @Test
    void resolvesARelativeRedirect() {
        URI current = URI.create("https://skinsystem.ely.by/skins/yapesdalis.png");

        assertThat(WebServer.redirect(current, "/storage/skins/abc.png"))
                .isEqualTo(URI.create("https://skinsystem.ely.by/storage/skins/abc.png"));
    }

    @Test
    void rejectsRedirectsToUnknownHosts() {
        URI current = URI.create("https://skinsystem.ely.by/skins/yapesdalis.png");

        assertThat(WebServer.redirect(current, "https://example.com/skin.png")).isNull();
        assertThat(WebServer.redirect(current, "ftp://ely.by/skin.png")).isNull();
    }
}
