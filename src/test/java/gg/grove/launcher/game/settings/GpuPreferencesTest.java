package gg.grove.launcher.game.settings;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GpuPreferencesTest {

    @Test
    void addsThePreferenceWhenTheValueIsMissing() {
        assertThat(GpuPreferences.merge(null, 2)).isEqualTo("GpuPreference=2;");
    }

    @Test
    void replacesThePreferenceAndKeepsOtherFlags() {
        assertThat(GpuPreferences.merge("SwapEffectUpgradeEnable=0;GpuPreference=2;", 1))
                .isEqualTo("GpuPreference=1;SwapEffectUpgradeEnable=0;");
    }

    @Test
    void normalizesModes() {
        assertThat(GpuPreferences.normalize("DISCRETE")).isEqualTo("discrete");
        assertThat(GpuPreferences.normalize("integrated")).isEqualTo("integrated");
        assertThat(GpuPreferences.normalize("nonsense")).isEqualTo("auto");
        assertThat(GpuPreferences.normalize(null)).isEqualTo("auto");
    }

    @Test
    void autoPrefersDiscreteAndFallsBackToIntegrated() {
        List<GpuDetector.Gpu> both = List.of(
                new GpuDetector.Gpu("NVIDIA GeForce RTX 4060", GpuDetector.Kind.DISCRETE),
                new GpuDetector.Gpu("Intel(R) UHD Graphics", GpuDetector.Kind.INTEGRATED)
        );
        List<GpuDetector.Gpu> integratedOnly = List.of(
                new GpuDetector.Gpu("Intel(R) UHD Graphics", GpuDetector.Kind.INTEGRATED)
        );

        assertThat(GpuPreferences.resolve("auto", both)).isEqualTo("discrete");
        assertThat(GpuPreferences.resolve("auto", integratedOnly)).isEqualTo("integrated");
        assertThat(GpuPreferences.resolve("discrete", integratedOnly)).isEqualTo("integrated");
        assertThat(GpuPreferences.resolve("integrated", both)).isEqualTo("integrated");
    }
}
