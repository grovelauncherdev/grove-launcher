package gg.grove.launcher.game.settings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GpuDetectorTest {

    @Test
    void recognizesDiscreteCards() {
        assertThat(GpuDetector.classify("NVIDIA GeForce RTX 4060 Laptop GPU"))
                .isEqualTo(GpuDetector.Kind.DISCRETE);
        assertThat(GpuDetector.classify("AMD Radeon RX 7600"))
                .isEqualTo(GpuDetector.Kind.DISCRETE);
        assertThat(GpuDetector.classify("Intel(R) Arc(TM) A770 Graphics"))
                .isEqualTo(GpuDetector.Kind.DISCRETE);
    }

    @Test
    void recognizesIntegratedCards() {
        assertThat(GpuDetector.classify("Intel(R) UHD Graphics"))
                .isEqualTo(GpuDetector.Kind.INTEGRATED);
        assertThat(GpuDetector.classify("AMD Radeon(TM) Graphics"))
                .isEqualTo(GpuDetector.Kind.INTEGRATED);
        assertThat(GpuDetector.classify("AMD Radeon 780M"))
                .isEqualTo(GpuDetector.Kind.INTEGRATED);
    }

    @Test
    void ignoresVirtualAndSoftwareAdapters() {
        assertThat(GpuDetector.classify("Microsoft Basic Display Adapter")).isNull();
        assertThat(GpuDetector.classify("VMware SVGA 3D")).isNull();
        assertThat(GpuDetector.classify("Parsec Virtual Display Adapter")).isNull();
    }
}
