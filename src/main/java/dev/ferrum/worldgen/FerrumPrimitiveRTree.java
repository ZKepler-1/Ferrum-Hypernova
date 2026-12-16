package dev.ferrum.worldgen;

/**
 * Duck interface on {@code Climate.RTree} allowing primitive 6-coordinate biome lookup
 * without allocating a {@code Climate.TargetPoint} record or {@code long[7]} array.
 */
public interface FerrumPrimitiveRTree<T> {
    T ferrum$searchPrimitive(long temperature, long humidity, long continentalness, long erosion, long depth, long weirdness);
}
