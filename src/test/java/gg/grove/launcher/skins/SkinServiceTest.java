package gg.grove.launcher.skins;

import gg.grove.launcher.core.LauncherException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SkinServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void acceptsA64By64Png() throws Exception {
        Path skin = tempDir.resolve("skin.png");
        Files.write(skin, png(64, 64));

        SkinService.SkinFile file = SkinService.inspect(skin);

        assertThat(file.width()).isEqualTo(64);
        assertThat(file.height()).isEqualTo(64);
        assertThat(SkinService.dataUrl(file)).startsWith("data:image/png;base64,");
    }

    @Test
    void acceptsALegacy64By32Png() throws Exception {
        Path skin = tempDir.resolve("legacy.png");
        Files.write(skin, png(64, 32));

        SkinService.SkinFile file = SkinService.inspect(skin);

        assertThat(file.width()).isEqualTo(64);
        assertThat(file.height()).isEqualTo(32);
    }

    @Test
    void rejectsWrongDimensions() throws Exception {
        Path skin = tempDir.resolve("wide.png");
        Files.write(skin, png(128, 128));

        assertThatThrownBy(() -> SkinService.inspect(skin))
                .isInstanceOf(LauncherException.class)
                .hasMessageContaining("64×64");
    }

    @Test
    void rejectsFilesThatAreNotPng() throws Exception {
        Path skin = tempDir.resolve("fake.png");
        Files.writeString(skin, "not an image");

        assertThatThrownBy(() -> SkinService.inspect(skin))
                .isInstanceOf(LauncherException.class)
                .hasMessageContaining("PNG");
    }

    @Test
    void rejectsFilesOverTheMicrosoftLimit() throws Exception {
        Path skin = tempDir.resolve("huge.png");
        byte[] png = png(64, 64);
        byte[] huge = new byte[64 * 1024 + 1];
        System.arraycopy(png, 0, huge, 0, png.length);
        Files.write(skin, huge);

        assertThatThrownBy(() -> SkinService.inspect(skin))
                .isInstanceOf(LauncherException.class)
                .hasMessageContaining("64 КБ");
    }

    @Test
    void buildsAMultipartBodyWithVariantAndFile() throws Exception {
        byte[] png = png(64, 64);

        byte[] body = SkinService.multipart("BOUND", "slim", png);
        String text = new String(body, StandardCharsets.ISO_8859_1);

        assertThat(text)
                .contains("name=\"variant\"")
                .contains("slim")
                .contains("name=\"file\"; filename=\"skin.png\"")
                .contains("Content-Type: image/png")
                .endsWith("--BOUND--\r\n");
    }

    private static byte[] png(int width, int height) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        out.write(new byte[]{0, 0, 0, 13});
        out.write("IHDR".getBytes(StandardCharsets.US_ASCII));
        out.write(intBytes(width));
        out.write(intBytes(height));
        out.write(new byte[]{8, 6, 0, 0, 0});
        out.write(new byte[]{0, 0, 0, 0});
        return out.toByteArray();
    }

    private static byte[] intBytes(int value) {
        return new byte[]{
                (byte) (value >>> 24),
                (byte) (value >>> 16),
                (byte) (value >>> 8),
                (byte) value
        };
    }
}
