package dev.ferrum.client.gui;

import dev.ferrum.core.FerrumCommonRuntime;
import dev.ferrum.core.FerrumDiagnostics;
import dev.ferrum.compatibility.CompatibilityLedger;
import dev.ferrum.config.ClientNativePolicy;
import dev.ferrum.config.FerrumConfig;
import dev.ferrum.config.PerformanceProfile;
import dev.ferrum.core.FerrumKernel;
import dev.ferrum.nativebridge.NativeBridge;
import dev.ferrum.platform.FerrumPlatform;
import dev.ferrum.profiler.StutterDoctor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Lightweight, zero-dependency native Minecraft 26.3 configuration and compatibility screen.
 * Accessible via {@code /ferrumclient config} or optionally through Mod Menu.
 */
public final class FerrumConfigScreen extends Screen {
    private static final int TAB_OPTIONS = 0;
    private static final int TAB_STATUS = 1;

    private static final int HEADER_HEIGHT = 54;
    private static final int FOOTER_HEIGHT = 44;
    private static final int COL_WIDTH = 156;
    private static final int COL_GAP = 10;
    private static final int ROW_HEIGHT = 24;
    private static final int SCROLL_STEP = 18;

    private final Screen parent;
    private final FerrumKernel kernel;
    private final FerrumConfig sessionConfig;
    private FerrumConfig draft;

    private int activeTab = TAB_OPTIONS;
    private int scrollOffset = 0;
    private int contentHeight = 0;
    private StutterDoctor.Report cachedDoctorReport;
    private long lastDoctorRefreshNs = 0L;
    private long copiedFlashUntilNs = 0L;
    private Button copyReportButton;

    private final List<ScrolledWidget> scrolledWidgets = new ArrayList<>();
    private final List<SectionLabel> sectionLabels = new ArrayList<>();

    private record ScrolledWidget(AbstractWidget widget, int baseY) {}
    private record SectionLabel(Component text, int baseY, int color) {}

    public FerrumConfigScreen(Screen parent) {
        super(Component.translatable("ferrum.config.title"));
        this.parent = parent;
        this.kernel = FerrumCommonRuntime.ensureKernel();
        this.sessionConfig = this.kernel.config().copy();
        this.draft = loadDraftFromDisk(this.kernel, this.sessionConfig);
    }

    private static FerrumConfig loadDraftFromDisk(FerrumKernel kernel, FerrumConfig fallback) {
        if (kernel.configPath() != null && Files.exists(kernel.configPath())) {
            try (Reader reader = Files.newBufferedReader(kernel.configPath(), StandardCharsets.UTF_8)) {
                FerrumConfig disk = FerrumConfig.defaults();
                disk.readFrom(reader);
                return disk;
            } catch (IOException ignored) {
                // Fall back to active in-memory snapshot.
            }
        }
        return fallback.copy();
    }

    @Override
    protected void init() {
        clearWidgets();
        scrolledWidgets.clear();
        sectionLabels.clear();

        int centerX = this.width / 2;
        int tabWidth = 152;
        Button optionsTab = Button.builder(Component.translatable("ferrum.config.tab.options"), b -> switchTab(TAB_OPTIONS))
                .bounds(centerX - tabWidth - 3, 26, tabWidth, 20)
                .build();
        Button statusTab = Button.builder(Component.translatable("ferrum.config.tab.status"), b -> switchTab(TAB_STATUS))
                .bounds(centerX + 3, 26, tabWidth, 20)
                .build();
        optionsTab.active = (activeTab != TAB_OPTIONS);
        statusTab.active = (activeTab != TAB_STATUS);
        addRenderableWidget(optionsTab);
        addRenderableWidget(statusTab);

        if (activeTab == TAB_OPTIONS) {
            buildOptionsTab(centerX);
        } else {
            buildStatusMetrics();
        }

        clampAndApplyScroll();

        int footerY = this.height - 28;
        int btnW = 104;
        int gap = 6;
        int totalW = btnW * 3 + gap * 2;
        int startX = centerX - totalW / 2;
        if (activeTab == TAB_STATUS) {
            copyReportButton = addRenderableWidget(Button.builder(Component.translatable("ferrum.config.copy_report"), b -> copyDiagnosticsToClipboard())
                    .bounds(startX, footerY, btnW, 20).build());
        } else {
            copyReportButton = null;
            addRenderableWidget(Button.builder(Component.translatable("ferrum.config.reset"), b -> {
                this.draft = FerrumConfig.defaults();
                rebuildWidgets();
            }).bounds(startX, footerY, btnW, 20).build());
        }

        addRenderableWidget(Button.builder(Component.translatable("ferrum.config.save"), b -> saveAndClose())
                .bounds(startX + btnW + gap, footerY, btnW, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("ferrum.config.cancel"), b -> onClose())
                .bounds(startX + (btnW + gap) * 2, footerY, btnW, 20).build());
    }

