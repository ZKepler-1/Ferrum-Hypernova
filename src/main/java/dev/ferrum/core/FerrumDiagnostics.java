package dev.ferrum.core;

import dev.ferrum.compatibility.CompatibilityLedger;
import dev.ferrum.memory.FerrumMemoryStats;
import dev.ferrum.nativebridge.NativeBridge;
import dev.ferrum.platform.FerrumPlatform;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Compact, crash-safe diagnostic formatter shared by {@code SystemReportMixin},
 * server/client status commands, and clipboard bug-report export.
 */
public final class FerrumDiagnostics {
    private FerrumDiagnostics() {}

    /**
     * Formats a single crash-safe line for Minecraft's {@code SystemReport}.
     * Never throws even during early bootstrap before {@link FerrumKernel} exists.
     */
    public static String formatSystemReportEntry() {
        try {
            FerrumKernel k = FerrumKernel.getOrNull();
            if (k == null) {
                return FerrumKernel.VERSION + " (not yet initialized)";
            }
            StringBuilder sb = new StringBuilder(192);
            sb.append(FerrumKernel.VERSION)
                    .append(" (loader=").append(FerrumPlatform.get().loaderName())
                    .append(", profile=").append(k.config().profile())
                    .append(", passthrough=").append(k.isPassthrough())
                    .append(", native=").append(shortNativeStatus(k))
                    .append(", clientPolicy=").append(k.config().clientNativePolicy());
            if (k.adaptive().isClientBoostGuardActive()) {
                sb.append(", boostGuard=ON");
            }
            appendCapabilities(sb, k.compatibility());
            Map<String, String> mods = k.compatibility().detectedMods();
            if (!mods.isEmpty()) {
                sb.append(", companions=").append(mods);
            }
            sb.append(')');
            return sb.toString();
        } catch (Throwable t) {
            return FerrumKernel.VERSION + " (diagnostics unavailable: " + t.getClass().getSimpleName() + ")";
        }
    }

    /**
     * Multi-line plain-text diagnostic bundle suitable for one-click clipboard export in bug reports.
     */
    public static String formatClipboardReport(FerrumKernel k, String sideLabel) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("Ferrum Hypernova ").append(FerrumKernel.VERSION)
                .append(" [").append(sideLabel).append(" / ").append(FerrumPlatform.get().loaderName()).append("]\n");
        sb.append("Hardware: ").append(k.hardware().summary()).append('\n');
        sb.append("Config: schema=v").append(dev.ferrum.config.FerrumConfig.SCHEMA_VERSION)
                .append(" profile=").append(k.config().profile())
                .append(" budget=").append(k.config().cacheMemoryBudgetMiB()).append("MiB")
                .append(" clientPolicy=").append(k.config().clientNativePolicy())
                .append(" pulseHud=").append(k.config().hudPulseOverlayEnabled())
                .append(" strictDelegate=").append(k.config().strictCompatDelegation())
                .append(" passthrough=").append(k.isPassthrough()).append('\n');
        sb.append("Native: ").append(k.nativeBridge().status()).append('\n');
        sb.append("Adaptive: ").append(k.adaptive().summary()).append('\n');
        sb.append(String.format(Locale.ROOT,
                "Session Savings: cowShares=%d (~%.1f MiB avoided, detaches=%d), lightShardsPublished=%d\n",
                FerrumMemoryStats.cowShares(),
                FerrumMemoryStats.cowBytesSaved() / (1024.0 * 1024.0),
                FerrumMemoryStats.cowDetaches(),
                FerrumMemoryStats.lightShardsPublished()));
        sb.append("Companions: ").append(k.compatibility().detectedMods().isEmpty()
                ? "none" : k.compatibility().detectedMods()).append('\n');
        sb.append("Capabilities:\n");
        for (CompatibilityLedger.Entry e : k.compatibility().entries().values()) {
            sb.append("  - ").append(e.capability().id())
                    .append(": ").append(e.decision())
                    .append(" (").append(e.owner()).append(" - ").append(e.reason()).append(")\n");
        }
        return sb.toString().trim();
    }

    public static String shortNativeStatus(FerrumKernel k) {
        NativeBridge nb = k.nativeBridge();
        if (nb.isLoaded()) {
            String feats = NativeBridge.formatFeatures(nb.cpuFeatures());
            return "loaded ABI v" + nb.abiVersion() + " [" + feats + "]";
        }
        return "Java fallback";
    }

    private static void appendCapabilities(StringBuilder sb, CompatibilityLedger ledger) {
        List<String> active = new ArrayList<>();
        List<String> delegated = new ArrayList<>();
        List<String> disabled = new ArrayList<>();
        for (CompatibilityLedger.Entry e : ledger.entries().values()) {
            switch (e.decision()) {
                case FERRUM_ACTIVE -> active.add(e.capability().id());
                case DELEGATED -> delegated.add(e.capability().id() + "=" + e.owner());
                case DISABLED_BY_CONFIG, DISABLED_FOR_SAFETY -> disabled.add(e.capability().id());
            }
        }
        sb.append(", active=").append(active);
        if (!delegated.isEmpty()) {
            sb.append(", delegated=").append(delegated);
        }
        if (!disabled.isEmpty()) {
            sb.append(", disabled=").append(disabled);
        }
    }
}
