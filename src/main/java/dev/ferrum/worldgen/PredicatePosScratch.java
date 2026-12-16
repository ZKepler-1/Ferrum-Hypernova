package dev.ferrum.worldgen;

import net.minecraft.core.BlockPos;

/**
 * Re-entrancy-safe bounded thread-local {@link BlockPos.MutableBlockPos} stack for
 * read-only worldgen block predicates ({@code StateTestingPredicate}, {@code HasSturdyFacePredicate}),
 * eliminating ~360 MiB / 30s of {@code BlockPos#offset(Vec3i)} allocations in {@code Worker-Main}.
 */
public final class PredicatePosScratch {
    private static final int MAX_DEPTH = 4;

    private static final class Stack {
        final BlockPos.MutableBlockPos[] slots = new BlockPos.MutableBlockPos[MAX_DEPTH];
        int depth = 0;

        Stack() {
            for (int i = 0; i < MAX_DEPTH; i++) {
                slots[i] = new BlockPos.MutableBlockPos();
            }
        }
    }

    private static final ThreadLocal<Stack> LOCAL = ThreadLocal.withInitial(Stack::new);

    private PredicatePosScratch() {}

    public static BlockPos.MutableBlockPos borrow(int x, int y, int z) {
        Stack s = LOCAL.get();
        int d = s.depth;
        if (d < MAX_DEPTH) {
            s.depth = d + 1;
            return s.slots[d].set(x, y, z);
        }
        return new BlockPos.MutableBlockPos(x, y, z);
    }

    public static void release(BlockPos.MutableBlockPos pos) {
        Stack s = LOCAL.get();
        int d = s.depth;
        if (d > 0 && s.slots[d - 1] == pos) {
            s.depth = d - 1;
        }
    }
}
