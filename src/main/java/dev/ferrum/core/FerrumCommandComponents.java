package dev.ferrum.core;

import dev.ferrum.compatibility.CompatibilityLedger;
import dev.ferrum.memory.FerrumMemoryStats;
import dev.ferrum.profiler.PulseEngine;
import dev.ferrum.profiler.StutterDoctor;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.Locale;
import java.util.Map;

/**
 * Shared color-formatted chat builders for {@code /ferrum} and {@code /ferrumclient},
 * including a one-click {@link ClickEvent.CopyToClipboard} diagnostics button.
 */
public final class FerrumCommandComponents {
    private FerrumCommandComponents() {}

    public static MutableComponent formatStatus(FerrumKernel k, String sideLabel) {
        String headerKey = "Client".equals(sideLabel) ? "ferrum.cmd.client_status.header" : "ferrum.cmd.status.header";
        String headerFallback = "Client".equals(sideLabel) ? "[Ferrum Client %s]" : "[Ferrum Hypernova %s]";
        MutableComponent root = Component.translatableWithFallback(headerKey, headerFallback, FerrumKernel.VERSION)
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                .append(Component.literal(" "))
                .append(copyDiagnosticsButton(k, sideLabel));

        root.append(Component.literal("\n  Profile: ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(k.config().profile().name()).withStyle(ChatFormatting.AQUA))
                .append(Component.literal(" | Budget: ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(k.config().cacheMemoryBudgetMiB() + " MiB").withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" | Policy: ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(k.config().clientNativePolicy().name()).withStyle(ChatFormatting.WHITE));
        if (k.isPassthrough()) {
            root.append(Component.literal(" | PASSTHROUGH").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
        }

        root.append(Component.literal("\n  Native: ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(k.nativeBridge().status())
                        .withStyle(k.nativeBridge().isLoaded() ? ChatFormatting.GREEN : ChatFormatting.AQUA));

        root.append(Component.literal("\n  Modules: ").withStyle(ChatFormatting.GRAY));
        boolean first = true;
        for (ModuleRegistry.Status s : k.modules().statuses()) {
            if (!first) {
                root.append(Component.literal(", ").withStyle(ChatFormatting.DARK_GRAY));
            }
            first = false;
            ChatFormatting color = switch (s.state()) {
                case ACTIVE -> ChatFormatting.GREEN;
                case SKIPPED -> ChatFormatting.GRAY;
                case FAILED -> ChatFormatting.RED;
                case REGISTERED, STOPPED -> ChatFormatting.YELLOW;
            };
            root.append(Component.literal(s.id() + "=").withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(s.state().name()).withStyle(color));
        }

        root.append(Component.literal("\n  Adaptive: ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(k.adaptive().summary()).withStyle(ChatFormatting.WHITE));

        Map<String, String> mods = k.compatibility().detectedMods();
        root.append(Component.literal("\n  Companions: ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(mods.isEmpty() ? "none" : mods.toString())
                        .withStyle(mods.isEmpty() ? ChatFormatting.DARK_GRAY : ChatFormatting.YELLOW));

        int active = 0;
        int delegated = 0;
        int disabled = 0;
        for (CompatibilityLedger.Entry e : k.compatibility().entries().values()) {
            switch (e.decision()) {
                case FERRUM_ACTIVE -> active++;
                case DELEGATED -> delegated++;
                case DISABLED_BY_CONFIG, DISABLED_FOR_SAFETY -> disabled++;
            }
        }
        root.append(Component.literal("\n  Capabilities: ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(active + " active").withStyle(ChatFormatting.GREEN))
                .append(Component.literal(", ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.literal(delegated + " delegated").withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(", ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.literal(disabled + " disabled").withStyle(ChatFormatting.GRAY));
        return root;
    }

    public static MutableComponent formatCompat(FerrumKernel k, String sideLabel) {
        MutableComponent root = Component.translatableWithFallback("ferrum.cmd.compat.header", "[Ferrum Compatibility Ledger]")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                .append(Component.literal(" "))
                .append(copyDiagnosticsButton(k, sideLabel));

        for (CompatibilityLedger.Entry e : k.compatibility().entries().values()) {
            ChatFormatting color = switch (e.decision()) {
                case FERRUM_ACTIVE -> ChatFormatting.GREEN;
                case DELEGATED -> ChatFormatting.YELLOW;
                case DISABLED_BY_CONFIG -> ChatFormatting.GRAY;
                case DISABLED_FOR_SAFETY -> ChatFormatting.RED;
            };
            root.append(Component.literal("\n  " + e.capability().id()).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(" -> ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal(e.decision().name()).withStyle(color))
                    .append(Component.literal(" (" + e.owner() + ": " + e.reason() + ")").withStyle(ChatFormatting.GRAY));
        }
        return root;
    }

    public static MutableComponent formatServerPulse(PulseEngine.Snapshot s) {
        ChatFormatting msptColor = s.tickStats().averageMs() <= 25.0 ? ChatFormatting.GREEN
                : (s.tickStats().averageMs() <= 40.0 ? ChatFormatting.YELLOW : ChatFormatting.RED);
        return Component.translatableWithFallback("ferrum.cmd.pulse.header", "[Ferrum Pulse]")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                .append(Component.literal(" MSPT ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(String.format(Locale.ROOT, "avg=%.2fms", s.tickStats().averageMs())).withStyle(msptColor))
                .append(Component.literal(String.format(Locale.ROOT,
                        " med=%.2fms p95=%.2fms p99=%.2fms (%d ticks)",
                        s.tickStats().medianMs(), s.tickStats().p95Ms(), s.tickStats().p99Ms(), s.tickStats().count()))
                        .withStyle(ChatFormatting.WHITE))
                .append(Component.literal(String.format(Locale.ROOT,
                        " | Heap=%d/%d MiB | Direct=%d MiB | GC=%d (%dms) | ",
                        s.memory().heapUsedMiB(), s.memory().heapMaxBytes() / (1024L * 1024L),
                        s.memory().directUsedMiB(), s.memory().gcCount(), s.memory().gcTimeMs()))
                        .withStyle(ChatFormatting.GRAY))
                .append(Component.literal(s.bottleneck()).withStyle(bottleneckColor(s.bottleneck())));
    }

    public static MutableComponent formatClientPulse(PulseEngine.Snapshot s) {
        MutableComponent root = Component.translatableWithFallback("ferrum.cmd.client_pulse.header", "[Ferrum Client Pulse]")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                .append(Component.literal(" FPS ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(String.format(Locale.ROOT, "avg=%.1f", s.frameStats().averageFps())).withStyle(ChatFormatting.GREEN))
                .append(Component.literal(String.format(Locale.ROOT,
                        " med=%.1f 1%%low=%.1f", s.frameStats().medianFps(), s.frameStats().onePercentLowFps()))
                        .withStyle(ChatFormatting.AQUA))
                .append(Component.literal(String.format(Locale.ROOT,
                        " | p95=%.2fms p99=%.2fms | sections=%d (avg=%.2fms) | heap=%d MiB | ",
                        s.frameStats().p95Ms(), s.frameStats().p99Ms(),
                        s.totalSectionCompiles(), s.sectionCompileStats().averageMs(),
                        s.memory().heapUsedMiB()))
                        .withStyle(ChatFormatting.GRAY))
                .append(Component.literal(s.bottleneck()).withStyle(bottleneckColor(s.bottleneck())));
        long cowShares = FerrumMemoryStats.cowShares();
        long lightShards = FerrumMemoryStats.lightShardsPublished();
        if (cowShares > 0L || lightShards > 0L) {
            double cowMiB = FerrumMemoryStats.cowBytesSaved() / (1024.0 * 1024.0);
            root.append(Component.literal(String.format(Locale.ROOT,
                    "\n  Session savings: %,d CoW shares (~%.1f MiB avoided) | %,d light shards published",
                    cowShares, cowMiB, lightShards)).withStyle(ChatFormatting.DARK_AQUA));
        }
        return root;
    }

    public static MutableComponent formatDoctor(FerrumKernel k, PulseEngine.Snapshot s, String sideLabel) {
        StutterDoctor.Report r = StutterDoctor.diagnose(s, k);
        ChatFormatting healthColor = switch (r.health()) {
            case EXCELLENT -> ChatFormatting.GREEN;
            case GOOD -> ChatFormatting.AQUA;
            case ATTENTION -> ChatFormatting.YELLOW;
        };
        Component healthBadge = Component.translatableWithFallback(
                "ferrum.doctor.health." + r.health().name().toLowerCase(Locale.ROOT),
                r.health().name()
        ).withStyle(healthColor, ChatFormatting.BOLD);

        MutableComponent root = Component.translatableWithFallback("ferrum.cmd.doctor.header", "[Ferrum Stutter Doctor]")
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                .append(Component.literal(" "))
                .append(healthBadge)
                .append(Component.literal(" "))
                .append(copyDiagnosticsButton(k, sideLabel));

        root.append(Component.literal("\n  ").withStyle(ChatFormatting.GRAY))
                .append(Component.translatable(r.summaryKey()).withStyle(ChatFormatting.WHITE));

        root.append(Component.literal(String.format(Locale.ROOT,
                "\n  FPS avg=%.1f | 1%%low=%.1f | med=%.2fms | p99=%.2fms | MSPT=%.2fms",
                r.averageFps(), r.onePercentLowFps(), r.medianMs(), r.p99Ms(), r.averageMspt()))
                .withStyle(ChatFormatting.AQUA));

        root.append(Component.literal(String.format(Locale.ROOT,
                "\n  Heap %d/%d MiB (%d%%) | GC=%d (%dms) | CoW=%,d (~%.1f MiB) | Light=%,d",
                r.heapUsedMiB(), r.heapMaxMiB(), r.heapPercent(),
                r.gcCount(), r.gcTimeMs(), r.cowShares(), r.cowMiBSaved(), r.lightShardsPublished()))
                .withStyle(ChatFormatting.GRAY));

        root.append(Component.literal("\n  Tip: ").withStyle(ChatFormatting.GOLD))
                .append(Component.translatable(r.tipKey()).withStyle(ChatFormatting.YELLOW));
        return root;
    }

    public static MutableComponent copyDiagnosticsButton(FerrumKernel k, String sideLabel) {
        String report = FerrumDiagnostics.formatClipboardReport(k, sideLabel);
        Component hover = Component.translatableWithFallback(
                "ferrum.cmd.copy_diag.hover",
                "Click to copy Ferrum diagnostics for bug reports"
        );
        Style style = Style.EMPTY
                .withColor(ChatFormatting.AQUA)
                .withUnderlined(true)
                .withClickEvent(new ClickEvent.CopyToClipboard(report))
                .withHoverEvent(new HoverEvent.ShowText(hover));
        return Component.translatableWithFallback("ferrum.cmd.copy_diag", "[Copy Diagnostics]").setStyle(style);
    }

    private static ChatFormatting bottleneckColor(String bottleneck) {
        return "BALANCED".equals(bottleneck) ? ChatFormatting.GREEN : ChatFormatting.YELLOW;
    }
}
