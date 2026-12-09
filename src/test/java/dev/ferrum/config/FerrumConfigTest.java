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
}