    private void copyDiagnosticsToClipboard() {
        if (this.minecraft != null) {
            String report = FerrumDiagnostics.formatClipboardReport(kernel, "Client");
            this.minecraft.keyboardHandler.setClipboard(report);
            this.copiedFlashUntilNs = System.nanoTime() + 2_000_000_000L;
            if (this.copyReportButton != null) {
                this.copyReportButton.setMessage(Component.translatable("ferrum.config.copied").withStyle(ChatFormatting.GREEN));
            }
        }
    }

    private void switchTab(int tab) {
        if (this.activeTab != tab) {
            this.activeTab = tab;
            this.scrollOffset = 0;
            rebuildWidgets();
        }
    }

    private void buildOptionsTab(int centerX) {
        int leftX = centerX - COL_WIDTH - COL_GAP / 2;
        int rightX = centerX + COL_GAP / 2;
        int y = 8;

        sectionLabels.add(new SectionLabel(Component.translatable("ferrum.config.section.general"), y, 0xFF55FFFF));
        y += 14;

        // Row 1: Profile (restart) | Client Native Policy (live)
        addScrolled(CycleButton.builder((PerformanceProfile p) -> Component.literal(p.name()), draft.profile())
                .withValues(PerformanceProfile.values())
                .withTooltip(v -> Tooltip.create(Component.translatable("ferrum.config.profile.tooltip")))
                .create(leftX, y, COL_WIDTH, 20,
                        optionLabel("ferrum.config.profile", draft.profile() != sessionConfig.profile()),
                        (btn, val) -> {
                            draft.withProfile(val);
                            btn.setMessage(labeledValue("ferrum.config.profile", Component.literal(val.name()), val != sessionConfig.profile()));
                        }), y);

        addScrolled(CycleButton.builder((ClientNativePolicy p) -> Component.literal(p.name()), draft.clientNativePolicy())
                .withValues(ClientNativePolicy.values())
                .withTooltip(v -> Tooltip.create(Component.translatable("ferrum.config.client_native_policy.tooltip")))
                .create(rightX, y, COL_WIDTH, 20,
                        Component.translatable("ferrum.config.client_native_policy"),
                        (btn, val) -> draft.setClientNativePolicy(val)), y);
        y += ROW_HEIGHT;

        // Row 2: Cache Memory Budget (restart) | F3 Debug Info (live)
        Set<Integer> budgetSet = new LinkedHashSet<>(List.of(4, 8, 16, 32));
        budgetSet.add(draft.cacheMemoryBudgetMiB());
        List<Integer> budgets = new ArrayList<>(budgetSet);
        budgets.sort(Integer::compareTo);

        addScrolled(CycleButton.builder((Integer mib) -> Component.literal(mib + " MiB"), draft.cacheMemoryBudgetMiB())
                .withValues(budgets)
                .withTooltip(v -> Tooltip.create(Component.translatable("ferrum.config.cache_budget.tooltip")))
                .create(leftX, y, COL_WIDTH, 20,
                        optionLabel("ferrum.config.cache_budget", draft.cacheMemoryBudgetMiB() != sessionConfig.cacheMemoryBudgetMiB()),
                        (btn, val) -> {
                            draft.withCacheMemoryBudgetMiB(val);
                            btn.setMessage(labeledValue("ferrum.config.cache_budget", Component.literal(val + " MiB"), val != sessionConfig.cacheMemoryBudgetMiB()));
                        }), y);

        addBoolToggle(rightX, y, "ferrum.config.hud_f3", "ferrum.config.hud_f3.tooltip",
                draft.hudF3InfoEnabled(), sessionConfig.hudF3InfoEnabled(), false, draft::setHudF3InfoEnabled);
        y += ROW_HEIGHT;

        // Row 3: Pulse Mini-HUD (live) | HUD Frametime Graph (live)
        addBoolToggle(leftX, y, "ferrum.config.hud_pulse", "ferrum.config.hud_pulse.tooltip",
                draft.hudPulseOverlayEnabled(), sessionConfig.hudPulseOverlayEnabled(), false, draft::setHudPulseOverlayEnabled);
        addBoolToggle(rightX, y, "ferrum.config.hud_sparkline", "ferrum.config.hud_sparkline.tooltip",
                draft.hudPulseSparklineEnabled(), sessionConfig.hudPulseSparklineEnabled(), false, draft::setHudPulseSparklineEnabled);
        y += ROW_HEIGHT;

        // Row 4: Telemetry (live) | Periodic Telemetry Log (live)
        addBoolToggle(leftX, y, "ferrum.config.telemetry", "ferrum.config.telemetry.tooltip",
                draft.telemetryEnabled(), sessionConfig.telemetryEnabled(), false, draft::setTelemetryEnabled);
        addBoolToggle(rightX, y, "ferrum.config.telemetry_log", "ferrum.config.telemetry_log.tooltip",
                draft.telemetryPeriodicLog(), sessionConfig.telemetryPeriodicLog(), false, draft::setTelemetryPeriodicLog);
        y += ROW_HEIGHT;

        // Row 5: Adaptive Dispatch (live)
        addBoolToggle(leftX, y, "ferrum.config.adaptive", "ferrum.config.adaptive.tooltip",
                draft.adaptiveExecutionEnabled(), sessionConfig.adaptiveExecutionEnabled(), false, draft::setAdaptiveExecutionEnabled);
        y += ROW_HEIGHT + 8;

        // Section 2: Optimization modules (restart required)
        sectionLabels.add(new SectionLabel(Component.translatable("ferrum.config.section.optimizations"), y, 0xFFFFAA00));
        y += 14;

        addBoolToggle(leftX, y, "ferrum.config.opt.render", "ferrum.config.opt.render.tooltip",
                draft.renderCullingOptimizationEnabled(), sessionConfig.renderCullingOptimizationEnabled(), true, draft::withRenderCullingOptimizationEnabled);
        addBoolToggle(rightX, y, "ferrum.config.opt.worldgen", "ferrum.config.opt.worldgen.tooltip",
                draft.worldgenNoiseOptimizationEnabled(), sessionConfig.worldgenNoiseOptimizationEnabled(), true, draft::withWorldgenNoiseOptimizationEnabled);
        y += ROW_HEIGHT;

        addBoolToggle(leftX, y, "ferrum.config.opt.light", "ferrum.config.opt.light.tooltip",
                draft.chunkLightOptimizationEnabled(), sessionConfig.chunkLightOptimizationEnabled(), true, draft::withChunkLightOptimizationEnabled);
        addBoolToggle(rightX, y, "ferrum.config.opt.biome", "ferrum.config.opt.biome.tooltip",
                draft.biomeOptimizationEnabled(), sessionConfig.biomeOptimizationEnabled(), true, draft::withBiomeOptimizationEnabled);
        y += ROW_HEIGHT;

        addBoolToggle(leftX, y, "ferrum.config.opt.shape", "ferrum.config.opt.shape.tooltip",
                draft.shapeCacheEnabled(), sessionConfig.shapeCacheEnabled(), true, draft::withShapeCacheEnabled);
        addBoolToggle(rightX, y, "ferrum.config.opt.memory", "ferrum.config.opt.memory.tooltip",
                draft.memoryOptimizationEnabled(), sessionConfig.memoryOptimizationEnabled(), true, draft::withMemoryOptimizationEnabled);
        y += ROW_HEIGHT;

        addBoolToggle(leftX, y, "ferrum.config.compat.strict", "ferrum.config.compat.strict.tooltip",
                draft.strictCompatDelegation(), sessionConfig.strictCompatDelegation(), true, draft::withStrictCompatDelegation);
        y += ROW_HEIGHT + 10;

        this.contentHeight = y;
    }

