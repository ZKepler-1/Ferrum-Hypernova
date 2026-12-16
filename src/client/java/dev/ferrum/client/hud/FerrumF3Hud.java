package dev.ferrum.client.hud;

import dev.ferrum.compatibility.Capability;
import dev.ferrum.compatibility.CompatibilityLedger;
import dev.ferrum.core.FerrumKernel;
import dev.ferrum.nativebridge.NativeBridge;

import java.util.ArrayList;
import java.util.List;

/**
 * Zero-allocation cached single-line F3 debug screen summary.
 * Rebuilds the cached string only when {@link FerrumKernel#stateRevision()} advances
 * (config saved or client AVX2 boost-guard edge toggled).
 */
public final class FerrumF3Hud {
    private static int cachedRevision = Integer.MIN_VALUE;
    private static String cachedLine = null;

    private FerrumF3Hud() {}

    public static String lineOrNull() {
        FerrumKernel k = FerrumKernel.getOrNull();
        if (k == null || !k.config().hudF3InfoEnabled()) {
            return null;
        }
        int rev = k.stateRevision();
        if (rev == cachedRevision) {
            return cachedLine;
        }
        String built = buildLine(k);
        cachedLine = built;
        cachedRevision = rev;
        return built;
    }

    static String buildLine(FerrumKernel k) {
        if (k.isPassthrough()) {
            return "Ferrum " + FerrumKernel.VERSION + " [PASSTHROUGH]";
        }
        StringBuilder sb = new StringBuilder(96);
        sb.append("Ferrum ").append(FerrumKernel.VERSION)
                .append(" [").append(k.config().profile().name()).append("] | ");

        CompatibilityLedger ledger = k.compatibility();
        CompatibilityLedger.Entry renderEntry = ledger.entry(Capability.CHUNK_RENDER);
        if (renderEntry != null && renderEntry.decision() == CompatibilityLedger.Decision.DELEGATED) {
            List<String> parts = new ArrayList<>(4);
            if (k.config().worldgenNoiseOptimizationEnabled()) {
                parts.add("World");
            }
            if (ledger.isFerrumActive(Capability.CHUNK_LIGHT)) {
                parts.add("Light");
            }
            if (ledger.isFerrumActive(Capability.MEMORY_DEDUP)) {
                parts.add("CoW");
            }
            if (parts.isEmpty() && ledger.isFerrumActive(Capability.BIOME_QUERY)) {
                parts.add("Biome");
            }
            sb.append(parts.isEmpty() ? "Standby" : String.join("+", parts));
            String owner = capitalize(renderEntry.owner());
            sb.append(" (Render: ").append(owner).append(')');
        } else {
            boolean directRender = renderEntry != null && renderEntry.decision() == CompatibilityLedger.Decision.FERRUM_ACTIVE;
            sb.append(directRender ? "RenderPearl Direct" : "Vanilla Render");
            sb.append(" | ").append(describeComputeMode(k));
        }
        return sb.toString();
    }

    private static String describeComputeMode(FerrumKernel k) {
        NativeBridge nb = k.nativeBridge();
        if (k.adaptive().isClientBoostGuardActive()) {
            return "Java Fast (Boost Guard)";
        }
        if (nb.isLoaded()) {
            return nb.hasAvx2()
                    ? "Rust AVX2 ABI v" + nb.abiVersion()
                    : "Rust Native ABI v" + nb.abiVersion();
        }
        return "Java Fallback";
    }

    private static String capitalize(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "External";
        }
        return Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
    }
}
