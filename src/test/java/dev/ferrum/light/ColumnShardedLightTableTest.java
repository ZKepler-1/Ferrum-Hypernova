package dev.ferrum.light;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Differential and concurrent stress verification for {@link ColumnShardedLightTable}.
 */
class ColumnShardedLightTableTest {
    private static long packSection(int x, int y, int z) {
        return (((long) (x & 0x3FFFFF)) << 42) | (y & 0xFFFFFL) | (((long) (z & 0x3FFFFF)) << 20);
    }

    @Test
    void matchesReferenceMapsIncludingOriginZeroKeyAndRemovals() {
        ColumnShardedLightTable table = new ColumnShardedLightTable(true);
        Long2ObjectOpenHashMap<Object> refSec = new Long2ObjectOpenHashMap<>();
        Long2IntOpenHashMap refTop = new Long2IntOpenHashMap();
        int lowestY = Integer.MAX_VALUE;
        refTop.defaultReturnValue(lowestY);

        // Explicitly exercise key == 0L (section 0,0,0 and column 0,0)
        long origin = packSection(0, 0, 0);
        assertEquals(0L, origin);
        assertEquals(0L, ColumnShardedLightTable.columnKey(origin));

        Object originVal = new Object();
        refSec.put(origin, originVal);
        refTop.put(0L, 1);
        lowestY = 0;
        refTop.defaultReturnValue(lowestY);

        table.putOrRemoveSection(origin, originVal);
        table.putOrRemoveTopSection(0L, true, 1);
        assertEquals(1, table.publishDirty(lowestY));
        assertSame(originVal, table.getSection(0L));
        assertEquals(1, table.shardForColumn(0L).getTopSection(0L, table.currentLowestY()));

        Random rng = new Random(20260401L);
        long[] sampleKeys = new long[2048];
        for (int i = 0; i < sampleKeys.length; i++) {
            int cx = rng.nextInt(40) - 20;
            int cy = rng.nextInt(24) - 4;
            int cz = rng.nextInt(40) - 20;
            sampleKeys[i] = packSection(cx, cy, cz);
        }

        for (int round = 0; round < 60; round++) {
            for (int op = 0; op < 64; op++) {
                long k = sampleKeys[rng.nextInt(sampleKeys.length)];
                long col = ColumnShardedLightTable.columnKey(k);
                int y = (int) ((k << 44) >> 44);
                if (rng.nextInt(3) != 0) {
                    Object v = new Object();
                    refSec.put(k, v);
                    table.putOrRemoveSection(k, v);
                    if (y < lowestY) {
                        lowestY = y;
                        refTop.defaultReturnValue(lowestY);
                    }
                    int nextTop = Math.max(refTop.get(col), y + 1);
                    refTop.put(col, nextTop);
                    table.putOrRemoveTopSection(col, true, nextTop);
                } else {
                    refSec.remove(k);
                    table.putOrRemoveSection(k, null);
                    if (rng.nextBoolean()) {
                        refTop.remove(col);
                        table.putOrRemoveTopSection(col, false, 0);
                    }
                }
            }
            // Pending writes must stay invisible prior to publishDirty() when replacing origin
            table.publishDirty(lowestY);
            assertEquals(lowestY, table.currentLowestY());

            for (long k : sampleKeys) {
                long col = ColumnShardedLightTable.columnKey(k);
                ColumnShardedLightTable.Shard shard = table.shardForColumn(col);
                assertSame(refSec.get(k), shard.getSection(k));
                assertEquals(refTop.get(col), shard.getTopSection(col, table.currentLowestY()));
            }
        }

        // Single-column vertical batch must touch exactly 1 shard
        int beforeRebuilds = (int) table.publishedShardRebuilds();
        for (int y = -4; y < 20; y++) {
            table.putOrRemoveSection(packSection(77, y, -33), new Object());
        }
        assertEquals(1, table.publishDirty(-4));
        assertEquals(beforeRebuilds + 1, table.publishedShardRebuilds());

        // Removing all keys returns empty shards with null lookups
        for (long k : refSec.keySet().toLongArray()) {
            table.putOrRemoveSection(k, null);
            table.putOrRemoveTopSection(ColumnShardedLightTable.columnKey(k), false, 0);
        }
        table.publishDirty(lowestY);
        assertNull(table.getSection(0L));
        assertEquals(lowestY, table.shardForColumn(0L).getTopSection(0L, table.currentLowestY()));
    }

    @Test
    void concurrentReadersObserveColumnAtomicSkySnapshots() throws Exception {
        ColumnShardedLightTable table = new ColumnShardedLightTable(true);
        int columns = 32;
        AtomicBoolean running = new AtomicBoolean(true);
        CountDownLatch started = new CountDownLatch(4);

        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            Future<?>[] readers = new Future<?>[4];
            for (int r = 0; r < 4; r++) {
                final int seed = r + 1;
                readers[r] = pool.submit(() -> {
                    started.countDown();
                    int i = seed;
                    while (running.get()) {
                        int cx = i & (columns - 1);
                        long col = packSection(cx, 0, cx * 3);
                        ColumnShardedLightTable.Shard shard = table.shardForColumn(col);
                        int lowest = table.currentLowestY();
                        int top = shard.getTopSection(col, lowest);
                        if (top != lowest) {
                            // Writer always pairs top == gen with section(cx, 0, cx*3) == Integer.valueOf(gen)
                            Integer payload = (Integer) shard.getSection(col);
                            assertNotNull(payload, "Column top published without matching section");
                            assertEquals(top, payload.intValue(), "Torn read between topSection and section DataLayer");
                        }
                        i++;
                    }
                });
            }

            started.await();
            for (int gen = 1; gen <= 15_000; gen++) {
                int cx = gen & (columns - 1);
                long col = packSection(cx, 0, cx * 3);
                if ((gen & 15) == 0) {
                    table.putOrRemoveSection(col, null);
                    table.putOrRemoveTopSection(col, false, 0);
                } else {
                    table.putOrRemoveSection(col, Integer.valueOf(gen));
                    table.putOrRemoveTopSection(col, true, gen);
                }
                table.publishDirty(0);
            }
            running.set(false);
            for (Future<?> f : readers) {
                f.get();
            }
        }
    }
}