    private void buildStatusMetrics() {
        int rows = kernel.compatibility().entries().size();
        this.contentHeight = 148 + rows * 22 + 16;
    }

    private void addBoolToggle(
            int x, int y,
            String labelKey, String tooltipKey,
            boolean current, boolean sessionVal,
            boolean restartRequired,
            Consumer<Boolean> setter
    ) {
        boolean dirty = restartRequired && current != sessionVal;
        CycleButton<Boolean> button = CycleButton.onOffBuilder(current)
                .withTooltip(v -> Tooltip.create(Component.translatable(tooltipKey)))
                .create(x, y, COL_WIDTH, 20, optionLabel(labelKey, dirty), (btn, val) -> {
                    setter.accept(val);
                    if (restartRequired) {
                        Component status = Component.translatable(val ? "options.on" : "options.off");
                        btn.setMessage(labeledValue(labelKey, status, val != sessionVal));
                    }
                });
        addScrolled(button, y);
    }

    private void addScrolled(AbstractWidget widget, int baseY) {
        addWidget(widget);
        scrolledWidgets.add(new ScrolledWidget(widget, baseY));
    }

    private static Component optionLabel(String key, boolean restartDirty) {
        MutableComponent base = Component.translatable(key);
        if (restartDirty) {
            return base.append(Component.translatable("ferrum.config.restart_badge")).withStyle(ChatFormatting.YELLOW);
        }
        return base;
    }

