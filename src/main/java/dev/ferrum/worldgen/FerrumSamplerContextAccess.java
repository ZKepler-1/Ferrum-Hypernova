package dev.ferrum.worldgen;

/**
 * Internal hook implemented by {@code SamplerContextWorldgenMixin} so {@code NoiseChunk.close()}
 * returns all cached {@code ScopedDensityBuffer} instances to the owning {@code DensityBufferPool}.
 */
public interface FerrumSamplerContextAccess {
    void ferrum$releaseCachedBuffers();
}
