package dev.ferrum.core;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.ferrum.benchmark.ServerBenchmarkSuite;
import dev.ferrum.benchmark.ServerStressSuite;
import dev.ferrum.cache.BiomeQueryCache;
import dev.ferrum.platform.FerrumPlatform;
import dev.ferrum.profiler.PulseEngine;
import dev.ferrum.worldgen.MaterialDensityBufferPool;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Loader-agnostic common runtime orchestrator shared verbatim by Fabric and NeoForge adapters.
 */
public final class FerrumCommonRuntime {
    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum");

    private FerrumCommonRuntime() {}

    public static FerrumKernel ensureKernel() {
        FerrumPlatform.Adapter platform = FerrumPlatform.get();
        Path configPath = platform.configDir().resolve("ferrum-hypernova.properties");
        return FerrumKernel.bootstrap(configPath, platform::modVersion);
    }

    public static void onServerChunkLoad(boolean generated) {
        if (!generated) {
            BiomeQueryCache.bumpServerEpoch();
        }
    }

    public static void onServerChunkUnload() {
        BiomeQueryCache.bumpServerEpoch();
    }

    public static void onServerStopped() {
        BiomeQueryCache.clearAll();
        MaterialDensityBufferPool.clearAll();
    }

    public static void onServerStarted(MinecraftServer server) {
        if (!server.isDedicatedServer()) {
            return;
        }
        String benchLabel = System.getProperty(
                "ferrum.autoServerBench",
                System.getenv().getOrDefault("FERRUM_AUTO_SERVER_BENCH", "")
        ).trim();
        if (!benchLabel.isEmpty()) {
            int trials = Integer.parseInt(System.getProperty(
                    "ferrum.autoServerBenchTrials",
                    System.getenv().getOrDefault("FERRUM_AUTO_SERVER_BENCH_TRIALS", "5")
            ).trim());
            server.execute(() -> {
                try {
                    Path reportsDir = FerrumPlatform.get().gameDir().resolve("reports");
                    ServerBenchmarkSuite.SuiteReport report =
                            ServerBenchmarkSuite.run(server.overworld(), reportsDir, benchLabel, Math.max(1, trials));
                    LOGGER.info("{}", report.formatSummary());
                    FerrumKernel k = FerrumKernel.getOrNull();
                    if (k != null && !k.isPassthrough()) {
                        LOGGER.info("[Ferrum/Adaptive] Bench summary: {}", k.adaptive().summary());
                    }
                } catch (Throwable t) {
                    LOGGER.error("[Ferrum/Bench] Automated server benchmark failed", t);
                } finally {
                    server.halt(false);
                }
            });
            return;
        }

        String stressLabel = System.getProperty(
                "ferrum.autoStress",
                System.getenv().getOrDefault("FERRUM_AUTO_STRESS", "")
        ).trim();
        if (!stressLabel.isEmpty()) {
            server.execute(() -> {
                try {
                    Path reportsDir = FerrumPlatform.get().gameDir().resolve("reports");
                    ServerStressSuite.StressReport report = ServerStressSuite.run(server, reportsDir, stressLabel);
                    LOGGER.info("{}", report.formatSummary());
                    FerrumKernel k = FerrumKernel.getOrNull();
                    if (k != null && !k.isPassthrough()) {
                        LOGGER.info("[Ferrum/Adaptive] Stress summary: {}", k.adaptive().summary());
                    }
                } catch (Throwable t) {
                    LOGGER.error("[Ferrum/Stress] Stress suite failed", t);
                    throw (t instanceof RuntimeException re) ? re : new RuntimeException(t);
                } finally {
                    server.halt(false);
                }
            });
        }
    }

    public static void registerServerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("ferrum")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("status").executes(ctx -> {
                    ctx.getSource().sendSuccess(
                            () -> FerrumCommandComponents.formatStatus(ensureKernel(), "Server"), false);
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("compat").executes(ctx -> {
                    ctx.getSource().sendSuccess(
                            () -> FerrumCommandComponents.formatCompat(ensureKernel(), "Server"), false);
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("pulse").executes(ctx -> {
                    PulseEngine.Snapshot s = ensureKernel().pulse().captureSnapshot();
                    ctx.getSource().sendSuccess(() -> FerrumCommandComponents.formatServerPulse(s), false);
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("bench")
                        .requires(Commands.hasPermission(Commands.LEVEL_OWNERS))
                        .then(Commands.argument("label", StringArgumentType.word())
                                .executes(ctx -> runBench(ctx.getSource(), StringArgumentType.getString(ctx, "label"), 3))
                                .then(Commands.argument("trials", IntegerArgumentType.integer(1, 20))
                                        .executes(ctx -> runBench(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "label"),
                                                IntegerArgumentType.getInteger(ctx, "trials")))))));
    }

    private static int runBench(CommandSourceStack source, String label, int trials) {
        if ((source.isPlayer() || source.getEntity() != null) && !Boolean.getBoolean("ferrum.enableBenchCommand")) {
            source.sendFailure(Component.translatableWithFallback(
                    "ferrum.cmd.bench.blocked",
                    "[Ferrum] /ferrum bench synchronously modifies world blocks and stalls the server tick thread. "
                            + "Run it from the server console or launch with -Dferrum.enableBenchCommand=true on a disposable test world."
            ));
            return 0;
        }
        Path reportsDir = FerrumPlatform.get().gameDir().resolve("reports");
        ServerBenchmarkSuite.SuiteReport report = ServerBenchmarkSuite.run(source.getLevel(), reportsDir, label, trials);
        source.sendSuccess(() -> Component.literal(report.formatSummary()), false);
        return Command.SINGLE_SUCCESS;
    }
}