    private static Component labeledValue(String key, Component value, boolean restartDirty) {
        MutableComponent msg = Component.translatable(key);
        if (restartDirty) {
            msg.append(Component.translatable("ferrum.config.restart_badge"));
            msg.withStyle(ChatFormatting.YELLOW);
        }
        return msg.append(Component.literal(": ")).append(value);
    }

    private int contentTop() {
        return HEADER_HEIGHT;
    }

    private int contentBottom() {
        return Math.max(HEADER_HEIGHT + 40, this.height - FOOTER_HEIGHT);
    }

    private int maxScroll() {
        int viewH = contentBottom() - contentTop();
        return Math.max(0, contentHeight - viewH);
    }

    private void clampAndApplyScroll() {
        int max = maxScroll();
        if (scrollOffset < 0) scrollOffset = 0;
        if (scrollOffset > max) scrollOffset = max;
        int top = contentTop();
        int bottom = contentBottom();
        for (ScrolledWidget sw : scrolledWidgets) {
            int screenY = top + sw.baseY() - scrollOffset;
            sw.widget().setY(screenY);
            boolean inView = screenY + sw.widget().getHeight() > top && screenY < bottom;
            boolean clickable = screenY + 4 >= top && screenY + sw.widget().getHeight() - 4 <= bottom;
            sw.widget().visible = inView;
            sw.widget().active = clickable;
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScroll() > 0 && mouseY >= contentTop() && mouseY <= contentBottom()) {
            scrollOffset -= (int) Math.round(scrollY * SCROLL_STEP);
            clampAndApplyScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        int top = contentTop();
        int bottom = contentBottom();
        int centerX = this.width / 2;

        // Title
        graphics.centeredText(this.font, this.title, centerX, 10, 0xFFFFD166);

        // Darkened scroll band with crisp cyan/amber divider hairlines
        graphics.fill(0, top, this.width, bottom, 0x66060914);
        graphics.fill(0, top, this.width, top + 1, 0xAA00E5FF);
        graphics.fill(0, bottom - 1, this.width, bottom, 0xAAFF9F1C);

        boolean pointerInBand = mouseY >= top && mouseY <= bottom;
        int effMouseX = pointerInBand ? mouseX : -1;
        int effMouseY = pointerInBand ? mouseY : -1;

        graphics.enableScissor(0, top + 1, this.width, bottom - 1);
        if (activeTab == TAB_OPTIONS) {
            int leftX = centerX - COL_WIDTH - COL_GAP / 2;
            for (SectionLabel lbl : sectionLabels) {
                int sy = top + lbl.baseY() - scrollOffset;
                graphics.text(this.font, lbl.text(), leftX, sy, lbl.color(), true);
            }
            for (ScrolledWidget sw : scrolledWidgets) {
                if (sw.widget().visible) {
                    sw.widget().extractRenderState(graphics, effMouseX, effMouseY, delta);
                }
            }
        } else {
            renderStatusTab(graphics, centerX, top);
        }
        graphics.disableScissor();

        // Thin scrollbar when overflowing
        int max = maxScroll();
        if (max > 0) {
            int trackX = Math.min(this.width - 8, centerX + COL_WIDTH + COL_GAP / 2 + 8);
            int trackTop = top + 4;
            int trackH = Math.max(16, (bottom - top) - 8);
            int thumbH = Math.max(20, (int) ((long) trackH * (bottom - top) / Math.max(1, contentHeight)));
            int thumbY = trackTop + (int) ((long) (trackH - thumbH) * scrollOffset / max);
            graphics.fill(trackX, trackTop, trackX + 4, trackTop + trackH, 0x55FFFFFF);
            graphics.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, 0xCC00E5FF);
        }

        // Restart reminder hint above footer buttons when needed
        if (activeTab == TAB_OPTIONS && draft.differsInRestartRequiredOptions(sessionConfig)) {
            graphics.centeredText(this.font, Component.translatable("ferrum.config.restart_notice"),
                    centerX, this.height - 40, 0xFFFFFF55);
        }
    }

