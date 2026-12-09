package dev.ferrum.config;

import java.util.Locale;

/**
 * Policy controlling Rust AVX2 background worldgen dispatch on the Minecraft client.
 * Dedicated servers never render 3D frames and always allow adaptive native AVX2 when enabled.
 */
public enum ClientNativePolicy {
    /**
     * Enables adaptive native AVX2 during loading screens / headless worldgen, and defers to
     * JAVA_FAST during active 3D frame rendering under CONSERVATIVE/BALANCED profiles to avoid
     * package power limit (PPT/TDP) boost-clock downclocking of the single-core render thread.
     */
    AUTO,
    /** Always prefer JAVA_FAST on the client while keeping native AVX2 on dedicated servers. */
    JAVA_PREFERRED,
    /** Allow adaptive native AVX2 on the client even during active 3D frame rendering. */
    FORCE_NATIVE;

    public static ClientNativePolicy parseOrDefault(String raw, ClientNativePolicy fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
