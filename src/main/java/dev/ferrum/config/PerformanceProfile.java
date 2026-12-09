package dev.ferrum.config;

public enum PerformanceProfile {
    CONSERVATIVE,
    BALANCED,
    AGGRESSIVE;

    public static PerformanceProfile parseOrDefault(String raw, PerformanceProfile fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