    private void renderStatusTab(GuiGraphicsExtractor graphics, int centerX, int top) {
        if (copyReportButton != null && copiedFlashUntilNs > 0L && System.nanoTime() > copiedFlashUntilNs) {
            copiedFlashUntilNs = 0L;
            copyReportButton.setMessage(Component.translatable("ferrum.config.copy_report"));
        }

        long now = System.nanoTime();
        if (cachedDoctorReport == null || now - lastDoctorRefreshNs >= 500_000_000L) {
            lastDoctorRefreshNs = now;
            cachedDoctorReport = StutterDoctor.diagnose(kernel.pulse().captureSnapshot(), kernel);
        }
        StutterDoctor.Report rep = cachedDoctorReport;

        int panelW = Math.min(this.width - 28, COL_WIDTH * 2 + COL_GAP);
        int leftX = centerX - panelW / 2;
        int rightX = leftX + panelW;
        int y = top + 8 - scrollOffset;

        // Live Session Impact & Modpack Synergy card
        int cardH = 54;
        graphics.fill(leftX - 3, y, rightX + 3, y + cardH, 0xCC0B1124);
        graphics.outline(leftX - 3, y, panelW + 6, cardH, 0x8800E5FF);
        graphics.fill(leftX - 2, y, rightX + 2, y + 1, 0xCC00E5FF);

        int cy = y + 5;
        int healthColor = switch (rep.health()) {
            case EXCELLENT -> 0xFF55FF55;
            case GOOD -> 0xFF55FFFF;
            case ATTENTION -> 0xFFFFD166;
        };
        Component healthBadge = Component.translatable(
                "ferrum.doctor.health." + rep.health().name().toLowerCase(Locale.ROOT));
        graphics.text(this.font, Component.translatable("ferrum.status.live_impact_header"), leftX + 2, cy, 0xFF00E5FF, true);
        graphics.text(this.font, healthBadge, rightX - 2 - this.font.width(healthBadge), cy, healthColor, true);
        cy += 12;

        String pulseLine = rep.averageFps() > 0.0
                ? String.format(Locale.ROOT, "FPS %.0f  |  1%% Low %.0f  |  P99 %.1fms  |  Heap %d%%",
                rep.averageFps(), rep.onePercentLowFps(), rep.p99Ms(), rep.heapPercent())
                : Component.translatable("ferrum.status.live_collecting").getString();
        graphics.text(this.font, this.font.plainSubstrByWidth(pulseLine, panelW - 4), leftX + 2, cy, 0xFFF8FAFC, true);
        cy += 11;

        String savingsLine = Component.translatable("ferrum.status.live_savings",
                String.format(Locale.ROOT, "%,d", rep.cowShares()),
                String.format(Locale.ROOT, "%.1f", rep.cowMiBSaved()),
                String.format(Locale.ROOT, "%,d", rep.lightShardsPublished())).getString();
        graphics.text(this.font, this.font.plainSubstrByWidth(savingsLine, panelW - 4), leftX + 2, cy, 0xFF7DD3FC, false);
        cy += 11;

        Map<String, String> mods = kernel.compatibility().detectedMods();
        Component synergyLine = mods.isEmpty()
                ? Component.translatable("ferrum.status.synergy_standalone")
                : Component.translatable("ferrum.status.synergy_modpack", String.join(", ", mods.keySet()));
        graphics.text(this.font, this.font.plainSubstrByWidth(synergyLine.getString(), panelW - 4),
                leftX + 2, cy, mods.isEmpty() ? 0xFF55FF55 : 0xFFFFD166, false);

        y += cardH + 10;

        Component verLine = Component.translatable("ferrum.status.version",
                FerrumKernel.VERSION + " (" + FerrumPlatform.get().loaderName() + ")",
                kernel.config().profile().name(),
                String.valueOf(kernel.config().cacheMemoryBudgetMiB()));
        graphics.text(this.font, verLine, leftX, y, 0xFFFFFFFF, true);
        y += 13;

        NativeBridge nb = kernel.nativeBridge();
        Component nativeLine = nb.isLoaded()
                ? Component.translatable("ferrum.status.native_loaded",
                String.valueOf(nb.abiVersion()), NativeBridge.formatFeatures(nb.cpuFeatures()))
                : Component.translatable("ferrum.status.native_fallback", nb.status());
        graphics.text(this.font, nativeLine, leftX, y, nb.isLoaded() ? 0xFF55FF55 : 0xFF55FFFF, true);
        y += 13;

        Component guardLine = Component.translatable("ferrum.status.boost_guard",
                kernel.adaptive().isClientBoostGuardActive() ? "ON" : "OFF",
                kernel.config().clientNativePolicy().name());
        graphics.text(this.font, guardLine, leftX, y, 0xFFDDDDDD, true);
        y += 13;

        String modsText = mods.isEmpty() ? Component.translatable("ferrum.status.none").getString() : mods.toString();
        graphics.text(this.font, this.font.plainSubstrByWidth(
                Component.translatable("ferrum.status.companions", modsText).getString(), panelW), leftX, y, 0xFFE5C07B, true);
        y += 17;

        graphics.text(this.font, Component.translatable("ferrum.status.capabilities_header"), leftX, y, 0xFF55FFFF, true);
        y += 12;
        graphics.fill(leftX, y, rightX, y + 1, 0x66FFFFFF);
        y += 5;

        int rowIdx = 0;
        for (CompatibilityLedger.Entry e : kernel.compatibility().entries().values()) {
            if ((rowIdx & 1) == 0) {
                graphics.fill(leftX - 3, y - 2, rightX + 3, y + 19, 0x26FFFFFF);
            }
            int color = switch (e.decision()) {
                case FERRUM_ACTIVE -> 0xFF55FF55;
                case DELEGATED -> 0xFFFFFF55;
                case DISABLED_BY_CONFIG -> 0xFFAAAAAA;
                case DISABLED_FOR_SAFETY -> 0xFFFF5555;
            };
            Component badge = switch (e.decision()) {
                case FERRUM_ACTIVE -> Component.translatable("ferrum.status.decision.active");
                case DELEGATED -> Component.translatable("ferrum.status.decision.delegated", e.owner());
                case DISABLED_BY_CONFIG -> Component.translatable("ferrum.status.decision.disabled");
                case DISABLED_FOR_SAFETY -> Component.translatable("ferrum.status.decision.safety");
            };
            graphics.text(this.font, e.capability().id(), leftX, y, 0xFFFFFFFF, true);
            int badgeW = this.font.width(badge);
            graphics.text(this.font, badge, rightX - badgeW, y, color, true);
            String reason = this.font.plainSubstrByWidth(e.reason(), panelW);
            graphics.text(this.font, reason, leftX, y + 9, 0xFF9AA3B2, false);
            y += 22;
            rowIdx++;
        }
    }

