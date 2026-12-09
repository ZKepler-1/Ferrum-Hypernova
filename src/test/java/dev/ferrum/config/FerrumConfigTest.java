package dev.ferrum.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FerrumConfigTest {
    @Test
    void roundTripsConfigFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("ferrum-hypernova.properties");
        FerrumConfig created = FerrumConfig.loadOrCreate(file);
        assertEquals(PerformanceProfile.BALANCED, created.profile());
        assertTrue(created.shapeCacheEnabled());
        assertTrue(created.nativeAccelerationEnabled());

        created.withNativeEnabled(false).withShapeCacheEnabled(false);
        created.save(file);

        FerrumConfig reloaded = FerrumConfig.loadOrCreate(file);
        assertFalse(reloaded.nativeAccelerationEnabled());
        assertFalse(reloaded.shapeCacheEnabled());
        assertTrue(reloaded.biomeOptimizationEnabled());
    }
}
