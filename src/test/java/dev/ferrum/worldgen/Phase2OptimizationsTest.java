package dev.ferrum.worldgen;

import com.mojang.serialization.MapCodec;
import dev.ferrum.memory.BlockBehaviourFastPath;
import dev.ferrum.memory.FerrumMemoryStats;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.condition.ConditionEvaluator;
import net.minecraft.world.level.levelgen.material.condition.MaterialCondition;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class Phase2OptimizationsTest {

    @Test
    void predicatePosScratchSupportsReentrancyAndOverflowGracefully() {
        BlockPos.MutableBlockPos p0 = PredicatePosScratch.borrow(1, 2, 3);
        BlockPos.MutableBlockPos p1 = PredicatePosScratch.borrow(10, 20, 30);
        BlockPos.MutableBlockPos p2 = PredicatePosScratch.borrow(-5, 64, 99);
        BlockPos.MutableBlockPos p3 = PredicatePosScratch.borrow(7, 8, 9);
        BlockPos.MutableBlockPos p4 = PredicatePosScratch.borrow(100, 200, 300); // overflow allocation
        assertNotSame(p0, p1);
        assertNotSame(p1, p2);
        assertNotSame(p2, p3);
        assertNotSame(p3, p4);
        assertEquals(1, p0.getX());
        assertEquals(20, p1.getY());
        assertEquals(99, p2.getZ());
        assertEquals(7, p3.getX());
        assertEquals(300, p4.getZ());

        PredicatePosScratch.release(p4);
        PredicatePosScratch.release(p3);
        PredicatePosScratch.release(p2);
        PredicatePosScratch.release(p1);
        PredicatePosScratch.release(p0);

        // Next borrow reuses slot 0 cleanly
        BlockPos.MutableBlockPos reused = PredicatePosScratch.borrow(42, 43, 44);
        assertSame(p0, reused);
        assertEquals(42, reused.getX());
        PredicatePosScratch.release(reused);
    }

    @Test
    void materialRuleCompilerFlattensSequencesAndPreservesExactShortCircuitOrder() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        List<String> log = new ArrayList<>();
        AtomicInteger evalCount = new AtomicInteger();

        MaterialCondition cFalse = new TestCondition("cFalse", false, log);
        MaterialCondition cTrue1 = new TestCondition("cTrue1", true, log);
        MaterialCondition cTrue2 = new TestCondition("cTrue2", true, log);
        MaterialRule leaf1 = new TestRule("leaf1", evalCount, log);
        MaterialRule leaf2 = new TestRule("leaf2", evalCount, log);
        BlockState stone = Blocks.STONE.defaultBlockState();

        // Nested SequenceRule + nested ConditionRules + fused Cond2BlockRule
        MaterialRule nested = new SequenceRule(List.of(
                new ConditionRule(cFalse, new ConditionRule(cTrue1, leaf1)),
                new SequenceRule(List.of(
                        new ConditionRule(cTrue1, new ConditionRule(cTrue2, leaf2)),
                        new ConditionRule(cTrue1, new ConditionRule(cTrue2, new BlockRule(stone)))
                ))
        ));

        RuleEvaluator compiled = MaterialRuleCompiler.compileSequence(List.of(nested), null);
        assertTrue(compiled instanceof MaterialRuleCompiler.FlatSequenceEvaluator);
        assertSame(stone, compiled.tryApply(1, 64, 2));

        // cFalse must short-circuit before testing cTrue1 inside branch 1;
        // branch 2 tests cTrue1, cTrue2, leaf2 (returns null), then branch 3 tests cTrue1, cTrue2 and returns stone.
        assertEquals(List.of("cFalse", "cTrue1", "cTrue2", "leaf2", "cTrue1", "cTrue2"), log);
        assertEquals(1, evalCount.get());
    }

    @Test
    void memoryStatsTrackCowSharesDetachesAndLightShards() {
        FerrumMemoryStats.reset();
        FerrumMemoryStats.recordCowShare(2080L);
        FerrumMemoryStats.recordCowShare(4128L);
        FerrumMemoryStats.recordCowDetach();
        FerrumMemoryStats.recordLightShardsPublished(7L);

        assertEquals(2L, FerrumMemoryStats.cowShares());
        assertEquals(1L, FerrumMemoryStats.cowDetaches());
        assertEquals(6208L, FerrumMemoryStats.cowBytesSaved());
        assertEquals(7L, FerrumMemoryStats.lightShardsPublished());
    }

    @Test
    void blockBehaviourFastPathDistinguishesDefaultVsOverriddenSkipRendering() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        assertTrue(BlockBehaviourFastPath.usesDefaultSkipRendering(Blocks.STONE.getClass()));
        assertTrue(BlockBehaviourFastPath.usesDefaultSkipRendering(Blocks.DIRT.getClass()));
        assertFalse(BlockBehaviourFastPath.usesDefaultSkipRendering(Blocks.GLASS.getClass()));
        assertFalse(BlockBehaviourFastPath.usesDefaultSkipRendering(Blocks.ICE.getClass()));
        assertFalse(BlockBehaviourFastPath.usesDefaultSkipRendering(Blocks.SLIME_BLOCK.getClass()));
    }

    @Test
    void bulkSectionAccessPoolReusesSmallMapsAndDropsOversizedOnes() {
        Long2ObjectOpenHashMap<LevelChunkSection> m1 = BulkSectionAccessPool.borrow();
        m1.put(1L, null);
        BulkSectionAccessPool.release(m1);
        Long2ObjectOpenHashMap<LevelChunkSection> m2 = BulkSectionAccessPool.borrow();
        assertSame(m1, m2);
        assertTrue(m2.isEmpty());
        for (long i = 0; i < 100; i++) {
            m2.put(i, null);
        }
        BulkSectionAccessPool.release(m2);
        Long2ObjectOpenHashMap<LevelChunkSection> m3 = BulkSectionAccessPool.borrow();
        assertNotSame(m2, m3);
    }

    private record TestCondition(String name, boolean value, List<String> log) implements MaterialCondition {
        @Override
        public ConditionEvaluator compile(MaterialRuleContext ctx) {
            return () -> {
                log.add(name);
                return value;
            };
        }

        @Override
        public MapCodec<? extends MaterialCondition> codec() {
            return null;
        }
    }

    private record TestRule(String name, AtomicInteger calls, List<String> log) implements MaterialRule {
        @Override
        public RuleEvaluator compile(MaterialRuleContext ctx) {
            return (x, y, z) -> {
                log.add(name);
                calls.incrementAndGet();
                return null;
            };
        }

        @Override
        public MapCodec<? extends MaterialRule> codec() {
            return null;
        }
    }
}