    private void saveAndClose() {
        boolean needsRestart = draft.differsInRestartRequiredOptions(sessionConfig);
        try {
            if (kernel.configPath() != null) {
                draft.save(kernel.configPath());
            }
            FerrumConfig live = kernel.config();
            live.setClientNativePolicy(draft.clientNativePolicy());
            live.setHudF3InfoEnabled(draft.hudF3InfoEnabled());
            live.setHudPulseOverlayEnabled(draft.hudPulseOverlayEnabled());
            live.setHudPulseSparklineEnabled(draft.hudPulseSparklineEnabled());
            live.setTelemetryEnabled(draft.telemetryEnabled());
            live.setTelemetryPeriodicLog(draft.telemetryPeriodicLog());
            live.setAdaptiveExecutionEnabled(draft.adaptiveExecutionEnabled());
            kernel.applyLiveConfig();

            sendClientMessage(needsRestart
                    ? Component.translatable("ferrum.config.saved_restart").withStyle(ChatFormatting.YELLOW)
                    : Component.translatable("ferrum.config.saved").withStyle(ChatFormatting.GREEN));
        } catch (IOException e) {
            sendClientMessage(Component.translatable("ferrum.config.save_failed", e.getMessage())
                    .withStyle(ChatFormatting.RED));
        }
        onClose();
    }

    private void sendClientMessage(Component msg) {
        if (this.minecraft != null && this.minecraft.level != null) {
            this.minecraft.gui.chatListener().handleSystemMessage(msg, false);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }
}
