package dev.ferrum.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModuleRegistryTest {
    @Test
    void isolatesFailingModules() {
        ModuleRegistry reg = new ModuleRegistry();
        reg.register(new FerrumModule() {
            @Override public String id() { return "broken"; }
            @Override public void start(FerrumKernel kernel) { throw new IllegalStateException("boom"); }
        });
        reg.register(new FerrumModule() {
            @Override public String id() { return "healthy"; }
            @Override public void start(FerrumKernel kernel) {}
        });
        reg.register(new FerrumModule() {
            @Override public String id() { return "skipped"; }
            @Override public boolean shouldEnable(FerrumKernel kernel) { return false; }
            @Override public void start(FerrumKernel kernel) {}
        });

        reg.startAll(null);
        assertEquals(1, reg.countByState(ModuleRegistry.State.FAILED));
        assertEquals(1, reg.countByState(ModuleRegistry.State.ACTIVE));
        assertEquals(1, reg.countByState(ModuleRegistry.State.SKIPPED));

        reg.stopAll();
        assertEquals(1, reg.countByState(ModuleRegistry.State.STOPPED));
    }
}
