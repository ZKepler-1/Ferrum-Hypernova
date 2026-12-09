package dev.ferrum.core;

public interface FerrumModule {
    String id();

    default boolean shouldEnable(FerrumKernel kernel) {
        return true;
    }

    void start(FerrumKernel kernel);

    default void stop() {}
}
