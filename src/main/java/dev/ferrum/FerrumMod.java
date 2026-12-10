package dev.ferrum;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.ferrum.benchmark.ServerBenchmarkSuite;
import dev.ferrum.benchmark.ServerStressSuite;
import dev.ferrum.cache.BiomeQueryCache;
import dev.ferrum.compatibility.CompatibilityLedger;
import dev.ferrum.core.FerrumKernel;
import dev.ferrum.core.ModuleRegistry;
import dev.ferrum.profiler.PulseEngine;
import dev.ferrum.worldgen.MaterialDensityBufferPool;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Locale;

/**
 * Common Fabric entrypoint for Ferrum Hypernova (client and dedicated server).
 */
public final class FerrumMod implements ModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Ferrum");

    public static FerrumKernel ensureKernel() {
        FabricLoader loader = FabricLoader.getInstance();
        Path configPath = loader.getConfigDir().resolve("ferrum-hypernova.properties");
        return FerrumKernel.bootstrap(configPath, modId ->
                loader.getModContainer(modId)
                        .map(c -> c.getMetadata().getVersion().getFriendlyString())
                        .orElse(null)
        );
    }

    @Override
    public void onInitialize() {
        ensureKernel();
        registerCacheInvalidationHooks();
        registerCommands();
        registerAutoServerBench();
        registerAutoStressSuite();
    }

    private static void registerCacheInvalidationHooks() {
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk, generated) -> {
            if (!generated) {
                BiomeQueryCache.bumpServerEpoch();
            }
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> BiomeQueryCache.bumpServerEpoch());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            BiomeQueryCache.clearAll();
            MaterialDensityBufferPool.clearAll();
        });
    }

    private static void registerAutoServerBench() {
        String label = System.getProperty(
                "ferrum.autoServerBench",
                System.getenv().getOrDefault("FERRUM_AUTO_SERVER_BENCH", "")
        ).trim();
        if (label.isEmpty()) {
            return;
        }
        int trials = Integer.parseInt(System.getProperty(
                "ferrum.autoServerBenchTrials",
                System.getenv().getOrDefault("FERRUM_AUTO_SERVER_BENCH_TRIALS", "5")
        ).trim());

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (!server.isDedicatedServer()) {
                return;
            }
            server.execute(() -> {
                try {
                    Path reportsDir = FabricLoader.getInstance().getGameDir().resolve("reports");
                    ServerBenchmarkSuite.SuiteReport report =
                            ServerBenchmarkSuite.run(server.overworld(), reportsDir, label, Math.max(1, trials));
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
        });
    }

    private static void registerAutoStressSuite() {
        String label = System.getProperty(
                "ferrum.autoStress",
                System.getenv().getOrDefault("FERRUM_AUTO_STRESS", "")
        ).trim();
        if (label.isEmpty()) {
            return;
        }
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (!server.isDedicatedServer()) {
                return;
            }
            server.execute(() -> {
                try {
                    Path reportsDir = FabricLoader.getInstance().getGameDir().resolve("reports");
                    ServerStressSuite.StressReport report = ServerStressSuite.run(server, reportsDir, label);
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
        });
    }

    private static void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("ferrum")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("status").executes(ctx -> {
                            FerrumKernel k = ensureKernel();
                            StringBuilder sb = new StringBuilder("[Ferrum Hypernova ")
                                    .append(FerrumKernel.VERSION)
                                    .append("] profile=").append(k.config().profile())
                                    .append(" passthrough=").append(k.isPassthrough());
                            for (ModuleRegistry.Status s : k.modules().statuses()) {
                                sb.append(" | ").append(s.id()).append("=").append(s.state());
                            }
                            sb.append(" | native=").append(k.nativeBridge().status());
                            sb.append(" | adaptive=[").append(k.adaptive().summary()).append("]");
                            if (!k.compatibility().detectedMods().isEmpty()) {
                                sb.append(" | mods=").append(k.compatibility().detectedMods());
                            }
                            ctx.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("compat").executes(ctx -> {
                            FerrumKernel k = ensureKernel();
                            StringBuilder sb = new StringBuilder("[Ferrum Compat]");
                            for (CompatibilityLedger.Entry e : k.compatibility().entries().values()) {
                                sb.append("\n  ").append(e.capability().id())
                                        .append(" -> ").append(e.decision())
                                        .append(" (").append(e.owner()).append(": ").append(e.reason()).append(")");
                            }
                            ctx.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("pulse").executes(ctx -> {
                            PulseEngine.Snapshot s = ensureKernel().pulse().captureSnapshot();
                            String msg = String.format(Locale.ROOT,
                                    "[Ferrum Pulse] MSPT avg=%.2fms med=%.2fms p95=%.2fms p99=%.2fms (%d ticks) | Heap=%d/%d MiB | Direct=%d MiB | GC=%d (%dms) | %s",
                                    s.tickStats().averageMs(), s.tickStats().medianMs(),
                                    s.tickStats().p95Ms(), s.tickStats().p99Ms(),
                                    s.tickStats().count(),
                                    s.memory().heapUsedMiB(), s.memory().heapMaxBytes() / (1024L * 1024L),
                                    s.memory().directUsedMiB(),
                                    s.memory().gcCount(), s.memory().gcTimeMs(), s.bottleneck());
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return Command.SINGLE_SUCCESS;
                        }))
                        .then(Commands.literal("bench")
                                .requires(Commands.hasPermission(Commands.LEVEL_OWNERS))
                                .then(Commands.argument("label", StringArgumentType.word())
                                        .executes(ctx -> runBench(ctx.getSource(), StringArgumentType.getString(ctx, "label"), 3))
                                        .then(Commands.argument("trials", IntegerArgumentType.integer(1, 20))
                                                .executes(ctx -> runBench(ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "label"),
                                                        IntegerArgumentType.getInteger(ctx, "trials"))))))));
    }

    private static int runBench(net.minecraft.commands.CommandSourceStack source, String label, int trials) {
        if ((source.isPlayer() || source.getEntity() != null) && !Boolean.getBoolean("ferrum.enableBenchCommand")) {
            source.sendFailure(Component.literal(
                    "[Ferrum] /ferrum bench synchronously modifies world blocks and stalls the server tick thread. "
                            + "Run it from the server console or launch with -Dferrum.enableBenchCommand=true on a disposable test world."
            ));
            return 0;
        }
        Path reportsDir = FabricLoader.getInstance().getGameDir().resolve("reports");
        ServerBenchmarkSuite.SuiteReport report = ServerBenchmarkSuite.run(source.getLevel(), reportsDir, label, trials);
        source.sendSuccess(() -> Component.literal(report.formatSummary()), false);
        return Command.SINGLE_SUCCESS;
    }
}
