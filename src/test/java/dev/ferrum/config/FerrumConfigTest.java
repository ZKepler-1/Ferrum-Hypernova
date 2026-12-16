package dev.ferrum.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
        assertEquals(ClientNativePolicy.AUTO, reloaded.clientNativePolicy());
    }

    @Test
    void profileAndMemoryBudgetScaleCacheLimits() {
        FerrumConfig balanced8 = FerrumConfig.defaults();
        FerrumConfig.ResolvedBudget b8 = balanced8.resolveCacheBudget(12);
        assertEquals(512, b8.biomeTableSize());
        assertEquals(512, b8.shapeTableSize());
        assertEquals(96, b8.densityPoolMaxBuffers());
        assertEquals(100, b8.densityPoolRetentionTicks());
        assertEquals(128 * 1024, b8.nativeScratchMaxBytes());
        assertTrue(balanced8.shouldGuardClientRenderBoost());

        FerrumConfig tight1 = FerrumConfig.defaults().withCacheMemoryBudgetMiB(1);
        FerrumConfig.ResolvedBudget b1 = tight1.resolveCacheBudget(12);
        assertTrue(b1.biomeTableSize() < b8.biomeTableSize());
        assertTrue(b1.densityPoolMaxBuffers() < b8.densityPoolMaxBuffers());
        assertEquals(32 * 1024, b1.nativeScratchMaxBytes());

        FerrumConfig conservative = FerrumConfig.defaults().withProfile(PerformanceProfile.CONSERVATIVE);
        FerrumConfig.ResolvedBudget bc = conservative.resolveCacheBudget(12);
        assertEquals(256, bc.biomeTableSize());
        assertEquals(48, bc.densityPoolMaxBuffers());
        assertEquals(60, bc.densityPoolRetentionTicks());

        FerrumConfig aggressive16 = FerrumConfig.defaults()
                .withProfile(PerformanceProfile.AGGRESSIVE)
                .withCacheMemoryBudgetMiB(16);
        FerrumConfig.ResolvedBudget ba = aggressive16.resolveCacheBudget(12);
        assertEquals(1024, ba.biomeTableSize());
        assertEquals(128, ba.densityPoolMaxBuffers());
        assertEquals(160, ba.densityPoolRetentionTicks());
        assertFalse(aggressive16.shouldGuardClientRenderBoost());

        assertFalse(FerrumConfig.defaults().withClientNativePolicy(ClientNativePolicy.FORCE_NATIVE).shouldGuardClientRenderBoost());
        assertTrue(aggressive16.withClientNativePolicy(ClientNativePolicy.JAVA_PREFERRED).shouldGuardClientRenderBoost());
    }

    @Test
    void autoMigratesSchemaV1ToV3PreservingCustomValues(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("ferrum-hypernova.properties");
        Files.writeString(file, """
                schemaVersion=1
                profile=AGGRESSIVE
                telemetry.enabled=false
                opt.biome=false
                memory.cacheBudgetMiB=16
                """, StandardCharsets.UTF_8);

        FerrumConfig loaded = FerrumConfig.loadOrCreate(file);
        assertEquals(FerrumConfig.SCHEMA_VERSION, loaded.loadedSchemaVersion());
        assertEquals(PerformanceProfile.AGGRESSIVE, loaded.profile());
        assertEquals(ClientNativePolicy.AUTO, loaded.clientNativePolicy());
        assertTrue(loaded.hudF3InfoEnabled());
        assertFalse(loaded.telemetryEnabled());
        assertFalse(loaded.biomeOptimizationEnabled());
        assertEquals(16, loaded.cacheMemoryBudgetMiB());

        String saved = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(saved.contains("schemaVersion=" + FerrumConfig.SCHEMA_VERSION));
        assertTrue(saved.contains("hud.f3Info=true"));
        assertTrue(saved.contains("native.clientPolicy=AUTO"));
        assertTrue(saved.contains("profile=AGGRESSIVE"));
        assertTrue(saved.contains("opt.biome=false"));
    }

    @Test
    void autoMigratesSchemaV2ToV3WithoutPersistingSystemOverrides(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("ferrum-hypernova.properties");
        Files.writeString(file, """
                schemaVersion=2
                profile=CONSERVATIVE
                native.clientPolicy=JAVA_PREFERRED
                compat.strictDelegate=true
                opt.chunkLight=false
                memory.cacheBudgetMiB=4
                """, StandardCharsets.UTF_8);

        System.setProperty("ferrum.hud.f3Info", "false");
        try {
            FerrumConfig loaded = FerrumConfig.loadOrCreate(file);
            assertEquals(FerrumConfig.SCHEMA_VERSION, loaded.loadedSchemaVersion());
            assertEquals(PerformanceProfile.CONSERVATIVE, loaded.profile());
            assertEquals(ClientNativePolicy.JAVA_PREFERRED, loaded.clientNativePolicy());
            assertTrue(loaded.strictCompatDelegation());
            assertFalse(loaded.chunkLightOptimizationEnabled());
            assertEquals(4, loaded.cacheMemoryBudgetMiB());
            assertFalse(loaded.hudF3InfoEnabled()); // system override active in memory
        } finally {
            System.clearProperty("ferrum.hud.f3Info");
        }

        String saved = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(saved.contains("schemaVersion=" + FerrumConfig.SCHEMA_VERSION));
        assertTrue(saved.contains("hud.f3Info=true")); // transient override NOT persisted
        assertTrue(saved.contains("native.clientPolicy=JAVA_PREFERRED"));
        assertTrue(saved.contains("compat.strictDelegate=true"));
        assertTrue(saved.contains("opt.chunkLight=false"));
    }

    @Test
    void autoMigratesSchemaV3ToV4PreservingCustomValues(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("ferrum-hypernova.properties");
        Files.writeString(file, """
                schemaVersion=3
                profile=BALANCED
                hud.f3Info=false
                opt.memory=false
                memory.cacheBudgetMiB=12
                """, StandardCharsets.UTF_8);

        System.setProperty("ferrum.hud.pulseOverlay", "true");
        try {
            FerrumConfig loaded = FerrumConfig.loadOrCreate(file);
            assertEquals(FerrumConfig.SCHEMA_VERSION, loaded.loadedSchemaVersion());
            assertFalse(loaded.hudF3InfoEnabled());
            assertFalse(loaded.memoryOptimizationEnabled());
            assertEquals(12, loaded.cacheMemoryBudgetMiB());
            assertTrue(loaded.hudPulseOverlayEnabled()); // transient system override active
            assertTrue(loaded.hudPulseSparklineEnabled());
        } finally {
            System.clearProperty("ferrum.hud.pulseOverlay");
        }

        String saved = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(saved.contains("schemaVersion=" + FerrumConfig.SCHEMA_VERSION));
        assertTrue(saved.contains("hud.f3Info=false"));
        assertTrue(saved.contains("hud.pulseOverlay=false")); // default persisted, NOT transient override
        assertTrue(saved.contains("hud.pulseSparkline=true"));
    }

    @Test
    void liveSettersAndCopyDetectRestartRequiredDifferences() {
        FerrumConfig base = FerrumConfig.defaults();
        FerrumConfig copy = base.copy();
        assertFalse(base.differsInRestartRequiredOptions(copy));

        copy.setHudF3InfoEnabled(false);
        copy.setHudPulseOverlayEnabled(true);
        copy.setHudPulseSparklineEnabled(false);
        copy.setTelemetryEnabled(false);
        copy.setTelemetryPeriodicLog(true);
        copy.setClientNativePolicy(ClientNativePolicy.FORCE_NATIVE);
        copy.setAdaptiveExecutionEnabled(false);
        assertFalse(base.differsInRestartRequiredOptions(copy));

        copy.withCacheMemoryBudgetMiB(16);
        assertTrue(base.differsInRestartRequiredOptions(copy));
    }
}
